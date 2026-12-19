package dev.calamidade_awakening.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Single client render-thread lease. Never move the entity or write player options. */
public final class NativeShot {
    /** Implemented by the client Camera mixin. Absence selects the film adapter. */
    public interface View {
        void calamidade$pose(Vec3 position, float yaw, float pitch, float roll);
    }

    private static NativeShot current;
    private static long frames;
    private final long order;
    private final Object level;
    private final Object player;
    private final int start;
    private final int duration;
    private CameraBackend.CameraPose cached;
    private float cachedPartial;

    static void beginFrame() {
        if (current != null) current.cached = null;
    }

    private NativeShot(Minecraft mc, long order, int duration) {
        this.order = order;
        this.level = mc.level;
        this.player = mc.player;
        this.start = mc.player.tickCount;
        this.duration = duration;
    }

    /**
     * Native player for this scene: when {@code -Dcalamidade.nativeCamera} says so, else (0.22.0) by default for scenes
     * with actor shots, which frame the real player in third person and need no film card.
     */
    static boolean start(Minecraft mc, long order, int duration, boolean actors) {
        String choice = System.getProperty("calamidade.nativeCamera");
        boolean wanted = choice == null ? actors : Boolean.parseBoolean(choice);
        if (!wanted || !(mc.gameRenderer.getMainCamera() instanceof View)) return false;
        current = new NativeShot(mc, order, duration);
        return true;
    }

    static boolean active() { return current != null; }
    static long frames() { return frames; }
    static void stop() { current = null; }

    static void tick(Minecraft mc) {
        if (current != null && (!current.valid(mc) || mc.player.tickCount - current.start >= current.duration)) stop();
    }

    private boolean valid(Minecraft mc) {
        return mc.level == level && mc.player == player && mc.getCameraEntity() == player && !mc.player.isDeadOrDying();
    }

    private float blend(Minecraft mc, float partial) {
        float age = mc.player.tickCount - start + partial;
        float t = Math.clamp(Math.min(age, duration - age) / Math.min(4f, duration * .25f), 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    private CameraBackend.CameraPose sample(Minecraft mc, float partial) {
        if (!valid(mc)) return null;
        if (cached != null && cachedPartial == partial) return cached;
        var pose = ClientHooks.cinematicPose(order, mc.player.getEyePosition(partial), partial);
        if (pose == null || !Float.isFinite(pose.fov()) || !Float.isFinite(pose.roll())) return null;
        double distance = pose.look().distanceToSqr(pose.position());
        if (!Double.isFinite(distance) || distance <= 1e-10) return null;
        cachedPartial = partial;
        cached = pose;
        return pose;
    }

    /** Camera.setup has finished vanilla first/third-person placement for this frame. */
    public static void apply(View view, float partial) {
        var shot = current;
        if (shot == null) return;
        Minecraft mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.getMainCamera();
        if (view != camera) return;
        var pose = shot.sample(mc, partial);
        if (pose == null) return;
        Vec3 d = pose.look().subtract(pose.position());
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) Math.toDegrees(Math.atan2(-d.y, Math.hypot(d.x, d.z)));
        float t = shot.blend(mc, partial);
        float delta = (float) Math.IEEEremainder(yaw - camera.getYRot(), 360);
        view.calamidade$pose(camera.getPosition().lerp(pose.position(), t), camera.getYRot() + t * delta,
            camera.getXRot() + t * (pitch - camera.getXRot()), pose.roll() * t);
        frames++;
    }

    static void fov(ViewportEvent.ComputeFov event) {
        var shot = current;
        if (shot == null || !event.usedConfiguredFov() || ActionDirectorDriver.owning()) return;
        Minecraft mc = Minecraft.getInstance();
        if (event.getCamera() != mc.gameRenderer.getMainCamera()) return;
        float partial = (float) event.getPartialTick();
        var pose = shot.sample(mc, partial);
        if (pose != null) event.setFOV(event.getFOV() + shot.blend(mc, partial)
            * (Math.clamp(pose.fov(), 1f, 179f) - event.getFOV()));
    }
}
