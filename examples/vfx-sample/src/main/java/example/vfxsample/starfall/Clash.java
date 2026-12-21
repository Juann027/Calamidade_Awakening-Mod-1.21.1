package example.vfxsample.starfall;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.calamidade_awakening.api.v1.*;
import dev.calamidade_awakening.api.v1.ParticleEmitter.Facing;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import static dev.calamidade_awakening.api.v1.Timeline.keyframe;
import static example.vfxsample.starfall.StarfallLab.*;

/**
 * Clash (vfx-sample 0.22.x): two forces meet in a beam struggle 70 blocks ahead, in three chapters.
 * <ol>
 * <li>Two forces: a crimson orb on the left and a cyan orb on the right, 72 blocks apart, each on a pillar of light;
 * the sky closes.</li>
 * <li>The clash: both beams meet in the middle. Every second the meeting point beats: a local impact frame in the
 * colour of the side that pushed, sparks, and the ground under it torn open.</li>
 * <li>Rupture: the crimson beam drives the meeting point across, the beats quicken to every 8 ticks, and the beam
 * breaks through. Eight impact frames stack on screen at once, the world holds, the right side is cratered
 * (radius 44) and a shock ring runs 260 blocks out.</li>
 * </ol>
 * The craters plan about 700,000 blocks; give {@code terrainMaxVolume} 1,200,000.
 */
public final class Clash {
    private Clash() {}

    static final int CHARGE = 0, CLASH = 80, PUSH = 360, BREAK = 440, LENGTH = 680;
    static final float SIDE = 36, Y = 12, REACH = 260, SPEED = 11;
    static final ResourceLocation CLASH_ID = id("clash");
    static final int RED = 0xffff2a3a, ROSE = 0xffff8090, BLOODV = 0xff3a0008, CYAN = 0xff38e8ff, TEAL = 0xff0a5a7a,
        DUSK = 0xff060816;
    static final int BEAT = 20, FAST = 8;

