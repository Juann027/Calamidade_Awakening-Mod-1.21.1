package dev.calamidade_awakening.api.v1;

/**
 * Stateless orbit math for externally timed scenes. The host owns perspective, collision, input,
 * shake and cancellation. No film is started and no Minecraft client class is loaded.
 */
public final class ActionCamera {
    private ActionCamera() {}

    /** Incoming motion of a key. A cut holds the preceding key until the exact destination tick. */
    public enum Move {
        /** Smooth acceleration and braking. */
        SMOOTH,
        /** Uniform speed in each channel. */
        LINEAR,
        /** Instantaneous cut, with no intermediate orbit. */
        CUT,
        /** Fast pan with eased endpoints. */
        WHIP,
        /** Fast initial push followed by a soft stop. */
        PUNCH,
        /** Smooth motion preserving explicitly authored turns beyond 180 degrees. */
        SPIN
    }

    /**
     * Anchor-relative channels. Rotation follows Minecraft yaw, zero toward +Z.
     * @param orbit horizontal angle in degrees relative to the actor
     * @param distance horizontal distance in blocks, nonnegative
     * @param height camera height above the anchor in blocks
     * @param lookHeight focus height above the anchor in blocks
     * @param fov positive multiplier on the configured world FOV
     * @param roll bank in degrees
     */
    public record Pose(double orbit, double distance, double height, double lookHeight, double fov, double roll) {
        /** Reject invalid radius, lens or non-finite input. */
        public Pose {
            if (!Double.isFinite(orbit) || !Double.isFinite(distance) || distance < 0 || !Double.isFinite(height)
                    || !Double.isFinite(lookHeight) || !(fov > 0) || !Double.isFinite(fov) || !Double.isFinite(roll))
                throw new IllegalArgumentException("Invalid action camera pose");
        }

        /** XYZ offset from the scene anchor in blocks for the actor yaw in degrees. */
        public double[] offset(double yaw) {
            double r = Math.toRadians(yaw + orbit);
            return new double[] {-Math.sin(r) * distance, height, Math.cos(r) * distance};
        }
    }

    /** Signed shortest angle blend in degrees. Weight is clamped to 0..1. */
    public static double angle(double from, double to, double weight) {
        return from + Math.IEEEremainder(to - from, 360) * Math.clamp(weight, 0, 1);
    }

    private static double mix(double a, double b, double t) { return a + (b - a) * t; }
    private static double smooth(double t) { return t * t * (3 - 2 * t); }

    /** Blend orbit, radius, height, focus, lens and bank. Progress outside 0..1 selects the nearest endpoint. */
    public static Pose blend(Pose a, Pose b, double progress, Move move) {
        if (progress >= 1) return b;
        if (progress <= 0 || move == Move.CUT) return a;
        double t = switch (move) {
            case SMOOTH, SPIN -> smooth(progress);
            case LINEAR -> progress;
            case PUNCH -> 1 - Math.pow(1 - progress, 3);
            case WHIP -> smooth(smooth(progress));
            case CUT -> 0;
        };
        return new Pose(move == Move.SPIN ? mix(a.orbit, b.orbit, t) : angle(a.orbit, b.orbit, t),
            mix(a.distance, b.distance, t), mix(a.height, b.height, t), mix(a.lookHeight, b.lookHeight, t),
            mix(a.fov, b.fov, t), angle(a.roll, b.roll, t));
    }

    /** Sample an incoming move in the final travel ticks of a segment. Negative travel uses the entire segment. */
    public static Pose segment(Pose a, Pose b, double tick, int start, int end, int travel, Move move) {
        if (end <= start || !Double.isFinite(tick)) throw new IllegalArgumentException("Invalid action camera time");
        int span = travel < 0 ? end - start : Math.min(travel, end - start);
        if (tick >= end) return b;
        if (span == 0 || tick <= end - span) return a;
        return blend(a, b, (tick - (end - span)) / span, move);
    }

    /** Scene weight against live gameplay. Times are ticks. Short clips shorten both ramps proportionally. */
    public static double weight(double age, double duration, int enter, int exit) {
        if (!(duration > 0) || !Double.isFinite(age) || enter < 0 || exit < 0)
            throw new IllegalArgumentException("Invalid action camera window");
        if (age < 0 || age >= duration) return 0;
        double scale = Math.min(1, duration / Math.max(1, (double) enter + exit));
        double in = enter == 0 ? 1 : age / (enter * scale);
        double out = exit == 0 ? 1 : (duration - age) / (exit * scale);
        return smooth(Math.min(1, Math.min(in, out)));
    }

    /** Move from a live camera offset in blocks to the shot along an arc around the anchor. */
    public static Pose fromView(Pose shot, double yaw, double x, double y, double z, double weight) {
        double radius = Math.hypot(x, z);
        double orbit = radius < 1e-6 ? shot.orbit : Math.toDegrees(Math.atan2(-x, z)) - yaw;
        return blend(new Pose(orbit, radius, y, shot.lookHeight, 1, 0), shot, weight, Move.LINEAR);
    }
}
