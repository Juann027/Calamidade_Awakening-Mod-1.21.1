package dev.calamidade_awakening.api;

/**
 * Receiver masks of surface decals (0.16.7 receiver fix): which world cells may show a decal. Pure (no Minecraft
 * types): the client feeds it a {@link Probe} over the level and block-change notifications; the surface pass reads the
 * packed bits ({@code caDecalReceiver} in {@code calamidade_decal.glsl} mirrors {@link #visible}: change one, change the
 * other and run {@code testDecals}). Not public API.
 *
 * <p>A {@link Grid} covers the world-axis-aligned cells around one decal's box (plus one cell of margin). In
 * {@link Mode#LOCKED} it is captured once, when the decal activates: a cell <i>receives</i> when it held a receiving
 * block with at least one face toward a non-opaque cell, and every non-opaque cell is recorded as <i>open</i>. A pixel
 * shows the decal only when the cell behind its surface receives and the cell its surface faces was open, so entities
 * and blocks placed later (both in cells that were open) occlude the decal without receiving it, and a hole dug next
 * to a receiving cell (not open at capture) does not decorate the hole's walls. Block changes clear a receiving cell
 * broken or replaced by another block, permanently; with acquisition, a cell that becomes open lets its original
 * neighbours receive toward it (progressive terrain fronts). {@link Mode#SOLID} (projected decals that skip entities)
 * tracks the cells currently holding a receiving block, with no face test.
 */
public final class DecalReceivers {
    private DecalReceivers() {}

    /** Most cells of one grid (a ground decal of radius 64 with depth 24 needs about 850 000). */
    public static final int MAX_CELLS = 1 << 20;
    /** Mask bits per RGBA32F texel (16 per channel, exact in a float). */
    public static final int BITS_PER_TEXEL = 64;
    /** Width of the shared mask texture, texels. */
    public static final int MASK_WIDTH = 1024;
    /** Most mask texels resident at once (16 M bits, 4 MiB of RGBA32F). */
    public static final int MAX_POOL_TEXELS = MASK_WIDTH * 256;
    /** Cells probed per frame for captures (a larger capture waits for a frame that has not probed yet). */
    public static final int CAPTURE_BUDGET = 1 << 18;

    /** Probe flag: the cell holds a block that receives decals. */
    public static final int SOLID = 1;
    /** Probe flag: the cell holds a full occluding block (its neighbours' faces toward it are hidden). */
    public static final int OPAQUE = 2;

    /** Mask kind. */
    public enum Mode {
        /** No mask: every surface in the box receives (projected decals that also paint entities). */
        NONE,
        /** Surface-locked: original receiving cells and the open cells they faced. */
        LOCKED,
        /** Projected without entities: cells currently holding a receiving block. */
        SOLID
    }

    /** Fail closed: a missing offset cannot turn a mask request into mode NONE. */
    public static boolean drawable(Mode mode, int offset) {
        return mode == Mode.NONE || offset >= 0;
    }

    /** World access of a capture: {@link #SOLID} and {@link #OPAQUE} flags of a cell. */
    @FunctionalInterface
    public interface Probe {
        /** Flags of the cell (x, y, z). */
        int flags(int x, int y, int z);
    }

    /** Mask texels a grid of {@code cells} cells needs in a mode (LOCKED keeps two masks: receivers and open cells). */
    public static int texels(Mode mode, int cells) {
        int one = (cells + BITS_PER_TEXEL - 1) / BITS_PER_TEXEL;
        return mode == Mode.LOCKED ? 2 * one : mode == Mode.SOLID ? one : 0;
    }

    /**
     * Cell bounds {minX, minY, minZ, maxX, maxY, maxZ} (inclusive) of a decal box: center c, unit axes n (normal), t
     * (length), w (width), half-width hw, half-length hl, half-depth depth, plus {@code margin} cells on every side.
     */
    public static int[] bounds(double[] c, double[] n, double[] t, double[] w, double hw, double hl, double depth, int margin) {
        int[] out = new int[6];
        for (int a = 0; a < 3; a++) {
            double e = Math.abs(w[a]) * hw + Math.abs(t[a]) * hl + Math.abs(n[a]) * depth;
            out[a] = (int) Math.floor(c[a] - e) - margin;
            out[a + 3] = (int) Math.floor(c[a] + e) + margin;
        }
        return out;
    }

