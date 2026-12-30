package freecamera;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

public final class FreeCamera implements Mod {
    @Override public void start(ModContext game) {
        game.freeCamera(-90, 90, 2, 50);
    }
}
