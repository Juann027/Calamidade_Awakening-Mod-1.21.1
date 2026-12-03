package dev.calamidade_awakening;

import dev.calamidade_awakening.api.DecalMath;
import dev.calamidade_awakening.api.DecalReceivers;
import dev.calamidade_awakening.api.v1.Decal;
import dev.calamidade_awakening.api.v1.EnergyMaterial;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Decal & Surface FX 0.16.7: the Decal API (validation, states, tracks, lifetime fields), the decal frame (ground, wall,
 * ceiling, rotation, SPAN), projection weights (box, depth, normal filter, footprint, foreground rejection), the life
 * envelope (fade, lifetime, sustained, persistence, cooling), admission (HERO and priority first, caps, bounded overlap)
 * receiver masks (surface-locked decals: entities and later blocks occlude without receiving, destroyed receivers
 * are invalidated, progressive fronts acquire exposed walls, projected mode) and the GLSL mirror and shader wiring (no decal code runs without decals). Pure; part of checkBudget, also alone
 * through {@code ./gradlew testDecals}.
 */
public final class DecalCheck {
    private DecalCheck() {}
    private static int passed;

    public static void main(String[] args) {
        run();
        System.out.println("testDecals: " + passed + " checks passed");
    }

    static void run() {
        group("api", DecalCheck::api);
        group("frame", DecalCheck::frame);
        group("projection", DecalCheck::projection);
        group("life", DecalCheck::life);
        group("admission", DecalCheck::admission);
        group("receivers", DecalCheck::receivers);
        group("glsl", DecalCheck::glsl);
    }

    private static void group(String name, Runnable body) {
        int before = passed;
        body.run();
        System.out.println("PASS decal." + name + " (" + (passed - before) + " checks)");
    }

    // ---------------------------------------------------------------- API

    private static void api() {
        Decal g = Decal.ground(Point.center(), 6).pattern(Decal.Pattern.SCORCH).color(0xff120c08).glow(0xffff7020, 2.5f)
            .cooling(160, 0xff6a1004).startAt("impact").fade(4, 120).persist(800).build();
        require(g.kind() == Decal.Kind.AT && g.round() && g.pitch() == 90, "ground: AT, round, flat");
        require(g.width() == 6 && g.length() == 6 && g.depth() == 2, "ground: radius and default depth");
        require(g.glows() && g.persist() == 800 && g.cooling() == 160 && "impact".equals(g.startMarker()), "lifetime fields");
        Decal w = Decal.wall(Point.center(0, 2, 4), 4, 2).build();
        require(w.yaw() == 180 && w.pitch() == 0 && w.width() == 2 && w.length() == 1 && !w.round(), "wall faces back");
        require(Decal.ceiling(Point.center(0, 5, 0), 3).build().pitch() == -90, "ceiling faces down");
        Decal s = Decal.span(Point.center(), Point.center(0, 0, 10), 1.5f).pattern(Decal.Pattern.SLASH).build();
        require(s.kind() == Decal.Kind.SPAN && s.to() != null && Math.abs(s.width() - .75f) < 1e-6, "span width");
        require(!Decal.ground(Point.center(), 1).build().glows(), "no glow by default (never a light)");
        Decal tex = Decal.ground(Point.center(), 2).texture("ns:textures/decal/rune.png").build();
        require(tex.pattern() == Decal.Pattern.TEXTURE, "texture selects the TEXTURE pattern");
        Decal mask = Decal.ground(Point.center(), 2).pattern(Decal.Pattern.FROST).texture("ns:textures/a.png").build();
        require(mask.pattern() == Decal.Pattern.FROST, "texture over another pattern is a mask");
        fails(() -> Decal.ground(Point.center(), 0).build(), "zero radius");
        fails(() -> Decal.ground(Point.center(), Decal.MAX_SIZE + 1).build(), "too large");
        fails(() -> Decal.ground(Point.center(), 1).depth(0).build(), "zero depth");
        fails(() -> Decal.ground(Point.center(), 1).normalFilter(1.5f).build(), "normal filter > 1");
        fails(() -> Decal.ground(Point.center(), 1).pattern(Decal.Pattern.TEXTURE).build(), "TEXTURE without texture");
        fails(() -> Decal.ground(Point.center(), 1).texture("bad").build(), "texture location");
        fails(() -> Decal.ground(Point.center(), 1).lifetime(20).fade(15, 15).build(), "fades longer than the lifetime");
        fails(() -> Decal.ground(Point.center(), 1).lifetime(Decal.MAX_LIFETIME + 1).build(), "unbounded lifetime");
        fails(() -> Decal.ground(Point.center(), 1).persist(Decal.MAX_LIFETIME + 1).build(), "unbounded persistence");
        fails(() -> Decal.ground(Point.center(), 1).persist(0).build(), "persist 0");
        fails(() -> Decal.ground(Point.center(), 1).orientation(0, 120).build(), "pitch range");
        fails(() -> Decal.ground(Point.center(), 1).track(Decal.Param.SIZE, "a").track(Decal.Param.SIZE, "b").build(), "double track");
        fails(() -> Decal.ground(Point.center(), 1).frames(1, 10).build(), "one frame");
        Timeline t = Timeline.builder(200).marker("impact", 20).phase("burn", 20, 200, 4, 40)
            .track("grow", keyframe(20, .2f), keyframe(60, 1)).track("draw", keyframe(0, 0), keyframe(40, 1)).build();
        Decal tracked = Decal.ground(Point.center(), 4).weightPhase("burn").startAt("impact")
            .track(Decal.Param.SIZE, "grow").track(Decal.Param.REVEAL, "draw").colorRamp(0xffffffff, 0xff000000)
            .material(EnergyMaterial.runic().build()).build();
        tracked.validate(t);
        require(tracked.start(t) == 20, "start marker resolves to its tick");
        require(Decal.ground(Point.center(), 1).startAt(35).build().start(t) == 35, "start tick");
        fails(() -> Decal.ground(Point.center(), 1).track(Decal.Param.SIZE, "missing").build().validate(t), "unknown track");
        fails(() -> Decal.ground(Point.center(), 1).weightPhase("missing").build().validate(t), "unknown phase");
        fails(() -> Decal.ground(Point.center(), 1).startAt("missing").build().validate(t), "unknown marker");
        fails(() -> Decal.ground(Point.center(), 1).startAt("impact").build().validate(null), "marker without timeline");
        Decal.State st = tracked.sample(t.at(40), 1);
        require(Math.abs(st.reveal() - 1) < 1e-6 && st.size() > .2f && st.size() < 1, "tracks sampled (reveal, size)");
        Decal.State early = tracked.sample(t.at(10), 0);
        require(early.weight() == 0 && !early.visible(), "phase weight 0 before the phase");
        Decal spin = Decal.ground(Point.center(), 1).roll(10).spin(90).uvScroll(1, -2).build();
        Decal.State sp = spin.sample(t.at(0), 2);
        require(Math.abs(sp.rotation() - 190) < 1e-4 && Math.abs(sp.uOffset() - 2) < 1e-5 && Math.abs(sp.vOffset() + 4) < 1e-5,
            "spin and scroll follow the decal clock");
        require(Decal.Param.ALPHA.clamp(3) == 1 && Decal.Param.SIZE.clamp(Float.NaN) == 0, "param clamps");
        require(Decal.Pattern.values().length == 9 && Decal.Blend.values().length == 3, "pattern and blend sets (shader codes)");
    }

