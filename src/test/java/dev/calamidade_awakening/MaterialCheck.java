package dev.calamidade_awakening;

import dev.calamidade_awakening.api.EmissionMath;
import dev.calamidade_awakening.api.EmissionRows;
import dev.calamidade_awakening.api.EnergyMaterialMath;
import dev.calamidade_awakening.api.PrimitiveMesher;
import dev.calamidade_awakening.api.TrailMesher;
import dev.calamidade_awakening.api.v1.EnergyMaterial;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Primitive;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Trail;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Material & Emission 0.16.4: timeline oscillators, the EnergyMaterial API and its pure mirror, the extended emission
 * controls, emission row packing (0.16.1 rows unchanged), primitives (API, states, geometry, bounds, caps) and the light
 * surface response. Pure; part of checkBudget, also alone through {@code ./gradlew testMaterials}.
 */
public final class MaterialCheck {
    private MaterialCheck() {}
    private static int passed;

    public static void main(String[] args) {
        run();
        System.out.println("testMaterials: " + passed + " checks passed");
    }

    static void run() {
        group("oscillator", MaterialCheck::oscillator);
        group("material", MaterialCheck::material);
        group("noise", MaterialCheck::noise);
        group("emission", MaterialCheck::emission);
        group("rows", MaterialCheck::rows);
        group("primitive", MaterialCheck::primitive);
        group("mesh", MaterialCheck::mesh);
        group("light", MaterialCheck::light);
        group("glsl", MaterialCheck::glsl);
    }

    private static void group(String name, Runnable body) {
        int before = passed;
        body.run();
        System.out.println("PASS material." + name + " (" + (passed - before) + " checks)");
    }

    // ---------------------------------------------------------------- oscillators

    private static void oscillator() {
        Timeline t = Timeline.builder(200).track("charge", keyframe(0, 0), keyframe(100, 1))
            .oscillator("throb", Timeline.Wave.SINE, 1, .5f, 20)
            .oscillator("beat", Timeline.Wave.PULSE, .5f, .5f, 10, .25f, "charge").build();
        require(t.hasTrack("throb") && t.hasTrack("beat") && t.hasTrack("charge"), "oscillators are tracks");
        require(t.tracks().size() == 3, "track names include oscillators");
        require(t.keyframes("throb").isEmpty(), "an oscillator has no keyframes");
        require(Math.abs(t.value("throb", 0) - 1) < 1e-6 && Math.abs(t.value("throb", 5) - 1.5f) < 1e-5
            && Math.abs(t.value("throb", 15) - .5f) < 1e-5, "sine: base ± amplitude at quarter periods");
        require(t.value("beat", 0) == 0, "scaled by the keyframe track (charge 0)");
        float b50 = t.value("beat", 50), raw = t.oscillator("beat").at(50);
        require(Math.abs(b50 - raw * .5f) < 1e-6, "scale multiplies the wave");
        for (Timeline.Wave w : Timeline.Wave.values()) {
            float min = 9, max = -9;
            for (int i = 0; i < 400; i++) {
                float v = w.at(i * .0731);
                min = Math.min(min, v); max = Math.max(max, v);
                require(w.at(i * .0731) == v, w + " deterministic");
            }
            require(min >= -1.0001f && max <= 1.0001f, w + " within -1..1");
            require(max - min > .5f, w + " varies");
        }
        require(Timeline.Wave.SQUARE.at(.25) == 1 && Timeline.Wave.SQUARE.at(.75) == -1, "square halves");
        require(Math.abs(Timeline.Wave.NOISE.at(3) - Timeline.Wave.NOISE.at(3.0001)) < .01f, "noise is smooth");
        expectRejected(() -> Timeline.builder(10).oscillator("x", Timeline.Wave.SINE, 0, 1, .1f), "period below 0.5");
        expectRejected(() -> Timeline.builder(10).track("x", keyframe(0, 1)).oscillator("x", Timeline.Wave.SINE, 0, 1, 4),
            "oscillator name clashing with a track");
        expectRejected(() -> Timeline.builder(10).oscillator("x", Timeline.Wave.SINE, 0, 1, 4, 0, "missing"),
            "unknown scale track");
        expectRejected(() -> t.value("nope", 0), "unknown track still rejected");
    }

    // ---------------------------------------------------------------- material API

