package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Sky;
import java.util.Comparator;
import java.util.List;

/**
 * Pure logic of the celestial overrides (0.16.1, {@link Celestial}): deterministic precedence, the layered weight
 * shares of one body, orbits and the sheet cells. No Minecraft, so {@code checkBudget} covers it.
 */
public final class CelestialMath {
    private CelestialMath() {}

    /** Source ranks used as the tie-break after the priority: global events, HERO effects, effects, the profile. */
    public static final int RANK_PROFILE = 0, RANK_EFFECT = 1, RANK_HERO = 2, RANK_EVENT = 3;
    /** Below this share a replacement is not drawn and the vanilla body counts as fully visible. */
    public static final float EPSILON = 1e-3f;

    /**
     * One override competing for a body this frame.
     *
     * @param value    what the caller attaches (the resolved override)
     * @param mode     what it does
     * @param weight   its weight, 0..1
     * @param priority {@link Celestial#priority()}
     * @param rank     source rank ({@link #RANK_EVENT} ... {@link #RANK_PROFILE})
     * @param order    tie-break: larger first (newer instances)
     */
    public record Candidate<T>(T value, Celestial.Mode mode, float weight, int priority, int rank, long order) {}

    /** One drawn replacement and its share of the body (0..1). */
    public record Share<T>(T value, float share) {}

    /** Result for one body: replacements to draw (at most {@link Celestial#MAX_DRAWN}, strongest first) and the vanilla share. */
    public record Result<T>(List<Share<T>> drawn, float vanilla, float hidden) {
        /** True when the vanilla body is drawn unchanged and nothing replaces it. */
        public boolean untouched() { return drawn.isEmpty() && vanilla >= 1 - EPSILON; }
    }

    /** Precedence: priority, then rank, then order, all descending. */
    public static final Comparator<Candidate<?>> PRECEDENCE = Comparator
        .comparingInt((Candidate<?> c) -> -c.priority())
        .thenComparingInt(c -> -c.rank())
        .thenComparing(c -> -c.order());

    /**
     * Layers the candidates of one body in {@link #PRECEDENCE} order: each takes {@code weight} of what the ones before
     * it left; VANILLA candidates give their share back to the vanilla body, HIDDEN ones to nothing, REPLACE ones to
     * their replacement. Replacements beyond {@link Celestial#MAX_DRAWN} (the weakest shares) are dropped. Sorts
     * {@code candidates} in place.
     */
    public static <T> Result<T> resolve(List<Candidate<T>> candidates) {
        if (candidates.isEmpty()) return new Result<>(List.of(), 1, 0);
        candidates.sort(PRECEDENCE);
        float remaining = 1, vanilla = 0, hidden = 0;
        java.util.ArrayList<Share<T>> drawn = new java.util.ArrayList<>(2);
        for (Candidate<T> c : candidates) {
            float w = Float.isNaN(c.weight()) ? 0 : Math.clamp(c.weight(), 0f, 1f);
            float share = w * remaining;
            if (share <= 0) continue;
            remaining -= share;
            switch (c.mode()) {
                case VANILLA -> vanilla += share;
                case HIDDEN -> hidden += share;
                case REPLACE -> drawn.add(new Share<>(c.value(), share));
            }
            if (remaining <= EPSILON) { remaining = 0; break; }
        }
        vanilla += remaining;
        drawn.sort((a, b) -> Float.compare(b.share(), a.share()));
        while (drawn.size() > Celestial.MAX_DRAWN) drawn.removeLast();
        drawn.removeIf(s -> s.share() < EPSILON);
        return new Result<>(List.copyOf(drawn), vanilla >= 1 - EPSILON ? 1 : vanilla, hidden);
    }

