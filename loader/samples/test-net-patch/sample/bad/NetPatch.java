package sample.bad;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

/** For the tests: must be refused, its patch sits in the game's network code. */
public final class NetPatch implements Mod {
    @Override public void start(ModContext game) { game.onPatch("net", (self, args) -> null); }
}
