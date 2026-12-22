package paintzoom;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.RandomAccessFile;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * External transparent, click-through, always-on-top overlay window excluded from screen capture
 * via Win32 SetWindowDisplayAffinity(hwnd, WDA_EXCLUDEFROMCAPTURE).
 */
public final class StreamProofOverlay {

    private static final String WINDOW_TITLE = "PaintZoom-StreamProof-Overlay";
    private static final Path RECT_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-rect.bin");
    private static final Path RENDER_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-render.bin");

    private static final int WDA_EXCLUDEFROMCAPTURE = 0x00000011;
    private static final int GWL_EXSTYLE = -20;
    private static final long WS_EX_LAYERED = 0x00080000L;
    private static final long WS_EX_TRANSPARENT = 0x00000020L;
    private static final long WS_EX_TOOLWINDOW = 0x00000080L;
    private static final long WS_EX_NOACTIVATE = 0x08000000L;
    private static final int SWP_NOACTIVATE = 0x0010;
    private static final int SWP_SHOWWINDOW = 0x0040;
    private static final MemorySegment HWND_TOPMOST = MemorySegment.ofAddress(-1L);

    private static final long STALE_TIMEOUT_MS = 150L;

    private final JFrame frame;
    private final OverlayPanel panel;
    private final Timer pollTimer;

    private volatile boolean enabled = false;
    private volatile float opacity = 0.45f;

    private MappedByteBuffer rectBuffer = null;
    private int lastRenderVersion = -1;
    private int lastSx = Integer.MIN_VALUE;
    private int lastSy = Integer.MIN_VALUE;
    private int lastSw = -1;
    private int lastSh = -1;
    private float lastPaintedOpacity = -1f;
    private BufferedImage currentImage = null;

    private boolean win32Ready = false;
    private boolean win32Attempted = false;
    private MethodHandle findWindowW;
    private MethodHandle setWindowDisplayAffinity;
    private MethodHandle getWindowLongPtrW;
    private MethodHandle setWindowLongPtrW;
    private MethodHandle setWindowPos;
    private MemorySegment titleSegment;
    private MemorySegment cachedHwnd = null;
    private boolean windowStyled = false;

