package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.RigAnchors;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Example 2 (0.16.0): a dual-anchor weapon trail. Two rig sockets ("blade_base", "blade_tip") are resolved every frame;
 * consecutive pairs form the surface the blade really swept. The client pose comes from {@link RigIntegration}
 * (AnchorCapture in a render layer, iron golem arms); without a capture the engine uses the static spec below (it
 * follows the body).
 */
public final class WeaponTrail {
    private WeaponTrail() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_weapon_trail");
    public static final String BASE = "blade_base", TIP = "blade_tip";

    /** Common mod constructor. */
    public static void register() {
        // Static fallback (also what server-side approximations use): right hand and a point ahead of it.
        RigAnchors.define(EntityType.IRON_GOLEM, BASE, RigAnchors.Spec.body(.8, 1.0, .2));
        RigAnchors.define(EntityType.IRON_GOLEM, TIP, RigAnchors.Spec.body(.8, 1.0, 1.4));
        Effects.register(ID, new Effects.Definition(200, 3, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.trails(ID, Trail.sweep(Point.socket(BASE, 0, 0, 0), Point.socket(TIP, 0, 0, 0))
            .lifetime(8).smoothing(4).gradient(0xffffffff, 0xffffc070, 0x00ff4000).build());
        Effects.lights(ID, Light.point(Point.socket(TIP, 0, 0, 0)).color(0xffffa040).intensity(1).radius(4).build());
    }

    /** Server: the trail follows the mob for 10 seconds. */
    public static boolean start(LivingEntity mob) { return Effects.follow(ID, mob, Vec3.ZERO).isPresent(); }
}
