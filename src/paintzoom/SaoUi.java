package paintzoom;

import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.BasicSliderUI;
import javax.swing.plaf.basic.ComboPopup;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Polygon;
import java.awt.RadialGradientPaint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.util.function.Supplier;

/**
 * Custom Java2D Sword Art Online (Aincrad) sleek/flowy UI component kit (Dark & Light modes).
 * Zero external dependencies.
 */
public final class SaoUi {

    public static final Font FONT_TITLE = new Font("Segoe UI", Font.BOLD, 19);
    public static final Font FONT_SECTION = new Font("Segoe UI", Font.BOLD, 11);
    public static final Font FONT_STATUS = new Font("Segoe UI", Font.BOLD, 12);
    public static final Font FONT_UI = new Font("Segoe UI", Font.PLAIN, 12);
    public static final Font FONT_UI_BOLD = new Font("Segoe UI", Font.BOLD, 12);
    public static final Font FONT_HINT = new Font("Segoe UI", Font.PLAIN, 11);
    public static final Font FONT_CHIP_KEY = new Font("Segoe UI", Font.BOLD, 10);
    public static final Font FONT_MONO = new Font("Consolas", Font.PLAIN, 12);
    public static final Font FONT_MONO_BOLD = new Font("Consolas", Font.BOLD, 12);

    private SaoUi() {}

    public static final class SaoTheme {
        public final boolean isLight;
        public final Color bgTop;
        public final Color bgBottom;
        public final Color ambientGlow;
        public final Color cardTop;
        public final Color cardBottom;
        public final Color cardBorder;
        public final Color cardHighlight;
        public final Color listBg;
        public final Color listHover;
        public final Color listSelectedBg;
        public final Color inputBg;
        public final Color inputBorder;
        public final Color text;
        public final Color muted;
        public final Color accentTop;
        public final Color accentBottom;
        public final Color accent;
        public final Color accentText;
        public final Color accentSoftBg;
        public final Color accentSoftBorder;
        public final Color neutralTop;
        public final Color neutralBottom;
        public final Color neutralBorder;
        public final Color neutralText;
        public final Color switchOffBg;
        public final Color switchOffKnob;
        public final Color ok;
        public final Color warn;
        public final Color danger;
        public final Color boxEmpty;
        public final Color swatchEdge;
        public final Color checkMark;
        public final Color scrollThumb;

        public SaoTheme(
                boolean isLight,
                Color bgTop, Color bgBottom, Color ambientGlow,
                Color cardTop, Color cardBottom, Color cardBorder, Color cardHighlight,
                Color listBg, Color listHover, Color listSelectedBg,
                Color inputBg, Color inputBorder,
                Color text, Color muted,
                Color accentTop, Color accentBottom, Color accent, Color accentText,
                Color accentSoftBg, Color accentSoftBorder,
                Color neutralTop, Color neutralBottom, Color neutralBorder, Color neutralText,
                Color switchOffBg, Color switchOffKnob,
                Color ok, Color warn, Color danger,
                Color boxEmpty, Color swatchEdge, Color checkMark, Color scrollThumb) {
            this.isLight = isLight;
            this.bgTop = bgTop;
            this.bgBottom = bgBottom;
            this.ambientGlow = ambientGlow;
            this.cardTop = cardTop;
            this.cardBottom = cardBottom;
            this.cardBorder = cardBorder;
            this.cardHighlight = cardHighlight;
            this.listBg = listBg;
            this.listHover = listHover;
            this.listSelectedBg = listSelectedBg;
            this.inputBg = inputBg;
            this.inputBorder = inputBorder;
            this.text = text;
            this.muted = muted;
            this.accentTop = accentTop;
            this.accentBottom = accentBottom;
            this.accent = accent;
            this.accentText = accentText;
            this.accentSoftBg = accentSoftBg;
            this.accentSoftBorder = accentSoftBorder;
            this.neutralTop = neutralTop;
            this.neutralBottom = neutralBottom;
            this.neutralBorder = neutralBorder;
            this.neutralText = neutralText;
            this.switchOffBg = switchOffBg;
            this.switchOffKnob = switchOffKnob;
            this.ok = ok;
            this.warn = warn;
            this.danger = danger;
            this.boxEmpty = boxEmpty;
            this.swatchEdge = swatchEdge;
            this.checkMark = checkMark;
            this.scrollThumb = scrollThumb;
        }
    }