    // ---------------------------------------------------------------- frame

    private static void frame() {
        double[] l = {1, 0, 0}, u = {0, 1, 0}, f = {0, 0, 1};
        double[] n = new double[3], t = new double[3], w = new double[3];
        DecalMath.axes(l, u, f, 0, 90, 0, n, t, w);
        require(close(n, 0, 1, 0) && close(t, 0, 0, 1) && close(w, -1, 0, 0), "ground: normal up, image up forward, right = -left");
        orthonormal(n, t, w, "ground");
        DecalMath.axes(l, u, f, 180, 0, 180, n, t, w);
        require(close(n, 0, 0, -1) && close(t, 0, 1, 0), "wall: normal back to the caster, image upright");
        orthonormal(n, t, w, "wall");
        require(Math.abs(DecalMath.dot3(cross(w, t), n) - 1) < 1e-9, "wall image not mirrored (right × up = normal)");
        DecalMath.axes(l, u, f, 0, -90, 0, n, t, w);
        require(close(n, 0, -1, 0), "ceiling: normal down");
        orthonormal(n, t, w, "ceiling");
        DecalMath.axes(l, u, f, 0, 90, 90, n, t, w);
        require(close(n, 0, 1, 0) && close(w, 0, 0, 1), "rotation turns the image around the normal");
        // An oblique instance frame (yaw 37, pitch 20 of the instance) keeps the frame orthonormal.
        double a = Math.toRadians(37), b = Math.toRadians(20);
        double[] f2 = {Math.sin(a) * Math.cos(b), -Math.sin(b), Math.cos(a) * Math.cos(b)};
        double[] u2 = {Math.sin(a) * Math.sin(b), Math.cos(b), Math.cos(a) * Math.sin(b)};
        double[] l2 = cross(u2, f2);
        DecalMath.axes(l2, u2, f2, 25, 60, 33, n, t, w);
        orthonormal(n, t, w, "oblique");
        // SPAN: the length follows the segment on the plane, the normal stays up.
        DecalMath.axes(l, u, f, 0, 90, 0, n, t, w);
        double[] c = new double[3];
        double half = DecalMath.span(new double[] {0, 0, 0}, new double[] {6, 3, 8}, n, t, w, c);
        require(Math.abs(half - 5) < 1e-9 && close(t, .6, 0, .8) && close(c, 3, 1.5, 4), "span: plane length, center");
        orthonormal(n, t, w, "span");
        require(DecalMath.span(new double[] {0, 0, 0}, new double[] {0, 5, 0}, n, t, w, c) < 0, "span along the normal is refused");
        require(Math.abs(DecalMath.boundingRadius(3, 4, 12) - 13) < 1e-9, "bounding sphere");
    }

