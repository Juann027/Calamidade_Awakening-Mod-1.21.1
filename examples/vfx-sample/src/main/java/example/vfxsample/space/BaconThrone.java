package example.vfxsample.space;

import dev.calamidade_awakening.api.v1.*;
import dev.calamidade_awakening.api.v1.CameraTrack.Frame;
import dev.calamidade_awakening.api.v1.CinematicCamera.Shot;
import dev.calamidade_awakening.api.v1.CinematicObject.Param;
import example.vfxsample.cosmos.CosmosLab;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/** A 16-second boss reveal. All visual objects live in the synthetic scene. */
public final class BaconThrone {
    public static final ResourceLocation ID = SpaceLab.id("camera_bacon");
    private static final int INK = 0xff0d0516, RED = 0xffc5122e, GOLD = 0xffffad40, IVORY = 0xfffff0ca;
    private static final String ATLAS = "vfxsample:textures/sky/models/imperial.png";
    private static final int EYES = 88, SLAM = 148, SEAL = 222;

    private BaconThrone() {}

    static void register() {
        var clock = Timeline.builder(320)
            .track("open", keyframe(0,0), keyframe(16,1), keyframe(298,1), keyframe(320,0))
            .track("dawn", keyframe(0,.06f), keyframe(84,.13f), keyframe(EYES,.55f),
                keyframe(142,.2f), keyframe(SLAM,1.35f), keyframe(168,1), keyframe(300,1))
            .track("eyes", keyframe(0,0), keyframe(86,0), keyframe(EYES,3), keyframe(105,1),
                keyframe(142,1.6f), keyframe(162,1))
            .track("descent", keyframe(0,0), keyframe(112,0), keyframe(139,3, Timeline.Easing.SMOOTH),
                keyframe(SLAM,-.75f,Timeline.Easing.EASE_IN),keyframe(158,0,Timeline.Easing.EASE_OUT))
            .track("turn", keyframe(0,-20), keyframe(145,0), keyframe(162,38,Timeline.Easing.EASE_OUT), keyframe(320,58))
            .track("expand", keyframe(0,.1f), keyframe(147,.1f), keyframe(161,1.2f,Timeline.Easing.EASE_OUT), keyframe(182,1))
            .phase("omen", 0, 92, 18, 8).phase("gaze", EYES,112,1,20)
            .phase("quake", SLAM,180,1,27).phase("seal", SEAL,244,1,20)
            .phase("title",226,299,12,16).phase("halo",146,312,6,16).build();
        var pig = Model.of("vfxsample:geo/sky/sovereign.geo.json").texture(ATLAS)
            .animations("vfxsample:animations/sky/sovereign.animation.json")
            .material(Model.Material.builder().bones("ruby").lit(false).emission(RED,2).build())
            .material(Model.Material.builder().bones("fire").lit(false).emission(GOLD,1.3f).build()).build();
        var ring = Model.of("vfxsample:geo/sky/diadem.geo.json").texture(ATLAS).build();
        var scene = CinematicScene.builder().mode(CinematicScene.Mode.DETACHED)
            .window(CinematicWindow.full().background(0xff0b0318,0xffad2327).stars(.8f).opennessTrack("open").build())
            .object(CinematicObject.model("king", SkyModel.of(pig).animate(Model.Animation.hold("awaken").build())
                .track(SkyModel.Param.BRIGHTNESS,"dawn").track(SkyModel.Param.EMISSION,"eyes").build())
                .size(19).orientation(180,0,0).track(Param.Y,"descent").build())
            .object(CinematicObject.model("halo",SkyModel.of(ring).unlit().build()).position(0,1,-7)
                .size(35).track(Param.ROLL,"turn").track(Param.SIZE,"expand").weightPhase("halo").build())
            .object(CinematicObject.image("eclipse",SkyImage.body(CosmosLab.star().colors(RED,0xff7f081c,GOLD).build())
                .emission(CosmosLab.corona(GOLD,RED)).build()).position(0,1,-38).size(32).weightPhase("halo").build())
            .object(CinematicObject.empty("key").position(-12,22,26).build())
            .light("key").lightColor(0xffffead2,1.1f).ambient(.42f,0xffebacdf).camera(camera()).build();
        Effects.register(ID,new Effects.Definition(320,5,GOLD,Effects.Shape.NONE,Effects.Material.NONE,null,null)
            .withRange(32).withPriority(Effects.Priority.HERO));
        Effects.timeline(ID,clock);
        Effects.cinematic(ID,scene);
        Effects.impactFrames(ID,
            ImpactFrame.builder().palette(INK,RED,IVORY).threshold(.24f,.06f).contour(.8f).posterize(3)
                .streaks(.35f).timing(EYES,5).build(),
            ImpactFrame.builder().palette(INK,RED,GOLD).paletteMix(.55f).halftone(.55f).timing(EYES+4,9).build(),
            ImpactFrame.builder().palette(INK,0xff24122a).contrast(1.6f).intensity(.85f).timing(SLAM-4,4).build(),
            ImpactFrame.builder().palette(INK,IVORY).threshold(.33f,.03f).posterize(2).contour(1)
                .streaks(.95f).timing(SLAM,5).build(),
            ImpactFrame.builder().palette(INK,RED,GOLD,IVORY).threshold(.4f,.04f).contour(.7f)
                .halftone(.4f).streaks(.65f).timing(SLAM+4,9).build(),
            ImpactFrame.builder().palette(INK,RED,GOLD).paletteMix(.38f).contrast(.6f).timing(SLAM+11,14).build(),
            ImpactFrame.builder().palette(INK,GOLD,IVORY).contour(.8f).streaks(.5f).intensity(.75f).timing(SEAL,6).build());
        cue(10,SoundEvents.WARDEN_HEARTBEAT,.85f,.66f);
        cue(48,SoundEvents.WARDEN_HEARTBEAT,1,.8f);
        cue(EYES,SoundEvents.ENDER_DRAGON_GROWL,.65f,.68f);
        cue(126,SoundEvents.BEACON_ACTIVATE,.95f,.6f);
        cue(SLAM,SoundEvents.WARDEN_SONIC_BOOM,1,.7f);
        cue(SEAL,SoundEvents.AMETHYST_BLOCK_RESONATE,1,.55f);
        cue(280,SoundEvents.PIG_AMBIENT,1,.62f);
    }

