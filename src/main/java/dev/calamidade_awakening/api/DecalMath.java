package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.Decal;
import java.util.Comparator;
import java.util.List;

/**
 * Pure rules of the surface decals (0.16.7): profile caps, the decal frame (axes from the instance frame, yaw, pitch,
 * roll and the SPAN points), the life envelope (fade in, lifetime, persistence after the instance, fade out, cooling),
 * admission (HERO and priority first, then the nearest) and the projection weight that the GLSL of the terrain surface
 * pass mirrors ({@code caDecalCoverage} in {@code calamidade_decal.glsl}: change one, change the other and run
 * {@code testDecals}). No Minecraft types. Not public API.
 */
public final class DecalMath {
    private DecalMath() {}

    /** Texels per decal row in the data texture (0.16.7 receiver fix: 18, the last two carry the receiver mask). */
    public static final int TEXELS = 18;
    /** Absolute most decals drawn per frame (data rows). */
    public static final int MAX_PER_FRAME = 64;

    /** Decals drawn per frame by profile (LOW 16, BALANCED 32, HIGH 48, ULTRA 64; any other name: the maximum). */
    public static int cap(String profile) {
        return switch (profile) {
            case "LOW" -> 16;
            case "BALANCED" -> 32;
            case "HIGH" -> 48;
            default -> MAX_PER_FRAME;
        };
    }

    /** Overlapping decals one pixel composes at most (LOW 3, BALANCED 4, HIGH 6, ULTRA 8). */
    public static int overlap(String profile) {
        return switch (profile) {
            case "LOW" -> 3;
            case "BALANCED" -> 4;
            case "HIGH" -> 6;
            default -> 8;
        };
    }

    /** Noise octaves of the procedural patterns (LOW 2, BALANCED 3, HIGH and up 4): silhouettes stay, detail drops. */
    public static int octaves(String profile) {
        return switch (profile) {
            case "LOW" -> 2;
            case "BALANCED" -> 3;
            default -> 4;
        };
    }

    // ------------------------------------------------------------------------------------------------ frame

