package runsplits;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

/**
 * A run starts with the first level after a place that is none and ends with the next such place. Only a level that was
 * finished counts for a best time: the next level follows, or the game shows its end-of-level or mission-complete window.
 * Lobbies and the safe stops between levels belong to the run, but nobody races through them: they are no split.
 */
public final class RunSplits implements Mod {
    private record Split(String name, float seconds) {}

    private static final Set<String> SAFE = Set.of("LOBBY", "TERMINAL", "SUBTOWN");

    private final List<Split> done = new ArrayList<>();
    private ModContext game;
    private ModContext.Settings settings;
    private boolean inLevel, inRun, ended, running;
    private String name = "";
    private float level;
    /** Of the kinds seen in this level, one a second: the game may name the next level's shortly before it opens. */
    private int safe, seen;
    /** The last level of a run that was left; a mission says that it is complete only back in town. */
    private Split left;
    private int shown;

    @Override public void start(ModContext game) {
        this.game = game;
        settings = game.settings();
        // the settings are asked for when they matter, so a run goes on when they change
        game.onSettings(() -> shown = -1);
        boolean kinds = game.has("level.kind");
        ModContext.HudText text = game.hudLine("");
        game.onPlace(p -> {
            if (inLevel && !safe()) {
                Split s = new Split(name, level);
                if (p.level() || ended) finish(s); else left = s;
            }
            if (p.level() && !inRun) { done.clear(); left = null; }
            if (!p.level() && inRun && left == null) total();
            // switched on in the middle of a level: that one has no time, the next begins the run
            inLevel = inRun = p.level() && running;
            ended = false;
            level = safe = seen = 0;
            name = "";
            shown = -1;
            if (!inLevel) text.set("");
        });
        game.onPatch("end", (self, args) -> { ended = true; return null; });
        game.onPatch("mission", (self, args) -> {
            if (inLevel) ended = true;
            else if (left != null) { finish(left); left = null; total(); }
            return null;
        });
        game.onTick(dt -> {
            running = true;
            if (!inLevel || ended) return;
            level += dt;
            if ((int) level == shown) return;
            shown = (int) level;
            String kind = kinds ? game.levelKind() : "";
            if (!kind.isEmpty()) seen++;
            if (SAFE.contains(kind)) safe++;
            if (name.isEmpty()) name = game.placeTitle();
            float best = best(name);
            text.set(!settings.on("show") || safe() ? "" : "Level " + time(level) + (best > 0 ? " (best " + time(best) + ")" : "") + (done.isEmpty() ? "" : ", run " + time(sum() + level)));
        });
        game.command("splits", args -> args.equalsIgnoreCase("best") ? bests() : summary());
    }

    private boolean safe() { return safe * 2 > seen; }

    private void finish(Split s) {
        done.add(s);
        if (s.name.isEmpty()) return;
        float best = best(s.name);
        boolean better = best <= 0 || s.seconds < best;
        if (better) settings.set("best." + s.name, String.valueOf(s.seconds));
        if (settings.on("tell")) game.say(s.name + " in " + time(s.seconds) + (best <= 0 ? "" : better ? ", a new best by " + time(best - s.seconds) : ", best " + time(best)));
    }

    /** A whole run has a best time under the names of its levels, so that only equal runs are compared. */
    private void total() {
        if (done.size() < 2 || done.stream().anyMatch(s -> s.name.isEmpty())) return;
        String key = "run." + Integer.toHexString(String.join("|", done.stream().map(Split::name).toList()).hashCode());
        float all = sum(), best = number(key);
        if (best <= 0 || all < best) settings.set(key, String.valueOf(all));
        if (settings.on("tell")) game.say("Run of " + done.size() + " levels in " + time(all) + (best <= 0 ? "" : all < best ? ", a new best by " + time(best - all) : ", best " + time(best)));
    }

    private String summary() {
        StringBuilder s = new StringBuilder();
        for (Split d : done) s.append(d.name.isEmpty() ? "Level" : d.name).append(": ").append(time(d.seconds)).append('\n');
        boolean now = inLevel && !safe();
        if (now) s.append(name.isEmpty() ? "Level" : name).append(": ").append(time(level)).append(" so far\n");
        return s.isEmpty() ? "No run yet. A run starts with the first level." : s + "Together " + time(sum() + (now ? level : 0));
    }

    private String bests() {
        TreeMap<String, String> all = new TreeMap<>();
        for (String k : settings.keys()) if (k.startsWith("best.")) all.put(k.substring(5), time(number(k)));
        if (all.isEmpty()) return "No best times yet.";
        StringBuilder s = new StringBuilder("Best times:");
        all.forEach((k, v) -> s.append('\n').append(k).append(": ").append(v));
        return s.toString();
    }

    private float sum() { float t = 0; for (Split d : done) t += d.seconds; return t; }

    private float best(String level) { return level.isEmpty() ? 0 : number("best." + level); }

    private float number(String key) { try { return Float.parseFloat(settings.get(key, "0")); } catch (NumberFormatException e) { return 0; } }

    private static String time(float seconds) {
        int s = (int) seconds;
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }
}
