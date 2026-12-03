package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.SkyAnchor;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.SkyMotion;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure mathematics of {@link SkyMotion} (0.16.2 hotfix B): moving frames as column-major 3 × 3 rotations (object to
 * world, like {@link SkyObjectsMath#frame}) and the once-per-frame resolution of a hierarchy of sky objects. No
 * Minecraft types; checked by {@code checkBudget}.
 *
 * <p>Local convention of a moving frame: local +Z is the moving point (azimuth 0, elevation 0 of
 * {@link SkyObjectsMath#direction}), local +Y is "up", local −X is "right" (azimuth 90). The orbit frame at phase 0
 * puts the point at the zenith with "right" toward the west, the way the vanilla sun travels; {@link #orbitPoint} is the
 * single orbit formula the {@link dev.calamidade_awakening.api.v1.Celestial} custom orbits also use.
 */
public final class SkyMotionMath {
    private SkyMotionMath() {}

    /** Identity frame (FIXED). */
    public static final double[] IDENTITY = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    /** Ticks of the day clock at which an orbit's phase 0 is at the zenith (like the vanilla sun at noon). */
    public static final double NOON = 6000;

    // ------------------------------------------------------------------------------------------------ frames

    /** Column-major product {@code a · b}. */
    public static double[] multiply(double[] a, double[] b) {
        double[] o = new double[9];
        for (int c = 0; c < 3; c++) for (int r = 0; r < 3; r++)
            o[c * 3 + r] = a[r] * b[c * 3] + a[3 + r] * b[c * 3 + 1] + a[6 + r] * b[c * 3 + 2];
        return o;
    }

    /** Frame from a forward (local +Z) and an up hint (local +Y after orthogonalization); right-handed. */
    public static double[] fromForwardUp(double[] f, double[] upHint) {
        double[] z = SkyObjectsMath.unit(f);
        double d = upHint[0] * z[0] + upHint[1] * z[1] + upHint[2] * z[2];
        double[] y = {upHint[0] - z[0] * d, upHint[1] - z[1] * d, upHint[2] - z[2] * d};
        double l = Math.sqrt(y[0] * y[0] + y[1] * y[1] + y[2] * y[2]);
        if (l < 1e-6) {
            // The hint is along the forward axis: any perpendicular will do (north, or east at the poles of north).
            double[] alt = Math.abs(z[2]) < .9 ? new double[] {0, 0, -1} : new double[] {1, 0, 0};
            return fromForwardUp(f, alt);
        }
        y[0] /= l; y[1] /= l; y[2] /= l;
        double[] x = {y[1] * z[2] - y[2] * z[1], y[2] * z[0] - y[0] * z[2], y[0] * z[1] - y[1] * z[0]};
        return new double[] {x[0], x[1], x[2], y[0], y[1], y[2], z[0], z[1], z[2]};
    }

    /** Upright frame at a world direction: up toward the zenith (toward the north when looking straight up or down). */
    public static double[] upright(double[] forward) {
        return fromForwardUp(forward, Math.abs(forward[1]) > .999 ? new double[] {0, 0, -1} : new double[] {0, 1, 0});
    }

    /** Turn about the frame's own forward axis (roll), degrees, applied on the right: {@code m · Rz(degrees)}. */
    public static double[] roll(double[] m, double degrees) {
        if (degrees == 0) return m;
        double a = Math.toRadians(degrees), c = Math.cos(a), s = Math.sin(a);
        return multiply(m, new double[] {c, s, 0, -s, c, 0, 0, 0, 1});
    }

    /** Local frame inside {@code parent} at the relative direction (azimuth, elevation), up toward the parent's up. */
    public static double[] at(double[] parent, double azimuth, double elevation) {
        if (azimuth == 0 && elevation == 0) return parent;
        double[] local = fromForwardUp(SkyObjectsMath.direction(azimuth, elevation), new double[] {0, 1, 0});
        return multiply(parent, local);
    }

    /** Forward (moving point) of a frame. */
    public static double[] forward(double[] m) { return new double[] {m[6], m[7], m[8]}; }

    // ------------------------------------------------------------------------------------------------ orbits

    /**
     * Orbit frame: {@code Ry(node) · Rx(inclination) · Rz(angle) · M0}, with {@code M0} putting the point at the zenith,
     * up toward the north and right toward the west. Angle in radians (0 = zenith, π/2 = west, like the vanilla sun).
     */
    public static double[] orbitFrame(double angle, double inclination, double node) {
        double c = Math.cos(angle), s = Math.sin(angle);
        // Rz(angle) · M0: M0 columns X=(1,0,0), Y=(0,0,-1), Z=(0,1,0).
        double[] m = {c, s, 0, 0, 0, -1, -s, c, 0};
        if (inclination != 0) {
            double i = Math.toRadians(inclination), ci = Math.cos(i), si = Math.sin(i);
            // Rx: (x, y, z) -> (x, y ci - z si, y si + z ci); y toward +z (south) when positive.
            for (int k = 0; k < 9; k += 3) {
                double y = m[k + 1], z = m[k + 2];
                m[k + 1] = y * ci - z * si;
                m[k + 2] = y * si + z * ci;
            }
        }
        if (node != 0) {
            double n = Math.toRadians(node), cn = Math.cos(n), sn = Math.sin(n);
            // Ry(-node) as SkyObjectsMath.frame: x' = x cn - z sn, z' = x sn + z cn (south toward west when positive).
            for (int k = 0; k < 9; k += 3) {
                double x = m[k], z = m[k + 2];
                m[k] = x * cn - z * sn;
                m[k + 2] = x * sn + z * cn;
            }
        }
        return m;
    }

    /**
     * Point of an orbit at {@code turns} (0 = zenith, 0.25 = west) with the plane tilted by {@code inclination} degrees
     * about the east-west axis (south when positive): the formula of the celestial custom orbits, {@code x = -sin a,
     * y = cos a cos i, z = cos a sin i}.
     */
    public static double[] orbitPoint(double turns, double inclination, double node) {
        return forward(orbitFrame(turns * Math.PI * 2, inclination, node));
    }

    /**
     * Angle of an orbit or a satellite, radians: {@code 2π · ticks · speed / period} (negated when retrograde) plus the
     * phase. {@code ticks}: day time minus {@link #NOON} on the world clock, the instance age on the instance clock.
     */
    public static double angle(SkyMotion m, double ticks) {
        double turns = ticks * m.speed() / m.period();
        turns -= Math.floor(turns);   // keeps precision on long-running worlds
        double a = turns * Math.PI * 2;
        return (m.retrograde() ? -a : a) + Math.toRadians(m.phase());
    }

    /**
     * Satellite placement inside the parent's anchor frame at angle {@code a} (radians, 0 = to the right, π/2 = up):
     * relative azimuth and elevation (degrees) and whether it is in front of the parent ({@code [az, el, front]}). With
     * a positive inclination the upper half of the circle is tilted away from the viewer (behind the parent).
     */
    public static double[] satellite(double radius, double inclination, double a) {
        double i = Math.toRadians(inclination);
        double az = radius * Math.cos(a), el = radius * Math.sin(a) * Math.cos(i);
        double depth = -Math.sin(a) * Math.sin(i);
        return new double[] {az, el, depth >= 0 ? 1 : 0};
    }

    // ------------------------------------------------------------------------------------------------ hierarchy

    /** The frame and visibility of the sun or the moon as drawn this frame, or null when it has none (no day cycle). */
    public record Body(double[] frame, float visibility) {}

    /**
     * One sky object of the frame for {@link #resolve}: its source group (instance, event or profile state), its id
     * (or null), its motion (null = legacy: {@code celestial} decides FIXED or CELESTIAL), its turn about the vertical
     * (rotation + spin, degrees), the relative point children attach to (azimuth, elevation in its own frame), its own
     * clock (instance age, ticks) and its own visibility (0..1). Results are written into {@code frame},
     * {@code visibility}, {@code front} and {@code parent}.
     */
    public static final class Node {
        public final long group;
        public final String id;
        public final SkyMotion motion;
        public final boolean celestial;
        public final double turn, anchorAzimuth, anchorElevation, ageTicks;
        public final float ownVisibility;
        /** Resolved object-to-world frame (directions of the object are read in it), or null when hidden. */
        public double[] frame;
        /** Visibility factor from the parent (1 unless inherited). */
        public float visibility = 1;
        /** Satellite of an object parent: true in front of it, false behind it. */
        public boolean front = true;
        /** Resolved object parent (satellite draw order), or null. */
        public Node parent;
        /** True when the motion failed (missing parent, cycle, too deep) and the fallback was used. */
        public boolean fellBack;
        int state;
        boolean broken;
        /** Frame children attach to: this frame, turned, at the attachment point (shared by all children). */
        public double[] anchor;
        /**
         * 0.17.0: sockets of a sky model, or null: a bone or locator name to its direction {azimuth, elevation} (degrees)
         * in this node's own frame, or null when it has no such socket. Children anchored with
         * {@link SkyAnchor#socket(String, String)} attach there instead of at {@link #anchor} (there when the socket is unknown).
         */
        public java.util.function.Function<String, double[]> sockets;

        public Node(long group, String id, SkyMotion motion, boolean celestial, double turn, double anchorAzimuth,
                    double anchorElevation, double ageTicks, float ownVisibility) {
            this.group = group; this.id = id; this.motion = motion; this.celestial = celestial; this.turn = turn;
            this.anchorAzimuth = anchorAzimuth; this.anchorElevation = anchorElevation; this.ageTicks = ageTicks;
            this.ownVisibility = ownVisibility;
        }
    }

    /**
     * Resolves every node once: parents before children (memoized, so a planet and its rings share one orbital
     * calculation), object parents looked up in the same group first, then in the whole list (in list order: pass the
     * most important first); chains longer than {@link SkyMotion#MAX_DEPTH}, cycles and missing parents use the motion's
     * {@link SkyMotion.Fallback}. {@code dayTime} is the client's day clock (ticks, partial included), {@code timeOfDay}
     * the game's eased time of day (NaN without a day cycle). Returns the number of nodes that fell back.
     */
    public static int resolve(List<Node> nodes, double dayTime, double timeOfDay, Body sun, Body moon) {
        Map<String, List<Node>> byId = new HashMap<>();
        for (Node n : nodes) {
            n.state = 0; n.frame = null; n.anchor = null; n.visibility = 1; n.front = true; n.parent = null; n.fellBack = false;
            if (n.id != null) byId.computeIfAbsent(n.id, k -> new ArrayList<>(1)).add(n);
        }
        // Chains are checked before anything is resolved, so the result never depends on the visiting order: a node
        // whose chain of object parents loops back or is longer than MAX_DEPTH links is broken and falls back.
        for (Node n : nodes) n.broken = brokenChain(n, byId);
        int failures = 0;
        for (Node n : nodes) {
            visit(n, byId, dayTime, timeOfDay, sun, moon);
            if (n.fellBack) failures++;
        }
        return failures;
    }

    /** True when the chain of object parents from {@code n} loops or has more than {@link SkyMotion#MAX_DEPTH} links. */
    private static boolean brokenChain(Node n, Map<String, List<Node>> byId) {
        Node at = n;
        for (int links = 0; ; links++) {
            SkyMotion m = at.motion;
            if (m == null || m.parent() == null || m.parent().kind() != SkyAnchor.Kind.OBJECT) return false;
            Node p = find(at, m.parent().id(), byId);
            if (p == null) return false;   // missing parent: handled (fallback) at resolution, not a broken chain
            if (p == n || links + 1 > SkyMotion.MAX_DEPTH) return true;
            at = p;
        }
    }

    private static void visit(Node n, Map<String, List<Node>> byId, double dayTime, double timeOfDay, Body sun, Body moon) {
        if (n.state != 0) return;
        n.state = 1;
        SkyMotion m = n.motion;
        double[] turn = SkyObjectsMath.frame(Double.NaN, false, n.turn);
        if (m == null || m.mode() == SkyMotion.Mode.FIXED || m.mode() == SkyMotion.Mode.CELESTIAL) {
            boolean celestial = m == null ? n.celestial : m.mode() == SkyMotion.Mode.CELESTIAL;
            n.frame = SkyObjectsMath.frame(timeOfDay, celestial, 0);
        } else if (m.mode() == SkyMotion.Mode.ORBIT) {
            double ticks = m.clock() == SkyImage.Clock.WORLD ? dayTime - NOON : n.ageTicks;
            n.frame = roll(orbitFrame(angle(m, ticks), m.inclination(), m.node()), m.orientation());
        } else {
            double[] parentAnchor;
            float parentVisibility;
            SkyAnchor anchor = m.parent();
            if (n.broken) {
                parentAnchor = null;
                parentVisibility = 0;
            } else if (anchor.kind() == SkyAnchor.Kind.OBJECT) {
                Node p = find(n, anchor.id(), byId);
                if (p != null) visit(p, byId, dayTime, timeOfDay, sun, moon);
                parentAnchor = p == null || p.frame == null ? null : p.anchor;
                if (parentAnchor != null && anchor.bone() != null) {
                    // A socket not resolved yet (model loading) or missing attaches to the model's center.
                    double[] at = socket(p, anchor.bone());
                    if (at != null) parentAnchor = at;
                }
                parentVisibility = p == null ? 0 : p.ownVisibility * p.visibility;
                n.parent = parentAnchor == null ? null : p;
            } else {
                Body b = anchor.kind() == SkyAnchor.Kind.SUN ? sun : moon;
                parentAnchor = b == null ? null : b.frame();
                parentVisibility = b == null ? 0 : b.visibility();
            }
            if (parentAnchor == null) {
                n.fellBack = true;
                n.frame = m.fallback() == SkyMotion.Fallback.FIXED ? IDENTITY : null;
            } else {
                double[] base = m.inheritRotation() ? parentAnchor : upright(forward(parentAnchor));
                if (m.mode() == SkyMotion.Mode.SATELLITE) {
                    double ticks = m.clock() == SkyImage.Clock.WORLD ? dayTime - NOON : n.ageTicks;
                    double[] s = satellite(m.radius(), m.inclination(), angle(m, ticks));
                    base = at(base, s[0], s[1]);
                    n.front = s[2] > 0;
                }
                n.frame = roll(base, m.orientation());
                if (m.inheritVisibility()) n.visibility = Math.clamp(parentVisibility, 0f, 1f);
            }
        }
        if (n.frame != null) {
            double[] withTurn = n.turn == 0 ? n.frame : multiply(n.frame, turn);
            n.anchor = at(withTurn, n.anchorAzimuth, n.anchorElevation);
        }
        n.state = 2;
    }

    /** 0.17.0: the frame at a parent's socket (its own frame, turned, at the socket's direction), or null when missing. */
    private static double[] socket(Node p, String bone) {
        double[] local = p.sockets == null ? null : p.sockets.apply(bone);
        if (local == null) return null;
        double[] withTurn = p.turn == 0 ? p.frame : multiply(p.frame, SkyObjectsMath.frame(Double.NaN, false, p.turn));
        return at(withTurn, local[0], local[1]);
    }

    /** Parent by id: the same group first, then the first in list order; never the child itself. */
    private static Node find(Node child, String id, Map<String, List<Node>> byId) {
        List<Node> list = byId.get(id);
        if (list == null) return null;
        for (Node p : list) if (p.group == child.group && p != child) return p;
        for (Node p : list) if (p != child) return p;
        return null;
    }
}
