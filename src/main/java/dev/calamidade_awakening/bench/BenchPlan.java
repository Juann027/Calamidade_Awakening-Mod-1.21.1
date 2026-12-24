package dev.calamidade_awakening.bench;

import dev.calamidade_awakening.api.v1.TerrainShape;
import dev.calamidade_awakening.compute.ComputeMode;

import java.util.ArrayList;
import java.util.List;

/**
 * The step list of {@code /autobenchmark} (0.21.x), pure so its order is tested without the game: a warm-up round,
 * then every terrain step in VANILLA and CPU_MULTI per round in ABBA order, then (in the full suite) the vanilla load
 * steps, then the mode switch and the effects step.
 */
public final class BenchPlan {
    /** What a step starts. LOAD_SETUP and LOAD_CLEAR build and remove a load arena and are not measured. */
    public enum Kind {
        IDLE, ONE, FOUR, ANCHORED, CRATER, ANCHORED_CRATER, SWITCH, EFFECTS, LOAD_SETUP, LOAD_CLEAR,
        /** Scale suite: one Hyperion-size bowl, four at once, a full-depth column, the largest single edit. */
        SCALE_ONE, SCALE_FOUR, SCALE_COLUMN, SCALE_BLOCK,
        /** (0.22.x) Railgun suite: the Railgun's default shot, a radius-200 column through the whole overworld. */
        RAILGUN
    }

    /** Vanilla server loads of the in-game matrix (rows S2 to S4), built in a closed arena behind the player. */
    public enum Load {
        ZOMBIES("Z1000", 1000), VILLAGERS("V500", 500), HOPPERS("H512", 512);

        public final String id;
        public final int count;

        Load(String id, int count) { this.id = id; this.count = count; }
    }

    /**
     * One step: report id, what it starts, the forced planner mode (null: left as it is), its round (0 = warm-up) and
     * the load it runs under (null: none).
     */
    public record Step(String id, Kind kind, ComputeMode mode, int round, Load load) {
        public Step(String id, Kind kind, ComputeMode mode, int round) { this(id, kind, mode, round, null); }

        /** Setup and clear steps change the world between measurements and are not reported. */
        public boolean measured() { return kind != Kind.LOAD_SETUP && kind != Kind.LOAD_CLEAR; }
    }

    private BenchPlan() {}

    /** Shape of T1 to T3 and T5: sphere of radius 24 (about 73,000 planned blocks with a 2-block shell). */
    public static TerrainShape sphere() { return TerrainShape.sphere(24); }

    /** Shape of T6, T7 and Z1000.T6: rough crater of radius 48 and depth 20 (about 237,000 planned blocks). */
    public static TerrainShape crater() { return TerrainShape.crater(48, 20).profile(2).rough(2, 5); }

    /**
     * Volume limit while the benchmark runs. The crater plans more blocks than the default terrainMaxVolume (150,000),
     * so the first desktop run had every crater refused (2026-12-17); the benchmark raises the limit to this, never
     * lowers it, and gives it back at the end. Checked against the crater by {@code BenchReportCheck}.
     */
    public static final int MAX_VOLUME = 300_000;

    /**
     * Shape of S1 and S2: rough bowl of radius 56 and depth 28 (about 443,000 planned blocks). Radius 56 is the crater of
     * The Shooting Star's Hyperion addon at power 1 (its public page); the depth is a guess, the page gives none.
     */
    public static TerrainShape hyperion() { return TerrainShape.crater(56, 28).profile(2).rough(2, 5); }

    /**
     * Shape of S3: vertical cylinder of radius 64 and height 128 (about 1.7 million planned blocks), the largest single
     * primitive; a slice of the Railgun's radius-200, full-height column.
     */
    public static TerrainShape column() { return TerrainShape.cylinder(64, 128); }

    /**
     * Shape of S4: four radius-64, 96-high cylinders 30 blocks off center (about 3.1 million planned blocks), close to
     * the largest single edit the shape limits allow (bounding radius 128).
     */
    public static TerrainShape block() {
        TerrainShape c = TerrainShape.cylinder(64, 96);
        return TerrainShape.union(c.offset(-30, 0, -30), c.offset(30, 0, -30), c.offset(-30, 0, 30), c.offset(30, 0, 30));
    }

    /**
     * (0.22.x) Shape of R1: the default shot of The Shooting Star's Railgun, a radius-200 column from the build limit to
     * the void (384 blocks; about 48 million planned positions, most of them in whole sections). Its origin is placed at
     * the world's middle height (y 128), so the column covers y -64 to 320.
     */
    public static TerrainShape railgun() { return TerrainShape.cylinder(200, 384); }

    /** (0.22.x) Volume limit while the Railgun suite runs: above R1. */
    public static final int RAILGUN_MAX_VOLUME = 50_000_000;

