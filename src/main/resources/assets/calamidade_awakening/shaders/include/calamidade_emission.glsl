// Calamidade 0.16.1: shared emissive composition (Emission API). One source for the trail core shader
// (#moj_import <calamidade_awakening:calamidade_emission.glsl>) and the beams and lights passes
// (#include "calamidade_emission.glsl"); shaders/include and shaders/fx hold byte-identical copies (checked by the
// build). Pure mirror: dev.calamidade_awakening.api.EmissionMath. Everything here works in LINEAR light.

// Falloff from 1 at x = 0 to exactly 0 at x >= 1. mode = Emission.Falloff ordinal: 0 SHARP, 1 LINEAR, 2 SMOOTH,
// 3 GAUSSIAN, 4 EXPONENTIAL, 5 INVERSE_SQUARE.
float caeFalloff(float x, int mode) {
    if (!(x < 1.0)) return 0.0;
    x = max(x, 0.0);
    if (mode == 0) return 1.0 - smoothstep(0.85, 1.0, x);
    if (mode == 1) return 1.0 - x;
    if (mode == 2) return 1.0 - x * x * (3.0 - 2.0 * x);
    if (mode == 3) return (exp(-4.0 * x * x) - 0.01831564) / 0.98168436;
    if (mode == 4) return (exp(-4.0 * x) - 0.01831564) / 0.98168436;
    return (0.0625 / (x * x + 0.0625) - 0.05882353) / 0.94117647;
}

// Exact sRGB transfer, per channel.
vec3 caeToLinear(vec3 c) {
    c = clamp(c, 0.0, 1.0);
    vec3 lo = c / 12.92;
    vec3 hi = pow((c + 0.055) / 1.055, vec3(2.4));
    return mix(hi, lo, vec3(lessThanEqual(c, vec3(0.04045))));
}

vec3 caeToDisplay(vec3 c) {
    c = clamp(c, 0.0, 1.0);
    vec3 lo = c * 12.92;
    vec3 hi = 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055;
    return mix(hi, lo, vec3(lessThanEqual(c, vec3(0.0031308))));
}

// Soft knee: identity up to 0.6, then a Reinhard shoulder toward 1 (C1 continuous). The shoulder keeps gradation at
// high energy: 2x lands near 0.91, 10x near 0.98, so a bright core still reads brighter than its body.
float caeKnee(float m) {
    if (m <= 0.6) return m;
    float x = (m - 0.6) / 0.4;
    return 0.6 + 0.4 * x / (1.0 + x);
}

// Hue-preserving tone: compressed by the largest channel (ratios and saturation kept), then moved toward white by
// whiteHot * (1 - e^(-1.5 * excess)). Output within 0..1. whiteHot 0 = a neon that never washes out.
vec3 caeTone(vec3 c, float whiteHot) {
    c = max(c, vec3(0.0));
    float m = max(c.r, max(c.g, c.b));
    if (m <= 0.6) return c;
    float t = caeKnee(m);
    vec3 s = c * (t / m);
    float w = clamp(whiteHot, 0.0, 1.0) * (1.0 - exp(-1.5 * (m - t)));
    return mix(s, vec3(t), w);
}

// Normalized transverse distance of a body coordinate b (-1 .. 1 across the shape, beyond for the outer halo) from a
// core moved to offset: 0 on the core line, 1 at the edge on either side.
float caeDistance(float b, float offset) {
    float o = clamp(offset, -0.999, 0.999);
    return b >= o ? (b - o) / (1.0 - o) : (o - b) / (1.0 + o);
}

float caeHaloPosition(float d, float coreWidth, float spread) {
    return clamp((d - coreWidth) / max(1.0 + spread - coreWidth, 1e-3), 0.0, 1.0);
}

// Core + halo light at normalized distance d (no body, no longitudinal factors). core, inner, outer: linear colors
// already multiplied by their intensities. coreAmount receives the core weight (texture channel masks).
vec3 caeProfile(float d, float coreWidth, int coreMode, vec3 core, vec3 inner, vec3 outer, float spread, int haloMode,
                out float coreAmount, out float haloAmount) {
    coreAmount = coreWidth > 1e-4 ? caeFalloff(d / coreWidth, coreMode) : 0.0;
    float k = caeHaloPosition(d, coreWidth, spread);
    haloAmount = d <= coreWidth ? 1.0 : caeFalloff(k, haloMode);
    return core * coreAmount + mix(inner, outer, k) * haloAmount;
}
