package dev.calamidade_awakening;

import dev.calamidade_awakening.api.QualityProfile;
import dev.calamidade_awakening.api.TrailBudget;
import dev.calamidade_awakening.api.TrailHistory;
import dev.calamidade_awakening.api.TrailMesher;
import dev.calamidade_awakening.api.VisualKind;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.List;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Trail &amp; Ribbon API (0.16.0): geometry, sampling, life cycle and budget. Pure; run by FrameBudgetCheck inside
 * checkBudget and alone by {@code ./gradlew testTrails}, which prints one line per group and the measured mesher cost.
 */
public final class TrailCheck {
    private TrailCheck() {}
    private static int passed;

    public static void main(String[] args) {
        run();
        System.out.println("testTrails: " + passed + " checks passed");
    }

    static void run() {
        group("api", TrailCheck::api);
        group("registration", TrailCheck::registration);
        group("geometry.straight", TrailCheck::straight);
        group("geometry.curved", TrailCheck::curved);
        group("geometry.sweep", TrailCheck::sweep);
        group("geometry.degenerate", TrailCheck::degenerate);
        group("geometry.orientation", TrailCheck::orientation);
        group("geometry.uv", TrailCheck::uv);
        group("geometry.taper", TrailCheck::taper);
        group("geometry.path", TrailCheck::path);
        group("sampling.framerate", TrailCheck::framerate);
        group("sampling.sparse", () -> {
            var h = new TrailHistory(32);
            var rules = new TrailHistory.Rules(.05, 0, 0, 4, 2, true, false, 0, 1, 0);
            h.sweepFrame(0, 0, 0, 0, 0, 1, 0, rules);
            h.sweepFrame(4, 1, 0, 0, 2, 1, 0, rules);
            require(h.count() == 9 && h.bx(4) == 1 && h.time(4) == 2, "bounded sparse sweep");
            h.sweepFrame(8, 1, 0, 0, 7, 1, 0, rules);
            require(h.count() == 10 && h.cut(9), "tip teleport");
            h.sweepFrame(9, 4, 0, 0, 7, 1, 0, rules);
            require(h.count() == 11 && h.cut(10), "base speed");
            h.interrupt();
            h.sweepFrame(12, 5, 0, 0, 7, 1, 0, rules);
            require(h.count() == 12 && h.cut(11), "phase gap");
        });
        group("sampling.speed", TrailCheck::speed);
        group("sampling.adaptive", TrailCheck::adaptive);
        group("sampling.limits", TrailCheck::limits);
        group("sampling.teleport", TrailCheck::teleport);
        group("lifecycle", TrailCheck::lifecycle);
        group("budget", TrailBudgetGroup::run);
        group("performance", TrailCheck::performance);
    }

    private static void group(String name, Runnable body) {
        int before = passed;
        body.run();
        System.out.println("PASS trails." + name + " (" + (passed - before) + " checks)");
    }

    // ---------------------------------------------------------------- helpers

    /** Collected quads of one build. */
    static final class Quads implements TrailMesher.Sink {
        final List<float[]> v = new ArrayList<>();
        @Override public void vertex(float x, float y, float z, float u, float vv, int argb, float across, float soft, float glow) {
            v.add(new float[] {x, y, z, u, vv, argb, across, soft, glow});
        }
        int quads() { return v.size() / 4; }
        float[] at(int quad, int corner) { return v.get(quad * 4 + corner); }
        boolean finite() {
            for (float[] f : v) for (float x : f) if (!Float.isFinite(x)) return false;
            return v.size() % 4 == 0;
        }
    }

    static TrailMesher.Style style(Trail trail, double now, double camX, double camY, double camZ) {
        var s = new TrailMesher.Style();
        s.trail = trail;
        s.state = trail.sample(Timeline.empty(400).at(now));
        s.now = now;
        s.camX = camX; s.camY = camY; s.camZ = camZ;
        s.axisX = trail.axisX(); s.axisY = trail.axisY(); s.axisZ = trail.axisZ();
        s.subdivisions = trail.smoothing();
        return s;
    }

    static TrailHistory.Rules rules(Trail t) {
        boolean sweep = t.kind() == Trail.Kind.SWEEP;
        return new TrailHistory.Rules(t.minDistance(), t.interval(), Math.toRadians(t.adaptiveAngle()), t.breakDistance(),
            t.breakSpeed(), sweep, t.facing() == Trail.Facing.TRANSPORT && !sweep, t.axisX(), t.axisY(), t.axisZ());
    }

    static double dist(float[] a, float[] b) {
        double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
        return Math.sqrt(x * x + y * y + z * z);
    }

    // ---------------------------------------------------------------- api

