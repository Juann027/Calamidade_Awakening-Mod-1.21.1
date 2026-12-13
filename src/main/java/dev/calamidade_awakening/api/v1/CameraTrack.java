package dev.calamidade_awakening.api.v1;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * Immutable shot-local animation. Position offsets use scene axes before targeting, angles use
 * Minecraft degrees after aiming. Curves belong to the arriving key. Sampleable in any order.
 */
public final class CameraTrack {
    /**
     * A camera key in shot-local time.
     * @param x scene X offset in scene units
     * @param y scene Y offset in scene units
     * @param z scene Z offset in scene units
     * @param yaw horizontal offset in degrees
     * @param pitch vertical offset in degrees
     * @param roll bank in degrees
     * @param fovDelta vertical field of view adjustment in degrees
     * @param shake peak angular vibration in degrees, 0..20
     * @param bars letterbox height per edge as a fraction of screen height, 0..0.4
     */
    public record Frame(double x, double y, double z, double yaw, double pitch, double roll,
                        double fovDelta, double shake, double bars) {
        /** Finite channels. Shake 0..20 degrees and bars 0..0.4 of screen height. */
        public Frame {
            for (double v : new double[]{x,y,z,yaw,pitch,roll,fovDelta})
                if (!Double.isFinite(v)) throw new IllegalArgumentException("Non-finite camera channel");
            if (!(shake >= 0 && shake <= 20 && bars >= 0 && bars <= .4))
                throw new IllegalArgumentException("Invalid shake or letterbox");
        }

        private Quaterniond rotation() {
            return new Quaterniond().rotationYXZ(Math.toRadians(-yaw), Math.toRadians(pitch), Math.toRadians(roll));
        }
    }

    /** Normalized time mapping. The endpoints are pinned and intermediate values may overshoot. */
    @FunctionalInterface
    public interface Curve {
        /** Map progress in 0..1 to a mix weight. */
        double apply(double t);
    }

    /** Cubic Bezier timing with both X handles in 0..1. */
    public static Curve bezier(double x1, double y1, double x2, double y2) {
        if (!(x1 >= 0 && x1 <= 1 && x2 >= 0 && x2 <= 1 && Double.isFinite(y1) && Double.isFinite(y2)))
            throw new IllegalArgumentException("Invalid Bezier handles");
        return t -> {
            if (t <= 0 || t >= 1) return t;
            double lo = 0, hi = 1;
            for (int i = 0; i < 24; i++) {
                double u = (lo + hi) / 2;
                if (cubic(u, x1, x2) < t) lo = u;
                else hi = u;
            }
            return cubic((lo + hi) / 2, y1, y2);
        };
    }

    private static double cubic(double t, double a, double b) {
        double s = 1 - t;
        return t * (3 * s * (s * a + t * b) + t * t);
    }

    /** Cubic Hermite timing with normalized endpoint slopes. */
    public static Curve hermite(double in, double out) {
        if (!Double.isFinite(in) || !Double.isFinite(out)) throw new IllegalArgumentException("Invalid slope");
        return t -> cubic(t, in / 3, 1 - out / 3);
    }

    /** Damped step response. Decay 0.1..50 and oscillations 0..10 per segment. Zero cycles gives critical damping. */
    public static Curve spring(double decay, double cycles) {
        if (!(decay >= .1 && decay <= 50 && cycles >= 0 && cycles <= 10))
            throw new IllegalArgumentException("Invalid spring");
        double w = cycles * Math.PI * 2;
        Curve response = t -> 1 - Math.exp(-decay * t) * (w == 0 ? 1 + decay * t
            : Math.cos(w * t) + decay * Math.sin(w * t) / w);
        double end = response.apply(1);
        return t -> response.apply(t) / end;
    }

    /** Critically damped SmoothDamp timing over a key interval, with no accumulated frame state. */
    public static Curve smoothDamp(double decay) { return spring(decay, 0); }

    private record Key(int tick, Frame frame, Curve curve) {}
    private final List<Key> keys;
    private CameraTrack(Builder b) { keys = List.copyOf(b.keys); }

    /** A new track with up to 64 keys. */
    public static Builder builder() { return new Builder(); }

    /** Keys in strictly increasing shot-local ticks. Repeat a frame to hold it. */
    public static final class Builder {
        private final List<Key> keys = new ArrayList<>();
        private Builder() {}

        /** Append a frame at 0..12000 ticks with an incoming time curve. */
        public Builder key(int tick, Frame frame, Curve curve) {
            if (keys.size() >= 64 || tick < 0 || tick > 12000 || !keys.isEmpty() && tick <= keys.getLast().tick)
                throw new IllegalArgumentException("Invalid camera key time or count");
            keys.add(new Key(tick, Objects.requireNonNull(frame), Objects.requireNonNull(curve)));
            return this;
        }

        /** Snapshot this track. At least one frame is required. */
        public CameraTrack build() {
            if (keys.isEmpty()) throw new IllegalStateException("Empty camera track");
            return new CameraTrack(this);
        }
    }

    private static double mix(double a, double b, double t) { return a + (b - a) * t; }

    /** Sample fractional shot ticks, clamping outside the track. Rotation follows the shortest quaternion arc. */
    public Frame at(double tick) {
        if (!Double.isFinite(tick)) throw new IllegalArgumentException("Invalid camera time");
        Key a = keys.getFirst();
        if (tick <= a.tick) return a.frame;
        for (int i = 1; i < keys.size(); i++) {
            Key b = keys.get(i);
            if (tick == b.tick) return b.frame;
            if (tick < b.tick) {
                double u = (tick - a.tick) / (b.tick - a.tick);
                double t = b.curve.apply(u);
                if (!Double.isFinite(t)) t = u;
                t = Math.clamp(t, -2, 3);
                Frame p = a.frame, q = b.frame;
                Vector3d r = p.rotation().slerp(q.rotation(), t).getEulerAnglesYXZ(new Vector3d());
                return new Frame(mix(p.x,q.x,t), mix(p.y,q.y,t), mix(p.z,q.z,t),
                    -Math.toDegrees(r.y), Math.toDegrees(r.x), Math.toDegrees(r.z),
                    mix(p.fovDelta,q.fovDelta,t), Math.clamp(mix(p.shake,q.shake,t), 0, 20),
                    Math.clamp(mix(p.bars,q.bars,t), 0, .4));
            }
            a = b;
        }
        return a.frame;
    }
}
