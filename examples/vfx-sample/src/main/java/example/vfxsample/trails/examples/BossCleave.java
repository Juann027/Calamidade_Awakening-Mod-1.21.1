package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Example 6 (0.16.0): a boss attack combining trails and lights. Use it as a phase's enter effect
 * ({@code Boss.builder(...).phase("rage", p -> p.enter(BossCleave.ID))}) or start it with {@code Effects.follow(boss, ...)}:
 * the trails follow the boss's weapon sockets, a CRITICAL light marks the danger area on the ground before the hit, and
 * a decorative ember trail drops first under budget pressure. Damage stays in a server cue on "impact".
 */
public final class BossCleave {
    private BossCleave() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_boss_cleave");

    /** Common mod constructor (after the boss's rig anchors are defined, see {@link WeaponTrail}). */
    public static void register() {
        Effects.register(ID, new Effects.Definition(50, 6, 0xffff3020, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withPriority(Effects.Priority.HERO));
        Effects.timeline(ID, Timeline.builder(50).phase("telegraph", 0, 22, 4, 2).phase("cleave", 22, 30, 0, 2)
            .track("danger", keyframe(0, 0f), keyframe(20, 1f), keyframe(24, 0f)).marker("impact", 27).build());
        Point base = Point.socket(WeaponTrail.BASE, 0, 0, 0), tip = Point.socket(WeaponTrail.TIP, 0, 0, 0);
        Effects.trails(ID,
            Trail.sweep(base, tip).lifetime(12).emitPhase("cleave").priority(Light.Priority.IMPORTANT)
                .gradient(0xffffffff, 0xffff6030, 0x00800000).intensity(1.8f).build(),
            Trail.motion(tip).width(.25f).lifetime(30).emitPhase("cleave").priority(Light.Priority.DECORATIVE)
                .gradient(0xffffa040, 0x00ff2000).build());
        Effects.lights(ID,
            Light.disc(Point.facing(0, 0, 3), 3).color(0xffff2010).intensity(1.5f).priority(Light.Priority.CRITICAL)
                .track(Light.Param.WEIGHT, "danger").build(),
            Light.point(tip).color(0xffff7030).intensity(2).radius(6).weightPhase("cleave").build());
    }
}
