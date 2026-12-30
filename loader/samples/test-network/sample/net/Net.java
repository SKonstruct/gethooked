package sample.net;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

/** Must be refused: it uses the network and does not say so. */
public final class Net implements Mod {
    @Override public void start(ModContext game) throws Exception { new java.net.Socket("localhost", 1).close(); }
}