    public static void register() {
        Effects.register(CLASH_ID, new Effects.Definition(LENGTH, 300, RED, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1000).withPriority(Effects.Priority.HERO));
        Timeline.Builder tl = Timeline.builder(LENGTH)
            .phase("sky", CHARGE, BREAK + 80, 30, 60)
            .phase("orbs", CHARGE, BREAK + 2, 30, 2)
            .phase("lorb", BREAK, BREAK + 60, 1, 50)
            .phase("beams", CLASH, BREAK + 2, 4, 2)
            .phase("clash", CLASH, BREAK, 4, 2)
            .phase("final", BREAK - 2, BREAK + 24, 2, 14)
            .phase("rings", BREAK, BREAK + Math.round(REACH / SPEED) + 6, 1, 8)
            .phase("after", BREAK, LENGTH, 4, 120)
            .track("orb", keyframe(0, .1f), keyframe(CLASH, 1, Timeline.Easing.EASE_OUT))
            .track("lreveal", keyframe(CLASH, 0), keyframe(CLASH + 10, .5f, Timeline.Easing.EASE_OUT), keyframe(PUSH, .5f),
                keyframe(BREAK, 1, Timeline.Easing.EASE_IN))
            .track("rreveal", keyframe(CLASH, 0), keyframe(CLASH + 10, .5f, Timeline.Easing.EASE_OUT), keyframe(PUSH, .5f),
                keyframe(BREAK, 0, Timeline.Easing.EASE_IN))
            .track("push", keyframe(PUSH, 0), keyframe(BREAK, 1, Timeline.Easing.EASE_IN))
            .track("ring", keyframe(BREAK, 1), keyframe(BREAK + Math.round(REACH / SPEED), REACH, Timeline.Easing.EASE_OUT))
            .track("flash", keyframe(BREAK - 1, 0), keyframe(BREAK, 1), keyframe(BREAK + 16, 0, Timeline.Easing.EASE_OUT))
            .marker("clash", CLASH).marker("break", BREAK);
        Effects.timeline(CLASH_ID, tl.build());

        Point left = Point.center(SIDE, Y, 0), right = Point.center(-SIDE, Y, 0), middle = Point.center(0, Y, 0);
        // Terrain: the ground torn under the meeting point, the left orb's foot, and the crater of the rupture.
        Effects.terrain(CLASH_ID,
            TerrainEdit.carve(TerrainShape.crater(10, 6).profile(2).clearance(12).rough(1.2f, 3))
                .commitAt("clash").burn(TerrainPalette.burnt(), 1).glow(WHITE).cracks(1).smoke(.4f).cooling(LENGTH - CLASH)
                .progressive(TerrainProgression.radial().over(60, Timeline.Easing.EASE_OUT).front(2, WHITE, 1).build()).build(),
            TerrainEdit.carve(TerrainShape.crater(7, 4).profile(2).clearance(8).rough(1, 2).offset(-SIDE, 0, 0))
                .commitAt("clash").burn(TerrainPalette.burnt(), 1).glow(RED).smoke(.3f).cooling(LENGTH - CLASH).build(),
            TerrainEdit.carve(TerrainShape.crater(44, 22).profile(2).clearance(26).rough(2, 5).offset(SIDE, 0, 0))
                .commitAt("break").burn(TerrainPalette.burnt(), 3).glow(RED).cracks(1).smoke(1).cooling(LENGTH - BREAK)
                .progressive(TerrainProgression.radial().over(20, Timeline.Easing.EASE_OUT).front(4, ROSE, 3).build()).build());

        List<Beam> beams = new ArrayList<>();
        // The two beams, each revealed up to the meeting point.
        beams.add(Beam.builder(left, right).width(3, 14).color(WHITE, RED).track(Beam.Param.REVEAL, "lreveal")
            .weightPhase("beams").pulses(4, 6, 10)
            .emission(Emission.builder().core(WHITE, 7).halo(RED, BLOODV, 1.8f, 1.2f).whiteHot(.8f).build()).build());
        beams.add(Beam.builder(right, left).width(3, 14).color(WHITE, CYAN).track(Beam.Param.REVEAL, "rreveal")
            .weightPhase("beams").pulses(4, 6, 10)
            .emission(Emission.builder().core(WHITE, 7).halo(CYAN, TEAL, 1.8f, 1.2f).whiteHot(.8f).build()).build());
        // The breakthrough: the crimson beam at full width for a second.
        beams.add(Beam.builder(left, Point.center(-SIDE * 1.4, Y * .3, 0)).width(10, 34).color(WHITE, RED)
            .weightPhase("final").emission(Emission.builder().core(WHITE, 9).halo(RED, ROSE, 2.2f, 1.6f).whiteHot(1).build()).build());
        // The pillars under each orb.
        beams.add(Beam.builder(Point.center(SIDE, 0, 0), Point.center(SIDE, 90, 0)).width(1.4f, 6).color(ROSE, RED)
            .weightPhase("orbs").emission(Emission.builder().core(ROSE, 4).halo(RED, BLOODV, 1.3f, 1).build()).build());
        beams.add(Beam.builder(Point.center(-SIDE, 0, 0), Point.center(-SIDE, 90, 0)).width(1.4f, 6).color(WHITE, CYAN)
            .weightPhase("orbs").emission(Emission.builder().core(WHITE, 4).halo(CYAN, TEAL, 1.3f, 1).build()).build());
        Effects.beams(CLASH_ID, beams.toArray(Beam[]::new));

        Effects.primitives(CLASH_ID,
            Primitive.billboard(left, 5).gradient(WHITE, ROSE, RED).intensity(7).blend(Trail.Blend.ADDITIVE)
                .track(Primitive.Param.SIZE, "orb").weightPhase("orbs").build(),
            Primitive.billboard(left, 7).gradient(WHITE, ROSE, RED).intensity(6).blend(Trail.Blend.ADDITIVE)
                .weightPhase("lorb").build(),
            Primitive.billboard(right, 5).gradient(WHITE, CYAN, TEAL).intensity(7).blend(Trail.Blend.ADDITIVE)
                .track(Primitive.Param.SIZE, "orb").weightPhase("orbs").build(),
            Primitive.ring(left, 7, .5f).facing(Primitive.Facing.CAMERA).color(RED).intensity(5).blend(Trail.Blend.ADDITIVE)
                .spin(120).track(Primitive.Param.SIZE, "orb").weightPhase("orbs").build(),
            Primitive.ring(right, 7, .5f).facing(Primitive.Facing.CAMERA).color(CYAN).intensity(5).blend(Trail.Blend.ADDITIVE)
                .spin(-120).track(Primitive.Param.SIZE, "orb").weightPhase("orbs").build());

        // The meeting point: three rings that beat and slide with the push.
        List<Trail> trails = new ArrayList<>();
        float[] radii = {3, 5.5f, 8.5f};
        for (int i = 0; i < radii.length; i++) {
            float r = radii[i];
            int phase = i * 4;
            trails.add(Trail.path(middle, (s, t, out) -> {
                double beat = Math.exp(-((t.localAge() + phase) % BEAT) / 5.0);
                double radius = r * (1 + .5 * beat);
                double a = s * Math.TAU;
                out[0] = -SIDE * t.value("push") + Math.cos(a) * radius; out[1] = Math.sin(a) * radius; out[2] = 0;
            }).width(i == 0 ? 2.2f : 1.4f).segments(64).gradient(WHITE, i % 2 == 0 ? ROSE : CYAN, WHITE)
                .blend(Trail.Blend.ADDITIVE).intensity(i == 0 ? 7 : 5).softness(.6f).weightPhase("clash").build());
        }
        // The rupture: a shock ring on the ground and a softer one in the air, both from the right side.
        trails.add(Trail.path(Point.center(-SIDE, 1, 0), (s, t, out) -> {
            double a = s * Math.TAU, radius = t.value("ring");
            out[0] = Math.cos(a) * radius; out[1] = .5; out[2] = Math.sin(a) * radius;
        }).width(4).segments(128).gradient(WHITE, ROSE, RED).blend(Trail.Blend.ADDITIVE).intensity(6).softness(.6f)
            .weightPhase("rings").build());
        trails.add(Trail.path(Point.center(-SIDE, Y, 0), (s, t, out) -> {
            double a = s * Math.TAU, radius = t.value("ring") * .7;
            out[0] = Math.cos(a) * radius; out[1] = Math.sin(a) * radius * .35; out[2] = Math.sin(a) * radius;
        }).width(6).segments(128).color(0xffffc0c8).blend(Trail.Blend.ADDITIVE).intensity(2).softness(1)
            .weightPhase("rings").build());
        Effects.trails(CLASH_ID, trails.toArray(Trail[]::new));

        Effects.backdrop(CLASH_ID, Backdrop.gradient(DUSK, 0xff1a0610, DUSK).weightPhase("sky").build());
        Effects.atmosphere(CLASH_ID, Atmosphere.builder().sky(DUSK, 0xff1a0a1c, .85f).fog(0xff140812, .1f, 30, 380)
            .ambient(ROSE, .15f).exposure(.8f).weightPhase("sky").build());
        Effects.distortions(CLASH_ID,
            Distortion.builder(Distortion.Mode.HEAT, ScreenRegion.sphere(middle, 14, .5f)).strength(.6f)
                .weightPhase("clash").build(),
            Distortion.builder(Distortion.Mode.HEAT, ScreenRegion.sphere(left, 10, .5f)).strength(.4f)
                .track(Distortion.Param.STRENGTH, "orb").weightPhase("orbs").build(),
            Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(Point.center(-SIDE, 1, 0), 1, .08f)).strength(1)
                .track(Distortion.Param.RADIUS, "ring").weightPhase("rings").frequency(1.4f).speed(.8f).chromatic(.7f).build());
        Effects.lights(CLASH_ID,
            Light.point(left).color(RED).intensity(5).radius(56).weightPhase("orbs").build(),
            Light.point(right).color(CYAN).intensity(5).radius(56).weightPhase("orbs").build(),
            Light.point(middle).color(WHITE).intensity(5).radius(48).flicker(.3f, 6).weightPhase("clash").build(),
            Light.point(Point.center(-SIDE, 6, 0)).color(WHITE).intensity(8).radius(128).track(Light.Param.WEIGHT, "flash").build(),
            Light.point(Point.center(-SIDE, 3, 0)).color(RED).intensity(4).radius(64).flicker(.2f, 5).weightPhase("after").build());

