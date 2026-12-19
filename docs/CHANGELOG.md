# Changelog

Historical evolution of Calamidade_Awakening, newest first. Formerly `MUDANCAS.md` at the repository root (that file is
now a short redirect). Engine releases are published only from explicitly authorised tags (see
[RELEASING.md](RELEASING.md)); entries marked *experimental* were never published as releases. Network notices
("server and clients on the same version") are recorded here and in the release notes, as AGENTS.md rule 2 requires.

Older entries are in Portuguese and are kept as written (language policy).

# 0.22.0 — Actor cinematics (experimental)

Keep server and clients on the same version. The protocol identifier changes without new packets.
Actor shots frame the caster and the targeted entity in third person: two-shot, over-the-shoulder, hero, close-up
and reveal, scaled to the subject's size. `protectAudience()` keeps the players held by a camera safe until it ends.
`ActionDirector` gives other mods one camera owner with priorities: the engine handles third person, collision,
shake, zoom, letterbox and restore, and RespectCraft's finishers win over effect films. Scenes with actor shots play
on the native camera by default, without a film card.
VFX Sample 1.22.0 adds `/vfxsample camera faceoff`, `domain` and `arrival`.
See [Cinematics](systems/CINEMATICS.md#actor-shots-and-protected-audiences-0220).

# 0.21.1 — Action camera (experimental)

Keep server and clients on the same version. The protocol identifier changes without new packets.
ActionCamera samples orbit tracks against an external animation clock. It supports frame-exact cuts,
short whips, fast push-ins, intentional long spins and blends against the live viewpoint.
The host mod retains camera ownership. VFX Sample stays at 1.21.1 and is optional.
See docs/systems/CINEMATICS.md for the RespectCraft integration.
# VFX Sample 1.21.1 — The Bacon Throne (experimental)

The sample adds `/vfxsample camera bacon`, a synthetic boss opening with original geometry,
seven impact grades and six shots. Keep engine 0.21.0 and RimuLib 1.3.0.
See [Cinematics](systems/CINEMATICS.md#the-bacon-throne-vfx-sample-1211).


# 0.21.0 — Advanced cinematic camera (experimental)

Use engine 0.21.0 with RimuLib 1.3.0 and optional VFX Sample 1.21.0.
Keep server and clients on the same version. The protocol identifier changes with no new packets.

- Animate shot-local transforms, FOV, shake and letterbox with CameraTrack.
- Use Bezier or Hermite timing, damped springs, quaternion interpolation and constant-speed paths.
- Add predictive focus, dolly zoom, directional vibration and optional block collision.
- Try `/vfxsample camera ultimate`, then `/vfxsample camera stop`. The automatic benchmark includes this sequence.

See docs/systems/CINEMATICS.md for the 11 demonstrations and limitations.

# 0.20.2 — Cinematic windows and camera tracks (experimental)

Use engine 0.20.2 on both server and clients with RimuLib 1.3.0 and optional VFX Sample 1.20.2.
The network version changes. Update both ends together.

- Keep window backgrounds active when all objects leave the view. Detached immersion suppresses vanilla clouds locally.
- Project opt-in planar portals in the world. The sample gate stays fixed when walking around it.
- Raise sample scenes above loaded terrain. Try `/vfxsample space domain` for free look within 64 blocks and `/vfxsample space stop` to release it.
- Animate path time independently of position keys. Layer position and angle tracks over shot targeting. Try `space approach` and `space station`.

See docs/systems/CINEMATICS.md for limits and examples.
# 0.20.0 — Native scene and grade pilots (experimental)

The two client switches are independent and off by default. Use `-Dcalamidade.nativeCamera=true`
for scene tracks and `-Dcalamidade.nativePost=true` for isolated screen-space impact grades.
Streaks retain the compatibility shader because their procedural noise differs.
Legacy films, mixed passes, depth effects and history retain the compatibility driver.
See docs/RIMULIB.md for limits and tests.

Use server and clients on the same version. Pair with sample 1.20.0. RimuLib 1.3.0 remains required.

# 0.19.4 — Sparse frame stability (experimental)

Sample both edges between rig captures, with up to eight steps per frame. Check the original jump before
subdivision. Evaluate fixed procedural blades across phase boundaries and respect clear markers.
Test the beam, light and trail overlap in one client frame within the authored interval.

Use server and clients on the same version. Pair with sample 1.19.4. RimuLib 1.3.0 remains required.

# 0.19.3 — Infrastructure hardening (experimental)

- Keep a queued film until first playback. Add a WorldForge binary fixture with an optional test-only version pin.

Use server and clients on the same version. Pair with sample 1.19.3. RimuLib 1.3.0 remains required.
Enforce the driver boundary, common-side isolation, channel directions and protocol version in checkBudget.

# 0.19.2 — Camera and post interfaces (experimental)

Use server and clients on the same version. Pair with sample 1.19.2. RimuLib 1.3.0 remains required.
Keep the RimuLib film player, addon hooks, uniform semantics and pass order. No renderer replacement.

# 0.19.1 — Ability and menu adapters (experimental)

Use server and clients on the same version. Pair with sample 1.19.1. RimuLib 1.3.0 remains required.
Keep Focus, addon cards, independent demo keys, server targeting, power and cooldowns behind the existing provider.

# 0.19.0 — Native networking (experimental)

Use server and clients on the same version. Install sample 1.19.0 with engine 0.19.0.
NeoForge now negotiates all eleven required channels. Upgrade every peer together.
RimuLib 1.3.0 remains required for skills, camera and post. No API baseline published.

# 0.18.0 — Unified release candidate (unpublished)

Includes the experimental 0.15–0.17.3 line. Use **server and clients on the same version**.
Upgrade engine and sample together (1.18.0). Keep RimuLib installed. Rebuild exact-version addon manifests.
The cost report adds nearest-rank p99. Release gates and compatibility are tracked in [validation](VALIDACAO.md).

# 0.17.3 — Stability (experimental)

Use **server and clients on the same version**. `end_effect_v2` adds an explicit cause. Upgrade all peers
together. No API signature change. The old implicit release shake at 58% of every addon timeline was unintended.
Only built-ins retain the automatic impulse. Explicit post shake, films, distortion, flash policy and budgets remain.
The server classifies completion, stop, anchor loss and range exit. The client waits for that decision or a live list.
Locked and solid masks fail closed. Chunk load and unload request a bounded recapture. See [validation](VALIDACAO.md).

# 0.17.2 - Consolidation & Repository Health (experimental)

Engine **0.17.2**, VFX Sample **1.17.2** (no code change in the sample; version aligned with the engine). An
infrastructure and documentation update: **no rendering, network, gameplay or public API change**, no new channel
(run the same engine version on the server and every client, as for every 0.15+ build). The only resource change is a
comment in `calamidade_emission.glsl`. Validation: [VALIDACAO.md](VALIDACAO.md).

- **Documentation by system:** sixteen canonical chapters in [docs/systems/](README.md#systems) consolidate the
  version-oriented chapters verbatim (old file names are redirect pages); index in [docs/README.md](README.md);
  decision guide [docs/ai/DECISION-GUIDE.md](ai/DECISION-GUIDE.md); [REPO_MAP.md](REPO_MAP.md),
  [LIMITATIONS.md](LIMITATIONS.md), [RIMULIB.md](RIMULIB.md) (dependency boundaries and migration plan) and
  [RELEASING.md](RELEASING.md); `MUDANCAS.md` became this file; the SA Series study moved to `docs/archive/`;
  `docs/MANUAL-GERAL.md` is no longer tracked (`python3 scripts/gerar_manual.py` writes it to `build/docs/`).
- **AI context:** `AGENTS.md`, `CLAUDE.md` and the `calamidade-efeitos` skill reorganised for progressive disclosure;
  per-system agent notes moved into each system chapter. Mandatory initial context (`AGENTS.md` + `CLAUDE.md`)
  85.9 KB → 14.4 KB (−83 %); with the skill loaded 141.7 KB → 24.1 KB (−83 %).
- **Repository hygiene:** generated JARs are no longer tracked (`dist/` is local build output; the experimental JARs
  of 0.15.0–0.17.1 stay reachable at their commit, listed below); the unrelated `task-observer.skill` was removed;
  `.gitignore` audited; remote branch inventory with a safe cleanup list in [BRANCHES.md](BRANCHES.md) (nothing
  deleted).
- **Consumer template:** `examples/consumidor` and the dependency guide moved to the published 0.14.0 (from PR #6).
- **Build checks:** `checkDocLinks` (every relative Markdown link and anchor resolves), `checkShaderCopies` /
  `syncShaderCopies` (one canonical `shaders/include/calamidade_emission.glsl`, the RimuLib `shaders/fx/` copy
  generated from it), `checkApiCompat` now also against the published **0.14.0** baseline (from PR #6, regenerated
  from the v0.14.0 release JAR: identical).
- **Release infrastructure:** CI workflow with build artifacts and SHA-256 sums on every push; the release workflow
  publishes releases or pre-releases only from an explicitly authorised, already existing `v*` tag; draft notes for the
  0.15.0+ line in `.github/release-notes/v0.17.2.md`. Nothing was tagged or published.
- **Roadmap** restructured (status, pending approvals, known bugs, validation, deferred features, future architecture)
  with the 0.17.3, 0.18.0, 0.19.x and 0.20.x milestones.

# 0.17.1 - Synthetic Space & Cinematics (experimental)

Engine **0.17.1**, VFX Sample **1.17.1**. **No network channel added or changed** (run the same engine version on the
server and every client). Public API: additive only. Chapter: [docs/CINEMATIC-0.17.1.md](systems/CINEMATICS.md#part-1--synthetic-space--cinematics-0171-experimental).

- **Cinematic scenes** (`api.v1`):
  - `CinematicScene`: up to 32 objects, `ANCHORED` or `DETACHED`, `blocksPerUnit`, `origin`, `worldRange`, scene
    light and ambient.
  - `CinematicObject`: `model`, `image` (pictures, flipbooks, analytic bodies), `impostor` and `empty`. Objects take
    a position or `fromSky`, an orientation, spin, size and opacity, facing (`FIXED`, `PATH`, `CAMERA`, `TARGET`), a
    parent and socket, an orbit, a `CinematicPath`, `replaces`, and tracks.
  - `CinematicWindow`: full immersion or a portal disc.
  - Hosted by `Effects.cinematic`.
  - `Point.cinematic(object[, bone])` gives beams, lights and particles a world point.
- **Scene camera** (`CinematicCamera`): fixed, path, orbit and follow shots aimed at objects, sockets, points, angles
  or forward, with FOV and roll tracks, tick or phase windows, and eased blends. Played by RimuLib through the
  existing film adapter (no second camera system). The camera is restored on stop, natural end, death, logout and
  dimension change. The audience is the caster or everyone.
- **Rendering**: `client/CinematicFrame` inside the sky objects frame.
  - Four explicit coordinate spaces, with shell space and depth clusters for exact perspective at any scale.
  - Frustum culling, then per-profile caps, then sky, near-world or window stages.
  - Models, sprites and bodies reuse `SkyModels` and `SkySprites` and their caps.
  - Near-world stage at `AFTER_BLOCK_ENTITIES` with the world's depth; window stage at `AFTER_TRIPWIRE_BLOCKS`
    with the new core shader `cinematic_window`.
  - No framebuffer, entity, dimension or packet; nothing runs without a scene.
- **Celestial refinements**:
  - View-aware model candidate selection.
  - Fewer per-frame allocations in the sky image pipeline.
  - `Celestial.Solid.Builder.pole` for independent body orientation.
  - `SkyProfile.StateBuilder.timeline(timeline, period)` for timeline-controlled profile states.
  - `SkyAnchor.object(id)` light from impostors, models and scene objects, so a replaced sun or moon can take its
    light from them.
- **Budgets**: scenes 1 / 2 / 3 / 4 and objects per scene 12 / 24 / 32 / 32 (LOW..ULTRA). F7 shows a "Cinematic"
  line.
- **VFX Sample 1.17.1**: the Synthetic Space Laboratory, `/vfxsample space orbit|approach|station|creature|portal|
  battle|hero|stress <n> [models|bodies|mixed]|list|stop|reset` (also `/vfxsample celestial space ...`). It reuses
  the 0.17.0 models and the 0.16.9 bodies.
- **Tests**: `testCinematic` (198 pure checks, in `checkBudget`) and `testSpaceGame` (client, in game: 64 checks
  passed, software rendering).
- **Experimental JARs** (no release; pinned to `c16ebb0`): [calamidade_awakening-0.17.1.jar](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c16ebb0854fa9cb72f799ed0e5839dbbaf0f60ac/dist/calamidade_awakening-0.17.1.jar), [vfx-sample-1.17.1.jar](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c16ebb0854fa9cb72f799ed0e5839dbbaf0f60ac/dist/vfx-sample-1.17.1.jar); SHA-256 in `dist/SHA256SUMS.txt`.

# 0.17.0 - Sky Objects & Blockbench Integration (experimental)

Engine **0.17.0**, VFX Sample **1.17.0**. **No network channel added or changed** (run the same engine version on the
server and every client). Public API: additive only. Chapter: [docs/MODELS-0.17.0.md](systems/MODELS.md#part-1--sky-objects--blockbench-integration-0170-experimental).

- **`Model`** (`api.v1`): a Blockbench / GeckoLib-style asset: `.geo.json` (Bedrock geometry 1.8–1.21: bones, pivots,
  rotations, box and per-face UV, mirror, inflate, rotated cubes, planes, locators) + optional `.animation.json`
  (clips, loop modes, linear / catmull-rom / step keyframes; Molang counts as 0) + materials (`Model.Material`: emissive
  maps, `OPAQUE` / `CUTOUT` / `TRANSLUCENT`, lit or unlit, tint, emission, opacity, per bone). GeckoLib not required.
- **`SkyModel`**: a model as a sky object: direction, angular size, orientation, spin, facing `VIEWER` / `WORLD` /
  `PATH`, motion and anchors, animations (`Model.Animation`: play, loop, once, hold, speed, offset, weight, timeline
  time and weight), lighting (`SUN`, `light(SkyAnchor)`, `light(az, el)`, `unlit()`), the usual sky-object reactions,
  priority, LOD (`lod`) with an impostor or image `fallback`, tracks. Hosts: `Effects.models` (≤ 4 per effect),
  `SkyProfile.StateBuilder.models`.
- **Sockets**: `SkyAnchor.socket(id, bone)` attaches followers to a bone or locator; `Point.skySocket(model, bone,
  distance)` gives other effects a camera-relative point.
- **Rendering**: `client/SkyModels` in the sky objects frame (async parse and bake, budgeted mesh uploads, GPU skinning
  from one data texture, per-model depth slices in the main depth buffer cleared before and after, a depth pre-pass while
  fading, translucent after opaque, coverage layer). Core shader `sky_model`. No framebuffer, pass, entity or packet.
- **Budgets**: per profile instances 2 / 6 / 12 / 24, quads 2 048 / 12 000 / 32 000 / 65 536, bones 64 / 256 / 768 /
  1 536, draws 8 / 24 / 48 / 96; tiers FULL / REDUCED / FALLBACK / HIDDEN with hysteresis. F7: "Sky models" and "Model
  cost" lines.
- **VFX Sample 1.17.0**: Model Laboratory, `/vfxsample models satellite|station|planet|animated|creature|portal|
  lighting|lod|hero|stress <n>|list|stop|reset` (also `/vfxsample celestial models ...`), six original models generated
  by `scripts/make_model_lab_assets.py`.
- **Tests**: `testModels` (pure, in `checkBudget`), `testModelsGame` (client, in game: 71 checks passed, software rendering).
- **Experimental JARs** (no release; pinned to `fb29a07`): [calamidade_awakening-0.17.0.jar](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/fb29a075cf24f9086a0339c0df523e788752a51c/dist/calamidade_awakening-0.17.0.jar), [vfx-sample-1.17.0.jar](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/fb29a075cf24f9086a0339c0df523e788752a51c/dist/vfx-sample-1.17.0.jar); SHA-256 in `dist/SHA256SUMS.txt`.

# VFX Sample 1.16.7 - Celestial Laboratory consolidation

Sample-only change on engine **0.16.9** (no engine, API or network change). `/vfxsample celestial` is the one canonical
tree for every sky-body demo, organized by functionality: `overrides`, `textured`, `motion`, `analytic`, `eclipse`,
`examples`, `models` (reserved for model-backed sky objects), plus `stress <n>`, `list [category]`, `stop`, `reset`.
One catalog and one lifecycle (`CelestialLab.add`, shared start/release/stop/reset); `CosmosLab` now only defines the
analytic effects. No demo removed (texture-sheet and analytic phases, and the two eclipses, cover different
capabilities). Compatibility aliases: the flat 1.15.x paths (`celestial hide_sun`, `celestial orbits fast`, `celestial
example boss`, ...) and the 1.16.6 `/vfxsample cosmos ...` tree. Tests: `testCosmosGame` uses the canonical paths and
checks that 72 canonical, legacy and cosmos paths parse; `testCelestial` still drives the flat paths.

# 0.16.9 - Advanced Celestial Rendering (experimental)

Engine **0.16.9**, VFX Sample **1.16.6**, on top of `31fa567` (0.16.8). **No network channel added or changed** (run
the same engine version on the server and every client; effect definitions must match). Public API: additive only.
Chapter: [docs/CELESTIAL-0.16.9.md](systems/CELESTIAL.md#part-2--advanced-celestial-rendering-0169-experimental).

- **`Celestial.Solid`**: analytic solid sky bodies: `sphere()`, `cube()`, `ellipsoid(polar)`, with `tilt`, `rotation`,
  `spin`, pixel-art (`pixels`, `toon`) or smooth styles. Hosted by `SkyImage.body(...)` / `SkyImage.Builder.solid(...)`
  (any number of bodies with motion and anchors) and `Celestial.Builder.solid(...)` (sun and moon replacements).
- **Light**: from a `SkyAnchor` (sun, moon or another object: phases from geometry), a fixed direction, the lunar
  calendar (`moonPhaseLight`) or the body itself (`selfLit`); `proximity` for a nearby star; terminator softness,
  ambient color, limb darkening, toon ramps, terminator tint, light color and intensity; timeline tracks for the light
  direction and the layers.
- **Surfaces and layers**: `TEXTURE` (host texture as a map), `TERRAIN`, `ROCK`, `BANDS` (storms), `STAR`
  (granulation, spots); rotating clouds, emissive regions (cities on the night side, lava, fissures, energy),
  atmospheric rim and halo with forward scattering, analytic rings with shadows both ways, stellar prominences,
  pulsation; coronas through the host's `Emission`.
- **Rendering and budgets**: shared GLSL include `calamidade_solid.glsl` used by `sky_sprite` and `celestial`; 20 texels
  in the existing rows; no pass, packet, world light or extra draw call. LOD by apparent size (levels 0..3), priority
  admission with per-profile caps (bodies with detail 6/12/24/32, max level 1/2/3/3, octaves 1/2/3/4, detailed
  coverage), demotion instead of removal. No existing budget raised. F7 sky page "Solids" line.
- **VFX Sample 1.16.6**: Cosmos Laboratory, `/vfxsample cosmos phases|pixel|planet|gasgiant|star|rings|eclipse|system|
  hero|stress <n>|list|stop`; no texture shipped.
- **Tests**: `testSolids` (pure, in `build`), `scripts/solid_preview.cjs` (WebGL: shader link, GLSL vs Java silhouette
  probes, contact sheet `docs/celestial-previews/sheet.png`), `xvfb-run -a ./gradlew testCosmosGame` (in game,
  including a bounded profile comparison).

# 0.16.8 - Particle Engine (experimental)

Engine **0.16.8**, VFX Sample **1.16.5**, on top of `196fd0b` (0.16.7 with the decal receiver fix). **No network
channel added or changed** (run the same engine version on the server and every client; effect definitions must match).
Public API: additive only. Chapter: [docs/PARTICLES-0.16.8.md](systems/PARTICLES.md#part-1--particle-engine-0168-experimental).

- **`ParticleEmitter`** + `Effects.particles(id, ...)` (up to 8 per effect): native, opt-in particles for effects.
  Origins `at(Point)`, `between(a, b)`, `along(beam)` (beam registered on the same effect; validated); shapes point,
  sphere, hemisphere, disc, ring, box, cone, segment, beam, `surfaceOnly()`. Continuous `rate`, bursts on ticks and
  markers, `window`, `startAt`, `stopAt`, `emitPhase`, `Param` tracks (RATE, SPEED, SIZE, ALPHA, INTENSITY, WEIGHT),
  per-emitter `maxParticles`, `seed`.
- **Motion**: speed, direction, spread, radial, inherited anchor velocity, gravity, drag, acceleration in closed form
  (analytic path: nothing integrated per frame, exact at any frame rate); turbulence, attraction/repulsion, orbit and
  bounded BOUNCE/SETTLE collision on the integrated path (≤ 5 sub-steps per frame, collision checks capped per
  profile); WORLD or EMITTER space.
- **Look**: size, color (1..8 stops) and opacity over life, rotation and spin, camera/velocity/flat/oriented facing with
  velocity stretch, textures and sprite sheets (LIFETIME, LOOP, RANDOM), pixelated, lit by world light, alpha/additive/
  premultiplied; advanced looks through a radial `Primitive` with `Emission` and `EnergyMaterial` (one emission row per
  emitter; new row flag `FLAG_PARTICLE`).
- **Determinism**: per-particle variation from a counter hash of (instance seed, emitter, seed, index); exact
  constant-rate schedule; late joiners reconstruct the analytic population.
- **Life cycle**: emission is timeline-driven; stopping emission never removes particles; every instance end applies
  the emitter's explicit `Cancel` policy (`DRAIN` default with `aftermath` ≤ 200 ticks, or `CLEAR`), never guessed
  from timing; level change, disconnect, resource reload and the trails option clear everything.
- **Rendering and budgets**: pooled structure-of-arrays per emitter, meshed into the trail lane's vertex buffer after
  trails and primitives (same shader, textures, bloom), runs merged by state. Own caps per profile (`ParticleBudget`:
  drawn 2 000/6 000/12 000/20 000, resident 4 000/12 000/24 000/40 000, runs 4/6/8/12, coverage, emitters, collisions,
  looks); priority and HERO first, distance density, uniform decimation. No existing budget raised. F7 Trails page
  "Particles" lines. Vanilla's `ParticleEngine` is not touched.
- **VFX Sample 1.16.5**: Particle Laboratory, `/vfxsample particle basic|emitters|sparks|smoke|embers|energy|collision|
  terrain|hero|compare native|vanilla <250|1000|5000|10000>|stress <n>|stop`, original textures
  (`scripts/make_particle_lab_textures.py`).
- **Tests**: `testParticles` (pure, in `build`), `xvfb-run -a ./gradlew testParticlesGame` (in game, including the
  vanilla-versus-native comparison).
- **Process**: permanent overlap-audit rule (AGENTS.md rule 13 and the project skill).

# 0.16.7 - Decal & Surface FX (experimental)

Engine **0.16.7**, VFX Sample **1.16.4**, on top of `0b1cfcf` (0.16.6). **No network channel added or changed** (run the
same engine version on the server and every client; effect definitions must match). Public API: additive only
(`checkApiCompat` green). Chapter: [docs/DECALS-0.16.7.md](systems/DECALS.md#part-1--decal--surface-fx-0167-experimental).

- **`Decal`** + `Effects.decals(id, ...)` (up to 8 per effect): temporary surface effects projected onto the world.
  Factories `ground`, `wall`, `ceiling`, `at` (yaw/pitch orientation) and `span` (between two points); world-space
  anchors through `Point` (moving anchors, rig sockets, `Point.terrainFront`); size, projection depth, normal filter,
  edge softness, round or rectangular footprint, roll and spin.
- **Look**: procedural `SCORCH`, `CRACKS`, `RUNES`, `FROST`, `SLASH`, `RING`, `CONTAMINATION`, `SOLID` patterns or an
  addon `TEXTURE` (shared cookie atlas; sprite sheets, UV scale and scroll, pixelated); alpha, multiply and additive
  blends; color and color ramps; glow with `Emission` and `EnergyMaterial`; RADIAL, LINEAR and ANGULAR reveal with a
  glowing front; per-decal distance fade.
- **Lifetime**: own clock (marker or tick), lifetime, fade in/out, cooling toward a cool color, persistence after the
  instance (client-side aftermath, at most 96 per client, evicted by tier then age), cancellation on stop unless
  `keepOnCancel`, explicit removal (`SurfaceDecals.clear`, `/calamidade_client decals clear`), cleanup on chunk unload,
  dimension change, disconnect and resource reload. Timeline tracks for size, alpha, intensity, rotation, reveal,
  offsets, color, weight and UV offsets.
- **Rendering**: composed in the existing terrain surface pass (no new pass; paid from the ENGINE pool when no terrain
  zone is drawn; no pass at all when nothing is visible); one RGBA32F row texture; frustum, distance and fog culling;
  caps per profile (16/32/48/64 decals, 3/4/6/8 overlapping per pixel, 2/3/4/4 noise octaves); HERO admission first.
  No existing budget raised. F7 page 3 "Surface" line; `/calamidade_client decals list`.
- **Natural materials**: decals never change blocks or create lights; the Terrain Laboratory `crater`, `trench` and
  `shockwave` now carry scorch, cracks and cooling as decals, with short crack-free terrain heat (no doubling);
  `meteor` and `hero` unchanged.
- **VFX Sample 1.16.4**: Surface FX Laboratory, `/vfxsample surface scorch|slash|runes|frost|cracks|projection|
  shockwave|aftermath|hero|stress <n>|stop`, original textures (`scripts/make_surface_textures.py`).
- **Receiver fix (surface-locked decals)**: decals no longer behave like world-space projectors. New
  `Decal.Receivers` (`SURFACE_LOCKED`, the default, and `PROJECTED`), `Decal.Builder.receivers`, `receiveEntities` and
  `acquireExposed`. A surface-locked decal is bound to the block surfaces present when it activates (a bounded
  receiver mask captured once per decal, updated only by client block changes through a read-only
  `LevelRenderer.blockChanged` mixin): mobs and blocks placed later occlude it without receiving it, removing such a
  block reveals it, a destroyed or replaced receiver is invalidated, and with `acquireExposed()` a live decal adopts
  the original surfaces a destruction front exposes. `PROJECTED` keeps dynamic projection, with entities on or off.
  Decal rows grow to 18 texels; masks share one RGBA32F texture (at most 4 MiB, freed when no masked decal remains).
  VFX Sample: crater, trench, shockwave and aftermath decals acquire; the `projection` wall sigil is `PROJECTED`.
- **Tests**: `testDecals` (`DecalCheck`, also in `checkBudget`); `testSurfaceGame` (Surface FX Laboratory in game).
- **Roadmap**: Decal & Surface FX done (awaiting manual approval); next Particle Engine, Sky Objects & Cinematics (not
  started); Shooting Star recommendations kept.

# 0.16.6 - Advanced Terrain (experimental)

Engine **0.16.6**, VFX Sample **1.16.3**, on top of `9005d25` (0.16.5). **Network: new channel `terrain_progress_v1`**
(job clock corrections of progressive terrain edits, sent only on state changes); run the same engine version on the
server and every client (a 0.16.5 client draws the front on the uncorrected schedule). Public API: additive only
(`checkApiCompat` green; `Point.Source.TERRAIN_FRONT` appended last). Chapter: [docs/TERRAIN-0.16.6.md](systems/TERRAIN.md#part-2--advanced-terrain-0166-experimental).

- **Planner fast path**: sections classified EMPTY / FULL / PARTIAL from conservative bounds; only partial sections are
  scanned; entry-for-entry equal to the dense planner (`TerrainPlanner.planReference`, 232 cases). `MAX_CELLS` limits
  scanned cells, so large sparse shapes are planned. Measured: rotated trench 8.9 vs 75.7 ms, crater r64 103.7 vs
  203.6 ms (worker thread).
- **`TerrainProgression`** + `TerrainEdit.Builder.progressive`: radial, inward, forward/backward, descent/ascent and
  axis fronts; duration and easing or a timeline track; delay; FINISH or HALT when the instance ends; visual front
  band. Plans are scheduled in whole-block waves on the worker (`TerrainSchedule`), committed by a job clock with
  backpressure, the world border rechecked at each write.
- **`TerrainJobs`**: progress (state, planned, visited, written, waves, clock, lag), pause, resume, cancel (before the
  commit: nothing changes; during it: halts, the written part is recorded for undo exactly).
- **Server**: bounded chunk tickets on already-loaded chunks (`terrainChunkTickets`, default 256), overlap queue with
  protection revalidation, `/calamidade terrain stats` (plan, guard, commit, worst tick, MSPT, light checks, packets,
  tickets, memory estimate, queue depth).
- **Client**: per-pixel front mask, leading glow band and delayed cooling in the terrain pass, front lights,
  `Point.terrainFront(edit, up)`; `TerrainPalette.molten()` and `vitrified()`.
- **Natural destruction**: the Terrain Laboratory's ordinary strikes (crater, trench, shockwave, excavate, colossal,
  stress, hero lance) no longer call `.burn(...)`, so surrounding ice, snow, sand or grass stay natural; temporary heat,
  cracks and glow remain. `meteor` (`burnt`) and the hero impact (`molten`) keep their palettes as explicit
  transformations. `TerrainPalette` is unchanged. Guide: docs/TERRAIN-0.16.6.md section 4.1.
- **VFX Sample 1.16.3**: Terrain Laboratory, `/vfxsample terrain crater|trench|shockwave|meteor|excavate|hero|colossal|
  stress <n>|pause|resume|cancel|progress|stop|undo|stats`.
- **Tests**: `testTerrain` (`AdvancedTerrainCheck`, also in `checkBudget`); `testeJogo` gains progressive terrain
  scenarios and runs the Terrain Lab when the vfx-sample is in `-PtesteMods` (106/106).
- **Roadmap**: Advanced Terrain done; next Decal API, Particle Engine, Sky Objects & Cinematics; Shooting Star
  recommendations kept; image-textured beams and selective bloom on beams recorded as deferred refinements.

# 0.16.5 - Advanced Beam & Trail (experimental)

Engine **0.16.5**, VFX Sample **1.16.2**, on top of `8adc6f6` (0.16.4). **No network channel added or changed** (run the
same engine version on the server and every client; effect definitions must match). Public API: additive only
(`checkApiCompat` green; `Beam.Param` constants appended after `TO_Z`). Chapter: [docs/BEAM-0.16.5.md](systems/BEAMS.md#part-2--advanced-beam--trail-0165-experimental).

- **`BeamPath`** + `Beam.Builder.path`: straight, segmented (`through`), spline (`spline`, centripetal Catmull-Rom) and
  bowed (`arc`) paths through dynamic `Point`s (anchors, casters, aim, rig sockets, resolved every frame); helix,
  oscillation, jitter (rerolled), width taper; secondary strands and branches (inheriting colors, emission, material).
- **`Beam`**: endpoint flares (`startFlare`, `endFlare`, `Beam.Flare` with rays, spin, sharpness; the end flare is the
  moving head), end caps (`Cap.ROUND/FLAT/POINTED`), retraction (`retract`, `Param.RETRACT`), new tracks `PATH_AMOUNT`,
  `FLARE_START`, `FLARE_END`, `BRANCH_GROWTH`, `STRAND_SPREAD`. Classic beams keep their exact 0.16.4 rows and shader
  branch (pixel-identical in the WebGL preview).
- **Rendering**: path rows are bounded polylines (≤ 32 points) in a second data texture of the same single `beams`
  pass, behind a conservative bounding sphere; minimum normalized distance (no doubled joints); full-path arc-length
  coordinates for emission gradient, pulses and material. Adaptive tessellation (curvature, helix, waves, jitter,
  projected size, profile caps 12/20/28/32), per-frame point budget 160/640/1536/2560 with proportional scaling, and
  secondaries admitted after all primaries (LOW: no branches, ≤ 1 strand; BALANCED: half) — HERO first throughout.
- **Light**: `Light.Builder.pieces(n)` splits `Light.along` into up to 8 segment lights over the drawn span of a path.
- **Trail**: `crossSection(CROSS|TRIPLE)`, `strands(...)`/`strandWidth`, distance caps `caps(head, tail)`, `ribbons()`;
  extras budgeted (LOW none, BALANCED cross-section + 2 strands). Defaults unchanged.
- **F7**: "Beam paths" line on page 1.
- **VFX Sample 1.16.2**: Advanced Beam & Trail Laboratory, `/vfxsample beam laser|curve|whip|branch|slash|orbital|hero|
  stress <n>|stop`.
- **Tests and tools**: `testBeams` (`AdvancedBeamCheck`, in `checkBudget`), `testBeamsGame` (one client launch),
  `scripts/previa_passes.cjs feixes_caminho[_dia]` (path rows in the real shader; second data texture support).
- **Roadmap**: the Shooting Star capability objective and its future rendering recommendations (advanced celestial
  rendering, synthetic cinematic environments, shaderpack-compatible rendering) restored in `docs/ROADMAP.md` as future
  work.

# 0.16.4 - Material & Emission (experimental)

Engine **0.16.4**, VFX Sample **1.16.1**, on top of `ea1344f` (0.16.3, manually approved by the maintainer). **No network
channel added or changed** (run the same engine version on the server and every client; effect definitions must match).
Public API: additive only (`ApiCompat` against 0.16.3 green). Chapter: [docs/MATERIAL-0.16.4.md](systems/MATERIALS_EMISSION.md#part-2--material--emission--0164-experimental).

- **`EnergyMaterial`**: procedural energy materials attached with `Emission.Builder.material` — up to two layers of
  NOISE, PLASMA, FILAMENTS, STREAKS, CELLS, RAYS, RINGS, PULSE, RUNES or TEXTURE (the host's own texture), each scaled,
  scrolled, evolving and applied to the core, halo, body, rim or glow by MULTIPLY or ADD; warp, profile distortion, hot
  color, flicker; Timeline tracks for every amount. Trails, primitives (planar and polar) and beams. Starting points
  `plasma()`, `electric()`, `corona()`, `runic()`. Pure mirror `EnergyMaterialMath`.
- **Emission**: `rim`, `heat` (white-hot core center, colored edge), `textureDetail` (mask after the tone); Params
  `RIM_INTENSITY`, `HEAT`. The selective bloom is composed with the screen function instead of an add (no clipping of
  bright cores).
- **`Primitive`** + `Effects.primitives`: billboards, streaks, planes, discs, rings, tapered columns and a layered flare
  helper, anchored to Points, textured, animated, emissive, with materials and bloom, drawn by the trail lane in the same
  batches and rows (own cap 48/128/256/384, culling, HERO first). F7 page 4 counters.
- **Light**: `sourceRadius` (near-field response of large emitters) and `highlight` (Blinn-Phong on depth normals);
  Params `SOURCE_RADIUS`, `HIGHLIGHT`. Lights without them keep their exact path.
- **Timeline**: `oscillator(...)` tracks (SINE, TRIANGLE, SAW, SQUARE, PULSE, NOISE, FLICKER, optional scale track) to
  drive emission, materials, lights, beams, distortion and impact grades in exact step.
- **VFX Sample 1.16.1**: Material & Emission Laboratory, `/vfxsample material materials|plasma|electric|corona|geometry|
  lighting|hero|stress <n>|stop`.
- **Tests and tools**: `testMaterials` (`MaterialCheck`, in `checkBudget`), `materialPreviewData` +
  `scripts/material_preview.cjs` (WebGL compile checks, GLSL/Java probes, real-shader previews).
- **Integration (Gradle)**: delivered as an offline `javac` build; integrated on `ea1344f` as delivered (patches 0001–0004,
  tree identical) and rebuilt with the official Gradle pipeline (`build`, `checkShaders` with glslangValidator against
  RimuLib 1.3.0's `common.glsl`, `checkApiCompat`, `testMaterials`, `dist`, sample build). One correction: trails and
  primitives now share the lane's segment budget through a priority-ordered admission (HERO first, then nearest), so
  primitives sorted with the covering states can no longer spend the segments planned for HERO additive trails
  (`PrimitiveMesher.quads`, `TrailFrame.build`). New in-game check `testMaterialsGame` (68 checks).

# 0.16.3 - Impact & Distortion (experimental)

- Restores the RimuLib final screen compositor, isolated history, explicit bloom-only activation and existing accessibility behavior; selective trail emission remains separate.
- Adds Effects.impactFrames, Effects.distortions, configurable ImpactFrame, Distortion, ScreenRegion and equivalent additive client post submissions.
- One optional native pass with bounded, HERO-first admission and depth-aware world regions. New F7 counters.
- VFX Sample 1.16.0 adds the Impact & Distortion Laboratory and stress/stop commands. No new network channel. See [IMPACT-0.16.3.md](systems/IMPACT_DISTORTION.md#part-1--impact--distortion--0163-experimental) for signatures, verification and limitations.

# Mudanças

**Status (English): last published release 0.14.0 (v0.14.0); 0.16.2 experimental (Sky Engine visual refinement, see the first entry) on top of 0.16.1 experimental (emissive rendering hotfix part A, celestial overrides part B) on top of 0.16.0 experimental (Combat VFX phase 1, trails) and the unpublished 0.15.0 stabilization, see the first entries. Estado: 0.15.0 experimental (Light Engine) no branch `claude/great-pascal-pq0xtj`, não publicada; 0.14.0 candidata ao release, não publicada (seção abaixo). Último release publicado: 0.13.0 (release v0.13.0, tag no commit `2c90f60`). Release anterior: 0.12.0 compilada (motor; vfx-sample 1.9.0), coberta pelos testes de build (`checkBudget` com `SkyCheck`, `WorldEventCheck`, `WorldEventSyncCheck` e `SkyProfileCheck`; 173 casos GLSL), pela prévia fora do jogo (`node scripts/previa_passes.cjs ceu`) e pelos testes em jogo `./gradlew testeJogo` (eventos globais e céu por dimensão no servidor dedicado, com reinício) e `xvfb-run ./gradlew testeCeu` (cliente). Pendentes: GPU física, dois jogadores em dimensões diferentes vendo o mesmo eclipse.** Veja docs/VALIDACAO.md e o roteiro em docs/TESTE-REAL.md (parte 10).

# 0.16.2 hotfix B — unified celestial motion and anchoring (experimental, not published)

Same engine version (0.16.2), VFX Sample **1.15.4**, on top of `e143887`. **No network channel added or changed.** Public
API: additive only (`checkApiCompat` green). Chapter: `docs/SKY-0.16.2.md`, section 9.

- **`SkyMotion`** (FIXED, CELESTIAL, ORBIT, FOLLOW, SATELLITE) and **`SkyAnchor`** (sun, moon, object id). Shared by
  `SkyImage`, `SkyImpostor`, `StarField` (constellations included) and `Nebula` through `id(String)` and
  `motion(SkyMotion)`; `effectiveMotion()` reports the legacy FIXED/CELESTIAL behavior of objects without one.
- One orbit formula: `SkyMotionMath.orbitPoint`, also used by the `Celestial` custom orbits (`CelestialMath.onOrbit`).
- The hierarchy is resolved once per frame, only when a motion is active: parents before children, memoized (rings
  share the planet's calculation), same source first, at most 4 links, cycles and missing parents falling back to
  HIDE or FIXED, order-independent. Inherited position always, rotation by default, visibility on request. Satellites
  pass behind an object parent on the far half of an inclined circle.
- The sun and moon as parents are the bodies as drawn (the dominant replacement's own orbit or fixed spot, or vanilla).
- VFX Sample 1.15.4: `/vfxsample celestial orbits [normal|fast|faster]` (1×, 20×, 200×); test dimension state
  `/vfxsample sky orbits` (compiled example `OrbitalProfile`); recipe 26 synced. The Celestial Garden is unchanged.
- Tests: `SkyMotionCheck` in `checkBudget`; `testCelestial` gains the orbit scenario and the profile check.

# 0.16.2 — Sky Engine visual refinement (experimental, not published)

Branch `claude/elegant-davinci-pe8a54`, on top of 0.16.1 part B (`508f068`); engine **0.16.2**, VFX Sample **1.15.3**.
**No network channel added or changed** (still run the same engine version on the server and every client). Public
API: additive only (`checkApiCompat` green). Chapter: `docs/SKY-0.16.2.md`.

- **Causes found and fixed:** painted (non pixel-art) round textures were drawn nearest with hard alpha edges
  (staircase silhouettes when enlarged); replacements were drawn at the vanilla stage,
  under the vanilla stars and the engine's star fields (stars through bodies, even with `Blend.ALPHA`); the default
  additive blend made bright bodies read as glowing overlays.
- **Celestial:** explicit `filter(SkyImage.Filter)` (PIXEL, the vanilla nearest look, stays the default; SMOOTH for
  painted textures); `surface(0..1)`
  (coverage independent from light; ALPHA = 1) with `Param.SURFACE`; bodies with a surface are drawn **among the sky
  objects** at `order(int)` (default `DEFAULT_SOLID_ORDER` 250), so they hide the vanilla stars and the star fields;
  `stage()` keeps the 0.16.1 stage; `silhouette(SkySilhouette.DISC)`; `State.surface()` with the 0.16.1 constructor kept.
- **New `SkySilhouette`** (TEXTURE, DISC): analytic outline antialiased to one screen pixel at any size.
- **SkyImage bodies:** `emission(Emission)` (core, halo, rim, gradient, mask, backdrop, tracks), `disc`, `silhouette`,
  `surface`, `spin` and `drift` on the image clock, `extent()`. The sprite data row grows to 16 texels.
- **Square stars:** `StarField.Builder.square(true)`, flat squares like the vanilla stars.
- **Nebula arcs:** `Nebula.arc(az, el, radius, halfWidth)`, `Shape.ARC`, `spectrum(int...)`, `wisps(float)`: rainbow-like
  arcs, planetary halos, luminous ribbons, on the existing band mesh and shader.
- **Visual change to note:** a `Blend.ALPHA` replacement is now drawn after the vanilla stars and star fields (it hides
  them); `stage()` keeps the 0.16.1 look. Filtering defaults are unchanged.
- **VFX Sample 1.15.3:** `/vfxsample celestial garden` (Celestial Garden: a Vanilla++ sky — square pixel sun, moon,
  planets and stars with Botania-inspired halos, colors, arcs and motion; original textures from
  `scripts/make_garden_textures.py`) and `/vfxsample celestial luminosity` (a round painted moon six ways). A
  demonstration, not a required style.
- **Tests:** `CelestialCheck` covers the new API (defaults, ranges, order, SURFACE track, image extent, arcs);
  `testCelestial` gains the garden scenario (ordered draw counter, solid vs additive star occlusion, captures). Harness
  fix: the celestial test's common effects moved to `CelestialCommon`, because `CelestialScript`'s client types made
  the dedicated server of `testGame` fail to load the test mod since 0.16.1 part B.

# 0.16.1 — celestial overrides, hotfix part B (experimental, not published)

Branch `claude/elegant-davinci-pe8a54`, on top of part A (`b499446`); engine version unchanged (0.16.1), VFX Sample
**1.15.2**. **No network channel added or changed** (still run the same engine version on the server and every
client). Public API: additive only (`checkApiCompat` green). Chapter: `docs/CELESTIAL-0.16.1.md`.

- **Celestial API:** `Celestial` (modes VANILLA / HIDDEN / REPLACE per body; PNG textures from addon namespaces;
  angular size and aspect; tint, opacity, intensity; roll and spin; vertical animated sheets with blending; vanilla,
  custom great-circle or fixed orbits; rain response; vanilla phases, custom phase sheets or a static moon; ADDITIVE or
  ALPHA blend; Emission core, halo, radial gradient, white-hot and backdrop; priority; timeline tracks and phase),
  `Effects.celestial(id, Celestial...)`, `SkyProfile.StateBuilder.celestial(...)` and `SkyProfile.State.celestial()`.
- **Original rendering stage:** the engine's first mixin, `LevelRendererCelestialMixin` (client, optional,
  `require = 0`), wraps only the vanilla sun and moon draws of `LevelRenderer.renderSky` (`BufferUploader.drawWithShader`
  ordinals 1 and 2, javap): the vanilla quad is drawn with its alpha scaled by the vanilla share or skipped, and the
  replacements are drawn right after it with the new core shader `celestial`. The sky gradient, sunrise, stars,
  clouds, weather and fog are untouched. Fallbacks: engine-owned sky (`vanillaSky(false)`) and a degraded path when
  another mod removes the wrapped calls (replacements after the sky, old subtraction); nothing where another renderer
  owns the sky or the sky is blocked.
- **Hiding moved to the draw:** sky layers that hide the vanilla body and the profile's `vanillaSun(false)` /
  `vanillaMoon(false)` are applied at the vanilla draw; the sky pass no longer subtracts a body (and is no longer queued
  just for that). Contracts of `.vanillaSun(false)`, `.vanillaMoon(false)` and `.vanillaSky(false)` unchanged.
- **Precedence:** priority, then global events > HERO effects > effects > dimension profile, then the newest; overrides
  are layered by weight (`CelestialMath`), at most 2 replacements drawn per body; smooth fades with the existing
  envelopes, phases, tracks and profile transitions; no duplicate bodies.
- **Composition:** eclipses obscure a replaced sun (no sun of their own) and darken a replaced moon; layers anchored on a
  replaced body follow it; backgrounds with `vanillaSunMoon(true)` redraw the replacements and never a hidden vanilla
  body; a layer that paints its own body on the anchor hides the replacement.
- **Safe fallbacks:** a missing texture falls back to the vanilla body with one warning; an exception in the stage
  disables the overrides for the session.
- **F7 sky page:** `Sun and moon` line (shares and who drew). `ClientHooks.celestialCounters()`, `celestialVanilla()`,
  `celestialAtStage()`, `celestialSummary()` for tests.
- **VFX Sample 1.15.2:** Celestial Laboratory `/vfxsample celestial <demo>` (vanilla, hide_sun, hide_moon, hide_both,
  replace_sun, replace_moon, big, phases, animated, orbit, emissive, transition, eclipse, backdrop, dramatic,
  example sun|boss, stop, reset, list), original textures (`scripts/make_celestial_textures.py`), compiled examples
  `ReplacedSun`, `BossNight`, `ProfileBodies`; test dimension states `celestial` and `celestial_void`. Recipe 30.
- **Tests:** `CelestialCheck` in `checkBudget`; in-game `testCelestial` (one client launch, pixel probes and stage
  counters). Records in `docs/VALIDACAO.md`.

# 0.16.1 — emissive rendering hotfix, part A (experimental, not published)

Branch `claude/elegant-davinci-pe8a54`, on top of 0.16.0 (`ca499e3`); VFX Sample 1.15.1. **No network channel added or
changed** (still run the same engine version on the server and every client). Public API: additive only
(`checkApiCompat` green). Chapter: `docs/EMISSION-0.16.1.md`.

- **Emission API:** `Emission` (core color, intensity, width and falloff; inner and outer halo colors, intensity,
  spread and falloff; body intensity; `along`, `across`, `offset`, multi-stop `gradient`; `whiteHot`; `backdrop`;
  `bloom`; texture `Mask` ALPHA / LUMINANCE / CHANNELS; timeline tracks), `Emission.none/neon/plasma` starting points;
  `Trail.Builder.emission`, `Beam.Builder.emission`, `Light.Builder.emission`. Linear-light composition, hue-preserving
  tone with a Reinhard shoulder, explicit white-hot. Without an emission every effect keeps its exact previous path.
- **Trails:** UV2 vertex attribute (emission row and age; `TrailBudget.VERTEX_BYTES` 28 → 32), per-trail emission rows
  in a data texture (`TrailEmission`, constant tables cached), halo geometry in the same quad (bounds and culling include
  it; sweeps widen past the tip only), emissive trails on the premultiplied blend (alpha 0 = additive, `backdrop`
  darkens), covering ink and smoke bodies keep covering with glowing rims.
- **Selective bloom (trails):** `EmissionGlow`: one RGBA16F glow buffer sharing the frame depth, 13-tap downsample chain,
  one B-spline composite per frame; LOW none, BALANCED 4 levels, HIGH 5, ULTRA 6; nothing allocated before use,
  released after 600 idle frames, on reload and logout. Not an HDR pipeline.
- **Beams and lights:** emissive branches in `beams.fsh` (core, colored body, halo past the halo width, longitudinal tint,
  backdrop, linear composition) and `lights.fsh` (profile across the projection, EMISSIVE toned per light before the
  cookie coverage, OVERRIDE toned target). Light, beam and trail budgets unchanged.
- **Shared GLSL:** `calamidade_emission.glsl` (identical copies in `shaders/include` and `shaders/fx`, checked by the
  build), mirrored by `EmissionMath`.
- **F7 page 4:** emissive, blooming, glow draw calls, composites, glow buffer. `ClientHooks.trailCounters()` gains
  indices 18..22.
- **Tests:** `EmissionCheck` in `checkBudget` (new task `testEmission`); `testTrailsGame` case `emission` (captures at
  night and day, counters, night-sky pixel probe, profiles, occlusion, stress); `scripts/emission_preview.cjs`
  (WebGL before/after of the real trail and bloom shaders); `previa_passes.cjs` scenes `emissao_feixes` and
  `emissao_cookie`.
- **VFX Sample 1.15.1:** Emission Laboratory `/vfxsample emission …` (three identical copies per demo), compiled examples
  `NeonTrail`, `EmissiveBeam`, `NeonCookie`, original mask texture (`scripts/make_emission_textures.py`).
- **Fixed during validation:** the bloom composite sampled the block atlas (`drawWithShader` resets `Sampler0..11`);
  emissive lights read the light color as linear and toned before attenuation; the exponential tone shoulder flattened
  bright beams; symmetric sweep halos folded at the hilt.

# 0.16.0 — Combat VFX phase 1: Trail & Ribbon API (experimental, not published)

Branch `claude/elegant-davinci-pe8a54`, based on the 0.15.0 stabilization (`da968eb`); VFX Sample 1.15.0. **No network
channel added or changed** (still run the same engine version on the server and every client). Public API: additive
only (`checkApiCompat` green). Chapter: `docs/TRAILS-0.16.md`.

- **Trail API:** `Effects.trails(id, Trail...)`; `Trail.motion` (one point), `Trail.sweep` (two points or rig sockets:
  the real swept surface), `Trail.blade` (procedural blade in sync with the Timeline), `Trail.path` and
  `Trail.through` (procedural ribbons), `Trail.Paths`, `Trail.Curve`; width, taper, pivot, gradients, edge colors,
  color ramp, alpha curves, intensity, edge softness, PNG textures with stretch/repeat/head-anchored mapping, UV scale,
  offset and scroll, vertical sprite sheets; `ALPHA`, `ADDITIVE`, `PREMULTIPLIED`; depth respected (`throughWalls`
  opt-in); `emitPhase`, `EMIT`, `clearAt`, `onStop`, tracks for width, alpha, intensity, color, span, UV, frame, head
  offset and weight; priorities reuse `Light.Priority`.
- **Engine:** pure `TrailHistory`, `TrailMesher`, `TrailBudget`; client `TrailFrame` (own lane, culling by trail
  bounds, end classification without a new packet, one dynamic buffer, one draw call per texture/blend run) and core
  shader `trail` (fog, softness, intensity, three blends). F7 page 4. Client options `quality.trails` and
  `quality.trailDetail`.
- **Budgets:** LOW 64 trails / 2 500 segments / 16 draws, BALANCED 128 / 6 000 / 32, HIGH 192 / 12 000 / 48,
  ULTRA 256 / 18 000 / 64; simplification before removal, hysteresis, CPU governor. Light budgets unchanged.
- **Build:** `checkShaders` resolves the game's own `#moj_import <file.glsl>` from the build's resources (never copied
  into the repository); `checkRecipes` also verifies the examples embedded in `docs/TRAILS-0.16.md`. New tasks
  `testTrails` (pure) and `testTrailsGame` (in game).
- **VFX Sample 1.15.0:** Trail Laboratory (`/vfxsample trail …`) with a real captured armor stand arm rig, original
  generated textures (`scripts/make_trail_textures.py`) and six compiled usage examples.

# 0.15.0 stabilization — light culling fix, test fixture, version records (experimental, not published)

Stabilization of the five Light Engine phases; no new feature, engine still 0.15.0, VFX Sample 1.14.2. No network
channel, registry, config file or persistent identifier changed; public API unchanged except a Javadoc correction
(`checkApiCompat` green).

- **Light culling (fix):** lights are culled by their bounding sphere against the camera planes of this frame
  (`LightBudget.sphereVisible`) instead of the cube around the sphere against the vanilla frustum, which kept large
  projectors just behind the camera. This was the default `testLight` failure since phase 3 (runes depth 9 → 14 exposed
  it); analysis in `docs/LUZ-0.15.md`, "Stabilization". New geometric checks in `checkFrustum`.
- **`testOrphans` fixture (fix):** a Sentinel killed by the previous case stays attached while its death phase plays;
  the case "owner ended" could pick it instead of the boss just summoned (timing-dependent; it failed 3 of 3 runs here
  with the 1.14.2 sample). The fixture now skips dying bosses. `Bosses.Handle.alive()` Javadoc corrected: it stays true
  during the death phase until the entity is removed (behavior unchanged).
- **Budgets unchanged:** LOW 32/24, BALANCED 80/60, HIGH 176/132, ULTRA 192/192.
- **Docs:** README and AGENTS.md now state the published 0.14.0 release vs. the unpublished 0.15.0 branch; English-first
  policy made explicit in AGENTS.md, CLAUDE.md and the project skill (no retroactive translation).

# 0.15.0 phase 5 — final quality tuning, English standardization, rebranding preparation (experimental, not published)

English is the canonical language of this changelog from this entry on; the older entries below stay in Portuguese until
they are converted. No network channel, no public API removal (`checkApiCompat` green), engine still 0.15.0.

- **Light budgets:** LOW 32 lights / 24 cookies, BALANCED 80 / 60, HIGH 176 / 132, ULTRA 192 / 192 (phase 4: 24/16,
  64/48, 128/96, 192/128). Safety maximum unchanged (192 lights, 192 cookies); lights and cookies configured
  independently; other budgets unchanged. Requested defaults after manual RTX 4060 testing, **not** validated
  performance targets (formal GPU benchmarks pending).
- **Config migration 4:** caps still equal to a phase 4 (or older) default move to the phase 5 default once; customized
  values stay. Restore defaults, the Atlas and F7 use the new values.
- **Coverage investigation:** `ScenarioCheck` reproduces `/vfxsample coverage arena|combat|mixed`; combat and mixed kept
  fewer lights on LOW because of the scene's priority mix (all DECORATIVE besides the CRITICAL reticles), screen
  concentration (the density admission never raises the busiest tile) and the 16-cookie LOW cap. CRITICAL handling was
  correct and is unchanged. Details: `docs/LUZ-0.15.md`, "Phase 5".
- **"Reduced Visual Quality" notice** when LOW is selected (F8, Atlas) or AUTO enters LOW: chat message, no pause or
  confirmation, no repeat while LOW stays active, 1 min cooldown for manual selections, 10 min plus 30 s re-arm for
  AUTO; client option `quality.lowQualityWarning`. `LowQualityNotice`, `NoticeCheck`.
- **English first:** remaining Portuguese engine strings translated (instance listings, world-event status, boss tags,
  the cost-measure report, a log warning); `/calamidade terrain undo last` (legacy `último`/`ultimo` kept); English
  Gradle task aliases (`testGame`, `testClient`, `testMeasure`, `testAtlas`, `testSky`, `testBackdrop`, `testStars`,
  `testImages`, `testBoss`, `testOrphans`, `testLight`, `checkSkyReference`, `checkBackdropComposition`,
  `checkObjectComposition`) depending on the Portuguese tasks, which keep working; `scripts/novo_efeito.py` generates
  English code and commands (`/<ns> effect <name>`; old flags still accepted). AGENTS.md, CLAUDE.md, the project skill,
  README, ROADMAP, `docs/ai` indexes in English; new `docs/COMMANDS.md`.
- **Rebranding preparation:** `docs/REBRANDING.md` (presentation vs technical identity, safe rename procedure,
  consequences, migration requirements, checklist); `CalamidadeAwakening.NAME` centralizes the display name in Java. No
  identifier changed.
- **Example 1.14.1:** English canonical commands (`light`, `coverage`, `recipe`, `boss`, `event`, `sky`, `dimension`,
  `zombie`, `beacon`, recipe and demo names, `release`, `stop`, `compare`, `stress`, `load`, `same`, `varied`, `mixed`,
  `spread`, `overlapping`, `combat`, `cinematic`, `grid`, `ring`, `clustered`); the Portuguese names are deprecated
  aliases sharing the same Brigadier nodes (`Cmd`); messages and demo descriptions translatable in English. Effect IDs
  unchanged.
- **Known:** the default-mode `testLight` culling check ("a light outside the frustum is discarded before the cap")
  fails identically on the phase 4 commit; it predates phase 5 and is recorded in `docs/VALIDACAO.md`.

# 0.15.0 — Light Engine (experimental; branch `claude/great-pascal-pq0xtj`, não publicada)

**Servidor e clientes precisam estar na mesma versão:** a 0.15.0 cria o canal `live_v1` (lista periódica das instâncias de cada jogador). A API só cresceu (`checkApiCompat` verde): addons da 0.14 carregam sem recompilar. Não substitui a 0.14.0 estável.

- **Light Cookies** (`Light.Cookie`): qualquer PNG de um pacote de recursos molda a luz de um holofote, projetor ou disco; `MASK` (luminância de `rgb·a`) ou `COLOR` (`rgb·a` por canal), `CLAMP`/`REPEAT`, escala, giro e deslocamento, folhas animadas (relógio ou trilha `FRAME`, quadros misturados), filtro suave com mipmaps por célula ou `pixelated`, fallback `AVERAGE`/`NONE`. Capítulo: `docs/LUZ-0.15.md`.
- **Novas formas:** `Light.spot` (holofote: `direction`, `toward(Point)`, `angle`, `softness`, `roll`) e `Light.projector` (raios paralelos, `largura × altura`, profundidade `radius`). Disco com cookie.
- **Cor e composição:** `colorRamp` + trilha `COLOR`, `distanceGradient` (2 a 4 cores), curvas `POWER`/`SMOOTH`/`INVERSE_SQUARE`/`CONSTANT`, composição `ADD`/`SOFT`/`SUBTRACT`; trilhas `YAW`, `PITCH`, `ROLL`, `ANGLE`, `SOFTNESS`, `SIZE_X/Y`, `COOKIE_*`, `FRAME`, `COLOR`.
- **Desempenho:** continua um passe de luzes por quadro; as formas da 0.9 seguem o mesmo caminho do shader (prévia idêntica pixel a pixel); atlas único de cookies (2048², 9 níveis, ~21,4 MB) criado só no primeiro cookie e solto sem uso, na recarga e ao sair; leitura e mipmaps numa thread de trabalho, 1 envio por quadro; 2/8/16 cookies amostrados por quadro (LOW/BALANCED/HIGH e ULTRA; fase 3: 16/48/96/128); culling conservador por esfera contra frustum e névoa antes do teto. F7: luzes pedidas, descartadas, cookies, fallbacks, atlas e uploads.
- **Ciclo de vida das instâncias:** fonte, âncora e **dono** separados; o controlador de chefe solta todas as sustentadas que possuía quando acaba (mesmo sem handle); vigia de órfãs; `enter()` não sobrescreve handle segurado; reconciliação do cliente pelo `live_v1` (fim perdido some em até 5 s). Eventos `Scope.AREA` aparecem em `/calamidade world list`. Comandos novos `/calamidade fx list|orphans|stop|release|stopall`. A reprodução do relato do eclipse e as causas encontradas estão em `docs/LUZ-0.15.md#o-caso-do-eclipse-da-014`.
- **Fase 2 (composição avançada e nitidez):** `Blend.EMISSIVE` (luz independente da cor da superfície, transição gradual por `BLEND_STRENGTH`, núcleo branco) e `Blend.OVERRIDE` (substitui a cor dentro da máscara, força 0..1, combinação independente da ordem); `surfaceDetail`, `contrast` (curva que preserva 0 e 1); `Cookie.filter(SMOOTH|SHARP|PIXELATED)`, `sharpness`, `lodBias`; `Cookie.resolution(HIGH|ULTRA)` num atlas grande sob demanda (LOW 512, BALANCED 1024, HIGH/ULTRA 2048; envio em fatias de 4 MB; versão de 512 como fallback). Correção: imagens fora de potência de 2 são reamostradas na carga (o ladrilho escurecia nos mipmaps). Formas da 0.9 e cookies da fase 1 idênticos pixel a pixel na prévia. Dez demos novas no laboratório (`/vfxsample luz modos|forcas|filtros|resolucoes|neon|dia|transicao|superficies|sobrepostas|ataque`).
- **Fase 3 (orçamento adaptativo de luzes):** tetos separados e configuráveis de luzes e cookies por perfil, 24/64/128/192 luzes e 16/48/96/128 cookies (antes 8/32/64/64 e 2/8/16/16; cookies nunca acima das luzes; propostos, a medir na RTX 4060); config antiga preservada (só um `lights` ainda no padrão antigo vai ao padrão novo, uma vez); `Light.MAX_PER_EFFECT` 32 (antes 8); `Light.Priority` (`DECORATIVE`, `NORMAL`, `IMPORTANT`, `CRITICAL`, opt-in; NORMAL de efeito HERO = IMPORTANT) com seleção por prioridade e contribuição na tela, com histerese; culling de luzes sem contribuição visível; **tiles de tela** no passe de luzes (máscaras 16 × 9 calculadas na CPU, o pixel pula as luzes fora do seu tile; laço da fase 2 abaixo de 17 luzes); **resolução efetiva adaptativa** dos cookies (atlas em quadtree 512/256/128; sob pressão a imagem desce com histerese e troca atômica, imagem nova entra reduzida em vez de cair no fallback; versão grande só quando a luz cobre mais de 512 px na tela; envios dentro de 4 MB por quadro); folhas animadas de luzes comuns leem um quadro só sob pressão por pixel. F7: limites, motivos de perda de qualidade, distribuição de resoluções, pressão e uploads, luzes por tile. Comandos `/vfxsample luz carga <16..192> <mesmo|varios|mista> [espalhado|sobreposto]`, `/vfxsample luz adaptativa`, `/calamidade_client lighttiles on|off`. Correção: o despejo de imagens do atlas cheio modificava o mapa durante a iteração (`ConcurrentModificationException`, só sob pressão do atlas). `testeLuz -Pluz.modo=fase3`; cenários `f3_*` no benchmark com `-Pluz.perfis=...,ULTRA`. Capítulo: `docs/LUZ-0.15.md`, "Fase 3".
- **Fase 4 (coverage first: integridade visual dos perfis):** a qualidade decide a fidelidade, não a existência dos efeitos. Causa encontrada: com 192 luzes em 12 instâncias, o teto de **efeitos desenhados** (3/8/16/32, e 1 no config do teste real) cortava instâncias inteiras **antes** do passe de luzes, que só lia as instâncias desenhadas (as 16 "pedidas" do F7 eram as de uma instância); o passe de luzes ainda disputava a vaga comum com feixes (LOW: 1), e a seleção acima do teto concentrava as luzes perto da câmera. Correção: **faixa de luz desacoplada** (instâncias elegíveis fora do teto, ou com a caixa da instância fora da tela, entregam só as luzes; volume, feixes, malhas e passes de addon continuam no teto), **passe de luzes do motor** (`Pool.ENGINE`, fora do orçamento de passes de addon), **seleção espalhada** por células de 8 blocos do mundo (com histerese; CRITICAL nunca trocada), **admissão por densidade de tile** acima do teto (teto/3 luzes e teto/4 cookies por tile, até 192; o pior caso por pixel não sobe), cookies `Fallback.NONE` primeiro dentro da prioridade, teto de CPU de 768 luzes resolvidas. **Migração 3 da config:** todo limite igual a um padrão anterior do perfil (inclusive BALANCED 6 desenhados e 24 luzes dos perfis provisórios da 0.11.2) vai ao padrão atual uma vez; valores escolhidos ficam. **Restaurar padrões** por perfil: Atlas (ajuste fino) ou `/calamidade_client quality defaults <perfil|all>`. **AUTO com alívio**: antes de baixar o perfil, desliga a densidade e a mistura de quadros de folhas comuns (`RELIEF`/`RESTORE`, com bloqueio de 60 s). **F7 em páginas** (geral, cobertura e luzes, céu e terreno), linhas que quebram na largura da tela; página 2 explica instâncias residentes/elegíveis/desenhadas/só luz/excluídas, luzes declaradas por grupo, candidatas, motivo de cada perda, cookies pelo orçamento e pela densidade, distribuição por células e limites `CUSTOM`. Config `quality.coverage` (padrão ligado; desligado = fase 3) e `/calamidade_client coverage on|off`. Resolução reduzida do passe avaliada e não implementada (a RimuLib 1.3.0 não tem alvo nem resolução por passe). Sem API pública nova, sem canal de rede novo. `CoverageCheck` (puro), `testeLuz -Pluz.modo=fase4`, cenários `f4_*` no benchmark. Capítulo: `docs/LUZ-0.15.md`, "Fase 4".
- **Exemplo 1.14.0** (fase 4): laboratório de integridade visual `/vfxsample cobertura arena|combate|mista|cinema|estresse <32..192> <grade|anel|aglomerado>|parar` (`LaboratorioCobertura`, receita 28).
- **Exemplo 1.13.0** (fase 3): demos `runas_atenuacao`, `runas_modos`, `runas_relevo`, `prioridade`, comandos `carga` e `adaptativa`, 32 PNGs de estresse (`scripts/gerar_cookies_exemplo.py --carga`); `runas` com profundidade 14 (a 9 a runa sumia três blocos abaixo do chão: é a atenuação POWER por `z / profundidade`, cuja semântica não mudou).
- **Exemplo 1.12.0** (`[0.15.0,0.16.0)`): receita 28, o laboratório de luz (`/vfxsample luz ...`), com dez demos e PNGs próprios (`scripts/gerar_cookies_exemplo.py`).
- **Testes:** `LightCheck` (cookies, folhas, rampas, orientação, atlas), `testeOrfaos`, `testeLuz` (funcional, capturas e benchmark contra a 0.14.0 no mesmo ambiente); cenas `cookie_*`, `holofote`, `curvas`, `gradiente`, `subtrair_dia` no `previa_passes.cjs`.
- **Adiado:** cookies em luz pontual (cubemap) e em segmento; sombras reais; materiais PBR; projeção com oclusão. Medido só por software (Mesa llvmpipe); nenhuma medição em GPU física.

# 0.14.0 — Custom Sky (candidata ao release; não publicada)

**Integrada sobre a 0.13.0** (branch `claude/integracao-0.13-0.14-u8nraa`: merge de `main` em `claude/ceu-personalizado`): traz a Boss Engine da 0.13 inteira (Boss API, BossBar, Rig Anchors, `boss_v1`) e a Custom Sky Engine. **Rede igual à da 0.13.0** (nenhum canal novo; os perfis de céu continuam em `sky_profile_v1`), mas servidor e clientes devem usar a mesma versão do motor, como sempre. A API pública só cresceu: `checkApiCompat` confere as bases 0.12.0 e 0.13.0 inteiras; addons da 0.12 e da 0.13 carregam sem mudança. Os sete fenômenos procedurais da 0.12 não mudaram e nada novo aparece sem um addon pedir. Capítulo: docs/CEU-PERSONALIZADO.md.

- **Backdrop** (`Backdrop`, `Effects.backdrop`, `SkyProfile.StateBuilder.backdrop`): fundo de céu por cubemap 3 × 2, panorama equirretangular ou gradiente, com opacidade, rotação, giro, tinta, trilhas `OPACITY` e `ROTATION`; desenhado em `AFTER_SKY` sem passe de pós, composto com Atmosphere, eclipse, lente e o sol e a lua do jogo (`vanillaSunMoon`), névoa do horizonte casada (`matchFog`); crossfade entre estados de perfil.
- **Estrelas, constelações e nebulosas** (`StarField`, `Nebula`, `SkyBlend`, `SkyDarkening`, `Effects.stars`, `Effects.nebulae`): campo procedural por semente e catálogo manual com linhas de constelação, nebulosas procedurais; composição por objeto `NORMAL`, `LUMINOUS` e `COVER` e camada de cobertura lida pelos passes `sky` e `atmosphere`; teto de estrelas por perfil de qualidade, uma chamada de desenho por campo.
- **Imagens, flipbooks e impostors** (`SkyImage`, `SkyImpostor`, `Effects.images`, `Effects.impostors`, `SkyProfile.StateBuilder.images/impostors`): qualquer PNG como billboard no céu; folhas de quadros com `LOOP`, `ONCE`, `PING_PONG` e `TRACK` no relógio da instância ou do mundo; `flashing(true)` congela no quadro seguro com "ocultar clarões"; objetos 3D pré-renderizados por vistas, com LOD; `layer(FRONT)` composto no fim do passe `sky`. Cache único `SkyTextures` (carga assíncrona, mipmaps por quadro, orçamento de memória e de envios por perfil, liberação na recarga); ferramenta `scripts/gerar_impostor.cjs`.
- **Config de cliente `customSkies`** (padrão ligado): desligada, nenhum fundo, estrela, nebulosa ou imagem de addon é desenhado. Cegueira e céu bloqueado também os escondem.
- **F7:** linhas de fundos, objetos do céu e sprites (texturas, memória, envios, recursos inválidos).
- **Exemplo 1.11.0** (`[0.14.0,0.15.0)`): só o intervalo do motor mudou (receitas 1 a 27, com o Sentinela da 0.13); ainda **sem** receita de céu personalizado (os exemplos estão no Javadoc, no capítulo e no mod de teste).
- **Testes:** `checkApiCompat` (bases 0.12.0 e 0.13.0), `checkCeuReferencia` (47 cenas), checks puros de `BackdropMath`, `SkyObjectsMath` e `SkySpriteMath` no `checkBudget`; `testeBackdrop`, `testeEstrelas` e `testeImagens` novos no cliente.
- **Não entrou na 0.14.0** (planejado no ROADMAP, adiado): perfis de céu em JSON de datapack, camadas desenhadas de noite sobre o sol, nuvens próprias, nebulosas e fundos por PNG animado (além dos flipbooks de `SkyImage`), domo procedural de Backdrop.
- **Não testado** (nenhuma compatibilidade afirmada): GPU física (tudo foi medido por software, Mesa llvmpipe), dois jogadores reais num servidor dedicado, shaderpacks (Iris/Oculus) e renderizadores alternativos (Sodium/Embeddium), um mod real com GeckoLib.

# 0.13.0 — Bosses

**Branch `claude/bosses-0.13`, baseado no 0.12.0 e sem a 0.14 (Custom Sky Engine).** O JAR é `0.13.0` estável (o aviso de build de desenvolvimento saiu no commit de preparação do release). **Servidor e clientes precisam estar na mesma versão:** a 0.13.0 cria o canal `boss_v1` (estado da barra do chefe). A API pública só cresceu (nenhum membro da 0.12.0 removido ou alterado: referência da API gerada do JAR sem remoções): addons da 0.12 carregam sem mudança. Capítulo: docs/BOSSES-0.13.md.

- **Boss API** (`Boss`, `Bosses`): um chefe é um **controlador** preso a uma `LivingEntity` do addon (que continua dona de IA, atributos, movimento, modelo, spawn e loot); o motor nunca cria chefes, barras ou eventos sozinho, só `Bosses.attach`. Fases com efeitos de entrada e saída, `sustain` solto ao sair, ações periódicas, evento global por fase (`AREA`, `DIMENSION`, `SERVER`), `invulnerable()` opcional, `onEnter`/`onExit`/`onHurt`; transições por `afterTicks`, `healthBelow`, `healthAbove`, `signal`, `hurt`, `death` e `when` (predicado em intervalo), na ordem declarada, **no máximo uma por tick**, com permanência mínima (`minDwell`, 20) e sequências pela Timeline que travam a máquina até acabar (só a morte quebra). Estado salvo na entidade (fase, **tempo decorrido na fase**, golpes, sequência pendente) e retomado ao carregar; chefe com id desconhecido é descartado com aviso. Três falhas seguidas de callback do addon desligam o controlador com erro no log. `/calamidade boss list|phase|signal|detach` (operadores).
- **`maxPerBoss`** (config SERVER, padrão 8, 1..32): `EffectSource.boss(entidade)` marca inícios do controlador; vale só com controlador anexado e confirmado pelo servidor, na **mesma contagem e recarga** da entidade (a marca não cria identidade nova), dentro do total de 64 e da reserva de jogadores. `bossMaxActive` (16).
- **BossBar:** barra vanilla (`ServerBossEvent`, pacotes do jogo só quando muda; progresso a cada 0,5%) mais estilos de cliente (`BossBars.style`); estilo do motor `calamidade_awakening:segmented` com marcas nos limiares de vida, fantasma do dano, clarão na troca de fase e nome da fase. Quem vê: mesma dimensão e alcance (16..256, padrão 64), revisto a cada 10 ticks (entrada tardia, troca de dimensão, logout). Config de cliente `bossBar`: escala 0,5..2, alto contraste, rótulos, **forçar barras vanilla**.
- **Rig Anchors:** `RigAnchors.define` (anchors estáticos no corpo ou na cabeça, valem nos dois lados), `Point.socket`/`socketAim` (feixes e luzes saindo da boca ou dos olhos), `Effects.anchorSocket` (a instância inteira segue o anchor), `AnchorCapture` no cliente (pose do osso ou da parte capturada no render do addon, providers, extrapolação de 10 ticks fora da tela, plano B estático e olhos). Conferido com javap: a RimuLib monta os passes no fim de `LevelRenderer.renderLevel`, depois das entidades, então a pose capturada vale no mesmo quadro. **Anchors do cliente são só visuais**; o servidor usa `RigAnchors.approximate`. Sem dependência de GeckoLib.
- **F7:** linha de chefes (barras, personalizadas e anchors capturados, carregados, por provider e estáticos).
- **Exemplo 1.10.0** (`[0.13.0,0.14.0)`): receita 27, o **Sentinela do Eclipse** (`/vfxsample chefe`): golem de ferro vanilla com três fases, barra segmentada, olhos capturados por uma `RenderLayer`, feixe com dano calculado no servidor, rugido (sequência) e o eclipse da receita 25 em área na fúria; cratera opcional desligada por padrão (só `carve`, raio 3, uma vez).
- **Testes:** `BossCheck` no `checkBudget` (máquina, anchors, barra, `maxPerBoss`, definições, `Point.socket`, codec do `boss_v1`); cenários de chefe no `testeJogo` (com reinício); `testeChefe` novo no cliente.
- **Revisão pré-release:** o controlador só avança (tempo da fase, regras, ações periódicas, estado salvo) quando o jogo processa a entidade; num chunk carregado só na borda da visão ou com `/tick freeze` ele espera, como descarregado (antes o tempo da fase corria com o chefe parado). Rótulo de fase e id de estilo da barra acima de 256 caracteres são recusados na definição (antes o pacote `boss_v1` falhava ao ser codificado). O workflow de release recusa uma tag diferente da versão e um JAR ainda marcado como build de desenvolvimento. Guia para addons em docs/BOSSES-0.13.md, seção 8; notas em `.github/release-notes/v0.13.0.md`.

# 0.12.0 — Sky & World Events

**Servidor e clientes precisam estar na mesma versão:** a 0.12.0 cria os canais `world_event_v1` e `world_end_v1` (eventos globais) e `sky_profile_v1` (céu por dimensão). Um cliente 0.11 num servidor 0.12 vê os efeitos comuns, mas não os eventos globais nem o céu das dimensões. A API pública só cresceu: addons da 0.11 carregam sem mudança (o exemplo 1.8.0 compila contra a 0.12.0; só o intervalo do manifesto precisa ser ampliado).

- **Sky API** (docs/CEU-0.12.md): `Sky` e `Effects.sky(id, camadas...)`, até 6 por efeito, depois da timeline. Tipos procedurais: `BLACK_HOLE` (sombra, anel de fótons, disco largo inclinado com a metade de trás dobrada por cima, céu em volta engolido e lente gravitacional que entorta o céu e o terreno distante), `PORTAL` (fissura que pisca e solta arcos, anel que abre revelando nebulosa, estrelas e uma galáxia girando), `ECLIPSE` (disco sobre o sol ou a lua, coroa, proeminências, anel de diamante, escurecimento do mundo), `RIFT`, `CELESTIAL_BODY` (fases e anéis), `AURORA` e `DISTANT_BOLTS` (raios ao longe em volta de cada jogador, determinísticos pela semente, sem rede). Âncoras por direção (azimute e elevação), ponto do mundo, ponto relativo ao centro (gira com `Placement`), sol e lua do jogo. Todos os parâmetros por trilha (`Sky.Param`).
- **Passe `sky`** do motor, primeiro do quadro, fora do orçamento de addons, só com camada ativa; 2/4/6/8 camadas por quadro (LOW/BALANCED/HIGH/ULTRA). A lente mora em `calamidade_sky.glsl` e o passe de atmosfera a repete; a atmosfera não pinta gradiente nem estrelas sobre regiões opacas. `calamidade_fx.glsl` versão 3 (`caSkyDir`, `caSkyBasis`, `caSkyLocal`, `caLensSource`, `caNoise2`, `caFbm2`, `caVanillaSky`...).
- **Sol e lua do jogo** (javap): o NeoForge 21.1 só troca o céu inteiro (`renderSky` dos efeitos da dimensão); o passe `sky` apaga o sol e a lua subtraindo a mesma textura que o jogo somou, no mesmo quadrado, quando o caminho vanilla os desenhou. Nas dimensões sem sol (Nether, End), camadas presas ao sol ficam num ponto fixo do céu.
- **Eventos globais** (`WorldEvents`): escopos `AREA`, `DIMENSION` e `SERVER`; `start(id, escopo, nível, opções)` → `Handle` com `release()` e `stop()`; o efeito usa Timeline com sustain, Sky e Atmosphere; cues na origem. Entrada tardia na fase certa (login, troca de dimensão, respawn), persistência opcional (salvo no mundo, retoma na fase), `worldEventsMax` (config SERVER, 4) com prioridades, `/calamidade world list|stop <id>|release <id>`.
- **Céu por dimensão** (`SkyProfile`, `SkyProfiles`): estados nomeados com camadas, atmosfera e sol, lua e céu do jogo visíveis ou não; `setState(server, dimensão, estado, ticks)` com transição suave, sincronizado com todos na dimensão (e com quem chega depois) e salvo no mundo. `ProfileSkyEffects` (api.v1.client) deixa o motor ser dono do céu inteiro de uma dimensão própria. Perfis em JSON de datapack ficam no ROADMAP.
- **Acessibilidade:** escurecimento e clarões seguem a intensidade dos efeitos de tela e "ocultar clarões" (regras da atmosfera); giro, lente e movimento do portal seguem "efeitos de movimento".
- **F7:** "Céu: N camadas · passe sim/não", "Eventos globais: N", "Céu da dimensão: estado"; CSV com `skyLayers` e `skyPass`.
- **Exemplo 1.9.0** (`[0.12.0,0.13.0)`): receitas 22 a 26 — `buraco_negro`, `portal_galaxia`, `lua_gigante`, o eclipse como evento global persistente (`/vfxsample evento eclipse start|release|stop`) e a dimensão `vfxsample:dimensao_teste` por datapack do próprio exemplo, com perfil de três estados (`/vfxsample ceu <estado>`, `/vfxsample dimensao`).
- **Testes:** `SkyCheck`, `WorldEventCheck`, `WorldEventSyncCheck` e `SkyProfileCheck` no `checkBudget`; 34 casos GLSL novos (173); prévia `previa_passes.cjs ceu`; `testeJogo` ganha eventos globais e perfis (com reinício); `testeCeu` novo no cliente.
- **Kit para IAs:** capítulo docs/CEU-0.12.md, receitas 22 a 26, referência da API, AGENTS.md, skill, glsl.md, TESTE-REAL.md (parte 10, casos 93 a 102) e ROADMAP (0.13 = Bosses).

# 0.11.2 — perfis medidos, qualidade automática e Atlas Estelar no mundo

**Rede igual à da 0.11.0 e 0.11.1** (nenhum canal novo). A API pública (`api.v1`) não mudou: addons da 0.11 carregam sem mudança; `post.quality()` continua devolvendo LOW, BALANCED ou HIGH (o perfil ULTRA e o perfil de teste aparecem como HIGH).

- **Medição antes de mudar.** Perfil interno de teste **UNLIMITED** só por comando (`/calamidade_client debug unlimited [desenhados passes]`, `debug off`), sem teto de desenhados. **`/calamidade_client debug measure effects|passes|all`** roda sempre a mesma sequência (6, 12, 24, 48 e 60 efeitos desenhados da mistura anel, cubo, teia e céu; 12 cubos com 1, 2, 4, 8 e 12 passes de addon), grava mediana e p95 de cada passo em `calamidade_bench/cost-*.txt` e `.csv`. **`/calamidade bench <n> mix`** e instâncias do bench que recomeçam sozinhas até `bench stop`. Resultados por software e na RTX 4060 em VALIDACAO.md: até 24 desenhados e 12 passes, nenhuma diferença num quadro de 144 Hz; com 48, o p95 sobe de 10,4 para 15,7 ms.
- **Perfis novos** (desenhados / passes comuns / passes HERO / feixes / luzes): LOW 3/1/1/16/8 (placa integrada, como antes), BALANCED 8/3/2/64/32, HIGH 16/6/3/128/64 e o novo **ULTRA** 32/12/4/128/64 (1,5 vez os vértices do HIGH). Os seis limites de cada perfil (com o de HERO desenhados) ficam no config de cliente (`[quality.low]`… `[quality.ultra]`), com máximos de segurança (64, 16, 8, 4, 128, 64; HERO nunca acima dos desenhados).
- **Qualidade automática (AUTO, padrão novo).** p95 do tempo de quadro em janelas de 2 s: desce depois de 2 janelas acima de 1,2 × o alvo (`autoTargetFps`, 60) com efeitos na tela; sobe depois de 4 janelas abaixo de 0,7 × o alvo enquanto o limite corta efeitos; 6 s sem avaliar depois de cada troca; volta ao perfil lento bloqueada por 60 s, o dobro a cada repetição; **nunca troca durante um efeito HERO**. F8: AUTO → LOW → BALANCED → HIGH → ULTRA. F7 mostra o perfil e o motivo da última troca.
- **Atlas Estelar refeito** (docs/ATLAS-0.11.2.md): placas paradas no mundo à frente de onde o jogador olhava, que continua andando e olhando em volta; posição que evita paredes; desenho e clique pelas mesmas matrizes; clique, arrasto e roda pela mira, com o dono de cada botão decidido no aperto (clicar numa placa nunca ataca, minera, coloca nem usa o que está atrás); modo cursor (Alt esquerdo), **Recall (B)**; fecha na morte, troca de dimensão, logout e a 24 blocos; estado GL devolvido. Visual de **astrolábio** (anel de latão com marcas de grau, cartões em órbita, abas no arco, constelações tracejadas, poeira estelar com paralaxe, abertura a partir das estrelas). Abas **Habilidades** (cartões e páginas de addons, conjuração pelo servidor), **Qualidade**, **Acessibilidade**, **Terreno** (só leitura, config do servidor sincronizada pelo NeoForge) e **Diagnóstico** (F7 ao vivo, gráfico, bench 6/24/60 com permissão, gravação de 8 s com mediana e p95). Substitui o `StarAtlas` sem perder função (N, botão do menu de pausa, páginas de addons).
- **Origem:** a engenharia das placas foi adaptada do menu holográfico da tecla K do RespectCraft (mesmo autor, cópia autorizada; handoffs 4.8.1, 4.8.4-A e 4.8.4-B). O código vive no Calamidade, sem importar nada do RespectCraft; o Calamidade não depende dele. Visual e abas originais.
- **Testes:** `LimitsCheck`, `AutoQualityCheck` e `HoloCheck` no `checkBudget`; testes em jogo novos `testeMedicao` e `testeAtlas`. TESTE-REAL.md partes 8 e 9.
- **Teclas novas:** B (Recall do Atlas) e Alt esquerdo segurado (cursor no Atlas), configuráveis em Controles.

# 0.11.1 — compatibilidade da Terrain API (proteção, luz, mundo)

**Rede igual à da 0.11.0** (nenhum canal novo): servidor e clientes 0.11.0 e 0.11.1 se entendem, mas as correções valem no servidor; atualize os dois. A API pública é idêntica (`javap -s` dos 2 586 membros de `api.v1` igual ao JAR do release v0.11.0): addons da 0.11.0 carregam sem mudança.

A Terrain API escreve direto nas `LevelChunkSection` e por isso pula o caminho que o jogo e outros mods usam para saber que um bloco mudou. Esta versão conferiu cada sistema afetado no código e no bytecode (`javap -c`), corrigiu o que faltava e deixou testes em jogo no repositório. Capítulo: docs/TERRENO-0.11.md, seção "Compatibilidade (0.11.1)".

- **Proteção territorial.** Depois do `TerrainEditEvent`, cada edição passa pela borda do mundo, pela proteção de spawn do servidor (a mesma conta do servidor dedicado; um operador só fica isento quando a edição é dele), pelo modo de jogo de um jogador como fonte (aventura e espectador não editam: recusa `PERMISSION`) e pelos eventos de explosão do NeoForge, com uma `Explosion` sintética nunca executada: `ExplosionEvent.Start` cancelado recusa a edição (`EXPLOSION`); posições tiradas de `ExplosionEvent.Detonate` ficam intactas. Mods de claims que protegem contra explosões (FTB Chunks e Open Parties and Claims, por exemplo) passam a valer para as crateras. Config SERVER nova: `terrainExplosionEvent` e `terrainSpawnProtection`, ligadas. Mods que regeneram explosões ou criam destroços também veem a edição como explosão (documentado; desligue a opção nesses servidores).
- **Casca externa (correção).** Os blocos logo fora da área escrita não recebiam atualização: uma cerca da borda continuava ligada à que sumiu, a água vizinha não ganhava tick. Agora, depois da última escrita do commit e do desfazer, cada vizinho de fora recebe `updateShape`, um `neighborChanged` e tick de fluido, uma vez, em lotes dentro do orçamento de blocos por tick, sem cascata pelo volume escrito.
- **Dados de block entity no cliente (correção).** O pacote de seção não leva dados de block entity: uma placa devolvida pelo desfazer (ou de uma estrutura) aparecia vazia no cliente. O fim de cada lote manda o pacote de dados de cada block entity nova, como o jogo faz.
- **Motores de luz (correção).** Com o ScalableLux o commit quebrava (`getSkyLightSources()` nulo); o escritor agora segue o ramo de luz do vanilla e confere o nulo. Um commit que falha no meio guarda o snapshot parcial para o desfazer.
- **Só chunks FULL** (conferido; o motor agora também exige o status cheio do chunk) e nada é carregado nem gerado.
- **Conferido e já certo:** luz do céu e dos blocos (servidor e cliente, de dia e de noite), mapas de altura, pontos de interesse, contadores das seções, chunk modificado e salvo (a cratera sobrevive a reiniciar o servidor).
- **Mods testados:** ScalableLux 0.3.0-alpha.0.8, C2ME 0.4.0-alpha.0.124, Sodium 0.8.13, Embeddium 1.0.15 e Distant Horizons 3.3.3 (o LOD distante se refaz quando o chunk modificado é salvo). **Moonrise 0.1.0-beta.15 não abre junto com a RimuLib 1.3.0** (conflito de mixin entre os dois, antes do Calamidade).
- **Relatório e status:** `/calamidade terrain list` mostra posições guardadas pela proteção, a casca externa e o tempo das verificações; `/calamidade status` conta as recusas novas (evento de explosão, permissão, área toda protegida).
- **Testes em jogo no repositório:** mod de teste `calamidade_teste` em `src/testeJogo` (nunca entra no JAR). `./gradlew testeJogo`: servidor dedicado sem tela, mundo plano próprio, proteção por listener, `Start` cancelado, evento desligado, borda do mundo, spawn, luz e brilho contra a mesma troca feita por `setBlock`, mapas de altura, contadores, pontos de interesse, casca externa, custo da cratera grande, chunks não FULL e reinício (segunda execução na mesma pasta). `xvfb-run ./gradlew testeCliente`: luz recalculada pelo cliente, capturas de dia e de noite, modo aventura e placa com texto depois do desfazer. `-PtesteMods=<pasta>` instala outros mods para a rodada.

# 0.11.0 — Terrain API

**Servidor e clientes precisam estar na mesma versão:** a 0.11.0 cria o canal `terrain_v1` (estado das edições de terreno). Um cliente 0.10 conectado a um servidor 0.11 vê os efeitos, mas não o calor nem os dublês; versões misturadas não são suportadas.

- **Terrain API** (docs/TERRENO-0.11.md): `Effects.terrain(id, TerrainEdit...)`, até 4 edições por efeito, cada uma comitada num marcador da Timeline (normalmente o do impact frame). **`TerrainShape`**: esfera, cratera com perfil e clearance configuráveis, trincheira (cápsula ao longo da frente, girada pela `Placement`), cilindro, união, subtração, deslocamento e borda irregular por ruído determinístico da seed da instância. **`TerrainPalette`**: blocos com pesos por faixa (fundo, parede, borda) numa casca de 1 a 4 blocos; `TerrainPalette.burnt()` só com blocos vanilla. **`TerrainEdit`**: casca, preenchimento real no centro (`Fill.solid`/`Fill.shell`), estrutura `.nbt` girada em passos de 90° pelo yaw (`structure`, `structureOffset`), dublê em queda (`StandIn.sphere`/`StandIn.structure`, com trajetória por aceleração ou trilha e fase de revelação), calor (resfriamento ou trilha, cor, fumaça, fissuras), orçamento por edição e opção explícita para trocar block entities.
- **Passo 0:** a `CarveApi` da RimuLib 1.3.0 foi conferida com `javap -c` (cortes só de coluna a partir de um chão 2D, orçamento de 30 ms compartilhado entre todos os cortes, remoção de block entities, sem desfazer nem evento) e **não** é usada. O plano é puro e roda numa thread de trabalho durante a cena, sem ler o mundo; o commit escreve direto nas `LevelChunkSection` na thread do servidor, com heightmaps, fontes de luz do céu, motor de luz (`checkBlock` só quando a luz muda), POI e salvamento como o `LevelChunk` faz, sem drops, vizinhos, forma nem física, e reenvia cada seção alterada uma vez por lote (`ClientboundSectionBlocksUpdatePacket`).
- **Segurança:** seção `terrain` da config do servidor (liga e desliga, volume máximo 150 000, 16 384 blocos por tick divididos entre as edições, dimensões permitidas, `mobGriefing` para fontes mob, block entities só com permissão, desfazer por 10 minutos e 16 snapshots, estrutura até 32 por eixo). Nunca bedrock, dureza < 0, block entities (salvo opção) nem a tag nova `calamidade_awakening:terrain_protected`. A casca veda fluidos e queima plantas; blocos de gravidade escritos sobre o ar são assentados. **`TerrainEditEvent`** cancelável (NeoForge), uma vez por edição, com a área e o volume, para mods de proteção.
- **Desfazer:** snapshot compacto por seção (IDs de estado antes e depois, ~10 bytes por bloco) e `/calamidade terrain undo [último|id]` e `/calamidade terrain list` (permissão 2); o desfazer só devolve o que ainda é da edição. `/calamidade status` ganha a linha do terreno (em escrita, desfazíveis, commits, blocos, recusas por motivo).
- **Cliente:** passe `terrain` do motor (depois do de luzes, pago antes dele): brasa, fissuras, escurecimento, fumaça, tremor de calor e faixa incandescente nas trincheiras, calculados da mesma forma analítica e seed (o cliente não recebe a lista de blocos; `calamidade_terrain.glsl` é cópia fiel de `TerrainNoise`/`TerrainShape`, com 33 casos novos no `testar_glsl.cjs`, 139 no total); luzes da Light API que esfriam; dublê esférico com aura e rastro; malha de estrutura em cache; poeira no pouso; os primeiros 1,5 s cobrem o "céu" das seções ainda sendo remontadas. Intensidade dos efeitos de tela, ocultar clarões e efeitos de movimento respeitados. F7: linhas "Terreno" e "Malhas de dublê"; CSV com `terrainZones`, `standIns`, `terrainPass`, `meshes`, `meshVertices`.
- **Testes:** `TerrainCheck` no `checkBudget` (hash fixo e conferido em Python, ruído, distâncias, volumes de esfera, cilindro, trincheira e cratera, determinismo pela seed, vedação da casca para espessuras 1 a 3, orientação da trincheira em yaw 0, 90 e −45 e com pitch, ordem estável dos lotes, paleta e pesos, preenchimento, rotação e posição de estruturas, validação e registro).
- **Exemplo 1.8.0:** receitas 18 a 21: `raio_trincheira`, `meteoro`, `cratera_simples` e `torre_caindo` (estrutura original `torre.nbt`, gerada por `scripts/gerar_torre.py`). Dependência `[0.11.0,0.12.0)`.
- **Kit para IAs:** capítulo docs/TERRENO-0.11.md, 4 receitas novas (21 no total), AGENTS.md, skill, referência da API, TESTE-REAL.md (parte 6, casos 63 a 74) e ROADMAP (0.12 = Bosses).
- **Compatibilidade.** Toda a API da 0.10 continua; `Effects.terrain` e as classes novas são adições. O código do exemplo 1.7.0 compila sem mudança contra a 0.11.0. Addons com intervalo `[0.10.0,0.11.0)` só precisam ampliá-lo.

# 0.10.0 — integração com outros mods

**Servidor e clientes precisam estar na mesma versão:** o pacote de início de efeito passou a ser `event_v2` (orientação e fonte). Um motor 0.9 não registra o canal novo, então versões misturadas não trocam efeitos (sem erro de leitura).

- **Orientação por instância** (docs/INTEGRACAO-0.10.md): `Effects.start(id, level, posição, yaw, pitch)`, `Effects.start(id, jogador, posição, yaw, pitch)`, `Effects.follow(id, entidade, offset, seguirCorpo)` e `Effects.start(id, level, Placement)`. **`Placement`**: posição ou âncora, yaw e pitch (`withOrientation`, `withYaw`, `withLookOf`, `facing`, `arrivingFrom` para a direção de um golpe), `shifted(direita, cima, frente)`, `followingBody()` (o yaw segue o corpo da âncora a cada tick no servidor e a cada quadro no cliente, interpolado como o renderizador) e `withCaster`. O referencial usa os eixos locais do Minecraft (x à esquerda, y para cima, z para a frente); pontos `Point.center`, o novo **`Point.facing(direita, cima, frente)`**, os deslocamentos de trilha de feixes e luzes e o offset da âncora giram com ele. Sem orientação, o referencial é o dos eixos do mundo: efeitos da 0.9 ficam idênticos. `Effects.Context` ganha `yaw`, `pitch`, `facing(...)` e `forward()`; `AddonLayers.Post` e `World` ganham `yaw()`, `pitch()` e `facing(...)`.
- **Fontes, limites e reserva:** toda instância tem uma **`EffectSource`** (PLAYER, ENTITY, BLOCK ou SCRIPT), escolhida pelo motor quando o código não diz (bloco vinculado, conjurador, âncora, script). Config SERVER nova (`serverconfig/calamidade_awakening-server.toml`): `maxPerPlayer` 16, `maxPerEntity` 4, `maxPerBlock` 2 e `playerReserve` 16 (vagas das 64 só para jogadores). Pedidos acima do limite são recusados sem erro (`Optional.empty()`). `Placement.withSource`, `boundTo(BlockEntity)` (a instância acaba quando o bloco é quebrado, trocado ou descarregado) e `withCooldown`.
- **Recarga por fonte:** a recarga do servidor passa a ser por fonte (jogador, entidade ou bloco) e por efeito: `Effects.cooldownReady`, `cooldownLeft`, `startCooldown`. Os cartões do Focus usam a do jogador, como antes.
- **`EffectTriggers`** (só API comum, sem GeckoLib): `item(...)` (uso, ataque, pontos EYES/CASTER/AIM/TARGET, recarga também mostrada na barra, custo de durabilidade opcional, o usuário como fonte e conjurador); `blockEntity(...)` (componente com modos PERIODIC, REDSTONE e PROXIMITY; efeitos com sustain ficam presos enquanto o gatilho está ligado e recebem release ao desligar; virado pelo `facing` do bloco); `entity(...)` (preso ao mob, virado com o corpo ou para o alvo no instante do golpe). `Handle.alive()` (método default). Guia de como ligar keyframes de animação do GeckoLib a esses disparos, com o código do GeckoLib no mod do usuário.
- **F7 e status:** linha "Fontes: N jogadores · N mobs · N blocos · N scripts"; colunas `players`, `entities`, `blocks` e `scripts` no CSV; `/calamidade status` mostra ativas por tipo de fonte, os limites e as recusas. O `/calamidade bench` usa fonte SCRIPT e, com a reserva padrão, chega a 48.
- **Consumo como biblioteca:** `docs/ai/usar-como-dependencia.md` traz um `build.gradle` que baixa o JAR do release do GitHub (e a RimuLib do CurseForge), confere o SHA-256 e usa `compileOnly` + `runtimeOnly`; o mesmo modelo é o projeto `examples/consumidor`, e o `checkRecipes` confere que a página e o projeto são iguais. O build é reproduzível: o JAR local e o do release têm o mesmo SHA-256.
- **NeoForge 21.1.265:** `-Pneoforge.version` troca a versão do build. Contra a 21.1.265 (a do RespectCraft), motor e exemplo compilam, o `checkBudget` passa e o JAR sai byte a byte igual; o roteiro em jogo rodou nela. O manifesto continua aceitando `[21.1,21.2)`.
- **Testes novos no checkBudget:** `OrientationCheck` (eixos conhecidos, igual a `Vec3.directionFromRotation`, ortonormal, ida e volta, `Placement`, `Context`), `StageEventCheck` (o pacote leva e devolve orientação e fonte), `SourceCheck` (fontes, admissão, simulação de 20000 inícios e fins, recarga por mob e por bloco), `TriggerCheck` (modos de bloco, novas tentativas espaçadas, validação dos gatilhos).
- **Exemplo 1.7.0:** receitas 14 a 17: leque orientado (`/vfxsample receita leque`), cajado (`vfxsample:cajado`), pilares de redstone e periódico (`vfxsample:pilar_redstone`, `vfxsample:pilar_periodico`) e zumbis vanilla com um ataque de feixe ao bater (`/vfxsample zumbi on|off`). Dependência `[0.10.0,0.11.0)`.
- **Kit para IAs:** capítulo docs/INTEGRACAO-0.10.md (com o Finisher Engine do RespectCraft e GeckoLib), 4 receitas novas (17 no total), modelo de dependência, AGENTS.md, skill e referência da API atualizados.
- **Compatibilidade.** Toda a API da 0.9 continua (o `Effects.Context` manteve as formas da 0.6 e da 0.9; `AddonLayers.Post` e `World` mantiveram os construtores). O código do exemplo 1.6.0 compila sem mudança contra a 0.10.0. Addons com intervalo `[0.9.0,0.10.0)` só precisam ampliá-lo. Muda o comportamento só onde há limite novo: mais de 16 instâncias vivas de um mesmo jogador, mais de 4 de um mob, mais de 2 de um bloco ou mais de 48 de fontes que não são jogadores passam a ser recusadas (configurável).

# 0.9.0 — Beam API, Light API e prioridade protagonista

- **Prioridade protagonista** (docs/PRIORIDADE-0.9.md): `Effects.Definition.withPriority(Effects.Priority.HERO)`. Instâncias HERO entram antes das NORMAL, nunca são cortadas pelo limite de efeitos desenhados (3/6/12) e são no máximo 2 por quadro, as mais próximas. Têm orçamento de passes próprio (1/2/3 em LOW/BALANCED/HIGH), separado do comum dos addons (1/2/4). Sem HERO, a seleção e o orçamento são os da 0.8 (o `PriorityCheck` compara com o algoritmo antigo). O capítulo explica para leigos a diferença entre "limite de efeitos desenhados" e "complexidade de um efeito", com os números do F7 da 0.8.0.
- **Beam** (`dev.calamidade_awakening.api.v1.Beam`, docs/FEIXES-0.9.md): feixe imutável entre dois **`Point`** (centro da instância, posição fixa, âncora ou conjurador, nos pés, nos olhos ou no bloco mirado), com largura e cor do núcleo e do halo, pulsos, ondulação, ruído e revelação progressiva; todo parâmetro numérico por trilha da Timeline. `Effects.beams(id, feixes...)`, até 16 por efeito.
- **Passe `beams`**: todos os feixes do quadro de uma vez, em espaço de tela, com distância raio-segmento, largura mínima de um pixel, núcleo branco e halo saturado, oclusão pela profundidade e fade perto da câmera. Feixes com uma ponta junto da câmera (o laser de quem atira) têm largura angular limitada; o teste em jogo achou o cone que eles formavam. Teto de 16/48/128 feixes por quadro, dos efeitos mais importantes. Halo e pulsos seguem a intensidade dos efeitos de tela.
- **Light** (`dev.calamidade_awakening.api.v1.Light`, docs/LUZ-0.9.md): luz visual pontual, de segmento, ao longo de um feixe (`Light.along`, que segue pontas, revelação e peso) e de área no chão (disco ou anel), com queda, cintilação e trilhas. `Effects.lights(id, luzes...)`, até 8 por efeito. **Não muda o nível de luz do jogo, o spawn de mobs nem o crescimento de plantas.**
- **Passe `lights`**: antes dos efeitos e da atmosfera; reconstrói a posição de cada pixel, estima a normal pela profundidade dos vizinhos (só faces voltadas para a fonte), não ilumina o céu e some com a névoa que o jogo usa no quadro. Teto de 8/24/64 luzes. A cintilação segue a intensidade dos efeitos de tela e cai para 1/4 com "ocultar clarões".
- **Orçamento dos passes do motor**: `beams` e `lights` contam como passes do efeito, uma vez por quadro: pagos pelo orçamento HERO quando um HERO desenhado os usa, senão pelo comum, antes dos cartões e de `post.pass`. Os dados vão em texturas RGBA32F (128 feixes em uniforms passariam do mínimo do OpenGL), ligadas com `Uniforms.glTexture` (conferido com `javap -c`).
- **F7**: "Protagonistas (HERO): N desenhadas · X/Y passes", "Feixes: N desenhados (máx. M) · passe HERO/comum/não" e "Luzes: …". O CSV ganha `heroes`, `heroPasses`, `beams`, `beamPass`, `lights` e `lightPass`.
- **`calamidade_fx.glsl` versão 2**: `caRaySegment`, `caBeamCore`, `caBeamHalo`, `caPulseTrain`, `caBeamTaper`, `caDepthFade`, `caNormalFromNeighbors`, `caPointLight`, `caSegmentLight`, `caGroundLight` e `caLitColor`; 106 casos no WebGL2 (`scripts/testar_glsl.cjs`).
- **`scripts/previa_passes.cjs`**: roda os passes `beams` e `lights` reais (com o `common.glsl` da RimuLib) sobre uma cena sintética com profundidade e grava PNGs. A prévia achou e corrigiu, antes do jogo, anéis falsos na ondulação de feixes vistos de frente, um halo forte demais e uma fogueira quase invisível de noite.
- **Kit para IAs**: Javadoc completo, referência gerada, AGENTS.md, skill e guia de GLSL atualizados; 6 receitas novas em `docs/ai/receitas/` (13 no total).
- **Exemplo 1.6.0**: receitas pilar, laser, teia, fogueira, onda_luz e protagonista; o Sinal de Maré ganha uma luz breve no impacto; o Núcleo do Horizonte não muda. Dependência `[0.9.0,0.10.0)`.
- **Compatibilidade.** Protocolo de rede igual ao da 0.7.0 e da 0.8.0 (event, end_effect, request_v2, release): feixes, luzes e prioridade são registrados nos dois lados e derivados do relógio da instância. `Effects.Definition` ganhou o componente `priority` e manteve o construtor da 0.8. O exemplo 1.5.0 compila sem mudança contra a 0.9.0, e as 128 referências ao motor do seu bytecode (compilado contra a 0.8.0) existem no JAR 0.9.0. Addons com intervalo `[0.8.0,0.9.0)` só precisam ampliá-lo.

# 0.8.0 — Atmosphere API e kit para IAs

- **Atmosphere** (`dev.calamidade_awakening.api.v1.Atmosphere`, docs/ATMOSFERA-0.8.md): objeto imutável, montado por builder, com céu (topo, horizonte e mistura), névoa por distância (cor, densidade, início e fim em blocos), exposição, tinta ambiente e estrelas procedurais. Todo parâmetro numérico pode vir de uma trilha da Timeline (`track(Param.FOG_DENSITY, "nevoa")`); o peso segue o envelope da instância, uma fase opcional (`weightPhase`) e uma trilha `WEIGHT`. `Atmosphere.mix` mistura as duas de maior peso por interpolação ponderada. Java puro, coberto pelo `AtmosphereCheck`.
- **Integração.** `Effects.atmosphere(id, atmosfera)` depois de `register` (e da timeline, se lê trilhas). O cliente resolve a atmosfera de toda instância ativa (sem frustum), com fade nos últimos 25% do alcance, e desenha um único passe `atmosphere` por quadro, depois dos passes de efeito e fora do orçamento de addons, só quando há atmosfera ativa. Céu por diferença sobre o céu estimado do jogo (sol, lua, nuvens e efeitos preservados), estrelas, névoa no horizonte, exposição e tinta.
- **Névoa pela névoa do jogo.** O NeoForge 21.1.267 oferece `ViewportEvent.ComputeFogColor` e `ViewportEvent.RenderFog`; o motor usa os dois (prioridade LOWEST, só sem fluido, cegueira ou escuridão, nunca mais rala que a do jogo), então terreno, entidades, partículas, água e nuvens recebem a névoa na distância real. Nova opção **"Névoa da atmosfera pela névoa do jogo"** (`vanillaFog`): desligada, o passe desenha a névoa pela profundidade, para shader packs que ignoram a névoa do jogo.
- **Acessibilidade.** Exposição e tinta seguem a intensidade dos efeitos de tela; com "ocultar clarões", a exposição muda no máximo 0,025 por tick. Novos `Post.screenEffects()` e `Post.motionEffects()` para passes próprios.
- **F7:** "Atmosfera: N ativas · passe sim/não"; o CSV ganha `atmospheres` e `atmospherePass`.
- **Biblioteca GLSL** `calamidade_fx.glsl` (via `#include` da RimuLib, conferido com `javap -c`): raio-caixa, raio-esfera, brilho de segmento com largura mínima por pixel, grades sem moiré, arco-íris, envelope, onda por distância e estrelas. 55 testes executados numa GPU (`scripts/testar_glsl.cjs`).
- **Kit para IAs.** `AGENTS.md` e `CLAUDE.md` na raiz; skill de projeto `.claude/skills/calamidade-efeitos`; `docs/ai/` com a referência da API gerada do JAR (`API-REFERENCIA.md`), o guia de GLSL e 7 receitas que são efeitos reais do exemplo (`/vfxsample receita <nome>`); `scripts/novo_efeito.py` gera o esqueleto de um efeito que compila sem edição. Javadoc revisado em toda a api.v1.
- **Verificações novas no build:** `checkShaders` (glslangValidator em todo shader fx do motor e do exemplo, montado como a RimuLib monta), `checkApiDocs` (referência atualizada e todo membro público com Javadoc) e `checkRecipes` (código das receitas igual ao do exemplo) e `checkModVersion` (versão do manifesto do motor igual à do build e aceita pelo exemplo).
- **Correção:** o `neoforge.mods.toml` do motor ainda declarava `0.7.0`; com isso o exemplo 1.5.0 (que exige `[0.8.0,0.9.0)`) era recusado no carregamento. O teste em jogo automatizado achou o problema; agora o manifesto declara `0.8.0` e o `checkModVersion` impede a divergência.
- **RimuLib fora do repositório.** O JAR deixou de ser versionado e de ser anexado a releases; o build o baixa do CurseForge e confere o SHA-256. O release v0.7.0 foi limpo.
- **Exemplo 1.5.0.** As 7 receitas; atmosfera curta e dourada no impacto do Sinal de Maré; névoa âmbar no sustain do Farol (trilha `nevoa`). Dependência `[0.8.0,0.9.0)`.
- **Compatibilidade.** O protocolo de rede é o da 0.7.0 (canais event, end_effect, request_v2 e release); a atmosfera não envia nada pela rede. Efeitos sem atmosfera se comportam como na 0.7. O exemplo 1.4.0 compila sem mudança contra a 0.8.0, e as 107 referências ao motor do seu bytecode (compilado contra a 0.7.0) existem no JAR 0.8.0. Addons com intervalo `[0.7.0,0.8.0)` só precisam ampliá-lo.

# 0.7.0 — Timeline API

- **Timeline** (`dev.calamidade_awakening.api.v1.Timeline`, docs/TIMELINE-0.7.md): objeto imutável, montado por builder, com fases nomeadas (`weight` e `progress` com entrada e saída suaves), trilhas de valores com keyframes e easings `LINEAR`, `SMOOTH`, `EASE_IN`, `EASE_OUT`, `EASE_IN_OUT` e `OVERSHOOT`, marcadores e sustain com release. `localAge` converte idade real em idade da timeline. Sem tipos do Minecraft.
- **Integração.** `Effects.timeline(id, timeline)` entre o `register` e os cues; `Effects.cue(id, "marcador", cue)`; `Context` ganha `timeline()`, `localAge()` e `age()`. Cues dentro do loop disparam a cada volta.
- **Sustain e release na rede.** `Handle.release()` (método default, não quebra implementações). O servidor guarda a idade de liberação e a envia no novo pacote `release`, inclusive a quem entra depois. `stop()` continua encerrando na hora. Com sustain, a instância só expira depois do fim do release. **Servidor e clientes precisam estar na mesma versão.**
- **Cliente.** Amostrador da timeline em `Time`, `World`, `Hud` e `Post` (fase, trilha, marcador e idade local). `Post.age()` passa a ser a idade local (igual à real sem sustain) e `Post.realAge()` a real. `Post.uploadTracks(u, prefixo)` envia cada trilha como uniform float. `Film` recebe a timeline (`film.timeline().start("fase")`).
- **Efeitos de tela.** `Post.aberration`, `zoomBlur`, `vignette(argb, f)` (via `addVignette`), `afterimage` e `grain`, combinados pelo máximo e escalados pela intensidade configurada. Nova opção **Efeitos de movimento** (`motionEffects`, padrão ligado) desliga zoom blur e afterimage.
- **Arrays de uniforms.** Conferido com `javap -c`: nomes como `"Pontos[3]"` chegam inalterados ao `glGetUniformLocation`, e `vec4s` envia arrays de vec4 numa chamada. Registrado em docs/AVANCADO-0.6.md.
- **Limpeza.** Saiu o atributo obsoleto `bus = EventBusSubscriber.Bus.MOD`; o FML já escolhe o barramento pelo tipo do evento.
- **Exemplo 1.4.0.** Sinal de Maré com fases `formacao`, `impacto` e `eco`, trilha `intensidade`, marcador `impacto` no tick 40 ligado ao dano, zoom blur e aberração no impacto e câmera alinhada às fases. Novo `vfxsample:farol`, feixe em loop: `/vfxsample farol start`, `release` e `stop`.
- **Compatibilidade.** Efeitos sem timeline se comportam como na 0.6. O exemplo 1.3.1 da 0.6 compila sem mudança contra a 0.7.0, e o seu bytecode compilado contra a 0.6.2 resolve todas as referências no JAR 0.7.0. Addons com intervalo `[0.6.x,0.7.0)` só precisam ampliá-lo.

# 0.6.2 — prioridade, alcance, duração e acessibilidade

- **Post sempre chamado.** O callback de `AddonLayers.post` roda para toda instância visível, mesmo quando o orçamento de passes acabou; `pass` retorna false, mas os ajustes de tela valem. O shader de cartão também deixou de interromper o laço.
- **Alcance por definição.** `Effects.Definition(...).withRange(blocos)`, de 16 a 1024 (padrão 128). O servidor distribui e o cliente seleciona pelo alcance de cada efeito.
- **Duração e raio.** Efeitos de addon vão até 12000 ticks (10 min) e raio 512. Acima de 1200 ticks, as rampas automáticas ficam em 168 ticks de entrada e 336 de saída; abaixo disso, nada muda.
- **Acessibilidade centralizada.** `calamidade_awakening-client.toml` (e tela na lista de mods): intensidade dos efeitos de tela (0 a 1) e tremor ligado/desligado. Vale para o motor e para todos os addons pelos métodos de `Post`.
- Testes novos em `checkBudget`: alcance por candidato, envelope longo e contínuo, validação de alcance e duração.

# 0.6.1 — correções da revisão

- **Orçamento por passe.** `AddonLayers.Post` não expõe mais o frame cru da RimuLib. `post.pass(...)` consome uma vaga do orçamento do quadro (1/2/4) a cada chamada e recusa passes além dele. `post.passesLeft()` informa quanto resta. Shaders de cartão e posts dividem o orçamento na ordem de prioridade dos efeitos, num único laço.
- **Efeitos de tela.** Métodos `bloom`, `shake`, `desaturate`, `contrast` e `flash`, que combinam pelo máximo. `flash` respeita a opção de ocultar clarões.
- **F7 com contagem real.** O painel soma os passes realmente enfileirados, inclusive os pedidos antes de uma falha.
- **Cues após cancelamento.** Se um cue chama `ctx.handle().stop()`, nenhum cue posterior da mesma instância roda, nem no mesmo tick.
- Exemplo 1.3.1 adaptado: o passe de anéis só é pedido a partir do tick 36.

# 0.6.0

## Ganchos avançados para addons (docs/AVANCADO-0.6.md)
- `AddonLayers.post(id, post -> ...)`: entrega o `FxApi.Frame` da RimuLib por instância, com centro, idade, tempo, qualidade e preferência de clarões. Permite uniforms próprios, vários passes por fase e ajuste do pós-processamento. Usa as mesmas vagas de orçamento dos shaders de cartão.
- `AddonLayers.film(id, film -> shots)`: câmera própria com tomadas da RimuLib, substituindo a lista linear do cartão. O motor continua cuidando do pular, do cancelar e do encerramento.
- `AddonLayers.start(id, start -> ...)`: evento de início em todos os clientes, inclusive entradas tardias.
- Falhas nesses callbacks são registradas no log sem travar o quadro.

## Exemplo
- Sinal de Maré 1.3.0: passe `signal_ripple` com uniforms próprios, câmera com corte e travelling, e som para quem observa.
- O exemplo agora compila contra a RimuLib (usa `FilmApi` e o frame do `FxApi`) e a declara no manifesto.

# 0.5.0

### Gameplay pelos addons (cues de servidor)
- `Effects.cue(id, tick, cue)` e `Effects.onImpact(id, cue)`: funções que rodam no servidor no tick da instância, para dano, empurrão e outras consequências sincronizadas com o visual.
- `Effects.Context` traz mundo, centro, conjurador, âncora, seed, handle e `living(raio)`.
- O Sinal de Maré (vfx-sample 1.2.0) causa dano leve e empurra as criaturas no impacto.
- Guia: docs/GAMEPLAY-0.5.md.

### Ferramentas para GPU real e multiplayer
- F7: painel com GPU, FPS, mediana e p95 do tempo de quadro, eventos, vértices e passes.
- `/calamidade_client record <s>`: grava os quadros em CSV.
- `/calamidade bench <n> [efeito]`, `/calamidade bench stop`, `/calamidade status`.
- Roteiro de teste: docs/TESTE-REAL.md.

### Recarga por habilidade
- A recarga passa a ser por jogador **e** por habilidade (classe `Cooldowns`, coberta pelo `checkBudget`).

### Atlas
- Os títulos encolhem para caber no cartão e, se ainda não couberem, são cortados com reticências.
- A órbita decorativa ficou tracejada e mais discreta, e aparece junto com a abertura.

### Documentação
- O manual é gerado por `scripts/gerar_manual.py` a partir dos capítulos em docs/; não o edite à mão.
- O capítulo 1 agora está em português (docs/JOGAR.md); o README continua em inglês.
- Versões corrigidas: JAR 0.5.0 e exemplo 1.2.0, gerados pelo build.
- O roadmap está em ordem; "ferramentas criativas" virou 0.6.
- O estudo da SA Series saiu do manual e virou leitura complementar.

### Compatibilidade
- O protocolo de rede não mudou. Addons da 0.4 só precisam ampliar o intervalo de dependência para incluir 0.5.


# Appendix A — Release line overview (formerly in AGENTS.md)

The "What the project is" section of `AGENTS.md` grew into a per-version summary; it moved here verbatim in 0.17.2.

**Calamidade_Awakening** is a modular visual effects engine for Minecraft Java 1.21.1, NeoForge 21.1.267, Java 21, built on the **RimuLib 1.3.0** library (`FxApi` post-processing, `FilmApi` camera, menus). It synchronizes effect instances between server and clients, selects what to draw by priority and quality budget, and offers addons (other mods) a public API to register effects with a script (**Timeline**), scene mood (**Atmosphere**), their own shader passes, world meshes, camera, server gameplay cues and cards in the menu (Atlas and Focus). Since 0.9: beams (**Beam**), visual light on the world (**Light**) and protagonist priority (**HERO**). Since 0.10: **per-instance orientation** (`Placement`, yaw and pitch, following the anchor's body), **sources and limits** (`EffectSource`: player, mob, block, script; per-source limits and slots reserved for players in the server config; per-source cooldowns) and **ready-made triggers** (`EffectTriggers`: item, block entity, entity), plus a template for other mods to depend on the engine without Maven. Since 0.11: **Terrain API** (`TerrainShape`, `TerrainPalette`, `TerrainEdit`): craters, trenches and falling structures, written straight into the chunk sections at a Timeline marker (usually the impact frame's), with a burnt edge, real blocks in place of the stand-in, visual heat on the client, safety rules in the server config and undo. Outside the Terrain API the engine is cosmetic: damage and consequences come from the addons' cues, and Light does not change the game's light level.

Since 0.11.1, the Terrain API goes through NeoForge's explosion events (land-claim mods), the world border, spawn protection and the player's game mode, updates the outer shell of the edit and is covered by in-game tests in the repository (`./gradlew testGame` and `testClient`; Portuguese names `testeJogo` and `testeCliente`).

Since 0.11.2, measured quality profiles (LOW, BALANCED, HIGH and ULTRA, `QualityProfile`, caps in the client config with safety maxima), automatic quality **AUTO** (`AutoQuality`, the default) and the **Star Atlas as panels standing in the world** (`client/holo`, adapted from RespectCraft's holographic menu), the mod's only holographic panel, with tabs for abilities, quality, accessibility, terrain and diagnostics.

Since 0.12.0, **Sky API** (`Sky`, `Effects.sky`): sky layers by direction — black hole with gravitational lensing, portal to another galaxy, eclipse, rift, giant celestial body, aurora and distant lightning — painted in the engine's `sky` pass (first of the frame, outside the budget), which also hides the game's sun and moon; **global events** (`WorldEvents`: scopes AREA, DIMENSION and SERVER, late join, persistence, `/calamidade world`) and **per-dimension sky** (`SkyProfile`, `SkyProfiles`, `ProfileSkyEffects`: states with transitions, saved in the world). Chapter: [CEU-0.12.md](systems/SKY_ATMOSPHERE.md#part-2--céu-fantástico-eventos-globais-e-céu-por-dimensão-012).

Since 0.13.0 (branch `claude/bosses-0.13`, release v0.13.0 published), **Boss API** (`Boss`, `Bosses`): a boss controller attached to an addon entity (phases, transitions by time, health, signal, damage, death and predicate, sequences through the Timeline, enter, exit and sustain effects, a global event per phase, optional invulnerability, persistence on the entity), **BossBar** (vanilla bar plus client styles `BossBars`, segmented bar, accessibility) and **Rig Anchors** (`RigAnchors`, `Point.socket`, `Effects.anchorSocket`, `AnchorCapture` on the client), without depending on GeckoLib. Chapter: [BOSSES-0.13.md](systems/BOSSES.md#part-1--bosses-013--boss-api-bossbar-api-e-rig-anchors).

**0.14.0 Custom Sky — release candidate, not published**, integrated on top of 0.13.0 (Boss Engine) (original branch `claude/ceu-personalizado`): the Custom Sky Engine (0.14 Custom Sky and 0.15 Sky Objects & Cinematics, after 0.13 Bosses), additive only; architecture and checks in [CEU-PERSONALIZADO.md](systems/SKY_ATMOSPHERE.md#part-3--custom-sky-engine-arquitetura-014-e-015). Phase 2 done: **Backdrop** (`Backdrop`, `Effects.backdrop`, `SkyProfile.StateBuilder.backdrop`): sky background from a 3 × 2 cubemap, a panorama or a gradient, drawn in `AFTER_SKY` without a post pass, composed with Atmosphere, eclipse, lens and the game's sun and moon; client option `customSkies`. Phase 3 done: **stars, constellations and nebulae** (`StarField`, `Nebula`, `SkyBlend`, `SkyDarkening`, `Effects.stars`, `Effects.nebulae`), batched in `AFTER_SKY`, with per-object composition (`NORMAL`, `LUMINOUS`, `COVER`) and a coverage layer read by the passes. Phase 4 done: **images, flipbooks and impostors** (`SkyImage`, `SkyImpostor`, `Effects.images`, `Effects.impostors`, `SkyProfile.StateBuilder.images/impostors`): any PNG as a billboard in the sky, spritesheets with `LOOP`/`ONCE`/`PING_PONG`/`TRACK` and the instance or world clock, pre-rendered 3D objects by views (with LOD), in the same batch and the same coverage layer as the stars, `layer(FRONT)` composed at the end of the `sky` pass; textures in the `SkyTextures` cache (one per PNG, asynchronous loading, memory and upload budgets per profile); tool `scripts/gerar_impostor.cjs`. The candidate has `BUILD = "release"` and the description without the development notice; publishing happens only through the workflow with the `v0.14.0` tag.

**0.15.0 Light Engine — experimental, not published** (branch `claude/great-pascal-pq0xtj`): light cookies, spotlights and projectors (phase 1), EMISSIVE/OVERRIDE blends, sharpness and high-resolution cookies (phase 2), adaptive light budgets with tiled lighting (phase 3), coverage first (phase 4: independent light lane and engine lights pass, spatial spread, density admission, temporal hysteresis, AUTO relief) and **phase 5**: final light/cookie budgets (LOW 32/24, BALANCED 80/60, HIGH 176/132, ULTRA 192/192), the "Reduced Visual Quality" notice for LOW, English as the canonical language (commands, Gradle tasks, docs) and rebranding preparation ([docs/REBRANDING.md](REBRANDING.md)). **Stabilization** (after phase 5): exact sphere culling of lights against the camera planes (fixes the runes projector behind the camera kept by the vanilla cube test) and the `testOrphans` fixture; VFX Sample 1.14.2. Chapter: [LUZ-0.15.md](systems/LIGHTING.md#part-2--light-engine-015-experimental-light-cookies-holofotes-projetores-e-ciclo-de-vida). Formal GPU benchmarks of 0.15.0 are not complete.

**0.16.0 Combat VFX, phase 1: Trail & Ribbon API — experimental, not published** (branch `claude/elegant-davinci-pe8a54`, based on the stabilized 0.15.0, commit `da968eb`): native trails declared with `Effects.trails(id, Trail...)` — motion trails (`Trail.motion`), swept weapon trails between two points or rig sockets (`Trail.sweep`), procedural blades (`Trail.blade`) and procedural ribbons (`Trail.path`, `Trail.through`) — sampled in world space by the client in their own lane (not cut by the effect cap), budgeted coverage first (`TrailBudget`: simplify before removing, `Light.Priority`, hysteresis, CPU governor) and drawn as batched world geometry (one dynamic vertex buffer, one draw call per texture/blend run, core shader `trail`). No new packet. F7 page 4. Lab: `/vfxsample trail …` (VFX Sample 1.15.0). Chapter: [docs/TRAILS-0.16.md](systems/TRAILS.md#part-1--trails--ribbons--engine-0160-combat-vfx-phase-1). The other Combat VFX phases (decals, impact and distortion, particles, advanced beams) are planned, **not** implemented.

**0.16.1 Experimental — emissive rendering hotfix, part A** (same branch): the shared **Emission** composition (`Emission`, `Trail.Builder.emission`, `Beam.Builder.emission`, `Light.Builder.emission`): core, colored body, inner and outer halo with falloffs, longitudinal and transverse distribution, texture masks, timeline tracks, computed in linear light with a hue-preserving tone and an explicit white-hot control; trail halo geometry, per-trail emission rows (UV2 + a data texture) and an opt-in **shared selective bloom** for trails (`EmissionGlow`); emissive branches in `beams.fsh` and `lights.fsh`. Effects without an emission keep their exact previous path. No network change. Lab: `/vfxsample emission …` (VFX Sample 1.15.1). Chapter: [docs/EMISSION-0.16.1.md](systems/MATERIALS_EMISSION.md#part-1--emission-0161--shared-emissive-composition-experimental). Part B (celestial body replacement) is separate and not implemented.

**0.16.1 Experimental — celestial overrides, hotfix part B** (same branch, VFX Sample 1.15.2): the **Celestial** API (`Celestial`, `Effects.celestial`, `SkyProfile.StateBuilder.celestial`) hides or replaces the vanilla sun and moon independently, at the vanilla draw: the engine's only mixin, `mixin/LevelRendererCelestialMixin` (client, optional, `require = 0`), wraps the sun and moon `BufferUploader.drawWithShader` calls of `LevelRenderer.renderSky` (ordinals 1 and 2) and `client/CelestialFrame` draws the replacements there with the core shader `celestial`; hiding layers and `vanillaSun(false)` are also applied at the draw (the sky pass no longer subtracts). Precedence by priority, then events > HERO > effects > profile, layered weights (`api/CelestialMath`); eclipses obscure replacements; backgrounds redraw them. Chapter [CELESTIAL-0.16.1.md](systems/CELESTIAL.md#part-1--celestial-0161--independent-sun-and-moon-overrides-experimental); lab `/vfxsample celestial <demo>`; recipe 30; in-game test `testCelestial`.

**0.16.2 Experimental — Sky Engine visual refinement** (same branch, VFX Sample 1.15.3): celestial replacements keep the vanilla pixel look by default (`filter(SMOOTH)` for painted textures), have a `surface` opacity independent of their light and, when solid, are drawn among the sky objects so they hide the stars; `SkySilhouette.DISC` outlines; `SkyImage` bodies with `emission`, `disc`, `surface`, `spin`, `drift`; `Nebula.arc` with a `spectrum`; square stars (`StarField...square(true)`). Direction: Vanilla++ (square pixel art plus Botania-like luminosity); demo `/vfxsample celestial garden` and `luminosity`. Chapter: [docs/SKY-0.16.2.md](systems/SKY_ATMOSPHERE.md#part-4--sky-engine-0162--visual-refinement-experimental).

**0.16.2 hotfix B — celestial motion and anchoring** (VFX Sample 1.15.4): `SkyMotion` (FIXED, CELESTIAL, ORBIT, FOLLOW, SATELLITE) and `SkyAnchor` (sun, moon, object id) on `SkyImage`, `SkyImpostor`, `StarField` and `Nebula` via `id(...)` and `motion(...)`; one shared orbit formula with the celestial custom orbits; hierarchy resolved once per frame (depth 4, cycles and missing parents fall back). Demo `/vfxsample celestial orbits [normal|fast|faster]`. Chapter: [docs/SKY-0.16.2.md](systems/SKY_ATMOSPHERE.md#9-hotfix-b--celestial-motion-and-anchoring).

**0.16.4 Experimental — Material & Emission** (VFX Sample 1.16.1): procedural `EnergyMaterial`s (two composable pattern layers, warp, distortion, hot color, flicker) on trails, primitives and beams; emission rim, heat and texture detail; screen composition of the selective bloom; world-space `Primitive`s in the trail lane; `Light.sourceRadius` and `highlight`; `Timeline` oscillator tracks. No network change. Chapter: [docs/MATERIAL-0.16.4.md](systems/MATERIALS_EMISSION.md#part-2--material--emission--0164-experimental); lab `/vfxsample material <demo>`; tests `testMaterials`.

**0.16.6 Experimental — Advanced Terrain** (VFX Sample 1.16.3): section-classified terrain planner fast path, progressive terrain jobs (`TerrainProgression`, `TerrainJobs`, `Point.terrainFront`), chunk tickets, overlap queue, `/calamidade terrain stats`; new channel `terrain_progress_v1`. Chapter: [docs/TERRAIN-0.16.6.md](systems/TERRAIN.md#part-2--advanced-terrain-0166-experimental); lab `/vfxsample terrain <demo>`; tests `testTerrain`, `testGame`.

**0.16.7 Experimental — Decal & Surface FX** (VFX Sample 1.16.4): `Decal` (`Effects.decals`): projected surface decals (ground, wall, ceiling, uneven terrain, spans), procedural patterns and addon textures, alpha/multiply/additive, emission and energy materials on the glow, reveal, cooling, persistence after the instance with bounded client aftermath; composed in the existing terrain surface pass. No network change. Chapter: [docs/DECALS-0.16.7.md](systems/DECALS.md#part-1--decal--surface-fx-0167-experimental); lab `/vfxsample surface <demo>`; tests `testDecals`, `testSurfaceGame`.

**0.16.9 Experimental — Advanced Celestial Rendering** (VFX Sample 1.16.6): analytic solid sky bodies (`Celestial.Solid`: sphere, cube, ellipsoid) hosted by `SkyImage.body` and `Celestial.Builder.solid`; light from anchors, a fixed direction, the lunar calendar or the body itself; phases from geometry; terrain, rock, bands, star and texture surfaces; clouds, emissive regions, atmospheres, rings, prominences, pulsation; pixel-art or smooth; LOD by apparent size and per-profile priority admission. Shared include `calamidade_solid.glsl` in the existing `sky_sprite` and `celestial` shaders; no network change. Chapter: [docs/CELESTIAL-0.16.9.md](systems/CELESTIAL.md#part-2--advanced-celestial-rendering-0169-experimental); lab `/vfxsample celestial analytic <demo>` (alias `/vfxsample cosmos`); tests `testSolids`, `testCosmosGame`.

**0.17.0 Experimental — Sky Objects & Blockbench Integration** (VFX Sample 1.17.0): Blockbench / GeckoLib-style `.geo.json` and `.animation.json` models as sky objects (`Model`, `SkyModel`, `Effects.models`, `SkyProfile.StateBuilder.models`): bones, pivots, box and per-face UV, mirror, inflate, locators, clips with linear / catmull-rom / step keyframes, blending, timeline-driven playback; sockets (`SkyAnchor.socket`, `Point.skySocket`); directional, anchored or no lighting; emissive, cutout and translucent materials; per-model depth with self-occlusion; LOD tiers with authored impostor or image fallbacks; per-profile caps; F7 lines. Core shader `sky_model`; no network change. Chapter: [docs/MODELS-0.17.0.md](systems/MODELS.md#part-1--sky-objects--blockbench-integration-0170-experimental); lab `/vfxsample models <demo>`; tests `testModels`, `testModelsGame`.

**0.17.1 Experimental — Synthetic Space & Cinematics** (VFX Sample 1.17.1): synthetic cinematic scenes (`CinematicScene`, `CinematicObject`, `CinematicPath`, `CinematicCamera`, `CinematicWindow`, `Effects.cinematic`, `Point.cinematic`): models, images, analytic bodies, impostors and pivots with positions, orientations, scale, perspective, parallax, hierarchy, sockets, orbits and paths at any size (shell space, depth clusters); `ANCHORED` or `DETACHED` scenes; scene cameras (fixed, path, orbit, follow; FOV and roll tracks; blends) played by RimuLib and restored on stop, end, death, logout and dimension change; sky-to-scene handoff (`fromSky`, `replaces`); near-world stage with real depth; full or portal windows. Celestial refinements: view-aware model selection, fewer sky image allocations, `Solid.Builder.pole`, `SkyProfile.StateBuilder.timeline`, light from any sky or scene object. Core shader `cinematic_window`; no network change. Chapter: [docs/CINEMATIC-0.17.1.md](systems/CINEMATICS.md#part-1--synthetic-space--cinematics-0171-experimental); lab `/vfxsample space <demo>`; tests `testCinematic`, `testSpaceGame`.

**0.16.8 Experimental — Particle Engine** (VFX Sample 1.16.5): native opt-in particles (`ParticleEmitter`, `Effects.particles`): point, sphere, hemisphere, disc, ring, box, cone, segment and beam-path emitters on any `Point`; continuous rate, bursts on ticks and markers, timeline windows and tracks; analytic ballistic path and bounded integrated path (turbulence, attraction, orbit, bounce/settle collision); curves, sprite sheets, lit, camera/velocity/flat/oriented facing, advanced looks through `Primitive` + `Emission` + `EnergyMaterial`; per-profile particle budgets; DRAIN/CLEAR end policy. Batched in the trail lane; no network change. Chapter: [docs/PARTICLES-0.16.8.md](systems/PARTICLES.md#part-1--particle-engine-0168-experimental); lab `/vfxsample particle <demo>`; tests `testParticles`, `testParticlesGame`.

**0.16.5 Experimental — Advanced Beam & Trail** (VFX Sample 1.16.2): beam paths (`BeamPath`: segmented, spline, bowed, helix, oscillation, jitter, taper, strands, branches) through dynamic points and rig sockets, endpoint flares and caps, retraction, lights along curved paths (`Light.Builder.pieces`), trail cross-sections, strands and caps. No network change. Chapter: [docs/BEAM-0.16.5.md](systems/BEAMS.md#part-2--advanced-beam--trail-0165-experimental); lab `/vfxsample beam <demo>`; tests `testBeams`, `testBeamsGame`.

Current version: last published release **0.14.0** (v0.14.0, with vfx-sample 1.11.0); in the build, engine **0.17.1** (experimental, not published; 0.16.0 Combat VFX phase 1, the 0.16.1 emission and celestial hotfixes, 0.16.2 sky refinement and celestial motion, 0.16.3 Impact & Distortion, 0.16.4 Material & Emission, 0.16.5 Advanced Beam & Trail, 0.16.6 Advanced Terrain, 0.16.7 Decal & Surface FX, 0.16.8 Particle Engine, 0.16.9 Advanced Celestial Rendering, 0.17.0 Sky Objects & Blockbench Integration, 0.17.1 Synthetic Space & Cinematics); example `examples/vfx-sample` **1.17.1**. NeoForge 21.1.267 in the build; checked with 21.1.265 (`-Pneoforge.version=21.1.265`).

# Appendix B — Experimental builds 0.15.0 to 0.17.1 (formerly dist/)

Until 0.17.1 the experimental JARs were committed to `dist/`. Since 0.17.2 they are build artifacts only. The JARs
below remain downloadable from commit `c8499c4` (the last commit that tracked them); their checksums are the ones of
the former `dist/SHA256SUMS.txt`. None of them is a release.

| JAR | SHA-256 |
|---|---|
| [`vfx-sample-1.17.1.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.17.1.jar) | `5e63fca4a72a4ea63be797b5741f29e411a0842f8ee8e8293c8f69a8465b3e4c` |
| [`calamidade_awakening-0.17.1.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/calamidade_awakening-0.17.1.jar) | `1df02285acc03cea2d436b55f1a7fc0a2dbb795913cf7fa9851217ca70d35193` |
| [`vfx-sample-1.17.0.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.17.0.jar) | `9ee90ba2afa107919da1c88fc502cdcf2b3242a7444e2974cce45533aff077a6` |
| [`calamidade_awakening-0.17.0.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/calamidade_awakening-0.17.0.jar) | `2f52a6075782e4834a2a04613d80147c1ece50bfef5316ae22c2c46a829801a2` |
| [`vfx-sample-1.16.7.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.16.7.jar) | `ed609827969c102a63defa75cec06e1f5dbf65bca55933475a566db7328400fe` |
| [`calamidade_awakening-0.16.9.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/calamidade_awakening-0.16.9.jar) | `75917630e8999d798d4a42d9e9539dd2964b0457330b7b7bb81a81016bcc40e6` |
| [`vfx-sample-1.16.6.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.16.6.jar) | `4a41ad2ee968e7a934abf3209c9d923c6b1cfc1f66a52796992b08d44aa08d72` |
| [`calamidade_awakening-0.16.8.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/calamidade_awakening-0.16.8.jar) | `940f905a39498c0adf5f70e507935def8f4f6dd80acea1769cb1a02961086520` |
| [`vfx-sample-1.16.5.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.16.5.jar) | `d625a33750cfae96333c6571d377abe98cdc57ebadd86f68d890836fa9bcac43` |
| [`calamidade_awakening-0.16.7.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/calamidade_awakening-0.16.7.jar) | `e61fd13c2271424c788a45ef4e75fc42276e3ea4380111e5bdfb27d781634a75` |
| [`vfx-sample-1.16.4.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.16.4.jar) | `d0007b9e9892a9d53791cd272a2e9824786a5c83ba33709665c41d61845bd269` |
| [`calamidade_awakening-0.16.6.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/calamidade_awakening-0.16.6.jar) | `e94cc9fdf9e97dd38cd917ce6590e16ae272d6eae4e92c504c2448fa2aa4ea79` |
| [`vfx-sample-1.16.3.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.16.3.jar) | `49f382c14f87732a7affeb6a4cd95c431c00bbb4cd705937908c9516cf628aaf` |
| [`calamidade_awakening-0.16.5.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/calamidade_awakening-0.16.5.jar) | `7684ea7fccac7f77af64cd29d7d0917db744ec19a06c21fdcc063862e8fc59a6` |
| [`vfx-sample-1.16.2.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.16.2.jar) | `41f7a67c611b2d7def7e45402779d043ef4951600c60633b1f5d7c1f4061fbd9` |
| [`calamidade_awakening-0.16.4.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/calamidade_awakening-0.16.4.jar) | `34d9e793465adc2e9475ccf2a87b1b6e61d4dd19c57cf0b817c49d82e7514cdd` |
| [`vfx-sample-1.16.1.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.16.1.jar) | `5a051e6cf954b0cafd18baf770bf8d9b5ae60071e2c2f68286b2f320c77954ef` |
| [`calamidade_awakening-0.16.3.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/calamidade_awakening-0.16.3.jar) | `e873d25d2215d012cf3ea7ff5e4d7056d82e2ba4fb54f387e489462ab704c112` |
| [`vfx-sample-1.16.0.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.16.0.jar) | `e907ac98071f46281c5ccb9a1bb5bfd5b5b7fbc52b77a529223143921a75067e` |
| [`calamidade_awakening-0.16.2.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/calamidade_awakening-0.16.2.jar) | `3d68958c8c7c326458d8066793e4e58abafdf9210852e7f54ba42b9148221790` |
| [`vfx-sample-1.15.4.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.15.4.jar) | `e540a413ccde3707c2e756262e3f8476e4a7320114446d2f027b47741ca11095` |
| [`vfx-sample-1.15.3.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.15.3.jar) | `cbc211eb2ea7f0741c71afa1ba00c99fd5a85b52d9d31c598b4516d90c92c858` |
| [`calamidade_awakening-0.16.1.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/calamidade_awakening-0.16.1.jar) | `3ed8e566deb1c8004a2e02489cdf13e89348199f9c8a6562e713f7305ad9371e` |
| [`vfx-sample-1.15.2.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.15.2.jar) | `e7fbf3889ff7c47cc39681c0fd23e3f012791acf3707e64e44ed53fa3811f610` |
| [`vfx-sample-1.15.1.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.15.1.jar) | `332050037132a4f8e21beb01e5b08cde8968696ec25619ff21b5ec82b9abdde6` |
| [`calamidade_awakening-0.16.0.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/calamidade_awakening-0.16.0.jar) | `d1b2c7b07f074ba688c55f9b9ac11adf91fec7d9826590588b95e553a80fea2d` |
| [`vfx-sample-1.15.0.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.15.0.jar) | `a2b7b4d230ab5fb5d69e1f7c7f9cb59f192887fa16734560fddf5ebca1bd71ba` |
| [`calamidade_awakening-0.15.0.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/calamidade_awakening-0.15.0.jar) | `d6191f5ce3c916a3d9e1a12ac5f4058520ec493de493967b831baf5c4683623d` |
| [`vfx-sample-1.14.2.jar`](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c8499c4dfdd784b6b6eeae0ea5b66a3494dd1b8f/dist/vfx-sample-1.14.2.jar) | `634382fa169dd5e3c98a8dad3c0325535626be17c77f7037f9c4998d0763304a` |

Notes of the former `dist/LEIA-ME.txt`, verbatim:

```text
Experimental engine 0.17.1 / VFX Sample 1.17.1: Synthetic Space & Cinematics (CinematicScene API: synthetic cinematic
scenes of Blockbench models, analytic bodies, images and impostors with positions, orientations, scale, perspective,
parallax, hierarchy, sockets, orbits and paths at any size; scene cameras played by RimuLib and restored on stop, end,
death, logout and dimension change; sky-to-scene handoff, a near-world stage with real depth, full and portal windows;
plus view-aware model selection, fewer sky image allocations, independent body orientation, timeline-controlled
profile states and light from any object). Built with the official Gradle pipeline (see SHA256SUMS.txt). Requires
Minecraft 1.21.1, NeoForge 21.1.267, Java 21 and RimuLib 1.3.0; VFX Sample 1.17.1 needs engine [0.17.1,0.18.0). Same
engine version on server and clients (no network change). See docs/CINEMATIC-0.17.1.md and /vfxsample space. No
release.

Experimental engine 0.17.0 / VFX Sample 1.17.0: Sky Objects & Blockbench Integration (Model and SkyModel API:
Blockbench / GeckoLib-style .geo.json and .animation.json models rendered as sky objects, with bones, pivots, box and
per-face UV, locators, animation clips with blending and timeline control, sky sockets, directional or anchored
lighting, emissive and translucent materials, per-model depth with self-occlusion, LOD tiers with impostor or image
fallbacks and per-profile budgets; GeckoLib not required). Built with the official Gradle pipeline (see
SHA256SUMS.txt). Requires Minecraft 1.21.1, NeoForge 21.1.267, Java 21 and RimuLib 1.3.0; VFX Sample 1.17.0 needs
engine [0.17.0,0.18.0). Same engine version on server and clients (no network change). See docs/MODELS-0.17.0.md and
/vfxsample models. No release.

Experimental engine 0.16.8 / VFX Sample 1.16.5: Particle Engine (ParticleEmitter API: native, opt-in particles with
point, sphere, hemisphere, disc, ring, box, cone, segment and beam-path emitters on any Point; continuous and burst
emission driven by the timeline; deterministic analytic motion and a bounded integrated path with turbulence,
attraction, orbit and bounce/settle collision; sprite sheets, lit particles, advanced looks through Primitive, Emission
and EnergyMaterial; per-profile budgets; explicit DRAIN/CLEAR end policy; batched in the trail lane). Built with the
official Gradle pipeline (see SHA256SUMS.txt). Requires Minecraft 1.21.1, NeoForge 21.1.267, Java 21 and RimuLib 1.3.0;
VFX Sample 1.16.5 needs engine [0.16.8,0.17.0). Same engine version on server and clients (no network change). See
docs/PARTICLES-0.16.8.md and /vfxsample particle. No release.

Experimental engine 0.16.7 / VFX Sample 1.16.4: Decal & Surface FX (Decal API: scorch marks, glowing cracks, runes and
ritual circles, frost, slash marks, contamination, shock rings and addon textures projected on ground, walls, ceilings
and uneven terrain; alpha/multiply/additive; emission and energy materials on the glow; reveal, cooling and bounded
aftermath; composed in the existing terrain surface pass). Built with the official Gradle pipeline (see
SHA256SUMS.txt). Requires Minecraft 1.21.1, NeoForge 21.1.267, Java 21 and RimuLib 1.3.0; VFX Sample 1.16.4 needs engine
[0.16.7,0.17.0). Same engine version on server and clients (no network change). See docs/DECALS-0.16.7.md and
/vfxsample surface. No release.
Receiver fix (same versions 0.16.7 / 1.16.4, rebuilt): decals are surface-locked by default (mobs and blocks placed
later occlude them without receiving them; destroyed receivers are invalidated; acquireExposed() follows destruction
fronts); Decal.Receivers.PROJECTED keeps the dynamic projector, with or without entities. The earlier 0.16.7 build
behaved as PROJECTED for every decal.

Experimental engine 0.16.6 / VFX Sample 1.16.3: Advanced Terrain (section-classified terrain planner fast path;
progressive terrain fronts: radial, inward, travelling trench, descent, any axis, by duration or timeline track;
TerrainJobs pause/resume/cancel; chunk tickets; overlap queue; /calamidade terrain stats; client front band, delayed
cooling and Point.terrainFront). Built with the official Gradle pipeline (see SHA256SUMS.txt). Requires Minecraft
1.21.1, NeoForge 21.1.267, Java 21 and RimuLib 1.3.0; VFX Sample 1.16.3 needs engine [0.16.6,0.17.0). New network
channel terrain_progress_v1: run the same engine version on the server and every client. See docs/TERRAIN-0.16.6.md
and /vfxsample terrain. No release.

Experimental engine 0.16.5 / VFX Sample 1.16.2: Advanced Beam & Trail (beam paths: segmented, spline and bowed paths
through dynamic points and rig sockets, helix, oscillation, jitter, taper, strands and branches; endpoint flares and
caps; retraction; lights along curved paths; trail cross-sections, strands and caps). Built with the official Gradle
pipeline (see SHA256SUMS.txt). Requires Minecraft 1.21.1, NeoForge 21.1.267, Java 21 and RimuLib 1.3.0; VFX Sample
1.16.2 needs engine [0.16.5,0.17.0). Same engine version on server and clients (no network change). See
docs/BEAM-0.16.5.md and /vfxsample beam. No release.

Experimental engine 0.16.4 / VFX Sample 1.16.1: Material & Emission (procedural EnergyMaterials, emission rim/heat/
texture detail, world-space Primitives, light source radius and highlights, Timeline oscillators). Rebuilt with the
official Gradle pipeline at integration (replaces the offline build of the delivery; see SHA256SUMS.txt), with the
shared trail/primitive segment admission fix. Requires Minecraft 1.21.1, NeoForge 21.1.267, Java 21 and
RimuLib 1.3.0; VFX Sample 1.16.1 needs engine [0.16.4,0.17.0). Same engine version on server and clients. See
docs/MATERIAL-0.16.4.md and /vfxsample material. No release.

Experimental engine 0.16.3 / VFX Sample 1.16.0: Impact & Distortion (rebuilt with Gradle; see SHA256SUMS.txt). Requires Minecraft 1.21.1, NeoForge 21.1.267, Java 21 and RimuLib 1.3.0. Use matching engine versions on server and clients. See docs/IMPACT-0.16.3.md and /vfxsample impact. No release.

Experimental JARs of Calamidade_Awakening 0.16.2 (Sky Engine visual refinement: smooth and solid celestial bodies
that hide the stars, analytic round outlines, surface opacity independent of light, Emission on sky images, Nebula arcs)
and VFX Sample 1.15.3 (/vfxsample celestial garden, /vfxsample celestial luminosity). Not a release.
Hotfix B (same engine version 0.16.2, rebuilt): SkyMotion / SkyAnchor, celestial orbits, follow and satellite motion
for sky images, impostors, star fields and nebulae; VFX Sample 1.15.4 adds /vfxsample celestial orbits [normal|fast|faster].
VFX Sample 1.15.x needs engine [0.16.2,0.17.0). Chapter: docs/SKY-0.16.2.md.

Experimental JARs of Calamidade_Awakening 0.16.1 (hotfix part A: the shared Emission composition for trails, beams
and lights, with opt-in selective bloom for trails; hotfix part B: Celestial overrides, the vanilla sun and moon hidden
or replaced independently at their own draw) and VFX Sample 1.15.2 (Emission Laboratory, /vfxsample emission ...;
Celestial Laboratory, /vfxsample celestial ...). Not a release.
Also kept: VFX Sample 1.15.1 (part A only), 0.16.0 (Combat VFX phase 1: Trail & Ribbon API) with VFX Sample 1.15.0,
and 0.15.0 (Light Engine stabilization) with VFX Sample 1.14.2. VFX Sample 1.15.x needs engine [0.16.1,0.17.0).
The latest published release is v0.14.0 (GitHub releases). Install with RimuLib 1.3.0 on the server and every client;
run the same engine version on the server and every client.
Run ./gradlew dist to rebuild the engine JAR here; checksums in SHA256SUMS.txt. Chapters: docs/CELESTIAL-0.16.1.md,
docs/EMISSION-0.16.1.md, docs/TRAILS-0.16.md.
```

### Validation follow-up for the candidate and native builds

- AUTO now extends an undersampled active window until it has ten frames. At sustained rates below
  five FPS, fixed two-second windows could discard every sample. Idle and HERO holds still apply.
- Allocate the final rectangular sky mip levels at their actual pixel size. Release the sprite and
  model matrix data textures when clearing the sky renderer.
