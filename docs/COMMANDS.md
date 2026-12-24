# Command reference (0.17.1 Experimental, VFX Sample 1.17.1)

## Synthetic Space Laboratory (VFX Sample 1.17.1: cinematic scenes)

| Command | Shows |
|---|---|
| `/vfxsample space orbit` | a planet, its moon and a satellite on orbits, lit by a scene star; anchored 150 blocks north, walk for parallax |
| `/vfxsample space approach` | the sky's ringed giant handed over to a scene; the camera flies to it while it grows |
| `/vfxsample space station` | full immersion: a ship approaches a spinning station over a giant planet (follow, then orbit) |
| `/vfxsample space creature` | a leviathan crosses the sky and comes down to the player (sky to near-world stage) |
| `/vfxsample space portal` | a portal frame in the world with another system seen through it |
| `/vfxsample space battle` | a fleet against a leviathan around a mothership; beams, lights and sparks on scene points |
| `/vfxsample space hero` | HERO priority: a shooting star streaks past a ringed giant; the camera chases it |
| `/vfxsample space stress <1..64> [models\|bodies\|mixed]` | up to 4 scenes of 16 objects for caps, culling and F7 |
| `/vfxsample space list` · `stop` · `reset` | list the demos; release (fade); end at once |

The same demos are under `/vfxsample celestial space <demo>` (one lifecycle with the Celestial Laboratory). Night
(`/time set 18000`) shows the scenes best. F7 sky page: "Cinematic" line. See
[CINEMATIC-0.17.1.md](systems/CINEMATICS.md#7-synthetic-space-laboratory-vfx-sample-1171).

## Model Laboratory (VFX Sample 1.17.0: Blockbench sky models)

| Command | Shows |
|---|---|
| `/vfxsample models satellite` | animated satellite (box UV, mirror, emissive beacon, three clips) |
| `/vfxsample models station` | spinning station with a translucent dome; a satellite docked to its `dock` socket |
| `/vfxsample models planet` | voxel planet with `WORLD` facing, clouds and rings, sun-lit |
| `/vfxsample models animated` | three orreries: blended clips, a timeline-scrubbed clip, a quarter-speed clip |
| `/vfxsample models creature` | a leviathan crossing the sky with `PATH` facing (swim, roar) |
| `/vfxsample models portal` | an opening, swirling, growing portal (unlit, emissive, translucent) |
| `/vfxsample models lighting` | one planet lit by the sun, a fixed direction, a lamp image, and unlit |
| `/vfxsample models lod` | stations at 2°, 6°, 20°, 45°: impostor fallback, reduced, full |
| `/vfxsample models hero` | a 70° hero station, its docked satellite and an orbiting leviathan |
| `/vfxsample models stress <1..48>` | n models (four per effect) for admission, demotion and F7 |
| `/vfxsample models list` · `stop` · `reset` | list the demos; release (fade); end at once |

The same demos are under `/vfxsample celestial models <demo>` (one lifecycle with the Celestial Laboratory). Morning
(`/time set 2500`) shows the lit sides best. F7 sky page: "Sky models" and "Model cost" lines. See
[MODELS-0.17.0.md](systems/MODELS.md#6-model-laboratory-vfx-sample-1170).


## Celestial Laboratory (VFX Sample 1.16.7: one tree for every sky-body demo)

| Category | Demos (`/vfxsample celestial <category> <demo>`) | Legacy alias (still works) |
|---|---|---|
| `overrides` | `vanilla`, `hide_sun`, `hide_moon`, `hide_both`, `replace_sun`, `replace_moon`, `big`, `dramatic`, `backdrop`, `transition` | `/vfxsample celestial <demo>` |
| `textured` | `phases` (texture phase sheet), `animated`, `emissive`, `garden`, `luminosity` | `/vfxsample celestial <demo>` |
| `motion` | `orbit` (custom replacement orbit), `orbits`, `orbits_fast`, `orbits_faster` (SkyMotion at 1×/20×/200×) | `celestial orbit`, `celestial orbits [normal\|fast\|faster]` |
| `analytic` | `phases` (phases from geometry), `pixel`, `planet`, `gasgiant`, `star`, `rings`, `system`, `hero` | `/vfxsample cosmos <demo>` |
| `eclipse` | `eclipse` (Sky eclipse disk over a replaced sun), `solid` (analytic dark body over an analytic star) | `celestial eclipse`, `cosmos eclipse` |
| `examples` | `sun`, `boss` | `celestial example sun\|boss` |
| `models` | `satellite`, `station`, `planet`, `animated`, `creature`, `portal`, `lighting`, `lod`, `hero` (0.17.0 sky models) | `/vfxsample models <demo>` |
| `space` | `orbit`, `approach`, `station`, `creature`, `portal`, `battle`, `hero` (0.17.1 cinematic scenes) | `/vfxsample space <demo>` |

Shared: `/vfxsample celestial stress <1..96>` (analytic bodies, rounded up to 8; alias `cosmos stress`), `list
[category]`, `stop` (release: fade back), `reset` (end at once). One lifecycle for every demo: starting one releases the
previous one, whichever path started it. Night demos look best at `/time set 18000`; `analytic star` replaces the sun (daytime). See [CELESTIAL-0.16.9.md](systems/CELESTIAL.md#6-celestial-laboratory-vfx-sample-1167). F7 sky page shows the "Solids" line.

## Particle Laboratory (VFX Sample 1.16.5)

/vfxsample particle basic|emitters|sparks|smoke|embers|energy|collision|terrain|hero; /vfxsample particle compare native|vanilla 250|1000|5000|10000 (matched live populations; `vanilla` spawns Minecraft particles on this client, singleplayer only); /vfxsample particle stress <1..32> (about 2 000 live particles per cell); /vfxsample particle stop (each emitter applies its end policy: DRAIN by default). `terrain` carves a trench (undo with `/calamidade terrain undo`). See [PARTICLES-0.16.8.md](systems/PARTICLES.md#7-particle-laboratory-vfx-sample-1165). F7 page 4 (Trails) shows the "Particles" lines.

## Surface FX Laboratory (VFX Sample 1.16.4)

/vfxsample surface scorch|slash|runes|frost|cracks|projection|shockwave|aftermath|hero; /vfxsample surface stress <1..32>; /vfxsample surface stop (cancels the player's lab decals; aftermath already detached stays until it fades or is cleared). `aftermath` carves a small natural crater (undo with `/calamidade terrain undo`). See [DECALS-0.16.7.md](systems/DECALS.md#9-surface-fx-laboratory-vfx-sample-1164). F7 page 3 shows a "Surface" line.

## Advanced Terrain Laboratory (VFX Sample 1.16.3)

/vfxsample terrain crater|trench|shockwave|meteor|excavate|hero|colossal; /vfxsample terrain stress <1..16>; /vfxsample terrain pause|resume|cancel|progress (the player's running lab edits, through `TerrainJobs`); /vfxsample terrain stop; /vfxsample terrain undo|stats (forward to `/calamidade terrain undo` and `stats`). `colossal` needs `terrainMaxVolume` ≥ 600000 and is refused on a default server. See [TERRAIN-0.16.6.md](systems/TERRAIN.md#8-terrain-laboratory-vfx-sample-1163).

## Advanced Beam & Trail Laboratory (VFX Sample 1.16.2)

/vfxsample beam laser|curve|whip|branch|slash|orbital|hero; /vfxsample beam stress <1..16>; /vfxsample beam stop (VFX Sample 1.16.2, engine 0.16.5). See [BEAM-0.16.5.md](systems/BEAMS.md#6-laboratory-vfx-sample-1162). F7 page 1 shows a "Beam paths" line (rows, points, strands, branches, dropped secondaries, scaled primaries) while path beams are drawn.

## Impact & Distortion Laboratory (VFX Sample 1.16.0)

 /vfxsample impact compositor|anime|neon|shockwave|heat|vortex|hero; /vfxsample impact stress <1..8>; /vfxsample impact stop. See [IMPACT-0.16.3.md](systems/IMPACT_DISTORTION.md#part-1--impact--distortion--0163-experimental) for practical setup and expected visuals.
 /vfxsample starfall; /vfxsample starfall huge; /vfxsample starfall stop (0.22.x). One hero effect at The Shooting Star's scale, 90 (huge: 150) blocks ahead: a falling star, a strobe of one-tick impact styles, hit-stop, a decaying flash, a radius-56 crater that also clears 36 blocks over it (about 800,000 planned blocks: raise `terrainMaxVolume` to 1,000,000; huge: about radius 88, up to 2,000,000) opened behind a molten front, a shock front of about 300 (huge: 420) blocks with dust walls, ejecta, a column of light, racing cracks and a title card. See [IMPACT_DISTORTION.md](systems/IMPACT_DISTORTION.md#hit-stop-and-title-cards-022x-experimental).
 /vfxsample lance (0.22.x). Orbital Lance, a Railgun-class strike 110 blocks ahead: a targeting ring and a locking ray, then a lance 32 blocks wide that bores a radius-48 shaft 100 blocks deep and clears 30 blocks above it (about 940,000 planned blocks: raise `terrainMaxVolume` to 1,200,000 or more) behind a descending molten front, with a cold strobe, hit-stop, a shock ring, rising debris and a title card.
 /vfxsample convergence (0.22.x). Three slanted lances from three skies land 70 blocks ahead, each with its own one-tick impact frame; the third opens a radius-28 crater (fits the default `terrainMaxVolume`). The world holds in a hit-stop, then the three moments come back as slanted comic panels (film panels, captured from the screen three ticks after each hit) that shatter into a title card.
 /vfxsample quake (0.22.x). A fist of light drops 50 blocks ahead and a shock front runs 120 blocks out along the ground: a hot ring of light on the front, chips of the ground and columns of dust thrown up as it passes three rings, cracks racing behind it, and each viewer's screen jolts when the front reaches them, not before. A radius-12 crater stays at the centre.
 /vfxsample domain (0.22.x). Closed Sky: a seal and a pillar of light open under the caster, then a dome of crimson light lines snaps out to 80 blocks. The close plays six one-tick impact frames (ink and negative in turn) and a hit-stop; inside, the sky turns into a black-to-crimson backdrop, embers rise and ash falls, a title card names it, and at the end the dome folds back into the caster. No terrain edit.
 /vfxsample cataclysm (0.22.x). Five chapters in one effect, about 38 s, 100 blocks ahead, each with its own title card: an omen (the sky closes, a 64-block seal, six pillars), a rain of six lances with their own impact frames (three leave craters), a convergence of the pillars into a star with comic panels of the rain, the star's landing (a strobe of twelve impact frames layered two at a time, hit-stop, a radius-56 crater behind a molten front, a shock front of 300 blocks with dust walls), and an aftermath of embers and ash. Needs `terrainMaxVolume` of 1,200,000.
 /vfxsample singularity (0.22.x). A black hole in four chapters, about 28 s, 80 blocks ahead: a tear opens 30 blocks up, an accretion disc of six tilted rings spins up and pulls embers in, the ground under it is eaten inward into a radius-40 hollow, then a collapse with a strobe of ten impact frames, hit-stop and a burst of two shock rings. Plans about 270,000 blocks.
 /vfxsample clash (0.22.x). A beam struggle in three chapters, about 34 s, 70 blocks ahead: a crimson orb and a cyan orb 72 blocks apart, their beams meeting in the middle with a local impact frame on every beat, the crimson side pushing the meeting point across with quicker beats, then the breakthrough: eight full-screen impact frames stacked at once, hit-stop, a radius-44 crater on the right and a shock ring 260 blocks out. Needs `terrainMaxVolume` of 1,200,000.
 /vfxsample railgun (0.22.x). An orbital shot at the scale of The Shooting Star's Railgun, about 45 s, 230 blocks ahead: a reticle of radius 200 draws itself on the ground, a star gathers 300 blocks up while twelve rails rise and the screen beats faster, then a column of light comes down and erases a radius-200 column through the whole height of the world (about 48 million blocks, whole sections swapped over many ticks), with sixteen impact frames in four waves, hit-stop and a shock ring 700 blocks out. Needs `terrainMaxVolume` of 50,000,000 and `terrainChunkPackets`; `terrainLoadChunks` writes the far side past view distance too. Use a copy of the world.
 /vfxsample showcase; /vfxsample showcase stop (0.22.x). Plays Convergence, Quake, Domain, Starfall, the Orbital Lance, Singularity, Clash and Cataclysm one after another (about 3 minutes), each where the player stands and looks when its turn comes. Starfall and the Lance need `terrainMaxVolume` of 1,200,000; with less, their craters are refused and the rest plays.

/vfxsample material materials|plasma|electric|corona|geometry|lighting|hero; /vfxsample material stress <1..16>; /vfxsample material stop (VFX Sample 1.16.1, engine 0.16.4). See [MATERIAL-0.16.4.md](systems/MATERIALS_EMISSION.md#8-laboratory-vfx-sample-1161).

English is the canonical language of every command. All commands need permission level 2 (operator), except
`/calamidade_client`, which runs on the client.

Portuguese names from earlier versions still work as **deprecated aliases** (see [Legacy aliases](#legacy-aliases)), so
existing scripts and tests do not break. New documentation, examples and scripts should use only the English names.

## Engine: `/calamidade` (server)

| Command | What it does |
|---|---|
| `/calamidade status` | Live instances, sources and limits on the server. |
| `/calamidade bench <count> [<effect>]` | Starts `count` (1..64) instances of `effect`, or of the default effect, in front of the player (benchmark load). |
| `/calamidade bench <count> mix` | Same, with a mix of the vfx-sample recipes. |
| `/calamidade bench stop` | Stops the benchmark instances. |
| `/calamidade fx list` | Lists live effect instances (order, effect, scope, dimension, source, owner, anchor, state). |
| `/calamidade fx orphans` | Lists sustained instances whose owner controller is gone. |
| `/calamidade fx stop <n>` | Stops instance `n`. |
| `/calamidade fx release <n>` | Releases sustained instance `n` (it plays its exit). |
| `/calamidade fx stopall` | Stops every instance. |
| `/calamidade world list` | Lists global events (World Events). |
| `/calamidade world stop <id>` · `release <id>` | Stops or releases a global event. |
| `/calamidade boss list` | Lists boss controllers. |
| `/calamidade boss phase <entity> <phase>` | Forces a boss phase. |
| `/calamidade boss signal <entity> <signal>` | Sends a signal to a boss controller. |
| `/calamidade boss detach <entity>` | Removes the boss controller from an entity. |
| `/calamidade terrain list` | Lists terrain edits that can still be undone. |
| `/calamidade terrain undo [last \| <id>]` | Undoes the last terrain edit, or edit `id`. |
| `/calamidade terrain stats` | (0.16.6) Terrain queues (planning, writing, fronts, overlap waits), chunks kept loaded, revalidations, cancels and the measured costs of the last commit: plan time and section classification, guard, commit and worst tick, MSPT, light checks, section packets, border updates, memory estimate. |

## Automatic benchmark: `/autobenchmark` (server, 0.21.x experimental)

| Command | What it does |
|---|---|
| `/autobenchmark <name> [rounds] [terrain]` | Runs the in-game terrain matrix by itself (permission 2, player only, `rounds` 1 to 5, default 2): a warm-up round, then per round and in VANILLA and CPU_MULTI (ABBA order) idle, T1 one r24 sphere, T2 four at once, T3 one anchored, T6 a rough r48 crater, T7 the same crater anchored. Then, unless `terrain` is given, the vanilla loads: 1000 zombies in a closed pen with idle and r48 crater steps in both modes per round (Z1000), then 500 villagers (V500) and 512 hoppers (H512), each measured once; the pen is built up in the air about 90 blocks behind the player, only where the whole box is air, lit by a glowstone roof so no monster spawns in it, and is removed without drops after its steps, together with any hostile mob that got into it (zombies need a difficulty above Peaceful; V500 and H512 run in VANILLA). If the game crashes during a load step the pen stays: its position is in the log. Then T5, a mode switch with eight edits in flight, and FX, sixteen engine effects. Edits open 70 to 140 blocks in front of the player and are undone after each step. It measures every server tick (mean, p50, p95, p99, worst), the client frames in singleplayer (FPS, 1 % low, frame p99, worst), GC time, marker wait and marker tick, guard and commit times, and checks that every plan equals a sequential plan of the same request. A step whose worst server tick and worst frame both reach 1 s and are about as long as each other (within 20 %) while GC and the engine's own work stay small was paused from outside the game (the operating system, power saving): it gets a `#paused` line and is left out of the summary. In singleplayer it also times the client's render-thread work per step, with mixins that only read the clock: light updates, light data from packets applied per frame, section compiles, uploads of compiled sections, and the block and light packets (`#cw` lines: total ms, worst frame ms and calls each, then which probes fired). At the end the chat shows a VANILLA against CPU_MULTI summary and a **[Copy the result]** button that copies the whole `CCE-BENCH` block; the full report is written to `<game dir>/calamidade_bench/autobench-<name>-<time>.txt`. While it runs, every terrain plan on the server uses the step's mode and the volume limit is at least 300,000 blocks (the r48 crater plans about 237,000); the config mode comes back at the end and the config file is never written. Needs terrain edits on in that dimension and `terrainUndoMinutes` > 0, `terrainUndoEdits` ≥ 8. Run it in a copy of the world, away from spawn protection, standing still and unpaused. |
| `/autobenchmark <name> <rounds> scale` | The scale suite instead of the matrix: edits at the size of The Shooting Star's effects (sizes from its public pages, see `engineering-knowledge/project-applications/target-scale.md`). A warm-up S1 in both modes, then per round and in ABBA order idle, S1 one rough bowl of radius 56 and depth 28 (the Hyperion addon's crater at power 1, about 443,000 blocks), S2 four of them at once (about 1.77 million), S3 a radius-64, 128-high column (about 1.7 million, a slice of the Railgun's column) and S4 four joined radius-64 columns, the largest single edit the shape limits allow (about 3.1 million). No loads, switch or effects steps. Edits open 50 to 330 blocks ahead, so the ground up to about 330 blocks ahead must be loaded (view distance 21); the volume limit is raised to 3,500,000 while it runs. Expect long stalls on server and client: that is what it measures. Same report format. |
| `/autobenchmark <name> <rounds> scale chunks`, `/autobenchmark <name> <rounds> terrain chunks` | The same run with `terrainChunkPackets` on for its length (0.22.x): edits reach the client as whole lit chunks. The `#cfg` line says `send CHUNKS` or `send SECTIONS`; every other run uses section packets, whatever the config says. |
| `/autobenchmark <name> <rounds> scale chunks adaptive [late]` | (0.22.x) Also an adaptive terrain budget of 15 ms a tick (`terrainMillisPerTick`); `late` also lets commits start when their plan and protection check are done instead of holding the marker's tick (`terrainCommitWhenReady`). The `#cfg` line names both. |
| `/autobenchmark <name> <rounds> railgun [load]` | (0.22.x) The Railgun suite: per round, in both modes, idle and R1, the Railgun's default shot (a radius-200 column through the whole build height 200 blocks ahead, about 48 million positions), with whole chunks, the adaptive budget and late commits for the run. The column reaches 400 blocks ahead, past view distance: `load` also loads those chunks (`terrainLoadChunks`) and writes them once ready; without it their sections are skipped and counted. Use a copy of the world. |
| `/autobenchmark stop` | Ends it early: stops the effects, waits for commits already writing, undoes every edit of the run and writes a partial report. Leaving, dying or an error stop it the same way. If the game closes or the world is saved and quit mid-run, the edits of the running step stay in the world. |

## Engine: `/calamidade_client` (client)

| Command | What it does |
|---|---|
| `/calamidade_client debug unlimited <effects> <passes>` · `debug off` | Internal test profile UNLIMITED (debug only). |
| `/calamidade_client debug measure effects \| passes \| all` | Cost measure sweep; writes a report. |
| `/calamidade_client debug lighttiles on \| off` | Tiled lighting on or off (comparison). |
| `/calamidade_client quality defaults low \| balanced \| high \| ultra \| all` | Restores the caps of a profile to the current defaults (other settings kept). |
| `/calamidade_client decals list \| clear` | (0.16.7) Prints the surface decal counters (live, aftermath, drawn, caps, culled, over cap, textured, cancelled, expired, evicted, unloaded) or removes every decal on this client. |
| `/calamidade_client particles list \| clear` | (0.16.8) Prints the native particle counters of the last frame (instances, emitters, alive, drawn, culled, rejected, refused, thinned, collisions, runs, rows, draining, lane CPU and allocation, caps) or drops every particle on this client. |
| `/calamidade_client coverage on \| off` | Coverage first on or off (light lane, density admission). |
| `/calamidade_client record <seconds>` | Records frame times for a benchmark (1..300 s). |

Keys: **F7** diagnostics pages (since 0.16.0 a fourth page: trails), **F8** cycles the quality mode (AUTO, LOW, BALANCED, HIGH, ULTRA).

## Example addon: `/vfxsample` (VFX Sample 1.15.2)

| Command | What it does |
|---|---|
| `/vfxsample at` · `follow` · `stop` | The Tidal Signal at a point, following the player, stop. |
| `/vfxsample beacon start \| release \| stop` | Looping beacon: start, release (fades out), stop. |
| `/vfxsample recipe <name>` | Starts a recipe effect (names below). |
| `/vfxsample recipe release` · `stop` | Releases or stops your last recipe. |
| `/vfxsample zombie on \| off` | Zombie beams (recipe 17). |
| `/vfxsample light <demo>` | Light lab demo (names below). |
| `/vfxsample light <demo> release \| stop` | Releases or stops that demo. |
| `/vfxsample light compare <a> <b>` | Two demos side by side, e.g. `light compare reference runes`. |
| `/vfxsample light stress [n]` | The stress demo, or `n` (1..16) instances of it. |
| `/vfxsample light load <n> same \| varied \| mixed [spread \| overlapping]` | Exactly `n` lights (16..192): one PNG, 16–32 PNGs or half with cookies; spread over a grid or all at one point. |
| `/vfxsample light adaptive` | 32 PNGs near and far: adaptive cookie resolution and atlas pressure. |
| `/vfxsample light list` · `stop` | Lists the demos; stops every demo. |
| `/vfxsample coverage arena` | 12 instances in a ring: 192 lights, 84 cookies. |
| `/vfxsample coverage combat` | 2 CRITICAL reticles among 64 decorative lights. |
| `/vfxsample coverage mixed` | Conventional, RGB (COLOR), EMISSIVE and OVERRIDE lights in one scene. |
| `/vfxsample coverage cinematic` | 8 instances with engine volume, beams and lights. |
| `/vfxsample coverage stress <n> grid \| ring \| clustered` | `n` lights (16..192) in instances of 16. |
| `/vfxsample coverage stop` | Stops the coverage scenes. |
| `/vfxsample trail sword` | (1.15.0) Swept weapon trail between two sockets captured from a real armor stand arm (not GeckoLib). |
| `/vfxsample trail projectile` | Fire and smoke trails following an arrow. |
| `/vfxsample trail dash \| spiral \| orbit \| textured` | Simulated dash with a sprite sheet; procedural helices; orbiting trails; scrolling runes and a premultiplied slash. |
| `/vfxsample trail fade` | Emission phases, natural decay and an instant clear at a marker (ink style). |
| `/vfxsample trail discontinuity` | An anchor that teleports: no ribbon joins the positions. |
| `/vfxsample trail integration` | Timeline-driven blade with a light cookie and a beam. |
| `/vfxsample trail stress <4..192> [spread \| clustered]` | `n` trails, 4 per instance (script source). |
| `/vfxsample trail example projectile \| ribbon \| timeline \| weapon` | The compiled examples of `docs/TRAILS-0.16.md`. |
| `/vfxsample trail stop` | Stops the trail scenes and removes the lab's armor stands. |
| `/vfxsample emission neon \| plasma \| fire \| dark` | (1.15.1) Emission Laboratory: three identical copies (0.16.0 path, emission, emission + bloom) — saturated neon, white-hot plasma, textured fire, ink with a luminous rim. |
| `/vfxsample emission sharp \| gradients \| mask \| sweep` | Sharp vs soft; longitudinal and transverse linear-light gradients; animated emission masks; asymmetric weapon sweep. |
| `/vfxsample emission timeline` | Emission parameters on timeline tracks (neon heating into white-hot plasma). |
| `/vfxsample emission beam \| cookie \| combined` | Emissive beams; neon light cookies (×4 legacy / ×4 / ×8); trail, beam and environmental light together. |
| `/vfxsample emission example trail \| beam \| cookie` | The compiled examples of `docs/EMISSION-0.16.1.md`. |
| `/vfxsample emission stress <4..192>` · `list` · `stop` | Emissive trails with bloom (4 per instance); list the demos; stop. |
| (legacy alias, see the Celestial Laboratory section) `/vfxsample celestial vanilla \| hide_sun \| hide_moon \| hide_both` | (1.15.2) Celestial Laboratory: restore the vanilla bodies over everything (priority 100); hide the sun, the moon or both at their own draw. |
| `/vfxsample celestial replace_sun \| replace_moon \| big \| phases` | Subtle vanilla-style replacements; enlarged bodies; a crystal moon with custom phases. |
| `/vfxsample celestial animated \| orbit \| emissive \| dramatic` | Animated sheet with spin; fast inclined custom orbit; Emission core and halo; fixed crimson sun and an opaque void moon. |
| `/vfxsample celestial transition \| eclipse \| backdrop` | Vanilla ↔ replacement crossfade loop; an eclipse over a replaced sun; an opaque background redrawing a replaced sun. |
| `/vfxsample celestial garden` | (1.15.3) Celestial Garden: one cohesive magical sky — ringed giant, rim-lit dark world, pastel moons, neon stars, tinted star layers, rainbow arc, ribbons, aurora, solid lavender moon and rose-gold sun. See `docs/SKY-0.16.2.md`. |
| `/vfxsample celestial orbits [normal \| fast \| faster]` | (1.15.4) Celestial motion at 1×, 20× or 200×: an amber planet on an inclined orbit (path drawn), a ringed giant whose rings follow it, a moonlet orbiting the giant (passing behind it), a constellation following the moon (night only). Test dimension: `/vfxsample sky orbits`. |
| `/vfxsample celestial luminosity` | (1.15.3) The same moon six ways over a dense star field (face south): solid, translucent, dark with rim, core and halo, white-hot, additive. |
| `/vfxsample celestial example sun \| boss` · `list` · `stop` · `reset` | The compiled examples of `docs/CELESTIAL-0.16.1.md`; list; release every demo (fade back to vanilla); end them at once. |
| `/vfxsample event eclipse start \| release \| stop` | Server-wide persistent eclipse (World Events). |
| `/vfxsample sky <state>` | Changes the sky state of the test dimension (5 s transition); since 1.15.2 also `celestial` (replaced sun and moon) and `celestial_void` (no vanilla sky, engine-drawn replacement). |
| `/vfxsample dimension` · `dimension back` | Goes to the test dimension; back to the Overworld. |
| `/vfxsample boss` | Spawns the Eclipse Sentinel (Boss API demo). |
| `/vfxsample boss crater on \| off` | The Sentinel's small crater at the start of Fury. |

Recipe names: `ring`, `cube`, `bubble`, `impact`, `beam`, `ambient`, `sky`, `pillar`, `laser`, `web`, `campfire`,
`light_wave`, `hero`, `fan`, `lightning_trench`, `meteor`, `simple_crater`, `falling_tower`, `black_hole`,
`galaxy_portal`, `giant_moon`.

Light demos: `reference`, `runes`, `technology`, `water`, `stained_glass`, `spotlight`, `seal`, `follow`, `combined`,
`stress`, `modes`, `strengths`, `filters`, `resolutions`, `neon`, `daylight`, `transition`, `surfaces`, `overlapping`,
`attack`, `runes_attenuation`, `runes_modes`, `runes_terrain`, `priority`.

Examples:

```
/vfxsample light runes
/vfxsample light reference
/vfxsample light resolutions
/vfxsample light compare reference runes
/vfxsample light load 128 same spread
/vfxsample coverage arena
/vfxsample coverage combat
/vfxsample coverage mixed
/vfxsample coverage cinematic
/vfxsample coverage stress 192 clustered
/vfxsample coverage stop
/vfxsample event eclipse start
/vfxsample boss
```

## Legacy aliases

Deprecated, kept for compatibility. Each alias is a Brigadier literal that shares the canonical node's command and
child nodes (`example.vfxsample.Cmd`), so there is one implementation, and the arguments parsed before an alias (such as
`load <n> mesmo`) stay in the same context. Aliases show up in tab completion because Brigadier cannot hide a usable
node.

| Legacy (Portuguese) | Canonical (English) |
|---|---|
| `/calamidade terrain undo último` · `ultimo` | `/calamidade terrain undo last` |
| `/vfxsample farol` | `/vfxsample beacon` |
| `/vfxsample receita <nome>` | `/vfxsample recipe <name>` |
| `/vfxsample zumbi` | `/vfxsample zombie` |
| `/vfxsample luz` | `/vfxsample light` |
| `luz <demo> soltar` · `parar` | `light <demo> release` · `stop` |
| `luz comparar` · `estresse` · `carga` · `adaptativa` · `lista` · `parar` | `light compare` · `stress` · `load` · `adaptive` · `list` · `stop` |
| `carga <n> mesmo` · `varios` · `mista` | `load <n> same` · `varied` · `mixed` |
| `... espalhado` · `sobreposto` | `... spread` · `overlapping` |
| `/vfxsample cobertura` | `/vfxsample coverage` |
| `cobertura combate` · `mista` · `cinema` · `estresse` · `parar` | `coverage combat` · `mixed` · `cinematic` · `stress` · `stop` |
| `estresse <n> grade` · `anel` · `aglomerado` | `stress <n> grid` · `ring` · `clustered` |
| `/vfxsample evento` | `/vfxsample event` |
| `/vfxsample ceu <estado>` | `/vfxsample sky <state>` |
| `/vfxsample dimensao [voltar]` | `/vfxsample dimension [back]` |
| `/vfxsample chefe [cratera on\|off]` | `/vfxsample boss [crater on\|off]` |

Recipe aliases: `anel`, `cubo`, `bolha`, `impacto`, `feixe`, `ambiente`, `ceu`, `pilar`, `laser`, `teia`, `fogueira`,
`onda_luz`, `protagonista`, `leque`, `raio_trincheira`, `meteoro`, `cratera_simples`, `torre_caindo`, `buraco_negro`,
`portal_galaxia`, `lua_gigante` (same order as the English names above).

Light demo aliases: `referencia`, `runas`, `tecnologia`, `agua`, `vitral`, `holofote`, `selo`, `seguir`, `combinada`,
`estresse`, `modos`, `forcas`, `filtros`, `resolucoes`, `neon`, `dia`, `transicao`, `superficies`, `sobrepostas`,
`ataque`, `runas_atenuacao`, `runas_modos`, `runas_relevo`, `prioridade`.

Effect IDs, resource paths, sky state names and timeline track names were **not** renamed: they are persistent or
technical identifiers (for example `vfxsample:luz_runas` and `vfxsample:receita_anel`), see
[REBRANDING.md](REBRANDING.md).

## Gradle tasks

English task names are canonical; the Portuguese names stay operational.

| English | Legacy | Notes |
|---|---|---|
| `testGame` | `testeJogo` | Dedicated server, Terrain API; two server runs. Since 0.16.6 also progressive terrain (order, pause, tickets, cancel + undo, halt, overlap queue, protection, cost); with `-PtesteMods=<folder with vfx-sample-1.16.3.jar>` it also runs every Terrain Lab demo. |
| `testClient` | `testeCliente` | Needs a screen (`xvfb-run -a`). |
| `testMeasure` | `testeMedicao` | Cost measure on the client. |
| `testAtlas` | `testeAtlas` | Atlas panel. |
| `testSky` | `testeCeu` | Sky API. |
| `testBackdrop` · `testStars` · `testImages` | `testeBackdrop` · `testeEstrelas` · `testeImagens` | Custom Sky. |
| `testBoss` | `testeChefe` | Boss API. |
| `testOrphans` | `testeOrfaos` | Orphan effects. |
| `testLight` | `testeLuz` | Light lab; run `testGame` first (it builds the world). |
| `testTrails` | — | (0.16.0) Pure trail checks; no game launch; also part of `checkBudget`. |
| `testTrailsGame` | — | (0.16.0) Trail Laboratory in game (`xvfb-run -a`); run `testGame` first. `-Ptrails.cases=…`, `-Ptrails.debug=true`. Since 0.16.1 the `emission` case (Emission Laboratory captures, counters, night-sky probe). |
| `testEmission` | — | (0.16.1) Pure Emission checks; also inside `checkBudget`. |
| `testCelestial` | — | (0.16.1) Celestial overrides in game (`xvfb-run -a`): hide, replace, phases, sunrise/sunset, rain, orbits, emission, transitions, eclipse, backdrop, blindness, missing texture, precedence, world event, reload, Nether, profile and engine-owned sky, relog. Run `testGame` and build the vfx-sample first. |
| `testImpactShaders` | — | (0.16.3) Impact & Distortion shader probes in a hidden OpenGL context (`xvfb-run -a` without a display): fallback copy, compositor intervals, history, depth occlusion, overlapping palettes and distortions. |
| `testDecals` | — | (0.16.7) Decal & Surface FX pure checks: API validation, decal frame, projection weights and their GLSL mirror, life envelope and cooling, admission and HERO. Also in `checkBudget`. |
| `testParticles` | — | (0.16.8) Particle Engine pure checks: API limits, determinism, shapes, ballistic motion, exact emission schedule, budgets, registration and wiring, analytic cost. Also in `checkBudget`. |
| `testSolids` | — | (0.16.9) Advanced Celestial Rendering pure checks: `Celestial.Solid` API and hosts, compatibility, silhouettes, phases from geometry, orbits, LOD and admission per profile, row layout, shader wiring. Also in `checkBudget`. |
| `solidPreviewData` | — | (0.16.9) Prints the scenes and silhouette probes for `node scripts/solid_preview.cjs` (WebGL: compiles both host shaders, GLSL vs Java probes, contact sheet in `build/solid-preview/`). |
| `testModels` | — | (0.17.0) Sky Objects & Blockbench Integration pure checks: geometry and animation parsing, UV, poses, clips, invalid files, placement, budgets, admission, sockets, API, wiring, bundled sample models. Also in `checkBudget`. |
| `testModelsGame` | — | (0.17.0) Client (xvfb-run), Model Laboratory in game: inactive cost, every demo, socket, missing/invalid geometry, reload, celestial compatibility, four profiles under `models stress 48`. Report `run/test-models/calamidade-models.txt`. Requires `testGame` and the vfx-sample built. |
| `testCinematic` | — | (0.17.1) Synthetic Space & Cinematics pure checks: transforms, hierarchy, motion, camera, projection, depth clusters, budget, continuity, celestial refinements, API, wiring. Also in `checkBudget`. |
| `testSpaceGame` | — | (0.17.1) Client (xvfb-run), Synthetic Space Laboratory in game: inactive cost, every demo, camera restoration (stop, natural end, dimension change), `Point.cinematic`, sky handoff, four profiles under `space stress 64 mixed`. Report `run/test-space/calamidade-space.txt`. Requires `testGame` and the vfx-sample built. |
| `testCosmosGame` | — | (0.16.9) Client (xvfb-run), Cosmos Laboratory in game: inactive cost, every demo, sun/moon hosts, the four profiles under `stress 96`. Report `run/test-cosmos/calamidade-cosmos.txt`. Requires `testGame` and the vfx-sample built. |
| `testParticlesGame` | — | (0.16.8) Client (xvfb-run), Particle Laboratory in game: inactive cost, every demo, DRAIN/CLEAR, natural end, explicit clear, caps per profile under stress, vanilla vs native comparison. Report `run/test-particles/calamidade-particles.txt`. Requires `testGame` and the vfx-sample built. |
| `testSurfaceGame` | — | (0.16.7) Client (xvfb-run), Surface FX Laboratory in game: inactive frame, every demo, aftermath and removal, HERO end, chunk unload, caps per profile under stress. Requires `testGame` and the vfx-sample built. |
| `testTerrain` | — | (0.16.6) Advanced Terrain pure checks: fast planner = dense reference (232 cases), large sparse shapes, schedule determinism and wave order, progression math and validation, planner measurements. Also in `checkBudget`. |
| `testBeams` | — | (0.16.5) Advanced Beam & Trail pure tests: API compatibility of the additions, path mathematics and dynamic control points, curvature and adaptive tessellation, strands and branches, admission under shared pressure (HERO first), the GLSL packing mirror, trail strands, cross-sections and caps, CPU cost. Also in `checkBudget`. |
| `testBeamsGame` | — | (0.16.5) One client launch under `xvfb-run -a`: idle beams pass, every Advanced Beam & Trail Laboratory demo with captures, the HERO to its natural end, HERO admission under stress on HIGH/BALANCED/LOW, cancellation, idle lane afterwards. Report in `run/test-beams/`. Requires `testGame` and the vfx-sample built. |
| `testMaterials` | — | (0.16.4) Material & Emission pure tests: oscillator tracks, EnergyMaterial and its GLSL mirror, emission rows, primitives and their geometry, light surface response. Also in `checkBudget`. |
| `materialPreviewData` | — | (0.16.4) Prints the scenes and GLSL probes of `node scripts/material_preview.cjs` (`./gradlew -q materialPreviewData > build/material-preview.json`). |
| `testImpactGame` | — | (0.16.3) Impact Laboratory in game (`xvfb-run -a`): idle cost, compositor intervals, anime cut, shockwave on a wall, occlusion behind a wall, HERO sequence, stress and LOW cap, motion-off. `-Pimpact.cases=anime,hero,…` runs a subset. Run `testGame` and build the vfx-sample first. Report in `run/test-impact/`. |
| `checkSkyReference` | `checkCeuReferencia` | Sky visual reference (Node, Playwright). |
| `checkBackdropComposition` · `checkObjectComposition` | `checkFundoComposicao` · `checkObjetosComposicao` | Pixel probes. |

`checkBudget`, `checkFrustum`, `checkShaders`, `checkApiCompat`, `checkApiDocs`, `checkRecipes`, `checkModVersion`,
`apiDocs`, `syncRecipes` and `dist` already had English names.
