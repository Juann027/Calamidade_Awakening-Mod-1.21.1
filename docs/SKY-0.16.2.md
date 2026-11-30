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

## 9. Hotfix B — celestial motion and anchoring

Engine 0.16.2 (same version), VFX Sample **1.15.4**. One shared motion descriptor, `SkyMotion`, for every sky object.
It generalizes the orbit math the `Celestial` custom orbits already used: there is one formula
(`SkyMotionMath.orbitPoint`), and `CelestialMath.onOrbit` now calls it. No new pass, packet, buffer or budget, and no
change to appearance, emission, filtering or budgets. Objects without a motion behave exactly as before.

### 9.1 The model

A motion is a rotation of the object's own frame (object to world), resolved once per frame on the client from the
clock:

| Mode | Factory | Directions of the object are… |
|---|---|---|
| `FIXED` | `SkyMotion.fixed()` | world directions (default of images and impostors) |
| `CELESTIAL` | `SkyMotion.celestial()` | the directions seen at midnight, turning with the vanilla stars (default of star fields and nebulae; `celestial(true)`) |
| `ORBIT` | `SkyMotion.orbit(periodTicks)` | relative to a point on its own great-circle orbit |
| `FOLLOW` | `SkyMotion.follow(SkyAnchor)` | relative to a parent's point (sun, moon, another object) |
| `SATELLITE` | `SkyMotion.satellite(SkyAnchor, radiusDegrees, periodTicks)` | relative to a point circling the parent |

For the relative modes, azimuth 0 and elevation 0 is the moving point. Azimuth goes to its right (on an orbit, the
direction of travel) and elevation goes up. A `SkyImage`/`SkyImpostor` whose builder never set a direction sits on the
point. A star field, a constellation or a nebula authored around (0, 0) moves as one group: one rotation per frame, not
one orbit per star. Timeline tracks (azimuth, elevation, roll, size, rotation), spin and drift still work inside the
moving frame.

`orbit(24000)` on the world clock moves exactly like the vanilla sun: zenith at day time 6000, setting in the west.
`inclination` tilts the plane about the east-west axis (like `Celestial.Builder.inclination`). `node` turns it about
the vertical. `phase` shifts it along the path.

### 9.2 API (actual signatures)

```java
// dev.calamidade_awakening.api.v1
public final class SkyMotion {
    public static final int MAX_DEPTH = 4;
    public static final float MAX_SPEED = 1000, MIN_PERIOD = 20, MAX_PERIOD = 24_000_000, MAX_RADIUS = 90;
    public enum Mode { FIXED, CELESTIAL, ORBIT, FOLLOW, SATELLITE }
    public enum Fallback { HIDE, FIXED }
    public static SkyMotion fixed();
    public static SkyMotion celestial();
    public static Builder orbit(float periodTicks);
    public static Builder follow(SkyAnchor parent);
    public static Builder satellite(SkyAnchor parent, float radiusDegrees, float periodTicks);
    // accessors: mode(), parent(), period(), inclination(), node(), phase(), orientation(), radius(), speed(),
    // retrograde(), clock(), inheritRotation(), inheritVisibility(), fallback(), relative()
    public static final class Builder {
        Builder inclination(float degrees);   // -90..90
        Builder node(float degrees);          // orbit: azimuth of the node
        Builder phase(float degrees);         // along the orbit or the satellite circle at time 0
        Builder orientation(float degrees);   // roll of the moving frame
        Builder retrograde();
        Builder speed(float multiplier);      // (0, 1000]: accelerated motion for inspection
        Builder clock(SkyImage.Clock value);  // WORLD (day clock, default) or INSTANCE (effect/event age)
        Builder inheritRotation(boolean value);   // default true
        Builder inheritVisibility(boolean value); // default false
        Builder whenMissing(Fallback value);      // default HIDE
        SkyMotion build();
    }
}
public final class SkyAnchor {
    public enum Kind { SUN, MOON, OBJECT }
    public static SkyAnchor sun();
    public static SkyAnchor moon();
    public static SkyAnchor object(String id);   // [a-z0-9_], up to 64
    public Kind kind();
    public String id();
}
// SkyImage, SkyImpostor, StarField, Nebula (builders and accessors):
Builder id(String value);         Builder motion(SkyMotion value);
String id();                      SkyMotion motion();       SkyMotion effectiveMotion();
```

### 9.3 Hierarchy rules

