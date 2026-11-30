// Shared native screen effects. One row per admitted contributor. RimuLib supplies the depth/matrix helpers.
uniform sampler2D CaScreenData;
uniform vec4 CaScreenInfo; // distortion count, impact count, quality tier, any world regions

vec4 rowAt(int row,int col) { return texelFetch(CaScreenData,ivec2(col,row),0); }
vec2 aspectScale() { return vec2(OutSize.x/max(OutSize.y,1.0),1.0); }
vec2 safeUv(vec2 uv) { return clamp(uv,vec2(.001),vec2(.999)); }

// Entry into a finite capsule: cylinder side plus both spherical caps. Return FAR on miss.
float capsuleEntry(vec3 rd,vec3 a,vec3 b,float r) {
    vec3 axis=b-a;
    float len2=dot(axis,axis);
    if(len2<.00001) {
        vec2 hit=raySphere(vec3(0),rd,a,r);
        return hit.y>=0.0 ? max(0.0,hit.x) : FAR;
    }
    float t0=clamp(dot(-a,axis)/len2,0.0,1.0);
    if(length(a+axis*t0)<=r) return 0.0;
    vec3 u=axis/sqrt(len2);
    vec3 o=-a;
    vec3 q=rd-u*dot(rd,u);
    vec3 v=o-u*dot(o,u);
    float A=dot(q,q), B=dot(q,v), C=dot(v,v)-r*r;
    float D=B*B-A*C;
    float entry=FAR;
    if(A>.000001 && D>=0.0) {
        float t=(-B-sqrt(D))/A;
        float h=dot(o+rd*t,u);
        if(t>=0.0 && h>=0.0 && h<=sqrt(len2)) entry=t;
    }
    vec2 ea=raySphere(vec3(0),rd,a,r), eb=raySphere(vec3(0),rd,b,r);
    if(ea.y>=0.0) entry=min(entry,max(0.0,ea.x));
    if(eb.y>=0.0) entry=min(entry,max(0.0,eb.x));
    return entry;
}

// Projected radial coordinates in screen-height units, and normalized ray distance from the region axis.
// original opaque depth blocks contributions even if the distorted sample would otherwise reach a background pixel.
float regionMask(int row,vec3 rd,float sceneDistance,out vec2 radial,out float fraction,out float entry) {
    vec4 p=rowAt(row,0), a=rowAt(row,1), b=rowAt(row,2);
    int kind=int(p.x+.5);
    float radius=max(p.y,.0001),softness=clamp(p.z,.001,1.0);
    entry=FAR;
    if(kind<2) {
        radial=(texCoord-a.xy)*aspectScale();
        fraction=length(radial)/radius;
        if(kind==0) { fraction=length(radial)*1.25; return 1.0; }
        return 1.0-smoothstep(1.0-softness,1.0,fraction);
    }
    vec3 center=a.xyz;
    float dist;
    if(kind==4) {
        float tRay;
        dist=raySegmentDist(vec3(0),rd,a.xyz,b.xyz,tRay);
        vec3 axis=b.xyz-a.xyz;
        center=a.xyz+axis*clamp(dot(rd*tRay-a.xyz,axis)/max(dot(axis,axis),.00001),0.0,1.0);
        entry=capsuleEntry(rd,a.xyz,b.xyz,radius);
    } else {
        float t=max(0.0,dot(rd,a.xyz));
        dist=length(rd*t-a.xyz);
        vec2 h=raySphere(vec3(0),rd,a.xyz,radius);
        if(h.y>=0.0) entry=max(0.0,h.x);
    }
    if(entry>=FAR || entry>sceneDistance+.015) return 0.0;
    vec3 projected=project(center);
    radial=(texCoord-(projected.z>0.0?projected.xy:vec2(.5)))*aspectScale();
    fraction=dist/radius;
    float inside=1.0-smoothstep(1.0-softness,1.0,fraction);
    if(kind==3) inside*=smoothstep(max(0.0,1.0-2.0*softness),max(.001,1.0-softness),fraction);
    // A camera inside the region is still valid. In that case the projection may lie behind the camera.
    return inside;
}

