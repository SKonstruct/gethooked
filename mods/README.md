# Code mods

Mods for Spiral Knights that run inside the game through [gethooked](../loader), and the list the SKonstruct launchers
install them from.

> Unofficial fan project. Not affiliated with Grey Havens. Spiral Knights © Grey Havens, LLC.

**Status: trial.** SKradle only for now. In the game, `/mods` opens a window with every mod's switch and settings.

| Mod | What it does |
| --- | --- |
| [Place timer](place-timer) | Shows the name of the level or place you are in and how long you have been there |
| [Run splits](run-splits) | Times every level and the whole run, and keeps your best times |
| [Session summary](session-summary) | `/session`: time played, levels, crowns since the game started |
| [Loot tally](loot-tally) | Counts the crowns and items of a run; `/loot` lists them |
| [Loot filter](loot-filter) | Hides the "You have obtained" lines you choose |
| [Status timers](status-timers) | Seconds left on fire, shock and other conditions |
| [Show ping](show-ping) | The delay of your connection |
| [Clock and break reminder](clock) | The time, and a reminder to take a break |
| [Chat log](chat-log) | Saves chat to a file a day; `/find` searches it |
| [Trade watch](trade-watch) | Collects trade lines that mention what you look for |
| [Whisper notifications](whisper-alert) | A notification when somebody whispers while the game is in the background |
| [Emote wheel](emote-wheel) | G opens a ring of places to travel to and one of emotes. 50 emotes move that have no movement in the game, on every knight, for you only, but not in the Ready Room. With the EmoteWheel Animations and Music packs among your mods there are dances too |
| [Screen layout](screen-layout) | `/layout`: move, fade and resize the parts of the screen, the game's windows and your party's cards; three profiles; the zoom and clearness of the big map and the colour of the maps |
| [No news](no-news) | News and event windows no longer open by themselves |
| [No loading fade](no-loading-fade) | Loading screens come and go at once |
| [Free camera](free-camera) | Hold Ctrl and Shift: drag turns and tilts the camera, the wheel zooms |
| [FPV drone](fpv) | `/fpv`: fly a small camera drone while your knight stands still |
| [Pandora](pandora) | `/pandora`: try on any item in the game's preview window |
| [Holster](holster) | A sword on your back or a handgun on your hip; in levels other knights wear what you saw them put away. Seen only by you |
| [Knight book](knight-book) | `/monstrology` and `/mastery`: your own journals of monsters and gear. A weapon with 25 defeats glows, for you only |
| [Lockbox info](lockbox-info) | The text of a lockbox lists what can be inside and how likely it is |
| [Idle timer](idle-timer) | The game logs you off after 30 idle minutes, not after 15 |
| [Not admin panel](not-admin-panel) | F3 saves the map you are on and opens the config and resource editors, F4 shows network statistics |

## Credits

The code here is new. Several mods are after ideas of others, with thanks:

| Mods | After |
| --- | --- |
| Free camera, Lockbox info, Idle timer, No loading fade, Not admin panel | mods by rrrrex |
| No news, Show ping, Loot filter | mods by Leego (Spiral Studio) |
| Pandora | Pandora by Leego (Spiral Studio) |
| Holster, Knight book | Holster and Knight Book by The-Ball |
| Screen layout | UI Unbound and Maps Unbound by Chat Jipiti |
| Emote wheel, FPV drone | EmoteWheel and FPV Drone by Punch & Vise / Stormy |
| Whisper notifications | Desktop Whisper Notifications |

The 50 emote clips in `emote-wheel/res` are by Punch & Vise / Stormy and stay the author's: they are not under this
repository's licence. Dances and music are not here, only in the author's own packs, which Emote wheel unpacks with
[XZ for Java](https://github.com/tukaani-project/xz-java) (0BSD).

The numbers in Lockbox info come from rrrrex's mod: the game does not ship what is in a lockbox. After a game update
[tools/Lockboxes.java](tools/Lockboxes.java) says which boxes are new. Not admin panel holds only the tools that work on your
own computer; those that ask the server stay behind the game's own check.

## How it works

- One folder per mod: `mod.json`, `src/` and, for files of its own, `res/`. The format and the API are described in
  [loader/README.md](../loader/README.md).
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

Then open a pull request. It has to be your own work, or yours to give under this licence, and must hold no files from the
game. [template](../template) is the same start for a mod in a repository of your own, with Gradle.

What is not accepted: anything that plays for the player, sends chat or packets, asks the server for what a player may not
have, shows more than the game itself would show (more of the map, say), or hides what it does. Changes to how the game looks, sounds, informs and behaves on your own computer are welcome.

## License

Copyright (c) 2026 SirDank and contributors. [Mozilla Public License 2.0](../LICENSE).
