package sample.bad;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

/** For the tests: must be refused, it names the class through which chat is sent. */
public final class Sender implements Mod {
    @Override public void start(ModContext game) throws Exception { game.log(Class.forName("com.threerings.projectx.client.chat.ProjectXChatDirector", false, getClass().getClassLoader()).getName()); }
}
