# Benchmark run catalog

Every in-game run is kept, good or bad, so the report with charts can compare them later.

- **Raw blocks:** `raw/<run>.txt`, the `CCE-BENCH` block exactly as pasted (or the report file from
  `<game dir>/calamidade_bench/`). One file per run; the file name is the run id.
- **Conditions:** [runs.csv](runs.csv), one hand-written line per run: date, build and commit, NeoForge version, machine,
  rounds, loads, other apps open, what the run is valid for, caveats. The block cannot know these.
- **Tables:** `python3 scripts/compute/bench_catalog.py [out_dir]` reads every raw block and writes `steps.csv` (one row
  per step of every run: ticks, frames, GC, marker, guard, commit, plan check) and `summary.csv` (the VANILLA against
  CPU_MULTI lines). Join them with `runs.csv` on `run`. `paused=1` marks a step the whole game was paused from outside
  during (a `#paused` line, or the same rule applied to older blocks); leave those rows out of charts. `clientwork.csv` holds the `#cw` lines (client render-thread time per step). Default output: `build/bench-catalog/`.
- **Write-up per run:** a page next to this one, linked from the table below.

| Run | Date | Build | Conditions | Valid for | Page |
|---|---|---|---|---|---|
| autobench-casa-2026-12-17 | 2026-12-17 | PR #12 at 3ed8195, NeoForge 21.1.265 | Discord and League open, 2 rounds, loads | marker tick of spheres, correctness; craters refused | [desktop run 1](desktop-run-2026-12-17.md) |
| autobench-casa2-2026-12-17 | 2026-12-17 | PR #12 at 47ffaa5, NeoForge 21.1.265 | other apps closed, player away, 3 rounds, loads | marker tick of spheres and craters, correctness, loads; CPU_MULTI round 1 paused by the machine | [desktop run 2](desktop-run-2-2026-12-17.md) |
| autobench-casa3-2026-12-18 | 2026-12-18 | PR #12 at 8d2c157, NeoForge 21.1.265 | conditions not reported, 3 rounds, loads, first run with `#cw` | marker tick, correctness, loads, client render-thread work | [desktop run 3](desktop-run-3-2026-12-18.md) |

Pure-Java runs (`computeBaseline`, `computePlannerForks`) keep their own pages: [phase A](phase-a-baselines.md),
[phase B guard](phase-b-guard.md), [phase B pool](phase-b-pool.md).
