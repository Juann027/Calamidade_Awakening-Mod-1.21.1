package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.TerrainEdit;
import dev.calamidade_awakening.api.v1.TerrainPalette;
import dev.calamidade_awakening.api.v1.TerrainShape;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Section-classified planner of the Terrain API (0.16.6), the fast path behind {@link TerrainPlanner#plan}. Same rules
 * and same output as the dense reference ({@link TerrainPlanner#planReference}), entry by entry, but:
 * <ul>
 *   <li><b>Analytic section classification.</b> Each 16³ section of the bounding box is first tested against
 *   conservative analytic bounds of every primitive, in the instance frame: a section whose cells (and their face
 *   neighbours) cannot come within {@code thickness + roughness} blocks of any added primitive is <i>empty</i> (no
 *   entry, never scanned); a section whose cell centers all lie at least {@code roughness} blocks inside one added
 *   primitive, and outside every subtracted one, is <i>full</i> (every cell carved, never scanned). Only the other,
 *   <i>partial</i> sections evaluate the shape per cell. The bounds are exact for spheres, trenches and cylinders
 *   (exact signed distances of convex shapes) and conservative for craters (the depth profile's steepest slope bounds
 *   the normalized bowl distance; the bowl above a convex profile is convex), so a misclassification can only make a
 *   section partial, never change a result.</li>
 *   <li><b>No dense grid.</b> Classification bytes are kept only for partial sections (4 KiB each), so memory follows
 *   the surface of the shape, not its bounding box, and {@link TerrainPlanner#MAX_CELLS} limits the cells really
 *   evaluated instead of the box.</li>
 *   <li><b>Sorted without boxing.</b> Entries are produced per section in packed index order, so no per-section sort
 *   is needed.</li>
 * </ul>
 * Pure Java, no world reads; runs on the planner worker thread.
 */
final class TerrainFastPlanner {
    private static final byte EMPTY = 0, FULL = 1, PARTIAL = 2;
    /** Safety margin of the analytic tests, blocks (far above double rounding at world coordinates). */
    private static final double EPS = 1e-6;

    private TerrainFastPlanner() {}

    static TerrainPlan plan(TerrainPlanner.Request request) {
        return plan(request, TerrainPlanner.Parallel.SEQUENTIAL);
    }

    /**
     * 0.21.x: the three per-section passes (analytic classification, cell scan of partial sections, emission) run
     * through {@code parallel}. Each pass writes only the slots of its own sections ({@code state}, {@code cells},
     * {@code cls}, {@code emitted}) and reads the earlier passes' results, which {@link TerrainPlanner.Parallel} makes
     * visible when it returns; counts and bounds are kept per range and merged afterwards (sums, minima and maxima do not
     * depend on the order). The cell limit is checked between classification and scan, so a refused shape allocates no
     * cell arrays, and it throws the same exception as before for the same shapes.
     */
    static TerrainPlan plan(TerrainPlanner.Request request, TerrainPlanner.Parallel parallel) {
        TerrainEdit edit = request.edit();
        TerrainShape shape = edit.shape();
        TerrainPalette palette = edit.palette();
        Basis basis = Basis.of(request.yaw(), request.pitch());
        int t = palette == null ? 0 : edit.thickness();
        double amp = shape.roughness();
        double extent = shape.extent();
        double ox = request.ox(), oy = request.oy(), oz = request.oz();
        long seed = request.seed();
        int margin = t + 1;
        int x0 = (int) Math.floor(ox - extent) - margin, x1 = (int) Math.floor(ox + extent) + margin;
        int z0 = (int) Math.floor(oz - extent) - margin, z1 = (int) Math.floor(oz + extent) + margin;
        int y0 = Math.max(request.minY(), (int) Math.floor(oy - extent) - margin);
        int y1 = Math.min(request.maxY() - 1, (int) Math.floor(oy + extent) + margin);
        boolean grid = y1 >= y0;

        List<TerrainShape.Primitive> added = new ArrayList<>(), cuts = new ArrayList<>();
        for (TerrainShape.Primitive p : shape.primitives()) (p.subtract() ? cuts : added).add(p);
        double[][] addedNear = new double[added.size()][], cutNear = new double[cuts.size()][];
        for (int i = 0; i < added.size(); i++) addedNear[i] = within(added.get(i), t + amp);
        for (int i = 0; i < cuts.size(); i++) cutNear[i] = within(cuts.get(i), amp);

        // Sections of the grid: classification, and the per-cell classes of the partial ones.
        int sx0 = x0 >> 4, sy0 = y0 >> 4, sz0 = z0 >> 4;
        int nsx = (x1 >> 4) - sx0 + 1, nsy = grid ? (y1 >> 4) - sy0 + 1 : 0, nsz = (z1 >> 4) - sz0 + 1;
        Grid g = new Grid(x0, y0, z0, x1, y1, z1, sx0, sy0, sz0, nsx, nsy, nsz);
        int sectionCount = nsx * nsy * nsz;
        // Pass 1a: analytic classification of every section (no cell is evaluated).
        long[] cells = new long[sectionCount];
        parallel.forRanges(sectionCount, (from, to) -> {
            double[] box = new double[6];
            for (int s = from; s < to; s++) {
                int sx = s % nsx, sz = (s / nsx) % nsz, sy = s / (nsx * nsz);
                int bx0 = Math.max(x0, (sx0 + sx) << 4), bx1 = Math.min(x1, ((sx0 + sx) << 4) + 15);
                int by0 = Math.max(y0, (sy0 + sy) << 4), by1 = Math.min(y1, ((sy0 + sy) << 4) + 15);
                int bz0 = Math.max(z0, (sz0 + sz) << 4), bz1 = Math.min(z1, ((sz0 + sz) << 4) + 15);
                // Empty: no cell nor face neighbour can be within the shell distance of an added primitive.
                localBox(basis, bx0 - 1 + .5 - ox, by0 - 1 + .5 - oy, bz0 - 1 + .5 - oz,
                    bx1 + 1 + .5 - ox, by1 + 1 + .5 - oy, bz1 + 1 + .5 - oz, box);
                boolean near = false;
                for (double[] b : addedNear) near |= overlaps(box, b);
                if (!near) {
                    g.state[s] = EMPTY;
                    continue;
                }
                if (full(basis, added, cutNear, amp, bx0 + .5 - ox, by0 + .5 - oy, bz0 + .5 - oz,
                    bx1 + .5 - ox, by1 + .5 - oy, bz1 + .5 - oz, box)) {
                    g.state[s] = FULL;
                    continue;
                }
                g.state[s] = PARTIAL;
                cells[s] = (long) (bx1 - bx0 + 1) * (by1 - by0 + 1) * (bz1 - bz0 + 1);
            }
        });
        long scanned = 0;
        int full = 0, empty = 0, partial = 0;
        int[] partials = new int[sectionCount];
        for (int s = 0; s < sectionCount; s++) {
            switch (g.state[s]) {
                case EMPTY -> empty++;
                case FULL -> full++;
                default -> {
                    scanned += cells[s];
                    if (scanned > TerrainPlanner.MAX_PARTIAL_CELLS)
                        throw new IllegalArgumentException("Terrain shape too large to plan: more than "
                            + TerrainPlanner.MAX_PARTIAL_CELLS + " partial cells");
                    partials[partial++] = s;
                }
            }
        }
        // Pass 1b: the cells of the partial sections. Same per-cell rule as the reference planner (noise skipped when it
        // cannot matter).
        int partialCount = partial;
        parallel.forRanges(partialCount, (from, to) -> {
            for (int k = from; k < to; k++) {
                int s = partials[k];
                int sx = s % nsx, sz = (s / nsx) % nsz, sy = s / (nsx * nsz);
                int bx0 = Math.max(x0, (sx0 + sx) << 4), bx1 = Math.min(x1, ((sx0 + sx) << 4) + 15);
                int by0 = Math.max(y0, (sy0 + sy) << 4), by1 = Math.min(y1, ((sy0 + sy) << 4) + 15);
                int bz0 = Math.max(z0, (sz0 + sz) << 4), bz1 = Math.min(z1, ((sz0 + sz) << 4) + 15);
                byte[] cls = new byte[4096];
                for (int y = by0; y <= by1; y++) {
                    double wy = y + .5 - oy;
                    for (int z = bz0; z <= bz1; z++) {
                        double wz = z + .5 - oz;
                        for (int x = bx0; x <= bx1; x++) {
                            double wx = x + .5 - ox;
                            double lx = basis.localX(wx, wy, wz), ly = basis.localY(wx, wy, wz), lz = basis.localZ(wx, wy, wz);
                            double base = shape.baseDistance(lx, ly, lz);
                            if (base - amp > t) continue;
                            double d = base + amp <= 0 ? -1 : (amp == 0 ? base : base - amp * shape.edge(lx, ly, lz, seed));
                            cls[((y & 15) << 8) | ((z & 15) << 4) | (x & 15)] = d <= 0 ? (byte) 1 : d <= t ? (byte) 2 : (byte) 0;
                        }
                    }
                }
                g.cls[s] = cls;
            }
        });

        // Fill and structure overrides, per section (they may lie outside the grid); later puts win, as in the reference.
        Map<Long, int[]> overrides = new HashMap<>();
        TerrainEdit.Fill fill = edit.fill();
        if (fill != null) {
            double cx = ox + basis.worldX(fill.x(), fill.y(), fill.z());
            double cy = oy + basis.worldY(fill.x(), fill.y(), fill.z());
            double cz = oz + basis.worldZ(fill.x(), fill.y(), fill.z());
            double r = fill.radius();
            for (int y = Math.max(request.minY(), (int) Math.floor(cy - r)); y <= Math.min(request.maxY() - 1, (int) Math.floor(cy + r)); y++)
                for (int z = (int) Math.floor(cz - r); z <= (int) Math.floor(cz + r); z++)
                    for (int x = (int) Math.floor(cx - r); x <= (int) Math.floor(cx + r); x++) {
                        double wx = x + .5 - ox, wy = y + .5 - oy, wz = z + .5 - oz;
                        if (fill.contains(basis.localX(wx, wy, wz), basis.localY(wx, wy, wz), basis.localZ(wx, wy, wz)))
                            override(overrides, x, y, z, TerrainPlan.FILL << 16);
                    }
        }
        int rotation = 0;
        int[] corner = {0, 0, 0};
        TerrainPlanner.Blocks blocks = request.structure();
        if (blocks != null) {
            rotation = TerrainPlanner.rotation(request.yaw());
            corner = TerrainPlanner.structureCorner(edit, ox, oy, oz, request.yaw(), blocks.sizeX(), blocks.sizeZ());
            for (int i = 0; i < blocks.x().length; i++) {
                int x = corner[0] + TerrainPlanner.rotateX(blocks.x()[i], blocks.z()[i], blocks.sizeX(), blocks.sizeZ(), rotation);
                int y = corner[1] + blocks.y()[i];
                int z = corner[2] + TerrainPlanner.rotateZ(blocks.x()[i], blocks.z()[i], blocks.sizeX(), blocks.sizeZ(), rotation);
                if (y < request.minY() || y >= request.maxY()) continue;
                override(overrides, x, y, z, (TerrainPlan.STRUCTURE << 16) | (blocks.palette()[i] & 0xFFFF));
            }
        }

        // Pass 2: emission, section by section, entries in packed index order. Each range has its own output buffer,
        // counts and bounds; the overrides map is only read here.
        TerrainPlan.Section[] emitted = new TerrainPlan.Section[sectionCount];
        List<int[]> rangeCounts = java.util.Collections.synchronizedList(new ArrayList<>());
        parallel.forRanges(sectionCount, (from, to) -> {
            int[] counts = new int[TerrainPlan.ACTIONS];
            int[] bounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            Out out = new Out(counts, bounds);
            for (int s = from; s < to; s++) {
                int sx = s % nsx, sz = (s / nsx) % nsz, sy = s / (nsx * nsz);
                int wx = sx0 + sx, wy = sy0 + sy, wz = sz0 + sz;
                int[] over = overrides.get(TerrainPlan.sectionKey(wx, wy, wz));
                if (g.state[s] == EMPTY && over == null) continue;
                out.begin(wx, wy, wz);
                emit(out, g, s, over, palette, basis, t, ox, oy, oz, seed);
                if (out.size > 0) emitted[s] = out.build();
            }
            int[] merged = new int[counts.length + 6];
            System.arraycopy(counts, 0, merged, 0, counts.length);
            System.arraycopy(bounds, 0, merged, counts.length, 6);
            rangeCounts.add(merged);
        });
        int[] counts = new int[TerrainPlan.ACTIONS];
        int[] bounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        synchronized (rangeCounts) {
            for (int[] r : rangeCounts) {
                for (int a = 0; a < counts.length; a++) counts[a] += r[a];
                for (int b = 0; b < 3; b++) bounds[b] = Math.min(bounds[b], r[counts.length + b]);
                for (int b = 3; b < 6; b++) bounds[b] = Math.max(bounds[b], r[counts.length + b]);
            }
        }
        List<TerrainPlan.Section> sections = new ArrayList<>();
        for (int s = 0; s < sectionCount; s++) {
            if (emitted[s] != null) sections.add(emitted[s]);
            int sx = s % nsx, sz = (s / nsx) % nsz, sy = s / (nsx * nsz);
            overrides.remove(TerrainPlan.sectionKey(sx0 + sx, sy0 + sy, sz0 + sz));
        }
        Out out = new Out(counts, bounds);
        // Overrides outside the grid sections.
        List<Long> rest = new ArrayList<>(overrides.keySet());
        rest.sort(null);
        for (long key : rest) {
            int[] over = overrides.get(key);
            int wx = (int) (key >> 42) << 10 >> 10, wy = (int) ((key >> 22) & 0xFFFFF) << 12 >> 12, wz = (int) (key & 0x3FFFFF) << 10 >> 10;
            out.begin(wx, wy, wz);
            for (int idx = 0; idx < 4096; idx++)
                if (over[idx] >= 0) out.add(idx, over[idx] >>> 16, over[idx] & 0xFFFF);
            if (out.size > 0) sections.add(out.build());
        }
        sections.sort(Comparator.<TerrainPlan.Section>comparingDouble(sec -> {
                double dx = (sec.x() << 4) + 8 - ox, dy = (sec.y() << 4) + 8 - oy, dz = (sec.z() << 4) + 8 - oz;
                return dx * dx + dy * dy + dz * dz;
            }).thenComparingInt(TerrainPlan.Section::y).thenComparingInt(TerrainPlan.Section::x)
            .thenComparingInt(TerrainPlan.Section::z));
        if (bounds[0] == Integer.MAX_VALUE) Arrays.fill(bounds, 0);
        return new TerrainPlan(sections, counts, bounds, rotation, corner,
            new TerrainPlan.Stats(scanned, nsx * nsy * nsz, full, empty, partial, 0));
    }

    private static void emit(Out out, Grid g, int s, int[] over, TerrainPalette palette, Basis basis, int t,
                             double ox, double oy, double oz, long seed) {
        byte state = g.state[s];
        int bx = out.x << 4, by = out.y << 4, bz = out.z << 4;
        for (int ly = 0; ly < 16; ly++) {
            int y = by + ly;
            for (int lz = 0; lz < 16; lz++) {
                int z = bz + lz;
                for (int lx = 0; lx < 16; lx++) {
                    int x = bx + lx;
                    int idx = (ly << 8) | (lz << 4) | lx;
                    if (over != null && over[idx] >= 0) {
                        out.add(idx, over[idx] >>> 16, over[idx] & 0xFFFF);
                        continue;
                    }
                    if (state == EMPTY || !g.inGrid(x, y, z)) continue;
                    if (state == FULL) {
                        out.add(idx, TerrainPlan.CARVE, 0);
                        continue;
                    }
                    byte c = g.cls[s][idx];
                    int action;
                    if (c == 1) action = TerrainPlan.CARVE;
                    else {
                        boolean above = g.carved(x, y + 1, z);
                        boolean side = above || g.carved(x, y - 1, z) || g.carved(x + 1, y, z) || g.carved(x - 1, y, z)
                            || g.carved(x, y, z + 1) || g.carved(x, y, z - 1);
                        if (!side && c != 2) continue;
                        if (t == 0) action = TerrainPlan.SEAL;
                        else if (above) action = TerrainPlan.FLOOR;
                        else if (side) action = TerrainPlan.WALL;
                        else if (columnAbove(g, x, y, z, t)) action = TerrainPlan.FLOOR;
                        else action = TerrainPlanner.localUp(basis, x, y, z, ox, oy, oz) >= -.5 ? TerrainPlan.RIM : TerrainPlan.WALL;
                    }
                    int value = 0;
                    if (action >= TerrainPlan.FLOOR && action <= TerrainPlan.RIM)
                        value = palette.pickAt(TerrainPalette.Band.values()[action - 1], x, y, z, seed);
                    out.add(idx, action, value);
                }
            }
        }
    }

    private static boolean columnAbove(Grid g, int x, int y, int z, int t) {
        for (int k = 2; k <= t; k++) if (g.carved(x, y + k, z)) return true;
        return false;
    }

    private static void override(Map<Long, int[]> overrides, int x, int y, int z, int value) {
        int[] a = overrides.computeIfAbsent(TerrainPlan.sectionKey(x >> 4, y >> 4, z >> 4), k -> {
            int[] fresh = new int[4096];
            Arrays.fill(fresh, -1);
            return fresh;
        });
        a[((y & 15) << 8) | ((z & 15) << 4) | (x & 15)] = value;
    }

    // ------------------------------------------------------------------------------------------------ analytic bounds

    /**
     * Local box (min x, y, z, max x, y, z) that contains every point whose distance to the primitive is &lt;= {@code reach}
     * (reach &gt;= 0), with a small safety margin.
     */
    static double[] within(TerrainShape.Primitive p, double reach) {
        double a = p.a(), b = p.b(), r = reach + EPS;
        return switch (p.kind()) {
            case SPHERE -> new double[] {p.x() - a - r, p.y() - a - r, p.z() - a - r, p.x() + a + r, p.y() + a + r, p.z() + a + r};
            case TRENCH -> new double[] {p.x() - a - r, p.y() - a - r, p.z() - b * .5 - a - r,
                p.x() + a + r, p.y() + a + r, p.z() + b * .5 + a + r};
            case CYLINDER -> new double[] {p.x() - a - r, p.y() - b * .5 - r, p.z() - a - r,
                p.x() + a + r, p.y() + b * .5 + r, p.z() + a + r};
            case CRATER -> {
                // bowl <= reach  =>  y >= floor - reach * sqrt(1 + slope^2) >= -depth - reach * sqrt(1 + maxSlope^2)
                double slope = b * p.c() / a;
                double below = b + r * Math.sqrt(1 + slope * slope);
                yield new double[] {p.x() - a - r, p.y() - below, p.z() - a - r, p.x() + a + r, p.y() + p.d() + r, p.z() + a + r};
            }
        };
    }

    /** True when every cell center of the box is carved whatever the noise: inside one added primitive by {@code amp}, outside every cut by {@code amp}. */
    private static boolean full(Basis basis, List<TerrainShape.Primitive> added, double[][] cutNear, double amp,
                                double ax, double ay, double az, double bx, double by, double bz, double[] box) {
        localBox(basis, ax, ay, az, bx, by, bz, box);
        for (double[] c : cutNear) if (overlaps(box, c)) return false;
        double[] corners = new double[24];
        for (int c = 0; c < 8; c++) {
            double wx = (c & 1) == 0 ? ax : bx, wy = (c & 2) == 0 ? ay : by, wz = (c & 4) == 0 ? az : bz;
            corners[c * 3] = basis.localX(wx, wy, wz);
            corners[c * 3 + 1] = basis.localY(wx, wy, wz);
            corners[c * 3 + 2] = basis.localZ(wx, wy, wz);
        }
        for (TerrainShape.Primitive p : added) {
            boolean all = true;
            for (int c = 0; c < 8 && all; c++) all = deepInside(p, corners[c * 3], corners[c * 3 + 1], corners[c * 3 + 2], amp);
            if (all) return true;
        }
        return false;
    }

    /**
     * Sufficient test, convex in the point, that the primitive's distance is &lt;= {@code -amp} there: holding at the 8
     * corners of a box makes it hold in the whole box.
     */
    static boolean deepInside(TerrainShape.Primitive p, double x, double y, double z, double amp) {
        double limit = -amp - EPS;
        if (p.kind() != TerrainShape.Kind.CRATER) return p.distance(x, y, z) <= limit;   // exact distance of a convex shape
        double qx = x - p.x(), qy = y - p.y(), qz = z - p.z();
        double rho = Math.sqrt(qx * qx + qz * qz);
        if (rho - p.a() > limit || qy - p.d() > limit) return false;
        double t = Math.min(rho / p.a(), 1);
        double floor = -p.b() * (1 - Math.pow(t, p.c()));
        double slope = p.b() * p.c() / p.a();
        return floor - qy <= limit * Math.sqrt(1 + slope * slope);
    }

    /** Local box of the 8 corners of a world box (relative to the origin). */
    private static void localBox(Basis basis, double ax, double ay, double az, double bx, double by, double bz, double[] out) {
        out[0] = out[1] = out[2] = Double.POSITIVE_INFINITY;
        out[3] = out[4] = out[5] = Double.NEGATIVE_INFINITY;
        for (int c = 0; c < 8; c++) {
            double wx = (c & 1) == 0 ? ax : bx, wy = (c & 2) == 0 ? ay : by, wz = (c & 4) == 0 ? az : bz;
            double lx = basis.localX(wx, wy, wz), ly = basis.localY(wx, wy, wz), lz = basis.localZ(wx, wy, wz);
            out[0] = Math.min(out[0], lx); out[1] = Math.min(out[1], ly); out[2] = Math.min(out[2], lz);
            out[3] = Math.max(out[3], lx); out[4] = Math.max(out[4], ly); out[5] = Math.max(out[5], lz);
        }
    }

    private static boolean overlaps(double[] a, double[] b) {
        return a[0] <= b[3] && a[3] >= b[0] && a[1] <= b[4] && a[4] >= b[1] && a[2] <= b[5] && a[5] >= b[2];
    }

    // ------------------------------------------------------------------------------------------------ state

    /** Section states and partial classes over the grid. */
    private static final class Grid {
        final int x0, y0, z0, x1, y1, z1, sx0, sy0, sz0, nsx, nsy, nsz;
        final byte[] state;
        final byte[][] cls;

        Grid(int x0, int y0, int z0, int x1, int y1, int z1, int sx0, int sy0, int sz0, int nsx, int nsy, int nsz) {
            this.x0 = x0; this.y0 = y0; this.z0 = z0; this.x1 = x1; this.y1 = y1; this.z1 = z1;
            this.sx0 = sx0; this.sy0 = sy0; this.sz0 = sz0; this.nsx = nsx; this.nsy = nsy; this.nsz = nsz;
            state = new byte[nsx * nsy * nsz];
            cls = new byte[state.length][];
        }

        boolean inGrid(int x, int y, int z) {
            return x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1;
        }

        /** True when the cell is carved (cells outside the grid never are, as in the reference planner). */
        boolean carved(int x, int y, int z) {
            if (!inGrid(x, y, z)) return false;
            int s = (((y >> 4) - sy0) * nsz + ((z >> 4) - sz0)) * nsx + ((x >> 4) - sx0);
            byte st = state[s];
            if (st != PARTIAL) return st == FULL;
            return cls[s][((y & 15) << 8) | ((z & 15) << 4) | (x & 15)] == 1;
        }
    }

    /** Entries of the section being emitted (at most 4096, already in index order). */
    private static final class Out {
        final int[] counts, bounds;
        final short[] index = new short[4096];
        final byte[] action = new byte[4096];
        final short[] value = new short[4096];
        int x, y, z, size;

        Out(int[] counts, int[] bounds) { this.counts = counts; this.bounds = bounds; }

        void begin(int sx, int sy, int sz) { x = sx; y = sy; z = sz; size = 0; }

        void add(int idx, int a, int v) {
            index[size] = (short) idx; action[size] = (byte) a; value[size] = (short) v;
            size++;
            counts[a]++;
            int bx = (x << 4) | (idx & 15), by = (y << 4) | ((idx >> 8) & 15), bz = (z << 4) | ((idx >> 4) & 15);
            bounds[0] = Math.min(bounds[0], bx); bounds[1] = Math.min(bounds[1], by); bounds[2] = Math.min(bounds[2], bz);
            bounds[3] = Math.max(bounds[3], bx); bounds[4] = Math.max(bounds[4], by); bounds[5] = Math.max(bounds[5], bz);
        }

        TerrainPlan.Section build() {
            // 0.22.x: a section carved in full shares one set of arrays (they are never written after the plan is built),
            // so a Railgun-class column of 48 million cells costs a few bytes per section, not 20 KiB.
            if (size == 4096 && allCarved()) return new TerrainPlan.Section(x, y, z, TerrainPlan.FULL_INDEX, TerrainPlan.FULL_ACTION, TerrainPlan.FULL_VALUE);
            return new TerrainPlan.Section(x, y, z, Arrays.copyOf(index, size), Arrays.copyOf(action, size), Arrays.copyOf(value, size));
        }

        private boolean allCarved() {
            for (int i = 0; i < 4096; i++) if (action[i] != TerrainPlan.CARVE || value[i] != 0 || index[i] != i) return false;
            return true;
        }
    }
}
