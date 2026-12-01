package example.vfxsample.material;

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
 * Material &amp; Emission Laboratory (VFX Sample 1.16.1, engine 0.16.4): procedural energy materials, world-space
 * primitives, the refined emission controls (rim, heat, texture detail), the light surface response and oscillator
 * tracks that keep emission, light, beams and distortion in step. Every look here is built from the public API: no
 * custom shader, render target or packet.
 *
 * <p>Commands: {@code /vfxsample material materials|plasma|electric|corona|geometry|lighting|hero|stress <n>|stop}.
 * Effects appear 14 blocks ahead (24 for the hero), oriented to the player's view.
 */
public final class MaterialLab {
    private MaterialLab() {}

    private static final List<String> DEMOS = List.of("materials", "plasma", "electric", "corona", "geometry", "lighting", "hero");
    private static final Map<UUID, List<Effects.Handle>> LIVE = new HashMap<>();
    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("vfxsample", "material_" + name); }

    static final int CYAN = 0xff3fd8ff, AZURE = 0xff2a6bff, VIOLET = 0xff8a45ff, MAGENTA = 0xffff3fc8, GOLD = 0xffffb43c,
        EMBER = 0xffff5a18, JADE = 0xff2dffa6, INK = 0xff0b0818, WHITE = 0xffffffff;

    private static Effects.Definition definition(int duration, double radius, int color) {
        return new Effects.Definition(duration, radius, color, Effects.Shape.NONE, Effects.Material.NONE, null, null).withRange(256);
    }

    private static Point at(double x, double y, double z) { return Point.center(x, y, z); }

    /** A FIXED plane standing in front of the player, facing back toward them (instance forward is the view). */
    private static Primitive.Builder panel(double x, double y, float w, float h) {
        return Primitive.plane(at(x, y, 0), w, h).orientation(180, 0);
    }

    public static void register() {
        materials();
        plasma();
        electric();
        corona();
        geometry();
        lighting();
        hero();
    }

    // ------------------------------------------------------------------------------------------------ materials

    /** Six standing panels, one composable material each (left to right as seen by the player). */
    private static void materials() {
        Effects.register(id("materials"), definition(1200, 16, CYAN));
        // FLAT profile: the whole panel sits at core level, so heat would whiten it evenly; the material does the work.
        var flat = Emission.builder().coreWidth(1).body(.1f);
        var mats = new EnergyMaterial[] {
            // 1. Flowing plasma: ridged noise + core boost, warp, distort, white-hot veins.
            EnergyMaterial.plasma().hot(WHITE, 1.4f).build(),
            // 2. Electric: filaments boosting the glow over broken noise, flicker.
            EnergyMaterial.electric().build(),
            // 3. Hex-like shield: animated cell edges.
            EnergyMaterial.builder().layer(EnergyMaterial.layer(EnergyMaterial.Pattern.CELLS).scale(5, 3).evolve(.7f)
                .sharpness(.65f).op(EnergyMaterial.Op.ADD).amount(1.6f).build())
                .layer(EnergyMaterial.layer(EnergyMaterial.Pattern.NOISE).scale(2, 1).speed(0, .4f).amount(.5f).build()).build(),
            // 4. Directional streaks racing sideways (anisotropic glow).
            EnergyMaterial.builder().layer(EnergyMaterial.layer(EnergyMaterial.Pattern.STREAKS).scale(2, 2.5f).speed(-3, 0)
                .evolve(1.5f).sharpness(.5f).amount(1).build()).warp(.2f).build(),
            // 5. Traveling bands + rays (polar on round hosts, planar here).
            EnergyMaterial.builder().layer(EnergyMaterial.layer(EnergyMaterial.Pattern.RINGS).scale(1, 3).speed(0, -1.2f)
                .sharpness(.6f).amount(1).build())
                .layer(EnergyMaterial.layer(EnergyMaterial.Pattern.PULSE).scale(4, 1).speed(-2, 0).sharpness(.4f)
                    .op(EnergyMaterial.Op.ADD).amount(1.2f).build()).build(),
            // 6. Runes on a softly glowing surface, the addon texture would go in Primitive.texture.
            EnergyMaterial.builder().layer(EnergyMaterial.layer(EnergyMaterial.Pattern.RUNES).scale(5, 3).evolve(.9f)
                .sharpness(.55f).op(EnergyMaterial.Op.ADD).amount(2).space(EnergyMaterial.Space.PLANAR).build())
                .layer(EnergyMaterial.layer(EnergyMaterial.Pattern.NOISE).scale(1.5f, 1).evolve(.5f).amount(.4f).build()).build()
        };
        int[] colors = {AZURE, 0xff7a7aff, JADE, MAGENTA, GOLD, CYAN};
        List<Primitive> list = new ArrayList<>();
        for (int i = 0; i < mats.length; i++) {
            double x = (2.5 - i) * 2.6;
            list.add(panel(x, 2.2, 2.3f, 2.8f).color(colors[i]).softness(.08f)
                .emission(flat.core(colors[i], .75f).rim(WHITE, .5f, .05f).material(mats[i]).build()).build());
        }
        Effects.primitives(id("materials"), list.toArray(Primitive[]::new));
    }

    // ------------------------------------------------------------------------------------------------ plasma

    static final EnergyMaterial PLASMA = EnergyMaterial.plasma().hot(WHITE, 1.6f).build();

    /** Flowing plasma on every host: a column, an orb, a beam and a helix trail sharing one material. */
    private static void plasma() {
        Effects.register(id("plasma"), definition(800, 20, AZURE));
        Effects.timeline(id("plasma"), Timeline.builder(800).phase("on", 0, 800, 20, 30)
            .oscillator("throb", Timeline.Wave.SINE, 1, .18f, 26).build());
        Emission body = Emission.plasma(AZURE).heat(.75f).rim(0xff9fd0ff, .8f, .2f).material(PLASMA)
            .track(Emission.Param.GAIN, "throb").bloom(.7f, .6f).build();
        Effects.primitives(id("plasma"),
            Primitive.column(at(-4, 0, 0), at(-4, 7, 0), .7f).taper(1, .45f).segments(16).color(AZURE).weightPhase("on")
                .emission(body).build(),
            Primitive.billboard(at(1, 3.5, 0), 1.6f).color(AZURE).weightPhase("on").emission(body).build());
        Effects.beams(id("plasma"), Beam.builder(at(4.5, 0, 0), at(4.5, 9, 0)).width(.35f, 1.6f).color(WHITE, AZURE)
            .weightPhase("on").emission(Emission.plasma(AZURE).heat(.6f).material(PLASMA).build()).build());
        Effects.trails(id("plasma"), Trail.path(at(1, 2.2, 0), Trail.Paths.helix(2.4, 2.6, 2, .8)).width(.35f).segments(64)
            .gradient(WHITE, AZURE, 0xff1020a0).weightPhase("on")
            .emission(Emission.neon(AZURE).heat(.5f).material(PLASMA).build()).build());
        Effects.lights(id("plasma"), Light.point(at(1, 3.5, 0)).color(AZURE).intensity(2.6f).radius(12).sourceRadius(1.4f)
            .track(Light.Param.WEIGHT, "throb").weightPhase("on").build());
    }

    // ------------------------------------------------------------------------------------------------ electric

    /** Luminous electric filaments: arcs, a crackling ring, a filament beam and a light flickering in step. */
    private static void electric() {
        Effects.register(id("electric"), definition(800, 20, 0xff8080ff));
        Effects.timeline(id("electric"), Timeline.builder(800).phase("on", 0, 800, 10, 20)
            .oscillator("flick", Timeline.Wave.FLICKER, .8f, .2f, 2).build());
        var mat = EnergyMaterial.electric().build();
        Emission arc = Emission.neon(0xff9aa0ff).core(0xffe0e8ff, 3.2f).heat(.6f).body(.15f).material(mat)
            .track(Emission.Param.GAIN, "flick").bloom(.8f, .4f).build();
        List<Primitive> list = new ArrayList<>();
        double[][] ends = {{-5, 6}, {-2, 7.5}, {2, 7.2}, {5, 5.5}};
        for (double[] e : ends)
            list.add(Primitive.streak(at(0, 2.5, 0), at(e[0], e[1], 0), .55f).segments(10).fade(.05f, .25f).color(0xff7a80ff)
                .weightPhase("on").emission(arc).build());
        list.add(Primitive.ring(at(0, 2.5, 0), 2.2f, .5f).facing(Primitive.Facing.CAMERA).color(0xff7a80ff).spin(70)
            .weightPhase("on").emission(arc).build());
        list.add(Primitive.ring(at(0, .05, 0), 4, .7f).color(0xff5a60ff).spin(-25).weightPhase("on")
            .emission(Emission.neon(0xff7a80ff).material(mat).rim(WHITE, 1, .15f).build()).build());
        Effects.primitives(id("electric"), list.toArray(Primitive[]::new));
        Effects.beams(id("electric"), Beam.builder(at(0, 2.5, 0), at(0, 12, 0)).width(.18f, .9f).color(WHITE, 0xff8a90ff)
            .noise(.25f).weightPhase("on").emission(Emission.neon(0xff9aa0ff).core(WHITE, 2.4f).material(mat).build()).build());
        Effects.lights(id("electric"), Light.point(at(0, 2.5, 0)).color(0xff8a90ff).intensity(3).radius(13).highlight(1.2f, 40)
            .track(Light.Param.WEIGHT, "flick").weightPhase("on").build());
    }

    // ------------------------------------------------------------------------------------------------ corona

    /** A stellar body built from layered emissive geometry: core, corona, tilted rings, flare, surface light. */
    private static void corona() {
        Effects.register(id("corona"), definition(800, 24, GOLD));
        Effects.timeline(id("corona"), Timeline.builder(800).phase("on", 0, 800, 30, 30)
            .oscillator("breath", Timeline.Wave.SINE, 1, .06f, 60).build());
        Point star = at(0, 5, 0);
        var corona = EnergyMaterial.corona().hot(0xfffff0c0, 1.2f).build();
        List<Primitive> list = new ArrayList<>();
        list.add(Primitive.billboard(star, 4.5f).color(EMBER).weightPhase("on").track(Primitive.Param.SIZE, "breath")
            .emission(Emission.builder().coreWidth(0).body(0).halo(GOLD, 0xffa01800, .9f, 1.2f).haloFalloff(Emission.Falloff.INVERSE_SQUARE)
                .material(corona).bloom(.6f, .9f).build()).build());
        list.add(Primitive.disc(star, 2).color(GOLD).weightPhase("on")
            .emission(Emission.builder().core(WHITE, 3.5f).coreWidth(.6f).heat(1).halo(GOLD, EMBER, 1.5f, .4f).body(1.4f)
                .rim(0xffffe0a0, 2, .12f).material(EnergyMaterial.plasma().hot(WHITE, 1).build()).bloom(.8f, .5f).build()).build());
        list.add(Primitive.ring(star, 3.4f, .3f).orientation(20, 70).color(GOLD).spin(30).weightPhase("on")
            .emission(Emission.neon(GOLD).rim(WHITE, 1, .2f).build()).build());
        list.add(Primitive.ring(star, 4.1f, .18f).orientation(-35, 55).color(EMBER).spin(-18).arc(.7f).weightPhase("on")
            .emission(Emission.neon(EMBER).heat(.4f).build()).build());
        for (Primitive p : Primitive.flare(star, 1.1f, 0xffffc070, 1.6f)) list.add(p);
        Effects.primitives(id("corona"), list.toArray(Primitive[]::new));
        Effects.lights(id("corona"), Light.point(star).color(GOLD).intensity(3.2f).radius(22).sourceRadius(2)
            .attenuation(Light.Attenuation.SMOOTH).highlight(.8f, 24).weightPhase("on").track(Light.Param.WEIGHT, "breath").build());
    }

    // ------------------------------------------------------------------------------------------------ geometry

    /** One of each primitive kind, animated; the last billboard is an explicit overlay drawn through walls. */
    private static void geometry() {
        Effects.register(id("geometry"), definition(1200, 20, CYAN));
        Effects.timeline(id("geometry"), Timeline.builder(1200)
            .oscillator("charge", Timeline.Wave.SAW, .5f, .5f, 60).oscillator("bob", Timeline.Wave.SINE, 0, .35f, 40).build());
        Emission neon = Emission.neon(CYAN).rim(WHITE, .6f, .15f).build();
        Effects.primitives(id("geometry"),
            Primitive.billboard(at(7, 3, 0), .9f).color(CYAN).track(Primitive.Param.Y, "bob").emission(Emission.plasma(CYAN).build()).build(),
            Primitive.streak(at(5.5, 1, 0), at(3.5, 5, 0), .45f).color(MAGENTA).emission(Emission.neon(MAGENTA).heat(.4f).build()).build(),
            Primitive.plane(at(1.2, 3, 0), 2.2f, 2.2f).orientation(180, 0).texture("vfxsample:textures/trails/runes.png")
                .color(JADE).spin(20).emission(Emission.builder().core(JADE, 2).coreWidth(1).mask(Emission.Mask.LUMINANCE)
                    .textureDetail(1).body(.3f).build()).build(),
            Primitive.disc(at(-1.8, 3, 0), 1.2f).color(GOLD).track(Primitive.Param.REVEAL, "charge")
                .emission(Emission.neon(GOLD).rim(WHITE, 1.5f, .1f).build()).build(),
            Primitive.ring(at(-1.8, .05, 0), 2.4f, .4f).color(CYAN).spin(45).emission(neon).build(),
            Primitive.column(at(-5, 0, 0), at(-5, 6, 0), .55f).taper(1, .1f).color(VIOLET)
                .emission(Emission.neon(VIOLET).heat(.5f).build()).build(),
            Primitive.billboard(at(-7.5, 3, 0), 1.4f).profile(Primitive.Profile.ACROSS).stretch(2.5f, .12f).color(AZURE)
                .emission(Emission.builder().core(WHITE, 1.6f).coreWidth(.4f).halo(AZURE, AZURE, .8f, 1).body(0)
                    .along(Trail.Curve.smoothPoints(0, 1, 0)).build()).build(),
            Primitive.billboard(at(0, 7, 0), .6f).color(EMBER).overlay().emission(Emission.neon(EMBER).build()).build());
    }

    // ------------------------------------------------------------------------------------------------ lighting

    /**
     * Emission and surface lighting in step, independently configurable: one oscillator ("pulse") drives the orb's
     * emission gain, its light's intensity and the ground ring's opacity. Left orb: a point light; right orb: the same
     * light with a source radius and a highlight (near-field response of a large emitter).
     */
    private static void lighting() {
        Effects.register(id("lighting"), definition(1200, 20, MAGENTA));
        Effects.timeline(id("lighting"), Timeline.builder(1200)
            .oscillator("pulse", Timeline.Wave.PULSE, .65f, .35f, 24)
            .oscillator("glow", Timeline.Wave.PULSE, 2.2f, 1.2f, 24).build());
        Emission orb = Emission.plasma(MAGENTA).heat(.7f).material(EnergyMaterial.plasma().build())
            .track(Emission.Param.GAIN, "pulse").bloom(.6f, .5f).build();
        Effects.primitives(id("lighting"),
            Primitive.billboard(at(4, 1.3, 0), 1.1f).color(MAGENTA).emission(orb).build(),
            Primitive.billboard(at(-4, 1.3, 0), 1.1f).color(MAGENTA).emission(orb).build(),
            Primitive.ring(at(4, .05, 0), 2.6f, .3f).color(MAGENTA).track(Primitive.Param.ALPHA, "pulse")
                .emission(Emission.neon(MAGENTA).build()).build(),
            Primitive.ring(at(-4, .05, 0), 2.6f, .3f).color(MAGENTA).track(Primitive.Param.ALPHA, "pulse")
                .emission(Emission.neon(MAGENTA).build()).build());
        Effects.lights(id("lighting"),
            Light.point(at(4, 1.3, 0)).color(MAGENTA).radius(10).track(Light.Param.INTENSITY, "glow").build(),
            Light.point(at(-4, 1.3, 0)).color(MAGENTA).radius(10).sourceRadius(1.1f).highlight(1.6f, 32)
                .track(Light.Param.INTENSITY, "glow").build());
    }

    // ------------------------------------------------------------------------------------------------ hero

    /**
     * HERO: a stellar-energy strike. Charge (0-70): a star condenses above the target, corona rings spin up, a runic
     * circle draws itself on the ground, plasma spirals in, the sky darkens and space twists. Release (70): impact cut
     * and flare. Strike (72-140): a plasma column falls with a filament beam, the ground blazes (source-radius light with
     * highlights), a shockwave ring and distortion run outward. After (140-200): embers, the rings cool, everything
     * fades. One oscillator ("throb") accelerates through the charge and drives emission, light and distortion together.
     */
    private static void hero() {
        Effects.register(id("hero"), definition(200, 48, AZURE).withPriority(Effects.Priority.HERO));
        Effects.timeline(id("hero"), Timeline.builder(200)
            .phase("charge", 0, 74, 20, 4).phase("strike", 70, 150, 2, 40).phase("after", 72, 200, 6, 60)
            .phase("circle", 6, 160, 10, 40)
            .track("grow", keyframe(0, .05f), keyframe(68, 1, Timeline.Easing.EASE_IN), keyframe(72, 1.4f, Timeline.Easing.OVERSHOOT),
                keyframe(90, .5f, Timeline.Easing.EASE_OUT))
            .track("rune", keyframe(6, 0), keyframe(60, 1, Timeline.Easing.EASE_IN_OUT))
            .track("energy", keyframe(0, .2f), keyframe(68, 1, Timeline.Easing.EASE_IN), keyframe(72, 1.6f), keyframe(110, 1),
                keyframe(150, .4f), keyframe(200, 0))
            .track("drop", keyframe(70, 0), keyframe(76, 1, Timeline.Easing.EASE_IN))
            .track("shock", keyframe(72, 1), keyframe(150, 30, Timeline.Easing.EASE_OUT))
            .track("twist", keyframe(0, 1), keyframe(68, 7, Timeline.Easing.EASE_IN))
            .oscillator("throb", Timeline.Wave.SINE, 1, .25f, 9, 0, "energy")
            .marker("impact", 72).build());
        Point star = at(0, 13, 0), ground = at(0, .05, 0);
        var plasma = EnergyMaterial.plasma().hot(WHITE, 2).track(EnergyMaterial.Param.HOT, "energy").build();
        var electric = EnergyMaterial.electric().build();
        Emission starCore = Emission.plasma(AZURE).core(WHITE, 5).heat(1).rim(0xffbfe8ff, 1.5f, .15f).material(plasma)
            .track(Emission.Param.GAIN, "throb").bloom(1, .7f).build();
        List<Primitive> list = new ArrayList<>();
        // The star.
        list.add(Primitive.billboard(star, 2.2f).color(AZURE).weightPhase("charge").track(Primitive.Param.SIZE, "grow")
            .emission(starCore).build());
        list.add(Primitive.billboard(star, 6).color(VIOLET).weightPhase("charge").track(Primitive.Param.SIZE, "grow")
            .emission(Emission.builder().coreWidth(0).body(0).halo(CYAN, VIOLET, .8f, 1).haloFalloff(Emission.Falloff.INVERSE_SQUARE)
                .material(EnergyMaterial.corona().build()).track(Emission.Param.GAIN, "throb").bloom(.6f, 1).build()).build());
        list.add(Primitive.ring(star, 4.4f, .35f).orientation(10, 75).color(CYAN).spin(160).weightPhase("charge")
            .track(Primitive.Param.SIZE, "grow").emission(Emission.neon(CYAN).rim(WHITE, 1.2f, .2f).material(electric).build()).build());
        list.add(Primitive.ring(star, 5.2f, .22f).orientation(-40, 60).color(VIOLET).spin(-110).arc(.75f).weightPhase("charge")
            .track(Primitive.Param.SIZE, "grow").emission(Emission.neon(VIOLET).heat(.4f).build()).build());
        // The runic circle drawing itself, then blazing at the strike.
        list.add(Primitive.ring(ground, 9, 2.2f).color(CYAN).spin(8).weightPhase("circle").track(Primitive.Param.REVEAL, "rune")
            .emission(Emission.builder().body(.25f).coreWidth(0).halo(CYAN, AZURE, .5f, .3f).rim(WHITE, 1.6f, .1f)
                .material(EnergyMaterial.runic().build()).track(Emission.Param.GAIN, "energy").bloom(.4f, .4f).build()).build());
        list.add(Primitive.ring(ground, 5.5f, .45f).color(VIOLET).spin(-30).weightPhase("circle").track(Primitive.Param.REVEAL, "rune")
            .emission(Emission.neon(VIOLET).track(Emission.Param.GAIN, "energy").build()).build());
        // The strike: a plasma column falling from the star.
        list.add(Primitive.column(star, ground, 1.8f).taper(.6f, 1.2f).segments(24).color(AZURE).weightPhase("strike")
            .track(Primitive.Param.REVEAL, "drop").emission(Emission.plasma(AZURE).core(WHITE, 4).heat(.9f).material(plasma)
                .track(Emission.Param.GAIN, "energy").bloom(.9f, .6f).build()).build());
        // Shockwave ring on the ground and the release flare.
        list.add(Primitive.ring(ground, 1, .6f).color(CYAN).weightPhase("after").track(Primitive.Param.SIZE, "shock")
            .emission(Emission.neon(CYAN).heat(.5f).rim(WHITE, 2, .3f).material(EnergyMaterial.builder()
                .layer(EnergyMaterial.layer(EnergyMaterial.Pattern.NOISE).scale(24, 1).evolve(2).amount(.6f).build()).build())
                .build()).build());
        // The release flare: the helper's layers, each weighted by the strike and swelling with the shock.
        for (var layer : Primitive.flareLayers(at(0, 1.5, 0), 1.6f, 0xffbfe8ff, 2.5f))
            list.add(layer.weightPhase("strike").build());
        Effects.primitives(id("hero"), list.toArray(Primitive[]::new));
        Beam strike = Beam.builder(star, ground).width(.6f, 4.5f).color(WHITE, CYAN).pulses(3, -2, 12).noise(.15f)
            .weightPhase("strike").track(Beam.Param.REVEAL, "drop")
            .emission(Emission.plasma(CYAN).heat(.7f).material(electric).build()).build();
        Effects.beams(id("hero"), strike);
        Effects.trails(id("hero"),
            Trail.path(star, Trail.Paths.helix(5, -10, 3, .8)).width(.4f).segments(64).gradient(WHITE, CYAN, VIOLET)
                .weightPhase("charge").emission(Emission.neon(CYAN).heat(.4f).material(plasma).build()).build(),
            Trail.path(star, Trail.Paths.helix(4, -10, 3, -.8)).width(.3f).segments(64).gradient(WHITE, VIOLET, INK)
                .weightPhase("charge").emission(Emission.neon(VIOLET).build()).build());
        Effects.lights(id("hero"),
            Light.point(star).color(CYAN).intensity(3).radius(26).sourceRadius(2.5f).weightPhase("charge")
                .track(Light.Param.WEIGHT, "grow").build(),
            Light.along(strike).color(CYAN).intensity(4).radius(16).sourceRadius(1.5f).highlight(1.5f, 36).build(),
            Light.point(at(0, 1.2, 0)).color(AZURE).intensity(5).radius(24).sourceRadius(3).highlight(2, 24)
                .attenuation(Light.Attenuation.SMOOTH).weightPhase("after").track(Light.Param.INTENSITY, "energy").build(),
            Light.ring(ground, 9, 2.4f).color(CYAN).intensity(2.5f).weightPhase("circle").track(Light.Param.WEIGHT, "rune").build());
        Effects.atmosphere(id("hero"), Atmosphere.builder().sky(0xff070a24, 0xff26306a, .7f).fog(0xff1a1f4a, .1f, 24, 170)
            .ambient(0xff6a7cff, .2f).weightPhase("charge").build());
        Effects.distortions(id("hero"),
            Distortion.builder(Distortion.Mode.VORTEX, ScreenRegion.sphere(star, 4, .5f)).strength(.5f).frequency(2).speed(1)
                .track(Distortion.Param.RADIUS, "twist").weightPhase("charge").chromatic(.3f).build(),
            Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(ground, 1, .22f)).strength(.95f)
                .track(Distortion.Param.RADIUS, "shock").weightPhase("after").frequency(1).speed(.4f).chromatic(.7f).build(),
            Distortion.builder(Distortion.Mode.HEAT, ScreenRegion.segment(star, ground, 3, .6f)).strength(.35f).frequency(4)
                .noise(.5f).weightPhase("strike").build());
        Effects.impactFrames(id("hero"),
            ImpactFrame.builder().palette(INK, 0xff9fd8ff, WHITE).threshold(.5f, .02f).contour(.9f).posterize(3).streaks(.85f)
                .timing(72, 3).build(),
            ImpactFrame.builder().palette(0xff060a22, VIOLET, CYAN, WHITE).threshold(.46f, .05f).contour(.35f).paletteMix(.7f)
                .intensity(.85f).timing(75, 6).build());
    }

    // ------------------------------------------------------------------------------------------------ commands

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        var command = Commands.literal("material");
        for (String name : DEMOS) command.then(Commands.literal(name).executes(ctx -> start(ctx.getSource(), name, 1)));
        command.then(Commands.literal("stress").then(Commands.argument("count", IntegerArgumentType.integer(1, 16))
            .executes(ctx -> start(ctx.getSource(), "corona", IntegerArgumentType.getInteger(ctx, "count")))));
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
        Vec3 center = player.position().add(forward.scale(name.equals("hero") ? 24 : 14));
        List<Effects.Handle> handles = new ArrayList<>();
        // Stress: a grid of complete stellar bodies (each 9 primitives, a light, materials and bloom).
        int columns = (int) Math.ceil(Math.sqrt(count));
        for (int i = 0; i < count; i++) {
            Vec3 offset = count == 1 ? Vec3.ZERO
                : side.scale((i % columns - (columns - 1) / 2.0) * 11).add(forward.scale((i / columns) * 11));
            Placement placement = Placement.at(center.add(offset), player.getYRot(), 0).withCaster(player);
            Effects.start(id(name), player.serverLevel(), placement).ifPresent(handles::add);
        }
        if (handles.isEmpty()) return 0;
        LIVE.put(player.getUUID(), handles);
        source.sendSuccess(() -> Component.translatable("vfxsample.material.started", name, handles.size()), false);
        source.sendSuccess(() -> Component.translatable("vfxsample.material.about." + name), false);
        return handles.size();
    }

    /** Client callbacks (screen grades and the camera of the hero), isolated from the common registration. */
    public static final class Client {
        private Client() {}

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(id("hero"), post -> {
                var t = post.timeline();
                float charge = t.weight("charge"), strike = t.weight("strike");
                post.vignette(0xff0a0c2a, .3f * charge);
                post.bloom(.35f * strike);
                post.aberration(.4f * strike * t.weight("after"));
                post.shake(.35f * strike * Math.max(0, 1 - (float) t.since("impact") / 30f));
                post.zoomBlur(.25f * strike * Math.max(0, 1 - (float) t.since("impact") / 15f));
            });
            dev.calamidade_awakening.api.v1.client.AddonLayers.film(id("hero"), film -> List.of(
                cyou.rimuru.rimulib.mc1211.client.api.FilmApi.sweep(0, 66, 12, (s, p, k) ->
                    cyou.rimuru.rimulib.mc1211.client.api.FilmApi.pose(s.aroundTarget(p, -14 + 10 * k, 4 + 6 * k, 26 - 4 * k), s.target(), 70f)),
                cyou.rimuru.rimulib.mc1211.client.api.FilmApi.cut(66, 82, (s, p, k) ->
                    cyou.rimuru.rimulib.mc1211.client.api.FilmApi.pose(s.aroundTarget(p, 6, 2.5, 18 + 3 * k), s.target(), 78f)),
                cyou.rimuru.rimulib.mc1211.client.api.FilmApi.sweep(82, 180, 16, (s, p, k) ->
                    cyou.rimuru.rimulib.mc1211.client.api.FilmApi.pose(s.aroundTarget(p, 8 - 18 * k, 7 + 8 * k, 24 + 4 * k), s.target(), 72f))));
        }
    }
}
