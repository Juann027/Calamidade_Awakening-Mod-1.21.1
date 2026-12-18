package dev.calamidade_awakening.mixin;

import dev.calamidade_awakening.bench.FrameLog;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * {@code /autobenchmark} client probe (0.21.x): times {@code LevelLightEngine.runLightUpdates()}. The class is shared
 * with the server, so this mixin is listed for the client only, and {@link FrameLog} keeps a call only when it runs
 * on the render thread: the integrated server's light engine runs on its own threads and is never counted. Only reads
 * the clock. Target checked by {@code ClientProbeTargetsCheck}.
 */
@Mixin(LevelLightEngine.class)
abstract class LevelLightEngineBenchMixin {
    @Inject(method = "runLightUpdates()I", at = @At("HEAD"), require = 0)
    private void calamidade$benchLightBegin(CallbackInfoReturnable<Integer> info) {
        FrameLog.begin(FrameLog.LIGHT);
    }

    @Inject(method = "runLightUpdates()I", at = @At("RETURN"), require = 0)
    private void calamidade$benchLightEnd(CallbackInfoReturnable<Integer> info) {
        FrameLog.end(FrameLog.LIGHT);
    }
}
