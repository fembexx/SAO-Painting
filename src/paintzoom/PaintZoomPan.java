package paintzoom;

/**
 * Bootstrap-loaded zoom + right-click drag pan state for the SAO painting screen.
 * MUST ONLY depend on java.base classes so NeoForge's ModuleClassLoader can invoke it safely.
 */
public final class PaintZoomPan {

    public static final float DEFAULT_FOV = 32.0f;
    public static final float MIN_FOV = 4.0f;
    public static final float MAX_FOV = 50.0f;
    public static final double ZOOM_STEP = 1.25;

    private static volatile double focusU = 0.5;
    private static volatile double focusV = 0.5;
    private static volatile double lastMouseU = 0.5;
    private static volatile double lastMouseV = 0.5;
    private static volatile long lastHoverNanos = 0L;

    private static volatile boolean rightDown = false;
    private static volatile boolean rightDragged = false;
    private static volatile double pressX = 0.0;
    private static volatile double pressY = 0.0;
    private static volatile double lastX = 0.0;
    private static volatile double lastY = 0.0;

    private PaintZoomPan() {}

    public static void reset() {
        focusU = 0.5;
        focusV = 0.5;
        lastHoverNanos = 0L;
        rightDown = false;
        rightDragged = false;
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

        focusU = clamp(newU, 0.0, 1.0);
        focusV = clamp(newV, 0.0, 1.0);
        return newFov;
    }

    public static double computeLocalX(float frameWidth) {
        return 8.0 + (0.5 - focusU) * frameWidth;
    }

    public static double computeLocalY(float frameHeight) {
        return 20.0 + (0.5 - focusV) * frameHeight;
    }

    public static void onRightPress(double mouseX, double mouseY) {
        rightDown = true;
        rightDragged = false;
        pressX = mouseX;
        pressY = mouseY;
        lastX = mouseX;
        lastY = mouseY;
    }

    public static void onRightDrag(double mouseX, double mouseY, double spanX, double spanY) {
        if (!rightDown) {
            onRightPress(mouseX, mouseY);
            return;
        }
        double dx = mouseX - lastX;
        double dy = mouseY - lastY;
        lastX = mouseX;
        lastY = mouseY;

        if (!rightDragged && Math.hypot(mouseX - pressX, mouseY - pressY) >= 2.5) {
            rightDragged = true;
        }
        if (Math.abs(spanX) > 1.0) {
            focusU = clamp(focusU - dx / spanX, 0.0, 1.0);
        }
        if (Math.abs(spanY) > 1.0) {
            focusV = clamp(focusV - dy / spanY, 0.0, 1.0);
        }
    }

    public static boolean consumeQuickRightClick() {
        boolean quick = rightDown && !rightDragged;
        rightDown = false;
        rightDragged = false;
        return quick;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
