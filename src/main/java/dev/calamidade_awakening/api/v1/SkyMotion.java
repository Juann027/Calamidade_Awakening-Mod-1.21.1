package dev.calamidade_awakening.api.v1;

import java.util.Objects;

/**
 * How a sky object moves across the sky (0.16.2 hotfix B): one reusable motion descriptor shared by {@link SkyImage},
 * {@link SkyImpostor}, {@link StarField} (with its constellations) and {@link Nebula}. Pure Java, immutable.
 *
 * <p><b>The moving frame.</b> A motion is a rotation of the object's own frame, resolved once per frame on the client
 * (no packet: every client computes the same frame from the clock). {@link Mode#FIXED} and {@link Mode#CELESTIAL} keep
 * the meaning the objects always had: their directions are world directions, or the directions seen at midnight that
 * turn with the vanilla stars. With {@link Mode#ORBIT}, {@link Mode#FOLLOW} and {@link Mode#SATELLITE} the object's
 * directions are <em>relative to the moving point</em>: azimuth 0, elevation 0 is the point itself, azimuth goes to
 * its right (the direction of travel on an orbit) and elevation up. A picture whose builder never set a direction sits
 * exactly on the point; a star field or a constellation authored around azimuth 0, elevation 0 travels as one group (one
 * rotation for thousands of stars, no per-star orbit). Timeline tracks (azimuth, elevation, roll, rotation), spin and
 * drift still apply, inside the moving frame.
 *
 * <ul>
 * <li>{@link #fixed()}: a stationary sky direction (the default of images and impostors).</li>
 * <li>{@link #celestial()}: turns with the vanilla stars ({@code celestial(true)} of the builders).</li>
 * <li>{@link #orbit(float)}: its own great-circle orbit — period, inclination, node, phase, direction, orientation —
 * on the world day clock (synchronized with {@link Celestial} custom orbits and {@code /time}) or the instance clock.</li>
 * <li>{@link #follow(SkyAnchor)}: travels with the sun, the moon or another object, keeping its own relative offset (the
 * rings of a moving planet, a constellation beside the moon).</li>
 * <li>{@link #satellite(SkyAnchor, float, float)}: circles another body at an angular radius (a moon around a planet),
 * optionally inclined so it passes in front of and behind it.</li>
 * </ul>
 *
 * <pre>{@code
 * static final SkyImage PLANET = SkyImage.of("mymod:textures/sky/planet.png").id("planet").size(12)
 *     .motion(SkyMotion.orbit(48000).inclination(25).node(30).phase(90).build()).build();
 * static final SkyImage RINGS = SkyImage.of("mymod:textures/sky/rings.png").size(24).order(301)
 *     .motion(SkyMotion.follow(SkyAnchor.object("planet")).build()).build();
 * static final SkyImage MOONLET = SkyImage.of("mymod:textures/sky/moonlet.png").size(3)
 *     .motion(SkyMotion.satellite(SkyAnchor.object("planet"), 11, 2400).inclination(70).build()).build();
 * }</pre>
 *
 * <p><b>Hierarchy.</b> A parent is resolved before its children, once per frame, and shared by all of them (a planet
 * and its rings use one orbital calculation). Chains are at most {@value #MAX_DEPTH} links deep; a cycle, a chain that
 * is too deep or a missing parent uses the {@link Fallback} of the motion. The parent's position always passes to the
 * child; its orientation by default ({@link Builder#inheritRotation}); its visibility only on request
 * ({@link Builder#inheritVisibility}) — the child's own daylight, horizon and opacity reactions always apply, so a star
 * can follow the moon and still show only at night.
 *
 * <p>Purely visual; the game's time, sun, moon and light never change.
 */
public final class SkyMotion {
    /** Longest chain of parents (a child of a child of ...); deeper links use the fallback. */
    public static final int MAX_DEPTH = 4;
    /** Fastest {@link Builder#speed speed} multiplier. */
    public static final float MAX_SPEED = 1000;
    /** Shortest period, ticks. */
    public static final float MIN_PERIOD = 20;
    /** Longest period, ticks. */
    public static final float MAX_PERIOD = 24_000_000;
    /** Largest {@link #satellite} radius, degrees. */
    public static final float MAX_RADIUS = 90;

    private static final SkyMotion FIXED = new Builder(Mode.FIXED, null).build(), CELESTIAL = new Builder(Mode.CELESTIAL, null).build();

