# Advanced Terrain (0.16.6 Experimental)

Engine **0.16.6 Experimental**, VFX Sample **1.16.3**, on top of `9005d25` (0.16.5). Minecraft 1.21.1, NeoForge
21.1.267, Java 21, RimuLib 1.3.0. This chapter is the implementation report: what limited the 0.11 Terrain API at
Shooting Star scale, what changed, the public API, the measured results and the limitations. The 0.11 chapter
([TERRENO-0.11.md](TERRENO-0.11.md), Portuguese) still describes the base pipeline, which is unchanged where not stated
here.

**Network:** one new channel, `terrain_progress_v1` (job clock corrections of progressive edits). Run the same engine
version on the server and every client. **Public API:** additive only (`checkApiCompat` green).

## 1. Audit: what limited terrain at scale

| Area | Finding (0.16.5) | 0.16.6 |
| --- | --- | --- |
| Planning (`TerrainPlanner`, worker thread) | Dense: every cell of the shape's bounding box is evaluated (SDF of every primitive, rough-edge noise, shell distance), even for a thin rotated trench whose box is 95% empty. Boxes above `MAX_CELLS` were refused outright, so wide shapes near the 128-block extent limit could not be planned at all. | Section-classified fast path (section 2) |
| Plan memory | Per-section packed arrays (5 bytes per entry), good. | Kept; waves are slices of the same arrays |
| Protection checks (`TerrainGuard`) | One pass over every entry on the server thread before the commit (border, spawn, events). Linear and bounded; 3–10 ms for 78 000–101 000 entries in the measurements below. | Kept (not weakened); world border rechecked per write for progressive jobs |
| Commit (`TerrainJob`/`TerrainWriter`) | Direct section writes, budgeted per tick and globally (`terrainBlocksPerTick`), all-or-nothing order (nearest section first). Cost is proportional to entries, not to the box. | Kept; progressive release of waves on top (section 3) |
| Lighting | One `checkBlock` per changed block, queued to the vanilla light engine (the engine processes it off-thread). | Kept (the AGENTS rule requires `LevelChunk.setBlockState` semantics); now **measured** (light checks per commit) |
| Packets | One section update packet per touched section on flush. | Kept; packets and entries **measured** per commit |
| Chunk loading | Unloaded sections are skipped, nothing keeps written chunks loaded while a commit spreads over ticks. | Bounded chunk tickets (section 3.4) |
| Concurrency | Two overlapping edits could write the same blocks in interleaved ticks; the later snapshot recorded the earlier edit's blocks as "before". | Overlap queue + revalidation (section 3.5) |
| Visuals | Heat and stand-ins computed analytically; the whole shape heated at once on the commit tick. | Per-pixel front, glow band, delayed cooling (section 4) |
| Planning vs mutation cost | Not separated in the report. | `/calamidade terrain stats`: plan (worker), guard, commit, worst tick, MSPT, light, packets, tickets, memory |

The engine never used repeated vanilla explosions; 0.16.6 keeps the planner + budgeted direct writer.

## 2. Section-classified planner (fast path)

`TerrainPlanner.plan` now runs `TerrainFastPlanner`:

1. The bounding box is split into 16³ sections. Each section is classified **EMPTY**, **FULL** or **PARTIAL** from
   conservative per-primitive local AABBs (crater bounds use the maximum slope of its profile for the distance
   normalization; rough edges and the shell thickness are added to every bound), and convex corner tests for FULL.
2. EMPTY sections are skipped without evaluating a single cell. FULL sections emit their entries directly (no SDF).
   Only PARTIAL sections are scanned cell by cell, with exactly the dense planner's formulas.
3. The output is the same `TerrainPlan` in the same order (same comparator), so protections, the commit, undo and the
   client are unaffected. Composition (`union`, `minus`, offsets), roughness, palettes, shells, fills and structures go
   through the same code; a shape the classifier cannot bound conservatively is simply PARTIAL (never forced through a
   fast path).
4. `MAX_CELLS` now limits **scanned** cells instead of the box, so a large sparse shape that the dense planner refused
   is planned; dense shapes of the same scanned volume are still refused.

The old planner is kept as `TerrainPlanner.planReference` and the two are checked **entry for entry** on 232 random and
build-limit cases (`testTerrain`).

