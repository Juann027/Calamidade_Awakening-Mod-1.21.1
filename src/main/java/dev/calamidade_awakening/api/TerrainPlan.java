package dev.calamidade_awakening.api;

import java.util.List;

/**
 * Result of {@link TerrainPlanner#plan} (0.11.0): the ordered positions of a terrain edit and what each becomes,
 * split in batches per chunk section. Pure data, no Minecraft types.
 *
 * <p>Sections are sorted by the distance of their center to the edit origin (nearest first, so the middle goes first
 * under the flash), ties by section y, x and z. Inside a section, entries are sorted by their packed index
 * {@code y << 8 | z << 4 | x} (local coordinates 0..15). The order depends only on the request, never on hash maps.
 */
public final class TerrainPlan {
    /** Becomes air (unless protected). */
    public static final byte CARVE = 0;
    /** Shell floor band: palette entry {@code value} if solid, sealed if fluid, burned if non-solid. */
    public static final byte FLOOR = 1;
    /** Shell wall band, like {@link #FLOOR}. */
    public static final byte WALL = 2;
    /** Shell rim band, like {@link #FLOOR}. */
    public static final byte RIM = 3;
    /** No shell palette: only fluids are sealed and non-solid blocks touching the carved space burned. */
    public static final byte SEAL = 4;
    /** The edit's fill block. */
    public static final byte FILL = 5;
    /** Structure block {@code value} (index into the structure palette). */
    public static final byte STRUCTURE = 6;
    /** Number of actions. */
    public static final int ACTIONS = 7;
    /** (0.22.x) Entries of a section carved in full (indices 0..4095, CARVE, value 0), shared and never written. */
    public static final short[] FULL_INDEX = new short[4096];
    public static final byte[] FULL_ACTION = new byte[4096];
    public static final short[] FULL_VALUE = new short[4096];
    static {
        for (int i = 0; i < 4096; i++) FULL_INDEX[i] = (short) i;
    }

    /**
     * Batch of one chunk section.
     *
     * @param x      section x (block x >> 4)
     * @param y      section y (block y >> 4)
     * @param z      section z (block z >> 4)
     * @param index  packed local positions {@code y << 8 | z << 4 | x}, ascending
     * @param action action per entry
     * @param value  palette entry (bands) or structure palette index (structure); 0 otherwise
     * @param wave   (0.16.6) wave of a progressive plan (a section may then appear once per wave, as slices); 0 otherwise
     */
    public record Section(int x, int y, int z, short[] index, byte[] action, short[] value, int wave) {
        /** A section of a classic (not progressive) plan: wave 0. */
        public Section(int x, int y, int z, short[] index, byte[] action, short[] value) { this(x, y, z, index, action, value, 0); }
        /** Entries in this section. */
        public int size() { return index.length; }
        /**
         * (0.22.x) True when every one of the 4096 cells is carved: the planner then shares {@link #FULL_INDEX},
         * {@link #FULL_ACTION} and {@link #FULL_VALUE} among all such sections instead of copying them.
         */
        public boolean carvedWhole() { return index == FULL_INDEX; }
        /** World block x of entry {@code i}. */
        public int blockX(int i) { return (x << 4) | (index[i] & 15); }
        /** World block y of entry {@code i}. */
        public int blockY(int i) { return (y << 4) | ((index[i] >> 8) & 15); }
        /** World block z of entry {@code i}. */
        public int blockZ(int i) { return (z << 4) | ((index[i] >> 4) & 15); }
        /** Packed section key (same packing as {@link TerrainPlan#sectionKey}). */
        public long key() { return sectionKey(x, y, z); }
    }

    /**
     * (0.16.6) Planning diagnostics.
     *
     * @param scanned  cells whose shape distance was evaluated one by one
     * @param sections sections of the bounding box
     * @param full     sections proven fully carved by the analytic bounds (not scanned)
     * @param empty    sections proven untouched by the analytic bounds (not scanned)
     * @param partial  sections scanned cell by cell
     * @param nanos    planning time on the worker thread, nanoseconds (scheduling included)
     */
    public record Stats(long scanned, int sections, int full, int empty, int partial, long nanos) {
        Stats withNanos(long value) { return new Stats(scanned, sections, full, empty, partial, value); }
    }

