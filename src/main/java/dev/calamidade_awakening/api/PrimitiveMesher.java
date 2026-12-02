package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Primitive;

/**
 * Geometry of world-space {@link Primitive primitives} (0.16.4), pure: camera-relative quads written through the
 * trail lane's {@link TrailMesher.Sink} (the same vertex format, buffer and shader as the trails). Radial profiles
 * carry their position in body radii in the texture coordinates, so the shader measures the emission exactly per pixel
 * (no tessellation needed for discs; rings are an annulus of quads so no pixel is wasted inside them); strip profiles
 * carry the across coordinate like a trail ribbon. Also the per-frame caps, the bounding sphere for culling and the
 * shape context of the emission row.
 */
public final class PrimitiveMesher {
    /** Primitives drawn per frame by profile: LOW 48, BALANCED 128, HIGH 256, ULTRA 384, test profile 512. */
    public static int cap(String profile) {
        return switch (profile) {
            case "LOW" -> 48;
            case "BALANCED" -> 128;
            case "HIGH" -> 256;
            case "ULTRA" -> 384;
            default -> MAX_PER_FRAME;
        };
    }

    /** Absolute most primitives per frame (emission rows reserved for them). */
    public static final int MAX_PER_FRAME = 512;

    /**
     * Resolved placement of one primitive in camera-relative space: first point {@code a}, second point {@code b}
     * (two-point kinds), the instance frame's world axes (left, up, forward) and the camera's right and up vectors.
     */
    public static final class Frame {
        public double ax, ay, az, bx, by, bz;
        public double lx = 1, ly, lz, ux, uy = 1, uz, fx, fy, fz = 1;
        public double rightX = 1, rightY, rightZ, upX, upY = 1, upZ;
    }

    /** Shape context of the row of the last meshed primitive (see {@link EmissionRows.Context}). */
    public int mode;
    /** Ring inner radius and band half-width, fractions of the outer radius. */
    public float inner, band = 1;
    /** Arc drawn, 0..1. */
    public float arc = 1;

    private final double[] p = new double[3], q = new double[3], n = new double[3];

    /** Lengthwise quads of a two-point or plane primitive, or segments of a ring at a profile. */
    public static int ringSegments(float arc, double radius, String profile) {
        int full = radius > 16 ? 64 : radius > 4 ? 48 : 32;
        if ("LOW".equals(profile)) full /= 2;
        return Math.clamp((int) Math.ceil(full * arc), 3, 64);
    }

    /**
     * Quads {@link #mesh} writes for this primitive at this profile without a segment limit (an upper bound: a
     * degenerate streak or column writes none). Used to admit primitives and trails against the lane's shared segment
     * budget by priority before anything is meshed.
     */
    public static int quads(Primitive pr, Primitive.State st, String profile) {
        float arc = Math.clamp(st.reveal(), 0f, 1f);
        return switch (pr.kind()) {
            case STREAK, COLUMN -> pr.segments();
            case RING -> {
                double radius = pr.size() * st.size(), half = Math.min(pr.width() * st.width() * .5, radius);
                yield ringSegments(arc, Math.max(radius + half, 1e-4), profile);
            }
            case DISC -> st.reveal() < .999f && pr.profile() == Primitive.Profile.RADIAL
                ? ringSegments(arc, Math.max(pr.size() * st.size(), 1e-4), profile)
                : pr.profile() == Primitive.Profile.RADIAL ? 1 : pr.segments();
            case BILLBOARD, PLANE -> pr.profile() == Primitive.Profile.RADIAL ? 1 : pr.segments();
        };
    }

    /**
     * Bounding sphere radius of a primitive around its center (radial kinds: the anchor; two-point kinds: the middle of
     * the segment), with the halo {@code spread}.
     */
    public static double boundingRadius(Primitive pr, Primitive.State st, Frame f, float spread) {
        double s = 1 + spread;
        return switch (pr.kind()) {
            case BILLBOARD, DISC, PLANE -> Math.hypot(pr.size(), pr.height()) * st.size() * s + .05;
            case RING -> (pr.size() * st.size() + pr.width() * st.width() * .5 * s) + .05;
            case STREAK, COLUMN -> {
                double len = Math.sqrt(sq(f.bx - f.ax) + sq(f.by - f.ay) + sq(f.bz - f.az)) * st.reveal();
                double w = pr.width() * st.width() * Math.max(pr.taperStart(), pr.taperEnd()) * .5 * s;
                yield len * .5 + w + .05;
            }
        };
    }

