package com.sirdank.gethooked.api;

/** A mod's entry class. Needs a public constructor without arguments. Called on the game's main thread. */
public interface Mod {
    void start(ModContext game) throws Exception;

    /** Everything registered through the context is already gone; only clean up what the mod made itself. */
    default void stop() throws Exception {}
}
