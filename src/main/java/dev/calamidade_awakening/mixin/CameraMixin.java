package dev.calamidade_awakening.mixin;

import dev.calamidade_awakening.client.ActionDirectorDriver;
import dev.calamidade_awakening.client.NativeShot;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CameraMixin implements NativeShot.View {
    @Shadow private boolean detached;
    @Shadow protected abstract void setPosition(Vec3 position);
    @Shadow protected abstract void setRotation(float yaw, float pitch, float roll);

    @Override public void calamidade$pose(Vec3 position, float yaw, float pitch, float roll) {
        detached = true;
        setPosition(position);
        setRotation(yaw, pitch, roll);
    }

    @Inject(method = "setup", at = @At("RETURN"), require = 1)
    private void calamidade$scene(BlockGetter level, Entity entity, boolean thirdPerson, boolean reverse,
                                  float partial, CallbackInfo info) {
        if (!ActionDirectorDriver.apply(this, partial)) NativeShot.apply(this, partial);
    }
}
