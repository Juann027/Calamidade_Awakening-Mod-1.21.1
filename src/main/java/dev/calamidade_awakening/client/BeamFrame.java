package dev.calamidade_awakening.client;

import cyou.rimuru.rimulib.mc1211.client.api.FxApi;
import dev.calamidade_awakening.api.BeamPathMath;
import dev.calamidade_awakening.api.EmissionMath;
import dev.calamidade_awakening.api.EnginePasses;
import dev.calamidade_awakening.api.v1.Beam;
import dev.calamidade_awakening.api.v1.BeamPath;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.config.ClientConfig;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/**
 * Beams of the current frame (0.9.0). Resolves the beams of every drawn instance (HERO first, then by weight), keeps
 * at most {@code Quality.beams} (16/48/128) and draws them all in the single engine pass "beams". The pass costs one
 * slot of the HERO budget when a drawn HERO effect has beams, otherwise one of the common budget.
 *
 * <p>0.16.5: {@link Beam#advanced() advanced} beams (path, flares, caps, retraction) become <em>path rows</em>: a
 * bounded polyline ({@link BeamPathMath}) in a second data texture, evaluated analytically by the same pass behind a
 * bounding sphere. Classic beams keep their exact 0.16.4 rows first; path rows follow. Strands and branches are extra
 * path rows admitted after every primary beam, in the same priority order, within the row cap and the per-frame point
 * budget ({@link BeamPathMath#pointBudget}); primary tessellation is scaled down before any primary is dropped.
 */
final class BeamFrame {
    static final String PROGRAM = "calamidade_awakening:beams";
    static final int TEXELS = 27, ROWS = 128;
    /** 0.16.5: header texels of a path row (count/length/flags, bounds, two flares, flare extras). */
    static final int PATH_HEADER = 5;
    /** 0.16.5: texels per row of the path texture. */
    static final int PATH_TEXELS = PATH_HEADER + BeamPath.MAX_POINTS;
    /** 0.16.1: entries of the longitudinal emission table (texels 11..18). */
    static final int ALONG = 8;
    /** An end closer than this to the camera (blocks) marks a beam attached to the viewer (its own laser). */
    static final double ATTACHED = 2.0;
    /** 0.16.5: path row flags (texel 0.w of the path texture). */
    static final int FLAT_START = 1, FLAT_END = 2, POINTED_START = 4, POINTED_END = 8, SECONDARY = 16;

    /**
     * One resolved beam: ends relative to the camera (end before the reveal), its state and the instance clock;
     * since 0.16.5 also the resolved via points (camera-relative, null without a path) and the 0.16.5 parameters.
     */
    record Resolved(StageScene.Sample sample, int index, Vec3 from, Vec3 to, Beam.State state, Vec3[] via, Beam.Shape shape) {
        Resolved(StageScene.Sample sample, int index, Vec3 from, Vec3 to, Beam.State state) {
            this(sample, index, from, to, state, null, null);
        }
        /** The beam definition. */
        Beam beam() { return sample.kind().beams().get(index); }
        /** End actually drawn (start + reveal × length), camera-relative. */
        Vec3 revealedEnd() { return from.add(to.subtract(from).scale(state.reveal())); }
        /** True for a 0.16.5 path row. */
        boolean advanced() { return shape != null; }
    }

    /** 0.16.5: one path row: the beam, which polyline (main, strand or branch), its scales and its points. */
    private static final class PathRow {
        Resolved r;
        int kind, sub, points;
        float widthScale = 1, gainScale = 1, length;
        final float[] pts = new float[BeamPath.MAX_POINTS * BeamPathMath.STRIDE];
        final double[] bound = new double[4];
    }

    private final StageScene scene;
    private final DataTexture texture = new DataTexture(TEXELS, ROWS);
    private final float[] data = new float[TEXELS * 4 * ROWS];
    private final DataTexture pathTexture = new DataTexture(PATH_TEXELS, ROWS);
    private final float[] pathData = new float[PATH_TEXELS * 4 * ROWS];
    private final BeamPathMath math = new BeamPathMath();
    private final BeamPathMath.Motion motion = new BeamPathMath.Motion();
    private final PathRow[] rowPool = new PathRow[ROWS];
    private final List<PathRow> pathRows = new ArrayList<>();
    private List<Resolved> beams = List.of();
    private final List<Resolved> classic = new ArrayList<>();
    private boolean heroNeeds, normalNeeds;
    /** 0.16.4: quality profile of the frame (material octaves and layers). */
    private String profile = "BALANCED";
    /** 0.16.5 diagnostics of the last frame (F7). */
    private int statPoints, statStrands, statBranches, statDropped, statScaled;

