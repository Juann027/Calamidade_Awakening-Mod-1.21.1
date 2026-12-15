# Phase A baselines: pure-Java compute and GPU probe

Status: first numbers, from a shared cloud box. They show the shape of the costs, not desktop speed.
Origin tags: **[bench]** measured here, **[code]** read in this repository, **[hypothesis]** not validated.

## How to run

```
./gradlew computeBaseline                       # 31 reps, writes build/compute-baseline/<date>/
./gradlew computeBaseline -Pcompute.quick=true  # smaller sizes, about a minute
./gradlew computeBaseline -Pcompute.reps=51 -Pcompute.out=build/my-run
./gradlew computeGpuProbe                       # hidden GL window; writes build/compute-gpu-probe/<date>/
```

Both tasks are plain `JavaExec` runs of test-source mains (`ComputeBaselineCheck`, `GpuComputeProbe`). They are not
part of `check` and never fail the build on a number. `scripts/compute/run-baselines.sh` and `.ps1` run each task
three times in a row and keep every output folder, so run-to-run noise is visible.

Each run writes `summary.txt` (human table) and `samples.csv` (every sample, for later comparison).
For the RTX 4060 machine: close the game and the browser, plug in the laptop if it is one, and run the script twice
at different times of day. Send both output folders.

## What is measured

`ComputeBaselineCheck` runs only engine classes that have no Minecraft dependency:

1. `TerrainPlanner.plan` (fast path) against `planReference` on five shapes, p50/p95/p99 and allocation per plan.
2. Sixteen independent r24 plans on fixed pools of 1 to N workers: is the planner work CPU-bound and does it scale?
3. Hand-off round trip: submit a trivial task and join it, on the three executor shapes in use (fixed pool like
   `TerrainWorks`, `ForkJoinPool.commonPool`, a `ForkJoinPool(cores-1)` like vanilla `Util.backgroundExecutor`).
4. Two data-parallel kernels split in equal parts: `ParticleMath.ballistic` and `TerrainNoise.fbm`.

`GpuComputeProbe` creates a hidden GLFW window, asks for OpenGL 4.3 core, and runs the canonical terrain noise
(read at run time from `assets/calamidade_awakening/shaders/fx/calamidade_terrain.glsl`, so GPU and CPU share
one source of truth) as a compute shader over 4 Ki to 2 Mi samples. It reports upload, dispatch, readback, the GPU
timer query, the CPU single-thread and pooled times, and the largest absolute difference from `TerrainNoise.fbm`.
On an OpenGL 4.1 driver (macOS) it prints that the CPU path is required and stops. It flags software renderers.

## Environment of the numbers below

Cloud container, 4 shared vCPUs, Linux, OpenJDK 21.0.13, G1, no physical GPU, run 2026-12-15. Other tenants share
the CPUs, so p95/p99 are noisy and the scaling numbers are an upper bound on what a busy desktop gives a mod.

## 1. Terrain planner, one plan, one thread [bench]

| case | entries | fast p50 / p99 ms | reference p50 / p99 ms | alloc fast / ref MiB |
|---|---:|---:|---:|---:|
| crater r6 | 1,062 | 0.254 / 0.320 | 0.346 / 0.389 | 0.06 / 0.08 |
| sphere r12 shell 2 | 11,460 | 0.761 / 0.933 | 0.970 / 1.525 | 0.24 / 1.11 |
| rough sphere r16 shell 2 | 24,370 | **3.794 / 5.419** | **3.543 / 3.863** | 0.57 / 2.31 |
| sphere r24 shell 2 | 73,508 | 4.737 / 4.944 | 5.628 / 8.287 | 1.12 / 6.53 |
| sphere r32 shell 2 | 164,420 | 9.666 / 12.309 | 11.949 / 17.041 | 2.32 / 14.34 |

