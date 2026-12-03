package dev.calamidade_awakening;

import dev.calamidade_awakening.api.CelestialSolidMath;
import dev.calamidade_awakening.api.SkyMotionMath;
import dev.calamidade_awakening.api.SkyObjectsMath;
import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.SkyAnchor;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.Timeline;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Advanced Celestial Rendering 0.16.9: the {@link Celestial.Solid} API and its hosts (validation, defaults, extents,
 * unchanged behavior without a solid), the analytic silhouettes (sphere, ellipsoid, cube, tilted and spun), directional
 * illumination and phases from geometry (fixed, anchored, proximity, lunar calendar, an orbiting body, a shared star),
 * the level of detail and the admission budget per profile, the data row and the GLSL wiring. Pure; part of
 * checkBudget, also alone through {@code ./gradlew testSolids}.
 */
public final class SolidCheck {
    private SolidCheck() {}
    private static int passed;

    public static void main(String[] args) {
        run();
        System.out.println("testSolids: " + passed + " checks passed");
    }

    static void run() {
        group("api", SolidCheck::api);
        group("compatibility", SolidCheck::compatibility);
        group("silhouettes", SolidCheck::silhouettes);
        group("illumination", SolidCheck::illumination);
        group("orbits", SolidCheck::orbits);
        group("budget", SolidCheck::budget);
        group("row", SolidCheck::row);
        group("wiring", SolidCheck::wiring);
    }

    private static void group(String name, Runnable body) {
        int before = passed;
        body.run();
        System.out.println("PASS solid." + name + " (" + (passed - before) + " checks)");
    }

    // ---------------------------------------------------------------- API

