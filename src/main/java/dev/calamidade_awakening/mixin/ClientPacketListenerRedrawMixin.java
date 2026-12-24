package dev.calamidade_awakening.mixin;

import dev.calamidade_awakening.client.SectionVisibility;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells {@link SectionVisibility} that terrain changed (0.22.x). The handlers first run on the network thread, which
 * leaves by throwing when it hands the packet to the render thread, so only the render-thread run reaches RETURN.
 */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerRedrawMixin {
    @Inject(method = {
        "handleChunkBlocksUpdate(Lnet/minecraft/network/protocol/game/ClientboundSectionBlocksUpdatePacket;)V",
        "handleLevelChunkWithLight(Lnet/minecraft/network/protocol/game/ClientboundLevelChunkWithLightPacket;)V"
    }, at = @At("RETURN"), require = 0)
    private void calamidade$terrainChanged(CallbackInfo info) {
        SectionVisibility.changed();
    }
}
