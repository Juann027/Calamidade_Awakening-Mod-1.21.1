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

## What the benchmark measures today

- [code] `/autobenchmark` uses its own invisible effects (`calamidade_bench:sphere_r24`, about 58 000 planned
  positions, and `calamidade_bench:crater_r48`), at most four spheres or one crater at a time, plus 16 engine effects
  for 200 ticks (FX). It does not use the VFX Sample recipes; `/calamidade bench` and `CostProbe` do, for other
  measurements.
- [code] Limits of one terrain edit: `TerrainShape.MAX_EXTENT` 128 blocks per shape, `terrainMaxVolume` 150 000 by
  default (the benchmark raises its own edits to 300 000). [doc] An r64 crater is about 550 000 to 650 000 entries and
  is refused on the default config ([TERRAIN.md](../../docs/systems/TERRAIN.md), 0.16.6 tables).
- [bench] At today's sizes: server marker tick 18 to 54 ms, and each edit costs the client 13 to 25 ms in one frame
  for light and block updates ([desktop run 3](../benchmarks/desktop-run-3-2026-12-18.md)). [hypothesis] At ten times
  the blocks, without spreading the client work, that becomes a stall of a few hundred ms per impact.

## What is not known yet

No measured numbers for a Shooting Star effect: crater size and blocks changed per impact, impacts at once, how long
an ability lasts, beam length, particle and light counts, and its frame time on the reference desktop. Do not invent
them. They come from the owner, or from running the Shooting Star Demo on the reference desktop with a profiler (this
cloud machine has no GPU and cannot run it).

## Proposed scale steps (not built yet)

- Terrain: an r64 crater (the largest single edit), four r48 craters at once, a chain of impacts over a few seconds,
  and a long trench carved along a beam path.
- Visuals at the same time: many effects with beams, lights and particles, so client frame time is measured with the
  terrain work, not apart from it.
- Each becomes an `/autobenchmark` step with the same report format, so runs stay comparable in the
  [run catalog](../benchmarks/runs.md).
