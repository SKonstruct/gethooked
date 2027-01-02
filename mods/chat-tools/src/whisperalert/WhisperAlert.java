package whisperalert;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class WhisperAlert implements Mod {
    private static final String NOTICE = "com.threerings.projectx.social.data.Notification$";
    private static final Set<String> GUILD = Set.of("px_GUILD", "px_OFFICER");
    private static final float LOOK = 1;

    private ModContext game;
    private ModContext.Settings settings;
    /** The invitations and requests that are known already, null before the first look. */
    private Set<Object> known;
    private String own = "";
    private Pattern names;
    private float wait;
    private boolean broken;

    @Override public void start(ModContext game) {
        this.game = game;
        settings = game.settings();
        boolean text = settings.on("text");
        game.onChat(l -> {
            if (l.whisper() && settings.on("whispers")) alert("Whisper from " + l.speaker(), text ? l.text() : "Spiral Knights");
            else if (GUILD.contains(l.channel()) && settings.on("name") && !l.speaker().isEmpty() && !l.speaker().equals(own) && names != null && names.matcher(l.text()).find())
                alert(l.speaker() + " in guild chat", text ? l.text() : "Your name was mentioned");
        });
        if (game.has("tick") && game.has("scene")) game.onTick(dt -> {
            if (broken || (wait -= dt) > 0) return;
            wait = LOOK;
            try { look(); } catch (Throwable t) { broken = true; game.log("only whispers: " + t); }
        });
    }

    private void alert(String title, String text) { if (settings.on("always") || !game.focused()) game.alert(title, text); }

    private void look() throws Throwable {
        Object scene = game.scene(), player = scene == null ? null : game.call("ctx.player", game.call("scene.ctx", scene));
        if (player == null) return;
        String me = String.valueOf(game.call("player.knight", player));
        if (!me.equals(own)) { own = me; names = named(Stream.concat(Stream.of(me), Arrays.stream(settings.get("words").split(",")))); known = null; }
        Object notices = game.call("player.notices", player);
        if (notices == null) return;
        Set<Object> now = new HashSet<>();
        for (Object n : (Iterable<?>) notices) {
            Object key = game.call("notice.key", n);
            now.add(key);
            if (known == null || known.contains(key)) continue;
            if (game.is(NOTICE + "PartyInvite", n) && settings.on("invites")) {
                Object[] members = (Object[]) game.call("invite.members", n);
                int by = (int) game.call("invite.by", n);
                alert("Party invitation", by >= 0 && by < members.length ? members[by] + " invites you to a party" : "Spiral Knights");
            } else if (game.is(NOTICE + "TradeRequest", n) && settings.on("trades")) alert("Trade request", game.call("trade.name", n) + " wants to trade with you");
        }
        known = now;
    }

    /** Any of these as words of their own, whatever the case. */
    static Pattern named(Stream<String> all) {
        List<String> words = all.map(String::strip).filter(w -> !w.isEmpty() && !w.equals("null")).map(Pattern::quote).toList();
        return words.isEmpty() ? null : Pattern.compile("(?<![\\p{L}\\p{N}])(" + String.join("|", words) + ")(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