    private static void material() {
        var m = EnergyMaterial.plasma().build();
        require(m.layerCount() == 2 && m.warp() > 0 && m.distort() > 0, "plasma starting point has two layers, warp, distort");
        require(EnergyMaterial.electric().build().flicker() > 0, "electric flickers");
        require(EnergyMaterial.corona().build().layer(0).pattern() == EnergyMaterial.Pattern.RAYS, "corona: rays");
        require(EnergyMaterial.runic().build().layer(0).space() == EnergyMaterial.Space.POLAR, "runic: polar runes");
        expectRejected(() -> EnergyMaterial.builder().build(), "material without layers");
        expectRejected(() -> EnergyMaterial.builder().layer(EnergyMaterial.layer(EnergyMaterial.Pattern.NOISE).build())
            .layer(EnergyMaterial.layer(EnergyMaterial.Pattern.NOISE).build())
            .layer(EnergyMaterial.layer(EnergyMaterial.Pattern.NOISE).build()), "three layers");
        expectRejected(() -> EnergyMaterial.layer(EnergyMaterial.Pattern.NOISE).amount(2).build(), "MULTIPLY amount above 1");
        expectRejected(() -> EnergyMaterial.layer(EnergyMaterial.Pattern.NOISE).scale(0, 1), "scale 0");
        expectRejected(() -> EnergyMaterial.builder().warp(3), "warp above 2");
        var tracked = EnergyMaterial.builder().layer(EnergyMaterial.layer(EnergyMaterial.Pattern.PLASMA).build())
            .track(EnergyMaterial.Param.AMOUNT, "amt").track(EnergyMaterial.Param.HOT, "throb").build();
        Timeline t = Timeline.builder(40).track("amt", keyframe(0, 0), keyframe(40, .8f))
            .oscillator("throb", Timeline.Wave.SINE, 4, 2, 8).build();
        tracked.validate(t);
        var st = tracked.sample(t.at(20));
        require(Math.abs(st.amount() - .4f) < 1e-5, "AMOUNT follows its keyframe track");
        require(Math.abs(st.hot() - t.value("throb", 20)) < 1e-5, "HOT follows an oscillator");
        expectRejected(() -> tracked.validate(Timeline.builder(40).build()), "material reading an unknown track");
        expectRejected(() -> EnergyMaterial.builder().layer(EnergyMaterial.layer(EnergyMaterial.Pattern.NOISE).build())
            .track(EnergyMaterial.Param.AMOUNT_2, "amt").build().validate(t), "AMOUNT_2 without a second layer");
        var f = EnergyMaterial.electric().build();
        float lo = 1, hi = 0;
        for (int i = 0; i < 200; i++) {
            float v = f.flickerAt(f.flicker(), i * .05, .3f);
            lo = Math.min(lo, v); hi = Math.max(hi, v);
            require(v == f.flickerAt(f.flicker(), i * .05, .3f), "flicker deterministic");
        }
        require(lo >= 1 - f.flicker() - 1e-5 && hi <= 1 && hi - lo > .05f, "flicker within [1 - amount, 1] and alive");
        require(f.flickerAt(0, 3, .2f) == 1, "no flicker at amount 0");
    }

    // ---------------------------------------------------------------- noise mirror

