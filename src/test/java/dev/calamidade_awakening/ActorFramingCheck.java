package dev.calamidade_awakening;

import dev.calamidade_awakening.api.ActorFramingMath;
import dev.calamidade_awakening.api.ActorFramingMath.Body;
import dev.calamidade_awakening.api.v1.ActorFraming;
import dev.calamidade_awakening.api.v1.ActorFraming.Actor;

/**
 * 0.22.0 actor framing: a two-shot keeps both actors in the view at any spread and stays on one side of the line between
 * them, an over-the-shoulder shot stands behind the subject, a hero shot looks up, big subjects push the camera back,
 * pushes and arcs behave, and invalid input is refused. Pure; run by {@code CinematicCheck} (checkBudget).
 */
final class ActorFramingCheck {
    private ActorFramingCheck() {}
    private static int passed;

    static int run() {
        passed = 0;
        twoShot();
        shoulder();
        hero();
        missing();
        motion();
        invalid();
        return passed;
    }

    public static void main(String[] args) {
        System.out.println("actor framing: " + run() + " checks passed");
    }

    private static final double FOV = 60, ASPECT = 16 / 9.0;

    private static Body player(double x, double z, double yaw) { return new Body(x, 64, z, 1.8, yaw); }

    private static void twoShot() {
        for (double spread : new double[] {1.5, 4, 9, 24}) {
            Body a = player(0, 0, 0), b = player(0, spread, 180);
            var f = ActorFramingMath.frame(ActorFraming.twoShot(), a, b, 0, FOV, ASPECT);
            double[] c = f.camera(), p = f.focus();
            // Perpendicular to the line between the actors (the z axis here) and slightly below the eyes.
            near(c[2], p[2], 1e-9, "two-shot on the perpendicular at spread " + spread);
            check(c[1] < 64 + 1.8 * .88, "two-shot below the eyes");
            check(Math.hypot(c[0] - p[0], c[2] - p[2]) >= ActorFramingMath.MIN_TWO_SHOT - 1e-9, "two-shot minimum distance");
            for (Body actor : new Body[] {a, b}) {
                check(inView(c, p, new double[] {actor.x(), actor.y() + 1.2, actor.z()}), "both actors in view at spread " + spread);
                check(inView(c, p, new double[] {actor.x(), actor.y() + 1.75, actor.z()}), "heads in view at spread " + spread);
            }
            // Mirrored side: the same distance on the other side of the line.
            var g = ActorFramingMath.frame(ActorFraming.twoShot().side(-1), a, b, 0, FOV, ASPECT);
            near(g.camera()[0] - p[0], -(c[0] - p[0]), 1e-9, "side -1 mirrors the two-shot");
        }
        // Facing south (b ahead on +z), the default side is the caster's right hand: west (-x).
        var f = ActorFramingMath.frame(ActorFraming.twoShot(), player(0, 0, 0), player(0, 6, 180), 0, FOV, ASPECT);
        check(f.camera()[0] < 0, "default side is the subject's right");
        // Wider lens: closer camera.
        var wide = ActorFramingMath.frame(ActorFraming.twoShot(), player(0, 0, 0), player(0, 12, 180), 0, 90, ASPECT);
        var tight = ActorFramingMath.frame(ActorFraming.twoShot(), player(0, 0, 0), player(0, 12, 180), 0, 40, ASPECT);
        check(dist(wide.camera(), wide.focus()) < dist(tight.camera(), tight.focus()), "wider lens frames from closer");
    }

    private static void shoulder() {
        Body a = player(0, 0, 0), b = player(0, 7, 180);
        var f = ActorFramingMath.frame(ActorFraming.overShoulder(Actor.CASTER), a, b, 0, FOV, ASPECT);
        check(f.camera()[2] < 0, "over the shoulder stands behind the subject");
        check(f.camera()[0] < 0, "over the right shoulder (west when facing south)");
        near(f.focus()[1], 64 + 1.8 * .8, 1e-9, "looks at the other actor's face");
        near(f.focus()[2], 7, 1e-9, "focus on the other actor");
        var left = ActorFramingMath.frame(ActorFraming.overShoulder(Actor.CASTER).side(-1), a, b, 0, FOV, ASPECT);
        check(left.camera()[0] > 0, "over the left shoulder with side -1");
    }

    private static void hero() {
        Body a = player(0, 0, 0), b = player(0, 7, 180);
        var f = ActorFramingMath.frame(ActorFraming.hero(Actor.CASTER), a, b, 0, FOV, ASPECT);
        check(f.camera()[2] > 0, "hero shot in front of the subject");
        check(f.camera()[1] < f.focus()[1], "hero shot looks up");
        Body boss = new Body(0, 64, 0, 18, 0);
        var big = ActorFramingMath.frame(ActorFraming.hero(Actor.CASTER), boss, b, 0, FOV, ASPECT);
        near(dist(big.camera(), new double[] {0, big.camera()[1], 0}),
            10 * dist(f.camera(), new double[] {0, f.camera()[1], 0}), 1e-6, "a 10x taller subject is framed 10x farther");
        var reveal = ActorFramingMath.frame(ActorFraming.reveal(Actor.CASTER), a, b, 0, FOV, ASPECT);
        check(dist(reveal.camera(), reveal.focus()) > dist(f.camera(), f.focus()), "a reveal is wider than a hero shot");
        var close = ActorFramingMath.frame(ActorFraming.closeUp(Actor.CASTER), a, b, 0, FOV, ASPECT);
        check(dist(close.camera(), close.focus()) < 1.5, "a close-up is tight");
        near(close.focus()[1], 64 + 1.8 * .88, 1e-9, "a close-up looks at the eyes");
    }

