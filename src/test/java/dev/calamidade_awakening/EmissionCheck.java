package dev.calamidade_awakening;

import dev.calamidade_awakening.api.EmissionMath;
import dev.calamidade_awakening.api.TrailHistory;
import dev.calamidade_awakening.api.TrailMesher;
import dev.calamidade_awakening.api.v1.Beam;
import dev.calamidade_awakening.api.v1.Emission;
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
 * Shared emissive composition (0.16.1): falloffs, tone, linear gradients, profile, API validation, halo geometry and
 * quality scaling. Pure; part of checkBudget, also alone through {@code ./gradlew testEmission}.
 */
public final class EmissionCheck {
    private EmissionCheck() {}
    private static int passed;

    public static void main(String[] args) {
        run();
        System.out.println("testEmission: " + passed + " checks passed");
    }

    static void run() {
        group("falloff", EmissionCheck::falloff);
        group("tone", EmissionCheck::tone);
        group("gradient", EmissionCheck::gradient);
        group("profile", EmissionCheck::profile);
        group("api", EmissionCheck::api);
        group("geometry", EmissionCheck::geometry);
        group("quality", EmissionCheck::quality);
        group("glsl", EmissionCheck::glsl);
    }

    private static void group(String name, Runnable body) {
        int before = passed;
        body.run();
        System.out.println("PASS emission." + name + " (" + (passed - before) + " checks)");
    }

    // ---------------------------------------------------------------- falloff

    private static void falloff() {
        for (Emission.Falloff f : Emission.Falloff.values()) {
            int m = f.ordinal();
            require(Math.abs(EmissionMath.falloff(0, m) - 1) < 1e-5, f + " is 1 at the center");
            require(EmissionMath.falloff(1, m) == 0 && EmissionMath.falloff(2, m) == 0, f + " is 0 at and past the end");
            require(EmissionMath.falloff(-1, m) == EmissionMath.falloff(0, m), f + " clamps below 0");
            float prev = 1, maxStep = 0;
            for (int i = 1; i <= 1000; i++) {
                float v = EmissionMath.falloff(i / 1000f, m);
                require(v <= prev + 1e-6f && v >= 0, f + " monotone non-increasing within 0..1");
                maxStep = Math.max(maxStep, prev - v);
                prev = v;
            }
            // Gradient continuity: no jump larger than a smooth curve can make in 1/1000 (SHARP: its 15% edge).
            require(maxStep < (f == Emission.Falloff.SHARP ? .012f : f == Emission.Falloff.INVERSE_SQUARE ? .012f : .005f),
                f + " continuous (largest step " + maxStep + ")");
        }
        require(EmissionMath.falloff(.5f, Emission.Falloff.LINEAR.ordinal()) == .5f, "linear midpoint");
        require(EmissionMath.falloff(.5f, Emission.Falloff.SMOOTH.ordinal()) == .5f, "smooth midpoint");
        require(EmissionMath.falloff(.5f, Emission.Falloff.SHARP.ordinal()) == 1f, "sharp keeps the plateau");
        require(EmissionMath.falloff(.25f, Emission.Falloff.INVERSE_SQUARE.ordinal())
            < EmissionMath.falloff(.25f, Emission.Falloff.GAUSSIAN.ordinal()), "inverse square: hotter center, faster drop");
    }

    // ---------------------------------------------------------------- tone

