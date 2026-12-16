---
name: calamidade-efeitos
description: Creates or changes visual effects of Calamidade_Awakening (VFX engine for Minecraft 1.21.1, NeoForge, RimuLib) and its addons. Routes each need (Timeline, HERO priority, Atmosphere, Beam and BeamPath, Light and cookies, Trail ribbons, Emission and EnergyMaterial, Primitive, ParticleEmitter, Decal, ImpactFrame and Distortion, Sky layers, SkyImage, Backdrop, Celestial bodies, Blockbench sky Model, CinematicScene, TerrainEdit craters and progressive fronts, Boss, WorldEvents and SkyProfiles, cues, camera films, post passes) to the right system chapter, with the overlap audit, definition, test and common-mistakes checklists.
---

# Creating effects in Calamidade_Awakening

Read `AGENTS.md` first (non-negotiable rules: public API, network, licenses, javap, git, budgets, language). This skill
is a router: it keeps the steps every effect shares and sends you to the **one** system chapter you need. Each chapter
in `docs/systems/` starts with "At a glance" and "Agent notes" (the workflow, API usage, caps, lab and tests of that
system); read those before the historical parts. Exact signatures: `docs/ai/API-REFERENCIA.md` (generated). Complete
examples: `docs/ai/receitas/`. Commands and tasks: `docs/REPO_MAP.md`, `docs/COMMANDS.md`.

## When to use

- A new effect in an addon (or in `examples/vfx-sample`).
- Changing the script, visuals, camera or gameplay of an existing effect.
- Giving a fight or an area a mood (sky, fog, darkness), a sky event, a planet, a sky model or a space scene.
- Triggering an effect from an item, a block (block entity) or a mob's attack, or turning it toward a direction.
- Using Calamidade from another mod: [depend-on-calamidade.md](../../../docs/getting-started/depend-on-calamidade.md).

Do not use it to change the engine itself (internal rendering, network, registry): follow `docs/ARQUITETURA.md`,
`docs/REPO_MAP.md` and `docs/RIMULIB.md`.

## Overlap audit first (permanent rule, since 0.16.8)

Before writing any new feature, system, public type or engine change for an effect, make the table of AGENTS.md rule 13:
for each need, does it (a) already exist, (b) compose from existing systems, (c) need an extension, or (d) need new
infrastructure? Prefer (a)–(c). In an addon this usually means: a single glowing shape is a `Primitive`, a ribbon a
`Trail`, a mark a `Decal`, world light a `Light`, many small elements `ParticleEmitter`, a sky body a
`Celestial.Solid`, a modeled sky object a `SkyModel`, a 3D space scene with its own camera a `CinematicScene` — never
one system imitating another (no per-particle Primitive, no light per spark, no decal per ember). Table of choices:
[DECISION-GUIDE.md](../../../docs/ai/DECISION-GUIDE.md).

## Route by need

| Need | Read (Agent notes first) | Lab |
|---|---|---|
| Phases, tracks, markers, sustain, HERO, frame budget | [Timeline](../../../docs/systems/TIMELINE.md) | — |
| Sky mood, fog, exposure; sky layers; images, backdrops, stars; global events; dimension sky | [Sky & Atmosphere](../../../docs/systems/SKY_ATMOSPHERE.md) | `/vfxsample celestial ...` |
| Beams, curves, helices, branching lightning, flares | [Beams](../../../docs/systems/BEAMS.md) | `/vfxsample beam hero` |
| Light on the world, spotlights, projectors, cookies, coverage | [Lighting](../../../docs/systems/LIGHTING.md) | `/vfxsample coverage ...` |
| Motion, sword and weapon trails, ribbons | [Trails & Ribbons](../../../docs/systems/TRAILS.md) | — |
| Glow, neon, plasma, energy materials, primitives, oscillators | [Materials & Emission](../../../docs/systems/MATERIALS_EMISSION.md) | — |
| Sparks, dust, embers, smoke, motes | [Particles](../../../docs/systems/PARTICLES.md) | `/vfxsample particle <demo>` |
| Scorch, cracks, runes, frost, slash marks | [Decals & Surface FX](../../../docs/systems/DECALS.md) | `/vfxsample surface hero` |
| Impact frames, grading, screen distortion | [Impact & Distortion](../../../docs/systems/IMPACT_DISTORTION.md) | `/vfxsample impact ...` |
| Vanilla sun/moon overrides, planets, moons, rings, stars | [Celestial](../../../docs/systems/CELESTIAL.md) | `/vfxsample celestial <category> <demo>` |
| Blockbench models in the sky | [Models & Blockbench](../../../docs/systems/MODELS.md) | `/vfxsample models <demo>` |
| Space scenes, scene cameras, portals, sky-to-world handoff | [Cinematics](../../../docs/systems/CINEMATICS.md) | `/vfxsample space <demo>` |
| Craters, trenches, progressive fronts, falling structures | [Terrain](../../../docs/systems/TERRAIN.md) (rule 11) | `/vfxsample terrain ...` |
| Bosses, phases, bars, rig sockets | [Bosses](../../../docs/systems/BOSSES.md) | — |
| Definition, cards, cues, orientation, triggers, post passes, camera films, network | [Integration & Networking](../../../docs/systems/INTEGRATION.md) | — |
| Limits and budgets | [LIMITATIONS.md](../../../docs/LIMITATIONS.md) | F7, `/calamidade bench` |