Column-based planning was investigated and **not** implemented: exact equivalence with the reference holds only for
shapes without roughness or shell (the rough edge and the shell are 3D), and the section classifier already removes the
empty columns of the cases that matter (trenches, flat craters).

### Measured (planner, same JVM, `./gradlew testTerrain`, this container)

| Shape | Entries | Fast (0.16.6) | Reference (0.16.5 dense) |
| --- | ---: | --- | --- |
| crater r6 | 1 162 | 0.4 ms, 7 220 cells (8 partial of 8 sections) | 0.3 ms, 7 220 cells |
| sphere r24, shell 2 | 73 508 | 5.6 ms, 166 375 cells (64 partial) | 7.2 ms, 166 375 cells |
| crater r48 d20, rough | 262 122 | 56.5 ms, 780 864 cells (16 full, 256 empty, 240 partial of 512) | 91.5 ms, 1 520 875 cells |
| trench 120×5, yaw 37° | 14 628 | 8.9 ms, 204 800 cells (950 of 1 000 sections empty) | 75.7 ms, 2 571 353 cells |
| crater r64 d32 | 654 522 | 103.7 ms, 1 746 784 cells (80 full, 400 empty, 520 partial) | 203.6 ms, 3 154 914 cells |

Reading: the gain is proportional to the empty and full volume of the box (8.5× for the rotated trench, ~2× for large
craters). Small, compact shapes have no empty sections: the fast path costs the same within noise (0.4 vs 0.3 ms for
r6; timings below 1 ms vary run to run). Planning runs on a worker thread in every case; these numbers do not touch the
server tick.

## 3. Progressive jobs

### 3.1 API

```java
TerrainEdit.carve(TerrainShape.crater(34, 14).rough(2, 5)).commitAt("impact")
    .burn(TerrainPalette.molten(), 2)                  // opt-in: only because this impact is meant to melt the walls
    .progressive(TerrainProgression.radial()          // or inward(), forward(), backward(), descent(), ascent(), axis(r, u, f)
        .over(70, Timeline.Easing.EASE_OUT)            // job-clock ticks (or .track("front") from the effect timeline)
        .delay(0)
        .interrupt(TerrainProgression.Interrupt.FINISH) // or HALT when the instance ends first
        .front(4, 0xffffb060, 1.6f)                     // visual band: width, color, strength
        .build())
    .build();
```

- **Order** (`TerrainProgression.Order`): `RADIAL` (from the origin outward), `INWARD`, `FORWARD`/`BACKWARD` (along the
  instance forward axis: a travelling trench front), `DESCENT`/`ASCENT` (vertical), `AXIS` (any axis in the instance
  frame). The key of every entry is its block-center distance or axis projection; it is normalized over an **analytic**
  range computed from the shape bounds, so client and server compute the same front without the plan.
- **Progress**: eased fraction of `over(ticks)` after `delay`, or the value of an effect **timeline track** read at
  `marker tick + job clock`. A track lets the same curve drive the terrain front and beams, lights, primitives and
  distortions.
- **Interrupt**: `FINISH` (default) writes the rest at full budget when the instance ends; `HALT` stops where it is.

### 3.2 Scheduling (worker thread)

`TerrainSchedule.schedule` runs on the planner worker right after the plan: entries are grouped into whole-block
**waves** (one per block of the key range, at most 512) and every section is split into one slice per wave it touches;
slices are ordered by wave, then nearest section first. The protection bit set stays in plan order, so `TerrainGuard`
is unchanged. Deterministic: the order depends only on the request (shape, origin, orientation, seed).

### 3.3 Commit (server thread)

- A **job clock** advances one tick per server tick **only when the previous step wrote everything released**
  (backpressure: when the per-tick or global budget is exhausted, the front slows down instead of piling up work). The
  released waves are `floor(progress × waves)`.
- The global budget (`terrainBlocksPerTick`) is shared; a front that writes little in a tick only consumes what it
  wrote, so several fronts and classic commits share a tick fairly.
- The world border is rechecked **at the write** for progressive jobs (a job can run for minutes).
- Pause, resume and cancel (`TerrainJobs`, section 5). Cancel before the commit drops the plan (refused as
  `CANCELLED`, nothing written); cancel during the commit halts: the written part keeps its shell update and is
  recorded for undo, nothing unwritten is recorded. In-game: cancelled at 108 of 3 500 entries, the box differed in
  exactly 108 blocks, and undo restored all of them (0 differences).

