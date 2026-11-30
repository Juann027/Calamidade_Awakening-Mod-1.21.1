package example.vfxsample.celestial;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Nebula;
import dev.calamidade_awakening.api.v1.SkyBlend;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.SkySilhouette;
import dev.calamidade_awakening.api.v1.StarField;
import net.minecraft.resources.ResourceLocation;

/**
 * Luminosity comparison (VFX Sample 1.15.3, engine 0.16.2): the same moon texture six times in a row over a dense star
 * field and a nebula band, low in the south (face south; left to right): 1 solid surface, 2 translucent surface (0.35,
 * colors kept), 3 dark body with a bright atmospheric rim, 4 saturated core and halo (white-hot 0), 5 white-hot core,
 * 6 pure added light (surface 0: the old "glowing overlay" look, stars show through). Opacity, brightness, core, halo
 * and white-hot are set independently. {@code /vfxsample celestial luminosity}.
 */
public final class CelestialLuminosity {
    private CelestialLuminosity() {}

    public static final ResourceLocation ID = CelestialLab.id("luminosity");
    static final String MOON = CelestialGarden.TEX + "rose_moon.png";

    static SkyImage.Builder body(int index) {
        return SkyImage.of(MOON).direction(-60 + index * 24, 28).size(15).disc(.97f).silhouette(SkySilhouette.DISC);
    }

    public static void register() {
        Effects.register(ID, new Effects.Definition(CelestialLab.HOLD.duration(), 4, 0xffffc0e0, Effects.Shape.NONE,
            Effects.Material.NONE, null, null).withRange(1024));
        Effects.timeline(ID, CelestialLab.HOLD);
        Effects.stars(ID, StarField.random(77, 2600).magnitudes(-1.5f, 5.5f).size(1.6f).daylight(0).celestial(false).build());
        Effects.nebulae(ID, Nebula.band(0, 62, 9).colors(0xc0ffb0e0, 0x605070ff).density(.75f).daylight(0)
            .celestial(false).blend(SkyBlend.LUMINOUS).build());
        Effects.images(ID,
            body(0).build(),
            body(1).surface(.35f).build(),
            body(2).brightness(.22f).emission(Emission.builder().coreWidth(.95f).halo(0xff9ff8ff, 0xff4a50ff, 1.8f, .3f)
                .across(CelestialGarden.RIM).whiteHot(.1f).body(1).build()).build(),
            body(3).emission(Emission.builder().core(0xffff5aa8, 2.6f).coreWidth(.55f).halo(0xffff70c0, 0xff8030d0, 1.2f, .9f)
                .whiteHot(0).body(1).mask(Emission.Mask.NONE).build()).build(),
            body(4).emission(Emission.builder().core(0xffffffff, 4).coreWidth(.6f).halo(0xffffe0a0, 0xffff7040, 1.2f, 1.2f)
                .whiteHot(.9f).body(1.4f).mask(Emission.Mask.NONE).build()).build(),
            body(5).surface(0).brightness(1.4f).build());
    }
}
