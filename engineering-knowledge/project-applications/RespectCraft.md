# RespectCraft

Not read. In phase A the brief named it only as a project that must not be modified. On 2026-12-16 the user asked
to keep feeding reusable knowledge for it, but its repository is not reachable from this session (not in the list of
repositories this session's GitHub access can see), so its threading model is still unknown. Nothing here claims
anything about its code.

## Patterns that apply to any NeoForge mod [hypothesis until RespectCraft is read]

The same reusable items listed for [LearnerLib](LearnerLib.md#reusable-from-phase-b-2026-12-16-code-in-calamidade-hypothesis-for-learnerlib),
plus the rules every phase of this work kept:

- World reads and writes, events and other mods' callbacks stay on the server thread.
- Off-thread work takes immutable input and returns a result that the owner thread commits.
- A worker budget leaves room for the server thread, the render thread, chunk generation and GC; never `cpus` threads.
- A proof that a vanilla method is unchanged must refuse on anything it cannot resolve (see
  [phase B guard](../benchmarks/phase-b-guard.md)): probes alone are not a proof.

To make this concrete, the next session needs read access to the RespectCraft repository.
