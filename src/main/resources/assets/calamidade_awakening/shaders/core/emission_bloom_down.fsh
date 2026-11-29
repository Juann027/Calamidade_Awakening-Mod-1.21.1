#version 150

// Calamidade 0.16.1 selective bloom downsample (EmissionGlow): writes mip level L of the glow buffer from level L-1
// (the only level visible to the sampler during the pass) with the 13-tap filter of a dual-filter bloom, so each
// level is a stable, alias-free blur of the one before (a box mip of a thin moving line would pulse and lump).
uniform sampler2D Sampler0;
// xy: texel size of the source level
uniform vec4 CaDown;

in vec2 texCoord;

out vec4 fragColor;

vec4 tap(vec2 o) {
    return textureLod(Sampler0, texCoord + CaDown.xy * o, 0.0);
}

void main() {
    vec4 e = tap(vec2(0.0));
    vec4 corners = tap(vec2(-2.0, 2.0)) + tap(vec2(2.0, 2.0)) + tap(vec2(-2.0, -2.0)) + tap(vec2(2.0, -2.0));
    vec4 sides = tap(vec2(0.0, 2.0)) + tap(vec2(-2.0, 0.0)) + tap(vec2(2.0, 0.0)) + tap(vec2(0.0, -2.0));
    vec4 inner = tap(vec2(-1.0, 1.0)) + tap(vec2(1.0, 1.0)) + tap(vec2(-1.0, -1.0)) + tap(vec2(1.0, -1.0));
    fragColor = e * 0.125 + corners * 0.03125 + sides * 0.0625 + inner * 0.125;
}
