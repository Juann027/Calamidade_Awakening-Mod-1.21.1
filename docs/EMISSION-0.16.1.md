# Emission 0.16.1 — shared emissive composition (experimental)

Engine **0.16.1 Experimental** (hotfix part A on top of 0.16.0 Combat VFX phase 1), VFX Sample **1.15.1**, Minecraft
1.21.1, NeoForge 21.1.267, RimuLib 1.3.0. Branch `claude/elegant-davinci-pe8a54`. Additive public API, no network
change. Part B (celestial body removal and replacement) is separate and **not** part of this chapter.

## 1. The problem and where it came from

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

## 2. Three separate concepts

1. **Emissive appearance** — how the effect itself glows: the new `Emission` (this chapter). Drawn even when no light is
   cast on the world.
2. **Optical diffusion** — glow around bright things: the **analytic halo** of an `Emission` (always available, inside
   the effect's own draw) and, for trails, the opt-in **shared selective bloom** (§6).
3. **Illumination** of surrounding surfaces — only `Light` does it. An emissive trail never creates lights by itself;
   lights stay a separate, budgeted choice (`Effects.lights`). No automatic light linking was added.

## 3. API (actual signatures)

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

### Defaults and intent

`Emission.builder().build()` and `Emission.none()` add nothing: body 1, no core, no halo, white-hot 0, no bloom, mask
`ALPHA`. A white core is never imposed: `core(0xffffffff, …)` is a choice, `neon(argb)` uses a core of the same hue.
Saturated, subtle, sharp, soft, asymmetric and non-emissive looks are all expressible; there is no fixed "neon" style.

## 4. The composition model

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

## 5. Trails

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

## 6. Selective bloom (trails)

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

## 7. Beams

`Beam.Builder.emission`: the beam keeps its widths (core width = core, halo width = visible edge), pulses, wave,
noise, reveal and attached-to-viewer behavior. The emission gives the core its color and falloff, a colored body (the
beam's halo color × `body`, smooth radial falloff), an inner-to-outer halo reaching `spread` past the halo width,
longitudinal tint and intensity from start to end, `whiteHot` and `backdrop`. Emissive beams are summed separately and
composed over the scene in linear light with the hue-preserving tone; pixels without emissive light are untouched.
Emission core width, offset, across, mask and bloom do not apply to beams.

## 8. Lights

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

## 9. Quality, budgets and cost

* Trail, light and beam budgets are **unchanged**. The vertex grows 4 bytes for every trail (the format is shared).
* Emissive trails cost one data-texture row each (41 texels), a heavier fragment shader (about a dozen `texelFetch`)
  and the halo's extra fill; blooming adds one draw per run that contains a blooming trail, one downsample chain and one
  full-screen composite per frame.
* Measured under llvmpipe (software rendering, 1280 × 720, trend only, not GPU performance), `testTrailsGame`:
  64 non-emissive trails ~30 ms per frame; 64 emissive trails with bloom ~140 ms per frame, CPU preparation ~1–11 ms
  (noisy: llvmpipe rasterizes on the same CPU). Per-pixel work dominates on a software rasterizer; physical GPU cost
  is pending the maintainer's manual testing.
* LOW keeps the composition and drops the bloom; BALANCED reduces the bloom before anything is removed.

## 10. Rendering architecture decisions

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

## 11. Laboratory and compiled examples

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

## 12. Before and after

Same camera, same geometry, same timing, real game (llvmpipe), night | day; left column 0.16.0:
[neon](emission-previews/ingame-neon.jpg), [plasma](emission-previews/ingame-plasma.jpg),
[fire](emission-previews/ingame-fire.jpg), [dark](emission-previews/ingame-dark.jpg),
[sharp](emission-previews/ingame-sharp.jpg), [gradients](emission-previews/ingame-gradients.jpg),
[mask](emission-previews/ingame-mask.jpg), [sweep](emission-previews/ingame-sweep.jpg),
[timeline](emission-previews/ingame-timeline.jpg), [beam](emission-previews/ingame-beam.jpg),
[cookie](emission-previews/ingame-cookie.jpg), [combined](emission-previews/ingame-combined.jpg),
[profiles LOW / BALANCED / ULTRA](emission-previews/ingame-profiles.jpg), [occlusion](emission-previews/ingame-occlusion.jpg),
[stress 64](emission-previews/ingame-stress-64.jpg).

WebGL (real shaders, synthetic scene, larger and sharper): [trail styles](emission-previews/webgl-trails-0161.jpg)
(`node scripts/emission_preview.cjs`), [beams and cookies](emission-previews/webgl-beams-cookies-0161.jpg)
(`node scripts/previa_passes.cjs emissao_feixes emissao_feixes_dia emissao_cookie emissao_cookie_dia`).

## 13. Known limitations

* Not an HDR pipeline: the frame stays 8-bit; additive light over a bright background still saturates (use `backdrop`).
* Selective bloom is for trails only; beams rely on their analytic halo; lights never bloom.
* The glow buffer is full resolution (8 bytes per pixel plus mips, ~9.4 MiB at 1280 × 720) while bloom is in use; it is
  released after 600 idle frames.
* Lights: the emission profile does not widen the light's mask (`spread` only stretches the halo color toward the edge);
  partial cookie strokes are proportional to coverage (§8).
* Emissive trails are about 4.5× the frame time of plain trails under llvmpipe with bloom on 64 trails; GPU cost and
  final artistic approval are pending manual testing on physical hardware.
* `Light.intensity` stays capped at 8 and `Trail.intensity` at 8; emission intensities go to 16.
