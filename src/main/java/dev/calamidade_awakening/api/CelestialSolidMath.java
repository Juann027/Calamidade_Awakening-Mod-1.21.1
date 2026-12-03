package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Emission;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure core of the analytical celestial bodies (0.16.9, {@link Celestial.Solid}): the light direction and phase, the
 * body orientation, the level of detail by apparent size, the per-frame admission (bodies and detailed coverage by
 * priority), the data row read by {@code calamidade_solid.glsl} and a Java mirror of its silhouette intersection. No
 * Minecraft types. Not public API.
 *
 * <p><b>Billboard frame.</b> The shader works in the plane of the body's quad: x to the picture's right, y to its top,
 * z toward the viewer ({@code x × y = z}); {@code q} is the position on the quad in body radii. The light and the
 * body's axes are given in that frame.
 */
public final class CelestialSolidMath {
    private CelestialSolidMath() {}

    /** Texels (RGBA32F) of one body in a data row. */
    public static final int TEXELS = 20;
    /** Floats of one body in a data row. */
    public static final int FLOATS = TEXELS * 4;
    /** Apparent diameters (pixels) where the level of detail rises: far (0), basic (1), detailed (2), full (3). */
    public static final double[] LEVEL_PIXELS = {10, 48, 160};
    /** Highest level of detail. */
    public static final int MAX_LEVEL = 3;

    /**
     * Budget of one profile: bodies allowed above level 0, highest level, noise octaves, and the screen fraction that
     * detailed bodies (level ≥ 2) may cover together.
     */
    public record Caps(int bodies, int maxLevel, int octaves, float detailCoverage) {}

    /** Caps per profile (LOW keeps silhouettes, motion and directional light; HIGH and ULTRA add detail). */
    public static Caps caps(FrameLimits limits) {
        if (limits.test()) return new Caps(32, 3, 4, 1f);
        return caps(limits.name());
    }

    /** Caps by profile name (LOW, BALANCED, HIGH, ULTRA). */
    public static Caps caps(String profile) {
        return switch (profile) {
            case "LOW" -> new Caps(6, 1, 1, 0f);
            case "BALANCED" -> new Caps(12, 2, 2, .25f);
            case "ULTRA" -> new Caps(32, 3, 4, 1f);
            default -> new Caps(24, 3, 3, .5f);
        };
    }

    /** Level of detail wanted by an apparent diameter in pixels (before the profile and the budget). */
    public static int sizeLevel(double pixels) {
        int level = 0;
        while (level < LEVEL_PIXELS.length && pixels >= LEVEL_PIXELS[level]) level++;
        return level;
    }

    /** Noise octaves evaluated at a level (0 at level 0; at most the profile's). */
    public static int octaves(int level, Caps caps) {
        return level <= 0 ? 0 : Math.min(caps.octaves(), level + 1);
    }

    /** One body competing for the frame's budget; {@link #level} and {@link #demoted} are written by {@link #admit}. */
    public static final class Candidate {
        public final int priority;
        public final double pixels, coverage;
        public final int index;
        public int level;
        public boolean demoted;

        /**
         * @param index    caller's index (row)
         * @param priority {@link Celestial.Solid#priority()}
         * @param pixels   apparent diameter, pixels
         * @param coverage fraction of the screen the body covers (0..1)
         */
        public Candidate(int index, int priority, double pixels, double coverage) {
            this.index = index; this.priority = priority; this.pixels = pixels; this.coverage = Math.clamp(coverage, 0, 1);
        }
    }

