package dev.calamidade_awakening.api;

import java.util.List;

/**
 * Budgets of the native particle engine (0.16.8), pure. Particles have their own caps per quality profile, separate
 * from every other lane (trails, primitives, beams, lights, decals keep theirs untouched): drawn particles, resident
 * (simulated) particles, drawn emitters, draw calls, collision checks, estimated screen coverage (overdraw) and
 * emission rows for advanced looks. Admission is by priority first (HERO effects promote NORMAL emitters to IMPORTANT),
 * then nearest; decorative density drops with distance and on LOW/BALANCED before anything important is thinned, and
 * an emitter over its share is decimated uniformly (every k-th particle) so its shape survives.
 */
public final class ParticleBudget {
    private ParticleBudget() {}

    /** Most particle draw runs per frame (absolute; the profile caps are lower). */
    public static final int MAX_DRAWS = 16;
    /** Most emitters with an advanced look drawn per frame (emission rows reserved for them). */
    public static final int MAX_LOOKS = 64;
    /** Most ended instances whose particles still drain. */
    public static final int MAX_DRAINING = 128;

    /**
     * Caps of one profile.
     *
     * @param name       profile name
     * @param drawn      particles drawn per frame
     * @param resident   particles alive (simulated) at once
     * @param emitters   emitters drawn per frame
     * @param draws      particle draw runs per frame
     * @param collisions block collision checks per frame (integrated path)
     * @param coverage   estimated screen coverage of drawn particles, in screens (overdraw guard)
     * @param looks      emitters drawn with an advanced look (emission rows)
     */
    public record Limits(String name, int drawn, int resident, int emitters, int draws, int collisions, double coverage, int looks) {}

    /** Caps of a profile name (LOW, BALANCED, HIGH, ULTRA; anything else is the test profile, unlimited). */
    public static Limits of(String profile) {
        return switch (profile) {
            case "LOW" -> new Limits("LOW", 2000, 4000, 32, 4, 512, 3, 8);
            case "BALANCED" -> new Limits("BALANCED", 6000, 12000, 64, 6, 1024, 6, 16);
            case "HIGH" -> new Limits("HIGH", 12000, 24000, 128, 8, 2048, 10, 32);
            case "ULTRA" -> new Limits("ULTRA", 20000, 40000, 192, 12, 4096, 16, 48);
            default -> new Limits("UNLIMITED", 65536, 131072, 512, MAX_DRAWS, 16384, 64, MAX_LOOKS);
        };
    }

    /**
     * Spawn density 0..1 of an emitter: 1 for IMPORTANT and CRITICAL (and HERO-promoted) emitters; decorative and
     * normal emitters thin out on LOW (0.5) and BALANCED (0.75), with distance (×0.6 beyond 48 blocks, ×0.3 beyond 96)
     * and DECORATIVE ones once more on LOW. Applied deterministically per particle index.
     */
    public static float density(String profile, int priority, double distance) {
        if (priority >= 2) return 1;
        float d = switch (profile) {
            case "LOW" -> priority == 0 ? .35f : .5f;
            case "BALANCED" -> .75f;
            default -> 1f;
        };
        if (distance > 96) d *= .3f;
        else if (distance > 48) d *= .6f;
        return d;
    }

    /**
     * One visible emitter competing for this frame.
     *
     * @param priority     0..3 effective priority
     * @param distance     blocks from the camera to its bounds
     * @param live         live particles
     * @param perParticle  estimated screen coverage of one of its particles (fraction of the screen)
     */
    public record Request(int priority, double distance, int live, double perParticle) {}

    /**
     * Particles drawn for each request (same order): highest priority first, then nearest, each taking what is left
     * of the drawn cap, the coverage cap and the emitter cap. Returns the counts and writes the totals into
     * {@code totals} ([0] drawn, [1] rejected particles, [2] rejected emitters) when it is not null.
     */
    public static int[] allocate(List<Request> requests, Limits limits, int[] totals) {
        int n = requests.size();
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        java.util.Arrays.sort(order, (x, y) -> {
            Request a = requests.get(x), b = requests.get(y);
            if (a.priority() != b.priority()) return Integer.compare(b.priority(), a.priority());
            return Double.compare(a.distance(), b.distance());
        });
        int[] drawn = new int[n];
        int left = limits.drawn(), emitters = limits.emitters(), rejected = 0, rejectedEmitters = 0;
        double coverLeft = limits.coverage();
        for (int k : order) {
            Request r = requests.get(k);
            if (r.live() <= 0) continue;
            if (emitters <= 0 || left <= 0) { rejected += r.live(); rejectedEmitters++; continue; }
            int take = Math.min(r.live(), left);
            if (r.perParticle() > 0) take = (int) Math.min(take, Math.floor(coverLeft / r.perParticle()));
            if (take <= 0) { rejected += r.live(); rejectedEmitters++; continue; }
            drawn[k] = take;
            left -= take;
            coverLeft -= take * Math.max(0, r.perParticle());
            emitters--;
            rejected += r.live() - take;
        }
        if (totals != null) {
            totals[0] = limits.drawn() - left;
            totals[1] = rejected;
            totals[2] = rejectedEmitters;
        }
        return drawn;
    }

    /** Stride of a uniform decimation drawing {@code drawn} of {@code live} particles (1 = all). */
    public static double stride(int live, int drawn) { return drawn <= 0 ? Double.POSITIVE_INFINITY : Math.max(1.0, live / (double) drawn); }
}
