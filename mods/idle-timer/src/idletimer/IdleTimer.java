package idletimer;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import com.sirdank.gethooked.api.ModContext.Answer;

/** The game checks every ten seconds. From just before its own limit up to ours that check is left out, then it runs again. */
public final class IdleTimer implements Mod {
    private static final long FROM = 14 * 60_000L, TO = 30 * 60_000L;
    private long active = System.currentTimeMillis();

    @Override public void start(ModContext game) {
        game.onPatch("active", (self, args) -> {
            active = System.currentTimeMillis();
            return null;
        });
        game.onPatch("check", (self, args) -> {
            long idle = System.currentTimeMillis() - active;
            return idle >= FROM && idle < TO ? new Answer(null) : null;
        });
    }
}
