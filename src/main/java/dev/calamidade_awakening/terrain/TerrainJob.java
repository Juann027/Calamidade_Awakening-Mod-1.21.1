package dev.calamidade_awakening.terrain;

import dev.calamidade_awakening.api.TerrainPlan;
import dev.calamidade_awakening.api.v1.TerrainPalette;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import java.util.ArrayList;
import java.util.List;

/**
 * A batched write on the server thread (0.11.0): a terrain edit being committed ({@link Commit}) or undone
 * ({@link Undo}). {@link #step} writes up to {@code budget} entries and ends the batch with
 * {@link TerrainWriter#flush()}, so light and the changed sections are resent at the end of every tick's batch.
 */
abstract class TerrainJob {
    /** Blocks never touched without an explicit config: data/calamidade_awakening/tags/block/terrain_protected.json. */
    static final TagKey<Block> PROTECTED = TagKey.create(Registries.BLOCK,
        ResourceLocation.fromNamespaceAndPath(dev.calamidade_awakening.CalamidadeAwakening.ID, "terrain_protected"));
    static final BlockState AIR = Blocks.AIR.defaultBlockState();

    final ServerLevel level;
    final TerrainWriter writer;
    final String label;
    final long startedTick;
    int ticks;
    long nanos;
    /** (0.16.6) Longest single step, nanoseconds, and the budget units used by the last step. */
    long maxNanos;
    int used;

    TerrainJob(ServerLevel level, String label) {
        this.level = level;
        this.writer = new TerrainWriter(level);
        this.label = label;
        this.startedTick = level.getServer().getTickCount();
    }

    /** Outer shell, once every write is done (0.11.1). */
    TerrainBorder border;
    int borderUpdates, borderShapes, borderFluidTicks;

    /**
     * Writes up to {@code budget} entries, or, once the writes are done, updates up to {@code budget} units of the
     * outer shell (starting in the next tick); true when the job is finished (its last batch already flushed).
     */
    final boolean step(int budget) {
        long t0 = System.nanoTime();
        boolean done = false;
        try {
            if (border == null) {
                boolean written;
                used = 0;
                try {
                    written = work(budget);
                } finally {
                    writer.flush();
                }
                if (written) {
                    afterWrites();
                    writer.flush();
                    border = new TerrainBorder(level, writer.writtenPositions());
                }
            } else {
                used = budget;
                done = border.step(budget);
                borderUpdates = border.updated;
                borderShapes = border.shapes;
                borderFluidTicks = border.fluidTicks;
            }
        } finally {
            ticks++;
            long spent = System.nanoTime() - t0;
            nanos += spent;
            maxNanos = Math.max(maxNanos, spent);
        }
        if (done) finish();
        return done;
    }

    abstract boolean work(int budget);

    /** Last writes before the outer shell (a commit settles gravity blocks here). */
    void afterWrites() {}

    void finish() {}

    /**
     * The job failed mid-way and is stopped (0.11.1): what was written stays recorded (a commit keeps its partial
     * snapshot for undo) instead of being lost with the exception.
     */
    void abort() {}

    /** Entries still to visit (for diagnostics). */
    abstract int remaining();

    /** A terrain edit being committed: plan entries resolved against the world, recorded for undo. */
    static final class Commit extends TerrainJob {
        final TerrainWorks.Run run;
        final TerrainPlan plan;
        final BlockState[][] bands;
        final BlockState fill;
        final BlockState[] structure;
        final java.util.Map<Long, CompoundTag> structureData;
        final boolean blockEntities;
        final TerrainSnapshot.Builder snapshot;
        final List<BlockPos> falling = new ArrayList<>();
        /** First global plan entry of each section (for {@code run.allowed}, which is in plan order). */
        final int[] offsets;
        int section, entry, protectedSkipped, unloadedSkipped, guardedSkipped;
        /** (0.16.6) Progressive front: null for a classic commit. */
        final dev.calamidade_awakening.api.v1.TerrainProgression progression;
        final dev.calamidade_awakening.api.v1.Timeline timeline;
        final int markerTick;
        /** Job clock (ticks the front has advanced), waves released, entries visited. */
        int clock, released, visited;
        /** The previous step wrote everything released (the clock may advance); the first step has run. */
        boolean caughtUp = true, started;
        /** Paused by the API; finish the rest at full budget (instance ended, FINISH); stop where it is (HALT, cancel). */
        boolean paused, finishNow, halt, halted;
        /** Chunks kept loaded while the job runs (released at the end). */
        TerrainTickets tickets;