    public static final SaoTheme DARK = new SaoTheme(
            false,
            new Color(15, 19, 28),
            new Color(10, 13, 20),
            new Color(245, 184, 46, 26),
            new Color(25, 31, 45),
            new Color(20, 25, 37),
            new Color(48, 59, 82),
            new Color(255, 255, 255, 14),
            new Color(15, 19, 29),
            new Color(30, 38, 56),
            new Color(245, 184, 46, 24),
            new Color(14, 18, 27),
            new Color(50, 62, 86),
            new Color(240, 244, 250),
            new Color(144, 156, 178),
            new Color(250, 196, 62),
            new Color(224, 156, 22),
            new Color(242, 180, 40),
            new Color(18, 21, 28),
            new Color(242, 180, 40, 28),
            new Color(242, 180, 40, 110),
            new Color(38, 46, 64),
            new Color(31, 38, 54),
            new Color(58, 70, 96),
            new Color(228, 234, 245),
            new Color(45, 54, 74),
            new Color(186, 196, 214),
            new Color(74, 222, 128),
            new Color(251, 191, 36),
            new Color(248, 113, 113),
            new Color(78, 92, 120),
            new Color(255, 255, 255, 75),
            new Color(18, 21, 28),
            new Color(92, 108, 140, 150));

    public static final SaoTheme LIGHT = new SaoTheme(
            true,
            new Color(241, 244, 249),
            new Color(228, 233, 242),
            new Color(230, 166, 24, 28),
            new Color(255, 255, 255),
            new Color(248, 250, 253),
            new Color(206, 214, 226),
            new Color(255, 255, 255, 210),
            new Color(244, 246, 251),
            new Color(231, 237, 247),
            new Color(228, 162, 18, 28),
            new Color(255, 255, 255),
            new Color(194, 203, 218),
            new Color(32, 38, 50),
            new Color(98, 109, 128),
            new Color(238, 176, 34),
            new Color(212, 144, 12),
            new Color(222, 156, 16),
            new Color(255, 255, 255),
            new Color(222, 156, 16, 26),
            new Color(216, 152, 20, 120),
            new Color(242, 245, 250),
            new Color(231, 236, 244),
            new Color(196, 205, 220),
            new Color(42, 49, 62),
            new Color(203, 211, 224),
            new Color(255, 255, 255),
            new Color(24, 152, 72),
            new Color(194, 120, 8),
            new Color(216, 52, 52),
            new Color(156, 167, 186),
            new Color(0, 0, 0, 55),
            new Color(255, 255, 255),
            new Color(145, 158, 182, 155));

