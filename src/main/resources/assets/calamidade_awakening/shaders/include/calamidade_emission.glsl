// Calamidade 0.16.1: shared emissive composition (Emission API). One source for the trail core shader
// (#moj_import <calamidade_awakening:calamidade_emission.glsl>) and the beams and lights passes
// (#include "calamidade_emission.glsl"). Canonical source: shaders/include; shaders/fx holds a byte-identical copy
// (./gradlew syncShaderCopies; checkShaderCopies fails the build otherwise). Pure mirror: dev.calamidade_awakening.api.EmissionMath. Everything here works in LINEAR light.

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

// ---------------------------------------------------------------------------------------------------------------------
// 0.16.4: rim, heat and procedural energy materials (EnergyMaterial). Pure mirror: dev.calamidade_awakening.api
// .EnergyMaterialMath (same integer hash bits, same formulas). Hosts: trail.fsh (trails and primitives) and beams.fsh.

// Rim weight at normalized distance d (1 = the body edge): full at the edge, falling inward over `width` and quickly
// outside it.
float caeRim(float d, float width) {
    float w = max(width, 1e-3);
    return d <= 1.0 ? caeFalloff((1.0 - d) / w, 2) : caeFalloff((d - 1.0) / (0.35 * w), 2);
}

// Heat: the center of the core moves toward white at the core's own peak energy, following the core weight squared.
vec3 caeHeat(vec3 core, float coreAmount, float heat) {
    float peak = max(core.r, max(core.g, core.b));
    return mix(core, vec3(peak), clamp(heat, 0.0, 1.0) * coreAmount * coreAmount);
}

// lowbias32 integer hash.
uint caeHashU(uint x) {
    x ^= x >> 16u;
    x *= 0x7feb352du;
    x ^= x >> 15u;
    x *= 0x846ca68bu;
    x ^= x >> 16u;
    return x;
}

float caeHash3(int x, int y, int z) {
    return float(caeHashU(uint(x) ^ caeHashU(uint(y) ^ caeHashU(uint(z) + 0x9e3779b9u)))) * (1.0 / 4294967296.0);
}

// Wraps a lattice coordinate into 0..period-1 (period 0: unchanged). No % on negative numbers (undefined in GLSL).
int caeWrap(int x, int period) {
    return period > 0 ? x - period * int(floor(float(x) / float(period))) : x;
}

// Value noise over (x, y, evolving z), 0..1; period > 0 makes it seamless along x with that period.
float caeNoise3(vec3 p, int period) {
    vec3 i = floor(p);
    vec3 f = p - i;
    vec3 u = f * f * (3.0 - 2.0 * f);
    int x0 = caeWrap(int(i.x), period), x1 = caeWrap(int(i.x) + 1, period);
    int y0 = int(i.y), z0 = int(i.z);
    float a = caeHash3(x0, y0, z0), b = caeHash3(x1, y0, z0);
    float c = caeHash3(x0, y0 + 1, z0), d = caeHash3(x1, y0 + 1, z0);
    float e = caeHash3(x0, y0, z0 + 1), g = caeHash3(x1, y0, z0 + 1);
    float h = caeHash3(x0, y0 + 1, z0 + 1), k = caeHash3(x1, y0 + 1, z0 + 1);
    float lo = mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
    float hi = mix(mix(e, g, u.x), mix(h, k, u.x), u.y);
    return mix(lo, hi, u.z);
}

// Fractal sum of 1..4 octaves, 0..1, seamless along x when period > 0.
float caeFbm(vec3 p, int period, int octaves) {
    float sum = 0.0, amp = 0.5, norm = 0.0;
    for (int o = 0; o < 4; o++) {
        if (o >= octaves) break;
        sum += amp * caeNoise3(p, period);
        norm += amp;
        p = vec3(p.xy * 2.0 + vec2(19.0, 7.0), p.z * 1.7 + 3.0);
        period *= 2;
        amp *= 0.5;
    }
    return sum / norm;
}