    private static void api() {
        var t = Trail.motion(Point.center()).build();
        require(t.kind() == Trail.Kind.MOTION && t.width() == .5f && t.lifetime() == 10 && t.maxSamples() == 64
            && t.blend() == Trail.Blend.ADDITIVE && t.facing() == Trail.Facing.CAMERA && t.mapping() == Trail.Mapping.STRETCH
            && t.stopMode() == Trail.StopMode.CLEAR && !t.throughWalls() && t.priority() == Light.Priority.NORMAL
            && t.texture() == null && t.history(), "motion defaults");
        expectRejected(() -> Trail.sweep(Point.center(), Point.center()), "sweep with equal points");
        expectRejected(() -> Trail.sweep(Point.center(), Point.center(0, 1, 0)).width(1), "width on a sweep");
        expectRejected(() -> Trail.motion(Point.center()).width(0), "zero width");
        expectRejected(() -> Trail.motion(Point.center()).width(40), "width too large");
        expectRejected(() -> Trail.motion(Point.center()).lifetime(0), "lifetime 0");
        expectRejected(() -> Trail.motion(Point.center()).lifetime(201), "lifetime 201");
        expectRejected(() -> Trail.motion(Point.center()).maxSamples(3), "3 samples");
        expectRejected(() -> Trail.motion(Point.center()).texture("Bad:Path.png"), "upper-case texture");
        expectRejected(() -> Trail.motion(Point.center()).texture("ns:textures/x.jpg"), "not a png");
        expectRejected(() -> Trail.motion(Point.center()).segments(10), "segments on a motion trail");
        expectRejected(() -> Trail.motion(Point.center()).gradient(), "empty gradient");
        expectRejected(() -> Trail.motion(Point.center()).gradient(1, 2, 3, 4, 5, 6, 7, 8, 9), "9 stops");
        expectRejected(() -> Trail.motion(Point.center()).colorRamp(1), "one-stop ramp");
        expectRejected(() -> Trail.motion(Point.center()).axis(0, 0, 0), "zero axis");
        expectRejected(() -> Trail.motion(Point.center()).track(Trail.Param.WIDTH, "a").track(Trail.Param.WIDTH, "b"), "double binding");
        expectRejected(() -> Trail.motion(Point.center()).emitPhase("Bad Name"), "bad phase name");
        expectRejected(() -> Trail.through(Point.center()), "one control point");
        expectRejected(() -> Trail.Curve.taper(.6f, .6f), "taper over 1");
        expectRejected(() -> Trail.Curve.points(1), "one curve point");
        expectRejected(() -> Trail.Paths.arc(2, 0, 0), "zero arc");
        expectRejected(() -> Trail.sweep(Point.center(), Point.center(0, 1, 0)).facing(Trail.Facing.AXIS), "facing on a sweep");
        require(Trail.Curve.linear(1, 0).at(.25f) == .75f && Trail.Curve.constant(2).at(.9f) == 2, "curves");
        require(Trail.Curve.points(0, 1, 0).at(.5f) == 1 && Trail.Curve.points(0, 1, 0).at(.25f) == .5f, "points curve");
        require(Trail.Curve.taper(0, 1).at(0) == 1 && Math.abs(Trail.Curve.taper(0, 1).at(.5f) - .5f) < 1e-6
            && Trail.Curve.taper(.2f, 0).at(.1f) == .5f, "taper curve");
        require(Trail.Curve.smooth(0, 1).at(.5f) == .5f && Trail.Curve.smooth(0, 1).at(.25f) < .25f, "smooth curve");
        require(Trail.rampColor(new int[] {0xff000000, 0xffffffff}, .5f) == 0xff808080, "ramp mid gray");
        // Timeline-driven state.
        var tl = Timeline.builder(100).phase("swing", 10, 30, 2, 2).track("w", keyframe(0, 0f), keyframe(100, 2f))
            .track("emit", keyframe(0, 1f), keyframe(50, 1f), keyframe(51, 0f)).marker("clear", 80).build();
        var animated = Trail.motion(Point.center()).track(Trail.Param.WIDTH, "w").emitPhase("swing").clearAt("clear").build();
        animated.validate(tl);
        require(Math.abs(animated.sample(tl.at(50)).width() - 1) < 1e-4, "width track");
        require(animated.sample(tl.at(20)).emit() && !animated.sample(tl.at(5)).emit() && !animated.sample(tl.at(40)).emit(), "emit phase");
        var gated = Trail.motion(Point.center()).track(Trail.Param.EMIT, "emit").build();
        require(gated.sample(tl.at(20)).emit() && !gated.sample(tl.at(60)).emit(), "emit track");
        expectRejected(() -> Trail.motion(Point.center()).track(Trail.Param.ALPHA, "nope").build().validate(tl), "unknown track");
        expectRejected(() -> Trail.motion(Point.center()).clearAt("nope").build().validate(tl), "unknown marker");
        expectRejected(() -> animated.validate(null), "animated without timeline");
        var ramp = Trail.motion(Point.center()).colorRamp(0xffff0000, 0xff0000ff).track(Trail.Param.COLOR, "w").build();
        require(ramp.sample(tl.at(0)).tint() == 0xffff0000 && ramp.sample(tl.at(100)).tint() == 0xff0000ff, "color ramp track");
        var sheet = Trail.motion(Point.center()).frames(4, 20).build();
        require(Math.abs(sheet.sample(tl.at(10)).frame() - 10) < 1e-4, "frames advance with fps");
    }

