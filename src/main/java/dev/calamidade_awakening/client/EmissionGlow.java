package dev.calamidade_awakening.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/**
 * Shared selective bloom of emissive trails (0.16.1). Only trails whose {@code Emission} asks for bloom draw a second
 * time, into one engine-owned glow buffer: an RGBA16F texture the size of the frame, with the frame's own depth
 * attached read-only (the glow is occluded exactly like the trail). After the trails of the frame, the buffer's
 * mip levels are filled by a short 13-tap downsample chain ({@code emission_bloom_down}, one pass per level, each a
 * quarter of the one before) and a single full-screen composite ({@code emission_bloom}) adds the blurred glow to the
 * scene with a cubic B-spline reconstruction. One buffer, one chain and one composite per frame, whatever the number
 * of glowing trails; nothing is allocated before the first glowing trail and the buffer is released after
 * {@value #IDLE_FRAMES} frames without one, on a resource reload and at logout.
 *
 * <p>Every texture bind goes through {@code GlStateManager} so Minecraft's texture binding cache stays exact (a raw
 * {@code glBindTexture} would make a later {@code ShaderInstance.apply} skip its bind and sample another texture).
 *
 * <p>Limits: the glow is the trails' emission only (beams use their analytic halo, lights illuminate surfaces), the
 * blur is a mip pyramid (dual-filter downsample, B-spline upsample in one composite), and the final image is still the game's 8-bit frame: the
 * glow is computed in linear light and tone mapped before it is added, so it is genuinely selective but not an HDR
 * pipeline.
 */
final class EmissionGlow {
    static final int IDLE_FRAMES = 600;
    private int fbo, texture, width, height, levels, idle;
    private int previousFbo, viewportX, viewportY, viewportW, viewportH;
    private ShaderInstance composite, down;
    private long bytes;

    void shader(ShaderInstance value) { composite = value; }

    void downShader(ShaderInstance value) { down = value; }

    /** Bytes held by the glow buffer (F7). */
    long bytes() { return bytes; }

    /** True when the composite shader is loaded. */
    boolean ready() { return composite != null && down != null; }

    /** Counts a frame without glowing trails; releases the buffer once idle long enough. */
    void idleFrame() {
        if (fbo != 0 && ++idle > IDLE_FRAMES) release();
    }

    /**
     * Binds the glow buffer for drawing, cleared, with the currently bound framebuffer's depth attached. Returns false
     * (nothing bound) when that framebuffer has no depth attachment the glow can share.
     */
    boolean begin(int frameWidth, int frameHeight) {
        idle = 0;
        previousFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        if (previousFbo == 0) return false;
        int type = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
            GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
        int depth = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
            GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
        if (depth == 0 || (type != GL11.GL_TEXTURE && type != GL30.GL_RENDERBUFFER)) return false;
        int[] vp = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
        viewportX = vp[0]; viewportY = vp[1]; viewportW = vp[2]; viewportH = vp[3];
        ensure(frameWidth, frameHeight);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        if (type == GL11.GL_TEXTURE) GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, depth, 0);
        else GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, depth);
        if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            return false;
        }
        GL11.glViewport(0, 0, width, height);
        float[] clear = new float[4];
        GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clear);
        GL11.glClearColor(0, 0, 0, 0);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        GL11.glClearColor(clear[0], clear[1], clear[2], clear[3]);
        return true;
    }

    /**
     * Ends drawing into the glow buffer, rebinds the frame, generates the mip chain and adds the blurred glow with
     * {@code strength} over {@code mipLevels} (2..6) levels. Restores the GL state it touches.
     */
    void finish(float strength, int mipLevels) {
        // The shared depth is detached so the frame's depth texture is never left referenced by two framebuffers.
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, 0, 0);
        GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, 0);
        if (composite == null || down == null || strength <= 0) {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            GL11.glViewport(viewportX, viewportY, viewportW, viewportH);
            return;
        }
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        ShaderInstance previous = RenderSystem.getShader();
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            // Downsample chain: level L from level L-1, the sampler restricted to L-1 (no feedback loop).
            RenderSystem.disableBlend();
            int top = Math.min(Math.clamp(mipLevels, 2, 6), levels - 1);
            for (int l = 1; l <= top; l++) {
                int sw = Math.max(1, width >> (l - 1)), sh = Math.max(1, height >> (l - 1));
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, l);
                GL11.glViewport(0, 0, Math.max(1, width >> l), Math.max(1, height >> l));
                GlStateManager._bindTexture(texture);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL, l - 1);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, l - 1);
                GlStateManager._bindTexture(bound);
                down.safeGetUniform("CaDown").set(1f / sw, 1f / sh, 0f, 0f);
                fullscreen(down, texture);
            }
            GlStateManager._bindTexture(texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL, 0);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, top);
            GlStateManager._bindTexture(bound);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            GL11.glViewport(viewportX, viewportY, viewportW, viewportH);
            RenderSystem.enableBlend();
            // 0.16.4: screen composition (1 - (1 - scene)(1 - glow)) instead of an add: the glow brightens dark and
            // mid tones fully but can never push an already bright emissive pixel past white, so overlapping glows and
            // bright cores keep their hue instead of washing out (the shader's blend state says the same).
            RenderSystem.blendFuncSeparate(GL11.GL_ONE_MINUS_DST_COLOR, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
            composite.safeGetUniform("CaBloom").set(strength, (float) top, 0f, 0f);
            fullscreen(composite, texture);
        } finally {
            if (GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING) != previousFbo) {
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
                GL11.glViewport(viewportX, viewportY, viewportW, viewportH);
            }
            RenderSystem.setShader(() -> previous);
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            RenderSystem.depthMask(depthMask);
            if (depthTest) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        }
    }

    /**
     * Full-screen quad with {@code source} as Sampler0. {@code drawWithShader} resets Sampler0..11 from RenderSystem's
     * shader textures ({@code setDefaultUniforms}), so the texture goes through {@code setShaderTexture(0)}, restored after.
     */
    private static void fullscreen(ShaderInstance shader, int source) {
        int previous = RenderSystem.getShaderTexture(0);
        RenderSystem.setShaderTexture(0, source);
        try {
            RenderSystem.setShader(() -> shader);
            var b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            b.addVertex(-1, -1, 0); b.addVertex(1, -1, 0); b.addVertex(1, 1, 0); b.addVertex(-1, 1, 0);
            BufferUploader.drawWithShader(b.buildOrThrow());
        } finally {
            RenderSystem.setShaderTexture(0, previous);
        }
    }

    private void ensure(int w, int h) {
        w = Math.max(w, 4); h = Math.max(h, 4);
        if (fbo != 0 && w == width && h == height) return;
        release();
        width = w; height = h;
        levels = 1 + (int) Math.floor(Math.log(Math.max(w, h)) / Math.log(2));
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        texture = GL11.glGenTextures();
        GlStateManager._bindTexture(texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 7);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, w, h, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (java.nio.ByteBuffer) null);
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        GlStateManager._bindTexture(bound);
        levels = Math.min(levels, 8);
        int previous = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        fbo = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previous);
        bytes = (long) w * h * 8 * 4 / 3;
    }

    /** Deletes the buffer (idle, resource reload, logout). */
    void release() {
        if (fbo != 0) GL30.glDeleteFramebuffers(fbo);
        if (texture != 0) GL11.glDeleteTextures(texture);
        fbo = texture = 0;
        width = height = 0;
        bytes = 0;
        idle = 0;
    }
}
