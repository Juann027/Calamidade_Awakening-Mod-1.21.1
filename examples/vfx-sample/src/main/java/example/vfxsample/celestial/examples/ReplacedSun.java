package example.vfxsample.celestial.examples;

import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Timeline;
import net.minecraft.resources.ResourceLocation;

/**
 * Compiled example (docs/CELESTIAL-0.16.1.md): a sustained effect that replaces the vanilla sun with a dramatic ember
 * sun on the vanilla orbit, with an analytic halo, and restores it smoothly on release. Start it with
 * {@code Effects.start(ID, level, position)} (or as a {@code WorldEvents} global event) and call {@code release()} to
 * bring the vanilla sun back with the effect's envelope.
 */
public final class ReplacedSun {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "celestial_example_sun");

    /** The override itself: texture, 40 degrees, a warm core and a red halo, unaffected by half of the rain. */
    public static final Celestial EMBER_SUN = Celestial.sun()
        .texture("vfxsample:textures/sky/celestial/ember_sun.png").smooth(true)
        .size(40)
        .weather(.5f)
        .emission(Emission.builder()
            .core(0xffffe0b0, 1.4f).coreWidth(.35f)
            .halo(0xffff6030, 0xff801000, 1.1f, 1.6f)
            .body(1)
            .build())
        .build();

    private ReplacedSun() {}

    public static void register() {
        Effects.register(ID, new Effects.Definition(240, 4, 0xffff6030, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1024));
        // Sustained between ticks 40 and 160; release() plays the exit (the envelope fades the override out).
        Effects.timeline(ID, Timeline.builder(240).sustain(40, 160).build());
        Effects.celestial(ID, EMBER_SUN);
    }
}
