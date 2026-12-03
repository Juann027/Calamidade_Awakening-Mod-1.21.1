package example.vfxsample.terrain;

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
 * Advanced Terrain Laboratory (VFX Sample 1.16.3, engine 0.16.6 Experimental): craters and trenches that open
 * progressively behind a front ({@link TerrainProgression}), in sync with beams, lights, primitives, distortion and
 * impact frames that ride the authoritative front ({@link Point#terrainFront}) or share its timeline track. Everything
 * here is built from the public API; terrain goes through the engine's planner, protections, budgets and undo, never
 * through vanilla explosions.
 *
 * <p><b>Natural by default.</b> Excavation ({@code carve}), temporary aftermath (client heat, cracks, front glow,
 * smoke, lights: nothing written to the world) and permanent material transformation ({@code burn} with a
 * {@link TerrainPalette}) are independent. Ordinary strikes here only carve, so ice, snow, sand or grass around the cut
 * stay what they were; the glow is temporary. Only the meteor (scorched rim, {@code burnt}) and the hero impact
 * (molten walls, {@code molten}) opt into permanent transformation, on purpose.
 *
 * <p>Commands: {@code /vfxsample terrain crater|trench|shockwave|meteor|excavate|hero|colossal|stress <n>}, then
 * {@code pause|resume|cancel|progress|stop|undo|stats}. Effects land 24 blocks ahead of the player (48 for the hero,
 * 90 for the colossal crater, 6 for the trench, which runs away from the player), oriented to the player's view. Default sizes fit the default server config
 * ({@code terrainMaxVolume} 150000); {@code colossal} needs {@code terrainMaxVolume} of at least 600000 and is refused
 * otherwise (that refusal is the expected behaviour on a default server).
 */
public final class TerrainLab {
    private TerrainLab() {}

    private static final List<String> DEMOS = List.of("crater", "trench", "shockwave", "meteor", "excavate", "hero", "colossal");
    private static final Map<UUID, List<Effects.Handle>> LIVE = new HashMap<>();
    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("vfxsample", "terrain_" + name); }

    static final int EMBER = 0xffff6a1c, GOLD = 0xffffb43c, MAGMA = 0xffff3a0a, CYAN = 0xff3fd8ff, AZURE = 0xff2a6bff,
        VIOLET = 0xff8a45ff, ICE = 0xffbff6ff, WHITE = 0xffffffff, INK = 0xff0b0818,
        SOOT = 0xff2a1a12, CHAR = 0xff140c08;

    private static Effects.Definition definition(int duration, double radius, int color) {
        return new Effects.Definition(duration, radius, color, Effects.Shape.NONE, Effects.Material.NONE, null, null).withRange(256);
    }

    private static Effects.Definition impact(int duration, double radius, int color, int tick, float shake) {
        return new Effects.Definition(duration, radius, color, Effects.Shape.NONE, Effects.Material.NONE, null, null,
            new Effects.Impact(tick, 7, shake, Effects.ImpactStyle.TINTED_FLASH)).withRange(256);
    }

    private static Point at(double x, double y, double z) { return Point.center(x, y, z); }

    public static void register() {
        crater();
        trench();
        shockwave();
        meteor();
        excavate();
        hero();
        colossal();
        stress();
    }

    // ------------------------------------------------------------------------------------------------ crater

    /**
     * A crater that opens from the center outward over 1.5 s (eased): natural walls (carve only), a hot band leading the
     * front and brief terrain heat. Since 1.16.4 the scorch, the glowing fissures and their cooling are surface decals
     * ({@link Decal}) revealed with the same 30-tick front, which stay 40 s after the instance (aftermath) and change no
     * block; the terrain heat is shorter and has no cracks of its own, so the two do not double. Radius 14, depth 7:
     * about 11 500 planned blocks (measured).
     */
    private static void crater() {
        Effects.register(id("crater"), impact(300, 24, EMBER, 10, .5f));
        Effects.timeline(id("crater"), Timeline.builder(300).marker("impact", 10).phase("glow", 10, 300, 2, 60)
            .track("open", keyframe(10, 0), keyframe(40, 1, Timeline.Easing.EASE_OUT)).build());
        Effects.terrain(id("crater"), TerrainEdit.carve(TerrainShape.crater(14, 7).profile(2.2f).rough(1.2f, 3))
            .commitAt("impact").glow(EMBER).cracks(0).smoke(.5f).cooling(120)
            .progressive(TerrainProgression.radial().over(30, Timeline.Easing.EASE_OUT).front(3, GOLD, 1.4f).build())
            .build());
        Effects.lights(id("crater"), Light.point(at(0, 3, 0)).color(EMBER).intensity(3).radius(18).weightPhase("glow").build());
        Effects.decals(id("crater"),
            Decal.ground(Point.center(), 19).pattern(Decal.Pattern.SCORCH).blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.85f)
                .glow(EMBER, 1.5f).cooling(300, 0xff5a0a02).depth(9).normalFilter(0).reveal(Decal.Reveal.RADIAL, 1.5f)
                .track(Decal.Param.REVEAL, "open").acquireExposed().startAt("impact").fade(2, 200).persist(800).build(),
            Decal.ground(Point.center(), 17).pattern(Decal.Pattern.CRACKS).blend(Decal.Blend.MULTIPLY).color(CHAR).alpha(.9f)
                .glow(MAGMA, 3.5f).cooling(400, 0xff4a0800).patternScale(1.3f, .6f).depth(9).normalFilter(0)
                .reveal(Decal.Reveal.RADIAL, 2.5f).track(Decal.Param.REVEAL, "open").acquireExposed().startAt("impact").fade(2, 200).persist(800).build());
    }

    // ------------------------------------------------------------------------------------------------ trench

    /**
     * A beam drags a trench 96 blocks forward: the cut advances with the beam (the beam end rides
     * {@code Point.terrainFront}); the walls stay natural and glow cyan only briefly. Since 1.16.4 the scorched scar along
     * the trench is a surface decal (SPAN, LINEAR reveal on the same 60-tick clock as the cut) that cools and stays 30 s
     * after the instance. About 5 200 planned blocks (measured).
     */
    private static void trench() {
        Effects.register(id("trench"), definition(240, 60, CYAN));
        Effects.timeline(id("trench"), Timeline.builder(240).marker("cut", 10).phase("beam", 0, 90, 6, 10)
            .phase("after", 70, 240, 10, 80).track("scar", keyframe(10, 0), keyframe(70, 1)).build());
        TerrainShape cut = TerrainShape.trench(96, 3).offset(0, -1, 52).rough(.8f, 4);
        Effects.terrain(id("trench"), TerrainEdit.carve(cut).commitAt("cut")
            .glow(CYAN).cracks(0).smoke(.2f).cooling(100)
            .progressive(TerrainProgression.forward().over(60).front(4, ICE, 1.6f).interrupt(TerrainProgression.Interrupt.FINISH).build())
            .build());
        Point front = Point.terrainFront(0, 0);
        Beam beam = Beam.builder(at(0, 26, -4), front).width(.3f, 1.6f).color(WHITE, CYAN).weightPhase("beam")
            .endFlare(Beam.Flare.of(WHITE, 1.4f, 2.8f).rays(6).spin(.5f))
            .emission(Emission.plasma(CYAN).core(WHITE, 3.5f).heat(.6f).material(EnergyMaterial.plasma().hot(WHITE, 1.2f).build()).build())
            .build();
        Effects.beams(id("trench"), beam);
        Effects.lights(id("trench"),
            Light.point(Point.terrainFront(0, 2)).color(CYAN).intensity(4).radius(16).sourceRadius(1.2f).weightPhase("beam").build(),
            Light.along(beam).pieces(2).color(CYAN).intensity(1.5f).radius(6).priority(Light.Priority.DECORATIVE).build());
        Effects.primitives(id("trench"), Primitive.ring(Point.terrainFront(0, .2), 3.5f, .6f).color(CYAN).spin(120)
            .weightPhase("beam").emission(Emission.neon(CYAN).heat(.5f).build()).build());
        Effects.decals(id("trench"), Decal.span(at(0, 0, 4), at(0, 0, 100), 9).pattern(Decal.Pattern.SCORCH)
            .blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.8f).glow(CYAN, 2).cooling(260, 0xff0a2a6a).depth(6).normalFilter(0)
            .reveal(Decal.Reveal.LINEAR, 2).track(Decal.Param.REVEAL, "scar").acquireExposed().startAt("cut").fade(2, 200).persist(600)
            .build());
    }

    // ------------------------------------------------------------------------------------------------ shockwave

    /**
     * A shallow, wide crater whose front is driven by a timeline track: the same track (scaled to the front radius)
     * drives a light ring, a ground ring and a screen shockwave, so terrain and visuals share one clock. Since 1.16.4 a
     * scorch decal (RADIAL reveal on the same track) and a cooling shock ring mark the ground and stay 30 s after the
     * instance. Radius 30, depth 3.
     */
    private static void shockwave() {
        float reach = 30 + 1 + 1;   // extent + shell + 1: the radius at progress 1 (TerrainProgression.range)
        Effects.register(id("shockwave"), impact(260, 40, GOLD, 8, .7f));
        Effects.timeline(id("shockwave"), Timeline.builder(260).marker("impact", 8).phase("wave", 8, 90, 2, 30)
            .track("front", keyframe(8, 0), keyframe(58, 1, Timeline.Easing.EASE_OUT))
            .track("radius", keyframe(8, .5f), keyframe(58, reach, Timeline.Easing.EASE_OUT)).build());
        Effects.terrain(id("shockwave"), TerrainEdit.carve(TerrainShape.crater(30, 3).profile(4).rough(.8f, 5))
            .commitAt("impact").glow(GOLD).smoke(.3f).cooling(80)
            .progressive(TerrainProgression.radial().track("front").front(2.5f, GOLD, 1.2f).build()).build());
        Point ground = at(0, .2, 0);
        Effects.lights(id("shockwave"), Light.ring(ground, 1, 3).color(GOLD).intensity(2.5f).track(Light.Param.RADIUS, "radius")
            .weightPhase("wave").build());
        Effects.primitives(id("shockwave"), Primitive.ring(ground, 1, .8f).color(GOLD).weightPhase("wave")
            .track(Primitive.Param.SIZE, "radius").emission(Emission.neon(GOLD).heat(.6f).rim(WHITE, 1.5f, .2f).build()).build());
        Effects.distortions(id("shockwave"), Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(ground, 1, .25f))
            .strength(.8f).track(Distortion.Param.RADIUS, "radius").weightPhase("wave").frequency(1).speed(.4f).chromatic(.4f).build());
        Effects.decals(id("shockwave"),
            Decal.ground(Point.center(), reach).pattern(Decal.Pattern.SCORCH).blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.6f)
                .glow(GOLD, 1).cooling(200, 0xff5a1a02).patternScale(2, .5f).depth(5).normalFilter(0)
                .reveal(Decal.Reveal.RADIAL, 2).track(Decal.Param.REVEAL, "front").acquireExposed().startAt("impact").fade(2, 200)
                .persist(600).build(),
            Decal.ground(Point.center(), 1).pattern(Decal.Pattern.RING).blend(Decal.Blend.ADDITIVE).color(GOLD).alpha(.4f)
                .glow(WHITE, 3).depth(5).normalFilter(.05f).track(Decal.Param.SIZE, "radius").weightPhase("wave").build());
    }

    // ------------------------------------------------------------------------------------------------ meteor

    /**
     * A burning meteor (engine stand-in) falls from behind; at the impact the crater opens outward in 20 ticks with a
     * scorched rim, and the meteor core stays as real blocks (magma) in the middle.
     */
    private static void meteor() {
        Effects.register(id("meteor"), impact(320, 48, MAGMA, 60, .85f));
        Effects.timeline(id("meteor"), Timeline.builder(320).phase("fall", 0, 60, 4, 2).phase("after", 60, 320, 2, 80)
            .marker("impact", 60).build());
        Effects.terrain(id("meteor"), TerrainEdit.carve(TerrainShape.crater(18, 9).profile(2).union(TerrainShape.sphere(5).offset(0, -5, 0))
                .rough(1.5f, 3))
            .commitAt("impact").burn(TerrainPalette.burnt(), 2).glow(MAGMA).cracks(1).smoke(.8f).cooling(360)
            .fill(TerrainEdit.Fill.solid("minecraft:magma_block", 3).at(0, -6, 0))
            .standIn(TerrainEdit.StandIn.sphere(3).from(-20, 96, -34).fall(4).reveal(40).trail(26).color(MAGMA).build())
            .progressive(TerrainProgression.radial().over(20, Timeline.Easing.EASE_OUT).front(3, GOLD, 1.5f).build())
            .build());
        Effects.lights(id("meteor"), Light.point(at(0, 2, 0)).color(MAGMA).intensity(4).radius(24).weightPhase("after").build());
    }

    // ------------------------------------------------------------------------------------------------ excavate

    /**
     * A vertical energy drill: a shaft 9 blocks wide descends 40 blocks over 5 seconds (descent order), the beam
     * column and its light ride the bottom of the shaft.
     */
    private static void excavate() {
        Effects.register(id("excavate"), definition(260, 48, VIOLET));
        Effects.timeline(id("excavate"), Timeline.builder(260).marker("drill", 10).phase("drill", 0, 140, 6, 20).build());
        Effects.terrain(id("excavate"), TerrainEdit.carve(TerrainShape.cylinder(4.5f, 40).offset(0, -19, 0).rough(.6f, 3))
            .commitAt("drill").glow(VIOLET).cracks(.6f).cooling(240)
            .progressive(TerrainProgression.descent().over(100).front(2, 0xffd0a0ff, 1.5f).build()).build());
        Point bottom = Point.terrainFront(0, 0);
        Beam drill = Beam.builder(at(0, 14, 0), bottom).width(.5f, 2.2f).color(WHITE, VIOLET).weightPhase("drill")
            .path(BeamPath.straight().helix(.8f, 3, 2).build())
            .emission(Emission.neon(VIOLET).core(WHITE, 3).heat(.5f).material(EnergyMaterial.electric().build()).build()).build();
        Effects.beams(id("excavate"), drill);
        Effects.lights(id("excavate"), Light.point(Point.terrainFront(0, 1)).color(VIOLET).intensity(4).radius(14).weightPhase("drill").build());
    }

    // ------------------------------------------------------------------------------------------------ hero

    /**
     * The hero sequence: a charging star above, a lance sweeps a trench toward the target (the trench follows the
     * lance), then the star falls and the main crater (radius 34) expands outward with a shockwave, an impact frame
     * and cooling molten walls. Two progressive edits, about 104 000 planned blocks in total (measured).
     */
    private static void hero() {
        int impactTick = 80;
        float reach = 34 + 2 + 1;
        Effects.register(id("hero"), impact(420, 64, CYAN, impactTick, 1));
        Effects.timeline(id("hero"), Timeline.builder(420)
            .phase("charge", 0, impactTick, 20, 4).phase("sweep", 20, 70, 6, 10).phase("after", impactTick, 420, 2, 120)
            .marker("sweep", 24).marker("impact", impactTick)
            .track("grow", keyframe(0, .2f), keyframe(impactTick, 1, Timeline.Easing.EASE_IN))
            .track("fall", keyframe(60, 0), keyframe(impactTick, 1, Timeline.Easing.EASE_IN))
            .track("front", keyframe(impactTick, 0), keyframe(impactTick + 70, 1, Timeline.Easing.EASE_OUT))
            .track("radius", keyframe(impactTick, .5f), keyframe(impactTick + 70, reach, Timeline.Easing.EASE_OUT)).build());
        Effects.terrain(id("hero"),
            TerrainEdit.carve(TerrainShape.trench(34, 3.5f).offset(0, -1, -22).rough(1, 4)).commitAt("sweep")
                .glow(CYAN).cracks(.6f).cooling(260)
                .progressive(TerrainProgression.forward().over(40, Timeline.Easing.SMOOTH).front(4, ICE, 1.5f).build()).build(),
            TerrainEdit.carve(TerrainShape.crater(34, 14).profile(2.4f).rough(2, 5)).commitAt("impact")
                .burn(TerrainPalette.molten(), 2).glow(EMBER).cracks(1).smoke(.9f).cooling(600)
                .progressive(TerrainProgression.radial().track("front").front(4, GOLD, 1.6f).build()).build());
        Point star = at(0, 30, 0), ground = at(0, .2, 0);
        Beam lance = Beam.builder(star, Point.terrainFront(0, 0)).width(.35f, 1.8f).color(WHITE, CYAN).weightPhase("sweep")
            .endFlare(Beam.Flare.of(WHITE, 1.2f, 2.6f).rays(6).spin(.6f))
            .emission(Emission.plasma(CYAN).core(WHITE, 3.5f).heat(.6f).build()).build();
        Effects.beams(id("hero"), lance);
        Effects.primitives(id("hero"),
            Primitive.billboard(star, 2.5f).color(CYAN).weightPhase("charge").track(Primitive.Param.SIZE, "grow")
                .emission(Emission.plasma(CYAN).core(WHITE, 4).heat(.7f).build()).build(),
            Primitive.ring(ground, 1, 1).color(GOLD).weightPhase("after").track(Primitive.Param.SIZE, "radius")
                .emission(Emission.neon(GOLD).heat(.6f).rim(WHITE, 1.6f, .2f).build()).build());
        Effects.lights(id("hero"),
            Light.point(star).color(CYAN).intensity(3).radius(28).sourceRadius(2).weightPhase("charge").track(Light.Param.WEIGHT, "grow").build(),
            Light.point(Point.terrainFront(0, 2)).color(ICE).intensity(4).radius(16).weightPhase("sweep").build(),
            Light.ring(ground, 1, 4).color(GOLD).intensity(3).track(Light.Param.RADIUS, "radius").weightPhase("after").build());
        Effects.distortions(id("hero"),
            Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(ground, 1, .25f)).strength(.9f)
                .track(Distortion.Param.RADIUS, "radius").weightPhase("after").frequency(1).speed(.4f).chromatic(.5f).build());
        Effects.impactFrames(id("hero"),
            ImpactFrame.builder().palette(INK, 0xffffc890, WHITE).threshold(.5f, .02f).contour(.9f).posterize(3).streaks(.85f)
                .timing(impactTick, 4).build());
        Effects.atmosphere(id("hero"), Atmosphere.builder().sky(0xff050818, 0xff1e2a5a, .6f).fog(0xff1a1020, .06f, 24, 200)
            .ambient(0xffff9a60, .15f).weightPhase("after").build());
    }

    // ------------------------------------------------------------------------------------------------ colossal

    /**
     * Explicit large workload: a crater of radius 64 (the largest single primitive) and depth 24 opening over 10
     * seconds. About 552 000 planned blocks (measured): needs {@code terrainMaxVolume} raised to 600000 in the server
     * config; on a default server it is refused (nothing changes) and says so.
     */
    private static void colossal() {
        Effects.register(id("colossal"), impact(600, 96, EMBER, 10, 1));
        Effects.timeline(id("colossal"), Timeline.builder(600).marker("impact", 10).phase("glow", 10, 600, 2, 120).build());
        Effects.terrain(id("colossal"), TerrainEdit.carve(TerrainShape.crater(64, 24).profile(2.2f).rough(3, 8))
            .commitAt("impact").glow(EMBER).cracks(.8f).smoke(.6f).cooling(900)
            .progressive(TerrainProgression.radial().over(200, Timeline.Easing.EASE_OUT).front(5, GOLD, 1.4f).build()).build());
        Effects.lights(id("colossal"), Light.point(at(0, 8, 0)).color(EMBER).intensity(3).radius(48).weightPhase("glow").build());
    }

    // ------------------------------------------------------------------------------------------------ stress

    /** One stress cell: a radius-10 progressive crater (about 3 500 planned blocks); {@code stress <n>} starts n of them 26 blocks apart. */
    private static void stress() {
        Effects.register(id("stress"), definition(200, 16, EMBER));
        Effects.timeline(id("stress"), Timeline.builder(200).marker("impact", 4).build());
        Effects.terrain(id("stress"), TerrainEdit.carve(TerrainShape.crater(10, 5).rough(1, 3)).commitAt("impact")
            .cooling(160)
            .progressive(TerrainProgression.radial().over(40).build()).build());
    }

    // ------------------------------------------------------------------------------------------------ commands

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        var command = Commands.literal("terrain");
        for (String name : DEMOS) command.then(Commands.literal(name).executes(ctx -> start(ctx.getSource(), name, 1)));
        command.then(Commands.literal("stress").then(Commands.argument("count", IntegerArgumentType.integer(1, 16))
            .executes(ctx -> start(ctx.getSource(), "stress", IntegerArgumentType.getInteger(ctx, "count")))));
        command.then(Commands.literal("pause").executes(ctx -> control(ctx.getSource(), "pause")));
        command.then(Commands.literal("resume").executes(ctx -> control(ctx.getSource(), "resume")));
        command.then(Commands.literal("cancel").executes(ctx -> control(ctx.getSource(), "cancel")));
        command.then(Commands.literal("progress").executes(ctx -> control(ctx.getSource(), "progress")));
        command.then(Commands.literal("stop").executes(ctx -> stop(ctx.getSource().getPlayerOrException()) ? 1 : 0));
        command.then(Commands.literal("undo").executes(ctx -> engine(ctx.getSource(), "calamidade terrain undo")));
        command.then(Commands.literal("stats").executes(ctx -> engine(ctx.getSource(), "calamidade terrain stats")));
        return command;
    }

    public static void clear() { LIVE.clear(); }

    /** Stops the player's lab instances (progressive fronts finish or halt per their interrupt mode). */
    public static boolean stop(ServerPlayer player) {
        var existing = LIVE.remove(player.getUUID());
        if (existing == null) return false;
        for (var handle : existing) handle.stop();
        return true;
    }

    /** Engine terrain commands (undo, stats) need operator permission; the lab just forwards them. */
    private static int engine(CommandSourceStack source, String command) {
        source.getServer().getCommands().performPrefixedCommand(source, command);
        return 1;
    }

    /** Pause, resume, cancel or report every terrain edit of the player's lab instances via {@link TerrainJobs}. */
    private static int control(CommandSourceStack source, String action) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        var handles = LIVE.get(player.getUUID());
        if (handles == null || handles.isEmpty()) {
            source.sendFailure(Component.translatable("vfxsample.terrain.none"));
            return 0;
        }
        int changed = 0;
        for (var handle : handles) {
            for (int i = 0; i < TerrainEdit.MAX_PER_EFFECT; i++) {
                var progress = TerrainJobs.progress(handle, i);
                if (progress.isEmpty()) continue;
                boolean done = switch (action) {
                    case "pause" -> TerrainJobs.pause(handle, i);
                    case "resume" -> TerrainJobs.resume(handle, i);
                    case "cancel" -> TerrainJobs.cancel(handle, i);
                    default -> {
                        var p = progress.get();
                        int edit = i;
                        source.sendSuccess(() -> Component.translatable("vfxsample.terrain.progress", edit, p.state().name(),
                            String.format(java.util.Locale.ROOT, "%.0f%%", p.fraction() * 100), p.written(), p.planned(),
                            p.released(), p.waves(), p.clock(), p.lag()), false);
                        yield true;
                    }
                };
                if (done) changed++;
            }
        }
        int count = changed;
        if (!action.equals("progress"))
            source.sendSuccess(() -> Component.translatable("vfxsample.terrain." + action, count), false);
        return count;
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
            case "hero" -> 48;
            case "colossal" -> 90;
            case "trench" -> 6;
            default -> 24;
        };
        Vec3 center = player.position().add(forward.scale(ahead));
        List<Effects.Handle> handles = new ArrayList<>();
        int columns = (int) Math.ceil(Math.sqrt(count));
        for (int i = 0; i < count; i++) {
            Vec3 offset = count == 1 ? Vec3.ZERO
                : side.scale((i % columns - (columns - 1) / 2.0) * 26).add(forward.scale((i / columns) * 26));
            Placement placement = Placement.at(center.add(offset), player.getYRot(), 0).withCaster(player);
            Effects.start(id(name), player.serverLevel(), placement).ifPresent(handles::add);
        }
        if (handles.isEmpty()) return 0;
        LIVE.put(player.getUUID(), handles);
        source.sendSuccess(() -> Component.translatable("vfxsample.terrain.started", name, handles.size()), false);
        source.sendSuccess(() -> Component.translatable("vfxsample.terrain.about." + name), false);
        return handles.size();
    }

    /** Client callbacks (screen grade and camera shake of the hero), isolated from the common registration. */
    public static final class Client {
        private Client() {}

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(id("hero"), post -> {
                var t = post.timeline();
                float charge = t.weight("charge"), after = t.weight("after");
                post.vignette(0xff0a0c2a, .3f * charge);
                post.bloom(.3f * after);
                post.shake(.4f * after * Math.max(0, 1 - (float) t.since("impact") / 40f));
            });
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(id("colossal"), post ->
                post.shake(.3f * Math.max(0, 1 - (float) post.timeline().since("impact") / 200f)));
        }
    }
}
