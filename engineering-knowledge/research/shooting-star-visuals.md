# How the Shooting Star family makes its effects look the way they do (2026-12-18)

Front 2 of the [scale plan](../project-applications/scale-plan.md). Same sources and limits as the
[terrain study](shooting-star-study.md): The Shooting Star itself is All Rights Reserved and obfuscated and was not
decompiled; this reads the MIT SA series addon (`Adamko-10/the-shooting-star-addition` at `1bff9f9`), which draws
through RimuLib's screen effects and TSS's effect manager, and its authors' notes. Nothing is copied.
Tags: [code], [doc], [bench], [hypothesis] as in the knowledge base.

## Scale of the hero effect

Halley's hit (SA series 1.9): crater radius 84 and depth 32, a blast front reaching about 286 blocks over 36 ticks,
a flash as wide as the blast, a dust and condensation ring riding the front, the ground's blocks kicked up along it,
shards thrown far, snow rays and falling snow over the whole zone, and a hush in the sound for the last half second
before the hit [doc] `docs/1.9.0-PLAN.md:116-126`. Screen layers are tuned for viewers up to 1300 blocks away
(`proximity(..., 1300.0)`) [code] `HalleyFx.java:868`.

## The main finding

Calamidade already has nearly every screen primitive the addon uses, and through the **same object**: RimuLib's
`ScreenFx`. The addon sets `shake`, `aberration`, `zoomBlur`, `bloom`/`bloomRadius`, `desaturate`, `addFlash`,
`addVignette` and `addImpact` [code] `compat/tss/client/HalleyFxAdapter.java:132-162`; Calamidade's
`RimuStageBackend` sets `shake`, `aberration`, `zoomBlur`, `bloom`, `desaturate`, `contrast`, `addFlash`,
`addVignette`, `afterimage` and `grain` [code], and has its own impact grades (`ImpactFrame`: palette, contour,
invert, halftone, streaks, posterize) and distortions (`NativeScreenFrame`). So the gap in look is mostly **how the
layers are timed and combined, how big things are, how the world reacts, and the film layer**, not missing shaders.
[hypothesis], to check against the owner's side-by-side pictures.

## Techniques, side by side

