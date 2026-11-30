#version 150
// Calamidade 0.16.1: one celestial override (Celestial API) drawn at the vanilla sun or moon stage. A unit quad
// (Position in -1..1, z 0); ModelViewMat already holds the camera rotation times the body frame (right, up, forward
// and the center 100 blocks out, scaled to the angular size and the halo extent), built on the CPU (CelestialFrame).
in vec3 Position;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
// x: extent of the quad in texture half-sizes (> 1 when a halo reaches past the texture)
uniform vec4 CaCelA;

out vec2 vLocal;

void main() {
    vLocal = (UV0 * 2.0 - 1.0) * CaCelA.x;
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
}
