// One bounded previous-frame texture managed by RimuLib's keep path, primed by the engine.
uniform sampler2D CaPrevious;
uniform float CaHistoryWeight;
void main() {
    vec3 c=texture(DiffuseSampler,texCoord).rgb;
    vec3 prior=texture(CaPrevious,texCoord).rgb;
    fragColor=vec4(mix(c,prior,clamp(CaHistoryWeight,0.0,.75)),1.0);
}
