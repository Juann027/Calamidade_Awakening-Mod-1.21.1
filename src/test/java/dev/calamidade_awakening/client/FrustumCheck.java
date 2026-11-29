package dev.calamidade_awakening.client;

import dev.calamidade_awakening.api.LightBudget;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Random;

public final class FrustumCheck {
    public static void main(String[] args) {
        var projection = new Matrix4f().setPerspective((float) Math.toRadians(90), 1, .1f, 128);
        Frustum view = new Frustum(new Matrix4f(), projection);
        Vec3 camera = new Vec3(400, 65, -300);
        view.prepare(camera.x, camera.y, camera.z);
        for (int sign : new int[]{-1, 1}) {
            check(view, camera.add(sign * 18, 0, -10), false);
            check(view, camera.add(0, sign * 18, -10), false);
            check(view, camera.add(sign * 12, 0, -10), true);
            check(view, camera.add(0, sign * 12, -10), true);
        }
        check(view, camera, true);
        check(view, camera.add(0, 0, 20), false);
        lightCulling();
        System.out.println("checkFrustum: all checks passed");
    }

    private static void check(Frustum view, Vec3 center, boolean expected) {
        if (StageScene.isVisible(view, center, 1) != expected)
            throw new AssertionError("Unexpected visibility at " + center);
    }

    // ------------------------------------------------------------------------------- light culling (0.15.0 stabilization)

    /** The default game camera: 70 degrees vertical field of view, 16:9, vanilla near plane. */
    private static final Matrix4f PROJECTION = new Matrix4f().setPerspective((float) Math.toRadians(70), 16 / 9f, .05f, 512);

    /** Model-view of the camera-relative world for a Minecraft yaw and pitch (degrees). */
    private static Matrix4f modelView(float yaw, float pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        Vector3f look = new Vector3f((float) (-Math.sin(y) * Math.cos(p)), (float) -Math.sin(p), (float) (Math.cos(y) * Math.cos(p)));
        return new Matrix4f().lookAlong(look, new Vector3f(0, 1, 0));
    }

    private static float[] viewProj(float yaw, float pitch) {
        float[] m = new float[16];
        new Matrix4f(PROJECTION).mul(modelView(yaw, pitch)).get(m);
        return m;
    }

    private static boolean sphere(float[] m, double x, double y, double z, double r) {
        return LightBudget.sphereVisible(m, x, y, z, r + LightFrame.CULL_SLACK);
    }

    /** Whether a camera-relative point is strictly inside the view volume (near plane included, far plane ignored). */
    private static boolean inside(float[] m, double x, double y, double z) {
        Vector4f c = new Matrix4f().set(m).transform(new Vector4f((float) x, (float) y, (float) z, 1));
        return c.w > 1e-4f && Math.abs(c.x) <= c.w && Math.abs(c.y) <= c.w && c.z >= -c.w;
    }

    /** Bounding sphere of a downward planar projector: {@code x, y, z} source, {@code depth}, footprint {@code sx × sz}. */
    private static double[] projector(double x, double y, double z, double depth, double sx, double sz) {
        return new double[] {x, y - depth * .5, z, Math.sqrt(depth * depth * .25 + sx * sx * .25 + sz * sz * .25)};
    }

    /** Whether any point of the lit box of that projector is in view (a dense grid over the box). */
    private static boolean boxInView(float[] m, double x, double y, double z, double depth, double sx, double sz) {
        int n = 24;
        for (int i = 0; i <= n; i++) for (int j = 0; j <= n; j++) for (int k = 0; k <= n; k++) {
            if (inside(m, x + (i / (double) n - .5) * sx, y - k / (double) n * depth, z + (j / (double) n - .5) * sz)) return true;
        }
        return false;
    }

    private static void expect(boolean ok, String what) {
        if (!ok) throw new AssertionError("light culling: " + what);
        System.out.println("  ok: " + what);
    }

