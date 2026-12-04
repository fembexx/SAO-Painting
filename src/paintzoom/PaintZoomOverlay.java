package paintzoom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;

/**
 * Bootstrap-loaded overlay state & background file watcher.
 * MUST ONLY depend on java.base classes.
 * All file I/O, JSON parsing, and color filtering run off the Minecraft render thread on a low-priority daemon.
 */
public final class PaintZoomOverlay {

    private static final Path OVERLAY_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay.json");
    private static final Path CONFIG_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay-cfg.txt");

    private static volatile boolean watcherStarted = false;
    private static volatile long lastJsonMtime = -1L;
    private static volatile long lastCfgMtime = -1L;

    private static volatile boolean enabled = false;
    private static volatile boolean filterNone = false;
    private static volatile String lastFilterSpec = "all";
    private static volatile int tintArgb = (Math.round(45 * 255.0f / 100.0f) << 24) | 0x00FFFFFF;
    private static volatile int width = 0;
    private static volatile int height = 0;
    private static volatile int[] rawPixels = null;
    private static volatile int[] pixels = null;
    private static volatile int pixelVersion = 0;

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

    public static int getTintArgb() {
        return tintArgb;
    }

    public static Supplier<String> labelSupplier() {
        return LABEL;
    }

    public static void clearCache() {
        uploadedVersion = -1;
        textureId = null;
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
