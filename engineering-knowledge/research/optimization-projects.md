# Minecraft Java performance / threading projects: evidence-based comparison

Target context: an internal compute subsystem in a NeoForge 1.21.1 visual-effects mod (Java 21, NeoForge 21.1.x).
Research date: 2026-12-15.

## How this was gathered (read first)

- Sources: Modrinth API (`/v2/project/<slug>` and `/v2/project/<slug>/version?game_versions=["1.21.1"]&loaders=["neoforge"]`), project GitHub READMEs, CurseForge pages, Mojang's version manifest, OpenJDK / Khronos / GLFW / Unity docs.
- All pages were read through a fetch service. Several came back as cached copies (retrieved between 2026-09 and 2026-12). So "latest" dates below are as of the copy, not live.
- The GitHub REST API (`gh api`) was not available in this session. Last-commit dates could not be read from GitHub pages either (the commit-date column was blank). **Maintenance status therefore uses the Modrinth `updated` field or the newest release date.** Commit dates are "not verified".
- License: the Modrinth license field is quoted as an SPDX id. Where the GitHub sidebar or LICENSE file says something different, both are given. The LICENSE file text was only read directly for Skein. Everything else is "as labeled".
- Origin tags: `(src: ...)` = read in a primary source. `(hypothesis)` = my inference, not stated by the authors.

---

## Summary table (NeoForge 1.21.1 availability)

| Project | What it touches | Threads? | Official NeoForge 1.21.1 build | License (as labeled) | Last activity seen |
|---|---|---|---|---|---|
| Skein | Server tick: dimensions + spatial regions, redstone groups | Yes (parallel tick) | GitHub README says yes. No Modrinth/CF listing found | All rights reserved (LICENSE file) | README cached 2026-10 |
| Async (AxalotLDev) | Entity tick | Yes (entity pool) | Yes, alpha `0.2.0+alpha-1.21.1` (2026-02-23) | GPL-3.0-or-later (Modrinth) | Modrinth updated 2026-11-22 (26.x only) |
| C2ME | Chunk gen / IO / loading pipeline | Yes (chunk workers) | Yes, `c2me-neoforge` alpha "backport devbuild" 0.4.0-alpha.0.124 (2026-10-27) | Modrinth LGPL-3.0-only; NeoForge repo sidebar says MIT | 2026-12-10 (fabric) |
| C2ME OpenCL module | Noise + biome worldgen stages on GPU | GPU (OpenCL) | Yes, alpha, 18 builds, newest 2026-10-27 | LicenseRef-All-Rights-Reserved | 2026-10-12 |
| Dimensional Threading (orig.) | One thread per dimension | Yes | No (Fabric, up to 1.19.2) | MIT | 2022-07-07 |
| DimThreads Reforked | One thread per dimension | Yes | Yes, `NEOFORGE-mc1.21.1-v1.2.1` (2024-11-26) | LGPL-3.0-or-later | 2024-11-26, "development paused" |
| Folia | Region-threaded server | Yes | N/A: Paper fork (server software), not a mod | GPL-3.0 (+ PATCHES-LICENSE) | branch ver/26.3.x |
| MCMT / JMT-MCMT | Worlds, entities, tile entities, env ticks | Yes | No (Forge up to 1.18.2) | BSD-2-Clause | CF 2022-09-12 |
| MCMTFabric (+CE fork) | Same as MCMT | Yes | No (Fabric 1.18.2-1.19.3) | GPL-3.0 | 2022-12-18 / 2022-06-26 |
| Generator Accelerator 2 | Worldgen + chunk load/save, optional OpenCL | Yes | Yes (1.21.1 NeoForge listed on CurseForge). Not on Modrinth | Conflicting: PolyForm Shield 1.0.0 vs "GPLv3 since 31/01/26" | CF 2026-11-11 |
| Lithium | Physics, AI, block ticking (mixins) | No | Yes, 0.15.4 (2026-06-27) | LGPL-3.0-only | 2026-12-08 |
| ModernFix | Launch time, memory, model loading | Not a stated goal | Yes, 5.28.0+mc1.21.1 (2026-11-28) | LGPL-3.0-only | 2026-11-28 |
| FerriteCore | Memory deduplication | No | Yes, 7.0.3-neoforge (2026-01-25) | MIT | 2026-01-25 |
| Sodium | Client renderer | Mesh building off-thread (not verified here) | Yes, 0.8.15 (2026-12-08) | Polyform Shield 1.0.0 (since 0.6) | 2026-12-08 |
| Embeddium | Sodium 0.5.8-based renderer fork | same as Sodium | Yes, 1.0.15+mc1.21.1 (2025-01-24) | LGPL-3.0-only | 2025-01-24 |
| Canary | Lithium fork for Forge | No | No (Forge, up to 1.20.4) | LGPL-3.0-only | 2024-02-08 |
| ScalableLux | Starlight fork, optional parallel light updates | Yes (optional) | Yes, 0.3.0-alpha.0.8 (2026-08-16) / 0.1.0.1 release | LGPL-3.0-only | 2026-12-08 |
| Starlight | Light engine rewrite | No | No (archived 2024-03-08, last 1.20) | not verified | archived |
| Noisium | Worldgen noise fill | No (removed its own) | Yes, 2.3.0 (2024-08-21) | LGPL-3.0-only | project "Unlisted", 2025-06-24 |
| VMP | Player-count scaling, chunk sending | not described | Official: Fabric only. Unofficial NeoForge port by Jakobify (alpha, 2026-08-30) | MIT | 2026-09-15 |
| Krypton | Netty networking stack | not described | Official: Fabric only. Unofficial: Krypton FNP/"Reno" (4x), KryptonFoxified (TexTrue) | LGPL-3.0-only | 2026-12-10 |
| Nvidium | Sodium backend on NV mesh shaders | GPU | No (Fabric/Quilt only) | LGPL-3.0-only | 2026-11-22 |
| Distant Horizons | LOD rendering + LOD generation | Yes (details not verified) | Yes, 3.4.1-1.21.1 combined fabric/neoforge jar (2026-12-09) | LGPL-3.0-only | 2026-12-09 |
| Moonrise | Paper's chunk system, collisions, entity tracking | Chunk workers | Yes, beta 0.1.0-beta.15 (2025-10-10). 1.21.1 now "unsupported" | GPL-3.0-only | 2026-12-03 (26.x) |

