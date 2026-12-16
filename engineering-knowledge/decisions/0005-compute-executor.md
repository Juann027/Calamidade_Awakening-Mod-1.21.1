# 0005: A small ComputeExecutor with lanes, VANILLA as the identity mode

Date: 2026-12-16. Status: accepted for phase B on the user's go-ahead (pool step, draft PR #10). Not merged.

## Context

The terrain planner ran on a fixed pool of two daemon threads with an unbounded queue, and the server thread joined
the planning future at the marker tick [code]. The user asked for a real internal engine, not "more threads", with
bounded queues, backpressure, cancellation, safe shutdown, no starvation or deadlock, modes VANILLA / CPU_MULTI /
AUTO switchable during play, a worker budget that leaves room for the game, and no universal scheduler yet.

## Decision

1. **One abstraction, used by one caller.** `compute.ComputeLane` is a named pool with settings (mode, workers,
   queue capacity, priority) and stats; `compute.ComputeEngine` hands out lanes and replaces a lane when its settings
   change. The only user is `TerrainWorks`. No task graph, no dependency tracking, no global queue
   ([0003](0003-measure-before-scheduler.md) still holds).
2. **VANILLA is the old pool, not an imitation of it.** Same size (2), unbounded `LinkedBlockingQueue`, daemon
   threads, inherited priority, never shut down, cancel only marks, no caller help, sequential plan. The review found
   that the first version set a priority the old pool never set; fixed and tested. AUTO resolves to VANILLA until an
   adaptive policy has data.
3. **CPU_MULTI** adds: `ArrayBlockingQueue(64)` with refusal instead of growth (the caller keeps the work in arrival
   order and offers it again each tick, or plans inline at the marker); tickets with an atomic state so a queued plan
   is cancelled or taken back by the waiting thread exactly once; workers at `NORM_PRIORITY - 1`; split of one large
   plan into ranges with the caller working too.
4. **Worker budget.** Default `max(vanilla, min(4, (cpus - 2) / 2))`, where `vanilla` is the old size `max(1, min(2, cpus - 2))`; explicit `computeWorkers` is capped at
   `min(cpus - 1, 8)`. On the i5-11400F (12 hardware threads) the default is 4: the server thread, the render thread,
   chunk generation workers, GC threads and other mods keep the rest. This is a starting value, not a measured
   optimum [hypothesis].
5. **Two kinds of parallelism kept apart.** Independent plans share the lane's queue (throughput). One large plan is
   split into sections only through `TerrainPlanner.Parallel`, whose ranges are pure and write to private slots; the
   merge is sequential in section order, so output is identical to the sequential plan (tested on 360 split runs).
6. **join() at the marker is shortened, not removed.** Removing it would move the commit to a later tick and change
   the animation contract (commit in the marker tick). In CPU_MULTI the waiting server thread takes back a queued plan
   (`runHere`) or helps with its ranges, so it never waits on an idle queue. Deferring the commit stays a future option
   that needs the user's decision because it changes timing.
7. **Mode switches between tasks only.** A new lane is created on the next use; the old one is retired, finishes
   what it accepted, and stops. VANILLA pools are never retired.

## Why not something bigger

- ForkJoinPool common pool: shared with every mod and the JDK, no queue bound, no per-lane stats.
- A universal scheduler or DAG: one caller today; the cost of a general design is not justified by any measurement.
- Lock-free work stealing: the hand-off cost measured (~30 µs) is not where time goes for multi-millisecond plans.

## Risks left open

- Mixin's `ClassInfo.forName` is read once per server class by the spawn-shortcut proof on the server thread
  (review minor 5). Low risk, documented, not changed.
- The stats line shows AUTO as VANILLA (review nit).
- No in-game measurement yet: every gain is from pure-Java benchmarks on a 4-vCPU cloud box.

## Reversal

Set `compute.computeMode = VANILLA` (the default) at any time; the next plan uses the old pool. Deleting the
`compute` package and the `Parallel` parameter restores the pre-phase-B code.
