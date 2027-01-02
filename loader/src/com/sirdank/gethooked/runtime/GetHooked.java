package com.sirdank.gethooked.runtime;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import com.sirdank.gethooked.patch.Patcher;
import com.sirdank.gethooked.resolve.GameIndex;
import com.sirdank.gethooked.resolve.Json;
import com.sirdank.gethooked.resolve.Symbols;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.zip.ZipFile;

/** Resolves the hooks for the installed game, loads the mods, and runs the services behind {@link ModContext}. */
public final class GetHooked {

    private static final int STRIKES = 3;
    /** What the game's chat method returns when a line was handled. */
    private static final Object CHAT_DONE = "success";
    /** The connection, its wire format, the login and the updater: no patch may sit there. */
    private static final List<String> NO_PATCH = List.of("com/threerings/presents/", "com/threerings/io/", "com/threerings/nio/", "com/threerings/froth/", "com/threerings/getdown/");

    /** Nor may a mod call these: they talk to others in the player's name. */
    private static final List<String> NO_CALL = List.of("com/threerings/crowd/chat/client/", "com/threerings/projectx/client/chat/", "com/threerings/projectx/uplink/");
    /** The game's own modifier bits for Ctrl and Shift. */
    private static final Integer CTRL_SHIFT = 24;
    /** Above the health bar, right of the knight's name: the game draws nothing there. */
    private static final int ROW_X = 340, ROW_Y = 2, ROW_HEIGHT = 18, ROW_LENGTH = 90;

    private final Path dir;
    private final Patcher patcher = new Patcher();
    private final Map<String, String> featureState = new TreeMap<>();
    private final Map<String, Loaded> mods = new LinkedHashMap<>();
    private final Map<String, String> refused = new LinkedHashMap<>();
    /** The versions of refused mods, by the names in {@link #refused}. */
    private final Map<String, String> versions = new HashMap<>();
    private final Map<String, String> returns = new LinkedHashMap<>();
    private Map<String, Object> pack = Map.of();
    private Symbols symbols;
    private InputGuard input;
    private volatile GameUi ui;
    private Desktop desktop;
    private volatile int ping = -1;
    /** Symbols of the pack that mods may use as if they were their own. */
    private java.util.Set<String> shared = java.util.Set.of();
    private ClassLoader game;
    /** Where the player is now, for mods that start in the middle. */
    private ModContext.Place here;
    private final Switchboard board = new Switchboard(this);
    private float look;
    private boolean started;

    private final List<Sub<Consumer<ModContext.Place>>> onPlace = new CopyOnWriteArrayList<>();
    private final List<Sub<Consumer<Float>>> onTick = new CopyOnWriteArrayList<>();
    private final List<Sub<Consumer<Integer>>> onKey = new CopyOnWriteArrayList<>();
    private final List<Sub<Consumer<ModContext.ChatLine>>> onChat = new CopyOnWriteArrayList<>();
    private final List<Sub<java.util.function.Predicate<ModContext.ChatLine>>> hideChat = new CopyOnWriteArrayList<>();
    private final Map<String, Sub<Function<String, String>>> commands = new java.util.concurrent.ConcurrentHashMap<>();
    private final List<GameUi.Text> texts = new CopyOnWriteArrayList<>();
    /** What mods put next to each other in one text. */
    private final List<GameUi.Text> lines = new CopyOnWriteArrayList<>();
    private final List<GameUi.Text> rows = new ArrayList<>();
    private final List<GameUi.Panel> panels = new CopyOnWriteArrayList<>();
    /** The game is handling a mouse button the player let go, and no mod has used that yet. */
    private boolean click;
    /** The mod whose button is being clicked. */
    private Loaded clicked;
    /** Each a mod's camera limits; the last one counts. */
    private final List<float[]> cameras = new CopyOnWriteArrayList<>();

    private static volatile GetHooked current;

    /** The one running in this JVM, for the launcher's diagnostics. */
    public static GetHooked current() { return current; }

    private record Sub<H>(Loaded mod, H handler) {}

    /** The version of this gethooked, as in the file VERSION. */
    public static String version() {
        try (InputStream in = GetHooked.class.getResourceAsStream("/com/sirdank/gethooked/version")) { return in == null ? "0" : new String(in.readAllBytes(), StandardCharsets.UTF_8).strip(); } catch (IOException e) { return "0"; }
    }

    static void log(String s) { System.out.println("[gethooked] " + s); }

    /** Never throws: whatever goes wrong, the game starts without mods. */
    public static GetHooked boot(List<Path> gameJars, Path dir) {
        GetHooked m = new GetHooked(dir);
        long t = System.nanoTime();
        try {
            m.resolve(gameJars);
        } catch (Throwable e) {
            log("off: " + e);
        }
        current = m;
        m.writeStatus();
        log("ready in " + (System.nanoTime() - t) / 1_000_000 + " ms");
        return m;
    }

    private GetHooked(Path dir) { this.dir = dir; }

    public Patcher patcher() { return patcher; }

    public Map<String, String> features() { return featureState; }

    public java.util.Set<String> modIds() { return mods.keySet(); }

    public Map<String, String> refusedMods() { return refused; }

    public Symbols symbols() { return symbols; }

    // ---- resolving

