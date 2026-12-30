package session;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.Set;

public final class SessionSummary implements Mod {
    /** The kept class name of what the game calls a town: Haven's places and the ready rooms of its neighbours. */
    private static final String TOWN = ".town.";

    /** The other kinds are lobbies and stops between levels. */
    private static final Set<String> FIGHTS = Set.of("LEVEL", "SPECIAL", "CORE");

    private float all, levels, town, tick;
    private int visited, first = -1, now = -1;
    private boolean inLevel, inTown, playing;
    private float ask;
    /** Seconds in a row that this place had monsters; -1 when it is counted. */
    private int fights;

    @Override public void start(ModContext game) {
        boolean crowns = game.has("player"), kinds = game.has("level.kind");
        game.onPlace(p -> {
            playing = true;
            inLevel = p.level();
            inTown = p.type().contains(TOWN);
            fights = 0;
            ask = 1;
        });
        game.onTick(dt -> {
            if (!playing) return;
            all += dt;
            if (inLevel && fights != 0) levels += dt;
            if (inTown) town += dt;
            if (inLevel && (ask -= dt) <= 0) {
                ask = 1;
                if (kinds && !FIGHTS.contains(game.levelKind())) fights = 0;
                else if (fights >= 0 && ++fights == 3) { visited++; fights = -1; }
            }
            if (!crowns || (tick += dt) < 5) return;
            tick = 0;
            int c = game.crowns();
            if (c < 0) return;
            if (first < 0) first = c;
            now = c;
        });
        game.command("session", args -> "Played " + time(all) + ", " + visited + (visited == 1 ? " level" : " levels") + " visited"
            + "\nIn levels " + time(levels) + ", in Haven " + time(town) + ", elsewhere " + time(all - levels - town)
            + (first < 0 ? "" : "\nCrowns " + (now < first ? "" : "+") + String.format("%,d", now - first)));
    }

    private static String time(float seconds) {
        int m = Math.round(seconds) / 60;
        return m >= 60 ? m / 60 + " h " + m % 60 + " min" : m > 0 ? m + " min" : Math.round(seconds) + " s";
    }
}
