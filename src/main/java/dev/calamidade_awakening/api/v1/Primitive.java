package dev.calamidade_awakening.api.v1;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Immutable world-space VFX primitive (0.16.4): a lightweight emissive surface anchored to {@link Point points} of its
 * effect. Billboards, stretched streaks, oriented planes, discs, rings and tapered energy columns, each with an
 * optional texture, {@link Emission} and {@link EnergyMaterial}, animated by the effect's {@link Timeline}. Attach
 * them with {@link Effects#primitives}. Pure Java, no Minecraft types.
 *
 * <p><b>Rendering.</b> Primitives are drawn by the engine's native trail lane: the same dynamic vertex buffer, the same
 * core shader, the same per-host emission rows and texture cache, the same draw runs (a primitive and a trail sharing
 * texture, blend and depth state share one draw call) and the same opt-in selective bloom. A primitive is one quad
 * (billboard, plane, disc), a few quads (streak, column: lengthwise segments for taper and fade) or an annulus of
 * quads (ring), so the cost is the pixels it covers. Ordinary primitives are depth tested against the world without
 * writing depth; {@link Builder#overlay()} draws over everything (an explicitly requested artistic overlay). No render
 * target, post pass or packet is added.
 *
 * <p><b>Profiles.</b> {@link Profile#RADIAL} measures the emission from the center (billboards and discs) or from the
 * ring's center line (rings): the core sits in the middle and the halo spreads outward, computed per pixel (exact, no
 * tessellation). {@link Profile#ACROSS} measures it across the width (streaks, columns, planes): a luminous axis with
 * a halo at the sides. {@link Profile#FLAT} keeps the whole surface at core level (glowing panels, runes, screens).
 * With an emission, its {@code spread} widens the drawn surface so the halo has room, exactly like trails.
 *
 * <p><b>Budget and quality.</b> Primitives have their own per-frame cap ({@value #MAX_PER_EFFECT} per effect;
 * 48/128/256/384 drawn per frame at LOW/BALANCED/HIGH/ULTRA, HERO effects and higher {@link Light.Priority priorities}
 * first, then the nearest), are culled by their full bounds against the camera frustum and the effect's range, and
 * share the trail lane's segment and draw-call budgets. LOW caps the halo spread and draws only the first material layer;
 * colors, silhouettes and timing are kept on every profile.
 *
 * <pre>{@code
 * // A stellar core: a white-hot billboard inside a turning corona ring, anchored to the effect center.
 * Effects.primitives(ID,
 *     Primitive.billboard(Point.center(0, 3, 0), 1.2f).color(0xffffc060)
 *         .emission(Emission.plasma(0xffff9020).heat(.8f).bloom(.8f, .6f).build()).build(),
 *     Primitive.ring(Point.center(0, 3, 0), 2.4f, .35f).color(0xffff7010).spin(25)
 *         .emission(Emission.neon(0xffff7010).material(EnergyMaterial.corona().build()).build()).build());
 * }</pre>
 */
public final class Primitive {
    /** Most primitives per effect ({@link Effects#primitives}). */
    public static final int MAX_PER_EFFECT = 16;
    /** Largest size (radius, half-width, length) of a primitive, blocks. */
    public static final float MAX_SIZE = 256f;
    /** Largest brightness multiplier (same meaning as a trail's intensity). */
    public static final float MAX_INTENSITY = 8f;
    /** Most lengthwise segments of a streak, column or plane. */
    public static final int MAX_SEGMENTS = 32;
    /** Most color stops of the lengthwise gradient. */
    public static final int MAX_STOPS = 8;
    /** Largest track offset, blocks per axis. */
    public static final float MAX_TRACK_OFFSET = 256f;

    private static final Pattern NAME = Pattern.compile("[a-z0-9_]{1,64}");

    /** Kind of primitive. */
    public enum Kind {
        /** A square facing the camera (sprites, glows, star cores, flare elements). */
        BILLBOARD,
        /** A quad stretched between two points, turning around that axis to face the camera (speed lines, flare streaks). */
        STREAK,
        /** A rectangle with its own orientation (panels, sigils, shockwave planes). */
        PLANE,
        /** A disc (camera facing by default; {@link Facing#FIXED} lays it in a plane). */
        DISC,
        /** A ring (an annulus; {@link Facing#FIXED} by default, lying flat). */
        RING,
        /** A tapered column between two points, turning around its axis to face the camera (energy bars, pillars, beams of geometry). */
        COLUMN
    }

    /** How the primitive is oriented. */
    public enum Facing {
        /** Always facing the camera (spin turns it in the screen plane). */
        CAMERA,
        /** Around the axis between its two points, facing the camera as much as the axis allows. */
        AXIS,
        /** Fixed in the instance frame by yaw, pitch and roll (default: lying flat, facing up). */
        FIXED
    }

    /** How the emission profile is measured on the surface. */
    public enum Profile {
        /** From the center outward (rings: from the ring's center line). */
        RADIAL,
        /** Across the width (a luminous axis along the length). */
        ACROSS,
        /** Uniform: the whole surface at core level. */
        FLAT
    }

    /** Parameters that can come from a timeline track ({@link Builder#track}), clamped to their range. */
    public enum Param {
        /** Size multiplier (radius, width, height), 0..64. */
        SIZE(0, 64),
        /** Width multiplier of streaks, columns and rings (thickness), 0..64. */
        WIDTH(0, 64),
        /** Opacity multiplier, 0..1. */
        ALPHA(0, 1),
        /** Brightness multiplier, 0..{@value #MAX_INTENSITY}. */
        INTENSITY(0, MAX_INTENSITY),
        /** Rotation in the primitive's plane, degrees, added to the spin, -36000..36000. */
        ROTATION(-36000, 36000),
        /** Visible fraction of a streak or column from its first point, 0..1 (a growing bar); of a ring or disc, its arc. */
        REVEAL(0, 1),
        /** Offset added to the anchor (all points), instance frame x (left), blocks. */
        X(-MAX_TRACK_OFFSET, MAX_TRACK_OFFSET),
        /** Offset added to the anchor, y (up), blocks. */
        Y(-MAX_TRACK_OFFSET, MAX_TRACK_OFFSET),
        /** Offset added to the anchor, z (forward), blocks. */
        Z(-MAX_TRACK_OFFSET, MAX_TRACK_OFFSET),
        /** Degrees added to the yaw of a FIXED primitive, -36000..36000. */
        YAW(-36000, 36000),
        /** Degrees added to the pitch of a FIXED primitive, -36000..36000. */
        PITCH(-36000, 36000),
        /** Texture U offset (the scroll is added to it), -10000..10000. */
        U_OFFSET(-10000, 10000),
        /** Position along the {@link Builder#colorRamp color ramp} tinting the whole primitive, 0..1. */
        COLOR(0, 1),
        /** Extra multiplier of the weight, 0..1. */
        WEIGHT(0, 1);

        /** Range of the parameter. */
        public final float min, max;
        Param(float min, float max) { this.min = min; this.max = max; }
        /** The value clamped to the range (NaN becomes the lowest valid value). */
        public float clamp(float value) {
            return Float.isNaN(value) ? Math.clamp(0, min, max) : Math.clamp(value, min, max);
        }
    }

    /**
     * Animated values of one frame.
     *
     * @param weight    0..1 (phase × WEIGHT track)
     * @param size      size multiplier
     * @param width     width multiplier
     * @param alpha     opacity multiplier
     * @param intensity brightness multiplier
     * @param rotation  degrees in the plane (spin × time + ROTATION)
     * @param reveal    visible fraction (streak, column) or arc (ring, disc), 0..1
     * @param x         offset x (instance frame), blocks
     * @param y         offset y, blocks
     * @param z         offset z, blocks
     * @param yaw       FIXED yaw, degrees
     * @param pitch     FIXED pitch, degrees
     * @param uOffset   texture U offset (scroll included)
     * @param tint      ARGB tint from the color ramp (white without one)
     * @param frame     sprite-sheet frame (fractional)
     */
    public record State(float weight, float size, float width, float alpha, float intensity, float rotation, float reveal,
                        float x, float y, float z, float yaw, float pitch, float uOffset, int tint, float frame) {
        /** True when the primitive draws anything. */
        public boolean visible() { return weight > 1e-3f && alpha > 1e-3f && size > 0 && intensity > 0 && reveal > 1e-3f; }
    }

    private final Kind kind;
    private final Facing facing;
    private final Profile profile;
    private final Point from, to;
    private final float size, height, width, taperStart, taperEnd, fadeStart, fadeEnd, intensity, softness, alpha;
    private final float yaw, pitch, roll, spin, arc, uScale, vScale, uScroll, fps;
    private final int segments, frames;
    private final int[] gradient, ramp;
    private final String texture;
    private final boolean pixelated, overlay;
    private final Trail.Blend blend;
    private final Light.Priority priority;
    private final Emission emission;
    private final String weightPhase;
    private final Map<Param, String> tracks;

    private Primitive(Builder b) {
        kind = b.kind; facing = b.facing; profile = b.profile; from = b.from; to = b.to;
        size = b.size; height = b.height; width = b.width; taperStart = b.taperStart; taperEnd = b.taperEnd;
        fadeStart = b.fadeStart; fadeEnd = b.fadeEnd; intensity = b.intensity; softness = b.softness; alpha = b.alpha;
        yaw = b.yaw; pitch = b.pitch; roll = b.roll; spin = b.spin; arc = b.arc;
        uScale = b.uScale; vScale = b.vScale; uScroll = b.uScroll; fps = b.fps; frames = b.frames;
        segments = b.segments; gradient = b.gradient; ramp = b.ramp; texture = b.texture; pixelated = b.pixelated;
        overlay = b.overlay; blend = b.blend; priority = b.priority; emission = b.emission; weightPhase = b.weightPhase;
        tracks = Collections.unmodifiableMap(new EnumMap<>(b.tracks));
    }

    /** A camera-facing square of half-size {@code size} blocks (radial profile) at {@code at}. */
    public static Builder billboard(Point at, float size) {
        return new Builder(Kind.BILLBOARD, at, null, Facing.CAMERA, Profile.RADIAL).size(size);
    }

    /** A quad stretched from {@code from} to {@code to}, {@code width} blocks wide, facing the camera around that axis. */
    public static Builder streak(Point from, Point to, float width) {
        return new Builder(Kind.STREAK, from, Objects.requireNonNull(to, "to"), Facing.AXIS, Profile.ACROSS).width(width)
            .segments(6).fade(.15f, .15f);
    }

    /** A rectangle {@code width × height} blocks centered at {@code at}, lying flat (FIXED, facing up) by default. */
    public static Builder plane(Point at, float width, float height) {
        Builder b = new Builder(Kind.PLANE, at, null, Facing.FIXED, Profile.FLAT);
        b.size = range("width", width, .001f, MAX_SIZE) * .5f;
        b.height = range("height", height, .001f, MAX_SIZE) * .5f;
        return b;
    }

    /** A disc of {@code radius} blocks at {@code at}, camera facing by default (FIXED lays it in a plane). */
    public static Builder disc(Point at, float radius) {
        return new Builder(Kind.DISC, at, null, Facing.CAMERA, Profile.RADIAL).size(radius);
    }

    /**
     * A ring of {@code radius} blocks (to the center of its band) and {@code thickness} blocks (the band width) at
     * {@code at}, lying flat by default (FIXED; {@code facing(CAMERA)} makes a halo ring facing the viewer).
     */
    public static Builder ring(Point at, float radius, float thickness) {
        Builder b = new Builder(Kind.RING, at, null, Facing.FIXED, Profile.RADIAL).size(radius);
        b.width = range("thickness", thickness, .001f, MAX_SIZE);
        return b;
    }

    /**
     * A column from {@code from} to {@code to} of {@code radius} blocks, facing the camera around its axis, with the
     * emission measured across it (a luminous axis). {@link Builder#taper} narrows its ends.
     */
    public static Builder column(Point from, Point to, float radius) {
        return new Builder(Kind.COLUMN, from, Objects.requireNonNull(to, "to"), Facing.AXIS, Profile.ACROSS).width(radius * 2)
            .segments(12);
    }

    /**
     * (Helper) A layered lens flare at {@code at}: a radial core of {@code size} blocks, a soft wide glow, a thin ring
     * and a horizontal anamorphic streak, all camera facing, in {@code argb}. Returns four primitives to pass to
     * {@link Effects#primitives} (each counts toward the per-effect limit); see {@link #flareLayers} to animate them.
     */
    public static Primitive[] flare(Point at, float size, int argb, float intensity) {
        Builder[] layers = flareLayers(at, size, argb, intensity);
        Primitive[] out = new Primitive[layers.length];
        for (int i = 0; i < layers.length; i++) out[i] = layers[i].build();
        return out;
    }

    /**
     * (Helper) The four builders of {@link #flare} (wide glow, core, ring, anamorphic streak), so a phase, tracks or a
     * priority can be added to each layer before building: {@code for (var b : flareLayers(...)) b.weightPhase("hit")}.
     */
    public static Builder[] flareLayers(Point at, float size, int argb, float intensity) {
        float k = range("flare intensity", intensity, 0, Emission.MAX_INTENSITY);
        return new Builder[] {
            billboard(at, size * 3).color(argb).blend(Trail.Blend.ADDITIVE)
                .emission(Emission.builder().body(0).halo(argb, argb, .35f * k, 0).haloFalloff(Emission.Falloff.INVERSE_SQUARE)
                    .coreWidth(0).build()),
            billboard(at, size).color(argb)
                .emission(Emission.builder().core(0xffffffff, 1.5f * k).coreWidth(.5f).coreFalloff(Emission.Falloff.GAUSSIAN)
                    .halo(argb, argb, .8f * k, .5f).heat(.6f).body(0).build()),
            ring(at, size * 1.8f, size * .12f).facing(Facing.CAMERA).color(argb)
                .emission(Emission.builder().body(.4f * k).halo(argb, argb, .3f * k, 1).build()),
            billboard(at, size * 6).profile(Profile.ACROSS).stretch(1, .06f).color(argb)
                .emission(Emission.builder().core(argb, .9f * k).coreWidth(.5f).halo(argb, argb, .3f * k, 1)
                    .along(Trail.Curve.smoothPoints(0, 1, 0)).body(0).build())
        };
    }

    /** Kind. */
    public Kind kind() { return kind; }
    /** Facing. */
    public Facing facing() { return facing; }
    /** Emission profile. */
    public Profile profile() { return profile; }
    /** Anchor (billboard, plane, disc, ring) or first point (streak, column). */
    public Point from() { return from; }
    /** Second point (streak, column), or null. */
    public Point to() { return to; }
    /** Half-size: radius (billboard, disc, ring center line) or half-width (plane), blocks. */
    public float size() { return size; }
    /** Plane half-height, or the size for other kinds, blocks. */
    public float height() { return height; }
    /** Width of a streak or column, or the band width of a ring, blocks. */
    public float width() { return width; }
    /** Width multiplier at the first point (streak, column). */
    public float taperStart() { return taperStart; }
    /** Width multiplier at the second point (streak, column). */
    public float taperEnd() { return taperEnd; }
    /** Fraction of the length that fades in at the start. */
    public float fadeStart() { return fadeStart; }
    /** Fraction of the length that fades out at the end. */
    public float fadeEnd() { return fadeEnd; }
    /** Brightness multiplier. */
    public float intensity() { return intensity; }
    /** Edge softness 0..1. */
    public float softness() { return softness; }
    /** Base opacity 0..1. */
    public float alpha() { return alpha; }
    /** FIXED yaw, degrees. */
    public float yaw() { return yaw; }
    /** FIXED pitch, degrees (90 = lying flat facing up). */
    public float pitch() { return pitch; }
    /** FIXED roll, degrees. */
    public float roll() { return roll; }
    /** Spin, degrees per second. */
    public float spin() { return spin; }
    /** Arc of a ring or disc, 0..1 (1 = full circle). */
    public float arc() { return arc; }
    /** Lengthwise segments (streak, column, plane). */
    public int segments() { return segments; }
    /** Color stops along the length (or across a radial profile from center to edge). */
    public int[] gradient() { return gradient.clone(); }
    /** Color ramp sampled by the COLOR track (empty without one). */
    public int[] colorRamp() { return ramp.clone(); }
    /** Texture, or null for a plain white surface. */
    public String texture() { return texture; }
    /** Texture repetitions along U and V. */
    public float uScale() { return uScale; }
    /** Texture repetitions along V. */
    public float vScale() { return vScale; }
    /** Texture U scroll per second. */
    public float uScroll() { return uScroll; }
    /** Frames of a vertical sprite sheet (1 = a single image). */
    public int frames() { return frames; }
    /** Sprite-sheet frames per second. */
    public float fps() { return fps; }
    /** Nearest texel filtering. */
    public boolean pixelated() { return pixelated; }
    /** Drawn over everything (no depth test). */
    public boolean overlay() { return overlay; }
    /** Blend (an emission composes with the premultiplied function, like trails). */
    public Trail.Blend blend() { return blend; }
    /** Budget priority. */
    public Light.Priority priority() { return priority; }
    /** Emission, or null: a primitive without one draws its color and texture in linear light (body 1). */
    public Emission emission() { return emission; }
    /** Phase that weights the primitive, or null. */
    public String weightPhase() { return weightPhase; }
    /** Track bound to a parameter, or null. */
    public String track(Param param) { return tracks.get(Objects.requireNonNull(param)); }
    /** All track bindings (read-only). */
    public Map<Param, String> tracks() { return tracks; }
    /** True for kinds whose emission is measured radially by default (billboard, disc, ring). */
    public boolean radial() { return profile == Profile.RADIAL; }
    /** True for kinds defined by two points (streak, column). */
    public boolean twoPoints() { return to != null; }

    /** Checks the tracks and the phase against the host effect's timeline. */
    public void validate(Timeline timeline) {
        if (emission != null) emission.validate(timeline);
        if (tracks.isEmpty() && weightPhase == null) return;
        if (timeline == null)
            throw new IllegalArgumentException("Primitive reads tracks or a phase: register the effect's timeline first");
        tracks.forEach((param, track) -> {
            if (!timeline.hasTrack(track)) throw new IllegalArgumentException("Primitive " + param + " reads unknown track: " + track);
        });
        if (weightPhase != null && !timeline.hasPhase(weightPhase))
            throw new IllegalArgumentException("Primitive weight reads unknown phase: " + weightPhase);
    }

    /** Samples the animated values at the sampler's time. */
    public State sample(Timeline.Sampler timeline) {
        Objects.requireNonNull(timeline, "timeline");
        float weight = weightPhase == null ? 1 : timeline.weight(weightPhase);
        weight *= value(Param.WEIGHT, 1, timeline);
        double seconds = timeline.localAge() / 20.0;
        float rotation = (float) (roll + spin * seconds) + value(Param.ROTATION, 0, timeline);
        int tint = ramp.length == 0 ? 0xffffffff : Light.rampColor(ramp, value(Param.COLOR, 0, timeline));
        float uOffset = (float) (uScroll * seconds) + value(Param.U_OFFSET, 0, timeline);
        float frame = frames <= 1 ? 0 : (float) (fps * seconds);
        float defaultReveal = kind == Kind.RING || kind == Kind.DISC ? arc : 1;
        return new State(Math.clamp(weight, 0f, 1f), value(Param.SIZE, 1, timeline), value(Param.WIDTH, 1, timeline),
            value(Param.ALPHA, alpha, timeline), value(Param.INTENSITY, intensity, timeline), rotation,
            value(Param.REVEAL, defaultReveal, timeline), value(Param.X, 0, timeline), value(Param.Y, 0, timeline),
            value(Param.Z, 0, timeline), yaw + value(Param.YAW, 0, timeline), pitch + value(Param.PITCH, 0, timeline),
            uOffset, tint, frame);
    }

    private float value(Param param, float constant, Timeline.Sampler timeline) {
        String track = tracks.get(param);
        return track == null ? constant : param.clamp(timeline.value(track));
    }

    /** Readable form. */
    @Override public String toString() {
        return "Primitive[" + kind + " " + facing + " " + profile + " size " + size + (emission != null ? " emissive" : "") + "]";
    }

    /** Builder; every setter validates its range and throws {@link IllegalArgumentException} with the reason. */
    public static final class Builder {
        private final Kind kind;
        private final Point from, to;
        private Facing facing;
        private Profile profile;
        private float size = 1, height = -1, width = 1, taperStart = 1, taperEnd = 1, fadeStart, fadeEnd, intensity = 1,
            softness = .25f, alpha = 1, yaw, pitch = 90, roll, spin, arc = 1, uScale = 1, vScale = 1, uScroll, fps;
        private float stretchU = 1, stretchV = 1;
        private int segments = 1, frames = 1;
        private int[] gradient = {0xffffffff}, ramp = {};
        private String texture;
        private boolean pixelated, overlay;
        private Trail.Blend blend = Trail.Blend.ADDITIVE;
        private Light.Priority priority = Light.Priority.NORMAL;
        private Emission emission;
        private String weightPhase;
        private final Map<Param, String> tracks = new EnumMap<>(Param.class);

        private Builder(Kind kind, Point from, Point to, Facing facing, Profile profile) {
            this.kind = kind;
            this.from = Objects.requireNonNull(from, "point");
            this.to = to;
            this.facing = facing;
            this.profile = profile;
        }

        /** Radius or half-size in blocks, 0.001..{@value Primitive#MAX_SIZE}. */
        public Builder size(float blocks) { size = range("size", blocks, .001f, MAX_SIZE); return this; }
        /**
         * Billboard and disc aspect: multipliers of the horizontal and vertical half-size, 0.01..64 each (default 1, 1).
         * {@code stretch(1, .05f)} with {@link Profile#ACROSS} makes an anamorphic flare streak.
         */
        public Builder stretch(float horizontal, float vertical) {
            stretchU = range("stretch", horizontal, .01f, 64);
            stretchV = range("stretch", vertical, .01f, 64);
            return this;
        }
        /** Width of a streak or column (blocks), or the band width of a ring, 0.001..{@value Primitive#MAX_SIZE}. */
        public Builder width(float blocks) { width = range("width", blocks, .001f, MAX_SIZE); return this; }
        /** Width multipliers at the first and second point of a streak or column, 0..4 each (default 1, 1). */
        public Builder taper(float start, float end) {
            taperStart = range("taper", start, 0, 4);
            taperEnd = range("taper", end, 0, 4);
            return this;
        }
        /** Fractions of the length that fade in at the start and out at the end (streak, column), each 0..1, at most 1 together. */
        public Builder fade(float start, float end) {
            if (!(start >= 0 && end >= 0 && start + end <= 1.0001f))
                throw new IllegalArgumentException("Fade fractions must be >= 0 and add up to at most 1");
            fadeStart = start; fadeEnd = end;
            return this;
        }
        /** Lengthwise segments of a streak, column or plane, 1..{@value Primitive#MAX_SEGMENTS} (taper and fade resolution). */
        public Builder segments(int count) {
            if (count < 1 || count > MAX_SEGMENTS) throw new IllegalArgumentException("Segments must be within 1.." + MAX_SEGMENTS);
            segments = count;
            return this;
        }
        /** Orientation (default by kind). */
        public Builder facing(Facing value) { facing = Objects.requireNonNull(value, "facing"); return this; }
        /** Emission profile (default by kind). */
        public Builder profile(Profile value) { profile = Objects.requireNonNull(value, "profile"); return this; }
        /**
         * FIXED orientation in the instance frame, degrees: {@code yaw} turns around up (0 = facing forward), {@code
         * pitch} tilts the normal down from the horizontal (90 = facing up, lying flat, the default; 0 = standing,
         * facing forward). Also selects {@link Facing#FIXED}.
         */
        public Builder orientation(float yaw, float pitch) {
            this.yaw = finite("yaw", yaw);
            this.pitch = finite("pitch", pitch);
            facing = Facing.FIXED;
            return this;
        }
        /** Rotation in the primitive's own plane, degrees (texture, material and arc turn with it). */
        public Builder roll(float degrees) { roll = finite("roll", degrees); return this; }
        /** Continuous rotation in the primitive's plane, degrees per second, ±7200. */
        public Builder spin(float degreesPerSecond) { spin = range("spin", degreesPerSecond, -7200, 7200); return this; }
        /** Arc of a ring or disc, 0.001..1 of the full circle (centered on the rotation), default 1. */
        public Builder arc(float fraction) { arc = range("arc", fraction, .001f, 1); return this; }
        /** Single body color (ARGB; alpha multiplies the opacity). */
        public Builder color(int argb) { gradient = new int[] {argb}; return this; }
        /**
         * 1..{@value Primitive#MAX_STOPS} body color stops (ARGB), interpolated in linear light along the length
         * (streak, column, plane) or from the center to the edge (radial profile).
         */
        public Builder gradient(int... argb) {
            Objects.requireNonNull(argb, "gradient");
            if (argb.length < 1 || argb.length > MAX_STOPS)
                throw new IllegalArgumentException("A gradient takes 1.." + MAX_STOPS + " stops");
            gradient = Arrays.copyOf(argb, argb.length);
            return this;
        }
        /** 2..{@value Primitive#MAX_STOPS} colors sampled by the {@link Param#COLOR} track as a tint of the whole primitive. */
        public Builder colorRamp(int... argb) {
            Objects.requireNonNull(argb, "ramp");
            if (argb.length < 2 || argb.length > MAX_STOPS)
                throw new IllegalArgumentException("A color ramp takes 2.." + MAX_STOPS + " stops");
            ramp = Arrays.copyOf(argb, argb.length);
            return this;
        }
        /** Brightness multiplier 0..{@value Primitive#MAX_INTENSITY} (default 1; with an emission keep it near 1). */
        public Builder intensity(float value) { intensity = range("intensity", value, 0, MAX_INTENSITY); return this; }
        /** Base opacity 0..1 (default 1). */
        public Builder alpha(float value) { alpha = range("alpha", value, 0, 1); return this; }
        /** Edge softness of the body, 0 (crisp) .. 1 (fades from the center), default 0.25. */
        public Builder softness(float value) { softness = range("softness", value, 0, 1); return this; }
        /**
         * Texture ({@code namespace:textures/...png}), mapped once over the body (U along the length or the plane's x,
         * V across); radial profiles map it over the square around the center. Without one the surface is plain white.
         */
        public Builder texture(String location) {
            if (location == null || !location.contains(":") || !location.endsWith(".png"))
                throw new IllegalArgumentException("Expected a texture location like namespace:textures/name.png: " + location);
            texture = location;
            return this;
        }
        /** Texture repetitions along U and V, 0.01..256 each (default 1, 1). */
        public Builder uvScale(float u, float v) {
            uScale = range("u scale", u, .01f, 256);
            vScale = range("v scale", v, .01f, 256);
            return this;
        }
        /** Texture U scroll, repetitions per second, ±64. */
        public Builder uvScroll(float perSecond) { uScroll = range("u scroll", perSecond, -64, 64); return this; }
        /** Vertical sprite sheet of {@code count} frames (2..64) played at {@code fps} (0..60), looping. */
        public Builder frames(int count, float fps) {
            if (count < 2 || count > 64) throw new IllegalArgumentException("Frames must be within 2..64");
            frames = count;
            this.fps = range("fps", fps, 0, 60);
            return this;
        }
        /** Nearest texel filtering (pixel art). */
        public Builder pixelated() { pixelated = true; return this; }
        /** Blend (default ADDITIVE). With an emission, ALPHA and PREMULTIPLIED keep a covering body with the glow added. */
        public Builder blend(Trail.Blend value) { blend = Objects.requireNonNull(value, "blend"); return this; }
        /** Draws over everything, without the depth test: an explicit artistic overlay (default: depth tested). */
        public Builder overlay() { overlay = true; return this; }
        /** Budget priority (default NORMAL; a HERO effect counts as IMPORTANT). */
        public Builder priority(Light.Priority value) { priority = Objects.requireNonNull(value, "priority"); return this; }
        /** Emission (and through it a material and the selective bloom). */
        public Builder emission(Emission value) { emission = Objects.requireNonNull(value, "emission"); return this; }
        /** Phase of the effect's timeline that weights the primitive. */
        public Builder weightPhase(String phase) {
            if (phase == null || !NAME.matcher(phase).matches())
                throw new IllegalArgumentException("Invalid phase name (expected [a-z0-9_], up to 64): " + phase);
            weightPhase = phase;
            return this;
        }
        /** Binds a parameter to a timeline track of the effect. */
        public Builder track(Param param, String track) {
            Objects.requireNonNull(param, "param");
            if (track == null || !NAME.matcher(track).matches())
                throw new IllegalArgumentException("Invalid track name (expected [a-z0-9_], up to 64): " + track);
            if (tracks.putIfAbsent(param, track) != null)
                throw new IllegalArgumentException("Parameter already bound to a track: " + param);
            return this;
        }

        /** Builds the primitive. */
        public Primitive build() {
            if (height < 0) height = size;
            if (kind == Kind.BILLBOARD || kind == Kind.DISC) {
                float base = size;
                size = Math.min(base * stretchU, MAX_SIZE);
                height = Math.min(base * stretchV, MAX_SIZE);
            }
            if (kind == Kind.RING && width > size * 2)
                throw new IllegalArgumentException("A ring's thickness must not exceed its diameter");
            return new Primitive(this);
        }
    }

    private static float range(String what, float value, float min, float max) {
        if (!(value >= min && value <= max))
            throw new IllegalArgumentException(what + " must be within " + min + ".." + max);
        return value;
    }

    private static float finite(String what, float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException(what + " must be finite");
        return value;
    }
}
