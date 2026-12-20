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
| White patches inside fresh holes | Sections the client has not rebuilt yet show the sky; software rendering rebuilds slowly | None [hypothesis] |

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
