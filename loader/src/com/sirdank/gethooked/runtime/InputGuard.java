package com.sirdank.gethooked.runtime;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Keeps patches of mods away from the code that turns keys and mouse into what the server is told: every class that takes,
 * returns or is an InputFrame (movement, facing, attack flags), and everything below such a class. Whole classes, because
 * a changed angle or a swallowed key there steers the knight as well as a changed frame does.
 * Reads the jars and not the index, which is empty when the answers come from the cache. What it cannot check it refuses.
 */
final class InputGuard {
    /** A kept name: the class is sent over the network. */
    private static final String FRAME = "com/threerings/tudey/data/InputFrame";

    private final List<Path> jars;

    InputGuard(List<Path> jars) { this.jars = jars; }

    /** Why a mod may not patch this class, null if it may. */
    String refuses(String owner) {
        try {
            if (read(FRAME) == null) return "the game's input classes were not found, so " + owner + " cannot be checked";
            for (String c = owner; c != null && !c.startsWith("java/") && !c.startsWith("javax/"); ) {
                ClassModel m = read(c);
                if (m == null) return c + " was not found, so " + owner + " cannot be checked";
                if (c.equals(FRAME) || m.methods().stream().anyMatch(x -> x.methodType().stringValue().contains("InputFrame;"))) return owner + " handles the player's input";
                c = m.superclass().map(s -> s.asInternalName()).orElse(null);
            }
            return null;
        } catch (IOException | RuntimeException e) {
            return owner + " cannot be checked: " + e;
        }
    }

    /** First jar wins, as in the JVM. */
    private ClassModel read(String name) throws IOException {
        for (Path j : jars) if (Files.isRegularFile(j)) try (ZipFile z = new ZipFile(j.toFile())) {
            ZipEntry e = z.getEntry(name + ".class");
            if (e != null) try (var in = z.getInputStream(e)) { return ClassFile.of().parse(in.readAllBytes()); }
        }
        return null;
    }
}