        Commit(ServerLevel level, TerrainWorks.Run run, TerrainPlan plan, BlockState[][] bands, BlockState fill,
               BlockState[] structure, java.util.Map<Long, CompoundTag> structureData, boolean blockEntities,
               TerrainSnapshot.Builder snapshot) {
            super(level, run.label());
            this.run = run; this.plan = plan; this.bands = bands; this.fill = fill; this.structure = structure;
            this.structureData = structureData; this.blockEntities = blockEntities; this.snapshot = snapshot;
            progression = plan.progressive() ? run.edit.progression() : null;
            timeline = run.instance.kind.timeline();
            markerTick = timeline == null ? 0 : timeline.tick(run.edit.marker());
            offsets = new int[plan.sections().size()];
            for (int i = 1; i < offsets.length; i++) offsets[i] = offsets[i - 1] + plan.sections().get(i - 1).size();
        }

        /** Slices that may be written now: all for a classic commit, the released waves for a progressive one. */
        int limit() {
            if (progression == null || finishNow) return plan.sections().size();
            return plan.waveStart(released);
        }

        /** True when the front is complete or being finished at full budget. */
        boolean frontComplete() { return progression == null || finishNow || released >= plan.waves(); }

        @Override boolean work(int budget) {
            if (halt) {
                halted = true;
                return true;   // keep what was written: shell update and snapshot of the committed part only
            }
            if (progression != null && !finishNow) {
                if (paused) return false;
                if (started && caughtUp) clock++;
                started = true;
                released = dev.calamidade_awakening.api.TerrainSchedule.released(
                    progression.progressAt(timeline, markerTick, clock), plan.waves());
            }
            var sections = plan.sections();
            int limit = limit();
            var worldBorder = progression != null ? level.getWorldBorder() : null;
            int done = 0;
            while (section < limit && done < budget) {
                TerrainPlan.Section s = sections.get(section);
                if (entry == 0 && !writer.enter(s.x(), s.y(), s.z())) {
                    // 0.22.x: a chunk that its ticket is loading is written later; any other unloaded chunk is skipped.
                    if (tickets != null && tickets.loading(net.minecraft.world.level.ChunkPos.asLong(s.x(), s.z()))) later.add(section);
                    else unloadedSkipped++;
                    section++;
                    continue;
                }
                if (entry > 0 && !writer.enter(s.x(), s.y(), s.z())) { section++; entry = 0; continue; }
                int used = writeSection(section, s, budget - done, done > 0, worldBorder);
                if (used < 0) break;
                done += used;
                if (entry >= s.size()) { section++; entry = 0; }
            }
            // 0.22.x: once the plan has been walked, the sections of chunks still loading, as their chunks become ready.
            if (section >= sections.size() && !later.isEmpty() && done < budget) done += writeLater(budget - done, worldBorder);
            used = done;
            visited += done;
            caughtUp = section >= limit;
            return section >= sections.size() && later.isEmpty();
        }

        /** (0.22.x) Plan sections whose chunk was loading when the walk reached them, in plan order. */
        final it.unimi.dsi.fastutil.ints.IntArrayList later = new it.unimi.dsi.fastutil.ints.IntArrayList();
        /** Entry reached in the first of {@link #later}, and the server tick the wait began (-1: not yet). */
        int laterEntry, laterSince = -1, laterWritten;
        /** How long the commit waits for the chunks it asked for, ticks. */
        static final int LATER_TICKS = 1200;

