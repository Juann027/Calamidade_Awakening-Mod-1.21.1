package dev.calamidade_awakening.api.v1;

import java.util.Arrays;
import java.util.Objects;

/**
 * Immutable path of an advanced {@link Beam} (0.16.5 Experimental): the shape the beam follows between its two ends,
 * plus optional secondary strands and branches. Attach it with {@link Beam.Builder#path(BeamPath)}; a beam without a
 * path keeps the exact 0.9/0.16.4 straight analytic rendering and cost.
 *
 * <p><b>Base shapes.</b>
 * <ul>
 * <li>{@link #straight()}: the straight segment between the ends (useful with modifiers, flares or caps).</li>
 * <li>{@link #through(Point...)}: a segmented (polyline) path through control points; corners stay sharp.</li>
 * <li>{@link #spline(Point...)}: a smooth centripetal Catmull-Rom curve through the control points (no overshoot on
 * uneven spacing).</li>
 * <li>{@link #arc(double, double)}: a single bow between the ends, {@code up} blocks toward the world up (made
 * perpendicular to the beam) and {@code side} blocks sideways at the middle.</li>
 * </ul>
 * Control points are ordinary {@link Point}s resolved every frame on the client: instance center or facing offsets,
 * world positions, the anchor or caster (eyes, aim), and {@link Point#socket rig sockets}, so a path follows moving
 * entities, weapons, projectiles and targets without packets.
 *
 * <p><b>Modifiers</b> (applied over the base shape, attached at both ends within a short distance so the ends never
 * move): {@link Builder#helix helix}, {@link Builder#oscillate oscillation}, {@link Builder#jitter jitter}
 * (lightning-like zigzag rerolled a few times per second) and a longitudinal {@link Builder#taper width curve}. The
 * beam's own {@link Beam.Builder#wave wave} and {@link Beam.Builder#noise noise} also apply, evaluated on the path. All
 * lateral modifiers scale with the beam's {@link Beam.Param#PATH_AMOUNT} track.
 *
 * <p><b>Secondary geometry.</b> {@link Builder#strands strands} spiral around the main path (filaments, plasma
 * sheaths, twisted energy); {@link Builder#branches branches} fork off it (electric arcs). Both inherit the beam's
 * colors, emission and material at reduced width and intensity, and are the first thing the engine drops under
 * pressure (LOW: no branches and at most one strand; BALANCED: half), before the primary silhouette loses detail.
 *
 * <p><b>Rendering and cost.</b> The engine still draws every beam of the frame in its single screen-space
 * {@code beams} pass: a path becomes a bounded polyline of at most {@value #MAX_POINTS} points evaluated analytically
 * per pixel (minimum distance to the segments, so joints never double up), behind a conservative bounding sphere.
 * Tessellation is adaptive: curvature, helix turns, waves and jitter cells ask for points; the projected size on
 * screen and the quality profile cap them (LOW 12, BALANCED 20, HIGH 28, ULTRA 32 points), and a per-frame point
 * budget shared by every path beam (HERO effects first) scales them down before anything is removed. Only the visible
 * span ({@link Beam.Param#RETRACT} to {@link Beam.Param#REVEAL}) is evaluated.
 *
 * <pre>{@code
 * static final Beam WHIP = Beam.builder(Point.casterEye(0, -.3, 0), Point.casterAim(14))
 *     .width(.18f, 1.1f).color(0xffffffff, 0xffff4fd0)
 *     .path(BeamPath.spline(Point.facing(1.5, 1, 5), Point.facing(-1, -.5, 10))
 *         .oscillate(.6f, 7f, .4f).taper(Trail.Curve.linear(1, .2f))
 *         .strands(2, .35f, 3f, .5f).build())
 *     .endFlare(Beam.Flare.of(0xffffd0f0, .8f, 2f).rays(4))
 *     .build();
 * }</pre>
 *
 * Invalid input throws {@link IllegalArgumentException}.
 */
public final class BeamPath {
    /** Most drawn points of one path after tessellation (shader limit). */
    public static final int MAX_POINTS = 32;
    /** Most control points between the ends of {@link #through} and {@link #spline}. */
    public static final int MAX_VIA = 8;
    /** Most strands around one beam. */
    public static final int MAX_STRANDS = 6;
    /** Most branches of one beam. */
    public static final int MAX_BRANCHES = 8;
    /** Points of one branch polyline. */
    public static final int BRANCH_POINTS = 6;

