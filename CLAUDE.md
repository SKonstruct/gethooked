# CLAUDE.md

Instructions for AI coding agents working in this repo. Keep changes the same size and style as the surrounding code, and stop and ask if a request conflicts with anything below.

@.claude/memory.md

## What this is

Things that hook into Spiral Knights; the graphics and the loader run without each other:

- **skgfx**, the graphics: a desktop Java agent (`skgfx/desktop/`, Maven, JDK 25, LWJGL call-site rewriting) and one C present pass (`skgfx/mobile/skgfx.c`, shared by the SKapsule apps as a submodule). It keeps that name in its jar, package, `skgfx.*` properties and `skgfx_*` functions.
- **gethooked**, the loader for code mods (`loader/`, plain `javac` and shell scripts, JDK 24+). skgfx must never depend on it.
- **The code mods** (`mods/`, one folder each, with several `parts` where mods touch the same area, built by `mods/build.py`) and a `template/` for a mod of one's own.

## Build and verify

- Loader: `cd loader && ./build.sh && ./smoke.sh && ./package.sh`; with a game at hand also `GAME_CODE=<game>/code ./prove.sh agent` and `loader`.
- Mods: `mods/build.py`, after `loader/build.sh`. A changed mod needs a new version in its `mod.json`: a published zip is never replaced.
- Desktop: `cd skgfx/desktop && ./mvnw test`. CI is `.github/workflows/ci.yml` (3 OSes); `SkGfxShadersTest` compiles the shaders with glslang when it is installed.
- Format before committing: `cd skgfx/desktop && ./mvnw spotless:apply` (Palantir Java Format, 120 columns) and `clang-format -i skgfx/mobile/skgfx.c skgfx/mobile/skgfx.h` (`skgfx/mobile/.clang-format`).
- `skgfx/mobile/skgfx.c` has no local build; it is compiled by the apps' CMake. Say so when a change to it is unbuilt.
- Do not claim a change works in the real game unless it ran there (see the memory file).

## Conventions

- Comments only for non-obvious why, toolchain or provenance. No narration of what the code does.
- No version numbers or per-change history in comments or docs; git holds that.
- Commit as the repo owner, plain conventional messages, no co-author trailer. Never auto-commit or push.
