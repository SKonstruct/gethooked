package com.sirdank.gethooked.api;

import java.util.function.Consumer;

/**
 * Everything a mod gets. All of it is local to this player's screen: there is deliberately nothing here that sends chat,
 * packets or input. Handlers run on the game's main thread and must be quick.
 *
 * <p>A mod can be started and stopped at any time while the game runs. What it registered here goes away by itself when it
 * stops. A method that needs a feature throws an {@link IllegalStateException} where this version of the game does not have
 * it: name the feature under {@code requires} in mod.json, or ask {@link #has} first. The feature is named with each method.
 *
 * <p>Methods are added to this interface, never changed or taken away. A mod that needs a newer one says so with
 * {@code "loader": "0.3.0"} in mod.json.
 */
public interface ModContext {

    /**
     * The player went somewhere.
     *
     * @param id the game's number for it
     * @param type the class name of the place's config, which updates keep
     * @param level whether it is one of the Clockworks' levels or lobbies
     */
    record Place(int id, String type, boolean level) {}

    /**
     * A chat line the game received, before the game shows it. {@code speaker} is empty for system lines; {@code key} is
     * what those are called in the game's text files, the same in every language. {@code whisper} is one to this player.
     */
    record ChatLine(String speaker, String text, String channel, String key, boolean whisper) {}

    /** A condition such as fire or shock on this player's knight, as the game's own party list shows it. */
    record Status(String name, float secondsLeft) {}

    /** Something registered. It ends with the mod, or earlier with {@link #cancel}. */
    interface Subscription { void cancel(); }

    /** Text on the screen, drawn by the game's own interface. */
    interface HudText extends Subscription { void set(String text); }

    /** What the player chose under the mod's {@code settings} in mod.json, and whatever else the mod wants to keep. Quick enough to ask in every frame. */
    interface Settings {
        /** What the player saved, else the default in mod.json, else empty. */
        String get(String key);
        /** What was saved, else {@code fallback}; mod.json is not asked. */
        String get(String key, String fallback);
        /** A "switch". */
        default boolean on(String key) { return Boolean.parseBoolean(get(key).strip()); }
        /** A "number"; the default counts where the player wrote something else. */
        int number(String key);
        /** Saves at once. Does not call {@link #onSettings}, which is only for the player's changes. */
        void set(String key, String value);
        /** Everything saved so far, by this mod or by the player. */
        java.util.Set<String> keys();
    }

    /** The mod's id from mod.json. */
    String id();

    /** Writes a line into the game's log, projectx.log. */
    void log(String line);

    /** False when this game build does not have what the feature needs; {@link #why} says what is missing. */
    boolean has(String feature);

    /** Why this feature is missing, or "ok". */
    String why(String feature);

    /** Feature {@code place}. A mod that starts in the middle of the game is told right away where the player is. */
    Subscription onPlace(Consumer<Place> handler);

    /**
     * The name the game shows for where the player is, in the player's language: an area and, mostly, a part of it. Empty
     * where it has none and for some time after {@link #onPlace}: ask again. Feature {@code place.title}.
     */
    String placeTitle();

    /**
     * What the game calls the level: LEVEL, SPECIAL and CORE have monsters; LOBBY, TERMINAL and SUBTOWN are safe. Empty in
     * a place that is no level and for some time after {@link #onPlace}: ask again. Feature {@code level.kind}.
     */
    String levelKind();

    /** The connection's delay in milliseconds, as the game measures it. -1 where it does not. Feature {@code ping}. */
    int ping();

    /** This player's crowns, or -1 before the first place. Feature {@code player}. */
    int crowns();

    /** What this player owns: name in the player's language, how many. Reads a few hundred items, so not in every frame. Feature {@code player}. */
    java.util.Map<String, Integer> items();

    /** The conditions on this player's knight now. Feature {@code status}. */
    java.util.List<Status> statuses();

    /** Every frame, with the seconds since the last one. Feature {@code tick}. */
    Subscription onTick(Consumer<Float> handler);

    /** GLFW key codes, once for each press. Read only: a mod cannot swallow or make key presses. Letters and digits are not told while the player writes. Feature {@code keys}. */
    Subscription onKey(Consumer<Integer> handler);

    /** Whether the player holds this key now, as a GLFW key code. False while they write. Feature {@code keys}. */
    boolean held(int key);

    /** Every line the game receives, before it shows. Feature {@code chat.receive}. */
    Subscription onChat(Consumer<ChatLine> handler);

    /** Lines the handler answers with true are not shown. Only system lines are asked about: what a person says always shows. Feature {@code chat.filter}. */
    Subscription hideChat(java.util.function.Predicate<ChatLine> handler);

    /**
     * {@code /name arguments} typed by the player. The line stays here; what the handler returns is shown only to the player.
     * Fails when the game or another mod has the name, or when it is the beginning of a name of the game.
     * {@code /mods} is gethooked's own. Feature {@code chat.command}.
     */
    Subscription command(String name, java.util.function.Function<String, String> handler);

