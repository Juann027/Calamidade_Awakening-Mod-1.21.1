package dev.calamidade_awakening.terrain;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.shorts.ShortOpenHashSet;
import it.unimi.dsi.fastutil.shorts.ShortSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;
import net.minecraft.world.level.lighting.LightEngine;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bulk writer of the Terrain API (0.11.0): writes block states straight into {@link LevelChunkSection}s on the server
 * thread and keeps what {@code LevelChunk.setBlockState} keeps (conferred with {@code javap -c}): the four heightmaps,
 * the light engine (section status when a section stops or starts being empty; sky light sources and {@code checkBlock}
 * only when the light properties change, as vanilla), points of interest and the unsaved flag. It skips on
 * purpose {@code onRemove}/{@code onPlace}, drops, neighbour and shape updates and physics inside the volume (the
 * outer shell gets them from {@link TerrainBorder} at the end). {@link #flush()} ends a batch: every changed section
 * goes once to the players that track its chunk, as a section update packet, followed by the data packet of each new
 * block entity; the client relights locally, and players at the edge of their view distance get light through the
 * game's own path. With {@code terrainChunkPackets} (0.22.x) each changed chunk is instead sent whole once lit
 * ({@link ChunkResend}), and blocks carved to air that gave no light skip their own light check: their chunk is lit once
 * per batch from its sources ({@code propagateLightSources}, as chunk generation does and as RimuLib's batched relight
 * does), since carving can only let light in; removed light sources and placed blocks keep their checks.
 */
final class TerrainWriter {
    private static final Heightmap.Types[] HEIGHTMAPS = {Heightmap.Types.MOTION_BLOCKING,
        Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.WORLD_SURFACE};

    private final ServerLevel level;
    private final ThreadedLevelLightEngine light;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final Map<Long, Touched> touched = new LinkedHashMap<>();
    /** Every position written by this writer (0.11.1): the inside of the outer shell ({@link TerrainBorder}). */
    private final WrittenSet positions = new WrittenSet();
    private Touched current;
    private int written, sectionsSent;
    /** (0.16.6) Light checks queued and section packet entries sent (diagnostics). */
    private int lightChecks;
    private long packetEntries;
    /** (0.22.x) Changed chunks go to clients whole, once lit ({@link ChunkResend}), instead of section packets. */
    private final boolean chunkPackets;
    /** (0.22.x) Chunks to light once at the end of the batch from their sources, and blocks lit that way. */
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet relight = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    /** The chunk added to {@link #relight} last, so a run of blocks in one chunk adds it once. */
    private long lastRelight = Long.MIN_VALUE;
    private long lightBatched;
    private int chunksRelit, wholeSections;
    /** (0.22.x) Blocks written by whole-section swaps (carves and their undo). */
    private long wholeWritten;

    /** A section changed in this batch. */
    private static final class Touched {
        final LevelChunk chunk;
        /** Not final: a whole-section carve swaps in a new empty section (0.22.x). */
        LevelChunkSection section;
        final SectionPos sectionPos;
        final Heightmap[] heightmaps = new Heightmap[HEIGHTMAPS.length];
        final ShortSet changed = new ShortOpenHashSet();
        /** Positions whose new state has a block entity: their data packet follows the section packet (0.11.1). */
        final LongArrayList entities = new LongArrayList();
        boolean empty;

        Touched(LevelChunk chunk, LevelChunkSection section, SectionPos sectionPos) {
            this.chunk = chunk; this.section = section; this.sectionPos = sectionPos;
            for (int i = 0; i < HEIGHTMAPS.length; i++) heightmaps[i] = chunk.getOrCreateHeightmapUnprimed(HEIGHTMAPS[i]);
            empty = section.hasOnlyAir();
        }
    }

    TerrainWriter(ServerLevel level) {
        this.level = level;
        this.light = level.getChunkSource().getLightEngine();
        this.chunkPackets = TerrainWorks.chunkPackets();
    }

    /**
     * Enters a section; false when its chunk is not loaded (never loads chunks) or the section is outside the build
     * height. Leave the previous one first.
     */
    boolean enter(int sx, int sy, int sz) {
        long key = SectionPos.asLong(sx, sy, sz);
        Touched known = touched.get(key);
        if (known != null) {
            current = known;
            return true;
        }
        LevelChunk chunk = fullChunk(level, sx, sz);
        if (chunk == null) return false;
        int index = level.getSectionIndexFromSectionY(sy);
        if (index < 0 || index >= level.getSectionsCount()) return false;
        current = new Touched(chunk, chunk.getSection(index), SectionPos.of(sx, sy, sz));
        touched.put(key, current);
        return true;
    }

    /**
     * Chunk at section coordinates if it is loaded and FULL, else null; never loads or generates chunks. Conferred with
     * {@code javap -c}: {@code ServerChunkCache.getChunkNow} returns null off the server thread and only a chunk that
     * reached {@code ChunkStatus.FULL} (a {@link LevelChunk}), or NeoForge's {@code ChunkHolder.currentlyLoading} (a chunk
     * being promoted to FULL inside its load event; edits run in the server tick, never inside that callback). The
     * full-status check also rules out chunks whose ticket level dropped ({@code FullChunkStatus.INACCESSIBLE}: being
     * unloaded).
     */
    static LevelChunk fullChunk(ServerLevel level, int sx, int sz) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(sx, sz);
        if (chunk == null || !chunk.getFullStatus().isOrAfter(FullChunkStatus.FULL)) return null;
        return chunk;
    }

    /** Chunk of the current section. */
    LevelChunk chunk() { return current.chunk; }

    /** State at a packed local index ({@code y << 8 | z << 4 | x}) of the current section. */
    BlockState get(int index) {
        return current.section.getBlockState(index & 15, (index >> 8) & 15, (index >> 4) & 15);
    }

    /** Mutable world position of a packed local index of the current section (valid until the next call). */
    BlockPos pos(int index) {
        SectionPos s = current.sectionPos;
        return pos.set((s.x() << 4) | (index & 15), (s.y() << 4) | ((index >> 8) & 15), (s.z() << 4) | ((index >> 4) & 15));
    }

    /**
     * Writes {@code target} at a packed local index whose current state is {@code old}. A block entity of the old state
     * is removed (the caller decides whether that is allowed and saves its data); a block entity of the new state is
     * created and, when {@code data} is not null, loaded from it.
     */
    void put(int index, BlockState old, BlockState target, CompoundTag data) {
        Touched t = current;
        int lx = index & 15, ly = (index >> 8) & 15, lz = (index >> 4) & 15;
        BlockPos at = pos(index);
        int y = at.getY();
        if (old.hasBlockEntity()) t.chunk.removeBlockEntity(at);
        // A section that stops being empty must be known to the light engine before light checks run in it.
        if (t.empty && !target.isAir()) {
            light.updateSectionStatus(t.sectionPos, false);
            t.empty = false;
        }
        t.section.setBlockState(lx, ly, lz, target, false);
        for (Heightmap heightmap : t.heightmaps) heightmap.update(lx, y, lz, target);
        BlockPos fixed = at.immutable();
        // Same branch as LevelChunk.setBlockState (javap -c): sky light sources and the light check only when the light
        // properties change. Light engine mods (ScalableLux, Starlight-based) replace the sources and leave the field
        // null, so it is checked; their engine still gets checkBlock, which they redirect.
        if (LightEngine.hasDifferentLightProperties(t.chunk, at, old, target)) {
            ChunkSkyLightSources sources = t.chunk.getSkyLightSources();
            if (sources != null) sources.update(t.chunk, lx, y, lz);
            // 0.22.x, with whole-chunk sends: a block carved to air that gave no light can only let light in, so the
            // chunk is lit once per batch from its sources (as chunk generation does) instead of one check per block.
            // Removed light sources and placed blocks can darken, so they keep their own check.
            if (chunkPackets && target.isAir() && old.getLightEmission() == 0) {
                long chunkKey = t.chunk.getPos().toLong();
                if (chunkKey != lastRelight) {
                    relight.add(chunkKey);
                    lastRelight = chunkKey;
                }
                lightBatched++;
            } else {
                light.checkBlock(fixed);
                lightChecks++;
            }
        }
        level.onBlockStateChange(fixed, old, target);
        if (target.hasBlockEntity()) {
            BlockEntity entity = t.chunk.getBlockEntity(at, LevelChunk.EntityCreationType.IMMEDIATE);
            if (entity != null && data != null) {
                entity.loadWithComponents(data, level.registryAccess());
                entity.setChanged();
            }
        }
        // The packet uses Minecraft's packing (SectionPos.sectionRelativePos: x << 8 | z << 4 | y, conferred with
        // javap -c), not the plan's (y << 8 | z << 4 | x).
        t.changed.add((short) ((lx << 8) | (lz << 4) | ly));
        if (target.hasBlockEntity()) t.entities.add(fixed.asLong());
        positions.add(fixed.asLong());
        written++;
    }

    /**
     * (0.22.x) Whether the current section may be carved whole by {@link #carveWhole}: only with whole-chunk sends and
     * batched light, and only when nothing in it needs more than a state change (no block entity, point of interest,
     * protected or unbreakable state may be in its palette; the palette may list states that are gone, which only
     * sends the section down the ordinary path).
     */
    boolean canCarveWhole(java.util.function.Predicate<BlockState> keep) {
        if (!chunkPackets) return false;
        LevelChunkSection s = current.section;
        return !s.maybeHas(state -> state.hasBlockEntity() || keep.test(state)
            || net.minecraft.world.entity.ai.village.poi.PoiTypes.hasPoi(state));
    }

    /**
     * (0.22.x) Carves the current section to air in one swap, the way The Shooting Star's carving engine does: a new
     * empty section (same biomes) replaces it, and the section status, sky light sources and heightmaps are updated per
     * column instead of per block; the chunk is lit once per batch and sent whole. The caller recorded the old states.
     * The whole section is marked written and only its six faces are listed for the outer shell's scan: an inner
     * block has no unwritten neighbour. Returns the blocks that were not air.
     */
    int carveWhole() {
        Touched t = current;
        LevelChunkSection old = t.section;
        int solid = 4096 - countAir(old);
        if (solid == 0) return 0;
        var states = new net.minecraft.world.level.chunk.PalettedContainer<>(net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY,
            net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
            net.minecraft.world.level.chunk.PalettedContainer.Strategy.SECTION_STATES);
        LevelChunkSection fresh = new LevelChunkSection(states, old.getBiomes());
        int index = level.getSectionIndexFromSectionY(t.sectionPos.y());
        t.chunk.getSections()[index] = fresh;
        t.section = fresh;
        if (!t.empty) {
            light.updateSectionStatus(t.sectionPos, true);
            t.empty = true;
        }
        int bottom = t.sectionPos.minBlockY(), top = bottom + 15;
        ChunkSkyLightSources sources = t.chunk.getSkyLightSources();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                // A column whose highest block was in this section scans down to its next one; deeper ones are unchanged.
                for (Heightmap heightmap : t.heightmaps) {
                    int surface = heightmap.getFirstAvailable(lx, lz) - 1;
                    if (surface >= bottom && surface <= top) heightmap.update(lx, surface, lz, air);
                }
                if (sources != null) {
                    int lowest = sources.getLowestSourceY(lx, lz) - 1;
                    if (lowest >= bottom && lowest <= top) sources.update(t.chunk, lx, lowest, lz);
                }
            }
        }
        relight.add(t.chunk.getPos().toLong());
        lightBatched += solid;
        positions.addSection(t.sectionPos.x(), t.sectionPos.y(), t.sectionPos.z());
        t.changed.add((short) 0);
        written += solid;
        wholeWritten += solid;
        wholeSections++;
        return solid;
    }

    /** (0.22.x) Whether the current section is still all air, so a whole-section undo may put its old states back in one swap. */
    boolean canRestoreWhole() {
        return chunkPackets && current.section.hasOnlyAir();
    }

    /**
     * (0.22.x) The undo of {@link #carveWhole}: the section's old states go back in one swap. Heightmaps and sky light
     * sources are updated per column from the top down, the chunk is lit once per batch and sent whole, as for the carve.
     * A block placed this way can darken what is under it; the batch's light job relights the chunk from its sources,
     * which may leave a cave under the restored ground brighter than before until the light engine next checks it.
     * Returns the blocks that are not air.
     */
    int restoreWhole(net.minecraft.world.level.chunk.PalettedContainer<BlockState> states) {
        Touched t = current;
        LevelChunkSection old = t.section;
        LevelChunkSection back = new LevelChunkSection(states, old.getBiomes());
        int solid = 4096 - countAir(back);
        if (solid == 0) return 0;
        int index = level.getSectionIndexFromSectionY(t.sectionPos.y());
        t.chunk.getSections()[index] = back;
        t.section = back;
        if (t.empty) {
            light.updateSectionStatus(t.sectionPos, false);
            t.empty = false;
        }
        int bottom = t.sectionPos.minBlockY();
        ChunkSkyLightSources sources = t.chunk.getSkyLightSources();
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                boolean top = true;
                for (int ly = 15; ly >= 0; ly--) {
                    BlockState state = back.getBlockState(lx, ly, lz);
                    if (state.isAir()) continue;
                    for (Heightmap heightmap : t.heightmaps) heightmap.update(lx, bottom + ly, lz, state);
                    if (top && sources != null) sources.update(t.chunk, lx, bottom + ly, lz);
                    top = false;
                }
            }
        }
        relight.add(t.chunk.getPos().toLong());
        lightBatched += solid;
        positions.addSection(t.sectionPos.x(), t.sectionPos.y(), t.sectionPos.z());
        t.changed.add((short) 0);
        written += solid;
        wholeWritten += solid;
        wholeSections++;
        return solid;
    }

    /** Air blocks of a section, counted per palette entry (as the section's own block counts are). */
    private static int countAir(LevelChunkSection section) {
        int[] air = {0};
        section.getStates().count((state, count) -> {
            if (state.isAir()) air[0] += count;
        });
        return air[0];
    }

    /** (0.22.x) Sections carved whole by a swap. */
    int wholeSections() { return wholeSections; }

    /** (0.22.x) Blocks written by whole-section swaps. */
    long wholeWritten() { return wholeWritten; }

    /** The current section (read only). */
    LevelChunkSection section() { return current.section; }

    /** Saved data of the block entity at a packed local index of the current section, or null. */
    CompoundTag blockEntity(int index) {
        BlockEntity entity = current.chunk.getBlockEntity(pos(index));
        return entity == null ? null : entity.saveWithFullMetadata(level.registryAccess());
    }

    /** Ends a batch: section status of emptied sections, unsaved flags and one packet per changed section. */
    void flush() {
        for (Touched t : touched.values()) {
            if (t.changed.isEmpty()) continue;
            if (!t.empty && t.section.hasOnlyAir()) {
                light.updateSectionStatus(t.sectionPos, true);
                t.empty = true;
            }
        }
        // 0.22.x: one light job per chunk for the blocks carved this batch, queued before the sends wait for light.
        if (!relight.isEmpty()) {
            var it = relight.iterator();
            while (it.hasNext()) light.propagateLightSources(new ChunkPos(it.nextLong()));
            chunksRelit += relight.size();
            relight.clear();
            lastRelight = Long.MIN_VALUE;
        }
        for (Touched t : touched.values()) {
            if (t.changed.isEmpty()) continue;
            t.chunk.setUnsaved(true);
            if (chunkPackets) {
                // The chunk packet carries the sections, their light and the block entities.
                ChunkResend.queue(level, t.chunk);
                sectionsSent++;
                packetEntries += t.changed.size();
                continue;
            }
            ChunkPos chunkPos = t.chunk.getPos();
            var players = level.getChunkSource().chunkMap.getPlayers(chunkPos, false);
            if (!players.isEmpty()) {
                var packet = new ClientboundSectionBlocksUpdatePacket(t.sectionPos, t.changed, t.section);
                for (ServerPlayer player : players) player.connection.send(packet);
                // As ChunkHolder.broadcastBlockEntityIfNeeded (javap -c): the section packet carries no block entity
                // data, so signs, banners, skulls and modded blocks would show defaults on the client.
                for (int i = 0; i < t.entities.size(); i++) {
                    BlockEntity entity = level.getBlockEntity(BlockPos.of(t.entities.getLong(i)));
                    var data = entity == null ? null : entity.getUpdatePacket();
                    if (data != null) for (ServerPlayer player : players) player.connection.send(data);
                }
            }
            sectionsSent++;
            packetEntries += t.changed.size();
        }
        touched.clear();
        current = null;
    }

    /** Positions written since this writer was made (packed {@link BlockPos#asLong}). */
    WrittenSet writtenPositions() { return positions; }

    /** Blocks written since this writer was made. */
    int written() { return written; }

    /** (0.16.6) Light checks queued by this writer (block changes with different light properties). */
    int lightChecks() { return lightChecks; }

    /** (0.22.x) Blocks lit by the per-chunk light job instead of a check of their own, and chunks relit. */
    long lightBatched() { return lightBatched; }

    /** (0.22.x) Light jobs queued for whole chunks. */
    int chunksRelit() { return chunksRelit; }

    /** (0.16.6) Changed positions carried by the section packets of this writer. */
    long packetEntries() { return packetEntries; }

    /** Section packets sent (sections changed in a batch, counted once per batch). */
    int sectionsSent() { return sectionsSent; }
}
