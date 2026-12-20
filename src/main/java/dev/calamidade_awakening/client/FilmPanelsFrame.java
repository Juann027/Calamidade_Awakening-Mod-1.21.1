package dev.calamidade_awakening.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.calamidade_awakening.CalamidadeAwakening;
import dev.calamidade_awakening.api.v1.FilmPanels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Client side of {@link FilmPanels} (0.22.x). The screen collector asks each frame; at a capture tick the finished
 * screen (world, post passes, no hand) is copied at half size into a picture of that instance; in the show window
 * the pictures come back as slanted panels across the screen over a black ground, slide in one after another, hold
 * and break into shards (or fade, with motion effects off). Drawn after the interface and before title cards. Up to
 * two instances keep pictures; an instance not seen for 40 frames frees its pictures.
 */
@EventBusSubscriber(modid = CalamidadeAwakening.ID, value = Dist.CLIENT)
public final class FilmPanelsFrame {
    private static final int GL_READ_FRAMEBUFFER = 0x8CA8, GL_DRAW_FRAMEBUFFER = 0x8CA9, GL_COLOR_BUFFER_BIT = 0x4000,
        GL_LINEAR = 0x2601, MAX_INSTANCES = 2, FORGET_FRAMES = 40, SHARDS_X = 4, SHARDS_Y = 6;

    private record Request(long instance, FilmPanels panels, double age, boolean motion) {}

    private static final class Shots {
        final TextureTarget[] pictures;
        final boolean[] taken;
        long seen;

        Shots(int count) {
            pictures = new TextureTarget[count];
            taken = new boolean[count];
        }

        void free() {
            for (TextureTarget t : pictures) if (t != null) t.destroyBuffers();
        }
    }

    private static final List<Request> REQUESTS = new ArrayList<>();
    private static final Map<Long, Shots> SHOTS = new HashMap<>();
    private static long frame;

    private FilmPanelsFrame() {}

    static void begin() {
        REQUESTS.clear();
        frame++;
    }

    /** One instance's panels this frame; {@code instance} is the instance's order, the same across frames. */
    static void request(long instance, FilmPanels panels, double age, boolean motion) {
        if (REQUESTS.size() < 8) REQUESTS.add(new Request(instance, panels, age, motion));
    }

    /** Whether a picture is due this frame (the hand stays out of it). */
    private static boolean captureDue() {
        for (Request r : REQUESTS) {
            Shots s = SHOTS.get(r.instance);
            int[] ticks = r.panels.captures();
            for (int i = 0; i < ticks.length; i++)
                if ((s == null || !s.taken[i]) && r.age >= ticks[i] && r.age < ticks[i] + 20) return true;
        }
        return false;
    }

    /** Whether panels cover the screen this frame. */
    private static boolean showing() {
        for (Request r : REQUESTS) if (r.panels.covers(r.age) && SHOTS.containsKey(r.instance)) return true;
        return false;
    }

