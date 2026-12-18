# Target scale: Shooting Star class

Read this before planning a benchmark or calling a result good enough.

## The target

- [doc] The project's stated objective ([ROADMAP](../../docs/ROADMAP.md#shooting-star-capability-objective-future-rendering-work)):
  let addon developers reach The Shooting Star Demo-class sophistication (Quasar, Hyperion, Solar Flare, SA Series)
  through layering, animation, scale, lighting and composition. The owner's earlier study of one Shooting Star addon is
  in [docs/archive/ESTUDO-SA-SERIES.md](../../docs/archive/ESTUDO-SA-SERIES.md).
- [doc] The owner, 2026-12-18, after the third desktop run: the `/autobenchmark` workloads are under a tenth of the
  level he wants, and the bar is effects comparable to Shooting Star's. Every Compute Engine benchmark must be judged
  against that bar, not against the small shapes it has tested so far.
- [doc] The owner, 2026-12-18 19:06: Calamidade must reach Shooting Star scale **or more** (Railgun class and beyond),
  not only be fast at small scale. It should get there by using GPU, RAM and several cores together, adapting at run
  time, instead of the single server thread that vanilla uses. Performance at small scale alone does not meet the goal.

## What the benchmark measures today

- [code] `/autobenchmark` uses its own invisible effects (`calamidade_bench:sphere_r24`, about 58 000 planned
  positions, and `calamidade_bench:crater_r48`), at most four spheres or one crater at a time, plus 16 engine effects
  for 200 ticks (FX). It does not use the VFX Sample recipes; `/calamidade bench` and `CostProbe` do, for other
  measurements.
- [code] Limits of one terrain edit: each primitive at most radius 64 (`MAX_SIZE`), at most 8 primitives, offsets at
  most 64, the whole shape within a bounding radius of 128 (`MAX_EXTENT`, so at most 256 blocks across), and
  `terrainMaxVolume` 150 000 by default (the benchmark raises its own edits to 300 000). [doc] An r64 crater is about 550 000 to 650 000 entries and
  is refused on the default config ([TERRAIN.md](../../docs/systems/TERRAIN.md), 0.16.6 tables).
- [bench] At today's sizes: server marker tick 18 to 54 ms, and each edit costs the client 13 to 25 ms in one frame
  for light and block updates ([desktop run 3](../benchmarks/desktop-run-3-2026-12-18.md)). [hypothesis] At ten times
  the blocks, without spreading the client work, that becomes a stall of a few hundred ms per impact.

## Shooting Star effects, from their public pages (2026-12-18)

[doc] The base mod is The Shooting Star [Demo] by rimuru_dev (the RimuLib author), on NeoForge 21.1 among others, and
it needs RimuLib 1.3.0+. Its pages give these sizes; everything else (duration, particle counts, frame time) is not
stated:

| Effect | Stated size | Source |
|---|---|---|
| SS-01 Railgun | beam "200 blocks in radius", erases the whole column from build limit to void; slider 10 to 1,500 | [CurseForge](https://www.curseforge.com/minecraft/mc-mods/the-shooting-star-demo) |
| SS-03 Gungnir | shock ring flattens land "400 blocks around" into a molten crater; up to 2,000 | same page |
| SS-04 Seven Stars | constellation 1,440 blocks across, seven craters plus trenches along the lines | same page |
| SS-05 Tesseract | cage 640 blocks across, 64 cells torn out one cube deep in four waves | same page |
| SS-22 Hyperion (addon) | crater 56 blocks at power 1; locked stars 24 to 560 blocks; 13 fissures, 22 thrown rocks | [CurseForge](https://www.curseforge.com/minecraft/mc-mods/ss-22-hyperion) |
| SS-58 Betelgeuse (addon) | blast 120 blocks across at power 1, crater about a third of that | [Moddex](https://moddex.gg/mod/the-shooting-star-addition-ss-58-betelgeuse) |
| SX-01 Solar Flare (addon) | molten trench and a lava crater; no sizes given | [Moddex](https://moddex.gg/mod/the-shooting-star-addition-sx-01-solar-flare) |

[hypothesis] Block counts, from those sizes and simple geometry (overworld 384 blocks tall), against the benchmark's
r48 crater (about 237,000 planned positions):

- Hyperion at power 1 (bowl of radius 56): about 370,000 by geometry, 442,715 planned with a depth of 28 (the depth
  is a guess); about 1.9 times the r48 crater. Within the shape limits.
- Railgun at default (radius 200, full height): about 48 million, about 200 times the r48 crater.
- Tesseract (640 by 640, 80 deep): about 33 million. Gungnir at 400: tens of millions, depth not stated.
- Gungnir, Seven Stars and Tesseract reach past 336 blocks, the edge of loaded terrain at view distance 21, so they
  also change chunks that are not loaded; the engine skips unloaded sections today.

[bench] + [hypothesis] Run 3 measured 13 to 25 ms of client light and packet work in one frame for 73,000 to 237,000
blocks. At 200 times the blocks, done the same way, that is seconds of frozen screen; it has to be spread over many
frames, and the network has to send whole chunks rather than per-section updates.

## What is not known yet

Duration of each effect, particle and light counts, and the frame time of a Shooting Star skill on the reference
desktop. Nothing public states them. The way to get them is to play the Demo on the reference desktop with the frame
and tick probes; this cloud machine has no GPU.

## Scale suite (`/autobenchmark <name> <rounds> scale`, built 2026-12-18, not yet run in the game)

[bench] Planned on the 4-vCPU cloud box with the pure planner (`BenchReportCheck` keeps the sizes within limits):

| Step | Shape | Planned blocks | Plan time (cloud, one thread) |
|---|---|---|---|
| T6 (regular suite) | crater r48 d20 rough | 237,275 | 42 ms |
| S1 | bowl r56 d28 rough (Hyperion at power 1) | 442,715 | 66 ms |
| S2 | four S1 at once | about 1.77 million | four plans |
| S3 | cylinder r64 h128 | 1,704,629 | 87 ms |
| S4 | four cylinders r64 h96, 30 off center | 3,115,730 | 223 ms |

S4 is about 6 % of a default Railgun shot; anything larger needs several edits or new limits.

## How they do it, and what we lack

See [the Shooting Star study](../research/shooting-star-study.md): RimuLib carves by copying and swapping whole
sections, lights once per chunk, sends whole chunks, works in a 30 ms budget and finishes unloaded land later.
The gap list there is ordered by impact.

## Proposed next scale steps

- A tiled r200 full-height column (Railgun at default), many edits at once, to find where the server queue, the
  client and the network break.
- An edit reaching past view distance, to see what the engine does with unloaded chunks today.
- Visuals at the same time: many effects with beams, lights and particles, so client frame time is measured with the
  terrain work, not apart from it.
- Each becomes an `/autobenchmark` step with the same report format, so runs stay comparable in the
  [run catalog](../benchmarks/runs.md).
