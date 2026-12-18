package dev.calamidade_awakening.mixin;

import dev.calamidade_awakening.bench.FrameLog;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@code /autobenchmark} client probe (0.21.x): times {@code SectionRenderDispatcher.uploadAllPendingUploads()}, the
 * render-thread upload of sections that workers compiled. It returns nothing in 21.1.267 (the target check caught an
 * earlier guess of a boolean). Only reads the clock (see {@link FrameLog}). Target checked by
 * {@code ClientProbeTargetsCheck}.
 */
@Mixin(SectionRenderDispatcher.class)
abstract class SectionRenderDispatcherBenchMixin {
    @Inject(method = "uploadAllPendingUploads()V", at = @At("HEAD"), require = 0)
    private void calamidade$benchUploadBegin(CallbackInfo info) {
        FrameLog.begin(FrameLog.UPLOAD);
    }

    @Inject(method = "uploadAllPendingUploads()V", at = @At("RETURN"), require = 0)
    private void calamidade$benchUploadEnd(CallbackInfo info) {
        FrameLog.end(FrameLog.UPLOAD);
    }
}
