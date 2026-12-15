package dev.calamidade_awakening.terrain;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Pure parts of the terrain protection check (0.21.x compute study): the spawn square resolved once gives the same
 * answer as vanilla's per-position rule, and matching the positions kept by the explosion listeners gives the same
 * allowed set and count as the hash-set matching it replaces, for unchanged, shortened, reordered, replaced and grown
 * lists. Run by FrameBudgetCheck.
 */
public final class GuardRulesCheck {
    private GuardRulesCheck() {}

    public static void run() {
        spawnSquare();
        matching();
        System.out.println("GuardRulesCheck PASS: spawn square and kept-position matching agree with the reference");
    }

    /** Vanilla's rule as TerrainGuard.spawnArea writes it: Chebyshev distance to the spawn up to the radius. */
    private static boolean reference(int spawnX, int spawnZ, int radius, int x, int z) {
        return Math.max(Math.abs(x - spawnX), Math.abs(z - spawnZ)) <= radius;
    }

    private static void spawnSquare() {
        Random random = new Random(7);
        for (int t = 0; t < 2_000; t++) {
            int sx = random.nextInt(2001) - 1000, sz = random.nextInt(2001) - 1000, radius = random.nextInt(40);
            GuardRules.Spawn rule = GuardRules.Spawn.of(sx, sz, radius);
            for (int k = 0; k < 50; k++) {
                int x = sx + random.nextInt(121) - 60, z = sz + random.nextInt(121) - 60;
                require(rule.covers(x, z) == reference(sx, sz, radius, x, z), "spawn square differs at " + x + "," + z);
                require(!GuardRules.Spawn.NONE.covers(x, z), "NONE protects " + x + "," + z);
            }
        }
        require(GuardRules.Spawn.of(0, 0, 0).covers(0, 0) && !GuardRules.Spawn.of(0, 0, 0).covers(1, 0), "radius 0");
        require(!GuardRules.Spawn.of(0, 0, -1).active(), "negative radius must protect nothing");
        require(GuardRules.clamp(5, 0, 3) == 3 && GuardRules.clamp(-5, 0, 3) == 0 && GuardRules.clamp(2, 0, 3) == 2, "clamp");
    }

    private record Key(long value) {}

    /** The matching before 0.21.x: every offered key looked up in a set of the kept keys. */
    private static int referenceMatch(List<Key> offered, List<Key> kept, BitSet allowed) {
        Set<Long> keys = new HashSet<>();
        for (Key k : kept) keys.add(k.value());
        int removed = 0;
        for (int i = 0; i < offered.size(); i++) {
            if (keys.contains(offered.get(i).value())) allowed.set(i);
            else removed++;
        }
        return removed;
    }

    private static void matching() {
        Random random = new Random(11);
        for (int t = 0; t < 500; t++) {
            int n = random.nextInt(300);
            List<Key> offered = new ArrayList<>(n);
            for (int i = 0; i < n; i++) offered.add(new Key(random.nextLong() & 0xFFFFFFFFFFL));
            List<Key> kept = new ArrayList<>(offered);
            switch (t % 6) {
                case 0 -> {}                                                    // listeners changed nothing
                case 1 -> { if (n > 0) kept.remove(random.nextInt(n)); }        // one removed
                case 2 -> kept.removeIf(k -> random.nextInt(3) == 0);           // many removed
                case 3 -> Collections.shuffle(kept, random);                    // same keys, new order
                case 4 -> { if (n > 0) kept.set(random.nextInt(n), new Key(-1)); } // same size, one replaced
                case 5 -> { kept.add(new Key(-2)); if (n > 0) kept.remove(0); }  // one added, one removed
                default -> throw new AssertionError();
            }
            if (t % 12 == 7) kept = new ArrayList<>(kept.stream().map(k -> new Key(k.value())).toList()); // equal, not same
            BitSet expected = new BitSet(), actual = new BitSet();
            int expectedRemoved = referenceMatch(offered, kept, expected);
            int actualRemoved = GuardRules.keptByListeners(offered, kept, Key::value, actual::set);
            require(expected.equals(actual) && expectedRemoved == actualRemoved,
                "matching differs (case " + t % 6 + ", " + n + " offered): " + expectedRemoved + " vs " + actualRemoved);
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
