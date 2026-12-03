#version 150
#moj_import <calamidade_awakening:calamidade_emission.glsl>
#moj_import <calamidade_awakening:calamidade_solid.glsl>
// Calamidade 0.16.1: a celestial override (replacement sun or moon). Output is premultiplied for the blend
// (ONE, ONE_MINUS_SRC_ALPHA): rgb = light added to the sky, a = how much of the sky behind it covers (0 for the
// additive vanilla-like composition). Without an emission the texture is drawn exactly like the vanilla body
// (texel rgb × alpha × tint); with one, the analytic core and halo are measured radially from the disc center in
// linear light and toned with the shared hue-preserving tone.
// 0.16.2: the coverage is the surface opacity (CaCelA.w, 0 additive .. 1 solid) times the texture alpha, independent of
// the light; with the DISC silhouette (CaCelC.w) an analytic circle of the disc radius, antialiased to one screen pixel,
// clips the texture (clean round outlines at any size, whatever the texture resolution).

uniform sampler2D Sampler0;
uniform vec4 CaCelA;     // x extent (texture half-sizes), y disc radius (fraction of the half-size), z 1 = emission, w surface opacity
uniform vec4 CaCelTint;  // rgb tint × intensity (display space without emission, linear with it), a opacity × share × weather
uniform vec4 CaCelRect;  // texture cell (u0, v0, u1, v1)
uniform vec4 CaCelRect2; // next cell of an animated sheet
uniform vec4 CaCelB;     // x blend toward the next cell, y mask (Emission.Mask ordinal), z white-hot, w backdrop
uniform vec4 CaCelCore;  // core: linear rgb × intensity, w core width (fraction of the disc radius)
uniform vec4 CaCelInner; // inner halo: linear rgb × intensity, w spread (disc radii past the edge)
uniform vec4 CaCelOuter; // outer halo: linear rgb × intensity, w body intensity
uniform vec4 CaCelC;     // x core falloff, y halo falloff (Emission.Falloff ordinals), z gain, w 1 = DISC silhouette
uniform vec4 CaCelGradA; // radial gradient: tint at the center (linear rgb)
uniform vec4 CaCelGradB; // radial gradient: tint at the end of the halo (linear rgb)
uniform vec4 CaCelAcrA;  // 0.16.2: Emission.across as a radial profile, samples 0..3 (center .. edge)
uniform vec4 CaCelAcrB;  // samples 4..7
uniform vec4 CaCelS;     // 0.16.9: x 1 = analytical solid body, y its row in CaSolidData
uniform sampler2D CaSolidData; // 0.16.9: solid body rows (calamidade_solid.glsl, base 0)

in vec2 vLocal;

out vec4 fragColor;

