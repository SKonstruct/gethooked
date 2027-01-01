package com.sirdank.gethooked.runtime;

import com.sirdank.gethooked.resolve.Symbols;
import com.sirdank.gethooked.resolve.Symbols.Symbol;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.Map;

/** Calls into the game through resolved symbols. The only class that touches game objects for the API. */
final class GameUi {
    private final Map<String, MethodHandle> handles = new HashMap<>();
    private final Symbols symbols;
    private final ClassLoader game;
    Object app, chat, scene;

    GameUi(Symbols symbols, ClassLoader game) { this.symbols = symbols; this.game = game; }

    ClassLoader loader() { return game; }

    /** Links a symbol without running anything of the game. Everything becomes (Object...)Object. */
    MethodHandle link(String id) throws Exception {
        MethodHandle h = handles.get(id);
        if (h != null) return h;
        Symbol s = symbols.get(id);
        Class<?> c = Class.forName(s.owner().replace('/', '.'), false, game);
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        if (!s.desc().startsWith("(")) {
            var f = c.getDeclaredField(s.name());
            f.setAccessible(true);
            h = lookup.unreflectGetter(f);
        } else {
            MethodType t = MethodType.fromMethodDescriptorString(s.desc(), game);
            if (s.name().equals("<init>")) {
                var k = c.getDeclaredConstructor(t.parameterArray());
                k.setAccessible(true);
                h = lookup.unreflectConstructor(k);
            } else {
                var m = c.getDeclaredMethod(s.name(), t.parameterArray());
                m.setAccessible(true);
                h = lookup.unreflect(m);
            }
        }
        h = h.asSpreader(Object[].class, h.type().parameterCount()).asType(MethodType.methodType(Object.class, Object[].class));
        handles.put(id, h);
        return h;
    }

    Object call(String id, Object... args) throws Throwable { return (Object) link(id).invokeExact(args); }

    private static final String[] LIMITS = {"orbit.minElevation", "orbit.maxElevation", "orbit.minDistance", "orbit.maxDistance"};
    private java.lang.ref.WeakReference<Object> orbit = new java.lang.ref.WeakReference<>(null);
    private float[] own;

    /** The game shows a level or a place: this is the camera of it. */
    void view(Object view) throws Throwable {
        Object o = call("view.camera", view);
        if (o == orbit.get()) return;
        orbit = new java.lang.ref.WeakReference<>(o);
        own = null;
    }

    private final Map<String, Class<?>> types = new HashMap<>();

    /** {@code name}: a kept class name of the game, or the id of a resolved symbol for a class. */
    boolean is(String name, Object o) throws Exception {
        if (o == null) return false;
        Class<?> c = types.get(name);
        if (c == null) types.put(name, c = Class.forName(name.startsWith("com.") ? name : symbols.get(name).owner().replace('/', '.'), false, game));
        return c.isInstance(o);
    }

    /** The scene hands out a cover around this player's knight; the game draws and moves what is in it. */
    Object knight() throws Throwable {
        Object own = scene == null ? null : call("own", scene);
        if (own == null && scene != null) own = readyRoom();
        Object knight = own == null ? null : call("sprite.impl", own);
        return is("com.threerings.projectx.client.sprite.KnightSprite", knight) ? knight : null;
    }

    /** There the knight is only a picture in the room, not the player's place in it. Null anywhere else. */
    private Object readyRoom() throws Throwable {
        if (noReadyRoom) return null;
        try {
            return is("readyroom", scene) ? call("readyroom.own", scene) : null;
        } catch (Symbols.Unresolved e) {
            noReadyRoom = true;
            return null;
        }
    }

    private boolean noReadyRoom;

    /** Null brings back the limits the game had. */
    void cameraLimits(float[] l) throws Throwable {
        Object o = orbit.get();
        if (o == null || l == null && own == null) return;
        if (own == null) { own = new float[4]; for (int i = 0; i < 4; i++) own[i] = (float) call(LIMITS[i], o); }
        if (l == null) l = own;
        call("orbit.setCoordLimits", o, l[0], l[1], l[2], l[3]);
    }

    String title() {
        String area = part("scene.area"), level = part("scene.level");
        return area.isEmpty() || level.isEmpty() ? area + level : area + ": " + level;
    }

    /** Empty when the game has none, or fails because the place is still loading. */
    private String part(String id) {
        if (scene == null) return "";
        try { Object o = call(id, scene); return o == null ? "" : o.toString().strip(); } catch (Throwable t) { return ""; }
    }

    private Object player() throws Throwable { return scene == null ? null : call("ctx.player", call("scene.ctx", scene)); }

    int crowns() throws Throwable { Object p = player(); return p == null ? -1 : (int) call("player.crowns", p); }

