package dev.calamidade_awakening.api;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Trail budget of one frame (0.16.0). Pure. Trails have their own lane: they are not cut by the drawn-effects cap,
 * and lightweight trails never disappear because an unrelated effect used the instance budget. Coverage first:
 * under pressure trails are <em>simplified</em> before any is removed, in this order:
 *
 * <ol>
 * <li>level 1: fewer subdivisions on curves (half the profile's maximum);</li>
 * <li>level 2: no subdivision, straight runs simplified (corners kept);</li>
 * <li>level 3: stronger simplification (still keeping corners and discontinuities; the retained history is
 * not shortened: reach and shape stay);</li>
 * <li>only then DECORATIVE trails are dropped, farthest first, then NORMAL ones; IMPORTANT and CRITICAL trails are
 * never dropped by the segment budget (the hard vertex cap trims their tails last).</li>
 * </ol>
 *
 * Levels rise at once and fall only after {@link #RELAX_FRAMES} calm frames (no oscillation). A CPU governor adds a
 * floor level while the measured preparation time stays over the profile's ceiling.
 */
public final class TrailBudget {
    /** Absolute safety maxima (configuration cannot exceed them). */
    public static final int MAX_TRAILS = 256, MAX_SEGMENTS = 32768, MAX_DRAWS = 96;
    /** Highest simplification level. */
    public static final int MAX_LEVEL = 3;
    /** Calm frames before a level may drop. */
    public static final int RELAX_FRAMES = 30;
    /** Bytes per vertex of the trail format (position 12, uv 8, color 4, normal 3 + pad 1, since 0.16.1 uv2 4). */
    public static final int VERTEX_BYTES = 32;

    /**
     * Applied limits: trails drawn, segments (quads) per frame, draw calls, profile subdivisions, base simplification
     * angle (degrees, applied from level 2), CPU ceiling (ms) of the preparation.
     */
    public record Limits(String name, int trails, int segments, int draws, int subdivisions, double simplifyDegrees, double cpuMs) {
        public Limits {
            trails = Math.clamp(trails, 0, MAX_TRAILS);
            segments = Math.clamp(segments, 0, MAX_SEGMENTS);
            draws = Math.clamp(draws, 1, MAX_DRAWS);
            subdivisions = Math.clamp(subdivisions, 0, 4);
            simplifyDegrees = Math.clamp(simplifyDegrees, 0, 30);
            cpuMs = Math.clamp(cpuMs, .1, 50);
        }

        /** Defaults of a quality profile (measured costs: docs/TRAILS-0.16.md, "Budgets"). */
        public static Limits of(QualityProfile profile) {
            return switch (profile) {
                case LOW -> new Limits("LOW", 64, 2_500, 16, 1, 6, 1.0);
                case BALANCED -> new Limits("BALANCED", 128, 6_000, 32, 2, 3, 1.5);
                case HIGH -> new Limits("HIGH", 192, 12_000, 48, 3, 1.5, 2.5);
                case ULTRA -> new Limits("ULTRA", 256, 18_000, 64, 4, .75, 3.0);
            };
        }

        /** These limits with segments and trails scaled by {@code percent} (25..200, the client option). */
        public Limits scaled(int percent) {
            int p = Math.clamp(percent, 25, 200);
            return new Limits(name, (int) Math.round(trails * p / 100.0), (int) Math.round(segments * p / 100.0), draws,
                subdivisions, simplifyDegrees, cpuMs);
        }

        /** Unlimited test profile (all safety maxima). */
        public static Limits unlimited() { return new Limits("UNLIMITED", MAX_TRAILS, MAX_SEGMENTS, MAX_DRAWS, 4, 0, 50); }

        /** Vertex buffer bytes needed by the segment cap. */
        public long bufferBytes() { return (long) segments * 4 * VERTEX_BYTES; }
    }

    /** One trail competing this frame: priority 0 (DECORATIVE) .. 3 (CRITICAL), distance, segments at level 0. */
    public record Request(long key, int priority, double distance, int segments) {}

    /** Result: the level per request (−1 = not drawn), how many were simplified and rejected. */
    public record Plan(int[] levels, int simplified, int rejected, int segments) {}

    private final Map<Long, int[]> sticky = new HashMap<>();
    private long frame;
    private int floor, overFrames, calmFrames;

    /** Fraction of segments kept at a level (estimate used by the allocation). */
    public static double factor(int level) {
        return switch (Math.clamp(level, 0, MAX_LEVEL)) { case 0 -> 1; case 1 -> .7; case 2 -> .45; default -> .3; };
    }

    /** Subdivisions at a level, given the trail's own setting and the profile. */
    public static int subdivisions(Limits limits, int level, int trail) {
        int max = Math.min(trail, limits.subdivisions());
        return switch (Math.clamp(level, 0, MAX_LEVEL)) { case 0 -> max; case 1 -> max / 2; default -> 0; };
    }

    /** Simplification angle (radians) at a level; 0 below level 2 unless the profile asks for it. */
    public static double simplify(Limits limits, int level) {
        double base = Math.max(.5, limits.simplifyDegrees());
        return Math.toRadians(switch (Math.clamp(level, 0, MAX_LEVEL)) {
            case 0 -> limits.simplifyDegrees() >= 3 ? limits.simplifyDegrees() : 0;
            case 1 -> limits.simplifyDegrees() >= 3 ? limits.simplifyDegrees() : 0;
            case 2 -> base * 3;
            default -> base * 6;
        });
    }

    /** Most points skipped in a row at a level. */
    public static int maxSkip(int level) { return switch (Math.clamp(level, 0, MAX_LEVEL)) { case 0, 1 -> 1; case 2 -> 2; default -> 4; }; }

    /** Current CPU floor level (0 = none). */
    public int floor() { return floor; }

    /** Reports the measured preparation time of the last frame (ms): sustained overruns raise the floor level. */
    public void measured(double ms, Limits limits) {
        if (ms > limits.cpuMs()) { overFrames++; calmFrames = 0; }
        else if (ms < limits.cpuMs() * .6) { calmFrames++; overFrames = 0; }
        if (overFrames >= 10 && floor < MAX_LEVEL) { floor++; overFrames = 0; }
        if (calmFrames >= 120 && floor > 0) { floor--; calmFrames = 0; }
    }

    /** Forgets levels and the governor (logout, reload, profile change). */
    public void reset() {
        sticky.clear();
        floor = overFrames = calmFrames = 0;
    }

    /** Allocates the frame. The requests are not modified; levels follow the request order. */
    public Plan allocate(List<Request> requests, Limits limits) {
        frame++;
        int count = requests.size();
        int[] levels = new int[count];
        List<Integer> order = new ArrayList<>(count);
        for (int i = 0; i < count; i++) order.add(i);
        order.sort(Comparator.<Integer>comparingInt(i -> -requests.get(i).priority())
            .thenComparingDouble(i -> requests.get(i).distance()).thenComparingLong(i -> requests.get(i).key()));
        int rejected = 0;
        boolean[] in = new boolean[count];
        int kept = 0;
        for (int i : order) {
            if (kept < limits.trails()) { in[i] = true; kept++; levels[i] = floor; }
            else { levels[i] = -1; rejected++; }
        }
        double total = 0;
        for (int i = 0; i < count; i++) if (in[i]) total += requests.get(i).segments() * factor(levels[i]);
        // Raise levels: lowest priority and farthest first, one level per pass.
        List<Integer> worst = new ArrayList<>(order);
        java.util.Collections.reverse(worst);
        for (int pass = 1; pass <= MAX_LEVEL && total > limits.segments(); pass++) {
            for (int i : worst) {
                if (!in[i] || levels[i] >= pass) continue;
                total -= requests.get(i).segments() * (factor(levels[i]) - factor(pass));
                levels[i] = pass;
                if (total <= limits.segments()) break;
            }
        }
        // Then drop DECORATIVE, then NORMAL trails, farthest first.
        for (int priority = 0; priority <= 1 && total > limits.segments(); priority++) {
            for (int i : worst) {
                if (!in[i] || requests.get(i).priority() != priority) continue;
                total -= requests.get(i).segments() * factor(levels[i]);
                in[i] = false; levels[i] = -1; rejected++;
                if (total <= limits.segments()) break;
            }
        }
        // Hysteresis: a level rises at once, falls only after RELAX_FRAMES frames in a row asking for less.
        int simplified = 0;
        for (int i = 0; i < count; i++) {
            if (!in[i]) continue;
            long key = requests.get(i).key();
            int asked = levels[i];
            int[] s = sticky.computeIfAbsent(key, k -> new int[] {asked, 0, 0});
            if (levels[i] >= s[0]) { s[0] = levels[i]; s[1] = 0; }
            else if (++s[1] >= RELAX_FRAMES) { s[0]--; s[1] = 0; }
            levels[i] = Math.max(levels[i], s[0]);
            s[2] = (int) frame;
            if (levels[i] > 0) simplified++;
        }
        if ((frame & 255) == 0) sticky.values().removeIf(s -> (int) frame - s[2] > 600);
        int segments = 0;
        for (int i = 0; i < count; i++) if (levels[i] >= 0) segments += (int) Math.ceil(requests.get(i).segments() * factor(levels[i]));
        return new Plan(levels, simplified, rejected, Math.min(segments, limits.segments()));
    }

    /** Effective priority (0..3) from a light priority ordinal and whether the effect is HERO (NORMAL → IMPORTANT). */
    public static int priority(int lightPriorityOrdinal, boolean hero) {
        int p = Math.clamp(lightPriorityOrdinal, 0, 3);
        return hero && p == 1 ? 2 : p;
    }
}
