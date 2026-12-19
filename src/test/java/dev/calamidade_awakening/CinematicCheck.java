package dev.calamidade_awakening;

import dev.calamidade_awakening.api.CinematicMath;
import dev.calamidade_awakening.api.ModelMath;
import dev.calamidade_awakening.api.SkyObjectsMath;
import dev.calamidade_awakening.api.v1.CinematicCamera;
import dev.calamidade_awakening.api.v1.CameraTrack;
import dev.calamidade_awakening.api.v1.ActionCamera;
import dev.calamidade_awakening.api.v1.CinematicObject;
import dev.calamidade_awakening.api.v1.CinematicPath;
import dev.calamidade_awakening.api.v1.CinematicScene;
import dev.calamidade_awakening.api.v1.CinematicWindow;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Synthetic Space &amp; Cinematics 0.17.1: transforms and orientation, the object hierarchy (parents, sockets, facing,
 * cycles), orbits and paths, camera shots and blends, projection, frustum and apparent size, depth clusters and shell
 * scaling, the near-world hysteresis, placement, profile caps and view-aware admission, sky continuity
 * ({@code fromSky}), the public API's validation and the wiring of shaders, stages and hooks (an inactive frame returns
 * before any work). Pure; part of checkBudget, also alone through {@code ./gradlew testCinematic}.
 */
public final class CinematicCheck {
    private static void action() {
        var a = new ActionCamera.Pose(170, 4, 2, 1, 1, 3);
        var b = new ActionCamera.Pose(-170, 2, 1, 2, .8, -3);
        check(ActionCamera.segment(a,b,9.99,0,10,2,ActionCamera.Move.CUT)==a,"hold until cut");
        check(ActionCamera.segment(a,b,10,0,10,2,ActionCamera.Move.CUT)==b,"cut on marker");
        check(ActionCamera.segment(a,b,7.9,0,10,2,ActionCamera.Move.WHIP)==a,"hold before whip");
        var mid = ActionCamera.segment(a,b,9,0,10,2,ActionCamera.Move.WHIP);
        near(mid.orbit(),180,1e-9,"short arc");
        near(mid.distance(),3,1e-9,"no anchor crossing");
        near(mid.fov(),.9,1e-9,"lens");
        near(ActionCamera.blend(a,b,.5,ActionCamera.Move.SPIN).orbit(),0,1e-9,"explicit long arc");
        check(ActionCamera.blend(a,b,.5,ActionCamera.Move.PUNCH).distance()<3,"fast push");
        near(ActionCamera.weight(0,60,5,6),0,1e-9,"gameplay entry");
        near(ActionCamera.weight(60,60,5,6),0,1e-9,"restoration");
        near(ActionCamera.weight(2,4,5,5),1,1e-9,"short clip");
        near(ActionCamera.weight(55,60,5,10),.5,1e-9,"exit blend");
        vec(ActionCamera.fromView(a,33,2,3,-4,0).offset(33),new double[]{2,3,-4},1e-8,"original perspective");
        check(ActionCamera.fromView(a,33,0,0,0,1)==a,"full control");
        fails(() -> new ActionCamera.Pose(0,1,0,0,Double.NaN,0),"invalid lens");
    }

    private CinematicCheck() {}
    private static int passed;

    public static void main(String[] args) {
        run();
        System.out.println("testCinematic: " + passed + " checks passed");
    }

    static void run() {
        group("transforms", CinematicCheck::transforms);
        group("hierarchy", CinematicCheck::hierarchy);
        group("motion", CinematicCheck::motion);
        group("camera", CinematicCheck::camera);
        group("action", CinematicCheck::action);
        group("actors", () -> passed += ActorFramingCheck.run());
        group("director", () -> passed += ActionDirectorCheck.run());
        group("projection", CinematicCheck::projection);
        group("depth", CinematicCheck::depth);
        group("budget", CinematicCheck::budget);
        group("continuity", CinematicCheck::continuity);
        group("celestial", CinematicCheck::celestial);
        group("api", CinematicCheck::api);
        group("wiring", CinematicCheck::wiring);
    }

    private static void group(String name, Runnable body) {
        int before = passed;
        body.run();
        System.out.println("PASS cinematic." + name + " (" + (passed - before) + " checks)");
    }

