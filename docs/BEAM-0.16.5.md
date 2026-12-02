# Advanced Beam & Trail (0.16.5 Experimental)

Engine **0.16.5 Experimental**, VFX Sample **1.16.2**. Minecraft 1.21.1, NeoForge 21.1.267, Java 21, RimuLib 1.3.0.
No network change: server and clients on the same version as usual, no new packet.

This phase advances Calamidade toward the expressive beams of The Shooting Star Demo (Quasar, Hyperion, Solar Flare)
by extending the existing `Beam`, `Light` and `Trail` APIs additively: curved, segmented and spline beam paths that
follow moving points, helix strands, branching electricity, travelling reveal and retraction, endpoint flares and caps,
lights along curved paths, and trail strands, cross-sections and distance caps. Nothing reproduces a specific
third-party ability, and nothing imposes a style: every look in the laboratory is built from the public API.

## 1. Audit: what limited beams and trails

| Finding | Origin | 0.16.5 answer |
|---|---|---|
| A beam is one straight segment; curves needed stacked beams whose capsules overlap at the joints (double brightness, additive clipping) | engine | `BeamPath`: one row is a polyline evaluated as the **minimum** normalized distance to its segments, so joints never add up |
| Wave and noise move along one lateral axis fixed per beam (planar only) | engine | helix, oscillation and jitter in a path frame; the beam's own wave and noise are evaluated on the path |
| Reveal only grows from the start; no retraction, no travelling bolt | engine | `Beam.Builder.retract` / `Param.RETRACT`: the drawn span is `[retract, reveal]` |
| The only endpoint effect is the hot tip while revealing; ends are always capsules | engine | `startFlare` / `endFlare` (glow + star rays, spin, sharpness; the end flare is the moving head) and `caps(ROUND, FLAT, POINTED)` |
| No branching or secondary filaments | engine | `BeamPath.Builder.strands` and `branches`, inheriting colors, emission and material |
| `Light.along` lights the straight chord | engine | the drawn span of the path, split into `Light.Builder.pieces(n)` segment lights |
| Trails are one flat ribbon: a camera-facing ribbon seen along its motion, or an axis band seen edge-on, collapses to a line | engine | `Trail.Builder.crossSection(CROSS, TRIPLE)` |
| Trail ends taper only by age, so a fast and a slow trail end differently; no rounded tip | engine | `Trail.Builder.caps(head, tail)` in blocks along the trail (circular profile) |
| No filaments inside a ribbon | engine | `Trail.Builder.strands(...)` |
| Lab beams were single straight beams with noise; the 0.16.4 hero used a column primitive for the lance | sample | the Advanced Beam & Trail Laboratory composes paths, materials, primitives, trails, lights, atmosphere, distortion and impact frames |
| Beams have no selective bloom (the shared bloom buffer is fed by trail-lane geometry) | engine | **not changed**: beams keep the analytic halo; see Limitations |

Kept on purpose: the classic analytic beam (0.9 to 0.16.4) is **unchanged**. A beam without any 0.16.5 feature takes
exactly the old rows and the old shader branch; the WebGL preview of the real `beams.fsh` is pixel-identical to 0.16.4
on the `feixes`, `emissao_feixes` and `emissao_feixes_dia` scenes (max difference 0).

## 2. Architecture

```
Beam (+ BeamPath, Flare, Cap, RETRACT…)          Light.along(beam).pieces(n)
        │ registered per effect                           │
        ▼                                                 ▼
BeamFrame.collect ── resolves ends and via Points every frame (anchors, casters, sockets)
        │  EnginePasses.cap (HERO first, then weight)   LightFrame: BeamFrame.lightPoints
        ▼
BeamPathMath (pure)  control → arc-length table → adaptivePoints → plan (budget) → main / strand / branch
        │
        ▼
CaBeamData (27 texels, classic rows first)  +  CaBeamPath (5 + 32 texels, path rows)  →  one "beams" pass
```

- **One pass.** Path rows are drawn by the same single `beams` pass, paid exactly as before (HERO budget when a
  drawn HERO effect has beams, otherwise the common one). No fullscreen pass per beam or branch.
- **Bounded analytic evaluation.** A path row is a polyline of at most 32 points. The shader first tests the ray
  against the row's conservative bounding sphere (points + halo × spread + flares + pixel slack) and only then walks
  the segments (one texel fetch per point), keeping the nearest by `distance / width`. Core, halo, emission, rim,
  heat, material, pulses and the longitudinal gradient use the arc-length coordinate of the **full** path, so they do
  not swim when the beam is retracted or revealed.
- **Second data texture only when needed.** `CaBeamPath` is uploaded only when a path row exists; otherwise the classic
  texture is bound in its place and never read. `CaBeamInfo.y` is the first path row.
