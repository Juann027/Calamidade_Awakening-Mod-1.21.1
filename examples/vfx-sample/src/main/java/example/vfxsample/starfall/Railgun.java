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
 * Railgun (vfx-sample 0.22.x): an orbital shot at the scale of The Shooting Star's Railgun, 230 blocks ahead, in three
 * chapters.
 * <ol>
 * <li>Lock on: the sky closes and a reticle of radius 200 draws itself on the ground, with three rings closing in.</li>
 * <li>Charge: a star of light gathers 300 blocks up, a guide beam touches the ground, twelve rails stand on the
 * reticle, and the screen beats faster and faster with one-tick impact frames.</li>
 * <li>Fire: a column of light of radius 60 comes down and the ground inside the reticle is erased through the whole
 * height of the world (a radius-200 column, about 48 million blocks, written over many ticks). Sixteen impact frames
 * in four waves stack up to eight on screen, the world holds, and a shock ring runs 700 blocks out.</li>
 * </ol>
 * Needs {@code terrainMaxVolume} of 50,000,000 and {@code terrainChunkPackets} (whole sections are swapped, not
 * written block by block); with {@code terrainLoadChunks} the far side, past view distance, is written too.
 */
public final class Railgun {
    private Railgun() {}

    static final int LOCK = 0, CHARGE = 120, FIRE = 280, LENGTH = 900;
    static final float RADIUS = 200, TOP = 300, REACH = 700, SPEED = 14;
    static final ResourceLocation RAILGUN = id("railgun");
    static final int ABYSS = 0xff02060c, STEEL = 0xff0c1c2a, CYAN = 0xff40e8ff, AZURE = 0xff3a8cff, FROST = 0xffd8f8ff,
        VIOLET = 0xff9a70ff;
    static final int RAILS = 12, BEATS = 10;

