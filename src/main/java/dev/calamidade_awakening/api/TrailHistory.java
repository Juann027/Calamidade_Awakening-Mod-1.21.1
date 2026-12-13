package dev.calamidade_awakening.api;

/**
 * World-space history of one trail emitter (0.16.0). Pure, no Minecraft: a fixed-capacity ring of committed samples
 * plus an uncommitted live head (the current position), all in primitive arrays allocated once. Each sample holds
 * its time (ticks, game clock with partial), edge A (motion: the point; sweep: the base), edge B (sweep: the tip;
 * motion with a transported frame: the stored side vector), the odometer (blocks travelled, for stable texture
 * coordinates) and a cut flag (the sample starts a new strip: never joined to the previous one).
 *
 * <p>Emission ({@link #offer}) commits a sample when the point moved {@code minDistance}, when {@code interval}
 * ticks passed while moving, or early when the direction (or, for sweeps, the span) turned more than the adaptive
 * angle. A jump longer than {@code breakDistance}, or faster than {@code breakSpeed} blocks per tick, never joins:
 * the new position starts a new strip (teleport, respawn, large correction). {@link #interrupt} does the same for a
 * lost anchor or a dimension change. {@link #expire} drops samples older than the lifetime, keeping one older sample
 * as the anchor of the interpolated tail so the tail recedes smoothly instead of popping.
 */
public final class TrailHistory {
    /** Sampling and discontinuity rules (blocks, ticks, radians). */
    public record Rules(double minDistance, double interval, double angle, double breakDistance, double breakSpeed,
                        boolean sweep, boolean transport, double axisX, double axisY, double axisZ) {
        /** Rules of a motion trail with a camera-facing or axis frame. */
        public static Rules motion(double minDistance, double interval, double angleDegrees, double breakDistance, double breakSpeed) {
            return new Rules(minDistance, interval, Math.toRadians(angleDegrees), breakDistance, breakSpeed, false, false, 0, 1, 0);
        }
    }

    private final int capacity;
    private final double[] t, ax, ay, az, bx, by, bz, odo;
    private final boolean[] cut;
    private int start, size;
    private boolean live;
    private double lt, lax, lay, laz, lbx, lby, lbz, lodo;
    private boolean pendingCut = true;
    /** Last offered position and time (for jump detection), valid when {@code hasLast}. */
    private boolean hasLast;
    private double pt, pax, pay, paz, pbx, pby, pbz;
    private int breaks;

    /** A history of {@code capacity} (2..1024) samples. */
    public TrailHistory(int capacity) {
        if (capacity < 2 || capacity > 1024) throw new IllegalArgumentException("capacity 2..1024");
        this.capacity = capacity;
        t = new double[capacity]; ax = new double[capacity]; ay = new double[capacity]; az = new double[capacity];
        bx = new double[capacity]; by = new double[capacity]; bz = new double[capacity]; odo = new double[capacity];
        cut = new boolean[capacity];
    }

    /** Capacity in committed samples. */
    public int capacity() { return capacity; }
    /** Committed samples. */
    public int committed() { return size; }
    /** Points to draw: the committed samples plus the live head when it differs from the last sample. */
    public int count() { return size + (live ? 1 : 0); }
    /** True when nothing is stored. */
    public boolean empty() { return size == 0 && !live; }
    /** Discontinuities detected so far (jumps, interruptions). */
    public int breaks() { return breaks; }

    /** Forgets everything (immediate clear). */
    public void clear() {
        start = size = 0;
        live = false;
        hasLast = false;
        pendingCut = true;
    }

    /** The next offered point starts a new strip (anchor lost, dimension change, entity replaced). */
    public void interrupt() {
        if (live) commitLive();
        live = false;
        hasLast = false;
        if (!pendingCut && size > 0) breaks++;
        pendingCut = true;
    }