    private static void registration() {
        var E = (java.util.function.Function<String, ResourceLocation>) p -> ResourceLocation.fromNamespaceAndPath("checktrail", p);
        var def = new Effects.Definition(100, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null);
        var plain = Trail.motion(Point.center()).build();
        expectRejected(() -> Effects.trails(E.apply("missing"), plain), "unknown effect");
        Effects.register(E.apply("blade"), def);
        expectRejected(() -> Effects.trails(E.apply("blade")), "no trails");
        Trail[] tooMany = new Trail[Trail.MAX_PER_EFFECT + 1];
        java.util.Arrays.fill(tooMany, plain);
        expectRejected(() -> Effects.trails(E.apply("blade"), tooMany), (Trail.MAX_PER_EFFECT + 1) + " trails");
        expectRejected(() -> Effects.trails(E.apply("blade"), Trail.motion(Point.center()).emitPhase("swing").build()),
            "animated trail before the timeline");
        Effects.timeline(E.apply("blade"), Timeline.builder(100).phase("swing", 0, 20, 2, 2).build());
        var swing = Trail.sweep(Point.center(), Point.center(0, 2, 0)).emitPhase("swing").build();
        Effects.trails(E.apply("blade"), swing, plain);
        expectRejected(() -> Effects.trails(E.apply("blade"), plain), "duplicate trails");
        var kind = VisualKind.byId(VisualKind.localId("checktrail:blade"));
        require(kind.trails().equals(List.of(swing, plain)), "trails in order");
        try { kind.trails().add(plain); throw new AssertionError("trail list mutable"); }
        catch (UnsupportedOperationException expected) {}
        require(kind.beams().isEmpty() && kind.lights().isEmpty(), "trails do not add beams or lights");
    }

    // ---------------------------------------------------------------- geometry

    private static void straight() {
        var t = Trail.motion(Point.center()).width(.4f).lifetime(20).build();
        var h = new TrailHistory(t.maxSamples());
        for (int i = 0; i <= 10; i++) h.offer(i, i * .5, 64, 0, 0, 0, 0, rules(t));
        var q = new Quads();
        int segs = new TrailMesher().history(h, style(t, 10, 2.5, 74, 0), q);
        require(segs == q.quads() && segs >= 9 && q.finite(), "straight trail segments");
        for (int i = 0; i < q.quads(); i++) {
            double w = dist(q.at(i, 0), q.at(i, 1));
            require(w > 0 && w <= .4001, "width within the configured width");
            // Width is perpendicular to the motion (x axis).
            require(Math.abs(q.at(i, 0)[0] - q.at(i, 1)[0]) < 1e-4, "straight side perpendicular");
        }
        require(new TrailMesher() != null && h.committed() <= 11, "no extra samples");
    }

    private static void curved() {
        var t = Trail.motion(Point.center()).width(.2f).lifetime(40).smoothing(4).sampling(.5f, 0).build();
        var h = new TrailHistory(64);
        double r = 3;
        for (int i = 0; i <= 16; i++) {
            double a = i * Math.PI / 8;
            h.offer(i, r * Math.cos(a), 0, r * Math.sin(a), 0, 0, 0, rules(t));
        }
        var m = new TrailMesher();
        var q = new Quads();
        var s = style(t, 16, 0, 20, 0);
        m.history(h, s, q);
        require(m.lastPoints() > h.count(), "curves are subdivided");
        require(q.finite(), "curved finite");
        for (float[] v : q.v) {
            double radius = Math.hypot(v[0], v[2]);
            require(radius < r + .25 && radius > r - .25, "no overshoot beyond the circle (" + radius + ")");
        }
        // A straight line gets no subdivision.
        var line = new TrailHistory(64);
        for (int i = 0; i <= 16; i++) line.offer(i, i, 0, 0, 0, 0, 0, rules(t));
        var m2 = new TrailMesher();
        m2.history(line, style(t, 16, 0, 20, 0), new Quads());
        require(m2.lastPoints() == line.count(), "straight motion is not subdivided");
    }

    private static void sweep() {
        var t = Trail.sweep(Point.center(), Point.center(0, 2, 0)).lifetime(20).smoothing(4).sampling(.05f, 0).adaptive(5).build();
        var h = new TrailHistory(64);
        double r = 2;
        // Rapid rotation: the tip turns 60 degrees per frame around a fixed base.
        for (int i = 0; i <= 6; i++) {
            double a = i * Math.PI / 3;
            h.offer(i, 0, 64, 0, r * Math.cos(a), 64, r * Math.sin(a), rules(t));
        }
        require(h.committed() == 7, "every rotation step committed");
        var m = new TrailMesher();
        var q = new Quads();
        m.history(h, style(t, 6, 0, 80, 0), q);
        require(q.finite() && q.quads() > 6, "sweep quads, subdivided");
        for (int i = 0; i < q.quads(); i++) for (int c : new int[] {1, 2}) {
            float[] tip = q.at(i, c);
            double radius = Math.hypot(tip[0], tip[2]);
            require(Math.abs(radius - r) < .25, "tip follows the arc (" + radius + ")");
            require(Math.abs(tip[1] + 16) < 1e-3, "tip height kept");
        }
        // Head quad edges reproduce the two anchors exactly (camera at 0,80,0).
        float[] base = q.at(0, 0), tip = q.at(0, 1);
        require(Math.abs(base[0]) < 1e-4 && Math.abs(base[2]) < 1e-4, "head base at the base anchor");
        require(Math.abs(tip[0] - r * Math.cos(2 * Math.PI)) < 1e-3 && Math.abs(tip[2]) < 1e-3, "head tip at the tip anchor");
        // Translation and rotation together: a moving base keeps the span length.
        var h2 = new TrailHistory(64);
        for (int i = 0; i <= 8; i++) {
            double a = i * .3;
            h2.offer(i, i, 64, 0, i + 1.5 * Math.cos(a), 64 + 1.5 * Math.sin(a), 0, rules(t));
        }
        var q2 = new Quads();
        new TrailMesher().history(h2, style(t, 8, 0, 70, 10), q2);
        require(q2.finite() && q2.quads() >= 8, "translating sweep");
        // Width curve scales the span about the pivot (tip kept with pivot 1).
        var pinned = Trail.sweep(Point.center(), Point.center(0, 2, 0)).pivot(1).widthCurve(Trail.Curve.constant(.5f)).build();
        var q3 = new Quads();
        new TrailMesher().history(h, style(pinned, 6, 0, 80, 0), q3);
        float[] b3 = q3.at(0, 0), t3 = q3.at(0, 1);
        require(Math.abs(Math.hypot(t3[0], t3[2]) - r) < 1e-3 && Math.abs(Math.hypot(b3[0], b3[2]) - r / 2) < 1e-3,
            "pivot keeps the tip and halves the span");
    }

