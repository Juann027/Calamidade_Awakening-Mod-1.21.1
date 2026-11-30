package dev.calamidade_awakening.teste;

import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Sky;
import dev.calamidade_awakening.api.v1.Timeline;
import net.minecraft.resources.ResourceLocation;

/**
 * Common-side effects of the celestial in-game test (0.16.2: split from {@link CelestialScript}, whose client types made
 * the dedicated server of {@code testGame} fail to load the test mod — "invalid dist DEDICATED_SERVER").
 */
final class CelestialCommon {
    private CelestialCommon() {}

    static final ResourceLocation MISSING = ResourceLocation.fromNamespaceAndPath(CalamidadeTeste.ID, "celestial_missing");
    /** A replacement that adds no light (black tint, additive): whatever shows at the sun is a vanilla remnant. */
    static final ResourceLocation BLACK = ResourceLocation.fromNamespaceAndPath(CalamidadeTeste.ID, "celestial_black");
    /** A fixed ember sun with an eclipse anchored on the sun: at night, so colors do not saturate. */
    static final ResourceLocation ECLIPSE_FIXED = ResourceLocation.fromNamespaceAndPath(CalamidadeTeste.ID, "celestial_eclipse_fixed");

    /** Common side (test mod constructor): an override whose texture does not exist (safe fallback). */
    static void register() {
        Effects.register(MISSING, new Effects.Definition(400, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1024));
        Effects.timeline(MISSING, Timeline.builder(400).sustain(60, 300).build());
        Effects.celestial(MISSING, Celestial.sun().texture("calamidade_teste:textures/sky/does_not_exist.png").build());
        Effects.register(BLACK, new Effects.Definition(400, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1024));
        Effects.timeline(BLACK, Timeline.builder(400).sustain(60, 300).build());
        Effects.celestial(BLACK, Celestial.sun().texture("vfxsample:textures/sky/celestial/soft_sun.png").color(0xff000000).build());
        Effects.register(ECLIPSE_FIXED, new Effects.Definition(400, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1024));
        Effects.timeline(ECLIPSE_FIXED, Timeline.builder(400)
            .track("cover", Timeline.keyframe(0, 0f), Timeline.keyframe(60, .15f), Timeline.keyframe(140, 1f), Timeline.keyframe(260, 1f),
                Timeline.keyframe(400, 0f))
            .sustain(60, 260).build());
        Effects.sky(ECLIPSE_FIXED, Sky.eclipse().size(22).rotation(200).darken(0).track(Sky.Param.PROGRESS, "cover").build());
        Effects.celestial(ECLIPSE_FIXED, Celestial.sun().texture("vfxsample:textures/sky/celestial/ember_sun.png").smooth(true)
            .fixed(-60, 25).size(40).weather(0).build());
    }

}
