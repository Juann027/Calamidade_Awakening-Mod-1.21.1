# Celestial 0.16.1 — independent sun and moon overrides (experimental)

> 0.16.2 refines this API (smooth filtering by default, `surface`, `order`, `SkySilhouette.DISC`): see
> [SKY-0.16.2.md](SKY-0.16.2.md).

Engine **0.16.1 Experimental**, hotfix part B; VFX Sample **1.15.2**. Branch `claude/elegant-davinci-pe8a54`.

The `Celestial` API lets an addon keep, hide or replace the vanilla sun and moon **independently**, at the stage where
the game really draws them. A hidden body is never drawn; a replacement takes its place inside the vanilla sky
renderer, under the vanilla stars, clouds, weather and terrain, with the vanilla sky gradient and sunrise untouched.
Behavioral reference: Stellara (CurseForge). No code or asset of it is used and it is not a dependency.

## 1. The problem

Before 0.16.1 the engine had two indirect ways to get rid of a vanilla body:

- **Sky pass subtraction** (`SkyFrame`, `sky.fsh` `removeVanilla`): the game adds the sun with `SRC_ALPHA, ONE`; the
  post pass subtracted the same texels at the same quad. Where the sum had saturated at 1 (the sun's core) the sky
  under it was lost and had to be estimated, so silhouettes could remain, and the cost was a full-screen pass.
- **Backdrop covering** (`BackdropFrame`): an opaque background drawn at `AFTER_SKY` covers everything, then may
  redraw the vanilla bodies on top. That replaces the whole sky, not one body.

Neither controls one body at the original stage. NeoForge 21.1 offers no event to skip only the sun or the moon: the
only hook, `IDimensionSpecialEffectsExtension.renderSky` returning true, cancels the whole sky (checked with javap).

## 2. Architecture

### 2.1 The vanilla stage (mixin)

`LevelRenderer.renderSky(Matrix4f, Matrix4f, float, Camera, boolean, Runnable)` in Minecraft 1.21.1 / NeoForge
21.1.267 issues, in the NORMAL sky, three `BufferUploader.drawWithShader(MeshData)` calls (javap: bytecode offsets
531, 760, 956): ordinal 0 the sunrise fan, **ordinal 1 the sun quad**, **ordinal 2 the moon quad**. The stars are a
`VertexBuffer` drawn after them.

`dev.calamidade_awakening.mixin.LevelRendererCelestialMixin` (client-only, the engine's only mixin, config
`calamidade_awakening.mixins.json`, declared in `neoforge.mods.toml`):

| Injection | What it does |
|---|---|
| `@Inject(HEAD)` on `renderSky` | Stores the frame's camera rotation and projection (copied, no allocation). |
| `@WrapOperation` on ordinal 1 | Sun: draws the vanilla quad with its alpha multiplied by the vanilla share (`RenderSystem` shader color, restored), or skips it and releases its `MeshData`; then draws the sun replacements. |
| `@WrapOperation` on ordinal 2 | Moon: the same. |

Nothing is cancelled and nothing else in `renderSky` changes: sky gradient, sunrise fan, stars (drawn after the
moon, as in vanilla), the dark lower hemisphere, fog setup, dimension behavior. `@WrapOperation` (MixinExtras, bundled
with NeoForge) chains with other mods that wrap the same calls, unlike `@Redirect` or `@Overwrite`. Every injector has
`require = 0` and the config is `required: false`: if another mod removes the calls, the game keeps running and the
engine detects it (section 2.3). `CelestialStage` is the only bridge from the mixin into the engine; an exception
there disables the overrides for the session and the vanilla body is drawn unchanged.

### 2.2 Drawing a replacement

`CelestialFrame` resolves the frame's overrides once (on first use, after `RenderFrameEvent.Pre`) and draws each
replacement with the engine core shader `calamidade_awakening:celestial` (`shaders/core/celestial.{json,vsh,fsh}`):
one static unit quad, uploaded once, whose model-view matrix is `camera rotation × body frame` built on the CPU into a
reused `Matrix4f`. On the vanilla orbit the body frame is the game's own (`Ry(-90)·Rx(timeOfDay·360)`, quad at
±100 blocks), so a vanilla-layout texture lands exactly where the vanilla quad was. Textures come from the game's
`TextureManager` (the same cache as the vanilla bodies), filtered nearest like vanilla unless `.smooth(true)`.

