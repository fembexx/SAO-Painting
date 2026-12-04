package paintzoom;

import com.sun.tools.attach.VirtualMachine;
import com.sun.tools.attach.VirtualMachineDescriptor;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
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
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Main {

    private static final Path OVERLAY_FILE = Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-overlay.json");
    private static final Pattern INT_W = Pattern.compile("\"w\"\\s*:\\s*(\\d+)");
    private static final Pattern INT_H = Pattern.compile("\"h\"\\s*:\\s*(\\d+)");
    private static final Pattern PIXELS_ARR = Pattern.compile("\"pixels\"\\s*:\\s*\\[");

    private static volatile String activePid = null;
    private static volatile String activeTempJarPath = null;
    private static volatile boolean busy = false;
    private static volatile String loadedOverlayJson = null;

    private Main() {}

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

        JLabel statusLabel = new JLabel("Status: Searching for Minecraft...");
        statusLabel.setFont(new Font("Segoe UI", Font.BOLD, 13));
        statusLabel.setForeground(warnColor);

        JLabel pidLabel = new JLabel("Target PID: —");
        pidLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        pidLabel.setForeground(muted);

        JLabel infoLabel = new JLabel("<html><body style='width:340px;color:#96A2B9;margin-top:4px'>"
                + "• <b>+ / -</b> or <b>Scroll Wheel</b>: zoom toward mouse cursor<br>"
                + "• <b>Grid: OFF/ON</b> button: pixel-art grid overlay"
                + "</body></html>");
        infoLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));

        statusCard.add(statusLabel);
        statusCard.add(Box.createVerticalStrut(3));
        statusCard.add(pidLabel);
        statusCard.add(Box.createVerticalStrut(4));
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
        frame.setPreferredSize(new Dimension(440, 355));
        frame.pack();
        frame.setLocationRelativeTo(null);

        Runnable syncOverlayFile = () -> {
            String raw = loadedOverlayJson;
            if (raw == null) {
                return;
            }
            writeOverlayFile(raw, showOverlayCheck.isSelected(), opacitySlider.getValue());
        };

        pasteBtn.addActionListener(e -> {
            try {
                Object clip = Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
                String textJson = clip != null ? clip.toString().trim() : "";
                Matcher mw = INT_W.matcher(textJson);
                Matcher mh = INT_H.matcher(textJson);
                Matcher mp = PIXELS_ARR.matcher(textJson);
                if (!mw.find() || !mh.find() || !mp.find()) {
                    overlayLabel.setText("Overlay: Invalid clipboard JSON");
                    overlayLabel.setForeground(danger);
                    return;
                }
                loadedOverlayJson = textJson;
                showOverlayCheck.setSelected(true);
                syncOverlayFile.run();
                overlayLabel.setText("Overlay: " + mw.group(1) + " x " + mh.group(1) + " loaded");
                overlayLabel.setForeground(okColor);
            } catch (Exception ex) {
                overlayLabel.setText("Overlay: Clipboard read failed");
                overlayLabel.setForeground(danger);
            }
        });

        clearBtn.addActionListener(e -> {
            loadedOverlayJson = null;
            deleteOverlayFile();
            overlayLabel.setText("Overlay: None loaded");
            overlayLabel.setForeground(muted);
        });

        showOverlayCheck.addActionListener(e -> syncOverlayFile.run());
        opacitySlider.addChangeListener(e -> {
            opacityValLabel.setText("Opacity: " + opacitySlider.getValue() + "%");
            syncOverlayFile.run();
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
                    String pid = (pidOverride != null && !pidOverride.isBlank()) ? pidOverride : findMinecraftPid();
                    if (pid == null) {
                        SwingUtilities.invokeLater(() -> {
                            statusLabel.setText("Status: Minecraft process not found");
                            statusLabel.setForeground(danger);
                            pidLabel.setText("Target PID: — (start game, then click Inject)");
                            injectBtn.setEnabled(true);
                            uninjectBtn.setEnabled(activePid != null);
                            busy = false;
                        });
                        return;
                    }
                    injectInto(pid);
                    SwingUtilities.invokeLater(() -> {
                        statusLabel.setText("Status: Injected & Active");
                        statusLabel.setForeground(okColor);
                        pidLabel.setText("Target PID: " + pid);
                        injectBtn.setEnabled(true);
                        uninjectBtn.setEnabled(true);
                        busy = false;
                    });
                } catch (Throwable t) {
                    t.printStackTrace(System.err);
                    SwingUtilities.invokeLater(() -> {
                        statusLabel.setText("Status: Error — " + t.getClass().getSimpleName());
                        statusLabel.setForeground(danger);
                        pidLabel.setText(t.getMessage() != null ? t.getMessage() : "Check %TEMP%\\paintzoom-agent.log");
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
                    deleteOverlayFile();
                    uninjectActive();
                    SwingUtilities.invokeLater(() -> {
                        statusLabel.setText("Status: Uninjected (vanilla restored)");
                        statusLabel.setForeground(muted);
                        pidLabel.setText("Target PID: —");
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
                deleteOverlayFile();
                if (activePid != null) {
                    statusLabel.setText("Status: Uninjecting before exit...");
                    statusLabel.setForeground(warnColor);
                    new Thread(() -> {
                        try {
                            uninjectActive();
                        } catch (Throwable ignored) {
                            // Game may already be closed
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
        doInject.run();
    }

    private static void writeOverlayFile(String rawJson, boolean enabled, int opacity) {
        try {
            String trimmed = rawJson.trim();
            if (!trimmed.startsWith("{")) {
                return;
            }
            String patched = "{\"enabled\":" + enabled + ",\"opacity\":" + opacity + "," + trimmed.substring(1);
            Files.writeString(OVERLAY_FILE, patched, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    private static void deleteOverlayFile() {
        try {
            Files.deleteIfExists(OVERLAY_FILE);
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

    private static String findMinecraftPid() {
        String selfPid = String.valueOf(ProcessHandle.current().pid());
        List<VirtualMachineDescriptor> vms = VirtualMachine.list();
        for (VirtualMachineDescriptor desc : vms) {
            if (selfPid.equals(desc.id())) {
                continue;
            }
            if (isMinecraftCommandLine(desc.displayName())) {
                return desc.id();
            }
        }

        String fromProcessHandle = ProcessHandle.allProcesses()
                .filter(ph -> !selfPid.equals(String.valueOf(ph.pid())))
                .filter(ph -> ph.info().commandLine().map(Main::isMinecraftCommandLine).orElse(false))
                .map(ph -> String.valueOf(ph.pid()))
                .findFirst()
                .orElse(null);
        if (fromProcessHandle != null) {
            return fromProcessHandle;
        }

        return findMinecraftPidViaWmi(selfPid);
    }

    private static String findMinecraftPidViaWmi(String selfPid) {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (!os.contains("win")) {
            return null;
        }
        try {
            String psScript = "Get-CimInstance Win32_Process -Filter \"Name='java.exe' OR Name='javaw.exe'\" "
                    + "| ForEach-Object { \"$($_.ProcessId)|$($_.CommandLine)\" }";
            String encoded = Base64.getEncoder().encodeToString(psScript.getBytes(StandardCharsets.UTF_16LE));
            Process p = new ProcessBuilder(
                    "powershell.exe",
                    "-NoProfile",
                    "-EncodedCommand",
                    encoded)
                    .redirectErrorStream(true)
                    .start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    int sep = line.indexOf('|');
                    if (sep <= 0) {
                        continue;
                    }
                    String pid = line.substring(0, sep).trim();
                    if (selfPid.equals(pid)) {
                        continue;
                    }
                    String cmd = line.substring(sep + 1);
                    if (isMinecraftCommandLine(cmd)) {
                        return pid;
                    }
                }
            } finally {
                p.waitFor();
            }
        } catch (Exception ignored) {
            // Fall through if PowerShell/WMI is unavailable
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
