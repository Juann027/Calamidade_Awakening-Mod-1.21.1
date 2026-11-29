#version 150

// Calamidade 0.16.1: full-screen triangle pair of the shared selective bloom composite (EmissionGlow).
in vec3 Position;

out vec2 texCoord;

void main() {
    gl_Position = vec4(Position.xy, 0.0, 1.0);
    texCoord = Position.xy * 0.5 + 0.5;
}
