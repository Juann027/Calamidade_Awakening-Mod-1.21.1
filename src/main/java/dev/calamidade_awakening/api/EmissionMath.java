package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.Emission;

/**
 * Pure mirror of the shared GLSL emissive composition (0.16.1, {@code calamidade_emission.glsl}): falloffs, the
 * transverse profile, the hue-preserving tone with its white-hot control, and the packing of an emission into the
 * rows the trail, beam and light shaders read. The Java and the GLSL must stay identical (checked by
 * {@code EmissionCheck} and by the WebGL preview); change one, change the other.
 */
public final class EmissionMath {
    private EmissionMath() {}

    /** Linear value below which the tone leaves colors untouched. */
    public static final float KNEE = 0.6f;
    private static final float E4 = (float) Math.exp(-4);
    private static final float H2 = 0.0625f, H2E = H2 / (1 + H2);

    /** Falloff from 1 at {@code x = 0} to exactly 0 at {@code x >= 1}; {@code mode} is the {@link Emission.Falloff} ordinal. */
    public static float falloff(float x, int mode) {
        if (!(x < 1)) return 0;
        x = Math.max(x, 0);
        return switch (mode) {
            case 0 -> 1 - smoothstep(.85f, 1, x);
            case 1 -> 1 - x;
            case 2 -> 1 - x * x * (3 - 2 * x);
            case 3 -> ((float) Math.exp(-4 * x * x) - E4) / (1 - E4);
            case 4 -> ((float) Math.exp(-4 * x) - E4) / (1 - E4);
            default -> (H2 / (x * x + H2) - H2E) / (1 - H2E);
        };
    }

    /**
     * Soft knee of the tone: identity up to {@link #KNEE}, then a Reinhard shoulder toward 1 (C1 continuous), which keeps
     * gradation at high energy (2x near 0.91, 10x near 0.98).
     */
    public static float knee(float m) {
        if (m <= KNEE) return m;
        float x = (m - KNEE) / (1 - KNEE);
        return KNEE + (1 - KNEE) * x / (1 + x);
    }

    /**
     * Hue-preserving tone of a linear color, in place: compressed by its largest channel (ratios kept), then moved
     * toward white by {@code whiteHot × (1 - e^(-1.5 × excess))}. Every output channel is within 0..1.
     */
    public static void tone(float[] rgb, float whiteHot) {
        // NaN-safe: a NaN or negative channel becomes 0.
        float r = rgb[0] > 0 ? rgb[0] : 0, g = rgb[1] > 0 ? rgb[1] : 0, b = rgb[2] > 0 ? rgb[2] : 0;
        float m = Math.max(r, Math.max(g, b));
        if (m <= KNEE) { rgb[0] = r; rgb[1] = g; rgb[2] = b; return; }
        float t = knee(m), s = t / m;
        float w = Math.clamp(whiteHot, 0f, 1f) * (1 - (float) Math.exp(-1.5f * (m - t)));
        rgb[0] = r * s + (t - r * s) * w;
        rgb[1] = g * s + (t - g * s) * w;
        rgb[2] = b * s + (t - b * s) * w;
    }

    /**
     * Normalized transverse distance of a body coordinate {@code b} (-1 left edge .. 1 right edge, beyond for the
     * outer halo) from a core moved to {@code offset}: 0 on the core line, 1 at the edge on either side.
     */
    public static float distance(float b, float offset) {
        float o = Math.clamp(offset, -.999f, .999f);
        return b >= o ? (b - o) / (1 - o) : (o - b) / (1 + o);
    }

    /** Core weight at normalized distance {@code d}. */
    public static float core(float d, float coreWidth, int mode) {
        return coreWidth > 1e-4f ? falloff(d / coreWidth, mode) : 0;
    }

    /** Halo weight at {@code d}: 1 inside the core, then the falloff out to {@code 1 + spread}. */
    public static float halo(float d, float coreWidth, float spread, int mode) {
        if (d <= coreWidth) return 1;
        return falloff(haloPosition(d, coreWidth, spread), mode);
    }

    /** Position 0 (core edge) .. 1 (halo end) inside the halo, used for its inner-to-outer color. */
    public static float haloPosition(float d, float coreWidth, float spread) {
        float span = Math.max(1 + spread - coreWidth, 1e-3f);
        return Math.clamp((d - coreWidth) / span, 0f, 1f);
    }

    /**
     * Linear core-plus-halo light at {@code d} (no body, no longitudinal factors) for one emission state, written into
     * {@code out}; colors are linear RGB already multiplied by their intensities.
     */
    public static void profile(float d, float coreWidth, int coreMode, float[] core, float[] inner, float[] outer,
                               float spread, int haloMode, float[] out) {
        float c = core(d, coreWidth, coreMode), h = halo(d, coreWidth, spread, haloMode);
        float k = haloPosition(d, coreWidth, spread);
        for (int i = 0; i < 3; i++) out[i] = core[i] * c + (inner[i] + (outer[i] - inner[i]) * k) * h;
    }

    /** Codes packed in one float for the shaders: core falloff, halo falloff × 8, mask × 64, flags × 256. */
    public static int codes(Emission e, int flags) {
        return e.coreFalloff().ordinal() + 8 * e.haloFalloff().ordinal() + 64 * e.mask().ordinal() + 256 * flags;
    }

    /** Texels per trail emission row (TrailEmission, {@code trail.fsh}); 41 in 0.16.1, 50 since 0.16.4 ({@link EmissionRows}). */
    public static final int TRAIL_TEXELS = EmissionRows.TEXELS;
    /** First texel of the longitudinal (tint × intensity) table and of the body color table, 16 entries each. */
    public static final int ALONG_LUT = 9, BODY_LUT = 25, LUT = 16;

    /**
     * Mip levels of the shared selective bloom per quality profile (0 = no bloom, only the analytic halo): LOW 0,
     * BALANCED 4, HIGH 5, ULTRA and the test profile 6.
     */
    public static int bloomLevels(String profile) {
        return switch (profile) {
            case "LOW" -> 0;
            case "BALANCED" -> 4;
            case "HIGH" -> 5;
            default -> 6;
        };
    }

    /**
     * Largest outer halo spread a profile draws (LOW simplifies a wide halo to at most one half-width instead of
     * dropping it; every other profile keeps the requested spread).
     */
    public static float maxSpread(String profile) {
        return "LOW".equals(profile) ? 1f : Emission.MAX_SPREAD;
    }

    /** Display-equivalent intensity of the 0.16.0 trail brightness multiplier in linear light ({@code i^2.2}). */
    public static float linearIntensity(float displayIntensity) {
        return (float) Math.pow(Math.max(displayIntensity, 0), 2.2);
    }

    private static float smoothstep(float e0, float e1, float x) {
        float t = Math.clamp((x - e0) / (e1 - e0), 0f, 1f);
        return t * t * (3 - 2 * t);
    }
}
