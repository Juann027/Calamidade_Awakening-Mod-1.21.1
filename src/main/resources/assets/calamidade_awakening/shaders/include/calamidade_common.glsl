// Screen-space subset for the independent impact shader.
const float TAU=6.28318530718;
float lum(vec3 rgb) { return dot(rgb,vec3(.2126,.7152,.0722)); }
mat2 rot(float a) { return mat2(cos(a),-sin(a),sin(a),cos(a)); }
float hash11(float index) { return fract(sin(index*17.381+4.119)*28957.13); }
