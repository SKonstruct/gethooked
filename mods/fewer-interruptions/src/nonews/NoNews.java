package nonews;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

/** The method is only the automatic opening; a click on a button of the HUD takes another way. */
public final class NoNews implements Mod {
    @Override public void start(ModContext game) {
        game.onPatch("opens", (self, args) -> new ModContext.Answer(null));
    }
}
