package dev.calamidade_awakening;

import dev.calamidade_awakening.api.EmissionRows;
import dev.calamidade_awakening.api.EnergyMaterialMath;
import dev.calamidade_awakening.api.PrimitiveMesher;
import dev.calamidade_awakening.api.TrailMesher;
import dev.calamidade_awakening.api.v1.EnergyMaterial;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Primitive;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Trail;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Scenes for {@code scripts/material_preview.cjs} (0.16.4): real {@link PrimitiveMesher} geometry and real
 * {@link EmissionRows} packing of primitives with emissions and materials, printed as JSON (vertices in the trail
 * vertex layout, rows as the RGBA32F data texture). The camera sits at the origin looking down -z; the JavaScript side
 * draws each scene with the engine's own {@code trail.vsh/fsh}. Also prints GLSL-comparison probes of
 * {@link EnergyMaterialMath}. Usage: {@code java ... MaterialPreviewData [seconds] [profile]}.
 */
public final class MaterialPreviewData {
    private MaterialPreviewData() {}

    static final int CYAN = 0xff40d0ff, VIOLET = 0xff8040ff, GOLD = 0xffffb040, MAGENTA = 0xffff40c0, GREEN = 0xff40ff90;

    record Item(Primitive primitive, double x, double y, double z, double bx, double by, double bz) {
        Item(Primitive p, double x, double y, double z) { this(p, x, y, z, 0, 0, 0); }
    }

    record Scene(String name, String title, List<Item> items) {}

