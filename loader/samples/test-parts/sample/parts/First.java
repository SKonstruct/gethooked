package sample.parts;

import com.sirdank.gethooked.api.*;

public final class First implements Mod {
    @Override public void start(ModContext game) throws Exception {
        java.nio.file.Path count = game.folder().resolve("starts.txt");
        int n = java.nio.file.Files.exists(count) ? Integer.parseInt(java.nio.file.Files.readString(count)) + 1 : 1;
        java.nio.file.Files.writeString(count, String.valueOf(n));
        String word = game.settings().get("word"), file = java.nio.file.Files.exists(game.folder().resolve("kept.txt")) ? "kept" : "empty";
        game.settings().set("own", "mine");
        game.command("partone", a -> game.id() + " " + word + " " + file + " " + n + " " + new java.util.TreeSet<>(game.settings().keys()));
    }
}