    private final List<Section> sections;
    private final int total;
    private final Stats stats;
    private final int[] waveStart;
    private final int[] counts;
    private final int minX, minY, minZ, maxX, maxY, maxZ;
    private final int rotation, structureX, structureY, structureZ;

    TerrainPlan(List<Section> sections, int[] counts, int[] bounds, int rotation, int[] structure, Stats stats) {
        this(sections, counts, bounds, rotation, structure, stats, null);
    }

    TerrainPlan(List<Section> sections, int[] counts, int[] bounds, int rotation, int[] structure, Stats stats, int[] waveStart) {
        this.stats = stats;
        this.waveStart = waveStart;
        this.sections = List.copyOf(sections);
        int sum = 0;
        for (int c : counts) sum += c;
        this.total = sum;
        this.counts = counts.clone();
        minX = bounds[0]; minY = bounds[1]; minZ = bounds[2]; maxX = bounds[3]; maxY = bounds[4]; maxZ = bounds[5];
        this.rotation = rotation;
        structureX = structure[0]; structureY = structure[1]; structureZ = structure[2];
    }

    /** Packed key of a section: 22 bits x, 20 bits y, 22 bits z (like Minecraft's section keys, but not the same packing). */
    public static long sectionKey(int x, int y, int z) {
        return ((long) (x & 0x3FFFFF) << 42) | ((long) (y & 0xFFFFF) << 22) | (z & 0x3FFFFF);
    }

    /** Batches, nearest section first. */
    public List<Section> sections() { return sections; }
    /** Total entries (the planned volume). */
    public int total() { return total; }
    /** Entries with an action ({@link #CARVE} .. {@link #STRUCTURE}). */
    public int count(byte action) { return counts[action]; }
    /** Smallest block x of an entry (inclusive); with no entries, 0. */
    public int minX() { return minX; }
    /** Smallest block y of an entry (inclusive). */
    public int minY() { return minY; }
    /** Smallest block z of an entry (inclusive). */
    public int minZ() { return minZ; }
    /** Largest block x of an entry (inclusive). */
    public int maxX() { return maxX; }
    /** Largest block y of an entry (inclusive). */
    public int maxY() { return maxY; }
    /** Largest block z of an entry (inclusive). */
    public int maxZ() { return maxZ; }
    /** (0.16.6) Planning diagnostics. */
    public Stats stats() { return stats; }

    TerrainPlan withNanos(long nanos) {
        return new TerrainPlan(sections, counts, new int[] {minX, minY, minZ, maxX, maxY, maxZ}, rotation,
            new int[] {structureX, structureY, structureZ}, stats.withNanos(nanos), waveStart);
    }

    /** (0.16.6) True for a plan ordered in waves by {@link TerrainSchedule} (a progressive edit). */
    public boolean progressive() { return waveStart != null; }

    /** (0.16.6) Number of waves of a progressive plan (0 for a classic plan). */
    public int waves() { return waveStart == null ? 0 : waveStart.length - 1; }

    /**
     * (0.16.6) Index in {@link #sections()} of the first slice of wave {@code w}, 0..{@link #waves()} ({@code waves()}
     * gives the slice count). A classic plan answers 0 for 0 and the section count otherwise.
     */
    public int waveStart(int w) {
        if (waveStart == null) return w <= 0 ? 0 : sections.size();
        return waveStart[Math.clamp(w, 0, waveStart.length - 1)];
    }

    /** Structure rotation in 90° clockwise steps, 0..3 (0 without a structure). */
    public int rotation() { return rotation; }
    /** World x of the structure's lowest corner (0 without a structure). */
    public int structureX() { return structureX; }
    /** World y of the structure's lowest corner. */
    public int structureY() { return structureY; }
    /** World z of the structure's lowest corner. */
    public int structureZ() { return structureZ; }
}
