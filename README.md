# gethooked

What the SKonstruct launchers hook into Spiral Knights: better graphics, and code mods that keep working when the game
updates.

| Part | What it is | Guide |
| --- | --- | --- |
| `skgfx/` | **skgfx**, the graphics: render scale, sharpening, a sharp HUD, shader effects, an FPS counter, frame generation (desktop) | [skgfx/README.md](skgfx/README.md) |
| `loader/` | **gethooked**, which runs code mods (trial, desktop) | [loader/README.md](loader/README.md) |
| `mods/`, `template/` | The code mods the launchers offer, and a start for your own | [mods/README.md](mods/README.md) |

The two run without each other. skgfx never needs the loader; the loader only shows skgfx's settings in the game's `/mods`
window when skgfx is there too. The Android and iOS apps build `skgfx/mobile/` alone.

This repository used to be `skloader`; skgfx (up to 1.x) and the code mods had their own. Mods made for skloader need an
update.

> Unofficial fan project. Not affiliated with Grey Havens. Spiral Knights © Grey Havens, LLC.

## Release

`VERSION` counts for everything here, `skgfx/desktop/pom.xml` repeats it. A tag `v<VERSION>` tests on Linux and Windows (macOS
runs on the push to `main`), then
publishes `skgfx-agent.jar`, `skgfx-settings.json`, `gethooked.jar`, the mod API and one `SHA256SUMS.txt` as a GitHub
Release. A published release is never replaced: launchers and the mods' index pin its files by SHA-256.

The mods go out by themselves, as the rolling `mods` release: with every version, and with every push to `main`.

## License

Copyright (c) 2026 SirDank.

This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/. See [LICENSE](LICENSE). The sharpening shader follows AMD FidelityFX CAS; see [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
skgfx versions before 1.2.0 stay under the MIT License. The emote clips in `mods/emote-wheel/res` are not under this
license, see the notices.
