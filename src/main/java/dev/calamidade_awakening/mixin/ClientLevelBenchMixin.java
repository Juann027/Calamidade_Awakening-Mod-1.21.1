package dev.calamidade_awakening.mixin;

import dev.calamidade_awakening.bench.FrameLog;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@code /autobenchmark} client probe (0.21.x): times {@code ClientLevel.pollLightUpdates()}, where the render thread
 * applies the light data that light and chunk packets only queued. Only reads the clock (see {@link FrameLog}).
 * Target checked by {@code ClientProbeTargetsCheck}.
 */
@Mixin(ClientLevel.class)
abstract class ClientLevelBenchMixin {
    @Inject(method = "pollLightUpdates()V", at = @At("HEAD"), require = 0)
    private void calamidade$benchLightPollBegin(CallbackInfo info) {
        FrameLog.begin(FrameLog.LIGHT_POLL);
    }

    @Inject(method = "pollLightUpdates()V", at = @At("RETURN"), require = 0)
    private void calamidade$benchLightPollEnd(CallbackInfo info) {
        FrameLog.end(FrameLog.LIGHT_POLL);
    }
}