    /** Cells of bounds. */
    public static long cells(int[] b) { return (long) (b[3] - b[0] + 1) * (b[4] - b[1] + 1) * (b[5] - b[2] + 1); }

    /** True when bounds {@code inner} lie inside bounds {@code outer}. */
    public static boolean inside(int[] inner, int[] outer) {
        for (int a = 0; a < 3; a++) if (inner[a] < outer[a] || inner[a + 3] > outer[a + 3]) return false;
        return true;
    }

    /**
     * Bounds of a grid that must cover {@code needed} after {@code old}: the union, padded by half the needed extent
     * (at least 2 cells) so a growing or moving decal recaptures rarely; without the padding, or without the union,
     * when that would pass {@link #MAX_CELLS}. Null when even {@code needed} is too large.
     */
    public static int[] grow(int[] needed, int[] old) {
        if (cells(needed) > MAX_CELLS) return null;
        int[] u = needed.clone();
        if (old != null) for (int a = 0; a < 3; a++) { u[a] = Math.min(u[a], old[a]); u[a + 3] = Math.max(u[a + 3], old[a + 3]); }
        int[] padded = u.clone();
        for (int a = 0; a < 3; a++) {
            int pad = Math.max(2, (needed[a + 3] - needed[a] + 1) / 2);
            padded[a] -= pad;
            padded[a + 3] += pad;
        }
        if (cells(padded) <= MAX_CELLS) return padded;
        if (cells(u) <= MAX_CELLS) return u;
        return needed.clone();
    }

    /** Sets bit {@code index} of the mask that starts at texel {@code offset} of {@code pool} (RGBA floats). */
    public static void setBit(float[] pool, int offset, int index) {
        int k = (offset + index / BITS_PER_TEXEL) * 4 + (index % BITS_PER_TEXEL) / 16;
        int v = (int) pool[k];
        pool[k] = v | (1 << (index % 16));
    }

    /** Reads bit {@code index} of the mask at texel {@code offset} (the GLSL lookup's mirror). */
    public static boolean bit(float[] pool, int offset, int index) {
        int k = (offset + index / BITS_PER_TEXEL) * 4 + (index % BITS_PER_TEXEL) / 16;
        return (((int) (pool[k] + .5f)) >> (index % 16) & 1) == 1;
    }

    /**
     * Dominant axis of a surface normal as a unit step {dx, dy, dz} (the cell a surface faces is the cell behind it
     * plus this step). Mirror of the shader.
     */
    public static int[] axis(double nx, double ny, double nz) {
        double ax = Math.abs(nx), ay = Math.abs(ny), az = Math.abs(nz);
        if (ax > ay && ax > az) return new int[] {nx > 0 ? 1 : -1, 0, 0};
        if (ay > az) return new int[] {0, ny > 0 ? 1 : -1, 0};
        return new int[] {0, 0, nz > 0 ? 1 : -1};
    }

    /** The receiver mask of one decal. Render thread only. */
    public static final class Grid {
        /** Minimum cell and size. */
        public final int x0, y0, z0, nx, ny, nz;
        /** Mask kind. */
        public final Mode mode;
        private final long[] receive, open, original;
        private boolean captured;
        /** Set when the bits changed since the last {@link #pack}. */
        private boolean dirty = true;
        /** Counters: receiving cells invalidated and acquired since the capture. */
        private int invalidated, acquired;

        /** An empty grid over inclusive bounds {minX, minY, minZ, maxX, maxY, maxZ}. */
        public Grid(Mode mode, int[] b) {
            if (mode == Mode.NONE) throw new IllegalArgumentException("A NONE decal has no mask");
            this.mode = mode;
            x0 = b[0]; y0 = b[1]; z0 = b[2];
            nx = b[3] - b[0] + 1; ny = b[4] - b[1] + 1; nz = b[5] - b[2] + 1;
            long cells = (long) nx * ny * nz;
            if (nx < 1 || ny < 1 || nz < 1 || cells > MAX_CELLS) throw new IllegalArgumentException("Grid size " + cells);
            int words = (int) ((cells + 63) / 64);
            receive = new long[words];
            open = mode == Mode.LOCKED ? new long[words] : null;
            original = mode == Mode.LOCKED ? new long[words] : null;
        }

