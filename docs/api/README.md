# API reference by module

The public API is the package `dev.calamidade_awakening.api.v1` (common side) and `dev.calamidade_awakening.api.v1.client`
(client only). Everything else in the JAR is internal and may change without notice.

This page groups the public types by what they are for. Each name links to its entry in the generated
[full API reference](../ai/API-REFERENCIA.md), which lists every member with its Javadoc and is checked by the build
(`./gradlew apiDocs` regenerates it). Nested types (for example `Effects.Definition` or `Beam.Builder`) are listed
there under their parent.

Conventions: time in ticks (20 per second), distances in blocks, colours in ARGB (`0xAARRGGBB`), fractions in 0..1.
Invalid input throws `IllegalArgumentException`. Types marked **Experimental** may still change between minor versions.

Many types appeared after the latest published release (v0.14.0). The full reference states the version that introduced
each type; check it before you depend on one from a released JAR.

## Modules

- [Core: effects, placement and triggers](#core-effects-placement-and-triggers)
- [Addons and client layers](#addons-and-client-layers)
- [Light, beams and emission](#light-beams-and-emission)
- [Particles, trails and decals](#particles-trails-and-decals)
- [Impact and distortion](#impact-and-distortion)
- [Sky and atmosphere](#sky-and-atmosphere)
- [Global events](#global-events)
- [Models and cinematics](#models-and-cinematics)
- [Terrain](#terrain)
- [Bosses](#bosses)

## Core: effects, placement and triggers

Register effects, start and stop instances, and decide where and by whom they start. Guide: [First effect](../getting-started/first-effect.md).

| Type | What it is for |
|---|---|
| [`Effects`](../ai/API-REFERENCIA.md#effects) | Common-side entry point: register effects, schedule server cues, start, follow and stop instances. |
| [`Placement`](../ai/API-REFERENCIA.md#placement) | Where and how an instance starts: position or anchor entity, orientation, caster, source. |
| [`EffectSource`](../ai/API-REFERENCIA.md#effectsource) | Who started an instance: a player, a mob, a block or a script. |
| [`EffectTriggers`](../ai/API-REFERENCIA.md#effecttriggers) | Ready-made triggers that start effects from items, block entities and entities. |
| [`Point`](../ai/API-REFERENCIA.md#point) | A place in the world used by beam ends, lights and other anchors. |
| [`Timeline`](../ai/API-REFERENCIA.md#timeline) | Script of one effect: phases, keyframed value tracks, markers and a sustain loop. |

## Addons and client layers

Publish abilities to the Star Atlas and Focus menu, and draw on the client. Guide: [Publish an addon](../getting-started/publish-an-addon.md).

| Type | What it is for |
|---|---|
| [`Addons`](../ai/API-REFERENCIA.md#addons) | Publishes a registered effect as a player-selectable card in the Star Atlas and the Focus menu. |
| [`AddonLayers`](../ai/API-REFERENCIA.md#addonlayers) | Client-only callbacks: world mesh, HUD, Focus panel, post-processing passes, camera and start event. (`api.v1.client`) |

## Light, beams and emission

Visual light, beams of light and how luminous visuals glow. Guide: [Lighting](../systems/LIGHTING.md).

| Type | What it is for |
|---|---|
| [`Light`](../ai/API-REFERENCIA.md#light) | Visual light that brightens blocks, entities and terrain on screen (it does not change block light levels). |
| [`Beam`](../ai/API-REFERENCIA.md#beam) | A beam of light between two points, with core, halo, pulses and noise. |
| [`BeamPath`](../ai/API-REFERENCIA.md#beampath) | Path of an advanced beam: its shape, strands and branches. Experimental. |
| [`Emission`](../ai/API-REFERENCIA.md#emission) | How a luminous visual glows, independently of the light it casts. |
| [`EnergyMaterial`](../ai/API-REFERENCIA.md#energymaterial) | Animated procedural patterns that shape where an emission glows. |
| [`Primitive`](../ai/API-REFERENCIA.md#primitive) | A lightweight emissive surface anchored to points of its effect. |

## Particles, trails and decals

Native particles, ribbons and temporary marks on surfaces. Guide: [Particles](../systems/PARTICLES.md).

| Type | What it is for |
|---|---|
| [`ParticleEmitter`](../ai/API-REFERENCIA.md#particleemitter) | A native particle emitter: how one emitter spawns, moves and draws its particles. Experimental. |
| [`Trail`](../ai/API-REFERENCIA.md#trail) | A native trail or ribbon of one effect. |
| [`Decal`](../ai/API-REFERENCIA.md#decal) | A temporary effect projected onto surfaces inside an oriented box. Experimental. |
| [`SurfaceDecals`](../ai/API-REFERENCIA.md#surfacedecals) | Client-side removal and count of the decals an addon left. Experimental. (`api.v1.client`) |

## Impact and distortion

Screen grading at the moment of impact and depth-aware distortion. Guide: [Impact_distortion](../systems/IMPACT_DISTORTION.md).

| Type | What it is for |
|---|---|
| [`ImpactFrame`](../ai/API-REFERENCIA.md#impactframe) | Native impact grading authored by the addon and sampled on its timeline. |
| [`Distortion`](../ai/API-REFERENCIA.md#distortion) | Depth-aware native spatial distortion. |
| [`ScreenRegion`](../ai/API-REFERENCIA.md#screenregion) | Screen region used by impact grading and distortion. |

## Sky and atmosphere

Sky layers, backdrops, stars, nebulae, the sun and moon, and per-dimension skies. Guide: [Sky_atmosphere](../systems/SKY_ATMOSPHERE.md).

| Type | What it is for |
|---|---|
| [`Atmosphere`](../ai/API-REFERENCIA.md#atmosphere) | How the sky, the fog and the whole scene look while an effect is active. |
| [`Sky`](../ai/API-REFERENCIA.md#sky) | A fantastic object painted on the sky by direction (black hole, portal, eclipse...). |
| [`Backdrop`](../ai/API-REFERENCIA.md#backdrop) | A custom sky background: cubemap, panorama or gradient drawn behind everything. |
| [`StarField`](../ai/API-REFERENCIA.md#starfield) | A procedural or catalogue star field. |
| [`Nebula`](../ai/API-REFERENCIA.md#nebula) | A procedural nebula around a direction or in a band across the sky. |
| [`SkyImage`](../ai/API-REFERENCIA.md#skyimage) | Any PNG shown as a picture in the sky. |
| [`SkyImpostor`](../ai/API-REFERENCIA.md#skyimpostor) | A pre-rendered 3D object in the sky. |
| [`SkyModel`](../ai/API-REFERENCIA.md#skymodel) | A three-dimensional model shown as a sky object. |
| [`SkyMotion`](../ai/API-REFERENCIA.md#skymotion) | How a sky object moves across the sky. |
| [`SkyAnchor`](../ai/API-REFERENCIA.md#skyanchor) | What a following or satellite sky object is attached to. |
| [`SkyBlend`](../ai/API-REFERENCIA.md#skyblend) | How a sky object is composed over what is already in the sky. |
| [`SkyDarkening`](../ai/API-REFERENCIA.md#skydarkening) | How a sky object reacts when sky layers darken the world. |
| [`SkySilhouette`](../ai/API-REFERENCIA.md#skysilhouette) | Outline of a textured sky body. |
| [`Celestial`](../ai/API-REFERENCIA.md#celestial) | Override of the vanilla sun or moon: keep it, hide it or replace it. |
| [`SkyProfile`](../ai/API-REFERENCIA.md#skyprofile) | Persistent sky of a dimension, with named states. |
| [`SkyProfiles`](../ai/API-REFERENCIA.md#skyprofiles) | One sky profile per dimension, with smooth transitions. |
| [`ProfileSkyEffects`](../ai/API-REFERENCIA.md#profileskyeffects) | Dimension effects that let the engine own the sky of your dimension. (`api.v1.client`) |

## Global events

Effects that a whole dimension or server sees. Guide: [Sky_atmosphere](../systems/SKY_ATMOSPHERE.md).

| Type | What it is for |
|---|---|
| [`WorldEvents`](../ai/API-REFERENCIA.md#worldevents) | Global events seen beyond an effect's range, by every player of a dimension or of the server. |

## Models and cinematics

Blockbench models, synthetic cinematic scenes and camera work. Guide: [Cinematics](../systems/CINEMATICS.md).

| Type | What it is for |
|---|---|
| [`Model`](../ai/API-REFERENCIA.md#model) | A reusable Blockbench model: geometry, materials and animation clips. |
| [`CinematicScene`](../ai/API-REFERENCIA.md#cinematicscene) | A synthetic cinematic space with its own coordinates, objects and camera. |
| [`CinematicObject`](../ai/API-REFERENCIA.md#cinematicobject) | One object of a cinematic scene. |
| [`CinematicPath`](../ai/API-REFERENCIA.md#cinematicpath) | A keyed, smooth path through a cinematic scene. |
| [`CinematicCamera`](../ai/API-REFERENCIA.md#cinematiccamera) | The camera of a cinematic scene: a sequence of shots on the effect's timeline. |
| [`CinematicWindow`](../ai/API-REFERENCIA.md#cinematicwindow) | How a cinematic scene is seen over the world. |
| [`CameraTrack`](../ai/API-REFERENCIA.md#cameratrack) | Shot-local camera animation. |
| [`ActionCamera`](../ai/API-REFERENCIA.md#actioncamera) | Stateless orbit math for externally timed scenes. |

## Terrain

Real block changes driven by effects, with protection hooks and undo. Guide: [Terrain](../systems/TERRAIN.md).

| Type | What it is for |
|---|---|
| [`TerrainEdit`](../ai/API-REFERENCIA.md#terrainedit) | Terrain edit of one effect: an excavation, a burnt shell and placed blocks. |
| [`TerrainShape`](../ai/API-REFERENCIA.md#terrainshape) | Excavation shape: sphere, crater, trench and others. |
| [`TerrainPalette`](../ai/API-REFERENCIA.md#terrainpalette) | Weighted "burnt" block lists around the excavation. |
| [`TerrainProgression`](../ai/API-REFERENCIA.md#terrainprogression) | Progressive execution of a terrain edit. Experimental. |
| [`TerrainJobs`](../ai/API-REFERENCIA.md#terrainjobs) | Server-side control and progress of a running instance's terrain edits. |
| [`TerrainEditEvent`](../ai/API-REFERENCIA.md#terraineditevent) | Event posted before any block changes, for terrain protection mods. |

## Bosses

Boss controllers, rig anchors and boss bars. Guide: [Bosses](../systems/BOSSES.md).

| Type | What it is for |
|---|---|
| [`Boss`](../ai/API-REFERENCIA.md#boss) | Definition of a boss controller: phases, transitions, bar and effects. |
| [`Bosses`](../ai/API-REFERENCIA.md#bosses) | Registers boss definitions and attaches them to entities. |
| [`RigAnchors`](../ai/API-REFERENCIA.md#riganchors) | Named points of a creature's body (mouth, eyes, hands, weapon...). |
| [`AnchorCapture`](../ai/API-REFERENCIA.md#anchorcapture) | Client side of rig anchors: report where a bone was drawn this frame. (`api.v1.client`) |
| [`BossBars`](../ai/API-REFERENCIA.md#bossbars) | Custom boss bar styles. (`api.v1.client`) |
