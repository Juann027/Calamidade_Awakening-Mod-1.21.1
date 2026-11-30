package dev.calamidade_awakening;

import dev.calamidade_awakening.api.CelestialMath;
import dev.calamidade_awakening.api.SkyMath;
import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.SkyProfile;
import dev.calamidade_awakening.api.v1.Timeline;
import java.util.ArrayList;
import java.util.List;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Celestial overrides (0.16.1): builder validation, defaults matching the vanilla quads, deterministic precedence and
 * layered shares, smooth transitions without duplicated bodies, orbits, phase and animation cells, profile rules.
 */
final class CelestialCheck {
    private static final Timeline.Sampler NONE = Timeline.empty(10).at(0);

    private CelestialCheck() {}

    static void run() {
        defaults();
        validation();
        precedence();
        transitions();
        orbits();
        cells();
        profile();
        refinement();
        System.out.println("CelestialCheck PASS");
    }

    private static void defaults() {
        var sun = Celestial.sun().texture("ns:textures/sky/sun.png").build();
        var moon = Celestial.moon().texture("ns:textures/sky/moon.png").build();
        require(sun.mode() == Celestial.Mode.REPLACE && moon.mode() == Celestial.Mode.REPLACE, "texture means REPLACE");
        near(CelestialMath.halfSize(sun.size()), 30, 1e-3, "default sun size = the vanilla quad (half 30 at 100)");
        near(CelestialMath.halfSize(moon.size()), 20, 1e-3, "default moon size = the vanilla quad (half 20 at 100)");
        require(sun.phases() == Celestial.Phases.STATIC && moon.phases() == Celestial.Phases.VANILLA, "phase defaults");
        require(sun.orbit() == Celestial.Orbit.VANILLA && sun.weather() == 1 && sun.blend() == Celestial.Blend.ADDITIVE,
            "vanilla orbit, vanilla rain response, additive like vanilla");
        require(Celestial.hidden(Celestial.Body.SUN).build().mode() == Celestial.Mode.HIDDEN, "hidden");
        require(Celestial.vanilla(Celestial.Body.MOON).build().mode() == Celestial.Mode.VANILLA, "vanilla");
        require(CelestialMath.extent(.5f, 0) == 1, "no halo: the texture quad");
        require(CelestialMath.extent(.5f, 3) > 2, "a halo widens the quad past the texture");
    }

