package example.vfxsample.emission;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.calamidade_awakening.api.v1.Beam;
import dev.calamidade_awakening.api.v1.EffectSource;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Placement;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Timeline.Easing;
import dev.calamidade_awakening.api.v1.Trail;
import example.vfxsample.emission.examples.EmissiveBeam;
import example.vfxsample.emission.examples.NeonCookie;
import example.vfxsample.emission.examples.NeonTrail;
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
 * Emission Laboratory (VFX Sample 1.15.1, engine 0.16.1): the shared emissive composition through the public API.
 * {@code /vfxsample emission <demo>} starts one effect 9 blocks ahead of the player, facing them. Comparison demos draw
 * <b>three identical copies</b> of the same procedural geometry side by side, with the same timing: left the 0.16.0
 * path (no {@link Emission}), center the emission, right the emission with selective bloom (or a named variant). The
 * same command at the same position and look repeats the same image, so day and night ({@code /time set}), quality
 * profiles (F8) and F7 page 4 counters compare directly.
 *
 * <ul>
 * <li>{@code neon}, {@code plasma}, {@code fire}, {@code dark}: saturated neon, white-hot plasma, textured fire, ink with
 * a violet rim (covering body);</li>
 * <li>{@code sharp}: legacy / sharp blade / soft glow with the same colors;</li>
 * <li>{@code gradients}: longitudinal and transverse gradients in linear light;</li>
 * <li>{@code mask}: animated emission masks (scrolling CHANNELS texture, LUMINANCE on an animated sprite sheet);</li>
 * <li>{@code sweep}: a procedural weapon sweep, asymmetric emission toward the tip;</li>
 * <li>{@code timeline}: emission parameters on timeline tracks (neon heating into white-hot plasma);</li>
 * <li>{@code beam}: legacy beam at intensity 4 / saturated emissive beam / white-hot beam with backdrop (both at
 * intensity 1.2: with an emission the core, body and halo intensities carry the energy);</li>
 * <li>{@code cookie}: legacy EMISSIVE projection at intensity 4 / emission at 4 / emission at 8 (cookie detail kept);</li>
 * <li>{@code combined}: emissive trail, emissive beam and an independent environmental light;</li>
 * <li>{@code example trail|beam|cookie}: the three compiled examples of the chapter;</li>
 * <li>{@code stress <count>}: emissive trails with bloom, 4 per instance;</li>
 * <li>{@code stop}.</li>
 * </ul>
 */
