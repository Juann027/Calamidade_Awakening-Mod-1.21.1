package dev.calamidade_awakening.api.v1;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The camera of a {@link CinematicScene} (0.17.1): a sequence of {@link Shot shots} on the host effect's timeline —
 * fixed, along a {@link CinematicPath}, orbiting an object, or following an object or one of its sockets — each aimed
 * at an object, a point, fixed angles or along its own motion, with a field of view and roll (constants or tracks), and
 * blended into the next with an easing.
 *
 * <p><b>Ownership.</b> This is not a second camera system: the shots are played through RimuLib's {@code FilmApi} (the
 * engine's existing film path), so skip, cancel key, fades, input hold, hidden hand, accessibility settings and
 * restoration of the player's camera are RimuLib's. The film runs only for the {@link Audience} and only while the
 * player allows automatic films; it ends with the instance (natural end, release, stop, cancel), on death, on a
 * dimension change and when leaving the world. Without the film (other players, films off) the scene still renders
 * from the player's own view.
 *
 * <p><b>Positions.</b> Shot positions are scene units. In an {@link CinematicScene.Mode#ANCHORED} scene the camera
 * really moves through the world (scene position × blocks per unit from the anchor); in a
 * {@link CinematicScene.Mode#DETACHED} scene only the synthetic camera moves (the player stays where they are and only
 * the view direction and field of view are taken), which is how a scene flies through millions of units.
 *
 * <pre>{@code
 * CinematicCamera.builder()
 *     .shot(CinematicCamera.Shot.orbit("planet", 26000, 12, 9).ticks(0, 120).fov(55).build())
 *     .shot(CinematicCamera.Shot.path(APPROACH).lookAt("station").ticks(120, 240).blend(30).build())
 *     .build();
 * }</pre>
 */
public final class CinematicCamera {
    /** Most shots in one camera. */
    public static final int MAX_SHOTS = 16;
    /** Smallest field of view, degrees. */
    public static final float MIN_FOV = 10;
    /** Largest field of view, degrees. */
    public static final float MAX_FOV = 130;

    /** Who gets the camera. */
    public enum Audience {
        /** Only the player who cast the instance (default; like every engine film). */
        CASTER,
        /** Every player who receives the instance at its start (world events, server-wide cinematics). */
        EVERYONE
    }

    private final List<Shot> shots;
    private final Audience audience;
    private final boolean collision;
    private final boolean protectAudience;
    /**
     * 0.22.0: whether the players who get this camera ignore damage while it plays (see
     * {@link Builder#protectAudience()}).
     */
    public boolean protectAudience() { return protectAudience; }
    /** Whether anchored playback shortens the eye-to-camera ray against solid blocks. */
    public boolean collision() { return collision; }

    private CinematicCamera(Builder b) {
        List<Shot> sorted = new ArrayList<>(b.shots);
        shots = Collections.unmodifiableList(sorted);
        audience = b.audience;
        collision = b.collision;
        protectAudience = b.protectAudience;
    }

    /** A camera builder. */
    public static Builder builder() { return new Builder(); }

    /** Shots in time order. */
    public List<Shot> shots() { return shots; }

    /** Who gets the camera. */
    public Audience audience() { return audience; }

    /**
     * 0.22.0: the tick after the last shot ends, in local ticks of the host effect (a phase shot ends with its phase;
     * null timeline: shots use ticks). This is how long the camera holds the audience.
     */
    public int lastTick(Timeline timeline) {
        int last = 0;
        for (Shot s : shots) last = Math.max(last, s.phase() != null && timeline != null ? timeline.end(s.phase()) : s.end());
        return last;
    }

    /** Checks every shot's ticks, phases and tracks against the host effect's timeline (null: shots must use ticks). */
    public void validate(Timeline timeline, int duration) {
        for (Shot s : shots) s.validate(timeline, duration);
    }

    /** Builder of a {@link CinematicCamera}. */
    public static final class Builder {
        private final List<Shot> shots = new ArrayList<>();
        private Audience audience = Audience.CASTER;

        private boolean collision;
        /** Opt in to client block collision for anchored shots. */
        public Builder collision() { collision = true; return this; }

        private boolean protectAudience;
        /**
         * 0.22.0: the server cancels damage to the players who get the camera (the caster, or with
         * {@link Audience#EVERYONE} every player who received the instance at its start) from the instance's start to
         * the end of its last shot, so a boss reveal cannot kill someone who cannot see. Damage that the instance's
         * own cues deal while they run still lands (being hit by the cinematic ends nothing early, it just hurts), and
         * so does damage that bypasses invulnerability (the void, {@code /kill}). A player who dies is no longer
         * protected because a dead player gets no further damage events.
         */
        public Builder protectAudience() { protectAudience = true; return this; }

        private Builder() {}

        /** Adds a shot (in time order: shots are played by their start). */
        public Builder shot(Shot shot) {
            if (shots.size() >= MAX_SHOTS) throw new IllegalArgumentException("At most " + MAX_SHOTS + " shots");
            shots.add(Objects.requireNonNull(shot, "shot"));
            return this;
        }

        /** Who gets the camera (default {@link Audience#CASTER}). */
        public Builder audience(Audience value) { audience = Objects.requireNonNull(value, "audience"); return this; }

        /** The camera (at least one shot). */
        public CinematicCamera build() {
            if (shots.isEmpty()) throw new IllegalStateException("A cinematic camera needs at least one shot");
            return new CinematicCamera(this);
        }
    }

    /**
     * One shot: where the camera is (fixed, path, orbit, follow), where it looks (an object, a point, fixed angles, or
     * along its motion), its field of view and roll, its time window and how it blends from the previous shot.
     */
    public static final class Shot {
        /** Where the camera is. */
        public enum Kind {
            /** A fixed scene position. */
            FIXED,
            /** Along a {@link CinematicPath}. */
            PATH,
            /** On a circle around an object. */
            ORBIT,
            /** At an offset in an object's frame (optionally one of its sockets). */
            FOLLOW,
            /**
             * 0.22.0: framed on the real caster and anchor entity of the instance ({@link ActorFraming}): a face-off
             * two-shot, an over-the-shoulder, a hero low angle, a close-up or a reveal. Anchored scenes only; the shot
             * aims itself.
             */
            ACTORS
        }

        /** Where the camera looks. */
        public enum Aim {
            /** At an object (or its socket). */
            OBJECT,
            /** At a scene point. */
            POINT,
            /** Fixed Minecraft angles. */
            ANGLES,
            /** Along its own motion (path tangent, orbit tangent) or, following, the object's front. */
            FORWARD
        }

        private final Kind kind;
        private final double x, y, z;
        private final CinematicPath path;
        private final String object, socket;
        private final double radius, elevation, speed, startAngle;
        private final Aim aim;
        private final String aimObject, aimSocket;
        private final double aimX, aimY, aimZ;
        private final float yaw, pitch, fov, roll;
        private final String fovTrack, rollTrack, phase, pathTime, dx, dy, dz, pan, tilt;
        private final int start, end, blend;
        private final Timeline.Easing easing;
        private final ActorFraming framing;

        private final CameraTrack motion;
        private final double lead, zoomDistance, shakeYaw, shakePitch, shakeRadius;
        /** Yaw and pitch amplitudes in degrees for a frame at a given focus distance in scene units. */
        public double[] vibration(double amplitude, double distance) {
            double gain = shakeRadius == 0 ? 1 : Math.clamp(1 - distance / shakeRadius, 0, 1);
            return new double[] {amplitude * shakeYaw * gain, amplitude * shakePitch * gain};
        }
        /** Optional shot-local animation. */
        public CameraTrack motion() { return motion; }
        /** Object target prediction in ticks. */
        public double lead() { return lead; }
        /** Reference focus distance in scene units, zero disables dolly zoom. */
        public double zoomDistance() { return zoomDistance; }

        private Shot(ShotBuilder b) {
            motion = b.motion;
            lead = b.lead;
            shakeYaw = b.shakeYaw;
            shakePitch = b.shakePitch;
            shakeRadius = b.shakeRadius;
            zoomDistance = b.zoomDistance;
            kind = b.kind; x = b.x; y = b.y; z = b.z; path = b.path; object = b.object; socket = b.socket; radius = b.radius;
            elevation = b.elevation; speed = b.speed; startAngle = b.startAngle; aim = b.aim; aimObject = b.aimObject;
            aimSocket = b.aimSocket; aimX = b.aimX; aimY = b.aimY; aimZ = b.aimZ; yaw = b.yaw; pitch = b.pitch; fov = b.fov;
            pathTime = b.pathTime;
            dx = b.dx; dy = b.dy; dz = b.dz;
            pan = b.pan; tilt = b.tilt;
            roll = b.roll; fovTrack = b.fovTrack; rollTrack = b.rollTrack; phase = b.phase; start = b.start; end = b.end;
            blend = b.blend; easing = b.easing;
            framing = b.framing;
        }

        /** A camera at a fixed scene position (looks at the scene origin until aimed). */
        public static ShotBuilder fixed(double x, double y, double z) {
            ShotBuilder b = new ShotBuilder(Kind.FIXED);
            b.x = CinematicObject.coordinate(x); b.y = CinematicObject.coordinate(y); b.z = CinematicObject.coordinate(z);
            b.aim = Aim.POINT;
            return b;
        }

        /** A camera flying along a path (looks along it until aimed). */
        public static ShotBuilder path(CinematicPath path) {
            ShotBuilder b = new ShotBuilder(Kind.PATH);
            b.path = Objects.requireNonNull(path, "path");
            b.aim = Aim.FORWARD;
            return b;
        }

        /**
         * A camera circling an object: radius in scene units, elevation in degrees above its horizontal plane, angular
         * speed in degrees per second (negative: clockwise); it looks at the object until aimed otherwise.
         */
        public static ShotBuilder orbit(String object, double radius, double elevation, double degreesPerSecond) {
            ShotBuilder b = new ShotBuilder(Kind.ORBIT);
            b.object = SkyAnchor.checkId(object);
            if (!(radius > 0 && radius <= CinematicObject.MAX_COORDINATE)) throw new IllegalArgumentException("Orbit radius must be positive");
            if (!(Math.abs(elevation) <= 89.9) || !Double.isFinite(degreesPerSecond) || Math.abs(degreesPerSecond) > 720)
                throw new IllegalArgumentException("Bad orbit elevation or speed");
            b.radius = radius; b.elevation = elevation; b.speed = degreesPerSecond;
            b.aim = Aim.OBJECT; b.aimObject = b.object;
            return b;
        }

        /**
         * A camera riding with an object: at {@code (right, up, forward)} scene units in the object's frame (its front
         * is forward); it looks along the object's front until aimed otherwise.
         */
        public static ShotBuilder follow(String object, double right, double up, double forward) {
            ShotBuilder b = new ShotBuilder(Kind.FOLLOW);
            b.object = SkyAnchor.checkId(object);
            b.x = CinematicObject.coordinate(right); b.y = CinematicObject.coordinate(up); b.z = CinematicObject.coordinate(forward);
            b.aim = Aim.FORWARD;
            return b;
        }

        /**
         * 0.22.0: a camera framed on the instance's actors, the player who cast it and the entity it is placed on
         * (see {@code Placement.on(entity).withCaster(player)}). Its position and aim follow both actors every frame, so a
         * face-off stays a face-off while they move. Requires an {@link CinematicScene.Mode#ANCHORED anchored} scene.
         */
        public static ShotBuilder actors(ActorFraming framing) {
            ShotBuilder b = new ShotBuilder(Kind.ACTORS);
            b.framing = Objects.requireNonNull(framing, "framing");
            b.aim = Aim.POINT;
            return b;
        }

        /** The framing of an {@link Kind#ACTORS} shot, else null. */
        public ActorFraming framing() { return framing; }

        /** Where the camera is. */
        public Kind kind() { return kind; }
        /** Fixed position or follow offset (right, up, forward), scene units. */
        public double x() { return x; }
        /** Fixed position or follow offset y, scene units. */
        public double y() { return y; }
        /** Fixed position or follow offset z, scene units. */
        public double z() { return z; }
        /** Path of a {@link Kind#PATH} shot, else null. */
        public CinematicPath path() { return path; }
        /** Object of an orbit or follow shot, else null. */
        public String object() { return object; }
        /** Socket of a follow shot, or null. */
        public String socket() { return socket; }
        /** Orbit radius, scene units. */
        public double radius() { return radius; }
        /** Orbit elevation, degrees. */
        public double elevation() { return elevation; }
        /** Orbit speed, degrees per second. */
        public double speed() { return speed; }
        /** Orbit starting angle, degrees. */
        public double startAngle() { return startAngle; }
        /** Where it looks. */
        public Aim aim() { return aim; }
        /** Aimed object, or null. */
        public String aimObject() { return aimObject; }
        /** Aimed socket, or null. */
        public String aimSocket() { return aimSocket; }
        /** Aimed point x, scene units. */
        public double aimX() { return aimX; }
        /** Aimed point y, scene units. */
        public double aimY() { return aimY; }
        /** Aimed point z, scene units. */
        public double aimZ() { return aimZ; }
        /** Fixed yaw of {@link Aim#ANGLES}, Minecraft degrees. */
        public float yaw() { return yaw; }
        /** Fixed pitch of {@link Aim#ANGLES}, Minecraft degrees. */
        public float pitch() { return pitch; }
        /** Vertical field of view, degrees (NaN: the player's). */
        public float fov() { return fov; }
        /** Roll, degrees. */
        public float roll() { return roll; }
        /** Track of the field of view, or null. */
        public String fovTrack() { return fovTrack; }
        /** Track of the roll, or null. */
        public String rollTrack() { return rollTrack; }

        /** Local path tick, optionally retimed by a timeline track. */
        public double pathTick(Timeline.Sampler t) { return pathTime == null ? t.localAge() : t.value(pathTime); }
        /** Additive displacement along scene X, in scene units. */
        public double offsetX(Timeline.Sampler t) { return dx == null ? 0 : t.value(dx); }
        /** Additive displacement along scene Y, in scene units. */
        public double offsetY(Timeline.Sampler t) { return dy == null ? 0 : t.value(dy); }
        /** Additive displacement along scene Z, in scene units. */
        public double offsetZ(Timeline.Sampler t) { return dz == null ? 0 : t.value(dz); }
        /** Yaw offset in degrees after targeting. */
        public double pan(Timeline.Sampler t) { return pan == null ? 0 : t.value(pan); }
        /** Pitch offset in degrees after targeting. */
        public double tilt(Timeline.Sampler t) { return tilt == null ? 0 : t.value(tilt); }
        /** Phase that gives the shot's window, or null (ticks). */
        public String phase() { return phase; }
        /** First tick (ignored with a phase). */
        public int start() { return start; }
        /** Last tick, exclusive (ignored with a phase). */
        public int end() { return end; }
        /** Ticks of the blend from the previous shot. */
        public int blend() { return blend; }
        /** Easing of the blend. */
        public Timeline.Easing easing() { return easing; }

        /** First tick of this shot in a timeline (its phase's start, or its own start). */
        public int startIn(Timeline timeline) { return phase != null && timeline != null ? timeline.start(phase) : start; }

        void validate(Timeline timeline, int duration) {
            if (phase != null && (timeline == null || !timeline.hasPhase(phase)))
                throw new IllegalArgumentException("Camera shot reads unknown phase: " + phase);
            for (String t : new String[] {fovTrack, rollTrack, pathTime, dx, dy, dz, pan, tilt})
                if (t != null && (timeline == null || !timeline.hasTrack(t)))
                    throw new IllegalArgumentException("Camera shot reads unknown track: " + t);
            if (phase == null && start >= duration) throw new IllegalArgumentException("Camera shot starts after the effect ends: " + start);
        }

        /** Readable summary (diagnostics). */
        @Override public String toString() { return "Shot[" + kind + " " + (phase != null ? phase : start + ".." + end) + "]"; }
    }

    /** Builder of a {@link Shot}. */
    public static final class ShotBuilder {
        private final Shot.Kind kind;
        private double x, y, z;
        private CinematicPath path;
        private String object, socket;
        private double radius, elevation, speed, startAngle;
        private Shot.Aim aim;
        private String aimObject, aimSocket;
        private double aimX, aimY, aimZ;
        private CameraTrack motion;
        private double lead, zoomDistance;
        private double shakeYaw = 1, shakePitch = 1, shakeRadius;
        private ActorFraming framing;

        /** Signed angular shake gains in -1..1 and linear falloff radius around the focus in scene units, zero for no falloff. */
        public ShotBuilder vibration(double yaw, double pitch, double radius) {
            if (!(Math.abs(yaw) <= 1 && Math.abs(pitch) <= 1 && radius >= 0 && Double.isFinite(radius)))
                throw new IllegalArgumentException("Invalid vibration");
            shakeYaw = yaw;
            shakePitch = pitch;
            shakeRadius = radius;
            return this;
        }

        /** Layer a local track over the shot, starting at its first tick. */
        public ShotBuilder motion(CameraTrack track) {
            motion = Objects.requireNonNull(track);
            return this;
        }

        /** Aim at a scene object's future position, 0..40 ticks ahead. */
        public ShotBuilder lead(double ticks) {
            if (!(ticks >= 0 && ticks <= 40)) throw new IllegalArgumentException("Invalid lead");
            lead = ticks;
            return this;
        }

        /** Maintain framing of an object or point at the specified reference distance in scene units. */
        public ShotBuilder dollyZoom(double distance) {
            if (!(distance > 0 && Double.isFinite(distance))) throw new IllegalArgumentException("Invalid reference distance");
            zoomDistance = distance;
            return this;
        }

        private float yaw, pitch, fov = Float.NaN, roll;
        private String fovTrack, rollTrack, phase, pathTime, dx, dy, dz, pan, tilt;
        private int start, end = 12000, blend;
        private Timeline.Easing easing = Timeline.Easing.SMOOTH;

        private ShotBuilder(Shot.Kind kind) { this.kind = kind; }

        /** Follows a bone or locator of the followed object instead of its center (a follow shot only). */
        public ShotBuilder socket(String bone) {
            if (kind != Shot.Kind.FOLLOW) throw new IllegalStateException("Only follow shots take a socket");
            if (bone == null || !bone.matches("[A-Za-z0-9_.\\-]{1,64}")) throw new IllegalArgumentException("Bad bone name: " + bone);
            socket = bone;
            return this;
        }

        /** Starting angle of an orbit shot, degrees. */
        public ShotBuilder startAngle(double degrees) {
            if (!Double.isFinite(degrees)) throw new IllegalArgumentException("Bad angle");
            startAngle = degrees;
            return this;
        }

        /** Looks at an object's center. */
        public ShotBuilder lookAt(String object) { aim = Shot.Aim.OBJECT; aimObject = SkyAnchor.checkId(object); aimSocket = null; return this; }

        /** Looks at a bone or locator of an object. */
        public ShotBuilder lookAt(String object, String bone) {
            lookAt(object);
            if (bone == null || !bone.matches("[A-Za-z0-9_.\\-]{1,64}")) throw new IllegalArgumentException("Bad bone name: " + bone);
            aimSocket = bone;
            return this;
        }

        /** Looks at a scene point. */
        public ShotBuilder lookAt(double x, double y, double z) {
            aim = Shot.Aim.POINT;
            aimX = CinematicObject.coordinate(x); aimY = CinematicObject.coordinate(y); aimZ = CinematicObject.coordinate(z);
            return this;
        }

        /** Looks in fixed Minecraft angles (yaw 0 south, positive pitch down). */
        public ShotBuilder angles(float yaw, float pitch) {
            if (!Float.isFinite(yaw) || !(Math.abs(pitch) <= 90)) throw new IllegalArgumentException("Bad camera angles");
            aim = Shot.Aim.ANGLES; this.yaw = yaw; this.pitch = pitch;
            return this;
        }

        /** Looks along its own motion (or, following, along the object's front). */
        public ShotBuilder forward() { aim = Shot.Aim.FORWARD; return this; }

        /** Vertical field of view, degrees ({@value CinematicCamera#MIN_FOV}..{@value CinematicCamera#MAX_FOV}). */
        public ShotBuilder fov(float degrees) {
            if (!(degrees >= MIN_FOV && degrees <= MAX_FOV)) throw new IllegalArgumentException("FOV must be within " + MIN_FOV + ".." + MAX_FOV);
            fov = degrees;
            return this;
        }

        /** Field of view from a track (degrees, clamped like {@link #fov}). */
        public ShotBuilder fovTrack(String track) { fovTrack = SkyImage.name("track", track); return this; }

        /** Roll, degrees (±180). */
        public ShotBuilder roll(float degrees) {
            if (!(Math.abs(degrees) <= 180)) throw new IllegalArgumentException("Roll must be within ±180 degrees");
            roll = degrees;
            return this;
        }

        /** Roll from a track, degrees. */
        public ShotBuilder rollTrack(String track) { rollTrack = SkyImage.name("track", track); return this; }

        /** Remap local time to path ticks. Repeated values hold the camera, decreasing values reverse it. */
        public ShotBuilder pathTimeTrack(String track) {
            if (kind != Shot.Kind.PATH) throw new IllegalStateException("Retiming requires a path shot");
            pathTime = SkyImage.name("track", track);
            return this;
        }

        /** Add scene-axis displacement tracks before targeting. Null axes keep the base position. */
        public ShotBuilder offsetTracks(String x, String y, String z) {
            dx = x == null ? null : SkyImage.name("track", x);
            dy = y == null ? null : SkyImage.name("track", y);
            dz = z == null ? null : SkyImage.name("track", z);
            return this;
        }

        /** Add yaw and pitch tracks in Minecraft degrees after targeting. Null axes keep the base angle. */
        public ShotBuilder angleTracks(String yaw, String pitch) {
            pan = yaw == null ? null : SkyImage.name("track", yaw);
            tilt = pitch == null ? null : SkyImage.name("track", pitch);
            return this;
        }

        /** Window in local ticks: [{@code start}, {@code end}), 0..12000. */
        public ShotBuilder ticks(int start, int end) {
            if (start < 0 || end <= start || end > 12000) throw new IllegalArgumentException("Shot ticks must satisfy 0 <= start < end <= 12000");
            this.start = start; this.end = end; phase = null;
            return this;
        }

        /** Window of a phase of the host effect's timeline. */
        public ShotBuilder phase(String name) { phase = SkyImage.name("phase", name); return this; }

        /** Blend from the previous shot over {@code ticks} (0..600; 0 is a cut) with {@code easing}. */
        public ShotBuilder blend(int ticks, Timeline.Easing easing) {
            if (ticks < 0 || ticks > 600) throw new IllegalArgumentException("Blend must be within 0..600 ticks");
            blend = ticks;
            this.easing = Objects.requireNonNull(easing, "easing");
            return this;
        }

        /** Blend from the previous shot over {@code ticks} with a smooth easing. */
        public ShotBuilder blend(int ticks) { return blend(ticks, Timeline.Easing.SMOOTH); }

        /** The shot. */
        public Shot build() {
            if (kind == Shot.Kind.ACTORS && (aim != Shot.Aim.POINT || aimX != 0 || aimY != 0 || aimZ != 0))
                throw new IllegalStateException("An actor shot aims itself");
            if (aim == Shot.Aim.POINT && kind == Shot.Kind.FIXED && aimX == 0 && aimY == 0 && aimZ == 0 && x == 0 && y == 0 && z == 0)
                aim = Shot.Aim.ANGLES;
            if (lead > 0 && aim != Shot.Aim.OBJECT) throw new IllegalStateException("Lead requires an object");
            if ((zoomDistance > 0 || shakeRadius > 0) && aim != Shot.Aim.OBJECT && aim != Shot.Aim.POINT)
                throw new IllegalStateException("Distance effects require a focus");
            return new Shot(this);
        }
    }
}