    /**
     * 0.16.2: vanilla nearest filtering by default (SMOOTH on request), surface opacity independent of the blend's light, solid
     * bodies drawn among the sky objects, the stage on request, DISC outlines, the SURFACE track, the 0.16.1 State shape;
     * SkyImage bodies (extent, surface, spin and drift limits) and Nebula arcs.
     */
    private static void refinement() {
        var plain = Celestial.sun().texture("ns:a.png").build();
        require(!plain.smooth() && plain.filter() == dev.calamidade_awakening.api.v1.SkyImage.Filter.PIXEL, "vanilla nearest by default");
        require(Celestial.sun().texture("ns:a.png").filter(dev.calamidade_awakening.api.v1.SkyImage.Filter.SMOOTH).build().smooth(), "SMOOTH on request");
        require(plain.surface() == 0 && plain.atStage() && plain.order() == Celestial.STAGE_ORDER, "additive: surface 0, at the stage");
        var alpha = Celestial.moon().texture("ns:a.png").blend(Celestial.Blend.ALPHA).build();
        require(alpha.surface() == 1 && alpha.order() == Celestial.DEFAULT_SOLID_ORDER, "ALPHA: solid, among the objects");
        var translucent = Celestial.moon().texture("ns:a.png").surface(.4f).build();
        require(translucent.surface() == .4f && !translucent.atStage(), "a surface moves the body among the objects");
        require(Celestial.moon().texture("ns:a.png").surface(1).stage().build().atStage(), "stage() on request");
        require(Celestial.sun().texture("ns:a.png").order(-20).build().order() == -20, "explicit order");
        require(plain.silhouette() == dev.calamidade_awakening.api.v1.SkySilhouette.TEXTURE, "texture outline by default");
        fails(() -> Celestial.sun().surface(1.5f), "surface range");
        fails(() -> Celestial.sun().order(2000), "order range");
        var tl = Timeline.builder(40).track("cover", keyframe(0, 0f), keyframe(40, 1f)).build();
        var tracked = Celestial.moon().texture("ns:a.png").track(Celestial.Param.SURFACE, "cover").build();
        tracked.validate(tl);
        require(!tracked.atStage(), "a SURFACE track draws the body among the objects");
        near(tracked.sample(tl.at(20), 1).surfaceOr(0), .5f, 1e-3, "SURFACE track sampled");
        var old = new Celestial.State(1, 30, 1, 1, 0, 0, 0, 0, Float.NaN);
        require(Float.isNaN(old.surface()) && old.surfaceOr(.7f) == .7f, "0.16.1 State shape keeps the constant surface");
        // SkyImage bodies.
        var img = dev.calamidade_awakening.api.v1.SkyImage.of("ns:p.png").build();
        require(img.extent() == 1 && img.surface() == 1 && img.disc() == 1 && img.emission() == null, "image defaults");
        var glowing = dev.calamidade_awakening.api.v1.SkyImage.of("ns:p.png").disc(.9f)
            .emission(Emission.builder().halo(0xffffffff, 0xff000000, 1, 1).build()).build();
        near(glowing.extent(), .9f * 2 * 1.02f, 1e-4, "halo extent = disc × (1 + spread)");
        fails(() -> dev.calamidade_awakening.api.v1.SkyImage.of("ns:p.png").surface(-.1f), "image surface range");
        fails(() -> dev.calamidade_awakening.api.v1.SkyImage.of("ns:p.png").spin(100), "image spin cap");
        fails(() -> dev.calamidade_awakening.api.v1.SkyImage.of("ns:p.png").disc(0), "image disc range");
        var pulsing = dev.calamidade_awakening.api.v1.SkyImage.of("ns:p.png")
            .emission(Emission.builder().track(Emission.Param.GAIN, "pulse").build()).build();
        require(pulsing.animated(), "emission tracks animate the image");
        fails(() -> pulsing.validate(Timeline.builder(20).build()), "emission track checked against the timeline");
        double[] c = {0, 0, 1}, r = {1, 0, 0}, u = {0, 1, 0};
        double[] base = dev.calamidade_awakening.api.SkySpriteMath.corners(c, r, u, 10, 10, .5, .5);
        double[] wide = dev.calamidade_awakening.api.SkySpriteMath.corners(c, r, u, 10, 10, .5, .5, 2);
        require(wide[0] < base[0] && Math.abs(wide[0] + wide[3]) < 1e-9, "the extent grows the quad around the middle");
        // Nebula arcs.
        var arc = dev.calamidade_awakening.api.v1.Nebula.arc(0, -20, 60, 3).spectrum(0xffff0000, 0xff00ff00, 0xff0000ff).build();
        require(arc.shape() == dev.calamidade_awakening.api.v1.Nebula.Shape.ARC && arc.radius() == 60 && arc.extent() == 3
            && arc.spectrum().length == 3 && arc.wisps() == 0 && !arc.celestial(), "arc defaults");
        fails(() -> dev.calamidade_awakening.api.v1.Nebula.arc(0, 0, 95, 3), "arc radius range");
        fails(() -> dev.calamidade_awakening.api.v1.Nebula.arc(0, 0, 40, .1f), "arc width range");
        fails(() -> dev.calamidade_awakening.api.v1.Nebula.arc(0, 0, 40, 2).spectrum(1, 2, 3, 4, 5, 6, 7), "spectrum cap");
    }