- **Pure math, tested.** `api/BeamPathMath` (no Minecraft) owns the base shapes (straight, polyline with exact corners,
  centripetal Catmull-Rom, quadratic bow), the arc-length parametrisation, the frame (world up made perpendicular to
  the chord; the instance forward for near-vertical beams), the modifiers, strands, branches, bounds, packing and the
  admission plan. `Point` resolution stays in `StageScene` (anchors, casters, aim rays, rig sockets).

### Packing

Each point is `x, y, z, packed`, with `packed = round(width × 256) × 4096 + round(s × 4095)`: the width multiplier
(0..8, 1/256 steps) and the arc fraction of the full path (0..1, 1/4095 steps), exact in single precision. GLSL decodes
with `floor(p / 4096) / 256` and `(p − floor(p / 4096) × 4096) / 4095` (checked by `testBeams`).

## 3. API

### Paths (`BeamPath`)

```java
Beam whip = Beam.builder(Point.casterEye(0, -.55, 0), Point.casterAim(12))
    .width(.12f, .9f).color(0xffffffff, 0xffff4fd0)
    .path(BeamPath.arc(1.2, -.8)                       // bow: up, side (blocks)
        .oscillate(.7f, 5, .35f)                       // amplitude, wavelength (blocks), speed (blocks/tick)
        .helix(.12f, 4, 2)                             // radius, turns over the path, turns per second
        .taper(Trail.Curve.linear(1, .25f))            // width from start (0) to end (1)
        .strands(3, .26f, 3, 1.5f).strandStyle(.35f, .55f)
        .build())
    .caps(Beam.Cap.ROUND, Beam.Cap.POINTED)
    .endFlare(Beam.Flare.of(0xffffd0f0, .45f, 1.8f).rays(4).spin(1))
    .emission(Emission.plasma(0xffff4fd0).core(0xffffffff, 3).heat(.7f).build())
    .build();
```

| Factory | Shape |
|---|---|
| `BeamPath.straight()` | the segment between the ends (with modifiers, strands or branches) |
| `BeamPath.through(Point... via)` | polyline start → via (1..8) → end, sharp corners (drawn with exactly its corners when unmodified) |
| `BeamPath.spline(Point... via)` | centripetal Catmull-Rom through start, via, end (no overshoot) |
| `BeamPath.arc(up, side)` | quadratic bow whose middle sits `up` blocks toward the world up and `side` blocks sideways |

Modifiers (attached at both ends within `min(2, 25 % of the length)` blocks): `helix(radius, turns, turnsPerSecond)`,
`oscillate(amplitude, wavelength, speed)`, `jitter(amplitude, cell, rerollsPerSecond)` (deterministic per instance and
reroll slot), `taper(Trail.Curve)`, `segments(maxPoints)`. Secondary geometry: `strands(count ≤ 6, radius, twist,
turnsPerSecond)` + `strandStyle(width, intensity)`; `branches(count ≤ 8, length, angleDegrees, rerollsPerSecond)` +
`branchStyle(width, intensity)`. Control points are `Point`s: center and facing offsets, world, anchor, caster, eyes,
aim and rig sockets, resolved every frame, so a path follows moving entities, weapons, projectiles and targets. A
missing entity hides the beam, as for the ends.

Guideline: a helix or strand needs about 10 points per turn to look round; with the 32-point limit keep the twist at
≤ 3 turns per beam (more turns read as a zigzag, which can be a style).

### `Beam` additions

| Member | Meaning |
|---|---|
| `Builder.path(BeamPath)` | the path above |
| `Builder.startFlare(Flare)`, `endFlare(Flare)` | endpoint glows; `Flare.of(argb, size, intensity).rays(n).spin(turnsPerSecond).sharpness(0..1)`; the end flare follows the reveal (moving head) |
| `Builder.caps(start, end)` | `Cap.ROUND` (capsule, default), `FLAT` (cut across the axis, 1.5-pixel edge), `POINTED` (narrows over ~4 halo widths) |
| `Builder.retract(fraction)` | start of the drawn span |
| `Param.RETRACT`, `PATH_AMOUNT`, `FLARE_START`, `FLARE_END`, `BRANCH_GROWTH`, `STRAND_SPREAD` | new track targets, appended after `TO_Z` (binary compatible) |
| `advanced()`, `sampleShape(sampler)` / `Beam.Shape` | whether the beam takes the path branch; the 0.16.5 parameters at one moment |

`Beam.State`, its constructor and every 0.9 to 0.16.4 member are unchanged.

### Lights along curved paths

`Light.along(beam).pieces(n)` (1..8, default 1) splits the light into `n` segment lights over the drawn span of the
path (base shape, bow and retraction; not jitter or noise, which would make the light crawl). Each piece is one light
of the frame budget, with the light's priority; 2..4 pieces cover an arc or a whip. Visual emission, the optical halo
and terrain illumination stay independent: the beam's `Emission` never creates lights, and the lights never change the
beam's look.

