package paintzoom;

import javax.swing.JOptionPane;
import java.awt.GraphicsEnvironment;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

/**
 * Java 8-compatible entry point for PaintingZoom.
 * Avoids cryptic "A Java Exception has occurred" crashes when double-clicked under Java 8/17/21 or JREs:
 * automatically locates and re-launches with a Java 25+ JDK when needed, or displays a clear dialog.
 */
public final class Launcher {

    private Launcher() {}

    public static void main(String[] args) throws Exception {
        boolean isCli = args != null && args.length > 0 && "--cli".equals(args[0]);
        if (isRuntimeCompatible()) {
            Class<?> mainClass = Class.forName("paintzoom.Main");
            Method m = mainClass.getMethod("main", String[].class);
            m.invoke(null, (Object) args);
            return;
        }

        File selfJar = resolveSelfJar();
        if (selfJar != null && selfJar.isFile()) {
            String java25Bin = findCompatibleJava25Binary(!isCli);
            if (java25Bin != null) {
                List<String> cmd = new ArrayList<String>();
                cmd.add(java25Bin);
                cmd.add("-jar");
                cmd.add(selfJar.getAbsolutePath());
                if (args != null) {
                    for (int i = 0; i < args.length; i++) {
                        cmd.add(args[i]);
                    }
                }
                ProcessBuilder pb = new ProcessBuilder(cmd);
                if (isCli) {
                    pb.inheritIO();
                    Process p = pb.start();
                    System.exit(p.waitFor());
                    return;
                }
                pb.start();
                return;
            }
        }

        int feat = parseFeatureVersion(System.getProperty("java.specification.version", "0"));
        boolean hasAttach = hasAttachClass();
        String msg = "PaintingZoom requires a Java 25 JDK (with jdk.attach) to attach to Minecraft.\n\n"
                + "Current Java runtime: " + System.getProperty("java.version", "unknown")
                + " (feature " + feat + ", attach " + (hasAttach ? "present" : "missing") + ")\n"
                + "Java path: " + System.getProperty("java.home", "unknown") + "\n\n"
                + "Fix:\n"
                + "1. Make sure you extracted the entire ZIP before running PaintingZoom.\n"
                + "2. Install Eclipse Temurin / Oracle Java 25 JDK (not JRE-only) from:\n"
                + "   https://adoptium.net/";
        if (isCli || GraphicsEnvironment.isHeadless()) {
            System.err.println(msg);
            System.exit(1);
        } else {
            JOptionPane.showMessageDialog(null, msg, "PaintingZoom — Java 25 JDK Required", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }
    }

    private static boolean isRuntimeCompatible() {
        int feature = parseFeatureVersion(System.getProperty("java.specification.version", "0"));
        return feature >= 25 && hasAttachClass();
    }

    private static boolean hasAttachClass() {
        try {
            Class.forName("com.sun.tools.attach.VirtualMachine", false, Launcher.class.getClassLoader());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int parseFeatureVersion(String spec) {
        if (spec == null || spec.isEmpty()) {
            return 0;
        }
        String s = spec.trim();
        if (s.startsWith("1.")) {
            s = s.substring(2);
        }
        int end = 0;
        while (end < s.length() && Character.isDigit(s.charAt(end))) {
            end++;
        }
        if (end == 0) {
            return 0;
        }
        try {
            return Integer.parseInt(s.substring(0, end));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static File resolveSelfJar() {
        try {
            return new File(Launcher.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (Throwable t) {
            return null;
        }
    }

    private static String findCompatibleJava25Binary(boolean preferJavaw) {
        String os = System.getProperty("os.name", "").toLowerCase();
        boolean isWin = os.contains("win");
        String binName = (isWin && preferJavaw) ? "javaw.exe" : (isWin ? "java.exe" : "java");

        Set<File> roots = new LinkedHashSet<File>();
        addEnvRoot(roots, "JAVA_HOME");
        addEnvRoot(roots, "JDK_HOME");

        String userHome = System.getProperty("user.home", "");
        if (isWin) {
            String[] dirs = new String[] {
                System.getenv("ProgramFiles") + "\\Java",
                System.getenv("ProgramFiles") + "\\Eclipse Adoptium",
                System.getenv("ProgramFiles") + "\\Microsoft",
                System.getenv("ProgramFiles") + "\\Zulu",
                System.getenv("ProgramFiles") + "\\BellSoft",
                System.getenv("ProgramFiles") + "\\Amazon Corretto",
                System.getenv("LOCALAPPDATA") + "\\Programs\\Eclipse Adoptium",
                userHome + "\\.jdks"
            };
            for (int i = 0; i < dirs.length; i++) {
                scanParentForJdks(dirs[i], roots);
            }
        } else if (os.contains("mac")) {
            scanParentForMacJdks("/Library/Java/JavaVirtualMachines", roots);
            scanParentForMacJdks(userHome + "/Library/Java/JavaVirtualMachines", roots);
            scanParentForJdks(userHome + "/.sdkman/candidates/java", roots);
        } else {
            scanParentForJdks("/usr/lib/jvm", roots);
            scanParentForJdks(userHome + "/.jdks", roots);
            scanParentForJdks(userHome + "/.sdkman/candidates/java", roots);
        }

        for (File home : roots) {
            String candidate = checkJdkHome(home, binName, isWin);
            if (candidate != null) {
                return candidate;
            }
        }

        // Also check PATH java
        String fromPath = findOnPath(binName, isWin);
        if (fromPath != null) {
            File binFile = new File(fromPath);
            File home = binFile.getParentFile() != null ? binFile.getParentFile().getParentFile() : null;
            String verified = checkJdkHome(home, binName, isWin);
            if (verified != null) {
                return verified;
            }
        }
        return null;
    }

    private static void addEnvRoot(Set<File> roots, String envName) {
        String val = System.getenv(envName);
        if (val != null && !val.trim().isEmpty()) {
            roots.add(new File(val.trim()));
        }
    }

    private static void scanParentForJdks(String parentPath, Set<File> roots) {
        if (parentPath == null || parentPath.startsWith("null")) {
            return;
        }
        File dir = new File(parentPath);
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (int i = 0; i < children.length; i++) {
            if (children[i].isDirectory()) {
                roots.add(children[i]);
            }
        }
    }

    private static void scanParentForMacJdks(String parentPath, Set<File> roots) {
        File dir = new File(parentPath);
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (int i = 0; i < children.length; i++) {
            if (children[i].isDirectory()) {
                roots.add(new File(children[i], "Contents/Home"));
            }
        }
    }

    private static String checkJdkHome(File home, String binName, boolean isWin) {
        if (home == null || !home.isDirectory()) {
            return null;
        }
        File bin = new File(new File(home, "bin"), binName);
        if (!bin.isFile()) {
            return null;
        }
        int major = readReleaseMajorVersion(new File(home, "release"));
        if (major < 25) {
            return null;
        }
        // Verify jdk.attach capability (either jmod or native attach library or modules check)
        boolean hasAttach = new File(home, "jmods/jdk.attach.jmod").isFile()
                || (isWin && new File(home, "bin/attach.dll").isFile())
                || (!isWin && (new File(home, "lib/libattach.so").isFile() || new File(home, "lib/libattach.dylib").isFile()));
        if (!hasAttach) {
            return null;
        }
        return bin.getAbsolutePath();
    }

    private static int readReleaseMajorVersion(File releaseFile) {
        if (!releaseFile.isFile()) {
            return 0;
        }
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(releaseFile);
            Properties props = new Properties();
            props.load(new InputStreamReader(fis, StandardCharsets.UTF_8));
            String ver = props.getProperty("JAVA_VERSION", "").replace("\"", "");
            return parseFeatureVersion(ver);
        } catch (Exception ignored) {
            return 0;
        } finally {
            if (fis != null) {
                try {
                    fis.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static String findOnPath(String binName, boolean isWin) {
        try {
            Process p = new ProcessBuilder(isWin ? "where" : "which", binName)
                    .redirectErrorStream(true)
                    .start();
            BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
            try {
                String line = br.readLine();
                p.waitFor();
                if (line != null && !line.trim().isEmpty()) {
                    File f = new File(line.trim());
                    if (f.isFile()) {
                        return f.getAbsolutePath();
                    }
                }
            } finally {
                br.close();
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
