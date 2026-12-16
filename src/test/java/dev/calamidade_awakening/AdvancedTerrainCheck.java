package dev.calamidade_awakening;

import dev.calamidade_awakening.api.Basis;
import dev.calamidade_awakening.api.TerrainPlan;
import dev.calamidade_awakening.api.TerrainPlanner;
import dev.calamidade_awakening.api.TerrainSchedule;
import dev.calamidade_awakening.api.v1.TerrainEdit;
import dev.calamidade_awakening.api.v1.TerrainPalette;
import dev.calamidade_awakening.api.v1.TerrainProgression;
import dev.calamidade_awakening.api.v1.TerrainShape;
import dev.calamidade_awakening.api.v1.Timeline;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Advanced Terrain (0.16.6) pure checks: the section-classified fast planner against the 0.16.5 dense reference (entry
 * by entry, over random shapes, orientations, shells, rough edges, fills and structures), determinism, the wave schedule
 * of progressive plans (every entry exactly once, monotone fronts), the progression clock and API validation, and the
 * planning measurements against the reference. Run by FrameBudgetCheck and by {@code ./gradlew testTerrain}.
 */
final class AdvancedTerrainCheck {
    private AdvancedTerrainCheck() {}

    private static final int MIN_Y = -64, MAX_Y = 320;

    public static void main(String[] args) {
        run();
        measure(true);
    }

    static void run() {
        equivalence();
        parallelEquivalence();
        largeBoxes();
        determinism();
        schedule();
        progression();
        validation();
        measure(false);
        System.out.println("AdvancedTerrainCheck PASS");
    }

    private static TerrainPlanner.Request request(TerrainEdit edit, double ox, double oy, double oz, float yaw, float pitch,
                                                  long seed, TerrainPlanner.Blocks blocks) {
        return new TerrainPlanner.Request(edit, ox, oy, oz, yaw, pitch, seed, MIN_Y, MAX_Y, blocks);
    }

    private static void same(TerrainPlan a, TerrainPlan b, String what) {
        require(a.total() == b.total(), what + ": total " + a.total() + " vs " + b.total());
        for (byte k = 0; k < TerrainPlan.ACTIONS; k++) require(a.count(k) == b.count(k), what + ": count of action " + k);
        require(a.minX() == b.minX() && a.minY() == b.minY() && a.minZ() == b.minZ() && a.maxX() == b.maxX()
            && a.maxY() == b.maxY() && a.maxZ() == b.maxZ(), what + ": bounds");
        require(a.rotation() == b.rotation() && a.structureX() == b.structureX() && a.structureY() == b.structureY()
            && a.structureZ() == b.structureZ(), what + ": structure placement");
        require(a.sections().size() == b.sections().size(), what + ": sections " + a.sections().size() + " vs " + b.sections().size());
        for (int i = 0; i < a.sections().size(); i++) {
            var s = a.sections().get(i);
            var r = b.sections().get(i);
            require(s.x() == r.x() && s.y() == r.y() && s.z() == r.z(), what + ": section order at " + i);
            require(Arrays.equals(s.index(), r.index()) && Arrays.equals(s.action(), r.action())
                && Arrays.equals(s.value(), r.value()), what + ": entries of section " + s.x() + " " + s.y() + " " + s.z());
        }
    }

    private static TerrainShape primitive(Random random, boolean small) {
        float scale = small ? 1 : 2.5f;
        return switch (random.nextInt(4)) {
            case 0 -> TerrainShape.sphere(2 + random.nextFloat() * 8 * scale);
            case 1 -> TerrainShape.crater(3 + random.nextFloat() * 9 * scale, 1 + random.nextFloat() * 6 * scale)
                .profile(1 + random.nextFloat() * (random.nextBoolean() ? 2 : 14))
                .clearance(random.nextFloat() * 6);
            case 2 -> TerrainShape.trench(4 + random.nextFloat() * 20 * scale, 1 + random.nextFloat() * 3 * scale);
            default -> TerrainShape.cylinder(1 + random.nextFloat() * 6 * scale, 2 + random.nextFloat() * 12 * scale);
        };
    }