---

## 1. Skein

- Repo: https://github.com/TheProKnightGamer/Skein. The README says "Multithreaded server ticking for Minecraft: dimensions and world regions tick in parallel. Forge and NeoForge, 1.20.1 to 26.2, server-side only." (src: README/repo description)
- License: proprietary. The LICENSE file reads "Copyright (c) 2026 TheProKnightGamer. All rights reserved. No part of this software, its source code, documentation or assets may be copied, ..." (src: LICENSE, branch `main`). **You cannot reuse its code.**
- NeoForge 1.21.1: the README's support table lists 1.21.1 / NeoForge 21.1+ / Java 21. It says some recent work (an October 2026 scheduling round, Alternate Current, Create belt, SuperChunk fixes) "landed there first" (src: README). Modrinth search for "skein" returned 0 hits. No CurseForge page found. The GitHub Releases section was empty in the copy read. **Binary distribution: not verified.**
- What it parallelizes (src: README):
  - Each dimension ticks on its own thread. The server waits for all of them before the connection/player/chunk-sending phases.
  - Within a dimension, the level is cut into square cells with a "safety margin" covering any reach a tick can have (pathfinding, hopper neighbours, tree growth). Four offset grids are used so no position sits on a cell edge.
  - Scheduled ticks (repeaters, comparators, observers, fluids, falling blocks) run in interacting groups. Shared outputs are put back into vanilla order.
  - Dense item/XP clusters are ordered by reach. TNT-cannon collisions use a per-section collidable list. Large piston pushes are spread across workers.
  - Long-reach mobs (villagers) get "their own coarser passes" (1.21.1 NeoForge only so far).
- Architecture rules (src: README):
  - "A barrier closes before anything downstream can see the difference."
  - "Worker threads never load chunks." Anything near loaded-terrain edges ticks on the main thread.
  - An adaptive governor times each phase both ways and falls back to vanilla when parallelism doesn't pay (`/skein status`).
  - A type that throws or hangs in parallel is moved to the main thread and remembered.
  - Hooks are optional: if another mod rewrote a target method, only that feature is disabled and logged.
- Admitted limitations (src: README):
  - The order of work within a tick can differ from vanilla for entities and random ticks. Some reactions arrive one pass later.
  - RNG draws and entity IDs differ from vanilla.
  - `blockEntities.vanillaOrderLimit` is off by default.
  - "Mods that keep their own unsynchronised per-level state are the one thing Skein can't detect."
  - Lithium-style per-level caches must be turned off via each mod's config.
  - `crashPolicy = "DISABLE"` exists. No dupe or corruption warnings; correctness claims ("7,744 in, 7,744 out" hopper rings) are self-reported.
- Maintenance: the cached repo page showed 4 commits. Commit dates not verified.

## 2. "Async" (several projects share the name)

**The right one: Async by AxalotLDev**, https://github.com/AxalotLDev/Async, Modrinth slug `async`.

