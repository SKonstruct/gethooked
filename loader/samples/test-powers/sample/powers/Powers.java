package sample.powers;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import com.sirdank.gethooked.api.ModContext.Answer;

/** Test only: every way a patch can change something, right and wrong, and calls the mod described itself. */
public final class Powers implements Mod {
    @Override public void start(ModContext game) throws Exception {
        game.freeCamera(-90, 90, 1, 80);
        game.onPatch("limits", (self, args) -> { args[3] = (float) args[3] == 7f ? "wrong" : (Object) ((float) args[3] + 1); return null; });
        game.onPatch("text", (self, args) -> new Answer(args[0] + "+" + game.call("nameKey", self) + "+" + game.call("name", self)));
        game.onPatch("number", (self, args) -> new Answer((float) args[0] + 2f));
        String seen;
        try {
            Object c = game.call("coords.new", null, 1f, 2f, 3f);
            seen = "distance " + game.call("distance", c);
            try { game.call("say", null, "a", "b"); seen += ", called the chat"; } catch (IllegalStateException e) { seen += ", " + e.getMessage(); }
        } catch (Throwable t) { seen = t.toString(); }
        game.settings().set("seen", seen);
    }
}
