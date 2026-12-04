package paintzoom;

import com.sun.tools.attach.VirtualMachine;
import com.sun.tools.attach.VirtualMachineDescriptor;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    private static volatile String activePid = null;
    private static volatile String activeTempJarPath = null;
    private static volatile boolean busy = false;
    private static volatile boolean hasOverlay = false;
    private static volatile boolean cfgDirty = false;
    private static volatile boolean cfgEnabled = true;
    private static volatile int cfgOpacity = 45;
    private static volatile boolean cfgWriterRunning = false;

    private Main() {}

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
        frame.setResizable(false);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(bg);
        root.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        JPanel header = new JPanel();
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.setBackground(bg);

        JLabel titleLabel = new JLabel("PaintingZoom");
        titleLabel.setFont(new Font("Segoe UI", Font.BOLD, 18));
        titleLabel.setForeground(text);

        JLabel subtitleLabel = new JLabel("Auto-uninjects when this window closes");
        subtitleLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        subtitleLabel.setForeground(muted);

        header.add(titleLabel);
        header.add(Box.createVerticalStrut(2));
        header.add(subtitleLabel);

        JPanel centerStack = new JPanel();
        centerStack.setLayout(new BoxLayout(centerStack, BoxLayout.Y_AXIS));
        centerStack.setBackground(bg);

        JPanel statusCard = new JPanel();
        statusCard.setLayout(new BoxLayout(statusCard, BoxLayout.Y_AXIS));
        statusCard.setBackground(card);
        statusCard.setAlignmentX(0f);
        statusCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(45, 55, 78)),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));

        JLabel statusLabel = new JLabel("Status: Ready");
        statusLabel.setFont(new Font("Segoe UI", Font.BOLD, 13));
        statusLabel.setForeground(warnColor);

        JPanel procRow = new JPanel(new BorderLayout(6, 0));
        procRow.setBackground(card);
        procRow.setAlignmentX(0f);

        DefaultComboBoxModel<ProcessEntry> procModel = new DefaultComboBoxModel<>();
        JComboBox<ProcessEntry> procCombo = new JComboBox<>(procModel);
        procCombo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        procCombo.setPreferredSize(new Dimension(280, 26));

        JButton refreshBtn = styleButton(new JButton("Refresh"), neutral, text);
        refreshBtn.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));

        procRow.add(procCombo, BorderLayout.CENTER);
        procRow.add(refreshBtn, BorderLayout.EAST);

        JLabel infoLabel = new JLabel("<html><body style='width:360px;color:#96A2B9;margin-top:4px'>"
                + "• <b>+ / -</b> or <b>Scroll Wheel</b>: zoom toward mouse cursor<br>"
                + "• <b>Grid: OFF/ON</b> button: pixel-art grid overlay"
                + "</body></html>");
        infoLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));

        statusCard.add(statusLabel);
        statusCard.add(Box.createVerticalStrut(6));
        statusCard.add(procRow);
        statusCard.add(Box.createVerticalStrut(6));
        statusCard.add(infoLabel);

        JPanel overlayCard = new JPanel();
        overlayCard.setLayout(new BoxLayout(overlayCard, BoxLayout.Y_AXIS));
        overlayCard.setBackground(card);
        overlayCard.setAlignmentX(0f);
        overlayCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(45, 55, 78)),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));

        JPanel overlayTop = new JPanel(new BorderLayout(8, 0));
        overlayTop.setBackground(card);
        overlayTop.setAlignmentX(0f);

        JLabel overlayLabel = new JLabel("Overlay: None loaded");
        overlayLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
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
        showOverlayCheck.setFont(new Font("Segoe UI", Font.PLAIN, 12));

        JPanel opacityRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        opacityRow.setBackground(card);
        JLabel opacityValLabel = new JLabel("Opacity: 45%");
        opacityValLabel.setForeground(muted);
        opacityValLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        JSlider opacitySlider = new JSlider(10, 90, 45);
        opacitySlider.setBackground(card);
        opacitySlider.setPreferredSize(new Dimension(120, 20));
        opacityRow.add(opacityValLabel);
        opacityRow.add(opacitySlider);

        overlayControls.add(showOverlayCheck, BorderLayout.WEST);
        overlayControls.add(opacityRow, BorderLayout.EAST);

        overlayCard.add(overlayTop);
        overlayCard.add(Box.createVerticalStrut(6));
        overlayCard.add(overlayControls);

        centerStack.add(statusCard);
        centerStack.add(Box.createVerticalStrut(10));
        centerStack.add(overlayCard);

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
        frame.setPreferredSize(new Dimension(460, 385));
        frame.pack();
        frame.setLocationRelativeTo(null);

        Runnable syncConfigFile = () -> {
            if (!hasOverlay) {
                return;
            }
            scheduleConfigWrite(showOverlayCheck.isSelected(), opacitySlider.getValue());
        };

        Runnable refreshProcesses = () -> new Thread(() -> {
            List<ProcessEntry> entries = listCandidateProcesses();
            SwingUtilities.invokeLater(() -> updateProcessCombo(procCombo, procModel, entries, pidOverride));
        }, "PaintZoom-Refresh").start();

        refreshBtn.addActionListener(e -> refreshProcesses.run());

        pasteBtn.addActionListener(e -> {
            pasteBtn.setEnabled(false);
            overlayLabel.setText("Overlay: Reading clipboard...");
            overlayLabel.setForeground(warnColor);
            boolean enabledNow = showOverlayCheck.isSelected();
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
                    writeFileAtomic(OVERLAY_TMP_FILE, OVERLAY_FILE, textJson);
                    hasOverlay = true;
                    scheduleConfigWrite(true, opacityNow);
                    SwingUtilities.invokeLater(() -> {
                        if (!enabledNow) {
                            showOverlayCheck.setSelected(true);
                        }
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
            overlayLabel.setText("Overlay: None loaded");
            overlayLabel.setForeground(muted);
        });

        showOverlayCheck.addActionListener(e -> syncConfigFile.run());
        opacitySlider.addChangeListener(e -> {
            opacityValLabel.setText("Opacity: " + opacitySlider.getValue() + "%");
            syncConfigFile.run();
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

    private static synchronized void scheduleConfigWrite(boolean enabled, int opacity) {
        cfgEnabled = enabled;
        cfgOpacity = opacity;
        cfgDirty = true;
        if (cfgWriterRunning) {
            return;
        }
        cfgWriterRunning = true;
        Thread t = new Thread(() -> {
            while (true) {
                boolean e;
                int o;
                synchronized (Main.class) {
                    if (!cfgDirty) {
                        cfgWriterRunning = false;
                        return;
                    }
                    cfgDirty = false;
                    e = cfgEnabled;
                    o = cfgOpacity;
                }
                writeConfigFile(e, o);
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

    private static void writeConfigFile(boolean enabled, int opacity) {
        writeFileAtomic(CONFIG_TMP_FILE, CONFIG_FILE, "enabled=" + enabled + "\nopacity=" + opacity + "\n");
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
        btn.setFont(new Font("Segoe UI", Font.BOLD, 12));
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
            String psScript = "Get-CimInstance Win32_Process -Filter \"Name='java.exe' OR Name='javaw.exe'\" "
                    + "| ForEach-Object { \"$($_.ProcessId)|$($_.CommandLine)\" }";
            String encoded = Base64.getEncoder().encodeToString(psScript.getBytes(StandardCharsets.UTF_16LE));
            Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-EncodedCommand", encoded)
                    .redirectErrorStream(true)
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
