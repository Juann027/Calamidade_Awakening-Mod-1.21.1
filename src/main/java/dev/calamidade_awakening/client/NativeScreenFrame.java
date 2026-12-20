package dev.calamidade_awakening.client;

import dev.calamidade_awakening.api.Quality;
import dev.calamidade_awakening.api.v1.Distortion;
import dev.calamidade_awakening.api.v1.ImpactFrame;
import dev.calamidade_awakening.api.v1.ScreenRegion;
import dev.calamidade_awakening.config.ClientConfig;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Single optional post pass for bounded native distortion and impact grading. */
final class NativeScreenFrame {
    private static final int TEXELS=11, MAX_DISTORTIONS=12, MAX_IMPACTS=4;
    private final StageScene scene;
    private final DataTexture texture=new DataTexture(TEXELS, MAX_DISTORTIONS+MAX_IMPACTS);
    private final float[] data=new float[TEXELS*4*(MAX_DISTORTIONS+MAX_IMPACTS)];
    private final List<Request> distortions=new ArrayList<>(), impacts=new ArrayList<>();
    private Vec3 camera, look;
    private float partial, access;
    private boolean flashAllowed, motion;
    private Quality quality;
    private int drawnDistortions, drawnImpacts;

    NativeScreenFrame(StageScene scene) { this.scene=scene; }

    private record Region(ScreenRegion.Kind kind, Vec3 from, Vec3 to, float radius, float softness,
                          double coverage) {}
    private record Request(Region region, Distortion distortion, Distortion.State state, ImpactFrame impact,
                           float weight, float time, boolean hero, double score) {}
    private static final Comparator<Request> PRIORITY=Comparator.comparing(Request::hero).reversed()
        .thenComparing(Comparator.comparingDouble(Request::score).reversed());

    void begin(Quality quality, Vec3 camera, Vec3 look, float partial, boolean flashAllowed) {
        distortions.clear(); impacts.clear(); drawnDistortions=drawnImpacts=0;
        TitleCardFrame.begin();
        FilmPanelsFrame.begin();
        this.camera=camera; this.look=look; this.partial=partial; this.quality=quality;
        this.flashAllowed=flashAllowed; access=ClientConfig.screenEffects(); motion=ClientConfig.motionEffects();
    }

    void collect(StageScene.Sample sample) {
        for (var distortion:sample.kind().distortions()) distortion(sample,distortion,1);
        for (var impact:sample.kind().impactFrames()) impact(sample,impact,1);
        for (var card:sample.kind().titleCards()) {
            float w=card.weight(sample.localAge());
            if (w>.001f && sample.relative().lengthSqr()<=card.range()*card.range())
                TitleCardFrame.request(card,w,(float)(sample.localAge()-card.tick())/20f);
        }
        var panels=sample.kind().filmPanels();
        if (panels != null && access > .001f && sample.relative().lengthSqr() <= panels.range()*panels.range())
            FilmPanelsFrame.request(sample.event().order(), panels, sample.localAge(), motion);
        var stop=sample.kind().hitStop();
        if (stop != null && motion && access > .001f && stop.covers(sample.localAge())
            && sample.relative().lengthSqr() <= stop.range()*stop.range())
            HitStopFrame.request((stop.tick()+stop.duration()-sample.localAge())/20, stop.fps(), stop.desaturate()*access);
    }

    void distortion(StageScene.Sample sample, Distortion distortion, float multiplier) {
        if (!motion || access <= .001f || distortions.size() >= 768) return;
        var state=distortion.sample(sample.time().timeline());
        float strength=state.strength()*sample.opacity()*access*Math.clamp(multiplier,0,1);
        if (!Float.isFinite(strength) || Math.abs(strength)<.001f) return;
        Region region=resolve(sample,distortion.region(),state.radius());
        if (region == null) return;
        distortions.add(new Request(region,distortion,state,null,strength,(float)sample.age()/20,
            sample.kind().hero(),region.coverage()*Math.abs(strength)));
    }

    void impact(StageScene.Sample sample, ImpactFrame style, float multiplier) {
        if (access <= .001f || impacts.size() >= 768) return;
        float weight=style.weight(sample.time().timeline(),sample.localAge())*access*Math.clamp(multiplier,0,1);
        if (!flashAllowed) weight *= .2f;
        if (!Float.isFinite(weight) || weight<.001f) return;
        Region region=resolve(sample,style.region(),style.region().radius());
        if (region == null) return;
        impacts.add(new Request(region,null,null,style,weight,(float)sample.age()/20,
            sample.kind().hero(),region.coverage()*weight));
    }

