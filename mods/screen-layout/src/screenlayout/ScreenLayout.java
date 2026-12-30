package screenlayout;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class ScreenLayout implements Mod {
    /** What the player chose for a part. {@code x} and {@code y}: right and down from where the game puts it. */
    private record Choice(int x, int y, int seen, int size) {
        static Choice of(String s) {
            String[] p = s.split(",");
            try { return new Choice(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), p.length > 3 ? Integer.parseInt(p[3]) : 100); } catch (RuntimeException e) { return NONE; }
        }
        boolean none() { return x == 0 && y == 0 && seen == 100 && size == 100; }
    }

    /** A part on the screen now. {@code x} and {@code y}: where the game put it, counted from the lower left. */
    private static final class Part {
        final Object thing; final String key; final boolean card; final int y;
        /** {@code now}: where the part was last seen. */
        int x, now;
        Part(Object thing, String key, boolean card, int x, int y) { this.thing = thing; this.key = key; this.card = card; this.x = now = x; this.y = y; }
    }

    /** How a part is drawn away from its place: moved right and up, its size, and the same as the game keeps it. */
    private record Drawn(float right, float up, float size, Object offset) {}

    private static final String PARTY = "ui/hud_v2/interface_party.dat", CARD = "ui/hud_v2/interface_status-mini.dat";
    private static final Choice NONE = new Choice(0, 0, 100, 100);
    /** This much of a part always stays on the screen. */
    private static final int STAYS = 40, HANDLE_WIDTH = 130, HANDLE = 22, PROFILES = 3;
    private static final int[] SIZES = {100, 125, 150, 75};

    private ModContext game;
    private Object hud, laid;
    private ModContext.Panel panel;
    private final Map<Object, Part> parts = new WeakHashMap<>(), windows = new WeakHashMap<>();
    private final Map<Object, String> keys = new WeakHashMap<>();
    /** Whether a part has an arrow that slides it off the screen. */
    private final Map<Object, Boolean> folding = new WeakHashMap<>();
    private Part chosen;
    /** Parts drawn otherwise than the game lays them out, so that clicks can be read back the same way. */
    private final Map<Object, Drawn> drawn = new WeakHashMap<>();
    /** The other party members in levels, each by its place in the list. */
    private final Map<Object, Part> cards = new WeakHashMap<>();
    private MapLook look;
    private int profile = 1;
    private int width, height;

    @Override public void start(ModContext game) {
        this.game = game;
        panel = game.panel("", 0, 0);
        profile = Math.clamp(number(game.settings().get("profile")), 1, PROFILES);
        look = new MapLook(game, this::saved);
        game.onPatch("hit", (self, args) -> {
            Drawn d = drawn.get(self);
            if (d == null) return null;
            // the game draws a part larger or smaller around its middle
            float x = (int) game.call("x", self) + (int) game.call("width", self) / 2f, y = (int) game.call("y", self) + (int) game.call("height", self) / 2f;
            args[0] = Math.round(x + ((int) args[0] - x - d.right) / d.size);
            args[1] = Math.round(y + ((int) args[1] - y - d.up) / d.size);
            return null;
        });
        // a card may be drawn outside the list it belongs to, where the game would not look for it
        game.onPatch("over", (self, args) -> {
            if (self != hud) return null;
            for (Part p : cards.values()) {
                if (!drawn.containsKey(p.thing) || !(boolean) game.call("visible", p.thing)) continue;
                int left = (int) game.call("left", p.thing) - (int) game.call("x", p.thing), low = (int) game.call("low", p.thing) - (int) game.call("y", p.thing);
                Object hit = game.call("hit", p.thing, (int) args[0] - left, (int) args[1] - low);
                if (hit != null) return new ModContext.Answer(hit);
            }
            return null;
        });
        game.onPatch("hud", (self, args) -> { hud = self; parts.clear(); cards.clear(); chosen = null; return null; });
        game.onPatch("before", (self, args) -> { laid = args[0]; return null; });
        game.onPatch("after", (self, args) -> { if (laid == hud && hud != null) place(); laid = null; return null; });
        game.onTick(dt -> { try { if (hud == null) find(); look(); } catch (Throwable t) { throw new IllegalStateException(t); } });
        game.onPlace(p -> panel.show(false));
        game.command("layout", a -> {
            if (hud == null) return "Not here yet. Try again in a moment.";
            if (panel.showing()) { panel.show(false); return "The layout is kept."; }
            chosen = null;
            draw();
            panel.show(true);
            return null;
        });
    }

    /** Switched on in the middle of a place: the screen is there already, with every part where the game wants it. */
    private void find() throws Throwable {
        Object scene = game.scene(), root = scene == null ? null : game.call("ctx.root", game.call("scene.ctx", scene));
        for (int i = 0, n = root == null ? 0 : (int) game.call("root.count", root); i < n && hud == null; i++) {
            Object o = game.call("root.window", root, i);
            if (game.is("hud", o)) { hud = o; place(); }
        }
    }

    @Override public void stop() {
        List<Part> all = new ArrayList<>(windows.values());
        all.addAll(parts.values());
        all.addAll(cards.values());
        for (Part p : all) if (!choice(p.key).none()) try { put(p, NONE); } catch (Throwable t) { game.log(p.key + " stays moved: " + t); }
    }

    /** The game's own file name of an interface, the same in every version, or null for a part without one. */
    private String key(Object thing, boolean window) {
        return keys.computeIfAbsent(thing, t -> {
            try {
                Object config = game.call("interface.config", window ? game.call("frame.interface", t) : t), name = config == null ? null : game.call("config.name", config);
                return name == null ? "" : name.toString();
            } catch (Throwable e) { return ""; }
        });
    }

    private static int number(String s) {
        try { return Integer.parseInt(s.strip()); } catch (NumberFormatException e) { return 1; }
    }

    /** The first profile keeps the plain names it was saved under before there were profiles. */
    private String saved(String key) { return profile == 1 ? key : profile + ":" + key; }

    private Choice choice(String key) { String s = game.settings().get(saved(key)); return s.isEmpty() ? NONE : Choice.of(s); }

    /** The game has just put all parts of the screen where it wants them. */
    private void place() throws Throwable {
        for (int i = 0, n = (int) game.call("container.count", hud); i < n; i++) {
            Object c = game.call("container.get", hud, i);
            String k = key(c, false);
            if (k.isEmpty()) continue;
            Part p = new Part(c, k, false, (int) game.call("x", c), (int) game.call("y", c));
            parts.put(c, p);
            if (!choice(k).none()) put(p, choice(k));
        }
    }

    private boolean away(Part p) { try { return folded(p); } catch (Throwable t) { throw new IllegalStateException(t); } }

    private boolean folded(Part p) throws Throwable {
        return folding.computeIfAbsent(p.thing, t -> {
            try { game.call("fold.open", t); return true; } catch (Throwable e) { return false; }
        }) && !(boolean) game.call("fold.open", p.thing);
    }

    /** An arrow slides its part to and from the game's own place, step by step and without laying out the screen again. */
    private void slid() throws Throwable {
        for (Part p : parts.values()) {
            folded(p);
            int x = folding.get(p.thing) ? (int) game.call("x", p.thing) : p.now;
            if (x == p.now) continue;
            p.x = p.now = x;
            Choice c = choice(p.key);
            if (!c.none()) put(p, c);
        }
    }

    /** The list places its cards again whenever something changes, so a card keeps its place there and is only drawn elsewhere. */
    private boolean cards() throws Throwable {
        List<Object> now = new ArrayList<>();
        for (Part p : parts.values()) if (p.key.equals(PARTY)) cards(p.thing, now);
        if (cards.keySet().equals(new HashSet<>(now))) return false;
        cards.clear();
        for (Object o : now) {
            Part p = new Part(o, "card/Party " + (cards.size() + 1), true, 0, 0);
            cards.put(o, p);
            if (!choice(p.key).none()) put(p, choice(p.key));
        }
        return true;
    }

    private void cards(Object in, List<Object> found) throws Throwable {
        for (int i = 0, n = (int) game.call("container.count", in); i < n; i++) {
            Object c = game.call("container.get", in, i);
            if (key(c, false).equals(CARD)) found.add(c);
            else if (game.is("com.threerings.opengl.gui.Container", c)) cards(c, found);
        }
    }

    /** Windows come and go: each gets its place once, so that the game's own dragging still works. */
    private void look() throws Throwable {
        Object root = hud == null ? null : game.call("window.root", hud);
        if (root == null) return;
        int w = (int) game.call("root.width", root), h = (int) game.call("root.height", root);
        if (w != width || h != height) { width = w; height = h; windows.clear(); if (panel.showing()) draw(); }
        Set<Object> open = new HashSet<>();
        // some parts slide in at a new place, which ends with the game's own idea of how to draw them
        for (Map.Entry<Object, Drawn> e : drawn.entrySet()) if (game.call("offset.now", e.getKey()) != e.getValue().offset) game.call("offset", e.getKey(), e.getValue().offset);
        slid();
        boolean news = cards();
        for (int i = 0, n = (int) game.call("root.count", root); i < n; i++) {
            Object o = game.call("root.window", root, i);
            if (o == hud || key(o, true).isEmpty()) continue;
            int ow = (int) game.call("width", o), oh = (int) game.call("height", o);
            // not laid out yet, or a curtain over everything
            if (ow == 0 || oh == 0 || ow > w * 9 / 10 && oh > h * 9 / 10) continue;
            open.add(o);
            if (windows.containsKey(o)) continue;
            Part p = new Part(o, key(o, true), false, (int) game.call("x", o), (int) game.call("y", o));
            windows.put(o, p);
            news = true;
            if (!choice(p.key).none()) put(p, choice(p.key));
        }
        if (windows.keySet().retainAll(open) | news && panel.showing()) draw();
    }

    private void put(Part p, Choice c) throws Throwable {
        game.call("alpha", p.thing, c.seen / 100f);
        if (p.card) { draw(p, c.x, -c.y, c.size); return; }
        int[] b = bounds(p.thing, c.size / 100f);
        int x = p.x + c.x, y = p.y - c.y, left = b[2], low = b[3];
        // left and low: how far the drawn part begins inside (or, when larger, outside) the place the game counts with
        if (width > 0 && folded(p)) {
            // folded away: only the arrow shows, at the edge of the screen
            int w = (int) game.call("width", p.thing);
            x = p.x < 0 ? Math.round((p.x + w) * c.size / 100f) - left - b[0] : p.x + w > width ? width - Math.round((width - p.x) * c.size / 100f) - left : p.x;
        } else if (width > 0) x = Math.clamp(x, STAYS - b[0] - left, Math.max(STAYS - b[0], width - STAYS) - left);
        if (height > 0) y = Math.clamp(y, STAYS - b[1] - low, Math.max(STAYS - b[1], height - STAYS) - low);
        game.call("move", p.thing, x, y);
        p.now = x;
        draw(p, 0, 0, c.size);
    }

    private void draw(Part p, int right, int up, int size) throws Throwable {
        Object offset = game.call("transform", null, game.call("vector", null, (float) right, (float) up), 0f, size / 100f);
        if (right != 0 || up != 0 || size != 100) drawn.put(p.thing, new Drawn(right, up, size / 100f, offset));
        else if (drawn.remove(p.thing) == null) return;
        game.call("offset", p.thing, offset);
    }

    /** Width and height as drawn, and how far that begins from the game's own left and lower edge. */
    private int[] bounds(Object thing, float s) throws Throwable {
        int w = (int) game.call("width", thing), h = (int) game.call("height", thing), dw = Math.round(w * s), dh = Math.round(h * s);
        return new int[]{dw, dh, (w - dw) / 2, (h - dh) / 2};
    }

    private void save(Part p, Choice c) {
        game.settings().set(saved(p.key), c.none() ? "" : c.x + "," + c.y + "," + c.seen + "," + c.size);
        change(p, c);
    }

    private void change(Part p, Choice c) { try { put(p, c); } catch (Throwable t) { throw new IllegalStateException(t); } }

    private void draw() {
        panel.clear();
        List<int[]> taken = new ArrayList<>();
        List<Part> all = new ArrayList<>(windows.values());
        all.addAll(parts.values());
        all.addAll(cards.values());
        try {
            for (Part p : all) {
                if (!(boolean) game.call("visible", p.thing) || (int) game.call("width", p.thing) == 0) continue;
                Drawn d = drawn.getOrDefault(p.thing, new Drawn(0, 0, 1, null));
                int[] b = bounds(p.thing, d.size);
                int x = Math.clamp((int) game.call("left", p.thing) + b[2] + Math.round(d.right), 0, Math.max(0, width - HANDLE_WIDTH));
                int y = Math.clamp(height - (int) game.call("low", p.thing) - b[3] - b[1] - Math.round(d.up), 0, Math.max(0, height - HANDLE));
                for (boolean free = false; !free; ) {
                    free = true;
                    for (int[] t : taken) if (Math.abs(t[0] - x) < HANDLE_WIDTH && Math.abs(t[1] - y) < HANDLE) { y = t[1] + HANDLE; free = false; }
                }
                taken.add(new int[]{x, y});
                Choice[] from = {null};
                panel.handle(x, y, HANDLE_WIDTH, HANDLE, name(p.key), (dx, dy, done) -> {
                    if (from[0] == null) from[0] = choice(p.key);
                    Choice c = new Choice(from[0].x + (away(p) ? 0 : dx), from[0].y + dy, from[0].seen, from[0].size);
                    if (!done) { change(p, c); return; }
                    from[0] = null;
                    chosen = p;
                    save(p, c);
                    draw();
                });
            }
        } catch (Throwable t) { throw new IllegalStateException(t); }
        int x = width / 2 - 270, y = height / 2 - 40;
        panel.text(x, y, 540, 20, chosen == null ? "Drag a name to move that part. Click one to choose it." : name(chosen.key) + " is chosen.");
        if (chosen != null) {
            Part p = chosen;
            Choice c = choice(p.key);
            panel.button(x, y + 26, 100, 28, "Seen " + c.seen + "%", () -> { save(p, new Choice(c.x, c.y, c.seen <= 20 ? 100 : c.seen - 20, c.size)); draw(); });
            panel.button(x + 440, y + 26, 100, 28, "Size " + c.size + "%", () -> {
                int next = SIZES[0];
                for (int i = 0; i < SIZES.length; i++) if (SIZES[i] == c.size) next = SIZES[(i + 1) % SIZES.length];
                save(p, new Choice(c.x, c.y, c.seen, next));
                draw();
            });
            panel.button(x + 110, y + 26, 100, 28, "Put back", () -> { save(p, NONE); draw(); });
        }
        panel.button(x + 220, y + 26, 100, 28, "All back", () -> {
            for (String k : game.settings().keys()) if (profile == 1 ? !k.equals("profile") && !k.matches("\\d:.*") : k.startsWith(profile + ":")) game.settings().set(k, "");
            for (Part p : all) change(p, NONE);
            look.read();
            draw();
        });
        panel.button(x + 220, y + 60, 100, 28, "Profile " + profile, () -> {
            profile = profile % PROFILES + 1;
            game.settings().set("profile", Integer.toString(profile));
            for (Part p : all) change(p, choice(p.key));
            look.read();
            draw();
        });
        look.draw(panel, x, y + 94, this::draw);
        panel.button(x + 330, y + 26, 100, 28, "Done", () -> panel.show(false));
    }

    /** "ui/hud_v2/interface_menu-left.dat" is "Menu left". */
    private static String name(String key) {
        String[] path = key.replace(".dat", "").split("/");
        String n = path[path.length - 1].replaceFirst("^interface(_v\\d+)?_?", "");
        if (n.isEmpty()) n = path[Math.max(0, path.length - 2)];
        n = n.replaceAll("[_-]+", " ").strip();
        return n.isEmpty() ? key : n.substring(0, 1).toUpperCase(Locale.ROOT) + n.substring(1);
    }
}