    /** Base shape of the path. */
    public enum Kind {
        /** Straight segment between the ends. */
        STRAIGHT,
        /** Polyline through the control points (sharp corners). */
        SEGMENTED,
        /** Centripetal Catmull-Rom spline through the control points. */
        SPLINE,
        /** Quadratic bow between the ends. */
        ARC
    }

    private final Kind kind;
    private final Point[] via;
    private final double bendUp, bendSide;
    private final float helixRadius, helixTurns, helixSpeed, oscAmplitude, oscWavelength, oscSpeed, jitter, jitterCell,
        jitterRate, strandRadius, strandTwist, strandSpeed, strandWidth, strandIntensity, branchLength, branchAngle,
        branchRate, branchWidth, branchIntensity;
    private final int segments, strands, branches;
    private final Trail.Curve taper;

    private BeamPath(Builder b) {
        kind = b.kind; via = b.via; bendUp = b.bendUp; bendSide = b.bendSide;
        helixRadius = b.helixRadius; helixTurns = b.helixTurns; helixSpeed = b.helixSpeed;
        oscAmplitude = b.oscAmplitude; oscWavelength = b.oscWavelength; oscSpeed = b.oscSpeed;
        jitter = b.jitter; jitterCell = b.jitterCell; jitterRate = b.jitterRate;
        strands = b.strands; strandRadius = b.strandRadius; strandTwist = b.strandTwist; strandSpeed = b.strandSpeed;
        strandWidth = b.strandWidth; strandIntensity = b.strandIntensity;
        branches = b.branches; branchLength = b.branchLength; branchAngle = b.branchAngle; branchRate = b.branchRate;
        branchWidth = b.branchWidth; branchIntensity = b.branchIntensity;
        segments = b.segments; taper = b.taper;
    }

    /** Straight path between the beam ends (add modifiers, strands or branches to it). */
    public static Builder straight() { return new Builder(Kind.STRAIGHT, new Point[0]); }

    /**
     * Segmented path: from the beam start through {@code via} (1..{@value #MAX_VIA} points, in order) to the beam end,
     * with sharp corners.
     */
    public static Builder through(Point... via) { return new Builder(Kind.SEGMENTED, checkVia(via)); }

    /**
     * Smooth path: a centripetal Catmull-Rom spline from the beam start through {@code via} (1..{@value #MAX_VIA}
     * points) to the beam end.
     */
    public static Builder spline(Point... via) { return new Builder(Kind.SPLINE, checkVia(via)); }

    /**
     * Curved path: a single bow whose middle sits {@code up} blocks toward the world up (made perpendicular to the beam;
     * for a vertical beam, toward the instance's forward) and {@code side} blocks to the side, each -256..256.
     */
    public static Builder arc(double up, double side) {
        Builder b = new Builder(Kind.ARC, new Point[0]);
        b.bendUp = Builder.range("arc up", up, -256, 256);
        b.bendSide = Builder.range("arc side", side, -256, 256);
        return b;
    }

