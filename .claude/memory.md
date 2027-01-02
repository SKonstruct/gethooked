# Project memory: gethooked

Durable decisions and gotchas that the code, README and git history do not carry. Conclusions only; update in the same pass as the change.

## One repository (owner, 2026-12-30)
- One repository since 2.0.0: skgfx, skloader and code-mods went into it, and it was started again with a single commit. No new `SKonstruct/skloader` is ever made, or GitHub's redirect from the old name ends.
- `SKonstruct/skgfx` keeps skgfx's history up to 1.2.0 and is archived; the owner deletes it later. App versions that fetch the submodule from there no longer build then.
- code-mods came in too (owner, 2026-12-30), as `mods/` and `template/`, and its own repository is deleted. The index pins the released gethooked of `VERSION`; CI takes the checksum from that release, nobody writes it down.
- One exception to "no extra network requests" (owner, 2027-01-02): a single mod of its own, Community, off until the player switches it on, may talk to the owner's own server. No other mod gets `network`, and it sends no knight name, chat or other players' data.
- The owner's rules for mods: no extra network requests and nothing sent for the player; one listed game command per real click or key press, never from a timer; no mod shows more than the game does.
- Few mods, not many (owner, 2027-01-02): mods that touch the same area are parts of one mod, renamed wider when needed; a new idea starts as a part. That is what `parts` in `mod.json` is for. A new mod id arrives switched off in SKradle, so a merge costs players one click.
- Lockbox chances are an old drop table (rrrrex, 2027-01-02: the client has no rates), and the texts have to say so.
- skgfx keeps its name as a module. One version for both, starting at 2.0.0. skgfx's `v1.*` tags stay out: pushed here, they would start the release job.
- The loader is to come to the SKapsule apps later; mods may stay off there at first (then it is simply not built in).

## Direction (as of 2026-11-28)
- Frame generation is desktop only; mobile (`skgfx/mobile/skgfx.c`) stays scale, CAS, HUD and shader effects. Desktop target order: Windows, then Linux, then macOS; the goal is stable and fast, not just working. Reusing code from elsewhere is allowed after a licence check (FidelityFX SDK is MIT; lsfg-vk is not reusable).
- Frame generation: `SkGfxFlow` (backward block matching at 1/4 size, full-resolution still world from depth and the camera delta, geometric occlusion), then camera reprojection, then a blend. Tried against true frames and dropped: a forward field with a consistency check, depth-weighted match windows, Catmull-Rom sampling (all within noise, all slower).
- Waiting in the swap for the next frame's moment cost the CPU-bound stand-in game (`FakeGame`) 20 to 40% of its real frame rate. Later frames are drawn at the swap and presented from hooked binds and draws (`SkGfxHook.pump`); the swap still waits (`SkGfxPacer.hold`) where the game sleeps to cap its rate and makes no calls. In the real game (Mac, 120 Hz, Haven, effects High, scale 1): 53 to 54 fps from the game, 68 to 75 shown, no real frame dropped, but the generated frames land about 7 ms off their moment and most are dropped, so the spacing is uneven (sd 5.4 ms).
- Pacing rules: a real frame is dropped only for a newer real one, and each burst ends with it (at fractional multipliers a near-identical generated frame used to take its place: 1 real frame per second shown at 97 fps). Each extra present costs the game's thread about 1 ms in `glfwSwapBuffers` on this Mac, so `SkGfxPacer.Governor` compares with a stretch without generation and cuts back past `TOLERANCE` (5%). In the stand-in it therefore switches off in uncapped scenes and runs under a cap (40 fps real, 120 shown).
- macOS GL is capped at 4.1 with no compute, so any flow or warp pass must be a fragment shader (GLSL 120 compatible) to stay cross-platform.

## Shader effects (as of 2026-11-30)
- One switch. Desktop: `-Dskgfx.fx=true`, options, defaults, qualities and presets in `skgfx/desktop/src/main/resources/skgfx-settings.json`, overridable with `-Dskgfx.fx.quality`, `-Dskgfx.fx.preset` and `-Dskgfx.fx.<option>`. Mobile: `skgfx_set_fx` and `skgfx_set_fx_quality`, no presets and no single options. Keep the `FX_*` constants in `skgfx/mobile/skgfx.c` equal to the schema defaults (`SkGfxMobileDefaultsTest`).
- Write-back bug (fixed in 1.1.1, same on iOS): applying the grade overwrote the scene colour, and pixels the game does not redraw were regraded every frame until black. Fix: keep a raw copy and restore it after present (`SkGfxFx.restoreRaw` from `SkGfxPipeline.afterSwap`, skipped under MSAA).
- Bright-area retune: bright pass on luminance with a soft knee, bloom scaled by `1 - scene luminance`, no shoulder, saturation eased above luma 0.6. Defaults bloom 0.5, threshold 0.8, saturation 1.05; the thresholds are the knobs. Not yet seen on a phone GPU.