    public static void register() {
        Effects.register(RAILGUN, new Effects.Definition(LENGTH, 400, CYAN, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1000).withPriority(Effects.Priority.HERO));
        Timeline.Builder tl = Timeline.builder(LENGTH)
            .phase("sky", LOCK, FIRE + 400, 40, 120)
            .phase("reticle", LOCK, FIRE + 6, 10, 4)
            .phase("lock", LOCK + 20, CHARGE + 40, 10, 20)
            .phase("charge", CHARGE, FIRE + 2, 20, 2)
            .phase("guide", CHARGE + 30, FIRE, 6, 1)
            .phase("rails", CHARGE + 60, FIRE + 60, 10, 30)
            .phase("column", FIRE - 2, FIRE + 140, 2, 100)
            .phase("rings", FIRE + 6, FIRE + 6 + Math.round((REACH - RADIUS) / SPEED) + 8, 1, 10)
            .phase("after", FIRE, LENGTH, 6, 160)
            .track("reveal", keyframe(LOCK + 4, 0), keyframe(LOCK + 50, 1, Timeline.Easing.EASE_OUT))
            .track("close", keyframe(LOCK + 20, 1.35f), keyframe(CHARGE + 30, 1, Timeline.Easing.EASE_IN_OUT))
            .track("star", keyframe(CHARGE, .05f), keyframe(FIRE - 10, 1, Timeline.Easing.EASE_IN), keyframe(FIRE, 1.6f),
                keyframe(FIRE + 30, .1f, Timeline.Easing.EASE_OUT))
            .track("rise", keyframe(CHARGE + 60, 0), keyframe(FIRE - 20, 1, Timeline.Easing.EASE_OUT))
            .track("beam", keyframe(FIRE - 2, 0), keyframe(FIRE + 4, 1, Timeline.Easing.EASE_OUT), keyframe(FIRE + 60, .8f),
                keyframe(FIRE + 140, .3f, Timeline.Easing.EASE_IN))
            .track("ring", keyframe(FIRE + 6, RADIUS), keyframe(FIRE + 6 + Math.round((REACH - RADIUS) / SPEED), REACH, Timeline.Easing.EASE_OUT))
            .track("flash", keyframe(FIRE - 1, 0), keyframe(FIRE, 1), keyframe(FIRE + 20, 0, Timeline.Easing.EASE_OUT))
            .marker("charge", CHARGE).marker("fire", FIRE);
        Effects.timeline(RAILGUN, tl.build());

        // The shot: a radius-200 column 512 tall around the ground, cut to the world's build height by the planner.
        Effects.terrain(RAILGUN, TerrainEdit.carve(TerrainShape.cylinder(RADIUS, 512))
            .commitAt("fire").burn(TerrainPalette.vitrified(), 2).glow(CYAN).cracks(1).smoke(1).cooling(LENGTH - FIRE).build());

        Point ground = Point.center(0, 1, 0), top = Point.center(0, TOP, 0);
        List<Beam> beams = new ArrayList<>();
        // The guide: a thin line from the star to the ground while it charges.
        beams.add(Beam.builder(top, ground).width(1, 6).color(FROST, CYAN).weightPhase("guide").pulses(6, 8, 20)
            .emission(Emission.builder().core(FROST, 5).halo(CYAN, AZURE, 1.2f, .8f).build()).build());
        // The core of the shot.
        beams.add(Beam.builder(top, ground).width(16, 64).color(WHITE, CYAN).track(Beam.Param.REVEAL, "beam")
            .weightPhase("column").pulses(4, 8, 32)
            .emission(Emission.builder().core(WHITE, 8).halo(CYAN, AZURE, 2, 1.4f).whiteHot(.9f).build()).build());
        // The rails: twelve lines on the reticle, standing up as the charge builds.
        for (int k = 0; k < RAILS; k++) {
            double a = k * Math.TAU / RAILS;
            Point foot = Point.center(Math.cos(a) * RADIUS, 0, Math.sin(a) * RADIUS);
            Point head = Point.center(Math.cos(a) * RADIUS, TOP, Math.sin(a) * RADIUS);
            beams.add(Beam.builder(foot, head).width(1.2f, 5).color(FROST, k % 2 == 0 ? CYAN : VIOLET)
                .track(Beam.Param.REVEAL, "rise").weightPhase("rails")
                .emission(Emission.builder().core(FROST, 4).halo(CYAN, AZURE, 1.2f, .8f).build()).build());
        }
        Effects.beams(RAILGUN, beams.toArray(Beam[]::new));

        Effects.primitives(RAILGUN,
            // The reticle on the ground, drawn around, and three rings closing in on it.
            Primitive.ring(Point.center(0, 1.5, 0), RADIUS, 3).color(CYAN).intensity(5).blend(Trail.Blend.ADDITIVE)
                .track(Primitive.Param.REVEAL, "reveal").weightPhase("reticle").build(),
            Primitive.ring(Point.center(0, 1.5, 0), RADIUS * .75f, 1.5f).color(FROST).intensity(4).blend(Trail.Blend.ADDITIVE)
                .spin(30).arc(.8f).track(Primitive.Param.SIZE, "close").weightPhase("lock").build(),
            Primitive.ring(Point.center(0, 1.5, 0), RADIUS * .5f, 1.5f).color(CYAN).intensity(4).blend(Trail.Blend.ADDITIVE)
                .spin(-45).arc(.6f).track(Primitive.Param.SIZE, "close").weightPhase("lock").build(),
            Primitive.ring(Point.center(0, 1.5, 0), RADIUS * .25f, 1.5f).color(FROST).intensity(4).blend(Trail.Blend.ADDITIVE)
                .spin(80).arc(.4f).track(Primitive.Param.SIZE, "close").weightPhase("lock").build(),
            // The star of the charge, and its halo.
            Primitive.billboard(top, 14).gradient(WHITE, FROST, CYAN).intensity(8).blend(Trail.Blend.ADDITIVE)
                .track(Primitive.Param.SIZE, "star").weightPhase("charge").build(),
            Primitive.ring(top, 24, 2).facing(Primitive.Facing.CAMERA).color(CYAN).intensity(5).blend(Trail.Blend.ADDITIVE)
                .spin(120).track(Primitive.Param.SIZE, "star").weightPhase("charge").build(),
            // The column of the shot: radius 60 of light, from the star to the ground (at 110 it read as a cyan haze
            // over the whole view in the CI pictures, not as a column).
            Primitive.column(top, ground, 60).gradient(WHITE, FROST, CYAN).intensity(4).blend(Trail.Blend.ADDITIVE)
                .softness(.4f).track(Primitive.Param.WIDTH, "beam").track(Primitive.Param.REVEAL, "beam")
                .weightPhase("column").build(),
            // Its rim on the ground, burning.
            Primitive.ring(Point.center(0, 2, 0), RADIUS, 8).color(CYAN).intensity(6).blend(Trail.Blend.ADDITIVE)
                .weightPhase("column").build());

        // The shock rings: one on the ground and a softer one in the air, from the rim out to 700 blocks.
        Effects.trails(RAILGUN,
            Trail.path(Point.center(0, 1, 0), (s, t, out) -> {
                double a = s * Math.TAU, r = t.value("ring");
                out[0] = Math.cos(a) * r; out[1] = .5; out[2] = Math.sin(a) * r;
            }).width(6).segments(128).gradient(WHITE, FROST, CYAN).blend(Trail.Blend.ADDITIVE).intensity(6).softness(.6f)
                .weightPhase("rings").build(),
            Trail.path(Point.center(0, 40, 0), (s, t, out) -> {
                double a = s * Math.TAU, r = t.value("ring") * .8;
                out[0] = Math.cos(a) * r; out[1] = 0; out[2] = Math.sin(a) * r;
            }).width(10).segments(128).color(0xffc0f0ff).blend(Trail.Blend.ADDITIVE).intensity(2).softness(1)
                .weightPhase("rings").build());

        Effects.backdrop(RAILGUN, Backdrop.gradient(ABYSS, STEEL, ABYSS).weightPhase("sky").build());
        Effects.atmosphere(RAILGUN, Atmosphere.builder().sky(ABYSS, STEEL, .9f).fog(0xff06121c, .1f, 40, 600)
            .ambient(CYAN, .15f).exposure(.75f).weightPhase("sky").build());
        Effects.distortions(RAILGUN,
            Distortion.builder(Distortion.Mode.HEAT, ScreenRegion.sphere(top, 30, .5f)).strength(.6f)
                .track(Distortion.Param.STRENGTH, "star").weightPhase("charge").build(),
            Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(Point.center(0, 1, 0), RADIUS, .06f)).strength(1)
                .track(Distortion.Param.RADIUS, "ring").weightPhase("rings").frequency(1.2f).speed(.8f).chromatic(.7f).build());

