package dev.calamidade_awakening.bench;

import dev.calamidade_awakening.compute.ComputeMode;

import java.util.ArrayList;
import java.util.List;

/**
 * The step list of {@code /autobenchmark} (0.21.x), pure so its order is tested without the game: a warm-up round,
 * then every terrain step in VANILLA and CPU_MULTI per round in ABBA order, then the mode switch and the effects step.
 */
public final class BenchPlan {
    /** What a step starts. */
    public enum Kind { IDLE, ONE, FOUR, ANCHORED, CRATER, ANCHORED_CRATER, SWITCH, EFFECTS }

    /** One step: report id, what it starts, the forced planner mode (null: left as it is) and its round (0 = warm-up). */
    public record Step(String id, Kind kind, ComputeMode mode, int round) {}

    private BenchPlan() {}

    public static List<Step> plan(int rounds) {
        List<Step> steps = new ArrayList<>();
        // Round 0 warms the planner and the JIT in both modes; it is reported but left out of the summary.
        steps.add(new Step("T6", Kind.CRATER, ComputeMode.VANILLA, 0));
        steps.add(new Step("T6", Kind.CRATER, ComputeMode.CPU_MULTI, 0));
        for (int r = 1; r <= rounds; r++) {
            // ABBA order: V C, C V, ... so a slow drift of the machine does not favour one mode.
            ComputeMode[] order = r % 2 == 1 ? new ComputeMode[] {ComputeMode.VANILLA, ComputeMode.CPU_MULTI}
                : new ComputeMode[] {ComputeMode.CPU_MULTI, ComputeMode.VANILLA};
            for (ComputeMode mode : order) {
                steps.add(new Step("idle", Kind.IDLE, mode, r));
                steps.add(new Step("T1", Kind.ONE, mode, r));
                steps.add(new Step("T2", Kind.FOUR, mode, r));
                steps.add(new Step("T3", Kind.ANCHORED, mode, r));
                steps.add(new Step("T6", Kind.CRATER, mode, r));
                steps.add(new Step("T7", Kind.ANCHORED_CRATER, mode, r));
            }
        }
        steps.add(new Step("T5", Kind.SWITCH, ComputeMode.VANILLA, 1));
        steps.add(new Step("FX", Kind.EFFECTS, null, 1));
        return steps;
    }
}