    /**
     * Direction of a body (unit, world axes) for an orbit. {@code timeOfDay} is the game's eased time of day (NaN in a
     * dimension without a vanilla sun), {@code dayTime} the client's day clock in ticks (partial included), and
     * {@code orbitDegrees} the {@link Celestial.Param#ORBIT} offset. The moon sits opposite the sun on the same orbit.
     */
    public static Sky.Direction direction(Celestial c, Celestial.State s, double timeOfDay, double dayTime) {
        boolean moon = c.body() == Celestial.Body.MOON;
        return switch (c.orbit()) {
            case FIXED -> Sky.Direction.of(c.fixedAzimuth() + s.azimuth(), Math.clamp(c.fixedElevation() + s.elevation(), -90, 90));
            case VANILLA -> {
                if (Double.isNaN(timeOfDay)) yield moon ? SkyMath.NO_MOON : SkyMath.NO_SUN;
                yield onOrbit(timeOfDay + s.orbit() / 360.0, 0, moon);
            }
            case CUSTOM -> onOrbit((dayTime - 6000) / c.period() + (c.offset() + s.orbit()) / 360.0, c.inclination(), moon);
        };
    }

    /**
     * Point of the vanilla-like orbit at {@code turns} (0 = zenith, 0.25 = west, like {@link SkyMath#sunDirection}),
     * with the plane tilted by {@code inclination} degrees about the east-west axis (toward the south when positive).
     */
    public static Sky.Direction onOrbit(double turns, double inclination, boolean opposite) {
        double a = turns * Math.PI * 2;
        double x = -Math.sin(a), y = Math.cos(a), z = 0;
        if (inclination != 0) {
            double i = Math.toRadians(inclination), c = Math.cos(i), s = Math.sin(i);
            double ny = y * c, nz = y * s;
            y = ny; z = nz;
        }
        return opposite ? new Sky.Direction(-x, -y, -z) : new Sky.Direction(x, y, z);
    }

    /**
     * Texture rectangle of this frame: {@code out = (u0, v0, u1, v1)} of the current cell and {@code out[4..7]} of the
     * next one, with {@code out[8]} the blend toward it (0 without blending). Phases pick a cell of the sheet from the
     * game's moon phase (0..7); a vertical sheet picks a frame from {@code frame} (track) or {@code seconds × fps}.
     */
    public static void cell(Celestial c, int moonPhase, float frame, double seconds, float[] out) {
        int columns = 1, rows = 1, index = 0, next = 0;
        float blend = 0;
        switch (c.phases()) {
            case VANILLA -> { columns = 4; rows = 2; index = next = Math.floorMod(moonPhase, 8); }
            case CUSTOM -> {
                columns = c.columns(); rows = c.rows();
                int cells = columns * rows;
                index = next = Math.min(cells - 1, Math.floorMod(moonPhase, 8) * cells / 8);
            }
            case STATIC -> {
                rows = c.frames();
                if (rows > 1) {
                    double f = Float.isNaN(frame) ? seconds * c.fps() : frame;
                    double whole = Math.floor(f);
                    index = Math.floorMod((long) whole, rows);
                    next = Math.floorMod(index + 1, rows);
                    blend = c.blendFrames() ? (float) (f - whole) : 0;
                }
            }
        }
        rect(index, columns, rows, out, 0);
        rect(next, columns, rows, out, 4);
        out[8] = blend;
    }

    private static void rect(int index, int columns, int rows, float[] out, int at) {
        int col = index % columns, row = index / columns;
        out[at] = col / (float) columns;
        out[at + 1] = row / (float) rows;
        out[at + 2] = (col + 1) / (float) columns;
        out[at + 3] = (row + 1) / (float) rows;
    }

    /** Half-size of the quad at 100 blocks for an angular size in degrees ({@code 100 tan(size / 2)}; 30 for the vanilla sun). */
    public static float halfSize(float degrees) {
        return (float) (100 * Math.tan(Math.toRadians(Math.clamp(degrees, 0, Celestial.MAX_SIZE)) / 2));
    }

    /**
     * Extent of the drawn quad, in texture half-sizes: 1 without a halo, or enough to hold the halo
     * ({@code disc × (1 + spread)}).
     */
    public static float extent(float disc, float spread) {
        return Math.max(1, disc * (1 + Math.max(spread, 0)) * 1.02f);
    }

    /** Angular radius of the visible disc, radians: {@code atan(halfSize × disc / 100)}. */
    public static double discRadius(float sizeDegrees, float disc) {
        return Math.atan(halfSize(sizeDegrees) * disc / 100.0);
    }
}
