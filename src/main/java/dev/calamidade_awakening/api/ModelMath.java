package dev.calamidade_awakening.api;

import java.util.Comparator;
import java.util.List;

/**
 * Transforms, poses, sky placement, sockets, level of detail and budgets of the 0.17.0 model infrastructure (pure, no
 * Minecraft). Three coordinate spaces are kept explicit:
 * <ul>
 * <li><b>Model space</b>: Blockbench pixels, y up, the model's front toward −z ({@link ModelGeometry}).</li>
 * <li><b>Pose</b>: one affine matrix per bone, model space to model space ({@link #evaluate}); shared by every
 *     representation.</li>
 * <li><b>Sky space</b>: camera-relative directions at the sky radius ({@link #skyPlacement}): the model is scaled so its
 *     rest-pose bounding sphere subtends the requested angular diameter, and never becomes a world position. A sky
 *     socket is a <i>direction</i>; turning it into a world point needs an explicit distance from the camera.</li>
 * </ul>
 * Synthetic cinematic and near-world placements (planned) are other functions from the same pose to their space.
 *
 * <p>Matrices are affine 3 × 4, row-major, in {@code float[12]} ({@code [r00 r01 r02 tx, r10 r11 r12 ty, r20 r21 r22 tz]}).
 */
public final class ModelMath {
    private ModelMath() {}

    /** Largest angular diameter of a sky model, degrees (the nearest point stays in front of the camera). */
    public static final float MAX_SKY_SIZE = 160;
    /** Smallest apparent diameter, pixels, at which a model without a fallback is still drawn. */
    public static final double MIN_PIXELS = 1.5;
    /** Hysteresis of the level-of-detail thresholds (fraction of the threshold). */
    public static final double HYSTERESIS = .15;
    /** Frame divisor of {@link Tier#REDUCED} animation updates. */
    public static final int REDUCED_RATE = 4;

    // ------------------------------------------------------------------------------------------------ rotations

    /** Rotation {@code Rz · Ry · Rx} of Euler angles in degrees, row-major 3 × 3. */
    public static double[] euler(double x, double y, double z) {
        double a = Math.toRadians(x), b = Math.toRadians(y), c = Math.toRadians(z);
        double ca = Math.cos(a), sa = Math.sin(a), cb = Math.cos(b), sb = Math.sin(b), cc = Math.cos(c), sc = Math.sin(c);
        // Rz*Ry*Rx
        return new double[] {
            cc * cb, cc * sb * sa - sc * ca, cc * sb * ca + sc * sa,
            sc * cb, sc * sb * sa + cc * ca, sc * sb * ca - cc * sa,
            -sb, cb * sa, cb * ca};
    }

    /** {@code r · v} for a row-major 3 × 3 rotation. */
    public static double[] rotate(double[] r, double x, double y, double z) {
        return new double[] {r[0] * x + r[1] * y + r[2] * z, r[3] * x + r[4] * y + r[5] * z, r[6] * x + r[7] * y + r[8] * z};
    }

    /** {@code m · (x, y, z, 1)} for an affine 3 × 4. */
    public static float[] transform(float[] m, float x, float y, float z) {
        return new float[] {m[0] * x + m[1] * y + m[2] * z + m[3], m[4] * x + m[5] * y + m[6] * z + m[7], m[8] * x + m[9] * y + m[10] * z + m[11]};
    }

    /** {@code out[oo..] = a[ao..] · b[bo..]} (affine 3 × 4); {@code out} may not alias the inputs at the same offset. */
    public static void multiply(float[] a, int ao, float[] b, int bo, float[] out, int oo) {
        for (int r = 0; r < 3; r++) {
            float a0 = a[ao + r * 4], a1 = a[ao + r * 4 + 1], a2 = a[ao + r * 4 + 2], a3 = a[ao + r * 4 + 3];
            for (int c = 0; c < 4; c++)
                out[oo + r * 4 + c] = a0 * b[bo + c] + a1 * b[bo + 4 + c] + a2 * b[bo + 8 + c] + (c == 3 ? a3 : 0);
        }
    }

