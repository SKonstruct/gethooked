package clock;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class Clock implements Mod {
    /** How long the reminder stays on screen. */
    private static final float STAYS = 60;

    private float played, since, wait, every;
    private boolean playing, show;
    private DateTimeFormatter time;

    @Override public void start(ModContext game) {
        read(game.settings());
        // the time played so far goes on
        game.onSettings(() -> { read(game.settings()); wait = 0; });
        ModContext.HudText text = game.hudLine("");
        game.onPlace(p -> playing = true);
        game.onTick(dt -> {
            if (!playing) return;
            played += dt;
            since += dt;
            if ((wait -= dt) > 0) return;
            wait = 1;
            boolean rest = every > 0 && played >= every && since < STAYS;
            if (every > 0 && since >= every) {
                since = 0;
                rest = true;
                game.say("You have played for " + Math.round(played / 60) + " minutes. Time for a break?");
            }
            text.set((show ? LocalTime.now().format(time) : "") + (rest ? (show ? " " : "") + "(time for a break)" : ""));
        });
    }

    private void read(ModContext.Settings settings) {
        time = DateTimeFormatter.ofPattern(settings.on("24h") ? "HH:mm" : "h:mm a", Locale.ENGLISH);
        show = settings.on("show");
        every = Math.max(0, settings.number("minutes")) * 60f;
    }
}
