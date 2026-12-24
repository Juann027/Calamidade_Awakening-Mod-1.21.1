# Impact & Distortion

> **Canonical system chapter** (since 0.17.2). It consolidates the former chapters `IMPACT-0.16.3.md`, kept verbatim below as numbered parts (older parts are in Portuguese and are not translated, per the language policy). The old file names remain as short redirect pages.

## At a glance

- **Use it for:** impact frames, screen grading, heat haze, shockwave and vortex distortion, anime-style accents — without writing screen GLSL.
- **Public API:** `ImpactFrame`, `Distortion`, `ScreenRegion` (registered with `Effects` or submitted through `AddonLayers.Post`); `Effects.Impact` keeps its contract.
- **Engine code:** `client/NativeScreenFrame` (one optional native screen pass), `shaders/fx/native_screen.fsh` and the stage compositor `composite.fsh`. Camera shake is screen displacement in the compositor; real camera poses use `FilmApi` (see [Integration](INTEGRATION.md)).
- **Accessibility:** every screen effect honours `screenEffects`, `flashAllowed` and `motionEffects` (AGENTS.md rule 7).
- **Tests:** `xvfb-run -a ./gradlew testImpactShaders`, `testImpactGame`, `checkBudget`.
- **Lab:** `/vfxsample impact <demo>` (Impact Laboratory). Manually approved by the maintainer (RTX 4060).
- **Related:** [Integration & Networking](INTEGRATION.md) (`AddonLayers.post`), [Timeline](TIMELINE.md).

## Agent notes

Task guidance moved here from `AGENTS.md` and the `calamidade-efeitos` skill in 0.17.2 (load it only when working on this system).

### From AGENTS.md — Impact & Distortion (0.16.3 experimental)