    /** Base shape. */
    public Kind kind() { return kind; }
    /** Control points between the ends (a copy; empty for straight and arc paths). */
    public Point[] via() { return via.clone(); }
    /** Number of control points between the ends. */
    public int viaCount() { return via.length; }
    /** One control point between the ends. */
    public Point via(int i) { return via[i]; }
    /** Arc bow toward the up direction, blocks. */
    public double bendUp() { return bendUp; }
    /** Arc bow sideways, blocks. */
    public double bendSide() { return bendSide; }
    /** Helix radius, blocks (0 = none). */
    public float helixRadius() { return helixRadius; }
    /** Helix turns over the whole path. */
    public float helixTurns() { return helixTurns; }
    /** Helix rotation, turns per second. */
    public float helixSpeed() { return helixSpeed; }
    /** Oscillation amplitude, blocks (0 = none). */
    public float oscillationAmplitude() { return oscAmplitude; }
    /** Oscillation wavelength, blocks. */
    public float oscillationWavelength() { return oscWavelength; }
    /** Oscillation travel along the path, blocks per tick. */
    public float oscillationSpeed() { return oscSpeed; }
    /** Jitter amplitude, blocks (0 = none). */
    public float jitter() { return jitter; }
    /** Jitter cell (distance between zigzag corners), blocks. */
    public float jitterCell() { return jitterCell; }
    /** Jitter rerolls per second (0 = a fixed zigzag per instance). */
    public float jitterRate() { return jitterRate; }
    /** Longitudinal width multiplier from start (0) to end (1), or null for a constant width. */
    public Trail.Curve taper() { return taper; }
    /** Most points requested for the main path, 2..{@value #MAX_POINTS} (quality and screen size cap it). */
    public int segments() { return segments; }
    /** Number of strands. */
    public int strands() { return strands; }
    /** Strand distance from the main path, blocks. */
    public float strandRadius() { return strandRadius; }
    /** Strand turns around the path over its whole length. */
    public float strandTwist() { return strandTwist; }
    /** Strand rotation, turns per second. */
    public float strandSpeed() { return strandSpeed; }
    /** Strand width as a fraction of the beam widths. */
    public float strandWidth() { return strandWidth; }
    /** Strand brightness as a fraction of the beam's. */
    public float strandIntensity() { return strandIntensity; }
    /** Number of branches. */
    public int branches() { return branches; }
    /** Branch length, blocks. */
    public float branchLength() { return branchLength; }
    /** Branch angle from the path, degrees. */
    public float branchAngle() { return branchAngle; }
    /** Branch rerolls per second (0 = fixed per instance). */
    public float branchRate() { return branchRate; }
    /** Branch width as a fraction of the beam widths. */
    public float branchWidth() { return branchWidth; }
    /** Branch brightness as a fraction of the beam's. */
    public float branchIntensity() { return branchIntensity; }
    /** True when some lateral modifier (helix, oscillation, jitter) displaces the base shape. */
    public boolean modified() { return helixRadius > 0 || oscAmplitude > 0 || jitter > 0; }

    /** Short description for logs: kind, control points, strands and branches. */
    @Override public String toString() {
        return "BeamPath[" + kind + ", via " + via.length + ", strands " + strands + ", branches " + branches + "]";
    }

    private static Point[] checkVia(Point[] via) {
        Objects.requireNonNull(via, "via");
        if (via.length < 1 || via.length > MAX_VIA)
            throw new IllegalArgumentException("A beam path takes 1.." + MAX_VIA + " control points");
        for (Point p : via) Objects.requireNonNull(p, "control point");
        return Arrays.copyOf(via, via.length);
    }

    /** Builder of a {@link BeamPath}. Every setter validates its arguments right away. */
    public static final class Builder {
        private final Kind kind;
        private final Point[] via;
        private double bendUp, bendSide;
        private float helixRadius, helixTurns = 2, helixSpeed, oscAmplitude, oscWavelength = 4, oscSpeed, jitter,
            jitterCell = 1.5f, jitterRate = 12, strandRadius = .3f, strandTwist = 2, strandSpeed, strandWidth = .35f,
            strandIntensity = .6f, branchLength = 3, branchAngle = 35, branchRate = 10, branchWidth = .4f,
            branchIntensity = .7f;
        private int segments = MAX_POINTS, strands, branches;
        private Trail.Curve taper;

        private Builder(Kind kind, Point[] via) { this.kind = kind; this.via = via; }

        /**
         * Helix around the base shape: {@code radius} 0..16 blocks, {@code turns} over the whole path 0..64,
         * {@code turnsPerSecond} -8..8 (rotation). Attached at both ends.
         */
        public Builder helix(float radius, float turns, float turnsPerSecond) {
            helixRadius = range("helix radius", radius, 0, 16);
            helixTurns = range("helix turns", turns, 0, 64);
            helixSpeed = range("helix speed", turnsPerSecond, -8, 8);
            return this;
        }