    /**
     * Admission (priority first, then the larger): each body gets the level its size asks for, capped by the profile;
     * past {@link Caps#bodies()} bodies the rest fall to level 0 (silhouette, light, average color); a detailed body
     * (level ≥ 2) that would push the detailed coverage past {@link Caps#detailCoverage()} falls to level 1. Returns the
     * number of demoted bodies. Deterministic: ties keep the caller's order.
     */
    public static int admit(List<Candidate> bodies, Caps caps) {
        List<Candidate> order = new ArrayList<>(bodies);
        order.sort(Comparator.<Candidate>comparingInt(c -> -c.priority).thenComparingDouble(c -> -c.pixels));
        double detail = 0;
        int demoted = 0, admitted = 0;
        for (Candidate c : order) {
            int want = Math.min(caps.maxLevel(), sizeLevel(c.pixels));
            int level = want;
            if (want > 0 && admitted >= caps.bodies()) level = 0;
            else if (want > 0) admitted++;
            if (level >= 2) {
                if (detail + c.coverage > caps.detailCoverage() + 1e-9) level = 1;
                else detail += c.coverage;
            }
            c.level = level;
            c.demoted = level < want;
            if (c.demoted) demoted++;
        }
        return demoted;
    }

    /** Relative cost of a body's pixel at a level (F7 "cost": coverage × weight, in full-screen equivalents). */
    public static float weight(int level) {
        return switch (level) {
            case 0 -> .15f;
            case 1 -> .45f;
            case 2 -> 1f;
            default -> 1.6f;
        };
    }

    /** Material complexity of a body at a level: the features its shader evaluates (F7). */
    public static int complexity(Celestial.Solid s, int level) {
        int n = 1;
        if (level >= 1 && s.surface() != Celestial.Solid.Surface.TEXTURE) n++;
        if (level >= 1 && s.atmosphere() && s.rim() > 0) n++;
        if (level >= 1 && s.glow() != Celestial.Solid.Glow.NONE) n++;
        if (level >= 1 && s.rings()) n++;
        if (level >= 2 && s.clouds() > 0) n++;
        if (level >= 2 && s.atmosphere() && s.halo() > 0) n++;
        if (level >= 2 && s.rings()) n++;
        if (level >= 3 && s.flares() > 0) n++;
        return n;
    }

    // ------------------------------------------------------------------------------------------------ light

    /**
     * World direction of the light reaching the body at world direction {@code body}: toward {@code source} (a world
     * direction; null = the fixed direction of the state) moved by the proximity ({@code normalize(s − proximity · c)}),
     * so a far source gives the moon's phases and a near one lights the body from the source's side of the sky.
     */
    public static double[] light(Celestial.Solid s, Celestial.Solid.State st, double[] body, double[] source) {
        double[] src = source != null ? source : SkyObjectsMath.direction(st.lightAzimuth(), st.lightElevation());
        double p = s.proximity();
        double[] l = {src[0] - p * body[0], src[1] - p * body[1], src[2] - p * body[2]};
        double len = Math.sqrt(l[0] * l[0] + l[1] * l[1] + l[2] * l[2]);
        if (len < 1e-6) return src.clone();
        return new double[] {l[0] / len, l[1] / len, l[2] / len};
    }

    /**
     * A world light in the billboard frame of a body at world direction {@code body}, whose quad has world
     * {@code right} and {@code up} vectors: (L·right, L·up, −L·body).
     */
    public static float[] billboard(double[] light, double[] right, double[] up, double[] body) {
        return new float[] {(float) dot(light, right), (float) dot(light, up), (float) -dot(light, body)};
    }

    /**
     * Billboard light of the vanilla lunar calendar: phase 0 full (light from the viewer), 4 new (from behind), waning
     * phases lit on the left and waxing ones on the right.
     */
    public static float[] moonPhase(int phase) {
        double a = Math.floorMod(phase, 8) * Math.PI / 4;
        return new float[] {(float) -Math.sin(a), 0, (float) Math.cos(a)};
    }

    /** Fraction of the visible disc that is lit, from a billboard light ({@code (1 + L.z) / 2}). */
    public static float illuminated(float[] lightB) {
        return Math.clamp((1 + lightB[2]) / 2, 0f, 1f);
    }

    /** Phase angle (degrees, 0 full .. 180 new) of a billboard light. */
    public static double phaseAngle(float[] lightB) {
        return Math.toDegrees(Math.acos(Math.clamp(lightB[2], -1f, 1f)));
    }

    // ------------------------------------------------------------------------------------------------ orientation

