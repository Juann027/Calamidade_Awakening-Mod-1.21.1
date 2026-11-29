package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Placement;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Timeline.Easing;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Example 3 (0.16.0): procedural ribbons. A curved slash revealed along an arc by the HEAD track (no entity travels
 * along it), and a custom path function: an energy arc between two hands, bulging upward.
 */
public final class RibbonPath {
    private RibbonPath() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_ribbon_path");

    /** Common mod constructor. */
    public static void register() {
        Effects.register(ID, new Effects.Definition(30, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.timeline(ID, Timeline.builder(30).track("head", keyframe(0, 0f), keyframe(8, 1.5f, Easing.EASE_OUT)).build());
        Effects.trails(ID,
            // Instance frame: x left, y up, z forward. A 160-degree arc 3 blocks around the caster, at chest height.
            Trail.path(Point.center(0, 1.2, 0), Trail.Paths.arc(3, 80, -160)).facing(Trail.Facing.AXIS)
                .width(.8f).span(0, .5f).track(Trail.Param.HEAD, "head").gradient(0xffffffff, 0xffa0e0ff, 0x002080ff).build(),
            Trail.path(Point.center(0, 1.2, 0), (s, t, out) -> {
                out[0] = -1.5 + 3 * s;                      // from the right hand to the left hand
                out[1] = Math.sin(s * Math.PI) * .8;        // bulging upward
                out[2] = .6 + .1 * Math.sin(t.localAge() * .8 + s * 9);
            }).segments(32).width(.15f).color(0xffd0a0ff).alpha(Trail.Curve.constant(1)).build());
    }

    /** Server: in front of the player, turned with their look. */
    public static boolean start(ServerPlayer player) {
        return Effects.start(ID, player.serverLevel(), Placement.at(player.position(), player.getYRot(), 0).withCaster(player)).isPresent();
    }
}
