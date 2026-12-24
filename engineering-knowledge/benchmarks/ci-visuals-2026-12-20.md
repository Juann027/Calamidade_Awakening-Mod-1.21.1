# CI pictures of the hero effects (2026-12-20) [bench]

Runs: `bench.yml` picture lines (`/command|seconds|ms`) on a GitHub runner, Mesa llvmpipe (software rendering, 4
threads), 1280x720, a jungle world with a river at seed 20261220. Frame times here say nothing about a graphics
card; the pictures show what is drawn and the terrain stats show what the server did. Raw log of the last run:
`raw/pictures-ci-heroes-2026-12-20.txt`; pictures are on the `bench-results/<run>` branches named there.

## What the pictures found, and what changed

| Finding | Cause | Fix |
|---|---|---|
| Neither hero hole showed | The CI script raised `terrainMaxVolume` by writing the config value through reflection, which the edits never read (the small heroes, under 150,000 blocks, did carve) | The script uses `TerrainWorks.benchMaxVolume`, as `/autobenchmark` does [code] |
| The holes would hide under the jungle canopy | Crater and shaft shapes cut only below the ground | Both clear what stands over them (Starfall 36 blocks, huge 28, lance 30) [code] |
| Hotbar and held item over the title card's bars | The interface draws over the card | Under a letterboxed card the hand and the interface (but chat, subtitles, title, tab list, debug) step aside [code] |
| "ORBITAL LANCE" ran off both edges | No fitting | A title wider than 90% of the screen shrinks; the lower third stays above the bar [code] |
| 6 to 13 s frames during Starfall | Only the first heavy effect of a client session; nine runs of Starfall each without one layer, right after, never stalled | None needed for a graphics card as far as CI can tell; worth watching the first effect of a session on the owner's PC [bench] [hypothesis] |
| White patches inside fresh holes | They stayed for 10 s and more with the camera still, and showed the sky colour (purple under Convergence's sky): sections hidden behind rock before the edit never joined vanilla's occlusion graph, which is rebuilt in full only when the camera crosses a section | After section or chunk packets the client asks for a full graph rebuild (at most every 10 ticks, once more when the changes settle); in the next run no crater showed the sky [code] [bench] |

## Terrain stats of the last run [bench]

| Effect | Planned / written | Server: guard, commit | Worst commit tick |
|---|---|---|---|
| Starfall (r56, clears 36 up) | 555,826 / 185,606 | 393 ms, 275 ms over 74 ticks | 24 ms |
| Orbital Lance (r48 shaft, 100 deep) | 1,051,729 / 788,766 | 109 ms, 855 ms over 155 ticks | 78 ms |
| Starfall huge (about r88) | 833,263 / 469,756 | 100 ms, 430 ms over 118 ticks | 16 ms |

- No section was carved whole in these effects: their progressive fronts release each section in many slices (the
  lance's descent in 139 waves), and only a whole 4096-block slice takes the fast path. [code]
- The protection check (guard) runs in one server tick and costs 100 to 390 ms for these sizes; it is the largest
  single-tick cost left for a hero effect. [bench]
- The huge Starfall skipped 64,958 blocks as protected (block entities, unbreakable or tagged); not explained yet.

## After the guard's whole-section fast path (run 50615913348) [bench]

| Effect | Guard before | Guard after | Worst commit tick before | after |
|---|---|---|---|---|
| Starfall | 393 ms (119 in an earlier run) | 111 ms | 24 ms | 22 ms |
| Orbital Lance | 109 to 143 ms | 64 ms | 78 to 98 ms | 22 ms |

The scale suite's S4 block (solid ground, few all-air sections) is unchanged within CI noise (guard 200 to 330 ms):
with explosion events on (the default) every solid block is still read and offered to the event, which is the
event's contract. One run each; CI times move by tens of percent between runs.

## Afternoon runs (50618835423, 50619758522) [bench]

| Seen in the pictures | Cause | Change |
|---|---|---|
| Convergence's third strike left the screen white for over a second, and the second film panel caught it | Bloom held for 4 s at full, a 0.85 flash and two bright lights | Flash 0.5 with a faster fall, bloom 0.35 for about 1 s, the white light on a 12-tick track, the lance light halved; the next run has no white frame [code] [bench] |
| Quake's front hardly showed from 70 blocks up | Its chips and dust stayed under the jungle canopy | A hot ring of light on the front and a raised echo of it, dust columns from each ring, chips thrown up to about 15 blocks; the ring shows in the next run [code] [bench] |
| Pictures drawn in the LOW profile | AUTO falls to LOW within seconds at the 2 to 5 frames a second of software rendering | Picture runs pin the profile to HIGH [code] |

Film panels worked in both runs: in the second, three slanted panels of the strikes at 6 s with no white frame, then the title. [bench]

## Protection check over several ticks (run 50621464444, profile pinned to HIGH) [bench]

| Effect | Before: guard in one tick | After: guard total, ticks, largest slice |
|---|---|---|
| Orbital Lance | 225 to 300 ms | 64 ms over 7 ticks, largest 25 ms |
| Starfall huge | about 100 ms (an earlier run) | 92 ms over 10 ticks, largest 31 ms |
| Starfall | 215 ms (run 50620772623) | not in this run |

The largest slice is the explosion events and the matching, which see all offered positions at once on purpose
(protection mods expect one explosion). The same run had a 173 ms worst commit tick for the Lance (22 to 51 ms in
earlier runs) and 71 ms for Quake (14 ms earlier), with the server at 19 to 25 ms MSPT; a second sample is in
the next section. [bench] [hypothesis]

Domain (Closed Sky) at HIGH: dome lines, dark crimson sky and title read well; the first run (LOW, flat bright
red sky, faint lines) led to a darker sky and wider lines. [bench]

Second sample (run 50622374885, HIGH): Lance guard 56 ms over 6 ticks (largest 25 ms), worst commit tick 69 ms;
Starfall guard 67 ms over 5 ticks (largest 8 ms, was 215 ms in one tick), worst commit tick 18 ms. Lance commit
time is 1.2 s at HIGH against 0.8 s in the LOW runs: the client at HIGH takes more of the 4 shared threads (server
MSPT about 20 ms against 13 ms), so commit times are only comparable within one profile. [bench]

## Showcase (runs 50624274009 and 50625197164, HIGH) [bench]

`/vfxsample showcase` played Convergence, Quake, Domain, Starfall and the Orbital Lance in a row (39 pictures in
95 s); all five terrain edits were accepted and finished. The Lance in the sequence: guard 74 to 84 ms over 7 to 8
ticks (largest slice 11 to 14 ms), commit 569 to 719 ms over 153 to 155 ticks, worst commit tick 17 to 22 ms.

White patches still showed in parts of the later craters (Quake inside the Convergence crater, the Lance's shaft)
with one graph rebuild after the packets, and again after rebuilding every 20 ticks for 10 s. At 3 to 4 frames a
second the client applies light and compiles sections seconds behind the server, so this may be software rendering
alone; it needs a look on a graphics card. [bench] [hypothesis]

Starfall and the Lance (run 50628939756): the impact flash now peaks at 0.9 and fades in about 0.2 s, with half the
bloom for about 2 s; the Lance's impact frame still shows a white core around the strike, with the ground visible
around it. The Lance in this showcase: guard 78 ms over 6 ticks (largest 8.6 ms), worst commit tick 22 ms. [bench]

## 2026-12-21: bolder samples and deeper impact stacks [code] [bench]

Per-effect limits raised in the public API: impact frames 8 to 32, title cards 4 to 8, particle emitters and trails
8 to 16. The client now stacks up to 8 impact grades at once at HIGH (4 at BALANCED, 2 at LOW; was 2/3/4); both
impact shaders loop to 8. [code]

New samples, each photographed on CI at HIGH under llvmpipe (software rendering, 4 shared threads; frame rates and
the look of light are not representative of a graphics card):
- Cataclysm (38 s, five chapters, 24 impact frames, four craters with the main one radius 56). Run 50730993911: all
  terrain tasks accepted and done; main crater guard 78 ms over 5 ticks (largest slice 11 ms); worst commit tick
  19.85 ms. The rain of six lances first washed the screen pink (all six beams live at once, slanted toward the
  camera); each lance now lives about a second around its own hit and falls steeply from above (runs 50731791243 and
  50732753940). [bench]
- Singularity (28 s, four chapters, eleven impact frames, a radius-40 sphere eaten inward over about 8 s). Run
  50732753940 shows the tear, the disc, the collapse and the burst as designed; its ground dust hid the hollow and was
  made thinner and darker. [bench]
- Clash (34 s, three chapters, 32 impact frames: a local frame on every beat at the meeting point, quicker beats
  during the push, then two waves of four full-screen styles two ticks apart, so eight stack on the break). [code]

In both Cataclysm and Singularity the closed sky ended right at the blow, so the aftermath played under a clear noon;
the sky phase now outlasts the blow by 6 to 9 s. [code]

Clash pictures (runs 50734297586, 50735687885, 50736910396): two horizontal beams seen from 70 blocks up merged into
one white cloud while their halo was 14 to 16 blocks wide; at 1.6 blocks with a 5-block halo both colours read and
the meeting point visibly slides during the push. A local impact frame bound to a screen sphere read as a grey ball
over a dark scene, so the beats became full-screen one-tick frames at half strength. Main crater (294k blocks
planned): check 48 to 56 ms over 3 to 4 ticks, commit 155 to 159 ms over 40 ticks, worst commit tick 16 to 19 ms. [bench]
Lesson for hero effects: glow width must be judged from the camera's real distance and angle; halos that look right
on a vertical pillar flood the frame when the beam lies flat under the viewer. [hypothesis]

Whole showcase, eight effects in a row (runs 50738170095, 50740038205, 50741871824, about 200 s): 13 terrain edits
accepted and done, none refused. Singularity and Clash first played out of sight: placed by the surface height at
the target column, they sat on the floor of the Orbital Lance's shaft (radius 48, 100 deep). A 5 by 5 sample 32
blocks across was still all inside the shaft. The samples now keep the target's surface unless it is more than 12
blocks below the median of 16 points on rings 64 and 96 blocks out; with that, all eight effects show in sequence.
Game tests at 07373d9 (after the eight-layer change): 98/98 in all three modes. [bench] [code]