    /**
     * Billboard-to-body rotation, row-major (rows: the body's x, y and z axes in the billboard frame): the axis (y)
     * tipped toward the viewer by {@code tilt}, turned by {@code rotation + spin × seconds} about it.
     */
    public static float[] orientation(Celestial.Solid s, double seconds) {
        double tau = Math.toRadians(s.tilt());
        double sigma = Math.toRadians(s.rotation() + (s.spin() * seconds) % 360.0);
        double ct = Math.cos(tau), st = Math.sin(tau), cs = Math.cos(sigma), ss = Math.sin(sigma);
        // X = (1, 0, 0), Y = (0, cos τ, sin τ), Z = X × Y = (0, −sin τ, cos τ); spun about Y.
        double[] x = {cs, ss * -st, ss * ct};
        double[] y = {0, ct, st};
        double[] z = {-ss, cs * -st, cs * ct};
        return new float[] {(float) x[0], (float) x[1], (float) x[2], (float) y[0], (float) y[1], (float) y[2],
            (float) z[0], (float) z[1], (float) z[2]};
    }

    /**
     * 0.17.1: billboard-to-body rotation of a body with world axes: {@code axes} (row-major 3 × 3, the body's frame in the
     * world: a cinematic object's rotation), or the body's {@link Celestial.Solid#pole pole}, or null axes and no pole
     * for the viewer-relative {@link #orientation(Celestial.Solid, double)}. The body turns by {@code rotation + spin ×
     * seconds} about its own y axis; {@code right}, {@code up} and {@code body} are the quad's world right, up and the
     * world direction from the camera to the body (the billboard's z points back at the viewer).
     */
    public static float[] orientation(Celestial.Solid s, double seconds, double[] axes, double[] right, double[] up, double[] body) {
        if (axes == null && !s.hasPole()) return orientation(s, seconds);
        double[] a = axes != null ? axes : poleAxes(s.poleAzimuth(), s.poleElevation());
        double sigma = Math.toRadians(s.rotation() + (s.spin() * seconds) % 360.0);
        double cs = Math.cos(sigma), ss = Math.sin(sigma);
        double[][] local = {{cs, 0, ss}, {0, 1, 0}, {-ss, 0, cs}};
        double[] back = {-body[0], -body[1], -body[2]};
        float[] out = new float[9];
        for (int i = 0; i < 3; i++) {
            double[] l = local[i];
            double wx = a[0] * l[0] + a[1] * l[1] + a[2] * l[2];
            double wy = a[3] * l[0] + a[4] * l[1] + a[5] * l[2];
            double wz = a[6] * l[0] + a[7] * l[1] + a[8] * l[2];
            out[i * 3] = (float) (wx * right[0] + wy * right[1] + wz * right[2]);
            out[i * 3 + 1] = (float) (wx * up[0] + wy * up[1] + wz * up[2]);
            out[i * 3 + 2] = (float) (wx * back[0] + wy * back[1] + wz * back[2]);
        }
        return out;
    }

    /** 0.17.1: a world frame (row-major 3 × 3, columns x, y, z) whose y axis points to sky direction (az, el). */
    public static double[] poleAxes(double azimuth, double elevation) {
        double[] y = SkyObjectsMath.direction(azimuth, elevation);
        double[] x = {y[2], 0, -y[0]};   // y × world up, horizontal
        double len = Math.sqrt(x[0] * x[0] + x[2] * x[2]);
        if (len < 1e-6) { x[0] = 1; x[2] = 0; } else { x[0] /= len; x[2] /= len; }
        double[] z = {x[1] * y[2] - x[2] * y[1], x[2] * y[0] - x[0] * y[2], x[0] * y[1] - x[1] * y[0]};
        return new double[] {x[0], y[0], z[0], x[1], y[1], z[1], x[2], y[2], z[2]};
    }

    /** Angle of the cloud layer relative to the surface at {@code seconds}, radians. */
    public static float cloudAngle(Celestial.Solid s, double seconds) {
        return (float) Math.toRadians((s.cloudSpeed() * seconds) % 360.0);
    }

    /** Size and brightness factor of the pulsation at {@code seconds} (1 without one). */
    public static float pulse(Celestial.Solid s, double seconds) {
        if (s.pulse() <= 0) return 1;
        return (float) (1 + s.pulse() * Math.sin(2 * Math.PI * seconds / s.pulsePeriod()));
    }

