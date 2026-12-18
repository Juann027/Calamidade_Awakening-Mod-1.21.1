package dev.calamidade_awakening.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.calamidade_awakening.client.CameraBackend.CameraPose;
import dev.calamidade_awakening.api.CinematicMath;
import dev.calamidade_awakening.api.ModelMath;
import dev.calamidade_awakening.api.SkyMotionMath;
import dev.calamidade_awakening.api.SkyObjectsMath;
import dev.calamidade_awakening.api.VisualKind;
import dev.calamidade_awakening.api.ActorFramingMath;
import dev.calamidade_awakening.api.v1.ActorFraming;
import dev.calamidade_awakening.api.v1.CinematicCamera;
import dev.calamidade_awakening.api.v1.CinematicObject;
import dev.calamidade_awakening.api.v1.CinematicScene;
import dev.calamidade_awakening.api.v1.CinematicWindow;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.SkyImpostor;
import dev.calamidade_awakening.api.v1.SkyModel;
import dev.calamidade_awakening.api.v1.Timeline;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Synthetic cinematic scenes of the frame (0.17.1). Render thread only.
 *
 * <p>Once per frame ({@link #frame}, called by the {@link SkyObjectsFrame} when it resolves its objects) every active
 * instance whose effect has a {@link CinematicScene} is evaluated on its own clock: object positions (paths, orbits,
 * tracks), the hierarchy with sockets ({@link CinematicMath#resolve}), the synthetic camera (the real camera mapped
 * into the scene, or the scene camera's shots), the window's openness and the scene light. Each visible object
 * becomes an ordinary sky-object entry whose {@link Placed placement} is exact: camera-relative position, rotation and
 * size in blocks, scaled about the camera onto the sky shell per depth cluster. The existing {@link SkyModels},
 * {@link SkySprites} (images, analytical bodies, impostors), texture cache, budgets, coverage layer and shaders draw
 * them; nothing here owns geometry, textures or a render target.
 *
 * <p>Three stages, chosen per object ({@link CinematicMath.Representation}): the sky stage ({@code AFTER_SKY}, behind
 * the world, the default), the near-world stage ({@code AFTER_BLOCK_ENTITIES}, anchored models close to the player,
 * with the world's depth) and the window stage ({@code AFTER_TRIPWIRE_BLOCKS}, scenes with a {@link CinematicWindow}:
 * a masked background, a depth reset to far inside the window, the scene's objects, a second reset). With no active
 * scene the frame costs one empty scan of the resident instances.
 */
final class CinematicFrame {
    private double bars;
    double bars() { return bars; }
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    /** Draw order of cinematic entries: after every ordinary sky object. */
    static final int ORDER = 1_000_000;
    /** Frames an instance's memory (representation hysteresis) stays after its last use. */
    private static final int KEEP_FRAMES = 600;

    /**
     * How one cinematic object is drawn this frame.
     *
     * @param scene      instance order of its scene
     * @param object     object index in the scene
     * @param rep        stage
     * @param rel        camera-relative center, blocks
     * @param rotation   scene rotation (3 × 3)
     * @param sizeBlocks diameter, blocks
     * @param scale      shell scale of its depth cluster (1 in the near-world stage)
     * @param near       nearest shell distance of its cluster
     * @param far        farthest shell distance of its cluster
     * @param clusterKey depth cluster (unique in the frame)
     * @param pixels     apparent diameter, pixels
     * @param light      unit world direction toward the scene light, or null
     */
    record Placed(long scene, int object, CinematicMath.Representation rep, double[] rel, double[] rotation, double sizeBlocks,
                  double scale, double near, double far, long clusterKey, double pixels, double[] light, float lightIntensity,
                  int lightColor, float ambient, int ambientColor) {
        Placed withRep(CinematicMath.Representation value) {
            return new Placed(scene, object, value, rel, rotation, sizeBlocks, scale, near, far, clusterKey, pixels, light, lightIntensity,
                lightColor, ambient, ambientColor);
        }
    }

    /** One scene evaluated at one moment. */
    static final class Eval {
        StageScene.Cine cine;
        CinematicScene scene;
        Timeline.Sampler sampler;
        double tick, seconds;
        double[] origin;           // world position of the scene origin
        double[] camera;           // synthetic camera, scene units
        CinematicMath.Pose shot;   // scene camera pose (null: no camera)
        CinematicMath.Node[] nodes;
        double[] sizes;
        float[] opacity;
        float openness = 1;
        double bars;
        double bpu;
        float partial = 1;         // frame partial tick (actor shots read the entities at it)
        double[] actorFocus;       // focus of the last actor shot evaluated, scene units
        double[] focus;            // focus of the current shot when it is an actor shot, else null
        int unattached;            // broken parent chains at the evaluated tick
    }

    /** A window drawn this frame. */
    record Window(long scene, CinematicWindow window, float openness, float cx, float cy, float radius, float feather,
                  double[] center, double[] normal, float scaleX, float scaleY) {
        Window(long scene, CinematicWindow window, float openness, float cx, float cy, float radius, float feather) {
            this(scene, window, openness, cx, cy, radius, feather, null, null, 0, 0);
        }
    }

    /** Per-instance memory: last representation of each object (hysteresis) and the last evaluation (points). */
    private static final class Memory {
        CinematicMath.Representation[] reps;
        Eval last;
        long used;
    }

    private final StageScene scene;
    private final Map<Long, Memory> memory = new HashMap<>();
    private final Set<String> replaced = new HashSet<>();
    private final List<Window> windows = new ArrayList<>();
    private List<SkyObjectsFrame.Drawn> drawn = List.of();
    private long frame;
    private double p11 = 1 / Math.tan(Math.toRadians(35)), p00 = p11 * 9 / 16.0;
    private ShaderInstance windowShader;
    // F7 / tests: scenes, objects evaluated, synthetic, world, window, culled, over the cap, windows open, camera films.
    private int scenes, objects, synthetic, world, windowed, culled, capped, fallbacks;
    private boolean anyActive;

    CinematicFrame(StageScene scene) { this.scene = scene; }

    void windowShader(ShaderInstance shader) { windowShader = shader; }

    /** Projection terms of the frame (captured at {@code AFTER_SKY}; the frustum test of the next frame uses them). */
    void projection(Matrix4f projection) {
        if (projection.m11() > 0) { p11 = projection.m11(); p00 = projection.m00(); }
    }

    // ------------------------------------------------------------------------------------------------ frame

    /**
     * Evaluates the frame's scenes and builds their sky-object entries (drawing order: after every other sky object,
     * far to near). Returns the entries (empty without an active scene).
     */
    List<SkyObjectsFrame.Drawn> frame(Minecraft mc, Camera view, float partial, SkyModels models) {
        frame++;
        modelsRef = models;
        replaced.clear();
        windows.clear();
        immersive = false;
        scenes = objects = synthetic = world = windowed = culled = capped = fallbacks = 0;
        Vec3 eyeV = view.getPosition();
        List<StageScene.Cine> list = scene.cinematics(eyeV, partial);
        anyActive = !list.isEmpty();
        if (list.isEmpty()) {
            if (!memory.isEmpty() && frame % 300 == 0) memory.clear();
            drawn = List.of();
            return drawn;
        }
        var caps = CinematicMath.caps(ClientHooks.coordinator().limits());
        List<StageScene.Cine> chosen = new ArrayList<>(list);
        chosen.sort(Comparator.<StageScene.Cine>comparingInt(c -> c.kind().hero() ? 0 : 1)
            .thenComparing(Comparator.comparingDouble(StageScene.Cine::weight).reversed())
            .thenComparingLong(c -> c.event().order()));
        if (chosen.size() > caps.scenes()) chosen = chosen.subList(0, caps.scenes());
        double[] eye = {eyeV.x, eyeV.y, eyeV.z};
        var look = view.getLookVector();
        var up = view.getUpVector();
        var left = view.getLeftVector();
        double[] fwd = {look.x(), look.y(), look.z()}, upv = {up.x(), up.y(), up.z()}, right = {-left.x(), -left.y(), -left.z()};
        double tanY = 1 / p11, tanX = 1 / Math.max(p00, 1e-6);
        int height = Math.max(1, mc.getMainRenderTarget().height), width = Math.max(1, mc.getMainRenderTarget().width);
        List<SkyObjectsFrame.Drawn> out = new ArrayList<>();
        int sceneIndex = 0;
        for (StageScene.Cine c : chosen) {
            Eval e = evaluate(c, eye, partial, models);
            immersive |= e.scene.mode() == CinematicScene.Mode.DETACHED && (e.scene.window() == null || e.openness > .01);
            Memory mem = memory.computeIfAbsent(c.event().order(), k -> new Memory());
            mem.used = frame;
            mem.last = e;
            if (mem.reps == null || mem.reps.length != e.scene.objects().size())
                mem.reps = new CinematicMath.Representation[e.scene.objects().size()];
            scenes++;
            build(e, mem, eye, fwd, upv, right, tanX, tanY, width, height, caps, models, out, sceneIndex++);
        }
        memory.values().removeIf(m -> frame - m.used > KEEP_FRAMES);
        drawn = out;
        return drawn;
    }

    /** Evaluates one scene at the instance's current age (positions, hierarchy, camera, window, light). */
    Eval evaluate(StageScene.Cine c, double[] eye, float partial, SkyModels models) {
        Eval e = new Eval();
        e.partial = partial;
        e.cine = c;
        e.scene = c.kind().cinematic();
        e.tick = c.local();
        e.seconds = c.local() / 20.0;
        e.sampler = c.kind().clock().at(c.local());
        e.bpu = e.scene.blocksPerUnit();
        e.origin = new double[] {c.center().x + e.scene.originX(), c.center().y + e.scene.originY(), c.center().z + e.scene.originZ()};
        long order = c.event().order();
        e.nodes = nodes(e, e.tick, e.sampler, models, order);
        fallbacks += e.unattached;
        // Order: objects with their PATH / TARGET facing (a follow shot rides the turned object), then the camera, then
        // the objects that face the camera.
        facePaths(e, models, order);
        CinematicCamera cam = e.scene.camera();
        e.shot = cam == null ? null : cameraPose(e, e.tick, models, order);
        e.camera = e.scene.mode() == CinematicScene.Mode.DETACHED && e.shot != null ? e.shot.position()
            : CinematicMath.coupled(eye, e.origin, e.bpu);
        boolean faces = false;
        for (CinematicObject o : e.scene.objects()) if (o.facing() == CinematicObject.Facing.CAMERA) { faces = true; break; }
        if (faces) CinematicMath.resolve(e.nodes, sockets(e, models, order), e.camera);
        CinematicWindow w = e.scene.window();
        if (w != null) e.openness = w.openness(e.sampler)
            * dev.calamidade_awakening.api.AtmosphereMath.rangeFade(
                c.center().distanceTo(new Vec3(eye[0], eye[1], eye[2])), c.kind().range);
        return e;
    }

    /** Resolves PATH facing (the position one tick ahead) of a scene's nodes; nothing when no object faces its path. */
    private void facePaths(Eval e, SkyModels models, long order) {
        boolean path = false;
        for (CinematicObject o : e.scene.objects()) if (o.facing() == CinematicObject.Facing.PATH) { path = true; break; }
        if (!path) return;
        var ahead = nodes(e, e.tick + 1, e.cine.kind().clock().at(e.cine.local() + 1), models, order);
        for (int i = 0; i < e.nodes.length; i++) e.nodes[i].ahead = ahead[i].position.clone();
        CinematicMath.resolve(e.nodes, sockets(e, models, order), null);
    }

    /**
     * Object nodes at {@code tick}: local positions (position, path, orbit, tracks), orientation, spin; resolved (TARGET
     * facing included, PATH and CAMERA facing not). At the evaluated tick, {@code e.unattached} gets the broken chains.
     */
    private CinematicMath.Node[] nodes(Eval e, double tick, Timeline.Sampler sampler, SkyModels models, long order) {
        List<CinematicObject> list = e.scene.objects();
        int n = list.size();
        CinematicMath.Node[] nodes = new CinematicMath.Node[n];
        if (e.sizes == null) { e.sizes = new double[n]; e.opacity = new float[n]; }
        double seconds = tick / 20.0;
        for (int i = 0; i < n; i++) {
            CinematicObject o = list.get(i);
            CinematicMath.Node node = new CinematicMath.Node();
            node.parent = o.parent() == null ? -1 : e.scene.indexOf(o.parent());
            node.socket = o.socket();
            double x = o.x() + track(sampler, o, CinematicObject.Param.X, 0);
            double y = o.y() + track(sampler, o, CinematicObject.Param.Y, 0);
            double z = o.z() + track(sampler, o, CinematicObject.Param.Z, 0);
            if (o.path() != null) {
                double[] p = o.path().at(tick);
                x += p[0]; y += p[1]; z += p[2];
            }
            if (o.orbitRadius() > 0) {
                double a = CinematicMath.orbitAngle(o.orbitPhase(), o.orbitPeriod(), seconds) + track(sampler, o, CinematicObject.Param.ORBIT, 0);
                double[] p = CinematicMath.orbit(o.orbitRadius(), a, o.orbitInclination());
                x += p[0]; y += p[1]; z += p[2];
            }
            node.local[0] = x; node.local[1] = y; node.local[2] = z;
            node.yaw = o.yaw() + track(sampler, o, CinematicObject.Param.YAW, 0);
            node.pitch = o.pitch() + track(sampler, o, CinematicObject.Param.PITCH, 0);
            node.roll = o.roll() + track(sampler, o, CinematicObject.Param.ROLL, 0);
            node.spin = o.spin() == 0 ? 0 : (o.spin() * seconds) % 360.0;
            node.facing = switch (o.facing()) {
                case PATH -> CinematicMath.Facing.PATH;
                case CAMERA -> CinematicMath.Facing.CAMERA;
                case TARGET -> CinematicMath.Facing.TARGET;
                default -> CinematicMath.Facing.FIXED;
            };
            node.target = o.target() == null ? -1 : e.scene.indexOf(o.target());
            if (tick == e.tick) {
                double size = o.size();
                if (o.track(CinematicObject.Param.SIZE) != null) size *= Math.clamp(sampler.value(o.track(CinematicObject.Param.SIZE)), 0, 1000);
                e.sizes[i] = size;
                float op = o.opacity();
                if (o.track(CinematicObject.Param.OPACITY) != null) op *= Math.clamp(sampler.value(o.track(CinematicObject.Param.OPACITY)), 0f, 1f);
                if (o.weightPhase() != null) op *= sampler.weight(o.weightPhase());
                e.opacity[i] = op;
            }
            nodes[i] = node;
        }
        int broken = CinematicMath.resolve(nodes, sockets(e, models, order), null);
        if (tick == e.tick) e.unattached = broken;
        return nodes;
    }

    private static float track(Timeline.Sampler s, CinematicObject o, CinematicObject.Param p, float otherwise) {
        String t = o.track(p);
        if (t == null) return otherwise;
        float v = s.value(t);
        return Float.isFinite(v) ? v : otherwise;
    }

    /** Socket offsets of model objects (their last pose; one frame behind while animated). */
    private CinematicMath.Sockets sockets(Eval e, SkyModels models, long order) {
        return (node, bone) -> {
            CinematicObject parent = e.scene.objects().get(node);
            if (parent.kind() != CinematicObject.Kind.MODEL || models == null) return null;
            return models.cinematicSocket(parent.model(), key(order, node), bone, e.sizes[node]);
        };
    }

    /** Key of one object of one instance (level of detail, poses, sockets). */
    static long key(long order, int object) { return order * 64 + object; }

    // ------------------------------------------------------------------------------------------------ camera

    /** The scene camera's pose at {@code tick} (shots, blends, tracks), scene units. */
    CinematicMath.Pose cameraPose(Eval e, double tick, SkyModels models, long order) {
        CinematicCamera cam = e.scene.camera();
        Timeline timeline = e.cine.kind().clock();
        List<CinematicMath.Shot> windows = new ArrayList<>(cam.shots().size());
        for (CinematicCamera.Shot s : cam.shots()) {
            int start = s.startIn(timeline);
            int end = s.phase() != null ? timeline.end(s.phase()) : s.end();
            windows.add(new CinematicMath.Shot(start, end, s.blend()));
        }
        int[] idx = new int[2];
        double raw = CinematicMath.active(windows, tick, idx);
        CinematicCamera.Shot current = cam.shots().get(idx[0]);
        Timeline.Sampler sampler = timeline.at(tick);
        e.actorFocus = null;
        CinematicMath.Pose pose = shotPose(e, current, windows.get(idx[0]).start(), tick, sampler);
        e.focus = e.actorFocus;
        if (idx[1] >= 0) {
            double currentBars = e.bars;
            CinematicMath.Pose previous = shotPose(e, cam.shots().get(idx[1]), windows.get(idx[1]).start(), tick, sampler);
            double mix = current.easing().apply(raw);
            e.bars = Math.clamp(e.bars + mix * (currentBars - e.bars), 0, .4);
            pose = CinematicMath.blend(previous, pose, mix);
        }
        return pose;
    }

    private CinematicMath.Pose shotPose(Eval e, CinematicCamera.Shot s, int start, double tick, Timeline.Sampler sampler) {
        double[] pos, forward = null, actorFocus = null;
        double since = Math.max(0, tick - start) / 20.0;
        CinematicMath.Node target = s.object() == null ? null : node(e, s.object());
        switch (s.kind()) {
            case PATH -> {
                double pathTick = s.pathTick(sampler);
                pos = s.path().at(pathTick);
                forward = CinematicMath.sub(s.path().at(pathTick + 1), pos);
                if (CinematicMath.length(forward) < 1e-9)
                    forward = CinematicMath.sub(pos, s.path().at(pathTick - 1));
            }
            case ORBIT -> {
                double[] c = target == null ? new double[3] : target.position;
                double a = Math.toRadians(s.startAngle() + s.speed() * since), el = Math.toRadians(s.elevation());
                double r = s.radius();
                pos = new double[] {c[0] + r * Math.cos(el) * Math.cos(a), c[1] + r * Math.sin(el), c[2] + r * Math.cos(el) * Math.sin(a)};
                double sign = Math.signum(s.speed() == 0 ? 1 : s.speed());
                forward = new double[] {-Math.sin(a) * sign, 0, Math.cos(a) * sign};
            }
            case FOLLOW -> {
                double[] c = target == null ? new double[3] : target.position.clone();
                double[] rot = target == null ? CinematicMath.identity() : target.rotation;
                if (target != null && s.socket() != null) {
                    int i = e.scene.indexOf(s.object());
                    double[] off = e.scene.objects().get(i).kind() == CinematicObject.Kind.MODEL && modelsRef != null
                        ? modelsRef.cinematicSocket(e.scene.objects().get(i).model(), key(e.cine.event().order(), i), s.socket(), e.sizes[i]) : null;
                    if (off != null) {
                        double[] w = CinematicMath.apply(rot, off[0], off[1], off[2]);
                        c[0] += w[0]; c[1] += w[1]; c[2] += w[2];
                    }
                }
                double[] f = CinematicMath.apply(rot, 0, 0, -1), u = CinematicMath.apply(rot, 0, 1, 0);
                double[] r = {f[1] * u[2] - f[2] * u[1], f[2] * u[0] - f[0] * u[2], f[0] * u[1] - f[1] * u[0]};
                pos = new double[] {c[0] + r[0] * s.x() + u[0] * s.y() + f[0] * s.z(), c[1] + r[1] * s.x() + u[1] * s.y() + f[1] * s.z(),
                    c[2] + r[2] * s.x() + u[2] * s.y() + f[2] * s.z()};
                forward = f;
            }
            case ACTORS -> {
                double end = windowEnd(e, s);
                double progress = end > start ? (tick - start) / (end - start) : 1;
                ActorFramingMath.Frame f = actors(e, s.framing(), progress,
                    Float.isNaN(s.fov()) ? playerFov() : s.fov());
                pos = f.camera();
                actorFocus = f.focus();
                e.actorFocus = actorFocus;
            }
            default -> pos = new double[] {s.x(), s.y(), s.z()};
        }
        pos[0] += s.offsetX(sampler);
        pos[1] += s.offsetY(sampler);
        pos[2] += s.offsetZ(sampler);
        float fov = s.fovTrack() != null ? Math.clamp(sampler.value(s.fovTrack()), CinematicCamera.MIN_FOV, CinematicCamera.MAX_FOV)
            : Float.isNaN(s.fov()) ? playerFov() : s.fov();
        float roll = s.rollTrack() != null ? sampler.value(s.rollTrack()) : s.roll();
        var frame = s.motion() == null ? null : s.motion().at(Math.max(0, tick - start));
        e.bars = frame == null ? 0 : frame.bars();
        double shake = 0;
        if (frame != null) {
            pos[0] += frame.x();
            pos[1] += frame.y();
            pos[2] += frame.z();
            roll += (float) frame.roll();
            fov = (float) Math.clamp(fov + frame.fovDelta(), CinematicCamera.MIN_FOV, CinematicCamera.MAX_FOV);
            if (dev.calamidade_awakening.config.ClientConfig.motionEffects())
                shake = frame.shake() * dev.calamidade_awakening.config.ClientConfig.screenEffects();
        }

        double distance = 0;
        CinematicMath.Pose aimed = actorFocus != null ? focus(s, pos, actorFocus, roll, fov) : switch (s.aim()) {
            case OBJECT -> {
                CinematicMath.Node aim = node(e, s.aimObject());
                if (s.lead() > 0 && aim != null) {
                    double future = tick + s.lead();
                    aim = nodes(e, future, e.cine.kind().clock().at(future), modelsRef,
                        e.cine.event().order())[e.scene.indexOf(s.aimObject())];
                }
                double[] p = aim == null ? new double[3] : aim.position.clone();
                if (aim != null && s.aimSocket() != null) {
                    int i = e.scene.indexOf(s.aimObject());
                    CinematicObject ao = e.scene.objects().get(i);
                    double[] off = ao.kind() == CinematicObject.Kind.MODEL && modelsRef != null
                        ? modelsRef.cinematicSocket(ao.model(), key(e.cine.event().order(), i), s.aimSocket(), e.sizes[i]) : null;
                    if (off != null) {
                        double[] w = CinematicMath.apply(aim.rotation, off[0], off[1], off[2]);
                        p[0] += w[0]; p[1] += w[1]; p[2] += w[2];
                    }
                }
                distance = CinematicMath.length(CinematicMath.sub(p, pos));
                yield focus(s, pos, p, roll, fov);
            }
            case POINT -> {
                double[] p = {s.aimX(), s.aimY(), s.aimZ()};
                distance = CinematicMath.length(CinematicMath.sub(p, pos));
                yield focus(s, pos, p, roll, fov);
            }
            case ANGLES -> new CinematicMath.Pose(pos, s.yaw(), s.pitch(), roll, fov);
            case FORWARD -> forward == null || CinematicMath.length(forward) < 1e-9 ? new CinematicMath.Pose(pos, 0, 0, roll, fov)
                : CinematicMath.lookAt(pos, new double[] {pos[0] + forward[0], pos[1] + forward[1], pos[2] + forward[2]}, roll, fov, 0);
        };
        if (actorFocus != null) distance = CinematicMath.length(CinematicMath.sub(actorFocus, pos));
        double pan = s.pan(sampler), tilt = s.tilt(sampler);
        if (frame != null) {
            double[] amplitude = s.vibration(shake, distance);
            pan += frame.yaw() + amplitude[0] * (.65 * Math.sin(1.31 * tick) + .35 * Math.sin(2.17 * tick));
            tilt += frame.pitch() + amplitude[1] * Math.sin(1.83 * tick);
        }
        if (pan == 0 && tilt == 0) return aimed;
        return new CinematicMath.Pose(aimed.position(), aimed.yaw() + pan,
            Math.clamp(aimed.pitch() + tilt, -90, 90), roll, aimed.fov());
    }

    private static double windowEnd(Eval e, CinematicCamera.Shot s) {
        Timeline timeline = e.cine.kind().clock();
        return s.phase() != null && timeline != null ? timeline.end(s.phase()) : s.end();
    }

    /**
     * 0.22.0: the actor framing of a shot in scene units. Bodies are read in blocks from the live caster and anchor
     * entity at the frame's partial tick (a missing actor falls back to the other one, then to the scene origin facing
     * south), framed by {@link ActorFramingMath}, then moved into the scene frame.
     */
    private ActorFramingMath.Frame actors(Eval e, ActorFraming framing, double progress, double fov) {
        var event = e.cine.event();
        ActorFramingMath.Body caster = body(scene.actor(event, true), e.partial);
        ActorFramingMath.Body anchor = body(scene.actor(event, false), e.partial);
        // The anchor of a placement on the caster is the caster: frame them alone.
        if (anchor != null && caster != null && anchor.x() == caster.x() && anchor.y() == caster.y() && anchor.z() == caster.z())
            anchor = null;
        ActorFramingMath.Body subject = framing.subject() == ActorFraming.Actor.CASTER ? caster : anchor;
        ActorFramingMath.Body other = framing.subject() == ActorFraming.Actor.CASTER ? anchor : caster;
        if (subject == null) { subject = other; other = null; }
        if (subject == null) subject = new ActorFramingMath.Body(e.origin[0], e.origin[1], e.origin[2],
            ActorFramingMath.STANDARD_HEIGHT, 0);
        var window = Minecraft.getInstance().getWindow();
        double aspect = Math.max(1, window.getWidth()) / (double) Math.max(1, window.getHeight());
        ActorFramingMath.Frame world = ActorFramingMath.frame(framing, subject, other, progress, fov, aspect);
        return new ActorFramingMath.Frame(toScene(e, world.camera()), toScene(e, world.focus()));
    }

    private static ActorFramingMath.Body body(net.minecraft.world.entity.Entity entity, float partial) {
        if (entity == null) return null;
        Vec3 p = entity.getPosition(partial);
        return new ActorFramingMath.Body(p.x, p.y, p.z, Math.max(.1, entity.getBbHeight()), entity.getViewYRot(partial));
    }

    private static double[] toScene(Eval e, double[] world) {
        return new double[] {(world[0] - e.origin[0]) / e.bpu, (world[1] - e.origin[1]) / e.bpu, (world[2] - e.origin[2]) / e.bpu};
    }

    private static CinematicMath.Pose focus(CinematicCamera.Shot shot, double[] pos, double[] target, double roll, double fov) {
        if (shot.zoomDistance() > 0) {
            double d = Math.max(1e-6, CinematicMath.length(CinematicMath.sub(target, pos)));
            fov = Math.clamp(2 * Math.toDegrees(Math.atan(Math.tan(Math.toRadians(fov / 2))
                * shot.zoomDistance() / d)), 10, 130);
        }
        return CinematicMath.lookAt(pos, target, roll, fov, 0);
    }

    private SkyModels modelsRef;

    /** The model renderer the sockets read (set once by the sky objects frame). */
    void models(SkyModels value) { modelsRef = value; }

    private static CinematicMath.Node node(Eval e, String id) {
        int i = id == null ? -1 : e.scene.indexOf(id);
        return i < 0 ? null : e.nodes[i];
    }

    private static float playerFov() {
        return Minecraft.getInstance().options.fov().get().floatValue();
    }

    /**
     * The world camera pose RimuLib plays for an instance's cinematic camera at {@code partial} (called by the film's
     * path): an anchored scene moves the real camera to the shot's world position; a detached one keeps it at the
     * player's eye and takes only the direction, roll and field of view. Null when the instance or its camera is gone.
     */
    CameraPose film(long order, Vec3 eyeV, float partial) {
        Minecraft mc = Minecraft.getInstance();
        StageScene.Cine c = scene.cinematic(order, eyeV, partial);
        if (c == null || c.kind().cinematic().camera() == null) return null;
        Eval e = new Eval();
        e.partial = partial;
        e.cine = c;
        e.scene = c.kind().cinematic();
        e.tick = c.local();
        e.seconds = c.local() / 20.0;
        e.sampler = c.kind().clock().at(c.local());
        e.bpu = e.scene.blocksPerUnit();
        e.origin = new double[] {c.center().x + e.scene.originX(), c.center().y + e.scene.originY(), c.center().z + e.scene.originZ()};
        e.nodes = nodes(e, e.tick, e.sampler, modelsRef, order);
        facePaths(e, modelsRef, order);
        CinematicMath.Pose p = cameraPose(e, e.tick, modelsRef, order);
        Vec3 position = e.scene.mode() == CinematicScene.Mode.ANCHORED
            ? new Vec3(e.origin[0] + p.position()[0] * e.bpu, e.origin[1] + p.position()[1] * e.bpu, e.origin[2] + p.position()[2] * e.bpu)
            : eyeV;
        bars = e.bars;
        if (e.scene.mode() == CinematicScene.Mode.ANCHORED && e.scene.camera().collision()
                && mc.level != null && mc.player != null) {
            // 0.22.0: an actor shot keeps the camera on the actors' side of a wall (ray from what it looks at).
            Vec3 from = eyeV;
            if (e.focus != null) from = new Vec3(e.origin[0] + e.focus[0] * e.bpu, e.origin[1] + e.focus[1] * e.bpu,
                e.origin[2] + e.focus[2] * e.bpu);
            var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(from, position,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, mc.player));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                double distance = from.distanceTo(hit.getLocation());
                position = from.lerp(position, Math.max(0, distance - .25) / Math.max(1e-6, from.distanceTo(position)));
            }
        }
        double[] l = p.look();
        Vec3 look = position.add(l[0] * 16, l[1] * 16, l[2] * 16);
        if (mc.level == null) return null;
        return new CameraPose(position, look, (float) p.fov(), (float) p.roll());
    }

    // ------------------------------------------------------------------------------------------------ entries

    /** Builds the sky-object entries of one evaluated scene. */
    private void build(Eval e, Memory mem, double[] eye, double[] fwd, double[] up, double[] right, double tanX, double tanY, int width,
                       int height, CinematicMath.Caps caps, SkyModels models, List<SkyObjectsFrame.Drawn> out, int sceneIndex) {
        CinematicScene sc = e.scene;
        List<CinematicObject> list = sc.objects();
        int n = list.size();
        long order = e.cine.event().order();
        CinematicWindow win = sc.window();
        boolean windowedScene = win != null;
        if (windowedScene && e.openness <= 1e-3) return;
        double[] lightPos = sc.light() == null ? null : e.nodes[sc.indexOf(sc.light())].position;
        int lightIndex = sc.light() == null ? -1 : sc.indexOf(sc.light());
        double[][] rel = new double[n][];
        double[] dist = new double[n], radius = new double[n], pixels = new double[n];
        boolean[] visible = new boolean[n];
        List<Integer> drawable = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            CinematicObject o = list.get(i);
            objects++;
            if (o.kind() == CinematicObject.Kind.MODEL && models != null) models.asset(o.model().model());   // load early
            if (o.kind() == CinematicObject.Kind.EMPTY) continue;
            double[] p = e.nodes[i].position;
            rel[i] = new double[] {(p[0] - e.camera[0]) * e.bpu, (p[1] - e.camera[1]) * e.bpu, (p[2] - e.camera[2]) * e.bpu};
            dist[i] = CinematicMath.length(rel[i]);
            radius[i] = e.sizes[i] / 2 * e.bpu;
            if (e.opacity[i] * e.cine.weight() * (windowedScene ? e.openness : 1) <= 1e-3) continue;
            if (!CinematicMath.inView(rel[i], radius[i] * 1.15, fwd, right, up, tanX * 1.05, tanY * 1.05)) { culled++; continue; }
            pixels[i] = CinematicMath.pixels(radius[i], dist[i], p11, height);
            visible[i] = true;
            drawable.add(i);
        }
        // Objects past the profile's cap: the largest on screen stay.
        if (drawable.size() > caps.objects()) {
            drawable.sort(Comparator.comparingDouble(i -> -pixels[i]));
            capped += drawable.size() - caps.objects();
            for (int k = caps.objects(); k < drawable.size(); k++) visible[drawable.get(k)] = false;
            drawable = new ArrayList<>(drawable.subList(0, caps.objects()));
        }
        // Stage of each object.
        CinematicMath.Representation[] rep = new CinematicMath.Representation[n];
        for (int i : drawable) {
            CinematicObject o = list.get(i);
            if (windowedScene) rep[i] = CinematicMath.Representation.WINDOW;
            else if (sc.mode() == CinematicScene.Mode.ANCHORED && caps.world() && o.world() && o.kind() == CinematicObject.Kind.MODEL)
                rep[i] = CinematicMath.representation(dist[i], radius[i], sc.worldRange(), mem.reps[i]);
            else rep[i] = CinematicMath.Representation.SYNTHETIC;
            mem.reps[i] = rep[i];
        }
        // Depth clusters of the sky or window stage (overlapping objects share one slice), far to near.
        List<Integer> shell = new ArrayList<>();
        for (int i : drawable) if (rep[i] != CinematicMath.Representation.WORLD) shell.add(i);
        double[][] centers = new double[shell.size()][];
        double[] radii = new double[shell.size()];
        for (int k = 0; k < shell.size(); k++) { centers[k] = rel[shell.get(k)]; radii[k] = radius[shell.get(k)]; }
        int[] cluster = CinematicMath.clusters(centers, radii);
        int clusters = 0;
        for (int c : cluster) clusters = Math.max(clusters, c + 1);
        double[] nearest = new double[clusters], near = new double[clusters], far = new double[clusters];
        java.util.Arrays.fill(nearest, Double.MAX_VALUE);
        java.util.Arrays.fill(near, Double.MAX_VALUE);
        for (int k = 0; k < shell.size(); k++) {
            int i = shell.get(k), c = cluster[k];
            nearest[c] = Math.min(nearest[c], dist[i]);
            near[c] = Math.min(near[c], Math.max(0, dist[i] - radius[i] * 1.05));
            far[c] = Math.max(far[c], dist[i] + radius[i] * 1.05);
        }
        int[] clusterOf = new int[n];
        java.util.Arrays.fill(clusterOf, -1);
        for (int k = 0; k < shell.size(); k++) clusterOf[shell.get(k)] = cluster[k];
        // Drawing order: clusters far to near, then distance far to near; near-world objects at the end.
        List<Integer> ordered = new ArrayList<>(drawable);
        ordered.sort(Comparator.<Integer>comparingInt(i -> clusterOf[i] < 0 ? Integer.MAX_VALUE : clusterOf[i])
            .thenComparingDouble(i -> -dist[i]));
        for (int i : ordered) {
            CinematicObject o = list.get(i);
            CinematicMath.Node node = e.nodes[i];
            double[] light = null;
            if (lightPos != null && i != lightIndex) {
                double[] d = CinematicMath.sub(lightPos, node.position);
                double len = CinematicMath.length(d);
                if (len > 1e-9) light = new double[] {d[0] / len, d[1] / len, d[2] / len};
            }
            boolean worldRep = rep[i] == CinematicMath.Representation.WORLD;
            int c = clusterOf[i];
            double scale = worldRep ? 1 : CinematicMath.shellScale(nearest[c]);
            Placed placed = new Placed(order, i, rep[i], rel[i], node.rotation, e.sizes[i] * e.bpu, scale,
                worldRep ? 0 : near[c] * scale, worldRep ? 1 : far[c] * scale, worldRep ? -1 : sceneIndex * 1000L + c, pixels[i], light,
                sc.lightIntensity(), sc.lightColor(), sc.ambient(), sc.ambientColor());
            float env = e.cine.weight() * e.opacity[i] * (windowedScene ? e.openness : 1);
            SkyObjectsFrame.Drawn d = entry(e, o, i, placed, env, order);
            if (d == null) continue;
            out.add(d);
            if (o.replaces() != null) replaced.add(o.replaces());
            switch (rep[i]) {
                case WORLD -> world++;
                case WINDOW -> windowed++;
                default -> synthetic++;
            }
        }
        if (windowedScene) windows.add(window(e, win, width, height, fwd, right, up));
    }

    /** One sky-object entry of an object (a model, image or impostor look with its exact placement). */
    private SkyObjectsFrame.Drawn entry(Eval e, CinematicObject o, int i, Placed placed, float env, long order) {
        double[] r = placed.rel();
        long key = key(order, i);
        double seconds = e.cine.age() / 20.0;
        double angular = Math.toDegrees(2 * Math.asin(Math.min(1, placed.sizeBlocks() / 2 / Math.max(CinematicMath.length(r), 1e-9))));
        switch (o.kind()) {
            case MODEL -> {
                SkyModel look = o.model();
                SkyModel.State base = look.sample(e.sampler, env);
                double[] a = ModelMath.angles(r[0], r[1], r[2]);
                SkyModel.State st = new SkyModel.State(base.opacity(), base.brightness(), a[0], a[1], (float) Math.min(angular, SkyModel.MAX_SIZE),
                    base.yaw(), base.pitch(), base.roll(), base.light(), base.emission());
                var sampled = new SkyModels.Sampled(st, null, e.sampler);
                var src = new SkyObjectsFrame.Source(look, st.brightness(), 0, 0, seconds, sampled, null, key, null, null, placed);
                return new SkyObjectsFrame.Drawn(src, st.opacity(), 0, 0, SkyMotionMath.IDENTITY);
            }
            case IMAGE -> {
                SkyImage look = o.image();
                SkyImage.State base = look.sample(e.sampler, env);
                // A body's disc is a fraction of the picture: the picture is sized so the disc has the object's diameter.
                double width = look.solid() != null || look.disc() < 1 ? angular / Math.max(look.disc(), .05) : angular;
                // A solid body turns with the object (SkySprites reads the placement's rotation); the quad faces the camera.
                double[] frame = SkyMotionMath.IDENTITY;
                double[] a = ModelMath.angles(r[0], r[1], r[2]);
                SkyImage.State st = new SkyImage.State(base.opacity(), base.brightness(), a[0], a[1], (float) Math.min(width, SkyImage.MAX_SIZE),
                    base.roll(), base.frame());
                Emission.State em = look.emission() == null ? null : look.emission().sample(e.sampler);
                var solid = look.solid() == null ? null : look.solid().sample(e.sampler);
                var src = new SkyObjectsFrame.Source(look, st.brightness(), 0, 0, seconds, st, null, key, em, solid, placed);
                return new SkyObjectsFrame.Drawn(src, st.opacity(), 0, 0, frame);
            }
            case IMPOSTOR -> {
                SkyImpostor look = o.impostor();
                SkyImpostor.State base = look.sample(e.sampler, env);
                // The view the camera sees is chosen in the object's frame (sky frames are stored transposed).
                double[] rot = placed.rotation();
                double[] frame = {rot[0], rot[3], rot[6], rot[1], rot[4], rot[7], rot[2], rot[5], rot[8]};
                double[] local = CinematicMath.applyInverse(rot, r[0], r[1], r[2]);
                double[] a = ModelMath.angles(local[0], local[1], local[2]);
                SkyImpostor.State st = new SkyImpostor.State(base.opacity(), base.brightness(), a[0], a[1],
                    (float) Math.min(angular, SkyImage.MAX_SIZE), base.yaw(), base.pitch(), base.frame());
                var src = new SkyObjectsFrame.Source(look, st.brightness(), 0, 0, seconds, st, null, key, null, null, placed);
                return new SkyObjectsFrame.Drawn(src, st.opacity(), 0, 0, frame);
            }
            default -> { return null; }
        }
    }

    /** The screen circle of a window (pixels), its openness and feather. */
    private Window window(Eval e, CinematicWindow w, int width, int height, double[] fwd, double[] right, double[] up) {
        if (w.shape() == CinematicWindow.Shape.FULL)
            return new Window(e.cine.event().order(), w, e.openness, width / 2f, height / 2f, 1e7f, 1f);
        int i = e.scene.indexOf(w.object());
        double[] p = e.nodes[i].position;
        double[] rel = {(p[0] - e.camera[0]) * e.bpu, (p[1] - e.camera[1]) * e.bpu, (p[2] - e.camera[2]) * e.bpu};
        double z = CinematicMath.dot(rel, fwd);
        double rb = w.radius() * e.bpu;
        if (w.planar()) {
            double[] axis = CinematicMath.apply(e.nodes[i].rotation, 0, 0, 1);
            double[] center = {CinematicMath.dot(rel, right), CinematicMath.dot(rel, up), z};
            double[] normal = {CinematicMath.dot(axis, right), CinematicMath.dot(axis, up), CinematicMath.dot(axis, fwd)};
            return new Window(e.cine.event().order(), w, e.openness, width * .5f, height * .5f, (float) rb,
                w.feather(), center, normal, (float) (2 / (width * p00)), (float) (2 / (height * p11)));
        }
        if (z <= 1e-3) {
            // Behind or at the camera: inside the portal's sphere means the whole screen, otherwise nothing.
            return CinematicMath.length(rel) <= rb ? new Window(e.cine.event().order(), w, e.openness, width / 2f, height / 2f, 1e7f, 1f)
                : new Window(e.cine.event().order(), w, 0, 0, 0, 0, 0);
        }
        double x = CinematicMath.dot(rel, right), y = CinematicMath.dot(rel, up);
        float cx = (float) ((x / z * p00 * .5 + .5) * width), cy = (float) ((y / z * p11 * .5 + .5) * height);
        float radius = (float) (CinematicMath.pixels(rb, CinematicMath.length(rel), p11, height) / 2);
        return new Window(e.cine.event().order(), w, e.openness, cx, cy, radius, Math.max(1, radius * w.feather()));
    }

    // ------------------------------------------------------------------------------------------------ stages

    /** True when a camera-relative sphere is in the view of the last frame (with a margin). */
    boolean inView(double[] rel, double radius, Camera view) {
        var look = view.getLookVector();
        var up = view.getUpVector();
        var left = view.getLeftVector();
        return CinematicMath.inView(rel, radius, new double[] {look.x(), look.y(), look.z()}, new double[] {-left.x(), -left.y(), -left.z()},
            new double[] {up.x(), up.y(), up.z()}, 1.05 / Math.max(p00, 1e-6), 1.05 / p11);
    }

    /** True when the frame has at least one active scene (inactive frames skip the late stages entirely). */
    boolean active() { return anyActive; }
    private boolean immersive;
    boolean hideClouds() { return anyActive && immersive; }

    /** Ids of sky objects replaced by visible cinematic objects this frame. */
    Set<String> replaced() { return replaced; }

    /** Windows of this frame, in order. */
    List<Window> windows() { return windows; }

    /** Sets the window uniforms (off when {@code w} is null) on a sky-object shader. */
    static void windowUniforms(ShaderInstance shader, Window w) {
        if (w != null && w.center() != null) {
            double[] c = w.center(), n = w.normal();
            shader.safeGetUniform("CaGate").set((float)c[0], (float)c[1], (float)c[2], w.scaleX());
            shader.safeGetUniform("CaNormal").set((float)n[0], (float)n[1], (float)n[2], w.scaleY());
        } else shader.safeGetUniform("CaGate").set(0f, 0f, 0f, 0f);
        if (w == null) shader.safeGetUniform("CaWindow").set(0f, 0f, 0f, 0f);
        else shader.safeGetUniform("CaWindow").set(w.cx(), w.cy(), Math.max(w.radius(), 1e-3f), w.feather());
    }

    /**
     * Draws a window's background and resets the depth inside it to far (so the world it replaces does not hide the
     * scene's objects or world-space effects). {@code depthOnly}: only the reset (after the objects).
     */
    void drawWindowVeil(Window w, Matrix4f modelView, boolean depthOnly) {
        if (windowShader == null || w.openness() <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        Camera view = mc.gameRenderer.getMainCamera();
        var look = view.getLookVector();
        var up = view.getUpVector();
        var left = view.getLeftVector();
        CinematicWindow cw = w.window();
        windowUniforms(windowShader, w);
        float[] top = channels(cw.top()), bottom = channels(cw.bottom());
        windowShader.safeGetUniform("CaWindowTop").set(top[0], top[1], top[2], w.openness());
        windowShader.safeGetUniform("CaWindowBottom").set(bottom[0], bottom[1], bottom[2], cw.stars());
        windowShader.safeGetUniform("CaWindowFwd").set(look.x(), look.y(), look.z(), depthOnly ? 1f : 0f);
        windowShader.safeGetUniform("CaWindowUp").set(up.x(), up.y(), up.z(), (float) (1 / p11));
        windowShader.safeGetUniform("CaWindowRight").set(-left.x(), -left.y(), -left.z(), (float) (1 / p00));
        RenderSystem.setShader(() -> windowShader);
        if (depthOnly) {
            RenderSystem.colorMask(false, false, false, false);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_ALWAYS);
            RenderSystem.depthMask(true);
        } else {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        }
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        b.addVertex(-1, -1, 0);
        b.addVertex(1, -1, 0);
        b.addVertex(1, 1, 0);
        b.addVertex(-1, 1, 0);
        BufferUploader.drawWithShader(b.buildOrThrow());
        if (depthOnly) {
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
            RenderSystem.disableDepthTest();
        }
    }

    /** Channels of an ARGB color, 0..1 (the frame buffer is not linear: the background is written as given). */
    private static float[] channels(int argb) {
        return new float[] {(argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f};
    }

    // ------------------------------------------------------------------------------------------------ points

    /**
     * World point of an object (or its socket) of the scene of instance {@code order} (or, when that instance has no
     * scene, of any active scene with that object id), from the last evaluated frame: {@code eye + rel}. Null when not
     * active.
     */
    Vec3 point(long order, String object, String socket, SkyModels models) {
        Memory m = memory.get(order);
        Eval e = m != null && frame - m.used <= 1 ? m.last : null;
        if (e == null || e.scene.indexOf(object) < 0) {
            e = null;
            for (Memory other : memory.values())
                if (frame - other.used <= 1 && other.last != null && other.last.scene.indexOf(object) >= 0) { e = other.last; break; }
        }
        if (e == null) return null;
        int i = e.scene.indexOf(object);
        double[] p = e.nodes[i].position.clone();
        if (socket != null && e.scene.objects().get(i).kind() == CinematicObject.Kind.MODEL && models != null) {
            double[] off = models.cinematicSocket(e.scene.objects().get(i).model(), key(e.cine.event().order(), i), socket, e.sizes[i]);
            if (off != null) {
                double[] w = CinematicMath.apply(e.nodes[i].rotation, off[0], off[1], off[2]);
                p[0] += w[0]; p[1] += w[1]; p[2] += w[2];
            }
        }
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double[] w = CinematicMath.worldPoint(new double[] {eye.x, eye.y, eye.z}, p, e.camera, e.bpu);
        return new Vec3(w[0], w[1], w[2]);
    }

    // ------------------------------------------------------------------------------------------------ diagnostics

    /** {scenes, objects, synthetic, world, window, culled, capped, windows, hierarchy fallbacks} of the last frame. */
    int[] counters() {
        int open = 0;
        for (Window w : windows) if (w.openness() > 0) open++;
        return new int[] {scenes, objects, synthetic, world, windowed, culled, capped, open, fallbacks};
    }

    /** Releases every memory (leaving the world, reload). */
    void clear() {
        bars = 0;
        memory.clear();
        replaced.clear();
        windows.clear();
        immersive = false;
        drawn = List.of();
        anyActive = false;
    }

    /** Last scene evaluation of an instance (tests), or null. */
    Eval last(long order) {
        Memory m = memory.get(order);
        return m == null ? null : m.last;
    }

    static VisualKind kindOf(long order) { return null; }
}
