# Execution audit: vanilla 1.21.1 and Calamidade systems against the 10-point checklist

Status: phase A, desk audit. Origin tags: **[code]** read in this repository, **[doc]** read in project docs or
public sources (see [vanilla threading](vanilla-threading.md) and [optimization projects](../research/optimization-projects.md)),
**[bench]** measured in [phase A baselines](../benchmarks/phase-a-baselines.md), **[hypothesis]** not validated.
Vanilla method bodies were not decompiled in this phase (the build could not run); vanilla claims marked [doc] come
from public sources and need a check against the NeoForge 21.1 decompiled sources before code relies on them.

The ten points: 1 dependencies and data ownership, 2 parallel potential, 3 GPU possibility, 4 transfer and sync
cost, 5 TPS/MSPT/FPS impact, 6 incompatibility risk, 7 world corruption risk, 8 hot switching, 9 fallback,
10 evidence still needed.

"Affinity is not parallelism": moving a whole subsystem to another thread that still runs one item at a time, or
pinning threads to cores, frees the original thread but does not make the work itself faster. Each verdict below
says which of the two it is.

## Summary

| System | Owner today | Worth parallel work? | GPU? | Verdict |
|---|---|---|---|---|
| Entity ticking (AI, movement, collision) | server thread [doc] | Only with region ownership (Folia-style) | No | **Not for CCE.** Mod callbacks everywhere; corruption risk |
| Pathfinding search | server thread [doc] | Search on a snapshot, yes; applying the path, no | No | Possible later, opt-in, own entities only |
| Block entities (hoppers, furnaces, modded) | server thread [doc] | No: they read and write neighbours and inventories | No | **Not for CCE** |
| Redstone and scheduled ticks | server thread [doc] | No: order is observable behaviour | No | **Never.** Machines break |
| Random ticks, fluids | server thread [doc] | Low; writes blocks | No | Not for CCE |
| Chunk generation | Worker-Main pool, parallel across chunks [doc] | Already parallel; C2ME goes further | Experimental elsewhere (OpenCL) | Leave to vanilla/C2ME; do not duplicate |
| Lighting | its own queue, off the server thread [doc] | Already off-thread | No | Leave alone |
| Network decode / encode | Netty threads, then main thread [doc] | Already split | No | Leave alone |
| Calamidade terrain planner | 2-worker pool [code] | Yes, already off-thread; scales [bench] | Possible for noise only | **Candidate** (pool size, queue, anchored path) |
| Calamidade terrain guard | server thread, one tick [code] | No (protection events = mod callbacks) | No | **Candidate for time slicing**, not threads |
| Calamidade terrain apply | server thread, budgeted [code] | No (world writes) | No | Keep |
| Calamidade trails meshing | render thread [code] | Yes, per trail, if the budget pass stays sequential | Possible (vertex expansion) | **Candidate** |
| Calamidade particles | render thread, analytic [code] | Measured low value [bench] | Possible but small gain | Low priority |
| Calamidade texture/model decode | Util.backgroundExecutor [code] | Already async | No | Keep |
| Calamidade cue scheduling, networking | server thread [code] | No; ordering is the contract | No | Keep |

## Vanilla systems

### Entity ticking

1. Entities read and write the level, other entities, block states, scoreboards and mod capabilities. NeoForge
   fires events on each tick and on many state changes, so other mods' code runs inside it [doc].
2. Real parallelism needs disjoint ownership of regions of the world and a rule for crossing them. That is Folia's
   design, which needed a server fork and plugin rewrites [doc]. MCMT tried it inside a mod and is unmaintained, with
   a history of crashes and duplication bugs [doc].
3. No. Branchy logic, object graphs and callbacks; no GPU on dedicated servers anyway.
4. Every cross-entity interaction becomes a lock or a message. [hypothesis] costs exceed gains below a few thousand
   entities.
5. The biggest MSPT item in mob farms and villages [doc]. Measure with S2/S3 of the [in-game matrix](../benchmarks/in-game-matrix.md).
6. Very high: every mod that touches entities. 7. High: duplication, lost items, broken saves.
8. Not safely switchable mid-tick. 9. Vanilla path is the only safe one.
10. Needed: S2/S3 numbers to know how much of a tick this is on the user's worlds.

### Pathfinding

1. The A* search reads block states through a cached region; the result is applied to the mob [doc].
2. The search could run on a snapshot (LearnerLib already does this for its own agents, see
   [LearnerLib](../project-applications/LearnerLib.md)). Applying the path stays on the server thread.
3. No. 4. Snapshot copy per search; stale paths when blocks change.
5. Part of S3 cost. 6. Mods that hook navigation (many AI mods). 7. Low if only the search moves; stale paths are a
   gameplay bug, not corruption. 8. Per-entity opt-in is switchable. 9. Synchronous search.
