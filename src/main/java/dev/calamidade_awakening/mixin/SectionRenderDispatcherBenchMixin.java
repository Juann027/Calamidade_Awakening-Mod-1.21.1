package dev.calamidade_awakening.mixin;

import dev.calamidade_awakening.bench.FrameLog;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * {@code /autobenchmark} client probe (0.21.x): times {@code SectionRenderDispatcher.uploadAllPendingUploads()}, the
 * render-thread upload of sections that workers compiled. Only reads the clock (see {@link FrameLog}). Target checked
 * by {@code ClientProbeTargetsCheck}.
 */
@Mixin(SectionRenderDispatcher.class)
abstract class SectionRenderDispatcherBenchMixin {
    @Inject(method = "uploadAllPendingUploads()Z", at = @At("HEAD"), require = 0)
    private void calamidade$benchUploadBegin(CallbackInfoReturnable<Boolean> info) {
        FrameLog.begin(FrameLog.UPLOAD);
    }

    @Inject(method = "uploadAllPendingUploads()Z", at = @At("RETURN"), require = 0)
    private void calamidade$benchUploadEnd(CallbackInfoReturnable<Boolean> info) {
        FrameLog.end(FrameLog.UPLOAD);
    }
}