    // ---------------------------------------------------------------- transforms

    private static void transforms() {
        // A model's front (−z) turned by (yaw, pitch) is Minecraft's look vector for that yaw and pitch.
        for (double yaw : new double[] {0, 37, 90, 180, -135}) for (double pitch : new double[] {0, 30, -60}) {
            double[] r = CinematicMath.rotation(yaw, pitch, 0);
            double[] front = CinematicMath.apply(r, 0, 0, -1), look = CinematicMath.look(yaw, pitch);
            vec(front, look, 1e-9, "front of rotation(" + yaw + ", " + pitch + ")");
            double[] a = CinematicMath.angles(look[0], look[1], look[2], 0);
            near(CinematicMath.wrap(a[0] - yaw), 0, 1e-7, "yaw back from look");
            near(a[1], pitch, 1e-7, "pitch back from look");
            // Orthonormal: the inverse is the transpose.
            double[] p = {1.5, -2, 3.25}, q = CinematicMath.apply(r, p[0], p[1], p[2]);
            vec(CinematicMath.applyInverse(r, q[0], q[1], q[2]), p, 1e-9, "inverse rotation");
            near(CinematicMath.length(q), CinematicMath.length(p), 1e-9, "rotation keeps lengths");
        }
        // Roll turns about the front axis: the front stays, up moves.
        double[] rolled = CinematicMath.rotation(30, 10, 45);
        vec(CinematicMath.apply(rolled, 0, 0, -1), CinematicMath.look(30, 10), 1e-9, "roll keeps the front");
        check(CinematicMath.dot(CinematicMath.apply(rolled, 0, 1, 0), CinematicMath.apply(CinematicMath.rotation(30, 10, 0), 0, 1, 0)) < .75,
            "roll turns up");
        near(CinematicMath.wrap(190), -170, 1e-12, "wrap");
        near(CinematicMath.wrap(-180), -180, 1e-12, "wrap at -180");
    }

    // ---------------------------------------------------------------- hierarchy

    private static CinematicMath.Node node(double x, double y, double z) {
        CinematicMath.Node n = new CinematicMath.Node();
        n.local[0] = x; n.local[1] = y; n.local[2] = z;
        return n;
    }

    private static void hierarchy() {
        // A child 10 units in front of a parent turned 90 degrees ends 10 units along the parent's front.
        CinematicMath.Node parent = node(100, 0, 0), child = node(0, 0, -10);
        parent.yaw = 90;
        child.parent = 0;
        CinematicMath.Node[] nodes = {parent, child};
        check(CinematicMath.resolve(nodes, (i, b) -> null, null) == 0, "no fallback");
        double[] f = CinematicMath.look(90, 0);
        vec(child.position, new double[] {100 + 10 * f[0], 10 * f[1], 10 * f[2]}, 1e-9, "child in the parent's frame");
        check(child.attached, "child attached");
        // Spin is not inherited: a spinning parent does not swing its child.
        parent.spin = 90;
        CinematicMath.resolve(nodes, (i, b) -> null, null);
        vec(child.position, new double[] {100 + 10 * f[0], 10 * f[1], 10 * f[2]}, 1e-9, "spin not inherited");
        parent.spin = 0;
        // A socket child sits on the bone (its offset turned with the parent).
        child.socket = "hand";
        child.local[2] = 0;
        CinematicMath.resolve(nodes, (i, b) -> "hand".equals(b) ? new double[] {0, 2, -3} : null, null);
        vec(child.position, new double[] {100 + 3 * f[0], 2, 3 * f[2]}, 1e-9, "socket offset turned with the parent");
        // An unknown socket falls back to the parent's center.
        child.socket = "missing";
        CinematicMath.resolve(nodes, (i, b) -> null, null);
        vec(child.position, new double[] {100, 0, 0}, 1e-9, "missing socket: parent center");
        // Cycles fall back to the origin, counted.
        CinematicMath.Node a = node(1, 0, 0), b = node(0, 1, 0);
        a.parent = 1; b.parent = 0;
        int fell = CinematicMath.resolve(new CinematicMath.Node[] {a, b}, (i, s) -> null, null);
        check(fell == 1, "cycle: the closing node falls back (" + fell + ")");
        check(a.attached && !b.attached, "cycle: broken at one node");
        vec(b.position, new double[] {0, 1, 0}, 1e-9, "fallback to the scene origin");
        // Local positions are in the parent's model frame (front −z; yaw 0 faces +z, so local +x is world −x).
        vec(a.position, new double[] {-1, 1, 0}, 1e-9, "the rest of the cycle hangs from it");
        // Facing CAMERA turns the front toward the camera; TARGET toward the target; PATH along the motion.
        CinematicMath.Node s = node(0, 0, 0), t = node(0, 50, 0);
        s.facing = CinematicMath.Facing.CAMERA;
        t.facing = CinematicMath.Facing.TARGET;
        t.target = 0;
        CinematicMath.Node m = node(5, 5, 5);
        m.facing = CinematicMath.Facing.PATH;
        m.ahead = new double[] {6, 5, 5};
        CinematicMath.resolve(new CinematicMath.Node[] {s, t, m}, (i, k) -> null, new double[] {10, 0, 0});
        vec(CinematicMath.apply(s.rotation, 0, 0, -1), new double[] {1, 0, 0}, 1e-9, "faces the camera");
        vec(CinematicMath.apply(t.rotation, 0, 0, -1), new double[] {0, -1, 0}, 1e-6, "faces the target");
        vec(CinematicMath.apply(m.rotation, 0, 0, -1), new double[] {1, 0, 0}, 1e-9, "faces along the path");
    }

