package emotewheel;

import com.sirdank.gethooked.api.ModContext;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.zip.DeflaterOutputStream;
import org.tukaani.xz.XZInputStream;

/**
 * Plays clips on knights, on this screen only: the emotes in this mod, and the dances of the player's own EmoteWheel
 * Animations pack. The game asks for a clip by name and is given this mod's own. A packed dance is unpacked into the mod's
 * folder the first time it is needed.
 */
final class Clips {
    private static final String EMOTES = "mods/emotewheel/emotes/", DANCES = "mods/emotewheel/dance/", TUNE = DANCES + "music.ogg";
    private static final float STRAYED = 0.3f;

    /** A dance of the pack: what people call it, and its tune (null: the one tune that all others share). */
    private record Dance(String label, String tune) {}

    /** What one knight is doing: the clip that plays, the one that goes on after it, and where the knight stood. */
    private static final class Act {
        Object animation, sound;
        String next, tune;
        boolean own;
        float x, y;
    }

    private final ModContext game;
    private final Path folder;
    private final Map<Object, Act> acting = new HashMap<>();
    /** The game's name of a clip, and the unpacked file. The game may read from another thread. */
    private final Map<String, Path> unpacked = new ConcurrentHashMap<>();
    private Map<Pattern, String> lines;
    private Map<String, Dance> dances;
    private Object files;

    Clips(ModContext game) {
        this.game = game;
        folder = game.folder().resolve("clips");
        game.onPatch("said", (self, args) -> { said(self, (String) game.call("chat.text", args[0])); return null; });
        game.onPatch("stream", (self, args) -> {
            String clip = (String) args[0];
            InputStream own = clip != null && clip.startsWith(EMOTES) ? bundled(clip) : null;
            Path p = own != null || clip == null ? null : unpacked.get(clip);
            return own != null ? new ModContext.Answer(own) : p == null ? null : new ModContext.Answer(Files.newInputStream(p));
        });
        game.onPlace(p -> stop());
        game.onTick(dt -> {
            try { check(); } catch (Throwable t) { game.log("clips: " + t); stop(); }
        });
    }

    boolean ready() { return game.scene() != null; }

    private static InputStream bundled(String path) { return Clips.class.getResourceAsStream("/res/emotes/" + path.substring(EMOTES.length())); }

    /** Every knight stands again. */
    void stop() {
        for (Object knight : new ArrayList<>(acting.keySet())) try { stop(knight); } catch (Throwable t) { game.log("stop: " + t); }
        acting.clear();
    }

    private Object ctx() throws Throwable { return game.call("scene.ctx", game.scene()); }

    private File file(String path) throws Throwable {
        if (files == null) files = game.call("configs.files", game.call("ctx.configs", ctx()));
        return (File) game.call("files.file", files, path);
    }

    /** Whether there is such a clip; if there is, the game can load it from now on. */
    private boolean has(String path) throws Throwable {
        if (path.startsWith(EMOTES)) try (InputStream in = bundled(path)) { return in != null; }
        if (unpacked.containsKey(path) || file(path).isFile()) return true;
        Path packed = file(path + ".xz").toPath();
        if (!Files.isRegularFile(packed)) return false;
        Path ready = folder.resolve(path.substring("mods/emotewheel/".length()));
        FileTime of = Files.getLastModifiedTime(packed);
        if (!Files.isRegularFile(ready) || !Files.getLastModifiedTime(ready).equals(of)) {
            Files.createDirectories(ready.getParent());
            Path half = ready.resolveSibling(ready.getFileName() + ".new");
            // the pack stores the game's format with its own compression taken off: eight plain bytes, then a zlib stream
            try (InputStream in = new XZInputStream(Files.newInputStream(packed)); OutputStream out = Files.newOutputStream(half)) {
                out.write(in.readNBytes(8));
                try (OutputStream z = new DeflaterOutputStream(out)) { in.transferTo(z); }
            }
            Files.setLastModifiedTime(half, of);
            Files.move(half, ready, StandardCopyOption.REPLACE_EXISTING);
        }
        unpacked.put(path, ready);
        return true;
    }

    private List<String[]> table(String name) throws Throwable {
        Path p = file(DANCES + name).toPath();
        return !Files.isRegularFile(p) ? List.of() : Files.readAllLines(p).stream().filter(l -> !l.isBlank() && !l.startsWith("#")).map(l -> l.split("\t")).toList();
    }

