# Which API do I use? (decision guide)

One page to choose the right Calamidade system before writing code. Every row is an existing, budgeted, opt-in API;
compose them on one `Timeline` instead of imitating one system with another (AGENTS.md rule 13, overlap audit). Exact
signatures: [API-REFERENCIA.md](API-REFERENCIA.md). Limits: [LIMITATIONS.md](../LIMITATIONS.md).

## Quick table

| I want... | Use | Not | Chapter |
|---|---|---|---|
| A luminous line between two points: laser, pillar, lightning, whip, web | `Beam` (+ `BeamPath` for curves, strands, branches) | many short beams, a custom segment shader | [Beams](../systems/BEAMS.md) |
| A ribbon that follows motion: sword swing, projectile tail, dash, spiral | `Trail` (`motion`, `sweep`, `blade`, `path`) | beams re-aimed every tick, particles in a line | [Trails](../systems/TRAILS.md) |
| One glowing shape in the world: flare, disc, ring, plane, column, billboard | `Primitive` (`Effects.primitives`) | a world mesh layer, a decal standing up | [Materials & Emission](../systems/MATERIALS_EMISSION.md) |
| Many small elements: sparks, embers, dust, smoke, motes, bursts | `ParticleEmitter` | one `Primitive` per particle, vanilla `sendParticles` loops, one effect per particle | [Particles](../systems/PARTICLES.md) |
| A temporary mark on blocks: scorch, crack, rune, frost, slash, shock ring | `Decal` | placing blocks, flat geometry, a surface shader | [Decals](../systems/DECALS.md) |
| Light falling on the world around the effect, spotlight, projector, cookie | `Light` | a decal that glows, stacked bloom | [Lighting](../systems/LIGHTING.md) |
| A neon, plasma, electric or white-hot look on trails, beams, lights, primitives | `Emission` (+ `EnergyMaterial`) | stacked copies for glow, a custom glow shader | [Materials & Emission](../systems/MATERIALS_EMISSION.md) |
| Screen impact: flash, grading, shockwave or heat distortion, vortex | `ImpactFrame`, `Distortion`, `ScreenRegion`, `Effects.Impact` | a full-screen post pass of your own | [Impact & Distortion](../systems/IMPACT_DISTORTION.md) |
| Scene mood: darker sky, fog, exposure, tint | `Atmosphere` | a full-screen tint shader | [Sky & Atmosphere](../systems/SKY_ATMOSPHERE.md) |
| A procedural sky event: black hole, portal, eclipse, rift, aurora, distant lightning | `Sky` (`Effects.sky`) | sky images faking a lens | [Sky & Atmosphere](../systems/SKY_ATMOSPHERE.md) |
| A picture, flipbook or pre-rendered 3D object in the sky | `SkyImage`, `SkyImpostor` | a model when a picture is enough | [Sky & Atmosphere](../systems/SKY_ATMOSPHERE.md) |
| Sky background, stars, constellations, nebulae | `Backdrop`, `StarField`, `Nebula` | many sky images | [Sky & Atmosphere](../systems/SKY_ATMOSPHERE.md) |
| Hide or replace the vanilla sun or moon | `Celestial` | painting over them in a pass | [Celestial](../systems/CELESTIAL.md) |
| A lit planet, moon with phases, gas giant, rings, star | `Celestial.Solid` (hosted by `SkyImage.body` or the sun/moon) | stacked textures, nebula tricks | [Celestial](../systems/CELESTIAL.md) |
| A modeled object in the sky (cubes, bones, clips): station, ship, creature | `Model` + `SkyModel` | image stacks, entities | [Models](../systems/MODELS.md) |
| A space scene with its own scale and camera, or a sky object coming into the world | `CinematicScene` (+ `CinematicCamera`, `CinematicWindow`) | entities, a new dimension, a second camera system | [Cinematics](../systems/CINEMATICS.md) |
| Real, persistent destruction: crater, trench, meteor that stays | `TerrainEdit` (`carve` first; `burn`, `fill`, `structure` only if they must stay) | `level.setBlock` loops, repeated explosions | [Terrain](../systems/TERRAIN.md) |
| Damage, knockback, cost at the right moment | `Effects.cue` on a Timeline marker | client-side damage, animation keyframes | [Integration](../systems/INTEGRATION.md) |
| A boss with phases, a bar and effects from bones | `Boss`, `Bosses`, `RigAnchors`, `Point.socket` | your own phase loop and bar packets | [Bosses](../systems/BOSSES.md) |
| An effect for the whole server or dimension, or a permanent dimension sky | `WorldEvents`, `SkyProfiles` | many local instances | [Sky & Atmosphere](../systems/SKY_ATMOSPHERE.md) |
| A camera film for the caster | `AddonLayers.film` | moving the player | [Integration](../systems/INTEGRATION.md) |
| Your own full-screen shader (when nothing above fits) | `AddonLayers.post` + `post.pass` with `calamidade_fx.glsl` | bypassing the pass budget | [Integration](../systems/INTEGRATION.md), [glsl.md](glsl.md) |
| The main effect of a crowded scene must always show | `withPriority(Effects.Priority.HERO)` on that effect only | marking everything HERO | [Timeline](../systems/TIMELINE.md) |

## How they combine

- **One clock.** Phases, tracks and markers of the effect's `Timeline` drive every system above; use the same track for
  a beam's width, its light and its distortion so they stay in step (`Timeline.Builder.oscillator` for pulses).
- **One point vocabulary.** `Point` (center, entity, socket, `Point.skySocket`, `Point.cinematic`,
  `Point.terrainFront`) anchors beams, trails, lights, particles and decals alike.
- **Light is separate.** No system lights the world by itself: decals, primitives, particles and sky objects never
  create a light; add an explicit `Light` (or `Light.along(beam)`) on the same track.
- **Destruction vs decoration.** `TerrainEdit.carve` destroys, `TerrainPalette` transforms on purpose, `Decal` is a
  temporary visual. Ordinary attacks: carve + decals, short or no terrain heat.
- **Budgets are per system and per quality profile.** Quality decides fidelity, not existence; check F7 and
  `/calamidade bench` instead of multiplying instances.