    // ---------------------------------------------------------------- motion

    private static void motion() {
        var route = CinematicPath.linear().constantSpeed().key(0,0,0,0).key(1,1,0,0).key(20,1,9,0).build();
        vec(route.at(10), new double[]{1,4,0}, 1e-7, "uniform arc length");
        var first = new CameraTrack.Frame(0,0,0,170,0,0,0,0,0);
        var last = new CameraTrack.Frame(10,4,2,-170,0,0,10,2,.2);
        var curve = CameraTrack.hermite(0,0);
        var track = CameraTrack.builder().key(0,first,curve).key(10,last,curve).key(20,last,curve).build();
        var vib = CinematicCamera.Shot.fixed(1,2,3).lookAt("target").vibration(.5,1,20).build();
        near(vib.vibration(2,10)[0],.5,1e-8,"directional vibration");
        near(vib.vibration(2,21)[1],0,1e-8,"outside vibration radius");
        near(Math.abs(track.at(5).yaw()),180,1e-6,"shortest arc");
        near(track.at(5).x(),5,1e-8,"Hermite midpoint");
        near(track.at(15).shake(),2,1e-8,"hold");
        near(track.at(5).bars(),.1,1e-8,"bars");
        check(track.at(-1).equals(first) && track.at(21).equals(last),"boundary poses");
        near(CameraTrack.bezier(.2,.2,.6,.6).apply(.3),.3,1e-6,"linear Bezier");
        check(CameraTrack.spring(4,1).apply(.5)>1,"spring overshoot");
        check(CameraTrack.smoothDamp(6).apply(.5)<1,"critical damping");
        fails(() -> CameraTrack.builder().key(0,first,curve).key(0,last,curve),"key order");
        fails(() -> CameraTrack.bezier(2,0,.5,1),"bad handle");
        fails(() -> CinematicCamera.Shot.fixed(1,2,3).lead(2).build(),"lead without target");
        fails(() -> CinematicCamera.Shot.fixed(1,2,3).angles(0,0).dollyZoom(1).build(),"missing focus");

        for (double angle = 0; angle < 360; angle += 45) {
            double[] p = CinematicMath.orbit(20, angle, 30);
            near(CinematicMath.length(p), 20, 1e-9, "orbit radius at " + angle);
        }
        near(CinematicMath.orbitAngle(0, 10, 5), 180, 1e-9, "half a period is half a turn");
        near(CinematicMath.orbitAngle(90, 10, 10) % 360, 90, 1e-9, "phase after a full period");
        CinematicPath smooth = CinematicPath.smooth().key(0, 0, 0, 0).key(20, 10, 0, 0).key(40, 10, 10, 0).key(60, 0, 10, 0).build();
        vec(smooth.at(20), new double[] {10, 0, 0}, 1e-9, "smooth path passes its keys");
        vec(smooth.at(-5), new double[] {0, 0, 0}, 1e-9, "clamped before the first key");
        vec(smooth.at(999), new double[] {0, 10, 0}, 1e-9, "clamped after the last key");
        CinematicPath linear = CinematicPath.linear().key(0, 0, 0, 0).key(10, 10, 20, 30).build();
        vec(linear.at(5), new double[] {5, 10, 15}, 1e-9, "linear midpoint");
        var clock = Timeline.builder(30).track("move", Timeline.keyframe(0, 0), Timeline.keyframe(10, 10),
            Timeline.keyframe(20, 10), Timeline.keyframe(30, 0)).build();
        var shot = CinematicCamera.Shot.path(linear).pathTimeTrack("move")
            .offsetTracks(null, "move", null).angleTracks("move", null).build();
        check(shot.pathTick(clock.at(15)) == 10 && shot.pathTick(clock.at(25)) == 5, "hold and reverse");
        check(shot.offsetY(clock.at(2.5)) == 2.5 && shot.pan(clock.at(5)) == 5
            && shot.tilt(clock.at(5)) == 0, "partial motion and untouched angle");
        fails(() -> CinematicCamera.Shot.fixed(0, 0, 0).pathTimeTrack("move"), "retime non-path");
        fails(() -> CinematicWindow.full().planar(), "full screen cannot be a plane");
        check(CinematicWindow.portal("gate", 3).planar().build().planar()
            && !CinematicWindow.portal("gate", 3).build().planar(), "planar projection opt-in");
        check(!linear.isSmooth() && linear.keys() == 2 && linear.tick(1) == 10, "path accessors");
    }

