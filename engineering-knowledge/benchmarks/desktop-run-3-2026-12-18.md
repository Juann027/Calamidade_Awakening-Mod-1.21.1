# Third desktop run of /autobenchmark (2026-12-18)

Machine: the reference desktop (i5-11400F, 12 threads, RTX 4060, Windows 11), 4 GB heap, G1. Singleplayer, view 21,
simulation 14. NeoForge 21.1.265 (the target is 21.1.267). Other apps: not reported. Build: PR #12 at 8d2c157, the first
build with the client render-thread probes (`#cw` lines) and the pause flag (`#paused`). `/autobenchmark casa3 3`
(3 rounds, with loads). Raw block: [raw/autobench-casa3-2026-12-18.txt](raw/autobench-casa3-2026-12-18.txt); conditions
in the [run catalog](runs.md). Numbers below are medians of rounds 1 to 3.

## Validity

- [bench] Correctness held: 64 of 64 plans equal to a sequential plan, mode switch 8 of 8, no problems. Every crater
  ran (25 ticks of block writes).
- [bench] No `#paused` line: no step had a whole-game pause. All five client probes fired.
- [bench] Idle is quieter than in runs 1 and 2 (VANILLA idle tick average 6.8 to 8.0 ms, against 9.5 to 10.5 in run
  2). The conditions were not reported, so runs 2 and 3 are compared step by step, not in absolute terms.

## Server side

| Step | marker tick V | marker tick C | tick p99 V | tick p99 C | fps 1 % low V | fps 1 % low C |
|---|---|---|---|---|---|---|
| T1 sphere free | 21.8 | 17.6 | 33.7 | 30.2 | 23 | 33 |
| T2 four spheres | 20.1 | 21.1 | 52.8 | 48.7 | 23 | 24 |
| T3 sphere anchored | 21.3 | 20.3 | 24.5 | 38.5 | 26 | 23 |
| T6 crater free | 18.1 | 17.1 | 37.9 | 48.5 | 28 | 33 |
| T7 crater anchored | 53.6 | 28.2 | 53.6 | 35.9 | 25 | 29 |
| Z1000.T6 crater under 1000 zombies | 45.9 | 37.1 | 79.5 | 78.7 | 23 | 22 |

- [bench] **Run 2's finding repeats.** The anchored r48 crater (T7) waits for its plan at the marker in VANILLA (wait
  36 to 39 ms, marker tick 53 to 61 ms) and much less in CPU_MULTI (wait about 10 ms, marker tick 28 to 31 ms). Spheres
  tie within noise, as in run 2.
- [bench] The idle difference of run 2 does not repeat clearly: idle tick average V 8.0, 6.9, 6.8 against C 7.2, 8.5,
  7.3 ms. The summary's idle p99 (V 10.7, C 12.7) rests on one CPU_MULTI round. [hypothesis] Noise; still to check with
  a longer idle A/B.
- [bench] The warm-up crater (round 0, VANILLA first) had a 311 ms marker tick and a 498 ms frame: the first large
  plan and the first large client update of the session. Round 0 stays out of the summary by design.

## Client side (`#cw`, render thread)

Worst single frame spent in each probe, median of rounds (ms). A frame at the 80 fps cap lasts 12.5 ms.

| Step | light (runLightUpdates) | packets (block and light) | compile (schedule) | upload | slowest frame |
|---|---|---|---|---|---|
| idle | 0.1 | 0.0 | 0.5 | 0.0 | 16 |
| T1 sphere | 14 to 25 | 13 to 15 | 1.6 | 1.0 | 33 to 49 |
| T2 four spheres | 19 to 22 | 13 to 18 | 1.7 to 2.5 | 1.2 | 45 to 47 |
| T6 crater | 14 | 13 to 16 | 1.9 to 2.2 | 1.0 | 33 to 35 |
| T7 crater anchored | 14 to 20 | 14 to 20 | 1.8 to 2.0 | 1.0 | 34 to 40 |
| Z1000.T6 | 20 to 21 | 13 to 22 | 2.0 to 2.9 | 1.0 | 47 to 60 |

- [bench] **The fps drop during an edit comes from the client applying the server's changes, not from rebuilding the
  chunk meshes.** In every edit step the client's light work and its handling of block and light packets each take
  13 to 25 ms in their worst frame, and 45 to 190 ms in total over the step; the section compile and upload calls on
  the render thread stay near 2 ms and 1 ms (the meshing itself runs on vanilla's worker threads). Idle has almost none
  of it. This answers the [hypothesis] of run 2 (chunk rebuild): it was the wrong suspect.
- [bench] The light and packet totals move together step by step (T2 about 175 and 160 ms, T1 about 45 to 60 and
  45 ms). [hypothesis] Part of the light time may run inside the packet handlers, so the two columns can overlap; they
  are not to be added.
- [bench] VANILLA and CPU_MULTI cost the client the same: the client work follows the size of the edit, not the mode.
- [bench] The warm-up crater cost the client 290 ms of light work and 251 ms of packet handling in one frame.

## Decision

- [hypothesis] The next client target is to spread the light and block updates of a large edit over more frames (or
  ticks), so no frame takes 20 ms or more of them. The server already releases large edits in waves
  ([TERRAIN.md](../../docs/systems/TERRAIN.md), 0.16.6); how the client receives and lights those waves is what to
  measure next.
- AUTO, when built, should pick CPU_MULTI for large plans needed at a marker (now seen in two clean runs).
- These shapes (r24 spheres, r48 craters) are far below the project's target scale; see
  [target scale](../project-applications/target-scale.md).
