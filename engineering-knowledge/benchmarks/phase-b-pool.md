# Phase B pool: ComputeExecutor measurements

Branch `dev/compute-b-pool`, draft PR #10. Machine: cloud container, 4 shared vCPUs, OpenJDK 21. Noisy: repeated
runs move by 10 to 20 %. **These are not in-game numbers.** Origin: [bench] unless marked.

Command: `./gradlew computeBaseline` sections 6 to 8 (pure Java; the planner and the lanes, no game).

## 6. One large plan split across the lane (p50 ms)

| case | sequential | 1 worker + caller | 2 + caller | 3 + caller |
|---|---:|---:|---:|---:|
| crater r48 | 76.5 | 31.4 | 22.7 | 18.5 |
| sphere r24 | 7.5 | | | 2.0 |
| sphere r32 | 16.4 | | | 3.7 |

Some cells are above linear speed-up. A control that ran the same ranges sequentially in chunks gave the same time as
the plain sequential plan, so cache locality does not explain it; the excess is box noise (shared vCPUs, turbo). Read
the ratio as "scales with workers", not as an exact factor.

## 7. Hand-off of one small task (µs per task)

| lane | µs |
|---|---:|
| VANILLA lane | 31.97 |
| CPU_MULTI lane | 31.87 |
| bare fixed pool (phase A section 3) | 27.4 |

The lane adds about 4 µs per task (tickets, counters, histograms). Irrelevant for plans of milliseconds; it is why
tiny tasks must stay on their thread ([failures](../failures/README.md#small-batches-lose-when-split)).

## 8. Waiting at the marker (p50, plan submitted and awaited in the same tick)

| mode | wait |
|---|---:|
| VANILLA (worker plans, server waits) | 25 to 26 ms |
| CPU_MULTI (server helps or takes it back) | 8.4 to 8.7 ms |

## Sequential regression check

Old planner against the new one with `Parallel.SEQUENTIAL`, four alternating runs: within noise. The split code
costs nothing when not used.

## What this does not say

- Nothing about MSPT, FPS or p95/p99 in the game. The four helper threads compete with chunk generation, the render
  thread and GC on a real machine; the user's i5-11400F has 6 cores / 12 threads, not 4 shared vCPUs.
- How often a real terrain edit is large enough to split. Section 6 uses r24 to r48 shapes; small edits gain nothing.

## How to confirm in game

Rows T1 to T4 of the [in-game matrix](in-game-matrix.md), run once with `computeMode = VANILLA` and once with
`CPU_MULTI`, same world, same edit.
