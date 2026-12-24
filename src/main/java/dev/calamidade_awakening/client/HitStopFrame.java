package dev.calamidade_awakening.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.calamidade_awakening.CalamidadeAwakening;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Client side of {@link dev.calamidade_awakening.api.v1.HitStop} (0.22.x). At the end of the world pass, while a
 * hold is requested, the world image (colour and depth) is copied into a held target once per step of the requested
 * frame rate and written back over the world on every other frame, so the world reads as stopped and stepping while
 * the hand, the interface and the post passes stay live. One extra target the size of the window, made on first use.
 */
@EventBusSubscriber(modid = CalamidadeAwakening.ID, value = Dist.CLIENT)
public final class HitStopFrame {
    private static final int GL_READ_FRAMEBUFFER = 0x8CA8, GL_DRAW_FRAMEBUFFER = 0x8CA9, GL_COLOR_BUFFER_BIT = 0x4000,
        GL_NEAREST = 0x2600;
    private static TextureTarget held;
    private static long until, nextStep;
    private static float fps = 12, desaturate;
    private static boolean holding;

    private HitStopFrame() {}

    /** Asks for a hold lasting {@code seconds} more; the longest and the slowest request of the frame win. */
    static void request(double seconds, float framesPerSecond, float drain) {
        if (!(seconds > 0)) return;
        long end = System.nanoTime() + (long) (seconds * 1e9);
        if (end > until) until = end;
        fps = holding ? Math.min(fps, framesPerSecond) : framesPerSecond;
        desaturate = Math.max(desaturate, drain);
    }

    /** Colour drained this frame, 0..1, for the screen accumulator. */
    static float desaturation() { return active() ? desaturate : 0; }

    /** Whether a hold is running. */
    public static boolean active() { return System.nanoTime() < until; }

    @SubscribeEvent
    public static void afterLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        if (mc.level == null || now >= until) {
            holding = false;
            desaturate = 0;
            return;
        }
        RenderTarget main = mc.getMainRenderTarget();
        if (held == null || held.width != main.width || held.height != main.height) {
            if (held != null) held.destroyBuffers();
            held = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
            holding = false;
        }
        if (!holding || now >= nextStep) {
            copy(main, held);
            holding = true;
            nextStep = now + (long) (1e9 / Math.max(1, fps));
        } else {
            copy(held, main);
        }
        main.bindWrite(false);
    }

    private static void copy(RenderTarget from, RenderTarget to) {
        GlStateManager._glBindFramebuffer(GL_READ_FRAMEBUFFER, from.frameBufferId);
        GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, to.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, from.width, from.height, 0, 0, to.width, to.height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
        to.copyDepthFrom(from);
    }

    /** Drops the held target (world unload, resource reload). */
    public static void release() {
        if (held != null) held.destroyBuffers();
        held = null;
        holding = false;
        until = 0;
        desaturate = 0;
    }
}