    private static void api() {
        fails(() -> Celestial.Solid.ellipsoid(.1f), "polar radius >= 0.3");
        fails(() -> Celestial.Solid.sphere().pixels(1), "pixels 0 or >= 2");
        fails(() -> Celestial.Solid.sphere().pixels(Celestial.Solid.MAX_PIXELS + 1), "pixels cap");
        fails(() -> Celestial.Solid.sphere().rings(2, 1.5f, 0, 0, 1), "ring outer > inner");
        fails(() -> Celestial.Solid.sphere().rings(.5f, 2, 0, 0, 1), "ring inner >= 1");
        fails(() -> Celestial.Solid.sphere().atmosphere(0, 0, 1, .2f, Celestial.Solid.MAX_HALO + 1), "halo cap");
        fails(() -> Celestial.Solid.sphere().colors(), "1..4 colors");
        fails(() -> Celestial.Solid.sphere().toon(9), "toon cap");
        fails(() -> Celestial.Solid.sphere().track(Celestial.Solid.Param.AMBIENT, "Bad"), "track name");
        fails(() -> Celestial.Solid.sphere().track(Celestial.Solid.Param.AMBIENT, "a").track(Celestial.Solid.Param.AMBIENT, "b"), "one track per param");
        var plain = Celestial.Solid.sphere().build();
        require(plain.light() == Celestial.Solid.Light.FIXED && plain.surface() == Celestial.Solid.Surface.TEXTURE, "defaults: fixed light, texture surface");
        require(plain.limb() == 0 && Celestial.Solid.sphere().selfLit().build().limb() == .6f, "limb default: 0 lit, 0.6 self-luminous");
        require(Math.abs(plain.extent() - 1.02f) < 1e-6, "a sphere's quad is its disc (plus the antialiasing margin)");
        require(Math.abs(Celestial.Solid.cube().build().extent() - .7f * Math.sqrt(3) * 1.02f) < 1e-5, "a cube's quad holds its corners");
        require(Celestial.Solid.sphere().rings(1.3f, 2.4f, 0, 0, .8f).build().extent() >= 2.4f, "rings widen the quad");
        require(Celestial.Solid.sphere().atmosphere(-1, -1, 1, .2f, .5f).build().extent() >= 1.5f, "the halo widens the quad");
        require(Celestial.Solid.sphere().flares(1).build().extent() >= 1 + Celestial.Solid.FLARE_REACH, "flares widen the quad");
        require(Celestial.Solid.sphere().atmosphere(-1, -1, 0, .2f, .5f).build().extent() < 1.1f, "a zero-intensity atmosphere is none");
        int[] c = Celestial.Solid.sphere().colors(0xff112233).build().colors();
        require(c.length == 4 && c[3] == 0xff112233, "missing colors repeat the last one");
        // Tracks validate against the effect's timeline and sample within their ranges.
        var tracked = Celestial.Solid.sphere().track(Celestial.Solid.Param.LIGHT_AZIMUTH, "sweep").build();
        Timeline tl = Timeline.builder(100).track("sweep", Timeline.keyframe(0, 0f), Timeline.keyframe(100, 180f)).build();
        tracked.validate(tl);
        fails(() -> tracked.validate(Timeline.builder(100).build()), "unknown track");
        fails(() -> tracked.validate(null), "tracks need a timeline");
        float az = tracked.sample(tl.at(50)).lightAzimuth();
        require(Math.abs(az - 90) < 1e-3, "LIGHT_AZIMUTH follows its track: " + az);
        require(Celestial.Solid.Param.AMBIENT.clamp(4) == 1 && Celestial.Solid.Param.GLOW.clamp(Float.NaN) == 0, "param clamps");
        // Hosts.
        Celestial moon = Celestial.moon().solid(Celestial.Solid.sphere().light(SkyAnchor.sun()).build()).build();
        require(moon.mode() == Celestial.Mode.REPLACE && Celestial.Solid.PLAIN_TEXTURE.equals(moon.texture()), "a solid makes a replacement (plain map)");
        require(moon.surface() == 1 && moon.order() == Celestial.DEFAULT_SOLID_ORDER, "a solid replacement is solid and ordered among the objects");
        require(moon.phases() == Celestial.Phases.STATIC && moon.disc() == 1 && moon.aspect() == 1, "phases from geometry, body fills the size");
        require(Celestial.moon().solid(plain).disc(.4f).build().disc() == .4f, "an explicit disc is kept");
        require(Celestial.sun().texture("a:b.png").solid(plain).build().texture().equals("a:b.png"), "a texture is the surface map");
        require(Celestial.moon().solid(plain).hidden().build().solid() == null, "hidden drops the solid");
        SkyImage body = SkyImage.body(Celestial.Solid.sphere().rings(1.4f, 2, 0, 0, 1).build()).size(20).build();
        require(body.solid() != null && Celestial.Solid.PLAIN_TEXTURE.equals(body.texture()), "SkyImage.body: plain map");
        require(body.extent() >= 2, "image extent holds the rings: " + body.extent());
        require(SkyImage.of("a:b.png").solid(plain).disc(.5f).build().extent() >= .5f, "extent scales with the disc");
        require(SkyImage.body(tracked).build().animated(), "a tracked solid animates its image");
        fails(() -> SkyImage.body(tracked).build().validate(null), "image validation reaches the solid");
    }

    private static void compatibility() {
        Celestial sun = Celestial.sun().texture("a:b.png").build();
        require(sun.solid() == null && sun.surface() == 0 && sun.atStage(), "an additive replacement keeps the 0.16.1 stage");
        require(Celestial.moon().texture("a:b.png").build().phases() == Celestial.Phases.VANILLA, "moon phases unchanged without a solid");
        require(Celestial.moon().texture("a:b.png").build().disc() == .5f, "disc default unchanged without a solid");
        SkyImage img = SkyImage.of("a:b.png").build();
        require(img.solid() == null && img.extent() == 1, "an image without a solid keeps extent 1");
        require(!img.animated(), "an image without a solid is not animated");
    }

    // ---------------------------------------------------------------- silhouettes