    public StreamProofOverlay() {
        this.frame = new JFrame(WINDOW_TITLE);
        this.frame.setType(Window.Type.UTILITY);
        this.frame.setUndecorated(true);
        this.frame.setBackground(new Color(0, 0, 0, 0));
        this.frame.setFocusableWindowState(false);
        this.frame.setAlwaysOnTop(true);

        this.panel = new OverlayPanel();
        this.panel.setOpaque(false);
        this.frame.setContentPane(this.panel);
        this.frame.setSize(1, 1);

        this.pollTimer = new Timer(16, e -> tick());
        this.pollTimer.setRepeats(true);
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        Runnable update = () -> {
            if (enabled) {
                ensureWin32();
                lastRenderVersion = -1;
                lastSx = Integer.MIN_VALUE;
                lastSy = Integer.MIN_VALUE;
                lastSw = -1;
                lastSh = -1;
                if (!pollTimer.isRunning()) {
                    pollTimer.start();
                }
            } else {
                pollTimer.stop();
                frame.setVisible(false);
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            update.run();
        } else {
            SwingUtilities.invokeLater(update);
        }
    }

    public void setOpacity(float opacity) {
        float clamped = Math.max(0.05f, Math.min(0.95f, opacity));
        this.opacity = clamped;
        Runnable repaint = () -> {
            if (frame.isVisible() && Math.abs(clamped - lastPaintedOpacity) > 0.001f) {
                panel.repaint();
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            repaint.run();
        } else {
            SwingUtilities.invokeLater(repaint);
        }
    }

    public void dispose() {
        enabled = false;
        pollTimer.stop();
        rectBuffer = null;
        frame.dispose();
    }

    private void ensureWin32() {
        if (win32Attempted) {
            return;
        }
        win32Attempted = true;
        try {
            String os = System.getProperty("os.name", "");
            if (!os.toLowerCase().contains("win")) {
                return;
            }
            Linker linker = Linker.nativeLinker();
            SymbolLookup user32 = SymbolLookup.libraryLookup("user32.dll", Arena.global());

            findWindowW = linker.downcallHandle(
                    user32.find("FindWindowW").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            setWindowDisplayAffinity = linker.downcallHandle(
                    user32.find("SetWindowDisplayAffinity").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
            getWindowLongPtrW = linker.downcallHandle(
                    user32.find("GetWindowLongPtrW").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
            setWindowLongPtrW = linker.downcallHandle(
                    user32.find("SetWindowLongPtrW").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
            setWindowPos = linker.downcallHandle(
                    user32.find("SetWindowPos").orElseThrow(),
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS,
                            ValueLayout.ADDRESS,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT));

            byte[] utf16 = (WINDOW_TITLE + "\0").getBytes(StandardCharsets.UTF_16LE);
            titleSegment = Arena.global().allocate(utf16.length);
            MemorySegment.copy(MemorySegment.ofArray(utf16), 0, titleSegment, 0, utf16.length);
            win32Ready = true;
        } catch (Throwable t) {
            System.err.println("[PaintingZoom] Win32 stream-proof init failed: " + t);
            win32Ready = false;
        }
    }

    private void ensureStyledHwnd() {
        if (!win32Ready) {
            return;
        }
        try {
            MemorySegment hwnd = cachedHwnd;
            if (hwnd == null || hwnd.address() == 0L) {
                hwnd = (MemorySegment) findWindowW.invokeExact(MemorySegment.NULL, titleSegment);
                if (hwnd == null || hwnd.address() == 0L) {
                    return;
                }
                cachedHwnd = hwnd;
                windowStyled = false;
            }
            if (!windowStyled) {
                long exStyle = (long) getWindowLongPtrW.invokeExact(hwnd, GWL_EXSTYLE);
                long wanted = exStyle | WS_EX_LAYERED | WS_EX_TRANSPARENT | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE;
                if (wanted != exStyle) {
                    long unused = (long) setWindowLongPtrW.invokeExact(hwnd, GWL_EXSTYLE, wanted);
                }
                int ok = (int) setWindowDisplayAffinity.invokeExact(hwnd, WDA_EXCLUDEFROMCAPTURE);
                if (ok == 0) {
                    System.err.println("[PaintingZoom] SetWindowDisplayAffinity returned 0.");
                }
                windowStyled = true;
            }
        } catch (Throwable t) {
            System.err.println("[PaintingZoom] Failed to style stream-proof HWND: " + t);
        }
    }

    private MappedByteBuffer getRectBuffer() {
        if (rectBuffer != null) {
            return rectBuffer;
        }
        if (!Files.isRegularFile(RECT_FILE)) {
            return null;
        }
        try {
            if (Files.size(RECT_FILE) < 32L) {
                return null;
            }
            try (RandomAccessFile raf = new RandomAccessFile(RECT_FILE.toFile(), "r")) {
                FileChannel ch = raf.getChannel();
                rectBuffer = ch.map(FileChannel.MapMode.READ_ONLY, 0L, 32L);
                return rectBuffer;
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void tick() {
        if (!enabled) {
            if (frame.isVisible()) {
                frame.setVisible(false);
            }
            return;
        }

        MappedByteBuffer buf = getRectBuffer();
        if (buf == null) {
            if (frame.isVisible()) {
                frame.setVisible(false);
            }
            return;
        }

        long ts = buf.getLong(0);
        int active = buf.getInt(8);
        int sx = buf.getInt(12);
        int sy = buf.getInt(16);
        int sw = buf.getInt(20);
        int sh = buf.getInt(24);
        int ver = buf.getInt(28);

        long age = System.currentTimeMillis() - ts;
        if (active != 1 || age < -500L || age > STALE_TIMEOUT_MS || sw <= 0 || sh <= 0) {
            if (frame.isVisible()) {
                frame.setVisible(false);
            }
            return;
        }

        boolean imageChanged = false;
        if (ver != lastRenderVersion || currentImage == null) {
            if (loadRenderImage(ver)) {
                imageChanged = true;
            }
        }

        if (currentImage == null) {
            if (frame.isVisible()) {
                frame.setVisible(false);
            }
            return;
        }

        boolean wasHidden = !frame.isVisible();
        boolean boundsChanged = sx != lastSx || sy != lastSy || sw != lastSw || sh != lastSh;

        if (boundsChanged) {
            double scaleX = 1.0;
            double scaleY = 1.0;
            GraphicsConfiguration gc = frame.getGraphicsConfiguration();
            if (gc != null) {
                AffineTransform tx = gc.getDefaultTransform();
                scaleX = Math.max(0.5, tx.getScaleX());
                scaleY = Math.max(0.5, tx.getScaleY());
            }
            frame.setBounds(
                    (int) Math.round(sx / scaleX),
                    (int) Math.round(sy / scaleY),
                    Math.max(1, (int) Math.round(sw / scaleX)),
                    Math.max(1, (int) Math.round(sh / scaleY)));
            lastSx = sx;
            lastSy = sy;
            lastSw = sw;
            lastSh = sh;
        }

        if (wasHidden) {
            frame.setVisible(true);
            ensureStyledHwnd();
        }

        if (win32Ready && (wasHidden || boundsChanged)) {
            ensureStyledHwnd();
            MemorySegment hwnd = cachedHwnd;
            if (hwnd != null && hwnd.address() != 0L) {
                try {
                    int unused = (int) setWindowPos.invokeExact(
                            hwnd, HWND_TOPMOST, sx, sy, sw, sh, SWP_NOACTIVATE | SWP_SHOWWINDOW);
                } catch (Throwable ignored) {
                }
            }
        }

        if (wasHidden || boundsChanged || imageChanged || Math.abs(opacity - lastPaintedOpacity) > 0.001f) {
            panel.repaint();
        }
    }

    private boolean loadRenderImage(int expectedVer) {
        if (!Files.isRegularFile(RENDER_FILE)) {
            return false;
        }
        try {
            byte[] bytes = Files.readAllBytes(RENDER_FILE);
            if (bytes.length < 12) {
                return false;
            }
            ByteBuffer bb = ByteBuffer.wrap(bytes);
            int w = bb.getInt();
            int h = bb.getInt();
            int fileVer = bb.getInt();
            if (w <= 0 || h <= 0 || w > 512 || h > 512) {
                return false;
            }
            int count = w * h;
            if (bytes.length < 12 + count * 4) {
                return false;
            }
            BufferedImage img = currentImage;
            if (img == null || img.getWidth() != w || img.getHeight() != h) {
                img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            }
            int[] dst = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
            bb.asIntBuffer().get(dst, 0, count);
            currentImage = img;
            lastRenderVersion = fileVer;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private final class OverlayPanel extends JPanel {
        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            BufferedImage img = currentImage;
            if (img == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            float op = opacity;
            lastPaintedOpacity = op;
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, op));
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g2.drawImage(img, 0, 0, getWidth(), getHeight(), null);
            g2.dispose();
        }
    }
}
