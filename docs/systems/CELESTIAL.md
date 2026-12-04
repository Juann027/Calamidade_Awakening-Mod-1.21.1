# Celestial Rendering

> **Canonical system chapter** (since 0.17.2). It consolidates the former chapters `CELESTIAL-0.16.1.md`, `CELESTIAL-0.16.9.md`, kept verbatim below as numbered parts (older parts are in Portuguese and are not translated, per the language policy). The old file names remain as short redirect pages.

## At a glance

- **Use it for:** hiding or replacing the vanilla sun and moon, and analytic sky bodies — planets, moons with phases, gas giants, rings, stars, eclipses — lit and level-of-detailed per pixel.
- **Public API:** `Celestial` (`Effects.celestial`, `SkyProfile.StateBuilder.celestial`), `Celestial.Solid` (hosted by `SkyImage.body` or `Celestial.sun()/moon().solid`), `SkyMotion`, `SkyAnchor`.
- **Engine code:** `client/CelestialFrame`, `client/CelestialStage`, `mixin/LevelRendererCelestialMixin` (optional, `require = 0`), core shaders `celestial` and `sky_sprite` with `shaders/include/calamidade_solid.glsl`; pure core `api/CelestialMath`, `api/CelestialSolidMath`.
- **Tests:** `./gradlew testSolids`, `xvfb-run -a ./gradlew testCelestial`, `testCosmosGame`, `scripts/solid_preview.cjs`.
- **Lab and recipes:** `/vfxsample celestial <category> <demo>` (one consolidated laboratory; `/vfxsample cosmos` and the flat 1.15 paths are compatibility aliases); recipe 30.
- **Related:** [Sky & Atmosphere](SKY_ATMOSPHERE.md), [Models & Blockbench](MODELS.md), [Cinematics](CINEMATICS.md).

## Agent notes

Task guidance moved here from `AGENTS.md` and the `calamidade-efeitos` skill in 0.17.2 (load it only when working on this system).

### From AGENTS.md — Advanced Celestial Rendering (0.16.9 experimental)

Use [docs/systems/CELESTIAL.md](#part-2--advanced-celestial-rendering-0169-experimental) before drawing planets, moons with phases, gas giants, rings,
stars or eclipses. Reach for `Celestial.Solid` hosted by `SkyImage.body(...)` (`Effects.images`) or by
`Celestial.sun()/moon().solid(...)` instead of stacked textures, nebula tricks or a parallel sky system. Bodies are
shaded analytically in the existing quads (`sky_sprite` and `celestial` shaders, shared include
`calamidade_solid.glsl`, pure mirror `api/CelestialSolidMath`): no new pass, packet, world light or draw call per body.
Light comes from a `SkyAnchor` (phases from geometry), a fixed direction, the lunar calendar or the body itself. Level
of detail by apparent size and priority admission per profile; LOW keeps silhouettes, motion and light. Tests:
`testSolids`, `scripts/solid_preview.cjs`, `xvfb-run -a ./gradlew testCosmosGame`; lab `/vfxsample celestial <category> <demo>` (one consolidated laboratory since VFX Sample 1.16.7; `/vfxsample cosmos` is an alias).

### From the effect skill — Analytic celestial bodies (0.16.9)

Chapter: `docs/systems/CELESTIAL.md`. A planet, moon, star or any solid sky body is a `Celestial.Solid`, never a stack of
textures, a nebula trick or a world entity. Hosts: `SkyImage.body(solid)` in `Effects.images` (any number of bodies,
motion, `id` anchors, order) or `Celestial.sun()/moon().solid(solid)` for the vanilla bodies. Shapes `sphere()`,
`cube()`, `ellipsoid(polar)`; `tilt`, `rotation`, `spin`; style `pixels(n)` + `toon(steps)` (pixel art) or smooth.
Light: `light(SkyAnchor.sun()|moon()|object(id))` (phases from geometry), `light(az, el)`, `moonPhaseLight()` (lunar
calendar), `selfLit()` (stars), `proximity(1)` for a star beside its planets. Surfaces `TEXTURE|TERRAIN|ROCK|BANDS|STAR`
with `colors(...)`; layers `clouds`, `glow(CITIES|LAVA|FISSURES|ENERGY)`, `atmosphere`, `rings`, `flares`, `pulse`;
coronas through the host's `emission(...)`. `priority` decides who keeps detail; caps per profile (LOW: level 1, 6
detailed; ULTRA: level 3, 32). Moons that pass behind a body need a lower `order`. Lab:
`/vfxsample celestial analytic phases|pixel|planet|gasgiant|star|rings|system|hero`, `celestial eclipse solid`,
`celestial stress <n>`, `celestial list|stop|reset` (one consolidated laboratory with categories overrides, textured,
motion, analytic, eclipse, examples, models (0.17.0 sky models), space (0.17.1 cinematic scenes); old flat paths and `/vfxsample cosmos` are aliases; add new sky demos to
the catalog with `CelestialLab.add`, never a second lab). Tests:
`./gradlew testSolids`, `scripts/solid_preview.cjs`, `xvfb-run -a ./gradlew testCosmosGame`.

