package nofade;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

/** The game fades with a list of phases, each with a length. Only the loading screen uses it, with phases of one second. */
public final class NoFade implements Mod {
    @Override public void start(ModContext game) {
        game.onPatch("step", (self, args) -> {
            args[0] = (float) args[0] + 2f;
            return null;
        });
    }
}
