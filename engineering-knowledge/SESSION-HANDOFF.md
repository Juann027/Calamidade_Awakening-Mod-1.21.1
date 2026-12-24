# Session handoff

Last update: 2026-12-21 (see Latest). Earlier: 2026-12-16, phase B pool step (draft PR #10). Branches: `dev/compute-0.21.x` (phase A, PR #8) from
`dev/camera-0.21.x` 5757da4; `dev/compute-b-guard` (PR #9) on top; `dev/compute-b-pool` (PR #10) on top of that.
Nothing merged. Default config keeps the old behaviour.

**Target, read first:** the owner's bar is Shooting Star-class effects, and the `/autobenchmark` shapes so far (r24
spheres, r48 craters) are under a tenth of it ([target scale](project-applications/target-scale.md), 2026-12-18).
Desktop runs 1 to 3 are in the [run catalog](benchmarks/runs.md); run 3 found the fps drop during edits is the
client's light and block-packet work, not mesh rebuilds ([desktop run 3](benchmarks/desktop-run-3-2026-12-18.md)). The owner (2026-12-18): Shooting Star scale or more, Railgun class and beyond, using GPU, RAM and several cores; small-scale speed alone does not meet the goal. Gap list: [research/shooting-star-study.md](research/shooting-star-study.md).

## Latest (2026-12-21, same branch)

- Raised per-effect limits (impact frames 32, title cards 8, emitters and trails 16) and 8 stacked impact grades at
  HIGH. New samples Cataclysm, Singularity and Clash; Singularity joined `/vfxsample showcase`. Pictures and notes:
  [ci-visuals](benchmarks/ci-visuals-2026-12-20.md) (section 2026-12-21). Not yet seen on a graphics card.

## Latest (2026-12-20, branch `dev/compute-c-chunksend`, draft PR #14)

- Terrain at scale, all behind options that keep the old behaviour by default: whole lit chunks to clients
  (`terrainChunkPackets`), light once per chunk, sections carved to air swapped whole, written positions as section
  masks, an adaptive budget (`terrainMillisPerTick`), and a guard that passes whole clear sections at once. CI numbers:
  [ci-scale](benchmarks/ci-scale-2026-12-20.md); S4 (3.1M blocks) commit 3.6 s to 0.8 s of server time, 16.7 s to
  3.1 s wall time with the adaptive budget. Game tests 98/98 on both paths.
- Effects: `Effects.hitStop`, `Effects.titleCards`, `Effects.filmPanels` (screen captures shown as slanted comic
  panels that shatter); samples `/vfxsample starfall [huge]`, `/vfxsample lance` (need `terrainMaxVolume` 1,000,000
  and 1,200,000), `/vfxsample convergence`, `/vfxsample quake` and `/vfxsample domain` (default limits). CI pictures
  and what they found: [ci-visuals](benchmarks/ci-visuals-2026-12-20.md).
- Client: after section or chunk packets the occlusion graph is rebuilt (`SectionVisibility`), so fresh holes show
  their floor with a still camera instead of the sky.
- Guard: a plan ready before its marker is checked over several ticks (state GUARDING, 6 ms a tick); Lance 225 to
  300 ms in one tick became 64 ms over 7 ticks (largest slice 25 ms, the explosion events). [bench]
- `terrainCommitWhenReady` (off by default): a commit whose plan or check is not done at its marker starts when
  they are, instead of holding the marker's tick; scale suite worst tick S2 624 to 76 ms, S4 625 to 152 to 180 ms.
- `/vfxsample showcase` plays the five hero samples in a row.
- CI: `bench.yml` (push to `bench/**`) runs `.github/bench-runs.txt` lines in a client under Xvfb, with pictures,
  terrain stats and a CPU profile, published to `bench-results/<run>` branches (artifacts cannot be downloaded from
  the cloud box). `gametest.yml` runs on `test/**` with and without whole-chunk sends.
- Open: the owner's real-GPU runs (`/autobenchmark <n> 1 scale`, `scale chunks`, `scale chunks adaptive`); whole
  sections under progressive fronts (none carved whole today); edits in unloaded chunks (plan step 5); 64,958 blocks skipped as protected by the huge Starfall.

## Where things stand

- Phase A done: base branch chosen ([0001](decisions/0001-base-branch.md)), docs read, vanilla and Calamidade
  threading mapped and audited ([audit](minecraft-internals/execution-audit.md)), projects researched
  ([research](research/optimization-projects.md)), pure baselines measured on a 4-vCPU cloud box
  ([baselines](benchmarks/phase-a-baselines.md)), GPU probe validated on a software renderer only.
- Phase B started 2026-12-15 on the user's go-ahead (approach left to Claude): branch `dev/compute-b-guard` from
  `dev/compute-0.21.x`. First change: the terrain protection check no longer repeats spawn protection and hash
  matching per position, and reports its time per phase ([phase B guard](benchmarks/phase-b-guard.md),
  [0004](decisions/0004-guard-resolve-once-not-slice.md)). Not yet measured in game.
- Guard revised twice on review: the spawn shortcut needs proof that the rule is vanilla's code (mapping-aware,
  refuses unresolved selectors), with adversarial tests.