### 3.4 Chunk tickets

A progressive job, or a classic commit larger than one tick's budget, gets region tickets (radius 0) on the chunks it
will write **that are already loaded and FULL** when it starts: it never loads or generates a chunk. Bounded globally by
`terrainChunkTickets` (default 256, server config); beyond it a job simply has fewer tickets and unloaded sections are
skipped as before. Released when the job finishes, halts, is cancelled or fails; the ticket type also has a lifespan
(longest progression + delay + 2 minutes) as a leak guard; all are dropped when the server stops.

### 3.5 Overlapping edits

An edit whose plan box overlaps a commit that is still writing (or an earlier queued edit) is **queued** instead of
writing interleaved blocks. When it may start, its protection checks are run again if they are older than 100 ticks
(**revalidation**), so its snapshot and its allowed set describe the world it actually writes. Diagnostics count
overlap waits and revalidations.

## 4. Client: synchronization and appearance

- **Network**: `terrain_v1` `COMMITTED` already carries the commit tick; the client derives the front from it and the
  registered progression, assuming one job-clock tick per game tick. `terrain_progress_v1` corrects that **only on state
  changes**: paused, resumed, fell behind or caught up by 10+ ticks (at most once per second), done, halted or cancelled.
  Never per tick. Late arrivals get the current state.
- **Terrain pass** (`terrain.fsh`, still one pass): per pixel, the same key as the server; ahead of the front the
  ground still stands and only the leading band glows (`front(width, color, strength)`); behind it the pixel cools from
  the moment the front passed it (delayed cooling) instead of the whole crater cooling from the commit tick. The
  sky-hole fill of a fresh classic crater is disabled for progressive edits (the hole opens gradually).
- **Lights**: a disc as wide as the front radius (radial orders) or a point light riding the front (axis orders), in
  the front color, inside the existing light budget.
- **`Point.terrainFront(edit, up)`**: a point that follows the authoritative front (job clock and its corrections) for
  beams, lights, primitives and anything else that takes a `Point`. Radial orders: the front radius straight ahead;
  axis orders: along the axis through the origin.
- **Materials** (`TerrainPalette.molten()`, `vitrified()`): new vanilla-block shell presets for melted and glassed
  walls. Permanent changes are real blocks (palettes, fills); temporary effects (heat, cracks, front glow, smoke,
  lights) are visual and depend only on the clock, never on client quality for gameplay.

The general Decal API and the Particle Engine are **not** started (next items on the roadmap).

### 4.1 Natural destruction: three independent layers

Feedback on the first 0.16.6 laboratory: energy strikes on a frozen lake turned the ice into obsidian, basalt,
calcite and glass. That came from the demos calling `.burn(...)` on ordinary attacks, not from a missing engine
capability. The rule, for the samples and for addons:

| Layer | API | Writes blocks? | Use for |
| --- | --- | --- | --- |
| **Excavation** | `TerrainEdit.carve(shape)` (+ `fill`, `structure` when an object must stay) | yes, removes (air) | every destructive hit: lasers, trenches, shockwaves, drills |
| **Temporary aftermath** | heat (`cooling`, `heatTrack`), `glow`, `cracks`, `smoke`, the progressive front band, lights, stand-ins | **no**, client only, fades | "looks scorched / molten right after" |
| **Permanent transformation** | `.burn(TerrainPalette.burnt() \| molten() \| vitrified() \| builder()...)` | yes, replaces the shell | meteors, transmutation, attacks whose *intent* is to leave the ground changed |

- **Natural by default:** without `burn`, the blocks around the cut (ice, snow, sand, grass, stone) stay what they
  were; the engine only seals fluids and clears plants that touch the cut, as since 0.11.
- The palettes are unchanged and fully available; they are simply **opt-in**. There is no automatic biome-dependent
  replacement, and none is planned in this phase.
- **Decals:** the Decal & Surface FX API does not exist yet (next roadmap item, not started in this phase). Until it
  lands, temporary scorch marks, cracks, heat and discoloration are the terrain pass (heat, cracks, front band) plus
  lights and primitives (for example a `Primitive.disc`/`ring` on the ground with `Emission`). When decals arrive they
  are the intended home for temporary surface marks, still without writing blocks.
