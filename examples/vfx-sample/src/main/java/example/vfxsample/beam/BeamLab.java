package example.vfxsample.beam;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.calamidade_awakening.api.v1.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Advanced Beam &amp; Trail Laboratory (VFX Sample 1.16.2, engine 0.16.5 Experimental): curved, segmented and spline
 * beam paths following points and the caster, helix strands, branching electricity, travelling reveal and retraction,
 * endpoint flares and caps, lights along curved paths, trail strands, cross-sections and caps, composed with the
 * 0.16.4 materials, primitives, emission and the 0.16.3 impact and distortion. Every look here is built from the
 * public API: no custom shader, render target or packet.
 *
 * <p>Commands: {@code /vfxsample beam laser|curve|whip|branch|slash|orbital|hero|stress <n>|stop}. Effects appear 14
 * blocks ahead (24 for the orbital and the hero), oriented to the player's view; the whip follows the player's aim.
 */
public final class BeamLab {
    private BeamLab() {}

    private static final List<String> DEMOS = List.of("laser", "curve", "whip", "branch", "slash", "orbital", "hero");
    private static final Map<UUID, List<Effects.Handle>> LIVE = new HashMap<>();
    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("vfxsample", "beam_" + name); }

    static final int CYAN = 0xff3fd8ff, AZURE = 0xff2a6bff, VIOLET = 0xff8a45ff, MAGENTA = 0xffff3fc8, GOLD = 0xffffb43c,
        EMBER = 0xffff5a18, ICE = 0xffbff6ff, LILAC = 0xffa98bff, INK = 0xff0b0818, WHITE = 0xffffffff;

    private static Effects.Definition definition(int duration, double radius, int color) {
        return new Effects.Definition(duration, radius, color, Effects.Shape.NONE, Effects.Material.NONE, null, null).withRange(256);
    }

    private static Point at(double x, double y, double z) { return Point.center(x, y, z); }

    /** Streaks racing along a beam (anisotropic travelling highlights) over soft noise. */
    static final EnergyMaterial STREAKS = EnergyMaterial.builder()
        .layer(EnergyMaterial.layer(EnergyMaterial.Pattern.STREAKS).scale(.6f, 2).speed(-6, 0).evolve(1.2f).sharpness(.55f)
            .amount(.9f).build())
        .layer(EnergyMaterial.layer(EnergyMaterial.Pattern.NOISE).scale(.8f, 1).speed(-2, 0).amount(.35f).build()).build();

    public static void register() {
        laser();
        curve();
        whip();
        branch();
        slash();
        orbital();
        hero();
        stress();
    }

    // ------------------------------------------------------------------------------------------------ laser

    /**
     * A layered laser: white-hot core, saturated halo, a rim "sheath", two thin twisting filaments, travelling pulses
     * and streaks, a rayed muzzle flare and a spinning impact flare. It extends in 10 ticks and retracts from the
     * emitter at the end. Light along the beam and a near-field light at the impact are independent of the glow.
     */
    private static void laser() {
        Effects.register(id("laser"), definition(400, 20, CYAN));
        Effects.timeline(id("laser"), Timeline.builder(400).phase("on", 0, 400, 3, 6)
            .track("extend", keyframe(0, 0), keyframe(10, 1, Timeline.Easing.EASE_OUT))
            .track("retract", keyframe(375, 0), keyframe(392, 1, Timeline.Easing.EASE_IN))
            .oscillator("hum", Timeline.Wave.SINE, 1, .12f, 7).build());
        Point emitter = at(6, 1.6, -8), target = at(-3, 1.3, 7);
        Beam laser = Beam.builder(emitter, target).width(.16f, 1.1f).color(WHITE, CYAN).pulses(4, 1.6f, 3)
            .track(Beam.Param.REVEAL, "extend").track(Beam.Param.RETRACT, "retract").weightPhase("on")
            .path(BeamPath.straight().strands(2, .22f, 3, 1.2f).strandStyle(.3f, .5f).build())
            .caps(Beam.Cap.FLAT, Beam.Cap.ROUND)
            .startFlare(Beam.Flare.of(ICE, .55f, 2.2f).rays(4).spin(.4f))
            .endFlare(Beam.Flare.of(WHITE, 1.1f, 2.6f).rays(8).spin(-.25f).sharpness(.8f))
            .emission(Emission.builder().core(WHITE, 3.5f).halo(CYAN, AZURE, 1.1f, .9f).body(.7f).rim(ICE, 1.2f, .18f)
                .heat(.6f).whiteHot(.15f).material(STREAKS).track(Emission.Param.GAIN, "hum").build())
            .build();
        Effects.beams(id("laser"), laser);
        Effects.lights(id("laser"),
            Light.along(laser).color(CYAN).intensity(2.2f).radius(6).priority(Light.Priority.DECORATIVE).build(),
            Light.point(target).color(ICE).intensity(3).radius(10).sourceRadius(.8f).highlight(1.2f, 32)
                .track(Light.Param.WEIGHT, "extend").weightPhase("on").build());
        Effects.primitives(id("laser"),
            Primitive.billboard(emitter, .7f).color(CYAN).weightPhase("on").emission(Emission.plasma(CYAN).core(WHITE, 3).build()).build(),
            Primitive.ring(emitter, .9f, .12f).facing(Primitive.Facing.CAMERA).color(CYAN).spin(90).weightPhase("on")
                .emission(Emission.neon(CYAN).build()).build(),
            Primitive.ring(at(-3, .05, 7), 1.6f, .35f).color(CYAN).spin(-40).weightPhase("on").track(Primitive.Param.ALPHA, "extend")
                .emission(Emission.neon(CYAN).heat(.4f).material(EnergyMaterial.electric().build()).build()).build());
    }

    // ------------------------------------------------------------------------------------------------ curve

    /**
     * An animated spline beam through four control points: bolts of energy travel along it (reveal and retraction
     * cycles), the curve breathes (path amount oscillator and a lateral oscillation), the ends drift with tracks, and
     * four lights follow the curve.
     */
    private static void curve() {
        Effects.register(id("curve"), definition(420, 20, MAGENTA));
        var tl = Timeline.builder(420).phase("on", 0, 420, 10, 20)
            .oscillator("breathe", Timeline.Wave.SINE, 1, .5f, 50)
            .oscillator("drift", Timeline.Wave.SINE, 0, 1.5f, 80);
        List<Timeline.Keyframe> head = new ArrayList<>(), tail = new ArrayList<>();
        for (int c = 0; c < 7; c++) {
            int t0 = c * 60;
            head.add(keyframe(t0, 0)); head.add(keyframe(t0 + 28, 1, Timeline.Easing.EASE_IN_OUT)); head.add(keyframe(t0 + 59, 1));
            tail.add(keyframe(t0, 0)); tail.add(keyframe(t0 + 18, 0)); tail.add(keyframe(t0 + 52, 1, Timeline.Easing.EASE_IN));
            tail.add(keyframe(t0 + 59, 1));
        }
        tl.track("head", head.toArray(Timeline.Keyframe[]::new)).track("tail", tail.toArray(Timeline.Keyframe[]::new));
        Effects.timeline(id("curve"), tl.build());
        Beam curve = Beam.builder(at(8, 1, -2), at(-8, 5, 2)).width(.2f, 1.3f).color(WHITE, MAGENTA).pulses(3, 1.2f, 2.5f)
            .track(Beam.Param.REVEAL, "head").track(Beam.Param.RETRACT, "tail").track(Beam.Param.PATH_AMOUNT, "breathe")
            .track(Beam.Param.TO_Y, "drift").weightPhase("on")
            .path(BeamPath.spline(at(4, 7, 4), at(-3, 2, 8)).oscillate(.5f, 9, .25f).taper(Trail.Curve.smoothPoints(.6f, 1, .5f)).build())
            .startFlare(Beam.Flare.of(0xffffc0ee, .5f, 1.6f))
            .endFlare(Beam.Flare.of(WHITE, .9f, 2.4f).rays(6).spin(.5f))
            .emission(Emission.builder().core(WHITE, 3).halo(0xffff8fe0, 0xff7a10a0, 1.2f, .8f).body(.6f).heat(.5f)
                .gradient(GOLD, MAGENTA, VIOLET).material(EnergyMaterial.plasma().hot(WHITE, 1.2f).build()).build())
            .build();
        Effects.beams(id("curve"), curve);
        Effects.lights(id("curve"), Light.along(curve).pieces(4).color(MAGENTA).intensity(2).radius(6)
            .priority(Light.Priority.DECORATIVE).build());
    }

    // ------------------------------------------------------------------------------------------------ whip

    /**
     * A flowing plasma whip from the caster's hand to where they aim (it follows the player continuously): a bowed
     * path with a travelling oscillation and a light helix, tapering to the tip, three secondary filaments and a
     * "crack" that pulses the path amount. Visual only: damage would stay in a server cue.
     */
    private static void whip() {
        Effects.register(id("whip"), definition(300, 16, MAGENTA));
        Effects.timeline(id("whip"), Timeline.builder(300).phase("on", 0, 300, 4, 10)
            .track("extend", keyframe(0, 0), keyframe(8, 1, Timeline.Easing.OVERSHOOT))
            .oscillator("crack", Timeline.Wave.PULSE, 1, .6f, 30).build());
        Beam whip = Beam.builder(Point.casterEye(0, -.55, 0), Point.casterAim(12)).width(.12f, .9f).color(WHITE, 0xffff4fd0)
            .track(Beam.Param.REVEAL, "extend").track(Beam.Param.PATH_AMOUNT, "crack").weightPhase("on")
            .path(BeamPath.arc(1.2, -.8).oscillate(.7f, 5, .35f).helix(.12f, 4, 2).taper(Trail.Curve.linear(1, .25f))
                .strands(3, .26f, 3, 1.5f).strandStyle(.35f, .55f).build())
            .caps(Beam.Cap.ROUND, Beam.Cap.POINTED)
            .endFlare(Beam.Flare.of(0xffffd0f0, .45f, 1.8f).rays(4).spin(1))
            .emission(Emission.plasma(0xffff4fd0).core(WHITE, 3).heat(.7f).rim(0xffffb0e8, .9f, .2f)
                .material(EnergyMaterial.plasma().hot(WHITE, 1.4f).build()).build())
            .build();
        Effects.beams(id("whip"), whip);
        Effects.lights(id("whip"), Light.along(whip).pieces(3).color(MAGENTA).intensity(1.6f).radius(5)
            .priority(Light.Priority.DECORATIVE).build());
    }

    // ------------------------------------------------------------------------------------------------ branch

    /**
     * Branching electricity: a jagged bolt from the sky with forks that grow and reroll, and a crackling arc between two
     * rods; a FLICKER oscillator drives the beam weight, the branch growth and the light together.
     */
    private static void branch() {
        Effects.register(id("branch"), definition(400, 22, LILAC));
        Effects.timeline(id("branch"), Timeline.builder(400).phase("on", 0, 400, 2, 10)
            .oscillator("flick", Timeline.Wave.FLICKER, .8f, .2f, 2)
            .oscillator("grow", Timeline.Wave.SAW, .5f, .5f, 9).build());
        Emission electric = Emission.neon(LILAC).core(WHITE, 3.2f).heat(.5f).body(.3f).material(EnergyMaterial.electric().build())
            .track(Emission.Param.GAIN, "flick").build();
        Beam bolt = Beam.builder(at(-3, 18, 6), at(1, 0, 2)).width(.1f, .9f).color(WHITE, LILAC)
            .track(Beam.Param.WEIGHT, "flick").track(Beam.Param.BRANCH_GROWTH, "grow").weightPhase("on")
            .path(BeamPath.straight().jitter(1.1f, 1.6f, 12).branches(6, 4.5f, 50, 12).branchStyle(.45f, .75f).build())
            .endFlare(Beam.Flare.of(WHITE, 1.2f, 2.4f).rays(6).sharpness(.9f))
            .emission(electric).build();
        Beam arc = Beam.builder(at(5, 4.6, 0), at(-5, 4.6, 0)).width(.08f, .7f).color(WHITE, CYAN).weightPhase("on")
            .path(BeamPath.arc(1.5, 0).jitter(.35f, .7f, 18).branches(3, 1.5f, 60, 18).build())
            .emission(Emission.neon(CYAN).core(WHITE, 3).heat(.4f).material(EnergyMaterial.electric().build())
                .track(Emission.Param.GAIN, "flick").build()).build();
        Effects.beams(id("branch"), bolt, arc);
        Effects.lights(id("branch"),
            Light.along(bolt).pieces(3).color(LILAC).intensity(3).radius(9).track(Light.Param.WEIGHT, "flick").build(),
            Light.along(arc).pieces(2).color(CYAN).intensity(1.6f).radius(5).priority(Light.Priority.DECORATIVE).build());
        Effects.primitives(id("branch"),
            Primitive.column(at(5, 0, 0), at(5, 4.4, 0), .3f).color(0xff404858).weightPhase("on").build(),
            Primitive.column(at(-5, 0, 0), at(-5, 4.4, 0), .3f).color(0xff404858).weightPhase("on").build(),
            Primitive.ring(at(1, .05, 2), 2, .4f).color(LILAC).spin(60).weightPhase("on").track(Primitive.Param.ALPHA, "flick")
                .emission(Emission.neon(LILAC).material(EnergyMaterial.electric().build()).build()).build());
    }

    // ------------------------------------------------------------------------------------------------ slash

    /** Angle of the procedural blade (degrees), read from the "angle" track. */
    private static Trail.Motion blade(double radius) {
        return (t, out) -> {
            double a = Math.toRadians(t.value("angle"));
            out[0] = radius * Math.cos(a); out[1] = 1.6 + radius * Math.sin(a) * .45; out[2] = radius * Math.sin(a) * .9;
        };
    }

    /**
     * Rig-compatible curved weapon ribbons: a procedural blade (with a rig the same trails take {@code Trail.sweep}
     * between two sockets) whose emissive swept surface carries three filament strands, a tip trail with a cross
     * section and rounded caps, and after every swing an energy wave (an arc beam with pointed ends) that flies forward
     * and retracts.
     */
    private static void slash() {
        Effects.register(id("slash"), definition(240, 18, ICE));
        var tl = Timeline.builder(240).phase("on", 0, 240, 2, 10);
        List<Timeline.Keyframe> angle = new ArrayList<>(), fly = new ArrayList<>(), waveKeys = new ArrayList<>(), tail = new ArrayList<>();
        for (int c = 0; c < 6; c++) {
            int t0 = c * 40;
            boolean back = (c & 1) == 1;
            angle.add(keyframe(t0, back ? 200 : -20)); angle.add(keyframe(t0 + 8, back ? -20 : 200, Timeline.Easing.EASE_OUT));
            angle.add(keyframe(t0 + 39, back ? -20 : 200));
            fly.add(keyframe(t0 + 6, 0)); fly.add(keyframe(t0 + 30, 16, Timeline.Easing.EASE_OUT)); fly.add(keyframe(t0 + 39, 16));
            waveKeys.add(keyframe(t0 + 5, 0)); waveKeys.add(keyframe(t0 + 9, 1, Timeline.Easing.EASE_OUT)); waveKeys.add(keyframe(t0 + 39, 1));
            tail.add(keyframe(t0 + 5, 0)); tail.add(keyframe(t0 + 22, 0)); tail.add(keyframe(t0 + 32, 1, Timeline.Easing.EASE_IN));
            tail.add(keyframe(t0 + 39, 1));
        }
        tl.track("angle", angle.toArray(Timeline.Keyframe[]::new)).track("fly", fly.toArray(Timeline.Keyframe[]::new))
            .track("wave", waveKeys.toArray(Timeline.Keyframe[]::new)).track("tail", tail.toArray(Timeline.Keyframe[]::new));
        Effects.timeline(id("slash"), tl.build());
        Trail.Motion hilt = blade(.6), tip = blade(3.8);
        Effects.trails(id("slash"),
            Trail.blade(at(0, 0, -2), hilt, tip).lifetime(14).maxSamples(160).sampling(.05f, 0).smoothing(4).pivot(1)
                .gradient(WHITE, ICE, 0x002060ff).alpha(Trail.Curve.points(1, .9f, 0)).strands(3, .7f, 1.5f, 2).strandWidth(.12f)
                .priority(Light.Priority.IMPORTANT)
                .emission(Emission.neon(CYAN).core(WHITE, 2.5f).heat(.5f).rim(ICE, 1, .15f).material(STREAKS).bloom(.6f, .4f).build())
                .build(),
            Trail.motion(at(0, 0, -2)).motion(tip).lifetime(10).width(.35f).sampling(.04f, 0).crossSection(Trail.CrossSection.CROSS)
                .caps(.4f, 1.5f).gradient(WHITE, CYAN, 0x000818ff).priority(Light.Priority.DECORATIVE)
                .emission(Emission.neon(ICE).core(WHITE, 2).build()).build());
        Beam wave = Beam.builder(at(3.5, 1.4, 0), at(-3.5, 1.4, 0)).width(.12f, 1).color(WHITE, CYAN)
            .track(Beam.Param.FROM_Z, "fly").track(Beam.Param.TO_Z, "fly").track(Beam.Param.REVEAL, "wave")
            .track(Beam.Param.RETRACT, "tail").weightPhase("on")
            .path(BeamPath.arc(0, 2.2).taper(Trail.Curve.smoothPoints(.2f, 1, .2f)).build())
            .caps(Beam.Cap.POINTED, Beam.Cap.POINTED)
            .emission(Emission.neon(CYAN).core(WHITE, 3).heat(.6f).material(STREAKS).build()).build();
        Effects.beams(id("slash"), wave);
        Effects.lights(id("slash"), Light.along(wave).pieces(2).color(CYAN).intensity(1.8f).radius(6)
            .priority(Light.Priority.DECORATIVE).build());
    }

    // ------------------------------------------------------------------------------------------------ orbital

    /**
     * A long-distance descending beam: a targeting ring and a thin guide beam lock on, then a 140-block lance falls in
     * 6 ticks (reveal), its head a large rayed flare, with falling pulses and three helix strands; impact frame,
     * shockwave, ground light and heat haze; it retracts from the sky down. Damage and terrain, if any, stay
     * server-side cues; this demo is visual only.
     */
    private static void orbital() {
        Effects.register(id("orbital"), definition(170, 64, GOLD).withRange(384));
        Effects.timeline(id("orbital"), Timeline.builder(170)
            .phase("lock", 0, 46, 6, 2).phase("beam", 40, 150, 2, 20).phase("after", 46, 170, 2, 40)
            .track("guide", keyframe(0, 0), keyframe(20, 1, Timeline.Easing.EASE_OUT))
            .track("fall", keyframe(40, 0), keyframe(46, 1, Timeline.Easing.EASE_IN))
            .track("retract", keyframe(120, 0), keyframe(140, 1, Timeline.Easing.EASE_IN))
            .track("shock", keyframe(46, 1), keyframe(110, 28, Timeline.Easing.EASE_OUT))
            .oscillator("hum", Timeline.Wave.SINE, 1, .15f, 6)
            .marker("impact", 46).build());
        Point sky = at(0, 140, 0), ground = at(0, .05, 0);
        Beam guide = Beam.builder(at(0, 60, 0), ground).width(.05f, .35f).color(0xffffd8a0, EMBER).weightPhase("lock")
            .track(Beam.Param.REVEAL, "guide").path(BeamPath.straight().build())
            .endFlare(Beam.Flare.of(EMBER, .5f, 1.5f).rays(4).spin(1)).build();
        Beam lance = Beam.builder(sky, ground).width(.9f, 5.5f).color(WHITE, GOLD).pulses(4, -3, 14)
            .track(Beam.Param.REVEAL, "fall").track(Beam.Param.RETRACT, "retract").weightPhase("beam")
            .path(BeamPath.straight().strands(3, 1.1f, 2, .6f).strandStyle(.25f, .6f).build())
            .caps(Beam.Cap.FLAT, Beam.Cap.ROUND)
            .endFlare(Beam.Flare.of(0xfffff0c8, 3.5f, 3).rays(8).spin(.15f).sharpness(.7f))
            .emission(Emission.plasma(GOLD).core(WHITE, 4).heat(.8f).whiteHot(.3f).backdrop(.4f).rim(0xffffe0a0, 1.2f, .15f)
                .material(EnergyMaterial.plasma().hot(WHITE, 1.6f).build()).track(Emission.Param.GAIN, "hum").build())
            .build();
        Effects.beams(id("orbital"), guide, lance);
        Effects.lights(id("orbital"),
            Light.along(lance).pieces(2).color(GOLD).intensity(3).radius(18).sourceRadius(2).build(),
            Light.point(at(0, 1.5, 0)).color(0xffffd090).intensity(5).radius(24).sourceRadius(3).highlight(2, 24)
                .attenuation(Light.Attenuation.SMOOTH).weightPhase("after").build(),
            Light.ring(ground, 1, 3).color(EMBER).intensity(2.5f).track(Light.Param.RADIUS, "shock").weightPhase("after").build());
        List<Primitive> list = new ArrayList<>();
        list.add(Primitive.ring(ground, 6, .35f).color(EMBER).spin(50).weightPhase("lock").priority(Light.Priority.CRITICAL)
            .emission(Emission.neon(EMBER).rim(WHITE, 1, .15f).build()).build());
        list.add(Primitive.ring(ground, 3.5f, .2f).color(EMBER).spin(-80).arc(.75f).weightPhase("lock")
            .emission(Emission.neon(EMBER).build()).build());
        list.add(Primitive.ring(ground, 1, .9f).color(GOLD).weightPhase("after").track(Primitive.Param.SIZE, "shock")
            .emission(Emission.neon(GOLD).heat(.6f).rim(WHITE, 2, .25f).build()).build());
        list.add(Primitive.disc(ground, 5).color(0xff301008).weightPhase("after")
            .emission(Emission.builder().body(.4f).coreWidth(0).rim(EMBER, 1.2f, .2f).material(EnergyMaterial.corona().build()).build()).build());
        for (var layer : Primitive.flareLayers(at(0, 2, 0), 2.6f, 0xfffff0c8, 2.5f)) list.add(layer.weightPhase("beam").build());
        Effects.primitives(id("orbital"), list.toArray(Primitive[]::new));
        Effects.atmosphere(id("orbital"), Atmosphere.builder().sky(0xff1a0c06, 0xff6a3010, .6f).ambient(0xffffa060, .2f)
            .weightPhase("beam").build());
        Effects.distortions(id("orbital"),
            Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(ground, 1, .22f)).strength(.9f)
                .track(Distortion.Param.RADIUS, "shock").weightPhase("after").frequency(1).speed(.4f).chromatic(.5f).build(),
            Distortion.builder(Distortion.Mode.HEAT, ScreenRegion.segment(at(0, 30, 0), ground, 4, .6f)).strength(.3f)
                .frequency(4).noise(.5f).weightPhase("beam").build());
        Effects.impactFrames(id("orbital"), ImpactFrame.builder().palette(INK, 0xffffd8a0, WHITE).threshold(.5f, .03f)
            .contour(.8f).posterize(3).timing(46, 3).build());
    }

    // ------------------------------------------------------------------------------------------------ hero

    /**
     * HERO "Convergence Lance". Charge (0-64): six curved beams rise from a runic ring and converge on a forming star,
     * energy bolts travelling up each one (reveal and retraction cycles), crackling forks around the star, the sky
     * darkens and space twists; helix ribbons spiral in. Release (64): a two-stage impact frame. Strike (66-140): a
     * lance with three helix strands and electric branches falls from the star with a rayed head flare, lights follow
     * it, a shockwave and heat haze run outward. After: the lance retracts from the star down, the ground glows out.
     * One "energy" track and its oscillator drive emission, lights, path amount and distortion together.
     */
    private static void hero() {
        Effects.register(id("hero"), definition(200, 40, CYAN).withPriority(Effects.Priority.HERO));
        Timeline.Builder tb = Timeline.builder(200)
            .phase("charge", 0, 68, 16, 4).phase("strike", 64, 150, 2, 30).phase("after", 66, 200, 4, 60)
            .phase("circle", 4, 170, 10, 40)
            .track("rune", keyframe(4, 0), keyframe(50, 1, Timeline.Easing.EASE_IN_OUT))
            .track("energy", keyframe(0, .2f), keyframe(62, 1, Timeline.Easing.EASE_IN), keyframe(66, 1.6f), keyframe(110, 1),
                keyframe(150, .4f), keyframe(200, 0))
            .track("grow", keyframe(0, .1f), keyframe(62, 1, Timeline.Easing.EASE_IN), keyframe(66, 1.5f, Timeline.Easing.OVERSHOOT),
                keyframe(90, .4f, Timeline.Easing.EASE_OUT))
            .track("drop", keyframe(64, 0), keyframe(69, 1, Timeline.Easing.EASE_IN))
            .track("lift", keyframe(130, 0), keyframe(150, 1, Timeline.Easing.EASE_IN))
            .track("fork", keyframe(66, 0), keyframe(76, 1), keyframe(130, .6f), keyframe(146, 0))
            .track("shock", keyframe(66, 1), keyframe(140, 30, Timeline.Easing.EASE_OUT))
            .track("twist", keyframe(0, 1), keyframe(62, 6, Timeline.Easing.EASE_IN))
            .oscillator("throb", Timeline.Wave.SINE, 1, .25f, 8, 0, "energy")
            .marker("impact", 66);
        List<Timeline.Keyframe> up = new ArrayList<>(), tail = new ArrayList<>();
        for (int c = 0; c < 4; c++) {
            int t0 = 4 + c * 15;
            up.add(keyframe(t0, 0)); up.add(keyframe(t0 + 9, 1, Timeline.Easing.EASE_IN)); up.add(keyframe(t0 + 14, 1));
            tail.add(keyframe(t0, 0)); tail.add(keyframe(t0 + 6, 0)); tail.add(keyframe(t0 + 14, 1, Timeline.Easing.EASE_IN));
        }
        tb.track("rise", up.toArray(Timeline.Keyframe[]::new)).track("rise_tail", tail.toArray(Timeline.Keyframe[]::new));
        Effects.timeline(id("hero"), tb.build());

        Point star = at(0, 14, 0), ground = at(0, .05, 0);
        var plasma = EnergyMaterial.plasma().hot(WHITE, 2).track(EnergyMaterial.Param.HOT, "energy").build();
        var electric = EnergyMaterial.electric().build();
        Emission riser = Emission.builder().core(WHITE, 3).halo(CYAN, VIOLET, 1, .8f).body(.5f).heat(.6f)
            .gradient(VIOLET, CYAN, WHITE).material(STREAKS).track(Emission.Param.GAIN, "throb").build();
        List<Beam> beams = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3;
            double x = Math.cos(a) * 9, z = Math.sin(a) * 9;
            beams.add(Beam.builder(at(x, .2, z), star).width(.12f, .8f).color(WHITE, CYAN)
                .track(Beam.Param.REVEAL, "rise").track(Beam.Param.RETRACT, "rise_tail").weightPhase("charge")
                .path(BeamPath.spline(at(x * 1.15, 6, z * 1.15)).helix(.25f, 2, i % 2 == 0 ? 1 : -1).build())
                .caps(Beam.Cap.POINTED, Beam.Cap.ROUND)
                .endFlare(Beam.Flare.of(ICE, .35f, 1.5f)).emission(riser).build());
        }
        // Crackling forks around the forming star.
        beams.add(Beam.builder(at(-3, 14, 0), at(3, 14, 0)).width(.06f, .5f).color(WHITE, LILAC).weightPhase("charge")
            .track(Beam.Param.BRANCH_GROWTH, "grow")
            .path(BeamPath.arc(2.5, 1).jitter(.4f, .8f, 16).branches(4, 2, 70, 16).build())
            .emission(Emission.neon(LILAC).core(WHITE, 3).material(electric).track(Emission.Param.GAIN, "throb").build()).build());
        Beam lance = Beam.builder(star, ground).width(1, 6).color(WHITE, CYAN).pulses(3, -2.5f, 10)
            .track(Beam.Param.REVEAL, "drop").track(Beam.Param.RETRACT, "lift").track(Beam.Param.BRANCH_GROWTH, "fork")
            .weightPhase("strike")
            .path(BeamPath.straight().strands(3, 1.3f, 2.5f, .8f).strandStyle(.22f, .55f).branches(6, 5, 40, 10)
                .branchStyle(.2f, .7f).build())
            .startFlare(Beam.Flare.of(ICE, 2, 2).rays(6).spin(.2f))
            .endFlare(Beam.Flare.of(WHITE, 3.2f, 3).rays(8).spin(-.2f).sharpness(.75f))
            .emission(Emission.plasma(CYAN).core(WHITE, 4.5f).heat(.9f).whiteHot(.25f).backdrop(.3f).rim(ICE, 1.4f, .15f)
                .material(plasma).track(Emission.Param.GAIN, "energy").build())
            .build();
        beams.add(lance);
        Effects.beams(id("hero"), beams.toArray(Beam[]::new));

        List<Primitive> prims = new ArrayList<>();
        prims.add(Primitive.billboard(star, 2.2f).color(AZURE).weightPhase("charge").track(Primitive.Param.SIZE, "grow")
            .emission(Emission.plasma(AZURE).core(WHITE, 5).heat(1).rim(ICE, 1.5f, .15f).material(plasma)
                .track(Emission.Param.GAIN, "throb").bloom(1, .7f).build()).build());
        prims.add(Primitive.ring(star, 4, .3f).orientation(10, 75).color(CYAN).spin(150).weightPhase("charge")
            .track(Primitive.Param.SIZE, "grow").emission(Emission.neon(CYAN).rim(WHITE, 1.2f, .2f).material(electric).build()).build());
        prims.add(Primitive.ring(ground, 9, 2).color(CYAN).spin(8).weightPhase("circle").track(Primitive.Param.REVEAL, "rune")
            .emission(Emission.builder().body(.25f).coreWidth(0).halo(CYAN, AZURE, .5f, .3f).rim(WHITE, 1.6f, .1f)
                .material(EnergyMaterial.runic().build()).track(Emission.Param.GAIN, "energy").bloom(.4f, .4f).build()).build());
        prims.add(Primitive.ring(ground, 1, .6f).color(CYAN).weightPhase("after").track(Primitive.Param.SIZE, "shock")
            .emission(Emission.neon(CYAN).heat(.5f).rim(WHITE, 2, .3f).build()).build());
        for (var layer : Primitive.flareLayers(at(0, 1.5, 0), 1.8f, ICE, 2.5f)) prims.add(layer.weightPhase("strike").build());
        Effects.primitives(id("hero"), prims.toArray(Primitive[]::new));
        Effects.trails(id("hero"),
            Trail.path(star, Trail.Paths.helix(6, -13, 3, .8)).width(.35f).segments(64).gradient(WHITE, CYAN, VIOLET)
                .crossSection(Trail.CrossSection.CROSS).caps(1, 1).strands(1, .8f, 2, 1).weightPhase("charge")
                .priority(Light.Priority.DECORATIVE).emission(Emission.neon(CYAN).heat(.4f).material(plasma).build()).build());
        Effects.lights(id("hero"),
            Light.point(star).color(CYAN).intensity(3).radius(24).sourceRadius(2.2f).weightPhase("charge")
                .track(Light.Param.WEIGHT, "grow").build(),
            Light.along(lance).pieces(2).color(CYAN).intensity(4).radius(16).sourceRadius(1.5f).highlight(1.5f, 36).build(),
            Light.along(beams.get(0)).pieces(2).color(CYAN).intensity(1.5f).radius(5).priority(Light.Priority.DECORATIVE).build(),
            Light.along(beams.get(3)).pieces(2).color(CYAN).intensity(1.5f).radius(5).priority(Light.Priority.DECORATIVE).build(),
            Light.point(at(0, 1.2, 0)).color(AZURE).intensity(5).radius(24).sourceRadius(3).highlight(2, 24)
                .attenuation(Light.Attenuation.SMOOTH).weightPhase("after").track(Light.Param.INTENSITY, "energy").build(),
            Light.ring(ground, 9, 2.4f).color(CYAN).intensity(2.2f).weightPhase("circle").track(Light.Param.WEIGHT, "rune").build());
        Effects.atmosphere(id("hero"), Atmosphere.builder().sky(0xff050818, 0xff1e2a5a, .7f).fog(0xff141a40, .08f, 24, 170)
            .ambient(0xff6a7cff, .2f).weightPhase("charge").build());
        Effects.distortions(id("hero"),
            Distortion.builder(Distortion.Mode.VORTEX, ScreenRegion.sphere(star, 4, .5f)).strength(.45f).frequency(2).speed(1)
                .track(Distortion.Param.RADIUS, "twist").weightPhase("charge").chromatic(.3f).build(),
            Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(ground, 1, .22f)).strength(.9f)
                .track(Distortion.Param.RADIUS, "shock").weightPhase("after").frequency(1).speed(.4f).chromatic(.6f).build(),
            Distortion.builder(Distortion.Mode.HEAT, ScreenRegion.segment(star, ground, 3, .6f)).strength(.3f).frequency(4)
                .noise(.5f).weightPhase("strike").build());
        Effects.impactFrames(id("hero"),
            ImpactFrame.builder().palette(INK, 0xff9fd8ff, WHITE).threshold(.5f, .02f).contour(.9f).posterize(3).streaks(.85f)
                .timing(66, 3).build(),
            ImpactFrame.builder().palette(0xff060a22, VIOLET, CYAN, WHITE).threshold(.46f, .05f).contour(.35f).paletteMix(.7f)
                .intensity(.85f).timing(69, 6).build());
    }

    // ------------------------------------------------------------------------------------------------ stress

    /** One stress cell: a spline beam with strands, a branching bolt, a helix beam and a strand trail (bounded load). */
    private static void stress() {
        Effects.register(id("stress"), definition(600, 12, VIOLET));
        Effects.timeline(id("stress"), Timeline.builder(600).phase("on", 0, 600, 10, 20)
            .oscillator("grow", Timeline.Wave.SAW, .5f, .5f, 11).build());
        Emission e = Emission.neon(VIOLET).core(WHITE, 2.5f).material(STREAKS).build();
        Effects.beams(id("stress"),
            Beam.builder(at(4, 1, 0), at(-4, 1, 0)).width(.1f, .8f).color(WHITE, VIOLET).weightPhase("on")
                .path(BeamPath.spline(at(2, 5, 2), at(-2, 3, -2)).strands(3, .3f, 2, 1).build()).emission(e).build(),
            Beam.builder(at(0, 10, 0), at(0, 0, 0)).width(.08f, .7f).color(WHITE, LILAC).weightPhase("on")
                .track(Beam.Param.BRANCH_GROWTH, "grow")
                .path(BeamPath.straight().jitter(.8f, 1.2f, 12).branches(4, 3, 50, 12).build()).emission(e).build(),
            Beam.builder(at(4, 6, 0), at(-4, 6, 0)).width(.1f, .7f).color(WHITE, CYAN).weightPhase("on")
                .path(BeamPath.straight().helix(.6f, 3, 1).build()).endFlare(Beam.Flare.of(WHITE, .4f, 1.5f).rays(4)).emission(e).build());
        Effects.trails(id("stress"), Trail.path(at(0, 2.5, 0), Trail.Paths.circle(3, .5)).width(.3f).segments(48)
            .strands(2, .8f, 2, 1).gradient(WHITE, VIOLET).weightPhase("on").emission(Emission.neon(VIOLET).build()).build());
    }

    // ------------------------------------------------------------------------------------------------ commands

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        var command = Commands.literal("beam");
        for (String name : DEMOS) command.then(Commands.literal(name).executes(ctx -> start(ctx.getSource(), name, 1)));
        command.then(Commands.literal("stress").then(Commands.argument("count", IntegerArgumentType.integer(1, 16))
            .executes(ctx -> start(ctx.getSource(), "stress", IntegerArgumentType.getInteger(ctx, "count")))));
        command.then(Commands.literal("stop").executes(ctx -> stop(ctx.getSource().getPlayerOrException()) ? 1 : 0));
        return command;
    }

    public static void clear() { LIVE.clear(); }

    public static boolean stop(ServerPlayer player) {
        var existing = LIVE.remove(player.getUUID());
        if (existing == null) return false;
        for (var handle : existing) handle.stop();
        return true;
    }

    private static int start(CommandSourceStack source, String name, int count) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        stop(player);
        Vec3 look = player.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0, look.z);
        if (forward.lengthSqr() < 1e-4) forward = new Vec3(0, 0, 1);
        forward = forward.normalize();
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        double ahead = name.equals("hero") || name.equals("orbital") ? 24 : 14;
        Vec3 center = player.position().add(forward.scale(ahead));
        List<Effects.Handle> handles = new ArrayList<>();
        int columns = (int) Math.ceil(Math.sqrt(count));
        for (int i = 0; i < count; i++) {
            Vec3 offset = count == 1 ? Vec3.ZERO
                : side.scale((i % columns - (columns - 1) / 2.0) * 10).add(forward.scale((i / columns) * 10));
            Placement placement = Placement.at(center.add(offset), player.getYRot(), 0).withCaster(player);
            Effects.start(id(name), player.serverLevel(), placement).ifPresent(handles::add);
        }
        if (handles.isEmpty()) return 0;
        LIVE.put(player.getUUID(), handles);
        source.sendSuccess(() -> Component.translatable("vfxsample.beam.started", name, handles.size()), false);
        source.sendSuccess(() -> Component.translatable("vfxsample.beam.about." + name), false);
        return handles.size();
    }

    /** Client callbacks (screen grades and camera of the orbital strike and the hero), isolated from the common registration. */
    public static final class Client {
        private Client() {}

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(id("orbital"), post -> {
                var t = post.timeline();
                float beam = t.weight("beam");
                post.bloom(.3f * beam);
                post.shake(.4f * beam * Math.max(0, 1 - (float) t.since("impact") / 25f));
            });
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(id("hero"), post -> {
                var t = post.timeline();
                float charge = t.weight("charge"), strike = t.weight("strike");
                post.vignette(0xff0a0c2a, .3f * charge);
                post.bloom(.35f * strike);
                post.aberration(.35f * strike * t.weight("after"));
                post.shake(.35f * strike * Math.max(0, 1 - (float) t.since("impact") / 30f));
                post.zoomBlur(.2f * strike * Math.max(0, 1 - (float) t.since("impact") / 15f));
            });
            dev.calamidade_awakening.api.v1.client.AddonLayers.film(id("hero"), film -> List.of(
                cyou.rimuru.rimulib.mc1211.client.api.FilmApi.sweep(0, 60, 12, (s, p, k) ->
                    cyou.rimuru.rimulib.mc1211.client.api.FilmApi.pose(s.aroundTarget(p, -16 + 12 * k, 3 + 7 * k, 26 - 4 * k), s.target(), 70f)),
                cyou.rimuru.rimulib.mc1211.client.api.FilmApi.cut(60, 78, (s, p, k) ->
                    cyou.rimuru.rimulib.mc1211.client.api.FilmApi.pose(s.aroundTarget(p, 7, 2.5, 19 + 3 * k), s.target(), 78f)),
                cyou.rimuru.rimulib.mc1211.client.api.FilmApi.sweep(78, 180, 16, (s, p, k) ->
                    cyou.rimuru.rimulib.mc1211.client.api.FilmApi.pose(s.aroundTarget(p, 9 - 18 * k, 7 + 8 * k, 25 + 4 * k), s.target(), 72f))));
        }
    }
}