    private static void degenerate() {
        var t = Trail.motion(Point.center()).build();
        var h = new TrailHistory(16);
        for (int i = 0; i < 20; i++) h.offer(i * .05, 5, 5, 5, 0, 0, 0, rules(t));
        require(h.committed() == 1 && h.count() == 1, "repeated points stay one sample");
        var q = new Quads();
        require(new TrailMesher().history(h, style(t, 1, 0, 0, 0), q) == 0 && q.quads() == 0, "a single point draws nothing");
        // Duplicates in the middle of a path: no zero-area quad, no NaN.
        double[] xs = {0, 1, 1, 1, 2, 3}, ys = new double[6], zs = new double[6], ages = {1, .8, .6, .4, .2, 0};
        var q2 = new Quads();
        new TrailMesher().path(xs, ys, zs, ages, 6, style(Trail.path(Point.center(), Trail.Paths.line(1)).build(), 0, 0, 5, 0), q2);
        require(q2.finite(), "duplicate path points finite");
        for (int i = 0; i < q2.quads(); i++)
            require(dist(q2.at(i, 0), q2.at(i, 3)) > 1e-6 || dist(q2.at(i, 1), q2.at(i, 2)) > 1e-6, "no zero-length quad");
        // NaN input never reaches the buffer.
        var h3 = new TrailHistory(16);
        h3.offer(0, 0, 0, 0, 0, 0, 0, rules(t));
        h3.offer(1, Double.NaN, 0, 0, 0, 0, 0, rules(t));
        h3.offer(2, 1, 0, 0, 0, 0, 0, rules(t));
        var q3 = new Quads();
        new TrailMesher().history(h3, style(t, 2, 0, 5, 0), q3);
        require(q3.finite() && q3.quads() == 0, "NaN breaks the trail instead of drawing it");
    }

    private static void orientation() {
        // Motion straight toward the camera: the side carries over instead of collapsing or flipping.
        var t = Trail.motion(Point.center()).width(.5f).lifetime(40).sampling(.2f, 0).build();
        var h = new TrailHistory(64);
        for (int i = 0; i <= 10; i++) h.offer(i, .3 * Math.sin(i * .2), 0, i * .5, 0, 0, 0, rules(t));
        var q = new Quads();
        new TrailMesher().history(h, style(t, 10, 0, 0, 30), q);
        require(q.finite() && q.quads() > 5, "trail pointing at the camera");
        float[] prev = null;
        for (int i = 0; i < q.quads(); i++) {
            float[] a = q.at(i, 0), b = q.at(i, 1);
            float[] side = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
            double l = Math.sqrt(side[0] * side[0] + side[1] * side[1] + side[2] * side[2]);
            require(l > .1, "width kept when parallel to the view");
            if (prev != null) require(side[0] * prev[0] + side[1] * prev[1] + side[2] * prev[2] > 0, "no flip along the trail");
            prev = side;
        }
        // Rotation-minimizing frame along a helix: consecutive sides almost parallel, never flipped.
        var helix = Trail.motion(Point.center()).facing(Trail.Facing.TRANSPORT).width(.3f).lifetime(80).sampling(.1f, 0).build();
        var hh = new TrailHistory(128);
        for (int i = 0; i <= 60; i++) {
            double a = i * .25;
            hh.offer(i, Math.cos(a), i * .05, Math.sin(a), 0, 0, 0, rules(helix));
        }
        var qh = new Quads();
        new TrailMesher().history(hh, style(helix, 60, 10, 10, 10), qh);
        require(qh.finite() && qh.quads() > 40, "transported helix");
        for (int i = 1; i < qh.quads(); i++) {
            float[] a0 = qh.at(i - 1, 0), b0 = qh.at(i - 1, 1), a1 = qh.at(i, 0), b1 = qh.at(i, 1);
            double dot = (b0[0] - a0[0]) * (b1[0] - a1[0]) + (b0[1] - a0[1]) * (b1[1] - a1[1]) + (b0[2] - a0[2]) * (b1[2] - a1[2]);
            require(dot > 0, "transport never flips");
        }
        // Axis facing with motion along the axis falls back without NaN.
        var vertical = Trail.motion(Point.center()).facing(Trail.Facing.AXIS).build();
        var hv = new TrailHistory(32);
        for (int i = 0; i <= 8; i++) hv.offer(i, 0, i * .5, 0, 0, 0, 0, rules(vertical));
        var qv = new Quads();
        new TrailMesher().history(hv, style(vertical, 8, 3, 2, 0), qv);
        require(qv.finite() && qv.quads() > 0, "axis parallel to the motion");
        // Stored transported sides do not swim when the camera moves.
        var q1 = new Quads(); var q2 = new Quads();
        new TrailMesher().history(hh, style(helix, 60, 10, 10, 10), q1);
        new TrailMesher().history(hh, style(helix, 60, -20, 5, 3), q2);
        double dx = (q1.at(5, 1)[0] - q1.at(5, 0)[0]) - (q2.at(5, 1)[0] - q2.at(5, 0)[0]);
        require(Math.abs(dx) < 1e-4, "transport frame independent of the camera");
    }