    @SubscribeEvent
    public static void hideHand(RenderHandEvent event) {
        if (captureDue() || showing()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void capture(RenderGuiEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        RenderTarget main = mc.getMainRenderTarget();
        boolean copied = false;
        for (Request r : REQUESTS) {
            int[] ticks = r.panels.captures();
            Shots s = SHOTS.get(r.instance);
            for (int i = 0; i < ticks.length; i++) {
                if (r.age < ticks[i] || r.age >= ticks[i] + 20 || (s != null && s.taken[i])) continue;
                if (s == null) {
                    if (SHOTS.size() >= MAX_INSTANCES) break;
                    s = new Shots(ticks.length);
                    SHOTS.put(r.instance, s);
                }
                int w = Math.max(1, main.width / 2), h = Math.max(1, main.height / 2);
                if (s.pictures[i] == null) s.pictures[i] = new TextureTarget(w, h, false, Minecraft.ON_OSX);
                TextureTarget to = s.pictures[i];
                GlStateManager._glBindFramebuffer(GL_READ_FRAMEBUFFER, main.frameBufferId);
                GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, to.frameBufferId);
                GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, to.width, to.height,
                    GL_COLOR_BUFFER_BIT, GL_LINEAR);
                s.taken[i] = true;
                copied = true;
            }
            if (s != null) s.seen = frame;
        }
        if (copied) main.bindWrite(true);
        for (Iterator<Map.Entry<Long, Shots>> it = SHOTS.entrySet().iterator(); it.hasNext(); ) {
            Shots s = it.next().getValue();
            if (frame - s.seen > FORGET_FRAMES) {
                s.free();
                it.remove();
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void draw(RenderGuiEvent.Post event) {
        for (Request r : REQUESTS) {
            if (!r.panels.covers(r.age)) continue;
            Shots s = SHOTS.get(r.instance);
            if (s != null) panels(event.getGuiGraphics(), r, s);
            return;
        }
    }

    private static void panels(GuiGraphics g, Request r, Shots s) {
        FilmPanels p = r.panels;
        List<Integer> shown = new ArrayList<>();
        for (int i = 0; i < s.taken.length; i++) if (s.taken[i]) shown.add(i);
        if (shown.isEmpty()) return;
        float w = g.guiWidth(), h = g.guiHeight();
        float t = (float) (r.age - p.show());
        float breakStart = p.duration() - p.shatter();
        float broken = p.shatter() > 0 ? Math.clamp((t - breakStart) / p.shatter(), 0, 1) : 0;
        float fadeIn = Math.clamp(t / 3, 0, 1);
        float fadeOut = p.shatter() > 0 ? 1 - broken : Math.clamp((p.duration() - t) / 6, 0, 1);
        // Black ground: the gaps between the panels and the space the shards leave.
        g.fill(0, 0, (int) Math.ceil(w), (int) Math.ceil(h), argb(0xff000000, Math.min(fadeIn, fadeOut) * .92f));
        Matrix4f m = g.pose().last().pose();
        int n = shown.size();
        float lean = p.slant() * w, half = p.gap() * w * .5f;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        for (int k = 0; k < n; k++) {
            int index = shown.get(k);
            // Each panel slides in from above or below, three ticks after the one before.
            float in = ease(Math.clamp((t - k * 3) / 5, 0, 1));
            if (in <= 0) continue;
            float dy = (1 - in) * h * (k % 2 == 0 ? -1 : 1);
            float x0 = k * w / n + half, x1 = (k + 1) * w / n - half;
            if (k == 0) x0 -= lean;
            if (k == n - 1) x1 += lean;
            // Corners: top-left, top-right, bottom-right, bottom-left (the top leans right, the bottom left).
            float[] xs = {x0 + lean, x1 + lean, x1 - lean, x0 - lean};
            float[] ys = {dy, dy, h + dy, h + dy};
            float alpha = in * (r.motion ? 1 : fadeOut);
            if (broken <= 0 || !r.motion) {
                frame(m, xs, ys, 4.5f, argb(p.border(), alpha));
                frame(m, xs, ys, 1.5f, argb(p.accent(), alpha));
                picture(m, s.pictures[index], xs, ys, w, h, dy, alpha);
            } else {
                shards(m, s.pictures[index], xs, ys, w, h, dy, broken, index);
            }
        }
        RenderSystem.enableDepthTest();
    }

    /** A quad grown by {@code by} pixels from its centre, filled with {@code color}. */
    private static void frame(Matrix4f m, float[] xs, float[] ys, float by, int color) {
        float cx = (xs[0] + xs[1] + xs[2] + xs[3]) / 4, cy = (ys[0] + ys[2]) / 2;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int i : new int[]{3, 2, 1, 0}) {
            float dx = Math.signum(xs[i] - cx) * by, dy = Math.signum(ys[i] - cy) * by;
            b.addVertex(m, xs[i] + dx, ys[i] + dy, 0).setColor(color);
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    /** The picture inside the quad; each corner shows the picture at its own place on the screen. */
    private static void picture(Matrix4f m, TextureTarget pic, float[] xs, float[] ys, float w, float h, float dy, float alpha) {
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, pic.getColorTextureId());
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int a = Math.round(alpha * 255);
        for (int i : new int[]{3, 2, 1, 0})
            b.addVertex(m, xs[i], ys[i], 0).setUv(xs[i] / w, 1 - (ys[i] - dy) / h).setColor(255, 255, 255, a);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    /** The picture cut into a grid of shards that fly out from the screen's centre, turn, fall and fade. */
    private static void shards(Matrix4f m, TextureTarget pic, float[] xs, float[] ys, float w, float h, float dy,
                               float broken, int panel) {
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, pic.getColorTextureId());
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int a = Math.round((1 - broken) * 255);
        float spread = broken * broken;
        for (int gy = 0; gy < SHARDS_Y; gy++) {
            for (int gx = 0; gx < SHARDS_X; gx++) {
                float[] px = new float[4], py = new float[4];
                float[][] uv = {{gx, gy}, {gx + 1, gy}, {gx + 1, gy + 1}, {gx, gy + 1}};
                float cx = 0, cy = 0;
                for (int c = 0; c < 4; c++) {
                    float u = uv[c][0] / SHARDS_X, v = uv[c][1] / SHARDS_Y;
                    // Bilinear position inside the slanted panel.
                    float top = xs[0] + (xs[1] - xs[0]) * u, bottom = xs[3] + (xs[2] - xs[3]) * u;
                    px[c] = top + (bottom - top) * v;
                    py[c] = ys[0] + (ys[3] - ys[0]) * v;
                    cx += px[c] / 4;
                    cy += py[c] / 4;
                }
                long seed = (panel * 131L + gy * 17L + gx) * 0x9E3779B97F4A7C15L;
                float r1 = ((seed >>> 11) & 0xffff) / 65535f, r2 = ((seed >>> 27) & 0xffff) / 65535f;
                float ox = cx - w / 2, oy = cy - h / 2;
                float len = (float) Math.max(1, Math.sqrt(ox * ox + oy * oy));
                float push = w * (.35f + .5f * r1) * spread;
                float mx = ox / len * push, my = oy / len * push + h * .9f * spread * spread;
                float turn = (r2 - .5f) * 3.2f * broken;
                float cos = (float) Math.cos(turn), sin = (float) Math.sin(turn), shrink = 1 - .35f * broken;
                for (int c = 3; c >= 0; c--) {
                    float lx = (px[c] - cx) * shrink, ly = (py[c] - cy) * shrink;
                    float x = cx + mx + lx * cos - ly * sin, y = cy + my + lx * sin + ly * cos;
                    b.addVertex(m, x, y, 0).setUv(px[c] / w, 1 - (py[c] - dy) / h).setColor(255, 255, 255, a);
                }
            }
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    private static float ease(float t) {
        float u = 1 - Math.clamp(t, 0, 1);
        return 1 - u * u * u;
    }

    private static int argb(int color, float alpha) {
        int a = Math.round(((color >>> 24) & 0xff) * Math.clamp(alpha, 0, 1));
        return (a << 24) | (color & 0xffffff);
    }

    /** Frees every picture (world unload, resource reload). */
    public static void clear() {
        for (Shots s : SHOTS.values()) s.free();
        SHOTS.clear();
        REQUESTS.clear();
    }
}