    // ---------------------------------------------------------------- projection

    private static void projection() {
        float filter = .35f;
        require(DecalMath.coverage(0, 0, 0, 4, 4, 2, .25f, true, 1, filter) == 1, "center of a flat surface: full");
        require(DecalMath.coverage(4.1f, 0, 0, 4, 4, 2, .25f, true, 1, filter) == 0, "outside the footprint");
        require(DecalMath.coverage(3, 3, 0, 4, 4, 2, .25f, true, 1, filter) == 0, "round: outside the ellipse corner");
        require(DecalMath.coverage(3, 3, 0, 4, 4, 2, .25f, false, 1, filter) > 0, "rectangle keeps the corner");
        require(DecalMath.coverage(0, 0, 2.01f, 4, 4, 2, .25f, true, 1, filter) == 0, "beyond the depth: foreground untouched");
        require(DecalMath.coverage(0, 0, -2.01f, 4, 4, 2, .25f, true, 1, filter) == 0, "below the depth: unrelated surface untouched");
        float deep = DecalMath.coverage(0, 0, 1.6f, 4, 4, 2, .25f, true, 1, filter);
        require(deep > 0 && deep < 1, "depth fades over its last 40 %");
        require(DecalMath.coverage(0, 0, 0, 4, 4, 2, .25f, true, .2f, filter) == 0, "steep face below the filter: rejected (no stretching)");
        require(DecalMath.coverage(0, 0, 0, 4, 4, 2, .25f, true, -1, 0) == 0, "back faces never receive it");
        float graze = DecalMath.coverage(0, 0, 0, 4, 4, 2, .25f, true, .42f, filter);
        require(graze > 0 && graze < 1, "grazing faces fade");
        require(DecalMath.coverage(0, 0, 0, 4, 4, 2, .25f, true, .05f, 0) > 0, "filter 0 accepts rough terrain");
        float edge = DecalMath.coverage(3.8f, 0, 0, 4, 4, 2, .25f, true, 1, filter);
        require(edge > 0 && edge < 1, "soft edge");
        require(DecalMath.coverage(3.8f, 0, 0, 4, 4, 2, 0, true, 1, filter) == 1, "crisp edge");
        // Monotone falloff toward the rim and continuity of the normal filter.
        float prev = 2;
        for (int i = 0; i <= 40; i++) {
            float v = DecalMath.coverage(i * .1f, 0, 0, 4, 4, 2, .5f, true, 1, filter);
            require(v <= prev + 1e-6f && v >= 0 && v <= 1, "monotone radial falloff");
            prev = v;
        }
        prev = -1;
        for (int i = 0; i <= 100; i++) {
            float v = DecalMath.coverage(0, 0, 0, 4, 4, 2, .25f, true, i / 100f, filter);
            require(v >= prev - 1e-6f, "monotone normal filter");
            prev = v;
        }
        require(DecalMath.distanceFade(10, 20, 40) == 1 && DecalMath.distanceFade(40, 20, 40) == 0, "distance fade");
    }

    // ---------------------------------------------------------------- life

