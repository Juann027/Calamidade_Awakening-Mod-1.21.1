# AGENTS.md — guide for AIs and agents

Entry point for any agent (Claude, Codex, Copilot, Cursor...) that reads, changes or extends this repository. Read this
file before editing; then read **only** the chapters your task needs (see [Documentation routing](#documentation-routing)).
English is canonical (see [Language](#language)).

## What the project is

**Calamidade_Awakening** is a modular visual effects engine for Minecraft Java 1.21.1, NeoForge 21.1.267 and Java 21,
built on **RimuLib 1.3.0** (`FxApi` post-processing, `FilmApi` camera, skills and menus; boundaries in
[docs/RIMULIB.md](docs/RIMULIB.md)). It synchronises effect instances between server and clients, chooses what to
draw by priority and per-profile quality budgets, and gives addons a public API to compose effects on a **Timeline**:
atmosphere, beams, lights, trails, emission and energy materials, primitives, particles, decals, impact and
distortion, sky layers, sky images, backdrops, celestial bodies, Blockbench sky models, cinematic scenes, bosses,
global events, terrain edits, gameplay cues, camera films and their own post passes. Outside the Terrain API the
engine is cosmetic: damage comes from the addons' cues and `Light` never changes the game's light level.

**Versions.** Last published release: **v0.14.0**. Current experimental line: **engine 0.21.1**, **VFX Sample
1.21.1** (`examples/vfx-sample`). History: [docs/CHANGELOG.md](docs/CHANGELOG.md); plan: [docs/ROADMAP.md](docs/ROADMAP.md).

## Architecture in one screen

| Layer | Where | Notes |
|---|---|---|
| Public API (stable, additive only) | `src/main/java/dev/calamidade_awakening/api/v1/` and `api/v1/client/` | `Effects`, `Timeline`, `Point`, `Beam`, `Light`, `Trail`, `Emission`, `Primitive`, `ParticleEmitter`, `Decal`, `Sky`, `SkyImage`, `Celestial`, `Model`, `CinematicScene`, `TerrainEdit`, `Boss`... Reference: [docs/ai/API-REFERENCIA.md](docs/ai/API-REFERENCIA.md) (generated). |
| Pure logic (no Minecraft types, tested) | `api/` (`*Math`, `*Budget`, planners, meshers) | Several have GLSL mirrors: change both and run the matching test. |
| Server | `effect/`, `net/`, `terrain/`, `world/`, `boss/` | Instances, sources, limits, network, terrain jobs, global events, bosses. |
| Client | `client/` | `RimuStageBackend` (all RimuLib fx passes and the frame budget), native lanes (trails, primitives, particles, sky objects, models, cinematic scenes), `StageFilms`, Atlas UI (`client/holo`). |
| Shaders | `assets/calamidade_awakening/shaders/fx/` (RimuLib passes, `#include`) and `shaders/core/` + `shaders/include/` (native, `#moj_import`) | `calamidade_emission.glsl`: canonical in `include/`, copy in `fx/` kept equal by `checkShaderCopies`. |
| Tests | `src/test/java` (pure, `checkBudget`), `src/testeJogo` (in-game suites), `scripts/*.cjs` (WebGL previews) | Map and commands: [docs/REPO_MAP.md](docs/REPO_MAP.md). |
| Example addon | `examples/vfx-sample` | Laboratories and recipes; compiled against `dist/calamidade_awakening-<version>.jar`. |

The client derives everything from the instance clock: no per-tick packets. Network channels (rule 2) are listed in
[Integration & Networking](docs/systems/INTEGRATION.md#network-channels).

## Non-negotiable rules

1. **Public API.** Only `dev.calamidade_awakening.api.v1` (and `.client`) is API. Never remove a public member or change
   its signature: addons compiled against earlier versions must keep loading. To evolve, **add** (a new constructor
   keeping the old one, a record component with a compatibility constructor, a `default` method). Every public member
   needs Javadoc with units (ticks, blocks, 0..1) and limits: the build fails without it. After an API change run
   `./gradlew apiDocs` and commit `docs/ai/API-REFERENCIA.md`. `checkApiCompat` compares against every published
   baseline in `scripts/api-base/` (0.12.0, 0.13.0, 0.14.0). New public names are English.
2. **Network.** Eleven channels: `event_v2`, `end_effect_v2`, `release`, `request_v2`, `terrain_v1`,
   `terrain_progress_v1`, `world_event_v1`, `world_end_v1`, `sky_profile_v1`, `boss_v1`, `live_v1` (payloads, senders
   and frequency: [network channels](docs/systems/INTEGRATION.md#network-channels)). Changing or creating a packet
   requires a new engine version and the notice "server and clients on the same version" in
   [docs/CHANGELOG.md](docs/CHANGELOG.md) and the release notes. No per-tick packets; state channels are sent once per
   change and to late joiners.
3. **Licenses and third parties.** Never commit JARs (ours or third-party) or attach third-party JARs to releases.
   `dist/`, `libs/` and `*.jar` are ignored (only the Gradle wrapper JARs are tracked; CI fails otherwise). RimuLib is
   downloaded by the `rimulib` task and checked by SHA-256 (`gradle.properties`). Code from Minecraft, NeoForge and
   RimuLib is never copied; use the APIs.
4. **Check with javap before using.** Every new type, method or field of RimuLib, NeoForge or Minecraft is checked in
   the JAR before its first use:
   - RimuLib: `javap -p -cp libs/rimulib-1.3.0-neoforge.jar cyou.rimuru.rimulib.mc1211.client.api.FxApi\$Frame`
   - NeoForge/Minecraft: `javap -cp build/moddev/artifacts/neoforge-21.1.267-merged.jar net.minecraft.sounds.SoundEvents`
   - `javap -c` for behaviour; record new conclusions in [docs/VALIDACAO.md](docs/VALIDACAO.md).
5. **Git.** `git status` before every `git add`; add files by name, never `git add -A`. Never commit `build/`, `run/`,
   `libs/`, `dist/` or any JAR: builds are published as workflow artifacts and release assets
   ([docs/RELEASING.md](docs/RELEASING.md)). One commit per work step, with a message that says why. Never rewrite
   published history, delete remote branches, merge into `main`, tag or publish without the maintainer's authorisation.
6. **Terrain.** Only the Terrain API (`Effects.terrain`) replaces blocks from an effect (server rules, protections,
   undo). Whoever changes the writer (`TerrainWriter`, `TerrainJob`, `TerrainBorder`) keeps `LevelChunk.setBlockState`
   semantics and runs `testGame` and `testClient`. Never bulk `level.setBlock` in a cue; never read the world outside
   the server thread (the planner is pure). Details: [Terrain](docs/systems/TERRAIN.md).
7. **Accessibility.** Screen effects go through `AddonLayers.Post` (intensity, shake, flashes, motion). Own full-screen
   passes multiply by `post.screenEffects()`, avoid flashing when `!post.flashAllowed()` and skip zoom/blur when
   `!post.motionEffects()`.
8. **Budget.** Never bypass the per-frame budgets or the terrain blocks-per-tick budget
   ([limits](docs/LIMITATIONS.md#engine-limits-and-budgets)). Prefer analytic shaders over raymarching; reduce steps
   when `post.quality() == LOW`. Quality decides fidelity, not existence.
9. **Version.** A version change updates `build.gradle`, `neoforge.mods.toml`, the engine JAR path in
   `examples/vfx-sample/build.gradle` and the sample's version range (`checkModVersion` fails otherwise). On a release:
   new API baseline, version and SHA-256 in `examples/consumidor/build.gradle`, `./gradlew syncRecipes`.
10. **Green build.** `./gradlew build` passes at the end of every step, and so do `./gradlew dist` and
    `./gradlew -p examples/vfx-sample build`.
11. **Choosing destruction.** Destruction does not mean excavate + transform + fill. Use `carve` alone unless the
    effect's intent asks for a result that **stays** (`burn`, `fill`, `structure`); what only needs to appear during the
    scene is visual (heat, stand-in, decals, beams, light, atmosphere, impact). Weigh volume, chunks, frequency and
    concurrency for large or repeated attacks. Decision table and costs: [Terrain](docs/systems/TERRAIN.md).
12. **Language and compatibility.** New user-facing text goes into `en_us.json` through translatable components; never
    override the player's language. New commands, tasks, tests, reports and docs are English. Never mass-rename
    persistent identifiers (mod ID, packages, namespace, payload or SavedData IDs, effect IDs, track names, paths). When
    an English name replaces a Portuguese command or task, keep the old one as a deprecated alias (see
    [REBRANDING.md](docs/REBRANDING.md)); the VFX Sample's legacy command aliases stay.
13. **Overlap audit (since 0.16.8).** Before adding a feature, system or public type, record for each need whether it
    (a) exists, (b) composes from existing systems, (c) needs an extension, or (d) needs new infrastructure, in the
    feature's chapter. Prefer (a)–(c); never duplicate `Primitive`, `Trail`, `Emission`, `EnergyMaterial`, `Light`,
    `Decal` or `Beam` responsibilities. Start from [docs/ai/DECISION-GUIDE.md](docs/ai/DECISION-GUIDE.md).

## Workflow for a new effect

1. **Choose.** Pick the systems with [DECISION-GUIDE.md](docs/ai/DECISION-GUIDE.md); write the overlap table (rule 13).
2. **Skeleton.** `python3 scripts/novo_efeito.py mymod solar_ray --project path/to/addon [--card]`, or copy the
   closest recipe in [docs/ai/receitas/](docs/ai/receitas/README.md).
3. **Script.** Phases, tracks and markers on one `Timeline` ([Timeline](docs/systems/TIMELINE.md)); `sustain` for
   ambient effects ended with `release()`; `withPriority(HERO)` only for the protagonist.
4. **Visuals.** Register each system after the timeline; read the "Agent notes" of its [system chapter](docs/README.md#3-system-guides)
   before using it. Registration order: `Effects.register` → `timeline` → `atmosphere` / `beams` → `lights` →
   `terrain` / `sky` → `cue`.
5. **Gameplay.** Damage and consequences in `Effects.cue` on a marker; triggers with `EffectTriggers`; orientation with
   `Placement` ([Integration](docs/systems/INTEGRATION.md)).
6. **Accessibility and budget.** Re-read rules 7, 8 and 11; check `post.passesLeft()` before extra passes.
7. **Test.** As below, then in game: the effect's command, **F7** overlay, **F8** on LOW/BALANCED/HIGH, screen effects
   at 0, "hide flashes", `/calamidade bench`. Procedure: [TESTE-REAL.md](docs/TESTE-REAL.md); record results in
   [VALIDACAO.md](docs/VALIDACAO.md).

## When to run each test

All existing tests stay, with the same coverage and tolerances; choose **how often** by the risk of the change
(permanent rule since 0.14 phase 3). Every task and command: [docs/REPO_MAP.md](docs/REPO_MAP.md#build-and-test-tasks).

| Moment | What to run |
|---|---|
| During implementation | Fast checks tied to the change: compilation, `checkBudget`, `checkShaders` (shaders), `checkApiCompat` (API), the affected composition check and WebGL preview. Do not open Minecraft for every small change, nor for documentation-only changes. |
| A feature is done | Its integration tests, scenarios grouped in one client launch. |
| A phase is done | One consolidated regression round chosen by what changed (`checkSkyReference` for sky/atmosphere/shaders; `testGame` for server, network, registration or terrain). |
| A failure is found | Fix it, rerun the affected test, widen only if the fix reaches other subsystems. Infrastructure failures are recorded, not looped. |
| Before a release | The full battery, no shortcuts. |

A result already recorded in `docs/VALIDACAO.md` for the same relevant code may be **reused** and the record says so
(executed / reused with commit / pending). Never change a test to hide a bug, never raise a tolerance to pass.

## Code conventions

- English Javadoc, comments, messages, commands, tasks and test output for new work; `en_us.json` holds every key.
- Client coordinates: `post.center()` and shader uniforms are camera-relative (the space of `scenePosAt`); `World`
  layers use offsets from the instance center. Instance frame: x left, y up, z forward; yaw 0 looks south.
- fx shaders get RimuLib's `#version 150` + `common.glsl` prelude ([glsl.md](docs/ai/glsl.md)); write the final scene
  colour to `fragColor`.
- Pure Java mirrors of GLSL (`EmissionMath`, `BeamPathMath`, `DecalMath`, `TerrainNoise`, `CelestialSolidMath`...):
  change both sides and run the matching test.
- New pure tests go into `checkBudget` (`src/test/java`, no JUnit).
- No GeckoLib or animation-mod dependency: rig poses come from the addon (`AnchorCapture`), visual only. Calamidade
  never creates creatures, bars or events on its own.

## Language

English only for documentation: everything new or substantially modified is English, and the maintainer wants the
remaining Portuguese chapters moved to English step by step, following the reading order in
[docs/README.md](docs/README.md). When a Portuguese page gets an English replacement, copy the original unchanged to
`docs/archive/pt/` and leave a short redirect at the old path so existing links keep working. Never rename persistent
identifiers, packages, namespaces, file paths that tooling reads, or compatibility aliases for language. Portuguese
command and task names remain as deprecated aliases; docs recommend only the English names. `pt_br.json` stays as an
optional in-game translation.

## Documentation routing

Read only what the task needs.

| Need | Read |
|---|---|
| Installing, first effect, publishing an addon | [docs/getting-started/](docs/README.md#1-getting-started) |
| Which API for which visual | [docs/ai/DECISION-GUIDE.md](docs/ai/DECISION-GUIDE.md) |
| A system's API, agent notes, limits and history | [docs/systems/](docs/README.md#3-system-guides) (Lighting, Beams, Trails, Terrain, Decals, Particles, Materials & Emission, Impact & Distortion, Sky & Atmosphere, Celestial, Models, Cinematics, Bosses, Timeline, Integration & Networking, Atlas) |
| Public types by module | [docs/api/README.md](docs/api/README.md) |
| Exact signatures | [docs/ai/API-REFERENCIA.md](docs/ai/API-REFERENCIA.md) (generated, never edit by hand) |
| Working examples | [docs/ai/receitas/](docs/ai/receitas/README.md), `examples/vfx-sample` |
| Depending on Calamidade from another mod | [docs/getting-started/depend-on-calamidade.md](docs/getting-started/depend-on-calamidade.md) |
| Code locations, owners, build and test tasks | [docs/REPO_MAP.md](docs/REPO_MAP.md) |
| Limits, budgets, known problems | [docs/LIMITATIONS.md](docs/LIMITATIONS.md) |
| RimuLib boundaries and migration plan | [docs/RIMULIB.md](docs/RIMULIB.md) |
| Building, CI and publishing | [docs/RELEASING.md](docs/RELEASING.md) |
| What changed / what comes next | [docs/CHANGELOG.md](docs/CHANGELOG.md) / [docs/ROADMAP.md](docs/ROADMAP.md) |
| What was validated | [docs/VALIDACAO.md](docs/VALIDACAO.md) |
| Commands | [docs/COMMANDS.md](docs/COMMANDS.md) |
