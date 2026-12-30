package showping;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

public final class ShowPing implements Mod {
    private float wait;

    @Override public void start(ModContext game) {
        ModContext.HudText text = game.hudLine("");
        game.onTick(dt -> {
            if ((wait -= dt) > 0) return;
            wait = 1;
            int ms = game.ping();
            text.set(ms < 0 ? "" : ms + " ms");
        });
    }
}