### From the effect skill — Vanilla sun and moon: Celestial (optional, 0.16.1 part B, experimental)

- To hide or replace the vanilla sun or moon use `Effects.celestial(id, Celestial...)` (or `SkyProfile.StateBuilder.celestial` for a dimension). Never cover them with a backdrop, an opaque sky layer or a subtraction shader, and never replace `minecraft:textures/environment/sun.png` globally. Chapter `docs/systems/CELESTIAL.md`; recipe 30; lab `/vfxsample celestial <demo>`.
- `Celestial.hidden(Body.SUN).build()`; `Celestial.sun().texture("ns:textures/sky/x.png").size(40).build()`; moon phases: default 4 × 2 vanilla sheet, `.phases(cols, rows)` custom, `.staticPhase()`; `.orbit(period, offset).inclination(deg)` or `.fixed(az, el)`; `.weather(0..1)`; `.blend(ALPHA)` for dark/opaque bodies; `.emission(Emission...)` for core and halo (no selective bloom); `.smooth(true)` for painted textures.
- Boss fight or global event: put the override on the phase's or event's effect with `weightPhase`/envelope; it fades back to vanilla when the effect ends. Conflicts: `.priority(0..100)`, then events > HERO > effects > profile; a priority-100 `Celestial.vanilla(...)` restores the vanilla bodies.
- Visual only: time, moon phase, daylight, light levels, spawning and weather never change. A third sun is a `SkyImage`, not an override.
- **0.16.2:** pixel (nearest) filtering stays the default; `filter(SkyImage.Filter.SMOOTH)` for painted textures; `surface(1)` (or ALPHA) = a solid body drawn among the sky objects (`order`, default 250) that hides the stars; `silhouette(SkySilhouette.DISC)` for clean round outlines. Extra planets, moons and luminous stars: `SkyImage` with `disc`, `silhouette(DISC)`, `emission(...)` (rim = `coreWidth(.9f)` + small halo spread), `surface`, `spin`, `drift`; rainbow arcs and ribbons: `Nebula.arc(...).spectrum(...)`; vanilla-like square stars: `StarField...square(true)`. Vanilla++ is the house mood (square pixel art + luminosity), never imposed on addons.
- **Motion (0.16.2 hotfix B):** to move a sky object use `.motion(SkyMotion...)` on `SkyImage`/`SkyImpostor`/`StarField`/`Nebula`, never a custom shader or per-tick packets: `SkyMotion.orbit(period).inclination(i).node(n).phase(p)`, `follow(SkyAnchor.sun()|moon()|object("id"))` (rings of a planet: same parent, orders 298/300/302), `satellite(parent, radius, period).inclination(i)`; with a relative motion directions are relative to the moving point (0, 0 = on it); give the parent `.id("name")`. `speed(x)` accelerates for inspection. Demo `/vfxsample celestial orbits fast`; chapter `docs/systems/SKY_ATMOSPHERE.md` section 9. Chapter `docs/systems/SKY_ATMOSPHERE.md`; demo `/vfxsample celestial garden`.

## Parts

