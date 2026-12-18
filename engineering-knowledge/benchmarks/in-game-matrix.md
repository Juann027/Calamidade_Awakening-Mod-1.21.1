# In-game baseline matrix (planned, not yet run)

Status: protocol only. Nothing here was run: the phase A cloud box could not build the mod (see
[failures](../failures/README.md#cloud-network-blocks)) and has no GPU. Run it on the reference desktop
(i5-11400F, RTX 4060, Windows 11) and on one dedicated server before any phase B code is judged.

## Tools (all exist today) [code]

| Need | Tool |
|---|---|
| Server tick time (mean and distribution) | vanilla `/tick query` (1.20.3+; check its output once in 1.21.1) |
| Server profile, if allowed on the machine | spark (external mod, not bundled; only for reading where time goes) |
| Client frame time, fixed scenes | `/vfxbench` in the VFX Sample (idle, orbit, stress, hero, station, ultimate) |
| Calamidade per-effect and per-pass cost | `/calamidade_client debug measure effects|passes|all` (CostProbe), F7 overlay |
| Terrain planner and guard | `/calamidade terrain stats`, the `TerrainWorks` log lines |
| Server cue load | `/calamidade bench <n>` |
| Vanilla load scenarios | data pack from `scripts/compute/make_bench_datapack.py` |

## Fixed conditions

- Same world copy for every run, created once with a fixed seed. Keep the world folder; do not regenerate.
- Render distance 12, simulation distance 10, fullscreen 1920x1080, VSync off, frame limit unlimited for `/vfxbench`.
- `/function cce_bench:freeze_daylight` before every server run. Same Java flags each time; write them down.
- Warm-up: wait 60 s after loading or after starting a scenario, then take three `/tick query` readings 20 s apart.
- One change at a time between runs. Record the mod list (`mods` folder listing) with each result.

## Matrix

Mod sets: **V** = NeoForge only, **C** = NeoForge + RimuLib + Calamidade (+ VFX Sample for client scenes),
**CL** = C + Lithium + ModernFix + FerriteCore (the usual pack baseline; Sodium separately on the client).

| ID | Scenario | Measure | Sets | Why |
|---|---|---|---|---|
| S1 | Idle at spawn, singleplayer | `/tick query`, F3 frame time | V, C, CL | Floor cost of the mod with nothing active |
| S2 | `entities/zombie_500`, `_1000`, `_2000` | `/tick query` | V, C, CL | Entity AI and collision on the server thread |
| S3 | `entities/villager_500` | `/tick query` | V, C | Brain and pathfinding cost; worst vanilla AI |
| S4 | `block_entities/hoppers_512` | `/tick query` | V, C | Block entity ticking |
| S5 | `random_ticks/fast` | `/tick query` | V, C | Random ticks scale with loaded chunks |
| S6 | Fly in a straight line through new chunks at fixed speed for 60 s | `/tick query`, frame time | V, C, CL | Chunk generation and lighting share the CPU with the game |
| T1 | One r24 terrain edit, unanchored | `/calamidade terrain stats`, MSPT of the commit tick | C | Planner off-thread, guard on-thread |
| T2 | Four r24 edits queued at once | same, plus the time until all are committed | C | Does the 2-worker planner pool bound the queue? |
| T3 | One r24 edit on an anchored instance | MSPT of the marker tick | C | Planner on the server thread today |
| G1 | `/vfxbench stress`, `hero`, `ultimate` | frame p50/p95/p99 | C (client) | Client cost of effects |
| G2 | G1 with the dedicated-server world over LAN | client frames + server `/tick query` | C | Integrated server stops sharing the CPU |
| T4 | T1 to T3 with `compute.computeMode = CPU_MULTI`, then again with `VANILLA` | stats line (`compute` part: queue wait, run time, marker wait p50/p95/p99, utilisation), MSPT p95/p99, F3 frame time | C | Does the CPU_MULTI lane lower the marker tick without raising MSPT or frame time elsewhere? |
| T5 | Switch the mode while edits are planning | eight edits all committed, plans equal to sequential, no error | C | Safe switch between tasks |
| D1 | S2 and T1 on a dedicated server (no GPU, `nogui`) | `/tick query` | V, C | Must work without any graphics class |

## Automated run of T1 to T5: `/autobenchmark` [code]

Since 0.21.x the terrain rows run by themselves: `/autobenchmark <name> [rounds]` in a copy of the world (see
[COMMANDS](../../docs/COMMANDS.md)). It runs T1, T2, T3, a rough r48 crater free (T6) and anchored (T7) in VANILLA and
CPU_MULTI in ABBA order after a warm-up round, then T5 (a switch with eight edits in flight) and FX (sixteen engine
effects), undoing every edit. It prints a pasteable `CCE-BENCH v1` block (header with build, versions, CPU, threads,
heap, GC, JVM flags, server kind, distances, client renderer and the terrain and compute config, including the spawn
shortcut state; one row per step; a V against C summary of medians; the checks) and writes the raw tick and frame times
to `calamidade_bench/`. Rule from 2026-12-17: every new in-game benchmark is added there as a step, never as a manual
procedure. S2 to S4 run too (1000 zombies with idle and r48 crater steps in both modes, 500 villagers, 512 hoppers, in a closed arena that is removed after); `terrain` leaves them out. The manual rows S1, S5, S6, G1, G2 and D1 are not automated yet.

How to read a block: compare `=T…` summary lines only when the idle rows of V and C agree within their own spread;
`plans same N` must hold everywhere; any `#problem` line is a finding before any speed number.

## Reading the results

- Report p50 and the worst of the three readings; never only the mean.
- A change counts only if it is larger than the spread between repeated V runs on the same machine.
- For T4: the `/calamidade terrain stats` line prints MSPT of recent ticks and the lane stats. CPU_MULTI counts as a
  gain only if MSPT p95/p99 and frame p95/p99 are no worse during the edit and the marker tick is shorter, by more
  than the VANILLA run-to-run spread.
- The phase B decision for terrain work (see [ranking](../project-applications/Calamidade.md#candidates-ranked-for-phases-b-and-c))
  depends on T1 to T3. The decision for trail work depends on G1.
- Keep every raw output next to its summary under `engineering-knowledge/benchmarks/results/<date>-<machine>/` when
  you send them back; the next session copies them in.