    private static void tone() {
        // Identity under the knee: the creator's colors are exact at ordinary intensity.
        float[] c = {.2f, .45f, .59f};
        EmissionMath.tone(c, 1);
        require(c[0] == .2f && c[1] == .45f && c[2] == .59f, "identity below the knee, whatever white-hot");
        // Knee: continuous value and slope, always below 1.
        require(Math.abs(EmissionMath.knee(.6f + 1e-4f) - EmissionMath.knee(.6f)) < 2e-4f, "knee continuous");
        float slope = (EmissionMath.knee(.6001f) - EmissionMath.knee(.6f)) / 1e-4f;
        require(Math.abs(slope - 1) < .01f, "knee slope 1 at the joint (" + slope + ")");
        require(EmissionMath.knee(1000) <= 1 && EmissionMath.knee(5) > .95f, "knee bounded by 1");
        require(EmissionMath.knee(10) - EmissionMath.knee(2) > .05f, "gradation kept at high energy (a core reads brighter than its body)");
        // Hue preservation: a saturated cyan-blue at 10x keeps its channel ratios with white-hot 0.
        for (float gain : new float[] {1, 2, 4, 10, 100}) {
            float[] t = {0, .5f * gain, 1 * gain};
            EmissionMath.tone(t, 0);
            require(t[0] == 0 && Math.abs(t[1] / t[2] - .5f) < 1e-4f && t[2] <= 1, "hue kept at x" + gain);
        }
        // The 0.16.0 problem it fixes: per-channel clipping turns (0.2, 0.5, 1) x 3 into (0.6, 1, 1), a different hue.
        float[] clip = {Math.min(.6f, 1), Math.min(1.5f, 1), Math.min(3, 1)};
        float[] kept = {.6f, 1.5f, 3};
        EmissionMath.tone(kept, 0);
        require(Math.abs(clip[1] / clip[2] - 1) < 1e-6 && Math.abs(kept[1] / kept[2] - .5f) < 1e-4, "clipping loses the hue, the tone keeps it");
        // White-hot: monotone in the amount, overexposes only strong energy.
        float lastMin = -1;
        for (float w = 0; w <= 1.0001f; w += .25f) {
            float[] t = {4, .4f, 0};
            EmissionMath.tone(t, w);
            float min = Math.min(t[0], Math.min(t[1], t[2]));
            require(min >= lastMin - 1e-6 && t[0] <= 1 && t[1] <= 1 && t[2] <= 1, "white-hot monotone and bounded");
            lastMin = min;
        }
        float[] plasma = {40, 8, 4};
        EmissionMath.tone(plasma, 1);
        require(plasma[2] > .9f, "white-hot 1 at 40x reaches near white");
        float[] dim = {.9f, .1f, 0};
        EmissionMath.tone(dim, 1);
        require(dim[2] < .15f, "white-hot barely whitens a color just above the knee");
        float[] neg = {-1, Float.NaN, 2};
        EmissionMath.tone(neg, 0);
        require(neg[0] == 0 && neg[1] == 0 && neg[2] <= 1, "negative and NaN channels become 0");
    }

    // ---------------------------------------------------------------- gradient

    private static void gradient() {
        for (int v = 0; v <= 255; v += 5) {
            float back = Emission.toDisplay(Emission.toLinear(v)) * 255;
            require(Math.abs(back - v) < .01f, "sRGB round trip " + v);
        }
        // Red to green: interpolating display values dips in luminance (a dark band); linear light does not.
        float[] out = new float[3];
        int red = 0xffff0000, green = 0xff00ff00;
        float lumRed = .2126f, lumGreen = .7152f;
        float minLinear = 1, minNaive = 1;
        for (int i = 0; i <= 20; i++) {
            float t = i / 20f;
            Emission.linearRamp(new int[] {red, green}, t, out);
            float lum = .2126f * out[0] + .7152f * out[1] + .0722f * out[2];
            float expected = lumRed + (lumGreen - lumRed) * t;
            require(Math.abs(lum - expected) < 1e-4f, "linear-light gradient luminance is linear");
            minLinear = Math.min(minLinear, lum / expected);
            float naiveR = Emission.toLinear(Math.round(255 * (1 - t))), naiveG = Emission.toLinear(Math.round(255 * t));
            minNaive = Math.min(minNaive, (.2126f * naiveR + .7152f * naiveG) / expected);
        }
        require(minLinear > .999f && minNaive < .6f, "display-space gradient darkens the middle (" + minNaive + "), linear does not");
        // Multi-stop: stops hit exactly, eight stops allowed.
        int[] stops = {0xffff0000, 0xff00ff00, 0xff0000ff};
        Emission.linearRamp(stops, .5f, out);
        require(out[0] == 0 && out[1] == 1 && out[2] == 0, "middle stop exact");
        Emission.builder().gradient(1, 2, 3, 4, 5, 6, 7, 8).build();
        passed++;
    }

    // ---------------------------------------------------------------- profile

