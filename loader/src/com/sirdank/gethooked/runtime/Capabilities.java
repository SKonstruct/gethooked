package com.sirdank.gethooked.runtime;

import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.constantpool.Utf8Entry;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Reads which kinds of power a mod's classes mention, to compare with what its mod.json declares. This informs the player
 * and catches honest mistakes. It is not a sandbox: code that wants to hide a use can.
 */
public final class Capabilities {

    private static final Map<String, String[]> KINDS = new LinkedHashMap<>();
    static {
        KINDS.put("network", new String[]{"java/net/", "java/nio/channels/", "javax/net/", "java/rmi/"});
        KINDS.put("files", new String[]{"java/io/File", "java/io/RandomAccessFile", "java/nio/file/", "java/util/zip/ZipFile", "java/util/prefs/"});
        KINDS.put("process", new String[]{"java/lang/ProcessBuilder", "java/lang/Runtime", "java/lang/ProcessHandle", "java/awt/Desktop"});
        KINDS.put("native", new String[]{"java/lang/foreign/", "sun/", "jdk/internal/", "com/sun/jna/", "org/lwjgl/"});
        KINDS.put("reflection", new String[]{"java/lang/reflect/", "java/lang/invoke/MethodHandles$Lookup", "java/lang/ClassLoader", "java/lang/classfile/", "java/lang/instrument/", "java/net/URLClassLoader"});
        KINDS.put("game", new String[]{"com/threerings/", "com/samskivert/"});
        KINDS.put("input", new String[]{"java/awt/Robot", "com/threerings/tudey/data/InputFrame", "com/threerings/tudey/data/InputEnqueueEvent", "com/threerings/projectx/data/ProjectXInputFrame"});
        KINDS.put("messages", new String[]{"com/threerings/presents/", "com/threerings/crowd/chat/client/", "com/threerings/projectx/client/chat/", "com/threerings/projectx/uplink/", "com/threerings/froth/"});
    }
    /** Never allowed, declared or not: playing for the player, and talking to the server in the player's name. */
    static final Set<String> REFUSED = Set.of("input", "messages");

    private Capabilities() {}

    static Set<String> of(Iterable<byte[]> classes) {
        Set<String> found = new TreeSet<>();
        for (byte[] b : classes) {
            for (PoolEntry e : ClassFile.of().parse(b).constantPool()) {
                // MethodHandles$Lookup shows up in every class with a lambda, so descriptors only count for class entries
                String s = e instanceof ClassEntry c ? c.asInternalName() : null;
                if (s == null && e instanceof Utf8Entry u && u.stringValue().matches("(com|java|sun)\\.[\\w.$]+")) s = u.stringValue().replace('.', '/');
                if (s != null && s.startsWith("com/sirdank/skloader/")) throw new IllegalArgumentException("was made for skloader, the old name of gethooked: it needs an update");
                if (s == null || s.equals("java/lang/invoke/MethodHandles$Lookup") || s.equals("java/lang/RuntimeException")) continue;
                for (var k : KINDS.entrySet()) for (String p : k.getValue()) if (s.startsWith(p) || s.startsWith("[L" + p)) found.add(k.getKey());
            }
        }
        return found;
    }
}
