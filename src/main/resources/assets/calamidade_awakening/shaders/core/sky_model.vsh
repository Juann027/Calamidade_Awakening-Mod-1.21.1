#version 150
// Sky models (0.17.0): Blockbench geometry drawn as a sky object. The mesh is static (model space, rest pose); each
// vertex carries its bone (UV2.x). CaBoneData holds, per drawn bone, the 3 x 4 matrix from model space to the
// camera-relative sky (pose x placement, built on the CPU by SkyModels), three texels per row; CaModelDepth.z is the
// first row of this instance. Depth is not the projection's: it is the distance from the camera mapped linearly
// between CaModelDepth.x and .y (the model's bounding sphere), so self-occlusion works at any angular size without
// far-plane clipping, inside the depth slice SkyModels gives this model (glDepthRange).
in vec3 Position;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform sampler2D CaBoneData;
uniform vec4 CaModelDepth;

out vec2 vUv;
out vec3 vNormal;
out vec3 vWorld;

void main() {
    int row = int(CaModelDepth.z + 0.5) + UV2.x;
    vec4 r0 = texelFetch(CaBoneData, ivec2(0, row), 0);
    vec4 r1 = texelFetch(CaBoneData, ivec2(1, row), 0);
    vec4 r2 = texelFetch(CaBoneData, ivec2(2, row), 0);
    vec4 p = vec4(Position, 1.0);
    vec3 w = vec3(dot(r0, p), dot(r1, p), dot(r2, p));
    vNormal = vec3(dot(r0.xyz, Normal), dot(r1.xyz, Normal), dot(r2.xyz, Normal));
    vWorld = w;
    vUv = UV0;
    gl_Position = ProjMat * ModelViewMat * vec4(w, 1.0);
    // 0.17.1: CaModelDepth.w = 1 draws with the projection's own depth (a cinematic model near the player, with the world).
    if (CaModelDepth.w < 0.5) {
        float d = clamp((length(w) - CaModelDepth.x) / max(CaModelDepth.y - CaModelDepth.x, 1e-3), 0.0, 1.0);
        gl_Position.z = (d * 2.0 - 1.0) * gl_Position.w;
    }
}