    private static void noise() {
        for (int i = 0; i < 2000; i++) {
            float v = EnergyMaterialMath.noise3(i * .173f - 50, i * .071f, i * .013f, 0);
            require(v >= 0 && v <= 1, "noise within 0..1");
        }
        // Periodic along x when asked (seamless around a circle).
        for (int i = 0; i < 50; i++) {
            float y = i * .31f, z = i * .07f;
            require(Math.abs(EnergyMaterialMath.noise3(.37f, y, z, 7) - EnergyMaterialMath.noise3(7.37f, y, z, 7)) < 1e-6,
                "noise periodic with its period");
            require(Math.abs(EnergyMaterialMath.fbm(.37f, y, z, 5, 3) - EnergyMaterialMath.fbm(5.37f, y, z, 5, 3)) < 1e-5,
                "fbm periodic with its period");
        }
        require(EnergyMaterialMath.wrap(-1, 7) == 6 && EnergyMaterialMath.wrap(14, 7) == 0 && EnergyMaterialMath.wrap(-9, 0) == -9,
            "lattice wrap");
        // Continuity: a small step never jumps.
        for (int p = 0; p < 8; p++) {
            if (p == 4 || p == 8) continue; // cell edges and glyph strokes have sharp, antialiased-in-shader edges
            float prev = EnergyMaterialMath.pattern(p, 0, .3f, .5f, .3f, 0, 3), worst = 0;
            for (int i = 1; i < 2000; i++) {
                float v = EnergyMaterialMath.pattern(p, i * .002f, .3f, .5f, .3f, 0, 3);
                worst = Math.max(worst, Math.abs(v - prev));
                prev = v;
            }
            require(worst < .08f, "pattern " + EnergyMaterial.Pattern.values()[p] + " continuous (step " + worst + ")");
        }
        for (int p = 0; p < 9; p++) for (int i = 0; i < 300; i++) {
            float v = EnergyMaterialMath.pattern(p, i * .37f - 40, i * .21f, i * .05f, (i % 5) * .25f, i % 2 == 0 ? 0 : 9, 1 + i % 4);
            require(Float.isFinite(v) && v >= 0 && v <= 3.0001f, "pattern " + p + " bounded");
        }
        require(EnergyMaterialMath.pattern(9, 1, 2, 3, .5f, 0, 3) == 1, "TEXTURE reads 1 without a host texture");
        require(EnergyMaterialMath.distortion(1, 2, 3, 0, .5f) == 0, "no distortion at amount 0");
        for (int i = 0; i < 500; i++)
            require(Math.abs(EnergyMaterialMath.distortion(i * .1f, i * .03f, i * .02f, .4f, .2f)) <= .4f + 1e-5, "distortion bounded");
        require(EnergyMaterialMath.octaves("LOW") == 2 && EnergyMaterialMath.octaves("BALANCED") == 3
            && EnergyMaterialMath.octaves("ULTRA") == 4, "octaves per profile");
        require(EnergyMaterialMath.layers("LOW") == 1 && EnergyMaterialMath.layers("HIGH") == 2, "layers per profile");
    }

    // ---------------------------------------------------------------- emission refinements

    private static void emission() {
        var plain = Emission.neon(0xff40c0ff).build();
        require(!plain.extended(), "0.16.1 emission is not extended");
        var e = Emission.neon(0xff40c0ff).rim(0xffffffff, 2, .2f).heat(.7f).textureDetail(.5f)
            .material(EnergyMaterial.plasma().build()).build();
        require(e.extended() && e.rimIntensity() == 2 && e.heat() == .7f && e.textureDetail() == .5f && e.material() != null,
            "rim, heat, detail and material stored");
        var s = e.sample(null);
        require(s.rim() == 2 && s.heat() == .7f, "state carries rim and heat");
        var compat = new Emission.State(1, .3f, 1, .5f, 1, 0, 0, 0, 1, 0);
        require(compat.rim() == 0 && compat.heat() == 0, "0.16.1 State constructor kept (no rim, no heat)");
        expectRejected(() -> Emission.builder().rim(0xffffffff, 17, .2f), "rim intensity above 16");
        expectRejected(() -> Emission.builder().rim(0xffffffff, 1, 0), "rim width 0");
        expectRejected(() -> Emission.builder().heat(1.5f), "heat above 1");
        expectRejected(() -> Emission.builder().textureDetail(-.1f), "negative detail");
        Timeline t = Timeline.builder(40).track("rim", keyframe(0, 0), keyframe(40, 4)).build();
        var tracked = Emission.builder().track(Emission.Param.RIM_INTENSITY, "rim").build();
        require(tracked.extended(), "a rim track makes the emission extended");
        require(Math.abs(tracked.sample(t.at(20)).rim() - 2) < 1e-5, "RIM_INTENSITY track");
        expectRejected(() -> Emission.builder().material(EnergyMaterial.builder().layer(EnergyMaterial.layer(EnergyMaterial.Pattern.NOISE)
            .build()).track(EnergyMaterial.Param.WARP, "nope").build()).build().validate(t), "emission validates its material tracks");
    }

    // ---------------------------------------------------------------- rows

