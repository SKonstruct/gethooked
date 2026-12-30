package whisperalert;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

public final class WhisperAlert implements Mod {
    @Override public void start(ModContext game) {
        ModContext.Settings settings = game.settings();
        boolean text = settings.on("text"), always = settings.on("always");
        game.onChat(l -> {
            if (l.whisper() && (always || !game.focused())) game.alert("Whisper from " + l.speaker(), text ? l.text() : "Spiral Knights");
        });
    }
}
