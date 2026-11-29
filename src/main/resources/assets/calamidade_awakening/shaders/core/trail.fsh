#version 150
#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
// 0 = straight alpha, 1 = additive, 2 = premultiplied alpha (the texture's RGB is already multiplied by its alpha).
uniform float CaBlend;

in vec2 texCoord0;
in vec4 vertexColor;
in vec3 trailData;
in float vertexDistance;

out vec4 fragColor;

void main() {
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