    private static TerrainEdit randomEdit(Random random, boolean small) {
        TerrainShape shape = primitive(random, small);
        int extra = random.nextInt(3);
        for (int i = 0; i < extra; i++)
            shape = shape.union(primitive(random, true).offset(random.nextFloat() * 8 - 4, random.nextFloat() * 6 - 3, random.nextFloat() * 8 - 4));
        if (random.nextInt(3) == 0) shape = shape.minus(TerrainShape.sphere(1 + random.nextFloat() * 3).offset(random.nextFloat() * 4 - 2, 0, 0));
        if (random.nextBoolean()) shape = shape.rough(random.nextFloat() * 2.5f, .5f + random.nextFloat() * 6);
        var builder = TerrainEdit.carve(shape).commitAt("impact");
        if (random.nextInt(3) > 0) builder.burn(random.nextBoolean() ? TerrainPalette.burnt() : TerrainPalette.molten(), 1 + random.nextInt(4));
        if (random.nextInt(4) == 0) builder.fill(TerrainEdit.Fill.solid("minecraft:glowstone", 1 + random.nextFloat() * 4).at(0, -2, 0));
        if (random.nextInt(6) == 0) builder.fill(TerrainEdit.Fill.shell("minecraft:obsidian", 2 + random.nextFloat() * 6));
        return builder.build();
    }

    private static TerrainPlanner.Blocks structure(Random random) {
        int sx = 3 + random.nextInt(6), sy = 2 + random.nextInt(5), sz = 3 + random.nextInt(6);
        int n = sx * sy * sz / 2;
        int[] x = new int[n], y = new int[n], z = new int[n], p = new int[n];
        for (int i = 0; i < n; i++) { x[i] = random.nextInt(sx); y[i] = random.nextInt(sy); z[i] = random.nextInt(sz); p[i] = random.nextInt(4); }
        return new TerrainPlanner.Blocks(sx, sy, sz, x, y, z, p);
    }

    // ------------------------------------------------------------------------------------------------ equivalence

    /** The fast path equals the dense reference entry by entry (random shapes, frames, shells, noise, fills, structures). */
    private static void equivalence() {
        Random random = new Random(0x16_6_0);
        int cases = 0, partial = 0, skipped = 0;
        for (int n = 0; n < 220; n++) {
            TerrainEdit edit = randomEdit(random, n % 3 != 0);
            double ox = random.nextInt(4000) - 2000 + random.nextDouble(), oy = random.nextInt(200) - 40 + random.nextDouble();
            double oz = random.nextInt(4000) - 2000 + random.nextDouble();
            float yaw = n % 4 == 0 ? 0 : random.nextFloat() * 360 - 180;
            float pitch = n % 4 == 0 ? 0 : random.nextFloat() * 120 - 60;
            long seed = random.nextLong();
            TerrainPlanner.Blocks blocks = n % 7 == 0 ? structure(random) : null;
            if (blocks != null) edit = TerrainEdit.carve(edit.shape()).commitAt("impact").structure("test:s").build();
            var req = request(edit, ox, oy, oz, yaw, pitch, seed, blocks);
            TerrainPlan reference = TerrainPlanner.planReference(req), fast = TerrainPlanner.plan(req);
            same(fast, reference, "case " + n + " " + edit);
            partial += fast.stats().partial();
            skipped += fast.stats().full() + fast.stats().empty();
            cases++;
        }
        // Near the build limits (cells outside the grid are never carved: shells at the bottom and top edges).
        for (int n = 0; n < 12; n++) {
            TerrainEdit edit = randomEdit(random, true);
            double oy = n % 2 == 0 ? MIN_Y + random.nextInt(6) : MAX_Y - 1 - random.nextInt(6);
            var req = request(edit, random.nextInt(100), oy, random.nextInt(100), random.nextFloat() * 360 - 180, 0, random.nextLong(), null);
            same(TerrainPlanner.plan(req), TerrainPlanner.planReference(req), "build limit case " + n);
            cases++;
        }
        require(skipped > partial / 4, "the classifier skips a real share of sections (" + skipped + " skipped, " + partial + " partial)");
        System.out.println("  fast planner = reference planner on " + cases + " cases (" + skipped + " sections classified, "
            + partial + " scanned)");
    }