    private static void uv() {
        var t = Trail.motion(Point.center()).width(.5f).lifetime(30).mapping(Trail.Mapping.REPEAT).build();
        var h = new TrailHistory(64);
        for (int i = 0; i <= 20; i++) h.offer(i, i * .3, 0, Math.sin(i * .3), 0, 0, 0, rules(t));
        var q = new Quads();
        new TrailMesher().history(h, style(t, 20, 0, 10, 0), q);
        for (int i = 1; i < q.quads(); i++) {
            // Quad i-1 is nearer the head: its far end (corners 2, 3) is quad i's near end (corners 0, 1).
            require(Math.abs(q.at(i - 1, 3)[3] - q.at(i, 0)[3]) < 1e-4, "U continuous between segments");
            require(q.at(i, 0)[4] == 0 && q.at(i, 1)[4] == 1, "V across the width");
        }
        // World-anchored repeat: one more sample does not move the texture of the old ones.
        float uBefore = q.at(q.quads() - 1, 3)[3];
        h.offer(21, 21 * .3, 0, Math.sin(21 * .3), 0, 0, 0, rules(t));
        var q2 = new Quads();
        new TrailMesher().history(h, style(t, 20, 0, 10, 0), q2);
        float uAfter = q2.at(q2.quads() - 1, 3)[3];
        require(Math.abs((uBefore - uAfter) - Math.round(uBefore - uAfter)) < 1e-3, "REPEAT stays anchored to the world");
        // Stretch: 0 at the head, 1 at the tail.
        var s = Trail.motion(Point.center()).lifetime(30).build();
        var q3 = new Quads();
        new TrailMesher().history(h, style(s, 21, 0, 10, 0), q3);
        require(Math.abs(q3.at(0, 0)[3]) < 1e-4 && Math.abs(q3.at(q3.quads() - 1, 3)[3] - 1) < 1e-3, "STRETCH 0..1");
        // Sprite sheet rows: V inside frame 2 of 4.
        var sheet = Trail.motion(Point.center()).lifetime(30).frames(4, 0).track(Trail.Param.FRAME, "f").build();
        var plainSheet = Trail.motion(Point.center()).lifetime(30).frames(4, 0).build();
        var sst = style(plainSheet, 21, 0, 10, 0);
        sst.trail = sheet;
        sst.state = sheet.sample(Timeline.builder(40).track("f", keyframe(0, 2f), keyframe(40, 2f)).build().at(10));
        var q4 = new Quads();
        new TrailMesher().history(h, sst, q4);
        require(q4.at(0, 0)[4] > .5f && q4.at(0, 1)[4] < .75f, "sheet frame rows");
    }

    private static void taper() {
        var t = Trail.motion(Point.center()).width(1).lifetime(20).taper(0, 1).alpha(Trail.Curve.constant(1)).build();
        var h = new TrailHistory(64);
        for (int i = 0; i <= 19; i++) h.offer(i, i, 0, 0, 0, 0, 0, rules(t));
        var q = new Quads();
        new TrailMesher().history(h, style(t, 19, 0, 10, 0), q);
        double head = dist(q.at(0, 0), q.at(0, 1)), tail = dist(q.at(q.quads() - 1, 3), q.at(q.quads() - 1, 2));
        require(head > .99 && tail < .1, "tapered from head to tail (" + head + ", " + tail + ")");
        // Alpha over age and the interpolated tail: the last vertex sits exactly at age 1 (alpha 0).
        var fade = Trail.motion(Point.center()).width(1).lifetime(10).build();
        var q2 = new Quads();
        new TrailMesher().history(h, style(fade, 19.5, 0, 10, 0), q2);
        int argb = (int) q2.at(q2.quads() - 1, 3)[5];
        require((argb >>> 24) <= 2, "tail fully faded");
        float x = q2.at(q2.quads() - 1, 3)[0];
        require(Math.abs(x - 9.5f) < 1e-3, "tail interpolated at the lifetime (" + x + ")");
        // Independent edge colors.
        var edges = Trail.motion(Point.center()).edgeColors(0xffff0000, 0xff0000ff).alpha(Trail.Curve.constant(1)).lifetime(20).build();
        var q3 = new Quads();
        new TrailMesher().history(h, style(edges, 19, 0, 10, 0), q3);
        require(((int) q3.at(0, 0)[5] & 0xffffff) == 0xff0000 && ((int) q3.at(0, 1)[5] & 0xffffff) == 0x0000ff, "edge colors");
    }

