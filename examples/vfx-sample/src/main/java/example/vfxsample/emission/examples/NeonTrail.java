package example.vfxsample.emission.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;

/**
 * Emission example 1 (docs/EMISSION-0.16.1.md): a luminous neon trail with no custom shader. The trail keeps its own
 * gradient as the colored body; the emission adds a saturated core of the same hue, an inner-to-outer halo past the
 * edge, a head-to-tail emission decay independent of the opacity, a little backdrop so it stays saturated in daylight,
 * and the opt-in selective bloom.
 */
public final class NeonTrail {
    private NeonTrail() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "emission_example_trail");

    /** The style, reusable by any trail (or beam, or light). */
    public static final Emission NEON = Emission.builder()
        .core(0xffff50d8, 3f).coreWidth(.35f)                 // saturated magenta core: no white imposed
        .halo(0xffd040ff, 0xff5010c0, 1.2f, .9f)               // inner violet-pink to outer deep violet, 0.9 past the edge
        .body(.6f)                                             // the trail's own gradient glows at 60%
        .along(Trail.Curve.points(1, .6f, 0))                  // emission decays head to tail
        .backdrop(.35f)                                        // keeps the hue over a bright sky
        .bloom(.7f, .5f)                                       // shared selective bloom (HIGH/ULTRA; BALANCED reduced)
        .build();

    public static void register() {
        Effects.register(ID, new Effects.Definition(100, 4, 0xffff40d0, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.trails(ID, Trail.motion(Point.anchor(0, .2, 0)).width(.3f).lifetime(14).taper(0, 1)
            .gradient(0xffff40d0, 0xffc030ff, 0x00600080).emission(NEON).build());
    }
}
