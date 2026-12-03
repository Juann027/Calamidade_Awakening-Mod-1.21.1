package example.vfxsample.cosmos;

import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Celestial.Solid;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.SkyAnchor;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.SkyMotion;
import dev.calamidade_awakening.api.v1.Timeline;
import net.minecraft.resources.ResourceLocation;
import example.vfxsample.celestial.CelestialLab;
import java.util.ArrayList;
import java.util.List;

/**
 * Analytic celestial demos (VFX Sample 1.16.6, engine 0.16.9 Experimental), part of the one Celestial Laboratory
 * ({@link CelestialLab}): {@link Solid} bodies hosted by sky images ({@link SkyImage#body}) and by sun/moon replacements
 * ({@link Celestial}). This class only defines the effects and adds them to the shared catalog: category
 * {@code analytic} ({@code phases}, {@code pixel}, {@code planet}, {@code gasgiant}, {@code star}, {@code rings},
 * {@code system}, {@code hero}), {@code eclipse solid}, and the chunks of {@code /vfxsample celestial stress <n>} (n
 * mixed bodies rounded up to a multiple of 8, at most 96). Lifecycle, listing, stop and reset are the laboratory's.
 * Every body is analytic: no texture is shipped for these demos. The 1.16.6 path {@code /vfxsample cosmos <demo>} is an
 * alias ({@link CelestialLab#cosmosAlias()}).
 */
public final class CosmosLab {
    private CosmosLab() {}