    private static void path() {
        var t = Trail.path(Point.center(), Trail.Paths.helix(2, 4, 3, 0)).segments(64).facing(Trail.Facing.TRANSPORT).build();
        double[] xs = new double[65], ys = new double[65], zs = new double[65], ages = new double[65], out = new double[3];
        var sampler = Timeline.empty(100).at(0);
        for (int i = 0; i <= 64; i++) {
            double s = i / 64.0;
            t.path().point(s, sampler, out);
            xs[i] = out[0]; ys[i] = out[1]; zs[i] = out[2]; ages[i] = 1 - s;
        }
        var q = new Quads();
        int segs = new TrailMesher().path(xs, ys, zs, ages, 65, style(t, 0, 10, 2, 10), q);
        require(segs == 64 && q.finite(), "helix ribbon");
        var orbit = Trail.Paths.circle(3, 1);
        orbit.point(0, Timeline.empty(100).at(5), out);
        require(Math.abs(Math.hypot(out[0], out[2]) - 3) < 1e-9 && Math.abs(out[0] - 3) < 1e-9, "circle quarter turn after 5 ticks");
        Trail.Paths.arc(2, 0, 90).point(1, sampler, out);
        require(Math.abs(out[0] - 2) < 1e-9 && Math.abs(out[2]) < 1e-9, "arc ends at 90 degrees (left)");
    }

    // ---------------------------------------------------------------- sampling

    /** Simulates a point moving along x at {@code speed} blocks per tick, sampled at {@code fps}; returns the history. */
    private static TrailHistory simulate(Trail t, double fps, double seconds, double speed) {
        var h = new TrailHistory(t.maxSamples());
        double dt = 20.0 / fps;
        for (double time = 0; time <= seconds * 20 + 1e-9; time += dt) {
            h.offer(time, time * speed, 0, Math.sin(time * .1), 0, 0, 0, rules(t));
            h.expire(time, t.lifetime());
        }
        return h;
    }

    private static void framerate() {
        var t = Trail.motion(Point.center()).lifetime(10).maxSamples(256).build();
        var slow = simulate(t, 20, 2, .5);
        var fast = simulate(t, 144, 2, .5);
        // The oldest drawn point (interpolated tail) is where the point was 10 ticks ago, at any frame rate.
        var a = new Quads(); var b = new Quads();
        new TrailMesher().history(slow, style(t, 40, 0, 10, 0), a);
        new TrailMesher().history(fast, style(t, 40, 0, 10, 0), b);
        float ta = a.at(a.quads() - 1, 3)[0], tb = b.at(b.quads() - 1, 3)[0];
        require(Math.abs(ta - 15) < .05 && Math.abs(tb - 15) < .05, "tail at the same place at 20 and 144 fps (" + ta + ", " + tb + ")");
        // After emission stops, both are gone exactly one lifetime later.
        for (var h : List.of(slow, fast)) {
            require(!h.expire(49.9, 10), "still visible before the lifetime");
            require(h.expire(50.01, 10), "gone after the lifetime");
        }
        // Tick-rate independence: 20 and 60 samples per second leave similar sample counts (distance rules).
        var t2 = Trail.motion(Point.center()).lifetime(40).sampling(.25f, 0).adaptive(0).maxSamples(256).build();
        int n20 = simulate(t2, 20, 2, .3).committed(), n60 = simulate(t2, 60, 2, .3).committed();
        require(Math.abs(n20 - n60) <= Math.max(3, n60 / 5), "sample count independent of frame rate (" + n20 + ", " + n60 + ")");
    }

    private static void speed() {
        // A fast projectile: 3 blocks per tick at 20 fps is not a teleport and leaves no gap.
        var t = Trail.motion(Point.center()).lifetime(10).build();
        var h = simulate(t, 20, 1, 3);
        var q = new Quads();
        new TrailMesher().history(h, style(t, 20, 30, 10, 0), q);
        require(h.breaks() == 0 && q.quads() >= h.count() - 1, "fast motion joined");
        for (int i = 1; i < q.quads(); i++) require(dist(q.at(i - 1, 3), q.at(i, 0)) < 1e-4, "continuous strip");
        // At 10 fps the same projectile (6 blocks per frame) still joins.
        require(simulate(t, 10, 1, 3).breaks() == 0, "fast motion at a low frame rate");
    }

    private static void adaptive() {
        var t = Trail.motion(Point.center()).lifetime(100).sampling(1, 0).adaptive(8).maxSamples(256).build();
        var straight = new TrailHistory(256);
        var curved = new TrailHistory(256);
        for (int i = 0; i <= 400; i++) {
            double time = i * .25;
            straight.offer(time, time * .2, 0, 0, 0, 0, 0, rules(t));
            double a = time * .2 / 2.0;
            curved.offer(time, 2 * Math.cos(a), 0, 2 * Math.sin(a), 0, 0, 0, rules(t));
        }
        require(curved.committed() > straight.committed() * 1.4, "curves get more samples (" + curved.committed() + " vs " + straight.committed() + ")");
        // Slow straight motion is not over-sampled by time: interval 0 means distance only.
        require(straight.committed() <= 21, "slow straight motion stays sparse");
    }

    private static void limits() {
        var t = Trail.motion(Point.center()).maxSamples(32).lifetime(200).sampling(.1f, 0).build();
        var h = new TrailHistory(32);
        for (int i = 0; i < 1000; i++) h.offer(i, i, 0, 0, 0, 0, 0, rules(t));
        require(h.committed() == 32 && h.capacity() == 32, "history bounded by its capacity");
        var q = new Quads();
        new TrailMesher().history(h, style(t, 999, 0, 10, 0), q);
        require(q.quads() == 31, "oldest samples dropped first");
        require(Math.abs(q.at(0, 0)[0] - 999) < 1e-3, "head is the newest sample");
        var cap = style(t, 999, 0, 10, 0);
        cap.segmentLimit = 10;
        var q2 = new Quads();
        require(new TrailMesher().history(h, cap, q2) == 10 && Math.abs(q2.at(0, 0)[0] - 999) < 1e-3, "segment cap trims the tail, keeps the head");
    }