    /** Shows a line in this player's chat window. Never sent. Feature {@code chat.command}. */
    void say(String text);

    /** A place in the row of short texts right of the knight's name, which all mods share. Nothing shows for an empty text. Feature {@code hud}. */
    HudText hudLine(String text);

    /**
     * A window of the mod's own with the game's look, in the middle of the screen; an empty title makes one without a
     * frame that lets clicks through between its buttons. Hidden at first. Places are in interface pixels from its top left.
     * Without a frame, a width and height of 0 make it as large as the screen. Feature {@code panel}.
     */
    Panel panel(String title, int width, int height);

    /** How far the player has dragged since the start, to the right and downwards; {@code done} when the button is let go. */
    interface Drag { void moved(int dx, int dy, boolean done); }

    /** A window of a mod. Parts are added one by one; {@link #clear} and add again to change it. */
    interface Panel extends Subscription {
        /** Taller than one line: the text is broken to fit the width. */
        void text(int x, int y, int width, int height, String text);
        void button(int x, int y, int width, int height, String text, Runnable click);
        /** A button that goes where the player drags it. */
        void handle(int x, int y, int width, int height, String text, Drag drag);
        /** One line the player can write in. {@code typed} gets the whole text after every change; {@link #clear} takes the keyboard from it. Feature {@code panel.field}. */
        void field(int x, int y, int width, int height, String text, Consumer<String> typed);
        /** Takes everything off the window. */
        void clear();
        void show(boolean on);
        /** While shown, the keyboard belongs to this window and the knight stands still, as when the player writes in the chat. */
        void keys(boolean on);
        boolean showing();
    }

    /** The game's emotes, each with all its names in the player's language, without the slash. Feature {@code emote}. */
    java.util.List<java.util.List<String>> emotes();

    /** Does the emote of that name, as if typed. Only while the player clicks a {@link Panel} button, and once per click. */
    void emote(String name);

    /** The game's own travel commands, such as haven or townsquare, each with all its names in the player's language. Feature {@code travel}. */
    java.util.List<java.util.List<String>> places();

    /** Travels as if typed, with the game's own rules and questions. Like {@link #emote}: once per click of the player. */
    void go(String name);

    /** Text at a place of its own, {@code x} and {@code y} in interface pixels from the top left. Feature {@code hud}. */
    HudText hudText(int x, int y, String text);

    /**
     * The game's own camera drag: hold Ctrl and Shift, drag with the left button to turn and tilt, use the wheel to zoom.
     * Tilt in degrees (90 looks straight down, the game itself stops at 11), distance in the game's units (2 to 50 there).
     * Only what this player sees changes. The drag works from the next place on when a mod starts in the middle of one.
     * Feature {@code camera}.
     */
    Subscription freeCamera(float lowestTilt, float highestTilt, float nearest, float farthest);

    /** The named patch from this mod's own mod.json. Mods start before the game's own set-up; what ran earlier (window, renderer, shared managers) is missed. */
    Subscription onPatch(String patch, PatchHandler handler);

    /**
     * Return null to let the game go on, or {@link Answer}: with "cancel" it answers for the method, with "result" (at
     * "exit", where {@code args} holds only what the method returns) it takes the place of the result. It must be of the
     * return type and not null. With "args" (at "enter") what the handler writes into {@code args} is what the method gets.
     */
    interface PatchHandler { Answer call(Object self, Object[] args) throws Throwable; }

    record Answer(Object value) {}

    /** What the game shows now, a level or a place, or null while it loads. An object of the game: for {@link #call}, never to keep. Needs {@code "uses": ["game"]}. Feature {@code scene}. */
    Object scene();

    /** This player's knight as the game draws it, a KnightSprite, or null where there is none. Like {@link #scene}. Feature {@code knight}. */
    Object knight();

    /** Whether {@code value} is of this type: a symbol for a class, or a class name of the game that updates keep, such as com.threerings.projectx.client.sprite.KnightSprite. False for null. */
    boolean is(String type, Object value);

    /**
     * Calls the method, makes the object or reads the field of the game that this mod's mod.json describes under
     * {@code symbols}, or that gethooked shares (see its docs). {@code self} is null for a constructor or something static. Needs {@code "uses": ["game"]}; the
     * connection, the chat and the player's input stay out of reach.
     */
    Object call(String symbol, Object self, Object... args) throws Throwable;

    Settings settings();

    /**
     * The player changed this mod's settings, in /mods or in the launcher: read them again. Without this a mod is stopped and
     * started anew, which is right for most; use it where that would lose something, such as a running clock.
     */
    Subscription onSettings(Runnable handler);

    /** A folder only for this mod's own files. */
    java.nio.file.Path folder();

    /** Whether the game's window has the player's attention. Feature {@code desktop}. */
    boolean focused();

    /** A notification of the computer, at most one every two seconds; the ones in between are dropped. Feature {@code desktop}. */
    void alert(String title, String text);
}
