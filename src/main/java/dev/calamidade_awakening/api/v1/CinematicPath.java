package dev.calamidade_awakening.api.v1;

import dev.calamidade_awakening.api.CinematicMath;
import java.util.Arrays;
import java.util.Objects;

/**
 * A keyed path through a {@link CinematicScene}'s space (0.17.1): positions in scene units at local ticks of the host
 * effect's timeline, joined by a smooth Catmull-Rom curve (default) or straight segments. Used by
 * {@link CinematicObject.Builder#path} (an object that travels) and {@link CinematicCamera.Shot#path} (a camera that
 * flies). Before the first key the path holds its first position; after the last key, its last one. Pure Java,
 * immutable.
 *
 * <pre>{@code
 * CinematicPath.smooth().key(0, 0, 40, -900).key(120, 0, 20, -200).key(200, 30, 6, -40).build()
 * }</pre>
 */
public final class CinematicPath {
    /** Most keys in one path. */
    public static final int MAX_KEYS = 64;
    /** Largest coordinate, scene units. */
    public static final double MAX_COORDINATE = 1e9;

    private final double[] times, values;
    private final boolean smooth;

    private CinematicPath(Builder b) {
        times = Arrays.copyOf(b.times, b.count);
        values = Arrays.copyOf(b.values, b.count * 3);
        smooth = b.smooth;
    }

    /** A path joined by a smooth (uniform Catmull-Rom) curve through every key. */
    public static Builder smooth() { return new Builder(true); }

    /** A path of straight segments between keys. */
    public static Builder linear() { return new Builder(false); }

    /** True for a smooth curve. */
    public boolean isSmooth() { return smooth; }

    /** Number of keys (1..{@value #MAX_KEYS}). */
    public int keys() { return times.length; }

    /** Tick of key {@code i}. */
    public double tick(int i) { return times[i]; }

    /** Position at a local age in ticks (partial ticks allowed), scene units: {x, y, z}. */
    public double[] at(double tick) { return CinematicMath.path(times, values, smooth, tick); }

    /** Builder of a {@link CinematicPath}. */
    public static final class Builder {
        private final boolean smooth;
        private double[] times = new double[8], values = new double[24];
        private int count;

        private Builder(boolean smooth) { this.smooth = smooth; }

        /**
         * Adds a key: the position (scene units, |value| ≤ {@value #MAX_COORDINATE}) at local tick {@code tick}
         * (0..12000, strictly after the previous key).
         */
        public Builder key(int tick, double x, double y, double z) {
            if (count >= MAX_KEYS) throw new IllegalArgumentException("At most " + MAX_KEYS + " keys per path");
            if (tick < 0 || tick > 12000) throw new IllegalArgumentException("Path key tick must be within 0..12000: " + tick);
            if (count > 0 && tick <= times[count - 1]) throw new IllegalArgumentException("Path keys must have increasing ticks");
            CinematicObject.coordinate(x); CinematicObject.coordinate(y); CinematicObject.coordinate(z);
            if (count == times.length) {
                times = Arrays.copyOf(times, count * 2);
                values = Arrays.copyOf(values, count * 6);
            }
            times[count] = tick;
            values[count * 3] = x; values[count * 3 + 1] = y; values[count * 3 + 2] = z;
            count++;
            return this;
        }

        /** The path (at least one key). */
        public CinematicPath build() {
            if (count == 0) throw new IllegalStateException("A path needs at least one key");
            return new CinematicPath(this);
        }
    }

    /** Readable summary (diagnostics). */
    @Override public String toString() { return "CinematicPath[" + times.length + " keys" + (smooth ? ", smooth" : "") + "]"; }

    /** Equal when every setting is equal. */
    @Override public boolean equals(Object o) {
        return o instanceof CinematicPath p && smooth == p.smooth && Arrays.equals(times, p.times) && Arrays.equals(values, p.values);
    }

    /** Hash consistent with {@link #equals}. */
    @Override public int hashCode() { return Objects.hash(smooth, Arrays.hashCode(times), Arrays.hashCode(values)); }
}