    /** Identity affine matrix. */
    public static float[] identity() { return new float[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0}; }

    /**
     * Local matrix of a bone: {@code T(pivot + offset) · R(rotation) · S(scale) · T(−pivot)} into {@code out[at..]}.
     */
    public static void local(float[] pivot, float rx, float ry, float rz, float px, float py, float pz, float sx, float sy,
                             float sz, float[] out, int at) {
        double[] r = euler(rx, ry, rz);
        float[] s = {sx, sy, sz};
        for (int row = 0; row < 3; row++) {
            for (int c = 0; c < 3; c++) out[at + row * 4 + c] = (float) r[row * 3 + c] * s[c];
            double t = pivot[row] + (row == 0 ? px : row == 1 ? py : pz);
            for (int c = 0; c < 3; c++) t -= out[at + row * 4 + c] * pivot[c];
            out[at + row * 4 + 3] = (float) t;
        }
    }

    /** Rest-pose global matrix of every bone (no animation). */
    public static float[][] restPose(List<ModelGeometry.Bone> bones) {
        float[][] out = new float[bones.size()][];
        float[] tmp = new float[12];
        for (int i = 0; i < bones.size(); i++) {
            ModelGeometry.Bone b = bones.get(i);
            local(b.pivot(), b.rotation()[0], b.rotation()[1], b.rotation()[2], 0, 0, 0, 1, 1, 1, tmp, 0);
            out[i] = new float[12];
            if (b.parent() < 0) System.arraycopy(tmp, 0, out[i], 0, 12);
            else multiply(out[b.parent()], 0, tmp, 0, out[i], 0);
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ pose

    /** Reusable pose buffers of one model instance (no allocation per frame). */
    public static final class Pose {
        /** Bone count. */
        public final int bones;
        /** Global matrix of every bone, 12 floats each. */
        public final float[] matrices;
        final float[] rot, pos, scale, scratch = new float[3], local = new float[12];
        /** Frame of the last evaluation (callers use it for reduced rates); −1 never. */
        public long evaluated = -1;

        public Pose(int bones) {
            this.bones = bones;
            matrices = new float[bones * 12];
            rot = new float[bones * 3];
            pos = new float[bones * 3];
            scale = new float[bones * 3];
        }
    }

    /**
     * Evaluates the pose: the rest rotation of each bone plus the weighted channels of {@code count} clips sampled at
     * {@code times} (clip seconds, NaN = not contributing), then the global matrices parents first.
     */
    public static void evaluate(ModelGeometry.Geometry g, Pose pose, ModelClips.Bound[] clips, double[] times, float[] weights, int count) {
        java.util.Arrays.fill(pose.rot, 0);
        java.util.Arrays.fill(pose.pos, 0);
        java.util.Arrays.fill(pose.scale, 1);
        for (int i = 0; i < count; i++)
            ModelClips.accumulate(clips[i], times[i], weights[i], pose.rot, pose.pos, pose.scale, pose.scratch);
        List<ModelGeometry.Bone> bones = g.bones();
        for (int i = 0; i < bones.size(); i++) {
            ModelGeometry.Bone b = bones.get(i);
            int k = i * 3;
            local(b.pivot(), b.rotation()[0] + pose.rot[k], b.rotation()[1] + pose.rot[k + 1], b.rotation()[2] + pose.rot[k + 2],
                pose.pos[k], pose.pos[k + 1], pose.pos[k + 2], pose.scale[k], pose.scale[k + 1], pose.scale[k + 2], pose.local, 0);
            if (b.parent() < 0) System.arraycopy(pose.local, 0, pose.matrices, i * 12, 12);
            else multiply(pose.matrices, b.parent() * 12, pose.local, 0, pose.matrices, i * 12);
        }
    }

    /** Model-space position of a socket: a locator by name (any bone), else a bone's pivot; null when neither exists. */
    public static float[] socket(ModelGeometry.Geometry g, float[] matrices, String name) {
        for (int i = 0; i < g.bones().size(); i++) for (ModelGeometry.Locator l : g.bones().get(i).locators())
            if (l.name().equals(name)) return transformAt(matrices, i * 12, l.offset());
        int bone = g.bone(name);
        if (bone < 0) return null;
        return transformAt(matrices, bone * 12, g.bones().get(bone).pivot());
    }

    private static float[] transformAt(float[] m, int at, float[] p) {
        return new float[] {m[at] * p[0] + m[at + 1] * p[1] + m[at + 2] * p[2] + m[at + 3],
            m[at + 4] * p[0] + m[at + 5] * p[1] + m[at + 6] * p[2] + m[at + 7],
            m[at + 8] * p[0] + m[at + 9] * p[1] + m[at + 10] * p[2] + m[at + 11]};
    }

    /** Radius of the rest pose around the bounds center, model pixels (at least 0.5). */
    public static float radius(ModelGeometry.Geometry g) {
        float dx = g.boundsMax()[0] - g.boundsMin()[0], dy = g.boundsMax()[1] - g.boundsMin()[1], dz = g.boundsMax()[2] - g.boundsMin()[2];
        return Math.max(.5f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz) / 2);
    }

    // ------------------------------------------------------------------------------------------------ sky space

    /** How a sky model is oriented (mirrors {@code SkyModel.Facing}). */
    public enum Facing { VIEWER, WORLD, PATH }

    /**
     * Model-to-sky matrix (camera-relative blocks; the sky radius is {@code distance}). The model's bounds center sits
     * on direction {@code (azimuth, elevation)} of the object frame {@code frame} (object to world, 3 × 3 row-major as
     * {@link SkyObjectsMath#apply}), scaled so its bounding sphere of {@code radius} pixels subtends {@code size}
     * degrees. Orientation: {@link Facing#VIEWER} turns the model's front (−z) toward the camera with its top toward the
     * zenith; {@link Facing#WORLD} keeps the model's axes on the object frame's axes; {@link Facing#PATH} points the
     * front along {@code motion} (a unit tangent in the object frame, or null = VIEWER). Then yaw (about the model's
     * up), pitch and roll in degrees.
     */
    public static float[] skyPlacement(double[] frame, double azimuth, double elevation, double size, Facing facing, double yaw,
                                       double pitch, double roll, double[] motion, float[] center, float radius, double distance) {
        double[] c = SkyObjectsMath.direction(azimuth, elevation);
        double[] x, y, z;
        if (facing == Facing.WORLD) {
            x = new double[] {1, 0, 0}; y = new double[] {0, 1, 0}; z = new double[] {0, 0, 1};
        } else {
            // Model +z away from the camera (front −z toward it), unless PATH: front along the motion.
            double[] away = facing == Facing.PATH && motion != null ? new double[] {-motion[0], -motion[1], -motion[2]} : c;
            double[] hint = Math.abs(away[1]) > .999 ? new double[] {0, 0, -Math.signum(away[1])} : new double[] {0, 1, 0};
            double d = hint[0] * away[0] + hint[1] * away[1] + hint[2] * away[2];
            y = SkyObjectsMath.unit(new double[] {hint[0] - away[0] * d, hint[1] - away[1] * d, hint[2] - away[2] * d});
            z = away;
            x = cross(y, z);
        }
        // Local orientation: Ry(yaw) · Rx(pitch) · Rz(roll) in the model frame.
        double[] l = mul3(mul3(axisAngle(1, yaw), axisAngle(0, pitch)), axisAngle(2, roll));
        double s = distance * Math.sin(Math.toRadians(Math.clamp(size, 1e-3, MAX_SKY_SIZE)) / 2) / Math.max(radius, 1e-3);
        float[] out = new float[12];
        double[] t = SkyObjectsMath.apply(frame, c[0] * distance, c[1] * distance, c[2] * distance);
        for (int col = 0; col < 3; col++) {
            // Column of the local rotation in the basis, then to the world.
            double lx = l[col], ly = l[3 + col], lz = l[6 + col];
            double bx = x[0] * lx + y[0] * ly + z[0] * lz, by = x[1] * lx + y[1] * ly + z[1] * lz, bz = x[2] * lx + y[2] * ly + z[2] * lz;
            double[] w = SkyObjectsMath.apply(frame, bx, by, bz);
            out[col] = (float) (w[0] * s); out[4 + col] = (float) (w[1] * s); out[8 + col] = (float) (w[2] * s);
        }
        for (int row = 0; row < 3; row++)
            out[row * 4 + 3] = (float) (t[row] - out[row * 4] * center[0] - out[row * 4 + 1] * center[1] - out[row * 4 + 2] * center[2]);
        return out;
    }

    /** Radius in blocks of a sky model's bounding sphere at the sky distance. */
    public static double skyRadius(double size, double distance) {
        return distance * Math.sin(Math.toRadians(Math.clamp(size, 1e-3, MAX_SKY_SIZE)) / 2);
    }

    /** Apparent diameter in pixels of an angular diameter {@code size} degrees, with projection term {@code p11} = 1/tan(fovY/2). */
    public static double pixels(double size, double p11, int height) {
        double half = Math.toRadians(Math.clamp(size, 0, MAX_SKY_SIZE)) / 2;
        return Math.min(1e6, Math.tan(Math.min(half, 1.5)) * p11 * height);
    }

    /** Azimuth and elevation (degrees) of a direction, inverse of {@link SkyObjectsMath#direction}. */
    public static double[] angles(double x, double y, double z) {
        double len = Math.sqrt(x * x + y * y + z * z);
        if (len < 1e-12) return new double[] {0, 0};
        double el = Math.toDegrees(Math.asin(Math.clamp(y / len, -1, 1)));
        double az = Math.toDegrees(Math.atan2(-x, z));
        return new double[] {az, el};
    }

    private static double[] axisAngle(int axis, double degrees) {
        double a = Math.toRadians(degrees), c = Math.cos(a), s = Math.sin(a);
        return switch (axis) {
            case 0 -> new double[] {1, 0, 0, 0, c, -s, 0, s, c};
            case 1 -> new double[] {c, 0, s, 0, 1, 0, -s, 0, c};
            default -> new double[] {c, -s, 0, s, c, 0, 0, 0, 1};
        };
    }

    private static double[] mul3(double[] a, double[] b) {
        double[] o = new double[9];
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++)
            o[r * 3 + c] = a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c];
        return o;
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    // ------------------------------------------------------------------------------------------------ budget

