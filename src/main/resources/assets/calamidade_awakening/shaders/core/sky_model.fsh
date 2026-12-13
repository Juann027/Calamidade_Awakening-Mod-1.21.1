#version 150
#moj_import <calamidade_awakening:portal_mask.glsl>
#moj_import <calamidade_awakening:sky_objects.glsl>
// Sky models (0.17.0): one material group per draw. Albedo (premultiplied by SkyTextures) times tint, shaded by one
// directional light and an ambient term (or unlit), plus emission (an emissive map or the albedo itself), then composed
// like every sky object (sky_objects.glsl: daylight, darkening, Atmosphere veil, horizon) in premultiplied alpha.

in vec2 vUv;
in vec3 vNormal;
in vec3 vWorld;

uniform sampler2D Sampler0;      // albedo
uniform sampler2D Sampler1;      // emissive map (the albedo again when the group has none)
uniform vec4 CaModelMat;         // x: surface (0 opaque, 1 cutout, 2 translucent), y: lit, z: emissive map, w: group opacity
uniform vec4 CaModelTint;        // rgb: tint
uniform vec4 CaModelEmit;        // rgb: emission color x intensity, w: 1 = the albedo emits (no map)
uniform vec4 CaModelLight;       // xyz: unit direction toward the light (world), w: intensity
uniform vec4 CaModelLightColor;  // rgb: light color, w: ambient level
uniform vec4 CaModelAmbient;     // rgb: ambient color

out vec4 fragColor;

void caMain() {
    vec4 t = texture(Sampler0, vUv);
    float a = t.a;
    int surface = int(CaModelMat.x + 0.5);
    if (surface == 1 && a < 0.5) discard;
    if (surface == 2 && a < 0.004) discard;
    vec3 albedo = (a > 1e-5 ? t.rgb / a : vec3(0.0)) * CaModelTint.rgb;
    vec3 n = normalize(vNormal);
    if (!gl_FrontFacing) n = -n;
    vec3 color = albedo;
    if (CaModelMat.y > 0.5) {
        float ndl = max(dot(n, CaModelLight.xyz), 0.0);
        color = albedo * (CaModelAmbient.rgb * CaModelLightColor.w + CaModelLightColor.rgb * (CaModelLight.w * ndl));
    }
    if (CaModelMat.z > 0.5) {
        vec4 e = texture(Sampler1, vUv);
        color += e.rgb * CaModelEmit.rgb;
    } else if (CaModelEmit.w > 0.5) {
        color += albedo * CaModelEmit.rgb;
    }
    float alpha = surface == 2 ? clamp(a * CaModelMat.w, 0.0, 1.0) : 1.0;
    fragColor = caObjPixel(color, alpha, 1.0, normalize(vWorld));
}

// 0.17.1: a windowed cinematic scene shows only through its window (caWindowMask is 1 otherwise).
void main() {
    float win = caWindowMask();
    if (win <= 0.0) discard;
    caMain();
    fragColor *= win;
}
