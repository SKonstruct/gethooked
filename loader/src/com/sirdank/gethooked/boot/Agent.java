package com.sirdank.gethooked.boot;

import com.sirdank.gethooked.runtime.GetHooked;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Path;
import java.security.ProtectionDomain;

/** {@code -javaagent:gethooked.jar=<mods folder>} on a full JDK. Other agents (skgfx) see the classes as before. */
public final class Agent {
    public static void premain(String arg, Instrumentation inst) {
        ClassLoader game = ClassLoader.getSystemClassLoader();
        GetHooked mods = GetHooked.boot(GameLoader.classPath(), Path.of(arg == null || arg.isEmpty() ? "mods" : arg));
        mods.install(game);
        inst.addTransformer(new ClassFileTransformer() {
            @Override public byte[] transform(ClassLoader l, String name, Class<?> again, ProtectionDomain d, byte[] bytes) {
                if (l != game || name == null || !mods.patcher().wants(name)) return null;
                byte[] out = mods.patcher().transform(name, bytes, l);
                return out == bytes ? null : out;
            }
        });
    }
    private Agent() {}
}