    /** Stress chunks of eight bodies each (sky images are capped at eight per effect). */
    static final int STRESS_CHUNKS = 12;
    /** Sustained between 40 and 160: fades in over ~34 ticks and out over ~67 after a release. */
    static final Timeline HOLD = Timeline.builder(240).sustain(40, 160).build();

    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("vfxsample", "cosmos_" + name); }

    static ResourceLocation effect(String name) {
        ResourceLocation id = id(name);
        Effects.register(id, new Effects.Definition(HOLD.duration(), 4, 0xffa0c0ff, Effects.Shape.NONE,
            Effects.Material.NONE, null, null).withRange(1024));
        Effects.timeline(id, HOLD);
        return id;
    }

    private static final java.util.Map<String, String> SUMMARIES = java.util.Map.of(
        "phases", "a lamp and seven moons: phases from geometry; the calendar moon",
        "pixel", "the same bodies pixelated (top) and smooth (bottom)",
        "planet", "a terrain world lit by the game's sun: clouds, cities, atmosphere",
        "gasgiant", "a banded giant with storms, rings and two moons",
        "star", "the sun replaced by an analytic star with prominences and a corona",
        "rings", "ringed planets at 8, 28 and 65 degrees of tilt",
        "system", "one star shared by three planets (proximity light)",
        "hero", "one large detailed world and its moon");

    static void demo(String name, ResourceLocation... ids) {
        if (name.equals("eclipse"))
            CelestialLab.add(CelestialLab.Category.ECLIPSE, "solid", "an analytic dark body with a backlit atmosphere crossing an analytic star", ids);
        else CelestialLab.add(CelestialLab.Category.ANALYTIC, name, SUMMARIES.get(name), ids);
    }

    // ---------------------------------------------------------------- bodies

    public static Solid.Builder rockMoon() {
        return Solid.sphere().surface(Solid.Surface.ROCK).colors(0xffbcb6aa, 0xff6c665e, 0xff8e887e).scale(4).terminator(.12f);
    }

    public static Solid.Builder earth(SkyAnchor light) {
        return Solid.sphere().tilt(18).spin(1.5f).surface(Solid.Surface.TERRAIN)
            .colors(0xff1a3a7a, 0xff3f7a3a, 0xffb8a070, 0xfff0f0f0).sea(.55f).seed(7)
            .clouds(0xffffffff, .45f, 2.5f).glow(Solid.Glow.CITIES, 0xffffc070, 1.2f)
            .atmosphere(0xff6aa8ff, 0xffff8040, 1, .35f, .35f).light(light);
    }

    public static Solid.Builder giant(float tilt) {
        return Solid.ellipsoid(.9f).tilt(tilt).spin(4).surface(Solid.Surface.BANDS)
            .colors(0xffe0c090, 0xffa06838, 0xfff0e0c0, 0xff804020).bands(9).storms(.7f).activity(.4f)
            .rings(1.35f, 2.3f, 0xffd8c8a0, 0xff806850, .85f);
    }

    public static Solid.Builder star() {
        return Solid.sphere().selfLit().surface(Solid.Surface.STAR).colors(0xffffe0a0, 0xffff8020, 0xffffffff)
            .activity(.6f).flares(1).limb(.7f).pulse(.03f, 6);
    }

    public static Emission corona(int inner, int outer) {
        return Emission.builder().coreWidth(1).halo(inner, outer, .9f, 1.4f).body(1).build();
    }

    // ---------------------------------------------------------------- demos

    public static void register() {
        // Phases from geometry: one lamp, eight moons at growing angular distance from it.
        ResourceLocation phases = effect("phases");
        List<SkyImage> ph = new ArrayList<>();
        ph.add(SkyImage.body(star().pulse(0, 1).flares(0).build()).id("lamp").direction(0, 22).size(5)
            .emission(corona(0xffffe8b0, 0xffff9040)).build());
        for (int i = 0; i < 7; i++) {
            float az = 22 + i * 21;
            ph.add(SkyImage.body(rockMoon().light(SkyAnchor.object("lamp")).build()).direction(i % 2 == 0 ? az : -az, 22).size(7).build());
        }
        Effects.images(phases, ph.toArray(SkyImage[]::new));
        Effects.celestial(phases, Celestial.moon().solid(rockMoon().moonPhaseLight().build()).size(26).build());
        demo("phases", phases);

        // Pixelated (top) and smooth (bottom) styles of the same bodies.
        ResourceLocation pixel = effect("pixel");
        Solid[] smooth = {rockMoon().light(40, 25).build(), earth(SkyAnchor.sun()).light(60, 20).build(),
            Solid.cube().tilt(25).rotation(30).spin(6).surface(Solid.Surface.ROCK).colors(0xff8c6c50, 0xff4c3a2c).light(50, 40).build()};
        Solid[] pix = {rockMoon().light(40, 25).pixels(24).toon(3).build(),
            earth(SkyAnchor.sun()).light(60, 20).pixels(28).toon(4).build(),
            Solid.cube().tilt(25).rotation(30).spin(6).pixels(16).surface(Solid.Surface.TERRAIN)
                .colors(0xff3060c0, 0xff50a040, 0xff907050, 0xffffffff).light(50, 40).build()};
        List<SkyImage> px = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            px.add(SkyImage.body(pix[i]).direction(-30 + i * 30, 48).size(16).filter(SkyImage.Filter.PIXEL).build());
            px.add(SkyImage.body(smooth[i]).direction(-30 + i * 30, 26).size(16).build());
        }
        Effects.images(pixel, px.toArray(SkyImage[]::new));
        demo("pixel", pixel);

        // A terrain world lit by the game's sun (its phase follows the time of day).
        ResourceLocation planet = effect("planet");
        Effects.images(planet, SkyImage.body(earth(SkyAnchor.sun()).priority(80).build()).direction(30, 35).size(34).build());
        demo("planet", planet);

        // A banded giant with rings and two moons, all lit by the sun.
        ResourceLocation gas = effect("gasgiant");
        Effects.images(gas,
            SkyImage.body(giant(22).light(SkyAnchor.sun()).priority(80).build()).id("giant").direction(-40, 32).size(26).build(),
            SkyImage.body(rockMoon().light(SkyAnchor.sun()).build()).size(3.2f)
                .motion(SkyMotion.satellite(SkyAnchor.object("giant"), 30, 1200).inclination(68).build()).build(),
            SkyImage.body(Solid.sphere().surface(Solid.Surface.ROCK).colors(0xffd8c090, 0xff8a6a40).light(SkyAnchor.sun()).build())
                .size(2.2f).motion(SkyMotion.satellite(SkyAnchor.object("giant"), 40, 2000).inclination(74).phase(120).build()).build());
        demo("gasgiant", gas);

        // The sun replaced by an analytic star (corona from the Emission API).
        ResourceLocation star = effect("star");
        Effects.celestial(star, Celestial.sun().solid(star().build()).size(36)
            .emission(Emission.builder().coreWidth(1).halo(0xffffd090, 0xffff6020, 1.1f, 1.8f).body(1).build()).build());
        demo("star", star);

        // Rings seen at three tilts.
        ResourceLocation rings = effect("rings");
        Effects.images(rings,
            SkyImage.body(giant(8).light(80, 30).build()).direction(-45, 35).size(14).build(),
            SkyImage.body(giant(28).light(80, 30).colors(0xffc0d8f0, 0xff6080a0, 0xffe8f0ff, 0xff304868).build()).direction(0, 35).size(14).build(),
            SkyImage.body(giant(65).light(80, 30).colors(0xfff0d0d0, 0xffa06060, 0xffffe8e0, 0xff603030).build()).direction(45, 35).size(14).build());
        demo("rings", rings);

        // A dark body with a backlit atmosphere crossing a replaced star, fixed high in the south.
        ResourceLocation eclipse = effect("eclipse");
        Effects.celestial(eclipse, Celestial.sun().solid(star().flares(.6f).build()).fixed(0, 45).size(24)
            .emission(corona(0xffffd090, 0xffff6020)).build());
        Effects.images(eclipse, SkyImage.body(Solid.sphere().colors(0xff141414).ambient(.01f)
                .atmosphere(0xff80b0ff, 0xffff6020, 1.2f, .3f, .3f).light(SkyAnchor.sun()).build())
            .size(13).motion(SkyMotion.satellite(SkyAnchor.sun(), 9, 900).inclination(86).build()).build());
        demo("eclipse", eclipse);

        // One star, three planets on circles around it; light from the star's side (proximity 1).
        ResourceLocation system = effect("system");
        SkyAnchor sun = SkyAnchor.object("primary");
        Effects.images(system,
            SkyImage.body(star().colors(0xffd0e0ff, 0xff6090ff, 0xffffffff).build()).id("primary").direction(-10, 40).size(9)
                .emission(corona(0xffc0d8ff, 0xff4060ff)).build(),
            SkyImage.body(Solid.sphere().surface(Solid.Surface.ROCK).colors(0xffc08060, 0xff604030).light(sun).proximity(1).build())
                .size(3).motion(SkyMotion.satellite(sun, 12, 700).inclination(20).build()).build(),
            SkyImage.body(earth(sun).proximity(1).build()).size(5)
                .motion(SkyMotion.satellite(sun, 22, 1500).inclination(15).phase(140).build()).build(),
            SkyImage.body(giant(18).rings(1.4f, 2.1f, 0xffd8c8a0, 0xff806850, .7f).light(sun).proximity(1).build()).size(7)
                .motion(SkyMotion.satellite(sun, 34, 2600).inclination(25).phase(260).build()).build());
        demo("system", system);

        // The showcase: a large world and its moon at full detail, high priority.
        ResourceLocation hero = effect("hero");
        Effects.images(hero,
            SkyImage.body(earth(SkyAnchor.sun()).priority(100).build()).id("hero").direction(20, 30).size(60).build(),
            SkyImage.body(rockMoon().light(SkyAnchor.sun()).priority(90).build()).size(9)
                .motion(SkyMotion.satellite(SkyAnchor.object("hero"), 46, 2400).inclination(12).build()).build());
        demo("hero", hero);

        // Stress chunks (/vfxsample celestial stress <n>): eight mixed bodies each, on a grid of directions, sizes 3..9, priorities 10..80.
        List<ResourceLocation> stress = new ArrayList<>();
        for (int c = 0; c < STRESS_CHUNKS; c++) {
            ResourceLocation chunk = effect("stress_" + c);
            List<SkyImage> list = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                int k = c * 8 + i;
                float az = -165 + (k % 12) * 30, el = 12 + (k / 12) * 9;
                Solid s = switch (k % 4) {
                    case 0 -> rockMoon().light(SkyAnchor.sun()).priority(10 + k % 7 * 10).build();
                    case 1 -> earth(SkyAnchor.sun()).priority(10 + k % 7 * 10).build();
                    case 2 -> giant(10 + k % 5 * 12).light(SkyAnchor.sun()).priority(10 + k % 7 * 10).build();
                    default -> Solid.cube().tilt(20).rotation(k * 17).spin(5).surface(Solid.Surface.ROCK)
                        .colors(0xff8c6c50, 0xff4c3a2c).light(SkyAnchor.sun()).priority(10 + k % 7 * 10).build();
                };
                list.add(SkyImage.body(s).direction(az, el).size(3 + k % 4 * 2).build());
            }
            Effects.images(chunk, list.toArray(SkyImage[]::new));
            stress.add(chunk);
        }
        CelestialLab.stressChunks(stress);
    }
}
