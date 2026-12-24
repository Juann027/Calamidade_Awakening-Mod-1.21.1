package example.vfxsample.starfall;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.calamidade_awakening.api.v1.*;
import dev.calamidade_awakening.api.v1.ParticleEmitter.Collision;
import dev.calamidade_awakening.api.v1.ParticleEmitter.Facing;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Starfall (vfx-sample 0.22.x): one orchestrated hero effect at The Shooting Star's scale, built as a single event from
 * omen to aftermath instead of a laboratory of separate techniques. The sky darkens and a burning star falls from far
 * behind; at the hit the screen strobes through one-frame ink and inverted impact styles centred on the impact, the
 * world holds still for a beat (hit-stop), a white flash decays, the crater opens outward behind a molten front, a
 * shock front runs out about 300 blocks with a distortion shell and walls of dust riding it, ejecta and sparks fly, a
 * column of light rises, cracks race across the ground, a title card names the moment and the ash settles.
 *
 * <p>Two sizes: {@code /vfxsample starfall} carves a radius-56 crater (Hyperion's size) and clears 36 blocks over it, about 800,000 planned blocks, so the server needs terrainMaxVolume of 1000000 or more; {@code /vfxsample starfall
 * huge} carves radius 88 and depth 34, past Halley's radius-84 crater. The huge crater plans more blocks than the
 * engine's default terrainMaxVolume (150000) allows: raise it in the server config to see the crater (the rest of the
 * effect plays either way).</p>
 */
public final class StarfallLab {
    private StarfallLab() {}