## Changing settings in the running game, desktop (as of 2026-12-30)
- `SkGfxLive`, only with `-Dskgfx.live=<file>`. A call site cannot be rewritten later, so the HUD split's and the effects' are rewritten from the start then, also while they are off. A change counts at the end of a swap (`SkGfxHook.change`), never in the middle of a frame.
- The loader finds the class by reflection: its name and the two public methods stay as they are. Frame generation cannot be changed live.
- Run in the real client: every setting on and off, scale 50 to 150 %, window resized, no errors. `FakeGame` with `-Dskgfx.live` switches one every 20 frames and checks the GL state.

## Desktop lighting effects (as of 2026-12-25)
- No temporal effects on purpose (fixed noise plus a spatial denoise): the game leaves pixels undrawn and there is no per-object motion.
- The game draws the solid world, then one `glDepthMask(false)`, then what is see-through. The picture copied at that call lets the lighting change only the solid part, so smoke and fire are not shaded.
- Up is voted from the `glRotatef` calls; lights come from `glLightfv`/`glLightf` with positions already in eye space. Lights are set per object group and left set between frames, so `SkGfxLights` counts them when something is drawn. No `glGet` per light: it stalls threaded drivers.
- Effects run only when a HUD start was found, as on mobile. They run once per real frame at the HUD start, so frame generation interpolates the graded picture (current and history); the raw scene goes back in `afterSwap`, after all of the swap's frames have been drawn.
- Quality (`skgfx.fx.quality`, the same four names and numbers as mobile) is GPU cost, the preset is the look: a preset must not set lighting options, or it undoes a low quality. `low` is the look from before the lighting, `high` is the schema defaults.
- The near plane can be tiny (0.001 on the logon screen): one depth step is then wider than a pixel, and normals from neighbouring pixels are noise. Every depth tolerance adds `grain(z)`, and `sky(d)` replaces a fixed depth limit. Judge a change by rendering one scene with near 1 and 0.001: the two must match.
- Bloom: painted white is not a light. Its level stays under the bright pass, and see-through light (added after the first `glDepthMask(false)`) glows by how pure its colour is.
- The solid copy keeps its depth too: solid things drawn after the first `glDepthMask(false)` (the Arcade crystals) would else count as added light and wash out. The `solid` pass puts them back before the lighting.
- Known and left alone (owner, 2026-12-25): the Ready Room console glows orange for a few seconds after arriving. The raw frame and the depth-mask order are the same then; cause not found.
- The game paints its own shadow under characters, so occlusion and shadow are combined by the darker one, not multiplied.
- Mobile: qualities 1 to 3 have their own `lin`/`grain`/`sky`, because the world's near plane can be as small as 0.001; quality 0 keeps the old `d >= 0.9999` sky limit so it stays as it was.
- Mobile: a change of depth kind (effects on or off in the middle of a game) keeps the scene's colour, since the game does not redraw every pixel.
- Run in the real client (Ready Room, Haven, Town Square, Training Hall, Guild Hall, Lab; all four qualities): no errors, no black areas. Name tags and place names are part of the 3D scene, so public pictures need a place without other players.

## Effects and Sharp HUD on mobile (as of 2026-12-24)
- `skgfx_present` runs the effects only over a frame whose HUD start was found. Without one the game's windows are already in the scene, so occlusion would be drawn over them. A host must also keep the surface the size it told the game, or the HUD start never matches.
- The world's projection is taken only before the HUD start: the HUD's 3D pictures (about 5 depth-tested draws, near 1, far 100; the world is near 1, far 50) have their own, and with a HUD layer the effects run after them. Taking it later switched the occlusion off in about a third of the frames. Desktop runs the effects at the HUD start, so it never had this.

