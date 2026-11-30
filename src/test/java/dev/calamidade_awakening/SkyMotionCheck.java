package dev.calamidade_awakening;

import dev.calamidade_awakening.api.CelestialMath;
import dev.calamidade_awakening.api.SkyMotionMath;
import dev.calamidade_awakening.api.SkyObjectsMath;
import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Nebula;
import dev.calamidade_awakening.api.v1.SkyAnchor;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.SkyImpostor;
import dev.calamidade_awakening.api.v1.SkyMotion;
import dev.calamidade_awakening.api.v1.StarField;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Celestial motion and anchoring (0.16.2 hotfix B): the shared orbit formula, moving frames, follow and satellite
 * geometry, group motion, parent lookup, hierarchy depth, cycles, missing parents, order independence, legacy defaults.
 */
final class SkyMotionCheck {
    private SkyMotionCheck() {}

    static void run() {
        orbits();
        frames();
        hierarchy();
        failures();
        api();
        System.out.println("SkyMotionCheck PASS");
    }

    /** The orbit is the celestial custom orbit and the vanilla sun path; one turn per period; node, retrograde, speed. */
    private static void orbits() {
        for (double turns = 0; turns < 1; turns += .0625)
            for (double incl : new double[] {0, 25, -60}) {
                double a = turns * Math.PI * 2, i = Math.toRadians(incl);
                double[] p = SkyMotionMath.orbitPoint(turns, incl, 0);
                near(p, new double[] {-Math.sin(a), Math.cos(a) * Math.cos(i), Math.cos(a) * Math.sin(i)}, 1e-12,
                    "orbit point = the celestial custom-orbit formula");
                var d = CelestialMath.onOrbit(turns, incl, true);
                near(new double[] {d.x(), d.y(), d.z()}, new double[] {-p[0], -p[1], -p[2]}, 1e-12, "celestial uses the shared formula");
            }
        for (double tod = 0; tod < 1; tod += .1) {
            var sun = dev.calamidade_awakening.api.SkyMath.sunDirection(tod);
            near(SkyMotionMath.orbitPoint(tod, 0, 0), new double[] {sun.x(), sun.y(), sun.z()}, 1e-12, "orbit(24000) is the vanilla sun path");
        }
        var orbit = SkyMotion.orbit(24000).build();
        near(SkyMotionMath.angle(orbit, 6000), Math.PI / 2, 1e-9, "a quarter period = a quarter turn (west)");
        near(SkyMotionMath.angle(orbit, 24000 * 1000.0 + 6000), Math.PI / 2, 1e-6, "long worlds keep precision");
        near(SkyMotionMath.angle(SkyMotion.orbit(24000).retrograde().build(), 6000), -Math.PI / 2, 1e-9, "retrograde");
        near(SkyMotionMath.angle(SkyMotion.orbit(24000).speed(4).build(), 1500), Math.PI / 2, 1e-9, "speed multiplies time");
        near(SkyMotionMath.angle(SkyMotion.orbit(24000).phase(90).build(), 0), Math.PI / 2, 1e-9, "phase in degrees");
        double[] noded = SkyMotionMath.orbitPoint(.25, 0, 90);
        near(noded, SkyObjectsMath.direction(180, 0), 1e-9, "node 90 turns the west point of the path to the north");
        // Right of the frame is the direction of travel.
        double[] f0 = SkyMotionMath.orbitFrame(.3, 20, 40), f1 = SkyMotionMath.orbitFrame(.3001, 20, 40);
        double[] travel = {f1[6] - f0[6], f1[7] - f0[7], f1[8] - f0[8]};
        require(dot(travel, new double[] {-f0[0], -f0[1], -f0[2]}) > 0, "right = direction of travel");
    }