- License: GPL-3.0-or-later (src: Modrinth). The GitHub sidebar says "GPL-3.0" (LICENSE text not read).
- NeoForge 1.21.1: **yes, alpha only.** Four builds (src: Modrinth version API). The newest is `async-neoforge-0.2.0+alpha-1.21.1.jar`, 2026-02-23. Earlier: 0.1.8+alpha.1 (2025-10-12), 0.1.7+alpha.7, 0.1.7+alpha.6.
  - The current README/Modrinth body says "Minecraft 26.1 or newer, Java 25" and "Full support is provided only for the latest version." So 1.21.1 is a frozen, unsupported line (src: Modrinth body / README).
- What it does: "processing entities in parallel across multiple CPU cores and threads" (src: Modrinth).
  - `synchronizedEntities` lists "Entity types that must be ticked on the main thread". The default is `minecraft:tnt`, `minecraft:item`, `minecraft:experience_orb` (src: README).
  - Async mob spawning and async random ticks exist but are off by default. Random ticks are labelled experimental (src: Modrinth).
  - The README does not describe the scheduling/synchronization model (src: README, "not described").
- Lineage: the CurseForge mirror "Async [Ported]" (Hubercik131) credits MCMTFabric, "based on JMT-MCMT" (src: CurseForge async-ported).
- Warnings (src: Modrinth/README):
  - "Async is currently in alpha testing and is experimental. Its use may lead to incorrect entity behavior and crashes."
  - Known incompatible: Moonrise, Open Parties and Claims. `setAsyncEntitySpawn` is not compatible with Carpet's `lagFreeSpawning`.
- Open issues that illustrate the failure modes (src: GitHub issues page, cached 2026-10):
  - Thread ownership / chunk access: #205 "NeoForge 1.21.1 watchdog hang: Async workers waiting for chunks during Sable collisions"; #164 "enableAsyncSpawn can crash the server by blocking Async-Tick-Pool on sync chunk/structure loads".
  - Deadlocks: #191 "3 types of deadlocks".
  - Lifecycle races: #200 "Discarded entities are stranded in `EntityTickList` and keep ticking"; #160 "in Lazy Processing Chunk, entity will despawn".
  - Mixin/cache conflicts: #197 "Async × Lithium EntitySection cached block state NPE"; #202 a crash with Lithium; #186 incompatible with Dimensional Threading Reforked; #162 FallingTree drops lost; #209 Create Aeronautics seat bug on 1.21.1 NeoForge.
  - Gameplay drift: #208 slimes spawning in non-slime chunks.
- Other projects named Async (not the target): AsyncParticles (Harvey_Husky, LGPL-3.0-only, async particle ticking plus GPU particle rendering, fabric/forge/neoforge; latest 26.4). Async Locator / Async Locator Refined (async structure search). Async Logger. These are narrower and were not investigated further (src: Modrinth search).
  - AsyncParticles may be directly relevant to a VFX mod. Its 1.21.1 NeoForge availability was **not verified**.

## 3. C2ME (Concurrent Chunk Management Engine) and NeoForge port

- Repos:
  - https://github.com/RelativityMC/C2ME-fabric
  - https://github.com/RelativityMC/C2ME-neoforge. The NeoForge build is produced by applying patches over a C2ME-fabric submodule (`./build.sh patch`) (src: NeoForge README).
- License: Modrinth lists **LGPL-3.0-only** for both `c2me-fabric` and `c2me-neoforge`. The C2ME-neoforge GitHub sidebar labels **MIT**, and Modrinth search listed c2me-neoforge as MIT. The fabric README links `licenses/LICENSE` without naming the license; the file could not be read. **Treat as unresolved; verify the LICENSE files before reusing code.**
- NeoForge 1.21.1: **official, alpha "backport devbuilds"**, 73 versions (src: Modrinth version API). The newest is `c2me-neoforge-mc1.21.1-0.4.0-alpha.0.124.jar`, 2026-10-27. Policy: "Older Minecraft releases are in long-term support and will receive critical bug fixes" (src: Modrinth body).
- Scope: "improve the performance of chunk generation, I/O, and loading ... taking advantage of multiple CPU cores in parallel" (src: README).
  - Modules include `c2me-rewrites-chunkio`, `c2me-opts-scheduling`, `c2me-threading-lighting`, `c2me-fixes-*-threading-issues`, a `FlowSched` scheduler submodule and `c2me-opts-accel-opencl` (src: repo file list).
  - It does **not** parallelize entity/block ticking (hypothesis, consistent with README scope).
- Safety: "C2ME does not sacrifice vanilla functionality or behavior" (src: README).
  - Ships `CheckedThreadLocalRandom` and "undefined-behavior detections" to catch mods misusing world random off-thread, to be reported to the offending mod (src: README/Modrinth).
  - Mod world generators "usually runs well, but *may* cause compatibility issues". "Backup your worlds" (src: README).