    /**
     * Per-profile model budget: model instances drawn as geometry, quads, animated bones evaluated per frame and draw
     * calls (one per instance and material group, plus one depth pre-pass while a model fades).
     */
    public record Caps(int instances, int quads, int bones, int draws) {}

    /** Caps of a profile (the test profile uses ULTRA's). */
    public static Caps caps(FrameLimits limits) {
        return limits.test() ? caps("ULTRA") : caps(limits.name());
    }

    /** Caps by profile name (LOW, BALANCED, HIGH, ULTRA). */
    public static Caps caps(String profile) {
        return switch (profile) {
            case "LOW" -> new Caps(2, 2_048, 64, 8);
            case "BALANCED" -> new Caps(6, 12_000, 256, 24);
            case "ULTRA" -> new Caps(24, 65_536, 1_536, 96);
            default -> new Caps(12, 32_000, 768, 48);
        };
    }

    /** Representation of a sky model this frame. */
    public enum Tier {
        /** Full model, animated every frame. */
        FULL,
        /** Full geometry, animation updated every {@link #REDUCED_RATE} frames. */
        REDUCED,
        /** Its authored impostor or image fallback. */
        FALLBACK,
        /** Not drawn (too small, over the budget without a fallback, or not loaded). */
        HIDDEN
    }

