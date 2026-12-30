package com.sirdank.gethooked.boot;

import com.sirdank.gethooked.runtime.GetHooked;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads the game with the hooks in place where there is no java.instrument: the apps' boot loader, and the game's own
 * trimmed Java through {@code -Djava.system.class.loader=com.sirdank.gethooked.boot.GameLoader}.
 */
public final class GameLoader extends URLClassLoader {
    static { registerAsParallelCapable(); }

    private final GetHooked mods;

    /** What the JVM calls for java.system.class.loader. {@code parent} is its usual class path loader. */
    public GameLoader(ClassLoader parent) { this(classPath(), Path.of(System.getProperty("gethooked.dir", "mods")), parent); }

    public GameLoader(List<Path> jars, Path modsDir, ClassLoader parent) {
        super("gethooked-game", urls(jars), parent);
        mods = GetHooked.boot(jars, modsDir);
        mods.install(this);
    }

    public GetHooked mods() { return mods; }

    static List<Path> classPath() {
        List<Path> l = new ArrayList<>();
        for (String s : System.getProperty("java.class.path", "").split(File.pathSeparator)) if (!s.isEmpty()) l.add(Path.of(s));
        return l;
    }

    private static URL[] urls(List<Path> jars) {
        return jars.stream().map(p -> { try { return p.toUri().toURL(); } catch (MalformedURLException e) { throw new IllegalArgumentException(e); } }).toArray(URL[]::new);
    }

    /** Lets a java agent (skgfx) add its jar when this is the system loader. */
    @SuppressWarnings("unused")
    void appendToClassPathForInstrumentation(String path) throws MalformedURLException { addURL(Path.of(path).toUri().toURL()); }

    /** Game classes come from here, not from the parent that also has them on its class path. */
    @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (name.startsWith("java.") || name.startsWith("com.sirdank.gethooked.")) return super.loadClass(name, resolve);
        synchronized (getClassLoadingLock(name)) {
            Class<?> c = findLoadedClass(name);
            if (c == null) {
                try { c = findClass(name); } catch (ClassNotFoundException e) { return super.loadClass(name, resolve); }
            }
            if (resolve) resolveClass(c);
            return c;
        }
    }

    @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
        String internal = name.replace('.', '/');
        if (mods == null || !mods.patcher().wants(internal)) return super.findClass(name);
        URL at = findResource(internal + ".class");
        if (at == null) throw new ClassNotFoundException(name);
        try (InputStream in = at.openStream()) {
            byte[] b = mods.patcher().transform(internal, in.readAllBytes(), this);
            String pkg = name.substring(0, name.lastIndexOf('.'));
            if (getDefinedPackage(pkg) == null) try { definePackage(pkg, null, null, null, null, null, null, null); } catch (IllegalArgumentException raced) { /* fine */ }
            String file = at.getFile();
            int bang = file.lastIndexOf('!');
            URL jar = bang < 0 ? at : java.net.URI.create(file.substring(0, bang)).toURL();
            return defineClass(name, b, 0, b.length, new CodeSource(jar, (Certificate[]) null));
        } catch (IOException e) {
            throw new ClassNotFoundException(name, e);
        }
    }
}
