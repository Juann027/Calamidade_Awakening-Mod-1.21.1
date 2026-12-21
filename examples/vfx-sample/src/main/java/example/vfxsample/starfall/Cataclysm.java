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
 * Cataclysm (vfx-sample 0.22.x): one effect in five chapters, about 38 seconds, each with its own title card.
 * <ol>
 * <li>Omen: the sky closes to black and crimson, a seal of runes 64 blocks wide opens, six pillars of light rise on a
 * ring 44 blocks out.</li>
 * <li>Rain: six lances fall on the ring one after another, each with its own one-tick impact frames, sparks and
 * flash; three of them leave craters.</li>
 * <li>Convergence: the six pillars bend their light into a star forming 90 blocks up; the world holds; the first,
 * third and fifth hits come back as comic panels and shatter.</li>
 * <li>Cataclysm: the star falls. Its landing plays a strobe of twelve impact frames in four styles, layered two at
 * a time, then a hit-stop; a radius-56 crater opens behind a molten front and a shock front of light and dust runs
 * 300 blocks out.</li>
 * <li>Aftermath: embers and ash, the crater cooling, the sky coming back.</li>
 * </ol>
 * Placed 100 blocks ahead. The craters plan about 900,000 blocks: raise {@code terrainMaxVolume} to 1,200,000.
 */
public final class Cataclysm {
    private Cataclysm() {}

    static final int OMEN = 0, RAIN = 80, CONVERGE = 200, FALL = 300, LAND = 320, LENGTH = 760;
    static final int[] STRIKES = {90, 104, 118, 132, 146, 160};
    static final float RING = 44, STAR_Y = 90, FRONT = 300, SPEED = 10;
    /** Rings where the front throws up dust walls (an emitter reaches at most 128 blocks). */
    static final float[] WALLS = {40, 70, 100, 125};
    static final ResourceLocation CATACLYSM = id("cataclysm");
    static final int CRIMSON = 0xffe0103a, BLOOD = 0xff3a0008, VOID = 0xff050008, BONE = 0xfff4e8e0,
        SOLAR = 0xffffd27a, PLASMA = 0xffff7a2a, VIOLET = 0xffa070ff;

    static double ringX(int k) { return Math.cos(k * Math.PI / 3) * RING; }
    static double ringZ(int k) { return Math.sin(k * Math.PI / 3) * RING; }

