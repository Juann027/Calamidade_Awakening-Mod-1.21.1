# Trails & Ribbons

> **Canonical system chapter** (since 0.17.2). It consolidates the former chapters `TRAILS-0.16.md`, kept verbatim below as numbered parts (older parts are in Portuguese and are not translated, per the language policy). The old file names remain as short redirect pages.

## At a glance

- **Use it for:** projectile, sword and weapon trails, swept arcs between two sockets, procedural blades and ribbons.
- **Public API:** `Trail` (`Effects.trails`, up to 8 per effect): `Trail.motion`, `sweep`, `blade`, `path`, `through`; `Trail.Curve`, `Trail.Paths`; cross-sections, strands and caps (0.16.5); `Trail.Builder.emission`.
- **Engine code:** `client/TrailFrame` (the trail lane, also used by primitives and particles), `client/TrailTextures`, `client/TrailEmission`, core shader `trail`; pure core `api/TrailHistory`, `api/TrailMesher`, `api/TrailBudget`.
- **Tests:** `./gradlew testTrails` (also in `checkBudget`), `xvfb-run -a ./gradlew testTrailsGame`.
- **Lab and recipes:** `/vfxsample trail <demo>` (Trail Laboratory); recipe 29. The compiled usage examples in Part 1 are checked against the sample by `checkRecipes`.
- **Related:** [Beams](BEAMS.md), [Particles](PARTICLES.md), [Materials & Emission](MATERIALS_EMISSION.md).

## Agent notes

Task guidance moved here from `AGENTS.md` and the `calamidade-efeitos` skill in 0.17.2 (load it only when working on this system).

### From the effect skill — Trails and ribbons (optional, 0.16.0, experimental)

- `Effects.trails(id, Trail...)` after the timeline (1..8). Chapter `docs/systems/TRAILS.md`; recipe 29; lab `/vfxsample trail <demo>`.
- **Choose the kind:** a moving point → `Trail.motion(Point.anchor(0, 0, 0))` (projectile with `Effects.follow`), or `.motion((t, out) -> ...)` for a procedural orbit/dash; a weapon with a rig → `Trail.sweep(Point.socket("base", 0, 0, 0), Point.socket("tip", 0, 0, 0))` and `AnchorCapture.capture` in the renderer every frame (GeckoLib: in the bone callback); a weapon without a rig → `Trail.blade(Point.center(), baseFn, tipFn)` reading an angle track (exactly in sync with the phases and the server cue); a shape with nothing moving along it → `Trail.path(Point, Trail.Paths.arc/helix/circle/wave/line or a lambda)` revealed with the `HEAD`/`LENGTH` tracks, or `Trail.through(points...)`.
- **Never fake a weapon trail with a camera-facing slash texture** when two points are available: the sweep is the real swept surface.
- Timeline: `emitPhase("swing")` starts/stops sampling, the history then fades by `lifetime`; `clearAt("marker")` clears instantly; tracks `WIDTH`, `ALPHA`, `INTENSITY`, `COLOR` (+ `colorRamp`), `HEAD`, `LENGTH`, `U_OFFSET`, `FRAME`, `OFFSET_X/Y/Z`, `WEIGHT`, `EMIT`. `Handle.stop()` clears (or `onStop(FADE)`); natural ends, releases and a removed anchor fade.
- Look: `width` × `widthCurve`/`taper`; sweeps scale their span about `pivot` (reach unchanged by default); `gradient` head→tail, `edgeColors`, `alpha(Curve)`/`fade`, `intensity` (not HDR: saturates), `softness`; `texture("ns:textures/trails/x.png")` with `STRETCH`, `REPEAT` (world-anchored), `REPEAT_FROM_HEAD`, `uvScale/uvOffset/uvScroll`, vertical sheets `frames(n, fps)`; `blend(ADDITIVE` energy/fire, `ALPHA` ink/smoke, `PREMULTIPLIED` cover+glow in one PNG`)`. Depth is respected; `throughWalls()` only on request.
- Budget: own lane (not the effect cap), simplified before removed; mark secondary layers `priority(Light.Priority.DECORATIVE)` and gameplay telegraphs `CRITICAL`. Test with F7 page 4 and `/vfxsample trail stress <n>`.
- Visual only: damage and hit detection stay in server cues (`RigAnchors.approximate` on the server); no new packet, each client builds history from what it sees.

## Parts

