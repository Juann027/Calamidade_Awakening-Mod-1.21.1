# Calamidade_Awakening

A modular visual effects engine for Minecraft 1.21.1, NeoForge 21.1.x and Java 21, using RimuLib 1.3.0.

**Status:** the latest published release is **v0.14.0** (Custom Sky on top of the 0.13 Boss Engine; [release page](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/releases/tag/v0.14.0), with `calamidade_awakening-0.14.0.jar` and `vfx-sample-1.11.0.jar`). This line holds the **experimental advanced cinematic camera, engine 0.21.0** (VFX Sample 1.21.1): the Light Engine (0.15), Trails & Ribbons (0.16.0), Emission and Celestial overrides (0.16.1), sky refinement and celestial motion (0.16.2), Impact & Distortion (0.16.3), Material & Emission (0.16.4), Advanced Beam & Trail (0.16.5), Advanced Terrain (0.16.6), Decal & Surface FX (0.16.7), the Particle Engine (0.16.8), Advanced Celestial Rendering (0.16.9), Blockbench sky models (0.17.0), Synthetic Space & Cinematics (0.17.1) and the 0.17.2 consolidation (system-oriented docs, release infrastructure; no behaviour change). None of these has a tag or GitHub release; experimental JARs are produced by `./gradlew dist` or downloaded from the CI workflow artifacts. Physical-GPU benchmarks and manual approval are pending for most of them ([LIMITATIONS](docs/LIMITATIONS.md), [ROADMAP](docs/ROADMAP.md)). What changed: [docs/CHANGELOG.md](docs/CHANGELOG.md).

**Language.** English is the canonical language of the project: interface, commands, public API, documentation and AI instructions. `en_us.json` is the complete translation and the fallback; Brazilian Portuguese (`pt_br.json`) remains an optional translation selected through Minecraft's language setting. Some older chapters in `docs/` are still in Portuguese while they are being converted (see [Documentation status](#documentation-status)). The project will be renamed in the future; see [docs/REBRANDING.md](docs/REBRANDING.md).

 The five built-in abilities are cosmetic; addons add gameplay through server cues and, since 0.11.0, terrain edits (craters, trenches, falling structures) through the Terrain API. Since 0.12.0 addons also paint the sky (black holes with gravitational lensing, galaxy portals, eclipses, rifts, giant moons, auroras, distant lightning), start global events seen by a whole dimension or server (persistent across restarts) and give each dimension its own sky with named states. Since 0.13.0 addons turn their own entities into bosses (phases, transitions, boss bars, effects bound to rig anchors such as eyes or mouth). Since 0.14.0 the engine adds custom skies: backdrops (cubemap, panorama, gradient), star fields, constellations and nebulae, and PNG images, flipbooks and impostors in the sky.

[Documentation index](docs/README.md) · [Command reference](docs/COMMANDS.md) · General manual: `python3 scripts/gerar_manual.py` (writes `build/docs/MANUAL-GERAL.md`)

## Advanced cinematic camera

Run `/vfxsample camera bacon` for **The Bacon Throne**, a 16-second boss opening with stylized impact frames, sound cues and a crowned pig. Keep the HUD visible for the title. Enable automatic films. Use `/vfxsample camera stop` to interrupt the scene.

