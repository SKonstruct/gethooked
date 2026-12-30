import com.sirdank.gethooked.resolve.*;
import com.sirdank.gethooked.runtime.*;

/** With a symbol pack whose "ready" (and maybe "tick") cannot be found: mods must start late or say clearly that they cannot. Run as the game's main class. */
public final class ReadyMissing {
    public static void main(String[] a) throws Throwable {
        GetHooked m = GetHooked.current(); ClassLoader g = ReadyMissing.class.getClassLoader();
        if (m.patcher().state().containsKey("tick")) { System.out.println(m.refusedMods().getOrDefault("place-text", "").startsWith("mods cannot start") ? "PASS  both hooks missing: every mod is listed as off with the reason" : "FAIL"); return; }
        var root = Class.forName(m.symbols().get("root.tick").owner().replace('/', '.'), false, g); Object ro = null;
        for (var t : GameIndex.of(Proof.jars(g)).all()) if (root.getName().replace('.', '/').equals(t.superName) && (t.access & 0x400) == 0 && t.strings().stream().noneMatch(s -> s.contains("awt"))) { ro = Proof.blank(Class.forName(t.name.replace('/', '.'), false, g)); break; }
        System.out.println(m.enabled("place-text") ? "FAIL started too early" : "PASS  nothing started yet");
        Proof.quiet(Proof.find(root, m.symbols().get("root.tick")), ro, 0.1f);
        System.out.println((m.enabled("place-text") && !m.has("hud") ? "PASS" : "FAIL") + "  started at the first frame without the HUD: " + m.features().get("hud"));
    }
}
