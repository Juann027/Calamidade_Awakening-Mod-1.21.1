package dev.calamidade_awakening.client;

import dev.calamidade_awakening.CalamidadeAwakening;
import dev.calamidade_awakening.api.v1.TitleCard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.ArrayList;
import java.util.List;

/**
 * Client side of {@link TitleCard} (0.22.x): draws the cards that the screen collector asked for this frame, after the
 * interface, with the game's own fonts. Letters arrive one by one and rise into place; veil, rule, subtitle and bars
 * fade with the card. At most two cards a frame, the strongest first. While a card with bars is mostly in, the
 * hand and the game interface (hotbar, bars, crosshair) step aside as in a cut scene; chat, subtitles, the title, the
 * tab list and the debug screen stay.
 */
@EventBusSubscriber(modid = CalamidadeAwakening.ID, value = Dist.CLIENT)
public final class TitleCardFrame {
    private static final ResourceLocation UNIFORM = ResourceLocation.withDefaultNamespace("uniform");
    private record Request(TitleCard card, float weight, float seconds) {}
    private static final List<Request> REQUESTS = new ArrayList<>();

    private TitleCardFrame() {}

    static void begin() { REQUESTS.clear(); }

    static void request(TitleCard card, float weight, float seconds) {
        if (REQUESTS.size() < 16) REQUESTS.add(new Request(card, weight, seconds));
    }

    /** Layers that stay during a letterboxed card: what the player reads or asked for. */
    private static final java.util.Set<ResourceLocation> KEPT = java.util.Set.of(VanillaGuiLayers.CHAT,
        VanillaGuiLayers.SUBTITLE_OVERLAY, VanillaGuiLayers.TITLE, VanillaGuiLayers.TAB_LIST, VanillaGuiLayers.DEBUG_OVERLAY);

    /** Whether a card with bars is at least half in this frame (requests of the frame being drawn). */
    static boolean letterboxed() {
        for (Request r : REQUESTS) if (r.card.bars() > 0 && r.weight > .5f) return true;
        return false;
    }

    @SubscribeEvent
    public static void hideInterface(RenderGuiLayerEvent.Pre event) {
        if (!KEPT.contains(event.getName()) && letterboxed()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void hideHand(RenderHandEvent event) {
        if (letterboxed()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void draw(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (REQUESTS.isEmpty() || mc.level == null) return;
        GuiGraphics g = event.getGuiGraphics();
        REQUESTS.sort((a, b) -> Float.compare(b.weight, a.weight));
        int shown = 0;
        for (Request r : REQUESTS) {
            if (shown++ >= 2) break;
            card(g, mc.font, r);
        }
    }

    private static void card(GuiGraphics g, Font font, Request r) {
        TitleCard c = r.card;
        int w = g.guiWidth(), h = g.guiHeight();
        float a = Math.clamp(r.weight, 0, 1);
        if (c.bars() > 0) {
            int bar = Math.round(h * c.bars() * ease(Math.min(1, r.seconds / .4f)) * a);
            g.fill(0, 0, w, bar, argb(0xff000000, a));
            g.fill(0, h - bar, w, h, argb(0xff000000, a));
        }
        float y = switch (c.place()) {
            case CENTER -> h * .42f;
            case LOWER_THIRD -> h * .70f;
            case TOP -> h * .18f;
        };
        Style style = c.face() == TitleCard.Face.LABEL ? Style.EMPTY.withFont(UNIFORM) : Style.EMPTY.withBold(true);
        String text = Component.translatable(c.text()).getString();
        float scale = c.scale();
        float advance = 0;
        float[] widths = new float[text.length()];
        for (int i = 0; i < text.length(); i++) {
            widths[i] = font.width(FormattedCharSequence.forward(String.valueOf(text.charAt(i)), style));
            advance += widths[i];
        }
        float track = c.tracking() * 8;
        float total = (advance + track * Math.max(0, text.length() - 1)) * scale;
        // A title wider than the screen (a long name at a large scale, a narrow window) shrinks to 90% of its width.
        if (total > w * .9f) {
            float fit = w * .9f / total;
            scale *= fit;
            total *= fit;
        }
        float lineH = font.lineHeight * scale;
        // The lower third stays above the bottom bar, with room for the rule and the subtitle.
        if (c.place() == TitleCard.Place.LOWER_THIRD)
            y = Math.min(y, h * (1 - Math.max(c.bars(), .02f)) - lineH * (c.subtitle() == null ? 1.4f : 2.3f));
        // Veil: a dark band behind the lines, widest at the centre.
        if (c.veil() > 0) {
            int top = Math.round(y - lineH * .45f), bottom = Math.round(y + lineH * (c.subtitle() == null ? 1.35f : 2.1f));
            int col = argb(0xff000000, c.veil() * a);
            g.fillGradient(0, top, w, (top + bottom) / 2, 0, col);
            g.fillGradient(0, (top + bottom) / 2, w, bottom, col, 0);
        }
        float x = (w - total) / 2;
        float per = text.isEmpty() ? 0 : c.reveal() / text.length();
        var pose = g.pose();
        for (int i = 0; i < text.length(); i++) {
            float t = c.reveal() <= 0 ? 1 : Math.clamp((r.seconds - i * per * .6f) / Math.max(.05f, per * 2.5f), 0, 1);
            float la = a * ease(t);
            if (la > .02f) {
                pose.pushPose();
                pose.translate(x, y + (1 - ease(t)) * lineH * .35f, 0);
                pose.scale(scale, scale, 1);
                g.drawString(font, FormattedCharSequence.forward(String.valueOf(text.charAt(i)), style), 0, 0,
                    argb(c.color(), la), true);
                pose.popPose();
            }
            x += (widths[i] + track) * scale;
        }
        float below = y + lineH + 4;
        if (c.rule()) {
            float grow = ease(Math.clamp((r.seconds - c.reveal() * .5f) / .5f, 0, 1));
            int half = Math.round(total * .5f * grow);
            g.fill(w / 2 - half, Math.round(below), w / 2 + half, Math.round(below) + 1, argb(c.accent(), a));
            below += 5;
        }
        if (c.subtitle() != null) {
            String sub = Component.translatable(c.subtitle()).getString();
            float sa = a * ease(Math.clamp((r.seconds - c.reveal()) / .5f, 0, 1));
            if (sa > .02f) {
                Style subStyle = Style.EMPTY.withFont(UNIFORM);
                float subScale = Math.max(1, scale * .4f);
                float sw = font.width(FormattedCharSequence.forward(sub, subStyle)) * subScale;
                pose.pushPose();
                pose.translate((w - sw) / 2, below, 0);
                pose.scale(subScale, subScale, 1);
                g.drawString(font, FormattedCharSequence.forward(sub, subStyle), 0, 0, argb(c.accent(), sa), true);
                pose.popPose();
            }
        }
    }

    private static float ease(float t) {
        float u = 1 - Math.clamp(t, 0, 1);
        return 1 - u * u * u;
    }

    private static int argb(int color, float alpha) {
        int a = Math.round(((color >>> 24) & 0xff) * Math.clamp(alpha, 0, 1));
        return Math.max(a, 0) << 24 | (color & 0xffffff);
    }
}
