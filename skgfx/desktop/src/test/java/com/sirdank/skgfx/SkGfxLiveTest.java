package com.sirdank.skgfx;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SkGfxLiveTest {
    private static final SkGfxLive.Settings PLAIN = new SkGfxLive.Settings(1f, 0f, false, false, "high", true);

    @Test
    void everySettingCanBeSetByTheNameItIsListedUnder() {
        Map<String, String> other = Map.of(
                "scale",
                "1.5",
                "sharpen",
                "0.4",
                "hudsplit",
                "true",
                "fx",
                "true",
                "fx.quality",
                "low",
                "counter",
                "false");
        assertEquals(other.keySet(), PLAIN.values().keySet());
        SkGfxLive.Settings all = PLAIN;
        for (Map.Entry<String, String> e : other.entrySet()) all = all.with(e.getKey(), e.getValue());
        assertEquals(other, all.values());
    }

    @Test
    void numbersStayInTheirRangeAndNonsenseIsRefused() {
        assertEquals(4f, PLAIN.with("scale", "99").scale());
        assertEquals(0f, PLAIN.with("sharpen", "-1").sharpen());
        for (String[] bad :
                new String[][] {{"scale", "wide"}, {"scale", "NaN"}, {"fx.quality", "best"}, {"fg", "true"}})
            assertThrows(IllegalArgumentException.class, () -> PLAIN.with(bad[0], bad[1]));
    }

    /** The loader may ask for the settings before the agent has loaded anything else. */
    @Test
    void anyOfTheClassesCanBeTheFirstToLoad() throws Exception {
        for (String first : List.of("SkGfxLive", "SkGfxHook", "SkGfxFxSettings", "SkGfxPacer", "SkGfxPipeline")) {
            URL[] path = Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator))
                    .map(p -> assertDoesNotThrow(() -> Path.of(p).toUri().toURL()))
                    .toArray(URL[]::new);
            try (URLClassLoader fresh = new URLClassLoader(path, ClassLoader.getPlatformClassLoader())) {
                for (String name : List.of(first, "SkGfxLive", "SkGfxHook"))
                    assertDoesNotThrow(() -> Class.forName("com.sirdank.skgfx." + name, true, fresh), first + " first");
            }
        }
    }

    @Test
    void withoutThePropertyNothingCanBeChanged() {
        assertTrue(SkGfxLive.values().isEmpty());
    }
}