    private static void profile() {
        float[] core = {3, 0, 2}, inner = {1, 0, 1}, outer = {0, 0, 1}, out = new float[3], prev = new float[3];
        float coreW = .3f, spread = .8f;
        int cm = Emission.Falloff.SMOOTH.ordinal(), hm = Emission.Falloff.GAUSSIAN.ordinal();
        EmissionMath.profile(0, coreW, cm, core, inner, outer, spread, hm, out);
        require(Math.abs(out[0] - 4) < 1e-5 && Math.abs(out[2] - 3) < 1e-5, "center: core plus full inner halo");
        EmissionMath.profile(1 + spread, coreW, cm, core, inner, outer, spread, hm, out);
        require(out[0] == 0 && out[1] == 0 && out[2] == 0, "nothing at the halo's end");
        // Continuity across the core edge and through the halo.
        EmissionMath.profile(0, coreW, cm, core, inner, outer, spread, hm, prev);
        for (int i = 1; i <= 1800; i++) {
            float d = i / 1000f;
            EmissionMath.profile(d, coreW, cm, core, inner, outer, spread, hm, out);
            for (int k = 0; k < 3; k++) require(Math.abs(out[k] - prev[k]) < .02f, "profile continuous at d=" + d);
            System.arraycopy(out, 0, prev, 0, 3);
        }
        // Halo color goes from inner to outer.
        require(EmissionMath.haloPosition(coreW, coreW, spread) == 0 && EmissionMath.haloPosition(1 + spread, coreW, spread) == 1,
            "halo position spans core edge to halo end");
        // Offset: the core moves, both edges stay at 1.
        require(EmissionMath.distance(.5f, .5f) == 0 && Math.abs(EmissionMath.distance(1, .5f) - 1) < 1e-6
            && Math.abs(EmissionMath.distance(-1, .5f) - 1) < 1e-6, "offset core, edges at distance 1");
        require(EmissionMath.distance(-.4f, 0) == EmissionMath.distance(.4f, 0), "symmetric without offset");
        // Independent controls: core intensity 0 leaves the halo, halo intensity 0 leaves the core.
        float[] zero = {0, 0, 0};
        EmissionMath.profile(.1f, coreW, cm, zero, inner, outer, spread, hm, out);
        require(out[0] > 0 && out[0] == inner[0], "halo alone");
        EmissionMath.profile(.1f, coreW, cm, core, zero, zero, spread, hm, out);
        require(out[0] > 0 && out[0] < core[0] && out[1] == 0, "core alone");
    }

    // ---------------------------------------------------------------- api

