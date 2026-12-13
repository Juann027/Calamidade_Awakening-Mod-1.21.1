#version 150
#moj_import <calamidade_awakening:portal_mask.glsl>
#moj_import <calamidade_awakening:sky_objects.glsl>
#moj_import <calamidade_awakening:calamidade_emission.glsl>
#moj_import <calamidade_awakening:calamidade_solid.glsl>

in vec2 vCorner;
in vec3 vWorld;
flat in vec4 vObjA;
flat in vec4 vObjB;
flat in vec4 vTint;
flat in vec4 vWeights;
flat in vec4 vRect0;
flat in vec4 vRect1;
flat in vec4 vRect2;
flat in vec4 vRect3;
flat in int vRow;

uniform sampler2D Sampler0;  // textura do sprite, alfa pré-multiplicado na carga (SkyTextures)
uniform sampler2D CaSpriteData;

out vec4 fragColor;

// Um retângulo da textura no canto vCorner, preso meio texel do nível amostrado para dentro: os mipmaps são feitos por
// quadro (SkyTextures: caixa 2 × 2 só até o nível em que todo quadro continua inteiro, vTint.w níveis), então nenhum
// texel lido pertence ao quadro vizinho em tamanho nenhum, sem margem. Derivadas do quadrilátero inteiro (sem costura).
vec4 caSpriteTexel(vec4 r, vec2 corner, vec2 dx, vec2 dy, vec2 size) {
    vec2 span = r.zw - r.xy;
    vec2 gx = dx * span, gy = dy * span;
    float rho = max(length(gx * size), length(gy * size));
    float level = min(max(ceil(log2(max(rho, 1e-8))), 0.0), vTint.w);
    vec2 inset = 0.5 * exp2(level) / size;
    vec2 lo = min(r.xy, r.zw) + inset, hi = max(r.xy, r.zw) - inset;
    vec2 uv = clamp(r.xy + span * corner, lo, max(lo, hi));
    return textureGrad(Sampler0, uv, gx, gy);
}

vec4 caSpriteRow(int k) {
    return texelFetch(CaSpriteData, ivec2(k, vRow), 0);
}

