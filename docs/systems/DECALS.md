# Decals & Surface FX

> **Canonical system chapter** (since 0.17.2). It consolidates the former chapters `DECALS-0.16.7.md`, kept verbatim below as numbered parts (older parts are in Portuguese and are not translated, per the language policy). The old file names remain as short redirect pages.

## At a glance

- **Use it for:** temporary marks on world surfaces — scorch marks, glowing cracks, runes, ritual circles, frost, slash marks, shock rings, addon textures — on ground, walls, ceilings and uneven terrain.
- **Public API:** `Decal` (`Effects.decals`, up to 8 per effect), `Decal.Receivers` (`SURFACE_LOCKED` default, `PROJECTED`), reveal, cooling and aftermath.
- **Engine code:** `client/DecalFrame`, `client/DecalReceiverStore`, `mixin/LevelRendererDecalMixin`; composed in the existing `terrain` surface pass (`shaders/fx/calamidade_decal.glsl`); pure core `api/DecalMath`, `api/DecalReceivers` (mirrored in GLSL).
- **Tests:** `./gradlew testDecals`, `xvfb-run -a ./gradlew testSurfaceGame`.
- **Lab:** `/vfxsample surface <demo>` (Surface FX Laboratory).
- **Known problems:** receiver-budget fallback and chunk-reload revalidation, see [LIMITATIONS.md](../LIMITATIONS.md#known-problems).
- **Related:** [Terrain](TERRAIN.md), [Lighting](LIGHTING.md), [Materials & Emission](MATERIALS_EMISSION.md).

## Agent notes

Task guidance moved here from `AGENTS.md` and the `calamidade-efeitos` skill in 0.17.2 (load it only when working on this system).

### From AGENTS.md — Decal & Surface FX (0.16.7 experimental)

Use [docs/systems/DECALS.md](#part-1--decal--surface-fx-0167-experimental) before drawing scorch marks, cracks, runes, frost, slash marks or
any mark on the world's surfaces. Reach for `Decal` (`Effects.decals`, up to 8 per effect) instead of placing blocks,
spawning flat geometry or writing a surface shader: decals are projected in the existing terrain surface pass (no new
pass), never change a block and never create a light (pair an explicit `Light` on the same track). Keep the three
layers apart: `TerrainEdit.carve` destroys, `TerrainPalette` transforms explicitly, decals are temporary visuals;
ordinary attacks keep natural materials (carve + decals; short or no terrain heat so they do not double). Pure math in
`api/DecalMath` with its GLSL mirror `caDecalCoverage` in `shaders/fx/calamidade_decal.glsl`: change one, change the
other and run `testDecals`. Decals are **surface-locked** by default (bound to the block surfaces present when they
activate: mobs and later blocks occlude them without receiving them; a destroyed receiver is invalidated); use
`.acquireExposed()` when terrain is carved under a live decal, and `receivers(Decal.Receivers.PROJECTED)` only for a
deliberate projector. Receiver masks: pure core `api/DecalReceivers`, mirrored by `caDecalReceiver` in the same GLSL
file; fed by `LevelRendererDecalMixin` (block changes). In game: `xvfb-run -a ./gradlew testSurfaceGame`. Reference
compositions: the Surface FX Laboratory (`/vfxsample surface hero`).

### From the effect skill — Surface decals (optional, 0.16.7, experimental)

- `Effects.decals(id, Decal.ground(Point.center(), 5).pattern(Decal.Pattern.SCORCH).blend(Decal.Blend.MULTIPLY)
  .color(0xff2a1a12).glow(0xffff6a1c, 3).cooling(200, 0xff5a0a02).startAt("impact").fade(3, 200).persist(900).build())`
  after `register` and `timeline` (up to 8 per effect). Factories: `ground(point, r)`, `wall(point, w, h)`,
  `ceiling(point, r)`, `at(point, w, l).orientation(yaw, pitch)`, `span(from, to, width)`.
- Projection: `depth(blocks)` (deep for crater walls), `normalFilter(minCos)` (0 for uneven terrain; .5 keeps a wall
  decal off the floor), `softness`, `round`, `roll`, `spin`, `distanceFade`.
- Receivers: default `SURFACE_LOCKED` (the mark stays on the block surfaces present when it activated; mobs and blocks
  placed later hide it without receiving it; breaking a receiving block removes that part). Add `.acquireExposed()`
  when the effect carves terrain under the live decal (crater floors and walls then join as they open). Use
  `receivers(Decal.Receivers.PROJECTED)` only for a deliberate projector (paints entities; `.receiveEntities(false)`
  keeps it on blocks). Never fix "mobs get painted" by shrinking `depth`.
- Look: `pattern(SCORCH|CRACKS|RUNES|FROST|SLASH|RING|CONTAMINATION|SOLID)` or `texture("ns:textures/....png")`
  (white on transparent takes the colors; `frames(n, fps)`, `uvScroll`, `pixelated`), `blend(ALPHA|MULTIPLY|ADDITIVE)`,
  `glow`, `emission(Emission)`, `material(EnergyMaterial)`, `reveal(RADIAL|LINEAR|ANGULAR, frontGlow)` with a `REVEAL`
  track, `track(Param.SIZE, "radius")` to grow with a shockwave.
- Lifetime: `lifetime`, `fade(in, out)`, `cooling(ticks, cool)`, `persist(ticks)` (aftermath after a natural end;
  `Handle.stop()` cancels unless `keepOnCancel()`), `weightPhase`, `priority`. Client: `SurfaceDecals.clear()`.
- Rules: a decal never changes a block and never lights the scene (add a `Light` on the same track). For ordinary
  attacks use `carve` + decals and keep terrain heat short (`cracks(0)`, short `cooling`, or `.noHeat()`) so the two
  do not double; a `TerrainPalette` only for explicit transformations.
- Reference: `docs/systems/DECALS.md`; lab `/vfxsample surface scorch|slash|runes|frost|cracks|projection|shockwave|
  aftermath|hero|stress <n>|stop` (`examples/vfx-sample/.../surface/SurfaceLab.java`). Tests: `testDecals`,
  `xvfb-run -a ./gradlew testSurfaceGame`.

## Parts

1. [Decal & Surface FX (0.16.7 experimental)](#part-1--decal--surface-fx-0167-experimental) — from `DECALS-0.16.7.md`

---

## Part 1 — Decal & Surface FX (0.16.7 experimental)

Engine **0.16.7**, VFX Sample **1.16.4**, on top of `0b1cfcf` (0.16.6). **No network channel added or changed**: a
decal is part of an effect definition (`Effects.decals`), registered on both sides like timelines and lights, and
every client derives it from the instance it already receives. Public API: additive only (`checkApiCompat` green).

Decals are **temporary visuals projected onto the world's surfaces**: scorch marks, glowing fissures, runes and
ritual circles, frost, slash marks, contamination, shock rings, heated crater edges and addon textures. They never
change a block and never create a light.

### 1. Three independent layers

| Layer | API | What it does | Lifetime |
|---|---|---|---|
| Physical destruction | `TerrainEdit.carve` | Removes blocks (undoable) | Permanent until undo |
| Explicit transformation | `TerrainPalette` (`burn`, `molten`, `vitrified`...) | Replaces blocks, opt-in only | Permanent until undo |
| Surface FX | `Decal` (this chapter) | Draws on the surfaces, changes nothing | Temporary, bounded |

Ordinary attacks keep the natural materials: compose `carve` (optionally with `.noHeat()` or short terrain heat) with
decals for the scorch, cracks and cooling. Nothing ever replaces ice, snow, sand or grass automatically. Use a
`TerrainPalette` only when the transformation is the point of the effect (a meteor core, a molten hero crater).

### 2. Quick start

```java
Effects.register(id, definition);
Effects.timeline(id, Timeline.builder(100).marker("impact", 10).build());
Effects.decals(id,
    Decal.ground(Point.center(), 5)                       // round, 5 blocks radius, on the ground
        .pattern(Decal.Pattern.SCORCH).blend(Decal.Blend.MULTIPLY).color(0xff2a1a12).alpha(.9f)
        .glow(0xffff6a1c, 3).cooling(200, 0xff5a0a02)     // ember glow cooling to deep red over 10 s
        .startAt("impact").fade(3, 200)
        .persist(900)                                      // stays 45 s after the instance (aftermath)
        .build());
```

Up to `Decal.MAX_PER_EFFECT` (8) decals per effect. `Effects.decals` validates every decal against the effect's
timeline (markers, tracks, phases) and throws at registration on a bad name.

### 3. Placement and projection

Factories (all in the instance frame: x = left, y = up, z = forward, the caster's facing):

| Factory | Footprint | Orientation |
|---|---|---|
| `Decal.ground(point, radius)` | round | pitch 90 (normal up) |
| `Decal.wall(point, width, height)` | rectangle | pitch 0 facing back toward the caster: image upright on a wall ahead |
| `Decal.ceiling(point, radius)` | round | pitch -90 (normal down) |
| `Decal.at(point, width, length)` | rectangle | ground by default; `orientation(yaw, pitch)` |
| `Decal.span(from, to, width)` | rectangle along the segment | ground by default; the length follows `to - from` on the surface plane |

The anchors are ordinary `Point`s, so a decal follows **moving anchors** (caster, target, rig sockets,
`Point.terrainFront`, timeline offsets via `track(Param.X/Y/Z, ...)`) while its instance lives; once detached it
freezes where it was.

Projection is **deferred**: the existing terrain surface pass reconstructs each pixel's world position from depth and
its normal from neighbouring depths, and every decal tests the pixel against its oriented box:

* `size(halfWidth, halfLength)`, `depth(blocks)` (half-depth along the normal, default 2, up to 24: deep boxes cover
  crater walls and uneven terrain).
* `normalFilter(minCos)` (default .35): surfaces whose normal is further than that from the decal normal are skipped,
  so a ground decal does not smear down walls and a wall decal stays off the floor. `normalFilter(0)` accepts every
  surface facing the decal (uneven terrain, crater walls).
* `softness(0..1)` edge fade, `round(boolean)`, `orientation(yaw, pitch)`, `roll(deg)`, `spin(deg/s)`.
* The depth fades over its last 40 % and the normal filter over 0.15 of cosine, so edges never cut hard.

**No projection through geometry**: only the visible surface (the depth buffer) is decorated, so foreground blocks
occlude the decal naturally. **No z-fighting**: there is no decal geometry. **No stretching**: the normal filter
rejects surfaces at grazing angles to the projection axis.

#### Receivers: surface-locked (default) or projected

A decal is a **mark on the surfaces it was placed on**, not a projector into whatever later enters its box.

| Builder | Receives | Use |
|---|---|---|
| default (`receivers(Decal.Receivers.SURFACE_LOCKED)`) | the block surfaces that existed when the decal activated | scorch, cracks, runes, frost, scars, residue |
| `.acquireExposed()` (surface-locked only) | also original blocks whose faces a destruction front exposes while the instance lives | a scorch over a crater that is still opening |
| `receivers(Decal.Receivers.PROJECTED)` | every visible surface in the box, entities included (dynamic) | a light-like projection, a holographic sigil |
| `receivers(PROJECTED).receiveEntities(false)` | every block in the box, current ones included; never entities | a projection that should skip mobs |

Surface-locked semantics:

* Mobs, players, item frames and other entities crossing the decal **occlude it without receiving it**.
* A block placed after the decal activated is not decorated (it hides the mark under it); breaking it again reveals the
  mark.
* Breaking or replacing an original receiving block **invalidates** it for good (a replacement block is not
  decorated); a property change of the same block (grass turning snowy, a slab becoming waterlogged) is not a
  replacement. The hole's walls and floor are not decorated, unless the decal acquires.
* Uneven terrain, walls and ceilings keep working: any original receiving surface inside the box can show the decal.

How (no second world render, no continuous scan): when a decal that needs one activates, the client captures a
**receiver mask** over the world-aligned cells of its box plus one cell, once (cells probed per frame are budgeted:
262 144; a larger capture waits for the next frame, and the decal is not drawn until it has its mask). A cell
receives when it holds a block with an outline that collides (or a snow layer) and at least one face toward a
non-opaque cell; non-opaque cells are recorded as open. In the surface pass, a pixel shows the decal only when the cell
behind its surface receives and the cell it faces was open, so an entity or a later block (both in cells that were
open air) never passes, and the faces of a hole (facing cells that were solid) never pass. Block changes reach the
masks through `LevelRenderer.blockChanged` (server updates and local predictions, a read-only mixin), so a mask only
changes where blocks change. Masks are packed in one shared RGBA32F texture (64 cells per texel, two masks for a
surface-locked decal), uploaded only for rows that changed; a live decal that grows or moves past its mask regrows it
(the old mask's history wins where they overlap). Projected decals that paint entities need no mask at all.

### 4. Look: patterns, textures, color and composition

* `pattern(Pattern)`: `SOLID`, `SCORCH`, `CRACKS`, `RUNES`, `FROST`, `SLASH`, `RING`, `CONTAMINATION` (procedural,
  shared noise with the materials) or `TEXTURE`. `patternScale(scale, detail)` sets repetitions and sharpness. Octaves
  drop on lower profiles (silhouettes stay).
* `texture("ns:textures/....png")`: addon image (premultiplied in the shared cookie atlas, 512 px per frame at most;
  white images take the decal's colors). `uvScale`, `uvScroll(u, v)` (animated UVs), `frames(count, fps)` (vertical
  sprite sheet), `pixelated()`. A texture still loading draws nothing (no placeholder).
* `color(argb)`, `alpha`, `colorRamp(...)` with a `COLOR` track.
* `blend(ALPHA | MULTIPLY | ADDITIVE)`: alpha over the surface, darken (scorch, soot) or add light (energy marks).
* Glow: `glow(argb, intensity)`, `emission(Emission)` (reuses the 0.16.1 emission colors), `material(EnergyMaterial)`
  (the 0.16.4 procedural plasma / electric / corona / runic layers on the glow). The glow is emissive color in the
  image; **it is not a light**: pair an explicit `Light` on the same timeline track when the scene should be lit.
* `reveal(RADIAL | LINEAR | ANGULAR, frontGlow)` with a `REVEAL` track: progressive reveal and propagation (fissures
  opening from the center, a cut drawn along a span, a circle traced around).
* `distanceFade(near, far)`: per-decal distance falloff (defaults to the effect range and the fog end).

### 5. Lifetime

Each decal has its own clock, started by `startAt(marker)` or `startAt(tick)` (default: the instance start).

| Builder | Meaning |
|---|---|
| `lifetime(ticks)` | own lifetime from its start; 0 = sustained while the instance lives |
| `fade(in, out)` | fade-in and fade-out (default 4, 20) |
| `cooling(ticks, coolColor)` | glow heat 1 → 0 (power 1.6, like terrain heat), color moving from hot to cool |
| `persist(ticks)` | may outlive its instance by this many ticks (fade-out included): the aftermath |
| `keepOnCancel()` | a stopped instance still leaves its persisting decals |
| `weightPhase(phase)`, `track(Param, track)` | timeline weighting and animation of `SIZE`, `ALPHA`, `INTENSITY`, `ROTATION`, `REVEAL`, `X`/`Y`/`Z`, `COLOR`, `WEIGHT`, `U_OFFSET`, `V_OFFSET` |

* **Natural end** (the instance's duration runs out): persisting decals detach on each client, frozen in place (spin
  continues), and play out their persistence; the others fade out.
* **Cancellation** (`Handle.stop()`, `/calamidade stop`, leaving the effect's range, the live-list reconcile): the
  instance's decals are removed at once unless `keepOnCancel()`. The server distinguishes completion from an explicit cut,
  even on the final tick. A live-list drop cancels conservatively.
* **Explicit removal** (client): `SurfaceDecals.clear()`, `SurfaceDecals.clear(effectId)`,
  `/calamidade_client decals clear`.
* **Bounds**: at most `Decal.MAX_DETACHED` (96) detached decals per client (the lowest tier, then the oldest, are
  evicted); lifetimes, persistence and cooling are capped at 6000 ticks.
* **Cleanup**: detached decals are dropped when their chunk unloads on the client, on dimension change, on disconnect;
  the GL data texture is released on resource reload and rebuilt on use.
* **No per-tick networking**: all of this is client-side, derived from the instance start and end the client already
  gets.

### 6. Integration

* **Terrain**: `Point.terrainFront` anchors and the progression's timeline track drive a `REVEAL` or `SIZE`, so a
  scorch spreads with a crater front or a span follows a trench. Keep the terrain heat short (or `.noHeat()`, and
  `cracks(0)`) when decals carry the scorch and cracks, so the two do not double.
* **Beam / BeamPath / Trail**: put the decal's anchor on the beam end point or a rig socket; `span` between two
  points for a slash or a beam scar.
* **Primitive, EnergyMaterial, Emission, Light, ImpactFrame, Distortion**: share timeline tracks and phases; the
  Surface FX Lab `shockwave` drives a RING decal, a light ring and a screen shockwave with one track.
* **Boss**: bosses start ordinary effects; their decals behave like any other (HERO priority included).

### 7. Performance and budgets

* **No new pass.** Decals are composed inside the existing terrain surface pass (one fullscreen pass for every
  decal, terrain zone and front). When no terrain zone is drawn but decals are, that same pass is paid from the
  ENGINE pool (like the coverage lights); with nothing to draw, no pass runs and the inactive frame is unchanged (the
  shader branch is skipped by a uniform count of 0).
* **Shared resources**: one RGBA32F data texture (18 texels per decal), the shared cookie atlas for textures, the
  shared material and noise GLSL, and one shared RGBA32F receiver-mask texture (1024 texels wide; allocated only when
  a drawn decal has a mask).
* **Receiver masks**: at most 2^20 cells per decal (see Limitations for larger boxes) and 262 144 mask texels (16 M cells, 4 MiB) in all; capture probes
  at most 262 144 cells per frame; updates are event-driven. A radius-16 ground decal probes about 96 000 cells once.
  In the pass, a masked decal adds at most four texel fetches per covered pixel.
* **Culling**: exact view-frustum test of each decal's bounding sphere, distance fade and the fog end; decals not yet
  started or already played out are skipped before upload.
* **Caps per profile** (LOW / BALANCED / HIGH / ULTRA): decals per frame 16 / 32 / 48 / 64; overlapping decals
  composed per pixel 3 / 4 / 6 / 8; noise octaves 2 / 3 / 4 / 4. Admission: tier first (CRITICAL > IMPORTANT >
  NORMAL > DECORATIVE, a **HERO** effect lifts NORMAL to IMPORTANT), then the nearest.
* No existing budget was raised. F7 page 3 shows a "Surface" line (live, aftermath, drawn, cap, overlap, culled, over
  cap, textured, loading, receivers pending, cancelled, expired, evicted, unloaded) and a "Receivers" line (grids, mask
  texels, captures with last and max time, waiting, invalidated, acquired, overflow); `/calamidade_client decals list`
  prints both.

### 8. Limitations

* **Translucent blocks and fluids**: the pass reconstructs positions from the depth it reads, so a decal behind
  water, glass or stained glass is decorated where that depth is, not on the translucent surface; decals are not
  designed for water surfaces. Not validated in this phase.
* **Receivers are whole cells**: an entity standing inside a cell that itself receives (a slab, a snow layer, a dirt
  path, a carpet: anything lower than a full block) can be tinted where its surface lies inside that cell; a surface
  within about 2 cm (plus 0.15 % of the distance) of a receiving surface counts as that surface. Vegetation (grass,
  flowers, crops) does not receive at all, so mobs walking through it stay clean.
* **Oversized boxes**: a decal whose box needs more than 2^20 cells (a spinning radius-64 ground decal with depth 24
  needs about 1.6 M) is rejected if no previous grid exists. Growth can retain a clipped previous footprint.
  If the 4 MiB mask pool fills, later rows are skipped in admission order. F7 counts overflow and rejections.
* **Acquisition** only happens while the instance lives. A client chunk load or unload invalidates overlapping
  grids (including the one-cell border). They wait for the normal probe budget, preserve history in unaffected
  chunks and use the reloaded terrain in changed chunks. No chunk requests. Blocks changed while absent cannot
  be identified historically. A detached decal still expires when its centre chunk unloads.
* `PROJECTED` decals keep the earlier projector behaviour by design (entities and later blocks receive).
* **Shaderpacks** (Iris/Oculus): not validated; a pack that replaces the vanilla pipeline may skip or change the
  terrain surface pass, and the decals with it. No compatibility is claimed.
* **Normals** come from depth differences: on block edges and at long distance the filter is approximate (edges are
  softened, not exact).
* Very large decals at grazing view angles cost more fill; prefer several smaller decals or a lower profile.
* Detached decals are per client: a player who joins later does not see the aftermath of an effect that ended before.

### 9. Surface FX Laboratory (VFX Sample 1.16.4)

`/vfxsample surface scorch|slash|runes|frost|cracks|projection|shockwave|aftermath|hero|stress <n>|stop`. Original
textures (`textures/decal/sigil.png`, `claw.png`, `glyph_sheet.png`, generated by
`scripts/make_surface_textures.py`); only the public API; no sample-specific shader. `aftermath` carves a small crater
with `.noHeat()` (undo with `/calamidade terrain undo`); `hero` is a HERO effect with charge runes, a helix lance, an
impact frame, a shockwave ring (decal, light and distortion on one track), energy cracks, a scorch and three scars that
stay a minute.

The **Terrain Laboratory** `crater`, `trench` and `shockwave` now carry their scorch, cracks and cooling as decals
(the terrain heat became short and crack-free so the two do not double); `meteor` and `hero` are unchanged.

Receivers in the labs: every decal is surface-locked except the `projection` wall sigil (`PROJECTED`, a deliberate
projector that paints whoever stands in front of the wall). The decals laid over terrain that is carved while they
live (Surface Lab `aftermath`; Terrain Lab `crater`, `trench`, `shockwave` scorch and cracks) use `acquireExposed()`,
so the crater floor and walls join the mark as the carve or the progressive front opens them; blocks placed into the
crater afterwards and mobs walking through it stay clean.

### 10. Validation

Executed in this session (details in [VALIDACAO.md](../VALIDACAO.md#0167-decal--surface-fx-english)):

| Command | Result |
|---|---|
| `./gradlew apiDocs`, `./gradlew build dist`, `./gradlew -p examples/vfx-sample build` | green (`checkApiCompat`, `checkApiDocs`, `checkShaders`, `checkModVersion`) |
| `./gradlew testDecals` (also in `checkBudget`) | 313 checks (receiver fix: +47 receiver checks, +5 shader wiring) |
| `./gradlew testeJogo -PtesteMods=<folder with vfx-sample-1.16.4.jar>` | 106/106 (lab definitions register; Terrain Lab demos with decals finish) |
| `xvfb-run -a ./gradlew testSurfaceGame` (llvmpipe) | 48/48: inactive frame without pass, every demo, stop, aftermath and removal, HERO end, chunk unload, caps per profile under stress 16 |
| `./gradlew testeJogo -PtesteMods=...`, after the receiver fix | 106/106 (rebuilt sample definitions register and run) |
| `testSurfaceGame`, after the receiver fix | 61/61: the above plus the five receiver scenarios below and "no receiver mask resident" when inactive |

**Receiver fix, in game** (flat stone platform, magenta `SOLID` decal of radius 3.5, depth 3, normal filter 0 so the
box reaches every face; entity shadows and smooth lighting off so only the object changes pixels; measure = magenta
share of the pixels the object or the digging changed, ignoring the shimmering one-pixel decal edge):

| Scenario | Surface-locked | Projected |
|---|---|---|
| 1. A NoAI cow standing in the decal | 0.0007 (not painted) | 1.0000 with entities; 0.0009 with `receiveEntities(false)` |
| 2. A stone block placed on the decal | 0.0000 (not painted); removed: 99.9 % of the magenta back, mean image diff 0.0001 | painted (magenta kept 100 % vs 94.9 % locked) |
| 3. A 2×2 hole dug through original receivers | 0.0000; 4 cells invalidated | — |
| 4. A 3×3 pit dug progressively, two layers | 0.4242 with `acquireExposed()` (walls and floor join; 21 cells acquired); 0.0000 without | — |

Mask captures in that run: 280 (the lab demos included), at most 9.7 ms for one capture (llvmpipe container, wall
time including world access); a radius-3.5 test decal 0.1–0.3 ms. Pure capture of a radius-16 ground decal: 15 059
probes. Inactive frame before and after the receiver cases: no grid, no mask texel.

Stress comparison on llvmpipe (trend only): inactive 24.5 ms, 128 decals at LOW 66.7 ms, at HIGH 116.7 ms per frame.
No physical-GPU performance or artistic approval is claimed. `testSurfaceGame` requires `./gradlew testeJogo` first
(it copies its world) and the vfx-sample built.