    /** Subdivide sparse rig captures only after testing the entire observed jump. */
    public void sweepFrame(double time, double x, double y, double z, double u, double v, double w, Rules r) {
        double dt = time - pt;
        if (r.sweep && hasLast && size > 0 && dt > .25 && finite(x, y, z) && finite(u, v, w)
                && Double.isFinite(time) && !discontinuous(x, y, z, u, v, w, dt, r)) {
            int steps = (int) Math.min(8, Math.ceil(dt * 4));
            for (int remaining = steps; remaining > 1; remaining--) {
                // offer updates the previous position even when a sample stays uncommitted.
                offer(pt + (time - pt) / remaining, pax + (x - pax) / remaining, pay + (y - pay) / remaining,
                    paz + (z - paz) / remaining, pbx + (u - pbx) / remaining, pby + (v - pby) / remaining,
                    pbz + (w - pbz) / remaining, r);
            }
        }
        offer(time, x, y, z, u, v, w, r);
    }

    private boolean discontinuous(double x, double y, double z, double u, double v, double w, double dt, Rules r) {
        double jump = Math.sqrt(d2(x, y, z, pax, pay, paz));
        if (r.sweep) jump = Math.max(jump, Math.sqrt(d2(u, v, w, pbx, pby, pbz)));
        return jump > r.breakDistance || jump > .5 && jump > r.breakSpeed * Math.max(dt, .05);
    }

    /**
     * Offers the current position at {@code time}: edge A {@code (ax, ay, az)} and edge B {@code (bx, by, bz)} (sweeps;
     * ignored by motion trails without a transported frame). Returns true when a sample was committed.
     */
    public boolean offer(double time, double ax, double ay, double az, double bx, double by, double bz, Rules r) {
        if (!Double.isFinite(time) || !finite(ax, ay, az) || (r.sweep && !finite(bx, by, bz))) {
            interrupt();
            return false;
        }
        if (hasLast) {
            double dt = time - pt;
            if (dt < -1e-6 || discontinuous(ax, ay, az, bx, by, bz, dt, r)) interrupt();
        }
        hasLast = true;
        pt = time; pax = ax; pay = ay; paz = az; pbx = bx; pby = by; pbz = bz;
        if (size == 0 || pendingCut) {
            double o = size == 0 ? 0 : odo[index(size - 1)];
            double[] side = r.transport ? seedSide(r, null) : null;
            push(time, ax, ay, az, side != null ? side[0] : bx, side != null ? side[1] : by, side != null ? side[2] : bz, o, true);
            pendingCut = false;
            live = false;
            return true;
        }
        int last = index(size - 1);
        double mx = r.sweep ? (ax + bx) * .5 : ax, my = r.sweep ? (ay + by) * .5 : ay, mz = r.sweep ? (az + bz) * .5 : az;
        double lmx = r.sweep ? (this.ax[last] + this.bx[last]) * .5 : this.ax[last];
        double lmy = r.sweep ? (this.ay[last] + this.by[last]) * .5 : this.ay[last];
        double lmz = r.sweep ? (this.az[last] + this.bz[last]) * .5 : this.az[last];
        double moved = Math.sqrt(d2(ax, ay, az, this.ax[last], this.ay[last], this.az[last]));
        if (r.sweep) moved = Math.max(moved, Math.sqrt(d2(bx, by, bz, this.bx[last], this.by[last], this.bz[last])));
        double travel = Math.sqrt(d2(mx, my, mz, lmx, lmy, lmz));
        double odometer = odo[last] + travel;
        boolean commit = moved >= r.minDistance
            || (r.interval > 0 && time - t[last] >= r.interval && moved > 1e-4);
        if (!commit && r.angle > 0 && moved >= r.minDistance * .2 && size >= 2 && !cut[last]) {
            int prev = index(size - 2);
            double turn = angle(this.ax[last] - this.ax[prev], this.ay[last] - this.ay[prev], this.az[last] - this.az[prev],
                ax - this.ax[last], ay - this.ay[last], az - this.az[last]);
            if (r.sweep) turn = Math.max(turn, angle(this.bx[last] - this.ax[last], this.by[last] - this.ay[last],
                this.bz[last] - this.az[last], bx - ax, by - ay, bz - az));
            commit = turn >= r.angle;
        }
        double sbx = bx, sby = by, sbz = bz;
        if (r.transport) {
            double[] side = transported(r, last, ax - this.ax[last], ay - this.ay[last], az - this.az[last]);
            sbx = side[0]; sby = side[1]; sbz = side[2];
        }
        if (commit) {
            push(time, ax, ay, az, sbx, sby, sbz, odometer, false);
            live = false;
            return true;
        }
        live = moved > 1e-6 || r.sweep && moved > 0;
        if (live) {
            lt = time; lax = ax; lay = ay; laz = az; lbx = sbx; lby = sby; lbz = sbz; lodo = odometer;
        }
        return false;
    }

