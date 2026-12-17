package dev.calamidade_awakening.bench;

import dev.calamidade_awakening.api.TerrainPlan;

/**
 * A 64-bit digest of everything a terrain plan decides (0.21.x): bounds, counts, waves and every section's positions,
 * actions and values, in order. Two plans with the same digest write the same blocks in the same order; the in-game
 * benchmark compares the plan each mode produced with a sequential plan of the same request. Pure Java.
 */
public final class PlanDigest {
    private static final long PRIME = 0x100000001b3L;

    private PlanDigest() {}

    public static long of(TerrainPlan plan) {
        long h = 0xcbf29ce484222325L;
        h = mix(h, plan.total());
        h = mix(h, plan.minX()); h = mix(h, plan.minY()); h = mix(h, plan.minZ());
        h = mix(h, plan.maxX()); h = mix(h, plan.maxY()); h = mix(h, plan.maxZ());
        h = mix(h, plan.rotation());
        h = mix(h, plan.structureX()); h = mix(h, plan.structureY()); h = mix(h, plan.structureZ());
        for (int a = 0; a < TerrainPlan.ACTIONS; a++) h = mix(h, plan.count((byte) a));
        h = mix(h, plan.waves());
        for (int w = 0; w <= plan.waves(); w++) h = mix(h, plan.waveStart(w));
        for (TerrainPlan.Section s : plan.sections()) {
            h = mix(h, s.x()); h = mix(h, s.y()); h = mix(h, s.z()); h = mix(h, s.wave());
            h = mix(h, s.index().length);
            for (int i = 0; i < s.index().length; i++) {
                h = mix(h, s.index()[i]);
                h = mix(h, s.action()[i]);
                h = mix(h, s.value()[i]);
            }
        }
        return h;
    }

    private static long mix(long h, long v) {
        for (int i = 0; i < 8; i++) {
            h ^= (v >>> (i * 8)) & 0xff;
            h *= PRIME;
        }
        return h;
    }
}
