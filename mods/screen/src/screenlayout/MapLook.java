package screenlayout;

import com.sirdank.gethooked.api.ModContext;
import java.util.List;
import java.util.function.UnaryOperator;

/** How the big map over the screen looks: how large it is drawn, how clear, and its colour. Never more of the level than the game shows. */
final class MapLook {
    private static final int[] ZOOM = {100, 125, 150, 200}, SEEN = {100, 150, 200, 25, 50, 75};
    private static final String[] COLOURS = {"Game", "Green", "Gold", "Red", "Violet", "Grey"};
    private static final float[][] LIGHT = {null, {0.45f, 1, 0.5f}, {1, 0.85f, 0.4f}, {1, 0.45f, 0.4f}, {0.75f, 0.55f, 1}, {1, 1, 1}};

    private final ModContext game;
    /** The name under which the profile in use keeps a setting. */
    private final UnaryOperator<String> saved;
    private int zoom, seen, colour;

    MapLook(ModContext game, UnaryOperator<String> saved) {
        this.game = game;
        this.saved = saved;
        read();
        // the game's size of a step on the map. Only larger: smaller steps would show more of the level than others see
        game.onPatch("map-scale", (self, args) -> new ModContext.Answer((float) args[0] * zoom / 100));
        game.onPatch("map-seen", (self, args) -> new ModContext.Answer(Math.min(1, (float) args[0] * seen / 100)));
        game.onPatch("map-colours", (self, args) -> {
            float[] light = LIGHT[colour];
            if (light != null) for (int i = 0; i < args.length; i++) args[i] = tint(args[i], light);
            return null;
        });
    }

    /** The game asks for the look many times in a frame, so the settings are read only when they change. */
    void read() {
        ModContext.Settings s = game.settings();
        zoom = one(s.number(saved.apply("map.zoom")), ZOOM);
        seen = one(s.number(saved.apply("map.seen")), SEEN);
        colour = Math.max(0, List.of(COLOURS).indexOf(s.get(saved.apply("map.colour"))));
    }

    private static int one(int value, int[] of) {
        for (int o : of) if (o == value) return value;
        return of[0];
    }

    /** As bright as the game's colour, in the light of the player's. */
    private Object tint(Object colour, float[] light) throws Throwable {
        float bright = 0;
        for (String part : new String[]{"color.r", "color.g", "color.b"}) bright = Math.max(bright, (float) game.call(part, colour));
        return game.call("color", null, bright * light[0], bright * light[1], bright * light[2], (float) game.call("color.a", colour));
    }

    private static int next(int value, int[] of) {
        for (int i = 0; i < of.length; i++) if (of[i] == value) return of[(i + 1) % of.length];
        return of[0];
    }

    private void save(String key, String value, Runnable again) {
        game.settings().set(saved.apply(key), value);
        read();
        again.run();
    }

    void draw(ModContext.Panel panel, int x, int y, Runnable again) {
        panel.button(x, y, 170, 28, "Map zoom " + zoom + "%", () -> save("map.zoom", Integer.toString(next(zoom, ZOOM)), again));
        panel.button(x + 185, y, 170, 28, "Map clearness " + seen + "%", () -> save("map.seen", Integer.toString(next(seen, SEEN)), again));
        panel.button(x + 370, y, 170, 28, "Map colour: " + COLOURS[colour], () -> {
            game.say("The maps have their new colour from the next place on.");
            save("map.colour", COLOURS[(colour + 1) % COLOURS.length], again);
        });
    }
}
