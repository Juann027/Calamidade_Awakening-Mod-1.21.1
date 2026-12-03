package dev.calamidade_awakening.mixin;

import dev.calamidade_awakening.client.ClientHooks;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Surface-locked decals (0.16.7 receiver fix): every client block change (server block and section updates, local
 * placement prediction) reaches {@code LevelRenderer.blockChanged(BlockGetter, BlockPos, BlockState, BlockState, int)}
 * (javap, 21.1.267). The engine only reads the change to update the receiver masks that contain the position; nothing
 * is cancelled or altered. {@code require = 0}: if another mod removes the call, masks keep their capture-time state.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererDecalMixin {
    @Inject(method = "blockChanged(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;I)V",
        at = @At("HEAD"), require = 0)
    private void calamidade$decalReceivers(BlockGetter level, BlockPos pos, BlockState before, BlockState after, int flags,
                                           CallbackInfo info) {
        ClientHooks.decalBlockChanged(pos, before, after);
    }
}
