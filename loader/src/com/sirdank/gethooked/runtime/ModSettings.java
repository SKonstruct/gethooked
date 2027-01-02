package com.sirdank.gethooked.runtime;

import com.sirdank.gethooked.api.ModContext;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** What one mod saved. Kept in memory, so a mod may ask in every frame; the launcher may write the file while the game runs. */
final class ModSettings implements ModContext.Settings {
    private final Path file;
    private final Map<String, String> defaults;
    private Properties saved = new Properties();
    private String seen = "";

    ModSettings(Path file, Map<String, String> defaults) {
        this.file = file;
        this.defaults = defaults;
        changedOutside();
    }

    private String stamp() {
        try { return Files.getLastModifiedTime(file) + " " + Files.size(file); } catch (IOException e) { return ""; }
    }

    /** Reads the file again if somebody else wrote it. True when that changed a value. */
    synchronized boolean changedOutside() {
        String now = stamp();
        if (now.equals(seen)) return false;
        Properties p = new Properties();
        if (!now.isEmpty()) try (var r = Files.newBufferedReader(file)) { p.load(r); } catch (IOException | IllegalArgumentException e) { GetHooked.log("settings " + file.getFileName() + ": " + e); return false; }
        seen = now;
        boolean other = !p.equals(saved);
        saved = p;
        return other;
    }

    @Override public synchronized String get(String key) { return saved.getProperty(key, defaults.getOrDefault(key, "")); }
    @Override public synchronized String get(String key, String fallback) { return saved.getProperty(key, fallback); }
    @Override public synchronized Set<String> keys() { return Set.copyOf(saved.stringPropertyNames()); }

    @Override public int number(String key) {
        for (String n : new String[]{get(key), defaults.getOrDefault(key, "0")}) try { return (int) Double.parseDouble(n.strip()); } catch (NumberFormatException e) { /* the default */ }
        return 0;
    }

    @Override public synchronized void set(String key, String value) { saved.setProperty(key, value); write(); }

    /** The settings of a part, by the names it knows them under. */
    ModContext.Settings under(String prefix) {
        return new ModContext.Settings() {
            @Override public String get(String key) { return ModSettings.this.get(prefix + key); }
            @Override public String get(String key, String fallback) { return ModSettings.this.get(prefix + key, fallback); }
            @Override public int number(String key) { return ModSettings.this.number(prefix + key); }
            @Override public void set(String key, String value) { ModSettings.this.set(prefix + key, value); }
            @Override public Set<String> keys() { return ModSettings.this.keys().stream().filter(k -> k.startsWith(prefix)).map(k -> k.substring(prefix.length())).collect(java.util.stream.Collectors.toUnmodifiableSet()); }
        };
    }

    /** Back to what mod.json says. */
    synchronized void reset(Set<String> keys) { keys.forEach(saved::remove); write(); }

    private void write() {
        try {
            Files.createDirectories(file.getParent());
            Path half = file.resolveSibling(file.getFileName() + ".new");
            try (var w = Files.newBufferedWriter(half)) { saved.store(w, null); }
            Files.move(half, file, StandardCopyOption.REPLACE_EXISTING);
            seen = stamp();
        } catch (IOException e) {
            GetHooked.log("settings " + file.getFileName() + ": " + e);
        }
    }
}
