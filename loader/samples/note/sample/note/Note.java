package sample.note;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

/** A key, a window with a text field, a text next to the knight's name, and settings that count at once. */
public final class Note implements Mod {
    private ModContext game;
    private ModContext.HudText line;
    private ModContext.Panel window;

    @Override public void start(ModContext game) {
        this.game = game;
        line = game.hudLine("");
        window = game.panel("Note", 320, 80);
        window.field(0, 0, 320, 28, game.settings().get("text"), text -> { game.settings().set("text", text); show(); });
        window.button(220, 44, 100, 28, "Close", () -> open(false));
        game.onKey(key -> { if (key == key()) open(!window.showing()); });
        // without this the mod would be started anew, which is fine too, but closes the window
        game.onSettings(this::show);
        show();
    }

    /** GLFW numbers letters and digits as their capital letters. */
    private int key() {
        String k = game.settings().get("key").strip().toUpperCase(java.util.Locale.ROOT);
        return k.isEmpty() ? -1 : k.charAt(0);
    }

    private void open(boolean on) {
        window.show(on);
        window.keys(on);
    }

    private void show() {
        ModContext.Settings s = game.settings();
        String text = s.on("show") ? s.get("text") : "";
        line.set(s.get("case").equals("large") ? text.toUpperCase(java.util.Locale.ROOT) : text);
    }
}