    private static void api() {
        Emission none = Emission.none();
        require(none.body() == 1 && none.coreIntensity() == 0 && none.haloIntensity() == 0 && none.whiteHot() == 0
            && none.along() == null && none.mask() == Emission.Mask.ALPHA && !none.blooms() && none.maxSpread() == 0, "none defaults");
        Emission neon = Emission.neon(0xffff40d0).build();
        require(neon.coreColor() == 0xffff40d0 && neon.whiteHot() == 0 && neon.coreIntensity() > 1, "neon: colored core, no white");
        Emission plasma = Emission.plasma(0xff3080ff).build();
        require(plasma.coreColor() == 0xffffffff && plasma.whiteHot() > .5f, "plasma: white core is a choice");
        expectRejected(() -> Emission.builder().core(1, -1), "negative core");
        expectRejected(() -> Emission.builder().core(1, 17), "core above 16");
        expectRejected(() -> Emission.builder().coreWidth(1.5f), "core width above 1");
        expectRejected(() -> Emission.builder().halo(1, 1, 1, 5), "spread above 4");
        expectRejected(() -> Emission.builder().whiteHot(2), "white-hot above 1");
        expectRejected(() -> Emission.builder().offset(-2), "offset below -1");
        expectRejected(() -> Emission.builder().bloom(5, .5f), "bloom above 4");
        expectRejected(() -> Emission.builder().gradient(), "empty gradient");
        expectRejected(() -> Emission.builder().gradient(1, 2, 3, 4, 5, 6, 7, 8, 9), "9 stops");
        expectRejected(() -> Emission.builder().track(Emission.Param.BLOOM, "Bad"), "bad track name");
        expectRejected(() -> Emission.builder().track(Emission.Param.BLOOM, "a").track(Emission.Param.BLOOM, "b"), "double binding");
        // Timeline animation of the emission.
        var tl = Timeline.builder(100).track("hot", keyframe(0, 0f), keyframe(100, 8f)).track("bloom", keyframe(0, 2f)).build();
        Emission animated = Emission.builder().core(0xffffffff, 1).track(Emission.Param.CORE_INTENSITY, "hot")
            .track(Emission.Param.HALO_SPREAD, "hot").track(Emission.Param.BLOOM, "bloom").build();
        animated.validate(tl);
        require(Math.abs(animated.sample(tl.at(50)).coreIntensity() - 4) < 1e-4, "core intensity track");
        require(animated.sample(tl.at(100)).haloSpread() == Emission.MAX_SPREAD, "spread track clamped to its range");
        require(animated.sample(null).coreIntensity() == 1, "no sampler: the constants");
        require(animated.maxSpread() == Emission.MAX_SPREAD && animated.blooms(), "animated spread bounds and bloom");
        expectRejected(() -> Emission.builder().track(Emission.Param.GAIN, "nope").build().validate(tl), "unknown track");
        // Hosts.
        Trail plain = Trail.motion(Point.center()).build();
        require(plain.emission() == null, "trails stay non-emissive by default");
        Trail lit = Trail.motion(Point.center()).emission(neon).build();
        require(lit.emission() == neon, "trail emission");
        expectRejected(() -> Trail.motion(Point.center()).emission(animated).build().validate(Timeline.empty(20)), "trail validates its emission");
        Trail.motion(Point.center()).emission(animated).build().validate(tl);
        passed++;
        Beam beam = Beam.builder(Point.center(), Point.center(0, 5, 0)).emission(neon).build();
        require(beam.emission() == neon && Beam.builder(Point.center(), Point.center(0, 1, 0)).build().emission() == null, "beam emission");
        expectRejected(() -> Beam.builder(Point.center(), Point.center(0, 5, 0)).emission(animated).build().validate(Timeline.empty(10)),
            "beam validates its emission");
        Light light = Light.spot(Point.center()).emission(neon).build();
        require(light.emission() == neon && light.projected() && !Light.point(Point.center()).build().projected(),
            "light emission takes the extended path, plain lights keep the fast one");
        expectRejected(() -> Light.point(Point.center()).emission(animated).build().validate(Timeline.empty(10)), "light validates its emission");
        require(EmissionMath.codes(Emission.builder().falloff(Emission.Falloff.EXPONENTIAL, Emission.Falloff.SHARP)
            .mask(Emission.Mask.CHANNELS).build(), 5) == 4 + 8 * 0 + 64 * 3 + 256 * 5, "codes packing");
    }

    // ---------------------------------------------------------------- geometry

    /** Collected vertices with their age. */
    static final class Aged implements TrailMesher.Sink {
        final List<float[]> v = new ArrayList<>();
        @Override public void vertex(float x, float y, float z, float u, float vv, int argb, float across, float soft, float glow) {
            throw new AssertionError("the mesher must call the aged vertex");
        }
        @Override public void vertex(float x, float y, float z, float u, float vv, int argb, float across, float soft, float glow,
                                     float age) {
            v.add(new float[] {x, y, z, u, vv, across, age});
        }
    }

