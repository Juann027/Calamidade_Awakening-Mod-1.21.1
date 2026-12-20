package example.vfxsample.starfall;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.calamidade_awakening.api.v1.*;
import dev.calamidade_awakening.api.v1.ParticleEmitter.Collision;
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
 * Quake (vfx-sample 0.22.x): the ground answers a blow. A fist of light drops on a point 50 blocks ahead; a shock
 * front runs out 120 blocks along the ground at six blocks a tick, and as it passes, the ground throws up rings of
 * its own chips (dirt near, stone farther out), cracks race out behind it, a dust wall rides it and each viewer's
 * screen jolts when the front reaches them, not before. A small crater stays at the centre (under the default
 * terrainMaxVolume).
 */
public final class Quake {
    private Quake() {}

    static final int HIT = 40, LENGTH = 260, SPEED = 6, REACH = 120;
    static final int[] RINGS = {16, 46, 86};
    static final ResourceLocation QUAKE = id("quake");
    static final String DIRT = "minecraft:textures/block/coarse_dirt.png", STONE = "minecraft:textures/block/cobblestone.png";

    /** Tick at which the front reaches {@code radius}. */
    static int arrival(float radius) { return HIT + Math.round(radius / SPEED); }

    public static void register() {
        Effects.register(QUAKE, new Effects.Definition(LENGTH, 200, GOLD, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(800).withPriority(Effects.Priority.HERO));
        Timeline.Builder tl = Timeline.builder(LENGTH)
            .phase("charge", 0, HIT, 20, 1)
            .phase("front", HIT, arrival(REACH) + 4, 1, 6)
            .phase("after", HIT, LENGTH, 4, 100)
            .track("fist", keyframe(HIT - 8, 0), keyframe(HIT, 1, Timeline.Easing.EASE_IN))
            .track("front", keyframe(HIT, 1), keyframe(arrival(REACH), REACH))
            .track("cracks", keyframe(HIT, 0), keyframe(arrival(64), 1, Timeline.Easing.EASE_OUT))
            .track("flash", keyframe(HIT - 1, 0), keyframe(HIT, 1), keyframe(HIT + 20, 0, Timeline.Easing.EASE_OUT))
            .marker("hit", HIT);
        for (int i = 0; i < RINGS.length; i++) tl.marker("ring" + i, arrival(RINGS[i]));
        Effects.timeline(QUAKE, tl.build());

        Effects.terrain(QUAKE, TerrainEdit.carve(TerrainShape.crater(12, 6).profile(3).clearance(10).rough(1.2f, 3))
            .commitAt("hit").burn(TerrainPalette.burnt(), 1).glow(EMBER).cracks(1).smoke(.6f).cooling(160).build());

        Point ground = Point.center(0, 1, 0);
        Beam fist = Beam.builder(Point.center(0, 90, 0), ground).width(9, 30).color(WHITE, GOLD).track(Beam.Param.REVEAL, "fist")
            .weightPhase("charge").emission(Emission.builder().core(WHITE, 7).halo(GOLD, EMBER, 1.8f, 1.2f).whiteHot(.8f).build())
            .build();
        Effects.beams(QUAKE, fist);
        Effects.lights(QUAKE,
            Light.point(Point.center(0, 6, 0)).color(0xffffe4b0).intensity(8).radius(96).track(Light.Param.WEIGHT, "flash").build(),
            Light.along(fist).color(GOLD).intensity(5).radius(40).build());
        // The front itself: a hot ring running out along the ground, with a fainter echo raised above it so it still
        // reads over a forest canopy.
        Effects.trails(QUAKE,
            Trail.path(ground, (s, t, out) -> {
                double a = s * Math.TAU, radius = t.value("front");
                out[0] = Math.cos(a) * radius; out[1] = .4; out[2] = Math.sin(a) * radius;
            }).width(2.5f).segments(128).gradient(WHITE, GOLD, EMBER).blend(Trail.Blend.ADDITIVE).intensity(5)
                .softness(.6f).weightPhase("front").build(),
            Trail.path(ground, (s, t, out) -> {
                double a = s * Math.TAU, radius = t.value("front") * .97;
                out[0] = Math.cos(a) * radius; out[1] = 14; out[2] = Math.sin(a) * radius;
            }).width(6f).segments(128).color(0xffffd9a0).blend(Trail.Blend.ADDITIVE).intensity(1.2f)
                .softness(1).weightPhase("front").build());
        Effects.distortions(QUAKE,
            Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(ground, 1, .08f)).strength(1)
                .track(Distortion.Param.RADIUS, "front").weightPhase("front").frequency(1.5f).speed(.8f).chromatic(.6f).build());
        Effects.impactFrames(QUAKE,
            ImpactFrame.builder().palette(INK, GOLD, WHITE).threshold(.5f, .02f).posterize(3).contour(1).streaks(1).timing(HIT, 1).build(),
            ImpactFrame.builder().palette(INK, WHITE).threshold(.45f, .01f).contour(.6f).invert(1).timing(HIT + 1, 1).build());
        Effects.hitStop(QUAKE, HitStop.at(HIT + 2, 5).fps(12).desaturate(.6f).range(300).build());
        Effects.decals(QUAKE,
            Decal.ground(Point.center(), 64).pattern(Decal.Pattern.CRACKS).blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.95f)
                .glow(EMBER, 2).reveal(Decal.Reveal.RADIAL, 2.5f).track(Decal.Param.REVEAL, "cracks").cooling(140, MAGMA)
                .startAt("hit").fade(1, 80).persist(600).build(),
            Decal.ground(Point.center(), 20).pattern(Decal.Pattern.SCORCH).blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.8f)
                .glow(EMBER, 2).cooling(120, 0xff3a0a02).startAt("hit").fade(1, 100).persist(600).build());

        // The ground's own chips thrown up as the front passes each ring (dirt close in, stone farther out), high enough
        // to clear a forest canopy, and a column of dust rising from the same ring: the dust wall that rides the front.
        List<ParticleEmitter> emitters = new ArrayList<>();
        for (int i = 0; i < RINGS.length; i++) {
            float r = RINGS[i];
            emitters.add(ParticleEmitter.at(ground).ring(r, 4).burstAt("ring" + i, Math.round(160 + r * 6)).radial(4)
                .speed(12, 24).spread(25).gravity(22).drag(.12f).lifetime(40, 80).size(.35f, .7f)
                .colors(0xffffffff, 0xffd8d0c8, 0xffb8b0a8).texture(i == 0 ? DIRT : STONE).rotation(0, 360).spin(-360, 360)
                .lit().collide(Collision.SETTLE, 0, 1).maxParticles(Math.round(160 + r * 6)).build());
            emitters.add(ParticleEmitter.at(ground).ring(r, 5).burstAt("ring" + i, Math.round(180 + r * 3)).radial(1.5f)
                .speed(2, 6).spread(20).acceleration(0, 2.2f, 0).drag(.5f).turbulence(1.5f, .2f).lifetime(80, 160)
                .size(4, 9).sizeOverLife(Trail.Curve.smooth(.5f, 2.5f)).alphaOverLife(Trail.Curve.smoothPoints(0, .65f, .5f, 0))
                .colors(0xffcfc2b0, 0xffa89a88, 0xffe8dccb).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0)
                .rotation(0, 360).spin(-6, 6).lit().maxParticles(Math.round(180 + r * 3)).build());
        }
        // Sparks from the blow itself.
        emitters.add(ParticleEmitter.at(ground).hemisphere(3).burstAt("hit", 800).speed(12, 34).gravity(24).drag(.3f)
            .lifetime(20, 50).size(.08f, .15f).colors(WHITE, GOLD, EMBER).blend(Trail.Blend.ADDITIVE).intensity(4)
            .texture(SPARK).facing(Facing.VELOCITY).stretch(.05f).collide(Collision.BOUNCE, .3f, 2).maxParticles(800).build());
        // A low dust skin left behind the front.
        emitters.add(ParticleEmitter.at(ground).disc(REACH * .85f).startAt("hit").rate(90).speed(.4f, 1.8f).spread(30)
            .acceleration(0, 1.4f, 0).drag(.6f).turbulence(1.3f, .2f).lifetime(100, 200).size(3, 7)
            .sizeOverLife(Trail.Curve.smooth(.6f, 2.2f)).alphaOverLife(Trail.Curve.smoothPoints(0, .45f, .4f, 0))
            .colors(0xffcfc2b0, 0xffa89a88, 0xffe8dccb).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0)
            .rotation(0, 360).spin(-6, 6).lit().emitPhase("front").maxParticles(900).build());
        Effects.particles(QUAKE, emitters.toArray(ParticleEmitter[]::new));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("quake").executes(ctx -> start(ctx.getSource()));
    }

    private static int start(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Vec3 look = player.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0, look.z).normalize();
        Vec3 target = player.position().add(forward.scale(50));
        int y = player.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            (int) Math.floor(target.x), (int) Math.floor(target.z));
        var handle = Effects.start(QUAKE, player.serverLevel(),
            Placement.at(new Vec3(target.x, y, target.z), player.getYRot(), 0).withCaster(player));
        if (handle.isEmpty()) return 0;
        source.sendSuccess(() -> Component.translatable("vfxsample.quake.started"), false);
        return 1;
    }

    /** Client side: a flash at the blow, and a jolt for each viewer when the front reaches them. */
    public static final class Client {
        private Client() {}

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(QUAKE, post -> {
                double age = post.age();
                double t = (age - HIT) / 20.0;
                if (t < 0) {
                    post.vignette(0xff2a1406, .3f * post.timeline().weight("charge"));
                    return;
                }
                float near = (float) Math.max(.2, Math.min(1, 1 - post.distance() / 400));
                post.flash(0xfffff0d8, (float) Math.exp(-t * 7) * near);
                // The front reaches this viewer distance / SPEED ticks after the blow: the jolt waits for it.
                double since = (age - HIT - post.distance() / SPEED) / 20.0;
                if (since >= 0 && post.distance() <= REACH + 20) {
                    post.shake(StarfallLab.Client.window(since, 0, .03, .25, 1.2) * 1.2f);
                    post.aberration(StarfallLab.Client.window(since, 0, .03, .2, .8) * .6f);
                }
                post.zoomBlur(StarfallLab.Client.window(t, 0, .03, .2, .8) * .4f * near);
            });
        }
    }
}