- Incompatible with Moonrise: "C2ME is based around modifications to the chunk system, which Moonrise replaces wholesale" (src: Moonrise Modrinth). MCMTFabric lists C2ME as incompatible; MCMTFabricCE says "completely incompatible" (src: CF pages).
- **C2ME OpenCL module** (`c2me-ocl`, LicenseRef-All-Rights-Reserved), the most relevant GPU-compute precedent (src: Modrinth):
  - Offloads only the noise and biome worldgen stages to OpenCL 1.2+ and requires `cl_khr_fp64`.
  - "This mod requires Java 25 to function correctly, even on versions before 26.1."
  - No CPU fallback by default (`openclAccel.allowIncompatibilityFallback`). Extra off-heap memory and slow kernel compilation.
  - Known driver crashes (AMD 26.5.1). PoCL CPU backend "will likely crash". Flatpak unsupported. Custom density functions and BoP/TerraBlender/Biolith not accelerated.
  - 1.21.1 NeoForge builds exist (alpha, 18 versions, newest 2026-10-27).
  - How it loads OpenCL (bundled LWJGL-OpenCL vs FFM) is **not verified**. The Java 25 requirement hints at FFM (hypothesis).

## 4. Dimensional Threading and forks

- Original: https://github.com/WearBlackAllDay/DimensionalThreading. MIT (src: README "licensed under MIT"). Modrinth `dimthread`, Fabric, up to 1.19.2, updated 2022-07-07. **No NeoForge.** Derived from an earlier mod by 2No2Name (src: Reforked README).
- Fork chain: WearBlackAllDay → DimensionalThreading-Reforged (CCr4ft3r, Forge) → **DimensionalThreading-Reforked** (SrRapero720), https://github.com/SrRapero720/DimensionalThreading-Reforked. Includes 2No2Name's WorldThreaded patches (src: README).
  - License: LGPL-3.0-or-later (Modrinth); the sidebar says "LGPL-3.0".
  - NeoForge 1.21.1: **yes**, `dimthread-NEOFORGE-mc1.21.1-v1.2.1.jar` (2024-11-26, release) (src: Modrinth version API).
  - The Modrinth body still says "Supported versions are 1.16.5, 1.18.2, 1.19.2 and 1.20.1. Nothing else" (stale text). The README says "Development is paused" (src: Modrinth/README).
- Approach: one thread per dimension, "DimThread will always synchronize the dimensions it threads with each other," so MSPT equals the slowest dimension. A single dimension is never split (src: README).
- Known issues (src: README/Modrinth):
  - AE2 dimensional features don't work. Possible issues with Bigger Reactors, Chunky.
  - "Not every author writes their mod thread safe."
  - Gamerule `dimthread_skip_crashing` exists to skip crashing dimensions.
  - Async issue #186 reports an incompatibility with it.

## 5. Folia (PaperMC)

- **Server software (a fork of Paper), not a mod. Not usable with NeoForge.** https://github.com/PaperMC/Folia. GPL-3.0, plus PATCHES-LICENSE for patches (src: README). The README does not mention Fabric/NeoForge.
- Architecture (src: README):
  - Nearby loaded chunks are grouped into "independent regions". Each region has its own tick loop at 20 TPS on a thread pool. "There is no main thread anymore."
  - Regions "do not share data"; code must not touch another region's data. The only guarantee is that a region owns its chunks' entity/chunk/POI data. About 8 chunks around an event source is "probably" accessible, not guaranteed.
- Cost (src: README):
  - Expects "every single plugin that exists to require *some* level of modification". Plugins must declare `folia-supported: true` and move from BukkitScheduler to Region/Entity/Global/Async schedulers.
  - `Entity#teleport` is gone (use `teleportAsync`). The scoreboard API, world load/unload and most portal/respawn API are broken.
  - Recommends at least 16 cores. "Set compatibility expectations to zero."
- Relevance: the reference design for strict thread ownership. It shows the price: every consumer must be rewritten (src: README).

## 6. MCMT and forks

- **JMT-MCMT** (jediminer543), https://github.com/jediminer543/JMT-MCMT. BSD-2-Clause (sidebar). Forge 1.15.2-1.18.2 (CurseForge "MCMT", last updated 2022-09-12). **No NeoForge.**
  - Parallelizes worlds, entities, tile entities and environment ticks. Patches core code to avoid concurrent access or swaps in concurrent collections (fastutil). Adds its own chunk cache for parallel chunk access (src: README).
  - Warnings (src: README/CF):
    - "This fecks around with a LOT of minecraft's internal processing loops."
    - Don't report bugs to other mod authors. The mod logs a warning every 3 minutes that logs are invalid.
    - One world-corruption case was reported (possibly another mod); a force-load option for damaged chunks was added in 0.12.22.
    - Performant is globally incompatible. Clumps and LycanitesMobs need config.
