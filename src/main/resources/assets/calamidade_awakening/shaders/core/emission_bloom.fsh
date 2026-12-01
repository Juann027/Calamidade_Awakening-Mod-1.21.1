#version 150
#moj_import <calamidade_awakening:calamidade_emission.glsl>

// Calamidade 0.16.1 selective bloom composite (EmissionGlow). Sampler0 is the shared glow buffer (RGBA16F, tone-bounded
// linear energy of the trails that asked for bloom, alpha = luminance × radius) with its mipmap chain; each level is a
// box blur twice as wide as the one before. Levels 1..N are reconstructed with a cubic B-spline (4 bilinear taps per
// level, no blocks), weighted around a center level chosen by the energy-weighted radius of the neighbourhood, and
// added once to the scene (0.16.4: screen blend ONE_MINUS_DST_COLOR, ONE; 0.16.1 added it with ONE, ONE).
uniform sampler2D Sampler0;
// x: strength (quality × screen-effects intensity), y: levels (2..6)
uniform vec4 CaBloom;

in vec2 texCoord;

out vec4 fragColor;

vec4 bspline(float level) {
    vec2 size = vec2(textureSize(Sampler0, int(level)));
    vec2 st = texCoord * size - 0.5;
    vec2 i = floor(st);
    vec2 f = st - i;
    vec2 f2 = f * f, f3 = f2 * f;
    vec2 w0 = (-f3 + 3.0 * f2 - 3.0 * f + 1.0) / 6.0;
    vec2 w1 = (3.0 * f3 - 6.0 * f2 + 4.0) / 6.0;
    vec2 w2 = (-3.0 * f3 + 3.0 * f2 + 3.0 * f + 1.0) / 6.0;
    vec2 w3 = f3 / 6.0;
    vec2 g0 = w0 + w1, g1 = w2 + w3;
    vec2 h0 = (i - 1.0 + w1 / g0 + 0.5) / size;
    vec2 h1 = (i + 1.0 + w3 / g1 + 0.5) / size;
    return g0.y * (g0.x * textureLod(Sampler0, vec2(h0.x, h0.y), level) + g1.x * textureLod(Sampler0, vec2(h1.x, h0.y), level))
         + g1.y * (g0.x * textureLod(Sampler0, vec2(h0.x, h1.y), level) + g1.x * textureLod(Sampler0, vec2(h1.x, h1.y), level));
}

void main() {
    float levels = clamp(CaBloom.y, 2.0, 6.0);
    vec4 wide = bspline(levels);
    float lum = dot(wide.rgb, vec3(0.2126, 0.7152, 0.0722));
    float radius = lum > 1e-6 ? clamp(wide.a / lum, 0.0, 1.0) : 0.5;
    float center = 1.0 + radius * (levels - 1.0);
    vec3 sum = vec3(0.0);
    for (int i = 1; i <= 6; i++) {
        float l = float(i);
        if (l > levels) break;
        float x = (l - center) / 1.25;
        sum += bspline(l).rgb * exp(-0.5 * x * x);
    }
    vec3 glow = min(sum * CaBloom.x, vec3(1.0));
    if (glow.r + glow.g + glow.b < 1e-5) discard;
    fragColor = vec4(caeToDisplay(glow), 1.0);
}
