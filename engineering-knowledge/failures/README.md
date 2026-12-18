# Failures and negative results

Kept on purpose. A negative result saves the next session from repeating it.

## Cloud network blocks

Phase A, 2026-12-15, cloud container. `./gradlew rimulib compileJava` failed: the RimuLib download from the
CurseForge file host, the NeoForge maven, Modrinth's API and Mojang's version manifest all returned 403 from the
environment's proxy. Maven Central worked. Consequences:

- No Minecraft or NeoForge build, no in-game run, no `javap` of game classes in this session.
- The pure classes were compiled with `javac` and a local stub for `api.v1.Effects.MAX_TICKS` (never committed).
- CI on GitHub compiles the whole project, including the new measurement classes, on every push.

Next time: run in the environment that earlier sessions used for in-game validation, or on the user's machine.

## Fast planner slower on rough shapes

[bench] In the full phase A run, `TerrainPlanner.plan` (fast path) took 3.79 ms p50 against 3.54 ms for
`planReference` on a noise-displaced r16 sphere (24,370 entries), while it was 15 to 20 % faster on smooth spheres.
It still allocated 4x less. The quick run showed the same direction.

Corrected on 2026-12-17 [bench]: the loss was the measurement, not the planner. Both paths ran in one JVM, where the
second inherits the JIT state of the first. With one fresh JVM per path the fast path ties the reference on very rough
spheres and wins elsewhere (r16 rough 2/3: 0.89; crater r24 rough 2/5: 0.50). See
[planner on rough shapes](../benchmarks/planner-rough.md). Lesson: compare two code paths that share hot callees in
separate JVMs.

## Software rendering is not GPU evidence

The GPU probe ran on Mesa llvmpipe. Its numbers are CPU numbers. The timer query returned 0 and the NVX memory value
is meaningless there. They are kept only as a code-path and correctness check. See
[phase A baselines](../benchmarks/phase-a-baselines.md#5-gpu-probe-on-a-software-renderer-not-gpu-evidence).

## Small batches lose when split

[bench] Splitting 256 particles across threads was 10x slower than doing them in place; 512 noise samples were
0.6x. The hand-off costs about 25 µs on that box. Tiny tasks stay on their thread.

## A string tripped the architecture check (PR #9)

[code] Commit 6730888 failed CI: `ArchitectureCheck` reported that `terrain/TerrainGuard` loads client code, because
the class held the text `net.minecraft.client.server.IntegratedServer` to recognise the singleplayer server. The
check scans text, not class loading. Fixed in 05e2e06 by matching the simple class name inside `net.minecraft`.
Lesson: run `ArchitectureCheck` locally with the pure checks before pushing; it needs no game classes.

## Six probes are not a proof

[code, test] The first spawn shortcut compared six positions at one height. Adversarial rules (a circle, one free
block, a checkerboard, a free layer between heights) all passed the probes and would have given wrong answers. See
[phase B guard](../benchmarks/phase-b-guard.md#adversarial-spawn-rules-code-test).

## Lane tests that passed alone and failed under load (PR #10)

[code, test] Two flaky failures in `ComputeExecutorCheck` before the review fixes, both real bugs, not test noise:

- A failed ticket's counters were updated after its future completed, so a waiter could read "0 failed". Counters now
  move before completion.
- Helper tickets that never started stayed in the bounded queue after the caller finished the plan alone, so the next
  `submit` was refused and returned `null`. Unstarted helpers are now removed when the caller finishes.

The engine test also assumed two worker counts would differ; on one CPU both cap to 1. Tests now run under
`taskset -c 0` as well as normally, and the check has a 60 s watchdog so a deadlock fails instead of hanging.

## Superlinear split speed-up is noise

[bench] Section 6 sometimes showed more than N-fold speed-up with N threads. A sequential run in the same chunks
was as fast as the plain sequential run, so locality does not explain it; it is shared-vCPU noise. Do not quote
those ratios ([phase B pool](../benchmarks/phase-b-pool.md)).

## The benchmark crater was larger than the default volume limit (first desktop run)

[bench] The first `/autobenchmark` on the desktop had all 14 r48 craters refused: the crater plans about 237,000 blocks
and `terrainMaxVolume` defaults to 150,000. Nobody checked the bench shapes against the default config, and nothing in
CI did. Fixed: the benchmark raises the limit while it runs (`BenchPlan.MAX_VOLUME`), and `BenchReportCheck` plans the
crater and checks it against both limits. Lesson: a benchmark's own inputs need a test against the default config.

## A benchmark that stopped early left craters (PR #12, caught in review)

[code] The first `/autobenchmark` cleared its probe the moment it was stopped. Commits already writing finish after
their effect ends, so they reported to nobody and their snapshots were never undone; a step timeout could also count
late reports in the next step. Fixed before any run: a stop or timeout keeps the probe until `TerrainWorks.busy()` is
false, then undoes every reported snapshot. Lesson: any harness that edits the world must drain in-flight work before
it lets go of its listeners.

## A dark load pen would have spawned monsters (PR #12, caught in review)

[code] The first vanilla load pen had a stone roof, so its 64 by 64 floor sat at light 0, inside the 24 to 128 block
spawn band of the player. Monsters would have spawned among the 1000 zombies, and a storm could turn villagers into
witches; none of them carried the bench tag, so the clean-up would have dropped them 48 blocks or left them roaming.
Fixed before any run: a glowstone roof, the clean-up also removes hostile mobs and orbs in the box, and only blocks the
arena placed go back to air. Still open: a crash during a load step leaves the pen and its forced chunks; the log has
its position. Lesson: a test fixture in a live world is a world feature; ask what vanilla does to it while it stands.

## A guessed mixin signature was wrong (client probes, caught by CI)

[code] The `/autobenchmark` client probes were written without the Minecraft jar at hand. The upload probe assumed
`SectionRenderDispatcher.uploadAllPendingUploads()` returns a boolean; in 21.1.267 it returns nothing. With a
`CallbackInfoReturnable` handler that injection would have failed when the class loaded, in the player's game, and
`require = 0` does not cover a wrong handler. `ClientProbeTargetsCheck` reads the real class files in CI and stopped
it before any JAR went out. Lesson: every mixin target written from memory gets a descriptor check that runs in CI.

## Earlier negative results in LearnerLib (read, not re-measured)

Distance-based decision degradation, per-step memoisation, collision-based terrain geometry and squad route sharing
were measured and rejected or made optional there. Details in [LearnerLib](../project-applications/LearnerLib.md).
