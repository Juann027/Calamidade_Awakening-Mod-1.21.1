# Experiments

One file per experiment: question, setup (commit, machine, command), raw output location, result, decision.

| Date | Experiment | Result | Where |
|---|---|---|---|
| 2026-12-15 | Planner, worker scaling, hand-off, batch split on the cloud box | planner scales 3.5x on 4 workers; splits pay above ~4 Ki noise samples / ~16 Ki particles | [phase A baselines](../benchmarks/phase-a-baselines.md) |
| 2026-12-15 | GL 4.3 compute probe of terrain noise on llvmpipe | correct to 1.6e-5; not GPU evidence | [phase A baselines](../benchmarks/phase-a-baselines.md#5-gpu-probe-on-a-software-renderer-not-gpu-evidence) |
| 2026-12-15 | Protection check: spawn rule once, matching without a set (stand-ins) | warm 5-7 ms to 0.3 ms; first call ~24 ms to ~12 ms | [phase B guard](../benchmarks/phase-b-guard.md) |
| 2026-12-16 | Planner split across a CPU_MULTI lane; lane hand-off; marker wait | crater r48 76 ms to 19 ms with 3 helpers + caller; marker wait 25 ms to 9 ms; lane overhead ~4 µs per task | [phase B pool](../benchmarks/phase-b-pool.md) |
| 2026-12-17 | First desktop `/autobenchmark` (apps open) | marker tick 34 to 64 % lower in CPU_MULTI for spheres; every r48 crater refused for volume (fixed); commit is now the main-thread cost | [desktop run 1](../benchmarks/desktop-run-2026-12-17.md) |
| 2026-12-17 | Fast against reference planner on small rough shapes, one JVM per path | no loss: ties on very rough spheres, 0.5x to 0.9x elsewhere; the phase A loss was a same-JVM artifact | [planner rough](../benchmarks/planner-rough.md) |
| 2026-12-17 | Second desktop `/autobenchmark` (apps closed, 3 rounds) | CPU_MULTI cuts the anchored r48 crater marker tick 68 to 38 ms; no gain on r24 spheres (run 1 sphere gains were noise); fps 1 % low drops to 11 to 22 during edits in both modes; CPU_MULTI round 1 paused by the machine | [desktop run 2](../benchmarks/desktop-run-2-2026-12-17.md) |
| 2026-12-16 | Adversarial spawn rules against the probe shortcut | probes miss circle, single block, checkerboard, free layer | [phase B guard](../benchmarks/phase-b-guard.md#adversarial-spawn-rules-code-test) |

Next planned: measure client chunk rebuild after an edit; `computeBaseline` on the desktop.
