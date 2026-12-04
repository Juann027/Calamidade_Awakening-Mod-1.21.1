# Materials & Emission

> **Canonical system chapter** (since 0.17.2). It consolidates the former chapters `EMISSION-0.16.1.md`, `MATERIAL-0.16.4.md`, kept verbatim below as numbered parts (older parts are in Portuguese and are not translated, per the language policy). The old file names remain as short redirect pages.

## At a glance

- **Use it for:** the luminous look of trails, beams, lights, primitives and particles (core, halo, gradients, white-hot, bloom) and procedural energy surfaces (plasma, electric filaments, coronas, cells, runes, streaks); world-space glow geometry.
- **Public API:** `Emission` (on `Trail`, `Beam`, `Light`, `Primitive`), `EnergyMaterial` (`Emission.Builder.material`), `Primitive` (`Effects.primitives`: billboards, flares, discs, rings, planes, columns), `Timeline.Builder.oscillator`.
- **Engine code:** `client/EmissionGlow` (shared selective bloom), `client/TrailEmission`, `shaders/include/calamidade_emission.glsl` (single source; copied to `shaders/fx/` at build time since 0.17.2); pure mirrors `api/EmissionMath`, `api/EnergyMaterialMath`, `api/EmissionRows`, `api/PrimitiveMesher`.
- **Tests:** `./gradlew testEmission`, `./gradlew testMaterials`, `xvfb-run -a ./gradlew testMaterialsGame`, `node scripts/emission_preview.cjs`, `node scripts/material_preview.cjs`.
- **Lab:** `/vfxsample emission <demo>`, `/vfxsample material <demo>`.
- **Related:** [Trails & Ribbons](TRAILS.md), [Beams](BEAMS.md), [Lighting](LIGHTING.md), [Particles](PARTICLES.md).

## Agent notes

Task guidance moved here from `AGENTS.md` and the `calamidade-efeitos` skill in 0.17.2 (load it only when working on this system).

### From AGENTS.md — Material & Emission (0.16.4 experimental)

