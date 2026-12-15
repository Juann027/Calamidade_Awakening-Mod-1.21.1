# Heterogeneous computing (CPU + GPU together)

Status: deferred. There is nothing to combine until the CPU and GPU paths each have desktop numbers.

What phase A established [bench, doc]:

- The CPU path is mandatory everywhere (dedicated servers, macOS at OpenGL 4.1, old drivers).
- A GPU path is only plausible for client presentation ([feasibility](../gpu-compute/feasibility.md)).
- A HYBRID mode that splits one batch between CPU and GPU needs per-machine timings for both sides and an
  asynchronous readback; with the readback cost and the frame's own GPU load unknown, any split ratio now would be a
  guess [hypothesis].

When to revisit: after `computeGpuProbe` and G1 of the [in-game matrix](../benchmarks/in-game-matrix.md) have run
on the RTX 4060.
