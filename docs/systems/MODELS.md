# Models & Blockbench

> **Canonical system chapter** (since 0.17.2). It consolidates the former chapters `MODELS-0.17.0.md`, kept verbatim below as numbered parts (older parts are in Portuguese and are not translated, per the language policy). The old file names remain as short redirect pages.

## At a glance

- **Use it for:** modeled objects in the sky — satellites, stations, voxel planets, machines, creatures, portals — from Blockbench (Bedrock / GeckoLib-style `.geo.json` + `.animation.json`).
- **Public API:** `Model`, `SkyModel` (`Effects.models`, `SkyProfile.StateBuilder.models`), sockets `SkyAnchor.socket`, `Point.skySocket`.
- **Engine code:** `client/SkyModels` inside `SkyObjectsFrame` (`AFTER_SKY`), core shader `sky_model`; pure core `api/ModelGeometry`, `api/ModelClips`, `api/ModelMath`.
- **Tests:** `./gradlew testModels` (also in `checkBudget`), `xvfb-run -a ./gradlew testModelsGame`.
- **Lab:** `/vfxsample models <demo>` (also `/vfxsample celestial models <demo>`). Manually approved by the maintainer.
- **Related:** [Celestial Rendering](CELESTIAL.md), [Cinematics](CINEMATICS.md) (models inside scenes).

## Agent notes

Task guidance moved here from `AGENTS.md` and the `calamidade-efeitos` skill in 0.17.2 (load it only when working on this system).

### From AGENTS.md — Sky Objects & Blockbench Integration (0.17.0 experimental)

Use [docs/systems/MODELS.md](#part-1--sky-objects--blockbench-integration-0170-experimental) before putting a modeled object in the sky (satellite, station,
voxel planet, machine, creature, portal). Reach for `Model` (asset: `.geo.json` under `geo/`, never `models/`;
`.animation.json`; materials) and `SkyModel` (placement, animation, lighting, fallback) hosted by `Effects.models` or
`SkyProfile.StateBuilder.models`, instead of image stacks, entities or a new pass. Rendered by `client/SkyModels` in the
existing sky objects frame (`AFTER_SKY`): GPU skinning from one `DataTexture`, per-model `glDepthRange` slices in the
main depth buffer (cleared before the first and after the last model), no framebuffer, no packet. Pure math in
`api/ModelGeometry`, `api/ModelClips`, `api/ModelMath`. Sockets: `SkyAnchor.socket`, `Point.skySocket`. Caps per
profile in `ModelMath.caps`; LOD tiers FULL / REDUCED / FALLBACK / HIDDEN. Tests: `testModels` (in `checkBudget`),
`xvfb-run -a ./gradlew testModelsGame`; lab `/vfxsample models <demo>` (also `/vfxsample celestial models <demo>`).

### From the effect skill — Sky models from Blockbench (0.17.0)

Chapter: `docs/systems/MODELS.md`. A modeled sky object (satellite, station, voxel planet, machine, creature, portal) is
a `SkyModel` of a `Model`, never a stack of images, an entity or a separate render pass. Declare `Model`s as
`static final` (one cached asset per instance): `Model.of("ns:geo/x.geo.json")` (**under `geo/`, never `models/`**)
`.texture(...)`, `.animations("ns:animations/x.animation.json")`, `.material(Model.Material.builder()...bones(...))`
(emissive maps, `TRANSLUCENT`/`CUTOUT`, `lit(false)`). Place with `Effects.models(ID, SkyModel.of(M).direction(az, el)
.size(deg).orientation(...).facing(VIEWER|WORLD|PATH).animate(Model.Animation.loop("clip").build())
.fallback(SkyImpostor|SkyImage).id("x").build())` (≤ 4 per effect) or `SkyProfile.StateBuilder.models(...)`. Attach
followers with `SkyAnchor.socket("x", "bone_or_locator")`; world points with `Point.skySocket(...)`. Light: `SUN`
default, `light(SkyAnchor)`, `light(az, el)`, `unlit()`. Supported files: Bedrock geometry 1.8–1.21 (box and per-face
UV, mirror, inflate, rotated cubes, locators), animation 1.8.0 (linear / catmullrom / step; no Molang). Caps per profile
(instances 2 / 6 / 12 / 24, quads 2 048 / 12 000 / 32 000 / 65 536, bones 64 / 256 / 768 / 1 536, draws 8 / 24 / 48 /
96); below `lod(fallbackBelow 24, reducedBelow 96)` px the fallback / reduced rate takes over. Lab: `/vfxsample models
satellite|station|planet|animated|creature|portal|lighting|lod|hero|stress <n>|stop` (also under `celestial models`).
Tests: `./gradlew testModels`, `xvfb-run -a ./gradlew testModelsGame`.