    private static void life() {
        double nan = Double.NaN;
        // Sustained (lifetime 0): fades in, lives with the instance, fades out over fadeOut after it ends.
        require(DecalMath.envelope(0, 10, 20, 0, -1, nan) == 0, "nothing before the start");
        require(DecalMath.envelope(0, 10, 20, 0, 5, nan) > 0 && DecalMath.envelope(0, 10, 20, 0, 5, nan) < 1, "fade in");
        require(DecalMath.envelope(0, 10, 20, 0, 5000, nan) == 1, "sustained while the instance lives");
        require(DecalMath.end(0, 20, 0, 100) == 120, "ended without persistence: fade-out window");
        require(DecalMath.envelope(0, 10, 20, 0, 110, 100) > 0 && DecalMath.envelope(0, 10, 20, 0, 121, 100) == 0, "fades then gone");
        // Persistence: outlives the instance by up to persist ticks, never past its lifetime.
        require(DecalMath.end(0, 20, 600, 100) == 700, "persist after the end");
        require(DecalMath.envelope(0, 10, 20, 600, 400, 100) == 1, "aftermath at full strength");
        require(DecalMath.envelope(0, 10, 20, 600, 690, 100) < 1, "aftermath fades out at its end");
        require(DecalMath.end(300, 20, 600, 100) == 300, "lifetime caps the persistence");
        // Temporary decal with a lifetime while the instance still lives.
        require(DecalMath.end(200, 40, 0, nan) == 200 && DecalMath.envelope(200, 10, 40, 0, 180, nan) < 1
            && DecalMath.envelope(200, 10, 40, 0, 200, nan) == 0, "temporary decal ends on its own");
        // Bounded: no configuration lives past MAX_LIFETIME + MAX_LIFETIME after the instance end.
        require(DecalMath.end(0, Decal.MAX_LIFETIME, Decal.MAX_LIFETIME, 0) <= Decal.MAX_LIFETIME, "bounded persistence");
        // Cooling: heat 1 → 0, color moves to the cool color.
        require(DecalMath.heat(0, 500) == 1 && DecalMath.heat(100, 0) == 1 && DecalMath.heat(100, 100) == 0, "cooling ends");
        float prev = 2;
        for (int a = 0; a <= 100; a += 5) {
            float h = DecalMath.heat(100, a);
            require(h <= prev, "cooling is monotone");
            prev = h;
        }
        float[] c = new float[3];
        DecalMath.glow(0xffffffff, 0xff800000, 1, 2, c);
        require(Math.abs(c[0] - 2) < 1e-5 && Math.abs(c[2] - 2) < 1e-5, "hot glow = color × intensity");
        DecalMath.glow(0xffffffff, 0xff800000, .1f, 1, c);
        require(c[2] < 1e-6 && c[0] > 0, "cool glow takes the cool color");
        Decal d = Decal.ground(Point.center(), 2).lifetime(100).fade(10, 30).build();
        require(DecalMath.dead(d, 100, nan) && !DecalMath.dead(d, 99, nan), "dead at the end of the lifetime");
    }

    // ---------------------------------------------------------------- admission

    private static void admission() {
        Decal normal = Decal.ground(Point.center(), 1).build();
        Decal deco = Decal.ground(Point.center(), 1).priority(Light.Priority.DECORATIVE).build();
        Decal critical = Decal.ground(Point.center(), 1).priority(Light.Priority.CRITICAL).build();
        require(DecalMath.tier(normal, true) == 2 && DecalMath.tier(normal, false) == 1, "HERO lifts NORMAL to IMPORTANT");
        require(DecalMath.tier(critical, false) == 3 && DecalMath.tier(deco, true) == 0, "explicit priorities");
        List<DecalMath.Candidate<String>> list = new ArrayList<>();
        for (int i = 0; i < 300; i++) list.add(new DecalMath.Candidate<>(1, 10 + i, "n" + i));
        list.add(new DecalMath.Candidate<>(2, 900, "hero far"));
        list.add(new DecalMath.Candidate<>(0, 1, "decorative near"));
        int rejected = DecalMath.admit(list, DecalMath.cap("LOW"));
        require(list.size() == 16 && rejected == 286, "LOW keeps 16");
        require(list.get(0).item().equals("hero far"), "HERO first even when far");
        require(list.get(1).item().equals("n0") && list.stream().noneMatch(x -> x.item().equals("decorative near")),
            "then priority, then the nearest; decorative goes first");
        require(DecalMath.cap("LOW") == 16 && DecalMath.cap("BALANCED") == 32 && DecalMath.cap("HIGH") == 48
            && DecalMath.cap("ULTRA") == 64 && DecalMath.cap("UNLIMITED") == DecalMath.MAX_PER_FRAME, "caps per profile");
        require(DecalMath.overlap("LOW") == 3 && DecalMath.overlap("BALANCED") == 4 && DecalMath.overlap("HIGH") == 6
            && DecalMath.overlap("ULTRA") == 8, "overlap per pixel");
        require(DecalMath.octaves("LOW") < DecalMath.octaves("ULTRA"), "LOW simplifies detail only");
        int code = DecalMath.code(Decal.ground(Point.center(), 1).pattern(Decal.Pattern.RUNES).blend(Decal.Blend.ADDITIVE)
            .reveal(Decal.Reveal.ANGULAR, 1).pixelated().build(), true, true);
        require((code & 15) == 3 && (code >> 4 & 3) == 2 && (code >> 6 & 1) == 1 && (code >> 7 & 1) == 1
            && (code >> 8 & 1) == 1 && (code >> 9 & 3) == 2 && (code >> 11 & 1) == 1 && code < (1 << 24), "shader code bits (exact in a float)");
        // CPU cost of admission at the stress ceiling stays tiny.
        long start = System.nanoTime();
        for (int r = 0; r < 200; r++) {
            List<DecalMath.Candidate<Integer>> many = new ArrayList<>();
            for (int i = 0; i < Decal.MAX_DETACHED + 128; i++) many.add(new DecalMath.Candidate<>(i % 4, (i * 7919) % 500, i));
            DecalMath.admit(many, DecalMath.MAX_PER_FRAME);
        }
        double ms = (System.nanoTime() - start) / 1e6 / 200;
        require(ms < 2, "admission of 224 candidates under 2 ms (" + String.format("%.3f", ms) + " ms)");
    }

