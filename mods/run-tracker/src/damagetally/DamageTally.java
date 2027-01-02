package damagetally;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Adds up the numbers the game shows over monsters for this player's own hits. */
public final class DamageTally implements Mod {
    private static final class Sum { long damage; int hits, best; }

    private final Map<String, Sum> weapons = new HashMap<>();
    private ModContext game;
    private Object item;
    private String name = "";
    private boolean inLevel, over;

    @Override public void start(ModContext game) {
        this.game = game;
        // asked for when it matters, so the count goes on when it changes
        game.onSettings(() -> { });
        ModContext.HudText text = game.hudLine("");
        game.onPlace(p -> {
            if (inLevel && !p.level() && !over && !weapons.isEmpty() && game.settings().on("tell")) game.say(line());
            // the result stays readable until the next hit elsewhere
            if (!inLevel || !p.level()) over = true;
            inLevel = p.level();
            item = null;
            if (over) text.set("");
        });
        game.onPatch("hit", (self, args) -> {
            int damage = (int) game.call("hit.amount", args[0]);
            Object knight = game.knight(), actor = knight == null ? null : game.call("knight.actor", knight);
            if (damage <= 0 || actor == null || (boolean) game.call("hit.heal", args[0]) || !game.call("hit.source", args[0]).equals(game.call("actor.id", actor))) return null;
            if (over) { weapons.clear(); over = false; }
            Sum s = weapons.computeIfAbsent(weapon(actor), k -> new Sum());
            s.damage += damage;
            s.hits++;
            s.best = Math.max(s.best, damage);
            text.set(game.settings().on("show") ? String.format("%,d damage", all()) : "");
            return null;
        });
        game.command("damage", a -> weapons.isEmpty() ? "No hits yet." : table());
    }

    private String weapon(Object actor) throws Throwable {
        Object held = game.is("com.threerings.projectx.dungeon.data.actor.Dungeoneer", actor) ? game.call("held", actor) : null, scene = game.scene();
        if (held == null || scene == null) return "Other";
        if (held != item) {
            Object n = game.call("item.name", held, game.call("scene.ctx", scene));
            name = n == null ? "Other" : n.toString();
            item = held;
        }
        return name;
    }

    private long all() { return weapons.values().stream().mapToLong(s -> s.damage).sum(); }

    private List<Map.Entry<String, Sum>> sorted() { return weapons.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue().damage, a.getValue().damage)).toList(); }

    private String line() {
        long all = all();
        StringBuilder s = new StringBuilder(String.format("Damage this run: %,d", all));
        sorted().forEach(e -> s.append(String.format(", %s %d%%", e.getKey(), Math.round(100.0 * e.getValue().damage / all))));
        return s.toString();
    }

    private String table() {
        long all = all();
        StringBuilder s = new StringBuilder(String.format("Damage: %,d", all));
        sorted().forEach(e -> {
            Sum w = e.getValue();
            s.append(String.format("\n%s: %,d (%d%%), %d %s, best %,d", e.getKey(), w.damage, Math.round(100.0 * w.damage / all), w.hits, w.hits == 1 ? "hit" : "hits", w.best));
        });
        return s.toString();
    }
}
