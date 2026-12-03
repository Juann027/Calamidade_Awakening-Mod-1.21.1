package dev.calamidade_awakening;

import dev.calamidade_awakening.api.CelestialSolidMath;
import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Celestial.Solid;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Scenes for {@code scripts/solid_preview.cjs} (0.16.9): analytic bodies packed by the real
 * {@link CelestialSolidMath#pack}, printed as JSON rows of the solid data texture, plus silhouette probes of
 * {@link CelestialSolidMath#hit} for the GLSL comparison. Usage: {@code java ... SolidPreviewData [seconds] [level]}.
 */
public final class SolidPreviewData {
    private SolidPreviewData() {}

    record Scene(String name, Solid solid, float[] light, float range) {}

    static float[] light(double azDeg, double elDeg) {
        double a = Math.toRadians(azDeg), e = Math.toRadians(elDeg);
        return new float[] {(float) (Math.sin(a) * Math.cos(e)), (float) Math.sin(e), (float) (Math.cos(a) * Math.cos(e))};
    }

    static List<Scene> scenes() {
        List<Scene> out = new ArrayList<>();
        Solid moon = Solid.sphere().surface(Solid.Surface.ROCK).colors(0xffb8b4ac, 0xff6e6a64, 0xff8a857c).scale(4)
            .terminator(.12f).build();
        for (int p = 0; p < 8; p++) out.add(new Scene("phase " + p, moon, CelestialSolidMath.moonPhase(p), 1.15f));
        out.add(new Scene("pixel moon", Solid.sphere().pixels(24).surface(Solid.Surface.ROCK).toon(3)
            .colors(0xffd8d0c0, 0xff7a7060, 0xffa89c88).build(), light(70, 20), 1.15f));
        out.add(new Scene("planet", Solid.sphere().tilt(18).surface(Solid.Surface.TERRAIN)
            .colors(0xff1a3a7a, 0xff3f7a3a, 0xffb8a070, 0xfff0f0f0).sea(.55f).seed(7)
            .clouds(0xffffffff, .45f, 4).glow(Solid.Glow.CITIES, 0xffffc070, 1.2f)
            .atmosphere(0xff6aa8ff, 0xffff8040, 1, .35f, .35f).build(), light(110, 10), 1.5f));
        out.add(new Scene("gas giant", Solid.ellipsoid(.9f).tilt(22).surface(Solid.Surface.BANDS)
            .colors(0xffe0c090, 0xffa06838, 0xfff0e0c0, 0xff804020).bands(9).storms(.7f)
            .rings(1.35f, 2.3f, 0xffd8c8a0, 0xff806850, .85f).build(), light(60, 15), 2.45f));
        out.add(new Scene("star", Solid.sphere().selfLit().surface(Solid.Surface.STAR)
            .colors(0xffffe0a0, 0xffff8020, 0xffffffff).activity(.6f).flares(1).limb(.7f).build(), light(0, 0), 1.6f));
        out.add(new Scene("cube", Solid.cube().tilt(25).rotation(30).surface(Solid.Surface.ROCK)
            .colors(0xff8c6c50, 0xff4c3a2c).build(), light(50, 40), 1.3f));
        out.add(new Scene("pixel cube", Solid.cube().tilt(25).rotation(30).pixels(16).surface(Solid.Surface.TERRAIN)
            .colors(0xff3060c0, 0xff50a040, 0xff907050, 0xffffffff).build(), light(50, 40), 1.3f));
        out.add(new Scene("lava world", Solid.sphere().surface(Solid.Surface.ROCK).colors(0xff2a2420, 0xff141010)
            .glow(Solid.Glow.LAVA, 0xffff6010, 2).build(), light(150, 0), 1.15f));
        out.add(new Scene("eclipse", Solid.sphere().colors(0xff101010).atmosphere(0xff80b0ff, 0xffff6020, 1.2f, .3f, .3f)
            .build(), new float[] {0, 0, -1}, 1.45f));
        out.add(new Scene("toon", Solid.sphere().toon(3).terminatorTint(0xffc04080, .8f).colors(0xff60c0e0).build(),
            light(80, 30), 1.15f));
        return out;
    }

    public static void main(String[] args) {
        double seconds = args.length > 0 ? Double.parseDouble(args[0]) : 3;
        int level = args.length > 1 ? Integer.parseInt(args[1]) : 3;
        StringBuilder sb = new StringBuilder("{\"scenes\":[");
        List<Scene> list = scenes();
        for (int i = 0; i < list.size(); i++) {
            Scene s = list.get(i);
            float[] row = new float[CelestialSolidMath.FLOATS];
            CelestialSolidMath.pack(row, 0, s.solid(), s.solid().sample(null), s.light(),
                CelestialSolidMath.orientation(s.solid(), seconds), level,
                CelestialSolidMath.octaves(level, CelestialSolidMath.caps("ULTRA")), seconds, 1, false);
            sb.append(i == 0 ? "" : ",").append("{\"name\":\"").append(s.name()).append("\",\"range\":").append(s.range())
                .append(",\"row\":").append(floats(row)).append('}');
        }
        sb.append("],\"probes\":[");
        // Silhouette probes: shape, polar, orientation, q -> Java edge sign and normal z.
        Solid[] shapes = {Solid.sphere().tilt(30).build(), Solid.ellipsoid(.6f).tilt(20).rotation(15).build(),
            Solid.cube().tilt(25).rotation(30).build()};
        boolean first = true;
        for (Solid sh : shapes) {
            float[] m = CelestialSolidMath.orientation(sh, 0);
            for (double qx = -1.1; qx <= 1.1; qx += .37) for (double qy = -1.1; qy <= 1.1; qy += .41) {
                double[] h = CelestialSolidMath.hit(sh.shape(), sh.flattening(), m, qx, qy);
                sb.append(first ? "" : ",").append(String.format(Locale.ROOT,
                    "{\"shape\":%d,\"polar\":%s,\"m\":%s,\"q\":[%.4f,%.4f],\"edge\":%.6f,\"nz\":%.6f}",
                    sh.shape().ordinal(), sh.flattening(), floats(m), qx, qy, h[0], Double.isNaN(h[4]) ? 0 : h[4]));
                first = false;
            }
        }
        System.out.println(sb.append("]}"));
    }

    static String floats(float[] v) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < v.length; i++) sb.append(i == 0 ? "" : ",").append(String.format(Locale.ROOT, "%.6g", v[i]));
        return sb.append(']').toString();
    }
}