        // Impact frames: one local frame per beat at the meeting point, the quickened beats of the push, then
        // eight full-screen styles stacked on the break, and a long crimson grade behind them.
        List<ImpactFrame> frames = new ArrayList<>();
        ScreenRegion focus = ScreenRegion.sphere(middle, 20, .5f);
        int beats = 0;
        for (int tick = CLASH + BEAT; tick < PUSH; tick += BEAT, beats++) {
            boolean red = beats % 2 == 0;
            frames.add(ImpactFrame.builder().palette(INK, red ? RED : CYAN, WHITE).threshold(.5f, .02f).contour(.8f)
                .invert(red ? 0 : 1).region(focus).timing(tick, 2).build());
        }
        for (int tick = PUSH; tick < BREAK - 4; tick += FAST, beats++)
            frames.add(ImpactFrame.builder().palette(INK, RED, WHITE).threshold(.48f, .02f).contour(1).streaks(.6f)
                .invert(beats % 2).region(focus).timing(tick, 2).build());
        ImpactFrame.Builder[] stack = {
            ImpactFrame.builder().palette(INK, WHITE).threshold(.45f, .01f).contour(.6f).invert(1),
            ImpactFrame.builder().palette(INK, RED, WHITE).threshold(.5f, .02f).posterize(3).contour(1).streaks(1),
            ImpactFrame.builder().palette(BLOODV, ROSE, WHITE).threshold(.48f, .04f).halftone(.8f).paletteMix(.8f),
            ImpactFrame.builder().palette(INK, CYAN, WHITE).threshold(.52f, .02f).contour(.9f).streaks(.7f).invert(.6f)
        };
        // Two waves of four, the second two ticks after the first: up to eight on screen together.
        for (int wave = 0; wave < 2; wave++)
            for (ImpactFrame.Builder style : stack)
                if (frames.size() < ImpactFrame.MAX_PER_EFFECT - 1) frames.add(style.timing(BREAK + wave * 2, 4).build());
        frames.add(ImpactFrame.builder().palette(BLOODV, RED, ROSE, WHITE).threshold(.5f, .2f).paletteMix(.35f)
            .intensity(.5f).timing(BREAK + 6, 50).build());
        Effects.impactFrames(CLASH_ID, frames.toArray(ImpactFrame[]::new));
        Effects.hitStop(CLASH_ID, HitStop.at(BREAK + 4, 10).fps(6).desaturate(.7f).range(800).build());

