package example.vfxsample.surface;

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
 * Surface FX Laboratory (VFX Sample 1.16.4, engine 0.16.7 Experimental): temporary surface effects projected onto the
 * world with the public {@link Decal} API — scorch marks that cool, luminous slash marks, animated ritual circles with
 * the sample's own textures, spreading frost, emissive fissures, projection on ground, walls, ceilings and uneven
 * terrain, expanding shock rings, natural terrain destruction with independent residue, a HERO attack and a bounded
 * stress. Every look is public API: no sample-specific shader, no block is changed by a decal, no light source is
 * created by one (the lights here are explicit {@link Light}s sharing the decals' timeline tracks).
 *
 * <p>Commands: {@code /vfxsample surface scorch|slash|runes|frost|cracks|projection|shockwave|aftermath|hero|stress
 * <n>|stop}. Effects appear 10 blocks ahead (16 for the hero, aftermath and projection), oriented to the player's view.
 * {@code projection} is best tried facing a wall with an overhang above you; {@code aftermath} carves a small natural
 * crater through the Terrain API (undo with {@code /calamidade terrain undo}).
 */
public final class SurfaceLab {
    private SurfaceLab() {}

    private static final List<String> DEMOS = List.of("scorch", "slash", "runes", "frost", "cracks", "projection",
        "shockwave", "aftermath", "hero");
    private static final Map<UUID, List<Effects.Handle>> LIVE = new HashMap<>();
    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("vfxsample", "surface_" + name); }

    static final String SIGIL = "vfxsample:textures/decal/sigil.png", CLAW = "vfxsample:textures/decal/claw.png",
        GLYPHS = "vfxsample:textures/decal/glyph_sheet.png";
    static final int EMBER = 0xffff6a1c, MAGMA = 0xffff3a0a, GOLD = 0xffffb43c, CYAN = 0xff3fd8ff, AZURE = 0xff2a6bff,
        VIOLET = 0xff8a45ff, MAGENTA = 0xffff3fc8, ICE = 0xffbff6ff, JADE = 0xff2dffa6, WHITE = 0xffffffff,
        SOOT = 0xff2a1a12, CHAR = 0xff140c08, INK = 0xff0b0818;

    private static Effects.Definition definition(int duration, double radius, int color) {
        return new Effects.Definition(duration, radius, color, Effects.Shape.NONE, Effects.Material.NONE, null, null).withRange(160);
    }

    private static Effects.Definition impact(int duration, double radius, int color, int tick, float shake) {
        return new Effects.Definition(duration, radius, color, Effects.Shape.NONE, Effects.Material.NONE, null, null,
            new Effects.Impact(tick, 6, shake, Effects.ImpactStyle.TINTED_FLASH)).withRange(160);
    }

    private static Point at(double x, double y, double z) { return Point.center(x, y, z); }

    public static void register() {
        scorch();
        slash();
        runes();
        frost();
        cracks();
        projection();
        shockwave();
        aftermath();
        hero();
        stress();
    }

    // ------------------------------------------------------------------------------------------------ scorch

    /**
     * A blast scorch: a dark burn multiplied into the ground with ember speckles that cool from orange to deep red over
     * 10 s; the instance lasts 5 s, the scorch stays 45 s after it (aftermath). The light is an explicit Light on the
     * same "heat" track: the decal itself never lights anything.
     */
    private static void scorch() {
        Effects.register(id("scorch"), impact(100, 10, EMBER, 10, .3f));
        Effects.timeline(id("scorch"), Timeline.builder(100).marker("impact", 10)
            .track("heat", keyframe(10, 1), keyframe(100, 0, Timeline.Easing.EASE_OUT)).build());
        Effects.decals(id("scorch"),
            Decal.ground(Point.center(), 5).pattern(Decal.Pattern.SCORCH).blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.9f)
                .glow(EMBER, 3).cooling(200, 0xff5a0a02).patternScale(1.2f, .6f).startAt("impact").fade(3, 200)
                .persist(900).build(),
            Decal.ground(Point.center(), 2.2f).pattern(Decal.Pattern.SOLID).blend(Decal.Blend.MULTIPLY).color(CHAR).alpha(.7f)
                .softness(.9f).startAt("impact").fade(2, 200).persist(900).build());
        Effects.lights(id("scorch"), Light.point(at(0, .8, 0)).color(EMBER).intensity(3).radius(10)
            .track(Light.Param.WEIGHT, "heat").build());
        Effects.primitives(id("scorch"), Primitive.billboard(at(0, 1, 0), 2.5f).color(EMBER)
            .emission(Emission.plasma(EMBER).core(WHITE, 3).heat(.7f).build()).track(Primitive.Param.WEIGHT, "heat").build());
    }

    // ------------------------------------------------------------------------------------------------ slash

    /**
     * Weapon marks: two luminous cuts drawn across the ground in 6 ticks (LINEAR reveal with a hot front), a claw
     * texture burnt into the ground ahead and a slash on the wall in front (if there is one), all cooling from white-cyan
     * to deep blue and staying 10 s after the swing.
     */
    private static void slash() {
        Effects.register(id("slash"), definition(80, 12, CYAN));
        Effects.timeline(id("slash"), Timeline.builder(80).marker("cut", 6).phase("swing", 0, 16, 2, 6)
            .track("draw", keyframe(6, 0), keyframe(12, 1, Timeline.Easing.EASE_OUT))
            .track("draw2", keyframe(10, 0), keyframe(16, 1, Timeline.Easing.EASE_OUT)).build());
        Decal.Builder cut = Decal.span(at(-4, 0, -2), at(4, 0, 6), 1.4f).pattern(Decal.Pattern.SLASH).blend(Decal.Blend.ADDITIVE)
            .color(CYAN).alpha(.35f).glow(WHITE, 4).cooling(70, AZURE).reveal(Decal.Reveal.LINEAR, 2).track(Decal.Param.REVEAL, "draw")
            .startAt("cut").fade(1, 60).persist(200).depth(2.5f);
        Effects.decals(id("slash"),
            cut.build(),
            Decal.span(at(4, 0, -2), at(-4, 0, 6), 1.2f).pattern(Decal.Pattern.SLASH).blend(Decal.Blend.ADDITIVE).color(CYAN)
                .alpha(.35f).glow(WHITE, 4).cooling(70, AZURE).reveal(Decal.Reveal.LINEAR, 2).track(Decal.Param.REVEAL, "draw2")
                .startAt(10).fade(1, 60).persist(200).depth(2.5f).build(),
            Decal.at(at(0, 0, 9), 4, 5).texture(CLAW).blend(Decal.Blend.MULTIPLY).color(0xff201018).glow(MAGENTA, 2.5f)
                .cooling(90, 0xff400818).reveal(Decal.Reveal.LINEAR, 1.5f).track(Decal.Param.REVEAL, "draw").startAt("cut")
                .fade(1, 80).persist(300).build(),
            Decal.wall(at(0, 1.6, 6), 5, 2.4f).pattern(Decal.Pattern.SLASH).roll(110).blend(Decal.Blend.ADDITIVE).color(CYAN)
                .alpha(.3f).glow(WHITE, 3.5f).cooling(70, AZURE).depth(6).normalFilter(.5f).reveal(Decal.Reveal.LINEAR, 2)
                .track(Decal.Param.REVEAL, "draw").startAt("cut").fade(1, 60).persist(200).build());
        Effects.primitives(id("slash"), Primitive.streak(at(-4, .3, -2), at(4, .3, 6), .35f).color(ICE).weightPhase("swing")
            .emission(Emission.neon(CYAN).core(WHITE, 3).build()).track(Primitive.Param.REVEAL, "draw").build());
        Effects.lights(id("slash"), Light.segment(at(-4, .6, -2), at(4, .6, 6)).color(CYAN).intensity(2.5f).radius(5)
            .weightPhase("swing").build());
    }

    // ------------------------------------------------------------------------------------------------ runes

    /**
     * A ritual circle traced around its center in 2 s (ANGULAR reveal) and turning, with an EnergyMaterial on its glow,
     * the sample's original sigil texture turning the other way inside it and four animated glyph sheets around it.
     */
    private static void runes() {
        Effects.register(id("runes"), definition(300, 12, VIOLET));
        Effects.timeline(id("runes"), Timeline.builder(300).phase("ritual", 0, 300, 10, 40)
            .track("trace", keyframe(0, 0), keyframe(40, 1, Timeline.Easing.SMOOTH))
            .oscillator("throb", Timeline.Wave.SINE, .25f, .85f, 30).build());
        List<Decal> decals = new ArrayList<>();
        decals.add(Decal.ground(Point.center(), 6).pattern(Decal.Pattern.RUNES).blend(Decal.Blend.ADDITIVE).color(VIOLET).alpha(.35f)
            .glow(VIOLET, 2.5f).material(EnergyMaterial.runic().build()).spin(14).reveal(Decal.Reveal.ANGULAR, 2.5f)
            .track(Decal.Param.REVEAL, "trace").track(Decal.Param.INTENSITY, "throb").weightPhase("ritual").fade(6, 30).build());
        decals.add(Decal.ground(Point.center(), 3.4f).texture(SIGIL).blend(Decal.Blend.ADDITIVE).color(GOLD).alpha(.55f)
            .glow(GOLD, 2).spin(-30).reveal(Decal.Reveal.RADIAL, 1.5f).track(Decal.Param.REVEAL, "trace").weightPhase("ritual")
            .fade(6, 30).build());
        for (int k = 0; k < 4; k++) {
            double a = Math.PI / 4 + k * Math.PI / 2;
            decals.add(Decal.ground(at(Math.cos(a) * 8, 0, Math.sin(a) * 8), 1.3f).texture(GLYPHS).frames(4, 6)
                .blend(Decal.Blend.ADDITIVE).color(CYAN).alpha(.6f).glow(CYAN, 2).weightPhase("ritual").startAt(10 + k * 6)
                .fade(8, 30).build());
        }
        Effects.decals(id("runes"), decals.toArray(Decal[]::new));
        Effects.lights(id("runes"), Light.ring(at(0, .3, 0), 6, 2).color(VIOLET).intensity(1.6f).weightPhase("ritual")
            .track(Light.Param.WEIGHT, "throb").build());
    }

    // ------------------------------------------------------------------------------------------------ frost

    /** Frost that spreads outward over 3 s (RADIAL reveal with a cold front) and grows, then melts away 30 s later. */
    private static void frost() {
        Effects.register(id("frost"), definition(200, 12, ICE));
        Effects.timeline(id("frost"), Timeline.builder(200).phase("cold", 0, 200, 4, 60)
            .track("spread", keyframe(0, 0), keyframe(60, 1, Timeline.Easing.EASE_OUT))
            .track("grow", keyframe(0, .45f), keyframe(60, 1, Timeline.Easing.EASE_OUT)).build());
        Effects.decals(id("frost"),
            Decal.ground(Point.center(), 9).pattern(Decal.Pattern.FROST).blend(Decal.Blend.ALPHA).color(0xffd8f4ff).alpha(.8f)
                .glow(ICE, .5f).patternScale(1.5f, .7f).depth(3).normalFilter(.15f).reveal(Decal.Reveal.RADIAL, 1.2f)
                .track(Decal.Param.REVEAL, "spread").track(Decal.Param.SIZE, "grow").fade(2, 120).persist(600).build());
        Effects.lights(id("frost"), Light.point(at(0, 1.5, 0)).color(ICE).intensity(1.4f).radius(12).weightPhase("cold").build());
    }

    // ------------------------------------------------------------------------------------------------ cracks

    /**
     * Ground that splits: dark fissures open from the center (RADIAL reveal with a molten front) and cool over 13 s;
     * beside them, energy fissures whose glow comes from an Emission with a plasma EnergyMaterial.
     */
    private static void cracks() {
        Effects.register(id("cracks"), impact(160, 14, MAGMA, 8, .4f));
        Effects.timeline(id("cracks"), Timeline.builder(160).marker("impact", 8)
            .track("open", keyframe(8, 0), keyframe(22, 1, Timeline.Easing.EASE_OUT))
            .track("heat", keyframe(8, 1), keyframe(160, 0)).build());
        Effects.decals(id("cracks"),
            Decal.ground(Point.center(), 7).pattern(Decal.Pattern.CRACKS).blend(Decal.Blend.MULTIPLY).color(CHAR).alpha(.95f)
                .glow(MAGMA, 4).cooling(260, 0xff4a0800).patternScale(1, .7f).depth(3).normalFilter(.1f)
                .reveal(Decal.Reveal.RADIAL, 3).track(Decal.Param.REVEAL, "open").startAt("impact").fade(1, 160).persist(900).build(),
            Decal.ground(at(9, 0, 3), 4).pattern(Decal.Pattern.CRACKS).blend(Decal.Blend.ADDITIVE).color(AZURE).alpha(.25f)
                .emission(Emission.plasma(CYAN).core(CYAN, 3).material(EnergyMaterial.plasma().hot(WHITE, 1).build()).build())
                .patternScale(1.4f, .5f).reveal(Decal.Reveal.RADIAL, 2).track(Decal.Param.REVEAL, "open").startAt("impact")
                .fade(1, 60).build());
        Effects.lights(id("cracks"), Light.point(at(0, .6, 0)).color(MAGMA).intensity(2.5f).radius(9)
            .track(Light.Param.WEIGHT, "heat").build());
    }

    // ------------------------------------------------------------------------------------------------ projection

    /**
     * Projection on every surface: runes on the ground, the sigil on the wall ahead (within 16 blocks), frost on the
     * ceiling above (if there is one), a scorch over uneven terrain (normal filter 0, deep box) and a slash crossing
     * it; the normal filter keeps the ground decals off walls and the wall decal off the floor. The wall sigil is the
     * one {@link Decal.Receivers#PROJECTED} decal of the lab: a light-like projection that also paints whoever walks
     * in front of the wall (every other decal is surface-locked: mobs and blocks placed later only hide it).
     */
    private static void projection() {
        Effects.register(id("projection"), definition(400, 24, GOLD));
        Effects.timeline(id("projection"), Timeline.builder(400).phase("show", 0, 400, 10, 40).build());
        Effects.decals(id("projection"),
            Decal.ground(at(0, 0, 4), 2.5f).pattern(Decal.Pattern.RUNES).blend(Decal.Blend.ADDITIVE).color(GOLD).alpha(.4f)
                .glow(GOLD, 2).spin(20).weightPhase("show").build(),
            Decal.wall(at(0, 2, 8), 6, 6).texture(SIGIL).blend(Decal.Blend.ADDITIVE).color(CYAN).alpha(.6f).glow(CYAN, 2)
                .depth(8).normalFilter(.5f).receivers(Decal.Receivers.PROJECTED).weightPhase("show").build(),
            Decal.ceiling(at(0, 3.5, 2), 3).pattern(Decal.Pattern.FROST).color(0xffd8f4ff).alpha(.85f).glow(ICE, .4f)
                .depth(3).weightPhase("show").build(),
            Decal.ground(at(0, 0, 16), 7).pattern(Decal.Pattern.SCORCH).blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.85f)
                .glow(EMBER, 1.5f).depth(6).normalFilter(0).weightPhase("show").build(),
            Decal.span(at(-7, 0, 12), at(7, 0, 20), 1.6f).pattern(Decal.Pattern.SLASH).blend(Decal.Blend.ADDITIVE).color(MAGENTA)
                .alpha(.3f).glow(MAGENTA, 3).depth(6).normalFilter(0).weightPhase("show").build());
    }

    // ------------------------------------------------------------------------------------------------ shockwave

    /**
     * Expanding surface rings: two RING decals ride the same "radius" tracks as a light ring and a screen shockwave,
     * over a scorch that stays.
     */
    private static void shockwave() {
        Effects.register(id("shockwave"), impact(120, 28, GOLD, 6, .6f));
        Effects.timeline(id("shockwave"), Timeline.builder(120).marker("impact", 6).phase("wave", 6, 60, 2, 20)
            .track("radius", keyframe(6, .5f), keyframe(46, 22, Timeline.Easing.EASE_OUT))
            .track("radius2", keyframe(12, .5f), keyframe(56, 15, Timeline.Easing.EASE_OUT)).build());
        Effects.decals(id("shockwave"),
            Decal.ground(Point.center(), 1).pattern(Decal.Pattern.RING).blend(Decal.Blend.ADDITIVE).color(GOLD).alpha(.5f)
                .glow(GOLD, 3.5f).patternScale(1, .7f).depth(4).normalFilter(.1f).track(Decal.Param.SIZE, "radius")
                .weightPhase("wave").build(),
            Decal.ground(Point.center(), 1).pattern(Decal.Pattern.RING).blend(Decal.Blend.ADDITIVE).color(WHITE).alpha(.3f)
                .glow(ICE, 2).patternScale(1, .9f).depth(4).normalFilter(.1f).track(Decal.Param.SIZE, "radius2")
                .weightPhase("wave").build(),
            Decal.ground(Point.center(), 4).pattern(Decal.Pattern.SCORCH).blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.8f)
                .glow(EMBER, 2).cooling(160, 0xff5a0a02).startAt("impact").fade(2, 160).persist(600).build());
        Point ground = at(0, .2, 0);
        Effects.lights(id("shockwave"), Light.ring(ground, 1, 3).color(GOLD).intensity(2.5f).track(Light.Param.RADIUS, "radius")
            .weightPhase("wave").build());
        Effects.distortions(id("shockwave"), Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(ground, 1, .25f))
            .strength(.7f).track(Distortion.Param.RADIUS, "radius").weightPhase("wave").frequency(1).speed(.4f).chromatic(.3f).build());
    }

    // ------------------------------------------------------------------------------------------------ aftermath

    /**
     * Natural destruction with independent residue: a short (3 s) strike carves a small crater through the Terrain API
     * without heat, burn or fill (the walls stay the natural material); the scorch and glowing cracks are decals that
     * stay a minute after the effect instance is gone.
     */
    private static void aftermath() {
        Effects.register(id("aftermath"), impact(60, 16, EMBER, 8, .6f));
        Effects.timeline(id("aftermath"), Timeline.builder(60).marker("impact", 8).phase("flash", 8, 40, 1, 20).build());
        Effects.terrain(id("aftermath"), TerrainEdit.carve(TerrainShape.crater(8, 4).profile(2).rough(.8f, 3))
            .commitAt("impact").noHeat().build());
        Effects.decals(id("aftermath"),
            Decal.ground(Point.center(), 12).pattern(Decal.Pattern.SCORCH).blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.85f)
                .glow(EMBER, 2).cooling(300, 0xff5a0a02).depth(7).normalFilter(0).acquireExposed().startAt("impact").fade(2, 300).persist(1200).build(),
            Decal.ground(Point.center(), 11).pattern(Decal.Pattern.CRACKS).blend(Decal.Blend.MULTIPLY).color(CHAR).alpha(.9f)
                .glow(MAGMA, 3.5f).cooling(400, 0xff4a0800).patternScale(1.2f, .6f).depth(7).normalFilter(0)
                .acquireExposed().startAt("impact").fade(2, 300).persist(1200).build());
        Effects.lights(id("aftermath"), Light.point(at(0, 1, 0)).color(EMBER).intensity(3).radius(14).weightPhase("flash").build());
    }

    // ------------------------------------------------------------------------------------------------ hero

    /**
     * The HERO attack: a ritual circle is traced, a helix lance descends, and at the strike an impact frame, a
     * shockwave ring (decal, light and distortion on one track), glowing cracks with an energy material, a scorch and
     * three scars that stay a minute after the 13-second instance.
     */
    private static void hero() {
        int strike = 60;
        Effects.register(id("hero"), impact(260, 40, CYAN, strike, 1).withPriority(Effects.Priority.HERO));
        Effects.timeline(id("hero"), Timeline.builder(260)
            .phase("charge", 0, strike, 10, 2).phase("lance", 40, strike + 20, 6, 14).phase("after", strike, 260, 2, 120)
            .marker("strike", strike)
            .track("trace", keyframe(0, 0), keyframe(45, 1, Timeline.Easing.SMOOTH))
            .track("radius", keyframe(strike, .5f), keyframe(strike + 40, 26, Timeline.Easing.EASE_OUT))
            .track("scar", keyframe(strike, 0), keyframe(strike + 8, 1, Timeline.Easing.EASE_OUT))
            .track("heat", keyframe(strike, 1), keyframe(260, 0)).build());
        List<Decal> decals = new ArrayList<>();
        decals.add(Decal.ground(Point.center(), 8).pattern(Decal.Pattern.RUNES).blend(Decal.Blend.ADDITIVE).color(CYAN).alpha(.35f)
            .glow(CYAN, 3).material(EnergyMaterial.runic().build()).spin(25).reveal(Decal.Reveal.ANGULAR, 3)
            .track(Decal.Param.REVEAL, "trace").lifetime(strike + 10).fade(6, 10).build());
        decals.add(Decal.ground(Point.center(), 4).texture(SIGIL).blend(Decal.Blend.ADDITIVE).color(WHITE).alpha(.5f).glow(ICE, 2.5f)
            .spin(-40).weightPhase("charge").fade(10, 6).build());
        decals.add(Decal.ground(Point.center(), 1).pattern(Decal.Pattern.RING).blend(Decal.Blend.ADDITIVE).color(CYAN).alpha(.5f)
            .glow(WHITE, 4).depth(5).normalFilter(.05f).track(Decal.Param.SIZE, "radius").weightPhase("after").startAt("strike")
            .lifetime(60).fade(1, 30).build());
        decals.add(Decal.ground(Point.center(), 7).pattern(Decal.Pattern.SCORCH).blend(Decal.Blend.MULTIPLY).color(INK).alpha(.9f)
            .glow(AZURE, 2.5f).cooling(300, 0xff10184a).depth(4).normalFilter(.05f).startAt("strike").fade(2, 300)
            .persist(1200).priority(Light.Priority.IMPORTANT).build());
        decals.add(Decal.ground(Point.center(), 10).pattern(Decal.Pattern.CRACKS).blend(Decal.Blend.ADDITIVE).color(AZURE).alpha(.3f)
            .emission(Emission.plasma(CYAN).core(WHITE, 3.5f).material(EnergyMaterial.plasma().hot(WHITE, 1.2f).build()).build())
            .cooling(400, 0xff0a2a6a).depth(4).normalFilter(.05f).reveal(Decal.Reveal.RADIAL, 3).track(Decal.Param.REVEAL, "scar")
            .startAt("strike").fade(1, 300).persist(1200).build());
        for (int k = 0; k < 3; k++) {
            double a = -Math.PI / 2 + (k - 1) * .7;
            decals.add(Decal.span(at(Math.cos(a) * 3, 0, Math.sin(a) * 3), at(Math.cos(a) * 15, 0, Math.sin(a) * 15), 1.3f)
                .pattern(Decal.Pattern.SLASH).blend(Decal.Blend.MULTIPLY).color(INK).glow(CYAN, 3).cooling(200, 0xff0a2a6a)
                .reveal(Decal.Reveal.LINEAR, 2.5f).track(Decal.Param.REVEAL, "scar").depth(4).normalFilter(.05f)
                .startAt("strike").fade(1, 300).persist(1200).build());
        }
        Effects.decals(id("hero"), decals.toArray(Decal[]::new));
        Point sky = at(0, 34, -6), ground = at(0, .2, 0);
        Effects.beams(id("hero"), Beam.builder(sky, at(0, 0, 0)).width(.4f, 2.2f).color(WHITE, CYAN).weightPhase("lance")
            .path(BeamPath.straight().helix(.9f, 3, 2).build())
            .endFlare(Beam.Flare.of(WHITE, 1.6f, 3.2f).rays(6).spin(.6f))
            .emission(Emission.plasma(CYAN).core(WHITE, 4).heat(.7f).material(EnergyMaterial.electric().build()).build()).build());
        Effects.primitives(id("hero"), Primitive.billboard(sky, 2.4f).color(CYAN).weightPhase("charge")
            .emission(Emission.plasma(CYAN).core(WHITE, 4).heat(.7f).build()).build());
        Effects.lights(id("hero"),
            Light.point(at(0, 2, 0)).color(CYAN).intensity(4).radius(20).sourceRadius(1.5f).track(Light.Param.WEIGHT, "heat").build(),
            Light.ring(ground, 1, 4).color(CYAN).intensity(3).track(Light.Param.RADIUS, "radius").weightPhase("after").build(),
            Light.ring(ground, 8, 2).color(CYAN).intensity(1.5f).weightPhase("charge").build());
        Effects.distortions(id("hero"), Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(ground, 1, .25f))
            .strength(.9f).track(Distortion.Param.RADIUS, "radius").weightPhase("after").frequency(1).speed(.4f).chromatic(.5f).build());
        Effects.impactFrames(id("hero"), ImpactFrame.builder().palette(INK, 0xff90e8ff, WHITE).threshold(.5f, .02f).contour(.9f)
            .posterize(3).streaks(.8f).timing(strike, 4).build());
    }

    // ------------------------------------------------------------------------------------------------ stress

    /** One stress cell: eight overlapping decals of every pattern (stress n starts n cells 6 blocks apart). */
    private static void stress() {
        Effects.register(id("stress"), definition(400, 8, GOLD));
        Effects.timeline(id("stress"), Timeline.builder(400).phase("on", 0, 400, 4, 20).build());
        Decal.Pattern[] patterns = {Decal.Pattern.SCORCH, Decal.Pattern.CRACKS, Decal.Pattern.RUNES, Decal.Pattern.FROST,
            Decal.Pattern.SLASH, Decal.Pattern.RING, Decal.Pattern.CONTAMINATION, Decal.Pattern.SOLID};
        Decal.Blend[] blends = Decal.Blend.values();
        int[] colors = {EMBER, MAGMA, VIOLET, ICE, CYAN, GOLD, JADE, SOOT};
        Decal[] decals = new Decal[patterns.length];
        for (int i = 0; i < patterns.length; i++)
            decals[i] = Decal.ground(at((i % 3 - 1) * 1.5, 0, (i / 3 - 1) * 1.5), 4).pattern(patterns[i])
                .blend(blends[i % blends.length]).color(colors[i]).alpha(.5f).glow(colors[i], 1.5f).spin(i * 7)
                .weightPhase("on").build();
        Effects.decals(id("stress"), decals);
    }

    // ------------------------------------------------------------------------------------------------ commands

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        var command = Commands.literal("surface");
        for (String name : DEMOS) command.then(Commands.literal(name).executes(ctx -> start(ctx.getSource(), name, 1)));
        command.then(Commands.literal("stress").then(Commands.argument("count", IntegerArgumentType.integer(1, 32))
            .executes(ctx -> start(ctx.getSource(), "stress", IntegerArgumentType.getInteger(ctx, "count")))));
        command.then(Commands.literal("stop").executes(ctx -> stop(ctx.getSource().getPlayerOrException()) ? 1 : 0));
        return command;
    }

    public static void clear() { LIVE.clear(); }

    /** Stops the player's lab instances: their decals are cancelled (removed) on every client. */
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
        double ahead = switch (name) {
            case "hero", "aftermath" -> 16;
            case "projection" -> 0;
            default -> 10;
        };
        Vec3 center = ground(player, player.position().add(forward.scale(ahead)));
        List<Effects.Handle> handles = new ArrayList<>();
        int columns = (int) Math.ceil(Math.sqrt(count));
        for (int i = 0; i < count; i++) {
            Vec3 offset = count == 1 ? Vec3.ZERO
                : side.scale((i % columns - (columns - 1) / 2.0) * 6).add(forward.scale((i / columns) * 6));
            Placement placement = Placement.at(center.add(offset), player.getYRot(), 0).withCaster(player);
            Effects.start(id(name), player.serverLevel(), placement).ifPresent(handles::add);
        }
        if (handles.isEmpty()) return 0;
        LIVE.put(player.getUUID(), handles);
        source.sendSuccess(() -> Component.translatable("vfxsample.surface.started", name, handles.size()), false);
        source.sendSuccess(() -> Component.translatable("vfxsample.surface.about." + name), false);
        return handles.size();
    }

    /**
     * The surface under a point ahead (top of the motion-blocking heightmap) when it is within 8 blocks of the player's
     * feet, so the decals land on the ground the player sees ahead even on a slope; otherwise the point itself.
     */
    private static Vec3 ground(ServerPlayer player, Vec3 at) {
        int top = player.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            net.minecraft.util.Mth.floor(at.x), net.minecraft.util.Mth.floor(at.z));
        return Math.abs(top - at.y) <= 8 ? new Vec3(at.x, top, at.z) : at;
    }

    /** Client callbacks (screen grade of the hero), isolated from the common registration. */
    public static final class Client {
        private Client() {}

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(id("hero"), post -> {
                var t = post.timeline();
                post.vignette(0xff04102a, .35f * t.weight("charge"));
                post.bloom(.25f * t.weight("after"));
                post.shake(.35f * t.weight("after") * Math.max(0, 1 - (float) t.since("strike") / 30f));
            });
        }
    }
}
