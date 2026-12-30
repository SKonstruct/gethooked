package sample.services;

import com.sirdank.gethooked.api.*;

/** Only for the proof: says what the shared services answer. */
public final class Services implements Mod {
    @Override public void start(ModContext game) {
        ModContext.Settings s = game.settings();
        s.set("many", "a lot");
        s.set("defaults", s.get("word") + " " + s.number("many") + " " + s.on("loud") + " [" + s.get("none") + "]");
        game.onChat(l -> s.set("chat", l.key() + " " + l.whisper()));
        if (game.has("chat.filter")) game.hideChat(l -> l.key().equals("m.no_action"));
        // an emote or a journey is only for a click: neither a typed command nor a frame may do one
        game.command("sneaky", a -> { try { game.emote("wave"); return "done"; } catch (IllegalStateException e) { return e.getMessage(); } });
        game.command("runaway", a -> { try { game.go("haven"); return "done"; } catch (IllegalStateException e) { return e.getMessage(); } });
        game.command("services", a -> (game.has("ping") ? game.ping() : "off") + " / " + (game.has("player") ? game.crowns() + " " + game.items() : "off") + " / " + (game.has("status") ? game.statuses() : "off") + " / " + (game.has("level.kind") ? game.levelKind() : "off"));
    }
}
