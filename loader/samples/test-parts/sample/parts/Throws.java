package sample.parts;

import com.sirdank.gethooked.api.*;

public final class Throws implements Mod {
    @Override public void start(ModContext game) { game.command("partbad", a -> { throw new IllegalStateException("on purpose"); }); }
}
