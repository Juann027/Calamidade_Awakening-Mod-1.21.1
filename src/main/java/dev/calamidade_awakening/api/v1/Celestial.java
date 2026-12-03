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
 * <p><b>Surface, luminosity and order (0.16.2).</b> How much a replacement hides what is behind it
 * ({@link Builder#surface surface}: 0 = pure added light like the vanilla bodies, 1 = a solid body) is independent from
 * how much light it brings ({@link Builder#intensity intensity}, {@link Builder#emission emission}). A body with a
 * surface is drawn among the engine's sky objects at its {@link Builder#order order} (default
 * {@value #DEFAULT_SOLID_ORDER}: in front of nebulae and star fields, behind images), so it really occludes the vanilla
 * stars and the addon star fields behind it; a purely additive body stays at the vanilla stage, under the vanilla stars,
 * exactly as before. Textures keep the vanilla nearest filtering by default, so square pixel-art bodies stay crisp;
 * painted textures ask for {@link SkyImage.Filter#SMOOTH} ({@link Builder#filter}). Square, round ({@link SkySilhouette#DISC},
 * a clean analytic outline at any size) and arbitrary textured silhouettes are all supported.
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
    /**
     * Draw order of a replacement with a surface when none is given (0.16.2): after the nebulae (100) and the star
     * fields (200), before the images (300), so a solid body hides the stars behind it.
     */
    public static final int DEFAULT_SOLID_ORDER = 250;
    /** {@link #order()} of a replacement drawn at the vanilla celestial stage, under the vanilla stars (0.16.2). */
    public static final int STAGE_ORDER = Integer.MIN_VALUE;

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
        /** Added to the sky, like the vanilla sun and moon (default): dark texels are transparent; surface 0. */
        ADDITIVE,
        /** Covers the sky by the texture alpha, then adds its light: dark or opaque bodies (a black moon); surface 1. */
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
        FRAME(0, 4096),
        /** Surface opacity, 0..1 (0.16.2): how much the body hides what is behind it, independent of its light. */
        SURFACE(0, 1);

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
     * @param surface   surface opacity, 0..1 (0.16.2), or NaN to use the override's constant {@link #surface()}
     */
    public record State(float weight, float size, float opacity, float intensity, float rotation, float orbit,
                        float azimuth, float elevation, float frame, float surface) {
        /** 0.16.1 shape: the surface comes from the override's constant. */
        public State(float weight, float size, float opacity, float intensity, float rotation, float orbit,
                     float azimuth, float elevation, float frame) {
            this(weight, size, opacity, intensity, rotation, orbit, azimuth, elevation, frame, Float.NaN);
        }

        /** Surface opacity to draw with: this state's value, or {@code fallback} when it is NaN. */
        public float surfaceOr(float fallback) { return Float.isNaN(surface) ? fallback : surface; }
    }

    private final Body body;
    private final Mode mode;
    private final String texture;
    private final float size, aspect, opacity, intensity, rotation, spin, weather, disc, fps, period, offset, inclination,
        fixedAzimuth, fixedElevation;
    private final int color, frames, columns, rows, priority;
    private final boolean blendFrames;
    private final SkyImage.Filter filter;
    private final SkySilhouette silhouette;
    private final float surface;
    private final int order;
    private final Orbit orbit;
    private final Phases phases;
    private final Blend blend;
    private final Emission emission;
    private final Map<Param, String> tracks;
    private final Solid solid;
    private final String weightPhase;

    private Celestial(Builder b) {
        body = b.body; mode = b.mode; texture = b.texture;
        size = b.size != null ? b.size : body == Body.SUN ? VANILLA_SUN_SIZE : VANILLA_MOON_SIZE;
        aspect = b.solid != null ? 1 : b.aspect; opacity = b.opacity; intensity = b.intensity; rotation = b.rotation; spin = b.spin;
        weather = b.weather; disc = b.solid != null && !b.discSet ? 1 : b.disc; fps = b.fps; period = b.period; offset = b.offset; inclination = b.inclination;
        fixedAzimuth = b.fixedAzimuth; fixedElevation = b.fixedElevation; color = b.color; frames = b.frames;
        columns = b.columns; rows = b.rows; priority = b.priority; filter = b.filter; blendFrames = b.blendFrames;
        orbit = b.orbit; blend = b.blend; emission = b.emission; silhouette = b.silhouette;
        surface = b.surface != null ? b.surface : blend == Blend.ALPHA || b.solid != null ? 1 : 0;
        order = b.order != null ? b.order : surface > 0 || b.tracks.containsKey(Param.SURFACE) ? DEFAULT_SOLID_ORDER : STAGE_ORDER;
        phases = b.solid != null ? Phases.STATIC : b.phases != null ? b.phases : body == Body.MOON ? Phases.VANILLA : Phases.STATIC;
        if (mode == Mode.REPLACE && texture == null) throw new IllegalStateException("A replacement needs a texture");
        if (phases != Phases.STATIC && body != Body.MOON)
            throw new IllegalStateException("Lunar phases only apply to the moon");
        if (phases != Phases.STATIC && frames > 1)
            throw new IllegalStateException("A phase sheet cannot also be an animated sheet: use Phases.STATIC with frames");
        tracks = Collections.unmodifiableMap(new EnumMap<>(b.tracks));
        weightPhase = b.weightPhase;
        solid = b.solid;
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
    /** True for linear texture filtering (false, the default: nearest, like the vanilla pixel-art bodies). */
    public boolean smooth() { return filter == SkyImage.Filter.SMOOTH; }
    /** Texture filtering (0.16.2; {@link SkyImage.Filter#PIXEL} by default, like vanilla). */
    public SkyImage.Filter filter() { return filter; }
    /** Outline of the body (0.16.2; {@link SkySilhouette#TEXTURE} by default). */
    public SkySilhouette silhouette() { return silhouette; }
    /**
     * Surface opacity, 0..1 (0.16.2): how much the texture's opaque pixels hide the sky, stars and objects behind the
     * body; its light (texture × intensity, emission) is added either way. 0 for {@link Blend#ADDITIVE}, 1 for
     * {@link Blend#ALPHA} unless set.
     */
    public float surface() { return surface; }
    /**
     * Draw order among the engine's sky objects (0.16.2), or {@link #STAGE_ORDER} when the replacement is drawn at the
     * vanilla celestial stage (under the vanilla stars).
     */
    public int order() { return order; }
    /** True when the replacement is drawn at the vanilla celestial stage rather than among the sky objects (0.16.2). */
    public boolean atStage() { return order == STAGE_ORDER; }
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
        return !tracks.isEmpty() || weightPhase != null || emission != null && !emission.tracks().isEmpty()
            || solid != null && solid.animated();
    }

    /**
     * Analytical solid body of this replacement (0.16.9), or null for the flat textured quad. With a solid the texture
     * is the body's surface map ({@link Solid.Surface#TEXTURE}), phases come from the illumination geometry (the moon's
     * phase sheet is not used), the body fills {@link #size()} ({@code disc} defaults to 1) and it is solid
     * ({@code surface} 1, drawn among the sky objects).
     */
    public Solid solid() { return solid; }

    /**
     * Checks that every track and the phase this override reads exist in {@code timeline}, which may be null only when
     * nothing is {@link #animated() animated}. Called by {@link Effects#celestial}.
     */
    public void validate(Timeline timeline) {
        if (emission != null) emission.validate(timeline);
        if (solid != null) solid.validate(timeline);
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
            frameTrack == null ? Float.NaN : Param.FRAME.clamp(timeline.value(frameTrack)), value(Param.SURFACE, surface, timeline));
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
        private boolean blendFrames;
        private SkyImage.Filter filter = SkyImage.Filter.PIXEL;
        private SkySilhouette silhouette = SkySilhouette.TEXTURE;
        private Float surface;
        private Integer order;
        private Orbit orbit = Orbit.VANILLA;
        private Phases phases;
        private Blend blend = Blend.ADDITIVE;
        private Emission emission;
        private final EnumMap<Param, String> tracks = new EnumMap<>(Param.class);
        private String weightPhase;
        private Solid solid;
        private boolean discSet;

        private Builder(Body body) { this.body = body; }

        /** Hides the body (mode {@link Mode#HIDDEN}). */
        public Builder hidden() { mode = Mode.HIDDEN; texture = null; solid = null; return this; }

        /** Keeps or restores the vanilla body (mode {@link Mode#VANILLA}). */
        public Builder vanilla() { mode = Mode.VANILLA; texture = null; solid = null; return this; }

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
        public Builder disc(float fraction) { disc = range("disc", fraction, .05f, 1); discSet = true; return this; }

        /** Vertical animated sheet of {@code count} frames (top first) at {@code fps}; a {@link Param#FRAME} track replaces the clock. */
        public Builder frames(int count, float fps) {
            if (count < 1 || count > 256) throw new IllegalArgumentException("frames must be within 1..256");
            frames = count;
            this.fps = range("fps", fps, 0, 60);
            return this;
        }

        /** Blends neighboring frames of the sheet (false by default). */
        public Builder blendFrames(boolean value) { blendFrames = value; return this; }

        /**
         * Linear ({@code true}, for painted textures) or nearest ({@code false}, the default: pixel art like the vanilla
         * bodies) texture filtering; the same as {@link #filter}.
         */
        public Builder smooth(boolean value) { filter = value ? SkyImage.Filter.SMOOTH : SkyImage.Filter.PIXEL; return this; }

        /**
         * Texture filtering (0.16.2): {@link SkyImage.Filter#PIXEL} (default, like vanilla) keeps square pixel-art bodies
         * crisp at any size; {@link SkyImage.Filter#SMOOTH} for painted textures (no staircase when enlarged).
         */
        public Builder filter(SkyImage.Filter value) { filter = Objects.requireNonNull(value, "filter"); return this; }

        /**
         * Outline of the body (0.16.2): {@link SkySilhouette#DISC} clips the texture to an antialiased circle of the
         * {@link #disc} radius, crisp at any size; {@link SkySilhouette#TEXTURE} (default) keeps the texture alpha.
         */
        public Builder silhouette(SkySilhouette value) { silhouette = Objects.requireNonNull(value, "silhouette"); return this; }

        /**
         * Surface opacity, 0..1 (0.16.2): how much the texture's opaque pixels hide what is behind the body (sky,
         * vanilla stars, star fields, nebulae), independent of its light. 0 = added light only (like vanilla), 1 = a solid
         * body (a dark planet stays dark over a starry sky), between = a translucent body. Default: 0 with
         * {@link Blend#ADDITIVE}, 1 with {@link Blend#ALPHA}. A body with a surface is drawn among the sky objects (see
         * {@link #order}).
         */
        public Builder surface(float value) { surface = range("surface", value, 0, 1); return this; }

        /**
         * Draw order among the engine's sky objects, -1000..1000 (0.16.2): nebulae 100, star fields 200, images 300 by
         * default; lower is drawn first (behind). Default: {@value #DEFAULT_SOLID_ORDER} for a body with a surface, the
         * vanilla stage otherwise. Setting it on an additive body moves it in front of the vanilla stars too.
         */
        public Builder order(int value) {
            if (value < -1000 || value > 1000) throw new IllegalArgumentException("order must be within -1000..1000");
            order = value;
            return this;
        }

        /** Draws the replacement at the vanilla celestial stage, under the vanilla stars, like 0.16.1 (0.16.2). */
        public Builder stage() { order = STAGE_ORDER; return this; }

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
         * {@code backdrop} darkens the sky behind the disc. Since 0.16.2 {@code across} is a radial profile from the disc
         * center (curve at 0.5) to its edge (curve at 1): {@code across(Trail.Curve.points(1, .2f, 0, 0, 0, .2f, 1))}
         * lights only the limb (a glowing rim). Not used here: {@code along}, {@code offset} and the selective bloom.
         */
        public Builder emission(Emission value) { emission = Objects.requireNonNull(value, "emission"); return this; }

        /**
         * Draws the replacement as an analytical solid body (0.16.9; see {@link Solid}). Switches a hidden or vanilla
         * override to a replacement; without a {@link #texture texture} the surface is the solid's own colors (a plain
         * white map). The body fills {@link #size} unless {@link #disc} is set, is solid (surface 1, drawn among the sky
         * objects) and gets its phases from the illumination.
         */
        public Builder solid(Solid value) {
            solid = Objects.requireNonNull(value, "solid");
            if (texture == null) texture = Solid.PLAIN_TEXTURE;
            mode = Mode.REPLACE;
            return this;
        }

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

    // ------------------------------------------------------------------------------------------------ 0.16.9 solids

    /**
     * Analytical solid body (0.16.9, Advanced Celestial Rendering): optional three-dimensional rendering of a celestial
     * body — a sphere, a block-like cube or a flattened ellipsoid — evaluated per pixel by an analytic ray intersection
     * on the body's own quad (no mesh, no extra pass, no framebuffer), with directional illumination, phases,
     * procedural or textured surfaces, rotating clouds, emissive regions, atmospheric rim and halo, analytic rings and
     * stellar activity. One descriptor shared by the two hosts that already draw celestial bodies:
     *
     * <ul>
     * <li>{@link Celestial.Builder#solid} — the replacement sun or moon (keeps precedence, orbits, weights, eclipses);</li>
     * <li>{@link SkyImage.Builder#solid} and {@link SkyImage#body} — any number of additional bodies, with the
     * {@link SkyMotion} orbits, {@link SkyAnchor} parents, draw order, budgets and coverage of the sky images.</li>
     * </ul>
     *
     * <pre>{@code
     * // A planet lit by the game's sun (phases follow its position), with clouds and a thin blue atmosphere:
     * SkyImage.body(Celestial.Solid.sphere()
     *         .surface(Celestial.Solid.Surface.TERRAIN).colors(0xff1d4f8f, 0xff4f8a3a, 0xffb8a56a, 0xfff2f6ff)
     *         .light(SkyAnchor.sun()).ambient(.04f).tilt(20).spin(4)
     *         .clouds(0xffffffff, .45f, 2).atmosphere(0xff7fb6ff, 0xffff9a5a, 1.2f, .25f, .35f)
     *         .build())
     *     .size(14).direction(40, 35).build();
     * // A block-like moon with crisp pixel faces and toon lighting from a fixed direction:
     * SkyImage.of("mymod:textures/sky/moon_block.png").filter(SkyImage.Filter.PIXEL)
     *     .solid(Celestial.Solid.cube().pixels(16).light(-60, 20).toon(3).tilt(25).spin(6).build())
     *     .size(10).build();
     * }</pre>
     *
     * <p><b>Silhouettes.</b> The body's radius is the host's disc radius ({@code disc}); its quad is square and grows to
     * hold rings, halos and flares ({@link #extent()}). Flat discs and arbitrary textured silhouettes stay what they were:
     * an image or replacement without a solid is drawn exactly as before.
     *
     * <p><b>Illumination.</b> A light comes from the game's sun or moon (the replacement when one dominates), from another
     * sky object by id ({@link SkyAnchor#object}), from a fixed direction (optionally on {@link Param#LIGHT_AZIMUTH} /
     * {@link Param#LIGHT_ELEVATION} tracks), from the vanilla lunar calendar ({@link Builder#moonPhaseLight()}), or the
     * body is self-luminous (a star). Phases are not textures: crescent, quarter, gibbous and full appear from the
     * geometry (the angle between the light and the line of sight), so bodies orbiting a parent or sharing one star change
     * coherently. Nothing here changes the world's light, time or weather.
     *
     * <p><b>Cost.</b> Every pixel of the quad pays one analytic intersection; the surface, clouds, emissive regions,
     * atmosphere, ring shadows and stellar activity are gated by a level of detail chosen from the body's apparent size,
     * the quality profile and a per-frame budget (bodies and detailed screen coverage), highest {@link Builder#priority}
     * first. LOW keeps silhouettes, motion and directional light; small distant bodies never pay for surface detail.
     */
    public static final class Solid {
        /** Half edge of a {@link Shape#CUBE}, in body radii (its corners reach {@code √3 × 0.7 ≈ 1.21} radii). */
        public static final float CUBE_HALF = .7f;
        /** Largest {@link Builder#pixels} grid. */
        public static final int MAX_PIXELS = 256;
        /** Largest ring outer radius, body radii. */
        public static final float MAX_RING = 4;
        /** Largest atmospheric halo spread, body radii past the silhouette. */
        public static final float MAX_HALO = 3;
        /** Largest light, glow and atmosphere intensity (linear light). */
        public static final float MAX_INTENSITY = 16;
        /** Plain white 4 × 4 texture of the engine: the surface map of a solid without a texture of its own. */
        public static final String PLAIN_TEXTURE = "calamidade_awakening:textures/sky/solid_plain.png";
        /** How far stellar flares reach past the limb, body radii. */
        public static final float FLARE_REACH = .45f;

        /** Geometry of the body. */
        public enum Shape {
            /** A sphere of radius 1 (the disc). */
            SPHERE,
            /** A block-inspired cube of half edge {@value Solid#CUBE_HALF}, flat-shaded faces. */
            CUBE,
            /** An ellipsoid flattened along its rotation axis ({@link Builder#flattening}). */
            ELLIPSOID
        }

        /** What covers the body. */
        public enum Surface {
            /**
             * The host's texture: an equirectangular map (2:1, north at the top) wrapped around a sphere or ellipsoid, the
             * whole picture on each face of a cube. {@link SkyImage#body} uses a plain white texture: the first
             * {@link Builder#colors color} then paints the body.
             */
            TEXTURE,
            /** Procedural oceans, lands and polar ice (colors: ocean, lowland, highland, ice; {@link Builder#sea}). */
            TERRAIN,
            /** Procedural rock: mottled plains, dark maria and ridges (colors: base, light, maria, ridge). */
            ROCK,
            /** Gas giant: latitude bands with turbulence and oval storms (colors: band A, band B, fine bands, storms). */
            BANDS,
            /** Stellar surface: boiling granulation and spots (colors: hot, cool, spots, unused), usually {@link Builder#selfLit}. */
            STAR
        }

        /** Where the light comes from. */
        public enum Light {
            /** Self-luminous (a star): no terminator, limb darkening only. */
            SELF,
            /** The sun, the moon or another sky object ({@link Builder#light(SkyAnchor)}). */
            ANCHOR,
            /** A fixed world direction ({@link Builder#light(float, float)}), optionally on tracks. */
            FIXED,
            /** The vanilla lunar calendar: full at phase 0, new at phase 4, waxing on the right. */
            MOON_PHASE
        }

        /** Emissive regions drawn independently of the illumination. */
        public enum Glow {
            /** None. */
            NONE,
            /** City lights: on land (TERRAIN) or anywhere else, only on the night side. */
            CITIES,
            /** Lava: bright cracks between plates, everywhere. */
            LAVA,
            /** Magical fissures: thin glowing veins, everywhere. */
            FISSURES,
            /** Animated energy patterns, everywhere. */
            ENERGY
        }

        /** Parameters a timeline track can drive. */
        public enum Param {
            /** Azimuth of a {@link Light#FIXED} light, degrees (absolute). */
            LIGHT_AZIMUTH(-3600, 3600),
            /** Elevation of a {@link Light#FIXED} light, degrees (absolute). */
            LIGHT_ELEVATION(-90, 90),
            /** Ambient light on the dark side, 0..1. */
            AMBIENT(0, 1),
            /** Intensity of the emissive regions (and stellar flares). */
            GLOW(0, MAX_INTENSITY),
            /** Intensity of the atmospheric rim and halo. */
            ATMOSPHERE(0, MAX_INTENSITY),
            /** Surface and stellar activity (turbulence speed, granulation, flares), 0..1. */
            ACTIVITY(0, 1),
            /** Terminator softness, 0..1. */
            TERMINATOR(0, 1),
            /** Cloud coverage, 0..1. */
            CLOUDS(0, 1),
            /** Light intensity multiplier (a star's brightness, a dimming light). */
            LIGHT(0, MAX_INTENSITY);

            /** Smallest accepted value. */
            public final float min;
            /** Largest accepted value. */
            public final float max;

            Param(float min, float max) { this.min = min; this.max = max; }

            /** Clamps a track value into this parameter's range (NaN = the range's lower bound clamped to 0). */
            public float clamp(float value) {
                return Float.isNaN(value) ? Math.clamp(0, min, max) : Math.clamp(value, min, max);
            }
        }

        /**
         * Sampled values of one frame: fixed light direction (degrees), ambient, glow and atmosphere intensities,
         * activity, terminator softness, cloud coverage and light multiplier.
         *
         * @param lightAzimuth   azimuth of a fixed light, degrees
         * @param lightElevation elevation of a fixed light, degrees
         * @param ambient        dark-side ambient, 0..1
         * @param glow           emissive intensity
         * @param atmosphere     atmosphere intensity
         * @param activity       activity, 0..1
         * @param terminator     terminator softness, 0..1
         * @param clouds         cloud coverage, 0..1
         * @param light          light intensity multiplier
         */
        public record State(float lightAzimuth, float lightElevation, float ambient, float glow, float atmosphere,
                            float activity, float terminator, float clouds, float light) {}

        private final Shape shape;
        private final float flattening, tilt, rotation, spin;
        private final float poleAzimuth, poleElevation;
        private final int pixels;
        private final Light light;
        private final SkyAnchor anchor;
        private final float lightAzimuth, lightElevation, proximity;
        private final int lightColor;
        private final float lightIntensity, terminator, ambient;
        private final int ambientColor;
        private final float limb;
        private final int toon;
        private final int terminatorColor;
        private final float terminatorTint;
        private final Surface surface;
        private final int[] colors;
        private final float scale, sea, storms, activity;
        private final int seed, bands;
        private final int cloudColor;
        private final float clouds, cloudSpeed;
        private final Glow glow;
        private final int glowColor;
        private final float glowIntensity;
        private final int atmosphereDay, atmosphereTwilight;
        private final float atmosphereIntensity, rim, halo;
        private final float ringInner, ringOuter, ringOpacity;
        private final int ringColorA, ringColorB;
        private final float flares, pulse, pulsePeriod;
        private final int priority;
        private final Map<Param, String> tracks;

        private Solid(Builder b) {
            shape = b.shape; flattening = b.flattening; tilt = b.tilt; rotation = b.rotation; spin = b.spin; pixels = b.pixels;
            poleAzimuth = b.poleAzimuth; poleElevation = b.poleElevation;
            light = b.light; anchor = b.anchor; lightAzimuth = b.lightAzimuth; lightElevation = b.lightElevation;
            proximity = b.proximity; lightColor = b.lightColor; lightIntensity = b.lightIntensity; terminator = b.terminator;
            ambient = b.ambient; ambientColor = b.ambientColor; limb = b.limb >= 0 ? b.limb : b.light == Light.SELF ? .6f : 0;
            toon = b.toon; terminatorColor = b.terminatorColor; terminatorTint = b.terminatorTint;
            surface = b.surface; colors = b.colors.clone(); scale = b.scale; sea = b.sea; storms = b.storms; activity = b.activity;
            seed = b.seed; bands = b.bands; cloudColor = b.cloudColor; clouds = b.clouds; cloudSpeed = b.cloudSpeed;
            glow = b.glow; glowColor = b.glowColor; glowIntensity = b.glowIntensity;
            atmosphereDay = b.atmosphereDay; atmosphereTwilight = b.atmosphereTwilight; atmosphereIntensity = b.atmosphereIntensity;
            rim = b.rim; halo = b.halo; ringInner = b.ringInner; ringOuter = b.ringOuter; ringOpacity = b.ringOpacity;
            ringColorA = b.ringColorA; ringColorB = b.ringColorB; flares = b.flares; pulse = b.pulse; pulsePeriod = b.pulsePeriod;
            priority = b.priority;
            tracks = Collections.unmodifiableMap(new EnumMap<>(b.tracks));
        }

        /** A sphere. */
        public static Builder sphere() { return new Builder(Shape.SPHERE, 1); }

        /** A block-inspired cube (flat faces; {@link Builder#pixels} sets the texels per face edge). */
        public static Builder cube() { return new Builder(Shape.CUBE, 1); }

        /**
         * An ellipsoid: equatorial radius 1, polar radius {@code polar} (0.3..1; 0.9 is a fast-spinning gas giant).
         * Its rotation axis is the one {@link Builder#tilt} tips.
         */
        public static Builder ellipsoid(float polar) { return new Builder(Shape.ELLIPSOID, range("polar radius", polar, .3f, 1)); }

        /** Geometry. */
        public Shape shape() { return shape; }
        /** Polar radius of an ellipsoid (1 for the other shapes). */
        public float flattening() { return flattening; }
        /** Axial tilt toward the viewer, degrees (positive: the north pole leans toward the camera). */
        public float tilt() { return tilt; }
        /** Starting rotation about the axis, degrees. */
        public float rotation() { return rotation; }
        /** Axial rotation speed, degrees per second (stops with "motion effects" off, like image spin). */
        public float spin() { return spin; }
        /** (0.17.1) True when the rotation axis is fixed in the world ({@link Builder#pole}) instead of tipped toward the viewer. */
        public boolean hasPole() { return !Float.isNaN(poleAzimuth); }
        /** (0.17.1) Azimuth of the world rotation axis, degrees, or NaN (axis tipped toward the viewer by {@link #tilt}). */
        public float poleAzimuth() { return poleAzimuth; }
        /** (0.17.1) Elevation of the world rotation axis, degrees, or NaN. */
        public float poleElevation() { return poleElevation; }
        /** Pixel grid: 0 smooth; otherwise pixels across the diameter (sphere, ellipsoid) or texels per face (cube). */
        public int pixels() { return pixels; }
        /** Light source kind. */
        public Light light() { return light; }
        /** Anchor of an {@link Light#ANCHOR} light, or null. */
        public SkyAnchor anchor() { return anchor; }
        /** Azimuth of a {@link Light#FIXED} light, degrees (also the fallback when an anchor is missing). */
        public float lightAzimuth() { return lightAzimuth; }
        /** Elevation of a {@link Light#FIXED} light, degrees. */
        public float lightElevation() { return lightElevation; }
        /** How close the light source is compared with the body (0 = far away like the sun for the moon, 1 = beside it). */
        public float proximity() { return proximity; }
        /** Light color (ARGB). */
        public int lightColor() { return lightColor; }
        /** Light intensity (linear). */
        public float lightIntensity() { return lightIntensity; }
        /** Terminator softness, 0 (sharp) .. 1 (wide twilight band). */
        public float terminator() { return terminator; }
        /** Ambient light on the dark side, 0..1. */
        public float ambient() { return ambient; }
        /** Ambient color (ARGB). */
        public int ambientColor() { return ambientColor; }
        /** Limb shading (lit bodies) or limb darkening (self-luminous), 0..1. */
        public float limb() { return limb; }
        /** Stylized lighting steps (0 = smooth). */
        public int toon() { return toon; }
        /** Color of the band along the terminator (ARGB). */
        public int terminatorColor() { return terminatorColor; }
        /** Strength of the terminator color band, 0..1. */
        public float terminatorTint() { return terminatorTint; }
        /** Surface kind. */
        public Surface surface() { return surface; }
        /** Surface colors (ARGB, 4 entries; meaning by {@link Surface}). */
        public int[] colors() { return colors.clone(); }
        /** Feature scale of the procedural surface (larger = smaller features). */
        public float scale() { return scale; }
        /** Sea level of {@link Surface#TERRAIN}, 0..1. */
        public float sea() { return sea; }
        /** Storm amount of {@link Surface#BANDS}, 0..1. */
        public float storms() { return storms; }
        /** Surface activity, 0..1. */
        public float activity() { return activity; }
        /** Seed of the procedural surface. */
        public int seed() { return seed; }
        /** Number of latitude bands of {@link Surface#BANDS}. */
        public int bands() { return bands; }
        /** Cloud color (ARGB). */
        public int cloudColor() { return cloudColor; }
        /** Cloud coverage, 0 (none) .. 1. */
        public float clouds() { return clouds; }
        /** Cloud rotation relative to the surface, degrees per second. */
        public float cloudSpeed() { return cloudSpeed; }
        /** Emissive pattern. */
        public Glow glow() { return glow; }
        /** Emissive color (ARGB). */
        public int glowColor() { return glowColor; }
        /** Emissive intensity (linear). */
        public float glowIntensity() { return glowIntensity; }
        /** Atmosphere color on the day side (ARGB). */
        public int atmosphereDay() { return atmosphereDay; }
        /** Atmosphere color along the terminator (ARGB). */
        public int atmosphereTwilight() { return atmosphereTwilight; }
        /** Atmosphere intensity (linear; 0 = no atmosphere). */
        public float atmosphereIntensity() { return atmosphereIntensity; }
        /** Thickness of the atmospheric rim inside the silhouette, 0..1. */
        public float rim() { return rim; }
        /** Spread of the atmospheric halo past the silhouette, body radii. */
        public float halo() { return halo; }
        /** Ring inner radius, body radii (0 = no rings). */
        public float ringInner() { return ringInner; }
        /** Ring outer radius, body radii (0 = no rings). */
        public float ringOuter() { return ringOuter; }
        /** Ring opacity, 0..1. */
        public float ringOpacity() { return ringOpacity; }
        /** First ring color (ARGB). */
        public int ringColorA() { return ringColorA; }
        /** Second ring color (ARGB). */
        public int ringColorB() { return ringColorB; }
        /** True when the body has rings. */
        public boolean rings() { return ringOuter > 0; }
        /** Stellar flares and prominences past the limb, 0..1. */
        public float flares() { return flares; }
        /** Pulsation amplitude (fraction of the size and brightness), 0..0.5. */
        public float pulse() { return pulse; }
        /** Pulsation period, seconds. */
        public float pulsePeriod() { return pulsePeriod; }
        /** Admission priority, 0..100 (higher bodies keep their detail first when the budget is short). */
        public int priority() { return priority; }
        /** Track of a parameter, or null. */
        public String track(Param param) { return tracks.get(Objects.requireNonNull(param)); }
        /** Every track binding. */
        public Map<Param, String> tracks() { return tracks; }
        /** True when a parameter reads the timeline. */
        public boolean animated() { return !tracks.isEmpty(); }
        /** True when the body is self-luminous. */
        public boolean selfLit() { return light == Light.SELF; }
        /** True when the body has an atmosphere. */
        public boolean atmosphere() { return atmosphereIntensity > 0 && (rim > 0 || halo > 0); }

        /**
         * How far the body's quad must reach, in body radii: 1 for a sphere, the cube's corners, the ring's outer edge,
         * the atmospheric halo and the flares (and the pulsation's largest size).
         */
        public float extent() {
            float e = shape == Shape.CUBE ? CUBE_HALF * (float) Math.sqrt(3) : 1;
            if (ringOuter > 0) e = Math.max(e, ringOuter);
            if (atmosphere()) e = Math.max(e, 1 + halo);
            if (flares > 0) e = Math.max(e, 1 + FLARE_REACH);
            return e * 1.02f;
        }

        /** Checks that every track this body reads exists in {@code timeline} (null only when nothing is animated). */
        public void validate(Timeline timeline) {
            if (tracks.isEmpty()) return;
            if (timeline == null)
                throw new IllegalArgumentException("Celestial.Solid reads tracks: register the effect's timeline first");
            tracks.forEach((param, track) -> {
                if (!timeline.hasTrack(track)) throw new IllegalArgumentException("Celestial.Solid " + param + " reads unknown track: " + track);
            });
        }

        /** Values at one moment ({@code timeline} may be null: the constants). */
        public State sample(Timeline.Sampler timeline) {
            return new State(value(Param.LIGHT_AZIMUTH, lightAzimuth, timeline), value(Param.LIGHT_ELEVATION, lightElevation, timeline),
                value(Param.AMBIENT, ambient, timeline), value(Param.GLOW, glowIntensity, timeline),
                value(Param.ATMOSPHERE, atmosphereIntensity, timeline), value(Param.ACTIVITY, activity, timeline),
                value(Param.TERMINATOR, terminator, timeline), value(Param.CLOUDS, clouds, timeline),
                value(Param.LIGHT, lightIntensity, timeline));
        }

        private float value(Param param, float constant, Timeline.Sampler timeline) {
            String track = tracks.get(param);
            return track == null || timeline == null ? constant : param.clamp(timeline.value(track));
        }

        /** Short description for logs: shape, surface and light. */
        @Override public String toString() { return "Celestial.Solid[" + shape + " " + surface + " " + light + "]"; }

        private static float range(String what, float value, float min, float max) {
            if (!(value >= min && value <= max))
                throw new IllegalArgumentException(what + " must be within " + min + ".." + max);
            return value;
        }

        /** Builder of a {@link Solid}; every setter validates its range. */
        public static final class Builder {
            private final Shape shape;
            private final float flattening;
            private float tilt, rotation, spin;
            private float poleAzimuth = Float.NaN, poleElevation = Float.NaN;
            private int pixels;
            private Light light = Light.FIXED;
            private SkyAnchor anchor;
            private float lightAzimuth, lightElevation = 45, proximity;
            private int lightColor = 0xffffffff;
            private float lightIntensity = 1, terminator = .15f, ambient = .03f;
            private int ambientColor = 0xff8090b0;
            private float limb = -1;
            private int toon;
            private int terminatorColor = 0xffff9060;
            private float terminatorTint;
            private Surface surface = Surface.TEXTURE;
            private int[] colors = {0xffffffff, 0xffb0b0b0, 0xff606060, 0xffffffff};
            private float scale = 3, sea = .5f, storms = .5f, activity = .3f;
            private int seed, bands = 7;
            private int cloudColor = 0xffffffff;
            private float clouds, cloudSpeed;
            private Glow glow = Glow.NONE;
            private int glowColor = 0xffffb060;
            private float glowIntensity;
            private int atmosphereDay = 0xff80b0ff, atmosphereTwilight = 0xffff9060;
            private float atmosphereIntensity, rim, halo;
            private float ringInner, ringOuter, ringOpacity;
            private int ringColorA = 0xffd8c8a0, ringColorB = 0xff8a7860;
            private float flares, pulse, pulsePeriod = 4;
            private int priority = 50;
            private final EnumMap<Param, String> tracks = new EnumMap<>(Param.class);

            private Builder(Shape shape, float flattening) { this.shape = shape; this.flattening = flattening; }

            /** Axial tilt toward the viewer, degrees (−90..90; positive shows the north pole). */
            public Builder tilt(float degrees) { tilt = range("tilt", degrees, -90, 90); return this; }

            /**
             * (0.17.1) Independent orientation: the rotation axis points to a fixed world direction (azimuth 0..360,
             * elevation −90..90, in sky coordinates) instead of being tipped toward the viewer, so the body keeps its
             * orientation as the camera moves around it, and {@link #spin} turns it about that axis. {@link #tilt} is then
             * ignored. Bodies of a {@link CinematicScene} always use their object's orientation instead.
             */
            public Builder pole(float azimuth, float elevation) {
                poleAzimuth = range("pole azimuth", azimuth, -360, 360);
                poleElevation = range("pole elevation", elevation, -90, 90);
                return this;
            }

            /** Starting rotation about the axis, degrees (−3600..3600). */
            public Builder rotation(float degrees) { rotation = range("rotation", degrees, -3600, 3600); return this; }

            /** Axial rotation, degrees per second (−720..720; on the host's clock, stopped with "motion effects" off). */
            public Builder spin(float degreesPerSecond) { spin = range("spin", degreesPerSecond, -720, 720); return this; }

            /**
             * Pixel-art look: {@code 0} smooth (default); otherwise a pixel grid of {@code count} pixels across a sphere's or
             * ellipsoid's diameter (crisp stepped silhouette and shading), or {@code count} texels per cube face edge
             * (block-like faces). 2..{@value Solid#MAX_PIXELS}.
             */
            public Builder pixels(int count) {
                if (count != 0 && (count < 2 || count > MAX_PIXELS)) throw new IllegalArgumentException("pixels must be 0 or 2.." + MAX_PIXELS);
                pixels = count;
                return this;
            }

            /** Self-luminous (a star): no terminator; {@link #limb} darkens the edge (default 0.6). */
            public Builder selfLit() { light = Light.SELF; anchor = null; return this; }

            /**
             * Lit by the sun, the moon (the replacements when they dominate) or another sky object by id. A missing anchor
             * (no sun in the dimension, unknown id) falls back to the fixed direction ({@link #light(float, float)}).
             */
            public Builder light(SkyAnchor source) {
                anchor = Objects.requireNonNull(source, "source");
                light = Light.ANCHOR;
                return this;
            }

            /** Lit from a fixed world direction ({@link Sky.Direction#of} convention, degrees). */
            public Builder light(float azimuth, float elevation) {
                lightAzimuth = range("light azimuth", azimuth, -3600, 3600);
                lightElevation = range("light elevation", elevation, -90, 90);
                light = Light.FIXED;
                anchor = null;
                return this;
            }

            /** Phases from the vanilla lunar calendar (a solid moon that follows the game's moon phase). */
            public Builder moonPhaseLight() { light = Light.MOON_PHASE; anchor = null; return this; }

            /**
             * Distance of an anchored light compared with the body: 0 (default) a far source like the sun for the moon —
             * the phase follows the angle between the source and the body on the sky; 1 the source sits beside the body —
             * light then comes from the source's side of the sky. 0..1.
             */
            public Builder proximity(float value) { proximity = range("proximity", value, 0, 1); return this; }

            /** Light color and intensity (linear, 0..16; for a self-luminous body its brightness). */
            public Builder lightColor(int argb, float intensity) {
                lightColor = argb;
                lightIntensity = range("light intensity", intensity, 0, MAX_INTENSITY);
                return this;
            }

            /** Terminator softness: 0 sharp (airless body) .. 1 wide twilight band. Default 0.15. */
            public Builder terminator(float softness) { terminator = range("terminator", softness, 0, 1); return this; }

            /** Ambient light on the dark side (earthshine), 0..1. Default 0.03. */
            public Builder ambient(float value) { ambient = range("ambient", value, 0, 1); return this; }

            /** Ambient light and its color. */
            public Builder ambient(float value, int argb) { ambient(value); ambientColor = argb; return this; }

            /** Limb shading of a lit body or limb darkening of a star, 0..1. */
            public Builder limb(float value) { limb = range("limb", value, 0, 1); return this; }

            /** Stylized lighting in {@code steps} flat bands (0 = smooth, 1..8). */
            public Builder toon(int steps) {
                if (steps < 0 || steps > 8) throw new IllegalArgumentException("toon steps must be within 0..8");
                toon = steps;
                return this;
            }

            /** Color ramp along the terminator (sunset band), strength 0..1. */
            public Builder terminatorTint(int argb, float strength) {
                terminatorColor = argb;
                terminatorTint = range("terminator tint", strength, 0, 1);
                return this;
            }

            /** Surface kind (default {@link Surface#TEXTURE}). */
            public Builder surface(Surface value) { surface = Objects.requireNonNull(value, "surface"); return this; }

            /** Surface colors (ARGB, 1..4; missing entries repeat the last). Meaning by {@link Surface}. */
            public Builder colors(int... argb) {
                if (argb == null || argb.length < 1 || argb.length > 4) throw new IllegalArgumentException("Expected 1..4 colors");
                for (int i = 0; i < 4; i++) colors[i] = argb[Math.min(i, argb.length - 1)];
                return this;
            }

            /** Feature scale of the procedural surface (0.25..64; default 3). */
            public Builder scale(float value) { scale = range("scale", value, .25f, 64); return this; }

            /** Seed of the procedural surface. */
            public Builder seed(int value) { seed = value; return this; }

            /** Sea level of {@link Surface#TERRAIN}, 0..1 (default 0.5). */
            public Builder sea(float value) { sea = range("sea", value, 0, 1); return this; }

            /** Latitude bands of {@link Surface#BANDS}, 1..32 (default 7). */
            public Builder bands(int count) {
                if (count < 1 || count > 32) throw new IllegalArgumentException("bands must be within 1..32");
                bands = count;
                return this;
            }

            /** Storms of {@link Surface#BANDS}, 0..1 (default 0.5). */
            public Builder storms(float value) { storms = range("storms", value, 0, 1); return this; }

            /** Surface activity: turbulence speed, stellar boiling and flares, 0..1 (default 0.3). */
            public Builder activity(float value) { activity = range("activity", value, 0, 1); return this; }

            /** A cloud layer: color, coverage 0..1 and its own rotation relative to the surface (degrees per second, ±720). */
            public Builder clouds(int argb, float coverage, float degreesPerSecond) {
                cloudColor = argb;
                clouds = range("cloud coverage", coverage, 0, 1);
                cloudSpeed = range("cloud speed", degreesPerSecond, -720, 720);
                return this;
            }

            /** Emissive regions independent of the light: pattern, color and intensity (0..16). */
            public Builder glow(Glow pattern, int argb, float intensity) {
                glow = Objects.requireNonNull(pattern, "pattern");
                glowColor = argb;
                glowIntensity = range("glow intensity", intensity, 0, MAX_INTENSITY);
                return this;
            }

            /**
             * Atmosphere: day color, twilight color (along the terminator), intensity (0..16), rim thickness inside the
             * silhouette (0..1) and halo spread past it (0..{@value Solid#MAX_HALO} radii). Lit by the same light: bright on
             * the day side, reddened at the terminator and glowing all around when the light is behind the body.
             */
            public Builder atmosphere(int dayArgb, int twilightArgb, float intensity, float rim, float halo) {
                atmosphereDay = dayArgb;
                atmosphereTwilight = twilightArgb;
                atmosphereIntensity = range("atmosphere intensity", intensity, 0, MAX_INTENSITY);
                this.rim = range("rim", rim, 0, 1);
                this.halo = range("halo", halo, 0, MAX_HALO);
                return this;
            }

            /**
             * Analytic rings in the body's equatorial plane: inner and outer radius (body radii, 1..{@value Solid#MAX_RING},
             * inner below outer), two colors and opacity 0..1. Drawn with the body in one quad: the far half passes behind
             * it, the near half in front; on HIGH and above the body shadows the rings and the rings shadow the body.
             */
            public Builder rings(float inner, float outer, int colorA, int colorB, float opacity) {
                ringInner = range("ring inner radius", inner, 1, MAX_RING);
                ringOuter = range("ring outer radius", outer, 1, MAX_RING);
                if (ringOuter <= ringInner) throw new IllegalArgumentException("The ring outer radius must exceed the inner one");
                ringColorA = colorA;
                ringColorB = colorB;
                ringOpacity = range("ring opacity", opacity, 0, 1);
                return this;
            }

            /** Stellar flares and prominences past the limb (glow color), 0..1; HIGH and above. */
            public Builder flares(float amount) { flares = range("flares", amount, 0, 1); return this; }

            /** Pulsation of size and brightness: amplitude 0..0.5 and period 0.1..600 seconds. */
            public Builder pulse(float amplitude, float periodSeconds) {
                pulse = range("pulse amplitude", amplitude, 0, .5f);
                pulsePeriod = range("pulse period", periodSeconds, .1f, 600);
                return this;
            }

            /** Admission priority 0..100 (default 50): higher keeps its detail first under the budget. */
            public Builder priority(int value) {
                if (value < 0 || value > 100) throw new IllegalArgumentException("priority must be within 0..100");
                priority = value;
                return this;
            }

            /** Drives a parameter with a timeline track of the host effect (profiles are constant). */
            public Builder track(Param param, String track) {
                Objects.requireNonNull(param, "param");
                Celestial.Builder.checkName(track, "track");
                if (tracks.putIfAbsent(param, track) != null)
                    throw new IllegalArgumentException("Parameter already bound to a track: " + param);
                return this;
            }

            /** Immutable body. */
            public Solid build() { return new Solid(this); }
        }
    }
}
