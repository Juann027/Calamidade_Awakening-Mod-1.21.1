package dev.calamidade_awakening.api.v1;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A three-dimensional {@link Model} shown as a sky object (0.17.0): stations, satellites, artificial planets, floating
 * temples, colossal creatures, machinery, rotating portals. It joins the existing sky composition: it has an angular
 * size and a sky direction, moves with {@link SkyMotion} (orbits, following, satellites) and can be followed by other
 * sky objects ({@link SkyAnchor#object}, or one of its bones with {@link SkyAnchor#socket}); it is lit by a
 * {@link SkyAnchor} or a fixed direction, reacts to daylight, weather, the Atmosphere veil, darkening and the horizon
 * like every sky image, and takes its place in the drawing order with {@link Builder#order order}. Pure Java, no
 * Minecraft types. Nothing is loaded or drawn unless an addon attaches a model ({@link Effects#models},
 * {@link SkyProfile.StateBuilder#models}).
 *
 * <p><b>Visual only.</b> A sky model is a picture of an object at infinity: no entity, collision, chunk or world
 * position exists. Its size is angular (the bounding sphere of its rest pose subtends {@link Builder#size size}
 * degrees); its bones are sky <i>directions</i>. World effects that should leave a bone use
 * {@link Point#skySocket}, which turns the direction into a point at an explicit distance from the camera.
 *
 * <p><b>Orientation.</b> {@link Facing#VIEWER} (default) turns the model's front (Blockbench north, −z) toward the
 * viewer with its top toward the zenith, wherever it is in the sky; {@link Facing#WORLD} keeps the model's axes on the
 * object frame (world axes, or the orbit's frame with a {@link SkyMotion}), so an orbiting station shows its sides as it
 * travels; {@link Facing#PATH} points the front where it moves. Then {@link Builder#orientation yaw, pitch, roll} and
 * {@link Builder#spin spin}.
 *
 * <p><b>Level of detail.</b> Below {@link Builder#lod reducedBelow} pixels the animation updates at a quarter rate;
 * below {@code fallbackBelow} pixels, while loading, after a load failure or when the profile's model budget is spent,
 * the {@link Builder#fallback(SkyImpostor) fallback} (an authored {@link SkyImpostor} or {@link SkyImage}) is drawn in the
 * model's place, direction and size; without a fallback the model is simply not drawn then.
 *
 * <pre>{@code
 * static final SkyModel SATELLITE = SkyModel.of(SAT_MODEL).id("sat").size(6)
 *     .motion(SkyMotion.orbit(120).inclination(30).build()).facing(SkyModel.Facing.WORLD)
 *     .animate(Model.Animation.loop("spin").build()).light(SkyAnchor.sun()).build();
 * Effects.models(ID, SATELLITE);   // after register and timeline
 * }</pre>
 */
public final class SkyModel {
    /** Most sky models per effect or profile state. */
    public static final int MAX_PER_EFFECT = 4;
    /** Most animations playing at once on one model. */
    public static final int MAX_ANIMATIONS = 4;
    /** Opacity below which a model is not drawn. */
    public static final float ACTIVE_OPACITY = 1e-3f;
    /** Default draw order: with the images (in front of nebulae and stars). */
    public static final int DEFAULT_ORDER = SkyImage.DEFAULT_ORDER;
    /** Largest angular diameter, degrees. */
    public static final float MAX_SIZE = 160;

    /** How the model is oriented. */
    public enum Facing {
        /** Front toward the viewer, top toward the zenith (camera-relative, like a celestial body). */
        VIEWER,
        /** Axes fixed on the object frame: world axes, or the frame of its {@link SkyMotion}. */
        WORLD,
        /** Front along the direction of motion (from the azimuth and elevation tracks or the motion); else VIEWER. */
        PATH
    }

    /** How the model is lit. */
    public enum Lighting {
        /** By the sun as drawn (default). */
        SUN,
        /** By a {@link SkyAnchor} (sun, moon, or a sky image by id). */
        ANCHOR,
        /** By a fixed world direction. */
        DIRECTION,
        /** Not shaded: every lit material shows its texture at full brightness. */
        UNLIT
    }

    /** Numeric parameters that can follow a timeline track, each with its clamp range. */
    public enum Param {
        /** Degrees added to the azimuth. */
        AZIMUTH(-3600, 3600),
        /** Degrees added to the elevation (the sum is clamped to ±90). */
        ELEVATION(-180, 180),
        /** Angular diameter, degrees (replaces it). */
        SIZE(0, MAX_SIZE),
        /** Yaw, degrees (replaces it). */
        YAW(-3600, 3600),
        /** Pitch, degrees (replaces it). */
        PITCH(-90, 90),
        /** Roll, degrees (replaces it). */
        ROLL(-3600, 3600),
        /** Opacity multiplier, 0..1. */
        OPACITY(0, 1),
        /** Brightness multiplier, 0..16 (replaces it). */
        BRIGHTNESS(0, 16),
        /** Directional light intensity, 0..16 (replaces it). */
        LIGHT(0, 16),
        /** Emission multiplier of every material, 0..16. */
        EMISSION(0, 16);

        /** Smallest and largest value. */
        public final float min, max;

        Param(float min, float max) { this.min = min; this.max = max; }

        /** Clamps a value into this parameter's range; NaN becomes the value closest to 0. */
        public float clamp(float value) {
            return Float.isNaN(value) ? Math.clamp(0, min, max) : Math.clamp(value, min, max);
        }
    }

    /**
     * A sky model resolved at one moment.
     *
     * @param opacity    effective opacity, 0..1
     * @param brightness brightness multiplier, 0..16
     * @param azimuth    degrees (tracks added)
     * @param elevation  degrees, −90..90
     * @param size       angular diameter, degrees
     * @param yaw        degrees
     * @param pitch      degrees
     * @param roll       degrees
     * @param light      directional light intensity, 0..16
     * @param emission   emission multiplier, 0..16
     */
    public record State(float opacity, float brightness, double azimuth, double elevation, float size, float yaw, float pitch,
                        float roll, float light, float emission) {
        /** True when the model should be drawn. */
        public boolean visible() { return opacity > ACTIVE_OPACITY; }
    }

    private final Model model;
    private final double azimuth, elevation;
    private final float size, yaw, pitch, roll, spin;
    private final Facing facing;
    private final Lighting lighting;
    private final SkyAnchor lightAnchor;
    private final double lightAzimuth, lightElevation;
    private final int lightColor, ambientColor;
    private final float lightIntensity, ambient;
    private final boolean celestial;
    private final float brightness, opacity, atmosphere, darkeningStrength, daylight, horizon;
    private final SkyDarkening darkening;
    private final int order, priority;
    private final String id;
    private final SkyMotion motion;
    private final SkyImage.Clock clock;
    private final List<Model.Animation> animations;
    private final SkyImpostor fallbackImpostor;
    private final SkyImage fallbackImage;
    private final float fallbackBelow, reducedBelow;
    private final Map<Param, String> tracks;
    private final String weightPhase;

    private SkyModel(Builder b) {
        model = b.model;
        boolean onPoint = b.motion != null && b.motion.relative() && !b.directionSet;
        azimuth = onPoint ? 0 : b.azimuth; elevation = onPoint ? 0 : b.elevation;
        size = b.size; yaw = b.yaw; pitch = b.pitch; roll = b.roll; spin = b.spin; facing = b.facing; lighting = b.lighting;
        lightAnchor = b.lightAnchor; lightAzimuth = b.lightAzimuth; lightElevation = b.lightElevation; lightColor = b.lightColor;
        ambientColor = b.ambientColor; lightIntensity = b.lightIntensity; ambient = b.ambient; celestial = b.celestial;
        brightness = b.brightness; opacity = b.opacity; atmosphere = b.atmosphere; darkeningStrength = b.darkeningStrength;
        daylight = b.daylight; horizon = b.horizon; darkening = b.darkening; order = b.order; priority = b.priority; id = b.id;
        motion = b.motion; clock = b.clock; animations = Collections.unmodifiableList(new ArrayList<>(b.animations));
        fallbackImpostor = b.fallbackImpostor; fallbackImage = b.fallbackImage; fallbackBelow = b.fallbackBelow;
        reducedBelow = b.reducedBelow; tracks = Collections.unmodifiableMap(new EnumMap<>(b.tracks)); weightPhase = b.weightPhase;
    }

    /** A sky model of {@code model}. */
    public static Builder of(Model model) { return new Builder(Objects.requireNonNull(model, "model")); }

    /** The model asset. */
    public Model model() { return model; }
    /** Azimuth, degrees (0 = south, 90 = west). */
    public double azimuth() { return azimuth; }
    /** Elevation, degrees, −90..90. */
    public double elevation() { return elevation; }
    /** Angular diameter of the rest pose's bounding sphere, degrees. */
    public float size() { return size; }
    /** Yaw, degrees (about the model's up). */
    public float yaw() { return yaw; }
    /** Pitch, degrees. */
    public float pitch() { return pitch; }
    /** Roll, degrees. */
    public float roll() { return roll; }
    /** Spin about the model's up axis, degrees per second (0 = none; stops with "motion effects" off). */
    public float spin() { return spin; }
    /** Orientation mode. */
    public Facing facing() { return facing; }
    /** Lighting mode. */
    public Lighting lighting() { return lighting; }
    /** Light anchor of {@link Lighting#ANCHOR}, or null. */
    public SkyAnchor lightAnchor() { return lightAnchor; }
    /** Fixed light azimuth of {@link Lighting#DIRECTION}, degrees. */
    public double lightAzimuth() { return lightAzimuth; }
    /** Fixed light elevation of {@link Lighting#DIRECTION}, degrees. */
    public double lightElevation() { return lightElevation; }
    /** Directional light color, ARGB. */
    public int lightColor() { return lightColor; }
    /** Directional light intensity, 0..16. */
    public float lightIntensity() { return lightIntensity; }
    /** Ambient light level, 0..4. */
    public float ambient() { return ambient; }
    /** Ambient light color, ARGB. */
    public int ambientColor() { return ambientColor; }
    /** True when the model turns with the time of day like the vanilla stars. */
    public boolean celestial() { return celestial; }
    /** Brightness multiplier, 0..16. */
    public float brightness() { return brightness; }
    /** Opacity, 0..1. */
    public float opacity() { return opacity; }
    /** How much the Atmosphere sky veils the model, 0..1. */
    public float atmosphere() { return atmosphere; }
    /** Reaction to the darkening of sky layers. */
    public SkyDarkening darkening() { return darkening; }
    /** Strength of the darkening reaction, 0..1. */
    public float darkeningStrength() { return darkeningStrength; }
    /** How much daylight and rain hide the model, 0..1. */
    public float daylight() { return daylight; }
    /** Height of the horizon fade, degrees (0 = none). */
    public float horizon() { return horizon; }
    /** Draw order among sky objects: lower is drawn first, behind. */
    public int order() { return order; }
    /** Admission priority 0..100 when the model budget is reached. */
    public int priority() { return priority; }
    /** Id other sky objects can follow or be lit by, or null. */
    public String id() { return id; }
    /** Motion, or null (see {@link #effectiveMotion()}). */
    public SkyMotion motion() { return motion; }
    /** The motion used: {@link #motion()}, or celestial / fixed. */
    public SkyMotion effectiveMotion() { return motion != null ? motion : celestial ? SkyMotion.celestial() : SkyMotion.fixed(); }
    /** Clock of the animations and the spin. */
    public SkyImage.Clock clock() { return clock; }
    /** Animations playing, in order. */
    public List<Model.Animation> animations() { return animations; }
    /** Authored impostor fallback, or null. */
    public SkyImpostor fallbackImpostor() { return fallbackImpostor; }
    /** Authored image fallback, or null. */
    public SkyImage fallbackImage() { return fallbackImage; }
    /** True when a fallback is set. */
    public boolean hasFallback() { return fallbackImpostor != null || fallbackImage != null; }
    /** Apparent diameter in pixels below which the fallback is drawn. */
    public float fallbackBelow() { return fallbackBelow; }
    /** Apparent diameter in pixels below which the animation updates at a reduced rate. */
    public float reducedBelow() { return reducedBelow; }
    /** Track bound to a parameter, or null. */
    public String track(Param param) { return tracks.get(Objects.requireNonNull(param)); }
    /** Every track binding. */
    public Map<Param, String> tracks() { return tracks; }
    /** Phase whose weight multiplies the opacity, or null. */
    public String weightPhase() { return weightPhase; }
    /** True when a parameter or an animation depends on the timeline. */
    public boolean animated() {
        if (!tracks.isEmpty() || weightPhase != null) return true;
        for (Model.Animation a : animations) if (a.timeTrack() != null || a.weightPhase() != null) return true;
        return false;
    }

    /** Checks the tracks and phases this model reads against {@code timeline} (null only when nothing is animated). */
    public void validate(Timeline timeline) {
        if (!animated()) return;
        if (timeline == null) throw new IllegalArgumentException("SkyModel reads tracks or a phase: register the effect's timeline first");
        tracks.forEach((param, track) -> {
            if (!timeline.hasTrack(track)) throw new IllegalArgumentException("SkyModel " + param + " reads unknown track: " + track);
        });
        if (weightPhase != null && !timeline.hasPhase(weightPhase))
            throw new IllegalArgumentException("SkyModel weight reads unknown phase: " + weightPhase);
        for (Model.Animation a : animations) {
            if (a.timeTrack() != null && !timeline.hasTrack(a.timeTrack()))
                throw new IllegalArgumentException("Model animation " + a.clip() + " reads unknown track: " + a.timeTrack());
            if (a.weightPhase() != null && !timeline.hasPhase(a.weightPhase()))
                throw new IllegalArgumentException("Model animation " + a.clip() + " reads unknown phase: " + a.weightPhase());
        }
    }

    /** Resolves this model at one moment ({@code envelope}: the instance weight 0..1). */
    public State sample(Timeline.Sampler timeline, float envelope) {
        Objects.requireNonNull(timeline, "timeline");
        float weight = Float.isNaN(envelope) ? 0 : Math.clamp(envelope, 0f, 1f);
        if (weightPhase != null) weight *= timeline.weight(weightPhase);
        float op = opacity * value(timeline, Param.OPACITY, 1);
        double az = azimuth + value(timeline, Param.AZIMUTH, 0);
        double el = Math.clamp(elevation + value(timeline, Param.ELEVATION, 0), -90, 90);
        return new State(Math.clamp(op * weight, 0f, 1f), replace(timeline, Param.BRIGHTNESS, brightness), az, el,
            replace(timeline, Param.SIZE, size), replace(timeline, Param.YAW, yaw), replace(timeline, Param.PITCH, pitch),
            replace(timeline, Param.ROLL, roll), replace(timeline, Param.LIGHT, lightIntensity), value(timeline, Param.EMISSION, 1));
    }

    private float value(Timeline.Sampler timeline, Param param, float otherwise) {
        String track = tracks.get(param);
        return track == null ? otherwise : param.clamp(timeline.value(track));
    }

    private float replace(Timeline.Sampler timeline, Param param, float constant) {
        String track = tracks.get(param);
        return track == null ? constant : param.clamp(timeline.value(track));
    }

    /** Short description for logs. */
    @Override public String toString() { return "SkyModel[" + model.geometry() + " " + size + "°]"; }

    /** Builder of a {@link SkyModel}. Every setter validates its arguments right away. */
    public static final class Builder {
        private final Model model;
        private double azimuth, elevation = 30;
        private float size = 10, yaw, pitch, roll, spin;
        private Facing facing = Facing.VIEWER;
        private Lighting lighting = Lighting.SUN;
        private SkyAnchor lightAnchor;
        private double lightAzimuth, lightElevation = 45;
        private int lightColor = 0xFFFFFFFF, ambientColor = 0xFFB0C4FF;
        private float lightIntensity = 1, ambient = .35f;
        private boolean celestial;
        private float brightness = 1, opacity = 1, atmosphere = 1, darkeningStrength = 1, daylight, horizon;
        private SkyDarkening darkening = SkyDarkening.IGNORE;
        private int order = DEFAULT_ORDER, priority = 50;
        private String id;
        private SkyMotion motion;
        private boolean directionSet;
        private SkyImage.Clock clock = SkyImage.Clock.INSTANCE;
        private final List<Model.Animation> animations = new ArrayList<>();
        private SkyImpostor fallbackImpostor;
        private SkyImage fallbackImage;
        private float fallbackBelow = 24, reducedBelow = 96;
        private final Map<Param, String> tracks = new EnumMap<>(Param.class);
        private String weightPhase;

        private Builder(Model model) { this.model = model; }

        /** Direction: azimuth (0 = south, 90 = west) and elevation (−90..90), degrees (default 0, 30). */
        public Builder direction(double azimuth, double elevation) {
            if (!Double.isFinite(azimuth) || !Double.isFinite(elevation) || elevation < -90 || elevation > 90)
                throw new IllegalArgumentException("Expected a finite azimuth and an elevation in [-90, 90] degrees");
            this.azimuth = azimuth; this.elevation = elevation;
            directionSet = true;
            return this;
        }

        /** Angular diameter of the rest pose's bounding sphere, (0, {@value SkyModel#MAX_SIZE}] degrees (default 10). */
        public Builder size(float degrees) {
            if (!Float.isFinite(degrees) || degrees <= 0 || degrees > MAX_SIZE)
                throw new IllegalArgumentException("Expected size in (0, " + MAX_SIZE + "] degrees");
            size = degrees;
            return this;
        }

        /** Yaw (±3600), pitch (−90..90) and roll (±3600), degrees, in the {@link #facing facing} frame (default 0). */
        public Builder orientation(float yaw, float pitch, float roll) {
            if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || !Float.isFinite(roll) || Math.abs(yaw) > 3600
                || Math.abs(pitch) > 90 || Math.abs(roll) > 3600)
                throw new IllegalArgumentException("Expected yaw and roll within ±3600 and pitch within ±90 degrees");
            this.yaw = yaw; this.pitch = pitch; this.roll = roll;
            return this;
        }

        /** Spin about the model's up axis, ±720 degrees per second (default 0). */
        public Builder spin(float degreesPerSecond) {
            if (!Float.isFinite(degreesPerSecond) || Math.abs(degreesPerSecond) > 720)
                throw new IllegalArgumentException("Expected spin within ±720 degrees per second");
            spin = degreesPerSecond;
            return this;
        }

        /** Orientation mode (default {@link Facing#VIEWER}). */
        public Builder facing(Facing value) { facing = Objects.requireNonNull(value, "facing"); return this; }

        /** Lit by a sky anchor: the sun, the moon or a {@link SkyImage} by id. */
        public Builder light(SkyAnchor anchor) {
            lightAnchor = Objects.requireNonNull(anchor, "light anchor");
            lighting = Lighting.ANCHOR;
            return this;
        }

        /** Lit from a fixed world direction: azimuth and elevation in degrees. */
        public Builder light(double azimuth, double elevation) {
            if (!Double.isFinite(azimuth) || !Double.isFinite(elevation) || Math.abs(elevation) > 90)
                throw new IllegalArgumentException("Expected a finite light azimuth and an elevation in [-90, 90]");
            lightAzimuth = azimuth; lightElevation = elevation;
            lighting = Lighting.DIRECTION;
            return this;
        }

        /** No shading: lit materials show their textures at full brightness (emission still adds). */
        public Builder unlit() { lighting = Lighting.UNLIT; return this; }

        /** Directional light color and intensity 0..16 (default white, 1). */
        public Builder lightColor(int argb, float intensity) {
            if (!Float.isFinite(intensity) || intensity < 0 || intensity > 16) throw new IllegalArgumentException("Expected light intensity in [0, 16]");
            lightColor = argb;
            lightIntensity = intensity;
            return this;
        }

        /** Ambient level 0..4 and color (default 0.35, a cool sky blue): the dark side is never pitch black. */
        public Builder ambient(float level, int argb) {
            if (!Float.isFinite(level) || level < 0 || level > 4) throw new IllegalArgumentException("Expected ambient in [0, 4]");
            ambient = level;
            ambientColor = argb;
            return this;
        }

        /** Whether the model turns with the time of day like the vanilla stars (default false). */
        public Builder celestial(boolean value) { celestial = value; return this; }

        /** Brightness multiplier, 0..16 (default 1). */
        public Builder brightness(float value) {
            if (!Float.isFinite(value) || value < 0 || value > 16) throw new IllegalArgumentException("Expected brightness in [0, 16]");
            brightness = value;
            return this;
        }

        /** Opacity, 0..1 (default 1). */
        public Builder opacity(float value) { opacity = SkyImage.unit("opacity", value); return this; }

        /** How much the Atmosphere sky veils the model, 0..1 (default 1). */
        public Builder atmosphere(float value) { atmosphere = SkyImage.unit("atmosphere", value); return this; }

        /** Reaction to sky layers that darken the world and its strength 0..1 (default IGNORE, 1). */
        public Builder darkening(SkyDarkening mode, float strength) {
            darkening = Objects.requireNonNull(mode, "darkening");
            darkeningStrength = SkyImage.unit("darkening strength", strength);
            return this;
        }

        /** How much daylight and rain hide the model, 0..1 (default 0: always visible, like a moon). */
        public Builder daylight(float value) { daylight = SkyImage.unit("daylight", value); return this; }

        /** Fade near the horizon, 0..30 degrees (default 0). */
        public Builder horizon(float degrees) {
            if (!Float.isFinite(degrees) || degrees < 0 || degrees > 30) throw new IllegalArgumentException("Expected horizon fade in [0, 30] degrees");
            horizon = degrees;
            return this;
        }

        /** Draw order among sky objects, −1000..1000: lower is drawn first, behind (default {@value #DEFAULT_ORDER}). */
        public Builder order(int value) {
            if (value < -1000 || value > 1000) throw new IllegalArgumentException("Expected order in [-1000, 1000]");
            order = value;
            return this;
        }

        /** Admission priority 0..100 when the profile's model budget is reached (default 50). */
        public Builder priority(int value) {
            if (value < 0 || value > 100) throw new IllegalArgumentException("Expected priority in [0, 100]");
            priority = value;
            return this;
        }

        /** Stable id ({@code [a-z0-9_]}, up to 64) others can follow or be lit by. */
        public Builder id(String value) { id = SkyAnchor.checkId(value); return this; }

        /** How the model moves ({@link SkyMotion}); relative motions put an unset direction on the moving point. */
        public Builder motion(SkyMotion value) { motion = Objects.requireNonNull(value, "motion"); return this; }

        /** Clock of the animations and spin (default {@link SkyImage.Clock#INSTANCE}; profiles always use the world). */
        public Builder clock(SkyImage.Clock value) { clock = Objects.requireNonNull(value, "clock"); return this; }

        /** Adds playing animations (up to {@value SkyModel#MAX_ANIMATIONS}). */
        public Builder animate(Model.Animation... values) {
            for (Model.Animation a : Objects.requireNonNull(values, "animations")) {
                if (animations.size() >= MAX_ANIMATIONS) throw new IllegalArgumentException("At most " + MAX_ANIMATIONS + " animations");
                animations.add(Objects.requireNonNull(a, "animation"));
            }
            return this;
        }

        /** Authored impostor drawn instead of the model when it is small, loading, failed or over the budget. */
        public Builder fallback(SkyImpostor value) {
            fallbackImpostor = Objects.requireNonNull(value, "fallback");
            fallbackImage = null;
            return this;
        }

        /** Authored image drawn instead of the model when it is small, loading, failed or over the budget. */
        public Builder fallback(SkyImage value) {
            fallbackImage = Objects.requireNonNull(value, "fallback");
            fallbackImpostor = null;
            return this;
        }

        /**
         * Level-of-detail thresholds, apparent diameter in pixels: below {@code fallbackBelow} the fallback (0..4096,
         * default 24), below {@code reducedBelow} the animation at a quarter rate (0..4096, default 96).
         */
        public Builder lod(float fallbackBelow, float reducedBelow) {
            if (!Float.isFinite(fallbackBelow) || !Float.isFinite(reducedBelow) || fallbackBelow < 0 || reducedBelow < 0
                || fallbackBelow > 4096 || reducedBelow > 4096)
                throw new IllegalArgumentException("Expected level-of-detail thresholds in [0, 4096] pixels");
            this.fallbackBelow = fallbackBelow;
            this.reducedBelow = reducedBelow;
            return this;
        }

        /** Takes {@code param} from a track of the effect's timeline (clamped to its range). */
        public Builder track(Param param, String track) {
            Objects.requireNonNull(param, "param");
            tracks.put(param, SkyImage.name("track", track));
            return this;
        }

        /** Multiplies the opacity by a timeline phase's weight. */
        public Builder weightPhase(String phase) { weightPhase = SkyImage.name("phase", phase); return this; }

        /** Immutable sky model. */
        public SkyModel build() { return new SkyModel(this); }
    }
}