    /** Orthonormal right-handed frames; relative directions; satellites; follow keeps the offset rigidly. */
    private static void frames() {
        for (double a = 0; a < 7; a += .37) orthonormal(SkyMotionMath.orbitFrame(a, a * 13 % 90 - 45, a * 50), "orbit frame");
        orthonormal(SkyMotionMath.upright(new double[] {0, 1, 0}), "upright at the zenith");
        orthonormal(SkyMotionMath.upright(new double[] {.3, .2, -.9}), "upright");
        double[] parent = SkyMotionMath.orbitFrame(1.1, 30, 10);
        near(SkyMotionMath.forward(SkyMotionMath.at(parent, 0, 0)), SkyMotionMath.forward(parent), 1e-12, "(0, 0) is the point");
        double[] child = SkyMotionMath.at(parent, 0, 15);
        near(angle(SkyMotionMath.forward(child), SkyMotionMath.forward(parent)), 15, 1e-9, "relative offset keeps its angle");
        // Satellite: radius kept, front and back halves with an inclination.
        for (double a = 0; a < 6.2; a += .3) {
            double[] s = SkyMotionMath.satellite(10, 60, a);
            double[] f = SkyMotionMath.forward(SkyMotionMath.at(parent, s[0], s[1]));
            double sep = angle(f, SkyMotionMath.forward(parent));
            require(sep <= 10 + 1e-6 && sep >= 10 * Math.cos(Math.toRadians(60)) - 1e-6, "satellite inside its ellipse");
            require((s[2] > 0) == (Math.sin(a) <= 1e-12), "upper half behind with a positive inclination");
        }
        double[] faceOn = SkyMotionMath.satellite(8, 0, 1.3);
        require(faceOn[2] > 0 && Math.abs(Math.hypot(faceOn[0], faceOn[1]) - 8) < 1e-9, "face-on circle, always in front");
    }

    /** A planet orbits; its rings follow (same frame, one calculation); a moonlet circles it; a field follows the moon. */
    private static void hierarchy() {
        SkyMotion orbit = SkyMotion.orbit(4800).inclination(25).node(30).build();
        var planet = node(1, "planet", orbit, 0, 0);
        var rings = node(1, "rings", SkyMotion.follow(SkyAnchor.object("planet")).build(), 0, 0);
        var moonlet = node(1, null, SkyMotion.satellite(SkyAnchor.object("planet"), 9, 1200).inclination(60).build(), 0, 0);
        var field = node(2, null, SkyMotion.follow(SkyAnchor.moon()).build(), 0, 0);
        var legacy = node(3, null, null, 0, 0);
        double day = 7777, tod = .37;
        var sun = new SkyMotionMath.Body(SkyMotionMath.orbitFrame(2 * Math.PI * tod, 0, 0), 1);
        var moon = new SkyMotionMath.Body(SkyMotionMath.orbitFrame(2 * Math.PI * tod + Math.PI, 0, 0), .5f);
        int failed = SkyMotionMath.resolve(new ArrayList<>(List.of(rings, moonlet, field, planet, legacy)), day, tod, sun, moon);
        require(failed == 0, "no fallback");
        near(planet.frame, SkyMotionMath.orbitFrame(SkyMotionMath.angle(orbit, day - 6000), 25, 30), 1e-12, "planet on its orbit");
        require(rings.frame == planet.anchor, "rings reuse the planet's resolved frame (no second calculation)");
        near(angle(SkyMotionMath.forward(moonlet.frame), SkyMotionMath.forward(planet.frame)), 0, 9 + 1e-6, "moonlet within 9 degrees");
        require(moonlet.parent == planet, "satellite knows its parent (draw order)");
        near(SkyMotionMath.forward(field.frame), SkyMotionMath.forward(moon.frame()), 1e-12, "a field follows the moon's resolved direction");
        require(field.visibility == 1, "visibility is not inherited by default");
        near(legacy.frame, SkyObjectsMath.frame(tod, true, 0), 1e-12, "no motion = the celestial frame of before (celestial(true))");
        var hidden = node(2, null, SkyMotion.follow(SkyAnchor.moon()).inheritVisibility(true).build(), 0, 0);
        SkyMotionMath.resolve(new ArrayList<>(List.of(hidden)), day, tod, sun, moon);
        require(hidden.visibility == .5f, "inherited visibility");
        var upright = node(2, null, SkyMotion.follow(SkyAnchor.moon()).inheritRotation(false).build(), 0, 0);
        SkyMotionMath.resolve(new ArrayList<>(List.of(upright)), day, tod, sun, moon);
        near(upright.frame, SkyMotionMath.upright(SkyMotionMath.forward(moon.frame())), 1e-12, "upright without inherited rotation");
        // Same id in two groups: the child's own group wins, else the first (most important) in the list.
        var a = node(5, "twin", SkyMotion.orbit(1000).build(), 0, 0);
        var b = node(6, "twin", SkyMotion.orbit(3000).phase(90).build(), 0, 0);
        var childOf6 = node(6, null, SkyMotion.follow(SkyAnchor.object("twin")).build(), 0, 0);
        var childOf7 = node(7, null, SkyMotion.follow(SkyAnchor.object("twin")).build(), 0, 0);
        SkyMotionMath.resolve(new ArrayList<>(List.of(a, b, childOf6, childOf7)), day, tod, sun, moon);
        require(childOf6.frame == b.anchor && childOf7.frame == a.anchor, "parent lookup: same group first, then list order");
        // Attachment point of a parent picture: its own direction inside its frame.
        var offsetParent = node(8, "p", SkyMotion.orbit(2000).build(), 12, -5);
        var follower = node(8, null, SkyMotion.follow(SkyAnchor.object("p")).build(), 0, 0);
        SkyMotionMath.resolve(new ArrayList<>(List.of(follower, offsetParent)), day, tod, sun, moon);
        near(SkyMotionMath.forward(follower.frame), SkyMotionMath.forward(SkyMotionMath.at(offsetParent.frame, 12, -5)), 1e-12,
            "children attach to the parent picture's own point");
    }