    /**
     * 0.21.x: a plan split into ranges is the sequential plan, whatever the split and the order the ranges run in:
     * reversed, shuffled, one index per range, uneven random cuts, run from several threads at once, and a real
     * CPU_MULTI lane of the Calamidade Compute Engine. Compares entries, waves and the classifier's counters.
     */
    private static void parallelEquivalence() {
        Random random = new Random(0x21_0B);
        var lane = dev.calamidade_awakening.compute.ComputeEngine.lane(
            new dev.calamidade_awakening.compute.ComputeLane.Spec("test planner", "Calamidade test planner", 1),
            dev.calamidade_awakening.compute.ComputeMode.CPU_MULTI, 4);
        java.util.concurrent.ExecutorService others = java.util.concurrent.Executors.newFixedThreadPool(3);
        int cases = 0;
        try {
            for (int n = 0; n < 90; n++) {
                TerrainEdit edit = randomEdit(random, n % 3 != 0);
                if (n % 5 == 0) edit = TerrainEdit.carve(edit.shape()).commitAt("impact")
                    .burn(TerrainPalette.molten(), 2).progressive(TerrainProgression.radial().over(30).build()).build();
                TerrainPlanner.Blocks blocks = n % 7 == 0 ? structure(random) : null;
                if (blocks != null) edit = TerrainEdit.carve(edit.shape()).commitAt("impact").structure("test:s").build();
                var req = request(edit, random.nextInt(4000) - 2000 + random.nextDouble(), random.nextInt(200) - 40 + random.nextDouble(),
                    random.nextInt(4000) - 2000 + random.nextDouble(), random.nextFloat() * 360 - 180, random.nextFloat() * 120 - 60,
                    random.nextLong(), blocks);
                TerrainPlan sequential = TerrainPlanner.plan(req);
                long seed = random.nextLong();
                TerrainPlanner.Parallel[] splits = {
                    (count, body) -> { for (int i = count - 1; i >= 0; i--) body.run(i, i + 1); },
                    (count, body) -> {
                        List<int[]> cuts = randomCuts(new Random(seed), count);
                        java.util.Collections.shuffle(cuts, new Random(seed ^ 1));
                        for (int[] c : cuts) body.run(c[0], c[1]);
                    },
                    (count, body) -> {
                        List<int[]> cuts = randomCuts(new Random(seed ^ 2), count);
                        List<java.util.concurrent.Future<?>> futures = new java.util.ArrayList<>();
                        for (int[] c : cuts) futures.add(others.submit(() -> body.run(c[0], c[1])));
                        for (var f : futures) {
                            try { f.get(); } catch (Exception e) { throw new IllegalStateException(e); }
                        }
                    },
                    (count, body) -> lane.forRanges(count, body::run),
                };
                for (int k = 0; k < splits.length; k++) {
                    TerrainPlan split = TerrainPlanner.plan(req, splits[k]);
                    String what = "parallel case " + n + " split " + k;
                    same(split, sequential, what);
                    require(split.waves() == sequential.waves(), what + ": waves");
                    for (int i = 0; i < split.sections().size(); i++)
                        require(split.sections().get(i).wave() == sequential.sections().get(i).wave(), what + ": wave of section " + i);
                    var a = split.stats();
                    var b = sequential.stats();
                    require(a.scanned() == b.scanned() && a.sections() == b.sections() && a.full() == b.full()
                        && a.empty() == b.empty() && a.partial() == b.partial(), what + ": classifier counters");
                    cases++;
                }
            }
            // A box above the reference limit, split across the lane.
            TerrainEdit big = TerrainEdit.carve(TerrainShape.sphere(60).offset(0, 0, 64).union(TerrainShape.trench(100, 4)).rough(4, 8))
                .commitAt("impact").build();
            var req = request(big, 0.5, 100.5, 0.5, 30, 10, 7, null);
            same(TerrainPlanner.plan(req, (count, body) -> lane.forRanges(count, body::run)), TerrainPlanner.plan(req), "parallel large box");
            // A failing range reaches the caller (the planner refuses more than MAX_CELLS in the same way).
            boolean thrown = false;
            try {
                lane.forRanges(50, (from, to) -> { if (from <= 31 && 31 < to) throw new IllegalStateException("range 31"); });
            } catch (IllegalStateException expected) {
                thrown = "range 31".equals(expected.getMessage());
            }
            require(thrown, "a failing range is rethrown to the caller");
        } finally {
            others.shutdownNow();
            dev.calamidade_awakening.compute.ComputeEngine.stopAll();
        }
        System.out.println("  split plans = sequential plans on " + cases + " runs (reversed, shuffled, threaded, engine lane)");
    }