    /** Center of the bounding sphere (camera-relative), written into {@code out}. */
    public static void center(Primitive pr, Primitive.State st, Frame f, double[] out) {
        if (pr.twoPoints()) {
            double k = st.reveal() * .5;
            out[0] = f.ax + (f.bx - f.ax) * k; out[1] = f.ay + (f.by - f.ay) * k; out[2] = f.az + (f.bz - f.az) * k;
        } else { out[0] = f.ax; out[1] = f.ay; out[2] = f.az; }
    }

    /**
     * Writes the quads of a primitive and returns how many; sets {@link #mode}, {@link #inner}, {@link #band} and
     * {@link #arc} for its row. {@code spread} is the halo spread actually drawn; {@code segmentLimit} caps the quads.
     */
    public int mesh(Primitive pr, Primitive.State st, Frame f, float spread, String profile, int segmentLimit,
                    TrailMesher.Sink sink) {
        mode = switch (pr.profile()) {
            case RADIAL -> EmissionRows.RADIAL;
            case ACROSS -> EmissionRows.STRIP;
            case FLAT -> EmissionRows.FLAT;
        };
        inner = 0; band = 1; arc = 1;
        if (segmentLimit <= 0) return 0;
        float glow = st.intensity() / Primitive.MAX_INTENSITY;
        float soft = pr.softness();
        int alpha = Math.clamp(Math.round(st.alpha() * st.weight() * 255), 0, 255);
        return switch (pr.kind()) {
            case STREAK, COLUMN -> strip(pr, st, f, spread, segmentLimit, sink, glow, soft);
            case RING -> ring(pr, st, f, spread, profile, segmentLimit, sink, glow, soft, alpha);
            case DISC -> st.reveal() < .999f && pr.profile() == Primitive.Profile.RADIAL
                ? ring(pr, st, f, spread, profile, segmentLimit, sink, glow, soft, alpha)
                : quad(pr, st, f, spread, segmentLimit, sink, glow, soft, alpha);
            case BILLBOARD, PLANE -> quad(pr, st, f, spread, segmentLimit, sink, glow, soft, alpha);
        };
    }

    /** In-plane axes (a1 horizontal, a2 vertical) of a camera-facing or FIXED primitive, rotated by its rotation. */
    private void axes(Primitive pr, Primitive.State st, Frame f, double[] a1, double[] a2) {
        if (pr.facing() == Primitive.Facing.FIXED) {
            double yaw = Math.toRadians(st.yaw()), pitch = Math.toRadians(st.pitch());
            // Instance frame: x left, y up, z forward. h: horizontal facing, l: horizontal left of it.
            double hx = Math.sin(yaw), hz = Math.cos(yaw), lx = Math.cos(yaw), lz = -Math.sin(yaw);
            double cp = Math.cos(pitch), sp = Math.sin(pitch);
            // a1 = l (horizontal, in the plane); a2 = up within the plane = -sp·h + cp·up.
            world(f, lx, 0, lz, a1);
            world(f, -sp * hx, cp, -sp * hz, a2);
        } else {
            a1[0] = f.rightX; a1[1] = f.rightY; a1[2] = f.rightZ;
            a2[0] = f.upX; a2[1] = f.upY; a2[2] = f.upZ;
        }
        double r = Math.toRadians(st.rotation()), c = Math.cos(r), s = Math.sin(r);
        for (int i = 0; i < 3; i++) {
            double x = a1[i], y = a2[i];
            a1[i] = x * c + y * s;
            a2[i] = -x * s + y * c;
        }
    }

    private static void world(Frame f, double x, double y, double z, double[] out) {
        out[0] = f.lx * x + f.ux * y + f.fx * z;
        out[1] = f.ly * x + f.uy * y + f.fy * z;
        out[2] = f.lz * x + f.uz * y + f.fz * z;
    }

    private final double[] a1 = new double[3], a2 = new double[3];

