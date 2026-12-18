# First desktop run of /autobenchmark (2026-12-17)

Machine: the reference desktop (i5-11400F, 12 threads, RTX 4060, Windows 11), 4 GB heap, G1. Singleplayer, view 21,
simulation 14. NeoForge 21.1.265 (the target is 21.1.267). Discord and League of Legends (ARAM) were open during the run.
Build: PR #12 at 3ed8195, `/autobenchmark casa` (2 rounds, with loads). Raw block: [raw/autobench-casa-2026-12-17.txt](raw/autobench-casa-2026-12-17.txt); conditions in the [run catalog](runs.md).

## What the run could and could not measure

- [bench] Every r48 crater was refused for volume: the crater plans about 237,000 blocks and `terrainMaxVolume` is
  150,000 by default. So T6, T7 and Z1000.T6 measured planning and the marker, but no block writes and no undo. Fixed in
  the benchmark (it raises the limit to `BenchPlan.MAX_VOLUME` = 300,000 while it runs; the config file is untouched).
- [bench] Correctness held: 46 of 46 plans equal to a sequential plan of the same request; the mode switch with 8 edits
  in flight finished 8 of 8.
- [bench] Noise is large. The same idle step in the same mode gave tick p99 16.6 ms (V, round 1) and 32.2 ms (V, round 2);
  CPU_MULTI idle gave 39.2 and 24.6. Worst-tick and p99 differences under about 2x between modes are inside that noise.

## Signals that survive the noise

- [bench] Corrected by [desktop run 2](desktop-run-2-2026-12-17.md): on a quiet machine the sphere gains below vanish;
  only the anchored crater keeps a clear gain. The VANILLA sphere rows here were inflated by the apps open.
- [bench] Marker tick (main-thread time at the impact marker) is lower in CPU_MULTI in every sphere step, both rounds:
  T1 61.6 to 22.3 ms, T2 43.1 to 24.8, T3 37.9 to 25.2 (medians of rounds). This is the quantity the planner lane was
  built to cut. T7 (anchored crater, planned at the marker) 72.8 to 48.0; T6 (free crater, planned ahead) shows no
  gain, as expected when nothing waits at the marker.
- [bench] Writing blocks is now the main-thread cost of an edit, and it does not depend on the mode: four r24 spheres
  (T2) spend 234 to 385 ms of commit over 9 ticks in both modes, about 26 to 43 ms per tick. That, plus GC pauses of
  30 to 90 ms in the heavy steps, is where the remaining lag of T1 and T2 comes from.
- [bench] Vanilla load: 1000 zombies put the server at about 50 ms per tick at idle (the whole 20 TPS budget), 500
  villagers about 55 ms, 512 hoppers about 17 ms. Under 1000 zombies, CPU_MULTI idle was within the run's noise of
  VANILLA (+15 % worst tick); no sign that its helpers starve the server thread, but one noisy run cannot rule it out.

## Decision

- Rerun with the fix, the other apps closed and 3 rounds (`/autobenchmark casa2 3`) before drawing conclusions on worst
  ticks or the crater rows.
- Next optimisation target [hypothesis]: the commit (block writes per tick), not more planner threads.