    private static void validation() {
        fails(() -> Celestial.sun().texture("no_namespace.png"), "texture needs a namespace");
        fails(() -> Celestial.sun().texture("ns:textures/sun.jpg"), "texture must be a PNG");
        fails(() -> Celestial.sun().size(121), "size cap");
        fails(() -> Celestial.sun().aspect(0), "aspect range");
        fails(() -> Celestial.sun().priority(101), "priority range");
        fails(() -> Celestial.moon().phases(3, 3), "phase sheet of 9 cells");
        fails(() -> Celestial.sun().texture("ns:a.png").phases(4, 2).build(), "phases only on the moon");
        fails(() -> Celestial.moon().texture("ns:a.png").frames(4, 8).build(), "phase sheet and animation are exclusive");
        fails(() -> Celestial.sun().build().validate(null) , "never fails: not animated");
        var animated = Celestial.sun().texture("ns:a.png").track(Celestial.Param.SIZE, "grow").build();
        fails(() -> animated.validate(null), "animated needs a timeline");
        fails(() -> animated.validate(Timeline.builder(20).build()), "unknown track");
        animated.validate(Timeline.builder(20).track("grow", keyframe(0, 10f), keyframe(20, 60f)).build());
        // REPLACE without a texture is impossible to build.
        require(threw(() -> Celestial.sun().vanilla().build()) == false, "vanilla needs no texture");
    }

    private static CelestialMath.Candidate<String> c(String name, Celestial.Mode mode, float weight, int priority, int rank, long order) {
        return new CelestialMath.Candidate<>(name, mode, weight, priority, rank, order);
    }

    private static void precedence() {
        // Nothing: the vanilla body, untouched.
        var none = CelestialMath.resolve(new ArrayList<CelestialMath.Candidate<String>>());
        require(none.untouched(), "no candidate: vanilla untouched");
        // Profile replaces, an event hides at full weight: the event wins (rank), nothing is drawn.
        var list = new ArrayList<>(List.of(c("profile", Celestial.Mode.REPLACE, 1, 0, CelestialMath.RANK_PROFILE, 0),
            c("event", Celestial.Mode.HIDDEN, 1, 0, CelestialMath.RANK_EVENT, 5)));
        var r = CelestialMath.resolve(list);
        require(r.drawn().isEmpty() && r.vanilla() == 0 && r.hidden() == 1, "event hide over profile replace");
        // Priority beats rank: a profile override with priority 10 beats an effect with 0.
        list = new ArrayList<>(List.of(c("effect", Celestial.Mode.HIDDEN, 1, 0, CelestialMath.RANK_HERO, 9),
            c("profile", Celestial.Mode.REPLACE, 1, 10, CelestialMath.RANK_PROFILE, 0)));
        r = CelestialMath.resolve(list);
        require(r.drawn().size() == 1 && r.drawn().getFirst().value().equals("profile") && r.drawn().getFirst().share() == 1,
            "priority first");
        // Same priority and rank: the newest instance wins; deterministic regardless of input order.
        var a = new ArrayList<>(List.of(c("old", Celestial.Mode.REPLACE, 1, 0, 1, 1), c("new", Celestial.Mode.REPLACE, 1, 0, 1, 2)));
        var b = new ArrayList<>(List.of(c("new", Celestial.Mode.REPLACE, 1, 0, 1, 2), c("old", Celestial.Mode.REPLACE, 1, 0, 1, 1)));
        require(CelestialMath.resolve(a).drawn().getFirst().value().equals("new")
            && CelestialMath.resolve(b).drawn().getFirst().value().equals("new"), "newest wins, order independent");
        require(CelestialMath.resolve(a).drawn().size() == 1, "a full-weight winner leaves nothing for the others: no duplicate body");
        // A VANILLA override restores the vanilla body over a lower replacement.
        list = new ArrayList<>(List.of(c("replace", Celestial.Mode.REPLACE, 1, 0, 0, 0), c("restore", Celestial.Mode.VANILLA, 1, 5, 0, 0)));
        r = CelestialMath.resolve(list);
        require(r.drawn().isEmpty() && r.vanilla() == 1, "VANILLA restores");
        // At most MAX_DRAWN replacements: the weakest is dropped.
        list = new ArrayList<>(List.of(c("a", Celestial.Mode.REPLACE, .5f, 3, 0, 0), c("b", Celestial.Mode.REPLACE, .5f, 2, 0, 0),
            c("c", Celestial.Mode.REPLACE, 1, 1, 0, 0)));
        r = CelestialMath.resolve(list);
        require(r.drawn().size() == Celestial.MAX_DRAWN, "drawn cap");
        float total = r.vanilla() + r.hidden();
        for (var s : r.drawn()) total += s.share();
        require(total <= 1 + 1e-6, "shares never exceed the body");
    }

