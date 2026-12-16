package dev.calamidade_awakening.terrain;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.lang.reflect.Field;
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
 *
 * <p>Second revision (review of PR #9): a few probes cannot prove that a rule changed by another mod is still vanilla's
 * square, since such a rule may be irregular, depend on the height or differ at a single block. The square is
 * therefore used only when the rule is <b>proven</b> to be the vanilla code ({@link #resolveSpawn} takes that proof as
 * an input: no subclass override, no mixin that names the method, shortcut not disabled in the config). Probes at
 * three heights and along the square's edges stay as a second line against what the proof cannot see (coremods).
 * Without the proof every position is asked, exactly as before 0.21.x.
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

    /** The source's own spawn protection answer at one position (the server's method, or Calamidade's copy of it). */
    @FunctionalInterface
    public interface SpawnOracle {
        boolean protectedAt(int x, int y, int z);
    }

    /**
     * The square to use instead of asking for every position, or null to ask for every position. Null unless
     * {@code proven} (the rule is the vanilla code, see the class comment) and the oracle agrees with the square at every
     * probe. A null {@code candidate} also means per position.
     */
    public static Spawn resolveSpawn(Spawn candidate, boolean proven, int[] probes, SpawnOracle oracle) {
        if (!proven || candidate == null) return null;
        for (int i = 0; i + 2 < probes.length; i += 3) {
            int x = probes[i], y = probes[i + 1], z = probes[i + 2];
            if (oracle.protectedAt(x, y, z) != candidate.covers(x, z)) return null;
        }
        return candidate;
    }

    /**
     * Probe positions (x, y, z triples, no duplicates) inside the box: the four corners, the centre, the point closest to
     * the spawn and the points on both sides of each edge of the square ({@code spawn ± radius}, {@code ± (radius + 1)}),
     * each at the lowest, middle and highest y of the box.
     */
    public static int[] spawnProbes(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, int spawnX, int spawnZ,
                                    int radius) {
        int cx = clamp(spawnX, minX, maxX), cz = clamp(spawnZ, minZ, maxZ);
        int midX = (minX + maxX) >> 1, midZ = (minZ + maxZ) >> 1;
        int[][] columns = {
            {minX, minZ}, {maxX, minZ}, {minX, maxZ}, {maxX, maxZ}, {midX, midZ}, {cx, cz},
            {spawnX - radius - 1, cz}, {spawnX - radius, cz}, {spawnX + radius, cz}, {spawnX + radius + 1, cz},
            {cx, spawnZ - radius - 1}, {cx, spawnZ - radius}, {cx, spawnZ + radius}, {cx, spawnZ + radius + 1}};
        int[] ys = {minY, (minY + maxY) >> 1, maxY};
        LongOpenHashSet seen = new LongOpenHashSet();
        int[] out = new int[columns.length * ys.length * 3];
        int n = 0;
        for (int[] c : columns) {
            int x = clamp(c[0], minX, maxX), z = clamp(c[1], minZ, maxZ);
            for (int y : ys) {
                if (!seen.add(((long) x & 0x1FFFFF) << 42 | ((long) y & 0x1FFFFF) << 21 | ((long) z & 0x1FFFFF))) continue;
                out[n++] = x; out[n++] = y; out[n++] = z;
            }
        }
        return java.util.Arrays.copyOf(out, n);
    }

    /**
     * True when a tree of annotation values names {@code method} or could select it without naming it: a string that
     * contains the name, a wildcard ({@code "*"}, or one that starts with {@code "*"}) or a regular-expression selector
     * ({@code "/.../"}). Lists and arrays are walked; any other object is walked through a {@code values} field (ASM's
     * {@code AnnotationNode}), so a nested {@code @At} or {@code @Desc} is seen too. Used on the mixins applied to the
     * server classes; anything it cannot read counts as a mention (conservative).
     */
    public static boolean mentions(Object node, String method) {
        return mentions(node, method, 0);
    }

    private static boolean mentions(Object node, String method, int depth) {
        if (node == null) return false;
        if (depth > 32) return true;
        if (node instanceof String text) {
            String t = text.strip();
            return t.contains(method) || t.equals("*") || t.startsWith("*") || (t.length() > 1 && t.startsWith("/") && t.endsWith("/"));
        }
        if (node instanceof Number || node instanceof Boolean || node instanceof Character || node instanceof Enum<?>)
            return false;
        if (node instanceof Iterable<?> list) {
            for (Object o : list) if (mentions(o, method, depth + 1)) return true;
            return false;
        }
        if (node instanceof Object[] array) {
            for (Object o : array) if (mentions(o, method, depth + 1)) return true;
            return false;
        }
        if (node.getClass().isArray()) return false;   // primitive arrays hold no names
        try {
            Field values = node.getClass().getField("values");
            return mentions(values.get(node), method, depth + 1);
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            // ASM's enum values are String[2] {descriptor, name} (handled above); a Type names a class, not a method.
            return !node.getClass().getName().equals("org.objectweb.asm.Type");
        }
    }

    /**
     * Horizontal point of the box [minX, maxX] x [minZ, maxZ] closest to (x, z): where a spawn square first reaches
     * the box. Used to choose positions for the cross-check against the server's own answer.
     */
    public static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