        /**
         * Writes the waiting sections whose chunk is now loaded, the one begun first. A section is written from where it
         * stopped only while it stays first; when the wait passes {@link #LATER_TICKS} the rest is counted as skipped.
         */
        private int writeLater(int budget, net.minecraft.world.level.border.WorldBorder worldBorder) {
            int now = level.getServer().getTickCount();
            if (laterSince < 0) laterSince = now;
            int done = 0;
            for (int k = 0; k < later.size() && done < budget; ) {
                int idx = later.getInt(k);
                TerrainPlan.Section s = plan.sections().get(idx);
                if ((k > 0 && laterEntry > 0) || !writer.enter(s.x(), s.y(), s.z())) { k++; continue; }
                if (k > 0) { later.set(k, later.getInt(0)); later.set(0, idx); k = 0; }
                int saved = entry;
                entry = laterEntry;
                int used = writeSection(idx, s, budget - done, done > 0, worldBorder);
                laterEntry = entry;
                entry = saved;
                if (used < 0) break;
                done += used;
                if (laterEntry >= s.size()) {
                    later.removeInt(0);
                    laterEntry = 0;
                    laterWritten++;
                }
            }
            if (!later.isEmpty() && now - laterSince > LATER_TICKS) {
                unloadedSkipped += later.size();
                later.clear();
                laterEntry = 0;
            }
            return done;
        }

        /**
         * Writes plan section {@code idx} (entered in the writer) from {@link #entry} on, within {@code budget} units;
         * moves {@link #entry} to where it stopped ({@code s.size()} when the section is done). Returns the units used, or
         * -1 when a whole-section swap does not fit what is left of a budget already in use ({@code inUse}).
         */
        private int writeSection(int idx, TerrainPlan.Section s, int budget, boolean inUse,
                                 net.minecraft.world.level.border.WorldBorder worldBorder) {
            TerrainSnapshot.Growing changes = snapshot.section(s.x(), s.y(), s.z());
            java.util.BitSet allowed = run.allowed;
            // 0.22.x: a section carved to air in full goes in one swap (budget WHOLE_SECTION_UNITS instead of 4096).
            if (entry == 0 && wholeCarve(s, allowed, offsets[idx], worldBorder)) {
                if (inUse && WHOLE_SECTION_UNITS > budget) return -1;
                LevelChunkSection old = writer.section();
                // The old section leaves the chunk in the swap: its states are the undo data, as they are.
                int solid = writer.carveWhole();
                if (solid > 0) changes.whole(old.getStates(), solid);
                entry = s.size();
                return WHOLE_SECTION_UNITS;
            }
            int done = 0;
            for (; entry < s.size() && done < budget; entry++, done++) {
                int index = s.index()[entry] & 0xFFFF;
                BlockState old = writer.get(index);
                if (allowed != null && !allowed.get(offsets[idx] + entry)) {
                    // Left out by the protection checks; air that was not offered to them stays a no-op.
                    byte action = s.action()[entry];
                    if (!old.isAir() || action == TerrainPlan.FILL || action == TerrainPlan.STRUCTURE) guardedSkipped++;
                    continue;
                }
                BlockPos pos = writer.pos(index);
                // 0.16.6: a progressive job can run for minutes; the world border is checked again at the write.
                if (worldBorder != null && !worldBorder.isWithinBounds(pos)) {
                    guardedSkipped++;
                    continue;
                }
                if (isProtected(old, pos)) {
                    if (!old.isAir()) protectedSkipped++;
                    continue;
                }
                BlockState target = resolve(s.action()[entry], s.value()[entry], old);
                if (target == null || target == old) continue;
                CompoundTag data = null;
                if (s.action()[entry] == TerrainPlan.STRUCTURE && target.hasBlockEntity()) data = structureData.get(pos.asLong());
                if (old.hasBlockEntity()) snapshot.blockEntity(pos.immutable(), writer.blockEntity(index));
                if (target.getBlock() instanceof FallingBlock) falling.add(pos.immutable());
                changes.add(index, Block.getId(old), Block.getId(target));
                writer.put(index, old, target, data);
            }
            return done;
        }

        /** (0.22.x) Budget units a whole-section carve costs (its per-block work is mostly gone). */
        static final int WHOLE_SECTION_UNITS = 512;

