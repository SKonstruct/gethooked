# gethooked

Runs code mods for Spiral Knights that keep working when the game updates.

A mod talks to a small API and never names a class of the game. gethooked finds what it needs in the installed game by
what it is (kept names, strings, types, who calls whom), not by its obfuscated name. What it cannot find for certain it
switches off, with a reason, and the game goes on.

> Unofficial fan project. Not affiliated with Grey Havens. Spiral Knights © Grey Havens, LLC.

**Status: trial.** API 1 only grows: nothing in it changes or goes away. The mods live in
[mods](../mods), with a [template](../template) to start your own. The guide and the API pages are on [skonstruct.github.io/gethooked](https://skonstruct.github.io/gethooked/).

## A mod

```java
public final class Hello implements Mod {
    @Override public void start(ModContext game) {
        game.command("howdy", args -> "Hello, " + (args.isEmpty() ? "knight" : args) + "!");
    }
}
```

A zip with the classes and a `mod.json`:

```json
{"mod": {
  "type": "code", "api": 1, "id": "hello-command", "name": "Hello command", "version": "1.0.0",
  "entry": "sample.hello.Hello",
  "requires": ["chat.command"]
}}
```

| Key | Meaning |
| --- | --- |
| `loader` | the oldest gethooked the mod runs on, such as `2.0.0` |
| `id` | 2 to 64 of `a-z`, `0-9`, `-`, `_`; unique |
| `entry` | the class that implements `com.sirdank.gethooked.api.Mod` |
| `requires` | what the mod cannot do without: features, or its own symbols as `@name`. It stays off where one is missing |
| `after`, `conflicts` | ids of other mods |
| `uses` | what the code reaches for beyond the API: `network`, `files`, `process`, `native`, `reflection`, `game`. A use that is not listed keeps the mod off |
| `settings` | the player's choices, listed with `key`, `name`, `type` (`switch`, `number`, `text`, `choice`), `default` and optionally `hint`, `min`, `max`; a `choice` lists its `options` |
| `commands` | the chat commands of the mod for the launcher to list, each with `command` (as it is typed: `/splits best`) and `does` |
| `symbols`, `patches` | the way out when the API has no answer: the mod's own descriptions and hooks |
| `parts` | what a mod of several parts is made of, in place of `entry`, `symbols` and `patches` |

A patch names a method (`in`) and a moment (`at`: `enter` or `exit`). With `cancel` it may skip the method, with `args` change
what the method was given, with `result` change what it returns. At `exit` the handler gets only the return value, not what
the method was given. A value of the wrong type never reaches the game.
`call` uses a method, constructor or field the mod described, and needs `"uses": ["game"]`. What many mods need is described
already: the names under `shared` in [gethooked-core.json](src/com/sirdank/gethooked/gethooked-core.json), such as `ctx.player`,
`item.name` or `model.attach`, work without a word in `mod.json`. A mod's own symbol of the same name wins.

A part runs like a mod of its own: one that cannot start on this game, or that throws three times, leaves the others alone.

```json
"settings": [
  {"key": "clock", "name": "Clock", "type": "switch", "default": true},
  {"key": "clock.minutes", "name": "Minutes until a break", "type": "number", "default": 60}
],
"parts": [
  {"key": "clock", "entry": "sample.clock.Clock", "requires": ["hud"], "symbols": {}, "patches": {}, "was": "old-clock"}
]
```

`key` names the part's switch among the settings. The settings that start with it and a dot are the part's, which reads them
without that beginning (`minutes`); its `folder()` is its own too. `was` is the id of a mod that the part used to be: its
settings and files are taken over. `uses` stays with the whole mod.

Features today: `place`, `place.title`, `level.kind`, `tick`, `keys`, `hud`, `panel` (windows with texts, buttons and drag
handles), `panel.field` (text fields), `chat.receive`, `chat.filter`, `chat.command`, `emote`, `travel`, `player`, `status`,
`ping`, `camera`, `scene` and `knight` (the game's own objects, for symbols), `desktop` (notifications).
Everything a mod can do is in [ModContext](src/com/sirdank/gethooked/api/ModContext.java); small mods are in
[samples](samples). An emote or a journey (the game's own travel commands, nothing else) goes out only for a real click on
the mod's own button, once per click.

Mods must not interfere with the game's servers: nothing asks them for anything the player did not ask for. Mods never send
chat, packets or input, and may not patch the network code or the code that handles the player's input. A mod must not show
what the game keeps from the player, such as more of the map.
That is a rule with checks behind it, not a sandbox: a code mod is a program, so install only what you trust.

A mod that throws three times is switched off. `/mods` in the game opens a window that switches
mods and changes their settings at once. Its Graphics page does the same for [skgfx](../skgfx/README.md),
when the launcher started that with `-Dskgfx.live=<file>`.

## Start it

Needs Java 24 or newer. The folder holds the mod zips; gethooked also keeps `cache/`, `settings/`, `data/` (each mod's own
files) and `status.json` (which mods are on, and why one is not) there. A launcher lists the ids of mods that must not start
in `off.txt`, one a line. What the player switched in the game is in `switched.txt` (`id=on` or `id=off`) and wins until the
launcher takes it over and deletes the file.

```
java -javaagent:gethooked.jar=<mods folder> ...
```

or, where the Java has no `java.instrument` (the game's own), with the jar first on the class path:

```
java -Djava.system.class.loader=com.sirdank.gethooked.boot.GameLoader -Dgethooked.dir=<mods folder> ...
```

## Symbols

[gethooked-core.json](src/com/sirdank/gethooked/gethooked-core.json) describes what the features need. Every fact of a symbol
must hold for exactly one thing in the game; none or several is a failure, never a guess. When an update breaks a
description, a repaired file named `gethooked-core.json` in the mods folder wins over the built-in one.

## Check a mod

```
java -jar gethooked.jar check --game <folder of the game> my-mod.zip
```

says whether it would start, and what each of its symbols is in this game. It starts neither the game nor the mod.

## Build and test

```
./build.sh                                     # out/gethooked.jar, a JDK 24 or newer is enough
./smoke.sh                                     # over a program that is not the game, and API 1 against api/1.txt
./package.sh                                   # out/release: the jar, the API with sources and docs, checksums
GAME_CODE=<game folder>/code ./prove.sh agent  # hooks and mods on the real classes, without starting the client
```

CI runs the first three. It cannot run the proof, because the game's files are not in this repository and never will be:
run it for `agent`, `loader` and `embedded` before a release.

After an addition to the API, `java -cp out/classes:out/test ApiCheck api/1.txt --write` puts it on the list. Never take a line away.

How a release is made: [the main README](../README.md#release).

## License

Copyright (c) 2026 SirDank. [Mozilla Public License 2.0](../LICENSE).