- In the VFX Sample 1.16.3 Terrain Laboratory, `crater`, `trench`, `shockwave`, `excavate`, `colossal`, `stress` and the
  hero's lance trench only carve. `meteor` (scorched rim, `burnt`) and the hero impact crater (`molten`) keep `burn` as
  explicit, documented transformations.

## 5. `TerrainJobs` (server API)

```java
Optional<TerrainJobs.Progress> p = TerrainJobs.progress(handle, 0); // state, planned, visited, written, released, waves, clock, lag
TerrainJobs.pause(handle, 0); TerrainJobs.resume(handle, 0); TerrainJobs.cancel(handle, 0);
```

States: `WAITING`, `PLANNING`, `READY`, `QUEUED`, `WRITING`, `PAUSED`, `FINISHING`, `DONE`, `HALTED`, `REFUSED`,
`UNKNOWN` (reserved: an unknown edit gives an empty `Optional`). The final state of the last 64 finished or refused edits stays readable after the instance ended.
`Progress.fraction()` is the authoritative fraction of the plan visited (use it for gameplay or server-side visuals).

## 6. Diagnostics

`/calamidade terrain stats` prints queue depth (planning, writing, fronts, waiting for an overlap), chunks kept loaded,
overlap waits, revalidations and cancels, then the last commit: planned/carved/written/visited entries; plan time on the
worker, scanned cells and the section classification, waves and slices; server-thread guard time, commit time, ticks
and worst tick, server MSPT; light checks queued, section packets and entries (and an estimate in KiB), border updates,
chunks kept loaded, an estimate of prepared + undo memory; skipped (protected, guarded, unloaded); job clock vs game
ticks. Inactive cost: nothing runs without jobs (the tick loop iterates empty lists).

## 7. Measurements in game (dedicated server, `./gradlew testeJogo`, this container)

Flat world, default config (`terrainBlocksPerTick` 16 384), no players, 4 shared vCPUs; absolute numbers depend on the
machine, compare within a run.

| Edit | Planned / written | Plan (worker) | Guard | Commit (server thread) | Worst tick | Packets |
| --- | --- | --- | --- | --- | --- | --- |
| crater r32 d12 shell 2, **progressive** radial over 100 ticks, run 1 / run 2 | 78 140 / 27 390 | 19.1 ms, 180 000 cells (144 of 216 sections empty) | 3.0 / 4.6 ms | 30.6 / 39.3 ms over 105 ticks | **6.8 / 18.2 ms** (job 1.97 / 10.51 ms) | 613 sections, ~114 KiB |
| same crater, **classic**, run 1 / run 2 | 78 140 / 27 390 | 19.5 ms, 175 200 cells | 3.8 / 3.1 ms | 20.9 / 24.7 ms over 9 ticks | **10.5 / 13.2 ms** (job 4.16 / 6.60 ms) | 49 sections, ~107 KiB |
| sphere r24 shell 2 (0.11 reference case), classic | 73 508 / 36 754 | — | 19.6 ms (one tick) | 75.1 ms over 9 ticks | 21.9 ms | — |
| hero crater r34 d14 shell 2, progressive (lab) | 101 195 / 36 103 | 51.8 ms, 462 400 cells | 10.2 ms | 43.6 ms over 56 ticks | job 2.48 ms | — |
| trench 96×3 forward (lab) | 5 155 / 3 393 | 8.6 ms (2 124 of 2 156 sections empty) | 0.6 ms | 9.2 ms over 62 ticks | job 1.11 ms | — |

Reading:

- **No worst-tick improvement is claimed.** A progressive front spreads the same writes over its duration (about
  0.3 ms of commit per tick on average instead of ~2.5 ms), but the worst tick is dominated by single spikes: in run 1
  the front's worst tick was 1.97 ms against 4.16 ms classic; in run 2 the front had one 10.5 ms tick against 6.6 ms
  classic (cause not isolated: JIT, GC or the shared machine). Two runs are not enough to rank them; average MSPT was
  3.9–4.3 ms in all four.
- The certain price is **more total server time and more packets**: 30.6–39.3 vs 20.9–24.7 ms of commit time and 613
  vs 49 section packets, because each section is entered once per wave it touches (688 slices). Use progression for
  presentation, not as a performance switch; a classic commit stays the cheapest total.
- The guard pass is still one server-thread pass over all entries (3–10 ms at ~100 000 entries); it was not moved off
  thread because protection events must run on the server thread.
