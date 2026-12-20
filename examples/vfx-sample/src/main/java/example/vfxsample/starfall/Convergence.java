package example.vfxsample.starfall;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.calamidade_awakening.api.v1.*;
import dev.calamidade_awakening.api.v1.ParticleEmitter.Facing;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import static dev.calamidade_awakening.api.v1.Timeline.keyframe;
import static example.vfxsample.starfall.StarfallLab.*;

/**
 * Convergence (vfx-sample 0.22.x): three strikes from three skies land on one point, a beat apart, in the manner of the
 * Shooting Star family's convergence finales. A rune circle is traced while the sky turns violet; each strike is a
 * slanted lance with its own one-tick impact frame and flash; the third opens the crater. Then the world holds, and
 * the three moments come back as slanted comic panels ({@link FilmPanels}), hold, and shatter into a title card.
 * The crater (radius 28, clearing 18 blocks over it) stays under the default terrainMaxVolume.
 */
public final class Convergence {
    private Convergence() {}

    static final int S1 = 60, S2 = 72, S3 = 84, SHOW = 96, PANELS = 56, TITLE = SHOW + PANELS, LENGTH = 320;
    static final ResourceLocation CONVERGENCE = id("convergence");
    static final int ROSE = 0xffff5a8c, CYAN = 0xff5ae0ff, VIOLET2 = 0xffa070ff, NIGHT_V = 0xff12082a;

