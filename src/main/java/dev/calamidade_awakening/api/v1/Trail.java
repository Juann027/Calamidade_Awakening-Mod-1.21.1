package dev.calamidade_awakening.api.v1;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Immutable native trail or ribbon of one effect (0.16.0, Combat VFX phase 1). The engine samples, stores and draws
 * every trail of the frame as batched world-space geometry (one dynamic vertex buffer, a few draw calls, no screen
 * pass), so addons get projectile trails, real weapon swept surfaces and procedural ribbons without writing a
 * renderer. Pure Java, no Minecraft types: the registry, the client and the tests share the same description.
 *
 * <p><b>Three kinds.</b>
 * <ul>
 * <li>{@link #motion(Point)}: history of one moving point (projectile, dash, orb, beam tip, rig anchor). The ribbon
 * faces the camera ({@link Facing#CAMERA}, default) or keeps a world orientation ({@link Facing#AXIS},
 * {@link Facing#TRANSPORT}). An optional {@link Motion} function moves the point procedurally (orbits); the engine then
 * samples it at exact sub-steps between frames.</li>
 * <li>{@link #sweep(Point, Point)}: history of two independently resolved points (sword base and tip, claw, scythe,
 * boss weapon sockets). Consecutive pairs form the real surface swept by the weapon, including its rotation; it is
 * not a camera-facing slash texture.</li>
 * <li>{@link #path(Point, Path)} and {@link #through(Point...)}: procedural ribbons evaluated every frame from a
 * function or from control points (arcs, helices, orbiting bands, curved slashes), with no entity travelling along
 * them and no history.</li>
 * </ul>
 *
 * <p><b>Coordinate spaces.</b> Motion and sweep history is stored in <em>world space</em>: a moving entity never drags
 * its old trail along. Points resolve exactly like {@link Beam} ends ({@link Point#center}, {@link Point#facing},
 * {@link Point#world}, anchor, caster, {@link Point#socket rig sockets}). Procedural paths and {@link Motion}
 * offsets are in the <em>instance frame</em> (x left, y up, z forward, blocks, relative to the origin point): they
 * turn with the instance's {@link Placement} orientation and are evaluated every frame.
 *
 * <p><b>Trail age.</b> Every point of a trail has a normalized age 0..1: for history kinds {@code (now - sampleTime) /
 * lifetime} (0 at the live head, 1 where the tail disappears); for paths the position inside the visible span (0 at
 * {@link Param#HEAD}, 1 at {@code HEAD - LENGTH}). Width, alpha and the color gradient are functions of this age
 * ({@link Curve}). Time is the game clock with the partial tick, so lifetime and decay are frame-rate independent.
 *
 * <p><b>Life cycle.</b> Emission follows the effect's {@link Timeline}: {@link Builder#emitPhase} and the
 * {@link Param#EMIT} track enable sampling; when emission stops the history stays and decays by age. When the
 * instance ends naturally (or after {@link Effects.Handle#release}), the remaining history still fades out over its
 * lifetime. {@link Effects.Handle#stop} cuts: the history is cleared at once ({@link StopMode#CLEAR}, default) or
 * left to fade ({@link StopMode#FADE}). {@link Builder#clearAt} clears at a timeline marker. Teleports, anchor loss,
 * respawns and dimension changes break the ribbon instead of stretching it between unrelated positions.
 *
 * <p><b>Visual only and client side.</b> Trails never touch gameplay: hit detection and damage stay in the addon's
 * server cues. Sockets use the pose captured on this client ({@code AnchorCapture}); without a capture they use the
 * static rig definition, as beams do. No packet carries trail vertices: each client rebuilds history from the
 * synchronized instance and the movement it observes (a late joiner starts from the moment it sees the entity).
 *
 * <pre>{@code
 * Effects.trails(ID, Trail.motion(Point.anchor(0, .2, 0)).width(.35f).lifetime(12)
 *     .gradient(0xffffffff, 0xff55aaff, 0x003366ff).blend(Trail.Blend.ADDITIVE).build());
 * }</pre>
 */
public final class Trail {
    /** Trails per effect. */
    public static final int MAX_PER_EFFECT = 16;
    /** Most stored samples per trail (history capacity). */
    public static final int MAX_SAMPLES = 256;
    /** Longest lifetime of a sample, ticks (10 s). */
    public static final int MAX_LIFETIME = 200;
    /** Widest ribbon, blocks. */
    public static final float MAX_WIDTH = 32f;
    /** Most color stops of a gradient or color ramp. */
    public static final int MAX_STOPS = 8;
    /** Most control points of {@link #through}. */
    public static final int MAX_POINTS = 16;
    /** Most segments a procedural ribbon is evaluated with. */
    public static final int MAX_SEGMENTS = 128;
    /** Most frames of a vertical sprite sheet. */
    public static final int MAX_FRAMES = 64;
    /** Brightest intensity multiplier. */
    public static final float MAX_INTENSITY = 8f;

    private static final Pattern NAME = Pattern.compile("[a-z0-9_]{1,64}");
    private static final Pattern LOCATION = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+\\.png");

    /** What the ribbon is made of. */
    public enum Kind {
        /** History of one point. */
        MOTION,
        /** History of two points (a swept surface). */
        SWEEP,
        /** Procedural path evaluated every frame. */
        PATH
    }

    /** How a single-line ribbon (motion or path) chooses its width direction. Ignored by {@link Kind#SWEEP}. */
    public enum Facing {
        /**
         * Faces the camera (default): width across the trail and the view. Stable when the trail points at the
         * camera (the previous direction is carried over instead of flipping).
         */
        CAMERA,
        /** Width along {@code tangent × axis} ({@link Builder#axis}, up by default: a horizontal band). */
        AXIS,
        /**
         * Rotation-minimizing frame seeded by the axis and carried along the trail: never twists and never flips,
         * also when the motion becomes parallel to the axis. Stored with each sample, so it does not swim.
         */
        TRANSPORT
    }

    /** Composition of the ribbon over the scene. The framebuffer is not HDR: bright colors saturate at white. */
    public enum Blend {
        /** Straight alpha (ink, smoke, dark slashes). */
        ALPHA,
        /** Adds light (energy, fire, electricity); order independent. Default. */
        ADDITIVE,
        /**
         * Premultiplied alpha: the texture's RGB is already multiplied by its alpha, so one texture can both cover
         * (alpha 1, dark) and glow (alpha 0, bright).
         */
        PREMULTIPLIED
    }

    /** How the texture's U axis (along the trail) is mapped. V always goes across the width (0 left, 1 right). */
    public enum Mapping {
        /** The texture is stretched once from the head (U 0) to the tail (U 1). Default. */
        STRETCH,
        /** Repeats every {@code width / uScale} blocks, anchored to the world: the pattern stays where emitted. */
        REPEAT,
        /** Repeats like {@link #REPEAT}, anchored to the head: the pattern travels with the emitter. */
        REPEAT_FROM_HEAD
    }

    /**
     * (0.16.5) Cross-section of a motion or path ribbon: extra ribbons turned about the trail's direction so it keeps a
     * body from every angle (a camera-facing ribbon seen along its length, or an axis band seen edge-on, otherwise
     * collapses to a line). Each extra ribbon costs as many segments as the main one. Ignored by sweeps.
     */
    public enum CrossSection {
        /** One ribbon (default). */
        FLAT,
        /** Two ribbons at 90 degrees. */
        CROSS,
        /** Three ribbons at 60 degrees. */
        TRIPLE
    }

    /** What {@link Effects.Handle#stop} (a cut) does to the remaining history. */
    public enum StopMode {
        /** Cleared at once (default). */
        CLEAR,
        /** Kept, and fades out over its lifetime. */
        FADE
    }

    /** Parameters that can come from a timeline track ({@link Builder#track}), clamped to their range. */
    public enum Param {
        /** Width multiplier, 0..8 (1 = the configured width; for sweeps the span about the pivot). */
        WIDTH(0, 8),
        /** Opacity multiplier, 0..1. */
        ALPHA(0, 1),
        /** Brightness multiplier, 0..{@value #MAX_INTENSITY}. */
        INTENSITY(0, MAX_INTENSITY),
        /** Position along the {@link Builder#colorRamp color ramp} that tints the whole trail, 0..1. */
        COLOR(0, 1),
        /** Paths: head of the visible span along the path, 0..2 (start 0, end 1; above 1 the tail runs out). */
        HEAD(0, 2),
        /** Paths: length of the visible span, 0..1. */
        LENGTH(0, 1),
        /** Texture U offset (the scroll is added to it). */
        U_OFFSET(-10000, 10000),
        /** Sprite sheet frame (index, wrapped). */
        FRAME(0, MAX_FRAMES),
        /** Motion: head offset, instance frame, blocks. */
        OFFSET_X(-256, 256),
        /** Motion: head offset, instance frame, blocks. */
        OFFSET_Y(-256, 256),
        /** Motion: head offset, instance frame, blocks. */
        OFFSET_Z(-256, 256),
        /** Weight multiplier of the whole trail, 0..1. */
        WEIGHT(0, 1),
        /** Emission switch: above 0.5 the trail samples, otherwise it only decays. */
        EMIT(0, 1);

        /** Range of the parameter. */
        public final float min, max;
        Param(float min, float max) { this.min = min; this.max = max; }
        /** The value clamped to the range (NaN becomes the lowest valid value). */
        public float clamp(float value) {
            return Float.isNaN(value) ? Math.clamp(0, min, max) : Math.clamp(value, min, max);
        }
    }

    /**
     * Procedural head offset of a {@link #motion} trail at an instance time, in the instance frame (x left, y up, z
     * forward, blocks). Write the offset into {@code out[0..2]}; called on the render thread, several times per
     * frame, so keep it pure and allocation free. Example (orbit of radius 2, one turn per 40 ticks):
     * {@code (t, out) -> { double a = t.localAge() * Math.TAU / 40; out[0] = 2 * Math.cos(a); out[2] = 2 * Math.sin(a); }}
     */
    @FunctionalInterface
    public interface Motion {
        /** Writes the head offset at {@code time} into {@code out[0..2]}. */
        void offset(Timeline.Sampler time, double[] out);
    }

    /**
     * Procedural ribbon path: the point at curve parameter {@code s} (0 = start, 1 = end) at an instance time, in the
     * instance frame (x left, y up, z forward, blocks, relative to the origin). Write it into {@code out[0..2]}; pure,
     * render thread, allocation free. Ready-made paths: {@link Paths}.
     */
    @FunctionalInterface
    public interface Path {
        /** Writes the point at {@code s} (0..1) and {@code time} into {@code out[0..2]}. */
        void point(double s, Timeline.Sampler time, double[] out);
    }

    /**
     * Function of the normalized trail age (0 head .. 1 tail) or of any 0..1 parameter: evenly spaced values with
     * linear or smooth interpolation. Immutable.
     */
    public static final class Curve {
        private final float[] values;
        private final boolean smooth;
        private final float rampHead, rampTail;
        private final boolean ramp;

        private Curve(float[] values, boolean smooth) {
            this.values = values; this.smooth = smooth; ramp = false; rampHead = rampTail = 0;
        }

        private Curve(float head, float tail) {
            values = new float[] {1}; smooth = false; ramp = true; rampHead = head; rampTail = tail;
        }

        /** The same value everywhere. */
        public static Curve constant(float value) { return new Curve(new float[] {finite(value)}, false); }

        /** Straight line from {@code head} (age 0) to {@code tail} (age 1). */
        public static Curve linear(float head, float tail) { return new Curve(new float[] {finite(head), finite(tail)}, false); }

        /** Smoothstep from {@code head} to {@code tail}. */
        public static Curve smooth(float head, float tail) { return new Curve(new float[] {finite(head), finite(tail)}, true); }

        /** 2..16 evenly spaced values, linear in between ({@code points(0, 1, 1, 0)}: grows, holds, shrinks). */
        public static Curve points(float... values) { return new Curve(check(values), false); }

        /** Like {@link #points} with smoothstep between neighbouring values. */
        public static Curve smoothPoints(float... values) { return new Curve(check(values), true); }

        /**
         * 1 in the middle, ramping from 0 over the first {@code head} fraction and back to 0 over the last
         * {@code tail} fraction (each 0..1, together at most 1). {@code taper(0, 1)}: a classic tapering tail.
         */
        public static Curve taper(float head, float tail) {
            if (!(head >= 0 && tail >= 0 && head + tail <= 1.0001f))
                throw new IllegalArgumentException("Taper fractions must be >= 0 and add up to at most 1");
            return new Curve(head, tail);
        }

        /** Value at {@code t} (clamped to 0..1). */
        public float at(float t) {
            float x = Float.isNaN(t) ? 0 : Math.clamp(t, 0f, 1f);
            if (ramp) {
                float v = 1;
                if (rampHead > 0 && x < rampHead) v = Math.min(v, x / rampHead);
                if (rampTail > 0 && x > 1 - rampTail) v = Math.min(v, (1 - x) / rampTail);
                return v;
            }
            if (values.length == 1) return values[0];
            float f = x * (values.length - 1);
            int i = Math.min((int) f, values.length - 2);
            float k = f - i;
            if (smooth) k = k * k * (3 - 2 * k);
            return values[i] + (values[i + 1] - values[i]) * k;
        }

        /** Largest value of the curve (used for bounds). */
        public float max() {
            float m = Float.NEGATIVE_INFINITY;
            for (float v : values) m = Math.max(m, v);
            return m;
        }

        private static float[] check(float[] values) {
            Objects.requireNonNull(values, "values");
            if (values.length < 2 || values.length > 16) throw new IllegalArgumentException("A curve takes 2..16 values");
            float[] copy = values.clone();
            for (float v : copy) finite(v);
            return copy;
        }

        private static float finite(float v) {
            if (!Float.isFinite(v)) throw new IllegalArgumentException("Curve values must be finite");
            return v;
        }
    }

    /** Ready-made {@link Path paths} (instance frame: x left, y up, z forward). */
    public static final class Paths {
        private Paths() {}

        /** Straight line of {@code length} blocks forward (+z). */
        public static Path line(double length) {
            positive("length", length);
            return (s, t, out) -> { out[0] = 0; out[1] = 0; out[2] = s * length; };
        }

        /**
         * Horizontal circular arc of {@code radius} blocks and {@code degrees} (up to 720), centered on the origin,
         * starting at {@code startDegrees} (0 = forward, 90 = left) and turning counter-clockwise seen from above.
         */
        public static Path arc(double radius, double startDegrees, double degrees) {
            positive("radius", radius);
            if (!(Math.abs(degrees) > 0 && Math.abs(degrees) <= 720) || !Double.isFinite(startDegrees))
                throw new IllegalArgumentException("Arc degrees must be within (0, 720]");
            double a0 = Math.toRadians(startDegrees), span = Math.toRadians(degrees);
            return (s, t, out) -> {
                double a = a0 + span * s;
                out[0] = radius * Math.sin(a); out[1] = 0; out[2] = radius * Math.cos(a);
            };
        }

        /** Full horizontal circle (an orbit band), rotating {@code turnsPerSecond} turns per second (may be 0 or negative). */
        public static Path circle(double radius, double turnsPerSecond) {
            positive("radius", radius);
            if (!Double.isFinite(turnsPerSecond)) throw new IllegalArgumentException("Turns per second must be finite");
            return (s, t, out) -> {
                double a = (s + turnsPerSecond * t.localAge() / 20.0) * Math.TAU;
                out[0] = radius * Math.sin(a); out[1] = 0; out[2] = radius * Math.cos(a);
            };
        }

        /**
         * Vertical helix around the origin: {@code turns} turns of {@code radius} blocks rising {@code height}
         * blocks, spinning {@code turnsPerSecond} turns per second.
         */
        public static Path helix(double radius, double height, double turns, double turnsPerSecond) {
            positive("radius", radius);
            if (!Double.isFinite(height) || !(turns > 0 && turns <= 64) || !Double.isFinite(turnsPerSecond))
                throw new IllegalArgumentException("Helix height must be finite and turns within (0, 64]");
            return (s, t, out) -> {
                double a = (s * turns + turnsPerSecond * t.localAge() / 20.0) * Math.TAU;
                out[0] = radius * Math.sin(a); out[1] = s * height; out[2] = radius * Math.cos(a);
            };
        }

        /**
         * Line of {@code length} blocks forward with a vertical sine wave of {@code amplitude} blocks and
         * {@code waves} periods, travelling at {@code speed} periods per second.
         */
        public static Path wave(double length, double amplitude, double waves, double speed) {
            positive("length", length);
            if (!Double.isFinite(amplitude) || !(waves >= 0 && waves <= 64) || !Double.isFinite(speed))
                throw new IllegalArgumentException("Wave amplitude and speed must be finite, waves within 0..64");
            return (s, t, out) -> {
                out[0] = 0; out[2] = s * length;
                out[1] = amplitude * Math.sin((s * waves - speed * t.localAge() / 20.0) * Math.TAU);
            };
        }

        private static void positive(String what, double v) {
            if (!(v > 0 && v <= 512)) throw new IllegalArgumentException(what + " must be within (0, 512]");
        }
    }

    private final Kind kind;
    private final Point head, tip;
    private final Point[] points;
    private final Path path;
    private final Motion motion, tipMotion;
    private final float width, pivot, minDistance, interval, angle, breakDistance, breakSpeed, intensity, softness,
        uScale, vScale, uOffset, vOffset, uScroll, fps, spanHead, spanLength;
    private final int lifetime, maxSamples, smoothing, segments, frames;
    private final Curve widthCurve, alphaCurve;
    private final int[] gradient, ramp;
    private final int edgeA, edgeB;
    private final double axisX, axisY, axisZ;
    private final Facing facing;
    private final Blend blend;
    private final Mapping mapping;
    private final StopMode stopMode;
    private final String texture;
    private final boolean pixelated, throughWalls;
    private final Light.Priority priority;
    private final Map<Param, String> tracks;
    private final String emitPhase, weightPhase, clearMarker;
    private final Emission emission;
    private final CrossSection crossSection;
    private final int strands;
    private final float strandSpread, strandWavelength, strandSpeed, strandWidth, headCap, tailCap;

    private Trail(Builder b) {
        kind = b.kind; head = b.head; tip = b.tip; points = b.points; path = b.path; motion = b.motion; tipMotion = b.tipMotion;
        width = b.width; pivot = b.pivot; minDistance = b.minDistance; interval = b.interval; angle = b.angle;
        breakDistance = b.breakDistance; breakSpeed = b.breakSpeed; intensity = b.intensity; softness = b.softness;
        uScale = b.uScale; vScale = b.vScale; uOffset = b.uOffset; vOffset = b.vOffset; uScroll = b.uScroll; fps = b.fps;
        spanHead = b.spanHead; spanLength = b.spanLength;
        lifetime = b.lifetime; maxSamples = b.maxSamples; smoothing = b.smoothing; segments = b.segments; frames = b.frames;
        widthCurve = b.widthCurve; alphaCurve = b.alphaCurve; gradient = b.gradient; ramp = b.ramp;
        edgeA = b.edgeA; edgeB = b.edgeB; axisX = b.axisX; axisY = b.axisY; axisZ = b.axisZ;
        facing = b.facing; blend = b.blend; mapping = b.mapping; stopMode = b.stopMode; texture = b.texture;
        pixelated = b.pixelated; throughWalls = b.throughWalls; priority = b.priority;
        tracks = Collections.unmodifiableMap(new EnumMap<>(b.tracks));
        emitPhase = b.emitPhase; weightPhase = b.weightPhase; clearMarker = b.clearMarker;
        emission = b.emission;
        crossSection = b.crossSection; strands = b.strands; strandSpread = b.strandSpread;
        strandWavelength = b.strandWavelength; strandSpeed = b.strandSpeed; strandWidth = b.strandWidth;
        headCap = b.headCap; tailCap = b.tailCap;
    }

    /** Motion trail: the history of one point (projectile, dash, orb, moving anchor). */
    public static Builder motion(Point head) { return new Builder(Kind.MOTION, Objects.requireNonNull(head, "head"), null); }

    /**
     * Swept weapon trail: the history of two points resolved independently every frame ({@code base} and {@code tip},
     * for example {@code Point.socket("blade_base", 0, 0, 0)} and {@code Point.socket("blade_tip", 0, 0, 0)}).
     */
    public static Builder sweep(Point base, Point tip) {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(tip, "tip");
        if (base.equals(tip)) throw new IllegalArgumentException("Sweep points must be different: " + base);
        return new Builder(Kind.SWEEP, base, tip);
    }

    /**
     * Procedural blade: a sweep whose base and tip are {@code origin + base(t)} and {@code origin + tip(t)} (instance
     * frame), evaluated at exact sub-steps and in sync with the timeline (the functions may read its tracks). For
     * weapon arcs of spells and bosses without a rig; with a rig, use {@link #sweep} with two sockets.
     */
    public static Builder blade(Point origin, Motion base, Motion tip) {
        Builder b = new Builder(Kind.SWEEP, Objects.requireNonNull(origin, "origin"), origin);
        b.motion = Objects.requireNonNull(base, "base");
        b.tipMotion = Objects.requireNonNull(tip, "tip");
        return b;
    }

    /** Procedural ribbon along {@code path} (instance frame) from {@code origin}. */
    public static Builder path(Point origin, Path path) {
        Builder b = new Builder(Kind.PATH, Objects.requireNonNull(origin, "origin"), null);
        b.path = Objects.requireNonNull(path, "path");
        return b;
    }

    /**
     * Procedural ribbon through 2..{@value #MAX_POINTS} control points (each resolved like a beam end, so they may
     * follow entities or sockets), smoothed with a centripetal Catmull-Rom curve.
     */
    public static Builder through(Point... points) {
        Objects.requireNonNull(points, "points");
        if (points.length < 2 || points.length > MAX_POINTS)
            throw new IllegalArgumentException("A ribbon through points takes 2.." + MAX_POINTS + " points");
        for (Point p : points) Objects.requireNonNull(p, "point");
        Builder b = new Builder(Kind.PATH, points[0], null);
        b.points = points.clone();
        return b;
    }

    /** Kind of trail. */
    public Kind kind() { return kind; }
    /** Motion head, sweep base, or path origin. */
    public Point head() { return head; }
    /** Sweep tip (null for other kinds). */
    public Point tip() { return tip; }
    /** Control points of {@link #through} (a copy), or an empty array. */
    public Point[] points() { return points == null ? new Point[0] : points.clone(); }
    /** Number of control points of {@link #through} (0 otherwise). */
    public int pointCount() { return points == null ? 0 : points.length; }
    /** Control point {@code i} of {@link #through}. */
    public Point point(int i) { return points[i]; }
    /** Procedural path (null unless made with {@link #path}). */
    public Path path() { return path; }
    /** Procedural motion of the head (motion) or of the base (sweep); null when none. */
    public Motion motionFunction() { return motion; }
    /** Procedural motion of the sweep tip (null when none). */
    public Motion tipMotionFunction() { return tipMotion; }
    /** Ribbon width, blocks (motion and path; sweeps take their span from the two points). */
    public float width() { return width; }
    /** Sweep: point of the span kept fixed when the width curve scales it, 0 base .. 1 tip. */
    public float pivot() { return pivot; }
    /** Sample lifetime, ticks. */
    public int lifetime() { return lifetime; }
    /** History capacity, samples. */
    public int maxSamples() { return maxSamples; }
    /** Distance that commits a new sample, blocks. */
    public float minDistance() { return minDistance; }
    /** Time-based sampling: a sample at least every {@code interval} ticks while moving (0 = distance only). */
    public float interval() { return interval; }
    /** Adaptive sampling: a direction change above this many degrees commits a sample early (0 = off). */
    public float adaptiveAngle() { return angle; }
    /** A jump longer than this (blocks) in one frame breaks the ribbon. */
    public float breakDistance() { return breakDistance; }
    /** A speed above this (blocks per tick) breaks the ribbon (teleports). */
    public float breakSpeed() { return breakSpeed; }
    /** Most subdivisions per segment on curves (0 = none); the quality profile may lower it. */
    public int smoothing() { return smoothing; }
    /** Path segments at full quality. */
    public int segments() { return segments; }
    /** Width over the normalized age. */
    public Curve widthCurve() { return widthCurve; }
    /** Alpha over the normalized age. */
    public Curve alphaCurve() { return alphaCurve; }
    /** Color gradient from head to tail (ARGB, a copy, 1..8 stops). */
    public int[] gradient() { return gradient.clone(); }
    /** Number of gradient stops. */
    public int gradientStops() { return gradient.length; }
    /** Gradient stop {@code i} (ARGB). */
    public int gradientStop(int i) { return gradient[i]; }
    /** Gradient color at a normalized age (0 head .. 1 tail), ARGB; no allocation. */
    public int gradientColor(float age) { return rampColor(gradient, age); }
    /** Color ramp read by the {@link Param#COLOR} track (a copy; empty without a ramp). */
    public int[] colorRamp() { return ramp.clone(); }
    /** Multiplier of the left edge (sweep: base side), ARGB. */
    public int edgeColorA() { return edgeA; }
    /** Multiplier of the right edge (sweep: tip side), ARGB. */
    public int edgeColorB() { return edgeB; }
    /** Facing axis, instance frame (unit vector), x. */
    public double axisX() { return axisX; }
    /** Facing axis, instance frame (unit vector), y. */
    public double axisY() { return axisY; }
    /** Facing axis, instance frame (unit vector), z. */
    public double axisZ() { return axisZ; }
    /** Width direction rule of single-line ribbons. */
    public Facing facing() { return facing; }
    /** Composition mode. */
    public Blend blend() { return blend; }
    /** Texture U mapping. */
    public Mapping mapping() { return mapping; }
    /** What a cut does to the history. */
    public StopMode stopMode() { return stopMode; }
    /** Texture {@code ns:path.png}, or null for the engine's soft default ribbon. */
    public String texture() { return texture; }
    /** True for nearest-texel sampling. */
    public boolean pixelated() { return pixelated; }
    /** True when the trail ignores depth (draws through walls). False by default. */
    public boolean throughWalls() { return throughWalls; }
    /** Brightness multiplier. */
    public float intensity() { return intensity; }
    /** Edge softness across the width, 0 (hard) .. 1 (fully soft). */
    public float softness() { return softness; }
    /** Texture U scale. */
    public float uScale() { return uScale; }
    /** Texture V scale (ignored with sprite sheets). */
    public float vScale() { return vScale; }
    /** Texture U offset. */
    public float uOffset() { return uOffset; }
    /** Texture V offset (ignored with sprite sheets). */
    public float vOffset() { return vOffset; }
    /** Texture U scroll, units per second. */
    public float uScroll() { return uScroll; }
    /** Vertical sprite sheet frames (1 = a plain texture). */
    public int frames() { return frames; }
    /** Sprite sheet frames per second (0 = only the {@link Param#FRAME} track). */
    public float fps() { return fps; }
    /** Paths: default head of the visible span. */
    public float spanHead() { return spanHead; }
    /** Paths: default length of the visible span. */
    public float spanLength() { return spanLength; }
    /** Priority under the trail budget; reuses the light priorities. NORMAL by default. */
    public Light.Priority priority() { return priority; }
    /** Track bound to a parameter, or null. */
    public String track(Param param) { return tracks.get(Objects.requireNonNull(param)); }
    /** All track bindings (read-only). */
    public Map<Param, String> tracks() { return tracks; }
    /** Phase that enables emission (null = always). */
    public String emitPhase() { return emitPhase; }
    /** Phase that weights the whole trail (null = none). */
    public String weightPhase() { return weightPhase; }
    /** Marker at which the history is cleared (null = none). */
    public String clearMarker() { return clearMarker; }
    /** True for history kinds (motion and sweep). */
    public boolean history() { return kind != Kind.PATH; }
    /**
     * (0.16.1) Emissive composition of the ribbon, or null for the 0.16.0 look and path (no halo geometry, display
     * space colors). See {@link Builder#emission}.
     */
    public Emission emission() { return emission; }
    /** (0.16.5) Cross-section of a motion or path ribbon ({@link CrossSection#FLAT} by default). */
    public CrossSection crossSection() { return crossSection; }
    /** (0.16.5) Number of secondary strands (0 by default). */
    public int strands() { return strands; }
    /** (0.16.5) Lateral swing of the strands, in half-widths of the ribbon. */
    public float strandSpread() { return strandSpread; }
    /** (0.16.5) Wavelength of the strand swing along the trail, blocks. */
    public float strandWavelength() { return strandWavelength; }
    /** (0.16.5) Travel of the strand swing, wavelengths per second. */
    public float strandSpeed() { return strandSpeed; }
    /** (0.16.5) Strand width as a fraction of the ribbon width. */
    public float strandWidth() { return strandWidth; }
    /** (0.16.5) Length of the rounded cap at the head, blocks (0 = none). */
    public float headCap() { return headCap; }
    /** (0.16.5) Length of the rounded cap at the tail, blocks (0 = none). */
    public float tailCap() { return tailCap; }
    /**
     * (0.16.5) Ribbons drawn for this trail at full quality: 1 + the cross-section's extra ribbons (not for sweeps) +
     * the strands. The segment estimate of the trail budget is multiplied by it.
     */
    public int ribbons() {
        int cross = kind == Kind.SWEEP ? 0 : crossSection.ordinal();
        return 1 + cross + strands;
    }

    /** Checks tracks, phases and the marker against the effect's timeline (called by {@link Effects#trails}). */
    public void validate(Timeline timeline) {
        if (emission != null) emission.validate(timeline);
        boolean needs = !tracks.isEmpty() || emitPhase != null || weightPhase != null || clearMarker != null;
        if (!needs) return;
        if (timeline == null)
            throw new IllegalArgumentException("Trail reads tracks, phases or a marker: register the effect's timeline first");
        tracks.forEach((param, track) -> {
            if (!timeline.hasTrack(track)) throw new IllegalArgumentException("Trail " + param + " reads unknown track: " + track);
        });
        if (emitPhase != null && !timeline.hasPhase(emitPhase))
            throw new IllegalArgumentException("Trail emission reads unknown phase: " + emitPhase);
        if (weightPhase != null && !timeline.hasPhase(weightPhase))
            throw new IllegalArgumentException("Trail weight reads unknown phase: " + weightPhase);
        if (clearMarker != null && !timeline.hasMarker(clearMarker))
            throw new IllegalArgumentException("Trail clears at unknown marker: " + clearMarker);
    }

    /**
     * Animated values of one frame.
     *
     * @param weight    weight of the whole trail, 0..1 (weight phase × {@link Param#WEIGHT})
     * @param width     width multiplier ({@link Param#WIDTH}, 1 without a track)
     * @param alpha     opacity multiplier, 0..1
     * @param intensity brightness multiplier, 0..{@value #MAX_INTENSITY}
     * @param tint      color ramp tint, ARGB (white without a ramp)
     * @param head      paths: head of the visible span, 0..2
     * @param length    paths: length of the visible span, 0..1
     * @param uOffset   texture U offset
     * @param frame     sprite sheet frame (fractional; wrapped by the renderer)
     * @param offsetX   motion: head offset x, instance frame, blocks
     * @param offsetY   motion: head offset y, instance frame, blocks
     * @param offsetZ   motion: head offset z, instance frame, blocks
     * @param emit      true when the trail samples this frame
     */
    public record State(float weight, float width, float alpha, float intensity, int tint, float head, float length,
                        float uOffset, float frame, float offsetX, float offsetY, float offsetZ, boolean emit) {
        /** True when the trail draws anything. */
        public boolean visible() { return weight > 1e-3f && alpha > 1e-3f && width > 0 && intensity > 0; }
    }

    /** Samples the animated values at the sampler's time. */
    public State sample(Timeline.Sampler timeline) {
        Objects.requireNonNull(timeline, "timeline");
        float weight = 1;
        if (weightPhase != null) weight *= timeline.weight(weightPhase);
        weight *= value(Param.WEIGHT, 1, timeline);
        boolean emit = (emitPhase == null || timeline.weight(emitPhase) > 1e-3f)
            && (!tracks.containsKey(Param.EMIT) || value(Param.EMIT, 1, timeline) > .5f);
        int tint = 0xffffffff;
        if (ramp.length > 0) tint = rampColor(ramp, tracks.containsKey(Param.COLOR) ? value(Param.COLOR, 0, timeline) : 0);
        float frame = tracks.containsKey(Param.FRAME) ? value(Param.FRAME, 0, timeline)
            : (float) (fps * timeline.localAge() / 20.0);
        return new State(Math.clamp(weight, 0f, 1f), value(Param.WIDTH, 1, timeline), value(Param.ALPHA, 1, timeline),
            value(Param.INTENSITY, intensity, timeline), tint, value(Param.HEAD, spanHead, timeline),
            value(Param.LENGTH, spanLength, timeline), value(Param.U_OFFSET, uOffset, timeline), frame,
            value(Param.OFFSET_X, 0, timeline), value(Param.OFFSET_Y, 0, timeline), value(Param.OFFSET_Z, 0, timeline), emit);
    }

    /** Color of a ramp of ARGB stops at {@code t} (0..1), interpolated per channel. */
    public static int rampColor(int[] stops, float t) {
        if (stops.length == 1) return stops[0];
        float x = Float.isNaN(t) ? 0 : Math.clamp(t, 0f, 1f) * (stops.length - 1);
        int i = Math.min((int) x, stops.length - 2);
        float k = x - i;
        int a = stops[i], b = stops[i + 1], out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            float ca = (a >>> shift) & 255, cb = (b >>> shift) & 255;
            out |= (Math.round(ca + (cb - ca) * k) & 255) << shift;
        }
        return out;
    }

    private float value(Param param, float constant, Timeline.Sampler timeline) {
        String track = tracks.get(param);
        return track == null ? constant : param.clamp(timeline.value(track));
    }

    /** Readable form, such as {@code Trail[MOTION, ANCHOR(0.0, 0.2, 0.0), 10 ticks]}. */
    @Override public String toString() {
        return "Trail[" + kind + ", " + head + (tip != null ? " -> " + tip : "") + ", " + lifetime + " ticks]";
    }

    /** Builder; every setter validates its range and throws {@link IllegalArgumentException} with the reason. */
    public static final class Builder {
        private final Kind kind;
        private final Point head, tip;
        private Point[] points;
        private Path path;
        private Motion motion, tipMotion;
        private float width = .5f, pivot = .5f, minDistance = .12f, interval = 1, angle = 6, breakDistance = 12,
            breakSpeed = 16, intensity = 1, softness = .35f, uScale = 1, vScale = 1, uOffset, vOffset, uScroll, fps,
            spanHead = 1, spanLength = 1;
        private int lifetime = 10, maxSamples = 64, smoothing = 3, segments = 48, frames = 1;
        private Curve widthCurve = Curve.constant(1), alphaCurve = Curve.linear(1, 0);
        private int[] gradient = {0xffffffff}, ramp = new int[0];
        private int edgeA = 0xffffffff, edgeB = 0xffffffff;
        private double axisX, axisY = 1, axisZ;
        private Facing facing = Facing.CAMERA;
        private Blend blend = Blend.ADDITIVE;
        private Mapping mapping = Mapping.STRETCH;
        private StopMode stopMode = StopMode.CLEAR;
        private String texture;
        private boolean pixelated, throughWalls;
        private Light.Priority priority = Light.Priority.NORMAL;
        private final Map<Param, String> tracks = new EnumMap<>(Param.class);
        private String emitPhase, weightPhase, clearMarker;
        private Emission emission;
        private CrossSection crossSection = CrossSection.FLAT;
        private int strands;
        private float strandSpread = .6f, strandWavelength = 3, strandSpeed = .5f, strandWidth = .25f, headCap, tailCap;

        private Builder(Kind kind, Point head, Point tip) {
            this.kind = kind; this.head = head; this.tip = tip;
            if (kind == Kind.SWEEP) { alphaCurve = Curve.linear(1, 0); softness = .15f; }
        }

        /** Ribbon width in blocks, (0, {@value #MAX_WIDTH}]. Not for sweeps (their span is the two points). */
        public Builder width(float blocks) {
            if (kind == Kind.SWEEP)
                throw new IllegalArgumentException("A sweep takes its width from its two points; use widthCurve to scale the span");
            width = range("width", blocks, 1e-3f, MAX_WIDTH);
            return this;
        }
        /** Width multiplier over the normalized age (default constant 1). */
        public Builder widthCurve(Curve curve) { widthCurve = Objects.requireNonNull(curve, "curve"); return this; }
        /** Shorthand for {@code widthCurve(Curve.taper(head, tail))}. */
        public Builder taper(float head, float tail) { return widthCurve(Curve.taper(head, tail)); }
        /** Sweep: point of the span kept fixed when the width scales it, 0 (base) .. 1 (tip). Default 0.5. */
        public Builder pivot(float fraction) { pivot = range("pivot", fraction, 0, 1); return this; }
        /** Lifetime of a sample, ticks 1..{@value #MAX_LIFETIME} (default 10). */
        public Builder lifetime(int ticks) {
            if (ticks < 1 || ticks > MAX_LIFETIME) throw new IllegalArgumentException("Lifetime must be within 1.." + MAX_LIFETIME + " ticks");
            lifetime = ticks;
            return this;
        }
        /** History capacity, 4..{@value #MAX_SAMPLES} samples (default 64): the oldest go first when full. */
        public Builder maxSamples(int count) {
            if (count < 4 || count > MAX_SAMPLES) throw new IllegalArgumentException("Max samples must be within 4.." + MAX_SAMPLES);
            maxSamples = count;
            return this;
        }
        /**
         * Sampling rules: a sample when the point moved {@code minDistance} blocks (0.01..8, default 0.12), and at
         * least every {@code interval} ticks while it moves (0..20, 0 = distance only, default 1).
         */
        public Builder sampling(float minDistance, float interval) {
            this.minDistance = range("min distance", minDistance, .01f, 8);
            this.interval = range("interval", interval, 0, 20);
            return this;
        }
        /** Adaptive sampling: a turn above {@code degrees} (0..90, 0 = off, default 6) commits a sample early. */
        public Builder adaptive(float degrees) { angle = range("adaptive angle", degrees, 0, 90); return this; }
        /**
         * Discontinuity rules: a jump above {@code distance} blocks in one frame (0.5..256, default 12) or a speed
         * above {@code speed} blocks per tick (1..64, default 16) starts a new ribbon instead of joining the two.
         */
        public Builder breakOn(float distance, float speed) {
            breakDistance = range("break distance", distance, .5f, 256);
            breakSpeed = range("break speed", speed, 1, 64);
            return this;
        }
        /** Most Catmull-Rom subdivisions per segment on curves, 0..4 (default 3); straight parts get none. */
        public Builder smoothing(int subdivisions) {
            if (subdivisions < 0 || subdivisions > 4) throw new IllegalArgumentException("Smoothing must be within 0..4");
            smoothing = subdivisions;
            return this;
        }
        /** Paths: segments at full quality, 2..{@value #MAX_SEGMENTS} (default 48). */
        public Builder segments(int count) {
            if (kind != Kind.PATH) throw new IllegalArgumentException("Segments apply to procedural paths");
            if (count < 2 || count > MAX_SEGMENTS) throw new IllegalArgumentException("Segments must be within 2.." + MAX_SEGMENTS);
            segments = count;
            return this;
        }
        /** Paths: visible span, head 0..2 and length 0..1 (default 1 and 1: the whole path). */
        public Builder span(float head, float length) {
            if (kind != Kind.PATH) throw new IllegalArgumentException("The span applies to procedural paths");
            spanHead = range("span head", head, 0, 2);
            spanLength = range("span length", length, 0, 1);
            return this;
        }
        /**
         * Procedural offset (instance frame) of the motion head, or of the sweep base, sampled at exact sub-steps
         * between frames (orbits, dashes, procedural blades in sync with the timeline).
         */
        public Builder motion(Motion function) {
            if (kind == Kind.PATH) throw new IllegalArgumentException("A motion function applies to motion and sweep trails");
            motion = Objects.requireNonNull(function, "function");
            return this;
        }
        /**
         * Sweep: procedural offset (instance frame) of the tip, sampled with the base at the same sub-steps. With
         * {@link #motion} it describes a procedural blade without any rig: {@code base + motion(t)} to
         * {@code tip + tipMotion(t)}.
         */
        public Builder tipMotion(Motion function) {
            if (kind != Kind.SWEEP) throw new IllegalArgumentException("A tip motion applies to sweep trails");
            tipMotion = Objects.requireNonNull(function, "function");
            return this;
        }
        /** Width direction of single-line ribbons (default CAMERA). */
        public Builder facing(Facing value) {
            if (kind == Kind.SWEEP) throw new IllegalArgumentException("A sweep is oriented by its two points");
            facing = Objects.requireNonNull(value, "facing");
            return this;
        }
        /** Axis for AXIS and TRANSPORT, instance frame (normalized; default up). */
        public Builder axis(double x, double y, double z) {
            double l = Math.sqrt(x * x + y * y + z * z);
            if (!(l > 1e-6) || !Double.isFinite(l)) throw new IllegalArgumentException("Axis must be a finite, non-zero vector");
            axisX = x / l; axisY = y / l; axisZ = z / l;
            return this;
        }
        /** One color for the whole trail (ARGB). */
        public Builder color(int argb) { gradient = new int[] {argb}; return this; }
        /** Gradient from head to tail, 1..8 ARGB stops evenly spaced over the normalized age. */
        public Builder gradient(int... argb) { gradient = stops("gradient", argb); return this; }
        /** Multipliers of the two edges (ARGB): left/right, or base/tip for sweeps. White by default. */
        public Builder edgeColors(int a, int b) { edgeA = a; edgeB = b; return this; }
        /** Color ramp (2..8 ARGB stops) tinting the whole trail, read by the {@link Param#COLOR} track. */
        public Builder colorRamp(int... argb) {
            ramp = stops("color ramp", argb);
            if (ramp.length < 2) throw new IllegalArgumentException("A color ramp takes 2.." + MAX_STOPS + " stops");
            return this;
        }
        /** Alpha over the normalized age (default linear 1 → 0). */
        public Builder alpha(Curve curve) { alphaCurve = Objects.requireNonNull(curve, "curve"); return this; }
        /** Alpha rises over the first {@code in} and falls over the last {@code out} fraction of the age (0..1 each). */
        public Builder fade(float in, float out) { return alpha(Curve.taper(in, out)); }
        /** Brightness multiplier 0..{@value #MAX_INTENSITY} (default 1); above 1 an additive trail saturates to white. */
        public Builder intensity(float value) { intensity = range("intensity", value, 0, MAX_INTENSITY); return this; }
        /** Edge softness across the width, 0..1 (default 0.35, sweeps 0.15). */
        public Builder softness(float value) { softness = range("softness", value, 0, 1); return this; }
        /**
         * Texture {@code ns:path.png} from any resource pack (usually {@code assets/<ns>/textures/trails/}). One PNG
         * serves every quality profile. A missing PNG falls back to the engine's soft ribbon and is logged once.
         */
        public Builder texture(String location) {
            if (location == null || !LOCATION.matcher(location).matches())
                throw new IllegalArgumentException("Trail texture must be ns:path.png (lower case): " + location);
            texture = location;
            return this;
        }
        /** Texture U mapping (default STRETCH). */
        public Builder mapping(Mapping value) { mapping = Objects.requireNonNull(value, "mapping"); return this; }
        /** Texture scale, U along and V across (each 0.01..256). */
        public Builder uvScale(float u, float v) {
            uScale = range("u scale", u, .01f, 256);
            vScale = range("v scale", v, .01f, 256);
            return this;
        }
        /** Texture offset in texture units. */
        public Builder uvOffset(float u, float v) {
            uOffset = range("u offset", u, -10000, 10000);
            vOffset = range("v offset", v, -10000, 10000);
            return this;
        }
        /** Texture U scroll, texture units per second (-64..64). */
        public Builder uvScroll(float perSecond) { uScroll = range("u scroll", perSecond, -64, 64); return this; }
        /**
         * Vertical sprite sheet: {@code count} frames stacked top to bottom (1..{@value #MAX_FRAMES}), played at
         * {@code fps} frames per second (0..60; 0 = only the {@link Param#FRAME} track). Repeat mapping still works.
         */
        public Builder frames(int count, float fps) {
            if (count < 1 || count > MAX_FRAMES) throw new IllegalArgumentException("Frames must be within 1.." + MAX_FRAMES);
            frames = count;
            this.fps = range("fps", fps, 0, 60);
            return this;
        }
        /** Nearest-texel sampling (pixel art) instead of smooth filtering. */
        public Builder pixelated() { pixelated = true; return this; }
        /** Composition (default ADDITIVE). */
        public Builder blend(Blend value) { blend = Objects.requireNonNull(value, "blend"); return this; }
        /** Draws through walls (ignores depth). Opt-in only: by default trails respect world occlusion. */
        public Builder throughWalls() { throughWalls = true; return this; }
        /** Priority under the trail budget (default NORMAL; NORMAL of a HERO effect counts as IMPORTANT). */
        public Builder priority(Light.Priority value) { priority = Objects.requireNonNull(value, "priority"); return this; }
        /** What {@link Effects.Handle#stop} does to the history (default CLEAR). */
        public Builder onStop(StopMode value) { stopMode = Objects.requireNonNull(value, "stop mode"); return this; }
        /** Binds a parameter to a timeline track. */
        public Builder track(Param param, String track) {
            Objects.requireNonNull(param, "param");
            checkName(track, "track");
            if (tracks.putIfAbsent(param, track) != null)
                throw new IllegalArgumentException("Parameter already bound to a track: " + param);
            return this;
        }
        /** Emits only while this phase has weight (history kinds); outside it the trail only decays. */
        public Builder emitPhase(String phase) {
            checkName(phase, "phase");
            if (emitPhase != null) throw new IllegalArgumentException("Emit phase already defined");
            emitPhase = phase;
            return this;
        }
        /** Multiplies the whole trail's opacity by this phase's weight. */
        public Builder weightPhase(String phase) {
            checkName(phase, "phase");
            if (weightPhase != null) throw new IllegalArgumentException("Weight phase already defined");
            weightPhase = phase;
            return this;
        }
        /** Clears the history at once when the instance's local age reaches this marker. */
        public Builder clearAt(String marker) {
            checkName(marker, "marker");
            clearMarker = marker;
            return this;
        }

        /**
         * (0.16.1) Emissive composition: a transverse profile (core, colored body, inner and outer halo) and its
         * evolution along the trail, computed in linear light with a hue-preserving tone, an optional texture mask
         * and an optional selective bloom. The trail's gradient, edge colors and color ramp stay the body color; its
         * alpha curve stays the opacity, the emission's {@link Emission.Builder#along} curve is the independent
         * head-to-tail decay; {@link #intensity} keeps its 0.16.0 meaning (display brightness) and scales everything.
         * An outer halo ({@code spread > 0}) widens the drawn ribbon by {@code 1 + spread} around the same center
         * line, and a sweep past its tip only (one quad per segment, as before; bounds and culling include it); the
         * body, its texture and a sweep's real surface keep their exact place. With {@link Blend#ALPHA} or {@link Blend#PREMULTIPLIED} the body still
         * covers (ink, smoke, dark energy) and the core and halo add light on top; {@link Emission#body()} is then
         * ignored. Null (default) keeps the 0.16.0 path unchanged.
         */
        public Builder emission(Emission value) { emission = Objects.requireNonNull(value, "emission"); return this; }

        /** Builds the trail. */
        public Trail build() { return new Trail(this); }

        /**
         * (0.16.5) Cross-section of a motion or path ribbon ({@link CrossSection#CROSS}, {@link CrossSection#TRIPLE}):
         * extra ribbons turned about the direction of travel, so a projectile or energy streak keeps its body when
         * seen along its length. Sweeps ignore it. LOW and the budget's simplified levels draw the main ribbon only.
         */
        public Builder crossSection(CrossSection value) {
            crossSection = Objects.requireNonNull(value, "cross section");
            return this;
        }

        /**
         * (0.16.5) Secondary strands (filaments) inside the ribbon: {@code count} 0..4 thinner ribbons whose centers
         * swing across it, {@code spread} 0..2 half-widths, with {@code wavelength} 0.1..64 blocks along the trail,
         * travelling {@code speed} -8..8 wavelengths per second (strands of a sweep run across the swept span). Each
         * strand costs as many segments as the main ribbon; LOW draws none, BALANCED at most 2.
         */
        public Builder strands(int count, float spread, float wavelength, float speed) {
            if (count < 0 || count > 4) throw new IllegalArgumentException("Strands must be within 0..4");
            strands = count;
            strandSpread = range("strand spread", spread, 0, 2);
            strandWavelength = range("strand wavelength", wavelength, .1f, 64);
            strandSpeed = range("strand speed", speed, -8, 8);
            return this;
        }

        /** (0.16.5) Strand width as a fraction of the ribbon width, 0.02..1 (0.25 by default). */
        public Builder strandWidth(float fraction) { strandWidth = range("strand width", fraction, .02f, 1); return this; }

        /**
         * (0.16.5) Rounded end caps measured in blocks along the trail (independent of its age and lifetime): the width
         * closes over the last {@code head} blocks at the head and {@code tail} blocks at the tail, each 0..32 (0 = no
         * cap). Combine with {@link #widthCurve} for age tapers.
         */
        public Builder caps(float head, float tail) {
            headCap = range("head cap", head, 0, 32);
            tailCap = range("tail cap", tail, 0, 32);
            return this;
        }

        static float range(String what, float value, float min, float max) {
            if (!(value >= min && value <= max))
                throw new IllegalArgumentException(what + " must be within " + min + ".." + max);
            return value;
        }

        private static int[] stops(String what, int[] argb) {
            Objects.requireNonNull(argb, what);
            if (argb.length < 1 || argb.length > MAX_STOPS)
                throw new IllegalArgumentException("A " + what + " takes 1.." + MAX_STOPS + " stops");
            return Arrays.copyOf(argb, argb.length);
        }

        private static void checkName(String name, String kind) {
            if (name == null || !NAME.matcher(name).matches())
                throw new IllegalArgumentException("Invalid " + kind + " name (expected [a-z0-9_], up to 64): " + name);
        }
    }
}
