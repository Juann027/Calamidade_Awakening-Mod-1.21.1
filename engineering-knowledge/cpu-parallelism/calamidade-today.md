# Threads Calamidade already uses (0.21.1)

Origin: **[code]** unless marked. Read on `dev/camera-0.21.x` at 5757da4.

| Where | Thread / executor | What runs there | Notes |
|---|---|---|---|
| `terrain/TerrainWorks.PLANNER` | `Executors.newFixedThreadPool(max(1, min(2, cores-2)))`, daemon threads named "Calamidade terrain planner" | `TerrainPlanner.plan(request)` via `CompletableFuture.supplyAsync` | Unbounded queue; never shut down; `tick()` polls `isDone()`; `planned()` calls `join()` |
| `TerrainWorks` anchored instances | server thread | the same `plan` call, synchronously at the marker | `instance.anchor != null` |
| `TerrainGuard.check` | server thread, one tick | protection, world border, spawn, explosion events | 19 to 22 ms at 73,508 positions [doc] |
| Terrain apply | server thread | budgeted block writes per tick | |
| Client sky textures, light cookies, sky models | `Util.backgroundExecutor()` | image and model decode | `CompletableFuture.supplyAsync(..., Util.backgroundExecutor())` |
| Trails | render thread | `TrailMesher` writes straight into Minecraft's `BufferBuilder` | sequential budget: `s.segmentLimit = remaining` |
| Particles | render thread | analytic positions per frame | budget caps 2,000 / 6,000 / 12,000 / 20,000 |
| Cues, networking, scenes | server thread and render thread | ordering contract | |

Phase B (PR #10, not merged): the planner pool now lives in `compute.ComputeLane` behind `compute.computeMode`.
VANILLA keeps every row above as it was; CPU_MULTI uses a bounded queue, a configurable worker budget, helps at the
marker instead of only waiting, and splits large plans ([0005](../decisions/0005-compute-executor.md)).

## What the planner pool teaches

- It is a clean example of the right pattern: immutable input, no world access, result handed back and committed on
  the owning thread. A CCE scheduler should generalise this pattern, not replace it.
- Its weak points are the ones a scheduler would fix:
  - fixed size `min(2, cores-2)` with no view of what else the machine is doing;
  - unbounded queue: many queued edits are never refused or merged;
  - `join()` on the server thread when a commit arrives early (a stall, not a crash);
  - anchored instances skip the pool entirely and plan on the server thread (about 12 ms at r24 in game [doc], 5 ms in
    isolation [bench]).
- Reuse plan [hypothesis]: a small internal `ComputeExecutor` that owns this pool and the trail workers, exposes
  queue depth and busy time to the F7 overlay, and lets a mode switch change the worker count between tasks. Only the
  planner moves to it first; behaviour stays identical with the same worker count.

## What is not parallel and should stay that way

Cue scheduling, payload order, guard events and world writes. Their order is the engine's contract and other mods
answer some of them. See [execution audit](../minecraft-internals/execution-audit.md).
