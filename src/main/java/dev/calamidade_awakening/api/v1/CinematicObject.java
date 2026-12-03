package dev.calamidade_awakening.api.v1;

import dev.calamidade_awakening.api.SkyObjectsMath;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * One object of a {@link CinematicScene} (0.17.1): a {@link Model} (Blockbench geometry with its animations,
 * materials, sockets and level of detail, configured by a {@link SkyModel}), an image or analytical body
 * ({@link SkyImage}, with {@link Celestial.Solid} for planets, moons and stars), an impostor ({@link SkyImpostor}) or an
 * empty pivot, placed at a <b>position</b> in the scene's own space (scene units), with an orientation, a size, a
 * parent, an orbit or a path. The look objects are reused as they are: their materials, textures, emission, animations,
 * lighting, fallbacks and tracks keep working; their sky direction, angular size and {@link SkyMotion} are ignored in a
 * scene (the object's position and size replace them).
 *
 * <p><b>Visual only.</b> Scene objects are pictures in a synthetic space: no entity, collision, chunk or world position
 * exists for them, and nothing they do reaches the server. {@link Point#cinematic} turns one into a client-side world
 * point for other visuals (beams, trails, particles).
 *
 * <p><b>Hierarchy.</b> A child follows its {@link Builder#parent parent}'s position and orientation (not its size or its
 * spin); with a socket it hangs from a bone or locator of the parent model and turns with it (a ship docked on a
 * spinning ring). An {@link Builder#orbit orbit} or a {@link Builder#path path} moves the object in its parent's frame.
 *
 * <pre>{@code
 * CinematicObject.model("station", SkyModel.of(STATION).animate(Model.Animation.loop("spin").build()).build())
 *     .position(0, 0, -300).size(120).orientation(30, -10, 0).build();
 * CinematicObject.model("ship", SkyModel.of(SHIP).build()).parent("station", "dock").size(8).build();
 * CinematicObject.image("planet", SkyImage.body(Celestial.Solid.sphere().pixels(48).build()).build())
 *     .position(0, -9000, -40000).size(18000).spin(2).build();
 * }</pre>
 */
public final class CinematicObject {
    /** Largest size, scene units. */
    public static final double MAX_SIZE = 1e9;
    /** Largest |coordinate|, scene units. */
    public static final double MAX_COORDINATE = 1e9;
    /** Largest spin, degrees per second. */
    public static final float MAX_SPIN = 720;

    /** What the object shows. */
    public enum Kind {
        /** A {@link Model} configured by a {@link SkyModel}. */
        MODEL,
        /** A {@link SkyImage}: a picture, a flipbook or an analytical body ({@link Celestial.Solid}). */
        IMAGE,
        /** A {@link SkyImpostor} (pre-rendered views). */
        IMPOSTOR,
        /** Nothing: a pivot other objects hang from, or a camera target. */
        EMPTY
    }

    /** How the object turns. */
    public enum Facing {
        /** Its own orientation in its parent's frame (default). */
        FIXED,
        /** The front (Blockbench north) along its motion (path, orbit or parent motion). */
        PATH,
        /** The front toward the synthetic camera. */
        CAMERA,
        /** The front toward another object ({@link Builder#faceTarget}). */
        TARGET
    }

    /** Numeric parameters that can follow a timeline track. */
    public enum Param {
        /** Scene units added to x. */
        X,
        /** Scene units added to y. */
        Y,
        /** Scene units added to z. */
        Z,
        /** Degrees added to the yaw. */
        YAW,
        /** Degrees added to the pitch. */
        PITCH,
        /** Degrees added to the roll. */
        ROLL,
        /** Size multiplier, 0..1000. */
        SIZE,
        /** Opacity multiplier, 0..1. */
        OPACITY,
        /** Degrees added to the orbit angle. */
        ORBIT
    }

    private final String id;
    private final Kind kind;
    private final SkyModel model;
    private final SkyImage image;
    private final SkyImpostor impostor;
    private final double x, y, z, size;
    private final float yaw, pitch, roll, spin, opacity;
    private final Facing facing;
    private final String target, parent, socket, replaces, weightPhase;
    private final double orbitRadius, orbitPeriod, orbitPhase, orbitInclination;
    private final CinematicPath path;
    private final boolean world;
    private final Map<Param, String> tracks;

    private CinematicObject(Builder b) {
        id = b.id; kind = b.kind; model = b.model; image = b.image; impostor = b.impostor;
        x = b.x; y = b.y; z = b.z; size = b.size; yaw = b.yaw; pitch = b.pitch; roll = b.roll; spin = b.spin; opacity = b.opacity;
        facing = b.facing; target = b.target; parent = b.parent; socket = b.socket; replaces = b.replaces; weightPhase = b.weightPhase;
        orbitRadius = b.orbitRadius; orbitPeriod = b.orbitPeriod; orbitPhase = b.orbitPhase; orbitInclination = b.orbitInclination;
        path = b.path; world = b.world;
        tracks = Collections.unmodifiableMap(new EnumMap<>(b.tracks));
    }

    /** A model object: {@code look} gives the model, its materials, animations, lighting, level of detail and fallback. */
    public static Builder model(String id, SkyModel look) {
        Builder b = new Builder(id, Kind.MODEL);
        b.model = Objects.requireNonNull(look, "look");
        return b;
    }

    /** A model object with the default look of {@code model} (lit by the scene light, every animation off). */
    public static Builder model(String id, Model model) { return model(id, SkyModel.of(model).build()); }

    /** An image or analytical body ({@link SkyImage#body}): drawn facing the camera at the object's position and size. */
    public static Builder image(String id, SkyImage look) {
        Builder b = new Builder(id, Kind.IMAGE);
        b.image = Objects.requireNonNull(look, "look");
        return b;
    }

    /** An impostor: its views follow the angle between the camera and the object's orientation. */
    public static Builder impostor(String id, SkyImpostor look) {
        Builder b = new Builder(id, Kind.IMPOSTOR);
        b.impostor = Objects.requireNonNull(look, "look");
        return b;
    }

    /** An empty pivot (not drawn): a parent, an orbit center or a camera target. */
    public static Builder empty(String id) { return new Builder(id, Kind.EMPTY); }

    /** Id, unique in its scene ({@code [A-Za-z0-9_.-]}, 1..64). */
    public String id() { return id; }
    /** What the object shows. */
    public Kind kind() { return kind; }
    /** Look of a {@link Kind#MODEL}, else null. */
    public SkyModel model() { return model; }
    /** Look of a {@link Kind#IMAGE}, else null. */
    public SkyImage image() { return image; }
    /** Look of a {@link Kind#IMPOSTOR}, else null. */
    public SkyImpostor impostor() { return impostor; }
    /** Local x, scene units (in the parent's frame). */
    public double x() { return x; }
    /** Local y, scene units. */
    public double y() { return y; }
    /** Local z, scene units. */
    public double z() { return z; }
    /** Diameter, scene units (a model's bounding sphere, an image's width, a body's diameter). */
    public double size() { return size; }
    /** Yaw, Minecraft degrees (0: the front toward +z). */
    public float yaw() { return yaw; }
    /** Pitch, Minecraft degrees (positive: the front down). */
    public float pitch() { return pitch; }
    /** Roll, degrees. */
    public float roll() { return roll; }
    /** Spin about the local up axis, degrees per second (children do not inherit it). */
    public float spin() { return spin; }
    /** Base opacity, 0..1. */
    public float opacity() { return opacity; }
    /** Facing rule. */
    public Facing facing() { return facing; }
    /** Target object of {@link Facing#TARGET}, or null. */
    public String target() { return target; }
    /** Parent object id, or null (scene origin). */
    public String parent() { return parent; }
    /** Bone or locator of the parent model this object hangs from, or null. */
    public String socket() { return socket; }
    /** Id of a sky object this one replaces while visible (sky-to-cinematic handoff), or null. */
    public String replaces() { return replaces; }
    /** Phase whose weight multiplies the opacity, or null. */
    public String weightPhase() { return weightPhase; }
    /** Orbit radius, scene units (0: no orbit). */
    public double orbitRadius() { return orbitRadius; }
    /** Orbit period, seconds (0: fixed angle). */
    public double orbitPeriod() { return orbitPeriod; }
    /** Orbit starting angle, degrees. */
    public double orbitPhase() { return orbitPhase; }
    /** Orbit inclination, degrees. */
    public double orbitInclination() { return orbitInclination; }
    /** Path, or null. */
    public CinematicPath path() { return path; }
    /** True when the object may switch to the near-world stage close to the player ({@link CinematicScene.Builder#worldRange}). */
    public boolean world() { return world; }
    /** Track of a parameter, or null. */
    public String track(Param param) { return tracks.get(Objects.requireNonNull(param)); }
    /** Every parameter track. */
    public Map<Param, String> tracks() { return tracks; }

    /** Checks the tracks and phases this object (and its look) reads against {@code timeline} (null: nothing may be read). */
    public void validate(Timeline timeline) {
        boolean reads = !tracks.isEmpty() || weightPhase != null;
        if (reads && timeline == null)
            throw new IllegalArgumentException("Cinematic object " + id + " reads tracks or a phase: register the effect's timeline first");
        tracks.forEach((param, track) -> {
            if (!timeline.hasTrack(track)) throw new IllegalArgumentException("Cinematic object " + id + " " + param + " reads unknown track: " + track);
        });
        if (weightPhase != null && !timeline.hasPhase(weightPhase))
            throw new IllegalArgumentException("Cinematic object " + id + " weight reads unknown phase: " + weightPhase);
        if (model != null) model.validate(timeline);
        if (image != null) image.validate(timeline);
        if (impostor != null) impostor.validate(timeline);
    }

    /** Readable summary (diagnostics). */
    @Override public String toString() { return "CinematicObject[" + id + " " + kind + "]"; }

    static double coordinate(double v) {
        if (!Double.isFinite(v) || Math.abs(v) > MAX_COORDINATE)
            throw new IllegalArgumentException("Scene coordinate must be finite and within " + MAX_COORDINATE + ": " + v);
        return v;
    }

    private static float angle(String what, float v) {
        if (!Float.isFinite(v) || Math.abs(v) > 3600) throw new IllegalArgumentException(what + " must be within -3600..3600 degrees");
        return v;
    }

    /** Builder of a {@link CinematicObject}. */
    public static final class Builder {
        private final String id;
        private final Kind kind;
        private SkyModel model;
        private SkyImage image;
        private SkyImpostor impostor;
        private double x, y, z, size = 1;
        private float yaw, pitch, roll, spin, opacity = 1;
        private Facing facing = Facing.FIXED;
        private String target, parent, socket, replaces, weightPhase;
        private double orbitRadius, orbitPeriod, orbitPhase, orbitInclination;
        private CinematicPath path;
        private boolean world = true;
        private final Map<Param, String> tracks = new EnumMap<>(Param.class);

        private Builder(String id, Kind kind) {
            this.id = SkyAnchor.checkId(id);
            this.kind = kind;
        }

        /** Local position, scene units (|value| ≤ {@value #MAX_COORDINATE}), in the parent's frame. */
        public Builder position(double x, double y, double z) {
            this.x = coordinate(x); this.y = coordinate(y); this.z = coordinate(z);
            return this;
        }

        /**
         * Places the object where a sky object would be: in direction ({@code azimuth}, {@code elevation}) degrees (the
         * sky convention of {@link SkyImage}) at {@code distance} scene units from the scene origin, with the size that
         * subtends {@code angularSize} degrees from there. Seen from the origin it matches the sky object exactly: the
         * continuity point of a sky-to-cinematic transition ({@link #replaces}).
         */
        public Builder fromSky(double azimuth, double elevation, double angularSize, double distance) {
            if (!(distance > 0) || distance > MAX_COORDINATE) throw new IllegalArgumentException("Distance must be within (0, " + MAX_COORDINATE + "]");
            if (!(angularSize > 0 && angularSize < 179)) throw new IllegalArgumentException("Angular size must be within (0, 179) degrees");
            double[] d = SkyObjectsMath.direction(azimuth, elevation);
            position(d[0] * distance, d[1] * distance, d[2] * distance);
            return size(2 * distance * Math.sin(Math.toRadians(angularSize) / 2));
        }

        /** Diameter, scene units, (0, {@value #MAX_SIZE}] (a model's bounding sphere, an image's width, a body's diameter). */
        public Builder size(double units) {
            if (!(units > 0 && units <= MAX_SIZE)) throw new IllegalArgumentException("Size must be within (0, " + MAX_SIZE + "]");
            size = units;
            return this;
        }

        /** Orientation in the parent's frame, Minecraft degrees (yaw 0: the front toward +z; positive pitch: down). */
        public Builder orientation(float yaw, float pitch, float roll) {
            this.yaw = angle("Yaw", yaw); this.pitch = angle("Pitch", pitch); this.roll = angle("Roll", roll);
            return this;
        }

        /** Spin about the local up axis, degrees per second (±{@value #MAX_SPIN}); planets and rings turning. */
        public Builder spin(float degreesPerSecond) {
            if (!Float.isFinite(degreesPerSecond) || Math.abs(degreesPerSecond) > MAX_SPIN)
                throw new IllegalArgumentException("Spin must be within ±" + MAX_SPIN + " degrees per second");
            spin = degreesPerSecond;
            return this;
        }

        /** Base opacity, 0..1. */
        public Builder opacity(float value) { opacity = SkyImage.unit("opacity", value); return this; }

        /** Facing rule ({@link Facing#TARGET} needs {@link #faceTarget}). */
        public Builder facing(Facing value) { facing = Objects.requireNonNull(value, "facing"); return this; }

        /** Turns the front toward another object of the scene. */
        public Builder faceTarget(String object) {
            target = SkyAnchor.checkId(object);
            facing = Facing.TARGET;
            return this;
        }

        /** Hangs the object from another object of the scene (its position and orientation, not its size). */
        public Builder parent(String object) {
            parent = SkyAnchor.checkId(object);
            socket = null;
            return this;
        }

        /** Hangs the object from a bone pivot or locator of a parent model (unknown: the parent's center, reported once). */
        public Builder parent(String object, String bone) {
            parent = SkyAnchor.checkId(object);
            if (bone == null || !bone.matches("[A-Za-z0-9_.\\-]{1,64}")) throw new IllegalArgumentException("Bad bone name: " + bone);
            socket = bone;
            return this;
        }

        /**
         * Circular orbit around the parent (or the scene origin): radius in scene units, period in seconds (0: still;
         * negative: clockwise), starting angle and inclination in degrees. Adds to {@link #position}.
         */
        public Builder orbit(double radius, double periodSeconds, double phase, double inclination) {
            if (!(radius >= 0 && radius <= MAX_COORDINATE)) throw new IllegalArgumentException("Orbit radius must be within 0.." + MAX_COORDINATE);
            if (!Double.isFinite(periodSeconds) || Math.abs(periodSeconds) > 1e7) throw new IllegalArgumentException("Bad orbit period");
            if (!Double.isFinite(phase) || !Double.isFinite(inclination) || Math.abs(inclination) > 180)
                throw new IllegalArgumentException("Bad orbit angles");
            orbitRadius = radius; orbitPeriod = periodSeconds; orbitPhase = phase; orbitInclination = inclination;
            return this;
        }

        /** Travels along a path (scene units, in the parent's frame, on the instance clock); adds to {@link #position}. */
        public Builder path(CinematicPath value) { path = Objects.requireNonNull(value, "path"); return this; }

        /**
         * Hides the sky object with this id (a {@link SkyImage}, {@link SkyImpostor} or {@link SkyModel} of any effect,
         * world event or profile) while this object is visible: the sky-to-cinematic handoff. Pair it with
         * {@link #fromSky} so the two match at the moment of the switch.
         */
        public Builder replaces(String skyObjectId) { replaces = SkyAnchor.checkId(skyObjectId); return this; }

        /** Keeps the object in the synthetic stage even near the player (never drawn with the world's depth). */
        public Builder syntheticOnly() { world = false; return this; }

        /** A parameter follows a track of the host effect's timeline. */
        public Builder track(Param param, String track) {
            tracks.put(Objects.requireNonNull(param, "param"), SkyImage.name("track", track));
            return this;
        }

        /** The opacity follows the weight of a phase of the host effect's timeline. */
        public Builder weightPhase(String phase) { weightPhase = SkyImage.name("phase", phase); return this; }

        /** The object. */
        public CinematicObject build() {
            if (facing == Facing.TARGET && target == null) throw new IllegalStateException("Facing TARGET needs faceTarget(...)");
            if (id.equals(parent)) throw new IllegalStateException("An object cannot be its own parent: " + id);
            return new CinematicObject(this);
        }
    }
}
