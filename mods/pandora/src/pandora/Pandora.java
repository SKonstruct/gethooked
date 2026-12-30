package pandora;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class Pandora implements Mod {
    private record Thing(String name, String config, String kind, int stars) {}

    /** The game's kinds of item config, and what the buttons call them. */
    private static final Map<String, String> KINDS = new LinkedHashMap<>();
    static {
        KINDS.put("Sword", "Swords");
        KINDS.put("Handgun", "Handguns");
        KINDS.put("Bomb", "Bombs");
        KINDS.put("Helm", "Helmets");
        KINDS.put("Armor", "Armour");
        KINDS.put("Shield", "Shields");
        KINDS.put("Costume", "Costumes");
    }
    private static final int COLUMNS = 3, ROWS = 11, CELL = 210, LINE = 30, WIDTH = COLUMNS * CELL, TOP = 72;

    private ModContext game;
    private List<Thing> all = List.of();
    private ModContext.Panel panel;

    @Override public void start(ModContext game) {
        this.game = game;
        panel = game.panel("Pandora", WIDTH, TOP + ROWS * LINE + 44);
        game.onPlace(p -> panel.show(false));
        game.command("pandora", a -> {
            if (game.scene() == null) return "Not here yet. Try again in a moment.";
            String part = a.strip().toLowerCase(Locale.ROOT);
            if (part.isEmpty() && panel.showing()) { panel.show(false); return null; }
            if (all.isEmpty()) all = read();
            List<Thing> found = part.isEmpty() ? of("Sword") : all.stream().filter(t -> t.name.toLowerCase(Locale.ROOT).contains(part)).toList();
            if (found.isEmpty()) return "Nothing to try on has \"" + a.strip() + "\" in its name.";
            open(part.isEmpty() ? KINDS.get("Sword") : "\"" + a.strip() + "\"", found, 0);
            return null;
        });
    }

    private List<Thing> of(String kind) { return all.stream().filter(t -> t.kind.equals(kind)).toList(); }

    private List<Thing> read() {
        List<Thing> out = new ArrayList<>();
        try {
            Object scene = game.scene(), ctx = game.call("scene.ctx", scene), configs = game.call("ctx.configs", ctx);
            Class<?> type = Class.forName("com.threerings.projectx.item.config.ItemConfig", false, scene.getClass().getClassLoader());
            Set<String> seen = new HashSet<>();
            // sorted, so that of several versions of a thing the plain one comes first
            for (String config : ((Set<?>) game.call("group.names", game.call("configs.group", configs, type))).stream().map(String::valueOf).sorted(Comparator.comparingInt(String::length).thenComparing(s -> s)).toList()) {
                Object item = game.call("configs.get", configs, type, game.call("reference.new", null, config));
                // the game's own kind may be a more special one, such as a handgun that is swung
                String kind = item == null ? null : kind(item.getClass());
                String key = kind == null ? null : (String) game.call("item.key", item);
                if (key == null || key.isEmpty()) continue;
                String name = String.valueOf(game.call("item.title", item, ctx)).strip();
                // a thing without a name in the game's texts comes back as a bare key, such as "m.cavalry_shield"; no player can have a DEV one
                if (!name.isEmpty() && !name.matches("([a-z]\\.|DEV ).*") && !name.equals(key) && seen.add(kind + name)) out.add(new Thing(name, config, kind, (int) game.call("item.stars", item)));
            }
        } catch (Throwable t) { game.log("items: " + t); }
        out.sort(Comparator.comparing(Thing::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private static String kind(Class<?> c) {
        for (; c != null; c = c.getSuperclass()) {
            if (c.getSimpleName().endsWith("Costume")) return "Costume";
            if (KINDS.containsKey(c.getSimpleName())) return c.getSimpleName();
        }
        return null;
    }

    private void open(String title, List<Thing> things, int page) {
        int size = COLUMNS * ROWS, pages = Math.max(1, (things.size() + size - 1) / size), p = Math.floorMod(page, pages), x = 0, w = WIDTH / KINDS.size();
        panel.clear();
        for (var k : KINDS.entrySet()) { panel.button(x, 0, w - 4, 28, k.getValue(), () -> open(k.getValue(), of(k.getKey()), 0)); x += w; }
        panel.text(0, 42, WIDTH, 20, title + ": " + things.size() + (things.size() == 1 ? " item" : " items") + ". Click one to try it on.");
        List<Thing> shown = things.subList(p * size, Math.min(things.size(), (p + 1) * size));
        for (int i = 0; i < shown.size(); i++) { Thing t = shown.get(i); panel.button(i / ROWS * CELL, TOP + i % ROWS * LINE, CELL - 4, LINE - 3, t.name, () -> show(t)); }
        int bottom = TOP + ROWS * LINE + 8;
        if (pages > 1) {
            panel.button(0, bottom, 110, 30, "Back", () -> open(title, things, p - 1));
            panel.text(WIDTH / 2 - 60, bottom + 6, 140, 20, "Page " + (p + 1) + " of " + pages);
            panel.button(WIDTH - 110, bottom, 110, 30, "Next", () -> open(title, things, p + 1));
        }
        panel.show(true);
    }

    private void show(Thing t) {
        Object scene = game.scene();
        if (scene == null) return;
        try {
            if (!(boolean) game.call("preview", game.call("ctx.previews", game.call("scene.ctx", scene)), game.call("reference.new", null, t.config))) game.say(t.name + " cannot be tried on with what you wear now.");
        } catch (Throwable e) { game.log("preview: " + e); }
    }
}
