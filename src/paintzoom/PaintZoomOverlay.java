package paintzoom;

import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Supplier;

/**
 * Bootstrap-loaded overlay state & background file watcher.
 * MUST ONLY depend on java.base classes.
 * All file I/O, JSON parsing, and color filtering run off the Minecraft render thread on a low-priority daemon.
 */
public final class PaintZoomOverlay {

    private static final Path OVERLAY_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay.json");
    private static final Path CONFIG_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay-cfg.txt");
    private static final Path PROGRESS_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-progress.txt");
    private static final Path PROGRESS_TMP_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-progress.txt.tmp");
    private static final Path RECT_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-rect.bin");
    private static final Path RENDER_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-render.bin");
    private static final Path RENDER_TMP_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-render.bin.tmp");

    private static volatile boolean watcherStarted = false;
    private static volatile long lastJsonMtime = -1L;
    private static volatile long lastCfgMtime = -1L;

    private static volatile boolean enabled = false;
    private static volatile boolean hideEasel = true;
    private static volatile boolean lastEaselHidden = false;
    private static volatile boolean colorCheck = false;
    private static volatile boolean streamProof = false;
    private static volatile boolean filterNone = false;
    private static volatile String lastFilterSpec = "all";
    private static volatile int tintArgb = (Math.round(45 * 255.0f / 100.0f) << 24) | 0x00FFFFFF;
    private static volatile int width = 0;
    private static volatile int height = 0;
    private static volatile int[] rawPixels = null;
    private static volatile int[] pixels = null;
    private static volatile int pixelVersion = 0;
    private static int lastCanvasHash = 0;
    private static int lastCheckedPixelVersion = -1;
    private static boolean lastColorCheckMode = false;
    private static int[] checkedPixels = null;
    private static int renderVersion = 0;
    private static int lastProgressHash = 0;
    private static int lastProgressPixelVersion = -1;
    private static volatile String pendingProgressText = null;
    private static volatile boolean progressWriterRunning = false;

    private static volatile MappedByteBuffer rectBuffer = null;
    private static final Object RECT_LOCK = new Object();
    private static volatile int lastWrittenRenderVersion = -1;
    private static volatile int[] pendingRenderPixels = null;
    private static volatile int pendingRenderW = 0;
    private static volatile int pendingRenderH = 0;
    private static volatile int pendingRenderVersion = -1;
    private static volatile boolean renderWriterRunning = false;

    private static volatile int uploadedVersion = -1;
    private static volatile Object textureId = null;
    private static volatile Object pendingReleaseId = null;
    private static final Supplier<String> LABEL = () -> "paintzoom_overlay";

    private PaintZoomOverlay() {}

    public static void ensureWatcher() {
        if (watcherStarted) {
            return;
        }
        synchronized (PaintZoomOverlay.class) {
            if (watcherStarted) {
                return;
            }
            watcherStarted = true;
            pollOnce();
            Thread t = new Thread(() -> {
                while (true) {
                    try {
                        Thread.sleep(250L);
                        pollOnce();
                    } catch (InterruptedException e) {
                        return;
                    } catch (Throwable ignored) {
                    }
                }
            }, "PaintZoom-OverlayWatcher");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            t.start();
        }
    }

    public static boolean isActive() {
        ensureWatcher();
        return enabled && !filterNone && width > 0 && height > 0 && pixels != null;
    }

    public static boolean isHideEasel() {
        ensureWatcher();
        return hideEasel;
    }

    public static boolean isStreamProof() {
        ensureWatcher();
        return streamProof;
    }