The fragment output is premultiplied for `ONE, ONE_MINUS_SRC_ALPHA`: `rgb` is light added to the sky, `a` how much
of the sky behind it is covered. `Blend.ADDITIVE` (default) covers nothing, exactly like the vanilla bodies (texel
`rgb × alpha × tint`); `Blend.ALPHA` covers by the texture alpha (dark or opaque moons). After drawing, the vanilla
render state of `renderSky` is put back (blend `SRC_ALPHA, ONE, ONE, ZERO`, shader color, texture unit 0).

### 2.3 Who draws, per frame

| Situation | What happens |
|---|---|
| NORMAL sky, vanilla path reaches the bodies | **Stage**: the mixin handles both bodies. The sky pass subtracts nothing (`CelestialFrame.handledAtStage()`); hiding layers and the profile's `vanillaSun(false)` are also applied at the draw. |
| Profile state with `vanillaSky(false)` in a `ProfileSkyEffects` dimension | **Engine sky**: the game draws no sky; replacements are drawn at `AFTER_SKY`, before the backgrounds. |
| The vanilla path would have drawn the bodies but the mixin did not run (another mod replaced `renderSky`'s body) | **Degraded**: replacements at `AFTER_SKY`, hiding through the old sky-pass subtraction (counter `degraded`). |
| Dimension effects that override `renderSky`, a non-NORMAL sky (Nether, End), blindness, darkness, lava, powder snow, foggy biome or boss fog | **Foreign or blocked**: nothing is drawn. Fail-safe: the owner of the sky decides. |

### 2.4 Other renderers and shaderpacks

- **Third-party sky renderers** that override `DimensionSpecialEffects.renderSky` own the sky: the engine draws no
  replacement there and does not subtract anything.
- **Mods that `@Overwrite` or `@Redirect` `renderSky`** remove the wrapped calls; the engine falls back to the degraded
  path (replacements after the sky, subtraction for hiding), which is the 0.14 behavior plus replacements.
- **Shaderpacks (Iris/Oculus)**: the vanilla sky stage still runs, so `HIDDEN` works (the quad is not drawn). A
  replacement uses the engine's core shader inside that stage; a pack that replaces the sky program or composites the
  sky differently may tint, ignore or reposition it. Not validated with a shaderpack in this phase.

## 3. API (actual signatures)

```java
// dev.calamidade_awakening.api.v1
public final class Celestial {
    public static final int MAX_PER_EFFECT = 4, MAX_DRAWN = 2;
    public static final float VANILLA_SUN_SIZE = 33.398488f, VANILLA_MOON_SIZE = 22.619865f, MAX_SIZE = 120, MAX_INTENSITY = 16;
    public enum Body { SUN, MOON }
    public enum Mode { VANILLA, HIDDEN, REPLACE }
    public enum Orbit { VANILLA, CUSTOM, FIXED }
    public enum Phases { VANILLA, CUSTOM, STATIC }
    public enum Blend { ADDITIVE, ALPHA }
    public enum Param { WEIGHT, SIZE, OPACITY, INTENSITY, ROTATION, ORBIT, AZIMUTH, ELEVATION, FRAME }
    public record State(float weight, float size, float opacity, float intensity, float rotation, float orbit,
                        float azimuth, float elevation, float frame) {}
    public static Builder sun();
    public static Builder moon();
    public static Builder hidden(Body body);
    public static Builder vanilla(Body body);
    public State sample(Timeline.Sampler timeline, float envelope);
    public void validate(Timeline timeline);
    // accessors: body(), mode(), texture(), size(), aspect(), color(), opacity(), intensity(), rotation(), spin(),
    // weather(), disc(), frames(), fps(), blendFrames(), smooth(), orbit(), period(), offset(), inclination(),
    // fixedAzimuth(), fixedElevation(), phases(), columns(), rows(), blend(), emission(), priority(), track(Param),
    // tracks(), weightPhase(), animated()

    public static final class Builder {
        Builder hidden();                         Builder vanilla();
        Builder texture(String location);         // "ns:textures/....png", switches to REPLACE
        Builder size(float degrees);              // full width of the quad (default: the vanilla quad)
        Builder aspect(float widthOverHeight);    Builder color(int argb);
        Builder opacity(float value);             Builder intensity(float linear);
        Builder rotation(float degrees);          Builder spin(float degreesPerSecond);
        Builder weather(float response);          // 1 = vanilla (gone in full rain), 0 = shines through storms
        Builder disc(float fraction);             // visible disc radius inside the texture (0.5)
        Builder frames(int count, float fps);     Builder blendFrames(boolean value);
        Builder smooth(boolean value);
        Builder vanillaOrbit();                   Builder orbit(float periodTicks, float offsetDegrees);
        Builder inclination(float degrees);       Builder fixed(float azimuth, float elevation);
        Builder vanillaPhases();                  Builder phases(int columns, int rows);
        Builder staticPhase();                    Builder blend(Blend value);
        Builder emission(Emission value);         Builder priority(int value);   // 0..100
        Builder track(Param param, String track); Builder weightPhase(String phase);
        Celestial build();
    }
}

// Effects
public static void celestial(ResourceLocation id, Celestial... overrides);
// SkyProfile.StateBuilder / SkyProfile.State
public StateBuilder celestial(Celestial... values);
public List<Celestial> celestial();
```

Defaults: a sun replacement is `VANILLA_SUN_SIZE` on the vanilla orbit, static, additive, rain response 1; a moon
replacement is `VANILLA_MOON_SIZE` with **vanilla phases** (a 4 × 2 sheet laid out like `moon_phases.png`). With the
vanilla layouts and sizes, a replacement PNG is a drop-in resource-pack-style swap — but per effect, per dimension and
animated, never a global texture replacement.

### Lunar phases

| Mode | Texture | Cell drawn |
|---|---|---|
| `vanillaPhases()` (moon default) | 4 × 2 sheet | the game's moon phase (0 full … 4 new … 7) |
| `phases(columns, rows)` | `columns × rows` sheet, 2..8 cells | phase `p` → cell `p × cells / 8` (row-major) |
| `staticPhase()` (sun default) | one image | always the whole texture |

A phase sheet cannot also be an animated sheet; use `staticPhase()` with `frames(n, fps)` for an animated moon.

### Orbits

| Orbit | Where |
|---|---|
| `vanillaOrbit()` (default) | the vanilla body's position, with the game's eased time of day; `Param.ORBIT` adds degrees along it |
| `orbit(period, offset)` + `inclination(deg)` | a great circle on the client's **day clock** (`getDayTime()`): one turn per `period` ticks, offset 0 = zenith at day time 6000, plane tilted about the east-west axis (toward the south when positive); the moon sits opposite |
| `fixed(azimuth, elevation)` | a fixed spot (`Sky.Direction.of` convention); `Param.AZIMUTH`/`ELEVATION` move it |

Appearance never changes the game: time, moon phase, daylight, sky light levels, mob spawning and weather stay vanilla.

### Emission

`.emission(Emission)` reuses the 0.16.1 Emission composition, measured radially from the disc center (`disc`):

| Emission parameter | On a celestial body |
|---|---|
| `core`, `coreWidth`, `coreFalloff` | core around the center (width = fraction of the disc radius) |
| `halo(inner, outer, intensity, spread)`, `haloFalloff` | analytic halo past the disc edge, `spread` in disc radii; the quad grows to hold it |
| `body` | the texture's own light |
| `whiteHot`, the hue-preserving tone | same as trails, beams and lights |
| `gradient` | first stop at the center, last stop at the end of the halo (radial) |
| `backdrop` | darkens the sky behind the disc |
| `mask` | `ALPHA`/`LUMINANCE` shape the core; `CHANNELS`: red core, green halo inside the texture, blue body |
| tracks (`track(Emission.Param…)`) | supported on effects; profiles are constant |
| **not used** | `along`, `across`, `offset`; **selective bloom** (`bloom`) is a trail-only buffer and is ignored here — the analytic halo is the diffusion |

Without an emission, the texture is drawn exactly like a vanilla body (no tone curve).

## 4. Dynamic control and precedence

Overrides come from **effects** (`Effects.celestial`, including effects started as `WorldEvents` global events and by
boss phases) and from **dimension profiles** (`SkyProfile.StateBuilder.celestial`). Each source's weight fades it:
effect envelope × range fade × `weightPhase` × `Param.WEIGHT`; profile transition weights (both states of a
transition). No new packet: overrides travel with the effect kind, the existing instance, world event and profile
sync, so late joining, persistent world events and per-dimension state work as for sky layers.

Precedence per body (`CelestialMath.PRECEDENCE`, deterministic):

1. higher `priority` (0..100);
2. source rank: global events, then HERO effects, then ordinary effects, then the dimension profile;
3. newer instance (world events: higher event priority, then newer).

The ordered overrides are **layered**: the first takes its weight of the body, the next its weight of what is left,
and so on; the vanilla body keeps the rest. `VANILLA` gives its share back to the vanilla body (a priority-100
`Celestial.vanilla(...)` restores the bodies over everything), `HIDDEN` to nothing, `REPLACE` to its texture. At most
`MAX_DRAWN` = 2 replacements per body are drawn (a crossfade). Consequences: a fading replacement and the vanilla body
always sum to one body — no gap, no flash, no duplicate; a full-weight winner leaves nothing for lower overrides.

Boss fight: put the override on an effect the phase starts (compiled example `BossNight`, priority 50, `weightPhase`);
when the phase effect is released or expires, the vanilla body fades back. Global event: start the effect with
`WorldEvents.start(..., Scope.SERVER, ...)` (compiled example `ReplacedSun`).

## 5. Composition

| With | Rule |
|---|---|
| Vanilla gradient, sunrise, stars, clouds, weather, fog | untouched (same stage; stars are still drawn after the moon, additively, as in vanilla) |
| `.vanillaSun(false)` / `.vanillaMoon(false)` (profiles) | unchanged contract: hides the vanilla body only — now at the draw instead of by subtraction; a replacement from any source is still drawn |
| `.vanillaSky(false)` | unchanged contract; replacements still drawn by the engine (after the sky) |
| Sky layers anchored on the sun or moon with `hidesVanilla` | hide the vanilla body (at the draw). A layer that paints its own body there (giant moon, planet…) also hides the replacement — no duplicate; an **ECLIPSE** keeps the replacement |
| Eclipse | on a replaced body (share ≥ 0.5) the eclipse paints no sun or moon of its own: its disk crosses and obscures the replacement (radius taken from the replacement's disc), corona and diamond ring included; a lunar eclipse darkens and reddens the replacement moon. Layers anchored on a replaced body follow the replacement's direction (custom orbit, fixed spot) |
| Backdrops | a background covers the replacement like it covers the vanilla body; with `vanillaSunMoon(true)` it redraws the vanilla share **and** the replacements on top (by its coverage at each body). The redraw never shows a vanilla body that was hidden or replaced, and the sky pass never subtracts a body that was not drawn |
| Star fields, nebulae, images (0.14) | drawn at `AFTER_SKY`, over the bodies as before; a replacement is part of the scene they cover |
| Atmosphere, lens distortion | apply to the replacement as to the vanilla body (it is in the scene the passes read) |
| Blindness, darkness, lava, powder snow, fog | nothing is drawn, like vanilla |
| Additional bodies | use `SkyImage` (0.14) or `Sky.body()`: a third sun is an image, not an override |

## 6. Performance

Opt-in. Without any override: one counter increment per body per frame in the stage, no list, no allocation, no
texture lookup, no draw, no post pass. With overrides: one resolution per frame (a few small records per active
override), one draw per drawn replacement (≤ 4 per frame), a static quad, textures from the vanilla cache, no upload
after the first use. The celestial lane has its own cap (`MAX_DRAWN` per body) and never competes with the effect,
pass, sky layer, light, trail or emission budgets — those budgets are unchanged. Hiding is now cheaper than before:
the sky pass is no longer queued just to subtract a body.

## 7. Safe fallbacks

- **Missing texture**: the override falls back to `VANILLA` (the vanilla body stays visible), with one warning in the
  log per texture and session (cache cleared on resource reload), never the missing-texture checkerboard.
- **Failure in the stage** (exception): logged once; the overrides are disabled for the session; vanilla bodies drawn.
- **Mixin not applied**: degraded path (section 2.3).

## 8. Laboratory (VFX Sample 1.15.2)

> Since VFX Sample 1.16.7 these demos live in the consolidated Celestial Laboratory under functional categories
> (`/vfxsample celestial overrides|textured|motion|eclipse|examples <demo>`, see
> [CELESTIAL-0.16.9.md, section 6](CELESTIAL-0.16.9.md#6-celestial-laboratory-vfx-sample-1167)); the flat paths below
> stay as aliases.

`/vfxsample celestial <demo>` starts one sustained effect on the player (range 1024). Starting a demo releases the
previous one (they crossfade). `stop` releases every demo (fade back to vanilla), `reset` ends them at once.

| Demo | Shows |
|---|---|
| `vanilla` | priority-100 `VANILLA` override: restores both bodies over a profile or other effects |
| `hide_sun`, `hide_moon`, `hide_both` | bodies not drawn at all |
| `replace_sun`, `replace_moon` | subtle vanilla-style pixel bodies (vanilla size, orbit and phases) |
| `big` | enlarged bodies (70° sun, 50° moon) |
| `phases` | crystal moon, custom 4-cell phase sheet |
| `animated` | 8-frame plasma star, blended frames, spin |
| `orbit` | moon on a fast inclined custom orbit |
| `emissive` | Emission core, halo and white-hot on both bodies |
| `transition` | vanilla → ember sun → vanilla on a loop (`Param.WEIGHT` track) |
| `eclipse` | an eclipse crossing a replacement sun |
| `backdrop` | opaque gradient background with `vanillaSunMoon(true)` over a replaced sun |
| `dramatic` | fixed crimson sun and a black void moon (`Blend.ALPHA`) |
| `example sun`, `example boss` | the compiled examples below |
| `/vfxsample dimension`, `/vfxsample sky celestial`, `sky celestial_void` | profile states with replacements, with and without the vanilla sky |

Textures are original (`scripts/make_celestial_textures.py`, byte-identical on every run).

## 9. Compiled examples

These files compile in `examples/vfx-sample` (recipe 30 holds the synced copies).

```java
// examples/vfx-sample/.../celestial/examples/ReplacedSun.java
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

public static void register() {
    Effects.register(ID, new Effects.Definition(240, 4, 0xffff6030, Effects.Shape.NONE, Effects.Material.NONE, null, null)
        .withRange(1024));
    Effects.timeline(ID, Timeline.builder(240).sustain(40, 160).build());
    Effects.celestial(ID, EMBER_SUN);
}
```

```java
// examples/vfx-sample/.../celestial/examples/BossNight.java — a boss phase's enter effect
Effects.celestial(ID,
    Celestial.moon().texture("vfxsample:textures/sky/celestial/void_moon.png").smooth(true).staticPhase()
        .size(30).blend(Celestial.Blend.ALPHA).weather(0).priority(50).weightPhase("rise").build());
```

```java
// examples/vfx-sample/.../celestial/examples/ProfileBodies.java — dimension-specific bodies
public static final SkyProfile.State CELESTIAL = SkyProfile.State.builder()
    .celestial(Celestial.sun().texture("vfxsample:textures/sky/celestial/soft_sun.png").build(),
        Celestial.moon().texture("vfxsample:textures/sky/celestial/crystal_moon_phases.png").smooth(true)
            .phases(4, 1).size(26).build())
    .build();
```

## 10. Diagnostics and tests

- **F7**, sky page: `Sun and moon: sun vanilla 0.00 replaced 1.00 · moon vanilla (stage)` — shares and who drew.
- `./gradlew checkBudget` includes `CelestialCheck` (validation, defaults, precedence, layered shares, smooth
  transitions, orbits, phase and animation cells, profile rules).
- `xvfb-run -a ./gradlew testCelestial` (requires `testGame` and the vfx-sample built): one client launch, pixel
  probes on the real frame plus stage counters. Report `run/test-celestial/calamidade-celestial.txt`, captures
  `celestial_*.png`. Results: [VALIDACAO.md](VALIDACAO.md).

## 11. Known limitations

- Shaderpacks (Iris/Oculus) are not validated; a pack that owns the sky program may change how a replacement looks.
- Sky renderers of other mods that override `renderSky` own the sky: no replacement there (by design).
- Stars are drawn after the moon (vanilla order), so they also show over an `ALPHA` (opaque) moon. **Fixed in 0.16.2**: a
  replacement with a surface (ALPHA included) is drawn among the sky objects and hides them; see [SKY-0.16.2.md](SKY-0.16.2.md).
- The Nether and the End have no vanilla celestial stage: overrides do nothing there; use `SkyImage` or `Sky.body()`.
- A layer anchored on a body follows the replacement only while one replacement holds at least half of the body; in
  a 50/50 crossfade between two custom orbits it jumps to the stronger one.
- Selective bloom is trail-only; celestial glow is the analytic halo.
- The degraded path (mixin removed by another mod) keeps the 0.14 subtraction artifacts for hiding.