- **MCMTFabric** (himekifee), https://github.com/himekifee/MCMTFabric. GPL-3.0(-only on Modrinth). Fabric 1.18.2-1.19.3, last 2022-12-18.
  - Conflicts with Lithium, VMP, Carpet Fixes, C2ME (src: Modrinth/CF).
  - The fork https://github.com/OOPSgary/MCMTFabric has no releases (src: repo).
- **MCMTFabricCE** (KenRouKoro): GPL-3.0, Fabric 1.18.2-1.19, 2022-06-26.
  - "This project is very easy to conflict with other fabricmod." C2ME is "completely incompatible", Lithium "partially compatible" (src: CF).
- Descendant: AxalotLDev's Async credits MCMTFabric/JMT-MCMT (see §2).
- Related, not checked in depth: KeYi-MT (MC-Multithreading-Lab), ascpialgroup/MCMT, TickThreading (MinimallyCorrect, old) appeared in search results only.

## 7. Generator Accelerator 2

- Exists. Team-Argentum / DenisMasterHerobrine (with Sixik). Repo https://github.com/Team-Argentum/GeneratorAccelerator (branch `dev/1.21.1/2.0`, 337 commits, 11 stars) (src: GitHub). CurseForge `generator-accelerator`, about 22.8k downloads in one cached copy. **Not on Modrinth** (search returned nothing).
- NeoForge 1.21.1: **yes** per CurseForge. "Forge only on 1.20.1, and NeoForge only on 1.21.1". The latest 1.21.1 file was 1.6.2 (2026-05-30) in one copy. Another copy lists 26.1.2, 1.21.1 and 1.20.1, updated 2026-11-11 (src: CF). Exact current file name not verified.
- License: **conflicting.**
  - CurseForge lists PolyForm Shield 1.0.0.
  - The description says "1.5 and later" use PolyForm Shield, and that the project "became open source under GPLv3 as of 31/01/26".
  - The repo has LICENSE.txt (not read).
  - Verify before any reuse.
- What it does (src: CF/README):
  - A "ground-up rewrite" reworking worldgen internals and chunk save/load for pregeneration. "Extra parallelism" (threads not named).
  - Chunk system foundation inspired by Moonrise (MIT credit). Some noise ideas from CanvasMC. GA1 reused C2ME mixins.
  - Optional OpenCL offload that "turns off automatically if your device doesn't support it".
- Warnings: "Here be dragons, do backups." Alpha. "may be conflicts with other optimization mods such as Moonrise and C2ME." No benchmarks published (src: CF/README).

## 8. Lithium (and NeoForge 1.21.1)

- https://github.com/CaffeineMC/lithium (multiloader `common/`, `fabric/`, `neoforge/`). "Lithium supports two mod loaders: Fabric and the NeoForge" (src: README). LGPL-3.0-only (Modrinth); README: "GNU LGPLv3".
- NeoForge 1.21.1: **official releases**. Newest `lithium-neoforge-0.15.4+mc1.21.1.jar` (2026-06-27). First 1.21.1 NeoForge beta 0.14.0-beta.1 (2024-10-16) (src: Modrinth version API).
- Approach: **no threading**. Single-threaded algorithmic and data-structure mixins (physics, AI, block ticking). "doesn't change any game mechanics or visuals" (src: README).
  - Per-optimization mixin toggles, so users can disable "problematic optimizations". Options with unresolved major issues are disabled by default (src: README).
- Interactions: it caches per-level and per-section state. This is exactly what breaks under foreign threading: Async #197 NPE in a Lithium EntitySection cache; Skein needs Lithium-style per-level caches turned off; MCMTFabric is incompatible. Moonrise auto-disables overlapping Lithium parts (src: cited pages).

## 9. ModernFix

- https://github.com/embeddedt/ModernFix. LGPL-3.0-only (Modrinth). The config system is derived from Sodium (LGPL-3.0) (src: README).
- NeoForge 1.21.1: **yes**, `modernfix-neoforge-5.28.0+mc1.21.1.jar` (2026-11-28) (src: Modrinth version API).
- Scope: launch time, world load time, memory, backported bug fixes, an optional dynamic model loading system (off by default), debug tools. It aims to "reduce random concurrency crashes" during launch. Threading is not a stated feature (src: Modrinth body).

## 10. FerriteCore

- https://github.com/malte0811/FerriteCore (Common/Fabric/NeoForge folders). MIT (src: sidebar). NeoForge 1.21.1: **yes**, `ferritecore-7.0.3-neoforge.jar` (2026-01-25) (src: Modrinth).
- Memory deduplication only: BlockState property maps via `FastMap`, multipart model sharing (about 200k to 1.5k instances), shape cache dedup, quad vertex `int[]` sharing (src: summary.md).
- Thread-safety notes from the author (src: summary.md):
  - Its `ThreadingDetector` replacement uses a non-atomic check and is **disabled by default** because it "seems to cause very rare race conditions".
  - Quad dedup is "not strictly safe" (shared mutable `int[]`).
  - Lesson: even a pure memory mod meets races with shared mutable state.

