# Sky Engine 0.16.2 — visual refinement (experimental)

Engine **0.16.2 Experimental**, VFX Sample **1.15.3**. Branch `claude/elegant-davinci-pe8a54`, on top of 0.16.1 part B
(`508f068`). A focused refinement of the existing Sky Engine, not a rewrite: no new renderer, no new pass, no new
packet, no new budget. Public API: additive only (`checkApiCompat` green).

Artistic direction: **Minecraft Vanilla++** — the native square, pixel-art sun, moon and stars, enhanced with
Botania-inspired luminosity, colors, halos, animation and phenomena; not realistic astronomy. Square, round and
arbitrary textured silhouettes are all supported: the engine provides rendering, composition, luminosity, animation
and optimization; the addon owns its assets and artistic identity, and the VFX Sample only demonstrates.

Artistic reference: the Garden of Glass "fancy" sky of Botania (studied in its source,
`SkyblockSkyRenderer`): alpha-blended planets fixed on the sky, additive tinted rings that slowly turn, a faint
rainbow ring and several tinted star layers turning at different speeds. Secondary reference for lightweight textured
bodies: Stellara. No code or asset of either is used; every texture here is original (`scripts/make_garden_textures.py`).

## 1. What the manual tests showed, and the causes found

| Symptom | Cause (in 0.16.1) | Fix (0.16.2) |
|---|---|---|
| Very pixelated silhouettes | Painted round textures (not pixel art) were drawn **nearest** (the vanilla default, `smooth(false)`) with hard staircase alpha edges magnified 4–8 × on screen | Explicit `filter(SkyImage.Filter)`: **PIXEL stays the default** (vanilla square pixel art is the native look and stays crisp); painted textures use SMOOTH; new **`SkySilhouette.DISC`**: an analytic circle, antialiased to one screen pixel, clips a round texture at any size (`Celestial` and `SkyImage`) |
| Little texture detail on enlarged bodies | Same small textures | Moderately detailed original textures (bands, storms, craters, soft 3D shading) |
| Stars visible through bodies | A replacement is drawn at the vanilla sun/moon stage; vanilla draws its stars **after** the moon, and the engine's star fields/nebulae are drawn later at `AFTER_SKY` — both on top of any body, even `Blend.ALPHA` | A replacement with a **surface** is drawn **among the sky objects** at its **order** (default 250: after nebulae 100 and star fields 200, before images 300), i.e. after the vanilla stars and after the star fields, so it hides them |
| Bodies looking like transparent glowing overlays | `Blend.ADDITIVE` is the default (like vanilla): the texture is only added to the sky; with an emission the whole body is light | **`surface(0..1)`**: how much the body hides what is behind it, **independent** from its light (intensity, emission). `Blend.ALPHA` = surface 1; translucent bodies in between |

`SkyImage` already composed correctly (`SkyBlend.NORMAL`, order 300 after the stars, smooth mipmapped filtering): the
problems were specific to the celestial overrides. Images gain the luminosity controls they lacked (section 3).

## 2. Celestial overrides: new controls

```java
Celestial.moon().texture("mymod:textures/sky/moon.png")
    .surface(1)                          // solid: hides the vanilla stars and the star fields behind it
    .silhouette(SkySilhouette.DISC)      // clean round outline at any size (radius = disc)
    .disc(.485f)                         // where the round body is inside the texture
    .filter(SkyImage.Filter.SMOOTH)      // for a painted texture; PIXEL (default) for square pixel art
    .order(250)                          // default for a body with a surface; .stage() = 0.16.1 behaviour
    .track(Celestial.Param.SURFACE, "fade_in") // animated surface
    .build();
```