    public static void register() {
        Effects.register(CATACLYSM, new Effects.Definition(LENGTH, 340, CRIMSON, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1000).withPriority(Effects.Priority.HERO));

        Timeline.Builder tl = Timeline.builder(LENGTH)
            .phase("omen", OMEN, LAND + 20, 30, 40)
            // The closed sky outlasts the omen: the aftermath plays under ash, not a clear noon.
            .phase("sky", OMEN, LAND + 180, 30, 100)
            .phase("rain", RAIN, CONVERGE + 10, 4, 10)
            .phase("converge", CONVERGE, LAND, 10, 2)
            .phase("front", LAND, LAND + Math.round(FRONT / SPEED) + 6, 1, 8)
            .phase("after", LAND, LENGTH, 4, 160)
            .track("seal", keyframe(0, 0), keyframe(60, 1, Timeline.Easing.EASE_IN_OUT))
            .track("pillars", keyframe(20, 0), keyframe(70, 1, Timeline.Easing.EASE_OUT))
            .track("star", keyframe(CONVERGE, .2f), keyframe(FALL - 4, 9, Timeline.Easing.EASE_IN))
            .track("bend", keyframe(CONVERGE, 0), keyframe(CONVERGE + 40, 1, Timeline.Easing.EASE_IN_OUT))
            .track("fall", keyframe(FALL, 0), keyframe(LAND, 1, Timeline.Easing.EASE_IN))
            .track("front", keyframe(LAND, 1), keyframe(LAND + Math.round(FRONT / SPEED), FRONT))
            .track("heat", keyframe(LAND, 1), keyframe(LENGTH, .1f, Timeline.Easing.EASE_OUT))
            .track("flash", keyframe(LAND - 1, 0), keyframe(LAND, 1), keyframe(LAND + 14, 0, Timeline.Easing.EASE_OUT))
            .marker("land", LAND);
        for (int k = 0; k < STRIKES.length; k++) {
            int s = STRIKES[k];
            tl.track("r" + k, keyframe(s - 5, 0), keyframe(s, 1, Timeline.Easing.EASE_IN)).marker("s" + k, s);
            // Each lance lives a second around its own hit: six at once washed the screen out in the CI pictures.
            tl.phase("l" + k, s - 6, s + 14, 2, 10);
        }
        for (int w = 0; w < WALLS.length; w++) tl.marker("wall" + w, LAND + Math.round(WALLS[w] / SPEED));
        Effects.timeline(CATACLYSM, tl.build());

        // Terrain: three of the six lances crater the ring; the star opens the great crater.
        Effects.terrain(CATACLYSM,
            TerrainEdit.carve(TerrainShape.crater(12, 7).profile(2).clearance(14).rough(1.2f, 3).offset((float) -ringX(0), 0, (float) ringZ(0)))
                .commitAt("s0").burn(TerrainPalette.burnt(), 1).glow(CRIMSON).cracks(1).smoke(.5f).cooling(200).build(),
            TerrainEdit.carve(TerrainShape.crater(12, 7).profile(2).clearance(14).rough(1.2f, 3).offset((float) -ringX(2), 0, (float) ringZ(2)))
                .commitAt("s2").burn(TerrainPalette.burnt(), 1).glow(CRIMSON).cracks(1).smoke(.5f).cooling(200).build(),
            TerrainEdit.carve(TerrainShape.crater(12, 7).profile(2).clearance(14).rough(1.2f, 3).offset((float) -ringX(4), 0, (float) ringZ(4)))
                .commitAt("s4").burn(TerrainPalette.burnt(), 1).glow(CRIMSON).cracks(1).smoke(.5f).cooling(200).build(),
            TerrainEdit.carve(TerrainShape.crater(56, 28).profile(2).clearance(30).rough(2.2f, 5))
                .commitAt("land").burn(TerrainPalette.burnt(), 3).glow(PLASMA).cracks(1).smoke(1).cooling(LENGTH - LAND)
                .progressive(TerrainProgression.radial().over(24, Timeline.Easing.EASE_OUT).front(5, SOLAR, 3).build())
                .build());

        Point ground = Point.center(0, 1, 0);
        Point star = Point.center(0, STAR_Y, 0);
        List<Beam> beams = new ArrayList<>();
        for (int k = 0; k < 6; k++) {
            Point foot = Point.center(ringX(k), 0, ringZ(k));
            Point top = Point.center(ringX(k), 120, ringZ(k));
            // The pillar: from the ground up, until the convergence bends it.
            beams.add(Beam.builder(foot, top).width(1.6f, 8).color(BONE, CRIMSON).track(Beam.Param.REVEAL, "pillars")
                .weightPhase("omen").emission(Emission.builder().core(BONE, 4).halo(CRIMSON, BLOOD, 1.4f, 1).build()).build());
            // The lance of the rain: steep, from high above and a little outward. A wide slant toward the
            // viewer passed beside the camera and smeared the screen edges in the CI pictures.
            Point sky = Point.center(ringX(k) * 1.5, 260, ringZ(k) * 1.5 + 30);
            beams.add(Beam.builder(sky, foot).width(3, 12).color(WHITE, k % 2 == 0 ? CRIMSON : VIOLET)
                .track(Beam.Param.REVEAL, "r" + k).weightPhase("l" + k).pulses(3, 4, 14)
                .emission(Emission.builder().core(WHITE, 7).halo(CRIMSON, VIOLET, 1.8f, 1.2f).whiteHot(.8f).build()).build());
        }
        // The convergence: from each pillar's top to the star, revealed by "bend".
        for (int k = 0; k < 3; k++) {
            int a = k * 2;
            beams.add(Beam.builder(Point.center(ringX(a), 120, ringZ(a)), star).width(2, 10).color(BONE, SOLAR)
                .track(Beam.Param.REVEAL, "bend").weightPhase("converge")
                .emission(Emission.builder().core(BONE, 5).halo(SOLAR, PLASMA, 1.5f, 1).build()).build());
        }
        // The fall: the star comes down.
        Beam fall = Beam.builder(star, ground).width(14, 46).color(WHITE, SOLAR).track(Beam.Param.REVEAL, "fall")
            .weightPhase("converge").emission(Emission.builder().core(WHITE, 8).halo(SOLAR, PLASMA, 2, 1.4f).whiteHot(.9f).build()).build();
        beams.add(fall);
        Effects.beams(CATACLYSM, beams.toArray(Beam[]::new));

        Effects.primitives(CATACLYSM,
            Primitive.billboard(star, 3).color(WHITE).gradient(WHITE, SOLAR, PLASMA).intensity(8).blend(Trail.Blend.ADDITIVE)
                .track(Primitive.Param.SIZE, "star").weightPhase("converge").build(),
            Primitive.ring(Point.center(0, STAR_Y, 0), 10, .6f).color(SOLAR).intensity(5).blend(Trail.Blend.ADDITIVE)
                .spin(90).track(Primitive.Param.SIZE, "star").weightPhase("converge").build());

        List<Light> lights = new ArrayList<>();
        lights.add(Light.point(Point.center(0, 12, 0)).color(SOLAR).intensity(6).radius(128).track(Light.Param.WEIGHT, "flash").build());
        lights.add(Light.point(star).color(SOLAR).intensity(5).radius(96).track(Light.Param.WEIGHT, "bend").build());
        lights.add(Light.point(Point.center(0, 3, 0)).color(PLASMA).intensity(5).radius(72).flicker(.2f, 5)
            .track(Light.Param.WEIGHT, "heat").build());
        for (int k = 0; k < 6; k++)
            lights.add(Light.point(Point.center(ringX(k), 4, ringZ(k))).color(CRIMSON).intensity(4).radius(36)
                .weightPhase("l" + k).build());
        Effects.lights(CATACLYSM, lights.toArray(Light[]::new));

        // The closed sky of the omen.
        Effects.backdrop(CATACLYSM, Backdrop.gradient(VOID, BLOOD, VOID).weightPhase("sky").build());
        Effects.atmosphere(CATACLYSM, Atmosphere.builder().sky(VOID, 0xff220006, .9f).fog(0xff2a0410, .1f, 30, 420)
            .ambient(CRIMSON, .2f).exposure(.75f).weightPhase("sky").build());

        Effects.decals(CATACLYSM,
            Decal.ground(Point.center(), 64).pattern(Decal.Pattern.RUNES).blend(Decal.Blend.ADDITIVE).color(CRIMSON).alpha(.9f)
                .glow(BONE, 3).reveal(Decal.Reveal.ANGULAR, 3).track(Decal.Param.REVEAL, "seal").weightPhase("omen").build(),
            Decal.ground(Point.center(), 46).pattern(Decal.Pattern.RING).blend(Decal.Blend.ADDITIVE).color(BONE).alpha(.7f)
                .glow(CRIMSON, 2).reveal(Decal.Reveal.RADIAL, 2).track(Decal.Param.REVEAL, "seal").weightPhase("omen").build(),
            Decal.ground(Point.center(), 64).pattern(Decal.Pattern.CRACKS).blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.95f)
                .glow(PLASMA, 3).reveal(Decal.Reveal.RADIAL, 2.5f).cooling(LENGTH - LAND, MAGMA).startAt("land").fade(1, 80)
                .persist(600).build());