## 11. Sodium (NeoForge since 0.6) and Embeddium

- **Sodium**: https://github.com/CaffeineMC/sodium. **License: "Polyform Shield 1.0.0"** (src: README). It was LGPL before 0.6: Embeddium is "based on the last FOSS-licensed version of the Sodium codebase ... Sodium 0.5.8 and earlier" (src: Embeddium README). Polyform Shield is source-available, not OSI open source. Do not copy code into a competing product (hypothesis on interpretation; read the license).
  - "Since the release of Sodium 0.6.0, both the *Fabric* and *NeoForge* mod loaders are supported" (src: README).
  - NeoForge 1.21.1: **yes**, `sodium-neoforge-0.8.15+mc1.21.1.jar` (2026-12-08) (src: Modrinth).
  - Official support needs OpenGL 4.5 drivers. Minecraft itself needs 3.3 (README wording). GL4ES/ANGLE not supported (src: README).
  - Chunk meshing on worker threads: **not verified from a primary source in this pass.**
- **Embeddium**: https://github.com/embeddedt/embeddium. LGPL-3.0-only (Modrinth); the GitHub About lists LGPL-3.0 and GPL-3.0. Option screen parts are MIT.
  - NeoForge 1.21.1: 7 builds, newest `embeddium-1.0.15+mc1.21.1.jar` (2025-01-24) (src: Modrinth). No 1.21.1 activity since, so effectively superseded by official Sodium on NeoForge for 1.21.1 (hypothesis; no explicit EOL notice found).
  - "Despite being forked from Sodium, Embeddium is not supported by CaffeineMC" (src: README).
- For a VFX mod: Sodium and Embeddium replace the terrain renderer. Particle and world-render hooks must be tested under both (hypothesis).

## 12. Brief: remaining projects