        /**
         * (0.22.x) Whether plan section {@code s} can be carved whole: every one of its 4096 cells is CARVE, all of them
         * passed the protection checks, it lies inside the world border and its states need nothing but removal.
         */
        boolean wholeCarve(TerrainPlan.Section s, java.util.BitSet allowed, int offset, net.minecraft.world.level.border.WorldBorder border) {
            if (s.size() != 4096) return false;
            byte[] actions = s.action();
            for (int i = 0; i < 4096; i++) if (actions[i] != TerrainPlan.CARVE) return false;
            // The protection checks leave air out of the allowed set (it was never offered to them): only a block
            // that is not air and was not allowed rules the swap out.
            if (allowed != null && allowed.nextClearBit(offset) < offset + 4096) {
                LevelChunkSection section = writer.section();
                for (int i = allowed.nextClearBit(offset); i < offset + 4096; i = allowed.nextClearBit(i + 1)) {
                    int index = s.index()[i - offset] & 0xFFFF;
                    if (!section.getBlockState(index & 15, (index >> 8) & 15, (index >> 4) & 15).isAir()) return false;
                }
            }
            if (border != null) {
                int x0 = s.x() << 4, z0 = s.z() << 4;
                if (!border.isWithinBounds(x0, z0) || !border.isWithinBounds(x0 + 15, z0 + 15)) return false;
            }
            return writer.canCarveWhole(state -> state.is(Blocks.BEDROCK) || state.is(PROTECTED)
                || state.getBlock().defaultDestroyTime() < 0);
        }

        /** The instance ended before the front finished: HALT stops here, FINISH writes the rest at full budget. */
        void instanceEnded() {
            if (progression == null || border != null) return;
            if (progression.interrupt() == dev.calamidade_awakening.api.v1.TerrainProgression.Interrupt.HALT) halt = true;
            else finishNow = true;
        }

        boolean isProtected(BlockState old, BlockPos pos) {
            if (old.isAir()) return false;
            if (old.is(Blocks.BEDROCK) || old.is(PROTECTED) || old.getDestroySpeed(level, pos) < 0) return true;
            return old.hasBlockEntity() && !blockEntities;
        }

        BlockState resolve(byte action, short value, BlockState old) {
            switch (action) {
                case TerrainPlan.CARVE:
                    return old.isAir() ? null : AIR;
                case TerrainPlan.FLOOR, TerrainPlan.WALL, TerrainPlan.RIM: {
                    if (old.isAir() || old.is(BlockTags.LOGS)) return null;
                    if (old.is(BlockTags.LEAVES)) return AIR;
                    BlockState band = band(action, value);
                    if (!old.getFluidState().isEmpty()) return band != null ? band : seal(old);
                    return old.isSolid() ? band : AIR;
                }
                case TerrainPlan.SEAL:
                    if (old.isAir() || old.is(BlockTags.LOGS)) return null;
                    if (!old.getFluidState().isEmpty()) return seal(old);
                    return old.is(BlockTags.LEAVES) || !old.isSolid() ? AIR : null;
                case TerrainPlan.FILL:
                    return fill;
                case TerrainPlan.STRUCTURE:
                    return value >= 0 && value < structure.length ? structure[value] : null;
                default:
                    return null;
            }
        }

        private BlockState band(byte action, short value) {
            BlockState[] states = bands[action - 1];
            if (states == null || value < 0 || value >= states.length) return null;
            if (states[value] != null) return states[value];
            for (BlockState state : states) if (state != null) return state;
            return null;
        }

        private static BlockState seal(BlockState old) {
            return old.getFluidState().is(FluidTags.LAVA) ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.STONE.defaultBlockState();
        }

        /** Settles gravity blocks the edit itself wrote over air (a palette, fill or structure with sand or gravel). */
        @Override void afterWrites() {
            for (BlockPos pos : falling) {
                BlockState state = level.getBlockState(pos);
                if (!(state.getBlock() instanceof FallingBlock) || !FallingBlock.isFree(level.getBlockState(pos.below()))) continue;
                int sx = pos.getX() >> 4, sy = pos.getY() >> 4, sz = pos.getZ() >> 4;
                if (!writer.enter(sx, sy, sz)) continue;
                int index = ((pos.getY() & 15) << 8) | ((pos.getZ() & 15) << 4) | (pos.getX() & 15);
                BlockState settled = Blocks.COBBLESTONE.defaultBlockState();
                snapshot.add(sx, sy, sz, index, Block.getId(state), Block.getId(settled));
                writer.put(index, state, settled, null);
            }
        }

        @Override void finish() {
            releaseTickets();
            TerrainWorks.committed(this);
        }

        @Override void abort() {
            writer.flush();
            releaseTickets();
            TerrainWorks.committed(this);
        }

        /** Chunks that were kept loaded (for the report, after the release). */
        int ticketCount;

