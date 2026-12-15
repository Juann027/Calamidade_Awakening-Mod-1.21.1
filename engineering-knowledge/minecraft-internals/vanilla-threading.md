# Vanilla threading map: Minecraft Java Edition 1.21.1 + NeoForge 21.1.x

Purpose: show which thread runs each subsystem, which data that thread owns, and what is already parallel. Every claim has a source, or is marked **(not verified — from general knowledge)**.

Research date: 2026-12-15. Sources are public web pages only.

## How to read the sources

- **Javadoc mirror.** `nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/` is a NeoForge-mapped javadoc mirror. Its page title says the build is **"neoforge 1.21.0-21.0.30-beta"**, so it is 1.21.0, not 1.21.1. 1.21.1 was a small hotfix release. I assume the class layout is the same, but I did not verify that (not verified — from general knowledge). The mirror gives **signatures only**. It shows which fields and executors exist, not method bodies.
- **"(not verified)" items.** Method bodies, call order inside a method and exact thread names come from general knowledge of the decompiled code wherever no page states them. Re-check those items against the NeoForge 21.1.x decompiled sources (`gradlew` / NeoForm) before an audit relies on them.

---

## 0. Core primitives

| Primitive | What it is | Source |
|---|---|---|
| `BlockableEventLoop` / `ReentrantBlockableEventLoop` | A thread that owns a task queue. Other threads submit `Runnable`s, and the owner drains them. | `MinecraftServer extends ReentrantBlockableEventLoop<TickTask>` and `Minecraft extends ReentrantBlockableEventLoop<Runnable>` (javadoc: [MinecraftServer](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/MinecraftServer.html), [Minecraft](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/client/Minecraft.html)). `SoundEngineExecutor extends BlockableEventLoop<Runnable>` with a `private Thread thread` field ([javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/client/sounds/SoundEngineExecutor.html)). |
| `ProcessorMailbox<T>` | Runs its tasks **one at a time, in order**, on a backing executor. This is how vanilla gets a "logical thread" without owning a real thread. | Used by `ThreadedLevelLightEngine.taskMailbox`, `IOWorker.mailbox` and `SectionRenderDispatcher.mailbox` (javadoc links in the sections below). The one-at-a-time behaviour is (not verified — from general knowledge). |
| `Util.backgroundExecutor()` | Shared worker pool. Thread names are **`Worker-Main-N`**. | A Paper patch quotes the vanilla lines it removes: `BACKGROUND_EXECUTOR = makeExecutor("Main")`, `int i = Mth.clamp(Runtime.getRuntime().availableProcessors() - 1, 1, getMaxThreads());`, `new ForkJoinPool(i, ...)`, `"Worker-" + name + "-" + atomicInteger.getAndIncrement()` ([Paper patch mirror](https://ayakael.net/mirrors/papermc/src/commit/86e20be366a0f834f58026e6b0cc8b929f1b038a/patches/server/Improve-Server-Thread-Pool-and-Thread-Priorities.patch)). |
| `Util.ioPool()` | IO pool. Thread names are **`IO-Worker-N`**. | `IO_POOL = makeIoExecutor("IO-Worker-", false)` and `DOWNLOAD_POOL = makeIoExecutor("Download-", true)` appear in the context lines of a Paper commit from about Nov 2024, which is 1.21.3-era ([Paper commit #11681](https://ayakael.net/mirrors/papermc/commit/4a5ff5039c97dce6c77b063febf3cf286aa74306)). The 1.21.0 javadoc lists `IO_POOL`, `makeIoExecutor(String, boolean)`, `ioPool()` and `nonCriticalIoPool()` ([Util javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/Util.html)). I believe it is an unbounded cached pool (not verified — from general knowledge). |

### Verified: `Util.backgroundExecutor` sizing in 1.21.x

- **Formula.** `clamp(availableProcessors() - 1, 1, getMaxThreads())`, which equals **`max(1, min(cores − 1, 255))`** by default.
  - The clamp expression comes from the vanilla lines quoted in the Paper patch above.
  - The 1.21.x constant table lists `private static final int DEFAULT_MAX_THREADS 255` and `MAX_THREADS_SYSTEM_PROPERTY "max.bg.threads"` ([constant-values](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/constant-values.html)).
- **History of the cap.** The 21w38a changelog (the 1.18 cycle) says: "Various background tasks including worldgen are executed on a background thread pool… Its size equals the amount of available CPU threads minus one, but there was an upper limit of 7… Now this upper limit is 255", and the limit "can be overridden by max.bg.threads Java system property" ([minecraft.net 21w38a](https://minecraft.net/article/minecraft-snapshot-21w38a)).
- **"Cores" means logical processors.** `availableProcessors()` returns "not physical processor count and not physical core count, but 'logical' processor count" ([minecraft-thread-pool-agent README](https://github.com/saharNooby/minecraft-thread-pool-agent)). That README describes the older `clamp(n-1, 1, 7)` formula, which matches the pre-21w38a cap.
- **Pool type.** In 1.21.0/1.21.1 the field is typed as a plain `ExecutorService` backed by `ForkJoinPool` (javadoc + the Paper-quoted vanilla code). Later versions (around 1.21.2+) wrap it in `TracingExecutor`, as the Paper commit shows. That wrapper does not apply to 1.21.1.
- **Old thread name.** Before 20w06a the threads were named `Server-Worker-X`. That was renamed because "the same executor also runs rendering tasks" ([MC-168540](https://bugs-legacy.mojang.com/browse/MC-168540)). This also confirms that client chunk rendering shares this pool.

---

## 1. Server tick loop

- **Thread: `Server thread`.** "The logical server always runs in a thread named the `Server Thread`" ([Forge docs 1.21.x, Sides](https://docs.minecraftforge.net/en/1.21.x/concepts/sides/)). spark's docs call "Server thread" the thread "we are usually most interested in" ([spark: Using the viewer](https://spark.lucko.me/docs/Using-the-viewer)).
- **Structure.** `MinecraftServer` has `runServer()`, `tickServer(BooleanSupplier)`, `tickChildren(BooleanSupplier)`, `getAllLevels()`, `waitUntilNextTick()`, `haveTime()`, `managedBlock(BooleanSupplier)` and the fields `serverThread` and `ticksUntilAutosave` ([javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/MinecraftServer.html)).
- **Budget.** The game targets 20 TPS, so 50 ms per tick: "ticks cannot execute in parallel" and a long tick delays the next one ([spark: The tick loop](https://spark.lucko.me/docs/guides/The-tick-loop)). `SharedConstants.MILLIS_PER_TICK = 50` and `TICKS_PER_SECOND = 20` ([constant-values](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/constant-values.html)).
- **Order of one tick** ([Minecraft Wiki: Tick](https://minecraft.wiki/w/Tick)):
  1. Tick and load functions run.
  2. Time is sent to players every 20 ticks.
  3. Each dimension is ticked in turn: **"Overworld, Nether, End, then custom dimensions"**.
  4. Queued packets are sent, then player info.
  5. **"autosave every 6,000 ticks"**.
  6. Pending tasks run.
- **Already parallel?** No. All dimensions tick one after another on the one thread.
- **Owned data.** Every `ServerLevel`, all entities, all block entities, the scoreboard, game rules, the player list and the command dispatcher.

## 2. Per-dimension `ServerLevel.tick` and its phases

- **Methods** ([ServerLevel javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/level/ServerLevel.html)): `tick(BooleanSupplier)`, `tickChunk(LevelChunk,int)`, `tickPrecipitation`, `tickBlock`, `tickFluid`, `tickNonPassenger`, `tickPassenger`, `runBlockEvents`, `tickCustomSpawners`.
- **Fields:** `LevelTicks<Block> blockTicks`, `LevelTicks<Fluid> fluidTicks`, `ObjectLinkedOpenHashSet<BlockEventData> blockEvents` and `EntityTickList entityTickList`.
- **Phase order inside one dimension** ([Minecraft Wiki: Tick](https://minecraft.wiki/w/Tick)):
  1. World border, weather, daylight.
  2. Sleeping, scheduled commands, **scheduled block and fluid ticks**.
  3. Raids, chunk load levels.
  4. **"For all chunks in random order": mob spawning, ice/snow, random ticks.**
  5. Block changes sent, POI, chunk unload.
  6. **Block events**, the Ender Dragon fight, non-passenger entities (with their passengers).
  7. **Block entities**, game events.
- **Older but consistent breakdown:** [TechMCDocs: GameTick](https://techmcdocs.github.io/pages/GameTick). It notes the chunk-manager tick moved to "just before block events since 1.17.1".
- **Thread.** All phases run on `Server thread`. Nothing inside a level tick is handed to another thread in vanilla (not verified — from general knowledge; no page claims otherwise, and spark lists mob AI, pathfinding and redstone as main-tick work: [spark](https://spark.lucko.me/docs/guides/The-tick-loop)).

## 3. Client thread = Render thread

- **Thread: `Render thread`.** "The logical client runs in the `Render Thread`", and other threads often handle audio and chunk render batching ([Forge docs 1.21.x](https://docs.minecraftforge.net/en/1.21.x/concepts/sides/)). The NeoForge 1.21.1 docs also say client code "runs it in a separate thread called the Render Thread" ([NeoForge 1.21.1 Sides](https://docs.neoforged.net/docs/1.21.1/concepts/sides)).
- **Tick and render share one thread.** `Minecraft` has `run()`, `runTick(boolean)`, `tick()` and a single `gameThread` field ([javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/client/Minecraft.html)). `runTick` runs 0..n client ticks (`tick()`) and then renders a frame, all on that thread (not verified — from general knowledge, loop body not shown). A crash report from 1.21.1 names the crashing thread "Render thread" ([mclo.gs sample](https://mclo.gs/QyzjCfb)).
- **Owned data.** `ClientLevel`, client entities, `ParticleEngine` (`public final ParticleEngine particleEngine`), `LevelRenderer`, the GL context, input and the GUI ([Minecraft javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/client/Minecraft.html)). OpenGL calls must stay on this thread (not verified — from general knowledge).

## 4. Integrated server (singleplayer)

- **Separate thread in the same process.** `Minecraft` holds `@Nullable private IntegratedServer singleplayerServer` ([javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/client/Minecraft.html)). The logical server "always" runs in `Server Thread` ([Forge docs](https://docs.minecraftforge.net/en/1.21.x/concepts/sides/)). So singleplayer has two main threads, `Render thread` and `Server thread`, in one JVM.
- **Static fields are shared.** Both sides can see the same static fields: "both threads writing to and reading from static fields will cause all sorts of race conditions" ([Forge docs](https://docs.minecraftforge.net/en/1.21.x/concepts/sides/)). NeoForge: "working with static fields and accessing them from both logical sides… there's usually no indication that something is wrong" ([NeoForge 1.21.1 Sides](https://docs.neoforged.net/docs/1.21.1/concepts/sides)).
- **Shared CPU and pools.** Both threads compete for the same cores, the same `Worker-Main` pool and the same heap/GC (not verified — from general knowledge). One data point: MCMT's README reports that singleplayer TPS fell 20–50% with its threading enabled ([JMT-MCMT](https://github.com/jediminer543/JMT-MCMT)).

## 5. Entity ticking (`EntityTickList`)

- **Thread:** `Server thread`, during the entity phase of each `ServerLevel` tick ([Wiki: Tick](https://minecraft.wiki/w/Tick)).
- **Iteration rules.** `EntityTickList` is called `EntityList` in Yarn mappings. It is "A storage of entities that supports modification during iteration".
  - Entities added during iteration are not visited in that pass.
  - `forEach` throws `UnsupportedOperationException` "if this is called before an iteration has finished, such as within the `action` or from another thread" ([Yarn 1.21 javadoc](https://maven.fabricmc.net/docs/yarn-1.21+build.9/net/minecraft/world/EntityList.html)).
  - This guard is a **hard single-thread assumption**.
- **Order.** Non-passenger entities are ticked, and each one ticks its passengers ([Wiki: Tick](https://minecraft.wiki/w/Tick)). The map is ordered by entity id (`Int2ObjectMap`), so the order is effectively insertion/id order (not verified — from general knowledge).
- **Already parallel?** No.
- **Data touched.** Each entity reads and writes the world: blocks, other entities via AABB queries, the entity section storage, the scoreboard, loot and the random source.

## 6. Mob AI (Goals / Brain) and pathfinding

- **Thread:** `Server thread`, inside `Mob.tick` → `serverAiStep` (not verified — from general knowledge, call chain). spark lists "processing mob AI, pathfinding" as tick work ([spark](https://spark.lucko.me/docs/guides/The-tick-loop)).
- **Pathfinding runs on the main thread.** "Minecraft works out mob paths on the same thread that runs everything else" ([PathWeaver mod page](https://modrinth.com/mod/pathweaver)).
  - Moving it off-thread changes behaviour. Villager routes arrive one tick late, and searches see the world "as it was a tick or two earlier".
  - Off-thread pathfinding can also run other mods' pathfinding code on workers, which is unsafe.
- **Data.** `PathNavigation` and `PathFinder` read block states, fluid states and collision shapes through a chunk cache. Brain memories and the POI manager are mutable and shared per level (not verified — from general knowledge).

## 7. Block entities

- **Thread:** `Server thread`, in their own phase after entities ([Wiki: Tick](https://minecraft.wiki/w/Tick)).
- **Already parallel?** No. MCMT treats "tile entities" as a separate target to parallelise ([JMT-MCMT](https://github.com/jediminer543/JMT-MCMT)).
- **Risk.** Hoppers, pistons and modded machines read and write neighbouring blocks and inventories. Inventory transfers are not atomic (not verified — from general knowledge).

## 8. Scheduled ticks (`LevelTicks`) and random ticks

- **Scheduled ticks.** `blockTicks` and `fluidTicks` are `LevelTicks` fields on `ServerLevel` ([javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/level/ServerLevel.html)). They run early in the level tick, with a limit of "65,536 scheduled ticks per game tick" ([Wiki: Tick](https://minecraft.wiki/w/Tick)). Order is by trigger tick, then priority, then scheduling order (not verified — from general knowledge).
- **Random ticks.** `random_tick_speed` (default 3) blocks are picked per 16³ section during the chunk phase, and chunks are processed "in random order" ([Wiki: Tick](https://minecraft.wiki/w/Tick)).
- **Thread:** `Server thread` for both.
- **Parallel?** No. The Async mod offers "async random ticks" only as an experimental option ([Async on Modrinth](https://modrinth.com/mod/async)).

## 9. Redstone

- **Thread and timing.** Redstone runs on `Server thread`. It is driven by neighbour/shape updates during whatever phase changes a block, by scheduled ticks (repeaters, comparators, observers) and by block events (pistons) ([Wiki: Tick](https://minecraft.wiki/w/Tick) for the phases; [spark](https://spark.lucko.me/docs/guides/The-tick-loop) lists "Processing redstone updates"). The "redstone tick" is a Bedrock concept; in Java it is only a community term ([Wiki: Tick](https://minecraft.wiki/w/Tick)).
- **1.21.1 behaviour (vanilla, no experiment).** The order in which wire emits updates depends on position and orientation.
  - Mojang's 24w33a post says the experiment exists to stop "hidden state (like location-based hashes!) determining the order" ([minecraft.net 24w33a](https://www.minecraft.net/article/minecraft-snapshot-24w33a)).
  - Contraptions therefore rely on a deterministic, single-threaded update order. Any reordering, including parallel execution, can change what a circuit outputs.
- **1.21.2+ experiment (NOT in 1.21.1).** "Redstone Experiments" was added in **24w33a for 1.21.2** as an opt-in data pack ([Wiki: Redstone Experiments](https://minecraft.wiki/w/Redstone_Experiments)). It changes three things:
  - Wire updates only blocks that can receive power from it.
  - Updates spread by distance from the power source.
  - When the order cannot be determined, it is picked at random once for the whole line ([minecraft.net 24w33a](https://www.minecraft.net/article/minecraft-snapshot-24w33a)).
- **Already parallel?** No, in neither version.

## 10. Fluids

- **Thread:** `Server thread`, through `fluidTicks` (scheduled) and `tickFluid` ([ServerLevel javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/level/ServerLevel.html); [Wiki: Tick](https://minecraft.wiki/w/Tick)).
- **Parallel?** No. Fluid spread writes neighbouring blocks and schedules new ticks there.

## 11. Physics and collision (`Entity.move`, VoxelShapes)

- **Thread:** `Server thread` for server entities, as part of each entity's tick. The client predicts the local player and moves client entities on `Render thread` (not verified — from general knowledge).
- **Data.** Collision gathers block `VoxelShape`s from the level and entity AABBs. It reads chunk sections and the entity section storage.
- **Parallel?** No. Moonrise rewrites "Entity movement/collisions/physics/tracking" for speed, but the page does not say it threads them ([Moonrise on Modrinth](https://modrinth.com/mod/moonrise-opt)).

## 12. Chunk generation (`ChunkMap`, `ChunkGenerator`, status pipeline)

- **Rewritten in 1.21.** "Chunk generation has been reorganized again, where generation logic is moved into separate maps, task, and holder classes." The classes are `ChunkGenerationTask`, `GeneratingChunkMap`, `GenerationChunkHolder` and `net.minecraft.world.level.chunk.status.*`.
  - Steps declare `ChunkDependencies`, "forcing the order of which they execute".
  - "The `WorldGenContext` holds a reference to the main thread box when necessary."
  - "`fillFromNoise` no longer takes in an `Executor`." ([NeoForge 1.21 primer](https://docs.neoforged.net/primer/docs/1.21/))
- **`ChunkMap` (1.21.x).** Declared as `ChunkMap extends ChunkStorage implements ChunkHolder.PlayerProvider, GeneratingChunkMap`, with these fields and methods ([ChunkMap javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/level/ChunkMap.html)):
  - `BlockableEventLoop<Runnable> mainThreadExecutor`
  - `worldgenMailbox` and `mainThreadMailbox` (both `ProcessorHandle<ChunkTaskPriorityQueueSorter.Message<Runnable>>`)
  - `ThreadedLevelLightEngine lightEngine`
  - `ChunkTaskPriorityQueueSorter queueSorter`
  - `WorldGenContext worldGenContext`
  - `applyStep(GenerationChunkHolder, ChunkStep, StaticCache2D<…>)`, `runGenerationTask(ChunkGenerationTask)` and `scheduleOnMainThreadMailbox(…)`
- **Threads.** Generation steps run on **`Worker-Main-N`** ("Various background tasks including worldgen are executed on a background thread pool", [21w38a](https://minecraft.net/article/minecraft-snapshot-21w38a)).
  - Completion and promotion to `FULL` (`LevelChunk`, entities, block entities added to the world) go through `mainThreadExecutor` / `mainThreadMailbox` on `Server thread`. The field types are verified; which step runs where is (not verified — from general knowledge).
- **Parallel granularity.** Generation runs **in parallel across different chunks**, not inside one chunk in 1.21.x.
  - The 1.20.6 javadoc shows `fillFromNoise(Executor, Blender, RandomState, StructureManager, ChunkAccess)` and `createBiomes(Executor, …)` ([1.20.6 javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.20.6-neoforge/net/minecraft/world/level/levelgen/NoiseBasedChunkGenerator.html)).
  - The 1.21.x versions take **no Executor** ([1.21.x javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/world/level/levelgen/NoiseBasedChunkGenerator.html)).
  - **Correction to the brief:** "noise fill parallel per chunk" means one task per chunk. Sections inside a chunk are not filled in parallel. Even pre-1.21, the executor was used for a single async hop per chunk (not verified — from general knowledge).
- **Statuses** (Wiki naming): empty → structure_starts → structure_references → biomes → terrain (noise, surface, carvers) → features → initialize_light → light → spawn → full. At full, "deferred block updates" are executed ([Wiki: World generation](https://minecraft.wiki/w/World_generation)).
  - Features write into neighbouring chunks through a `WorldGenRegion`. That is why steps have dependency radii and cannot run fully independently (not verified — from general knowledge).
- **1.21 release notes.** "performance improvements to chunk loading that were introduced in 24w19a". Already generated chunks no longer load their neighbours unnecessarily ([minecraft.net 1.21](https://minecraft.net/en-us/article/minecraft-java-edition-1-21)).

## 13. Chunk loading, unloading and IO (`IOWorker`, `RegionFile`)

- **`IOWorker`.** Has `ProcessorMailbox<StrictQueue.IntRunnable> mailbox`, `RegionFileStorage storage`, `Map<ChunkPos, PendingStore> pendingWrites`, `store(ChunkPos, CompoundTag)` → `CompletableFuture`, `loadAsync(ChunkPos)`, `synchronize(boolean)` and `close()` ([IOWorker javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/world/level/chunk/storage/IOWorker.html)).
- **Threads.** Region-file reads and writes run on **`IO-Worker-N`** (`Util.ioPool()`, see §0). Because of the mailbox, one `IOWorker` touches its region files one task at a time (not verified — from general knowledge).
- **Who does what.** The `Server thread` serialises chunk NBT, which touches live world state. Deserialisation into a `ProtoChunk`/`LevelChunk` runs on workers or main depending on the step. Unloading is processed in `ChunkMap.processUnloads(BooleanSupplier)` on the main thread ([ChunkMap javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/level/ChunkMap.html); thread placement not verified — from general knowledge).
- **Error reporting (1.21).** `MinecraftServer` implements `ChunkIOErrorReporter` ([NeoForge 1.21 primer](https://docs.neoforged.net/primer/docs/1.21/)), and failed loads and saves write reports ([minecraft.net 1.21](https://minecraft.net/en-us/article/minecraft-java-edition-1-21)).
- **Load levels and tickets** (main-thread bookkeeping): levels 22–44, with only 22–33 relevant to loading ([Wiki: Chunk](https://minecraft.wiki/w/Chunk)).

## 14. Lighting engine (`ThreadedLevelLightEngine`)

- **Fields and methods.** Constructor `(LightChunkGetter, ChunkMap, boolean, ProcessorMailbox<Runnable> taskMailbox, ProcessorHandle<ChunkTaskPriorityQueueSorter.Message<Runnable>> sorterMailbox)`. Fields include `lightTasks`, `AtomicBoolean scheduled` and `taskPerBatch`. Methods include `runUpdate()`, `tryScheduleUpdate()`, `lightChunk`, `initializeLight` and `waitForPendingTasks` ([javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/level/ThreadedLevelLightEngine.html)).
- **Thread.** There is **no dedicated OS "lighting thread"** in 1.21.1 vanilla. Light work runs through a `ProcessorMailbox` (named "light" in code) on the `Worker-Main` pool, so it appears as `Worker-Main-N` in profilers. The mailbox makes it serial per level: one light batch at a time, never parallel with itself (not verified — from general knowledge; the mailbox type is verified).
- **Who submits.** The main thread queues block-change light updates (`lightTasks`). Generation steps call `initializeLight`/`lightChunk`.
- **Starlight design note.** "light sections are tied directly to ChunkAccess objects", which lets light and generation run in parallel ([Starlight README](https://github.com/Tuinity/Starlight)). Starlight continues inside Moonrise, which lists 1.21–1.21.1 among its supported versions ([Moonrise](https://modrinth.com/mod/moonrise-opt)).

## 15. Networking (Netty and packet handling)

- **Netty threads.** Server event loops are named **`Netty Server IO #N`** (NIO) or **`Netty Epoll Server IO #N`** (Linux epoll). A real 1.19 log shows `Netty Epoll Server IO #1` ([MC-252683](https://bugs-legacy.mojang.com/browse/MC-252683)). The NIO and client names (`Netty Client IO #N`, `Netty Epoll Client IO #N`, `Netty Local Client IO #N` / `Netty Local Server IO #N` for singleplayer) are (not verified — from general knowledge).
- **Decode, then hop to the main thread.** Netty threads decode packets. Game-touching handlers call `PacketUtils.ensureRunningOnSameThread(Packet, PacketListener, BlockableEventLoop | ServerLevel) throws RunningOnDifferentThreadException` ([PacketUtils javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/network/protocol/PacketUtils.html)). If the call is not on the owning thread, it submits the handler to that event loop and throws, which aborts the Netty-side call (not verified — from general knowledge; the javadoc has signatures only).
- **Fabric wiki confirmation.** "Packets always begin execution on the network thread" and "accesses to most Minecraft things are not thread-safe". It advises reading values on the network thread, then using the main-thread task queue ([Fabric wiki: modding tips](https://wiki.fabricmc.net/_export/raw/tutorial:modding_tips); [Fabric wiki: networking](https://wiki.fabricmc.net/tutorial:networking)).
- **NeoForge 21.1 custom payloads.** "The handling method of the payload is, by default, invoked on the main thread". `HandlerThread#NETWORK` via `PayloadRegistrar.executesOn` moves handling to the network thread, and then "you can use `enqueueWork` to submit a task to the main thread" ([NeoForge 1.21.1 payload docs](https://docs.neoforged.net/docs/1.21.1/networking/payload)).
- **Already parallel?** IO and decode are parallel across connections. Game effects are serialised on `Server thread` / `Render thread`.

## 16. World saving

- **Autosave cadence.** Every 6,000 ticks, at the end of the server tick ([Wiki: Tick](https://minecraft.wiki/w/Tick)). Field `ticksUntilAutosave`; methods `saveEverything` and `saveAllChunks` ([MinecraftServer javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/MinecraftServer.html)). Per-level `ServerLevel.save(ProgressListener, boolean, boolean)` and `ChunkMap.saveAllChunks(boolean)` ([javadocs](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/level/ChunkMap.html)).
- **Threads.** NBT serialisation runs on `Server thread`, because it must snapshot live data. File writes go to `IO-Worker-N` through `IOWorker.store`. A full or flush save waits on `IOWorker.synchronize` (not verified — from general knowledge).

## 17. Dimensions

- **Vanilla.** Dimensions are ticked sequentially in a fixed order (Overworld, Nether, End, then custom) on one thread ([Wiki: Tick](https://minecraft.wiki/w/Tick)).
- **Dimensional Threading changes this.** It "optimizes the processing of multiple Dimensions, by assigning them independent threads". It keeps them in step by setting "the overall MSPT to the slowest individual dimension".
  - It warns that "compatibility cannot be guaranteed, since not every author writes their mod threadsafe" ([DimensionalThreading README](https://www.github.com/ynf-mc/DimensionalThreading)).
  - The original is Fabric-only for 1.16–1.19.2 ([Modrinth dimthread](https://modrinth.com/mod/dimthread)).
- **Shared state across dimensions.** Even per-level threading leaves the server-global state shared: player list, scoreboard, `MinecraftServer` task queue, portals/teleport, commands, command storage and mod static fields (not verified — from general knowledge). Folia shows that this is the hard part: a "global region" owns game rules, weather, world border and console commands, and teleportation needs special multi-step handling ([Folia overview](https://docs.papermc.io/folia/reference/overview)).

## 18. Client chunk section rebuild (`SectionRenderDispatcher`)

- **Fields and methods.** Constructor `(ClientLevel, LevelRenderer, Executor, RenderBuffers, BlockRenderDispatcher, BlockEntityRenderDispatcher)`. Fields: `Executor executor`, `ProcessorMailbox<Runnable> mailbox`, `SectionBufferBuilderPool bufferPool`, `toBatchHighPriority` / `toBatchLowPriority` queues and `Queue<Runnable> toUpload`. Methods: `schedule(CompileTask)`, `uploadAllPendingUploads()`, `rebuildSectionSync(...)` ([javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/client/renderer/chunk/SectionRenderDispatcher.html)).
- **Threads.**
  - Mesh building (`RebuildTask`, `ResortTransparencyTask`) runs on the shared background pool, `Worker-Main-N`. MC-168540 confirms the background executor "also runs rendering tasks" ([MC-168540](https://bugs-legacy.mojang.com/browse/MC-168540)).
  - Parallelism is bounded by the buffer pool size.
  - GPU upload (`toUpload` → `uploadAllPendingUploads`) runs on **`Render thread`**.
  - `rebuildSectionSync` builds on the render thread when a section is needed right away.
  - These placements are (not verified — from general knowledge; the field and method types are verified).
- **Already parallel?** Yes. This is one of the few really parallel parts of vanilla.

## 19. Particles

- **Thread:** `Render thread`. `ParticleEngine` is a field of `Minecraft`, ticked in the client tick and rendered in the frame (not verified — from general knowledge; field verified in the [Minecraft javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/client/Minecraft.html)).
- **Parallel?** No.

## 20. Sound engine

- **Own thread.** `SoundEngineExecutor extends BlockableEventLoop<Runnable>` with its own `private Thread thread`, `createThread()`, `run()` and `flush()` ([javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/client/sounds/SoundEngineExecutor.html)). Forge docs: audio often runs on other threads ([Forge Sides](https://docs.minecraftforge.net/en/1.21.x/concepts/sides/)). The thread name `Sound engine` is (not verified — from general knowledge).
- **What runs where.** OpenAL channel calls run on that thread. `SoundManager`/`SoundEngine` decisions (which sound plays, where) are made on `Render thread` (not verified — from general knowledge). Streaming decode uses the background/IO pools (not verified).

## 21. Resource reload

- **Prepare in parallel, apply on the main thread.** Reloaders get a *prepare* executor and an *apply* executor. Prepare work uses `supplyAsync(..., prepareExecutor)`. A `Synchronizer` holds the apply stage until "all reloaders have finished the prepare stage" ([Yarn 1.19.2 ResourceReloader javadoc](https://maven.fabricmc.net/docs/yarn-1.19.2+build.17/net/minecraft/resource/ResourceReloader.html)).
- **Which executors.** On the client the prepare executor is the worker pool, "a pool consisting of multiple threads; this is where the concurrency happens". Apply is the `Minecraft` instance, meaning the render thread ([quat1024 gist](https://gist.github.com/quat1024/2645637708b9577a57671df0eab953e2)). The thread-pool-agent README: "Main thread pool is used to reload resource managers" ([README](https://github.com/saharNooby/minecraft-thread-pool-agent)).
- **Server side.** Datapack reload applies on `Server thread` (not verified — from general knowledge).
- **Already parallel?** Yes, for the prepare stage.

## 22. NeoForge event bus and mod loading

- **Game-bus events.** These fire synchronously on the thread that posts them. That is usually `Server thread` or `Render thread`, but for some events it is a worker (for example chunk-load/data events posted during async loading — not verified, check each event).
  - NeoForge docs: main bus events "always run on the same thread" ([NeoForge 1.21.1 Events](https://docs.neoforged.net/docs/1.21.1/concepts/events)).
- **Mod-bus lifecycle events.** "Many of them are fired in parallel by subclassing `ParallelDispatchEvent`." To run on the main thread, "enqueue them using `#enqueueWork(Runnable runnable)`". "Priorities are ignored for events that are fired in parallel." `InterModComms` methods "are thread-safe to call" ([NeoForge 1.21.1 Events](https://docs.neoforged.net/docs/1.21.1/concepts/events)).
- **Bus thread-safety.** I found **no source** for "posting is thread-safe but listeners are not". The `neoforged/Bus` docs I could reach say nothing about concurrency. Treat it as (not verified — from general knowledge): the bus's listener lists are built to allow concurrent `post`, but every listener's own code is only as thread-safe as its author made it. A listener that touches a `Level` from a worker thread is a bug.

---

## Summary table

| Subsystem | Thread(s) in 1.21.1 | Already parallel? | Data ownership | Main risk if parallelised | Source |
|---|---|---|---|---|---|
| Server tick loop | `Server thread` | No | All levels, players, scoreboard, task queue | Global state races; tick-order changes | [Forge Sides](https://docs.minecraftforge.net/en/1.21.x/concepts/sides/), [spark](https://spark.lucko.me/docs/guides/The-tick-loop), [Wiki Tick](https://minecraft.wiki/w/Tick) |
| Dimensions | `Server thread`, in sequence (OW→Nether→End→custom) | No (DimThread mod: yes) | Each `ServerLevel`, plus shared server-global state | Portals/teleports, scoreboard, statics, mod globals | [Wiki Tick](https://minecraft.wiki/w/Tick), [DimThread](https://www.github.com/ynf-mc/DimensionalThreading) |
| Client tick + render | `Render thread` (one thread) | No | `ClientLevel`, GL context, particles, GUI | GL off-thread is illegal; client world races | [Forge Sides](https://docs.minecraftforge.net/en/1.21.x/concepts/sides/), [Minecraft javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/client/Minecraft.html) |
| Integrated server | Its own `Server thread` in the client JVM | Separate from render, shares CPU | Same as dedicated | Static-field races between sides | [Forge Sides](https://docs.minecraftforge.net/en/1.21.x/concepts/sides/), [NeoForge Sides](https://docs.neoforged.net/docs/1.21.1/concepts/sides) |
| Entity ticking | `Server thread` | No | `EntityTickList`, section storage | `forEach` throws from another thread; entity–entity races; nondeterminism | [Yarn EntityList](https://maven.fabricmc.net/docs/yarn-1.21+build.9/net/minecraft/world/EntityList.html) |
| Mob AI / Brain | `Server thread` | No | Goals, brain memories, POI | Shared POI/village state, RNG, targets | [spark](https://spark.lucko.me/docs/guides/The-tick-loop) |
| Pathfinding | `Server thread` | No | Read-only world view (chunk cache) | Stale snapshots, one-tick lag, unsafe mod code | [PathWeaver](https://modrinth.com/mod/pathweaver) |
| Block entities | `Server thread` | No | BE list, inventories, neighbour blocks | Hopper/pipe transfer races, dupes | [Wiki Tick](https://minecraft.wiki/w/Tick), [MCMT](https://github.com/jediminer543/JMT-MCMT) |
| Scheduled ticks | `Server thread` | No | `LevelTicks<Block/Fluid>` | Order changes break redstone/fluids | [ServerLevel javadoc](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/level/ServerLevel.html), [Wiki Tick](https://minecraft.wiki/w/Tick) |
| Random ticks | `Server thread` | No (Async mod: experimental) | Chunk sections | Writes to neighbouring chunks (growth, spread) | [Wiki Tick](https://minecraft.wiki/w/Tick), [Async](https://modrinth.com/mod/async) |
| Redstone | `Server thread` | No | Block states plus update queue | Update order is position-dependent, so any reordering changes outputs | [24w33a](https://www.minecraft.net/article/minecraft-snapshot-24w33a), [Wiki](https://minecraft.wiki/w/Redstone_Experiments) |
| Fluids | `Server thread` | No | `fluidTicks`, block states | Spread into other regions/chunks | [Wiki Tick](https://minecraft.wiki/w/Tick) |
| Physics/collision | `Server thread` (server), `Render thread` (client) | No | Entity positions, VoxelShape queries | Reading half-updated blocks/entities | (not verified); [Moonrise](https://modrinth.com/mod/moonrise-opt) |
| Chunk generation | `Worker-Main-N`; FULL promotion on `Server thread` | **Yes, across chunks** (not within one chunk) | `ProtoChunk`s, `WorldGenRegion` neighbourhoods | Feature writes across chunk borders; main-thread blocking | [21w38a](https://minecraft.net/article/minecraft-snapshot-21w38a), [primer](https://docs.neoforged.net/primer/docs/1.21/), [ChunkMap](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/level/ChunkMap.html) |
| Chunk IO | `IO-Worker-N` (mailbox per `IOWorker`); serialise on `Server thread` | Yes (file IO) | `RegionFileStorage`, `pendingWrites` | Saving NBT of live chunks off-thread | [IOWorker](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/world/level/chunk/storage/IOWorker.html), [Paper diff](https://ayakael.net/mirrors/papermc/commit/4a5ff5039c97dce6c77b063febf3cf286aa74306) |
| Lighting | "light" mailbox on `Worker-Main-N` (serial per level) | Off-main, but serial | Light section storage, `lightTasks` | Light/gen races; visible lighting bugs | [ThreadedLevelLightEngine](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/level/ThreadedLevelLightEngine.html), [Starlight](https://github.com/Tuinity/Starlight) |
| Networking | `Netty (Epoll) Server IO #N`, then main thread | Yes (IO/decode) | Connection, buffers | Handling game logic on the Netty thread | [MC-252683](https://bugs-legacy.mojang.com/browse/MC-252683), [PacketUtils](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/network/protocol/PacketUtils.html), [NeoForge payload](https://docs.neoforged.net/docs/1.21.1/networking/payload) |
| World saving | `Server thread` (serialise) + `IO-Worker-N` (write) | Partly | Chunk/level data | Inconsistent snapshots, corruption | [Wiki Tick](https://minecraft.wiki/w/Tick), [MinecraftServer](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/server/MinecraftServer.html) |
| Section rebuild (client) | `Worker-Main-N` build, `Render thread` upload | **Yes** | Section meshes, buffer pool | GL upload off-thread; reading a changing `ClientLevel` | [SectionRenderDispatcher](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/client/renderer/chunk/SectionRenderDispatcher.html), [MC-168540](https://bugs-legacy.mojang.com/browse/MC-168540) |
| Particles | `Render thread` | No | `ParticleEngine` | Engine lists not concurrent | (not verified) |
| Sound | Own `SoundEngineExecutor` thread | Yes (separate thread) | OpenAL channels | Calling OpenAL from other threads | [SoundEngineExecutor](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/client/sounds/SoundEngineExecutor.html) |
| Resource reload | Prepare: `Worker-Main-N`; apply: main thread | **Yes** (prepare) | Reloader-local, then registries/managers | Touching game state during prepare | [ResourceReloader](https://maven.fabricmc.net/docs/yarn-1.19.2+build.17/net/minecraft/resource/ResourceReloader.html), [gist](https://gist.github.com/quat1024/2645637708b9577a57671df0eab953e2) |
| NeoForge events | Thread that posts (game bus); mod lifecycle in parallel | Lifecycle: yes | Listener-owned | Listener code not thread-safe; priority ignored in parallel | [NeoForge Events 1.21.1](https://docs.neoforged.net/docs/1.21.1/concepts/events) |
| `Util.backgroundExecutor` | `Worker-Main-1..N`, N = max(1, min(logical CPUs−1, 255)) | (is the parallel pool) | — | Over-subscription with other pools and mods | [constant-values](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/constant-values.html), [21w38a](https://minecraft.net/article/minecraft-snapshot-21w38a), [Paper patch](https://ayakael.net/mirrors/papermc/src/commit/86e20be366a0f834f58026e6b0cc8b929f1b038a/patches/server/Improve-Server-Thread-Pool-and-Thread-Priorities.patch) |

---

## Facts most often misunderstood

1. **More threads in Task Manager do not relieve the main thread.**
   - `Worker-Main`, `IO-Worker`, Netty and the sound thread were already there.
   - TPS and MSPT are set almost entirely by the one `Server thread`, because "ticks cannot execute in parallel" ([spark](https://spark.lucko.me/docs/guides/The-tick-loop)).
2. **CPU affinity and priority are not parallelism.**
   - Pinning the JVM or raising its priority can cut scheduler noise.
   - It cannot split a single tick across cores.
   - Paper's own change to worker threads was priority and pool sizing, not making the tick parallel ([Paper patch](https://ayakael.net/mirrors/papermc/src/commit/86e20be366a0f834f58026e6b0cc8b929f1b038a/patches/server/Improve-Server-Thread-Pool-and-Thread-Priorities.patch)).
   - (Affinity effects are not verified — from general knowledge.)
3. **In singleplayer, the integrated server and the render thread share one machine.**
   - There are two main threads in one JVM ([Forge Sides](https://docs.minecraftforge.net/en/1.21.x/concepts/sides/)).
   - They share the same CPU, heap/GC and `Worker-Main` pool.
   - High FPS can starve TPS, and the reverse.
4. **"Lighting thread" is a misnomer in 1.21.1.**
   - Lighting is a serial mailbox on the shared worker pool, not its own OS thread (see §14; partly unverified).
   - Profilers show it as `Worker-Main-N`.
5. **Chunk generation is parallel across chunks, not inside a chunk.**
   - In 1.21.x `fillFromNoise` takes no `Executor` ([1.21 primer](https://docs.neoforged.net/primer/docs/1.21/)).
   - Neighbour dependencies (features, light) limit how much can overlap.
6. **The worker pool cap is 255, not 7.**
   - Tuning guides from before 1.18 that say "max 7 worker threads" are outdated ([21w38a](https://minecraft.net/article/minecraft-snapshot-21w38a)).
   - The pool is sized from **logical** processors minus one, overridable with `-Dmax.bg.threads`.
7. **Packet handlers are not "async".**
   - Netty decodes the packet, and the game logic is re-queued onto the main thread ([PacketUtils](https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.21.x-neoforge/net/minecraft/network/protocol/PacketUtils.html); [NeoForge payloads](https://docs.neoforged.net/docs/1.21.1/networking/payload)).
   - A NeoForge payload on `HandlerThread.NETWORK` must `enqueueWork` before touching the world.
8. **The 1.21.2 redstone experiment does not apply to 1.21.1.**
   - In 1.21.1, wire update order depends on location and orientation ([24w33a](https://www.minecraft.net/article/minecraft-snapshot-24w33a)).
   - Contraptions depend on that exact order, so any parallel or reordered block-update scheme breaks them.
9. **Dimension threading helps only when several dimensions are busy.**
   - Each dimension still has one thread, and the server waits for the slowest one ([DimensionalThreading](https://www.github.com/ynf-mc/DimensionalThreading)).
   - A busy overworld alone gains nothing.
10. **Parallel entity ticking is not "free speed".**
    - Vanilla's tick list guards against cross-thread iteration ([EntityList](https://maven.fabricmc.net/docs/yarn-1.21+build.9/net/minecraft/world/EntityList.html)).
    - MCMT warns that it changes core loops and may break vanilla behaviour ([JMT-MCMT](https://github.com/jediminer543/JMT-MCMT)).
    - Async marks itself alpha and keeps TNT, items and XP orbs on the main thread ([Async](https://modrinth.com/mod/async)).
    - Folia gets parallelism only by giving up the main thread completely and enforcing region ownership: data "may only be accessed while ticking the region and by the thread ticking the region" ([Folia overview](https://docs.papermc.io/folia/reference/overview); [Folia README](https://github.com/PaperMC/Folia)).
11. **NeoForge `enqueueWork` has two different contexts.**
    - On `ParallelDispatchEvent` it defers lifecycle work to the main thread during mod loading ([NeoForge Events](https://docs.neoforged.net/docs/1.21.1/concepts/events)).
    - On `IPayloadContext` it moves packet work to the game thread ([NeoForge payload](https://docs.neoforged.net/docs/1.21.1/networking/payload)).
    - It is not a general-purpose "run in parallel" tool.

## Open items to verify in decompiled 21.1.x sources

- The exact thread name strings for the sound thread and the Netty client/NIO threads.
- Whether `ThreadedLevelLightEngine`'s mailbox is created on `Util.backgroundExecutor()` in `ChunkMap`'s constructor (expected: `ProcessorMailbox.create(executor, "light")`).
- Which `ChunkStep`s complete on the main-thread mailbox in the 1.21 `GenerationChunkHolder` pipeline.
- Which NeoForge game-bus events can be posted off-main, for example chunk data load/save events from IO/worker threads.
