# RimuLib dependency: boundaries and migration plan

## 0.20.0 experimental drivers

Keep RimuLib 1.3.0 installed on every peer. These client JVM properties default to false.
Omit them and restart to return to the previous rendering paths.

* `-Dcalamidade.nativeCamera=true` routes cinematic scene tracks through NativeShot. The main
  camera is detached after vanilla placement. Position, shortest yaw, pitch, roll and world FOV
  blend over up to four ticks. The player transform, perspective and saved FOV are untouched.
  The existing automatic playback setting and audience rules still apply. The cancel binding
  (O by default), death, a competing film, a scene stop and level exit release the shot.
  Vanilla placement resumes on the next setup. No input lock, title overlay or new film API.
  Addon shot builders and non-scene films stay on FilmApi.
* `-Dcalamidade.nativePost=true` enables a colour-only snapshot and full-screen quad for up to
  up to eight impact grades (two, four or eight by quality), including screen circles. It runs inside the existing stage callback only
  when no earlier engine pass is queued and the main target matches the viewport. Streaks, distortions,
  world regions, mixed passes, missing shaders, scissoring and targets over 8,847,360 pixels use
  the compatibility path. The extra RGBA8 texture uses four bytes per pixel and is released on
  session reset or after 120 idle frames. No new depth or history buffer. The small native
  shader library covers only this pass. Streak noise differs and stays on the compatibility path.

Run `./gradlew testImpactShaders` for the synthetic comparison. With the lab world and matching
sample built, use `./gradlew testSpaceGame -PnativeCamera=true` and
`./gradlew testImpactGame -PnativePost=true`. The scripts check that the native hook actually
ran. Repeat without the switches for the compatibility path. GPU and shader-pack review,
full mixed-pass equivalence and addon migration remain open before considering a default change.

## Native infrastructure

