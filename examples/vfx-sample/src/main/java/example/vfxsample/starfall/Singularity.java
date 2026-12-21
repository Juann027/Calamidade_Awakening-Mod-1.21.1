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
 * Singularity (vfx-sample 0.22.x): a black hole opens 30 blocks over the ground, 80 blocks ahead, in four chapters.
 * <ol>
 * <li>Tear: a black core grows inside a gravity well; the sky turns deep violet.</li>
 * <li>Disc: an accretion disc of six spinning rings of light, matter spiralling in, and the ground eaten from the
 * outside in (a radius-40 sphere carved inward, as if pulled up), its chips flying to the core.</li>
 * <li>Collapse: the disc and the core shrink to a point; the world holds.</li>
 * <li>Burst: a strobe of ten impact frames (negative and ink in turn, layered two at a time), a white flash, three
 * shock rings running 250 blocks out, then violet embers drifting down.</li>
 * </ol>
 * The sphere plans about 270,000 blocks; it fits a {@code terrainMaxVolume} of 300,000.
 */
public final class Singularity {
    private Singularity() {}

    static final int TEAR = 0, DISC = 60, COLLAPSE = 260, BURST = 300, LENGTH = 560;
    static final float CORE_Y = 30, REACH = 250, SPEED = 12;
    static final ResourceLocation SINGULARITY = id("singularity");
    static final int VOIDV = 0xff07031a, DEEP = 0xff1c0a3a, ORCHID = 0xffc070ff, ACID = 0xff7ae0ff, HOT = 0xffffe0b0,
        AMBER = 0xffffa040;

    public static void register() {
        Effects.register(SINGULARITY, new Effects.Definition(LENGTH, 300, ORCHID, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1000).withPriority(Effects.Priority.HERO));
        Effects.timeline(SINGULARITY, Timeline.builder(LENGTH)
            .phase("sky", TEAR, BURST + 160, 30, 90)
            .phase("well", TEAR, BURST, 20, 1)
            .phase("disc", DISC, COLLAPSE + 30, 20, 4)
            .phase("collapse", COLLAPSE, BURST, 6, 1)
            .phase("rings", BURST, BURST + Math.round(REACH / SPEED) + 6, 1, 8)
            .phase("after", BURST, LENGTH, 4, 120)
            .track("core", keyframe(10, .1f), keyframe(DISC, 1, Timeline.Easing.EASE_OUT), keyframe(COLLAPSE, 1.6f),
                keyframe(BURST - 2, .05f, Timeline.Easing.EASE_IN))
            .track("disc", keyframe(DISC, .2f), keyframe(DISC + 60, 1, Timeline.Easing.EASE_OUT), keyframe(COLLAPSE, 1.15f),
                keyframe(BURST - 2, .02f, Timeline.Easing.EASE_IN))
            .track("pull", keyframe(DISC, 0), keyframe(COLLAPSE, 1, Timeline.Easing.EASE_IN))
            .track("ring", keyframe(BURST, 1), keyframe(BURST + Math.round(REACH / SPEED), REACH, Timeline.Easing.EASE_OUT))
            .track("flash", keyframe(BURST - 1, 0), keyframe(BURST, 1), keyframe(BURST + 16, 0, Timeline.Easing.EASE_OUT))
            .marker("eat", DISC + 20).marker("burst", BURST).build());

        // The ground eaten from the outside in, over the disc's life.
        Effects.terrain(SINGULARITY, TerrainEdit.carve(TerrainShape.sphere(40).rough(2f, 4))
            .commitAt("eat").burn(TerrainPalette.burnt(), 2).glow(ORCHID).smoke(.6f).cooling(LENGTH - DISC)
            .progressive(TerrainProgression.inward().over(COLLAPSE - DISC - 30, Timeline.Easing.EASE_IN)
                .front(3, ORCHID, 2).build())
            .build());

        Point core = Point.center(0, CORE_Y, 0);
        Effects.primitives(SINGULARITY,
            // The core: black, then a hot rim around it.
            Primitive.billboard(core, 6).color(0xff000000).blend(Trail.Blend.ALPHA).softness(.15f)
                .track(Primitive.Param.SIZE, "core").weightPhase("well").build(),
            Primitive.ring(core, 6.6f, .5f).facing(Primitive.Facing.CAMERA).gradient(HOT, AMBER, ORCHID).intensity(6)
                .blend(Trail.Blend.ADDITIVE).track(Primitive.Param.SIZE, "core").weightPhase("well").build());

        // The disc: six tilted rings spinning at different speeds, their radius following "disc".
        List<Trail> rings = new ArrayList<>();
        float[] radii = {9, 12, 15, 19, 24, 30};
        for (int i = 0; i < radii.length; i++) {
            float r = radii[i];
            double speed = 1.6 / Math.sqrt(r / 9);   // inner rings turn faster
            double tilt = Math.toRadians(14 + (i % 2) * 6);
            int inner = i < 2 ? HOT : i < 4 ? AMBER : ORCHID;
            rings.add(Trail.path(core, (s, t, out) -> {
                double k = t.value("disc");
                double a = s * Math.TAU + t.localAge() / 20.0 * speed;
                double x = Math.cos(a) * r * k, z = Math.sin(a) * r * k;
                out[0] = x; out[1] = z * Math.sin(tilt); out[2] = z * Math.cos(tilt);
            }).width(i < 2 ? 1.6f : 2.4f).segments(96).gradient(inner, ORCHID, ACID).blend(Trail.Blend.ADDITIVE)
                .intensity(i < 2 ? 6 : 4).softness(.6f).weightPhase("disc").build());
        }
        // The burst: two shock rings on the ground and one in the air.
        rings.add(Trail.path(Point.center(0, 1, 0), (s, t, out) -> {
            double a = s * Math.TAU, radius = t.value("ring");
            out[0] = Math.cos(a) * radius; out[1] = .5; out[2] = Math.sin(a) * radius;
        }).width(4).segments(128).gradient(WHITE, ACID, ORCHID).blend(Trail.Blend.ADDITIVE).intensity(6).softness(.6f)
            .weightPhase("rings").build());
        rings.add(Trail.path(core, (s, t, out) -> {
            double a = s * Math.TAU, radius = t.value("ring") * .8;
            out[0] = Math.cos(a) * radius; out[1] = 0; out[2] = Math.sin(a) * radius;
        }).width(6).segments(128).color(0xffe0c0ff).blend(Trail.Blend.ADDITIVE).intensity(2).softness(1)
            .weightPhase("rings").build());
        Effects.trails(SINGULARITY, rings.toArray(Trail[]::new));

        Effects.backdrop(SINGULARITY, Backdrop.gradient(VOIDV, DEEP, VOIDV).weightPhase("sky").build());
        Effects.atmosphere(SINGULARITY, Atmosphere.builder().sky(VOIDV, DEEP, .9f).fog(0xff120626, .1f, 30, 360)
            .ambient(ORCHID, .2f).exposure(.75f).weightPhase("sky").build());
        Effects.distortions(SINGULARITY,
            Distortion.builder(Distortion.Mode.GRAVITY, ScreenRegion.sphere(core, 26, .6f)).strength(.9f)
                .track(Distortion.Param.STRENGTH, "core").weightPhase("well").build(),
            Distortion.builder(Distortion.Mode.VORTEX, ScreenRegion.sphere(core, 34, .5f)).strength(.6f)
                .track(Distortion.Param.STRENGTH, "pull").weightPhase("disc").chromatic(.4f).build(),
            Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(Point.center(0, 1, 0), 1, .08f)).strength(1)
                .track(Distortion.Param.RADIUS, "ring").weightPhase("rings").frequency(1.4f).speed(.8f).chromatic(.7f).build());
        Effects.lights(SINGULARITY,
            Light.point(core).color(AMBER).intensity(5).radius(64).weightPhase("disc").build(),
            Light.point(core).color(WHITE).intensity(8).radius(128).track(Light.Param.WEIGHT, "flash").build(),
            Light.point(Point.center(0, 2, 0)).color(ORCHID).intensity(4).radius(56).flicker(.2f, 4).weightPhase("after").build());

