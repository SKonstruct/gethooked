package sample.bad;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

/** For the tests: must be refused, it names the class that carries movement and attacks to the server. */
public final class InputName implements Mod {
    @Override public void start(ModContext game) {
        try { Class.forName("com.threerings.tudey.data.InputFrame"); } catch (ClassNotFoundException e) { throw new IllegalStateException(e); }
    }
}