    private static void transitions() {
        // Crossfade vanilla -> replacement: vanilla share + replacement share = 1 at every step (no flash, no gap).
        for (float w = 0; w <= 1.0001f; w += .05f) {
            var r = CelestialMath.resolve(new ArrayList<>(List.of(c("r", Celestial.Mode.REPLACE, w, 0, 1, 0))));
            float drawn = r.drawn().isEmpty() ? 0 : r.drawn().getFirst().share();
            near(r.vanilla() + drawn, 1, 2e-3, "vanilla + replacement = 1 at weight " + w);
        }
        // Profile transition A (replace) -> B (other replace): both drawn, the sum stays 1.
        var r = CelestialMath.resolve(new ArrayList<>(List.of(c("b", Celestial.Mode.REPLACE, .4f, 0, 0, -1),
            c("a", Celestial.Mode.REPLACE, .6f, 0, 0, -2))));
        float sum = r.vanilla();
        for (var s : r.drawn()) sum += s.share();
        near(sum, 1, 1e-5, "crossfade between two replacements keeps the body whole");
        // Hide fading in: vanilla share = 1 - weight.
        r = CelestialMath.resolve(new ArrayList<>(List.of(c("h", Celestial.Mode.HIDDEN, .3f, 0, 1, 0))));
        near(r.vanilla(), .7, 1e-5, "hide at 0.3 leaves 0.7 of the vanilla body");
        // Envelope and phase weighting through sample().
        var timeline = Timeline.builder(100).phase("on", 20, 80, 10, 10).build();
        var hide = Celestial.hidden(Celestial.Body.SUN).weightPhase("on").build();
        hide.validate(timeline);
        require(hide.sample(timeline.at(0), 1).weight() == 0 && hide.sample(timeline.at(50), 1).weight() == 1,
            "phase weights the override");
    }

    private static void orbits() {
        var sun = Celestial.sun().texture("ns:a.png").build();
        var moon = Celestial.moon().texture("ns:a.png").build();
        for (double t = 0; t < 1; t += .07) {
            var d = CelestialMath.direction(sun, sun.sample(NONE, 1), t, 0);
            var v = SkyMath.sunDirection(t);
            near(d.angleTo(v), 0, 1e-6, "vanilla orbit = vanilla sun at " + t);
            var m = CelestialMath.direction(moon, moon.sample(NONE, 1), t, 0);
            near(m.angleTo(SkyMath.moonDirection(t)), 0, 1e-6, "vanilla orbit = vanilla moon");
        }
        var fixed = Celestial.sun().texture("ns:a.png").fixed(90, 30).build();
        near(CelestialMath.direction(fixed, fixed.sample(NONE, 1), .3, 0).angleTo(dev.calamidade_awakening.api.v1.Sky.Direction.of(90, 30)),
            0, 1e-6, "fixed body");
        // Custom orbit: at day time 6000 with offset 0 the body is at the zenith; period 12000 = two turns a day.
        var fast = Celestial.moon().texture("ns:a.png").orbit(12000, 0).build();
        var st = fast.sample(NONE, 1);
        near(CelestialMath.direction(fast, st, 0, 6000).y(), -1, 1e-9, "custom moon opposite its orbit point");
        near(CelestialMath.direction(fast, st, 0, 18000).y(), -1, 1e-9, "a full turn later");
        var tilted = Celestial.sun().texture("ns:a.png").orbit(24000, 0).inclination(30).build();
        var top = CelestialMath.direction(tilted, tilted.sample(NONE, 1), 0, 6000);
        near(top.elevation(), 60, 1e-6, "inclination tilts the culmination");
        require(top.z() > 0, "positive inclination toward the south (+z)");
        // The ORBIT track sweeps along the orbit without changing time.
        var sweep = Celestial.sun().texture("ns:a.png").track(Celestial.Param.ORBIT, "sweep").build();
        var tl = Timeline.builder(10).track("sweep", keyframe(0, 90f), keyframe(10, 90f)).build();
        sweep.validate(tl);
        near(CelestialMath.direction(sweep, sweep.sample(tl.at(5), 1), 0, 0).angleTo(SkyMath.sunDirection(.25)), 0, 1e-6,
            "orbit offset of 90 degrees = a quarter day");
    }