    public static void enableQuality(Graphics2D g2) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    public static Color withAlpha(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, alpha)));
    }

    public static Color blend(Color a, Color b, float t) {
        float cl = Math.max(0f, Math.min(1f, t));
        int r = Math.round(a.getRed() + (b.getRed() - a.getRed()) * cl);
        int g = Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * cl);
        int bl = Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * cl);
        int al = Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * cl);
        return new Color(r, g, bl, al);
    }

    /** Crisp vector sun/moon icon so no font glyph box ever appears. */
    public static Icon themeModeIcon(Supplier<SaoTheme> theme) {
        return new Icon() {
            @Override
            public int getIconWidth() {
                return 13;
            }

            @Override
            public int getIconHeight() {
                return 13;
            }

            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                enableQuality(g2);
                SaoTheme t = theme.get();
                g2.setColor(t.accent);
                if (t.isLight) {
                    // Crescent moon for "Dark Mode" button
                    Area moon = new Area(new Ellipse2D.Float(x + 1.5f, y + 1.5f, 10f, 10f));
                    moon.subtract(new Area(new Ellipse2D.Float(x + 5.0f, y + 0.2f, 9f, 9f)));
                    g2.fill(moon);
                } else {
                    // Sun + rays for "Light Mode" button
                    float cx = x + 6.5f;
                    float cy = y + 6.5f;
                    g2.fill(new Ellipse2D.Float(cx - 2.7f, cy - 2.7f, 5.4f, 5.4f));
                    g2.setStroke(new BasicStroke(1.35f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    for (int i = 0; i < 8; i++) {
                        double ang = i * (Math.PI / 4.0);
                        float r1 = 4.3f;
                        float r2 = 5.8f;
                        g2.drawLine(
                                Math.round((float) (cx + Math.cos(ang) * r1)),
                                Math.round((float) (cy + Math.sin(ang) * r1)),
                                Math.round((float) (cx + Math.cos(ang) * r2)),
                                Math.round((float) (cy + Math.sin(ang) * r2)));
                    }
                }
                g2.dispose();
            }
        };
    }

    /** Root container with vertical gradient and ambient top SAO gold glow. */
    public static final class GradientRootPanel extends JPanel {
        private final Supplier<SaoTheme> theme;

        public GradientRootPanel(Supplier<SaoTheme> theme) {
            super(new BorderLayout(0, 12));
            this.theme = theme;
            setOpaque(true);
            setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableQuality(g2);
            SaoTheme t = theme.get();
            int w = getWidth();
            int h = getHeight();
            g2.setPaint(new GradientPaint(0, 0, t.bgTop, 0, h, t.bgBottom));
            g2.fillRect(0, 0, w, h);

            if (w > 20) {
                float radius = Math.max(220f, w * 0.65f);
                RadialGradientPaint glow = new RadialGradientPaint(
                        new Point2D.Float(w * 0.22f, -20f),
                        radius,
                        new float[] { 0f, 1f },
                        new Color[] { t.ambientGlow, new Color(t.ambientGlow.getRed(), t.ambientGlow.getGreen(), t.ambientGlow.getBlue(), 0) });
                g2.setPaint(glow);
                g2.fillRect(0, 0, w, Math.min(h, 240));

                // Top thin SAO HUD accent shimmer line
                GradientPaint topBar = new GradientPaint(
                        0, 0, withAlpha(t.accent, 0),
                        w * 0.35f, 0, withAlpha(t.accent, 150));
                g2.setPaint(topBar);
                g2.fillRect(0, 0, (int) (w * 0.5f), 2);
                GradientPaint topBarRight = new GradientPaint(
                        w * 0.35f, 0, withAlpha(t.accent, 150),
                        w, 0, withAlpha(t.accent, 0));
                g2.setPaint(topBarRight);
                g2.fillRect((int) (w * 0.35f), 0, w - (int) (w * 0.35f), 2);
            }
            g2.dispose();
        }
    }

    /** 16px rounded elevated card panel with soft surface gradient and inner top highlight. */
    public static final class RoundedCardPanel extends JPanel {
        private final Supplier<SaoTheme> theme;
        private final int arc = 16;

        public RoundedCardPanel(Supplier<SaoTheme> theme, Insets padding) {
            this.theme = theme;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(padding.top, padding.left, padding.bottom, padding.right));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableQuality(g2);
            SaoTheme t = theme.get();
            int w = getWidth();
            int h = getHeight();

            RoundRectangle2D.Float shape = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, arc, arc);
            g2.setPaint(new GradientPaint(0, 0, t.cardTop, 0, h, t.cardBottom));
            g2.fill(shape);

            // Top inner sheen
            g2.setColor(t.cardHighlight);
            g2.drawLine(arc / 2, 1, w - arc / 2, 1);

            g2.setColor(t.cardBorder);
            g2.setStroke(new BasicStroke(1f));
            g2.draw(shape);
            g2.dispose();
        }
    }

    /** Rounded pill badge (e.g. version tag). */
    public static final class PillBadge extends JComponent {
        private final String text;
        private final Supplier<SaoTheme> theme;

        public PillBadge(String text, Supplier<SaoTheme> theme) {
            this.text = text;
            this.theme = theme;
            setFont(FONT_CHIP_KEY);
            setOpaque(false);
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.stringWidth(text) + 16, 20);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableQuality(g2);
            SaoTheme t = theme.get();
            int w = getWidth();
            int h = getHeight();
            g2.setColor(t.accentSoftBg);
            g2.fillRoundRect(0, 0, w, h, h, h);
            g2.setColor(t.accentSoftBorder);
            g2.drawRoundRect(0, 0, w - 1, h - 1, h, h);
            g2.setFont(getFont());
            g2.setColor(t.accent);
            FontMetrics fm = g2.getFontMetrics();
            int tx = (w - fm.stringWidth(text)) / 2;
            int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
            g2.drawString(text, tx, ty);
            g2.dispose();
        }
    }

    /** Section title with glowing SAO gold left accent bar. */
    public static final class SectionHeader extends JComponent {
        private final String title;
        private final Supplier<SaoTheme> theme;

        public SectionHeader(String title, Supplier<SaoTheme> theme) {
            this.title = title;
            this.theme = theme;
            setFont(FONT_SECTION);
            setOpaque(false);
            setAlignmentX(0f);
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.stringWidth(title) + 20, 18);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableQuality(g2);
            SaoTheme t = theme.get();
            int h = getHeight();
            int barH = 12;
            int barY = (h - barH) / 2;
            g2.setPaint(new GradientPaint(0, barY, t.accentTop, 0, barY + barH, t.accentBottom));
            g2.fillRoundRect(0, barY, 3, barH, 3, 3);

            g2.setFont(getFont());
            g2.setColor(t.muted);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(title, 10, (h - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }

    /** Pill-shaped live status indicator with glowing status dot. */
    public static final class StatusBadge extends JComponent {
        private final Supplier<SaoTheme> theme;
        private String text = "Ready";
        private String kind = "warn";

        public StatusBadge(Supplier<SaoTheme> theme) {
            this.theme = theme;
            setFont(FONT_STATUS);
            setOpaque(false);
        }

        public void setStatus(String text, String kind) {
            this.text = text;
            this.kind = kind;
            revalidate();
            repaint();
        }

        private Color resolveColor(SaoTheme t) {
            if ("ok".equals(kind)) return t.ok;
            if ("danger".equals(kind)) return t.danger;
            if ("muted".equals(kind)) return t.muted;
            return t.warn;
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.stringWidth(text) + 30, 24);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableQuality(g2);
            SaoTheme t = theme.get();
            Color c = resolveColor(t);
            int w = getWidth();
            int h = getHeight();

            g2.setColor(withAlpha(c, t.isLight ? 24 : 30));
            g2.fillRoundRect(0, 0, w, h, h, h);
            g2.setColor(withAlpha(c, t.isLight ? 95 : 105));
            g2.drawRoundRect(0, 0, w - 1, h - 1, h, h);

            int dot = 7;
            int dy = (h - dot) / 2;
            g2.setColor(withAlpha(c, 70));
            g2.fillOval(8, dy - 2, dot + 4, dot + 4);
            g2.setColor(c);
            g2.fillOval(10, dy, dot, dot);

            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(text, 23, (h - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }

    /** Flowy animated pill toggle switch (drop-in JCheckBox replacement). */
    public static final class SaoSwitch extends JCheckBox {
        private final Supplier<SaoTheme> theme;
        private float progress;
        private final Timer animTimer;

        public SaoSwitch(String text, boolean selected, Supplier<SaoTheme> theme) {
            super(text, selected);
            this.theme = theme;
            this.progress = selected ? 1f : 0f;
            setOpaque(false);
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setFont(FONT_UI);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(3, 2, 3, 6));

            this.animTimer = new Timer(15, null);
            this.animTimer.addActionListener(e -> {
                float target = isSelected() ? 1f : 0f;
                float diff = target - progress;
                if (Math.abs(diff) <= 0.08f) {
                    progress = target;
                    animTimer.stop();
                } else {
                    progress += diff * 0.34f;
                }
                repaint();
            });

            addItemListener(e -> {
                if (!animTimer.isRunning()) {
                    animTimer.start();
                }
            });
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            Insets in = getInsets();
            int textW = getText() == null || getText().isEmpty() ? 0 : fm.stringWidth(getText()) + 8;
            return new Dimension(in.left + 32 + textW + in.right, Math.max(24, fm.getHeight() + in.top + in.bottom));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableQuality(g2);
            SaoTheme t = theme.get();
            Insets in = getInsets();
            int h = getHeight();

            int swW = 32;
            int swH = 18;
            int swX = in.left;
            int swY = (h - swH) / 2;

            Color trackColor = blend(t.switchOffBg, t.accent, progress);
            g2.setColor(trackColor);
            g2.fillRoundRect(swX, swY, swW, swH, swH, swH);

            if (getModel().isRollover()) {
                g2.setColor(withAlpha(t.accent, 120));
                g2.drawRoundRect(swX, swY, swW - 1, swH - 1, swH, swH);
            } else if (progress < 0.2f) {
                g2.setColor(t.neutralBorder);
                g2.drawRoundRect(swX, swY, swW - 1, swH - 1, swH, swH);
            }

            int knobSize = 12;
            int knobY = swY + (swH - knobSize) / 2;
            int knobX = swX + 3 + Math.round((swW - knobSize - 6) * progress);
            Color knobColor = blend(t.switchOffKnob, t.accentText, progress);
            g2.setColor(knobColor);
            g2.fillOval(knobX, knobY, knobSize, knobSize);

            String label = getText();
            if (label != null && !label.isEmpty()) {
                g2.setFont(getFont());
                g2.setColor(isEnabled() ? t.text : t.muted);
                FontMetrics fm = g2.getFontMetrics();
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(label, swX + swW + 8, ty);
            }
            g2.dispose();
        }
    }

    /** Sleek rounded button with gradient primary style and crisp neutral/warning styles. */
    public static final class SaoButton extends JButton {
        public enum Kind { PRIMARY, NEUTRAL, WARN }

        private final Kind kind;
        private final Supplier<SaoTheme> theme;
        private final int arc;

        public SaoButton(String text, Kind kind, Supplier<SaoTheme> theme, Insets pad, int arc) {
            super(text);
            this.kind = kind;
            this.theme = theme;
            this.arc = arc;
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setFont(FONT_UI_BOLD);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(pad.top, pad.left, pad.bottom, pad.right));
        }

        public static SaoButton primary(String text, Supplier<SaoTheme> theme) {
            return new SaoButton(text, Kind.PRIMARY, theme, new Insets(7, 15, 7, 15), 10);
        }

        public static SaoButton neutral(String text, Supplier<SaoTheme> theme) {
            return new SaoButton(text, Kind.NEUTRAL, theme, new Insets(6, 12, 6, 12), 10);
        }

        public static SaoButton mini(String text, Kind kind, Supplier<SaoTheme> theme) {
            SaoButton b = new SaoButton(text, kind, theme, new Insets(4, 10, 4, 10), 8);
            b.setFont(FONT_HINT.deriveFont(Font.BOLD));
            return b;
        }

        public static SaoButton warn(String text, Supplier<SaoTheme> theme) {
            SaoButton b = new SaoButton(text, Kind.WARN, theme, new Insets(5, 11, 5, 11), 9);
            b.setFont(FONT_HINT.deriveFont(Font.BOLD));
            return b;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableQuality(g2);
            SaoTheme t = theme.get();
            int w = getWidth();
            int h = getHeight();
            boolean enabled = isEnabled();
            boolean hover = enabled && getModel().isRollover();
            boolean press = enabled && getModel().isPressed();

            Color top;
            Color bot;
            Color border;
            Color fg;

            if (kind == Kind.PRIMARY) {
                top = t.accentTop;
                bot = t.accentBottom;
                border = withAlpha(t.accentTop, 190);
                fg = t.accentText;
            } else if (kind == Kind.WARN) {
                top = t.warn;
                bot = t.warn.darker();
                border = t.warn;
                fg = t.isLight ? Color.WHITE : new Color(20, 22, 28);
            } else {
                top = t.neutralTop;
                bot = t.neutralBottom;
                border = hover ? withAlpha(t.accent, 145) : t.neutralBorder;
                fg = t.neutralText;
            }

            if (!enabled) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.42f));
            } else if (press) {
                top = blend(top, Color.BLACK, 0.14f);
                bot = blend(bot, Color.BLACK, 0.14f);
            } else if (hover) {
                top = blend(top, Color.WHITE, t.isLight ? 0.08f : 0.12f);
                bot = blend(bot, Color.WHITE, t.isLight ? 0.06f : 0.08f);
            }

            RoundRectangle2D.Float rect = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, arc, arc);
            g2.setPaint(new GradientPaint(0, 0, top, 0, h, bot));
            g2.fill(rect);
            g2.setColor(border);
            g2.draw(rect);

            setForeground(fg);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** Styles a JComboBox into a modern rounded dropdown with custom popup & chevron. */
    public static <T> void styleComboBox(JComboBox<T> combo, Supplier<SaoTheme> theme) {
        combo.setOpaque(false);
        combo.setFont(FONT_UI);
        combo.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        combo.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 6));

        boolean[] hover = { false };
        combo.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                hover[0] = true;
                combo.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover[0] = false;
                combo.repaint();
            }
        });

        combo.setRenderer(new ListCellRenderer<T>() {
            private final JLabel lbl = new JLabel();
            {
                lbl.setOpaque(true);
                lbl.setFont(FONT_UI);
                lbl.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
            }

            @Override
            public Component getListCellRendererComponent(
                    JList<? extends T> list, T value, int index, boolean isSelected, boolean cellHasFocus) {
                SaoTheme t = theme.get();
                lbl.setText(value == null ? "" : value.toString());
                if (index < 0) {
                    lbl.setOpaque(false);
                    lbl.setForeground(t.text);
                } else {
                    lbl.setOpaque(true);
                    lbl.setBackground(isSelected ? t.listHover : t.cardBottom);
                    lbl.setForeground(isSelected ? t.accent : t.text);
                }
                return lbl;
            }
        });

        combo.setUI(new BasicComboBoxUI() {
            @Override
            protected JButton createArrowButton() {
                JButton btn = new JButton() {
                    @Override
                    protected void paintComponent(Graphics g) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        enableQuality(g2);
                        SaoTheme t = theme.get();
                        int cx = getWidth() / 2 - 2;
                        int cy = getHeight() / 2;
                        g2.setColor(hover[0] || combo.isPopupVisible() ? t.accent : t.muted);
                        g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g2.drawLine(cx - 4, cy - 2, cx, cy + 2);
                        g2.drawLine(cx, cy + 2, cx + 4, cy - 2);
                        g2.dispose();
                    }
                };
                btn.setOpaque(false);
                btn.setContentAreaFilled(false);
                btn.setBorderPainted(false);
                btn.setFocusPainted(false);
                btn.setPreferredSize(new Dimension(26, 26));
                return btn;
            }

            @Override
            protected ComboPopup createPopup() {
                return new BasicComboPopup(comboBox) {
                    @Override
                    public void show() {
                        SaoTheme t = theme.get();
                        setBorder(BorderFactory.createLineBorder(t.cardBorder, 1));
                        list.setBackground(t.cardBottom);
                        list.setForeground(t.text);
                        if (scroller != null) {
                            scroller.setBorder(BorderFactory.createEmptyBorder());
                            styleScrollPane(scroller, theme);
                        }
                        super.show();
                    }
                };
            }

            @Override
            public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) {
                // Handled in paint()
            }

            @Override
            public void paint(Graphics g, JComponent c) {
                Graphics2D g2 = (Graphics2D) g.create();
                enableQuality(g2);
                SaoTheme t = theme.get();
                int w = c.getWidth();
                int h = c.getHeight();
                RoundRectangle2D.Float r = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, 10, 10);
                g2.setColor(t.inputBg);
                g2.fill(r);
                boolean active = hover[0] || combo.isPopupVisible() || combo.hasFocus();
                g2.setColor(active ? withAlpha(t.accent, 185) : t.inputBorder);
                g2.draw(r);
                g2.dispose();
                super.paint(g, c);
            }
        });
    }

    /** Styles a JSlider with a rounded SAO gold pill track and circular glowing knob. */
    public static void styleSlider(JSlider slider, Supplier<SaoTheme> theme) {
        slider.setOpaque(false);
        slider.setFocusable(false);
        slider.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        boolean[] hover = { false };
        slider.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                hover[0] = true;
                slider.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover[0] = false;
                slider.repaint();
            }
        });

        slider.setUI(new BasicSliderUI(slider) {
            @Override
            protected Dimension getThumbSize() {
                return new Dimension(18, 18);
            }

            @Override
            public void paintTrack(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                enableQuality(g2);
                SaoTheme t = theme.get();
                int trackH = 6;
                int cy = trackRect.y + (trackRect.height - trackH) / 2;
                int x = trackRect.x;
                int w = trackRect.width;

                g2.setColor(t.switchOffBg);
                g2.fillRoundRect(x, cy, w, trackH, trackH, trackH);

                int fillW = Math.max(0, Math.min(w, (thumbRect.x + thumbRect.width / 2) - x));
                if (fillW > 0) {
                    g2.setPaint(new GradientPaint(x, cy, t.accentBottom, x + fillW, cy, t.accentTop));
                    g2.fillRoundRect(x, cy, fillW, trackH, trackH, trackH);
                }
                g2.dispose();
            }

            @Override
            public void paintThumb(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                enableQuality(g2);
                SaoTheme t = theme.get();
                int cx = thumbRect.x + thumbRect.width / 2;
                int cy = thumbRect.y + thumbRect.height / 2;
                if (hover[0] || isDragging()) {
                    g2.setColor(withAlpha(t.accent, 65));
                    g2.fillOval(cx - 9, cy - 9, 18, 18);
                }
                g2.setColor(t.accent);
                g2.fillOval(cx - 6, cy - 6, 12, 12);
                g2.setColor(t.isLight ? Color.WHITE : new Color(255, 250, 235));
                g2.fillOval(cx - 2, cy - 2, 4, 4);
                g2.dispose();
            }

            @Override
            public void paintFocus(Graphics g) {
                // No dotted focus box
            }
        });
    }

    /** Rounded search input with vector magnifying glass, placeholder text, and quick clear button. */
    public static final class SearchField extends JPanel {
        private final JTextField field;
        private final JButton clearMiniBtn;
        private final String placeholder;
        private final Supplier<SaoTheme> theme;
        private boolean focused = false;

        public SearchField(String placeholder, Supplier<SaoTheme> theme) {
            super(new BorderLayout(6, 0));
            this.placeholder = placeholder;
            this.theme = theme;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(5, 30, 5, 8));

            this.field = new JTextField() {
                @Override
                protected void paintComponent(Graphics g) {
                    super.paintComponent(g);
                    if (getText().isEmpty() && !isFocusOwner()) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        enableQuality(g2);
                        g2.setColor(theme.get().muted);
                        g2.setFont(FONT_UI);
                        FontMetrics fm = g2.getFontMetrics();
                        g2.drawString(SearchField.this.placeholder, 1, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                        g2.dispose();
                    }
                }
            };
            this.field.setOpaque(false);
            this.field.setBorder(BorderFactory.createEmptyBorder());
            this.field.setFont(FONT_UI);

            this.clearMiniBtn = new JButton("×") {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    enableQuality(g2);
                    SaoTheme t = theme.get();
                    if (getModel().isRollover()) {
                        g2.setColor(t.listHover);
                        g2.fillOval(1, 1, getWidth() - 2, getHeight() - 2);
                    }
                    g2.setColor(getModel().isRollover() ? t.text : t.muted);
                    g2.setFont(FONT_UI_BOLD);
                    FontMetrics fm = g2.getFontMetrics();
                    g2.drawString("×", (getWidth() - fm.stringWidth("×")) / 2, (getHeight() - fm.getHeight()) / 2 + fm.getAscent() - 1);
                    g2.dispose();
                }
            };
            this.clearMiniBtn.setOpaque(false);
            this.clearMiniBtn.setContentAreaFilled(false);
            this.clearMiniBtn.setBorderPainted(false);
            this.clearMiniBtn.setFocusPainted(false);
            this.clearMiniBtn.setPreferredSize(new Dimension(18, 18));
            this.clearMiniBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            this.clearMiniBtn.setVisible(false);
            this.clearMiniBtn.setToolTipText("Clear search");
            this.clearMiniBtn.addActionListener(e -> {
                field.setText("");
                field.requestFocusInWindow();
            });

            this.field.addFocusListener(new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent e) {
                    focused = true;
                    repaint();
                }

                @Override
                public void focusLost(FocusEvent e) {
                    focused = false;
                    repaint();
                }
            });

            this.field.getDocument().addDocumentListener(new DocumentListener() {
                private void sync() {
                    clearMiniBtn.setVisible(!field.getText().isEmpty());
                    repaint();
                }

                @Override public void insertUpdate(DocumentEvent e) { sync(); }
                @Override public void removeUpdate(DocumentEvent e) { sync(); }
                @Override public void changedUpdate(DocumentEvent e) { sync(); }
            });

            add(this.field, BorderLayout.CENTER);
            add(this.clearMiniBtn, BorderLayout.EAST);
        }

        public JTextField textField() {
            return field;
        }

        public void applyTheme() {
            SaoTheme t = theme.get();
            field.setForeground(t.text);
            field.setCaretColor(t.accent);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableQuality(g2);
            SaoTheme t = theme.get();
            int w = getWidth();
            int h = getHeight();
            RoundRectangle2D.Float r = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, 10, 10);
            g2.setColor(t.inputBg);
            g2.fill(r);
            g2.setColor(focused ? withAlpha(t.accent, 200) : t.inputBorder);
            g2.draw(r);

            // Magnifying glass icon on left
            Color iconCol = focused ? t.accent : t.muted;
            g2.setColor(iconCol);
            g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int cy = h / 2;
            g2.drawOval(10, cy - 6, 9, 9);
            g2.drawLine(18, cy + 2, 22, cy + 6);
            g2.dispose();
        }
    }

    /** Styles a JScrollPane with a slim floating rounded scrollbar and zero ugly arrow buttons. */
    public static void styleScrollPane(JScrollPane scroll, Supplier<SaoTheme> theme) {
        JScrollBar vbar = scroll.getVerticalScrollBar();
        vbar.setOpaque(false);
        vbar.setPreferredSize(new Dimension(9, 0));
        vbar.setUI(new BasicScrollBarUI() {
            private JButton zeroBtn() {
                JButton b = new JButton();
                b.setPreferredSize(new Dimension(0, 0));
                b.setMinimumSize(new Dimension(0, 0));
                b.setMaximumSize(new Dimension(0, 0));
                return b;
            }

            @Override protected JButton createDecreaseButton(int orientation) { return zeroBtn(); }
            @Override protected JButton createIncreaseButton(int orientation) { return zeroBtn(); }

            @Override
            protected void paintTrack(Graphics g, JComponent c, Rectangle trackBounds) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setColor(theme.get().listBg);
                g2.fillRect(trackBounds.x, trackBounds.y, trackBounds.width, trackBounds.height);
                g2.dispose();
            }

            @Override
            protected void paintThumb(Graphics g, JComponent c, Rectangle tb) {
                if (tb.isEmpty() || !scrollbar.isEnabled()) {
                    return;
                }
                Graphics2D g2 = (Graphics2D) g.create();
                enableQuality(g2);
                SaoTheme t = theme.get();
                Color col = isDragging || isThumbRollover() ? withAlpha(t.accent, 195) : t.scrollThumb;
                g2.setColor(col);
                g2.fillRoundRect(tb.x + 2, tb.y + 2, Math.max(4, tb.width - 4), Math.max(12, tb.height - 4), 6, 6);
                g2.dispose();
            }
        });
    }

    /** Compact flowy row of keycap shortcut chips. */
    public static final class HintChipRow extends JPanel {
        public HintChipRow(Supplier<SaoTheme> theme, String[][] pairs) {
            super(new FlowLayout(FlowLayout.LEFT, 6, 3));
            setOpaque(false);
            setAlignmentX(0f);
            for (String[] pair : pairs) {
                add(new HintChip(pair[0], pair[1], theme));
            }
        }
    }

    private static final class HintChip extends JComponent {
        private final String keyText;
        private final String descText;
        private final Supplier<SaoTheme> theme;

        HintChip(String keyText, String descText, Supplier<SaoTheme> theme) {
            this.keyText = keyText;
            this.descText = descText;
            this.theme = theme;
            setOpaque(false);
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fk = getFontMetrics(FONT_CHIP_KEY);
            FontMetrics fd = getFontMetrics(FONT_HINT);
            int w = 10 + fk.stringWidth(keyText) + 10 + fd.stringWidth(descText) + 8;
            return new Dimension(w, 22);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableQuality(g2);
            SaoTheme t = theme.get();
            int h = getHeight();
            FontMetrics fk = g2.getFontMetrics(FONT_CHIP_KEY);
            FontMetrics fd = g2.getFontMetrics(FONT_HINT);

            int keyW = fk.stringWidth(keyText) + 10;
            g2.setColor(t.accentSoftBg);
            g2.fillRoundRect(0, 2, keyW, h - 4, 7, 7);
            g2.setColor(t.accentSoftBorder);
            g2.drawRoundRect(0, 2, keyW - 1, h - 5, 7, 7);

            g2.setFont(FONT_CHIP_KEY);
            g2.setColor(t.accent);
            g2.drawString(keyText, 5, (h - fk.getHeight()) / 2 + fk.getAscent());

            g2.setFont(FONT_HINT);
            g2.setColor(t.muted);
            g2.drawString(descText, keyW + 5, (h - fd.getHeight()) / 2 + fd.getAscent());
            g2.dispose();
        }
    }

    /** Clean empty-state panel shown inside the palette area when no painting JSON is loaded. */
    public static final class EmptyPalettePanel extends JComponent {
        private final Supplier<SaoTheme> theme;

        public EmptyPalettePanel(Supplier<SaoTheme> theme) {
            this.theme = theme;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableQuality(g2);
            SaoTheme t = theme.get();
            int w = getWidth();
            int h = getHeight();

            g2.setColor(t.listBg);
            g2.fillRoundRect(0, 0, w, h, 12, 12);
            g2.setColor(t.cardBorder);
            g2.drawRoundRect(0, 0, w - 1, h - 1, 12, 12);

            int cx = w / 2;
            int cy = h / 2 - 14;

            // Soft glowing circle + vector easel/canvas icon
            g2.setColor(t.accentSoftBg);
            g2.fillOval(cx - 22, cy - 30, 44, 44);
            g2.setColor(t.accentSoftBorder);
            g2.drawOval(cx - 22, cy - 30, 44, 44);

            g2.setColor(t.accent);
            g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawRoundRect(cx - 10, cy - 19, 20, 15, 4, 4);
            g2.drawLine(cx - 6, cy - 4, cx - 9, cy + 4);
            g2.drawLine(cx + 6, cy - 4, cx + 9, cy + 4);
            g2.drawLine(cx, cy - 4, cx, cy + 3);
            g2.drawLine(cx, cy - 22, cx, cy - 19);

            String title = "No painting overlay loaded";
            g2.setFont(FONT_UI_BOLD);
            FontMetrics ft = g2.getFontMetrics();
            g2.setColor(t.text);
            g2.drawString(title, cx - ft.stringWidth(title) / 2, cy + 28);

            String sub = "Copy JSON from SAO Painting Converter & click Paste JSON";
            g2.setFont(FONT_HINT);
            FontMetrics fs = g2.getFontMetrics();
            g2.setColor(t.muted);
            g2.drawString(sub, cx - fs.stringWidth(sub) / 2, cy + 46);
            g2.dispose();
        }
    }
}
