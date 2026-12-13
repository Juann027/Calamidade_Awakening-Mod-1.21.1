// View-space ray against the anchor plane. The same test clips the veil, depth reset and objects.
uniform vec4 CaGate;
uniform vec4 CaNormal;
float caPortalMask(vec4 window) {
    vec2 delta = gl_FragCoord.xy - window.xy;
    if (CaGate.w == 0.0)
        return 1.0 - smoothstep(window.z - max(window.w, 1.0), window.z, length(delta));
    vec3 ray = vec3(delta * vec2(CaGate.w, CaNormal.w), 1.0);
    float denom = dot(ray, CaNormal.xyz);
    if (abs(denom) < 0.00001) return 0.0;
    float t = dot(CaGate.xyz, CaNormal.xyz) / denom;
    if (t <= 0.001) return 0.0;
    float d = length(ray * t - CaGate.xyz) / window.z;
    return 1.0 - smoothstep(1.0 - max(window.w, 0.001), 1.0, d);
}