    private static void cells() {
        float[] out = new float[9];
        var vanilla = Celestial.moon().texture("ns:a.png").build();
        CelestialMath.cell(vanilla, 5, Float.NaN, 0, out);
        // Phase 5: column 1, row 1 of the 4 x 2 sheet (like the vanilla moon).
        near(out[0], .25, 1e-6, "u0"); near(out[1], .5, 1e-6, "v0"); near(out[2], .5, 1e-6, "u1"); near(out[3], 1, 1e-6, "v1");
        var custom = Celestial.moon().texture("ns:a.png").phases(4, 1).build();
        CelestialMath.cell(custom, 7, Float.NaN, 0, out);
        near(out[0], .75, 1e-6, "8 phases onto 4 cells: phase 7 -> cell 3");
        CelestialMath.cell(custom, 0, Float.NaN, 0, out);
        near(out[0], 0, 1e-6, "phase 0 -> cell 0");
        var still = Celestial.moon().texture("ns:a.png").staticPhase().build();
        CelestialMath.cell(still, 3, Float.NaN, 0, out);
        require(out[0] == 0 && out[1] == 0 && out[2] == 1 && out[3] == 1, "static: the whole texture");
        var sheet = Celestial.sun().texture("ns:a.png").frames(4, 2).blendFrames(true).build();
        CelestialMath.cell(sheet, 0, Float.NaN, 1.25, out);   // frame 2.5
        near(out[1], .5, 1e-6, "frame 2 of 4"); near(out[5], .75, 1e-6, "next frame 3"); near(out[8], .5, 1e-6, "blend");
        CelestialMath.cell(sheet, 0, 7f, 0, out);              // FRAME track wraps
        near(out[1], .75, 1e-6, "track frame 7 wraps to 3"); near(out[5], 0, 1e-6, "next wraps to 0");
    }

    private static void profile() {
        fails(() -> SkyProfile.State.builder().celestial(Celestial.sun().texture("ns:a.png").weightPhase("x").build()),
            "profile overrides cannot read a timeline");
        var b = SkyProfile.State.builder();
        for (int i = 0; i < Celestial.MAX_PER_EFFECT; i++) b.celestial(Celestial.hidden(Celestial.Body.SUN).build());
        fails(() -> b.celestial(Celestial.hidden(Celestial.Body.SUN).build()), "per-state cap");
        var state = SkyProfile.State.builder().celestial(Celestial.hidden(Celestial.Body.MOON).build()).build();
        require(state.celestial().size() == 1 && state.vanillaSun() && state.vanillaMoon(), "vanilla flags untouched");
        // Emission parameters on a profile are constant too.
        fails(() -> SkyProfile.State.builder().celestial(Celestial.sun().texture("ns:a.png")
            .emission(Emission.builder().track(Emission.Param.GAIN, "g").build()).build()), "emission tracks on a profile");
    }

    private static boolean threw(Runnable r) {
        try { r.run(); return false; } catch (RuntimeException expected) { return true; }
    }

    private static void fails(Runnable r, String what) {
        if (what.startsWith("never")) { require(!threw(r), what); return; }
        require(threw(r), "must fail: " + what);
    }

    private static void near(double value, double expected, double eps, String what) {
        require(Math.abs(value - expected) <= eps, what + " (" + value + " vs " + expected + ")");
    }

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError("CelestialCheck: " + what);
    }
}