    /** Uneven cuts of [0, n): ranges of 1 to 9 indices. */
    private static List<int[]> randomCuts(Random random, int n) {
        List<int[]> cuts = new java.util.ArrayList<>();
        for (int from = 0; from < n; ) {
            int to = Math.min(n, from + 1 + random.nextInt(9));
            cuts.add(new int[] {from, to});
            from = to;
        }
        return cuts;
    }

    /** A shape whose box the dense reference refuses (more than MAX_CELLS) plans with the fast path. */
    private static void largeBoxes() {
        TerrainShape big = TerrainShape.sphere(60).offset(0, 0, 64).union(TerrainShape.trench(100, 4)).rough(4, 8);
        require(big.extent() > 127, "large test shape: " + big.extent());
        TerrainEdit edit = TerrainEdit.carve(big).commitAt("impact").build();
        var req = request(edit, 0.5, 100.5, 0.5, 30, 10, 7, null);
        boolean refused = false;
        try { TerrainPlanner.planReference(req); } catch (IllegalArgumentException expected) { refused = true; }
        require(refused, "reference refuses a box above MAX_CELLS");
        TerrainPlan plan = TerrainPlanner.plan(req);
        require(plan.count(TerrainPlan.CARVE) > 800_000, "fast path plans the large shape: " + plan.total());
        require(plan.stats().scanned() < TerrainPlanner.MAX_CELLS, "scanned only the partial sections: " + plan.stats().scanned());
    }

    private static void determinism() {
        TerrainEdit edit = TerrainEdit.carve(TerrainShape.crater(20, 8).rough(1.5f, 4)).commitAt("impact")
            .burn(TerrainPalette.vitrified(), 2).progressive(TerrainProgression.radial().over(40).build()).build();
        var req = request(edit, 10.5, 64, -3.5, 37, 0, 991, null);
        TerrainPlan a = TerrainPlanner.plan(req), b = TerrainPlanner.plan(req);
        require(a.sections().size() == b.sections().size() && a.waves() == b.waves(), "same slices");
        for (int i = 0; i < a.sections().size(); i++) {
            var s = a.sections().get(i);
            var r = b.sections().get(i);
            require(s.wave() == r.wave() && Arrays.equals(s.index(), r.index()) && Arrays.equals(s.value(), r.value()),
                "deterministic slice " + i);
        }
    }

    // ------------------------------------------------------------------------------------------------ schedule

