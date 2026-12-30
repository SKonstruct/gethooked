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
    private static final int WIDTH = 640, LINE = 32, ROWS = 11, TALL = 62, FEW = 5, HEAD = 84, BOTTOM = ROWS * LINE + 52;
    /** A text counts when the player has stopped typing for this long. */
    private static final float PAUSE = 0.8f;

    private final GetHooked loader;
    private final GameUi.Panel panel = new GameUi.Panel("Mods", WIDTH, BOTTOM + 32);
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

    private void text(int x, int y, int w, int h, String text) { panel.add(x, y, w, h, text, null, null, null); }

    private void button(int x, int y, int w, String text, Runnable click) { panel.add(x, y, w, 28, text, click, null, null); }

    private void list(int to) {
        open = null;
        List<ModFile> mods = loader.files();
        Map<String, String> refused = loader.refusedMods();
        List<String> broken = refused.keySet().stream().filter(k -> mods.stream().noneMatch(m -> m.id.equals(k))).toList();
        int all = mods.size() + broken.size(), pages = Math.max(1, (all + ROWS - 1) / ROWS);
        page = Math.floorMod(to, pages);
        panel.clear();
        if (all == 0) text(0, 0, WIDTH, 40, "No mods here. Switch some on in the launcher and start the game again.");
        for (int i = page * ROWS, y = 0; i < Math.min(all, (page + 1) * ROWS); i++, y += LINE) {
            if (i >= mods.size()) { String k = broken.get(i - mods.size()); text(80, y + 5, WIDTH - 80, 20, k + ": " + refused.get(k)); continue; }
            ModFile m = mods.get(i);
            boolean on = loader.enabled(m.id);
            String why = on ? null : refused.get(m.id);
            button(0, y, 70, on ? "On" : "Off", () -> { loader.byPlayer(m.id, !on); list(page); });
            text(80, y + 5, why == null ? WIDTH - 190 : WIDTH - 80, 20, m.name + (why == null ? "" : ": " + why));
            if (why == null) button(WIDTH - 100, y, 100, m.settings.isEmpty() ? "About" : "Settings", () -> about(m, 0));
        }
        text(0, ROWS * LINE + 10, WIDTH, 36, "Everything here counts at once. Mods that are not listed are in the launcher.");
        if (pages > 1) button(0, BOTTOM, 150, "Page " + (page + 1) + " of " + pages, () -> list(page + 1));
        button(WIDTH - 210, BOTTOM, 100, "Graphics", this::graphics);
        button(WIDTH - 100, BOTTOM, 100, "Done", this::toggle);
    }

    private void graphics() {
        Map<String, String> now = Graphics.values();
        panel.clear();
        text(0, 0, WIDTH, 20, "Graphics");
        if (now.isEmpty()) text(0, 24, WIDTH, 40, Graphics.why());
        else {
            percent(now, 0, "Render scale", "Lower values trade sharpness for speed.", "scale", 10, 50, 200);
            percent(now, 1, "Sharpening", "Crisper edges after scaling.", "sharpen", 5, 0, 100);
            flip(now, 2, "Sharp HUD", "Draw the interface at full resolution.", "hudsplit");
            flip(now, 3, "Shader effects", "Corner shadows, bloom and richer colours.", "fx");
            String quality = now.getOrDefault("fx.quality", "");
            int y = row(4, "Shader quality", "Higher levels need a faster graphics card.");
            if (!quality.isEmpty()) button(350, y, 100, Character.toUpperCase(quality.charAt(0)) + quality.substring(1),
                    () -> change("fx.quality", Graphics.QUALITIES.get((Graphics.QUALITIES.indexOf(quality) + 1) % Graphics.QUALITIES.size())));
            flip(now, 5, "FPS counter", "", "counter");
        }
        button(0, BOTTOM, 100, "Back", () -> list(page));
        button(WIDTH - 100, BOTTOM, 100, "Done", this::toggle);
    }

    private int row(int row, String name, String hint) {
        int y = 32 + row * 58;
        text(0, y + 4, 330, 20, name);
        if (!hint.isEmpty()) text(0, y + 24, 330, 34, hint);
        return y;
    }

    private void flip(Map<String, String> now, int row, String name, String hint, String key) {
        boolean on = Boolean.parseBoolean(now.get(key));
        button(350, row(row, name, hint), 100, on ? "On" : "Off", () -> change(key, String.valueOf(!on)));
    }

    private void percent(Map<String, String> now, int row, String name, String hint, String key, int step, int min, int max) {
        int y = row(row, name, hint), at = Graphics.percent(now, key);
        button(350, y, 40, "-", () -> change(key, String.valueOf(Graphics.step(at, step, min, max, false) / 100f)));
        text(405, y + 4, 80, 20, at + "%");
        button(490, y, 40, "+", () -> change(key, String.valueOf(Graphics.step(at, step, min, max, true) / 100f)));
    }

    private void change(String name, String value) { Graphics.set(name, value); graphics(); }

    private void about(ModFile m, int from) {
        keep();
        open = m;
        ModSettings s = loader.settings(m.id);
        panel.clear();
        text(0, 0, WIDTH, 20, m.name + " " + m.version + (m.author.isEmpty() ? "" : ", by " + m.author));
        text(0, 24, WIDTH, 56, m.description);
        int y = HEAD;
        for (ModFile.Setting f : m.settings.subList(from, Math.min(m.settings.size(), from + FEW))) {
            text(0, y + 4, 330, 20, f.name());
            text(0, y + 24, 330, 36, f.hint());
            control(m, f, s.get(f.key()), from, y);
            y += TALL;
        }
        button(0, BOTTOM, 100, "Back", () -> { keep(); list(page); });
        if (m.settings.size() > FEW) button(110, BOTTOM, 100, "More", () -> about(m, from + FEW < m.settings.size() ? from + FEW : 0));
        if (!m.settings.isEmpty()) button(WIDTH - 210, BOTTOM, 100, "Defaults", () -> { typed.clear(); s.reset(m.settings.stream().map(ModFile.Setting::key).collect(Collectors.toSet())); loader.changed(m.id); about(m, from); });
        button(WIDTH - 100, BOTTOM, 100, "Done", this::toggle);
    }

    private void control(ModFile m, ModFile.Setting f, String value, int from, int y) {
        int x = 350, w = WIDTH - x;
        Consumer<String> now = v -> { typed.remove(f.key()); loader.settings(m.id).set(f.key(), v); loader.changed(m.id); about(m, from); };
        switch (f.type()) {
            case "switch" -> { boolean on = Boolean.parseBoolean(value.strip()); button(x, y, 100, on ? "On" : "Off", () -> now.accept(String.valueOf(!on))); }
            case "choice" -> button(x, y, w, value, () -> now.accept(f.options().get((f.options().indexOf(value) + 1) % f.options().size())));
            case "number" -> {
                int n = f.inside(loader.settings(m.id).number(f.key())), range = f.max() - f.min(), step = range > 40 && range <= 1000 ? 5 : 1;
                button(x, y, 40, "-", () -> now.accept(String.valueOf(f.inside(n - step))));
                field(f, x + 50, y, 90, String.valueOf(n));
                button(x + 150, y, 40, "+", () -> now.accept(String.valueOf(f.inside(n + step))));
            }
            default -> field(f, x, y, w, value);
        }
    }

    private void field(ModFile.Setting f, int x, int y, int w, String value) {
        if (!loader.has("panel.field")) { text(x, y + 4, w, 20, value); return; }
        panel.add(x, y, w, 28, value, null, null, t -> { typed.put(f.key(), t); wait = PAUSE; });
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