    // ---------------------------------------------------------------- receivers (surface-locked decals)

    /** Synthetic world: stone at y <= 63, air above, a stone wall at x >= 12; edits on top. */
    private static final class World implements DecalReceivers.Probe {
        final java.util.Map<Long, Integer> edits = new java.util.HashMap<>();
        static long key(int x, int y, int z) { return ((long) x & 0xFFFFF) | (((long) y & 0xFFFFF) << 20) | (((long) z & 0xFFFFF) << 40); }
        public int flags(int x, int y, int z) {
            Integer e = edits.get(key(x, y, z));
            if (e != null) return e;
            return y <= 63 || x >= 12 ? DecalReceivers.SOLID | DecalReceivers.OPAQUE : 0;
        }
        /** Sets a cell and notifies the grids, like LevelRenderer.blockChanged. */
        void set(int x, int y, int z, int flags, boolean sameBlock, boolean acquire, DecalReceivers.Grid... grids) {
            edits.put(key(x, y, z), flags);
            for (DecalReceivers.Grid g : grids) g.change(x, y, z, sameBlock, flags, acquire);
        }
    }

    private static final int STONE = DecalReceivers.SOLID | DecalReceivers.OPAQUE, AIR = 0, GLASS = DecalReceivers.SOLID;

    /** Mirror of caDecalReceiver: a surface point p with normal n (world, distance 0 to the camera). */
    private static boolean shows(DecalReceivers.Grid g, double px, double py, double pz, double nx, double ny, double nz) {
        int[] a = DecalReceivers.axis(nx, ny, nz);
        double eps = 0.02;
        if (cellShows(g, px - a[0] * eps, py - a[1] * eps, pz - a[2] * eps, a)) return true;
        return cellShows(g, px - nx * eps, py - ny * eps, pz - nz * eps, a);
    }

    private static boolean cellShows(DecalReceivers.Grid g, double x, double y, double z, int[] a) {
        int cx = (int) Math.floor(x), cy = (int) Math.floor(y), cz = (int) Math.floor(z);
        return g.visible(cx, cy, cz, a[0], a[1], a[2]);
    }