vec2 displacement(int row,vec2 radial,float fraction,float mask,out float fringe) {
    vec4 info=rowAt(row,0), mode=rowAt(row,1), pars=rowAt(row,3), extra=rowAt(row,4);
    vec2 dir=radial/max(length(radial),.0001);
    vec2 tangent=vec2(-dir.y,dir.x);
    float wave=sin(TAU*(fraction*pars.z-pars.w));
    float power=info.w*pow(max(mask,0.0),pars.x)*.035;
    int kind=int(mode.w+.5);
    vec2 delta;
    if(kind==0) delta=dir*wave;
    else if(kind==1) {
        vec2 q=texCoord*max(1.0,pars.z)*24.0+vec2(pars.w,-pars.w*1.3);
        delta=vec2(sin(q.y+sin(q.x)),cos(q.x*.7+sin(q.y)))*.55;
    } else if(kind==2) delta=dir*min(fraction,1.0);
    else if(kind==3) delta=dir*wave;
    else if(kind==4) delta=tangent*(1.0-min(fraction,1.0));
    else if(kind==5) delta=vec2(cos(pars.y),sin(pars.y));
    else if(kind==6) delta=-dir*min(1.0,.16/max(fraction*fraction,.04));
    else delta=dir*.45;
    if(extra.x>.001 && CaScreenInfo.z>.5) {
        delta+=(vec2(vnoise2(texCoord*80.0+pars.w),vnoise2(texCoord*59.0-pars.w))-.5)*extra.x;
    }
    fringe=(extra.y+(kind==7?1.0:0.0))*abs(power)*.35;
    return delta*power/aspectScale();
}

bool foregroundAt(vec2 uv,float entry) {
    return entry<FAR && length(scenePosAt(safeUv(uv)))+.02<entry;
}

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
    vec3 rd=vec3(0,0,-1);
    float depth=FAR;
    if(CaScreenInfo.w>.5) {
        rd=viewDir(texCoord);
        depth=length(scenePosAt(texCoord));
    }
    vec2 worldOffset=vec2(0),screenOffset=vec2(0);
    float nearWorld=FAR,worldFringe=0.0,screenFringe=0.0;
    int distortions=int(CaScreenInfo.x+.5);
    for(int i=0;i<12;i++){
        if(i>=distortions) break;
        vec2 radial; float fraction,entry;
        float mask=regionMask(i,rd,depth,radial,fraction,entry);
        if(mask<.001) continue;
        float fringe;
        vec2 d=displacement(i,radial,fraction,mask,fringe);
        if(entry<FAR) { worldOffset+=d; nearWorld=min(nearWorld,entry); worldFringe=max(worldFringe,fringe); }
        else { screenOffset+=d; screenFringe=max(screenFringe,fringe); }
    }
    vec2 cap=vec2(.075)/aspectScale();
    screenOffset=clamp(screenOffset,-cap,cap);
    worldOffset=clamp(worldOffset,-cap,cap);
    // Do not pull a foreground surface across the distortion boundary.
    if(nearWorld<FAR && foregroundAt(texCoord+worldOffset,nearWorld)) {
        worldOffset=vec2(0); worldFringe=0.0;
    }
    vec2 uv=safeUv(texCoord+clamp(screenOffset+worldOffset,-cap,cap));
    vec3 c=sampleScene(uv);
    float fringe=max(screenFringe,worldFringe);
    if(fringe>.001 && CaScreenInfo.z>.5) {
        vec2 v=normalize((worldOffset+screenOffset)*aspectScale()+vec2(.000001,0))*fringe/aspectScale();
        if(nearWorld==FAR || !foregroundAt(uv+v,nearWorld)) c.r=sampleScene(uv+v).r;
        if(nearWorld==FAR || !foregroundAt(uv-v,nearWorld)) c.b=sampleScene(uv-v).b;
    }
    int impacts=int(CaScreenInfo.y+.5);
    for(int i=0;i<4;i++){
        if(i>=impacts) break;
        int row=distortions+i;
        vec2 radial; float fraction,entry;
        float mask=regionMask(row,rd,depth,radial,fraction,entry);
        if(mask>.001) c=grade(row,c,uv,radial,mask);
    }
    fragColor=vec4(c,1.0);
}