    private static void schedule() {
        TerrainProgression[] orders = {TerrainProgression.radial().build(), TerrainProgression.inward().build(),
            TerrainProgression.forward().build(), TerrainProgression.backward().build(), TerrainProgression.descent().build(),
            TerrainProgression.ascent().build(), TerrainProgression.axis(1, -1, 2).build()};
        for (TerrainProgression order : orders) {
            TerrainShape shape = TerrainShape.trench(40, 4).union(TerrainShape.crater(10, 5)).rough(1, 3);
            TerrainEdit edit = TerrainEdit.carve(shape).commitAt("impact").burn(TerrainPalette.burnt(), 2)
                .fill(TerrainEdit.Fill.solid("minecraft:magma_block", 2)).progressive(order).build();
            TerrainEdit classic = TerrainEdit.carve(shape).commitAt("impact").burn(TerrainPalette.burnt(), 2)
                .fill(TerrainEdit.Fill.solid("minecraft:magma_block", 2)).build();
            double ox = 100.5, oy = 70, oz = -40.5;
            float yaw = 63, pitch = 12;
            var req = request(edit, ox, oy, oz, yaw, pitch, 5, null);
            TerrainPlan plan = TerrainPlanner.plan(req);
            TerrainPlan base = TerrainPlanner.plan(request(classic, ox, oy, oz, yaw, pitch, 5, null));
            require(plan.progressive() && plan.waves() >= 1 && plan.total() == base.total(), order + ": same entries");
            // Every entry exactly once, with the same action and value as the classic plan.
            java.util.Map<Long, Integer> classicEntries = new java.util.HashMap<>();
            for (var s : base.sections())
                for (int i = 0; i < s.size(); i++)
                    classicEntries.put(pack(s.blockX(i), s.blockY(i), s.blockZ(i)), s.action()[i] << 16 | (s.value()[i] & 0xFFFF));
            double[] range = TerrainSchedule.range(edit);
            Basis basis = Basis.of(yaw, pitch);
            int lastWave = 0, seen = 0;
            for (int w = 0; w < plan.waves(); w++)
                for (int k = plan.waveStart(w); k < plan.waveStart(w + 1); k++) require(plan.sections().get(k).wave() == w, order + ": wave index");
            for (var s : plan.sections()) {
                require(s.wave() >= lastWave, order + ": slices ordered by wave");
                lastWave = s.wave();
                for (int i = 0; i < s.size(); i++) {
                    Integer expected = classicEntries.remove(pack(s.blockX(i), s.blockY(i), s.blockZ(i)));
                    require(expected != null && expected == (s.action()[i] << 16 | (s.value()[i] & 0xFFFF)), order + ": entry kept");
                    if (i > 0) require((s.index()[i] & 0xFFFF) > (s.index()[i - 1] & 0xFFFF), order + ": index order in a slice");
                    double wx = s.blockX(i) + .5 - ox, wy = s.blockY(i) + .5 - oy, wz = s.blockZ(i) + .5 - oz;
                    double key = order.key(basis.localX(wx, wy, wz), basis.localY(wx, wy, wz), basis.localZ(wx, wy, wz));
                    require(key >= range[0] - 1e-6 && key <= range[1] + 1e-6, order + ": key inside the analytic range");
                    require(TerrainSchedule.wave(key, range, plan.waves()) == s.wave(), order + ": wave of the key");
                    seen++;
                }
            }
            require(classicEntries.isEmpty() && seen == plan.total(), order + ": nothing lost");
        }
        require(TerrainSchedule.released(0, 10) == 0 && TerrainSchedule.released(.55f, 10) == 5
            && TerrainSchedule.released(1, 10) == 10, "released waves");
    }

    private static long pack(int x, int y, int z) { return ((long) x << 40) ^ ((long) (y & 0xFFFFF) << 20) ^ (z & 0xFFFFF); }

    private static void progression() {
        TerrainProgression linear = TerrainProgression.radial().over(40).delay(10).build();
        require(linear.progressAt(null, 0, 0) == 0 && linear.progressAt(null, 0, 10) == 0, "delay");
        require(Math.abs(linear.progressAt(null, 0, 30) - .5f) < 1e-6, "linear midpoint");
        require(linear.progressAt(null, 0, 50) == 1 && linear.progressAt(null, 0, 500) == 1, "completes");
        TerrainProgression eased = TerrainProgression.forward().over(20, Timeline.Easing.EASE_OUT).build();
        float previous = -1;
        for (int c = 0; c <= 25; c++) {
            float p = eased.progressAt(null, 0, c);
            require(p >= previous, "monotone progress");
            previous = p;
        }
        Timeline timeline = Timeline.builder(200).marker("impact", 50)
            .track("sweep", keyframe(50, 0), keyframe(150, 1)).build();
        TerrainProgression tracked = TerrainProgression.forward().track("sweep").build();
        require(Math.abs(tracked.progressAt(timeline, 50, 50) - .5f) < 1e-5, "track read at marker + clock");
        // The analytic range covers the shape.
        TerrainShape crater = TerrainShape.crater(10, 6);
        double[] range = TerrainProgression.descent().build().range(crater, 2);
        require(range[0] <= -(6 + 2) && range[1] >= 6 + 2, "descent range covers clearance and depth: " + Arrays.toString(range));
        require(TerrainProgression.waves(new double[] {0, 7.2}) == 8 && TerrainProgression.waves(new double[] {0, 1e4}) == TerrainProgression.MAX_WAVES,
            "waves per block, capped");
        require(Math.abs(TerrainSchedule.front(new double[] {-10, 0}, .25f) - 7.5) < 1e-9, "inward front");
    }

