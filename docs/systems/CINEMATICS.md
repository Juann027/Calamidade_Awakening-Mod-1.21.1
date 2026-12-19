# Cinematics & Synthetic Space

> **Canonical system chapter** (since 0.17.2). It consolidates the former chapters `CINEMATIC-0.17.1.md`, kept verbatim below as numbered parts (older parts are in Portuguese and are not translated, per the language policy). The old file names remain as short redirect pages.

## At a glance

- **Use it for:** synthetic space scenes with their own scale and camera — a flight to a planet, a creature crossing from the sky into the world, a portal into another environment, a ship docking.
- **Public API:** `CinematicScene`, `CinematicObject`, `CinematicPath`, `CinematicCamera`, `CinematicWindow` (`Effects.cinematic`), `Point.cinematic`.
- **Engine code:** `client/CinematicFrame` inside `SkyObjectsFrame` (sky, near-world and window stages), core shader `cinematic_window`; scene camera played through RimuLib's `FilmApi` by `client/StageFilms`; pure core `api/CinematicMath`.
- **Tests:** `./gradlew testCinematic` (also in `checkBudget`), `xvfb-run -a ./gradlew testSpaceGame`.
- **Lab:** `/vfxsample space <demo>` (also `/vfxsample celestial space <demo>`).
- **Related:** [Models & Blockbench](MODELS.md), [Celestial Rendering](CELESTIAL.md), [Integration](INTEGRATION.md) (`AddonLayers.film`), [RimuLib boundaries](../RIMULIB.md).

## Actor shots and protected audiences (0.22.0)

Use actor shots for the special moments that should read as third-person cinema: a stand-off, a domain opening,
a supreme attack or a boss entrance. The camera is placed on the instance's two actors every frame: the player who
cast it (`withCaster`) and the entity it is placed on (`Placement.on`). It is not aimed at scene objects.

```java
var camera = CinematicCamera.builder().collision()
    .shot(Shot.actors(ActorFraming.twoShot().push(.8)).fov(40).ticks(0, 36).build())
    .shot(Shot.actors(ActorFraming.overShoulder(Actor.CASTER)).ticks(36, 68).build())
    .shot(Shot.actors(ActorFraming.overShoulder(Actor.ANCHOR).side(-1)).ticks(68, 96).build())
    .shot(Shot.actors(ActorFraming.hero(Actor.CASTER).arc(-25)).fov(52).ticks(96, 160).blend(8).build())
    .build();
Effects.start(id, level, Placement.on(target).withCaster(player));
```

- Kinds: `twoShot` (both in profile, below eye level), `overShoulder`, `hero` (low three-quarter angle),
  `closeUp` (eyes) and `reveal` (wide and low). `push`, `arc`, `lift` and `distance` animate or scale each shot over
  its window. Distances scale with the subject's height, so an 18-block boss is framed ten times farther away.
- The 180-degree rule holds when shots keep their default side. A reverse over-the-shoulder on the other actor uses
  `side(-1)`, as in the example. A missing actor falls back to the other one, then to the scene origin.
- Actor shots need an anchored scene with at least one object (an empty pivot works). Other kinds still use scene units.
  With `collision()`, the block ray starts at the actors' focus, not the player's eye.
- `CinematicCamera.Builder.protectAudience()` cancels damage to the players the camera holds (the caster, or every
  recipient at the start with `Audience.EVERYONE`) until the last shot ends. A hit from the instance's own cues lands
  and ends that player's protection. Damage that bypasses invulnerability (void, `/kill`) always lands. Players who join
  late are not held, matching the client, which gives the camera only within 8 ticks of the start.
- A scene with actor shots plays on the native camera by default, with no film card. `-Dcalamidade.nativeCamera=false`
  sends it back to the RimuLib film. A player who turned automatic films off keeps their own view either way.
  Protection still applies to them.
- Mods with their own clock, such as the RespectCraft Finisher Engine, use `ActionDirector` (below). Actor shots are
  for effects that run on Calamidade's own timeline.

Lab: `/vfxsample camera faceoff`, `/vfxsample camera domain` and `/vfxsample camera arrival` while looking at a mob
within 32 blocks. `arrival` pulls every player in range and holds them safe. The domain is an original design (the
Verdigris Orrery), not a copy of any series.

| Need | Status | Where |
|---|---|---|
| Two-actor framing (shot grammar) | (d) new pure math | `ActorFraming`, `api/ActorFramingMath` |
| Following live entities | (c) extension | `Shot.Kind.ACTORS` reads the caster and anchor already sent with the start packet |
| Timing, blends, FOV, motion, shake | (a) exists | `CinematicCamera` shot windows, `CameraTrack` |
| Who gets the camera | (a) exists | `Audience`, RimuLib `FilmApi` |
| Invulnerability during the camera | (c) extension | `protectAudience()`, server damage guard in `StageNetwork` |
| Impact frames, lights, particles | (a) exists | `ImpactFrame`, `Light`, `ParticleEmitter` |

No packet changed. The protocol identifier changes with the version.

## Camera ownership for other mods (0.22.0)

`ActionDirector` (client) lets another mod drive a third-person camera on its own clock while the engine owns
everything around it: third person, wall collision, shake, zoom pulses, letterbox bars and restoring the player's view.
RespectCraft's Finisher Engine uses it, so a finisher and a Calamidade effect never fight over the camera.