- **Canary**: an unofficial Lithium fork for **Forge**, LGPL-3.0-only, versions 1.18.2-1.20.4, updated 2024-02-08. **No NeoForge/1.21.1** (src: Modrinth). On NeoForge 1.21.1, use Lithium itself.
- **ScalableLux** (RelativityMC, https://github.com/RelativityMC/ScalableLux, LGPL-3.0-only): a Starlight fork that "Optionally allows for parallel light updates" (src: Modrinth).
  - NeoForge 1.21.1: 5 builds. Release `0.1.0.1+neoforge.1cb1e91` (2025-09-01). Alpha `0.3.0-alpha.0.8` (2026-08-16) (src: Modrinth).
  - Recommended alongside C2ME. Likely redundant or conflicting with Moonrise's own lighting (hypothesis, not stated).
- **Starlight** (PaperMC/Starlight): archived 2024-03-08. "This project will not receive further updates" (src: README). Last 1.20. Its design ties light to chunk objects, which let Paper's chunk system and Folia manage light. License not verified.
- **Noisium** (Steveplays28, LGPL-3.0-only): writes noise-fill block states directly to palette storage, with "full 1:1 parity with vanilla".
  - It **removed** its own biome multithreading in v1.0.2 because C2ME does it better (src: Modrinth).
  - NeoForge 1.21.1: `noisium-neoforge-2.3.0+mc1.21-1.21.1.jar` (2024-08-21). The project is "Unlisted" (last updated 2025-06-24).
- **VMP / Very Many Players** (ishland, MIT, Fabric): area maps for entity tracking, its own chunk-sending mechanism, packet priority. "still in early development and things are expected to break". The threading model is not described (src: Modrinth).
  - Unofficial NeoForge port by Jakobify: `vmp-neoforge-mc1.21.1-0.2.0+beta.7-neoforge.jar` (2026-08-30, alpha).
- **Krypton** (astei, LGPL-3.0-only, Fabric only): Velocity-derived Netty handlers, flush consolidation (src: Modrinth).
  - Unofficial NeoForge 1.21.1 ports: Krypton FNP / "Krypton Reno" (4x, `krypton_fnp-neoforge-1.21.1-0.2.28.1-1.21.1.jar`, 2026-01-15) and KryptonFoxified (TexTrue, 2024-09-16).
- **Nvidium** (MCRcortex, LGPL-3.0, Fabric/Quilt only): an "alternate rendering backing for sodium" that needs NVIDIA Turing+ (GTX 16xx+) mesh shaders. It "will automatically disable itself" elsewhere and when Iris shaders are active. It "may result in minecraft terminating unexpectedly" (src: README/Modrinth).
  - 1.21.1: Fabric only (0.4.1-beta10). **No NeoForge.**
  - Proof that vendor GL extensions (mesh shaders) work inside Minecraft's GL context on NVIDIA.
- **Distant Horizons** (GitLab distant-horizons-team, LGPL-3.0-only): LOD rendering with background LOD generation.
  - 1.21.1: one combined jar `DistantHorizons-3.4.1-1.21.1-fabric-neoforge.jar` (2026-12-09) (src: Modrinth).
  - The Modrinth body says it "uses OpenGL or Vulkan for graphics rendering" and advises lowering "DH's CPU load" in config. Thread architecture **not verified**.
- **Moonrise** (Tuinity/Spottedleaf, https://github.com/Tuinity/Moonrise, GPL-3.0-only). "Effectively all of Moonrise's changes are included in Paper." It replaces the chunk system wholesale and optimizes collisions and entity tracking "without changing Vanilla behaviour" (src: Modrinth/README).
  - NeoForge 1.21.1: `Moonrise-NeoForge-0.1.0-beta.15+2eae1b1.jar` (2025-10-10). The README now lists only 26.3 (current) and 26.1.2 (LTS) as supported, "all other versions are unsupported" (src: README).
  - Incompatible with C2ME and with Async. It auto-disables conflicting Lithium/FerriteCore parts, but this "needs to be manually validated for each ... release" (src: Modrinth).

---

## Lessons for an in-mod compute engine

Recurring failure modes, with evidence:

1. **Touching the world from the wrong thread / chunk access from workers.**
   - Async #205 (workers wait on chunk loads, causing a watchdog hang on NeoForge 1.21.1) and #164 (async spawn blocks the pool on sync chunk/structure loads).
   - Skein's explicit rule "Worker threads never load chunks", with edge-of-loaded-terrain work kept on main.
   - Folia's rule that a region may only touch data it owns.
   - → Workers must never call `Level`/`ChunkSource` APIs that can block or load. Snapshot inputs on the main/render thread and publish results back.
2. **Mutable caches in other mods (mixin-level conflicts).**
   - Async #197 (Lithium EntitySection cache NPE) and #202.
   - Skein requires turning off Lithium-style per-level caches.
   - MCMTFabric is incompatible with Lithium, VMP, Carpet Fixes, C2ME.
   - FerriteCore disabled its own `ThreadingDetector` patch due to rare races.
   - Moonrise must re-validate Lithium/FerriteCore interop per release.
   - → Don't run foreign code (vanilla/mod methods reached via mixins) on your threads. Keep compute kernels pure over your own data.
3. **Other mods' thread-unsafety you can't detect.**
   - Skein: "Mods that keep their own unsynchronised per-level state are the one thing Skein can't detect."
   - DimThreads: "not every author writes their mod thread safe" (AE2 features break).
   - MCMT tells users not to report bugs to other authors.
   - C2ME added UB detectors (`CheckedThreadLocalRandom`).
4. **Lifecycle/ordering bugs and gameplay drift.**
   - Async #200 (discarded entities keep ticking), #160 (despawns), #208 (slime spawning changes).
   - Skein admits intra-tick order and RNG differences, with some reactions "one pass later".
   - Dimension threading makes MSPT equal to the slowest dimension.
   - → Visual-only results tolerate ordering changes. Anything that feeds back into game state (entity positions, block updates, redstone) must stay on the owning thread in vanilla order.
5. **Deadlocks/hangs**: Async #191, #205. MCMT's warning logs. → No blocking waits from workers on main-thread resources. Use bounded queues and timeouts. Have a fallback path.
6. **Data loss / dupes / corruption**: MCMT (one reported world-corruption case, added a force-load option), FallingTree drops lost under Async (#162), universal "backup your worlds" (C2ME, GA2, c2me-ocl). → A VFX engine should never write persistent state from workers.
7. **GPU path fragility**: c2me-ocl lists driver-specific crashes, needs fp64, has no default fallback, and requires Java 25. Nvidium "may result in minecraft terminating unexpectedly" and self-disables off-NVIDIA. GA2 auto-disables OpenCL if unsupported. → Probe capabilities at startup. Always keep a CPU fallback. Make the GPU path opt-out.

What proved stable:

- **Lithium's no-threading approach**: pure algorithmic mixins, vanilla parity, per-feature kill switches, broadly compatible, official NeoForge 1.21.1 releases through 2026.
- **C2ME's narrow scope**: only the chunk pipeline (gen/IO/load/light), with UB detection, LTS backports for 1.21.1. It still conflicts with anything that replaces the chunk system (Moonrise).
- **Moonrise/Paper**: replace a subsystem wholesale with an owned design instead of sprinkling locks. The cost is incompatibility with other mods doing the same (C2ME, Async).
- **Folia**: strict region ownership works, but only because every consumer (plugin) is rewritten against schedulers. Mods are not, which is why nothing equivalent exists on NeoForge.
- **Skein's patterns** (no code reuse, all rights reserved): barriers before downstream phases, adaptive per-phase fallback to vanilla, quarantine of types that throw, optional hooks that degrade per-feature.
- **Distant Horizons / Sodium**: heavy background work on the client, decoupled from tick logic, feeding the renderer (details not verified here).

Implication for a VFX compute subsystem (hypothesis, design advice):
- Own the data (particle/effect state in your own arrays/buffers).
- Snapshot world inputs on the owning thread.
- Run pure kernels on a dedicated pool (or GPU).
- Hand results back via double-buffering or a queue consumed on the render thread.
- Never call `Level` from workers. Never touch other mods' state.
- Kill switch and CPU fallback per feature.

---

## GPU compute and SIMD from Java on Minecraft 1.21.1's stack

- **LWJGL version shipped with 1.21.1: 3.3.3.**
  - Mojang's 1.21.1 version JSON (https://piston-meta.mojang.com/v1/packages/0614beae96a61922fc396c3f51a5f9b46895ba6c/1.21.1.json) lists `org.lwjgl:*:3.3.3` modules: `lwjgl`, `lwjgl-glfw`, `lwjgl-jemalloc`, `lwjgl-openal`, `lwjgl-opengl`, `lwjgl-stb`, `lwjgl-tinyfd`, `lwjgl-freetype`. Each has natives for linux, macos(-arm64), windows(-x86/-arm64).
  - `javaVersion.majorVersion` = 21 (src: Mojang version JSON).
- **No OpenCL or Vulkan bindings are shipped.** The manifest has no `lwjgl-opencl` or `lwjgl-vulkan` entry (src: same JSON).
  - They are separate Maven artifacts (`org.lwjgl:lwjgl-vulkan` depends on `org.lwjgl:lwjgl`) (src: Maven Central page).
  - LWJGL's OpenCL class "loads the OpenCL library (usually via the ICD loader)", i.e. the system driver (src: LWJGL javadoc for `org.lwjgl.opencl`).
  - A mod wanting OpenCL/Vulkan must bundle the matching 3.3.3 binding jars (jar-in-jar). For OpenCL no extra natives are needed beyond the system ICD (hypothesis based on the javadoc). For Vulkan, a system loader is needed; MoltenVK on macOS (not verified).
  - It must also coexist with other mods bundling different LWJGL module versions (hypothesis).
- **OpenGL context**:
  - Since snapshot 21w10a (1.17), "The game now runs using OpenGL 3.2 core profile" (src: minecraft.net 21w10a article).
  - GLFW's version hints "are not hard constraints"; creation only fails if the version is lower than requested (src: GLFW window docs). In practice Windows/Linux drivers return their highest core version (often 4.6) (hypothesis, common driver behavior; supported by Sodium officially targeting GL 4.5 and Nvidium using NV mesh shaders inside Minecraft's context).
  - Compute shaders are "Core since version 4.3" (`ARB_compute_shader`) (src: OpenGL wiki). So GL 4.3 compute is usable on most Windows/Linux GPUs, but **must be runtime-checked** (`GL.getCapabilities().OpenGL43` or `ARB_compute_shader`).
  - **macOS**: Apple restricts desktop OpenGL "to 4.1 at most", so compute shaders are unavailable (src: Unity OpenGL Core docs). A CPU fallback is mandatory there.
  - Sharing GL state with the renderer: run dispatches on the render thread and restore bound state. Sodium and Iris change pipeline state, so test with both (hypothesis).
- **Java Vector API on JDK 21**:
  - Incubator module `jdk.incubator.vector`; JEP 448 was the "Sixth Incubator" in JDK 21 (src: JEP 460 history; inside.java JEP 448 announcement).
  - It "will incubate over multiple releases until the necessary features of Project Valhalla" become available as preview (src: JEP 460).
  - Using it needs `--add-modules jdk.incubator.vector` at launch (standard incubator rule; the flag is **not quoted** from the fetched pages). That is a JVM argument end users would have to add, so it is impractical as a hard dependency for a distributed mod (hypothesis). Use it only behind a reflective availability check, with a scalar fallback.
  - Note: the newest C2ME-OpenCL and Async lines require Java 25 (src: Modrinth). Minecraft 1.21.1 ships with and targets Java 21.

## Not verified / gaps

- Last-commit dates for all GitHub repos (API blocked; page columns blank).
- Exact LICENSE file texts except Skein; the C2ME license discrepancy (LGPL-3.0-only on Modrinth vs MIT on the NeoForge repo sidebar); GA2 license (PolyForm Shield vs GPLv3 statement); Starlight's license.
- Skein binary distribution channel. Generator Accelerator 2's current 1.21.1 NeoForge file name.
- Sodium's and Distant Horizons' internal threading models. How c2me-ocl binds OpenCL.
- AsyncParticles' 1.21.1 NeoForge availability (potentially relevant to VFX).
