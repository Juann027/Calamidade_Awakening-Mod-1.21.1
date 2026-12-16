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
It still allocated 4x less. The quick run showed the same direction. Not yet confirmed on a desktop. If it holds,
the fast path's shape test is the suspect for rough shapes [hypothesis]; do not change the planner in a compute
phase without a separate review.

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

## Earlier negative results in LearnerLib (read, not re-measured)

Distance-based decision degradation, per-step memoisation, collision-based terrain geometry and squad route sharing
were measured and rejected or made optional there. Details in [LearnerLib](../project-applications/LearnerLib.md).