    private static void rows() {
        require(EmissionMath.TRAIL_TEXELS == EmissionRows.TEXELS && EmissionRows.TEXELS == 50, "row width 50 texels");
        Trail tr = Trail.motion(Point.center(0, 0, 0)).gradient(0xffff4080, 0xff4080ff)
            .emission(Emission.neon(0xffff40c0).build()).build();
        Timeline.Sampler time = Timeline.builder(40).build().at(10);
        EmissionRows rows = new EmissionRows(4);
        rows.begin();
        java.util.Arrays.fill(rows.data(), 777f);
        int r = rows.reserve();
        require(r == 1, "first row");
        var es = tr.emission().sample(time);
        rows.writeTrail(tr, tr.sample(time), tr.emission(), es, .6f, 0, 0, 1, EmissionRows.Context.trail(.5, .3f, "HIGH", time));
        float[] d = rows.data();
        int codes = (int) d[3 * 4 + 2];
        require(((codes >> 8) & (EmissionRows.FLAG_EXTENDED | EmissionRows.FLAG_MATERIAL)) == 0,
            "a 0.16.1 emission writes a 0.16.1 row (no extended flags)");
        require(d[EmissionRows.EXTENDED * 4] == 777f && d[(EmissionRows.TEXELS - 1) * 4 + 3] == 777f,
            "a 0.16.1 row leaves the extended texels untouched (never read)");
        float[] c = new float[3];
        Emission.linear(0xffff40c0, c);
        require(Math.abs(d[0] - c[0] * es.coreIntensity() * es.gain() * tr.sample(time).intensity()) < 1e-6,
            "core texel = linear color × intensity × gain (0.16.1 formula)");
        var mat = EnergyMaterial.plasma().hot(0xffffffff, 2).build();
        Trail t2 = Trail.motion(Point.center(0, 0, 0)).emission(Emission.neon(0xff40ffa0).rim(0xffffffff, 1, .3f).material(mat).build()).build();
        rows.reserve();
        rows.writeTrail(t2, t2.sample(time), t2.emission(), t2.emission().sample(time), .6f, 0, 0, 1,
            EmissionRows.Context.trail(2.0, .3f, "LOW", time));
        int k = EmissionRows.TEXELS * 4;
        int codes2 = (int) d[k + 3 * 4 + 2];
        require(((codes2 >> 8) & EmissionRows.FLAG_EXTENDED) != 0 && ((codes2 >> 8) & EmissionRows.FLAG_MATERIAL) != 0,
            "extended and material flags");
        int m = k + EmissionRows.MATERIAL * 4;
        require((int) d[m] % 16 == EnergyMaterial.Pattern.PLASMA.ordinal(), "layer A code: pattern");
        require(((int) d[m] >> 10) + 1 == 2, "LOW: two octaves");
        require(d[m + 8] == -1, "LOW: second layer dropped (code -1)");
        require(Math.abs(d[m + 16] - 2.0f) < 1e-5 && d[m + 19] == .3f, "material clock = seconds × speed; seed");
        require(d[k + EmissionRows.EXTENDED * 4 + 3] == .3f, "rim width");
        require(rows.count() == 2 && rows.reserve() == 3, "row count");
        EmissionRows full = new EmissionRows(1);
        full.begin();
        full.reserve();
        full.writeTrail(tr, tr.sample(time), tr.emission(), es, 0, 0, 0, 1, EmissionRows.Context.trail(0, 0, "HIGH", time));
        require(full.reserve() == 0, "a full table refuses (host falls back)");
    }

    // ---------------------------------------------------------------- primitives