## Parts

1. [Sky Objects & Blockbench Integration (0.17.0 Experimental)](#part-1--sky-objects--blockbench-integration-0170-experimental) — from `MODELS-0.17.0.md`

---

## Part 1 — Sky Objects & Blockbench Integration (0.17.0 Experimental)

Engine **0.17.0**, VFX Sample **1.17.0**. Custom 3D models made in Blockbench (Bedrock / GeckoLib style
`.geo.json` + `.animation.json`) rendered as **sky objects**: textured cubes with bone hierarchies, pivots, named
animation clips, sockets, directional lighting, emissive and translucent materials, self-occlusion, angular size,
orbits and anchors, level of detail with authored fallbacks, and per-profile budgets. One new sky-object type,
`SkyModel`, in the existing sky objects pipeline. No new packet, no new framebuffer, no entity, no collision, no chunk.
GeckoLib is **not** required (the files are read by the engine). Public API: additive only.

Related chapters: [SKY-0.16.2.md](SKY_ATMOSPHERE.md#part-4--sky-engine-0162--visual-refinement-experimental) (composition, motion and anchors), [CELESTIAL-0.16.9.md](CELESTIAL.md#part-2--advanced-celestial-rendering-0169-experimental)
(analytic bodies), [CEU-PERSONALIZADO.md](SKY_ATMOSPHERE.md#part-3--custom-sky-engine-arquitetura-014-e-015) (sky images, impostors and the texture cache).

### Downloads (experimental, pinned)

Not a release. Links pinned to commit `fb29a07`:

| File | SHA-256 |
|---|---|
| [calamidade_awakening-0.17.0.jar](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/fb29a075cf24f9086a0339c0df523e788752a51c/dist/calamidade_awakening-0.17.0.jar) | `2f52a6075782e4834a2a04613d80147c1ece50bfef5316ae22c2c46a829801a2` |
| [vfx-sample-1.17.0.jar](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/fb29a075cf24f9086a0339c0df523e788752a51c/dist/vfx-sample-1.17.0.jar) | `9ee90ba2afa107919da1c88fc502cdcf2b3242a7444e2974cce45533aff077a6` |

Minecraft 1.21.1, NeoForge 21.1.267, Java 21, RimuLib 1.3.0; VFX Sample 1.17.0 needs engine `[0.17.0,0.18.0)`.

### 1. Functional overlap audit

Done before writing code (AGENTS.md rule 13). For each need: does it already exist, can it be composed, extended, or
does it need new infrastructure?

| Need | Existing system | Decision |
|---|---|---|
| Sky objects with direction, angular size, order, priority, opacity, daylight, weather, atmosphere veil, horizon, coverage layer | `SkyObjectsFrame` (candidates from effects, world events and profiles; `SkyObjectsMath.select` / `drawingOrder`; coverage and front layers), `sky_objects.glsl` (`caObjPixel`) | **Extended.** `SkyModel` is one more candidate type in the same frame, drawn in the same order between images, impostors, stars, nebulae and celestial slots; its shader composes through the same `caObjPixel`. |
| Orbits, following, satellites, parent anchoring, hierarchy visibility | `SkyMotion`, `SkyAnchor`, `SkyMotionMath.resolve` | **Reused and extended.** Models take a `SkyMotion`; `SkyAnchor.socket(id, bone)` attaches a follower to a bone or locator of a model (`SkyMotionMath.Node.sockets`). |
| Textures (async decode, premultiplied alpha, VRAM budget, upload budget, reload) | `SkyTextures` | **Reused.** Albedo and emissive maps are ordinary sky textures: counted in the same memory and upload budgets, released on reload. |
| Per-frame data to a shader | `DataTexture` (RGBA32F rows) | **Reused.** Bone matrices (3 texels per bone) in one upload per frame. |
| Far / small representation | `SkyImpostor` (pre-rendered views), `SkyImage` | **Reused.** A model's fallback is an authored impostor or image, drawn by the existing sprite batch. |
| Timeline control | `Timeline` tracks and phases | **Reused.** Model params (direction, size, orientation, opacity, light, emission) and animation time / weight read tracks and phases. |
| Light from the sun, the moon or another sky object | `CelestialFrame.anchor`, sky image ids | **Reused** (`SkyModel.light(SkyAnchor)`). |
| Quality profiles, F7 | `FrameLimits`, `PerfOverlay` | **Extended** with model caps (`ModelMath.Caps`) and two F7 lines. No existing budget raised. |
| Socket as a world point for other effects | `Point` | **Extended** with `Point.skySocket(model, bone, distance)` (explicitly camera-relative). |
| Bedrock geometry / animation parsing, baking, pose evaluation, GPU skinning, model depth, model LOD and admission | none (GeckoLib not a dependency; `AnchorCache` reads entity poses, not files) | **New**: `api/ModelGeometry`, `api/ModelClips`, `api/ModelMath` (pure), `api.v1.Model`, `api.v1.SkyModel`, `client/SkyModels`, core shader `sky_model`. |
| A per-model framebuffer, a model entity, a separate "space" render pass, mandatory GeckoLib | — | **Rejected.** |

### 2. Supported files (exact subset)

#### Geometry (`.geo.json`)

- `format_version` **1.12.0 or later** with `"minecraft:geometry": [...]` (what Blockbench exports for *Bedrock
  Entity*, *Bedrock Block* and *GeckoLib Animated Model* projects), and the legacy **1.8.0 / 1.10.0** layout
  (`"geometry.name": {...}` at the root; `texturewidth` / `textureheight`). A file with several geometries: the first,
  or the one named by `Model.Builder.identifier` (with or without the `geometry.` prefix).
- `description.texture_width` / `texture_height` (1..8192; default 64). `visible_bounds_*` are ignored (the engine
  computes the bounds).
- Bones: `name`, `parent`, `pivot`, `rotation`, `mirror`, `inflate`, `cubes`, `locators` (array or
  `{offset, rotation}`). Parents may appear after children; unknown parents, duplicate names and cycles are errors.
- Cubes: `origin`, `size` (0..4096; a zero side makes a plane that keeps its two faces), `inflate`, `pivot`,
  `rotation` (any angle, all three axes), `mirror`, and either **box UV** (`"uv": [u, v]`, Java `ModelPart` layout, mirror
  flips and swaps east/west) or **per-face UV** (`"uv": {"north": {"uv": [u, v], "uv_size": [w, h]}, ...}`; negative
  sizes flip; a face without an entry is not drawn; mirror does not apply).
- Skipped with a logged warning: `poly_mesh`, `texture_meshes`, `binding`, per-face `material_instance`, legacy
  inheritance (`geometry.a:geometry.b`).
- Limits: 256 bones, 4096 cubes (so at most 24 576 faces), 64 locators, 4 MiB of text.
- Coordinate conversion (pinned by `testModels`): Bedrock x is mirrored into model space (as GeckoLib does), rotations
  apply as `Rz · Ry · Rx` with x and y negated; a bone is `T(pivot + position) · R · S · T(−pivot)` under its parent. The
  model's **front is its north face (−z)**.

#### Animations (`.animation.json`)

- `format_version` 1.8.0 (`"animations": {...}`). Per clip: `loop` (`true`, `false`, `"hold_on_last_frame"`),
  `animation_length` (else the last keyframe), bones with `rotation`, `position`, `scale` as a constant (number or
  vector), `{"vector": ...}`, or keyframes `"time": value | {"pre", "post", "vector", "lerp_mode"}`.
- Interpolation: `linear`, `catmullrom`, `step`; other modes play as linear (warning). Up to 64 clips, 512 keyframes
  per channel, 3600 s.
- **Molang is not evaluated**: an expression counts as 0 (warning). Ignored with a warning: `anim_time_update`,
  `blend_weight`, `start_delay`, `loop_delay`, `sound_effects`, `particle_effects`, `timeline`, `relative_to`.
- A clip is named by its full name (`animation.station.spin`) or its last part (`spin`). Tracks of bones the geometry
  does not have are ignored (reported once).

#### Not required / not supported

`.bbmodel` is not read (export the geometry and animations from Blockbench). No GeckoLib runtime, no Molang, no
per-face materials, no poly meshes, no inverse kinematics, no animation controllers.

### 3. API

```java
// Declare models once (static final): the client caches one loaded asset per Model instance.
static final Model STATION = Model.of("mymod:geo/station.geo.json")       // geometry under geo/, not models/
    .texture("mymod:textures/sky/station.png")
    .animations("mymod:animations/station.animation.json")
    .material(Model.Material.builder().emissive("mymod:textures/sky/station_glow.png").emission(0xffffd8a0, 1.6f)
        .bones("ring", "beacon*").build())                                 // by bone name or prefix; children inherit
    .material(Model.Material.builder().surface(Model.Surface.TRANSLUCENT).opacity(.7f).bones("dome").build())
    .build();

Effects.models(ID,                                                         // after register and timeline; up to 4
    SkyModel.of(STATION).direction(-30, 38).size(32).orientation(20, -15, 0)
        .animate(Model.Animation.loop("spin").build())
        .fallback(SkyImpostor.of("mymod:station").build())                 // or fallback(SkyImage)
        .id("station").build(),
    SkyModel.of(SHIP).size(5)
        .motion(SkyMotion.follow(SkyAnchor.socket("station", "dock")).build()).build());
```

- **`Model`** (asset, independent of placement): geometry, base texture (required), animations, filter
  (`PIXEL` default / `SMOOTH`), up to 7 extra materials. `Model.Material`: texture, emissive map, filter, surface
  (`OPAQUE`, `CUTOUT` alpha < 0.5, `TRANSLUCENT` bounded: after the opaque groups, depth-tested, no depth write,
  unsorted), `lit`, `tint`, `emission(argb, intensity ≤ 16)` (with an emissive map: the map's color; without: the albedo
  glows), `opacity`, `bones(...)`.
- **`Model.Animation`**: `play` (the file's loop mode), `loop`, `once`, `hold`; `speed` (±16), `offset` (clock shift,
  ±3600 s), `weight` (blended: rotation and position add, scale multiplies), `timeTrack` (a track's value is the clip time
  in seconds: timeline-controlled playback, scrubbing), `weightPhase`. Several animations per model; each instance has
  its own clock.
- **`SkyModel`** (placement): `direction`, `size` (angular diameter of the bounding sphere, ≤ 160°), `orientation`
  (yaw, pitch, roll), `spin`, `facing` (`VIEWER`: the front toward the camera, the top toward the zenith; `WORLD`: the
  model's axes on its object frame, so a planet keeps its north wherever it is; `PATH`: the front along its motion),
  lighting (`SUN` default, `light(SkyAnchor)`, `light(az, el)`, `unlit()`), `lightColor`, `ambient`, the sky-object
  reactions (`celestial`, `brightness`, `opacity`, `atmosphere`, `darkening`, `daylight`, `horizon`, `order`),
  `priority` (admission), `id`, `motion`, `clock`, `animate`, `fallback`, `lod(fallbackBelow, reducedBelow)` (pixels,
  default 24 / 96), `track(Param, track)`, `weightPhase`.
- **Hosts**: `Effects.models(id, ...)` (effects and world events, ≤ 4 per effect), `SkyProfile.StateBuilder.models(...)`
  (constant models; their animations run on the world clock).
- **Sockets**: `SkyAnchor.socket(id, bone)` (a follower attaches to a bone pivot or a locator of the model with that
  id, in sky space), `Point.skySocket(model, bone, distance)` (a world point for other effects: the camera position plus
  the socket's direction × `distance` blocks; client-side, visual only).

#### Coordinate spaces (explicit boundaries)

| Space | Meaning | Where |
|---|---|---|
| Model space | Bedrock pixels after the x mirror; rest pose | `ModelGeometry`, the static mesh |
| Pose space | Model space after the bone animation | `ModelMath.Pose` |
| Object frame | The model's sky frame (fixed, celestial or its `SkyMotion` frame) | `SkyObjectsMath.frame`, `SkyMotionMath` |
| Sky space | Camera-relative, the model's bounding sphere centered on its direction at radius 50, scaled to its angular size | `ModelMath.skyPlacement` |
| World space | Only through `Point.skySocket`: camera + direction × distance (never a real position of the model) | `StageScene.point` |

Sky sockets are **directions**, not world positions: the model is at infinity, and its size is angular. A future
cinematic or in-world model host can reuse `Model`, `ModelGeometry`, `ModelClips` and `ModelMath` (all independent of
the sky) with its own placement.

### 4. Architecture and rendering

1. **Candidates**: `StageScene`, `WorldEventsClient` and `SkyProfilesClient` add `SkyModel` candidates with their
   sampled state (now and one tick ahead for `PATH`). `SkyObjectsFrame` selects them by importance (cap: twice the
   profile's instances + 4), resolves motion (sockets included) and orders them with every other sky object.
2. **Loading** (`SkyModels`, worker thread): read, parse, validate and bake each `Model` once (identity cache) on
   `Util.backgroundExecutor`; the render thread uploads finished meshes into a static `VertexBuffer`, at most 98 304
   vertices per frame (one asset always passes). The CPU mesh is then dropped. Missing / invalid files: logged once,
   `FAILED`, the fallback shows. Unused assets are freed after 1200 frames; everything on resource reload and on
   leaving the world.
3. **Plan** (per frame, only when a model is visible): placement (`ModelMath.skyPlacement`), frustum cull of the
   bounding sphere, apparent size in pixels, admission (`ModelMath.admit`: priority, then size; instances, quads and
   draws demote to the fallback or hide; bones demote to the reduced rate, then freeze the last pose), pose evaluation
   only for admitted animated models (reduced ones every 4th frame, staggered), light direction, one bone-row upload.
   Models shown as fallbacks become ordinary sprites (`SkyImpostor` / `SkyImage` state from the model's direction,
   size and opacity) drawn by the existing batch.
4. **Draw**: one draw call per material group (opaque and cutout first, translucent after), plus one depth-only
   pre-pass while the model fades (so a fading model shows only its outer surface), with the shared quad index buffer.
5. **Depth**: at `AFTER_SKY` the main depth buffer holds no world depth (the level clears it before the sky, the sky
   writes none). The engine clears it before the first model, gives each model its own `glDepthRange` slice (later in
   the drawing order = nearer, so the painter order between sky objects holds) and clears it after the last one, so the
   world draws exactly as before. The vertex shader writes a depth linear in the distance across the model's bounding
   sphere: self-occlusion works at any angular size, without far-plane clipping. No framebuffer is created.
6. **Coverage layer**: models are drawn into the existing coverage layer without depth, so the sky and atmosphere
   passes see their silhouette (exact) and their light (approximate where a model overlaps itself).

#### Lighting and materials

`sky_model.fsh`: albedo (unpremultiplied from the cache) × tint; if lit, `ambient × ambientColor + lightColor ×
intensity × max(n·l, 0)` with a two-sided normal; emission (emissive map × color × intensity, or the albedo × emission);
then `caObjPixel` (daylight, darkening, atmosphere veil, horizon fade, opacity, premultiplied). `SUN` uses the drawn
sun's direction (a fixed upper direction without a day cycle); `light(SkyAnchor.object(id))` uses a sky image or model
with that id.

### 5. Budgets and performance rules

| Profile | Instances as geometry | Quads | Animated bones posed / frame | Draw calls |
|---|---|---|---|---|
| LOW | 2 | 2 048 | 64 | 8 |
| BALANCED | 6 | 12 000 | 256 | 24 |
| HIGH | 12 | 32 000 | 768 | 48 |
| ULTRA / test | 24 | 65 536 | 1 536 | 96 |

- Tiers by apparent diameter with 15 % hysteresis: **FULL** (≥ `reducedBelow`, 96 px), **REDUCED** (animation every
  4th frame), **FALLBACK** (< `fallbackBelow`, 24 px, with a fallback), **HIDDEN** (< 1.5 px without a fallback, culled,
  or over the budget without a fallback).
- A model without animations costs no bone evaluation (rest pose). Bone rows ≤ 2048 per frame.
- Textures share `SkyTextures`' VRAM and per-frame upload budgets; meshes are 36 bytes per vertex (F7 shows the total).
- Inactive cost: with no visible model nothing is planned, uploaded, cleared or drawn (one empty check per frame), no
  asset is loaded and no depth clear happens.
- F7 (sky page): `Sky models: full · reduced · fallback · hidden · culled · pending · demoted` and `Model cost: quads ·
  bones posed · draws · meshes (KiB) · uploads · invalid`, plus the last problem.

### 6. Model Laboratory (VFX Sample 1.17.0)

`/vfxsample models <demo>` (also `/vfxsample celestial models <demo>`; same lifecycle as every celestial demo), `stress
<1..48>` (four mixed models per effect), `list`, `stop`, `reset`. Six original models, regenerated byte-identical by
`python3 scripts/make_model_lab_assets.py` (geometry, clips, textures, emissive maps, baked far images, two impostors):

| Model | Bones | Cubes | Faces | Locators | Clips | Shows |
|---|---|---|---|---|---|---|
| `satellite` | 5 | 9 | 54 | `dock`, `beacon` | `idle`, `deploy` (hold), `blink` (step) | box UV with mirror, emissive lamp |
| `station` | 4 | 25 | 150 | `dock` | `spin` | spinning ring, translucent dome, emissive windows |
| `planet` | 3 | 47 | 202 | — | `turn` | voxel world, translucent clouds and tilted rings |
| `orrery` | 4 | 38 | 228 | `spark` | `spin`, `pulse` (catmull-rom) | nested gimbals on three axes, unlit emissive core |
| `leviathan` | 9 | 17 | 102 | `mouth` | `swim` (chain), `roar` (once) | six-segment chain, fins, emissive markings |
| `portal` | 4 | 26 | 148 | `center` | `open` (hold), `swirl` | emissive runes, translucent glowing vortex planes |

| Demo | What to look at |
|---|---|
| `satellite` | panels turning, dish sweeping, beacon blinking; deploy held |
| `station` | the ring spinning; a satellite docked to its `dock` socket follows it |
| `planet` | `WORLD` facing (its axes stay fixed), sun-lit day/night sides, clouds and rings |
| `animated` | blended `spin` + `pulse`; a clip scrubbed by a timeline track; a quarter-speed clip |
| `creature` | a leviathan crossing the sky with `PATH` facing, swimming, roaring once after 3 s |
| `portal` | opening (held clip), swirling, growing with a `SIZE` track; unlit + emissive |
| `lighting` | the same planet lit by the sun, a fixed amber direction, a lamp image (`light(SkyAnchor.object)`), unlit |
| `lod` | stations at 2°, 6°, 20°, 45°: fallback impostor, reduced animation, full |
| `hero` | a 70° station (priority 100), its docked satellite, a leviathan orbiting it (`SkyMotion.satellite`) |
| `stress <n>` | n models for admission, demotion and F7 |

Morning (`/time set 2500`) shows the sun-lit sides best.

#### Blockbench export guide

1. New project: **Bedrock Entity** (or **GeckoLib Animated Model**). Model with cubes and bones; use box UV or per-face
   UV; keep the front of the model facing **north** (−z, Blockbench's front view).
2. Texture: paint or import a PNG (any size up to 8192, power of two not required); export it to
   `assets/<ns>/textures/...`. For glow, paint a second PNG with the glowing pixels only (black/transparent elsewhere)
   and pass it as a material's `emissive`.
3. *File → Export → Export Bedrock Geometry* (or GeckoLib's *Export Geo Model*) to `assets/<ns>/geo/<name>.geo.json`.
   **Not under `models/`**: Minecraft parses every JSON there as a block model and logs errors.
4. Animate in the *Animate* tab; *Animation → Export Animations* to `assets/<ns>/animations/<name>.animation.json`.
   Use linear, catmull-rom or step keyframes; avoid Molang (it counts as 0).
5. Add locators (right-click a bone → *Add Locator*) where other objects should attach (`SkyAnchor.socket`,
   `Point.skySocket`); a bone name works too (its pivot).
6. Name the bones that need another material (glass, glow) and list them in `Model.Material.bones(...)` (a trailing `*`
   matches a prefix; child bones inherit their parent's material).
7. Optional far fallback: an image (`SkyImage`) or an impostor (`SkyImpostor`, `scripts/gerar_impostor.cjs` or the
   baking code of `scripts/make_model_lab_assets.py`).
8. Check: `/vfxsample`-style command or your effect, F7 for tiers and problems; the log names any skipped feature.

### 7. Tests

- `./gradlew testModels` (pure, part of `checkBudget`): geometry parsing (modern, legacy, multi-geometry, warnings,
  planes, bake and groups), box and per-face UV with mirror, rest pose, animated pose, sockets, parent scale, blending,
  clip loop modes, linear / step / catmull-rom, Molang fallback, missing bones, invalid files (16 cases), sky placement
  (center, angular size, `VIEWER` / `WORLD` / `PATH`, yaw, object frames), pixels, budgets per profile, size tiers and
  hysteresis, admission and demotion, bones reduced then frozen, staggered reduced updates, socket anchors in the
  motion hierarchy, the public API, shader wiring, F7 keys and every bundled VFXSample asset (parses without warnings,
  every animated bone exists, within LOW's quad cap).
- `xvfb-run -a ./gradlew testModelsGame` (needs `testGame` and the vfx-sample built): inactive cost, every demo (tiers,
  image change, capture, release), the `dock` sky socket, a missing and an invalid geometry (fallback shown), a
  resource reload, celestial compatibility, and the four profiles under `models stress 48`. Report in
  `run/test-models/calamidade-models.txt`.

### 8. Measured results (software rendering)

`xvfb-run -a ./gradlew testModelsGame`, 2026-12-03: **71 checks passed, 0 failed**. 1280 × 720, HIGH unless noted,
Mesa **llvmpipe (software rendering on the CPU)**, no physical GPU. Frame times are trends of this machine's CPU
rasterizer (the whole frame, world included), not GPU costs; counters are exact.

| Demo | Geometry (full + reduced) | Fallback | Quads | Bones posed | Draws | Mesh memory | Frame median / p95 |
|---|---|---|---|---|---|---|---|
| idle, before the lab | 0 | 0 | 0 | 0 | 0 | 0 | 19.73 / 24.12 ms (warm-up) |
| `satellite` | 1 + 0 | 0 | 54 | 5 | 2 | 5 KiB | 18.38 / 22.58 ms |
| `station` | 1 + 1 | 0 | 204 | 9 | 5 | 22 KiB | 18.41 / 22.41 ms |
| `planet` | 1 + 0 | 0 | 202 | 3 | 3 | 44 KiB | 18.74 / 22.24 ms |
| `animated` | 3 + 0 | 0 | 684 | 12 | 6 | 69 KiB | 19.27 / 23.36 ms |
| `creature` | 1 + 0 | 0 | 102 | 9 | 2 | 80 KiB | 17.86 / 21.50 ms |
| `portal` | 1 + 0 | 0 | 148 | 4 | 2 | 74 KiB | 19.69 / 24.62 ms |
| `lighting` | 4 + 0 | 0 | 808 | 0 (static) | 12 | 49 KiB | 19.21 / 23.73 ms |
| `lod` | 2 + 1 | 1 (impostor) | 450 | 12 | 9 | 65 KiB | 19.88 / 23.35 ms |
| `hero` | 2 + 1 | 0 | 306 | 18 | 6 | 71 KiB | 19.67 / 24.40 ms |
| idle, after the lab | 0 | 0 | 0 | 0 | 0 | — | 12.51 / 16.41 ms |

`models stress 48` per profile (looking up; about half of the models are behind the camera):

| Profile | In view: geometry / fallback / demoted | Culled | Quads | Bones | Draws | Frame median / p95 | Alloc / frame |
|---|---|---|---|---|---|---|---|
| ULTRA | 24 / 0 / 0 | 24 | 3 096 | 32 | 44 | 16.53 / 24.38 ms | 229 KB |
| HIGH | 11 / 0 / 0 | 17 | 1 320 | 18 | 20 | 13.41 / 20.59 ms | 188 KB |
| BALANCED | 5 / 0 / 0 | 11 | 586 | 5 | 9 | 12.92 / 15.95 ms | 168 KB |
| LOW | 2 / 2 / 2 | 4 | 282 | 5 | 4 | 13.56 / 17.67 ms | 166 KB |

Reading: with the idle frame after the lab as the baseline (12.5 ms), the 48-model ULTRA stress costs about 4 ms of
median on the CPU rasterizer and BALANCED / LOW are within noise; a single demo costs less than the frame-to-frame
noise. Every stress run stayed within its caps; LOW demoted the models past its two instances to their impostors. The
other checks: inactive cost (nothing planned, loaded, uploaded or drawn before the lab and after it), 17 command paths,
the `dock` sky socket (2.6° from the station's center, unit direction; an unknown socket is null), a missing and an
invalid geometry (`FAILED`, problem reported, fallback image shown, the frame unaffected), a resource reload (assets
released and loaded again), and celestial compatibility. Captures: `run/test-models/screenshots/`.

### 9. Limitations

- Molang, animation controllers, poly meshes, per-face materials, IK and `.bbmodel` are not supported (section 2).
- Translucent groups are not sorted (bounded: one model's translucent faces over its opaque ones); overlapping
  translucent faces of one model may show in file order.
- The coverage layer gets a model's silhouette exactly but its color approximately where it overlaps itself (no depth
  there).
- Negative scale keyframes (mirroring a bone by animation) are not compensated: their faces may shade with flipped normals.
- Sky sockets used as anchors or points read the model's pose of the previous frame (one frame of latency while
  animated); an unknown socket attaches at the model's center (`SkyAnchor.socket`) or resolves to nothing
  (`Point.skySocket`), reported once.
- Fallbacks are authored: the engine does not render impostors from a model at run time.
- Candidate selection (twice the profile's instances + 4, by importance) happens before frustum culling, as for the
  other sky objects: with far more models than that, a model in view can be left out while one behind the camera is
  counted (seen in `stress 48`: 5 of the 16 BALANCED candidates were in view). Real scenes use a few models; a
  view-aware selection is future work.
- Profile models (`SkyProfile`) use constant states (no tracks); their animations run on the world clock.
- Inherited from the celestial work (recorded, not changed here): the sky image pipeline's per-frame allocation grows
  with visible images; analytic bodies' orientation is billboard-relative; profile replacements cannot animate tracks;
  a replaced sun or moon cannot take its light from another object.
- No shaderpack compatibility (as for every engine shader). The timings above come from a CPU rasterizer and do not
  predict a physical GPU.

Next milestone: **Synthetic Space & Cinematics** (a cinematic model host that reuses `Model` / `ModelClips` /
`ModelMath` with camera-space placement).