    /** One quad (billboard, disc, plane): radial, across or flat. */
    private int quad(Primitive pr, Primitive.State st, Frame f, float spread, int limit, TrailMesher.Sink sink, float glow,
                     float soft, int alpha) {
        axes(pr, st, f, a1, a2);
        double hx = pr.size() * st.size(), hy = pr.height() * st.size();
        int argb = (alpha << 24) | (Light.rampColor(pr.gradient(), 0) & 0xffffff);
        if (pr.profile() == Primitive.Profile.RADIAL) {
            float e = 1 + spread;
            emitQuad(f, a1, a2, hx * e, hy * e, -e, -e, e, e, sink, argb, 0, soft, glow, 0, 0, true);
            return 1;
        }
        // ACROSS and FLAT: lengthwise segments along a1, the across coordinate along a2 (the halo widens it).
        double e = pr.profile() == Primitive.Profile.ACROSS ? 1 + spread : 1;
        int segs = Math.min(pr.segments(), limit);
        for (int i = 0; i < segs; i++) {
            double t0 = i / (double) segs, t1 = (i + 1) / (double) segs;
            int c0 = color(pr, st, t0, alpha), c1 = color(pr, st, t1, alpha);
            float u0 = (float) (t0 * pr.uScale() + st.uOffset()), u1 = (float) (t1 * pr.uScale() + st.uOffset());
            double x0 = (t0 * 2 - 1) * hx, x1 = (t1 * 2 - 1) * hx, y = hy * e;
            vertex(f.ax + a1[0] * x0 - a2[0] * y, f.ay + a1[1] * x0 - a2[1] * y, f.az + a1[2] * x0 - a2[2] * y, u0, 0, c0, -1, soft, glow, (float) t0, sink);
            vertex(f.ax + a1[0] * x1 - a2[0] * y, f.ay + a1[1] * x1 - a2[1] * y, f.az + a1[2] * x1 - a2[2] * y, u1, 0, c1, -1, soft, glow, (float) t1, sink);
            vertex(f.ax + a1[0] * x1 + a2[0] * y, f.ay + a1[1] * x1 + a2[1] * y, f.az + a1[2] * x1 + a2[2] * y, u1, 1, c1, 1, soft, glow, (float) t1, sink);
            vertex(f.ax + a1[0] * x0 + a2[0] * y, f.ay + a1[1] * x0 + a2[1] * y, f.az + a1[2] * x0 + a2[2] * y, u0, 1, c0, 1, soft, glow, (float) t0, sink);
        }
        return segs;
    }

    /** Body color at a lengthwise position, with the fade ramps and the opacity. */
    private static int color(Primitive pr, Primitive.State st, double t, int alpha) {
        double a = 1;
        if (pr.fadeStart() > 0 && t < pr.fadeStart()) a = Math.min(a, t / pr.fadeStart());
        if (pr.fadeEnd() > 0 && t > 1 - pr.fadeEnd()) a = Math.min(a, (1 - t) / pr.fadeEnd());
        a = a * a * (3 - 2 * a);
        int al = Math.clamp((int) Math.round(alpha * a), 0, 255);
        return (al << 24) | (Light.rampColor(pr.gradient(), (float) t) & 0xffffff);
    }

    private void emitQuad(Frame f, double[] a1, double[] a2, double hx, double hy, float u0, float v0, float u1, float v1,
                          TrailMesher.Sink sink, int argb, float across, float soft, float glow, float age0, float age1,
                          boolean radial) {
        vertex(f.ax - a1[0] * hx - a2[0] * hy, f.ay - a1[1] * hx - a2[1] * hy, f.az - a1[2] * hx - a2[2] * hy, u0, v0, argb, across, soft, glow, age0, sink);
        vertex(f.ax + a1[0] * hx - a2[0] * hy, f.ay + a1[1] * hx - a2[1] * hy, f.az + a1[2] * hx - a2[2] * hy, u1, v0, argb, across, soft, glow, age0, sink);
        vertex(f.ax + a1[0] * hx + a2[0] * hy, f.ay + a1[1] * hx + a2[1] * hy, f.az + a1[2] * hx + a2[2] * hy, u1, v1, argb, across, soft, glow, age1, sink);
        vertex(f.ax - a1[0] * hx + a2[0] * hy, f.ay - a1[1] * hx + a2[1] * hy, f.az - a1[2] * hx + a2[2] * hy, u0, v1, argb, across, soft, glow, age1, sink);
    }

    /** Ring (or a partial disc): an annulus of quads around the arc, radial coordinates in outer-radius units. */
    private int ring(Primitive pr, Primitive.State st, Frame f, float spread, String profile, int limit,
                     TrailMesher.Sink sink, float glow, float soft, int alpha) {
        axes(pr, st, f, a1, a2);
        double radius, half;
        if (pr.kind() == Primitive.Kind.RING) {
            radius = pr.size() * st.size();
            half = Math.min(pr.width() * st.width() * .5, radius);
        } else {
            radius = 0;
            half = pr.size() * st.size();
        }
        double outer = Math.max(radius + half, 1e-4);
        inner = (float) (radius / outer);
        band = (float) Math.max(half / outer, 1e-4);
        arc = Math.clamp(st.reveal(), 0f, 1f);
        double e = 1 + spread;
        int segs = Math.min(ringSegments(arc, outer, profile), limit);
        double span = Math.min(arc + .04, 1) * Math.PI;
        double rin = Math.max(radius - half * e, 0) / outer, rout = (radius + half * e) / outer / Math.cos(span / segs);
        int argb = (alpha << 24) | (Light.rampColor(pr.gradient(), 0) & 0xffffff);
        for (int i = 0; i < segs; i++) {
            double t0 = -span + 2 * span * i / segs, t1 = -span + 2 * span * (i + 1) / segs;
            double c0 = Math.cos(t0), s0 = Math.sin(t0), c1 = Math.cos(t1), s1 = Math.sin(t1);
            ringVertex(f, rin * c0, rin * s0, outer, argb, soft, glow, sink);
            ringVertex(f, rout * c0, rout * s0, outer, argb, soft, glow, sink);
            ringVertex(f, rout * c1, rout * s1, outer, argb, soft, glow, sink);
            ringVertex(f, rin * c1, rin * s1, outer, argb, soft, glow, sink);
        }
        return segs;
    }

