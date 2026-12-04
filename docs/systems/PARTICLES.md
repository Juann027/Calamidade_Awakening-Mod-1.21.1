# Particles

> **Canonical system chapter** (since 0.17.2). It consolidates the former chapters `PARTICLES-0.16.8.md`, kept verbatim below as numbered parts (older parts are in Portuguese and are not translated, per the language policy). The old file names remain as short redirect pages.

## At a glance

- **Use it for:** large populations of simple visual elements — sparks, dust, embers, smoke, energy motes, bursts — on points, shapes, beam paths, sockets and terrain fronts.
- **Public API:** `ParticleEmitter` (`Effects.particles`, up to 8 emitters per effect); looks through `Primitive` + `Emission` + `EnergyMaterial`; end policy `Cancel.DRAIN` / `CLEAR`.
- **Engine code:** `client/ParticleFrame` (a sub-lane of the trail batch, core shader `trail`); pure core `api/ParticleMath`, `api/ParticleBudget`. Vanilla's `ParticleEngine` is not touched.
- **Tests:** `./gradlew testParticles`, `xvfb-run -a ./gradlew testParticlesGame`.
- **Lab:** `/vfxsample particle <demo>` (Particle Laboratory, including the vanilla vs native comparison).
- **Related:** [Trails & Ribbons](TRAILS.md), [Materials & Emission](MATERIALS_EMISSION.md).

## Agent notes

Task guidance moved here from `AGENTS.md` and the `calamidade-efeitos` skill in 0.17.2 (load it only when working on this system).

### From AGENTS.md — Particle Engine (0.16.8 experimental)

