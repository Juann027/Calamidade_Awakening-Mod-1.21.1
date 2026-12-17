# Fast planner on small rough shapes (0.21.x)

Question: phase A found `TerrainPlanner.plan` (fast path) 7 % slower than `planReference` on a rough r16 sphere
([failure note](../failures/README.md#fast-planner-slower-on-rough-shapes)). Is the fast path really slower on small
rough shapes, and if so, why?

Answer [bench]: no. Run in a fresh JVM per path, the fast path ties the reference on heavily rough spheres (where the
edge noise dominates both) and wins everywhere else. The phase A number came from measuring both paths in one JVM. No
planner change.

## Setup

- Machine: the cloud box of phase A (4 CPUs, Java 21.0.13). Not the reference desktop.
- Code: `dev/compute-b-autobench` at 3ed8195 (planner unchanged since phase A).
- Command: `./gradlew computePlannerForks` (`PlannerForkBench`). Every (case, path) pair runs in its own JVM: 3 s warm-up,
  3 s of single plans, median printed; 3 forks per pair. Shell 2, burnt palette, seed 42, yaw 30.
- Output: stdout and `build/compute-planner-forks/planner-forks.txt`.

## Results, one JVM per path (p50 ms per plan, 3 forks)

| Case | Fast | Reference | Fast / ref |
|---|---|---|---|
| sphere r8 | 0.382 0.388 0.389 | 0.507 0.518 0.522 | 0.75 |
| sphere r8 rough 2/3 | 1.163 0.977 1.165 | 1.184 1.251 1.249 | 0.93 |
| sphere r12 | 0.859 0.856 0.864 | 1.282 1.276 1.277 | 0.67 |
| sphere r12 rough 2/3 | 2.455 2.791 2.781 | 2.800 2.849 3.018 | 0.98 |
| sphere r12 rough 4/5 | 3.935 3.984 4.011 | 3.462 4.377 4.591 | 0.91 |
| sphere r16 rough 2/3 | 3.918 4.583 4.625 | 5.241 5.165 4.727 | 0.89 |
| sphere r16 rough 4/5 | 6.780 6.854 6.868 | 7.046 6.624 6.144 | 1.03 |
| crater r12 rough 2/5 | 3.635 3.655 3.644 | 5.043 5.020 4.909 | 0.73 |
| crater r24 rough 2/5 | 12.013 12.078 11.863 | 23.474 23.860 25.095 | 0.50 |

The r16 rough 4/5 row is a tie: the reference forks spread from 6.1 to 7.0 ms, the fast ones sit at 6.8 to 6.9.

## The same cases in one JVM (how phase A measured)

A first pass ran both paths alternately in one JVM (40 plans each after a short warm-up). There the fast path lost on
most small rough shapes: sphere r12 rough 2/3 2.71 against 2.14 ms (1.27), r12 rough 4/5 1.23, crater r12 rough 2/5 1.23,
sphere r8 rough 4/5 1.08. The same shapes in fresh JVMs give 0.98, 0.91, 0.73 and about 1.

A JFR profile of one path per JVM (sphere r12 rough 2/3, 12 s) shows where the time goes: the per-cell scan of partial
sections, with the edge noise inlined into it, then the palette pick at emission. The section tests and the neighbour
lookups (`Grid.carved`) barely show. Both planners evaluate the noise for exactly the same cells (the band where the base
distance is within the roughness plus the shell), so on very rough small shapes the noise is most of the cost of both,
and the fast path's savings (no dense grid, no per-entry map, no sort) are a small share. That explains a tie, not a loss.

Why one JVM misleads [hypothesis, consistent with the data]: the noise, the shape distance and the palette are shared
callees. Whichever path runs first gets them compiled and inlined for its own call sites; the second path then runs with
code profiled for the first. The game only ever calls `plan`, so the per-JVM numbers are the relevant ones.

## Decision

- No change to the fast planner. The failure note is corrected.
- Planner comparisons use `computePlannerForks` (or the in-game `/autobenchmark`), never two paths in one JVM.
  `computeBaseline` section 1 still runs both in one JVM; read its fast against reference column with that in mind.
- If small rough craters ever cost too much in game, the lever is the edge noise itself (fewer octaves or a cheaper
  noise), which changes the output and needs its own equivalence decision, not the planner structure.