### Trail additions

| Member | Meaning |
|---|---|
| `crossSection(FLAT, CROSS, TRIPLE)` | extra ribbons turned about the direction of travel (motion and path ribbons; sweeps ignore it) |
| `strands(count ≤ 4, spread, wavelength, speed)`, `strandWidth(fraction)` | thinner ribbons whose centers swing across the ribbon; on a sweep they run across the swept span |
| `caps(head, tail)` | rounded caps in blocks along the trail, independent of age and lifetime |
| `ribbons()` | 1 + extra ribbons; the trail budget multiplies the segment estimate by it |

Defaults keep the 0.16.4 geometry exactly (one ribbon, no caps; checked by `testBeams`). History, discontinuities
(teleports, anchor loss, respawn, dimension change), `breakOn`, smoothing and the rotation-minimizing `TRANSPORT`
facing are unchanged and apply to the extra ribbons too, so abrupt direction changes, teleports and cancellations
never produce long segments or invalid geometry.

## 4. Performance and quality scaling

| Resource | LOW | BALANCED | HIGH | ULTRA |
|---|---|---|---|---|
| Rows of the beams pass (classic + path + secondary) | 16 | 64 | 128 | 128 |
| Points per drawn path | 12 | 20 | 28 | 32 |
| Path points per frame (all advanced beams) | 160 | 640 | 1 536 | 2 560 |
| Strands per beam | ≤ 1 | half | all | all |
| Branches per beam | none | half | all | all |
| Trail extra ribbons | none | cross-section + ≤ 2 strands | all | all |
| Material layers / octaves | 1 / 2 | 2 / 3 | 2 / 3 | 2 / 4 |

- **Adaptive tessellation.** Points come from what the shape needs (turning angle / 9°, ~10 per helix turn, 8 per
  wavelength, one per jitter cell) capped by the request, the profile and the projected size (one point per 6 pixels
  of the drawn span, at least 6). Straight paths are 2 points; unmodified polylines exactly their corners. Only the
  visible span is evaluated.
- **Admission (`BeamPathMath.plan`).** Beams arrive in the cap's order (HERO effects first, then weight). Primaries
  take rows first; if their points exceed the budget every primary is scaled down proportionally, never below its
  silhouette (2 points straight, 4 curved). Strands and branches come after all primaries, primary by primary in the
  same order, while rows and points remain. So optional filaments and branches go first, then detail, and the
  primary silhouette last; HERO beams are kept ahead of everything else.
- **Shared budgets preserved.** The beams pass row cap, the trail lane's segment and draw budgets, the 0.16.4 shared
  trail/primitive segment admission (HERO first) and the light budgets are unchanged; trail extras and light pieces
  count inside them.
- **Inactive cost.** No beam, no pass. Classic-only frames do not upload the path texture.
- **CPU.** `testBeams` measures ~0.5 ms per frame on this JVM for 32 curved primaries with helix and jitter plus 96
  strands at the ULTRA cap (control, arc-length table, evaluation; scratch arrays are reused, with a few small
  per-frame allocations).
- **GPU.** Per pixel, a path row costs one ray-sphere test, and inside its sphere one ray-segment test and one texel
  fetch per point. Not measured on a physical GPU (see Validation).

## 5. Composition recipes

- **Layered laser:** `Emission` core (white-hot) + halo inner/outer + rim (sheath) + `heat`; a streak material for
  travelling highlights; pulses for wavefronts; two thin strands; FLAT start cap at the emitter, rayed end flare at the
  impact; `Light.along` for the corridor and a point light with `sourceRadius`/`highlight` at the impact.
- **Saturated vs. white-hot vs. dark energy:** `whiteHot(0)` keeps the hue at any intensity; `whiteHot(.6..1)` burns
  the hottest part white; for dark energy with luminous borders use a dark halo color, low `body`, a bright `rim`
  and `backdrop` (day readability). No automatic whitening is applied.
- **Restrained Minecraft-style:** `Cap.FLAT`, no flares, a straight or segmented path, `Emission.neon` with low halo
  spread, no strands; LOW keeps the silhouette.
- **Orbital strike:** a vertical straight path 100+ blocks long, reveal 0→1 in a few ticks (the end flare is the
  falling head), FLAT top cap, strands, falling pulses, `Light.along(...).pieces(2)`, ground light and ring, impact
  frame on the marker, shockwave and heat distortion; retract afterwards. Give the definition a radius that covers
  the whole beam (frustum test 2.5 × radius) and a range beyond the default.
