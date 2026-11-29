#version 150
#moj_import <fog.glsl>
#moj_import <calamidade_awakening:calamidade_emission.glsl>

uniform sampler2D Sampler0;
// 0.16.1: per-trail emission rows of this frame (RGBA32F, TrailEmission: 41 texels per row).
uniform sampler2D CaEmissionData;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
// 0 = straight alpha, 1 = additive, 2 = premultiplied alpha (the texture's RGB is already multiplied by its alpha).
uniform float CaBlend;
// 0.16.1: 1 while drawing into the shared glow buffer (selective bloom): linear emission only.
uniform float CaGlow;

in vec2 texCoord0;
in vec4 vertexColor;
in vec3 trailData;
in float vertexDistance;
flat in int trailRow;
in float trailAge;

out vec4 fragColor;

vec4 row(int k) {
    return texelFetch(CaEmissionData, ivec2(k, trailRow - 1), 0);
}

// 16-entry look-up table starting at texel k, linear between entries.
vec4 lut16(int k, float t) {
    float x = clamp(t, 0.0, 1.0) * 15.0;
    int i = min(int(x), 14);
    return mix(row(k + i), row(k + i + 1), x - float(i));
}

float across8(float t) {
    vec4 a = row(7), b = row(8);
    float x = clamp(t, 0.0, 1.0) * 7.0;
    int i = min(int(x), 6);
    float f = x - float(i);
    float v0 = i < 4 ? a[i] : b[i - 4];
    float v1 = i + 1 < 4 ? a[i + 1] : b[i - 3];
    return mix(v0, v1, f);
}

void legacy() {
    vec4 tex = texture(Sampler0, texCoord0);
    float edge = 1.0 - abs(trailData.x);
    float soft = clamp(trailData.y, 0.0, 1.0);
    float mask = soft > 0.001 ? smoothstep(0.0, soft, edge) : 1.0;
    float intensity = max(trailData.z, 0.0) * 8.0;
    float alpha = tex.a * vertexColor.a * mask;
    vec3 rgb = tex.rgb * vertexColor.rgb * intensity;
    if (CaBlend < 0.5) {
        if (alpha < 0.002) discard;
        fragColor = linear_fog(vec4(rgb, alpha), vertexDistance, FogStart, FogEnd, FogColor);
    } else {
        float fade = linear_fog_fade(vertexDistance, FogStart, FogEnd);
        if (CaBlend < 1.5) {
            // Additive: the blend is SRC_ALPHA, ONE; fog fades the light instead of tinting it.
            fragColor = vec4(rgb * fade, alpha);
        } else {
            // Premultiplied: SRC ONE, ONE_MINUS_SRC_ALPHA; color and coverage scale together.
            float k = vertexColor.a * mask * fade;
            fragColor = vec4(tex.rgb * vertexColor.rgb * intensity * k, tex.a * k);
        }
    }
}

