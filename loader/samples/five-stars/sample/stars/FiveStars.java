package sample.stars;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.TreeSet;

/** Reads the game's own objects through the symbols gethooked shares, without describing any itself. */
public final class FiveStars implements Mod {
    private static final String ORIGINAL = "com.threerings.projectx.item.config.ItemConfig$Original";
    private ModContext game;

    @Override public void start(ModContext game) {
        this.game = game;
        game.command("stars", args -> {
            try { return list(args.matches("[0-5]") ? Integer.parseInt(args) : 5); } catch (Throwable t) { throw new IllegalStateException(t); }
        });
    }

    private String list(int stars) throws Throwable {
        Object scene = game.scene();
        if (scene == null) return "Not while the game loads.";
        Object ctx = game.call("scene.ctx", scene), configs = game.call("ctx.configs", ctx), player = game.call("ctx.player", ctx);
        TreeSet<String> names = new TreeSet<>();
        for (Object item : (Iterable<?>) game.call("player.items", player)) {
            Object config = game.call("item.config", item, configs);
            // costumes and materials have no stars of this kind
            if (game.is(ORIGINAL, config) && (int) game.call("item.stars", config) == stars) names.add(String.valueOf(game.call("item.name", item, ctx)));
        }
        return names.isEmpty() ? "Nothing with " + stars + " stars." : String.join(", ", names);
    }
}