    /** Missing parents, cycles and chains past MAX_DEPTH fall back, the same whatever the visiting order. */
    private static void failures() {
        var sun = new SkyMotionMath.Body(SkyMotionMath.IDENTITY, 1);
        var missing = node(1, null, SkyMotion.follow(SkyAnchor.object("nobody")).build(), 0, 0);
        var missingFixed = node(1, null, SkyMotion.follow(SkyAnchor.object("nobody")).whenMissing(SkyMotion.Fallback.FIXED).build(), 0, 0);
        int f = SkyMotionMath.resolve(new ArrayList<>(List.of(missing, missingFixed)), 0, .2, sun, sun);
        require(f == 2 && missing.frame == null && missingFixed.frame == SkyMotionMath.IDENTITY, "missing parent: HIDE / FIXED");
        var noMoon = node(1, null, SkyMotion.follow(SkyAnchor.moon()).build(), 0, 0);
        SkyMotionMath.resolve(new ArrayList<>(List.of(noMoon)), 0, Double.NaN, null, null);
        require(noMoon.frame == null && noMoon.fellBack, "no body: fallback");
        var x = node(1, "x", SkyMotion.follow(SkyAnchor.object("y")).build(), 0, 0);
        var y = node(1, "y", SkyMotion.follow(SkyAnchor.object("x")).whenMissing(SkyMotion.Fallback.FIXED).build(), 0, 0);
        var self = node(1, "self", SkyMotion.follow(SkyAnchor.object("self")).build(), 0, 0);
        f = SkyMotionMath.resolve(new ArrayList<>(List.of(x, y, self)), 0, .2, sun, sun);
        require(f == 3 && x.frame == null && y.frame == SkyMotionMath.IDENTITY && self.frame == null, "cycles fall back");
        // A chain: root + MAX_DEPTH links is fine, one more link breaks it — in any visiting order.
        for (int trial = 0; trial < 6; trial++) {
            List<SkyMotionMath.Node> chain = new ArrayList<>();
            chain.add(node(1, "n0", SkyMotion.orbit(2400).build(), 0, 0));
            for (int k = 1; k <= SkyMotion.MAX_DEPTH + 1; k++)
                chain.add(node(1, "n" + k, SkyMotion.follow(SkyAnchor.object("n" + (k - 1))).build(), 0, 0));
            List<SkyMotionMath.Node> shuffled = new ArrayList<>(chain);
            Collections.shuffle(shuffled, new java.util.Random(trial));
            SkyMotionMath.resolve(shuffled, 1234, .2, sun, sun);
            require(chain.get(SkyMotion.MAX_DEPTH).frame != null && chain.get(SkyMotion.MAX_DEPTH + 1).frame == null,
                "depth limit independent of the order (trial " + trial + ")");
            for (int k = 1; k <= SkyMotion.MAX_DEPTH; k++)
                near(SkyMotionMath.forward(chain.get(k).frame), SkyMotionMath.forward(chain.get(0).frame), 1e-12, "chain follows the root");
        }
    }