        private java.util.Set<Long> changedChunks;

        /** Include the one-cell probe border. A recapture preserves history outside replaced chunks. */
        public boolean invalidateChunk(int x, int z) {
            if (x < ((x0 - 1) >> 4) || x > ((x0 + nx) >> 4)
                    || z < ((z0 - 1) >> 4) || z > ((z0 + nz) >> 4)) return false;
            if (changedChunks == null) changedChunks = new java.util.HashSet<>();
            changedChunks.add(chunkKey(x, z));
            captured = false;
            return true;
        }

        private static long chunkKey(int x, int z) { return ((long) x << 32) | (z & 0xffffffffL); }

        /** Cells. */
        public int cells() { return nx * ny * nz; }
        /** Bounds {minX, minY, minZ, maxX, maxY, maxZ}. */
        public int[] bounds() { return new int[] {x0, y0, z0, x0 + nx - 1, y0 + ny - 1, z0 + nz - 1}; }
        /** True once captured. */
        public boolean captured() { return captured; }
        /** Mask texels (see {@link DecalReceivers#texels}). */
        public int texels() { return DecalReceivers.texels(mode, cells()); }
        /** Receiving cells invalidated by block changes. */
        public int invalidated() { return invalidated; }
        /** Cells that joined by acquisition. */
        public int acquired() { return acquired; }
        /** True when the bits changed since the last pack. */
        public boolean dirty() { return dirty; }

        /** True when the cell is inside the grid. */
        public boolean contains(int x, int y, int z) {
            return x >= x0 && y >= y0 && z >= z0 && x < x0 + nx && y < y0 + ny && z < z0 + nz;
        }

        /** Linear index of a cell inside the grid (x fastest, then z, then y). Mirror of the shader. */
        public int index(int x, int y, int z) { return (x - x0) + nx * ((z - z0) + nz * (y - y0)); }

        /**
         * Captures the grid from the world: one probe per cell plus a one-cell border (neighbours of edge cells).
         * Returns the probes made. With {@code previous}, cells it covers keep its bits (its history wins: invalidated
         * cells stay invalid, acquired cells stay acquired).
         */
        public int capture(Probe probe, Grid previous) {
            int bx = nx + 2, by = ny + 2, bz = nz + 2;
            byte[] flags = new byte[bx * by * bz];
            int probes = 0;
            for (int y = 0; y < by; y++)
                for (int z = 0; z < bz; z++)
                    for (int x = 0; x < bx; x++) {
                        flags[x + bx * (z + bz * y)] = (byte) probe.flags(x0 + x - 1, y0 + y - 1, z0 + z - 1);
                        probes++;
                    }
            for (int y = 0; y < ny; y++)
                for (int z = 0; z < nz; z++)
                    for (int x = 0; x < nx; x++) {
                        int i = x + nx * (z + nz * y);
                        int f = flags[(x + 1) + bx * ((z + 1) + bz * (y + 1))];
                        boolean solid = (f & SOLID) != 0;
                        if (mode == Mode.SOLID) {
                            if (solid) set(receive, i);
                            continue;
                        }
                        if ((f & OPAQUE) == 0) set(open, i);
                        if (!solid) continue;
                        set(original, i);
                        boolean exposed = false;
                        for (int[] d : DIRS) {
                            int g = flags[(x + 1 + d[0]) + bx * ((z + 1 + d[2]) + bz * (y + 1 + d[1]))];
                            if ((g & OPAQUE) == 0) { exposed = true; break; }
                        }
                        if (exposed) set(receive, i);
                    }
            if (previous != null && previous.mode == mode) {
                for (int y = 0; y < ny; y++)
                    for (int z = 0; z < nz; z++)
                        for (int x = 0; x < nx; x++) {
                            int wx = x0 + x, wy = y0 + y, wz = z0 + z;
                            if (!previous.contains(wx, wy, wz)) continue;
                            if (previous.changedChunks != null && previous.changedChunks.contains(chunkKey(wx >> 4, wz >> 4))) continue;
                            int i = x + nx * (z + nz * y), j = previous.index(wx, wy, wz);
                            put(receive, i, get(previous.receive, j));
                            if (mode == Mode.LOCKED) {
                                put(open, i, get(previous.open, j));
                                put(original, i, get(previous.original, j));
                            }
                        }
                invalidated = previous.invalidated;
                acquired = previous.acquired;
            }
            captured = true;
            dirty = true;
            return probes;
        }