    /** One model of the frame competing for the budget; {@link #tier} and {@link #frozen} are the result. */
    public static final class Candidate {
        public final int index, priority, quads, bones, draws;
        public final double pixels, fallbackBelow, reducedBelow;
        public final boolean fallback;
        /** Tier of this model in the previous frame (hysteresis), or null. */
        public final Tier previous;
        public Tier tier;
        /** True when the bone budget is spent: the pose is not evaluated this frame (last pose kept). */
        public boolean frozen;

        public Candidate(int index, int priority, double pixels, int quads, int bones, int draws, boolean fallback,
                         double fallbackBelow, double reducedBelow, Tier previous) {
            this.index = index; this.priority = priority; this.pixels = pixels; this.quads = quads; this.bones = bones;
            this.draws = draws; this.fallback = fallback; this.fallbackBelow = fallbackBelow; this.reducedBelow = reducedBelow;
            this.previous = previous;
        }
    }

    /** Tier wanted by size alone, with hysteresis around both thresholds. */
    public static Tier wanted(double pixels, double fallbackBelow, double reducedBelow, boolean fallback, Tier previous) {
        boolean wasSmall = previous == Tier.FALLBACK || previous == Tier.HIDDEN;
        double fb = fallbackBelow * (wasSmall ? 1 + HYSTERESIS : 1 - HYSTERESIS);
        if (fallback && pixels < fb) return Tier.FALLBACK;
        if (!fallback && pixels < MIN_PIXELS) return Tier.HIDDEN;
        double rb = reducedBelow * (previous == Tier.REDUCED ? 1 + HYSTERESIS : 1 - HYSTERESIS);
        return pixels < rb ? Tier.REDUCED : Tier.FULL;
    }