Use [docs/systems/MATERIALS_EMISSION.md](#part-2--material--emission--0164-experimental) before writing energy GLSL or custom glow geometry. Reach for the
public API first: `EnergyMaterial` (procedural patterns attached with `Emission.Builder.material`), the emission rim,
heat and texture detail, world-space `Primitive`s (`Effects.primitives`: billboards, streaks, planes, discs, rings,
tapered columns, flares, drawn in the trail lane's batches with the same rows and bloom), `Light.sourceRadius` and
`highlight`, and `Timeline.Builder.oscillator` to keep emission, light, beams and distortion in step. A row without the
0.16.4 flags is read exactly like a 0.16.1 row; the GLSL in `calamidade_emission.glsl` has a pure Java mirror
(`EmissionMath`, `EnergyMaterialMath`): change one, change the other and run `testMaterials` and
`node scripts/material_preview.cjs`. The 0.16.3 Impact & Distortion work was manually approved by the maintainer.

### From the effect skill — Materials, primitives and synchronized light (0.16.4)

Read docs/systems/MATERIALS_EMISSION.md before writing an energy shader or a custom glow mesh. For flowing plasma, electric
filaments, coronas, rings, runes or streaks use `EnergyMaterial` (`plasma()`, `electric()`, `corona()`, `runic()` or
your own layers) through `Emission.Builder.material`, on trails, beams and primitives. For star cores, flares, discs,
ground rings, sigil planes, energy bars and tapered columns use `Effects.primitives(id, Primitive...)` (after register
and timeline); they share the trail lane's batches, rows and bloom. Give the white-hot center with `Emission.heat`, the
outline with `rim`, keep textures readable at high intensity with `textureDetail`. For large emitters use
`Light.sourceRadius` (and `highlight` for wet or metallic sheen). Drive emission GAIN, material amounts, light intensity,
beam and distortion from the same `Timeline.Builder.oscillator` track to keep them in step. Reference composition:
examples/vfx-sample/.../material/MaterialLab.java (`/vfxsample material hero`).

### From the effect skill — Luminous look: Emission (optional, 0.16.1, experimental)

- For energy, neon, plasma, fire or glowing rims use `.emission(Emission...)` on the `Trail`, `Beam` or `Light` builder. Never stack copies of a trail, raise `intensity` until it clips, or write a custom shader for glow. Chapter `docs/systems/MATERIALS_EMISSION.md`; lab `/vfxsample emission <demo>`; examples `NeonTrail`, `EmissiveBeam`, `NeonCookie`.
- Start from `Emission.builder()` (or `Emission.neon(argb)` / `Emission.plasma(argb)` and adjust): `core(color, intensity)` + `coreWidth` + `coreFalloff`; `halo(inner, outer, intensity, spread)` (+ `haloFalloff`); `body(intensity)` (the host's own color); `along(Trail.Curve)` head→tail decay (independent of the opacity), `across`/`offset` for asymmetric sweeps or bright edges (`across(Curve.points(1, .25f, 0, 0, 0, .25f, 1))` = luminous rims), `gradient(...)` longitudinal tint, `mask(LUMINANCE|CHANNELS)` for texture-driven regions, `track(Emission.Param..., "track")` for timeline animation.
- White is a choice: `whiteHot(0)` keeps a saturated hue at any intensity, `whiteHot(.6..1)` overexposes the hottest part; a white core only with `core(0xffffffff, …)`.
- Intensities are linear energy and the host intensity multiplies them: keep the trail/beam/light intensity near 1 with an emission. Daytime: `backdrop(.2f..5f)` keeps saturated colors from washing out (trails, beams).
- Diffusion: the analytic halo is always available; `bloom(strength, radius)` adds the shared selective bloom (trails only; LOW drops it, BALANCED reduces it). Lights illuminate the world and are a separate, budgeted choice: an emissive trail never creates lights.
- Ink, smoke, dark energy: keep `Trail.Blend.ALPHA` (or `PREMULTIPLIED`) — the body covers and the emission glows on top; or no emission at all.

## Parts

1. [Emission 0.16.1 — shared emissive composition (experimental)](#part-1--emission-0161--shared-emissive-composition-experimental) — from `EMISSION-0.16.1.md`
2. [Material & Emission — 0.16.4 Experimental](#part-2--material--emission--0164-experimental) — from `MATERIAL-0.16.4.md`

---

## Part 1 — Emission 0.16.1 — shared emissive composition (experimental)

Engine **0.16.1 Experimental** (hotfix part A on top of 0.16.0 Combat VFX phase 1), VFX Sample **1.15.1**, Minecraft
1.21.1, NeoForge 21.1.267, RimuLib 1.3.0. Branch `claude/elegant-davinci-pe8a54`. Additive public API, no network
change. Part B (celestial body removal and replacement) is separate and **not** part of this chapter.

### 1. The problem and where it came from

Trails, beams and lights were technically correct but often looked like flat colored geometry. The investigation found
causes in the renderer itself, not only in the demonstration materials:

| Where | What happened |
|---|---|
| `trail.fsh` (0.16.0) | `rgb = texture × vertexColor × intensity`, all in display (sRGB) space, then added. Above 1 each channel clipped on its own, so a saturated cyan `(0.33, 0.67, 1) × 3` became `(1, 1, 1)`: intensity bought white, not luminance. |
| Trail vertices | Colors are 8-bit sRGB per vertex and interpolated in display space; a red→green gradient dips to a dark olive in the middle (the pure test measures a 50% luminance dip). |
| Trail cross-section | One flat band with a soft edge (`smoothstep` on the edge distance): no core, no colored interior, no halo outside the geometry. |
| `beams.fsh` | Fixed white core, `scene + light` then the 8-bit frame clips per channel; the only way to look brighter was to wash out. |
| `lights.fsh` EMISSIVE | Light summed in display space, then the excess above white was always spilled into the other channels (`over × 0.5`): every strong projection turned white, and high intensity flattened the cookie's detail. |
| RimuLib 1.3.0 | Its post chain ping-pongs in `RGBA16F` (values above 1 survive between passes) but the final composite writes the game's 8-bit frame. Its bloom is screen-wide (`ScreenFx.bloom`, prefilter by "light added by the passes"); it cannot select individual effects, and trails are drawn as world geometry before it, so they are part of the "original" image it compares against. |

What did **not** cause it: the trail geometry, history, sampling and budgets (unchanged), and the quality profiles.

### 2. Three separate concepts

1. **Emissive appearance** — how the effect itself glows: the new `Emission` (this chapter). Drawn even when no light is
   cast on the world.
2. **Optical diffusion** — glow around bright things: the **analytic halo** of an `Emission` (always available, inside
   the effect's own draw) and, for trails, the opt-in **shared selective bloom** (§6).
3. **Illumination** of surrounding surfaces — only `Light` does it. An emissive trail never creates lights by itself;
   lights stay a separate, budgeted choice (`Effects.lights`). No automatic light linking was added.

### 3. API (actual signatures)

```java
public final class Emission {                       // dev.calamidade_awakening.api.v1
    public static final float MAX_INTENSITY = 16f, MAX_SPREAD = 4f, MAX_BLOOM = 4f;
    public static final int MAX_STOPS = 8;
    public enum Falloff { SHARP, LINEAR, SMOOTH, GAUSSIAN, EXPONENTIAL, INVERSE_SQUARE }
    public enum Mask { NONE, ALPHA, LUMINANCE, CHANNELS }
    public enum Param { CORE_INTENSITY, CORE_WIDTH, HALO_INTENSITY, HALO_SPREAD, BODY, WHITE_HOT, BLOOM, OFFSET, GAIN, BACKDROP }
    public record State(float coreIntensity, float coreWidth, float haloIntensity, float haloSpread, float body,
                        float whiteHot, float bloom, float offset, float gain, float backdrop) {}

    public static Builder builder();
    public static Emission none();                 // body only: linear light + hue-preserving tone, nothing added
    public static Builder neon(int argb);          // starting points, fully adjustable
    public static Builder plasma(int argb);

    public static final class Builder {
        Builder core(int argb, float intensity);    // 0..16, linear light
        Builder coreWidth(float fraction);          // 0..1 of the half-width
        Builder coreFalloff(Falloff value);
        Builder halo(int inner, int outer, float intensity, float spread);   // spread 0..4 half-widths past the edge
        Builder haloFalloff(Falloff value);
        Builder falloff(Falloff core, Falloff halo);
        Builder body(float intensity);              // the host's own color, 0..16
        Builder along(Trail.Curve curve);           // emission intensity head→tail / start→end (opacity independent)
        Builder across(Trail.Curve curve);          // emission across: 0 left edge (sweep base) .. 1 right edge (tip)
        Builder offset(float value);                // core moved across, -1..1
        Builder gradient(int... argb);              // longitudinal tint of core and halo, 1..8 stops, linear light
        Builder whiteHot(float amount);             // 0 hue preserving .. 1 overexposed
        Builder backdrop(float amount);             // 0..1 darkening behind the body (trails, beams)
        Builder bloom(float strength, float radius);// opt-in selective bloom (trails), 0..4, 0..1
        Builder mask(Mask value);                   // what the trail texture controls
        Builder track(Param param, String track);   // Timeline animation
        Emission build();
    }
    // getters for every setting, sample(Timeline.Sampler), validate(Timeline), maxSpread(), blooms(),
    // gradientLinear(t, out), and the color helpers toLinear(int), toDisplay(float), linear(int, float[]),
    // linearRamp(int[], float, float[])
}

Trail.Builder emission(Emission value);   Trail.emission()      // null = the 0.16.0 path
Beam.Builder  emission(Emission value);   Beam.emission()       // null = the 0.9 look
Light.Builder emission(Emission value);   Light.emission()      // null = the 0.15 look
```

Every setter validates its range (`IllegalArgumentException` with the reason), like the rest of the API. Tracks are
checked against the host effect's timeline by `Effects.trails/beams/lights` through the host's `validate`.

#### Defaults and intent

`Emission.builder().build()` and `Emission.none()` add nothing: body 1, no core, no halo, white-hot 0, no bloom, mask
`ALPHA`. A white core is never imposed: `core(0xffffffff, …)` is a choice, `neon(argb)` uses a core of the same hue.
Saturated, subtle, sharp, soft, asymmetric and non-emissive looks are all expressible; there is no fixed "neon" style.

### 4. The composition model

For a transverse coordinate `d` (0 on the core line, 1 at the visible edge of the shape, beyond for the outer halo),
in **linear light**:

```
core  = coreColor × coreIntensity × falloff(d / coreWidth)
halo  = mix(inner, outer, h) × haloIntensity × (d ≤ coreWidth ? 1 : falloff(h)),   h = (d − coreWidth) / (1 + spread − coreWidth)
body  = hostColor × body                                    (inside the shape)
light = (core + halo) × across(x) × along(t) × tint(t) + body
```

Falloffs all start at 1 and reach exactly 0 (`EmissionMath.falloff`, mirrored in GLSL); the pure tests check
monotonicity and continuity (largest step per 1/1000 of the radius) and continuity of the whole profile across the core
edge.

**Tone (display).** Colors below 0.6 pass unchanged (the creator's exact colors at ordinary intensity). Brighter light
is compressed by its **largest channel** with a Reinhard shoulder, so channel ratios — hue and saturation — are kept
at any intensity (`(0, 0.5, 1) × 100` stays a pure azure). `whiteHot` then moves `w = whiteHot × (1 − e^(−1.5 × excess))`
of the result toward neutral: 0 never washes out, 1 behaves like an overexposed camera. The shoulder keeps gradation at
high energy (2× ≈ 0.91, 10× ≈ 0.98), so a hot core still reads brighter than its body. The result is converted to
display with the exact sRGB transfer.

**Intensities.** Core, halo and body intensities are linear energy. The host's own brightness (trail `intensity`, beam
and light intensity and weight) multiplies core and halo linearly; the trail body keeps the 0.16.0 meaning of the trail
intensity (a display brightness, applied as `intensity^2.2`). Practical rule: with an emission keep the host intensity
near 1 and put the energy in the emission (a beam at intensity 4 *and* a core of 2.5 is ten times the energy and reads
as a saturated flat band).

**Backdrop.** Additive light can only brighten, so over a bright daytime sky any saturated color drifts toward white.
`backdrop(0.2..0.5)` darkens what lies behind the body first; the outer halo never darkens.

### 5. Trails

* **Path selection.** A trail without an emission is meshed and drawn exactly as in 0.16.0 (same shader branch, same
  blend). With an emission, each vertex carries its emission row and its normalized age in a new `UV2` attribute
  (`TrailBudget.VERTEX_BYTES` 28 → 32), and the fragment shader reads the trail's row from a small `RGBA32F` texture
  (`TrailEmission`, 41 texels per drawn emissive trail: parameters, linear colors × intensities, the across curve and two
  16-entry tables — longitudinal tint × intensity and the body gradient in linear light). Rows are rebuilt every frame
  (timeline tracks), the per-trail constant tables are cached. No trail gets its own draw call or shader.
* **Halo geometry.** An outer halo widens the same quad by `1 + spread` around the center line (motion and path
  ribbons) or past the tip only (sweeps: a halo past the hilt would cross the pivot and fold consecutive quads). The
  shader maps the widened quad back to body coordinates, so the body, its texture (V is recomputed from the body
  coordinate, frames included) and a sweep's real swept surface stay exactly where they were. Bounds and frustum
  culling include the halo. LOW caps the spread at one half-width instead of dropping it.
* **Blending.** Every emissive trail uses the premultiplied function (`ONE, ONE_MINUS_SRC_ALPHA`): an additive trail
  writes alpha 0 (identical to additive light) or its backdrop; `ALPHA` and `PREMULTIPLIED` trails keep their covering
  body (ink, smoke, dark energy) with core and halo added on top, so `across(Curve.points(1, .25f, 0, 0, 0, .25f, 1))`
  gives a dark trail with luminous rims.
* **Texture masks.** `ALPHA` (default): holes do not glow. `LUMINANCE`: bright texels glow. `CHANNELS`: red drives the
  core, green the halo, blue the body (alpha = coverage); scrolling (`uvScroll`) or sprite sheets animate the luminous
  regions (lab demo `mask`, texture generated by `scripts/make_emission_textures.py`).
* **Longitudinal vs transverse.** The trail gradient is the body color along the lifetime; `Emission.gradient` tints
  core and halo along it; `along` is the head-to-tail emission decay, independent of the opacity curve; `across` and
  `offset` distribute emission across the width (asymmetric weapon sweeps).

### 6. Selective bloom (trails)

RimuLib 1.3.0 offers no per-effect render targets and its bloom is global, so the engine owns a small shared glow
buffer (`EmissionGlow`):

1. Only trails whose emission has `bloom > 0` contribute. Runs that contain at least one such trail are drawn a second
   time into an `RGBA16F` buffer the size of the frame, with the frame's own depth attached read-only (the glow is
   occluded exactly like the trail). Non-blooming rows discard there. Energy is tone-bounded before it spreads (a very
   intense core blooms like a merely bright one), alpha carries luminance × radius.
2. A 13-tap downsample chain (`emission_bloom_down`, one pass per mip level, each a quarter of the previous) builds a
   stable, alias-free pyramid (a box `glGenerateMipmap` pulsed and lumped along moving lines; see §10).
3. One full-screen composite (`emission_bloom`) reconstructs each level with a cubic B-spline, weights the levels
   around the energy-weighted radius of the neighbourhood and adds the glow once (`ONE, ONE`).

One buffer, one chain and one composite per frame whatever the number of glowing trails; no allocation before the first
glowing trail; release after 600 idle frames, on resource reload and at logout. Levels per profile: LOW none (analytic
halo only), BALANCED 4 (strength × 0.85), HIGH 5, ULTRA 6; × the screen-effects accessibility intensity.

**What it is not:** this is genuinely selective, but it is not an HDR pipeline. The glow is computed in linear light and
tone mapped before it is added to the game's 8-bit frame; beams use their analytic halo (they are already screen-space,
distance-based glow), lights illuminate surfaces and never bloom.

### 7. Beams

`Beam.Builder.emission`: the beam keeps its widths (core width = core, halo width = visible edge), pulses, wave,
noise, reveal and attached-to-viewer behavior. The emission gives the core its color and falloff, a colored body (the
beam's halo color × `body`, smooth radial falloff), an inner-to-outer halo reaching `spread` past the halo width,
longitudinal tint and intensity from start to end, `whiteHot` and `backdrop`. Emissive beams are summed separately and
composed over the scene in linear light with the hue-preserving tone; pixels without emissive light are untouched.
Emission core width, offset, across, mask and bloom do not apply to beams.

### 8. Lights

`Light.Builder.emission` is opt-in per light; the 0.15 Light Engine (five phases, budgets, tiles, atlases, coverage
first, culling) is unchanged, and lights without an emission keep their exact path. The profile runs across the light:
from the center of a spot or projector image to its edge, otherwise along the distance-gradient position. The body is the
light's own color and distance gradient, linearized. **EMISSIVE** lights tone *color × attenuation* per light, then
multiply by the cookie coverage, so the hue stays saturated, white appears only where `whiteHot` asks, and the cookie's
detail survives any intensity; the emissive sum is then composed over the lit scene in linear light. **OVERRIDE** tones
its target. ADD, SOFT and SUBTRACT keep their composition and only take the colored profile.

Trade-off, measured in the preview and in game: where the 0.15 path made partial cookie strokes look bright by clipping
them, the emissive path keeps them proportional to their coverage. The image keeps its detail; thin, low-coverage cookies
read less bold at the same intensity (raise the cookie contrast or the intensity, which now stays meaningful up to 8).

### 9. Quality, budgets and cost

* Trail, light and beam budgets are **unchanged**. The vertex grows 4 bytes for every trail (the format is shared).
* Emissive trails cost one data-texture row each (41 texels), a heavier fragment shader (about a dozen `texelFetch`)
  and the halo's extra fill; blooming adds one draw per run that contains a blooming trail, one downsample chain and one
  full-screen composite per frame.
* Measured under llvmpipe (software rendering, 1280 × 720, trend only, not GPU performance), `testTrailsGame`:
  64 non-emissive trails ~30 ms per frame; 64 emissive trails with bloom ~140 ms per frame, CPU preparation ~1–11 ms
  (noisy: llvmpipe rasterizes on the same CPU). Per-pixel work dominates on a software rasterizer; physical GPU cost
  is pending the maintainer's manual testing.
* LOW keeps the composition and drops the bloom; BALANCED reduces the bloom before anything is removed.

### 10. Rendering architecture decisions

* **Shared GLSL, one source.** `shaders/include/calamidade_emission.glsl` (core shaders, `#moj_import`) and a
  byte-identical `shaders/fx/calamidade_emission.glsl` (RimuLib passes, `#include`); `EmissionCheck` fails the build if
  they differ, and `EmissionMath` mirrors the functions in Java for the pure tests.
* **Rows, not uniforms or draw calls.** Per-trail styles live in a data texture indexed per vertex, so styles never break
  batching.
* **Selective bloom in the engine, not in RimuLib.** No dependency added; no pass per effect; idle cost zero.
* **Lessons from the in-game run** (kept as regression checks): `BufferUploader.drawWithShader` resets `Sampler0..11`
  from `RenderSystem`'s shader textures, so a texture set with `ShaderInstance.setSampler` before it is replaced (the
  first run composited the block atlas over the screen); full-screen engine draws set `RenderSystem.setShaderTexture(0)`
  and every bind goes through `GlStateManager`. `testTrailsGame` probes the night sky of every blooming capture.

### 11. Laboratory and compiled examples

`/vfxsample emission <demo>` (VFX Sample 1.15.1, `example.vfxsample.emission.EmissionLab`): comparison demos draw three
identical copies of the same procedural geometry with the same timing — left the 0.16.0 path, center the emission,
right bloom or a named variant — 9 blocks ahead of the player (12 for beams, cookies, combined and the examples).

| Command | Shows |
|---|---|
| `neon`, `plasma`, `fire`, `dark` | saturated neon (no white), white-hot plasma, textured fire with a luminance mask, ink with a violet rim |
| `sharp` | 0.16.0 / sharp blade / soft glow, same colors |
| `gradients` | linear-light longitudinal gradient / plus a transverse gradient and an offset core |
| `mask` | CHANNELS texture without emission / LUMINANCE on an animated sheet / scrolling CHANNELS + bloom |
| `sweep` | procedural weapon sweep, asymmetric emission toward the tip |
| `timeline` | emission tracks heating a neon into white-hot plasma (core, white-hot, spread, bloom) |
| `beam` | 0.16.0 beam / saturated emissive beam / white-hot beam with backdrop |
| `cookie` | 0.16.0 EMISSIVE projection ×4 / emission ×4 / emission ×8 |
| `combined` | emissive sweep with bloom, emissive beam, independent environmental lights |
| `example trail\|beam\|cookie` | the three compiled examples below |
| `stress <count>` | `count` emissive trails with bloom (4 per instance) |
| `list`, `stop` | |

Day and night: `/time set day|night` (the in-game test captures both from the same place and look).

Compiled examples (built with the sample, `examples/vfx-sample/src/main/java/example/vfxsample/emission/examples/`):

```java
// NeonTrail.java — a luminous trail without a custom shader
public static final Emission NEON = Emission.builder()
    .core(0xffff50d8, 3f).coreWidth(.35f)                 // saturated magenta core: no white imposed
    .halo(0xffd040ff, 0xff5010c0, 1.2f, .9f)               // inner violet-pink to outer deep violet, 0.9 past the edge
    .body(.6f)                                             // the trail's own gradient glows at 60%
    .along(Trail.Curve.points(1, .6f, 0))                  // emission decays head to tail
    .backdrop(.35f)                                        // keeps the hue over a bright sky
    .bloom(.7f, .5f)                                       // shared selective bloom
    .build();
Effects.trails(ID, Trail.motion(Point.anchor(0, .2, 0)).width(.3f).lifetime(14).taper(0, 1)
    .gradient(0xffff40d0, 0xffc030ff, 0x00600080).emission(NEON).build());

// EmissiveBeam.java — saturated beam, white-hot only near its source
Effects.beams(ID, Beam.builder(Point.center(0, 1, 0), Point.center(0, 14, 0)).width(.25f, 1.4f)
    .color(0xffffffff, 0xff30ff80).intensity(1.4f).pulses(2, -1, 4)
    .emission(Emission.builder().core(0xff90ffb0, 2.5f).coreFalloff(Emission.Falloff.GAUSSIAN)
        .halo(0xff30ff80, 0xff006040, 1.1f, .6f).body(.5f)
        .gradient(0xffffffff, 0xff80ffb0, 0xff20c080).along(Trail.Curve.points(1.6f, 1, .7f)).whiteHot(.35f).build())
    .build());

// NeonCookie.java — strong neon projection whose cookie keeps its detail
Effects.lights(ID, Light.projector(Point.center(0, 6, 0), 5, 5).cookie("vfxsample:textures/lights/runas.png")
    .color(0xff40e0ff).intensity(6).radius(10).blend(Light.Blend.EMISSIVE)
    .emission(Emission.builder().core(0xff80f0ff, 1.5f).coreWidth(.3f)
        .halo(0xff40e0ff, 0xff1030ff, .8f, .3f).whiteHot(.2f).build())
    .build());
```

### 12. Before and after

Same camera, same geometry, same timing, real game (llvmpipe), night | day; left column 0.16.0:
[neon](../emission-previews/ingame-neon.jpg), [plasma](../emission-previews/ingame-plasma.jpg),
[fire](../emission-previews/ingame-fire.jpg), [dark](../emission-previews/ingame-dark.jpg),
[sharp](../emission-previews/ingame-sharp.jpg), [gradients](../emission-previews/ingame-gradients.jpg),
[mask](../emission-previews/ingame-mask.jpg), [sweep](../emission-previews/ingame-sweep.jpg),
[timeline](../emission-previews/ingame-timeline.jpg), [beam](../emission-previews/ingame-beam.jpg),
[cookie](../emission-previews/ingame-cookie.jpg), [combined](../emission-previews/ingame-combined.jpg),
[profiles LOW / BALANCED / ULTRA](../emission-previews/ingame-profiles.jpg), [occlusion](../emission-previews/ingame-occlusion.jpg),
[stress 64](../emission-previews/ingame-stress-64.jpg).

WebGL (real shaders, synthetic scene, larger and sharper): [trail styles](../emission-previews/webgl-trails-0161.jpg)
(`node scripts/emission_preview.cjs`), [beams and cookies](../emission-previews/webgl-beams-cookies-0161.jpg)
(`node scripts/previa_passes.cjs emissao_feixes emissao_feixes_dia emissao_cookie emissao_cookie_dia`).

### 13. Known limitations

* Not an HDR pipeline: the frame stays 8-bit; additive light over a bright background still saturates (use `backdrop`).
* Selective bloom is for trails only; beams rely on their analytic halo; lights never bloom.
* The glow buffer is full resolution (8 bytes per pixel plus mips, ~9.4 MiB at 1280 × 720) while bloom is in use; it is
  released after 600 idle frames.
* Lights: the emission profile does not widen the light's mask (`spread` only stretches the halo color toward the edge);
  partial cookie strokes are proportional to coverage (§8).
* Emissive trails are about 4.5× the frame time of plain trails under llvmpipe with bloom on 64 trails; GPU cost and
  final artistic approval are pending manual testing on physical hardware.
* `Light.intensity` stays capped at 8 and `Trail.intensity` at 8; emission intensities go to 16.


---

## Part 2 — Material & Emission — 0.16.4 Experimental

Engine **0.16.4 Experimental**, VFX Sample **1.16.1**, Minecraft 1.21.1, NeoForge 21.1.267, Java 21, RimuLib 1.3.0.
Branch `claude/tender-bardeen-x1jevq`, on top of `ea1344f` (0.16.3 Impact & Distortion, manually approved by the
maintainer on an RTX 4060). Additive public API (`checkApiCompat` against 0.16.3: 202 classes and 2 561 members kept),
**no network change**, no new render target, post pass or core shader.

Goal: move the engine toward Shooting Star-class expressive capability (Hyperion, Quasar, SA Series, Solar Flare) in
emissive quality, procedural energy materials, surface illumination and reusable world-space geometry, without
imposing a style. Everything below is opt-in; content that does not use it draws exactly as in 0.16.3.

### 1. Audit: what existed, what limited it

| System | Finding | Engine limit or recipe? | 0.16.4 action |
|---|---|---|---|
| `Emission` (0.16.1) | Core, halo, body, gradients, tone, white-hot, backdrop, bloom (trails). No rim; white only through global overexposure (`whiteHot` also whitens the halo); texture masks applied before the tone, so a bright textured emission saturates its detail away. | Engine | Rim, heat, texture detail (§3). |
| `EmissionGlow` | Selective bloom of trails; composite added with `ONE, ONE` onto the 8-bit frame: overlapping glows over bright cores clip and wash toward white. | Engine | Screen composition (§3.4); primitives join the bloom. |
| Trails (`TrailFrame`, `TrailMesher`, `trail.fsh`) | Batched dynamic buffer, per-host emission rows, draw runs, budgets, bloom — the right infrastructure, but only for ribbons. | — | Reused for primitives and materials (§5). |
| `MeshRenderer` / `AddonLayers.World` | Position-color triangles, additive, one fixed shader: no texture, emission, material, bloom or depth options. | Engine | Left as is (custom geometry hook); primitives cover the reusable cases. |
| `Beam` / `beams.fsh` | Analytic core and halo, emission profile; no rim, no animated pattern. | Engine | Rim, heat, materials in the existing pass (§4). |
| `Light` / `lights.fsh` | Strong budget machinery; every light is a point for its surface response (fixed 0.3 normal wrap, attenuation from the center): a 3-block orb lights a wall beside it like a spark; no highlights. | Engine | Source radius and highlights (§6). |
| Timeline | Keyframe tracks only: periodic pulses need dozens of keys and cannot be shared exactly between lights and emission. | Engine | Oscillator tracks (§7). |
| Celestial / sky objects | Own emission controls (0.16.2). | — | Unchanged (out of scope: Sky Objects & Cinematics). |
| VFX Sample labs | Several earlier looks were limited by the samples (e.g. hand-made white cores) rather than the engine. | Recipe | The new lab uses only public API (§8). |

Depth-based local light occlusion was evaluated and **deferred**: light passing through thin walls is the known visual
limitation, but fixing it needs per-light depth marching against the scene depth (cost per pixel and light) that no
current demo requires.

### 2. Separation kept

1. **Visible radiance**: `Emission` (+ `EnergyMaterial`).
2. **Surface opacity**: the host's blend, the emission `backdrop`, covering bodies.
3. **Surface illumination**: `Light` only (no automatic light from emissive geometry).
4. **Optical glow**: the analytic halo and the opt-in selective bloom.

A bright object does not become white unless `whiteHot`/`heat` asks for it, does not become transparent, and does not
light the world unless a `Light` is attached.

### 3. Emission refinements (`Emission.Builder`)

```java
Builder rim(int argb, float intensity, float width);   // edge light, 0..16, width 0.01..1 of the half-width
Builder heat(float amount);                            // 0..1: white-hot core center, colored core edge
Builder textureDetail(float amount);                   // 0..1: texture mask moved after the tone
Builder material(EnergyMaterial value);                // procedural energy material (§4)
// Params: RIM_INTENSITY, HEAT (new). State gains rim(), heat(); the 0.16.1 constructor is kept.
// Emission.extended(): true when any 0.16.4 control is used (hosts then read the extended data).
```

1. **Rim** — `caeRim(d, width)`: full at the body edge (`d = 1`), smooth inward over `width`, fast outside. Independent of
   core and halo: luminous outlines, dark energy with glowing borders, the limb of a star. Rings get two rims.
2. **Heat** — the core color moves toward white *at its own peak energy* by `heat × coreWeight²`: a smooth
   colored-to-white transition that does not depend on overexposure and leaves the halo saturated. On a FLAT profile the
   whole surface is core, so heat whitens it evenly (use the material's `hot` color for veins instead).
3. **Texture detail** — part of the texture mask (ALPHA, LUMINANCE, CHANNELS) is applied after the hue-preserving tone,
   so detail survives any luminosity (the 0.16.1 fix for cookies, extended to trails and primitives).
4. **Bloom composition** — the shared glow is now composed with the screen function `1 − (1 − scene)(1 − glow)`
   (`ONE_MINUS_DST_COLOR, ONE`) instead of an add: it brightens dark and mid tones exactly as before but can never push
   a bright emissive pixel past white, so overlapping glows keep their hue. This is the only change visible on
   unchanged content (bloom over already bright pixels is slightly weaker); it is not an HDR pipeline.

### 4. Procedural energy materials (`EnergyMaterial`)

```java
EnergyMaterial.builder()
    .layer(EnergyMaterial.layer(Pattern p).scale(u, v).speed(u, v).evolve(rate).sharpness(s)
        .amount(a).target(Target t).op(Op o).space(Space s).build())    // 1..2 layers
    .warp(0..2).distort(0..1).flicker(amount, rate).hot(argb, 0..16)
    .track(EnergyMaterial.Param p, "track")                              // AMOUNT, AMOUNT_2, SPEED, SCALE, WARP, DISTORT, FLICKER, HOT
    .build();
// Starting points (builders): plasma(), electric(), corona(), runic().
// Attached through Emission.Builder.material(...): trails, primitives and beams.
```

* **Patterns**: NOISE, PLASMA (ridged veins), FILAMENTS (thin wandering lines), STREAKS (anisotropic), CELLS (animated
  Voronoi edges), RAYS (noise along U only: corona rays in polar space), RINGS (bands along V), PULSE (bands along U),
  RUNES (procedural glyph grid), TEXTURE (the host's own texture flowed as a layer; addon textures and procedural
  patterns coexist).
* **Composition**: each layer modulates one target (ALL, CORE, HALO, BODY, RIM, GLOW) by MULTIPLY
  (`mix(1, p, amount)`) or ADD (`1 + p × amount`). `warp` bends the coordinates; `distort` wobbles the emissive
  profile itself (plasma/fire edges); `hot` adds a hot color where the patterns peak; `flicker` is evaluated once per host
  on the CPU and multiplies the whole emission.
* **Coordinates**: planar `u` along the host (trail texture U; beam: blocks; streak/column/plane: 0..1 × texture U
  scale) and `v` across (−1..1; beams: halo widths). Polar on radial primitives: angle in turns (the U scale is rounded
  to a whole number so patterns wrap seamlessly) and radius (rings: position across the band).
* **Clock**: the instance's real age (continuous across sustain loops) × `SPEED`.
* **Implementation**: integer-hash value noise (`lowbias32`), 1–4 octaves, no textures, no raymarching. Pure mirror
  `EnergyMaterialMath` (same hash bits; 54 GLSL probes agree to 2.6 × 10⁻⁶). Six texels per host in the existing data
  rows (`EnergyMaterialMath.pack`).
* **Quality**: LOW draws the first layer with 2 octaves; BALANCED/HIGH every layer with 3; ULTRA 4. Colors, silhouette
  and timing are kept.

### 5. World-space primitives (`Primitive`, `Effects.primitives`)

```java
Primitive.billboard(Point at, float size)                 // camera facing, RADIAL
Primitive.streak(Point from, Point to, float width)       // axis billboard, ACROSS, fades
Primitive.plane(Point at, float w, float h)               // FIXED (flat, facing up), FLAT
Primitive.disc(Point at, float radius)                    // camera facing, RADIAL, arc()
Primitive.ring(Point at, float radius, float thickness)   // FIXED annulus, RADIAL, arc()
Primitive.column(Point from, Point to, float radius)      // axis billboard, ACROSS, taper()
Primitive.flare(Point, size, argb, intensity) / flareLayers(...)   // layered flare helper (4 primitives)
// Builder: size, stretch, width, taper, fade, segments, facing(CAMERA|AXIS|FIXED), profile(RADIAL|ACROSS|FLAT),
// orientation(yaw, pitch), roll, spin, arc, color, gradient, colorRamp, intensity, alpha, softness, texture, uvScale,
// uvScroll, frames, pixelated, blend, overlay(), priority, emission, weightPhase, track(Param, ...)
// Params: SIZE, WIDTH, ALPHA, INTENSITY, ROTATION, REVEAL, X, Y, Z, YAW, PITCH, U_OFFSET, COLOR, WEIGHT
Effects.primitives(ResourceLocation id, Primitive... primitives);   // 1..16 per effect, after register/timeline
```

* **One lane, shared batches.** Primitives are meshed by the pure `PrimitiveMesher` into the trail lane's dynamic vertex
  buffer (same vertex format) and drawn by `trail.fsh` in the same draw runs as trails with the same texture, blend and
  depth state. Their style lives in the same per-host data rows (`EmissionRows`, 50 texels; 0.16.1 rows unchanged
  and read exactly as before when no 0.16.4 flag is set). They join the selective bloom with `Emission.bloom`.
* **Exact radial profiles.** Radial primitives carry their position in body radii in the texture coordinates, so the
  shader measures distance per pixel (no tessellation for discs; rings are an annulus of quads, so no pixel inside the
  ring is shaded). Arcs (`arc`, REVEAL) cut the fan and fade at their ends.
* **Anchoring.** Points use the existing conventions (center, anchor, caster, eyes, sockets, aim), resolved every frame
  with partial ticks: moving entities and rig sockets are followed. FIXED orientation follows the instance frame.
* **Depth.** Depth tested without writing depth (like trails); `overlay()` is the explicit artistic exception.
* **Budget.** Own cap per frame (LOW 48, BALANCED 128, HIGH 256, ULTRA 384; test profile 512), HERO and higher
  `Light.Priority` first, then the nearest; culled by full bounds (halo included) against the frustum and the effect range;
  quads count against the trail lane's segment budget and draw-call cap. The trail budgets themselves are unchanged.
  Integration fix: trails and primitives are admitted against that shared segment budget together, by priority (HERO
  first) then distance, before the state ordering of the draw runs (`PrimitiveMesher.quads` gives the exact count), so
  NORMAL primitives cannot starve a HERO trail.
* **Not included** (out of scope): a general 3D model engine, an advanced beam path system, particles. Simple ribbons
  are `Trail.path`/`Trail.through`, which also take materials.

### 6. Light refinements (`Light.Builder`)

```java
Builder sourceRadius(float blocks);              // 0..64: size of the emitting body (Param SOURCE_RADIUS)
Builder highlight(float strength, float sharp);  // 0..4, 1..256: Blinn-Phong highlight (Param HIGHLIGHT)
Light.Surface surface(Timeline.Sampler);         // resolved values; surfaceResponse() tells whether it is used
```

* **Source radius** — attenuation measured from the body's surface (`max(d − r, 0)`) and a normal wrap widening from
  0.3 to 1 as the body fills the surface's view: a large plasma orb lights the wall beside it and faces turned partly
  away, without a hot spot; far away it is the old point light. Points, segments, spots.
* **Highlight** — the light's color × coverage × attenuation × `strength × max(n·h, 0)^sharpness`, added after the lit
  color (independent of the surface albedo): dark wet stone catches a reflection of an energy source. Normals come
  from depth (block faces, not texture detail). Not for SUBTRACT and OVERRIDE.
* Existing modes, tiled budgets, priorities and coverage-first admission are unchanged; a light without these settings
  takes its exact 0.16.3 path (data texel 17 and code bit 19 only when used).

### 7. Synchronization: oscillator tracks

```java
Timeline.builder(200)
    .track("charge", keyframe(0, 0), keyframe(60, 1, Easing.EASE_IN))
    .oscillator("throb", Timeline.Wave.SINE, 1, .25f, 9, 0, "charge")   // (1 ± 0.25 every 9 ticks) × charge
// Waves: SINE, TRIANGLE, SAW, SQUARE, PULSE, NOISE, FLICKER — deterministic functions of the local age.
```

An oscillator is a track like any other (`hasTrack`, `value`, validation), computed identically on every side, so one
name can drive `Emission.Param.GAIN`, an `EnergyMaterial` amount, `Light.Param.INTENSITY`/`WEIGHT`/`HIGHLIGHT`, a beam,
a `Distortion` and an `ImpactFrame` track in exact step — the plasma beam, its material, the terrain light and the
impact flash share one animation parameter. Emission and surface lighting stay independently configurable.

### 8. Laboratory (VFX Sample 1.16.1)

`/vfxsample material <demo>` (effects 14 blocks ahead, the hero 24):

| Command | Shows |
|---|---|
| `materials` | six standing panels: plasma, electric, cells, streaks, rings + pulses, runes |
| `plasma` | one plasma material on a column, an orb, a beam and a helix trail; an oscillator throbs emission and light |
| `electric` | electric arcs (streaks), crackling halo ring, filament beam, ground ring; FLICKER oscillator on emission and light |
| `corona` | stellar body from layered geometry: white-hot core with rim, rays + rings corona, tilted rings, flare, source-radius light |
| `geometry` | every primitive kind, animated (arc charging, spin, bob, taper, anamorphic flare); the ember on top is an overlay |
| `lighting` | the same pulsing orb twice: point light vs source radius + highlight; one PULSE oscillator drives emission, light and ring opacity |
| `hero` | HERO stellar strike (10 s): charge, impact cut, falling plasma column with a filament beam, blazing ground, shockwave, camera |
| `stress <n>` | `n` (1..16) complete stellar bodies (8 primitives, materials, bloom, a light each) in a grid |
| `stop` | cancels the lab's instances |

The lab uses only public API: no sample-specific shader. Recommended checks: day and night, LOW/BALANCED/AUTO, F7 page 4
(`primitives … resolved · drawn · culled · over the cap · quads`), walking around the ground rings (depth), and the
`geometry` overlay behind a wall.

### 9. Validation (this delivery)

Gradle and Maven repositories were unreachable from the build environment, so the official pipeline could not run.
The delivery was built with an alternative, verified method:

* **Compilation**: changed sources compiled with `javac` against the Gradle-built 0.16.3 JAR (unchanged classes) and
  compile-only stubs generated from the references the Gradle-built JARs already make. Validation of the method:
  80 unchanged engine classes and 4 sample classes recompiled this way are **bytecode-identical** to the Gradle output.
* **Reference closure**: every external (Minecraft, NeoForge, RimuLib, LWJGL, JOML) member referenced by the new
  classes already exists among the references of the Gradle-built JARs (engine: 173 references, 0 new; sample: 70, 0 new).
* **Internal links**: all 26 372 internal references of the 0.16.4 JAR and 31 728 of sample + engine resolve.
* **API**: `ApiCompat` against 0.16.3 and 0.13.0 bases passes; `ApiReferencia` regenerated (every public member documented).
* **Pure tests**: `MaterialCheck` 8 827 checks (new), `EmissionCheck` 11 660, `ImpactDistortionCheck` pass. Suites that
  need real Minecraft classes (part of `checkBudget`, `TrailCheck` registration, `LightCheck`) were not run.
* **Shaders**: `scripts/material_preview.cjs` (WebGL2/SwiftShader) compiles and links `trail`, `emission_bloom`,
  `emission_bloom_down`, and compiles `beams` and `lights` against a stand-in for RimuLib's `common.glsl`; GLSL vs Java
  material probes agree (2.6 × 10⁻⁶); scenes are drawn with the real trail shader from real Java geometry and rows
  ([materials and primitives](../material-previews/webgl-materials-primitives.jpg),
  [lab primitives](../material-previews/webgl-lab-primitives.jpg), [HIGH vs LOW](../material-previews/webgl-quality-high-low.jpg)).
* **Registration**: the whole Material Lab common registration (46 primitives, beams, lights, trails, atmosphere,
  distortions, impact frames) runs against the real 0.16.4 validation.
* **Performance (trend only)**: CPU preparation of the 128-primitive stress (sample, mesh, rows): 0.23 ms per frame.
  SwiftShader 1280 × 720, same 64 plain emissive quads: 0.16.3 shader 9.4–10.2 ms, 0.16.4 shader 10.9 ms per draw;
  the 128-primitive stress 180 ms per draw (fill-bound software rasterizer). No GPU numbers.

**Integration (2026-12-02, Gradle).** Patches applied on `ea1344f` as delivered (tree `5cf4325`), then rebuilt with
the official pipeline: `./gradlew build` (`checkBudget`, `checkFrustum`, `checkShaders` — 32 shaders with
glslangValidator, the fx shaders prepended with the real `common.glsl` of RimuLib 1.3.0 —, `checkApiDocs`,
`checkApiCompat`, `checkRecipes`, `checkModVersion`), `testMaterials` 8 859 checks (8 827 + the `quads()` checks),
`dist` and the sample build. The Gradle JARs replace the offline ones: same file set and identical resources; classes
differ only as compiler output. In game (`xvfb-run -a ./gradlew testMaterialsGame`, llvmpipe): 68/68 — idle lane (no
primitive, no composite, 0 ms preparation), every lab demo at night and day (primitives drawn, image changed, one bloom
composite with blooming hosts, release on stop), HERO strike to its natural end (no primitive, no pass left), `stress
16` caps (HIGH and BALANCED 128 drawn, LOW 48 of 128, quads within the segment budget). No shader load error in the
client log. Software rendering: no GPU performance or visual approval is claimed.

**Not done in the delivery session** (the in-game part was done at integration, above): Minecraft was not launched (no client, no in-game capture), no physical GPU measurement, no shaderpack or
dedicated-server test. Visual approval and GPU performance are pending the maintainer's manual test.

### 10. Limitations

* Not an HDR pipeline: the frame stays 8-bit; the screen bloom composition only avoids clipping.
* Primitives do not write depth and are not sorted against other translucent geometry beyond the trail lane's order
  (covering blends first, then additive; far to near within a run).
* Materials on lights and sky objects are not provided (lights: cookies and oscillator tracks; sky: 0.16.2 controls).
* Beam materials use planar coordinates only.
* Source radius and highlights rely on depth normals; no shadows or occlusion.