        // The burst: ten frames over eight ticks, each two long, negative and ink in turn.
        List<ImpactFrame> frames = new ArrayList<>();
        ImpactFrame.Builder[] strobe = {
            ImpactFrame.builder().palette(INK, WHITE).threshold(.45f, .01f).contour(.6f).invert(1),
            ImpactFrame.builder().palette(INK, ORCHID, WHITE).threshold(.5f, .02f).posterize(3).contour(1).streaks(1),
            ImpactFrame.builder().palette(VOIDV, ACID, WHITE).threshold(.48f, .04f).halftone(.8f).paletteMix(.8f),
            ImpactFrame.builder().palette(INK, AMBER, WHITE).threshold(.52f, .02f).contour(.9f).streaks(.7f).invert(.6f)
        };
        for (int i = 0; i < 10; i++) frames.add(strobe[i % strobe.length].timing(BURST + (i * 8) / 10, 2).build());
        // The collapse: a slow violet grade while it closes.
        frames.add(ImpactFrame.builder().palette(VOIDV, DEEP, ORCHID, WHITE).threshold(.5f, .2f).paletteMix(.4f)
            .intensity(.6f).timing(COLLAPSE, BURST - COLLAPSE).build());
        Effects.impactFrames(SINGULARITY, frames.toArray(ImpactFrame[]::new));
        Effects.hitStop(SINGULARITY, HitStop.at(BURST - 8, 8).fps(6).desaturate(.6f).range(800).build());

        Effects.titleCards(SINGULARITY,
            chapter(8, 50, "tear"), chapter(DISC + 4, 60, "disc"), chapter(COLLAPSE + 2, 30, "collapse"),
            TitleCard.at(BURST + 30, 110).text("vfxsample.singularity.title").subtitle("vfxsample.singularity.subtitle")
                .color(WHITE).accent(ORCHID).scale(6).tracking(.5f).veil(.6f).bars(.12f).reveal(.6f).range(1000).build());

