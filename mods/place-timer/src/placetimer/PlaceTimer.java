package placetimer;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

public final class PlaceTimer implements Mod {
    private String kind = "";
    private float seconds;
    private int shown;

    @Override public void start(ModContext game) {
        ModContext.HudText text = game.hudLine("");
        game.onPlace(p -> {
            kind = p.level() ? "Level" : "Here";
            seconds = 0;
            shown = -1;
        });
        game.onTick(dt -> {
            seconds += dt;
            int s = (int) seconds;
            // no text on the login and character screens: they are not places
            if (kind.isEmpty() || s == shown) return;
            shown = s;
            // every second, because the game knows the title only some time after the place is there
            String title = game.placeTitle();
            text.set((title.isEmpty() ? kind : title) + String.format(" %d:%02d", s / 60, s % 60));
        });
    }
}