    private static void silhouettes() {
        float[] still = CelestialSolidMath.orientation(Celestial.Solid.sphere().build(), 0);
        double[] center = CelestialSolidMath.hit(Celestial.Solid.Shape.SPHERE, 1, still, 0, 0);
        require(center[0] > .99 && Math.abs(center[4] - 1) < 1e-9, "sphere center faces the viewer");
        require(CelestialSolidMath.hit(Celestial.Solid.Shape.SPHERE, 1, still, .99, 0)[0] > 0, "sphere inside near the edge");
        require(CelestialSolidMath.hit(Celestial.Solid.Shape.SPHERE, 1, still, 1.01, 0)[0] < 0, "sphere outside past the edge");
        require(Math.abs(CelestialSolidMath.hit(Celestial.Solid.Shape.SPHERE, 1, still, .6, 0)[0] - (1 - .36)) < 1e-9,
            "sphere edge function = 1 − r²");
        // Any orientation keeps a sphere round.
        float[] tilted = CelestialSolidMath.orientation(Celestial.Solid.sphere().tilt(40).spin(30).build(), 7);
        for (double a = 0; a < 6.3; a += .5) {
            require(CelestialSolidMath.hit(Celestial.Solid.Shape.SPHERE, 1, tilted, .98 * Math.cos(a), .98 * Math.sin(a))[0] > 0
                && CelestialSolidMath.hit(Celestial.Solid.Shape.SPHERE, 1, tilted, 1.02 * Math.cos(a), 1.02 * Math.sin(a))[0] < 0,
                "a spun, tilted sphere stays round at " + a);
        }
        // Ellipsoid: polar radius 0.5 seen from the equator (no tilt): flattened vertically.
        require(CelestialSolidMath.hit(Celestial.Solid.Shape.ELLIPSOID, .5f, still, .95, 0)[0] > 0, "ellipsoid wide at the equator");
        require(CelestialSolidMath.hit(Celestial.Solid.Shape.ELLIPSOID, .5f, still, 0, .55)[0] < 0, "ellipsoid flattened at the poles");
        require(CelestialSolidMath.hit(Celestial.Solid.Shape.ELLIPSOID, .5f, still, 0, .45)[0] > 0, "ellipsoid reaches its polar radius");
        // Seen pole-on (tilt 90) the ellipsoid is round again.
        float[] pole = CelestialSolidMath.orientation(Celestial.Solid.ellipsoid(.5f).tilt(90).build(), 0);
        require(CelestialSolidMath.hit(Celestial.Solid.Shape.ELLIPSOID, .5f, pole, 0, .95)[0] > 0, "ellipsoid round when seen from a pole");
        // Cube: face-on it is a square of half edge 0.7; turned 45° about its axis its silhouette reaches 0.7·√2.
        require(CelestialSolidMath.hit(Celestial.Solid.Shape.CUBE, 1, still, .69, .69)[0] > 0, "cube corner inside face-on");
        require(CelestialSolidMath.hit(Celestial.Solid.Shape.CUBE, 1, still, .71, 0)[0] <= 0, "cube edge face-on");
        float[] turned = CelestialSolidMath.orientation(Celestial.Solid.cube().rotation(45).build(), 0);
        require(CelestialSolidMath.hit(Celestial.Solid.Shape.CUBE, 1, turned, .97, 0)[0] > 0, "turned cube shows its edge at 0.7·√2");
        require(CelestialSolidMath.hit(Celestial.Solid.Shape.CUBE, 1, turned, 1.0, 0)[0] <= 0, "turned cube ends at 0.7·√2");
        double[] face = CelestialSolidMath.hit(Celestial.Solid.Shape.CUBE, 1, still, .3, .2);
        require(Math.abs(face[4] - 1) < 1e-9 && Math.abs(face[2]) < 1e-9, "cube faces are flat (one normal per face)");
        // A tilted cube shows its top face.
        float[] top = CelestialSolidMath.orientation(Celestial.Solid.cube().tilt(30).build(), 0);
        double[] upper = CelestialSolidMath.hit(Celestial.Solid.Shape.CUBE, 1, top, 0, .75);
        require(upper[0] > 0 && upper[3] > .4, "a tilted cube shows its top face: normal " + upper[3]);
    }

    // ---------------------------------------------------------------- illumination

