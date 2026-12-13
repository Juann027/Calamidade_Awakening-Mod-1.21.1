package example.vfxsample.space;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.calamidade_awakening.api.v1.Beam;
import dev.calamidade_awakening.api.v1.Celestial.Solid;
import dev.calamidade_awakening.api.v1.CinematicCamera;
import dev.calamidade_awakening.api.v1.CinematicCamera.Shot;
import dev.calamidade_awakening.api.v1.CinematicObject;
import dev.calamidade_awakening.api.v1.CinematicPath;
import dev.calamidade_awakening.api.v1.CinematicScene;
import dev.calamidade_awakening.api.v1.CinematicWindow;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Model;
import dev.calamidade_awakening.api.v1.ParticleEmitter;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.SkyAnchor;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.SkyModel;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Timeline.Easing;
import dev.calamidade_awakening.api.v1.Trail;
import example.vfxsample.celestial.CelestialLab;
import example.vfxsample.cosmos.CosmosLab;
import example.vfxsample.models.ModelLab;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Synthetic Space Laboratory (VFX Sample 1.17.1, engine 0.17.1 Experimental): {@link CinematicScene synthetic cinematic
 * scenes} in the {@code space} category of the one Celestial Laboratory ({@link CelestialLab}), so they share its
 * lifecycle, listing, {@code stop} and F7 inspection: {@code /vfxsample space <demo>} (also
 * {@code /vfxsample celestial space <demo>}), {@code /vfxsample space stress <n> [models|bodies|mixed]}, {@code list}
 * and {@code stop}. It reuses the 0.17.0 Model Laboratory assets (satellite, station, planet, orrery, leviathan, portal)
 * and the analytic bodies of the celestial chapter; nothing here is private to the sample: public API only.
 *
 * <ul>
 * <li>{@code orbit}: a planet, its moon and a satellite on orbits, lit by a star of the scene, 150 blocks away (walk to
 * see the parallax);</li>
 * <li>{@code approach}: the camera flies toward a planet that starts as the sky's planet (same direction and size) and
 * grows until it fills the view;</li>
 * <li>{@code station}: full immersion: a spacecraft approaches a spinning station over a giant planet, the camera
 * follows it, then orbits the station;</li>
 * <li>{@code creature}: a leviathan crosses the sky and comes down to the player, ending among the terrain (near-world
 * stage);</li>
 * <li>{@code portal}: a portal opens in front of the player onto another system (a window into a synthetic
 * environment);</li>
 * <li>{@code battle}: a fleet against a leviathan around a mothership, with beams, lights and particles reaching the
 * ships through {@link Point#cinematic};</li>
 * <li>{@code hero}: a HERO-priority shooting-star cinematic: a burning star streaks past a ringed giant, the camera
 * chasing it through full immersion, sparks trailing it;</li>
 * <li>{@code stress <n> [profile]}: n objects (16 per scene, at most 4 scenes) of models, analytic bodies or both.</li>
 * </ul>
 * The sequences ({@code approach}, {@code station}, {@code creature}, {@code battle}, {@code hero}) play once and end
 * by themselves, giving the camera back; {@code orbit}, {@code portal} and {@code stress} hold until {@code stop}.
 */
public final class SpaceLab {
    private SpaceLab() {}

    /** Stress profiles: what the stress scenes are made of. */
    public enum Profile { MODELS, BODIES, MIXED }

    /** Objects per stress scene. */
    static final int STRESS_OBJECTS = 16;
    /** Stress scenes per profile (the ULTRA scene cap). */
    static final int STRESS_SCENES = 4;
    private static final Map<Profile, List<ResourceLocation>> STRESS = new EnumMap<>(Profile.class);

    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("vfxsample", "space_" + name); }

    static ResourceLocation effect(String name, Timeline timeline, CinematicScene scene, boolean hero) {
        ResourceLocation id = id(name);
        Effects.Definition def = new Effects.Definition(timeline.duration(), 4, 0xffa0c8ff, Effects.Shape.NONE, Effects.Material.NONE,
            null, null).withRange(hero ? 64 : 1024);
        if (hero) def = def.withPriority(Effects.Priority.HERO);
        Effects.register(id, def);
        Effects.timeline(id, timeline);
        Effects.cinematic(id, scene);
        return id;
    }

    private static void demo(String name, String summary, ResourceLocation... ids) {
        CelestialLab.add(CelestialLab.Category.SPACE, name, summary, ids);
    }

    static SkyModel look(Model model, String clip) {
        SkyModel.Builder b = SkyModel.of(model);
        if (clip != null) b.animate(Model.Animation.loop(clip).build());
        return b.build();
    }

    private static SkyImage body(Solid.Builder solid) { return SkyImage.body(solid.build()).build(); }

    // ------------------------------------------------------------------------------------------------ demos

    public static void register() {
        CameraLab.register();
        // orbit: anchored 150 blocks north and 60 up, sky stage (world range 0); walking shows the parallax.
        Timeline hold = Timeline.builder(600).sustain(40, 520).build();
        demo("orbit", "a planet, its moon and a satellite on orbits, lit by a star of the scene; walk for parallax",
            effect("orbit", hold, CinematicScene.builder()
                .object(CinematicObject.image("star", body(CosmosLab.star())).position(-900, 260, -700).size(90).build())
                .object(CinematicObject.image("planet", body(CosmosLab.earth(SkyAnchor.sun()))).position(0, 0, 0).size(44).spin(4).build())
                .object(CinematicObject.image("moon", body(CosmosLab.rockMoon())).parent("planet").orbit(40, 24, 0, 12).size(9).build())
                .object(CinematicObject.model("sat", look(ModelLab.SATELLITE, "idle")).parent("planet").orbit(30, 9, 120, -25)
                    .facing(CinematicObject.Facing.PATH).size(4).build())
                .light("star").origin(0, 60, -150).worldRange(0).build(), false));

        // approach: the sky's planet (same direction and size) taken over by the scene; the camera flies to it.
        Timeline fly = Timeline.builder(320)
            .track("travel", keyframe(0, 0f), keyframe(120, 120f, Easing.EASE_IN), keyframe(300, 300f, Easing.EASE_OUT))
            .track("fov", keyframe(0, 70f), keyframe(260, 48f, Easing.EASE_IN_OUT))
            .build();
        ResourceLocation approach = effect("approach", fly, CinematicScene.builder()
            .object(CinematicObject.image("planet", body(CosmosLab.giant(12))).fromSky(0, 22, 9, 20000).spin(2)
                .replaces("space_far_giant").build())
            .object(CinematicObject.image("moon", body(CosmosLab.rockMoon())).parent("planet").orbit(2600, 60, 30, 8).size(500).build())
            .object(CinematicObject.image("sun", body(CosmosLab.star())).position(-60000, 30000, -10000).size(9000).build())
            .light("sun").mode(CinematicScene.Mode.DETACHED)
            .camera(CinematicCamera.builder().shot(Shot.path(CinematicPath.smooth()
                    .key(0, 0, 0, 0).key(120, 0, 600, -6000).key(300, 0, 1700, -14800).build())
                .pathTimeTrack("travel").lookAt("planet").fovTrack("fov").blend(20).build()).build())
            .build(), false);
        Effects.images(approach, SkyImage.body(CosmosLab.giant(12).light(SkyAnchor.sun()).build()).id("space_far_giant")
            .direction(0, 22).size(9).build());
        demo("approach", "the sky's ringed giant grows as the camera flies to it (continuity with the sky object)", approach);

        // station: full immersion over a giant planet; a ship approaches the station and docks.
        Timeline dock = Timeline.builder(480)
            .track("crane", keyframe(0, 0f), keyframe(140, 9f, Easing.SMOOTH), keyframe(280, 0f, Easing.SMOOTH))
            .oscillator("drift", Timeline.Wave.SINE, 0, .45f, 160)
            .track("open", keyframe(0, 0f), keyframe(40, 1f, Easing.EASE_OUT), keyframe(440, 1f), keyframe(480, 0f, Easing.EASE_IN))
            .build();
        demo("station", "full immersion: a ship approaches a spinning station over a giant planet; follow, then orbit",
            effect("station", dock, CinematicScene.builder()
                .object(CinematicObject.image("giant", body(CosmosLab.giant(18))).position(0, -26000, -42000).size(40000).spin(1).build())
                .object(CinematicObject.image("sun", body(CosmosLab.star())).position(70000, 30000, -90000).size(8000).build())
                .object(CinematicObject.model("station", look(ModelLab.STATION, "spin")).position(0, 0, -500).size(160)
                    .orientation(0, -10, 0).build())
                .object(CinematicObject.model("ship", look(ModelLab.SATELLITE, "idle")).size(10).facing(CinematicObject.Facing.PATH)
                    .path(CinematicPath.smooth().key(0, -260, 120, 260).key(200, -120, 40, -180).key(360, -20, 6, -430)
                        .key(480, 0, 0, -460).build()).build())
                .light("sun").lightColor(0xfffff0d8, 1.3f).ambient(.12f, 0xff6070a0)
                .mode(CinematicScene.Mode.DETACHED)
                .window(CinematicWindow.full().opennessTrack("open").background(0xff02040c, 0xff0a0818).stars(.8f).build())
                .camera(CinematicCamera.builder()
                    .shot(Shot.follow("ship", 6, 4, -34).offsetTracks(null, "crane", null).angleTracks("drift", null).lookAt("ship").ticks(0, 300).build())
                    .shot(Shot.orbit("station", 320, 18, 10).startAngle(200).ticks(300, 480).blend(40, Easing.EASE_IN_OUT).build())
                    .build())
                .build(), false));

        // creature: anchored at the player; a leviathan comes down the sky and ends near, with the world's depth.
        Timeline dive = Timeline.builder(460).build();
        demo("creature", "a leviathan crosses the sky and comes down to the player (sky to near-world stage)",
            effect("creature", dive, CinematicScene.builder()
                .object(CinematicObject.model("leviathan", SkyModel.of(ModelLab.LEVIATHAN).animate(Model.Animation.loop("swim").build(),
                        Model.Animation.once("roar").offset(-17).build()).build())
                    .size(36).facing(CinematicObject.Facing.PATH)
                    .path(CinematicPath.smooth().key(0, -700, 260, -900).key(140, 200, 180, -520).key(260, 120, 60, -160)
                        .key(340, -10, 20, -52).key(460, -46, 14, -40).build()).build())
                .worldRange(96).build(), false));

        // portal: the frame stands in the world (near-world stage); a second scene is seen through it.
        Timeline open = Timeline.builder(500)
            .track("open", keyframe(0, 0f), keyframe(70, 1f, Easing.EASE_OUT), keyframe(430, 1f), keyframe(500, 0f, Easing.EASE_IN))
            .sustain(40, 440).build();
        ResourceLocation frame = effect("portal_frame", open, CinematicScene.builder()
            .object(CinematicObject.model("gate", SkyModel.of(ModelLab.PORTAL).unlit()
                    .animate(Model.Animation.hold("open").build(), Model.Animation.loop("swirl").build()).build())
                .position(0, 4, -14).size(7).build())
            .worldRange(64).build(), false);
        Effects.lights(frame, Light.point(Point.cinematic("gate")).color(0xffc080ff).intensity(1.6f).radius(10).build());
        ResourceLocation beyond = effect("portal_beyond", open, CinematicScene.builder()
            .object(CinematicObject.empty("gate").position(0, 4, -14).build())
            .object(CinematicObject.image("sun", body(CosmosLab.star().colors(0xffd0e0ff, 0xff6090ff, 0xffffffff))).position(400, 300, -3000)
                .size(240).build())
            .object(CinematicObject.image("world", body(CosmosLab.earth(SkyAnchor.sun()).colors(0xff3a1a5a, 0xff7a3f6a, 0xffb07090, 0xfff0e0ff)))
                .position(-200, -150, -1400).size(700).spin(3).build())
            .object(CinematicObject.model("orrery", look(ModelLab.ORRERY, "spin")).position(10, 8, -160).size(40).build())
            .light("sun")
            .window(CinematicWindow.portal("gate", 2.6).planar().opennessTrack("open").feather(.18f).background(0xff060418, 0xff200a30).stars(.9f).build())
            .build(), false);
        demo("portal", "a portal opens in front of the player onto another system (near-world frame, window scene)", frame, beyond);

        // battle: a fleet against a leviathan around a mothership; beams, lights and sparks reach the ships.
        Timeline fight = Timeline.builder(600).phase("fire", 80, 520, 10, 20).build();
        ResourceLocation battle = effect("battle", fight, CinematicScene.builder()
            .object(CinematicObject.model("mother", look(ModelLab.STATION, "spin")).position(0, 0, 0).size(60).orientation(30, -8, 0).build())
            .object(CinematicObject.model("leviathan", look(ModelLab.LEVIATHAN, "swim")).parent("mother").orbit(70, 30, 0, 14)
                .facing(CinematicObject.Facing.PATH).size(30).build())
            .object(CinematicObject.model("a", look(ModelLab.SATELLITE, "idle")).parent("mother").orbit(42, 16, 0, -10)
                .facing(CinematicObject.Facing.PATH).size(5).build())
            .object(CinematicObject.model("b", look(ModelLab.SATELLITE, "idle")).parent("mother").orbit(48, 18, 120, 6)
                .facing(CinematicObject.Facing.PATH).size(5).build())
            .object(CinematicObject.model("c", look(ModelLab.SATELLITE, "idle")).parent("mother").orbit(55, 21, 240, 20)
                .facing(CinematicObject.Facing.PATH).size(5).build())
            .object(CinematicObject.image("sun", body(CosmosLab.star())).position(-3000, 1500, -2000).size(300).build())
            .light("sun").origin(0, 50, -110).worldRange(160)
            .camera(CinematicCamera.builder()
                .shot(Shot.orbit("mother", 150, 20, 8).startAngle(90).ticks(0, 300).build())
                .shot(Shot.follow("a", 4, 3, -18).lookAt("leviathan").ticks(300, 600).blend(30).build())
                .build())
            .build(), false);
        String[] ships = {"a", "b", "c"};
        Beam[] beams = new Beam[ships.length];
        for (int i = 0; i < ships.length; i++)
            beams[i] = Beam.builder(Point.cinematic(ships[i]), Point.cinematic("leviathan")).width(.18f, 1.2f)
                .color(0xffffffff, 0xff40c0ff).intensity(1.5f).pulses(3, 2, 3).weightPhase("fire").build();
        Effects.beams(battle, beams);
        Effects.lights(battle, Light.point(Point.cinematic("leviathan")).color(0xff60f0ff).intensity(2f).radius(24).weightPhase("fire").build());
        Effects.particles(battle, ParticleEmitter.at(Point.cinematic("leviathan")).sphere(4).rate(90).speed(4, 9).spread(180).drag(1)
            .lifetime(10, 22).size(.15f, .3f).colors(0xffffffff, 0xff60d0ff).blend(Trail.Blend.ADDITIVE).intensity(2)
            .emitPhase("fire").maxParticles(400).build());
        demo("battle", "a fleet against a leviathan around a mothership; beams, lights and sparks on scene points", battle);

        // hero: a shooting star streaks past a ringed giant; HERO priority, full immersion, the camera chasing it.
        Timeline streak = Timeline.builder(420)
            .track("open", keyframe(0, 0f), keyframe(30, 1f, Easing.EASE_OUT), keyframe(390, 1f), keyframe(420, 0f, Easing.EASE_IN))
            .track("roll", keyframe(0, 0f), keyframe(200, 25f, Easing.EASE_IN_OUT), keyframe(420, -10f, Easing.EASE_IN_OUT))
            .track("fov", keyframe(0, 62f), keyframe(240, 84f, Easing.EASE_IN), keyframe(420, 70f, Easing.EASE_OUT))
            .phase("burn", 0, 420, 10, 30).build();
        ResourceLocation hero = effect("hero", streak, CinematicScene.builder()
            .object(CinematicObject.image("giant", body(CosmosLab.giant(24))).position(0, -900, -2600).size(2400).spin(2).build())
            .object(CinematicObject.image("moon", body(CosmosLab.rockMoon())).parent("giant").orbit(2200, 90, 60, 10).size(160).build())
            .object(CinematicObject.image("star", SkyImage.body(CosmosLab.star().colors(0xffffffff, 0xff80c0ff, 0xffffffff).build())
                    .emission(CosmosLab.corona(0xffc0e0ff, 0xff4080ff)).build())
                .size(6).facing(CinematicObject.Facing.PATH).path(CinematicPath.smooth().key(0, -400, 300, 200).key(140, -120, 60, -600).key(280, 120, -140, -1500)
                    .key(420, 300, -420, -2300).build()).build())
            .object(CinematicObject.image("sun", body(CosmosLab.star())).position(-9000, 4000, -6000).size(900).build())
            .light("sun").mode(CinematicScene.Mode.DETACHED)
            .window(CinematicWindow.full().opennessTrack("open").background(0xff010208, 0xff0c0614).stars(1).build())
            .camera(CinematicCamera.builder()
                .shot(Shot.follow("star", 3, 2, -22).lookAt("star").fovTrack("fov").rollTrack("roll").ticks(0, 280).build())
                .shot(Shot.fixed(-200, 40, -1200).lookAt("giant").fovTrack("fov").ticks(280, 420).blend(50, Easing.EASE_IN_OUT).build())
                .build())
            .build(), true);
        Effects.particles(hero, ParticleEmitter.at(Point.cinematic("star")).sphere(1.2f).rate(220).speed(0, 1.5f).drag(2).lifetime(16, 30)
            .size(.12f, .26f).colors(0xffffffff, 0xff80c0ff, 0xff3050ff).blend(Trail.Blend.ADDITIVE).intensity(2.5f)
            .emitPhase("burn").maxParticles(800).build());
        Effects.lights(hero, Light.point(Point.cinematic("star")).color(0xffa0d0ff).intensity(2.4f).radius(18).weightPhase("burn").build());
        demo("hero", "HERO: a shooting star streaks past a ringed giant; the camera chases it through full immersion", hero);

        // Local free-look environment. The same range controls distribution and the client fade.
        Timeline domain = Timeline.builder(400).sustain(40, 360)
            .track("open", keyframe(0, 0), keyframe(35, 1, Easing.SMOOTH),
                keyframe(360, 1), keyframe(400, 0, Easing.SMOOTH)).build();
        demo("domain", "a local free-look star field with a ringed giant, 64 blocks",
            effect("domain", domain, CinematicScene.builder().mode(CinematicScene.Mode.DETACHED)
                .object(CinematicObject.image("giant", body(CosmosLab.giant(18)))
                    .position(0, 220, -1200).size(840).spin(3).build())
                .window(CinematicWindow.full().opennessTrack("open")
                    .background(0xff040414, 0xff1c0b36).stars(1).build()).build(), true));

        // stress: four scenes per profile of 16 objects each (one ring per scene), anchored around the player.
        Timeline long_ = Timeline.builder(1200).sustain(40, 1120).build();
        Model[] models = {ModelLab.SATELLITE, ModelLab.ORRERY, ModelLab.LEVIATHAN, ModelLab.PORTAL};
        String[] clips = {"idle", "spin", "swim", "swirl"};
        for (Profile p : Profile.values()) {
            List<ResourceLocation> scenes = new ArrayList<>();
            for (int s = 0; s < STRESS_SCENES; s++) {
                CinematicScene.Builder b = CinematicScene.builder();
                for (int k = 0; k < STRESS_OBJECTS; k++) {
                    double a = Math.toRadians(k * 360.0 / STRESS_OBJECTS + s * 11), r = 90 + s * 25, y = 30 + s * 12 + (k % 4) * 6;
                    double x = Math.sin(a) * r, z = -Math.cos(a) * r;
                    boolean model = p == Profile.MODELS || p == Profile.MIXED && k % 2 == 0;
                    CinematicObject o = model
                        ? CinematicObject.model("o" + k, look(models[k % 4], clips[k % 4])).position(x, y, z).size(8)
                            .orbit(6, 10 + k % 5, k * 40, 15).facing(CinematicObject.Facing.CAMERA).build()
                        : CinematicObject.image("o" + k, body(k % 3 == 0 ? CosmosLab.giant(10) : CosmosLab.rockMoon())).position(x, y, z)
                            .size(10).spin(6).orbit(6, 12 + k % 5, k * 40, 15).build();
                    b.object(o);
                }
                scenes.add(effect("stress_" + p.name().toLowerCase(java.util.Locale.ROOT) + "_" + s, long_, b.worldRange(0).build(), false));
            }
            STRESS.put(p, scenes);
        }
    }

    // ------------------------------------------------------------------------------------------------ commands

    /**
     * {@code /vfxsample space ...}: a shortcut of the Celestial Laboratory's {@code space} category, with
     * {@code stress <n> [models|bodies|mixed]} (16 objects per scene, at most {@value #STRESS_SCENES} scenes), {@code list},
     * {@code stop} and {@code reset}.
     */
    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        LiteralArgumentBuilder<CommandSourceStack> root = CelestialLab.categoryAlias("space", CelestialLab.Category.SPACE);
        int max = STRESS_OBJECTS * STRESS_SCENES;
        root.then(Commands.literal("stress").then(Commands.argument("n", IntegerArgumentType.integer(1, max))
            .executes(ctx -> stress(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "n"), Profile.MIXED))
            .then(Commands.argument("profile", StringArgumentType.word())
                .suggests((ctx, b) -> {
                    for (Profile p : Profile.values()) b.suggest(p.name().toLowerCase(java.util.Locale.ROOT));
                    return b.buildFuture();
                })
                .executes(ctx -> {
                    String name = StringArgumentType.getString(ctx, "profile").toUpperCase(java.util.Locale.ROOT);
                    Profile p;
                    try {
                        p = Profile.valueOf(name);
                    } catch (IllegalArgumentException e) {
                        ctx.getSource().sendFailure(net.minecraft.network.chat.Component.literal("profiles: models, bodies, mixed"));
                        return 0;
                    }
                    return stress(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "n"), p);
                }))));
        return root;
    }

    private static int stress(CommandSourceStack source, int n, Profile profile) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        List<ResourceLocation> scenes = STRESS.getOrDefault(profile, List.of());
        int count = Math.min(scenes.size(), (n + STRESS_OBJECTS - 1) / STRESS_OBJECTS);
        return CelestialLab.startIds(source, "space stress " + count * STRESS_OBJECTS + " " + profile.name().toLowerCase(java.util.Locale.ROOT),
            scenes.subList(0, count).toArray(ResourceLocation[]::new));
    }
}