        Effects.titleCards(CLASH_ID,
            chapter(8, 60, "forces"), chapter(CLASH + 6, 60, "clash"), chapter(PUSH + 2, 50, "rupture"),
            TitleCard.at(BREAK + 30, 110).text("vfxsample.clash.title").subtitle("vfxsample.clash.subtitle")
                .color(WHITE).accent(RED).scale(6).tracking(.5f).veil(.6f).bars(.12f).reveal(.6f).range(1000).build());

        Point ground = Point.center(0, 1, 0), rightGround = Point.center(-SIDE, 1, 0);
        Effects.particles(CLASH_ID,
            // Sparks spraying from the meeting point, up and to both sides.
            ParticleEmitter.at(middle).sphere(2).startAt("clash").rate(320).speed(8, 26).spread(70).drag(.15f).gravity(10)
                .lifetime(14, 34).size(.08f, .16f).colors(WHITE, ROSE, CYAN).blend(Trail.Blend.ADDITIVE).intensity(5)
                .texture(SPARK).facing(Facing.VELOCITY).stretch(.06f).emitPhase("clash").maxParticles(2400).build(),
            // Dust from the torn ground under it.
            ParticleEmitter.at(ground).disc(12).startAt("clash").rate(40).speed(.5f, 2).spread(30).acceleration(0, 2, 0)
                .drag(.5f).turbulence(1.4f, .3f).lifetime(60, 120).size(3, 7).sizeOverLife(Trail.Curve.smooth(.6f, 2.2f))
                .alphaOverLife(Trail.Curve.smoothPoints(0, .5f, .4f, 0)).colors(0xff6a5a5a, 0xff4a4040, 0xff8a7a7a)
                .texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0).rotation(0, 360).spin(-6, 6).lit()
                .emitPhase("clash").maxParticles(600).build(),
            // Embers drawn into each orb while it charges.
            ParticleEmitter.at(left).sphere(14).rate(80).speed(.2f, .6f).attract(left, 18).drag(.2f).lifetime(20, 40)
                .size(.08f, .14f).colors(WHITE, ROSE, RED).blend(Trail.Blend.ADDITIVE).intensity(4).texture(SPARK)
                .facing(Facing.VELOCITY).stretch(.05f).emitPhase("orbs").maxParticles(800).build(),
            ParticleEmitter.at(right).sphere(14).rate(80).speed(.2f, .6f).attract(right, 18).drag(.2f).lifetime(20, 40)
                .size(.08f, .14f).colors(WHITE, CYAN, TEAL).blend(Trail.Blend.ADDITIVE).intensity(4).texture(SPARK)
                .facing(Facing.VELOCITY).stretch(.05f).emitPhase("orbs").maxParticles(800).build(),
            // The break: sparks and the right side's ground thrown up.
            ParticleEmitter.at(Point.center(-SIDE, Y, 0)).sphere(3).burstAt("break", 3000).speed(20, 80).drag(.2f).gravity(6)
                .lifetime(30, 80).size(.1f, .2f).colors(WHITE, ROSE, RED).blend(Trail.Blend.ADDITIVE).intensity(5)
                .texture(SPARK).facing(Facing.VELOCITY).stretch(.06f).maxParticles(3000).build(),
            ParticleEmitter.at(rightGround).disc(20).burstAt("break", 700).speed(10, 28).spread(35).gravity(24).drag(.08f)
                .lifetime(40, 90).size(.4f, .9f).colors(0xffffffff, 0xffd8d0c8, 0xffb8b0a8)
                .texture("minecraft:textures/block/cobblestone.png").rotation(0, 360).spin(-360, 360).lit().maxParticles(700).build(),
            ParticleEmitter.at(rightGround).disc(44).startAt("break").rate(90).speed(1, 4).spread(30).acceleration(0, 3, 0)
                .drag(.5f).turbulence(1.4f, .3f).lifetime(100, 200).size(6, 12).sizeOverLife(Trail.Curve.smooth(.6f, 2.4f))
                .alphaOverLife(Trail.Curve.smoothPoints(0, .55f, .4f, 0)).colors(0xff5a4a4a, 0xff3a3030, 0xff7a6a6a)
                .texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0).rotation(0, 360).spin(-6, 6).lit()
                .emitPhase("after").maxParticles(1200).build(),
            ParticleEmitter.at(Point.center(-SIDE, 40, 0)).disc(60).startAt("break").rate(80).speed(.2f, .8f).spread(40)
                .gravity(.8f).drag(.5f).turbulence(1.2f, .4f).lifetime(120, 240).size(.08f, .16f).colors(0xffffd0d8, ROSE, RED)
                .texture(EMBERS).sheet(4, 1, 4, ParticleEmitter.Animation.RANDOM, 0).pixelated().blend(Trail.Blend.ADDITIVE)
                .intensity(3).emitPhase("after").maxParticles(1600).build());
    }

    private static TitleCard chapter(int tick, int duration, String key) {
        return TitleCard.at(tick, duration).text("vfxsample.clash." + key).face(TitleCard.Face.LABEL)
            .place(TitleCard.Place.LOWER_THIRD).color(0xffffe0e4).accent(RED).scale(3).tracking(.6f).veil(.3f).reveal(.4f)
            .range(1000).build();
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("clash").executes(ctx -> start(ctx.getSource()));
    }

    private static int start(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Vec3 look = player.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0, look.z).normalize();
        Vec3 target = player.position().add(forward.scale(70));
        int y = player.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            (int) Math.floor(target.x), (int) Math.floor(target.z));
        var handle = Effects.start(CLASH_ID, player.serverLevel(),
            Placement.at(new Vec3(target.x, y, target.z), player.getYRot(), 0).withCaster(player));
        if (handle.isEmpty()) return 0;
        source.sendSuccess(() -> Component.translatable("vfxsample.clash.started"), false);
        return 1;
    }

    /** Client side: the shudder of each beat, the strain of the push and the blow of the break. */
    public static final class Client {
        private Client() {}

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(CLASH_ID, post -> {
                float near = (float) Math.max(.15, Math.min(1, 1 - post.distance() / 800));
                var tl = post.timeline();
                post.vignette(0xff12040a, .45f * tl.weight("sky") * near);
                double age = post.age();
                if (age >= CLASH && age < BREAK) {
                    int beat = age < PUSH ? BEAT : FAST;
                    double since = (age - CLASH) % beat;
                    float hit = (float) Math.exp(-since / 3.0);
                    post.shake((.12f + .35f * hit) * near);
                    post.aberration(.25f * hit * near);
                    post.zoomBlur(.2f * tl.value("push") * near);
                }
                double t = (age - BREAK) / 20.0;
                if (t < 0) return;
                post.flash(WHITE, (t < .05 ? 1 : (float) Math.exp(-(t - .05) * 10)) * .8f * near);
                post.shake(StarfallLab.Client.window(t, 0, .05, .8, 3) * near);
                post.aberration(StarfallLab.Client.window(t, 0, .05, .6, 2.5) * near);
                post.bloom(StarfallLab.Client.window(t, 0, .2, 1.2, 3) * .45f * near);
            });
        }
    }
}
