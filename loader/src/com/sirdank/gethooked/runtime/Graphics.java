package com.sirdank.gethooked.runtime;

import java.util.List;
import java.util.Map;

/** The settings of skgfx, when the launcher started it next to gethooked and lets the game change them. */
final class Graphics {
    static final List<String> QUALITIES = List.of("low", "medium", "high", "ultra");
    private static final String AGENT = "com.sirdank.skgfx.SkGfxAgent", LIVE = "com.sirdank.skgfx.SkGfxLive";

    private Graphics() {}

    /** Every setting by name; empty when nothing can be changed, see {@link #why}. */
    @SuppressWarnings("unchecked")
    static Map<String, String> values() {
        try {
            return (Map<String, String>) find(LIVE).getMethod("values").invoke(null);
        } catch (ReflectiveOperationException | LinkageError e) {
            return Map.of();
        }
    }

    static void set(String name, String value) {
        try {
            find(LIVE).getMethod("set", String.class, String.class).invoke(null, name, value);
        } catch (ReflectiveOperationException | LinkageError e) {
            System.err.println("[gethooked] graphics: " + name + " stays as it is: " + e);
        }
    }

    static String why() {
        try {
            find(AGENT);
        } catch (ReflectiveOperationException | LinkageError e) {
            return "Switch the graphics enhancements on in the launcher and start the game again to change them here.";
        }
        return "The graphics enhancements cannot be changed here now. Change them in the launcher.";
    }

    private static Class<?> find(String name) throws ClassNotFoundException {
        return Class.forName(name, false, ClassLoader.getSystemClassLoader());
    }

    /** The next step of a percentage, on the grid of the step also when the launcher set something between. */
    static int step(int percent, int step, int min, int max, boolean up) {
        int next = up ? Math.floorDiv(percent, step) * step + step : Math.ceilDiv(percent, step) * step - step;
        return Math.max(min, Math.min(max, next));
    }

    static int percent(Map<String, String> values, String name) {
        try { return Math.round(Float.parseFloat(values.get(name)) * 100); } catch (RuntimeException e) { return 0; }
    }
}
