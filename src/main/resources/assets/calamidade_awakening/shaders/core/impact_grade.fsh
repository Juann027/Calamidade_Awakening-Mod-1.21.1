#version 150
in vec2 texCoord;
out vec4 fragColor;
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform vec4 CaScreenInfo;
uniform vec2 OutSize;
#moj_import <calamidade_awakening:calamidade_common.glsl>

vec4 rowAt(int row, int column) { return texelFetch(Sampler1, ivec2(column,row), 0); }
vec3 sampleScene(vec2 uv) { return texture(Sampler0, clamp(uv,vec2(.001),vec2(.999))).rgb; }

vec3 grade(int row,vec3 color,vec2 uv,vec2 radial,float mask) {
    vec4 info=rowAt(row,0), a=rowAt(row,1), b=rowAt(row,2);
    vec4 style=rowAt(row,7), pattern=rowAt(row,8), finish=rowAt(row,9);
    float weight=clamp(info.w*mask,0.0,1.0);
    if(weight<.001) return color;
    vec3 c=max(color,vec3(0))*exp2(pattern.z);
    c=clamp((c-.5)*(1.0+finish.x)+.5,0.0,1.0);
    float l=clamp(lum(c),0.0,1.0);
    if(pattern.w>1.5) {
        float bnd=pattern.w-1.0;
        c=floor(c*bnd+.5)/bnd;
        l=floor(l*bnd+.5)/bnd;
    }
    l=mix(l,1.0-l,style.w);
    c=mix(c,1.0-c,style.w);
    int count=int(a.w+.5);
    vec3 p=rowAt(row,3).rgb;
    // Adjustable luminance split; the same threshold shifts the boundaries of a multi-color palette.
    for(int i=1;i<4;i++){
        if(i>=count) break;
        float boundary=clamp(style.x+(float(i)/float(count)-.5),.001,.999);
        float blend=style.y>.0001?smoothstep(boundary-style.y,boundary+style.y,l):step(boundary,l);
        p=mix(p,rowAt(row,3+i).rgb,blend);
    }
    c=mix(c,p,finish.z);
    if(style.z>.001) {
        vec2 px=1.0/max(OutSize,vec2(1));
        float gx=lum(sampleScene(uv+vec2(px.x,0)))-lum(sampleScene(uv-vec2(px.x,0)));
        float gy=lum(sampleScene(uv+vec2(0,px.y)))-lum(sampleScene(uv-vec2(0,px.y)));
        float edge=smoothstep(.04,.22,length(vec2(gx,gy)));
        c=mix(c,rowAt(row,3).rgb,edge*style.z);
    }
    if(pattern.x>.001 && CaScreenInfo.z>.5) {
        vec2 pixel=rot(.55)*(texCoord*OutSize);
        float dots=smoothstep(.14,.44,length(fract(pixel/5.5)-.5));
        c=mix(c,rowAt(row,3).rgb,dots*(1.0-l)*pattern.x*.65);
    }
    if(pattern.y>.001) {
        float angle=atan(radial.y,radial.x)/TAU;
        float spoke=pow(hash11(floor(angle*96.0)+floor(b.w*10.0)),8.0);
        float extent=smoothstep(.13,.5,length(radial));
        c=mix(c,rowAt(row,3+count-1).rgb,spoke*extent*pattern.y);
    }
    c=mix(c,rowAt(row,10).rgb,finish.y);
    return mix(color,c,weight);
}

void main() {
    vec3 c=sampleScene(texCoord);
    for (int i=0;i<8;++i) {
        if (i>=int(CaScreenInfo.y+.5)) break;
        vec4 region=rowAt(i,0);
        vec2 radial=(texCoord-rowAt(i,1).xy)*vec2(OutSize.x/OutSize.y,1.0);
        float mask=region.x<.5 ? 1.0 : 1.0-smoothstep(1.0-clamp(region.z,.001,1.0),1.0,
            length(radial)/max(region.y,.0001));
        if (mask>.001) c=grade(i,c,texCoord,radial,mask);
    }
    fragColor=vec4(c,1.0);
}
