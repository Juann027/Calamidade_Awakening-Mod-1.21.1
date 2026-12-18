package dev.calamidade_awakening.mixin;

import dev.calamidade_awakening.bench.FrameLog;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@code /autobenchmark} client probe (0.21.x): times {@code LevelRenderer.compileSections(Camera)}, where the render
 * thread schedules dirty sections and rebuilds the nearest ones itself. Only reads the clock; {@link FrameLog} keeps
 * the time only on the render thread while a benchmark step records. Target checked by {@code ClientProbeTargetsCheck}.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererBenchMixin {
    @Inject(method = "compileSections(Lnet/minecraft/client/Camera;)V", at = @At("HEAD"), require = 0)
    private void calamidade$benchCompileBegin(CallbackInfo info) {
        FrameLog.begin(FrameLog.COMPILE);
    }

    @Inject(method = "compileSections(Lnet/minecraft/client/Camera;)V", at = @At("RETURN"), require = 0)
    private void calamidade$benchCompileEnd(CallbackInfo info) {
        FrameLog.end(FrameLog.COMPILE);
    }
}