    private Region resolve(StageScene.Sample sample, ScreenRegion region, float radius) {
        if (!region.world()) {
            Vec3 center=new Vec3(region.x(),region.y(),0);
            return new Region(region.kind(),center,center,radius,region.softness(),
                region.kind()==ScreenRegion.Kind.FULLSCREEN ? 1 : Math.min(1,radius*radius));
        }
        Vec3 center=camera.add(sample.relative());
        Vec3 a=scene.point(sample.event(), center, sample.basis(), region.from(), partial);
        Vec3 b=region.from()==region.to()?a:scene.point(sample.event(),center,sample.basis(),region.to(),partial);
        if (a==null || b==null) return null;
        a=a.subtract(camera); b=b.subtract(camera);
        Vec3 midpoint=a.add(b).scale(.5);
        double bound=radius+a.distanceTo(b)*.5;
        if (look.dot(midpoint)+bound<0) return null;
        double coverage=Math.min(1, bound*bound/Math.max(.01,midpoint.lengthSqr()));
        return new Region(region.kind(),a,b,radius,region.softness(),coverage);
    }

    boolean queue(PostBackend.Frame frame, boolean isolated) {
        if (distortions.isEmpty() && impacts.isEmpty()) return false;
        distortions.sort(PRIORITY); impacts.sort(PRIORITY);
        drawnDistortions=Math.min(distortions.size(), quality==Quality.LOW?4:quality==Quality.BALANCED?8:MAX_DISTORTIONS);
        drawnImpacts=Math.min(impacts.size(),quality==Quality.LOW?2:quality==Quality.BALANCED?3:MAX_IMPACTS);
        int row=0;
        boolean world=false;
        for(int i=0;i<drawnDistortions;i++) {
            var request=distortions.get(i);
            world|=request.region().kind().ordinal()>=ScreenRegion.Kind.SPHERE.ordinal();
            pack(row++,request);
        }
        boolean streaks = false;
        // Strongest grades apply last, so an admitted HERO remains the protagonist.
        for(int i=drawnImpacts-1;i>=0;i--) {
            var request=impacts.get(i);
            streaks |= motion && request.impact().streaks() > .001f;
            world|=request.region().kind().ordinal()>=ScreenRegion.Kind.SPHERE.ordinal();
            pack(row++,request);
        }
        int id=texture.upload(data,row);
        if (isolated && !world && !streaks && drawnDistortions == 0 && ImpactPass.draw(id, drawnImpacts, quality.ordinal()))
            return true;
        final boolean needsDepth=world;
        frame.pass("native_screen",u->{
            u.glTexture("CaScreenData",id);
            u.f4("CaScreenInfo",drawnDistortions,drawnImpacts,quality.ordinal(),needsDepth?1:0);
        });
        return true;
    }

    int distortions() { return drawnDistortions; }
    int impacts() { return drawnImpacts; }
    void release() { ImpactPass.release(); texture.release(); distortions.clear(); impacts.clear(); }

    private void pack(int row, Request r) {
        int i=row*TEXELS*4;
        java.util.Arrays.fill(data,i,i+TEXELS*4,0);
        Region p=r.region();
        put(i, p.kind().ordinal(),p.radius(),p.softness(),r.weight());
        put(i+4,(float)p.from().x,(float)p.from().y,(float)p.from().z,r.distortion()!=null?r.distortion().mode().ordinal():r.impact().colors());
        put(i+8,(float)p.to().x,(float)p.to().y,(float)p.to().z,r.time());
        if(r.distortion()!=null){
            var s=r.state();
            put(i+12,s.falloff(),(float)Math.toRadians(s.direction()),s.frequency(),s.phase()+s.speed()*r.time());
            put(i+16,s.noise(),s.chromatic(),0,0);
        }else{
            var s=r.impact();
            for(int c=0;c<4;c++) color(i+12+c*4,s.color(Math.min(c,s.colors()-1)),1);
            put(i+28,s.threshold(),s.softness(),s.contour(),s.invert());
            put(i+32,s.halftone(),motion?s.streaks():0,s.exposure(),s.bands());
            put(i+36,s.contrast(),flashAllowed?s.flash():0,s.paletteMix(),0);
            color(i+40,s.flashColor(),1);
        }
    }
    private void color(int i,int argb,float a) {
        put(i,((argb>>>16)&255)/255f,((argb>>>8)&255)/255f,(argb&255)/255f,a);
    }
    private void put(int i,float x,float y,float z,float w) {
        data[i]=x; data[i+1]=y; data[i+2]=z; data[i+3]=w;
    }
}
