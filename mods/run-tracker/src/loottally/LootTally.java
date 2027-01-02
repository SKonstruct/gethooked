package loottally;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.Map;
import java.util.TreeMap;

/** Compares what the player owns before and during the run, so it needs no chat lines and works in every language. */
public final class LootTally implements Mod {
    /** The game knows the player only some time after a place opens. */
    private static final float SETTLE = 2;

    private static final String NOTHING = "This run: +0 crowns";

    private Map<String, Integer> before, now;
    private int crownsBefore, crowns;
    private boolean inLevel, ending;
    private float wait;

    @Override public void start(ModContext game) {
        // asked for when it matters, so the count goes on when it changes
        game.onSettings(() -> { });
        ModContext.HudText text = game.hudLine("");
        game.onPlace(p -> {
            // what the last level gave may still arrive while the next place opens
            if (inLevel && !p.level()) ending = true;
            if (!inLevel && p.level()) { before = null; ending = false; }
            inLevel = p.level();
            wait = SETTLE;
        });
        game.onTick(dt -> {
            if (!inLevel && !ending || (wait -= dt) > 0) return;
            wait = SETTLE;
            int c = game.crowns();
            if (c < 0) return;
            if (before == null) {
                Map<String, Integer> i = game.items();
                if (i.isEmpty()) return;
                before = now = i;
                crownsBefore = c;
            }
            crowns = c;
            text.set(ending || crowns == crownsBefore ? "" : signed(crowns - crownsBefore) + " crowns");
            if (!ending) return;
            ending = false;
            now = game.items();
            String all = result();
            if (game.settings().on("tell") && !all.equals(NOTHING)) game.say(all);
        });
        game.command("loot", args -> {
            if (before == null) return "No run yet.";
            if (inLevel) now = game.items();
            return result();
        });
    }

    private String result() {
        TreeMap<String, Integer> got = new TreeMap<>(now);
        before.forEach((k, v) -> got.merge(k, -v, Integer::sum));
        StringBuilder s = new StringBuilder("This run: ").append(signed(crowns - crownsBefore)).append(" crowns");
        got.forEach((k, v) -> { if (v > 0) s.append('\n').append(v).append(" x ").append(k); });
        return s.toString();
    }

    private static String signed(int n) { return (n < 0 ? "" : "+") + String.format("%,d", n); }
}