    private static void teleport() {
        var t = Trail.motion(Point.center()).lifetime(40).build();
        var h = new TrailHistory(64);
        for (int i = 0; i <= 10; i++) h.offer(i, i * .3, 0, 0, 0, 0, 0, rules(t));
        for (int i = 11; i <= 20; i++) h.offer(i, 50 + i * .3, 0, 0, 0, 0, 0, rules(t));
        require(h.breaks() == 1, "teleport detected");
        var q = new Quads();
        new TrailMesher().history(h, style(t, 20, 25, 10, 0), q);
        for (int i = 0; i < q.quads(); i++) require(dist(q.at(i, 0), q.at(i, 3)) < 2, "no ribbon across the teleport");
        // A fast jump within one tick at a modest distance (speed rule).
        var h2 = new TrailHistory(64);
        h2.offer(0, 0, 0, 0, 0, 0, 0, rules(t));
        h2.offer(.05, 5, 0, 0, 0, 0, 0, rules(t));
        require(h2.breaks() == 1, "5 blocks in a twentieth of a tick breaks");
        // Anchor lost then found elsewhere (interrupt): never joined.
        var h3 = new TrailHistory(64);
        for (int i = 0; i <= 5; i++) h3.offer(i, i * .5, 0, 0, 0, 0, 0, rules(t));
        h3.interrupt();
        for (int i = 8; i <= 12; i++) h3.offer(i, i * .5, 0, 3, 0, 0, 0, rules(t));
        var q3 = new Quads();
        new TrailMesher().history(h3, style(t, 12, 0, 10, 0), q3);
        for (int i = 0; i < q3.quads(); i++) require(dist(q3.at(i, 0), q3.at(i, 3)) < 1.5, "interrupted trail not joined");
        // Time going backwards (relog, clock reset) also breaks.
        var h4 = new TrailHistory(16);
        h4.offer(100, 0, 0, 0, 0, 0, 0, rules(t));
        h4.offer(101, .5, 0, 0, 0, 0, 0, rules(t));
        h4.offer(10, 1, 0, 0, 0, 0, 0, rules(t));
        require(h4.breaks() == 1, "clock going back breaks");
    }

    private static void lifecycle() {
        var t = Trail.motion(Point.center()).lifetime(10).build();
        var h = new TrailHistory(64);
        for (int i = 0; i <= 10; i++) h.offer(i, i, 0, 0, 0, 0, 0, rules(t));
        // Stop emitting: nothing new is offered, the history decays naturally.
        int before = h.committed();
        h.expire(15, 10);
        require(h.committed() < before && !h.empty(), "decays after emission stops");
        require(h.expire(20.5, 10), "fully decayed after the lifetime");
        // Immediate clear.
        for (int i = 0; i <= 10; i++) h.offer(30 + i, i, 0, 0, 0, 0, 0, rules(t));
        h.clear();
        require(h.empty() && h.count() == 0, "clear empties at once");
        // After a clear the next sample starts fresh (no ribbon back to the old position).
        h.offer(50, 100, 0, 0, 0, 0, 0, rules(t));
        h.offer(51, 100.5, 0, 0, 0, 0, 0, rules(t));
        require(h.cut(0) && h.count() == 2, "restart after clear");
        // Bounds include the whole history (culling on the trail, not the anchor).
        var b = new double[6];
        var hb = new TrailHistory(64);
        for (int i = 0; i <= 10; i++) hb.offer(i, i * 3, 0, 0, 0, 0, 0, rules(t));
        require(hb.bounds(false, b) && b[0] == 0 && b[3] == 30, "bounds cover the history");
    }

    private static void performance() {
        // Mesher cost per segment (CPU, this machine): the trail budgets derive from it (docs/TRAILS-0.16.md).
        var t = Trail.motion(Point.center()).width(.5f).lifetime(200).maxSamples(256).sampling(.2f, 0).smoothing(3).build();
        var h = new TrailHistory(256);
        for (int i = 0; i < 256; i++) h.offer(i * .5, Math.cos(i * .1) * 5, i * .05, Math.sin(i * .1) * 5, 0, 0, 0, rules(t));
        var m = new TrailMesher();
        var sink = new TrailMesher.Sink() {
            float acc;
            @Override public void vertex(float x, float y, float z, float u, float v, int argb, float across, float soft, float glow) { acc += x + u; }
        };
        var s = style(t, 128, 0, 20, 0);
        int segs = 0;
        for (int i = 0; i < 300; i++) segs = m.history(h, s, sink);
        long start = System.nanoTime();
        int rounds = 2000;
        long total = 0;
        for (int i = 0; i < rounds; i++) total += m.history(h, s, sink);
        double ns = (System.nanoTime() - start) / (double) total;
        System.out.printf("MEASURE trails.mesher %.1f ns/segment (%d segments per trail, %d builds)%n", ns, segs, rounds);
        require(segs > 200 && ns < 5_000, "mesher cost bounded");
        // Memory: one history of 256 samples is 8 double arrays and one boolean array.
        long bytes = 256L * (8 * 8 + 1);
        System.out.printf("MEASURE trails.history %d bytes per 256-sample emitter%n", bytes);
        System.out.printf("MEASURE trails.buffer ULTRA %d KiB vertex buffer at the segment cap%n",
            TrailBudget.Limits.of(QualityProfile.ULTRA).bufferBytes() >> 10);
        require(TrailBudget.Limits.of(QualityProfile.ULTRA).bufferBytes() < 4L << 20, "ULTRA buffer under 4 MiB");
    }