    // ------------------------------------------------------------------------------------------------ silhouette

    /**
     * Mirror of {@code casHit} in {@code calamidade_solid.glsl}: intersects the view ray through billboard point
     * ({@code qx}, {@code qy}) with the body. Returns {edge, t, nx, ny, nz}: the edge function (&gt; 0 inside, used for
     * one-pixel antialiasing), the distance from the front plane ({@code z = 3}) and the billboard normal; edge ≤ 0 is a
     * miss (t and normal NaN).
     */
    public static double[] hit(Celestial.Solid.Shape shape, float polar, float[] m, double qx, double qy) {
        double[] o = {m[0] * qx + m[1] * qy + m[2] * 3, m[3] * qx + m[4] * qy + m[5] * 3, m[6] * qx + m[7] * qy + m[8] * 3};
        double[] d = {-m[2], -m[5], -m[8]};
        double edge, t;
        double[] n;
        if (shape == Celestial.Solid.Shape.CUBE) {
            double h = Celestial.Solid.CUBE_HALF, tn = -1e30, tf = 1e30;
            int axis = 0;
            for (int i = 0; i < 3; i++) {
                double di = Math.abs(d[i]) < 1e-6 ? 1e-6 : d[i];
                double t0 = (-h - o[i]) / di, t1 = (h - o[i]) / di;
                double lo = Math.min(t0, t1), hi = Math.max(t0, t1);
                if (lo > tn) { tn = lo; axis = i; }
                tf = Math.min(tf, hi);
            }
            edge = tf - tn;
            t = tn;
            double[] p = {o[0] + d[0] * t, o[1] + d[1] * t, o[2] + d[2] * t};
            n = new double[3];
            n[axis] = Math.signum(p[axis]);
        } else {
            double sy = shape == Celestial.Solid.Shape.ELLIPSOID ? 1 / polar : 1;
            double[] os = {o[0], o[1] * sy, o[2]}, ds = {d[0], d[1] * sy, d[2]};
            double a = dot(ds, ds), b = dot(os, ds), c = dot(os, os) - 1;
            double disc = b * b - a * c;
            edge = disc / a;
            if (disc <= 0) return new double[] {edge, Double.NaN, Double.NaN, Double.NaN, Double.NaN};
            t = (-b - Math.sqrt(disc)) / a;
            double[] p = {o[0] + d[0] * t, o[1] + d[1] * t, o[2] + d[2] * t};
            n = SkyObjectsMath.normalize(new double[] {p[0], p[1] * sy * sy, p[2]});
        }
        if (edge <= 0) return new double[] {edge, Double.NaN, Double.NaN, Double.NaN, Double.NaN};
        // Body normal to billboard: n_b = Mᵀ n.
        double[] nb = {m[0] * n[0] + m[3] * n[1] + m[6] * n[2], m[1] * n[0] + m[4] * n[1] + m[7] * n[2],
            m[2] * n[0] + m[5] * n[1] + m[8] * n[2]};
        return new double[] {edge, t, nb[0], nb[1], nb[2]};
    }

    /**
     * Lit amount of a surface point with billboard normal {@code n} (mirror of the shader's terminator, without toon,
     * limb or ambient): 1 on the day side, 0 on the night side, a smooth band of the given softness across.
     */
    public static double lit(double[] n, float[] lightB, float softness) {
        double ndl = n[0] * lightB[0] + n[1] * lightB[1] + n[2] * lightB[2];
        double w = .015 + softness * .45;
        double x = Math.clamp((ndl + w) / (2 * w), 0, 1);
        return x * x * (3 - 2 * x);
    }

    // ------------------------------------------------------------------------------------------------ data row

