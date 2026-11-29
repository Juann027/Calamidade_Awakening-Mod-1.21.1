#version 150
#moj_import <calamidade_awakening:calamidade_emission.glsl>

// Calamidade 0.16.1 selective bloom composite (EmissionGlow). Sampler0 is the shared glow buffer (RGBA16F, linear
// energy of the trails that asked for bloom, alpha = luminance × radius) with its mipmap chain; each level is a box
// blur twice as wide as the one before. Levels 1..N are read with a 4-tap tent, weighted around a center level chosen
// by the energy-weighted radius of the pixel's neighbourhood, and added once to the scene (blend ONE, ONE).
uniform sampler2D Sampler0;
// x: strength (quality × screen-effects intensity), y: levels (2..6)
uniform vec4 CaBloom;

in vec2 texCoord;

out vec4 fragColor;

vec4 tap(float level) {
    vec2 ts = 1.0 / vec2(textureSize(Sampler0, int(level)));
    return 0.25 * (textureLod(Sampler0, texCoord + ts * vec2(-0.5, -0.5), level)
        + textureLod(Sampler0, texCoord + ts * vec2(0.5, -0.5), level)
        + textureLod(Sampler0, texCoord + ts * vec2(-0.5, 0.5), level)
        + textureLod(Sampler0, texCoord + ts * vec2(0.5, 0.5), level));
}

void main() {
    float levels = clamp(CaBloom.y, 2.0, 6.0);
    vec4 wide = textureLod(Sampler0, texCoord, levels);
    float lum = dot(wide.rgb, vec3(0.2126, 0.7152, 0.0722));
    float radius = lum > 1e-6 ? clamp(wide.a / lum, 0.0, 1.0) : 0.5;
    float center = 1.0 + radius * (levels - 1.0);
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    for (int i = 1; i <= 6; i++) {
        float l = float(i);
        if (l > levels) break;
        float x = (l - center) / 1.25;
        float w = exp(-0.5 * x * x);
        sum += tap(l).rgb * w;
        weights += w;
    }
    vec3 glow = sum / max(weights, 1e-4) * CaBloom.x;
    if (glow.r + glow.g + glow.b < 1e-5) discard;
    fragColor = vec4(caeToDisplay(caeTone(glow, 0.0)), 1.0);
}
