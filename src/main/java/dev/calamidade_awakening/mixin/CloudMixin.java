package dev.calamidade_awakening.mixin;

import dev.calamidade_awakening.client.ClientHooks;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Suppress this frame's vanilla cloud pass without editing the player's video settings. */
@Mixin(LevelRenderer.class)
abstract class CloudMixin {
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true, require = 0)
    private void calamidade$clouds(CallbackInfo callback) {
        if (ClientHooks.cinematicCloudsHidden()) callback.cancel();
    }
}
