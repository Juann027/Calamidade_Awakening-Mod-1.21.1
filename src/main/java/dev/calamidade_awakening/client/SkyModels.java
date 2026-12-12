package dev.calamidade_awakening.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import dev.calamidade_awakening.api.CinematicMath;
import dev.calamidade_awakening.api.ModelClips;
import dev.calamidade_awakening.api.ModelGeometry;
import dev.calamidade_awakening.api.ModelMath;
import dev.calamidade_awakening.api.SkyObjectsMath;
import dev.calamidade_awakening.api.v1.Model;
import dev.calamidade_awakening.api.v1.SkyAnchor;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.SkyImpostor;
import dev.calamidade_awakening.api.v1.SkyModel;
import dev.calamidade_awakening.api.v1.Timeline;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Sky models of the frame (0.17.0): Blockbench geometry ({@link ModelGeometry}) drawn among the sky objects in their
 * drawing order by the {@link SkyObjectsFrame}. Render thread only, except the loading jobs.
 *
 * <p><b>Assets.</b> One entry per {@link Model} instance: the geometry and animation files are read, parsed and baked
 * into a CPU mesh on a worker ({@link Util#backgroundExecutor()}); the render thread only uploads finished meshes into a
 * static {@link VertexBuffer}, at most {@value #UPLOAD_VERTICES} vertices per frame (one asset always passes). Textures
 * come from the shared {@link SkyTextures} cache (its memory and upload budgets apply). A missing or invalid file is
 * logged once and the model shows its fallback, if any. Everything is released after {@value #KEEP_FRAMES} unused
 * frames, on resource reload and when leaving the world.
 *
 * <p><b>Frame.</b> {@link #plan} places every visible model (angular size, direction, motion frame, facing), culls it
 * against the view, admits it by priority within the profile's {@link ModelMath.Caps}, chooses its tier (full, reduced
 * animation, fallback or hidden) and replaces fallback models by their authored impostor or image in the list the
 * sprites use. Poses are evaluated only for admitted models (reduced ones every {@value ModelMath#REDUCED_RATE} frames);
 * bone matrices (pose × placement) go to one {@link DataTexture} upload per frame. {@link #draw} then draws one model:
 * one call per material group, opaque and cutout groups before translucent ones, plus one depth-only pre-pass while it
 * fades.
 *
 * <p><b>Depth.</b> At {@code AFTER_SKY} the main depth buffer holds no world depth yet (the level clears it before the
 * sky and the sky writes none). The engine clears it before the first model, gives each model its own slice with
 * {@code glDepthRange} (later in the drawing order = nearer, so the sky's painter order between objects is kept) and
 * clears it again after the last one, so the world draws exactly as before. The vertex shader writes a depth linear in
 * the distance to the camera across the model's bounding sphere. No framebuffer is created. Without models nothing of
 * this runs. The coverage layer (no depth attachment) receives the models' silhouettes without self-occlusion.
 */
final class SkyModels {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    /** Vertex format: position (model space), texture UV, bone index (UV2.x) and normal. */
    static final VertexFormat FORMAT = VertexFormat.builder()
        .add("Position", VertexFormatElement.POSITION).add("UV0", VertexFormatElement.UV0).add("UV2", VertexFormatElement.UV2)
        .add("Normal", VertexFormatElement.NORMAL).padding(1).build();
    /** Texels per bone row (a 3 × 4 matrix). */
    static final int BONE_TEXELS = 3;
    /** Most bone rows uploaded per frame. */
    static final int MAX_BONE_ROWS = 2048;
    /** Most quads in one model (larger meshes are refused). */
    static final int MAX_QUADS = 65_536;
    /** Vertices uploaded per frame at most (one asset always passes). */
    static final int UPLOAD_VERTICES = 98_304;
    /** Frames an asset stays after it was last used. */
    static final int KEEP_FRAMES = 1200;
    private static final int INSTANCE_FRAMES = 600;

    /** The sampled state of a model this frame, with its sampler (animation tracks and phases). */
    record Sampled(SkyModel.State now, SkyModel.State ahead, Timeline.Sampler sampler) {}

    enum Status { PENDING, READY, FAILED }

    /** Output of a loading job (worker thread). */
    private record Loaded(ModelGeometry.Geometry geometry, ModelGeometry.Mesh mesh, Map<String, ModelClips.Clip> clips,
                          int[] groupOf, List<String> warnings) {}

    /** One model asset: loading, uploaded or failed. */
    static final class Asset {
        final Model model;
        Status status = Status.PENDING;
        String error;
        ModelGeometry.Geometry geometry;
        ModelGeometry.Mesh mesh;
        VertexBuffer buffer;
        Map<String, ModelClips.Clip> clips = Map.of();
        final Map<String, ModelClips.Bound> bound = new HashMap<>();
        final Set<String> missingClips = new HashSet<>();
        float radius;
        float[] center, rest;
        int quads, groupsWithQuads;
        long generation, lastUsed, bytes;
        CompletableFuture<Loaded> job;

        Asset(Model model) { this.model = model; }

        boolean ready() { return status == Status.READY && buffer != null; }
    }

    /** One model of one source: its pose buffers, tier and this frame's placement. */
    static final class Instance {
        Asset asset;
        SkyModel model;
        ModelMath.Pose pose;
        ModelMath.Tier tier;
        long lastUsed, key;
        int index, boneBase, slot;
        float[] place;
        double near, far, pixels, seconds;
        float opacity;
        double[] light = new double[3];
        float lightIntensity, emission;
        Sampled sampled;
        boolean posed;
        /** 0.17.1: cinematic placement of this frame, or null (a sky model). */
        CinematicFrame.Placed placed;
        int lightColor, ambientColor;
        float ambient;
    }

    private record InstanceKey(long key, SkyModel model) {}

    private final SkyTextures textures;
    private final Map<Model, Asset> assets = new IdentityHashMap<>();
    private final Map<InstanceKey, Instance> instances = new HashMap<>();
    private final Map<SkyObjectsFrame.Drawn, Instance> planned = new IdentityHashMap<>();
    private final Map<String, Instance> byId = new HashMap<>();
    private final Set<String> reported = new HashSet<>();
    private final DataTexture boneData = new DataTexture(BONE_TEXELS, MAX_BONE_ROWS);
    private final float[] boneRows = new float[MAX_BONE_ROWS * BONE_TEXELS * 4];
    private final float[] scratch = new float[12];
    private ShaderInstance shader;
    private long frame, generation;
    private int boneTexture, slots;
    // Counters of the last planned frame (F7, tests).
    private int full, reduced, fallback, hidden, culled, pending, demoted, quadsDrawn, bonesEvaluated, draws, uploadsFrame;
    private long uploadsTotal;
    private int failures;
    private String lastProblem = "";

    SkyModels(SkyTextures textures) { this.textures = textures; }

    void shader(ShaderInstance value) { shader = value; }

    // ------------------------------------------------------------------------------------------------ assets

    /** The asset of a model, requesting it on first use (the job starts right away on a worker). */
    Asset asset(Model model) {
        Asset a = assets.get(model);
        if (a == null) {
            a = new Asset(model);
            assets.put(model, a);
            start(a);
        }
        a.lastUsed = frame;
        return a;
    }

    private void start(Asset a) {
        a.generation = generation;
        a.status = Status.PENDING;
        Model m = a.model;
        a.job = CompletableFuture.supplyAsync(() -> load(m), Util.backgroundExecutor());
    }

    /** Worker: reads, parses and bakes (no GL). */
    private static Loaded load(Model m) {
        ModelGeometry.Geometry g = ModelGeometry.parse(read(m.geometry(), "geometry"), m.identifier());
        int[] groupOf = new int[g.bones().size()];
        for (int i = 0; i < groupOf.length; i++) {
            int own = m.groupOf(g.bones().get(i).name());
            int parent = g.bones().get(i).parent();
            groupOf[i] = own != 0 || parent < 0 ? own : groupOf[parent];
        }
        ModelGeometry.Mesh mesh = ModelGeometry.bake(g, groupOf, m.groups());
        if (mesh.quads() > MAX_QUADS) throw new ModelGeometry.FormatException(mesh.quads() + " faces, more than " + MAX_QUADS);
        List<String> warnings = new ArrayList<>(g.warnings());
        Map<String, ModelClips.Clip> clips = Map.of();
        if (m.animations() != null) {
            try {
                clips = ModelClips.parse(read(m.animations(), "animations"));
                for (ModelClips.Clip c : clips.values()) for (String w : c.warnings()) warnings.add(c.name() + ": " + w);
            } catch (RuntimeException bad) {
                warnings.add("animations " + m.animations() + " skipped: " + bad.getMessage());
            }
        }
        return new Loaded(g, mesh, clips, groupOf, warnings);
    }

    private static String read(String resource, String what) {
        ResourceLocation id = ResourceLocation.parse(resource);
        try (InputStream in = Minecraft.getInstance().getResourceManager().getResourceOrThrow(id).open()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.FileNotFoundException missing) {
            throw new IllegalStateException(what + " not found in any resource pack: " + id);
        } catch (java.io.IOException bad) {
            throw new IllegalStateException(what + " could not be read: " + id + " — " + bad.getMessage());
        }
    }

    /**
     * Once per frame (render thread): finishes loading jobs and uploads finished meshes within
     * {@value #UPLOAD_VERTICES} vertices; then frees assets and instances unused for a while.
     */
    void pump() {
        frame++;
        uploadsFrame = 0;
        int budget = UPLOAD_VERTICES;
        for (Asset a : assets.values()) {
            if (a.status == Status.PENDING && a.job != null && a.job.isDone()) {
                try {
                    Loaded l = a.job.join();
                    if (a.generation != generation) { a.job = null; start(a); continue; }
                    a.geometry = l.geometry();
                    a.mesh = l.mesh();
                    a.clips = l.clips();
                    a.radius = ModelMath.radius(l.geometry());
                    a.center = l.geometry().center();
                    float[][] rest = ModelMath.restPose(l.geometry().bones());
                    a.rest = new float[rest.length * 12];
                    for (int i = 0; i < rest.length; i++) System.arraycopy(rest[i], 0, a.rest, i * 12, 12);
                    a.quads = l.mesh().quads();
                    a.groupsWithQuads = 0;
                    for (int q : l.mesh().groupQuads()) if (q > 0) a.groupsWithQuads++;
                    for (String w : l.warnings()) note(a.model + ":" + w, "Sky model " + a.model.geometry() + ": " + w);
                    a.status = Status.READY;   // uploaded below when the budget allows
                } catch (Exception failure) {
                    Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                    fail(a, cause.getMessage());
                }
                a.job = null;
            }
            if (a.status == Status.READY && a.buffer == null && a.mesh != null && (uploadsFrame == 0 || a.mesh.vertices() <= budget)) {
                upload(a);
                budget -= a.mesh.vertices();
                a.mesh = null;   // the CPU copy is not kept once on the GPU
                uploadsFrame++;
                uploadsTotal++;
            }
        }
        if (frame % 300 == 0) sweep();
    }

    private void fail(Asset a, String message) {
        a.status = Status.FAILED;
        a.error = message;
        failures++;
        problem("model:" + a.model.geometry(), "Sky model " + a.model.geometry() + " is skipped (its fallback shows, if any): " + message);
    }

    private void upload(Asset a) {
        ModelGeometry.Mesh m = a.mesh;
        int vertices = m.vertices();
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(Math.max(1, vertices) * FORMAT.getVertexSize())) {
            BufferBuilder b = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, FORMAT);
            // Counter-clockwise from outside (the baked order is clockwise): corners 0, 3, 2, 1.
            int[] order = {0, 3, 2, 1};
            for (int q = 0; q < m.quads(); q++) for (int k : order) {
                int v = q * 4 + k;
                b.addVertex(m.positions()[v * 3], m.positions()[v * 3 + 1], m.positions()[v * 3 + 2])
                    .setUv(m.uvs()[v * 2], m.uvs()[v * 2 + 1]).setUv2(m.bones()[v], 0)
                    .setNormal(m.normals()[v * 3], m.normals()[v * 3 + 1], m.normals()[v * 3 + 2]);
            }
            MeshData data = b.build();
            if (data == null) { fail(a, "the geometry has no faces"); return; }
            VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            buffer.bind();
            buffer.upload(data);
            VertexBuffer.unbind();
            a.buffer = buffer;
            a.bytes = (long) vertices * FORMAT.getVertexSize();
        }
    }

    /** Bound clip of an asset by playback name, or null (a missing clip is reported once). */
    private ModelClips.Bound clip(Asset a, String name) {
        ModelClips.Bound b = a.bound.get(name);
        if (b != null || a.missingClips.contains(name)) return b;
        for (ModelClips.Clip c : a.clips.values()) if (c.named(name)) { b = ModelClips.bind(c, a.geometry); break; }
        if (b == null) {
            a.missingClips.add(name);
            note("clip:" + a.model + ":" + name, "Sky model " + a.model.geometry() + ": animation '" + name + "' not found in "
                + a.model.animations() + " (the model shows without it)");
            return null;
        }
        for (String bone : ModelClips.missingBones(b))
            note("bone:" + a.model + ":" + name + ":" + bone, "Sky model " + a.model.geometry() + ": animation '" + name
                + "' moves bone '" + bone + "', which the geometry does not have (ignored)");
        a.bound.put(name, b);
        return b;
    }

    // ------------------------------------------------------------------------------------------------ frame

    /** Values of the frame for the models (from the sprite context) and the profile's model caps. */
    record Context(SkySprites.Context sky, ModelMath.Caps caps) {}

    /**
     * Places, culls, admits and poses this frame's models; returns the list to draw: models kept in place, fallback
     * models replaced by their impostor or image, hidden and culled models removed. Returns {@code list} itself when it
     * has no model.
     */
    List<SkyObjectsFrame.Drawn> plan(List<SkyObjectsFrame.Drawn> list, Context ctx) {
        planned.clear();
        byId.clear();
        full = reduced = fallback = hidden = culled = pending = demoted = quadsDrawn = bonesEvaluated = draws = slots = 0;
        boolean any = false;
        for (SkyObjectsFrame.Drawn d : list) if (d.source().object() instanceof SkyModel) { any = true; break; }
        if (!any) return list;
        SkySprites.Context sky = ctx.sky();
        Matrix4f viewProj = new Matrix4f(sky.projection()).mul(sky.modelView());
        double p11 = sky.projection().m11();
        List<ModelMath.Candidate> candidates = new ArrayList<>();
        List<Instance> visible = new ArrayList<>();
        Map<SkyObjectsFrame.Drawn, Instance> seen = new IdentityHashMap<>();
        for (SkyObjectsFrame.Drawn d : list) {
            if (!(d.source().object() instanceof SkyModel model) || !(d.source().state() instanceof Sampled s)) continue;
            Instance in = instances.computeIfAbsent(new InstanceKey(d.source().key(), model), k -> new Instance());
            in.lastUsed = frame;
            in.model = model;
            in.key = d.source().key();
            in.sampled = s;
            in.opacity = d.opacity();
            in.asset = asset(model.model());
            double[] m = d.frame() != null ? d.frame() : SkyObjectsMath.frame(sky.timeOfDay(), model.celestial(), 0);
            SkyModel.State st = s.now();
            in.seconds = seconds(model, d, sky);
            // 0.17.1: a cinematic object is already placed, culled and measured by the CinematicFrame.
            CinematicFrame.Placed cp = d.source().placed();
            in.placed = cp;
            if (cp != null) {
                in.pixels = cp.pixels();
                Asset ca = in.asset;
                if (ca.ready()) {
                    in.place = CinematicMath.placement(cp.rel(), cp.rotation(), cp.sizeBlocks() / (2.0 * ca.radius), ca.center, cp.scale());
                    in.near = cp.near();
                    in.far = cp.far();
                }
                admitCandidate(in, model, candidates, visible);
                seen.put(d, in);
                continue;
            }
            double clock = sky.motion() ? in.seconds : 0;
            double yaw = st.yaw() + (model.spin() == 0 ? 0 : (model.spin() * clock) % 360.0);
            double[] motion = null;
            if (model.facing() == SkyModel.Facing.PATH && s.ahead() != null) {
                double[] a = SkyObjectsMath.direction(st.azimuth(), st.elevation()), b = SkyObjectsMath.direction(s.ahead().azimuth(), s.ahead().elevation());
                double[] t = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
                double len = Math.sqrt(t[0] * t[0] + t[1] * t[1] + t[2] * t[2]);
                if (len > 1e-7) motion = new double[] {t[0] / len, t[1] / len, t[2] / len};
            }
            double[] c = SkyObjectsMath.direction(st.azimuth(), st.elevation());
            double[] cw = SkyObjectsMath.apply(m, c[0], c[1], c[2]);
            double rb = ModelMath.skyRadius(st.size(), SkyObjectsFrame.RADIUS);
            if (sphereCulled(viewProj, cw[0] * SkyObjectsFrame.RADIUS, cw[1] * SkyObjectsFrame.RADIUS, cw[2] * SkyObjectsFrame.RADIUS, rb * 1.3)) {
                culled++;
                continue;
            }
            in.pixels = ModelMath.pixels(st.size(), p11, sky.height());
            Asset a = in.asset;
            if (a.ready()) {
                in.place = ModelMath.skyPlacement(m, st.azimuth(), st.elevation(), st.size(), facing(model.facing()), yaw, st.pitch(),
                    st.roll(), motion, a.center, a.radius, SkyObjectsFrame.RADIUS);
                in.near = SkyObjectsFrame.RADIUS - rb * 1.3;
                in.far = SkyObjectsFrame.RADIUS + rb * 1.3;
            }
            admitCandidate(in, model, candidates, visible);
            seen.put(d, in);
        }
        demoted = ModelMath.admit(candidates, ctx.caps());
        for (ModelMath.Candidate cand : candidates) {
            Instance in = visible.get(cand.index);
            in.tier = cand.tier;
            boolean evaluate = cand.bones > 0 && !cand.frozen && (cand.tier == ModelMath.Tier.FULL || !in.posed
                || (cand.tier == ModelMath.Tier.REDUCED && ModelMath.reducedTurn(frame, cand.index)));
            if (cand.tier == ModelMath.Tier.FULL || cand.tier == ModelMath.Tier.REDUCED) {
                if (evaluate) {
                    pose(in, sky);
                    bonesEvaluated += in.pose.bones;
                }
            }
        }
        // The list to draw and this frame's bone rows (pose × placement), in drawing order.
        List<SkyObjectsFrame.Drawn> out = new ArrayList<>(list.size());
        int rows = 0;
        long lastCluster = Long.MIN_VALUE;
        for (SkyObjectsFrame.Drawn d : list) {
            if (!(d.source().object() instanceof SkyModel model)) { out.add(d); continue; }
            Instance in = seen.get(d);
            if (in == null) continue;
            if (model.id() != null && in.placed == null) byId.putIfAbsent(model.id(), in);
            switch (in.tier) {
                case FULL, REDUCED -> {
                    int bones = in.pose.bones;
                    if (rows + bones > MAX_BONE_ROWS) { hidden++; continue; }
                    in.boneBase = rows;
                    float[] matrices = in.posed ? in.pose.matrices : in.asset.rest;
                    for (int b = 0; b < bones; b++) {
                        ModelMath.multiply(in.place, 0, matrices, b * 12, scratch, 0);
                        System.arraycopy(scratch, 0, boneRows, (rows + b) * 12, 12);
                    }
                    rows += bones;
                    light(in, model, list, sky);
                    // 0.17.1: overlapping cinematic objects share one depth slice (real occlusion between them); the
                    // near-world stage uses the world's depth instead.
                    CinematicFrame.Placed cp = in.placed;
                    if (cp != null && cp.rep() == CinematicMath.Representation.WORLD) in.slot = -1;
                    else if (cp != null && cp.clusterKey() == lastCluster && slots > 0) in.slot = slots - 1;
                    else {
                        in.slot = slots++;
                        lastCluster = cp == null ? Long.MIN_VALUE : cp.clusterKey();
                    }
                    planned.put(d, in);
                    out.add(d);
                    if (in.tier == ModelMath.Tier.FULL) full++; else reduced++;
                    quadsDrawn += in.asset.quads;
                }
                case FALLBACK -> {
                    SkyObjectsFrame.Drawn f = fallbackOf(d, model, in, sky);
                    if (f != null) { out.add(f); fallback++; } else hidden++;
                }
                default -> hidden++;
            }
        }
        if (rows > 0) boneTexture = boneData.upload(boneRows, rows);
        return out;
    }

    /** Adds an instance placed this frame to the admission (or shows its fallback while its asset is not ready). */
    private void admitCandidate(Instance in, SkyModel model, List<ModelMath.Candidate> candidates, List<Instance> visible) {
        Asset a = in.asset;
        if (a.ready() && in.place != null) {
            if (in.pose == null || in.pose.bones != a.geometry.bones().size()) { in.pose = new ModelMath.Pose(a.geometry.bones().size()); in.posed = false; }
            if (model.animations().isEmpty()) in.posed = false;
            in.index = visible.size();
            // A model without animations shows its rest pose: no bones to evaluate.
            int animated = model.animations().isEmpty() ? 0 : a.geometry.bones().size();
            candidates.add(new ModelMath.Candidate(visible.size(), model.priority(), in.pixels, a.quads, animated,
                a.groupsWithQuads + (in.opacity < .999f ? 1 : 0), model.hasFallback(), model.fallbackBelow(), model.reducedBelow(), in.tier));
        } else {
            if (a.status == Status.PENDING) pending++;
            in.place = null;
            in.tier = model.hasFallback() ? ModelMath.Tier.FALLBACK : ModelMath.Tier.HIDDEN;
            in.index = -1;
        }
        visible.add(in);
    }

    private static ModelMath.Facing facing(SkyModel.Facing f) {
        return switch (f) {
            case WORLD -> ModelMath.Facing.WORLD;
            case PATH -> ModelMath.Facing.PATH;
            default -> ModelMath.Facing.VIEWER;
        };
    }

    /** Clock of a model's animations and spin, seconds: the instance's or the world's. */
    private static double seconds(SkyModel model, SkyObjectsFrame.Drawn d, SkySprites.Context sky) {
        return model.clock() == SkyImage.Clock.WORLD ? sky.worldSeconds() : d.source().seconds();
    }

    /** Evaluates the instance's pose from its playing animations (bound on first use; missing clips are skipped). */
    private void pose(Instance in, SkySprites.Context sky) {
        Asset a = in.asset;
        List<Model.Animation> anims = in.model.animations();
        ModelClips.Bound[] bound = new ModelClips.Bound[anims.size()];
        double[] times = new double[anims.size()];
        float[] weights = new float[anims.size()];
        int n = 0;
        // Animations are the model's shape over time: they play with "motion effects" off (only the decorative spin stops).
        double clock = in.seconds;
        for (Model.Animation anim : anims) {
            ModelClips.Bound b = clip(a, anim.clip());
            if (b == null) continue;
            ModelClips.Loop mode = switch (anim.mode()) {
                case LOOP -> ModelClips.Loop.LOOP;
                case ONCE -> ModelClips.Loop.ONCE;
                case HOLD -> ModelClips.Loop.HOLD;
                case FILE -> b.clip().loop();
            };
            bound[n] = b;
            times[n] = b.clip().time(anim.time(clock, in.sampled.sampler()), mode);
            weights[n] = anim.weight(in.sampled.sampler());
            n++;
        }
        ModelMath.evaluate(a.geometry, in.pose, bound, times, weights, n);
        in.pose.evaluated = frame;
        in.posed = true;
    }

    /** Direction toward the light (world, unit), intensity and emission of an instance. */
    private void light(Instance in, SkyModel model, List<SkyObjectsFrame.Drawn> list, SkySprites.Context sky) {
        SkyModel.State st = in.sampled.now();
        in.lightIntensity = model.lighting() == SkyModel.Lighting.UNLIT ? 0 : st.light();
        in.emission = st.emission();
        in.lightColor = model.lightColor();
        in.ambient = model.ambient();
        in.ambientColor = model.ambientColor();
        CinematicFrame.Placed cp = in.placed;
        if (cp != null && cp.light() != null) {
            // 0.17.1: the scene's light object, by position (from this object toward it).
            if (model.lighting() != SkyModel.Lighting.UNLIT) in.lightIntensity = cp.lightIntensity();
            in.lightColor = cp.lightColor();
            in.ambient = cp.ambient();
            in.ambientColor = cp.ambientColor();
            in.light[0] = cp.light()[0]; in.light[1] = cp.light()[1]; in.light[2] = cp.light()[2];
            return;
        }
        double[] dir = switch (model.lighting()) {
            case DIRECTION -> SkyObjectsMath.direction(model.lightAzimuth(), model.lightElevation());
            case ANCHOR -> anchor(model.lightAnchor(), in.key, list, sky);
            case SUN -> anchor(SkyAnchor.sun(), in.key, list, sky);
            case UNLIT -> null;
        };
        if (dir == null) dir = SkyObjectsMath.direction(30, 60);
        double len = Math.sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2]);
        in.light[0] = dir[0] / len; in.light[1] = dir[1] / len; in.light[2] = dir[2] / len;
    }

    /** World direction of a light anchor: the sun or moon as drawn, or a sky image or model with that id. */
    private double[] anchor(SkyAnchor a, long key, List<SkyObjectsFrame.Drawn> list, SkySprites.Context sky) {
        if (a.kind() != SkyAnchor.Kind.OBJECT) {
            if (Double.isNaN(sky.timeOfDay())) return null;
            var dir = CelestialFrame.anchor(a.kind() == SkyAnchor.Kind.MOON, sky.timeOfDay());
            return new double[] {dir.x(), dir.y(), dir.z()};
        }
        double[] best = null;
        for (SkyObjectsFrame.Drawn d : list) {
            Object o = d.source().object();
            double az, el;
            boolean celestial;
            if (o instanceof SkyImage img && a.id().equals(img.id()) && d.source().state() instanceof SkyImage.State st) {
                double clock = sky.motion() ? d.source().seconds() : 0;
                az = st.azimuth() + (img.drift() == 0 ? 0 : (img.drift() * clock) % 360.0);
                el = st.elevation();
                celestial = img.celestial();
            } else if (o instanceof SkyModel sm && a.id().equals(sm.id()) && d.source().state() instanceof Sampled s) {
                az = s.now().azimuth();
                el = s.now().elevation();
                celestial = sm.celestial();
            } else continue;
            double[] m = d.frame() != null ? d.frame() : SkyObjectsMath.frame(sky.timeOfDay(), celestial, 0);
            double[] c = SkyObjectsMath.direction(az, el);
            double[] w = SkyObjectsMath.apply(m, c[0], c[1], c[2]);
            if (d.source().key() == key) return w;
            if (best == null) best = w;
        }
        return best;
    }

    /** The authored fallback of a model in the model's place, direction, size and opacity, or null. */
    private SkyObjectsFrame.Drawn fallbackOf(SkyObjectsFrame.Drawn d, SkyModel model, Instance in, SkySprites.Context sky) {
        SkyModel.State st = in.sampled.now();
        double[] m = d.frame() != null ? d.frame() : SkyObjectsMath.frame(sky.timeOfDay(), model.celestial(), 0);
        var src = d.source();
        if (model.fallbackImpostor() != null) {
            SkyImpostor imp = model.fallbackImpostor();
            var state = new SkyImpostor.State(st.opacity(), st.brightness(), st.azimuth(), st.elevation(), Math.min(st.size(), SkyImage.MAX_SIZE),
                st.yaw(), st.pitch(), Float.NaN);
            return new SkyObjectsFrame.Drawn(new SkyObjectsFrame.Source(imp, st.brightness(), 0, 0, src.seconds(), state, null,
                src.key(), null, null, fallbackPlacement(src.placed())), d.opacity(), 0, 0, m);
        }
        SkyImage img = model.fallbackImage();
        if (img == null) return null;
        var state = new SkyImage.State(st.opacity(), st.brightness(), st.azimuth(), st.elevation(), Math.min(st.size(), SkyImage.MAX_SIZE),
            st.roll(), Float.NaN);
        var sampler = in.sampled.sampler();
        var emission = img.emission() == null ? null : img.emission().sample(sampler);
        var solid = img.solid() == null ? null : img.solid().sample(sampler);
        return new SkyObjectsFrame.Drawn(new SkyObjectsFrame.Source(img, st.brightness(), 0, 0, src.seconds(), state, null,
            src.key(), emission, solid, fallbackPlacement(src.placed())), d.opacity(), 0, 0, m);
    }

    /** 0.17.1: a cinematic model's fallback stays in its window; a near-world one goes to the sky stage (sprites have no depth). */
    private static CinematicFrame.Placed fallbackPlacement(CinematicFrame.Placed p) {
        if (p == null || p.rep() != CinematicMath.Representation.WORLD) return p;
        return p.withRep(CinematicMath.Representation.SYNTHETIC);
    }

    /** True when a sphere (camera-relative) is outside one of the four side planes of {@code vp}. */
    static boolean sphereCulled(Matrix4f vp, double x, double y, double z, double r) {
        double[][] planes = {
            {vp.m03() + vp.m00(), vp.m13() + vp.m10(), vp.m23() + vp.m20(), vp.m33() + vp.m30()},
            {vp.m03() - vp.m00(), vp.m13() - vp.m10(), vp.m23() - vp.m20(), vp.m33() - vp.m30()},
            {vp.m03() + vp.m01(), vp.m13() + vp.m11(), vp.m23() + vp.m21(), vp.m33() + vp.m31()},
            {vp.m03() - vp.m01(), vp.m13() - vp.m11(), vp.m23() - vp.m21(), vp.m33() - vp.m31()}};
        for (double[] p : planes) {
            double len = Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
            if (len < 1e-12) continue;
            if ((p[0] * x + p[1] * y + p[2] * z + p[3]) / len < -r) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /** True when {@code d} is a model drawn as geometry this frame. */
    boolean drawn(SkyObjectsFrame.Drawn d) { return planned.containsKey(d); }

    /** True when at least one model is drawn as geometry this frame (the depth buffer must be prepared). */
    boolean any() { return !planned.isEmpty(); }

    /** Clears the depth buffer (to the far value) with depth writes enabled; called before the first and after the last model. */
    static void clearDepth() {
        RenderSystem.depthMask(true);
        RenderSystem.clearDepth(1.0);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.depthMask(false);
    }

    /**
     * Draws one planned model into the bound target: with its depth slice on the main target, without depth on the
     * coverage layer. Returns the draw calls made.
     */
    int draw(SkyObjectsFrame.Drawn d, Matrix4f modelView, Matrix4f projection, Consumer<ShaderInstance> frameUniforms, boolean toCoverage) {
        return draw(d, modelView, projection, frameUniforms, toCoverage, false);
    }

    /**
     * 0.17.1: draws one planned model; {@code world} draws a near-world cinematic object with the projection's depth
     * against the world's depth buffer (no slice, no sky reactions).
     */
    int draw(SkyObjectsFrame.Drawn d, Matrix4f modelView, Matrix4f projection, Consumer<ShaderInstance> frameUniforms, boolean toCoverage,
             boolean world) {
        Instance in = planned.get(d);
        if (in == null || shader == null || !in.asset.ready()) return 0;
        worldDraw = world;
        Asset a = in.asset;
        SkyModel model = in.model;
        SkyModel.State st = in.sampled.now();
        int calls = 0;
        a.buffer.bind();
        RenderSystem.AutoStorageIndexBuffer sequential = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        sequential.bind(a.quads * 6);
        VertexFormat.IndexType type = sequential.type();
        if (!toCoverage) {
            if (!world) {
                double slice = 1.0 / Math.max(1, slots);
                GL11.glDepthRange(1 - (in.slot + 1) * slice, 1 - in.slot * slice);
            }
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
        }
        try {
            boolean fading = in.opacity < .999f;
            int groups = model.model().groups();
            int[] start = groupStart(a), count = groupQuads(a);
            if (!toCoverage && fading) {
                // Depth-only pre-pass of the opaque and cutout groups: a fading model shows only its outer surface.
                RenderSystem.colorMask(false, false, false, false);
                RenderSystem.depthMask(true);
                for (int g = 0; g < groups; g++) {
                    if (count[g] == 0 || surface(model.model(), g) == Model.Surface.TRANSLUCENT) continue;
                    if (group(in, g, st, modelView, projection, frameUniforms, toCoverage)) {
                        GL11.glDrawElements(GL11.GL_TRIANGLES, count[g] * 6, type.asGLType, (long) start[g] * 6 * type.bytes);
                        shader.clear();
                        calls++;
                    }
                }
                RenderSystem.colorMask(true, true, true, true);
            }
            for (int pass = 0; pass < 2; pass++) {
                for (int g = 0; g < groups; g++) {
                    if (count[g] == 0) continue;
                    boolean translucent = surface(model.model(), g) == Model.Surface.TRANSLUCENT;
                    if (translucent != (pass == 1)) continue;
                    if (!toCoverage) RenderSystem.depthMask(!translucent);
                    if (!group(in, g, st, modelView, projection, frameUniforms, toCoverage)) continue;
                    GL11.glDrawElements(GL11.GL_TRIANGLES, count[g] * 6, type.asGLType, (long) start[g] * 6 * type.bytes);
                    shader.clear();
                    calls++;
                }
            }
        } finally {
            if (!toCoverage) {
                GL11.glDepthRange(0, 1);
                RenderSystem.depthMask(false);
                RenderSystem.disableDepthTest();
            }
            VertexBuffer.unbind();
        }
        if (!toCoverage) draws += calls;
        worldDraw = false;
        return calls;
    }

    private boolean worldDraw;

    // Group ranges are kept after the CPU mesh is released.
    private final Map<Asset, int[][]> ranges = new IdentityHashMap<>();

    private int[] groupStart(Asset a) { return ranges(a)[0]; }
    private int[] groupQuads(Asset a) { return ranges(a)[1]; }

    private int[][] ranges(Asset a) {
        int[][] r = ranges.get(a);
        if (r == null) {
            int groups = a.model.groups();
            int[] start = new int[groups], count = new int[groups];
            if (a.geometry != null) {
                // Recomputed from the geometry (same order as the bake): no CPU mesh needed.
                int[] groupOf = new int[a.geometry.bones().size()];
                for (int i = 0; i < groupOf.length; i++) {
                    int own = a.model.groupOf(a.geometry.bones().get(i).name());
                    int parent = a.geometry.bones().get(i).parent();
                    groupOf[i] = own != 0 || parent < 0 ? own : groupOf[parent];
                }
                for (int bi = 0; bi < groupOf.length; bi++) for (ModelGeometry.Cube c : a.geometry.bones().get(bi).cubes())
                    for (ModelGeometry.Face f : c.faces()) if (f != null) count[Math.clamp(groupOf[bi], 0, groups - 1)]++;
                for (int i = 1; i < groups; i++) start[i] = start[i - 1] + count[i - 1];
            }
            r = new int[][] {start, count};
            ranges.put(a, r);
        }
        return r;
    }

    private static Model.Surface surface(Model m, int group) {
        return group == 0 ? Model.Surface.OPAQUE : m.materials().get(group - 1).surface();
    }

    /** Binds the textures and sets the uniforms of one material group; false when its albedo is not ready yet. */
    private boolean group(Instance in, int g, SkyModel.State st, Matrix4f modelView, Matrix4f projection,
                          Consumer<ShaderInstance> frameUniforms, boolean toCoverage) {
        Model m = in.model.model();
        Model.Material mat = g == 0 ? null : m.materials().get(g - 1);
        SkyTextures.Sprite albedo = textures.sprite(m.textureOf(g), m.filterOf(g) == SkyImage.Filter.SMOOTH, 1, 1);
        if (!albedo.ready()) {
            if (albedo.status == SkyTextures.Status.PENDING) pending++;
            return false;
        }
        SkyTextures.Sprite emissive = mat == null || mat.emissive() == null ? null
            : textures.sprite(mat.emissive(), m.filterOf(g) == SkyImage.Filter.SMOOTH, 1, 1);
        boolean emissiveOn = emissive != null && emissive.ready();
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, Minecraft.getInstance().getWindow());
        shader.setSampler("Sampler0", albedo.id);
        shader.setSampler("Sampler1", emissiveOn ? emissive.id : albedo.id);
        shader.setSampler("CaBoneData", boneTexture);
        frameUniforms.accept(shader);
        SkyModel model = in.model;
        if (worldDraw) {
            // 0.17.1 near-world stage: no sky reactions (no daylight fade, darkening, veil or horizon).
            shader.safeGetUniform("CaObjA").set(0f, Math.clamp(in.opacity, 0f, 1f), st.brightness(), 0f);
            shader.safeGetUniform("CaObjB").set(2f, 0f, 0f, 0f);
        } else {
            shader.safeGetUniform("CaObjA").set(0f, Math.clamp(in.opacity, 0f, 1f), st.brightness(), model.atmosphere());
            shader.safeGetUniform("CaObjB").set(model.darkening().ordinal(), model.darkeningStrength(), model.daylight(),
                model.horizon() > 0 ? (float) Math.sin(Math.toRadians(model.horizon())) : 0);
        }
        shader.safeGetUniform("CaModelDepth").set((float) in.near, (float) in.far, (float) in.boneBase, worldDraw ? 1f : 0f);
        Model.Surface surface = surface(m, g);
        boolean lit = (mat == null || mat.lit()) && model.lighting() != SkyModel.Lighting.UNLIT;
        float opacity = mat == null ? 1 : mat.opacity();
        shader.safeGetUniform("CaModelMat").set(surface.ordinal(), lit ? 1f : 0f, emissiveOn ? 1f : 0f, opacity);
        int tint = mat == null ? 0xFFFFFFFF : mat.tint();
        shader.safeGetUniform("CaModelTint").set(BeamFrame.red(tint), BeamFrame.green(tint), BeamFrame.blue(tint), 1f);
        float e = mat == null ? 0 : mat.emission() * in.emission;
        int ec = mat == null ? 0xFFFFFFFF : mat.emissionColor();
        float[] lin = new float[3];
        dev.calamidade_awakening.api.v1.Emission.linear(ec, lin);
        boolean albedoEmits = mat != null && mat.emissive() == null && e > 0;
        shader.safeGetUniform("CaModelEmit").set(lin[0] * e, lin[1] * e, lin[2] * e, albedoEmits ? 1f : 0f);
        shader.safeGetUniform("CaModelLight").set((float) in.light[0], (float) in.light[1], (float) in.light[2], in.lightIntensity);
        int lc = in.lightColor, ac = in.ambientColor;
        shader.safeGetUniform("CaModelLightColor").set(BeamFrame.red(lc), BeamFrame.green(lc), BeamFrame.blue(lc), in.ambient);
        shader.safeGetUniform("CaModelAmbient").set(BeamFrame.red(ac), BeamFrame.green(ac), BeamFrame.blue(ac), 0f);
        shader.apply();
        RenderSystem.enableBlend();
        if (toCoverage) RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        else RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        return true;
    }

    // ------------------------------------------------------------------------------------------------ sockets

    /**
     * Camera-relative unit direction of a socket (bone pivot or locator) of the model with id {@code id} drawn this
     * frame (as geometry or as its fallback, from its last pose or the rest pose), or null.
     */
    double[] socketDirection(String id, String bone) {
        Instance in = byId.get(id);
        if (in == null || in.place == null || in.asset.geometry == null) return null;
        float[] matrices = in.posed ? in.pose.matrices : in.asset.rest;
        float[] p = ModelMath.socket(in.asset.geometry, matrices, bone);
        if (p == null) {
            note("socket:" + id + ":" + bone, "Sky model " + id + " has no bone or locator '" + bone + "' (sky socket unresolved)");
            return null;
        }
        float[] w = ModelMath.transform(in.place, p[0], p[1], p[2]);
        double len = Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]);
        return len < 1e-9 ? null : new double[] {w[0] / len, w[1] / len, w[2] / len};
    }

    /**
     * Azimuth and elevation of a socket in the model's own object frame (for {@link SkyAnchor#socket} followers), from
     * its last pose or rest pose and its sampled state; null when the asset is not ready or the bone is missing.
     */
    double[] localSocket(SkyModel model, Sampled s, long key, String bone, boolean motion, double seconds) {
        Asset a = assets.get(model.model());
        if (a == null || a.geometry == null) return null;
        Instance in = instances.get(new InstanceKey(key, model));
        float[] matrices = in != null && in.posed ? in.pose.matrices : a.rest;
        float[] p = ModelMath.socket(a.geometry, matrices, bone);
        if (p == null) return null;
        SkyModel.State st = s.now();
        double yaw = st.yaw() + (model.spin() == 0 || !motion ? 0 : (model.spin() * seconds) % 360.0);
        float[] place = ModelMath.skyPlacement(dev.calamidade_awakening.api.SkyMotionMath.IDENTITY, st.azimuth(), st.elevation(),
            st.size(), facing(model.facing()), yaw, st.pitch(), st.roll(), null, a.center, a.radius, SkyObjectsFrame.RADIUS);
        float[] w = ModelMath.transform(place, p[0], p[1], p[2]);
        return ModelMath.angles(w[0], w[1], w[2]);
    }

    /**
     * 0.17.1: offset of a socket (bone pivot or locator) of a cinematic model object from its bounds center, in scene
     * units of an object of diameter {@code size} (before the object's rotation), from its last pose or the rest pose;
     * null when the asset is not ready or the socket is missing (reported once).
     */
    double[] cinematicSocket(SkyModel look, long key, String bone, double size) {
        Asset a = asset(look.model());
        if (!a.ready() || a.geometry == null) return null;
        Instance in = instances.get(new InstanceKey(key, look));
        float[] matrices = in != null && in.posed && in.pose != null ? in.pose.matrices : a.rest;
        float[] p = ModelMath.socket(a.geometry, matrices, bone);
        if (p == null) {
            note("csocket:" + look.model() + ":" + bone, "Cinematic model " + look.model().geometry() + " has no bone or locator '" + bone
                + "' (the child hangs from its center)");
            return null;
        }
        double k = size / (2.0 * a.radius);
        return new double[] {(p[0] - a.center[0]) * k, (p[1] - a.center[1]) * k, (p[2] - a.center[2]) * k};
    }

    // ------------------------------------------------------------------------------------------------ housekeeping

    private void sweep() {
        assets.entrySet().removeIf(e -> {
            Asset a = e.getValue();
            if (a.status == Status.PENDING || frame - a.lastUsed < KEEP_FRAMES) return false;
            release(a);
            return true;
        });
        instances.values().removeIf(i -> frame - i.lastUsed >= INSTANCE_FRAMES);
    }

    private void release(Asset a) {
        if (a.buffer != null) a.buffer.close();
        a.buffer = null;
        ranges.remove(a);
    }

    /** Releases every asset and instance (resource reload, leaving the world); jobs of an older generation restart. */
    void clear() {
        boneData.release();
        boneTexture = 0;
        for (Asset a : assets.values()) release(a);
        assets.clear();
        instances.clear();
        planned.clear();
        byId.clear();
        ranges.clear();
        reported.clear();
        generation++;
        failures = 0;
        lastProblem = "";
    }

    private void problem(String key, String message) {
        lastProblem = message;
        if (reported.add(key)) LOGGER.warn(message);
    }

    private void note(String key, String message) {
        if (reported.add(key)) LOGGER.info(message);
    }

    // ------------------------------------------------------------------------------------------------ diagnostics

    /**
     * Counters of the last planned frame: {full, reduced, fallback, hidden, culled, pending, demoted, quads drawn,
     * bones evaluated, draw calls, assets resident, assets failed, uploads this frame}.
     */
    int[] counters() {
        int resident = 0;
        for (Asset a : assets.values()) if (a.ready()) resident++;
        return new int[] {full, reduced, fallback, hidden, culled, pending, demoted, quadsDrawn, bonesEvaluated, draws, resident, failures, uploadsFrame};
    }

    /** GPU memory of the resident model meshes, bytes. */
    long meshBytes() {
        long b = 0;
        for (Asset a : assets.values()) if (a.ready()) b += a.bytes;
        return b;
    }

    /** Meshes uploaded since start. */
    long uploadsTotal() { return uploadsTotal; }

    /** Last problem, empty when none. */
    String lastProblem() { return lastProblem; }

    /** Status of a model's asset by geometry resource (tests), or null. */
    Status status(String geometry) {
        for (Asset a : assets.values()) if (a.model.geometry().equals(geometry)) return a.status;
        return null;
    }
}