    /**
     * Writes one body into {@code out} at {@code at} ({@link #FLOATS} floats; layout in {@code calamidade_solid.glsl}).
     *
     * @param lightB   billboard light (unit; ignored when self-luminous)
     * @param m        {@link #orientation} rows
     * @param level    level of detail 0..3
     * @param octaves  noise octaves
     * @param seconds  animation clock (0 with "motion effects" off)
     * @param gain     light gain (pulsation, host brightness is applied by the host)
     * @param textured true when the host texture is the surface map
     */
    public static void pack(float[] out, int at, Celestial.Solid s, Celestial.Solid.State st, float[] lightB, float[] m,
                            int level, int octaves, double seconds, float gain, boolean textured) {
        float[] lin = new float[3];
        int k = at;
        out[k] = s.shape().ordinal() + 1; out[k + 1] = s.pixels(); out[k + 2] = level; out[k + 3] = octaves;
        out[k + 4] = lightB[0]; out[k + 5] = lightB[1]; out[k + 6] = lightB[2]; out[k + 7] = s.selfLit() ? 1 : 0;
        out[k + 8] = st.terminator(); out[k + 9] = st.ambient(); out[k + 10] = s.limb(); out[k + 11] = s.toon();
        out[k + 12] = m[0]; out[k + 13] = m[1]; out[k + 14] = m[2]; out[k + 15] = s.flattening();
        out[k + 16] = m[3]; out[k + 17] = m[4]; out[k + 18] = m[5]; out[k + 19] = (float) (seconds % 3600.0);
        out[k + 20] = m[6]; out[k + 21] = m[7]; out[k + 22] = m[8]; out[k + 23] = s.surface().ordinal();
        int[] c = s.colors();
        float[] extra = {s.scale(), Math.floorMod(s.seed(), 997), s.bands(), st.activity()};
        for (int i = 0; i < 4; i++) {
            Emission.linear(c[i], lin);
            out[k + 24 + i * 4] = lin[0]; out[k + 25 + i * 4] = lin[1]; out[k + 26 + i * 4] = lin[2]; out[k + 27 + i * 4] = extra[i];
        }
        Emission.linear(s.cloudColor(), lin);
        out[k + 40] = lin[0]; out[k + 41] = lin[1]; out[k + 42] = lin[2]; out[k + 43] = st.clouds();
        Emission.linear(s.glowColor(), lin);
        float g = st.glow();
        out[k + 44] = lin[0] * g; out[k + 45] = lin[1] * g; out[k + 46] = lin[2] * g; out[k + 47] = s.glow().ordinal();
        float a = st.atmosphere();
        Emission.linear(s.atmosphereDay(), lin);
        out[k + 48] = lin[0] * a; out[k + 49] = lin[1] * a; out[k + 50] = lin[2] * a; out[k + 51] = s.rim();
        Emission.linear(s.atmosphereTwilight(), lin);
        out[k + 52] = lin[0] * a; out[k + 53] = lin[1] * a; out[k + 54] = lin[2] * a; out[k + 55] = s.halo();
        out[k + 56] = s.ringInner(); out[k + 57] = s.ringOuter(); out[k + 58] = s.ringOpacity(); out[k + 59] = cloudAngle(s, seconds);
        Emission.linear(s.ringColorA(), lin);
        out[k + 60] = lin[0]; out[k + 61] = lin[1]; out[k + 62] = lin[2]; out[k + 63] = s.flares();
        Emission.linear(s.ringColorB(), lin);
        out[k + 64] = lin[0]; out[k + 65] = lin[1]; out[k + 66] = lin[2]; out[k + 67] = textured ? 1 : 0;
        Emission.linear(s.ambientColor(), lin);
        out[k + 68] = lin[0]; out[k + 69] = lin[1]; out[k + 70] = lin[2]; out[k + 71] = s.storms();
        Emission.linear(s.lightColor(), lin);
        float li = st.light() * gain;
        out[k + 72] = lin[0] * li; out[k + 73] = lin[1] * li; out[k + 74] = lin[2] * li; out[k + 75] = s.terminatorTint();
        Emission.linear(s.terminatorColor(), lin);
        out[k + 76] = lin[0]; out[k + 77] = lin[1]; out[k + 78] = lin[2]; out[k + 79] = s.sea();
    }

    /** Marks a row's body slot as "no solid" (the shader then draws the host as before). */
    public static void clear(float[] out, int at) { out[at] = 0; }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
}
