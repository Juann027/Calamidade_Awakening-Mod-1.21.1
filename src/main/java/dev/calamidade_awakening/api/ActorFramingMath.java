package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.ActorFraming;

/**
 * (0.22.0) Pure geometry of {@link ActorFraming} shots: where the camera stands and what it looks at, from the two
 * actors' bodies. World axes (x east, y up, z south), blocks, Minecraft yaw (0 faces south, 90 faces west). No
 * Minecraft types; tested by {@code CinematicCheck}.
 */
public final class ActorFramingMath {
    private ActorFramingMath() {}

    /** Height of a standard player, blocks: the size scale is a body's height over this. */
    public static final double STANDARD_HEIGHT = 1.8;
    /** Largest size scale (a 36 block tall boss). */
    public static final double MAX_SCALE = 20;
    /** Closest a two-shot gets to the midpoint, blocks. */
    public static final double MIN_TWO_SHOT = 2.5;

    /**
     * One actor's body.
     * @param x feet x, blocks
     * @param y feet y, blocks
     * @param z feet z, blocks
     * @param height bounding box height, blocks (positive)
     * @param yaw body yaw, Minecraft degrees
     */
    public record Body(double x, double y, double z, double height, double yaw) {
        /** Rejects non-finite values and a non-positive height. */
        public Body {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !(height > 0) || !Double.isFinite(height)
                || !Double.isFinite(yaw)) throw new IllegalArgumentException("Invalid actor body");
        }

        /** Height over {@link #STANDARD_HEIGHT}, clamped to 1..{@link #MAX_SCALE}. */
        public double scale() { return Math.clamp(height / STANDARD_HEIGHT, 1, MAX_SCALE); }

        /** A point {@code fraction} of the height above the feet. */
        double[] at(double fraction) { return new double[] {x, y + height * fraction, z}; }
    }

    /**
     * Camera position and focus of a framing.
     * @param camera camera position, blocks
     * @param focus point looked at, blocks
     */
    public record Frame(double[] camera, double[] focus) {}

    /** Eyes as a fraction of the body height. */
    static final double EYES = .88;
    /** Chest as a fraction of the body height. */
    static final double CHEST = .66;

    /**
     * Frames the subject and the other actor at {@code progress} (0..1, clamped) of the shot, for a vertical field of view
     * {@code fovDegrees} and a screen {@code aspect} (width over height). {@code other} may be null.
     */
    public static Frame frame(ActorFraming f, Body subject, Body other, double progress, double fovDegrees, double aspect) {
        double t = Math.clamp(Double.isFinite(progress) ? progress : 0, 0, 1);
        double ease = t * t * (3 - 2 * t);
        double k = subject.scale();
        double[] u = axis(subject, other);
        int side = f.side();
        double[] right = {-u[2], 0, u[0]};
        double[] camera, focus;
        switch (f.kind()) {
            case TWO_SHOT -> {
                Body o = other == null ? ghost(subject, u) : other;
                double[] a = subject.at((EYES + CHEST) / 2), b = o.at((EYES + CHEST) / 2);
                focus = new double[] {(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2};
                double spread = Math.hypot(b[0] - a[0], b[2] - a[2]);
                double kk = Math.max(k, o.scale());
                double half = spread / 2 + .6 * kk + .4;
                double tanV = Math.tan(Math.toRadians(Math.clamp(fovDegrees, 10, 130) / 2));
                double tanH = tanV * Math.clamp(aspect, .25, 4);
                double tall = Math.max(subject.height, o.height);
                double d = Math.max(MIN_TWO_SHOT, Math.max(half / tanH * 1.1, tall * .6 / tanV)) * f.distance();
                camera = add(focus, right[0] * side * d, -.25 * kk, right[2] * side * d);
            }
            case OVER_SHOULDER -> {
                double[] eye = subject.at(EYES);
                focus = other == null ? add(eye, u[0] * 6 * k, 0, u[2] * 6 * k) : other.at(.8);
                camera = add(eye, (-u[0] * 1.5 + right[0] * side * .6) * k * f.distance(), .1 * k,
                    (-u[2] * 1.5 + right[2] * side * .6) * k * f.distance());
            }
            case HERO -> {
                double[] dir = turn(u, side * 35);
                focus = subject.at(.8);
                double[] feet = subject.at(0);
                camera = add(feet, dir[0] * 3 * k * f.distance(), .35 * k, dir[2] * 3 * k * f.distance());
            }
            case CLOSE_UP -> {
                double[] dir = turn(u, side * 20);
                focus = subject.at(EYES);
                camera = add(focus, dir[0] * 1.1 * k * f.distance(), -.05 * k, dir[2] * 1.1 * k * f.distance());
            }
            default -> {
                double[] dir = turn(u, side * 25);
                focus = subject.at(.7);
                double[] feet = subject.at(0);
                camera = add(feet, dir[0] * 6.5 * k * f.distance(), .6 * k, dir[2] * 6.5 * k * f.distance());
            }
        }
        camera[1] += f.lift() * k;
        // Arc around the focus, then push along the focus line.
        double[] off = {camera[0] - focus[0], camera[1] - focus[1], camera[2] - focus[2]};
        if (f.arc() != 0) {
            double[] h = turn(new double[] {off[0], 0, off[2]}, f.arc() * ease);
            off[0] = h[0];
            off[2] = h[2];
        }
        double scale = 1 + (f.push() - 1) * ease;
        return new Frame(new double[] {focus[0] + off[0] * scale, focus[1] + off[1] * scale, focus[2] + off[2] * scale}, focus);
    }

    /** Horizontal unit vector from the subject toward the other actor, or along the subject's yaw when there is none. */
    static double[] axis(Body subject, Body other) {
        if (other != null) {
            double dx = other.x - subject.x, dz = other.z - subject.z, len = Math.hypot(dx, dz);
            if (len > .3) return new double[] {dx / len, 0, dz / len};
        }
        double r = Math.toRadians(subject.yaw);
        return new double[] {-Math.sin(r), 0, Math.cos(r)};
    }

    /** A standard-size stand-in four blocks (times the subject's scale) ahead of the subject. */
    private static Body ghost(Body s, double[] u) {
        double d = 4 * s.scale();
        return new Body(s.x + u[0] * d, s.y, s.z + u[2] * d, STANDARD_HEIGHT, s.yaw + 180);
    }

    /** A horizontal vector turned counterclockwise seen from above by {@code degrees}. */
    static double[] turn(double[] v, double degrees) {
        double r = Math.toRadians(degrees), c = Math.cos(r), s = Math.sin(r);
        return new double[] {v[0] * c + v[2] * s, v[1], -v[0] * s + v[2] * c};
    }

    private static double[] add(double[] p, double x, double y, double z) { return new double[] {p[0] + x, p[1] + y, p[2] + z}; }
}