10. Needed: how much of a villager tick is search vs the rest (spark on S3).
Verdict: possible later for Calamidade's own entities or as a LearnerLib feature, never for arbitrary mobs.

### Block entities, redstone, scheduled ticks, random ticks, fluids

1. All write blocks and neighbours during the tick; redstone and scheduled ticks have a defined order that players
   build machines around [doc]. 2. Only with a dependency graph that proves independence, which is what Skein claims
   for redstone groups; its licence forbids reuse [doc].
3. No. 5. Visible in S4/S5. 6, 7. Very high. 8. No. 9. Vanilla.
Verdict: out of scope for CCE. Lithium already optimises several of these on one thread [doc].

### Chunk generation, lighting, networking

Already off the server thread or parallel across chunks in vanilla [doc]. C2ME and Distant Horizons go further
[doc]. A second engine in Calamidade would compete for the same cores. Verdict: leave alone; document
compatibility instead ([compatibility](../compatibility/optimization-mods.md)).

## Calamidade systems

### Terrain planner (`TerrainWorks.PLANNER`)

1. Input is an immutable request; output is a plan owned by one run [code]. No world access while planning [code].
2. Already off-thread. One plan is not split; independent plans scale to 3.5x on 4 workers [bench]. The pool is fixed
   at `min(2, cores-2)` with an unbounded queue and is never shut down [code].
3. The noise part could run on a GPU; the probe shows matching results on a software driver [bench]. The plan
   itself (sorting, shell classification) is branchy CPU work [hypothesis].
4. Hand-off is about 25 µs here [bench], negligible next to a 5 ms plan.
5. Off-thread, so no MSPT, unless `commitCue` arrives while the plan is still running: then the server thread
   blocks on `join()` [code, documented in `docs/systems/TERRAIN.md`].
   Anchored instances plan at the marker on the server thread: about 12 ms for an r24 shell in game [doc].
6. Low. 7. Low: plans do not touch the world. 8. Pool size can change between plans. 9. The synchronous path exists.
10. Needed: T1 to T3. Whether the join ever blocks in practice, and for how long.

### Terrain guard (`TerrainGuard.check`)

1. Reads the world, the border and spawn protection, and fires explosion events that other mods answer [code].
2. Not on worker threads: mod callbacks must stay on the server thread (user constraint and [doc]). It can be
   **sliced across ticks** instead (check N positions per tick, then commit).
3. No. 5. 19 to 22 ms in one tick for 73,508 positions, run once when the plan is ready, plus the installed
   explosion listeners [doc, `docs/systems/TERRAIN.md`]. That is 40 % of a 50 ms tick in one go. `docs/VALIDACAO.md`
   also keeps an unresolved in-game report of a large crater whose worst tick was not attributed to a phase; time
   per tick and per phase would settle it.
6. Slicing delays the edit by a few ticks; mods that expect the event in the same tick as the cue
   [hypothesis] need checking. 7. The world can change between slices; re-check the slice before writing.
8. Slice size can change per tick. 9. Single-tick check.
10. Needed: MSPT of the commit tick in T1 on the user's machine.

### Trails (`TrailFrame`, `TrailMesher`)

1. Trail state is per trail; the shared resource is the Minecraft `BufferBuilder` the mesher writes into, and the
   segment budget that is consumed in order [code].
2. Two-phase: keep the budget pass sequential (cheap), mesh each trail into its own float array in parallel, then copy
   into the `BufferBuilder` on the render thread. ~0.19 µs per segment [doc] and an 18,000-segment ULTRA cap give
   up to about 3.4 ms [hypothesis, arithmetic], which matches the 0.8 to 2.9 ms recorded [doc].
3. Vertex expansion in a vertex or compute shader is plausible: the input (sampled points) is small and the output
   is large. Needs GL 4.3 for compute or can use instancing on GL 3.2 [hypothesis].
4. Extra copy of the vertex data per frame; for 18,000 segments at a few vertices each, a few hundred KB.
5. FPS only. 6. Low (own geometry). 7. None (client only). 8. Per frame. 9. The current single-thread mesher.
10. Needed: G1 frame times with trails on the desktop; the mesher share of the frame from CostProbe.

### Particles (`ParticleMath`, `ParticleBudget`)

Analytic motion, no integration state [code]. 8 to 18 ns per particle, about 0.35 ms at the ULTRA cap [bench]. Splitting
pays above ~16 Ki particles, which is close to the cap. Verdict: low value; revisit only if CostProbe shows particles
above 1 ms per frame.

### Cue scheduling, network payloads, apply step

Ordering and timing are the public contract of the engine (`docs/ARQUITETURA.md`) [code]. Verdict: keep on the
owning thread; measure only.