    /** Kind of motion. */
    public enum Mode {
        /** Stationary: directions are world directions. */
        FIXED,
        /** Turns with the vanilla stars: directions are those seen at midnight. */
        CELESTIAL,
        /** Its own great-circle orbit. */
        ORBIT,
        /** Travels with a parent, keeping its relative offset. */
        FOLLOW,
        /** Circles a parent at an angular radius. */
        SATELLITE
    }

    /** What happens when the parent is missing, not active, in a cycle or past {@link #MAX_DEPTH}. */
    public enum Fallback {
        /** The object is not drawn until its parent is back (default). */
        HIDE,
        /** The object stays put: its directions are read as world directions (like {@link Mode#FIXED}). */
        FIXED
    }

    private final Mode mode;
    private final SkyAnchor parent;
    private final float period, inclination, node, phase, orientation, radius, speed;
    private final boolean retrograde, inheritRotation, inheritVisibility;
    private final SkyImage.Clock clock;
    private final Fallback fallback;

    private SkyMotion(Builder b) {
        mode = b.mode; parent = b.parent; period = b.period; inclination = b.inclination; node = b.node; phase = b.phase;
        orientation = b.orientation; radius = b.radius; speed = b.speed; retrograde = b.retrograde;
        inheritRotation = b.inheritRotation; inheritVisibility = b.inheritVisibility; clock = b.clock; fallback = b.fallback;
    }

    /** Stationary in the sky (the default of images and impostors). */
    public static SkyMotion fixed() { return FIXED; }

    /** Turns with the vanilla stars, like {@code celestial(true)} (the default of star fields and nebulae). */
    public static SkyMotion celestial() { return CELESTIAL; }

    /**
     * Its own orbit: one turn every {@code periodTicks} ({@value #MIN_PERIOD}..{@value #MAX_PERIOD}; the vanilla day is
     * 24 000) along a great circle. With no inclination, node or phase it follows the vanilla sun's path (zenith at day
     * time 6000, setting in the west), so {@code orbit(24000)} on the world clock moves exactly like the vanilla sun.
     */
    public static Builder orbit(float periodTicks) {
        Builder b = new Builder(Mode.ORBIT, null);
        b.period = range("period", periodTicks, MIN_PERIOD, MAX_PERIOD);
        return b;
    }

    /** Travels with {@code parent}: the object's directions are relative to the parent's point and frame. */
    public static Builder follow(SkyAnchor parent) {
        return new Builder(Mode.FOLLOW, Objects.requireNonNull(parent, "parent"));
    }

    /**
     * Circles {@code parent} at {@code radiusDegrees} (0..{@value #MAX_RADIUS}) once every {@code periodTicks}. Seen
     * face-on by default; {@link Builder#inclination} tilts the circle into an ellipse and the satellite passes behind
     * an object parent on the far half (its draw order goes just below the parent's there).
     */
    public static Builder satellite(SkyAnchor parent, float radiusDegrees, float periodTicks) {
        Builder b = new Builder(Mode.SATELLITE, Objects.requireNonNull(parent, "parent"));
        b.radius = range("radius", radiusDegrees, 0, MAX_RADIUS);
        b.period = range("period", periodTicks, MIN_PERIOD, MAX_PERIOD);
        return b;
    }

    /** Kind of motion. */
    public Mode mode() { return mode; }
    /** Parent of {@link Mode#FOLLOW} and {@link Mode#SATELLITE}, or null. */
    public SkyAnchor parent() { return parent; }
    /** Period of an orbit or a satellite, ticks (0 otherwise). */
    public float period() { return period; }
    /** Inclination, degrees: an orbit's plane tilted about the east-west axis (south when positive); a satellite's circle tilted away from the viewer. */
    public float inclination() { return inclination; }
    /** Azimuth of an orbit's node, degrees: turns the whole orbit about the vertical (0 = the vanilla sun's east-west path). */
    public float node() { return node; }
    /** Phase, degrees along the orbit or the satellite circle at time 0. */
    public float phase() { return phase; }
    /** Roll of the moving frame about the moving point, degrees (turns the object's relative layout). */
    public float orientation() { return orientation; }
    /** Angular radius of a satellite, degrees. */
    public float radius() { return radius; }
    /** Time multiplier (1 = real time; larger values speed the motion up for inspection). */
    public float speed() { return speed; }
    /** True when the object travels the other way. */
    public boolean retrograde() { return retrograde; }
    /** Clock of an orbit or a satellite: {@link SkyImage.Clock#WORLD} (the day clock, default) or the instance age. */
    public SkyImage.Clock clock() { return clock; }
    /** Whether a follower or satellite takes the parent's orientation (default true) or stays upright. */
    public boolean inheritRotation() { return inheritRotation; }
    /** Whether a follower or satellite fades with its parent's visibility (default false). */
    public boolean inheritVisibility() { return inheritVisibility; }
    /** What happens without a usable parent. */
    public Fallback fallback() { return fallback; }
    /** True for the modes whose directions are relative to a moving point (ORBIT, FOLLOW, SATELLITE). */
    public boolean relative() { return mode == Mode.ORBIT || mode == Mode.FOLLOW || mode == Mode.SATELLITE; }