Use [docs/systems/IMPACT_DISTORTION.md](#part-1--impact--distortion--0163-experimental) before adding screen GLSL. ImpactFrame and Distortion are additive native extensions, registered with Effects or submitted through AddonLayers.Post. Keep the shared native screen pass, old screen contracts, accessibility, HERO ordering and existing scene budgets. The compiled ImpactLab is the reference composition. Verify with testImpactShaders and checkBudget, then use the laboratory commands in game.

### From the effect skill — Native impact and distortion (0.16.3)

Read docs/systems/IMPACT_DISTORTION.md and the generated signatures before writing a new post shader. Use Effects.impactFrames(id, ImpactFrame...) for palettes, posterization, inversion, contour, patterns, exposure, flash and timed cuts. Use Effects.distortions(id, Distortion...) with ScreenRegion and Point for shockwaves, heat haze, gravity, ripple, vortex and directional displacement. Use Timeline tracks for radius and strength. AddonLayers.Post also accepts these immutable styles; reuse them instead of allocating a style each frame. Combine Beam, Light, Emission, Trail and Atmosphere via the same effect id. Keep accessibility and existing budgets intact. See compiled examples/vfx-sample/.../impact/ImpactLab.java; use the focused /vfxsample impact commands.

## Parts

1. [Impact & Distortion — 0.16.3 Experimental](#part-1--impact--distortion--0163-experimental) — from `IMPACT-0.16.3.md`

---

## Part 1 — Impact & Distortion — 0.16.3 Experimental

Engine 0.16.3, VFX Sample 1.16.0, Java 21, Minecraft 1.21.1, NeoForge 21.1.267, pinned RimuLib 1.3.0. Baseline: experimental branch claude/elegant-davinci-pe8a54 at 0bf6e9757246a43e0eb7998e33f680a6317c938e (0.16.2 hotfix B).

### Compositor repair

Inspection of the pinned RimuLib bytecode (javap -p -c) establishes that ShaderProgram.qualify falls back to the RimuLib namespace and PostFxRenderer creates its final program from the stage namespace. Calamidade previously supplied no composite.fsh; the RimuLib fallback samples only DiffuseSampler. ScreenFx.idle also omits bloom. The renderer already supplies Bloom, Grade, Flash, Vignette, Shake, Aberration, Desaturate and ZoomBlur. The original Calamidade compositor restores these requests, with bloom-only stage activation and an opt-in separate history pass using RimuLib's keep/kept resources for afterimage.

Existing Effects.Impact and AddonLayers.Post requests keep their signatures and ranges. Bloom from explicit screen requests is intentional; normal trail emission remains selective, and an ordinary beam or trail does not automatically request an additional global bloom. Camera shake is implemented as screen displacement in the compositor; use FilmApi for actual camera poses.

Composition order: sky and celestial lens, existing world/emission geometry and scene passes, addon passes, atmosphere, shared native screen pass (warp then grades), optional history, RimuLib final composite. The final composite combines global bloom and legacy grade, flash, motion and vignette. The native pass has no per-effect render target. The existing custom shader hook remains usable.

### Native API

All public types below are in dev.calamidade_awakening.api.v1. See the generated [API reference](../ai/API-REFERENCIA.md) for exact signatures. Register after Effects.register and, if used, Effects.timeline. No new network packet is required. The effect definitions must match on participating clients.

- Effects.impactFrames(ResourceLocation, ImpactFrame...)
- Effects.distortions(ResourceLocation, Distortion...)
- AddonLayers.Post.impact(ImpactFrame, float) and distortion(Distortion, float) accept per-frame multipliers in [0,1]. Register callback via AddonLayers.post(id, callback). Reuse immutable styles.

#### Impact

ImpactFrame.builder() configures independent palette(int... colors) (2–4 ARGB colors darkest to brightest), paletteMix(float), threshold(float luminance, float softness), posterize(int levels) (0 or 2–16), invert(float), contour(float), halftone(float), streaks(float), exposure(float stops), contrast(float), flash(int ARGB,float), intensity(float), region(ScreenRegion), phase(String), track(String), timing(int tick,int duration), build(). Timing is a linear falling pulse, and phases and tracks multiply its intensity. Use adjacent keyframes and distinct styles for abrupt cuts, color animation or a sequence. Most weights are 0–1; exposure is -4..4 stops, contrast 0..2 and threshold softness 0..0.5.

For a registered effect with an instance duration of at least 45 ticks:

```java
Effects.impactFrames(id, ImpactFrame.builder()
    .palette(0xff090c23, 0xff52cbff, 0xffffffff)
    .threshold(.46f, .025f).posterize(4).contour(.85f)
    .halftone(.5f).streaks(.7f).contrast(.9f)
    .timing(40, 5).build());
```

For local grades use region(ScreenRegion.screen(.5f,.5f,.3f,.25f)) or a world region. Screen UV origin is bottom left; radius is measured in screen heights. World size is in blocks.

#### Distortion

Distortion.builder(Distortion.Mode, ScreenRegion) accepts modes SHOCKWAVE, HEAT, RADIAL, RIPPLE, VORTEX, DIRECTIONAL, GRAVITY, CHROMATIC. Controls: strength(float -1..1), falloff(float .1..8), direction(float degrees), frequency(float 0..64), speed(float -32..32 cycles/second), phase(float turns), noise(float 0..1), chromatic(float 0..1), track(Distortion.Param,String), weightPhase(String), build(). Track parameters STRENGTH, RADIUS, FALLOFF, DIRECTION, FREQUENCY, SPEED, PHASE, NOISE, CHROMATIC are sampled every frame. Region factories are fullscreen(), screen(float x,float y,float radius,float softness), sphere(Point,float radius,float softness), shell(Point,float radius,float thickness), segment(Point from,Point to,float radius,float softness). World radius .01..512 blocks; screen radius .001..2; softness fractional .001..1. Points use the existing position, orientation and entity/weapon/beam anchor conventions.

```java
// Timeline has a named "front" phase and a "radius" track.
Effects.distortions(id, Distortion.builder(Distortion.Mode.SHOCKWAVE,
    ScreenRegion.shell(Point.center(0, 1, 0), 1, .22f))
    .strength(.85f).falloff(1.2f).chromatic(.4f)
    .track(Distortion.Param.RADIUS, "radius").weightPhase("front").build(),
    Distortion.builder(Distortion.Mode.HEAT,
        ScreenRegion.segment(Point.anchor(0, 0, 0), Point.anchorEye(0, 2, 0), 1.5f, .35f))
    .strength(.28f).frequency(5).speed(1.8f).noise(.6f).build());
```

Combine with Effects.beams, Effects.lights, Effects.trails, Effects.atmosphere and Beam/Trail/Light Emission. The compiled ImpactLab illustrates an entire HERO sequence including FilmApi, with no custom GLSL at the addon level. Existing celestial lenses and Material.LENS use their original paths.

### Budget, safety and limitations

The frame admits 4/8/12 distortions and 2/4/8 impact grades at LOW/BALANCED/HIGH (raised from 2/3/4 in 0.22: effects now stack more styles in one strobe) (AUTO resolves to the existing quality profile). HERO first, then approximate coverage times strength; stronger grades apply last. Candidate lists are bounded; off-camera world volumes are conservatively rejected. Distortion displacement is bounded, sampling is fixed, and optional noise/detail is reduced on lower quality. The data texture and one pass are shared, and no pass is queued with zero active entries. Screen-only requests skip world depth reconstruction. Existing Light, Beam, Trail and Sky budgets are untouched.

Screen intensity scales requests. Motion-off disables warping, history, blur, chromatic motion and shake and suppresses native animated streaks. Hide Lightning Flashes disables the explicit native colored flash, attenuates impact grading, and preserves the existing legacy flash policy. Cancellation removes requests at the next accepted frame; history invalidates on inactivity, world/size changes or camera teleport. Reload and logout release the native data texture.

World regions use camera-relative ray/sphere and ray/capsule intersection, scene depth and a displaced-depth foreground guard. Depth is opaque scene depth: transparent blocks, particles and translucent overlays may blend incorrectly or lack representative depth. No material-level refraction or per-transparent-surface order is supplied. Shaderpacks may change depth, color or stage timing; their compatibility requires direct validation. Contour is screen-space luminance emphasis. Film grain and history are artistic screen effects.

### In-game laboratory

Install matching experimental engine and sample alongside RimuLib 1.3.0. Open a creative test world, preferably with a textured wall, terrain and an unobstructed view. F7 exposes admission counts; use the existing bench collector for comparable frame-time captures.

| Command | What to inspect |
|---|---|
| /vfxsample impact compositor | 12 labeled two-second intervals: baseline, bloom, flash, desaturation, contrast, aberration, zoom blur, vignette, afterimage (walk), grain, shake and combined. |
| /vfxsample impact anime | Abrupt high-contrast palettes, contours, halftone and speed lines. |
| /vfxsample impact neon | Color palette pulse, emission and world light. |
| /vfxsample impact shockwave | Expanding shell; position a wall between camera and effect to check occlusion. |
| /vfxsample impact heat | Animated moving segment; walk around and test in third person. |
| /vfxsample impact vortex | Overlaid gravity and swirl. |
| /vfxsample impact hero | Charge, luminous descending beam, surface light, trails, warp, camera and timed impact cuts. |
| /vfxsample impact stress 8 | Eight overlapping shockwaves; compare F7 and frame times against idle. |
| /vfxsample impact stop | Cancel the current laboratory instances. |

Repeat the hero and stress tests with LOW, BALANCED and AUTO; switch screen intensity to zero and disable motion/flash to verify settings. Check an opaque obstruction, moving anchors, overlap and stop. Resolve all visual acceptance issues before promoting the experimental build.

### Validation record

The original Rimu fallback and new shaders are exercised by ImpactShaderCheck in a hidden OpenGL 640×360 context using deterministic color and depth textures. ImpactDistortionCheck tests bounds, timeline weights and immutability. Run the focused tasks with Java 21 (checkBudget and testImpactShaders; the latter requires an OpenGL context and LWJGL native libraries). The original delivery was compiled with javac because Gradle was unavailable to its author; the integration below rebuilt everything with the official Gradle pipeline.

#### Measured synthetic cost

RTX 4060, 640×360 hidden desktop OpenGL context, wall time per draw including synchronization (not a Minecraft frame benchmark). The same deterministic input and harness measured the fallback copy at 0.244 ms, inactive compositor at 0.122 ms, two native impact grades at 0.313 ms and eight overlapping native distortions at 0.347 ms. The small differences between copy and inactive composite are within measurement noise; no in-game FPS improvement is inferred.

All 19 probes passed, including original fallback behavior, inactive identity, repaired requests, history, moving region, sphere and segment foreground rejection, overlapping palettes and eight overlapping distortions. The compiled ImpactLab common registration succeeded. API compatibility against the exact preceding 0.16.2 JAR passed (193 classes and 2,449 members retained); generated API reference succeeded.

#### Integration validation (Gradle, in game)

The external implementation was applied unchanged on `0bf6e97` (0.16.2 hotfix B; celestial orbits and anchoring kept) and rebuilt with the official pipeline. The engine sources are exactly the delivered ones; the corrections were in the test tooling only:

- `testImpactShaders` did not start: the test runtime classpath lacked the LWJGL native libraries. The task now adds the host's `lwjgl`, `lwjgl-glfw` and `lwjgl-opengl` natives (3.3.3). All 19 probes pass on llvmpipe (`xvfb-run -a ./gradlew testImpactShaders`).
- New in-game test `testImpactGame` (`ImpactScript`, one client launch with the VFX Sample): 27 checks pass. Idle: no native entry and no post pass. Compositor: every interval changes the image against the baseline (bloom, flash, desaturation, contrast, aberration, zoom blur, vignette, grain, shake, combined; afterimage is informational on a static camera). Anime: the 3-tick cut admits a grade and changes the image (mean difference 0.29), with nothing between cuts. Shockwave: one admitted distortion, visible displacement on a bookshelf wall behind it, nothing left after `stop`. Occlusion: a concrete wall in front of the shell is not displaced (difference 0.0000) while the hidden distortion is still admitted. HERO: charge vortex, timed impact cuts, then shockwave and heat column together; nothing left after the natural end. Stress: 8 distortions at HIGH; at most 4 at LOW (the LOW effect cap draws 3 instances). Motion off disables distortion.
- llvmpipe frame times (trend only): idle about 36–42 ms, 8 overlapping shockwaves about 95 ms. The HERO scene renders under one frame per tick in software, so the script polls each rendered frame inside a timed window instead of probing one tick.

Pending: physical GPU cost and artistic approval, shaderpacks, two clients on a dedicated server.

## Hit-stop and title cards (0.22.x, experimental)

Two screen tools from the Shooting Star family's choreography (see
`engineering-knowledge/research/shooting-star-visuals.md`), both cosmetic, client side and without network packets.

**Hit-stop** holds the world still for a beat after a big hit and steps it at a low frame rate, drained of colour,
while the hand, the interface and the post passes stay live. The client copies the world image (colour and depth) at
the end of the world pass once per step and writes it back over the world on the other frames: one extra target the
size of the window, made on first use. Viewers who turn off motion effects never see it.

```java
Effects.hitStop(ID, HitStop.at(126, 9).fps(12).desaturate(.85f).range(600).build());
```

**Title cards** put a line of text on the effect's Timeline: letters arrive one by one and rise into place over a dark
veil, a thin rule grows under them, a subtitle fades in, optional cinema bars slide in, and everything fades out. Up
to four per effect; the two strongest of a frame are drawn, after the interface. Text is plain or a translation key.

```java
Effects.titleCards(ID, TitleCard.at(154, 110).text("vfxsample.starfall.title").subtitle("vfxsample.starfall.subtitle")
    .color(0xffffffff).accent(0xffffc35a).scale(5).tracking(.45f).veil(.6f).bars(.11f).build());
```

A strobe of impact styles needs no new tool: register one-tick styles with `ImpactFrame.timing(tick, 1)`, as the
vfx-sample's Starfall does (ink, inverted, a cold halftone, inverted, a plain grade, ink).

