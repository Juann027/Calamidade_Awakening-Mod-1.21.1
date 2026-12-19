package dev.calamidade_awakening.client;

import dev.calamidade_awakening.CalamidadeAwakening;
import dev.calamidade_awakening.api.ActionDirectorState;
import dev.calamidade_awakening.api.v1.client.ActionDirector;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * 0.22.0: plays {@link ActionDirector} claims. Third person while a claim drives the camera (the player's perspective
 * comes back on release), the pose after vanilla placement (Camera.setup mixin), shake in the camera angles, the field
 * of view, and the letterbox bars. Render thread only.
 */
@EventBusSubscriber(modid = CalamidadeAwakening.ID, value = Dist.CLIENT)
public final class ActionDirectorDriver {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final ActionDirectorState STATE = ActionDirectorState.SHARED;
    private static CameraType saved;
    private static boolean owning;
    private static ActionDirector.Frame cached;
    private static float cachedPartial = Float.NaN;
    private static long cachedFrame = -1, frame;

    private ActionDirectorDriver() {}

    /** True while a claim drives the camera (films and native shots stand aside). */
    public static boolean owning() { return owning; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean wanted = STATE.winner() != null && mc.player != null && mc.level != null;
        if (wanted) {
            if (!owning) {
                saved = mc.options.getCameraType();
                owning = true;
                ClientHooks.cancelFilms();
            }
            // F5 during the scene does not move the camera; the saved perspective comes back at the end.
            if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        } else if (owning) {
            restore(mc);
        }
        STATE.tick(owning);
    }

    private static void restore(Minecraft mc) {
        owning = false;
        cached = null;
        if (saved != null) mc.options.setCameraType(saved);
        saved = null;
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        STATE.clear();
        if (owning) restore(Minecraft.getInstance());
    }

    private static ActionDirector.Frame sample(float partial) {
        if (cachedFrame == frame && cachedPartial == partial) return cached;
        var claim = STATE.winner();
        ActionDirector.Frame f = null;
        if (claim != null && claim.source() instanceof ActionDirector.Source source) {
            try {
                f = source.sample(partial);
            } catch (RuntimeException failure) {
                LOGGER.error("Camera source of {} failed; claim released", claim.owner(), failure);
                claim.release();
            }
        }
        cached = f;
        cachedPartial = partial;
        cachedFrame = frame;
        return f;
    }

    /** Called when Camera.setup returns; true when a claim placed the camera (native shots then stand aside). */
    public static boolean apply(NativeShot.View view, float partial) {
        if (!owning) return false;
        Minecraft mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.getMainCamera();
        if (view != camera || mc.level == null) return owning;
        frame++;
        var f = sample(partial);
        if (f == null) return true;
        Vec3 focus = new Vec3(f.focusX(), f.focusY(), f.focusZ());
        Vec3 desired = new Vec3(f.cameraX(), f.cameraY(), f.cameraZ());
        // Never through walls: stop a quarter block before the first block between the focus and the camera.
        var hit = mc.level.clip(new ClipContext(focus, desired, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
            CollisionContext.empty()));
        if (hit.getType() != HitResult.Type.MISS) {
            Vec3 back = focus.subtract(hit.getLocation());
            desired = back.lengthSqr() < 1e-8 ? hit.getLocation() : hit.getLocation().add(back.normalize().scale(.25));
        }
        Vec3 d = focus.subtract(desired);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) Math.toDegrees(Math.atan2(-d.y, Math.hypot(d.x, d.z)));
        view.calamidade$pose(desired, yaw, pitch, (float) f.roll());
        return true;
    }

    @SubscribeEvent
    public static void angles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || STATE.trauma() <= 1e-3 || event.getCamera() != mc.gameRenderer.getMainCamera()) return;
        if (!owning && event.getCamera().getEntity() != mc.player) return;
        double time = mc.level.getGameTime() + event.getPartialTick();
        double[] s = STATE.shakeAngles(time, mc.options.screenEffectScale().get());
        event.setYaw(event.getYaw() + (float) s[0]);
        event.setPitch(event.getPitch() + (float) s[1]);
        event.setRoll(event.getRoll() + (float) s[2]);
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov event) {
        Minecraft mc = Minecraft.getInstance();
        if (!event.usedConfiguredFov() || event.getCamera() != mc.gameRenderer.getMainCamera()) return;
        double mul = STATE.zoom();
        if (owning) {
            var f = sample((float) event.getPartialTick());
            if (f != null) mul *= f.fov();
        }
        if (mul != 1) event.setFOV(Math.clamp(event.getFOV() * mul, 1, 179));
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.options.hideGui) return;
        double amount = STATE.bars(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (amount <= 1e-3) return;
        var g = event.getGuiGraphics();
        int bar = (int) Math.round(g.guiHeight() * .11 * amount);
        g.fill(0, 0, g.guiWidth(), bar, 0xff000000);
        g.fill(0, g.guiHeight() - bar, g.guiWidth(), g.guiHeight(), 0xff000000);
    }
}
