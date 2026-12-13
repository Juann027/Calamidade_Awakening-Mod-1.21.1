# Limitations and known problems

Current technical limits, known problems and validation gaps of the engine, in one place (0.20.0). Each system chapter
keeps its own detailed limitations section (links at the end). Deferred features and planned fixes are in
[ROADMAP.md](ROADMAP.md); measured results in [VALIDACAO.md](VALIDACAO.md).

## Native experiments

Both [0.20.0 switches](RIMULIB.md) are opt-in. The scene camera leaves player controls active.
The native colour pass covers isolated screen grades only. Streaks require the compatibility path. Neither
path has hardware or shader-pack approval. RimuLib 1.3.0 is still required.

## Known problems

| Problem | Status | Where |
|---|---|---|
| Receiver budget exhaustion | 0.17.3 skips unrepresentable rows. Existing grids may clip growth. | [Decals](systems/DECALS.md) |
| Receiver reload | 0.17.3 recaptures changed chunks. Original block identity across an absence is unknowable. | [Decals](systems/DECALS.md) |
| Slabs, stairs, paths and snow layers | Whole-cell approximation remains, including possible tint on overlapping entities. | [Decals](systems/DECALS.md) |
| Unintended shaking | Unrequested compositor impulse identified. The maintainer's exact scene still needs confirmation. | [Procedure](TESTE-REAL.md) |
| Owner lifetime | Explicit ends replace the clock heuristics. Lost ends reconcile as cancellation. Independent effects still outlive owners by design. | [Integration](systems/INTEGRATION.md) |
| Moonrise does not start together with RimuLib 1.3.0 | external incompatibility (RimuLib) | [RIMULIB.md](RIMULIB.md) |
| The largest terrain edits still cost planner and writer time beyond the 0.16.6 fast path | performance limitation | [Terrain](systems/TERRAIN.md) |

## Validation gaps

The native 720p trail run missed seven checks on short-lived motion and simultaneous effects.
A reduced resolution control cannot qualify the standard run. Recheck the sword sweep, projectile,
examples and integration scene with enough rendered samples on real hardware. Keep publication on hold.


For the current measurements and failures see [VALIDACAO](VALIDACAO.md). Follow [TESTE-REAL](TESTE-REAL.md)
to close these gaps before publication.

- Retest on physical hardware, including integrated graphics. Historical approvals for 0.16.3 and 0.17.0
  do not certify this line. Visual review and a 30-minute soak are still required.
- The Fabulous terrain test covers the effective graphics mode and one lab. Check post processing, depth
  and translucent objects on physical hardware and run third-party rendering mods separately.
- Two real loopback clients exercised late join, bosses, terrain, dimension changes and reconnect.
  Repeat with remote players, including visual agreement on a paused progressive front, range exit and
  return, resource reload and interactions with protection mods. The cloud server stalled on Nether travel.
- Studio 1.2.0 exports require 0.17.1 exactly. The retargeted probe is synthetic. Re-export a full project
  with updated metadata and check textures, animation and attached boss behavior before distribution.

## Structural limitations (by design)

- Light is **visual**: it never changes the game's light level (spawning, plants), casts no shadow and does not light
  what is off screen.
- Outside the Terrain API the engine is **cosmetic**: damage and consequences come from addon cues.
- Calamidade depends on **RimuLib 1.3.0** at run time and exposes some RimuLib types in `api.v1`
  (`AddonLayers.Post`, `AddonLayers.film`); see [RIMULIB.md](RIMULIB.md).
- Server and clients must run the **same engine version** (the network protocol changes between minor versions).
- Only one mixin exists per need (celestial draws, decal receivers), both optional (`require = 0`).

## Engine limits and budgets

The per-frame budget is a rule (AGENTS.md rule 8): never bypass it. Moved verbatim from `AGENTS.md` in 0.17.2.

