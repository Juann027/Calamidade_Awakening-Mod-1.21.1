# Recipe 30 — Celestial overrides (Celestial API, 0.16.1)

**Goal.** Hide or replace the vanilla sun and moon independently, at the stage where the game draws them, for an
effect, a boss phase, a global event or a whole dimension, and bring them back smoothly. Chapter:
[CELESTIAL-0.16.1.md](../../systems/CELESTIAL.md#part-1--celestial-0161--independent-sun-and-moon-overrides-experimental).

| | |
|---|---|
| Test in game | `/vfxsample celestial example sun`, `example boss`; the lab: `/vfxsample celestial vanilla|hide_sun|hide_moon|hide_both|replace_sun|replace_moon|big|phases|animated|orbit|emissive|transition|eclipse|backdrop|dramatic`, `stop` (fade back), `reset`; the test dimension: `/vfxsample dimension`, `/vfxsample sky celestial`, `sky celestial_void`. F7 sky page shows the `Sun and moon` line. |
| Files | `examples/vfx-sample/src/main/java/example/vfxsample/celestial/examples/*.java` (below) and `celestial/CelestialLab.java`; textures in `examples/vfx-sample/src/main/resources/assets/vfxsample/textures/sky/celestial/` (`scripts/make_celestial_textures.py`) |
| Uses | `Effects.celestial`, `Celestial.sun()/moon()/hidden()/vanilla()`, `texture`, `size`, `smooth`, `weather`, `emission`, `blend(ALPHA)`, `phases`, `fixed`, `priority`, `weightPhase`, `SkyProfile.StateBuilder.celestial` |
| Cost | none without an override; one quad per drawn replacement (≤ 4 per frame) at the vanilla sky stage; no post pass |

Rules of thumb:

- Lay textures out like vanilla for a drop-in look (disc in the middle half; a 4 × 2 sheet for moon phases) and keep
  the default size; enlarge with `size(degrees)`.
- Pixel art: leave `smooth(false)` (nearest, like vanilla); painted, high-resolution textures: `smooth(true)`.
- Boss fight: put the override on the phase's effect with a `weightPhase`; the envelope fades it out when the effect
  ends — never restore by hand.
- Use `priority` only to settle real conflicts (boss over dimension profile); a priority-100 `Celestial.vanilla(...)`
  restores the vanilla bodies over everything.
- A third sun is a `SkyImage`, not an override.

## 1. Replaced sun on an effect (global event ready)

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/celestial/examples/ReplacedSun.java -->
```java
package example.vfxsample.celestial.examples;

import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Timeline;
import net.minecraft.resources.ResourceLocation;

/**
 * Compiled example (docs/CELESTIAL-0.16.1.md): a sustained effect that replaces the vanilla sun with a dramatic ember
 * sun on the vanilla orbit, with an analytic halo, and restores it smoothly on release. Start it with
 * {@code Effects.start(ID, level, position)} (or as a {@code WorldEvents} global event) and call {@code release()} to
 * bring the vanilla sun back with the effect's envelope.
 */
public final class ReplacedSun {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "celestial_example_sun");

    /** The override itself: texture, 40 degrees, a warm core and a red halo, unaffected by half of the rain. */
    public static final Celestial EMBER_SUN = Celestial.sun()
        .texture("vfxsample:textures/sky/celestial/ember_sun.png").smooth(true)
        .size(40)
        .weather(.5f)
        .emission(Emission.builder()
            .core(0xffffe0b0, 1.4f).coreWidth(.35f)
            .halo(0xffff6030, 0xff801000, 1.1f, 1.6f)
            .body(1)
            .build())
        .build();

    private ReplacedSun() {}

    public static void register() {
        Effects.register(ID, new Effects.Definition(240, 4, 0xffff6030, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1024));
        // Sustained between ticks 40 and 160; release() plays the exit (the envelope fades the override out).
        Effects.timeline(ID, Timeline.builder(240).sustain(40, 160).build());
        Effects.celestial(ID, EMBER_SUN);
    }
}
```

## 2. Boss phase: void moon

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/celestial/examples/BossNight.java -->
```java
package example.vfxsample.celestial.examples;

import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Timeline;
import net.minecraft.resources.ResourceLocation;

/**
 * Compiled example (docs/CELESTIAL-0.16.1.md): the override a boss phase starts. The vanilla moon fades out during the
 * phase "rise" and a black void moon takes its place, covering the sky behind it ({@link Celestial.Blend#ALPHA}),
 * with priority 50 so it wins over a dimension profile or ambient effects. Use the ID as an enter effect of a boss
 * phase ({@code Boss.phase(...).enter(BossNight.ID)}), or start it directly; when the phase ends and the instance is
 * released or expires, the vanilla moon comes back with the envelope.
 */
public final class BossNight {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "celestial_example_boss");

    static final Timeline TIMELINE = Timeline.builder(240)
        .phase("rise", 0, 240, 40, 40)
        .sustain(40, 160)
        .build();

    private BossNight() {}

    public static void register() {
        Effects.register(ID, new Effects.Definition(240, 4, 0xff6080ff, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1024).withPriority(Effects.Priority.HERO));
        Effects.timeline(ID, TIMELINE);
        Effects.celestial(ID,
            Celestial.moon().texture("vfxsample:textures/sky/celestial/void_moon.png").smooth(true).staticPhase()
                .size(30).blend(Celestial.Blend.ALPHA).weather(0).priority(50).weightPhase("rise").build());
    }
}
```

## 3. Dimension-specific bodies (profile states)

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/celestial/examples/ProfileBodies.java -->
```java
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
```
