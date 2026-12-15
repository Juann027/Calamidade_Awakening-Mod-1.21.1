# Compatibility with optimization and threading mods

Origin: **[doc]** from [optimization projects](../research/optimization-projects.md) (Modrinth, CurseForge and
GitHub pages read 2026-12-15, some as cached copies), **[code]** this repository, **[hypothesis]** untested.
Nothing on this page was tested in game in phase A.

## What a CCE must assume

- Other mods may already run work on extra threads (C2ME chunk workers, Sodium mesh building, Distant Horizons LOD
  generation, ScalableLux light). CCE workers compete for the same cores. A CCE scheduler must size itself from what
  is free, not from the core count alone [hypothesis].
- `ForkJoinPool.commonPool` is shared by every mod in the JVM. CCE should use private pools [doc].
- Mods that move entity or dimension ticking to other threads (Async, DimThreads Reforked) mean Calamidade's
  server-thread code may be called from a thread that is not the vanilla "Server thread" [hypothesis]. Calamidade
  should check "am I on the owning thread of this level", not the thread name.

## Mods with an official NeoForge 1.21.1 build

| Mod | Touches | Expected interaction with Calamidade | Test priority |
|---|---|---|---|
| Lithium 0.15.4 | server logic on one thread | none expected; part of the CL baseline set | high (common) |
| ModernFix 5.28.0 | loading, memory | none expected; dynamic resources can affect asset reload [hypothesis] | high |
| FerriteCore 7.0.3 | memory dedup | none expected | medium |
| Sodium 0.8.15 | client renderer | Calamidade draws its own passes; check trail and post passes with Sodium on | high |
| Distant Horizons 3.4.1 | LOD render and generation threads | CPU competition; sky and post passes over LODs | medium |
| C2ME 0.4.0-alpha | chunk pipeline workers | CPU competition with the terrain planner; terrain edits in chunks being generated | medium |
| ScalableLux | light updates | terrain apply triggers light updates | medium |
| Async 0.2.0 alpha | entity tick on a pool | Calamidade entity hooks may run off the server thread | low (alpha) |
| DimThreads Reforked 1.2.1 | one thread per dimension | cue and terrain code per level; development paused | low |
| Embeddium 1.0.15 | client renderer (old Sodium) | same checks as Sodium; stale | low |

## Known conflicts

- Moonrise does not start with RimuLib 1.3.0 [doc, `docs/LIMITATIONS.md`].

## Licences: what may be reused

Calamidade's code must not copy from: Skein (all rights reserved), C2ME OpenCL module (all rights reserved),
Sodium (Polyform Shield), Generator Accelerator 2 (contradictory labels). Calamidade is MIT-licensed [code,
`LICENSE`]; LGPL and GPL code cannot be copied into it without changing its licence, so those projects are read for
ideas only. Phase A copied no third-party code.
