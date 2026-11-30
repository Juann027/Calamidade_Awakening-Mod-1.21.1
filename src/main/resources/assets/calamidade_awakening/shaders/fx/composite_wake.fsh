// RimuLib 1.3.0 ScreenFx.idle() omits bloom. A bloom-only request needs one identity pass to wake its stage.
void main() { fragColor=texture(DiffuseSampler,texCoord); }
