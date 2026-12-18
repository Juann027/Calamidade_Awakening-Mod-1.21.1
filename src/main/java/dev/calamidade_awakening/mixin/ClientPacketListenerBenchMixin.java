package dev.calamidade_awakening.mixin;

import dev.calamidade_awakening.bench.FrameLog;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@code /autobenchmark} client probe (0.21.x): times the render-thread handling of the packets a large edit sends
 * (single block, section blocks, light update, chunk with light). Each handler first runs on the network thread and
 * hands itself to the render thread; {@link FrameLog} ignores the network-thread entry, so only the real work counts.
 * Only reads the clock. Targets checked by {@code ClientProbeTargetsCheck}.
 */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerBenchMixin {
    private static final String BLOCK = "handleBlockUpdate(Lnet/minecraft/network/protocol/game/ClientboundBlockUpdatePacket;)V";
    private static final String SECTION = "handleChunkBlocksUpdate(Lnet/minecraft/network/protocol/game/ClientboundSectionBlocksUpdatePacket;)V";
    private static final String LIGHT = "handleLightUpdatePacket(Lnet/minecraft/network/protocol/game/ClientboundLightUpdatePacket;)V";
    private static final String CHUNK = "handleLevelChunkWithLight(Lnet/minecraft/network/protocol/game/ClientboundLevelChunkWithLightPacket;)V";

    @Inject(method = {BLOCK, SECTION, LIGHT, CHUNK}, at = @At("HEAD"), require = 0)
    private void calamidade$benchPacketBegin(CallbackInfo info) {
        FrameLog.begin(FrameLog.PACKETS);
    }

    @Inject(method = {BLOCK, SECTION, LIGHT, CHUNK}, at = @At("RETURN"), require = 0)
    private void calamidade$benchPacketEnd(CallbackInfo info) {
        FrameLog.end(FrameLog.PACKETS);
    }
}