        /**
         * A block changed at (x, y, z) (client block update). {@code sameBlock}: the old and new states are the same
         * block (a property change such as a grass block turning snowy is not a replacement). {@code flags}: the new
         * state's probe flags. {@code acquire}: exposed original cells may join. Returns true when the mask changed.
         */
        public boolean change(int x, int y, int z, boolean sameBlock, int flags, boolean acquire) {
            if (!captured || !contains(x, y, z)) return false;
            int i = index(x, y, z);
            boolean changed = false;
            if (mode == Mode.SOLID) {
                boolean solid = (flags & SOLID) != 0;
                if (get(receive, i) != solid) { put(receive, i, solid); changed = true; }
            } else if (!sameBlock) {
                if (get(original, i)) {
                    clear(original, i);
                    if (get(receive, i)) { clear(receive, i); invalidated++; }
                    changed = true;
                }
                if (acquire && (flags & OPAQUE) == 0) {
                    if (!get(open, i)) { set(open, i); changed = true; }
                    for (int[] d : DIRS) {
                        int ax = x + d[0], ay = y + d[1], az = z + d[2];
                        if (!contains(ax, ay, az)) continue;
                        int j = index(ax, ay, az);
                        if (get(original, j) && !get(receive, j)) { set(receive, j); acquired++; changed = true; }
                    }
                }
            }
            if (changed) dirty = true;
            return changed;
        }

        /** True when the cell receives the decal (bit of the receiver mask). */
        public boolean receives(int x, int y, int z) { return contains(x, y, z) && get(receive, index(x, y, z)); }

        /** True when the cell was (or became, by acquisition) open (LOCKED only; SOLID: always). */
        public boolean open(int x, int y, int z) {
            if (mode != Mode.LOCKED) return true;
            return contains(x, y, z) && get(open, index(x, y, z));
        }

        /**
         * True when a surface of the cell (x, y, z) facing along the unit step (dx, dy, dz) shows the decal: the cell
         * receives and, when locked, the faced cell is open. Mirror of {@code caDecalReceiver}.
         */
        public boolean visible(int x, int y, int z, int dx, int dy, int dz) {
            return receives(x, y, z) && (mode != Mode.LOCKED || open(x + dx, y + dy, z + dz));
        }

        /**
         * Writes the masks at texel {@code offset} of {@code pool}: the receiver bits, then (LOCKED) the open bits
         * {@code ceil(cells / 64)} texels further. Clears the range first; clears the dirty flag.
         */
        public void pack(float[] pool, int offset) {
            int one = (cells() + BITS_PER_TEXEL - 1) / BITS_PER_TEXEL;
            java.util.Arrays.fill(pool, offset * 4, (offset + texels()) * 4, 0f);
            packOne(receive, pool, offset);
            if (mode == Mode.LOCKED) packOne(open, pool, offset + one);
            dirty = false;
        }

        private void packOne(long[] bits, float[] pool, int offset) {
            for (int w = 0; w < bits.length; w++) {
                long word = bits[w];
                // 64 bits per word = one texel: four 16-bit channels.
                int k = (offset + w) * 4;
                pool[k] = (float) (word & 0xFFFF);
                pool[k + 1] = (float) ((word >>> 16) & 0xFFFF);
                pool[k + 2] = (float) ((word >>> 32) & 0xFFFF);
                pool[k + 3] = (float) ((word >>> 48) & 0xFFFF);
            }
        }

        private static final int[][] DIRS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

        private static boolean get(long[] b, int i) { return (b[i >>> 6] >>> (i & 63) & 1L) != 0; }
        private static void set(long[] b, int i) { b[i >>> 6] |= 1L << (i & 63); }
        private static void clear(long[] b, int i) { b[i >>> 6] &= ~(1L << (i & 63)); }
        private static void put(long[] b, int i, boolean v) { if (v) set(b, i); else clear(b, i); }
    }
}
