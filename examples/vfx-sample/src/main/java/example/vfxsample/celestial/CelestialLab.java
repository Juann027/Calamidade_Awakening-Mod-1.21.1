package example.vfxsample.celestial;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.calamidade_awakening.api.v1.Backdrop;
import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.EffectSource;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Placement;
import dev.calamidade_awakening.api.v1.Sky;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Timeline.Easing;
import example.vfxsample.celestial.examples.BossNight;
import example.vfxsample.celestial.examples.ReplacedSun;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Celestial Laboratory (VFX Sample 1.16.7): the one canonical sky-body laboratory. Every demo lives in one catalog,
 * organized by functionality, and shares one lifecycle: {@code /vfxsample celestial <category> <demo>} starts one
 * sustained demo on the player (range 1024; starting one releases the previous), {@code stop} releases everything (the
 * bodies fade back with the envelope), {@code reset} ends at once, {@code list [category]} prints the catalog.
 *
 * <ul>
 * <li>{@code overrides} (1.15.2, engine 0.16.1): {@code vanilla}, {@code hide_sun|hide_moon|hide_both},
 * {@code replace_sun|replace_moon}, {@code big}, {@code dramatic}, {@code backdrop}, {@code transition};</li>
 * <li>{@code textured} (1.15.2–1.15.3): {@code phases} (a texture phase sheet), {@code animated}, {@code emissive},
 * {@code garden} ({@link CelestialGarden}), {@code luminosity} ({@link CelestialLuminosity});</li>
 * <li>{@code motion} (1.15.2–1.15.4): {@code orbit} (a replacement on a custom orbit), {@code orbits},
 * {@code orbits_fast}, {@code orbits_faster} ({@link CelestialOrbits}: SkyMotion at 1×, 20×, 200×);</li>
 * <li>{@code analytic} (1.16.6, engine 0.16.9, {@link example.vfxsample.cosmos.CosmosLab}): {@code phases} (phases from
 * geometry), {@code pixel}, {@code planet}, {@code gasgiant}, {@code star}, {@code rings}, {@code system},
 * {@code hero}; plus {@code /vfxsample celestial stress <n>};</li>
 * <li>{@code eclipse}: {@code eclipse} (a Sky eclipse disk over a replaced sun) and {@code solid} (an analytic dark body
 * with a backlit atmosphere crossing an analytic star);</li>
 * <li>{@code examples}: {@code sun}, {@code boss} (the compiled examples of the 0.16.1 chapter);</li>
 * <li>{@code models} (1.17.0, engine 0.17.0, {@link example.vfxsample.models.ModelLab}): Blockbench sky models
 * {@code satellite}, {@code station}, {@code planet}, {@code animated}, {@code creature}, {@code portal},
 * {@code lighting}, {@code lod}, {@code hero}; plus {@code /vfxsample models stress <n>}. {@code /vfxsample models ...}
 * is a shortcut of this category.</li>
 * <li>{@code space} (1.17.1, engine 0.17.1, {@link example.vfxsample.space.SpaceLab}): synthetic cinematic scenes
 * {@code orbit}, {@code approach}, {@code station}, {@code creature}, {@code portal}, {@code battle}, {@code hero}; plus
 * {@code /vfxsample space stress <n> [models|bodies|mixed]}. {@code /vfxsample space ...} is a shortcut of this category.
 * Addons register more with {@link #add(Category, String, String, ResourceLocation...)}
 * and they get the same lifecycle, listing and F7 inspection.</li>
 * </ul>
 * Compatibility: the flat 1.15.x paths ({@code /vfxsample celestial hide_sun}, {@code ... phases}, {@code ... eclipse},
 * {@code ... orbits fast}, {@code ... example boss}, ...) and the 1.16.6 tree {@code /vfxsample cosmos <demo>} remain
 * as aliases of the same entries; their meaning is unchanged.
 */
public final class CelestialLab {
    private CelestialLab() {}

    /** Functional groups of the catalog, in listing order. */
    public enum Category {
        OVERRIDES("hide, restore and replace the vanilla sun and moon"),
        TEXTURED("texture-based bodies: phase sheets, animation, emission, composed skies"),
        MOTION("orbits, following and satellites"),
        ANALYTIC("analytic solid bodies (Celestial.Solid): phases from geometry, planets, stars, rings"),
        ECLIPSE("eclipses: a Sky eclipse disk and an analytic occluding body"),
        EXAMPLES("the compiled examples of the celestial chapter"),
        MODELS("Blockbench sky models (SkyModel): satellites, stations, planets, creatures, portals, lighting, LOD"),
        /** 1.17.1 (engine 0.17.1): synthetic cinematic space ({@code /vfxsample space}). */
        SPACE("synthetic cinematic space (CinematicScene): orbits, approaches, stations, creatures, portals, battles, HERO");

        /** One-line description printed by {@code list}. */
        public final String summary;
        Category(String summary) { this.summary = summary; }
        /** Command literal of the category. */
        public String literal() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** One catalog entry: the effects started together and a one-line description. */
    public record Demo(Category category, String name, String summary, ResourceLocation[] ids) {}

    static final String TEX = "vfxsample:textures/sky/celestial/";
    private static final Map<Category, Map<String, Demo>> CATALOG = new java.util.EnumMap<>(Category.class);
    /** Legacy command path (words separated by spaces) to the entry it starts. */
    private static final Map<String, Demo> ALIASES = new LinkedHashMap<>();
    /** Analytic stress chunks (eight bodies each), started by {@code stress <n>}. */
    private static final List<ResourceLocation> STRESS = new ArrayList<>();
    /** 1.17.0: model stress chunks (four models each), started by {@code /vfxsample models stress <n>}. */
    private static final List<ResourceLocation> MODEL_STRESS = new ArrayList<>();
    private static final Map<UUID, List<Effects.Handle>> LIVE = new HashMap<>();

    /** Sustained between 40 and 160: the envelope fades in over ~34 ticks and out over ~67 after a release. */
    static final Timeline HOLD = Timeline.builder(240).sustain(40, 160).build();

    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("vfxsample", "celestial_" + name); }

    /**
     * Adds a demo to the catalog (call during registration). The name must be unique in its category; the effects are
     * already registered.
     */
    public static void add(Category category, String name, String summary, ResourceLocation... ids) {
        var map = CATALOG.computeIfAbsent(category, k -> new LinkedHashMap<>());
        if (map.putIfAbsent(name, new Demo(category, name, summary, ids)) != null)
            throw new IllegalStateException("duplicate celestial demo " + category.literal() + " " + name);
    }

    /** Adds the analytic stress chunks (registered effects of eight bodies each). */
    public static void stressChunks(List<ResourceLocation> chunks) { STRESS.clear(); STRESS.addAll(chunks); }

    /** 1.17.0: adds the model stress chunks (registered effects of four models each). */
    public static void modelStressChunks(List<ResourceLocation> chunks) { MODEL_STRESS.clear(); MODEL_STRESS.addAll(chunks); }

    /** Maps a legacy path to an existing entry. */
    public static void alias(String path, Category category, String name) {
        Demo d = CATALOG.getOrDefault(category, Map.of()).get(name);
        if (d == null) throw new IllegalStateException("alias " + path + " to a missing demo " + category.literal() + " " + name);
        ALIASES.put(path, d);
    }

    /** Read-only view of the catalog (tests, listings). */
    public static Map<Category, Map<String, Demo>> catalog() { return java.util.Collections.unmodifiableMap(CATALOG); }

    private static void demo(Category category, String name, Timeline timeline, Sky sky, Backdrop backdrop, Celestial... overrides) {
        ResourceLocation id = id(name);
        Effects.register(id, new Effects.Definition(timeline.duration(), 4, 0xffffd080, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1024));
        Effects.timeline(id, timeline);
        if (sky != null) Effects.sky(id, sky);
        if (backdrop != null) Effects.backdrop(id, backdrop);
        Effects.celestial(id, overrides);
        add(category, name, SUMMARIES.getOrDefault(name, name), id);
    }

    private static void demo(Category category, String name, Celestial... overrides) { demo(category, name, HOLD, null, null, overrides); }

    private static final Map<String, String> SUMMARIES = Map.ofEntries(
        Map.entry("vanilla", "a priority-100 VANILLA override restores both bodies"),
        Map.entry("hide_sun", "the vanilla sun is not drawn"), Map.entry("hide_moon", "the vanilla moon is not drawn"),
        Map.entry("hide_both", "neither body is drawn"),
        Map.entry("replace_sun", "a subtle vanilla-style pixel sun"), Map.entry("replace_moon", "a subtle vanilla-style pixel moon with phases"),
        Map.entry("big", "enlarged bodies (70 and 50 degrees)"), Map.entry("phases", "a crystal moon with a custom 4-phase sheet"),
        Map.entry("animated", "an animated 8-frame plasma star with spin"), Map.entry("orbit", "a moon on a fast inclined custom orbit"),
        Map.entry("emissive", "Emission core and halo on both bodies"), Map.entry("transition", "vanilla, ember sun, vanilla on a loop"),
        Map.entry("eclipse", "a Sky eclipse disk crossing a replaced sun"),
        Map.entry("backdrop", "an opaque gradient background with a replaced sun"),
        Map.entry("dramatic", "a fixed crimson sun and a black void moon"));

    public static void register() {
        demo(Category.OVERRIDES, "vanilla", Celestial.vanilla(Celestial.Body.SUN).priority(100).build(),
            Celestial.vanilla(Celestial.Body.MOON).priority(100).build());
        demo(Category.OVERRIDES, "hide_sun", Celestial.hidden(Celestial.Body.SUN).build());
        demo(Category.OVERRIDES, "hide_moon", Celestial.hidden(Celestial.Body.MOON).build());
        demo(Category.OVERRIDES, "hide_both", Celestial.hidden(Celestial.Body.SUN).build(), Celestial.hidden(Celestial.Body.MOON).build());
        // Subtle: same layout, size and orbit as vanilla, a warmer sun and a cooler moon.
        demo(Category.OVERRIDES, "replace_sun", Celestial.sun().texture(TEX + "soft_sun.png").build());
        demo(Category.OVERRIDES, "replace_moon", Celestial.moon().texture(TEX + "soft_moon_phases.png").build());
        demo(Category.OVERRIDES, "big", Celestial.sun().texture(TEX + "ember_sun.png").smooth(true).size(70).build(),
            Celestial.moon().texture(TEX + "crystal_moon_phases.png").smooth(true).phases(4, 1).size(50).build());
        demo(Category.TEXTURED, "phases", Celestial.moon().texture(TEX + "crystal_moon_phases.png").smooth(true).phases(4, 1).size(30).build());
        demo(Category.TEXTURED, "animated", Celestial.sun().texture(TEX + "pulse_sheet.png").smooth(true).frames(8, 6).blendFrames(true)
            .spin(4).size(44).build());
        demo(Category.MOTION, "orbit", Celestial.moon().texture(TEX + "soft_moon_phases.png").orbit(2400, 0).inclination(25).size(26).build());
        demo(Category.TEXTURED, "emissive",
            Celestial.sun().texture(TEX + "soft_sun.png").size(36)
                .emission(Emission.builder().core(0xffffffff, 2.5f).coreWidth(.45f).halo(0xffffc060, 0xffff6020, 1.2f, 2.5f)
                    .body(1.2f).whiteHot(.6f).build()).build(),
            Celestial.moon().texture(TEX + "crystal_moon_phases.png").smooth(true).phases(4, 1).size(28)
                .emission(Emission.neon(0xffa070ff).halo(0xffa070ff, 0xff4020a0, .9f, 1.8f).body(1).build()).build());
        // Vanilla -> ember sun -> vanilla on a 160-tick loop (the WEIGHT track fades it in and out).
        // Loop 60..260 inside the envelope's plateau (56..288 of 400 ticks).
        demo(Category.OVERRIDES, "transition", Timeline.builder(400)
                .track("mix", keyframe(0, 0f), keyframe(60, 0f), keyframe(100, 1f, Easing.EASE_IN_OUT), keyframe(160, 1f),
                    keyframe(220, 0f, Easing.EASE_IN_OUT), keyframe(400, 0f))
                .sustain(60, 260).build(), null, null,
            Celestial.sun().texture(TEX + "ember_sun.png").smooth(true).size(40).track(Celestial.Param.WEIGHT, "mix").build());
        // The eclipse disk (22 degrees, the replacement disc's size) crosses the ember sun and back.
        demo(Category.ECLIPSE, "eclipse", Timeline.builder(400)
                .track("cover", keyframe(0, 0f), keyframe(60, 0f), keyframe(140, 1f, Easing.EASE_IN_OUT), keyframe(180, 1f),
                    keyframe(250, 0f, Easing.EASE_IN_OUT), keyframe(400, 0f))
                .sustain(60, 260).build(),
            Sky.eclipse().size(22).rotation(200).darken(.6f).track(Sky.Param.PROGRESS, "cover").build(), null,
            Celestial.sun().texture(TEX + "ember_sun.png").smooth(true).size(40).build());
        demo(Category.OVERRIDES, "backdrop", HOLD, null,
            Backdrop.gradient(0xff1a1040, 0xff6a3a7a, 0xff100818).vanillaSunMoon(true).build(),
            Celestial.sun().texture(TEX + "ember_sun.png").smooth(true).size(40).build());
        demo(Category.OVERRIDES, "dramatic", Celestial.sun().texture(TEX + "ember_sun.png").smooth(true).fixed(-60, 25).size(50).weather(0).build(),
            Celestial.moon().texture(TEX + "void_moon.png").smooth(true).staticPhase().fixed(120, 40).size(34)
                .blend(Celestial.Blend.ALPHA).weather(0).build());
        ReplacedSun.register();
        BossNight.register();
        // 0.16.2 (VFX Sample 1.15.3): the Celestial Garden and the luminosity comparison.
        CelestialGarden.register();
        CelestialLuminosity.register();
        // 0.16.2 hotfix B (VFX Sample 1.15.4): celestial motion and anchoring at three speeds.
        CelestialOrbits.register();
        add(Category.TEXTURED, "garden", "the Celestial Garden: one cohesive Vanilla++ sky", CelestialGarden.ID, CelestialGarden.STARS_ID);
        add(Category.TEXTURED, "luminosity", "one moon six ways: surface, rim, core, halo, white-hot", CelestialLuminosity.ID);
        add(Category.MOTION, "orbits", "orbit, follow and satellite motion at 1x", CelestialOrbits.id("normal"));
        add(Category.MOTION, "orbits_fast", "the same at 20x", CelestialOrbits.id("fast"));
        add(Category.MOTION, "orbits_faster", "the same at 200x", CelestialOrbits.id("faster"));
        add(Category.EXAMPLES, "sun", "compiled example: a replaced sun", ReplacedSun.ID);
        add(Category.EXAMPLES, "boss", "compiled example: a boss night", BossNight.ID);
        // 0.16.9 (VFX Sample 1.16.6): analytic bodies, formerly the separate Cosmos Laboratory.
        example.vfxsample.cosmos.CosmosLab.register();
        // 1.17.0 (engine 0.17.0): Blockbench sky models.
        example.vfxsample.models.ModelLab.register();
        // 1.17.1 (engine 0.17.1): the Synthetic Space Laboratory.
        example.vfxsample.space.SpaceLab.register();
        // Compatibility aliases: the flat 1.15.x paths and the 1.16.6 /vfxsample cosmos tree keep working.
        for (String legacy : new String[] {"vanilla", "hide_sun", "hide_moon", "hide_both", "replace_sun", "replace_moon", "big",
            "dramatic", "backdrop", "transition"}) alias(legacy, Category.OVERRIDES, legacy);
        for (String legacy : new String[] {"phases", "animated", "emissive", "garden", "luminosity"}) alias(legacy, Category.TEXTURED, legacy);
        alias("orbit", Category.MOTION, "orbit");
        alias("orbits", Category.MOTION, "orbits");
        alias("orbits normal", Category.MOTION, "orbits");
        alias("orbits fast", Category.MOTION, "orbits_fast");
        alias("orbits faster", Category.MOTION, "orbits_faster");
        alias("eclipse", Category.ECLIPSE, "eclipse");
        alias("example sun", Category.EXAMPLES, "sun");
        alias("example boss", Category.EXAMPLES, "boss");
    }

    /** {@code /vfxsample celestial ...}: the canonical tree, the shared commands and the flat legacy aliases. */
    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        Node root = new Node();
        for (Category c : Category.values()) {
            Node cat = root.child(c.literal());
            cat.run = ctx -> list(ctx.getSource(), c);
            for (Demo d : CATALOG.getOrDefault(c, Map.of()).values()) cat.child(d.name()).run = ctx -> start(ctx.getSource(), d);
        }
        // Legacy flat paths; a word shared with a category (eclipse) starts the legacy demo when given alone.
        ALIASES.forEach((path, d) -> {
            Node n = root;
            for (String w : path.split(" ")) n = n.child(w);
            n.run = ctx -> start(ctx.getSource(), d);
        });
        root.child("list").run = ctx -> list(ctx.getSource(), null);
        for (Category c : Category.values()) root.child("list").child(c.literal()).run = ctx -> list(ctx.getSource(), c);
        root.child("stop").run = ctx -> stopCommand(ctx.getSource(), true);
        root.child("reset").run = ctx -> stopCommand(ctx.getSource(), false);
        var tree = root.build(Commands.literal("celestial"));
        tree.then(stressCommand());
        return tree;
    }

    /**
     * {@code /vfxsample cosmos ...}: the 1.16.6 path, kept as an alias of the analytic category (its {@code eclipse} is
     * the analytic one), with the same {@code stress}, {@code list} and {@code stop}.
     */
    public static LiteralArgumentBuilder<CommandSourceStack> cosmosAlias() {
        Node root = new Node();
        for (Demo d : CATALOG.getOrDefault(Category.ANALYTIC, Map.of()).values()) root.child(d.name()).run = ctx -> start(ctx.getSource(), d);
        Demo solid = CATALOG.getOrDefault(Category.ECLIPSE, Map.of()).get("solid");
        if (solid != null) root.child("eclipse").run = ctx -> start(ctx.getSource(), solid);
        root.child("list").run = ctx -> list(ctx.getSource(), Category.ANALYTIC);
        root.child("stop").run = ctx -> stopCommand(ctx.getSource(), true);
        var tree = root.build(Commands.literal("cosmos"));
        tree.then(stressCommand());
        return tree;
    }

    /**
     * {@code /vfxsample models ...} (1.17.0): a shortcut of the {@code models} category with its own {@code stress <n>}
     * (n models, four per effect, at most 48), {@code list} and {@code stop}.
     */
    public static LiteralArgumentBuilder<CommandSourceStack> modelsAlias() {
        Node root = new Node();
        for (Demo d : CATALOG.getOrDefault(Category.MODELS, Map.of()).values()) root.child(d.name()).run = ctx -> start(ctx.getSource(), d);
        root.child("list").run = ctx -> list(ctx.getSource(), Category.MODELS);
        root.child("stop").run = ctx -> stopCommand(ctx.getSource(), true);
        root.child("reset").run = ctx -> stopCommand(ctx.getSource(), false);
        var tree = root.build(Commands.literal("models"));
        tree.then(Commands.literal("stress").then(Commands.argument("n", IntegerArgumentType.integer(1, Math.max(1, MODEL_STRESS.size() * 4)))
            .executes(ctx -> {
                int n = IntegerArgumentType.getInteger(ctx, "n"), chunks = Math.min(MODEL_STRESS.size(), (n + 3) / 4);
                return start(ctx.getSource(), "models stress " + chunks * 4, MODEL_STRESS.subList(0, chunks).toArray(ResourceLocation[]::new));
            })));
        return tree;
    }

    /**
     * 1.17.1: {@code /vfxsample <literal> ...}, a shortcut of one category: its demos, {@code list}, {@code stop} and
     * {@code reset} (callers add their own {@code stress}).
     */
    public static LiteralArgumentBuilder<CommandSourceStack> categoryAlias(String literal, Category category) {
        Node root = new Node();
        for (Demo d : CATALOG.getOrDefault(category, Map.of()).values()) root.child(d.name()).run = ctx -> start(ctx.getSource(), d);
        root.child("list").run = ctx -> list(ctx.getSource(), category);
        root.child("stop").run = ctx -> stopCommand(ctx.getSource(), true);
        root.child("reset").run = ctx -> stopCommand(ctx.getSource(), false);
        return root.build(Commands.literal(literal));
    }

    /** 1.17.1: starts effects together as one demo of the player (released together by {@code stop}). */
    public static int startIds(CommandSourceStack source, String name, ResourceLocation... ids) throws CommandSyntaxException {
        return start(source, name, ids);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> stressCommand() {
        return Commands.literal("stress").then(Commands.argument("n", IntegerArgumentType.integer(1, Math.max(1, STRESS.size() * 8)))
            .executes(ctx -> {
                int n = IntegerArgumentType.getInteger(ctx, "n"), chunks = Math.min(STRESS.size(), (n + 7) / 8);
                return start(ctx.getSource(), "analytic stress " + chunks * 8, STRESS.subList(0, chunks).toArray(ResourceLocation[]::new));
            }));
    }

    /** A small command trie, so categories, demos and multi-word aliases share literals. */
    private static final class Node {
        final Map<String, Node> kids = new LinkedHashMap<>();
        com.mojang.brigadier.Command<CommandSourceStack> run;
        Node child(String word) { return kids.computeIfAbsent(word, k -> new Node()); }
        LiteralArgumentBuilder<CommandSourceStack> build(LiteralArgumentBuilder<CommandSourceStack> b) {
            if (run != null) b.executes(run);
            kids.forEach((w, n) -> b.then(n.build(Commands.literal(w))));
            return b;
        }
    }

    private static int list(CommandSourceStack source, Category only) {
        int k = 0;
        for (Category c : Category.values()) {
            if (only != null && c != only) continue;
            var demos = CATALOG.getOrDefault(c, Map.of());
            String names = demos.isEmpty() ? "(none yet)" : String.join(", ", demos.keySet());
            source.sendSuccess(() -> Component.literal(c.literal() + " — " + c.summary + ": " + names), false);
            if (only != null)
                for (Demo d : demos.values()) source.sendSuccess(() -> Component.literal("  " + d.name() + ": " + d.summary()), false);
            k += demos.size();
        }
        if (only == null)
            source.sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.celestial.list",
                "/vfxsample celestial <category> <demo> | stress <n> | list [category] | stop | reset (old flat paths and /vfxsample cosmos still work)"), false);
        return k;
    }

    private static int stopCommand(CommandSourceStack source, boolean release) throws CommandSyntaxException {
        UUID player = source.getPlayerOrException().getUUID();
        int k = release ? release(player) : stop(player);
        source.sendSuccess(() -> release
            ? Component.translatableWithFallback("command.vfxsample.celestial.stopped", "celestial lab: %s demos released (fading back to vanilla)", k)
            : Component.translatableWithFallback("command.vfxsample.celestial.reset", "celestial lab: %s demos ended", k), false);
        return k;
    }

    private static int start(CommandSourceStack source, Demo d) throws CommandSyntaxException {
        return start(source, d.category().literal() + " " + d.name(), d.ids());
    }

    /** Raise the entire group together. Read loaded terrain only, once at launch. */
    private static net.minecraft.world.phys.Vec3 spaceOrigin(ServerPlayer player, String name) {
        var point = player.position();
        var level = player.serverLevel();
        int north, radius, clearance;
        switch (name) {
            case "space orbit" -> { north = 150; radius = 45; clearance = 0; }
            case "space portal" -> { north = 14; radius = 4; clearance = 0; }
            case "space battle" -> { north = 110; radius = 90; clearance = 0; }
            case "space creature" -> { north = 53; radius = 64; clearance = 5; }
            default -> { return point; }
        }
        int cx = (int)Math.floor(point.x), cz = (int)Math.floor(point.z) - north;
        double height = point.y;
        for (int x = cx - radius; x <= cx + radius; x++) {
            for (int z = cz - radius; z <= cz + radius; z++) {
                if (!level.hasChunkAt(x, z)) continue;
                int surface = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z);
                height = Math.max(height, surface + clearance);
            }
        }
        return new net.minecraft.world.phys.Vec3(point.x, height, point.z);
    }

    /** Starts one demo made of one or more effects (released together). */
    private static int start(CommandSourceStack source, String name, ResourceLocation... ids) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        release(player.getUUID());
        var origin = spaceOrigin(player, name);
        int started = 0;
        for (ResourceLocation id : ids) {
            var h = Effects.start(id, player.serverLevel(), Placement.at(origin, 0, 0)
                .withCaster(player).withSource(EffectSource.script()));
            if (h.isPresent()) {
                LIVE.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(h.get());
                started++;
            }
        }
        source.sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.celestial.started",
            "celestial %s", name), false);
        return started;
    }

    /** Keeps a demo started elsewhere (camera actor demos), so the lab's stop and release commands reach it. */
    public static void keep(UUID player, Effects.Handle handle) {
        LIVE.computeIfAbsent(player, k -> new ArrayList<>()).add(handle);
    }

    /** Releases the player's demos: each plays its exit, so the vanilla bodies fade back in. */
    public static int release(UUID player) {
        var list = LIVE.remove(player);
        if (list == null) return 0;
        int k = 0;
        for (var h : list) if (h.release() || h.stop()) k++;
        return k;
    }

    /** Ends the player's demos at once. */
    public static int stop(UUID player) {
        var list = LIVE.remove(player);
        if (list == null) return 0;
        int k = 0;
        for (var h : list) if (h.stop()) k++;
        return k;
    }

    public static void clear() { LIVE.clear(); }
}
