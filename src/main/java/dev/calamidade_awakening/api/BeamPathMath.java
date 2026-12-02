package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.BeamPath;

/**
 * Pure geometry of advanced beam paths (0.16.5). Not public API. One instance owns scratch arrays and is reused for
 * every path of a frame (no per-frame allocation once warmed up).
 *
 * <p>Pipeline per beam: {@link #control} takes the resolved control points (beam start, via points, beam end, in any
 * common space, usually camera-relative) and builds an arc-length table of the base shape (straight, polyline,
 * centripetal Catmull-Rom or quadratic bow); {@link #adaptivePoints} chooses how many points to draw from curvature,
 * helix turns, waves, jitter cells, strands, screen coverage and the quality profile; {@link #main} evaluates the
 * visible span {@code [s0, s1]} (arc-length fractions) with the lateral modifiers in a stable frame;
 * {@link #strand} and {@link #branch} derive the secondary polylines from the last main evaluation.
 *
 * <p>Every output point is {@code x, y, z, packed}, where {@link #pack} stores the width multiplier and the
 * arc-length fraction of the full path in one exactly representable float (see {@code beams.fsh}). Every emitted value
 * is finite.
 */
public final class BeamPathMath {
    /** Entries of the arc-length table of a curved base shape. */
    public static final int TABLE = 48;
    /** Floats per output point. */
    public static final int STRIDE = 4;

    private final double[] tx = new double[TABLE + BeamPath.MAX_VIA + 2], ty = new double[tx.length], tz = new double[tx.length],
        tl = new double[tx.length];
    private int tn;
    private double length, turn;
    private double refX, refY = 1, refZ;
    // Last main evaluation: positions (without packing), frames and fractions.
    private final double[] mx = new double[BeamPath.MAX_POINTS], my = new double[BeamPath.MAX_POINTS], mz = new double[BeamPath.MAX_POINTS],
        nx = new double[BeamPath.MAX_POINTS], ny = new double[BeamPath.MAX_POINTS], nz = new double[BeamPath.MAX_POINTS],
        bx = new double[BeamPath.MAX_POINTS], by = new double[BeamPath.MAX_POINTS], bz = new double[BeamPath.MAX_POINTS],
        ms = new double[BeamPath.MAX_POINTS], mt = new double[BeamPath.MAX_POINTS * 3];
    private final double[] mw = new double[BeamPath.MAX_POINTS];
    private int mn;
    private final double[] cx = new double[BeamPath.MAX_VIA + 2], cy = new double[cx.length], cz = new double[cx.length];
    private final double[] tmp = new double[3], tan = new double[3];

    /** Full length of the base shape of the last {@link #control} call, blocks. */
    public double length() { return length; }
    /** Total turning of the base shape, radians (curvature estimate for tessellation). */
    public double turn() { return turn; }
    /** Points of the last main evaluation. */
    public int mainPoints() { return mn; }

    // ------------------------------------------------------------------------------------------------ base shape

