package dev.calamidade_awakening.client;

import dev.calamidade_awakening.CalamidadeAwakening;
import dev.calamidade_awakening.bench.FrameLog;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * Client half of {@code /autobenchmark} (0.21.x): stamps every frame into {@link FrameLog} (a cheap synchronized
 * store, kept only while a benchmark step records) and, when the integrated server asks, describes the client for the
 * report header. A remote server never sees these frames: the report then says frames were not measured.
 */
@EventBusSubscriber(modid = CalamidadeAwakening.ID, value = Dist.CLIENT)
public final class BenchFrames {
    private BenchFrames() {}

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Pre event) {
        FrameLog.frame(System.nanoTime());
        if (!FrameLog.infoRequested()) return;
        Minecraft mc = Minecraft.getInstance();
        FrameLog.info("renderer \"" + PerfOverlay.renderer() + "\" · window " + mc.getWindow().getWidth() + "x"
            + mc.getWindow().getHeight() + " · frameLimit " + mc.options.framerateLimit().get() + " · vsync "
            + mc.options.enableVsync().get() + " · renderDistance " + mc.options.renderDistance().get() + " · graphics "
            + mc.options.graphicsMode().get().name());
    }
}
