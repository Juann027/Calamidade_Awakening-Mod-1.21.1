package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.phys.Vec3;

/** Example 1 (0.16.0): the simplest projectile trail. One call to register, one to follow the projectile. */
public final class ProjectileTrail {
    private ProjectileTrail() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_projectile_trail");

    /** Common mod constructor. */
    public static void register() {
        Effects.register(ID, new Effects.Definition(60, 2, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        // History of the projectile's position (world space), 12 ticks long, white head fading to blue.
        Effects.trails(ID, Trail.motion(Point.anchor(0, 0, 0)).width(.3f).lifetime(12).taper(0, 1)
            .gradient(0xffffffff, 0xff60b0ff, 0x002060ff).build());
    }

    /** Server: throws a snowball and attaches the trail to it. */
    public static boolean throwFrom(ServerPlayer player) {
        Snowball ball = new Snowball(player.serverLevel(), player);
        ball.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, 1.6f, 0);
        player.serverLevel().addFreshEntity(ball);
        return Effects.follow(ID, ball, Vec3.ZERO).isPresent();
    }
}
