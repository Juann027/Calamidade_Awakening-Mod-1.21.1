package example.vfxsample.celestial;

import dev.calamidade_awakening.api.v1.Atmosphere;
import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Nebula;
import dev.calamidade_awakening.api.v1.Sky;
import dev.calamidade_awakening.api.v1.SkyBlend;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.StarField;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Celestial Garden (VFX Sample 1.15.3, engine 0.16.2): one cohesive "Vanilla++" sky — Minecraft's own square,
 * pixel-art celestial look, enhanced with the luminosity, colors, halos, slow motion and phenomena of the magical skies
 * of modded Minecraft (Botania's Garden of Glass is the mood reference): a square rose-gold sun and a square lavender
 * moon with glowing halos, pixel planets (a ringed giant, a dark world with a cyan rim, three small moons), colored
 * pixel sparkles, square tinted star layers turning at different speeds, a faint rainbow arc, three luminous ribbons, a
 * gentle aurora and a subtle tint. Everything is original ({@code scripts/make_garden_textures.py}) and built only from
 * the public sky API: no shader of its own.
 *
 * <p>This is one demonstration, not a required style: the same API draws round painted bodies
 * ({@link CelestialLuminosity}) or any other silhouette an addon paints. What it shows: solid bodies hide the stars
 * behind them (images by default, the sun and moon with {@link Celestial.Builder#surface surface(1)}), light is
 * independent from opacity (halos and rims around solid pixel bodies, sparkles that are light only), crisp pixels at any
 * size ({@link SkyImage.Filter#PIXEL}), slow motion on the instance clock ({@link SkyImage.Builder#drift},
 * {@link SkyImage.Builder#spin}, star field spin) and composition by draw order (ring back 298, giant 300, ring front 302).
 *
 * <p>{@code /vfxsample celestial garden}; {@code /vfxsample celestial stop} fades it out. Best at night; the planets stay
 * faintly visible by day ({@code daylight(.55f)}).
 */
public final class CelestialGarden {
    private CelestialGarden() {}

    public static final ResourceLocation ID = CelestialLab.id("garden");
    /** Companion effect started with the garden: the sparkles (an effect holds at most 8 images). */
    public static final ResourceLocation STARS_ID = CelestialLab.id("garden_stars");
    static final String TEX = "vfxsample:textures/sky/garden/";

    /** Long sustain; "pulse" loops inside it (one sparkle breathes). Spin and drift use the real age, not the loop. */
    static final Timeline TIMELINE = Timeline.builder(480)
        .track("pulse", keyframe(0, 1f), keyframe(60, 1f), keyframe(120, 1.35f, Timeline.Easing.EASE_IN_OUT),
            keyframe(180, .85f, Timeline.Easing.EASE_IN_OUT), keyframe(240, 1.2f, Timeline.Easing.EASE_IN_OUT),
            keyframe(300, 1f, Timeline.Easing.EASE_IN_OUT), keyframe(480, 1f))
        .sustain(60, 300).build();

    // ------------------------------------------------------------------ square stars: three tinted layers, three speeds

    static final StarField STARS_WHITE = StarField.random(1503, 1500).magnitudes(-1, 6.5f).twinkle(.3f, .8f).square(true)
        .colors(0xfffff8f0, 0xffe8f0ff, 0xfffff0d8).build();
    static final StarField STARS_CYAN = StarField.random(1504, 520).magnitudes(0, 6).twinkle(.4f, 1.2f).square(true)
        .colors(0xff90f4ff, 0xffb8fff4).spin(.025f).build();
    static final StarField STARS_ROSE = StarField.random(1505, 420).magnitudes(0, 6).twinkle(.4f, .9f).square(true)
        .colors(0xffffc0d8, 0xffffd8b0).spin(-.018f).build();

    // ------------------------------------------------------------------ nebulae, arcs and ribbons

    static final Nebula VEIL_ROSE = Nebula.cloud(-110, 40, 26).colors(0x90ff8ccf, 0x305040b0).density(.45f)
        .blend(SkyBlend.LUMINOUS).brightness(.7f).seed(21).build();
    static final Nebula VEIL_TEAL = Nebula.cloud(70, 28, 22).colors(0x8070f0e0, 0x30305090).density(.4f)
        .blend(SkyBlend.LUMINOUS).brightness(.6f).seed(22).build();
    /** A faint rainbow arc rising over the north-east horizon (a ring centered below it). */
    static final Nebula RAINBOW = Nebula.arc(150, -28, 64, 3.4f)
        .spectrum(0x90ff6f8f, 0x90ffb46a, 0x90fff27a, 0x9079f0a0, 0x9070b8ff, 0x90b98cff)
        .blend(SkyBlend.LUMINOUS).density(.75f).daylight(.35f).horizon(2).order(120).build();
    /** Three luminous ribbons (white, rose, mint) tilted across the sky, slowly turning at three speeds. */
    static final Nebula RIBBON_WHITE = ribbon(20, -38, .6f, 0xb0f8f4ff, 31, .35f);
    static final Nebula RIBBON_ROSE = ribbon(200, -46, .5f, 0xa0ff8fa8, 32, .12f);
    static final Nebula RIBBON_MINT = ribbon(-80, -30, .45f, 0xa080ffc0, 33, -.6f);

    static Nebula ribbon(double azimuth, double elevation, float width, int argb, long seed, float spin) {
        return Nebula.arc(azimuth, elevation, 74, width).spectrum(argb & 0x00ffffff, argb, argb & 0x00ffffff)
            .wisps(.55f).detail(5).seed(seed).spin(spin).blend(SkyBlend.LUMINOUS).density(.7f).daylight(.8f)
            .order(130).build();
    }

    // ------------------------------------------------------------------ pixel planets (images: solid, crisp pixels)

    /** Radial profiles (Emission.across on a round body): light on the limb only, the middle keeps its own colors. */
    static final Trail.Curve RIM = Trail.Curve.points(1, .2f, 0, 0, 0, .2f, 1);
    static final Trail.Curve SOFT_RIM = Trail.Curve.points(1, .45f, .1f, 0, .1f, .45f, 1);

    static SkyImage.Builder pixel(String texture, double azimuth, double elevation, float size) {
        return SkyImage.of(TEX + texture).direction(azimuth, elevation).size(size).filter(SkyImage.Filter.PIXEL)
            .disc(.97f).daylight(.55f);
    }

    static final float RING_ROLL = -14, GIANT_SIZE = 24, DRIFT = .03f;
    static final SkyImage RING_BACK = SkyImage.of(TEX + "px_giant_ring_back.png").direction(135, 36).size(GIANT_SIZE * 2)
        .filter(SkyImage.Filter.PIXEL).roll(RING_ROLL).drift(DRIFT).daylight(.55f).order(298).build();
    static final SkyImage GIANT = pixel("px_giant.png", 135, 36, GIANT_SIZE).roll(RING_ROLL).drift(DRIFT).order(300)
        // A thin teal atmosphere: no core, a halo hugging the limb.
        .emission(Emission.builder().coreWidth(.95f).halo(0xffa8fff0, 0xff5070d0, .7f, .16f).across(SOFT_RIM).body(1).build())
        .build();
    static final SkyImage RING_FRONT = SkyImage.of(TEX + "px_giant_ring_front.png").direction(135, 36).size(GIANT_SIZE * 2)
        .filter(SkyImage.Filter.PIXEL).roll(RING_ROLL).drift(DRIFT).daylight(.55f).order(302).build();
    /** A dark world with a bright cyan atmospheric rim: the body stays dark and solid, the rim glows. */
    static final SkyImage DARK_WORLD = pixel("px_dark_planet.png", -62, 52, 13).spin(.4f)
        .emission(Emission.builder().coreWidth(.95f).halo(0xff8ff6ff, 0xff4a50ff, 1.8f, .3f).across(RIM).whiteHot(.15f).body(1).build())
        .build();
    static final SkyImage ROSE_MOON = pixel("px_rose_moon.png", -18, 21, 8.5f).drift(-.02f)
        .emission(Emission.builder().coreWidth(.95f).halo(0xffffc8dc, 0xffb070c0, .45f, .45f).across(SOFT_RIM).body(1).build())
        .build();
    static final SkyImage AMBER_MOON = pixel("px_amber_moon.png", 55, 63, 5.5f).drift(.05f).build();
    static final SkyImage FROST_MOON = pixel("px_frost_moon.png", 205, 24, 3.6f).daylight(.7f).build();

    // ------------------------------------------------------------------ pixel sparkles (surface 0: light only)

    static SkyImage sparkle(double azimuth, double elevation, float size, int tint, Emission emission) {
        return SkyImage.of(TEX + "px_sparkle.png").direction(azimuth, elevation).size(size).filter(SkyImage.Filter.PIXEL)
            .tint(tint).disc(.35f).surface(0).daylight(.9f).emission(emission).order(310).build();
    }

    static final SkyImage NEON_ROSE = sparkle(-140, 58, 2.6f, 0xffff7fd8, Emission.builder().core(0xffff4fc8, 1.6f)
        .coreWidth(.5f).halo(0xffff4fc8, 0xff7020c0, 1.1f, 2.2f).whiteHot(0).body(1.3f).mask(Emission.Mask.NONE)
        .track(Emission.Param.GAIN, "pulse").build());
    static final SkyImage NEON_CYAN = sparkle(100, 47, 2.1f, 0xff7ff6ff, Emission.builder().core(0xff40f0ff, 1.6f)
        .coreWidth(.5f).halo(0xff40f0ff, 0xff2050ff, 1, 2).whiteHot(0).body(1.3f).mask(Emission.Mask.NONE).build());
    static final SkyImage GOLD_STAR = sparkle(-35, 70, 3, 0xfffff0b0, Emission.builder().core(0xffffffff, 1.4f)
        .coreWidth(.4f).halo(0xffffe090, 0xffff8030, .9f, 2).whiteHot(.5f).body(1.3f).mask(Emission.Mask.NONE).build());

    // ------------------------------------------------------------------ the sun and the moon (square, pixel art)

    /** A square rose-gold pixel sun (vanilla layout): solid surface (hides the stars at dusk), a warm round halo. */
    static final Celestial SUN = Celestial.sun().texture(TEX + "px_sun.png").size(40).disc(.5f).surface(1)
        .emission(Emission.builder().core(0xfffff0d0, .6f).coreWidth(.6f).halo(0xffffb070, 0xffff5a8a, 1, 1.5f)
            .body(1.15f).whiteHot(.3f).mask(Emission.Mask.NONE).build())
        .build();
    /** A square lavender pixel moon with vanilla phases (4 × 2 sheet), solid, with a soft violet glow around it. */
    static final Celestial MOON = Celestial.moon().texture(TEX + "px_moon_phases.png").size(30).disc(.5f).surface(1)
        .emission(Emission.builder().coreWidth(.95f).halo(0xffd8c8ff, 0xff7a5ad0, .6f, .8f).across(SOFT_RIM).body(1).build())
        .build();

    // ------------------------------------------------------------------ aurora and a subtle tint

    static final Sky AURORA = Sky.aurora().direction(-160, 16).size(110).color(0xff7dffd4, 0xffb48cff).intensity(.55f).build();
    static final Atmosphere TINT = Atmosphere.builder().sky(0xff3b3080, 0xffd0a0d0, .14f).build();

    public static void register() {
        Effects.register(ID, new Effects.Definition(TIMELINE.duration(), 4, 0xffd0a0ff, Effects.Shape.NONE,
            Effects.Material.NONE, null, null).withRange(1024));
        Effects.timeline(ID, TIMELINE);
        Effects.atmosphere(ID, TINT);
        Effects.sky(ID, AURORA);
        Effects.stars(ID, STARS_WHITE, STARS_CYAN, STARS_ROSE);
        Effects.nebulae(ID, VEIL_ROSE, VEIL_TEAL, RAINBOW, RIBBON_WHITE, RIBBON_ROSE, RIBBON_MINT);
        Effects.images(ID, RING_BACK, GIANT, RING_FRONT, DARK_WORLD, ROSE_MOON, AMBER_MOON, FROST_MOON);
        Effects.celestial(ID, SUN, MOON);
        Effects.register(STARS_ID, new Effects.Definition(TIMELINE.duration(), 4, 0xffff80d0, Effects.Shape.NONE,
            Effects.Material.NONE, null, null).withRange(1024));
        Effects.timeline(STARS_ID, TIMELINE);
        Effects.images(STARS_ID, NEON_ROSE, NEON_CYAN, GOLD_STAR);
    }
}
