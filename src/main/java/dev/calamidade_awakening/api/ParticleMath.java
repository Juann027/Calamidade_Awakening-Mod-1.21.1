package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.ParticleEmitter;

/**
 * Pure math of the native particle engine (0.16.8): counter-based hashing (deterministic per-particle variation),
 * birth shapes, spread cones, closed-form ballistic motion (gravity, linear drag, constant acceleration), the exact
 * constant-rate schedule, sprite frames and the cheap turbulence field of the integrated path. No Minecraft types:
 * covered by {@code ParticleCheck}.
 */
public final class ParticleMath {
    private ParticleMath() {}

    /** Hash channels of one particle (each independent). */
    public static final int SHAPE_A = 0, SHAPE_B = 1, SHAPE_C = 2, DIR_A = 3, DIR_B = 4, SPEED = 5, LIFE = 6, DENSITY = 7,
        SIZE = 8, ROTATION = 9, SPIN = 10, FRAME = 11, ALONG = 12;

    /** SplitMix64 finalizer. */
    public static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    /** Key of one emitter of one instance: instance seed, emitter index and the emitter's own seed. */
    public static long key(long instanceSeed, int emitter, int seed) {
        return mix(instanceSeed * 0x9e3779b97f4a7c15L + emitter * 0x632be59bd9b4e019L + seed);
    }

    /** Uniform value in [0, 1) for particle {@code index} on {@code channel}; identical on every client. */
    public static float unit(long key, long index, int channel) {
        long h = mix(key ^ mix(index * 0x9e3779b97f4a7c15L + channel * 0xd1b54a32d192ed03L));
        return (h >>> 40) * 0x1.0p-24f;
    }

    /** Index of the j-th particle of burst {@code burst} (separate from the continuous indices). */
    public static long burstIndex(int burst, int j) { return ((long) (burst + 1) << 40) | j; }

    /** Linear interpolation of a range by a unit value. */
    public static float lerp(float min, float max, float u) { return min + (max - min) * u; }

    /**
     * Birth offset and outward normal in the instance frame (x left, y up, z forward) for the emitter's shape, from
     * three unit values. Writes {@code out[0..2]} offset and {@code out[3..5]} unit normal. POINT, SEGMENT and BEAM
     * return a zero offset and the emitter direction. {@code scratch} holds at least 6 doubles (no allocation).
     */
    public static void shape(ParticleEmitter e, float a, float b, float c, double[] out, double[] scratch) {
        double r = e.sizeX();
        switch (e.shape()) {
            case SPHERE, HEMISPHERE -> {
                double z = 1 - 2 * a, s = Math.sqrt(Math.max(0, 1 - z * z)), phi = 2 * Math.PI * b;
                double nx = s * Math.cos(phi), ny = z, nz = s * Math.sin(phi);
                if (e.shape() == ParticleEmitter.Shape.HEMISPHERE) ny = Math.abs(ny);
                double k = e.shell() ? r : r * Math.cbrt(c);
                set(out, nx * k, ny * k, nz * k, nx, ny, nz);
            }
            case DISC, RING -> {
                double phi = 2 * Math.PI * a, cs = Math.cos(phi), sn = Math.sin(phi);
                double k = e.shape() == ParticleEmitter.Shape.RING ? r + (b - .5) * e.ringWidth()
                    : e.shell() ? r : r * Math.sqrt(b);
                set(out, cs * k, 0, sn * k, cs, 0, sn);
            }
            case BOX -> {
                double x = (2 * a - 1) * e.sizeX(), y = (2 * b - 1) * e.sizeY(), z = (2 * c - 1) * e.sizeZ();
                if (e.shell()) {
                    // Pick a face pair by the third value; place the point on that face.
                    int face = Math.min(5, (int) (c * 6));
                    double sign = (face & 1) == 0 ? 1 : -1;
                    z = (2 * frac(a * 7.31 + b) - 1) * e.sizeZ();
                    switch (face >> 1) {
                        case 0 -> x = sign * e.sizeX();
                        case 1 -> y = sign * e.sizeY();
                        default -> z = sign * e.sizeZ();
                    }
                }
                double len = Math.sqrt(x * x + y * y + z * z);
                if (len < 1e-9) set(out, 0, 0, 0, 0, 1, 0);
                else set(out, x, y, z, x / len, y / len, z / len);
            }
            case CONE -> {
                basis(e.directionX(), e.directionY(), e.directionZ(), scratch, 0, scratch, 3);
                double phi = 2 * Math.PI * a, k = r * Math.sqrt(b);
                double cs = Math.cos(phi) * k, sn = Math.sin(phi) * k;
                double[] w = scratch;
                set(out, w[0] * cs + w[3] * sn, w[1] * cs + w[4] * sn, w[2] * cs + w[5] * sn,
                    e.directionX(), e.directionY(), e.directionZ());
            }
            default -> set(out, 0, 0, 0, e.directionX(), e.directionY(), e.directionZ());
        }
    }

    private static double frac(double x) { return x - Math.floor(x); }

    private static void set(double[] o, double x, double y, double z, double nx, double ny, double nz) {
        o[0] = x; o[1] = y; o[2] = z; o[3] = nx; o[4] = ny; o[5] = nz;
    }

    /** Two unit vectors perpendicular to the unit axis (and to each other). */
    public static void basis(double ax, double ay, double az, double[] u, double[] v) { basis(ax, ay, az, u, 0, v, 0); }