    /**
     * Decal axes from the instance frame (left {@code l}, up {@code u}, forward {@code f}, unit vectors): the normal
     * {@code n} (yaw turns forward toward left around up, pitch lifts it toward up: 90 = ground, 0 = wall, -90 =
     * ceiling), the length axis {@code t} (image up: forward on the ground) and the width axis {@code w = t × n} (image
     * right), then turned by {@code rotation} degrees around the normal. Outputs are written into n, t, w.
     */
    public static void axes(double[] l, double[] u, double[] f, float yaw, float pitch, float rotation,
                            double[] n, double[] t, double[] w) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        double cy = Math.cos(y), sy = Math.sin(y), cp = Math.cos(p), sp = Math.sin(p);
        double[] fw = new double[3];
        for (int i = 0; i < 3; i++) fw[i] = f[i] * cy + l[i] * sy;
        for (int i = 0; i < 3; i++) {
            n[i] = fw[i] * cp + u[i] * sp;
            t[i] = fw[i] * sp - u[i] * cp;
        }
        cross(t, n, w);
        rotate(n, t, w, rotation);
    }

    /**
     * SPAN frame: the normal from the instance frame (as {@link #axes}), the length axis along {@code b - a} projected
     * on the surface plane. Returns the half-length (blocks), or -1 when the segment is (almost) along the normal; the
     * center goes into {@code center}.
     */
    public static double span(double[] a, double[] b, double[] n, double[] t, double[] w, double[] center) {
        double[] d = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        double along = dot(d, n);
        for (int i = 0; i < 3; i++) {
            t[i] = d[i] - n[i] * along;
            center[i] = (a[i] + b[i]) * .5;
        }
        double len = Math.sqrt(dot(t, t));
        if (len < 1e-3) return -1;
        for (int i = 0; i < 3; i++) t[i] /= len;
        cross(t, n, w);
        return len * .5;
    }

    /** Turns t and w around n by {@code degrees} (w' = cos·w + sin·t, t' = cos·t − sin·w). */
    public static void rotate(double[] n, double[] t, double[] w, float degrees) {
        if (degrees == 0) return;
        double r = Math.toRadians(degrees), c = Math.cos(r), s = Math.sin(r);
        for (int i = 0; i < 3; i++) {
            double wi = w[i], ti = t[i];
            w[i] = c * wi + s * ti;
            t[i] = c * ti - s * wi;
        }
    }

    /** Radius of the sphere around the decal box (half-width, half-length, half-depth). */
    public static double boundingRadius(double halfWidth, double halfLength, double depth) {
        return Math.sqrt(halfWidth * halfWidth + halfLength * halfLength + depth * depth);
    }

    // ------------------------------------------------------------------------------------------------ projection

    /**
     * Projection weight of a surface point in decal-local coordinates (x along the width axis, y along the length axis,
     * z along the normal, blocks) with the surface normal's cosine to the decal normal {@code facing}. 0 outside the
     * box; the footprint edge fades over {@code softness} of the radius, the depth fades over its last 40 %, and the
     * normal filter fades from {@code filter} to {@code filter + 0.15}. Mirror: {@code caDecalCoverage}.
     */
    public static float coverage(float x, float y, float z, float halfWidth, float halfLength, float depth,
                                 float softness, boolean round, float facing, float filter) {
        float az = Math.abs(z);
        if (az > depth) return 0;
        float u = x / halfWidth, v = y / halfLength;
        float r = round ? (float) Math.sqrt(u * u + v * v) : Math.max(Math.abs(u), Math.abs(v));
        if (r > 1) return 0;
        float edge = 1 - smoothstep(1 - Math.max(softness, 1e-3f), 1, r);
        float deep = 1 - smoothstep(depth * .6f, depth, az);
        float normal = smoothstep(filter, Math.min(1.0001f, filter + .15f), facing);
        return edge * deep * normal;
    }

    /** Distance fade: 1 until {@code near}, 0 from {@code far} (smooth). */
    public static float distanceFade(double distance, float near, float far) {
        return 1 - smoothstep(near, far, (float) distance);
    }

    // ------------------------------------------------------------------------------------------------ life

    /**
     * Age (decal ticks) at which the decal is gone, or {@code +∞} while it has no end yet. {@code endedAt} is the decal
     * age when its instance ended (NaN while it lives): without persistence the decal fades out from there; with it,
     * it lives up to {@code persist} more ticks, never past its lifetime.
     */
    public static double end(int lifetime, int fadeOut, int persist, double endedAt) {
        double end = lifetime > 0 ? lifetime : Double.POSITIVE_INFINITY;
        if (!Double.isNaN(endedAt)) end = Math.min(end, Math.max(0, endedAt) + (persist > 0 ? persist : fadeOut));
        return end;
    }

    /** Same as {@link #end(int, int, int, double)} for a decal. */
    public static double end(Decal d, double endedAt) { return end(d.lifetime(), d.fadeOut(), d.persist(), endedAt); }

    /** True once the decal has played out (never before its start). */
    public static boolean dead(Decal d, double age, double endedAt) { return age >= end(d, endedAt); }

    /**
     * Life envelope 0..1 at decal age {@code age} (ticks since its start): smooth fade in over {@code fadeIn}, smooth
     * fade out over the last {@code fadeOut} ticks before {@link #end}; 0 before the start and after the end.
     */
    public static float envelope(int lifetime, int fadeIn, int fadeOut, int persist, double age, double endedAt) {
        if (age < 0) return 0;
        double end = end(lifetime, fadeOut, persist, endedAt);
        if (age >= end) return 0;
        float in = fadeIn > 0 ? (float) Math.min(1, age / fadeIn) : 1;
        float out = Double.isInfinite(end) || fadeOut <= 0 ? 1 : (float) Math.min(1, (end - age) / fadeOut);
        return smooth(in) * smooth(out);
    }

    /** Same as {@link #envelope(int, int, int, int, double, double)} for a decal. */
    public static float envelope(Decal d, double age, double endedAt) {
        return envelope(d.lifetime(), d.fadeIn(), d.fadeOut(), d.persist(), age, endedAt);
    }

    /** Cooling heat 1 → 0 over {@code cooling} ticks of decal age, eased like the terrain heat (power 1.6); 1 without cooling. */
    public static float heat(int cooling, double age) {
        if (cooling <= 0) return 1;
        return (float) Math.pow(Math.clamp(1 - Math.max(0, age) / cooling, 0, 1), 1.6);
    }

    /**
     * Glow color of a cooling decal in display RGB 0..1 (multiplied by intensity × heat): the hot color while hot,
     * moving toward the cool color as the heat drops (fully there at heat 0.15 and below). Writes {@code out}.
     */
    public static void glow(int hot, int cool, float heat, float intensity, float[] out) {
        float k = smoothstep(.15f, .6f, heat), g = intensity * heat;
        out[0] = mix(red(cool), red(hot), k) * g;
        out[1] = mix(green(cool), green(hot), k) * g;
        out[2] = mix(blue(cool), blue(hot), k) * g;
    }

    // ------------------------------------------------------------------------------------------------ admission

    /** Priority tier of a decal (0 DECORATIVE .. 3 CRITICAL; a HERO effect lifts NORMAL to IMPORTANT). */
    public static int tier(Decal d, boolean hero) { return TrailBudget.priority(d.priority().ordinal(), hero); }

    /** A candidate of the frame: tier, distance to the camera (blocks) and an arbitrary payload. */
    public record Candidate<T>(int tier, double distance, T item) {}

    /** Keeps at most {@code cap} candidates, higher tiers first, then the nearest; returns how many were rejected. */
    public static <T> int admit(List<Candidate<T>> candidates, int cap) {
        if (candidates.size() <= cap) {
            candidates.sort(ORDER);
            return 0;
        }
        candidates.sort(ORDER);
        int rejected = candidates.size() - cap;
        candidates.subList(cap, candidates.size()).clear();
        return rejected;
    }

    private static final Comparator<Candidate<?>> ORDER =
        Comparator.<Candidate<?>>comparingInt(Candidate::tier).reversed().thenComparingDouble(Candidate::distance);

    // ------------------------------------------------------------------------------------------------ helpers

    /** Pattern code for the shader: pattern ordinal (bits 0-3), blend (4-5), round (6), texture (7), pixelated (8), reveal (9-10), material (11). */
    public static int code(Decal d, boolean textured, boolean material) {
        return d.pattern().ordinal() | d.blend().ordinal() << 4 | (d.round() ? 1 : 0) << 6 | (textured ? 1 : 0) << 7
            | (d.pixelated() ? 1 : 0) << 8 | d.reveal().ordinal() << 9 | (material ? 1 : 0) << 11;
    }

    static float smoothstep(float a, float b, float x) {
        if (b <= a) return x < a ? 0 : 1;
        float t = Math.clamp((x - a) / (b - a), 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    static float smooth(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    static float mix(float a, float b, float t) { return a + (b - a) * t; }
    static float red(int argb) { return ((argb >> 16) & 255) / 255f; }
    static float green(int argb) { return ((argb >> 8) & 255) / 255f; }
    static float blue(int argb) { return (argb & 255) / 255f; }

    static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    /** Dot product of two 3-vectors. */
    public static double dot3(double[] a, double[] b) { return dot(a, b); }

    static void cross(double[] a, double[] b, double[] out) {
        double x = a[1] * b[2] - a[2] * b[1], y = a[2] * b[0] - a[0] * b[2], z = a[0] * b[1] - a[1] * b[0];
        out[0] = x; out[1] = y; out[2] = z;
    }
}