    private void ringVertex(Frame f, double qx, double qy, double outer, int argb, float soft, float glow, TrailMesher.Sink sink) {
        double x = qx * outer, y = qy * outer;
        vertex(f.ax + a1[0] * x + a2[0] * y, f.ay + a1[1] * x + a2[1] * y, f.az + a1[2] * x + a2[2] * y,
            (float) qx, (float) qy, argb, 0, soft, glow, 0, sink);
    }

    /** Streak or column: lengthwise segments between the two points, facing the camera around the axis. */
    private int strip(Primitive pr, Primitive.State st, Frame f, float spread, int limit, TrailMesher.Sink sink, float glow,
                      float soft) {
        double dx = (f.bx - f.ax) * st.reveal(), dy = (f.by - f.ay) * st.reveal(), dz = (f.bz - f.az) * st.reveal();
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-5) return 0;
        // Side vector: perpendicular to the axis and to the view of its middle (AXIS, CAMERA) or to the FIXED normal.
        double vx, vy, vz;
        if (pr.facing() == Primitive.Facing.FIXED) {
            double yaw = Math.toRadians(st.yaw()), pitch = Math.toRadians(st.pitch());
            world(f, Math.cos(Math.toRadians(st.pitch())) * Math.sin(yaw), Math.sin(pitch), Math.cos(pitch) * Math.cos(yaw), n);
            vx = n[0]; vy = n[1]; vz = n[2];
        } else {
            vx = f.ax + dx * .5; vy = f.ay + dy * .5; vz = f.az + dz * .5;
        }
        double sx = dy * vz - dz * vy, sy = dz * vx - dx * vz, sz = dx * vy - dy * vx;
        double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (sl < 1e-6 * len * Math.max(1, Math.sqrt(vx * vx + vy * vy + vz * vz))) {
            sx = f.rightX; sy = f.rightY; sz = f.rightZ; sl = 1;
        }
        sx /= sl; sy /= sl; sz /= sl;
        double e = pr.profile() == Primitive.Profile.ACROSS ? 1 + spread : 1;
        int alpha = Math.clamp(Math.round(st.alpha() * st.weight() * 255), 0, 255);
        int segs = Math.min(pr.segments(), limit);
        double base = pr.width() * st.width() * .5 * e;
        for (int i = 0; i < segs; i++) {
            double t0 = i / (double) segs, t1 = (i + 1) / (double) segs;
            double w0 = base * (pr.taperStart() + (pr.taperEnd() - pr.taperStart()) * t0);
            double w1 = base * (pr.taperStart() + (pr.taperEnd() - pr.taperStart()) * t1);
            int c0 = color(pr, st, t0, alpha), c1 = color(pr, st, t1, alpha);
            float u0 = (float) (t0 * pr.uScale() + st.uOffset()), u1 = (float) (t1 * pr.uScale() + st.uOffset());
            double px0 = f.ax + dx * t0, py0 = f.ay + dy * t0, pz0 = f.az + dz * t0;
            double px1 = f.ax + dx * t1, py1 = f.ay + dy * t1, pz1 = f.az + dz * t1;
            vertex(px0 - sx * w0, py0 - sy * w0, pz0 - sz * w0, u0, 0, c0, -1, soft, glow, (float) t0, sink);
            vertex(px1 - sx * w1, py1 - sy * w1, pz1 - sz * w1, u1, 0, c1, -1, soft, glow, (float) t1, sink);
            vertex(px1 + sx * w1, py1 + sy * w1, pz1 + sz * w1, u1, 1, c1, 1, soft, glow, (float) t1, sink);
            vertex(px0 + sx * w0, py0 + sy * w0, pz0 + sz * w0, u0, 1, c0, 1, soft, glow, (float) t0, sink);
        }
        return segs;
    }

    private static void vertex(double x, double y, double z, float u, float v, int argb, float across, float soft,
                               float glow, float age, TrailMesher.Sink sink) {
        sink.vertex((float) x, (float) y, (float) z, u, v, argb, across, soft, glow, age);
    }

    private static double sq(double v) { return v * v; }
}
