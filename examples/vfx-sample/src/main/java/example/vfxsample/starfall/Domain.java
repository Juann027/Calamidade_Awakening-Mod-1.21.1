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
 * Domain (vfx-sample 0.22.x): the caster closes the sky. A seal of runes opens under their feet and a pillar of light
 * rises; then a dome of crimson light lines snaps out to 80 blocks, and the moment it closes the world stutters through
 * six one-tick impact frames (ink and negative in turn) and holds in a hit-stop. Inside, the sky is a black-to-crimson
 * backdrop, embers rise and ash falls from the dome, a title card names the technique, and at the end the dome folds
 * back into the caster with a last flash. Placed on the caster, so whoever stands inside sees the whole dome from within.
 */
public final class Domain {
    private Domain() {}

    static final int SEAL = 30, CLOSE = 58, TITLE = 80, FOLD = 300, LENGTH = 340;
    static final float DOME = 80;
    static final ResourceLocation DOMAIN = id("domain");
    static final int CRIMSON = 0xffe0103a, BLOOD = 0xff3a0008, VOID = 0xff050008, BONE = 0xfff4e8e0;

    public static void register() {
        Effects.register(DOMAIN, new Effects.Definition(LENGTH, 140, CRIMSON, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(600).withPriority(Effects.Priority.HERO));
        Effects.timeline(DOMAIN, Timeline.builder(LENGTH)
            .phase("seal", 0, CLOSE + 4, 12, 4)
            .phase("expand", SEAL, CLOSE + 6, 1, 4)
            .phase("domain", CLOSE - 2, FOLD + 24, 2, 20)
            .phase("fold", FOLD, LENGTH, 2, 30)
            .track("seal", keyframe(0, 0), keyframe(SEAL - 4, 1, Timeline.Easing.EASE_IN_OUT))
            .track("pillar", keyframe(6, 0), keyframe(SEAL, 1, Timeline.Easing.EASE_OUT))
            .track("dome", keyframe(SEAL, 2), keyframe(CLOSE, DOME, Timeline.Easing.EASE_OUT), keyframe(FOLD, DOME),
                keyframe(FOLD + 20, 1, Timeline.Easing.EASE_IN))
            .track("glow", keyframe(CLOSE - 2, 0), keyframe(CLOSE, 1), keyframe(CLOSE + 40, .35f, Timeline.Easing.EASE_OUT),
                keyframe(FOLD + 18, .35f), keyframe(FOLD + 20, 1), keyframe(FOLD + 40, 0, Timeline.Easing.EASE_OUT))
            .marker("close", CLOSE).marker("fold", FOLD + 20).build());

        Point feet = Point.center(0, .1, 0);
        // The seal and the pillar.
        Effects.decals(DOMAIN,
            Decal.ground(Point.center(), 40).pattern(Decal.Pattern.RUNES).blend(Decal.Blend.ADDITIVE).color(CRIMSON).alpha(.9f)
                .glow(BONE, 3).reveal(Decal.Reveal.ANGULAR, 3).track(Decal.Param.REVEAL, "seal").persist(LENGTH).build(),
            Decal.ground(Point.center(), 24).pattern(Decal.Pattern.RING).blend(Decal.Blend.ADDITIVE).color(BONE).alpha(.7f)
                .glow(CRIMSON, 2).reveal(Decal.Reveal.RADIAL, 2).track(Decal.Param.REVEAL, "seal").persist(LENGTH).build());
        Beam pillar = Beam.builder(feet, Point.center(0, 140, 0)).width(2.5f, 12).color(BONE, CRIMSON)
            .track(Beam.Param.REVEAL, "pillar").weightPhase("seal")
            .emission(Emission.builder().core(BONE, 5).halo(CRIMSON, BLOOD, 1.6f, 1).whiteHot(.5f).build()).build();
        Effects.beams(DOMAIN, pillar);

        // The dome: four rings of latitude and four great arcs over the top, all on the "dome" radius.
        List<Trail> lines = new ArrayList<>();
        for (float latitude : new float[]{0, 24, 48, 70}) {
            double phi = Math.toRadians(latitude);
            lines.add(Trail.path(feet, (s, t, out) -> {
                double a = s * Math.TAU, d = t.value("dome");
                out[0] = Math.cos(a) * d * Math.cos(phi); out[1] = d * Math.sin(phi); out[2] = Math.sin(a) * d * Math.cos(phi);
            }).width(latitude == 0 ? 3.2f : 2f).segments(128).gradient(BONE, CRIMSON, BLOOD).blend(Trail.Blend.ADDITIVE)
                .intensity(latitude == 0 ? 6 : 4.5f).softness(.5f).weightPhase("domain").build());
        }
        for (int k = 0; k < 4; k++) {
            double theta = k * Math.PI / 4;
            lines.add(Trail.path(feet, (s, t, out) -> {
                double psi = s * Math.PI, d = t.value("dome");
                out[0] = Math.cos(psi) * d * Math.cos(theta); out[1] = Math.sin(psi) * d; out[2] = Math.cos(psi) * d * Math.sin(theta);
            }).width(2f).segments(96).gradient(CRIMSON, BONE, CRIMSON).blend(Trail.Blend.ADDITIVE).intensity(4.5f)
                .softness(.5f).weightPhase("domain").build());
        }
        Effects.trails(DOMAIN, lines.toArray(Trail[]::new));

        // Inside: a closed sky, crimson fog and light.
        Effects.backdrop(DOMAIN, Backdrop.gradient(VOID, BLOOD, VOID).weightPhase("domain").build());
        Effects.atmosphere(DOMAIN, Atmosphere.builder().sky(VOID, 0xff220006, .9f).fog(0xff2a0410, .1f, 20, 220)
            .ambient(CRIMSON, .22f).exposure(.75f).weightPhase("domain").build());
        Effects.lights(DOMAIN,
            Light.point(Point.center(0, 6, 0)).color(CRIMSON).intensity(5).radius(96).track(Light.Param.WEIGHT, "glow").build(),
            Light.along(pillar).color(BONE).intensity(4).radius(32).build());
        Effects.distortions(DOMAIN,
            Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(feet, 1, .1f)).strength(1)
                .track(Distortion.Param.RADIUS, "dome").weightPhase("expand").frequency(1.2f).speed(.8f).chromatic(.5f).build());

        // The close: six one-tick frames, ink and negative in turn, then the world holds.
        List<ImpactFrame> frames = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            frames.add(i % 2 == 0
                ? ImpactFrame.builder().palette(INK, CRIMSON, BONE).threshold(.5f, .02f).posterize(3).contour(1).streaks(1)
                    .timing(CLOSE + i, 1).build()
                : ImpactFrame.builder().palette(INK, BONE).threshold(.45f, .01f).contour(.6f).invert(1).timing(CLOSE + i, 1).build());
        }
        Effects.impactFrames(DOMAIN, frames.toArray(ImpactFrame[]::new));
        Effects.hitStop(DOMAIN, HitStop.at(CLOSE + 6, 8).fps(10).desaturate(.7f).range(300).build());
        Effects.titleCards(DOMAIN, TitleCard.at(TITLE, 100).text("vfxsample.domain.title").subtitle("vfxsample.domain.subtitle")
            .color(BONE).accent(CRIMSON).scale(5).tracking(.45f).veil(.55f).bars(.11f).reveal(.6f).range(600).build());