| Member | Meaning |
|---|---|
| `surface(float)`, `surface()`, `Param.SURFACE` | 0 = light only (vanilla look), 1 = solid by the texture alpha. Default 0 with ADDITIVE, 1 with ALPHA. The light (texture × color × intensity, emission core/halo/body) is added either way |
| `order(int)`, `order()`, `atStage()`, `stage()`, `DEFAULT_SOLID_ORDER` (250), `STAGE_ORDER` | Where the replacement is drawn. A body with a surface (or a SURFACE track, or an explicit order) is drawn among the sky objects at `AFTER_SKY`; otherwise at the vanilla stage, under the vanilla stars, exactly as in 0.16.1 |
| `filter(SkyImage.Filter)`, `filter()` | PIXEL (default, vanilla nearest) or SMOOTH; `smooth(boolean)` still works |
| `silhouette(SkySilhouette)`, `silhouette()` | TEXTURE (default) or DISC |
| `State.surface()`, `State.surfaceOr(float)` | Sampled surface; the 0.16.1 9-argument constructor is kept (surface NaN = the constant) |

Unchanged contracts: precedence and layered shares, hiding at the draw, eclipses (they obscure a replacement), sky
layers anchored on a body, the vanilla sky gradient and sunrise. An ordered replacement is also hidden by backgrounds
that cover the bodies, and shown over those with `vanillaSunMoon(true)`, like the stage one. With the client option
`customSkies` off, the sky objects are not drawn, so every replacement falls back to the stage.

## 3. Sky images as celestial bodies

`SkyImage` (still image, flipbook or the same PNG many times) is the tool for **additional** bodies: planets, many
moons, luminous stars, ring halves, symbols. New in 0.16.2:

| Builder | Meaning |
|---|---|
| `disc(0.05..1)` | Radius of the round body, fraction of half the picture's smaller side (default 1) |
| `silhouette(SkySilhouette.DISC)` | Analytic antialiased outline of that disc |
| `emission(Emission)` | Core, inner/outer halo, body, white-hot, radial gradient, mask, backdrop, `across` as a radial profile (rims) and `Emission.Param` tracks — the same composition as trails, beams, lights and celestial overrides, measured radially from the disc. The quad grows to hold the halo (`extent()`) |
| `surface(0..1)` | How much the picture hides what is behind it, independent of its light (default 1; 0 = light only) |
| `brightness` (existing) | With an emission it scales the picture's own light only, not the core, halo or rim |
| `spin(°/s)`, `drift(°/s)` | Turn in the plane of the sky and slow azimuth drift on the image clock (instance age, or world time in profiles — which have no tracks); stop with "motion effects" off |

Luminosity recipes (all with the same texture):

| Look | Settings |
|---|---|
| Solid planet | defaults (`surface(1)`), `silhouette(DISC)` |
| Translucent body | `surface(.35f)` — colors kept, what is behind shows through |
| Dark planet with a glowing atmospheric rim | `brightness(.22f)` (scales the body only) or a dark texture; `emission(Emission.builder().coreWidth(.95f).halo(0xff9ff8ff, 0xff4a50ff, 1.8f, .3f).across(Trail.Curve.points(1, .2f, 0, 0, 0, .2f, 1)).body(1).build())` — `across` is read as a radial profile (center = curve at 0.5, edge = 1) |
| Soft pastel moon | pastel texture, a faint halo `coreWidth(.95f).halo(0xffffc8dc, 0xffb070c0, .45f, .45f)` with a soft rim curve so the middle keeps its colors |
| Intense neon star | `surface(0)`, `core(0xffff4fc8, 3).coreWidth(.6f)`, `halo(..., 1.3f, 2.6f)`, `whiteHot(0)` (stays saturated) |
| White-hot sun | `core(0xffffffff, 4)`, `whiteHot(.9f)`, a warm halo |
| Old additive glow | `surface(0).brightness(1.4f)` |
| Breathing light | `Emission...track(Emission.Param.GAIN, "pulse")` with a looping timeline track |

Bright objects are never forced transparent or white: opacity (`surface`, `opacity`), brightness and emission are
separate numbers, and white only appears through `whiteHot` or a white core.

Rings: draw the planet between two halves of the ring (`order(298)` back half, planet 300, `order(302)` front half),
same direction, size ×2 for a 2:1 ring image, same `roll` and `drift`.

## 3b. Square stars

`StarField.Builder.square(true)` (`square()`): flat square stars like the vanilla ones instead of soft round points;
size, brightness, color, twinkle, spin and reactions unchanged. One uniform in the existing star shader.

## 4. Nebula arcs: rainbow-like arcs, halos and ribbons