        /**
         * Lateral oscillation (a flowing whip or snake): {@code amplitude} 0..16 blocks, {@code wavelength} 0.25..256
         * blocks, {@code speed} -8..8 blocks per tick along the path. Attached at both ends.
         */
        public Builder oscillate(float amplitude, float wavelength, float speed) {
            oscAmplitude = range("oscillation amplitude", amplitude, 0, 16);
            oscWavelength = range("oscillation wavelength", wavelength, .25f, 256);
            oscSpeed = range("oscillation speed", speed, -8, 8);
            return this;
        }

        /**
         * Lightning-like zigzag: {@code amplitude} 0..8 blocks, corners every {@code cell} 0.25..64 blocks, rerolled
         * {@code rerollsPerSecond} 0..60 times per second (0 = one fixed shape per instance).
         */
        public Builder jitter(float amplitude, float cell, float rerollsPerSecond) {
            jitter = range("jitter amplitude", amplitude, 0, 8);
            jitterCell = range("jitter cell", cell, .25f, 64);
            jitterRate = range("jitter rate", rerollsPerSecond, 0, 60);
            return this;
        }

        /**
         * Width multiplier along the path, start (0) to end (1), e.g. {@code Trail.Curve.linear(1, 0)} for a beam that
         * thins to a point; values are clamped to 0..8 when drawn.
         */
        public Builder taper(Trail.Curve curve) { taper = Objects.requireNonNull(curve, "taper"); return this; }

        /** Most points requested for the main path, 2..{@value #MAX_POINTS} (default {@value #MAX_POINTS}). */
        public Builder segments(int points) {
            if (points < 2 || points > MAX_POINTS) throw new IllegalArgumentException("Path points must be within 2.." + MAX_POINTS);
            segments = points;
            return this;
        }

        /**
         * Strands spiralling around the main path: {@code count} 0..{@value #MAX_STRANDS}, {@code radius} 0..8 blocks,
         * {@code twist} turns over the whole path -64..64, {@code turnsPerSecond} -8..8. Default style: 35% of the widths,
         * 60% of the brightness ({@link #strandStyle}).
         */
        public Builder strands(int count, float radius, float twist, float turnsPerSecond) {
            if (count < 0 || count > MAX_STRANDS) throw new IllegalArgumentException("Strands must be within 0.." + MAX_STRANDS);
            strands = count;
            strandRadius = range("strand radius", radius, 0, 8);
            strandTwist = range("strand twist", twist, -64, 64);
            strandSpeed = range("strand speed", turnsPerSecond, -8, 8);
            return this;
        }

        /** Strand width and brightness as fractions of the beam's, each 0..1. */
        public Builder strandStyle(float width, float intensity) {
            strandWidth = range("strand width", width, 0, 1);
            strandIntensity = range("strand intensity", intensity, 0, 1);
            return this;
        }

        /**
         * Branches forking off the path (electric arcs): {@code count} 0..{@value #MAX_BRANCHES}, {@code length}
         * 0..64 blocks, {@code angle} 0..90 degrees from the path, rerolled {@code rerollsPerSecond} 0..60 times per
         * second. Default style: 40% of the widths, 70% of the brightness ({@link #branchStyle}).
         */
        public Builder branches(int count, float length, float angle, float rerollsPerSecond) {
            if (count < 0 || count > MAX_BRANCHES) throw new IllegalArgumentException("Branches must be within 0.." + MAX_BRANCHES);
            branches = count;
            branchLength = range("branch length", length, 0, 64);
            branchAngle = range("branch angle", angle, 0, 90);
            branchRate = range("branch rate", rerollsPerSecond, 0, 60);
            return this;
        }

        /** Branch width and brightness as fractions of the beam's, each 0..1. */
        public Builder branchStyle(float width, float intensity) {
            branchWidth = range("branch width", width, 0, 1);
            branchIntensity = range("branch intensity", intensity, 0, 1);
            return this;
        }

        /** Immutable path. */
        public BeamPath build() { return new BeamPath(this); }

        static float range(String what, float value, float min, float max) {
            if (!(value >= min && value <= max)) throw new IllegalArgumentException(what + " must be within " + min + ".." + max);
            return value;
        }

        static double range(String what, double value, double min, double max) {
            if (!(value >= min && value <= max)) throw new IllegalArgumentException(what + " must be within " + min + ".." + max);
            return value;
        }
    }
}