1. [Trails & Ribbons — engine 0.16.0 (Combat VFX, phase 1)](#part-1--trails--ribbons--engine-0160-combat-vfx-phase-1) — from `TRAILS-0.16.md`

---

## Part 1 — Trails & Ribbons — engine 0.16.0 (Combat VFX, phase 1)

**Status: experimental, not published** (branch `claude/elegant-davinci-pe8a54`, based on the stabilized 0.15.0 Light
Engine, commit `da968eb`). VFX Sample 1.15.0. No network channel was added or changed; the public API change is
additive (`checkApiCompat` green against the 0.12.0 and 0.13.0 baselines).

0.16.0 adds a native, reusable trail system: addons declare trails next to their beams and lights, and the engine
samples, stores, budgets and draws them as batched world-space geometry. Three fundamentally different kinds are
supported:

| Kind | Factory | Made of | Typical use |
|---|---|---|---|
| Motion trail | `Trail.motion(Point)` | history of one point | projectiles, dashes, orbs, beam tips, moving rig anchors |
| Swept weapon trail | `Trail.sweep(Point base, Point tip)` / `Trail.blade(origin, base, tip)` | history of two points | swords, claws, scythes, axes, appendages, boss weapons |
| Procedural ribbon | `Trail.path(Point, Path)` / `Trail.through(Point...)` | a path evaluated every frame | energy arcs, helices, orbit bands, curved slashes, cinematics |

Contents: [Combat VFX roadmap](#combat-vfx-roadmap) · [Architectural review](#architectural-review) ·
[Architectural decisions](#architectural-decisions) · [API](#api) · [Examples](#examples) ·
[Budgets and quality](#budgets-and-quality) · [F7](#f7-page-4-trails) · [Trail Laboratory](#trail-laboratory) ·
[Validation](#validation) · [Performance observations](#performance-observations) ·
[Physical GPU procedure](#physical-gpu-procedure-rtx-4060) · [Known limitations](#known-limitations) ·
[Future Combat VFX integration](#future-combat-vfx-integration)

![Trail Laboratory, HIGH profile, llvmpipe](../trail-previews/lab-0160.jpg)


> **0.16.1:** the luminous look of trails (core, colored body, inner and outer halo, head-to-tail emission decay,
> texture-driven emission, white-hot control, selective bloom) is `Trail.Builder.emission(Emission)`; see
> [EMISSION-0.16.1.md](MATERIALS_EMISSION.md#part-1--emission-0161--shared-emissive-composition-experimental). Trails without an emission draw exactly as described here.

### Combat VFX roadmap

Combat VFX is the next expansion of the engine, in five phases. **Only phase 1 is implemented.**

1. **Trail & Ribbon API** — this chapter (0.16.0).
2. Decal & Surface FX API — planned, not started.
3. Impact & Distortion API — planned, not started.
4. Particle Engine — planned, not started.
5. Advanced Beam API — planned, not started.

### Architectural review

What each existing system offers and what the trail system took from it (nothing below was duplicated):

| System | Reused for trails | Notes |
|---|---|---|
| Effects + `VisualKind` registry | `Effects.trails(id, Trail...)` registers like beams and lights (after the timeline, validated against it, immutable list) | same registration order and rules |
| Timeline | phases gate emission (`emitPhase`), tracks animate `Param`s, markers clear (`clearAt`); sustain, release and the instance clock | no second timeline; `Trail.Motion`/`Trail.Path` functions receive the instance's `Timeline.Sampler` |
| Point / Placement | every trail point is a `Point` (center, facing, world, anchor, caster, aim, **socket**) resolved by `StageScene.point`; offsets turn with the instance's `Placement` | procedural offsets use the instance frame |
| RigAnchors / AnchorCapture | sockets resolve through `AnchorCache` (capture this frame → provider → carried capture → static spec) | trails sample after the entities render, so a capture is this frame's pose |
| Boss API | boss phase effects are ordinary instances: a phase's `enter`/`sustain` effect can carry trails | ownership, orphan cleanup and `live_v1` reconciliation unchanged |
| Beam / Light | priorities (`Light.Priority`), the HERO bump (NORMAL of a HERO effect counts as IMPORTANT), coverage-first lane idea | trails reuse `Light.Priority` instead of a new enum |
| AddonLayers.world / `MeshRenderer` | same render stage (`AFTER_PARTICLES`) and GL state discipline | the addon mesh path is immediate-mode per effect and capped by the effect cap; trails need their own lane and texture runs, so they get a dedicated renderer |
| AddonLayers.post / RimuLib `FxApi` | not used | a fullscreen pass per trail is the wrong tool; trails are geometry |
| StageScene / FrameCoordinator | instance list, interpolated centers, bases, local ages; the profile in use | trails do not use `Plan.effects()` (the effect cap) |
| FrameBudget / quality profiles / AUTO | LOW/BALANCED/HIGH/ULTRA/AUTO and the UNLIMITED test profile select `TrailBudget.Limits` | trail limits are separate from light and effect caps |
| Resource management | the game's `TextureManager` (one texture per PNG, reloads, resource packs) | `TrailTextures` only maps names and remembers missing PNGs |
| `SkySprites` (0.14) | the pattern: persistent `ByteBufferBuilder` + one `DYNAMIC` `VertexBuffer`, a core shader, one `glDrawElements` per run of quads sharing a texture | proven on the target drivers |
| Networking | nothing new | clients rebuild history from synchronized instances (see [Networking](#networking-and-synchronization)) |

### Architectural decisions

1. **World-space batched geometry, not screen passes.** All trails of a frame go into one persistent dynamic vertex
   buffer (format: position, UV, color, normal used as data; 28 bytes per vertex), uploaded once per frame, drawn
   with one call per run of trails sharing texture, blend and depth state. A fullscreen pass per trail would cost a
   full-screen fill per trail; ribbons only touch their own pixels and get depth testing for free.
2. **An independent trail lane.** Every resident instance with trails is *sampled* every frame (so history stays
   correct while an instance is off screen or over the effect cap), and trails compete only with trails for drawing
   (`TrailBudget`). A cheap trail never disappears because an expensive unrelated effect used the effect cap.
3. **History in world space, bounded.** `TrailHistory` is a fixed-capacity ring of primitive arrays per emitter
   (capacity ≤ 256; ~16 KiB at 256), allocated once. Samples are committed by distance, by time while moving, and
   early on direction changes (adaptive). Paths have no history; they are evaluated each frame.
4. **Pure core, thin client.** `TrailHistory`, `TrailMesher` and `TrailBudget` (package `api`) have no Minecraft
   types and are covered by `testTrails` (828 checks). `client/TrailFrame` resolves points, culls, budgets, uploads
   and draws.
5. **Stable orientation.** Camera-facing ribbons take `tangent × view`; when the motion turns parallel to the view they
   blend toward the previous direction (no collapse, no flip). `AXIS` uses `tangent × axis` with the same fallback.
   `TRANSPORT` is a rotation-minimizing frame stored with each sample, so it never twists, never flips and does not
   swim when the camera moves. Sweeps are oriented by their two points: they are the real swept surface.
6. **Culling by the whole trail.** Each trail is tested with the bounds of its entire history (or path) plus its half
   width against the frame's frustum and the instance range: an off-screen anchor can still have a visible trail.
   The test is conservative (an AABB): it may keep a trail slightly behind the camera, it never drops a visible one
   (the opposite of the 0.15 cube-around-sphere mistake is not possible here because the bounds are the geometry).
7. **No new packet.** See [Networking](#networking-and-synchronization). The `end_effect` packet is shared by stops,
   natural ends, anchor removal and range exits, so the client classifies each end instead of clearing blindly.
8. **No compute shaders, GPU simulation or new dependencies.** CPU meshing measured at ~0.19 µs per segment
   (container CPU) is well within budget at the caps below.
9. **Not a material engine.** One core shader (`calamidade_awakening:trail`): texture × vertex color, edge softness,
   intensity, the game's fog, three blend modes. Custom looks come from the addon's PNG (including premultiplied
   textures), gradients, curves and sprite sheets.

### API

All types are in `dev.calamidade_awakening.api.v1`. Exact signatures: [docs/ai/API-REFERENCIA.md](../ai/API-REFERENCIA.md).

#### Registration

```java
Effects.register(ID, definition);
Effects.timeline(ID, timeline);            // when trails read phases, tracks or markers
Effects.trails(ID, trail1, trail2, ...);   // 1..8 trails per effect, once
```

Common side (mod constructor). Validation errors are `IllegalArgumentException` with the reason (unknown track,
phase or marker; width on a sweep; out-of-range values; texture not `ns:path.png`).

#### Coordinate spaces and anchors

- **History (motion, sweep, blade) is world space.** A moving entity does not drag its old trail; a teleport starts a
  new strip.
- **Points** resolve like beam ends: `Point.center`/`facing` (instance center, turned by the `Placement`),
  `Point.world`, `Point.anchor`/`anchorEye`/`anchorAim` (the followed entity), `Point.caster*`, and
  `Point.socket(name, right, up, forward)` (a rig anchor).
- **Procedural functions are in the instance frame** (x left, y up, z forward, blocks): `Trail.Motion` (head offset
  of a motion trail, base of a sweep), `Builder.tipMotion` (sweep tip), `Trail.Path` (ribbon points), `Builder.axis`.
- **Track offsets** `OFFSET_X/Y/Z` move a motion head in the instance frame.

#### Sampling

| Setting | Default | Meaning |
|---|---|---|
| `lifetime(ticks)` | 10 | a sample lives this long (1..200) |
| `maxSamples(n)` | 64 | ring capacity (4..256); the oldest go first when full |
| `sampling(minDistance, interval)` | 0.12, 1 | commit after moving `minDistance` blocks, and at least every `interval` ticks while moving (0 = distance only) |
| `adaptive(degrees)` | 6 | a turn above this commits early (corners are kept), 0 = off |
| `breakOn(distance, speed)` | 12, 16 | a jump longer than `distance` in one frame, or faster than `speed` blocks per tick, starts a new strip |
| `smoothing(n)` | 3 | at most n centripetal Catmull-Rom subdivisions on curved segments (none on straight ones) |
| `segments(n)` | 48 | paths only: evaluation density |

Motion and blade functions are sampled at exact sub-steps between frames (up to 8, every ¼ tick), so orbits and
procedural swings keep their shape at low frame rates. Entity points are sampled once per frame and smoothed.

#### Trail age, width and color

Every point has a **normalized age** 0..1 — history: `(now − sampleTime) / lifetime` (0 = live head, 1 = where the
tail ends; the tail is interpolated exactly at age 1, so it recedes smoothly); paths: position inside the visible
span (0 at `HEAD`, 1 at `HEAD − LENGTH`). Time is the game clock with the partial tick: lifetime and decay do not
depend on the frame rate.

- `width(blocks)` × `widthCurve(Curve)` (or `taper(head, tail)`) × the `WIDTH` track. Sweeps take their span from the
  two points; `widthCurve` scales it about `pivot(0..1)` (0 base, 1 tip), so the reach never changes unless asked.
- `color(argb)` or `gradient(argb...)` (1..8 stops head → tail) × `edgeColors(a, b)` (left/right, base/tip) ×
  `colorRamp(...)` read by the `COLOR` track.
- `alpha(Curve)` (default linear 1 → 0) or `fade(in, out)`, × the `ALPHA` track × `weightPhase` × `WEIGHT`.
- `intensity(0..8)` brightens (`INTENSITY` track). The framebuffer is **not HDR**: above 1, additive trails saturate
  toward white; there is no tone mapping of trails.
- `Curve`: `constant`, `linear`, `smooth`, `points(...)`, `smoothPoints(...)`, `taper(head, tail)`.

#### Texture mapping

- `texture("ns:textures/trails/x.png")` from any resource pack; one PNG serves every profile. Without a texture, the
  engine's soft ribbon (`calamidade_awakening:textures/trail/soft.png`). A missing PNG falls back to it and is logged
  once. Smooth filtering by default, `pixelated()` for nearest texels.
- U runs along the trail (head → tail), V across it (left → right).
- `mapping(STRETCH)` (default): the texture spans the trail once. `REPEAT`: repeats every `width / uScale` blocks,
  anchored to the world (the pattern stays where it was emitted). `REPEAT_FROM_HEAD`: repeats, anchored to the head.
- `uvScale(u, v)`, `uvOffset(u, v)`, `uvScroll(perSecond)`, the `U_OFFSET` track.
- Sprite sheets: `frames(count, fps)` with frames **stacked vertically** (so U can still repeat), or the `FRAME` track.
- `softness(0..1)` fades the edges across the width in the shader (no extra texture needed).

#### Composition

| Blend | GL | Use |
|---|---|---|
| `ADDITIVE` (default) | `SRC_ALPHA, ONE` | energy, fire, lightning; order independent |
| `ALPHA` | `SRC_ALPHA, ONE_MINUS_SRC_ALPHA` | ink, smoke, dark slashes |
| `PREMULTIPLIED` | `ONE, ONE_MINUS_SRC_ALPHA` | one texture that both covers (alpha 1, dark) and glows (alpha 0, bright) |

Trails respect world depth (depth test on, depth writes off, two-sided). `throughWalls()` is an explicit opt-in.
Covering blends are drawn first (far to near inside a state group), then additive ones. Fog follows the game's
terrain fog: alpha trails blend toward the fog color, additive and premultiplied ones fade out.

**Extension point.** The look is driven by data (PNG, gradients, curves, blends, sheets). A custom shader per trail is
not part of phase 1: the shared core shader is what keeps every trail in one batch. Addons that need their own
material can still draw with `AddonLayers.world` or a post pass; a material hook is a candidate for the Advanced Beam
phase, where the same need appears.

#### Timeline integration, release and cancellation

| What | How | Behavior |
|---|---|---|
| Emit during a phase | `emitPhase("swing")` | samples only while the phase has weight |
| Emit while a track says so | `track(Param.EMIT, "emit")` | above 0.5 emits |
| Stop emitting | phase or track ends | the history stays and decays by age |
| Animate | `track(Param.WIDTH | ALPHA | INTENSITY | COLOR | HEAD | LENGTH | U_OFFSET | FRAME | OFFSET_* | WEIGHT, "track")` | clamped to the parameter range |
| Clear instantly | `clearAt("marker")` | the history is cleared when the local age crosses the marker |
| Natural end, `Handle.release()` | the instance ends | emission stops; histories fade over their lifetime (orphans, bounded to 128 instances) |
| `Handle.stop()` (a cut) | `onStop(CLEAR)` default / `onStop(FADE)` | cleared at once / left to fade |
| Anchor entity removed (projectile hit, boss death) | — | emission stops, history fades, never stretched to anything |
| Replaced (a new instance of the same effect) | — | independent histories; the old one follows its own end |
| Level / dimension change, logout, `trails` option off | — | every trail cleared |

Example: a sword trail emits in `swing` (start of the swing), stops after the impact, and its remaining geometry
disappears naturally over `lifetime` ticks.

#### Rig anchors and bosses

`Point.socket(name, ...)` uses the pose captured on this client this frame (`AnchorCapture.capture` in the
renderer, as GeckoLib renderers do from a bone matrix), then a provider, a carried capture, then the static
`RigAnchors` spec. **Server-side animated bone poses do not exist**: the server only has `RigAnchors.approximate`
(static spec), and hit detection, damage and collision remain the addon's server code. Trails are purely visual: there
is no client-authoritative damage. GeckoLib stays optional; the lab tests the generic mechanism with a vanilla model
part (an armor stand arm), not GeckoLib.

#### Networking and synchronization

No vertex, sample or history is sent. Each client rebuilds history from the synchronized instance (`event_v2`) and
the movement it observes (entity interpolation, captured poses, the deterministic instance clock for procedural
motion). Consequences:

- **Late joiners / entering range / tracking changes:** history starts when the client starts observing; nothing is
  fabricated. Procedural ribbons and blades are deterministic from the clock, so they match immediately.
- **Packet delay:** trails follow whatever the client sees (the same as every visual).
- **Dimension change:** everything is cleared.
- **`end_effect` classification:** a natural end (timeline at its end), an anchor gone (checked one frame later, so
  the entity removal can arrive) or a player out of range fade; any other end is a cut (`StopMode`).
- **Boss removal / orphan cleanup / `live_v1` reconciliation:** unchanged on the server; on the client they go
  through the same classification.

Guarantee: every client shows the same procedural trails at the same instance time; history trails of entities are
consistent with what each client sees of the entity, not bit-identical between clients.

#### Threads and sides

Registration: common side, mod construction. `Trail.Motion` / `Trail.Path` functions run on the **client render
thread**, several times per frame: keep them pure, allocation free and fast. The server never evaluates trails.

#### Performance implications

Opt-in: with no trail resident, `TrailFrame.render` returns after one pass over the resident instances — no buffer,
upload, bind or draw (`testTrailsGame` "idle"). Cost scales with segments (CPU meshing ~0.19 µs/segment here, 112
bytes per segment uploaded) and with state runs (one draw call each). Use few textures per scene, one blend per look,
and `DECORATIVE` for secondary trails.

### Examples

Every example below is a real file of the VFX Sample, compiled with the sample and checked against this chapter by
`./gradlew checkRecipes`; `/vfxsample trail example <projectile|ribbon|timeline|weapon>` runs them.

#### 1. A simple projectile trail

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/ProjectileTrail.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.phys.Vec3;

/** Example 1 (0.16.0): the simplest projectile trail. One call to register, one to follow the projectile. */
public final class ProjectileTrail {
    private ProjectileTrail() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_projectile_trail");

    /** Common mod constructor. */
    public static void register() {
        Effects.register(ID, new Effects.Definition(60, 2, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        // History of the projectile's position (world space), 12 ticks long, white head fading to blue.
        Effects.trails(ID, Trail.motion(Point.anchor(0, 0, 0)).width(.3f).lifetime(12).taper(0, 1)
            .gradient(0xffffffff, 0xff60b0ff, 0x002060ff).build());
    }

    /** Server: throws a snowball and attaches the trail to it. */
    public static boolean throwFrom(ServerPlayer player) {
        Snowball ball = new Snowball(player.serverLevel(), player);
        ball.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, 1.6f, 0);
        player.serverLevel().addFreshEntity(ball);
        return Effects.follow(ID, ball, Vec3.ZERO).isPresent();
    }
}
```

#### 2. A dual-anchor weapon trail

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/WeaponTrail.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.RigAnchors;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Example 2 (0.16.0): a dual-anchor weapon trail. Two rig sockets ("blade_base", "blade_tip") are resolved every frame;
 * consecutive pairs form the surface the blade really swept. The client pose comes from {@link RigIntegration}
 * (AnchorCapture in a render layer, iron golem arms); without a capture the engine uses the static spec below (it
 * follows the body).
 */
public final class WeaponTrail {
    private WeaponTrail() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_weapon_trail");
    public static final String BASE = "blade_base", TIP = "blade_tip";

    /** Common mod constructor. */
    public static void register() {
        // Static fallback (also what server-side approximations use): right hand and a point ahead of it.
        RigAnchors.define(EntityType.IRON_GOLEM, BASE, RigAnchors.Spec.body(.8, 1.0, .2));
        RigAnchors.define(EntityType.IRON_GOLEM, TIP, RigAnchors.Spec.body(.8, 1.0, 1.4));
        Effects.register(ID, new Effects.Definition(200, 3, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.trails(ID, Trail.sweep(Point.socket(BASE, 0, 0, 0), Point.socket(TIP, 0, 0, 0))
            .lifetime(8).smoothing(4).gradient(0xffffffff, 0xffffc070, 0x00ff4000).build());
        Effects.lights(ID, Light.point(Point.socket(TIP, 0, 0, 0)).color(0xffffa040).intensity(1).radius(4).build());
    }

    /** Server: the trail follows the mob for 10 seconds. */
    public static boolean start(LivingEntity mob) { return Effects.follow(ID, mob, Vec3.ZERO).isPresent(); }
}
```

#### 3. Procedural ribbons

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/RibbonPath.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Placement;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Timeline.Easing;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Example 3 (0.16.0): procedural ribbons. A curved slash revealed along an arc by the HEAD track (no entity travels
 * along it), and a custom path function: an energy arc between two hands, bulging upward.
 */
public final class RibbonPath {
    private RibbonPath() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_ribbon_path");

    /** Common mod constructor. */
    public static void register() {
        Effects.register(ID, new Effects.Definition(30, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.timeline(ID, Timeline.builder(30).track("head", keyframe(0, 0f), keyframe(8, 1.5f, Easing.EASE_OUT)).build());
        Effects.trails(ID,
            // Instance frame: x left, y up, z forward. A 160-degree arc 3 blocks around the caster, at chest height.
            Trail.path(Point.center(0, 1.2, 0), Trail.Paths.arc(3, 80, -160)).facing(Trail.Facing.AXIS)
                .width(.8f).span(0, .5f).track(Trail.Param.HEAD, "head").gradient(0xffffffff, 0xffa0e0ff, 0x002080ff).build(),
            Trail.path(Point.center(0, 1.2, 0), (s, t, out) -> {
                out[0] = -1.5 + 3 * s;                      // from the right hand to the left hand
                out[1] = Math.sin(s * Math.PI) * .8;        // bulging upward
                out[2] = .6 + .1 * Math.sin(t.localAge() * .8 + s * 9);
            }).segments(32).width(.15f).color(0xffd0a0ff).alpha(Trail.Curve.constant(1)).build());
    }

    /** Server: in front of the player, turned with their look. */
    public static boolean start(ServerPlayer player) {
        return Effects.start(ID, player.serverLevel(), Placement.at(player.position(), player.getYRot(), 0).withCaster(player)).isPresent();
    }
}
```

#### 4. A Timeline-controlled trail

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/TimelineTrail.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Placement;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Timeline.Easing;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Example 4 (0.16.0): a trail controlled by the timeline. Emission only in the "swing" phase, then the remaining
 * history fades by itself; width, opacity and color animate with tracks; "reset" clears the history instantly. The
 * blade is procedural ({@link Trail#blade}), so the arc is exactly in sync with the phases (the damage cue would use
 * the same "impact" marker on the server).
 */
public final class TimelineTrail {
    private TimelineTrail() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_timeline_trail");

    static final Timeline TIMELINE = Timeline.builder(60)
        .phase("swing", 10, 18, 0, 1)
        .track("angle", keyframe(0, 140f), keyframe(10, 150f), keyframe(18, -40f, Easing.EASE_OUT), keyframe(60, -40f))
        .track("width", keyframe(10, .6f), keyframe(14, 1.2f, Easing.EASE_OUT), keyframe(18, 1f))
        .track("heat", keyframe(10, 0f), keyframe(18, 1f))
        .marker("impact", 16)
        .marker("reset", 50)
        .build();

    /** Common mod constructor. */
    public static void register() {
        Effects.register(ID, new Effects.Definition(60, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.timeline(ID, TIMELINE);
        Trail.Motion base = blade(.4), tip = blade(2.8);
        Effects.trails(ID, Trail.blade(Point.center(), base, tip).lifetime(20).emitPhase("swing").clearAt("reset")
            .track(Trail.Param.WIDTH, "width").track(Trail.Param.COLOR, "heat")
            .colorRamp(0xff80c0ff, 0xffffffff, 0xffff8040).fade(0, .8f).build());
    }

    /** A point at {@code distance} along a blade whose angle (degrees) comes from the "angle" track. */
    static Trail.Motion blade(double distance) {
        return (t, out) -> {
            double a = Math.toRadians(t.value("angle"));
            out[0] = distance * Math.cos(a);
            out[1] = 1.4 + distance * Math.sin(a) * .8;
            out[2] = .5 + distance * Math.sin(a) * .6;
        };
    }

    /** Server. */
    public static boolean start(ServerPlayer player) {
        return Effects.start(ID, player.serverLevel(), Placement.at(player.position(), player.getYRot(), 0).withCaster(player)).isPresent();
    }
}
```

#### 5. GeckoLib-compatible rig integration (generic capture)

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/RigIntegration.java -->
```java
package example.vfxsample.trails.examples;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.calamidade_awakening.api.v1.client.AnchorCapture;
import net.minecraft.client.model.IronGolemModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Example 5 (0.16.0), client only: feeding a trail with the real animated pose of a rig. The renderer reports where it
 * drew the hand and the blade tip this frame with {@link AnchorCapture#capture}; {@link WeaponTrail}'s sockets then
 * follow the actual animation (vanilla iron golem arms here, which swing as it walks and attacks).
 *
 * <p>GeckoLib is optional and not a dependency: in a GeoEntityRenderer, do the same in the bone callback of the
 * weapon bone (after the bone's transforms are applied to the PoseStack), calling
 * {@code AnchorCapture.capture(entity, "blade_tip", poseStack.last().pose())} for each socket, guarded by
 * {@code AnchorCapture.wanted(entity, name)}. The pose is visual only; damage uses server data
 * ({@code RigAnchors.approximate}).
 */
public final class RigIntegration {
    private RigIntegration() {}

    /** EntityRenderersEvent.AddLayers (client mod bus). */
    @SuppressWarnings("unchecked")
    public static void layers(EntityRenderersEvent.AddLayers event) {
        var renderer = event.getRenderer(EntityType.IRON_GOLEM);
        if (renderer instanceof LivingEntityRenderer<?, ?> living)
            ((LivingEntityRenderer<IronGolem, IronGolemModel<IronGolem>>) living)
                .addLayer(new Sockets((LivingEntityRenderer<IronGolem, IronGolemModel<IronGolem>>) living));
    }

    /** Draws nothing: captures the hand (blade base) and a point one block ahead of it (blade tip). */
    static final class Sockets extends RenderLayer<IronGolem, IronGolemModel<IronGolem>> {
        Sockets(LivingEntityRenderer<IronGolem, IronGolemModel<IronGolem>> parent) { super(parent); }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, IronGolem golem, float limbSwing,
                           float limbAmount, float partial, float age, float headYaw, float headPitch) {
            boolean base = AnchorCapture.wanted(golem, WeaponTrail.BASE), tip = AnchorCapture.wanted(golem, WeaponTrail.TIP);
            if (!base && !tip) return;
            pose.pushPose();
            var root = getParentModel().root();
            root.translateAndRotate(pose);
            root.getChild("right_arm").translateAndRotate(pose);
            pose.translate(0, 26 / 16f, 0);                        // model units: down the arm to the fist
            if (base) AnchorCapture.capture(golem, WeaponTrail.BASE, pose.last().pose());
            pose.translate(0, 0, -1.2f);                           // a blade 1.2 blocks ahead of the fist
            if (tip) AnchorCapture.capture(golem, WeaponTrail.TIP, pose.last().pose());
            pose.popPose();
        }
    }
}
```

#### 6. A combined boss effect with trails and lights

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/BossCleave.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Example 6 (0.16.0): a boss attack combining trails and lights. Use it as a phase's enter effect
 * ({@code Boss.builder(...).phase("rage", p -> p.enter(BossCleave.ID))}) or start it with {@code Effects.follow(boss, ...)}:
 * the trails follow the boss's weapon sockets, a CRITICAL light marks the danger area on the ground before the hit, and
 * a decorative ember trail drops first under budget pressure. Damage stays in a server cue on "impact".
 */
public final class BossCleave {
    private BossCleave() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_boss_cleave");

    /** Common mod constructor (after the boss's rig anchors are defined, see {@link WeaponTrail}). */
    public static void register() {
        Effects.register(ID, new Effects.Definition(50, 6, 0xffff3020, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withPriority(Effects.Priority.HERO));
        Effects.timeline(ID, Timeline.builder(50).phase("telegraph", 0, 22, 4, 2).phase("cleave", 22, 30, 0, 2)
            .track("danger", keyframe(0, 0f), keyframe(20, 1f), keyframe(24, 0f)).marker("impact", 27).build());
        Point base = Point.socket(WeaponTrail.BASE, 0, 0, 0), tip = Point.socket(WeaponTrail.TIP, 0, 0, 0);
        Effects.trails(ID,
            Trail.sweep(base, tip).lifetime(12).emitPhase("cleave").priority(Light.Priority.IMPORTANT)
                .gradient(0xffffffff, 0xffff6030, 0x00800000).intensity(1.8f).build(),
            Trail.motion(tip).width(.25f).lifetime(30).emitPhase("cleave").priority(Light.Priority.DECORATIVE)
                .gradient(0xffffa040, 0x00ff2000).build());
        Effects.lights(ID,
            Light.disc(Point.facing(0, 0, 3), 3).color(0xffff2010).intensity(1.5f).priority(Light.Priority.CRITICAL)
                .track(Light.Param.WEIGHT, "danger").build(),
            Light.point(tip).color(0xffff7030).intensity(2).radius(6).weightPhase("cleave").build());
    }
}
```

### Budgets and quality

Trail limits are their own (`TrailBudget.Limits`), selected by the profile in use (AUTO included) and scaled by the
client option `quality.trailDetail` (25..200 %, default 100). Absolute maxima: 256 trails, 32 768 segments, 96 draw
calls.

| Profile | Trails drawn | Segments | Draw calls | Max subdivisions | Simplify angle | CPU ceiling | Vertex buffer at cap |
|---|---|---|---|---|---|---|---|
| LOW | 64 | 2 500 | 16 | 1 | 6° | 1.0 ms | 273 KiB |
| BALANCED | 128 | 6 000 | 32 | 2 | 3° | 1.5 ms | 656 KiB |
| HIGH | 192 | 12 000 | 48 | 3 | 1.5° | 2.5 ms | 1.3 MiB |
| ULTRA | 256 | 18 000 | 64 | 4 | 0.75° | 3.0 ms | 1.9 MiB |

Per trail: ≤ 256 samples (~16 KiB), ≤ 2 048 polyline points after subdivision. Per instance: ≤ 8 trails. Orphans
(fading after the instance ended): ≤ 128 instances.

**How the defaults were derived.** Measured mesher cost ~0.19 µs per segment (`testTrails` MEASURE, container CPU)
plus ~0.1 µs per segment for the buffer writes; the CPU ceilings of 1–3 ms therefore hold ~3 000–10 000 segments
on this CPU and about twice that on a desktop CPU. A busy combat scene in the lab (sword + projectile + integration)
uses 100–300 segments; the stress scene (192 trails) uses 3 000–7 000. Trail **counts** are generous because a trail
costs its segments, not a draw call (runs are shared); the count cap protects the sampling cost of resident trails.
The light budgets were not copied.

**Coverage first — degradation order** (`TrailBudget.allocate`), applied to the lowest priority, farthest trails
first: (1) fewer subdivisions; (2) no subdivision, straight runs simplified (corners and discontinuities kept);
(3) stronger simplification — the retained history is not shortened, the reach and shape stay; (4) only then
DECORATIVE trails are dropped, then NORMAL ones. IMPORTANT and CRITICAL trails are never dropped by the segment budget.
Above the profile's trail **count** cap, the lowest-priority, farthest trails are not drawn (counted as rejected).
A level rises at once and falls only after 30 calm frames (no oscillation); a CPU governor raises a floor level
while the preparation time stays above the profile ceiling for 10 frames and lowers it after 120 calm frames.
Texture animation costs nothing extra (UVs on the CPU), so it is never degraded.

### F7 page 4: trails

F7 now has four pages; the fourth shows: resident, rendered, culled, simplified, rejected by budget, orphans fading;
ended naturally (total), rejected (total), cleared by stops, cleared at markers; samples, segments, vertices, draw
calls, textures; buffer KiB, uploads (frame and total), CPU preparation time and the limits in use. With no trail:
"Trails: none resident (no cost)".

### Trail Laboratory

`/vfxsample trail <demo>` (VFX Sample 1.15.0, `example.vfxsample.trails.TrailLab`); scenes start 8 blocks ahead of
the player, facing them.

| Command | Shows |
|---|---|
| `sword` | swept surface between two sockets captured every frame from a **real animated model part** (armor stand right arm, server-animated pose, 1.8 scale), with a light on the tip. Generic capture mechanism, **not GeckoLib** |
| `projectile` | fire (additive, scrolling) and smoke (alpha, repeat) trails and a light following a real arrow |
| `dash` | **simulated** anchor: a procedural zig-zag dash with an electric 4-frame sprite sheet |
| `spiral` | two procedural helices revealed by the `HEAD` track, rotation-minimizing frame, scrolling runes |
| `orbit` | three orbiting motion trails (exact sub-steps) and a procedural band |
| `textured` | repeat-mapped runes with UV scrolling and a gradient, plus a premultiplied slash |
| `fade` | ink style: emits 0–40 and 70–110 ticks, decays in between, cleared instantly at tick 95 (`clearAt`) |
| `discontinuity` | an anchor that teleports 7 blocks every second: no ribbon joins the positions |
| `integration` | a timeline-driven procedural blade (ink + energy), a CRITICAL light cookie and a beam at the impact |
| `stress <4..192> [spread|clustered]` | 4 trails per instance (script source, so the player's limits are untouched) |
| `example <projectile|ribbon|timeline|weapon>` | the compiled usage examples |
| `stop` | ends the scenes and removes the armor stands |

Textures are original and generated by `python3 scripts/make_trail_textures.py` (byte-identical): `ink.png`,
`fire.png`, `electric.png` (4-frame sheet), `runes.png`, `slash.png` (premultiplied), and the engine's `soft.png`.

| | |
|---|---|
| ![sword](../trail-previews/sword.jpg) sword (captured rig) | ![projectile](../trail-previews/projectile.jpg) projectile |
| ![spiral](../trail-previews/spiral.jpg) spiral | ![orbit](../trail-previews/orbit.jpg) orbit |
| ![textured](../trail-previews/textured.jpg) textured | ![discontinuity](../trail-previews/discontinuity.jpg) discontinuity |
| ![fade](../trail-previews/fade-emitting.jpg) fade, emitting (ink) | ![fade](../trail-previews/fade-decaying.jpg) fade, decaying |
| ![integration](../trail-previews/integration.jpg) integration | ![dash](../trail-previews/dash.jpg) dash (simulated anchor) |

Quality profiles, same scene (stress 192, spread; llvmpipe):

![profiles](../trail-previews/profiles-stress.jpg)

### Validation

| Check | Command | Result (this branch) |
|---|---|---|
| Pure trail tests: geometry (straight, curved, rapid rotation, dual-anchor reconstruction, repeated points, zero-length segments, orientation, UV continuity, width and taper, finite output), sampling (frame-rate-independent lifetime, high speed, adaptive density, history limits, teleports, tick/frame-rate stability), life cycle, budget, mesher cost | `./gradlew testTrails` (also in `checkBudget`) | 828 checks pass |
| In game, one client launch with the lab | `xvfb-run -a ./gradlew testTrailsGame` | 60 checks pass |
| Build regressions: API compatibility, API docs, shaders (the trail core shader with the game's `fog.glsl`), recipes, version | `./gradlew build` | green |
| Server and Terrain API regression | `./gradlew testGame` | 82 checks pass |
| End-of-instance life cycle | `xvfb-run -a ./gradlew testOrphans` | 10 checks pass |
| Light Engine compatibility | `xvfb-run -a ./gradlew testLight` | 17 checks pass |

Software rendering (Mesa llvmpipe) proves correctness and trends only; no GPU performance is claimed.

### Performance observations

Measured on llvmpipe in a container (frame times are dominated by software rasterization; use them as trends):

- Idle: zero uploads, zero draw calls, zero resident trails.
- Single demos: 13–285 segments, 1–3 draw calls, 0.1–0.4 ms CPU preparation.
- Stress, 192 trails in 48 instances: 1 draw call (one texture), ~820 (LOW) to ~7 600 (ULTRA) segments; CPU
  preparation 0.8–2.9 ms. LOW and BALANCED draw 64 and 128 of the 192 (their count caps keep the highest-priority,
  nearest trails); HIGH and ULTRA draw all 192. On this slow CPU the governor keeps the drawn trails simplified at
  every profile rather than removing more of them.
- Mesher: ~0.19 µs per segment; history: 16 KiB per 256-sample emitter; ULTRA buffer at cap: 1.9 MiB.

### Physical GPU procedure (RTX 4060)

Use the existing recording infrastructure (F7, `/calamidade_client record <s>` CSV, `docs/TESTE-REAL.md`):

1. Build: `./gradlew dist` and `./gradlew -p examples/vfx-sample build`; install `calamidade_awakening-0.16.0.jar`,
   `vfx-sample-1.15.0.jar` and RimuLib 1.3.0. 1920 × 1080, VSync off, render distance 12, flat creative world, night.
2. Baseline: no effect, `/calamidade_client record 20` (idle cost must equal 0.15.0).
3. For each profile (F8: LOW, BALANCED, HIGH, ULTRA), from the same spot and look:
   `/vfxsample trail stress 192 spread`, wait 5 s, `/calamidade_client record 20`, F7 page 4 screenshot; repeat with
   `clustered`; then `/vfxsample trail stop`.
4. Combat scene: `/vfxsample trail sword`, `/vfxsample trail integration` (repeat every 4 s), `/vfxsample coverage arena`
   together (trails + 192 lights), record 20 s per profile.
5. Report p50/p95 frame time per profile, F7 trail CPU ms, segments, draw calls, and whether any trail flickered or
   changed shape between profiles. Expected: no visible change of reach or shape; LOW simpler, never empty.

### Known limitations

- **Not HDR.** Brightness above 1 saturates; there is no bloom of trails unless an addon adds a post pass.
- **Rig poses are client side.** Sockets use what the renderer captured; entities not rendered this frame use the
  carried pose or the static spec. Server code never sees animated bone poses.
- **History reflects what each client saw.** A client that joins late or regains an entity after tracking loss starts
  a fresh history; pose updates at 20 Hz (like the armor stand arm) are smoothed, not reconstructed.
- **Through walls is global per trail.** No partial occlusion effects (silhouettes) in phase 1.
- **One shared shader.** No per-trail custom shader in phase 1 (see Extension point).
- **Lights pass interaction.** The engine lights pass runs after world geometry and may tint the pixels behind a trail
  (trails do not write depth); trails themselves are not lit.
- **Translucency order** is per trail (far to near inside a state group), not per triangle; overlapping alpha trails of
  different textures may sort imperfectly. Additive trails are order independent.
- **The end classification** is a heuristic over the existing packet (natural end, anchor gone, out of range → fade).
  A `Handle.stop()` issued in the last 3 ticks of an effect's timeline (non-sustained, or sustained and already
  released) is treated as a natural end and fades.
- **Physical GPU benchmarks of 0.16.0 are pending**; only llvmpipe trends were measured.

### Future Combat VFX integration

Reusable pieces already shaped by phase 1 needs (none extracted speculatively):

| Need of a future phase | Phase 1 piece | Status |
|---|---|---|
| Dynamic geometry, batching, texture runs | `TrailFrame` buffer + run pattern (from `SkySprites`) | reusable as is for decals and particles; extract when phase 2 needs it |
| Texture caching and animation (sheets, scrolling) | `TrailTextures` (game `TextureManager`), CPU UV animation | same |
| Curves of a 0..1 parameter | `Trail.Curve` | public, usable by any API |
| Priorities and coverage-first budgets with hysteresis | `TrailBudget` (levels, governor), `Light.Priority` | the pattern applies to particles and decals |
| Life cycle (natural end vs cut, orphans) | `TrailFrame.stopped/classify` | the same classification will be needed by decals and particles |
| Diagnostics | F7 pages | each phase adds a page |

Not implemented: decals, surface FX, impact frames beyond the existing `Effects.Impact`, distortion, a particle
engine, advanced beams. They remain phases 2–5.