    /**
     * Drops samples older than {@code lifetime} ticks at {@code now}, keeping one older sample before the first young
     * one (the interpolated tail). Returns true when the history became empty.
     */
    public boolean expire(double now, double lifetime) {
        double limit = now - lifetime;
        // Drop the oldest while the sample after it is already at or past the limit, or it starts a new strip of its own.
        while (size >= 2) {
            int second = index(1);
            if (t[second] <= limit || (cut[second] && t[index(0)] <= limit)) { start = (start + 1) % capacity; size--; }
            else break;
        }
        if (size == 1 && !live && t[index(0)] <= limit) { start = size = 0; }
        if (size == 0 && live && lt <= limit) live = false;
        if (size > 0) cut[index(0)] = true;
        return empty();
    }

    /** Time of point {@code i} (0 = oldest; {@code count() - 1} may be the live head). */
    public double time(int i) { return i == size ? lt : t[index(i)]; }
    /** Edge A x of point {@code i}. */
    public double ax(int i) { return i == size ? lax : ax[index(i)]; }
    /** Edge A y of point {@code i}. */
    public double ay(int i) { return i == size ? lay : ay[index(i)]; }
    /** Edge A z of point {@code i}. */
    public double az(int i) { return i == size ? laz : az[index(i)]; }
    /** Edge B (or stored side) x of point {@code i}. */
    public double bx(int i) { return i == size ? lbx : bx[index(i)]; }
    /** Edge B (or stored side) y of point {@code i}. */
    public double by(int i) { return i == size ? lby : by[index(i)]; }
    /** Edge B (or stored side) z of point {@code i}. */
    public double bz(int i) { return i == size ? lbz : bz[index(i)]; }
    /** Odometer of point {@code i}, blocks. */
    public double odometer(int i) { return i == size ? lodo : odo[index(i)]; }
    /** True when point {@code i} starts a new strip (not joined to {@code i - 1}). */
    public boolean cut(int i) { return i == 0 || (i < size && cut[index(i)]); }