| Item | Limit |
|---|---|
| Addon effect duration | 1..12000 ticks (20 ticks = 1 s) |
| Definition radius | (0, 512] blocks; also the extent of the frustum test (2.5 × radius) |
| Distribution range | 16..1024 blocks (default 128) |
| Simultaneous instances | 64 on the server; 96 resident per client |
| Per source (0.10, server config) | 16 per player, 4 per mob, 2 per block; SCRIPT without a per-source limit; 16 of the 64 slots only for players. Over the limit: `Optional.empty()`, no error |
| Orientation (0.10) | any yaw (normalized to [-180, 180)); pitch [-90, 90]; `Placement` offsets up to 1024 blocks |
| Cooldown per source and effect (0.10) | 0..72000 ticks |
| Effects drawn per frame | 3 / 8 / 16 / 32 (LOW / BALANCED / HIGH / ULTRA, 0.11.2; the default AUTO mode chooses the profile; caps editable in the client config up to 64); HERO go first and take slots |
| HERO effects drawn | at most 2 per frame, the nearest; never cut by the limit above |
| Addon passes per frame | 1 / 3 / 6 / 12 (up to 16 in the config), shared between card shaders and `post.pass` of NORMAL effects, by priority |
| HERO passes per frame | 1 / 2 / 3 / 4, the own budget of `withPriority(Priority.HERO)` effects |
| Mesh vertices per frame | 12 000 / 48 000 / 96 000, shared among the visible effects |
| Beams (`Effects.beams`) | up to 16 per effect; 16 / 64 / 128 / 128 per frame, from the most important effects; one `beams` pass per frame, charged to the HERO budget if a drawn HERO effect has beams, otherwise to the common one |
| Lights (`Effects.lights`) | up to 32 per effect (0.15 phase 3); **since 0.15 phase 5** 32 / 80 / 176 / 192 lights and 24 / 60 / 132 / 192 cookies per frame (LOW..ULTRA; phase 4 defaults 24 / 64 / 128 / 192 and 16 / 48 / 96 / 128 migrate once, customized values stay); absolute safety maximum 192 lights and 192 cookies; cookies never above the applied lights. **Since 0.15 phase 4 (coverage first, config `quality.coverage`, on by default):** every eligible instance delivers its lights, even outside the drawn-effects cap (only the light: volume, beams, meshes and addon passes stay under the cap); over the cap, spread over 8-block world cells and admission by tile density (cap/3 lights and cap/4 cookies per tile, up to 192); the `lights` pass is the engine's (`Pool.ENGINE`), outside the addon pass budget. Visual light: it does not change the game's light level |
| Atmosphere pass | 1 per frame, the engine's, outside the addon budget; only with an active atmosphere |
| Atmosphere blending | the 2 with the highest weight |
| Phase, track and marker names | `[a-z0-9_]`, up to 64 characters |
| Impact | duration 1..20 ticks, strength (0, 1] |
| `ctx.living(radius)` | radius up to 128 blocks |
| Card | cooldown 1..72000 ticks; shots with FOV 25..110 and the camera up to 128 blocks away |
| Terrain (0.11) | up to 4 edits per effect; shape up to 8 primitives, reach up to 128 blocks, rough edge up to 8; shell 1..4; fill up to radius 16; structure up to 32 per axis (config); server default: 150 000 planned positions per edit (air counts too), 16 384 entries per tick for the whole server, shared in arrival order by the running edits (`blocksPerTick` only limits one edit; it does not reduce the total), undo for 10 minutes (16 snapshots) |
| Terrain (0.16.6) | scanned cells (not the box) bounded by `MAX_CELLS`; progressive fronts: duration 1..6000 ticks, delay ≤ 1200, ≤ 512 waves, band ≤ 16 blocks; a front consumes only what it wrote from the shared per-tick budget; chunk tickets ≤ `terrainChunkTickets` (256) server-wide, only on chunks already loaded; overlapping edits queue (revalidated after 100 ticks); `terrain_progress_v1` sends at most one correction per second per edit, on state changes only |
| Sky layers (0.12) | up to 6 per effect; 2 / 4 / 6 / 8 painted per frame (LOW / BALANCED / HIGH / ULTRA), global events first, then the dimension sky, then HERO, then weight; 1 lens on LOW, 2 on the others; `sky` pass 1 per frame, the engine's, outside the budget, only with an active layer |
| Images and impostors (0.14, branch) | up to 8 images and 4 impostors per effect or profile state; 8 / 24 / 48 / 96 images and 2 / 4 / 8 / 16 impostors drawn per frame (LOW / BALANCED / HIGH / ULTRA); one draw call per run of sprites with the same texture; sky texture memory 64 / 128 / 256 / 512 MiB; uploads per frame 1 / 1 / 2 / 2 (4 / 8 / 16 / 32 MiB); no post pass of their own (the front layer only with `FRONT` and a `sky` pass in the frame) |
| Sky backgrounds (0.14, branch) | 1 per effect or profile state; up to 2 drawn per frame (the main one and, while it is not opaque, the one below: a transition without the game's sky in between), global events first, then the dimension profile, then HERO and opacity; static geometry (a cube, a 64 × 32 sphere), one texture per PNG; no post pass of their own |
| Global events (0.12) | `worldEventsMax` 4 (SERVER config, up to 16), one per effect, priority 0..100; profile sky transition 0..12000 ticks; up to 16 states per profile |
| Bosses (0.13) | `bossMaxActive` 16 (SERVER config, up to 64); up to 32 phases and 64 transitions per boss; 8 enter or exit effects and 8 periodic actions per phase; `minDwell` 0..1200 (default 20); `maxPerBoss` 8 (1..32) only for starts by the controller of an entity with an attached controller, in the same count as the entity, within the total of 64 and the player reserve; bar visible at 16..256 blocks (default 64) |
| Celestial (0.16.1 part B, branch) | up to 4 overrides per effect or profile state; per body at most 2 replacements drawn (a crossfade), own lane outside every other budget; ≤ 4 quads per frame at the vanilla sky stage; size ≤ 120°, intensity ≤ 16; no post pass; nothing at all without an override |
| Celestial solids (0.16.9, branch) | bodies with detail 6 / 12 / 24 / 32 per frame (LOW..ULTRA), max level 1 / 2 / 3 / 3, noise octaves 1 / 2 / 3 / 4, detailed coverage 0 / 25 % / 50 % / unbounded; bodies past the caps drop to level 0 (silhouette, light, phase), never removed; inside the existing image caps (8 / 24 / 48 / 96) and the celestial lane; `pixels` ≤ 256, rings ≤ 4 radii, halo ≤ 3, light intensity ≤ 16; no pass, no packet |
| Sky models (0.17.0, branch) | ≤ 4 per effect; instances as geometry 2 / 6 / 12 / 24, quads 2 048 / 12 000 / 32 000 / 65 536, animated bones posed per frame 64 / 256 / 768 / 1 536, draw calls 8 / 24 / 48 / 96 (LOW..ULTRA); past the caps: fallback or hidden (bones: reduced rate, then frozen pose); LOD FULL ≥ 96 px, REDUCED (every 4th frame), FALLBACK < 24 px (15 % hysteresis); mesh uploads ≤ 98 304 vertices per frame; bone rows ≤ 2048; files ≤ 256 bones, 4096 cubes, 64 locators, 64 clips; textures inside the sky texture budget; no pass, no framebuffer, no packet |
| Cinematic scenes (0.17.1, branch) | ≤ 32 objects and ≤ 16 camera shots per scene, path keys ≤ 64, parent chain ≤ 8, `worldRange` ≤ 512 blocks; scenes drawn 1 / 2 / 3 / 4 and objects per scene 12 / 24 / 32 / 32 (LOW..ULTRA; HERO, then weight, then age); frustum cull before posing; scene models and sprites inside the sky model and image caps; near-world switch with 10 % hysteresis; one window shader quad twice per open window; no framebuffer, no packet; nothing at all without a scene |
| Emission (0.16.1, branch) | core, halo and body intensity ≤ 16 (linear light), halo spread ≤ 4 half-widths (LOW draws ≤ 1), bloom strength ≤ 4; one emission row per drawn emissive trail (≤ 256); selective bloom only for trails, one shared buffer, one downsample chain and one composite per frame (LOW none, BALANCED 4 levels, HIGH 5, ULTRA 6), released after 600 idle frames; trail, beam and light budgets unchanged |
| Primitives (0.16.4, branch) | up to 16 per effect; 48 / 128 / 256 / 384 drawn per frame (LOW..ULTRA; test profile 512), HERO and higher priorities first, then the nearest; own lane (not cut by the effect cap); quads count against the trail segment budget and draw calls; one emission row each (50 texels); no post pass |
| Beam paths (0.16.5, branch) | ≤ 32 points per path (profile caps 12 / 20 / 28 / 32), 160 / 640 / 1 536 / 2 560 path points per frame, strands ≤ 6 and branches ≤ 8 per beam (LOW ≤ 1 strand and no branch, BALANCED half), all inside the beams row cap 16 / 64 / 128 / 128; `Light.along(...).pieces` ≤ 8, each a light of the budget; trail extras ≤ 2 cross ribbons + 4 strands (LOW none) inside the segment budget; no extra pass |
| Materials (0.16.4, branch) | up to 2 layers per material; LOW 1 layer and 2 noise octaves, BALANCED/HIGH 3, ULTRA 4; six texels per host in the existing rows; no texture, no pass |
| Trails (0.16, branch) | up to 8 per effect; 64 / 128 / 192 / 256 trails, 2 500 / 6 000 / 12 000 / 18 000 segments and 16 / 32 / 48 / 64 draw calls per frame (LOW..ULTRA; client option `quality.trailDetail` 25–200 % scales trails and segments; maxima 256 / 32 768 / 96); ≤ 256 samples per trail, lifetime ≤ 200 ticks, ≤ 128 fading orphan instances; own lane (not cut by the effect cap); no post pass |
| `terrain` pass (0.11) | 1 per frame; 2/4/8 hot zones and 4/8/8 stand-ins; paid before the lights (HERO or common); structure meshes 1/2/4 per frame |

## Budget notes for effect authors

Moved verbatim from the `calamidade-efeitos` skill in 0.17.2 (the table is the 0.11.1 one, kept for history; the
current caps are in the table above).

Since 0.12.0: sky layers 2/4/6/8 per frame (LOW/BALANCED/HIGH/ULTRA) in their own pass outside the budget; global events up to 4 (SERVER config). The table below has the 0.11.1 numbers (the measured 0.11.2 profiles are in [Timeline, Priority & Frame Budget](systems/TIMELINE.md); drawn effects are 3/8/16/32 since then).

| Resource | LOW | BALANCED | HIGH |
|---|---|---|---|
| Effects drawn per frame | 3 | 6 | 12 |
| Addon passes (cards + `post.pass`) | 1 | 2 | 4 |
| HERO effect passes (own budget) | 1 | 2 | 3 |
| HERO effects drawn (the nearest) | 2 | 2 | 2 |
| Mesh vertices | 12 000 | 48 000 | 96 000 |
| Engine raymarch steps | 8 | 14 | 22 |

- `post.pass` returns `false` without a slot; the callback runs anyway, so bloom, shake and flash still apply. A card shader already uses a slot.
- Atmosphere pass: 1 per frame, the engine's, outside the budget.
- Beams pass: 1 per frame for all beams (16/48/128), charged to the HERO budget if a HERO effect has beams, otherwise to the common one.
- Lights pass: 1 per frame for all lights (profiles 32/80/176/192 lights and 24/60/132/192 cookies since 0.15 phase 5; 24/64/128/192 and 16/48/96/128 in phases 3 and 4), before the effects and the atmosphere. Since phase 4 it is the engine's pass (`Pool.ENGINE`), outside the addon pass budget; the beams pass is paid before the addon passes.
- **Coverage first (0.15 phase 4):** quality decides fidelity, not existence. Instances outside the drawn-effects cap keep delivering **their lights** (only those); over the light cap the engine spreads the selection over world cells and readmits lights where the tile has room. For the addon: mark combat information with `Light.Priority.CRITICAL` (never traded for decoration, cookie first), ambience with `DECORATIVE`; `Cookie.Fallback.NONE` when the light makes no sense without its image (it gets cookie priority); do not multiply instances to "have more light" (32 per effect). Diagnostics: F7 page 2 (resident/eligible/drawn/light-only instances, declared lights, the reason for every loss, CUSTOM caps). Restoring caps: `/calamidade_client quality defaults <profile|all>`. Chapter [Lighting](systems/LIGHTING.md), "Fase 4" and "Phase 5"; lab `/vfxsample coverage arena|combat|mixed|cinematic|stress`. Scenes packed in the middle of the screen keep fewer extra lights than spread ones (the density admission never raises the busiest tile): spread decorative lights over the scene instead of piling them.
- `terrain` pass (0.11.0): 1 per frame for the heat and the stand-ins (2/4/8 zones, 4/8/8 stand-ins), paid after the beams and before the lights; structure meshes 1/2/4 per frame.
- Duration up to 12000 ticks; radius up to 512; range 16..1024; 64 instances per server (0.10: 16 per player, 4 per mob, 2 per block and 16 slots reserved for players, configurable on the server).
- Mandatory accessibility: own full-screen passes × `post.screenEffects()`; no flashing with `!post.flashAllowed()`; no zoom or blur with `!post.motionEffects()`.

## Per-system limitation sections

- Lighting: [systems/LIGHTING.md#limites-e-cuidados](systems/LIGHTING.md#limites-e-cuidados)
- Lighting (0.15): [systems/LIGHTING.md#limites-que-continuam-existindo](systems/LIGHTING.md#limites-que-continuam-existindo)
- Beams: [systems/BEAMS.md#limites-e-cuidados](systems/BEAMS.md#limites-e-cuidados)
- Beams (0.16.5): [systems/BEAMS.md#8-limitations](systems/BEAMS.md#8-limitations)
- Trails: [systems/TRAILS.md#known-limitations](systems/TRAILS.md#known-limitations)
- Terrain: [systems/TERRAIN.md#limites-e-cuidados](systems/TERRAIN.md#limites-e-cuidados)
- Terrain (0.16.6): [systems/TERRAIN.md#10-limitations](systems/TERRAIN.md#10-limitations)
- Decals: [systems/DECALS.md#8-limitations](systems/DECALS.md#8-limitations)
- Materials & Emission (0.16.1): [systems/MATERIALS_EMISSION.md#13-known-limitations](systems/MATERIALS_EMISSION.md#13-known-limitations)
- Materials & Emission (0.16.4): [systems/MATERIALS_EMISSION.md#10-limitations](systems/MATERIALS_EMISSION.md#10-limitations)
- Impact & Distortion: [systems/IMPACT_DISTORTION.md#budget-safety-and-limitations](systems/IMPACT_DISTORTION.md#budget-safety-and-limitations)
- Sky & Atmosphere (0.8): [systems/SKY_ATMOSPHERE.md#limites-e-cuidados](systems/SKY_ATMOSPHERE.md#limites-e-cuidados)
- Sky (0.12): [systems/SKY_ATMOSPHERE.md#limites-e-cuidados-1](systems/SKY_ATMOSPHERE.md#limites-e-cuidados-1)
- Sky (0.16.2): [systems/SKY_ATMOSPHERE.md#8-limitations](systems/SKY_ATMOSPHERE.md#8-limitations)
- Celestial (0.16.1): [systems/CELESTIAL.md#11-known-limitations](systems/CELESTIAL.md#11-known-limitations)
- Celestial (0.16.9): [systems/CELESTIAL.md#9-limitations](systems/CELESTIAL.md#9-limitations)
- Models: [systems/MODELS.md#9-limitations](systems/MODELS.md#9-limitations)
- Cinematics: [systems/CINEMATICS.md#10-limitations](systems/CINEMATICS.md#10-limitations)
- Bosses: [systems/BOSSES.md#limites-conhecidos-e-o-que-não-foi-validado](systems/BOSSES.md#limites-conhecidos-e-o-que-não-foi-validado)
- Integration (0.10): [systems/INTEGRATION.md#7-limites-e-custo](systems/INTEGRATION.md#7-limites-e-custo)
