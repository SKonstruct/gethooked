package knightbook;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeMap;

/** Names with a number each, kept in a file of one "number name" per line. */
final class Journal {
    private final Path file;
    final TreeMap<String, Integer> all = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private boolean changed;

    Journal(Path file) throws IOException {
        this.file = file;
        if (Files.exists(file)) for (String l : Files.readAllLines(file)) {
            String[] p = l.split(" ", 2);
            if (p.length == 2 && p[0].matches("\\d{1,9}")) all.put(p[1], Integer.parseInt(p[0]));
        }
    }

    void put(String name, int number) {
        Integer old = all.put(name, number);
        changed |= old == null || old != number;
    }

    void save() throws IOException {
        if (!changed) return;
        List<String> lines = all.entrySet().stream().map(e -> e.getValue() + " " + e.getKey()).toList();
        // never leaves half a journal behind
        Path half = file.resolveSibling(file.getFileName() + ".new");
        Files.write(half, lines);
        Files.move(half, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        changed = false;
    }
}
