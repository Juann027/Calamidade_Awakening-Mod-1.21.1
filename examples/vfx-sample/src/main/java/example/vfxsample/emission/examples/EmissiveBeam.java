package example.vfxsample.emission.examples;

import dev.calamidade_awakening.api.v1.Beam;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;

/**
 * Emission example 2 (docs/EMISSION-0.16.1.md): a saturated beam that stays green however bright it gets and turns
 * white-hot only near its source. The beam keeps its widths, pulses and reveal; the emission gives the core its own
 * color, the body (the beam's halo color), an inner-to-outer halo past the halo width, and a longitudinal tint and
 * decay. With an emission, keep the beam's own intensity near 1: the emission intensities are linear energy and the
 * beam intensity multiplies them.
 */
public final class EmissiveBeam {
    private EmissiveBeam() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "emission_example_beam");

    public static final Emission STYLE = Emission.builder()
        .core(0xff90ffb0, 2.5f).coreFalloff(Emission.Falloff.GAUSSIAN)
        .halo(0xff30ff80, 0xff006040, 1.1f, .6f)
        .body(.5f)
        .gradient(0xffffffff, 0xff80ffb0, 0xff20c080)            // hot at the source, green along the beam
        .along(Trail.Curve.points(1.6f, 1, .7f))                  // brighter near the source
        .whiteHot(.35f)
        .build();

    public static void register() {
        Effects.register(ID, new Effects.Definition(120, 12, 0xff30ff80, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.beams(ID, Beam.builder(Point.center(0, 1, 0), Point.center(0, 14, 0)).width(.25f, 1.4f)
            .color(0xffffffff, 0xff30ff80).intensity(1.4f).pulses(2, -1, 4).emission(STYLE).build());
    }
}