## Shared steps

### 1. Definition

Start from the skeleton: `python3 scripts/novo_efeito.py <namespace> <name> --project <addon> [--card]` (compiles without edits, registers itself in `FMLConstructModEvent`, command `/<namespace> effect <name>`). Or copy the closest recipe.

- `Effects.Definition(ticks, radius, argb, Shape, Material, particle, sound[, Impact])`, `.withRange(blocks)`.
- Protagonist (chapter [Timeline](../../../docs/systems/TIMELINE.md), recipe 13): `.withPriority(Effects.Priority.HERO)` only on the main effect of the scene (boss attack, final blow). It goes before NORMAL effects, is never cut by the drawn-effects limit (at most 2 HERO per frame, the nearest) and has its own pass budget (1/2/3). Do not mark everything as HERO: the third, farthest HERO is simply not drawn.
- Radius: the frustum test uses 2.5 × radius around the center. Cover everything the shader draws (tall beam, large cube), otherwise the effect disappears when the center leaves the screen.
- Chapter: [Integration](../../../docs/systems/INTEGRATION.md) (definition, cards). Recipes: all.

### 2. Script, visuals, gameplay

Build the `Timeline` right after `register`, then each system from its chapter. Registration order:
`Effects.register` → `timeline` → `atmosphere` / `beams` → `lights` → `terrain` / `sky` → `cue`. Damage and
consequences only in `Effects.cue` on a marker (server). Use the same timeline track for values that must stay in step
(beam width, its light, its distortion).

### 3. Accessibility and budget

Own full-screen passes × `post.screenEffects()`; no flashing with `!post.flashAllowed()`; no zoom or blur with
`!post.motionEffects()`. Check `post.passesLeft()` before extra passes. Numbers per profile and author notes:
[LIMITATIONS.md](../../../docs/LIMITATIONS.md#budget-notes-for-effect-authors).

### 4. Test

1. `./gradlew build` (includes `checkShaders`, `checkApiDocs`, `checkRecipes`, `checkDocLinks`), `./gradlew dist`,
   the addon build. Beams and lights without the game: `node scripts/previa_passes.cjs`.
2. In game: the effect's command; **F7** overlay; **F8** on LOW, BALANCED, HIGH and ULTRA; screen effect intensity at 0;
   "hide flashes" on; "motion effects" off; oriented effects facing several directions; `/calamidade status`.
3. Load: `/calamidade bench <n> <effect>` and `/calamidade_client record 30`.
4. Touched terrain, server or network code? `./gradlew testGame` and `xvfb-run -a ./gradlew testClient`; the system
   chapter names its own suites. When to run what: AGENTS.md, "When to run each test".
5. Manual procedure: `docs/TESTE-REAL.md`. Record what you measured in `docs/VALIDACAO.md`.

## Common mistakes

- Registering outside mod construction (cards are closed in the items `RegisterEvent`). Use the `@Mod` constructor or `FMLConstructModEvent`.
- Wrong order: `cue` before `timeline`, or an atmosphere that reads a track before the timeline.
- A phase or track name with an uppercase letter or a hyphen (`[a-z0-9_]`).
- A grid or pattern that "swims" with the camera: use coordinates relative to a fixed point (the effect center), not `scenePosAt` directly.
- `#include` of a file that is not in the shader's namespace (RimuLib does not look in the engine's namespace).
- Using RimuLib or Minecraft types without checking them with `javap` (see `AGENTS.md`).
- Writing "forward" with `Point.center(0, 0, d)` expecting the look direction without passing an orientation: without `Placement`/yaw, forward is south.
- Ignoring the empty `Optional` of a `start` (per-source limit, reserve, cooldown): it is not an error, it is a refusal.
- Starting effects or damage from animation keyframes on the client: the effect starts on the server.
- Terrain without a marker on the impact frame (the block swap becomes visible) or a definition radius smaller than the stand-in's fall (the stand-in disappears when the center leaves the screen).
- Expecting the Terrain API to load chunks: chunks with nobody nearby are skipped (`/forceload` in tests). Since 0.16.6 a running job keeps the chunks it writes loaded (only those already loaded when it started).
- Repeated vanilla explosions or per-tick `setBlock` loops for a big crater or a moving trench: use one `TerrainEdit` with `.progressive(...)`.
- Treating "destruction" as excavate + `burn` + `fill` (+ structure) by default, copying the meteor; using a structure or fill for debris, fire or dust that only needs to appear; replacing blocks on every pulse of a repeated attack; raising `terrainBlocksPerTick`/`terrainMaxVolume` as the first answer to a stall.
- New user-facing text hardcoded in Java instead of an `en_us.json` key, or Portuguese command names in new docs (use the English canonical names of `docs/COMMANDS.md`).
