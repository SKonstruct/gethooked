package knightbook;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class KnightBook implements Mod {
    private static final int[] KILLS = {1, 25, 100, 500, 2000};
    private static final String[] TITLES = {"Spotter", "Hunter", "Slayer", "Expert", "Master"};
    private static final Set<String> GEAR = Set.of("Sword", "Handgun", "SwingingHandgun", "Bomb", "Helm", "Armor", "Shield");
    private static final int TOP_LEVEL = 10, TOP_RANK = 30, LINES = 13, WIDTH = 460, LINE = 20, PRACTISED = 25;
    private static final float SAVE = 30, LOOK = 10, GLANCE = 0.5f;
    /** The game's own lights for its kinds of damage; the plain one is for every other weapon. */
    private static final Map<String, String> LIGHTS = Map.of("ELEMENTAL", "particle/ambient_frozenswordaura.dat", "SHADOW", "particle/ambient_shadowaura.dat", "PIERCING", "particle/ambient_sparkles.dat");

    private ModContext game;
    private Object scene;
    private Journal monsters, gear, weapons;
    private final Glow glow = new Glow();
    private ModContext.Panel panel;
    private boolean tell;
    /** Monsters of this place that this player hit, and those already counted. */
    private final Set<Integer> hit = new HashSet<>(), down = new HashSet<>();
    private float save, look, glance;

    @Override public void start(ModContext game) throws IOException {
        this.game = game;
        tell = game.settings().on("tell");
        monsters = new Journal(game.folder().resolve("monsters.txt"));
        gear = new Journal(game.folder().resolve("gear.txt"));
        weapons = new Journal(game.folder().resolve("weapons.txt"));
        boolean shines = game.settings().on("glow");
        panel = game.panel("Knight book", WIDTH, LINES * LINE + 80);
        game.onPlace(p -> { scene = null; glow.forget(); hit.clear(); down.clear(); look = LOOK; });
        game.onPatch("hit", (self, args) -> {
            if (scene == null || (boolean) game.call("hit.heal", args[0])) return null;
            Object own = game.knight(), me = own == null ? null : game.call("knight.actor", own), monster = game.call("monster.actor", self);
            if (me == null || monster == null || !game.call("hit.source", args[0]).equals(game.call("actor.id", me))) return null;
            hit.add((int) game.call("actor.id", monster));
            check(monster);
            return null;
        });
        // the last hit and the news that no health is left come in either order
        game.onPatch("change", (self, args) -> { check(game.call("monster.actor", self)); return null; });
        game.onTick(dt -> {
            scene = game.scene();
            if ((save += dt) > SAVE) { save = 0; store(); }
            if (scene != null && shines && (glance -= dt) < 0) {
                glance = GLANCE;
                try { glow.update(); } catch (Throwable t) { throw new IllegalStateException(t); }
            }
            if (scene != null && (look -= dt) < 0) { look = LOOK * 6; collect(); }
        });
        game.command("monstrology", a -> { if (panel.showing()) panel.show(false); else open("Monsters you helped to defeat", this::monsterLines, 0); return null; });
        game.command("mastery", a -> { collect(); open("Mastery", this::gearLines, 0); return null; });
    }

    @Override public void stop() {
        store();
        try { glow.remove(); } catch (Throwable t) { game.log("glow left on: " + t); }
    }

    private void store() {
        try { monsters.save(); gear.save(); weapons.save(); } catch (IOException e) { game.log("not saved: " + e); }
    }

    private void check(Object monster) throws Throwable {
        // some monsters have another kind of object, for example a turret on a vehicle
        if (monster == null || !monster.getClass().getName().endsWith("Monster")) return;
        int id = (int) game.call("actor.id", monster);
        if (!hit.contains(id) || (float) game.call("monster.health", monster) > 0 || !down.add(id)) return;
        String name = name(monster);
        if (name.isEmpty()) return;
        int n = monsters.all.getOrDefault(name, 0) + 1;
        monsters.put(name, n);
        Held held = held(game.knight());
        if (held != null) weapons.put(held.name, weapons.all.getOrDefault(held.name, 0) + 1);
        for (int i = 1; i < KILLS.length; i++) if (n == KILLS[i] && tell) game.say(name + " " + TITLES[i] + ": " + n + " defeated");
    }

    private record Held(String name, Object config) {}

    /** The sword or handgun in this player's hand, or null. */
    private Held held(Object knight) throws Throwable {
        Object actor = knight == null ? null : game.call("knight.actor", knight), item = actor == null || !game.is("com.threerings.projectx.dungeon.data.actor.Dungeoneer", actor) ? null : game.call("held", actor);
        if (item == null) return null;
        Object ctx = game.call("scene.ctx", scene), config = game.call("item.config", item, game.call("ctx.configs", ctx));
        if (config == null || !is(config, "Sword") && !is(config, "Handgun")) return null;
        Object name = game.call("item.name", item, ctx);
        return name == null ? null : new Held(name.toString(), config);
    }

    private boolean is(Object o, String kind) { return game.is("com.threerings.projectx.item.config.ItemConfig$" + kind, o); }

    /** One of the game's own lights in the hand that holds a practised weapon. */
    private final class Glow {
        private Object model, on;
        private String effect;

        void forget() { model = null; }

        void update() throws Throwable {
            Object knight = game.knight();
            Held held = held(knight);
            String wanted = held == null || weapons.all.getOrDefault(held.name, 0) < PRACTISED ? null : light(held.config);
            Object body = knight == null ? null : game.call("knight.model", knight);
            if (model != null && body == on && wanted != null && wanted.equals(effect) && ((List<?>) game.call("model.children", body)).contains(model)) return;
            remove();
            if (wanted == null || body == null) return;
            model = game.call("model.new", null, game.call("scene.ctx", scene), game.call("reference.new", null, wanted));
            on = body;
            effect = wanted;
            game.call("model.attach", body, "bone_weapon_r", model);
        }

        void remove() throws Throwable {
            if (model == null) return;
            Object m = model;
            model = null;
            game.call("model.detach", on, m);
            game.call("model.dispose", m);
        }
    }

    /** The light of the first element that the weapon hits with. */
    private String light(Object config) throws Throwable {
        Object[] damage = (Object[]) game.call("weapon.damage", config);
        if (damage != null) for (Object d : damage) {
            Object kind = game.call("damage.kind", d);
            String light = kind == null ? null : LIGHTS.get(((Enum<?>) kind).name());
            if (light != null) return light;
        }
        return "particle/ambient_simpleglow.dat";
    }

    private String name(Object monster) throws Throwable {
        Object config = game.call("actor.config", monster), property = config == null ? null : game.call("monster.property", config);
        if (property == null) return "";
        Object ctx = game.call("scene.ctx", scene), about = game.call("configs.get", game.call("ctx.configs", ctx), Class.forName("com.threerings.projectx.config.DescriptionConfig", false, property.getClass().getClassLoader()), property);
        Object title = about == null ? null : game.call("about.name", about);
        return title == null ? "" : String.valueOf(game.call("ctx.xlate", ctx, game.call("about.bundle", about), title)).strip();
    }

    /** What was at level 10 once stays in the book, also when it is sold. */
    private void collect() {
        if (scene == null) return;
        int before = rank();
        boolean first = gear.all.isEmpty();
        try {
            Object ctx = game.call("scene.ctx", scene), player = game.call("ctx.player", ctx), configs = game.call("ctx.configs", ctx), items = player == null ? null : game.call("player.items", player);
            if (items == null) return;
            for (Object i : (Iterable<?>) items) {
                if (!i.getClass().getName().endsWith("LevelItem") || (int) game.call("item.level", i) < TOP_LEVEL) continue;
                Object config = game.call("item.config", i, configs);
                if (config == null || !GEAR.contains(config.getClass().getSimpleName())) continue;
                Object name = game.call("item.name", i, ctx);
                if (name != null) gear.put(name.toString(), (int) game.call("item.stars", config));
            }
        } catch (Throwable t) { game.log("gear: " + t); return; }
        if (tell && !first && rank() > before) game.say("Mastery rank " + rank());
    }

    private int points() { return gear.all.values().stream().mapToInt(Integer::intValue).sum(); }

    private static int needs(int rank) { return rank * (rank - 1) / 2; }

    private int rank() { int r = 1; while (r < TOP_RANK && points() >= needs(r + 1)) r++; return r; }

    private interface Lines { List<String> get(); }

    private List<String> monsterLines() {
        List<String> l = new ArrayList<>();
        int all = monsters.all.values().stream().mapToInt(Integer::intValue).sum();
        l.add(all == 0 ? "None yet. Hit a monster and it counts when it falls." : String.format("%,d defeated, %d %s", all, monsters.all.size(), monsters.all.size() == 1 ? "kind" : "kinds"));
        monsters.all.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())).forEach(e -> {
            int t = 0;
            while (t + 1 < KILLS.length && e.getValue() >= KILLS[t + 1]) t++;
            l.add(String.format("%,d  %s, %s", e.getValue(), e.getKey(), TITLES[t]) + (t + 1 < KILLS.length ? " (" + TITLES[t + 1] + " at " + String.format("%,d", KILLS[t + 1]) + ")" : ""));
        });
        return l;
    }

    private List<String> gearLines() {
        List<String> l = new ArrayList<>();
        int r = rank();
        l.add("Rank " + r + " of " + TOP_RANK + ", " + points() + " stars" + (r < TOP_RANK ? ", next rank at " + needs(r + 1) : ""));
        gear.all.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())).forEach(e -> l.add("\u2605".repeat(Math.max(0, e.getValue())) + "  " + e.getKey()));
        if (gear.all.isEmpty()) l.add("Swords, guns, bombs, helmets, armour and shields at level 10 show here.");
        return l;
    }

    private void open(String title, Lines from, int page) {
        List<String> all = from.get(), rest = all.subList(1, all.size());
        int pages = Math.max(1, (rest.size() + LINES - 1) / LINES), p = Math.floorMod(page, pages);
        panel.clear();
        panel.text(0, 0, WIDTH, LINE, title + ": " + all.getFirst());
        int y = LINE + 8;
        for (String s : rest.subList(p * LINES, Math.min(rest.size(), (p + 1) * LINES))) { panel.text(0, y, WIDTH, LINE, s); y += LINE; }
        int bottom = LINES * LINE + 44;
        boolean showsGear = title.equals("Mastery");
        panel.button(0, bottom, 130, 30, showsGear ? "Monsters" : "Mastery", () -> { if (showsGear) open("Monsters you helped to defeat", this::monsterLines, 0); else { collect(); open("Mastery", this::gearLines, 0); } });
        if (pages > 1) panel.button(WIDTH - 130, bottom, 130, 30, "Page " + (p + 1) + " of " + pages, () -> open(title, from, p + 1));
        panel.show(true);
    }
}