    public static void publishCanvasRect(boolean active, int sx, int sy, int sw, int sh) {
        try {
            MappedByteBuffer buf = rectBuffer;
            if (buf == null) {
                synchronized (RECT_LOCK) {
                    buf = rectBuffer;
                    if (buf == null) {
                        try (RandomAccessFile raf = new RandomAccessFile(RECT_FILE.toFile(), "rw")) {
                            raf.setLength(32L);
                            FileChannel ch = raf.getChannel();
                            buf = ch.map(FileChannel.MapMode.READ_WRITE, 0L, 32L);
                            rectBuffer = buf;
                        }
                    }
                }
            }
            synchronized (RECT_LOCK) {
                buf.putLong(0, System.currentTimeMillis());
                buf.putInt(8, active ? 1 : 0);
                buf.putInt(12, sx);
                buf.putInt(16, sy);
                buf.putInt(20, sw);
                buf.putInt(24, sh);
                buf.putInt(28, renderVersion);
            }
            if (active && streamProof && renderVersion != lastWrittenRenderVersion) {
                scheduleRenderWriteIfNeeded();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void scheduleRenderWriteIfNeeded() {
        int ver = renderVersion;
        if (ver == lastWrittenRenderVersion) {
            return;
        }
        int[] data = getRenderPixels();
        int w = width;
        int hh = height;
        if (data == null || w <= 0 || hh <= 0 || data.length < w * hh) {
            return;
        }
        int[] copy = data.clone();
        synchronized (PaintZoomOverlay.class) {
            pendingRenderPixels = copy;
            pendingRenderW = w;
            pendingRenderH = hh;
            pendingRenderVersion = ver;
            lastWrittenRenderVersion = ver;
            if (renderWriterRunning) {
                return;
            }
            renderWriterRunning = true;
        }
        Thread t = new Thread(() -> {
            while (true) {
                int[] px;
                int rw;
                int rh;
                int rver;
                synchronized (PaintZoomOverlay.class) {
                    px = pendingRenderPixels;
                    if (px == null) {
                        renderWriterRunning = false;
                        return;
                    }
                    rw = pendingRenderW;
                    rh = pendingRenderH;
                    rver = pendingRenderVersion;
                    pendingRenderPixels = null;
                }
                try {
                    int count = rw * rh;
                    ByteBuffer bb = ByteBuffer.allocate(12 + count * 4);
                    bb.putInt(rw);
                    bb.putInt(rh);
                    bb.putInt(rver);
                    bb.asIntBuffer().put(px, 0, count);
                    Files.write(RENDER_TMP_FILE, bb.array());
                    try {
                        Files.move(RENDER_TMP_FILE, RENDER_FILE,
                                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (Exception fallback) {
                        Files.move(RENDER_TMP_FILE, RENDER_FILE, StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (Exception ignored) {
                }
            }
        }, "PaintZoom-RenderWriter");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    public static boolean consumeEaselHideChanged(boolean hiddenNow) {
        if (hiddenNow != lastEaselHidden) {
            lastEaselHidden = hiddenNow;
            return true;
        }
        return false;
    }

    public static int getPixelVersion() {
        return pixelVersion;
    }

    public static int getUploadedVersion() {
        return uploadedVersion;
    }

    public static Object getTextureId() {
        return textureId;
    }

    public static void markUploaded(int version, Object id) {
        uploadedVersion = version;
        textureId = id;
    }

    public static Object consumePendingReleaseId() {
        Object id = pendingReleaseId;
        if (id != null) {
            pendingReleaseId = null;
        }
        return id;
    }

    public static int getWidth() {
        return width;
    }

    public static int getHeight() {
        return height;
    }

    public static int[] getPixels() {
        return pixels;
    }

    public static int[] getRenderPixels() {
        return (lastColorCheckMode && checkedPixels != null) ? checkedPixels : pixels;
    }

    public static int updateRenderPixels(int[] canvasComposite, int[] docColors, int canvasW, int canvasH) {
        int[] base = pixels;
        int[] raw = rawPixels;
        int pVer = pixelVersion;
        int w = width;
        int hh = height;

        int h = (canvasComposite != null ? canvasComposite.length : 0);
        if (canvasComposite != null && docColors != null && canvasW > 0 && canvasH > 0) {
            for (int i = 0; i < canvasComposite.length; i++) {
                h = h * 31 + canvasComposite[i];
            }
            for (int i = 0; i < docColors.length; i++) {
                h = h * 31 + docColors[i];
            }
            if (raw != null && w > 0 && hh > 0 && (h != lastProgressHash || lastProgressPixelVersion != pVer)) {
                lastProgressHash = h;
                lastProgressPixelVersion = pVer;
                computeAndScheduleProgress(raw, canvasComposite, docColors, w, hh, canvasW, canvasH);
            }
        }

        if (!colorCheck || base == null || canvasComposite == null || docColors == null || canvasW <= 0 || canvasH <= 0) {
            if (lastColorCheckMode || lastCheckedPixelVersion != pVer) {
                lastColorCheckMode = false;
                checkedPixels = null;
                lastCheckedPixelVersion = pVer;
                renderVersion++;
                if (streamProof) {
                    scheduleRenderWriteIfNeeded();
                }
            }
            return renderVersion;
        }

        if (lastColorCheckMode
                && lastCheckedPixelVersion == pVer
                && h == lastCanvasHash
                && checkedPixels != null
                && checkedPixels.length == base.length) {
            if (streamProof && renderVersion != lastWrittenRenderVersion) {
                scheduleRenderWriteIfNeeded();
            }
            return renderVersion;
        }

        int[] out = (checkedPixels != null && checkedPixels.length == base.length)
                ? checkedPixels
                : new int[base.length];

        for (int oy = 0; oy < hh; oy++) {
            int cy = (oy * canvasH) / hh;
            int oRow = oy * w;
            int cRow = cy * canvasW;
            for (int ox = 0; ox < w; ox++) {
                int idx = oRow + ox;
                int target = base[idx];
                if (target == 0) {
                    out[idx] = 0;
                    continue;
                }
                int cx = (ox * canvasW) / w;
                int cIdx = cRow + cx;
                int colorId = (cIdx >= 0 && cIdx < canvasComposite.length) ? canvasComposite[cIdx] : 0;
                if (colorId <= 0) {
                    out[idx] = target;
                    continue;
                }
                int painted = (cIdx >= 0 && cIdx < docColors.length) ? docColors[cIdx] : 0;
                if (((painted >>> 24) & 0xFF) < 16) {
                    out[idx] = target;
                    continue;
                }
                int dr = ((painted >>> 16) & 0xFF) - ((target >>> 16) & 0xFF);
                int dg = ((painted >>> 8) & 0xFF) - ((target >>> 8) & 0xFF);
                int db = (painted & 0xFF) - (target & 0xFF);
                int distSq = dr * dr + dg * dg + db * db;
                if (distSq <= 324) {
                    out[idx] = 0;
                } else if (distSq <= 3025) {
                    out[idx] = 0xFFFACC15;
                } else {
                    out[idx] = 0xFFEF4444;
                }
            }
        }

        checkedPixels = out;
        lastCanvasHash = h;
        lastCheckedPixelVersion = pVer;
        lastColorCheckMode = true;
        renderVersion++;
        if (streamProof) {
            scheduleRenderWriteIfNeeded();
        }
        return renderVersion;
    }

    private static void computeAndScheduleProgress(
            int[] raw,
            int[] canvasComposite,
            int[] docColors,
            int w,
            int hh,
            int canvasW,
            int canvasH) {
        int total = 0;
        int done = 0;
        int cap = 256;
        int mask = cap - 1;
        int[] keys = new int[cap];
        int[] leftCounts = new int[cap];
        int distinct = 0;

        for (int oy = 0; oy < hh; oy++) {
            int cy = (oy * canvasH) / hh;
            int oRow = oy * w;
            int cRow = cy * canvasW;
            for (int ox = 0; ox < w; ox++) {
                int target = raw[oRow + ox];
                if (target == 0) {
                    continue;
                }
                total++;
                int cx = (ox * canvasW) / w;
                int cIdx = cRow + cx;
                int colorId = (cIdx >= 0 && cIdx < canvasComposite.length) ? canvasComposite[cIdx] : 0;
                boolean match = false;
                if (colorId > 0 && cIdx >= 0 && cIdx < docColors.length) {
                    int painted = docColors[cIdx];
                    if (((painted >>> 24) & 0xFF) >= 16) {
                        int dr = ((painted >>> 16) & 0xFF) - ((target >>> 16) & 0xFF);
                        int dg = ((painted >>> 8) & 0xFF) - ((target >>> 8) & 0xFF);
                        int db = (painted & 0xFF) - (target & 0xFF);
                        match = (dr * dr + dg * dg + db * db) <= 324;
                    }
                }
                if (match) {
                    done++;
                } else {
                    int rgbKey = target & 0x00FFFFFF;
                    int slotKey = rgbKey == 0 ? 0x01000000 : rgbKey;
                    if (distinct * 2 >= cap) {
                        cap <<= 1;
                        mask = cap - 1;
                        int[] nKeys = new int[cap];
                        int[] nCounts = new int[cap];
                        for (int k = 0; k < keys.length; k++) {
                            if (keys[k] != 0) {
                                int ns = mixHash(keys[k]) & mask;
                                while (nKeys[ns] != 0) {
                                    ns = (ns + 1) & mask;
                                }
                                nKeys[ns] = keys[k];
                                nCounts[ns] = leftCounts[k];
                            }
                        }
                        keys = nKeys;
                        leftCounts = nCounts;
                    }
                    int slot = mixHash(slotKey) & mask;
                    while (true) {
                        if (keys[slot] == 0) {
                            keys[slot] = slotKey;
                            leftCounts[slot] = 1;
                            distinct++;
                            break;
                        }
                        if (keys[slot] == slotKey) {
                            leftCounts[slot]++;
                            break;
                        }
                        slot = (slot + 1) & mask;
                    }
                }
            }
        }

        int left = total - done;
        StringBuilder sb = new StringBuilder(256);
        sb.append("total=").append(total).append('\n');
        sb.append("done=").append(done).append('\n');
        sb.append("left=").append(left).append('\n');
        for (int k = 0; k < keys.length; k++) {
            if (keys[k] != 0) {
                int rgb = keys[k] == 0x01000000 ? 0 : keys[k];
                String hex = Integer.toHexString(rgb);
                for (int p = hex.length(); p < 6; p++) {
                    sb.append('0');
                }
                sb.append(hex).append('=').append(leftCounts[k]).append('\n');
            }
        }
        scheduleProgressWrite(sb.toString());
    }

    private static synchronized void scheduleProgressWrite(String content) {
        pendingProgressText = content;
        if (progressWriterRunning) {
            return;
        }
        progressWriterRunning = true;
        Thread t = new Thread(() -> {
            while (true) {
                String text;
                synchronized (PaintZoomOverlay.class) {
                    text = pendingProgressText;
                    if (text == null) {
                        progressWriterRunning = false;
                        return;
                    }
                    pendingProgressText = null;
                }
                try {
                    Files.writeString(PROGRESS_TMP_FILE, text, StandardCharsets.UTF_8);
                    try {
                        Files.move(PROGRESS_TMP_FILE, PROGRESS_FILE,
                                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (Exception fallback) {
                        Files.move(PROGRESS_TMP_FILE, PROGRESS_FILE, StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (Exception ignored) {
                }
                try {
                    Thread.sleep(150L);
                } catch (InterruptedException ignored) {
                    synchronized (PaintZoomOverlay.class) {
                        progressWriterRunning = false;
                    }
                    return;
                }
            }
        }, "PaintZoom-ProgressWriter");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    public static int getTintArgb() {
        return tintArgb;
    }

    public static Supplier<String> labelSupplier() {
        return LABEL;
    }

    public static void clearCache() {
        uploadedVersion = -1;
        textureId = null;
        lastEaselHidden = false;
        lastCanvasHash = 0;
        lastCheckedPixelVersion = -1;
        lastColorCheckMode = false;
        checkedPixels = null;
        lastProgressHash = 0;
        lastProgressPixelVersion = -1;
        lastWrittenRenderVersion = -1;
        publishCanvasRect(false, 0, 0, 0, 0);
        try {
            Files.deleteIfExists(PROGRESS_TMP_FILE);
            Files.deleteIfExists(PROGRESS_FILE);
            Files.deleteIfExists(RENDER_TMP_FILE);
            Files.deleteIfExists(RENDER_FILE);
        } catch (Exception ignored) {
        }
    }

    private static void pollOnce() {
        boolean jsonChanged = false;
        try {
            if (!Files.isRegularFile(OVERLAY_FILE)) {
                if (lastJsonMtime != -1L || rawPixels != null || pixels != null) {
                    enabled = false;
                    width = 0;
                    height = 0;
                    rawPixels = null;
                    pixels = null;
                    lastJsonMtime = -1L;
                    pixelVersion++;
                    if (textureId != null) {
                        pendingReleaseId = textureId;
                        textureId = null;
                        uploadedVersion = -1;
                    }
                    lastProgressHash = 0;
                    lastProgressPixelVersion = -1;
                    lastWrittenRenderVersion = -1;
                    publishCanvasRect(false, 0, 0, 0, 0);
                    try {
                        Files.deleteIfExists(PROGRESS_TMP_FILE);
                        Files.deleteIfExists(PROGRESS_FILE);
                        Files.deleteIfExists(RENDER_TMP_FILE);
                        Files.deleteIfExists(RENDER_FILE);
                    } catch (Exception ignored) {
                    }
                }
            } else {
                long mtime = Files.getLastModifiedTime(OVERLAY_FILE).toMillis();
                if (mtime != lastJsonMtime) {
                    String json = Files.readString(OVERLAY_FILE, StandardCharsets.UTF_8);
                    if (parseJsonFast(json)) {
                        lastJsonMtime = mtime;
                        jsonChanged = true;
                        if (!Files.isRegularFile(CONFIG_FILE)) {
                            enabled = true;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }

        boolean filterChanged = false;
        try {
            if (!Files.isRegularFile(CONFIG_FILE)) {
                if (lastCfgMtime != -1L) {
                    lastCfgMtime = -1L;
                }
                if (!"all".equals(lastFilterSpec)) {
                    lastFilterSpec = "all";
                    filterChanged = true;
                }
            } else {
                long cfgMtime = Files.getLastModifiedTime(CONFIG_FILE).toMillis();
                if (cfgMtime != lastCfgMtime) {
                    String cfg = Files.readString(CONFIG_FILE, StandardCharsets.UTF_8);
                    filterChanged = parseConfig(cfg);
                    lastCfgMtime = cfgMtime;
                }
            }
        } catch (Exception ignored) {
        }

        if (jsonChanged || filterChanged) {
            applyColorFilter();
        }
    }

    private static boolean parseConfig(String cfg) {
        boolean nextEnabled = enabled;
        int nextOpacity = -1;
        String nextFilter = lastFilterSpec;

        int start = 0;
        int len = cfg.length();
        while (start < len) {
            int nl = cfg.indexOf('\n', start);
            String line = (nl < 0 ? cfg.substring(start) : cfg.substring(start, nl)).trim();
            start = (nl < 0) ? len : nl + 1;
            if (line.startsWith("enabled=")) {
                nextEnabled = Boolean.parseBoolean(line.substring(8).trim());
            } else if (line.startsWith("opacity=")) {
                try {
                    nextOpacity = Integer.parseInt(line.substring(8).trim());
                } catch (NumberFormatException ignored) {
                }
            } else if (line.startsWith("hideEasel=")) {
                hideEasel = Boolean.parseBoolean(line.substring(10).trim());
            } else if (line.startsWith("colorCheck=")) {
                colorCheck = Boolean.parseBoolean(line.substring(11).trim());
            } else if (line.startsWith("streamProof=")) {
                boolean nextSp = Boolean.parseBoolean(line.substring(12).trim());
                if (nextSp && !streamProof) {
                    lastWrittenRenderVersion = -1;
                }
                streamProof = nextSp;
            } else if (line.startsWith("filter=")) {
                String f = line.substring(7).trim();
                nextFilter = f.isEmpty() ? "none" : f;
            }
        }

        if (nextOpacity >= 5 && nextOpacity <= 95) {
            int alpha = Math.round((nextOpacity * 255.0f) / 100.0f);
            tintArgb = ((alpha & 0xFF) << 24) | 0x00FFFFFF;
        }
        enabled = nextEnabled;
        if (!nextFilter.equals(lastFilterSpec)) {
            lastFilterSpec = nextFilter;
            return true;
        }
        return false;
    }

    private static void applyColorFilter() {
        int[] raw = rawPixels;
        if (raw == null) {
            pixels = null;
            filterNone = false;
            return;
        }

        String spec = lastFilterSpec;
        if (spec == null || "all".equals(spec)) {
            filterNone = false;
            pixels = raw;
            pixelVersion++;
            return;
        }
        if ("none".equals(spec) || spec.isEmpty()) {
            filterNone = true;
            pixels = new int[raw.length];
            pixelVersion++;
            return;
        }

        // Count hex entries (comma-separated 6-digit hex codes)
        int len = spec.length();
        int count = 1;
        for (int i = 0; i < len; i++) {
            if (spec.charAt(i) == ',') {
                count++;
            }
        }

        int cap = Integer.highestOneBit(Math.max(16, count * 2) - 1) << 1;
        int mask = cap - 1;
        int[] table = new int[cap];
        int validCount = 0;

        int pos = 0;
        while (pos < len) {
            int comma = spec.indexOf(',', pos);
            int end = comma < 0 ? len : comma;
            while (pos < end && spec.charAt(pos) <= ' ') pos++;
            if (pos < end && spec.charAt(pos) == '#') pos++;
            if (end - pos >= 6) {
                int rgb = parseHex6(spec, pos);
                if (rgb >= 0) {
                    int key = 0xFF000000 | rgb;
                    int slot = mixHash(key) & mask;
                    while (table[slot] != 0 && table[slot] != key) {
                        slot = (slot + 1) & mask;
                    }
                    if (table[slot] == 0) {
                        table[slot] = key;
                        validCount++;
                    }
                }
            }
            if (comma < 0) {
                break;
            }
            pos = comma + 1;
        }

        if (validCount == 0) {
            filterNone = true;
            pixels = new int[raw.length];
            pixelVersion++;
            return;
        }

        int[] filtered = new int[raw.length];
        for (int i = 0; i < raw.length; i++) {
            int p = raw[i];
            if (p != 0) {
                int slot = mixHash(p) & mask;
                while (true) {
                    int k = table[slot];
                    if (k == 0) {
                        break;
                    }
                    if (k == p) {
                        filtered[i] = p;
                        break;
                    }
                    slot = (slot + 1) & mask;
                }
            }
        }

        filterNone = false;
        pixels = filtered;
        pixelVersion++;
    }

    private static int mixHash(int x) {
        x ^= (x >>> 16);
        x *= 0x85ebca6b;
        return x ^ (x >>> 13);
    }

    private static boolean parseJsonFast(String json) {
        int w = readJsonInt(json, "\"w\"");
        int h = readJsonInt(json, "\"h\"");
        if (w <= 0 || h <= 0 || w > 512 || h > 512) {
            return false;
        }

        int pixKey = json.indexOf("\"pixels\"");
        if (pixKey < 0) {
            return false;
        }
        int arrStart = json.indexOf('[', pixKey);
        if (arrStart < 0) {
            return false;
        }
        int arrEnd = json.indexOf(']', arrStart + 1);
        if (arrEnd < 0) {
            return false;
        }

        int total = w * h;
        int[] parsed = new int[total];
        int idx = 0;
        int i = arrStart + 1;

        while (i < arrEnd && idx < total) {
            char ch = json.charAt(i);
            if (ch == '"') {
                int q2 = json.indexOf('"', i + 1);
                if (q2 < 0 || q2 > arrEnd) {
                    break;
                }
                int tokLen = q2 - (i + 1);
                if (tokLen == 7 && json.charAt(i + 1) == '#') {
                    int rgb = parseHex6(json, i + 2);
                    if (rgb >= 0) {
                        parsed[idx] = 0xFF000000 | rgb;
                    }
                } else if (tokLen == 6) {
                    int rgb = parseHex6(json, i + 1);
                    if (rgb >= 0) {
                        parsed[idx] = 0xFF000000 | rgb;
                    }
                }
                idx++;
                i = q2 + 1;
            } else {
                i++;
            }
        }

        width = w;
        height = h;
        rawPixels = parsed;
        return true;
    }

    private static int readJsonInt(String json, String key) {
        int k = json.indexOf(key);
        if (k < 0) {
            return -1;
        }
        int colon = json.indexOf(':', k + key.length());
        if (colon < 0) {
            return -1;
        }
        int i = colon + 1;
        int len = json.length();
        while (i < len && Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        int val = 0;
        boolean any = false;
        while (i < len) {
            char c = json.charAt(i);
            if (c >= '0' && c <= '9') {
                val = val * 10 + (c - '0');
                any = true;
                i++;
            } else {
                break;
            }
        }
        return any ? val : -1;
    }

    private static int parseHex6(String s, int offset) {
        int val = 0;
        for (int k = 0; k < 6; k++) {
            int d = Character.digit(s.charAt(offset + k), 16);
            if (d < 0) {
                return -1;
            }
            val = (val << 4) | d;
        }
        return val;
    }
}