    /** Readable form for logs. */
    @Override public String toString() {
        return "SkyMotion[" + mode + (parent != null ? " " + parent : "") + (period > 0 ? " " + period + "t" : "") + "]";
    }

    /** Builder of a {@link SkyMotion}. Every setter validates its argument right away. */
    public static final class Builder {
        private final Mode mode;
        private final SkyAnchor parent;
        private float period, inclination, node, phase, orientation, radius, speed = 1;
        private boolean retrograde, inheritRotation = true, inheritVisibility;
        private SkyImage.Clock clock = SkyImage.Clock.WORLD;
        private Fallback fallback = Fallback.HIDE;

        private Builder(Mode mode, SkyAnchor parent) { this.mode = mode; this.parent = parent; }

        /**
         * Inclination, -90..90 degrees. Orbit: tilts the plane about the east-west axis (toward the south when positive),
         * like {@link Celestial.Builder#inclination}. Satellite: tilts the circle away from the viewer (90 = seen edge-on).
         */
        public Builder inclination(float degrees) { inclination = range("inclination", degrees, -90, 90); return this; }

        /** Orbit: azimuth of the node, -360..360 degrees (turns the whole orbit about the vertical axis). */
        public Builder node(float degrees) { node = range("node", degrees, -360, 360); return this; }

        /** Degrees along the orbit or the satellite circle at time 0, -3600..3600. */
        public Builder phase(float degrees) { phase = range("phase", degrees, -3600, 3600); return this; }

        /** Roll of the moving frame about the moving point, -3600..3600 degrees. */
        public Builder orientation(float degrees) { orientation = range("orientation", degrees, -3600, 3600); return this; }

        /** Travels the other way along the orbit or the satellite circle. */
        public Builder retrograde() { retrograde = true; return this; }

        /** Time multiplier, (0, {@value #MAX_SPEED}] (default 1): speeds an orbit or a satellite up for inspection. */
        public Builder speed(float multiplier) {
            if (!(multiplier > 0 && multiplier <= MAX_SPEED)) throw new IllegalArgumentException("speed must be within (0, " + MAX_SPEED + "]");
            speed = multiplier;
            return this;
        }

        /**
         * Clock of an orbit or a satellite (default {@link SkyImage.Clock#WORLD}: the client's day clock, the same on
         * every client and in step with {@code /time} and the celestial overrides). {@link SkyImage.Clock#INSTANCE}: the
         * age of the effect or global event (a profile has no instance: the world clock is used).
         */
        public Builder clock(SkyImage.Clock value) { clock = Objects.requireNonNull(value, "clock"); return this; }

        /** Whether a follower or satellite takes the parent's orientation (default true) or stays upright. */
        public Builder inheritRotation(boolean value) { inheritRotation = value; return this; }

        /** Whether a follower or satellite fades with its parent's visibility (default false: its own reactions only). */
        public Builder inheritVisibility(boolean value) { inheritVisibility = value; return this; }

        /** What happens without a usable parent (default {@link Fallback#HIDE}). */
        public Builder whenMissing(Fallback value) { fallback = Objects.requireNonNull(value, "fallback"); return this; }

        /** Immutable motion. */
        public SkyMotion build() { return new SkyMotion(this); }
    }

    private static float range(String what, float value, float min, float max) {
        if (!(value >= min && value <= max)) throw new IllegalArgumentException(what + " must be within " + min + ".." + max);
        return value;
    }
}
