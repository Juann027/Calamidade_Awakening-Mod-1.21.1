package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.TerrainEdit;
import dev.calamidade_awakening.api.v1.TerrainProgression;
import java.util.ArrayList;
import java.util.List;

/**
 * Wave ordering of a progressive terrain plan (0.16.6). Every entry gets the key of its block center in the instance
 * frame ({@link TerrainProgression#key}), normalized over {@link TerrainProgression#range} (analytic, so the client
 * computes the same front without the plan) and grouped in {@link TerrainProgression#waves} whole-block waves. Each
 * section is split into one <i>slice</i> per wave it touches (entries stay in packed index order inside a slice) and the
 * slices are ordered by wave, then by the classic nearest-section-first order. The commit releases slices wave by wave
 * as the job clock advances, entering each section once per wave and tick.
 *
 * <p>Pure Java, run on the planner worker thread right after the plan, so the protection checks and the commit see the
 * final order (the protection bit set is indexed in plan order). Deterministic: the order depends only on the request.
 */
public final class TerrainSchedule {
    private TerrainSchedule() {}

    /** Normalized key range of an edit's progression: {@code [min, max]} of the raw key. */
    public static double[] range(TerrainEdit edit) {
        TerrainProgression p = edit.progression();
        return p.range(edit.shape(), edit.palette() == null ? 0 : edit.thickness());
    }

    /** Wave 0..waves-1 of a raw key over a range. */
    public static int wave(double key, double[] range, int waves) {
        double span = Math.max(range[1] - range[0], 1e-9);
        int w = (int) Math.floor((key - range[0]) / span * waves);
        return Math.clamp(w, 0, waves - 1);
    }

    /**
     * Number of whole waves released at progress {@code p} (0..1): waves {@code [0, released)} may be written. 1 or more
     * releases everything.
     */
    public static int released(float p, int waves) {
        if (p >= 1) return waves;
        if (p <= 0) return 0;
        return Math.min(waves, (int) Math.floor(p * waves));
    }

    /** Reorders a classic plan in waves for the edit's progression. */
    public static TerrainPlan schedule(TerrainPlan plan, TerrainEdit edit, double ox, double oy, double oz, Basis basis) {
        TerrainProgression progression = edit.progression();
        double[] range = range(edit);
        int waves = TerrainProgression.waves(range);
        List<List<TerrainPlan.Section>> byWave = new ArrayList<>(waves);
        for (int w = 0; w < waves; w++) byWave.add(new ArrayList<>());
        int[] count = new int[waves];
        for (TerrainPlan.Section s : plan.sections()) {
            int n = s.size();
            int[] wv = new int[n];
            java.util.Arrays.fill(count, 0);
            int lo = waves, hi = -1;
            for (int i = 0; i < n; i++) {
                double wx = s.blockX(i) + .5 - ox, wy = s.blockY(i) + .5 - oy, wz = s.blockZ(i) + .5 - oz;
                double k = progression.key(basis.localX(wx, wy, wz), basis.localY(wx, wy, wz), basis.localZ(wx, wy, wz));
                int w = wave(k, range, waves);
                wv[i] = w;
                count[w]++;
                lo = Math.min(lo, w);
                hi = Math.max(hi, w);
            }
            if (lo == hi) {
                byWave.get(lo).add(new TerrainPlan.Section(s.x(), s.y(), s.z(), s.index(), s.action(), s.value(), lo));
                continue;
            }
            for (int w = lo; w <= hi; w++) {
                if (count[w] == 0) continue;
                short[] index = new short[count[w]];
                byte[] action = new byte[count[w]];
                short[] value = new short[count[w]];
                int j = 0;
                for (int i = 0; i < n; i++) {
                    if (wv[i] != w) continue;
                    index[j] = s.index()[i]; action[j] = s.action()[i]; value[j] = s.value()[i];
                    j++;
                }
                byWave.get(w).add(new TerrainPlan.Section(s.x(), s.y(), s.z(), index, action, value, w));
            }
        }
        List<TerrainPlan.Section> slices = new ArrayList<>(plan.sections().size());
        int[] start = new int[waves + 1];
        for (int w = 0; w < waves; w++) {
            start[w] = slices.size();
            slices.addAll(byWave.get(w));
        }
        start[waves] = slices.size();
        int[] counts = new int[TerrainPlan.ACTIONS];
        for (byte a = 0; a < TerrainPlan.ACTIONS; a++) counts[a] = plan.count(a);
        return new TerrainPlan(slices, counts, new int[] {plan.minX(), plan.minY(), plan.minZ(), plan.maxX(), plan.maxY(), plan.maxZ()},
            plan.rotation(), new int[] {plan.structureX(), plan.structureY(), plan.structureZ()}, plan.stats(), start);
    }

    /**
     * Front distance along the order, blocks from the origin, at progress {@code p}: the raw key at the front (for
     * {@link TerrainProgression.Order#INWARD} its absolute value, the radius still standing).
     */
    public static double front(double[] range, float p) {
        double k = range[0] + (range[1] - range[0]) * Math.clamp(p, 0f, 1f);
        return Math.abs(k);
    }
}