    private static void receivers() {
        // API: surface-locked by default; projected is an explicit opt-in with entity reception configurable.
        Decal locked = Decal.ground(Point.center(), 4).build();
        require(locked.receivers() == Decal.Receivers.SURFACE_LOCKED && !locked.receiveEntities() && !locked.acquireExposed(),
            "default: SURFACE_LOCKED, no entities, no acquisition");
        Decal projected = Decal.ground(Point.center(), 4).receivers(Decal.Receivers.PROJECTED).build();
        require(projected.receiveEntities(), "PROJECTED paints entities unless told otherwise");
        require(!Decal.ground(Point.center(), 4).receivers(Decal.Receivers.PROJECTED).receiveEntities(false).build().receiveEntities(),
            "PROJECTED can skip entities");
        require(Decal.ground(Point.center(), 4).acquireExposed().build().acquireExposed(), "acquisition opt-in");
        fails(() -> Decal.ground(Point.center(), 4).receiveEntities(true).build(), "SURFACE_LOCKED never paints entities");
        fails(() -> Decal.ground(Point.center(), 4).receivers(Decal.Receivers.PROJECTED).acquireExposed().build(),
            "acquisition belongs to SURFACE_LOCKED");
        require(DecalReceivers.texels(DecalReceivers.Mode.LOCKED, 65) == 4 && DecalReceivers.texels(DecalReceivers.Mode.SOLID, 64) == 1
            && DecalReceivers.texels(DecalReceivers.Mode.NONE, 1000) == 0, "mask texels per mode");
        fails(() -> new DecalReceivers.Grid(DecalReceivers.Mode.NONE, new int[] {0, 0, 0, 1, 1, 1}), "NONE has no grid");
        fails(() -> new DecalReceivers.Grid(DecalReceivers.Mode.LOCKED, new int[] {0, 0, 0, 1024, 1024, 0}), "grid over MAX_CELLS");

        // Capture: ground decal at (6, 64, 6), radius 5, depth 2.
        int[] b = DecalReceivers.bounds(new double[] {6, 64, 6}, new double[] {0, 1, 0}, new double[] {0, 0, 1},
            new double[] {-1, 0, 0}, 5, 5, 2, 1);
        require(b[0] == 0 && b[3] == 12 && b[1] == 61 && b[4] == 67, "bounds: box plus a one-cell margin");
        World world = new World();
        DecalReceivers.Grid g = new DecalReceivers.Grid(DecalReceivers.Mode.LOCKED, b);
        int probes = g.capture(world, null);
        require(probes == (g.nx + 2) * (g.ny + 2) * (g.nz + 2) && g.captured(), "one bounded capture: cells plus a border");
        require(shows(g, 5.5, 64, 5.5, 0, 1, 0), "ground top receives");
        require(shows(g, 12, 65.5, 5.5, -1, 0, 0), "wall face receives (vertical surfaces)");
        require(!shows(g, 5.5, 63, 5.5, 0, -1, 0), "buried faces never receive");
        require(g.receives(11, 64, 5) == false && g.receives(12, 64, 5), "only cells with an exposed face receive");

        // 1. A mob crossing the decal: no block change; its surfaces sit in cells that were open air.
        require(!shows(g, 5.5, 65.8, 5.5, 0, 1, 0) && !shows(g, 5.9, 64.7, 5.5, 1, 0, 0) && !shows(g, 5.5, 64.4, 5.1, 0, 0, -1),
            "mob top and sides do not receive");
        require(!shows(g, 5.5, 64.1, 5.5, 0, 1, 0), "a mob surface 0.1 above the ground does not receive (push tolerance 0.02 + 0.15 %)");
        require(shows(g, 4.5, 64, 4.5, 0, 1, 0), "the ground around the mob keeps the decal");

        // 2. A block placed above the decal and removed again.
        world.set(5, 64, 5, STONE, false, false, g);
        require(!shows(g, 5.5, 65, 5.5, 0, 1, 0) && !shows(g, 6, 64.5, 5.5, 1, 0, 0) && !shows(g, 5, 64.5, 5.5, -1, 0, 0),
            "placed block: top and sides do not receive");
        require(g.receives(5, 63, 5) && g.invalidated() == 0, "the covered receiver stays (occluded by depth, not erased)");
        world.set(5, 64, 5, AIR, false, false, g);
        require(shows(g, 5.5, 64, 5.5, 0, 1, 0), "block removed: the decal shows again");
        world.set(4, 64, 4, GLASS, false, false, g);
        require(!shows(g, 4.5, 65, 4.5, 0, 1, 0), "placed glass does not receive either");
        world.set(4, 64, 4, AIR, false, false, g);

        // Same block with other properties (grass turning snowy, waterlogging): not a replacement.
        require(!g.change(7, 63, 7, true, STONE, false) && g.receives(7, 63, 7), "property change keeps the receiver");

        // 3. Destroying an original receiver.
        world.set(5, 63, 5, AIR, false, false, g);
        require(!g.receives(5, 63, 5) && g.invalidated() == 1, "destroyed receiver invalidated");
        require(!shows(g, 6, 63.5, 5.5, -1, 0, 0) && !shows(g, 5.5, 63, 5.5, 0, 1, 0), "hole walls and floor stay clean");
        world.set(5, 63, 5, STONE, false, false, g);
        require(!shows(g, 5.5, 64, 5.5, 0, 1, 0), "a replacement block does not inherit the decal");
        world.set(8, 63, 8, GLASS, false, false, g);
        require(!g.receives(8, 63, 8) && g.invalidated() == 2, "replacing a receiver with another block invalidates it");

        // 4. Progressive destruction with acquisition: each removed cell exposes walls that join.
        DecalReceivers.Grid front = new DecalReceivers.Grid(DecalReceivers.Mode.LOCKED, b);
        World terrain = new World();
        front.capture(terrain, null);
        DecalReceivers.Grid plain = new DecalReceivers.Grid(DecalReceivers.Mode.LOCKED, b);
        plain.capture(terrain, null);
        terrain.set(6, 63, 6, AIR, false, true, front);
        plain.change(6, 63, 6, false, AIR, false);
        require(front.acquired() == 1 && shows(front, 6.5, 63, 6.5, 0, 1, 0), "front: exposed floor acquired");
        require(shows(front, 7, 63.5, 6.5, -1, 0, 0) && shows(front, 6, 63.5, 6.5, 1, 0, 0), "front: exposed walls receive");
        require(!shows(plain, 6.5, 63, 6.5, 0, 1, 0) && !shows(plain, 7, 63.5, 6.5, -1, 0, 0), "without acquisition the hole stays clean");
        terrain.set(6, 62, 6, AIR, false, true, front);
        require(front.acquired() == 6 && shows(front, 6.5, 62, 6.5, 0, 1, 0) && shows(front, 7, 62.5, 6.5, -1, 0, 0),
            "front descends: deeper floor and walls acquired");
        terrain.set(6, 64, 6, STONE, false, true, front);
        require(!shows(front, 6.5, 65, 6.5, 0, 1, 0), "acquisition never adopts blocks placed later");
        terrain.set(6, 63, 6, GLASS, false, true, front);
        require(!front.receives(6, 63, 6) && !shows(front, 6.5, 64, 6.5, 0, 1, 0), "a block put back into the hole is not acquired");

        // 5. Projected without entities: follows the current blocks, never empty cells.
        DecalReceivers.Grid solid = new DecalReceivers.Grid(DecalReceivers.Mode.SOLID, b);
        World p = new World();
        solid.capture(p, null);
        require(shows(solid, 5.5, 64, 5.5, 0, 1, 0) && !shows(solid, 5.5, 65.8, 5.5, 0, 1, 0), "projected: ground yes, entity cell no");
        p.set(5, 64, 5, STONE, false, false, solid);
        require(shows(solid, 5.5, 65, 5.5, 0, 1, 0), "projected: a new block receives");
        p.set(5, 64, 5, AIR, false, false, solid);
        p.set(5, 63, 5, AIR, false, false, solid);
        require(!solid.receives(5, 63, 5) && shows(solid, 5.5, 63, 5.5, 0, 1, 0), "projected: the hole floor receives");

        // Packing mirrors the shader lookup.
        float[] pool = new float[(3 + g.texels()) * 4];
        g.pack(pool, 3);
        int one = (g.cells() + 63) / 64;
        boolean mirror = !g.dirty();
        for (int y = g.y0; y < g.y0 + g.ny; y++)
            for (int z = g.z0; z < g.z0 + g.nz; z++)
                for (int x = g.x0; x < g.x0 + g.nx; x++) {
                    int i = g.index(x, y, z);
                    mirror &= DecalReceivers.bit(pool, 3, i) == g.receives(x, y, z) && DecalReceivers.bit(pool, 3 + one, i) == g.open(x, y, z);
                }
        require(mirror, "packed receiver and open bits match the grid");
        for (int k = 0; k < pool.length; k++) mirror &= pool[k] >= 0 && pool[k] <= 65535 && pool[k] == Math.rint(pool[k]);
        require(mirror, "16 exact bits per float channel");
        float[] bits = new float[12];
        DecalReceivers.setBit(bits, 1, 79);
        require(DecalReceivers.bit(bits, 1, 79) && !DecalReceivers.bit(bits, 1, 78) && bits[8] == 1 << 15 && bits[4] == 0,
            "setBit and bit agree (bit 79: second texel, first channel, bit 15)");

        // Growth keeps history; bounds stay bounded.
        int[] wider = DecalReceivers.bounds(new double[] {6, 64, 6}, new double[] {0, 1, 0}, new double[] {0, 0, 1},
            new double[] {-1, 0, 0}, 9, 9, 2, 1);
        int[] grown = DecalReceivers.grow(wider, g.bounds());
        require(DecalReceivers.inside(wider, grown) && DecalReceivers.inside(g.bounds(), grown), "growth covers old and new boxes");
        DecalReceivers.Grid regrown = new DecalReceivers.Grid(DecalReceivers.Mode.LOCKED, grown);
        regrown.capture(world, g);
        require(!regrown.receives(5, 63, 5) && !regrown.receives(8, 63, 8) && regrown.invalidated() == 2,
            "regrowth keeps invalidated cells invalid (the world probe would accept them)");
        require(regrown.receives(-3, 63, 2), "regrowth captures the new area");
        DecalReceivers.Grid frontGrown = new DecalReceivers.Grid(DecalReceivers.Mode.LOCKED, grown);
        frontGrown.capture(terrain, front);
        require(frontGrown.receives(7, 62, 6) && frontGrown.acquired() == front.acquired(), "regrowth keeps acquired cells");
        require(DecalReceivers.grow(new int[] {0, 0, 0, 2000, 10, 2000}, null) == null, "an oversized box gets no mask");
        int[] capped = DecalReceivers.grow(new int[] {0, 0, 0, 99, 9, 99}, new int[] {500, 0, 500, 510, 9, 510});
        require(DecalReceivers.cells(capped) <= DecalReceivers.MAX_CELLS && DecalReceivers.inside(new int[] {0, 0, 0, 99, 9, 99}, capped),
            "growth never passes MAX_CELLS");
        require((long) DecalReceivers.MAX_POOL_TEXELS * 4 * 4 <= 4L << 20, "mask pool at most 4 MiB");

        // Capture cost: a radius-16 ground decal probes well under one frame's budget.
        int[] r16 = DecalReceivers.bounds(new double[] {0, 64, 0}, new double[] {0, 1, 0}, new double[] {0, 0, 1},
            new double[] {-1, 0, 0}, 16, 16, 3, 1);
        DecalReceivers.Grid big = new DecalReceivers.Grid(DecalReceivers.Mode.LOCKED, r16);   // first capture: the exact box
        long t0 = System.nanoTime();
        int made = big.capture(new World(), null);
        double ms = (System.nanoTime() - t0) / 1e6;
        require(made <= DecalReceivers.CAPTURE_BUDGET, "radius 16 within one frame's capture budget (" + made + " probes)");
        System.out.println("  receivers: radius-16 capture " + made + " probes, " + String.format(java.util.Locale.ROOT, "%.2f", ms)
            + " ms (pure Java, synthetic probe; not a GPU or world-access figure)");
    }

