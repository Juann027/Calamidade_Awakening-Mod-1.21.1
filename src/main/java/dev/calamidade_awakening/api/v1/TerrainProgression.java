package dev.calamidade_awakening.api.v1;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Progressive execution of a {@link TerrainEdit} (0.16.6 Experimental): instead of writing every planned block as fast
 * as the server budget allows from the commit marker, the edit advances as a <b>destruction front</b> that follows a
 * deterministic schedule: a crater that grows outward from the impact, a trench that opens along a travelling beam, a
 * floor that sinks layer by layer, a shockwave that transforms the ground as it passes. Pure Java, no Minecraft types;
 * attach it with {@link TerrainEdit.Builder#progressive}.
 *
 * <p><b>Spatial order.</b> Every planned position gets a <i>key</i> from its position in the instance frame (blocks,
 * x to the left, y up, z forward, from the edit origin): its distance to the origin ({@link Order#RADIAL}), the negated
 * distance ({@link Order#INWARD}), or its coordinate along an axis ({@link Order#FORWARD}, {@link Order#BACKWARD},
 * {@link Order#DESCENT}, {@link Order#ASCENT}, {@link Order#AXIS}). Keys are normalized to 0..1 over the shape's
 * analytic bounds ({@link #range}), identical on the server and every client, and grouped in whole-block
 * <i>waves</i>. Positions of wave {@code w} are released once the progress reaches it, nearest wave first.
 *
 * <p><b>Timing.</b> Progress 0..1 runs on the <i>job clock</i>, which starts at the commit marker (plus
 * {@link Builder#delay}) and advances one tick per server tick while the job keeps up: either over a duration with an
 * {@link Timeline.Easing} ({@link Builder#over}), or from a timeline track evaluated at {@code marker + delay + job clock}
 * ({@link Builder#track}). When the server budget cannot keep up, the job clock waits (backpressure): the front never
 * runs ahead of the blocks really written, and clients are told once the lag changes noticeably (never per tick). A
 * paused job ({@code TerrainJobs.pause}) freezes its clock.
 *
 * <p><b>Interruption.</b> When the instance ends before the front finishes (stopped, its anchor died), the job either
 * finishes the remaining waves at full server budget ({@link Interrupt#FINISH}, the default, the 0.11 behaviour of a
 * started commit) or stops where it is ({@link Interrupt#HALT}). A halted or cancelled job keeps exactly what it wrote,
 * runs the outer-shell update on it and records an undo snapshot of the committed part only.
 *
 * <pre>{@code
 * TerrainEdit.carve(TerrainShape.crater(28, 12).rough(1.5f, 5))
 *     .commitAt("impact")
 *     .burn(TerrainPalette.molten(), 2)
 *     .progressive(TerrainProgression.radial().over(60, Timeline.Easing.EASE_OUT).build())
 *     .build();
 * }</pre>
 *
 * Invalid input throws {@link IllegalArgumentException}, like the rest of the API.
 */
public final class TerrainProgression {
    /** Longest progression, ticks (5 minutes). */
    public static final int MAX_DURATION = 6000;
    /** Longest delay after the commit marker, ticks. */
    public static final int MAX_DELAY = 1200;
    /** Most waves of one progression; longer key ranges are grouped into this many. */
    public static final int MAX_WAVES = 512;
    /** Widest visual front band, blocks. */
    public static final float MAX_BAND = 16;

    private static final Pattern NAME = Pattern.compile("[a-z0-9_]{1,64}");

    /** Spatial order of the front. */
    public enum Order {
        /** Outward from the origin: key = distance to the origin. A crater or shockwave that grows. */
        RADIAL,
        /** Inward toward the origin: key = minus the distance. A collapse that closes on its center. */
        INWARD,
        /** Along local forward (+z): a trench opened by a beam that travels away from the instance. */
        FORWARD,
        /** Along local backward (-z): a front that comes toward the instance. */
        BACKWARD,
        /** From the top down (-y): an excavation or a sinking floor, layer by layer. */
        DESCENT,
        /** From the bottom up (+y): something rising out of the ground (a fill or a structure that grows). */
        ASCENT,
        /** Along an arbitrary axis of the instance frame ({@link #axis(float, float, float)}). */
        AXIS
    }

    /** What happens when the instance ends before the front finishes. */
    public enum Interrupt {
        /** Write the remaining waves at full server budget (the default). */
        FINISH,
        /** Stop where the front is; keep, finalize and record only what was written. */
        HALT
    }

    private final Order order;
    private final float ax, ay, az;
    private final int duration, delay;
    private final Timeline.Easing easing;
    private final String track;
    private final Interrupt interrupt;
    private final float band;
    private final int frontColor;
    private final float frontGlow;

    private TerrainProgression(Builder b) {
        order = b.order; ax = b.ax; ay = b.ay; az = b.az; duration = b.duration; delay = b.delay; easing = b.easing;
        track = b.track; interrupt = b.interrupt; band = b.band; frontColor = b.frontColor; frontGlow = b.frontGlow;
    }

    /** Front that grows outward from the origin. */
    public static Builder radial() { return new Builder(Order.RADIAL, 0, 0, 0); }
    /** Front that closes inward on the origin. */
    public static Builder inward() { return new Builder(Order.INWARD, 0, 0, 0); }
    /** Front that travels along local forward (+z, the instance look direction). */
    public static Builder forward() { return new Builder(Order.FORWARD, 0, 0, 1); }
    /** Front that travels along local backward (-z). */
    public static Builder backward() { return new Builder(Order.BACKWARD, 0, 0, -1); }
    /** Front that descends from the top of the shape to its bottom. */
    public static Builder descent() { return new Builder(Order.DESCENT, 0, -1, 0); }
    /** Front that rises from the bottom of the shape to its top. */
    public static Builder ascent() { return new Builder(Order.ASCENT, 0, 1, 0); }

    /**
     * Front that travels along a direction of the instance frame: {@code right}, {@code up} and {@code forward}
     * components (any length above 0.001; normalized). {@code axis(0, -1, 1)} sweeps down and away at 45°.
     */
    public static Builder axis(float right, float up, float forward) {
        if (!Float.isFinite(right) || !Float.isFinite(up) || !Float.isFinite(forward))
            throw new IllegalArgumentException("Axis components must be finite");
        double length = Math.sqrt((double) right * right + (double) up * up + (double) forward * forward);
        if (length < 1e-3) throw new IllegalArgumentException("Axis too short: " + length);
        return new Builder(Order.AXIS, (float) (-right / length), (float) (up / length), (float) (forward / length));
    }

    /** Spatial order. */
    public Order order() { return order; }
    /** Axis of the order in the instance frame, x component (to the left); 0 for {@link Order#RADIAL} and {@link Order#INWARD}. */
    public float axisX() { return ax; }
    /** Axis y component (up). */
    public float axisY() { return ay; }
    /** Axis z component (forward). */
    public float axisZ() { return az; }
    /** Duration of the front on the job clock, ticks, 1..{@value #MAX_DURATION} (ignored with a {@link #track()}). */
    public int duration() { return duration; }
    /** Ticks after the commit marker before the front starts, 0..{@value #MAX_DELAY}. */
    public int delay() { return delay; }
    /** Easing of the progress over the duration. */
    public Timeline.Easing easing() { return easing; }
    /** Track giving the progress 0..1, or null for the duration and easing. */
    public String track() { return track; }
    /** Behaviour when the instance ends early. */
    public Interrupt interrupt() { return interrupt; }
    /** Width of the glowing front band drawn by the client, blocks (0 = no band). */
    public float band() { return band; }
    /** Color of the front band, ARGB (alpha ignored). */
    public int frontColor() { return frontColor; }
    /** Strength of the front band, 0..4. */
    public float frontGlow() { return frontGlow; }
    /** True for the orders keyed by distance to the origin. */
    public boolean radialOrder() { return order == Order.RADIAL || order == Order.INWARD; }

    /**
     * Raw key of a local position (blocks, instance frame from the origin): distance for {@link Order#RADIAL}, minus
     * the distance for {@link Order#INWARD}, otherwise the projection on the axis.
     */
    public double key(double x, double y, double z) {
        return switch (order) {
            case RADIAL -> Math.sqrt(x * x + y * y + z * z);
            case INWARD -> -Math.sqrt(x * x + y * y + z * z);
            default -> x * ax + y * ay + z * az;
        };
    }

    /**
     * Range {@code [min, max]} of the raw key over the analytic bounds of a shape with a shell of {@code thickness}
     * blocks: what the progress 0..1 is mapped onto. Pure and identical on every side (it never looks at the plan).
     */
    public double[] range(TerrainShape shape, int thickness) {
        Objects.requireNonNull(shape, "shape");
        double pad = shape.roughness() + thickness + 1;
        if (radialOrder()) {
            double r = shape.extent() + thickness + 1;
            return order == Order.RADIAL ? new double[] {0, r} : new double[] {-r, 0};
        }
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        for (TerrainShape.Primitive p : shape.primitives()) {
            if (p.subtract()) continue;
            double[] box = bounds(p);
            for (int c = 0; c < 8; c++) {
                double k = key(box[(c & 1) == 0 ? 0 : 3], box[(c & 2) == 0 ? 1 : 4], box[(c & 4) == 0 ? 2 : 5]);
                min = Math.min(min, k);
                max = Math.max(max, k);
            }
        }
        return new double[] {min - pad, max + pad};
    }

    /** Local axis-aligned box (min x, y, z, max x, y, z) of an added primitive, without shell or rough edge. */
    static double[] bounds(TerrainShape.Primitive p) {
        double a = p.a(), b = p.b();
        return switch (p.kind()) {
            case SPHERE -> new double[] {p.x() - a, p.y() - a, p.z() - a, p.x() + a, p.y() + a, p.z() + a};
            case TRENCH -> new double[] {p.x() - a, p.y() - a, p.z() - a - b * .5, p.x() + a, p.y() + a, p.z() + a + b * .5};
            case CYLINDER -> new double[] {p.x() - a, p.y() - b * .5, p.z() - a, p.x() + a, p.y() + b * .5, p.z() + a};
            case CRATER -> new double[] {p.x() - a, p.y() - b, p.z() - a, p.x() + a, p.y() + p.d(), p.z() + a};
        };
    }

    /**
     * Number of waves for a key range: one per whole block of the range, 1..{@value #MAX_WAVES}.
     */
    public static int waves(double[] range) {
        double span = range[1] - range[0];
        return (int) Math.max(1, Math.min(MAX_WAVES, Math.ceil(span)));
    }

    /**
     * Progress 0..1 after {@code clock} ticks of the job clock (counted from the commit marker): 0 during the delay,
     * then the track value at local age {@code markerTick + clock} when a track is set (the timeline must be given),
     * otherwise the eased fraction of the duration. Pure and deterministic.
     */
    public float progressAt(Timeline timeline, int markerTick, double clock) {
        double t = clock - delay;
        if (t < 0) return 0;
        if (track != null && timeline != null) return Math.clamp(timeline.value(track, markerTick + clock), 0f, 1f);
        double f = Math.clamp(t / duration, 0, 1);
        return (float) Math.clamp(easing.apply(f), 0, 1);
    }

    /**
     * Job clock ticks after which the front is complete without a track: {@code delay + duration}; with a track, the
     * same value is only a hint (the track decides).
     */
    public int length() { return delay + duration; }

    /** Same order, axis, timing, interruption and front look. */
    @Override public boolean equals(Object o) {
        return o instanceof TerrainProgression p && p.order == order && p.ax == ax && p.ay == ay && p.az == az
            && p.duration == duration && p.delay == delay && p.easing == easing && Objects.equals(p.track, track)
            && p.interrupt == interrupt && p.band == band && p.frontColor == frontColor && p.frontGlow == frontGlow;
    }

    /** Hash of the fields compared by {@link #equals}. */
    @Override public int hashCode() {
        return Objects.hash(order, ax, ay, az, duration, delay, easing, track, interrupt, band, frontColor, frontGlow);
    }

    /** Readable form, such as {@code TerrainProgression[RADIAL over 60]}. */
    @Override public String toString() {
        return "TerrainProgression[" + order + (track != null ? " track " + track : " over " + duration) + "]";
    }

    /** Builder of a {@link TerrainProgression}. */
    public static final class Builder {
        private final Order order;
        private final float ax, ay, az;
        private int duration = 40, delay;
        private Timeline.Easing easing = Timeline.Easing.LINEAR;
        private String track;
        private Interrupt interrupt = Interrupt.FINISH;
        private float band = 2.5f, frontGlow = 1;
        private int frontColor = 0xffffb060;

        private Builder(Order order, float ax, float ay, float az) {
            this.order = order; this.ax = ax; this.ay = ay; this.az = az;
        }

        /** Duration of the front, 1..{@value #MAX_DURATION} ticks on the job clock (default 40), linear. */
        public Builder over(int ticks) { return over(ticks, Timeline.Easing.LINEAR); }

        /** Duration of the front, 1..{@value #MAX_DURATION} ticks on the job clock, with an easing of the progress. */
        public Builder over(int ticks, Timeline.Easing easing) {
            if (ticks < 1 || ticks > MAX_DURATION)
                throw new IllegalArgumentException("Expected a duration in [1, " + MAX_DURATION + "] ticks, got " + ticks);
            duration = ticks;
            this.easing = Objects.requireNonNull(easing, "easing");
            return this;
        }

        /**
         * Progress 0..1 from a timeline track of the effect instead of the duration: the same track can drive a beam
         * endpoint, a light or a primitive, so visuals and terrain share one clock. The track is read at local age
         * {@code marker tick + job clock}; it must exist in the effect's timeline ({@link TerrainEdit#validate}).
         */
        public Builder track(String name) {
            Objects.requireNonNull(name, "track");
            if (!NAME.matcher(name).matches()) throw new IllegalArgumentException("Invalid track name: " + name);
            track = name;
            return this;
        }

        /** Ticks after the commit marker before the front starts, 0..{@value #MAX_DELAY} (default 0). */
        public Builder delay(int ticks) {
            if (ticks < 0 || ticks > MAX_DELAY)
                throw new IllegalArgumentException("Expected a delay in [0, " + MAX_DELAY + "] ticks, got " + ticks);
            delay = ticks;
            return this;
        }

        /** Behaviour when the instance ends before the front finishes (default {@link Interrupt#FINISH}). */
        public Builder interrupt(Interrupt mode) { interrupt = Objects.requireNonNull(mode, "interrupt"); return this; }

        /**
         * Glowing band the client draws on the terrain at the front: width 0..{@value #MAX_BAND} blocks (0 hides it;
         * default 2.5), color ARGB (alpha ignored; default 0xffffb060) and strength 0..4 (default 1). Visual only.
         */
        public Builder front(float width, int argb, float strength) {
            if (!Float.isFinite(width) || width < 0 || width > MAX_BAND)
                throw new IllegalArgumentException("Expected a front width in [0, " + MAX_BAND + "], got " + width);
            if (!Float.isFinite(strength) || strength < 0 || strength > 4)
                throw new IllegalArgumentException("Expected a front strength in [0, 4], got " + strength);
            band = width;
            frontColor = argb;
            frontGlow = strength;
            return this;
        }

        /** The progression. */
        public TerrainProgression build() { return new TerrainProgression(this); }
    }
}