    /** Builders: legacy defaults unchanged, relative motions put an unplaced picture on the point, validation. */
    private static void api() {
        var plain = SkyImage.of("ns:p.png").build();
        require(plain.motion() == null && plain.effectiveMotion().mode() == SkyMotion.Mode.FIXED && plain.elevation() == 30,
            "an image without a motion keeps its behavior");
        require(SkyImage.of("ns:p.png").celestial(true).build().effectiveMotion().mode() == SkyMotion.Mode.CELESTIAL, "celestial(true)");
        var onPoint = SkyImage.of("ns:p.png").motion(SkyMotion.orbit(2400).build()).build();
        require(onPoint.azimuth() == 0 && onPoint.elevation() == 0, "relative motion: an unplaced picture sits on the point");
        var offset = SkyImage.of("ns:p.png").direction(5, 7).motion(SkyMotion.orbit(2400).build()).build();
        require(offset.azimuth() == 5 && offset.elevation() == 7, "an explicit direction is the offset");
        require(SkyImage.of("ns:p.png").direction(5, 7).motion(SkyMotion.fixed()).build().elevation() == 7, "FIXED keeps world directions");
        require(StarField.random(1, 10).build().effectiveMotion().mode() == SkyMotion.Mode.CELESTIAL, "star fields turn with the sky by default");
        require(Nebula.cloud(0, 0, 10).id("veil").build().id().equals("veil"), "nebula id");
        var imp = SkyImpostor.of("ns:ship").motion(SkyMotion.satellite(SkyAnchor.sun(), 20, 600).build()).build();
        require(imp.azimuth() == 0 && imp.elevation() == 0, "impostor on the point");
        fails(() -> SkyAnchor.object("Bad-Id"), "id pattern");
        fails(() -> SkyImage.of("ns:p.png").id("x y"), "builder id pattern");
        fails(() -> SkyMotion.orbit(5), "period floor");
        fails(() -> SkyMotion.satellite(SkyAnchor.moon(), 95, 100), "radius cap");
        fails(() -> SkyMotion.orbit(100).speed(0), "speed > 0");
        fails(() -> SkyMotion.orbit(100).inclination(91), "inclination range");
        require(SkyAnchor.moon().equals(SkyAnchor.moon()) && SkyAnchor.object("a").equals(SkyAnchor.object("a")), "anchor equality");
        require(Celestial.moon().texture("ns:m.png").orbit(2400, 0).build().orbit() == Celestial.Orbit.CUSTOM, "celestial orbits unchanged");
    }

    // ------------------------------------------------------------------ helpers

    private static SkyMotionMath.Node node(long group, String id, SkyMotion motion, double az, double el) {
        return new SkyMotionMath.Node(group, id, motion, true, 0, az, el, 0, 1);
    }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private static double angle(double[] a, double[] b) {
        return Math.toDegrees(Math.acos(Math.clamp(dot(a, b) / Math.sqrt(dot(a, a) * dot(b, b)), -1, 1)));
    }

    private static void orthonormal(double[] m, String what) {
        double[] x = {m[0], m[1], m[2]}, y = {m[3], m[4], m[5]}, z = {m[6], m[7], m[8]};
        near(dot(x, x), 1, 1e-9, what + " |x|");
        near(dot(y, y), 1, 1e-9, what + " |y|");
        near(dot(z, z), 1, 1e-9, what + " |z|");
        near(dot(x, y), 0, 1e-9, what + " x.y");
        near(dot(y, z), 0, 1e-9, what + " y.z");
        double[] c = {y[1] * z[2] - y[2] * z[1], y[2] * z[0] - y[0] * z[2], y[0] * z[1] - y[1] * z[0]};
        near(c, x, 1e-9, what + " right-handed");
    }

    private static void near(double[] a, double[] b, double eps, String what) {
        for (int i = 0; i < a.length; i++) near(a[i], b[i], eps, what + " [" + i + "]");
    }

    private static void near(double v, double expected, double eps, String what) {
        if (!(Math.abs(v - expected) <= eps)) throw new AssertionError(what + ": " + v + " vs " + expected);
    }

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void fails(Runnable r, String what) {
        try {
            r.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("expected a failure: " + what);
    }
}
