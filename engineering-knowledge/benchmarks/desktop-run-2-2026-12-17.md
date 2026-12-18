# Second desktop run of /autobenchmark (2026-12-17)

Machine: the reference desktop (i5-11400F, 12 threads, RTX 4060, Windows 11), 4 GB heap, G1. Singleplayer, view 21,
simulation 14. NeoForge 21.1.265 (the target is 21.1.267). Discord and League of Legends were closed and the player was
away from the computer for the whole run. Build: PR #12 at 47ffaa5 (bench volume limit 300,000), `/autobenchmark casa2 3`
(3 rounds, with loads). Raw block: [raw/autobench-casa2-2026-12-17.txt](raw/autobench-casa2-2026-12-17.txt); conditions
in the [run catalog](runs.md). Numbers below are medians of rounds 1 to 3 unless a round is named.

## Validity

- [bench] Correctness held: 64 of 64 plans equal to a sequential plan, mode switch 8 of 8, no problems. Every r48 crater
  ran (26 ticks of block writes each), so T6, T7 and Z1000.T6 now measure the whole edit.
- [bench] CPU_MULTI round 1 had four whole-game pauses: one tick of 18.8 s in T1, 7.2 s in T3, 1.0 s in T6 and 3.6 s
  in T7. In the same ticks the client's slowest frame was 19.1 s, 7.2 s, 0.9 s and 3.6 s, so the screen stopped too;
  GC time was 0 to 5 ms, and the engine's own work in those steps stayed small (marker tick at most 61 ms, guard at
  most 6 ms, commit about 5 ms per tick). [hypothesis] The whole process was paused from outside (Windows power saving
  or the display turning off while the player was away). Rounds 2 and 3 of CPU_MULTI are normal. The medians below are
  given with and without CPU_MULTI round 1; the conclusions do not change.
- [bench] Idle is quieter than in run 1 (VANILLA idle p99 17.0 to 27.4 ms, against 16.6 to 32.2 with apps open).

## Results

| Step | marker tick V | marker tick C | tick p99 V | tick p99 C | fps 1 % low V | fps 1 % low C |
|---|---|---|---|---|---|---|
| T1 sphere free | 22.3 | 27.7 (28.2 w/o r1) | 37.2 | 36.8 | 15 | 11 |
| T2 four spheres | 27.0 | 29.2 (27.7) | 34.5 | 44.9 (40.2) | 13 | 13 |
| T3 sphere anchored | 29.5 | 25.9 (25.0) | 29.5 | 26.6 (25.4) | 18 | 18 |
| T6 crater free | 18.6 | 21.8 (21.2) | 32.7 | 32.7 (31.8) | 20 | 22 |
| T7 crater anchored | 68.0 | 38.4 (35.2) | 68.0 | 38.4 (35.2) | 20 | 20 |
| Z1000.T6 crater under 1000 zombies | 56.8 | 47.8 (47.6) | 76.5 | 97.0 (86.8) | 18 | 17 |

- [bench] **The planner lane pays where a big plan is needed at the marker.** T7 (r48 crater planned at the impact):
  marker tick 75.2, 57.7, 68.0 ms in VANILLA against 39.9, 32.0, 38.4 in CPU_MULTI, every round. Under 1000 zombies the
  same shape gives 56.8 against 47.8.
- [bench] **For r24 spheres it does not, on a quiet machine.** T1, T2, T3 and T6 marker ticks are within a few ms of
  each other. This corrects run 1, where VANILLA sphere marker ticks of 38 to 62 ms were inflated by the apps open
  then; VANILLA plans an r24 sphere in about 20 ms here.
- [bench] **The visible stutter is on the client.** fps 1 % low falls from about 55 at idle to 11 to 22 during every
  edit, in both modes, while most server ticks stay under 40 ms. [hypothesis] Chunk sections rebuilt after a large edit
  (client meshing and upload) are the next cost to measure; the benchmark does not time them yet.
- [bench] Commit (block writes) is moderate here: four spheres (T2) spend about 170 ms over 9 ticks in both modes
  (about 19 ms per tick), a crater about 120 ms over 26 ticks.
- [bench] Vanilla load at idle: 500 villagers 64.6 ms per tick average (about 15 TPS), 1000 zombies about 40 ms, 512
  hoppers 12.4 ms. Under 1000 zombies, CPU_MULTI idle was not slower than VANILLA (p99 56.4 against 65.2 ms).
- [bench] Open: idle tick average is about 2.3 ms higher in CPU_MULTI in all three rounds (12.1 to 13.0 against 9.5 to
  10.5 ms); run 1 was mixed. Nothing in the code runs per tick by mode, and idle workers are parked. [hypothesis] Order
  or noise; to check with a longer idle A/B before believing it.

## Decision

- AUTO, when built, should pick CPU_MULTI for large plans needed at a marker and stay VANILLA for small ones.
- The benchmark now recognises a whole-game pause (a tick and a frame both at least a second and within 20 % of each
  other, GC under half a second, engine work on server and client under 200 ms), writes a `#paused` line and leaves the step out of the summary. The catalog applies the
  same rule to this block: T1, T3 and T7 of CPU_MULTI round 1 are marked `paused`; T6 C 1 (tick 1.0 s, frame 0.9 s)
  stays just under the threshold.
- Next measurement [hypothesis]: client chunk rebuild time after an edit, since that is where the fps 1 % low drops.
  The benchmark now times the client's render-thread light updates, light data applied from packets, section
  compiles, uploads and block or light packets per step (`#cw` lines); the next desktop run says which of them the drop comes from.
