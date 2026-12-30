package mymod;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

public final class MyMod implements Mod {
    @Override public void start(ModContext game) {
        ModContext.HudText line = game.hudLine("");
        game.onPlace(place -> line.set(game.settings().get("greeting")));
        game.command("mymod", words -> "It works" + (words.isEmpty() ? "." : ": " + words));
    }
}
