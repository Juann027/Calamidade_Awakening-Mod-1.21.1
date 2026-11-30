// Final Calamidade composition. RimuLib supplies common.glsl and binds these ScreenFx uniforms.
uniform sampler2D SceneSampler;
uniform sampler2D SceneLowSampler;
uniform float Upscaled;
uniform float Shake;
uniform float Aberration;
uniform float Desaturate;
uniform float ZoomBlur;
uniform float Bloom;
uniform vec4 Flash;
uniform vec4 Vignette;
uniform vec4 Grade; // contrast, grain, Rimu hold mix (unused), keepHot

vec3 caScene(vec2 uv) {
    uv=clamp(uv,vec2(.001),vec2(.999));
    vec3 c=texture(DiffuseSampler,uv).rgb;
    // Keep the original high-frequency scene detail when the shared passes run at reduced resolution.
    if (Upscaled>.001) {
        vec3 low=texture(SceneLowSampler,uv).rgb;
        vec3 original=texture(SceneSampler,uv).rgb;
        float preserve=1.0-smoothstep(.04,.35,length(c-low));
        c+= (original-low)*Upscaled*preserve;
    }
    return c;
}

void main() {
    vec2 uv=texCoord;
    vec2 aspect=vec2(OutSize.x/max(OutSize.y,1.0),1.0);
    if (Shake>.001) {
        vec2 shake=vec2(sin(GTime*63.2)+.35*sin(GTime*101.0),
            cos(GTime*53.1)+.28*sin(GTime*83.0));
        uv+=shake*min(Shake,.8)*.018/aspect;
    }
    vec3 c=caScene(uv);
    if (ZoomBlur>.001) {
        vec2 d=(uv-.5)*min(ZoomBlur,1.0)*.13;
        c=(c*2.0+caScene(uv-d*.35)+caScene(uv-d*.7)+caScene(uv-d))/5.0;
    }
    if (Aberration>.001) {
        vec2 delta=(uv-.5)*min(Aberration,1.0)*.035;
        c.r=caScene(uv+delta).r;
        c.b=caScene(uv-delta).b;
    }
    // RimuLib's prefilter isolates added radiance; the separate selective trail glow is already in SceneSampler.
    if (Bloom>.001) {
        vec3 glow=max(texture(AuxSampler,clamp(uv,vec2(.001),vec2(.999))).rgb,vec3(0));
        c+=glow*min(Bloom,4.0);
    }
    if (Desaturate>.001) c=mix(c,vec3(lum(c)),clamp(Desaturate,0.0,1.0));
    if (Grade.x>.001) c=(c-.5)*(1.0+min(Grade.x,2.0)*1.5)+.5;
    if (Vignette.a>.001) {
        float edge=smoothstep(.22,.85,length((texCoord-.5)*aspect));
        c=mix(c,Vignette.rgb,edge*clamp(Vignette.a,0.0,1.0));
    }
    if (Grade.y>.001) c+=(hash12(floor(texCoord*OutSize)+floor(GTime*24.0))-.5)*min(Grade.y,1.0)*.12;
    if (Flash.a>.001) c=mix(c,Flash.rgb,clamp(Flash.a,0.0,1.0));
    fragColor=vec4(clamp(c,0.0,1.0),1.0);
}
