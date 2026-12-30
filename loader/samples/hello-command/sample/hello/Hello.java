package sample.hello;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

/** Type /howdy or /howdy name. The answer is shown only to you. */
public final class Hello implements Mod {
    @Override public void start(ModContext game) {
        game.command("howdy", args -> "Hello, " + (args.isEmpty() ? "knight" : args) + "!");
        game.command("oops", args -> { throw new IllegalStateException("a mod with a bug"); });
    }
}