    private static void primitive() {
        Point c = Point.center(0, 0, 0);
        var b = Primitive.billboard(c, 2).build();
        require(b.kind() == Primitive.Kind.BILLBOARD && b.facing() == Primitive.Facing.CAMERA && b.radial(), "billboard defaults");
        var r = Primitive.ring(c, 3, .5f).build();
        require(r.facing() == Primitive.Facing.FIXED && r.pitch() == 90 && r.width() == .5f, "ring lies flat");
        var col = Primitive.column(c, Point.center(0, 5, 0), .5f).taper(1, .2f).build();
        require(col.twoPoints() && col.width() == 1 && col.profile() == Primitive.Profile.ACROSS, "column: two points, across");
        var s = Primitive.billboard(c, 2).stretch(1, .05f).build();
        require(Math.abs(s.size() - 2) < 1e-6 && Math.abs(s.height() - .1f) < 1e-6, "stretch scales the half extents");
        require(Primitive.flare(c, 1, 0xffffa040, 2).length == 4, "flare helper: four layers");
        expectRejected(() -> Primitive.billboard(c, 0), "size 0");
        expectRejected(() -> Primitive.ring(c, 1, 3).build(), "ring thicker than its diameter");
        expectRejected(() -> Primitive.streak(c, null, 1), "streak without a second point");
        expectRejected(() -> Primitive.billboard(c, 1).texture("bad"), "bad texture location");
        expectRejected(() -> Primitive.column(c, c, 1).fade(.7f, .7f), "fades above 1");
        expectRejected(() -> Primitive.column(c, c, 1).segments(0), "0 segments");
        Timeline t = Timeline.builder(100).phase("on", 10, 90, 10, 10).track("size", keyframe(0, 0), keyframe(100, 2))
            .oscillator("spin", Timeline.Wave.SAW, 0, 180, 20).build();
        var p = Primitive.disc(c, 1).weightPhase("on").track(Primitive.Param.SIZE, "size").track(Primitive.Param.ROTATION, "spin")
            .spin(90).arc(.5f).build();
        p.validate(t);
        var st = p.sample(t.at(50));
        require(st.weight() == 1 && Math.abs(st.size() - 1) < 1e-5, "phase weight and SIZE track");
        require(Math.abs(st.rotation() - (90 * 2.5f + t.value("spin", 50))) < 1e-3, "spin × seconds + ROTATION track");
        require(st.reveal() == .5f, "a disc's reveal defaults to its arc");
        require(!p.sample(t.at(0)).visible(), "invisible outside its phase");
        expectRejected(() -> Primitive.billboard(c, 1).weightPhase("missing").build().validate(t), "unknown phase");
        expectRejected(() -> Primitive.billboard(c, 1).track(Primitive.Param.ALPHA, "missing").build().validate(t), "unknown track");
        require(PrimitiveMesher.cap("LOW") == 48 && PrimitiveMesher.cap("BALANCED") == 128 && PrimitiveMesher.cap("HIGH") == 256
            && PrimitiveMesher.cap("ULTRA") == 384 && PrimitiveMesher.cap("UNLIMITED") == PrimitiveMesher.MAX_PER_FRAME,
            "per-frame caps");
    }

    // ---------------------------------------------------------------- geometry

    private record V(float x, float y, float z, float u, float v, int argb, float across, float age) {}

    private static List<V> mesh(Primitive p, Primitive.State st, PrimitiveMesher.Frame f, float spread, String profile,
                                PrimitiveMesher mesher) {
        List<V> out = new ArrayList<>();
        mesher.mesh(p, st, f, spread, profile, 1000, new TrailMesher.Sink() {
            @Override public void vertex(float x, float y, float z, float u, float v, int argb, float across, float s, float g) {
                vertex(x, y, z, u, v, argb, across, s, g, 0);
            }
            @Override public void vertex(float x, float y, float z, float u, float v, int argb, float across, float s, float g, float age) {
                out.add(new V(x, y, z, u, v, argb, across, age));
            }
        });
        return out;
    }

