package com.sirdank.gethooked.runtime;

import com.sirdank.gethooked.resolve.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** One mod archive with {@code "type": "code"} in its mod.json. */
final class ModFile {
    static final int API = 1;

    final Path path;
    final String id, name, version, entry, author, description;
    final List<String> requires, after, conflicts, declared;
    final Map<String, Object> symbols, patches;
    final Map<String, byte[]> files = new HashMap<>();
    final Set<String> uses;
    final List<Setting> settings = new ArrayList<>();
    final Map<String, String> defaults = new HashMap<>();
    /** What a mod of several is made of: each has its own entry, symbols, patches and switch. Empty for a plain mod. */
    final List<ModFile> parts = new ArrayList<>();
    /** Of a part: its key, and the id of the mod it was before. */
    final String key, was;

    /** One choice of the player's. {@code type}: switch, number, text or choice. */
    record Setting(String key, String name, String hint, String type, String def, List<String> options, int min, int max) {
        static Setting of(Map<String, Object> s) {
            String key = text(s.get("key")), type = text(s.get("type"));
            if (!key.matches("[A-Za-z0-9._-]{1,64}")) throw new IllegalArgumentException("a setting's \"key\" must be 1 to 64 of a-z, 0-9, ., - and _, not \"" + key + "\"");
            if (!Set.of("switch", "number", "text", "choice").contains(type)) throw new IllegalArgumentException("setting " + key + " has the type \"" + type + "\"; known are switch, number, text and choice");
            List<String> options = Json.strings(s.get("options"));
            if (type.equals("choice") && !options.contains(text(s.get("default")))) throw new IllegalArgumentException("setting " + key + " needs \"options\", and a \"default\" that is one of them");
            return new Setting(key, s.get("name") == null ? key : text(s.get("name")), text(s.get("hint")), type, text(s.get("default")), options, number(s.get("min"), 0), number(s.get("max"), 1_000_000));
        }
        private static int number(Object o, int or) { return o instanceof Double d ? d.intValue() : or; }
        private static String text(Object o) { return o == null ? "" : o instanceof Double d && d == Math.rint(d) ? String.valueOf(d.longValue()) : String.valueOf(o); }
        int inside(int n) { return Math.max(min, Math.min(max, n)); }
    }

    private ModFile(Path path, Map<String, Object> m, Map<String, byte[]> files) {
        this.path = path;
        this.files.putAll(files);
        id = String.valueOf(m.get("id"));
        if (!id.matches("[a-z][a-z0-9_-]{1,63}")) throw new IllegalArgumentException("\"id\" must be 2 to 64 of a-z, 0-9, - and _");
        name = String.valueOf(m.getOrDefault("name", id));
        version = String.valueOf(m.getOrDefault("version", "0"));
        author = String.valueOf(m.getOrDefault("author", ""));
        description = String.valueOf(m.getOrDefault("description", ""));
        key = was = "";
        boolean several = m.containsKey("parts");
        entry = several ? "" : entry(m);
        if (!(m.get("api") instanceof Double api) || api.intValue() != API) throw new IllegalArgumentException("needs mod API " + m.get("api") + ", this gethooked has " + API);
        if (m.get("loader") instanceof String least && older(GetHooked.version(), least)) throw new IllegalArgumentException("needs gethooked " + least + " or newer, this is " + GetHooked.version());
        requires = Json.strings(m.get("requires"));
        after = Json.strings(m.get("after"));
        conflicts = Json.strings(m.get("conflicts"));
        declared = Json.strings(m.get("uses"));
        symbols = Json.object(m.get("symbols"));
        patches = Json.object(m.get("patches"));
        for (Object o : Json.list(m.get("settings"))) {
            Setting s = Setting.of(Json.object(o));
            settings.add(s);
            defaults.put(s.key, s.def);
        }
        uses = Capabilities.of(files.entrySet().stream().filter(e -> e.getKey().endsWith(".class")).map(Map.Entry::getValue).toList());
        for (Object o : Json.list(m.get("parts"))) {
            ModFile part = new ModFile(this, Json.object(o));
            if (parts.stream().anyMatch(x -> x.id.equals(part.id))) throw new IllegalArgumentException("two parts have the key " + part.key);
            parts.add(part);
        }
        if (several && (parts.isEmpty() || !symbols.isEmpty() || !patches.isEmpty())) throw new IllegalArgumentException("with \"parts\", the entry, symbols and patches belong to a part");
        for (String u : uses) {
            if (Capabilities.REFUSED.contains(u)) throw new IllegalArgumentException("uses \"" + u + "\", which mods may not do");
            if (!declared.contains(u)) throw new IllegalArgumentException("uses \"" + u + "\" without saying so in mod.json (\"uses\")");
        }
    }

