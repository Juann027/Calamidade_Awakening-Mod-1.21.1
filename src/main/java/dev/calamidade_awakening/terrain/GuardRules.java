package dev.calamidade_awakening.terrain;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.lang.reflect.Field;
import java.util.function.UnaryOperator;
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

        /** (0.22.x) Whether the square covers any column of the box {@code minX..maxX} by {@code minZ..maxZ}. */
        public boolean coversAny(int minX, int minZ, int maxX, int maxZ) {
            return active && maxX >= spawnX - radius && minX <= spawnX + radius
                && maxZ >= spawnZ - radius && minZ <= spawnZ + radius;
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
     *
     * <p>Since the review of phase B it also counts Mixin's other ways to select a method without its Mojang name: a
     * target selector with a regular expression in a part ({@code name=/.../}, {@code desc=/.../}, {@code owner=/.../}), a
     * dynamic selector ({@code "@..."}, resolved from an {@code @Desc} elsewhere) and, through {@code remap}, a name that
     * only becomes the method after the mixin's reference map translates it (mixins written against other mappings).
     */
    public static boolean mentions(Object node, String method) {
        return mentions(node, method, UnaryOperator.identity(), 0);
    }

    /** As {@link #mentions(Object, String)}, also testing each string after {@code remap} (a mixin's reference map). */
    public static boolean mentions(Object node, String method, UnaryOperator<String> remap) {
        return mentions(node, method, remap, 0);
    }

    private static final java.util.regex.Pattern REGEX_PART = java.util.regex.Pattern.compile("(?:owner|name|desc)\\s*=\\s*/");

    static boolean selects(String text, String method) {
        String t = text.strip();
        return t.contains(method) || t.equals("*") || t.startsWith("*") || (t.length() > 1 && t.startsWith("/") && t.endsWith("/"))
            || t.startsWith("@") || REGEX_PART.matcher(t).find();
    }

    private static boolean mentions(Object node, String method, UnaryOperator<String> remap, int depth) {
        if (node == null) return false;
        if (depth > 32) return true;
        if (node instanceof String text) {
            if (selects(text, method)) return true;
            String mapped = remap.apply(text);
            return mapped != null && !mapped.equals(text) && selects(mapped, method);
        }
        if (node instanceof Number || node instanceof Boolean || node instanceof Character || node instanceof Enum<?>)
            return false;
        if (node instanceof Iterable<?> list) {
            for (Object o : list) if (mentions(o, method, remap, depth + 1)) return true;
            return false;
        }
        if (node instanceof Object[] array) {
            for (Object o : array) if (mentions(o, method, remap, depth + 1)) return true;
            return false;
        }
        if (node.getClass().isArray()) return false;   // primitive arrays hold no names
        try {
            Field values = node.getClass().getField("values");
            return mentions(values.get(node), method, remap, depth + 1);
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            // ASM's enum values are String[2] {descriptor, name} (handled above); a Type names a class, not a method.
            return !node.getClass().getName().equals("org.objectweb.asm.Type");
        }
    }

    /**
     * True when a mixin's annotations use a method name that the target cannot be shown to have: a {@code method}
     * selector (implicit owner, or one of {@code owners}) or an {@code @At} {@code target} on one of {@code owners}
     * whose name is not among {@code names} (the methods the server classes really have at run time, Mojang names on
     * NeoForge). Such a name only becomes a real method after a reference map translates it (a mixin written against
     * other mappings), so what it targets cannot be known here and the caller must count it as touching the spawn rule.
     * Owners are internal names ({@code net/minecraft/server/MinecraftServer}). Unreadable values count as unresolved.
     */
    public static boolean unresolved(Object node, java.util.Set<String> names, java.util.Set<String> owners) {
        return unresolved(node, names, owners, 0);
    }

    private static boolean unresolved(Object node, java.util.Set<String> names, java.util.Set<String> owners, int depth) {
        if (node == null || node instanceof String || node instanceof Number || node instanceof Boolean
            || node instanceof Character || node instanceof Enum<?>) return false;
        if (depth > 32) return true;
        if (node instanceof Iterable<?> list) {
            for (Object o : list) if (unresolved(o, names, owners, depth + 1)) return true;
            return false;
        }
        if (node instanceof Object[] array) {
            for (Object o : array) if (unresolved(o, names, owners, depth + 1)) return true;
            return false;
        }
        if (node.getClass().isArray()) return false;
        List<?> values;
        try {
            Object v = node.getClass().getField("values").get(node);
            if (v == null) return false;
            values = (List<?>) v;
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            return !node.getClass().getName().equals("org.objectweb.asm.Type");
        }
        for (int i = 0; i + 1 < values.size(); i += 2) {
            Object key = values.get(i), value = values.get(i + 1);
            if ("method".equals(key) || "target".equals(key)) {
                boolean implicit = "method".equals(key);
                for (String selector : strings(value))
                    if (!resolves(selector, implicit, names, owners)) return true;
            }
            if (unresolved(value, names, owners, depth + 1)) return true;
        }
        return false;
    }

    private static List<String> strings(Object value) {
        if (value instanceof String text) return List.of(text);
        List<String> out = new java.util.ArrayList<>();
        if (value instanceof Iterable<?> list) for (Object o : list) if (o instanceof String text) out.add(text);
        if (value instanceof Object[] array) for (Object o : array) if (o instanceof String text) out.add(text);
        return out;
    }

    /**
     * True when {@code selector} names a method the target is known to have, or a member of a class that is not a
     * server class (not about the spawn rule). Wildcards, regular expressions and dynamic selectors are left to
     * {@link #mentions}. A selector with no owner refers to the mixin's target when {@code implicit}.
     */
    static boolean resolves(String selector, boolean implicit, java.util.Set<String> names, java.util.Set<String> owners) {
        String t = selector.strip();
        if (t.isEmpty() || t.equals("*") || t.startsWith("*") || t.startsWith("/") || t.startsWith("@")) return true;
        String owner = null, rest = t;
        if (t.startsWith("L") && t.indexOf(';') > 0 && (t.indexOf('(') < 0 || t.indexOf(';') < t.indexOf('('))) {
            owner = t.substring(1, t.indexOf(';'));
            rest = t.substring(t.indexOf(';') + 1);
        } else {
            int cut = firstOf(t, '(', ':');
            String head = cut < 0 ? t : t.substring(0, cut);
            int dot = head.lastIndexOf('.');
            if (dot > 0) {
                owner = head.substring(0, dot).replace('.', '/');
                rest = t.substring(dot + 1);
            }
        }
        if (owner == null ? !implicit : !owners.contains(owner)) return true;
        int cut = firstOf(rest, '(', ':');
        String name = (cut < 0 ? rest : rest.substring(0, cut)).strip();
        if (name.endsWith("*")) return true;
        return names.contains(name);
    }

    /** True when a list of annotation nodes holds one whose {@code desc} is {@code desc}; unreadable nodes count. */
    public static boolean annotated(Object list, String desc) {
        if (!(list instanceof Iterable<?> nodes)) return false;
        for (Object node : nodes) {
            try {
                if (desc.equals(node.getClass().getField("desc").get(node))) return true;
            } catch (ReflectiveOperationException | RuntimeException unreadable) {
                return true;
            }
        }
        return false;
    }

    private static int firstOf(String text, char a, char b) {
        int i = text.indexOf(a), j = text.indexOf(b);
        return i < 0 ? j : j < 0 ? i : Math.min(i, j);
    }

    /**
     * Horizontal point of the box [minX, maxX] x [minZ, maxZ] closest to (x, z): where a spawn square first reaches
     * the box. Used to choose positions for the cross-check against the server's own answer.
     */
    public static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
