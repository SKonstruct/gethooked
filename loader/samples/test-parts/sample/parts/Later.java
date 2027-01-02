package sample.parts;

import com.sirdank.gethooked.api.*;

public final class Later implements Mod {
    @Override public void start(ModContext game) { game.command("partlate", a -> "here"); }
}