    // ---------------------------------------------------------------- budget

    static final class TrailBudgetGroup {
        static void run() {
            var limits = new TrailBudget.Limits("T", 4, 1000, 8, 3, 1.5, 2);
            var b = new TrailBudget();
            // Under budget: nothing simplified.
            var light = List.of(new TrailBudget.Request(1, 1, 5, 100), new TrailBudget.Request(2, 1, 10, 100));
            var p = b.allocate(light, limits);
            require(p.levels()[0] == 0 && p.levels()[1] == 0 && p.simplified() == 0 && p.rejected() == 0, "no pressure, full detail");
            // Over budget: simplified before removed, decorative first.
            var heavy = new ArrayList<TrailBudget.Request>();
            heavy.add(new TrailBudget.Request(10, 3, 30, 600)); // critical, far
            heavy.add(new TrailBudget.Request(11, 0, 5, 600));  // decorative, near
            heavy.add(new TrailBudget.Request(12, 1, 10, 600)); // normal
            var p2 = new TrailBudget().allocate(heavy, limits);
            require(p2.levels()[0] >= 0, "critical trail kept");
            require(p2.levels()[1] >= p2.levels()[2] || p2.levels()[1] < 0, "decorative simplified or dropped first");
            require(p2.simplified() > 0, "pressure simplifies");
            int drawn = 0;
            for (int l : p2.levels()) if (l >= 0) drawn++;
            require(drawn >= 2, "coverage first: most trails stay");
            // Extreme pressure: decorative dropped, important never.
            var extreme = new ArrayList<TrailBudget.Request>();
            for (int i = 0; i < 4; i++) extreme.add(new TrailBudget.Request(20 + i, i == 0 ? 2 : 0, i, 5000));
            var p3 = new TrailBudget().allocate(extreme, limits);
            require(p3.levels()[0] >= 0 && p3.rejected() >= 1, "important kept, decorative dropped under extreme pressure");
            // Count cap: CRITICAL before DECORATIVE, then nearest.
            var many = new ArrayList<TrailBudget.Request>();
            for (int i = 0; i < 8; i++) many.add(new TrailBudget.Request(30 + i, i == 7 ? 3 : 1, i, 10));
            var p4 = new TrailBudget().allocate(many, limits);
            require(p4.levels()[7] >= 0 && p4.levels()[6] < 0 && p4.levels()[0] >= 0 && p4.rejected() == 4, "count cap by priority then distance");
            // Hysteresis: a level falls only after RELAX_FRAMES calm frames.
            var sticky = new TrailBudget();
            var hot = List.of(new TrailBudget.Request(40, 1, 1, 3000));
            int high = sticky.allocate(hot, limits).levels()[0];
            var calm = List.of(new TrailBudget.Request(40, 1, 1, 100));
            require(sticky.allocate(calm, limits).levels()[0] == high && high > 0, "level does not drop at once");
            int last = high;
            for (int i = 0; i < TrailBudget.RELAX_FRAMES * (TrailBudget.MAX_LEVEL + 1); i++) last = sticky.allocate(calm, limits).levels()[0];
            require(last == 0, "level relaxes after calm frames");
            // Alternating load does not oscillate every frame.
            var osc = new TrailBudget();
            int changes = 0, prev = -2;
            for (int i = 0; i < 200; i++) {
                int l = osc.allocate(i % 2 == 0 ? hot : calm, limits).levels()[0];
                if (prev != -2 && l != prev) changes++;
                prev = l;
            }
            require(changes <= 3, "no visible oscillation (" + changes + " changes)");
            // CPU governor.
            var gov = new TrailBudget();
            for (int i = 0; i < 25; i++) gov.measured(10, limits);
            require(gov.floor() >= 1, "sustained CPU overrun raises the floor");
            for (int i = 0; i < 400; i++) gov.measured(.1, limits);
            require(gov.floor() == 0, "calm CPU lowers it again");
            // Profiles: monotonic, with safety maxima.
            TrailBudget.Limits previous = null;
            for (var profile : QualityProfile.values()) {
                var l = TrailBudget.Limits.of(profile);
                if (previous != null) require(l.trails() >= previous.trails() && l.segments() >= previous.segments()
                    && l.subdivisions() >= previous.subdivisions(), "profiles grow from LOW to ULTRA");
                previous = l;
            }
            require(new TrailBudget.Limits("X", 9999, 999999, 999, 9, 99, 99).segments() == TrailBudget.MAX_SEGMENTS, "safety maxima");
            require(TrailBudget.Limits.of(QualityProfile.LOW).scaled(50).segments() == 1250, "user scale");
            require(TrailBudget.priority(1, true) == 2 && TrailBudget.priority(0, true) == 0, "HERO NORMAL counts as IMPORTANT");
            require(TrailBudget.subdivisions(limits, 2, 4) == 0 && TrailBudget.subdivisions(limits, 0, 4) == 3, "levels remove subdivision");
        }
    }

    // ---------------------------------------------------------------- assertions

    private static void expectRejected(Runnable action, String test) {
        try {
            action.run();
            throw new AssertionError(test + " accepted");
        } catch (IllegalArgumentException expected) { passed++; }
    }

    static void require(boolean condition, String test) {
        if (!condition) throw new AssertionError(test);
        passed++;
    }
}
