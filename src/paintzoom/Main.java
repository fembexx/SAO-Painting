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
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Main {

    private static final Path OVERLAY_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay.json");
    private static final Path OVERLAY_TMP_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay.json.tmp");
    private static final Path CONFIG_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay-cfg.txt");
    private static final Path CONFIG_TMP_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay-cfg.txt.tmp");
    private static final Pattern INT_W = Pattern.compile("\"w\"\\s*:\\s*(\\d+)");
    private static final Pattern INT_H = Pattern.compile("\"h\"\\s*:\\s*(\\d+)");
    private static final Pattern PIXELS_ARR = Pattern.compile("\"pixels\"\\s*:\\s*\\[");
    private static final Pattern PALETTE_START = Pattern.compile("\"palette\"\\s*:\\s*\\{");
    private static final Pattern PALETTE_ENTRY = Pattern.compile("\"#([0-9a-fA-F]{6})\"\\s*:\\s*\\{([^}]*)\\}");
    private static final Pattern JSON_NAME = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern JSON_RECIPE = Pattern.compile("\"recipe\"\\s*:\\s*\"([^\"]*)\"");

    private static final Font FONT_TITLE = new Font("Segoe UI", Font.BOLD, 18);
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
    private static volatile boolean cfgWriterRunning = false;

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
        public final String displayLabel;
        public final String hex;
        public final int count;
        public boolean selected;

        public ColorEntry(int rgb, String displayLabel, String hex, int count, boolean selected) {
            this.rgb = rgb;
            this.displayLabel = displayLabel;
            this.hex = hex;
            this.count = count;
            this.selected = selected;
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

    private static void createAndShowGui(String pidOverride) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }

        Color bg = new Color(18, 22, 32);
        Color card = new Color(27, 33, 48);
        Color text = new Color(230, 236, 248);
        Color muted = new Color(150, 162, 185);
        Color accent = new Color(56, 189, 248);
        Color danger = new Color(239, 68, 68);
        Color neutral = new Color(51, 65, 85);
        Color okColor = new Color(74, 222, 128);
        Color warnColor = new Color(251, 191, 36);

        JFrame frame = new JFrame("PaintingZoom — SAO Painting Helper");
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.setResizable(true);
        frame.setMinimumSize(new Dimension(450, 490));

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(bg);
        root.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        JPanel header = new JPanel();
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.setBackground(bg);

        JLabel titleLabel = new JLabel("PaintingZoom");
        titleLabel.setFont(FONT_TITLE);
        titleLabel.setForeground(text);

        JLabel subtitleLabel = new JLabel("Auto-uninjects when this window closes");
        subtitleLabel.setFont(FONT_UI);
        subtitleLabel.setForeground(muted);

        header.add(titleLabel);
        header.add(Box.createVerticalStrut(2));
        header.add(subtitleLabel);

        JPanel centerStack = new JPanel(new BorderLayout(0, 10));
        centerStack.setBackground(bg);

        JPanel statusCard = new JPanel();
        statusCard.setLayout(new BoxLayout(statusCard, BoxLayout.Y_AXIS));
        statusCard.setBackground(card);
        statusCard.setAlignmentX(0f);
        statusCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(45, 55, 78)),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));

        JLabel statusLabel = new JLabel("Status: Ready");
        statusLabel.setFont(FONT_STATUS);
        statusLabel.setForeground(warnColor);

        JPanel procRow = new JPanel(new BorderLayout(6, 0));
        procRow.setBackground(card);
        procRow.setAlignmentX(0f);

        DefaultComboBoxModel<ProcessEntry> procModel = new DefaultComboBoxModel<>();
        JComboBox<ProcessEntry> procCombo = new JComboBox<>(procModel);
        procCombo.setFont(FONT_UI);
        procCombo.setPreferredSize(new Dimension(280, 26));

        JButton refreshBtn = styleButton(new JButton("Refresh"), neutral, text);
        refreshBtn.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));

        procRow.add(procCombo, BorderLayout.CENTER);
        procRow.add(refreshBtn, BorderLayout.EAST);

        JLabel infoLabel = new JLabel("<html><body style='width:360px;color:#96A2B9;margin-top:4px'>"
                + "• <b>+ / -</b> or <b>Scroll Wheel</b>: zoom toward mouse cursor<br>"
                + "• <b>Right-Click + Drag</b>: pan around canvas (tap to sample color)<br>"
                + "• <b>Grid: OFF/ON</b> button: pixel-art grid overlay"
                + "</body></html>");
        infoLabel.setFont(FONT_UI);

        statusCard.add(statusLabel);
        statusCard.add(Box.createVerticalStrut(6));
        statusCard.add(procRow);
        statusCard.add(Box.createVerticalStrut(6));
        statusCard.add(infoLabel);

        JPanel overlayCard = new JPanel(new BorderLayout(0, 8));
        overlayCard.setBackground(card);
        overlayCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(45, 55, 78)),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));

        JPanel overlayHeaderStack = new JPanel();
        overlayHeaderStack.setLayout(new BoxLayout(overlayHeaderStack, BoxLayout.Y_AXIS));
        overlayHeaderStack.setBackground(card);

        JPanel overlayTop = new JPanel(new BorderLayout(8, 0));
        overlayTop.setBackground(card);
        overlayTop.setAlignmentX(0f);

        JLabel overlayLabel = new JLabel("Overlay: None loaded");
        overlayLabel.setFont(FONT_UI_BOLD);
        overlayLabel.setForeground(muted);

        JPanel overlayBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        overlayBtns.setBackground(card);
        JButton pasteBtn = styleButton(new JButton("Paste JSON"), accent, new Color(12, 18, 28));
        JButton clearBtn = styleButton(new JButton("Clear"), neutral, text);
        pasteBtn.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
        clearBtn.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
        overlayBtns.add(clearBtn);
        overlayBtns.add(pasteBtn);

        overlayTop.add(overlayLabel, BorderLayout.CENTER);
        overlayTop.add(overlayBtns, BorderLayout.EAST);

        JPanel overlayControls = new JPanel(new BorderLayout(8, 0));
        overlayControls.setBackground(card);
        overlayControls.setAlignmentX(0f);

        JCheckBox showOverlayCheck = new JCheckBox("Show Overlay", true);
        showOverlayCheck.setBackground(card);
        showOverlayCheck.setForeground(text);
        showOverlayCheck.setFocusPainted(false);
        showOverlayCheck.setFont(FONT_UI);

        JPanel opacityRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        opacityRow.setBackground(card);
        JLabel opacityValLabel = new JLabel("Opacity: 45%");
        opacityValLabel.setForeground(muted);
        opacityValLabel.setFont(FONT_UI);
        JSlider opacitySlider = new JSlider(10, 90, 45);
        opacitySlider.setBackground(card);
        opacitySlider.setPreferredSize(new Dimension(120, 20));
        opacityRow.add(opacityValLabel);
        opacityRow.add(opacitySlider);

        overlayControls.add(showOverlayCheck, BorderLayout.WEST);
        overlayControls.add(opacityRow, BorderLayout.EAST);

        JPanel colorHeaderRow = new JPanel(new BorderLayout(6, 0));
        colorHeaderRow.setBackground(card);
        colorHeaderRow.setAlignmentX(0f);

        JLabel colorStatsLabel = new JLabel("Colors: None");
        colorStatsLabel.setForeground(text);
        colorStatsLabel.setFont(FONT_UI_BOLD);

        colorHeaderRow.add(colorStatsLabel, BorderLayout.WEST);

        JPanel colorActionRow = new JPanel(new BorderLayout(6, 0));
        colorActionRow.setBackground(card);
        colorActionRow.setAlignmentX(0f);

        JLabel colorHintLabel = new JLabel("Checkbox: toggle  •  Click color: solo");
        colorHintLabel.setForeground(muted);
        colorHintLabel.setFont(FONT_HINT);

        JPanel colorActionBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        colorActionBtns.setBackground(card);
        JButton prevColorBtn = styleButton(new JButton("<"), neutral, text);
        JButton nextColorBtn = styleButton(new JButton(">"), neutral, text);
        JButton noneColorsBtn = styleButton(new JButton("None"), neutral, text);
        JButton showAllColorsBtn = styleButton(new JButton("Show All"), accent, new Color(12, 18, 28));
        Insets miniPad = new Insets(3, 8, 3, 8);
        prevColorBtn.setBorder(BorderFactory.createEmptyBorder(miniPad.top, 7, miniPad.bottom, 7));
        nextColorBtn.setBorder(BorderFactory.createEmptyBorder(miniPad.top, 7, miniPad.bottom, 7));
        noneColorsBtn.setBorder(BorderFactory.createEmptyBorder(miniPad.top, miniPad.left, miniPad.bottom, miniPad.right));
        showAllColorsBtn.setBorder(BorderFactory.createEmptyBorder(miniPad.top, miniPad.left, miniPad.bottom, miniPad.right));
        prevColorBtn.setEnabled(false);
        nextColorBtn.setEnabled(false);
        noneColorsBtn.setEnabled(false);
        showAllColorsBtn.setEnabled(false);

        colorActionBtns.add(prevColorBtn);
        colorActionBtns.add(nextColorBtn);
        colorActionBtns.add(noneColorsBtn);
        colorActionBtns.add(showAllColorsBtn);

        colorActionRow.add(colorHintLabel, BorderLayout.WEST);
        colorActionRow.add(colorActionBtns, BorderLayout.EAST);

        overlayHeaderStack.add(overlayTop);
        overlayHeaderStack.add(Box.createVerticalStrut(6));
        overlayHeaderStack.add(overlayControls);
        overlayHeaderStack.add(Box.createVerticalStrut(8));
        overlayHeaderStack.add(colorHeaderRow);
        overlayHeaderStack.add(Box.createVerticalStrut(4));
        overlayHeaderStack.add(colorActionRow);

        DefaultListModel<ColorEntry> colorModel = new DefaultListModel<>();
        JList<ColorEntry> colorList = new JList<>(colorModel);
        colorList.setBackground(new Color(18, 22, 32));
        colorList.setForeground(text);
        colorList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        colorList.setCellRenderer(new ColorCellRenderer(new Color(18, 22, 32), new Color(32, 41, 60), accent, text, muted));
        colorList.setFixedCellWidth(200);
        colorList.setFixedCellHeight(26);

        JScrollPane colorScroll = new JScrollPane(colorList);
        colorScroll.setBorder(BorderFactory.createLineBorder(new Color(45, 55, 78)));
        colorScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        colorScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        colorScroll.getVerticalScrollBar().setUnitIncrement(16);
        colorScroll.setPreferredSize(new Dimension(400, 185));

        overlayCard.add(overlayHeaderStack, BorderLayout.NORTH);
        overlayCard.add(colorScroll, BorderLayout.CENTER);

        centerStack.add(statusCard, BorderLayout.NORTH);
        centerStack.add(overlayCard, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setBackground(bg);

        JButton injectBtn = styleButton(new JButton("Inject / Reload"), accent, new Color(12, 18, 28));
        JButton uninjectBtn = styleButton(new JButton("Uninject"), danger, Color.WHITE);
        uninjectBtn.setEnabled(false);

        buttons.add(uninjectBtn);
        buttons.add(injectBtn);

        root.add(header, BorderLayout.NORTH);
        root.add(centerStack, BorderLayout.CENTER);
        root.add(buttons, BorderLayout.SOUTH);

        frame.setContentPane(root);
        frame.setPreferredSize(new Dimension(540, 600));
        frame.pack();
        frame.setLocationRelativeTo(null);

        Runnable syncColorSummaryAndConfig = () -> {
            int total = colorModel.size();
            int selCount = 0;
            for (int i = 0; i < total; i++) {
                if (colorModel.getElementAt(i).selected) {
                    selCount++;
                }
            }
            if (total == 0) {
                colorStatsLabel.setText("Colors: None");
            } else {
                colorStatsLabel.setText("Colors: " + selCount + " / " + total + " shown");
            }
            boolean hasColors = total > 0;
            prevColorBtn.setEnabled(hasColors);
            nextColorBtn.setEnabled(hasColors);
            noneColorsBtn.setEnabled(hasColors);
            showAllColorsBtn.setEnabled(hasColors);

            if (!hasOverlay) {
                return;
            }
            String filterSpec = buildFilterSpec(colorModel.size(), colorModel::getElementAt);
            scheduleConfigWrite(showOverlayCheck.isSelected(), opacitySlider.getValue(), filterSpec);
        };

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
                if (e.getX() <= 26 || e.isControlDown() || e.isShiftDown()) {
                    clicked.selected = !clicked.selected;
                } else {
                    for (int i = 0; i < colorModel.size(); i++) {
                        colorModel.getElementAt(i).selected = (i == idx);
                    }
                }
                colorList.repaint();
                syncColorSummaryAndConfig.run();
            }
        });

        showAllColorsBtn.addActionListener(e -> {
            for (int i = 0; i < colorModel.size(); i++) {
                colorModel.getElementAt(i).selected = true;
            }
            colorList.repaint();
            syncColorSummaryAndConfig.run();
        });

        noneColorsBtn.addActionListener(e -> {
            for (int i = 0; i < colorModel.size(); i++) {
                colorModel.getElementAt(i).selected = false;
            }
            colorList.repaint();
            syncColorSummaryAndConfig.run();
        });

        java.util.function.IntConsumer stepSoloColor = (delta) -> {
            int total = colorModel.size();
            if (total == 0) {
                return;
            }
            int current = -1;
            for (int i = 0; i < total; i++) {
                if (colorModel.getElementAt(i).selected) {
                    current = i;
                    break;
                }
            }
            int next = (current < 0)
                    ? (delta >= 0 ? 0 : total - 1)
                    : (current + delta + total) % total;
            for (int i = 0; i < total; i++) {
                colorModel.getElementAt(i).selected = (i == next);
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
            overlayLabel.setText("Overlay: Reading clipboard...");
            overlayLabel.setForeground(warnColor);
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
                            overlayLabel.setText("Overlay: Invalid clipboard JSON");
                            overlayLabel.setForeground(danger);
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
                    scheduleConfigWrite(true, opacityNow, initialFilter);
                    SwingUtilities.invokeLater(() -> {
                        showOverlayCheck.setSelected(true);
                        colorModel.clear();
                        for (ColorEntry entry : extracted) {
                            colorModel.addElement(entry);
                        }
                        if (!extracted.isEmpty()) {
                            colorList.setSelectedIndex(0);
                            colorList.ensureIndexIsVisible(0);
                        }
                        syncColorSummaryAndConfig.run();
                        overlayLabel.setText("Overlay: " + dimW + " x " + dimH + " loaded");
                        overlayLabel.setForeground(okColor);
                        pasteBtn.setEnabled(true);
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        overlayLabel.setText("Overlay: Clipboard read failed");
                        overlayLabel.setForeground(danger);
                        pasteBtn.setEnabled(true);
                    });
                }
            }, "PaintZoom-Paste").start();
        });

        clearBtn.addActionListener(e -> {
            hasOverlay = false;
            deleteOverlayFiles();
            colorModel.clear();
            syncColorSummaryAndConfig.run();
            overlayLabel.setText("Overlay: None loaded");
            overlayLabel.setForeground(muted);
        });

        showOverlayCheck.addActionListener(e -> syncColorSummaryAndConfig.run());
        opacitySlider.addChangeListener(e -> {
            opacityValLabel.setText("Opacity: " + opacitySlider.getValue() + "%");
            syncColorSummaryAndConfig.run();
        });

        Runnable doInject = () -> {
            if (busy) return;
            busy = true;
            injectBtn.setEnabled(false);
            uninjectBtn.setEnabled(false);
            statusLabel.setText("Status: Injecting...");
            statusLabel.setForeground(warnColor);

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
                            statusLabel.setText("Status: Pick a Minecraft process & click Inject");
                            statusLabel.setForeground(danger);
                            injectBtn.setEnabled(true);
                            uninjectBtn.setEnabled(activePid != null);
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
                        statusLabel.setText("Status: Injected & Active (PID " + finalPid + ")");
                        statusLabel.setForeground(okColor);
                        injectBtn.setEnabled(true);
                        uninjectBtn.setEnabled(true);
                        busy = false;
                    });
                } catch (Throwable t) {
                    t.printStackTrace(System.err);
                    SwingUtilities.invokeLater(() -> {
                        statusLabel.setText("Status: Error — " + t.getClass().getSimpleName());
                        statusLabel.setForeground(danger);
                        injectBtn.setEnabled(true);
                        uninjectBtn.setEnabled(activePid != null);
                        busy = false;
                    });
                }
            }, "PaintZoom-Inject").start();
        };

        Runnable doUninject = () -> {
            if (busy) return;
            busy = true;
            injectBtn.setEnabled(false);
            uninjectBtn.setEnabled(false);
            statusLabel.setText("Status: Uninjecting...");
            statusLabel.setForeground(warnColor);

            new Thread(() -> {
                try {
                    deleteOverlayFiles();
                    hasOverlay = false;
                    uninjectActive();
                    SwingUtilities.invokeLater(() -> {
                        statusLabel.setText("Status: Uninjected (vanilla restored)");
                        statusLabel.setForeground(muted);
                        injectBtn.setEnabled(true);
                        uninjectBtn.setEnabled(false);
                        busy = false;
                    });
                } catch (Throwable t) {
                    t.printStackTrace(System.err);
                    SwingUtilities.invokeLater(() -> {
                        statusLabel.setText("Status: Uninject failed — " + t.getClass().getSimpleName());
                        statusLabel.setForeground(danger);
                        injectBtn.setEnabled(true);
                        uninjectBtn.setEnabled(activePid != null);
                        busy = false;
                    });
                }
            }, "PaintZoom-Uninject").start();
        };

        injectBtn.addActionListener(e -> doInject.run());
        uninjectBtn.addActionListener(e -> doUninject.run());

        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                injectBtn.setEnabled(false);
                uninjectBtn.setEnabled(false);
                deleteOverlayFiles();
                if (activePid != null) {
                    statusLabel.setText("Status: Uninjecting before exit...");
                    statusLabel.setForeground(warnColor);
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
        statusLabel.setText("Status: Searching for Minecraft...");
        statusLabel.setForeground(warnColor);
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

    private static synchronized void scheduleConfigWrite(boolean enabled, int opacity, String filter) {
        cfgEnabled = enabled;
        cfgOpacity = opacity;
        cfgFilter = (filter != null && !filter.isEmpty()) ? filter : "all";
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
                synchronized (Main.class) {
                    if (!cfgDirty) {
                        cfgWriterRunning = false;
                        return;
                    }
                    cfgDirty = false;
                    e = cfgEnabled;
                    o = cfgOpacity;
                    f = cfgFilter;
                }
                writeConfigFile(e, o, f);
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

    private static void writeConfigFile(boolean enabled, int opacity, String filter) {
        writeFileAtomic(
                CONFIG_TMP_FILE,
                CONFIG_FILE,
                "enabled=" + enabled + "\nopacity=" + opacity + "\nfilter=" + filter + "\n");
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
            String label = name + " (" + recipe + ")  (" + count + " px)";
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
            int ri = SAO_DYE_R[i];
            int gi = SAO_DYE_G[i];
            int bi = SAO_DYE_B[i];
            for (int j = i + 1; j < SAO_DYE_NAMES.length; j++) {
                int rj = SAO_DYE_R[j];
                int gj = SAO_DYE_G[j];
                int bj = SAO_DYE_B[j];
                for (int[] ratio : MIX_RATIOS) {
                    int pa = ratio[0];
                    int pb = ratio[1];
                    int tot = pa + pb;
                    int mr = Math.round((ri * pa + rj * pb) / (float) tot);
                    int mg = Math.round((gi * pa + gj * pb) / (float) tot);
                    int mb = Math.round((bi * pa + bj * pb) / (float) tot);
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
        return new String[] { realName, bestRecipe != null ? bestRecipe : "Custom" };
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
        private static final Font FONT_PLAIN = new Font("Consolas", Font.PLAIN, 12);
        private static final Font FONT_BOLD = new Font("Consolas", Font.BOLD, 12);
        private static final BasicStroke CHECK_STROKE = new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        private static final Color CHECK_MARK = new Color(12, 18, 28);
        private static final Color BOX_EMPTY = new Color(75, 90, 120);
        private static final Color SWATCH_EDGE = new Color(255, 255, 255, 80);
        private static final Color FOCUS_EDGE = new Color(56, 189, 248, 45);
        private final Color bg;
        private final Color hoverBg;
        private final Color accent;
        private final Color text;
        private final Color muted;
        private ColorEntry item;
        private boolean focusedRow;

        ColorCellRenderer(Color bg, Color hoverBg, Color accent, Color text, Color muted) {
            this.bg = bg;
            this.hoverBg = hoverBg;
            this.accent = accent;
            this.text = text;
            this.muted = muted;
            setOpaque(true);
            setFont(FONT_PLAIN);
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
            setBackground(isSelected ? hoverBg : bg);
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (item == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int h = getHeight();
            int cbX = 8;
            int cbSize = 14;
            int cbY = Math.max(2, (h - cbSize) / 2);
            if (item.selected) {
                g2.setColor(accent);
                g2.fillRoundRect(cbX, cbY, cbSize, cbSize, 4, 4);
                g2.setColor(CHECK_MARK);
                g2.setStroke(CHECK_STROKE);
                g2.drawLine(cbX + 3, cbY + 7, cbX + 6, cbY + 10);
                g2.drawLine(cbX + 6, cbY + 10, cbX + 11, cbY + 4);
            } else {
                g2.setColor(BOX_EMPTY);
                g2.drawRoundRect(cbX, cbY, cbSize - 1, cbSize - 1, 4, 4);
            }

            int swX = 30;
            int swSize = 16;
            int swY = Math.max(2, (h - swSize) / 2);
            g2.setColor(new Color(item.rgb));
            g2.fillRect(swX, swY, swSize, swSize);
            g2.setColor(SWATCH_EDGE);
            g2.drawRect(swX, swY, swSize - 1, swSize - 1);

            g2.setFont(item.selected ? FONT_BOLD : FONT_PLAIN);
            java.awt.FontMetrics fm = g2.getFontMetrics();
            int textY = (h - fm.getHeight()) / 2 + fm.getAscent();
            g2.setColor(item.selected ? text : muted);
            g2.drawString(item.displayLabel, 54, textY);

            if (focusedRow) {
                g2.setColor(FOCUS_EDGE);
                g2.drawRect(0, 0, getWidth() - 1, h - 1);
            }
        }
    }

    private static void deleteOverlayFiles() {
        try {
            Files.deleteIfExists(OVERLAY_TMP_FILE);
            Files.deleteIfExists(OVERLAY_FILE);
            Files.deleteIfExists(CONFIG_TMP_FILE);
            Files.deleteIfExists(CONFIG_FILE);
        } catch (Exception ignored) {
        }
    }

    private static JButton styleButton(JButton btn, Color bg, Color fg) {
        btn.setBackground(bg);
        btn.setForeground(fg);
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setOpaque(true);
        btn.setFont(FONT_UI_BOLD);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setBorder(BorderFactory.createEmptyBorder(7, 14, 7, 14));
        return btn;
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