    /** A part shares the files and rights of its mod. Its settings start with its key and a dot, its switch is the setting with just the key. */
    private ModFile(ModFile all, Map<String, Object> m) {
        key = String.valueOf(m.get("key"));
        Setting on = all.settings.stream().filter(s -> s.key.equals(key)).findFirst().orElse(null);
        if (!key.matches("[a-z][a-z0-9_-]{0,31}") || on == null || !on.type.equals("switch")) throw new IllegalArgumentException("the part \"" + key + "\" needs a setting of the type switch with its key");
        path = all.path;
        files.putAll(all.files);
        // no id of a mod has a dot
        id = all.id + "." + key;
        name = on.name;
        version = all.version;
        author = all.author;
        description = on.hint;
        was = String.valueOf(m.getOrDefault("was", ""));
        entry = entry(m);
        requires = new ArrayList<>(Json.strings(all.requires));
        requires.addAll(Json.strings(m.get("requires")));
        after = conflicts = List.of();
        declared = all.declared;
        uses = all.uses;
        symbols = Json.object(m.get("symbols"));
        patches = Json.object(m.get("patches"));
        for (Setting s : all.settings) if (s.key.startsWith(key + ".")) { settings.add(s); defaults.put(s.key.substring(key.length() + 1), s.def); }
    }

    private String entry(Map<String, Object> m) {
        String e = String.valueOf(m.get("entry"));
        if (!files.containsKey(e.replace('.', '/') + ".class")) throw new IllegalArgumentException("entry class " + e + " is not in the file");
        return e;
    }

    /** What has code of its own to start: the mod, or its parts. */
    List<ModFile> units() { return parts.isEmpty() ? List.of(this) : parts; }

    /** Whether version {@code a} (1.2.3) comes before {@code b}. */
    static boolean older(String a, String b) {
        if (!b.matches("\\d{1,6}(\\.\\d{1,6}){0,2}")) throw new IllegalArgumentException("\"loader\" must look like 2.0.0");
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < 3; i++) {
            int p = i < x.length ? Integer.parseInt(x[i]) : 0, q = i < y.length ? Integer.parseInt(y[i]) : 0;
            if (p != q) return p < q;
        }
        return false;
    }

    /** Null when the archive is not a code mod. */
    static ModFile read(Path path) throws IOException {
        try (ZipFile zip = new ZipFile(path.toFile())) {
            Map<String, Object> m = info(zip);
            if (!"code".equals(m.get("type"))) return null;
            Map<String, byte[]> files = new HashMap<>();
            List<ZipEntry> entries = new ArrayList<>(zip.stream().filter(e -> !e.isDirectory()).toList());
            if (entries.size() > 5000) throw new IllegalArgumentException("too many files");
            for (ZipEntry e : entries) files.put(e.getName(), bytes(zip, e));
            for (String n : files.keySet()) if (n.endsWith(".class") && n.matches("(com/(threerings|samskivert|sirdank/gethooked)|java|javax|jdk|sun)/.*"))
                throw new IllegalArgumentException("brings its own " + n + "; a code mod cannot replace classes");
            return new ModFile(path, m, files);
        }
    }

    /** The version of a file that {@link #read} refused; empty when it does not say. */
    static String versionOf(Path path) {
        try (ZipFile zip = new ZipFile(path.toFile())) { return String.valueOf(info(zip).getOrDefault("version", "")); } catch (IOException | RuntimeException e) { return ""; }
    }

    private static Map<String, Object> info(ZipFile zip) throws IOException {
        ZipEntry json = zip.getEntry("mod.json");
        if (json == null) return Map.of();
        Map<String, Object> root = Json.object(Json.parse(new String(bytes(zip, json), StandardCharsets.UTF_8)));
        return root.containsKey("mod") ? Json.object(root.get("mod")) : root;
    }

    private static byte[] bytes(ZipFile zip, ZipEntry e) throws IOException {
        if (e.getSize() > 16 << 20) throw new IOException(e.getName() + " is too large");
        try (var in = zip.getInputStream(e)) {
            byte[] b = in.readNBytes((16 << 20) + 1);
            if (b.length > 16 << 20) throw new IOException(e.getName() + " is too large");
            return b;
        }
    }

    /** Sees the mod API and Java; the game only when the mod declares it. */
    static final class Loader extends ClassLoader {
        private final ModFile mod;
        private final ClassLoader game;

        Loader(ModFile mod, ClassLoader game) {
            super("mod:" + mod.id, ClassLoader.getPlatformClassLoader());
            this.mod = mod;
            this.game = game;
        }

        @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
            if (name.startsWith("com.sirdank.gethooked.api.")) return Class.forName(name, false, Loader.class.getClassLoader());
            byte[] b = mod.files.get(name.replace('.', '/') + ".class");
            if (b != null) return defineClass(name, b, 0, b.length);
            if (mod.declared.contains("game") && !name.startsWith("com.sirdank.gethooked.")) return Class.forName(name, false, game);
            throw new ClassNotFoundException(name + " (not part of mod " + mod.id + " or the mod API)");
        }

        @Override public java.io.InputStream getResourceAsStream(String name) {
            byte[] b = mod.files.get(name);
            return b == null ? null : new java.io.ByteArrayInputStream(b);
        }
    }
}
