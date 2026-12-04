package paintzoom;

/**
 * Bootstrap-loaded grid toggle called by the transformed painting screen.
 * MUST ONLY depend on java.base classes so NeoForge's ModuleClassLoader can invoke it safely.
 */
public final class PaintZoomHook {

    private static volatile boolean gridEnabled = false;

    private PaintZoomHook() {}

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
}
