package dev.calamidade_awakening.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import dev.calamidade_awakening.client.PostBackend.Uniforms;
import dev.calamidade_awakening.api.BackdropMath;
import dev.calamidade_awakening.api.SkyObjectsMath;
import dev.calamidade_awakening.api.SkySpriteMath;
import dev.calamidade_awakening.api.v1.Nebula;
import dev.calamidade_awakening.api.v1.SkyBlend;
import dev.calamidade_awakening.api.v1.SkyDarkening;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.SkyImpostor;
import dev.calamidade_awakening.api.v1.SkyModel;
import dev.calamidade_awakening.api.v1.StarField;
import dev.calamidade_awakening.config.ClientConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import dev.calamidade_awakening.api.CinematicMath;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Sky objects of the current frame (0.14.0, phase 3): {@link StarField star fields} (with constellation lines) and
 * {@link Nebula nebulae} of active effects, global events and the dimension's sky profile. Selected by importance up to
 * the profile caps ({@link SkyObjectsMath#caps}), drawn right after the {@link BackdropFrame backgrounds} in
 * {@code AFTER_SKY}, in draw order, with premultiplied alpha ({@link SkyBlend}) and the engine's core shaders
 * {@code sky_stars} and {@code sky_nebula}.
 *
 * <p><b>Batching.</b> Each star field is built once into a static {@link VertexBuffer} (constellation lines first, then
 * the stars, brightest first) and drawn with one call; a profile that allows fewer stars draws a prefix of the same
 * buffer. Nebulae share two static meshes (a sky patch and the sky sphere); the shape is in uniforms. Nothing is built,
 * allocated or drawn while no addon attaches sky objects.
 *
 * <p><b>Coverage layer.</b> When the sky or atmosphere pass will run this frame, the same objects are drawn a second time
 * into a screen-sized RGBA8 target cleared to zero (light and coverage the objects brought, without terrain in front).
 * The passes read it ({@link #uniforms}) so they do not veil or darken the objects again and so the vanilla sun and moon
 * removal and the lens fill account for them. Without objects, or without those passes, the target is not touched.
 */
final class SkyObjectsFrame {
    /** Radius of the geometry around the camera, blocks (no depth test, any value inside the near/far range). */
    static final float RADIUS = 50;
    /**
     * Vertex format of the stars: position, color, corner (UV0), brightness and twinkle phase (UV1), size and kind (UV2),
     * and for lines the great-circle tangent (Normal), padded to 36 bytes like the game's formats with a normal.
     */
    static final VertexFormat STAR_FORMAT = VertexFormat.builder()
        .add("Position", VertexFormatElement.POSITION).add("Color", VertexFormatElement.COLOR)
        .add("UV0", VertexFormatElement.UV0).add("UV1", VertexFormatElement.UV1).add("UV2", VertexFormatElement.UV2)
        .add("Normal", VertexFormatElement.NORMAL).padding(1).build();
    /** Smallest half size of a star on screen, pixels. */
    static final float MIN_HALF_PIXELS = 1.1f;
    private static final int GRID = 24, SEGMENTS = 64, RINGS = 32;
    /** Frames a star field mesh stays on the GPU after it was last drawn. */
    private static final int KEEP_FRAMES = 1200;

    /**
     * One candidate from a source: the object (StarField, Nebula, SkyImage or SkyImpostor), its state without the weight
     * and its clock (seconds of the instance, or of the world for profiles). Sprites (0.14.0, phase 4) also carry their
     * sampled state, the state one tick later (direction of motion) and the key of their instance (level of detail).
     */
    record Source(Object object, float brightness, float rotation, float spin, double seconds, Object state, Object ahead, long key,
                  dev.calamidade_awakening.api.v1.Emission.State emission,
                  dev.calamidade_awakening.api.v1.Celestial.Solid.State solid, CinematicFrame.Placed placed) {
        Source(Object object, float brightness, float rotation, float spin, double seconds) {
            this(object, brightness, rotation, spin, seconds, null, null, 0, null, null, null);
        }

        /** 0.16.9 shape: no cinematic placement. */
        Source(Object object, float brightness, float rotation, float spin, double seconds, Object state, Object ahead, long key,
               dev.calamidade_awakening.api.v1.Emission.State emission, dev.calamidade_awakening.api.v1.Celestial.Solid.State solid) {
            this(object, brightness, rotation, spin, seconds, state, ahead, key, emission, solid, null);
        }

        /** 0.17.1: how a cinematic object is drawn this frame (null: an ordinary sky object, drawn in the sky stage). */
        CinematicMath.Representation stage() { return placed == null ? CinematicMath.Representation.SYNTHETIC : placed.rep(); }

        Source(Object object, float brightness, float rotation, float spin, double seconds, Object state, Object ahead, long key,
               dev.calamidade_awakening.api.v1.Emission.State emission) {
            this(object, brightness, rotation, spin, seconds, state, ahead, key, emission, null);
        }

        Source(Object object, float brightness, float rotation, float spin, double seconds, Object state, Object ahead, long key) {
            this(object, brightness, rotation, spin, seconds, state, ahead, key, null);
        }
    }

    /**
     * Adds the images and impostors of one instance or profile state as candidates (0.14.0, phase 4): sampled at
     * {@code now} and one tick later ({@code ahead}, for {@code PATH}), with the instance weight and ranking.
     */
    static void sprites(List<SkyObjectsMath.Candidate<Source>> out, List<SkyImage> images, List<SkyImpostor> impostors,
                        dev.calamidade_awakening.api.v1.Timeline.Sampler now, dev.calamidade_awakening.api.v1.Timeline.Sampler ahead,
                        boolean hero, float weight, long order, int rank, double seconds) {
        for (SkyImage image : images) {
            var state = image.sample(now, 1f);
            // 0.16.2: the image's emission, sampled on the same timeline (constants without tracks).
            var emission = image.emission() == null ? null : image.emission().sample(now);
            // 0.16.9: the image's analytical body, sampled on the same timeline (constants without tracks).
            var solid = image.solid() == null ? null : image.solid().sample(now);
            out.add(new SkyObjectsMath.Candidate<>(new Source(image, state.brightness(), 0, 0, seconds, state,
                image.sample(ahead, 1f), order, emission, solid), hero, weight, state.opacity(), order, rank, image.order()));
        }
        for (SkyImpostor impostor : impostors) {
            var state = impostor.sample(now, 1f);
            out.add(new SkyObjectsMath.Candidate<>(new Source(impostor, state.brightness(), 0, 0, seconds, state,
                impostor.sample(ahead, 1f), order), hero, weight, state.opacity(), order, rank, impostor.order()));
        }
    }

    /**
     * 0.17.0: adds the sky models of one instance or profile state as candidates, sampled at {@code now} and one tick later
     * ({@code ahead}, for {@code PATH} facing), with the sampler kept for their animation tracks.
     */
    static void models(List<SkyObjectsMath.Candidate<Source>> out, List<SkyModel> models,
                       dev.calamidade_awakening.api.v1.Timeline.Sampler now, dev.calamidade_awakening.api.v1.Timeline.Sampler ahead,
                       boolean hero, float weight, long order, int rank, double seconds) {
        for (SkyModel model : models) {
            var state = model.sample(now, 1f);
            var sampled = new SkyModels.Sampled(state, model.sample(ahead, 1f), now);
            out.add(new SkyObjectsMath.Candidate<>(new Source(model, state.brightness(), 0, 0, seconds, sampled, null, order),
                hero, weight, state.opacity(), order, rank, model.order()));
        }
    }

    /** One object drawn this frame: the source, its opacity, how many stars (fields) and its turn in degrees. */
    record Drawn(Source source, float opacity, int stars, double rotation, double[] frame) {
        /** 0.16.1 shape: no motion frame (the object's own FIXED or CELESTIAL frame). */
        Drawn(Source source, float opacity, int stars, double rotation) { this(source, opacity, stars, rotation, null); }
    }

    /** 0.16.2 hotfix B: motion frames of this frame's objects (object to world), or empty when no object has a motion. */
    private final Map<Source, double[]> motionFrames = new IdentityHashMap<>();
    private int motionNodes, motionFallbacks;

    /** Static mesh of a star field: line quads first, then star quads. */
    private static final class Mesh {
        final VertexBuffer buffer;
        final int lineQuads, stars;
        long lastUsed;
        Mesh(VertexBuffer buffer, int lineQuads, int stars) { this.buffer = buffer; this.lineQuads = lineQuads; this.stars = stars; }
    }

    private final StageScene scene;
    private final WorldEventsClient world;
    private final SkyProfilesClient profiles;
    private SkyFrame sky;
    private AtmosphereFrame atmosphere;
    private ShaderInstance starShader, nebulaShader;
    private final Map<StarField, Mesh> meshes = new IdentityHashMap<>();
    private VertexBuffer cloud, sphere;
    private RenderTarget coverage, frontLayer;
    private SkyTextures textures;
    private SkySprites sprites;
    /** 0.17.0: Blockbench models drawn among the objects. */
    private SkyModels models;
    /** 0.16.2: celestial replacements with a surface or an order are drawn here, among the objects. */
    private CelestialFrame celestial;
    private BackdropFrame backdrop;
    private long frame, coverageFrame = -1, frontFrame = -1;
    private int drawnImages, drawnImpostors;
    private boolean computed, blocked;
    private List<Drawn> drawn = List.of();
    private int candidates, drawnFields, drawnStars, drawnNebulae, draws;
    private long builtMeshes;

    /** 0.17.1: synthetic cinematic scenes, drawn as sky objects with exact placements. */
    private final CinematicFrame cinematic;
    /** 0.17.1: the list planned at {@code AFTER_SKY} and its frame values, for the near-world and window stages. */
    private List<Drawn> planned = List.of();
    private FrameValues plannedValues;
    private long plannedFrame = -1;

    SkyObjectsFrame(StageScene scene, WorldEventsClient world, SkyProfilesClient profiles) {
        this.scene = scene;
        this.world = world;
        this.profiles = profiles;
        this.cinematic = new CinematicFrame(scene);
    }

    /** 0.17.1: the cinematic scenes of the frame. */
    CinematicFrame cinematic() { return cinematic; }

    void windowShader(ShaderInstance shader) { cinematic.windowShader(shader); }

    /** The sky pass (exposure of the last frame) and the atmosphere (veil of this frame). */
    void bind(SkyFrame sky, AtmosphereFrame atmosphere) {
        this.sky = sky;
        this.atmosphere = atmosphere;
    }

    /** Celestial replacements and backgrounds, for the replacements drawn among the objects (0.16.2). */
    void celestial(CelestialFrame value, BackdropFrame backdrops) {
        celestial = value;
        backdrop = backdrops;
    }

    /** The shared texture cache (owned by the {@link BackdropFrame}; 0.14.0, phase 4). */
    void textures(SkyTextures value) {
        textures = value;
        sprites = new SkySprites(value);
        models = new SkyModels(value);
    }

    void spriteShader(ShaderInstance shader) { if (sprites != null) sprites.shader(shader); }
    void modelShader(ShaderInstance shader) { if (models != null) models.shader(shader); }
    void starShader(ShaderInstance shader) { starShader = shader; }
    void nebulaShader(ShaderInstance shader) { nebulaShader = shader; }

    /** Called at the start of every frame. */
    void invalidate() {
        computed = false;
        frame++;
    }

    /** The frame's objects in drawing order, resolved on first use (empty when none, blocked or turned off). */
    List<Drawn> drawn() {
        if (computed) return drawn;
        computed = true;
        drawn = List.of();
        candidates = drawnFields = drawnStars = drawnNebulae = 0;
        blocked = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !ClientConfig.customSkies()) {
            if (cinematic.active()) cinematic.clear();
            return drawn;
        }
        Camera view = mc.gameRenderer.getMainCamera();
        Vec3 camera = view.getPosition();
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        // 0.17.1: cinematic scenes first (their objects may replace sky objects by id); nothing runs without one.
        List<Drawn> cine = cinematic.frame(mc, view, partial, models);
        List<SkyObjectsMath.Candidate<Source>> all = new ArrayList<>(scene.skyObjects(camera, partial));
        all.addAll(world.skyObjects(mc.level, partial));
        all.addAll(profiles.skyObjects(mc.level, partial));
        // 0.16.2: solid (or explicitly ordered) celestial replacements take their place in the drawing order.
        List<SkyObjectsMath.Candidate<Source>> bodies = new ArrayList<>(2);
        if (celestial != null) celestial.slots((slot, order) -> bodies.add(new SkyObjectsMath.Candidate<>(
            new Source(slot, 1, 0, 0, 0), true, 1, 1, slot.body() * 4L + slot.slot(), Integer.MAX_VALUE, order)));
        all.addAll(bodies);
        candidates = all.size() - bodies.size();
        all = motion(all, mc, partial);
        if (!cine.isEmpty() && !cinematic.replaced().isEmpty()) {
            // A visible cinematic object takes over the sky object it continues (same id): no double image.
            Set<String> gone = cinematic.replaced();
            all.removeIf(c -> gone.contains(idOf(c.value().object())));
        }
        if (all.isEmpty() && cine.isEmpty()) return drawn;
        if (BackdropFrame.skyBlocked(mc, view)) {
            blocked = true;
            // Under a roof the sky stage is hidden, but near-world and window objects are still seen.
            List<Drawn> kept = new ArrayList<>();
            for (Drawn d : cine) if (d.source().placed().rep() != CinematicMath.Representation.SYNTHETIC) kept.add(d);
            drawn = kept;
            return drawn;
        }
        if (all.isEmpty()) {
            drawn = cine;
            return drawn;
        }
        var caps = SkyObjectsMath.caps(ClientHooks.coordinator().limits());
        var spriteCaps = SkySpriteMath.caps(ClientHooks.coordinator().limits());
        List<SkyObjectsMath.Candidate<Source>> fields = new ArrayList<>(), nebulae = new ArrayList<>(), images = new ArrayList<>(),
            impostors = new ArrayList<>(), shapes = new ArrayList<>();
        for (var c : all) {
            Object o = c.value().object();
            if (o instanceof CelestialFrame.Slot) continue;
            (o instanceof StarField ? fields : o instanceof Nebula ? nebulae : o instanceof SkyImage ? images
                : o instanceof SkyModel ? shapes : impostors).add(c);
        }
        fields = SkyObjectsMath.select(fields, caps.fields());
        nebulae = SkyObjectsMath.select(nebulae, caps.nebulae());
        images = SkyObjectsMath.select(images, spriteCaps.images());
        impostors = SkyObjectsMath.select(impostors, spriteCaps.impostors());
        // 0.17.0: models compete again in SkyModels.plan (priority, apparent size, geometry budgets); fallbacks are cheap.
        // 0.17.1: those in view are kept first (an object behind the camera no longer takes a visible one's place).
        double timeOfDay = mc.level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL ? mc.level.getTimeOfDay(partial) : Double.NaN;
        shapes = CinematicMath.visibleFirst(SkyObjectsMath.select(shapes, Integer.MAX_VALUE), c -> modelInView(c.value(), view, timeOfDay),
            dev.calamidade_awakening.api.ModelMath.caps(ClientHooks.coordinator().limits()).instances() * 2 + 4);
        int[] counts = new int[fields.size()];
        for (int i = 0; i < counts.length; i++) counts[i] = ((StarField) fields.get(i).value().object()).count();
        int[] share = SkyObjectsMath.share(counts, caps.stars());
        Map<SkyObjectsMath.Candidate<Source>, Integer> stars = new IdentityHashMap<>();
        for (int i = 0; i < counts.length; i++) stars.put(fields.get(i), share[i]);
        List<SkyObjectsMath.Candidate<Source>> chosen = new ArrayList<>(fields);
        chosen.addAll(nebulae);
        chosen.addAll(images);
        chosen.addAll(impostors);
        chosen.addAll(shapes);
        chosen.addAll(bodies);
        boolean motion = ClientConfig.motionEffects();
        List<Drawn> out = new ArrayList<>(chosen.size());
        for (var c : SkyObjectsMath.drawingOrder(chosen)) {
            Source s = c.value();
            double turn = (s.rotation() + (motion ? s.spin() * s.seconds() : 0)) % 360.0;
            int n = stars.getOrDefault(c, 0);
            out.add(new Drawn(s, c.opacity(), n, turn, motionFrames.get(s)));
            if (s.object() instanceof StarField) {
                drawnFields++;
                drawnStars += n;
            } else if (s.object() instanceof Nebula) drawnNebulae++;
        }
        out.addAll(cine);
        drawn = out;
        return drawn;
    }

    /** True when a sky model's bounding sphere is in the view (frustum of the last frame, with a margin). */
    private boolean modelInView(Source s, Camera view, double timeOfDay) {
        if (!(s.object() instanceof SkyModel model) || !(s.state() instanceof SkyModels.Sampled st)) return true;
        double[] m = motionFrames.get(s);
        if (m == null) m = SkyObjectsMath.frame(timeOfDay, model.celestial(), 0);
        double[] c = SkyObjectsMath.direction(st.now().azimuth(), st.now().elevation());
        double[] w = SkyObjectsMath.apply(m, c[0], c[1], c[2]);
        double rb = dev.calamidade_awakening.api.ModelMath.skyRadius(st.now().size(), RADIUS);
        return cinematic.inView(new double[] {w[0] * RADIUS, w[1] * RADIUS, w[2] * RADIUS}, rb * 1.3, view);
    }

    /** Id of a sky object (models, images, impostors, fields, nebulae), or null. */
    private static String idOf(Object o) {
        return switch (o) {
            case SkyImage i -> i.id();
            case SkyImpostor i -> i.id();
            case StarField f -> f.id();
            case Nebula n -> n.id();
            case SkyModel m -> m.id();
            case null, default -> null;
        };
    }

    /**
     * 0.16.2 hotfix B: resolves the {@link dev.calamidade_awakening.api.v1.SkyMotion} hierarchy once for the frame
     * (only when some object has a motion: otherwise nothing is computed and the objects keep their own frames). Objects
     * whose motion has no usable parent and falls back to HIDE are dropped; inherited visibility scales the weight;
     * satellites of an object go just in front of or behind it in the drawing order.
     */
    private List<SkyObjectsMath.Candidate<Source>> motion(List<SkyObjectsMath.Candidate<Source>> all, Minecraft mc, float partial) {
        motionFrames.clear();
        motionNodes = motionFallbacks = 0;
        boolean any = false;
        for (var c : all) if (motionOf(c.value().object()) != null) { any = true; break; }
        if (!any) return all;
        boolean normal = mc.level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL;
        double timeOfDay = normal ? mc.level.getTimeOfDay(partial) : Double.NaN;
        double dayTime = mc.level.getDayTime() + partial;
        boolean motion = ClientConfig.motionEffects();
        if (celestial != null) celestial.active();
        var sun = CelestialFrame.body(false, timeOfDay, dayTime);
        var moon = CelestialFrame.body(true, timeOfDay, dayTime);
        // Most important first, so a parent id shared by several sources resolves to the most important one.
        List<SkyObjectsMath.Candidate<Source>> ordered = new ArrayList<>(all);
        ordered.sort(SkyObjectsMath.importance());
        Map<SkyObjectsMath.Candidate<Source>, dev.calamidade_awakening.api.SkyMotionMath.Node> nodes = new IdentityHashMap<>();
        List<dev.calamidade_awakening.api.SkyMotionMath.Node> list = new ArrayList<>(ordered.size());
        for (var c : ordered) {
            Source s = c.value();
            Object o = s.object();
            if (o instanceof CelestialFrame.Slot) continue;
            var node = node(c, o, motion);
            if (o instanceof SkyModel model && models != null && s.state() instanceof SkyModels.Sampled sampled) {
                // 0.17.0: children anchored to a socket of this model (its last pose; one frame behind while animated).
                double seconds = s.seconds(), worldSeconds = (mc.level.getGameTime() + partial) / 20.0;
                double clock = model.clock() == SkyImage.Clock.WORLD ? worldSeconds : seconds;
                node.sockets = bone -> models.localSocket(model, sampled, s.key(), bone, motion, clock);
            }
            nodes.put(c, node);
            list.add(node);
        }
        motionNodes = list.size();
        // Orbits and satellites are sky positions (like the sun's), so they keep moving with "motion effects" off; only the
        // decorative spin and drift stop, as before.
        motionFallbacks = dev.calamidade_awakening.api.SkyMotionMath.resolve(list, dayTime, timeOfDay, sun, moon);
        Map<dev.calamidade_awakening.api.SkyMotionMath.Node, SkyObjectsMath.Candidate<Source>> back = new IdentityHashMap<>();
        nodes.forEach((c, n) -> back.put(n, c));
        List<SkyObjectsMath.Candidate<Source>> out = new ArrayList<>(all.size());
        for (var c : all) {
            var n = nodes.get(c);
            if (n == null) { out.add(c); continue; }
            if (n.frame == null) continue;
            motionFrames.put(c.value(), n.frame);
            int draw = c.draw();
            var m = n.motion;
            if (m != null && m.mode() == dev.calamidade_awakening.api.v1.SkyMotion.Mode.SATELLITE && n.parent != null) {
                var parent = back.get(n.parent);
                if (parent != null) draw = parent.draw() + (n.front ? 1 : -1);
            }
            out.add(n.visibility >= 1 && draw == c.draw() ? c : new SkyObjectsMath.Candidate<>(c.value(), c.hero(),
                c.weight() * n.visibility, c.base(), c.order(), c.rank(), draw));
        }
        return out;
    }

    /** Motion of a sky object, or null when it has none (it keeps its own FIXED or CELESTIAL frame). */
    private static dev.calamidade_awakening.api.v1.SkyMotion motionOf(Object o) {
        return switch (o) {
            case SkyImage i -> i.motion();
            case SkyImpostor i -> i.motion();
            case StarField f -> f.motion();
            case Nebula n -> n.motion();
            case SkyModel m -> m.motion();
            default -> null;
        };
    }

    /** Resolver node of one candidate: its group, id, motion, turn, attachment point, clock and visibility. */
    private static dev.calamidade_awakening.api.SkyMotionMath.Node node(SkyObjectsMath.Candidate<Source> c, Object o, boolean motion) {
        Source s = c.value();
        double clock = motion ? s.seconds() : 0;
        String id;
        boolean celestial;
        double turn = 0, az = 0, el = 0;
        switch (o) {
            case SkyImage i -> {
                id = i.id(); celestial = i.celestial();
                SkyImage.State st = (SkyImage.State) s.state();
                if (st != null) { az = st.azimuth() + (i.drift() == 0 ? 0 : (i.drift() * clock) % 360.0); el = st.elevation(); }
            }
            case SkyImpostor i -> {
                id = i.id(); celestial = i.celestial();
                SkyImpostor.State st = (SkyImpostor.State) s.state();
                if (st != null) { az = st.azimuth(); el = st.elevation(); }
            }
            case StarField f -> {
                id = f.id(); celestial = f.celestial();
                turn = s.rotation() + (motion ? s.spin() * s.seconds() : 0);
            }
            case Nebula n -> {
                id = n.id(); celestial = n.celestial();
                turn = s.rotation() + (motion ? s.spin() * s.seconds() : 0);
                if (n.shape() == Nebula.Shape.CLOUD) { az = n.azimuth(); el = n.elevation(); }
            }
            case SkyModel m -> {
                id = m.id(); celestial = m.celestial();
                if (s.state() instanceof SkyModels.Sampled st) { az = st.now().azimuth(); el = st.now().elevation(); }
            }
            default -> { id = null; celestial = false; }
        }
        return new dev.calamidade_awakening.api.SkyMotionMath.Node(c.order(), id, motionOf(o), celestial, turn % 360.0, az, el,
            s.seconds() * 20, c.opacity());
    }

    /**
     * 0.16.9: analytical solid bodies of the last drawn frame among the images (F7, tests): {bodies, level 0, level 1,
     * level 2, level 3, demoted, complexity}; plus their screen coverage and estimated cost ({@link #solidLoad()}).
     */
    int[] solidCounts() {
        if (sprites == null || drawnImages == 0) return new int[7];   // nothing drawn this frame: no stale counters
        int[] l = sprites.solidLevels();
        return new int[] {sprites.solids(), l[0], l[1], l[2], l[3], sprites.solidDemoted(), sprites.solidComplexity()};
    }

    /** 0.16.9: {coverage, cost} of the solid images of the last drawn frame (screen fractions). */
    float[] solidLoad() {
        return sprites == null || drawnImages == 0 ? new float[2] : new float[] {sprites.solidCoverage(), sprites.solidCost()};
    }

    /** Objects resolved by the motion hierarchy in the last resolved frame and how many fell back (F7, tests). */
    int[] motionCounts() { return new int[] {motionNodes, motionFallbacks}; }

    /** True when the sky or atmosphere pass will compose the sky this frame (they need the coverage layer). */
    private boolean passesNeedCoverage(Vec3 camera, float partial) {
        return (sky != null && sky.needsPass()) || (atmosphere != null && atmosphere.state(camera, partial).active());
    }

    /** {@code AFTER_SKY}, after the backgrounds: draws the frame's objects and, when the passes need it, the coverage layer. */
    void draw(RenderLevelStageEvent event) {
        drawnImages = drawnImpostors = 0;
        planned = List.of();
        cinematic.projection(event.getProjectionMatrix());
        List<Drawn> list = drawn();
        if (list.isEmpty() && cinematic.windows().isEmpty() && models != null) models.plan(list, null);   // no stale model counters
        if ((list.isEmpty() && cinematic.windows().isEmpty()) || starShader == null || nebulaShader == null) return;
        Minecraft mc = Minecraft.getInstance();
        Camera view = mc.gameRenderer.getMainCamera();
        Vec3 camera = view.getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        prepare();
        Matrix4f modelView = event.getModelViewMatrix(), projection = event.getProjectionMatrix();
        FrameValues values = values(mc, camera, partial);
        // 0.14.0 (phase 4): images and impostors of the frame, built once for the three targets below.
        RenderTarget main = mc.getMainRenderTarget();
        var spriteContext = new SkySprites.Context(values.timeOfDay(),
            (mc.level.getGameTime() + partial) / 20.0, mc.options.hideLightningFlash().get(), ClientConfig.screenEffects(),
            SkySpriteMath.caps(ClientHooks.coordinator().limits()), modelView, projection, main.width, main.height,
            ClientConfig.motionEffects(), dev.calamidade_awakening.api.CelestialSolidMath.caps(ClientHooks.coordinator().limits()),
            mc.level.getMoonPhase());
        // 0.17.0: models are placed, admitted and posed first; those shown as their fallback become sprites below.
        if (models != null) list = models.plan(list, new SkyModels.Context(spriteContext,
            dev.calamidade_awakening.api.ModelMath.caps(ClientHooks.coordinator().limits())));
        boolean anySprites = sprites != null && sprites.prepare(list, spriteContext);
        if (anySprites) {
            drawnImages = sprites.images();
            drawnImpostors = sprites.impostors();
        }
        // 0.17.1: the near-world and window stages draw from this plan later in the frame (one plan, one bone upload).
        if (cinematic.active()) {
            planned = list;
            plannedValues = values;
            plannedFrame = frame;
        }
        // FRONT goes to its own layer only when the sky pass runs and will compose it over the procedural layers.
        boolean front = anySprites && sprites.anyFront() && sky != null && sky.needsPass();
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        try {
            drawAll(list, modelView, projection, values, false, front);
            if (passesNeedCoverage(camera, partial)) {
                RenderTarget target = coverageTarget(main.width, main.height);
                target.setClearColor(0, 0, 0, 0);
                target.clear(Minecraft.ON_OSX);
                target.bindWrite(true);
                drawAll(list, modelView, projection, values, true, front);
                main.bindWrite(true);
                coverageFrame = frame;
            }
            if (front) {
                RenderTarget target = frontTarget(main.width, main.height);
                target.setClearColor(0, 0, 0, 0);
                target.clear(Minecraft.ON_OSX);
                target.bindWrite(true);
                draws += sprites.draw(skyStage(list), false, true, modelView, projection, sh -> frameUniforms(sh, values), true);
                main.bindWrite(true);
                frontFrame = frame;
            }
        } finally {
            VertexBuffer.unbind();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
        }
    }

    /**
     * Draws the frame's objects in order to the bound target: stars and nebulae one by one, consecutive sprites as runs
     * (FRONT sprites left out when they go to the front layer).
     */
    private void drawAll(List<Drawn> list, Matrix4f modelView, Matrix4f projection, FrameValues values, boolean toCoverage,
                         boolean skipFront) {
        List<Drawn> run = new ArrayList<>();
        boolean depth = false;
        for (Drawn d : list) {
            if (!skyStage(d)) continue;   // 0.17.1: near-world and window objects are drawn later in the frame
            Object o = d.source().object();
            if (o instanceof SkyImage || o instanceof SkyImpostor) {
                run.add(d);
                continue;
            }
            flushSprites(run, modelView, projection, values, toCoverage, skipFront);
            if (o instanceof SkyModel) {
                // 0.17.0: the main depth buffer holds no world depth yet; it is cleared around the models (SkyModels).
                if (models == null || !models.drawn(d)) continue;
                if (!toCoverage && !depth) { SkyModels.clearDepth(); depth = true; }
                draws += models.draw(d, modelView, projection, sh -> frameUniforms(sh, values), toCoverage);
                continue;
            }
            if (o instanceof CelestialFrame.Slot slot) {
                // 0.16.2: a solid celestial replacement, in order: it hides the stars and objects drawn before it.
                if (celestial != null) celestial.drawSlot(slot, modelView, projection, toCoverage,
                    backdrop == null ? null : dir -> backdrop.bodyVisibility(dir[0], dir[1], dir[2]));
                draws++;
                continue;
            }
            drawOne(d, modelView, projection, values, toCoverage);
        }
        flushSprites(run, modelView, projection, values, toCoverage, skipFront);
        if (depth) SkyModels.clearDepth();
    }

    private void flushSprites(List<Drawn> run, Matrix4f modelView, Matrix4f projection, FrameValues values, boolean toCoverage,
                              boolean skipFront) {
        if (run.isEmpty()) return;
        if (sprites != null) draws += sprites.draw(run, skipFront, false, modelView, projection, sh -> frameUniforms(sh, values), toCoverage);
        run.clear();
    }

    /** True when an entry is drawn in the sky stage (every sky object; cinematic objects of the sky stage). */
    private static boolean skyStage(Drawn d) {
        var p = d.source().placed();
        return p == null || p.rep() == CinematicMath.Representation.SYNTHETIC;
    }

    private static List<Drawn> skyStage(List<Drawn> list) {
        List<Drawn> out = new ArrayList<>(list.size());
        for (Drawn d : list) if (skyStage(d)) out.add(d);
        return out;
    }

    /**
     * 0.17.1, {@code AFTER_BLOCK_ENTITIES}: cinematic models near the player, with the world's depth (terrain hides
     * them and they hide terrain). Nothing runs without an active scene.
     */
    void drawWorld(RenderLevelStageEvent event) {
        if (!cinematic.active() || plannedFrame != frame || models == null || plannedValues == null) return;
        FrameValues values = plannedValues;
        boolean any = false;
        for (Drawn d : planned) {
            var p = d.source().placed();
            if (p == null || p.rep() != CinematicMath.Representation.WORLD || !models.drawn(d)) continue;
            if (!any) {
                any = true;
                RenderSystem.disableCull();
                RenderSystem.enableBlend();
            }
            draws += models.draw(d, event.getModelViewMatrix(), event.getProjectionMatrix(), sh -> frameUniforms(sh, values), false, true);
        }
        if (any) restoreWorldState();
    }

    /**
     * 0.17.1, {@code AFTER_TRIPWIRE_BLOCKS}: each open window: its background, a masked depth reset to far, the scene's
     * objects in order (masked to the window), and the reset again so later passes read the window as sky.
     */
    void drawWindows(RenderLevelStageEvent event) {
        if (!cinematic.active() || cinematic.windows().isEmpty() || plannedFrame != frame || plannedValues == null) return;
        FrameValues values = plannedValues;
        Matrix4f modelView = event.getModelViewMatrix(), projection = event.getProjectionMatrix();
        try {
            for (CinematicFrame.Window w : cinematic.windows()) {
                if (w.window().planar() != (event.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER)) continue;
                if (w.openness() <= 0 || w.radius() <= 0) continue;
                cinematic.drawWindowVeil(w, modelView, false);
                cinematic.drawWindowVeil(w, modelView, true);
                RenderSystem.disableCull();
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.enableBlend();
                Consumer<ShaderInstance> uniforms = sh -> {
                    frameUniforms(sh, values);
                    CinematicFrame.windowUniforms(sh, w);
                };
                List<Drawn> run = new ArrayList<>();
                for (Drawn d : planned) {
                    var p = d.source().placed();
                    if (p == null || p.rep() != CinematicMath.Representation.WINDOW || p.scene() != w.scene()) continue;
                    Object o = d.source().object();
                    if (o instanceof SkyImage || o instanceof SkyImpostor) { run.add(d); continue; }
                    if (!run.isEmpty() && sprites != null) { draws += sprites.draw(run, false, false, modelView, projection, uniforms, false); run.clear(); }
                    if (o instanceof SkyModel && models != null && models.drawn(d)) draws += models.draw(d, modelView, projection, uniforms, false);
                }
                if (!run.isEmpty() && sprites != null) draws += sprites.draw(run, false, false, modelView, projection, uniforms, false);
                cinematic.drawWindowVeil(w, modelView, true);
            }
        } finally {
            VertexBuffer.unbind();
            restoreWorldState();
        }
    }

    private static void restoreWorldState() {
        GL11.glDepthRange(0, 1);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
    }

    /** Uniforms of sky_objects.glsl shared by every object of the frame (the sprite shader reads the rest per object). */
    private static void frameUniforms(ShaderInstance shader, FrameValues v) {
        CinematicFrame.windowUniforms(shader, null);
        shader.safeGetUniform("CaFrame").set(v.exposure(), v.night(), 0, 0);
        shader.safeGetUniform("CaVeilTop").set(v.top()[0], v.top()[1], v.top()[2]);
        shader.safeGetUniform("CaVeilHorizon").set(v.horizon()[0], v.horizon()[1], v.horizon()[2]);
        shader.safeGetUniform("CaVeilFog").set(v.fog()[0], v.fog()[1], v.fog()[2]);
        shader.safeGetUniform("CaVeil").set(v.blend(), v.fogDensity(), 0, 0);
    }

    /** Values shared by every object of the frame (sky_objects.glsl): exposure, night, veil and twinkle scale. */
    private record FrameValues(float exposure, float night, float[] top, float[] horizon, float[] fog, float blend,
                               float fogDensity, double timeOfDay, float twinkleScale, boolean motion) {}

    private FrameValues values(Minecraft mc, Vec3 camera, float partial) {
        boolean normal = mc.level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL;
        float night = normal ? Math.clamp(2 * mc.level.getStarBrightness(partial) * (1 - mc.level.getRainLevel(partial)), 0f, 1f) : 1;
        float exposure = sky == null ? 1 : sky.exposure();
        var atmo = atmosphere == null ? null : atmosphere.state(camera, partial);
        boolean veil = atmo != null && atmo.active();
        float[] top = veil ? new float[] {atmo.skyTop().r(), atmo.skyTop().g(), atmo.skyTop().b()} : new float[3];
        float[] horizon = veil ? new float[] {atmo.skyHorizon().r(), atmo.skyHorizon().g(), atmo.skyHorizon().b()} : new float[3];
        float[] fog = veil ? new float[] {atmo.fogColor().r(), atmo.fogColor().g(), atmo.fogColor().b()} : new float[3];
        double timeOfDay = normal ? mc.level.getTimeOfDay(partial) : Double.NaN;
        float twinkle = SkyObjectsMath.twinkleScale(ClientConfig.screenEffects(), mc.options.hideLightningFlash().get());
        return new FrameValues(exposure, night, top, horizon, fog, veil ? atmo.skyBlend() : 0, veil ? atmo.fogDensity() : 0,
            timeOfDay, twinkle, ClientConfig.motionEffects());
    }

    private void drawOne(Drawn d, Matrix4f view, Matrix4f projection, FrameValues v, boolean toCoverage) {
        Object object = d.source().object();
        boolean celestial;
        if (object instanceof StarField f) celestial = f.celestial();
        else celestial = ((Nebula) object).celestial();
        // 0.16.2 hotfix B: the motion frame, then the object's own turn (rotation, spin) inside it.
        double[] m = d.frame() != null ? dev.calamidade_awakening.api.SkyMotionMath.multiply(d.frame(),
            SkyObjectsMath.frame(Double.NaN, false, d.rotation())) : SkyObjectsMath.frame(v.timeOfDay(), celestial, d.rotation());
        Matrix4f objectToWorld = new Matrix4f((float) m[0], (float) m[1], (float) m[2], 0, (float) m[3], (float) m[4], (float) m[5], 0,
            (float) m[6], (float) m[7], (float) m[8], 0, 0, 0, 0, 1);
        Matrix4f modelView = new Matrix4f(view).mul(objectToWorld);
        if (object instanceof StarField field) {
            Mesh mesh = meshes.get(field);
            if (mesh == null) {
                mesh = build(field);
                meshes.put(field, mesh);
            }
            mesh.lastUsed = frame;
            int quads = mesh.lineQuads + Math.min(d.stars(), mesh.stars);
            if (quads <= 0) return;
            ShaderInstance shader = starShader;
            common(shader, objectToWorld, d, v, field.blend(), field.atmosphere(), field.darkening(), field.darkeningStrength(),
                field.daylight(), field.horizon());
            double seconds = v.motion() ? d.source().seconds() % 3600.0 : 0;
            shader.safeGetUniform("CaStar").set(MIN_HALF_PIXELS, field.twinkle() * v.twinkleScale(), field.twinkleSpeed(), (float) seconds);
            shader.safeGetUniform("CaStarB").set(field.square() ? 1f : 0f, 0f, 0f, 0f);
            drawQuads(mesh.buffer, quads, shader, modelView, projection, toCoverage);
        } else {
            Nebula nebula = (Nebula) object;
            ShaderInstance shader = nebulaShader;
            common(shader, objectToWorld, d, v, nebula.blend(), nebula.atmosphere(), nebula.darkening(), nebula.darkeningStrength(),
                nebula.daylight(), nebula.horizon());
            // 0.16.2: arcs share the sphere mesh of the bands.
            boolean band = nebula.shape() != Nebula.Shape.CLOUD;
            boolean arc = nebula.shape() == Nebula.Shape.ARC;
            double[] center = SkyObjectsMath.direction(nebula.azimuth(), nebula.elevation());
            double[][] basis = SkyObjectsMath.basis(center);
            double roll = Math.toRadians(nebula.roll()), cr = Math.cos(roll), sr = Math.sin(roll);
            double[] right = {basis[0][0] * cr + basis[1][0] * sr, basis[0][1] * cr + basis[1][1] * sr, basis[0][2] * cr + basis[1][2] * sr};
            double[] up = {-basis[0][0] * sr + basis[1][0] * cr, -basis[0][1] * sr + basis[1][1] * cr, -basis[0][2] * sr + basis[1][2] * cr};
            int octaves = SkyObjectsMath.caps(ClientHooks.coordinator().limits()).octaves();
            shader.safeGetUniform("CaNebA").set(arc ? 2 : band ? 1 : 0, (float) Math.toRadians(nebula.extent()), nebula.density(), nebula.detail());
            shader.safeGetUniform("CaNebB").set(nebula.warp(), SkyObjectsMath.noiseOffset(nebula.seed()), octaves,
                (float) Math.toRadians(nebula.radius()));
            if (arc) {
                int[] spectrum = nebula.spectrum();
                if (spectrum.length < 2) spectrum = new int[] {nebula.outer(), nebula.inner(), nebula.outer()};
                for (int i = 0; i < Nebula.MAX_SPECTRUM; i++) {
                    int c = spectrum[Math.min(i, spectrum.length - 1)];
                    shader.safeGetUniform("CaNebS" + i).set(BeamFrame.red(c), BeamFrame.green(c), BeamFrame.blue(c), ((c >>> 24) & 0xFF) / 255f);
                }
                shader.safeGetUniform("CaNebC").set((float) spectrum.length, nebula.wisps(), 0f, 0f);
            }
            shader.safeGetUniform("CaNebInner").set(BeamFrame.red(nebula.inner()), BeamFrame.green(nebula.inner()),
                BeamFrame.blue(nebula.inner()), ((nebula.inner() >>> 24) & 0xFF) / 255f);
            shader.safeGetUniform("CaNebOuter").set(BeamFrame.red(nebula.outer()), BeamFrame.green(nebula.outer()),
                BeamFrame.blue(nebula.outer()), ((nebula.outer() >>> 24) & 0xFF) / 255f);
            shader.safeGetUniform("CaNebCenter").set((float) center[0], (float) center[1], (float) center[2]);
            shader.safeGetUniform("CaNebRight").set((float) right[0], (float) right[1], (float) right[2]);
            shader.safeGetUniform("CaNebUp").set((float) up[0], (float) up[1], (float) up[2]);
            VertexBuffer mesh = band ? sphere : cloud;
            drawQuads(mesh, band ? SEGMENTS * RINGS : GRID * GRID, shader, modelView, projection, toCoverage);
        }
    }

    /** Uniforms of sky_objects.glsl for one object. */
    private static void common(ShaderInstance shader, Matrix4f objectToWorld, Drawn d, FrameValues v, SkyBlend blend,
                               float atmosphere, SkyDarkening darkening, float strength, float daylight, float horizon) {
        shader.safeGetUniform("CaWorld").set(objectToWorld);
        shader.safeGetUniform("CaObjA").set(blend.ordinal(), d.opacity(), d.source().brightness(), atmosphere);
        shader.safeGetUniform("CaObjB").set(darkening.ordinal(), strength, daylight,
            horizon > 0 ? (float) Math.sin(Math.toRadians(horizon)) : 0);
        shader.safeGetUniform("CaFrame").set(v.exposure(), v.night(), 0, 0);
        shader.safeGetUniform("CaVeilTop").set(v.top()[0], v.top()[1], v.top()[2]);
        shader.safeGetUniform("CaVeilHorizon").set(v.horizon()[0], v.horizon()[1], v.horizon()[2]);
        shader.safeGetUniform("CaVeilFog").set(v.fog()[0], v.fog()[1], v.fog()[2]);
        shader.safeGetUniform("CaVeil").set(v.blend(), v.fogDensity(), 0, 0);
    }

    /**
     * Draws the first {@code quads} quads of a static buffer, like {@code VertexBuffer.drawWithShader} (javap: default
     * uniforms, apply, {@code drawElements} with the shared quad index buffer, clear) but with a count. Premultiplied
     * blending: on the screen the alpha channel is kept; on the coverage layer it accumulates the coverage.
     */
    private void drawQuads(VertexBuffer buffer, int quads, ShaderInstance shader, Matrix4f modelView, Matrix4f projection,
                           boolean toCoverage) {
        buffer.bind();
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, Minecraft.getInstance().getWindow());
        shader.apply();
        RenderSystem.enableBlend();
        if (toCoverage) RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        else RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        RenderSystem.drawElements(GL11.GL_TRIANGLES, quads * 6, RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS).type().asGLType);
        shader.clear();
        draws++;
    }

    private RenderTarget coverageTarget(int width, int height) {
        if (coverage == null) coverage = new TextureTarget(width, height, false, Minecraft.ON_OSX);
        else if (coverage.width != width || coverage.height != height) coverage.resize(width, height, Minecraft.ON_OSX);
        return coverage;
    }

    /** The front layer (0.14.0, phase 4), allocated on the first frame that needs it. */
    private RenderTarget frontTarget(int width, int height) {
        if (frontLayer == null) frontLayer = new TextureTarget(width, height, false, Minecraft.ON_OSX);
        else if (frontLayer.width != width || frontLayer.height != height) frontLayer.resize(width, height, Minecraft.ON_OSX);
        return frontLayer;
    }

    /**
     * Uniforms of the coverage layer for the sky and atmosphere passes ({@code calamidade_sky.glsl}): {@code CaEl.x} = 1
     * and {@code CaElTex} when the layer was drawn this frame, else 0 (the passes then run the path without objects).
     * A snapshot: call while queueing the pass, apply inside it.
     */
    Consumer<Uniforms> uniforms() {
        boolean on = coverageFrame == frame && coverage != null;
        int id = on ? coverage.getColorTextureId() : 0;
        // 0.14.0 (phase 4): the front layer for the sky pass (CaEl.y = 1 and CaElFront when drawn this frame).
        boolean frontOn = frontFrame == frame && frontLayer != null;
        int frontId = frontOn ? frontLayer.getColorTextureId() : 0;
        return u -> {
            if (on) u.glTexture("CaElTex", id);
            if (frontOn) u.glTexture("CaElFront", frontId);
            u.f4("CaEl", on ? 1 : 0, frontOn ? 1 : 0, 0, 0);
        };
    }

    /** Uploads the shared nebula meshes once (render thread). */
    private void prepare() {
        if (cloud != null) return;
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(GRID * GRID * 4 * 20)) {
            BufferBuilder b = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            for (int j = 0; j < GRID; j++) for (int i = 0; i < GRID; i++) {
                int[][] corners = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
                for (int[] c : corners) b.addVertex(0, 0, 0).setUv(c[0] * 2f / GRID - 1, c[1] * 2f / GRID - 1);
            }
            cloud = upload(b);
        }
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(SEGMENTS * RINGS * 4 * 20)) {
            BufferBuilder b = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            for (int j = 0; j < RINGS; j++) for (int i = 0; i < SEGMENTS; i++) {
                int[][] corners = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
                for (int[] c : corners) {
                    double[] d = BackdropMath.panoramaDirection(c[0] / (double) SEGMENTS, c[1] / (double) RINGS);
                    b.addVertex((float) d[0] * RADIUS, (float) d[1] * RADIUS, (float) d[2] * RADIUS).setUv(0, 0);
                }
            }
            sphere = upload(b);
        }
    }

    private static VertexBuffer upload(BufferBuilder builder) {
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(builder.buildOrThrow());
        VertexBuffer.unbind();
        return buffer;
    }

    /** Builds the static mesh of a field: constellation lines (pieces along the great circle), then the stars. */
    private Mesh build(StarField field) {
        List<SkyObjectsMath.Star> stars = SkyObjectsMath.stars(field);
        List<SkyObjectsMath.Segment> segments = SkyObjectsMath.segments(field);
        int pieces = 0;
        for (var s : segments) pieces += SkyObjectsMath.pieces(s);
        int quads = pieces + stars.size();
        builtMeshes++;
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(Math.max(1, quads) * 4 * STAR_FORMAT.getVertexSize())) {
            BufferBuilder b = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, STAR_FORMAT);
            for (var s : segments) {
                int n = SkyObjectsMath.pieces(s);
                int half = (int) Math.clamp(Math.round(s.halfWidth() * 1e5), 1, 32767);
                for (int k = 0; k < n; k++) {
                    double t0 = k / (double) n, t1 = (k + 1) / (double) n;
                    double[] p0 = SkyObjectsMath.along(s, t0), p1 = SkyObjectsMath.along(s, t1);
                    double[] tangent = SkyObjectsMath.unit(new double[] {p1[0] - p0[0], p1[1] - p0[1], p1[2] - p0[2]});
                    lineVertex(b, p0, tangent, -1, (float) t0, s.argb(), half);
                    lineVertex(b, p1, tangent, -1, (float) t1, s.argb(), half);
                    lineVertex(b, p1, tangent, 1, (float) t1, s.argb(), half);
                    lineVertex(b, p0, tangent, 1, (float) t0, s.argb(), half);
                }
            }
            float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
            for (var s : stars) {
                int gain = (int) Math.clamp(Math.round(s.intensity() * 1000), 0, 32767);
                int phase = Math.round(s.phase() * 1000);
                int half = (int) Math.clamp(Math.round(s.halfSize() * 1e5), 1, 32767);
                for (float[] c : corners)
                    b.addVertex(s.x() * RADIUS, s.y() * RADIUS, s.z() * RADIUS).setColor(s.argb()).setUv(c[0], c[1])
                        .setUv1(gain, phase).setUv2(half, 0).setNormal(0, 1, 0);
            }
            if (quads == 0) return new Mesh(null, 0, 0);
            return new Mesh(upload(b), pieces, stars.size());
        }
    }

    /** One corner of a line piece: the point on the great circle, the tangent (the width opens on screen), across ±1. */
    private static void lineVertex(BufferBuilder b, double[] p, double[] tangent, int across, float along, int argb, int half) {
        b.addVertex((float) p[0] * RADIUS, (float) p[1] * RADIUS, (float) p[2] * RADIUS)
            .setColor(argb).setUv(along, across).setUv1(1000, 0).setUv2(half, 1)
            .setNormal((float) tangent[0], (float) tangent[1], (float) tangent[2]);
    }

    /**
     * Once per frame: lets the texture cache upload what finished decoding (within the profile's limits) and frees what
     * went unused; then frees star field meshes not drawn for {@value #KEEP_FRAMES} frames (cheap).
     */
    void sweep() {
        if (textures != null) {
            textures.pump(SkySpriteMath.caps(ClientHooks.coordinator().limits()));
            textures.sweep();
        }
        if (sprites != null) sprites.sweep();
        if (models != null) models.pump();
        if (frame % 300 != 0 || meshes.isEmpty()) return;
        meshes.entrySet().removeIf(e -> {
            if (frame - e.getValue().lastUsed < KEEP_FRAMES) return false;
            if (e.getValue().buffer != null) e.getValue().buffer.close();
            return true;
        });
    }

    /** Releases every mesh and the coverage layer (resource reload, leaving the world, shader reload). */
    void clear() {
        cinematic.clear();
        planned = List.of();
        for (Mesh m : meshes.values()) if (m.buffer != null) m.buffer.close();
        meshes.clear();
        if (cloud != null) cloud.close();
        if (sphere != null) sphere.close();
        cloud = sphere = null;
        if (coverage != null) coverage.destroyBuffers();
        coverage = null;
        coverageFrame = -1;
        if (frontLayer != null) frontLayer.destroyBuffers();
        frontLayer = null;
        frontFrame = -1;
        if (sprites != null) sprites.clear();
        if (models != null) models.clear();
        computed = false;
        drawn = List.of();
    }

    /** 0.17.0: counters of the models of the last frame ({@link SkyModels#counters}), or zeros. */
    int[] modelCounters() { return models == null ? new int[13] : models.counters(); }
    /** 0.17.0: GPU bytes of the resident model meshes and meshes uploaded since start. */
    long[] modelMemory() { return models == null ? new long[2] : new long[] {models.meshBytes(), models.uploadsTotal()}; }
    /** 0.17.0: last model problem, empty when none. */
    /**
     * 0.17.1: camera-relative world direction of the sky object with that id this frame (images, impostors, models and
     * cinematic objects; the first drawn), or null. Lights of solid bodies (sun and moon replacements included) use it.
     */
    double[] objectDirection(String id) {
        if (id == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        boolean normal = mc.level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL;
        double timeOfDay = normal ? mc.level.getTimeOfDay(mc.getTimer().getGameTimeDeltaPartialTick(false)) : Double.NaN;
        boolean motion = ClientConfig.motionEffects();
        for (Drawn d : drawn()) {
            Source s = d.source();
            Object o = s.object();
            if (!id.equals(idOf(o))) continue;
            if (s.placed() != null) {
                double[] r = s.placed().rel();
                double len = Math.sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2]);
                return len < 1e-9 ? null : new double[] {r[0] / len, r[1] / len, r[2] / len};
            }
            double az, el;
            boolean celestial;
            switch (o) {
                case SkyImage i when s.state() instanceof SkyImage.State st -> {
                    az = st.azimuth() + (i.drift() == 0 || !motion ? 0 : (i.drift() * s.seconds()) % 360.0); el = st.elevation(); celestial = i.celestial();
                }
                case SkyImpostor i when s.state() instanceof SkyImpostor.State st -> { az = st.azimuth(); el = st.elevation(); celestial = i.celestial(); }
                case SkyModel m when s.state() instanceof SkyModels.Sampled st -> { az = st.now().azimuth(); el = st.now().elevation(); celestial = m.celestial(); }
                default -> { continue; }
            }
            double[] frame = d.frame() != null ? d.frame() : SkyObjectsMath.frame(timeOfDay, celestial, 0);
            double[] c = SkyObjectsMath.direction(az, el);
            return SkyObjectsMath.apply(frame, c[0], c[1], c[2]);
        }
        return null;
    }

    /** 0.17.1: world point of an object (or socket) of an instance's cinematic scene, or null. */
    Vec3 cinematicPoint(long order, String object, String socket) { return cinematic.point(order, object, socket, models); }

    String modelProblem() { return models == null ? "" : models.lastProblem(); }
    /** 0.17.0: status of a model asset by geometry resource (tests), or null. */
    SkyModels.Status modelStatus(String geometry) { return models == null ? null : models.status(geometry); }
    /** 0.17.0: camera-relative direction of a socket of the model with that id drawn this frame, or null. */
    double[] modelSocket(String id, String bone) { return models == null ? null : models.socketDirection(id, bone); }

    /** Images and impostors drawn in the last frame (0.14.0, phase 4). */
    int[] spritesDrawn() { return new int[] {drawnImages, drawnImpostors}; }
    /** Sprites still waiting for a texture or descriptor in the last frame. */
    int spritesPending() { return sprites == null ? 0 : sprites.pending(); }
    /** Flipbooks frozen for flashes in the last frame. */
    int spritesFrozen() { return sprites == null ? 0 : sprites.frozen(); }
    /** Highest level of detail of the impostors drawn in the last frame, or −1. */
    int spriteLod() { return sprites == null ? -1 : sprites.lodLevel(); }
    /** True when the front layer was drawn this frame. */
    boolean frontDrawn() { return frontFrame == frame && frontLayer != null; }
    /** True when the front layer exists at all (tests: nothing allocated without FRONT objects). */
    boolean frontAllocated() { return frontLayer != null; }
    /** Color texture of the front layer, or 0 (tests). */
    int frontTexture() { return frontLayer == null ? 0 : frontLayer.getColorTextureId(); }
    /** The shared texture cache, or null. */
    SkyTextures textureCache() { return textures; }

    /** Star fields drawn in the last resolved frame. */
    int fields() { return drawnFields; }
    /** Stars drawn in the last resolved frame. */
    int stars() { return drawnStars; }
    /** Nebulae drawn in the last resolved frame. */
    int nebulae() { return drawnNebulae; }
    /** Active sky objects that competed in the last resolved frame. */
    int candidates() { return candidates; }
    /** True when objects were active but the game's sky was blocked. */
    boolean blocked() { return blocked; }
    /** True when the coverage layer was drawn this frame. */
    boolean coverageDrawn() { return coverageFrame == frame && coverage != null; }
    /** True when the coverage layer exists at all (tests: nothing allocated without objects). */
    boolean coverageAllocated() { return coverage != null; }
    /** Draw calls since start (tests). */
    int draws() { return draws; }
    /** Star field meshes built since start and kept now (tests). */
    long[] meshes() { return new long[] {builtMeshes, meshes.size()}; }
    /** Color texture of the coverage layer, or 0 (tests: pixel probes). */
    int coverageTexture() { return coverage == null ? 0 : coverage.getColorTextureId(); }
    /** Size of the coverage layer (tests). */
    int[] coverageSize() { return coverage == null ? new int[2] : new int[] {coverage.width, coverage.height}; }
}
