#version 150
// Cinematic window (0.17.1): the background of a windowed CinematicScene (a vertical gradient with procedural stars on
// the view direction, so it turns with the camera) inside a soft screen circle, in premultiplied alpha; or, in the depth
// pass, depth 1 (sky) inside the window so the world it replaces hides neither the scene nor world-space effects.
in vec2 vNdc;

uniform vec4 CaWindow;       // xy: center (pixels), z: radius (pixels), w: soft edge (pixels)
uniform vec4 CaWindowTop;    // rgb: zenith color, w: openness
uniform vec4 CaWindowBottom; // rgb: nadir color, w: star density
uniform vec4 CaWindowFwd;    // xyz: camera forward, w: 1 = depth pass
uniform vec4 CaWindowUp;     // xyz: camera up, w: tan(fov / 2) vertical
uniform vec4 CaWindowRight;  // xyz: camera right, w: tan(fov / 2) horizontal

out vec4 fragColor;

float caHash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

void main() {
    float d = length(gl_FragCoord.xy - CaWindow.xy);
    float mask = 1.0 - smoothstep(CaWindow.z - max(CaWindow.w, 1.0), CaWindow.z, d);
    float k = mask * CaWindowTop.w;
    if (CaWindowFwd.w > 0.5) {
        // Depth pass: only where the window is (nearly) opaque, so its soft edge keeps the world's depth.
        if (k < 0.5) discard;
        fragColor = vec4(0.0);
        gl_FragDepth = 1.0;
        return;
    }
    if (k <= 0.0) discard;
    vec3 dir = normalize(CaWindowFwd.xyz + CaWindowRight.xyz * (vNdc.x * CaWindowRight.w) + CaWindowUp.xyz * (vNdc.y * CaWindowUp.w));
    vec3 color = mix(CaWindowBottom.rgb, CaWindowTop.rgb, smoothstep(-0.7, 0.8, dir.y));
    if (CaWindowBottom.w > 0.0) {
        vec2 uv = vec2(atan(dir.z, dir.x) * 0.15915494 + 0.5, asin(clamp(dir.y, -1.0, 1.0)) * 0.31830989 + 0.5) * vec2(720.0, 360.0);
        vec2 cell = floor(uv);
        float h = caHash(cell);
        if (h < 0.035 * CaWindowBottom.w) {
            vec2 c = vec2(caHash(cell + 7.1), caHash(cell + 3.7)) * 0.6 + 0.2;
            float s = 1.0 - smoothstep(0.0, 0.22, length(fract(uv) - c));
            color += vec3(0.85, 0.9, 1.0) * s * (0.4 + 0.6 * caHash(cell + 1.3));
        }
    }
    fragColor = vec4(color * k, k);
}
