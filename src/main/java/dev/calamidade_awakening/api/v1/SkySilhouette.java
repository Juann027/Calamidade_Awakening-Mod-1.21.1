package dev.calamidade_awakening.api.v1;

/**
 * Outline of a textured sky body (0.16.2), shared by {@link Celestial} replacements and {@link SkyImage} pictures.
 *
 * <p>A planet or a moon painted into a PNG has a staircase edge as soon as it is enlarged on screen: the texture has a
 * fixed number of pixels and its alpha steps from transparent to opaque. {@link #DISC} replaces that edge with an
 * analytic circle of the body's {@code disc} radius, antialiased to one screen pixel at any size, so a 64 px texture
 * stretched over 60 degrees still has a clean round outline. The texture keeps painting the surface inside the circle
 * (its own alpha still applies: holes stay holes). Rings, comets, irregular asteroids and pixel art keep
 * {@link #TEXTURE}.
 */
public enum SkySilhouette {
    /** The texture alpha alone decides the outline (default; the only choice before 0.16.2). */
    TEXTURE,
    /**
     * An analytic, antialiased circle of the body's disc radius clips the texture: crisp round outlines at any size,
     * independent of the texture resolution and of the filtering.
     */
    DISC
}