    /** {@link #basis(double, double, double, double[], double[])} into arrays at offsets (no allocation). */
    public static void basis(double ax, double ay, double az, double[] u, int uo, double[] v, int vo) {
        double hx, hy, hz;
        if (Math.abs(ay) < .9) { hx = 0; hy = 1; hz = 0; } else { hx = 1; hy = 0; hz = 0; }
        // u = normalize(h × a), v = a × u
        double ux = hy * az - hz * ay, uy = hz * ax - hx * az, uz = hx * ay - hy * ax;
        double l = Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux /= l; uy /= l; uz /= l;
        u[uo] = ux; u[uo + 1] = uy; u[uo + 2] = uz;
        v[vo] = ay * uz - az * uy; v[vo + 1] = az * ux - ax * uz; v[vo + 2] = ax * uy - ay * ux;
    }

    /**
     * A direction uniformly distributed over the spherical cap of half-angle {@code halfAngle} degrees around the
     * unit axis, from two unit values; written into {@code out[0..2]}. {@code scratch} holds at least 6 doubles.
     */
    public static void cone(double ax, double ay, double az, double halfAngle, float a, float b, double[] out, double[] scratch) {
        double cosMax = Math.cos(Math.toRadians(Math.clamp(halfAngle, 0, 180)));
        double ct = 1 - a * (1 - cosMax), st = Math.sqrt(Math.max(0, 1 - ct * ct)), phi = 2 * Math.PI * b;
        basis(ax, ay, az, scratch, 0, scratch, 3);
        double[] w = scratch;
        double cs = Math.cos(phi) * st, sn = Math.sin(phi) * st;
        out[0] = ax * ct + w[0] * cs + w[3] * sn;
        out[1] = ay * ct + w[1] * cs + w[4] * sn;
        out[2] = az * ct + w[2] * cs + w[5] * sn;
    }

    /**
     * Closed-form motion after {@code t} seconds under linear drag {@code k} (per second) and constant acceleration
     * {@code a} (blocks/s², gravity included) from velocity {@code v0}: {@code out[0..2]} displacement,
     * {@code out[3..5]} velocity. Exact at any frame rate (the analytic path never integrates).
     */
    public static void ballistic(double t, double k, double vx, double vy, double vz, double ax, double ay, double az,
                                 double[] out) {
        double f1, f2, decay;
        if (k > 1e-6) {
            decay = Math.exp(-k * t);
            f1 = (1 - decay) / k;
            f2 = (t - f1) / k;
        } else {
            decay = 1;
            f1 = t;
            f2 = .5 * t * t;
        }
        out[0] = vx * f1 + ax * f2; out[1] = vy * f1 + ay * f2; out[2] = vz * f1 + az * f2;
        out[3] = vx * decay + ax * f1; out[4] = vy * decay + ay * f1; out[5] = vz * decay + az * f1;
    }

    /**
     * Continuous spawns due when the emission clock advances by {@code dtTicks} at {@code perSecond}, given the
     * fractional carry {@code carry} (0..1). Returns the new carry; the integer part of {@code carry + due} is the count.
     */
    public static double due(double carry, double perSecond, double dtTicks) {
        return carry + Math.max(0, perSecond) * Math.max(0, dtTicks) / 20.0;
    }

    /**
     * Birth time, ticks before "now", of the j-th (0-based, oldest first) of {@code count} spawns released by an
     * accumulator that ended at {@code carry} (its fractional remainder) at {@code perSecond}. Exact for a constant rate.
     */
    public static double birthAgo(int j, int count, double carry, double perSecond) {
        double perTick = perSecond / 20.0;
        return perTick <= 0 ? 0 : (count - 1 - j + carry) / perTick;
    }

    /** Sprite frame of a particle: {@code age01} life fraction, {@code seconds} its age, {@code variation} 0..1. */
    public static int frame(ParticleEmitter e, float age01, double seconds, float variation) {
        int n = e.frames();
        if (n <= 1) return 0;
        return switch (e.animation()) {
            case LIFETIME -> Math.min(n - 1, (int) (Math.clamp(age01, 0f, 1f) * n));
            case LOOP -> Math.floorMod((int) Math.floor(seconds * e.fps() + variation * n), n);
            case RANDOM -> Math.min(n - 1, (int) (variation * n));
        };
    }

    /**
     * Cheap divergence-light turbulence (sums of sines): acceleration at a point and time, written into
     * {@code out[0..2]}, magnitude about {@code strength}. Smooth in space and time, deterministic.
     */
    public static void turbulence(double x, double y, double z, double seconds, double frequency, double strength,
                                  double phase, double[] out) {
        double f = frequency, t = seconds;
        double tx = Math.sin(y * f * 1.7 + t * .9 + phase) + Math.sin(z * f * 2.3 - t * 1.1);
        double ty = Math.sin(z * f * 1.3 + t * 1.3) + Math.sin(x * f * 2.1 + t * .7 + phase);
        double tz = Math.sin(x * f * 1.9 - t * 1.2) + Math.sin(y * f * 1.1 + t * .8 + phase);
        double k = strength * .5;
        out[0] = tx * k; out[1] = ty * k; out[2] = tz * k;
    }

    /**
     * Estimated screen area of one particle, as a fraction of the screen: half-size {@code size} blocks at
     * {@code distance} blocks with the projection's vertical scale {@code m11} and {@code aspect} (width / height).
     */
    public static double coverage(double size, double distance, double m11, double aspect) {
        double s = size * m11 / Math.max(distance, 1);
        return s * s / Math.max(aspect, .1);
    }
}
