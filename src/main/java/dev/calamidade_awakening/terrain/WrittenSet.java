package dev.calamidade_awakening.terrain;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

/**
 * Positions a batch write changed (0.22.x), for the outer shell pass ({@link TerrainBorder}). One bit per block in a
 * 4096-bit mask per section instead of one hash entry per block: a section carved whole is marked in one step and
 * lists only its faces for the scan, and a lookup in the section of the previous lookup costs a shift and a mask.
 * Server thread only.
 */
final class WrittenSet {
    private final Long2ObjectOpenHashMap<long[]> masks = new Long2ObjectOpenHashMap<>();
    /** Positions to scan, in the order they were added (each once). */
    private final LongArrayList scan = new LongArrayList();
    private long lastKey = Long.MIN_VALUE;
    private long[] last;

    private long[] mask(long key, boolean create) {
        if (key == lastKey) return last;
        long[] mask = masks.get(key);
        if (mask == null) {
            if (!create) return null;
            mask = new long[64];
            masks.put(key, mask);
        }
        lastKey = key;
        last = mask;
        return mask;
    }

    private static long sectionKey(int x, int y, int z) { return SectionPos.asLong(x >> 4, y >> 4, z >> 4); }

    private static int bit(int x, int y, int z) { return (y & 15) << 8 | (z & 15) << 4 | (x & 15); }

    /** Adds a written position; false when it was already there. */
    boolean add(long pos) {
        int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
        long[] mask = mask(sectionKey(x, y, z), true);
        int bit = bit(x, y, z);
        long word = mask[bit >>> 6], flag = 1L << (bit & 63);
        if ((word & flag) != 0) return false;
        mask[bit >>> 6] = word | flag;
        scan.add(pos);
        return true;
    }

    /**
     * Marks a whole section written. Only blocks on its six faces are listed for the scan: an inner block's six
     * neighbours are in the section, so it can have no unwritten neighbour. Faces already listed are not listed again.
     */
    void addSection(int sectionX, int sectionY, int sectionZ) {
        long[] mask = mask(SectionPos.asLong(sectionX, sectionY, sectionZ), true);
        int bx = sectionX << 4, by = sectionY << 4, bz = sectionZ << 4;
        for (int y = 0; y < 16; y++)
            for (int z = 0; z < 16; z++)
                for (int x = 0; x < 16; x++) {
                    int bit = y << 8 | z << 4 | x;
                    long flag = 1L << (bit & 63);
                    boolean listed = (mask[bit >>> 6] & flag) != 0;
                    if (!listed && (x == 0 || x == 15 || y == 0 || y == 15 || z == 0 || z == 15))
                        scan.add(BlockPos.asLong(bx + x, by + y, bz + z));
                }
        java.util.Arrays.fill(mask, -1L);
    }

    boolean contains(long pos) {
        int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
        long[] mask = mask(sectionKey(x, y, z), false);
        if (mask == null) return false;
        int bit = bit(x, y, z);
        return (mask[bit >>> 6] & (1L << (bit & 63))) != 0;
    }

    /** Positions to scan, in the order they were added. */
    long[] toLongArray() { return scan.toLongArray(); }

    /** Positions listed for the scan (every written block except the inner blocks of whole sections). */
    int size() { return scan.size(); }

    boolean isEmpty() { return scan.isEmpty(); }
}
