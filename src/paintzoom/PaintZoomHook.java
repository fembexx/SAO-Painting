package paintzoom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bootstrap-loaded runtime hook called directly by transformed SAO painting classes.
 * MUST ONLY depend on java.base classes so NeoForge's ModuleClassLoader can invoke it safely.
 */
public final class PaintZoomHook {

    public static final float DEFAULT_FOV = 32.0f;
    public static final float MIN_FOV = 4.0f;
    public static final float MAX_FOV = 50.0f;
    public static final double ZOOM_STEP = 1.25;

    private static final Path OVERLAY_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay.json");
    private static final Pattern INT_W = Pattern.compile("\"w\"\\s*:\\s*(\\d+)");
    private static final Pattern INT_H = Pattern.compile("\"h\"\\s*:\\s*(\\d+)");
    private static final Pattern INT_OPACITY = Pattern.compile("\"opacity\"\\s*:\\s*(\\d+)");
    private static final Pattern BOOL_ENABLED = Pattern.compile("\"enabled\"\\s*:\\s*(true|false)");
    private static final Pattern PIXELS_ARR = Pattern.compile("\"pixels\"\\s*:\\s*\\[(.*?)\\]", Pattern.DOTALL);

    private static volatile double focusU = 0.5;
    private static volatile double focusV = 0.5;
    private static volatile double lastMouseU = 0.5;
    private static volatile double lastMouseV = 0.5;
    private static volatile long lastHoverNanos = 0L;
    private static volatile boolean gridEnabled = false;

    private static volatile int overlayW = 0;
    private static volatile int overlayH = 0;
    private static volatile int[] overlayRgb = null;
    private static volatile int overlayOpacity = 45;
    private static volatile boolean overlayEnabled = false;
    private static volatile long lastFileCheckNanos = 0L;
    private static volatile long lastFileMtime = -1L;

    private PaintZoomHook() {}

    public static void reset() {
        focusU = 0.5;
        focusV = 0.5;
        lastHoverNanos = 0L;
    }

    public static void recordHoverCanvas32(float x32, float y32) {
        if (!Float.isFinite(x32) || !Float.isFinite(y32)) {
            return;
        }
        lastMouseU = clamp(x32 / 32.0, 0.0, 1.0);
        lastMouseV = clamp(y32 / 32.0, 0.0, 1.0);
        lastHoverNanos = System.nanoTime();
    }

    public static float onZoomStep(float oldFov, int delta) {
        if (delta == 0) {
            return oldFov;
        }
        double oldTan = Math.tan(Math.toRadians(oldFov * 0.5));
        double newTan = delta > 0 ? oldTan / ZOOM_STEP : oldTan * ZOOM_STEP;
        float newFov = (float) Math.toDegrees(2.0 * Math.atan(newTan));
        if (newFov < MIN_FOV) {
            newFov = MIN_FOV;
        } else if (newFov > MAX_FOV) {
            newFov = MAX_FOV;
        }
        if (Math.abs(newFov - DEFAULT_FOV) < 0.15f) {
            newFov = DEFAULT_FOV;
        }

        double snappedTan = Math.tan(Math.toRadians(newFov * 0.5));
        double r = snappedTan / oldTan;

        boolean hasRecentHover = (System.nanoTime() - lastHoverNanos) < 250_000_000L;
        double au = hasRecentHover ? lastMouseU : focusU;
        double av = hasRecentHover ? lastMouseV : focusV;

        double newU = au - r * (au - focusU);
        double newV = av - r * (av - focusV);

        double defaultTan = Math.tan(Math.toRadians(DEFAULT_FOV * 0.5));
        double maxPan = newFov < DEFAULT_FOV
                ? 0.5 * Math.max(0.0, 1.0 - snappedTan / defaultTan)
                : 0.0;

        focusU = clamp(newU, 0.5 - maxPan, 0.5 + maxPan);
        focusV = clamp(newV, 0.5 - maxPan, 0.5 + maxPan);
        return newFov;
    }

    public static double computeLocalX(float frameWidth) {
        return 8.0 + (0.5 - focusU) * frameWidth;
    }

    public static double computeLocalY(float frameHeight) {
        return 20.0 + (0.5 - focusV) * frameHeight;
    }

