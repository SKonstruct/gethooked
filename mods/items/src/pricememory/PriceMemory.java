package pricememory;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import com.sirdank.gethooked.api.ModContext.Answer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Remembers the buy prices of the auctions the player looked at. It asks the server for nothing. */
public final class PriceMemory implements Mod {
    private static final int KEEP = 300, FOUND = 8;
    private static final long DAY = 86_400_000;
    private static final float SAVE = 30;

    /** For one piece, of the auction with this number. */
    record Seen(long auction, double price, long when) {}

    private final Map<String, List<Seen>> all = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private ModContext game;
    private Path file;
    private int days;
    private boolean changed;
    private float save;
    private Object ctx, item;

    @Override public void start(ModContext game) throws IOException {
        this.game = game;
        days = game.settings().number("days");
        file = game.folder().resolve("prices.txt");
        load();
        game.onPatch("listed", (self, args) -> { Object scene = game.scene(); if (scene != null) remember(game.call("scene.ctx", scene), args[0]); return null; });
        for (String tip : List.of("tip", "recipe")) {
            game.onPatch(tip, (self, args) -> { ctx = args[0]; item = args[2]; return null; });
            game.onPatch(tip + ".text", (self, args) -> {
                Object c = ctx, i = item;
                ctx = item = null;
                String more = c == null || i == null || unique(i) ? "" : about(name(i, c));
                return more.isEmpty() ? null : new Answer((((String) args[0]).isEmpty() ? "" : args[0] + "\n\n") + "In auctions: " + more);
            });
        }
        game.onTick(dt -> { if ((save += dt) > SAVE) { save = 0; store(); } });
        game.command("prices", a -> find(a.strip().toLowerCase(Locale.ROOT)));
    }

    @Override public void stop() { store(); }

    /** Gear with bonuses of its own has no common price. */
    private boolean unique(Object i) throws Throwable {
        return game.is("com.threerings.projectx.item.data.LevelItem", i) && game.call("item.variants", i) != null;
    }

    private String name(Object i, Object c) throws Throwable {
        Object n = game.call("item.name", i, c);
        return n == null ? "" : n.toString().strip();
    }

    private void remember(Object c, Object listing) throws Throwable {
        int price = (int) game.call("listing.price", listing), count = Math.max(1, (int) game.call("listing.count", listing)), id = (int) game.call("listing.item", listing);
        if (price <= 0) return;
        Object reference = game.call("listing.reference", null, c, id, game.call("listing.args", listing));
        Object config = game.call("reference.item", null, game.call("ctx.configs", c), reference);
        Object made = config == null ? null : game.call("item.make", config, c, id, reference);
        if (made == null || unique(made)) return;
        String name = name(made, c);
        if (!name.isEmpty()) add(name, new Seen((long) game.call("listing.id", listing), (double) price / count, System.currentTimeMillis()));
    }

    private void add(String name, Seen s) {
        List<Seen> l = all.computeIfAbsent(name, k -> new ArrayList<>());
        l.removeIf(o -> o.auction == s.auction);
        l.add(s);
        if (l.size() > KEEP) l.removeFirst();
        changed = true;
    }

    private String about(String name) {
        List<Seen> l = recent(name);
        if (l.isEmpty()) return "";
        return l.size() == 1 ? crowns(l.getFirst().price) + " crowns, seen once"
            : crowns(average(l)) + " crowns on average, " + l.size() + " seen, last " + crowns(l.getLast().price);
    }

    /** Older ones stay in the file, so that a longer time can be chosen later. */
    private List<Seen> recent(String name) {
        long from = days <= 0 ? 0 : System.currentTimeMillis() - days * DAY;
        return all.getOrDefault(name, List.of()).stream().filter(s -> s.when > from).toList();
    }

    /** Without the prices far from the middle one: a joke price would move the average of a few auctions a lot. */
    static double average(List<Seen> l) {
        double[] p = l.stream().mapToDouble(Seen::price).sorted().toArray();
        // the lower one of two: prices asked in vain are too high, hardly ever too low
        double middle = p[(p.length - 1) / 2];
        return java.util.Arrays.stream(p).filter(x -> x >= middle / 2 && x <= middle * 2).average().orElse(middle);
    }

    private static String crowns(double n) { return n < 10 && n != Math.rint(n) ? String.format("%.1f", n) : String.format("%,d", Math.round(n)); }

    private String find(String words) {
        List<String> names = all.keySet().stream().filter(n -> !words.isEmpty() && n.toLowerCase(Locale.ROOT).contains(words) && !recent(n).isEmpty()).toList();
        if (words.isEmpty()) return "Prices of " + all.size() + " items so far. /prices <name> shows one. They come from the auctions you look at.";
        if (names.isEmpty()) return "No price seen for \"" + words + "\".";
        StringBuilder s = new StringBuilder();
        names.stream().limit(FOUND).forEach(n -> s.append(s.isEmpty() ? "" : "\n").append(n).append(": ").append(about(n)));
        return names.size() > FOUND ? s + "\nand " + (names.size() - FOUND) + " more" : s.toString();
    }

    private void load() throws IOException {
        if (!Files.exists(file)) return;
        for (String line : Files.readAllLines(file)) {
            String[] p = line.split("\t");
            try { if (p.length == 4) all.computeIfAbsent(p[0], k -> new ArrayList<>()).add(new Seen(Long.parseLong(p[1]), Double.parseDouble(p[2]), Long.parseLong(p[3]))); }
            catch (NumberFormatException e) { game.log("skipped: " + line); }
        }
    }

    private void store() {
        if (!changed) return;
        changed = false;
        List<String> lines = new ArrayList<>();
        all.forEach((n, l) -> l.forEach(s -> lines.add(n + "\t" + s.auction + "\t" + s.price + "\t" + s.when)));
        try {
            Path next = file.resolveSibling("prices.new");
            Files.write(next, lines);
            Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { game.log("not saved: " + e); }
    }
}