    // ---------------------------------------------------------------- camera

    private static void camera() {
        List<CinematicMath.Shot> shots = List.of(new CinematicMath.Shot(0, 40, 0), new CinematicMath.Shot(40, 100, 20));
        int[] idx = new int[2];
        near(CinematicMath.active(shots, 10, idx), 1, 0, "first shot");
        check(idx[0] == 0 && idx[1] == -1, "first shot index");
        near(CinematicMath.active(shots, 50, idx), .5, 1e-12, "half way through the blend");
        check(idx[0] == 1 && idx[1] == 0, "blending from the first");
        near(CinematicMath.active(shots, 70, idx), 1, 0, "blend done");
        check(idx[1] == -1, "no previous after the blend");
        CinematicMath.Pose a = CinematicMath.lookAt(new double[] {0, 0, 0}, new double[] {0, 0, 10}, 170, 60, 0);
        CinematicMath.Pose b = CinematicMath.lookAt(new double[] {10, 0, 0}, new double[] {10, 10, 0.0001}, -170, 90, 0);
        CinematicMath.Pose mid = CinematicMath.blend(a, b, .5);
        vec(mid.position(), new double[] {5, 0, 0}, 1e-9, "blended position");
        near(mid.fov(), 75, 1e-9, "blended field of view");
        near(Math.abs(CinematicMath.wrap(mid.roll())), 180, 1e-9, "roll takes the short way");
        check(mid.pitch() < 0 && mid.pitch() > -90, "blended look between the two (pitch " + mid.pitch() + ")");
        check(CinematicMath.blend(a, b, 0) == a && CinematicMath.blend(a, b, 1) == b, "blend endpoints");
        vec(CinematicMath.lookAt(new double[] {0, 0, 0}, new double[] {3, 0, 0}, 0, 70, 0).look(), new double[] {1, 0, 0}, 1e-9, "lookAt");
        // Coupled camera and world points round-trip.
        double[] eye = {100, 64, -20}, origin = {90, 60, -50};
        double[] cam = CinematicMath.coupled(eye, origin, 4);
        double[] p = {cam[0] + 2, cam[1], cam[2]};
        vec(CinematicMath.worldPoint(eye, p, cam, 4), new double[] {108, 64, -20}, 1e-9, "world point of a coupled scene");
        vec(CinematicMath.worldPoint(eye, new double[] {0, 0, 0}, cam, 4), origin, 1e-9, "scene origin is the anchored origin");
    }

    // ---------------------------------------------------------------- projection