    /**
     * (0.22.x) Railgun suite: per round in ABBA order idle and R1. No warm-up: one R1 is about 130 times the r48 crater.
     */
    public static List<Step> railgunPlan(int rounds) {
        List<Step> steps = new ArrayList<>();
        for (int r = 1; r <= rounds; r++)
            for (ComputeMode mode : abba(r)) {
                steps.add(new Step("idle", Kind.IDLE, mode, r));
                steps.add(new Step("R1", Kind.RAILGUN, mode, r));
            }
        return steps;
    }

    /** Volume limit while the scale suite runs: above the S4 edit, so nothing there is refused for size. */
    public static final int SCALE_MAX_VOLUME = 3_500_000;

    /**
     * Scale suite (2026-12-18): edits at the size of The Shooting Star's effects, far above T1 to T7. Warm-up S1 in both
     * modes, then per round in ABBA order idle, S1, S2, S3 and S4. No loads, switch or effects steps.
     */
    public static List<Step> scalePlan(int rounds) {
        List<Step> steps = new ArrayList<>();
        steps.add(new Step("S1", Kind.SCALE_ONE, ComputeMode.VANILLA, 0));
        steps.add(new Step("S1", Kind.SCALE_ONE, ComputeMode.CPU_MULTI, 0));
        for (int r = 1; r <= rounds; r++)
            for (ComputeMode mode : abba(r)) {
                steps.add(new Step("idle", Kind.IDLE, mode, r));
                steps.add(new Step("S1", Kind.SCALE_ONE, mode, r));
                steps.add(new Step("S2", Kind.SCALE_FOUR, mode, r));
                steps.add(new Step("S3", Kind.SCALE_COLUMN, mode, r));
                steps.add(new Step("S4", Kind.SCALE_BLOCK, mode, r));
            }
        return steps;
    }

    public static List<Step> plan(int rounds) { return plan(rounds, false); }

    public static List<Step> plan(int rounds, boolean loads) {
        List<Step> steps = new ArrayList<>();
        // Round 0 warms the planner and the JIT in both modes; it is reported but left out of the summary.
        steps.add(new Step("T6", Kind.CRATER, ComputeMode.VANILLA, 0));
        steps.add(new Step("T6", Kind.CRATER, ComputeMode.CPU_MULTI, 0));
        for (int r = 1; r <= rounds; r++) {
            for (ComputeMode mode : abba(r)) {
                steps.add(new Step("idle", Kind.IDLE, mode, r));
                steps.add(new Step("T1", Kind.ONE, mode, r));
                steps.add(new Step("T2", Kind.FOUR, mode, r));
                steps.add(new Step("T3", Kind.ANCHORED, mode, r));
                steps.add(new Step("T6", Kind.CRATER, mode, r));
                steps.add(new Step("T7", Kind.ANCHORED_CRATER, mode, r));
            }
        }
        if (loads) {
            // S2 with the question of T4: does CPU_MULTI lower the crater's marker tick on a busy server without
            // raising its ticks? Same ABBA order, idle under load first so the two modes have their own baseline.
            Load z = Load.ZOMBIES;
            steps.add(new Step(z.id, Kind.LOAD_SETUP, null, 0, z));
            for (int r = 1; r <= rounds; r++)
                for (ComputeMode mode : abba(r)) {
                    steps.add(new Step(z.id + ".idle", Kind.IDLE, mode, r, z));
                    steps.add(new Step(z.id + ".T6", Kind.CRATER, mode, r, z));
                }
            steps.add(new Step(z.id, Kind.LOAD_CLEAR, null, 0, z));
            // S3 and S4: vanilla baselines, no compute work, measured once in VANILLA (not whichever mode came last).
            for (Load load : new Load[] {Load.VILLAGERS, Load.HOPPERS}) {
                steps.add(new Step(load.id, Kind.LOAD_SETUP, null, 0, load));
                steps.add(new Step(load.id + ".idle", Kind.IDLE, ComputeMode.VANILLA, 1, load));
                steps.add(new Step(load.id, Kind.LOAD_CLEAR, null, 0, load));
            }
        }
        steps.add(new Step("T5", Kind.SWITCH, ComputeMode.VANILLA, 1));
        steps.add(new Step("FX", Kind.EFFECTS, null, 1));
        return steps;
    }

    /** ABBA order: V C, C V, ... so a slow drift of the machine does not favour one mode. */
    static ComputeMode[] abba(int round) {
        return round % 2 == 1 ? new ComputeMode[] {ComputeMode.VANILLA, ComputeMode.CPU_MULTI}
            : new ComputeMode[] {ComputeMode.CPU_MULTI, ComputeMode.VANILLA};
    }
}
