import com.sirdank.gethooked.runtime.GetHooked;

/** Stands in for the game where there is no game: see smoke.sh. */
public final class Smoke {
    public static void main(String[] a) {
        GetHooked m = GetHooked.current();
        String why = m.refusedMods().getOrDefault("place-text", "");
        boolean ok = !m.enabled("place-text") && why.startsWith("mods cannot start on this game build") && m.refusedMods().getOrDefault("test-network.zip", "").contains("network") && m.refusedMods().getOrDefault("test-old.zip", "").contains("was made for skloader");
        System.out.println((ok ? "PASS" : "FAIL") + "  place-text: " + why);
        if (!ok) System.exit(1);
    }
}
