package example.vfxsample.particle;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.calamidade_awakening.api.v1.*;
import dev.calamidade_awakening.api.v1.ParticleEmitter.Collision;
import dev.calamidade_awakening.api.v1.ParticleEmitter.Facing;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Particle Laboratory (VFX Sample 1.16.5, engine 0.16.8 Experimental): the native particle engine through the public
 * {@link ParticleEmitter} API only — emitter shapes, sparks on impacts and on a real moving arrow, lit smoke, cooling
 * embers, energy with an advanced look (Emission + EnergyMaterial) converging into the player and orbiting, bounded
 * collision, particles riding a progressive terrain front, a HERO composition (beam, light, primitive, decal, impact
 * frame and particles on one timeline), a vanilla-versus-native comparison and a bounded stress. No sample shader, no
 * per-particle light, trail or decal: those are separate, explicit systems sharing the timeline.
 *
 * <p>Commands: {@code /vfxsample particle basic|emitters|sparks|smoke|embers|energy|collision|terrain|hero|compare
 * <native|vanilla> <250|1000|5000|10000>|stress <n>|stop}. Effects appear 10 blocks ahead (16 for terrain and hero),
 * oriented to the player's view. {@code terrain} carves a trench through the Terrain API (undo with
 * {@code /calamidade terrain undo}). {@code compare vanilla} spawns Minecraft particles on this client (singleplayer
 * only: it is a local measurement, never sent over the network).
 */
public final class ParticleLab {
    private ParticleLab() {}

