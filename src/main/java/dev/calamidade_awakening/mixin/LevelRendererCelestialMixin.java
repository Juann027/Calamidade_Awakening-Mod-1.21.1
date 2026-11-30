package dev.calamidade_awakening.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import dev.calamidade_awakening.client.CelestialStage;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Celestial overrides at the vanilla stage (0.16.1). {@code LevelRenderer.renderSky} (javap, 21.1.267) issues three
 * {@code BufferUploader.drawWithShader} calls in the NORMAL sky: ordinal 0 the sunrise fan, 1 the sun quad, 2 the moon
 * quad. Only the last two are wrapped: the vanilla quad is drawn with its alpha scaled by the vanilla share (or not
 * drawn, its mesh released), then the replacements are drawn in the same stage. The sky gradient, sunrise, stars,
 * the dark lower hemisphere and everything else of the method run unchanged; nothing is cancelled. Wrapping (not
 * redirecting) lets other mods wrap the same calls; {@code require = 0} keeps the game running if another mod removes
 * them, and the engine then falls back to drawing after the sky (CelestialFrame).
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererCelestialMixin {
    @Inject(method = "renderSky(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V",
        at = @At("HEAD"), require = 0)
    private void calamidade$begin(Matrix4f modelView, Matrix4f projection, float partial, Camera camera, boolean foggy,
                                  Runnable setupFog, CallbackInfo info) {
        CelestialStage.begin(modelView, projection);
    }

    @WrapOperation(method = "renderSky(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V",
        at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V",
            ordinal = 1), require = 0)
    private void calamidade$sun(MeshData mesh, Operation<Void> original) {
        body(0, mesh, original);
    }

    @WrapOperation(method = "renderSky(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V",
        at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V",
            ordinal = 2), require = 0)
    private void calamidade$moon(MeshData mesh, Operation<Void> original) {
        body(1, mesh, original);
    }

    private static void body(int body, MeshData mesh, Operation<Void> original) {
        float factor = CelestialStage.vanilla(body);
        if (factor >= .999f) {
            original.call(mesh);
        } else if (factor <= .001f) {
            // Not drawn at all: release the mesh the vanilla code built.
            mesh.close();
        } else {
            float[] color = RenderSystem.getShaderColor();
            float r = color[0], g = color[1], b = color[2], a = color[3];
            RenderSystem.setShaderColor(r, g, b, a * factor);
            original.call(mesh);
            RenderSystem.setShaderColor(r, g, b, a);
        }
        CelestialStage.replacements(body);
    }
}