    private void resolve(List<Path> jars) throws IOException {
        // a newer symbol pack next to the mods wins over the built-in one, so a broken hook can be fixed without a release
        Path newer = dir.resolve("gethooked-core.json");
        try (InputStream in = Files.isRegularFile(newer) ? Files.newInputStream(newer) : GetHooked.class.getResourceAsStream("/com/sirdank/gethooked/gethooked-core.json")) {
            pack = Json.object(Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)));
        }
        shared = java.util.Set.copyOf(Json.strings(pack.get("shared")));
        List<ModFile> found = scan(), files = found.stream().flatMap(f -> f.units().stream()).toList();
        StringBuilder key = new StringBuilder(pack.toString());
        for (ModFile f : files) key.append(f.id).append(f.symbols);
        Path cache = dir.resolve("cache").resolve(hash(jars, key.toString()) + ".txt");
        // plain lines, not Properties.store: that needs locale data, which cannot load while this is the system class loader's constructor
        Properties saved = new Properties();
        if (Files.isRegularFile(cache)) for (String l : Files.readAllLines(cache)) { int i = l.indexOf('='); if (i > 0) saved.setProperty(l.substring(0, i), l.substring(i + 1)); }

        symbols = new Symbols(saved.isEmpty() ? GameIndex.of(jars) : GameIndex.of(List.of()));
        symbols.add(Json.object(pack.get("symbols")), "");
        for (ModFile f : files) symbols.add(prefixed(f), f.id + ":");
        for (String id : symbols.ids()) {
            String v = saved.getProperty(id);
            if (v == null) { try { saved.setProperty(id, text(symbols.get(id))); } catch (Symbols.Unresolved e) { if (saved.getProperty("?" + id) == null) saved.setProperty("?" + id, e.getMessage()); } }
            else { String[] p = v.split(" ", -1); symbols.seed(id, new Symbols.Symbol(p[0], p.length > 1 ? p[1] : null, p.length > 1 ? p[2] : null)); }
        }
        if (!Files.exists(cache)) {
            Files.createDirectories(cache.getParent());
            try (var old = Files.list(cache.getParent())) { for (Path p : old.toList()) Files.delete(p); }
            Path tmp = cache.resolveSibling(cache.getFileName() + ".tmp");
            Files.write(tmp, saved.stringPropertyNames().stream().sorted().map(k -> k + "=" + saved.getProperty(k).replace('\n', ' ')).toList());
            Files.move(tmp, cache, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }

        // the parsed game (about 50 MiB) is not needed any more: go on with the answers only
        Symbols answers = new Symbols(GameIndex.of(List.of()));
        answers.add(Json.object(pack.get("symbols")), "");
        for (ModFile f : files) answers.add(prefixed(f), f.id + ":");
        for (String id : symbols.ids()) try { answers.seed(id, symbols.get(id)); } catch (Symbols.Unresolved e) { answers.fail(id, saved.getProperty("?" + id, e.getMessage())); }
        symbols = answers;
        input = new InputGuard(jars);

        Json.object(pack.get("hooks")).forEach((id, h) -> hook(id, Json.object(h), "", saved));
        Json.object(pack.get("features")).forEach((id, f) -> featureState.put(id, feature(Json.object(f), saved)));
        if (off("ready") && off("tick")) {
            String why = "mods cannot start on this game build: " + patcher.state().get("ready") + "; " + patcher.state().get("tick");
            log(why);
            for (ModFile f : found) refused.put(f.id, why);
        }
        // known once the game runs; "check" must not take it for missing
        featureState.put("desktop", "ok");
        featureState.forEach((f, s) -> { if (!s.equals("ok")) log("feature " + f + " is off: " + s); });

        for (ModFile f : files) f.patches.forEach((n, p) -> hook(f.id + ":" + n, Json.object(p), f.id + ":", saved));
        for (ModFile f : found) mods.put(f.id, new Loaded(f, null));
    }

    private boolean off(String hook) { return !patcher.state().getOrDefault(hook, "ok").equals("ok"); }

    private static String text(Symbols.Symbol s) { return s.name() == null ? s.owner() : s.owner() + " " + s.name() + " " + s.desc(); }

    /** "@x" inside a mod means its own symbol x if it has one, else the core's. */
    private static Map<String, Object> prefixed(ModFile f) {
        Map<String, Object> out = new LinkedHashMap<>();
        f.symbols.forEach((k, v) -> out.put(k, own(f, v)));
        return out;
    }

    private static Object own(ModFile f, Object v) {
        return switch (v) {
            case String s when s.startsWith("@") && f.symbols.containsKey(s.substring(1)) -> "@" + f.id + ":" + s.substring(1);
            case List<?> l -> l.stream().map(x -> own(f, x)).toList();
            case Map<?, ?> m -> { Map<String, Object> o = new LinkedHashMap<>(); m.forEach((k, x) -> o.put((String) k, own(f, x))); yield o; }
            case null -> null;
            default -> v;
        };
    }

    private void hook(String id, Map<String, Object> h, String prefix, Properties saved) {
        String target = String.valueOf(h.get("in")).substring(1);
        if (!prefix.isEmpty() && symbols.ids().contains(prefix + target)) target = prefix + target;
        try {
            Symbols.Symbol at = symbols.get(target);
            String no = prefix.isEmpty() ? null : NO_PATCH.stream().anyMatch(at.owner()::startsWith) ? at.owner() : input.refuses(at.owner());
            if (no != null) { patcher.state().put(id, "mods may not patch this: " + no); return; }
            boolean exit = "exit".equals(h.get("at")), cancel = says(h, "cancel"), args = says(h, "args"), result = says(h, "result");
            if (exit ? cancel || args : result) { patcher.state().put(id, "\"cancel\" and \"args\" go with \"enter\", \"result\" with \"exit\""); return; }
            if (result && at.desc().endsWith(")V")) { patcher.state().put(id, at + " returns nothing"); return; }
            returns.put(id, at.desc());
            patcher.add(new Patcher.Hook(id, at, exit ? Patcher.At.EXIT : Patcher.At.ENTER, cancel, args, result));
        } catch (Symbols.Unresolved e) {
            patcher.state().put(id, saved.getProperty("?" + target, e.getMessage()));
        }
    }

    private static boolean says(Map<String, Object> hook, String fact) { return Boolean.TRUE.equals(hook.get(fact)); }

    private String feature(Map<String, Object> f, Properties saved) {
        for (String h : Json.strings(f.get("hooks"))) { String s = patcher.state().get(h); if (s != null && !s.equals("ok")) return s; }
        for (String u : Json.strings(f.get("uses"))) { try { symbols.get(u); } catch (Symbols.Unresolved e) { return saved.getProperty("?" + u, e.getMessage()); } }
        return "ok";
    }

    private static String hash(List<Path> jars, String extra) throws IOException {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            d.update(extra.getBytes(StandardCharsets.UTF_8));
            // names and checksums from the directory of the jar: a few milliseconds, no unpacking
            for (Path j : jars) if (Files.isRegularFile(j)) try (ZipFile z = new ZipFile(j.toFile())) {
                z.stream().forEach(e -> d.update((e.getName() + e.getCrc() + "\n").getBytes(StandardCharsets.UTF_8)));
            }
            return HexFormat.of().formatHex(d.digest()).substring(0, 32);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    // ---- mods

    /** Mods that are here and do not start: the launcher lists them in off.txt, and the player's last word in the game is in switched.txt. */
    private Map<String, Boolean> switches;

    private boolean isOff(String mod) {
        if (switches == null) {
            switches = new TreeMap<>();
            for (String l : lines("off.txt")) switches.put(l.strip(), false);
            for (String l : lines("switched.txt")) { String[] p = l.strip().split("="); if (p.length == 2) switches.put(p[0], p[1].equals("on")); }
        }
        return !switches.getOrDefault(mod, true);
    }

    private List<String> lines(String file) {
        try { return Files.isRegularFile(dir.resolve(file)) ? Files.readAllLines(dir.resolve(file)) : List.of(); } catch (IOException e) { log(file + ": " + e); return List.of(); }
    }

    /** The player's own click: counts at once, and for the next start. The launcher takes switched.txt over. */
    public synchronized void byPlayer(String mod, boolean on) {
        Loaded l = mods.get(mod);
        if (l == null || on == (l.mod != null)) return;
        if (on) l.start(game); else { l.stop(null); refused.remove(mod); }
        isOff(mod);
        switches.put(mod, on);
        try {
            Map<String, String> all = new TreeMap<>();
            for (String s : lines("switched.txt")) { String[] p = s.strip().split("="); if (p.length == 2) all.put(p[0], p[1]); }
            all.put(mod, on ? "on" : "off");
            Path half = dir.resolve("switched.txt.new");
            Files.write(half, all.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList());
            Files.move(half, dir.resolve("switched.txt"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { log("switches: " + e); }
        writeStatus();
    }

    /** By name, for the player. */
    List<ModFile> files() { return mods.values().stream().map(l -> l.file).sorted(Comparator.comparing(f -> f.name, String.CASE_INSENSITIVE_ORDER)).toList(); }

    ModSettings settings(String mod) { return mods.get(mod).saved(); }

    /** The player changed settings of this mod: it is told, or starts anew when it does not listen. */
    synchronized void changed(String mod) {
        Loaded l = mods.get(mod);
        if (l == null || l.mod == null) return;
        if (l.parts.isEmpty()) { l.changed(); return; }
        for (Loaded p : l.parts) {
            boolean on = l.saved().on(p.file.key);
            if (on != p.wanted) { refused.remove(p.file.id); if (on) p.start(game); else { p.wanted = false; p.stop(null); } }
            else if (p.mod != null && !p.chosen().equals(p.heard)) p.changed();
        }
        writeStatus();
    }

    private List<ModFile> scan() throws IOException {
        List<ModFile> found = new ArrayList<>();
        if (!Files.isDirectory(dir)) return found;
        try (var list = Files.list(dir)) {
            for (Path p : list.filter(x -> x.toString().endsWith(".zip") || x.toString().endsWith(".jar")).sorted().toList()) {
                try {
                    ModFile f = ModFile.read(p);
                    if (f == null) continue;
                    if (found.stream().anyMatch(x -> x.id.equals(f.id))) throw new IllegalArgumentException("another file has the same id " + f.id);
                    found.add(f);
                } catch (Exception e) {
                    versions.put(p.getFileName().toString().replaceFirst("\\.(zip|jar)$", ""), ModFile.versionOf(p));
                    refuse(p.getFileName().toString(), String.valueOf(e.getMessage()));
                }
            }
        }
        // later files give way in a conflict; then "after" first, file name otherwise
        for (ModFile f : List.copyOf(found)) for (ModFile g : List.copyOf(found)) {
            if (f != g && found.contains(f) && found.contains(g) && (f.conflicts.contains(g.id) || g.conflicts.contains(f.id))) {
                ModFile loser = isOff(f.id) != isOff(g.id) ? isOff(f.id) ? f : g : found.indexOf(f) > found.indexOf(g) ? f : g;
                found.remove(loser);
                versions.put(loser.id, loser.version);
                refuse(loser.id, "cannot run together with " + (loser == f ? g : f).id);
            }
        }
        List<ModFile> order = new ArrayList<>();
        while (!found.isEmpty()) {
            ModFile next = found.stream().filter(f -> found.stream().noneMatch(o -> o != f && f.after.contains(o.id))).findFirst().orElse(null);
            if (next == null) { found.sort(Comparator.comparing(f -> f.id)); next = found.getFirst(); log("mods wait for each other; starting with " + next.id); }
            found.remove(next);
            order.add(next);
        }
        return order;
    }

    /** What keeps this mod, or this part of one, from starting on this game, or nothing. */
    List<String> problems(ModFile f) {
        List<String> why = new ArrayList<>();
        for (String r : f.requires) if (r.startsWith("@")) {
            try { symbols.get(key(f, r.substring(1))); } catch (Symbols.Unresolved | IllegalArgumentException e) { why.add(e.getMessage()); }
        } else if (!has(r)) why.add("this game build has no " + r + " (" + featureState.getOrDefault(r, "unknown feature") + ")");
        for (String p : f.patches.keySet()) { String s = patcher.state().get(f.id + ":" + p); if (s != null && !s.equals("ok")) why.add("patch " + p + ": " + s); }
        return why;
    }

    /** The mod's own symbol, or one that gethooked shares. */
    private String key(ModFile f, String symbol) {
        if (f.symbols.containsKey(symbol)) return f.id + ":" + symbol;
        if (shared.contains(symbol)) return symbol;
        throw new IllegalArgumentException("neither mod.json nor gethooked's shared list has a symbol " + symbol);
    }

    private void refuse(String mod, String why) { refused.put(mod, why); log("mod " + mod + " is off: " + why); if (started) writeStatus(); }

    /** For the launcher: which mods run, and why the others do not. A file that is no mod counts under its name without the ending. */
    private synchronized void writeStatus() {
        StringBuilder s = new StringBuilder("{\"mods\":{");
        Map<String, String> all = new TreeMap<>();
        refused.forEach((k, why) -> { if (!isPart(k)) all.put(k.replaceFirst("\\.(zip|jar)$", ""), why); });
        // a mod whose parts do not all run is on and says which
        mods.forEach((k, l) -> all.putIfAbsent(k, String.join("; ", l.parts.stream().filter(p -> refused.containsKey(p.file.id)).map(p -> p.file.name + ": " + refused.get(p.file.id)).toList())));
        all.forEach((id, why) -> {
            Loaded l = mods.get(id);
            if (s.charAt(s.length() - 1) != '{') s.append(',');
            s.append(quoted(id)).append(":{\"version\":").append(quoted(l == null ? versions.getOrDefault(id, "") : l.file.version)).append(",\"on\":").append(l != null && l.mod != null).append(",\"why\":").append(quoted(why)).append('}');
        });
        try {
            if (!Files.isDirectory(dir)) return;
            Path tmp = dir.resolve("status.json.tmp");
            Files.writeString(tmp, s.append("}}\n"));
            Files.move(tmp, dir.resolve("status.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log("status: " + e);
        }
    }

    boolean isPart(String id) { return mods.values().stream().anyMatch(l -> l.parts.stream().anyMatch(p -> p.file.id.equals(id))); }

    private static String quoted(String v) {
        StringBuilder s = new StringBuilder("\"");
        for (char c : v.toCharArray()) if (c == '"' || c == '\\') s.append('\\').append(c); else if (c < ' ') s.append(' '); else s.append(c);
        return s.append('"').toString();
    }

    /** Main thread, when the window exists and before the game sets up its own parts. {@code game} is the loader of the game's classes. */
    public synchronized void start(ClassLoader game) {
        if (started || symbols == null) return;
        started = true;
        this.game = game;
        ui = new GameUi(symbols, game);
        Json.object(pack.get("features")).forEach((id, f) -> {
            if (!has(id)) return;
            // a hook can resolve and still fail when its class loads
            for (String h : Json.strings(Json.object(f).get("hooks"))) { String s = patcher.state().getOrDefault(h, "ok"); if (!s.equals("ok")) { featureState.put(id, s); log("feature " + id + " is off: " + s); return; } }
            for (String u : Json.strings(Json.object(f).get("uses"))) try { ui.link(u); } catch (Throwable t) { featureState.put(id, "could not link " + u + ": " + t); log("feature " + id + " is off: " + featureState.get(id)); return; }
        });
        try { desktop = new Desktop(game, System.getProperty("os.name", "")); featureState.put("desktop", "ok"); } catch (ReflectiveOperationException | LinkageError e) { featureState.put("desktop", String.valueOf(e.getMessage())); }
        for (Loaded l : List.copyOf(mods.values())) if (!isOff(l.file.id)) l.start(game);
        if (has("panel")) panels.add(board.panel());
        writeStatus();
    }

    /** Hooks go live as soon as the game's classes load; mods start at the "ready" hook. */
    public void install(ClassLoader game) {
        Hooks.on("ready", (self, args) -> { if (ui == null) start(game); if (ui != null) ui.app = self; return null; });
        Hooks.on("tick", (self, args) -> {
            // frames only run after the ready hook. No start by now means that hook is missing: start without the HUD, and say so
            if (ui == null) { log("the ready hook did not run (" + patcher.state().getOrDefault("ready", "never called") + "); starting mods without it"); featureState.put("hud", "the ready hook did not run"); start(game); }
            tick((Float) args[0]); return null; });
        Hooks.on("mouse.up", (self, args) -> { click = true; return null; });
        Hooks.on("mouse.done", (self, args) -> { click = false; return null; });
        // every key event of the game passes here: presses and releases, and typed characters with the code -1
        Set<Integer> down = new HashSet<>();
        Hooks.on("key", (self, args) -> {
            if (ui == null || args[1] == null) return null;
            int code = (int) ui.call("key.code", args[1]);
            if (code < 0) return null;
            if ((int) ui.call("key.type", args[1]) != 0) down.remove(code);
            // once for each press, however long the key is held
            else if (down.add(code) && (code >= 256 || !typing())) each(onKey, h -> h.accept(code));
            return null; });
        Hooks.on("scene", (self, args) -> { if (ui != null) ui.scene = self; return null; });
        Hooks.on("ping", (self, args) -> { ping = (Integer) args[0]; return null; });
        Hooks.on("place", (self, args) -> {
            if (ui != null) ui.scene = null;
            ping = -1;
            String type = args[1] == null ? "" : args[1].getClass().getName();
            ModContext.Place p = new ModContext.Place((Integer) args[0], type, args[1] != null && isLevel(args[1].getClass()));
            here = p;
            each(onPlace, h -> h.accept(p));
            return null;
        });
        Hooks.on("camera.modifiers", (self, args) -> cameras.isEmpty() ? null : CTRL_SHIFT);
        Hooks.on("camera.view", (self, args) -> { if (ui != null) { ui.view(self); if (!cameras.isEmpty()) ui.cameraLimits(cameras.getLast()); } return null; });
        Hooks.on("chat.typed", (self, args) -> { if (ui != null) ui.chat = self; return typed((String) args[1]); });
        Hooks.on("chat.in", (self, args) -> {
            if (ui != null) ui.chat = self;
            if (ui == null || args[0] == null || onChat.isEmpty() && hideChat.isEmpty()) return null;
            ModContext.ChatLine l = line(self, args[0], (String) args[1]);
            each(onChat, h -> h.accept(l));
            boolean[] hide = {false};
            if (l.speaker().isEmpty()) each(hideChat, h -> hide[0] |= h.test(l));
            return hide[0] ? Hooks.STOP : null;
        });
    }

    private void tick(float dt) {
        click = false;
        each(onTick, h -> h.accept(dt));
        board.tick(dt);
        if ((look += dt) >= 1) {
            look = 0;
            for (Loaded l : List.copyOf(mods.values())) if (l.mod != null && l.saved().changedOutside()) changed(l.file.id);
        }
        List<StringBuilder> all = new ArrayList<>();
        for (GameUi.Text l : lines) {
            String text = l.text.strip();
            if (text.isEmpty()) continue;
            if (all.isEmpty() || all.getLast().length() + text.length() > ROW_LENGTH) all.add(new StringBuilder(text));
            else all.getLast().append("   \u00b7   ").append(text);
        }
        for (int i = 0; i < Math.max(all.size(), rows.size()); i++) {
            if (i == rows.size()) rows.add(null);
            GameUi.Text row = rows.get(i);
            if (i >= all.size()) { if (row != null) row.gone = true; rows.set(i, null); }
            else if (row == null) { rows.set(i, row = new GameUi.Text(ROW_X, ROW_Y + i * ROW_HEIGHT, all.get(i).toString())); texts.add(row); }
            else row.text = all.get(i).toString();
        }
        for (GameUi.Panel p : panels) {
            try { ui.update(p); } catch (Throwable e) { p.gone = true; log("panel failed: " + e); }
            if (p.gone) panels.remove(p);
        }
        for (GameUi.Text t : texts) {
            try { ui.update(t); } catch (Throwable e) { t.gone = true; log("hud text failed: " + e); }
            if (t.gone) texts.remove(t);
        }
    }

    private boolean typing() { try { return ui != null && ui.typing(); } catch (Throwable t) { return false; } }

    private Object typed(String text) {
        if (text == null || !text.startsWith("/")) return null;
        String[] p = text.substring(1).split("\\s+", 2);
        if (p[0].equalsIgnoreCase(Switchboard.COMMAND) && gameCommand(Switchboard.COMMAND) == null) {
            if (has("panel")) board.toggle(); else say("No windows for mods in this version of the game. The launcher has their switches.");
            return CHAT_DONE;
        }
        Sub<Function<String, String>> s = commands.get(p[0].toLowerCase(java.util.Locale.ROOT));
        if (s == null) return null;
        // again, because the game fills its table anew when the language changes
        String own = gameCommand(p[0].toLowerCase(java.util.Locale.ROOT));
        if (own != null) { log("/" + p[0] + " of mod " + s.mod.file.id + " did not run: the game has /" + own); return null; }
        String[] answer = {null};
        s.mod.guard(() -> answer[0] = s.handler.apply(p.length > 1 ? p[1].trim() : ""));
        if (answer[0] != null) say(answer[0]);
        return CHAT_DONE;
    }

    private String gameCommand(String name) { try { return ui == null ? null : ui.gameCommand(name); } catch (Throwable t) { log("game commands: " + t); return null; } }

    private void say(String text) { if (ui != null) try { ui.say(text); } catch (Throwable t) { log("say: " + t); } }

    static boolean isLevel(Class<?> c) {
        for (; c != null; c = c.getSuperclass()) if (c.getName().startsWith("com.threerings.projectx.dungeon.")) return true;
        return false;
    }

    /**
     * "message", "bundle" and "speaker" are kept field names of the streamed chat classes. The hook runs before the game
     * translates, so system lines are still names of translations: ask the game's own translation for the text.
     */
    private ModContext.ChatLine line(Object director, Object msg, String channel) throws Throwable {
        String text = field(msg, "message"), bundle = field(msg, "bundle"), key = bundle.isEmpty() ? "" : text.split("\\|", 2)[0];
        if (!bundle.isEmpty()) text = String.valueOf(ui.call("chat.xlate", director, bundle, text));
        String speaker = field(msg, "speaker");
        // the game shows this player's own whispers as another class on the same channel
        boolean whisper = "userChat".equals(channel) && !speaker.isEmpty() && !msg.getClass().getName().endsWith(".TellFeedbackMessage");
        return new ModContext.ChatLine(speaker, text, String.valueOf(channel), key, whisper);
    }

    private static String field(Object o, String name) {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try { var f = c.getDeclaredField(name); f.setAccessible(true); Object v = f.get(o); return v == null ? "" : v.toString(); }
            catch (NoSuchFieldException e) { /* look further up */ }
            catch (Exception e) { return ""; }
        }
        return "";
    }

    /** Checks a patch's answer here, where a mistake costs the mod a strike, and not in the game method. */
    private Object answer(String desc, Object v) {
        Class<?> r = java.lang.invoke.MethodType.fromMethodDescriptorString(desc, ui.loader()).wrap().returnType();
        if (r == Void.class) return Hooks.STOP;
        if (!r.isInstance(v)) throw new IllegalArgumentException("a patch answered " + v + ", the game method returns " + r.getName());
        return v;
    }

    /** The same for changed arguments. */
    private void checkArgs(String desc, Object[] args) {
        var types = java.lang.invoke.MethodType.fromMethodDescriptorString(desc, ui.loader());
        for (int i = 0; i < args.length; i++) {
            Class<?> p = types.parameterType(i);
            if (args[i] == null ? p.isPrimitive() : !types.wrap().parameterType(i).isInstance(args[i])) throw new IllegalArgumentException("a patch set argument " + i + " to " + args[i] + ", the game method takes " + p.getName());
        }
    }

    private interface Call<H> { void on(H h) throws Throwable; }
    private interface Run { void run() throws Throwable; }
    private interface Read<T> { T get() throws Throwable; }

    private <H> void each(List<Sub<H>> subs, Call<H> c) { for (Sub<H> s : subs) s.mod.guard(() -> c.on(s.handler)); }

    public boolean has(String feature) { return "ok".equals(featureState.get(feature)); }

    public synchronized boolean enabled(String mod) { Loaded l = mods.get(mod); return l != null && l.mod != null; }

    /** Works while the game runs: every registration of the mod is dropped, then its stop() runs. */
    public synchronized void disable(String mod, String why) { Loaded l = mods.get(mod); if (l != null && l.mod != null) l.stop(why); }

    public synchronized void enable(String mod, ClassLoader game) { Loaded l = mods.get(mod); if (l != null && l.mod == null) l.start(game); }

    private final class Loaded implements ModContext {
        final ModFile file;
        final List<Runnable> undo = new CopyOnWriteArrayList<>();
        /** Symbols that passed the check for calls. */
        final java.util.Set<String> callable = java.util.concurrent.ConcurrentHashMap.newKeySet();
        final List<Runnable> onSettings = new CopyOnWriteArrayList<>();
        /** The mod this is a part of, or null. */
        private final Loaded whole;
        final List<Loaded> parts;
        private ModSettings saved;
        private Settings settings;
        Mod mod;
        int strikes;
        /** Of a part: the player has it on, and its settings when it last heard of them. */
        boolean wanted;
        Map<String, String> heard = Map.of();

        Loaded(ModFile f, Loaded whole) {
            file = f;
            this.whole = whole;
            parts = f.parts.stream().map(p -> new Loaded(p, this)).toList();
        }

        /** What the player can choose, as it is now. */
        Map<String, String> chosen() {
            Map<String, String> all = new HashMap<>();
            file.defaults.keySet().forEach(k -> all.put(k, settings().get(k)));
            return all;
        }

        void changed() {
            heard = chosen();
            if (!onSettings.isEmpty()) { onSettings.forEach(r -> guard(r::run)); return; }
            stop(null);
            start(game);
        }

        /** Each part on its own: one that cannot run here leaves the others alone. */
        private void startParts() {
            mod = g -> {};
            refused.remove(file.id);
            for (Loaded p : parts) {
                refused.remove(p.file.id);
                p.takeOver();
                if (saved().on(p.file.key)) p.start(game); else p.wanted = false;
            }
            List<Loaded> on = parts.stream().filter(p -> p.wanted).toList();
            if (on.isEmpty() || on.stream().anyMatch(p -> p.mod != null)) return;
            mod = null;
            refuse(file.id, refused.get(on.getFirst().file.id));
        }

        /** What the mod that this part was before had saved. */
        private void takeOver() {
            if (file.was.isEmpty() || mods.containsKey(file.was)) return;
            Path old = dir.resolve("settings").resolve(file.was + ".properties"), data = dir.resolve("data").resolve(file.was), mine = data.resolveSibling(whole.file.id).resolve(file.key);
            try {
                if (Files.isRegularFile(old)) {
                    ModSettings before = new ModSettings(old, Map.of());
                    for (String k : before.keys()) if (!saved().keys().contains(file.key + "." + k)) saved().set(file.key + "." + k, before.get(k));
                    Files.delete(old);
                }
                if (Files.isDirectory(data) && !Files.exists(mine)) { Files.createDirectories(mine.getParent()); Files.move(data, mine); }
            } catch (IOException e) { log("not taken over from " + file.was + ": " + e); }
        }

        void start(ClassLoader game) {
            if (!parts.isEmpty()) { startParts(); return; }
            strikes = 0;
            wanted = true;
            heard = chosen();
            List<String> missing = problems(file);
            if (!missing.isEmpty()) { refuse(file.id, missing.getFirst()); return; }
            try {
                Class<?> c = Class.forName(file.entry, true, new ModFile.Loader(file, game));
                mod = (Mod) c.getDeclaredConstructor().newInstance();
                mod.start(this);
                refused.remove(file.id);
                log("mod " + file.id + " " + file.version + " started");
                Place p = here;
                if (p != null) for (Sub<Consumer<Place>> s : onPlace) if (s.mod == this) guard(() -> s.handler.accept(p));
            } catch (Throwable t) {
                stop(null);
                refuse(file.id, "failed to start: " + t);
            }
        }

        void stop(String why) {
            for (Loaded p : parts) if (p.mod != null) p.stop(null);
            Mod m = mod;
            mod = null;
            undo.forEach(Runnable::run);
            undo.clear();
            if (m != null) try { m.stop(); } catch (Throwable t) { log(file.id + " stop: " + t); }
            if (why != null) refuse(file.id, why);
        }

        /** The file with the settings; a part's are in its mod's. */
        ModSettings saved() {
            if (whole != null) return whole.saved();
            if (saved == null) saved = new ModSettings(dir.resolve("settings").resolve(file.id + ".properties"), file.defaults);
            return saved;
        }

        @Override public Settings settings() {
            if (settings == null) settings = whole == null ? saved() : saved().under(file.key + ".");
            return settings;
        }

        private String key(String symbol) { return GetHooked.this.key(file, symbol); }

        private void game() { if (!file.declared.contains("game")) throw new IllegalStateException("objects of the game need \"uses\": [\"game\"] in mod.json"); }

        void guard(Run r) {
            if (mod == null) return;
            try { r.run(); } catch (Throwable t) {
                log("mod " + file.id + " threw " + t);
                if (++strikes >= STRIKES) stop("failed " + STRIKES + " times, last: " + t);
            }
        }

        private Subscription sub(Runnable remove) { undo.add(remove); return () -> { remove.run(); undo.remove(remove); }; }

        private void need(String feature) { if (!GetHooked.this.has(feature)) throw new IllegalStateException("this game build has no " + feature + ": " + why(feature)); }

        private <H> Subscription listen(String feature, List<Sub<H>> to, H h) {
            need(feature);
            Sub<H> s = new Sub<>(this, java.util.Objects.requireNonNull(h));
            to.add(s);
            return sub(() -> to.remove(s));
        }

        @Override public String id() { return file.id; }
        @Override public void log(String line) { GetHooked.log(file.id + ": " + line); }
        @Override public boolean has(String feature) { return GetHooked.this.has(feature); }
        @Override public String why(String feature) { return featureState.getOrDefault(feature, "unknown feature"); }
        @Override public Subscription onPlace(Consumer<Place> h) { return listen("place", onPlace, h); }
        @Override public Subscription onTick(Consumer<Float> h) { return listen("tick", onTick, h); }
        @Override public Subscription onKey(Consumer<Integer> h) { return listen("keys", onKey, h); }
        @Override public Subscription hideChat(java.util.function.Predicate<ChatLine> h) { return listen("chat.filter", hideChat, h); }
        @Override public String placeTitle() { need("place.title"); return ui.title(); }
        @Override public String levelKind() { need("level.kind"); return read("", ui::levelKind); }
        @Override public int ping() { need("ping"); return ping; }
        @Override public int crowns() { need("player"); return read(-1, ui::crowns); }
        @Override public Map<String, Integer> items() { need("player"); return read(Map.of(), ui::items); }
        @Override public List<Status> statuses() { need("status"); return read(List.of(), ui::statuses); }
        @Override public boolean focused() { need("desktop"); return read(true, desktop::focused); }
        @Override public void alert(String title, String text) { need("desktop"); desktop.alert(title, text); }

        private boolean told;

        /** A place that is still loading or closing has no answer yet, which is not the mod's mistake. */
        private <T> T read(T none, Read<T> r) {
            try { return r.get(); } catch (Throwable t) { if (!told) log("nothing to read: " + t); told = true; return none; }
        }

        @Override public Subscription onChat(Consumer<ChatLine> h) { return listen("chat.receive", onChat, h); }

        @Override public Subscription command(String name, Function<String, String> h) {
            need("chat.command");
            String n = name.toLowerCase(java.util.Locale.ROOT);
            if (n.equals(Switchboard.COMMAND)) throw new IllegalStateException("/" + n + " is gethooked's own");
            if (!n.matches("[a-z][a-z0-9_-]{0,31}")) throw new IllegalArgumentException("bad command name " + name);
            String own = gameCommand(n);
            if (own != null) throw new IllegalStateException("/" + n + " is taken: the game has /" + own);
            Sub<Function<String, String>> s = new Sub<>(this, h), other = commands.putIfAbsent(n, s);
            if (other != null) throw new IllegalStateException("/" + n + " already belongs to " + other.mod.file.id);
            return sub(() -> commands.remove(n, s));
        }

        @Override public void say(String text) { need("chat.command"); GetHooked.this.say(text); }

        @Override public HudText hudText(int x, int y, String text) {
            need("hud");
            GameUi.Text t = new GameUi.Text(x, y, text);
            texts.add(t);
            Subscription s = sub(() -> t.gone = true);
            return new HudText() {
                @Override public void set(String v) { t.text = String.valueOf(v); }
                @Override public void cancel() { s.cancel(); }
            };
        }

        @Override public HudText hudLine(String text) {
            need("hud");
            GameUi.Text t = new GameUi.Text(0, 0, text);
            lines.add(t);
            Subscription s = sub(() -> lines.remove(t));
            return new HudText() {
                @Override public void set(String v) { t.text = String.valueOf(v); }
                @Override public void cancel() { s.cancel(); }
            };
        }

        @Override public boolean held(int key) { need("keys"); return read(false, () -> ui.held(key)); }

        @Override public Panel panel(String title, int width, int height) {
            need("panel");
            GameUi.Panel p = new GameUi.Panel(String.valueOf(title), width, height);
            panels.add(p);
            Subscription s = sub(() -> p.gone = true);
            return new Panel() {
                @Override public void text(int x, int y, int w, int h, String text) { p.add(x, y, w, h, text, null, null, null); }
                @Override public void button(int x, int y, int w, int h, String text, Runnable click) {
                    java.util.Objects.requireNonNull(click);
                    p.add(x, y, w, h, text, () -> { clicked = Loaded.this; try { guard(click::run); } finally { clicked = null; } }, null, null);
                }
                @Override public void field(int x, int y, int w, int h, String text, Consumer<String> typed) {
                    need("panel.field");
                    java.util.Objects.requireNonNull(typed);
                    p.add(x, y, w, h, text, null, null, t -> guard(() -> typed.accept(t)));
                }
                @Override public void handle(int x, int y, int w, int h, String text, Drag drag) {
                    java.util.Objects.requireNonNull(drag);
                    p.add(x, y, w, h, text, () -> {}, (dx, dy, done) -> guard(() -> drag.moved(dx, dy, done)), null);
                }
                @Override public void clear() { p.clear(); }
                @Override public void show(boolean on) { p.on = on; }
                @Override public void keys(boolean on) { p.keys = on; }
                @Override public boolean showing() { return p.on && !p.gone; }
                @Override public void cancel() { s.cancel(); }
            };
        }

        @Override public List<List<String>> emotes() { need("emote"); return read(List.of(), () -> ui.commands("EMOTE")); }

        @Override public void emote(String name) { run("EMOTE", name); }

        @Override public List<List<String>> places() { need("travel"); return read(List.of(), () -> ui.commands("GO")); }

        @Override public void go(String name) { run("GO", name); }

        private void run(String kind, String name) {
            need(kind.equals("GO") ? "travel" : "emote");
            if (clicked != this || !click) throw new IllegalStateException((kind.equals("GO") ? "a journey" : "an emote") + " needs a click of the player on this mod's button, and each click does one");
            click = false;
            try { ui.command(kind, name); } catch (RuntimeException e) { throw e; } catch (Throwable t) { throw new IllegalStateException(name + ": " + t, t); }
        }

        @Override public Subscription freeCamera(float lowest, float highest, float nearest, float farthest) {
            need("camera");
            if (!(lowest >= -90 && lowest <= highest && highest <= 90 && nearest > 0 && nearest <= farthest)) throw new IllegalArgumentException("camera limits " + lowest + " to " + highest + ", " + nearest + " to " + farthest);
            float[] limits = {(float) Math.toRadians(lowest), (float) Math.toRadians(highest), nearest, farthest};
            cameras.add(limits);
            camera();
            return sub(() -> { cameras.remove(limits); camera(); });
        }

        private void camera() { try { ui.cameraLimits(cameras.isEmpty() ? null : cameras.getLast()); } catch (Throwable t) { GetHooked.log("camera: " + t); } }

        @Override public Object call(String symbol, Object self, Object... args) throws Throwable {
            game();
            String key = key(symbol);
            if (!callable.contains(symbol)) {
                String owner = symbols.get(key).owner(), no = NO_PATCH.stream().anyMatch(owner::startsWith) || NO_CALL.stream().anyMatch(owner::startsWith) ? owner : input.refuses(owner);
                if (no != null) throw new IllegalStateException("mods may not call this: " + no);
                callable.add(symbol);
            }
            Object[] all = args;
            if (self != null) { all = new Object[args.length + 1]; all[0] = self; System.arraycopy(args, 0, all, 1, args.length); }
            return ui.call(key, all);
        }

        @Override public Object scene() { game(); need("scene"); return ui.scene; }
        @Override public Object knight() { game(); need("knight"); return read(null, ui::knight); }

        @Override public boolean is(String type, Object value) {
            game();
            try { return ui.is(type.startsWith("com.") ? type : key(type), value); } catch (Exception e) { throw new IllegalArgumentException(type + ": " + e.getMessage(), e); }
        }

        @Override public Subscription onSettings(Runnable handler) {
            onSettings.add(java.util.Objects.requireNonNull(handler));
            return sub(() -> onSettings.remove(handler));
        }

        @Override public Subscription onPatch(String patch, PatchHandler h) {
            String key = file.id + ":" + patch;
            if (!file.patches.containsKey(patch)) throw new IllegalArgumentException("mod.json has no patch " + patch);
            boolean change = says(Json.object(file.patches.get(patch)), "args");
            Hooks.on(key, (self, args) -> {
                Object[] out = {null}, mine = change ? args.clone() : args;
                guard(() -> {
                    Answer a = h.call(self, mine);
                    Object v = a == null ? null : answer(returns.get(key), a.value());
                    if (change) { checkArgs(returns.get(key), mine); System.arraycopy(mine, 0, args, 0, args.length); }
                    out[0] = v;
                });
                return out[0];
            });
            return sub(() -> Hooks.off(key));
        }

        @Override public Path folder() {
            Path p = whole == null ? dir.resolve("data").resolve(file.id) : dir.resolve("data").resolve(whole.file.id).resolve(file.key);
            try { Files.createDirectories(p); } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
            return p;
        }
    }
}
