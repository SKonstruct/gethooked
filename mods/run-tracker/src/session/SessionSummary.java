package session;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.io.IOException;
import java.time.LocalDate;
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
    private CrownHistory history;
    private String knight = "";
    private ModContext game;

    @Override public void start(ModContext game) throws IOException {
        this.game = game;
        // asked for when it matters, so the session goes on when it changes
        game.onSettings(() -> { });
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
            if (history != null && game.settings().on("crowns")) remember(c);
        });
        game.command("session", args -> "Played " + time(all) + ", " + visited + (visited == 1 ? " level" : " levels") + " visited"
            + "\nIn levels " + time(levels) + ", in Haven " + time(town) + ", elsewhere " + time(all - levels - town)
            + (first < 0 ? "" : "\nCrowns " + (now < first ? "" : "+") + String.format("%,d", now - first)));
        if (!crowns || !game.has("scene")) return;
        history = new CrownHistory(game.folder().resolve("crowns.csv"));
        game.command("crowns", args -> {
            if (!game.settings().on("crowns")) return "The crown history is off. Its switch is in /mods.";
            if (history == null) return "This version of the game does not say whose crowns they are.";
            int days = 7;
            try { if (!args.isBlank()) days = Math.clamp(Long.parseLong(args.strip()), 1, 365); } catch (NumberFormatException e) { return "/crowns, or with a number of days: /crowns 30"; }
            return history.text(knight, days, LocalDate.now());
        });
    }

    @Override public void stop() { store(); }

    private void remember(int crowns) {
        try {
            Object scene = game.scene(), player = scene == null ? null : game.call("ctx.player", game.call("scene.ctx", scene));
            if (player == null) return;
            knight = String.valueOf(game.call("player.knight", player));
            history.saw(knight, crowns, LocalDate.now());
        } catch (Throwable t) { game.log("no crown history: " + t); history = null; return; }
        store();
    }

    private void store() {
        try { if (history != null) history.store(); } catch (IOException e) { game.log("crowns not saved: " + e); }
    }

    private static String time(float seconds) {
        int m = Math.round(seconds) / 60;
        return m >= 60 ? m / 60 + " h " + m % 60 + " min" : m > 0 ? m + " min" : Math.round(seconds) + " s";
    }
}
