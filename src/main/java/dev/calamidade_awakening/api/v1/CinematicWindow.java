package dev.calamidade_awakening.api.v1;

import java.util.Objects;

/**
 * How a {@link CinematicScene} is seen over the world (0.17.1). Without a window a scene is part of the sky: drawn
 * behind the world (and, near the player, with the world's depth). With a window, the scene is seen <b>through</b> it,
 * over the world: a {@link #portal portal} (a soft circle around an object of the scene, sized like it) or the whole
 * screen ({@link #full full immersion}, the player is "inside" the synthetic environment). Inside an open window the
 * world is replaced by the window's background (a vertical gradient with optional procedural stars) and the scene's
 * objects; particles, trails, beams, lights, impact frames, distortion and the Atmosphere still compose on top like on
 * any sky pixel. The window's openness (0..1) is a constant or a timeline track, so a scene opens, holds and closes on
 * the host effect's script.
 *
 * <p>Inside the window the depth buffer reads as sky (far), so world-space effects are not hidden by the world the
 * window replaces. The window is a screen-space mask: world geometry in front of a portal does not cut it.
 *
 * <pre>{@code
 * CinematicWindow.portal("gate", 1.2).opennessTrack("open").background(0xFF050814, 0xFF1A0E33).stars(.6f).build()
 * }</pre>
 */
public final class CinematicWindow {
    /** The window's shape. */
    public enum Shape {
        /** The whole screen. */
        FULL,
        /** A circle around an object of the scene. */
        PORTAL
    }

    private final boolean planar;
    private final Shape shape;
    private final String object;
    private final double radius;
    private final float openness, feather, stars;
    private final String opennessTrack;
    private final int top, bottom;

    private CinematicWindow(Builder b) {
        planar = b.planar; shape = b.shape; object = b.object; radius = b.radius; openness = b.openness; feather = b.feather; stars = b.stars;
        opennessTrack = b.opennessTrack; top = b.top; bottom = b.bottom;
    }

    /** The whole screen. */
    public static Builder full() { return new Builder(Shape.FULL); }

    /**
     * A circle centered on an object of the scene, of {@code radius} scene units at that object's distance (it grows as
     * the camera approaches and stays round on screen).
     */
    public static Builder portal(String object, double radius) {
        Builder b = new Builder(Shape.PORTAL);
        b.object = SkyAnchor.checkId(object);
        if (!(radius > 0 && radius <= CinematicObject.MAX_SIZE)) throw new IllegalArgumentException("Portal radius must be positive");
        b.radius = radius;
        return b;
    }

    /** Whether this portal uses the local XY plane of its anchor. */
    public boolean planar() { return planar; }

    /** The window's shape. */
    public Shape shape() { return shape; }
    /** Object a portal is centered on, or null. */
    public String object() { return object; }
    /** Portal radius, scene units. */
    public double radius() { return radius; }
    /** Openness when no track is set, 0..1. */
    public float openness() { return openness; }
    /** Openness track, or null. */
    public String opennessTrack() { return opennessTrack; }
    /** Soft edge, a fraction of the radius, 0..1. */
    public float feather() { return feather; }
    /** Density of the background's procedural stars, 0..1. */
    public float stars() { return stars; }
    /** Background color at the zenith (ARGB, sRGB). */
    public int top() { return top; }
    /** Background color at the nadir (ARGB, sRGB). */
    public int bottom() { return bottom; }

    /** Openness at one moment (the track clamped to 0..1, or the constant). */
    public float openness(Timeline.Sampler timeline) {
        if (opennessTrack == null || timeline == null) return openness;
        float v = timeline.value(opennessTrack);
        return Float.isNaN(v) ? 0 : Math.clamp(v, 0f, 1f);
    }

    /** Checks the track this window reads. */
    public void validate(Timeline timeline) {
        if (opennessTrack != null && (timeline == null || !timeline.hasTrack(opennessTrack)))
            throw new IllegalArgumentException("Cinematic window reads unknown track: " + opennessTrack);
    }

    /** Builder of a {@link CinematicWindow}. */
    public static final class Builder {
        private final Shape shape;
        private boolean planar;
        /** Project a stationary two-sided disc in the anchor's local XY plane. */
        public Builder planar() {
            if (shape != Shape.PORTAL) throw new IllegalStateException("Planar projection requires a portal");
            planar = true;
            return this;
        }
        private String object;
        private double radius;
        private float openness = 1, feather = .15f, stars = .5f;
        private String opennessTrack;
        private int top = 0xFF02030A, bottom = 0xFF0A0614;

        private Builder(Shape shape) { this.shape = shape; }

        /** Constant openness, 0..1 (default 1). */
        public Builder openness(float value) { openness = SkyImage.unit("openness", value); return this; }

        /** Openness from a track of the host effect's timeline (clamped to 0..1). */
        public Builder opennessTrack(String track) { opennessTrack = SkyImage.name("track", track); return this; }

        /** Soft edge, a fraction of the radius, 0..1 (default 0.15; ignored by {@link Shape#FULL}). */
        public Builder feather(float value) { feather = SkyImage.unit("feather", value); return this; }

        /** Background gradient, zenith and nadir colors (ARGB, sRGB; alpha ignored). */
        public Builder background(int topArgb, int bottomArgb) { top = topArgb; bottom = bottomArgb; return this; }

        /** Density of procedural stars in the background, 0..1 (0: none; default 0.5). */
        public Builder stars(float density) { stars = SkyImage.unit("stars", density); return this; }

        /** The window. */
        public CinematicWindow build() { return new CinematicWindow(this); }
    }

    /** Readable summary (diagnostics). */
    @Override public String toString() { return "CinematicWindow[" + shape + (object == null ? "" : " " + object) + "]"; }

    /** Equal when every setting is equal. */
    @Override public boolean equals(Object o) {
        return o instanceof CinematicWindow w && planar == w.planar && shape == w.shape && Objects.equals(object, w.object) && radius == w.radius
            && openness == w.openness && feather == w.feather && stars == w.stars && Objects.equals(opennessTrack, w.opennessTrack)
            && top == w.top && bottom == w.bottom;
    }

    /** Hash consistent with {@link #equals}. */
    @Override public int hashCode() { return Objects.hash(planar, shape, object, radius, openness, feather, stars, opennessTrack, top, bottom); }
}