    private static void validation() {
        expectFailure(() -> TerrainProgression.radial().over(0), "duration 0");
        expectFailure(() -> TerrainProgression.radial().over(TerrainProgression.MAX_DURATION + 1), "duration too long");
        expectFailure(() -> TerrainProgression.radial().delay(-1), "negative delay");
        expectFailure(() -> TerrainProgression.axis(0, 0, 0), "null axis");
        expectFailure(() -> TerrainProgression.radial().track("Bad Track"), "track name");
        expectFailure(() -> TerrainProgression.radial().front(-1, 0, 1), "front width");
        Timeline timeline = Timeline.builder(100).marker("impact", 20).build();
        TerrainEdit edit = TerrainEdit.carve(TerrainShape.sphere(4)).commitAt("impact")
            .progressive(TerrainProgression.radial().track("missing").build()).build();
        expectFailure(() -> edit.validate(timeline, 100), "unknown progression track");
        require(TerrainProgression.axis(2, 0, 0).build().axisX() == -1f, "axis normalized, right is -x");
        require(TerrainPalette.molten().entries(TerrainPalette.Band.FLOOR).size() == 4
            && TerrainPalette.vitrified().entries(TerrainPalette.Band.RIM).size() == 3, "new palettes");
    }

    // ------------------------------------------------------------------------------------------------ measurements

    private record Case(String name, TerrainEdit edit, float yaw, float pitch) {}

    /** Planning time and scanned cells, fast path against the dense reference (median of a few runs). */
    static void measure(boolean print) {
        Case[] cases = {
            new Case("small crater r6", TerrainEdit.carve(TerrainShape.crater(6, 4)).commitAt("i").burn(TerrainPalette.burnt(), 1).build(), 0, 0),
            new Case("sphere r24 shell 2", TerrainEdit.carve(TerrainShape.sphere(24)).commitAt("i").burn(TerrainPalette.burnt(), 2).build(), 0, 0),
            new Case("crater r48 d20 rough", TerrainEdit.carve(TerrainShape.crater(48, 20).rough(2, 6)).commitAt("i").burn(TerrainPalette.molten(), 2).build(), 0, 0),
            new Case("trench 120x5 yaw 37", TerrainEdit.carve(TerrainShape.trench(120, 5).rough(1, 3)).commitAt("i").burn(TerrainPalette.burnt(), 1).build(), 37, 8),
            new Case("crater r64 d32", TerrainEdit.carve(TerrainShape.crater(64, 32)).commitAt("i").build(), 0, 0)};
        StringBuilder out = new StringBuilder();
        for (Case c : cases) {
            var req = request(c.edit, 0.5, 64, 0.5, c.yaw, c.pitch, 42, null);
            long[] fast = new long[5], ref = new long[5];
            TerrainPlan f = null, r = null;
            for (int i = 0; i < 5; i++) {
                f = TerrainPlanner.plan(req);
                fast[i] = f.stats().nanos();
                try {
                    r = TerrainPlanner.planReference(req);
                    ref[i] = r.stats().nanos();
                } catch (IllegalArgumentException refused) {
                    ref[i] = -1;
                }
            }
            Arrays.sort(fast);
            Arrays.sort(ref);
            if (r != null) require(f.total() == r.total(), c.name + ": same total");
            out.append(String.format(Locale.ROOT, "  MEASURE plan %-22s entries %8d | fast %7.1f ms, %9d cells scanned (%d full, %d empty, %d partial of %d sections) | reference %s%n",
                c.name, f.total(), fast[2] / 1e6, f.stats().scanned(), f.stats().full(), f.stats().empty(), f.stats().partial(),
                f.stats().sections(), ref[2] < 0 ? "refused (box above MAX_CELLS)"
                    : String.format(Locale.ROOT, "%7.1f ms, %9d cells", ref[2] / 1e6, r.stats().scanned())));
        }
        if (print) System.out.print(out);
    }

    private static void expectFailure(Runnable action, String what) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected a failure: " + what);
    }

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError("AdvancedTerrainCheck: " + what);
    }
}
