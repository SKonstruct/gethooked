package com.sirdank.gethooked.runtime;

import com.sirdank.gethooked.resolve.Symbols;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * {@code java -jar gethooked.jar check [--game <folder>] <mod.zip>...}: what gethooked would say about these mods on the
 * installed game. Reads the files only: neither the game nor a mod is started.
 */
public final class Check {
    private static final String USAGE = """
        java -jar gethooked.jar check [--game <folder>] <mod.zip>...
          Says whether these mods would start, and what each of their symbols is in this game.
          <folder> is where Spiral Knights is installed. Without it only the mod files are checked.
        java -jar gethooked.jar version""";

    private Check() {}

    public static void main(String[] args) throws IOException {
        if (args.length == 1 && args[0].equals("version")) { System.out.println(GetHooked.version()); return; }
        Path game = null;
        List<Path> mods = new ArrayList<>();
        boolean good = args.length > 1 && args[0].equals("check");
        for (int i = 1; good && i < args.length; i++) if (args[i].equals("--game")) { if (++i < args.length) game = Path.of(args[i]); else good = false; } else mods.add(Path.of(args[i]));
        if (!good) { System.err.println(USAGE); System.exit(2); }
        System.exit(run(game, mods) ? 0 : 1);
    }

    private static boolean run(Path game, List<Path> mods) throws IOException {
        List<Path> jars = List.of();
        if (game != null) {
            Path code = Files.isDirectory(game.resolve("code")) ? game.resolve("code") : game;
            jars = Stream.of("config.jar", "projectx-config.jar", "projectx-pcode.jar").map(code::resolve).filter(Files::isRegularFile).toList();
            if (!Files.isRegularFile(code.resolve("projectx-pcode.jar"))) { System.err.println("no game in " + game + ": code/projectx-pcode.jar is missing"); return false; }
        }
        boolean all = true;
        // one by one, so that no mod is refused because of another
        for (Path zip : mods) {
            if (!Files.isRegularFile(zip)) { System.out.println("REFUSED  " + zip + ": no such file"); all = false; continue; }
            Path dir = Files.createTempDirectory("gethooked-check");
            try {
                Files.copy(zip, dir.resolve("mod.zip"));
                all &= one(zip, dir, jars, game != null);
            } finally {
                try (var left = Files.walk(dir)) { for (Path p : left.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p); }
            }
        }
        return all;
    }

    private static boolean one(Path zip, Path dir, List<Path> jars, boolean game) {
        String name = zip.getFileName().toString();
        try {
            ModFile f = ModFile.read(dir.resolve("mod.zip"));
            if (f == null) { System.out.println("REFUSED  " + name + ": no mod.json with \"type\": \"code\""); return false; }
            if (!game) { System.out.println("OK       " + f.id + " " + f.version + ": the file is fine; add --game <folder> to try it on your game"); return true; }
            GetHooked l = GetHooked.boot(jars, dir);
            List<String> why = new ArrayList<>();
            for (ModFile p : f.units()) l.problems(p).forEach(w -> why.add(p == f ? w : p.name + ": " + w));
            System.out.println((why.isEmpty() ? "OK       " : "REFUSED  ") + f.id + " " + f.version + (f.uses.isEmpty() ? "" : ", uses " + String.join(", ", f.uses)));
            why.forEach(w -> System.out.println("         " + w));
            for (ModFile u : f.units()) {
                if (u != f) System.out.println(" " + u.name);
                for (String s : u.symbols.keySet()) try { System.out.println("  @" + s + " = " + l.symbols().get(u.id + ":" + s)); } catch (Symbols.Unresolved e) { System.out.println("  @" + s + " not found: " + e.getMessage()); }
                for (Map.Entry<String, String> p : l.patcher().state().entrySet()) if (p.getKey().startsWith(u.id + ":")) System.out.println("  patch " + p.getKey().substring(u.id.length() + 1) + ": " + p.getValue());
            }
            return why.isEmpty();
        } catch (IOException | RuntimeException e) {
            System.out.println("REFUSED  " + name + ": " + e.getMessage());
            return false;
        }
    }
}