    private static void projection() {
        double p11 = 1 / Math.tan(Math.toRadians(35));
        double big = CinematicMath.pixels(1, 10, p11, 1000), small = CinematicMath.pixels(1, 100, p11, 1000);
        check(big > small * 9 && big < small * 11, "apparent size falls with distance");
        near(CinematicMath.pixels(5, 3, p11, 1000), 4000, 0, "inside the sphere");
        double[] fwd = {0, 0, 1}, right = {-1, 0, 0}, up = {0, 1, 0};
        double tan = Math.tan(Math.toRadians(35));
        check(CinematicMath.inView(new double[] {0, 0, 50}, 1, fwd, right, up, tan * 1.6, tan), "ahead is in view");
        check(!CinematicMath.inView(new double[] {0, 0, -50}, 1, fwd, right, up, tan * 1.6, tan), "behind is culled");
        check(CinematicMath.inView(new double[] {0, 0, -50}, 60, fwd, right, up, tan * 1.6, tan), "camera inside a sphere behind");
        check(!CinematicMath.inView(new double[] {0, 200, 50}, 1, fwd, right, up, tan * 1.6, tan), "far above is culled");
        check(CinematicMath.inView(new double[] {0, 36, 50}, 3, fwd, right, up, tan * 1.6, tan), "edge sphere touches the view");
    }

    // ---------------------------------------------------------------- depth

    private static void depth() {
        // A drone near a station overlap: one cluster; a planet far behind: its own, drawn first.
        double[][] centers = {{0, 0, 100}, {0, 0, 102}, {0, 0, 1e7}};
        double[] radii = {3, 40, 5e6};
        int[] c = CinematicMath.clusters(centers, radii);
        check(c[0] == c[1], "overlapping objects share a cluster");
        check(c[2] == 0 && c[0] == 1, "clusters numbered far to near");
        near(CinematicMath.shellScale(100), CinematicMath.SHELL / 100, 1e-12, "shell scale");
        // Uniform scaling about the camera keeps every direction and angular size.
        double s = CinematicMath.shellScale(1e7);
        double before = Math.atan2(5e6, 1e7), after = Math.atan2(5e6 * s, 1e7 * s);
        near(after, before, 1e-12, "angular size kept by the shell scale");
        // Placement: the model's bounds center lands on rel × scale.
        double[] rot = CinematicMath.rotation(40, 0, 0);
        float[] m = CinematicMath.placement(new double[] {10, 20, 30}, rot, .5, new float[] {8, 4, 2}, .1);
        double x = m[0] * 8 + m[1] * 4 + m[2] * 2 + m[3], y = m[4] * 8 + m[5] * 4 + m[6] * 2 + m[7], z = m[8] * 8 + m[9] * 4 + m[10] * 2 + m[11];
        vec(new double[] {x, y, z}, new double[] {1, 2, 3}, 1e-5, "placement maps the center");
        near(Math.sqrt(m[0] * m[0] + m[4] * m[4] + m[8] * m[8]), .05, 1e-6, "placement scale");
        // Near-world hysteresis.
        var none = (CinematicMath.Representation) null;
        check(CinematicMath.representation(50, 10, 96, none) == CinematicMath.Representation.WORLD, "near: world stage");
        check(CinematicMath.representation(80, 10, 96, none) == CinematicMath.Representation.SYNTHETIC, "past 90%: sky stage");
        check(CinematicMath.representation(80, 10, 96, CinematicMath.Representation.WORLD) == CinematicMath.Representation.WORLD,
            "hysteresis keeps the world stage");
        check(CinematicMath.representation(10, 1, 0, none) == CinematicMath.Representation.SYNTHETIC, "range 0: never the world stage");
    }

    // ---------------------------------------------------------------- budget

