# GPU compute feasibility for Calamidade on Minecraft 1.21.1

Origin tags: **[doc]** public documentation (see [optimization projects](../research/optimization-projects.md)),
**[code]** this repository, **[bench]** [phase A baselines](../benchmarks/phase-a-baselines.md), **[hypothesis]**.

## What the game gives a mod

- Minecraft 1.21.1 ships LWJGL 3.3.3 with the OpenGL, GLFW and OpenAL bindings; no `lwjgl-opencl` or `lwjgl-vulkan`
  module [doc]. OpenCL or Vulkan would mean shipping extra natives per platform.
- The game asks for an OpenGL 3.2 core context [doc]. Drivers usually return a newer compatible context on Windows
  and Linux, so GL 4.3 compute shaders and SSBOs are often available, but this must be checked at run time
  (`GLCapabilities.OpenGL43`, or `ARB_compute_shader` + `ARB_shader_storage_buffer_object`) [doc].
- macOS stops at OpenGL 4.1: no compute shaders. A CPU path is mandatory [doc].
- CUDA is NVIDIA-only and not part of the game; the user's brief rules it out as a requirement.
- Dedicated servers have no GL context and must never load graphics classes ([decision 0002](../decisions/0002-no-gpu-for-server-logic.md)).

So the only portable GPU route inside the game is **GL 4.3 compute on the render thread's context**, optional, with
a CPU fallback.

## Costs that a GPU path pays

1. Upload of inputs and readback of outputs. Readback stalls the render thread unless it is asynchronous
   (fences, persistent mapped buffers, reading the result a frame or two later) [doc].
2. GPU time taken from the frame. On a GPU-bound scene the frame gets slower even if the CPU gets faster.
3. Driver and vendor differences in float precision; results must be checked against the CPU path. The probe shows
   agreement to 1.6e-5 for terrain noise on Mesa [bench]; NVIDIA needs its own check.
4. Shader compile on first use (31 ms on llvmpipe [bench]), which needs to happen off the hot path.

## Candidates

| Workload | Data in → out | Where it runs | Verdict |
|---|---|---|---|
| Terrain noise samples for a plan | small seed + positions → floats | server side (planner) | **No for the server.** Plans run on dedicated servers without GPU. A client-side preview could use it [hypothesis] |
| Trail vertex expansion | sampled points (KB) → vertices (hundreds of KB) | client render | **Best GPU candidate.** No readback: output stays on the GPU for drawing |
| Particle motion | parameters → positions | client render | Already cheap on CPU [bench]; GPU only if particle counts grow far past the caps |
| Entity AI, redstone, block entities | world state → world writes | server | **No.** Branchy, callback-driven, order-dependent, no GPU on servers |

## What the cloud probe can and cannot say

The probe ran on llvmpipe, a CPU renderer. It proved the shader compiles, runs and matches the CPU noise. It did not
measure any GPU. The real numbers come from `./gradlew computeGpuProbe` on the RTX 4060, and those still exclude
the game's own frame load; an in-game test (G1 in the [in-game matrix](../benchmarks/in-game-matrix.md)) decides.
