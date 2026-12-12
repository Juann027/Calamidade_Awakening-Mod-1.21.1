package dev.calamidade_awakening.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import dev.calamidade_awakening.api.Basis;
import dev.calamidade_awakening.api.BeamPathMath;
import dev.calamidade_awakening.api.EmissionMath;
import dev.calamidade_awakening.api.EmissionRows;
import dev.calamidade_awakening.api.ParticleBudget;
import dev.calamidade_awakening.api.ParticleMath;
import dev.calamidade_awakening.api.TrailBudget;
import dev.calamidade_awakening.api.VisualKind;
import dev.calamidade_awakening.api.v1.Beam;
import dev.calamidade_awakening.api.v1.BeamPath;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.ParticleEmitter;
import dev.calamidade_awakening.api.v1.Primitive;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Trail;
import dev.calamidade_awakening.net.StageEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Native particles of the frame (0.16.8 experimental), a sub-lane of the trail lane ({@link TrailFrame} owns the
 * vertex buffer, the {@code trail} shader, the texture cache, the emission rows and the shared bloom; particles append
 * their own runs after the trails and primitives, under their own {@link ParticleBudget}, so they can never take what
 * those were given).
 *
 * <p>Storage is one structure-of-arrays pool per emitter per instance (no object per particle), grown in powers of two
 * up to the emitter's cap and reused; removal swaps the last particle in. Analytic emitters store only birth data and
 * evaluate {@link ParticleMath#ballistic} while meshing; integrated emitters keep a current state advanced in bounded
 * sub-steps. Spawning is deterministic ({@link ParticleMath#unit} per particle index), a late or returning viewer
 * reconstructs the analytic population, and emitters out of range stop spawning. Nothing runs while no instance has
 * emitters and no particle drains.
 */
final class ParticleFrame {
    static final String DEFAULT_TEXTURE = "calamidade_awakening:textures/particle/soft.png";
    /** Longest integration sub-step, seconds, and most sub-steps per frame. */
    private static final double STEP = .05;
    private static final int MAX_STEPS = 5;
    private static final Emission NO_EMISSION = Emission.none();

    private final StageScene scene;
    private final Map<Long, Instance> live = new HashMap<>();
    private final BeamPathMath pathMath = new BeamPathMath();
    private static final BeamPath STRAIGHT = BeamPath.straight().build();
    private final double[] t6 = new double[6], s6 = new double[6], m6 = new double[6], turb = new double[3];
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private final List<Pool> visible = new ArrayList<>();
    private final List<ParticleBudget.Request> requests = new ArrayList<>();
    private final int[] totals = new int[3];
    private ParticleBudget.Limits limits = ParticleBudget.of("BALANCED");
    private String limitsProfile;
    private double now;
    private int residentTotal, collisionsLeft;
    private static final com.sun.management.ThreadMXBean THREADS = threads();

    /** F7 and test counters of the last frame (totals where named). */
    final Stats stats = new Stats();

    static final class Stats {
        int instances, emitters, emitting, alive, integrated, drawn, visibleEmitters, culledEmitters, culledParticles,
            rejected, rejectedEmitters, refused, thinned, collisions, quads, runs, rows, draining, dormant, lookFallbacks;
        long spawnedTotal, refusedTotal, clearedTotal, drainedTotal;
        double simulateMs, meshMs, coverage;
        long allocatedBytes;
        String limits = "";
    }

    /** The emitters of one instance. */
    private static final class Instance {
        final long order;
        final VisualKind kind;
        final Pool[] pools;
        final long epoch;
        boolean ended, seen;
        double endedAt;
        StageEvent event;
        Instance(long order, VisualKind kind, long epoch, long seed) {
            this.order = order;
            this.kind = kind;
            this.epoch = epoch;
            var list = kind.particles();
            pools = new Pool[list.size()];
            for (int i = 0; i < pools.length; i++)
                pools[i] = new Pool(list.get(i), i, ParticleMath.key(seed, i, list.get(i).seed()), kind, epoch);
        }
    }

    /** One emitter's particles (structure of arrays) and its per-frame state. */
    static final class Pool {
        final ParticleEmitter def;
        final int index;
        final long key;
        final boolean integrated;
        final int priority;
        final long epoch;
        int n;
        float[] born = new float[0], life = born, px = born, py = born, pz = born, vx = born, vy = born, vz = born;
        int[] bits = new int[0], flags = bits;
        long next;
        double carry;
        double lastLocal = Double.NaN, lastNow = Double.NaN;
        boolean started;
        /** Storage origin (world space), the emitter point this frame and last frame. */
        double ox, oy, oz, ex, ey, ez, lx, ly, lz, evx, evy, evz;
        boolean hasPoint, hadPoint, emitting;
        Basis basis = Basis.IDENTITY;
        /** Segment or beam polyline (world), up to 9 points, and cumulative lengths. */
        final double[] poly = new double[27], cum = new double[9];
        int polyCount;
        /** World acceleration this frame (gravity included). */
        double ax, ay, az;
        ParticleEmitter.State state;
        Timeline.Sampler sampler;
        double distance, seconds;
        float seed, brightness = 1;
        /** Bounds (world) of the live particles, and this frame's draw allocation. */
        double minX, minY, minZ, maxX, maxY, maxZ;
        int drawCount;
        double perParticle;

        Pool(ParticleEmitter def, int index, long key, VisualKind kind, long epoch) {
            this.def = def;
            this.epoch = epoch;
            this.index = index;
            this.key = key;
            integrated = def.integrated();
            priority = TrailBudget.priority(def.priority().ordinal(), kind.hero());
        }

        void ensure(int want) {
            if (want <= born.length) return;
            int cap = Math.min(def.maxParticles(), Math.max(16, Integer.highestOneBit(Math.max(1, want - 1)) << 1));
            born = java.util.Arrays.copyOf(born, cap); life = java.util.Arrays.copyOf(life, cap);
            px = java.util.Arrays.copyOf(px, cap); py = java.util.Arrays.copyOf(py, cap); pz = java.util.Arrays.copyOf(pz, cap);
            vx = java.util.Arrays.copyOf(vx, cap); vy = java.util.Arrays.copyOf(vy, cap); vz = java.util.Arrays.copyOf(vz, cap);
            bits = java.util.Arrays.copyOf(bits, cap); flags = java.util.Arrays.copyOf(flags, cap);
        }

        void remove(int i) {
            int last = --n;
            if (i == last) return;
            born[i] = born[last]; life[i] = life[last]; px[i] = px[last]; py[i] = py[last]; pz[i] = pz[last];
            vx[i] = vx[last]; vy[i] = vy[last]; vz[i] = vz[last]; bits[i] = bits[last]; flags[i] = flags[last];
        }
    }

    ParticleFrame(StageScene scene) { this.scene = scene; }

    /** Clears every particle at once (level change, logout, option off, explicit clear). */
    void clear() {
        for (Instance inst : live.values()) for (Pool p : inst.pools) stats.clearedTotal += p.n;
        live.clear();
    }

    /** True when nothing is resident (the lane costs nothing). */
    boolean idle() { return live.isEmpty(); }

    /** Live particles of every instance (tests). */
    int alive() {
        int n = 0;
        for (Instance inst : live.values()) for (Pool p : inst.pools) n += p.n;
        return n;
    }

    /** Resident instances (tests and F7). */
    int instances() { return live.size(); }

    /**
     * Any end of an instance (natural expiry, stop, range exit, anchor loss, live-list drop): the same policy for
     * every end, never inferred from timing. {@link ParticleEmitter.Cancel#CLEAR} emitters drop their particles now;
     * {@link ParticleEmitter.Cancel#DRAIN} emitters stop emitting and decay within their aftermath.
     */
    void stopped(long order) {
        Instance inst = live.get(order);
        if (inst == null || inst.ended) return;
        end(inst);
    }

    private void end(Instance inst) {
        inst.ended = true;
        inst.endedAt = now;
        inst.event = null;
        boolean any = false;
        for (Pool p : inst.pools) {
            if (p.def.cancel() == ParticleEmitter.Cancel.CLEAR) { stats.clearedTotal += p.n; p.n = 0; }
            else if (p.n > 0) any = true;
        }
        if (!any) live.remove(inst.order);
    }

    // ------------------------------------------------------------------------------------------------ update

    /**
     * Spawns, simulates, expires, culls and allocates this frame's particles. Returns true when anything is visible.
     */
    boolean update(ClientLevel level, double now, float partial, Vec3 cam, Frustum frustum, double m11, double aspect,
                   String profile) {
        long t0 = System.nanoTime();
        long alloc0 = allocated();
        this.now = now;
        resetStats();
        if (!profile.equals(limitsProfile)) {
            limits = ParticleBudget.of(profile);
            limitsProfile = profile;
            stats.limits = limits.name() + " " + limits.drawn() + "/" + limits.resident() + "/" + limits.draws();
        }
        visible.clear();
        requests.clear();
        boolean any = false;
        if (live.isEmpty() && scene.noEvents()) {
            stats.simulateMs = 0;
            stats.allocatedBytes = Math.max(0, allocated() - alloc0);
            return false;
        }
        for (StageEvent ev : scene.events()) {
            VisualKind kind = VisualKind.byId(ev.visual());
            if (kind == null || kind.particles().isEmpty()) continue;
            Instance inst = live.get(ev.order());
            if (inst == null) {
                inst = new Instance(ev.order(), kind, ev.tick(), ev.seed() & 0xffffffffL);
                live.put(ev.order(), inst);
            }
            if (inst.ended) {
                // A recipient can return to range before the old particles finish draining.
                inst = new Instance(ev.order(), kind, ev.tick(), ev.seed() & 0xffffffffL);
                live.put(ev.order(), inst);
            }
            inst.seen = true;
            inst.event = ev;
            any = true;
        }
        if (live.isEmpty()) {
            stats.simulateMs = 0;
            stats.allocatedBytes = Math.max(0, allocated() - alloc0);
            return false;
        }
        // Unseen live instances left the scene without an end message (level reload, scene drop): same end policy.
        for (Iterator<Instance> it = live.values().iterator(); it.hasNext(); ) {
            Instance inst = it.next();
            if (!inst.ended && !inst.seen) {
                inst.ended = true;
                inst.endedAt = now;
                for (Pool p : inst.pools) if (p.def.cancel() == ParticleEmitter.Cancel.CLEAR) { stats.clearedTotal += p.n; p.n = 0; }
            }
        }
        residentTotal = 0;
        for (Instance inst : live.values()) for (Pool p : inst.pools) residentTotal += p.n;
        collisionsLeft = limits.collisions();
        // Two passes: important emitters spawn and collide first, decorative ones get what is left.
        for (int pass = 0; pass < 2; pass++) {
            for (Instance inst : live.values()) {
                StageEvent ev = inst.ended ? null : inst.event;
                for (Pool p : inst.pools) {
                    if ((p.priority >= 2) != (pass == 0)) continue;
                    step(level, inst, p, ev, partial, cam, profile);
                }
            }
        }
        // Drop drained instances; bound the draining ones (oldest first).
        int draining = 0;
        for (Iterator<Instance> it = live.values().iterator(); it.hasNext(); ) {
            Instance inst = it.next();
            inst.seen = false;
            if (!inst.ended) continue;
            int left = 0;
            for (Pool p : inst.pools) left += p.n;
            if (left == 0) { it.remove(); continue; }
            draining++;
        }
        if (draining > ParticleBudget.MAX_DRAINING) {
            int drop = draining - ParticleBudget.MAX_DRAINING;
            for (Iterator<Instance> it = live.values().iterator(); it.hasNext() && drop > 0; ) {
                Instance inst = it.next();
                if (!inst.ended) continue;
                for (Pool p : inst.pools) stats.clearedTotal += p.n;
                it.remove();
                drop--;
            }
        }
        stats.draining = Math.min(draining, ParticleBudget.MAX_DRAINING);
        stats.instances = live.size();
        // Cull by emitter bounds, then allocate the drawn budget by priority and distance.
        for (Instance inst : live.values()) {
            for (Pool p : inst.pools) {
                stats.emitters++;
                if (p.n == 0) continue;
                stats.alive += p.n;
                if (p.integrated) stats.integrated += p.n;
                double pad = p.def.sizeMax() * Math.max(1, p.def.sizeCurve().max()) * 2 + (p.integrated ? .25 : p.def.reach());
                AABB box = new AABB(p.minX - pad, p.minY - pad, p.minZ - pad, p.maxX + pad, p.maxY + pad, p.maxZ + pad);
                double dx = Math.max(0, Math.max(box.minX - cam.x, cam.x - box.maxX));
                double dy = Math.max(0, Math.max(box.minY - cam.y, cam.y - box.maxY));
                double dz = Math.max(0, Math.max(box.minZ - cam.z, cam.z - box.maxZ));
                double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                p.drawCount = 0;
                if (dist > inst.kind.range || (frustum != null && !frustum.isVisible(box))) {
                    stats.culledEmitters++;
                    stats.culledParticles += p.n;
                    continue;
                }
                double cx = (p.minX + p.maxX) * .5 - cam.x, cy = (p.minY + p.maxY) * .5 - cam.y, cz = (p.minZ + p.maxZ) * .5 - cam.z;
                double centerDist = Math.sqrt(cx * cx + cy * cy + cz * cz);
                double size = (p.def.sizeMin() + p.def.sizeMax()) * .5 * Math.max(.25, p.def.sizeCurve().max())
                    * (p.state == null ? 1 : p.state.size());
                if (p.def.facing() == ParticleEmitter.Facing.VELOCITY) size *= 1 + p.def.stretch() * 4;
                p.perParticle = ParticleMath.coverage(size, centerDist, m11, aspect);
                p.distance = dist;
                visible.add(p);
                requests.add(new ParticleBudget.Request(p.priority, dist, p.n, p.perParticle));
            }
        }
        int[] counts = ParticleBudget.allocate(requests, limits, totals);
        for (int i = 0; i < visible.size(); i++) {
            Pool p = visible.get(i);
            p.drawCount = counts[i];
            if (counts[i] > 0) { stats.visibleEmitters++; stats.coverage += counts[i] * p.perParticle; }
        }
        stats.rejected = totals[1];
        stats.rejectedEmitters = totals[2];
        stats.simulateMs = (System.nanoTime() - t0) / 1e6;
        stats.allocatedBytes = Math.max(0, allocated() - alloc0);
        return stats.visibleEmitters > 0;
    }

    private void resetStats() {
        var s = stats;
        s.instances = s.emitters = s.emitting = s.alive = s.integrated = s.drawn = s.visibleEmitters = s.culledEmitters
            = s.culledParticles = s.rejected = s.rejectedEmitters = s.refused = s.thinned = s.collisions = s.quads = s.runs
            = s.rows = s.draining = s.dormant = s.lookFallbacks = 0;
        s.coverage = 0;
        s.meshMs = 0;
    }

    /** One emitter of one instance: resolve, spawn, simulate, expire, bounds. */
    private void step(ClientLevel level, Instance inst, Pool p, StageEvent ev, float partial, Vec3 cam, String profile) {
        ParticleEmitter d = p.def;
        double nowAge = now - inst.epoch;
        double dtTicks = Double.isNaN(p.lastNow) ? 0 : Math.max(0, now - p.lastNow);
        p.hadPoint = p.hasPoint;
        p.lx = p.ex; p.ly = p.ey; p.lz = p.ez;
        p.hasPoint = false;
        p.emitting = false;
        boolean drainExpired = inst.ended && now - inst.endedAt > d.aftermath();
        if (drainExpired) { stats.drainedTotal += p.n; p.n = 0; }
        if (ev != null) {
            double realAge = now - ev.tick();
            double local = scene.localAge(ev, realAge);
            Timeline clock = inst.kind.clock();
            Timeline.Sampler sampler = clock.at(local);
            p.sampler = sampler;
            p.seconds = realAge / 20.0;
            p.seed = (ev.seed() & 0xFFFFL) / 65535f;
            Vec3 center = scene.origin(ev, partial);
            Basis basis = scene.basis(ev, partial);
            if (center != null) {
                p.basis = basis;
                p.state = d.sample(clock, sampler);
                resolve(p, ev, center, basis, sampler, partial);
            }
            if (p.hasPoint) {
                if (!p.started) {
                    p.ox = p.ex; p.oy = p.ey; p.oz = p.ez;
                    p.lx = p.ex; p.ly = p.ey; p.lz = p.ez;
                }
                if (p.hadPoint && dtTicks > 0) {
                    double k = 20 / dtTicks;
                    p.evx = (p.ex - p.lx) * k; p.evy = (p.ey - p.ly) * k; p.evz = (p.ez - p.lz) * k;
                } else { p.evx = p.evy = p.evz = 0; p.lx = p.ex; p.ly = p.ey; p.lz = p.ez; }
                double dist = Math.sqrt(sq(p.ex - cam.x) + sq(p.ey - cam.y) + sq(p.ez - cam.z));
                boolean inRange = dist <= inst.kind.range;
                if (!inRange) stats.dormant++;
                double gx = basis.worldX(d.accelerationX(), d.accelerationY(), d.accelerationZ());
                double gy = basis.worldY(d.accelerationX(), d.accelerationY(), d.accelerationZ()) - d.gravity();
                double gz = basis.worldZ(d.accelerationX(), d.accelerationY(), d.accelerationZ());
                p.ax = gx; p.ay = gy; p.az = gz;
                float density = ParticleBudget.density(profile, p.priority, dist);
                if (inRange) spawnAll(inst, p, local, dtTicks, nowAge, density);
                if (d.lit()) p.brightness = brightness(level, p.ex, p.ey, p.ez, partial);
            }
            p.lastLocal = local;
            p.started = true;
        }
        p.lastNow = now;
        if (p.integrated && p.n > 0) integrate(level, inst, p, dtTicks / 20.0, ev, partial);
        expire(p, nowAge);
        if (p.emitting) stats.emitting++;
    }

    /** Resolves the emitter point (and the polyline of segment and beam emitters) in world space. */
    private void resolve(Pool p, StageEvent ev, Vec3 center, Basis basis, Timeline.Sampler sampler, float partial) {
        ParticleEmitter d = p.def;
        Vec3 a = scene.point(ev, center, basis, d.at(), partial);
        if (a == null) return;
        p.polyCount = 0;
        if (d.shape() == ParticleEmitter.Shape.SEGMENT) {
            Vec3 b = scene.point(ev, center, basis, d.to(), partial);
            if (b == null) return;
            setPoly(p, 0, a.x, a.y, a.z);
            setPoly(p, 1, b.x, b.y, b.z);
            p.polyCount = 2;
        } else if (d.shape() == ParticleEmitter.Shape.BEAM) {
            if (!beam(p, ev, center, basis, sampler, a, partial)) return;
        }
        if (p.polyCount >= 2) {
            p.cum[0] = 0;
            for (int i = 1; i < p.polyCount; i++)
                p.cum[i] = p.cum[i - 1] + Math.sqrt(sq(p.poly[i * 3] - p.poly[i * 3 - 3]) + sq(p.poly[i * 3 + 1] - p.poly[i * 3 - 2])
                    + sq(p.poly[i * 3 + 2] - p.poly[i * 3 - 1]));
            int m = (p.polyCount - 1) / 2;
            p.ex = p.poly[m * 3]; p.ey = p.poly[m * 3 + 1]; p.ez = p.poly[m * 3 + 2];
        } else { p.ex = a.x; p.ey = a.y; p.ez = a.z; }
        p.hasPoint = true;
    }

    private static void setPoly(Pool p, int i, double x, double y, double z) { p.poly[i * 3] = x; p.poly[i * 3 + 1] = y; p.poly[i * 3 + 2] = z; }

    /** The drawn span of a beam (endpoints, offsets, reveal, retraction and curved path), as up to 9 points. */
    private boolean beam(Pool p, StageEvent ev, Vec3 center, Basis basis, Timeline.Sampler sampler, Vec3 a, float partial) {
        Beam beam = p.def.beam();
        Beam.State bs = beam.sample(sampler, 1f);
        if (!bs.visible()) return false;
        Vec3 b = scene.point(ev, center, basis, beam.to(), partial);
        if (b == null) return false;
        double ax = a.x + basis.worldX(bs.fromX(), bs.fromY(), bs.fromZ()), ay = a.y + basis.worldY(bs.fromX(), bs.fromY(), bs.fromZ()),
            az = a.z + basis.worldZ(bs.fromX(), bs.fromY(), bs.fromZ());
        double bx = b.x + basis.worldX(bs.toX(), bs.toY(), bs.toZ()), by = b.y + basis.worldY(bs.toX(), bs.toY(), bs.toZ()),
            bz = b.z + basis.worldZ(bs.toX(), bs.toY(), bs.toZ());
        Beam.Shape shape = beam.sampleShape(sampler);
        double s0 = beam.advanced() ? shape.retract() : 0, s1 = bs.reveal();
        if (s1 - s0 <= 1e-4) return false;
        BeamPath path = beam.path() != null ? beam.path() : STRAIGHT;
        if (!beam.advanced() || path.kind() == BeamPath.Kind.STRAIGHT && path.viaCount() == 0) {
            setPoly(p, 0, ax + (bx - ax) * s0, ay + (by - ay) * s0, az + (bz - az) * s0);
            setPoly(p, 1, ax + (bx - ax) * s1, ay + (by - ay) * s1, az + (bz - az) * s1);
            p.polyCount = 2;
            return true;
        }
        double[] pts = new double[(path.viaCount() + 2) * 3];
        int c = 0;
        pts[c++] = ax; pts[c++] = ay; pts[c++] = az;
        for (int v = 0; v < path.viaCount(); v++) {
            Vec3 q = scene.point(ev, center, basis, path.via(v), partial);
            if (q == null) return false;
            pts[c++] = q.x; pts[c++] = q.y; pts[c++] = q.z;
        }
        pts[c++] = bx; pts[c++] = by; pts[c++] = bz;
        float amount = shape.pathAmount();
        pathMath.control(path.kind(), pts, c / 3, path.bendUp() * amount, path.bendSide() * amount,
            new double[] {basis.fx, basis.fy, basis.fz});
        for (int i = 0; i < 9; i++) {
            pathMath.base(s0 + (s1 - s0) * i / 8.0, t6);
            setPoly(p, i, t6[0], t6[1], t6[2]);
        }
        p.polyCount = 9;
        return true;
    }

    /** Continuous emission and bursts of this frame; on the first frame, the analytic population is reconstructed. */
    private void spawnAll(Instance inst, Pool p, double local, double dtTicks, double nowAge, float density) {
        ParticleEmitter d = p.def;
        Timeline clock = inst.kind.clock();
        ParticleEmitter.State st = p.state;
        int maxLife = d.lifetimeMax();
        boolean first = Double.isNaN(p.lastLocal);
        // Bursts: crossing their tick since the last frame (loops included), or, the first time, still alive.
        for (int b = 0; b < d.bursts().size(); b++) {
            var burst = d.bursts().get(b);
            int tick = d.burstTick(burst, clock);
            double ago;
            if (first) {
                ago = local - tick;
                if (ago < 0 || ago >= maxLife || (p.integrated && ago > 2)) continue;
            } else {
                boolean crossed = local >= p.lastLocal ? p.lastLocal < tick && tick <= local : tick > p.lastLocal || tick <= local;
                if (!crossed) continue;
                ago = local >= tick ? local - tick : 0;
            }
            for (int j = 0; j < burst.count(); j++)
                spawn(inst, p, ParticleMath.burstIndex(b, j), now - ago, dtTicks <= 0 ? 1 : 1 - Math.min(1, ago / dtTicks), density);
        }
        double perSecond = d.rate() * st.rate();
        if (perSecond <= 0) { p.carry = 0; return; }
        p.emitting = true;
        if (first) {
            if (p.integrated) { p.carry = 0; return; }
            // Late join or return: the particles of the last lifetime, at a constant rate (exact for constant rates).
            double since = Math.max(0, local - d.start(clock));
            double span = Math.min(since, maxLife);
            double total = ParticleMath.due(0, perSecond, span);
            int count = (int) Math.floor(total);
            double carry = total - count;
            p.next = (long) Math.floor(since * perSecond / 20.0) - count;
            for (int j = 0; j < count; j++)
                spawn(inst, p, p.next++, now - ParticleMath.birthAgo(j, count, carry, perSecond), 1, density);
            p.carry = carry;
            return;
        }
        double total = ParticleMath.due(p.carry, perSecond, dtTicks);
        int count = (int) Math.floor(total);
        double carry = total - count;
        for (int j = 0; j < count; j++) {
            double ago = Math.min(dtTicks, ParticleMath.birthAgo(j, count, carry, perSecond));
            spawn(inst, p, p.next++, now - ago, dtTicks <= 0 ? 1 : 1 - ago / dtTicks, density);
        }
        p.carry = carry;
    }

    /** One particle with index {@code index} born at absolute tick {@code bornAt}; {@code f} interpolates the emitter. */
    private void spawn(Instance inst, Pool p, long index, double bornAt, double f, float density) {
        ParticleEmitter d = p.def;
        long key = p.key;
        if (density < 1 && ParticleMath.unit(key, index, ParticleMath.DENSITY) >= density) { stats.thinned++; return; }
        if (p.n >= d.maxParticles() || residentTotal >= limits.resident()) { stats.refused++; stats.refusedTotal++; return; }
        float life = ParticleMath.lerp(d.lifetimeMin(), d.lifetimeMax(), ParticleMath.unit(key, index, ParticleMath.LIFE));
        double ageTicks = now - bornAt;
        if (ageTicks >= life) return;
        Basis b = p.basis;
        double ex, ey, ez;
        if (p.polyCount >= 2) {
            double s = ParticleMath.unit(key, index, ParticleMath.ALONG) * p.cum[p.polyCount - 1];
            int i = 1;
            while (i < p.polyCount - 1 && p.cum[i] < s) i++;
            double seg = Math.max(1e-9, p.cum[i] - p.cum[i - 1]), k = Math.clamp((s - p.cum[i - 1]) / seg, 0, 1);
            ex = p.poly[i * 3 - 3] + (p.poly[i * 3] - p.poly[i * 3 - 3]) * k;
            ey = p.poly[i * 3 - 2] + (p.poly[i * 3 + 1] - p.poly[i * 3 - 2]) * k;
            ez = p.poly[i * 3 - 1] + (p.poly[i * 3 + 2] - p.poly[i * 3 - 1]) * k;
        } else {
            double ff = Math.clamp(f, 0, 1);
            ex = p.lx + (p.ex - p.lx) * ff; ey = p.ly + (p.ey - p.ly) * ff; ez = p.lz + (p.ez - p.lz) * ff;
        }
        ParticleMath.shape(d, ParticleMath.unit(key, index, ParticleMath.SHAPE_A), ParticleMath.unit(key, index, ParticleMath.SHAPE_B),
            ParticleMath.unit(key, index, ParticleMath.SHAPE_C), t6, s6);
        double ox = b.worldX(t6[0], t6[1], t6[2]), oy = b.worldY(t6[0], t6[1], t6[2]), oz = b.worldZ(t6[0], t6[1], t6[2]);
        double nx = b.worldX(t6[3], t6[4], t6[5]), ny = b.worldY(t6[3], t6[4], t6[5]), nz = b.worldZ(t6[3], t6[4], t6[5]);
        ParticleMath.cone(d.directionX(), d.directionY(), d.directionZ(), d.spread(), ParticleMath.unit(key, index, ParticleMath.DIR_A),
            ParticleMath.unit(key, index, ParticleMath.DIR_B), m6, s6);
        double dx = b.worldX(m6[0], m6[1], m6[2]), dy = b.worldY(m6[0], m6[1], m6[2]), dz = b.worldZ(m6[0], m6[1], m6[2]);
        double speed = ParticleMath.lerp(d.speedMin(), d.speedMax(), ParticleMath.unit(key, index, ParticleMath.SPEED))
            * (p.state == null ? 1 : p.state.speed());
        double vx = dx * speed + nx * d.radial(), vy = dy * speed + ny * d.radial(), vz = dz * speed + nz * d.radial();
        boolean world = d.space() == ParticleEmitter.Space.WORLD;
        if (world) { vx += p.evx * d.inherit(); vy += p.evy * d.inherit(); vz += p.evz * d.inherit(); }
        double x = world ? ex + ox - p.ox : ex + ox - p.ex, y = world ? ey + oy - p.oy : ey + oy - p.ey,
            z = world ? ez + oz - p.oz : ez + oz - p.ez;
        p.ensure(p.n + 1);
        if (p.n >= p.born.length) { stats.refused++; stats.refusedTotal++; return; }
        int i = p.n++;
        p.born[i] = (float) (bornAt - inst.epoch);
        p.life[i] = life;
        if (p.integrated && ageTicks > 0) {
            ParticleMath.ballistic(ageTicks / 20.0, d.drag(), vx, vy, vz, p.ax, p.ay, p.az, m6);
            x += m6[0]; y += m6[1]; z += m6[2];
            vx = m6[3]; vy = m6[4]; vz = m6[5];
        }
        p.px[i] = (float) x; p.py[i] = (float) y; p.pz[i] = (float) z;
        p.vx[i] = (float) vx; p.vy[i] = (float) vy; p.vz[i] = (float) vz;
        p.bits[i] = (int) ParticleMath.mix(key ^ (index * 0x9e3779b97f4a7c15L));
        p.flags[i] = 0;
        residentTotal++;
        stats.spawnedTotal++;
    }

    /** Integrated path: bounded sub-steps of drag, acceleration, turbulence, attraction, orbit and collision. */
    private void integrate(ClientLevel level, Instance inst, Pool p, double dt, StageEvent ev, float partial) {
        ParticleEmitter d = p.def;
        if (dt <= 0) return;
        dt = Math.min(dt, STEP * MAX_STEPS);
        int steps = Math.max(1, (int) Math.ceil(dt / STEP));
        double h = dt / steps;
        boolean world = d.space() == ParticleEmitter.Space.WORLD;
        double baseX = world ? p.ox : p.ex, baseY = world ? p.oy : p.ey, baseZ = world ? p.oz : p.ez;
        // Attraction target, relative to the storage base.
        double tx = 0, ty = 0, tz = 0;
        boolean attract = false;
        if (d.attractor() != null && ev != null) {
            Vec3 center = scene.origin(ev, partial);
            Vec3 t = center == null ? null : scene.point(ev, center, p.basis, d.attractor(), partial);
            if (t != null) { tx = t.x - baseX; ty = t.y - baseY; tz = t.z - baseZ; attract = true; }
        }
        double cx = p.ex - baseX, cy = p.ey - baseY, cz = p.ez - baseZ;
        double ux = p.basis.ux, uy = p.basis.uy, uz = p.basis.uz;
        double decay = Math.exp(-d.drag() * h);
        double turbulence = d.turbulence();
        double omega = Math.toRadians(d.orbit()) * h, co = Math.cos(omega), so = Math.sin(omega);
        boolean collide = d.collision() != ParticleEmitter.Collision.NONE && level != null;
        double seconds = p.seconds;
        for (int i = 0; i < p.n; i++) {
            if ((p.flags[i] & 0x100) != 0) continue; // settled
            double x = p.px[i], y = p.py[i], z = p.pz[i], vx = p.vx[i], vy = p.vy[i], vz = p.vz[i];
            boolean dead = false;
            for (int s = 0; s < steps && !dead; s++) {
                double ax = p.ax, ay = p.ay, az = p.az;
                if (turbulence > 0) {
                    ParticleMath.turbulence(x, y, z, seconds + s * h, d.turbulenceFrequency(), turbulence, p.index * 1.7 + p.seed * 6.28, turb);
                    ax += turb[0]; ay += turb[1]; az += turb[2];
                }
                if (attract) {
                    double rx = tx - x, ry = ty - y, rz = tz - z, r = Math.sqrt(rx * rx + ry * ry + rz * rz);
                    if (r < .25 && d.attractStrength() > 0) { dead = true; break; }
                    double k = d.attractStrength() / Math.max(r, .25);
                    ax += rx * k; ay += ry * k; az += rz * k;
                }
                vx = vx * decay + ax * h; vy = vy * decay + ay * h; vz = vz * decay + az * h;
                double nx = x + vx * h, ny = y + vy * h, nz = z + vz * h;
                if (omega != 0) {
                    // Rotate the offset from the emitter point about its up axis (Rodrigues).
                    double rx = nx - cx, ry = ny - cy, rz = nz - cz, dot = rx * ux + ry * uy + rz * uz;
                    double kx = uy * rz - uz * ry, ky = uz * rx - ux * rz, kz = ux * ry - uy * rx;
                    nx = cx + rx * co + kx * so + ux * dot * (1 - co);
                    ny = cy + ry * co + ky * so + uy * dot * (1 - co);
                    nz = cz + rz * co + kz * so + uz * dot * (1 - co);
                }
                if (collide && collisionsLeft > 0) {
                    int r = collide(level, p, i, baseX, x, y, z, nx, ny, nz, vx, vy, vz, baseY, baseZ);
                    if (r != 0) {
                        // m6 holds the corrected position and velocity.
                        nx = m6[0]; ny = m6[1]; nz = m6[2]; vx = m6[3]; vy = m6[4]; vz = m6[5];
                        if (r == 2) { x = nx; y = ny; z = nz; break; }
                    }
                }
                x = nx; y = ny; z = nz;
            }
            if (dead) { p.life[i] = 0; continue; }
            p.px[i] = (float) x; p.py[i] = (float) y; p.pz[i] = (float) z;
            p.vx[i] = (float) vx; p.vy[i] = (float) vy; p.vz[i] = (float) vz;
        }
    }

    /**
     * Collision of one sub-step against block collision boxes (one block lookup when the particle enters a new
     * cell). Returns 0 (free), 1 (bounced) or 2 (settled); corrected state in {@code m6}.
     */
    private int collide(ClientLevel level, Pool p, int i, double baseX, double x, double y, double z, double nx, double ny,
                        double nz, double vx, double vy, double vz, double baseY, double baseZ) {
        int bx = (int) Math.floor(nx + baseX), by = (int) Math.floor(ny + baseY), bz = (int) Math.floor(nz + baseZ);
        int ox = (int) Math.floor(x + baseX), oy = (int) Math.floor(y + baseY), oz = (int) Math.floor(z + baseZ);
        if (bx == ox && by == oy && bz == oz && (p.flags[i] & 0x200) == 0) return 0;
        collisionsLeft--;
        stats.collisions++;
        cursor.set(bx, by, bz);
        var state = level.getBlockState(cursor);
        p.flags[i] &= ~0x200;
        if (state.isAir()) return 0;
        var shape = state.getCollisionShape(level, cursor);
        if (shape.isEmpty()) return 0;
        var box = shape.bounds();
        double lx = nx + baseX - bx, ly = ny + baseY - by, lz = nz + baseZ - bz;
        if (lx < box.minX || lx > box.maxX || ly < box.minY || ly > box.maxY || lz < box.minZ || lz > box.maxZ) {
            p.flags[i] |= 0x200; // inside a partial block's cell: keep checking while there
            return 0;
        }
        ParticleEmitter d = p.def;
        double rest = d.restitution();
        int bounces = (p.flags[i] & 0xff) + 1;
        boolean vertical = by != oy || (bx == ox && bz == oz);
        double cx = nx, cy = ny, cz = nz, cvx = vx, cvy = vy, cvz = vz;
        if (vertical) {
            cy = vy < 0 ? by + box.maxY + .01 - baseY : by + box.minY - .01 - baseY;
            cvy = -vy * rest;
            cvx = vx * .7; cvz = vz * .7;
        } else {
            if (bx != ox) { cx = x; cvx = -vx * rest; }
            if (bz != oz) { cz = z; cvz = -vz * rest; }
        }
        boolean settle = d.collision() == ParticleEmitter.Collision.SETTLE || bounces > d.maxBounces()
            || vertical && vy < 0 && Math.abs(cvy) < .6;
        m6[0] = cx; m6[1] = cy; m6[2] = cz;
        if (settle && vertical && vy < 0) {
            m6[3] = m6[4] = m6[5] = 0;
            p.flags[i] = (p.flags[i] & ~0xff) | 0x100 | Math.min(bounces, 255);
            return 2;
        }
        m6[3] = cvx; m6[4] = cvy; m6[5] = cvz;
        p.flags[i] = (p.flags[i] & ~0xff) | Math.min(bounces, 255);
        return 1;
    }

    /** Removes dead particles and refreshes the bounds (birth positions + reach for analytic emitters). */
    private void expire(Pool p, double nowAge) {
        double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX, maxX = Double.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
        for (int i = 0; i < p.n; ) {
            if (nowAge - p.born[i] >= p.life[i]) { p.remove(i); residentTotal--; continue; }
            float x = p.px[i], y = p.py[i], z = p.pz[i];
            if (x < minX) minX = x; if (x > maxX) maxX = x;
            if (y < minY) minY = y; if (y > maxY) maxY = y;
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z;
            i++;
        }
        if (p.n == 0) return;
        boolean world = p.def.space() == ParticleEmitter.Space.WORLD;
        double bx = world ? p.ox : p.ex, by = world ? p.oy : p.ey, bz = world ? p.oz : p.ez;
        p.minX = minX + bx; p.minY = minY + by; p.minZ = minZ + bz; p.maxX = maxX + bx; p.maxY = maxY + by; p.maxZ = maxZ + bz;
    }

    /** World light at the emitter, 0.12..1 (block light or sky light darkened by the time of day). */
    private float brightness(ClientLevel level, double x, double y, double z, float partial) {
        if (level == null) return 1;
        cursor.set(Math.floor(x), Math.floor(y), Math.floor(z));
        int packed = LevelRenderer.getLightColor(level, cursor);
        float block = LightTexture.block(packed) / 15f, sky = LightTexture.sky(packed) / 15f * level.getSkyDarken(partial);
        float l = Math.max(block, sky);
        return .12f + .88f * l * l;
    }

    // ------------------------------------------------------------------------------------------------ meshing

    /** Opens or continues a draw run of the shared lane; false when the particle run cap is reached. */
    interface Runs {
        boolean open(Trail.Blend gl, boolean depth, boolean pixel, String texture);
        void add(int quads, boolean bloom);
    }

    /**
     * Writes the allocated particles into the lane's buffer (camera-relative quads) in state order, opening runs
     * through {@code runs}; emitters with a look reserve one emission row each. Returns the quads written.
     */
    int build(BufferBuilder builder, TrailEmission emission, int bloomLevels, Runs runs, Vec3 cam, org.joml.Vector3f left,
              org.joml.Vector3f up, org.joml.Vector3f look) {
        long t0 = System.nanoTime();
        long alloc0 = allocated();
        if (visible.isEmpty()) return 0;
        List<Pool> order = new ArrayList<>(visible.size());
        for (Pool p : visible) if (p.drawCount > 0) order.add(p);
        order.sort(java.util.Comparator.<Pool>comparingInt(p -> glBlend(p.def, p.def.look() != null) == Trail.Blend.ADDITIVE ? 1 : 0)
            .thenComparing(p -> p.def.overlay())
            .thenComparing(p -> glBlend(p.def, p.def.look() != null))
            .thenComparing(p -> texture(p.def, p.def.look() != null))
            .thenComparing(p -> p.def.pixelated())
            .thenComparing(java.util.Comparator.comparingDouble((Pool p) -> p.distance).reversed()));
        int quads = 0, looks = 0;
        Sink sink = new Sink(builder);
        sink.rx = -left.x(); sink.ry = -left.y(); sink.rz = -left.z();
        sink.ux = up.x(); sink.uy = up.y(); sink.uz = up.z();
        sink.vx = look.x(); sink.vy = look.y(); sink.vz = look.z();
        String profile = limits.name();
        for (Pool p : order) {
            ParticleEmitter d = p.def;
            int row = 0;
            float bloom = 0, spread = 0;
            // A look over the row cap degrades to the cheap path (material first, never the particles themselves).
            Primitive tpl = d.look() != null && looks < limits.looks() && emission.reserve() > 0 ? d.look() : null;
            if (d.look() != null && tpl == null) stats.lookFallbacks++;
            if (!runs.open(glBlend(d, tpl != null), !d.overlay(), d.pixelated(), texture(d, tpl != null))) {
                stats.rejected += p.drawCount; stats.rejectedEmitters++;
                continue;
            }
            float glow = d.intensity() * (p.state == null ? 1 : p.state.intensity()) / 8f;
            if (tpl != null) {
                row = emission.reserve();
                Primitive.State ts = tpl.sample(p.sampler != null ? p.sampler : Timeline.empty(1).at(0));
                Emission pe = tpl.emission() != null ? tpl.emission() : NO_EMISSION;
                Emission.State es = pe.sample(p.sampler != null ? p.sampler : Timeline.empty(1).at(0));
                spread = Math.min(es.haloSpread(), EmissionMath.maxSpread(profile));
                bloom = bloomLevels > 0 ? es.bloom() : 0;
                emission.writeParticle(tpl, ts, pe, es, spread, bloom, 0, 1,
                    new EmissionRows.Context(EmissionRows.RADIAL, 0, 1, 0, 1, 0, p.seconds, p.seed, profile, p.sampler));
                glow = ts.intensity() / Primitive.MAX_INTENSITY;
                looks++;
                stats.rows++;
            }
            sink.row = row;
            int q = mesh(p, sink, cam, glow, tpl != null ? 1 + spread : 0);
            runs.add(q, bloom > 0);
            quads += q;
            stats.drawn += q;
        }
        stats.quads = quads;
        stats.meshMs = (System.nanoTime() - t0) / 1e6;
        stats.allocatedBytes += Math.max(0, allocated() - alloc0);
        return quads;
    }

    /** GL blend of an emitter's run: looks compose premultiplied like primitives. */
    static Trail.Blend glBlend(ParticleEmitter d, boolean look) {
        return look ? Trail.Blend.PREMULTIPLIED : d.blend();
    }

    static String texture(ParticleEmitter d, boolean look) {
        if (look) return d.look().texture() == null ? TrailFrame.WHITE_TEXTURE : d.look().texture();
        return d.texture() == null ? DEFAULT_TEXTURE : d.texture();
    }

    /** Vertex writer with the camera axes of the frame. */
    private static final class Sink {
        final BufferBuilder b;
        int row;
        double rx, ry, rz, ux, uy, uz, vx, vy, vz;
        Sink(BufferBuilder b) { this.b = b; }
        void vertex(double x, double y, double z, float u, float v, int argb, float across, float glow, float age) {
            b.addVertex((float) x, (float) y, (float) z).setUv(u, v).setColor(argb).setNormal(across, 0, glow)
                .setUv2(row, Math.round(age * 32767));
        }
    }

    /** Quads of one emitter: its allocated particles, decimated uniformly when over its share. */
    private int mesh(Pool p, Sink s, Vec3 cam, float glow, float radialExtent) {
        ParticleEmitter d = p.def;
        boolean world = d.space() == ParticleEmitter.Space.WORLD;
        double bx = (world ? p.ox : p.ex) - cam.x, by = (world ? p.oy : p.ey) - cam.y, bz = (world ? p.oz : p.ez) - cam.z;
        double nowAge = now - p.epoch;
        double stride = ParticleBudget.stride(p.n, p.drawCount);
        float sizeK = p.state == null ? 1 : p.state.size(), alphaK = p.state == null ? 1 : p.state.alpha();
        int[] colors = d.colors();
        boolean analytic = !p.integrated;
        Basis basis = p.basis;
        int columns = d.columns(), frames = d.frames();
        float cw = 1f / columns, ch = 1f / d.rows();
        float bright = d.lit() ? p.brightness : 1;
        int quads = 0;
        double fx = 0;
        for (int k = 0; k < p.drawCount; k++, fx += stride) {
            int i = (int) fx;
            if (i >= p.n) break;
            double ageT = nowAge - p.born[i];
            float a01 = (float) (ageT / p.life[i]);
            if (a01 < 0 || a01 >= 1) continue;
            double sec = ageT / 20.0;
            double x, y, z, vx, vy, vz;
            if (analytic) {
                ParticleMath.ballistic(sec, d.drag(), p.vx[i], p.vy[i], p.vz[i], p.ax, p.ay, p.az, m6);
                x = p.px[i] + m6[0]; y = p.py[i] + m6[1]; z = p.pz[i] + m6[2];
                vx = m6[3]; vy = m6[4]; vz = m6[5];
            } else {
                x = p.px[i]; y = p.py[i]; z = p.pz[i]; vx = p.vx[i]; vy = p.vy[i]; vz = p.vz[i];
            }
            int bits = p.bits[i];
            float v1 = (bits & 0x3ff) / 1023f, v2 = ((bits >>> 10) & 0x3ff) / 1023f, v3 = ((bits >>> 20) & 0x3ff) / 1023f;
            float size = ParticleMath.lerp(d.sizeMin(), d.sizeMax(), v1) * d.sizeCurve().at(a01) * sizeK;
            int c = Light.rampColor(colors, a01);
            float alpha = ((c >>> 24) / 255f) * d.alphaCurve().at(a01) * alphaK;
            if (alpha <= .004f || size <= 1e-4f) continue;
            int r = (c >> 16) & 255, g = (c >> 8) & 255, bl = c & 255;
            if (bright < 1) { r = (int) (r * bright); g = (int) (g * bright); bl = (int) (bl * bright); }
            int argb = (Math.clamp(Math.round(alpha * 255), 0, 255) << 24) | (r << 16) | (g << 8) | bl;
            double cx = bx + x, cy = by + y, cz = bz + z;
            // Quad axes a (half-width) and b (half-height).
            double ax, ay, az, qx, qy, qz;
            double rot = Math.toRadians(ParticleMath.lerp(d.rotationMin(), d.rotationMax(), v2)
                + ParticleMath.lerp(d.spinMin(), d.spinMax(), v3) * sec);
            double cs = Math.cos(rot), sn = Math.sin(rot);
            switch (d.facing()) {
                case VELOCITY -> {
                    double sp = Math.sqrt(vx * vx + vy * vy + vz * vz);
                    double dl = Math.sqrt(cx * cx + cy * cy + cz * cz);
                    double wx = dl > 1e-6 ? cx / dl : s.vx, wy = dl > 1e-6 ? cy / dl : s.vy, wz = dl > 1e-6 ? cz / dl : s.vz;
                    double dot = vx * wx + vy * wy + vz * wz;
                    double px = vx - dot * wx, py = vy - dot * wy, pz = vz - dot * wz, pl = Math.sqrt(px * px + py * py + pz * pz);
                    if (sp < 1e-4 || pl < 1e-4) {
                        ax = s.rx * size; ay = s.ry * size; az = s.rz * size; qx = s.ux * size; qy = s.uy * size; qz = s.uz * size;
                    } else {
                        double half = size + sp * d.stretch() * .5 * (pl / sp);
                        px /= pl; py /= pl; pz /= pl;
                        // a along the motion, q across it (in the view plane).
                        ax = px * half; ay = py * half; az = pz * half;
                        double tx = py * wz - pz * wy, ty = pz * wx - px * wz, tz = px * wy - py * wx;
                        qx = tx * size; qy = ty * size; qz = tz * size;
                    }
                }
                case FLAT -> {
                    double l0x = basis.lx, l0y = basis.ly, l0z = basis.lz, f0x = basis.fx, f0y = basis.fy, f0z = basis.fz;
                    ax = (l0x * cs + f0x * sn) * size; ay = (l0y * cs + f0y * sn) * size; az = (l0z * cs + f0z * sn) * size;
                    qx = (-l0x * sn + f0x * cs) * size; qy = (-l0y * sn + f0y * cs) * size; qz = (-l0z * sn + f0z * cs) * size;
                }
                case ORIENTED -> {
                    double l0x = basis.lx, l0y = basis.ly, l0z = basis.lz, u0x = basis.ux, u0y = basis.uy, u0z = basis.uz;
                    ax = (l0x * cs + u0x * sn) * size; ay = (l0y * cs + u0y * sn) * size; az = (l0z * cs + u0z * sn) * size;
                    qx = (-l0x * sn + u0x * cs) * size; qy = (-l0y * sn + u0y * cs) * size; qz = (-l0z * sn + u0z * cs) * size;
                }
                default -> {
                    ax = (s.rx * cs + s.ux * sn) * size; ay = (s.ry * cs + s.uy * sn) * size; az = (s.rz * cs + s.uz * sn) * size;
                    qx = (-s.rx * sn + s.ux * cs) * size; qy = (-s.ry * sn + s.uy * cs) * size; qz = (-s.rz * sn + s.uz * cs) * size;
                }
            }
            float u0, u1, w0, w1;
            if (radialExtent > 0) {
                float e = radialExtent;
                ax *= e; ay *= e; az *= e; qx *= e; qy *= e; qz *= e;
                u0 = -e; u1 = e; w0 = -e; w1 = e;
            } else {
                int f = ParticleMath.frame(d, a01, sec, (v1 * 7.13f + v2) % 1f);
                int col = f % columns, rowIndex = f / columns;
                u0 = col * cw; u1 = u0 + cw; w0 = rowIndex * ch; w1 = w0 + ch;
            }
            s.vertex(cx - ax - qx, cy - ay - qy, cz - az - qz, u0, w1, argb, -1, glow, a01);
            s.vertex(cx + ax - qx, cy + ay - qy, cz + az - qz, u1, w1, argb, -1, glow, a01);
            s.vertex(cx + ax + qx, cy + ay + qy, cz + az + qz, u1, w0, argb, 1, glow, a01);
            s.vertex(cx - ax + qx, cy - ay + qy, cz - az + qz, u0, w0, argb, 1, glow, a01);
            quads++;
        }
        return quads;
    }

    private static double sq(double v) { return v * v; }

    private static com.sun.management.ThreadMXBean threads() {
        try {
            var bean = java.lang.management.ManagementFactory.getThreadMXBean();
            if (bean instanceof com.sun.management.ThreadMXBean t && t.isThreadAllocatedMemorySupported()) {
                t.setThreadAllocatedMemoryEnabled(true);
                return t;
            }
        } catch (RuntimeException | Error ignored) {
            // Not available on this JVM: allocation counters stay 0.
        }
        return null;
    }

    private static long allocated() { return THREADS == null ? 0 : THREADS.getCurrentThreadAllocatedBytes(); }

    /** One-line summary (F7, tests). */
    String summary() {
        var s = stats;
        return "particles instances " + s.instances + " emitters " + s.emitters + " emitting " + s.emitting + " alive " + s.alive
            + " integrated " + s.integrated + " drawn " + s.drawn + " visibleEmitters " + s.visibleEmitters + " culledEmitters "
            + s.culledEmitters + " culledParticles " + s.culledParticles + " rejected " + s.rejected + " rejectedEmitters "
            + s.rejectedEmitters + " refused " + s.refused + " thinned " + s.thinned + " collisions " + s.collisions + " runs "
            + s.runs + " rows " + s.rows + " draining " + s.draining + " dormant " + s.dormant + " spawnedTotal " + s.spawnedTotal
            + " clearedTotal " + s.clearedTotal + " drainedTotal " + s.drainedTotal + " simulateUs " + Math.round(s.simulateMs * 1000)
            + " meshUs " + Math.round(s.meshMs * 1000) + " allocBytes " + s.allocatedBytes + " coverage "
            + String.format(java.util.Locale.ROOT, "%.2f", s.coverage) + " limits " + s.limits;
    }
}
