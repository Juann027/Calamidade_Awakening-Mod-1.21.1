# Calamidade_Awakening documentation

Documentation is organised **by system** since 0.17.2. Each system chapter starts with an English "At a glance" block
(API, engine code, tests, laboratory), then the agent notes for that system, then the original chapters of every
version that built it, verbatim, as numbered parts. The old version-named files (`LUZ-0.9.md`, `BEAM-0.16.5.md`...)
are short redirect pages. English is canonical; older parts stay in Portuguese until a deliberate migration.

## Start here

| You want to... | Read |
|---|---|
| Install and play | [JOGAR.md](JOGAR.md) |
| Pick the right API for a visual | [ai/DECISION-GUIDE.md](ai/DECISION-GUIDE.md) |
| Write an addon effect | [systems/INTEGRATION.md](systems/INTEGRATION.md), [ai/receitas/](ai/receitas/README.md), [ai/API-REFERENCIA.md](ai/API-REFERENCIA.md) (generated) |
| Depend on Calamidade from another mod | [ai/usar-como-dependencia.md](ai/usar-como-dependencia.md) |
| Find code, owners, build and test tasks | [REPO_MAP.md](REPO_MAP.md) |
| Know the limits and known problems | [LIMITATIONS.md](LIMITATIONS.md) |
| Look up a command | [COMMANDS.md](COMMANDS.md) |
| See what changed | [CHANGELOG.md](CHANGELOG.md) |
| See what comes next | [ROADMAP.md](ROADMAP.md) |
| Understand the RimuLib dependency | [RIMULIB.md](RIMULIB.md) |
| Build, check and publish | [RELEASING.md](RELEASING.md) |

## Systems

| System | Chapter | Consolidates |
|---|---|---|
| Lighting | [systems/LIGHTING.md](systems/LIGHTING.md) | LUZ-0.9, LUZ-0.15 |
| Beams | [systems/BEAMS.md](systems/BEAMS.md) | FEIXES-0.9, BEAM-0.16.5 |
| Trails & Ribbons | [systems/TRAILS.md](systems/TRAILS.md) | TRAILS-0.16 |
| Terrain | [systems/TERRAIN.md](systems/TERRAIN.md) | TERRENO-0.11, TERRAIN-0.16.6 |
| Decals & Surface FX | [systems/DECALS.md](systems/DECALS.md) | DECALS-0.16.7 |
| Particles | [systems/PARTICLES.md](systems/PARTICLES.md) | PARTICLES-0.16.8 |
| Materials & Emission | [systems/MATERIALS_EMISSION.md](systems/MATERIALS_EMISSION.md) | EMISSION-0.16.1, MATERIAL-0.16.4 |
| Impact & Distortion | [systems/IMPACT_DISTORTION.md](systems/IMPACT_DISTORTION.md) | IMPACT-0.16.3 |
| Sky & Atmosphere | [systems/SKY_ATMOSPHERE.md](systems/SKY_ATMOSPHERE.md) | ATMOSFERA-0.8, CEU-0.12, CEU-PERSONALIZADO, SKY-0.16.2 |
| Celestial Rendering | [systems/CELESTIAL.md](systems/CELESTIAL.md) | CELESTIAL-0.16.1, CELESTIAL-0.16.9 |
| Models & Blockbench | [systems/MODELS.md](systems/MODELS.md) | MODELS-0.17.0 |
| Cinematics & Synthetic Space | [systems/CINEMATICS.md](systems/CINEMATICS.md) | CINEMATIC-0.17.1 |
| Bosses | [systems/BOSSES.md](systems/BOSSES.md) | BOSSES-0.13 |
| Timeline, Priority & Frame Budget | [systems/TIMELINE.md](systems/TIMELINE.md) | TIMELINE-0.7, PRIORIDADE-0.9 |
| Integration & Networking | [systems/INTEGRATION.md](systems/INTEGRATION.md) | API-0.3, ADDONS-0.4, GAMEPLAY-0.5, AVANCADO-0.6, INTEGRACAO-0.10 |
| Star Atlas (in-world UI) | [systems/ATLAS.md](systems/ATLAS.md) | ATLAS-0.11.2 |

## Engine-wide chapters

- [ARQUITETURA.md](ARQUITETURA.md) — engine architecture (Portuguese).
- [HABILIDADES.md](HABILIDADES.md) — built-in abilities inside the engine (Portuguese).
- [TESTE-REAL.md](TESTE-REAL.md) — manual tests on a real GPU and in multiplayer.
- [VALIDACAO.md](VALIDACAO.md) — validation record: what was executed, measured and still pending, per version.
- [REBRANDING.md](REBRANDING.md) — where the project identity lives, for a future rename.
- [BRANCHES.md](BRANCHES.md) — remote branch inventory and safe cleanup list (nothing deleted).
- [archive/](archive/ESTUDO-SA-SERIES.md) — historical studies outside the manual.

A single-file manual of all chapters can be generated with `python3 scripts/gerar_manual.py` (written to
`build/docs/MANUAL-GERAL.md`, not tracked).
