package com.sirdank.gethooked.runtime;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** {@code /mods}: every mod in one window, with its switch and its settings, and the graphics. What the player changes counts at once. */
final class Switchboard {
    static final String COMMAND = "mods";
    private static final int WIDTH = 640, TAB = 22, PAD = 12, LINE = 34, ROWS = 11, TALL = 60, FEW = 5, HEAD = 80, BOX = ROWS * LINE + 2 * PAD, BOTTOM = TAB + BOX + 8;
    private static final int IN = WIDTH - 2 * PAD, CONTROL = 370;
    /** Styles of the game's own windows. */
    private static final String FIELD = "Window/Sub Window", NAME = "Default/ListEntry", SOFT = "Default/Component", HEADING = "Status/Status Header", TAB_STYLE = "Default/Tabs/Up/Tab",
        DARK = "Default/Button (Blue)/Button, Blue", CHECK = "Default/CheckBox";
    /** A text counts when the player has stopped typing for this long. */
    private static final float PAUSE = 0.8f;

    private final GetHooked loader;
    private final GameUi.Panel panel = new GameUi.Panel("Mods", WIDTH, BOTTOM + 28);
    private final Map<String, String> typed = new LinkedHashMap<>();
    private ModFile open;
    private float wait;
    private int page;

    Switchboard(GetHooked loader) { this.loader = loader; }

    GameUi.Panel panel() { return panel; }

    void toggle() {
        if (panel.on) { keep(); panel.on = false; return; }
        list(0);
        panel.on = true;
    }

    void tick(float dt) {
        if (!typed.isEmpty() && ((wait -= dt) <= 0 || !panel.on)) keep();
    }

    /** Inside the dark field. */
    private void text(int x, int y, int w, int h, String text, String style) { panel.add(PAD + x, TAB + PAD + y, w, h, text, null, null, null, style); }

    private void button(int x, int y, int w, String text, Runnable click) { panel.add(PAD + x, TAB + PAD + y, w, 26, text, click, null, null, DARK); }

    private void step(int x, int y, String text, Runnable click) { panel.add(PAD + x, TAB + PAD + y, 36, 26, text, click, null, null, null); }

    private void check(int x, int y, boolean on, Runnable click) { panel.add(PAD + x, TAB + PAD + y, 20, 20, "", click, null, null, on ? CHECK + ":Selected" : CHECK); }

    /** Below the dark field. */
    private void foot(int x, int w, String text, Runnable click) { panel.add(x, BOTTOM, w, 28, text, click, null, null, null); }

    private void clear(boolean graphics) {
        panel.clear();
        panel.add(0, TAB, WIDTH, BOX, "", null, null, null, FIELD);
        tab(0, "Mods", !graphics, () -> list(page));
        tab(110, "Graphics", graphics, this::graphics);
    }

    private void tab(int x, String name, boolean here, Runnable click) { panel.add(x, 0, 110, TAB, name, click, null, null, here ? TAB_STYLE + ":Selected" : TAB_STYLE); }

    private void list(int to) {
        keep();
        open = null;
        List<ModFile> mods = loader.files();
        Map<String, String> refused = loader.refusedMods();
        List<String> broken = refused.keySet().stream().filter(k -> !loader.isPart(k) && mods.stream().noneMatch(m -> m.id.equals(k))).toList();
        int all = mods.size() + broken.size(), pages = Math.max(1, (all + ROWS - 1) / ROWS);
        page = Math.floorMod(to, pages);
        clear(false);
        if (all == 0) text(0, 0, IN, 40, "No mods here. Switch some on in the launcher and start the game again.", SOFT);
        for (int i = page * ROWS, y = 0; i < Math.min(all, (page + 1) * ROWS); i++, y += LINE) {
            if (i >= mods.size()) { String k = broken.get(i - mods.size()); text(28, y + 4, IN - 28, 20, k + ": " + refused.get(k), SOFT); continue; }
            ModFile m = mods.get(i);
            boolean on = loader.enabled(m.id);
            String why = on ? null : refused.get(m.id);
            check(0, y + 4, on, () -> { loader.byPlayer(m.id, !on); list(page); });
            text(28, y + 4, why == null ? IN - 140 : IN - 28, 20, m.name + (why == null ? "" : ": " + why), why == null ? NAME : SOFT);
            if (why == null) button(IN - 100, y, 100, m.settings.isEmpty() ? "About" : "Settings", () -> about(m, 0));
        }
        panel.add(0, BOTTOM + 4, 430, 20, "Changes count at once. Mods not listed here are in the launcher.", null, null, null, SOFT);
        if (pages > 1) {
            foot(WIDTH - 150, 36, "<", () -> list(page - 1));
            panel.add(WIDTH - 114, BOTTOM + 4, 78, 20, page + 1 + " / " + pages, null, null, null, "Default/StatusLabel");
            foot(WIDTH - 36, 36, ">", () -> list(page + 1));
        }
    }

    private void graphics() {
        keep();
        open = null;
        Map<String, String> now = Graphics.values();
        clear(true);
        if (now.isEmpty()) { text(0, 0, IN, 40, Graphics.why(), SOFT); return; }
        percent(now, 0, "Render scale", "Lower values trade sharpness for speed.", "scale", 10, 50, 200);
        percent(now, 1, "Sharpening", "Crisper edges after scaling.", "sharpen", 5, 0, 100);
        flip(now, 2, "Sharp HUD", "Draw the interface at full resolution.", "hudsplit");
        flip(now, 3, "Shader effects", "Corner shadows, bloom and richer colours.", "fx");
        String quality = now.getOrDefault("fx.quality", "");
        int y = row(4, "Shader quality", "Higher levels need a faster graphics card.");
        if (!quality.isEmpty()) button(CONTROL, y, 110, Character.toUpperCase(quality.charAt(0)) + quality.substring(1),
                () -> change("fx.quality", Graphics.QUALITIES.get((Graphics.QUALITIES.indexOf(quality) + 1) % Graphics.QUALITIES.size())));
        flip(now, 5, "FPS counter", "", "counter");
    }

