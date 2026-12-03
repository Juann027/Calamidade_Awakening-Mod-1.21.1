#version 150
// Cinematic window (0.17.1): one full-screen quad in clip space (CinematicFrame). The fragment shader masks it to the
// window and paints the scene's background, or (CaWindowFwd.w = 1) only resets the depth inside the window to far.
in vec3 Position;

out vec2 vNdc;

void main() {
    vNdc = Position.xy;
    gl_Position = vec4(Position.xy, 0.0, 1.0);
}
