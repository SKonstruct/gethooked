package sample.bad;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

public final class GameCommand implements Mod {
    @Override public void start(ModContext game) { game.command("tel", args -> System.setProperty("test.taken", "yes")); }
}
