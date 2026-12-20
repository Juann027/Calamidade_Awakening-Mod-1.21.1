package example.vfxsample.starfall;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.calamidade_awakening.api.v1.*;
import dev.calamidade_awakening.api.v1.ParticleEmitter.Facing;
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
 * Orbital Lance (vfx-sample 0.22.x): the Railgun-class hero, a strike from orbit. A targeting ring is traced on the
 * ground while a thin locking ray flickers down from 400 blocks up and the sky turns cold; then a lance of white light
 * as wide as a house hits, the ground is bored out in a radius-48 shaft 100 blocks deep (a shape reaches at most 128 blocks from its centre),
 * descending behind a molten
 * front, a cold shock ring runs out, debris rises along the shaft walls and a title card names it. The shaft is about
 * 940,000 planned blocks with the 30 blocks cleared above it: raise {@code terrainMaxVolume} to 1,200,000 or more to see it carved (the rest plays anyway).
 */
public final class OrbitalLance {
    private OrbitalLance() {}

    static final int STRIKE = 100, LENGTH = 380;
    static final ResourceLocation LANCE = id("orbital_lance");
    static final int COLD = 0xffaee8ff, BLUE = 0xff3d7cff, VIOLET = 0xff7a5cff;

    public static void register() {
        Effects.register(LANCE, new Effects.Definition(LENGTH, 320, COLD, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1024).withPriority(Effects.Priority.HERO));
        Effects.timeline(LANCE, Timeline.builder(LENGTH)
            .phase("lock", 0, STRIKE, 20, 1)
            .phase("strike", STRIKE, STRIKE + 70, 1, 30)
            .phase("front", STRIKE, STRIKE + 40, 1, 10)
            .phase("after", STRIKE, LENGTH, 6, 120)
            .track("ring", keyframe(0, 0), keyframe(70, 1, Timeline.Easing.EASE_IN_OUT))
            .track("lance", keyframe(STRIKE - 1, 0), keyframe(STRIKE + 3, 1, Timeline.Easing.EASE_OUT))
            .track("front", keyframe(STRIKE, 1), keyframe(STRIKE + 40, 260, Timeline.Easing.EASE_OUT))
            .track("flash", keyframe(STRIKE - 1, 0), keyframe(STRIKE, 1), keyframe(STRIKE + 40, 0, Timeline.Easing.EASE_OUT))
            .track("heat", keyframe(STRIKE, 1), keyframe(LENGTH, .1f, Timeline.Easing.EASE_OUT))
            .marker("strike", STRIKE)
            .build());

        // The shaft: a radius-48 cylinder 100 deep, opened from the top down behind a molten front.
        Effects.terrain(LANCE, TerrainEdit.carve(TerrainShape.cylinder(48, 100).offset(0, -49, 0)
                // The column of air above the shaft too, so trees and hills over it go with the strike.
                .union(TerrainShape.cylinder(48, 30).offset(0, 16, 0)).rough(1.5f, 6))
            .commitAt("strike").burn(TerrainPalette.burnt(), 2).glow(0xffffe0b0).cracks(1).smoke(.6f).cooling(LENGTH)
            .progressive(TerrainProgression.descent().over(40, Timeline.Easing.EASE_IN).front(4, COLD, 2).build())
            .build());

        Point ground = Point.center(0, 1, 0);
        Beam lock = Beam.builder(Point.center(0, 400, 0), ground).width(.25f, 2).color(WHITE, BLUE).pulses(6, 3, 10)
            .weightPhase("lock").emission(Emission.builder().core(WHITE, 3).halo(BLUE, VIOLET, 1.2f, .8f).build()).build();
        Beam lance = Beam.builder(Point.center(0, 420, 0), Point.center(0, -40, 0)).width(16, 64).color(WHITE, COLD)
            .track(Beam.Param.REVEAL, "lance").weightPhase("strike").pulses(4, 6, 24)
            .emission(Emission.builder().core(WHITE, 8).halo(COLD, BLUE, 2, 1.4f).body(.4f).whiteHot(.9f)
                .gradient(WHITE, COLD, BLUE).build()).build();
        Effects.beams(LANCE, lock, lance);
        Effects.lights(LANCE,
            Light.along(lance).color(COLD).intensity(8).radius(128).build(),
            Light.point(Point.center(0, 8, 0)).color(WHITE).intensity(8).radius(128).track(Light.Param.WEIGHT, "flash").build(),
            Light.point(Point.center(0, -20, 0)).color(0xffff9a40).intensity(5).radius(64).flicker(.2f, 5)
                .track(Light.Param.WEIGHT, "heat").build());
        Effects.distortions(LANCE,
            Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(ground, 1, .1f)).strength(1)
                .track(Distortion.Param.RADIUS, "front").weightPhase("front").frequency(1).speed(.6f).chromatic(1).build(),
            Distortion.builder(Distortion.Mode.HEAT, ScreenRegion.segment(Point.center(0, -30, 0), Point.center(0, 200, 0), 40, .6f))
                .strength(.7f).frequency(4).noise(.6f).weightPhase("strike").build());
        Effects.impactFrames(LANCE,
            ImpactFrame.builder().palette(0xff00030f, COLD, WHITE).threshold(.5f, .02f).posterize(3).contour(1).streaks(1)
                .contrast(1).timing(STRIKE, 1).build(),
            ImpactFrame.builder().palette(0xff00030f, COLD, WHITE).threshold(.5f, .02f).posterize(3).contour(1).invert(1)
                .timing(STRIKE + 1, 1).build(),
            ImpactFrame.builder().palette(0xff02020c, BLUE, COLD, WHITE).threshold(.45f, .04f).halftone(.7f).streaks(.9f)
                .timing(STRIKE + 2, 1).build(),
            ImpactFrame.builder().palette(0xff00030f, COLD, WHITE).threshold(.5f, .02f).posterize(3).contour(1).invert(1)
                .timing(STRIKE + 3, 2).build());
        Effects.hitStop(LANCE, HitStop.at(STRIKE + 5, 8).fps(10).desaturate(.9f).range(700).build());
        Effects.titleCards(LANCE, TitleCard.at(STRIKE + 30, 110).text("vfxsample.lance.title").subtitle("vfxsample.lance.subtitle")
            .face(TitleCard.Face.DISPLAY).place(TitleCard.Place.LOWER_THIRD).color(WHITE).accent(COLD).scale(5)
            .tracking(.6f).veil(.55f).bars(.12f).reveal(.7f).range(700).build());
        Effects.atmosphere(LANCE, Atmosphere.builder().sky(0xff020618, 0xff1c2a5a, .8f).fog(0xff101a38, .12f, 30, 500)
            .ambient(BLUE, .25f).exposure(.75f).weightPhase("lock").build());
        Effects.decals(LANCE,
            Decal.ground(Point.center(), 52).pattern(Decal.Pattern.RING).blend(Decal.Blend.ADDITIVE).color(COLD).alpha(.9f)
                .glow(BLUE, 3).reveal(Decal.Reveal.ANGULAR, 3).track(Decal.Param.REVEAL, "ring").weightPhase("lock").build(),
            Decal.ground(Point.center(), 64).pattern(Decal.Pattern.RUNES).blend(Decal.Blend.ADDITIVE).color(BLUE).alpha(.6f)
                .glow(COLD, 2).reveal(Decal.Reveal.RADIAL, 2).track(Decal.Param.REVEAL, "ring").weightPhase("lock").build(),
            Decal.ground(Point.center(), 64).pattern(Decal.Pattern.CRACKS).blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.95f)
                .glow(0xffff8a30, 3).cooling(LENGTH - STRIKE, MAGMA).startAt("strike").fade(1, 80).persist(600).build());
        Effects.particles(LANCE,
            ParticleEmitter.at(ground).ring(50, 4).burstAt("strike", 1200).radial(30).speed(4, 14).spread(25)
                .gravity(14).drag(.4f).lifetime(40, 90).size(.5f, 1.2f).colors(SOOT, 0xff4a3a30, ASH).texture(SMOKE)
                .sheet(4, 2, 8, ParticleEmitter.Animation.RANDOM, 0).rotation(0, 360).spin(-90, 90).lit().maxParticles(1200).build(),
            ParticleEmitter.at(ground).ring(50, 6).burstAt("strike", 700).radial(40).speed(.5f, 2).spread(20)
                .acceleration(0, 1.5f, 0).drag(.5f).turbulence(1.5f, .15f).lifetime(160, 300).size(4, 9)
                .sizeOverLife(Trail.Curve.smooth(.6f, 2.2f)).alphaOverLife(Trail.Curve.smoothPoints(0, .7f, .5f, 0))
                .colors(0xffc8d4e8, 0xff9aa6bc, 0xffe8eef8).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0)
                .rotation(0, 360).spin(-6, 6).lit().maxParticles(700).build(),
            ParticleEmitter.along(lance).rate(600).radial(8).lifetime(15, 30).size(.12f, .25f).colors(WHITE, COLD, BLUE)
                .blend(Trail.Blend.ADDITIVE).intensity(4).facing(Facing.VELOCITY).stretch(.04f).texture(SPARK)
                .emitPhase("strike").maxParticles(1500).build(),
            ParticleEmitter.along(lock).rate(200).radial(.6f).lifetime(10, 20).size(.05f, .1f).colors(WHITE, BLUE)
                .blend(Trail.Blend.ADDITIVE).intensity(3).emitPhase("lock").maxParticles(512).build(),
            ParticleEmitter.at(Point.center(0, -10, 0)).disc(40).startAt("strike").rate(60).speed(5, 11).spread(10)
                .acceleration(0, 3, 0).drag(.3f).turbulence(1, .3f).lifetime(120, 220).size(3, 6)
                .sizeOverLife(Trail.Curve.smooth(.5f, 3)).alphaOverLife(Trail.Curve.smoothPoints(0, .55f, .35f, 0))
                .colors(0xffe8eef8, 0xffb8c0d0, 0xff707888).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0)
                .rotation(0, 360).spin(-6, 6).lit().emitPhase("after").maxParticles(1200).build());
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("lance").executes(ctx -> start(ctx.getSource()));
    }

    private static int start(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Vec3 look = player.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0, look.z).normalize();
        Vec3 target = player.position().add(forward.scale(110));
        int y = player.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            (int) Math.floor(target.x), (int) Math.floor(target.z));
        var handle = Effects.start(LANCE, player.serverLevel(), Placement.at(new Vec3(target.x, y, target.z), player.getYRot(), 0)
            .withCaster(player));
        if (handle.isEmpty()) return 0;
        source.sendSuccess(() -> Component.translatable("vfxsample.lance.started"), false);
        return 1;
    }

    /** Client side: the cold lock-on vignette, then the strike's flash, blur, shake and fade, scaled by distance. */
    public static final class Client {
        private Client() {}

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(LANCE, post -> {
                float near = (float) Math.max(.15, Math.min(1, 1 - post.distance() / 800));
                double t = (post.age() - STRIKE) / 20.0;
                var tl = post.timeline();
                if (t < 0) {
                    float lock = tl.weight("lock");
                    post.vignette(0xff04103a, .4f * lock);
                    post.desaturate(.3f * lock);
                    post.aberration(.15f * lock * lock);
                    return;
                }
                float flash = t < .05 ? 1 : (float) Math.exp(-(t - .05) * 10);
                post.flash(0xffeaf6ff, .9f * flash * near);
                post.zoomBlur(StarfallLab.Client.window(t, 0, .03, .5, 1.8) * .7f * near);
                post.shake(StarfallLab.Client.window(t, 0, .05, 1.5, 4) * near);
                post.aberration(StarfallLab.Client.window(t, 0, .05, 1, 3.5) * near);
                post.bloom(StarfallLab.Client.window(t, 0, .2, 1.5, 3.5) * .5f * near);
                post.vignette(0xff04103a, StarfallLab.Client.window(t, 0, .2, 3, 6) * .5f * near);
                post.grain(StarfallLab.Client.window(t, 0, .1, 2, 4) * .3f * near);
            });
        }
    }
}
