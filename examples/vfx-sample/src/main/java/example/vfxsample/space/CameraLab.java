package example.vfxsample.space;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.calamidade_awakening.api.v1.*;
import dev.calamidade_awakening.api.v1.CameraTrack.Frame;
import dev.calamidade_awakening.api.v1.CinematicCamera.Shot;
import example.vfxsample.celestial.CelestialLab;
import example.vfxsample.models.ModelLab;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/** Caster camera exercises sharing the celestial laboratory's lifetime and stop command. */
public final class CameraLab {
    private static final String[] NAMES = {"dolly", "orbit", "handheld", "spring", "dollyzoom", "impact",
        "keyframes", "bossintro", "ultimate", "tracking", "whip"};
    private static final CameraTrack.Curve SOFT = CameraTrack.hermite(0, 0);
    private static final Frame REST = new Frame(0,0,0,0,0,0,0,0,0);

    private CameraLab() {}

    static void register() {
        BaconThrone.register();
        ActorLab.register();
        for (String name : NAMES) {
            var clock = Timeline.builder(240).phase("burst", 118, 154, 2, 16)
                .oscillator("breath", Timeline.Wave.SINE, 0, .09f, 78)
                .oscillator("sway", Timeline.Wave.SINE, 0, .6f, 113).build();
            var scene = CinematicScene.builder().origin(0, 5, -16).worldRange(64)
                .object(CinematicObject.model("core", SpaceLab.look(ModelLab.ORRERY, "spin")).size(5).build())
                .object(CinematicObject.model("moon", SpaceLab.look(ModelLab.SATELLITE, "idle"))
                    .orbit(6, 12, 0, 15).size(1.5).build())
                .camera(camera(name)).build();
            var id = SpaceLab.effect("camera_" + name, clock, scene, false);
            if (name.equals("ultimate") || name.equals("impact")) {
                Effects.lights(id, Light.point(Point.cinematic("core")).color(0xff80cdff).radius(12)
                    .intensity(2).weightPhase("burst").build());
                Effects.particles(id, ParticleEmitter.at(Point.cinematic("core")).sphere(2).rate(140)
                    .speed(1, 5).lifetime(12, 25).size(.08f, .2f).colors(0xffffffff, 0xff80c0ff, 0xff3050ff)
                    .blend(Trail.Blend.ADDITIVE).emitPhase("burst").maxParticles(256).build());
            }
        }
    }

    private static CameraTrack impact() {
        return CameraTrack.builder().key(0, REST, SOFT)
            .key(36, new Frame(0,0,-1,0,0,-3,-8,.3,.105), SOFT)
            .key(40, new Frame(.4,.5,3,2,-4,6,11,2,.105), SOFT)
            .key(110, REST, CameraTrack.spring(7, 1.5)).build();
    }

    private static CinematicCamera camera(String name) {
        var camera = CinematicCamera.builder().collision();
        var dolly = CinematicPath.linear().key(0,0,1,15).key(120,0,1,6).key(230,0,1,15).build();
        var fixed = Shot.fixed(0, 1, 10).lookAt("core").fov(55);
        switch (name) {
            case "dolly" -> camera.shot(Shot.path(dolly).lookAt("core").build());
            case "dollyzoom" -> camera.shot(Shot.path(dolly).lookAt("core").fov(48).dollyZoom(10).build());
            case "orbit" -> camera.shot(Shot.orbit("core", 11, 12, 30).startAngle(90).lookAt("core").build());
            case "tracking" -> camera.shot(fixed.lookAt("moon").lead(6).build());
            case "handheld" -> camera.shot(fixed.offsetTracks(null,"breath",null).angleTracks("sway",null)
                .motion(CameraTrack.builder().key(0, new Frame(0,0,0,0,0,0,0,.14,0), SOFT).build()).build());
            case "whip" -> camera.shot(fixed.motion(CameraTrack.builder().key(90, REST, SOFT)
                .key(99, new Frame(0,0,0,85,0,8,0,0,0), CameraTrack.bezier(.3,0,.2,1))
                .key(137, REST, CameraTrack.spring(7,1)).build()).build());
            case "spring", "keyframes" -> camera.shot(fixed.motion(CameraTrack.builder()
                .key(0, REST, SOFT).key(100, new Frame(5,3,-4,0,1,9,-6,0,.11),
                    name.equals("spring") ? CameraTrack.spring(5,1.6) : CameraTrack.bezier(.5,0,.2,1))
                .key(130, new Frame(5,3,-4,0,1,9,-6,0,.11), SOFT)
                .key(220, REST, CameraTrack.smoothDamp(7)).build()).build());
            case "impact" -> camera.shot(fixed.ticks(0,80).build())
                .shot(Shot.fixed(0,1,10).lookAt("core").fov(55).vibration(.35,1,30).motion(impact()).ticks(80,240).build());
            case "bossintro", "ultimate" -> {
                var crane = CinematicPath.smooth().constantSpeed().key(0,-7,-2,14)
                    .key(42,-3,1,9).key(80,0,3,7).build();
                camera.shot(Shot.path(crane).lookAt("core").ticks(0,80).build())
                    .shot(Shot.orbit("core", 8, 9, 28).startAngle(90).lookAt("core").ticks(80,180)
                        .motion(name.equals("ultimate") ? impact() : CameraTrack.builder().key(0,REST,SOFT)
                            .key(35,new Frame(0,0,0,0,0,-5,-15,0,.1),SOFT).key(100,REST,SOFT).build())
                        .blend(16).build())
                    .shot(Shot.fixed(0,5,17).lookAt("core").ticks(180,240).blend(35).build());
            }
            default -> throw new IllegalArgumentException(name);
        }
        return camera.build();
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        var root = Commands.literal("camera");
        root.then(Commands.literal("bacon").executes(ctx ->
            CelestialLab.startIds(ctx.getSource(), "camera bacon", BaconThrone.ID)));
        root.then(Commands.literal("faceoff").executes(ctx -> ActorLab.start(ctx.getSource(), "camera faceoff", ActorLab.FACEOFF)));
        root.then(Commands.literal("domain").executes(ctx -> ActorLab.start(ctx.getSource(), "camera domain", ActorLab.DOMAIN)));
        root.then(Commands.literal("arrival").executes(ctx -> ActorLab.start(ctx.getSource(), "camera arrival", ActorLab.ARRIVAL)));
        for (String name : NAMES) root.then(Commands.literal(name).executes(ctx ->
            CelestialLab.startIds(ctx.getSource(), "camera " + name, SpaceLab.id("camera_" + name))));
        return root.then(Commands.literal("stop").executes(ctx ->
            CelestialLab.stop(ctx.getSource().getPlayerOrException().getUUID())));
    }
}