        List<Light> lights = new ArrayList<>();
        lights.add(Light.point(top).color(CYAN).intensity(6).radius(128).weightPhase("charge").build());
        lights.add(Light.point(Point.center(0, 30, 0)).color(FROST).intensity(8).radius(128).track(Light.Param.WEIGHT, "flash").build());
        lights.add(Light.point(Point.center(0, 8, 0)).color(CYAN).intensity(6).radius(128).weightPhase("column").build());
        for (int k = 0; k < 8; k++) {
            double a = k * Math.TAU / 8;
            lights.add(Light.point(Point.center(Math.cos(a) * RADIUS, 4, Math.sin(a) * RADIUS)).color(k % 2 == 0 ? CYAN : VIOLET)
                .intensity(4).radius(48).flicker(.2f, 5).weightPhase("after").build());
        }
        Effects.lights(RAILGUN, lights.toArray(Light[]::new));

        // Impact frames: the charge beats faster and faster (one tick each, growing in strength), then four waves of
        // four styles two ticks apart on the shot (up to eight on screen at once), and a long cold grade behind them.
        List<ImpactFrame> frames = new ArrayList<>();
        for (int i = 0; i < BEATS; i++) {
            double f = (double) i / (BEATS - 1);
            int tick = CHARGE + 20 + (int) Math.round((FIRE - 14 - CHARGE - 20) * (1 - (1 - f) * (1 - f)));
            frames.add(ImpactFrame.builder().palette(INK, i % 2 == 0 ? CYAN : VIOLET, WHITE).threshold(.5f, .02f).contour(.8f)
                .intensity(.3f + .4f * (float) f).timing(tick, 1).build());
        }
        ImpactFrame.Builder[] stack = {
            ImpactFrame.builder().palette(INK, WHITE).threshold(.55f, .01f).contour(.7f),
            ImpactFrame.builder().palette(INK, CYAN, WHITE).threshold(.5f, .02f).posterize(3).contour(1).streaks(1),
            ImpactFrame.builder().palette(ABYSS, AZURE, FROST).threshold(.48f, .04f).halftone(.8f).paletteMix(.8f),
            ImpactFrame.builder().palette(INK, VIOLET, WHITE).threshold(.52f, .02f).contour(.9f).streaks(.7f).invert(.5f)
        };
        for (int wave = 0; wave < 4; wave++)
            for (ImpactFrame.Builder style : stack) frames.add(style.timing(FIRE + wave * 2, 4).build());
        frames.add(ImpactFrame.builder().palette(ABYSS, STEEL, CYAN, WHITE).threshold(.5f, .2f).paletteMix(.35f)
            .intensity(.5f).timing(FIRE + 10, 70).build());
        Effects.impactFrames(RAILGUN, frames.toArray(ImpactFrame[]::new));
        Effects.hitStop(RAILGUN, HitStop.at(FIRE + 8, 12).fps(6).desaturate(.7f).range(1000).build());

