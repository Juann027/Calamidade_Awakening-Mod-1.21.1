package dev.calamidade_awakening.api.v1;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A native particle emitter (0.16.8 experimental): a reusable, immutable description of how one emitter of an effect
 * spawns, moves and draws its particles. Attach up to {@value #MAX_PER_EFFECT} with
 * {@link Effects#particles(net.minecraft.resources.ResourceLocation, ParticleEmitter...)}.
 *
 * <p><b>What it is for.</b> Mass populations of small, short-lived sprites: sparks, embers, smoke, dust, debris,
 * plasma motes, converging energy. Each client simulates the particles from the synchronized instance clock (no packet
 * per particle, no Java object per particle: compact pooled arrays) and draws every emitter in the trail lane's shared
 * batch (one vertex buffer, a few draw calls, the same {@code trail} shader). A single large glowing shape is a
 * {@link Primitive}; a continuous ribbon is a {@link Trail}; a mark on a surface is a {@link Decal}; light on the world is
 * a {@link Light}. Particles never create any of those per particle.
 *
 * <p><b>Cheap path.</b> An emitter without turbulence, attraction, orbit or collision is <i>analytic</i>: each particle
 * stores only its spawn data, and its position at any age is computed in closed form (gravity, drag and a constant
 * acceleration), so it costs nothing to simulate and is identical at any frame rate. Any of
 * {@link Builder#turbulence}, {@link Builder#attract}, {@link Builder#orbit} or {@link Builder#collide} switches the
 * emitter to the <i>integrated</i> path (bounded sub-steps, counted separately in F7).
 *
 * <p><b>Determinism.</b> Every spawned particle has an index; its position, direction, speed, lifetime, size, rotation,
 * spin and sprite are derived from a hash of the instance seed, the emitter index, {@link Builder#seed} and that index.
 * Constant-rate emission spawns at exact times, so two clients (and a late joiner, which reconstructs the analytic
 * population alive at its arrival) see the same particles.
 *
 * <p><b>Life cycle.</b> Emission follows the timeline only: the window ({@link Builder#window}, {@link Builder#startAt},
 * {@link Builder#stopAt}), the phase weight ({@link Builder#emitPhase}) and the {@link Param#RATE} track (0 pauses,
 * any positive value resumes). Stopping emission never removes particles: they live out their lifetime. When the
 * instance ends (any end: natural expiry, stop, range exit, anchor removal), the emitter applies its
 * {@link Cancel} policy, the same for every end and never guessed from timing: {@link Cancel#DRAIN} (default) stops
 * emission and lets the particles decay for at most {@link Builder#aftermath} ticks; {@link Cancel#CLEAR} removes them at
 * once. A level change, logout, resource reload or the trails option turned off clears everything.
 *
 * <pre>{@code
 * Effects.particles(ID,
 *     ParticleEmitter.at(Point.center(0, .2, 0)).sphere(.4f).burst(120).speed(4, 9).gravity(14).drag(1.5f)
 *         .lifetime(14, 26).size(.04f, .08f).colors(0xffffffff, 0xffffc060, 0xffff4010).blend(Trail.Blend.ADDITIVE)
 *         .intensity(3).facing(ParticleEmitter.Facing.VELOCITY).stretch(.03f).build());
 * }</pre>
 */
public final class ParticleEmitter {
    /** Most emitters per effect. */
    public static final int MAX_PER_EFFECT = 16;
    /** Most live particles of one emitter in one instance. */
    public static final int MAX_PARTICLES = 4096;
    /** Longest particle lifetime, ticks. */
    public static final int MAX_LIFETIME = 400;
    /** Highest emission rate, particles per second. */
    public static final float MAX_RATE = 4000f;
    /** Largest burst, particles. */
    public static final int MAX_BURST = 4096;
    /** Most bursts per emitter. */
    public static final int MAX_BURSTS = 8;
    /** Longest aftermath after the instance ends, ticks. */
    public static final int MAX_AFTERMATH = 200;
    /** Largest particle half-size, blocks. */
    public static final float MAX_SIZE = 16f;
    /** Largest emitter shape extent, blocks (0.22.x: 256, was 128, so a ring can follow a radius-200 rim). */
    public static final float MAX_EXTENT = 256f;
    /** Highest body intensity (linear multiplier of the texture color). */
    public static final float MAX_INTENSITY = 8f;
    /** Most collision bounces before a particle settles. */
    public static final int MAX_BOUNCES = 8;

    private static final Pattern NAME = Pattern.compile("[a-z0-9_]{1,64}");

    /** Where particles are born, in the instance frame (x left, y up, z forward) around the emitter point. */
    public enum Shape {
        /** At the point. */
        POINT,
        /** Inside (or on the shell of) a sphere. */
        SPHERE,
        /** Upper half of a sphere (instance up). */
        HEMISPHERE,
        /** Horizontal disc (instance plane x/z). */
        DISC,
        /** Horizontal ring (the disc's edge, with a width). */
        RING,
        /** Axis-aligned box in the instance frame. */
        BOX,
        /** A disc at the point; directions inside a cone around {@link Builder#direction}. */
        CONE,
        /** Along the segment between two points (moving points follow every frame). */
        SEGMENT,
        /** Along the drawn span of a beam of the same effect (curved beam paths included). */
        BEAM
    }

    /** Simulation space. */
    public enum Space {
        /** Particles keep their world position after birth (sparks left behind by a moving weapon). Default. */
        WORLD,
        /** Particles move with the emitter point (an aura carried by an entity). */
        EMITTER
    }

    /** How a particle quad is oriented. */
    public enum Facing {
        /** Faces the camera (default), rotated by its rotation and spin. */
        CAMERA,
        /** Stretched along its screen-projected velocity (streaks, sparks, rain); see {@link Builder#stretch}. */
        VELOCITY,
        /** Lies flat in the instance's horizontal plane (ground dust, ripples). */
        FLAT,
        /** Upright in the instance's left/up plane, facing the instance forward. */
        ORIENTED
    }

    /** Optional block collision; bounded per frame and off by default. */
    public enum Collision {
        /** No collision (default). */
        NONE,
        /** Bounces off block collision boxes with the restitution; settles after {@link Builder#collide} bounces. */
        BOUNCE,
        /** Stops on the first contact and rests there for the rest of its life. */
        SETTLE
    }

    /** What happens to live particles when the instance ends (every end alike). */
    public enum Cancel {
        /** Emission stops; particles decay naturally for at most the aftermath (default). */
        DRAIN,
        /** Particles are removed at once. */
        CLEAR
    }

    /** Sprite-sheet animation. */
    public enum Animation {
        /** The frames play once over the particle's life (default). */
        LIFETIME,
        /** The frames loop at {@link Builder#sheet}'s frames per second. */
        LOOP,
        /** Each particle keeps one random frame (Minecraft style variety). */
        RANDOM
    }

    /** Timeline-driven multipliers of an emitter. */
    public enum Param {
        /** Emission rate multiplier, 0..16 (0 pauses emission). */
        RATE(0, 16),
        /** Spawn speed multiplier, 0..16. */
        SPEED(0, 16),
        /** Particle size multiplier, 0..16. */
        SIZE(0, 16),
        /** Particle opacity multiplier, 0..1. */
        ALPHA(0, 1),
        /** Body intensity multiplier, 0..16. */
        INTENSITY(0, 16),
        /** Overall weight 0..1 (multiplies rate and opacity). */
        WEIGHT(0, 1);

        /** Accepted range of the track's value. */
        public final float min, max;

        Param(float min, float max) { this.min = min; this.max = max; }

        /** Clamps a track value to the range. */
        public float clamp(float value) { return Float.isNaN(value) ? min : Math.clamp(value, min, max); }
    }

    /**
     * One burst: {@code count} particles when the timeline reaches {@code tick}, or the tick of {@code marker} when it
     * is not null (a burst at tick 0 without a marker fires when the instance starts).
     *
     * @param marker timeline marker that fires the burst, or null to use {@code tick}
     * @param tick   timeline tick of the burst when there is no marker (ticks, >= 0)
     * @param count  particles spawned, 1..{@value ParticleEmitter#MAX_BURST}
     */
    public record Burst(String marker, int tick, int count) {}

    /**
     * Timeline values of an emitter at one moment.
     *
     * @param rate      emission rate multiplier (window, phase, RATE and WEIGHT included; 0 = not emitting)
     * @param speed     spawn speed multiplier
     * @param size      size multiplier
     * @param alpha     opacity multiplier (ALPHA × WEIGHT)
     * @param intensity body intensity multiplier
     */
    public record State(float rate, float speed, float size, float alpha, float intensity) {
        /** True when the emitter spawns at this moment. */
        public boolean emitting() { return rate > 1e-4f; }
    }

    private final Shape shape;
    private final Point at, to;
    private final Beam beam;
    private final float sizeX, sizeY, sizeZ, coneAngle, ringWidth;
    private final boolean shell;
    private final float rate;
    private final List<Burst> bursts;
    private final int windowStart, windowEnd;
    private final String startMarker, stopMarker, emitPhase;
    private final int lifeMin, lifeMax, maxParticles, aftermath, seed, maxBounces;
    private final float speedMin, speedMax, dirX, dirY, dirZ, spread, radial, inherit;
    private final float gravity, drag, accX, accY, accZ, turbulence, turbulenceFrequency, attractStrength, orbit;
    private final Point attract;
    private final Space space;
    private final float sizeMin, sizeMax, rotMin, rotMax, spinMin, spinMax, intensity, stretch, restitution;
    private final Trail.Curve sizeCurve, alphaCurve;
    private final int[] colors;
    private final String texture;
    private final int columns, rows, frames;
    private final float fps;
    private final Animation animation;
    private final boolean pixelated, lit, overlay;
    private final Trail.Blend blend;
    private final Facing facing;
    private final Collision collision;
    private final Cancel cancel;
    private final Light.Priority priority;
    private final Primitive look;
    private final Map<Param, String> tracks;

    private ParticleEmitter(Builder b) {
        shape = b.shape; at = b.at; to = b.to; beam = b.beam;
        sizeX = b.sizeX; sizeY = b.sizeY; sizeZ = b.sizeZ; coneAngle = b.coneAngle; ringWidth = b.ringWidth; shell = b.shell;
        rate = b.rate; bursts = List.copyOf(b.bursts);
        windowStart = b.windowStart; windowEnd = b.windowEnd; startMarker = b.startMarker; stopMarker = b.stopMarker;
        emitPhase = b.emitPhase;
        lifeMin = b.lifeMin; lifeMax = b.lifeMax; maxParticles = b.maxParticles; aftermath = b.aftermath; seed = b.seed;
        maxBounces = b.maxBounces;
        speedMin = b.speedMin; speedMax = b.speedMax; spread = b.spread; radial = b.radial; inherit = b.inherit;
        double len = Math.sqrt(b.dirX * b.dirX + b.dirY * b.dirY + b.dirZ * b.dirZ);
        dirX = (float) (b.dirX / len); dirY = (float) (b.dirY / len); dirZ = (float) (b.dirZ / len);
        gravity = b.gravity; drag = b.drag; accX = b.accX; accY = b.accY; accZ = b.accZ;
        turbulence = b.turbulence; turbulenceFrequency = b.turbulenceFrequency;
        attract = b.attract; attractStrength = b.attractStrength; orbit = b.orbit; space = b.space;
        sizeMin = b.sizeMin; sizeMax = b.sizeMax; rotMin = b.rotMin; rotMax = b.rotMax; spinMin = b.spinMin; spinMax = b.spinMax;
        intensity = b.intensity; stretch = b.stretch; restitution = b.restitution;
        sizeCurve = b.sizeCurve; alphaCurve = b.alphaCurve; colors = b.colors.clone();
        texture = b.texture; columns = b.columns; rows = b.rows; frames = b.frames; fps = b.fps; animation = b.animation;
        pixelated = b.pixelated; lit = b.lit; overlay = b.overlay; blend = b.blend; facing = b.facing;
        collision = b.collision; cancel = b.cancel; priority = b.priority; look = b.look;
        tracks = Collections.unmodifiableMap(new EnumMap<>(b.tracks));
    }

    // ------------------------------------------------------------------------------------------------ factories

    /** An emitter at a point (moving anchors, sockets and terrain fronts follow every frame). Shape {@link Shape#POINT}. */
    public static Builder at(Point point) {
        return new Builder(Shape.POINT, Objects.requireNonNull(point, "point"), null, null);
    }

    /** An emitter along the segment from {@code from} to {@code to} (a weapon's edge, a crack, a fixed beam). */
    public static Builder between(Point from, Point to) {
        return new Builder(Shape.SEGMENT, Objects.requireNonNull(from, "from"), Objects.requireNonNull(to, "to"), null);
    }

    /**
     * An emitter along the drawn span of {@code beam}, which must be one of the beams registered for the same effect
     * (its endpoints, track offsets, reveal, retraction and curved {@link BeamPath} are followed every frame).
     */
    public static Builder along(Beam beam) {
        Objects.requireNonNull(beam, "beam");
        return new Builder(Shape.BEAM, beam.from(), beam.to(), beam);
    }

    // ------------------------------------------------------------------------------------------------ accessors

    /** Emission shape. */
    public Shape shape() { return shape; }
    /** Emitter point (the first point of a segment or beam). */
    public Point at() { return at; }
    /** Second point of a segment or beam (null otherwise). */
    public Point to() { return to; }
    /** Beam followed by a {@link Shape#BEAM} emitter (null otherwise). */
    public Beam beam() { return beam; }
    /** Shape extents, blocks: radius (sphere, hemisphere, disc, ring, cone) or half-sizes x/y/z (box). */
    public float sizeX() { return sizeX; }
    /** Box half-height, blocks. */
    public float sizeY() { return sizeY; }
    /** Box half-depth, blocks. */
    public float sizeZ() { return sizeZ; }
    /** Cone half-angle, degrees. */
    public float coneAngle() { return coneAngle; }
    /** Ring band width, blocks. */
    public float ringWidth() { return ringWidth; }
    /** True when particles are born on the shape's surface only. */
    public boolean shell() { return shell; }
    /** Continuous rate, particles per second (0 = bursts only). */
    public float rate() { return rate; }
    /** Bursts, in declaration order. */
    public List<Burst> bursts() { return bursts; }
    /** Emission window start, ticks of the timeline (or −1 when {@link #startMarker()} sets it). */
    public int windowStart() { return windowStart; }
    /** Emission window end, ticks of the timeline (−1 = the end of the timeline). */
    public int windowEnd() { return windowEnd; }
    /** Marker that opens the window (null without one). */
    public String startMarker() { return startMarker; }
    /** Marker that closes the window (null without one). */
    public String stopMarker() { return stopMarker; }
    /** Phase whose weight scales the rate (null = always 1). */
    public String emitPhase() { return emitPhase; }
    /** Shortest lifetime, ticks. */
    public int lifetimeMin() { return lifeMin; }
    /** Longest lifetime, ticks. */
    public int lifetimeMax() { return lifeMax; }
    /** Most live particles of this emitter in one instance. */
    public int maxParticles() { return maxParticles; }
    /** Ticks live particles may outlive the instance with {@link Cancel#DRAIN}. */
    public int aftermath() { return aftermath; }
    /** Extra seed mixed into the instance seed. */
    public int seed() { return seed; }
    /** Slowest spawn speed, blocks per second. */
    public float speedMin() { return speedMin; }
    /** Fastest spawn speed, blocks per second. */
    public float speedMax() { return speedMax; }
    /** Unit spawn direction in the instance frame, x. */
    public float directionX() { return dirX; }
    /** Unit spawn direction, y. */
    public float directionY() { return dirY; }
    /** Unit spawn direction, z. */
    public float directionZ() { return dirZ; }
    /** Half-angle of the random cone around the direction, degrees (180 = every direction). */
    public float spread() { return spread; }
    /** Extra speed outward from the shape's center, blocks per second. */
    public float radial() { return radial; }
    /** Fraction of the emitter point's own velocity given to new particles. */
    public float inherit() { return inherit; }
    /** Gravity, blocks per second squared (positive pulls down). */
    public float gravity() { return gravity; }
    /** Linear drag, per second. */
    public float drag() { return drag; }
    /** Constant acceleration in the instance frame, x (blocks/s²). */
    public float accelerationX() { return accX; }
    /** Constant acceleration, y. */
    public float accelerationY() { return accY; }
    /** Constant acceleration, z. */
    public float accelerationZ() { return accZ; }
    /** Turbulence acceleration, blocks per second squared. */
    public float turbulence() { return turbulence; }
    /** Turbulence spatial frequency, per block. */
    public float turbulenceFrequency() { return turbulenceFrequency; }
    /** Attraction target (null without one). */
    public Point attractor() { return attract; }
    /** Attraction strength, blocks/s² (negative repels). */
    public float attractStrength() { return attractStrength; }
    /** Orbit around the emitter's up axis, degrees per second. */
    public float orbit() { return orbit; }
    /** Simulation space. */
    public Space space() { return space; }
    /** Smallest half-size, blocks. */
    public float sizeMin() { return sizeMin; }
    /** Largest half-size, blocks. */
    public float sizeMax() { return sizeMax; }
    /** Size over life (multiplier). */
    public Trail.Curve sizeCurve() { return sizeCurve; }
    /** Opacity over life (multiplier). */
    public Trail.Curve alphaCurve() { return alphaCurve; }
    /** Color stops over life, ARGB (alpha multiplies the opacity). */
    public int[] colors() { return colors.clone(); }
    /** Smallest initial rotation, degrees. */
    public float rotationMin() { return rotMin; }
    /** Largest initial rotation, degrees. */
    public float rotationMax() { return rotMax; }
    /** Slowest spin, degrees per second. */
    public float spinMin() { return spinMin; }
    /** Fastest spin, degrees per second. */
    public float spinMax() { return spinMax; }
    /** Body intensity. */
    public float intensity() { return intensity; }
    /** Velocity stretch, seconds of travel added to the length ({@link Facing#VELOCITY}). */
    public float stretch() { return stretch; }
    /** Texture (null = the engine's soft dot). */
    public String texture() { return texture; }
    /** Sprite-sheet columns. */
    public int columns() { return columns; }
    /** Sprite-sheet rows. */
    public int rows() { return rows; }
    /** Frames used from the sheet. */
    public int frames() { return frames; }
    /** Frames per second of {@link Animation#LOOP}. */
    public float fps() { return fps; }
    /** Sheet animation. */
    public Animation animation() { return animation; }
    /** Nearest filtering (Minecraft pixel look). */
    public boolean pixelated() { return pixelated; }
    /** Tinted by the world light at the emitter (Minecraft look); off for pure light. */
    public boolean lit() { return lit; }
    /** Drawn through walls (no depth test). */
    public boolean overlay() { return overlay; }
    /** Blending. */
    public Trail.Blend blend() { return blend; }
    /** Quad orientation. */
    public Facing facing() { return facing; }
    /** Block collision. */
    public Collision collision() { return collision; }
    /** Restitution of {@link Collision#BOUNCE}, 0..1. */
    public float restitution() { return restitution; }
    /** Bounces before a particle settles. */
    public int maxBounces() { return maxBounces; }
    /** End policy. */
    public Cancel cancel() { return cancel; }
    /** Budget priority (HERO effects promote NORMAL to IMPORTANT). */
    public Light.Priority priority() { return priority; }
    /** Advanced look (emission and energy material) or null for the cheap path. */
    public Primitive look() { return look; }
    /** Track of a parameter (null without one). */
    public String track(Param param) { return tracks.get(Objects.requireNonNull(param)); }
    /** Every parameter track. */
    public Map<Param, String> tracks() { return tracks; }

    /** True when the emitter needs the integrated path (turbulence, attraction, orbit or collision). */
    public boolean integrated() {
        return turbulence > 0 || attract != null || orbit != 0 || collision != Collision.NONE;
    }

    /** Largest distance a particle can travel from its birth point, blocks (bounds; a generous upper estimate). */
    public double reach() {
        double t = lifeMax / 20.0;
        double v = Math.max(Math.abs(speedMax), 0) + Math.abs(radial);
        double a = Math.abs(gravity) + Math.sqrt(accX * accX + accY * accY + accZ * accZ) + turbulence + Math.abs(attractStrength);
        double travel = drag > 1e-4 ? v / drag + a * t / drag : v * t + .5 * a * t * t;
        return Math.min(travel, 512) + sizeMax * Math.max(1, sizeCurve.max()) + stretch * v;
    }

    /** Largest extent of the birth shape around the emitter point, blocks. */
    public double extent() {
        return switch (shape) {
            case POINT, SEGMENT, BEAM -> 0;
            case BOX -> Math.sqrt(sizeX * sizeX + sizeY * sizeY + sizeZ * sizeZ);
            case RING -> sizeX + ringWidth * .5;
            default -> sizeX;
        };
    }

    /** Checks tracks, phases and markers against the host effect's timeline. */
    public void validate(Timeline timeline) {
        if (look != null) look.validate(timeline);
        boolean needs = !tracks.isEmpty() || emitPhase != null || startMarker != null || stopMarker != null;
        for (Burst b : bursts) needs |= b.marker() != null;
        if (!needs) return;
        if (timeline == null)
            throw new IllegalArgumentException("Particle emitter reads tracks, a phase or markers: register the effect's timeline first");
        tracks.forEach((param, track) -> {
            if (!timeline.hasTrack(track)) throw new IllegalArgumentException("Particle " + param + " reads unknown track: " + track);
        });
        if (emitPhase != null && !timeline.hasPhase(emitPhase))
            throw new IllegalArgumentException("Particle emission reads unknown phase: " + emitPhase);
        for (String m : new String[] {startMarker, stopMarker})
            if (m != null && !timeline.hasMarker(m)) throw new IllegalArgumentException("Particle emission reads unknown marker: " + m);
        for (Burst b : bursts)
            if (b.marker() != null && !timeline.hasMarker(b.marker()))
                throw new IllegalArgumentException("Particle burst reads unknown marker: " + b.marker());
    }

    /** First tick of the emission window on this timeline. */
    public int start(Timeline timeline) {
        return startMarker != null && timeline != null ? timeline.tick(startMarker) : Math.max(0, windowStart);
    }

    /** Tick at which emission stops on this timeline (exclusive). */
    public int end(Timeline timeline, int duration) {
        if (stopMarker != null && timeline != null) return timeline.tick(stopMarker);
        return windowEnd < 0 ? duration : Math.min(windowEnd, duration);
    }

    /** Tick of a burst on this timeline. */
    public int burstTick(Burst burst, Timeline timeline) {
        return burst.marker() != null && timeline != null ? timeline.tick(burst.marker()) : burst.tick();
    }

    /**
     * Samples the emitter's timeline values on its effect's {@code timeline} (the clock: phases, tracks and markers)
     * at {@code sampler}'s local age. The window, the emission phase and the RATE and WEIGHT tracks give the rate
     * multiplier.
     */
    public State sample(Timeline timeline, Timeline.Sampler sampler) {
        Objects.requireNonNull(timeline, "timeline");
        Objects.requireNonNull(sampler, "sampler");
        double age = sampler.localAge();
        float weight = value(Param.WEIGHT, 1, sampler);
        float r = rate > 0 ? 1 : 0;
        if (age < start(timeline) || age >= end(timeline, timeline.duration())) r = 0;
        if (r > 0 && emitPhase != null) r *= sampler.weight(emitPhase);
        r *= value(Param.RATE, 1, sampler) * weight;
        return new State(r, value(Param.SPEED, 1, sampler), value(Param.SIZE, 1, sampler),
            value(Param.ALPHA, 1, sampler) * weight, value(Param.INTENSITY, 1, sampler));
    }

    private float value(Param param, float constant, Timeline.Sampler timeline) {
        String track = tracks.get(param);
        return track == null ? constant : param.clamp(timeline.value(track));
    }

    /** Readable form. */
    @Override public String toString() {
        return "ParticleEmitter[" + shape + " rate " + rate + " bursts " + bursts.size() + " life " + lifeMin + ".." + lifeMax
            + (integrated() ? " integrated" : " analytic") + (look != null ? " look" : "") + "]";
    }

    // ------------------------------------------------------------------------------------------------ builder

    /** Builder; every setter validates its range and throws {@link IllegalArgumentException} with the reason. */
    public static final class Builder {
        private Shape shape;
        private final Point at, to;
        private final Beam beam;
        private float sizeX, sizeY, sizeZ, coneAngle = 30, ringWidth;
        private boolean shell;
        private float rate;
        private final List<Burst> bursts = new ArrayList<>();
        private int windowStart = 0, windowEnd = -1;
        private String startMarker, stopMarker, emitPhase;
        private int lifeMin = 20, lifeMax = 20, maxParticles = 512, aftermath = 60, seed, maxBounces = 3;
        private float speedMin, speedMax, dirX, dirY = 1, dirZ, spread = 180, radial, inherit;
        private float gravity, drag, accX, accY, accZ, turbulence, turbulenceFrequency = .5f, attractStrength, orbit;
        private Point attract;
        private Space space = Space.WORLD;
        private float sizeMin = .1f, sizeMax = .1f, rotMin, rotMax, spinMin, spinMax, intensity = 1, stretch, restitution = .4f;
        private Trail.Curve sizeCurve = Trail.Curve.constant(1), alphaCurve = Trail.Curve.constant(1);
        private int[] colors = {0xffffffff};
        private String texture;
        private int columns = 1, rows = 1, frames = 1;
        private float fps = 10;
        private Animation animation = Animation.LIFETIME;
        private boolean pixelated, lit, overlay;
        private Trail.Blend blend = Trail.Blend.ALPHA;
        private Facing facing = Facing.CAMERA;
        private Collision collision = Collision.NONE;
        private Cancel cancel = Cancel.DRAIN;
        private Light.Priority priority = Light.Priority.NORMAL;
        private Primitive look;
        private final Map<Param, String> tracks = new EnumMap<>(Param.class);

        private Builder(Shape shape, Point at, Point to, Beam beam) {
            this.shape = shape; this.at = at; this.to = to; this.beam = beam;
        }

        private Builder shape(Shape value) {
            if (this.shape == Shape.SEGMENT || this.shape == Shape.BEAM)
                throw new IllegalArgumentException("A segment or beam emitter keeps its shape");
            this.shape = value;
            return this;
        }

        /** Born inside a sphere of {@code radius} blocks. */
        public Builder sphere(float radius) { sizeX = extent("radius", radius); return shape(Shape.SPHERE); }
        /** Born inside the upper half of a sphere. */
        public Builder hemisphere(float radius) { sizeX = extent("radius", radius); return shape(Shape.HEMISPHERE); }
        /** Born on a horizontal disc. */
        public Builder disc(float radius) { sizeX = extent("radius", radius); return shape(Shape.DISC); }
        /** Born on a horizontal ring of {@code radius} with a band {@code width} blocks wide (0 = a thin circle). */
        public Builder ring(float radius, float width) {
            sizeX = extent("radius", radius);
            ringWidth = range("ring width", width, 0, MAX_EXTENT);
            return shape(Shape.RING);
        }
        /** Born inside a box of half-sizes x, y, z blocks (instance frame). */
        public Builder box(float halfX, float halfY, float halfZ) {
            sizeX = extent("box x", halfX); sizeY = extent("box y", halfY); sizeZ = extent("box z", halfZ);
            return shape(Shape.BOX);
        }
        /**
         * Born on a disc of {@code radius} blocks perpendicular to the direction, moving inside a cone of
         * {@code halfAngle} degrees (0..90) around it.
         */
        public Builder cone(float halfAngle, float radius) {
            coneAngle = range("cone angle", halfAngle, 0, 90);
            sizeX = range("cone radius", radius, 0, MAX_EXTENT);
            spread = coneAngle;
            return shape(Shape.CONE);
        }
        /** Only on the shape's surface (sphere shell, disc edge, box faces). */
        public Builder surfaceOnly() { shell = true; return this; }

        /** Continuous emission, particles per second (0..{@value #MAX_RATE}). */
        public Builder rate(float perSecond) { rate = range("rate", perSecond, 0, MAX_RATE); return this; }
        /** {@code count} particles when the instance starts. */
        public Builder burst(int count) { return burstAtTick(0, count); }
        /** {@code count} particles at {@code tick} of the timeline. */
        public Builder burstAtTick(int tick, int count) {
            if (tick < 0) throw new IllegalArgumentException("Burst tick must be >= 0");
            return addBurst(new Burst(null, tick, count(count)));
        }
        /** {@code count} particles when the timeline reaches {@code marker}. */
        public Builder burstAt(String marker, int count) { return addBurst(new Burst(name("marker", marker), 0, count(count))); }

        private Builder addBurst(Burst b) {
            if (bursts.size() >= MAX_BURSTS) throw new IllegalArgumentException("At most " + MAX_BURSTS + " bursts per emitter");
            bursts.add(b);
            return this;
        }

        /** Continuous emission only between {@code startTick} (inclusive) and {@code endTick} (exclusive). */
        public Builder window(int startTick, int endTick) {
            if (startTick < 0 || endTick <= startTick) throw new IllegalArgumentException("Window must satisfy 0 <= start < end");
            windowStart = startTick; windowEnd = endTick;
            return this;
        }
        /** Continuous emission starts at a marker. */
        public Builder startAt(String marker) { startMarker = name("marker", marker); return this; }
        /** Continuous emission stops at a marker (existing particles keep living). */
        public Builder stopAt(String marker) { stopMarker = name("marker", marker); return this; }
        /** The rate follows a phase's weight (0 outside the phase pauses emission). */
        public Builder emitPhase(String phase) { emitPhase = name("phase", phase); return this; }

        /** Lifetime between {@code min} and {@code max} ticks (1..{@value #MAX_LIFETIME}). */
        public Builder lifetime(int min, int max) {
            if (min < 1 || max < min || max > MAX_LIFETIME)
                throw new IllegalArgumentException("Lifetime must satisfy 1 <= min <= max <= " + MAX_LIFETIME);
            lifeMin = min; lifeMax = max;
            return this;
        }
        /** Most live particles of this emitter in one instance (1..{@value #MAX_PARTICLES}, default 512). */
        public Builder maxParticles(int count) {
            if (count < 1 || count > MAX_PARTICLES) throw new IllegalArgumentException("maxParticles must be 1.." + MAX_PARTICLES);
            maxParticles = count;
            return this;
        }

        /** Spawn speed between {@code min} and {@code max} blocks per second. */
        public Builder speed(float min, float max) {
            speedMin = range("speed", min, 0, 256); speedMax = range("speed", max, min, 256);
            return this;
        }
        /** Spawn direction in the instance frame (x left, y up, z forward); default up. */
        public Builder direction(float x, float y, float z) {
            if (!(Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z)) || x * x + y * y + z * z < 1e-8f)
                throw new IllegalArgumentException("Direction must be a finite non-zero vector");
            dirX = x; dirY = y; dirZ = z;
            return this;
        }
        /** Half-angle of the random cone around the direction, degrees (0..180; default 180 = every direction). */
        public Builder spread(float degrees) { spread = range("spread", degrees, 0, 180); return this; }
        /** Extra speed outward from the shape's center (explosions, expanding rings), blocks per second. */
        public Builder radial(float speed) { radial = range("radial", speed, -256, 256); return this; }
        /** Fraction 0..1 of the emitter point's velocity given to new particles (moving weapons, projectiles). */
        public Builder inherit(float fraction) { inherit = range("inherit", fraction, 0, 1); return this; }

        /** Gravity in blocks per second squared (positive pulls down; vanilla falling particles ≈ 16). */
        public Builder gravity(float blocksPerSecond2) { gravity = range("gravity", blocksPerSecond2, -256, 256); return this; }
        /** Linear drag per second (0..64): velocity decays as e^(−drag·t). */
        public Builder drag(float perSecond) { drag = range("drag", perSecond, 0, 64); return this; }
        /** Constant acceleration in the instance frame, blocks per second squared (wind, buoyancy). */
        public Builder acceleration(float x, float y, float z) {
            accX = range("acceleration", x, -256, 256); accY = range("acceleration", y, -256, 256);
            accZ = range("acceleration", z, -256, 256);
            return this;
        }
        /** Turbulence (integrated path): {@code strength} blocks/s², {@code frequency} per block (0.05..8). */
        public Builder turbulence(float strength, float frequency) {
            turbulence = range("turbulence", strength, 0, 256);
            turbulenceFrequency = range("turbulence frequency", frequency, .05f, 8);
            return this;
        }
        /**
         * Attraction toward {@code target} (integrated path), {@code strength} blocks/s²; negative repels. Particles
         * reaching the target (within 0.25 blocks) die (energy converging into a moving target).
         */
        public Builder attract(Point target, float strength) {
            attract = Objects.requireNonNull(target, "target");
            attractStrength = range("attract strength", strength, -256, 256);
            return this;
        }
        /** Orbit around the emitter point's up axis (integrated path), degrees per second. */
        public Builder orbit(float degreesPerSecond) { orbit = range("orbit", degreesPerSecond, -7200, 7200); return this; }
        /** Simulation space (default {@link Space#WORLD}). */
        public Builder space(Space value) { space = Objects.requireNonNull(value, "space"); return this; }

        /** Half-size between {@code min} and {@code max} blocks. */
        public Builder size(float min, float max) {
            sizeMin = range("size", min, .001f, MAX_SIZE); sizeMax = range("size", max, sizeMin, MAX_SIZE);
            return this;
        }
        /** Size multiplier over the particle's life. */
        public Builder sizeOverLife(Trail.Curve curve) { sizeCurve = Objects.requireNonNull(curve, "curve"); return this; }
        /** Opacity multiplier over the particle's life. */
        public Builder alphaOverLife(Trail.Curve curve) { alphaCurve = Objects.requireNonNull(curve, "curve"); return this; }
        /** 1..8 color stops over life, ARGB (alpha multiplies the opacity). */
        public Builder colors(int... argb) {
            Objects.requireNonNull(argb, "argb");
            if (argb.length < 1 || argb.length > 8) throw new IllegalArgumentException("Expected 1..8 colors");
            colors = argb.clone();
            return this;
        }
        /** Initial rotation between {@code min} and {@code max} degrees. */
        public Builder rotation(float min, float max) {
            rotMin = range("rotation", min, -3600, 3600); rotMax = range("rotation", max, min, 3600);
            return this;
        }
        /** Spin between {@code min} and {@code max} degrees per second (a random sign is not applied: use −x..x). */
        public Builder spin(float min, float max) {
            spinMin = range("spin", min, -7200, 7200); spinMax = range("spin", max, min, 7200);
            return this;
        }
        /** Body intensity 0..{@value #MAX_INTENSITY} (above 1 with additive blending: glowing sparks and embers). */
        public Builder intensity(float value) { intensity = range("intensity", value, 0, MAX_INTENSITY); return this; }
        /** Quad orientation (default {@link Facing#CAMERA}). */
        public Builder facing(Facing value) { facing = Objects.requireNonNull(value, "facing"); return this; }
        /** Velocity stretch for {@link Facing#VELOCITY}: the streak is {@code seconds} of travel long (0..2). */
        public Builder stretch(float seconds) { stretch = range("stretch", seconds, 0, 2); return this; }
        /** Texture {@code namespace:textures/....png} (default: the engine's soft dot). */
        public Builder texture(String location) {
            Objects.requireNonNull(location, "location");
            if (!location.contains(":") || !location.endsWith(".png")) throw new IllegalArgumentException("Texture must be ns:path.png: " + location);
            texture = location;
            return this;
        }
        /**
         * Sprite sheet of {@code columns} × {@code rows} equal frames (row by row, top-left first), the first
         * {@code frames} used, animated by {@code animation}; {@code fps} is used by {@link Animation#LOOP}.
         */
        public Builder sheet(int columns, int rows, int frames, Animation animation, float fps) {
            if (columns < 1 || rows < 1 || columns > 64 || rows > 64) throw new IllegalArgumentException("Sheet must be 1..64 × 1..64");
            if (frames < 1 || frames > columns * rows) throw new IllegalArgumentException("Frames must be 1..columns × rows");
            this.columns = columns; this.rows = rows; this.frames = frames;
            this.animation = Objects.requireNonNull(animation, "animation");
            this.fps = range("fps", fps, 0, 120);
            return this;
        }
        /** Nearest filtering: crisp Minecraft-style pixels. */
        public Builder pixelated() { pixelated = true; return this; }
        /** Tinted by the world light at the emitter point (sampled once per emitter per frame). */
        public Builder lit() { lit = true; return this; }
        /** Drawn through walls (no depth test). */
        public Builder overlay() { overlay = true; return this; }
        /** Blending (default {@link Trail.Blend#ALPHA}). */
        public Builder blend(Trail.Blend value) { blend = Objects.requireNonNull(value, "blend"); return this; }
        /** Block collision with {@code restitution} 0..1 and up to {@code maxBounces} bounces before settling. */
        public Builder collide(Collision value, float restitution, int maxBounces) {
            collision = Objects.requireNonNull(value, "collision");
            this.restitution = range("restitution", restitution, 0, 1);
            if (maxBounces < 0 || maxBounces > MAX_BOUNCES) throw new IllegalArgumentException("maxBounces must be 0.." + MAX_BOUNCES);
            this.maxBounces = maxBounces;
            return this;
        }
        /** End policy (default {@link Cancel#DRAIN}). */
        public Builder cancel(Cancel value) { cancel = Objects.requireNonNull(value, "cancel"); return this; }
        /** Most ticks particles may outlive the instance with {@link Cancel#DRAIN} (0..{@value #MAX_AFTERMATH}, default 60). */
        public Builder aftermath(int ticks) {
            if (ticks < 0 || ticks > MAX_AFTERMATH) throw new IllegalArgumentException("Aftermath must be 0.." + MAX_AFTERMATH);
            aftermath = ticks;
            return this;
        }
        /** Budget priority (default NORMAL; HERO effects promote NORMAL to IMPORTANT). */
        public Builder priority(Light.Priority value) { priority = Objects.requireNonNull(value, "priority"); return this; }
        /** Extra seed mixed into the instance seed (two emitters with different seeds never mirror each other). */
        public Builder seed(int value) { seed = value; return this; }
        /**
         * Advanced look: each particle is drawn as {@code template} (a radial {@link Primitive#billboard} or
         * {@link Primitive#disc}) with its {@link Emission}, {@link EnergyMaterial}, texture, blend and softness; the
         * template's point and size are ignored (the particle's own position and size are used), its emission
         * {@code along} gradient runs over each particle's life, and the particle color tints it. One emission row
         * per emitter, never per particle.
         */
        public Builder look(Primitive template) {
            Objects.requireNonNull(template, "template");
            if (template.kind() != Primitive.Kind.BILLBOARD && template.kind() != Primitive.Kind.DISC || !template.radial())
                throw new IllegalArgumentException("A particle look must be a radial billboard or disc primitive");
            look = template;
            return this;
        }
        /** Drives a parameter with a timeline track (registered before). */
        public Builder track(Param param, String track) {
            tracks.put(Objects.requireNonNull(param, "param"), name("track", track));
            return this;
        }

        /** Builds the emitter. Needs a rate or at least one burst. */
        public ParticleEmitter build() {
            if (rate <= 0 && bursts.isEmpty()) throw new IllegalArgumentException("A particle emitter needs a rate or a burst");
            return new ParticleEmitter(this);
        }

        private static float extent(String what, float value) { return range(what, value, 0, MAX_EXTENT); }

        private static int count(int count) {
            if (count < 1 || count > MAX_BURST) throw new IllegalArgumentException("Burst count must be 1.." + MAX_BURST);
            return count;
        }

        private static String name(String what, String value) {
            Objects.requireNonNull(value, what);
            if (!NAME.matcher(value).matches()) throw new IllegalArgumentException("Invalid " + what + " name (use [a-z0-9_]): " + value);
            return value;
        }
    }

    private static float range(String what, float value, float min, float max) {
        if (!Float.isFinite(value) || value < min || value > max)
            throw new IllegalArgumentException(what + " must be in [" + min + ", " + max + "]: " + value);
        return value;
    }
}