// Pattern value (about 0..1) at the scaled, scrolled coordinate c; z evolves in place; s = sharpness 0..1.
// 0 NOISE, 1 PLASMA, 2 FILAMENTS, 3 STREAKS, 4 CELLS, 5 RAYS, 6 RINGS, 7 PULSE, 8 RUNES (9 TEXTURE: the host's).
float caePattern(int pattern, vec2 c, float z, float s, int period, int octaves) {
    if (pattern == 0) {
        float n = caeFbm(vec3(c, z), period, octaves);
        return clamp((n - 0.5) * (1.0 + 3.0 * s) + 0.5, 0.0, 1.0);
    }
    if (pattern == 1) {
        float n = caeFbm(vec3(c, z), period, octaves);
        return pow(clamp(1.0 - abs(2.0 * n - 1.0), 0.0, 1.0), 1.0 + 6.0 * s);
    }
    if (pattern == 2) {
        float n = caeFbm(vec3(c.x, c.y * 2.0, z), period, min(octaves, 2));
        return exp(-abs(2.0 * n - 1.0) * (8.0 + 50.0 * s));
    }
    if (pattern == 3) {
        float n = caeFbm(vec3(c.x, c.y * 8.0, z), period, min(octaves, 2));
        return pow(n, 1.0 + 4.0 * s);
    }
    if (pattern == 4) {
        vec2 ip = floor(c);
        vec2 fp = c - ip;
        float f1 = 8.0, f2 = 8.0;
        for (int j = -1; j <= 1; j++) {
            for (int i = -1; i <= 1; i++) {
                int cx = caeWrap(int(ip.x) + i, period), cy = int(ip.y) + j;
                vec2 o = vec2(caeHash3(cx, cy, 7), caeHash3(cx, cy, 11));
                o = 0.5 + 0.35 * sin(z * 1.7 + 6.2831853 * o);
                vec2 r = vec2(float(i), float(j)) + o - fp;
                float dd = dot(r, r);
                if (dd < f1) { f2 = f1; f1 = dd; } else if (dd < f2) { f2 = dd; }
            }
        }
        float edge = sqrt(f2) - sqrt(f1);
        return 1.0 - smoothstep(0.0, 0.03 + 0.25 * (1.0 - s), edge);
    }
    if (pattern == 5) {
        float n = caeFbm(vec3(c.x, 0.37, z), period, octaves);
        n = mix(n, caeNoise3(vec3(c.x, c.y * 0.5, z + 9.0), period), 0.25);
        return pow(n, 1.0 + 5.0 * s) * (1.0 + 2.0 * s);
    }
    if (pattern == 6) return pow(0.5 + 0.5 * cos(6.2831853 * c.y), 1.0 + 8.0 * s);
    if (pattern == 7) return pow(0.5 + 0.5 * cos(6.2831853 * c.x), 1.0 + 8.0 * s);
    if (pattern == 8) {
        vec2 ip = floor(c);
        vec2 fp = c - ip;
        int cx = caeWrap(int(ip.x), period), cy = int(ip.y);
        float h = caeHash3(cx, cy, 3);
        if (h < 0.2) return 0.0;
        float d = 1.0;
        for (int k = 0; k < 3; k++) {
            int ia = int(caeHash3(cx, cy, 20 + k) * 9.0), ib = int(caeHash3(cx, cy, 40 + k) * 9.0);
            if (ib == ia) ib = (ia + 4) - 9 * ((ia + 4) / 9);
            vec2 pa = vec2(0.2 + 0.3 * float(ia - 3 * (ia / 3)), 0.2 + 0.3 * float(ia / 3));
            vec2 pb = vec2(0.2 + 0.3 * float(ib - 3 * (ib / 3)), 0.2 + 0.3 * float(ib / 3));
            vec2 pq = fp - pa, ba = pb - pa;
            float t = clamp(dot(pq, ba) / max(dot(ba, ba), 1e-6), 0.0, 1.0);
            d = min(d, length(pq - ba * t));
        }
        float w = 0.035 + 0.05 * (1.0 - s);
        return (1.0 - smoothstep(w, w + 0.03, d)) * (0.65 + 0.35 * sin(z * 2.0 + h * 6.2831853));
    }
    return 1.0;
}

