# Plan to reach Shooting Star scale and beyond (2026-12-18)

The goal, in the owner's words, is in [target-scale.md](target-scale.md): Shooting Star scale or more, using GPU,
RAM and several cores, not only speed at small scale. The gaps come from the
[Shooting Star study](../research/shooting-star-study.md). Every step is measured with `/autobenchmark ... scale`
(S1 to S4) before and after, on the owner's PC; nothing is called faster without that run.

## Front 1: terrain at scale

| Step | What | Measured by | Branch |
|---|---|---|---|
| 1 | Whole lit chunks to clients instead of section packets (`terrainChunkPackets`) | `#cw` light and packet columns, fps 1% low, `scale` against `scale chunks` | `dev/compute-c-chunksend` |
| 2 | Light once per chunk instead of `checkBlock` per block; heightmaps per column | server marker tick, light work | next |
| 3 | Sections built on workers into copies and swapped in on the server thread | marker tick, commit ticks; the first real use of cores for writing | next |
| 4 | One time budget per tick shared by every edit, instead of a block count | worst tick with S2 (four at once) | next |
| 5 | Edits that wait for unloaded chunks and finish as they load | an edit past view distance (new step) | next |
| 6 | A floor-per-column shape for craters and columns, with limits raised for it | a Railgun-class column r200 (new step) | next |
| 7 | Undo and guards that scale: per section or optional for huge edits | memory and commit time at S4 | next |

Before step 2, check in CI with `javap` whether RimuLib 1.3.0's public `CarveApi` already covers steps 2 to 5 for
floor-shaped craters; calling it is allowed, copying RimuLib code is not.

## Front 2: how the effects look

Study: [Shooting Star visuals](../research/shooting-star-visuals.md).

The owner finds the VFX Sample effects weak next to Shooting Star's. Nothing here is measured yet.

1. Side by side: the same moment (impact, shock wave, aftermath) of a Shooting Star effect and of our closest sample,
   from the owner's screenshots or videos, listing each visual layer one has and the other lacks.
2. The SA addon builds its look from sky and glow shaders, film panels, screen effects and cutscenes
   ([study](../research/shooting-star-study.md)); Calamidade has its own shaders (bloom, celestial, cinematic window),
   so the gap is likely in how the samples combine and time them, not in missing engine parts. [hypothesis]
3. Rebuild one sample to the Shooting Star bar as the reference, and add its cost to the scale suite (FX at scale).
