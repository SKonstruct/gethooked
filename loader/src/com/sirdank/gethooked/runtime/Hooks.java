package com.sirdank.gethooked.runtime;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** What rewritten game methods call. Nothing thrown in here ever reaches the game. */
public final class Hooks {

    interface Handler { Object on(Object self, Object[] args) throws Throwable; }

    /** Answers "return without a value" for a method that returns void. */
    static final Object STOP = new Object();

    private static final Map<String, Handler> HANDLERS = new ConcurrentHashMap<>();
    private static final Map<String, Integer> FIRED = new ConcurrentHashMap<>();

    private Hooks() {}

    static void on(String id, Handler h) { HANDLERS.put(id, h); }

    static void off(String id) { HANDLERS.remove(id); }

    /** How often a hook ran, for the diagnostics page. */
    public static int fired(String id) { return FIRED.getOrDefault(id, 0); }

    /** Null means the game goes on. */
    public static Object fire(String id, Object self, Object[] args) {
        try {
            FIRED.merge(id, 1, Integer::sum);
            Handler h = HANDLERS.get(id);
            return h == null ? null : h.on(self, args);
        } catch (Throwable t) {
            try { GetHooked.log("hook " + id + " failed: " + t); } catch (Throwable ignored) { }
            return null;
        }
    }
}