    /**
     * Admission of the frame's models: by priority, then apparent size; each takes its size tier, then the budget
     * demotes (geometry, draws and instances to the fallback or hidden; bones to reduced, then frozen). Returns the
     * number of models demoted by the budget.
     */
    public static int admit(List<Candidate> list, Caps caps) {
        list.sort(Comparator.<Candidate>comparingInt(c -> -c.priority).thenComparingDouble(c -> -c.pixels).thenComparingInt(c -> c.index));
        int instances = 0, quads = 0, bones = 0, draws = 0, demoted = 0;
        for (Candidate c : list) {
            c.frozen = false;
            Tier t = wanted(c.pixels, c.fallbackBelow, c.reducedBelow, c.fallback, c.previous);
            if (t == Tier.FULL || t == Tier.REDUCED) {
                if (instances + 1 > caps.instances() || quads + c.quads > caps.quads() || draws + c.draws > caps.draws()) {
                    t = c.fallback ? Tier.FALLBACK : Tier.HIDDEN;
                    demoted++;
                } else {
                    instances++;
                    quads += c.quads;
                    draws += c.draws;
                    int full = c.bones, reduced = (c.bones + REDUCED_RATE - 1) / REDUCED_RATE;
                    if (t == Tier.FULL && bones + full <= caps.bones()) bones += full;
                    else if (bones + reduced <= caps.bones()) {
                        if (t == Tier.FULL) demoted++;
                        t = Tier.REDUCED;
                        bones += reduced;
                    } else {
                        c.frozen = c.bones > 0;
                        if (c.frozen) demoted++;
                    }
                }
            }
            c.tier = t;
        }
        return demoted;
    }

    /** True when a REDUCED model evaluates its pose on {@code frame} (staggered by {@code index}). */
    public static boolean reducedTurn(long frame, int index) {
        return Math.floorMod(frame + index, REDUCED_RATE) == 0;
    }
}
