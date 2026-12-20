# Calamidade Compute Engine: engineering knowledge

Working notes for the Calamidade Compute Engine (CCE), developed inside Calamidade Awakening on
`dev/compute-0.21.x`. Plain Markdown with relative links, so the folder opens as an Obsidian vault.
Start with [SESSION-HANDOFF](SESSION-HANDOFF.md).

## Origin tags

Every finding says where it came from:

- **[code]**: read in source code (this repository unless named).
- **[doc]**: read in documentation, this repository's or a public page; the page is named in the file.
- **[bench]**: measured; the numbers and the machine are in [benchmarks](benchmarks/phase-a-baselines.md).
- **[hypothesis]**: inference that no code, document or measurement has confirmed yet.

The two research files use their own equivalent marks: `(src: …)` and `(hypothesis)` in
[optimization projects](research/optimization-projects.md), "(not verified — from general knowledge)" in
[vanilla threading](minecraft-internals/vanilla-threading.md).

## Map

| Folder | Contents |
|---|---|
| [research](research/optimization-projects.md) | Threading and optimization projects: licence, NeoForge 1.21.1 support, design, lessons |
| [minecraft-internals](minecraft-internals/vanilla-threading.md) | Vanilla 1.21.1 thread map; [execution audit](minecraft-internals/execution-audit.md) with the 10-point checklist |
| [cpu-parallelism](cpu-parallelism/calamidade-today.md) | Threads Calamidade uses today; [techniques](cpu-parallelism/techniques.md) and where they fit |
| [gpu-compute](gpu-compute/feasibility.md) | What GPU compute the game allows and where it could pay |
| [heterogeneous-computing](heterogeneous-computing/README.md) | CPU + GPU together (deferred) |
| [benchmarks](benchmarks/phase-a-baselines.md) | Phase A numbers; [phase B guard](benchmarks/phase-b-guard.md); [phase B pool](benchmarks/phase-b-pool.md); [in-game matrix](benchmarks/in-game-matrix.md) (run on the desktop); [desktop run 1](benchmarks/desktop-run-2026-12-17.md); [desktop run 2](benchmarks/desktop-run-2-2026-12-17.md); [desktop run 3](benchmarks/desktop-run-3-2026-12-18.md); [CI scale run, sections vs chunks](benchmarks/ci-scale-2026-12-20.md); [run catalog](benchmarks/runs.md) |
- [CI pictures of the hero effects (2026-12-20)](benchmarks/ci-visuals-2026-12-20.md): what the pictures found and fixed, terrain stats of Starfall and the lance [bench]
| [compatibility](compatibility/optimization-mods.md) | Expected interactions with optimization mods; licences |
| [experiments](experiments/README.md) | Log of experiments |
| [failures](failures/README.md) | Negative results and blocked attempts |
| [decisions](decisions/0001-base-branch.md) | [0001 base branch](decisions/0001-base-branch.md), [0002 no GPU for server logic](decisions/0002-no-gpu-for-server-logic.md), [0003 measure before scheduler](decisions/0003-measure-before-scheduler.md), [0004 guard: remove repeated work first](decisions/0004-guard-resolve-once-not-slice.md), [0005 ComputeExecutor](decisions/0005-compute-executor.md) |
| project-applications | [Target scale: Shooting Star class](project-applications/target-scale.md) (read first); [Shooting Star study: how they carve, what we lack](research/shooting-star-study.md); [Plan to reach that scale](project-applications/scale-plan.md); [Shooting Star visuals: how they do each effect](research/shooting-star-visuals.md); [Calamidade](project-applications/Calamidade.md) (ranked candidates), [LearnerLib](project-applications/LearnerLib.md), [RespectCraft](project-applications/RespectCraft.md) |

## Tools added in phase A

- `./gradlew computeBaseline`: pure-Java measurements (no game launch).
- `./gradlew computeGpuProbe`: OpenGL 4.3 compute probe in a hidden window.
- `./gradlew computeGuardCold` (phase B): first-call cost of the protection check's per-position work.
- `scripts/compute/run-baselines.sh` / `.ps1`: three runs of each.
- `scripts/compute/make_bench_datapack.py`: vanilla load scenarios for the in-game matrix.