    public static void register() {
        Effects.register(CONVERGENCE, new Effects.Definition(LENGTH, 256, VIOLET2, Effects.Shape.NONE, Effects.Material.NONE,
            null, null).withRange(1024).withPriority(Effects.Priority.HERO));
        Timeline.Builder tl = Timeline.builder(LENGTH)
            .phase("omen", 0, SHOW, 25, 10)
            .phase("s1", S1 - 6, S1 + 26, 6, 18)
            .phase("s2", S2 - 6, S2 + 26, 6, 18)
            .phase("s3", S3 - 6, S3 + 40, 6, 30)
            .phase("front", S3, S3 + 30, 1, 10)
            .phase("after", S3, LENGTH, 6, 120)
            .track("telegraph", keyframe(0, 0), keyframe(S1 - 4, 1, Timeline.Easing.EASE_IN_OUT))
            .track("r1", keyframe(S1 - 6, 0), keyframe(S1, 1, Timeline.Easing.EASE_IN))
            .track("r2", keyframe(S2 - 6, 0), keyframe(S2, 1, Timeline.Easing.EASE_IN))
            .track("r3", keyframe(S3 - 6, 0), keyframe(S3, 1, Timeline.Easing.EASE_IN))
            .track("front", keyframe(S3, 1), keyframe(S3 + 30, 180, Timeline.Easing.EASE_OUT))
            .track("flash", keyframe(S1 - 1, 0), keyframe(S1, .6f), keyframe(S1 + 8, .1f), keyframe(S2, .7f),
                keyframe(S2 + 8, .1f), keyframe(S3, .6f), keyframe(S3 + 12, 0, Timeline.Easing.EASE_OUT))
            .track("heat", keyframe(S3, 1), keyframe(LENGTH, .1f, Timeline.Easing.EASE_OUT))
            .marker("s1", S1).marker("s2", S2).marker("s3", S3);
        Effects.timeline(CONVERGENCE, tl.build());

        // The crater of the third strike: small enough for the default volume limit, and it clears what stands over it.
        Effects.terrain(CONVERGENCE, TerrainEdit.carve(TerrainShape.crater(28, 14).profile(2).clearance(18).rough(1.6f, 4))
            .commitAt("s3").burn(TerrainPalette.burnt(), 2).glow(ROSE).cracks(1).smoke(.8f).cooling(LENGTH)
            .progressive(TerrainProgression.radial().over(14, Timeline.Easing.EASE_OUT).front(4, VIOLET2, 2).build())
            .build());

        // Three slanted lances from three skies, each a different colour, all landing on the centre.
        Point ground = Point.center(0, 1, 0);
        Beam b1 = strike(Point.center(-150, 230, 40), ground, ROSE, "r1", "s1");
        Beam b2 = strike(Point.center(140, 240, 70), ground, CYAN, "r2", "s2");
        Beam b3 = strike(Point.center(10, 260, -160), ground, WHITE, "r3", "s3");
        Effects.beams(CONVERGENCE, b1, b2, b3);
        Effects.lights(CONVERGENCE,
            Light.point(Point.center(0, 10, 0)).color(WHITE).intensity(5).radius(96).track(Light.Param.WEIGHT, "flash").build(),
            Light.along(b3).color(VIOLET2).intensity(3).radius(64).build(),
            Light.point(Point.center(0, 2, 0)).color(ROSE).intensity(5).radius(48).flicker(.2f, 5)
                .track(Light.Param.WEIGHT, "heat").build());
        Effects.distortions(CONVERGENCE,
            Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(ground, 1, .12f)).strength(1)
                .track(Distortion.Param.RADIUS, "front").weightPhase("front").frequency(1).speed(.6f).chromatic(1).build());
        // One cut per strike, then the strobe of the last.
        Effects.impactFrames(CONVERGENCE,
            ImpactFrame.builder().palette(0xff100008, ROSE, WHITE).threshold(.5f, .02f).posterize(3).contour(1).streaks(1)
                .timing(S1, 1).build(),
            ImpactFrame.builder().palette(0xff00080c, CYAN, WHITE).threshold(.5f, .02f).posterize(3).contour(1).invert(1)
                .timing(S2, 1).build(),
            ImpactFrame.builder().palette(INK, VIOLET2, WHITE).threshold(.5f, .02f).posterize(3).contour(1).streaks(1)
                .contrast(1).timing(S3, 1).build(),
            ImpactFrame.builder().palette(INK, WHITE).threshold(.45f, .01f).contour(.6f).invert(1).timing(S3 + 1, 1).build(),
            ImpactFrame.builder().palette(INK, VIOLET2, ROSE, WHITE).threshold(.45f, .04f).halftone(.7f).streaks(.9f)
                .timing(S3 + 2, 2).build());
        Effects.hitStop(CONVERGENCE, HitStop.at(S3 + 5, 8).fps(10).desaturate(.85f).range(600).build());
        // The three moments, kept three ticks after each hit (past the flash, lances still up), come back as comic panels and shatter into the title.
        Effects.filmPanels(CONVERGENCE, FilmPanels.capture(S1 + 3, S2 + 3, S3 + 3).show(SHOW, PANELS).shatter(14)
            .slant(.09f).gap(.01f).border(0xff000000, 0xffffffff).range(600).build());
        Effects.titleCards(CONVERGENCE, TitleCard.at(TITLE - 4, 110).text("vfxsample.convergence.title")
            .subtitle("vfxsample.convergence.subtitle").color(WHITE).accent(VIOLET2).scale(5).tracking(.5f).veil(.6f)
            .bars(.11f).reveal(.6f).range(600).build());
        Effects.atmosphere(CONVERGENCE, Atmosphere.builder().sky(NIGHT_V, 0xff3a1c5a, .8f).fog(0xff1c0f30, .12f, 30, 420)
            .ambient(VIOLET2, .25f).exposure(.8f).weightPhase("omen").build());
        Effects.decals(CONVERGENCE,
            Decal.ground(Point.center(), 44).pattern(Decal.Pattern.RUNES).blend(Decal.Blend.ADDITIVE).color(VIOLET2).alpha(.8f)
                .glow(ROSE, 3).reveal(Decal.Reveal.ANGULAR, 3).track(Decal.Param.REVEAL, "telegraph").weightPhase("omen").build(),
            Decal.ground(Point.center(), 30).pattern(Decal.Pattern.RING).blend(Decal.Blend.ADDITIVE).color(CYAN).alpha(.8f)
                .glow(CYAN, 2).reveal(Decal.Reveal.RADIAL, 2).track(Decal.Param.REVEAL, "telegraph").weightPhase("omen").build(),
            Decal.ground(Point.center(), 52).pattern(Decal.Pattern.CRACKS).blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.95f)
                .glow(ROSE, 3).cooling(LENGTH - S3, MAGMA).startAt("s3").fade(1, 80).persist(600).build());
        Effects.particles(CONVERGENCE,
            burst("s1", ROSE), burst("s2", CYAN), burst("s3", WHITE),
            ParticleEmitter.at(ground).ring(26, 5).burstAt("s3", 600).radial(30).speed(.5f, 2.5f).spread(25)
                .acceleration(0, 1.6f, 0).drag(.6f).turbulence(1.4f, .2f).lifetime(140, 260).size(3.5f, 8)
                .sizeOverLife(Trail.Curve.smooth(.6f, 2.2f)).alphaOverLife(Trail.Curve.smoothPoints(0, .7f, .5f, 0))
                .colors(0xffd8c8e8, 0xffa898bc, 0xffeee8f8).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0)
                .rotation(0, 360).spin(-6, 6).lit().maxParticles(600).build(),
            ParticleEmitter.at(ground).hemisphere(8).burstAt("s3", 500).speed(10, 30).gravity(26).drag(.2f).lifetime(50, 100)
                .size(.5f, 1.2f).colors(SOOT, 0xff4a3a30, ASH).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.RANDOM, 0)
                .rotation(0, 360).spin(-180, 180).lit().collide(ParticleEmitter.Collision.SETTLE, 0, 1).maxParticles(500).build(),
            ParticleEmitter.at(Point.center(0, 0, 0)).disc(22).startAt("s3").rate(50).speed(.8f, 3).spread(30)
                .acceleration(0, 1.2f, 0).drag(.4f).turbulence(1.4f, .5f).lifetime(60, 140).size(.08f, .14f)
                .colors(0xffffd0f0, ROSE, VIOLET2).texture(EMBERS).sheet(4, 1, 4, ParticleEmitter.Animation.RANDOM, 0)
                .pixelated().blend(Trail.Blend.ADDITIVE).intensity(3).track(ParticleEmitter.Param.RATE, "heat")
                .maxParticles(800).build());
    }

    /** A slanted lance from {@code from} to the ground, revealed by {@code reveal} during {@code phase}. */
    private static Beam strike(Point from, Point to, int color, String reveal, String phase) {
        return Beam.builder(from, to).width(6, 28).color(WHITE, color).track(Beam.Param.REVEAL, reveal).weightPhase(phase)
            .pulses(3, 4, 14).emission(Emission.builder().core(WHITE, 7).halo(color, VIOLET2, 1.8f, 1.2f).body(.4f)
                .whiteHot(.8f).gradient(WHITE, color, VIOLET2).build()).build();
    }

    /** Sparks thrown out by one strike. */
    private static ParticleEmitter burst(String marker, int color) {
        return ParticleEmitter.at(Point.center(0, 1, 0)).hemisphere(4).burstAt(marker, 900).speed(14, 40).gravity(22)
            .drag(.4f).lifetime(25, 60).size(.08f, .16f).colors(WHITE, color, VIOLET2).blend(Trail.Blend.ADDITIVE)
            .intensity(4).texture(SPARK).facing(Facing.VELOCITY).stretch(.05f)
            .collide(ParticleEmitter.Collision.BOUNCE, .3f, 2).maxParticles(900).build();
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("convergence").executes(ctx -> start(ctx.getSource()));
    }

    private static int start(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Vec3 look = player.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0, look.z).normalize();
        Vec3 target = player.position().add(forward.scale(70));
        int y = player.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            (int) Math.floor(target.x), (int) Math.floor(target.z));
        var handle = Effects.start(CONVERGENCE, player.serverLevel(),
            Placement.at(new Vec3(target.x, y, target.z), player.getYRot(), 0).withCaster(player));
        if (handle.isEmpty()) return 0;
        source.sendSuccess(() -> Component.translatable("vfxsample.convergence.started"), false);
        return 1;
    }

    /** Client side: a small flash and shake per strike, the full blow on the third, scaled by distance. */
    public static final class Client {
        private Client() {}

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(CONVERGENCE, post -> {
                float near = (float) Math.max(.15, Math.min(1, 1 - post.distance() / 700));
                var tl = post.timeline();
                post.vignette(0xff12082a, .35f * tl.weight("omen"));
                double age = post.age();
                for (int s : new int[]{S1, S2}) {
                    double t = (age - s) / 20.0;
                    if (t < 0 || t > 1.5) continue;
                    post.flash(WHITE, (float) Math.exp(-t * 12) * .35f * near);
                    post.shake(StarfallLab.Client.window(t, 0, .03, .2, .8) * .5f * near);
                    post.aberration(StarfallLab.Client.window(t, 0, .03, .2, .9) * .6f * near);
                }
                double t = (age - S3) / 20.0;
                if (t < 0) return;
                post.flash(WHITE, (t < .05 ? 1 : (float) Math.exp(-(t - .05) * 14)) * .5f * near);
                post.zoomBlur(StarfallLab.Client.window(t, 0, .03, .35, 1.2) * .6f * near);
                post.shake(StarfallLab.Client.window(t, 0, .05, .6, 2.5) * .9f * near);
                post.aberration(StarfallLab.Client.window(t, 0, .05, .5, 2.5) * near);
                post.bloom(StarfallLab.Client.window(t, 0, .2, 1, 2.5) * .35f * near);
            });
        }
    }
}
