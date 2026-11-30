package example.vfxsample.celestial.examples;

import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.SkyProfile;

/**
 * Compiled example (docs/CELESTIAL-0.16.1.md): dimension-specific bodies through a sky profile state. The VFX Sample
 * adds these two states to its test dimension's profile: {@code celestial} keeps the vanilla sky and replaces both
 * bodies; {@code celestial_void} drops the whole vanilla sky ({@code vanillaSky(false)}) and the engine still draws
 * the replacements. Switch with {@code /vfxsample sky celestial} (100-tick transition: the bodies crossfade).
 */
public final class ProfileBodies {
    private ProfileBodies() {}

    /** A subtle, vanilla-style sun and a crystal moon with custom phases. */
    public static final SkyProfile.State CELESTIAL = SkyProfile.State.builder()
        .celestial(Celestial.sun().texture("vfxsample:textures/sky/celestial/soft_sun.png").build(),
            Celestial.moon().texture("vfxsample:textures/sky/celestial/crystal_moon_phases.png").smooth(true)
                .phases(4, 1).size(26).build())
        .build();

    /** No vanilla sky at all, an ember sun fixed in the sky. */
    public static final SkyProfile.State CELESTIAL_VOID = SkyProfile.State.builder()
        .celestial(Celestial.sun().texture("vfxsample:textures/sky/celestial/ember_sun.png").smooth(true)
            .fixed(-60, 25).size(36).build(),
            Celestial.hidden(Celestial.Body.MOON).build())
        .vanillaSky(false)
        .build();
}
