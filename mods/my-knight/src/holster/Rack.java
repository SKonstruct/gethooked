package holster;

import java.util.ArrayList;
import java.util.List;

/** Which weapons a knight wears, and where. Knows nothing of the game. */
final class Rack {
    /** A knight has two weapon slots and can buy two more. */
    static final int MOST = 4;

    enum Kind { SWORD, GUN, BOMB }

    /** {@code id} tells two weapons of the same model apart; empty where the game does not tell it. */
    record Weapon(String id, Kind kind, Object model) {}

    record Place(Weapon weapon, Spot spot) {}

    /** Each kind's places, the first weapon of a kind at the first one. */
    private static final Spot[][] SPOTS = {
        {
            new Spot("Bip01 Spine1", 0.34f, -0.24f, -0.3f, 0, -50, 0, 0.85f),
            new Spot("Bip01 Spine1", 0.34f, -0.29f, 0.3f, 0, -130, 0, 0.85f),
            new Spot("Bip01 Spine1", 0.08f, -0.34f, -0.42f, 0, -22, 0, 0.85f),
            new Spot("Bip01 Spine1", 0.08f, -0.39f, 0.42f, 0, -158, 0, 0.85f)
        },
        {
            new Spot("Bip01 Pelvis", 0, 0, -0.36f, -90, -90, -15, 0.75f),
            new Spot("Bip01 Pelvis", 0, 0, 0.36f, -90, -90, -15, 0.75f),
            new Spot("Bip01 Pelvis", 0, -0.2f, -0.3f, -90, -90, -15, 0.75f),
            new Spot("Bip01 Pelvis", 0, -0.2f, 0.3f, -90, -90, -15, 0.75f)
        },
        {
            new Spot("Bip01 Pelvis", 0, -0.25f, -0.13f, 0, 0, 0, 0.5f),
            new Spot("Bip01 Pelvis", 0, -0.25f, 0.13f, 0, 0, 0, 0.5f),
            new Spot("Bip01 Pelvis", 0, -0.17f, 0.36f, 0, 0, 0, 0.5f),
            new Spot("Bip01 Pelvis", 0, -0.17f, -0.36f, 0, 0, 0, 0.5f)
        }
    };

    private final List<Weapon> seen = new ArrayList<>();
    private int held = -1;

    /** The knight has this in its hand now; null for what is no weapon. */
    void hold(Weapon w) {
        held = find(seen, w);
        if (w == null || held >= 0) return;
        if (seen.size() == MOST) seen.removeFirst();
        seen.add(w);
        held = seen.size() - 1;
    }

    List<Weapon> seen() { return seen; }

    int held() { return held; }

    /** Where {@code hand} is among the weapons, or -1. */
    static int find(List<Weapon> weapons, Weapon hand) {
        if (hand == null) return -1;
        for (int i = 0; i < weapons.size(); i++) if (weapons.get(i) != null && same(weapons.get(i), hand)) return i;
        return -1;
    }

    private static boolean same(Weapon a, Weapon b) {
        return a.id().isEmpty() || b.id().isEmpty() ? a.kind() == b.kind() && a.model().equals(b.model()) : a.id().equals(b.id());
    }

    /** What is worn while the weapon at {@code held} is in the hand. With {@code all} each one keeps its place when the hand changes. */
    static List<Place> places(List<Weapon> weapons, int held, boolean all) {
        List<Place> places = new ArrayList<>();
        int[] count = new int[Kind.values().length];
        for (int i = 0; i < weapons.size(); i++) {
            Weapon w = weapons.get(i);
            if (w == null) continue;
            Spot spot = SPOTS[w.kind().ordinal()][all ? count[w.kind().ordinal()]++ : 0];
            if (i == held) continue;
            places.add(new Place(w, spot));
            if (!all) break;
        }
        return places;
    }
}