    // ---------------------------------------------------------------- GLSL mirror and wiring

    private static void glsl() {
        String root = "src/main/resources/assets/calamidade_awakening/shaders/fx/";
        String lib = read(root + "calamidade_decal.glsl"), terrain = read(root + "terrain.fsh");
        require(lib.contains("float edge = 1.0 - smoothstep(1.0 - max(softness, 1e-3), 1.0, r);")
            && lib.contains("float deep = 1.0 - smoothstep(depth * 0.6, depth, az);")
            && lib.contains("smoothstep(minFacing, min(1.0001, minFacing + 0.15), facing)"), "coverage mirrors DecalMath.coverage");
        require(lib.contains("if (i >= count || used >= maxOverlap) break;"), "bounded overlap per pixel");
        require(lib.contains("for (int i = 0; i < 64; i++)") && DecalMath.MAX_PER_FRAME == 64, "loop bound = row cap");
        require(terrain.contains("if (decals > 0 && !sky)"), "no decal code runs without decals or on the sky");
        require(terrain.contains("#include \"calamidade_decal.glsl\"") && terrain.contains("#include \"calamidade_emission.glsl\""),
            "terrain surface pass includes the decal library and the shared material GLSL");
        require(DecalMath.TEXELS == 18 && lib.contains("decalTexel(17, i)"), "row layout of 18 texels (receiver grid in 16 and 17)");
        require(lib.contains("if (!caDecalReceiver(p, n, i)) continue;") && lib.contains("if (mode == 0) return true;"),
            "every decal passes the receiver test; unmasked decals skip it");
        require(lib.contains("c.x + dims.x * (c.z + dims.z * c.y)") && lib.contains("o.x + dims.x * (o.z + dims.z * o.y)")
            && lib.contains("offset + (cells + 63) / 64") && lib.contains("texel % 1024, texel / 1024"),
            "cell index, open-mask offset and texel layout mirror DecalReceivers");
        require(lib.contains("float eps = 0.02 + length(p) * 0.0015;"), "receiver push mirrors the test's EPS");
        require(terrain.contains("uniform sampler2D CaDecalMask;"), "mask sampler declared");
        String mixin = read("src/main/java/dev/calamidade_awakening/mixin/LevelRendererDecalMixin.java");
        require(mixin.contains("require = 0") && !mixin.contains(".cancel()") && !mixin.contains("cancellable"), "block-change hook is optional and read-only");
        String frame = read("src/main/java/dev/calamidade_awakening/client/DecalFrame.java");
        require(!frame.contains("frame.pass("), "decals never queue a pass of their own");
        require(!frame.contains("setBlock") && !frame.contains("Light.point"), "decals never write blocks nor create lights");
    }

