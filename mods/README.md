# Code mods

Mods for Spiral Knights that run inside the game through [gethooked](../loader), and the list the SKonstruct launchers
install them from.

> Unofficial fan project. Not affiliated with Grey Havens. Spiral Knights © Grey Havens, LLC.

**Status: trial.** SKradle only for now. In the game, `/mods` opens a window with every mod's switch and settings.

Most mods have several parts, each with its own switch under the mod's settings.

### [Run tracker](run-tracker)

| Part | What it does |
| --- | --- |
| Place timer | Shows the name of the level or place you are in and how long you have been there |
| Level times | Times every level and the whole run, and keeps your best times; `/splits` |
| Loot | Counts the crowns and items of a run; `/loot` |
| Damage | Adds up the damage numbers of your own hits for each weapon; `/damage` |
| Session summary | `/session`: time played, levels, crowns since the game started; `/crowns`: what each of your knights earned and spent on each day, kept in a file on your computer |

### [Chat tools](chat-tools)

| Part | What it does |
| --- | --- |
| Notifications | While the game is in the background: whispers, party invitations, trade requests and your name in guild chat |
| Trade watch | Collects trade lines that mention what you look for; `/trades` |
| Chat log | Saves chat to a file a day; `/find` searches it. Off at first |
| Loot filter | Hides the "You have obtained" lines you choose. Off at first |

### [Item tools](items)

| Part | What it does |
| --- | --- |
| Price memory | Remembers the buy prices of the auctions you look at and shows the average in the text of an item, over 30 days or as many as you choose; `/prices` |
| Gear compare | Hold Shift over gear in a slot, in a trade for example, to compare it with what you wear, or always. In its lists the game does this by itself |
| Lockbox contents | The text of a lockbox lists what can be inside and how likely it is, from an old drop table |
| Recipe tracker | `/recipe`: pin up to three recipes; the screen lists what they need and how much of it you have |
| Pandora | `/pandora`: try on any item in the game's preview window |

### [Screen](screen)

| Part | What it does |
| --- | --- |
| Layout | `/layout`: move, fade and resize the parts of the screen, the game's windows and your party's cards; three profiles; the zoom and clearness of the big map and the colour of the maps |
| Status timers | Seconds left on fire, shock and other conditions |
| Clock | The time, and a reminder to take a break |

### [My knight](my-knight)

| Part | What it does |
| --- | --- |
| Holster | The weapons you do not hold: swords on your back, handguns on your hips, bombs on your belt; in levels other knights wear what you saw in their hands. Seen only by you |
| Emote wheel | G opens a ring of places to travel to and one of emotes. 50 emotes move that have no movement in the game, on every knight, for you only, but not in the Ready Room. With the EmoteWheel Animations and Music packs among your mods there are dances too |
| Knight book | `/monstrology` and `/mastery`: your own journals of monsters and gear. A weapon with 25 defeats glows, for you only |

### [Camera](camera)

| Part | What it does |
| --- | --- |
| Free camera | Hold Ctrl and Shift: drag turns and tilts the camera, the wheel zooms |
| FPV drone | `/fpv`: fly a small camera drone while your knight stands still |

### [Fewer interruptions](fewer-interruptions)

| Part | What it does |
| --- | --- |
| No news | News and event windows no longer open by themselves |
| No loading fade | Loading screens come and go at once |
| Longer idle time | The game logs you off after 30 idle minutes, not after 15 |

### [Not admin panel](not-admin-panel)

F3 saves the map you are on and opens the config and resource editors, F4 shows network statistics.

## Credits

The code here is new. Several parts are after ideas of others, with thanks:

| Parts | After |
| --- | --- |
| Free camera, Lockbox contents, Longer idle time, No loading fade, Not admin panel | mods by rrrrex |
| No news, Loot filter | mods by Leego (Spiral Studio) |
| Pandora | Pandora by Leego (Spiral Studio) |
| Crown history in Session summary | Bookkeeper by Leego (Spiral Studio) |
| Holster, Knight book | Holster and Knight Book by The-Ball |
| Layout | UI Unbound and Maps Unbound by Chat Jipiti |
| Emote wheel, FPV drone | EmoteWheel and FPV Drone by Punch & Vise / Stormy |
| Notifications | Desktop Whisper Notifications |

The 50 emote clips in `my-knight/res` are by Punch & Vise / Stormy and stay the author's: they are not under this
repository's licence. Dances and music are not here, only in the author's own packs, which Emote wheel unpacks with
[XZ for Java](https://github.com/tukaani-project/xz-java) (0BSD).

The chances in Lockbox contents are not read from the game: the client does not have them. They come from rrrrex's mod and
go back to an old drop table, so they may have changed since. After a game update [tools/Lockboxes.java](tools/Lockboxes.java) says which boxes are new. Not admin panel holds only the tools that
work on your own computer; those that ask the server stay behind the game's own check.

## How it works

- One folder per mod: `mod.json`, `src/` and, for files of its own, `res/`. The format, its `parts` and the API are described
  in [loader/README.md](../loader/README.md).
- Few mods, not many: what touches the same area is a part of one mod, with a name wide enough for all of its parts. A new
  idea starts as a part of a mod that is here, and as a mod of its own only when none fits.
- `build.py` compiles every mod from source, lets gethooked read the zips as it would in the game, and writes `index.json`.
- A push to `main` publishes both as the rolling [`mods` release](https://github.com/SKonstruct/gethooked/releases/tag/mods),
  built with the released gethooked that `VERSION` names; until that one is released, nothing is published. A published
  zip is never replaced: a change needs a new version.
- `pack.json` names the mods a launcher offers together. SKradle downloads them switched off; the player switches on the
  ones they want, one by one.

```
loader/build.sh && mods/build.py
```

## Add a mod

```
mods/build.py --new my-mod "My mod"            # mods/my-mod, a working mod to change
```

For a part of a mod that is here, add its package to `src/`, its entry to `parts` and its switch to `settings` instead. Then
open a pull request. It has to be your own work, or yours to give under this licence, and must hold no files from the
game. [template](../template) is the same start for a mod in a repository of your own, with Gradle.

What is not accepted: anything that plays for the player, sends chat or packets, asks the server for what a player may not
have, shows more than the game itself would show (more of the map, say), or hides what it does. Changes to how the game looks, sounds, informs and behaves on your own computer are welcome.

## License

Copyright (c) 2026 SirDank and contributors. [Mozilla Public License 2.0](../LICENSE).