    private static final List<String> DEMOS = List.of("basic", "emitters", "sparks", "smoke", "embers", "energy",
        "collision", "terrain", "hero");
    /** Live populations of the comparison (particles alive at steady state). */
    public static final int[] TIERS = {250, 1000, 5000, 10000};
    /** Lifetime of the comparison particles, ticks (both engines). */
    public static final int COMPARE_LIFE = 40;
    private static final Map<UUID, List<Effects.Handle>> LIVE = new HashMap<>();
    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("vfxsample", "particle_" + name); }

    static final String SPARK = "vfxsample:textures/particle/spark.png", SMOKE = "vfxsample:textures/particle/smoke_sheet.png",
        EMBERS = "vfxsample:textures/particle/ember_sheet.png";
    static final int EMBER = 0xffff6a1c, MAGMA = 0xffff3a0a, GOLD = 0xffffb43c, CYAN = 0xff3fd8ff, AZURE = 0xff2a6bff,
        VIOLET = 0xff8a45ff, MAGENTA = 0xffff3fc8, ICE = 0xffbff6ff, JADE = 0xff2dffa6, WHITE = 0xffffffff,
        SOOT = 0xff2a1a12, ASH = 0xff8a8580, INK = 0xff0b0818, DUST = 0xffb09a7a;

    /**
     * Vanilla comparison requested on this (integrated) server, read by the client tick of {@link Client}; null when
     * off. A plain static handoff because the comparison is a local, singleplayer measurement.
     */
    public record VanillaRequest(Vec3 center, int count) {}
    public static volatile VanillaRequest vanilla;

    private static Effects.Definition definition(int duration, double radius, int color) {
        return new Effects.Definition(duration, radius, color, Effects.Shape.NONE, Effects.Material.NONE, null, null).withRange(160);
    }

    private static Effects.Definition impact(int duration, double radius, int color, int tick, float shake) {
        return new Effects.Definition(duration, radius, color, Effects.Shape.NONE, Effects.Material.NONE, null, null,
            new Effects.Impact(tick, 6, shake, Effects.ImpactStyle.TINTED_FLASH)).withRange(160);
    }

    private static Point at(double x, double y, double z) { return Point.center(x, y, z); }

    public static void register() {
        basic();
        emitters();
        sparks();
        smoke();
        embers();
        energy();
        collision();
        terrain();
        hero();
        for (int tier : TIERS) compare(tier);
        stress();
    }

    // ------------------------------------------------------------------------------------------------ basic

    /**
     * The cheapest particles: a fountain of soft dots on the analytic path (gravity and drag in closed form, nothing
     * simulated per frame) plus a burst every two seconds. Default texture, alpha blend, no advanced feature.
     */
    private static void basic() {
        Effects.register(id("basic"), definition(300, 8, WHITE));
        Effects.timeline(id("basic"), Timeline.builder(300).phase("on", 0, 300, 10, 20).build());
        Effects.particles(id("basic"),
            ParticleEmitter.at(at(0, .3, 0)).rate(60).speed(5, 7).spread(14).gravity(9.8f).drag(.3f).lifetime(30, 44)
                .size(.06f, .1f).colors(WHITE, 0xffaad8ff).alphaOverLife(Trail.Curve.points(1, 1, 0)).emitPhase("on")
                .maxParticles(256).build(),
            ParticleEmitter.at(at(0, 1.5, 0)).sphere(.2f).burstAtTick(20, 80).burstAtTick(60, 80).burstAtTick(100, 80)
                .burstAtTick(140, 80).burstAtTick(180, 80).burstAtTick(220, 80).speed(2, 4).drag(2).gravity(2).lifetime(20, 30)
                .size(.05f, .08f).colors(GOLD, EMBER).blend(Trail.Blend.ADDITIVE).intensity(2).maxParticles(512).build());
    }

    // ------------------------------------------------------------------------------------------------ emitters

    /**
     * Eight emitter shapes side by side, left to right: sphere, hemisphere, disc, ring, box (surface only), cone,
     * segment and a beam path (particles born along a helix beam). Point emitters are in {@code basic}; a moving anchor
     * is in {@code sparks}; the terrain front in {@code terrain}.
     */
    private static void emitters() {
        Effects.register(id("emitters"), definition(400, 18, CYAN));
        Effects.timeline(id("emitters"), Timeline.builder(400).phase("on", 0, 400, 10, 30).build());
        Beam beam = Beam.builder(at(-10.5, .5, 0), at(-10.5, 6, 0)).width(.08f, .4f).color(WHITE, VIOLET).weightPhase("on")
            .path(BeamPath.straight().helix(.6f, 3, .5f).build()).build();
        Effects.beams(id("emitters"), beam);
        float rate = 70;
        Effects.particles(id("emitters"),
            ParticleEmitter.at(at(10.5, 2, 0)).sphere(1).rate(rate).radial(.6f).lifetime(30, 40).size(.05f, .07f)
                .colors(CYAN).blend(Trail.Blend.ADDITIVE).intensity(1.5f).emitPhase("on").build(),
            ParticleEmitter.at(at(7.5, .2, 0)).hemisphere(1.2f).surfaceOnly().rate(rate).radial(.8f).lifetime(30, 40)
                .size(.05f, .07f).colors(AZURE).blend(Trail.Blend.ADDITIVE).intensity(1.5f).emitPhase("on").build(),
            ParticleEmitter.at(at(4.5, .2, 0)).disc(1.2f).rate(rate).speed(.8f, 1.6f).spread(0).lifetime(30, 40)
                .size(.05f, .07f).colors(JADE).blend(Trail.Blend.ADDITIVE).intensity(1.5f).emitPhase("on").build(),
            ParticleEmitter.at(at(1.5, .2, 0)).ring(1.2f, .15f).rate(rate).speed(1, 1.6f).spread(0).lifetime(30, 40)
                .size(.05f, .07f).colors(GOLD).blend(Trail.Blend.ADDITIVE).intensity(1.5f).emitPhase("on").build(),
            ParticleEmitter.at(at(-1.5, 1.2, 0)).box(.9f, .9f, .9f).surfaceOnly().rate(rate).lifetime(30, 40).size(.05f, .07f)
                .colors(WHITE).emitPhase("on").build(),
            ParticleEmitter.at(at(-4.5, .2, 0)).cone(18, .2f).rate(rate).speed(3, 4).drag(1).gravity(1).lifetime(30, 40)
                .size(.05f, .07f).colors(MAGENTA).blend(Trail.Blend.ADDITIVE).intensity(1.5f).facing(Facing.VELOCITY)
                .stretch(.04f).emitPhase("on").build(),
            ParticleEmitter.between(at(-6.5, .3, -1.5), at(-8.5, 3.5, 1.5)).rate(rate).speed(.2f, .5f).lifetime(30, 40)
                .size(.05f, .07f).colors(ICE).blend(Trail.Blend.ADDITIVE).intensity(1.5f).emitPhase("on").build(),
            ParticleEmitter.along(beam).rate(rate * 1.5f).radial(.5f).lifetime(20, 30).size(.04f, .06f).colors(VIOLET, MAGENTA)
                .blend(Trail.Blend.ADDITIVE).intensity(2).emitPhase("on").build());
    }

    // ------------------------------------------------------------------------------------------------ sparks

    private static final ResourceLocation ARROW_SPARKS = id("sparks_arrow");

    /**
     * Grinding impacts: velocity-aligned sparks (stretched with speed, original glint texture) burst on every
     * "hit" marker, bounce off the ground and die; a small flash primitive shares the marker. A second effect follows a
     * real arrow ({@code Effects.follow}) and sheds sparks that inherit part of its velocity.
     */
    private static void sparks() {
        int[] hits = {10, 40, 55, 90, 130, 150, 180, 220};
        var timeline = Timeline.builder(260);
        for (int i = 0; i < hits.length; i++) timeline = timeline.marker("hit" + i, hits[i]);
        Effects.register(id("sparks"), definition(260, 10, GOLD));
        Effects.timeline(id("sparks"), timeline.track("flash", flash(hits)).build());
        var burst = ParticleEmitter.at(at(0, 1, 0)).cone(70, .1f).direction(0, .6f, 1).speed(6, 14).gravity(18).drag(1.2f)
            .lifetime(10, 24).size(.03f, .05f).colors(WHITE, GOLD, EMBER).blend(Trail.Blend.ADDITIVE).intensity(3)
            .texture(SPARK).facing(Facing.VELOCITY).stretch(.025f).collide(Collision.BOUNCE, .35f, 2).maxParticles(1500);
        for (int i = 0; i < hits.length; i++) burst = burst.burstAt("hit" + i, 160);
        Effects.particles(id("sparks"), burst.build());
        Effects.primitives(id("sparks"), Primitive.billboard(at(0, 1, 0), .9f).color(GOLD)
            .emission(Emission.plasma(GOLD).core(WHITE, 3).build()).track(Primitive.Param.WEIGHT, "flash").build());

        Effects.register(ARROW_SPARKS, definition(80, 4, EMBER));
        Effects.timeline(ARROW_SPARKS, Timeline.builder(80).phase("flight", 0, 80, 0, 6).build());
        Effects.particles(ARROW_SPARKS,
            ParticleEmitter.at(Point.anchor(0, 0, 0)).rate(240).inherit(.3f).speed(.5f, 2).gravity(10).drag(1.5f)
                .lifetime(8, 18).size(.03f, .045f).colors(WHITE, GOLD, MAGMA).blend(Trail.Blend.ADDITIVE).intensity(3)
                .texture(SPARK).facing(Facing.VELOCITY).stretch(.03f).emitPhase("flight").maxParticles(256).build());
    }

    private static Timeline.Keyframe[] flash(int[] hits) {
        List<Timeline.Keyframe> keys = new ArrayList<>();
        for (int hit : hits) {
            keys.add(keyframe(Math.max(0, hit - 1), 0));
            keys.add(keyframe(hit, 1));
            keys.add(keyframe(hit + 5, 0, Timeline.Easing.EASE_OUT));
        }
        return keys.toArray(Timeline.Keyframe[]::new);
    }

    // ------------------------------------------------------------------------------------------------ smoke

    /**
     * A smoke column: lit (dark at night, bright by day and near block light), straight alpha, an 8-frame sheet that
     * swells and frays over life, slow turbulence (integrated path) and a gentle rise; a thin soot layer underneath.
     */
    private static void smoke() {
        Effects.register(id("smoke"), definition(400, 10, ASH));
        Effects.timeline(id("smoke"), Timeline.builder(400).phase("on", 0, 400, 20, 60).build());
        Effects.particles(id("smoke"),
            ParticleEmitter.at(at(0, .3, 0)).disc(.8f).rate(28).speed(.3f, .8f).spread(20).acceleration(0, .9f, 0).drag(.6f)
                .turbulence(.8f, .35f).lifetime(80, 120).size(.35f, .55f).sizeOverLife(Trail.Curve.smooth(.5f, 2.2f))
                .alphaOverLife(Trail.Curve.smoothPoints(0, .85f, .6f, 0)).colors(0xff6a6560, ASH, 0xffb8b4b0)
                .texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0).rotation(0, 360).spin(-12, 12).lit()
                .emitPhase("on").maxParticles(512).build(),
            ParticleEmitter.at(at(0, .1, 0)).disc(1.4f).rate(10).speed(.05f, .2f).spread(70).drag(.5f).lifetime(60, 90)
                .size(.25f, .4f).alphaOverLife(Trail.Curve.smoothPoints(0, .5f, 0)).colors(SOOT).texture(SMOKE)
                .sheet(4, 2, 8, ParticleEmitter.Animation.RANDOM, 0).facing(Facing.FLAT).lit().emitPhase("on").build());
    }

    // ------------------------------------------------------------------------------------------------ embers

    /**
     * Embers over a cooling scorch: pixelated sprites (one random frame each) that drift up through a weak turbulence and
     * cool from yellow-white to deep red before fading; the emission rate follows the "heat" track, so the fire dies
     * down while the scorch decal (a separate system on the same track) cools.
     */
    private static void embers() {
        Effects.register(id("embers"), impact(400, 10, EMBER, 6, .25f));
        Effects.timeline(id("embers"), Timeline.builder(400).marker("impact", 6)
            .track("heat", keyframe(6, 1), keyframe(400, 0, Timeline.Easing.EASE_IN)).build());
        Effects.particles(id("embers"),
            ParticleEmitter.at(at(0, .2, 0)).disc(3).rate(90).speed(.6f, 1.8f).spread(25).acceleration(0, .6f, 0).drag(.4f)
                .turbulence(1.2f, .6f).lifetime(40, 90).size(.04f, .07f).colors(0xffffe8a0, GOLD, EMBER, MAGMA, 0xff5a0a02)
                .alphaOverLife(Trail.Curve.points(1, 1, .8f, 0)).texture(EMBERS).sheet(4, 1, 4, ParticleEmitter.Animation.RANDOM, 0)
                .pixelated().blend(Trail.Blend.ADDITIVE).intensity(2.5f).startAt("impact").track(ParticleEmitter.Param.RATE, "heat")
                .maxParticles(1024).build(),
            ParticleEmitter.at(at(0, .3, 0)).hemisphere(.5f).burstAt("impact", 400).speed(4, 9).gravity(12).drag(1)
                .lifetime(14, 30).size(.03f, .05f).colors(WHITE, GOLD, EMBER).blend(Trail.Blend.ADDITIVE).intensity(3)
                .texture(SPARK).facing(Facing.VELOCITY).stretch(.03f).maxParticles(400).build());
        Effects.decals(id("embers"), Decal.ground(Point.center(), 3.5f).pattern(Decal.Pattern.SCORCH).blend(Decal.Blend.MULTIPLY)
            .color(SOOT).alpha(.9f).glow(EMBER, 2.5f).cooling(380, 0xff5a0a02).startAt("impact").fade(2, 100).persist(200).build());
        Effects.lights(id("embers"), Light.point(at(0, .8, 0)).color(EMBER).intensity(2.5f).radius(8).flicker(.25f, 6)
            .track(Light.Param.WEIGHT, "heat").build());
    }

    // ------------------------------------------------------------------------------------------------ energy

    /**
     * Energy with an advanced look: each particle is a radial billboard shaded by an Emission with a plasma
     * EnergyMaterial (one emission row for the whole emitter, not one per particle). A ring orbits the center while a
     * stream is drawn into the player (attraction toward the caster: walk around and it follows).
     */
    private static void energy() {
        Effects.register(id("energy"), definition(400, 12, CYAN));
        Effects.timeline(id("energy"), Timeline.builder(400).phase("on", 0, 400, 20, 40)
            .oscillator("throb", Timeline.Wave.SINE, .6f, 1.2f, 40).build());
        Primitive plasma = Primitive.billboard(Point.center(), .5f).color(CYAN)
            .emission(Emission.plasma(CYAN).core(WHITE, 2.5f).material(EnergyMaterial.plasma().hot(WHITE, 1).build()).build()).build();
        Primitive electric = Primitive.billboard(Point.center(), .5f).color(VIOLET)
            .emission(Emission.neon(VIOLET).core(WHITE, 3).material(EnergyMaterial.electric().build()).build()).build();
        Effects.particles(id("energy"),
            ParticleEmitter.at(at(0, 1.5, 0)).ring(2.5f, .3f).rate(50).orbit(120).lifetime(50, 70).size(.12f, .2f)
                .alphaOverLife(Trail.Curve.smoothPoints(0, 1, 1, 0)).colors(CYAN, AZURE).blend(Trail.Blend.ADDITIVE).intensity(2)
                .look(plasma).track(ParticleEmitter.Param.INTENSITY, "throb").emitPhase("on").build(),
            ParticleEmitter.at(at(0, 1.5, 0)).sphere(.6f).rate(80).radial(1).attract(Point.caster(0, 1.1, 0), 14).drag(.8f)
                .lifetime(60, 100).size(.03f, .05f).colors(VIOLET, MAGENTA).blend(Trail.Blend.ADDITIVE).intensity(2.5f)
                .look(electric).emitPhase("on").build(),
            ParticleEmitter.at(at(0, 1.5, 0)).sphere(.3f).rate(40).radial(.3f).lifetime(20, 30).size(.03f, .05f)
                .colors(WHITE, CYAN).blend(Trail.Blend.ADDITIVE).intensity(3).emitPhase("on").build());
        Effects.primitives(id("energy"), Primitive.billboard(at(0, 1.5, 0), .8f).color(CYAN)
            .emission(Emission.plasma(CYAN).core(WHITE, 3).build()).weightPhase("on").track(Primitive.Param.WEIGHT, "throb").build());
        Effects.lights(id("energy"), Light.point(at(0, 1.5, 0)).color(CYAN).intensity(2).radius(8).weightPhase("on").build());
    }

    // ------------------------------------------------------------------------------------------------ collision

    /**
     * Bounded collision (off by default, integrated path, block checks capped per profile): stone chips burst from a
     * box and BOUNCE off the terrain (restitution 0.45, at most 3 bounces) while gravel SETTLEs and rests until it fades.
     */
    private static void collision() {
        Effects.register(id("collision"), impact(240, 10, DUST, 10, .35f));
        Effects.timeline(id("collision"), Timeline.builder(240).marker("break", 10).marker("break2", 90).build());
        Effects.particles(id("collision"),
            ParticleEmitter.at(at(0, 3, 0)).box(.6f, .6f, .6f).burstAt("break", 260).burstAt("break2", 260).radial(5).speed(1, 3)
                .gravity(20).drag(.3f).lifetime(50, 80).size(.06f, .1f).colors(0xff9a948c, 0xff6a655e).rotation(0, 360)
                .spin(-400, 400).texture(EMBERS).sheet(4, 1, 4, ParticleEmitter.Animation.RANDOM, 0).pixelated().lit()
                .facing(Facing.CAMERA).collide(Collision.BOUNCE, .45f, 3).alphaOverLife(Trail.Curve.points(1, 1, 1, 0))
                .maxParticles(600).build(),
            ParticleEmitter.at(at(0, 3.2, 0)).sphere(.4f).burstAt("break", 200).burstAt("break2", 200).radial(3).speed(0, 2)
                .gravity(16).lifetime(90, 140).size(.035f, .05f).colors(DUST, 0xff7a6a50).lit().pixelated()
                .collide(Collision.SETTLE, .2f, 1).alphaOverLife(Trail.Curve.points(1, 1, 1, 1, 0)).maxParticles(450).build());
    }

    // ------------------------------------------------------------------------------------------------ terrain

    /**
     * Particles on a moving terrain front: a progressive trench (Terrain API, natural walls, no burn) runs away from the
     * player; dust and hot debris are born at {@code Point.terrainFront}, so they travel with the cut, and a light rides
     * the same front.
     */
    private static void terrain() {
        Effects.register(id("terrain"), definition(220, 40, DUST));
        Effects.timeline(id("terrain"), Timeline.builder(220).marker("cut", 10).phase("cutting", 10, 80, 4, 10).build());
        Effects.terrain(id("terrain"), TerrainEdit.carve(TerrainShape.trench(48, 2.5f).offset(0, -1, 28).rough(.6f, 4))
            .commitAt("cut").noHeat()
            .progressive(TerrainProgression.forward().over(60).front(3, GOLD, 1.2f).interrupt(TerrainProgression.Interrupt.FINISH).build())
            .build());
        Point front = Point.terrainFront(0, .4);
        Effects.particles(id("terrain"),
            ParticleEmitter.at(front).hemisphere(1.6f).rate(220).radial(2).speed(.5f, 2).gravity(4).drag(1.4f)
                .turbulence(.6f, .4f).lifetime(40, 70).size(.25f, .4f).sizeOverLife(Trail.Curve.smooth(.6f, 1.8f))
                .alphaOverLife(Trail.Curve.smoothPoints(0, .7f, 0)).colors(DUST, 0xff8a7a62).texture(SMOKE)
                .sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0).lit().emitPhase("cutting").maxParticles(1024).build(),
            ParticleEmitter.at(front).cone(40, .8f).rate(260).speed(5, 10).gravity(18).drag(.5f).lifetime(14, 28)
                .size(.03f, .05f).colors(WHITE, GOLD, EMBER).blend(Trail.Blend.ADDITIVE).intensity(3).texture(SPARK)
                .facing(Facing.VELOCITY).stretch(.03f).emitPhase("cutting").maxParticles(1024).build());
        Effects.lights(id("terrain"), Light.point(Point.terrainFront(0, 1.5)).color(GOLD).intensity(3).radius(10)
            .weightPhase("cutting").build());
    }

    // ------------------------------------------------------------------------------------------------ hero

    /**
     * The HERO composition: a charge gathers (particles attracted into the focus, a plasma primitive), a helix lance
     * descends with particles born along it, and at the strike an impact frame, a shock ring of flat particles, a
     * spark burst that bounces, embers and a cooling scorch decal. Every system is explicit; particles create none of
     * them. HERO effects keep their particles ahead of NORMAL ones in the budget.
     */
    private static void hero() {
        int strike = 60;
        Effects.register(id("hero"), impact(220, 36, CYAN, strike, 1).withPriority(Effects.Priority.HERO));
        Effects.timeline(id("hero"), Timeline.builder(220)
            .phase("charge", 0, strike, 10, 2).phase("lance", 40, strike + 16, 6, 12).phase("after", strike, 220, 2, 120)
            .marker("strike", strike).track("heat", keyframe(strike, 1), keyframe(220, 0)).build());
        Point sky = at(0, 28, -4), focus = at(0, 26, -4);
        Beam lance = Beam.builder(sky, at(0, 0, 0)).width(.35f, 2).color(WHITE, CYAN).weightPhase("lance")
            .path(BeamPath.straight().helix(.8f, 3, 2).build())
            .emission(Emission.plasma(CYAN).core(WHITE, 4).heat(.6f).material(EnergyMaterial.electric().build()).build()).build();
        Effects.beams(id("hero"), lance);
        Primitive orb = Primitive.billboard(Point.center(), .5f).color(CYAN)
            .emission(Emission.plasma(CYAN).core(WHITE, 3).material(EnergyMaterial.plasma().hot(WHITE, 1).build()).build()).build();
        Effects.particles(id("hero"),
            ParticleEmitter.at(focus).sphere(9).surfaceOnly().rate(400).attract(focus, 40).drag(.5f).lifetime(30, 50)
                .size(.08f, .14f).colors(ICE, CYAN).blend(Trail.Blend.ADDITIVE).intensity(2).look(orb).emitPhase("charge")
                .maxParticles(1024).build(),
            ParticleEmitter.along(lance).rate(900).radial(2).lifetime(12, 24).size(.04f, .07f).colors(WHITE, CYAN, AZURE)
                .blend(Trail.Blend.ADDITIVE).intensity(3).emitPhase("lance").maxParticles(1024).build(),
            ParticleEmitter.at(at(0, .3, 0)).ring(1, .4f).burstAt("strike", 900).radial(22).drag(2.2f).lifetime(18, 30)
                .size(.18f, .3f).alphaOverLife(Trail.Curve.points(1, .8f, 0)).colors(WHITE, CYAN).blend(Trail.Blend.ADDITIVE)
                .intensity(2.5f).facing(Facing.FLAT).maxParticles(900).build(),
            ParticleEmitter.at(at(0, .5, 0)).hemisphere(.6f).burstAt("strike", 1400).speed(8, 20).gravity(20).drag(.8f)
                .lifetime(16, 36).size(.03f, .06f).colors(WHITE, ICE, CYAN).blend(Trail.Blend.ADDITIVE).intensity(4)
                .texture(SPARK).facing(Facing.VELOCITY).stretch(.025f).collide(Collision.BOUNCE, .3f, 2).maxParticles(1400).build(),
            ParticleEmitter.at(at(0, .2, 0)).disc(6).startAt("strike").rate(160).speed(.5f, 1.5f).spread(30)
                .acceleration(0, .7f, 0).turbulence(1, .5f).lifetime(40, 80).size(.04f, .07f).colors(WHITE, CYAN, AZURE, INK)
                .texture(EMBERS).sheet(4, 1, 4, ParticleEmitter.Animation.RANDOM, 0).pixelated().blend(Trail.Blend.ADDITIVE)
                .intensity(2.5f).track(ParticleEmitter.Param.RATE, "heat").maxParticles(1024).build());
        Effects.primitives(id("hero"), Primitive.billboard(focus, 2.2f).color(CYAN).weightPhase("charge")
            .emission(Emission.plasma(CYAN).core(WHITE, 4).heat(.7f).build()).build());
        Effects.lights(id("hero"),
            Light.point(at(0, 2, 0)).color(CYAN).intensity(4).radius(18).track(Light.Param.WEIGHT, "heat").build(),
            Light.point(focus).color(CYAN).intensity(3).radius(14).weightPhase("charge").build());
        Effects.decals(id("hero"), Decal.ground(Point.center(), 6).pattern(Decal.Pattern.SCORCH).blend(Decal.Blend.MULTIPLY)
            .color(INK).alpha(.9f).glow(AZURE, 2.5f).cooling(300, 0xff10184a).startAt("strike").fade(2, 160).persist(400).build());
        Effects.impactFrames(id("hero"), ImpactFrame.builder().palette(INK, 0xff90e8ff, WHITE).threshold(.5f, .02f).contour(.9f)
            .posterize(3).streaks(.8f).timing(strike, 4).build());
    }

    // ------------------------------------------------------------------------------------------------ compare

    /**
     * The native side of the comparison: {@code tier} particles alive at steady state, matched to the vanilla side
     * (same lifetime, speed, drag and spread; soft dot, translucent, camera facing, analytic path). Split into enough
     * emitters that none exceeds its per-emitter cap.
     */
    private static void compare(int tier) {
        ResourceLocation id = id("compare_" + tier);
        Effects.register(id, definition(20 * 60 * 10, 6, WHITE));
        Effects.timeline(id, Timeline.builder(20 * 60 * 10).build());
        int emitters = Math.max(1, (int) Math.ceil(tier / 1500.0));
        int alive = (int) Math.ceil(tier / (double) emitters);
        float rate = alive * 20f / COMPARE_LIFE;
        ParticleEmitter[] list = new ParticleEmitter[emitters];
        for (int i = 0; i < emitters; i++)
            list[i] = ParticleEmitter.at(at(0, 1.5, 0)).sphere(.3f).rate(rate).speed(1, 2).drag(1.9f).gravity(.4f)
                .lifetime(COMPARE_LIFE, COMPARE_LIFE).size(.05f, .07f).colors(WHITE, 0xffffe9a8).seed(i)
                .maxParticles(Math.min(ParticleEmitter.MAX_PARTICLES, alive + alive / 8 + 16)).build();
        Effects.particles(id, list);
    }

    // ------------------------------------------------------------------------------------------------ stress

    /**
     * One stress cell: about 2 000 live particles over four emitters mixing the cheap and integrated paths (stress n
     * starts n cells 6 blocks apart). Beyond the profile's caps, the budget thins decorative particles uniformly and
     * refuses whole emitters, never anything HERO.
     */
    private static void stress() {
        Effects.register(id("stress"), definition(600, 6, GOLD));
        Effects.timeline(id("stress"), Timeline.builder(600).phase("on", 0, 600, 4, 20).build());
        Effects.particles(id("stress"),
            ParticleEmitter.at(at(0, .3, 0)).rate(500).speed(4, 7).spread(20).gravity(9.8f).lifetime(20, 40).size(.05f, .08f)
                .colors(GOLD, EMBER).blend(Trail.Blend.ADDITIVE).intensity(2).emitPhase("on").maxParticles(800)
                .priority(Light.Priority.DECORATIVE).build(),
            ParticleEmitter.at(at(0, 2, 0)).sphere(1.5f).rate(400).radial(.5f).lifetime(30, 50).size(.05f, .08f).colors(CYAN)
                .blend(Trail.Blend.ADDITIVE).intensity(2).emitPhase("on").maxParticles(800).build(),
            ParticleEmitter.at(at(0, 1, 0)).disc(2).rate(150).speed(.3f, .6f).turbulence(1, .5f).lifetime(40, 60)
                .size(.08f, .12f).colors(ASH).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0)
                .emitPhase("on").maxParticles(512).build(),
            ParticleEmitter.at(at(0, 1.5, 0)).ring(2.5f, .2f).rate(120).orbit(90).lifetime(30, 40).size(.06f, .09f)
                .colors(VIOLET).blend(Trail.Blend.ADDITIVE).intensity(2).emitPhase("on").maxParticles(256).build());
    }

    // ------------------------------------------------------------------------------------------------ commands

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        var command = Commands.literal("particle");
        for (String name : DEMOS) command.then(Commands.literal(name).executes(ctx -> start(ctx.getSource(), name, 1)));
        var nativeSide = Commands.literal("native");
        var vanillaSide = Commands.literal("vanilla");
        for (int tier : TIERS) {
            nativeSide.then(Commands.literal(Integer.toString(tier)).executes(ctx -> start(ctx.getSource(), "compare_" + tier, 1)));
            vanillaSide.then(Commands.literal(Integer.toString(tier)).executes(ctx -> vanilla(ctx.getSource(), tier)));
        }
        command.then(Commands.literal("compare").then(nativeSide).then(vanillaSide));
        command.then(Commands.literal("stress").then(Commands.argument("count", IntegerArgumentType.integer(1, 32))
            .executes(ctx -> start(ctx.getSource(), "stress", IntegerArgumentType.getInteger(ctx, "count")))));
        command.then(Commands.literal("stop").executes(ctx -> stop(ctx.getSource().getPlayerOrException()) ? 1 : 0));
        return command;
    }

    public static void clear() {
        LIVE.clear();
        vanilla = null;
    }

    /** Stops the player's lab instances (each emitter applies its end policy) and the local vanilla comparison. */
    public static boolean stop(ServerPlayer player) {
        boolean had = vanilla != null;
        vanilla = null;
        var existing = LIVE.remove(player.getUUID());
        if (existing == null) return had;
        for (var handle : existing) handle.stop();
        return true;
    }

    private static Vec3 forward(ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0, look.z);
        return forward.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : forward.normalize();
    }

    private static int vanilla(CommandSourceStack source, int tier) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (source.getServer().isDedicatedServer()) {
            source.sendFailure(Component.translatable("vfxsample.particle.vanilla_local"));
            return 0;
        }
        stop(player);
        Vec3 center = ground(player, player.position().add(forward(player).scale(10))).add(0, 1.5, 0);
        vanilla = new VanillaRequest(center, tier);
        source.sendSuccess(() -> Component.translatable("vfxsample.particle.compare", "vanilla", tier), false);
        return 1;
    }

    private static int start(CommandSourceStack source, String name, int count) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        stop(player);
        Vec3 forward = forward(player);
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        double ahead = switch (name) {
            case "hero", "terrain" -> 16;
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
        if (name.equals("sparks")) arrows(player, handles);
        if (handles.isEmpty()) return 0;
        LIVE.put(player.getUUID(), handles);
        if (name.startsWith("compare_")) {
            String tier = name.substring("compare_".length());
            source.sendSuccess(() -> Component.translatable("vfxsample.particle.compare", "native", tier), false);
        } else {
            source.sendSuccess(() -> Component.translatable("vfxsample.particle.started", name, handles.size()), false);
            source.sendSuccess(() -> Component.translatable("vfxsample.particle.about." + name), false);
        }
        return handles.size();
    }

    /** Three real arrows fired ahead, each followed by the sparks effect (a moving anchor). */
    private static void arrows(ServerPlayer player, List<Effects.Handle> handles) {
        ServerLevel level = player.serverLevel();
        for (int i = -1; i <= 1; i++) {
            Arrow arrow = new Arrow(level, player, new ItemStack(Items.ARROW), null);
            arrow.shootFromRotation(player, player.getXRot() - 10, player.getYRot() + i * 12, 0, 2.2f, 0);
            arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
            arrow.setBaseDamage(0);
            level.addFreshEntity(arrow);
            Effects.follow(ARROW_SPARKS, arrow, Vec3.ZERO).ifPresent(handles::add);
        }
    }

    /** The surface under a point ahead when it is within 8 blocks of it (see SurfaceLab), else the point. */
    private static Vec3 ground(ServerPlayer player, Vec3 at) {
        int top = player.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            net.minecraft.util.Mth.floor(at.x), net.minecraft.util.Mth.floor(at.z));
        return Math.abs(top - at.y) <= 8 ? new Vec3(at.x, top, at.z) : at;
    }

    /**
     * Client side: the vanilla half of the comparison (Minecraft's own ParticleEngine, END_ROD particles held at the
     * requested live count with the same lifetime and motion as the native side) and the hero's screen grade.
     */
    public static final class Client {
        private Client() {}
        private static double carry;
        private static final java.util.Random RANDOM = new java.util.Random(1685);

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(id("hero"), post -> {
                var t = post.timeline();
                post.vignette(0xff04102a, .35f * t.weight("charge"));
                post.bloom(.25f * t.weight("after"));
            });
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.ClientTickEvent.Post e) -> tick());
        }

        /** Live particles in Minecraft's own engine (all kinds; the comparison runs in an otherwise idle scene). */
        public static int vanillaLive() {
            var mc = net.minecraft.client.Minecraft.getInstance();
            return mc.particleEngine == null ? 0 : Integer.parseInt(mc.particleEngine.countParticles());
        }

        private static void tick() {
            VanillaRequest request = vanilla;
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (request == null || mc.level == null || mc.isPaused()) { carry = 0; return; }
            carry += request.count() / (double) COMPARE_LIFE;
            int n = (int) carry;
            carry -= n;
            Vec3 c = request.center();
            for (int i = 0; i < n; i++) {
                double z = RANDOM.nextDouble() * 2 - 1, phi = RANDOM.nextDouble() * Math.TAU, s = Math.sqrt(1 - z * z);
                double dx = s * Math.cos(phi), dy = z, dz = s * Math.sin(phi);
                double speed = (1 + RANDOM.nextDouble()) / 20.0, r = .3 * Math.cbrt(RANDOM.nextDouble());
                var particle = mc.particleEngine.createParticle(net.minecraft.core.particles.ParticleTypes.END_ROD,
                    c.x + dx * r, c.y + dy * r, c.z + dz * r, dx * speed, dy * speed, dz * speed);
                if (particle != null) particle.setLifetime(COMPARE_LIFE);
            }
        }
    }
}