    Map<String, Integer> items() throws Throwable {
        Map<String, Integer> all = new java.util.TreeMap<>();
        Object p = player(), set = p == null ? null : call("player.items", p);
        if (set != null) for (Object i : (Iterable<?>) set) {
            Object name = call("item.name", i, call("scene.ctx", scene));
            if (name != null) all.merge(name.toString(), Math.max(1, (int) call("item.count", i)), Integer::sum);
        }
        return all;
    }

    /** What belongs to the party or the place the player is in, if it has the field {@code id}: some places have another kind of object. */
    private Object party(String id) throws Throwable {
        Object ctx = scene == null ? null : call("scene.ctx", scene), dir = ctx == null ? null : call("ctx.party", ctx), party = dir == null ? null : call("party.object", dir);
        return party != null && Class.forName(symbols.get(id).owner().replace('/', '.'), false, game).isInstance(party) ? party : null;
    }

    String levelKind() throws Throwable {
        Object party = party("level.kind"), kind = party == null ? null : call("level.kind", party);
        return kind instanceof Enum<?> e ? e.name() : "";
    }

    java.util.List<com.sirdank.gethooked.api.ModContext.Status> statuses() throws Throwable {
        Object p = player(), party = p == null ? null : party("party.status");
        if (party == null) return java.util.List.of();
        Object ctx = call("scene.ctx", scene);
        java.util.List<com.sirdank.gethooked.api.ModContext.Status> found = new java.util.ArrayList<>();
        int me = (int) call("dobject.oid", p), now = (int) call("scene.time", scene);
        Object set = call("party.status", party);
        if (set != null) for (Object s : (Iterable<?>) set) {
            if ((int) call("member.oid", s) != me) continue;
            Object[] what = (Object[]) call("status.conditions", s);
            int[] until = (int[]) call("status.expires", s);
            for (int i = 0; what != null && until != null && i < Math.min(what.length, until.length); i++) {
                if (what[i] == null || until[i] <= now) continue;
                found.add(new com.sirdank.gethooked.api.ModContext.Status(condition(ctx, (String) call("reference.name", what[i])), (until[i] - now) / 1000f));
            }
        }
        return found;
    }

    /** The word the game has for it, else the last part of its config's name. */
    private String condition(Object ctx, String config) throws Throwable {
        String known = words.get(config);
        if (known == null) words.put(config, known = word(ctx, config));
        return known;
    }

    /** The game writes a trace to its log for each question it has no word for, so each is asked once. */
    private final Map<String, String> words = new HashMap<>();

    private String word(Object ctx, String config) throws Throwable {
        String last = config.substring(config.lastIndexOf('/') + 1), key = "m." + last.split("[ _,(]")[0].toLowerCase(java.util.Locale.ROOT);
        String word = String.valueOf(call("ctx.xlate", ctx, "status", key));
        return word.isEmpty() || word.contains(key) ? last : word.replace("{0}", "").strip();
    }

    static final class Text {
        final int x, y;
        volatile String text;
        volatile boolean gone;
        private String shown;
        private Object window, label;

        Text(int x, int y, String text) { this.x = x; this.y = y; this.text = text; }
    }

    /** Main thread. Makes, moves, changes or removes the window so that it shows what {@code t} says. */
    void update(Text t) throws Throwable {
        if (app == null) return;
        Object root = call("app.getRoot", app);
        if (root == null) return;
        if (t.gone) {
            if (t.window != null) call("root.removeWindow", root, t.window);
            t.window = null;
            return;
        }
        boolean added = t.window != null && (boolean) call("window.isAdded", t.window);
        if (added && t.text.equals(t.shown)) return;
        if (t.window == null) {
            t.window = call("window.new", app, call("layout.new"));
            call("component.setStyle", t.window, "Default/Container");
            call("window.setLayer", t.window, 50);
            t.label = call("label.new", app, t.text);
            // the one style with a dark edge around the letters, for bright ground
            call("component.setStyle", t.label, "Default/ChatOverlayText");
            call("container.add", t.window, t.label, call("layout.CENTER"));
            // the game looks for what is under the mouse among hoverable parts only: clicks go to what lies below
            call("component.setHoverable", t.window, false);
            call("component.setHoverable", t.label, false);
        }
        if (!added) call("root.addWindow", root, t.window);
        call("label.setText", t.label, t.text);
        call("window.pack", t.window);
        int h = (int) call("component.getHeight", t.window);
        call("component.setLocation", t.window, t.x, (int) call("root.height", root) - t.y - h);
        t.shown = t.text;
    }

