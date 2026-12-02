package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.Trail;

/**
 * Ribbon geometry of one trail (0.16.0). Pure, no Minecraft, reusable: one instance owns scratch arrays sized for
 * the largest trail and is reused for every trail of every frame (no per-frame allocation).
 *
 * <p>Pipeline: gather the points (history with an interpolated tail, or a procedural path) into a polyline with a
 * normalized age per point; optionally simplify straight runs (quality pressure; corners and discontinuities are
 * kept); subdivide curved segments with a centripetal Catmull-Rom spline (both edges for sweeps); compute a stable
 * width direction per point; emit one quad per segment, head first, so a segment cap trims the tail. Coordinates go
 * out camera-relative. Every emitted value is finite.
 */
public final class TrailMesher {
    /** Receives the quads: 4 vertices per segment (left i, right i, right i+1, left i+1). */
    public interface Sink {
        /**
         * One vertex: camera-relative position, texture coordinates, ARGB color, the across coordinate (-1 left edge,
         * +1 right edge), the edge softness 0..1 and the intensity / {@link Trail#MAX_INTENSITY}.
         */
        void vertex(float x, float y, float z, float u, float v, int argb, float across, float softness, float glow);

        /**
         * (0.16.1) The same vertex with its normalized trail age (0 head .. 1 tail), read by the emissive path. The
         * mesher calls this one; the default forwards to the 0.16.0 method.
         */
        default void vertex(float x, float y, float z, float u, float v, int argb, float across, float softness, float glow,
                            float age) {
            vertex(x, y, z, u, v, argb, across, softness, glow);
        }
    }

    /** Per-draw settings; mutable and reused by the caller. Vectors are world space. */
    public static final class Style {
        public Trail trail;
        public Trail.State state;
        /** Time now, ticks (game clock with partial). */
        public double now;
        /** Camera position (world). */
        public double camX, camY, camZ;
        /** Facing axis already turned to world space (unit). */
        public double axisX, axisY = 1, axisZ;
        /** Most subdivisions per segment (trail setting capped by quality). */
        public int subdivisions;
        /** Simplification: interior points whose turn is below this angle (radians) may be dropped; 0 = off. */
        public double simplify;
        /** Most points skipped in a row by the simplification. */
        public int maxSkip = 1;
        /** Most segments emitted. */
        public int segmentLimit = Integer.MAX_VALUE;
        /**
         * (0.16.1) Geometry width multiplier (1 + outer halo spread of an emissive trail; 1 otherwise): around the
         * center line for motion and path ribbons, past the tip only for sweeps (base edge fixed). The across
         * coordinate stays -1..1 over the widened quad.
         */
        public double halo = 1;
        /**
         * (0.16.5) Extra ribbons allowed (cross-section and strands, in that order); 0 draws the main ribbon only
         * (LOW, simplified budget levels). Defaults to all.
         */
        public int extras = Integer.MAX_VALUE;
    }

    /** Largest polyline after subdivision. */
    public static final int MAX_POINTS = 2048;
    private static final double STEP = Math.toRadians(7);

    // Raw polyline (before subdivision) and final polyline.
    private final double[] rx = new double[MAX_POINTS], ry = new double[MAX_POINTS], rz = new double[MAX_POINTS],
        sx = new double[MAX_POINTS], sy = new double[MAX_POINTS], sz = new double[MAX_POINTS],
        rage = new double[MAX_POINTS], rodo = new double[MAX_POINTS];
    private final boolean[] rcut = new boolean[MAX_POINTS];
    private final double[] px = new double[MAX_POINTS], py = new double[MAX_POINTS], pz = new double[MAX_POINTS],
        qx = new double[MAX_POINTS], qy = new double[MAX_POINTS], qz = new double[MAX_POINTS],
        age = new double[MAX_POINTS], odo = new double[MAX_POINTS];
    private final boolean[] cut = new boolean[MAX_POINTS];
    // Edges per final point.
    private final double[] lx = new double[MAX_POINTS], ly = new double[MAX_POINTS], lz = new double[MAX_POINTS],
        ex = new double[MAX_POINTS], ey = new double[MAX_POINTS], ez = new double[MAX_POINTS];
    private final boolean[] valid = new boolean[MAX_POINTS];
    // 0.16.5: unit tangent per final point (cross-sections).
    private final double[] gx = new double[MAX_POINTS], gy = new double[MAX_POINTS], gz = new double[MAX_POINTS];
    private final int[] colA = new int[MAX_POINTS], colB = new int[MAX_POINTS];
    private final float[] us = new float[MAX_POINTS];
    private int raw, n;
    private int lastPoints;