Try `/vfxsample camera ultimate` and `/vfxsample camera stop`. See the [camera laboratory](docs/systems/CINEMATICS.md#camera-laboratory) for the camera demos and the keyframe API.

## One-command visual benchmark

With VFX Sample 1.21.1 and engine 0.21.0 installed, enter a solo test world with cheats enabled.
Stand still facing open ground and run `/vfxbench`. Allow about 52 seconds plus screenshot time.
The client measures idle, orbit, 64 trails, hero impact, station and ultimate cameras with the current
graphics settings. Start with the sample labs idle because each lab's stop command clears its
active demos. Use `/vfxbench stop` to save a partial run.

Each run creates a unique folder under `calamidade_bench` in the instance directory. It contains
`summary.txt` with FPS and p95/p99 frame times, `frames.csv` with nanosecond timings and a PNG
per scene. Captures include visible HUD elements. The first second and screenshot write are
excluded from the timing samples. Chat shows per-scene statistics and the folder name.
A completed run measures client performance. Inspect the captures to evaluate the appearance.

## Installation

Download `calamidade_awakening-<version>.jar` from the [GitHub releases](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/releases) (v0.14.0 is the current release), or build this line with `./gradlew dist` (see Development) to get the experimental `dist/calamidade_awakening-0.21.0.jar`, and install it together with RimuLib 1.3.0 for NeoForge in the mods folder. The optional sample addon is `vfx-sample-1.11.0.jar` for 0.14.0 (`vfx-sample-1.10.0.jar` for 0.13.0; `vfx-sample-1.21.1.jar` for the 0.21.0 experiment). Download RimuLib from [CurseForge](https://www.curseforge.com/minecraft/mc-mods/rimulib/files/9676532) (`rimulib-1.3.0-neoforge.jar`); it is not stored in this repository nor attached to the GitHub releases, which carry only the Calamidade and sample JARs. Use the same versions on the server and all clients (0.10.0 changed the start packet to `event_v2`; 0.11.0 adds the `terrain_v1` channel; 0.12.0 adds `world_event_v1`, `world_end_v1` and `sky_profile_v1`; 0.13.0 adds `boss_v1`; 0.14.0 adds no channel; 0.15.0 adds `live_v1` and 0.16.6 `terrain_progress_v1`; every version requires the same engine version everywhere; full list in [Integration & Networking](docs/systems/INTEGRATION.md#network-channels)). Custom skies of addons can be turned off with the client option `customSkies`; native trails (0.16.0) with `quality.trails`, and their detail scaled with `quality.trailDetail`. GeckoLib is not a dependency. Replace the previous JAR; the namespace, item and key bindings are unchanged since 0.1.2. To obtain a focus, use `/give @s calamidade_awakening:focus`. Reassign custom shortcuts in Controls.

English is the canonical interface language and the fallback. Brazilian Portuguese is an optional translation, selected through Minecraft's language setting (the mod never overrides it).

The LOW profile shows a "Reduced Visual Quality" notice when you select it (F8 or the Atlas) or when AUTO moves into LOW; it never blocks and can be turned off with the client option `quality.lowQualityWarning`.

| Default key | Action |
|---|---|
| N | Open or close the Star Atlas |
| K | Prismatic Pulse |
| U | Crystal Bloom |
| I | Horizon Stained Glass |
| V | Aurora Convergence |
| Y | Horizon Core |
| O | Cancel cinematic |
| F7 | Diagnostics panel |
| F8 | Quality: AUTO, LOW, BALANCED, HIGH, ULTRA |

If Aurora Convergence still uses L after updating, assign V in Controls. L opens the vanilla Advancements screen.

Open **Star Atlas** from the pause menu or press **N** while playing. Since 0.11.2 it is an astrolabe of panels standing in the world in front of you: keep walking and looking around, aim at a card and press Attack to cast it through the server (clicking a panel never hits what is behind it); Use Item or the wheel cycle addon pages; B brings it back to your aim; hold left Alt for a cursor. Its tabs also hold quality (AUTO by default, LOW, BALANCED, HIGH, ULTRA with per-profile caps), accessibility, the server's terrain rules (read only) and live diagnostics. It closes after a cast, on death, dimension change, or beyond 24 blocks.

**Horizon Core** takes ten seconds: four curved blades gather, narrow into a slit and release a violet-white wave across visible surfaces, with four positional sound cues and a held camera (press O to leave it). **Prismatic Pulse** is the fast alternative, with a 38-tick presentation and a 48-tick cooldown. Cooldowns are tracked per player and per ability.

Holding the Awakening Focus also gives access to the RimuLib skill menu (normally H).

## Using the mod as a library

The public entry point is `dev.calamidade_awakening.api.v1.Effects`. Register an effect in your own namespace, then start it at a world position or attach it to a server entity; the returned handle can end it early. Effects can schedule a tinted flash or monochrome impact accent. Since 0.5.0, `Effects.cue` and `Effects.onImpact` run server callbacks on the instance clock, so damage and knockback land on the same tick as the visual contact. Since 0.6.0, client hooks give addons budgeted post-processing passes with their own uniforms and screen effects, a custom camera built with FilmApi, and a start event on every client; see the [advanced hooks guide](docs/systems/INTEGRATION.md#part-4--ganchos-avançados-pós-processamento-câmera-e-início-06). Since 0.7.0, a `Timeline` scripts an effect once (named phases with smooth weights, keyframed value tracks, markers for server cues) and the server, shaders and camera all read it; ambient effects can loop in a sustain section until `Handle.release()`; see the [Timeline guide](docs/systems/TIMELINE.md#part-1--timeline-fases-trilhas-marcadores-e-sustain-07) (Portuguese). Since 0.8.0, an `Atmosphere` gives an effect its own sky gradient, distance fog (through the game's own fog), exposure, ambient tint and stars, with parameters driven by timeline tracks; the engine blends the two strongest atmospheres in one pass per frame, outside the addon budget; see the [Atmosphere guide](docs/systems/SKY_ATMOSPHERE.md#part-1--atmosphere-céu-névoa-exposição-e-tinta-08) (Portuguese). Since 0.9.0, a `Beam` draws light beams between points (instance center, fixed world position, anchor entity or caster, at the feet, the eyes or the aimed block) with core and halo, running pulses, lateral waves, noise and a progressive reveal, and a `Light` adds visual light to the blocks and entities on screen (point, segment, along a beam, disc or ring on the ground, with flicker); the engine draws all beams of a frame in one pass and all lights in another, with timeline tracks for every parameter. The lights are visual only: the game's light level, mob spawning and plant growth do not change. `Definition.withPriority(Priority.HERO)` marks the protagonist of a scene: chosen first, never cut by the drawn-effect limit (at most 2 per frame, the nearest) and with its own pass budget. See the [Beam guide](docs/systems/BEAMS.md#part-1--beam-feixes-de-luz-09), the [Light guide](docs/systems/LIGHTING.md#part-1--light-luz-visual-sobre-o-mundo-09) and the [priority guide](docs/systems/TIMELINE.md#part-2--prioridade-protagonista-hero-e-orçamento-por-quadro-09) (Portuguese). Since 0.10.0, an instance can start turned by a yaw and a pitch (or from a `Placement`: position or anchor, orientation, optionally following the anchor's body yaw), and center points, beams and lights turn with it; every instance has a source (player, entity, block or script) with server-configurable per-source limits, slots reserved for players and per-source cooldowns; and `EffectTriggers` starts effects from items, block entities (periodic, redstone, proximity) and mob attacks with common code only (no GeckoLib dependency). Other mods can depend on the engine without Maven: see the [integration guide](docs/systems/INTEGRATION.md#part-5--integração-com-outros-mods-orientação-fontes-limites-e-gatilhos-0100) and the [dependency template](docs/ai/usar-como-dependencia.md) (Portuguese). Since 0.11.0, the Terrain API (`TerrainShape`, `TerrainPalette`, `TerrainEdit`, `Effects.terrain`) carves spheres, bowl craters, trenches and cylinders (combined, with a seeded rough edge, turned by the instance orientation), lines them with a weighted burnt palette, places real blocks or a `.nbt` structure in the middle and commits it all at a timeline marker, under the impact frame: blocks are written straight into the chunk sections on the server thread with a per-tick block budget, no drops, neighbour updates or physics, and each changed section is resent once. The plan is pure and computed on a worker thread; the client draws the cooling heat from the same analytic shape and seed, plus falling stand-ins (a burning sphere or a cached block mesh of the structure) that turn into the real blocks. A server config section, a protected block tag, a cancellable `TerrainEditEvent`, `mobGriefing` for mob sources and `/calamidade terrain undo` keep it safe. Since 0.11.1, every edit also goes through NeoForge's explosion events (a synthetic explosion that never runs: `ExplosionEvent.Start` can refuse it, positions removed from `ExplosionEvent.Detonate` stay intact), so claim mods that protect against explosions protect against craters; the world border, the server's spawn protection and the game mode of a player source (adventure and spectator cannot edit) apply too; the blocks just outside an edit get shape, neighbour and fluid updates once, block entity data reaches the clients, and in-game tests in the repository (`./gradlew testeJogo`, `testeCliente`) compare light, heightmaps, points of interest and section counters with the same change made by `setBlock`, also with ScalableLux, C2ME, Sodium, Embeddium and Distant Horizons; see the [Terrain guide](docs/systems/TERRAIN.md#part-1--terrain-api-destruição-crateras-e-objetos-que-viram-blocos-reais-011) (Portuguese). Since 0.13.0, the Boss Engine (`Boss`, `Bosses`) attaches a boss controller to an addon's own living entity: phases with enter, exit and sustain effects, transitions by time, health, signal, damage, death or predicate, a global event per phase, optional invulnerability and state saved on the entity; the vanilla boss bar plus client styles (`BossBars`, a segmented bar with phase names and accessibility options); and rig anchors (`RigAnchors`, `Point.socket`, `Effects.anchorSocket`, `AnchorCapture`) so beams and lights leave from a bone captured in the addon's renderer, while damage uses a server-side approximation; see the [Bosses guide](docs/systems/BOSSES.md#part-1--bosses-013--boss-api-bossbar-api-e-rig-anchors) (Portuguese). Since 0.14.0, the Custom Sky Engine adds on top: `Backdrop` sky backgrounds, `StarField`, `Nebula`, `SkyBlend` and `SkyDarkening`, and `SkyImage` and `SkyImpostor` (flipbooks with LOOP, ONCE, PING_PONG or a timeline track, flash protection, view-based impostors with LOD, a `FRONT` layer), all bound through `Effects` or `SkyProfile` states and drawn only when an addon asks; see the [Custom Sky chapter](docs/systems/SKY_ATMOSPHERE.md#part-3--custom-sky-engine-arquitetura-014-e-015) (Portuguese). Not tested on physical GPUs, with two real players, with shaderpacks or with alternative renderers. See the [API guide](docs/systems/INTEGRATION.md#part-1--api-de-efeitos-introduzida-na-03), the [gameplay cue guide](docs/systems/INTEGRATION.md#part-3--gameplay-sincronizado-no-servidor-cues) (Portuguese) and the [standalone consumer](examples/vfx-sample/src/main/java/example/vfxsample/Sample.java).

## For AIs and agents

Start with [AGENTS.md](AGENTS.md): project map, non-negotiable rules (public API, network, licenses, javap, git), the workflow for a new effect and the documentation routing; [docs/REPO_MAP.md](docs/REPO_MAP.md) has the build and test commands and [docs/ai/DECISION-GUIDE.md](docs/ai/DECISION-GUIDE.md) picks the right API. [docs/ai/](docs/ai/README.md) holds the API reference generated from the compiled JAR, the GLSL guide with the `calamidade_fx.glsl` library complete recipes that are real effects of the sample (`/vfxsample recipe <name>`; recipes 15 to 17 are an item, blocks and a vanilla mob) and the template for depending on the engine without Maven. `python3 scripts/novo_efeito.py <namespace> <name>` scaffolds an effect that compiles without edits. Claude Code also picks up the project skill in `.claude/skills/calamidade-efeitos/`.

## Publishing an addon

Register an effect, then publish its card through `Addons.publish`. The Star Atlas shows a page per addon, and the Awakening Focus includes the same skills with artwork and optional power controls. The sample Tidal Signal adds a camera aligned to its timeline phases, a shader fed by timeline tracks, world-space blades, a HUD, a Focus panel and a marker cue that damages and pushes nearby creatures. The sample Beacon (`/vfxsample beacon start`, then `release`) shows a looping ambient effect with amber fog while it is lit, and the Tidal Signal briefly tints the sky gold on impact.

[Addon tutorial (Portuguese)](docs/systems/INTEGRATION.md#part-2--criando-um-addon-de-habilidades-para-o-calamidade-04-em-diante) · [Example implementation](examples/vfx-sample/src/main/java/example/vfxsample/Sample.java)

## Testing on real hardware

F7 shows the active GPU, frame time median and p95, and per-frame engine cost. `/calamidade_client record <seconds>` writes a CSV to `calamidade_bench/`. `/calamidade bench <count> [effect]` (permission level 2) spawns a reproducible load. The [test protocol](docs/TESTE-REAL.md) covers physical GPUs and two clients on a dedicated server.

## Development

The build downloads RimuLib from CurseForge into `libs/` and checks its SHA-256 (task `rimulib`, see `libs/README.md`); the JAR is never committed. With JDK 21:

- `./gradlew build` compiles and runs the budget, priority, cooldown, cue, timeline, atmosphere, beam, light and frustum checks, compiles every fx shader with glslangValidator when it is installed (`checkShaders`), and checks the generated API reference (`checkApiDocs`), the recipe code (`checkRecipes`), API compatibility (`checkApiCompat`), documentation links (`checkDocLinks`) and the shader include copies (`checkShaderCopies`).
- `node scripts/testar_glsl.cjs` runs the `calamidade_fx.glsl` tests on a GPU (WebGL2 in headless Chromium), and `node scripts/previa_passes.cjs` renders the engine beams and lights passes on a synthetic scene into `build/previa/`.
- `./gradlew dist` copies the JAR to `dist/` (ignored by git: JARs are never committed; see [docs/RELEASING.md](docs/RELEASING.md)).
- `./gradlew -p examples/vfx-sample build` builds the sample addon against that JAR.
- `./gradlew runClient` / `./gradlew runServer` start the development client and dedicated server.
- In-game tests have English task names (`testGame`, `testLight`, `testSky`, `testBoss`, `testOrphans`, …; the Portuguese names `testeJogo`, `testeLuz`, … still work). See [docs/COMMANDS.md](docs/COMMANDS.md#gradle-tasks).

On Windows use `gradlew.bat`. The configured NeoForge version is 21.1.267. The single-file manual is generated from the chapters with `python3 scripts/gerar_manual.py` into `build/docs/` (not tracked).

## Documentation status

English is canonical. Since 0.17.2 the documentation is organised by system ([docs/README.md](docs/README.md)): every
chapter in `docs/systems/` opens with an English overview and agent notes, followed by the original version chapters
verbatim. English: this README, [AGENTS.md](AGENTS.md), [CLAUDE.md](CLAUDE.md), the project skill, the system overviews,
[docs/REPO_MAP.md](docs/REPO_MAP.md), [docs/LIMITATIONS.md](docs/LIMITATIONS.md), [docs/RIMULIB.md](docs/RIMULIB.md),
[docs/RELEASING.md](docs/RELEASING.md), [docs/COMMANDS.md](docs/COMMANDS.md), [docs/ROADMAP.md](docs/ROADMAP.md),
[docs/CHANGELOG.md](docs/CHANGELOG.md) (from 0.15), [docs/ai/](docs/ai/README.md) and the chapters from 0.15 onward.
Older parts (Timeline, Atmosphere, Beams 0.9, Light 0.9, Terrain 0.11, Sky 0.12, Custom Sky, Bosses, Integration, the
individual recipes, the earlier validation history and the real-hardware protocol) are still Portuguese; their
translation is postponed by the maintainer, and file paths stay stable so links and automation keep working.
