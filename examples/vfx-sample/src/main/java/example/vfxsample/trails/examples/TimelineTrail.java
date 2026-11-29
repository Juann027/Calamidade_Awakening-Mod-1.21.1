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
 * Example 4 (0.16.0): a trail controlled by the timeline. Emission only in the "swing" phase, then the remaining
 * history fades by itself; width, opacity and color animate with tracks; "reset" clears the history instantly. The
 * blade is procedural ({@link Trail#blade}), so the arc is exactly in sync with the phases (the damage cue would use
 * the same "impact" marker on the server).
 */
public final class TimelineTrail {
    private TimelineTrail() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_timeline_trail");

    static final Timeline TIMELINE = Timeline.builder(60)
        .phase("swing", 10, 18, 0, 1)
        .track("angle", keyframe(0, 140f), keyframe(10, 150f), keyframe(18, -40f, Easing.EASE_OUT), keyframe(60, -40f))
        .track("width", keyframe(10, .6f), keyframe(14, 1.2f, Easing.EASE_OUT), keyframe(18, 1f))
        .track("heat", keyframe(10, 0f), keyframe(18, 1f))
        .marker("impact", 16)
        .marker("reset", 50)
        .build();

    /** Common mod constructor. */
    public static void register() {
        Effects.register(ID, new Effects.Definition(60, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.timeline(ID, TIMELINE);
        Trail.Motion base = blade(.4), tip = blade(2.8);
        Effects.trails(ID, Trail.blade(Point.center(), base, tip).lifetime(20).emitPhase("swing").clearAt("reset")
            .track(Trail.Param.WIDTH, "width").track(Trail.Param.COLOR, "heat")
            .colorRamp(0xff80c0ff, 0xffffffff, 0xffff8040).fade(0, .8f).build());
    }

    /** A point at {@code distance} along a blade whose angle (degrees) comes from the "angle" track. */
    static Trail.Motion blade(double distance) {
        return (t, out) -> {
            double a = Math.toRadians(t.value("angle"));
            out[0] = distance * Math.cos(a);
            out[1] = 1.4 + distance * Math.sin(a) * .8;
            out[2] = .5 + distance * Math.sin(a) * .6;
        };
    }

    /** Server. */
    public static boolean start(ServerPlayer player) {
        return Effects.start(ID, player.serverLevel(), Placement.at(player.position(), player.getYRot(), 0).withCaster(player)).isPresent();
    }
}
