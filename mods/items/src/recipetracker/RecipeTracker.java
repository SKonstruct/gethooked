package recipetracker;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What a pinned recipe needs and how much of it this player has, counted by the game's own rules. It offers the recipes the
 * knight knows and those whose text the player looked at, so it lists nothing the game did not show.
 */
public final class RecipeTracker implements Mod {
    private record Found(String name, String config) {}

    private static final String CRAFT = "com.threerings.projectx.craft.config.";
    private static final int PINS = 3, COLUMNS = 2, ROWS = 11, CELL = 290, LINE = 30, WIDTH = COLUMNS * CELL, TOP = 50;
    private static final float LOOK = 2;

    /** Recipes whose text was shown, newest last. */
    private final Set<String> looked = new LinkedHashSet<>();
    private final Set<String> pins = new LinkedHashSet<>();
    private ModContext game;
    private ModContext.Settings settings;
    private ModContext.HudText list;
    private ModContext.Panel panel;
    private Class<?> recipes;
    private Object arsenal, ctx, configs, player;
    private String knight = "";
    private float wait;
    private boolean broken;

    @Override public void start(ModContext game) {
        this.game = game;
        settings = game.settings();
        list = game.hudText(settings.number("left"), settings.number("top"), "");
        panel = game.panel("Recipes", WIDTH, TOP + ROWS * LINE + 44);
        game.onPlace(p -> { panel.show(false); wait = 0; });
        game.onPatch("looked", (self, args) -> {
            Object r = game.call("item.recipe", self);
            if (r != null) { String name = String.valueOf(game.call("reference.name", r)); looked.remove(name); looked.add(name); }
            return null;
        });
        game.onTick(dt -> {
            if (broken || (wait -= dt) > 0) return;
            wait = LOOK;
            try { list.set(here() ? pinned() : ""); } catch (Throwable t) { broken = true; list.set(""); game.log("recipes: " + t); }
        });
        game.command("recipe", a -> {
            String part = a.strip().toLowerCase(Locale.ROOT);
            if (part.isEmpty() && panel.showing()) { panel.show(false); return null; }
            try {
                if (!here()) return "Not here yet. Try again in a moment.";
                List<Found> found = known().stream().filter(f -> f.name.toLowerCase(Locale.ROOT).contains(part)).toList();
                if (found.isEmpty()) return part.isEmpty() ? "This knight knows no recipe yet." : "No recipe you know or looked at has \"" + a.strip() + "\" in its name.";
                open(found, 0);
            } catch (Throwable t) { game.log("recipes: " + t); return "The recipes could not be read."; }
            return null;
        });
    }

    /** Everything of the game is asked for anew: a place takes its objects with it. */
    private boolean here() throws Throwable {
        Object scene = game.scene();
        ctx = scene == null ? null : game.call("scene.ctx", scene);
        player = ctx == null ? null : game.call("ctx.player", ctx);
        if (player == null) return false;
        configs = game.call("ctx.configs", ctx);
        if (recipes == null) {
            ClassLoader loader = scene.getClass().getClassLoader();
            recipes = Class.forName(CRAFT + "RecipeConfig", false, loader);
            arsenal = Arrays.stream(Class.forName("com.threerings.projectx.item.data.ItemCodes$Location", true, loader).getEnumConstants()).filter(l -> ((Enum<?>) l).name().equals("ARSENAL")).findFirst().orElseThrow();
        }
        String me = String.valueOf(game.call("player.knight", player));
        if (!me.equals(knight)) {
            knight = me;
            pins.clear();
            settings.get("pins." + knight, "").lines().filter(l -> !l.isBlank()).forEach(pins::add);
        }
        return true;
    }

    private Object recipe(String config) throws Throwable { return game.call("configs.get", configs, recipes, game.call("reference.new", null, config)); }