```java
handle = ActionDirector.claim("respectcraft:finisher", ActionDirector.FINISHER, partial -> {
    double[] o = pose.offset(yaw);  // ActionCamera or any other placement
    return new ActionDirector.Frame(ax + o[0], ay + o[1], az + o[2], ax, ay + pose.lookHeight(), az, pose.roll(), pose.fov());
});
ActionDirector.shake(.6, 8);  // hit keyframe
ActionDirector.zoom(.85, 10); // punch in
handle.release();             // end, cancel, death
```

- The highest priority claim drives the camera (`FINISHER` 300, `EVENT` 200, `EFFECT` 100); the newest wins a tie.
- While a claim is live no effect film starts, and a playing film stops when the claim takes the camera.
- Walls between the focus and the camera pull the camera in, a quarter block clear of the wall.
- Shake and zoom also work without a claim, on the player's own view. Shake follows the screen effect setting.
- Logout and world changes release every claim. Release yours when the scene ends, is cancelled or the player dies.
- Only participants claim; spectators keep their own view.

| Need | Status | Where |
|---|---|---|
| Camera placement on an external clock | (a) exists | `ActionCamera` math, the claimant's own track |
| One camera owner, priorities | (d) new | `ActionDirector`, `api/ActionDirectorState` |
| Third person, collision, restore | (c) moved | from RespectCraft's finisher camera into `client/ActionDirectorDriver` |
| Shake, zoom pulse, letterbox | (c) moved | same driver; bars drawn like the scene bars |
| Native placement | (a) exists | Camera.setup mixin (`NativeShot.View`) |

## External action cameras (0.21.1)

Use `ActionCamera` when another mod owns the camera and the scene clock. RespectCraft uses
this path for its Finisher Engine. Keep the synced anchor, yaw and animation age, including
partial ticks. Sample once per world camera setup. Do not also start a film.

```java
var a = new ActionCamera.Pose(68, 2.85, 1.28, 1.1, .88, 4);
var b = new ActionCamera.Pose(114, 3.2, .9, .8, .92, -4);
var shot = ActionCamera.segment(a, b, age, 25, 43, 3, ActionCamera.Move.WHIP);
double weight = ActionCamera.weight(age, 140, 6, 10);
var pose = ActionCamera.fromView(shot, actorYaw, dx, dy, dz, weight);
double[] offset = pose.offset(actorYaw);
```

Here dx, dy and dz are the current gameplay camera position minus the anchor in blocks.
The example holds through tick 40 and pans over the last three ticks. CUT switches at the
destination tick. PUNCH moves early in the travel interval. SPIN preserves authored turns,
while other modes use the shortest arc. Negative travel uses the entire segment.
Use the offset for collision against the focus, then blend vanilla yaw toward the focus
with ActionCamera.angle. Apply the FOV multiplier once. Restore immediately on cancellation,
death, world change or logout. Only participating views should call the adapter.

## Advanced camera in 0.21.0

The engine samples one scene pose for both the default RimuLib player and the opt-in native player.
RimuLib FilmApi already provides ownership, cuts, sweeps, skipping and restoration. Calamidade
already provides the effect timeline, targeting, follow, orbit, FOV, roll, cuts and shot blending.
The new layer handles shot-local channels. It sends no per-frame network messages.

```java
var rest = new CameraTrack.Frame(0,0,0, 0,0,0, 0,0,0);
var close = new CameraTrack.Frame(2,1,-3, 0,0,4, -6,.15,.1);
var ease = CameraTrack.bezier(.42,0,.58,1);
var move = CameraTrack.builder().key(0,rest,ease)
    .key(60,close,ease).key(80,close,ease)
    .key(150,rest,CameraTrack.smoothDamp(7)).build();
var camera = CinematicCamera.builder().collision()
    .shot(CinematicCamera.Shot.fixed(0,1,10).lookAt("core")
        .motion(move).vibration(.5,1,24).ticks(0,150).build())
    .shot(CinematicCamera.Shot.orbit("moon",9,12,24).lookAt("moon")
        .lead(4).ticks(150,240).blend(20).build()).build();
```

Attach this camera to a scene with objects named core and moon and a 240-tick effect.
Every shot starts its own motion clock. Target changes use another shot with a cut or blend.
An object lead predicts scene transforms, up to 40 ticks ahead. Animated sockets use their latest pose.
Position offsets are in scene axes. Angular offsets and FOV deltas use degrees.
The last two channels are shake amplitude and letterbox height per edge (fraction of GUI height).
The bars follow HUD visibility. Shake respects motion and screen effect settings.

- Up to 64 keys per track. Repeat a pose to hold it. The incoming curve controls interpolation.
  Use linear time (`t -> t`), Bezier, Hermite, damped spring or critically damped SmoothDamp.
  Supply pure, deterministic curves. Overshoot weights are bounded to -2..3.
- Rotation offsets interpolate along the shortest quaternion arc. Use intermediate keys for long spins.
  Existing shot transitions keep their original blend rules.
- `CinematicPath.smooth().constantSpeed()` samples arc length 32 times per segment at construction.
  This redistributes intermediate key times. Use pathTimeTrack for pauses or reversal.
- `dollyZoom(10)` compensates vertical FOV as focus distance changes relative to 10 scene units.
  Lens limits are 10..130 degrees. A clipped camera can lose framing.