    private static void cue(int tick, SoundEvent sound, float gain, float pitch) {
        Effects.cue(ID,tick,c -> c.level().playSound(null,BlockPos.containing(c.center()),sound,SoundSource.BLOCKS,gain,pitch));
    }

    private static CinematicCamera camera() {
        var ease = CameraTrack.hermite(0,0);
        var still = new Frame(0,0,0,0,0,0,0,0,.095);
        var reveal = CameraTrack.builder().key(0,still,ease)
            .key(31,new Frame(0,.3,-1,0,0,-3,-5,0,.12),ease)
            .key(36,new Frame(0,0,1,0,0,2,6,0,.09),ease)
            .key(60,still,CameraTrack.spring(7,1)).build();
        var recoil = CameraTrack.builder().key(0,still,ease)
            .key(4,new Frame(0,-.65,5,0,-2,5,9,0,.06),ease)
            .key(48,still,CameraTrack.spring(6,1.2)).build();
        return CinematicCamera.builder()
            .shot(Shot.path(CinematicPath.smooth().constantSpeed().key(0,-8,-6,12).key(28,-4,-5.4,10)
                .key(52,1,-3.8,10).build()).lookAt(0,-4.8,1).fov(46).ticks(0,52).build())
            .shot(Shot.fixed(0,1,14).lookAt(0,-.35,5).fov(43).motion(reveal).ticks(52,112).build())
            .shot(Shot.path(CinematicPath.smooth().key(112,14,-4,13).key(139,6,-6,15).key(148,0,-5,15).build())
                .lookAt(0,2,0).fov(57).roll(-7).ticks(112,148).build())
            .shot(Shot.fixed(0,-3,22).lookAt(0,0,1).fov(50).motion(recoil).ticks(148,195).build())
            .shot(Shot.orbit("king",17,-8,34).startAngle(58).lookAt("king").fov(43).ticks(195,222).blend(10).build())
            .shot(Shot.path(CinematicPath.linear().key(222,0,-2,25).key(320,0,-1,21).build())
                .lookAt(0,-2.5,0).fov(49).ticks(222,320).build()).build();
    }
}