    /** What the recipe makes, or "" for one the game no longer has. */
    private String name(Object recipe) throws Throwable {
        Object made = recipe == null ? null : game.call("recipe.makes", recipe, configs), name = made == null ? null : game.call("item.title", made, ctx);
        return name == null ? "" : name.toString().strip();
    }

    private List<Found> known() throws Throwable {
        Set<String> all = new LinkedHashSet<>(pins);
        for (Object r : (Iterable<?>) game.call("player.recipes", player)) all.add(r.toString());
        all.addAll(looked);
        List<Found> out = new ArrayList<>();
        for (String config : all) { String name = name(recipe(config)); if (!name.isEmpty()) out.add(new Found(name, config)); }
        out.sort(Comparator.comparing((Found f) -> !pins.contains(f.config)).thenComparing(Found::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private String pinned() throws Throwable {
        StringBuilder s = new StringBuilder();
        for (String config : pins) {
            Object recipe = recipe(config);
            String name = name(recipe);
            if (name.isEmpty()) continue;
            StringBuilder needs = new StringBuilder();
            boolean ready = true;
            for (Object i : (Iterable<?>) game.call("recipe.ingredients", recipe, configs)) ready &= need(needs, String.valueOf(game.call("ingredient.name", i, ctx)), have(i), (int) game.call("ingredient.count", i));
            int crowns = (int) game.call("cost.crowns", game.call("recipe.cost", recipe, configs));
            if (crowns > 0) ready &= need(needs, "Crowns", game.crowns(), crowns);
            s.append(s.isEmpty() ? "" : "\n\n").append(name).append(ready ? ": ready" : "").append(ready && settings.on("missing") ? "" : needs);
        }
        return s.toString();
    }

    private boolean need(StringBuilder s, String what, int have, int need) {
        if (have < need || !settings.on("missing")) s.append('\n').append(what).append(String.format("  %,d / %,d", have, need));
        return have >= need;
    }

    /** As in the crafting window: what is worn does not count, and "any material" has to be enough of a single one. */
    private int have(Object ingredient) throws Throwable {
        boolean one = game.is(CRAFT + "IngredientConfig$GroupBase", ingredient);
        int all = 0;
        for (Object item : (Iterable<?>) game.call("player.stored", player, arsenal)) {
            if (!(boolean) game.call("ingredient.fits", ingredient, configs, item)) continue;
            int n = Math.max(1, (int) game.call("item.count", item));
            all = one ? Math.max(all, n) : all + n;
        }
        return all;
    }

    private void open(List<Found> found, int page) {
        int size = COLUMNS * ROWS, pages = Math.max(1, (found.size() + size - 1) / size), p = Math.floorMod(page, pages);
        panel.clear();
        panel.text(0, 0, WIDTH, 40, "Click a recipe to pin it or to take it off the screen, up to " + PINS + ". Recipes you look at in shops and auctions are listed too.");
        List<Found> shown = found.subList(p * size, Math.min(found.size(), (p + 1) * size));
        for (int i = 0; i < shown.size(); i++) {
            Found f = shown.get(i);
            panel.button(i / ROWS * CELL, TOP + i % ROWS * LINE, CELL - 4, LINE - 3, (pins.contains(f.config) ? "Pinned: " : "") + f.name, () -> { pin(f); open(found, p); });
        }
        int bottom = TOP + ROWS * LINE + 8;
        if (pages > 1) {
            panel.button(0, bottom, 110, 30, "Back", () -> open(found, p - 1));
            panel.text(WIDTH / 2 - 60, bottom + 6, 140, 20, "Page " + (p + 1) + " of " + pages);
            panel.button(WIDTH - 110, bottom, 110, 30, "Next", () -> open(found, p + 1));
        }
        panel.show(true);
    }

    private void pin(Found f) {
        if (!pins.remove(f.config)) {
            if (pins.size() == PINS) { game.say("Only " + PINS + " recipes fit. Take one off first."); return; }
            pins.add(f.config);
        }
        settings.set("pins." + knight, String.join("\n", pins));
        wait = 0;
    }
}