        Effects.titleCards(RAILGUN,
            chapter(8, 70, "lock"), chapter(CHARGE + 6, 70, "charge"), chapter(FIRE - 30, 30, "fire"),
            TitleCard.at(FIRE + 60, 120).text("vfxsample.railgun.title").subtitle("vfxsample.railgun.subtitle")
                .color(WHITE).accent(CYAN).scale(7).tracking(.5f).veil(.6f).bars(.12f).reveal(.6f).range(1000).build());

        Point rim = Point.center(0, 2, 0);
        Effects.particles(RAILGUN,
            // Motes drawn up into the star while it charges.
            ParticleEmitter.at(top).sphere(60).startAt("charge").rate(220).speed(.2f, .8f).attract(top, 30).drag(.15f)
                .lifetime(30, 60).size(.15f, .3f).colors(WHITE, FROST, CYAN).blend(Trail.Blend.ADDITIVE).intensity(4)
                .texture(SPARK).facing(Facing.VELOCITY).stretch(.06f).emitPhase("charge").maxParticles(2400).build(),
            // Sparks along the rim while the column burns.
            ParticleEmitter.at(rim).ring(RADIUS, 4).startAt("fire").rate(500).speed(4, 18).spread(50).gravity(10).drag(.1f)
                .lifetime(20, 50).size(.12f, .25f).colors(WHITE, FROST, CYAN).blend(Trail.Blend.ADDITIVE).intensity(5)
                .texture(SPARK).facing(Facing.VELOCITY).stretch(.06f).emitPhase("column").maxParticles(3200).build(),
            // The rim's ground thrown up.
            ParticleEmitter.at(rim).ring(RADIUS, 6).burstAt("fire", 1400).speed(12, 34).spread(40).gravity(24).drag(.06f)
                .lifetime(50, 110).size(.6f, 1.2f).colors(0xffffffff, 0xffd8d0c8, 0xffb8b0a8)
                .texture("minecraft:textures/block/cobblestone.png").rotation(0, 360).spin(-360, 360).lit().maxParticles(1400).build(),
            // A wall of dust rising from the rim.
            ParticleEmitter.at(rim).ring(RADIUS, 10).startAt("fire").rate(90).speed(1, 4).spread(20).acceleration(0, 4, 0)
                .drag(.5f).turbulence(1.4f, .3f).lifetime(120, 220).size(8, 16).sizeOverLife(Trail.Curve.smooth(.6f, 2.4f))
                .alphaOverLife(Trail.Curve.smoothPoints(0, .5f, .4f, 0)).colors(0xff3a4048, 0xff2a3038, 0xff4a5058)
                .texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0).rotation(0, 360).spin(-6, 6).lit()
                .emitPhase("after").maxParticles(1600).build(),
            // Frost ash falling into the shaft afterwards.
            ParticleEmitter.at(Point.center(0, 120, 0)).disc(RADIUS * .6f).startAt("fire").rate(120).speed(.2f, .8f).spread(40)
                .gravity(.8f).drag(.5f).turbulence(1.2f, .4f).lifetime(140, 260).size(.1f, .2f).colors(FROST, CYAN, 0xffffffff)
                .texture(EMBERS).sheet(4, 1, 4, ParticleEmitter.Animation.RANDOM, 0).pixelated().blend(Trail.Blend.ADDITIVE)
                .intensity(3).emitPhase("after").maxParticles(2000).build());
    }

    private static TitleCard chapter(int tick, int duration, String key) {
        return TitleCard.at(tick, duration).text("vfxsample.railgun." + key).face(TitleCard.Face.LABEL)
            .place(TitleCard.Place.LOWER_THIRD).color(0xffe0f8ff).accent(CYAN).scale(3).tracking(.6f).veil(.3f).reveal(.4f)
            .range(1000).build();
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("railgun").executes(ctx -> start(ctx.getSource()));
    }

    private static int start(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Vec3 look = player.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0, look.z).normalize();
        Vec3 target = player.position().add(forward.scale(230));
        int y = StarfallLab.groundY(player.serverLevel(), target.x, target.z);
        var handle = Effects.start(RAILGUN, player.serverLevel(),
            Placement.at(new Vec3(target.x, y, target.z), player.getYRot(), 0).withCaster(player));
        if (handle.isEmpty()) return 0;
        source.sendSuccess(() -> Component.translatable("vfxsample.railgun.started"), false);
        return 1;
    }

    /** Client side: the strain of the charge, the blow of the shot and the long shudder after. */
    public static final class Client {
        private Client() {}

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(RAILGUN, post -> {
                float near = (float) Math.max(.2, Math.min(1, 1 - post.distance() / 1000));
                var tl = post.timeline();
                post.vignette(0xff02080e, .5f * tl.weight("sky") * near);
                double age = post.age();
                if (age >= CHARGE && age < FIRE) {
                    float k = (float) ((age - CHARGE) / (FIRE - CHARGE));
                    post.shake(.05f + .35f * k * k * near);
                    post.aberration(.3f * k * k * near);
                    post.zoomBlur(.15f * k * near);
                }
                double t = (age - FIRE) / 20.0;
                if (t < 0) return;
                post.flash(WHITE, (t < .05 ? 1 : (float) Math.exp(-(t - .05) * 8)) * .6f * near);
                post.shake(StarfallLab.Client.window(t, 0, .05, 1.2, 5) * near);
                post.aberration(StarfallLab.Client.window(t, 0, .05, .8, 3) * near);
                post.zoomBlur(StarfallLab.Client.window(t, 0, .03, .3, 1.2) * .5f * near);
                post.bloom(StarfallLab.Client.window(t, 0, .2, 2, 5) * .45f * near);
            });
        }
    }
}
