package dev.calamidade_awakening.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import dev.calamidade_awakening.api.Basis;
import dev.calamidade_awakening.api.EmissionMath;
import dev.calamidade_awakening.api.EmissionRows;
import dev.calamidade_awakening.api.ParticleBudget;
import dev.calamidade_awakening.api.PrimitiveMesher;
import dev.calamidade_awakening.api.QualityProfile;
import dev.calamidade_awakening.api.TrailBudget;
import dev.calamidade_awakening.api.TrailHistory;
import dev.calamidade_awakening.api.TrailMesher;
import dev.calamidade_awakening.api.VisualKind;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Primitive;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Trail;
import dev.calamidade_awakening.config.ClientConfig;
import dev.calamidade_awakening.net.StageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Native trails of the frame (0.16.0, Combat VFX phase 1). Own lane: every resident instance with trails is sampled
 * every frame (drawn or not, so an instance over the effect cap or off screen keeps a correct history), its history
 * is culled by the bounds of the whole trail (not the anchor), the {@link TrailBudget} simplifies before it removes,
 * and every kept trail goes into one persistent dynamic vertex buffer, uploaded once and drawn with one call per run
 * of trails sharing texture, blend and depth state. Nothing is built, uploaded or bound while no trail is resident.
 *
 * <p>Life cycle: a natural end or a release lets the history fade out over its lifetime (emission stops); a cut
 * ({@code end_effect}, live-list reconciliation) clears it unless the trail asks for {@link Trail.StopMode#FADE};
 * a level change, logout or the trails option clears everything; a resource reload releases the buffer and the
 * texture cache. History is world space, sampled after the entities are rendered, so rig sockets use this frame's
 * captured pose.
 */
final class TrailFrame {
    /**
     * Position 12, UV 8, color 4, normal 3 + 1 padding, UV2 4 (0.16.1: emission row and trail age) =
     * {@link TrailBudget#VERTEX_BYTES}.
     */
    static final VertexFormat FORMAT = VertexFormat.builder().add("Position", VertexFormatElement.POSITION)
        .add("UV0", VertexFormatElement.UV0).add("Color", VertexFormatElement.COLOR)
        .add("Normal", VertexFormatElement.NORMAL).padding(1).add("UV2", VertexFormatElement.UV2).build();
    static final String DEFAULT_TEXTURE = "calamidade_awakening:textures/trail/soft.png";
    /** 0.16.4: texture of primitives without one (plain white). */
    static final String WHITE_TEXTURE = "calamidade_awakening:textures/trail/white.png";
    /** Most motion-function sub-steps per frame (exact procedural motion at low frame rates). */
    static final int MAX_SUBSTEPS = 8;
    /** Ended instances whose histories still fade (orphans) are bounded. */
    static final int MAX_ORPHANS = 128;

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    /** -Dcalamidade.trails.debug=true: logs culled trails with their bounds (diagnostics). */
    private static final boolean DEBUG = Boolean.getBoolean("calamidade.trails.debug");
    private int debugFrames;
    private final StageScene scene;
    private final TrailMesher mesher = new TrailMesher();
    private final TrailBudget budget = new TrailBudget();
    private final TrailTextures textures = new TrailTextures();
    private final Map<Long, Instance> live = new HashMap<>();
    private ShaderInstance shader;
    private ByteBufferBuilder bytes;
    private VertexBuffer buffer;
    private long bufferBytes;
    private ClientLevel level;
    private boolean disabled;
    private final double[] tmp = new double[3], box = new double[6];
    private final List<Drawable> drawables = new ArrayList<>();
    private final List<TrailBudget.Request> requests = new ArrayList<>();
    private final TrailMesher.Style style = new TrailMesher.Style();
    /** 0.16.1: emission rows of the frame and the shared selective bloom. */
    private final TrailEmission emission = new TrailEmission();
    private final EmissionGlow glow = new EmissionGlow();
    private final boolean[] runBloom = new boolean[TrailBudget.MAX_DRAWS + ParticleBudget.MAX_DRAWS];
    private int emissionTexture;
    private String profile = "BALANCED";

    /** F7 counters of the last frame. */
    final Stats stats = new Stats();

    static final class Stats {
        int resident, rendered, culled, simplified, rejected, ended, samples, segments, vertices, draws, textures,
            orphans, uploads, cut, cleared;
        /** 0.16.1: emissive trails drawn, of them blooming, glow draw calls, composites (0 or 1). */
        int emissive, blooming, glowDraws, composites;
        /** 0.16.4: primitives resident (resolved), drawn, culled, rejected by the cap, and their quads. */
        int primitives, primitivesDrawn, primitivesCulled, primitivesRejected, primitiveQuads;
        long glowBytes;
        long bufferBytes;
        double prepareMs;
        String limits = "";
        int endedTotal, rejectedTotal, uploadsTotal;
    }

    /** One trail of one instance. */
    private static final class Emitter {
        final Trail trail;
        final int index;
        final TrailHistory history;
        final double[] xs, ys, zs, ages;
        int pathCount;
        boolean emitting;
        double lastTime = Double.NaN, lastLocal, lastBaseX, lastBaseY, lastBaseZ;
        Trail.State state;
        /** 0.16.1: animated emission values of the frame (null without an emission). */
        Emission.State emission;
        Emitter(Trail trail, int index) {
            this.trail = trail;
            this.index = index;
            history = trail.history() ? new TrailHistory(trail.maxSamples()) : null;
            int n = trail.history() ? 0 : trail.segments() + 1;
            xs = new double[n]; ys = new double[n]; zs = new double[n]; ages = new double[n];
        }
        boolean empty() { return history != null ? history.empty() : pathCount < 2; }
    }

    /** The trails of one instance; {@code ended} once the instance left the scene (histories fade). */
    private static final class Instance {
        final long order;
        final VisualKind kind;
        final Emitter[] emitters;
        boolean ended;
        double range;
        Basis basis;
        /** Anchor entity id (−1 without one), last center and timeline age seen (classifying an end_effect). */
        int entityId = -1;
        Vec3 lastCenter;
        double lastLocal;
        /** An end_effect arrived: classified on the next frame (the entity removal may arrive after it). */
        boolean pendingEnd;
        /** The (sustained) instance was released. */
        boolean released;
        /** 0.16.4: real age in seconds, seed and timeline sampler of the last sample (emission rows, materials). */
        double seconds;
        float seed;
        Timeline.Sampler sampler;
        Instance(long order, VisualKind kind) {
            this.order = order;
            this.kind = kind;
            var list = kind.trails();
            emitters = new Emitter[list.size()];
            for (int i = 0; i < emitters.length; i++) emitters[i] = new Emitter(list.get(i), i);
            range = kind.range;
        }
    }

    /** A trail competing for this frame. */
    private record Drawable(Instance instance, Emitter emitter, double distance, int key) {}

    /** 0.16.8: native particles, a sub-lane drawn in this lane's batch after the trails and primitives. */
    final ParticleFrame particles;
    private org.joml.Vector3f camLeft = new org.joml.Vector3f(1, 0, 0), camUp = new org.joml.Vector3f(0, 1, 0),
        camLook = new org.joml.Vector3f(0, 0, 1);
    /** Quads written so far in this frame's build (particle runs continue from it). */
    private int laneQuads;
    private int particleRuns;
    private boolean particleRunOpened;
    private ParticleBudget.Limits particleLimits = ParticleBudget.of("BALANCED");

    TrailFrame(StageScene scene) {
        this.scene = scene;
        particles = new ParticleFrame(scene);
    }

    void shader(ShaderInstance value) { shader = value; }

    /** 0.16.1: composite shader of the shared selective bloom. */
    void glowShader(ShaderInstance value) { glow.shader(value); }

    /** 0.16.1: downsample shader of the shared selective bloom. */
    void glowDownShader(ShaderInstance value) { glow.downShader(value); }

    /** Clears every trail at once (level change, logout, option off). */
    void clear() {
        live.clear();
        budget.reset();
        particles.clear();
    }

    /** Releases GPU buffers and the texture cache (resource reload, logout); trails keep their history. */
    void release() {
        if (buffer != null) buffer.close();
        buffer = null;
        if (bytes != null) bytes.close();
        bytes = null;
        bufferBytes = 0;
        textures.clear();
        // 0.16.8: particles are cleared with the lane's resources (resource reload, logout).
        particles.clear();
        emission.release();
        glow.release();
        emissionTexture = 0;
    }

    /**
     * An {@code end_effect} (or a reconciliation drop) for an instance. The server sends it for explicit stops, but
     * also when the instance ends naturally, when its anchor entity is removed (a projectile hits) and when the player
     * leaves its range; only an explicit cut may clear. Without a new packet the client classifies it: a natural end
     * (the timeline reached its end) fades at once; otherwise the decision waits one frame, so the entity removal
     * that travels with it can arrive, and an anchor gone or a player out of range also fades. What remains is a cut,
     * which follows each trail's {@link Trail.StopMode}.
     */
    void stopped(long order) {
        particles.stopped(order);
        Instance inst = live.get(order);
        if (inst == null) return;
        // Natural end: the timeline reached its last ticks, and a sustained instance was released (its loop never ends).
        if ((!inst.kind.sustained() || inst.released) && inst.lastLocal >= inst.kind.duration - 3) { end(inst); return; }
        inst.pendingEnd = true;
    }

    /** Natural end, anchor loss or range exit: emission stops, histories fade. */
    private void end(Instance inst) {
        inst.pendingEnd = false;
        if (!inst.ended) { inst.ended = true; stats.ended++; stats.endedTotal++; }
        for (Emitter e : inst.emitters) {
            if (e.history != null) { e.history.interrupt(); e.emitting = false; }
            else e.pathCount = 0;
        }
    }

    /** Classifies pending ends (see {@link #stopped}). */
    private void classify(ClientLevel current, Vec3 cam) {
        for (Iterator<Instance> it = live.values().iterator(); it.hasNext(); ) {
            Instance inst = it.next();
            if (!inst.pendingEnd) continue;
            var entity = inst.entityId < 0 ? null : current.getEntity(inst.entityId);
            boolean anchorGone = inst.entityId >= 0 && (entity == null || entity.isRemoved() || !entity.isAlive());
            boolean outOfRange = inst.lastCenter != null && cam != null && inst.lastCenter.distanceTo(cam) > inst.range - 2;
            if (anchorGone || outOfRange) { end(inst); continue; }
            if (cut(inst)) it.remove();
        }
    }

    /** An explicit cut: CLEAR trails go at once, FADE ones decay. Returns true when nothing is left. */
    private boolean cut(Instance inst) {
        inst.pendingEnd = false;
        boolean keep = false;
        for (Emitter e : inst.emitters) {
            if (e.trail.stopMode() == Trail.StopMode.FADE && e.history != null) {
                e.history.interrupt();
                keep = true;
            } else if (e.history != null) e.history.clear();
            else e.pathCount = 0;
        }
        stats.cleared++;
        if (keep) inst.ended = true;
        return !keep;
    }

    /** Resident trails (instances with at least one non-empty emitter); tests and F7. */
    int resident() { return live.size(); }

    /** Samples, culls, budgets, builds and draws the trails of this frame. */
    private double now;
    private String lastProfile = "";

    void render(RenderLevelStageEvent event, float partial, dev.calamidade_awakening.api.FrameLimits frameLimits) {
        long started = System.nanoTime();
        Minecraft mc = Minecraft.getInstance();
        ClientLevel current = mc.level;
        resetStats();
        if (current != level) {
            level = current;
            clear();
        }
        if (!ClientConfig.trails()) {
            if (!disabled) { clear(); disabled = true; }
            return;
        }
        disabled = false;
        if (current == null) return;
        now = current.getGameTime() + partial;
        classify(current, event.getCamera().getPosition());
        update(current, partial);
        var limits = limits(frameLimits);
        profile = limits.name();
        Vec3 cam = event.getCamera().getPosition();
        primitives(event, cam, partial);
        // 0.16.8: particles spawn, simulate, cull and allocate under their own budget.
        camLeft = event.getCamera().getLeftVector();
        camUp = event.getCamera().getUpVector();
        camLook = event.getCamera().getLookVector();
        Matrix4f proj = event.getProjectionMatrix();
        var window = mc.getWindow();
        double aspect = window.getHeight() > 0 ? window.getWidth() / (double) window.getHeight() : 16 / 9.0;
        particleLimits = ParticleBudget.of(limits.name());
        boolean particlesVisible = particles.update(current, now, partial, cam, event.getFrustum(), Math.abs(proj.m11()), aspect, limits.name());
        if (live.isEmpty() && prims.isEmpty() && !particlesVisible) {
            stats.prepareMs = 0;
            glow.idleFrame();
            return;
        }
        collect(event.getFrustum(), cam);
        // A profile change is deliberate: levels and the CPU governor start again from that profile.
        if (!limits.name().equals(lastProfile)) { budget.reset(); lastProfile = limits.name(); }
        stats.limits = limits.name() + " " + limits.trails() + "/" + limits.segments() + "/" + limits.draws();
        int drawn = build(cam, limits);
        stats.prepareMs = (System.nanoTime() - started) / 1e6;
        budget.measured(stats.prepareMs, limits);
        if (drawn > 0) draw(event);
        else glow.idleFrame();
    }

    private void resetStats() {
        var s = stats;
        s.resident = s.rendered = s.culled = s.simplified = s.rejected = s.ended = s.samples = s.segments = s.vertices
            = s.draws = s.textures = s.orphans = s.uploads = 0;
        s.emissive = s.blooming = s.glowDraws = s.composites = 0;
        s.primitives = s.primitivesDrawn = s.primitivesCulled = s.primitivesRejected = s.primitiveQuads = 0;
    }

    /** Trail limits of the profile in use, scaled by the client option. */
    static TrailBudget.Limits limits(dev.calamidade_awakening.api.FrameLimits limits) {
        if (limits.test()) return TrailBudget.Limits.unlimited();
        QualityProfile profile = QualityProfile.BALANCED;
        for (var p : QualityProfile.values()) if (p.name().equals(limits.name())) profile = p;
        return TrailBudget.Limits.of(profile).scaled(ClientConfig.trailDetail());
    }

    /** Samples every resident instance with trails; ended instances only decay. */
    private void update(ClientLevel current, float partial) {
        double now = current.getGameTime() + partial;
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (StageEvent event : scene.events()) {
            VisualKind kind = VisualKind.byId(event.visual());
            if (kind == null || kind.trails().isEmpty()) continue;
            seen.add(event.order());
            Instance inst = live.computeIfAbsent(event.order(), o -> new Instance(o, kind));
            if (inst.pendingEnd) continue;
            inst.ended = false;
            sample(inst, event, now, partial);
        }
        int orphans = 0;
        for (Iterator<Instance> it = live.values().iterator(); it.hasNext(); ) {
            Instance inst = it.next();
            if (!seen.contains(inst.order)) {
                if (!inst.ended) { inst.ended = true; stats.ended++; stats.endedTotal++; }
                boolean any = false;
                for (Emitter e : inst.emitters) {
                    if (e.history == null) { e.pathCount = 0; continue; }
                    if (e.emitting) { e.history.interrupt(); e.emitting = false; }
                    e.history.expire(now, e.trail.lifetime());
                    if (!e.history.empty()) any = true;
                }
                if (!any) { it.remove(); continue; }
                orphans++;
            }
            for (Emitter e : inst.emitters) if (e.history != null) stats.samples += e.history.count();
        }
        // Orphans are bounded: the oldest ended instances go first.
        if (orphans > MAX_ORPHANS) {
            int drop = orphans - MAX_ORPHANS;
            for (Iterator<Instance> it = live.values().iterator(); it.hasNext() && drop > 0; ) {
                if (it.next().ended) { it.remove(); drop--; }
            }
        }
        stats.orphans = Math.min(orphans, MAX_ORPHANS);
        stats.resident = live.size();
    }

    private void sample(Instance inst, StageEvent event, double now, float partial) {
        double realAge = now - event.tick();
        double local = scene.localAge(event, realAge);
        Timeline.Sampler sampler = inst.kind.clock().at(local);
        Vec3 center = scene.origin(event, partial);
        Basis basis = scene.basis(event, partial);
        inst.basis = basis;
        inst.entityId = event.entityId();
        inst.lastLocal = local;
        inst.released = scene.released(event.order());
        inst.seconds = realAge / 20.0;
        inst.seed = (event.seed() & 0xFFFFL) / 65535f;
        inst.sampler = sampler;
        if (center != null) inst.lastCenter = center;
        for (Emitter e : inst.emitters) {
            Trail tr = e.trail;
            Trail.State st = tr.sample(sampler);
            e.state = st;
            e.emission = tr.emission() == null ? null : tr.emission().sample(sampler);
            // clearAt: the local age crossed the marker since the last frame.
            if (tr.clearMarker() != null && !Double.isNaN(e.lastTime)) {
                int tick = inst.kind.timeline().tick(tr.clearMarker());
                if (e.lastLocal < tick && local >= tick) {
                    if (e.history != null) e.history.clear();
                    stats.cut++;
                }
            }
            if (e.history == null) {
                path(e, event, center, basis, sampler, st, partial);
                e.lastTime = now; e.lastLocal = local;
                continue;
            }
            boolean emit = st.emit() && center != null;
            if (!emit) {
                if (e.emitting) e.history.interrupt();
                e.emitting = false;
            } else if (tr.kind() == Trail.Kind.SWEEP) {
                Vec3 a = scene.point(event, center, basis, tr.head(), partial);
                Vec3 b = scene.point(event, center, basis, tr.tip(), partial);
                if (a == null || b == null) { e.history.interrupt(); e.emitting = false; }
                else {
                    sweep(e, a, b, basis, now, local, inst.kind, rules(tr, basis));
                    e.emitting = true;
                }
            } else {
                Vec3 base = scene.point(event, center, basis, tr.head(), partial);
                if (base == null) { e.history.interrupt(); e.emitting = false; }
                else {
                    base = base.add(StageScene.turn(basis, st.offsetX(), st.offsetY(), st.offsetZ()));
                    motion(e, base, basis, now, local, inst.kind, rules(tr, basis));
                    e.emitting = true;
                }
            }
            e.history.expire(now, tr.lifetime());
            e.lastTime = now; e.lastLocal = local;
        }
    }

    /** Motion head: with a motion function, exact sub-steps between the last frame and now. */
    private void motion(Emitter e, Vec3 base, Basis basis, double now, double local, VisualKind kind, TrailHistory.Rules rules) {
        Trail.Motion fn = e.trail.motionFunction();
        if (fn == null) {
            e.history.offer(now, base.x, base.y, base.z, 0, 0, 0, rules);
            return;
        }
        int steps = 1;
        boolean continuous = e.emitting && !Double.isNaN(e.lastTime) && now > e.lastTime && local >= e.lastLocal;
        if (continuous) steps = (int) Math.clamp(Math.ceil((now - e.lastTime) / .25), 1, MAX_SUBSTEPS);
        for (int k = 1; k <= steps; k++) {
            double f = k / (double) steps;
            double t = continuous ? e.lastTime + (now - e.lastTime) * f : now;
            double l = continuous ? e.lastLocal + (local - e.lastLocal) * f : local;
            double bx = continuous ? e.lastBaseX + (base.x - e.lastBaseX) * f : base.x;
            double by = continuous ? e.lastBaseY + (base.y - e.lastBaseY) * f : base.y;
            double bz = continuous ? e.lastBaseZ + (base.z - e.lastBaseZ) * f : base.z;
            tmp[0] = tmp[1] = tmp[2] = 0;
            fn.offset(kind.clock().at(l), tmp);
            Vec3 o = StageScene.turn(basis, tmp[0], tmp[1], tmp[2]);
            e.history.offer(t, bx + o.x, by + o.y, bz + o.z, 0, 0, 0, rules);
        }
        e.lastBaseX = base.x; e.lastBaseY = base.y; e.lastBaseZ = base.z;
    }

    /** Sweep: the two points, plus procedural base and tip offsets at exact sub-steps when the trail has them. */
    private void sweep(Emitter e, Vec3 a, Vec3 b, Basis basis, double now, double local, VisualKind kind, TrailHistory.Rules rules) {
        Trail.Motion fa = e.trail.motionFunction(), fb = e.trail.tipMotionFunction();
        if (fa == null && fb == null) {
            e.history.offer(now, a.x, a.y, a.z, b.x, b.y, b.z, rules);
            return;
        }
        int steps = 1;
        boolean continuous = e.emitting && !Double.isNaN(e.lastTime) && now > e.lastTime && local >= e.lastLocal;
        if (continuous) steps = (int) Math.clamp(Math.ceil((now - e.lastTime) / .25), 1, MAX_SUBSTEPS);
        for (int k = 1; k <= steps; k++) {
            double f = k / (double) steps;
            double t = continuous ? e.lastTime + (now - e.lastTime) * f : now;
            double l = continuous ? e.lastLocal + (local - e.lastLocal) * f : local;
            var sampler = kind.clock().at(l);
            double ax = a.x, ay = a.y, az = a.z, bx = b.x, by = b.y, bz = b.z;
            if (fa != null) {
                tmp[0] = tmp[1] = tmp[2] = 0;
                fa.offset(sampler, tmp);
                Vec3 o = StageScene.turn(basis, tmp[0], tmp[1], tmp[2]);
                ax += o.x; ay += o.y; az += o.z;
            }
            if (fb != null) {
                tmp[0] = tmp[1] = tmp[2] = 0;
                fb.offset(sampler, tmp);
                Vec3 o = StageScene.turn(basis, tmp[0], tmp[1], tmp[2]);
                bx += o.x; by += o.y; bz += o.z;
            }
            e.history.offer(t, ax, ay, az, bx, by, bz, rules);
        }
    }

    /** Procedural ribbon: evaluates the visible span of the path into world points, tail first. */
    private void path(Emitter e, StageEvent event, Vec3 center, Basis basis, Timeline.Sampler sampler, Trail.State st, float partial) {
        e.pathCount = 0;
        Trail tr = e.trail;
        if (center == null || !st.visible()) return;
        double head = st.head(), length = st.length();
        if (length <= 1e-4) return;
        double s0 = Math.max(0, head - length), s1 = Math.min(1, head);
        if (s1 - s0 <= 1e-4) return;
        int segs = Math.max(2, (int) Math.ceil(tr.segments() * (s1 - s0)));
        Vec3 origin;
        double[] cx = null, cy = null, cz = null;
        if (tr.path() != null) {
            origin = scene.point(event, center, basis, tr.head(), partial);
            if (origin == null) return;
        } else {
            int m = tr.pointCount();
            cx = new double[m]; cy = new double[m]; cz = new double[m];
            for (int i = 0; i < m; i++) {
                Vec3 p = scene.point(event, center, basis, tr.point(i), partial);
                if (p == null) return;
                cx[i] = p.x; cy[i] = p.y; cz[i] = p.z;
            }
            origin = Vec3.ZERO;
        }
        for (int i = 0; i <= segs; i++) {
            double s = s0 + (s1 - s0) * i / segs;
            if (tr.path() != null) {
                tmp[0] = tmp[1] = tmp[2] = 0;
                tr.path().point(s, sampler, tmp);
                Vec3 w = StageScene.turn(basis, tmp[0], tmp[1], tmp[2]);
                e.xs[i] = origin.x + w.x; e.ys[i] = origin.y + w.y; e.zs[i] = origin.z + w.z;
            } else {
                TrailMesher.curvePoint(cx, cy, cz, cx.length, s, tmp);
                e.xs[i] = tmp[0]; e.ys[i] = tmp[1]; e.zs[i] = tmp[2];
            }
            e.ages[i] = Math.clamp((head - s) / length, 0, 1);
        }
        e.pathCount = segs + 1;
    }

    private static TrailHistory.Rules rules(Trail t, Basis basis) {
        boolean sweep = t.kind() == Trail.Kind.SWEEP;
        Vec3 axis = StageScene.turn(basis, t.axisX(), t.axisY(), t.axisZ());
        return new TrailHistory.Rules(t.minDistance(), t.interval(), Math.toRadians(t.adaptiveAngle()), t.breakDistance(),
            t.breakSpeed(), sweep, !sweep && t.facing() == Trail.Facing.TRANSPORT, axis.x, axis.y, axis.z);
    }

    /** Culls every non-empty trail by its full bounds and range; fills the budget requests. */
    private void collect(Frustum frustum, Vec3 cam) {
        drawables.clear();
        requests.clear();
        int key = 0;
        for (Instance inst : live.values()) {
            for (Emitter e : inst.emitters) {
                if (e.empty() || e.state == null || !e.state.visible()) continue;
                int points;
                if (e.history != null) {
                    e.history.bounds(e.trail.kind() == Trail.Kind.SWEEP, box);
                    points = e.history.count();
                } else {
                    box[0] = box[1] = box[2] = Double.POSITIVE_INFINITY;
                    box[3] = box[4] = box[5] = Double.NEGATIVE_INFINITY;
                    for (int i = 0; i < e.pathCount; i++) {
                        box[0] = Math.min(box[0], e.xs[i]); box[1] = Math.min(box[1], e.ys[i]); box[2] = Math.min(box[2], e.zs[i]);
                        box[3] = Math.max(box[3], e.xs[i]); box[4] = Math.max(box[4], e.ys[i]); box[5] = Math.max(box[5], e.zs[i]);
                    }
                    points = e.pathCount;
                }
                double pad = e.trail.kind() == Trail.Kind.SWEEP ? .25
                    : e.trail.width() * Math.max(1, e.trail.widthCurve().max()) * Math.max(1, e.state.width()) * .5 + .1;
                if (e.emission != null && e.emission.haloSpread() > 0) {
                    // 0.16.1: the outer halo widens the drawn ribbon; bounds and culling include it.
                    double spread = Math.min(e.emission.haloSpread(), EmissionMath.maxSpread(profile));
                    if (e.trail.kind() == Trail.Kind.SWEEP) {
                        double span = e.history.maxSpan() * Math.max(1, e.trail.widthCurve().max()) * Math.max(1, e.state.width());
                        pad += span * spread; // past the tip only
                    } else pad = (pad - .1) * (1 + spread) + .1;
                }
                AABB bounds = new AABB(box[0] - pad, box[1] - pad, box[2] - pad, box[3] + pad, box[4] + pad, box[5] + pad);
                double dx = Math.max(0, Math.max(bounds.minX - cam.x, cam.x - bounds.maxX));
                double dy = Math.max(0, Math.max(bounds.minY - cam.y, cam.y - bounds.maxY));
                double dz = Math.max(0, Math.max(bounds.minZ - cam.z, cam.z - bounds.maxZ));
                double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (distance > inst.range || (frustum != null && !frustum.isVisible(bounds))) {
                    stats.culled++;
                    if (DEBUG && (debugFrames++ & 63) == 0)
                        LOGGER.info("trail culled: order {} trail {} bounds {} camera {} distance {}", inst.order, e.index, bounds, cam, distance);
                    continue;
                }
                int sub = e.history != null ? e.trail.smoothing() : 0;
                int estimate = Math.max(1, (int) Math.ceil((points - 1) * (1 + sub * .35)));
                // 0.16.5: cross-section ribbons and strands multiply the geometry (bounded by the allowance below).
                estimate *= 1 + extras(e.trail, profile);
                int priority = TrailBudget.priority(e.trail.priority().ordinal(), inst.kind.hero());
                drawables.add(new Drawable(inst, e, distance, key));
                requests.add(new TrailBudget.Request(inst.order * 8 + e.index, priority, distance, estimate));
                key++;
            }
        }
    }

    // Draw runs of this frame.
    private int runs;
    private static final int RUNS = TrailBudget.MAX_DRAWS + ParticleBudget.MAX_DRAWS;
    private final int[] runFirst = new int[RUNS], runQuads = new int[RUNS];
    private final Trail.Blend[] runBlend = new Trail.Blend[RUNS];
    private final boolean[] runDepth = new boolean[RUNS], runPixel = new boolean[RUNS];
    private final int[] runTexture = new int[RUNS];
    private final net.minecraft.client.renderer.texture.AbstractTexture[] runTex =
        new net.minecraft.client.renderer.texture.AbstractTexture[RUNS];

    /** Budget, ordering, geometry and upload. Returns the trails and primitives drawn. */
    private int build(Vec3 cam, TrailBudget.Limits limits) {
        runs = 0;
        boolean anyParticles = particles.stats.visibleEmitters > 0;
        if ((drawables.isEmpty() && prims.isEmpty() && !anyParticles) || shader == null) return 0;
        record Item(Drawable d, Prim p, int level, String texture, int order, boolean through, Trail.Blend gl,
                    boolean pixel, double distance, int priority, int cost) {}
        List<Item> items = new ArrayList<>();
        if (!drawables.isEmpty()) {
            var plan = budget.allocate(requests, limits);
            stats.simplified = plan.simplified();
            stats.rejected = plan.rejected();
            stats.rejectedTotal += plan.rejected();
            for (int i = 0; i < drawables.size(); i++) {
                if (plan.levels()[i] < 0) continue;
                Drawable d = drawables.get(i);
                Trail t = d.emitter().trail;
                String tex = t.texture() == null ? DEFAULT_TEXTURE : t.texture();
                Trail.Blend gl = glBlend(t);
                var rq = requests.get(i);
                items.add(new Item(d, null, plan.levels()[i], tex, gl == Trail.Blend.ADDITIVE ? 1 : 0, t.throughWalls(), gl,
                    t.pixelated(), d.distance(), rq.priority(),
                    (int) Math.ceil(rq.segments() * TrailBudget.factor(plan.levels()[i]))));
            }
        }
        // 0.16.4: primitives, already culled and capped by priority; they always compose like emissive trails.
        for (Prim pr : prims) {
            Primitive pm = pr.primitive();
            String tex = pm.texture() == null ? WHITE_TEXTURE : pm.texture();
            items.add(new Item(null, pr, 0, tex, 0, pm.overlay(), Trail.Blend.PREMULTIPLIED, pm.pixelated(), pr.distance(),
                pr.priority(), PrimitiveMesher.quads(pm, pr.state(), limits.name())));
        }
        // 0.16.4 (integration fix): trails and primitives share the lane's segment budget. Admit them by priority (HERO
        // first), then nearest, BEFORE the state ordering below: otherwise primitives, sorted with the covering states,
        // would spend the segments the trail plan reserved for HERO additive trails.
        if (!prims.isEmpty()) {
            List<Item> byPriority = new ArrayList<>(items);
            byPriority.sort(java.util.Comparator.comparingInt(Item::priority).reversed().thenComparingDouble(Item::distance));
            java.util.Set<Item> out = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            int left = limits.segments();
            for (Item it : byPriority) {
                if (it.cost() <= left) { left -= it.cost(); continue; }
                out.add(it);
                if (it.p() != null) stats.primitivesRejected++; else { stats.rejected++; stats.rejectedTotal++; }
            }
            if (!out.isEmpty()) items.removeIf(out::contains);
        }
        // Covering blends first, then additive; grouped by state to share draw calls; far to near inside a group.
        items.sort(java.util.Comparator.<Item>comparingInt(Item::order)
            .thenComparing(Item::through)
            .thenComparing(Item::gl)
            .thenComparing(Item::texture)
            .thenComparing(Item::pixel)
            .thenComparing(java.util.Comparator.comparingDouble(Item::distance).reversed()));
        // Draw-call cap: trails of states beyond it are rejected (counted), lowest groups last.
        if (bytes == null) bytes = new ByteBufferBuilder(Math.max(64 * 1024, (int) Math.min(limits.bufferBytes(), 8L << 20)));
        BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, FORMAT);
        Sink sink = new Sink(builder);
        int remaining = limits.segments();
        int quads = 0, drawn = 0;
        emission.begin();
        int bloomLevels = glow.ready() ? EmissionMath.bloomLevels(limits.name()) : 0;
        java.util.Set<String> used = new java.util.HashSet<>();
        for (Item it : items) {
            Trail.Blend gl = it.gl();
            boolean depth = !it.through();
            boolean newRun = runs == 0 || runBlend[runs - 1] != gl || runDepth[runs - 1] != depth
                || runPixel[runs - 1] != it.pixel() || !it.texture().equals(textures.name(runTexture[runs - 1]));
            if (newRun && runs >= limits.draws()) {
                if (it.p() != null) stats.primitivesRejected++; else { stats.rejected++; stats.rejectedTotal++; }
                continue;
            }
            if (remaining <= 0) {
                if (it.p() != null) stats.primitivesRejected++; else { stats.rejected++; stats.rejectedTotal++; }
                continue;
            }
            float bloom = 0;
            int segs;
            if (it.p() != null) {
                // 0.16.4: one primitive: its own row (always), its quads, the shared run bookkeeping below.
                Prim pr = it.p();
                int row = emission.reserve();
                if (row <= 0) { stats.primitivesRejected++; continue; }
                Emission pe = pr.primitive().emission() != null ? pr.primitive().emission() : NO_EMISSION;
                float spread = pr.primitive().profile() == Primitive.Profile.FLAT ? 0
                    : Math.min(pr.emission().haloSpread(), EmissionMath.maxSpread(limits.name()));
                sink.row = row;
                segs = primMesher.mesh(pr.primitive(), pr.state(), pr.frame(), spread, limits.name(), remaining, sink);
                if (segs <= 0) continue;
                bloom = bloomLevels > 0 ? pr.emission().bloom() : 0;
                int frames = pr.primitive().frames();
                float v0 = 0, v1 = 1;
                if (frames > 1) {
                    int f = Math.floorMod((int) Math.floor(pr.state().frame()), frames);
                    v0 = f / (float) frames; v1 = (f + 1) / (float) frames;
                }
                emission.write(pr.primitive(), pr.state(), pe, pr.emission(), spread, bloom, v0, v1,
                    new EmissionRows.Context(primMesher.mode, primMesher.inner, primMesher.band, 0, primMesher.arc,
                        pr.state().uOffset(), pr.seconds(), pr.seed(), limits.name(), pr.sampler()));
                stats.primitivesDrawn++;
                stats.primitiveQuads += segs;
                if (bloom > 0) stats.blooming++;
                if (newRun) startRun(quads, gl, depth, it.pixel(), it.texture());
                runQuads[runs - 1] += segs;
                if (bloom > 0) runBloom[runs - 1] = true;
                quads += segs;
                remaining -= segs;
                used.add(it.texture());
                continue;
            }
            Trail tr = it.d().emitter().trail;
            Emitter em = it.d().emitter();
            int row = 0;
            float spread = 0;
            if (em.emission != null) {
                row = emission.reserve();
                spread = row > 0 ? Math.min(em.emission.haloSpread(), EmissionMath.maxSpread(limits.name())) : 0;
            }
            sink.row = row;
            style.halo = 1 + spread;
            segs = mesh(it.d(), it.level(), cam, limits, remaining, sink);
            style.halo = 1;
            if (segs <= 0) continue;
            if (row > 0) {
                bloom = bloomLevels > 0 ? em.emission.bloom() : 0;
                Instance owner = it.d().instance();
                emission.write(tr, em.state, tr.emission(), em.emission, spread, bloom, mesher.lastV0(), mesher.lastV1(),
                    EmissionRows.Context.trail(owner.seconds, owner.seed, limits.name(), owner.sampler));
                stats.emissive++;
                if (bloom > 0) stats.blooming++;
            }
            if (newRun) startRun(quads, gl, depth, tr.pixelated(), it.texture());
            runQuads[runs - 1] += segs;
            if (bloom > 0) runBloom[runs - 1] = true;
            quads += segs;
            remaining -= segs;
            drawn++;
            used.add(it.texture());
        }
        // 0.16.8: particle runs after the trails and primitives (own draw-call and particle caps).
        int particleQuads = 0;
        if (anyParticles) {
            laneQuads = quads;
            particleRuns = 0;
            particleQuads = particles.build(builder, emission, bloomLevels, new ParticleFrame.Runs() {
                @Override public boolean open(Trail.Blend gl, boolean depth, boolean pixel, String texture) {
                    particleRunOpened = false;
                    boolean same = runs > 0 && particleRuns > 0 && runBlend[runs - 1] == gl && runDepth[runs - 1] == depth
                        && runPixel[runs - 1] == pixel && texture.equals(textures.name(runTexture[runs - 1]));
                    if (same) return true;
                    if (particleRuns >= particleLimits.draws() || runs >= runFirst.length) return false;
                    startRun(laneQuads, gl, depth, pixel, texture);
                    particleRuns++;
                    particleRunOpened = true;
                    used.add(texture);
                    return true;
                }
                @Override public void add(int count, boolean bloom) {
                    if (count == 0 && particleRunOpened && runQuads[runs - 1] == 0) { runs--; particleRuns--; return; }
                    runQuads[runs - 1] += count;
                    if (bloom) runBloom[runs - 1] = true;
                    laneQuads += count;
                }
            }, cam, camLeft, camUp, camLook);
            quads = laneQuads;
            particles.stats.runs = particleRuns;
        }
        MeshData mesh = builder.build();
        if (mesh == null || quads == 0) {
            if (mesh != null) mesh.close();
            runs = 0;
            return 0;
        }
        for (int r = 0; r < runs; r++) runTex[r] = textures.resolve(textures.name(runTexture[r]), DEFAULT_TEXTURE);
        emissionTexture = emission.upload();
        if (buffer == null) buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        buffer.bind();
        buffer.upload(mesh);
        VertexBuffer.unbind();
        bufferBytes = Math.max(bufferBytes, (long) quads * 4 * TrailBudget.VERTEX_BYTES);
        stats.uploads = 1;
        stats.uploadsTotal++;
        stats.rendered = drawn;
        stats.segments = quads;
        stats.vertices = quads * 4;
        stats.textures = used.size();
        stats.bufferBytes = bufferBytes;
        return drawn + stats.primitivesDrawn + (particleQuads > 0 ? 1 : 0);
    }

    /** Opens a draw run at quad {@code first}. */
    private void startRun(int first, Trail.Blend gl, boolean depth, boolean pixel, String texture) {
        runFirst[runs] = first;
        runQuads[runs] = 0;
        runBloom[runs] = false;
        runBlend[runs] = gl;
        runDepth[runs] = depth;
        runPixel[runs] = pixel;
        runTexture[runs] = textures.index(texture);
        runs++;
    }

    // ------------------------------------------------------------------------------------------- 0.16.4 primitives

    /** A primitive competing for this frame: resolved placement, sampled state, emission state and instance clock. */
    private record Prim(Primitive primitive, Primitive.State state, Emission.State emission, PrimitiveMesher.Frame frame,
                        double distance, int priority, double seconds, float seed, Timeline.Sampler sampler) {}

    /** Body-only emission of primitives without one (linear light, hue-preserving tone). */
    private static final Emission NO_EMISSION = Emission.none();
    private final PrimitiveMesher primMesher = new PrimitiveMesher();
    private final List<Prim> prims = new ArrayList<>();
    private final double[] primCenter = new double[3];

    /**
     * Resolves, culls and caps the primitives of every resident instance (own lane: not cut by the effect cap). Points
     * are resolved every frame (moving anchors and sockets follow); bounds include the halo; HERO effects and higher
     * priorities first, then the nearest, up to the profile's cap.
     */
    private void primitives(RenderLevelStageEvent event, Vec3 cam, float partial) {
        prims.clear();
        double now = this.now;
        Frustum frustum = event.getFrustum();
        org.joml.Vector3f left = event.getCamera().getLeftVector(), up = event.getCamera().getUpVector();
        String name = profile;
        for (StageEvent ev : scene.events()) {
            VisualKind kind = VisualKind.byId(ev.visual());
            if (kind == null) continue;
            var list = kind.primitives();
            if (list.isEmpty()) continue;
            double realAge = now - ev.tick();
            Timeline.Sampler sampler = kind.clock().at(scene.localAge(ev, realAge));
            Vec3 center = scene.origin(ev, partial);
            if (center == null) continue;
            Basis basis = scene.basis(ev, partial);
            Vec3 l = StageScene.turn(basis, 1, 0, 0), u = StageScene.turn(basis, 0, 1, 0), f = StageScene.turn(basis, 0, 0, 1);
            float seed = (ev.seed() & 0xFFFFL) / 65535f;
            for (Primitive pm : list) {
                Primitive.State st = pm.sample(sampler);
                if (!st.visible()) continue;
                stats.primitives++;
                Vec3 off = StageScene.turn(basis, st.x(), st.y(), st.z());
                Vec3 a = scene.point(ev, center, basis, pm.from(), partial);
                Vec3 b = pm.to() == null ? null : scene.point(ev, center, basis, pm.to(), partial);
                if (a == null || (pm.to() != null && b == null)) continue;
                var fr = new PrimitiveMesher.Frame();
                fr.ax = a.x + off.x - cam.x; fr.ay = a.y + off.y - cam.y; fr.az = a.z + off.z - cam.z;
                if (b != null) { fr.bx = b.x + off.x - cam.x; fr.by = b.y + off.y - cam.y; fr.bz = b.z + off.z - cam.z; }
                fr.lx = l.x; fr.ly = l.y; fr.lz = l.z; fr.ux = u.x; fr.uy = u.y; fr.uz = u.z; fr.fx = f.x; fr.fy = f.y; fr.fz = f.z;
                fr.rightX = -left.x(); fr.rightY = -left.y(); fr.rightZ = -left.z();
                fr.upX = up.x(); fr.upY = up.y(); fr.upZ = up.z();
                Emission em = pm.emission() != null ? pm.emission() : NO_EMISSION;
                Emission.State es = em.sample(sampler);
                float spread = pm.profile() == Primitive.Profile.FLAT ? 0 : Math.min(es.haloSpread(), EmissionMath.maxSpread(name));
                double radius = PrimitiveMesher.boundingRadius(pm, st, fr, spread);
                PrimitiveMesher.center(pm, st, fr, primCenter);
                double distance = Math.max(0, Math.sqrt(primCenter[0] * primCenter[0] + primCenter[1] * primCenter[1]
                    + primCenter[2] * primCenter[2]) - radius);
                double cx = primCenter[0] + cam.x, cy = primCenter[1] + cam.y, cz = primCenter[2] + cam.z;
                AABB bounds = new AABB(cx - radius, cy - radius, cz - radius, cx + radius, cy + radius, cz + radius);
                if (distance > kind.range || (frustum != null && !frustum.isVisible(bounds))) { stats.primitivesCulled++; continue; }
                int priority = TrailBudget.priority(pm.priority().ordinal(), kind.hero());
                prims.add(new Prim(pm, st, es, fr, distance, priority, realAge / 20.0, seed, sampler));
            }
        }
        int cap = PrimitiveMesher.cap(name);
        if (prims.size() > cap) {
            prims.sort(java.util.Comparator.comparingInt(Prim::priority).reversed().thenComparingDouble(Prim::distance));
            stats.primitivesRejected += prims.size() - cap;
            prims.subList(cap, prims.size()).clear();
        }
    }

    /** Geometry of one trail at its budget level. */
    private int mesh(Drawable d, int level, Vec3 cam, TrailBudget.Limits limits, int remaining, Sink sink) {
        Emitter e = d.emitter();
        Trail tr = e.trail;
        var s = style;
        s.trail = tr;
        s.state = e.state;
        s.now = now;
        s.camX = cam.x; s.camY = cam.y; s.camZ = cam.z;
        Basis basis = d.instance().basis;
        Vec3 axis = basis == null ? new Vec3(tr.axisX(), tr.axisY(), tr.axisZ()) : StageScene.turn(basis, tr.axisX(), tr.axisY(), tr.axisZ());
        s.axisX = axis.x; s.axisY = axis.y; s.axisZ = axis.z;
        s.subdivisions = TrailBudget.subdivisions(limits, level, tr.smoothing());
        s.simplify = TrailBudget.simplify(limits, level);
        s.maxSkip = TrailBudget.maxSkip(level);
        s.segmentLimit = remaining;
        s.extras = level >= 2 ? 0 : extras(tr, limits.name());
        if (e.history != null) return mesher.history(e.history, s, sink);
        if (level >= 2 && e.pathCount > 8) {
            // Paths at high levels: every other point (ends kept).
            int w = 0;
            for (int i = 0; i < e.pathCount; i++) if (i % 2 == 0 || i == e.pathCount - 1) {
                e.xs[w] = e.xs[i]; e.ys[w] = e.ys[i]; e.zs[w] = e.zs[i]; e.ages[w] = e.ages[i]; w++;
            }
            e.pathCount = w;
        }
        return mesher.path(e.xs, e.ys, e.zs, e.ages, e.pathCount, s, sink);
    }


    /**
     * 0.16.5: extra ribbons (cross-section and strands) a trail may draw on a profile: LOW none, BALANCED the
     * cross-section and at most 2 strands, the others all.
     */
    static int extras(Trail tr, String profile) {
        int cross = tr.kind() == Trail.Kind.SWEEP ? 0 : tr.crossSection().ordinal();
        return switch (profile) {
            case "LOW" -> 0;
            case "BALANCED" -> cross + Math.min(2, tr.strands());
            default -> cross + tr.strands();
        };
    }

    /** Writes mesher vertices into the buffer. */
    private static final class Sink implements TrailMesher.Sink {
        final BufferBuilder b;
        /** 0.16.1: emission row + 1 of the trail being meshed (0 = the 0.16.0 path). */
        int row;
        Sink(BufferBuilder b) { this.b = b; }
        @Override public void vertex(float x, float y, float z, float u, float v, int argb, float across, float softness, float glow) {
            vertex(x, y, z, u, v, argb, across, softness, glow, 0);
        }
        @Override public void vertex(float x, float y, float z, float u, float v, int argb, float across, float softness, float glow,
                                     float age) {
            b.addVertex(x, y, z).setUv(u, v).setColor(argb).setNormal(across, softness, glow)
                .setUv2(row, Math.round(Math.clamp(age, 0f, 1f) * 32767));
        }
    }

    /** One call per run; GL state restored afterwards. */
    private void draw(RenderLevelStageEvent event) {
        if (runs == 0 || buffer == null || shader == null) return;
        Matrix4f modelView = event.getModelViewMatrix(), projection = event.getProjectionMatrix();
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND), cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        ShaderInstance previous = RenderSystem.getShader();
        VertexFormat.IndexType type = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS).type();
        int calls = 0;
        try {
            buffer.bind();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            for (int r = 0; r < runs; r++) {
                var tex = runTex[r];
                tex.setFilter(!runPixel[r], false);
                shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, Minecraft.getInstance().getWindow());
                shader.setSampler("Sampler0", tex.getId());
                // 0.16.1: the emission rows (any valid texture when no trail of the frame is emissive: never read).
                shader.setSampler("CaEmissionData", emissionTexture != 0 ? emissionTexture : tex.getId());
                shader.safeGetUniform("CaBlend").set(switch (runBlend[r]) { case ALPHA -> 0f; case ADDITIVE -> 1f; case PREMULTIPLIED -> 2f; });
                shader.safeGetUniform("CaGlow").set(0f);
                shader.apply();
                if (runDepth[r]) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
                switch (runBlend[r]) {
                    case ALPHA -> RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
                    case ADDITIVE -> RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
                    case PREMULTIPLIED -> RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
                }
                GL11.glDrawElements(GL11.GL_TRIANGLES, runQuads[r] * 6, type.asGLType, (long) runFirst[r] * 6 * type.bytes);
                shader.clear();
                calls++;
            }
            glowPass(modelView, projection, type);
        } finally {
            VertexBuffer.unbind();
            RenderSystem.setShader(() -> previous);
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            RenderSystem.depthMask(depthMask);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        }
        stats.draws = calls;
    }

    /**
     * 0.16.1: shared selective bloom. Runs holding at least one blooming trail draw again into the glow buffer
     * (non-blooming rows discard there), then one mip generation and one composite. Called inside {@link #draw}'s
     * state guard, with the trail vertex buffer bound.
     */
    private void glowPass(Matrix4f modelView, Matrix4f projection, VertexFormat.IndexType type) {
        boolean any = false;
        for (int r = 0; r < runs; r++) any |= runBloom[r];
        if (!any || emissionTexture == 0 || !glow.ready()) { glow.idleFrame(); stats.glowBytes = glow.bytes(); return; }
        var target = Minecraft.getInstance().getMainRenderTarget();
        if (!glow.begin(target.width, target.height)) { stats.glowBytes = glow.bytes(); return; }
        int calls = 0;
        try {
            RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
            for (int r = 0; r < runs; r++) {
                if (!runBloom[r]) continue;
                var tex = runTex[r];
                shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, Minecraft.getInstance().getWindow());
                shader.setSampler("Sampler0", tex.getId());
                shader.setSampler("CaEmissionData", emissionTexture);
                shader.safeGetUniform("CaGlow").set(1f);
                shader.apply();
                if (runDepth[r]) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
                GL11.glDrawElements(GL11.GL_TRIANGLES, runQuads[r] * 6, type.asGLType, (long) runFirst[r] * 6 * type.bytes);
                shader.clear();
                calls++;
            }
        } finally {
            VertexBuffer.unbind();
            float strength = ("BALANCED".equals(profile) ? .85f : 1f) * ClientConfig.screenEffects();
            glow.finish(strength, EmissionMath.bloomLevels(profile));
            buffer.bind();
        }
        stats.glowDraws = calls;
        stats.composites = 1;
        stats.glowBytes = glow.bytes();
    }

    /**
     * GL blend of a trail's run: every emissive trail composes with the premultiplied function (ONE,
     * ONE_MINUS_SRC_ALPHA): an additive one writes alpha 0 (pure added light, exactly the additive result) or the
     * backdrop darkening, a covering one its body coverage with the glow added. Trails without an emission keep
     * their own blend.
     */
    static Trail.Blend glBlend(Trail tr) {
        return tr.emission() != null ? Trail.Blend.PREMULTIPLIED : tr.blend();
    }
}
