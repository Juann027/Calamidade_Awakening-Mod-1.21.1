#version 150
#moj_import <fog.glsl>
#moj_import <calamidade_awakening:calamidade_emission.glsl>

uniform sampler2D Sampler0;
// 0.16.1: per-trail emission rows of this frame (RGBA32F, TrailEmission: 41 texels per row; 50 since 0.16.4, the
// extended texels read only when the row's flags ask for them).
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

// 0.16.4: a material layer whose pattern is TEXTURE samples the host texture (luminance × alpha) at its coordinate.
float textureLayer(vec2 c, vec4 p4) {
    vec4 t = texture(Sampler0, vec2(c.x, mix(p4.x, p4.y, fract(c.y))));
    return dot(t.rgb, vec3(0.2126, 0.7152, 0.0722)) * t.a;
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
    int flags = codes >> 8;
    // 0.16.4: extended controls (rim, heat, texture detail, primitive shape) and the procedural material.
    bool ext = (flags & 16) != 0, hasMat = (flags & 32) != 0;
    // 0.16.8: particle looks: life fraction from the vertex, vertex color tint and fade.
    bool particle = (flags & 64) != 0;
    vec4 x41 = vec4(0.0), x42 = vec4(0.0), x43 = vec4(0.0);
    if (ext) { x41 = row(41); x42 = row(42); x43 = row(43); }
    int shapeMode = ext ? int(x42.z + 0.5) : 0;
    // Body coordinate: -1..1 across the trail itself, beyond it the outer halo (sweeps: past the tip only).
    bool tipOnly = (flags & 8) != 0;
    float b;
    vec2 texUV, planar, polar;
    float age = trailAge;
    float arcMask = 1.0;
    if (shapeMode == 1) {
        // Radial primitive: texCoord0 is the position in body radii (1 = the body's outer edge), exact per pixel.
        float rot = 6.2831853 * x43.z;
        vec2 q = mat2(cos(rot), -sin(rot), sin(rot), cos(rot)) * texCoord0;
        float r = length(q);
        float ang = atan(q.y, q.x) / 6.2831853 + 0.5;
        b = (r - x43.x) / max(x43.y, 1e-4);
        if (x42.w < 0.999) {
            float da = abs(ang - 0.5);
            arcMask = 1.0 - smoothstep(0.5 * x42.w - 0.015, 0.5 * x42.w, da);
        }
        vec2 uvq = clamp(q * 0.5 + 0.5, 0.0, 1.0);
        texUV = vec2(uvq.x + x43.w, mix(p4.x, p4.y, uvq.y));
        planar = q;
        polar = vec2(ang, x43.x > 1e-4 ? (clamp(b, -1.0, 1.0) + 1.0) * 0.5 : r);
        age = particle ? trailAge : clamp(abs(b), 0.0, 1.0);
    } else {
        b = tipOnly ? -1.0 + (trailData.x + 1.0) * (1.0 + spread) : trailData.x * (1.0 + spread);
        float vb0 = (clamp(b, -1.0, 1.0) + 1.0) * 0.5;
        texUV = vec2(texCoord0.x, mix(p4.x, p4.y, vb0));
        planar = vec2(texCoord0.x, b);
        polar = planar;
    }
    vec4 g = vec4(0.0), hotRow = vec4(0.0);
    if (hasMat) {
        g = row(48);
        hotRow = row(49);
        b += caeDistortion(planar, g.x, g.z, g.w);
    }
    float ab = abs(b);
    float vb = (clamp(b, -1.0, 1.0) + 1.0) * 0.5;
    vec4 tex = texture(Sampler0, texUV);
    int coreMode = codes & 7, haloMode = (codes >> 3) & 7, maskMode = (codes >> 6) & 3;
    bool alongSet = (flags & 1) != 0, covering = (flags & 2) != 0, premultTex = (flags & 4) != 0;
    float soft = clamp(trailData.y, 0.0, 1.0);
    float bodyMask = ab < 1.0 ? (soft > 0.001 ? smoothstep(0.0, soft, 1.0 - ab) : 1.0) : 0.0;
    float fade = linear_fog_fade(vertexDistance, FogStart, FogEnd) * arcMask;
    // Texture masks of the emissive terms.
    float mCore = 1.0, mHalo = 1.0, mBody = tex.a;
    if (maskMode == 1) { mCore = tex.a; mHalo = tex.a; }
    else if (maskMode == 2) { float l = dot(tex.rgb, vec3(0.2126, 0.7152, 0.0722)) * tex.a; mCore = l; mHalo = l; }
    else if (maskMode == 3) { mCore = tex.r * tex.a; mHalo = tex.g * tex.a; mBody = tex.b * tex.a; }
    // 0.16.4 texture detail: part of the mask moves after the tone, so the texture survives any luminosity.
    float detail = ext ? x42.y : 0.0;
    float post = 1.0;
    if (detail > 0.0 && maskMode != 0) {
        float maskAll = maskMode == 1 ? tex.a : maskMode == 2 ? mCore : max(tex.r, max(tex.g, tex.b)) * tex.a;
        mCore = mix(mCore, 1.0, detail);
        mHalo = mix(mHalo, 1.0, detail);
        mBody = mix(mBody, 1.0, detail);
        post = mix(1.0, maskAll, detail);
    }
    // Transverse profile (linear light).
    float coreW = p0.w;
    float d = shapeMode == 2 ? 0.0 : caeDistance(b, p3.y);
    float ca = coreW > 1e-4 ? caeFalloff(d / coreW, coreMode) : 0.0;
    float hk = caeHaloPosition(d, coreW, spread);
    float ha = d <= coreW ? 1.0 : caeFalloff(hk, haloMode);
    vec4 m = vec4(1.0);
    float hot = 0.0;
    if (hasMat) {
        // Procedural material layers (TEXTURE layers sample this host's texture).
        for (int k = 0; k < 2; k++) {
            vec4 l0 = row(44 + 2 * k), l1 = row(45 + 2 * k);
            if (l0.x < -0.5) continue;
            int code = int(l0.x + 0.5);
            int period;
            float z;
            vec2 c = caeLayerCoord(l0, l1, g, hotRow.w, planar, polar, shapeMode == 1, period, z);
            int pattern = code & 15;
            float v = pattern == 9 ? textureLayer(c, p4) : caePattern(pattern, c, z, l1.w, period, ((code >> 10) & 3) + 1);
            caeApplyLayer(code, l0.w, v, m);
            hot = max(hot, v);
        }
    }
    vec4 along = lut16(9, age);
    float energy = alongSet ? along.w * p4.w * (particle ? vertexColor.a : 1.0) : vertexColor.a;
    vec3 particleTint = particle ? caeToLinear(vertexColor.rgb) : vec3(1.0);
    vec3 coreC = ext ? caeHeat(p0.rgb, ca, x42.x) : p0.rgb;
    vec3 glowL = coreC * ca * mCore * m.x + mix(p1.rgb, p2.rgb, hk) * ha * mHalo * m.y;
    if (ext) glowL += x41.rgb * caeRim(shapeMode == 2 ? ab : d, x41.w) * mHalo * m.w;
    if (hasMat) glowL += hotRow.rgb * hot * hot * (ca + 0.5 * ha);
    vec3 emitL = glowL * across8(vb) * along.rgb * energy * particleTint;
    vec3 bodyL = vec3(0.0);
    if (!covering) {
        vec3 edgeC = mix(row(5).rgb, row(6).rgb, vb);
        vec3 texC = maskMode == 3 ? vec3(1.0) : caeToLinear(premultTex && tex.a > 1e-4 ? tex.rgb / tex.a : tex.rgb);
        bodyL = lut16(25, age).rgb * edgeC * texC * particleTint * (p3.x * bodyMask * mBody * vertexColor.a * m.z);
    }
    if (CaGlow > 0.5) {
        // Shared glow buffer: linear energy × bloom strength; alpha carries luminance × radius (radius estimate).
        // Tone-bounded energy: a very intense core spreads as much as a merely bright one (predictable bloom).
        vec3 gl = caeTone(emitL + bodyL, 0.0) * p3.w * fade * post;
        float l = dot(gl, vec3(0.2126, 0.7152, 0.0722));
        if (l < 1e-5) discard;
        fragColor = vec4(gl, l * p4.z);
        return;
    }
    float whiteHot = p2.w;
    if (!covering) {
        // Light (premultiplied blend, ONE / ONE_MINUS_SRC_ALPHA): alpha 0 is pure additive light; the optional
        // backdrop darkens what lies behind the body so a saturated color stays saturated over a bright sky.
        vec3 c = caeToDisplay(caeTone(emitL + bodyL, whiteHot)) * fade * post;
        float backdrop = row(5).w * bodyMask * mBody * vertexColor.a * fade;
        if (c.r + c.g + c.b < 1e-4 && backdrop < 1e-3) discard;
        fragColor = vec4(c, backdrop);
        return;
    }
    // Covering body (0.16.0 look) plus the emission added on top; premultiplied output, ONE / ONE_MINUS_SRC_ALPHA.
    float intensity = max(trailData.z, 0.0) * 8.0;
    vec3 e = caeToDisplay(caeTone(emitL, whiteHot)) * fade * post;
    vec4 bodyP;
    float cover = m.z * arcMask;
    if (premultTex) {
        float k = vertexColor.a * bodyMask * fade * m.z;
        bodyP = vec4(tex.rgb * vertexColor.rgb * intensity * k, tex.a * k);
    } else {
        float a = tex.a * vertexColor.a * bodyMask * cover;
        vec4 f = linear_fog(vec4(tex.rgb * vertexColor.rgb * intensity, a), vertexDistance, FogStart, FogEnd, FogColor);
        bodyP = vec4(f.rgb * a, a);
    }
    if (bodyP.a < 0.002 && e.r + e.g + e.b < 1e-4) discard;
    fragColor = vec4(bodyP.rgb + e, bodyP.a);
}
