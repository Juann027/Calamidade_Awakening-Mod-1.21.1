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
 *
 * <p>Review of PR #9: adversarial spawn rules (a circle, rules that depend on the height, a shifted or wider square, a
 * single unprotected block, a checkerboard, a thin layer) show that probes alone cannot prove a rule is vanilla's
 * square. The check asserts that without the proof the result equals the rule at every position, that with the proof
 * and the vanilla rule the shortcut is taken, and which irregular rules the probes do and do not catch.
 */
public final class GuardRulesCheck {
    private GuardRulesCheck() {}

    public static void run() {
        spawnSquare();
        matching();
        adversarialSpawn();
        randomVanillaSpawn();
        mixinMentions();
        System.out.println("GuardRulesCheck PASS: spawn square, kept-position matching, adversarial spawn rules and mixin scan");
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

    // ------------------------------------------------------------------------------------------------ PR #9 review

    private record Rule(String name, GuardRules.SpawnOracle oracle, boolean probesCatch) {}

    /** Final answer of the check at one position: the square when resolved, otherwise the rule itself. */
    private static boolean decided(GuardRules.Spawn square, GuardRules.SpawnOracle oracle, int x, int y, int z) {
        return square == null ? oracle.protectedAt(x, y, z) : square.covers(x, z);
    }

    private static void adversarialSpawn() {
        int sx = 100, sz = -40, r = 16;
        int minX = sx - 30, maxX = sx + 30, minY = -10, maxY = 90, minZ = sz - 30, maxZ = sz + 30;
        GuardRules.SpawnOracle vanilla = (x, y, z) -> reference(sx, sz, r, x, z);
        List<Rule> rules = List.of(
            new Rule("vanilla square", vanilla, false),
            new Rule("square below y 64", (x, y, z) -> y < 64 && reference(sx, sz, r, x, z), true),
            new Rule("square above y 0", (x, y, z) -> y >= 0 && reference(sx, sz, r, x, z), true),
            new Rule("square shifted one block east", (x, y, z) -> reference(sx + 1, sz, r, x, z), true),
            new Rule("square one block wider", (x, y, z) -> reference(sx, sz, r + 1, x, z), true),
            new Rule("everything protected", (x, y, z) -> true, true),
            new Rule("nothing protected", (x, y, z) -> false, true),
            new Rule("circle of the same radius", (x, y, z) -> (long) (x - sx) * (x - sx) + (long) (z - sz) * (z - sz) <= (long) r * r, false),
            new Rule("square with one free block", (x, y, z) -> reference(sx, sz, r, x, z) && !(x == sx + 3 && y == 40 && z == sz - 2), false),
            new Rule("checkerboard inside the square", (x, y, z) -> reference(sx, sz, r, x, z) && ((x + z - sx - sz) & 1) == 0, false),
            new Rule("square except in layers 30 and 31", (x, y, z) -> y != 30 && y != 31 && reference(sx, sz, r, x, z), false));
        GuardRules.Spawn candidate = GuardRules.Spawn.of(sx, sz, r);
        int[] probes = GuardRules.spawnProbes(minX, minY, minZ, maxX, maxY, maxZ, sx, sz, r);
        require(probes.length % 3 == 0 && probes.length >= 3 * 3 * 6, "probe count " + probes.length / 3);
        for (int i = 0; i < probes.length; i += 3)
            require(probes[i] >= minX && probes[i] <= maxX && probes[i + 1] >= minY && probes[i + 1] <= maxY
                && probes[i + 2] >= minZ && probes[i + 2] <= maxZ, "probe outside the box");
        for (Rule rule : rules) {
            // Without the proof: never the square, so the answer is the rule's own at every position.
            require(GuardRules.resolveSpawn(candidate, false, probes, rule.oracle()) == null, rule.name() + ": unproven rule shortcut");
            // With the proof: the probes are a second line only.
            GuardRules.Spawn square = GuardRules.resolveSpawn(candidate, true, probes, rule.oracle());
            boolean caught = square == null;
            if (rule.name().equals("vanilla square")) require(!caught, "vanilla rule must take the shortcut");
            else require(caught == rule.probesCatch(), rule.name() + ": probes " + (caught ? "caught" : "missed")
                + " it, expected " + (rule.probesCatch() ? "caught" : "missed"));
            boolean equal = true;
            for (int x = minX; x <= maxX; x++)
                for (int y = minY; y <= maxY; y += 1)
                    for (int z = minZ; z <= maxZ; z++)
                        if (decided(square, rule.oracle(), x, y, z) != rule.oracle().protectedAt(x, y, z)) equal = false;
            // Equal when caught or vanilla; when missed (an unprovable change), the result differs: that is why the proof is required.
            require(equal == (caught || rule.name().equals("vanilla square")), rule.name() + ": equality " + equal);
        }
        require(GuardRules.resolveSpawn(null, true, probes, vanilla) == null, "null candidate");
    }

    /** Random boxes, spawns and radii with the vanilla rule and the proof: always the shortcut, always the same answers. */
    private static void randomVanillaSpawn() {
        Random random = new Random(23);
        for (int t = 0; t < 400; t++) {
            int sx = random.nextInt(201) - 100, sz = random.nextInt(201) - 100, r = random.nextInt(33);
            int minX = random.nextInt(241) - 120, minZ = random.nextInt(241) - 120, minY = random.nextInt(200) - 64;
            int maxX = minX + random.nextInt(60), maxZ = minZ + random.nextInt(60), maxY = minY + random.nextInt(60);
            boolean active = random.nextInt(5) != 0;   // inactive: integrated server, no operators, the source is an operator
            GuardRules.Spawn candidate = active ? GuardRules.Spawn.of(sx, sz, r) : GuardRules.Spawn.NONE;
            GuardRules.SpawnOracle rule = (x, y, z) -> active && reference(sx, sz, r, x, z);
            int[] probes = GuardRules.spawnProbes(minX, minY, minZ, maxX, maxY, maxZ, sx, sz, r);
            GuardRules.Spawn square = GuardRules.resolveSpawn(candidate, true, probes, rule);
            require(square != null, "vanilla rule fell back (case " + t + ")");
            for (int k = 0; k < 300; k++) {
                int x = minX + random.nextInt(maxX - minX + 1), y = minY + random.nextInt(maxY - minY + 1),
                    z = minZ + random.nextInt(maxZ - minZ + 1);
                require(square.covers(x, z) == rule.protectedAt(x, y, z), "vanilla rule differs (case " + t + ")");
            }
        }
    }

    /** Stand-in for ASM's AnnotationNode: a public {@code values} list of alternating names and values. */
    public static final class FakeAnnotation {
        public final List<Object> values;
        public String desc = "Lorg/spongepowered/asm/mixin/injection/Inject;";

        FakeAnnotation(Object... values) { this.values = List.of(values); }

        FakeAnnotation desc(String value) { desc = value; return this; }
    }

    private static void mixinMentions() {
        String m = "isUnderSpawnProtection";
        require(GuardRules.mentions(List.of(new FakeAnnotation("method", List.of("isUnderSpawnProtection"))), m), "named");
        require(GuardRules.mentions(List.of(new FakeAnnotation("method",
            List.of("isUnderSpawnProtection(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;)Z"))), m),
            "named with descriptor");
        require(!GuardRules.mentions(List.of(new FakeAnnotation("method", List.of("tickServer"), "cancellable", true,
            "at", new FakeAnnotation("value", "HEAD"))), m), "unrelated inject");
        require(GuardRules.mentions(List.of(new FakeAnnotation("method", List.of("tickServer"),
            "at", List.of(new FakeAnnotation("value", "INVOKE", "target",
                "Lnet/minecraft/server/MinecraftServer;isUnderSpawnProtection(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;)Z")))), m),
            "named in a nested @At");
        require(GuardRules.mentions(List.of(new FakeAnnotation("method", List.of("*"))), m), "wildcard");
        require(GuardRules.mentions(List.of(new FakeAnnotation("method", List.of("*Protection*"))), m), "leading wildcard");
        require(GuardRules.mentions(List.of(new FakeAnnotation("method", List.of("/is.*Protection/"))), m), "regex selector");
        require(!GuardRules.mentions(List.of(new FakeAnnotation("at", new FakeAnnotation("shift",
            new String[] {"Lorg/spongepowered/asm/mixin/injection/At$Shift;", "AFTER"}))), m), "enum value");
        require(!GuardRules.mentions(null, m) && !GuardRules.mentions(List.of(), m), "empty");
        require(GuardRules.mentions(List.of(new Object()), m), "unreadable value counts as a mention");
        require(!GuardRules.mentions(List.of(new FakeAnnotation("ordinal", 2, "remap", false, "bytes", new int[] {1})), m),
            "numbers and primitive arrays");
        // Phase B review: selectors that reach the method without its Mojang name.
        require(GuardRules.mentions(List.of(new FakeAnnotation("method", List.of("name=/Protection/"))), m), "regex in a name part");
        require(GuardRules.mentions(List.of(new FakeAnnotation("method", List.of("Lnet/minecraft/server/MinecraftServer; desc=/Z$/"))), m),
            "regex in a descriptor part");
        require(GuardRules.mentions(List.of(new FakeAnnotation("method", List.of("@spawnCheck"))), m), "dynamic selector");
        require(GuardRules.mentions(List.of(new FakeAnnotation("method", List.of("method_3785"))), m,
            text -> text.equals("method_3785") ? "isUnderSpawnProtection" : text), "a name the reference map turns into the method");
        require(!GuardRules.mentions(List.of(new FakeAnnotation("method", List.of("tickServer"))), m,
            text -> text.equals("method_3785") ? "isUnderSpawnProtection" : text), "a reference map that leaves other names alone");

        Set<String> names = Set.of("tickServer", "isUnderSpawnProtection", "running", "<init>", "lambda$tickServer$3");
        Set<String> owners = Set.of("net/minecraft/server/MinecraftServer", "net/minecraft/server/dedicated/DedicatedServer");
        require(!GuardRules.unresolved(List.of(new FakeAnnotation("method", List.of("tickServer"))), names, owners), "Mojang name");
        require(!GuardRules.unresolved(List.of(new FakeAnnotation("method", List.of("tickServer(Ljava/util/function/BooleanSupplier;)V"))),
            names, owners), "Mojang name with descriptor");
        require(!GuardRules.unresolved(List.of(new FakeAnnotation("method", List.of("lambda$tickServer$3", "<init>"))), names, owners),
            "lambda and constructor");
        require(GuardRules.unresolved(List.of(new FakeAnnotation("method", List.of("method_3748"))), names, owners),
            "intermediary name (another mapping)");
        require(GuardRules.unresolved(List.of(new FakeAnnotation("method", List.of("isSpawnProtected"))), names, owners),
            "Yarn name (another mapping)");
        require(GuardRules.unresolved(List.of(new FakeAnnotation("method", List.of("tickServer"), "at",
                new FakeAnnotation("value", "INVOKE", "target", "Lnet/minecraft/server/MinecraftServer;isSpawnProtected(Lnet/minecraft/class_3218;)Z"))),
            names, owners), "@At target on a server class by another mapping's name");
        require(!GuardRules.unresolved(List.of(new FakeAnnotation("method", List.of("tickServer"), "at",
                new FakeAnnotation("value", "INVOKE", "target", "Lnet/minecraft/server/level/ServerLevel;tick(Ljava/util/function/BooleanSupplier;)V"))),
            names, owners), "@At target on another class is not about the spawn rule");
        require(!GuardRules.unresolved(List.of(new FakeAnnotation("method", List.of("tickServer"), "at",
                new FakeAnnotation("value", "FIELD", "target", "Lnet/minecraft/server/MinecraftServer;running:Z"))),
            names, owners), "field target by its Mojang name");
        require(!GuardRules.unresolved(List.of(new FakeAnnotation("method", List.of("net.minecraft.server.MinecraftServer.tickServer"))),
            names, owners), "dotted owner");
        require(GuardRules.unresolved(List.of(new Object()), names, owners), "unreadable annotation counts as unresolved");
        require(!GuardRules.unresolved(List.of(new FakeAnnotation("value", "net/minecraft/server/MinecraftServer")), names, owners),
            "values that are not selectors");
        require(GuardRules.annotated(List.of(new FakeAnnotation().desc("Lorg/spongepowered/asm/mixin/Overwrite;")),
            "Lorg/spongepowered/asm/mixin/Overwrite;"), "overwrite found");
        require(!GuardRules.annotated(List.of(new FakeAnnotation()), "Lorg/spongepowered/asm/mixin/Overwrite;"), "inject is not an overwrite");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