void main() {
    if (trailRow <= 0) {
        if (CaGlow > 0.5) discard;
        legacy();
        return;
    }
    vec4 p0 = row(0), p1 = row(1), p2 = row(2), p3 = row(3), p4 = row(4);
    float spread = p1.w;
    int codes = int(p3.z + 0.5);
    // Body coordinate: -1..1 across the trail itself, beyond it the outer halo (sweeps: past the tip only).
    bool tipOnly = ((codes >> 8) & 8) != 0;
    float b = tipOnly ? -1.0 + (trailData.x + 1.0) * (1.0 + spread) : trailData.x * (1.0 + spread);
    float ab = abs(b);
    float vb = (clamp(b, -1.0, 1.0) + 1.0) * 0.5;
    vec4 tex = texture(Sampler0, vec2(texCoord0.x, mix(p4.x, p4.y, vb)));
    int coreMode = codes & 7, haloMode = (codes >> 3) & 7, maskMode = (codes >> 6) & 3, flags = codes >> 8;
    bool alongSet = (flags & 1) != 0, covering = (flags & 2) != 0, premultTex = (flags & 4) != 0;
    float soft = clamp(trailData.y, 0.0, 1.0);
    float bodyMask = ab < 1.0 ? (soft > 0.001 ? smoothstep(0.0, soft, 1.0 - ab) : 1.0) : 0.0;
    float fade = linear_fog_fade(vertexDistance, FogStart, FogEnd);
    // Texture masks of the emissive terms.
    float mCore = 1.0, mHalo = 1.0, mBody = tex.a;
    if (maskMode == 1) { mCore = tex.a; mHalo = tex.a; }
    else if (maskMode == 2) { float l = dot(tex.rgb, vec3(0.2126, 0.7152, 0.0722)) * tex.a; mCore = l; mHalo = l; }
    else if (maskMode == 3) { mCore = tex.r * tex.a; mHalo = tex.g * tex.a; mBody = tex.b * tex.a; }
    // Transverse profile (linear light).
    float coreW = p0.w;
    float d = caeDistance(b, p3.y);
    float ca = coreW > 1e-4 ? caeFalloff(d / coreW, coreMode) : 0.0;
    float hk = caeHaloPosition(d, coreW, spread);
    float ha = d <= coreW ? 1.0 : caeFalloff(hk, haloMode);
    vec4 along = lut16(9, trailAge);
    float energy = alongSet ? along.w * p4.w : vertexColor.a;
    vec3 emitL = (p0.rgb * ca * mCore + mix(p1.rgb, p2.rgb, hk) * ha * mHalo) * across8(vb) * along.rgb * energy;
    vec3 bodyL = vec3(0.0);
    if (!covering) {
        vec3 edgeC = mix(row(5).rgb, row(6).rgb, vb);
        vec3 texC = maskMode == 3 ? vec3(1.0) : caeToLinear(premultTex && tex.a > 1e-4 ? tex.rgb / tex.a : tex.rgb);
        bodyL = lut16(25, trailAge).rgb * edgeC * texC * (p3.x * bodyMask * mBody * vertexColor.a);
    }
    if (CaGlow > 0.5) {
        // Shared glow buffer: linear energy × bloom strength; alpha carries luminance × radius (radius estimate).
        // Tone-bounded energy: a very intense core spreads as much as a merely bright one (predictable bloom).
        vec3 g = caeTone(emitL + bodyL, 0.0) * p3.w * fade;
        float l = dot(g, vec3(0.2126, 0.7152, 0.0722));
        if (l < 1e-5) discard;
        fragColor = vec4(g, l * p4.z);
        return;
    }
    float whiteHot = p2.w;
    if (!covering) {
        // Light (premultiplied blend, ONE / ONE_MINUS_SRC_ALPHA): alpha 0 is pure additive light; the optional
        // backdrop darkens what lies behind the body so a saturated color stays saturated over a bright sky.
        vec3 c = caeToDisplay(caeTone(emitL + bodyL, whiteHot)) * fade;
        float backdrop = row(5).w * bodyMask * mBody * vertexColor.a * fade;
        if (c.r + c.g + c.b < 1e-4 && backdrop < 1e-3) discard;
        fragColor = vec4(c, backdrop);
        return;
    }
    // Covering body (0.16.0 look) plus the emission added on top; premultiplied output, ONE / ONE_MINUS_SRC_ALPHA.
    float intensity = max(trailData.z, 0.0) * 8.0;
    vec3 e = caeToDisplay(caeTone(emitL, whiteHot)) * fade;
    vec4 bodyP;
    if (premultTex) {
        float k = vertexColor.a * bodyMask * fade;
        bodyP = vec4(tex.rgb * vertexColor.rgb * intensity * k, tex.a * k);
    } else {
        float a = tex.a * vertexColor.a * bodyMask;
        vec4 f = linear_fog(vec4(tex.rgb * vertexColor.rgb * intensity, a), vertexDistance, FogStart, FogEnd, FogColor);
        bodyP = vec4(f.rgb * a, a);
    }
    if (bodyP.a < 0.002 && e.r + e.g + e.b < 1e-4) discard;
    fragColor = vec4(bodyP.rgb + e, bodyP.a);
}