- **Parents:** `SkyAnchor.sun()` / `moon()` are the bodies the player sees. That is the dominant `Celestial` replacement
  when one holds at least half of the body, on its own custom orbit, vanilla orbit (with its `ORBIT` offset) or fixed
  spot; otherwise the vanilla body. `SkyAnchor.object(id)` is another sky object with that `id`. It is looked up in the
  same effect instance, global event or profile state first, then across every active source (the most important
  first).
- **Attachment point:** a child attaches to the parent's own point: a picture's direction (tracks and drift included),
  a cloud nebula's center, or a star field's (0, 0).
- **Resolution:** parents are resolved before children, once per frame, and shared. A planet and its rings use one
  orbital calculation; the rings `FOLLOW` the planet.
- **Limits:** chains are at most `MAX_DEPTH` = 4 links. Chains are checked before resolution, so the result never depends
  on order. A cycle, a deeper chain, a missing parent, or the sun/moon in a dimension without them uses `Fallback.HIDE`
  (not drawn) or `Fallback.FIXED` (directions read as world directions).
- **Inheritance:** a child always takes the parent's position. It takes the parent's orientation unless
  `inheritRotation(false)`, in which case it stays upright. It takes the parent's visibility only with
  `inheritVisibility(true)`: the object's weight times the parent's, or times the share of the sun/moon that is not
  hidden. The object's own daylight, horizon and opacity reactions always apply, so a constellation can follow the moon
  and still show only at night.
- **Satellites:** a satellite of an object parent is drawn just above the parent's draw order, or just below it on the far
  half of an inclined circle (it passes behind the planet).
- **Clocks:** `WORLD` is the client's day clock (the same on every client, in step with `/time` and the celestial
  orbits). `INSTANCE` is the effect's or global event's age; a profile has no instance and uses the world clock.
- **Motion effects off:** orbits and satellites keep moving, because they are sky positions like the sun's. Only spin and
  drift stop, as before.

### 9.4 Compiled examples

```java
// examples/vfx-sample/.../celestial/CelestialOrbits.java (abridged; /vfxsample celestial orbits [normal|fast|faster])
SkyImage amber = SkyImage.of(TEX + "px_amber_moon.png").size(7).id("amber")
    .motion(SkyMotion.orbit(48000).inclination(35).node(40).phase(-20).speed(speed).build()).build();
SkyImage giant = SkyImage.of(TEX + "px_giant.png").size(18).id("giant").order(300)
    .motion(SkyMotion.orbit(72000).inclination(-22).node(-35).phase(15).speed(speed).build()).build();
SkyMotion onGiant = SkyMotion.follow(SkyAnchor.object("giant")).build();
SkyImage ringBack = SkyImage.of(TEX + "px_giant_ring_back.png").size(36).order(298).motion(onGiant).build();
SkyImage ringFront = SkyImage.of(TEX + "px_giant_ring_front.png").size(36).order(302).motion(onGiant).build();
SkyImage moonlet = SkyImage.of(TEX + "px_rose_moon.png").size(3.2f)
    .motion(SkyMotion.satellite(SkyAnchor.object("giant"), 16, 2400).inclination(70).speed(speed).build()).build();
StarField lyre = StarField.catalog()                       // authored around (0, 0) = the moon
    .star("a", 10, 6, -2.5f, 0xffd8f4ff).star("b", 14, 10, -1.6f, 0xffbfe8ff) /* ... */
    .constellation(0x7090c0ff, "a", "b", "c", "d", "a")
    .motion(SkyMotion.follow(SkyAnchor.moon()).build()).build();   // daylight 1: night only
Nebula path = Nebula.arc(40, -35, 90, .25f) /* the amber orbit's path: pole at (node, -inclination) */ .build();
```

```java
// examples/vfx-sample/.../celestial/examples/OrbitalProfile.java — dimension profile (/vfxsample sky orbits)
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
```

### 9.5 Performance

The resolver runs only when some active sky object has a motion; otherwise nothing is computed. It does one pass over
the frame's sky objects (a few small 3 × 3 rotations each) with memoized parents. Star fields and nebulae move with the
one object frame they already had. There is no per-star work and no new GPU resource.

### 9.6 Limitations

- `Celestial` replacements cannot themselves follow another object: they keep their vanilla, custom or fixed orbits,
  and other objects can follow them.
- Sky layers (`Sky.*`) keep their own anchors (`onSun()`, `onMoon()`, directions); they are not part of the motion
  hierarchy.
- An object follows at most one parent; there is no gravity or orbital physics.