void caMain() {
    // 0.16.2: the quad may reach past the picture (room for an emission halo): corner is the picture's own 0..1.
    vec4 bodyA = caSpriteRow(8);   // extent, disc, emission on, surface
    vec4 bodyB = caSpriteRow(9);   // metric scale x, y (half the smaller side = 1), DISC outline, emission mask
    float extent = max(bodyA.x, 1.0);
    vec2 corner = (vCorner - 0.5) * extent + 0.5;
    vec2 size = vec2(textureSize(Sampler0, 0));
    vec2 dx = dFdx(corner), dy = dFdy(corner);
    vec4 acc = vec4(0.0);
    // 0.16.9: an analytical solid body (calamidade_solid.glsl) replaces the picture lookup; the picture is its map.
    bool solid = caSpriteRow(18).x > 0.5;
    bool inside = !solid && all(greaterThanEqual(corner, vec2(0.0))) && all(lessThanEqual(corner, vec2(1.0)));
    if (inside) {
        // Soma ponderada em alfa pré-multiplicado: a mistura de quadros e de vistas não escurece as bordas.
        acc = vWeights.x * caSpriteTexel(vRect0, corner, dx, dy, size);
        if (vWeights.y > 0.0) acc += vWeights.y * caSpriteTexel(vRect1, corner, dx, dy, size);
        if (vWeights.z > 0.0) acc += vWeights.z * caSpriteTexel(vRect2, corner, dx, dy, size);
        if (vWeights.w > 0.0) acc += vWeights.w * caSpriteTexel(vRect3, corner, dx, dy, size);
    }
    float alpha = clamp(acc.a, 0.0, 1.0);
    vec3 color = alpha > 1e-5 ? acc.rgb / alpha : vec3(0.0);
    // Round metric of the picture: half its smaller side is 1; the disc radius is in those units.
    vec2 q = (corner - 0.5) * 2.0 * bodyB.xy;
    float rr = length(q);
    float disc = max(bodyA.y, 1e-3);
    if (bodyB.z > 0.5) {
        float aa = max(fwidth(rr), 1e-5);
        alpha *= 1.0 - smoothstep(disc - aa, disc + aa * 0.5, rr);
    }
    float surface = clamp(bodyA.w, 0.0, 1.0);
    vec3 world = normalize(vWorld);
    vec4 solidBody = vec4(0.0);
    vec3 solidGlow = vec3(0.0);
    if (solid) {
        // Body radii, y toward the top of the quad (the picture's corner y grows downward).
        vec2 sq = vec2(q.x, -q.y) / disc;
        float foot = max(fwidth(sq.x), fwidth(sq.y));
        casShade(CaSpriteData, vRow, 18, Sampler0, vRect0, vTint.w, sq, foot, solidBody, solidGlow);
        solidBody.rgb *= caeToLinear(vTint.rgb);
        alpha = solidBody.a;
        if (bodyA.z < 0.5) {
            // No emission: the body's light, toned like the emission branch, with the picture's sky reactions.
            vec3 display = caeToDisplay(caeTone(solidBody.rgb * vObjA.z + solidGlow, 0.0));
            vec2 react = caObjReactionWith(vObjB, world);
            float veil = CaVeil.x * vObjA.w;
            float fogv = CaVeil.y * (1.0 - smoothstep(0.0, 0.45, world.y)) * vObjA.w;
            float op = vObjA.y * react.x;
            int blend = int(vObjA.x + 0.5);
            float a = blend == 1 ? 0.0 : (blend == 2 ? step(0.5, alpha) : alpha) * op * surface;
            vec3 grad = mix(CaVeilHorizon, CaVeilTop, smoothstep(0.0, 0.6, world.y));
            vec3 veiled = mix(mix(vec3(0.0), grad, veil), CaVeilFog, fogv) * a;
            vec3 rgb = veiled + display * (op * react.y * (1.0 - veil) * (1.0 - fogv));
            if (rgb.r + rgb.g + rgb.b + a < 1.0 / 1024.0) discard;
            fragColor = vec4(rgb, clamp(a, 0.0, 1.0));
            return;
        }
    }
    if (bodyA.z < 0.5) {
        vec4 pixel = caObjPixelWith(vObjA, vObjB, color * vTint.rgb, alpha, 1.0, world);
        pixel.a *= surface;
        if (pixel.r + pixel.g + pixel.b + pixel.a < 1.0 / 1024.0) discard;
        fragColor = pixel;
        return;
    }
    // Emission (0.16.2): the celestial composition (celestial.fsh), measured from the disc center in linear light.
    vec4 eCore = caSpriteRow(10), eInner = caSpriteRow(11), eOuter = caSpriteRow(12), eC = caSpriteRow(13);
    vec4 gA = caSpriteRow(14), gB = caSpriteRow(15);
    float d = rr / disc;
    float spread = eInner.w;
    if (!solid && d > 1.0 + spread && alpha <= 0.0) discard;
    float coreAmount, haloAmount;
    vec3 profile = caeProfile(d, eCore.w, int(eC.x + 0.5), eCore.rgb, eInner.rgb, eOuter.rgb, spread, int(eC.y + 0.5),
        coreAmount, haloAmount);
    vec3 core = eCore.rgb * coreAmount;
    vec3 halo = profile - core;
    // Radial profile from Emission.across (center 0 .. edge 7), applied to core and halo; past the edge its last value.
    vec4 acA = caSpriteRow(16), acB = caSpriteRow(17);
    float ax = clamp(d, 0.0, 1.0) * 7.0;
    int ai = int(floor(ax));
    float acr0 = ai < 4 ? acA[ai] : acB[ai - 4];
    int aj = min(ai + 1, 7);
    float acr1 = aj < 4 ? acA[aj] : acB[aj - 4];
    float acr = mix(acr0, acr1, ax - float(ai));
    core *= acr;
    halo *= acr;
    int mask = int(bodyB.w + 0.5);
    float lum = dot(color, vec3(0.2126, 0.7152, 0.0722));
    float bodyMask = 1.0;
    if (solid) mask = 0;
    if (mask == 1) core *= alpha;
    else if (mask == 2) core *= lum * alpha;
    else if (mask == 3) { core *= color.r * alpha; bodyMask = color.b; if (alpha > 0.0) halo *= mix(1.0, color.g, alpha); }
    // The image brightness scales the body's own light only: a dark body keeps a bright rim or halo.
    vec3 body = caeToLinear(color * vTint.rgb) * alpha * eOuter.w * bodyMask * vObjA.z;
    float rad = clamp(rr / (disc * (1.0 + spread)), 0.0, 1.0);
    vec3 light = (core + halo + body) * mix(gA.rgb, gB.rgb, rad) * eC.z;
    // 0.16.9: a solid body with an emission (a star's core and corona): the body's own light plus the emission.
    if (solid) light = (core + halo) * mix(gA.rgb, gB.rgb, rad) * eC.z + solidBody.rgb * vObjA.z * eOuter.w + solidGlow;
    vec3 display = caeToDisplay(caeTone(light, eC.w));
    // The sky reactions of the picture (daylight, darkening, horizon, Atmosphere veil) apply to the light and the surface.
    vec2 react = caObjReactionWith(vObjB, world);
    float veil = CaVeil.x * vObjA.w;
    float fogv = CaVeil.y * (1.0 - smoothstep(0.0, 0.45, world.y)) * vObjA.w;
    float op = vObjA.y * react.x;
    int blend = int(vObjA.x + 0.5);
    float a = blend == 1 ? 0.0 : (blend == 2 ? step(0.5, alpha) : alpha) * op * surface;
    a = max(a, gA.w * op * (1.0 - smoothstep(0.97, 1.0, d)));
    vec3 grad = mix(CaVeilHorizon, CaVeilTop, smoothstep(0.0, 0.6, world.y));
    vec3 veiled = mix(mix(vec3(0.0), grad, veil), CaVeilFog, fogv) * a;
    vec3 rgb = veiled + display * (op * react.y * (1.0 - veil) * (1.0 - fogv));
    if (rgb.r + rgb.g + rgb.b + a < 1.0 / 1024.0) discard;
    fragColor = vec4(rgb, clamp(a, 0.0, 1.0));
}

// 0.17.1: a windowed cinematic scene shows only through its window (caWindowMask is 1 otherwise).
void main() {
    float win = caWindowMask();
    if (win <= 0.0) discard;
    caMain();
    fragColor *= win;
}
