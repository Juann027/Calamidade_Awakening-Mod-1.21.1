package dev.calamidade_awakening;

import dev.calamidade_awakening.api.v1.Distortion;
import dev.calamidade_awakening.api.v1.ImpactFrame;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.ScreenRegion;
import dev.calamidade_awakening.api.v1.Timeline;

/** Focused pure checks for the new native screen contracts. */
public final class ImpactDistortionCheck {
    public static void main(String[] args) { run(); System.out.println("ImpactDistortionCheck: PASS"); }
    public static void run() {
        var timeline=Timeline.builder(80).phase("wave",10,70,0,0)
            .track("radius",Timeline.keyframe(10,1),Timeline.keyframe(70,25)).build();
        var impact=ImpactFrame.builder().palette(0xff000000,0xff5050ff,0xffffffff)
            .timing(10,4).intensity(.8f).build();
        require(impact.weight(timeline.at(9),9)==0,"pre-impact");
        require(Math.abs(impact.weight(timeline.at(10),10)-.8f)<1e-5,"hard cut");
        require(Math.abs(impact.weight(timeline.at(12),12)-.4f)<1e-5,"decay");
        require(impact.weight(timeline.at(14),14)==0,"ended");
        require(impact.colors()==3 && impact.color(1)==0xff5050ff,"palette");
        int[] colors={1,2};
        var defensive=ImpactFrame.builder().palette(colors).build();
        colors[1]=3;
        require(defensive.color(1)==2,"immutable palette");
        var distortion=Distortion.builder(Distortion.Mode.SHOCKWAVE,ScreenRegion.shell(Point.center(),1,.2f))
            .strength(.8f).track(Distortion.Param.RADIUS,"radius").weightPhase("wave").build();
        distortion.validate(timeline);
        require(distortion.sample(timeline.at(0)).strength()==0,"not active");
        require(Math.abs(distortion.sample(timeline.at(40)).radius()-13)<.001,"animated radius");
        require(Math.abs(distortion.sample(timeline.at(40)).strength()-.8)<.001,"phase strength");
        require(ScreenRegion.segment(Point.anchor(0,0,0),Point.anchorEye(0,0,0),2,.5f).world(),"moving Points");
        reject(()->ScreenRegion.screen(.5f,.5f,0,.3f));
        reject(()->Distortion.builder(Distortion.Mode.HEAT,ScreenRegion.fullscreen()).strength(Float.NaN));
        reject(()->ImpactFrame.builder().palette(1));
        reject(()->Distortion.builder(Distortion.Mode.RIPPLE,ScreenRegion.fullscreen())
            .track(Distortion.Param.STRENGTH,"missing").build().validate(timeline));
    }
    private static void require(boolean condition,String label) { if(!condition) throw new AssertionError(label); }
    private static void reject(Runnable action) {
        try { action.run(); } catch(IllegalArgumentException expected) { return; }
        throw new AssertionError("invalid request accepted");
    }
}