    private static void budget() {
        var low = CinematicMath.caps("LOW");
        var balanced = CinematicMath.caps("BALANCED");
        var high = CinematicMath.caps("HIGH");
        var ultra = CinematicMath.caps("ULTRA");
        check(low.scenes() < balanced.scenes() && balanced.scenes() < high.scenes() && high.scenes() < ultra.scenes(), "scenes scale by profile");
        check(low.objects() <= balanced.objects() && balanced.objects() <= high.objects() && high.objects() <= ultra.objects(), "objects scale");
        check(ultra.objects() <= CinematicScene.MAX_OBJECTS, "objects within the scene limit");
        // View-aware selection: off-screen candidates never take the place of visible ones.
        List<Integer> ordered = List.of(0, 1, 2, 3, 4, 5);
        List<Integer> kept = CinematicMath.visibleFirst(ordered, i -> i % 2 == 1, 3);
        check(kept.equals(List.of(1, 3, 5)), "visible first: " + kept);
        List<Integer> mixed = CinematicMath.visibleFirst(ordered, i -> i == 4, 3);
        check(mixed.equals(List.of(4, 0, 1)), "visible, then by importance: " + mixed);
        check(CinematicMath.visibleFirst(ordered, i -> false, 10) == ordered, "under the cap: the same list (no copy)");
        // The model admission still sees at most its candidate cap.
        int cap = ModelMath.caps("LOW").instances() * 2 + 4;
        List<Integer> many = new ArrayList<>();
        for (int i = 0; i < 100; i++) many.add(i);
        check(CinematicMath.visibleFirst(many, i -> i > 90, cap).size() == cap, "cap kept");
    }

    // ---------------------------------------------------------------- continuity

    private static void continuity() {
        // An object placed from a sky object's direction and angular size looks the same from the origin.
        double az = 120, el = 25, angular = 8, distance = 5000;
        CinematicObject o = CinematicObject.empty("moon").fromSky(az, el, angular, distance).build();
        double[] p = {o.x(), o.y(), o.z()};
        double[] dir = SkyObjectsMath.direction(az, el);
        near(CinematicMath.length(p), distance, 1e-6, "distance");
        vec(new double[] {p[0] / distance, p[1] / distance, p[2] / distance}, dir, 1e-9, "same direction as the sky object");
        near(Math.toDegrees(2 * Math.asin(o.size() / 2 / distance)), angular, 1e-9, "same angular size as the sky object");
        // Approaching: twice as close, about twice as large on screen.
        double p11 = 1 / Math.tan(Math.toRadians(35));
        double far = CinematicMath.pixels(o.size() / 2, distance, p11, 1080), close = CinematicMath.pixels(o.size() / 2, distance / 2, p11, 1080);
        check(close > far * 1.95 && close < far * 2.05, "approach grows the object");
    }

    // ---------------------------------------------------------------- celestial refinements

    private static void celestial() {
        var plain = dev.calamidade_awakening.api.v1.Celestial.Solid.sphere().build();
        check(!plain.hasPole(), "no pole by default");
        double[] right = {1, 0, 0}, up = {0, 1, 0}, body = {0, 0, -1};
        float[] legacy = dev.calamidade_awakening.api.CelestialSolidMath.orientation(plain, 3);
        float[] same = dev.calamidade_awakening.api.CelestialSolidMath.orientation(plain, 3, null, right, up, body);
        check(java.util.Arrays.equals(legacy, same), "without pole or axes the viewer-relative orientation is unchanged");
        var poled = dev.calamidade_awakening.api.v1.Celestial.Solid.sphere().pole(0, 90).build();
        check(poled.hasPole() && poled.poleElevation() == 90, "pole accessors");
        // A pole at the zenith: the body's axis (row 1) is the billboard's up when seen from the horizon.
        float[] m = dev.calamidade_awakening.api.CelestialSolidMath.orientation(poled, 0, null, right, up, body);
        near(m[3], 0, 1e-6, "pole x in the billboard");
        near(m[4], 1, 1e-6, "pole along up");
        near(m[5], 0, 1e-6, "pole z in the billboard");
        // Seen from another direction the world axis stays put: rows stay orthonormal.
        float[] n = dev.calamidade_awakening.api.CelestialSolidMath.orientation(poled, 2, null, new double[] {0, 0, 1}, new double[] {0, 1, 0},
            new double[] {-1, 0, 0});
        for (int i = 0; i < 3; i++) near(n[i * 3] * n[i * 3] + n[i * 3 + 1] * n[i * 3 + 1] + n[i * 3 + 2] * n[i * 3 + 2], 1, 1e-5, "unit row " + i);
        near(n[4], 1, 1e-6, "the world pole is still up");
        // A cinematic object's axes drive the body (its up tipped 90 degrees toward the viewer's right).
        double[] axes = CinematicMath.axis(2, -90);
        float[] o = dev.calamidade_awakening.api.CelestialSolidMath.orientation(plain, 0, axes, right, up, body);
        check(Math.abs(o[3]) > .99f, "object axes turn the body (" + o[3] + ")");
        // Profile states may now run on a looping timeline.
        var state = dev.calamidade_awakening.api.v1.SkyProfile.State.builder().timeline(Timeline.empty(200), 200).build();
        check(state.timeline() != null && state.period() == 200, "state timeline");
        check(dev.calamidade_awakening.api.v1.SkyProfile.State.builder().build().timeline() == null, "constant state by default");
        fails(() -> dev.calamidade_awakening.api.v1.SkyProfile.State.builder().timeline(Timeline.empty(20), 5), "period range");
    }