    static final int IMPACT = 120, LENGTH = 420;
    private static final Map<UUID, List<Effects.Handle>> LIVE = new HashMap<>();
    static final String SPARK = "vfxsample:textures/particle/spark.png", SMOKE = "vfxsample:textures/particle/smoke_sheet.png",
        EMBERS = "vfxsample:textures/particle/ember_sheet.png";
    static final int WHITE = 0xffffffff, PALE = 0xffdff4ff, ICE = 0xff8fd8ff, GOLD = 0xffffc35a, EMBER = 0xffff6a1c,
        MAGMA = 0xffd8380a, ASH = 0xff8a8680, SOOT = 0xff2a2624, INK = 0xff0a0a14, NIGHT = 0xff0b0a1c;

    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("vfxsample", name); }

    /**
     * Ground height for placing an effect at (x, z). The surface there, unless it lies in a pit: when it is more than
     * 12 blocks below the median of 16 points on rings 64 and 96 blocks out, the effect sits on that median instead.
     * The Orbital Lance leaves a shaft 48 blocks in radius and 100 deep, and placing on its floor buried the next
     * effects of the showcase; a plain crater floor or a valley close to the ground around stays where it is.
     */
    static int groundY(net.minecraft.server.level.ServerLevel level, double x, double z) {
        var type = net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES;
        int here = level.getHeight(type, (int) Math.floor(x), (int) Math.floor(z));
        int[] ring = new int[16];
        for (int k = 0; k < 16; k++) {
            double r = k % 2 == 0 ? 64 : 96, a = k * Math.PI / 8;
            ring[k] = level.getHeight(type, (int) Math.floor(x + Math.cos(a) * r), (int) Math.floor(z + Math.sin(a) * r));
        }
        java.util.Arrays.sort(ring);
        int around = (ring[7] + ring[8]) / 2;
        return here < around - 12 ? around : here;
    }

    static final ResourceLocation STARFALL = id("starfall"), HUGE = id("starfall_huge");

    /**
     * Layers that a diagnostic variant leaves out (0.22.x). With {@code -Dvfxsample.debugLayers=true} the sample also
     * registers {@code starfall_without_<layer>} for each of these, started by {@code /vfxsample starfall without
     * <layer>}, so a cost can be traced to one layer by running the variants one after another.
     */
    static final List<String> LAYERS = List.of("atmosphere", "standin", "terrain", "beams", "lights", "distortions",
        "frames", "particles", "decals", "post");
    static final boolean DEBUG_LAYERS = Boolean.getBoolean("vfxsample.debugLayers");

    public static void register() {
        build(STARFALL, 56, 26, 300, java.util.Set.of());
        build(HUGE, 88, 34, 420, java.util.Set.of());
        if (DEBUG_LAYERS) for (String layer : LAYERS) build(id("starfall_without_" + layer), 56, 26, 300, java.util.Set.of(layer));
        OrbitalLance.register();
        Convergence.register();
        Quake.register();
        Domain.register();
        Cataclysm.register();
        Singularity.register();
        Clash.register();
        Railgun.register();
    }

    private static void build(ResourceLocation id, float crater, float depth, float reach, java.util.Set<String> skip) {
        float scale = crater / 56f;
        Effects.register(id, new Effects.Definition(LENGTH, Math.min(512, reach), GOLD, Effects.Shape.NONE, Effects.Material.NONE,
            null, null).withRange(1024).withPriority(Effects.Priority.HERO));
        int front = Math.round(36 * Math.max(1, scale * .8f));
        Effects.timeline(id, Timeline.builder(LENGTH)
            .phase("omen", 0, IMPACT + 4, 30, 2)
            .phase("fall", 30, IMPACT, 20, 1)
            .phase("flash", IMPACT, IMPACT + 40, 1, 30)
            .phase("front", IMPACT, IMPACT + front + 10, 1, 12)
            .phase("pillar", IMPACT + 2, IMPACT + 110, 3, 50)
            .phase("after", IMPACT, LENGTH, 6, 120)
            .track("front", keyframe(IMPACT, 1), keyframe(IMPACT + front, reach, Timeline.Easing.EASE_OUT))
            .track("pillar", keyframe(IMPACT + 1, 0), keyframe(IMPACT + 8, 1, Timeline.Easing.EASE_OUT))
            .track("flash", keyframe(IMPACT - 1, 0), keyframe(IMPACT, 1), keyframe(IMPACT + 30, 0, Timeline.Easing.EASE_OUT))
            .track("cracks", keyframe(IMPACT, 0), keyframe(IMPACT + 26, 1, Timeline.Easing.EASE_OUT))
            .track("heat", keyframe(IMPACT, 1), keyframe(LENGTH, .1f, Timeline.Easing.EASE_OUT))
            .marker("impact", IMPACT)
            .build());

        // The crater, opened outward behind a molten front, with the burning star as the engine's stand-in.
        TerrainEdit.Builder edit = TerrainEdit.carve(craterShape(crater, depth))
            .commitAt("impact").burn(TerrainPalette.burnt(), 2).glow(MAGMA).cracks(1).smoke(1).cooling(LENGTH)
            .fill(TerrainEdit.Fill.solid("minecraft:magma_block", 4).at(0, -depth * .55f, 0))
            ;
        if (!skip.contains("standin")) edit.standIn(TerrainEdit.StandIn.sphere(Math.min(9, 6 * scale)).from(-110, 250, -190).fall(30).reveal(60)
                .trail(64).color(EMBER).build());
        edit.progressive(TerrainProgression.radial().over(Math.round(22 * scale), Timeline.Easing.EASE_OUT)
                .front(5, GOLD, 2).build());
        if (!skip.contains("terrain")) Effects.terrain(id, edit.build());

        Point center = Point.center(0, 2, 0);
        // A column of light out of the hole, and the white-hot core of the hit.
        Beam pillar = Beam.builder(Point.center(0, -depth * .5, 0), Point.center(0, 260, 0)).width(2.5f * scale, 14 * scale)
            .color(WHITE, ICE).track(Beam.Param.REVEAL, "pillar").weightPhase("pillar")
            .emission(Emission.builder().core(WHITE, 6).halo(ICE, 0xff4b6dff, 1.8f, 1.2f).body(.5f).whiteHot(.7f)
                .gradient(WHITE, ICE, 0xff4b6dff).build()).build();
        if (!skip.contains("beams")) Effects.beams(id, pillar);
        // The light along the pillar needs the pillar beam, so the variant without beams leaves it out too.
        List<Light> lights = new ArrayList<>(List.of(
            Light.point(Point.center(0, 12, 0)).color(PALE).intensity(8).radius(128).track(Light.Param.WEIGHT, "flash").build(),
            Light.point(Point.center(0, 3, 0)).color(EMBER).intensity(5).radius(Math.min(128, crater * 1.2f))
                .flicker(.2f, 4).track(Light.Param.WEIGHT, "heat").build()));
        if (!skip.contains("beams")) lights.add(1, Light.along(pillar).color(ICE).intensity(5).radius(48).build());
        if (!skip.contains("lights")) Effects.lights(id, lights.toArray(Light[]::new));

        // The shock front: a distortion shell riding the front track, chromatic at its edge; heat over the hole.
        if (!skip.contains("distortions")) Effects.distortions(id,
            Distortion.builder(Distortion.Mode.SHOCKWAVE, ScreenRegion.shell(center, 1, .12f)).strength(1)
                .track(Distortion.Param.RADIUS, "front").weightPhase("front").frequency(1).speed(.5f).chromatic(1).build(),
            Distortion.builder(Distortion.Mode.HEAT, ScreenRegion.segment(Point.center(0, 0, 0), Point.center(0, 90, 0),
                    crater * .6f, .6f)).strength(.55f).frequency(3).noise(.7f).weightPhase("after").build());

        // Strobe: six one-tick styles from the impact, then the cold grade holding through the hit-stop.
        List<ImpactFrame> frames = new ArrayList<>();
        frames.add(ImpactFrame.builder().palette(INK, 0xffbfe6ff, WHITE).threshold(.5f, .02f).posterize(3).contour(1)
            .streaks(1).contrast(1).timing(IMPACT, 1).build());
        frames.add(ImpactFrame.builder().palette(INK, 0xffbfe6ff, WHITE).threshold(.5f, .02f).posterize(3).contour(1)
            .invert(1).streaks(.8f).timing(IMPACT + 1, 1).build());
        frames.add(ImpactFrame.builder().palette(0xff020414, 0xff1c5cff, ICE, WHITE).threshold(.45f, .04f).posterize(4)
            .contour(.8f).halftone(.6f).streaks(.9f).timing(IMPACT + 2, 1).build());
        frames.add(ImpactFrame.builder().palette(INK, 0xffbfe6ff, WHITE).threshold(.5f, .02f).posterize(3).contour(1)
            .invert(1).streaks(.8f).timing(IMPACT + 3, 1).build());
        frames.add(ImpactFrame.builder().palette(INK, WHITE).threshold(.42f, .01f).contour(.4f).timing(IMPACT + 4, 1).build());
        frames.add(ImpactFrame.builder().palette(INK, 0xffbfe6ff, WHITE).threshold(.5f, .02f).posterize(3).contour(1)
            .streaks(1).contrast(1).timing(IMPACT + 5, 2).build());
        if (!skip.contains("frames")) Effects.impactFrames(id, frames.toArray(ImpactFrame[]::new));
        if (!skip.contains("frames")) Effects.hitStop(id, HitStop.at(IMPACT + 6, 9).fps(12).desaturate(.85f).range(reach * 2).build());
        if (!skip.contains("frames")) Effects.titleCards(id, TitleCard.at(IMPACT + 34, 110).text("vfxsample.starfall.title")
            .subtitle(id.equals(HUGE) ? "vfxsample.starfall.subtitle.huge" : "vfxsample.starfall.subtitle")
            .color(WHITE).accent(GOLD).scale(5).tracking(.45f).veil(.6f).bars(.11f).reveal(.8f).range(reach * 2).build());

        // Sky: an omen of dusk that darkens as the star falls, then an ash haze after the hit.
        if (!skip.contains("atmosphere")) Effects.atmosphere(id, Atmosphere.builder().sky(NIGHT, 0xff3b2350, .75f).fog(0xff2a1c30, .1f, 40, 400)
            .ambient(0xff6a4cff, .2f).exposure(.82f).weightPhase("omen").build());

        // Particles: ejecta, sparks, chunky debris, three dust walls riding the front, a steam column and embers.
        float r = Math.min(128, crater);
        List<ParticleEmitter> emitters = new ArrayList<>(List.of(
            ParticleEmitter.at(Point.center(0, 1, 0)).hemisphere(crater * .25f).burstAt("impact", 2500).speed(18, 55)
                .gravity(24).drag(.4f).lifetime(30, 70).size(.08f, .16f).colors(WHITE, GOLD, EMBER, MAGMA)
                .blend(Trail.Blend.ADDITIVE).intensity(4).texture(SPARK).facing(Facing.VELOCITY).stretch(.05f)
                .collide(Collision.BOUNCE, .3f, 2).maxParticles(2500).build(),
            ParticleEmitter.at(Point.center(0, 2, 0)).hemisphere(crater * .3f).burstAt("impact", 800).speed(10, 34)
                .gravity(28).drag(.2f).lifetime(50, 110).size(.5f, 1.4f).colors(SOOT, 0xff4a3a30, ASH)
                .texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.RANDOM, 0).rotation(0, 360).spin(-180, 180)
                .lit().collide(Collision.SETTLE, 0, 1).maxParticles(800).build(),
            ParticleEmitter.at(Point.center(0, 1, 0)).ring(r * .5f, 6).burstAt("impact", 500).radial(26).speed(.5f, 3)
                .spread(40).acceleration(0, 2.2f, 0).drag(.9f).turbulence(1.4f, .2f).lifetime(140, 260)
                .size(3, 6.5f).sizeOverLife(Trail.Curve.smooth(.5f, 2.4f)).alphaOverLife(Trail.Curve.smoothPoints(0, .8f, .55f, 0))
                .colors(0xff9a9086, ASH, 0xffc8c0b6).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0)
                .rotation(0, 360).spin(-10, 10).lit().maxParticles(500).build(),
            ParticleEmitter.at(Point.center(0, 1, 0)).ring(r, 10).burstAtTick(IMPACT + 8, 700).radial(48).speed(.5f, 2)
                .spread(30).acceleration(0, 1.6f, 0).drag(.6f).turbulence(1.6f, .15f).lifetime(160, 300)
                .size(4, 8).sizeOverLife(Trail.Curve.smooth(.6f, 2.2f)).alphaOverLife(Trail.Curve.smoothPoints(0, .7f, .5f, 0))
                .colors(0xffa09890, ASH, 0xffd8d0c6).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0)
                .rotation(0, 360).spin(-8, 8).lit().maxParticles(700).build(),
            ParticleEmitter.at(Point.center(0, 1, 0)).ring(Math.min(128, r * 1.6f), 14).burstAtTick(IMPACT + 16, 900)
                .radial(64).speed(.5f, 2).spread(30).acceleration(0, 1.2f, 0).drag(.45f).turbulence(1.8f, .12f)
                .lifetime(180, 320).size(5, 10).sizeOverLife(Trail.Curve.smooth(.6f, 2)).alphaOverLife(Trail.Curve.smoothPoints(0, .6f, .45f, 0))
                .colors(0xffb0a8a0, 0xffd8d0c6, 0xffe8e2da).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0)
                .rotation(0, 360).spin(-6, 6).lit().maxParticles(900).build(),
            ParticleEmitter.at(Point.center(0, 0, 0)).disc(crater * .35f).startAt("impact").rate(60).speed(4, 9).spread(12)
                .acceleration(0, 3, 0).drag(.3f).turbulence(1, .3f).lifetime(120, 220).size(2.5f, 5)
                .sizeOverLife(Trail.Curve.smooth(.5f, 3)).alphaOverLife(Trail.Curve.smoothPoints(0, .55f, .35f, 0))
                .colors(0xffe8e8f0, 0xffb8b8c8, 0xff707080).texture(SMOKE).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0)
                .rotation(0, 360).spin(-6, 6).lit().emitPhase("after").maxParticles(1200).build(),
            ParticleEmitter.at(Point.center(0, 0, 0)).disc(crater * .8f).startAt("impact").rate(80).speed(.8f, 3).spread(30)
                .acceleration(0, 1.2f, 0).drag(.4f).turbulence(1.4f, .5f).lifetime(60, 140).size(.08f, .14f)
                .colors(0xffffe8a0, GOLD, EMBER, MAGMA).alphaOverLife(Trail.Curve.points(1, 1, .8f, 0)).texture(EMBERS)
                .sheet(4, 1, 4, ParticleEmitter.Animation.RANDOM, 0).pixelated().blend(Trail.Blend.ADDITIVE).intensity(3)
                .track(ParticleEmitter.Param.RATE, "heat").maxParticles(1000).build()));
        // Sparks along the pillar need the pillar beam, like its light.
        if (!skip.contains("beams")) emitters.add(ParticleEmitter.along(pillar).rate(300).radial(3).lifetime(20, 40)
            .size(.1f, .2f).colors(WHITE, ICE).blend(Trail.Blend.ADDITIVE).intensity(3).emitPhase("pillar")
            .maxParticles(600).build());
        if (!skip.contains("particles")) Effects.particles(id, emitters.toArray(ParticleEmitter[]::new));

        // Ground: cracks racing out past the rim, a scorched ring and the glowing core.
        float decal = Math.min(Decal.MAX_SIZE, crater * 1.1f);
        if (!skip.contains("decals")) Effects.decals(id,
            Decal.ground(Point.center(), decal).pattern(Decal.Pattern.CRACKS).blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.95f)
                .glow(EMBER, 3).reveal(Decal.Reveal.RADIAL, 2.5f).track(Decal.Param.REVEAL, "cracks").cooling(LENGTH - IMPACT, MAGMA)
                .startAt("impact").fade(1, 80).persist(600).build(),
            Decal.ground(Point.center(), Math.min(Decal.MAX_SIZE, crater * .9f)).pattern(Decal.Pattern.SCORCH)
                .blend(Decal.Blend.MULTIPLY).color(SOOT).alpha(.85f).glow(MAGMA, 2).cooling(LENGTH - IMPACT, 0xff3a0a02)
                .startAt("impact").fade(2, 120).persist(900).build());
    }

    /**
     * The crater. One crater primitive reaches radius 64 at most, so a wider one is a central bowl ringed by six
     * shallower bowls 44 blocks out, which reads as one rough crater about {@code radius} wide. Each bowl also clears
     * the space above it (36 blocks, 28 for the huge one), so trees and hills over it go with the hit.
     */
    static TerrainShape craterShape(float radius, float depth) {
        TerrainShape core = TerrainShape.sphere(Math.min(14, radius * .2f)).offset(0, -depth * .35f, 0);
        // rough() goes on the union, not on its parts (TerrainShape refuses a union of roughened shapes).
        // The blast also clears what stands over the bowl (clearance): trees and hills over a crater that only cut
        // the ground hid it in the first pictures, and a hit of this size flattens them.
        if (radius <= 64) return TerrainShape.crater(radius, depth).profile(2).clearance(36).union(core).rough(2.2f, 5);
        float ring = radius - 44;
        TerrainShape shape = TerrainShape.crater(64, depth).profile(2).clearance(28).union(core);
        for (int i = 0; i < 6; i++) {
            double a = Math.toRadians(i * 60 + 15);
            shape = shape.union(TerrainShape.crater(ring, depth * .7f).profile(2).clearance(28)
                .offset((float) (Math.cos(a) * 44), 0, (float) (Math.sin(a) * 44)));
        }
        return shape.rough(2.6f, 6);
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("starfall")
            .executes(ctx -> start(ctx.getSource(), STARFALL, 90))
            .then(Commands.literal("huge").executes(ctx -> start(ctx.getSource(), HUGE, 150)))
            .then(Commands.literal("without").requires(s -> DEBUG_LAYERS)
                .then(Commands.argument("layer", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .executes(ctx -> start(ctx.getSource(), id("starfall_without_"
                        + com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "layer")), 90))))
            .then(Commands.literal("stop").executes(ctx -> stop(ctx.getSource().getPlayerOrException()) ? 1 : 0));
    }

    /** {@code /vfxsample lance}: the Orbital Lance. */
    public static LiteralArgumentBuilder<CommandSourceStack> lanceCommand() { return OrbitalLance.command(); }

    /** {@code /vfxsample convergence}: three strikes on one point, comic panels and a title. */
    public static LiteralArgumentBuilder<CommandSourceStack> convergenceCommand() { return Convergence.command(); }

    /** {@code /vfxsample quake}: a blow whose shock front throws up the ground as it passes. */
    public static LiteralArgumentBuilder<CommandSourceStack> quakeCommand() { return Quake.command(); }

    /** {@code /vfxsample domain}: the caster closes the sky under a dome of light. */
    public static LiteralArgumentBuilder<CommandSourceStack> domainCommand() { return Domain.command(); }

    /** {@code /vfxsample cataclysm}: five chapters, from an omen to a crater of radius 56. */
    public static LiteralArgumentBuilder<CommandSourceStack> cataclysmCommand() { return Cataclysm.command(); }

    /** {@code /vfxsample singularity}: a black hole that eats the ground and bursts. */
    public static LiteralArgumentBuilder<CommandSourceStack> singularityCommand() { return Singularity.command(); }

    /** {@code /vfxsample clash}: two beams struggle, then one breaks through. */
    public static LiteralArgumentBuilder<CommandSourceStack> clashCommand() { return Clash.command(); }

    /** {@code /vfxsample railgun}: an orbital shot that erases a radius-200 column of the world. */
    public static LiteralArgumentBuilder<CommandSourceStack> railgunCommand() { return Railgun.command(); }

    public static void clear() { LIVE.clear(); }

    public static boolean stop(ServerPlayer player) {
        var existing = LIVE.remove(player.getUUID());
        if (existing == null) return false;
        for (var handle : existing) handle.stop();
        return true;
    }

    private static int start(CommandSourceStack source, ResourceLocation id, double distance) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        stop(player);
        Vec3 look = player.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0, look.z).normalize();
        Vec3 target = player.position().add(forward.scale(distance));
        int y = StarfallLab.groundY(player.serverLevel(), target.x, target.z);
        Vec3 at = new Vec3(target.x, y, target.z);
        var handle = Effects.start(id, player.serverLevel(), Placement.at(at, player.getYRot(), 0).withCaster(player));
        if (handle.isEmpty()) return 0;
        LIVE.put(player.getUUID(), List.of(handle.get()));
        source.sendSuccess(() -> Component.translatable(id.equals(HUGE) ? "vfxsample.starfall.started.huge" : "vfxsample.starfall.started"), false);
        return 1;
    }

    /** Client side: screen envelopes after the Shooting Star family's choreography, scaled by distance. */
    public static final class Client {
        private Client() {}

        public static void setup() {
            OrbitalLance.Client.setup();
            Convergence.Client.setup();
            Quake.Client.setup();
            Domain.Client.setup();
            Cataclysm.Client.setup();
            Singularity.Client.setup();
            Clash.Client.setup();
            Railgun.Client.setup();
            List<ResourceLocation> ids = new ArrayList<>(List.of(STARFALL, HUGE));
            if (DEBUG_LAYERS) for (String layer : LAYERS) if (!layer.equals("post")) ids.add(id("starfall_without_" + layer));
            for (ResourceLocation id : ids) {
                double reach = id.equals(HUGE) ? 900 : 700;
                dev.calamidade_awakening.api.v1.client.AddonLayers.post(id, post -> {
                    // Viewers far away still feel it: never below 15%.
                    float near = (float) Math.max(.15, Math.min(1, 1 - post.distance() / reach));
                    double t = (post.age() - IMPACT) / 20.0;
                    var tl = post.timeline();
                    if (t < 0) {
                        double fall = tl.weight("fall");
                        post.vignette(0xff120a24, (float) (.35 * tl.weight("omen")));
                        post.aberration((float) (.25 * fall * fall));
                        post.shake((float) (.18 * fall * fall * fall) * near);
                        return;
                    }
                    // A white frame that fades in about a fifth of a second, as the addons' blows do; a longer or
                    // brighter flash washed the whole screen out in the CI pictures.
                    float flash = t < .05 ? 1 : (float) Math.exp(-(t - .05) * 10);
                    post.flash(WHITE, .9f * flash * near);
                    post.zoomBlur(window(t, 0, .03, .35, 1.4) * .6f * near);
                    post.shake(window(t, 0, .05, .8, 3.5) * .9f * near);
                    post.aberration(window(t, 0, .05, .6, 3) * near);
                    post.bloom(window(t, 0, .3, 1.5, 3.5) * .5f * near);
                    post.vignette(0xff0a2c55, window(t, 0, .2, 3, 6) * .55f * near);
                    post.desaturate(window(t, .5, 1.5, 5, 9) * .25f * near);
                    post.grain(window(t, 0, .1, 2, 4) * .35f * near);
                });
            }
        }

        /** 0 before {@code in0}, up to 1 at {@code in1}, held to {@code out0}, down to 0 at {@code out1}. */
        static float window(double t, double in0, double in1, double out0, double out1) {
            if (t <= in0 || t >= out1) return 0;
            if (t < in1) return (float) ((t - in0) / (in1 - in0));
            if (t <= out0) return 1;
            return (float) ((out1 - t) / (out1 - out0));
        }
    }
}