    private static void illumination() {
        var s = Celestial.Solid.sphere().light(0, 0).build();
        var st = s.sample(null);
        double[] body = SkyObjectsMath.direction(0, 0);         // due south on the horizon
        double[] right = cross(body, new double[] {0, 1, 0});
        right = SkyObjectsMath.unit(right);
        double[] up = {0, 1, 0};
        // Moon physics: light from behind the viewer (source opposite the body) = full; the same direction = new.
        float[] full = CelestialSolidMath.billboard(CelestialSolidMath.light(s, st, body, new double[] {-body[0], -body[1], -body[2]}), right, up, body);
        float[] none = CelestialSolidMath.billboard(CelestialSolidMath.light(s, st, body, body), right, up, body);
        double[] side = SkyObjectsMath.direction(90, 0);
        float[] quarter = CelestialSolidMath.billboard(CelestialSolidMath.light(s, st, body, side), right, up, body);
        require(CelestialSolidMath.illuminated(full) > .999 && CelestialSolidMath.phaseAngle(full) < .1, "opposition = full");
        require(CelestialSolidMath.illuminated(none) < .001, "conjunction = new");
        require(Math.abs(CelestialSolidMath.illuminated(quarter) - .5) < 1e-6, "elongation 90° = quarter");
        // The lit half of a quarter faces the source's side of the sky.
        double[] toward = {Math.signum(quarter[0]), 0, 0}, away = {-Math.signum(quarter[0]), 0, 0};
        require(CelestialSolidMath.lit(toward, quarter, .1f) > .99 && CelestialSolidMath.lit(away, quarter, .1f) < .01,
            "quarter: lit toward the source, dark away");
        require(Math.abs(quarter[0]) > .999, "quarter: light along the quad's horizontal axis");
        // Terminator softness widens the band.
        double[] edge = {Math.signum(quarter[0]) * .05, 0, Math.sqrt(1 - .0025)};
        require(CelestialSolidMath.lit(edge, quarter, 0) > CelestialSolidMath.lit(edge, quarter, 1) + .2,
            "a soft terminator spreads the twilight band");
        // Crescent and gibbous between.
        double[] e45 = SkyObjectsMath.direction(45, 0), e135 = SkyObjectsMath.direction(135, 0);
        float crescent = CelestialSolidMath.illuminated(CelestialSolidMath.billboard(CelestialSolidMath.light(s, st, body, e45), right, up, body));
        float gibbous = CelestialSolidMath.illuminated(CelestialSolidMath.billboard(CelestialSolidMath.light(s, st, body, e135), right, up, body));
        require(crescent < .2 && gibbous > .8, "crescent at 45°, gibbous at 135°: " + crescent + ", " + gibbous);
        // Proximity: a source beside the body lights it from that side instead of from behind.
        double[] near = SkyObjectsMath.direction(10, 0);
        var far = Celestial.Solid.sphere().light(SkyAnchor.object("star")).build();
        var close = Celestial.Solid.sphere().light(SkyAnchor.object("star")).proximity(1).build();
        float[] lf = CelestialSolidMath.billboard(CelestialSolidMath.light(far, far.sample(null), body, near), right, up, body);
        float[] lc = CelestialSolidMath.billboard(CelestialSolidMath.light(close, close.sample(null), body, near), right, up, body);
        require(lf[2] < -.95 && Math.abs(lc[2]) < .2 && Math.abs(lc[0]) > .95, "proximity 0: nearly new; 1: lit from the side");
        // Fixed light and its default.
        float[] fixed = CelestialSolidMath.billboard(CelestialSolidMath.light(s, st, body, null), right, up, body);
        require(Math.abs(fixed[2] + 1) < 1e-6, "fixed light at the body's own direction = new");
        // Lunar calendar: 0 full, 4 new, 2 lit on the left, 6 lit on the right.
        require(CelestialSolidMath.illuminated(CelestialSolidMath.moonPhase(0)) > .999, "calendar phase 0 full");
        require(CelestialSolidMath.illuminated(CelestialSolidMath.moonPhase(4)) < .001, "calendar phase 4 new");
        require(CelestialSolidMath.moonPhase(2)[0] < -.99 && CelestialSolidMath.moonPhase(6)[0] > .99, "waning left, waxing right");
        require(Math.abs(CelestialSolidMath.illuminated(CelestialSolidMath.moonPhase(1)) - CelestialSolidMath.illuminated(CelestialSolidMath.moonPhase(7))) < 1e-6,
            "calendar symmetric");
        // Shared star: two bodies, one source, each lit coherently (light toward the same world direction).
        double[] star = SkyObjectsMath.direction(-30, 40);
        double[] b1 = SkyObjectsMath.direction(20, 25), b2 = SkyObjectsMath.direction(-80, 50);
        double[] l1 = CelestialSolidMath.light(far, far.sample(null), b1, star), l2 = CelestialSolidMath.light(far, far.sample(null), b2, star);
        require(Math.abs(l1[0] - l2[0]) + Math.abs(l1[1] - l2[1]) + Math.abs(l1[2] - l2[2]) < 1e-9, "a far star lights every body from one direction");
        // Orientation is a rotation.
        float[] m = CelestialSolidMath.orientation(Celestial.Solid.sphere().tilt(23).spin(15).rotation(10).build(), 3.7);
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) {
            double d = m[i * 3] * m[j * 3] + m[i * 3 + 1] * m[j * 3 + 1] + m[i * 3 + 2] * m[j * 3 + 2];
            require(Math.abs(d - (i == j ? 1 : 0)) < 1e-5, "orientation orthonormal " + i + j);
        }
        float[] a = CelestialSolidMath.orientation(Celestial.Solid.sphere().spin(90).build(), 0);
        float[] b = CelestialSolidMath.orientation(Celestial.Solid.sphere().spin(90).build(), 1);
        require(Math.abs(a[0] - 1) < 1e-6 && Math.abs(b[0]) < 1e-6, "spin turns 90° per second about the axis");
        require(Math.abs(CelestialSolidMath.pulse(Celestial.Solid.sphere().pulse(.2f, 4).build(), 1) - 1.2f) < 1e-5, "pulse peaks at a quarter period");
        require(CelestialSolidMath.pulse(Celestial.Solid.sphere().build(), 1) == 1, "no pulse = 1");
    }

    // ---------------------------------------------------------------- orbits

    private static void orbits() {
        // A planet on an inclined orbit, lit by a fixed far star: its lit fraction changes continuously (no jumps) and
        // goes through new and full when it passes the star and the opposite point.
        var s = Celestial.Solid.sphere().light(SkyAnchor.object("star")).build();
        var st = s.sample(null);
        double[] star = SkyObjectsMath.direction(90, 0);
        float min = 1, max = 0, step = 0, last = Float.NaN;
        for (int i = 0; i <= 720; i++) {
            double[] f = SkyMotionMath.orbitFrame(2 * Math.PI * i / 720.0, 0, 0);
            double[] c = SkyMotionMath.forward(f);
            double[] up = SkyObjectsMath.unit(new double[] {0, 1, 0});
            double dotUp = c[1];
            up = SkyObjectsMath.unit(new double[] {-c[0] * dotUp, 1 - c[1] * dotUp, -c[2] * dotUp});
            if (Math.abs(c[1]) > .999) up = new double[] {0, 0, -1};
            double[] right = cross(c, up);
            float k = CelestialSolidMath.illuminated(CelestialSolidMath.billboard(CelestialSolidMath.light(s, st, c, star), right, up, c));
            min = Math.min(min, k);
            max = Math.max(max, k);
            if (!Float.isNaN(last)) step = Math.max(step, Math.abs(k - last));
            last = k;
        }
        require(min < .01 && max > .99, "an orbiting planet goes through new and full: " + min + " .. " + max);
        require(step < .01, "its phase changes continuously along the orbit: largest step " + step);
        // A satellite circling its parent keeps the parent's light source (phase follows its own direction).
        double[] parent = SkyMotionMath.forward(SkyMotionMath.orbitFrame(.4, 20, 30));
        double[] base = SkyMotionMath.upright(parent);
        float a = Float.NaN, b = Float.NaN;
        for (int i = 0; i < 2; i++) {
            double[] sat = SkyMotionMath.satellite(15, 70, i * Math.PI);
            double[] frame = SkyMotionMath.at(base, sat[0], sat[1]);
            double[] c = SkyMotionMath.forward(frame);
            double[] up = {frame[3], frame[4], frame[5]};
            double[] right = cross(c, up);
            float k = CelestialSolidMath.illuminated(CelestialSolidMath.billboard(CelestialSolidMath.light(s, st, c, star), right, up, c));
            if (i == 0) a = k; else b = k;
        }
        require(Math.abs(a - b) > .01, "two points of a satellite's circle see different phases: " + a + ", " + b);
    }

    // ---------------------------------------------------------------- budget

    private static void budget() {
        require(CelestialSolidMath.sizeLevel(4) == 0 && CelestialSolidMath.sizeLevel(20) == 1
            && CelestialSolidMath.sizeLevel(100) == 2 && CelestialSolidMath.sizeLevel(400) == 3, "levels by apparent size");
        var low = CelestialSolidMath.caps("LOW");
        var bal = CelestialSolidMath.caps("BALANCED");
        var high = CelestialSolidMath.caps("HIGH");
        var ultra = CelestialSolidMath.caps("ULTRA");
        require(low.maxLevel() == 1 && bal.maxLevel() == 2 && high.maxLevel() == 3 && ultra.maxLevel() == 3, "max levels per profile");
        require(low.bodies() < bal.bodies() && bal.bodies() < high.bodies() && high.bodies() <= ultra.bodies(), "body caps grow");
        require(CelestialSolidMath.octaves(0, ultra) == 0 && CelestialSolidMath.octaves(1, low) == 1
            && CelestialSolidMath.octaves(3, high) == 3 && CelestialSolidMath.octaves(3, ultra) == 4, "octaves per level and profile");
        // LOW: big bodies keep level 1 (silhouette, light, base surface), never more.
        List<CelestialSolidMath.Candidate> list = new ArrayList<>();
        for (int i = 0; i < 3; i++) list.add(new CelestialSolidMath.Candidate(i, 50, 500, .1));
        CelestialSolidMath.admit(list, low);
        require(list.stream().allMatch(c -> c.level == 1), "LOW caps at level 1");
        // Small distant bodies never pay for detail.
        list = new ArrayList<>(List.of(new CelestialSolidMath.Candidate(0, 100, 5, 1e-5)));
        CelestialSolidMath.admit(list, ultra);
        require(list.getFirst().level == 0 && !list.getFirst().demoted, "a tiny body is level 0 by size, not demoted");
        // Priority-based admission: past the body cap the lowest priorities fall to level 0.
        list = new ArrayList<>();
        for (int i = 0; i < low.bodies() + 3; i++) list.add(new CelestialSolidMath.Candidate(i, i < 2 ? 10 : 90, 60, .001));
        int demoted = CelestialSolidMath.admit(list, low);
        require(demoted == 3 && list.get(0).level == 0 && list.get(1).level == 0, "lowest priorities demoted first: " + demoted);
        // Detailed coverage budget: two huge detailed bodies on BALANCED, the second keeps level 1.
        list = new ArrayList<>(List.of(new CelestialSolidMath.Candidate(0, 50, 600, .2), new CelestialSolidMath.Candidate(1, 50, 500, .2)));
        CelestialSolidMath.admit(list, bal);
        require(list.get(0).level == 2 && list.get(1).level == 1 && list.get(1).demoted, "detailed coverage budget");
        // Determinism and no raise of earlier budgets (images keep their own caps).
        list = new ArrayList<>(List.of(new CelestialSolidMath.Candidate(0, 50, 600, .2), new CelestialSolidMath.Candidate(1, 50, 600, .2)));
        CelestialSolidMath.admit(list, bal);
        require(list.get(0).level == 2 && list.get(1).level == 1, "ties keep the caller's order");
        require(CelestialSolidMath.weight(0) < CelestialSolidMath.weight(1) && CelestialSolidMath.weight(2) < CelestialSolidMath.weight(3), "cost weights grow");
        var rich = Celestial.Solid.sphere().surface(Celestial.Solid.Surface.TERRAIN).clouds(-1, .5f, 1)
            .atmosphere(-1, -1, 1, .3f, .4f).rings(1.3f, 2, 0, 0, 1).glow(Celestial.Solid.Glow.CITIES, -1, 1).flares(1).build();
        require(CelestialSolidMath.complexity(rich, 0) == 1 && CelestialSolidMath.complexity(rich, 3) > CelestialSolidMath.complexity(rich, 1),
            "material complexity follows the level");
    }

    // ---------------------------------------------------------------- data row

    private static void row() {
        var s = Celestial.Solid.cube().pixels(16).selfLit().colors(0xffff0000).rings(1.3f, 2, 0, 0, .5f).build();
        float[] out = new float[CelestialSolidMath.FLOATS + 8];
        CelestialSolidMath.pack(out, 4, s, s.sample(null), new float[] {0, 0, 1}, CelestialSolidMath.orientation(s, 0), 2, 3, 12, 1, true);
        require(out[4] == 2 && out[5] == 16 && out[6] == 2 && out[7] == 3, "shape+1, pixels, level, octaves");
        require(out[11] == 1, "self-luminous flag");
        require(out[4 + 24] > .99 && out[4 + 25] < 1e-3, "colors in linear light");
        require(out[4 + 56] == 1.3f && out[4 + 57] == 2 && out[4 + 58] == .5f, "rings");
        require(out[4 + 67] == 1, "textured flag");
        require(out[4 + 19] == 12, "clock");
        require(out[3] == 0 && out[4 + CelestialSolidMath.FLOATS] == 0, "the row stays inside its slot");
        CelestialSolidMath.clear(out, 4);
        require(out[4] == 0, "clear marks no solid");
    }

    // ---------------------------------------------------------------- wiring

    private static void wiring() {
        String inc = read("src/main/resources/assets/calamidade_awakening/shaders/include/calamidade_solid.glsl");
        String sprite = read("src/main/resources/assets/calamidade_awakening/shaders/core/sky_sprite.fsh");
        String cel = read("src/main/resources/assets/calamidade_awakening/shaders/core/celestial.fsh");
        String celJson = read("src/main/resources/assets/calamidade_awakening/shaders/core/celestial.json");
        require(inc.contains("float h = " + String.valueOf(Celestial.Solid.CUBE_HALF).replace("0.", "0.")), "GLSL cube half = CUBE_HALF");
        require(inc.contains(CelestialSolidMath.TEXELS + " RGBA32F texels"), "GLSL row size = TEXELS");
        require(sprite.contains("#moj_import <calamidade_awakening:calamidade_solid.glsl>")
            && sprite.indexOf("calamidade_emission.glsl") < sprite.indexOf("calamidade_solid.glsl"), "sky_sprite imports the solid after the emission");
        require(sprite.contains("casShade(CaSpriteData, vRow, 18,"), "sky_sprite reads the solid at texel 18");
        require(cel.contains("casShade(CaSolidData,") && celJson.contains("CaSolidData") && celJson.contains("CaCelS"), "celestial shader wiring");
        require(Files.exists(Path.of("src/main/resources/assets/calamidade_awakening/textures/sky/solid_plain.png")), "plain map shipped");
    }

    // ---------------------------------------------------------------- helpers

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static String read(String path) {
        try { return Files.readString(Path.of(path)); }
        catch (java.io.IOException e) { throw new AssertionError("missing " + path, e); }
    }

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError("SolidCheck: " + what);
        passed++;
    }

    private static void fails(Runnable r, String what) {
        try { r.run(); } catch (IllegalArgumentException | IllegalStateException e) { passed++; return; }
        throw new AssertionError("SolidCheck: expected a failure: " + what);
    }
}