        void releaseTickets() {
            if (tickets == null) return;
            ticketCount = Math.max(ticketCount, tickets.size());
            tickets.release();
        }

        @Override int remaining() {
            if (border != null) return border.remaining();
            int left = 0;
            for (int i = section; i < plan.sections().size(); i++) left += plan.sections().get(i).size();
            for (int i = 0; i < later.size(); i++) left += plan.sections().get(later.getInt(i)).size();
            return left - entry - laterEntry;
        }
    }

    /** Undo of a snapshot: old states back where the edit's states are still there. */
    static final class Undo extends TerrainJob {
        final TerrainSnapshot snapshot;
        int section, entry, restored, kept;

        /** (0.22.x) Next cell of the current section's whole-swap states, 0..4096 (4096: done). */
        int wholeCell;

        Undo(ServerLevel level, TerrainSnapshot snapshot) {
            super(level, "undo #" + snapshot.id);
            this.snapshot = snapshot;
        }

        @Override boolean work(int budget) {
            int done = 0;
            while (section < snapshot.sections.size() && done < budget) {
                TerrainSnapshot.Section s = snapshot.sections.get(section);
                if (!writer.enter(s.x(), s.y(), s.z())) {
                    kept += s.index().length - entry + (s.whole() != null && wholeCell < 4096 ? s.wholeSolid() : 0);
                    section++;
                    entry = 0;
                    wholeCell = 0;
                    continue;
                }
                // 0.22.x: a section carved in one swap puts back each old state where the cell is still air.
                if (s.whole() != null) {
                    // Still all air: the old states go back in one swap.
                    if (wholeCell == 0 && writer.canRestoreWhole()) {
                        if (done > 0 && done + Commit.WHOLE_SECTION_UNITS > budget) break;
                        restored += writer.restoreWhole(s.whole());
                        done += Commit.WHOLE_SECTION_UNITS;
                        wholeCell = 4096;
                    }
                    for (; wholeCell < 4096 && done < budget; wholeCell++) {
                        int lx = wholeCell & 15, ly = (wholeCell >> 8) & 15, lz = (wholeCell >> 4) & 15;
                        BlockState before = s.whole().get(lx, ly, lz);
                        if (before.isAir()) continue;
                        done++;
                        BlockState current = writer.get(wholeCell);
                        if (!current.isAir()) {
                            kept++;
                            continue;
                        }
                        writer.put(wholeCell, current, before, null);
                        restored++;
                    }
                    if (wholeCell < 4096) continue;
                }
                for (; entry < s.index().length && done < budget; entry++, done++) {
                    int index = s.index()[entry] & 0xFFFF;
                    BlockState current = writer.get(index);
                    if (current != Block.stateById(s.after()[entry])) {
                        kept++;
                        continue;
                    }
                    BlockState before = Block.stateById(s.before()[entry]);
                    CompoundTag data = before.hasBlockEntity() ? snapshot.blockEntities.get(writer.pos(index).asLong()) : null;
                    writer.put(index, current, before, data == null ? null : data.copy());
                    restored++;
                }
                if (entry >= s.index().length) { section++; entry = 0; wholeCell = 0; }
            }
            used = done;
            return section >= snapshot.sections.size();
        }

        @Override void finish() { TerrainWorks.undone(this); }

        @Override void abort() {
            writer.flush();
            TerrainWorks.undone(this);
        }

        @Override int remaining() {
            if (border != null) return border.remaining();
            int left = 0;
            for (int i = section; i < snapshot.sections.size(); i++) left += snapshot.sections.get(i).blocks();
            return left - entry;
        }
    }

    /** Resolves the band block states of a palette (unknown IDs logged once by the caller, null entries). */
    static BlockState[][] bands(TerrainPalette palette, java.util.function.Function<String, BlockState> lookup) {
        BlockState[][] bands = new BlockState[3][];
        if (palette == null) return bands;
        for (TerrainPalette.Band band : TerrainPalette.Band.values()) {
            var entries = palette.entries(band);
            BlockState[] states = new BlockState[entries.size()];
            for (int i = 0; i < states.length; i++) states[i] = lookup.apply(entries.get(i).block());
            bands[band.ordinal()] = states;
        }
        return bands;
    }
}
