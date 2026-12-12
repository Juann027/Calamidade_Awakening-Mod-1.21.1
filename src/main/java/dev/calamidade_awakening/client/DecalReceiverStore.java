package dev.calamidade_awakening.client;

import dev.calamidade_awakening.api.DecalReceivers;
import dev.calamidade_awakening.api.v1.Decal;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Receiver masks of the resident decals (0.16.7 receiver fix): one {@link DecalReceivers.Grid} per decal that needs one,
 * captured when the decal activates (within a per-frame probe budget), regrown when a live decal moves or grows past it,
 * updated by client block changes ({@link #blockChanged}, from {@code LevelRenderer.blockChanged}: no world scan), and
 * packed into one shared RGBA32F mask texture read by the surface pass. Memory is bounded by
 * {@link DecalReceivers#MAX_CELLS} per grid and {@link DecalReceivers#MAX_POOL_TEXELS} in all; with no decal that needs
 * a mask nothing is allocated or uploaded. Render thread only.
 */
final class DecalReceiverStore {
    /** Mask grids by decal item (identity: an item keeps its grid when it detaches). */
    private final Map<DecalFrame.Item, DecalReceivers.Grid> grids = new IdentityHashMap<>();
    /** Texel offset of each grid in the pool (stable until the layout changes). */
    private final Map<DecalReceivers.Grid, Integer> offsets = new IdentityHashMap<>();
    /** Items whose box is too large for a mask: rejected (counted in overflow). */
    private final java.util.Set<DecalFrame.Item> oversized = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private float[] pool = new float[0];
    private DataTexture texture;
    private int textureRows, usedTexels, budget;
    private boolean layoutDirty;
    private int minDirtyRow = Integer.MAX_VALUE, maxDirtyRow = -1;
    /** Counters (F7, tests). */
    int captures, probes, waiting, overflow;
    long invalidated, acquired, chunkChanges, rejected;
    double lastCaptureMs, maxCaptureMs;

    /** Mask kind a decal needs. */
    static DecalReceivers.Mode mode(Decal d) {
        if (d.receivers() == Decal.Receivers.SURFACE_LOCKED) return DecalReceivers.Mode.LOCKED;
        return d.receiveEntities() ? DecalReceivers.Mode.NONE : DecalReceivers.Mode.SOLID;
    }

    /** Starts a frame: resets the capture budget. */
    void beginFrame() {
        budget = DecalReceivers.CAPTURE_BUDGET;
        waiting = 0;
    }

    /**
     * Makes sure the item has a grid that covers its current box (live items may grow or move; detached items keep
     * theirs). Returns the grid, or null while it waits for capture budget (the decal is then not drawn).
     */
    DecalReceivers.Grid ensure(DecalFrame.Item it, ClientLevel level) {
        DecalReceivers.Mode mode = mode(it.decal);
        if (mode == DecalReceivers.Mode.NONE) return null;
        DecalReceivers.Grid grid = grids.get(it);
        if (grid != null && !grid.captured()) {
            // Keep the footprint and the unchanged chunks' history. Normal capture budget applies.
            return capture(it, level, mode, grid, grid.bounds());
        }
        if (grid != null && it.detached()) return grid;
        // A turning decal takes the disc its rectangle sweeps, so it does not recapture every frame; others their box.
        boolean turns = it.decal.spin() != 0 || it.decal.track(Decal.Param.ROTATION) != null;
        double r = Math.hypot(it.halfWidth, it.halfLength);
        int[] needed = DecalReceivers.bounds(new double[] {it.cx, it.cy, it.cz}, it.n, it.t, it.w,
            turns ? r : it.halfWidth, turns ? r : it.halfLength, it.decal.depth(), 1);
        if (grid != null && DecalReceivers.inside(needed, grid.bounds())) return grid;
        // First capture: the exact box (most decals never move); a regrowth pads, so a growing decal regrows rarely.
        int[] target = grid == null ? (DecalReceivers.cells(needed) <= DecalReceivers.MAX_CELLS ? needed : null)
            : DecalReceivers.grow(needed, grid.bounds());
        if (target == null) {
            if (grid == null && oversized.add(it)) overflow++;
            return grid;
        }
        return capture(it, level, mode, grid, target);
    }

    private DecalReceivers.Grid capture(DecalFrame.Item it, ClientLevel level, DecalReceivers.Mode mode,
                                        DecalReceivers.Grid grid, int[] target) {
        oversized.remove(it);
        long cells = DecalReceivers.cells(target);
        long cost = cells + cells / 4;   // cells plus the one-cell border, roughly
        if (cost > budget && budget < DecalReceivers.CAPTURE_BUDGET) { waiting++; return grid; }
        DecalReceivers.Grid next = new DecalReceivers.Grid(mode, target);
        long start = System.nanoTime();
        int made = next.capture((x, y, z) -> flags(level, x, y, z), grid);
        lastCaptureMs = (System.nanoTime() - start) / 1e6;
        maxCaptureMs = Math.max(maxCaptureMs, lastCaptureMs);
        budget -= made;
        probes += made;
        captures++;
        if (grid != null) offsets.remove(grid);
        grids.put(it, next);
        layoutDirty = true;
        return next;
    }

    boolean oversized(DecalFrame.Item it) { return oversized.contains(it); }

    void chunkChanged(int x, int z) {
        for (var grid : grids.values()) if (grid.invalidateChunk(x, z)) chunkChanges++;
    }

    /** Grid of an item, or null. */
    DecalReceivers.Grid grid(DecalFrame.Item it) { return grids.get(it); }

    /** Drops the grids of items that are gone. */
    void retain(java.util.Collection<DecalFrame.Item> alive) {
        if (!oversized.isEmpty()) {
            java.util.Set<DecalFrame.Item> live = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
            live.addAll(alive);
            oversized.retainAll(live);
        }
        if (grids.isEmpty()) return;
        java.util.Set<DecalFrame.Item> keep = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        keep.addAll(alive);
        if (grids.keySet().removeIf(it -> !keep.contains(it))) {
            offsets.keySet().removeIf(g -> !grids.containsValue(g));
            layoutDirty = true;
            if (grids.isEmpty()) idle();
        }
    }

    /** No mask left: frees the pool and the GL texture (an inactive scene keeps no mask memory). */
    private void idle() {
        offsets.clear();
        usedTexels = 0;
        pool = new float[0];
        release();
    }

    /** Removes every grid. */
    void clear() {
        grids.clear();
        oversized.clear();
        idle();
    }

    /**
     * A client block change (server update or local prediction). Updates the grids that contain it: a receiving cell
     * broken or replaced by another block is invalidated, acquiring live decals adopt the surfaces it exposed, projected
     * masks follow the new block.
     */
    void blockChanged(ClientLevel level, BlockPos pos, BlockState before, BlockState after) {
        if (grids.isEmpty() || before == after) return;
        boolean sameBlock = before.getBlock() == after.getBlock();
        int f = -1;
        for (var e : grids.entrySet()) {
            DecalReceivers.Grid g = e.getValue();
            if (!g.contains(pos.getX(), pos.getY(), pos.getZ())) continue;
            if (f < 0) f = flags(level, pos, after);
            boolean acquire = e.getKey().decal.acquireExposed() && !e.getKey().detached();
            int inv = g.invalidated(), acq = g.acquired();
            if (g.change(pos.getX(), pos.getY(), pos.getZ(), sameBlock, f, acquire)) {
                invalidated += g.invalidated() - inv;
                acquired += g.acquired() - acq;
                Integer offset = offsets.get(g);
                if (offset != null) dirtyRows(offset, g.texels());
            }
        }
    }

    /**
     * Packs the grids of this frame's drawn decals into the pool (layout first-come, in draw order, so HERO and nearer
     * decals get room first when the pool is full) and uploads what changed. Returns the mask texture id, or 0 when no
     * drawn decal has a mask.
     */
    int prepare(List<DecalFrame.Item> drawnItems) {
        if (grids.isEmpty()) return 0;
        boolean any = false;
        for (DecalFrame.Item it : drawnItems) {
            DecalReceivers.Grid g = grids.get(it);
            if (g == null) continue;
            any = true;
            if (!offsets.containsKey(g)) layoutDirty = true;
        }
        if (!any) return 0;
        if (layoutDirty) relayout(drawnItems);
        for (var e : offsets.entrySet()) if (e.getKey().dirty()) {
            e.getKey().pack(pool, e.getValue());
            dirtyRows(e.getValue(), e.getKey().texels());
        }
        int rows = Math.max(1, (usedTexels + DecalReceivers.MASK_WIDTH - 1) / DecalReceivers.MASK_WIDTH);
        if (texture == null || textureRows < rows) {
            if (texture != null) texture.release();
            int pow = 4;
            while (pow < rows) pow <<= 1;
            textureRows = Math.min(pow, DecalReceivers.MAX_POOL_TEXELS / DecalReceivers.MASK_WIDTH);
            texture = new DataTexture(DecalReceivers.MASK_WIDTH, textureRows);
            minDirtyRow = 0;
            maxDirtyRow = rows - 1;
        }
        int id;
        if (maxDirtyRow >= minDirtyRow) {
            id = texture.uploadRows(pool, minDirtyRow, Math.min(maxDirtyRow, textureRows - 1) - minDirtyRow + 1);
            minDirtyRow = Integer.MAX_VALUE;
            maxDirtyRow = -1;
        } else id = texture.uploadRows(pool, 0, 0);
        return id;
    }

    /** Texel offset of a drawn item's mask after {@link #prepare}, or -1 (no grid, not captured, or no room). */
    int offset(DecalFrame.Item it) {
        DecalReceivers.Grid g = grids.get(it);
        if (g == null || !g.captured()) return -1;
        Integer o = offsets.get(g);
        return o == null ? -1 : o;
    }

    /** Resident grids. */
    int count() { return grids.size(); }

    /** Mask texels in use. */
    int usedTexels() { return usedTexels; }

    /** Releases the GL texture (resource reload); rebuilt on use. */
    void release() {
        if (texture != null) texture.release();
        texture = null;
        textureRows = 0;
        layoutDirty = true;
    }

    private void relayout(List<DecalFrame.Item> drawnItems) {
        offsets.clear();
        List<DecalReceivers.Grid> order = new ArrayList<>();
        for (DecalFrame.Item it : drawnItems) {
            DecalReceivers.Grid g = grids.get(it);
            if (g != null && !order.contains(g)) order.add(g);
        }
        for (DecalReceivers.Grid g : grids.values()) if (!order.contains(g)) order.add(g);
        int at = 0;
        for (DecalReceivers.Grid g : order) {
            if (at + g.texels() > DecalReceivers.MAX_POOL_TEXELS) { overflow++; continue; }
            offsets.put(g, at);
            at += g.texels();
        }
        usedTexels = at;
        int needFloats = ((at + DecalReceivers.MASK_WIDTH - 1) / DecalReceivers.MASK_WIDTH) * DecalReceivers.MASK_WIDTH * 4;
        if (pool.length < needFloats) pool = new float[Math.max(needFloats, Math.min(pool.length * 2,
            DecalReceivers.MAX_POOL_TEXELS * 4))];
        for (var e : offsets.entrySet()) e.getKey().pack(pool, e.getValue());
        minDirtyRow = 0;
        maxDirtyRow = Math.max(0, (at - 1) / DecalReceivers.MASK_WIDTH);
        layoutDirty = false;
    }

    private void dirtyRows(int offset, int texels) {
        minDirtyRow = Math.min(minDirtyRow, offset / DecalReceivers.MASK_WIDTH);
        maxDirtyRow = Math.max(maxDirtyRow, (offset + texels - 1) / DecalReceivers.MASK_WIDTH);
    }

    private int flags(ClientLevel level, int x, int y, int z) {
        if (!level.getChunkSource().hasChunk(x >> 4, z >> 4)) return 0;
        cursor.set(x, y, z);
        return flags(level, cursor, level.getBlockState(cursor));
    }

    /**
     * Probe flags of a state: SOLID when it has an outline and either collides or is a snow layer (vegetation such as
     * grass and flowers does not receive: entities standing in it would otherwise be painted); OPAQUE when it is a full
     * occluding block.
     */
    static int flags(ClientLevel level, BlockPos pos, BlockState state) {
        if (state.isAir()) return 0;
        int f = 0;
        if (!state.getShape(level, pos).isEmpty()
            && (!state.getCollisionShape(level, pos).isEmpty() || state.getBlock() instanceof SnowLayerBlock)) f |= DecalReceivers.SOLID;
        if (state.isSolidRender(level, pos)) f |= DecalReceivers.OPAQUE;
        return f;
    }

    /** One-line summary (F7, tests). */
    String summary() {
        return String.format(java.util.Locale.ROOT,
            "receivers %d grids · %d mask texels · captures %d (last %.2f ms, max %.2f ms) · waiting %d · invalidated %d · acquired %d · overflow %d · chunk changes %d · rejected %d",
            grids.size(), usedTexels, captures, lastCaptureMs, maxCaptureMs, waiting, invalidated, acquired, overflow, chunkChanges, rejected);
    }
}