    // ---------------------------------------------------------------- api

    private static void api() {
        CinematicScene scene = CinematicScene.builder()
            .object(CinematicObject.empty("hub").position(0, 0, -100).spin(10).build())
            .object(CinematicObject.empty("arm").parent("hub").position(0, 0, -5).build())
            .object(CinematicObject.empty("pod").parent("arm", "tip").orbit(3, 20, 0, 10).build())
            .light("hub")
            .camera(CinematicCamera.builder()
                .shot(CinematicCamera.Shot.orbit("hub", 40, 15, 12).ticks(0, 60).build())
                .shot(CinematicCamera.Shot.follow("pod", 0, 1, 6).ticks(60, 120).blend(20).build())
                .build())
            .window(CinematicWindow.portal("hub", 30).feather(.2f).build())
            .mode(CinematicScene.Mode.DETACHED)
            .blocksPerUnit(.25)
            .build();
        check(scene.objects().size() == 3 && scene.indexOf("arm") == 1 && scene.indexOf("nope") == -1, "objects and ids");
        check(scene.camera().shots().size() == 2 && scene.camera().shots().get(1).blend() == 20, "camera shots");
        check(scene.window().shape() == CinematicWindow.Shape.PORTAL && scene.window().object().equals("hub"), "portal window");
        check(scene.objects().get(2).socket().equals("tip"), "socket parent");
        scene.validate(Timeline.empty(120), 120);
        fails(() -> CinematicScene.builder().object(CinematicObject.empty("a").parent("b").build()).build(), "unknown parent");
        fails(() -> CinematicScene.builder().object(CinematicObject.empty("a").build()).object(CinematicObject.empty("a").build()), "duplicate id");
        fails(() -> CinematicScene.builder().build(), "empty scene");
        fails(() -> CinematicScene.builder().object(CinematicObject.empty("a").build()).light("b").build(), "unknown light");
        fails(() -> CinematicScene.builder().object(CinematicObject.empty("a").build())
            .camera(CinematicCamera.builder().shot(CinematicCamera.Shot.orbit("zz", 1, 0, 1).build()).build()).build(), "unknown camera object");
        fails(() -> CinematicScene.builder().object(CinematicObject.empty("a").build()).window(CinematicWindow.portal("q", 1).build()).build(),
            "unknown window object");
        fails(() -> CinematicPath.linear().key(10, 0, 0, 0).key(5, 0, 0, 0).build(), "path keys must increase");
        fails(() -> CinematicScene.builder().blocksPerUnit(0), "scale must be positive");
        fails(() -> CinematicObject.empty("a").spin(10000), "spin range");
        CinematicScene.Builder many = CinematicScene.builder();
        for (int i = 0; i < CinematicScene.MAX_OBJECTS; i++) many.object(CinematicObject.empty("o" + i).build());
        fails(() -> many.object(CinematicObject.empty("extra").build()), "object limit");
        // Tracks are checked against the host timeline.
        CinematicScene tracked = CinematicScene.builder()
            .object(CinematicObject.empty("a").track(CinematicObject.Param.SIZE, "grow").build())
            .window(CinematicWindow.full().opennessTrack("open").build()).build();
        fails(() -> tracked.validate(Timeline.empty(40), 40), "unknown track");
        // Points.
        Point center = Point.cinematic("station"), socket = Point.cinematic("station", "dock");
        check(center.source() == Point.Source.CINEMATIC && !center.source().entity(), "cinematic point source");
        check("station".equals(center.cinematicObject()) && center.cinematicSocket() == null, "object point");
        check("station".equals(socket.cinematicObject()) && "dock".equals(socket.cinematicSocket()), "socket point");
        check(Point.Source.CINEMATIC.ordinal() == Point.Source.values().length - 1, "appended at the end of Point.Source");
    }