    private static void missing() {
        // No other actor: the subject's yaw (90 = west) replaces the line between them.
        Body a = player(0, 0, 90);
        var f = ActorFramingMath.frame(ActorFraming.overShoulder(Actor.CASTER), a, null, 0, FOV, ASPECT);
        check(f.camera()[0] > 0 && f.focus()[0] < 0, "without another actor the shot follows the subject's facing");
        var g = ActorFramingMath.frame(ActorFraming.twoShot(), a, null, 0, FOV, ASPECT);
        check(Double.isFinite(g.camera()[0]) && dist(g.camera(), g.focus()) >= ActorFramingMath.MIN_TWO_SHOT - 1e-9,
            "a two-shot without another actor still frames");
        // The same entity as both actors (zero spread) falls back to the facing too.
        var h = ActorFramingMath.frame(ActorFraming.hero(Actor.CASTER), a, a, 0, FOV, ASPECT);
        check(h.camera()[0] < 0, "zero spread uses the facing");
    }

    private static void motion() {
        Body a = player(0, 0, 0), b = player(0, 7, 180);
        var framing = ActorFraming.hero(Actor.CASTER).push(.5);
        var start = ActorFramingMath.frame(framing, a, b, 0, FOV, ASPECT);
        var end = ActorFramingMath.frame(framing, a, b, 1, FOV, ASPECT);
        near(dist(end.camera(), end.focus()), .5 * dist(start.camera(), start.focus()), 1e-9, "push halves the distance");
        var past = ActorFramingMath.frame(framing, a, b, 3, FOV, ASPECT);
        vec(past.camera(), end.camera(), 1e-12, "progress is clamped");
        var arc = ActorFraming.twoShot().arc(90);
        var s = ActorFramingMath.frame(arc, a, b, 0, FOV, ASPECT);
        var e = ActorFramingMath.frame(arc, a, b, 1, FOV, ASPECT);
        near(dist(s.camera(), s.focus()), dist(e.camera(), e.focus()), 1e-9, "an arc keeps the distance");
        double before = Math.atan2(s.camera()[2] - s.focus()[2], s.camera()[0] - s.focus()[0]);
        double after = Math.atan2(e.camera()[2] - e.focus()[2], e.camera()[0] - e.focus()[0]);
        near(Math.abs(Math.IEEEremainder(after - before, 2 * Math.PI)), Math.PI / 2, 1e-9, "an arc turns by its degrees");
        var lifted = ActorFramingMath.frame(ActorFraming.hero(Actor.CASTER).lift(2), a, b, 0, FOV, ASPECT);
        var base = ActorFramingMath.frame(ActorFraming.hero(Actor.CASTER), a, b, 0, FOV, ASPECT);
        near(lifted.camera()[1] - base.camera()[1], 2, 1e-9, "lift raises the camera");
    }

    private static void invalid() {
        fails(() -> ActorFraming.twoShot().side(0), "side 0");
        fails(() -> ActorFraming.twoShot().push(0), "push 0");
        fails(() -> ActorFraming.twoShot().push(Double.NaN), "push NaN");
        fails(() -> ActorFraming.twoShot().arc(270), "arc beyond 180");
        fails(() -> ActorFraming.twoShot().lift(40), "lift beyond 16");
        fails(() -> ActorFraming.hero(null), "no subject");
        fails(() -> new Body(0, 0, 0, 0, 0), "zero height");
        check(Actor.CASTER.other() == Actor.ANCHOR && Actor.ANCHOR.other() == Actor.CASTER, "other actor");
    }

    /** True when {@code point} is inside a FOV x ASPECT frustum from {@code camera} toward {@code focus}. */
    private static boolean inView(double[] camera, double[] focus, double[] point) {
        double[] f = norm(sub(focus, camera)), up = {0, 1, 0};
        double[] r = norm(cross(f, up)), u = cross(r, f), d = sub(point, camera);
        double z = dot(d, f);
        if (z <= 0) return false;
        double tanV = Math.tan(Math.toRadians(FOV / 2)), tanH = tanV * ASPECT;
        return Math.abs(dot(d, r)) / z <= tanH && Math.abs(dot(d, u)) / z <= tanV;
    }

    private static double[] sub(double[] a, double[] b) { return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
    private static double[] norm(double[] a) { double l = Math.sqrt(dot(a, a)); return new double[] {a[0] / l, a[1] / l, a[2] / l}; }
    private static double dist(double[] a, double[] b) { return Math.sqrt(dot(sub(a, b), sub(a, b))); }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("actors: " + what);
        passed++;
    }

    private static void near(double got, double want, double tolerance, String what) {
        check(Math.abs(got - want) <= tolerance, what + ": " + got + " vs " + want);
    }

    private static void vec(double[] got, double[] want, double tolerance, String what) {
        for (int i = 0; i < 3; i++) near(got[i], want[i], tolerance, what);
    }

    private static void fails(Runnable r, String what) {
        try {
            r.run();
        } catch (RuntimeException expected) {
            passed++;
            return;
        }
        throw new AssertionError("actors: should fail: " + what);
    }
}
