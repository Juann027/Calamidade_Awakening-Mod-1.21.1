package example.vfxsample.emission.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import net.minecraft.resources.ResourceLocation;

/**
 * Emission example 3 (docs/EMISSION-0.16.1.md): a strong neon projection whose cookie keeps its detail at intensity 6.
 * The EMISSIVE light is tone mapped per light before the cookie coverage is applied, so the hue stays cyan, the hot
 * center turns white only as far as {@code whiteHot} allows, and the edge of the projection shifts to a deep blue.
 */
public final class NeonCookie {
    private NeonCookie() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "emission_example_cookie");

    public static final Emission STYLE = Emission.builder()
        .core(0xff80f0ff, 1.5f).coreWidth(.3f)                     // hot cyan center of the projection
        .halo(0xff40e0ff, 0xff1030ff, .8f, .3f)                     // cyan toward a deep blue edge
        .whiteHot(.2f)
        .build();

    public static void register() {
        Effects.register(ID, new Effects.Definition(160, 8, 0xff40e0ff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.lights(ID, Light.projector(Point.center(0, 6, 0), 5, 5).cookie("vfxsample:textures/lights/runas.png")
            .color(0xff40e0ff).intensity(6).radius(10).blend(Light.Blend.EMISSIVE).emission(STYLE).build());
    }
}
