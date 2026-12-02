package dev.calamidade_awakening;

import dev.calamidade_awakening.api.BeamPathMath;
import dev.calamidade_awakening.api.TrailMesher;
import dev.calamidade_awakening.api.v1.Beam;
import dev.calamidade_awakening.api.v1.BeamPath;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Trail;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Advanced Beam &amp; Trail (0.16.5): API compatibility, path mathematics and dynamic control points, curvature and
 * adaptive tessellation, strands and branches, admission under shared pressure (HERO first), the shader packing
 * mirror, trail strands, cross-sections and caps, and a mesher cost probe. Pure; run by FrameBudgetCheck inside
 * checkBudget and alone by {@code ./gradlew testBeams}.
 */
public final class AdvancedBeamCheck {
    private AdvancedBeamCheck() {}
    private static int passed;

    public static void main(String[] args) {
        run();
        System.out.println("testBeams: " + passed + " checks passed");
    }

    static void run() {
        group("api", AdvancedBeamCheck::api);
        group("path.straight", AdvancedBeamCheck::straight);
        group("path.segmented", AdvancedBeamCheck::segmented);
        group("path.spline", AdvancedBeamCheck::spline);
        group("path.arc", AdvancedBeamCheck::arc);
        group("path.modifiers", AdvancedBeamCheck::modifiers);
        group("path.anchors", AdvancedBeamCheck::anchors);
        group("tessellation", AdvancedBeamCheck::tessellation);
        group("secondary", AdvancedBeamCheck::secondary);
        group("admission", AdvancedBeamCheck::admission);
        group("packing", AdvancedBeamCheck::packing);
        group("shader", AdvancedBeamCheck::shader);
        group("trail.extras", AdvancedBeamCheck::trailExtras);
        group("performance", AdvancedBeamCheck::performance);
    }

