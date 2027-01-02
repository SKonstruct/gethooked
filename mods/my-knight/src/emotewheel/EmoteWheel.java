package emotewheel;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class EmoteWheel implements Mod {
    private static final int SLOTS = 12, WIDTH = 620, HEIGHT = 420, BUTTON = 124, LINE = 34;
    /** What the game calls a place in its command, and what a person calls it. */
    private static final Map<String, String> PLACES = Map.ofEntries(
        Map.entry("haven", "Haven"), Map.entry("townsquare", "Town Square"), Map.entry("bazaar", "Bazaar"), Map.entry("arcade", "Arcade"),
        Map.entry("garrison", "Garrison"), Map.entry("auction", "Auction House"), Map.entry("readyroom", "Ready Room"), Map.entry("alchemy", "Alchemy"),
        Map.entry("hoh", "Hall of Heroes"), Map.entry("training", "Training Hall"), Map.entry("lab", "Mission Lab"), Map.entry("guildhall", "Guild Hall"),
        Map.entry("punch", "UV (Punch)"), Map.entry("vise", "Vise"), Map.entry("bechamel", "Bechamel"), Map.entry("sybil", "Sybil"));

    private record Wedge(String label, Runnable click) {}

    private ModContext game;
    private ModContext.Panel wheel;
    private boolean stay;
    private List<String> first, travel;
    private int page;
    private boolean emoting, dancing;
    private Clips clips;

    @Override public void start(ModContext game) {
        this.game = game;
        clips = new Clips(game);
        ModContext.Settings settings = game.settings();
        stay = settings.on("stay");
        first = list(settings.get("first"));
        travel = list(settings.get("travel"));
        String k = settings.get("key").strip().toUpperCase(Locale.ROOT);
        // GLFW's codes for letters and digits are their characters
        int key = k.matches("[A-Z0-9]") ? k.charAt(0) : 'G';
        wheel = game.panel("", WIDTH, HEIGHT);
        game.onPlace(p -> wheel.show(false));
        game.onKey(c -> {
            // the character choice has no knight to do anything with
            if (c != key || !clips.ready()) return;
            boolean open = !wheel.showing();
            if (open) ring(false);
            wheel.show(open);
        });
    }

    @Override public void stop() { clips.stop(); }

    private static List<String> list(String text) { return List.of(text.toLowerCase(Locale.ROOT).split("[,\\s]+")); }

    private void ring(boolean emotes) {
        emoting = emotes;
        dancing = false;
        page = 0;
        fill();
    }

    /** The player's own order first; an emote or place has several names and shows once, by the name the player chose. */
    private static List<String> order(List<List<String>> have, List<String> wanted) {
        List<List<String>> all = new ArrayList<>(have);
        List<String> order = new ArrayList<>();
        for (String w : wanted) if (all.removeIf(n -> n.contains(w))) order.add(w);
        for (List<String> n : all) order.add(n.getFirst());
        return order;
    }

    private List<Wedge> wedges() {
        List<Wedge> out = new ArrayList<>();
        if (dancing) {
            clips.dances().forEach((dance, label) -> out.add(new Wedge(label, () -> {
                if (!stay) wheel.show(false);
                clips.dance(dance);
            })));
            return out;
        }
        for (String name : emoting ? order(game.emotes(), first) : order(game.places(), travel))
            out.add(new Wedge(emoting ? name : PLACES.getOrDefault(name, name), () -> {
                if (!stay) wheel.show(false);
                if (emoting) game.emote(name);
                else game.go(name);
            }));
        return out;
    }

    private void fill() {
        List<Wedge> all = wedges();
        // every page starts with the ways to the other rings
        boolean dances = emoting && !dancing && !clips.dances().isEmpty();
        int room = SLOTS - (dances ? 2 : 1), pages = Math.max(1, (all.size() + room - 1) / room);
        List<Wedge> shown = new ArrayList<>(all.subList(page * room, Math.min(all.size(), (page + 1) * room)));
        if (dancing) shown.addFirst(new Wedge("< Emotes", () -> ring(true)));
        else shown.addFirst(new Wedge(emoting ? "< Travel" : "Emotes >", () -> ring(!emoting)));
        if (dances) shown.add(1, new Wedge("Dances >", () -> { dancing = true; page = 0; fill(); }));
        wheel.clear();
        for (int i = 0; i < shown.size(); i++) {
            double turn = Math.TAU * i / SLOTS;
            int x = (int) Math.round(WIDTH / 2.0 + Math.sin(turn) * (WIDTH - BUTTON) / 2 - BUTTON / 2.0);
            int y = (int) Math.round(HEIGHT / 2.0 - Math.cos(turn) * (HEIGHT - LINE) / 2 - LINE / 2.0);
            wheel.button(x, y, BUTTON, LINE, shown.get(i).label(), shown.get(i).click());
        }
        int left = WIDTH / 2 - BUTTON / 2, middle = HEIGHT / 2;
        wheel.button(left, middle - LINE - 4, BUTTON, LINE, "More " + (page + 1) + "/" + pages, () -> { page = (page + 1) % pages; fill(); });
        wheel.button(left, middle + 4, BUTTON, LINE, "Close", () -> wheel.show(false));
    }
}
