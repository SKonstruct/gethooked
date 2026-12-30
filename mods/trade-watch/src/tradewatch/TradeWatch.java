package tradewatch;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class TradeWatch implements Mod {
    private static final int KEPT = 100, SHOWN = 10;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final List<String> wanted = new ArrayList<>(), found = new ArrayList<>();
    private int unread;

    @Override public void start(ModContext game) {
        ModContext.Settings settings = game.settings();
        read(settings);
        // what was found stays
        game.onSettings(() -> read(settings));
        ModContext.HudText text = game.hudLine("");
        game.onChat(l -> {
            if (l.speaker().isEmpty() || !settings.on("own") && !l.channel().equals("px_ZONE_TRADE")) return;
            String line = l.text().toLowerCase(Locale.ROOT);
            if (wanted.stream().noneMatch(w -> List.of(w.toLowerCase(Locale.ROOT).split("\\s+")).stream().allMatch(line::contains))) return;
            String said = l.speaker() + ": " + l.text();
            // the same offer again only moves to the end
            if (!found.removeIf(f -> f.substring(6).equals(said))) unread++;
            found.add(LocalTime.now().format(TIME) + " " + said);
            if (found.size() > KEPT) found.removeFirst();
            if (unread > 0) text.set("Trades: " + unread + " new");
        });
        game.command("trades", args -> {
            String[] a = args.split("\\s+", 2);
            String item = a.length > 1 ? a[1].replace(",", " ").strip() : "";
            if (a[0].equalsIgnoreCase("add") && !item.isEmpty()) {
                if (wanted.stream().noneMatch(item::equalsIgnoreCase)) wanted.add(item);
            } else if (a[0].equalsIgnoreCase("remove") && !item.isEmpty()) {
                if (!wanted.removeIf(item::equalsIgnoreCase)) return "\"" + item + "\" is not on the list. " + list();
            } else if (!args.isEmpty()) {
                return "Type /trades, /trades add <item> or /trades remove <item>.";
            } else {
                unread = 0;
                text.set("");
                return found.isEmpty() ? "No trades yet. " + list() : String.join("\n", found.subList(Math.max(0, found.size() - SHOWN), found.size()));
            }
            settings.set("words", String.join(", ", wanted));
            return list();
        });
    }

    private void read(ModContext.Settings settings) {
        wanted.clear();
        for (String w : settings.get("words").split(",")) if (!w.isBlank()) wanted.add(w.strip());
    }

    private String list() { return wanted.isEmpty() ? "The list is empty: /trades add <item>." : "Looking for: " + String.join(", ", wanted) + "."; }
}
