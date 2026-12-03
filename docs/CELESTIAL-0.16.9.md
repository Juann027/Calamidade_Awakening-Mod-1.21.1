# Advanced Celestial Rendering (0.16.9 Experimental)

Engine **0.16.9**, VFX Sample **1.16.6**. Analytic solid bodies in the sky: spheres, cubes and ellipsoids shaded per
pixel with directional light, phases from geometry, terminators, limb, procedural or image surfaces, clouds, city
lights, atmospheres, rings, stellar granulation, flares and pulsation, in pixel-art or smooth styles. One descriptor,
`Celestial.Solid`, hosted by the two existing sky systems: **sky images** (`SkyImage.body`, any number of bodies with
motion, anchors, order and caps) and **sun/moon replacements** (`Celestial.sun()/moon().solid(...)`). No new pass, FBO,
packet, world light or per-body draw call. Public API: additive only; no network channel added or changed.

Related chapters: [CELESTIAL-0.16.1.md](CELESTIAL-0.16.1.md) (sun and moon overrides), [SKY-0.16.2.md](SKY-0.16.2.md)
(composition, motion and anchors), [EMISSION-0.16.1.md](EMISSION-0.16.1.md) (coronas), [CEU-PERSONALIZADO.md](CEU-PERSONALIZADO.md)
(sky images and the sprite batch).

## 1. Functional overlap audit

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

## 2. API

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

## 3. Architecture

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

## 4. Composition

- An opaque body writes coverage = its silhouette, so it occludes stars, nebulae and other bodies drawn before it
  (lower `order`); halos, atmosphere glow and flares are additive and extend past the silhouette.
- Ordering: images default to 300, solid sun/moon replacements to 250 (in front of nebulae 100 and stars 200). Set
  `order` to put a moon behind a planet; satellites keep their own order (a moon passing behind a giant needs a lower
  order than the giant).
- Daylight, weather, horizon fade, `SkyDarkening`, dimension `SkyProfile` states and `WorldEvent`s compose as for any
  sky image or replacement. Profile replacements use the constant state (tracks need an effect timeline).
- Inactive cost: without a solid the shaders take the old path (one flag read), no row is packed and nothing is admitted.

## 5. Budgets and performance rules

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

## 6. Celestial Laboratory (VFX Sample 1.16.7)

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

## 7. Tests

- `./gradlew testSolids` (pure, also in `checkBudget`): API validation and defaults, compatibility without a solid,
  silhouettes of every shape under rotation, phases from geometry (opposition, quadrature, crescent, gibbous,
  proximity, calendar), continuity along an orbit, admission and caps per profile, row layout, shader wiring.
- `node scripts/solid_preview.cjs build/solid-preview.json` after `./gradlew -q solidPreviewData > build/solid-preview.json`:
  compiles and links `sky_sprite` and `celestial` as GLSL ES, compares the GLSL silhouette with the Java mirror on 108
  probes, shades the scenes with the real `casShade` into a contact sheet ([celestial-previews/sheet.png](celestial-previews/sheet.png)).
- `xvfb-run -a ./gradlew testCosmosGame` (needs `testGame` and the vfx-sample built): inactive cost, every analytic demo
  through the canonical paths, both hosts, the four profiles under `stress 96`, and (1.16.7) that every canonical,
  legacy flat and `cosmos` path parses and that the `cosmos` alias starts and stops the same entry. Report in `run/test-cosmos/calamidade-cosmos.txt`.

## 8. Measured results (software rendering)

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

## 9. Limitations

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
