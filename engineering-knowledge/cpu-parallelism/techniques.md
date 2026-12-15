# CPU parallel techniques and where they fit Calamidade

Origin tags: **[doc]** general Java / JDK documentation, **[bench]** [phase A baselines](../benchmarks/phase-a-baselines.md),
**[hypothesis]** not validated in this project.

## Work stealing (`ForkJoinPool`)

Each worker has its own deque; idle workers steal from others [doc]. Good for many small, uneven, recursive tasks.
`commonPool` is shared with every other `parallelStream()` in the JVM, other mods included, so a mod should not fill it
with long work [doc]. Fit: splitting noise batches and per-trail meshing. Use a private pool sized by the scheduler,
not `commonPool`.

## Fixed pools and bounded queues

`ThreadPoolExecutor` with an `ArrayBlockingQueue` and a rejection policy gives back-pressure [doc]. The terrain pool's
unbounded queue cannot say "busy" ([today](calamidade-today.md)). Fit: the planner; refuse or merge when the queue
is full, and show the depth on F7.

## Dependency graphs

Express tasks as a DAG and run ready nodes in parallel (CompletableFuture composition is enough at this scale [doc]).
Fit: guard slices → commit → apply already form a chain; only the planner stage has parallel siblings. A general DAG
scheduler is not justified by today's workloads [hypothesis].

## Immutable snapshots

Copy the data a task reads, run on the copy, commit on the owner thread, re-validate if the world moved [doc].
Already used by the planner and by LearnerLib's route search. Cost is the copy; benefit is no locks.

## Double buffering

Two buffers: workers fill one while the render thread consumes the other, swap at a sync point. Fit: trail meshes
(fill frame N+1's arrays while frame N draws) at the cost of one frame of latency [hypothesis]. Measure whether one
frame of trail lag is visible on fast swings before adopting.

## Batching against hand-off cost

About 25 µs per submit-and-join on the cloud box [bench]. Splitting pays above roughly 16 Ki particles or 4 Ki noise
samples there. Batch small items; never send one tiny task per entity or per particle.

## SIMD and the Vector API

`jdk.incubator.vector` is still incubating in JDK 21 and needs `--add-modules jdk.incubator.vector` at launch [doc].
A mod cannot add JVM flags for the user, and the incubator API may change between JDK versions, so it is not usable
as a default path [hypothesis, from the launcher model]. HotSpot auto-vectorises simple counted loops over primitive
arrays [doc]. The llvmpipe result (vectorised code beating scalar Java threads by ~2.5x on the same CPUs [bench])
suggests a cheaper first step: keep noise inputs and outputs in flat `float[]` and write the inner loop so C2 can
vectorise it. Measure before and after with `computeBaseline`.

## CPU affinity is not parallelism

Pinning threads to cores, or moving a whole subsystem to another thread that still processes one item at a time, frees
the original thread but does not make the work faster. It can help a frame or a tick only if that thread was waiting
on the moved work. Report the two separately in every benchmark.