- The fast path allocates 4 to 6 times less on smooth shapes, which matters more for GC pauses than the 15-20 % time.
- On the rough (noise-displaced) sphere the fast path was **slower** than the reference in this run. See
  [failures](../failures/README.md#fast-planner-slower-on-rough-shapes). Confirm on a desktop before acting on it.
- An anchored instance plans on the server thread ([code], `TerrainWorks`). Here an r24 plan took about 5 ms in
  isolation; `docs/systems/TERRAIN.md` records about 12 ms for the same shape in game [doc]. The gap (JIT state, GC,
  the game's own load) is exactly why the in-game matrix is needed.

## 2. Independent plans across workers [bench]

16 r24 plans with distinct seeds, wall time:

| workers | p50 ms | speedup | efficiency |
|---:|---:|---:|---:|
| 1 | 80.34 | 1.00x | 100 % |
| 2 | 40.76 | 1.97x | 99 % |
| 3 | 28.81 | 2.79x | 93 % |
| 4 | 23.13 | 3.47x | 87 % |

The planner is CPU-bound and shares nothing, so it scales almost linearly. `TerrainWorks` uses
`min(2, cores-2)` workers, which is 2 here and also 2 on a 6-core i5-11400F. More workers only help when several
edits are queued at once; one plan is not split ([code]). Whether a desktop with the game running gives the planner
free cores is not known yet ([hypothesis]; in-game matrix item T2).

## 3. Hand-off cost [bench]

| executor | p50 µs | p95 µs | p99 µs |
|---|---:|---:|---:|
| fixed pool (TerrainWorks shape) | 26.0 | 28.3 | 29.0 |
| ForkJoinPool.commonPool | 27.1 | 32.4 | 34.4 |
| ForkJoinPool(cores-1) (vanilla Worker-Main shape) | 24.9 | 27.7 | 28.0 |

About 25 µs from submit to join on this box. Desktop hardware is usually several times faster ([hypothesis]; the
script measures it). Rule of thumb until desktop numbers exist: work under about 100 µs is not worth sending to
another thread on its own; batch it.

## 4. Data-parallel kernels [bench]

`ParticleMath.ballistic`, sequential p50 vs equal split (speedup):

| items | seq ms | 2 threads | 3 threads | 4 threads |
|---:|---:|---:|---:|---:|
| 256 | 0.0024 | 0.1x | 0.1x | 0.1x |
| 2,048 | 0.0211 | 0.4x | 0.4x | 0.3x |
| 16,384 | 0.2904 | 2.3x | 2.8x | 3.0x |
| 131,072 | 2.0697 | 2.4x | 3.6x | 4.9x |

`TerrainNoise.fbm`:

| items | seq ms | 2 threads | 3 threads | 4 threads |
|---:|---:|---:|---:|---:|
| 512 | 0.0397 | 0.7x | 0.6x | 0.6x |
| 4,096 | 0.3167 | 1.6x | 2.1x | 2.4x |
| 32,768 | 2.5970 | 1.9x | 2.8x | 3.7x |
| 262,144 | 20.8096 | 1.9x | 2.9x | 3.9x |

- About 8 to 18 ns per particle and 79 ns per noise sample on one thread.
- The break-even is between 2 Ki and 16 Ki particles, and between 512 and 4 Ki noise samples.
- The ULTRA particle cap is 20,000 ([code], `ParticleBudget`), which is about 0.35 ms of motion per frame on one
  thread. Parallel particle motion saves at most a few tenths of a millisecond: low value.
- The 4.9x on 4 threads at 131 Ki particles is above the core count. It is most likely a cache or JIT effect of the
  split arrays, not real speedup ([hypothesis]). Treat numbers above the core count as noise.

## 5. GPU probe on a software renderer (not GPU evidence)

The cloud box has no GPU. The probe ran on Mesa llvmpipe 25.2.8 (OpenGL 4.5 core, LLVM 20.1.2, 256-bit) under a
virtual display. Every number in this section ran **on the same 4 CPUs**. It validates the code path and the
results only. It says nothing about the RTX 4060.

| samples | upload | dispatch | readback | total | CPU 1T | CPU pool | max error |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 4,096 | 0.006 | 0.196 | 0.003 | 0.413 | 0.313 | 0.668 | 1.3e-5 |
| 32,768 | 0.056 | 0.693 | 0.022 | 1.412 | 2.280 | 4.398 | 1.4e-5 |
| 262,144 | 0.360 | 2.359 | 0.083 | 6.258 | 19.004 | 8.601 | 1.5e-5 |
| 2,097,152 | 3.301 | 13.083 | 1.130 | 25.729 | 156.070 | 65.060 | 1.6e-5 |

(ms, p50, 7 reps; total includes building the input array, 7.6 ms at 2 Mi.) Shader compile and link: 31 ms.

What it does show:

- The GLSL and Java noise agree to 1.6e-5 over 2 Mi samples, so a GPU path can be checked against the CPU path.
- The timer query returned 0 on llvmpipe; the probe prints `n/a` then. The NVX memory value (31 MiB) is not a real
  video memory figure on a software driver.
- llvmpipe, running vectorised code on the same 4 CPUs, beat the pooled scalar Java by about 2.5x at 2 Mi samples.
  This hints that data layout and SIMD matter more than thread count for the noise kernel
  ([hypothesis]; see [techniques](../cpu-parallelism/techniques.md#simd-and-the-vector-api)).

## What these numbers do not cover

- No Minecraft was running: no server tick, no render thread, no GC pressure from the game. The cloud environment
  could not download RimuLib or reach the NeoForge maven ([failures](../failures/README.md#cloud-network-blocks)).
- No TPS, MSPT or FPS. Those come from the [in-game matrix](in-game-matrix.md).
- No real GPU.
