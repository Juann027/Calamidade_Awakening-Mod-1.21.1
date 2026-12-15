package dev.calamidade_awakening.terrain;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.ToLongFunction;

/**
 * Pure parts of {@link TerrainGuard} (0.21.x compute study): the per-position work of a protection check, without
 * Minecraft types, so it can be tested and measured outside the game.
 *
 * <p>The check visits every planned position (73 508 for an r24 sphere with a shell of 2). Two pieces of it repeated
 * work that does not depend on the position: the spawn protection answer for the source (operator lookup, spawn
 * position, server options) and the matching of the positions the explosion listeners kept. {@link Spawn} resolves the
 * first once per check; {@link #keptByListeners} skips hashing when the listeners left the list as offered.
 */
public final class GuardRules {
    private GuardRules() {}

    /**
     * Spawn protection resolved once per check: a position is protected when its horizontal Chebyshev distance to the
     * spawn is at most {@code radius} (vanilla's square). {@link #NONE} protects nothing.
     */
    public record Spawn(boolean active, int spawnX, int spawnZ, int radius) {
        public static final Spawn NONE = new Spawn(false, 0, 0, 0);

        public static Spawn of(int spawnX, int spawnZ, int radius) {
            return radius < 0 ? NONE : new Spawn(true, spawnX, spawnZ, radius);
        }

        public boolean covers(int x, int z) {
            return active && Math.max(Math.abs(x - spawnX), Math.abs(z - spawnZ)) <= radius;
        }
    }

    /**
     * Calls {@code allow} with the index of every offered entry that the explosion listeners kept, and returns how many
     * they removed. Same answer as matching every offered key against a set of the kept keys: when the listeners left
     * the list with the same size and the same keys in the same order, every entry is kept and no set is built.
     */
    public static <T> int keptByListeners(List<T> offered, List<? extends T> kept, ToLongFunction<? super T> key,
                                          IntConsumer allow) {
        int n = offered.size();
        if (kept.size() == n && sameOrder(offered, kept, key)) {
            for (int i = 0; i < n; i++) allow.accept(i);
            return 0;
        }
        LongOpenHashSet keys = new LongOpenHashSet(kept.size());
        for (T k : kept) keys.add(key.applyAsLong(k));
        int removed = 0;
        for (int i = 0; i < n; i++) {
            if (keys.contains(key.applyAsLong(offered.get(i)))) allow.accept(i);
            else removed++;
        }
        return removed;
    }

    private static <T> boolean sameOrder(List<T> offered, List<? extends T> kept, ToLongFunction<? super T> key) {
        for (int i = 0, n = offered.size(); i < n; i++) {
            T a = offered.get(i);
            T b = kept.get(i);
            if (a != b && key.applyAsLong(a) != key.applyAsLong(b)) return false;
        }
        return true;
    }

    /**
     * Horizontal point of the box [minX, maxX] x [minZ, maxZ] closest to (x, z): where a spawn square first reaches
     * the box. Used to choose positions for the cross-check against the server's own answer.
     */
    public static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