    // ---------------------------------------------------------------- helpers

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static void orthonormal(double[] n, double[] t, double[] w, String what) {
        require(Math.abs(DecalMath.dot3(n, n) - 1) < 1e-9 && Math.abs(DecalMath.dot3(t, t) - 1) < 1e-9
            && Math.abs(DecalMath.dot3(w, w) - 1) < 1e-9, what + ": unit axes");
        require(Math.abs(DecalMath.dot3(n, t)) < 1e-9 && Math.abs(DecalMath.dot3(n, w)) < 1e-9
            && Math.abs(DecalMath.dot3(t, w)) < 1e-9, what + ": orthogonal axes");
    }

    private static boolean close(double[] v, double x, double y, double z) {
        return Math.abs(v[0] - x) < 1e-9 && Math.abs(v[1] - y) < 1e-9 && Math.abs(v[2] - z) < 1e-9;
    }

    private static String read(String path) {
        try {
            return Files.readString(Path.of(path));
        } catch (java.io.IOException e) {
            throw new AssertionError("cannot read " + path, e);
        }
    }

    private static void fails(Runnable r, String what) {
        try {
            r.run();
        } catch (IllegalArgumentException expected) {
            passed++;
            return;
        }
        throw new AssertionError("expected a refusal: " + what);
    }

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError("FAIL decal: " + what);
        passed++;
    }
}
