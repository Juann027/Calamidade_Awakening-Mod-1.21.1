package example.vfxsample.celestial.examples;

import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Timeline;
import net.minecraft.resources.ResourceLocation;

/**
 * Compiled example (docs/CELESTIAL-0.16.1.md): the override a boss phase starts. The vanilla moon fades out during the
 * phase "rise" and a black void moon takes its place, covering the sky behind it ({@link Celestial.Blend#ALPHA}),
 * with priority 50 so it wins over a dimension profile or ambient effects. Use the ID as an enter effect of a boss
 * phase ({@code Boss.phase(...).enter(BossNight.ID)}), or start it directly; when the phase ends and the instance is
 * released or expires, the vanilla moon comes back with the envelope.
 */
public final class BossNight {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "celestial_example_boss");

    static final Timeline TIMELINE = Timeline.builder(240)
        .phase("rise", 0, 240, 40, 40)
        .sustain(40, 160)
        .build();

    private BossNight() {}

    public static void register() {
        Effects.register(ID, new Effects.Definition(240, 4, 0xff6080ff, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1024).withPriority(Effects.Priority.HERO));
        Effects.timeline(ID, TIMELINE);
        Effects.celestial(ID,
            Celestial.moon().texture("vfxsample:textures/sky/celestial/void_moon.png").smooth(true).staticPhase()
                .size(30).blend(Celestial.Blend.ALPHA).weather(0).priority(50).weightPhase("rise").build());
    }
}