    static List<Scene> scenes() {
        List<Scene> out = new ArrayList<>();
        Point c = Point.center(0, 0, 0);
        // 1. Plasma star core: heat + plasma material + rim.
        var plasma = EnergyMaterial.plasma().hot(0xffffffff, 1.5f).build();
        out.add(new Scene("plasma", "Plasma core (billboard, PLASMA + NOISE, heat, rim)", List.of(
            new Item(Primitive.billboard(c, 2.2f).color(0xff2080ff)
                .emission(Emission.plasma(0xff2070ff).heat(.8f).rim(0xff80c0ff, 1.2f, .25f).material(plasma).build()).build(),
                0, 0, -9))));
        // 2. Stellar corona: disc + corona ring + rays.
        out.add(new Scene("corona", "Stellar corona (disc with RAYS + RINGS halo, heat)", List.of(
            new Item(Primitive.disc(c, 1.6f).color(GOLD)
                .emission(Emission.builder().core(0xffffffff, 3).coreWidth(.55f).heat(.9f).halo(GOLD, 0xffff4010, 1.6f, 1.6f)
                    .body(1.2f).material(EnergyMaterial.corona().build()).build()).build(), 0, 0, -9))));
        // 3. Electric column.
        out.add(new Scene("electric", "Electric column (FILAMENTS on core and halo, flicker)", List.of(
            new Item(Primitive.column(c, Point.center(0, 1, 0), .7f).taper(.6f, 1).color(0xff6060ff)
                .emission(Emission.neon(0xff8080ff).core(0xffc0d0ff, 3).heat(.6f).body(.2f).material(EnergyMaterial.electric().build()).build()).build(),
                0, -3, -9, 0, 3, -9))));
        // 4. Runic ground ring.
        out.add(new Scene("runic", "Runic ring lying flat (RUNES polar, rim)", List.of(
            new Item(Primitive.ring(c, 2.6f, 1.3f).color(0xff30ffa0).spin(10)
                .emission(Emission.builder().body(.35f).halo(0xff30ffa0, 0xff006040, .6f, .5f).coreWidth(0)
                    .rim(0xffa0ffd0, 2, .12f).material(EnergyMaterial.runic().build()).build()).build(), 0, -3.2, -6))));
        // 5. Layered flare.
        List<Item> flare = new ArrayList<>();
        for (Primitive p : Primitive.flare(c, .7f, 0xffffa040, 2)) flare.add(new Item(p, 0, 0, -9));
        out.add(new Scene("flare", "Layered flare (Primitive.flare: glow, core, ring, anamorphic streak)", flare));
        // 6. Energy bar with pulses.
        out.add(new Scene("bar", "Energy bar (streak with PULSE bands, along curve)", List.of(
            new Item(Primitive.streak(c, Point.center(1, 0, 0), .9f).color(MAGENTA).segments(16)
                .emission(Emission.neon(MAGENTA).heat(.5f).material(EnergyMaterial.builder()
                    .layer(EnergyMaterial.layer(EnergyMaterial.Pattern.PULSE).scale(7, 1).speed(-2, 0).sharpness(.6f)
                        .target(EnergyMaterial.Target.GLOW).op(EnergyMaterial.Op.ADD).amount(2).build()).build()).build()).build(),
                -5, 0, -9, 5, 0, -9))));
        // 7. Dark disc with a luminous rim (covering body).
        out.add(new Scene("dark", "Dark energy disc: covering body, violet rim, CELLS", List.of(
            new Item(Primitive.disc(c, 2.4f).color(0xff100818).blend(Trail.Blend.ALPHA)
                .emission(Emission.builder().body(0).coreWidth(0).rim(VIOLET, 3, .18f).halo(VIOLET, 0xff200060, .7f, .4f)
                    .material(EnergyMaterial.builder().layer(EnergyMaterial.layer(EnergyMaterial.Pattern.CELLS).scale(5, 3)
                        .evolve(.6f).sharpness(.6f).target(EnergyMaterial.Target.HALO).op(EnergyMaterial.Op.ADD).amount(2)
                        .build()).build()).build()).build(), 0, 0, -9))));
        // 8. Pattern sheet: one FLAT standing plane per pattern.
        List<Item> sheet = new ArrayList<>();
        EnergyMaterial.Pattern[] patterns = {EnergyMaterial.Pattern.NOISE, EnergyMaterial.Pattern.PLASMA,
            EnergyMaterial.Pattern.FILAMENTS, EnergyMaterial.Pattern.STREAKS, EnergyMaterial.Pattern.CELLS,
            EnergyMaterial.Pattern.RAYS, EnergyMaterial.Pattern.RINGS, EnergyMaterial.Pattern.PULSE, EnergyMaterial.Pattern.RUNES};
        int[] colors = {CYAN, VIOLET, 0xff8080ff, GREEN, GOLD, 0xffff8020, MAGENTA, CYAN, 0xff30ffa0};
        for (int i = 0; i < patterns.length; i++) {
            var layer = EnergyMaterial.layer(patterns[i]).scale(3, 1.5f).speed(-.6f, 0).evolve(.8f).sharpness(.45f)
                .space(EnergyMaterial.Space.PLANAR).build();
            sheet.add(new Item(Primitive.plane(c, 2.6f, 1.6f).orientation(0, 0).profile(Primitive.Profile.FLAT).color(colors[i])
                .emission(Emission.builder().core(colors[i], 1.4f).coreWidth(1).body(.15f)
                    .material(EnergyMaterial.builder().layer(layer).build()).build()).build(),
                (i % 3 - 1) * 2.9, (1 - i / 3) * 1.9, -8));
        }
        out.add(new Scene("patterns", "Patterns: NOISE PLASMA FILAMENTS / STREAKS CELLS RAYS / RINGS PULSE RUNES", sheet));
        // 9. LOW vs ULTRA of the plasma core (silhouette, colors and timing kept).
        out.add(new Scene("quality", "Quality: plasma core and corona (same scene, the profile given on the command line)", List.of(
            new Item(Primitive.billboard(c, 1.8f).color(0xff2080ff)
                .emission(Emission.plasma(0xff2070ff).heat(.8f).material(plasma).build()).build(), -2.6, 0, -9),
            new Item(Primitive.disc(c, 1.3f).color(GOLD)
                .emission(Emission.builder().core(0xffffffff, 3).coreWidth(.55f).heat(.9f).halo(GOLD, 0xffff4010, 1.6f, 1.6f)
                    .body(1.2f).material(EnergyMaterial.corona().build()).build()).build(), 2.6, 0, -9))));
        return out;
    }

