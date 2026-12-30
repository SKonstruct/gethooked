package chatlog;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One file a day. Reading and writing happen on one thread of its own, so the game never waits for the disk. */
public final class ChatLog implements Mod {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Queue<String> answers = new ConcurrentLinkedQueue<>();
    private ExecutorService disk;

    @Override public void start(ModContext game) {
        Path folder = game.folder();
        ModContext.Settings settings = game.settings();
        boolean whispers = settings.on("whispers"), system = settings.on("system");
        int most = Math.clamp(settings.number("results"), 1, 50);
        disk = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "chat-log"); t.setDaemon(true); return t; });
        game.onChat(l -> {
            // "userChat" is a whisper in either direction
            if (l.speaker().isEmpty() ? !system : !whispers && l.channel().equals("userChat")) return;
            String line = LocalTime.now().format(TIME) + " [" + channel(l) + "] " + (l.speaker().isEmpty() ? "" : l.speaker() + ": ") + l.text().replaceAll("\\s+", " ") + "\n";
            Path file = folder.resolve(LocalDate.now() + ".txt");
            disk.execute(() -> {
                try { Files.writeString(file, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND); }
                catch (IOException e) { game.log("could not save: " + e); }
            });
        });
        game.onTick(dt -> { for (String a; (a = answers.poll()) != null; ) game.say(a); });
        game.command("find", args -> {
            if (args.isBlank()) return "Type /find and some words. The files are in " + folder;
            disk.execute(() -> answers.add(find(folder, List.of(args.toLowerCase(Locale.ROOT).split("\\s+")), most)));
            return null;
        });
    }

    @Override public void stop() { if (disk != null) disk.shutdown(); }

    private static String channel(ModContext.ChatLine l) {
        if (l.speaker().isEmpty()) return "game";
        return switch (l.channel()) {
            case "userChat" -> l.whisper() ? "whisper" : "whisper to";
            case "placeChat" -> "here";
            default -> l.channel().replaceFirst("^px_", "").toLowerCase(Locale.ROOT).replace('_', ' ');
        };
    }

    /** From the newest day back, until there are enough. */
    private static String find(Path folder, List<String> words, int most) {
        List<Path> days = new ArrayList<>();
        try (var all = Files.newDirectoryStream(folder, "????-??-??.txt")) { all.forEach(days::add); } catch (IOException e) { return "Could not read the chat log: " + e.getMessage(); }
        days.sort(Collections.reverseOrder());
        ArrayDeque<String> found = new ArrayDeque<>();
        for (Path day : days) {
            ArrayDeque<String> here = new ArrayDeque<>();
            try (var lines = Files.lines(day)) {
                lines.filter(l -> { String low = l.toLowerCase(Locale.ROOT); return words.stream().allMatch(low::contains); }).forEach(l -> {
                    here.add(day.getFileName().toString().substring(5, 10) + " " + l);
                    if (here.size() > most) here.removeFirst();
                });
            } catch (IOException | java.io.UncheckedIOException e) { continue; }
            while (!here.isEmpty() && found.size() < most) found.addFirst(here.removeLast());
            if (found.size() == most) break;
        }
        return found.isEmpty() ? "Nothing found." : String.join("\n", found);
    }
}