1. [Celestial 0.16.1 — independent sun and moon overrides (experimental)](#part-1--celestial-0161--independent-sun-and-moon-overrides-experimental) — from `CELESTIAL-0.16.1.md`
2. [Advanced Celestial Rendering (0.16.9 Experimental)](#part-2--advanced-celestial-rendering-0169-experimental) — from `CELESTIAL-0.16.9.md`

---

## Part 1 — Celestial 0.16.1 — independent sun and moon overrides (experimental)

> 0.16.2 refines this API (smooth filtering by default, `surface`, `order`, `SkySilhouette.DISC`): see
> [SKY-0.16.2.md](SKY_ATMOSPHERE.md#part-4--sky-engine-0162--visual-refinement-experimental).

Engine **0.16.1 Experimental**, hotfix part B; VFX Sample **1.15.2**. Branch `claude/elegant-davinci-pe8a54`.

The `Celestial` API lets an addon keep, hide or replace the vanilla sun and moon **independently**, at the stage where
the game really draws them. A hidden body is never drawn; a replacement takes its place inside the vanilla sky
renderer, under the vanilla stars, clouds, weather and terrain, with the vanilla sky gradient and sunrise untouched.
Behavioral reference: Stellara (CurseForge). No code or asset of it is used and it is not a dependency.

### 1. The problem

Before 0.16.1 the engine had two indirect ways to get rid of a vanilla body:

- **Sky pass subtraction** (`SkyFrame`, `sky.fsh` `removeVanilla`): the game adds the sun with `SRC_ALPHA, ONE`; the
  post pass subtracted the same texels at the same quad. Where the sum had saturated at 1 (the sun's core) the sky
  under it was lost and had to be estimated, so silhouettes could remain, and the cost was a full-screen pass.
- **Backdrop covering** (`BackdropFrame`): an opaque background drawn at `AFTER_SKY` covers everything, then may
  redraw the vanilla bodies on top. That replaces the whole sky, not one body.

Neither controls one body at the original stage. NeoForge 21.1 offers no event to skip only the sun or the moon: the
only hook, `IDimensionSpecialEffectsExtension.renderSky` returning true, cancels the whole sky (checked with javap).

### 2. Architecture

#### 2.1 The vanilla stage (mixin)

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

#### 2.2 Drawing a replacement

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

#### 2.3 Who draws, per frame

| Situation | What happens |
|---|---|
| NORMAL sky, vanilla path reaches the bodies | **Stage**: the mixin handles both bodies. The sky pass subtracts nothing (`CelestialFrame.handledAtStage()`); hiding layers and the profile's `vanillaSun(false)` are also applied at the draw. |
| Profile state with `vanillaSky(false)` in a `ProfileSkyEffects` dimension | **Engine sky**: the game draws no sky; replacements are drawn at `AFTER_SKY`, before the backgrounds. |
| The vanilla path would have drawn the bodies but the mixin did not run (another mod replaced `renderSky`'s body) | **Degraded**: replacements at `AFTER_SKY`, hiding through the old sky-pass subtraction (counter `degraded`). |
| Dimension effects that override `renderSky`, a non-NORMAL sky (Nether, End), blindness, darkness, lava, powder snow, foggy biome or boss fog | **Foreign or blocked**: nothing is drawn. Fail-safe: the owner of the sky decides. |

#### 2.4 Other renderers and shaderpacks

- **Third-party sky renderers** that override `DimensionSpecialEffects.renderSky` own the sky: the engine draws no
  replacement there and does not subtract anything.
- **Mods that `@Overwrite` or `@Redirect` `renderSky`** remove the wrapped calls; the engine falls back to the degraded
  path (replacements after the sky, subtraction for hiding), which is the 0.14 behavior plus replacements.
- **Shaderpacks (Iris/Oculus)**: the vanilla sky stage still runs, so `HIDDEN` works (the quad is not drawn). A
  replacement uses the engine's core shader inside that stage; a pack that replaces the sky program or composites the
  sky differently may tint, ignore or reposition it. Not validated with a shaderpack in this phase.

### 3. API (actual signatures)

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

#### Lunar phases

| Mode | Texture | Cell drawn |
|---|---|---|
| `vanillaPhases()` (moon default) | 4 × 2 sheet | the game's moon phase (0 full … 4 new … 7) |
| `phases(columns, rows)` | `columns × rows` sheet, 2..8 cells | phase `p` → cell `p × cells / 8` (row-major) |
| `staticPhase()` (sun default) | one image | always the whole texture |

A phase sheet cannot also be an animated sheet; use `staticPhase()` with `frames(n, fps)` for an animated moon.

#### Orbits

| Orbit | Where |
|---|---|
| `vanillaOrbit()` (default) | the vanilla body's position, with the game's eased time of day; `Param.ORBIT` adds degrees along it |
| `orbit(period, offset)` + `inclination(deg)` | a great circle on the client's **day clock** (`getDayTime()`): one turn per `period` ticks, offset 0 = zenith at day time 6000, plane tilted about the east-west axis (toward the south when positive); the moon sits opposite |
| `fixed(azimuth, elevation)` | a fixed spot (`Sky.Direction.of` convention); `Param.AZIMUTH`/`ELEVATION` move it |

Appearance never changes the game: time, moon phase, daylight, sky light levels, mob spawning and weather stay vanilla.

#### Emission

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

### 4. Dynamic control and precedence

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

### 5. Composition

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

### 6. Performance

Opt-in. Without any override: one counter increment per body per frame in the stage, no list, no allocation, no
texture lookup, no draw, no post pass. With overrides: one resolution per frame (a few small records per active
override), one draw per drawn replacement (≤ 4 per frame), a static quad, textures from the vanilla cache, no upload
after the first use. The celestial lane has its own cap (`MAX_DRAWN` per body) and never competes with the effect,
pass, sky layer, light, trail or emission budgets — those budgets are unchanged. Hiding is now cheaper than before:
the sky pass is no longer queued just to subtract a body.

### 7. Safe fallbacks

- **Missing texture**: the override falls back to `VANILLA` (the vanilla body stays visible), with one warning in the
  log per texture and session (cache cleared on resource reload), never the missing-texture checkerboard.
- **Failure in the stage** (exception): logged once; the overrides are disabled for the session; vanilla bodies drawn.
- **Mixin not applied**: degraded path (section 2.3).

### 8. Laboratory (VFX Sample 1.15.2)

> Since VFX Sample 1.16.7 these demos live in the consolidated Celestial Laboratory under functional categories
> (`/vfxsample celestial overrides|textured|motion|eclipse|examples <demo>`, see
> [CELESTIAL-0.16.9.md, section 6](#6-celestial-laboratory-vfx-sample-1167)); the flat paths below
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

### 9. Compiled examples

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

### 10. Diagnostics and tests

- **F7**, sky page: `Sun and moon: sun vanilla 0.00 replaced 1.00 · moon vanilla (stage)` — shares and who drew.
- `./gradlew checkBudget` includes `CelestialCheck` (validation, defaults, precedence, layered shares, smooth
  transitions, orbits, phase and animation cells, profile rules).
- `xvfb-run -a ./gradlew testCelestial` (requires `testGame` and the vfx-sample built): one client launch, pixel
  probes on the real frame plus stage counters. Report `run/test-celestial/calamidade-celestial.txt`, captures
  `celestial_*.png`. Results: [VALIDACAO.md](../VALIDACAO.md).

### 11. Known limitations

- Shaderpacks (Iris/Oculus) are not validated; a pack that owns the sky program may change how a replacement looks.
- Sky renderers of other mods that override `renderSky` own the sky: no replacement there (by design).
- Stars are drawn after the moon (vanilla order), so they also show over an `ALPHA` (opaque) moon. **Fixed in 0.16.2**: a
  replacement with a surface (ALPHA included) is drawn among the sky objects and hides them; see [SKY-0.16.2.md](SKY_ATMOSPHERE.md#part-4--sky-engine-0162--visual-refinement-experimental).
- The Nether and the End have no vanilla celestial stage: overrides do nothing there; use `SkyImage` or `Sky.body()`.
- A layer anchored on a body follows the replacement only while one replacement holds at least half of the body; in
  a 50/50 crossfade between two custom orbits it jumps to the stronger one.
- Selective bloom is trail-only; celestial glow is the analytic halo.
- The degraded path (mixin removed by another mod) keeps the 0.14 subtraction artifacts for hiding.


---

## Part 2 — Advanced Celestial Rendering (0.16.9 Experimental)

Engine **0.16.9**, VFX Sample **1.16.6**. Analytic solid bodies in the sky: spheres, cubes and ellipsoids shaded per
pixel with directional light, phases from geometry, terminators, limb, procedural or image surfaces, clouds, city
lights, atmospheres, rings, stellar granulation, flares and pulsation, in pixel-art or smooth styles. One descriptor,
`Celestial.Solid`, hosted by the two existing sky systems: **sky images** (`SkyImage.body`, any number of bodies with
motion, anchors, order and caps) and **sun/moon replacements** (`Celestial.sun()/moon().solid(...)`). No new pass, FBO,
packet, world light or per-body draw call. Public API: additive only; no network channel added or changed.

Related chapters: [CELESTIAL-0.16.1.md](#part-1--celestial-0161--independent-sun-and-moon-overrides-experimental) (sun and moon overrides), [SKY-0.16.2.md](SKY_ATMOSPHERE.md#part-4--sky-engine-0162--visual-refinement-experimental)
(composition, motion and anchors), [EMISSION-0.16.1.md](MATERIALS_EMISSION.md#part-1--emission-0161--shared-emissive-composition-experimental) (coronas), [CEU-PERSONALIZADO.md](SKY_ATMOSPHERE.md#part-3--custom-sky-engine-arquitetura-014-e-015)
(sky images and the sprite batch).

### 1. Functional overlap audit

Done before writing code (AGENTS.md rule 13). For each need: does it already exist, can it be composed, extended, or
does it need new infrastructure?

| Need | Existing system | Decision |
|---|---|---|
| Many sky objects with position, size, order, motion, priority caps and coverage | `SkyImage` + `SkySprites` (one dynamic buffer, `sky_sprite` shader, per-object `RGBA32F` data rows, one draw call per texture run, caps 8/24/48/96) | **Extended.** A body is a sky image with a `solid` descriptor: 20 more texels in its existing row. Bodies batch with the other images (same draw call when they share the plain map). |
| Replacing the sun and the moon | `Celestial` (`CelestialFrame`, `celestial` core shader, vanilla stage or ordered among the objects) | **Extended.** `Celestial.Builder.solid(...)`; the same quad, one more sampler (one-row data texture) and one uniform. Phases come from geometry (`Phases.STATIC` forced). |
| Orbits, following, satellites, light anchors | `SkyMotion`, `SkyAnchor` (`SkyMotionMath`) | **Reused.** A body's light source is a `SkyAnchor` (sun, moon, or another object by id); bodies move with `SkyMotion`. |
| Star corona, glow, white-hot core | `Emission` (`caeProfile`, `caeTone`) | **Reused.** A self-luminous body composes with the host's `emission(...)`; no new corona code. |
| Noise for surfaces | `calamidade_emission.glsl` (`caeFbm`, `caeNoise3`) of `EnergyMaterial` | **Reused.** Bounded octaves (profile and level). |
| Occlusion of what is behind, ordering, daylight, weather, eclipses, atmosphere tint | Sky composition of 0.16.2 (premultiplied blend, `surface`, coverage layer, `order`, `SkyDarkening`) | **Reused.** The body writes coverage = its silhouette; halos stay additive outside it. |
| Silhouette from a picture | `SkySilhouette` (0.16.2) | Unchanged; still available for image bodies. |
| Quality profiles, F7 | `FrameLimits`, `PerfOverlay` | **Extended** with solid caps (`CelestialSolidMath.Caps`) and one F7 line. No existing budget raised. |
| Analytic intersection, per-pixel lighting, phases, rings, clouds, atmospheres, surface generators, LOD and admission for bodies | none | **New**: `Celestial.Solid` (API), `api/CelestialSolidMath` (pure mirror, LOD, admission, packing), `shaders/include/calamidade_solid.glsl` (one function shared by both hosts). |
| A separate planet system, a new pass, a world light per star, fullscreen per-star effects | — | **Rejected.** Everything lives in the existing quads. |

### 2. API

```java
// A sky-image body (any number, cap 8 per effect like every image):
Effects.images(ID, SkyImage.body(Celestial.Solid.sphere()
        .surface(Celestial.Solid.Surface.TERRAIN).colors(0xff1a3a7a, 0xff3f7a3a, 0xffb8a070, 0xfff0f0f0).sea(.55f)
        .clouds(0xffffffff, .45f, 2.5f).glow(Celestial.Solid.Glow.CITIES, 0xffffc070, 1.2f)
        .atmosphere(0xff6aa8ff, 0xffff8040, 1, .35f, .35f)
        .light(SkyAnchor.sun())          // lit by the game's sun as drawn: phase follows the time of day
        .tilt(18).spin(1.5f).build())
    .id("home").direction(30, 35).size(34).build());

// A replaced sun as a self-luminous star (corona from Emission):
Effects.celestial(ID, Celestial.sun().solid(Celestial.Solid.sphere().selfLit()
        .surface(Celestial.Solid.Surface.STAR).activity(.6f).flares(1).pulse(.03f, 6).build())
    .size(36).emission(Emission.builder().coreWidth(1).halo(0xffffd090, 0xffff6020, 1.1f, 1.8f).build()).build());

// A moon replacement that follows the lunar calendar with real terminators:
Celestial.moon().solid(Celestial.Solid.sphere().surface(Celestial.Solid.Surface.ROCK).moonPhaseLight().build()).build();
```

**Shapes**: `sphere()`, `cube()` (half edge `CUBE_HALF` 0.7 so its corners fit), `ellipsoid(polar 0.3..1)`. Orientation:
`tilt` (axis toward the viewer), `rotation` (about the view axis), `spin` (degrees per second about the body axis).

**Style**: `pixels(n)` (2..256, 0 = smooth) snaps the shading to an n-wide grid with a hard edge; `toon(steps)` quantizes
the light; together with a `SkyImage.Filter.PIXEL` texture they give the Minecraft pixel-art look. Smooth bodies have a
one-pixel antialiased edge.

**Light**: `light(SkyAnchor)` (sun, moon, another object by `id`: phases follow the geometry), `light(azimuth, elevation)`
(fixed world direction), `moonPhaseLight()` (the lunar calendar: vanilla orbit geometry is always full), `selfLit()`
(stars). `proximity(0..1)`: 0 = a far source (one direction for every body), 1 = the source is beside the body (lit from
the source's side of the sky, as a planet around a nearby star). `lightColor(argb, intensity)`, `terminator(softness)`,
`ambient(value[, argb])`, `limb(darkening)`, `toon(steps)`, `terminatorTint(argb, strength)`.

**Surfaces** (`surface(...)`): `TEXTURE` (the host's texture as an equirectangular or per-face map), `TERRAIN`
(continents, seas, ice; `sea`, `scale`, `seed`), `ROCK` (craters, maria, ridges), `BANDS` (gas giant; `bands`, `storms`,
`activity`), `STAR` (granulation and spots; `activity`). `colors(1..4)` are the palette.

**Layers**: `clouds(argb, coverage, speed)` (own rotation), `glow(CITIES|LAVA|FISSURES|ENERGY, argb, intensity)` (emissive
regions; cities only on land at night), `atmosphere(day, twilight, intensity, rim, halo)` (rim on the disc, halo past
the silhouette, forward scattering when backlit), `rings(inner, outer, colorA, colorB, opacity)` (analytic, in front of
and behind the body, ring shadows both ways), `flares(amount)` (prominences past the limb), `pulse(amplitude, period)`.

**Animation**: `track(Param, track)` for `LIGHT_AZIMUTH`, `LIGHT_ELEVATION`, `AMBIENT`, `GLOW`, `ATMOSPHERE`, `ACTIVITY`,
`TERMINATOR`, `CLOUDS`, `LIGHT` (timeline-driven light directions give a scripted day/night on a body).

**Admission**: `priority(0..100)` (default 50) decides who keeps detail when the profile's caps are reached.

**Hosts**: `SkyImage.body(solid)` (plain white map, square, disc 1) or `SkyImage.of(texture).solid(solid)` (the texture is
the surface map); `Celestial.Builder.solid(solid)` (REPLACE mode, plain map unless a texture is set, disc 1 unless set,
surface 1 so the body occludes and is ordered at `DEFAULT_SOLID_ORDER` 250 among the objects, phases from geometry).
Quads widen automatically for rings, halos and flares (`Solid.extent()`).

### 3. Architecture

- `api/v1/Celestial.Solid`: immutable descriptor, validation, tracks (`sample(Timeline.Sampler)` → `State`).
- `api/CelestialSolidMath` (pure, mirrored by the shader): size levels, per-profile caps, priority admission,
  orientation, light direction from anchors and proximity, billboard light, lunar calendar, ring/cloud angles,
  silhouette (`hit`), terminator (`lit`), the 20-texel row (`pack`).
- `shaders/include/calamidade_solid.glsl`: `casShade(...)`: orthographic ray against the analytic shape, normals, surface,
  light, clouds, glow, atmosphere and halo, rings, flares. Shared by `sky_sprite.fsh` (texels 18..37 of the sprite row)
  and `celestial.fsh` (one-row `CaSolidData` texture, uniform `CaCelS`).
- `client/SkySprites`: packs bodies, resolves light anchors (sun/moon as drawn, objects by id from the same frame),
  computes apparent size and coverage, admits, patches the level into each row before the mesh is built.
- `client/CelestialFrame`: the same for a replaced sun or moon (one row per draw).

Rendering stays in the existing quads: one fragment = one ray against the shape; no geometry, no extra pass.

### 4. Composition

- An opaque body writes coverage = its silhouette, so it occludes stars, nebulae and other bodies drawn before it
  (lower `order`); halos, atmosphere glow and flares are additive and extend past the silhouette.
- Ordering: images default to 300, solid sun/moon replacements to 250 (in front of nebulae 100 and stars 200). Set
  `order` to put a moon behind a planet; satellites keep their own order (a moon passing behind a giant needs a lower
  order than the giant).
- Daylight, weather, horizon fade, `SkyDarkening`, dimension `SkyProfile` states and `WorldEvent`s compose as for any
  sky image or replacement. Profile replacements use the constant state (tracks need an effect timeline).
- Inactive cost: without a solid the shaders take the old path (one flag read), no row is packed and nothing is admitted.

### 5. Budgets and performance rules

Per frame, by quality profile (`CelestialSolidMath.caps`):

| Profile | Bodies with detail | Max level | Noise octaves | Detailed coverage |
|---|---|---|---|---|
| LOW | 6 | 1 | 1 | 0 |
| BALANCED | 12 | 2 | 2 | 25 % of the screen |
| HIGH | 24 | 3 | 3 | 50 % |
| ULTRA (and test) | 32 | 3 | 4 | unbounded |

Levels by apparent diameter: **0** under 10 px (silhouette, flat color, light and phase), **1** under 48 px (base
surface, terminator, glow, rim), **2** under 160 px (clouds, halo, ring shadows), **3** above (all octaves, flares).
Bodies are admitted by priority, then size: past the body cap they drop to level 0 (never removed), and a body whose
detailed coverage would exceed the profile's share drops to level 1. The image caps of the sprite batch still apply
(8 / 24 / 48 / 96 images). Pixel-art bodies shade one sample per grid cell. LOW keeps silhouettes, motion, light and
phases. F7 sky page: `Solids: bodies (L0/L1/L2/L3), sun/moon, coverage, cost, demoted`.

### 6. Celestial Laboratory (VFX Sample 1.16.7)

Since VFX Sample 1.16.7 every sky-body demo (the 0.16.1 overrides, the 0.16.2 garden, luminosity and orbits, and the
0.16.9 analytic bodies first shipped as the separate Cosmos Laboratory in 1.16.6) lives in one catalog with one
lifecycle (`example.vfxsample.celestial.CelestialLab`), organized by functionality:

| Category | Demos (`/vfxsample celestial <category> <demo>`) | Legacy alias (still works) |
|---|---|---|
| `overrides` | `vanilla`, `hide_sun`, `hide_moon`, `hide_both`, `replace_sun`, `replace_moon`, `big`, `dramatic`, `backdrop`, `transition` | `/vfxsample celestial <demo>` |
| `textured` | `phases` (texture phase sheet), `animated`, `emissive`, `garden`, `luminosity` | `/vfxsample celestial <demo>` |
| `motion` | `orbit` (custom replacement orbit), `orbits`, `orbits_fast`, `orbits_faster` (SkyMotion at 1×/20×/200×) | `celestial orbit`, `celestial orbits [normal\|fast\|faster]` |
| `analytic` | `phases` (phases from geometry), `pixel`, `planet`, `gasgiant`, `star`, `rings`, `system`, `hero` | `/vfxsample cosmos <demo>` |
| `eclipse` | `eclipse` (Sky eclipse disk over a replaced sun), `solid` (analytic dark body over an analytic star) | `celestial eclipse`, `cosmos eclipse` |
| `examples` | `sun`, `boss` | `celestial example sun\|boss` |
| `models` | reserved for model-backed sky objects (none yet) | — |

Shared: `/vfxsample celestial stress <1..96>` (analytic bodies, rounded up to 8; alias `cosmos stress`), `list
[category]`, `stop` (release: fade back), `reset` (end at once). One lifecycle for every demo: starting one releases the
previous one, whichever path started it.

Every analytic body is shader-made (no texture shipped). Highlights: `analytic phases` (a lamp and seven moons whose
phases come from geometry, plus a calendar moon), `analytic pixel` (pixelated top row, smooth bottom row of the same
bodies), `analytic system` (one star shared by three planets, `proximity(1)`), `eclipse solid` (a dark body with a
backlit atmosphere crossing a replaced star). No demo was removed: the texture-sheet and analytic `phases`, and the two
eclipses, show different capabilities and both stay. Model-backed sky objects (impostors, future mesh bodies) join the
`models` category through `CelestialLab.add(Category.MODELS, name, summary, ids...)` and get the same lifecycle,
listing and F7 inspection.

### 7. Tests

- `./gradlew testSolids` (pure, also in `checkBudget`): API validation and defaults, compatibility without a solid,
  silhouettes of every shape under rotation, phases from geometry (opposition, quadrature, crescent, gibbous,
  proximity, calendar), continuity along an orbit, admission and caps per profile, row layout, shader wiring.
- `node scripts/solid_preview.cjs build/solid-preview.json` after `./gradlew -q solidPreviewData > build/solid-preview.json`:
  compiles and links `sky_sprite` and `celestial` as GLSL ES, compares the GLSL silhouette with the Java mirror on 108
  probes, shades the scenes with the real `casShade` into a contact sheet ([celestial-previews/sheet.png](../celestial-previews/sheet.png)).
- `xvfb-run -a ./gradlew testCosmosGame` (needs `testGame` and the vfx-sample built): inactive cost, every analytic demo
  through the canonical paths, both hosts, the four profiles under `stress 96`, and (1.16.7) that every canonical,
  legacy flat and `cosmos` path parses and that the `cosmos` alias starts and stops the same entry. Report in `run/test-cosmos/calamidade-cosmos.txt`.

### 8. Measured results (software rendering)

`xvfb-run -a ./gradlew testCosmosGame`, 1280 × 720, Mesa **llvmpipe** (a CPU rasterizer), render distance 8, night, the
same flat test world. **60/60 checks pass.** These times are trends of this machine's CPU rasterizer, where fragment
cost scales with covered pixels far more than on a GPU; they say nothing about physical-GPU performance, which still
needs the maintainer's manual test.

| Scene | Bodies on screen (levels) | Frame median / p95 |
|---|---|---|
| Idle, before the lab (after warm-up) | 0 | 19.5 / 25.3 ms |
| `analytic phases` | 3 images (L1 1, L2 2) + calendar moon | 20.1 / 26.7 ms |
| `pixel` | 6 (L2 2, L3 4) | 16.5 / 21.3 ms |
| `planet` (34°) | 1 (L3) | 24.7 / 31.9 ms |
| `gasgiant` | 3 (L1 2, L3 1) | 28.4 / 37.9 ms |
| `rings` | 3 (L2 1, L3 2) | 28.3 / 34.1 ms |
| `system` | 4 (L1 1, L2 3) | 14.0 / 18.3 ms |
| `hero` (60° world, fills most of the view) | 2 (L3 2) | 39.9 / 49.6 ms |
| `star` (sun replacement + corona) | sun 1 | 28.2 / 34.8 ms (daytime sky) |
| `eclipse` | 1 (L2) + sun 1 | 17.4 / 23.0 ms |

Quality profiles, `stress 96`, same camera (bodies on screen are bounded by the field of view and by the existing image
caps of each profile, 96 / 48 / 24 / 8):

| Profile | Bodies (L0 / L1 / L2 / L3), demoted | Frame median / p95 | Render-thread alloc / frame |
|---|---|---|---|
| ULTRA | 36 (4 / 8 / 21 / 3), 4 demoted past the 32 cap | 23.3 / 30.5 ms | 302 KB |
| HIGH | 18 (0 / 5 / 12 / 1) | 20.4 / 27.1 ms | 238 KB |
| BALANCED | 8 (0 / 1 / 7 / 0) | 16.4 / 26.0 ms | 201 KB |
| LOW | 4 (0 / 4 / 0 / 0), level ≤ 1 | 14.2 / 21.4 ms | 178 KB |
| Idle after the lab (same session, warmer) | 0 | 11.3 / 15.6 ms | 122 KB |

Reading: cost follows covered pixels and level, as designed (the `hero` world covering most of the view is the most
expensive case on a CPU rasterizer); LOW keeps silhouettes, motion, light and phases at a fraction of the cost; caps
and demotion hold under stress (ULTRA demotes 4 bodies past its 32 detailed bodies instead of dropping them). The
allocation column is the whole render thread (sky image pipeline included, per visible image), not attributed to the
solid path alone. Idle frames vary by a few ms between windows on this machine; the inactive path does no solid work
(counters 0 before and after the lab). Regressions: `scripts/objetos_composicao.cjs` 43/43 (sky images unchanged) and
`testCelestial` 60/60 (sun and moon overrides of 0.16.1 unchanged).

### 9. Limitations

- A replaced sun or moon cannot take its light from another sky object (`light(SkyAnchor.object(...))` falls back to the
  fixed direction there); sky-image bodies can.
- Bodies are orthographic (at infinity) and their orientation is relative to the billboard: a body seen at a different
  place in the sky shows the same face toward the viewer; `spin` animates it.
- Smooth cubes have a binary edge where a face is seen exactly edge-on.
- The vanilla moon geometry is always full: use `moonPhaseLight()` to follow the calendar.
- Profile replacements (`SkyProfile`) use the constant state; tracks animate only in effects.
- No shaderpack compatibility (as for every engine shader), no Blockbench/GeckoLib bodies. The descriptor is
  host-agnostic, so a future model-backed sky object can reuse its lighting and admission.
- The timings above come from a CPU rasterizer and do not predict a physical GPU.
- The per-frame allocation of the sky image pipeline grows with visible images (measured, not yet optimized).
