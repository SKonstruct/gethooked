package sample.chatlog;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

/** Counts chat lines, and shows the escape hatch: a patch of its own, described in mod.json. */
public final class ChatLog implements Mod {
    private int lines;

    @Override public void start(ModContext game) {
        game.onChat(line -> { game.log("line " + ++lines + " " + line); game.settings().set("last", line.text()); });
        game.onPatch("chat-ready", (self, args) -> { game.log("the chat window is ready"); return null; });
    }
}