    /** Axis-aligned bounds of every stored point (both edges for sweeps) into {@code out[6]}; false when empty. */
    public boolean bounds(boolean sweep, double[] out) {
        int n = count();
        if (n == 0) return false;
        out[0] = out[1] = out[2] = Double.POSITIVE_INFINITY;
        out[3] = out[4] = out[5] = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            include(out, ax(i), ay(i), az(i));
            if (sweep) include(out, bx(i), by(i), bz(i));
        }
        return true;
    }

    /** (0.16.1) Longest base-to-tip span of the stored samples (sweeps; 0 when empty), blocks. */
    public double maxSpan() {
        double m = 0;
        for (int i = 0, n = count(); i < n; i++) {
            double x = bx(i) - ax(i), y = by(i) - ay(i), z = bz(i) - az(i);
            m = Math.max(m, x * x + y * y + z * z);
        }
        return Math.sqrt(m);
    }

    private static void include(double[] o, double x, double y, double z) {
        o[0] = Math.min(o[0], x); o[1] = Math.min(o[1], y); o[2] = Math.min(o[2], z);
        o[3] = Math.max(o[3], x); o[4] = Math.max(o[4], y); o[5] = Math.max(o[5], z);
    }

    private void commitLive() {
        if (!live) return;
        push(lt, lax, lay, laz, lbx, lby, lbz, lodo, false);
        live = false;
    }

    private void push(double time, double x, double y, double z, double x2, double y2, double z2, double o, boolean c) {
        int i;
        if (size < capacity) { i = index(size); size++; }
        else { start = (start + 1) % capacity; i = index(size - 1); cut[index(0)] = true; }
        t[i] = time; ax[i] = x; ay[i] = y; az[i] = z; bx[i] = x2; by[i] = y2; bz[i] = z2; odo[i] = o; cut[i] = c;
    }

    private int index(int i) { return (start + i) % capacity; }

    /** Side seeded from the axis for a new strip: perpendicular to the axis (no tangent known yet). */
    private static double[] seedSide(Rules r, double[] tangent) {
        double tx = tangent == null ? 0 : tangent[0], ty = tangent == null ? 0 : tangent[1], tz = tangent == null ? 0 : tangent[2];
        double[] s = cross(tx, ty, tz, r.axisX, r.axisY, r.axisZ);
        if (len(s) < 1e-6) s = anyPerpendicular(r.axisX, r.axisY, r.axisZ);
        return normalize(s);
    }

    /** Parallel transport of the side of sample {@code last} onto the new tangent (no twist, no flip). */
    private double[] transported(Rules r, int last, double tx, double ty, double tz) {
        double tl = Math.sqrt(tx * tx + ty * ty + tz * tz);
        double sx = bx[last], sy = by[last], sz = bz[last];
        if (tl < 1e-9) return new double[] {sx, sy, sz};
        tx /= tl; ty /= tl; tz /= tl;
        if (cut[last] && (size < 2 || cut[last])) {
            // First segment of a strip: seed from tangent × axis so the band starts in the axis plane.
            double[] seed = cross(tx, ty, tz, r.axisX, r.axisY, r.axisZ);
            if (len(seed) > 1e-6) {
                seed = normalize(seed);
                bx[last] = seed[0]; by[last] = seed[1]; bz[last] = seed[2];
                return seed;
            }
        }
        double d = sx * tx + sy * ty + sz * tz;
        double[] s = {sx - tx * d, sy - ty * d, sz - tz * d};
        if (len(s) < 1e-6) s = anyPerpendicular(tx, ty, tz);
        return normalize(s);
    }

    static double angle(double ax, double ay, double az, double bx, double by, double bz) {
        double la = Math.sqrt(ax * ax + ay * ay + az * az), lb = Math.sqrt(bx * bx + by * by + bz * bz);
        if (la < 1e-9 || lb < 1e-9) return 0;
        double c = (ax * bx + ay * by + az * bz) / (la * lb);
        return Math.acos(Math.clamp(c, -1, 1));
    }

    static double[] cross(double ax, double ay, double az, double bx, double by, double bz) {
        return new double[] {ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx};
    }

    static double len(double[] v) { return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]); }

    static double[] normalize(double[] v) {
        double l = len(v);
        return l < 1e-12 ? new double[] {1, 0, 0} : new double[] {v[0] / l, v[1] / l, v[2] / l};
    }

    static double[] anyPerpendicular(double x, double y, double z) {
        return Math.abs(y) < .9 ? cross(x, y, z, 0, 1, 0) : cross(x, y, z, 1, 0, 0);
    }

    private static double d2(double ax, double ay, double az, double bx, double by, double bz) {
        double x = ax - bx, y = ay - by, z = az - bz;
        return x * x + y * y + z * z;
    }

    private static boolean finite(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }
}