    // ---------------------------------------------------------------- wiring

    private static String read(String path) {
        try {
            return Files.readString(Path.of(path));
        } catch (java.io.IOException e) {
            throw new AssertionError("Cannot read " + path, e);
        }
    }

    private static void wiring() {
        String shaders = "src/main/resources/assets/calamidade_awakening/shaders/";
        check(read(shaders + "include/sky_objects.glsl").contains("float caWindowMask()"), "window mask in sky_objects.glsl");
        for (String s : new String[] {"sky_model", "sky_sprite"}) {
            check(read(shaders + "core/" + s + ".fsh").contains("caWindowMask()"), s + " masks windows");
            check(read(shaders + "core/" + s + ".json").contains("\"CaWindow\""), s + " declares CaWindow");
        }
        check(read(shaders + "core/sky_model.vsh").contains("CaModelDepth.w < 0.5"), "near-world depth mode");
        check(read(shaders + "core/cinematic_window.fsh").contains("gl_FragDepth = 1.0"), "window depth reset");
        String hooks = read("src/main/java/dev/calamidade_awakening/client/ClientHooks.java");
        check(hooks.contains("\"cinematic_window\""), "window shader registered");
        check(hooks.contains("Stage.AFTER_BLOCK_ENTITIES") && hooks.contains("Stage.AFTER_TRIPWIRE_BLOCKS"), "near-world and window stages");
        check(hooks.contains("isDeadOrDying()) FILMS.cancel()"), "death restores the camera");
        String frame = read("src/main/java/dev/calamidade_awakening/client/CinematicFrame.java");
        int scan = frame.indexOf("List<StageScene.Cine> list = scene.cinematics(");
        int early = frame.indexOf("if (list.isEmpty()) {", scan);
        check(scan > 0 && early > scan && early - scan < 200, "an inactive frame returns right after the scan");
        // A follow shot rides the turned object: PATH facing is resolved before the camera, in the frame and in the film.
        int eval = frame.indexOf("Eval evaluate("), film = frame.indexOf("CameraPose film(");
        check(eval > 0 && frame.indexOf("facePaths(e, models, order);", eval) > 0
            && frame.indexOf("facePaths(e, models, order);", eval) < frame.indexOf("cameraPose(e, e.tick, models, order)", eval),
            "PATH facing before the camera (frame)");
        check(film > 0 && frame.indexOf("facePaths(e, modelsRef, order);", film) > 0
            && frame.indexOf("facePaths(e, modelsRef, order);", film) < frame.indexOf("cameraPose(e, e.tick, modelsRef, order)", film),
            "PATH facing before the camera (film)");
        String sky = read("src/main/java/dev/calamidade_awakening/client/SkyObjectsFrame.java");
        check(sky.contains("if (!cinematic.active() || plannedFrame != frame"), "late stages skipped without a scene");
        check(sky.contains("CinematicMath.visibleFirst("), "view-aware model admission");
        String films = read("src/main/java/dev/calamidade_awakening/client/StageFilms.java");
        check(films.contains("FilmApi.cut(0, Math.max(1, selected.duration)"), "scene camera played through RimuLib");
    }

    // ---------------------------------------------------------------- helpers

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("cinematic: " + what);
        passed++;
    }

    private static void near(double got, double want, double tolerance, String what) {
        check(Math.abs(got - want) <= tolerance, what + ": " + got + " vs " + want);
    }

    private static void vec(double[] got, double[] want, double tolerance, String what) {
        for (int i = 0; i < 3; i++)
            if (Math.abs(got[i] - want[i]) > tolerance)
                throw new AssertionError("cinematic: " + what + ": " + java.util.Arrays.toString(got) + " vs " + java.util.Arrays.toString(want));
        passed++;
    }

    private static void fails(Runnable r, String what) {
        try {
            r.run();
        } catch (RuntimeException expected) {
            passed++;
            return;
        }
        throw new AssertionError("cinematic: expected a failure: " + what);
    }
}