```java
Nebula.arc(150, -28, 64, 3.4f)                 // ring around (azimuth, elevation), radius, half width (degrees)
    .spectrum(0x90ff6f8f, 0x90ffb46a, 0x90fff27a, 0x9079f0a0, 0x9070b8ff, 0x90b98cff) // inner -> outer edge
    .blend(SkyBlend.LUMINOUS).build();
Nebula.arc(20, -38, 74, .6f).wisps(.55f).spin(.35f).blend(SkyBlend.LUMINOUS).build(); // a luminous ribbon
```

`Shape.ARC`, `arc(...)`, `radius()`, `spectrum(int...)` (2..6 stops), `wisps(0..1)` (seeded noise strands; 0 =
smooth). It reuses the band's sphere mesh and shader (a few extra uniforms); every nebula reaction (daylight,
atmosphere, darkening, horizon, order, spin, tracks) applies. Auroras stay `Sky.aurora()`.

## 5. Composition summary

Draw order at `AFTER_SKY` (lower first): backgrounds → nebulae 100 → arcs/ribbons (any order you give) → star fields
200 → solid celestial replacements 250 → images 300 → `SkyImage.Layer.FRONT` images over the procedural `Sky` layers.
Each object's `order` moves it. Additive replacements (surface 0) stay at the vanilla stage under the vanilla stars.
Hiding or replacing the vanilla sun and moon stays independent (`Celestial.hidden`, `vanillaSun(false)`,
`vanillaMoon(false)`, `vanillaSky(false)`). Transitions, dimension profiles, Timeline and World Events are unchanged.
Nothing here touches gameplay light, time or weather.

## 6. Performance

No new pass, buffer or budget. Ordered replacements are at most 2 per body (the existing `MAX_DRAWN`), drawn with the
existing static quad and core shader, once more into the coverage layer when the sky passes run. The sprite data row
grows from 8 to 16 texels (one 16 × 128 RGBA32F texture); the extra texels are fetched only by images with a body.
Images with an emission grow their quad by the halo; arcs cost the pixels of the band mesh with an early discard
outside the ring. Quality profiles and caps are unchanged.

## 7. VFX Sample 1.15.3

| Command | What it shows |
|---|---|
| `/vfxsample celestial garden` | **Celestial Garden** (Vanilla++): a square rose-gold pixel sun and a square lavender pixel moon (vanilla layouts and phases, solid, with round glowing halos), pixel planets (a ringed giant drifting between its ring halves, a dark world with a bright cyan rim, rose, amber and frost moons), three colored pixel sparkles (one breathing), three square tinted star layers at three speeds, two luminous veils, a faint rainbow arc, three wispy ribbons turning slowly, a gentle aurora and a subtle tint. Best at night |
| `/vfxsample celestial luminosity` | The same **round painted** moon (SMOOTH, DISC) six times over a dense star field (face south, left to right): solid, translucent, dark with rim, saturated core and halo, white-hot, additive glow |
| `/vfxsample celestial stop` / `reset` | Fade out / end |

Code: `examples/vfx-sample/.../celestial/CelestialGarden.java`, `CelestialLuminosity.java`; textures from
`scripts/make_garden_textures.py` (a pixel-art set `px_*` and one painted moon). The 0.16.1 lab demos are kept
unchanged; `dramatic`'s void moon (`Blend.ALPHA`) now hides the stars.

## 8. Limitations

- Bodies are at infinity (no parallax); no real-time 3D planets: a 3D look comes from the painted texture or from a
  flipbook / impostor (`SkyImage.sheet`, `SkyImpostor`).
- An ordered replacement is drawn after the vanilla stars and the star fields; a star field given an order above 250
  is drawn over it (by design: order decides).
- `DISC` assumes a round body centered in the picture (or the celestial cell); irregular bodies keep `TEXTURE`.
- Emission on images and replacements reads `across` as a radial profile (8 samples) and ignores `along`, `offset` and
  the selective bloom (trails only): the analytic halo is the diffusion. The halo is full under the core width
  (Emission's definition): use `across` to keep it on the limb.
- Shaderpacks are still not validated for the sky objects or the celestial stage.
