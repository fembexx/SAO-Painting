package paintzoom;

import com.sun.tools.attach.VirtualMachine;
import com.sun.tools.attach.VirtualMachineDescriptor;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.prefs.Preferences;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Main {

    private static final String APP_VERSION = "0.5.2";
    private static final String RELEASES_API_URL = "https://api.github.com/repos/fembexx/SAO-Painting/releases/latest";
    private static final String RELEASES_PAGE_URL = "https://github.com/fembexx/SAO-Painting/releases";

    private static final Path OVERLAY_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay.json");
    private static final Path OVERLAY_TMP_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay.json.tmp");
    private static final Path CONFIG_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay-cfg.txt");
    private static final Path CONFIG_TMP_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay-cfg.txt.tmp");
    private static final Path PROGRESS_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-progress.txt");
    private static final Path PROGRESS_TMP_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-progress.txt.tmp");
    private static final Path RECT_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-rect.bin");
    private static final Path RENDER_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-render.bin");
    private static final Path RENDER_TMP_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-render.bin.tmp");
    private static final Pattern INT_W = Pattern.compile("\"w\"\\s*:\\s*(\\d+)");
    private static final Pattern INT_H = Pattern.compile("\"h\"\\s*:\\s*(\\d+)");
    private static final Pattern PIXELS_ARR = Pattern.compile("\"pixels\"\\s*:\\s*\\[");
    private static final Pattern PALETTE_START = Pattern.compile("\"palette\"\\s*:\\s*\\{");
    private static final Pattern PALETTE_ENTRY = Pattern.compile("\"#([0-9a-fA-F]{6})\"\\s*:\\s*\\{([^}]*)\\}");
    private static final Pattern JSON_NAME = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern JSON_RECIPE = Pattern.compile("\"recipe\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern GH_TAG = Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern GH_URL = Pattern.compile("\"html_url\"\\s*:\\s*\"(https://github\\.com/[^\"]+/releases/[^\"]+)\"");

    private static final Font FONT_TITLE = new Font("Segoe UI", Font.BOLD, 18);
    private static final Font FONT_SECTION = new Font("Segoe UI", Font.BOLD, 10);
    private static final Font FONT_STATUS = new Font("Segoe UI", Font.BOLD, 13);
    private static final Font FONT_UI = new Font("Segoe UI", Font.PLAIN, 12);
    private static final Font FONT_UI_BOLD = new Font("Segoe UI", Font.BOLD, 12);
    private static final Font FONT_HINT = new Font("Segoe UI", Font.PLAIN, 11);

    private static volatile String activePid = null;
    private static volatile String activeTempJarPath = null;
    private static volatile boolean busy = false;
    private static volatile boolean hasOverlay = false;
    private static volatile boolean cfgDirty = false;
    private static volatile boolean cfgEnabled = true;
    private static volatile int cfgOpacity = 45;
    private static volatile String cfgFilter = "all";
    private static volatile boolean cfgHideEasel = true;
    private static volatile boolean cfgColorCheck = false;
    private static volatile boolean cfgStreamProof = false;
    private static volatile boolean cfgWriterRunning = false;
    private static JCheckBox streamProofCheck;

    private static final int[] SAO_DYE_ARGB = {
        -856606, -881358, -3908917, -10110758,
        -863159, -6501563, -1269575, -11183770,
        -4670528, -14181729, -7974730, -12164165,
        -7905987, -11503044, -4374207, -14474452
    };
    private static final int[] SAO_DYE_R = new int[16];
    private static final int[] SAO_DYE_G = new int[16];
    private static final int[] SAO_DYE_B = new int[16];
    private static final int[][] MIX_RATIOS = { { 1, 1 }, { 2, 1 }, { 1, 2 }, { 3, 1 }, { 1, 3 } };
    static {
        for (int i = 0; i < SAO_DYE_ARGB.length; i++) {
            int c = SAO_DYE_ARGB[i];
            SAO_DYE_R[i] = (c >>> 16) & 0xFF;
            SAO_DYE_G[i] = (c >>> 8) & 0xFF;
            SAO_DYE_B[i] = c & 0xFF;
        }
    }
    private static final String[] SAO_DYE_NAMES = {
        "White", "Orange", "Magenta", "Light Blue",
        "Yellow", "Lime", "Pink", "Gray",
        "Light Gray", "Cyan", "Purple", "Blue",
        "Brown", "Green", "Red", "Black"
    };

    private Main() {}

    public static final class ColorEntry {
        public final int rgb;
        public final String baseLabel;
        public final String hex;
        public final int count;
        public int remaining;
        public boolean selected;

        public ColorEntry(int rgb, String baseLabel, String hex, int count, boolean selected) {
            this.rgb = rgb;
            this.baseLabel = baseLabel;
            this.hex = hex;
            this.count = count;
            this.remaining = count;
            this.selected = selected;
        }

        public String displayLabel() {
            return baseLabel + "  -  " + remaining + " left / " + count + " px";
        }

        public boolean matchesSearch(String queryLower) {
            if (queryLower == null || queryLower.isEmpty()) {
                return true;
            }
            return baseLabel.toLowerCase().contains(queryLower) || hex.toLowerCase().contains(queryLower);
        }
    }

    public static final class ProcessEntry {
        public final String pid;
        public final String label;
        public final boolean isMinecraft;

        public ProcessEntry(String pid, String label, boolean isMinecraft) {
            this.pid = pid;
            this.label = label;
            this.isMinecraft = isMinecraft;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && "--cli".equals(args[0])) {
            String pidOverride = args.length > 1 ? args[1] : null;
            runCli(pidOverride);
            return;
        }

        String pidOverride = (args.length > 0 && !args[0].isBlank()) ? args[0].trim() : null;
        SwingUtilities.invokeLater(() -> createAndShowGui(pidOverride));
    }

    private static void runCli(String pidOverride) {
        try {
            String pid = (pidOverride != null && !pidOverride.isBlank()) ? pidOverride : findMinecraftPid();
            if (pid == null) {
                System.err.println("Could not find a running Minecraft / NeoForge process.");
                System.exit(1);
                return;
            }
            injectInto(pid);
            System.out.println("Injected PaintingZoom into Minecraft (PID " + pid + ")!");
        } catch (Throwable t) {
            t.printStackTrace(System.err);
            System.exit(1);
        }
    }

    private static final String PREF_THEME_KEY = "saoTheme";

    private static SaoUi.SaoTheme loadSavedTheme() {
        try {
            String saved = Preferences.userNodeForPackage(Main.class).get(PREF_THEME_KEY, "dark");
            return "light".equalsIgnoreCase(saved) ? SaoUi.LIGHT : SaoUi.DARK;
        } catch (Exception ignored) {
            return SaoUi.DARK;
        }
    }

    private static void saveThemePref(SaoUi.SaoTheme theme) {
        try {
            Preferences.userNodeForPackage(Main.class).put(PREF_THEME_KEY, theme.isLight ? "light" : "dark");
        } catch (Exception ignored) {
        }
    }

    private static void createAndShowGui(String pidOverride) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }

        SaoUi.SaoTheme initialTheme = loadSavedTheme();
        SaoUi.SaoTheme[] activeTheme = { initialTheme };
        Supplier<SaoUi.SaoTheme> themeRef = () -> activeTheme[0];

        JFrame frame = new JFrame("PaintingZoom — SAO Painting Helper v" + APP_VERSION);
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.setResizable(true);
        frame.setMinimumSize(new Dimension(560, 640));

        SaoUi.GradientRootPanel root = new SaoUi.GradientRootPanel(themeRef);

        // --- Header ---
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setOpaque(false);

        JPanel brandRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        brandRow.setOpaque(false);

        JPanel brandTextStack = new JPanel();
        brandTextStack.setLayout(new BoxLayout(brandTextStack, BoxLayout.Y_AXIS));
        brandTextStack.setOpaque(false);

        JPanel titleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        titleRow.setOpaque(false);
        titleRow.setAlignmentX(0f);

        JLabel titleLabel = new JLabel("PaintingZoom");
        titleLabel.setFont(SaoUi.FONT_TITLE);

        SaoUi.PillBadge versionPill = new SaoUi.PillBadge("v" + APP_VERSION, themeRef);

        titleRow.add(titleLabel);
        titleRow.add(versionPill);

        JLabel subtitleLabel = new JLabel("Sword Art Offline Painting QoL");
        subtitleLabel.setFont(SaoUi.FONT_HINT);
        subtitleLabel.setBorder(BorderFactory.createEmptyBorder(1, 1, 0, 0));
        subtitleLabel.setAlignmentX(0f);

        brandTextStack.add(titleRow);
        brandTextStack.add(subtitleLabel);

        brandRow.add(brandTextStack);

        SaoUi.SaoButton themeToggleBtn = SaoUi.SaoButton.neutral(
                initialTheme.isLight ? "Dark Mode" : "Light Mode", themeRef);
        themeToggleBtn.setIcon(SaoUi.themeModeIcon(themeRef));
        themeToggleBtn.setIconTextGap(6);
        themeToggleBtn.setFont(SaoUi.FONT_HINT.deriveFont(Font.BOLD));
        themeToggleBtn.setToolTipText("Switch between Sword Art Online Light and Dark themes");

        SaoUi.SaoButton updateBannerBtn = SaoUi.SaoButton.warn("Update available", themeRef);
        updateBannerBtn.setVisible(false);

        JPanel headerRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        headerRight.setOpaque(false);
        headerRight.add(themeToggleBtn);
        headerRight.add(updateBannerBtn);

        header.add(brandRow, BorderLayout.WEST);
        header.add(headerRight, BorderLayout.EAST);

        // --- Center Stack ---
        JPanel centerStack = new JPanel(new BorderLayout(0, 12));
        centerStack.setOpaque(false);

        // 1) Connection Card
        SaoUi.RoundedCardPanel statusCard = new SaoUi.RoundedCardPanel(themeRef, new Insets(12, 14, 12, 14));
        statusCard.setLayout(new BoxLayout(statusCard, BoxLayout.Y_AXIS));
        statusCard.setAlignmentX(0f);

        JPanel connTopRow = new JPanel(new BorderLayout(8, 0));
        connTopRow.setOpaque(false);
        connTopRow.setAlignmentX(0f);

        SaoUi.SectionHeader connSectionLabel = new SaoUi.SectionHeader("CONNECTION", themeRef);
        SaoUi.StatusBadge statusBadge = new SaoUi.StatusBadge(themeRef);
        statusBadge.setStatus("Ready", "warn");

        connTopRow.add(connSectionLabel, BorderLayout.WEST);
        connTopRow.add(statusBadge, BorderLayout.EAST);

        JPanel procRow = new JPanel(new BorderLayout(8, 0));
        procRow.setOpaque(false);
        procRow.setAlignmentX(0f);

        DefaultComboBoxModel<ProcessEntry> procModel = new DefaultComboBoxModel<>();
        JComboBox<ProcessEntry> procCombo = new JComboBox<>(procModel);
        procCombo.setPreferredSize(new Dimension(280, 32));
        SaoUi.styleComboBox(procCombo, themeRef);

        SaoUi.SaoButton refreshBtn = SaoUi.SaoButton.neutral("Refresh", themeRef);

        procRow.add(procCombo, BorderLayout.CENTER);
        procRow.add(refreshBtn, BorderLayout.EAST);

        JPanel statusToggles = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 0));
        statusToggles.setOpaque(false);
        statusToggles.setAlignmentX(0f);

        SaoUi.SaoSwitch hideEaselCheck = new SaoUi.SaoSwitch("Hide Easel Wood", true, themeRef);
        hideEaselCheck.setToolTipText("Hides the wooden easel frame and stand while painting");

        SaoUi.SaoSwitch alwaysOnTopCheck = new SaoUi.SaoSwitch("Always on Top", false, themeRef);
        alwaysOnTopCheck.addActionListener(e -> frame.setAlwaysOnTop(alwaysOnTopCheck.isSelected()));

        statusToggles.add(hideEaselCheck);
        statusToggles.add(alwaysOnTopCheck);

        SaoUi.HintChipRow hintRow = new SaoUi.HintChipRow(themeRef, new String[][] {
            { "Scroll / ±", "Zoom" },
            { "Right-Drag", "Pan" },
            { "Right-Tap", "Eyedropper" },
            { "Grid", "Pixel Grid" }
        });

        statusCard.add(connTopRow);
        statusCard.add(Box.createVerticalStrut(8));
        statusCard.add(procRow);
        statusCard.add(Box.createVerticalStrut(8));
        statusCard.add(statusToggles);
        statusCard.add(Box.createVerticalStrut(4));
        statusCard.add(hintRow);

        // 2) Image Overlay & Palette Card
        SaoUi.RoundedCardPanel overlayCard = new SaoUi.RoundedCardPanel(themeRef, new Insets(12, 14, 12, 14));
        overlayCard.setLayout(new BorderLayout(0, 10));

        JPanel overlayHeaderStack = new JPanel();
        overlayHeaderStack.setLayout(new BoxLayout(overlayHeaderStack, BoxLayout.Y_AXIS));
        overlayHeaderStack.setOpaque(false);

        JPanel overlayTop = new JPanel(new BorderLayout(8, 0));
        overlayTop.setOpaque(false);
        overlayTop.setAlignmentX(0f);

        JPanel overlayTitleLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        overlayTitleLeft.setOpaque(false);
        SaoUi.SectionHeader overlaySectionLabel = new SaoUi.SectionHeader("IMAGE OVERLAY", themeRef);
        SaoUi.StatusBadge overlayBadge = new SaoUi.StatusBadge(themeRef);
        overlayBadge.setStatus("None loaded", "muted");
        overlayTitleLeft.add(overlaySectionLabel);
        overlayTitleLeft.add(overlayBadge);

        JPanel overlayBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        overlayBtns.setOpaque(false);
        SaoUi.SaoButton clearBtn = SaoUi.SaoButton.neutral("Clear", themeRef);
        SaoUi.SaoButton pasteBtn = SaoUi.SaoButton.primary("Paste JSON", themeRef);
        overlayBtns.add(clearBtn);
        overlayBtns.add(pasteBtn);

        overlayTop.add(overlayTitleLeft, BorderLayout.WEST);
        overlayTop.add(overlayBtns, BorderLayout.EAST);

        JPanel overlayToggles = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        overlayToggles.setOpaque(false);
        overlayToggles.setAlignmentX(0f);

        SaoUi.SaoSwitch showOverlayCheck = new SaoUi.SaoSwitch("Show Overlay", true, themeRef);
        SaoUi.SaoSwitch colorCheckBox = new SaoUi.SaoSwitch("Color Check", false, themeRef);
        colorCheckBox.setToolTipText("Clear = right color  •  Yellow = close  •  Red = wrong color");

        streamProofCheck = new SaoUi.SaoSwitch("Hide in Screen Share", false, themeRef);
        streamProofCheck.setToolTipText("Hides the pixel overlay from Discord, OBS, and Windows screen capture");

        overlayToggles.add(showOverlayCheck);
        overlayToggles.add(colorCheckBox);
        overlayToggles.add(streamProofCheck);

        JPanel opacityRow = new JPanel(new BorderLayout(10, 0));
        opacityRow.setOpaque(false);
        opacityRow.setAlignmentX(0f);
        opacityRow.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        JLabel opacityTitleLabel = new JLabel("Overlay Opacity");
        opacityTitleLabel.setFont(SaoUi.FONT_UI);
        JLabel opacityValLabel = new JLabel("45%");
        opacityValLabel.setFont(SaoUi.FONT_UI_BOLD);
        opacityValLabel.setPreferredSize(new Dimension(36, 20));
        JSlider opacitySlider = new JSlider(10, 90, 45);
        opacitySlider.setPreferredSize(new Dimension(180, 22));
        SaoUi.styleSlider(opacitySlider, themeRef);
        opacityRow.add(opacityTitleLabel, BorderLayout.WEST);
        opacityRow.add(opacitySlider, BorderLayout.CENTER);
        opacityRow.add(opacityValLabel, BorderLayout.EAST);

        JComponent sectionDivider = new JComponent() {
            @Override
            public Dimension getPreferredSize() {
                return new Dimension(10, 1);
            }

            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(themeRef.get().cardBorder);
                g.fillRect(0, 0, getWidth(), 1);
            }
        };
        sectionDivider.setAlignmentX(0f);

        JPanel colorHeaderRow = new JPanel(new BorderLayout(6, 0));
        colorHeaderRow.setOpaque(false);
        colorHeaderRow.setAlignmentX(0f);

        JPanel colorMetaLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        colorMetaLeft.setOpaque(false);
        JLabel colorStatsLabel = new JLabel("Colors: None");
        colorStatsLabel.setFont(SaoUi.FONT_UI_BOLD);
        JLabel colorHintLabel = new JLabel("•  Box: toggle   Row: solo");
        colorHintLabel.setFont(SaoUi.FONT_HINT);
        colorMetaLeft.add(colorStatsLabel);
        colorMetaLeft.add(colorHintLabel);

        JLabel progressStatsLabel = new JLabel("");
        progressStatsLabel.setFont(SaoUi.FONT_UI_BOLD);

        colorHeaderRow.add(colorMetaLeft, BorderLayout.WEST);
        colorHeaderRow.add(progressStatsLabel, BorderLayout.EAST);

        JPanel toolbarRow = new JPanel(new BorderLayout(8, 0));
        toolbarRow.setOpaque(false);
        toolbarRow.setAlignmentX(0f);

        SaoUi.SearchField searchBox = new SaoUi.SearchField("Search colors, dye recipes, or #hex...", themeRef);
        JTextField searchField = searchBox.textField();

        JPanel colorActionBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        colorActionBtns.setOpaque(false);
        SaoUi.SaoButton prevColorBtn = SaoUi.SaoButton.mini("‹", SaoUi.SaoButton.Kind.NEUTRAL, themeRef);
        SaoUi.SaoButton nextColorBtn = SaoUi.SaoButton.mini("›", SaoUi.SaoButton.Kind.NEUTRAL, themeRef);
        SaoUi.SaoButton noneColorsBtn = SaoUi.SaoButton.mini("None", SaoUi.SaoButton.Kind.NEUTRAL, themeRef);
        SaoUi.SaoButton showAllColorsBtn = SaoUi.SaoButton.mini("Show All", SaoUi.SaoButton.Kind.PRIMARY, themeRef);
        prevColorBtn.setToolTipText("Previous color (solo)");
        nextColorBtn.setToolTipText("Next color (solo)");
        prevColorBtn.setEnabled(false);
        nextColorBtn.setEnabled(false);
        noneColorsBtn.setEnabled(false);
        showAllColorsBtn.setEnabled(false);

        colorActionBtns.add(prevColorBtn);
        colorActionBtns.add(nextColorBtn);
        colorActionBtns.add(noneColorsBtn);
        colorActionBtns.add(showAllColorsBtn);

        toolbarRow.add(searchBox, BorderLayout.CENTER);
        toolbarRow.add(colorActionBtns, BorderLayout.EAST);

        overlayHeaderStack.add(overlayTop);
        overlayHeaderStack.add(Box.createVerticalStrut(6));
        overlayHeaderStack.add(overlayToggles);
        overlayHeaderStack.add(Box.createVerticalStrut(4));
        overlayHeaderStack.add(opacityRow);
        overlayHeaderStack.add(Box.createVerticalStrut(8));
        overlayHeaderStack.add(sectionDivider);
        overlayHeaderStack.add(Box.createVerticalStrut(8));
        overlayHeaderStack.add(colorHeaderRow);
        overlayHeaderStack.add(Box.createVerticalStrut(6));
        overlayHeaderStack.add(toolbarRow);

        List<ColorEntry> allColorEntries = new ArrayList<>();
        DefaultListModel<ColorEntry> colorModel = new DefaultListModel<>();
        JList<ColorEntry> colorList = new JList<>(colorModel);
        colorList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        ColorCellRenderer colorRenderer = new ColorCellRenderer(themeRef);
        colorList.setCellRenderer(colorRenderer);
        colorList.setFixedCellWidth(200);
        colorList.setFixedCellHeight(32);

        JScrollPane colorScroll = new JScrollPane(colorList);
        colorScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        colorScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        colorScroll.getVerticalScrollBar().setUnitIncrement(16);
        SaoUi.styleScrollPane(colorScroll, themeRef);

        CardLayout paletteCardsLayout = new CardLayout();
        JPanel paletteDeck = new JPanel(paletteCardsLayout);
        paletteDeck.setOpaque(false);
        paletteDeck.setPreferredSize(new Dimension(540, 295));
        SaoUi.EmptyPalettePanel emptyPalettePanel = new SaoUi.EmptyPalettePanel(themeRef);
        paletteDeck.add(emptyPalettePanel, "empty");
        paletteDeck.add(colorScroll, "list");
        paletteCardsLayout.show(paletteDeck, "empty");

        overlayCard.add(overlayHeaderStack, BorderLayout.NORTH);
        overlayCard.add(paletteDeck, BorderLayout.CENTER);

        centerStack.add(statusCard, BorderLayout.NORTH);
        centerStack.add(overlayCard, BorderLayout.CENTER);

        // --- Footer Bar ---
        JPanel footer = new JPanel(new BorderLayout(10, 0));
        footer.setOpaque(false);

        JLabel footerHintLabel = new JLabel("Auto-detaches cleanly from Minecraft on exit");
        footerHintLabel.setFont(SaoUi.FONT_HINT);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        SaoUi.SaoButton injectBtn = SaoUi.SaoButton.primary("Inject into Minecraft", themeRef);
        buttons.add(injectBtn);

        footer.add(footerHintLabel, BorderLayout.WEST);
        footer.add(buttons, BorderLayout.EAST);

        root.add(header, BorderLayout.NORTH);
        root.add(centerStack, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);

        Runnable applyTheme = () -> {
            SaoUi.SaoTheme t = activeTheme[0];
            titleLabel.setForeground(t.text);
            subtitleLabel.setForeground(t.muted);
            themeToggleBtn.setText(t.isLight ? "Dark Mode" : "Light Mode");

            opacityTitleLabel.setForeground(t.muted);
            opacityValLabel.setForeground(t.accent);
            colorStatsLabel.setForeground(t.text);
            colorHintLabel.setForeground(t.muted);
            progressStatsLabel.setForeground(t.ok);
            footerHintLabel.setForeground(t.muted);

            searchBox.applyTheme();
            colorList.setBackground(t.listBg);
            colorList.setForeground(t.text);
            colorScroll.setBorder(BorderFactory.createLineBorder(t.cardBorder));
            colorScroll.getViewport().setBackground(t.listBg);

            frame.repaint();
        };

        themeToggleBtn.addActionListener(e -> {
            activeTheme[0] = activeTheme[0].isLight ? SaoUi.DARK : SaoUi.LIGHT;
            saveThemePref(activeTheme[0]);
            applyTheme.run();
        });

        applyTheme.run();

        frame.setContentPane(root);
        frame.setPreferredSize(new Dimension(620, 755));
        frame.pack();
        frame.setLocationRelativeTo(null);

        long[] lastProgressMtime = { -1L };
        StreamProofOverlay streamProofOverlay = new StreamProofOverlay();
        streamProofOverlay.setOpacity(opacitySlider.getValue() / 100f);

        Runnable rebuildFilteredModel = () -> {
            String q = searchField.getText() != null ? searchField.getText().trim().toLowerCase() : "";
            colorModel.clear();
            for (ColorEntry entry : allColorEntries) {
                if (entry.matchesSearch(q)) {
                    colorModel.addElement(entry);
                }
            }
            if (!colorModel.isEmpty()) {
                colorList.setSelectedIndex(0);
                colorList.ensureIndexIsVisible(0);
            }
        };

        Runnable syncColorSummaryAndConfig = () -> {
            int total = allColorEntries.size();
            int selCount = 0;
            for (int i = 0; i < total; i++) {
                if (allColorEntries.get(i).selected) {
                    selCount++;
                }
            }
            if (total == 0) {
                colorStatsLabel.setText("Colors: None");
            } else {
                colorStatsLabel.setText("Colors: " + selCount + " / " + total + " shown");
            }
            boolean hasColors = total > 0;
            paletteCardsLayout.show(paletteDeck, hasColors ? "list" : "empty");
            prevColorBtn.setEnabled(hasColors);
            nextColorBtn.setEnabled(hasColors);
            noneColorsBtn.setEnabled(hasColors);
            showAllColorsBtn.setEnabled(hasColors);

            if (!hasOverlay) {
                return;
            }
            String filterSpec = buildFilterSpec(allColorEntries.size(), allColorEntries::get);
            scheduleConfigWrite(
                    showOverlayCheck.isSelected(),
                    opacitySlider.getValue(),
                    filterSpec,
                    hideEaselCheck.isSelected(),
                    colorCheckBox.isSelected(),
                    streamProofCheck.isSelected());
        };

        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                rebuildFilteredModel.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                rebuildFilteredModel.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                rebuildFilteredModel.run();
            }
        });

        colorList.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int idx = colorList.locationToIndex(e.getPoint());
                if (idx < 0 || idx >= colorModel.size()) {
                    return;
                }
                Rectangle bounds = colorList.getCellBounds(idx, idx);
                if (bounds == null || !bounds.contains(e.getPoint())) {
                    return;
                }
                ColorEntry clicked = colorModel.getElementAt(idx);
                if (e.getX() <= 32 || e.isControlDown() || e.isShiftDown()) {
                    clicked.selected = !clicked.selected;
                } else {
                    for (ColorEntry entry : allColorEntries) {
                        entry.selected = (entry == clicked);
                    }
                }
                colorList.repaint();
                syncColorSummaryAndConfig.run();
            }
        });

        showAllColorsBtn.addActionListener(e -> {
            for (ColorEntry entry : allColorEntries) {
                entry.selected = true;
            }
            colorList.repaint();
            syncColorSummaryAndConfig.run();
        });

        noneColorsBtn.addActionListener(e -> {
            for (ColorEntry entry : allColorEntries) {
                entry.selected = false;
            }
            colorList.repaint();
            syncColorSummaryAndConfig.run();
        });

        java.util.function.IntConsumer stepSoloColor = (delta) -> {
            int visTotal = colorModel.size();
            if (visTotal == 0) {
                return;
            }
            int current = -1;
            for (int i = 0; i < visTotal; i++) {
                if (colorModel.getElementAt(i).selected) {
                    current = i;
                    break;
                }
            }
            int next = (current < 0)
                    ? (delta >= 0 ? 0 : visTotal - 1)
                    : (current + delta + visTotal) % visTotal;
            ColorEntry targetEntry = colorModel.getElementAt(next);
            for (ColorEntry entry : allColorEntries) {
                entry.selected = (entry == targetEntry);
            }
            colorList.setSelectedIndex(next);
            colorList.ensureIndexIsVisible(next);
            colorList.repaint();
            syncColorSummaryAndConfig.run();
        };

        prevColorBtn.addActionListener(e -> stepSoloColor.accept(-1));
        nextColorBtn.addActionListener(e -> stepSoloColor.accept(1));

        Runnable refreshProcesses = () -> new Thread(() -> {
            List<ProcessEntry> entries = listCandidateProcesses();
            SwingUtilities.invokeLater(() -> updateProcessCombo(procCombo, procModel, entries, pidOverride));
        }, "PaintZoom-Refresh").start();

        refreshBtn.addActionListener(e -> refreshProcesses.run());

        pasteBtn.addActionListener(e -> {
            pasteBtn.setEnabled(false);
            overlayBadge.setStatus("Reading clipboard...", "warn");
            int opacityNow = opacitySlider.getValue();

            new Thread(() -> {
                try {
                    Object clip = Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
                    String textJson = clip != null ? clip.toString().trim() : "";
                    Matcher mw = INT_W.matcher(textJson);
                    Matcher mh = INT_H.matcher(textJson);
                    Matcher mp = PIXELS_ARR.matcher(textJson);
                    if (!mw.find() || !mh.find() || !mp.find()) {
                        SwingUtilities.invokeLater(() -> {
                            overlayBadge.setStatus("Invalid clipboard JSON", "danger");
                            pasteBtn.setEnabled(true);
                        });
                        return;
                    }
                    String dimW = mw.group(1);
                    String dimH = mh.group(1);
                    Map<Integer, Integer> rawCounts = countRawColors(textJson, mp.end());
                    Map<Integer, String[]> paletteMeta = parsePaletteMeta(textJson);
                    List<ColorEntry> extracted = buildPaletteEntries(rawCounts, paletteMeta);
                    String initialFilter = buildFilterSpec(extracted.size(), extracted::get);

                    writeFileAtomic(OVERLAY_TMP_FILE, OVERLAY_FILE, textJson);
                    hasOverlay = true;
                    lastProgressMtime[0] = -1L;
                    scheduleConfigWrite(true, opacityNow, initialFilter, hideEaselCheck.isSelected(), colorCheckBox.isSelected(), streamProofCheck.isSelected());
                    SwingUtilities.invokeLater(() -> {
                        showOverlayCheck.setSelected(true);
                        searchField.setText("");
                        allColorEntries.clear();
                        allColorEntries.addAll(extracted);
                        int initTotal = 0;
                        for (ColorEntry entry : extracted) {
                            initTotal += entry.count;
                        }
                        progressStatsLabel.setText("Left: " + initTotal + " / " + initTotal + " px  (0 done)");
                        rebuildFilteredModel.run();
                        syncColorSummaryAndConfig.run();
                        overlayBadge.setStatus(dimW + " × " + dimH + " loaded", "ok");
                        pasteBtn.setEnabled(true);
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        overlayBadge.setStatus("Clipboard read failed", "danger");
                        pasteBtn.setEnabled(true);
                    });
                }
            }, "PaintZoom-Paste").start();
        });

        clearBtn.addActionListener(e -> {
            hasOverlay = false;
            lastProgressMtime[0] = -1L;
            deleteOverlayFiles();
            allColorEntries.clear();
            searchField.setText("");
            colorModel.clear();
            progressStatsLabel.setText("");
            syncColorSummaryAndConfig.run();
            overlayBadge.setStatus("None loaded", "muted");
        });

        hideEaselCheck.addActionListener(e -> scheduleConfigWrite(
                hasOverlay && showOverlayCheck.isSelected(),
                opacitySlider.getValue(),
                hasOverlay ? buildFilterSpec(allColorEntries.size(), allColorEntries::get) : "all",
                hideEaselCheck.isSelected(),
                colorCheckBox.isSelected(),
                streamProofCheck.isSelected()));
        showOverlayCheck.addActionListener(e -> syncColorSummaryAndConfig.run());
        colorCheckBox.addActionListener(e -> syncColorSummaryAndConfig.run());
        streamProofCheck.addActionListener(e -> {
            boolean sp = streamProofCheck.isSelected();
            streamProofOverlay.setOpacity(opacitySlider.getValue() / 100f);
            streamProofOverlay.setEnabled(sp);
            scheduleConfigWrite(
                    hasOverlay && showOverlayCheck.isSelected(),
                    opacitySlider.getValue(),
                    hasOverlay ? buildFilterSpec(allColorEntries.size(), allColorEntries::get) : "all",
                    hideEaselCheck.isSelected(),
                    colorCheckBox.isSelected(),
                    sp);
        });
        opacitySlider.addChangeListener(e -> {
            opacityValLabel.setText(opacitySlider.getValue() + "%");
            streamProofOverlay.setOpacity(opacitySlider.getValue() / 100f);
            syncColorSummaryAndConfig.run();
        });

        Runnable doInject = () -> {
            if (busy) return;
            busy = true;
            injectBtn.setEnabled(false);
            statusBadge.setStatus("Injecting...", "warn");

            new Thread(() -> {
                try {
                    Object selected = procCombo.getSelectedItem();
                    String targetPid = (selected instanceof ProcessEntry pe && !pe.pid.isEmpty()) ? pe.pid : null;
                    if (targetPid == null) {
                        List<ProcessEntry> entries = listCandidateProcesses();
                        SwingUtilities.invokeLater(() -> {
                            procModel.removeAllElements();
                            if (entries.isEmpty()) {
                                procModel.addElement(new ProcessEntry("", "No Java processes found", false));
                            } else {
                                for (ProcessEntry pe : entries) {
                                    procModel.addElement(pe);
                                }
                            }
                        });
                        for (ProcessEntry pe : entries) {
                            if (pe.isMinecraft || (pidOverride != null && pidOverride.equals(pe.pid))) {
                                targetPid = pe.pid;
                                break;
                            }
                        }
                    }

                    if (targetPid == null || targetPid.isEmpty()) {
                        SwingUtilities.invokeLater(() -> {
                            statusBadge.setStatus("Pick a Minecraft process & click Inject", "danger");
                            injectBtn.setEnabled(true);
                            busy = false;
                        });
                        return;
                    }

                    if (activePid != null && !activePid.equals(targetPid)) {
                        try {
                            uninjectActive();
                        } catch (Throwable ignored) {
                        }
                    }

                    injectInto(targetPid);
                    String finalPid = targetPid;
                    SwingUtilities.invokeLater(() -> {
                        statusBadge.setStatus("Injected & Active (PID " + finalPid + ")", "ok");
                        injectBtn.setEnabled(true);
                        busy = false;
                    });
                } catch (Throwable t) {
                    t.printStackTrace(System.err);
                    SwingUtilities.invokeLater(() -> {
                        statusBadge.setStatus("Error — " + t.getClass().getSimpleName(), "danger");
                        injectBtn.setEnabled(true);
                        busy = false;
                    });
                }
            }, "PaintZoom-Inject").start();
        };

        injectBtn.addActionListener(e -> doInject.run());

        Timer progressTimer = new Timer(450, e -> {
            if (!hasOverlay || allColorEntries.isEmpty() || !Files.isRegularFile(PROGRESS_FILE)) {
                return;
            }
            try {
                long mtime = Files.getLastModifiedTime(PROGRESS_FILE).toMillis();
                if (mtime == lastProgressMtime[0]) {
                    return;
                }
                List<String> lines = Files.readAllLines(PROGRESS_FILE, StandardCharsets.UTF_8);
                int totalAll = 0;
                int totalDone = 0;
                int totalLeft = 0;
                Map<Integer, Integer> leftByRgb = new HashMap<>();
                for (String line : lines) {
                    int eq = line.indexOf('=');
                    if (eq <= 0) continue;
                    String k = line.substring(0, eq).trim();
                    String v = line.substring(eq + 1).trim();
                    int val = Integer.parseInt(v);
                    if ("total".equals(k)) totalAll = val;
                    else if ("done".equals(k)) totalDone = val;
                    else if ("left".equals(k)) totalLeft = val;
                    else if (k.length() == 6) {
                        int rgb = parseHex6(k, 0);
                        if (rgb >= 0) {
                            leftByRgb.put(rgb, val);
                        }
                    }
                }
                lastProgressMtime[0] = mtime;
                for (ColorEntry entry : allColorEntries) {
                    entry.remaining = leftByRgb.getOrDefault(entry.rgb, 0);
                }
                progressStatsLabel.setText("Left: " + totalLeft + " / " + totalAll + " px  (" + totalDone + " done)");
                colorList.repaint();
            } catch (Exception ignored) {
            }
        });
        progressTimer.start();

        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                progressTimer.stop();
                streamProofOverlay.dispose();
                injectBtn.setEnabled(false);
                deleteOverlayFiles();
                if (activePid != null) {
                    statusBadge.setStatus("Uninjecting before exit...", "warn");
                    new Thread(() -> {
                        try {
                            uninjectActive();
                        } catch (Throwable ignored) {
                        }
                        SwingUtilities.invokeLater(() -> {
                            frame.dispose();
                            System.exit(0);
                        });
                    }, "PaintZoom-Shutdown").start();
                } else {
                    frame.dispose();
                    System.exit(0);
                }
            }
        });

        frame.setVisible(true);
        checkForUpdatesAsync(frame, updateBannerBtn);
        statusBadge.setStatus("Searching for Minecraft...", "warn");
        injectBtn.setEnabled(false);
        new Thread(() -> {
            List<ProcessEntry> entries = listCandidateProcesses();
            SwingUtilities.invokeLater(() -> {
                updateProcessCombo(procCombo, procModel, entries, pidOverride);
                injectBtn.setEnabled(true);
                doInject.run();
            });
        }, "PaintZoom-Init").start();
    }

    private static void updateProcessCombo(
            JComboBox<ProcessEntry> procCombo,
            DefaultComboBoxModel<ProcessEntry> procModel,
            List<ProcessEntry> entries,
            String pidOverride) {
        Object prev = procCombo.getSelectedItem();
        String prevPid = prev instanceof ProcessEntry pe ? pe.pid : pidOverride;
        procModel.removeAllElements();
        if (entries.isEmpty()) {
            procModel.addElement(new ProcessEntry("", "No Java processes found (start Minecraft, then Refresh)", false));
        } else {
            int selectIdx = 0;
            for (int i = 0; i < entries.size(); i++) {
                ProcessEntry pe = entries.get(i);
                procModel.addElement(pe);
                if (prevPid != null && prevPid.equals(pe.pid)) {
                    selectIdx = i;
                }
            }
            procCombo.setSelectedIndex(selectIdx);
        }
    }

    private static synchronized void scheduleConfigWrite(
            boolean enabled, int opacity, String filter, boolean hideEasel, boolean colorCheck, boolean streamProof) {
        cfgEnabled = enabled;
        cfgOpacity = opacity;
        cfgFilter = (filter != null && !filter.isEmpty()) ? filter : "all";
        cfgHideEasel = hideEasel;
        cfgColorCheck = colorCheck;
        cfgStreamProof = streamProof;
        cfgDirty = true;
        if (cfgWriterRunning) {
            return;
        }
        cfgWriterRunning = true;
        Thread t = new Thread(() -> {
            while (true) {
                boolean e;
                int o;
                String f;
                boolean h;
                boolean c;
                boolean sp;
                synchronized (Main.class) {
                    if (!cfgDirty) {
                        cfgWriterRunning = false;
                        return;
                    }
                    cfgDirty = false;
                    e = cfgEnabled;
                    o = cfgOpacity;
                    f = cfgFilter;
                    h = cfgHideEasel;
                    c = cfgColorCheck;
                    sp = cfgStreamProof;
                }
                writeConfigFile(e, o, f, h, c, sp);
                try {
                    Thread.sleep(40L);
                } catch (InterruptedException ignored) {
                    synchronized (Main.class) {
                        cfgWriterRunning = false;
                    }
                    return;
                }
            }
        }, "PaintZoom-ConfigWriter");
        t.setDaemon(true);
        t.start();
    }

    private static void writeFileAtomic(Path tmpFile, Path targetFile, String content) {
        try {
            Files.writeString(tmpFile, content, StandardCharsets.UTF_8);
            try {
                Files.move(tmpFile, targetFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception atomicFallback) {
                Files.move(tmpFile, targetFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception ignored) {
        }
    }

    private static void writeConfigFile(boolean enabled, int opacity, String filter, boolean hideEasel, boolean colorCheck, boolean streamProof) {
        writeFileAtomic(
                CONFIG_TMP_FILE,
                CONFIG_FILE,
                "enabled=" + enabled
                        + "\nopacity=" + opacity
                        + "\nhideEasel=" + hideEasel
                        + "\ncolorCheck=" + colorCheck
                        + "\nstreamProof=" + streamProof
                        + "\nfilter=" + filter + "\n");
    }

    private static String buildFilterSpec(int total, IntFunction<ColorEntry> at) {
        if (total == 0) {
            return "all";
        }
        int selCount = 0;
        for (int i = 0; i < total; i++) {
            if (at.apply(i).selected) {
                selCount++;
            }
        }
        if (selCount == 0) {
            return "none";
        }
        if (selCount == total) {
            return "all";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < total; i++) {
            ColorEntry ce = at.apply(i);
            if (!ce.selected) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(ce.hex);
        }
        return sb.length() == 0 ? "none" : sb.toString();
    }

    private static Map<Integer, Integer> countRawColors(String json, int arrContentStart) {
        int arrEnd = json.indexOf(']', arrContentStart);
        if (arrEnd < 0) {
            arrEnd = json.length();
        }
        Map<Integer, Integer> counts = new HashMap<>();
        int i = arrContentStart;
        while (i < arrEnd) {
            char ch = json.charAt(i);
            if (ch == '"') {
                int q2 = json.indexOf('"', i + 1);
                if (q2 < 0 || q2 > arrEnd) {
                    break;
                }
                int tokLen = q2 - (i + 1);
                int rgb = -1;
                if (tokLen == 7 && json.charAt(i + 1) == '#') {
                    rgb = parseHex6(json, i + 2);
                } else if (tokLen == 6) {
                    rgb = parseHex6(json, i + 1);
                }
                if (rgb >= 0) {
                    counts.merge(rgb, 1, Integer::sum);
                }
                i = q2 + 1;
            } else {
                i++;
            }
        }
        return counts;
    }

    private static Map<Integer, String[]> parsePaletteMeta(String json) {
        Map<Integer, String[]> meta = new HashMap<>();
        Matcher ps = PALETTE_START.matcher(json);
        if (!ps.find()) {
            return meta;
        }
        int start = ps.end();
        int depth = 1;
        boolean inStr = false;
        boolean esc = false;
        int end = start;
        int len = json.length();
        while (end < len && depth > 0) {
            char ch = json.charAt(end);
            if (esc) {
                esc = false;
            } else if (ch == '\\' && inStr) {
                esc = true;
            } else if (ch == '"') {
                inStr = !inStr;
            } else if (!inStr) {
                if (ch == '{') {
                    depth++;
                } else if (ch == '}') {
                    depth--;
                }
            }
            end++;
        }
        if (end <= start) {
            return meta;
        }
        String block = json.substring(start, end);
        Matcher em = PALETTE_ENTRY.matcher(block);
        while (em.find()) {
            int rgb = parseHex6(em.group(1), 0);
            if (rgb < 0) {
                continue;
            }
            String body = em.group(2);
            Matcher nm = JSON_NAME.matcher(body);
            Matcher rm = JSON_RECIPE.matcher(body);
            String name = nm.find() ? nm.group(1) : null;
            String recipe = rm.find() ? rm.group(1) : null;
            if (name != null && recipe != null && !name.isEmpty() && !recipe.isEmpty()) {
                meta.put(rgb, new String[] { name, recipe });
            }
        }
        return meta;
    }

    private static List<ColorEntry> buildPaletteEntries(Map<Integer, Integer> counts, Map<Integer, String[]> paletteMeta) {
        if (counts == null || counts.isEmpty()) {
            return List.of();
        }
        List<ColorEntry> list = new ArrayList<>(counts.size());
        for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
            int rgb = e.getKey();
            int count = e.getValue();
            String hex6 = String.format("%06x", rgb);
            String[] meta = paletteMeta != null ? paletteMeta.get(rgb) : null;
            String name;
            String recipe;
            if (meta != null) {
                name = meta[0];
                recipe = meta[1];
            } else {
                int r = (rgb >>> 16) & 0xFF;
                int g = (rgb >>> 8) & 0xFF;
                int b = rgb & 0xFF;
                String[] fallback = findBestSaoRecipe(r, g, b);
                name = fallback[0];
                recipe = fallback[1];
            }
            String label = name + " (" + recipe + ")";
            list.add(new ColorEntry(rgb, label, hex6, count, false));
        }
        list.sort((a, b) -> {
            int cmp = Integer.compare(b.count, a.count);
            return cmp != 0 ? cmp : Integer.compare(a.rgb, b.rgb);
        });
        if (!list.isEmpty()) {
            list.get(0).selected = true;
        }
        return list;
    }

    private static String[] findBestSaoRecipe(int r1, int g1, int b1) {
        long bestDist = Long.MAX_VALUE;
        String bestRecipe = null;
        String pureMatchName = null;

        for (int i = 0; i < SAO_DYE_NAMES.length; i++) {
            long dist = redmeanDist(r1, g1, b1, SAO_DYE_R[i], SAO_DYE_G[i], SAO_DYE_B[i]);
            if (dist < bestDist) {
                bestDist = dist;
                bestRecipe = "1 " + SAO_DYE_NAMES[i];
                pureMatchName = SAO_DYE_NAMES[i];
            }
        }

        for (int i = 0; i < SAO_DYE_NAMES.length; i++) {
            double lri = Math.log(Math.max(1e-4, srgbToLinear(SAO_DYE_R[i])));
            double lgi = Math.log(Math.max(1e-4, srgbToLinear(SAO_DYE_G[i])));
            double lbi = Math.log(Math.max(1e-4, srgbToLinear(SAO_DYE_B[i])));
            for (int j = i + 1; j < SAO_DYE_NAMES.length; j++) {
                double lrj = Math.log(Math.max(1e-4, srgbToLinear(SAO_DYE_R[j])));
                double lgj = Math.log(Math.max(1e-4, srgbToLinear(SAO_DYE_G[j])));
                double lbj = Math.log(Math.max(1e-4, srgbToLinear(SAO_DYE_B[j])));
                for (int[] ratio : MIX_RATIOS) {
                    int pa = ratio[0];
                    int pb = ratio[1];
                    double tot = pa + pb;
                    double wa = pa / tot;
                    double wb = pb / tot;
                    int mr = linearToSrgb(Math.exp(wa * lri + wb * lrj));
                    int mg = linearToSrgb(Math.exp(wa * lgi + wb * lgj));
                    int mb = linearToSrgb(Math.exp(wa * lbi + wb * lbj));
                    long dist = redmeanDist(r1, g1, b1, mr, mg, mb);
                    if (dist < bestDist) {
                        bestDist = dist;
                        pureMatchName = null;
                        if (pb > pa) {
                            bestRecipe = pb + " " + SAO_DYE_NAMES[j] + " + " + pa + " " + SAO_DYE_NAMES[i];
                        } else {
                            bestRecipe = pa + " " + SAO_DYE_NAMES[i] + " + " + pb + " " + SAO_DYE_NAMES[j];
                        }
                    }
                }
            }
        }

        String realName = describeColorName(r1, g1, b1, pureMatchName);
        return new String[] { realName, bestRecipe != null ? bestRecipe + ", 100% opacity" : "Custom" };
    }

    private static double srgbToLinear(int c) {
        double n = c / 255.0;
        return n <= 0.04045 ? n / 12.92 : Math.pow((n + 0.055) / 1.055, 2.4);
    }

    private static int linearToSrgb(double x) {
        double n = x <= 0.0031308 ? x * 12.92 : 1.055 * Math.pow(x, 0.4166666666666667) - 0.055;
        return (int) Math.max(0, Math.min(255, Math.round(n * 255.0)));
    }

    private static long redmeanDist(int r1, int g1, int b1, int r2, int g2, int b2) {
        long rMean = (r1 + r2) >> 1;
        long dr = r1 - r2;
        long dg = g1 - g2;
        long db = b1 - b2;
        return (((512L + rMean) * dr * dr) >> 8) + 4L * dg * dg + (((767L - rMean) * db * db) >> 8);
    }

    private static String describeColorName(int r, int g, int b, String pureDyeName) {
        if (pureDyeName != null) {
            return pureDyeName;
        }
        double rn = r / 255.0;
        double gn = g / 255.0;
        double bn = b / 255.0;
        double max = Math.max(rn, Math.max(gn, bn));
        double min = Math.min(rn, Math.min(gn, bn));
        double l = (max + min) / 2.0;
        double d = max - min;
        if (d == 0.0) {
            return neutralName(l);
        }
        double s = d / (1.0 - Math.abs(2.0 * l - 1.0));
        if (s < 0.11) {
            return neutralName(l);
        }
        double hRaw;
        if (max == rn) {
            hRaw = ((gn - bn) / d) % 6.0;
        } else if (max == gn) {
            hRaw = (bn - rn) / d + 2.0;
        } else {
            hRaw = (rn - gn) / d + 4.0;
        }
        int h = (int) Math.round(hRaw * 60.0);
        if (h < 0) h += 360;

        String hueName;
        if (h < 12 || h >= 348) hueName = h >= 348 ? "Crimson" : "Red";
        else if (h < 22) hueName = l < 0.45 ? "Rust" : "Coral";
        else if (h < 36) hueName = (l < 0.42 && s < 0.65) ? "Brown" : "Orange";
        else if (h < 46) hueName = (l < 0.48 && s < 0.55) ? "Tan" : "Amber";
        else if (h < 54) hueName = (l > 0.78 && s < 0.55) ? "Cream" : "Gold";
        else if (h < 68) hueName = "Yellow";
        else if (h < 96) hueName = "Lime";
        else if (h < 152) hueName = "Green";
        else if (h < 176) hueName = "Teal";
        else if (h < 198) hueName = "Cyan";
        else if (h < 216) hueName = "Sky Blue";
        else if (h < 242) hueName = "Blue";
        else if (h < 268) hueName = "Indigo";
        else if (h < 296) hueName = "Purple";
        else if (h < 322) hueName = "Magenta";
        else if (h < 338) hueName = "Pink";
        else hueName = "Rose";

        String prefix = "";
        if (l < 0.24) prefix = "Deep ";
        else if (l < 0.40) prefix = "Dark ";
        else if (l > 0.82) prefix = "Pale ";
        else if (l > 0.68) prefix = s >= 0.55 ? "Light " : "Pastel ";
        else if (s < 0.34) prefix = "Muted ";
        else if (s < 0.52) prefix = "Soft ";
        else if (s >= 0.80 && l >= 0.45 && l <= 0.65) prefix = "Bright ";

        return prefix + hueName;
    }

    private static String neutralName(double l) {
        if (l < 0.14) return "Black";
        if (l < 0.28) return "Charcoal";
        if (l < 0.45) return "Dark Gray";
        if (l < 0.65) return "Gray";
        if (l < 0.82) return "Silver";
        if (l < 0.94) return "Off-White";
        return "White";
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

    private static final class ColorCellRenderer extends JPanel implements ListCellRenderer<ColorEntry> {
        private static final BasicStroke CHECK_STROKE = new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        private final Supplier<SaoUi.SaoTheme> themeRef;
        private ColorEntry item;
        private boolean focusedRow;

        ColorCellRenderer(Supplier<SaoUi.SaoTheme> themeRef) {
            this.themeRef = themeRef;
            setOpaque(false);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(520, 32);
        }

        @Override
        public Component getListCellRendererComponent(
                JList<? extends ColorEntry> list,
                ColorEntry value,
                int index,
                boolean isSelected,
                boolean cellHasFocus) {
            this.item = value;
            this.focusedRow = isSelected;
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (item == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            SaoUi.enableQuality(g2);
            SaoUi.SaoTheme theme = themeRef.get();

            int w = getWidth();
            int h = getHeight();

            // Base background
            g2.setColor(theme.listBg);
            g2.fillRect(0, 0, w, h);

            // Inset flowy pill highlight for selected / focused row
            if (item.selected || focusedRow) {
                g2.setColor(item.selected ? theme.listSelectedBg : theme.listHover);
                g2.fillRoundRect(4, 2, w - 8, h - 4, 9, 9);
                if (item.selected) {
                    g2.setColor(theme.accentSoftBorder);
                    g2.drawRoundRect(4, 2, w - 9, h - 5, 9, 9);
                }
            }

            // Rounded checkbox at x=11 (clickable zone <= 32)
            int cbX = 11;
            int cbSize = 15;
            int cbY = (h - cbSize) / 2;
            if (item.selected) {
                g2.setColor(theme.accent);
                g2.fillRoundRect(cbX, cbY, cbSize, cbSize, 5, 5);
                g2.setColor(theme.checkMark);
                g2.setStroke(CHECK_STROKE);
                g2.drawLine(cbX + 3, cbY + 7, cbX + 6, cbY + 10);
                g2.drawLine(cbX + 6, cbY + 10, cbX + 11, cbY + 4);
            } else {
                g2.setColor(theme.boxEmpty);
                g2.drawRoundRect(cbX, cbY, cbSize - 1, cbSize - 1, 5, 5);
            }

            // Rounded color swatch
            int swX = 34;
            int swSize = 18;
            int swY = (h - swSize) / 2;
            g2.setColor(new Color(item.rgb));
            g2.fillRoundRect(swX, swY, swSize, swSize, 6, 6);
            g2.setColor(theme.swatchEdge);
            g2.drawRoundRect(swX, swY, swSize - 1, swSize - 1, 6, 6);

            // Right-aligned pixel count pill badge
            boolean done = item.remaining == 0;
            String badgeText = done
                    ? ("Done (" + item.count + " px)")
                    : (item.remaining + " left / " + item.count + " px");
            g2.setFont(SaoUi.FONT_CHIP_KEY);
            FontMetrics fBadge = g2.getFontMetrics();
            int badgeW = fBadge.stringWidth(badgeText) + 14;
            int badgeH = 19;
            int badgeX = w - badgeW - 10;
            int badgeY = (h - badgeH) / 2;

            Color badgeColor = done ? theme.ok : (item.selected ? theme.accent : theme.muted);
            g2.setColor(SaoUi.withAlpha(badgeColor, done ? 28 : (item.selected ? 26 : 18)));
            g2.fillRoundRect(badgeX, badgeY, badgeW, badgeH, badgeH, badgeH);
            g2.setColor(SaoUi.withAlpha(badgeColor, done ? 105 : (item.selected ? 95 : 55)));
            g2.drawRoundRect(badgeX, badgeY, badgeW - 1, badgeH - 1, badgeH, badgeH);
            g2.setColor(badgeColor);
            g2.drawString(badgeText, badgeX + 7, badgeY + (badgeH - fBadge.getHeight()) / 2 + fBadge.getAscent());

            // Left label (clipped cleanly before the right badge)
            g2.setFont(item.selected ? SaoUi.FONT_UI_BOLD : SaoUi.FONT_UI);
            FontMetrics fm = g2.getFontMetrics();
            int textX = 60;
            int maxTextW = Math.max(40, badgeX - textX - 10);
            String label = item.baseLabel;
            if (fm.stringWidth(label) > maxTextW) {
                while (label.length() > 4 && fm.stringWidth(label + "…") > maxTextW) {
                    label = label.substring(0, label.length() - 1);
                }
                label = label + "…";
            }
            int textY = (h - fm.getHeight()) / 2 + fm.getAscent();
            g2.setColor(done ? theme.muted : (item.selected ? theme.text : SaoUi.blend(theme.text, theme.muted, 0.35f)));
            g2.drawString(label, textX, textY);

            // Subtle mini progress line on bottom of partially completed rows
            int painted = Math.max(0, item.count - item.remaining);
            if (painted > 0 && item.count > 0) {
                int barX = 60;
                int barMaxW = Math.max(20, w - barX - 12);
                int fillW = Math.round((painted / (float) item.count) * barMaxW);
                g2.setColor(SaoUi.withAlpha(done ? theme.ok : theme.accent, 140));
                g2.fillRoundRect(barX, h - 4, fillW, 2, 2, 2);
            }

            g2.dispose();
        }
    }

    private static void deleteOverlayFiles() {
        try {
            Files.deleteIfExists(OVERLAY_TMP_FILE);
            Files.deleteIfExists(OVERLAY_FILE);
            Files.deleteIfExists(CONFIG_TMP_FILE);
            Files.deleteIfExists(CONFIG_FILE);
            Files.deleteIfExists(PROGRESS_TMP_FILE);
            Files.deleteIfExists(PROGRESS_FILE);
            Files.deleteIfExists(RENDER_TMP_FILE);
            Files.deleteIfExists(RENDER_FILE);
            Files.deleteIfExists(RECT_FILE);
        } catch (Exception ignored) {
        }
    }

    private static JLabel makeSectionHeader(String title, Color fg) {
        JLabel lbl = new JLabel(title);
        lbl.setFont(FONT_SECTION);
        lbl.setForeground(fg);
        lbl.setAlignmentX(0f);
        return lbl;
    }

    private static void checkForUpdatesAsync(JFrame parentFrame, JButton updateBannerBtn) {
        new Thread(() -> {
            try {
                HttpClient client = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(5))
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build();
                HttpRequest req = HttpRequest.newBuilder(URI.create(RELEASES_API_URL))
                        .timeout(Duration.ofSeconds(5))
                        .header("User-Agent", "PaintingZoom/" + APP_VERSION)
                        .header("Accept", "application/vnd.github+json")
                        .GET()
                        .build();
                HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() != 200 || resp.body() == null) {
                    return;
                }
                String body = resp.body();
                Matcher tm = GH_TAG.matcher(body);
                if (!tm.find()) {
                    return;
                }
                String latestTag = tm.group(1).trim();
                if (compareVersions(latestTag, APP_VERSION) <= 0) {
                    return;
                }
                Matcher um = GH_URL.matcher(body);
                String downloadUrl = um.find() ? um.group(1).trim() : RELEASES_PAGE_URL;

                SwingUtilities.invokeLater(() -> {
                    updateBannerBtn.setText("Update: " + latestTag);
                    for (var al : updateBannerBtn.getActionListeners()) {
                        updateBannerBtn.removeActionListener(al);
                    }
                    updateBannerBtn.addActionListener(ev -> openUrl(downloadUrl));
                    updateBannerBtn.setVisible(true);
                    if (updateBannerBtn.getParent() != null) {
                        updateBannerBtn.getParent().revalidate();
                        updateBannerBtn.getParent().repaint();
                    }

                    Object[] options = { "Download Update", "Later" };
                    int choice = JOptionPane.showOptionDialog(
                            parentFrame,
                            "A new update for PaintingZoom is available!\n\n"
                                    + "Current version: v" + APP_VERSION + "\n"
                                    + "Latest version: " + latestTag + "\n\n"
                                    + "Would you like to open the download page?",
                            "PaintingZoom Update Available",
                            JOptionPane.YES_NO_OPTION,
                            JOptionPane.INFORMATION_MESSAGE,
                            null,
                            options,
                            options[0]);
                    if (choice == JOptionPane.YES_OPTION) {
                        openUrl(downloadUrl);
                    }
                });
            } catch (Exception ignored) {
            }
        }, "PaintZoom-UpdateCheck").start();
    }

    private static int compareVersions(String latest, String current) {
        int[] a = parseVersionParts(latest);
        int[] b = parseVersionParts(current);
        int len = Math.max(a.length, b.length);
        for (int i = 0; i < len; i++) {
            int av = i < a.length ? a[i] : 0;
            int bv = i < b.length ? b[i] : 0;
            if (av != bv) {
                return Integer.compare(av, bv);
            }
        }
        return 0;
    }

    private static int[] parseVersionParts(String raw) {
        if (raw == null) {
            return new int[] { 0 };
        }
        String s = raw.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1);
        }
        int dash = s.indexOf('-');
        if (dash >= 0) {
            s = s.substring(0, dash);
        }
        String[] tokens = s.split("\\.");
        int[] nums = new int[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            try {
                nums[i] = Integer.parseInt(tokens[i].replaceAll("[^0-9]", ""));
            } catch (NumberFormatException ignored) {
                nums[i] = 0;
            }
        }
        return nums;
    }

    private static void openUrl(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            }
        } catch (Exception ignored) {
        }
    }

    private static JButton styleButton(JButton btn, Color bg, Color fg) {
        JButton styled = new JButton(btn.getText()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color fill = getBackground();
                if (!isEnabled()) {
                    fill = new Color(fill.getRed(), fill.getGreen(), fill.getBlue(), 95);
                } else if (getModel().isPressed()) {
                    fill = fill.darker();
                } else if (getModel().isRollover()) {
                    fill = new Color(
                            Math.min(255, fill.getRed() + 18),
                            Math.min(255, fill.getGreen() + 18),
                            Math.min(255, fill.getBlue() + 18));
                }
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        styled.setBackground(bg);
        styled.setForeground(fg);
        styled.setFocusPainted(false);
        styled.setBorderPainted(false);
        styled.setContentAreaFilled(false);
        styled.setOpaque(false);
        styled.setRolloverEnabled(true);
        styled.setFont(FONT_UI_BOLD);
        styled.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        styled.setBorder(BorderFactory.createEmptyBorder(7, 14, 7, 14));
        return styled;
    }

    private static synchronized void injectInto(String pid) throws Exception {
        File jarFile = new File(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path tempAgentJar = Files.createTempFile("PaintingZoom-agent-", ".jar");
        Files.copy(jarFile.toPath(), tempAgentJar, StandardCopyOption.REPLACE_EXISTING);
        tempAgentJar.toFile().deleteOnExit();
        String agentJarPath = tempAgentJar.toAbsolutePath().toString();

        VirtualMachine vm = VirtualMachine.attach(pid);
        try {
            vm.loadAgent(agentJarPath, agentJarPath);
        } finally {
            vm.detach();
        }
        activePid = pid;
        activeTempJarPath = agentJarPath;
    }

    private static synchronized void uninjectActive() throws Exception {
        String pid = activePid;
        String agentJar = activeTempJarPath;
        activePid = null;
        activeTempJarPath = null;
        if (pid == null || agentJar == null) {
            return;
        }
        if (!new File(agentJar).isFile()) {
            File jarFile = new File(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            agentJar = jarFile.getAbsolutePath();
        }
        VirtualMachine vm = VirtualMachine.attach(pid);
        try {
            vm.loadAgent(agentJar, "uninject");
        } finally {
            vm.detach();
        }
    }

    private static List<ProcessEntry> listCandidateProcesses() {
        String selfPid = String.valueOf(ProcessHandle.current().pid());
        Map<String, String> byPid = new LinkedHashMap<>();

        for (VirtualMachineDescriptor desc : VirtualMachine.list()) {
            if (!selfPid.equals(desc.id())) {
                byPid.putIfAbsent(desc.id(), desc.displayName() != null ? desc.displayName() : "");
            }
        }

        ProcessHandle.allProcesses().forEach(ph -> {
            String pid = String.valueOf(ph.pid());
            if (selfPid.equals(pid)) {
                return;
            }
            ph.info().commandLine().ifPresent(cmd -> {
                String lower = cmd.toLowerCase();
                if (lower.contains("java")) {
                    String prev = byPid.get(pid);
                    if (prev == null || prev.length() < cmd.length()) {
                        byPid.put(pid, cmd);
                    }
                }
            });
        });

        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            collectWindowsJavaProcesses(selfPid, byPid);
        } else {
            collectUnixJavaProcesses(selfPid, byPid);
        }

        List<ProcessEntry> mcList = new ArrayList<>();
        List<ProcessEntry> otherList = new ArrayList<>();
        for (Map.Entry<String, String> e : byPid.entrySet()) {
            String pid = e.getKey();
            String cmd = e.getValue();
            if (cmd.contains("PaintingZoom") || cmd.contains("StrataClient") || cmd.contains("KeyAuthManager")) {
                continue;
            }
            boolean isMc = isMinecraftCommandLine(cmd);
            String label = formatProcessLabel(pid, cmd, isMc);
            ProcessEntry entry = new ProcessEntry(pid, label, isMc);
            if (isMc) {
                mcList.add(entry);
            } else {
                otherList.add(entry);
            }
        }

        List<ProcessEntry> all = new ArrayList<>(mcList.size() + otherList.size());
        all.addAll(mcList);
        all.addAll(otherList);
        return all;
    }

    private static String formatProcessLabel(String pid, String cmd, boolean isMc) {
        if (isMc) {
            String user = extractFlag(cmd, "--username");
            String ver = extractFlag(cmd, "--fml.mcVersion");
            if (ver == null) ver = extractFlag(cmd, "--version");
            StringBuilder sb = new StringBuilder("PID ").append(pid).append(" — Minecraft");
            if (ver != null) sb.append(' ').append(ver);
            if (user != null) sb.append(" (").append(user).append(')');
            return sb.toString();
        }
        String shortCmd = cmd.trim();
        if (shortCmd.length() > 55) {
            shortCmd = shortCmd.substring(0, 52) + "...";
        }
        return "PID " + pid + (shortCmd.isEmpty() ? "" : " — " + shortCmd);
    }

    private static String extractFlag(String cmd, String flag) {
        int idx = cmd.indexOf(flag + " ");
        if (idx < 0) return null;
        int start = idx + flag.length() + 1;
        while (start < cmd.length() && cmd.charAt(start) == ' ') start++;
        if (start >= cmd.length()) return null;
        int end = cmd.indexOf(' ', start);
        if (end < 0) end = cmd.length();
        String val = cmd.substring(start, end).trim();
        return val.isEmpty() ? null : val;
    }

    private static void collectWindowsJavaProcesses(String selfPid, Map<String, String> byPid) {
        try {
            String psScript = "$ProgressPreference='SilentlyContinue'; "
                    + "Get-CimInstance Win32_Process -Filter \"Name='java.exe' OR Name='javaw.exe'\" "
                    + "| ForEach-Object { \"$($_.ProcessId)|$($_.CommandLine)\" }";
            String encoded = Base64.getEncoder().encodeToString(psScript.getBytes(StandardCharsets.UTF_16LE));
            Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-EncodedCommand", encoded)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    int sep = line.indexOf('|');
                    if (sep <= 0) continue;
                    String pid = line.substring(0, sep).trim();
                    if (selfPid.equals(pid)) continue;
                    String cmd = line.substring(sep + 1);
                    String prev = byPid.get(pid);
                    if (prev == null || prev.length() < cmd.length()) {
                        byPid.put(pid, cmd);
                    }
                }
            } finally {
                p.waitFor();
            }
        } catch (Exception ignored) {
        }
    }

    private static void collectUnixJavaProcesses(String selfPid, Map<String, String> byPid) {
        try {
            Process p = new ProcessBuilder("ps", "-eo", "pid=,args=")
                    .redirectErrorStream(true)
                    .start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    String trimmed = line.trim();
                    int sp = trimmed.indexOf(' ');
                    if (sp <= 0) continue;
                    String pid = trimmed.substring(0, sp).trim();
                    String cmd = trimmed.substring(sp + 1).trim();
                    if (selfPid.equals(pid) || !cmd.toLowerCase().contains("java")) continue;
                    String prev = byPid.get(pid);
                    if (prev == null || prev.length() < cmd.length()) {
                        byPid.put(pid, cmd);
                    }
                }
            } finally {
                p.waitFor();
            }
        } catch (Exception ignored) {
        }
    }

    private static String findMinecraftPid() {
        for (ProcessEntry pe : listCandidateProcesses()) {
            if (pe.isMinecraft) {
                return pe.pid;
            }
        }
        return null;
    }

    private static boolean isMinecraftCommandLine(String cmd) {
        if (cmd == null || cmd.isEmpty()) {
            return false;
        }
        if (cmd.contains("StrataClient") || cmd.contains("KeyAuthManager") || cmd.contains("PaintingZoom")) {
            return false;
        }
        return cmd.contains("net.neoforged.fml.startup.Client")
                || cmd.contains("net.minecraft.client.main.Main")
                || cmd.contains("cpw.mods.bootstraplauncher")
                || cmd.contains("net.fabricmc")
                || (cmd.contains("--gameDir") && cmd.contains("--assetsDir"));
    }
}