Since 0.19.0 all eleven play channels use NeoForge. See [protocol](systems/INTEGRATION.md#network-channels).
Since 0.19.1 AbilityBackend owns registration, server casting and targeting. AbilityMenu provides bindings,
selection and panel presentation. ClientHooks consumes demo keys. Focus and Atlas send via ClientNet. ResourcePublisher
binds addon namespaces. The original bootstrap handle remains available to existing binary consumers.
Since 0.19.2 CameraBackend owns playback and exposes an engine pose. PostBackend receives pass submissions
with callback-scoped uniform writers. StageFilms and RimuStageBackend adapt these contracts to the active driver.

### 0.19.3 driver inventory

RimuLib **remains required**. ArchitectureCheck runs in checkBudget. It limits explicit driver references
(including fully qualified calls), rejects client imports in common packages and checks the required registrar
and transport ownership. This is a source check. Runtime side isolation still needs a dedicated server.

| Commit or line | Files mentioning cyou.rimuru | Import lines | Explicit occurrences |
|---|---:|---:|---:|
| d315130 and c6f1fbe | 38 | 60 | 75 |
| 31583c1 | 21 | 30 | 45 |
| 62969ca | 21 | 28 | 44 |
| 0.19.3 | 9 | 16 | 30 |

Use `git grep -l 'cyou\.rimuru' HEAD -- src/main/java`, repeat with `-o` for occurrences and
`git grep '^import cyou\.rimuru' HEAD -- src/main/java` for import lines. Count each with `wc -l`.
These are coupling measures, not a measure of runtime cost.

- CalamidadeAwakening retains the bootstrap RimuMod handle. ResourcePublisher binds addon resource owners.
- AwakeningSkills implements AbilityBackend and handles the skill set, tuning and aim. AwakeningSkill
  and AwakeningFocus implement the RimuLib skill and holder contracts. RimuAbilityMenu provides UI integration.
- StageFilms owns FilmApi and conversion from the engine pose. RimuStageBackend owns FxApi and deferred uniforms.
- AddonLayers intentionally exposes existing Film and Post types. Preserve its binary signatures.

For 0.20.x first record matched camera poses, restoration, input arbitration, screen history, depth and pass
budgets. Define a migration path for the public Shot, Subject and Uniforms types before replacing either driver.
Exercise shaderpacks, renderer coexistence, reload and mixed addon stacks on real hardware. No alternate driver
is selected in this line. Enable `-Dcalamidade.traceCamera=true` or `-Dcalamidade.traceNetwork=true` only for
diagnosis. The latter logs play channel identifiers and orders with no additional network traffic.

## Historical audit at 0.17.2

Calamidade runs on **RimuLib 1.3.0** (downloaded by the `rimulib` task, SHA-256 in `gradle.properties`, never tracked
or redistributed). This page records, as of 0.17.2 (engine code at 0.17.1 behaviour), exactly where the engine and its
addons touch RimuLib, which adapters and native paths already exist, and how the dependency could be reduced
progressively. **Nothing here has been migrated**: 0.17.2 changes no rendering backend, network protocol or public API
contract. The long-term goal is that consumers use Calamidade without knowing RimuLib internals.

Rule reminders: every RimuLib type or member is checked with `javap` before use (AGENTS.md rule 4) and RimuLib code is
never copied here (rule 3), so a native replacement must be a clean-room implementation against Minecraft and NeoForge.

## Summary

| Boundary | RimuLib API | Engine files | In `api.v1`? | Addons touch it? | Difficulty |
|---|---|---|---|---|---|
| Networking | `NetApi`, `RimuPacket`, `NetClientApi` | 19 | no | no | low |
| Skills, menus and targeting | `SkillApi`, `SkillSet`, `Skill`, `SkillHolder`, `MenuApi`, `AimApi`, `RimulibApi`, `RimuMod` | 8 | indirectly (`Addons.publish` calls `RimulibApi.connect`) | no | low to medium |
| Camera (films) | `FilmApi`, `Shot`, `Subject`, `CameraPose` | 5 | **yes** (`AddonLayers.Film`, `AddonLayers.film`) | **yes** (4 sample files, `FilmApi.cut/sweep/pose`) | medium to high |
| Post-processing | `FxApi.Frame`, `FxApi.Stage/Layer`, `Uniforms` | 11 | **yes** (`AddonLayers.Post`) | **yes** (every `post.pass`) | high |
| Shader prelude and includes | `common.glsl` prepended to fx shaders, `#include` resolution from `shaders/fx/` | 15 engine fx shaders | contract of `post.pass` shaders | **yes** (addon fx shaders call `scenePosAt`, `viewDir`, `skyAt`...) | high |

File counts are engine source files that import the boundary's types (`src/main/java`, 0.17.1 code).

## 1. Networking

- **Where:** every packet class in `net/` (`StageEvent`, `EndEffect`, `ReleaseEffect`, `CastRequest`, `TerrainSync`,
  `TerrainProgressSync`, `WorldEventSync`, `WorldEventEnd`, `SkyProfileSync`, `BossSync`, `LiveList`) declares a
  `RimuPacket` through `NetApi.packet(id, type, writer, reader)`; senders in `net/StageNetwork`, `boss/BossServer`,
  `terrain/TerrainWorks`, `world/WorldEventServer`, `world/SkyProfileServer`; receivers in `client/ClientHooks`,
  `client/boss/BossBarClient`, `client/holo/Atlas` (`NetClientApi.receive/send/canSend`). Calls: `NetApi.send` (14),
  `canSend` (12), `packet` (11), `toClient` (10), `NetClientApi.receive` (10).
- **Channels:** the eleven listed in [Integration & Networking](systems/INTEGRATION.md#network-channels), all in the
  `calamidade_awakening` namespace.
- **Native replacement:** NeoForge 21.1 `RegisterPayloadHandlersEvent` + `CustomPacketPayload` + `StreamCodec`. The
  packet classes already isolate encoding; a thin internal `Net` facade with the same four verbs keeps call sites
  unchanged.
- **Risks:** payload ids or registration order may differ, so the migration must be treated as a protocol change (new
  engine version, "same version on server and clients" notice). `testGame`, `testOrphans`, `testBoss`, `testSky` cover
  the traffic.

## 2. Skills, menus and targeting

- **Where:** `CalamidadeAwakening` (`RimuMod`), `item/AwakeningSkills`, `AwakeningSkill`, `AwakeningFocus` (the five
  built-in abilities and the Focus item through `SkillApi.register/extend/holds/tuning`, `SkillSet`), `api/v1/Addons`
  (`RimulibApi.connect(namespace, owner)` when an addon publishes cards), `net/StageNetwork` (skill lookups),
  `client/ClientHooks` (`MenuApi.key/source/capturesInput`), `client/holo/AtlasWorld` (`MenuApi.capturesInput`,
  `AimApi.ground`).
- **Native replacement:** the Star Atlas (`client/holo`) is already Calamidade's own UI; the remaining coupling is the
  RimuLib skill registry behind the Focus and the input arbitration with RimuLib menus. An internal catalog of
  abilities plus a soft check (`ModList.isLoaded("rimulib")`) for input capture would let `Addons.publish` keep working
  with or without RimuLib.
- **Risks:** players' existing Focus loadouts are stored by RimuLib; a migration needs a read-old/write-new step.

## 3. Camera (films)

- **Where:** `client/StageFilms` (plays addon films and engine films; `FilmApi.film/play/stop/active/weight/time/
  automatic/enableKey/follow`), `client/CinematicFrame` (0.17.1 scene cameras: one RimuLib film, restored on stop, end,
  death, logout and dimension change), `client/ClientHooks`, `client/holo/AtlasWorld`.
- **Public API exposure:** `AddonLayers.Film(Subject subject, ...)` (record component of a RimuLib type),
  `AddonLayers.film(ResourceLocation, Function<Film, List<Shot>>)` and `AddonLayers.film(String)` return RimuLib
  `Shot`s. `CinematicCamera` (0.17.1) is already Calamidade's own shot model; only its playback uses RimuLib.
- **Addon exposure:** the VFX Sample builds shots with `FilmApi.cut/sweep/pose` in `SampleClient`, `beam/BeamLab`,
  `material/MaterialLab` and `impact/ImpactLab`; every addon with a film does the same.
- **Native replacement:** angles and FOV through `ViewportEvent.ComputeCameraAngles` / `ComputeFov`; position needs a
  camera hook (a mixin on `Camera.setup`, `require = 0`, like the existing celestial and decal mixins). Then add an
  engine-owned shot type to `api.v1` (additive), convert `CinematicCamera` to it, and keep the RimuLib-typed methods
  as deprecated adapters that work while RimuLib is installed.
- **Risks:** conflicts with other camera mods; RimuLib-typed members cannot be removed from `api.v1` (rule 1), only
  deprecated.

## 4. Post-processing

- **Where:** `client/RimuStageBackend` (the adapter: one `FxApi` stage, frames, passes and the per-frame budget),
  the engine passes `BeamFrame`, `LightFrame`, `AtmosphereFrame`, `TerrainFrame` (also decals through `DecalFrame`),
  `SkyFrame`, `SkyObjectsFrame` (front layer), `BackdropFrame`, `NativeScreenFrame` (impact and distortion); calls
  `FxApi.Frame` (15), `frame.screen(...)` (14), `frame.partial(...)` (12), `frame.pass(...)`.
- **Public API exposure:** the four `AddonLayers.Post` constructors take a `FxApi.Frame`; `post.pass(String,
  Consumer<Uniforms>)` and `post.uploadTracks(Uniforms, String)` expose RimuLib's `Uniforms`. Addons never construct a
  `Post`, but they compile against these signatures (which is why the consumer template keeps RimuLib on the compile
  classpath).
- **Native replacement:** an internal `PostBackend` interface extracted from `RimuStageBackend` (frame, pass, screen
  effects, budget), a native implementation with NeoForge render targets (ping-pong colour, depth copy, inverse
  matrices), selected by a client config switch, and additive `api.v1` overloads with an engine-owned uniforms type.
- **Risks:** the highest of the migration: pass ordering, Fabulous mode, Iris/Oculus and the exact pixels of every
  existing effect. It must be proven pixel by pixel before any switch (see "Reusable infrastructure").

## 5. Shader prelude and includes

- RimuLib prepends `#version 150` and its `common.glsl` to every fx shader: uniforms `DiffuseSampler`, `DepthSampler`,
  `AuxSampler`, `InvProj`, `InvView`, `ViewProj`, `OutSize`, `GTime`, `Time`, `Origin`, `Target`, `Caster`, `Facing`,
  `P0..P3`, `Pts[16]`, wards; functions such as `unproject`, `viewDir`, `rawDepth`, `skyAt`, `scenePosAt`, `project`,
  `sampleScene`, hashes, `vnoise2/3`, `fbm2/3`, `smin`. Engine and sample fx shaders use `scenePosAt` (16 files),
  `viewDir` (12), `skyAt` (9), `gPix`/`initPixel` and `OutSize` (7 each).
- `#include "file"` is resolved from `assets/<namespace>/shaders/fx/` of the shader's own namespace
  (`ShaderProgram.DIR = "shaders/fx/"`, checked with `javap -c` in 0.17.2). That is why
  `calamidade_emission.glsl` needs a copy in `shaders/fx/` next to its canonical `shaders/include/` source (core shaders
  use `#moj_import`); `checkShaderCopies` keeps them identical.
- **Native replacement:** a clean-room `calamidade_common.glsl` with the same names and semantics (written from the
  observed behaviour and the uniforms above, never copied), prepended by the native backend; addon shaders keep
  compiling. `checkShaders` already assembles the RimuLib prelude in the build and can assemble the native one too.
- **Risks:** subtle semantic differences (depth linearisation, sky detection, pixel jitter) visible only in pixels.

## Existing adapters and native infrastructure

- **Adapters already in place:** `RimuStageBackend` (all fx passes and the budget behind one class), `StageFilms`
  (all films), the packet classes of `net/` (one class per channel), `Addons.publish` (the only API entry to the skill
  registry).
- **Native rendering already independent of RimuLib (0.14–0.17):** every core shader (`trail`, `sky_stars`,
  `sky_nebula`, `sky_sprite`, `sky_model`, `celestial`, `cinematic_window`, `energy`, `emission_bloom*`) registered
  with `RegisterShadersEvent` and drawn at `RenderLevelStageEvent` stages: trails, primitives, particles, sky objects,
  images, impostors, backdrops, celestial overrides, models and cinematic scenes. `DataTexture` and `EmissionGlow` are
  native GPU helpers.
- **Reusable verification:** `checkShaders` (glslang with the real RimuLib prelude), `node scripts/previa_passes.cjs`
  (runs the real fx passes with RimuLib's `common.glsl` in WebGL), `checkSkyReference` (47 pixel-reference scenes),
  `checkBackdropComposition` and `checkObjectComposition` (pixel probes with negative controls), `testImpactShaders`,
  `testMeasure`, and `checkApiCompat` for the API. A native backend can be compared against the RimuLib one with the
  same scenes before it becomes the default.

## Migration plan (proposed; not started)

Each step is a separate minor version with its own validation; none starts without maintainer authorisation.

| Milestone | Scope | Exit criteria |
|---|---|---|
| 0.19.x — Native Infrastructure | (1) Networking on NeoForge payloads behind an internal facade. (2) Skills, menus and targeting behind interfaces, RimuLib input arbitration as a soft dependency. (3) Extract `PostBackend` and a camera interface from `RimuStageBackend` / `StageFilms` without changing behaviour. | Same channels behaviour (`testGame`, `testOrphans`, `testBoss`, `testSky` green), protocol notice published, no API change except additive. |
| 0.20.x — Native Rendering & Cinematics | (4) Engine-owned shot type and native camera hook; RimuLib-typed `AddonLayers.film` deprecated, still working with RimuLib. (5) Native post backend and clean-room `calamidade_common.glsl` behind a config switch, pixel-compared with the RimuLib backend; then default. (6) RimuLib becomes `type="optional"` in `neoforge.mods.toml` if nothing else requires it. | Pixel references unchanged, physical-GPU and Iris/Sodium validation, `checkApiCompat` green against every published baseline. |
| 1.0 / `api.v2` (only if decided) | Removal of RimuLib types from the public API. | Explicit maintainer decision; `api.v1` kept or bridged. |

Feasibility and compatibility decide each step; any step can stop at "RimuLib optional" without removing it.
