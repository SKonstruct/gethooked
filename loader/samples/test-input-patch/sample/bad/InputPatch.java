package sample.bad;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

/** For the tests: must be refused, its patches sit where the game turns keys into movement and attacks. */
public final class InputPatch implements Mod {
    @Override public void start(ModContext game) { for (String p : new String[]{"frame", "key", "turn", "made", "town"}) game.onPatch(p, (self, args) -> null); }
}
