package sample.bad;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

/** A broken mod for the tests: answers a method that returns text with a number. */
public final class BadAnswer implements Mod {
    @Override public void start(ModContext game) { game.onPatch("typed", (self, args) -> new ModContext.Answer(42)); }
}