    /** Points of the final polyline of the last build (tests, F7). */
    public int lastPoints() { return lastPoints; }

    /** Builds a motion or sweep trail from its history. Returns the segments emitted. */
    public int history(TrailHistory h, Style s, Sink sink) {
        raw = 0;
        Trail tr = s.trail;
        boolean sweep = tr.kind() == Trail.Kind.SWEEP;
        double life = tr.lifetime();
        int count = h.count();
        int first = -1;
        for (int i = 0; i < count; i++) if ((s.now - h.time(i)) / life < 1) { first = i; break; }
        if (first < 0) { lastPoints = 0; return 0; }
        for (int i = Math.max(0, first - 1); i < count && raw < MAX_POINTS; i++) {
            double a = (s.now - h.time(i)) / life;
            boolean c = h.cut(i) || raw == 0;
            if (i == first - 1 && !h.cut(first)) {
                // Interpolated tail: the point where the age reaches 1 on the segment to the first young sample.
                double an = Math.max(0, (s.now - h.time(first)) / life);
                double k = a - an < 1e-9 ? 1 : Math.clamp((1 - an) / (a - an), 0, 1); // fraction from `first` back
                double f = 1 - k;
                put(lerp(h.ax(i), h.ax(first), f), lerp(h.ay(i), h.ay(first), f), lerp(h.az(i), h.az(first), f),
                    lerp(h.bx(i), h.bx(first), f), lerp(h.by(i), h.by(first), f), lerp(h.bz(i), h.bz(first), f),
                    1, lerp(h.odometer(i), h.odometer(first), f), true);
                continue;
            }
            if (i == first - 1) continue;
            put(h.ax(i), h.ay(i), h.az(i), h.bx(i), h.by(i), h.bz(i), Math.clamp(a, 0, 1), h.odometer(i), c);
        }
        return finish(s, sink, sweep, tr.facing() == Trail.Facing.TRANSPORT, true);
    }

    /**
     * Builds a procedural ribbon from {@code count} world points ordered from the tail (age 1) to the head (age 0);
     * {@code ages} gives each point's normalized age. Returns the segments emitted.
     */
    public int path(double[] xs, double[] ys, double[] zs, double[] ages, int count, Style s, Sink sink) {
        raw = 0;
        double travelled = 0;
        for (int i = 0; i < count && raw < MAX_POINTS; i++) {
            if (i > 0) travelled += Math.sqrt(d2(xs[i], ys[i], zs[i], xs[i - 1], ys[i - 1], zs[i - 1]));
            put(xs[i], ys[i], zs[i], 0, 0, 0, Math.clamp(ages[i], 0, 1), travelled, i == 0);
        }
        // Paths are evaluated at their own segment density: no extra subdivision.
        int sub = s.subdivisions;
        s.subdivisions = 0;
        try { return finish(s, sink, false, s.trail.facing() == Trail.Facing.TRANSPORT, false); }
        finally { s.subdivisions = sub; }
    }