// Coordinate of one layer. l0 = (code, scale u, scale v, amount), l1 = (speed u, speed v, evolve, sharpness); code bits
// 0-3 pattern, 4-6 target, 7 op, 8-9 space (0 auto, 1 planar, 2 polar), 10-11 octaves - 1. g = (time, warp, distort,
// seed), scale = material scale multiplier. Polar coordinates on radial hosts use a whole number of repetitions around
// the circle (seamless). Returns the coordinate; period, z (evolution) through out parameters.
vec2 caeLayerCoord(vec4 l0, vec4 l1, vec4 g, float scale, vec2 planar, vec2 polar, bool radial, out int period, out float z) {
    int code = int(l0.x + 0.5);
    int space = (code >> 8) & 3;
    bool usePolar = radial && space != 1;
    vec2 sc = l0.yz * scale;
    period = 0;
    if (usePolar) {
        period = max(int(floor(sc.x + 0.5)), 1);
        sc.x = float(period);
    }
    vec2 c = (usePolar ? polar : planar) * sc + l1.xy * g.x + vec2(g.w * 31.7, g.w * 17.3);
    z = g.x * l1.z + g.w * 5.1;
    if (g.y > 0.0) {
        float wx = caeNoise3(vec3(c, z * 0.5 + 5.0), period), wy = caeNoise3(vec3(c, z * 0.5 + 41.0), period);
        c += (vec2(wx, wy) - 0.5) * (2.0 * g.y);
    }
    return c;
}

// Applies a layer value v to the multipliers m = (core, halo, body, rim).
void caeApplyLayer(int code, float amount, float v, inout vec4 m) {
    int target = (code >> 4) & 7;
    float f = ((code >> 7) & 1) == 0 ? mix(1.0, v, clamp(amount, 0.0, 1.0)) : 1.0 + v * amount;
    if (target == 0) m *= f;
    else if (target == 1) m.x *= f;
    else if (target == 2) m.y *= f;
    else if (target == 3) m.z *= f;
    else if (target == 4) m.w *= f;
    else { m.x *= f; m.y *= f; }
}

// Signed profile distortion (-amount..amount) at a planar position (radial hosts: their cartesian position).
float caeDistortion(vec2 p, float time, float amount, float seed) {
    if (amount <= 0.0) return 0.0;
    float n = caeNoise3(vec3(p.x * 2.0 + seed * 13.0, p.y * 1.5, time * 1.3), 0)
        + 0.5 * caeNoise3(vec3(p.x * 4.3, p.y * 3.1 + seed * 7.0, time * 2.1 + 7.0), 0);
    return (n / 1.5 - 0.5) * 2.0 * amount;
}

// Full material without a texture layer: multipliers (core, halo, body, rim) and the hot weight 0..1. A layer whose
// code is negative is absent.
vec4 caeMaterial(vec4 a0, vec4 a1, vec4 b0, vec4 b1, vec4 g, float scale, vec2 planar, vec2 polar, bool radial,
                 out float hot) {
    vec4 m = vec4(1.0);
    hot = 0.0;
    for (int k = 0; k < 2; k++) {
        vec4 l0 = k == 0 ? a0 : b0, l1 = k == 0 ? a1 : b1;
        if (l0.x < -0.5) continue;
        int code = int(l0.x + 0.5);
        int period;
        float z;
        vec2 c = caeLayerCoord(l0, l1, g, scale, planar, polar, radial, period, z);
        int pattern = code & 15;
        float v = pattern == 9 ? 1.0 : caePattern(pattern, c, z, l1.w, period, ((code >> 10) & 3) + 1);
        caeApplyLayer(code, l0.w, v, m);
        hot = max(hot, v);
    }
    return m;
}
