package dev.calamidade_awakening.api;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Pure math of the 0.17.1 synthetic cinematic space (no Minecraft): rotations in the Minecraft convention, the object
 * hierarchy, orbits, Catmull-Rom paths, camera shots and their blending, projection, frustum and apparent size, depth
 * clusters, the near-world / synthetic representation and the placement of a model's mesh. Four coordinate spaces are
 * kept explicit:
 * <ul>
 * <li><b>Scene space</b>: one scene's own coordinates, in scene units; axes parallel to the world's (x east, y up,
 *     z south). Positions here never become Minecraft positions by themselves.</li>
 * <li><b>Camera-relative space</b>: scene space minus the synthetic camera position, times {@code blocksPerUnit}
 *     (blocks). The only bridge between a scene and the world: the point a viewer at the real camera would see the
 *     object at is {@code eye + relative} ({@link #worldPoint}).</li>
 * <li><b>Shell space</b>: camera-relative space scaled about the camera by one positive factor per depth cluster, so
 *     every drawn object sits near the sky radius. Uniform scaling about the projection center leaves the image
 *     unchanged (same directions, same apparent sizes): this is what lets one pipeline draw a 3 block ship and a
 *     10 000 000 unit planet with exact perspective and without far-plane clipping.</li>
 * <li><b>Model space</b>: the Blockbench pixels of {@link ModelGeometry} ({@link ModelMath}); a model's size is the
 *     diameter of its rest-pose bounding sphere in scene units.</li>
 * </ul>
 *
 * <p>Rotations are row-major 3 × 3 {@code double[9]}. Orientation angles follow Minecraft entities: yaw 0 turns the
 * front (Blockbench north, −z of the model) toward the south (+z), 90 toward the west, 180 toward the north; positive
 * pitch tilts the front down; roll turns about the front axis.
 */
public final class CinematicMath {
    private CinematicMath() {}

    /** Radius of the shell the drawn objects are scaled onto, blocks (the sky radius of the other sky objects). */
    public static final double SHELL = 50;
    /** Deepest parent chain; a deeper or cyclic chain attaches to the scene origin. */
    public static final int MAX_DEPTH = 8;
    /** Hysteresis of the near-world threshold (fraction of the range). */
    public static final double WORLD_HYSTERESIS = .1;
    /** Smallest distance used for projection, scene units (a camera inside an object still sees it). */
    public static final double MIN_DISTANCE = 1e-4;

    // ------------------------------------------------------------------------------------------------ rotations

    /** Rotation of Minecraft angles (degrees): {@code Ry(180 − yaw) · Rx(−pitch) · Rz(roll)}, front −z of the model. */
    public static double[] rotation(double yaw, double pitch, double roll) {
        return mul(mul(axis(1, 180 - yaw), axis(0, -pitch)), axis(2, roll));
    }

    /** Unit look vector of Minecraft angles (degrees): yaw 0 south, positive pitch down. */
    public static double[] look(double yaw, double pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new double[] {-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p)};
    }

    /** Minecraft yaw and pitch (degrees) of a direction; {yaw, 0} straight up or down keeps {@code fallbackYaw}. */
    public static double[] angles(double x, double y, double z, double fallbackYaw) {
        double h = Math.sqrt(x * x + z * z);
        if (h < 1e-12 && Math.abs(y) < 1e-12) return new double[] {fallbackYaw, 0};
        double yaw = h < 1e-9 ? fallbackYaw : Math.toDegrees(Math.atan2(-x, z));
        double pitch = Math.toDegrees(Math.atan2(-y, h));
        return new double[] {yaw, pitch};
    }

    /** Rotation about one axis (0 x, 1 y, 2 z), right-handed, degrees. */
    public static double[] axis(int axis, double degrees) {
        double a = Math.toRadians(degrees), c = Math.cos(a), s = Math.sin(a);
        return switch (axis) {
            case 0 -> new double[] {1, 0, 0, 0, c, -s, 0, s, c};
            case 1 -> new double[] {c, 0, s, 0, 1, 0, -s, 0, c};
            default -> new double[] {c, -s, 0, s, c, 0, 0, 0, 1};
        };
    }

    /** {@code a · b} (3 × 3). */
    public static double[] mul(double[] a, double[] b) {
        double[] o = new double[9];
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++)
            o[r * 3 + c] = a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c];
        return o;
    }

    /** {@code r · v}. */
    public static double[] apply(double[] r, double x, double y, double z) {
        return new double[] {r[0] * x + r[1] * y + r[2] * z, r[3] * x + r[4] * y + r[5] * z, r[6] * x + r[7] * y + r[8] * z};
    }

    /** {@code rᵀ · v} (the inverse rotation). */
    public static double[] applyInverse(double[] r, double x, double y, double z) {
        return new double[] {r[0] * x + r[3] * y + r[6] * z, r[1] * x + r[4] * y + r[7] * z, r[2] * x + r[5] * y + r[8] * z};
    }

    /** Identity rotation. */
    public static double[] identity() { return new double[] {1, 0, 0, 0, 1, 0, 0, 0, 1}; }

    // ------------------------------------------------------------------------------------------------ hierarchy

    /** How an object turns (mirrors {@code CinematicObject.Facing}). */
    public enum Facing { FIXED, PATH, CAMERA, TARGET }

    /**
     * One object of a scene for {@link #resolve}: inputs set by the caller, outputs filled by the resolver. Local values
     * are relative to the parent's frame (its orientation without its spin); a socket parent puts the child on the
     * parent's bone or locator, turning with the parent's full rotation.
     */
    public static final class Node {
        /** Parent index, or −1 (scene origin). */
        public int parent = -1;
        /** Bone or locator of the parent to attach to, or null. */
        public String socket;
        /** Local position, scene units (path, orbit and tracks already added). */
        public final double[] local = new double[3];
        /** Own orientation, Minecraft degrees, relative to the parent's frame. */
        public double yaw, pitch, roll;
        /** Own spin about the local up axis, degrees (applied after the orientation; children do not inherit it). */
        public double spin;
        /** Facing rule; {@link Facing#TARGET} looks at node {@link #target}. */
        public Facing facing = Facing.FIXED;
        /** Target of {@link Facing#TARGET}, or −1. */
        public int target = -1;
        /** Position one tick later, scene units (for {@link Facing#PATH}); null keeps FIXED. */
        public double[] ahead;

        /** Resolved position, scene units. */
        public final double[] position = new double[3];
        /** Resolved full rotation (scene), spin and facing included. */
        public double[] rotation = identity();
        /** Resolved frame children inherit (scene; no spin, no facing). */
        public double[] frame = identity();
        /** True once resolved; false when its chain was broken (it then hangs from the scene origin). */
        public boolean attached;
    }

    /** Model-space offset of a socket of node {@code node} turned into the node's local units, or null when unknown. */
    @FunctionalInterface
    public interface Sockets {
        double[] offset(int node, String bone);
    }

    /**
     * Resolves positions and rotations of every node, parents first (chains deeper than {@value #MAX_DEPTH} or cyclic
     * fall back to the scene origin). Facing CAMERA and TARGET turn the front toward {@code camera} / the target after
     * positions are known. Returns how many nodes fell back (in a cycle, the node that closes it).
     */
    public static int resolve(Node[] nodes, Sockets sockets, double[] camera) {
        int n = nodes.length;
        int[] state = new int[n];   // 0 new, 1 resolving, 2 done
        int[] fallbacks = {0};
        for (int i = 0; i < n; i++) resolve(nodes, i, sockets, state, 0, fallbacks);
        for (Node node : nodes) {
            double[] dir = switch (node.facing) {
                case CAMERA -> camera == null ? null : sub(camera, node.position);
                case TARGET -> node.target >= 0 && node.target < n ? sub(nodes[node.target].position, node.position) : null;
                case PATH -> node.ahead == null ? null : sub(node.ahead, node.position);
                default -> null;
            };
            if (dir == null || length(dir) < 1e-9) continue;
            double[] a = angles(dir[0], dir[1], dir[2], node.yaw);
            double[] r = rotation(a[0], a[1], node.roll);
            node.rotation = node.spin == 0 ? r : mul(r, axis(1, node.spin));
        }
        return fallbacks[0];
    }

    /** Resolves node {@code i} after its parent; a node whose parent chain is cyclic or too deep counts one fallback. */
    private static void resolve(Node[] nodes, int i, Sockets sockets, int[] state, int depth, int[] fallbacks) {
        if (state[i] == 2) return;
        Node node = nodes[i];
        boolean fell = false;
        double[] basePos = {0, 0, 0}, baseFrame = identity();
        int p = node.parent;
        if (p >= 0 && p < nodes.length && p != i) {
            if (state[p] == 1 || depth >= MAX_DEPTH) fell = true;
            else {
                state[i] = 1;
                resolve(nodes, p, sockets, state, depth + 1, fallbacks);
                Node parent = nodes[p];
                basePos = parent.position.clone();
                baseFrame = parent.frame;
                if (node.socket != null && sockets != null) {
                    double[] off = sockets.offset(p, node.socket);
                    if (off != null) {
                        double[] w = apply(parent.rotation, off[0], off[1], off[2]);
                        basePos[0] += w[0]; basePos[1] += w[1]; basePos[2] += w[2];
                        baseFrame = parent.rotation;
                    }
                }
            }
        } else if (p >= 0) fell = true;
        double[] l = apply(baseFrame, node.local[0], node.local[1], node.local[2]);
        node.position[0] = basePos[0] + l[0];
        node.position[1] = basePos[1] + l[1];
        node.position[2] = basePos[2] + l[2];
        node.frame = mul(baseFrame, rotation(node.yaw, node.pitch, node.roll));
        node.rotation = node.spin == 0 ? node.frame : mul(node.frame, axis(1, node.spin));
        node.attached = !fell;
        state[i] = 2;
        if (fell) fallbacks[0]++;
    }

    /**
     * Position on a circular orbit (scene units, in the parent's frame): radius, angle in degrees, inclination in
     * degrees (tilts the plane about the x axis). Angle 0 is +x; the orbit runs counter-clockwise seen from above.
     */
    public static double[] orbit(double radius, double angle, double inclination) {
        double a = Math.toRadians(angle);
        double x = radius * Math.cos(a), z = -radius * Math.sin(a);
        double i = Math.toRadians(inclination);
        return new double[] {x, -z * Math.sin(i), z * Math.cos(i)};
    }

    /** Orbit angle (degrees) at {@code seconds} for a period in seconds (0 = still) and a starting phase. */
    public static double orbitAngle(double phase, double period, double seconds) {
        return period == 0 ? phase : phase + 360.0 * ((seconds / period) % 1.0);
    }

    // ------------------------------------------------------------------------------------------------ paths

    /**
     * Samples a keyed path at {@code time}: {@code times} strictly increasing, {@code values} three per key. Uniform
     * Catmull-Rom between keys ({@code smooth}) or linear; clamped before the first and after the last key.
     */
    public static double[] path(double[] times, double[] values, boolean smooth, double time) {
        int n = times.length;
        if (n == 0) return new double[3];
        if (n == 1 || time <= times[0]) return new double[] {values[0], values[1], values[2]};
        if (time >= times[n - 1]) return new double[] {values[(n - 1) * 3], values[(n - 1) * 3 + 1], values[(n - 1) * 3 + 2]};
        int k = 0;
        while (k < n - 2 && time >= times[k + 1]) k++;
        double t = (time - times[k]) / Math.max(1e-9, times[k + 1] - times[k]);
        double[] out = new double[3];
        for (int c = 0; c < 3; c++) {
            double p1 = values[k * 3 + c], p2 = values[(k + 1) * 3 + c];
            if (!smooth) { out[c] = p1 + (p2 - p1) * t; continue; }
            double p0 = k > 0 ? values[(k - 1) * 3 + c] : 2 * p1 - p2;
            double p3 = k + 2 < n ? values[(k + 2) * 3 + c] : 2 * p2 - p1;
            out[c] = catmull(p0, p1, p2, p3, t);
        }
        return out;
    }

    /** Uniform Catmull-Rom between {@code p1} and {@code p2}. */
    public static double catmull(double p0, double p1, double p2, double p3, double t) {
        double t2 = t * t, t3 = t2 * t;
        return .5 * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
    }

    // ------------------------------------------------------------------------------------------------ camera

    /**
     * A camera at one moment, scene units and Minecraft degrees.
     *
     * @param position scene position
     * @param yaw      Minecraft yaw, degrees
     * @param pitch    Minecraft pitch, degrees (−90..90)
     * @param roll     degrees
     * @param fov      vertical field of view, degrees
     */
    public record Pose(double[] position, double yaw, double pitch, double roll, double fov) {
        /** Unit look vector. */
        public double[] look() { return CinematicMath.look(yaw, pitch); }
    }

    /** A pose at {@code position} looking at {@code target} (same position: keeps {@code fallbackYaw}). */
    public static Pose lookAt(double[] position, double[] target, double roll, double fov, double fallbackYaw) {
        double[] d = sub(target, position);
        double[] a = angles(d[0], d[1], d[2], fallbackYaw);
        return new Pose(position.clone(), a[0], Math.clamp(a[1], -90, 90), roll, fov);
    }

    /**
     * Blends two poses ({@code t} 0..1, already eased): positions and field of view linearly, the look direction by a
     * normalized linear blend of the look vectors (no flip through the shortest way), roll by the shortest angle.
     */
    public static Pose blend(Pose a, Pose b, double t) {
        double k = Math.clamp(t, 0, 1);
        if (k <= 0) return a;
        if (k >= 1) return b;
        double[] p = new double[3];
        for (int c = 0; c < 3; c++) p[c] = a.position()[c] + (b.position()[c] - a.position()[c]) * k;
        double[] la = a.look(), lb = b.look();
        double[] l = {la[0] + (lb[0] - la[0]) * k, la[1] + (lb[1] - la[1]) * k, la[2] + (lb[2] - la[2]) * k};
        double yaw, pitch;
        if (length(l) < 1e-6) { yaw = a.yaw() + wrap(b.yaw() - a.yaw()) * k; pitch = a.pitch() + (b.pitch() - a.pitch()) * k; }
        else {
            double[] an = angles(l[0], l[1], l[2], a.yaw() + wrap(b.yaw() - a.yaw()) * k);
            yaw = an[0];
            pitch = an[1];
        }
        return new Pose(p, yaw, pitch, a.roll() + wrap(b.roll() - a.roll()) * k, a.fov() + (b.fov() - a.fov()) * k);
    }

    /** Angle wrapped into [−180, 180). */
    public static double wrap(double degrees) {
        double d = (degrees + 180) % 360;
        if (d < 0) d += 360;
        return d - 180;
    }

    /**
     * One shot of a camera timeline: [{@code start}, {@code end}) in ticks, blended from the previous shot over
     * {@code blend} ticks.
     */
    public record Shot(int start, int end, int blend) {}

    /**
     * The shots active at {@code tick} and the blend between them: {current index, previous index or −1} and the raw
     * blend fraction (0..1, 1 = fully the current shot). Before the first shot the first one holds; after the last, the
     * last one holds. Shots must be sorted by start.
     */
    public static double active(List<Shot> shots, double tick, int[] out) {
        out[0] = -1; out[1] = -1;
        if (shots.isEmpty()) return 1;
        int current = 0;
        for (int i = 0; i < shots.size(); i++) if (tick >= shots.get(i).start()) current = i;
        out[0] = current;
        Shot s = shots.get(current);
        if (current == 0 || s.blend() <= 0) return 1;
        double t = (tick - s.start()) / s.blend();
        if (t >= 1) return 1;
        out[1] = current - 1;
        return Math.max(0, t);
    }

    /**
     * Synthetic camera position of a world-coupled scene: the real camera mapped into scene space,
     * {@code (eye − origin) / blocksPerUnit}.
     */
    public static double[] coupled(double[] eye, double[] origin, double blocksPerUnit) {
        double s = 1 / blocksPerUnit;
        return new double[] {(eye[0] - origin[0]) * s, (eye[1] - origin[1]) * s, (eye[2] - origin[2]) * s};
    }

    /** World position a viewer at {@code eye} sees scene point {@code p} at: {@code eye + (p − camera) · blocksPerUnit}. */
    public static double[] worldPoint(double[] eye, double[] p, double[] camera, double blocksPerUnit) {
        return new double[] {eye[0] + (p[0] - camera[0]) * blocksPerUnit, eye[1] + (p[1] - camera[1]) * blocksPerUnit,
            eye[2] + (p[2] - camera[2]) * blocksPerUnit};
    }

    // ------------------------------------------------------------------------------------------------ projection

    /**
     * Apparent diameter in pixels of a sphere of {@code radius} at {@code distance} (same units) for a projection term
     * {@code p11} = 1/tan(fovY/2) and a viewport {@code height}; a camera inside the sphere gets {@code height × 4}.
     */
    public static double pixels(double radius, double distance, double p11, int height) {
        if (distance <= radius) return height * 4.0;
        double half = Math.asin(Math.min(1, radius / Math.max(distance, MIN_DISTANCE)));
        return Math.min(height * 4.0, Math.tan(half) * p11 * height);
    }

    /**
     * True when a sphere (camera-relative center, radius) can touch the view: camera basis {@code forward}, {@code right},
     * {@code up} (unit) and the half extents {@code tanX}, {@code tanY} of the view at unit distance.
     */
    public static boolean inView(double[] rel, double radius, double[] forward, double[] right, double[] up, double tanX, double tanY) {
        double z = dot(rel, forward), x = dot(rel, right), y = dot(rel, up);
        if (x * x + y * y + z * z <= radius * radius) return true;   // the camera is inside
        if (z < -radius) return false;
        // Side planes through the eye; plane normals (unnormalized) and their lengths.
        double nx = Math.sqrt(1 + tanX * tanX), ny = Math.sqrt(1 + tanY * tanY);
        if ((x - z * tanX) / nx > radius) return false;
        if ((-x - z * tanX) / nx > radius) return false;
        if ((y - z * tanY) / ny > radius) return false;
        return (-y - z * tanY) / ny <= radius;
    }

    // ------------------------------------------------------------------------------------------------ depth

    /**
     * Depth clusters of the frame's drawn spheres (camera-relative centers and radii): spheres that overlap share one
     * cluster (and one depth slice, so they occlude each other by real depth); separate clusters are drawn far to near.
     * Returns the cluster of every sphere, clusters numbered from 0 in far-to-near order.
     */
    public static int[] clusters(double[][] centers, double[] radii) {
        int n = radii.length;
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
            double d = length(sub(centers[i], centers[j]));
            if (d < radii[i] + radii[j]) union(parent, i, j);
        }
        // Order clusters by their farthest member distance (descending), then by their nearest (descending).
        double[] far = new double[n];
        Arrays.fill(far, -1);
        for (int i = 0; i < n; i++) {
            int r = find(parent, i);
            far[r] = Math.max(far[r], length(centers[i]) + radii[i]);
        }
        Integer[] roots = new Integer[n];
        int count = 0;
        for (int i = 0; i < n; i++) if (find(parent, i) == i) roots[count++] = i;
        Integer[] sorted = Arrays.copyOf(roots, count);
        Arrays.sort(sorted, Comparator.<Integer>comparingDouble(r -> -far[r]).thenComparingInt(r -> r));
        int[] index = new int[n];
        for (int k = 0; k < count; k++) index[sorted[k]] = k;
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = index[find(parent, i)];
        return out;
    }

    private static int find(int[] p, int i) {
        while (p[i] != i) { p[i] = p[p[i]]; i = p[i]; }
        return i;
    }

    private static void union(int[] p, int a, int b) {
        int ra = find(p, a), rb = find(p, b);
        if (ra != rb) p[Math.max(ra, rb)] = Math.min(ra, rb);
    }

    /** Scale of a cluster onto the shell: {@code SHELL / distance} of its nearest center (at least a tiny distance). */
    public static double shellScale(double nearestCenter) {
        return SHELL / Math.max(nearestCenter, MIN_DISTANCE);
    }

    // ------------------------------------------------------------------------------------------------ representation

    /** How a scene object is drawn this frame. */
    public enum Representation {
        /** In the sky stage, behind the world, with its own depth slice (exact perspective, any scale). */
        SYNTHETIC,
        /** In the world stage with the world's depth (near the player: terrain occludes it and it occludes terrain). */
        WORLD,
        /** Inside the scene's window, over the world (portals, immersion). */
        WINDOW
    }

    /**
     * Near-world or synthetic: WORLD while the far side of the object is nearer than {@code worldRange} blocks
     * ({@link #WORLD_HYSTERESIS} around the threshold), SYNTHETIC beyond; a range of 0 never chooses WORLD.
     */
    public static Representation representation(double distanceBlocks, double radiusBlocks, double worldRange, Representation previous) {
        if (worldRange <= 0) return Representation.SYNTHETIC;
        double limit = worldRange * (previous == Representation.WORLD ? 1 + WORLD_HYSTERESIS : 1 - WORLD_HYSTERESIS);
        return distanceBlocks + radiusBlocks < limit ? Representation.WORLD : Representation.SYNTHETIC;
    }

    // ------------------------------------------------------------------------------------------------ placement

    /**
     * Model-to-target matrix (affine 3 × 4, row-major floats like {@link ModelMath}): the model's bounds center
     * {@code center} (pixels) goes to camera-relative position {@code rel} (blocks) times {@code scale}, turned by
     * {@code rotation}, with {@code blocksPerPixel × scale} blocks per model pixel.
     */
    public static float[] placement(double[] rel, double[] rotation, double blocksPerPixel, float[] center, double scale) {
        float[] out = new float[12];
        double s = blocksPerPixel * scale;
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) out[r * 4 + c] = (float) (rotation[r * 3 + c] * s);
            out[r * 4 + 3] = (float) (rel[r] * scale - out[r * 4] * center[0] - out[r * 4 + 1] * center[1] - out[r * 4 + 2] * center[2]);
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ budget

    /**
     * Per-profile scene budget: active scenes drawn and objects per scene considered (their models and sprites then
     * compete in the existing model and sprite budgets), and whether objects may switch to the near-world stage.
     */
    public record Caps(int scenes, int objects, boolean world) {}

    /** Caps of a profile (the test profile uses ULTRA's). */
    public static Caps caps(FrameLimits limits) { return limits.test() ? caps("ULTRA") : caps(limits.name()); }

    /** Caps by profile name (LOW, BALANCED, HIGH, ULTRA). */
    public static Caps caps(String profile) {
        return switch (profile) {
            case "LOW" -> new Caps(1, 12, true);
            case "BALANCED" -> new Caps(2, 24, true);
            case "ULTRA" -> new Caps(4, 32, true);
            default -> new Caps(3, 32, true);
        };
    }

    /**
     * View-aware selection (0.17.1): keeps at most {@code cap} items, those {@code visible} first, each group in its
     * existing order (most important first). An off-screen item never displaces a visible one.
     */
    public static <T> List<T> visibleFirst(List<T> ordered, java.util.function.Predicate<T> visible, int cap) {
        if (ordered.size() <= cap) return ordered;
        List<T> out = new java.util.ArrayList<>(cap);
        for (T t : ordered) if (out.size() < cap && visible.test(t)) out.add(t);
        for (T t : ordered) if (out.size() < cap && !visible.test(t)) out.add(t);
        return out;
    }

    // ------------------------------------------------------------------------------------------------ vectors

    public static double[] sub(double[] a, double[] b) { return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
    public static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    public static double length(double[] a) { return Math.sqrt(dot(a, a)); }
}