public final class EmissionLab {
    private EmissionLab() {}

    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("vfxsample", "emission_" + name); }

    static final String FIRE = "vfxsample:textures/trails/fire.png", INK = "vfxsample:textures/trails/ink.png",
        ELECTRIC = "vfxsample:textures/trails/electric.png", CHANNELS = "vfxsample:textures/trails/emission_channels.png",
        RUNES = "vfxsample:textures/lights/runas.png";
    /** Lateral spacing of the three columns, blocks (instance x: the player's right is negative x). */
    static final double COLUMN = 4.2;
    static final int DURATION = 1200;

    public static final List<String> DEMOS = List.of("neon", "plasma", "fire", "dark", "sharp", "gradients", "mask",
        "sweep", "timeline", "beam", "cookie", "combined");
    private static final Map<UUID, List<Effects.Handle>> LIVE = new HashMap<>();

    // ------------------------------------------------------------------------------------------- styles

    static final Emission NEON = NeonTrail.NEON;
    /** The neon without bloom (center column; the right column adds the selective bloom). */
    static final Emission NEON_PLAIN = Emission.builder().core(0xffff50d8, 3f).coreWidth(.35f).halo(0xffd040ff, 0xff5010c0, 1.2f, .9f)
        .body(.6f).along(Trail.Curve.points(1, .6f, 0)).backdrop(.35f).build();
    static final Emission PLASMA = Emission.plasma(0xff70d0ff).core(0xffffffff, 6).halo(0xff70d0ff, 0xff2040ff, 1.5f, 1)
        .body(.5f).along(Trail.Curve.points(1, .35f, 0)).backdrop(.2f).build();
    static final Emission PLASMA_BLOOM = Emission.plasma(0xff70d0ff).core(0xffffffff, 6).halo(0xff70d0ff, 0xff2040ff, 1.5f, 1)
        .body(.5f).along(Trail.Curve.points(1, .35f, 0)).backdrop(.2f).bloom(.8f, .6f).build();
    static final Emission FIRE_E = fire(false), FIRE_BLOOM = fire(true);
    static final Emission DARK = dark(false), DARK_BLOOM = dark(true);
    static final Emission SHARP = Emission.builder().core(0xffb0ffd0, 3).coreWidth(.5f).coreFalloff(Emission.Falloff.SHARP)
        .halo(0xff40ff90, 0xff008040, .9f, .25f).haloFalloff(Emission.Falloff.SHARP).whiteHot(.2f).backdrop(.3f).build();
    static final Emission SOFT = Emission.builder().core(0xffb0ffd0, 3).coreWidth(.25f).coreFalloff(Emission.Falloff.GAUSSIAN)
        .halo(0xff40ff90, 0xff008040, 1.2f, 1.2f).haloFalloff(Emission.Falloff.EXPONENTIAL).body(.6f).whiteHot(.2f)
        .backdrop(.15f).build();
    static final Emission GRADIENTS = Emission.builder().core(0xffffffff, 1.6f).halo(0xffffff80, 0xff8000ff, 1, .6f)
        .body(1.1f).gradient(0xffffe0e0, 0xffe0ffe0, 0xffe0e0ff).build();
    static final Emission GRADIENTS_ACROSS = Emission.builder().core(0xffffffff, 1.6f).halo(0xffffff80, 0xff8000ff, 1, .6f)
        .body(1.1f).gradient(0xffffe0e0, 0xffe0ffe0, 0xffe0e0ff).across(Trail.Curve.points(.2f, 1, .2f)).offset(-.3f).build();
    static final Emission CHANNELS_E = Emission.builder().core(0xffffffff, 4).coreWidth(.5f).halo(0xff60c0ff, 0xff4020ff, 1.6f, .7f)
        .body(.8f).mask(Emission.Mask.CHANNELS).whiteHot(.4f).bloom(.5f, .4f).build();
    static final Emission LUMINANCE_E = Emission.builder().core(0xffe0f0ff, 3).coreWidth(.4f).halo(0xff80c0ff, 0xff2050ff, 1.2f, .6f)
        .body(1).mask(Emission.Mask.LUMINANCE).whiteHot(.3f).build();
    static final Emission SWEEP = sweep(false), SWEEP_BLOOM = sweep(true);
    static final Emission HEAT = Emission.builder().core(0xffffffff, 1).coreWidth(.3f).halo(0xffff6030, 0xff801000, 1, .5f)
        .body(.8f).track(Emission.Param.CORE_INTENSITY, "core").track(Emission.Param.WHITE_HOT, "heat")
        .track(Emission.Param.HALO_SPREAD, "spread").track(Emission.Param.BLOOM, "bloom").bloom(.01f, .5f).build();
    static final Emission BEAM_NEON = Emission.builder().core(0xffff60e0, 2.5f).coreFalloff(Emission.Falloff.GAUSSIAN)
        .halo(0xffe040ff, 0xff4010c0, 1.1f, .6f).body(.5f).whiteHot(0).build();
    static final Emission BEAM_HOT = Emission.builder().core(0xffffffff, 4).coreFalloff(Emission.Falloff.GAUSSIAN)
        .halo(0xffff80e0, 0xff6010c0, 1.2f, .8f).body(.5f).whiteHot(.8f).backdrop(.2f).build();
    static final Emission COOKIE_E = NeonCookie.STYLE;

    static Emission fire(boolean bloom) {
        var b = Emission.builder().core(0xffffd070, 3).coreWidth(.4f).halo(0xffff8020, 0xffa01000, 1.3f, .7f).body(1.2f)
            .whiteHot(.45f).mask(Emission.Mask.LUMINANCE).gradient(0xffffffff, 0xffffb060, 0xffff5010)
            .along(Trail.Curve.points(1, .7f, .2f)).backdrop(.25f);
        return (bloom ? b.bloom(.5f, .4f) : b).build();
    }

    static Emission dark(boolean bloom) {
        var b = Emission.builder().halo(0xffb050ff, 0xff4010a0, 1.6f, .6f).body(0).mask(Emission.Mask.NONE)
            .across(Trail.Curve.points(1, .25f, 0, 0, 0, .25f, 1));
        return (bloom ? b.bloom(.6f, .3f) : b).build();
    }

    static Emission sweep(boolean bloom) {
        var b = Emission.builder().core(0xffffe0a0, 4).coreWidth(.3f).coreFalloff(Emission.Falloff.GAUSSIAN).offset(.7f)
            .across(Trail.Curve.points(.15f, .35f, 1)).halo(0xffffa030, 0xffc03000, 1.3f, .6f).body(.7f).whiteHot(.5f)
            .backdrop(.2f);
        return (bloom ? b.bloom(.6f, .4f) : b).build();
    }

    // ------------------------------------------------------------------------------------------- registration

    /** Common constructor: every lab effect and the three compiled examples. */
    public static void register() {
        NeonTrail.register();
        EmissiveBeam.register();
        NeonCookie.register();
        loop("neon", style(0xffff40d0, 0xffc030ff, 2.5f, "soft"), null, NEON, NEON_PLAIN);
        loop("plasma", style(0xffffffff, 0xff2050ff, 2.5f, "soft"), null, PLASMA_BLOOM, PLASMA);
        loop("fire", style(0xffffe080, 0xa0a01000, 2, FIRE), null, FIRE_BLOOM, FIRE_E);
        loop("dark", ink(), null, DARK_BLOOM, DARK);
        loop("sharp", style(0xff40ff90, 0xff10a060, 2, "soft").softness(.1f), null, SOFT, SHARP);
        loop("gradients", style3(0xffff2020, 0xff20ff20, 0xff2020ff, 1.6f), null, GRADIENTS_ACROSS, GRADIENTS);
        loop("mask", style(0xffd0e8ff, 0xff3060ff, 1.6f, CHANNELS).uvScroll(-2).mapping(Trail.Mapping.REPEAT).uvScale(.5f, 1),
            style(0xffd0e8ff, 0xff3060ff, 1.6f, ELECTRIC).frames(4, 16).mapping(Trail.Mapping.REPEAT_FROM_HEAD),
            CHANNELS_E, LUMINANCE_E);
        sweepDemo();
        timelineDemo();
        beamDemo();
        cookieDemo();
        combinedDemo();
        def(id("stress"), 400, 5);
        Effects.trails(id("stress"), orbit(1.4, 0, 1.3, 0xffff40d0), orbit(2.0, 40, -1, 0xff40d0ff),
            orbit(2.6, -35, .8, 0xffffa030), orbit(3.2, 70, -.6, 0xff40ff90));
    }

    private static void def(ResourceLocation id, int ticks, double radius) {
        Effects.register(id, new Effects.Definition(ticks, radius, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE,
            null, null).withRange(160));
    }

    private static Trail.Builder style(int head, int tail, float intensity, String texture) {
        var b = Trail.motion(Point.center()).width(.32f).lifetime(18).maxSamples(96).taper(0, 1)
            .gradient(head, tail, tail & 0x00ffffff).intensity(intensity).softness(.35f);
        return "soft".equals(texture) ? b : b.texture(texture).mapping(Trail.Mapping.REPEAT).uvScroll(2);
    }

    private static Trail.Builder style3(int a, int b, int c, float intensity) {
        return Trail.motion(Point.center()).width(.4f).lifetime(22).maxSamples(96).gradient(a, b, c).intensity(intensity)
            .softness(.35f);
    }

    private static Trail.Builder ink() {
        return Trail.motion(Point.center()).width(.5f).lifetime(22).maxSamples(96).texture(INK).mapping(Trail.Mapping.REPEAT)
            .blend(Trail.Blend.ALPHA).gradient(0xff100818, 0xd0201030, 0x00201030).softness(.5f);
    }

    /** The column's loop: a slanted figure-eight in the plane facing the player, 2.5 s per turn. */
    static Trail.Motion loopMotion(double column) {
        return (t, out) -> {
            double a = t.localAge() / 20.0 * Math.TAU / 2.5;
            out[0] = column + 1.3 * Math.sin(a);
            out[1] = 2.0 + .9 * Math.sin(2 * a);
            out[2] = .25 * Math.cos(a);
        };
    }

    /**
     * Three identical loops, same builder settings and timing: left (player's view) the 0.16.0 path, center
     * {@code center}, right {@code right}. {@code alt}, when set, gives the center column its own builder (the mask
     * demo's animated sheet). Builders are mutable: each column is built in turn from the same settings.
     */
    private static void loop(String name, Trail.Builder base, Trail.Builder alt, Emission right, Emission center) {
        ResourceLocation id = id(name);
        def(id, DURATION, 8);
        // Instance x is the instance's left; the instance faces the player, so -x is the player's left.
        Trail left = base.motion(loopMotion(-COLUMN)).build();
        Trail mid = (alt == null ? base : alt).motion(loopMotion(0)).emission(center).build();
        Trail rgt = base.motion(loopMotion(COLUMN)).emission(right).build();
        Effects.trails(id, left, mid, rgt);
    }

    private static void sweepDemo() {
        ResourceLocation id = id("sweep");
        def(id, DURATION, 8);
        Trail[] trails = new Trail[3];
        Emission[] styles = {null, SWEEP, SWEEP_BLOOM};
        for (int i = 0; i < 3; i++) {
            double x = (i - 1) * COLUMN; // player's left (legacy) to right
            Trail.Builder b = Trail.blade(Point.center(), swing(x, .4), swing(x, 3.0)).lifetime(10).sampling(.05f, 0)
                .smoothing(4).maxSamples(128).gradient(0xffffe0a0, 0xffff8020, 0x00c02000).alpha(Trail.Curve.points(1, .8f, 0))
                .intensity(1.8f).softness(.2f);
            if (styles[i] != null) b.emission(styles[i]);
            trails[i] = b.build();
        }
        Effects.trails(id, trails);
    }

    /** A point at {@code distance} along a blade that swings 200 degrees every 1.5 s, then rests 0.5 s. */
    static Trail.Motion swing(double x, double distance) {
        return (t, out) -> {
            double c = (t.localAge() % 40) / 30.0;
            double k = Math.clamp(c, 0, 1);
            k = k * k * (3 - 2 * k);
            double a = Math.toRadians(190 - 200 * k);
            out[0] = x + distance * Math.cos(a) * .55;
            out[1] = 1.2 + distance * Math.sin(a) * .8;
            out[2] = -distance * Math.cos(a) * .35;
        };
    }

    private static void timelineDemo() {
        ResourceLocation id = id("timeline");
        def(id, 200, 8);
        Effects.timeline(id, Timeline.builder(200)
            .track("core", keyframe(0, .8f), keyframe(120, 8f, Easing.SMOOTH), keyframe(200, 8f))
            .track("heat", keyframe(0, 0f), keyframe(60, 0f), keyframe(140, 1f, Easing.SMOOTH), keyframe(200, 1f))
            .track("spread", keyframe(0, .2f), keyframe(120, 1.4f, Easing.SMOOTH), keyframe(200, 1.4f))
            .track("bloom", keyframe(0, 0f), keyframe(80, 0f), keyframe(160, 1f, Easing.SMOOTH), keyframe(200, 1f)).build());
        Effects.trails(id, Trail.motion(Point.center()).motion(loopMotion(0)).width(.4f).lifetime(18).maxSamples(96)
            .taper(0, 1).gradient(0xffff8040, 0xffc02000, 0x00800000).softness(.35f).emission(HEAT).build());
    }

    private static void beamDemo() {
        ResourceLocation id = id("beam");
        def(id, DURATION, 16);
        Effects.beams(id,
            Beam.builder(Point.center(-COLUMN, 0, 0), Point.center(-COLUMN, 12, 0)).width(.25f, 1.4f).color(0xffffffff, 0xffff40d0)
                .intensity(4).pulses(2, -1, 4).build(),
            Beam.builder(Point.center(0, 0, 0), Point.center(0, 12, 0)).width(.25f, 1.4f).color(0xffffffff, 0xffff40d0)
                .intensity(1.2f).pulses(2, -1, 4).emission(BEAM_NEON).build(),
            Beam.builder(Point.center(COLUMN, 0, 0), Point.center(COLUMN, 12, 0)).width(.25f, 1.4f).color(0xffffffff, 0xffff40d0)
                .intensity(1.2f).pulses(2, -1, 4).emission(BEAM_HOT).build());
    }

    private static void cookieDemo() {
        ResourceLocation id = id("cookie");
        def(id, DURATION, 16);
        Effects.lights(id,
            cookie(-COLUMN, 4, null), cookie(0, 4, COOKIE_E), cookie(COLUMN, 8, COOKIE_E));
    }

    private static Light cookie(double x, float intensity, Emission e) {
        var b = Light.projector(Point.center(x, 6, 0), 3.6f, 3.6f).cookie(RUNES).color(0xff40e0ff).intensity(intensity)
            .radius(10).blend(Light.Blend.EMISSIVE).priority(Light.Priority.CRITICAL);
        if (e != null) b.emission(e);
        return b.build();
    }

    private static void combinedDemo() {
        ResourceLocation id = id("combined");
        def(id, DURATION, 16);
        Effects.trails(id, Trail.blade(Point.center(), swing(0, .4), swing(0, 3.0)).lifetime(10).sampling(.05f, 0)
            .smoothing(4).maxSamples(128).gradient(0xffffe0a0, 0xffff8020, 0x00c02000).alpha(Trail.Curve.points(1, .8f, 0))
            .intensity(1.8f).softness(.2f).emission(SWEEP_BLOOM).build());
        Effects.beams(id, Beam.builder(Point.center(-3, 0, 1), Point.center(-3, 12, 1)).width(.25f, 1.4f)
            .color(0xffffffff, 0xff30ff80).intensity(1.3f).pulses(2, -1, 4).emission(EmissiveBeam.STYLE).build());
        // Environmental light stays independent: one point light near the blade, the beam's light along it.
        Effects.lights(id, Light.point(Point.center(0, 2, 0)).color(0xffffa040).intensity(1.6f).radius(6).build(),
            Light.segment(Point.center(-3, 0, 1), Point.center(-3, 12, 1)).color(0xff30ff80).intensity(1.2f).radius(5).build());
    }

    static Trail orbit(double radius, double tilt, double turns, int color) {
        double c = Math.cos(Math.toRadians(tilt)), sn = Math.sin(Math.toRadians(tilt));
        return Trail.motion(Point.center(0, 1.5, 0)).motion((t, out) -> {
                double a = t.localAge() / 20.0 * Math.TAU * turns;
                double x = radius * Math.cos(a), z = radius * Math.sin(a);
                out[0] = x; out[1] = z * sn; out[2] = z * c;
            }).width(.28f).lifetime(16).gradient(color, color, color & 0x00ffffff).taper(0, 1)
            .emission(Emission.neon(color).core(color, 2.5f).halo(color, color, 1, .7f).bloom(.5f, .4f).build()).build();
    }

    // ------------------------------------------------------------------------------------------- commands

    /** {@code /vfxsample emission ...} */
    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        var root = Commands.literal("emission");
        for (String demo : DEMOS) root.then(Commands.literal(demo).executes(ctx -> scene(ctx.getSource(), id(demo), demo)));
        root.then(Commands.literal("example")
            .then(Commands.literal("trail").executes(ctx -> scene(ctx.getSource(), NeonTrail.ID, "example_trail")))
            .then(Commands.literal("beam").executes(ctx -> scene(ctx.getSource(), EmissiveBeam.ID, "example_beam")))
            .then(Commands.literal("cookie").executes(ctx -> scene(ctx.getSource(), NeonCookie.ID, "example_cookie"))));
        var count = Commands.argument("count", IntegerArgumentType.integer(4, 192))
            .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(List.of("16", "64", "128"), b));
        count.executes(ctx -> stress(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "count")));
        root.then(Commands.literal("stress").then(count));
        root.then(Commands.literal("list").executes(ctx -> {
            ctx.getSource().sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.emission.list",
                "emission demos: %s; example trail|beam|cookie; stress <count>; stop", String.join(", ", DEMOS)), false);
            return DEMOS.size();
        }));
        root.then(Commands.literal("stop").executes(ctx -> {
            int k = stop(ctx.getSource().getPlayerOrException().getUUID());
            ctx.getSource().sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.emission.stopped",
                "emission lab: %s instances stopped", k), false);
            return k;
        }));
        return root;
    }

    private static Vec3 ahead(ServerPlayer player, double distance) {
        Vec3 look = player.getLookAngle().multiply(1, 0, 1);
        if (look.lengthSqr() < 1e-4) look = new Vec3(0, 0, 1);
        return player.position().add(look.normalize().scale(distance));
    }

    private static int scene(CommandSourceStack source, ResourceLocation id, String name) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        stop(player.getUUID());
        double distance = name.equals("beam") || name.equals("cookie") || name.equals("combined") || name.startsWith("example") ? 12 : 9;
        var h = Effects.start(id, player.serverLevel(), Placement.at(ahead(player, distance), player.getYRot() + 180, 0)
            .withCaster(player).withSource(EffectSource.script()));
        h.ifPresent(handle -> LIVE.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(handle));
        source.sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.emission." + name,
            "emission " + name), false);
        return h.isPresent() ? 1 : 0;
    }

    private static int stress(CommandSourceStack source, int count) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        stop(player.getUUID());
        int instances = (count + 3) / 4;
        Vec3 center = ahead(player, 24);
        int ok = 0;
        for (int i = 0; i < instances; i++) {
            Vec3 at = center.add((i % 8 - 3.5) * 4.5, 0, (i / 8 - 2.5) * 4.5);
            var h = Effects.start(id("stress"), player.serverLevel(), Placement.at(at, player.getYRot() + 180, 0)
                .withSource(EffectSource.script()));
            h.ifPresent(handle -> LIVE.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(handle));
            if (h.isPresent()) ok++;
        }
        int k = ok;
        source.sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.emission.stress",
            "emission stress: %s instances, %s emissive trails with bloom; F7 page 4 shows the trail and glow counters", k, k * 4), false);
        return ok;
    }

    /** Ends the player's lab instances. */
    public static int stop(UUID player) {
        int k = 0;
        var list = LIVE.remove(player);
        if (list != null) for (var h : list) if (h.stop()) k++;
        return k;
    }

    /** Server shutdown. */
    public static void clear() { LIVE.clear(); }
}