        Effects.distortions(CATACLYSM,
            Distortion.builder(Distortion.Mode.VORTEX, ScreenRegion.sphere(star, 14, .5f)).strength(.6f)
                .weightPhase("converge").chromatic(.4f).build(),
            Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(ground, 1, .08f)).strength(1)
                .track(Distortion.Param.RADIUS, "front").weightPhase("front").frequency(1.4f).speed(.8f).chromatic(.7f).build(),
            Distortion.builder(Distortion.Mode.HEAT, ScreenRegion.segment(ground, Point.center(0, 60, 0), 20, .7f))
                .strength(.5f).weightPhase("after").frequency(3).noise(.5f).build());

        // Impact frames: two one-tick frames per lance of the rain, then the strobe of the landing.
        List<ImpactFrame> frames = new ArrayList<>();
        for (int s : STRIKES) {
            frames.add(ImpactFrame.builder().palette(INK, CRIMSON, BONE).threshold(.5f, .02f).posterize(3).contour(1).streaks(.8f)
                .timing(s, 1).build());
            frames.add(ImpactFrame.builder().palette(INK, BONE).threshold(.45f, .01f).contour(.6f).invert(1).timing(s + 1, 1).build());
        }
        ImpactFrame.Builder[] strobe = {
            ImpactFrame.builder().palette(INK, SOLAR, WHITE).threshold(.5f, .02f).posterize(3).contour(1).streaks(1),
            ImpactFrame.builder().palette(INK, WHITE).threshold(.45f, .01f).contour(.6f).invert(1),
            ImpactFrame.builder().palette(0xff090f25, PLASMA, SOLAR, WHITE).threshold(.48f, .05f).halftone(.8f).paletteMix(.8f),
            ImpactFrame.builder().palette(INK, CRIMSON, WHITE).threshold(.52f, .02f).contour(.9f).streaks(.6f).exposure(.5f)
        };
        // Twelve frames over ten ticks, each lasting two: two styles always overlap, so the client layers them.
        for (int i = 0; i < 12; i++) {
            int tick = LAND + (i * 10) / 12;
            frames.add(strobe[i % strobe.length].timing(tick, 2).build());
        }
        Effects.impactFrames(CATACLYSM, frames.toArray(ImpactFrame[]::new));
        Effects.hitStop(CATACLYSM, HitStop.at(LAND + 12, 10).fps(8).desaturate(.8f).range(900).build());
        Effects.filmPanels(CATACLYSM, FilmPanels.capture(STRIKES[0] + 3, STRIKES[2] + 3, STRIKES[4] + 3)
            .show(CONVERGE + 10, 60).shatter(14).slant(.09f).build());

        Effects.titleCards(CATACLYSM,
            card(10, 60, "omen"), card(RAIN + 2, 50, "rain"), card(CONVERGE + 72, 26, "converge"),
            TitleCard.at(LAND + 40, 120).text("vfxsample.cataclysm.title").subtitle("vfxsample.cataclysm.subtitle")
                .color(WHITE).accent(PLASMA).scale(6).tracking(.5f).veil(.6f).bars(.12f).reveal(.6f).range(1000).build());

        List<ParticleEmitter> emitters = new ArrayList<>();
        // Sparks from each lance of the rain, at its own foot.
        for (int k = 0; k < 6; k++) {
            emitters.add(ParticleEmitter.at(Point.center(ringX(k), 1, ringZ(k))).hemisphere(3).burstAt("s" + k, 500)
                .speed(12, 32).gravity(22).drag(.3f).lifetime(20, 50).size(.08f, .15f)
                .colors(WHITE, k % 2 == 0 ? CRIMSON : VIOLET, BONE).blend(Trail.Blend.ADDITIVE).intensity(4).texture(SPARK)
                .facing(Facing.VELOCITY).stretch(.05f).collide(Collision.BOUNCE, .3f, 2).maxParticles(500).build());
        }
        // Dust walls thrown up as the shock front passes four rings.
        for (int w = 0; w < WALLS.length; w++) {
            float r = WALLS[w];
            emitters.add(ParticleEmitter.at(ground).ring(r, 8).burstAt("wall" + w, Math.round(300 + r * 3)).radial(2)
                .speed(3, 9).spread(20).acceleration(0, 2.4f, 0).drag(.5f).turbulence(1.5f, .2f).lifetime(90, 180)
                .size(5, 12).sizeOverLife(Trail.Curve.smooth(.5f, 2.5f)).alphaOverLife(Trail.Curve.smoothPoints(0, .6f, .5f, 0))
                .colors(0xffcfc2b0, 0xffa89a88, 0xffe8dccb).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0)
                .rotation(0, 360).spin(-6, 6).lit().maxParticles(Math.round(300 + r * 3)).build());
        }
        // The landing: sparks, ejecta, a column of smoke, then embers and ash for the rest.
        emitters.add(ParticleEmitter.at(ground).hemisphere(10).burstAt("land", 2000).speed(18, 60).gravity(26).drag(.25f)
            .lifetime(30, 80).size(.1f, .2f).colors(WHITE, SOLAR, PLASMA).blend(Trail.Blend.ADDITIVE).intensity(5)
            .texture(SPARK).facing(Facing.VELOCITY).stretch(.06f).collide(Collision.BOUNCE, .3f, 2).maxParticles(2000).build());
        emitters.add(ParticleEmitter.at(ground).hemisphere(12).burstAt("land", 900).speed(14, 40).gravity(28).drag(.15f)
            .lifetime(50, 110).size(.6f, 1.4f).colors(SOOT, 0xff4a3a30, ASH).texture(SMOKE)
            .sheet(4, 2, 8, ParticleEmitter.Animation.RANDOM, 0).rotation(0, 360).spin(-180, 180).lit()
            .collide(Collision.SETTLE, 0, 1).maxParticles(900).build());
        emitters.add(ParticleEmitter.at(ground).disc(30).startAt("land").rate(120).speed(2, 6).spread(15)
            .acceleration(0, 3, 0).drag(.4f).turbulence(1.2f, .3f).lifetime(140, 260).size(6, 14)
            .sizeOverLife(Trail.Curve.smooth(.6f, 2.6f)).alphaOverLife(Trail.Curve.smoothPoints(0, .7f, .5f, 0))
            .colors(0xff3a3030, 0xff5a4a44, 0xff2a2424).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0)
            .rotation(0, 360).spin(-6, 6).lit().emitPhase("after").maxParticles(1600).build());
        emitters.add(ParticleEmitter.at(ground).disc(60).startAt("land").rate(140).speed(.8f, 3).spread(30)
            .acceleration(0, 1.2f, 0).drag(.4f).turbulence(1.4f, .5f).lifetime(60, 140).size(.08f, .16f)
            .colors(0xffffd0a0, PLASMA, SOLAR).texture(EMBERS).sheet(4, 1, 4, ParticleEmitter.Animation.RANDOM, 0)
            .pixelated().blend(Trail.Blend.ADDITIVE).intensity(3).track(ParticleEmitter.Param.RATE, "heat")
            .maxParticles(1600).build());
        Effects.particles(CATACLYSM, emitters.toArray(ParticleEmitter[]::new));

        // The shock front: a hot ring on the ground and a raised echo of it.
        Effects.trails(CATACLYSM,
            Trail.path(ground, (s, t, out) -> {
                double a = s * Math.TAU, radius = t.value("front");
                out[0] = Math.cos(a) * radius; out[1] = .5; out[2] = Math.sin(a) * radius;
            }).width(4).segments(128).gradient(WHITE, SOLAR, PLASMA).blend(Trail.Blend.ADDITIVE).intensity(6)
                .softness(.6f).weightPhase("front").build(),
            Trail.path(ground, (s, t, out) -> {
                double a = s * Math.TAU, radius = t.value("front") * .97;
                out[0] = Math.cos(a) * radius; out[1] = 18; out[2] = Math.sin(a) * radius;
            }).width(9).segments(128).color(0xffffd9a0).blend(Trail.Blend.ADDITIVE).intensity(1.4f)
                .softness(1).weightPhase("front").build());
    }

    private static TitleCard card(int tick, int duration, String chapter) {
        return TitleCard.at(tick, duration).text("vfxsample.cataclysm." + chapter).face(TitleCard.Face.LABEL)
            .place(TitleCard.Place.LOWER_THIRD).color(BONE).accent(CRIMSON).scale(3).tracking(.6f).veil(.3f).reveal(.4f)
            .range(1000).build();
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("cataclysm").executes(ctx -> start(ctx.getSource()));
    }

    private static int start(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Vec3 look = player.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0, look.z).normalize();
        Vec3 target = player.position().add(forward.scale(100));
        int y = player.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            (int) Math.floor(target.x), (int) Math.floor(target.z));
        var handle = Effects.start(CATACLYSM, player.serverLevel(),
            Placement.at(new Vec3(target.x, y, target.z), player.getYRot(), 0).withCaster(player));
        if (handle.isEmpty()) return 0;
        source.sendSuccess(() -> Component.translatable("vfxsample.cataclysm.started"), false);
        return 1;
    }

    /** Client side: the shake and flash of each lance, the pull of the star, and the full blow of the landing. */
    public static final class Client {
        private Client() {}

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(CATACLYSM, post -> {
                float near = (float) Math.max(.15, Math.min(1, 1 - post.distance() / 900));
                var tl = post.timeline();
                double age = post.age();
                post.vignette(0xff1a0006, .45f * tl.weight("omen") * near);
                for (int s : STRIKES) {
                    double t = (age - s) / 20.0;
                    if (t < 0 || t > 1.5) continue;
                    post.flash(BONE, (float) Math.exp(-t * 14) * .3f * near);
                    post.shake(StarfallLab.Client.window(t, 0, .03, .2, .8) * .45f * near);
                    post.aberration(StarfallLab.Client.window(t, 0, .03, .2, .9) * .5f * near);
                }
                float pull = tl.weight("converge");
                if (pull > 0) post.zoomBlur(.25f * pull * near);
                double t = (age - LAND) / 20.0;
                if (t < 0) return;
                // The landing: a white frame that fades in about a fifth of a second, then the long shake.
                post.flash(WHITE, (t < .05 ? 1 : (float) Math.exp(-(t - .05) * 10)) * .9f * near);
                post.zoomBlur(StarfallLab.Client.window(t, 0, .03, .5, 1.8) * .7f * near);
                post.shake(StarfallLab.Client.window(t, 0, .05, 1.2, 4.5) * near);
                post.aberration(StarfallLab.Client.window(t, 0, .05, .8, 3.5) * near);
                post.bloom(StarfallLab.Client.window(t, 0, .2, 1.5, 3.5) * .5f * near);
                post.desaturate(StarfallLab.Client.window(t, .6, 2, 8, 14) * .3f * near);
                post.grain(StarfallLab.Client.window(t, 0, .1, 3, 6) * .35f * near);
            });
        }
    }
}
