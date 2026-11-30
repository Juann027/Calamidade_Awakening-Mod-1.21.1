package dev.calamidade_awakening.api.v1;

import java.util.Objects;

/**
 * Region for native impact grading and distortion. Screen coordinates use normalized UV (bottom left is 0,0);
 * screen radii are fractions of screen height, world radii are blocks. World regions resolve Points every frame.
 */
public final class ScreenRegion {
    /** Region geometry, with world regions occluded by opaque scene depth. */
    public enum Kind {
        /** Entire viewport. */ FULLSCREEN,
        /** Circle in normalized screen coordinates. */ SCREEN,
        /** World-space sphere. */ SPHERE,
        /** World-space expanding shell with an edge band. */ SHELL,
        /** World-space capsule along two Points. */ SEGMENT
    }

    private final Kind kind;
    private final Point from, to;
    private final float x, y, radius, softness;

    private ScreenRegion(Kind kind, Point from, Point to, float x, float y, float radius, float softness) {
        this.kind = kind; this.from = from; this.to = to;
        this.x = x; this.y = y; this.radius = radius; this.softness = softness;
    }

    /** Entire viewport, without a world depth test. */
    public static ScreenRegion fullscreen() {
        return new ScreenRegion(Kind.FULLSCREEN, null, null, .5f, .5f, 1, .1f);
    }

    /** Circular screen region, center 0..1 UV, radius .001..2 screen heights, edge softness .001..1. */
    public static ScreenRegion screen(float x, float y, float radius, float softness) {
        return new ScreenRegion(Kind.SCREEN, null, null, bounded(x, 0, 1), bounded(y, 0, 1),
            bounded(radius, .001f, 2), bounded(softness, .001f, 1));
    }

    /** World sphere, radius .01..512 blocks, edge softness .001..1. */
    public static ScreenRegion sphere(Point center, float radius, float softness) {
        return world(Kind.SPHERE, center, center, radius, softness);
    }

    /** World spherical shell, radius .01..512 blocks, fractional shell thickness .001..1. */
    public static ScreenRegion shell(Point center, float radius, float thickness) {
        return world(Kind.SHELL, center, center, radius, thickness);
    }

    /** World capsule around the two moving endpoints, radius .01..512 blocks, edge softness .001..1. */
    public static ScreenRegion segment(Point from, Point to, float radius, float softness) {
        return world(Kind.SEGMENT, from, to, radius, softness);
    }

    private static ScreenRegion world(Kind kind, Point from, Point to, float radius, float softness) {
        return new ScreenRegion(kind, Objects.requireNonNull(from), Objects.requireNonNull(to), 0, 0,
            bounded(radius, .01f, 512), bounded(softness, .001f, 1));
    }

    static float bounded(float value, float min, float max) {
        if (!Float.isFinite(value) || value < min || value > max)
            throw new IllegalArgumentException("Expected " + min + ".." + max + ", got " + value);
        return value;
    }

    /** Geometry of the region. */
    public Kind kind() { return kind; }
    /** First world point, null for screen regions. */
    public Point from() { return from; }
    /** Second world point (same as first for spheres), null for screen regions. */
    public Point to() { return to; }
    /** Screen center x, 0..1. */
    public float x() { return x; }
    /** Screen center y, 0..1 (bottom to top). */
    public float y() { return y; }
    /** Radius in blocks or screen heights, according to the region. */
    public float radius() { return radius; }
    /** Fractional edge softness (shell thickness for a shell), .001..1. */
    public float softness() { return softness; }
    /** True for depth-tested world regions. */
    public boolean world() { return kind.ordinal() >= Kind.SPHERE.ordinal(); }
}
