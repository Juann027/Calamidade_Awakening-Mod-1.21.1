# Calamidade: what the compute engine should do here

Origin tags: **[code]**, **[doc]**, **[bench]**, **[hypothesis]** as in the [index](../INDEX.md).

## Overlap audit (AGENTS rule 13)

| Need from the brief | Already exists | Composes with | Extension | New infrastructure |
|---|---|---|---|---|
| Off-thread work with commit on the owner thread | `TerrainWorks` planner pool [code] | `CompletableFuture`, `TerrainGuard`, apply budget | Bounded queue, observable depth, size from a mode | A small `ComputeExecutor` that owns the pool (phase B) |
| Async asset decode | `Util.backgroundExecutor()` users [code] | vanilla | none | none |
| Frame cost measurement | F7 overlay, CostProbe, `/vfxbench`, `/calamidade_client record` [code] | — | Add CCE queue depth and busy time to F7 | none |
| Server cost measurement | `/calamidade bench`, `/calamidade terrain stats` [code]; vanilla `/tick query` | — | none | Load data pack generator (phase A, `scripts/compute/`) |
| Pure-code benchmarks | `checkBudget` labs, `FrameBudgetCheck` [code] | Gradle `JavaExec` tasks | `computeBaseline`, `computeGpuProbe` (phase A) | none |
| GPU context and shader loading | impact and distortion shaders, `testImpactShaders` [code] | canonical `calamidade_terrain.glsl` | Compute variant of the terrain noise (probe only) | Compute pass in game: only if phase C numbers justify it |
| Mode switching | quality tiers and budgets (`ParticleBudget`, trail caps) [code] | config and client commands | CCE mode as another setting | Adaptive cost model: later, after data |

## Candidates ranked for phases B and C

Ranked by expected gain on the user's machine against risk, from phase A evidence. Every gain figure is an estimate
until the [in-game matrix](../benchmarks/in-game-matrix.md) runs.

1. **Terrain guard time slicing (server, CPU, phase B).** 19 to 22 ms in a single tick today [doc]. Slicing it over
   several ticks keeps mod callbacks on the server thread and removes the largest single-tick spike the engine
   causes. Risk: the world changes between slices; re-check before commit. This is scheduling, not parallelism.
   *Phase B update:* the check first had its repeated per-position work removed, which needs no delay
   ([decision 0004](../decisions/0004-guard-resolve-once-not-slice.md)); slicing waits for the in-game phase timing.
2. **Planner pool under a `ComputeExecutor` (server and client, CPU, phase B).** Same behaviour first, then a bounded
   queue, worker count from the mode, and no `join()` stall at the marker (commit waits a tick instead). Scaling is
   proven for independent plans [bench]. Anchored instances could use the pool too, with the same commit rule.
   *Phase B update:* done as lanes in PR #10 ([0005](../decisions/0005-compute-executor.md)). The commit still
   happens in the marker tick; the `join()` is shortened (the server thread helps or takes the plan back), not
   removed, because a later commit would change the animation contract. Anchored instances now split their plan on
   the lane in CPU_MULTI. Pure-Java numbers in [phase B pool](../benchmarks/phase-b-pool.md); no in-game data yet.
3. **Parallel trail meshing (client, CPU, phase B/C).** Sequential budget pass, then per-trail meshing on workers into
   private arrays, one copy into the `BufferBuilder`. Up to ~3 ms per frame at ULTRA today [doc]. Risk: one frame of
   latency if double-buffered.
4. **Noise batches laid out for vectorisation (shared, CPU, phase C).** Flat arrays and a loop HotSpot can vectorise,
   suggested by the llvmpipe result [bench, hypothesis]. Cheap to try, measured by `computeBaseline`.
5. **GPU trail vertex expansion (client, GPU, phase C).** The best GPU fit: small input, large output that stays on the
   GPU [hypothesis]. Needs GL 4.3 or an instancing path, and a CPU fallback for macOS and old drivers.
6. **Client-side terrain preview noise on GPU (client, GPU, later).** Only if a preview feature exists; server plans stay CPU.

## Not promising (and why)

- **GPU for any server logic.** Dedicated servers have no GPU; results must match on every side
  ([decision 0002](../decisions/0002-no-gpu-for-server-logic.md)).
- **Ticking arbitrary entities, block entities or redstone in parallel.** Main-thread ownership, other mods' callbacks
  and observable order make this a server-fork-sized project (Folia) with a corruption risk
  ([audit](../minecraft-internals/execution-audit.md)). MCMT's history is the warning.
- **Parallel particle motion.** About 0.35 ms at the ULTRA cap [bench]; splitting pays only near the cap.
- **A general dependency-graph scheduler now.** Today's workloads are one pool and two render-thread loops; a DAG
  engine would be infrastructure without a user [hypothesis].
- **Vector API by default.** Incubator module, needs a JVM flag the mod cannot set ([techniques](../cpu-parallelism/techniques.md#simd-and-the-vector-api)).

## Hot switching rules (for phase B design)

Switch only between tasks: a running plan or mesh finishes in the mode it started in. VANILLA means today's exact
behaviour (same pool size, same thread for each step), so it is always the safe fallback. A dedicated server never
offers GPU modes and never loads the classes that implement them.
