package gearcompare;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.Map;

/** The game compares gear in its lists already; this does it for an item in a slot, with the game's own window. */
public final class GearCompare implements Mod {
    private static final Map<String, int[]> KEYS = Map.of("Shift", new int[] {340, 344}, "Ctrl", new int[] {341, 345}, "Alt", new int[] {342, 346});
    private static final String GEAR = "com.threerings.projectx.item.data.LevelItem", CONFIG = "com.threerings.projectx.item.config.ItemConfig$Level";

    private boolean shows;

    @Override public void start(ModContext game) {
        boolean always = game.settings().on("always");
        int[] keys = KEYS.getOrDefault(game.settings().get("key"), KEYS.get("Shift"));
        shows = always;
        game.onPatch("tip", (self, args) -> {
            Object ctx = args[0], item = args[1];
            if (!shows || !game.is(GEAR, item)) return null;
            Object config = game.call("item.config", item, game.call("ctx.configs", ctx)), worn = game.call("worn", null, ctx, item);
            if (worn == null || !game.is(CONFIG, config)) return null;
            return new ModContext.Answer(game.call("frame", null, ctx, game.call("compare", config, ctx, item, worn, false), args[3], args[4]));
        });
        if (!always) game.onTick(dt -> {
            boolean down = game.held(keys[0]) || game.held(keys[1]);
            if (down == shows) return;
            shows = down;
            Object scene = game.scene();
            if (scene == null) return;
            try {
                // the tip on the screen is made anew
                Object root = game.call("ctx.root", game.call("scene.ctx", scene)), over = game.call("hovered", root);
                if (over != null) game.call("tip.changed", root, over);
            } catch (Throwable t) { throw new IllegalStateException(t); }
        });
    }
}
