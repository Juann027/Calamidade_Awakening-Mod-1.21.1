#version 150
#moj_import <fog.glsl>

// Calamidade 0.16.0 native trails: camera-relative ribbon vertices (TrailFrame). Normal carries per-vertex data:
// x = across the width (-1 left edge .. +1 right edge), y = edge softness 0..1, z = intensity / 8.
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

out vec2 texCoord0;
out vec4 vertexColor;
out vec3 trailData;
out float vertexDistance;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    texCoord0 = UV0;
    vertexColor = Color;
    trailData = Normal;
    vertexDistance = fog_distance(Position, FogShape);
}
