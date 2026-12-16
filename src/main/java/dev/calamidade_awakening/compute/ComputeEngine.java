package dev.calamidade_awakening.compute;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The lanes of the Calamidade Compute Engine (0.21.x, phase B), one per kind of work, created on first use and
 * replaced when the mode or the worker count changes (the config can change during gameplay). Not a general scheduler:
 * each lane serves one known kind of pure work, and only the terrain planner uses one so far.
 *
 * <p>Switching is safe: the old lane stops taking work, everything it accepted still completes its tickets (callers
 * hold their ticket, not the lane), its threads exit when idle; new work goes to the new lane.
 */
public final class ComputeEngine {
    private static final Map<String, ComputeLane> LANES = new HashMap<>();
    private static final List<ComputeLane> RETIRED = new ArrayList<>();
    private static int switches;

    private ComputeEngine() {}

    /** The lane for {@code spec} with these settings, replacing the current one when they differ. */
    public static synchronized ComputeLane lane(ComputeLane.Spec spec, ComputeMode mode, int requestedWorkers) {
        ComputeLane.Settings want = ComputeLane.settings(spec, mode, requestedWorkers, Runtime.getRuntime().availableProcessors());
        ComputeLane current = LANES.get(spec.name());
        if (current != null && current.settings().equals(want)) return current;
        if (current != null) {
            current.retire();
            // A VANILLA lane shares the process-wide pool and never terminates: nothing of it to wait for.
            if (current.mode() != ComputeMode.VANILLA) RETIRED.add(current);
            switches++;
        }
        RETIRED.removeIf(ComputeLane::terminated);
        ComputeLane lane = new ComputeLane(spec, want);
        LANES.put(spec.name(), lane);
        return lane;
    }

    /** Server stopped: queued work of every lane is cancelled, lanes stop taking work; the next server starts fresh. */
    public static synchronized void stopAll() {
        for (ComputeLane lane : LANES.values()) {
            lane.cancelQueued();
            lane.retire();
        }
        for (ComputeLane lane : RETIRED) lane.cancelQueued();
        LANES.clear();
        RETIRED.removeIf(ComputeLane::terminated);
        switches = 0;
    }

    /** Lines for the stats of every lane, and the switches since the server started. */
    public static synchronized List<String> describe() {
        List<String> lines = new ArrayList<>();
        for (ComputeLane lane : LANES.values()) lines.addAll(lane.describe());
        if (switches > 0 || !RETIRED.isEmpty())
            lines.add("compute: " + switches + " mode switches · " + RETIRED.size() + " retired lanes still finishing");
        return lines;
    }
}