- Phase B pool step, 2026-12-16 (user authorised: new branch, draft PR, no merge): `compute.ComputeLane` and
  `ComputeEngine`, modes VANILLA (old pool, identical) / CPU_MULTI (bounded queue, worker budget, help at the marker,
  split of large plans) / AUTO (= VANILLA for now), config `compute.computeMode` and `computeWorkers`
  ([0005](decisions/0005-compute-executor.md), [phase B pool](benchmarks/phase-b-pool.md)). Independent review done;
  findings fixed except Mixin `ClassInfo` read on the server thread (minor) and AUTO shown as VANILLA in stats.

## What the next session needs to know

1. The cloud environment of phase A could not download RimuLib or reach the NeoForge maven, so no game build or
   in-game run happened ([failures](failures/README.md#cloud-network-blocks)). Pick an environment that can build,
   or rely on CI and the user's machine.
2. No physical GPU was available. The probe ran on llvmpipe; never quote those numbers as GPU speed.
3. The user's desktop runs are the next input: `scripts/compute/run-baselines.ps1`, then `/autobenchmark` (the
   [in-game matrix](benchmarks/in-game-matrix.md) rows T1 to T5, automated). Copy their raw outputs under `benchmarks/results/`.
4. Next after the user's in-game T1 to T5: guard slicing only if its rules phase is still large; AUTO only with data
   from those runs; trail meshing is the next lane candidate
   ([ranking](project-applications/Calamidade.md#candidates-ranked-for-phases-b-and-c)). Concurrency changes need an
   independent review before merge into any branch.
5. Open question: the fast terrain planner was slower than the reference on a rough r16 sphere
   ([failures](failures/README.md#fast-planner-slower-on-rough-shapes)).
6. `TerrainWorks`, `TerrainGuard` and `ServerConfig` cannot compile in the cloud box (no game jars); only CI checks
   them. Pure classes compile with `javac` and local stubs; run `ArchitectureCheck` and `DocLinks` locally too.
7. RespectCraft's repository is not reachable from the cloud session; its notes are generic until it is read.
8. Every benchmark is automated: add it as a step of `/autobenchmark` (`bench/AutoBenchmark`) so the user runs one
   command and pastes back one `CCE-BENCH` block. Do not hand the user manual measuring steps (user rule, 2026-12-17).

## Rules carried from the brief

Inside this repository only; no separate mod or repository; no merge to `main`, no release or tag changes; LearnerLib
and RespectCraft are read-only; draft pull requests only; dedicated servers must run without GPU or graphics
classes; never run other mods' callbacks on workers; keep negative results.