    public static boolean isGridEnabled() {
        return gridEnabled;
    }

    public static void toggleGrid() {
        gridEnabled = !gridEnabled;
    }

    public static String gridLabel() {
        return gridEnabled ? "Grid: ON" : "Grid: OFF";
    }

    public static Runnable gridToggleRunnable() {
        return PaintZoomHook::toggleGrid;
    }

    public static boolean isOverGridButton(double vx, double vy) {
        return vx >= 514.0 && vx <= 586.0 && vy >= 30.0 && vy <= 50.0;
    }

    public static boolean hasActiveOverlay() {
        maybeReloadOverlay();
        return overlayEnabled && overlayW > 0 && overlayH > 0 && overlayRgb != null;
    }

    public static int getOverlayWidth() {
        return overlayW;
    }

    public static int getOverlayHeight() {
        return overlayH;
    }

    public static int getOverlayColor(int x, int y) {
        int w = overlayW;
        int h = overlayH;
        int[] rgbArr = overlayRgb;
        if (rgbArr == null || x < 0 || y < 0 || x >= w || y >= h) {
            return 0;
        }
        int idx = y * w + x;
        if (idx >= rgbArr.length) {
            return 0;
        }
        int raw = rgbArr[idx];
        if (raw == 0) {
            return 0;
        }
        int alpha = Math.round((Math.max(5, Math.min(95, overlayOpacity)) * 255.0f) / 100.0f);
        return ((alpha & 0xFF) << 24) | (raw & 0xFFFFFF);
    }

    private static void maybeReloadOverlay() {
        long now = System.nanoTime();
        if (now - lastFileCheckNanos < 250_000_000L) {
            return;
        }
        lastFileCheckNanos = now;
        try {
            if (!Files.isRegularFile(OVERLAY_FILE)) {
                if (lastFileMtime != -1L) {
                    clearOverlayState();
                }
                return;
            }
            long mtime = Files.getLastModifiedTime(OVERLAY_FILE).toMillis();
            if (mtime == lastFileMtime) {
                return;
            }
            String json = Files.readString(OVERLAY_FILE, StandardCharsets.UTF_8);
            parseOverlayJson(json);
            lastFileMtime = mtime;
        } catch (Exception ignored) {
        }
    }

    private static void clearOverlayState() {
        overlayEnabled = false;
        overlayW = 0;
        overlayH = 0;
        overlayRgb = null;
        lastFileMtime = -1L;
    }

    private static void parseOverlayJson(String json) {
        Matcher mw = INT_W.matcher(json);
        Matcher mh = INT_H.matcher(json);
        Matcher mp = PIXELS_ARR.matcher(json);
        if (!mw.find() || !mh.find() || !mp.find()) {
            return;
        }
        int w = Integer.parseInt(mw.group(1));
        int h = Integer.parseInt(mh.group(1));
        if (w <= 0 || h <= 0 || w > 512 || h > 512) {
            return;
        }

        int opacity = 45;
        Matcher mo = INT_OPACITY.matcher(json);
        if (mo.find()) {
            opacity = Integer.parseInt(mo.group(1));
        }
        boolean enabled = true;
        Matcher me = BOOL_ENABLED.matcher(json);
        if (me.find()) {
            enabled = Boolean.parseBoolean(me.group(1));
        }

        String arrBody = mp.group(1);
        int total = w * h;
        int[] parsed = new int[total];
        int idx = 0;
        int i = 0;
        int len = arrBody.length();
        while (i < len && idx < total) {
            int q1 = arrBody.indexOf('"', i);
            if (q1 < 0) break;
            int q2 = arrBody.indexOf('"', q1 + 1);
            if (q2 < 0) break;
            String token = arrBody.substring(q1 + 1, q2).trim();
            if (!token.isEmpty()) {
                if (token.startsWith("#")) {
                    token = token.substring(1);
                }
                if (token.length() == 6) {
                    try {
                        int rgb = Integer.parseInt(token, 16) & 0xFFFFFF;
                        parsed[idx] = 0xFF000000 | rgb;
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            idx++;
            i = q2 + 1;
        }

        overlayW = w;
        overlayH = h;
        overlayOpacity = opacity;
        overlayEnabled = enabled;
        overlayRgb = parsed;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
