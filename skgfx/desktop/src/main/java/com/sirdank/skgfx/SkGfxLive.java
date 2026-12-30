package com.sirdank.skgfx;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Changes the settings of the running game, for a program that shows them inside it. Needs
 * -Dskgfx.live=&lt;file&gt;; what was changed is written there as {@code skgfx.*} properties, for the
 * launcher to take over. Found by reflection, so names and signatures here stay as they are.
 */
public final class SkGfxLive {
    private static final String FILE = System.getProperty("skgfx.live", "");

    private static final Map<String, String> changed = new LinkedHashMap<>();
    private static volatile Settings wanted = Settings.fromSystem();

    record Settings(float scale, float sharpen, boolean hudSplit, boolean fx, String quality, boolean counter) {
        static Settings fromSystem() {
            String quality = String.valueOf(SkGfxFxSettings.qualityName(System.getProperty("skgfx.fx.quality")))
                    .trim()
                    .toLowerCase(java.util.Locale.ROOT);
            return new Settings(
                    clamp(property("skgfx.scale", 1f), 0.25f, 4f),
                    clamp(property("skgfx.sharpen", 0f), 0f, 1f),
                    Boolean.getBoolean("skgfx.hudsplit"),
                    SkGfxFxSettings.requested(),
                    SkGfxFxSettings.QUALITIES.contains(quality) ? quality : "high",
                    !"false".equalsIgnoreCase(System.getProperty("skgfx.counter")));
        }

        /** The names of the properties, without {@code skgfx.}. */
        Map<String, String> values() {
            Map<String, String> all = new LinkedHashMap<>();
            all.put("scale", String.valueOf(scale));
            all.put("sharpen", String.valueOf(sharpen));
            all.put("hudsplit", String.valueOf(hudSplit));
            all.put("fx", String.valueOf(fx));
            all.put("fx.quality", quality);
            all.put("counter", String.valueOf(counter));
            return all;
        }

        Settings with(String name, String value) {
            boolean on = Boolean.parseBoolean(value);
            return switch (name) {
                case "scale" -> new Settings(clamp(number(value), 0.25f, 4f), sharpen, hudSplit, fx, quality, counter);
                case "sharpen" -> new Settings(scale, clamp(number(value), 0f, 1f), hudSplit, fx, quality, counter);
                case "hudsplit" -> new Settings(scale, sharpen, on, fx, quality, counter);
                case "fx" -> new Settings(scale, sharpen, hudSplit, on, quality, counter);
                case "fx.quality" -> {
                    if (!SkGfxFxSettings.QUALITIES.contains(value)) throw new IllegalArgumentException(value);
                    yield new Settings(scale, sharpen, hudSplit, fx, value, counter);
                }
                case "counter" -> new Settings(scale, sharpen, hudSplit, fx, quality, on);
                default -> throw new IllegalArgumentException(name);
            };
        }

        /** Not in SkGfxHook, which reads these settings while it loads: whichever came first would find the other half done. */
        private static float property(String key, float fallback) {
            return (float) SkGfxPacer.finiteOr(System.getProperty(key), fallback);
        }

        private static float number(String value) {
            float f = Float.parseFloat(value);
            if (Float.isNaN(f)) throw new IllegalArgumentException(value);
            return f;
        }

        private static float clamp(float value, float min, float max) {
            return Math.min(max, Math.max(min, value));
        }
    }

    /** What the agent has to be ready for: a call site cannot be rewritten later. */
    static final boolean ENABLED = !FILE.isEmpty();

    static Settings wanted() {
        return wanted;
    }

    /** Every setting by name; empty when they cannot be changed, as after an error. */
    public static Map<String, String> values() {
        return ENABLED && !SkGfxHook.failed() ? wanted.values() : Map.of();
    }

    /** Counts from the next frame on. Any thread. */
    public static synchronized void set(String name, String value) {
        wanted = wanted.with(name, value);
        changed.put(name, wanted.values().get(name));
        String text = changed.entrySet().stream()
                .map(e -> "skgfx." + e.getKey() + "=" + e.getValue() + "\n")
                .collect(Collectors.joining());
        try {
            Path file = Path.of(FILE), half = Path.of(FILE + ".new");
            Files.writeString(half, text);
            Files.move(half, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            System.err.println("[skgfx] the changed settings count until the game closes: " + e);
        }
    }

    private SkGfxLive() {}
}