    /** What the player writes goes to a part that has the focus. */
    boolean typing() throws Throwable {
        Object root = app == null ? null : call("app.getRoot", app), focus = root == null ? null : call("root.focus", root);
        for (Class<?> c = focus == null ? null : focus.getClass(); c != null; c = c.getSuperclass()) if (c.getName().endsWith(".EditableTextComponent")) return true;
        return false;
    }

    boolean held(int key) throws Throwable {
        Object root = app == null ? null : call("app.getRoot", app);
        return root != null && !typing() && ((Map<?, ?>) call("root.pressed", root)).containsKey(key);
    }

    /** A mod's window. Its parts are made anew after each change, on the main thread. */
    static final class Panel {
        private record Part(int x, int y, int width, int height, String text, Runnable click, com.sirdank.gethooked.api.ModContext.Drag drag, java.util.function.Consumer<String> typed, String style) {}

        /** A part that can be dragged, as it is on the screen now. {@code held}: where the pointer was at the start. */
        private static final class Handle { Object button; int x, y; com.sirdank.gethooked.api.ModContext.Drag drag; int[] held; }

        /** A text field as it is on the screen now, and what it said last. */
        private static final class Field { Object part; String text; java.util.function.Consumer<String> typed; }

        final String title;
        final int width, height;
        private final java.util.List<Part> parts = new java.util.ArrayList<>();
        private final java.util.List<Handle> handles = new java.util.ArrayList<>();
        private final java.util.List<Field> fields = new java.util.ArrayList<>();
        private Object window;
        private boolean changed = true;
        volatile boolean on, gone, keys;

        Panel(String title, int width, int height) { this.title = title; this.width = width; this.height = height; }

        synchronized void add(int x, int y, int w, int h, String text, Runnable click, com.sirdank.gethooked.api.ModContext.Drag drag, java.util.function.Consumer<String> typed) { add(x, y, w, h, text, click, drag, typed, null); }

        /** {@code style}: one of the game's own, or null for the usual one. A name that the game does not have gives the usual one too. */
        synchronized void add(int x, int y, int w, int h, String text, Runnable click, com.sirdank.gethooked.api.ModContext.Drag drag, java.util.function.Consumer<String> typed, String style) { parts.add(new Part(x, y, w, h, String.valueOf(text), click, drag, typed, style)); changed = true; }

        synchronized void clear() { parts.clear(); changed = true; }
        private synchronized java.util.List<Part> take() { if (!changed) return null; changed = false; return java.util.List.copyOf(parts); }
    }

    /** The space that the frame's style keeps free on all sides, ours inside of it, and how far the content is below the title's plate. */
    private static final int INSET = 8, EDGE = 8, TOP = 38;

    void update(Panel p) throws Throwable {
        Object root = app == null ? null : call("app.getRoot", app);
        if (root == null) return;
        boolean added = p.window != null && (boolean) call("window.isAdded", p.window), show = p.on && !p.gone;
        if (!show) { if (added) call("root.removeWindow", root, p.window); return; }
        boolean frame = !p.title.isEmpty();
        int inset = frame ? INSET : 0, left = frame ? EDGE : 0, top = frame ? TOP : 0, wide = (int) call("root.width", root), high = (int) call("root.height", root);
        int w = p.width > 0 ? p.width + 2 * (left + inset) : wide, h = p.height > 0 ? p.height + top + left + 2 * inset : high;
        drag(p, root);
        for (Panel.Field f : java.util.List.copyOf(p.fields)) {
            String text = String.valueOf(call("field.text", f.part));
            if (!text.equals(f.text)) { f.text = text; f.typed.accept(text); }
        }
        if (p.window == null) {
            p.window = call("window.new", app, call("absolute.new", true));
            call("component.setStyle", p.window, frame ? "Window/Alert(Header)" : "Default/Container");
            call("window.setLayer", p.window, 20);
        }
        java.util.List<Panel.Part> parts = p.take();
        if (parts != null) {
            call("container.removeAll", p.window);
            p.handles.clear();
            p.fields.clear();
            if (!frame) call("component.setHoverable", p.window, false);
            else {
                put(p.window, left, -4, p.width - 36, 30, label(p.title.toUpperCase(java.util.Locale.ROOT), "Default/WindowTitle_Bold"));
                // the style hides the letter behind its own cross
                put(p.window, left + p.width - 26, -4, 28, 28, button("x", () -> p.on = false, "Default/Button Dismiss(Yellow)/Dismiss"));
            }
            for (Panel.Part a : parts) {
                if (a.typed != null) {
                    Panel.Field f = new Panel.Field();
                    f.part = call("field.new", app, a.text); f.text = a.text; f.typed = a.typed;
                    put(p.window, left + a.x, top + a.y, a.width, a.height, f.part);
                    p.fields.add(f);
                    continue;
                }
                Object part = a.click == null ? label(a.text, a.style != null ? a.style : frame ? "Default/Label" : "Default/ChatOverlayText") : button(a.text, a.click, a.style);
                put(p.window, left + a.x, top + a.y, a.width, a.height, part);
                if (a.drag == null) continue;
                Panel.Handle d = new Panel.Handle();
                d.button = part; d.drag = a.drag; d.x = inset + left + a.x; d.y = h - inset - top - a.y - a.height;
                p.handles.add(d);
            }
        }
        if (!added) call("root.addWindow", root, p.window);
        // as with the chat's own line: what has the focus gets the keys, and the knight stands still
        Object focus = call("root.focus", root);
        if (p.keys ? focus != p.window && !typing() : focus == p.window) call("root.requestFocus", root, p.keys ? p.window : null);
        call("component.setSize", p.window, w, h);
        call("component.setLocation", p.window, (wide - w) / 2, (high - h) / 2);
    }

