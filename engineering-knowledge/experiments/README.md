# Experiments

One file per experiment: question, setup (commit, machine, command), raw output location, result, decision.

| Date | Experiment | Result | Where |
|---|---|---|---|
| 2026-12-15 | Planner, worker scaling, hand-off, batch split on the cloud box | planner scales 3.5x on 4 workers; splits pay above ~4 Ki noise samples / ~16 Ki particles | [phase A baselines](../benchmarks/phase-a-baselines.md) |
| 2026-12-15 | GL 4.3 compute probe of terrain noise on llvmpipe | correct to 1.6e-5; not GPU evidence | [phase A baselines](../benchmarks/phase-a-baselines.md#5-gpu-probe-on-a-software-renderer-not-gpu-evidence) |
| 2026-12-15 | Protection check: spawn rule once, matching without a set (stand-ins) | warm 5-7 ms to 0.3 ms; first call ~24 ms to ~12 ms | [phase B guard](../benchmarks/phase-b-guard.md) |

Next planned: the same two runs on the RTX 4060 desktop, then the [in-game matrix](../benchmarks/in-game-matrix.md).