    /** The dances of the pack from A to Z: its own name for each, and what to show. */
    Map<String, String> dances() {
        Map<String, String> out = new LinkedHashMap<>();
        if (dances == null && ready()) try {
            Map<String, String> labels = new HashMap<>();
            for (String[] l : table("names.txt")) if (l.length > 1) labels.put(l[0], l[1]);
            Map<String, Dance> all = new HashMap<>();
            for (String[] l : table("clips.txt")) all.put(l[0], new Dance(labels.getOrDefault(l[0], l[0]), l.length > 1 && l[1].equals("own") ? DANCES + "music/" + l[0] : null));
            dances = all;
        } catch (Throwable t) {
            game.log("dances: " + t);
            dances = Map.of();
        }
        if (dances != null) dances.entrySet().stream().sorted((a, b) -> a.getValue().label.compareToIgnoreCase(b.getValue().label)).forEach(e -> out.put(e.getKey(), e.getValue().label));
        return out;
    }

    /** The player's own knight dances until it walks off, does something else or picks another dance. */
    void dance(String name) {
        try {
            Object own = game.knight();
            if (own != null) play(own, DANCES + name, true, dances.get(name).tune);
        } catch (Throwable t) {
            game.log("dance " + name + ": " + t);
        }
    }

    /** The game words an emote as a chat line of the knight; its own text files say how, in the player's language. */
    private void said(Object knight, String text) throws Throwable {
        if (!ready() || text == null) return;
        if (lines == null) {
            lines = new HashMap<>();
            for (List<String> names : game.emotes())
                for (String name : names)
                    for (String key : new String[]{"m." + name + "_format", "m." + name + "_format_targeted"}) {
                        String words = (String) game.call("ctx.xlate", ctx(), "chat", key);
                        if (words != null && !words.equals(key)) lines.put(pattern(words), name);
                    }
        }
        for (Map.Entry<Pattern, String> l : lines.entrySet()) {
            if (!l.getKey().matcher(text).matches()) continue;
            String name = l.getValue();
            if (name.equals("dance")) play(knight, DANCES + "default_dance", true, null);
            else if (!play(knight, EMOTES + name, false, null)) stop(knight);
            return;
        }
    }

    /** A text of the game with places for names, as a pattern. */
    private static Pattern pattern(String words) {
        StringBuilder b = new StringBuilder();
        for (String part : words.replace("''", "'").split("\\{\\d[^}]*}", -1)) b.append(b.isEmpty() ? "" : ".+?").append(Pattern.quote(part));
        return Pattern.compile(b.toString(), Pattern.DOTALL);
    }

    /** {@code clip} and {@code tune} without their endings; some dances and tunes have a lead-in that plays once. */
    private boolean play(Object knight, String clip, boolean dance, String tune) throws Throwable {
        if (!has(clip + ".dat")) return false;
        stop(knight);
        Object actor = game.call("knight.actor", knight);
        if (actor == null) return false;
        Act act = new Act();
        Object at = game.call("actor.at", actor);
        act.x = (float) game.call("vector.x", at);
        act.y = (float) game.call("vector.y", at);
        // one tune at a time: only this player's own knight makes a sound
        act.own = dance && knight == game.knight();
        act.tune = tune == null ? TUNE : tune + ".ogg";
        act.next = dance ? clip + ".dat" : null;
        boolean intro = dance && has(clip + "_intro.dat");
        if (!move(knight, act, intro ? clip + "_intro.dat" : clip + ".dat")) return false;
        acting.put(knight, act);
        if (intro && tune != null) sound(act, tune + "_intro.ogg", false);
        if (act.sound == null) sound(act, act.tune, true);
        return true;
    }

    private boolean move(Object knight, Act act, String clip) throws Throwable {
        Object model = game.call("knight.model", knight);
        act.animation = model == null ? null : game.call("model.animation", model, game.call("reference.new", null, clip));
        if (act.animation == null) return false;
        game.call("animation.start", act.animation);
        return true;
    }

    private void sound(Act act, String path, boolean again) throws Throwable {
        if (!act.own || !file(path).isFile()) return;
        if (act.sound != null) game.call("sound.stop", act.sound);
        act.sound = game.call("sounds.get", game.call("gui.sounds", game.call("ctx.root", ctx())), path);
        if (act.sound != null) game.call("sound.play", act.sound, null, again);
    }

    private void check() throws Throwable {
        for (Map.Entry<Object, Act> e : List.copyOf(acting.entrySet())) {
            Object knight = e.getKey(), actor = game.call("knight.actor", knight), at = actor == null ? null : game.call("actor.at", actor);
            Act act = e.getValue();
            if (at == null || Math.hypot((float) game.call("vector.x", at) - act.x, (float) game.call("vector.y", at) - act.y) > STRAYED) stop(knight);
            else if (!(boolean) game.call("animation.playing", act.animation)) {
                if (act.next == null || !move(knight, act, act.next)) { stop(knight); continue; }
                if (act.sound != null && !(boolean) game.call("sound.playing", act.sound)) sound(act, act.tune, true);
            }
        }
    }

    private void stop(Object knight) throws Throwable {
        Act act = acting.remove(knight);
        if (act == null) return;
        game.call("animation.stop", act.animation);
        if (act.sound != null) game.call("sound.stop", act.sound);
    }
}
