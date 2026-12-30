package lootfilter;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class LootFilter implements Mod {
    /** What the game calls its loot line in every language. */
    private static final String LOOT = "m.item_awarded";

    private boolean inLevel;

    @Override public void start(ModContext game) {
        List<String> hide = words(game.settings().get("hide")), keep = words(game.settings().get("keep"));
        game.onPlace(p -> inLevel = p.level());
        game.hideChat(l -> {
            // outside of levels the same line tells what a trade, a box or a mission gave
            if (!inLevel || !l.key().equals(LOOT)) return false;
            String text = l.text().toLowerCase(Locale.ROOT);
            return (hide.isEmpty() || hide.stream().anyMatch(text::contains)) && keep.stream().noneMatch(text::contains);
        });
    }

    private static List<String> words(String list) {
        return Arrays.stream(list.toLowerCase(Locale.ROOT).split(",")).map(String::strip).filter(w -> !w.isEmpty()).toList();
    }
}
