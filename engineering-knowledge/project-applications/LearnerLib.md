# LearnerLib: what transfers to and from the compute work

Read-only review, 2026-12-15, of https://github.com/Juann027/LearnerLib at the head of pull request 14
(commit 0adfea9, the 2.3.0 integration of the `phase/2.3-*` branches). LearnerLib was not modified.
Origin tags: **[code]** read in LearnerLib, **[doc]** its own result documents, **[hypothesis]**.

## How LearnerLib already handles threads

- Every world mutation happens on the server thread; public calls check it (`checkThread()`, `server.isSameThread()`) [code].
- Per-tick work is capped by `Observatory.Limits`, default 2 ms and 256 callbacks per tick [code].
- Route search runs on immutable grid snapshots on one worker thread with a bounded queue of 16; a full queue
  rejects the request instead of growing (`ThreadPoolExecutor(1, 1, …, new ArrayBlockingQueue<>(16))`) [code].
- Activity reads go through a single-thread IO executor [code].

This is the same pattern as Calamidade's terrain planner, with the two things the planner lacks: a bounded queue and
a hard per-tick budget. Calamidade's phase B should copy the *pattern* (no code needs to move between the projects).

## Negative results worth reusing [doc]

- Degrading decisions by distance doubled the p99 decision interval (29 to 51 ticks) with 1,000 agents and did not
  lower MSPT, because the tick budget already capped the cost. It became optional and off by default.
  Lesson for CCE: once a hard budget exists, extra throttling mostly adds latency.
- Memoising per step cut evaluations by 10 to 13 % with time inside the noise (baseline noise up to 18 %).
  Lesson: counting fewer operations is not a speedup until time moves outside the noise.
- Collision-based terrain geometry added about 2 µs per step (5 to 27 % of AI time).
- Sharing routes per squad segment was measured and rejected (its `RESULTADOS_SQUAD_ROTAS.md`).

## What could transfer later (only with the user's go-ahead)

| From | To | Idea | Condition |
|---|---|---|---|
| Calamidade | LearnerLib | A shared optional `ComputeExecutor` interface | Only if both need it; LearnerLib must not depend on Calamidade |
| LearnerLib | Calamidade | Bounded queue + per-tick budget + `checkThread()` guards | Pattern only; phase B |
| Calamidade | LearnerLib | `computeBaseline`-style pure benchmarks with p50/p95/p99 and allocation | Its own copy, if wanted |
| Both | — | Route search worker count from a mode | [hypothesis]; LearnerLib's 1 worker may already be enough |

LearnerLib must stay usable without Calamidade. Nothing here proposes a dependency.