Use [docs/systems/PARTICLES.md](#part-1--particle-engine-0168-experimental) before adding sparks, dust, embers, smoke, energy motes or any
mass of small visual elements. Reach for `ParticleEmitter` (`Effects.particles`, up to 8 per effect) instead of many
`Primitive`s, vanilla `sendParticles` loops or one effect per particle. Particles are a sub-lane of the trail batch (same
buffer, `trail` shader, textures and bloom; own caps in `api/ParticleBudget`), pooled per emitter, deterministic per
index (`api/ParticleMath`), and simulated on the client from the instance clock: no packet, no per-particle object,
draw, light, trail or decal. Keep simple emitters on the analytic path (no turbulence, attract, orbit or collide);
advanced looks (`look(Primitive)`) cost one emission row per emitter. End policy is explicit (`Cancel.DRAIN` default,
`CLEAR`), applied the same on every end. Vanilla's `ParticleEngine` is not touched. Tests: `testParticles`,
`xvfb-run -a ./gradlew testParticlesGame`; lab `/vfxsample particle <demo>`.

### From the effect skill — Native particles (0.16.8)

Chapter: `docs/systems/PARTICLES.md`. `Effects.particles(id, ParticleEmitter...)` (up to 8) after `register`, `timeline`
and, for `ParticleEmitter.along(beam)`, after `Effects.beams` with that beam. Origins: `at(Point)` (center, anchor,
caster, socket, `Point.terrainFront`), `between(a, b)`, `along(beam)`; shapes `sphere`, `hemisphere`, `disc`, `ring`,
`box`, `cone`, `surfaceOnly()`. Emission: `rate`, `burstAt(marker, n)`, `burstAtTick`, `window`/`startAt`/`stopAt`,
`emitPhase`, `track(Param.RATE, ...)`; set `maxParticles` (default 512) for dense emitters. Keep simple emitters
analytic (gravity, drag, acceleration only); `turbulence`, `attract`, `orbit`, `collide` switch to the bounded
integrated path. Looks: `colors`, curves, `texture` + `sheet`, `pixelated`, `lit`, `facing(VELOCITY).stretch(...)`,
`blend(ADDITIVE)`, `look(Primitive.billboard(...).emission(...))` for energy (one row per emitter). End: `cancel(DRAIN)`
(default, `aftermath` ticks) or `CLEAR`. Pair an explicit `Light`/`Decal` on the same track when the scene needs them.
Lab: `/vfxsample particle basic|emitters|sparks|smoke|embers|energy|collision|terrain|hero|compare|stress|stop`.
Tests: `./gradlew testParticles`, `xvfb-run -a ./gradlew testParticlesGame`.

## Parts

1. [Particle Engine (0.16.8 Experimental)](#part-1--particle-engine-0168-experimental) — from `PARTICLES-0.16.8.md`

---

## Part 1 — Particle Engine (0.16.8 Experimental)

Engine 0.16.8 adds a native, opt-in particle system for effects: `ParticleEmitter` (`Effects.particles`, up to 8
emitters per effect). It is built for large populations of simple particles (sparks, dust, embers, smoke, energy motes)
that must stay cheap, deterministic and synchronized with the rest of an effect's timeline. It does **not** replace or
patch Minecraft's `ParticleEngine`: vanilla particles keep working exactly as before, and the two can be used side by
side.

VFX Sample 1.16.5 shows every feature in the Particle Laboratory (`/vfxsample particle <demo>`).

### 1. Functional overlap audit

This audit was done before writing code (the permanent rule in AGENTS.md, "Overlap audit"). For each need: does it
already exist, can it be composed, extended, or does it need new infrastructure?

| Need | Existing system | Decision |
|---|---|---|
| Batched camera-facing quads, textures, alpha/additive blend, bloom | Trail lane (`TrailFrame`: one vertex buffer, `trail` core shader, `TrailTextures`, `EmissionGlow`) | **Reused.** Particles are a sub-lane appended to the same batch, with their own caps. No new shader, no new pass. |
| Emissive / energy look on a quad | `Primitive` billboard/disc + `Emission` + `EnergyMaterial` rows | **Reused.** An advanced look is a radial `Primitive` template; one emission row per emitter (never per particle). New row flag `FLAG_PARTICLE` (64) so the shader reads each particle's own age and color. |
| One big glowing shape, a single flare | `Primitive` | Not a particle. Use `Primitive`. |
| Continuous ribbons, weapon trails | `Trail` | Not a particle. Use `Trail`. |
| Marks on surfaces | `Decal` | Not a particle. Particles never create decals. |
| Light on the world | `Light` | Not a particle. Particles never create lights; pair an explicit `Light` on the same track. |
| Positions: entity anchors, rig sockets, caster, terrain front | `Point` | **Reused** for emitter origins and attractors. |
| Birth along a beam | `Beam` / `BeamPath` (`BeamPathMath`) | **Reused** (`ParticleEmitter.along(beam)`), the same sampling as `Light.along`. |
| Curves over life, blend modes, priorities | `Trail.Curve`, `Trail.Blend`, `Light.Priority` | **Reused.** |
| Timeline control | `Timeline` phases, markers, tracks | **Reused** (window, markers, phase weight, `Param` tracks). |
| Mass simulation, emission scheduling, particle lifecycle, particle budgets | none | **New** (`ParticleEmitter`, `api/ParticleMath`, `api/ParticleBudget`, `client/ParticleFrame`). |

Nothing was duplicated: there is no second texture cache, shader, bloom, curve type or point resolver.

### 2. API

```java
Effects.register(ID, definition);
Effects.timeline(ID, Timeline.builder(200).marker("hit", 10).phase("on", 0, 200, 10, 40).build());
Effects.particles(ID,
    // sparks: a burst on a marker, velocity aligned, bounce (bounded collision)
    ParticleEmitter.at(Point.center(0, 1, 0)).cone(70, .1f).direction(0, .6f, 1).burstAt("hit", 160)
        .speed(6, 14).gravity(18).drag(1.2f).lifetime(10, 24).size(.03f, .05f)
        .colors(0xffffffff, 0xffffb43c, 0xffff6a1c).blend(Trail.Blend.ADDITIVE).intensity(3)
        .facing(ParticleEmitter.Facing.VELOCITY).stretch(.025f).collide(ParticleEmitter.Collision.BOUNCE, .35f, 2).build(),
    // smoke: continuous, lit, sprite sheet over life
    ParticleEmitter.at(Point.center(0, .3, 0)).disc(.8f).rate(28).emitPhase("on").acceleration(0, .9f, 0)
        .turbulence(.8f, .35f).lifetime(80, 120).size(.35f, .55f).sizeOverLife(Trail.Curve.smooth(.5f, 2.2f))
        .texture("mymod:textures/particle/smoke.png").sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0).lit().build());
```

Register after `Effects.register` and `Effects.timeline` (and after `Effects.beams` when an emitter uses
`along(beam)`: the beam must be registered on the same effect).

**Origins.** `ParticleEmitter.at(Point)` (center, world, anchor, caster, socket, `Point.terrainFront`),
`between(Point, Point)` (a segment), `along(Beam)` (a beam path, curved or straight).

**Shapes.** point (default), `sphere(r)`, `hemisphere(r)`, `disc(r)`, `ring(r, width)`, `box(hx, hy, hz)`,
`cone(halfAngle, r)`, segment, beam; `surfaceOnly()` for shells.

**Emission.** `rate(perSecond)` (continuous, ≤ 4000/s), `burst(n)`, `burstAtTick(tick, n)`, `burstAt(marker, n)` (≤ 8
bursts, ≤ 4096 each), `window(start, end)`, `startAt(marker)`, `stopAt(marker)`, `emitPhase(phase)`,
`maxParticles(n)` (live cap per emitter, ≤ 4096, default 512), `seed(n)`.

**Motion.** `speed(min, max)`, `direction(x, y, z)`, `spread(deg)`, `radial(speed)`, `inherit(fraction)` (anchor
velocity), `gravity`, `drag`, `acceleration`; integrated path only: `turbulence(strength, frequency)`,
`attract(Point, strength)` (negative repels; particles reaching the target die), `orbit(deg/s)`,
`collide(NONE|BOUNCE|SETTLE, restitution, maxBounces)`. `space(WORLD|EMITTER)`: in EMITTER space particles move with
the emitter.

**Look.** `size(min, max)` (half-size, blocks), `sizeOverLife`, `alphaOverLife`, `colors(...)` (1..8 stops over life),
`rotation`, `spin`, `intensity`, `facing(CAMERA|VELOCITY|FLAT|ORIENTED)`, `stretch(seconds)`, `texture`,
`sheet(columns, rows, frames, LIFETIME|LOOP|RANDOM, fps)`, `pixelated()`, `lit()` (world light), `overlay()`,
`blend(ALPHA|ADDITIVE|PREMULTIPLIED)` (default ALPHA), `priority(Light.Priority)`, `look(Primitive)` (advanced:
radial billboard or disc with Emission / EnergyMaterial).

**Tracks.** `track(Param, track)`: `RATE` (0 pauses, positive resumes), `SPEED`, `SIZE`, `ALPHA`, `INTENSITY`,
`WEIGHT`.

**End.** `cancel(DRAIN|CLEAR)`, `aftermath(ticks)` (≤ 200, default 60).

Exact signatures: [docs/ai/API-REFERENCIA.md](../ai/API-REFERENCIA.md).

### 3. Architecture

- **Server:** nothing new. Emitters are registered on both sides like beams and lights; the client derives every
  particle from the instance clock. **No packet, no per-particle networking**, no new channel.
- **Client:** `client/ParticleFrame`, owned by the trail lane (`TrailFrame`). Per instance, per emitter, one pooled
  structure-of-arrays (`float`/`int` arrays: birth, life, position, velocity, flags), grown in place and reused; no
  per-particle Java object, effect or `Primitive`.
- **Two paths.**
  - *Analytic* (default): an emitter without turbulence, attraction, orbit or collision. Each particle keeps only its
    spawn data; the position at any age is closed-form ballistic motion with linear drag
    (`f1 = (1 − e^(−kt))/k`, `f2 = (t − f1)/k`, `p = v0·f1 + a·f2`). Nothing is integrated per frame; the result is
    exact at any frame rate.
  - *Integrated*: sub-steps of at most 0.05 s, at most 5 per frame. Collision tests are capped per profile per frame.
- **Determinism.** Every particle has an index; all its random properties come from a SplitMix64 hash of
  (instance seed, emitter index, emitter seed, particle index, channel). Constant-rate emission spawns at exact times
  (a carry accumulator); bursts use a separate index space. Two clients see the same particles.
- **Rendering.** After trails and primitives, particles are meshed into the same vertex buffer and drawn in runs that
  merge identical state (texture, blend, depth mode, pixelation). Consecutive emitters with the same state share one
  draw. Runs are capped per profile (`ParticleBudget.Limits.draws`).

### 4. Life cycle

| Event | What happens |
|---|---|
| Emission window / marker / phase / `RATE` track | Starts, pauses (rate 0) or resumes emission. **Stopping emission never removes particles**: they live out their lifetime. |
| Instance end (natural expiry, `Handle.stop`, range exit, anchor removal) | The emitter's `Cancel` policy, the **same for every end**: `DRAIN` (default) stops emission and lets particles decay for at most `aftermath` ticks; `CLEAR` removes them at once. |
| Level change, disconnect, resource reload, trails option off | Every particle and instance is removed at once. |
| Out of range | The emitter stops spawning (dormant) and is not drawn; it resumes when the camera comes back in range. |

The end policy is **explicit and never guessed from timing**. This is deliberately different from the decal
aftermath, where an end close to the natural end is approximated as natural. A future engine version may add
reason-aware ends (natural end vs. cancellation) for every system at once; see the roadmap.

**Multiplayer and late join.** Every client simulates locally from the instance clock: no particle is sent. A player who
arrives late reconstructs the analytic population alive at that moment (the emission schedule is exact), so the scene
matches. Integrated particles (turbulence, attraction, orbit, collision) and burst particles emitted before arrival are
not reconstructed: the late joiner sees them from the next emission on. Particles are visual only: no gameplay, no
damage, no block interaction beyond bounded collision reads on the client.

### 5. Budgets and performance rules

Particles have their own caps per profile; no existing lane budget was raised.

| Profile | Drawn | Resident | Emitters drawn | Draw runs | Collision checks | Coverage (screens) | Advanced looks |
|---|---|---|---|---|---|---|---|
| LOW | 2 000 | 4 000 | 32 | 4 | 512 | 3 | 8 |
| BALANCED | 6 000 | 12 000 | 64 | 6 | 1 024 | 6 | 16 |
| HIGH | 12 000 | 24 000 | 128 | 8 | 2 048 | 10 | 32 |
| ULTRA | 20 000 | 40 000 | 192 | 12 | 4 096 | 16 | 48 |

- **Admission:** priority first (HERO effects promote NORMAL emitters to IMPORTANT), then nearest; each emitter takes
  what is left of the drawn cap, the coverage (overdraw) cap and the emitter cap. An emitter over its share is
  decimated uniformly (every k-th particle), so its shape survives.
- **Density:** IMPORTANT/CRITICAL/HERO always 1. DECORATIVE and NORMAL thin out on LOW (0.5; DECORATIVE 0.35) and
  BALANCED (0.75), and with distance (×0.6 beyond 48 blocks, ×0.3 beyond 96), deterministically per index, before
  anything important is thinned.
- **Spawning:** important emitters spawn first; the resident cap refuses the rest (counted as *refused*).
- **Culling:** emitter bounds against the frustum and the effect range; culled emitters are not meshed or drawn (their
  analytic particles need no work to stay correct). An emitter beyond the effect's range stops spawning (*dormant*).
- **Advanced looks** over the cap fall back to the cheap path (counted as *look fallbacks*).
- **Idle:** with no particle instance, the lane does no work and allocates nothing (checked in game).
- **Never per particle:** no draw call, pass, packet, light, trail, decal or distortion.

F7 (Trails page) shows the particle lines: instances, emitters, alive/drawn/culled/rejected/thinned/refused,
integrated, collisions, runs, rows, draining, the lane's CPU (simulate + mesh) and allocation per frame, and the
profile caps.

### 6. Composition with other systems

- **Beam / BeamPath:** `ParticleEmitter.along(beam)` (beam registered on the same effect) — particles born along the
  curve, following reveal and weight.
- **Trail / RigAnchors:** `ParticleEmitter.at(Point.socket(...))` or `Point.anchor(...)` with `inherit(...)` for
  sparks shed by a weapon or projectile.
- **Primitive / Emission / EnergyMaterial:** `look(Primitive)` gives each particle the primitive's emissive or energy
  shading (one row per emitter).
- **Light:** an explicit `Light` on the same track (`heat`, a phase); particles never light the world themselves.
  `lit()` makes particles *receive* world light.
- **ImpactFrame / Distortion:** markers shared with the impact (`burstAt("strike", ...)`).
- **TerrainProgression / TerrainJobs:** `Point.terrainFront(edit, up)` emits on the moving front.
- **Decal:** a scorch decal and an ember emitter on the same `heat` track (the Particle Laboratory's `embers`).
- **Timeline / Boss / cinematics:** phases, markers and tracks drive everything; boss phases start effects that carry
  emitters like any other effect.

### 7. Particle Laboratory (VFX Sample 1.16.5)

`/vfxsample particle basic|emitters|sparks|smoke|embers|energy|collision|terrain|hero`,
`/vfxsample particle compare native|vanilla 250|1000|5000|10000`, `/vfxsample particle stress <1..32>`,
`/vfxsample particle stop`. Public API only; original textures from `scripts/make_particle_lab_textures.py`.

`compare vanilla` spawns Minecraft particles (`END_ROD`, lifetime forced to 40 ticks) on the local client in
singleplayer, matched to `compare native` (same lifetime, speed range, drag, spread, live count). It is a measurement
tool, not a networked feature.

### 8. Performance comparison: method

`testParticlesGame` runs both sides in the same client, scene and camera (HIGH profile, superflat daylight, 1280×720,
the population 10 blocks ahead): `compare native <n>` and `compare vanilla <n>` hold *n* particles alive with the same
40-tick lifetime, speed range, drag and spread, soft translucent camera-facing sprites. After 60 ticks of warm-up it
records 100 ticks of per-frame data (`RenderFrameEvent.Pre` intervals) and reports the frame median and p95, the render
thread's allocation per frame (`ThreadMXBean.getCurrentThreadAllocatedBytes`), GC count and time over the window, and
for the native side the lane's own CPU (simulate + mesh) and allocation per frame, draw runs, alive and drawn counts.

### 9. Measured results (software rendering)

Session of 2026-12-03, Calamidade Cloud container: 4 shared vCPUs, **software rendering (Mesa llvmpipe under Xvfb)**,
Java 21. Final run (79 checks, 0 failed):

| Live particles | Native frame median / p95 (ms) | Vanilla frame median / p95 (ms) | Native lane CPU | Native lane alloc | Render-thread alloc per frame, native vs vanilla | Draw runs (native) |
|---|---|---|---|---|---|---|
| 0 (baseline) | 19.69 / 25.26 | — | 0 µs | 0 B | 113 KB | 0 |
| 250 | 18.52 / 24.97 | 20.54 / 26.85 | 50 µs | 944 B | 118 KB vs 137 KB | 1 |
| 1 000 | 19.52 / 25.66 | 19.97 / 27.13 | 154 µs | 944 B | 118 KB vs 177 KB | 1 |
| 5 000 | 24.89 / 31.68 | 26.05 / 32.33 | 709 µs | 1 688 B | 125 KB vs 478 KB | 1 |
| 10 000 | 30.51 / 40.63 | 30.72 / 38.33 | 1 546 µs | 2 456 B | 133 KB vs 911 KB | 1 |

Native/vanilla frame-median ratio over the four runs of this session (same build of the comparison):
250: 0.92, 1.04, 1.05, 0.90 · 1 000: 0.92, 0.88, 0.99, 0.98 · 5 000: 0.95, 0.87, 0.91, 0.96 ·
10 000: 1.00, 1.07, 0.82, 0.99.

What this shows, and what it does not:

- **Allocation is the clear, repeatable difference.** Vanilla allocates about 0.08 KB per live particle per frame on
  the render thread (one Java object per particle, plus its per-frame work); the native lane allocates 1–2.5 KB per
  frame regardless of the population (counters and run bookkeeping; no per-particle object). At 10 000 particles that
  is ~911 KB vs ~133 KB per frame for the whole render thread (the rest of the frame allocates ~113 KB at baseline).
- **Frame time is at parity on this machine**, within run-to-run noise: the native median was between 0.82× and 1.07×
  vanilla's, better or equal in 13 of 16 pairs. The software rasterizer dominates both (the population's quads are
  filled by the CPU), so this measures CPU + llvmpipe fill, **not** GPU performance. A physical GPU is needed to
  compare GPU cost; we do not claim the native engine beats vanilla on a GPU.
- **Draw calls are equal for this simple case**: vanilla draws one batch per particle render type, the native lane
  one run per state (1 here). Uploads are of the same order (4 vertices of 32 bytes per native particle per frame,
  appended to the trail lane's existing buffer).
- **The native lane's CPU is about 0.15 µs per particle per frame** (simulation of the analytic path is nearly free;
  most of it is meshing), measured inside the frame, on 4 shared vCPUs.
- **Idle cost is zero**: with no instance, the lane does no work and allocates 0 bytes (checked before and after the
  lab).

Stress under each profile (12 stress cells, about 24 000 particles requested): every cap held.

| Profile | Alive (resident cap) | Drawn (drawn cap) | Rejected | Thinned | Runs | Lane CPU | Frame median / p95 |
|---|---|---|---|---|---|---|---|
| ULTRA | 25 518 (40 000) | 20 000 (20 000) | 5 513 | 0 | 2 | 4.2 ms | 33.4 / 46.2 ms |
| HIGH | 23 987 (24 000) | 12 000 (12 000) | 11 987 | 0 | 2 | 1.5 ms | 26.1 / 35.9 ms |
| BALANCED | 11 999 (12 000) | 6 000 (6 000) | 6 000 | 103 | 2 | 1.2 ms | 26.0 / 35.2 ms |
| LOW | 4 000 (4 000) | 2 000 (2 000) | 2 000 | 360 | 2 | 0.6 ms | 23.4 / 33.2 ms |

Lifecycle checks in the same run: stop ends emission at once and drained particles disappear within the aftermath in
every demo; DRAIN keeps particles to decay on stop and on a natural end; CLEAR removes them at once; an explicit clear
removes every particle and instance. Captures: `run/test-particles/screenshots/particles-*.png`. No visual or artistic
approval is implied: that, and physical-GPU numbers, are the maintainer's manual test.

### 10. Tests

| Command | What it checks |
|---|---|
| `./gradlew testParticles` | Pure: API validation and limits, determinism, shapes, ballistic motion against integration, the exact emission schedule, budgets (priority, coverage, decimation, density), registration and wiring, analytic cost for 10 000 particles. Part of `checkBudget`/`build`. |
| `xvfb-run -a ./gradlew testParticlesGame` | In game, one client launch: inactive cost, every lab demo (alive, drawn, image changed, stop drains), DRAIN vs CLEAR on stop, natural end, explicit clear, caps per profile under stress, vanilla vs native comparison. Report in `run/test-particles/calamidade-particles.txt`. Requires `./gradlew testGame` and the vfx-sample built. |
