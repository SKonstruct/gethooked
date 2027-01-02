package session;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** What each knight earned and spent on each day, in a file that a spreadsheet can open. It never leaves the computer. */
final class CrownHistory {
    private static final String HEAD = "day,knight,earned,spent,crowns";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

    record Day(long earned, long spent, int crowns) {
        long gain() { return earned - spent; }
    }

    private final Map<String, TreeMap<LocalDate, Day>> all = new TreeMap<>();
    private final Path file;
    private boolean changed;

    CrownHistory(Path file) throws IOException {
        this.file = file;
        if (!Files.exists(file)) return;
        for (String line : Files.readAllLines(file)) {
            String[] p = line.split(",");
            if (p.length != 5 || line.equals(HEAD)) continue;
            try { of(p[1]).put(LocalDate.parse(p[0]), new Day(Long.parseLong(p[2]), Long.parseLong(p[3]), Integer.parseInt(p[4]))); }
            catch (RuntimeException e) { /* a line someone wrote by hand */ }
        }
    }

    private TreeMap<LocalDate, Day> of(String knight) { return all.computeIfAbsent(knight, k -> new TreeMap<>()); }

    void saw(String knight, int crowns, LocalDate today) {
        TreeMap<LocalDate, Day> days = of(knight);
        int before = days.isEmpty() ? crowns : days.lastEntry().getValue().crowns, more = crowns - before;
        if (more == 0 && !days.isEmpty()) return;
        // a clock that was set back must not put the new balance before the last one
        LocalDate day = days.isEmpty() || today.isAfter(days.lastKey()) ? today : days.lastKey();
        Day d = days.getOrDefault(day, new Day(0, 0, crowns));
        days.put(day, new Day(d.earned + Math.max(0, more), d.spent + Math.max(0, -more), crowns));
        changed = true;
    }

    String text(String knight, int count, LocalDate today) {
        TreeMap<LocalDate, Day> days = all.get(knight);
        if (days == null || days.isEmpty()) return "No crowns seen yet.";
        LocalDate from = today.minusDays(count - 1);
        Map<LocalDate, Day> shown = days.tailMap(from, true).descendingMap();
        StringBuilder s = new StringBuilder(String.format("%s has %,d crowns", knight, days.lastEntry().getValue().crowns));
        long sum = 0;
        for (var e : shown.entrySet()) {
            Day d = e.getValue();
            sum += d.gain();
            s.append('\n').append(e.getKey().equals(today) ? "Today" : DAY.format(e.getKey())).append(": ").append(signed(d.gain()));
            if (d.earned > 0 && d.spent > 0) s.append(String.format(" (earned %,d, spent %,d)", d.earned, d.spent));
        }
        // days before the first one are not days without crowns
        long past = Math.min(count, today.toEpochDay() - days.firstKey().toEpochDay() + 1);
        if (past > 1) s.append("\nIn ").append(past).append(" days: ").append(signed(sum)).append(", ").append(signed(Math.round((double) sum / past))).append(" a day");
        return s.toString();
    }

    private static String signed(long n) { return (n < 0 ? "" : "+") + String.format("%,d", n); }

    void store() throws IOException {
        if (!changed) return;
        List<String> lines = new ArrayList<>(List.of(HEAD));
        all.forEach((knight, days) -> days.forEach((day, d) -> lines.add(day + "," + knight + "," + d.earned + "," + d.spent + "," + d.crowns)));
        Path next = file.resolveSibling(file.getFileName() + ".new");
        Files.write(next, lines);
        Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
        changed = false;
    }
}
