package dev.calamidade_awakening.api.v1;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Override of the vanilla sun or moon (0.16.1): keep it, hide it, or replace it with an addon texture, at the stage
 * where the game really draws it. Unlike a {@link Sky} layer or a {@link Backdrop}, an override does not paint over the
 * vanilla body: the engine intercepts the two vanilla celestial draws inside {@code LevelRenderer.renderSky}, so a
 * hidden body is never drawn and a replacement takes its place in the same stage, under the vanilla stars, clouds,
 * weather and terrain, with the vanilla sky gradient and sunrise untouched.
 *
 * <pre>{@code
 * // A dramatic red sun on the vanilla orbit, twice the vanilla size, with an analytic halo:
 * Effects.celestial(ID, Celestial.sun().texture("mymod:textures/sky/red_sun.png").size(48)
 *     .emission(Emission.builder().core(0xffffd0a0, 1.5f).halo(0xffff5020, 0xff801000, 1.2f, 1.5f).build())
 *     .build());
 * // Hide the moon during a boss fight (fades with the effect's envelope or a phase):
 * Effects.celestial(BOSS, Celestial.hidden(Celestial.Body.MOON).weightPhase("fight").build());
 * }</pre>
 *
 * <p>Where overrides come from: effects ({@link Effects#celestial}, also when started as a {@link WorldEvents global
 * event} or by a {@link Bosses boss} phase) and dimension profiles ({@link SkyProfile.StateBuilder#celestial}). Every
 * source's weight (envelope, phase, {@link Param#WEIGHT} track, profile transition) fades it in and out smoothly.
 *
 * <p>Precedence, per body: higher {@link Builder#priority(int) priority} first; on a tie global events, then HERO
 * effects, then ordinary effects, then the dimension profile; then the newest instance. The overrides are layered in
 * that order: the first one takes its weight of the body, the next one its weight of what is left, and so on; the
 * vanilla body keeps the rest. A {@link Mode#VANILLA} override therefore restores the vanilla body over lower ones. At
 * most {@value #MAX_DRAWN} replacements per body are drawn (a crossfade between two); anything past them is dropped.
 *
 * <p>Purely visual: the game's time, moon phase, daylight, light levels, mob spawning and weather never change.
 */
public final class Celestial {
    /** Overrides per effect or per profile state. */
    public static final int MAX_PER_EFFECT = 4;
    /** Replacements drawn per body and frame (a crossfade between two). */
    public static final int MAX_DRAWN = 2;
    /** Angular size of the vanilla sun quad, degrees ({@code 2 atan(30 / 100)}): the default size of a sun replacement. */
    public static final float VANILLA_SUN_SIZE = 33.398488f;
    /** Angular size of the vanilla moon quad, degrees ({@code 2 atan(20 / 100)}): the default size of a moon replacement. */
    public static final float VANILLA_MOON_SIZE = 22.619865f;
    /** Largest angular size, degrees. */
    public static final float MAX_SIZE = 120;
    /** Largest intensity (linear light). */
    public static final float MAX_INTENSITY = 16;

    private static final Pattern NAME = Pattern.compile("[a-z0-9_]{1,64}");
    private static final Pattern TEXTURE = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+\\.png");

    /** Which vanilla body an override controls. */
    public enum Body {
        /** The vanilla sun. */
        SUN,
        /** The vanilla moon (opposite the sun). */
        MOON
    }

    /** What happens to the body. */
    public enum Mode {
        /** The vanilla body, unchanged (restores it over lower-precedence overrides). */
        VANILLA,
        /** The body is not drawn at all. */
        HIDDEN,
        /** The vanilla body is not drawn; the override's texture is drawn in its place. */
        REPLACE
    }

    /** Where a replacement sits on the sky. */
    public enum Orbit {
        /** Exactly where the vanilla body is (the game's time of day, including its easing). Default. */
        VANILLA,
        /** A custom great-circle orbit: its own period, offset and inclination, on the client's day clock. */
        CUSTOM,
        /** A fixed azimuth and elevation. */
        FIXED
    }

    /** How a moon replacement shows lunar phases. */
    public enum Phases {
        /** The texture is a 4 × 2 sheet laid out like {@code moon_phases.png}; the cell of the game's moon phase is drawn. */
        VANILLA,
        /** The texture is a {@code columns × rows} sheet; the game's 8 phases map evenly onto its cells (row-major). */
        CUSTOM,
        /** The whole texture, the same every night (default of a sun replacement). */
        STATIC
    }

    /** How a replacement composes over the sky. */
    public enum Blend {
        /** Added to the sky, like the vanilla sun and moon (default): dark texels are transparent. */
        ADDITIVE,
        /** Covers the sky by the texture alpha, then adds its light: dark or opaque bodies (a black moon). */
        ALPHA
    }

    /** Numeric parameters that can come from a timeline track, each with the range used to clamp it. */
    public enum Param {
        /** Extra multiplier of the override weight, 0..1. */
        WEIGHT(0, 1),
        /** Angular size, degrees. */
        SIZE(0, MAX_SIZE),
        /** Opacity, 0..1. */
        OPACITY(0, 1),
        /** Brightness multiplier, linear light. */
        INTENSITY(0, MAX_INTENSITY),
        /** Roll about the line of sight, degrees (spin not included). */
        ROTATION(-3600, 3600),
        /** Degrees added along the orbit (vanilla or custom): sweeps the body across the sky without touching time. */
        ORBIT(-3600, 3600),
        /** Degrees added to the azimuth of a fixed body. */
        AZIMUTH(-360, 360),
        /** Degrees added to the elevation of a fixed body (the result is kept within -90..90). */
        ELEVATION(-180, 180),
        /** Frame of a vertical sheet (fractional values blend neighbors when {@link Builder#blendFrames}); replaces the fps clock. */
        FRAME(0, 4096);

        /** Smallest and largest value of the parameter. */
        public final float min, max;

        Param(float min, float max) { this.min = min; this.max = max; }

        /** Clamps a value into this parameter's range; NaN becomes the value closest to 0 in the range. */
        public float clamp(float value) {
            return Float.isNaN(value) ? Math.clamp(0, min, max) : Math.clamp(value, min, max);
        }
    }

    /**
     * An override resolved at one moment: parameters taken from tracks and clamped, plus the weight.
     *
     * @param weight    weight of the override, 0..1 (envelope × phase × {@link Param#WEIGHT})
     * @param size      angular size, degrees
     * @param opacity   opacity, 0..1
     * @param intensity brightness multiplier, linear light
     * @param rotation  roll, degrees (spin not included)
     * @param orbit     degrees added along the orbit
     * @param azimuth   degrees added to a fixed azimuth
     * @param elevation degrees added to a fixed elevation
     * @param frame     sheet frame from the {@link Param#FRAME} track, or NaN when the fps clock runs the sheet
     */
    public record State(float weight, float size, float opacity, float intensity, float rotation, float orbit,
                        float azimuth, float elevation, float frame) {}

    private final Body body;
    private final Mode mode;
    private final String texture;
    private final float size, aspect, opacity, intensity, rotation, spin, weather, disc, fps, period, offset, inclination,
        fixedAzimuth, fixedElevation;
    private final int color, frames, columns, rows, priority;
    private final boolean smooth, blendFrames;
    private final Orbit orbit;
    private final Phases phases;
    private final Blend blend;
    private final Emission emission;
    private final Map<Param, String> tracks;
    private final String weightPhase;

    private Celestial(Builder b) {
        body = b.body; mode = b.mode; texture = b.texture;
        size = b.size != null ? b.size : body == Body.SUN ? VANILLA_SUN_SIZE : VANILLA_MOON_SIZE;
        aspect = b.aspect; opacity = b.opacity; intensity = b.intensity; rotation = b.rotation; spin = b.spin;
        weather = b.weather; disc = b.disc; fps = b.fps; period = b.period; offset = b.offset; inclination = b.inclination;
        fixedAzimuth = b.fixedAzimuth; fixedElevation = b.fixedElevation; color = b.color; frames = b.frames;
        columns = b.columns; rows = b.rows; priority = b.priority; smooth = b.smooth; blendFrames = b.blendFrames;
        orbit = b.orbit; blend = b.blend; emission = b.emission;
        phases = b.phases != null ? b.phases : body == Body.MOON ? Phases.VANILLA : Phases.STATIC;
        if (mode == Mode.REPLACE && texture == null) throw new IllegalStateException("A replacement needs a texture");
        if (phases != Phases.STATIC && body != Body.MOON)
            throw new IllegalStateException("Lunar phases only apply to the moon");
        if (phases != Phases.STATIC && frames > 1)
            throw new IllegalStateException("A phase sheet cannot also be an animated sheet: use Phases.STATIC with frames");
        tracks = Collections.unmodifiableMap(new EnumMap<>(b.tracks));
        weightPhase = b.weightPhase;
    }

    /** Builder of a sun override; call {@link Builder#texture}, {@link Builder#hidden()} or {@link Builder#vanilla()}. */
    public static Builder sun() { return new Builder(Body.SUN); }
    /** Builder of a moon override; call {@link Builder#texture}, {@link Builder#hidden()} or {@link Builder#vanilla()}. */
    public static Builder moon() { return new Builder(Body.MOON); }
    /** Builder that hides {@code body}; add a {@link Builder#weightPhase}, a track or a priority, then {@code build()}. */
    public static Builder hidden(Body body) { return new Builder(Objects.requireNonNull(body, "body")).hidden(); }
    /** Builder that restores the vanilla {@code body} over lower-precedence overrides. */
    public static Builder vanilla(Body body) { return new Builder(Objects.requireNonNull(body, "body")).vanilla(); }

    /** The body this override controls. */
    public Body body() { return body; }
    /** What it does to the body. */
    public Mode mode() { return mode; }
    /** Texture of a replacement ({@code namespace:path.png}), or null. */
    public String texture() { return texture; }
    /** Angular size, degrees (full width of the texture quad; the vanilla quad by default). */
    public float size() { return size; }
    /** Width over height of the quad (1 = square). */
    public float aspect() { return aspect; }
    /** Tint, ARGB (alpha ignored). */
    public int color() { return color; }
    /** Opacity, 0..1. */
    public float opacity() { return opacity; }
    /** Brightness multiplier, linear light. */
    public float intensity() { return intensity; }
    /** Roll, degrees. */
    public float rotation() { return rotation; }
    /** Spin, degrees per second (stops with motion effects off). */
    public float spin() { return spin; }
    /** How much rain dims the body, 0..1 (1 = vanilla: gone in full rain; 0 = unaffected). */
    public float weather() { return weather; }
    /** Radius of the visible disc inside the texture, fraction of the half-size (center of the core and the halo). */
    public float disc() { return disc; }
    /** Frames of a vertical animated sheet (1 = still). */
    public int frames() { return frames; }
    /** Frames per second of the sheet. */
    public float fps() { return fps; }
    /** True when neighboring frames blend. */
    public boolean blendFrames() { return blendFrames; }
    /** True for linear texture filtering (false: nearest, like the vanilla pixel-art bodies). */
    public boolean smooth() { return smooth; }
    /** Where the body sits. */
    public Orbit orbit() { return orbit; }
    /** Period of a custom orbit, ticks of the client's day clock. */
    public float period() { return period; }
    /** Offset of a custom orbit, degrees (0 = at the zenith at day time 6000, like the vanilla sun at noon). */
    public float offset() { return offset; }
    /** Inclination of a custom orbit, degrees (tilts the plane about the east-west axis, toward the south when positive). */
    public float inclination() { return inclination; }
    /** Azimuth of a fixed body, degrees ({@link Sky.Direction#of} convention). */
    public float fixedAzimuth() { return fixedAzimuth; }
    /** Elevation of a fixed body, degrees. */
    public float fixedElevation() { return fixedElevation; }
    /** How a moon shows phases. */
    public Phases phases() { return phases; }
    /** Columns of a custom phase sheet. */
    public int columns() { return columns; }
    /** Rows of a custom phase sheet. */
    public int rows() { return rows; }
    /** Composition over the sky. */
    public Blend blend() { return blend; }
    /** Emissive appearance (core, halo, radial gradient), or null for the plain texture. */
    public Emission emission() { return emission; }
    /** Precedence among overrides of the same body, 0..100 (higher first). */
    public int priority() { return priority; }
    /** Track bound to a parameter, or null when the parameter is constant. */
    public String track(Param param) { return tracks.get(Objects.requireNonNull(param)); }
    /** Every track binding, in {@link Param} order. */
    public Map<Param, String> tracks() { return tracks; }
    /** Phase whose weight multiplies the override weight, or null. */
    public String weightPhase() { return weightPhase; }
    /** True when a parameter, the weight or the emission reads the timeline. */
    public boolean animated() {
        return !tracks.isEmpty() || weightPhase != null || emission != null && !emission.tracks().isEmpty();
    }

    /**
     * Checks that every track and the phase this override reads exist in {@code timeline}, which may be null only when
     * nothing is {@link #animated() animated}. Called by {@link Effects#celestial}.
     */
    public void validate(Timeline timeline) {
        if (emission != null) emission.validate(timeline);
        if (tracks.isEmpty() && weightPhase == null) return;
        if (timeline == null)
            throw new IllegalArgumentException("Celestial override reads tracks or a phase: register the effect's timeline first");
        tracks.forEach((param, track) -> {
            if (!timeline.hasTrack(track)) throw new IllegalArgumentException("Celestial " + param + " reads unknown track: " + track);
        });
        if (weightPhase != null && !timeline.hasPhase(weightPhase))
            throw new IllegalArgumentException("Celestial weight reads unknown phase: " + weightPhase);
    }

    /**
     * Resolves this override at one moment. {@code timeline} is the instance's sampler at its local age (any sampler
     * works when nothing is animated); {@code envelope} is the source weight (opacity envelope × range fade, or the
     * profile transition weight), clamped to 0..1, times the phase and the {@link Param#WEIGHT} track.
     */
    public State sample(Timeline.Sampler timeline, float envelope) {
        Objects.requireNonNull(timeline, "timeline");
        float weight = Float.isNaN(envelope) ? 0 : Math.clamp(envelope, 0f, 1f);
        if (weightPhase != null) weight *= timeline.weight(weightPhase);
        weight *= value(Param.WEIGHT, 1, timeline);
        String frameTrack = tracks.get(Param.FRAME);
        return new State(Math.clamp(weight, 0f, 1f), value(Param.SIZE, size, timeline), value(Param.OPACITY, opacity, timeline),
            value(Param.INTENSITY, intensity, timeline), value(Param.ROTATION, rotation, timeline),
            value(Param.ORBIT, 0, timeline), value(Param.AZIMUTH, 0, timeline), value(Param.ELEVATION, 0, timeline),
            frameTrack == null ? Float.NaN : Param.FRAME.clamp(timeline.value(frameTrack)));
    }

    private float value(Param param, float constant, Timeline.Sampler timeline) {
        String track = tracks.get(param);
        return track == null ? constant : param.clamp(timeline.value(track));
    }

    /** Short description for logs: body, mode and texture. */
    @Override public String toString() {
        return "Celestial[" + body + " " + mode + (texture != null ? " " + texture : "") + "]";
    }

    /** Builder of a {@link Celestial} override. Every setter validates its arguments right away. */
    public static final class Builder {
        private final Body body;
        private Mode mode = Mode.VANILLA;
        private String texture;
        private Float size;
        private float aspect = 1, opacity = 1, intensity = 1, rotation, spin, weather = 1, disc = .5f, fps = 8,
            period = 24000, offset, inclination, fixedAzimuth, fixedElevation = 45;
        private int color = 0xffffffff, frames = 1, columns = 4, rows = 2, priority;
        private boolean smooth, blendFrames;
        private Orbit orbit = Orbit.VANILLA;
        private Phases phases;
        private Blend blend = Blend.ADDITIVE;
        private Emission emission;
        private final EnumMap<Param, String> tracks = new EnumMap<>(Param.class);
        private String weightPhase;

        private Builder(Body body) { this.body = body; }

        /** Hides the body (mode {@link Mode#HIDDEN}). */
        public Builder hidden() { mode = Mode.HIDDEN; texture = null; return this; }

        /** Keeps or restores the vanilla body (mode {@link Mode#VANILLA}). */
        public Builder vanilla() { mode = Mode.VANILLA; texture = null; return this; }

        /**
         * Replaces the body with a PNG of an addon ({@code namespace:textures/....png}; mode {@link Mode#REPLACE}).
         * Lay it out like the vanilla texture for a drop-in look: the visible disc in the middle half of a sun image, a
         * 4 × 2 phase sheet for a moon (or set {@link #phases}). A missing texture falls back to the vanilla body with
         * one warning in the log, never to a missing-texture checkerboard.
         */
        public Builder texture(String location) {
            if (location == null || !TEXTURE.matcher(location).matches())
                throw new IllegalArgumentException("Expected a PNG resource location (namespace:path.png): " + location);
            texture = location;
            mode = Mode.REPLACE;
            return this;
        }

        /** Angular size, degrees, 0..{@value #MAX_SIZE}: full width of the texture quad (the vanilla quad by default). */
        public Builder size(float degrees) { size = range("size", degrees, 0, MAX_SIZE); return this; }

        /** Width over height of the quad, 0.1..10 (1 by default). */
        public Builder aspect(float ratio) { aspect = range("aspect", ratio, .1f, 10); return this; }

        /** Tint multiplied into the texture, ARGB (alpha ignored; white by default). */
        public Builder color(int argb) { color = argb; return this; }

        /** Opacity, 0..1 (1 by default). */
        public Builder opacity(float value) { opacity = range("opacity", value, 0, 1); return this; }

        /** Brightness multiplier, linear light, 0..{@value #MAX_INTENSITY} (1 by default: the texture as painted). */
        public Builder intensity(float value) { intensity = range("intensity", value, 0, MAX_INTENSITY); return this; }

        /** Roll about the line of sight, degrees, -3600..3600. */
        public Builder rotation(float degrees) { rotation = range("rotation", degrees, -3600, 3600); return this; }

        /** Spin, degrees per second, -720..720; stops with motion effects off. */
        public Builder spin(float degreesPerSecond) { spin = range("spin", degreesPerSecond, -720, 720); return this; }

        /** How much rain dims the body, 0..1 (1 = vanilla, gone in full rain; 0 = shines through storms). */
        public Builder weather(float response) { weather = range("weather", response, 0, 1); return this; }

        /**
         * Radius of the visible disc inside the texture, fraction of the half-size, 0.05..1 (0.5 by default): where the
         * emission core is centered and where the halo starts.
         */
        public Builder disc(float fraction) { disc = range("disc", fraction, .05f, 1); return this; }

        /** Vertical animated sheet of {@code count} frames (top first) at {@code fps}; a {@link Param#FRAME} track replaces the clock. */
        public Builder frames(int count, float fps) {
            if (count < 1 || count > 256) throw new IllegalArgumentException("frames must be within 1..256");
            frames = count;
            this.fps = range("fps", fps, 0, 60);
            return this;
        }

        /** Blends neighboring frames of the sheet (false by default). */
        public Builder blendFrames(boolean value) { blendFrames = value; return this; }

        /** Linear texture filtering for painted, high-resolution textures (false by default: nearest, like vanilla). */
        public Builder smooth(boolean value) { smooth = value; return this; }

        /** On the vanilla orbit (default). */
        public Builder vanillaOrbit() { orbit = Orbit.VANILLA; return this; }

        /**
         * A custom great-circle orbit on the client's day clock: one turn every {@code periodTicks} (1..2 400 000; the
         * vanilla day is 24 000), shifted by {@code offsetDegrees} (0 = at the zenith at day time 6000). The game's time
         * does not change.
         */
        public Builder orbit(float periodTicks, float offsetDegrees) {
            period = range("period", periodTicks, 1, 2_400_000);
            offset = range("offset", offsetDegrees, -3600, 3600);
            orbit = Orbit.CUSTOM;
            return this;
        }

        /** Inclination of a custom orbit, degrees, -90..90 (tilts the plane toward the south when positive). */
        public Builder inclination(float degrees) { inclination = range("inclination", degrees, -90, 90); return this; }

        /** A fixed spot on the sky: azimuth and elevation, degrees ({@link Sky.Direction#of} convention). */
        public Builder fixed(float azimuth, float elevation) {
            fixedAzimuth = range("azimuth", azimuth, -360, 360);
            fixedElevation = range("elevation", elevation, -90, 90);
            orbit = Orbit.FIXED;
            return this;
        }

        /** Moon: the texture is a 4 × 2 sheet like {@code moon_phases.png} (the default of a moon replacement). */
        public Builder vanillaPhases() { phases = Phases.VANILLA; columns = 4; rows = 2; return this; }

        /** Moon: the texture is a {@code columns × rows} sheet (1..8 each, 2..8 cells in total) of custom phases. */
        public Builder phases(int columns, int rows) {
            if (columns < 1 || rows < 1 || columns > 8 || rows > 8 || columns * rows < 2 || columns * rows > 8)
                throw new IllegalArgumentException("A phase sheet has 2..8 cells (columns and rows within 1..8)");
            phases = Phases.CUSTOM;
            this.columns = columns;
            this.rows = rows;
            return this;
        }

        /** One still image, the same every night (the default of a sun replacement). */
        public Builder staticPhase() { phases = Phases.STATIC; return this; }

        /** Composition over the sky ({@link Blend#ADDITIVE} by default). */
        public Builder blend(Blend value) { blend = Objects.requireNonNull(value, "blend"); return this; }

        /**
         * Emissive appearance through the {@link Emission} API, measured radially from the center of the disc: the core
         * (width = fraction of the disc radius), the inner/outer halo past the disc edge ({@code spread} in disc radii),
         * the body (the texture), white-hot and the hue-preserving tone; the gradient tints from the center outward and
         * {@code backdrop} darkens the sky behind the disc. Not used here: {@code along}, {@code across},
         * {@code offset} and the selective bloom (trails only).
         */
        public Builder emission(Emission value) { emission = Objects.requireNonNull(value, "emission"); return this; }

        /** Precedence among overrides of the same body, 0..100 (0 by default; higher first). */
        public Builder priority(int value) {
            if (value < 0 || value > 100) throw new IllegalArgumentException("priority must be within 0..100");
            priority = value;
            return this;
        }

        /** Takes {@code param} from a track of the effect's timeline instead of the constant (clamped to its range). */
        public Builder track(Param param, String track) {
            Objects.requireNonNull(param, "param");
            checkName(track, "track");
            if (tracks.putIfAbsent(param, track) != null)
                throw new IllegalArgumentException("Parameter already bound to a track: " + param);
            return this;
        }

        /** Multiplies the override weight by the weight of a timeline phase (0 outside it). */
        public Builder weightPhase(String phase) {
            checkName(phase, "phase");
            if (weightPhase != null) throw new IllegalArgumentException("Weight phase already defined");
            weightPhase = phase;
            return this;
        }

        /** Immutable override. Tracks and phase are checked against the timeline at registration. */
        public Celestial build() { return new Celestial(this); }

        private static float range(String what, float value, float min, float max) {
            if (!(value >= min && value <= max))
                throw new IllegalArgumentException(what + " must be within " + min + ".." + max);
            return value;
        }

        private static void checkName(String name, String kind) {
            if (name == null || !NAME.matcher(name).matches())
                throw new IllegalArgumentException("Invalid " + kind + " name (expected [a-z0-9_], up to 64): " + name);
        }
    }
}
