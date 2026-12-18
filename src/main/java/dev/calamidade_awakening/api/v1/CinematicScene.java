package dev.calamidade_awakening.api.v1;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A synthetic cinematic space (0.17.1): an opt-in visual environment with its own coordinates, objects
 * ({@link CinematicObject}: Blockbench models, analytical bodies, images, impostors, pivots), camera
 * ({@link CinematicCamera}) and, optionally, a {@link CinematicWindow window} over the world. Objects have real
 * positions, orientations, distances and sizes, so perspective, parallax, occlusion between objects, orbits, parenting
 * and sockets behave like a 3D scene — at any scale (a 3 block drone next to a 10 000 000 unit planet) and without any
 * chunk, entity or dimension: a scene is a picture, never a place.
 *
 * <p><b>Lifecycle and ownership.</b> A scene is attached to a registered effect with {@link Effects#cinematic}; every
 * instance of that effect owns one independent copy of the scene: it starts, plays its timeline (tracks, phases,
 * markers drive objects, camera and window), releases and ends with the instance (natural end, {@code release}, stop,
 * cancel, range, leaving the world, dimension change). Several instances play several scenes at once (up to the
 * profile's cap; HERO instances first). With no active scene nothing of this runs.
 *
 * <p><b>Coordinates.</b> Scene axes are parallel to the world's (x east, y up, z south). {@link Mode#ANCHORED} (default)
 * puts the scene origin at the instance center plus {@link Builder#origin}, with {@link Builder#blocksPerUnit} blocks per
 * scene unit: the player and the camera move through it for real (walk toward a moon and it grows), near objects can be
 * drawn with the world's depth ({@link Builder#worldRange}), and {@link Point#cinematic} gives exact world points.
 * {@link Mode#DETACHED} gives the scene its own synthetic camera (the scene camera's positions; the player stays put):
 * for flights through space too large for the world, usually with a full {@link CinematicWindow}.
 *
 * <p><b>Separation of concerns.</b> Assets ({@link Model}, textures) are declared once; looks ({@link SkyModel},
 * {@link SkyImage}) configure them; placement is the {@link CinematicObject}; timing is the host effect's
 * {@link Timeline}; the camera is a {@link CinematicCamera}; gameplay stays in the addon's server cues
 * ({@link Effects#cue}). Nothing here touches the world.
 *
 * <pre>{@code
 * Effects.cinematic(ID, CinematicScene.builder()
 *     .object(CinematicObject.image("planet", SkyImage.body(EARTHLIKE).build()).position(0, 0, -50000).size(30000).spin(3).build())
 *     .object(CinematicObject.model("station", SkyModel.of(STATION).build()).position(0, 0, -400).size(160).build())
 *     .light("sun")   // an object of the scene
 *     .camera(CinematicCamera.builder().shot(CinematicCamera.Shot.orbit("station", 600, 15, 6).build()).build())
 *     .mode(CinematicScene.Mode.DETACHED).window(CinematicWindow.full().opennessTrack("immersion").build())
 *     .build());
 * }</pre>
 */
public final class CinematicScene {
    /** Most objects in one scene. */
    public static final int MAX_OBJECTS = 32;
    /** Smallest blocks per scene unit. */
    public static final double MIN_SCALE = 1e-6;
    /** Largest blocks per scene unit. */
    public static final double MAX_SCALE = 1e3;
    /** Largest near-world range, blocks. */
    public static final double MAX_WORLD_RANGE = 512;

    /** How the scene relates to the world. */
    public enum Mode {
        /** The scene origin is a world point; the real camera moves through the scene. */
        ANCHORED,
        /** The scene has its own synthetic camera; the real camera stays with the player. */
        DETACHED
    }

    private final List<CinematicObject> objects;
    private final Map<String, Integer> index;
    private final CinematicCamera camera;
    private final CinematicWindow window;
    private final Mode mode;
    private final double blocksPerUnit, originX, originY, originZ, worldRange;
    private final String light;
    private final int lightColor, ambientColor;
    private final float lightIntensity, ambient;

    private CinematicScene(Builder b) {
        objects = Collections.unmodifiableList(new ArrayList<>(b.objects));
        Map<String, Integer> idx = new HashMap<>();
        for (int i = 0; i < objects.size(); i++) idx.put(objects.get(i).id(), i);
        index = Collections.unmodifiableMap(idx);
        camera = b.camera; window = b.window; mode = b.mode; blocksPerUnit = b.blocksPerUnit;
        originX = b.originX; originY = b.originY; originZ = b.originZ; worldRange = b.worldRange; light = b.light;
        lightColor = b.lightColor; ambientColor = b.ambientColor; lightIntensity = b.lightIntensity; ambient = b.ambient;
    }

    /** A scene builder. */
    public static Builder builder() { return new Builder(); }

    /** Objects in declaration order. */
    public List<CinematicObject> objects() { return objects; }
    /** Index of an object by id, or −1. */
    public int indexOf(String id) { Integer i = index.get(id); return i == null ? -1 : i; }
    /** The camera, or null. */
    public CinematicCamera camera() { return camera; }
    /** The window, or null (the scene is part of the sky). */
    public CinematicWindow window() { return window; }
    /** How the scene relates to the world. */
    public Mode mode() { return mode; }
    /** Blocks per scene unit. */
    public double blocksPerUnit() { return blocksPerUnit; }
    /** Scene origin offset from the instance center, blocks (x). */
    public double originX() { return originX; }
    /** Scene origin offset from the instance center, blocks (y). */
    public double originY() { return originY; }
    /** Scene origin offset from the instance center, blocks (z). */
    public double originZ() { return originZ; }
    /** Near-world range, blocks (0: never drawn with the world's depth). */
    public double worldRange() { return worldRange; }
    /** Object that lights the scene (positional light), or null (the sun as drawn). */
    public String light() { return light; }
    /** Light color, ARGB (sRGB). */
    public int lightColor() { return lightColor; }
    /** Light intensity, 0..16. */
    public float lightIntensity() { return lightIntensity; }
    /** Ambient level, 0..1. */
    public float ambient() { return ambient; }
    /** Ambient color, ARGB (sRGB). */
    public int ambientColor() { return ambientColor; }

    /** Checks every object, the camera and the window against the host effect's timeline and duration. */
    public void validate(Timeline timeline, int duration) {
        for (CinematicObject o : objects) o.validate(timeline);
        if (camera != null) camera.validate(timeline, duration);
        if (window != null) window.validate(timeline);
    }

    /** Readable summary (diagnostics). */
    @Override public String toString() { return "CinematicScene[" + objects.size() + " objects, " + mode + "]"; }

    /** Builder of a {@link CinematicScene}. */
    public static final class Builder {
        private final List<CinematicObject> objects = new ArrayList<>();
        private CinematicCamera camera;
        private CinematicWindow window;
        private Mode mode = Mode.ANCHORED;
        private double blocksPerUnit = 1, originX, originY, originZ, worldRange = 96;
        private String light;
        private int lightColor = 0xFFFFF4E0, ambientColor = 0xFF8090B0;
        private float lightIntensity = 1.1f, ambient = .18f;

        private Builder() {}

        /** Adds an object (ids unique; parents, targets and sockets refer to ids of the same scene). */
        public Builder object(CinematicObject object) {
            if (objects.size() >= MAX_OBJECTS) throw new IllegalArgumentException("At most " + MAX_OBJECTS + " objects per scene");
            Objects.requireNonNull(object, "object");
            for (CinematicObject o : objects) if (o.id().equals(object.id())) throw new IllegalArgumentException("Duplicate object id: " + object.id());
            objects.add(object);
            return this;
        }

        /** Adds several objects. */
        public Builder objects(CinematicObject... list) {
            for (CinematicObject o : list) object(o);
            return this;
        }

        /** The scene's camera (optional). */
        public Builder camera(CinematicCamera value) { camera = Objects.requireNonNull(value, "camera"); return this; }

        /** Seen through a window over the world (optional; without one the scene is part of the sky). */
        public Builder window(CinematicWindow value) { window = Objects.requireNonNull(value, "window"); return this; }

        /** How the scene relates to the world (default {@link Mode#ANCHORED}). */
        public Builder mode(Mode value) { mode = Objects.requireNonNull(value, "mode"); return this; }

        /** Blocks per scene unit, {@value #MIN_SCALE}..{@value #MAX_SCALE} (default 1). */
        public Builder blocksPerUnit(double value) {
            if (!(value >= MIN_SCALE && value <= MAX_SCALE)) throw new IllegalArgumentException("Blocks per unit must be within " + MIN_SCALE + ".." + MAX_SCALE);
            blocksPerUnit = value;
            return this;
        }

        /** Scene origin offset from the instance center, blocks (|value| ≤ 1024). */
        public Builder origin(double x, double y, double z) {
            for (double v : new double[] {x, y, z})
                if (!Double.isFinite(v) || Math.abs(v) > Point.MAX_OFFSET) throw new IllegalArgumentException("Origin offset must be within " + Point.MAX_OFFSET + " blocks");
            originX = x; originY = y; originZ = z;
            return this;
        }

        /**
         * Near-world range, blocks (0..{@value #MAX_WORLD_RANGE}; default 96): an {@link Mode#ANCHORED} scene's model
         * whose far side is nearer than this is drawn with the world's depth (terrain hides it and it hides terrain),
         * beyond it in the sky stage behind the world. 0 keeps every object in the sky stage.
         */
        public Builder worldRange(double blocks) {
            if (!(blocks >= 0 && blocks <= MAX_WORLD_RANGE)) throw new IllegalArgumentException("World range must be within 0.." + MAX_WORLD_RANGE);
            worldRange = blocks;
            return this;
        }

        /** The object that lights the scene: lit models and bodies are shaded from its position (a star, a lamp). */
        public Builder light(String object) { light = SkyAnchor.checkId(object); return this; }

        /** Light color (ARGB, sRGB) and intensity (0..16). */
        public Builder lightColor(int argb, float intensity) {
            if (!(intensity >= 0 && intensity <= 16)) throw new IllegalArgumentException("Light intensity must be within 0..16");
            lightColor = argb; lightIntensity = intensity;
            return this;
        }

        /** Ambient level (0..1) and color (ARGB, sRGB). */
        public Builder ambient(float level, int argb) {
            ambient = SkyImage.unit("ambient", level); ambientColor = argb;
            return this;
        }

        /** The scene (1..{@value #MAX_OBJECTS} objects; references checked). */
        public CinematicScene build() {
            if (objects.isEmpty()) throw new IllegalStateException("A cinematic scene needs at least one object");
            java.util.Set<String> ids = new java.util.HashSet<>();
            for (CinematicObject o : objects) ids.add(o.id());
            for (CinematicObject o : objects) {
                if (o.parent() != null && !ids.contains(o.parent())) throw new IllegalStateException(o.id() + ": unknown parent " + o.parent());
                if (o.target() != null && !ids.contains(o.target())) throw new IllegalStateException(o.id() + ": unknown target " + o.target());
            }
            if (light != null && !ids.contains(light)) throw new IllegalStateException("Unknown light object: " + light);
            if (window != null && window.object() != null && !ids.contains(window.object()))
                throw new IllegalStateException("Unknown window object: " + window.object());
            if (camera != null) for (CinematicCamera.Shot s : camera.shots()) {
                for (String id : new String[] {s.object(), s.aimObject()})
                    if (id != null && !ids.contains(id)) throw new IllegalStateException("Camera shot refers to unknown object: " + id);
                if (s.kind() == CinematicCamera.Shot.Kind.ACTORS && mode != Mode.ANCHORED)
                    throw new IllegalStateException("Actor shots need an anchored scene");
            }
            return new CinematicScene(this);
        }
    }
}
