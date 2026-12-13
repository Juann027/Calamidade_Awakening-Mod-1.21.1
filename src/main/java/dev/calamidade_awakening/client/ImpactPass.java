package dev.calamidade_awakening.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/** Opt-in, isolated screen grades. Snapshot colour into one texture and draw back without sampling the target. */
final class ImpactPass {
    private static ShaderInstance shader;
    private static int copy, width, height, idle;
    private static final int[] viewport = new int[4];
    private static long draws;

    static long draws() { return draws; }
    static void shader(ShaderInstance value) { shader = value; }
    static void idleFrame() { if (copy != 0 && ++idle > 120) release(); }

    static void release() {
        if (copy != 0) GlStateManager._deleteTexture(copy);
        copy = width = height = idle = 0;
    }

    static boolean draw(int data, int count, int quality) {
        if (shader == null) return false;
        var target = Minecraft.getInstance().getMainRenderTarget();
        int w = target.viewWidth, h = target.viewHeight;
        if (w <= 0 || h <= 0 || (long) w * h > 4096L * 2160
                || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != target.frameBufferId
                || GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING) != target.frameBufferId
                || GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)) return false;
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        if (viewport[0] != 0 || viewport[1] != 0 || viewport[2] != w || viewport[3] != h) return false;

        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean mask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int src = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dst = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int sa = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), da = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        var previous = RenderSystem.getShader();
        int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GlStateManager._activeTexture(GL13.GL_TEXTURE1);
        int one = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        int zero = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousData = RenderSystem.getShaderTexture(1);
        try {
            if (copy == 0) copy = GlStateManager._genTexture();
            GlStateManager._bindTexture(copy);
            if (width != w || height != h) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GL11.glCopyTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 0, 0, w, h, 0);
                if (GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) != w
                    || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) != h) return false;
                width = w;
                height = h;
            } else GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableBlend();
            shader.safeGetUniform("CaScreenInfo").set(0f, (float) count, (float) quality, 0f);
            shader.safeGetUniform("OutSize").set((float) w, (float) h);
            RenderSystem.setShaderTexture(1, data);
            EmissionGlow.fullscreen(shader, copy);
            draws++;
            idle = 0;
            return true;
        } finally {
            RenderSystem.setShaderTexture(1, previousData);
            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(one);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(zero);
            GlStateManager._activeTexture(unit);
            RenderSystem.setShader(() -> previous);
            RenderSystem.blendFuncSeparate(src, dst, sa, da);
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            RenderSystem.depthMask(mask);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        }
    }
}