    private static void group(String name, Runnable body) {
        int before = passed;
        body.run();
        System.out.println("PASS beams." + name + " (" + (passed - before) + " checks)");
    }

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError("beams: " + what);
        passed++;
    }

    private static void throwsIllegal(Runnable r, String what) {
        try { r.run(); } catch (IllegalArgumentException expected) { passed++; return; }
        throw new AssertionError("beams: expected IllegalArgumentException: " + what);
    }

    private static boolean finite(float[] pts, int n) {
        for (int i = 0; i < n * BeamPathMath.STRIDE; i++) if (!Float.isFinite(pts[i])) return false;
        return true;
    }

    private static double dist(float[] p, int i, double x, double y, double z) {
        int o = i * BeamPathMath.STRIDE;
        double dx = p[o] - x, dy = p[o + 1] - y, dz = p[o + 2] - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static BeamPathMath.Motion still() {
        BeamPathMath.Motion m = new BeamPathMath.Motion();
        m.amount = 1; m.ticks = 0; m.seed = 3;
        return m;
    }

    // ---------------------------------------------------------------- api

    private static void api() {
        Beam classic = Beam.builder(Point.center(), Point.center(0, 10, 0)).build();
        require(!classic.advanced() && classic.path() == null && classic.startCap() == Beam.Cap.ROUND, "classic beam stays on the 0.9 path");
        // Appended constants never reorder the 0.9 ones (binary compatibility of the enum).
        require(Beam.Param.TO_Z.ordinal() == 17 && Beam.Param.RETRACT.ordinal() == 18
            && Beam.Param.STRAND_SPREAD.ordinal() == Beam.Param.values().length - 1, "Param constants appended");
        Beam flared = Beam.builder(Point.center(), Point.center(0, 10, 0)).endFlare(Beam.Flare.of(0xffffffff, 1, 2)).build();
        require(flared.advanced() && flared.path() == null, "a flare alone selects the path branch");
        require(Beam.builder(Point.center(), Point.center(1, 0, 0)).caps(Beam.Cap.FLAT, Beam.Cap.ROUND).build().advanced(), "caps select the path branch");
        require(Beam.builder(Point.center(), Point.center(1, 0, 0)).retract(.2f).build().advanced(), "retraction selects the path branch");
        throwsIllegal(() -> BeamPath.through(), "through without points");
        throwsIllegal(() -> BeamPath.spline(new Point[BeamPath.MAX_VIA + 1]), "too many via points");
        throwsIllegal(() -> BeamPath.straight().helix(-1, 2, 0), "negative helix");
        throwsIllegal(() -> BeamPath.straight().strands(BeamPath.MAX_STRANDS + 1, 1, 1, 0), "too many strands");
        throwsIllegal(() -> BeamPath.straight().segments(1), "one point");
        throwsIllegal(() -> Beam.Flare.of(0xffffffff, 0, 1), "zero flare size");
        throwsIllegal(() -> Beam.Flare.of(0xffffffff, 1, 1).rays(13), "too many rays");
        throwsIllegal(() -> Light.along(flared).pieces(Light.MAX_PIECES + 1), "too many light pieces");
        require(Light.along(flared).pieces(3).build().pieces() == 3, "light pieces kept");
        Beam.Flare f = Beam.Flare.of(0xff112233, 1.5f, 3).rays(6).spin(.5f).sharpness(.8f);
        require(f.rays() == 6 && f.spin() == .5f && f.sharpness() == .8f && f.size() == 1.5f && f.color() == 0xff112233, "flare copies");
        // Shape sampling: constants, then tracks clamped to range.
        Timeline tl = Timeline.builder(40).track("r", keyframe(0, 0), keyframe(40, 2)).track("amt", keyframe(0, 9)).build();
        Beam tracked = Beam.builder(Point.center(), Point.center(0, 5, 0)).path(BeamPath.straight().build())
            .track(Beam.Param.RETRACT, "r").track(Beam.Param.PATH_AMOUNT, "amt").build();
        tracked.validate(tl);
        Beam.Shape sh = tracked.sampleShape(tl.at(40));
        require(sh.retract() == 1f && sh.pathAmount() == 4f && sh.flareStart() == 1f && sh.branchGrowth() == 1f, "shape tracks clamped");
        Beam.Shape d = classic.sampleShape(tl.at(0));
        require(d.retract() == 0 && d.pathAmount() == 1 && d.flareEnd() == 1 && d.strandSpread() == 1, "shape defaults");
        Trail plain = Trail.motion(Point.center()).build();
        require(plain.ribbons() == 1 && plain.crossSection() == Trail.CrossSection.FLAT && plain.headCap() == 0, "trail defaults unchanged");
        Trail rich = Trail.motion(Point.center()).crossSection(Trail.CrossSection.TRIPLE).strands(2, 1, 2, 1).build();
        require(rich.ribbons() == 5, "ribbon count");
        require(Trail.sweep(Point.center(), Point.center(0, 1, 0)).crossSection(Trail.CrossSection.CROSS).build().ribbons() == 1,
            "sweeps ignore the cross-section");
        throwsIllegal(() -> Trail.motion(Point.center()).strands(5, 1, 1, 0), "too many trail strands");
        throwsIllegal(() -> Trail.motion(Point.center()).caps(-1, 0), "negative cap");
    }

    // ---------------------------------------------------------------- paths

    private static void straight() {
        BeamPathMath m = new BeamPathMath();
        m.control(BeamPath.Kind.STRAIGHT, new double[] {0, 0, 0, 0, 0, 10}, 2, 0, 0, null);
        require(Math.abs(m.length() - 10) < 1e-9 && m.turn() == 0, "straight length");
        BeamPath p = BeamPath.straight().build();
        require(m.adaptivePoints(p, 2, 1, 1, 0, 4, 0, 1000, "ULTRA") == 2, "straight path needs two points");
        float[] out = new float[BeamPath.MAX_POINTS * 4];
        int n = m.main(p, still(), 0, 1, 2, out, 0);
        require(n == 2 && dist(out, 0, 0, 0, 0) < 1e-6 && dist(out, 1, 0, 0, 10) < 1e-6, "straight ends exact");
        n = m.main(p, still(), .25, .75, 2, out, 0);
        require(dist(out, 0, 0, 0, 2.5) < 1e-6 && dist(out, 1, 0, 0, 7.5) < 1e-6, "retract and reveal clip the span");
        require(Math.abs(BeamPathMath.unpackFraction(out[3]) - .25f) < 1e-3 && Math.abs(BeamPathMath.unpackFraction(out[7]) - .75f) < 1e-3,
            "arc fractions of the full path");
    }

    private static void segmented() {
        BeamPathMath m = new BeamPathMath();
        double[] c = {0, 0, 0, 5, 0, 0, 5, 5, 0, 10, 5, 0};
        m.control(BeamPath.Kind.SEGMENTED, c, 4, 0, 0, null);
        require(Math.abs(m.length() - 15) < 1e-9, "polyline length");
        BeamPath p = BeamPath.through(Point.center(), Point.center()).build();
        int n = m.adaptivePoints(p, 4, 1, 1, 0, 4, 0, 1e6, "ULTRA");
        require(n == 4, "unmodified polyline keeps its corners only");
        float[] out = new float[BeamPath.MAX_POINTS * 4];
        n = m.main(p, still(), 0, 1, n, out, 0);
        require(n == 4 && dist(out, 1, 5, 0, 0) < 1e-6 && dist(out, 2, 5, 5, 0) < 1e-6, "corners exact");
        n = m.main(p, still(), 0, 2 / 3.0, 4, out, 0);
        require(n == 3 && dist(out, 2, 5, 5, 0) < 1e-6, "partial reveal stops at the corner reached");
        n = m.main(p, still(), .2, 1, 4, out, 0);
        require(dist(out, 0, 3, 0, 0) < 1e-6 && dist(out, n - 1, 10, 5, 0) < 1e-6, "retraction starts mid segment");
    }

    private static void spline() {
        BeamPathMath m = new BeamPathMath();
        double[] c = {0, 0, 0, 5, 4, 0, 10, 0, 0};
        m.control(BeamPath.Kind.SPLINE, c, 3, 0, 0, null);
        require(m.length() > Math.sqrt(41) * 2 - 1e-6 && m.length() < 14, "spline length plausible");
        require(m.turn() > Math.toRadians(60), "spline curvature measured");
        double[] q = new double[3];
        double best = 1e9;
        for (int i = 0; i <= 200; i++) { m.base(i / 200.0, q); best = Math.min(best, Math.hypot(q[0] - 5, q[1] - 4)); }
        require(best < 1e-3, "spline passes through its control point");
        BeamPath p = BeamPath.spline(Point.center()).build();
        int near = m.adaptivePoints(p, 3, 1, 1, 0, 4, 0, 2000, "ULTRA");
        require(near > 6 && near <= 32, "curved path tessellated: " + near);
        float[] out = new float[BeamPath.MAX_POINTS * 4];
        int n = m.main(p, still(), 0, 1, near, out, 0);
        require(finite(out, n) && dist(out, 0, 0, 0, 0) < 1e-6 && dist(out, n - 1, 10, 0, 0) < 1e-6, "spline ends attached");
        // Arc-length parametrisation: consecutive points nearly evenly spaced.
        double min = 1e9, max = 0;
        for (int i = 1; i < n; i++) {
            int o = (i - 1) * 4;
            double d = dist(out, i, out[o], out[o + 1], out[o + 2]);
            min = Math.min(min, d); max = Math.max(max, d);
        }
        require(max / min < 1.25, "even spacing along the curve: " + min + ".." + max);
    }

    private static void arc() {
        BeamPathMath m = new BeamPathMath();
        m.control(BeamPath.Kind.ARC, new double[] {0, 0, 0, 20, 0, 0}, 2, 4, 0, null);
        double[] q = new double[3];
        m.base(.5, q);
        require(Math.abs(q[0] - 10) < .2 && Math.abs(q[1] - 4) < .05, "bow at the middle: " + q[0] + "," + q[1]);
        m.control(BeamPath.Kind.ARC, new double[] {0, 0, 0, 20, 0, 0}, 2, 0, 3, null);
        m.base(.5, q);
        require(Math.abs(Math.abs(q[2]) - 3) < .05 && Math.abs(q[1]) < 1e-6, "side bow");
        // Vertical chord: the bow follows the fallback (instance forward), not a degenerate up.
        m.control(BeamPath.Kind.ARC, new double[] {0, 0, 0, 0, 30, 0}, 2, 5, 0, new double[] {0, 0, 1});
        m.base(.5, q);
        require(Math.abs(q[2] - 5) < .1 && Math.abs(q[1] - 15) < .5, "vertical arc bows toward the fallback");
    }

    private static void modifiers() {
        BeamPathMath m = new BeamPathMath();
        m.control(BeamPath.Kind.STRAIGHT, new double[] {0, 0, 0, 0, 0, 20}, 2, 0, 0, null);
        BeamPath helix = BeamPath.straight().helix(1.5f, 4, 0).build();
        float[] out = new float[BeamPath.MAX_POINTS * 4];
        int n = m.main(helix, still(), 0, 1, 32, out, 0);
        require(dist(out, 0, 0, 0, 0) < 1e-6 && dist(out, n - 1, 0, 0, 20) < 1e-6, "helix attached at both ends");
        int mid = n / 2, o = mid * 4;
        double radial = Math.hypot(out[o], out[o + 1]);
        require(Math.abs(radial - 1.5) < 1e-3, "helix radius in the middle: " + radial);
        BeamPathMath.Motion zero = still();
        zero.amount = 0;
        m.main(helix, zero, 0, 1, 32, out, 0);
        require(Math.hypot(out[o], out[o + 1]) < 1e-9, "path amount 0 removes the modifiers");
        BeamPath jag = BeamPath.straight().jitter(.8f, 2, 10).build();
        float[] a = new float[128], b = new float[128], c = new float[128];
        BeamPathMath.Motion t0 = still(), t1 = still(), t2 = still();
        t0.ticks = 0; t1.ticks = 1; t2.ticks = 4;   // 10 rerolls/s: slots 0, 0, 2
        m.main(jag, t0, 0, 1, 16, a, 0);
        m.main(jag, t1, 0, 1, 16, b, 0);
        m.main(jag, t2, 0, 1, 16, c, 0);
        boolean same = true, differs = false;
        for (int i = 0; i < 64; i++) { same &= a[i] == b[i]; differs |= a[i] != c[i]; }
        require(same && differs, "jitter deterministic inside a slot, rerolled across slots");
        require(dist(a, 0, 0, 0, 0) < 1e-6 && dist(a, 15, 0, 0, 20) < 1e-6, "jitter attached");
        double maxOff = 0;
        for (int i = 0; i < 16; i++) maxOff = Math.max(maxOff, Math.hypot(a[i * 4], a[i * 4 + 1]));
        require(maxOff > .05 && maxOff <= .8 * Math.sqrt(2) + 1e-6, "jitter bounded by its amplitude: " + maxOff);
        BeamPath taper = BeamPath.straight().taper(Trail.Curve.linear(1, 0)).build();
        m.main(taper, still(), 0, 1, 3, out, 0);
        require(Math.abs(BeamPathMath.unpackWidth(out[3]) - 1) < 1e-3 && Math.abs(BeamPathMath.unpackWidth(out[7]) - .5f) < 1e-2
            && BeamPathMath.unpackWidth(out[11]) < 1e-3, "taper packed per point");
        BeamPathMath.Motion wave = still();
        wave.waveAmplitude = .5f; wave.waveLength = 5;
        n = m.main(BeamPath.straight().build(), wave, 0, 1, 32, out, 0);
        double w = 0;
        for (int i = 0; i < n; i++) w = Math.max(w, Math.hypot(out[i * 4], out[i * 4 + 1]));
        require(w > .3 && w <= .5 + 1e-6, "beam wave baked into the path");
    }

    private static void anchors() {
        // Dynamic control points: the path is rebuilt from the resolved points every frame and follows them exactly.
        BeamPathMath m = new BeamPathMath();
        BeamPath p = BeamPath.spline(Point.anchor(0, 1, 0)).oscillate(.4f, 3, .2f).build();
        float[] a = new float[128], b = new float[128];
        m.control(p.kind(), new double[] {0, 0, 0, 3, 2, 4, 0, 0, 10}, 3, 0, 0, null);
        int n = m.main(p, still(), 0, 1, 20, a, 0);
        m.control(p.kind(), new double[] {7, -2, 5, 10, 0, 9, 7, -2, 15}, 3, 0, 0, null);
        m.main(p, still(), 0, 1, 20, b, 0);
        double err = 0;
        for (int i = 0; i < n; i++) {
            err = Math.max(err, Math.abs(b[i * 4] - a[i * 4] - 7));
            err = Math.max(err, Math.abs(b[i * 4 + 1] - a[i * 4 + 1] + 2));
            err = Math.max(err, Math.abs(b[i * 4 + 2] - a[i * 4 + 2] - 5));
        }
        require(err < 1e-3, "a translated rig translates the whole path: " + err);
        // Collapsed control points never produce NaN.
        m.control(BeamPath.Kind.SPLINE, new double[] {1, 1, 1, 1, 1, 1, 1, 1, 1}, 3, 0, 0, null);
        n = m.main(BeamPath.spline(Point.center()).helix(1, 3, 1).build(), still(), 0, 1, 16, a, 0);
        require(finite(a, n), "degenerate path stays finite");
        m.control(BeamPath.Kind.ARC, new double[] {0, 0, 0, Double.NaN, 0, 0}, 2, 1, 1, null);
        n = m.main(BeamPath.arc(1, 1).build(), still(), 0, 1, 8, a, 0);
        require(finite(a, n), "NaN control point sanitized");
    }

    private static void tessellation() {
        BeamPathMath m = new BeamPathMath();
        m.control(BeamPath.Kind.STRAIGHT, new double[] {0, 0, 0, 0, 0, 40}, 2, 0, 0, null);
        BeamPath helix = BeamPath.straight().helix(1, 8, 1).build();
        int near = m.adaptivePoints(helix, 2, 1, 1, 0, 4, 0, 3000, "ULTRA");
        int far = m.adaptivePoints(helix, 2, 1, 1, 0, 4, 0, 30, "ULTRA");
        int low = m.adaptivePoints(helix, 2, 1, 1, 0, 4, 0, 3000, "LOW");
        int half = m.adaptivePoints(helix, 2, .5, 1, 0, 4, 0, 3000, "ULTRA");
        require(near == 32 && far == 6 && low == 12, "coverage and quality caps: " + near + "/" + far + "/" + low);
        require(half < near || near == 32, "a half-revealed span asks for fewer points");
        int requested = m.adaptivePoints(BeamPath.straight().helix(1, 8, 1).segments(10).build(), 2, 1, 1, 0, 4, 0, 3000, "ULTRA");
        require(requested == 10, "the request caps the points");
        m.control(BeamPath.Kind.ARC, new double[] {0, 0, 0, 40, 0, 0}, 2, 2, 0, null);
        int gentle = m.adaptivePoints(BeamPath.arc(2, 0).build(), 2, 1, 1, 0, 4, 0, 3000, "ULTRA");
        m.control(BeamPath.Kind.ARC, new double[] {0, 0, 0, 40, 0, 0}, 2, 20, 0, null);
        int strong = m.adaptivePoints(BeamPath.arc(20, 0).build(), 2, 1, 1, 0, 4, 0, 3000, "ULTRA");
        require(strong > gentle, "curvature asks for points: " + gentle + " < " + strong);
        require(BeamPathMath.qualityCap("LOW") < BeamPathMath.qualityCap("BALANCED")
            && BeamPathMath.qualityCap("BALANCED") < BeamPathMath.qualityCap("HIGH")
            && BeamPathMath.qualityCap("ULTRA") == BeamPath.MAX_POINTS, "quality caps ordered");
        require(BeamPathMath.pointBudget("LOW") < BeamPathMath.pointBudget("BALANCED")
            && BeamPathMath.pointBudget("HIGH") < BeamPathMath.pointBudget("ULTRA"), "point budgets ordered");
    }

    private static void secondary() {
        BeamPathMath m = new BeamPathMath();
        m.control(BeamPath.Kind.STRAIGHT, new double[] {0, 0, 0, 0, 0, 30}, 2, 0, 0, null);
        BeamPath p = BeamPath.straight().strands(3, .5f, 4, 1).branches(4, 5, 40, 8).build();
        float[] main = new float[128], st = new float[128], br = new float[128];
        int n = m.main(p, still(), 0, 1, 24, main, 0);
        int k = m.strand(p, 1, 3, 2, 0, st, 0);
        require(k == n, "a strand follows the main tessellation");
        int mid = n / 2;
        double r = dist(st, mid, main[mid * 4], main[mid * 4 + 1], main[mid * 4 + 2]);
        require(Math.abs(r - 1.0) < 1e-3, "strand radius × spread: " + r);
        require(dist(st, 0, 0, 0, 0) < 1e-6, "strands attached at the ends");
        int b = m.branch(p, 0, 1, 0, 9, br, 0);
        require(b == BeamPath.BRANCH_POINTS, "branch points");
        double onPath = Math.hypot(br[0], br[1]);
        require(onPath < 1e-3 && br[2] > 3 && br[2] < 27, "branch starts on the path, inside its middle");
        double reach = dist(br, b - 1, br[0], br[1], br[2]);
        require(reach > 1 && reach <= 5 * 1.3, "branch length bounded: " + reach);
        require(BeamPathMath.unpackWidth(br[(b - 1) * 4 + 3]) < BeamPathMath.unpackWidth(br[3]), "branch narrows to its tip");
        require(m.branch(p, 0, 0, 0, 9, br, 0) == 0, "no growth, no branch");
        m.main(p, still(), 0, .1, 4, main, 0);
        int outside = 0;
        for (int i = 0; i < 8; i++) if (m.branch(p, i, 1, 0, 9, br, 0) == 0) outside++;
        require(outside == 8, "branches never start outside the drawn span");
        require(BeamPathMath.strandsAllowed("LOW", 5) == 1 && BeamPathMath.strandsAllowed("BALANCED", 5) == 3
            && BeamPathMath.strandsAllowed("HIGH", 5) == 5, "strands per profile");
        require(BeamPathMath.branchesAllowed("LOW", 6) == 0 && BeamPathMath.branchesAllowed("BALANCED", 6) == 3
            && BeamPathMath.branchesAllowed("ULTRA", 6) == 6, "branches per profile");
        double[] sphere = new double[4];
        BeamPathMath.bounds(main, 0, 4, .5, sphere);
        boolean inside = true;
        for (int i = 0; i < 4; i++) inside &= dist(main, i, sphere[0], sphere[1], sphere[2]) <= sphere[3] - .5 + 1e-6;
        require(inside, "bounding sphere contains every point plus the reach");
    }

    private static void admission() {
        // HERO first: requests are in priority order; under pressure primaries scale down before any is dropped and
        // secondaries go first.
        List<BeamPathMath.Request> rq = new ArrayList<>();
        rq.add(new BeamPathMath.Request(32, 4, 2, 4)); // HERO beam
        rq.add(new BeamPathMath.Request(32, 4, 2, 4)); // NORMAL
        rq.add(new BeamPathMath.Request(2, 2, 0, 0));  // NORMAL straight
        var full = BeamPathMath.plan(rq, 128, 4096);
        require(full.rows() == 3 + 4 + 8 && full.scaled() == 0 && full.dropped() == 0, "everything fits");
        var tight = BeamPathMath.plan(rq, 128, 40);
        require(tight.points()[0] >= 4 && tight.points()[1] >= 4 && tight.points()[2] == 2 && tight.scaled() == 2,
            "primaries scaled, none dropped");
        require(tight.strands()[0] + tight.branches()[0] + tight.strands()[1] + tight.branches()[1] < 12, "secondaries dropped first");
        var rows = BeamPathMath.plan(rq, 5, 4096);
        require(rows.rows() == 5 && rows.strands()[0] == 2 && rows.strands()[1] == 0, "row cap: HERO secondaries admitted first");
        var none = BeamPathMath.plan(rq, 2, 4096);
        require(none.points()[0] > 0 && none.points()[1] > 0 && none.points()[2] == 0, "row cap keeps the first primaries");
        require(none.total() <= 4096 && tight.total() <= 40 + 2 * 4, "points within budget (minimum silhouettes aside)");
    }

    private static void packing() {
        java.util.Random rnd = new java.util.Random(5);
        boolean ok = true;
        for (int i = 0; i < 2000; i++) {
            double w = rnd.nextDouble() * 8, s = rnd.nextDouble();
            float p = BeamPathMath.pack(w, s);
            ok &= Math.abs(BeamPathMath.unpackWidth(p) - w) <= .5 / 256 + 1e-6 && Math.abs(BeamPathMath.unpackFraction(p) - s) <= .5 / 4095 + 1e-6;
        }
        require(ok, "pack round trip (2000 random values)");
        require(BeamPathMath.pack(Double.NaN, Double.POSITIVE_INFINITY) == BeamPathMath.pack(1, 0), "non-finite packing falls back");
        require(BeamPathMath.pack(8, 1) < (1 << 24), "packed values exact in single precision");
    }

    private static void shader() {
        // The GLSL decoding mirrors the Java packing, and the classic rows keep the 0.16.4 formulas.
        try {
            String fsh = Files.readString(Path.of("src/main/resources/assets/calamidade_awakening/shaders/fx/beams.fsh"));
            require(fsh.contains("floor(pk / 4096.0) / 256.0") && fsh.contains("(pk - floor(pk / 4096.0) * 4096.0) / 4095.0"),
                "GLSL unpacking mirrors BeamPathMath");
            // Mesa rejects GLSL reserved words that glslangValidator accepts ("packed" broke the pass in game once).
            String code = fsh.replaceAll("//[^\n]*", "");
            var reserved = java.util.regex.Pattern.compile("\\b(packed|input|output|filter|sizeof|cast|namespace|using|partition|active"
                + "|superp|half|fixed|external|interface|union|typedef|template|goto|inline|noinline|volatile|public|extern"
                + "|sample|common|resource|subroutine)\\b").matcher(code);
            require(!reserved.find(), "no reserved GLSL word used as an identifier in beams.fsh" + (reserved.hitEnd() ? "" : ": " + reserved.group()));
            require(fsh.contains("for (int j = 1; j < 32; j++)") && BeamPath.MAX_POINTS == 32, "shader loop bound matches MAX_POINTS");
            require(fsh.contains("if (dot(cp, cp) > rad * rad) continue;"), "bounding sphere test before the segment loop");
            require(fsh.contains("sFull = hit.y * reveal;") && fsh.contains("along = hit.y * len;"), "classic rows keep the 0.16.4 coordinates");
        } catch (java.io.IOException e) {
            throw new AssertionError("beams: cannot read beams.fsh", e);
        }
    }

    // ---------------------------------------------------------------- trails

    private static final class Count implements TrailMesher.Sink {
        int vertices;
        double maxAbs;
        boolean finite = true;
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
        @Override public void vertex(float x, float y, float z, float u, float v, int argb, float across, float softness, float glow) {
            vertices++;
            finite &= Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z);
            maxAbs = Math.max(maxAbs, Math.abs(y));
            minX = Math.min(minX, x); maxX = Math.max(maxX, x);
        }
    }

    private static int mesh(Trail tr, int extras, Count sink) {
        TrailMesher mesher = new TrailMesher();
        TrailMesher.Style s = new TrailMesher.Style();
        s.trail = tr;
        s.state = tr.sample(Timeline.builder(20).build().at(0));
        s.camX = 0; s.camY = 50; s.camZ = 0;
        s.extras = extras;
        int n = 20;
        double[] xs = new double[n], ys = new double[n], zs = new double[n], ages = new double[n];
        for (int i = 0; i < n; i++) { xs[i] = i; ys[i] = 0; zs[i] = 0; ages[i] = 1 - i / (n - 1.0); }
        return mesher.path(xs, ys, zs, ages, n, s, sink);
    }

    private static void trailExtras() {
        Trail plain = Trail.path(Point.center(), Trail.Paths.line(10)).width(1).build();
        Count a = new Count();
        int base = mesh(plain, Integer.MAX_VALUE, a);
        require(base == 19 && a.vertices == base * 4, "plain trail unchanged: one ribbon");
        Trail rich = Trail.path(Point.center(), Trail.Paths.line(10)).width(1).crossSection(Trail.CrossSection.CROSS)
            .strands(2, .8f, 2, 0).build();
        Count b = new Count();
        int all = mesh(rich, Integer.MAX_VALUE, b);
        require(all == base * 4 && b.finite, "cross-section and strands multiply the segments: " + all);
        Count c = new Count();
        require(mesh(rich, 0, c) == base, "LOW allowance: main ribbon only");
        require(b.maxAbs > .45, "cross ribbon turned out of the camera plane: " + b.maxAbs);
        Trail capped = Trail.path(Point.center(), Trail.Paths.line(10)).width(1).caps(3, 3).build();
        TrailMesher mesher = new TrailMesher();
        TrailMesher.Style s = new TrailMesher.Style();
        s.trail = capped;
        s.state = capped.sample(Timeline.builder(20).build().at(0));
        s.camX = 0; s.camY = 50; s.camZ = 0;
        List<float[]> verts = new ArrayList<>();
        mesher.path(new double[] {0, 1, 2, 3, 4, 5, 6, 7, 8, 9}, new double[10], new double[10],
            new double[] {1, .9, .8, .7, .6, .5, .4, .3, .2, 0}, 10, s, (x, y, z, u, v, argb, across, soft, glow) -> verts.add(new float[] {x, y, z}));
        float headSpan = Math.abs(verts.get(0)[2] - verts.get(1)[2]);
        float midSpan = Math.abs(verts.get(16)[2] - verts.get(17)[2]);
        require(headSpan < 1e-4 && Math.abs(midSpan - 1) < 1e-3, "rounded cap closes the head: " + headSpan + " / " + midSpan);
        require(Math.abs(TrailMeshProbe.roundCap(.5) - Math.sqrt(.75)) < 1e-9, "circular cap profile");
    }

    /** Access to the package-private cap profile through reflection (the mesher keeps it package-private). */
    private static final class TrailMeshProbe {
        static double roundCap(double x) {
            try {
                var m = TrailMesher.class.getDeclaredMethod("roundCap", double.class);
                m.setAccessible(true);
                return (double) m.invoke(null, x);
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        }
    }

    // ---------------------------------------------------------------- cost

    private static void performance() {
        BeamPathMath m = new BeamPathMath();
        BeamPath p = BeamPath.spline(Point.center(), Point.center()).helix(.6f, 6, 1).jitter(.3f, 1, 10)
            .strands(3, .4f, 3, 1).branches(4, 4, 40, 8).build();
        float[] out = new float[128];
        double[] ctrl = {0, 0, 0, 4, 6, 10, -3, 2, 20, 0, 0, 30};
        BeamPathMath.Motion mo = still();
        // Warm-up, then a frame's worth of ULTRA work: 128 rows (32 primaries with 3 strands each).
        for (int i = 0; i < 2000; i++) { m.control(p.kind(), ctrl, 4, 0, 0, null); m.main(p, mo, 0, 1, 32, out, 0); }
        long t0 = System.nanoTime();
        int frames = 200;
        for (int f = 0; f < frames; f++) {
            for (int b = 0; b < 32; b++) {
                mo.ticks = f + b;
                m.control(p.kind(), ctrl, 4, 0, 0, null);
                m.main(p, mo, 0, 1, 32, out, 0);
                for (int k = 0; k < 3; k++) m.strand(p, k, 3, 1, mo.ticks, out, 0);
            }
        }
        double ms = (System.nanoTime() - t0) / 1e6 / frames;
        System.out.printf("  beam path CPU: %.3f ms per frame for 32 curved primaries + 96 strands (ULTRA, this JVM)%n", ms);
        require(ms < 8, "path tessellation stays cheap on the CPU: " + ms + " ms");
    }
}