void main() {
    vec2 p = vLocal;
    if (CaCelS.x > 0.5) {
        // 0.16.9: an analytical solid body; the texture is its surface map. The quad's local y grows toward the
        // bottom of the image: the billboard frame (y to the top) is -p, with right and up negated on the CPU.
        float disc = max(CaCelA.y, 1e-3);
        vec2 sq = -p / disc;
        float foot = max(fwidth(sq.x), fwidth(sq.y));
        vec4 body;
        vec3 glow;
        casShade(CaSolidData, int(CaCelS.y + 0.5), 0, Sampler0, CaCelRect, 0.0, sq, foot, body, glow);
        vec3 light = body.rgb * CaCelTint.rgb + glow;
        float whiteHot = 0.0;
        if (CaCelA.z > 0.5) {
            // A star's core and corona from its emission (measured from the disc center).
            float d = length(p) / disc;
            float coreAmount, haloAmount;
            vec3 profile = caeProfile(d, CaCelCore.w, int(CaCelC.x + 0.5), CaCelCore.rgb, CaCelInner.rgb, CaCelOuter.rgb,
                CaCelInner.w, int(CaCelC.y + 0.5), coreAmount, haloAmount);
            float rr = clamp(length(p) / (disc * (1.0 + CaCelInner.w)), 0.0, 1.0);
            light = profile * mix(CaCelGradA.rgb, CaCelGradB.rgb, rr) * CaCelC.z + body.rgb * CaCelTint.rgb * CaCelOuter.w + glow;
            whiteHot = CaCelB.z;
        }
        float covered = body.a * clamp(CaCelA.w, 0.0, 1.0);
        vec3 display = caeToDisplay(caeTone(light, whiteHot));
        if (display.r + display.g + display.b + covered < 1.0 / 1024.0) discard;
        fragColor = vec4(display * CaCelTint.a, clamp(covered, 0.0, 1.0) * CaCelTint.a);
        return;
    }
    vec4 tex = vec4(0.0);
    if (abs(p.x) <= 1.0 && abs(p.y) <= 1.0) {
        vec2 st = p * 0.5 + 0.5;
        tex = texture(Sampler0, mix(CaCelRect.xy, CaCelRect.zw, st));
        if (CaCelB.x > 0.0) tex = mix(tex, texture(Sampler0, mix(CaCelRect2.xy, CaCelRect2.zw, st)), CaCelB.x);
    }
    float disc = max(CaCelA.y, 1e-3);
    if (CaCelC.w > 0.5) {
        // Analytic outline: one screen pixel of antialiasing at the disc edge.
        float rr = length(p);
        float aa = max(fwidth(rr), 1e-5);
        tex.a *= 1.0 - smoothstep(disc - aa, disc + aa * 0.5, rr);
        tex.rgb *= step(1e-6, tex.a);
    }
    float alpha = CaCelTint.a;
    float surface = clamp(CaCelA.w, 0.0, 1.0);
    if (CaCelA.z < 0.5) {
        if (tex.a <= 0.0) discard;
        fragColor = vec4(tex.rgb * tex.a * CaCelTint.rgb * alpha, tex.a * surface * alpha);
        return;
    }
    float d = length(p) / disc;
    float spread = CaCelInner.w;
    if (d > 1.0 + spread && tex.a <= 0.0) discard;
    float coreAmount, haloAmount;
    vec3 profile = caeProfile(d, CaCelCore.w, int(CaCelC.x + 0.5), CaCelCore.rgb, CaCelInner.rgb, CaCelOuter.rgb, spread,
        int(CaCelC.y + 0.5), coreAmount, haloAmount);
    vec3 core = CaCelCore.rgb * coreAmount;
    vec3 halo = profile - core;
    float ax = clamp(d, 0.0, 1.0) * 7.0;
    int ai = int(floor(ax));
    int aj = min(ai + 1, 7);
    float acr = mix(ai < 4 ? CaCelAcrA[ai] : CaCelAcrB[ai - 4], aj < 4 ? CaCelAcrA[aj] : CaCelAcrB[aj - 4], ax - float(ai));
    core *= acr;
    halo *= acr;
    int mask = int(CaCelB.y + 0.5);
    float lum = dot(tex.rgb, vec3(0.2126, 0.7152, 0.0722));
    float bodyMask = 1.0;
    // The halo is analytic around the disc and is never cut by the texture; the mask shapes the core (and, with
    // CHANNELS, the halo inside the texture and the body).
    if (mask == 1) core *= tex.a;
    else if (mask == 2) core *= lum * tex.a;
    else if (mask == 3) { core *= tex.r * tex.a; bodyMask = tex.b; if (tex.a > 0.0) halo *= mix(1.0, tex.g, tex.a); }
    vec3 body = caeToLinear(tex.rgb) * tex.a * CaCelTint.rgb * CaCelOuter.w * bodyMask;
    float r = clamp(length(p) / (disc * (1.0 + spread)), 0.0, 1.0);
    vec3 grad = mix(CaCelGradA.rgb, CaCelGradB.rgb, r);
    vec3 light = (core + halo + body) * grad * CaCelC.z;
    vec3 display = caeToDisplay(caeTone(light, CaCelB.z));
    float covered = tex.a * surface;
    covered = max(covered, CaCelB.w * (1.0 - smoothstep(0.97, 1.0, d)));
    fragColor = vec4(display * alpha, clamp(covered, 0.0, 1.0) * alpha);
}