    private int row(int row, String name, String hint) {
        int y = row * TALL;
        label(0, y, name, hint);
        return y;
    }

    private void label(int x, int y, String name, String hint) {
        text(x, y + 3, CONTROL - 10 - x, 20, name, NAME);
        if (!hint.isEmpty()) text(x + 5, y + 23, CONTROL - 15 - x, 32, hint, SOFT);
    }

    private void flip(Map<String, String> now, int row, String name, String hint, String key) {
        boolean on = Boolean.parseBoolean(now.get(key));
        check(CONTROL, row(row, name, hint) + 3, on, () -> change(key, String.valueOf(!on)));
    }

    private void percent(Map<String, String> now, int row, String name, String hint, String key, int step, int min, int max) {
        int y = row(row, name, hint), at = Graphics.percent(now, key);
        step(CONTROL, y, "-", () -> change(key, String.valueOf(Graphics.step(at, step, min, max, false) / 100f)));
        text(CONTROL + 36, y + 3, 78, 20, at + "%", "Default/StatusLabel");
        step(CONTROL + 114, y, "+", () -> change(key, String.valueOf(Graphics.step(at, step, min, max, true) / 100f)));
    }

    private void change(String name, String value) { Graphics.set(name, value); graphics(); }

    private void about(ModFile m, int from) {
        keep();
        open = m;
        ModSettings s = loader.settings(m.id);
        clear(false);
        text(5, 0, IN - 5, 20, m.name + " " + m.version + (m.author.isEmpty() ? "" : ", by " + m.author), HEADING);
        text(5, 22, IN - 5, 52, m.description, SOFT);
        int y = HEAD;
        // the settings of a part that is off are not in the way
        List<ModFile.Setting> shown = m.settings.stream().filter(f -> m.parts.stream().allMatch(p -> !f.key().startsWith(p.key + ".") || s.on(p.key))).toList();
        if (from >= shown.size() && from > 0) { about(m, 0); return; }
        for (ModFile.Setting f : shown.subList(from, Math.min(shown.size(), from + FEW))) {
            String why = loader.refusedMods().get(m.id + "." + f.key());
            label(m.parts.isEmpty() || m.parts.stream().anyMatch(p -> p.key.equals(f.key())) ? 0 : 15, y, f.name(), why == null ? f.hint() : "Does not run: " + why);
            control(m, f, s.get(f.key()), from, y);
            y += TALL;
        }
        foot(0, 100, "Back", () -> list(page));
        if (shown.size() > FEW) foot(110, 100, "More", () -> about(m, from + FEW < shown.size() ? from + FEW : 0));
        if (!m.settings.isEmpty()) foot(WIDTH - 100, 100, "Defaults", () -> { typed.clear(); s.reset(m.settings.stream().map(ModFile.Setting::key).collect(Collectors.toSet())); loader.changed(m.id); about(m, from); });
    }

    private void control(ModFile m, ModFile.Setting f, String value, int from, int y) {
        int x = CONTROL, w = IN - x;
        Consumer<String> now = v -> { typed.remove(f.key()); loader.settings(m.id).set(f.key(), v); loader.changed(m.id); about(m, from); };
        switch (f.type()) {
            case "switch" -> { boolean on = Boolean.parseBoolean(value.strip()); check(x, y + 3, on, () -> now.accept(String.valueOf(!on))); }
            case "choice" -> button(x, y, w, value, () -> now.accept(f.options().get((f.options().indexOf(value) + 1) % f.options().size())));
            case "number" -> {
                int n = f.inside(loader.settings(m.id).number(f.key())), range = f.max() - f.min(), step = range > 40 && range <= 1000 ? 5 : 1;
                step(x, y, "-", () -> now.accept(String.valueOf(f.inside(n - step))));
                field(f, x + 42, y, 90, String.valueOf(n));
                step(x + 138, y, "+", () -> now.accept(String.valueOf(f.inside(n + step))));
            }
            default -> field(f, x, y, w, value);
        }
    }

    private void field(ModFile.Setting f, int x, int y, int w, String value) {
        if (!loader.has("panel.field")) { text(x, y + 3, w, 20, value, NAME); return; }
        panel.add(PAD + x, TAB + PAD + y, w, 28, value, null, null, t -> { typed.put(f.key(), t); wait = PAUSE; });
    }

    /** Saves what the player typed. The window stays as it is, so that the text field keeps the keyboard. */
    private void keep() {
        if (typed.isEmpty() || open == null) return;
        ModFile m = open;
        ModSettings s = loader.settings(m.id);
        boolean other = false;
        for (ModFile.Setting f : m.settings) {
            String t = typed.remove(f.key());
            if (t == null) continue;
            if (f.type().equals("number")) try { t = String.valueOf(f.inside(Integer.parseInt(t.strip()))); } catch (NumberFormatException e) { continue; }
            if (t.equals(s.get(f.key()))) continue;
            s.set(f.key(), t);
            other = true;
        }
        typed.clear();
        if (other) loader.changed(m.id);
    }
}