- `collision()` tests one block ray from player eye to the final anchored position with a quarter-block margin.
  It does not sweep a near-plane volume. Detached scenes leave the world camera in place.

### The Bacon Throne (VFX Sample 1.21.1)

Run `/vfxsample camera bacon` in a solo world with automatic films and the HUD enabled.
The crowned pig, animated head, rotating aureole and eclipse are synthetic objects.
The camera follows the caster's film. Nearby clients within the effect range (32 blocks)
can see the effect. The demo creates no mob, damage or block edits.
Stop early with `/vfxsample camera stop`. The normal duration is 320 ticks.

| Local ticks | Direction |
| --- | --- |
| 0–51 | Low tracking shot with two heartbeats |
| 52–111 | Eye close-up, red contour and halftone afterimage |
| 112–147 | Low angle ascent and dark anticipation |
| 148–194 | Sonic boom, monochrome strike, gold streaks, recoil and expanding halo |
| 195–221 | Orbit before the final cut |
| 222–319 | Gold accent, title, pig grunt and fade |

The seven impact grades are staggered. The post layer adds bloom, shake and radial blur.
The title uses the GUI and follows the local language. For a focused capture run
`./gradlew testSpaceGame -PbaconOnly=true` after building the sample and preparing the test world.

### Camera laboratory

Install the matching sample and enable automatic films. Use an open space facing north.
Run `/vfxsample camera <name>` and use `/vfxsample camera stop` before switching.
The laboratory shares the celestial demo slot. The following sequences last 240 ticks (12 seconds at 20 TPS).

| Command suffix | Demonstration |
| --- | --- |
| dolly / dollyzoom | Same move with and without lens compensation |
| orbit / tracking | Circular travel or anticipation of a moving satellite |
| handheld / whip | Breathing and sway or a fast pan with spring return |
| spring / keyframes | Compare overshoot with a Bezier approach, hold and damped return |
| impact | Directional recoil with distance falloff, light and particles |
| bossintro / ultimate | Crane and lateral approach, orbit, pullback and optional burst |

See `examples/vfx-sample/src/main/java/example/vfxsample/space/CameraLab.java`.
The in-game test runs every command and checks playback and release. The automatic benchmark
also includes ultimate. It collects screenshots and frame times without recording a video.

## 0.20.2 additions

A path already supports linear interpolation and smooth Catmull-Rom keys. Use a timeline to
control **when** the camera reaches each key. Values are path ticks, sampled at fractional scene ages.

```java
Timeline clock = Timeline.builder(120)
    .track("travel", Timeline.keyframe(0, 0), Timeline.keyframe(60, 40, Easing.SMOOTH),
        Timeline.keyframe(80, 40), Timeline.keyframe(120, 0, Easing.SMOOTH))
    .track("rise", Timeline.keyframe(0, 0), Timeline.keyframe(120, 6))
    .oscillator("pan", Timeline.Wave.SINE, 0, .45f, 80).build();
var shot = CinematicCamera.Shot.path(CinematicPath.linear()
        .key(0, 0, 2, 0).key(40, 0, 2, -20).build())
    .pathTimeTrack("travel").offsetTracks(null, "rise", null)
    .lookAt("planet").angleTracks("pan", null).build();
```

Register the clock on the scene effect and include an object named planet. The path holds for
20 ticks and returns while the camera rises. Offsets are in scene axes before aiming. Pan and
tilt are additive Minecraft degrees after aiming. Null axes preserve the underlying shot.
These layers also work on follow and orbit shots. FOV, roll and shot blends retain their own clocks.

Use `CinematicWindow.portal("gate", 2.6).planar()` with a fixed frame aligned to the anchor XY plane.
The mask intersects view rays with a two-sided disc. Crossing the plane leaves the window behind.
This is a synthetic view with no teleportation. Normal sky objects remain behind vanilla clouds.
Detached immersion hides vanilla clouds on the viewing client without changing video settings.
The full window remains visible with zero objects in view. Test with
`./gradlew testSpaceGame -PspaceClouds=true`.

Sample placement checks loaded terrain at creation time. Unloaded terrain and later block edits
can still intersect the scene. The sample domain uses a fixed origin and a 64-block effect range.
Use `/vfxsample space domain` and turn around, then `/vfxsample space stop`.

## Agent notes

Task guidance moved here from `AGENTS.md` and the `calamidade-efeitos` skill in 0.17.2 (load it only when working on this system).

### From AGENTS.md — Synthetic Space & Cinematics (0.17.1 experimental)