| Technique | Shooting Star family (where it was read) | Calamidade today |
|---|---|---|
| Impact frame **sequence** | One style per 0.05 s frame, alternating: `impactSequence(..., 3, 1, 3, 1, 0, 3)` = ink, inverted, ink, inverted, plain ink, ink; focused on the impact's screen position (`FxManager.uv(focus)`) [code] `HalleyFx.java:850, 870, 884`, `HalleyFxAdapter.java:162` | Up to 8 styles per effect, each a timed fade; the samples use one or two styles over 3 to 6 ticks (`examples/vfx-sample/.../BeamLab.java:412-414`, `ImpactLab.java`) [code]. A strobe is possible, not authored |
| **Hit-stop** ("stopped world") | World drained of colour and stepping at 12 fps for 0.25 to 0.5 s after the hit (`stoppedWorld(window(since, 0, .02, .25, .5), 12)`) [code] `HalleyFx.java:879` | None found [code] |
| Layer envelopes | Every layer has its own attack, hold and release (`window(t, in0, in1, out0, out1)`); the flash decays as `exp(-(t - .05) * 6)`; after the main hit shake holds 0.8 s and fades by 3.5 s, aberration fades by 3 s, the colour drains to 25% from 0.5 s to 9 s [code] `HalleyFx.java:851-880` | Timeline phases and tracks per effect; envelopes are authored per sample [code] |
| Distance falloff | Each layer scaled by `proximity(camera, point, range)`, clamped 0.15 to 1, so far viewers still feel it [code] `HalleyFx.java:955` | Region coverage and access settings [code]; falloff per sample |
| Combining | Strongest wins per layer (`Math.max`), so several weapons never stack into a white screen; TSS's own effects add their shakes; the addon takes the max [doc] `CLAUDE.md:3431, 3555, 3576` | Priority sort, HERO first, quality caps (2 to 4 impact grades) [code] `NativeScreenFrame.java` |
| Light as geometry | Glow quads with an additive shader, depth-tested but never written; anything past the far plane pulled in along its line of sight at the same screen size; a second batch not hidden by terrain for blinding moments [code] `render/GlowBatch.java`, `CometVisuals.java`, `HalleyRenderTypes.java` | Emission, beams, trails, sky objects with their own budgets [code] |
| True scale | The moon drawn at its real size and distance, depth vs clouds handled [code] `luna/render/MoonSphere.java` | Sky objects scaled onto a sky shell per depth cluster [code] `CinematicFrame.java` |
| Sky and land mood | A dome after the vanilla sky (`halley_sky`), fog matched to its horizon, daylight dimmed and clouds darkened [code] `sky/HalleySky.java` | Sky layers, sun and moon hidden, world darkening [code] `RimuStageBackend.java` |
| World reaction | Seeded spectacle, same on every client: fragments bursting in the sky, sparks, ice on long arcs, cracks racing across the land, a wall of snow riding the shock front, a beam up, glitter afterwards [code] `render/CometExtras.java` | Particles, trails, decals, terrain heat [code]; the samples are labs, not one big event [hypothesis] |
| Telegraph | Marks projected on the land, sampled heights so they hug hills [code] `render/GroundMarks.java` | Decals [code] |
| Films | RimuLib cutscenes (`Cutscene`, `Shot`, `Subject`, `CameraPose`), letterbox and captions, a split screen of live cameras, frozen comic panels that shatter at the hit [code] `FilmSplit.java`, `FilmPanels.java` | Cinematic scenes and camera; the camera thread (FinisherEngine) works on it [code] |
| Title cards | Typography engine `TessType` (faces LABEL, MONO, DISPLAY; tracking; veil; rule; molten paint), ~1.5 s cards; TSS's own are 3D stroke letters with their own shader [code] `compat/tss/client/FilmTitle.java` [doc] | **No text or title engine** [code] |
| Sound | A hush and an inhale before the hit, cues synced to the film clock [doc] `docs/1.9.0-PLAN.md:116-126` | Not studied here |
| Shader packs | Glow repainted to textures and drawn with glowing-eyes render types; sky things drawn inside the sky pass [code] `render/ShaderPacks.java`, `SkyPass.java` | Not studied here |

## What Calamidade lacks, by impact [hypothesis until compared with pictures]

1. **Authoring at the hit**: a strobe of alternating impact styles one frame each, focused on the hit, plus
   hit-stop. Hit-stop is the only engine piece missing; the strobe needs only authoring. Cheap, big effect.
2. **A hero effect at Shooting Star scale**: one sample built as a single event (telegraph, approach, hit,
   shock front, aftermath) at hundreds of blocks, with every layer enveloped and scaled by distance. The current
   samples are labs of separate techniques.
3. **World reaction tied to the terrain front**: cracks racing out, a debris or dust wall riding the front, ejecta
   on arcs, seeded so every client sees the same.
4. **Title cards and on-screen text**: a typography layer (faces, tracking, veils, rules, animated paint).
5. **Films**: letterbox, captions, split screen, frozen panels; to plan with the camera thread.
6. **Shader pack paths** and **sound sync**: to study next.

## For the camera thread (FinisherEngine)

Impact frames read from the addon: a 0.3 s sequence of one-frame styles (ink, inverted, ink, inverted, plain,
ink) centred on the hit's screen position, under a white flash that decays over about 0.2 s, a zoom blur peaking at
0.03 s and gone by 1.4 s, shake holding 0.8 s, and 0.25 to 0.5 s of hit-stop at 12 fps. Users can set impact frames
FULL, SOFT (0.35) or OFF (`HalleyClientConfig.ImpactFrames`) [code].