    private static void lightCulling() {
        // The in-game scenario of testLight: the bench starts the runes 14 blocks along the look of a player with yaw
        // 180 (north, -z) at eye height; the projector source is 6 blocks above, its footprint 11 × 11; then the
        // player turns to yaw 0 (south) with pitch 25. Camera-relative source: (0, 6, -14).
        float[] south = viewProj(0, 25);
        Frustum vanilla = new Frustum(modelView(0, 25), PROJECTION);
        vanilla.prepare(0, 0, 0);
        for (double depth : new double[] {9, 14}) {
            double[] s = projector(0, 6, -14, depth, 11, 11);
            expect(!boxInView(south, 0, 6, -14, depth, 11, 11), "runes projector depth " + depth + " behind the camera lights no visible point");
            expect(!sphere(south, s[0], s[1], s[2], s[3]), "runes projector depth " + depth + " behind the camera is culled by the sphere test");
            boolean cube = vanilla.isVisible(new AABB(s[0] - s[3], s[1] - s[3], s[2] - s[3], s[0] + s[3], s[1] + s[3], s[2] + s[3]));
            // Root cause of the testLight failure: with depth 14 (phase 3) the bounding cube of the sphere reaches in
            // front of the near plane below the camera and each frustum plane is satisfied by some corner of the cube.
            expect(cube == (depth == 14), "vanilla cube test " + (cube ? "keeps" : "culls") + " the depth " + depth + " projector (the old false positive)");
        }
        // Facing it (yaw 180), the same projector is kept.
        double[] runes = projector(0, 6, -14, 14, 11, 11);
        expect(sphere(viewProj(180, 25), runes[0], runes[1], runes[2], runes[3]), "runes projector in front of the camera is kept");
        // Source off screen (6 above the top edge) whose projection reaches visible ground in front.
        float[] level = viewProj(0, 0);
        expect(!inside(level, 0, 8, 4) && boxInView(level, 0, 8, 4, 14, 6, 6), "off-screen source with a visible footprint (scenario)");
        double[] above = projector(0, 8, 4, 14, 6, 6);
        expect(sphere(level, above[0], above[1], above[2], above[3]), "off-screen source with a visible footprint is kept");
        // A large projector mostly behind the camera that still covers the view.
        double[] large = projector(0, 10, -12, 24, 40, 40);
        expect(boxInView(level, 0, 10, -12, 24, 40, 40) && sphere(level, large[0], large[1], large[2], large[3]), "large projector around the camera is kept");
        // A sphere partially crossing the right edge of the screen.
        double edge = 10 * Math.tan(Math.toRadians(35)) * 16 / 9;
        expect(sphere(level, -(edge + 1.5), 0, 10, 2), "sphere crossing the screen edge is kept");
        expect(!sphere(level, -(edge + 6), 0, 10, 2), "sphere wholly beside the screen is culled");
        // Never cull a visible light: random spheres and cameras, and a slow yaw sweep (no popping while any part of
        // the sphere is on screen). The sample points lie inside the sphere, so a visible sample proves it in view.
        Random random = new Random(150);
        int checked = 0, culledOk = 0;
        for (int t = 0; t < 4000; t++) {
            float yaw = random.nextFloat() * 360, pitch = random.nextFloat() * 180 - 90;
            float[] m = viewProj(yaw, pitch);
            double x = random.nextGaussian() * 20, y = random.nextGaussian() * 10, z = random.nextGaussian() * 20, r = .5 + random.nextFloat() * 15;
            boolean seen = false;
            for (int k = 0; k < 300 && !seen; k++) {
                double u = random.nextGaussian(), v = random.nextGaussian(), w = random.nextGaussian(), l = Math.sqrt(u * u + v * v + w * w);
                double rr = r * Math.cbrt(random.nextDouble()) / Math.max(l, 1e-9);
                seen = inside(m, x + u * rr, y + v * rr, z + w * rr);
            }
            boolean kept = sphere(m, x, y, z, r);
            if (seen && !kept) throw new AssertionError("visible sphere culled at yaw " + yaw + " pitch " + pitch + ": " + x + ", " + y + ", " + z + " r " + r);
            checked++;
            if (!kept) culledOk++;
        }
        expect(culledOk > 1000, "random cameras: no visible sphere culled (" + checked + " cases, " + culledOk + " rightly culled)");
        int transitions = 0;
        boolean previous = sphere(viewProj(0, 25), runes[0], runes[1], runes[2], runes[3]);
        for (int step = 1; step <= 720; step++) {
            float yaw = step * .5f;
            float[] m = viewProj(yaw, 25);
            boolean kept = sphere(m, runes[0], runes[1], runes[2], runes[3]);
            if (!kept && boxInView(m, 0, 6, -14, 14, 11, 11)) throw new AssertionError("yaw sweep: visible projector culled at " + yaw);
            if (kept != previous) transitions++;
            previous = kept;
        }
        expect(transitions == 2, "yaw sweep: the runes projector enters and leaves the view once each (" + transitions + " transitions)");
    }
}