    BeamFrame(StageScene scene) {
        this.scene = scene;
        for (int i = 0; i < ROWS; i++) rowPool[i] = new PathRow();
    }

    /** Resolves the visible beams of the plan, in priority order, capped by the quality. */
    void collect(StageScene.Plan plan, Vec3 camera, float partial) {
        heroNeeds = normalNeeds = false;
        profile = plan.limits().name();
        scene.newFrame();
        List<List<Resolved>> perEffect = new ArrayList<>();
        for (StageScene.Sample sample : plan.effects()) {
            var list = sample.kind().beams();
            if (list.isEmpty()) continue;
            Vec3 center = camera.add(sample.relative());
            var sampler = sample.time().timeline();
            List<Resolved> resolved = new ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                Beam beam = list.get(i);
                Beam.State state = beam.sample(sampler, sample.opacity());
                if (!state.visible()) continue;
                Vec3 from = scene.point(sample.event(), center, sample.basis(), beam.from(), partial);
                Vec3 to = scene.point(sample.event(), center, sample.basis(), beam.to(), partial);
                if (from == null || to == null) continue;
                // 0.10.0: track offsets are in the instance frame (world axes without orientation).
                from = from.add(sample.turn(state.fromX(), state.fromY(), state.fromZ())).subtract(camera);
                to = to.add(sample.turn(state.toX(), state.toY(), state.toZ())).subtract(camera);
                if (from.distanceToSqr(to) < 1e-6) continue;
                if (!beam.advanced()) { resolved.add(new Resolved(sample, i, from, to, state)); continue; }
                // 0.16.5: via points follow anchors and sockets every frame; a missing entity hides the beam.
                Beam.Shape shape = beam.sampleShape(sampler);
                if (shape.retract() >= state.reveal() - 1e-4f) continue;
                BeamPath path = beam.path();
                Vec3[] via = null;
                if (path != null && path.viaCount() > 0) {
                    via = new Vec3[path.viaCount()];
                    boolean missing = false;
                    for (int v = 0; v < via.length && !missing; v++) {
                        Vec3 p = scene.point(sample.event(), center, sample.basis(), path.via(v), partial);
                        if (p == null) missing = true; else via[v] = p.subtract(camera);
                    }
                    if (missing) continue;
                }
                resolved.add(new Resolved(sample, i, from, to, state, via, shape));
            }
            if (resolved.isEmpty()) continue;
            perEffect.add(resolved);
            if (sample.kind().hero()) heroNeeds = true; else normalNeeds = true;
        }
        beams = EnginePasses.cap(perEffect, plan.limits().beams());
        buildPaths(Math.min(plan.limits().beams(), ROWS));
    }

    /** Beams kept this frame (camera-relative), for lights linked to beams and for F7. */
    List<Resolved> beams() { return beams; }

    /** Rows drawn this frame (classic beams + path rows, including strands and branches). */
    int rows() { return Math.min(classic.size() + pathRows.size(), ROWS); }

    boolean heroNeeds() { return heroNeeds; }
    boolean normalNeeds() { return normalNeeds; }

    /** 0.16.5: F7 line values: path rows, points, strands, branches, dropped secondaries, scaled primaries. */
    int[] pathStats() {
        return new int[] {pathRows.size(), statPoints, statStrands, statBranches, statDropped, statScaled};
    }

    // ------------------------------------------------------------------------------------------- 0.16.5 paths

    /** Pixels per radian of the current view (projected-size LOD). */
    private static double pixelsPerRadian() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        double fov = Math.toRadians(Math.clamp(mc.options.fov().get(), 30, 110));
        return Math.max(1, mc.getWindow().getHeight()) / fov;
    }

    /** Splits the kept beams into classic rows and path rows; tessellates, budgets and adds strands and branches. */
    private void buildPaths(int rowCap) {
        classic.clear();
        pathRows.clear();
        statPoints = statStrands = statBranches = statDropped = statScaled = 0;
        List<Resolved> primaries = new ArrayList<>();
        for (Resolved r : beams) if (r.advanced()) primaries.add(r); else classic.add(r);
        if (primaries.isEmpty()) return;
        double ppr = pixelsPerRadian();
        List<BeamPathMath.Request> requests = new ArrayList<>(primaries.size());
        for (Resolved r : primaries) {
            BeamPath path = r.beam().path();
            control(r);
            int strands = path == null ? 0 : BeamPathMath.strandsAllowed(profile, path.strands());
            int branches = path == null || r.shape().branchGrowth() <= 0 ? 0 : BeamPathMath.branchesAllowed(profile, path.branches());
            if (path != null) statDropped += path.strands() - strands + (r.shape().branchGrowth() > 0 ? path.branches() - branches : 0);
            requests.add(new BeamPathMath.Request(points(r, ppr), path == null || path.kind() == BeamPath.Kind.STRAIGHT ? 2 : 4,
                strands, branches));
        }
        var plan = BeamPathMath.plan(requests, Math.min(rowCap - classic.size(), ROWS - classic.size()), BeamPathMath.pointBudget(profile));
        statScaled = plan.scaled();
        statDropped += plan.dropped();
        for (int i = 0; i < primaries.size(); i++) {
            if (plan.points()[i] <= 0) continue;
            Resolved r = primaries.get(i);
            PathRow row = rowPool[pathRows.size()];
            row.r = r; row.kind = 0; row.sub = 0; row.widthScale = 1; row.gainScale = 1;
            control(r);
            row.points = math.main(pathOf(r), motion(r), r.shape().retract(), r.state().reveal(), plan.points()[i], row.pts, 0);
            row.length = (float) math.length();
            statPoints += row.points;
            pathRows.add(row);
        }
        // Secondary rows, in the same priority order (HERO first).
        for (int i = 0; i < primaries.size(); i++) {
            int strands = plan.strands()[i], branches = plan.branches()[i];
            if (strands + branches == 0) continue;
            Resolved r = primaries.get(i);
            BeamPath path = r.beam().path();
            control(r);
            math.main(path, motion(r), r.shape().retract(), r.state().reveal(), plan.points()[i], scratch, 0);
            for (int k = 0; k < strands && pathRows.size() < ROWS; k++) {
                PathRow row = rowPool[pathRows.size()];
                row.r = r; row.kind = 1; row.sub = k; row.widthScale = path.strandWidth(); row.gainScale = path.strandIntensity();
                row.points = math.strand(path, k, path.strands(), r.shape().strandSpread(), r.sample().age(), row.pts, 0);
                row.length = (float) math.length();
                statPoints += row.points; statStrands++;
                pathRows.add(row);
            }
            for (int k = 0; k < branches && pathRows.size() < ROWS; k++) {
                PathRow row = rowPool[pathRows.size()];
                int pts = math.branch(path, k, r.shape().branchGrowth(), r.sample().age(), seed(r), row.pts, 0);
                if (pts == 0) continue;
                row.r = r; row.kind = 2; row.sub = k; row.widthScale = path.branchWidth(); row.gainScale = path.branchIntensity();
                row.points = pts;
                row.length = (float) math.length();
                statPoints += pts; statBranches++;
                pathRows.add(row);
            }
        }
    }

    private final float[] scratch = new float[BeamPath.MAX_POINTS * BeamPathMath.STRIDE];
    private final double[] ctrl = new double[(BeamPath.MAX_VIA + 2) * 3];
    private final double[] fallback = new double[3];

    /** Builds the base shape of a path row's beam (control points camera-relative). */
    private void control(Resolved r) {
        BeamPath path = r.beam().path();
        int c = 0;
        c = put3(c, r.from());
        if (r.via() != null) for (Vec3 v : r.via()) c = put3(c, v);
        c = put3(c, r.to());
        Vec3 fwd = r.sample().turn(0, 0, 1);
        fallback[0] = fwd.x; fallback[1] = fwd.y; fallback[2] = fwd.z;
        float amount = r.shape().pathAmount();
        BeamPath.Kind kind = path == null ? BeamPath.Kind.STRAIGHT : path.kind();
        math.control(kind, ctrl, c / 3, path == null ? 0 : path.bendUp() * amount, path == null ? 0 : path.bendSide() * amount, fallback);
    }

    private int put3(int c, Vec3 v) { ctrl[c] = v.x; ctrl[c + 1] = v.y; ctrl[c + 2] = v.z; return c + 3; }

    /** The path of a row's beam, or a straight path for beams that only use flares, caps or retraction. */
    private static BeamPath pathOf(Resolved r) { return r.beam().path() != null ? r.beam().path() : STRAIGHT; }
    private static final BeamPath STRAIGHT = BeamPath.straight().build();

    /** Adaptive points of a primary (after {@link #control}). */
    private int points(Resolved r, double ppr) {
        Beam.State s = r.state();
        double span = s.reveal() - r.shape().retract();
        double dist = Math.max(.5, Math.min(Math.min(r.from().length(), r.to().length()), r.from().add(r.to()).scale(.5).length()));
        double pixels = math.length() * span / dist * ppr;
        int controls = 2 + (r.via() == null ? 0 : r.via().length);
        return math.adaptivePoints(pathOf(r), controls, span, r.shape().pathAmount(), s.waveAmplitude(), s.waveLength(),
            s.noise(), pixels, profile);
    }

    private BeamPathMath.Motion motion(Resolved r) {
        Beam.State s = r.state();
        double age = r.sample().age();
        motion.amount = r.shape().pathAmount();
        motion.waveAmplitude = s.waveAmplitude(); motion.waveLength = s.waveLength();
        motion.waveTravel = (float) (age * s.waveSpeed());
        motion.noise = s.noise();
        motion.ticks = age;
        motion.seed = seed(r);
        return motion;
    }

    private static double seed(Resolved r) { return r.sample().seed() * 1013.0 + r.index() * 7.31; }

    // ------------------------------------------------------------------------------------------- upload

    /** Uploads the beams and queues the pass. Call only when the pass was paid for. */
    void queue(FxApi.Frame frame) {
        int classicCount = Math.min(classic.size(), ROWS);
        int count = Math.min(classicCount + pathRows.size(), ROWS);
        float access = ClientConfig.screenEffects();
        int k = 0;
        for (int i = 0; i < classicCount; i++) k = classicRow(k, classic.get(i), access);
        for (int i = classicCount; i < count; i++) k = pathRow(k, i, pathRows.get(i - classicCount), access);
        int id = texture.upload(data, count);
        // The path texture is only uploaded when a path row exists; otherwise the classic texture stands in (never read).
        int pathId = count > classicCount ? pathTexture.upload(pathData, count) : id;
        final int first = classicCount;
        frame.pass(PROGRAM, u -> {
            u.glTexture("CaBeamData", id);
            u.glTexture("CaBeamPath", pathId);
            u.f4("CaBeamInfo", count, first, 0, 0);
        });
    }

    /** The exact 0.16.4 row of a classic beam. */
    private int classicRow(int k, Resolved r, float access) {
        Beam.State s = r.state();
        float gain = s.intensity() * s.weight();
        float realAge = (float) r.sample().age();
        // 0: start, core half width
        k = put(k, (float) r.from().x, (float) r.from().y, (float) r.from().z, s.coreWidth() * .5f);
        // 1: end before the reveal, halo half width
        k = put(k, (float) r.to().x, (float) r.to().y, (float) r.to().z, s.haloWidth() * .5f);
        // 2: core color × gain, reveal
        k = put(k, red(s.coreColor()) * gain, green(s.coreColor()) * gain, blue(s.coreColor()) * gain, s.reveal());
        // 3: halo color × gain × screen-effects intensity, pulse count
        float halo = gain * access;
        k = put(k, red(s.haloColor()) * halo, green(s.haloColor()) * halo, blue(s.haloColor()) * halo, s.pulses());
        // 4: pulse travel (blocks), pulse length, pulse gain (screen-effects intensity), noise time
        k = put(k, realAge * s.pulseSpeed(), s.pulseSize(), access,
            realAge / 20f + r.sample().seed() * 37f + r.index() * 5.3f);
        // 5: wave amplitude, wavelength, wave travel (blocks), noise amplitude
        k = put(k, s.waveAmplitude(), s.waveLength(), realAge * s.waveSpeed(), s.noise());
        // 6: attached to the viewer (an end within 2 blocks of the camera): the shader caps the angular width
        boolean attached = r.from().length() < ATTACHED || r.revealedEnd().length() < ATTACHED;
        Emission em = r.beam().emission();
        Emission.State es = em == null ? null : em.sample(r.sample().time().timeline());
        // 6: attached, emissive (0.16.1), backdrop darkening (0.16.1), extended emission texels 19..26 (0.16.4)
        boolean ext = em != null && em.extended();
        k = put(k, attached ? 1 : 0, em != null ? 1 : 0, es == null ? 0 : es.backdrop() * s.weight(), ext ? 1 : 0);
        return em == null ? k + (TEXELS - 7) * 4 : emission(k, r, em, es, gain, access);
    }

    /**
     * 0.16.5: a path row. Texels 0..26 as a classic row (start = first point, end = last point, widths × the row scale,
     * colors × the row gain; wave and noise are already in the points), plus the path texture: 0 point count, full
     * length (blocks), -, flags; 1 bounding sphere (center, radius); 2 start flare (rgb, size); 3 end flare; 4 rays +
     * sharpness of both flares, their angles (radians); 5.. the points (xyz, packed width and arc fraction).
     */
    private int pathRow(int k, int index, PathRow row, float access) {
        Resolved r = row.r;
        Beam beam = r.beam();
        Beam.State s = r.state();
        float gain = s.intensity() * s.weight() * row.gainScale;
        float realAge = (float) r.sample().age();
        int n = row.points;
        float[] p = row.pts;
        int last = (n - 1) * BeamPathMath.STRIDE;
        float core = s.coreWidth() * .5f * row.widthScale, halo = s.haloWidth() * .5f * row.widthScale;
        boolean main = row.kind == 0;
        k = put(k, p[0], p[1], p[2], core);
        k = put(k, p[last], p[last + 1], p[last + 2], halo);
        k = put(k, red(s.coreColor()) * gain, green(s.coreColor()) * gain, blue(s.coreColor()) * gain, main ? s.reveal() : 1);
        float haloGain = gain * access;
        k = put(k, red(s.haloColor()) * haloGain, green(s.haloColor()) * haloGain, blue(s.haloColor()) * haloGain, s.pulses());
        k = put(k, realAge * s.pulseSpeed(), s.pulseSize(), access, realAge / 20f + r.sample().seed() * 37f + r.index() * 5.3f);
        k = put(k, 0, 1, 0, 0);
        double startLen = Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
        double endLen = Math.sqrt(p[last] * p[last] + p[last + 1] * p[last + 1] + p[last + 2] * p[last + 2]);
        boolean attached = main && (startLen < ATTACHED || endLen < ATTACHED);
        Emission em = beam.emission();
        Emission.State es = em == null ? null : em.sample(r.sample().time().timeline());
        boolean ext = em != null && em.extended();
        k = put(k, attached ? 1 : 0, em != null ? 1 : 0, es == null ? 0 : es.backdrop() * s.weight() * row.gainScale, ext ? 1 : 0);
        k = em == null ? k + (TEXELS - 7) * 4 : emission(k, r, em, es, gain, access);
        // Path texture.
        int q = index * PATH_TEXELS * 4;
        int flags = row.kind != 0 ? SECONDARY : 0;
        // Branches taper through their own point widths (they share one arc fraction): no caps.
        if (row.kind != 2) flags |= cap(beam.startCap(), FLAT_START, POINTED_START) | cap(beam.endCap(), FLAT_END, POINTED_END);
        float spread = es == null ? 0 : Math.min(es.haloSpread(), EmissionMath.maxSpread(profile));
        float maxW = 1;
        for (int i = 0; i < n; i++) maxW = Math.max(maxW, BeamPathMath.unpackWidth(p[i * BeamPathMath.STRIDE + 3]));
        double reach = Math.max(halo * (1 + spread) * 5, core * 5) * maxW + .05;
        float sf = main && beam.startFlare() != null ? beam.startFlare().size() * 2.6f : 0;
        float ef = main && beam.endFlare() != null ? beam.endFlare().size() * 2.6f : 0;
        reach = Math.max(reach, Math.max(sf, ef));
        BeamPathMath.bounds(p, 0, n, reach, row.bound);
        q = putP(q, n, row.length, 0, flags);
        q = putP(q, (float) row.bound[0], (float) row.bound[1], (float) row.bound[2], (float) row.bound[3]);
        double seconds = realAge / 20.0;
        q = flare(q, main ? beam.startFlare() : null, r.shape().flareStart() * s.weight() * access, em != null);
        q = flare(q, main ? beam.endFlare() : null, r.shape().flareEnd() * s.weight() * access, em != null);
        Beam.Flare a = beam.startFlare(), b = beam.endFlare();
        q = putP(q, a == null ? 0 : a.rays() + .99f * a.sharpness(), b == null ? 0 : b.rays() + .99f * b.sharpness(),
            a == null ? 0 : (float) ((seconds * a.spin() % 1) * Math.PI * 2), b == null ? 0 : (float) ((seconds * b.spin() % 1) * Math.PI * 2));
        System.arraycopy(p, 0, pathData, q, n * BeamPathMath.STRIDE);
        return k;
    }

    private static int cap(Beam.Cap cap, int flat, int pointed) {
        return cap == Beam.Cap.FLAT ? flat : cap == Beam.Cap.POINTED ? pointed : 0;
    }

    private int flare(int q, Beam.Flare f, float mult, boolean linear) {
        if (f == null || mult <= 0) return putP(q, 0, 0, 0, 0);
        float g = f.intensity() * mult;
        if (linear) {
            Emission.linear(f.color(), c);
            return putP(q, c[0] * g, c[1] * g, c[2] * g, f.size());
        }
        return putP(q, red(f.color()) * g, green(f.color()) * g, blue(f.color()) * g, f.size());
    }

    private int putP(int q, float x, float y, float z, float w) {
        pathData[q] = x; pathData[q + 1] = y; pathData[q + 2] = z; pathData[q + 3] = w;
        return q + 4;
    }

    /**
     * 0.16.1 (extended in 0.16.4): emission texels 7..26 of a beam: 7 core × intensity, core fraction; 8 inner halo, spread; 9 outer
     * halo, white-hot; 10 body, -, codes, -; 11..18 longitudinal tint × intensity (start to end).
     */
    private int emission(int k, Resolved r, Emission em, Emission.State es, float gain, float access) {
        Beam.State s = r.state();
        float g = gain * es.gain();
        float halo = g * access;
        float coreFraction = s.haloWidth() > 1e-4f ? Math.clamp(s.coreWidth() / s.haloWidth(), 0f, 1f) : 1f;
        Emission.linear(em.coreColor(), c);
        k = put(k, c[0] * es.coreIntensity() * g, c[1] * es.coreIntensity() * g, c[2] * es.coreIntensity() * g, coreFraction);
        Emission.linear(em.haloInner(), c);
        k = put(k, c[0] * es.haloIntensity() * halo, c[1] * es.haloIntensity() * halo, c[2] * es.haloIntensity() * halo, es.haloSpread());
        Emission.linear(em.haloOuter(), c);
        k = put(k, c[0] * es.haloIntensity() * halo, c[1] * es.haloIntensity() * halo, c[2] * es.haloIntensity() * halo, es.whiteHot());
        Emission.linear(s.haloColor(), c);
        float body = es.body() * halo;
        k = put(k, c[0] * body, c[1] * body, c[2] * body, EmissionMath.codes(em, 0));
        var along = em.along();
        for (int i = 0; i < ALONG; i++) {
            float t = i / (ALONG - 1f);
            em.gradientLinear(t, c);
            k = put(k, c[0], c[1], c[2], along == null ? 1 : Math.max(0, along.at(t)));
        }
        if (!em.extended()) return k + 8 * 4;
        // 0.16.4: 19 rim × intensity, rim width; 20 heat, material flag, flicker (multiplies the whole emission); 21..26 the material (EnergyMaterialMath.pack).
        var material = em.material();
        var timeline = r.sample().time().timeline();
        double seconds = r.sample().age() / 20.0;
        float seed = r.sample().seed() + r.index() * .137f;
        float flicker = 1;
        dev.calamidade_awakening.api.v1.EnergyMaterial.State ms = null;
        if (material != null) {
            ms = material.sample(timeline);
            flicker = material.flickerAt(ms.flicker(), seconds, seed);
        }
        Emission.linear(em.rimColor(), c);
        float rim = es.rim() * g;
        k = put(k, c[0] * rim, c[1] * rim, c[2] * rim, em.rimWidth());
        k = put(k, es.heat(), material != null ? 1 : 0, flicker, 0);
        if (material == null) return k + dev.calamidade_awakening.api.EnergyMaterialMath.TEXELS * 4;
        return dev.calamidade_awakening.api.EnergyMaterialMath.pack(material, ms, seconds, seed, g,
            dev.calamidade_awakening.api.EnergyMaterialMath.layers(profile),
            dev.calamidade_awakening.api.EnergyMaterialMath.octaves(profile), data, k);
    }

    private final float[] c = new float[3];

    private int put(int k, float x, float y, float z, float w) {
        data[k] = x; data[k + 1] = y; data[k + 2] = z; data[k + 3] = w;
        return k + 4;
    }

    static float red(int argb) { return ((argb >> 16) & 255) / 255f; }
    static float green(int argb) { return ((argb >> 8) & 255) / 255f; }
    static float blue(int argb) { return (argb & 255) / 255f; }

    /** Pays for this frame's pass from the right pool. */
    EnginePasses.Pool pay(dev.calamidade_awakening.api.PassBudget budget) {
        return beams.isEmpty() ? EnginePasses.Pool.NONE : EnginePasses.pay(budget, heroNeeds, normalNeeds);
    }

    // ------------------------------------------------------------------------------------------- lights

    /**
     * 0.16.5: the visible span of an advanced beam as {@code pieces + 1} points (world space) for {@code Light.along}:
     * the main path without strands or branches, evaluated with {@code math}. Returns the points written into
     * {@code out} (xyz each), or 0 when the beam or a via point cannot be resolved.
     */
    static int lightPoints(StageScene scene, BeamPathMath math, StageScene.Sample sample, Vec3 center, Beam beam,
                           Beam.State bs, Vec3 from, Vec3 to, int pieces, float partial, double[] out) {
        Beam.Shape shape = beam.sampleShape(sample.time().timeline());
        if (shape.retract() >= bs.reveal() - 1e-4f) return 0;
        BeamPath path = beam.path() != null ? beam.path() : STRAIGHT;
        double[] pts = new double[(path.viaCount() + 2) * 3];
        int c = 0;
        pts[c++] = from.x; pts[c++] = from.y; pts[c++] = from.z;
        for (int v = 0; v < path.viaCount(); v++) {
            Vec3 p = scene.point(sample.event(), center, sample.basis(), path.via(v), partial);
            if (p == null) return 0;
            pts[c++] = p.x; pts[c++] = p.y; pts[c++] = p.z;
        }
        pts[c++] = to.x; pts[c++] = to.y; pts[c++] = to.z;
        Vec3 fwd = sample.turn(0, 0, 1);
        float amount = shape.pathAmount();
        math.control(path.kind(), pts, c / 3, path.bendUp() * amount, path.bendSide() * amount, new double[] {fwd.x, fwd.y, fwd.z});
        int n = Math.clamp(pieces + 1, 2, 9);
        // The light follows the base shape and the slow modifiers; jitter and noise would make it crawl.
        double[] p = new double[3];
        for (int i = 0; i < n; i++) {
            double s = shape.retract() + (bs.reveal() - shape.retract()) * i / (n - 1.0);
            math.base(s, p);
            out[i * 3] = p[0]; out[i * 3 + 1] = p[1]; out[i * 3 + 2] = p[2];
        }
        return n;
    }

    void releaseData() {
        texture.release();
        pathTexture.release();
    }
}
