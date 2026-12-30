package sample.live;

import com.sirdank.gethooked.api.*;

public final class Live implements Mod {
    @Override public void start(ModContext game) throws Exception {
        ModContext.Settings s = game.settings();
        game.onPlace(p -> s.set("place", String.valueOf(p.id())));
        game.onSettings(() -> s.set("told", s.on("loud") + " " + s.get("style")));
        try {
            Object ref = game.call("reference.new", null, "Sword/Calibur");
            s.set("shared", game.call("reference.name", ref) + " " + game.is("com.threerings.config.ConfigReference", ref) + " " + game.is("com.threerings.config.ConfigReference", null));
            game.call("root.tick", null);
        } catch (Throwable t) {
            s.set("refused", t.getMessage());
        }
    }
}