    public static void main(String[] args) {
        double seconds = args.length > 0 ? Double.parseDouble(args[0]) : 1.5;
        String profile = args.length > 1 ? args[1] : "HIGH";
        Timeline timeline = Timeline.builder(200).build();
        Timeline.Sampler sampler = timeline.at(seconds * 20);
        StringBuilder json = new StringBuilder("{\"seconds\":").append(seconds).append(",\"profile\":\"").append(profile)
            .append("\",\"scenes\":[");
        boolean firstScene = true;
        for (Scene scene : scenes()) {
            EmissionRows rows = new EmissionRows(64);
            rows.begin();
            List<float[]> verts = new ArrayList<>();
            PrimitiveMesher mesher = new PrimitiveMesher();
            for (Item it : scene.items()) {
                Primitive p = it.primitive();
                Primitive.State st = p.sample(sampler);
                var f = new PrimitiveMesher.Frame();
                f.ax = it.x(); f.ay = it.y(); f.az = it.z(); f.bx = it.bx(); f.by = it.by(); f.bz = it.bz();
                Emission em = p.emission() != null ? p.emission() : Emission.none();
                Emission.State es = em.sample(sampler);
                float spread = p.profile() == Primitive.Profile.FLAT ? 0 : Math.min(es.haloSpread(),
                    dev.calamidade_awakening.api.EmissionMath.maxSpread(profile));
                int row = rows.reserve();
                int[] count = {0};
                mesher.mesh(p, st, f, spread, profile, 1000, new TrailMesher.Sink() {
                    @Override public void vertex(float x, float y, float z, float u, float v, int argb, float across, float softness, float glow) {
                        vertex(x, y, z, u, v, argb, across, softness, glow, 0);
                    }
                    @Override public void vertex(float x, float y, float z, float u, float v, int argb, float across, float softness,
                                                 float glow, float age) {
                        verts.add(new float[] {x, y, z, u, v, ((argb >>> 16) & 255) / 255f, ((argb >>> 8) & 255) / 255f,
                            (argb & 255) / 255f, (argb >>> 24) / 255f, across, softness, glow, row, Math.round(Math.clamp(age, 0f, 1f) * 32767)});
                        count[0]++;
                    }
                });
                rows.writePrimitive(p, st, em, es, spread, 0, 0, 1, new EmissionRows.Context(mesher.mode, mesher.inner,
                    mesher.band, 0, mesher.arc, st.uOffset(), seconds, .37f, profile, sampler));
            }
            if (!firstScene) json.append(',');
            firstScene = false;
            json.append("{\"name\":\"").append(scene.name()).append("\",\"title\":\"").append(scene.title())
                .append("\",\"rowCount\":").append(rows.count()).append(",\"rows\":[");
            float[] data = rows.data();
            for (int i = 0; i < rows.count() * EmissionRows.TEXELS * 4; i++) {
                if (i > 0) json.append(',');
                json.append(fmt(data[i]));
            }
            json.append("],\"verts\":[");
            for (int i = 0; i < verts.size(); i++) {
                if (i > 0) json.append(',');
                float[] v = verts.get(i);
                for (int j = 0; j < v.length; j++) json.append(j == 0 ? "" : ",").append(fmt(v[j]));
            }
            json.append("]}");
        }
        json.append("],\"probes\":[");
        // GLSL comparison probes: pattern values at fixed coordinates (pattern, x, y, z, sharpness, period, octaves, value).
        boolean first = true;
        for (int pattern = 0; pattern < 9; pattern++) {
            for (int k = 0; k < 6; k++) {
                float x = -3.7f + k * 1.37f + pattern * .11f, y = .43f + k * .71f, z = .9f + k * .5f, s = (k % 3) * .4f;
                int period = k % 2 == 0 ? 0 : 7;
                int oct = 1 + k % 4;
                float v = EnergyMaterialMath.pattern(pattern, x, y, z, s, period, oct);
                if (!first) json.append(',');
                first = false;
                json.append('[').append(pattern).append(',').append(fmt(x)).append(',').append(fmt(y)).append(',').append(fmt(z))
                    .append(',').append(fmt(s)).append(',').append(period).append(',').append(oct).append(',').append(fmt(v)).append(']');
            }
        }
        json.append("]}");
        System.out.println(json);
    }

    private static String fmt(float v) {
        if (!Float.isFinite(v)) return "0";
        return String.format(Locale.ROOT, "%.7g", v);
    }
}