- **Following a rig:** use `Point.socket("hand", ...)` / `Point.socketAim(...)` for the ends and via points; the path
  is rebuilt every frame from the captured pose. Gameplay (hit, damage, terrain) stays in server cues with
  `RigAnchors.approximate`; visual LOD never affects it.
- **Sync:** drive `PATH_AMOUNT`, `BRANCH_GROWTH`, emission `GAIN`, light `WEIGHT` and distortion radius from the same
  `Timeline` oscillator or track.

## 6. Laboratory (VFX Sample 1.16.2)

`/vfxsample beam <demo>`; effects appear 14 blocks ahead (24 for `orbital` and `hero`), oriented to the view.

| Command | Shows |
|---|---|
| `laser` | layered laser: core, halo, rim sheath, streak material, pulses, two filaments, rayed muzzle and impact flares, extension and retraction, lights |
| `curve` | spline through four points; bolts travel along it (reveal + retract cycles); breathing path amount; drifting end; gradient; four light pieces |
| `whip` | plasma whip from the caster's hand to their aim (follows the player): bow, travelling oscillation, helix, taper, pointed tip, three filaments, a pulsing crack |
| `branch` | jagged bolt with growing, rerolling branches and a crackling arc between two rods; one FLICKER oscillator drives beams, branches and light |
| `slash` | procedural blade sweep with filament strands (`Trail.sweep` with sockets for a rig), a tip trail with a cross-section and caps, an energy-wave arc beam with pointed ends flying forward |
| `orbital` | targeting ring and guide beam, a 140-block lance falling in 6 ticks, strands, pulses, impact frame, shockwave, ground light, retraction |
| `hero` | HERO "Convergence Lance": six curved beams carrying energy into a forming star, forks, a lance with strands and branches, impact frames, lights along paths, shockwave, heat haze, atmosphere, camera |
| `stress <n>` | n cells (1..16), each a spline beam with strands, a branching bolt, a helix beam and a strand trail |
| `stop` | stops the player's lab effects |

## 7. Validation

| Check | How | Result |
|---|---|---|
| API compatibility | `./gradlew checkApiCompat` (part of `build`) against the 0.12.0 and 0.13.0 baselines; `checkApiDocs` (Javadoc on every public member) | pass |
| Path math, anchors, tessellation, strands, branches, admission, packing mirror, GLSL reserved words, trail extras, CPU cost | `./gradlew testBeams` (also in `checkBudget`): 91 checks | pass |
| Shader compilation | `checkShaders` (glslangValidator, all fx shaders) | pass |
| Classic beams unchanged | `node scripts/previa_passes.cjs feixes emissao_feixes emissao_feixes_dia` with the 0.16.4 and 0.16.5 `beams.fsh` | pixel-identical |
| Path rows, flares, branches, depth occlusion | `node scripts/previa_passes.cjs feixes_caminho feixes_caminho_dia` (real shader, synthetic scene with depth) | visual check, see `build/previa/` |
| Laboratory registration | every `BeamLab` effect registers (tracks, phases, beam-before-light) | pass |
| In game (one client launch) | `xvfb-run -a ./gradlew testBeamsGame` (requires `testGame` and the sample built): every demo, HERO end, HERO admission under stress on HIGH/BALANCED/LOW, cancellation, idle afterwards | 46/46 pass (details in VALIDACAO.md) |

Found and fixed by the in-game run: Mesa rejects `packed` as an identifier (glslangValidator accepts it); the shader
now avoids it and `testBeams` scans for reserved words.

Not claimed: physical-GPU performance, shaderpack compatibility, visual equivalence to The Shooting Star Demo.

## 8. Limitations

- **No selective bloom on beams.** The shared bloom buffer is fed by trail-lane geometry; beams keep their analytic
  halo (`Emission.halo` spread up to 4 half-widths). A beam that needs bloom can pair with a trail-lane primitive
  (`Primitive.streak`/`column` with `bloom`) along it.
- **No texture sampler on beams.** Beam detail comes from the 0.16.4 procedural `EnergyMaterial` (planar coordinates:
  blocks along the path, halo widths across). Image-textured beams remain future work.
- **32 points per path.** Long, highly detailed paths (many helix turns, very fine jitter) reach the limit; split them
  into several beams or reduce the twist.
- **Strands and branches inherit the beam's emission and material** (scaled); they have no independent style beyond
  width and intensity fractions.
- **Branch origins are pseudo-random** per reroll slot and only inside the drawn span; they are not guaranteed to
  hit terrain or targets (visual only).
- **Light pieces follow the base shape**, not jitter, noise or helix (intentional).
- **Trail caps on sweeps** are measured along the base edge (the odometer of the first point), which moves little for
  a blade pivoting near the hilt; use them on motion and path ribbons.
- Physical GPU cost, Iris/Oculus shaderpacks and two-client synchronization are not validated in this phase.
