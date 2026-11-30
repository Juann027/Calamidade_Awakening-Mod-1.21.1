package example.vfxsample.celestial;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Nebula;
import dev.calamidade_awakening.api.v1.SkyAnchor;
import dev.calamidade_awakening.api.v1.SkyBlend;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.SkyMotion;
import dev.calamidade_awakening.api.v1.StarField;
import net.minecraft.resources.ResourceLocation;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Celestial Orbits (VFX Sample 1.15.4, engine 0.16.2 hotfix B): the {@link SkyMotion} modes in one small sky, at three
 * speeds for inspection ({@code /vfxsample celestial orbits [normal|fast|faster]}: 1×, 20×, 200×).
 *
 * <ul>
 * <li>An amber planet on its own inclined orbit (ORBIT: period, inclination, node, phase), with its path drawn as a
 * faint arc.</li>
 * <li>A ringed giant on another orbit, its two ring halves FOLLOW it (one orbital calculation, rings always
 * attached).</li>
 * <li>A rose moonlet that is a SATELLITE of the giant: it circles it and passes behind it on the far half of its
 * inclined circle (its draw order goes below the giant's there).</li>
 * <li>A small constellation that FOLLOWs the moon (vanilla or replacement), still hidden by daylight: it shows only at
 * night.</li>
 * </ul>
 * Everything is resolved on the client from the day clock: no packet, the same on every client, in step with
 * {@code /time}.
 */
public final class CelestialOrbits {
    private CelestialOrbits() {}

    /** Speed presets of the demo (time multipliers). */
    public static final Map<String, Float> SPEEDS = new LinkedHashMap<>();
    static {
        SPEEDS.put("normal", 1f);
        SPEEDS.put("fast", 20f);
        SPEEDS.put("faster", 200f);
    }

    static final String TEX = CelestialGarden.TEX;
    /** Base periods (ticks at speed 1): the amber planet goes round in two days, the giant in three, the moonlet in 2 400 ticks. */
    static final float AMBER_PERIOD = 48000, GIANT_PERIOD = 72000, MOONLET_PERIOD = 2400;
    static final float AMBER_INCLINATION = 35, AMBER_NODE = 40, GIANT_INCLINATION = -22, GIANT_NODE = -35;

    public static ResourceLocation id(String speed) { return CelestialLab.id("orbits_" + speed); }

    static SkyImage.Builder pixel(String texture, float size) {
        return SkyImage.of(TEX + texture).size(size).filter(SkyImage.Filter.PIXEL).disc(.97f).daylight(.5f);
    }

    /** The path of an orbit as a faint great-circle arc around its pole (azimuth = node, elevation = -inclination). */
    static Nebula path(float node, float inclination, int argb) {
        return Nebula.arc(node, -inclination, 90, .25f).spectrum(argb & 0x00ffffff, argb, argb & 0x00ffffff)
            .blend(SkyBlend.LUMINOUS).density(.5f).daylight(.9f).horizon(0).order(90).build();
    }

    static void register(String name, float speed) {
        ResourceLocation id = id(name);
        Effects.register(id, new Effects.Definition(CelestialLab.HOLD.duration(), 4, 0xffa0d0ff, Effects.Shape.NONE,
            Effects.Material.NONE, null, null).withRange(1024));
        Effects.timeline(id, CelestialLab.HOLD);
        SkyImage amber = pixel("px_amber_moon.png", 7).id("amber")
            .motion(SkyMotion.orbit(AMBER_PERIOD).inclination(AMBER_INCLINATION).node(AMBER_NODE).phase(-20).speed(speed).build())
            .emission(Emission.builder().coreWidth(.95f).halo(0xffffe0a0, 0xffff9040, .5f, .5f)
                .across(CelestialGarden.SOFT_RIM).body(1).build())
            .build();
        SkyMotion giantOrbit = SkyMotion.orbit(GIANT_PERIOD).inclination(GIANT_INCLINATION).node(GIANT_NODE).phase(15).speed(speed).build();
        SkyImage giant = pixel("px_giant.png", 18).id("giant").order(300).motion(giantOrbit).build();
        SkyMotion onGiant = SkyMotion.follow(SkyAnchor.object("giant")).build();
        SkyImage ringBack = SkyImage.of(TEX + "px_giant_ring_back.png").size(36).filter(SkyImage.Filter.PIXEL).roll(-14)
            .daylight(.5f).order(298).motion(onGiant).build();
        SkyImage ringFront = SkyImage.of(TEX + "px_giant_ring_front.png").size(36).filter(SkyImage.Filter.PIXEL).roll(-14)
            .daylight(.5f).order(302).motion(onGiant).build();
        SkyImage moonlet = pixel("px_rose_moon.png", 3.2f)
            .motion(SkyMotion.satellite(SkyAnchor.object("giant"), 16, MOONLET_PERIOD).inclination(70).speed(speed).build())
            .build();
        // A small constellation authored around azimuth 0, elevation 0 = the moon; offset to its upper right.
        StarField lyre = StarField.catalog()
            .star("a", 10, 6, -2.5f, 0xffd8f4ff).star("b", 14, 10, -1.6f, 0xffbfe8ff).star("c", 18, 7, -1.4f, 0xffffe0f0)
            .star("d", 15, 2, -1.2f, 0xffd8f4ff).star("e", 21, 12, -1f, 0xffbfe8ff)
            .constellation(0x7090c0ff, "a", "b", "c", "d", "a").constellation(0x7090c0ff, "c", "e")
            .square(true).size(2.4f).brightness(1.6f).motion(SkyMotion.follow(SkyAnchor.moon()).build()).build();
        Effects.images(id, amber, giant, ringBack, ringFront, moonlet);
        Effects.stars(id, lyre);
        Effects.nebulae(id, path(AMBER_NODE, AMBER_INCLINATION, 0x60ffd090), path(GIANT_NODE, GIANT_INCLINATION, 0x6090e0ff));
    }

    public static void register() {
        SPEEDS.forEach(CelestialOrbits::register);
    }
}
