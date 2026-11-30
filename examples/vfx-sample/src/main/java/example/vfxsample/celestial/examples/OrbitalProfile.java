package example.vfxsample.celestial.examples;

import dev.calamidade_awakening.api.v1.SkyAnchor;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.SkyMotion;
import dev.calamidade_awakening.api.v1.SkyProfile;
import dev.calamidade_awakening.api.v1.StarField;

/**
 * Compiled example (docs/SKY-0.16.2.md, hotfix B): celestial motion in a dimension's sky profile. A profile has no
 * instance and no tracks, so motion runs on the world day clock: every player sees the planet at the same place,
 * in step with {@code /time}. The VFX Sample adds this state to its test dimension: {@code /vfxsample sky orbits}.
 */
public final class OrbitalProfile {
    private OrbitalProfile() {}

    static final String TEX = "vfxsample:textures/sky/garden/";

    /** A ringed planet on a slow inclined orbit (one turn every 5 days), a moonlet around it, stars beside the moon. */
    public static final SkyProfile.State ORBITS = SkyProfile.State.builder()
        .images(
            SkyImage.of(TEX + "px_giant.png").id("world").size(16).filter(SkyImage.Filter.PIXEL)
                .motion(SkyMotion.orbit(120000).inclination(30).node(-20).phase(40).build()).build(),
            SkyImage.of(TEX + "px_giant_ring_back.png").size(32).filter(SkyImage.Filter.PIXEL).order(298)
                .motion(SkyMotion.follow(SkyAnchor.object("world")).build()).build(),
            SkyImage.of(TEX + "px_giant_ring_front.png").size(32).filter(SkyImage.Filter.PIXEL).order(302)
                .motion(SkyMotion.follow(SkyAnchor.object("world")).build()).build(),
            SkyImage.of(TEX + "px_rose_moon.png").size(3).filter(SkyImage.Filter.PIXEL)
                .motion(SkyMotion.satellite(SkyAnchor.object("world"), 14, 6000).inclination(60).build()).build())
        .stars(StarField.random(4242, 60).region(0, 0, 12).square(true)
            .motion(SkyMotion.follow(SkyAnchor.moon()).build()).build())
        .build();
}