    /** Moves the handle that the player holds along with the pointer. Only reads the mouse. */
    private void drag(Panel p, Object root) throws Throwable {
        for (Panel.Handle d : java.util.List.copyOf(p.handles)) {
            boolean down = (boolean) call("button.pressed", d.button);
            if (!down && d.held == null) continue;
            int x = (int) call("root.mouseX", root), y = (int) call("root.mouseY", root);
            if (d.held == null) d.held = new int[]{x, y};
            // the game counts upwards, mods count downwards
            int dx = x - d.held[0], dy = y - d.held[1];
            call("component.setLocation", d.button, d.x + dx, d.y + dy);
            if (!down) { d.x += dx; d.y += dy; d.held = null; }
            d.drag.moved(dx, -dy, !down);
        }
    }

    private void put(Object window, int x, int y, int w, int h, Object part) throws Throwable { call("container.add", window, part, call("rect.new", x, y, w, h)); }

    private Object label(String text, String style) throws Throwable {
        Object l = call("label.new", app, text);
        call("component.setStyle", l, style);
        call("component.setHoverable", l, false);
        return l;
    }

    private Object button(String text, Runnable click, String style) throws Throwable {
        Object b = call("button.new", app, text);
        if (style != null) call("component.setStyle", b, style);
        Class<?> listener = MethodType.fromMethodDescriptorString(symbols.get("component.onAction").desc(), game).parameterType(0);
        call("component.onAction", b, java.lang.reflect.Proxy.newProxyInstance(game, new Class<?>[]{listener}, (self, m, args) -> {
            if (m.getDeclaringClass() == Object.class) return m.getName().equals("equals") ? self == args[0] : m.getName().equals("hashCode") ? (Object) System.identityHashCode(self) : "button";
            click.run();
            return null;
        }));
        return b;
    }

    /** The commands the game itself counts as of one kind, such as EMOTE or GO: its handlers, each with its names. */
    java.util.List<java.util.List<String>> commands(String wanted) throws Throwable {
        Class<?> special = Class.forName(symbols.get("command.kind").owner().replace('/', '.'), false, game);
        Map<Object, java.util.TreeSet<String>> names = new java.util.IdentityHashMap<>();
        for (Map.Entry<?, ?> e : ((Map<?, ?>) call("chat.commands")).entrySet())
            if (special.isInstance(e.getValue()) && call("command.kind", e.getValue()) instanceof Enum<?> kind && kind.name().equals(wanted))
                names.computeIfAbsent(e.getValue(), k -> new java.util.TreeSet<>()).add(String.valueOf(e.getKey()));
        return names.values().stream().map(n -> java.util.List.copyOf(n)).sorted(java.util.Comparator.comparing(java.util.List::getFirst)).toList();
    }

    void command(String wanted, String name) throws Throwable {
        if (scene == null || commands(wanted).stream().noneMatch(e -> e.contains(name))) throw new IllegalArgumentException("the game has no command " + name + " here");
        Object director = call("ctx.chat", call("scene.ctx", scene)), place = call("scene.object", scene);
        Object answer = call("chat.request", director, place == null ? null : call("scene.speak", place), "/" + name, false);
        if (!"success".equals(answer)) call("chat.feedback", director, null, answer);
    }

    /** The game's own command that typing {@code name} means, or null. The game also takes the beginning of a name. */
    String gameCommand(String name) throws Throwable {
        Map<?, ?> all = (Map<?, ?>) call("chat.commands");
        if (all != null) for (Object k : all.keySet()) if (String.valueOf(k).startsWith(name)) return (String) k;
        return null;
    }

    void say(String text) throws Throwable {
        // "~" tells the game this is text, not the name of a translation; "|" would still split it
        if (chat != null) call("chat.feedback", chat, null, "~" + text.replace('|', '\u00a6'));
    }
}