    private void put(double x, double y, double z, double bx, double by, double bz, double a, double o, boolean c) {
        if (!(Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z) && Double.isFinite(bx) && Double.isFinite(by)
            && Double.isFinite(bz) && Double.isFinite(o))) { if (raw > 0) pendingCut = true; return; }
        rx[raw] = x; ry[raw] = y; rz[raw] = z; sx[raw] = bx; sy[raw] = by; sz[raw] = bz; rage[raw] = a; rodo[raw] = o;
        rcut[raw] = c || raw == 0 || pendingCut;
        pendingCut = false;
        raw++;
    }
    private boolean pendingCut;

    private int finish(Style s, Sink sink, boolean sweep, boolean transport, boolean storedSides) {
        if (s.simplify > 0) simplify(s.simplify, Math.max(1, s.maxSkip), sweep);
        subdivide(Math.clamp(s.subdivisions, 0, 4), sweep, transport && storedSides);
        lastPoints = n;
        if (n < 2) return 0;
        edges(s, sweep, transport, storedSides);
        return emit(s, sink, sweep);
    }

    /** Drops interior points of nearly straight runs (keeps strip ends, cuts and corners). */
    private void simplify(double tolerance, int maxSkip, boolean sweep) {
        int w = 0, skipped = 0;
        for (int i = 0; i < raw; i++) {
            boolean end = rcut[i] || i == raw - 1 || rcut[i + 1];
            if (!end && w > 0 && skipped < maxSkip) {
                int a = w - 1;
                double turn = TrailHistory.angle(rx[i] - rx[a], ry[i] - ry[a], rz[i] - rz[a],
                    rx[i + 1] - rx[i], ry[i + 1] - ry[i], rz[i + 1] - rz[i]);
                if (sweep) turn = Math.max(turn, TrailHistory.angle(sx[a] - rx[a], sy[a] - ry[a], sz[a] - rz[a],
                    sx[i + 1] - rx[i + 1], sy[i + 1] - ry[i + 1], sz[i + 1] - rz[i + 1]));
                if (turn < tolerance) { skipped++; continue; }
            }
            skipped = 0;
            copyRaw(i, w++);
        }
        raw = w;
    }

    private void copyRaw(int from, int to) {
        rx[to] = rx[from]; ry[to] = ry[from]; rz[to] = rz[from]; sx[to] = sx[from]; sy[to] = sy[from]; sz[to] = sz[from];
        rage[to] = rage[from]; rodo[to] = rodo[from]; rcut[to] = rcut[from];
    }

    /** Catmull-Rom subdivision of curved segments (centripetal, no overshoot on uneven spacing). */
    private void subdivide(int maxSub, boolean sweep, boolean sides) {
        n = 0;
        for (int i = 0; i < raw; i++) {
            if (n >= MAX_POINTS) break;
            copyOut(i);
            if (i == raw - 1 || rcut[i + 1] || maxSub == 0) continue;
            int a = rcut[i] ? i : i - 1, d = (i + 2 >= raw || rcut[i + 2]) ? i + 1 : i + 2;
            double turn = Math.max(turnAt(a, i, i + 1), turnAt(i, i + 1, d));
            if (sweep) turn = Math.max(turn, Math.max(spanTurn(a, i), spanTurn(i + 1, d)));
            int k = (int) Math.min(maxSub, Math.ceil(turn / STEP) - 1);
            for (int j = 1; j <= k && n < MAX_POINTS; j++) {
                double f = j / (double) (k + 1);
                catmull(rx, ry, rz, a, i, i + 1, d, f, px, py, pz, n);
                if (sweep) catmull(sx, sy, sz, a, i, i + 1, d, f, qx, qy, qz, n);
                else if (sides) {
                    qx[n] = lerp(sx[i], sx[i + 1], f); qy[n] = lerp(sy[i], sy[i + 1], f); qz[n] = lerp(sz[i], sz[i + 1], f);
                } else { qx[n] = qy[n] = qz[n] = 0; }
                age[n] = lerp(rage[i], rage[i + 1], f);
                odo[n] = lerp(rodo[i], rodo[i + 1], f);
                cut[n] = false;
                n++;
            }
        }
    }

    private void copyOut(int i) {
        px[n] = rx[i]; py[n] = ry[i]; pz[n] = rz[i]; qx[n] = sx[i]; qy[n] = sy[i]; qz[n] = sz[i];
        age[n] = rage[i]; odo[n] = rodo[i]; cut[n] = rcut[i] || n == 0;
        n++;
    }

    private static final double COS_STEP = Math.cos(STEP);

    /** Turn angle at b, or 0 when below one subdivision step (no acos on straight runs). */
    private double turnAt(int a, int b, int c) {
        if (a == b || b == c) return 0;
        double ux = rx[b] - rx[a], uy = ry[b] - ry[a], uz = rz[b] - rz[a], vx = rx[c] - rx[b], vy = ry[c] - ry[b], vz = rz[c] - rz[b];
        double l = Math.sqrt((ux * ux + uy * uy + uz * uz) * (vx * vx + vy * vy + vz * vz));
        if (l < 1e-18) return 0;
        double cos = (ux * vx + uy * vy + uz * vz) / l;
        return cos >= COS_STEP ? 0 : Math.acos(Math.clamp(cos, -1, 1));
    }

    private double spanTurn(int a, int b) {
        if (a == b) return 0;
        return TrailHistory.angle(sx[a] - rx[a], sy[a] - ry[a], sz[a] - rz[a], sx[b] - rx[b], sy[b] - ry[b], sz[b] - rz[b]);
    }

    /** Centripetal Catmull-Rom between p1 and p2 (p0, p3 neighbours; equal indices mirror the end). */
    private static void catmull(double[] x, double[] y, double[] z, int i0, int i1, int i2, int i3, double f,
                                double[] ox, double[] oy, double[] oz, int o) {
        double x1 = x[i1], y1 = y[i1], z1 = z[i1], x2 = x[i2], y2 = y[i2], z2 = z[i2];
        double x0 = i0 == i1 ? 2 * x1 - x2 : x[i0], y0 = i0 == i1 ? 2 * y1 - y2 : y[i0], z0 = i0 == i1 ? 2 * z1 - z2 : z[i0];
        double x3 = i3 == i2 ? 2 * x2 - x1 : x[i3], y3 = i3 == i2 ? 2 * y2 - y1 : y[i3], z3 = i3 == i2 ? 2 * z2 - z1 : z[i3];
        double t0 = 0;
        double t1 = t0 + knot(x0, y0, z0, x1, y1, z1);
        double t2 = t1 + knot(x1, y1, z1, x2, y2, z2);
        double t3 = t2 + knot(x2, y2, z2, x3, y3, z3);
        if (t2 - t1 < 1e-9) { ox[o] = lerp(x1, x2, f); oy[o] = lerp(y1, y2, f); oz[o] = lerp(z1, z2, f); return; }
        double t = t1 + (t2 - t1) * f;
        ox[o] = cr(x0, x1, x2, x3, t0, t1, t2, t3, t);
        oy[o] = cr(y0, y1, y2, y3, t0, t1, t2, t3, t);
        oz[o] = cr(z0, z1, z2, z3, t0, t1, t2, t3, t);
        if (!Double.isFinite(ox[o]) || !Double.isFinite(oy[o]) || !Double.isFinite(oz[o])) {
            ox[o] = lerp(x1, x2, f); oy[o] = lerp(y1, y2, f); oz[o] = lerp(z1, z2, f);
        }
    }

    /**
     * (0.16.5) Point at {@code f} (0..1) of the centripetal Catmull-Rom span from {@code i1} to {@code i2} ({@code i0},
     * {@code i3} neighbours; equal indices mirror the end) into {@code out[0..2]}. Used by beam paths.
     */
    static void catmullPoint(double[] x, double[] y, double[] z, int i0, int i1, int i2, int i3, double f, double[] out) {
        double[] ox = new double[1], oy = new double[1], oz = new double[1];
        catmull(x, y, z, i0, i1, i2, i3, f, ox, oy, oz, 0);
        out[0] = ox[0]; out[1] = oy[0]; out[2] = oz[0];
    }

    /**
     * Point at {@code s} (0..1, uniform per span) of the centripetal Catmull-Rom curve through {@code count} (>= 2)
     * control points, into {@code out[0..2]} (procedural ribbons through points).
     */
    public static void curvePoint(double[] xs, double[] ys, double[] zs, int count, double s, double[] out) {
        double f = Math.clamp(s, 0, 1) * (count - 1);
        int i = Math.min((int) f, count - 2);
        double k = f - i;
        int a = Math.max(0, i - 1), d = Math.min(count - 1, i + 2);
        double[] ox = new double[1], oy = new double[1], oz = new double[1];
        catmull(xs, ys, zs, a == i ? i : a, i, i + 1, d == i + 1 ? i + 1 : d, k, ox, oy, oz, 0);
        out[0] = ox[0]; out[1] = oy[0]; out[2] = oz[0];
    }

    private static double knot(double ax, double ay, double az, double bx, double by, double bz) {
        return Math.max(1e-6, Math.pow(d2(ax, ay, az, bx, by, bz), .25));
    }

    private static double cr(double p0, double p1, double p2, double p3, double t0, double t1, double t2, double t3, double t) {
        double a1 = (t1 - t) / (t1 - t0) * p0 + (t - t0) / (t1 - t0) * p1;
        double a2 = (t2 - t) / (t2 - t1) * p1 + (t - t1) / (t2 - t1) * p2;
        double a3 = (t3 - t) / (t3 - t2) * p2 + (t - t2) / (t3 - t2) * p3;
        double b1 = (t2 - t) / (t2 - t0) * a1 + (t - t0) / (t2 - t0) * a2;
        double b2 = (t3 - t) / (t3 - t1) * a2 + (t - t1) / (t3 - t1) * a3;
        return (t2 - t) / (t2 - t1) * b1 + (t - t1) / (t2 - t1) * b2;
    }

    /** Left and right edge of every final point. */
    private void edges(Style s, boolean sweep, boolean transport, boolean storedSides) {
        Trail tr = s.trail;
        Trail.State st = s.state;
        double prevX = 0, prevY = 0, prevZ = 0;
        boolean hasPrev = false;
        double capHead = tr.headCap(), capTail = tr.tailCap(), odoHead = odo[n - 1], odoTail = odo[0];
        for (int i = 0; i < n; i++) {
            if (cut[i]) hasPrev = false;
            double a = age[i];
            double scale = tr.widthCurve().at((float) a) * st.width();
            // 0.16.5: rounded caps by distance along the trail (circular profile).
            if (capHead > 0) scale *= roundCap((odoHead - odo[i]) / capHead);
            if (capTail > 0) scale *= roundCap((odo[i] - odoTail) / capTail);
            gx[i] = gy[i] = 0; gz[i] = 0;
            if (sweep) {
                double cx = lerp(px[i], qx[i], tr.pivot()), cy = lerp(py[i], qy[i], tr.pivot()), cz = lerp(pz[i], qz[i], tr.pivot());
                lx[i] = cx + (px[i] - cx) * scale; ly[i] = cy + (py[i] - cy) * scale; lz[i] = cz + (pz[i] - cz) * scale;
                ex[i] = cx + (qx[i] - cx) * scale; ey[i] = cy + (qy[i] - cy) * scale; ez[i] = cz + (qz[i] - cz) * scale;
                if (s.halo != 1) {
                    // Outer halo of a sweep: past the tip only. The base edge stays (a halo past the hilt would cross
                    // the pivot and fold consecutive quads over each other); the body keeps its exact place.
                    ex[i] = lx[i] + (ex[i] - lx[i]) * s.halo; ey[i] = ly[i] + (ey[i] - ly[i]) * s.halo;
                    ez[i] = lz[i] + (ez[i] - lz[i]) * s.halo;
                }
                valid[i] = true;
                continue;
            }
            // Tangent from the neighbours inside the strip (central difference, one sided at the ends).
            int lo = i, hi = i;
            if (i > 0 && !cut[i]) lo = i - 1;
            if (i + 1 < n && !cut[i + 1]) hi = i + 1;
            double tx = px[hi] - px[lo], ty = py[hi] - py[lo], tz = pz[hi] - pz[lo];
            double tl = Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (tl < 1e-7) {
                // Repeated point: reuse the previous direction, or skip the point when nothing is known yet.
                if (!hasPrev) { valid[i] = false; continue; }
                double half = tr.width() * scale * .5 * s.halo;
                lx[i] = px[i] - prevX * half; ly[i] = py[i] - prevY * half; lz[i] = pz[i] - prevZ * half;
                ex[i] = px[i] + prevX * half; ey[i] = py[i] + prevY * half; ez[i] = pz[i] + prevZ * half;
                valid[i] = true;
                continue;
            }
            tx /= tl; ty /= tl; tz /= tl;
            gx[i] = tx; gy[i] = ty; gz[i] = tz;
            double ox, oy, oz;
            if (transport) {
                if (storedSides) { ox = qx[i]; oy = qy[i]; oz = qz[i]; }
                else if (hasPrev) { ox = prevX; oy = prevY; oz = prevZ; }
                else {
                    double[] c = TrailHistory.cross(tx, ty, tz, s.axisX, s.axisY, s.axisZ);
                    if (TrailHistory.len(c) < 1e-6) c = TrailHistory.anyPerpendicular(tx, ty, tz);
                    ox = c[0]; oy = c[1]; oz = c[2];
                }
                double d = ox * tx + oy * ty + oz * tz;
                ox -= tx * d; oy -= ty * d; oz -= tz * d;
            } else {
                double vx, vy, vz;
                if (tr.facing() == Trail.Facing.CAMERA) { vx = s.camX - px[i]; vy = s.camY - py[i]; vz = s.camZ - pz[i]; }
                else { vx = s.axisX; vy = s.axisY; vz = s.axisZ; }
                double vl = Math.sqrt(vx * vx + vy * vy + vz * vz);
                if (vl < 1e-9) { vx = 0; vy = 1; vz = 0; vl = 1; }
                vx /= vl; vy /= vl; vz /= vl;
                ox = ty * vz - tz * vy; oy = tz * vx - tx * vz; oz = tx * vy - ty * vx;
                double strength = Math.sqrt(ox * ox + oy * oy + oz * oz);
                // Near-parallel motion: blend toward the carried-over direction instead of flipping or collapsing.
                double w = smoothstep(.03, .2, strength);
                if (hasPrev) {
                    double d = prevX * tx + prevY * ty + prevZ * tz;
                    double cx = prevX - tx * d, cy = prevY - ty * d, cz = prevZ - tz * d;
                    double cl = Math.sqrt(cx * cx + cy * cy + cz * cz);
                    if (cl > 1e-9) { cx /= cl; cy /= cl; cz /= cl; }
                    if (strength > 1e-9) {
                        ox /= strength; oy /= strength; oz /= strength;
                        if (ox * cx + oy * cy + oz * cz < 0) { ox = -ox; oy = -oy; oz = -oz; }
                    }
                    ox = cx + (ox - cx) * w; oy = cy + (oy - cy) * w; oz = cz + (oz - cz) * w;
                } else if (strength < 1e-6) {
                    double[] c = TrailHistory.anyPerpendicular(tx, ty, tz);
                    ox = c[0]; oy = c[1]; oz = c[2];
                }
            }
            double ol = Math.sqrt(ox * ox + oy * oy + oz * oz);
            if (ol < 1e-9) {
                double[] c = TrailHistory.anyPerpendicular(tx, ty, tz);
                ox = c[0]; oy = c[1]; oz = c[2];
                ol = TrailHistory.len(c);
            }
            ox /= ol; oy /= ol; oz /= ol;
            prevX = ox; prevY = oy; prevZ = oz;
            hasPrev = true;
            double half = tr.width() * scale * .5 * s.halo;
            lx[i] = px[i] - ox * half; ly[i] = py[i] - oy * half; lz[i] = pz[i] - oz * half;
            ex[i] = px[i] + ox * half; ey[i] = py[i] + oy * half; ez[i] = pz[i] + oz * half;
            valid[i] = true;
        }
    }

    /** Quads from the head backward (a segment cap trims the tail). */
    private int emit(Style s, Sink sink, boolean sweep) {
        Trail tr = s.trail;
        Trail.State st = s.state;
        double headOdo = odo[n - 1], tailOdo = odo[0];
        double base = sweep ? Math.sqrt(d2(px[n - 1], py[n - 1], pz[n - 1], qx[n - 1], qy[n - 1], qz[n - 1])) : tr.width();
        double tile = Math.max(1e-3, base) / tr.uScale();
        double anchor = Math.floor(headOdo / tile) * tile;
        double scroll = tr.uScroll() * s.now / 20.0;
        scroll -= Math.floor(scroll);
        float glow = Math.clamp(st.intensity() / Trail.MAX_INTENSITY, 0f, 1f);
        float soft = tr.softness();
        int frames = tr.frames();
        int frame = frames > 1 ? Math.floorMod((int) Math.floor(st.frame()), frames) : 0;
        float v0 = 0, v1 = 1;
        if (frames > 1) { v0 = (frame + .002f) / frames; v1 = (frame + .998f) / frames; }
        else { v0 = tr.vOffset(); v1 = tr.vOffset() + tr.vScale(); }
        lastV0 = v0; lastV1 = v1;
        double span = Math.max(1e-4, headOdo - tailOdo);
        boolean whiteA = tr.edgeColorA() == 0xffffffff, whiteB = tr.edgeColorB() == 0xffffffff;
        for (int i = 0; i < n; i++) {
            if (!valid[i]) continue;
            int c = color(tr, st, age[i]);
            colA[i] = whiteA ? c : mul(c, tr.edgeColorA());
            colB[i] = whiteB ? c : mul(c, tr.edgeColorB());
            float u = u(tr.mapping(), odo[i], headOdo, span, tile, anchor) + st.uOffset() - (float) scroll;
            us[i] = tr.mapping() == Trail.Mapping.STRETCH ? u * tr.uScale() : u;
        }
        int emitted = 0;
        for (int i = n - 1; i >= 1 && emitted < s.segmentLimit; i--) {
            if (cut[i] || !valid[i] || !valid[i - 1]) continue;
            int j = i - 1;
            double lenL = d2(lx[i], ly[i], lz[i], lx[j], ly[j], lz[j]), lenR = d2(ex[i], ey[i], ez[i], ex[j], ey[j], ez[j]);
            if (lenL < 1e-12 && lenR < 1e-12) continue;
            float ui = us[i], uj = us[j];
            int ciA = colA[i], ciB = colB[i], cjA = colA[j], cjB = colB[j];
            float ai = (float) age[i], aj = (float) age[j];
            vertex(sink, s, lx[i], ly[i], lz[i], ui, v0, ciA, -1, soft, glow, ai);
            vertex(sink, s, ex[i], ey[i], ez[i], ui, v1, ciB, 1, soft, glow, ai);
            vertex(sink, s, ex[j], ey[j], ez[j], uj, v1, cjB, 1, soft, glow, aj);
            vertex(sink, s, lx[j], ly[j], lz[j], uj, v0, cjA, -1, soft, glow, aj);
            emitted++;
        }
        // 0.16.5: extra ribbons (cross-section, then strands), within the extras allowance and the segment limit.
        int cross = sweep ? 0 : tr.crossSection().ordinal();
        int extras = Math.min(s.extras, cross + tr.strands());
        double time = s.now / 20.0;
        for (int m = 0; m < extras && emitted < s.segmentLimit; m++) {
            boolean isCross = m < cross;
            double param = isCross ? (m + 1) * Math.PI / (cross + 1) : (m - cross) / (double) Math.max(1, tr.strands());
            for (int i = n - 1; i >= 1 && emitted < s.segmentLimit; i--) {
                if (cut[i] || !valid[i] || !valid[i - 1]) continue;
                int j = i - 1;
                if (!extraEdges(tr, i, isCross, param, time, ea) || !extraEdges(tr, j, isCross, param, time, eb)) continue;
                float ui = us[i], uj = us[j];
                float ai = (float) age[i], aj = (float) age[j];
                vertex(sink, s, ea[0], ea[1], ea[2], ui, v0, colA[i], -1, soft, glow, ai);
                vertex(sink, s, ea[3], ea[4], ea[5], ui, v1, colB[i], 1, soft, glow, ai);
                vertex(sink, s, eb[3], eb[4], eb[5], uj, v1, colB[j], 1, soft, glow, aj);
                vertex(sink, s, eb[0], eb[1], eb[2], uj, v0, colA[j], -1, soft, glow, aj);
                emitted++;
            }
        }
        return emitted;
    }

    private final double[] ea = new double[6], eb = new double[6];

    /**
     * Left and right edge of an extra ribbon at point {@code i}: a cross-section ribbon turns the half-width vector about
     * the tangent by {@code param} radians; strand {@code param} (0..1 phase) swings its center across the ribbon and
     * narrows to the strand width. False when the point has no tangent (cross-section of a degenerate point).
     */
    private boolean extraEdges(Trail tr, int i, boolean isCross, double param, double time, double[] out) {
        double cx = (lx[i] + ex[i]) * .5, cy = (ly[i] + ey[i]) * .5, cz = (lz[i] + ez[i]) * .5;
        double hx = (ex[i] - lx[i]) * .5, hy = (ey[i] - ly[i]) * .5, hz = (ez[i] - lz[i]) * .5;
        if (isCross) {
            double t2 = gx[i] * gx[i] + gy[i] * gy[i] + gz[i] * gz[i];
            if (t2 < .5) return false;
            double kx = gy[i] * hz - gz[i] * hy, ky = gz[i] * hx - gx[i] * hz, kz = gx[i] * hy - gy[i] * hx;
            double c = Math.cos(param), sn = Math.sin(param);
            double rx = hx * c + kx * sn, ry = hy * c + ky * sn, rz = hz * c + kz * sn;
            out[0] = cx - rx; out[1] = cy - ry; out[2] = cz - rz; out[3] = cx + rx; out[4] = cy + ry; out[5] = cz + rz;
            return true;
        }
        double phase = 2 * Math.PI * (odo[i] / tr.strandWavelength() - tr.strandSpeed() * time + param);
        double off = tr.strandSpread() * Math.sin(phase);
        double w = tr.strandWidth();
        double mx = cx + hx * off, my = cy + hy * off, mz = cz + hz * off;
        out[0] = mx - hx * w; out[1] = my - hy * w; out[2] = mz - hz * w;
        out[3] = mx + hx * w; out[4] = my + hy * w; out[5] = mz + hz * w;
        return true;
    }

    /** Circular cap profile: 0 at the end, 1 from one cap length in (sqrt(1 - (1 - x)^2)). */
    static double roundCap(double x) {
        double t = Math.clamp(x, 0, 1);
        return Math.sqrt(Math.max(0, 1 - (1 - t) * (1 - t)));
    }

    private static float u(Trail.Mapping mapping, double o, double head, double span, double tile, double anchor) {
        return switch (mapping) {
            case STRETCH -> (float) ((head - o) / span);
            case REPEAT -> (float) ((anchor - o) / tile);
            case REPEAT_FROM_HEAD -> (float) ((head - o) / tile);
        };
    }

    private static void vertex(Sink sink, Style s, double x, double y, double z, float u, float v, int argb,
                               float across, float soft, float glow, float age) {
        sink.vertex((float) (x - s.camX), (float) (y - s.camY), (float) (z - s.camZ), u, v, argb, across, soft, glow, age);
    }

    /** First and last texture V of the last emitted trail (frame rows or the V offset and scale), for the emissive path. */
    public float lastV0() { return lastV0; }
    /** See {@link #lastV0()}. */
    public float lastV1() { return lastV1; }
    private float lastV0, lastV1 = 1;

    /** Gradient × tint × alpha curve × weight at a normalized age. */
    static int color(Trail tr, Trail.State st, double a) {
        int g = tr.gradientColor((float) a);
        int c = mul(g, st.tint());
        float alpha = ((c >>> 24) / 255f) * Math.max(0, tr.alphaCurve().at((float) a)) * st.alpha() * st.weight();
        int al = Math.round(Math.clamp(alpha, 0f, 1f) * 255);
        return (al << 24) | (c & 0xffffff);
    }

    static int mul(int a, int b) {
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8)
            out |= ((((a >>> shift) & 255) * ((b >>> shift) & 255) + 127) / 255) << shift;
        return out;
    }

    private static double smoothstep(double e0, double e1, double x) {
        double t = Math.clamp((x - e0) / (e1 - e0), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double lerp(double a, double b, double f) { return a + (b - a) * f; }

    private static double d2(double ax, double ay, double az, double bx, double by, double bz) {
        double x = ax - bx, y = ay - by, z = az - bz;
        return x * x + y * y + z * z;
    }
}