    private static void mesh() {
        Point c = Point.center(0, 0, 0);
        Timeline.Sampler time = Timeline.builder(40).build().at(0);
        var mesher = new PrimitiveMesher();
        var f = new PrimitiveMesher.Frame();
        f.ax = 0; f.ay = 0; f.az = -10;
        // Billboard: one quad around the anchor, radial coordinates at ±(1 + spread), facing the camera.
        var bb = Primitive.billboard(c, 2).build();
        var vs = mesh(bb, bb.sample(time), f, .5f, "HIGH", mesher);
        require(vs.size() == 4 && mesher.mode == EmissionRows.RADIAL, "billboard: one radial quad");
        for (V v : vs) {
            require(Math.abs(Math.abs(v.u()) - 1.5f) < 1e-5 && Math.abs(Math.abs(v.v()) - 1.5f) < 1e-5, "radial UV = ±(1 + spread)");
            require(Math.abs(Math.abs(v.x()) - 3) < 1e-5 && Math.abs(v.z() + 10) < 1e-5, "camera-facing extent = size × (1 + spread)");
        }
        // Ring: an annulus; every vertex's UV is its position in outer-radius units (exact radial interpolation).
        var ring = Primitive.ring(c, 4, 1).build();
        vs = mesh(ring, ring.sample(time), f, 0, "HIGH", mesher);
        require(vs.size() % 4 == 0 && vs.size() / 4 == PrimitiveMesher.ringSegments(1, 4.5, "HIGH"), "ring segments");
        require(Math.abs(mesher.inner - 4 / 4.5f) < 1e-5 && Math.abs(mesher.band - .5f / 4.5f) < 1e-5, "ring inner and band fractions");
        for (V v : vs) {
            double r = Math.hypot(v.x(), v.z() + 10), q = Math.hypot(v.u(), v.v());
            require(Math.abs(r - q * 4.5) < 1e-3, "ring vertex UV is its radius / outer radius");
            require(Math.abs(v.y()) < 1e-5, "flat ring lies in the horizontal plane");
        }
        require(mesh(ring, ring.sample(time), f, 0, "LOW", mesher).size() < vs.size(), "LOW draws fewer ring segments");
        var arcDisc = Primitive.disc(c, 2).arc(.25f).build();
        vs = mesh(arcDisc, arcDisc.sample(time), f, 0, "HIGH", mesher);
        require(mesher.arc == .25f && mesher.inner == 0 && mesher.band == 1 && vs.size() / 4 < 32, "partial disc: a fan over its arc");
        // Column: lengthwise segments with taper; across ±1; age 0..1; fades.
        var col = Primitive.column(c, Point.center(0, 1, 0), .5f).taper(1, 0).fade(.25f, 0).segments(4).build();
        f.bx = 0; f.by = 8; f.bz = -10;
        vs = mesh(col, col.sample(time), f, 0, "HIGH", mesher);
        require(vs.size() == 16 && mesher.mode == EmissionRows.STRIP, "column: 4 segments");
        require(Math.abs(Math.hypot(vs.get(0).x() - vs.get(3).x(), vs.get(0).z() - vs.get(3).z()) - 1) < 1e-4,
            "full width at the base");
        V tip = vs.get(13);
        require(Math.abs(tip.y() - 8) < 1e-4 && Math.abs(tip.x()) < 1e-4, "tapered to a point at the top");
        require((vs.get(0).argb() >>> 24) == 0 && (vs.get(4).argb() >>> 24) == 255, "fade-in at the start");
        require(vs.get(0).across() == -1 && vs.get(3).across() == 1 && vs.get(1).age() == .25f, "across and age");
        // Facing: the column's quad is perpendicular to the view of its middle.
        double sx = vs.get(3).x() - vs.get(0).x(), sz = vs.get(3).z() - vs.get(0).z();
        require(Math.abs(sx * 0 + sz * -10) < 1e-4, "axis billboard faces the camera");
        // Reveal grows a column from its first point.
        Timeline grow = Timeline.builder(20).track("rev", keyframe(0, .5f)).build();
        var growing = Primitive.column(c, c, .5f).track(Primitive.Param.REVEAL, "rev").segments(2).build();
        vs = mesh(growing, growing.sample(grow.at(0)), f, 0, "HIGH", mesher);
        require(Math.abs(vs.get(6).y() - 4) < 1e-4, "reveal 0.5 draws half the length");
        // Bounds include the halo.
        double r0 = PrimitiveMesher.boundingRadius(bb, bb.sample(time), f, 0), r1 = PrimitiveMesher.boundingRadius(bb, bb.sample(time), f, 1);
        require(r1 > r0 * 1.9, "bounds grow with the halo spread");
        // Fixed plane faces forward at pitch 0.
        var plane = Primitive.plane(c, 4, 2).orientation(0, 0).build();
        f.ax = 0; f.ay = 0; f.az = 0;
        vs = mesh(plane, plane.sample(time), f, 0, "HIGH", mesher);
        for (V v : vs) require(Math.abs(v.z()) < 1e-5 && Math.abs(Math.abs(v.x()) - 2) < 1e-5 && Math.abs(Math.abs(v.y()) - 1) < 1e-5,
            "standing plane in the instance's x-y plane");
        require(mesher.mode == EmissionRows.FLAT, "plane: flat profile");
        // quads(): the exact count mesh() writes (admission against the lane's shared segment budget).
        f.ax = 0; f.ay = 0; f.az = -10; f.bx = 0; f.by = 8; f.bz = -10;
        var flatBoard = Primitive.billboard(c, 2).profile(Primitive.Profile.ACROSS).segments(5).build();
        var bigRing = Primitive.ring(c, 20, 2).arc(.6f).build();
        for (Primitive p : List.of(bb, ring, arcDisc, col, plane, flatBoard, bigRing, Primitive.disc(c, 3).build()))
            for (String profile : List.of("LOW", "BALANCED", "HIGH", "ULTRA")) {
                var st = p.sample(time);
                require(PrimitiveMesher.quads(p, st, profile) == mesh(p, st, f, .3f, profile, mesher).size() / 4,
                    "quads() equals the quads mesh() writes");
            }
    }

