package paintzoom;

import java.io.File;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.instrument.Instrumentation;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

/**
 * Thin, stable Java agent shim.
 * Loads Hook, Overlay, and Pan into the bootstrap classloader once, and loads
 * PaintZoomCore plus PaintZoomMapper in a child-first URLClassLoader so a rebuilt JAR
 * can be hot-reloaded or cleanly uninjected without restarting Minecraft.
 */
public final class PaintZoomAgent {

    private static volatile boolean hookBootstrapped = false;
    private static volatile URLClassLoader activeLoader = null;
    private static volatile Object activeCore = null;

    private PaintZoomAgent() {}

    public static synchronized void agentmain(String agentArgs, Instrumentation inst) throws Exception {
        try {
            if (!hookBootstrapped) {
                File hookJar = createBootstrapHookJar();
                inst.appendToBootstrapClassLoaderSearch(new JarFile(hookJar));
                hookBootstrapped = true;
            }

            if ("uninject".equals(agentArgs)) {
                uninstallActive(inst);
                return;
            }

            if (agentArgs == null || agentArgs.isBlank()) {
                throw new IllegalArgumentException("Missing agent jar path argument");
            }
            File coreJar = new File(agentArgs);
            if (!coreJar.isFile()) {
                throw new IllegalArgumentException("Agent jar not found: " + agentArgs);
            }

            uninstallActive(inst);

            ChildFirstLoader loader = new ChildFirstLoader(
                    new URL[] { coreJar.toURI().toURL() },
                    PaintZoomAgent.class.getClassLoader());
            Class<?> coreClass = Class.forName("paintzoom.PaintZoomCore", true, loader);
            Object core = coreClass.getDeclaredConstructor().newInstance();
            coreClass.getMethod("install", Instrumentation.class).invoke(core, inst);

            activeLoader = loader;
            activeCore = core;
        } catch (Throwable t) {
            logError("agentmain failed", t);
            throw t;
        }
    }

    private static void uninstallActive(Instrumentation inst) {
        Object core = activeCore;
        URLClassLoader loader = activeLoader;
        activeCore = null;
        activeLoader = null;

        if (core != null) {
            try {
                core.getClass().getMethod("uninstall", Instrumentation.class).invoke(core, inst);
            } catch (Throwable t) {
                logError("uninstall failed", t);
            }
        }
        if (loader != null) {
            try {
                loader.close();
            } catch (Exception ignored) {
            }
        }
    }

    static void logError(String msg, Throwable t) {
        System.err.println("[PaintingZoom] " + msg + ": " + t);
        t.printStackTrace(System.err);
        try {
            StringWriter sw = new StringWriter();
            sw.append(msg).append('\n');
            t.printStackTrace(new PrintWriter(sw));
            Files.writeString(Path.of(System.getProperty("java.io.tmpdir"), "paintzoom-agent.log"), sw.toString());
        } catch (Exception ignored) {
        }
    }

    private static File createBootstrapHookJar() throws Exception {
        Path tempHookJar = Files.createTempFile("paintzoom-hook-", ".jar");
        tempHookJar.toFile().deleteOnExit();
        try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(tempHookJar))) {
            writeResourceToJar(jos, "paintzoom/PaintZoomHook.class");
            writeResourceToJar(jos, "paintzoom/PaintZoomOverlay.class");
            writeResourceToJar(jos, "paintzoom/PaintZoomPan.class");
        }
        return tempHookJar.toFile();
    }

    private static void writeResourceToJar(JarOutputStream jos, String entryPath) throws Exception {
        try (InputStream is = PaintZoomAgent.class.getResourceAsStream("/" + entryPath)) {
            if (is == null) {
                throw new IllegalStateException("Missing /" + entryPath + " resource");
            }
            jos.putNextEntry(new JarEntry(entryPath));
            jos.write(is.readAllBytes());
            jos.closeEntry();
        }
    }

    private static final class ChildFirstLoader extends URLClassLoader {

        ChildFirstLoader(URL[] urls, ClassLoader parent) {
            super(urls, parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded != null) {
                    if (resolve) {
                        resolveClass(loaded);
                    }
                    return loaded;
                }
                if (name.startsWith("paintzoom.PaintZoomCore")
                        || name.startsWith("paintzoom.PaintZoomMapper")) {
                    try {
                        Class<?> c = findClass(name);
                        if (resolve) {
                            resolveClass(c);
                        }
                        return c;
                    } catch (ClassNotFoundException ignored) {
                        // Fall through to parent
                    }
                }
                return super.loadClass(name, resolve);
            }
        }
    }
}