## Mobile effect qualities (as of 2026-12-25)
- `skgfx_set_fx_quality` 0 is the old chain plus the shared `FX_CREASE` and `FX_LEVEL` rules; 1 to 3 run the `FX2_*` shaders. Their own constants (`FX2_*`) are mobile only; the shared `FX_*` ones still equal the schema.
- Without a HUD layer the graded texture is attached to the scene framebuffer in place of the raw one until the present (`fx_in_scene`, `fx_unswap`); the raw scene is never written, so there is no snapshot or copy back.
- 1 to 3 need ES 3 (`glDrawBuffers`, `glBlitFramebuffer`, `glGetLightfv`, looked up at run time). One pass writes up to 3 textures (occlusion, shadow and distance; added light; mirror) and one blur filters them together. ES 3.0 has no `textureGather`.
- Lights, model view and depth write mask come from gl4es' own getters in `world_draw`, so no new gl4es hooks were needed. The solid copy (`keep_solid`) is taken at the first see-through draw after 80% of the last frame's depth-writing draws: the game also makes a few such draws early.
- The occlusion grid is a third of the size from 1000 lines up, at every quality. At Ultra that took the pass from 3.5 to 2.4 ms (2400x1080, this Mac); Low differs by more than 8 levels in 0.001% of pixels.
- Added light and bloom fade on paint that is nearly full in any one channel, not only in luminance (orange metal is full in red at luminance 0.5), and whatever brightens a pixel counts less the fuller it was (`before`, same rule in the desktop's `LIT` and mobile's `FX2_FINAL`), so a dark ring beside full paint stays darker. Judge by the bolts on the Arcade's railing: clipping them away was the "overbloom". `uBounce` is half the desktop's.
- Shadow maps with cached static shadows were considered and not built: they draw the geometry again in a CPU-bound game. Screen-space shadows cost the same whatever the scene holds.
- Seen in the Android emulator's live world at Ultra: Haven, Garrison, Arcade, Lab, Sharp HUD at 80%, no GL errors; the Arcade's hard dark floor edge is the game's own. Not run on a phone GPU; the emulator's GPU times are noise.

## Testing in the real game (macOS)
- Run the game directly with Zulu 25 `java -javaagent:skgfx/desktop/target/skgfx-agent.jar -Dskgfx.fx=true`, env `SteamAppId=99900 SteamGameId=99900`, the Steam client running, no `-XstartOnFirstThread` (the game's GLFW deadlocks). The classpath comes from the `code =` lines of `getdown.txt`.
- The agent logs to the game's `projectx.log`, not the console. Website pictures: read the pipeline's own `framebuffer` by reflection (the scene after the effects, without the HUD) and switch `fxOn` and `skgfx.fx.quality` in the running game, so both pictures show the same moment. The frame rate is CPU-bound (about 110 fps), so measure GPU cost with `-Dskgfx.gpuTime=true`.
- Without the game: `SkGfxFxHarness 1920 1200` (GL 2.1 on Metal) renders the chain offscreen; classpath from `./mvnw dependency:build-classpath` plus the three lwjgl `natives-macos-arm64` jars, with `-XstartOnFirstThread`.
- A real mouse click (CGEvent) is needed to pick the first knight; then type `/training` in chat. Focus the game before each synthetic key.

## Releases
- The pom version and a `v*` tag publish a release through CI; SKradle picks up the newest release by itself, so check the run went green.
- Licence: MPL-2.0, because the GPL-3.0 iOS app compiles `skgfx/mobile/` in. It must stay GPL-compatible: no non-commercial licence and never MPL Exhibit B.

## Windows and models in the game

- A mod's window uses the game's own style names: frame `Window/Alert(Header)` (8 px free inside, plate about 37 px), title `Default/WindowTitle_Bold`, close `Default/Button Dismiss(Yellow)/Dismiss`, dark field `Window/Sub Window`, tabs `Default/Tabs/Up/Tab`, `Default/CheckBox`, dark button `Default/Button (Blue)/Button, Blue` (text on its left). A `:Selected` name works as a style of its own. A name the game does not have falls back to the part's usual look, without an error.
- `Model.attach(bone, model)` first takes everything off that bone; the one with `false` at the end adds. `bone_shield_away` holds the shield in towns.
- In the Ready Room the knight is a plain sprite of the room, not the player's own one: `GameUi.knight()` has a second way for it (`readyroom.own`).
- A weapon in the hand and in its slot have the same `getKey()`, so two alike can be told apart.
