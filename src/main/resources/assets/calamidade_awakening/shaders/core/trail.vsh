#version 150
#moj_import <fog.glsl>

// Calamidade 0.16.0 native trails: camera-relative ribbon vertices (TrailFrame). Normal carries per-vertex data:
// x = across the drawn width (-1 left edge .. +1 right edge), y = edge softness 0..1, z = intensity / 8.
// 0.16.1: UV2 carries x = emission row + 1 (0 = the 0.16.0 path), y = normalized trail age × 32767.
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
in ivec2 UV2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

out vec2 texCoord0;
out vec4 vertexColor;
out vec3 trailData;
out float vertexDistance;
flat out int trailRow;
out float trailAge;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    texCoord0 = UV0;
    vertexColor = Color;
    trailData = Normal;
    vertexDistance = fog_distance(Position, FogShape);
    trailRow = UV2.x;
    trailAge = float(UV2.y) / 32767.0;
}