    /**
     * Builds the base shape from {@code count} (>= 2) control points (start, via..., end) packed as {@code xyz} in
     * {@code points}. {@code bendUp}/{@code bendSide} are the arc bow (blocks, already scaled by the path amount);
     * {@code fallback} (xyz, any length) replaces the world up for a near-vertical chord.
     */
    public void control(BeamPath.Kind kind, double[] points, int count, double bendUp, double bendSide, double[] fallback) {
        int c = Math.clamp(count, 2, cx.length);
        for (int i = 0; i < c; i++) { cx[i] = finite(points[i * 3]); cy[i] = finite(points[i * 3 + 1]); cz[i] = finite(points[i * 3 + 2]); }
        // Reference "up" for frames and the arc bow: world up made perpendicular to the chord; for a near-vertical
        // chord the fallback (instance forward), else +x. Chosen once per beam so frames do not swim along the path.
        double dx = cx[c - 1] - cx[0], dy = cy[c - 1] - cy[0], dz = cz[c - 1] - cz[0];
        double dl = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dl > 1e-9) { dx /= dl; dy /= dl; dz /= dl; } else { dx = 0; dy = 0; dz = 1; }
        refX = 0; refY = 1; refZ = 0;
        if (Math.abs(dy) > .95) {
            double fx = fallback == null ? 1 : fallback[0], fy = fallback == null ? 0 : fallback[1], fz = fallback == null ? 0 : fallback[2];
            double fd = fx * dx + fy * dy + fz * dz;
            fx -= dx * fd; fy -= dy * fd; fz -= dz * fd;
            double fl = Math.sqrt(fx * fx + fy * fy + fz * fz);
            if (fl < 1e-6) { fx = 1; fy = 0; fz = 0; fd = dx; fx -= dx * fd; fy -= dy * fd; fz -= dz * fd; fl = Math.sqrt(fx * fx + fy * fy + fz * fz); }
            if (fl < 1e-6) { fx = 0; fy = 0; fz = 1; fl = 1; }
            refX = fx / fl; refY = fy / fl; refZ = fz / fl;
        }
        tn = 0;
        switch (kind) {
            case STRAIGHT -> { add(cx[0], cy[0], cz[0]); add(cx[c - 1], cy[c - 1], cz[c - 1]); }
            case SEGMENTED -> { for (int i = 0; i < c; i++) add(cx[i], cy[i], cz[i]); }
            case SPLINE -> {
                int spans = c - 1;
                int per = Math.max(2, TABLE / spans);
                double[] out = tmp;
                for (int i = 0; i < spans; i++) {
                    int a = Math.max(0, i - 1), d = Math.min(c - 1, i + 2);
                    for (int j = 0; j < per; j++) {
                        if (tn >= TABLE - 1) break;
                        TrailMesher.catmullPoint(cx, cy, cz, a, i, i + 1, d, j / (double) per, out);
                        add(out[0], out[1], out[2]);
                    }
                }
                add(cx[c - 1], cy[c - 1], cz[c - 1]);
            }
            case ARC -> {
                // Up: the reference made perpendicular to the chord; side: chord × up. Quadratic Bézier whose middle
                // sits at the bow: control point = mid + 2 × bow.
                double ux = refX, uy = refY, uz = refZ;
                double ud = ux * dx + uy * dy + uz * dz;
                ux -= dx * ud; uy -= dy * ud; uz -= dz * ud;
                double ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
                if (ul > 1e-9) { ux /= ul; uy /= ul; uz /= ul; }
                double sx = dy * uz - dz * uy, sy = dz * ux - dx * uz, sz = dx * uy - dy * ux;
                double px = (cx[0] + cx[c - 1]) * .5 + 2 * (ux * bendUp + sx * bendSide);
                double py = (cy[0] + cy[c - 1]) * .5 + 2 * (uy * bendUp + sy * bendSide);
                double pz = (cz[0] + cz[c - 1]) * .5 + 2 * (uz * bendUp + sz * bendSide);
                int m = 32;
                for (int i = 0; i <= m; i++) {
                    double t = i / (double) m, a = (1 - t) * (1 - t), b = 2 * t * (1 - t), e = t * t;
                    add(a * cx[0] + b * px + e * cx[c - 1], a * cy[0] + b * py + e * cy[c - 1], a * cz[0] + b * pz + e * cz[c - 1]);
                }
            }
        }
        if (tn < 2) { tn = 0; add(cx[0], cy[0], cz[0]); add(cx[c - 1], cy[c - 1], cz[c - 1]); }
        tl[0] = 0;
        turn = 0;
        for (int i = 1; i < tn; i++) {
            tl[i] = tl[i - 1] + Math.sqrt(d2(tx[i], ty[i], tz[i], tx[i - 1], ty[i - 1], tz[i - 1]));
            if (i >= 2) turn += angle(tx[i - 1] - tx[i - 2], ty[i - 1] - ty[i - 2], tz[i - 1] - tz[i - 2],
                tx[i] - tx[i - 1], ty[i] - ty[i - 1], tz[i] - tz[i - 1]);
        }
        length = tl[tn - 1];
    }

    private void add(double x, double y, double z) {
        if (tn >= tx.length) return;
        tx[tn] = x; ty[tn] = y; tz[tn] = z; tn++;
    }

    /** Base point at arc-length fraction {@code s} (0..1) into {@code out}. */
    public void base(double s, double[] out) {
        double target = Math.clamp(s, 0, 1) * length;
        int i = 1;
        while (i < tn - 1 && tl[i] < target) i++;
        double seg = tl[i] - tl[i - 1];
        double f = seg < 1e-12 ? 0 : (target - tl[i - 1]) / seg;
        out[0] = lerp(tx[i - 1], tx[i], f); out[1] = lerp(ty[i - 1], ty[i], f); out[2] = lerp(tz[i - 1], tz[i], f);
    }

    /** Unit tangent at {@code s} (central difference over 2% of the length, one-sided at the ends). */
    public void tangent(double s, double[] out) {
        double e = .02;
        double a = Math.max(0, s - e), b = Math.min(1, s + e);
        base(a, tmp);
        double ax = tmp[0], ay = tmp[1], az = tmp[2];
        base(b, tmp);
        double x = tmp[0] - ax, y = tmp[1] - ay, z = tmp[2] - az, l = Math.sqrt(x * x + y * y + z * z);
        if (l < 1e-12) {
            x = tx[tn - 1] - tx[0]; y = ty[tn - 1] - ty[0]; z = tz[tn - 1] - tz[0];
            l = Math.sqrt(x * x + y * y + z * z);
            if (l < 1e-12) { x = 0; y = 0; z = 1; l = 1; }
        }
        out[0] = x / l; out[1] = y / l; out[2] = z / l;
    }

    // ------------------------------------------------------------------------------------------------ tessellation

    /** Most points of one drawn path per quality profile (LOW 12, BALANCED 20, HIGH 28, ULTRA and others 32). */
    public static int qualityCap(String profile) {
        return switch (profile) {
            case "LOW" -> 12;
            case "BALANCED" -> 20;
            case "HIGH" -> 28;
            default -> BeamPath.MAX_POINTS;
        };
    }

    /** Path points of every advanced beam of one frame per quality profile (shared, HERO effects first). */
    public static int pointBudget(String profile) {
        return switch (profile) {
            case "LOW" -> 160;
            case "BALANCED" -> 640;
            case "HIGH" -> 1536;
            case "ULTRA" -> 2560;
            default -> 4096;
        };
    }

    /** Strands drawn per beam: LOW at most 1, BALANCED half (rounded up), the others all. */
    public static int strandsAllowed(String profile, int count) {
        return switch (profile) {
            case "LOW" -> Math.min(count, 1);
            case "BALANCED" -> (count + 1) / 2;
            default -> count;
        };
    }

    /** Branches drawn per beam: LOW none, BALANCED half (rounded up), the others all. */
    public static int branchesAllowed(String profile, int count) {
        return switch (profile) {
            case "LOW" -> 0;
            case "BALANCED" -> (count + 1) / 2;
            default -> count;
        };
    }

    /**
     * One advanced beam asking for rows, in priority order (HERO effects first, as kept by the beams cap).
     *
     * @param points   points the main path wants (adaptive)
     * @param minimum  fewest points that keep its silhouette (2 straight, 4 curved)
     * @param strands  strands allowed on this profile
     * @param branches branches allowed on this profile (0 without growth)
     */
    public record Request(int points, int minimum, int strands, int branches) {}

    /**
     * Admission of one frame: points per primary (0 = no row), strands and branches admitted per primary, rows used,
     * points used, primaries scaled down and secondaries dropped.
     */
    public record Plan(int[] points, int[] strands, int[] branches, int rows, int total, int scaled, int dropped) {}

    /**
     * Admits the path rows of a frame: primaries first, in order, up to {@code rowCap} rows; when their points exceed
     * {@code budget} every primary is scaled down proportionally, never below its minimum (the primary silhouette
     * stays); then strands and branches, primary by primary in the same order, while rows and points remain (a strand
     * costs the points of its primary, a branch {@value BeamPath#BRANCH_POINTS}).
     */
    public static Plan plan(java.util.List<Request> requests, int rowCap, int budget) {
        int n = requests.size();
        int[] pts = new int[n], st = new int[n], br = new int[n];
        int rows = Math.min(n, Math.max(0, rowCap));
        int want = 0;
        for (int i = 0; i < rows; i++) want += requests.get(i).points();
        int scaled = 0, dropped = 0;
        double f = want > budget && want > 0 ? budget / (double) want : 1;
        int total = 0;
        for (int i = 0; i < rows; i++) {
            Request r = requests.get(i);
            int p = r.points();
            if (f < 1) {
                p = Math.max(Math.min(r.minimum(), r.points()), (int) Math.floor(r.points() * f));
                if (p < r.points()) scaled++;
            }
            pts[i] = p;
            total += p;
        }
        int left = budget - total;
        int primaries = rows;
        for (int i = 0; i < primaries; i++) {
            Request r = requests.get(i);
            for (int k = 0; k < r.strands(); k++) {
                if (rows >= rowCap || left < pts[i]) { dropped += r.strands() - k; break; }
                st[i]++; rows++; left -= pts[i]; total += pts[i];
            }
            for (int k = 0; k < r.branches(); k++) {
                if (rows >= rowCap || left < BeamPath.BRANCH_POINTS) { dropped += r.branches() - k; break; }
                br[i]++; rows++; left -= BeamPath.BRANCH_POINTS; total += BeamPath.BRANCH_POINTS;
            }
        }
        for (int i = Math.min(n, Math.max(0, rowCap)); i < n; i++) dropped += requests.get(i).strands() + requests.get(i).branches();
        return new Plan(pts, st, br, rows, total, scaled, dropped);
    }

    /**
     * Points for the main path of the last {@link #control} call: what the shape needs (corners, curvature, helix
     * turns, waves, jitter cells, strand twist), capped by the request, the quality profile and the projected size
     * ({@code pixels} the drawn span covers on screen; one point per 6 pixels, at least 6). {@code span} is the drawn
     * fraction, {@code amount} the path amount, {@code wave*}/{@code noise} the beam's own lateral motion.
     */
    public int adaptivePoints(BeamPath path, int controlCount, double span, float amount, float waveAmplitude,
                              float waveLength, float noise, double pixels, String profile) {
        double L = length * Math.clamp(span, 0, 1);
        boolean lateral = amount > 0 && (path.modified() || waveAmplitude > 0 || noise > 0);
        int cap = Math.min(path.segments(), qualityCap(profile));
        int cover = (int) Math.max(6, Math.ceil(pixels / 6));
        if (path.kind() == BeamPath.Kind.SEGMENTED && !lateral && path.strands() == 0)
            return Math.clamp(controlCount, 2, BeamPath.MAX_POINTS); // exact corners
        if (path.kind() == BeamPath.Kind.STRAIGHT && !lateral && path.strands() == 0) return 2;
        double need = 2;
        if (path.kind() != BeamPath.Kind.STRAIGHT) need = Math.max(need, Math.ceil(turn * span / Math.toRadians(9)) + 2);
        if (path.kind() == BeamPath.Kind.SPLINE) need = Math.max(need, (controlCount - 1) * 3 * span + 2);
        if (amount > 0) {
            if (path.helixRadius() > 0) need = Math.max(need, path.helixTurns() * span * 10 + 2);
            if (path.oscillationAmplitude() > 0) need = Math.max(need, L / path.oscillationWavelength() * 8 + 2);
            if (path.jitter() > 0) need = Math.max(need, L / path.jitterCell() + 2);
            if (waveAmplitude > 0) need = Math.max(need, L / Math.max(waveLength, .25f) * 8 + 2);
            if (noise > 0) need = Math.max(need, L * 1.4 + 2);
        }
        if (path.strands() > 0) need = Math.max(need, Math.abs(path.strandTwist()) * span * 8 + 2);
        int n = (int) Math.ceil(need);
        return Math.clamp(n, 2, Math.max(2, Math.min(cap, cover)));
    }

    // ------------------------------------------------------------------------------------------------ evaluation

    /**
     * Inputs of one evaluation: the beam's lateral motion and clock. Mutable and reused by the caller.
     */
    public static final class Motion {
        /** Path amount (scales every lateral modifier), 0..4. */
        public float amount = 1;
        /** Beam wave: amplitude, wavelength (blocks), travel (blocks: age ticks × speed). */
        public float waveAmplitude, waveLength = 4, waveTravel;
        /** Beam noise amplitude, blocks. */
        public float noise;
        /** Real age of the instance, ticks (partial included). */
        public double ticks;
        /** Seed of the beam (instance seed and index), any value. */
        public double seed;
    }

    /**
     * Evaluates the main path over the arc-length span {@code [s0, s1]} with {@code n} (2..{@value BeamPath#MAX_POINTS})
     * points into {@code out} ({@value #STRIDE} floats each from {@code offset}); returns the points written.
     */
    public int main(BeamPath path, Motion m, double s0, double s1, int n, float[] out, int offset) {
        int count = Math.clamp(n, 2, BeamPath.MAX_POINTS);
        double a = Math.clamp(s0, 0, 1), b = Math.clamp(s1, a, 1);
        double L = Math.max(length, 1e-6);
        double attach = Math.min(2, .25 * L);
        double seconds = m.ticks / 20.0;
        double amount = m.amount;
        // Exact corners of an unmodified polyline: the control points inside the span, plus the span ends.
        boolean corners = path.kind() == BeamPath.Kind.SEGMENTED && !(amount > 0 && (path.modified() || m.waveAmplitude > 0 || m.noise > 0))
            && path.strands() == 0;
        double[] ss = sScratch;
        int k = 0;
        if (corners) {
            ss[k++] = a;
            for (int i = 1; i < tn - 1 && k < count - 1; i++) {
                double f = tl[i] / L;
                if (f > a + 1e-6 && f < b - 1e-6) ss[k++] = f;
            }
            ss[k++] = b;
        } else {
            for (int i = 0; i < count; i++) ss[k++] = a + (b - a) * i / (count - 1.0);
        }
        long slot = path.jitterRate() > 0 ? (long) Math.floor(seconds * path.jitterRate()) : 0;
        double prevNx = Double.NaN, prevNy = 0, prevNz = 0;
        for (int i = 0; i < k; i++) {
            double s = ss[i];
            base(s, tmp);
            double px = tmp[0], py = tmp[1], pz = tmp[2];
            tangent(s, tan);
            double ttx = tan[0], tty = tan[1], ttz = tan[2];
            // Frame: the reference made perpendicular to the tangent; carried over where they become parallel.
            double d = refX * ttx + refY * tty + refZ * ttz;
            double ox = refX - ttx * d, oy = refY - tty * d, oz = refZ - ttz * d;
            double ol = Math.sqrt(ox * ox + oy * oy + oz * oz);
            if (ol < 1e-3 && !Double.isNaN(prevNx)) {
                double pd = prevNx * ttx + prevNy * tty + prevNz * ttz;
                ox = prevNx - ttx * pd; oy = prevNy - tty * pd; oz = prevNz - ttz * pd;
                ol = Math.sqrt(ox * ox + oy * oy + oz * oz);
            }
            if (ol < 1e-9) { double[] q = TrailHistory.anyPerpendicular(ttx, tty, ttz); ox = q[0]; oy = q[1]; oz = q[2]; ol = TrailHistory.len(q); }
            ox /= ol; oy /= ol; oz /= ol;
            prevNx = ox; prevNy = oy; prevNz = oz;
            double qx = tty * oz - ttz * oy, qy = ttz * ox - ttx * oz, qz = ttx * oy - tty * ox;
            double along = s * L;
            double env = smooth(Math.min(along, L - along) / Math.max(attach, 1e-6));
            double offN = 0, offB = 0;
            if (amount > 0 && env > 0) {
                if (path.helixRadius() > 0) {
                    double th = 2 * Math.PI * (path.helixTurns() * s + path.helixSpeed() * seconds);
                    offN += path.helixRadius() * Math.cos(th);
                    offB += path.helixRadius() * Math.sin(th);
                }
                if (path.oscillationAmplitude() > 0)
                    offN += path.oscillationAmplitude() * Math.sin(2 * Math.PI * (along - path.oscillationSpeed() * m.ticks) / path.oscillationWavelength());
                if (m.waveAmplitude > 0)
                    offB += m.waveAmplitude * Math.sin(2 * Math.PI * (along - m.waveTravel) / Math.max(m.waveLength, .25f));
                if (m.noise > 0) offB += m.noise * (valueNoise(along * .7, seconds * 3, m.seed) * 2 - 1);
                if (path.jitter() > 0) {
                    double cell = path.jitterCell();
                    double f = along / cell;
                    long c0 = (long) Math.floor(f);
                    double t = f - c0;
                    long nodes = Math.max(1, (long) Math.ceil(L / cell));
                    double j0n = c0 <= 0 || c0 >= nodes ? 0 : hash(m.seed, c0, slot, 1), j1n = c0 + 1 >= nodes ? 0 : hash(m.seed, c0 + 1, slot, 1);
                    double j0b = c0 <= 0 || c0 >= nodes ? 0 : hash(m.seed, c0, slot, 2), j1b = c0 + 1 >= nodes ? 0 : hash(m.seed, c0 + 1, slot, 2);
                    offN += path.jitter() * lerp(j0n, j1n, t);
                    offB += path.jitter() * lerp(j0b, j1b, t);
                }
                offN *= amount * env; offB *= amount * env;
            }
            double x = px + ox * offN + qx * offB, y = py + oy * offN + qy * offB, z = pz + oz * offN + qz * offB;
            double w = path.taper() == null ? 1 : Math.clamp(path.taper().at((float) s), 0f, 8f);
            mx[i] = x; my[i] = y; mz[i] = z; nx[i] = ox; ny[i] = oy; nz[i] = oz; bx[i] = qx; by[i] = qy; bz[i] = qz;
            ms[i] = s; mw[i] = w; mt[i * 3] = ttx; mt[i * 3 + 1] = tty; mt[i * 3 + 2] = ttz;
            int o = offset + i * STRIDE;
            out[o] = (float) x; out[o + 1] = (float) y; out[o + 2] = (float) z; out[o + 3] = pack(w, s);
        }
        mn = k;
        return k;
    }
    private final double[] sScratch = new double[BeamPath.MAX_POINTS];

    /**
     * Strand {@code index} of {@code count} around the last main evaluation (same points): radius × {@code spread}
     * blocks, twisting and turning with the clock, attached at both ends. Returns the points written.
     */
    public int strand(BeamPath path, int index, int count, float spread, double ticks, float[] out, int offset) {
        double L = Math.max(length, 1e-6), attach = Math.min(2, .25 * L);
        double r = path.strandRadius() * spread;
        double phase0 = index / (double) Math.max(1, count);
        for (int i = 0; i < mn; i++) {
            double s = ms[i];
            double along = s * L;
            double env = smooth(Math.min(along, L - along) / Math.max(attach, 1e-6));
            double th = 2 * Math.PI * (path.strandTwist() * s + path.strandSpeed() * ticks / 20.0 + phase0);
            double c = Math.cos(th) * r * env, sn = Math.sin(th) * r * env;
            int o = offset + i * STRIDE;
            out[o] = (float) (mx[i] + nx[i] * c + bx[i] * sn);
            out[o + 1] = (float) (my[i] + ny[i] * c + by[i] * sn);
            out[o + 2] = (float) (mz[i] + nz[i] * c + bz[i] * sn);
            out[o + 3] = pack(mw[i], s);
        }
        return mn;
    }

    /**
     * Branch {@code index} forking off the last main evaluation: a jagged polyline of {@value BeamPath#BRANCH_POINTS}
     * points that narrows to a tip, its origin, direction and shape rerolled {@code rate} times per second. Returns the
     * points written, or 0 when the branch would start outside the drawn span or has no length.
     */
    public int branch(BeamPath path, int index, float growth, double ticks, double seed, float[] out, int offset) {
        if (mn < 2 || growth <= 0 || path.branchLength() <= 0) return 0;
        long slot = path.branchRate() > 0 ? (long) Math.floor(ticks / 20.0 * path.branchRate()) : 0;
        double u = (hash(seed, index, slot, 11) + 1) * .5;               // 0..1
        double s = .12 + .76 * u;                                         // origin on the full path
        if (s < ms[0] || s > ms[mn - 1]) return 0;
        int j = 0;
        while (j < mn - 2 && ms[j + 1] < s) j++;
        double f = ms[j + 1] - ms[j] < 1e-9 ? 0 : (s - ms[j]) / (ms[j + 1] - ms[j]);
        double ox = lerp(mx[j], mx[j + 1], f), oy = lerp(my[j], my[j + 1], f), oz = lerp(mz[j], mz[j + 1], f);
        double ttx = mt[j * 3], tty = mt[j * 3 + 1], ttz = mt[j * 3 + 2];
        double psi = Math.PI * (hash(seed, index, slot, 12) + 1);
        double ang = Math.toRadians(path.branchAngle()) * (.6 + .4 * (hash(seed, index, slot, 13) + 1) * .5);
        double sideX = nx[j] * Math.cos(psi) + bx[j] * Math.sin(psi), sideY = ny[j] * Math.cos(psi) + by[j] * Math.sin(psi),
            sideZ = nz[j] * Math.cos(psi) + bz[j] * Math.sin(psi);
        double dx = ttx * Math.cos(ang) + sideX * Math.sin(ang), dy = tty * Math.cos(ang) + sideY * Math.sin(ang),
            dz = ttz * Math.cos(ang) + sideZ * Math.sin(ang);
        double len = path.branchLength() * growth * (.55 + .45 * (hash(seed, index, slot, 14) + 1) * .5);
        if (len < 1e-3) return 0;
        double w0 = mw[j] + (mw[j + 1] - mw[j]) * f;
        int pts = BeamPath.BRANCH_POINTS;
        for (int i = 0; i < pts; i++) {
            double t = i / (pts - 1.0);
            double jag = i == 0 ? 0 : len * .16 * (1 - .5 * t);
            double jn = hash(seed, index * 16 + i, slot, 15) * jag, jb = hash(seed, index * 16 + i, slot, 16) * jag;
            double x = ox + dx * len * t + nx[j] * jn + bx[j] * jb;
            double y = oy + dy * len * t + ny[j] * jn + by[j] * jb;
            double z = oz + dz * len * t + nz[j] * jn + bz[j] * jb;
            int o = offset + i * STRIDE;
            out[o] = (float) x; out[o + 1] = (float) y; out[o + 2] = (float) z;
            out[o + 3] = pack(w0 * (1 - .85 * t), s);
        }
        return pts;
    }

    // ------------------------------------------------------------------------------------------------ helpers

    /**
     * Packs a width multiplier (0..8, steps of 1/256) and an arc-length fraction (0..1, steps of 1/4095) into one float
     * that is exact in single precision: {@code round(w × 256) × 4096 + round(s × 4095)}.
     */
    public static float pack(double width, double s) {
        int w = (int) Math.round(Math.clamp(Double.isFinite(width) ? width : 1, 0, 8) * 256);
        int f = (int) Math.round(Math.clamp(Double.isFinite(s) ? s : 0, 0, 1) * 4095);
        return w * 4096f + f;
    }

    /** Width multiplier of a {@link #pack packed} value. */
    public static float unpackWidth(float packed) { return (float) Math.floor(packed / 4096f) / 256f; }

    /** Arc-length fraction of a {@link #pack packed} value. */
    public static float unpackFraction(float packed) { return (packed - (float) Math.floor(packed / 4096f) * 4096f) / 4095f; }

    /**
     * Conservative bounding sphere of {@code n} output points plus {@code reach} blocks: {@code out} = center xyz,
     * radius.
     */
    public static void bounds(float[] pts, int offset, int n, double reach, double[] out) {
        double x0 = Double.POSITIVE_INFINITY, y0 = x0, z0 = x0, x1 = Double.NEGATIVE_INFINITY, y1 = x1, z1 = x1;
        for (int i = 0; i < n; i++) {
            int o = offset + i * STRIDE;
            x0 = Math.min(x0, pts[o]); y0 = Math.min(y0, pts[o + 1]); z0 = Math.min(z0, pts[o + 2]);
            x1 = Math.max(x1, pts[o]); y1 = Math.max(y1, pts[o + 1]); z1 = Math.max(z1, pts[o + 2]);
        }
        if (n <= 0) { out[0] = out[1] = out[2] = out[3] = 0; return; }
        out[0] = (x0 + x1) * .5; out[1] = (y0 + y1) * .5; out[2] = (z0 + z1) * .5;
        out[3] = Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0)) * .5 + Math.max(0, reach);
    }

    /** Deterministic hash of (seed, a, b, c) to -1..1. */
    public static double hash(double seed, long a, long b, long c) {
        long h = Double.doubleToLongBits(seed) * 0x9E3779B97F4A7C15L;
        h ^= a * 0xBF58476D1CE4E5B9L; h = Long.rotateLeft(h, 27);
        h ^= b * 0x94D049BB133111EBL; h = Long.rotateLeft(h, 31);
        h ^= c * 0xD6E8FEB86659FD93L;
        h ^= h >>> 33; h *= 0xFF51AFD7ED558CCDL; h ^= h >>> 33; h *= 0xC4CEB9FE1A85EC53L; h ^= h >>> 33;
        return ((h >>> 11) * 0x1.0p-53) * 2 - 1;
    }

    private static double valueNoise(double x, double y, double seed) {
        long xi = (long) Math.floor(x), yi = (long) Math.floor(y);
        double fx = x - xi, fy = y - yi;
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy);
        double a = hash(seed, xi, yi, 7), b = hash(seed, xi + 1, yi, 7), c = hash(seed, xi, yi + 1, 7), d = hash(seed, xi + 1, yi + 1, 7);
        return (lerp(lerp(a, b, fx), lerp(c, d, fx), fy) + 1) * .5;
    }

    private static double smooth(double x) {
        double t = Math.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double angle(double ax, double ay, double az, double bx, double by, double bz) {
        double l = Math.sqrt((ax * ax + ay * ay + az * az) * (bx * bx + by * by + bz * bz));
        if (l < 1e-18) return 0;
        return Math.acos(Math.clamp((ax * bx + ay * by + az * bz) / l, -1, 1));
    }

    private static double finite(double v) { return Double.isFinite(v) ? v : 0; }
    private static double lerp(double a, double b, double f) { return a + (b - a) * f; }
    private static double d2(double ax, double ay, double az, double bx, double by, double bz) {
        double x = ax - bx, y = ay - by, z = az - bz;
        return x * x + y * y + z * z;
    }
}
