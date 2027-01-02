package statustimers;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

public final class StatusTimers implements Mod {
    private float wait;

    @Override public void start(ModContext game) {
        ModContext.HudText text = game.hudLine("");
        game.onTick(dt -> {
            if ((wait -= dt) > 0) return;
            wait = 0.1f;
            StringBuilder s = new StringBuilder();
            for (ModContext.Status c : game.statuses()) s.append(s.isEmpty() ? "" : ", ").append(c.name()).append(String.format(" %.1f s", c.secondsLeft()));
            text.set(s.toString());
        });
    }
}