Use [docs/systems/CINEMATICS.md](#part-1--synthetic-space--cinematics-0171-experimental) before building a space scene, a camera flight to a planet, a
creature crossing the sky into the world, a portal into another environment or a ship docking. Reach for
`CinematicScene` (objects, hierarchy, orbits, paths, light, `ANCHORED` / `DETACHED` mode, `worldRange`), `CinematicObject`
(`model` / `image` / `impostor` / `empty`), `CinematicCamera` shots and `CinematicWindow`, hosted by `Effects.cinematic`,
instead of entities, a dimension, a second camera system or a new framebuffer. Scenes are drawn by `client/CinematicFrame`
inside the existing `SkyObjectsFrame`: sky stage (`AFTER_SKY`), near-world stage (`AFTER_BLOCK_ENTITIES`, real depth) and
window stage (`AFTER_TRIPWIRE_BLOCKS`, core shader `cinematic_window`). Models, sprites and bodies reuse `SkyModels` /
`SkySprites` and their caps. Pure math in `api/CinematicMath` (four coordinate spaces; children in the parent's model
frame). The camera is one RimuLib film (`StageFilms`); points for beams, lights and particles: `Point.cinematic`. Caps per
profile in `CinematicMath.caps`; no packet. Tests: `testCinematic` (in `checkBudget`), `xvfb-run -a ./gradlew
testSpaceGame`; lab `/vfxsample space <demo>` (also `/vfxsample celestial space <demo>`).

### From the effect skill — Synthetic space scenes and cinematics (0.17.1)

Chapter: `docs/systems/CINEMATICS.md`. A 3D space scene (planets with moons, stations, fleets, a creature crossing the sky,
a portal to another system) is a `CinematicScene` hosted by `Effects.cinematic(ID, scene)`. Never use entities, a
dimension, a second camera system or a new framebuffer for it. Building it:

- **Objects** (≤ 32): `CinematicObject.model(id, SkyModel)`, `image(id, SkyImage)` (also `SkyImage.body(solid)`),
  `impostor` and `empty` (pivots). Each takes `position` (scene units) or `fromSky(az, el, deg, distance)` (to hand a
  sky object over with `replaces("skyId")`), plus `orientation`, `spin`, `size` (diameter), `facing(PATH|CAMERA|TARGET)`,
  `parent(id[, bone])`, `orbit(radius, period, phase, inclination)`, `path(CinematicPath.smooth().key(tick, x, y, z)...)`
  and `track(Param, "track")`.
- **Coordinates**: axes x east, y up, z south. A child is placed in its **parent's model frame**: the parent's front
  is −z, and at yaw 0 the front points south.
- **Scene**:
  - `mode(ANCHORED)` (default): the origin is the effect center plus `origin(...)`, and walking gives parallax.
  - `mode(DETACHED)`: the scene has its own synthetic camera.
  - `worldRange(blocks)`: anchored models come down into the world with real depth.
  - `light("objectId")`, `lightColor`, `ambient`.
  - `window(CinematicWindow.full()|portal("obj", r).opennessTrack("open"))`.
- **Camera**: `CinematicCamera.builder().shot(Shot.follow|orbit|path|fixed(...).lookAt(...).fovTrack(...)
  .ticks(a, b).blend(n))`. It plays once, for the effect's duration, through RimuLib. Give camera scenes a one-shot
  timeline (no `sustain`).
- **Other effects**: beams, lights and particles on scene objects use `Point.cinematic("id"[, "bone"])`.

Caps (scenes 1 / 2 / 3 / 4, objects 12 / 24 / 32 / 32) come on top of the model and sprite caps. Lab: `/vfxsample space
orbit|approach|station|creature|portal|battle|hero|stress <n> [models|bodies|mixed]|stop`. Tests: `./gradlew
testCinematic`, `xvfb-run -a ./gradlew testSpaceGame`. Also new in 0.17.1: `Celestial.Solid.Builder.pole(az, el)`,
`SkyProfile.StateBuilder.timeline(timeline, period)`, and `SkyAnchor.object(id)` resolving models, impostors and
scene objects.

## Parts

1. [Synthetic Space & Cinematics (0.17.1 Experimental)](#part-1--synthetic-space--cinematics-0171-experimental) — from `CINEMATIC-0.17.1.md`

---

## Part 1 — Synthetic Space & Cinematics (0.17.1 Experimental)

Engine **0.17.1**, VFX Sample **1.17.1**. A **synthetic cinematic space**: scenes of models, images, analytic bodies,
impostors and empty pivots with positions, orientations, scales, hierarchy, sockets, orbits and paths, seen in real
perspective and parallax, at any size (a 3 block ship and a 10 000 000 unit planet in one scene), without chunks,
entities or a dimension. A scene has its own camera (played by RimuLib like every engine film), can show the world
around it, hand a sky object over to a scene object, come down into the world with real depth, or be seen through a
window (full immersion or a portal). Plus five celestial pipeline refinements recorded as limitations in 0.17.0.
**No new packet, no framebuffer, no entity, no dimension.** One new core shader (`cinematic_window`). GeckoLib is not
required. Public API: additive only. Everything is cosmetic: no collision, no gameplay.

Related chapters: [MODELS-0.17.0.md](MODELS.md#part-1--sky-objects--blockbench-integration-0170-experimental) (models, clips, LOD, caps), [CELESTIAL-0.16.9.md](CELESTIAL.md#part-2--advanced-celestial-rendering-0169-experimental)
(analytic bodies), [SKY-0.16.2.md](SKY_ATMOSPHERE.md#part-4--sky-engine-0162--visual-refinement-experimental) (sky composition, motion, anchors), [TIMELINE-0.7.md](TIMELINE.md#part-1--timeline-fases-trilhas-marcadores-e-sustain-07).

### Downloads (experimental, pinned)

Not a release. Links pinned to commit `c16ebb0`:

| File | SHA-256 |
|---|---|
| [calamidade_awakening-0.17.1.jar](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c16ebb0854fa9cb72f799ed0e5839dbbaf0f60ac/dist/calamidade_awakening-0.17.1.jar) | `1df02285acc03cea2d436b55f1a7fc0a2dbb795913cf7fa9851217ca70d35193` |
| [vfx-sample-1.17.1.jar](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/raw/c16ebb0854fa9cb72f799ed0e5839dbbaf0f60ac/dist/vfx-sample-1.17.1.jar) | `5e63fca4a72a4ea63be797b5741f29e411a0842f8ee8e8293c8f69a8465b3e4c` |

Minecraft 1.21.1, NeoForge 21.1.267, Java 21, RimuLib 1.3.0; VFX Sample 1.17.1 needs engine `[0.17.1,0.18.0)`.

### 1. Functional overlap audit

Done before writing code (AGENTS.md rule 13).

| Need | Existing system | Decision |
|---|---|---|
| Model geometry, clips, poses, materials, LOD tiers, model caps, mesh cache, GPU skinning, model depth | `Model`, `ModelGeometry`, `ModelClips`, `ModelMath`, `SkyModel`, `client/SkyModels`, core shader `sky_model` | **Reused.** A scene model is a `SkyModel` (look, animations, lighting, fallback) placed by the scene; it is admitted, posed and drawn by `SkyModels` in the same budgets. No second model renderer. |
| Images, flipbooks, analytic bodies, impostors, textures | `SkyImage`, `Celestial.Solid`, `SkyImpostor`, `client/SkySprites`, `SkyTextures` | **Reused.** Scene images and bodies are sprite candidates of the existing batch (texture cache and budgets unchanged). |
| Sky composition (order, veil, daylight, horizon, coverage) | `SkyObjectsFrame`, `sky_objects.glsl` | **Extended.** Scene entries join the frame's drawn list; far scene objects draw in the sky stage with the other sky objects. |
| Hierarchy, orbits, sockets | `SkyMotion` / `SkyMotionMath` (directions on the sky sphere), model sockets | **New math, same rules** (`CinematicMath`): positions in 3D (not directions), parent frames, orbits, sockets of the parent model. The sky's motion system stays as it is. |
| Timeline control | `Timeline` tracks, phases, easing | **Reused.** Object params, camera FOV / roll, window openness and shot timing read tracks and phases of the host effect. |
| Camera | RimuLib `FilmApi` (shots, play, skip, restoration), `StageFilms` (engine adapter) | **Reused.** A scene camera is one RimuLib shot whose pose the scene evaluates every frame. No competing camera system: RimuLib owns playback, input and restoration. |
| World points for beams, lights, particles | `Point` | **Extended** with `Point.cinematic(object[, bone])`. |
| Effect host, lifecycle, priority, range, networking | `Effects`, `VisualKind`, `StageScene`, `HERO` priority | **Extended** with `Effects.cinematic(id, scene)`. A scene lives exactly as long as its effect instance; no new packet (the scene is registered on both sides like every effect layer). |
| Profile states over time | `SkyProfile.StateBuilder` (constant states) | **Extended** with `timeline(Timeline, periodTicks)`. |
| Light of a replaced sun / moon | `CelestialFrame.anchor` (sun, moon, sky images) | **Extended**: `SkyAnchor.object(id)` now also resolves impostors, models and scene objects. |
| Analytic body orientation | `CelestialSolidMath` (billboard-relative) | **Extended** with an independent pole (`Solid.Builder.pole`) and with the scene's orientation. |
| Perspective without far-plane clipping at any scale | none | **New**: shell space (section 3), depth clusters. |
| Seeing a scene through a mask (full immersion, portal) | none | **New**: one core shader `cinematic_window` (veil and depth mask) plus a `CaWindow` term in `sky_objects.glsl`. Justification in section 4. |
| Coming down into the world with real depth | none | **New**: a near-world stage at `AFTER_BLOCK_ENTITIES` (same shaders, real depth). |

### 2. API

`api.v1`: `CinematicScene`, `CinematicObject`, `CinematicPath`, `CinematicCamera` (with `Shot`), `CinematicWindow`,
`Effects.cinematic`, `Point.cinematic`, `Celestial.Solid.Builder.pole`, `SkyProfile.StateBuilder.timeline`. Pure math in
`api/CinematicMath`. Full reference: [ai/API-REFERENCIA.md](../ai/API-REFERENCIA.md).

```java
Timeline fly = Timeline.builder(320)
    .track("fov", keyframe(0, 70f), keyframe(260, 48f, Easing.EASE_IN_OUT))
    .sustain(20, 300).build();
Effects.register(id, definition);
Effects.timeline(id, fly);
Effects.cinematic(id, CinematicScene.builder()
    .object(CinematicObject.image("planet", SkyImage.body(giant).build()).fromSky(0, 22, 9, 20000).replaces("far_giant").build())
    .object(CinematicObject.image("moon", SkyImage.body(moon).build()).parent("planet").orbit(2600, 60, 30, 8).size(500).build())
    .object(CinematicObject.model("ship", SkyModel.of(SHIP).animate(Model.Animation.loop("idle").build()).build())
        .size(10).facing(CinematicObject.Facing.PATH)
        .path(CinematicPath.smooth().key(0, -260, 120, 260).key(480, 0, 0, -460).build()).build())
    .light("sun").mode(CinematicScene.Mode.DETACHED)
    .camera(CinematicCamera.builder()
        .shot(CinematicCamera.Shot.path(CinematicPath.smooth().key(0, 0, 0, 0).key(300, 0, 1700, -14800).build())
            .lookAt("planet").fovTrack("fov").blend(20).build())
        .build())
    .build());
Effects.beams(id, Beam.builder(Point.cinematic("ship"), Point.cinematic("planet")).build());
```

- **Objects** (≤ 32 per scene): `model`, `image` (pictures, flipbooks, analytic bodies), `impostor`, `empty` (pivot,
  orbit center, camera target). Placement: `position`, `fromSky(azimuth, elevation, angularSize, distance)` (the same
  direction and size as a sky object, for handoffs), `orientation(yaw, pitch, roll)` (Minecraft angles), `spin`, `size`
  (diameter in scene units), `opacity`, `facing` (`FIXED`, `PATH`, `CAMERA`, `TARGET`), `parent(object[, bone])`,
  `orbit(radius, period, phase, inclination)`, `path`, `replaces(skyObjectId)`, `syntheticOnly()`, `weightPhase`, and
  tracks for X / Y / Z / YAW / PITCH / ROLL / SIZE / OPACITY / ORBIT.
- **Scene**: `mode` (`ANCHORED`: the origin is a world point, the real camera moves through the scene; `DETACHED`: the
  scene has its own synthetic camera, the player's camera stays), `blocksPerUnit`, `origin` (offset from the effect's
  center), `worldRange` (0..512 blocks: within it, anchored model objects switch to the near-world stage), `light`
  (a scene object is the light), `lightColor`, `ambient`, `camera`, `window`.
- **Camera**: up to 16 shots, each `fixed`, `path`, `orbit(object, radius, elevation, speed)` or `follow(object, right,
  up, forward)` (optionally on a `socket`), aimed `lookAt(object[, bone])`, `lookAt(x, y, z)`, `angles` or `forward`,
  with `fov` / `fovTrack`, `roll` / `rollTrack`, `ticks(start, end)` or `phase`, and `blend(ticks, easing)` from the
  previous shot. `audience(CASTER | EVERYONE)`.
- **Window**: `CinematicWindow.full()` (full immersion) or `portal(object, radius)` (a disc around an object), with
  `openness` / `opennessTrack`, `feather`, `background(top, bottom)` and `stars`.
- **Validation at registration**: ids unique, parents exist, tracks and phases exist in the host timeline, shots in
  order and within the duration, limits (`MAX_OBJECTS`, `MAX_SHOTS`, `MAX_KEYS`, `MIN/MAX_FOV`, `MIN/MAX_SCALE`,
  `MAX_WORLD_RANGE`). A scene error fails at load, not in game.

### 3. Coordinate spaces

Four spaces, never mixed silently (`CinematicMath` Javadoc):

1. **Scene space**: one scene's coordinates in scene units. Axes are parallel to the world's: x points east, y up and
   z south. A child's position is in its **parent's model frame**: the parent's rotation turns it. A model's front is
   Blockbench north, so at yaw 0 the parent's local +x maps to world −x. Scene positions never become Minecraft
   positions by themselves.
2. **Camera-relative space**: scene minus the synthetic camera, times `blocksPerUnit` (blocks). This is the only bridge
   to the world. `ANCHORED`: the synthetic camera is the real camera's position in the scene (origin + effect center),
   so walking gives true parallax. `DETACHED`: the synthetic camera is the scene camera; the world point of an object is
   `eye + relative` (`Point.cinematic`, `CinematicMath.worldPoint`).
3. **Shell space**: camera-relative space scaled about the camera by one positive factor per depth cluster, so every
   drawn object sits near the sky radius (`SHELL`, 50 blocks). Uniform scaling about the projection center leaves the
   image unchanged (same directions and apparent sizes). Overlapping objects share a cluster and occlude each other by
   real depth; separate clusters draw far to near.
4. **Model space**: the model's Blockbench pixels. A scene model's size is its rest-pose bounding sphere diameter.

The parent chain is at most 8 deep. A cyclic or deeper chain cannot be rejected at build time, because parents are
checked only for existence. At run time it attaches to the scene origin and counts as a fallback in F7.

### 4. Rendering, stages and composition

Per frame, `CinematicFrame` (inside the existing `SkyObjectsFrame`) scans the active instances that carry a scene. With
none, it returns at once: nothing is evaluated, allocated or drawn. Otherwise:

1. **Caps**: scenes are ordered by priority (HERO first), weight and age, and capped per profile.
2. **Evaluate**: node positions and rotations (hierarchy, orbits, paths, tracks, spin and facing), the synthetic camera,
   and window openness.
3. **Cull and admit**: a frustum test on every bounding sphere, then the per-scene object cap by apparent size.
   Culled objects are never posed or drawn.
4. **Representation** for each object:
   - **SYNTHETIC**: drawn in the sky stage.
   - **WORLD**: an anchored model within `worldRange`, with 10 % hysteresis.
   - **WINDOW**: drawn when the scene has a window.

   A model's LOD (FULL / REDUCED / FALLBACK) and the model caps come from `SkyModels`, unchanged.
5. **Handoff**: a visible object with `replaces(id)` hides the sky object with that id in the same frame. The same
   direction and size (`fromSky`) give a seamless transition.

| Stage | Event | Depth | Notes |
|---|---|---|---|
| Sky (`SYNTHETIC`) | `AFTER_SKY` | model depth slices, cleared before and after (0.17.0) | Composes with the sky objects in drawing order; blocked like them by a covering sky effect. |
| Near world (`WORLD`) | `AFTER_BLOCK_ENTITIES` | the world's depth (`CaModelDepth.w = 1`) | Models occlude and are occluded by terrain; lit by the scene light. |
| Window (`WINDOW`) | `AFTER_TRIPWIRE_BLOCKS` | masked depth reset | Veil quad, then the depth inside the mask is set to far, objects are drawn with the `CaWindow` mask, then the depth is reset again so later passes see the world. |

**Why a new shader and these passes:**

- The window needs a screen-space mask. It must clear the world's depth and draw a background only inside the mask.
  No existing shader writes depth by mask.
- `cinematic_window` is one full-screen quad, drawn twice (veil and depth). No framebuffer is created; everything
  draws into the main target.
- The near-world stage reuses `sky_model` and `sky_sprite` with real depth. Its only purpose is a creature or portal
  frame that stands in the world.

With no scene active, none of these passes run.

**Camera.** A scene with a camera starts one RimuLib film through `StageFilms` (the existing adapter). Its single shot
asks the scene for the pose every frame:

- `ANCHORED`: the scene camera's world position.
- `DETACHED`: the player's eye. The synthetic camera moves the scene instead.

RimuLib owns blending in and out, skip input, the HUD and restoration. The engine cancels the film on stop, when the
effect ends, when the player dies, on logout and on a dimension change. The audience is the caster, or every receiver
with `EVERYONE`.

**Lighting.** Scene objects are lit by the scene light, a positional light at the `light` object. Bodies with `SELF` or
`MOON_PHASE` light keep their own. Models use the 0.17.0 lighting with the scene's direction, color and ambient.

### 5. Celestial pipeline refinements

| 0.17.0 limitation | 0.17.1 |
|---|---|
| Model candidates were selected before frustum culling; a model in view could be left out while one behind the camera was counted | **View-aware selection** (`CinematicMath.visibleFirst`): visible candidates first, importance order kept in each group, same cap. |
| Per-frame allocation of the sky image pipeline grew with visible images | **Fewer allocations**: static quad UVs and clip tables, an inlined transform with one reusable scratch array per frame. |
| Analytic bodies were oriented relative to the billboard | **Independent orientation**: `Solid.Builder.pole(azimuth, elevation)` fixes the pole in the sky. Scene bodies use their scene rotation. Without a pole the legacy orientation is unchanged. |
| Profile replacements could not animate tracks | **Timeline-controlled profile states**: `StateBuilder.timeline(timeline, periodTicks)` (20..2 400 000 ticks, looping on the world clock). Sprites and models get an ahead sample for `PATH` facing. |
| A replaced sun or moon could not take its light from another object | **Light from any object**: `SkyAnchor.object(id)` resolves sky images, impostors, models and scene objects. |

Existing behavior is preserved. `testModels`, `testCelestial` and the other pure suites still pass.

### 6. Budgets and performance rules

| Profile | Scenes drawn | Objects per scene | Near-world stage |
|---|---|---|---|
| LOW | 1 | 12 | yes |
| BALANCED | 2 | 24 | yes |
| HIGH | 3 | 32 | yes |
| ULTRA / test | 4 | 32 | yes |

- Scene models and sprites then compete in the existing model caps (instances, quads, bones, draws; 0.17.0) and the
  sprite and texture budgets. No existing budget was raised.
- Frustum culling happens before posing. Apparent-size LOD comes from the model tiers. Objects past the cap are
  hidden, smallest first.
- **Inactive cost**: one empty scan per frame, with no allocation, evaluation, draw or extra pass.
- F7 (sky page) shows `Cinematic: scenes · objects · sky · near · window · culled · capped · open · camera`.

### 7. Synthetic Space Laboratory (VFX Sample 1.17.1)

`/vfxsample space <demo>` (also `/vfxsample celestial space <demo>`), `stress <n> [models|bodies|mixed]` (16 objects
per scene, up to 4 scenes), `list`, `stop`, `reset`. It reuses the 0.17.0 models and the 0.16.9 bodies through public
APIs only.

| Demo | Shows |
|---|---|
| `orbit` | A planet, its moon and a satellite on orbits, lit by a star of the scene. Anchored 150 blocks north, so walking shows the parallax. |
| `approach` | The sky's ringed giant is handed over to the scene (same direction and size), and the camera flies to it while it grows. |
| `station` | Full immersion: a ship approaches a spinning station over a giant planet. The camera follows, then orbits. |
| `creature` | A leviathan crosses the sky and comes down to the player, switching from the sky stage to the near-world stage. |
| `portal` | A portal frame stands in the world, and another system is seen through it (near-world frame plus a window scene). |
| `battle` | A fleet fights a leviathan around a mothership. Beams, lights and sparks attach to scene points (`Point.cinematic`), with two camera shots. |
| `hero` | HERO priority, inspired by a shooting star. The star streaks past a ringed giant in full immersion, and the camera chases it with FOV and roll tracks. |
| `stress` | `models`, `bodies` or `mixed`, with a configurable count. |

### 8. Tests

- `./gradlew testCinematic` (pure, also in `checkBudget`): 198 checks in 11 groups. The groups cover transforms,
  hierarchy (cycles and depth limit), motion, camera (shots, blends, tracks), projection, depth clusters, budget,
  continuity (`fromSky`), celestial refinements, API validation and wiring. The wiring group includes PATH facing
  resolved before the camera.
- `xvfb-run -a ./gradlew testSpaceGame` (client, in game, one launch). It checks:
  - inactive cost before and after the lab;
  - that 18 command paths parse;
  - every demo: stage counters, camera, image change, capture, and release on stop;
  - camera restoration on stop, on the natural end and on a dimension change;
  - `Point.cinematic` world points;
  - the sky handoff;
  - the four profiles under `space stress 64 mixed`.

  The report goes to `run/test-space/calamidade-space.txt`. It requires `testGame` and the vfx-sample to be built.

### 9. Measured results (software rendering)

Session of 2026-12-03, this container. One client launch of `xvfb-run -a ./gradlew testSpaceGame` at 1280 × 720
with Mesa **llvmpipe** (a CPU rasterizer, not a GPU): **64 / 64 checks passed** on the run recorded here. The run
before it failed 7 checks and led to three fixes:

- A follow shot was evaluated before PATH facing was resolved, so it rode the unturned object.
- The lab's camera sequences looped through `sustain`.
- The dimension case started a film while the previous one was still blending out.

Captures are in `run/test-space/screenshots/`.

| Case | Counters (max over the window) | Frame median / p95 (ms) | Render-thread alloc / frame |
|---|---|---|---|
| Inactive, before the lab | 0 scenes, 0 objects | 18.1 / 25.5 | 136 KB |
| `orbit` | 1 scene, 4 objects in the sky stage | 22.0 / 28.1 | 163 KB |
| `approach` | 2 sky, 1 culled; the sky's giant is replaced; the camera flies, the planet grows; the natural end gives the camera back | — | — |
| `station` | 4 objects in the window stage, window open, models 2 full | 48.8 / 57.3 | 197 KB |
| `creature` | 1 sky, then 1 near-world once close | 22.5 / 27.5 | 145 KB |
| `portal` | 2 scenes: frame 1 near-world, 3 window objects | 37.4 / 45.9 | 180 KB |
| `battle` | 2 sky, 3 near-world, 1 culled; camera moved 165 blocks | 41.9 / 63.9 | 207 KB |
| `hero` | 2 window, 2 culled, window open | 65.7 / 76.3 | 203 KB |
| `stress 64 mixed`, ULTRA | 4 scenes, 64 objects, 22 drawn, 42 culled; 11 models (cap 24) | 32.2 / 59.4 | 417 KB |
| `stress 64 mixed`, HIGH | 3 scenes, 16 drawn, 32 culled; 8 models (cap 12) | 21.3 / 27.9 | 245 KB |
| `stress 64 mixed`, BALANCED | 2 scenes, 12 drawn, 20 culled; 6 models (cap 6) | 20.6 / 26.7 | 205 KB |
| `stress 64 mixed`, LOW | 1 scene, 5 drawn, 11 culled; 2 models (cap 2) | 20.1 / 25.4 | 162 KB |
| Inactive, after the lab | 0 scenes, 0 objects | 20.3 / 27.5 | 117 KB |

Other checks in the same run:

- 18 command paths parse.
- Every demo's release removes its scene.
- Stop restores the camera to the player's eye within 0.6 blocks.
- `approach` ends naturally and gives the camera back.
- A dimension change during `hero` ends both the camera and the scene.
- `Point.cinematic("gate")` lies 14 blocks north and 4 up of the cast point, and an unknown object gives null.
- The scene and stage counts stay within the per-profile caps.
- No hierarchy fallback occurs.

**Reading the numbers.** On llvmpipe, every pixel is shaded by the CPU, so cost follows covered screen area:

- The full-screen window scenes (`station`, `hero`) and the `portal` veil are the most expensive.
- Stress on HIGH, BALANCED and LOW stays within about 3 ms of idle.
- ULTRA's four scenes add about 14 ms here.

Inactive cost is the empty scan. Before and after the lab, frame time sits in the same noise band (18–20 ms) and the
counters are zero. Per-frame allocation is dominated by the game itself (about 120–136 KB idle); scenes add 10–80 KB
and ULTRA stress adds about 280 KB.

**No physical GPU was measured in this milestone.** None of these timings predict GPU cost; they are trends on one
CPU rasterizer.

### 10. Limitations

- **The window is a screen-space mask.** Clouds, weather and translucent world passes drawn after
  `AFTER_TRIPWIRE_BLOCKS` still draw over it. The Fabulous graphics mode (separate translucent targets) is not
  supported for windows. The portal disc is a circle around the object's projected center, not the shape of the frame.
- **Near-world objects** are models of anchored scenes only. Images and bodies stay in the sky stage, and
  near-world objects are not in the coverage layer.
- **Scene sockets** read the model's pose of the previous frame, so an animated socket has one frame of latency.
- **The scene camera** is one RimuLib film lasting the effect's duration and following the instance's clock.
  RimuLib's skip ends only the camera; the scene keeps playing until its effect ends. On a sustained (looping)
  timeline, the camera hands back after one pass while the scene keeps looping, so camera scenes are meant as one-shot
  sequences. As for every engine film, a scene camera that starts while a previous film is still blending out is not
  played.
- **The handoff** hides the sky object with that id for the whole frame, so a sky object and a scene object cannot
  cross-fade.
- **No shaderpack compatibility**, as for every engine shader.
- **Timings** come from a CPU rasterizer (llvmpipe) and do not predict a physical GPU. No GPU measurement was made in
  this milestone.