- The 0.11 large-crater case (sphere r24) worst tick is 21.9 ms in this run (history: 24.6 to 88.2 ms depending on the
  machine, see VALIDACAO.md); not a claim of improvement.

## 8. Terrain Laboratory (VFX Sample 1.16.3)

`/vfxsample terrain crater|trench|shockwave|meteor|excavate|hero|colossal|stress <n>`, then
`pause|resume|cancel|progress|stop|undo|stats` (undo and stats forward to the operator commands).

| Demo | What it shows | Measured planned blocks |
| --- | --- | ---: |
| `crater` | radial r14 crater, natural walls (carve only), gold front band, ring-by-ring temporary cooling | 11 481 |
| `trench` | a beam drags a 96-block trench; beam end, light and ring ride `Point.terrainFront` | 5 155 |
| `shockwave` | wide shallow crater driven by a timeline track that also drives a light ring, ground ring and screen shockwave | 20 925 |
| `meteor` | stand-in meteor, radial crater in 20 ticks, magma core as real blocks | 21 541 |
| `excavate` | descent-order shaft 40 deep, drill beam and light ride the bottom | 4 057 |
| `hero` | charge, lance sweeping a trench toward the target, impact crater r34 expanding with shockwave, impact frame, atmosphere | 2 644 + 101 195 |
| `colossal` | explicit large workload, r64 crater over 10 s; **refused on the default config** (needs `terrainMaxVolume` ≥ 600 000) | 551 828 |
| `stress <n>` | n r10 progressive craters 26 blocks apart | 3 488 each |

Default sizes fit the default `terrainMaxVolume` (150 000). No crater size limit was added; the existing per-edit
volume config decides.

## 9. Validation

| Command | Result (this container) |
| --- | --- |
| `./gradlew build` (includes `checkApiCompat`, `checkApiDocs`, `checkShaders`, `checkModVersion`, `checkBudget` with `AdvancedTerrainCheck`) | green |
| `./gradlew testTerrain` | fast = reference on 232 cases; large sparse shape planned where the reference refuses; schedule determinism and wave order; progression math and validation; measurements above |
| `./gradlew testeJogo -PtesteMods=<folder with vfx-sample-1.16.3.jar>` | **106/106 in two runs**: the 0.11–0.16.5 terrain, event, sky and boss scenarios, plus 0.16.6: partial mid-front state, radial order, progressive = classic final carve (797 blocks), pause stops the job clock and writes, tickets held (4) and all released, resume finishes, cancel halts with changed = written and exact undo, halt on instance end, overlap queue + revalidation, protected block kept by a front, cost comparison, and every Terrain Lab demo commits and finishes (colossal refused for volume) |
| `./gradlew -p examples/vfx-sample build` | green |

Not repeated: the Beam, Sky, Material and Impact suites (unchanged code paths); the client terrain pass was compiled by
`checkShaders` but not captured on a GPU in this phase.

## 10. Limitations

- **Physical GPU and artistic approval** of the front visuals (band, delayed cooling, front lights) are pending the
  maintainer's manual test; there was no client capture in this phase.
- **Visual front vs written blocks**: the client front is the scheduled front corrected by state changes; between
  corrections (up to 10 ticks of lag, at most one correction per second) the glow can lead or trail the real blocks by a
  block or two. Block changes themselves always come from the server.
- **Radial orders and `Point.terrainFront`**: a radial front is a sphere; the point sits at the front radius straight
  ahead (instance forward). Use axis orders when a single point must be on the cut.
- **Delayed cooling assumes a linear front** for the per-pixel age (exact for `over(n)` with `LINEAR`, approximate for
  eased curves and tracks).
- **Progressive commits cost more total server time and section packets** than classic ones (section 7).
- **The guard pass** (protection events) is still one server-thread pass before the commit.
- **Chunk tickets** cover only chunks that were loaded when the job started; a front that reaches unloaded chunks skips
  them (as 0.16.5 did).
- **Overlapping edits are serialized**, not merged; a queued edit waits for the whole earlier commit.
- **Lighting** stays the vanilla per-block `checkBlock` (repository rule); light cost is measured, not reduced.
- **Column-based planning** not implemented (section 2).
- **Deferred from 0.16.5 (Beam)**: image-textured beams and selective bloom on beams remain refinements for later.
