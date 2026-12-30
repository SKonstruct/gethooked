package sample.place;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

/** Shows the kind of place in a corner, and how long you have been there. Works without the text if the game has no HUD hook. */
public final class PlaceText implements Mod {
    private String place = "starting";
    private float seconds;
    private int shown = -1;

    @Override public void start(ModContext game) {
        ModContext.HudText text = game.has("hud") ? game.hudText(12, 12, place) : null;
        game.onPlace(p -> {
            place = p.type().substring(p.type().lastIndexOf('.') + 1) + (p.level() ? " (level)" : "");
            seconds = 0;
            shown = -1;
            game.log("now in " + place);
        });
        if (text != null && game.has("tick")) game.onTick(dt -> {
            seconds += dt;
            int s = (int) seconds;
            if (s != shown) text.set(place + "  " + s / 60 + ":" + String.format("%02d", (shown = s) % 60));
        });
    }
}