    private static void geometry() {
        // Motion trail: the outer halo widens the quad around the same center line.
        Trail t = Trail.motion(Point.center()).width(.4f).lifetime(20).emission(Emission.neon(0xff00ffff).build()).build();
        TrailHistory h = new TrailHistory(t.maxSamples());
        for (int i = 0; i <= 10; i++) h.offer(i, i * .5, 64, 0, 0, 0, 0, TrailCheck.rules(t));
        Aged plain = new Aged(), wide = new Aged();
        var s = TrailCheck.style(t, 10, 2.5, 74, 0);
        int a = new TrailMesher().history(h, s, plain);
        s.halo = 1.6;
        int b = new TrailMesher().history(h, s, wide);
        require(a == b && a > 0, "the halo adds no segment");
        for (int i = 0; i < plain.v.size(); i += 4) { // quad: left i, right i, right i+1, left i+1
            float[] l0 = plain.v.get(i), r0 = plain.v.get(i + 1), l1 = wide.v.get(i), r1 = wide.v.get(i + 1);
            double w0 = dist(l0, r0), w1 = dist(l1, r1);
            require(Math.abs(w1 / w0 - 1.6) < 1e-4, "halo widens by 1 + spread");
            for (int k = 0; k < 3; k++) require(Math.abs((l0[k] + r0[k]) - (l1[k] + r1[k])) < 1e-4, "same center line");
            require(l1[5] == -1 && r1[5] == 1, "across stays -1..1 on the widened quad");
            require(l1[6] >= 0 && l1[6] <= 1 && l1[6] == r1[6], "age per vertex");
        }
        require(plain.v.get(0)[6] < .05f, "head vertex age near 0");
        // Sweep: the body (base to tip) keeps its exact place inside the widened span.
        Trail sw = Trail.sweep(Point.center(), Point.center(0, 2, 0)).lifetime(20)
            .emission(Emission.builder().halo(0xffffffff, 0xff0000ff, 1, .5f).build()).build();
        TrailHistory hs = new TrailHistory(sw.maxSamples());
        for (int i = 0; i <= 8; i++) {
            double ang = i * .2;
            hs.offer(i, 0, 64, 0, 2 * Math.sin(ang), 66 + 0 * ang, 2 * Math.cos(ang), TrailCheck.rules(sw));
        }
        require(hs.maxSpan() > 1.9 && hs.maxSpan() < 4, "max span of the swept edges");
        Aged sp = new Aged(), sw2 = new Aged();
        var ss = TrailCheck.style(sw, 8, 0, 70, 6);
        ss.subdivisions = 0;
        new TrailMesher().history(hs, ss, sp);
        ss.halo = 1.5;
        new TrailMesher().history(hs, ss, sw2);
        require(sp.v.size() == sw2.v.size() && !sp.v.isEmpty(), "sweep halo adds no segment");
        for (int i = 0; i < sp.v.size(); i += 4) {
            double w0 = dist(sp.v.get(i), sp.v.get(i + 1)), w1 = dist(sw2.v.get(i), sw2.v.get(i + 1));
            require(Math.abs(w1 / w0 - 1.5) < 1e-4, "sweep span widened by 1 + spread");
            for (int k = 0; k < 3; k++) require(Math.abs(sp.v.get(i)[k] - sw2.v.get(i)[k]) < 1e-5, "sweep base edge fixed (halo past the tip only)");
        }
    }

    // ---------------------------------------------------------------- quality

    private static void quality() {
        require(EmissionMath.bloomLevels("LOW") == 0 && EmissionMath.bloomLevels("BALANCED") == 4
            && EmissionMath.bloomLevels("HIGH") == 5 && EmissionMath.bloomLevels("ULTRA") == 6
            && EmissionMath.bloomLevels("UNLIMITED") == 6, "bloom levels per profile (LOW: analytic halo only)");
        require(EmissionMath.maxSpread("LOW") == 1 && EmissionMath.maxSpread("BALANCED") == Emission.MAX_SPREAD,
            "LOW simplifies a wide halo instead of dropping it");
        require(Math.abs(EmissionMath.linearIntensity(1) - 1) < 1e-6 && Math.abs(EmissionMath.linearIntensity(2) - 4.595f) < 1e-2,
            "trail intensity keeps its display meaning");
    }

    // ---------------------------------------------------------------- glsl

    private static void glsl() {
        Path base = Path.of("src/main/resources/assets/calamidade_awakening/shaders");
        try {
            String include = Files.readString(base.resolve("include/calamidade_emission.glsl"));
            String fx = Files.readString(base.resolve("fx/calamidade_emission.glsl"));
            require(include.equals(fx), "shaders/include and shaders/fx copies of calamidade_emission.glsl are identical");
            require(include.contains("0.6 + 0.4 * x / (1.0 + x)") && EmissionMath.KNEE == .6f, "same knee in GLSL and Java");
            require(include.contains("0.01831564") && include.contains("0.0625"), "same falloff constants in GLSL and Java");
        } catch (java.io.IOException e) {
            throw new AssertionError("emission GLSL not readable from the project directory: " + e);
        }
    }

    // ---------------------------------------------------------------- helpers

    static double dist(float[] a, float[] b) {
        double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
        return Math.sqrt(x * x + y * y + z * z);
    }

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