    // ---------------------------------------------------------------- light surface response

    private static void light() {
        var plain = Light.point(Point.center(0, 0, 0)).build();
        require(!plain.surfaceResponse(), "0.15 light has no surface response (exact old path)");
        var l = Light.point(Point.center(0, 0, 0)).sourceRadius(2).highlight(1.5f, 48).build();
        Timeline.Sampler time = Timeline.builder(10).build().at(0);
        var s = l.surface(time);
        require(l.surfaceResponse() && s.active() && s.sourceRadius() == 2 && s.highlight() == 1.5f && s.sharpness() == 48,
            "source radius and highlight");
        Timeline t = Timeline.builder(40).oscillator("glow", Timeline.Wave.SINE, 2, 1, 20).build();
        var tracked = Light.point(Point.center(0, 0, 0)).track(Light.Param.HIGHLIGHT, "glow").build();
        tracked.validate(t);
        require(tracked.surfaceResponse() && Math.abs(tracked.surface(t.at(5)).highlight() - 3) < 1e-5, "HIGHLIGHT track (oscillator)");
        expectRejected(() -> Light.point(Point.center(0, 0, 0)).sourceRadius(65), "source radius above 64");
        expectRejected(() -> Light.point(Point.center(0, 0, 0)).highlight(1, 0), "sharpness below 1");
    }

    // ---------------------------------------------------------------- GLSL

    private static void glsl() {
        Path base = Path.of("src/main/resources/assets/calamidade_awakening/shaders");
        try {
            String include = Files.readString(base.resolve("include/calamidade_emission.glsl"));
            require(include.equals(Files.readString(base.resolve("fx/calamidade_emission.glsl"))), "emission GLSL copies identical");
            for (String fn : new String[] {"caeHashU", "caeHash3", "caeNoise3", "caeFbm", "caePattern", "caeLayerCoord",
                "caeApplyLayer", "caeDistortion", "caeMaterial", "caeRim", "caeHeat"})
                require(include.contains(fn + "("), "GLSL defines " + fn);
            require(include.contains("0x7feb352du") && include.contains("0x846ca68bu") && include.contains("0x9e3779b9u"),
                "same hash constants in GLSL and Java");
            String trail = Files.readString(base.resolve("core/trail.fsh"));
            require(trail.contains("row(41)") && trail.contains("row(49)") && trail.contains("(flags & 16)") && trail.contains("(flags & 32)"),
                "trail shader reads the extended texels only behind their flags");
            String beams = Files.readString(base.resolve("fx/beams.fsh"));
            require(beams.contains("beamTexel(26, i)") && beams.contains("t6.w > 0.5"), "beams read texels 19..26 behind 6.w");
            String lights = Files.readString(base.resolve("fx/lights.fsh"));
            require(lights.contains("lightTexel(17, i)") && lights.contains("(code >> 19)"), "lights read texel 17 behind bit 19");
            String bloom = Files.readString(base.resolve("core/emission_bloom.json"));
            require(bloom.contains("\"1-dstcolor\""), "bloom composite uses the screen blend");
        } catch (java.io.IOException e) {
            throw new AssertionError("shaders not readable from the project directory: " + e);
        }
    }

    // ---------------------------------------------------------------- helpers

    private static void expectRejected(Runnable action, String test) {
        try {
            action.run();
            throw new AssertionError(test + " accepted");
        } catch (IllegalArgumentException | NullPointerException expected) { passed++; }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        passed++;
    }
}