        Point ground = Point.center(0, 1, 0);
        Effects.particles(SINGULARITY,
            // Matter spiralling into the core.
            ParticleEmitter.at(core).ring(34, 4).startAt("eat").rate(260).speed(.5f, 2).spread(20).orbit(120)
                .attract(core, 22).drag(.1f).lifetime(40, 90).size(.1f, .2f).colors(HOT, AMBER, ORCHID)
                .blend(Trail.Blend.ADDITIVE).intensity(4).texture(SPARK).facing(Facing.VELOCITY).stretch(.06f)
                .emitPhase("disc").maxParticles(2400).build(),
            // The ground's own chips torn up and pulled in.
            ParticleEmitter.at(ground).ring(36, 6).startAt("eat").rate(120).speed(4, 10).spread(25).attract(core, 14)
                .drag(.12f).lifetime(50, 100).size(.35f, .7f).colors(0xffffffff, 0xffd8d0c8, 0xffb8b0a8)
                .texture("minecraft:textures/block/cobblestone.png").rotation(0, 360).spin(-360, 360).lit()
                .emitPhase("disc").maxParticles(900).build(),
            // Dust lifted from the eaten ground.
            ParticleEmitter.at(ground).disc(40).startAt("eat").rate(35).speed(.5f, 2).spread(30).acceleration(0, 2, 0)
                .attract(core, 3).drag(.5f).turbulence(1.4f, .3f).lifetime(60, 120).size(2, 5)
                .sizeOverLife(Trail.Curve.smooth(.6f, 2.2f)).alphaOverLife(Trail.Curve.smoothPoints(0, .55f, .4f, 0))
                .colors(0xff5a4a68, 0xff3a3048, 0xff6a5a78).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0)
                .rotation(0, 360).spin(-6, 6).lit().emitPhase("disc").maxParticles(500).build(),
            // The burst: sparks thrown out in every direction.
            ParticleEmitter.at(core).sphere(2).burstAt("burst", 2400).speed(20, 70).drag(.2f).gravity(6).lifetime(30, 80)
                .size(.1f, .2f).colors(WHITE, ACID, ORCHID).blend(Trail.Blend.ADDITIVE).intensity(5).texture(SPARK)
                .facing(Facing.VELOCITY).stretch(.06f).maxParticles(2400).build(),
            // Violet embers drifting down after.
            ParticleEmitter.at(Point.center(0, 50, 0)).disc(70).startAt("burst").rate(90).speed(.2f, .8f).spread(40)
                .gravity(.8f).drag(.5f).turbulence(1.2f, .4f).lifetime(120, 240).size(.08f, .16f)
                .colors(0xffe0c0ff, ORCHID, ACID).texture(EMBERS).sheet(4, 1, 4, ParticleEmitter.Animation.RANDOM, 0)
                .pixelated().blend(Trail.Blend.ADDITIVE).intensity(3).emitPhase("after").maxParticles(1600).build());
    }

    private static TitleCard chapter(int tick, int duration, String key) {
        return TitleCard.at(tick, duration).text("vfxsample.singularity." + key).face(TitleCard.Face.LABEL)
            .place(TitleCard.Place.LOWER_THIRD).color(0xffe8dcff).accent(ORCHID).scale(3).tracking(.6f).veil(.3f).reveal(.4f)
            .range(1000).build();
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("singularity").executes(ctx -> start(ctx.getSource()));
    }

    private static int start(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Vec3 look = player.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0, look.z).normalize();
        Vec3 target = player.position().add(forward.scale(80));
        int y = player.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            (int) Math.floor(target.x), (int) Math.floor(target.z));
        var handle = Effects.start(SINGULARITY, player.serverLevel(),
            Placement.at(new Vec3(target.x, y, target.z), player.getYRot(), 0).withCaster(player));
        if (handle.isEmpty()) return 0;
        source.sendSuccess(() -> Component.translatable("vfxsample.singularity.started"), false);
        return 1;
    }

    /** Client side: the pull of the well, the hold of the collapse and the blow of the burst. */
    public static final class Client {
        private Client() {}

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(SINGULARITY, post -> {
                float near = (float) Math.max(.15, Math.min(1, 1 - post.distance() / 800));
                var tl = post.timeline();
                post.vignette(0xff0a0420, .5f * tl.weight("sky") * near);
                float pull = tl.weight("collapse");
                post.zoomBlur(.35f * pull * near);
                post.aberration(.4f * pull * near);
                post.shake(.25f * tl.weight("disc") * tl.value("pull") * near);
                double t = (post.age() - BURST) / 20.0;
                if (t < 0) return;
                post.flash(WHITE, (t < .05 ? 1 : (float) Math.exp(-(t - .05) * 10)) * .85f * near);
                post.shake(StarfallLab.Client.window(t, 0, .05, .8, 3) * near);
                post.aberration(StarfallLab.Client.window(t, 0, .05, .6, 2.5) * near);
                post.bloom(StarfallLab.Client.window(t, 0, .2, 1.2, 3) * .45f * near);
            });
        }
    }
}
