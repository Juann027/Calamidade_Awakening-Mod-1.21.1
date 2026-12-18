# How the Shooting Star family reaches its scale, and what Calamidade lacks (2026-12-18)

Part of the [Shooting Star target](../project-applications/target-scale.md). Tags: [code] read in source,
[doc] read in someone's notes, [bench] measured, [hypothesis] not yet shown.

## Sources, and what was not read

- **The Shooting Star itself was not decompiled.** Its jars are All Rights Reserved and obfuscated since 1.4.0 (the
  MIT addon's `build.gradle` says so), and CurseForge, Modrinth and forgecdn are blocked from the cloud machine.
  Decompiling it would also clash with the rule "Respeite rigorosamente as licenças de terceiros".
- **Read instead:** The Shooting Star Addition (SA series: Halley, Luna, Proxima, Convergence), MIT, by adamko_10,
  `github.com/Adamko-10/the-shooting-star-addition` at `1bff9f9` (2026-12-09), NeoForge 1.21.1, 134 Java files. It
  carves through **RimuLib's `Carving` and `SectionSink`**, the same engine TSS's own skills use, and its `CLAUDE.md`
  §17 records how RimuLib 1.2.x carves (read by its authors from RimuLib's jar). Calamidade already depends on RimuLib.
- Nothing was copied into Calamidade. RimuLib code must not be copied (AGENTS.md); its public API may be called.
- Hyperion, Railgun, Gungnir, Tesseract and Seven Stars: no public source found; their sizes are in target-scale.md.

## How RimuLib carves a big crater

"The server thread only copies and swaps; the rest runs on helper threads or never happens." [doc] (addon
`CLAUDE.md` §17)

| Part | RimuLib (TSS family) | Calamidade today |
|---|---|---|
| Shape | A per-column floor (`Carving.flatten(level, centre, radius, floor, surface, spared)`) [code] `TssLink.java:464`; `SectionSink` for other shapes | Volumetric plan: one entry per changed block (`TerrainPlan`) [code] |
| Where blocks are written | Off-thread into copies of whole sections, swapped in on the server thread (`SectionSink.prepare/put/clear/apply`) [code] `TssLink.java:402-438`; or 2-8 helpers writing their own chunks' sections [doc] | Server thread, one `section.setBlockState` per block [code] `TerrainWriter.java:140` |
| Sections above the floor | Replaced by a new empty section, not cleared block by block [doc] | Cleared block by block [code] |
| Heightmaps | Primed once per column from the palette, all types in one pass [doc] | Four `Heightmap.update` calls per block [code] `TerrainWriter.java:141` |
| Light | Marks only for sections whose emptiness changed, then one light job per chunk (`relightAll`) [doc] [code] `TssLink.java:443-451` | `checkBlock` for every block whose light properties change [code] `TerrainWriter.java:146-149` |
| Sending to clients | Each chunk sent once as a whole chunk packet, built on helpers (`sendAll`) [doc] | One `ClientboundSectionBlocksUpdatePacket` per changed section per batch [code] `TerrainWriter.java:186` |
| Pace | One 30 ms budget per tick shared by every carving (`TICK_BUDGET_NS`), batches up to 128 chunks [doc]; the addon's own builders use 15 ms [doc] | A block count, `terrainBlocksPerTick` 16384 [code] |
| Unloaded land | Streaming tickets for up to 64 waiting chunks; "lingering" carvings finish chunks as they load; `Fresh` carves chunks before they first generate [doc] [code] `TssLink.java:470-500` | Sections in unloaded chunks are skipped for good [code] `TerrainTickets.java:17-20` |
| Size limits | A radius and a floor function; Halley's crater default r84, config up to 128 [code] `HalleyConfig.java:58` | Primitives r <= 64, bounding radius 128, `terrainMaxVolume` <= 2,000,000 [code] |
| Undo, guards | None for strikes | A snapshot of every block for undo, and guard events [code] |

## Their measured numbers [doc] (addon `CLAUDE.md`, the user's PC, not ours)

- Luna at 10x: 841 chunks cut and built in 4.6 s, worst tick 22 ms; 5177 chunks left waiting for their land (line 2635).
- Luna at 1x: 87 chunks in 3.6 s; rim 747 writes in 265 ms, worst tick 29 ms (line 2636).
- A default strike's crater: 673 writes for 589 chunks, worst tick 44 ms; "TSS's own crater carving: 38-55 ms" (line 2938).
- A 10x moon built in 6.5 s, 2940 chunks, worst tick 58 ms (line 2617).
- Failures they paid for: an 846 ms tick when every loaded chunk was finished at once (line 2617, fixed by queueing);
  holding a 32-chunk region from the cast generated about 4000 chunks and froze the server 40-58 s (line 3387).
- With five weapons at once: 92-100 fps, slowest frame 37-62 ms (line 378).

So even the Shooting Star family does not carve tens of millions of blocks in one tick. It cuts a few hundred
chunks a second inside a 30 ms budget, sends whole chunks, and leaves unloaded land for later. [doc]

Calamidade for comparison [bench] (desktop run 3): the r48 crater, 237,275 blocks in about 49 chunks, takes 25
commit ticks (1.25 s), about 40 chunks a second, worst marker tick 28 to 54 ms; the client spends 14 to 25 ms of one
frame on light and 13 to 22 ms on block packets. Chunks are not the same work in both (a floor column against a
voxel shape), so the ratio is only a rough guide. [hypothesis]

## What Calamidade lacks, by impact

1. **Send whole chunks once, lit, instead of section block packets.** The client's light work and packet handling
   are the measured fps drops (desktop run 3). A whole chunk packet carries the server's light, so the client
   should stop relighting block by block. [bench] for the cost, [hypothesis] for the gain. First to build and measure.
2. **Light once per chunk, not `checkBlock` per block**, and prime heightmaps per column. Server side of item 1.
3. **Build sections off the server thread and swap them in**, with empty sections for everything above the floor.
   This is where CPU_MULTI can help for real: today the workers only plan, the writes are serial.
4. **A time budget instead of a block count**, shared by every running edit, so several big edits cannot stack.
5. **Finish land that is not loaded**: tickets for chunks waiting next in line, lingering edits that finish as chunks
   load, and (later) carving chunks as they generate. Without this, nothing past about 336 blocks (view distance 21)
   can ever be cut, so Railgun, Gungnir and Seven Stars sizes are out of reach whatever the speed.
6. **A floor-function shape for craters and columns**, next to the voxel plan. A per-block plan of 48 million entries
   (Railgun) cannot fit in memory; a floor per column can. Then raise the size limits for that shape.
7. **Undo and guards at scale**: a full snapshot of millions of blocks costs memory and time that RimuLib never pays.
   Make them optional or coarser (per section) for huge edits. [hypothesis]
8. **Visuals: not the measured gap.** Calamidade already has 56 shader files (bloom, celestial, cinematic window);
   the addon registers 3 core shaders plus film panels. Visual quality was not compared here.

## Options to check before building

- Calamidade already depends on RimuLib 1.3.0. Its **public** `CarveApi` (column, flatten, slit, wedge, line, lens,
  `lazy()`, `streaming(...)`, `paint`) may give items 1 to 5 for floor-shaped craters without writing them. To check
  in CI with `javap` against the 1.3.0 jar; `SectionSink` and `Fresh` are internal, so not to be relied on. [hypothesis]
- Writing our own: same ideas, our code, measured with the `/autobenchmark ... scale` suite (S1 to S4).
