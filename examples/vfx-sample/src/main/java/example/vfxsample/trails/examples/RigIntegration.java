package example.vfxsample.trails.examples;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.calamidade_awakening.api.v1.client.AnchorCapture;
import net.minecraft.client.model.IronGolemModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Example 5 (0.16.0), client only: feeding a trail with the real animated pose of a rig. The renderer reports where it
 * drew the hand and the blade tip this frame with {@link AnchorCapture#capture}; {@link WeaponTrail}'s sockets then
 * follow the actual animation (vanilla iron golem arms here, which swing as it walks and attacks).
 *
 * <p>GeckoLib is optional and not a dependency: in a GeoEntityRenderer, do the same in the bone callback of the
 * weapon bone (after the bone's transforms are applied to the PoseStack), calling
 * {@code AnchorCapture.capture(entity, "blade_tip", poseStack.last().pose())} for each socket, guarded by
 * {@code AnchorCapture.wanted(entity, name)}. The pose is visual only; damage uses server data
 * ({@code RigAnchors.approximate}).
 */
public final class RigIntegration {
    private RigIntegration() {}

    /** EntityRenderersEvent.AddLayers (client mod bus). */
    @SuppressWarnings("unchecked")
    public static void layers(EntityRenderersEvent.AddLayers event) {
        var renderer = event.getRenderer(EntityType.IRON_GOLEM);
        if (renderer instanceof LivingEntityRenderer<?, ?> living)
            ((LivingEntityRenderer<IronGolem, IronGolemModel<IronGolem>>) living)
                .addLayer(new Sockets((LivingEntityRenderer<IronGolem, IronGolemModel<IronGolem>>) living));
    }

    /** Draws nothing: captures the hand (blade base) and a point one block ahead of it (blade tip). */
    static final class Sockets extends RenderLayer<IronGolem, IronGolemModel<IronGolem>> {
        Sockets(LivingEntityRenderer<IronGolem, IronGolemModel<IronGolem>> parent) { super(parent); }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, IronGolem golem, float limbSwing,
                           float limbAmount, float partial, float age, float headYaw, float headPitch) {
            boolean base = AnchorCapture.wanted(golem, WeaponTrail.BASE), tip = AnchorCapture.wanted(golem, WeaponTrail.TIP);
            if (!base && !tip) return;
            pose.pushPose();
            var root = getParentModel().root();
            root.translateAndRotate(pose);
            root.getChild("right_arm").translateAndRotate(pose);
            pose.translate(0, 26 / 16f, 0);                        // model units: down the arm to the fist
            if (base) AnchorCapture.capture(golem, WeaponTrail.BASE, pose.last().pose());
            pose.translate(0, 0, -1.2f);                           // a blade 1.2 blocks ahead of the fist
            if (tip) AnchorCapture.capture(golem, WeaponTrail.TIP, pose.last().pose());
            pose.popPose();
        }
    }
}
