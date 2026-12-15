# Session handoff

Last update: 2026-12-15, end of phase A (audit and baselines). Branch `dev/compute-0.21.x` from
`dev/camera-0.21.x` 5757da4. No engine behaviour changed.

## Where things stand

- Phase A done: base branch chosen ([0001](decisions/0001-base-branch.md)), docs read, vanilla and Calamidade
  threading mapped and audited ([audit](minecraft-internals/execution-audit.md)), projects researched
  ([research](research/optimization-projects.md)), pure baselines measured on a 4-vCPU cloud box
  ([baselines](benchmarks/phase-a-baselines.md)), GPU probe validated on a software renderer only.
- Phase B started 2026-12-15 on the user's go-ahead (approach left to Claude): branch `dev/compute-b-guard` from
  `dev/compute-0.21.x`. First change: the terrain protection check no longer repeats spawn protection and hash
  matching per position, and reports its time per phase ([phase B guard](benchmarks/phase-b-guard.md),
  [0004](decisions/0004-guard-resolve-once-not-slice.md)). Not yet measured in game.

## What the next session needs to know

1. The cloud environment of phase A could not download RimuLib or reach the NeoForge maven, so no game build or
   in-game run happened ([failures](failures/README.md#cloud-network-blocks)). Pick an environment that can build,
   or rely on CI and the user's machine.
2. No physical GPU was available. The probe ran on llvmpipe; never quote those numbers as GPU speed.
3. The user's desktop runs are the next input: `scripts/compute/run-baselines.ps1`, then the
   [in-game matrix](benchmarks/in-game-matrix.md). Copy their raw outputs under `benchmarks/results/`.
4. Proposed phase B order: guard (repeated work removed; slicing only if the phase timing still shows a large rules
   phase), then the planner pool under a `ComputeExecutor` with a VANILLA /
   CPU_MULTI switch ([ranking](project-applications/Calamidade.md#candidates-ranked-for-phases-b-and-c)).
   Concurrency changes need an independent review before merge into any branch.
5. Open question: the fast terrain planner was slower than the reference on a rough r16 sphere
   ([failures](failures/README.md#fast-planner-slower-on-rough-shapes)).

## Rules carried from the brief

Inside this repository only; no separate mod or repository; no merge to `main`, no release or tag changes; LearnerLib
and RespectCraft are read-only; draft pull requests only; dedicated servers must run without GPU or graphics
classes; never run other mods' callbacks on workers; keep negative results.