        Effects.particles(DOMAIN,
            // Embers rising inside the dome.
            ParticleEmitter.at(feet).disc(DOME * .85f).startAt("close").rate(160).speed(.6f, 2.4f).spread(25)
                .acceleration(0, 1.1f, 0).drag(.4f).turbulence(1.4f, .5f).lifetime(80, 180).size(.1f, .18f)
                .colors(0xffffd0c0, CRIMSON, BONE).texture(EMBERS).sheet(4, 1, 4, ParticleEmitter.Animation.RANDOM, 0)
                .pixelated().blend(Trail.Blend.ADDITIVE).intensity(3).emitPhase("domain").maxParticles(1600).build(),
            // Ash drifting down from under the dome.
            ParticleEmitter.at(Point.center(0, 55, 0)).disc(DOME * .6f).startAt("close").rate(60).speed(.2f, .8f).spread(40)
                .gravity(1.2f).drag(.6f).turbulence(1.2f, .3f).lifetime(120, 240).size(.15f, .3f)
                .colors(ASH, SOOT, 0xff5a4a48).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.RANDOM, 0)
                .rotation(0, 360).spin(-90, 90).lit().emitPhase("domain").maxParticles(1200).build(),
            // Sparks from the seal when the dome closes, and again when it folds.
            ParticleEmitter.at(feet).ring(6, 2).burstAt("close", 700).burstAt("fold", 700).radial(10).speed(10, 28).gravity(18)
                .drag(.3f).lifetime(25, 60).size(.08f, .15f).colors(BONE, CRIMSON, WHITE).blend(Trail.Blend.ADDITIVE)
                .intensity(4).texture(SPARK).facing(Facing.VELOCITY).stretch(.05f).maxParticles(1400).build());
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("domain").executes(ctx -> start(ctx.getSource()));
    }

    private static int start(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        int y = player.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            player.getBlockX(), player.getBlockZ());
        var handle = Effects.start(DOMAIN, player.serverLevel(),
            Placement.at(new Vec3(player.getX(), Math.min(y, player.getY()), player.getZ()), player.getYRot(), 0).withCaster(player));
        if (handle.isEmpty()) return 0;
        source.sendSuccess(() -> Component.translatable("vfxsample.domain.started"), false);
        return 1;
    }

    /** Client side: a red vignette inside the domain, and the jolt of the close and of the fold. */
    public static final class Client {
        private Client() {}

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(DOMAIN, post -> {
                var tl = post.timeline();
                float inside = post.distance() <= DOME ? 1 : .35f;
                post.vignette(0xff1a0006, .5f * tl.weight("domain") * inside + .25f * tl.weight("seal"));
                for (int at : new int[]{CLOSE, FOLD + 20}) {
                    double t = (post.age() - at) / 20.0;
                    if (t < 0 || t > 3) continue;
                    post.flash(BONE, (float) Math.exp(-t * 14) * .4f * inside);
                    post.shake(StarfallLab.Client.window(t, 0, .03, .3, 1.2) * .8f * inside);
                    post.aberration(StarfallLab.Client.window(t, 0, .03, .25, 1) * .7f * inside);
                    post.zoomBlur(StarfallLab.Client.window(t, 0, .03, .2, .8) * .4f * inside);
                }
            });
        }
    }
}
