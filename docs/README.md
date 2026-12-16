# Calamidade Awakening documentation

Read the sections in order: each one assumes the ones before it. English is the project's language. Pages marked
**(PT)** are older chapters still in Portuguese; every system chapter already opens with an English overview.

## 1. Getting started

| Page | For |
|---|---|
| [Install and play](getting-started/installation.md) | Players and server owners: JARs, keys, Star Atlas, quality and accessibility. |
| [Your first effect](getting-started/first-effect.md) | Mod developers: run the example addon, register, start and stop an effect. |
| [Depend on Calamidade](getting-started/depend-on-calamidade.md) | Using Calamidade from your own repository, without Maven. |
| [Publish an addon ability](getting-started/publish-an-addon.md) | Atlas and Focus cards, camera, HUD and custom shaders. |

## 2. Choosing an API

- [Decision guide](ai/DECISION-GUIDE.md): which API fits the visual you want.
- [Timeline, priority and frame budget](systems/TIMELINE.md) **(PT)**: how every effect is scripted and budgeted.
- [Integration and networking](systems/INTEGRATION.md): network channels, server cues, advanced client hooks and
  integration with other mods (parts in PT).

<a id="systems"></a>

## 3. System guides

Each chapter opens with an English "At a glance" block (API, engine code, tests, laboratory) and agent notes, then the
original chapters of every version that built the system, as numbered parts.

| System | Chapter | Language |
|---|---|---|
| Lighting | [systems/LIGHTING.md](systems/LIGHTING.md) | English and PT parts |
| Beams | [systems/BEAMS.md](systems/BEAMS.md) | English and PT parts |
| Trails & Ribbons | [systems/TRAILS.md](systems/TRAILS.md) | English |
| Particles | [systems/PARTICLES.md](systems/PARTICLES.md) | English |
| Decals & Surface FX | [systems/DECALS.md](systems/DECALS.md) | English |
| Materials & Emission | [systems/MATERIALS_EMISSION.md](systems/MATERIALS_EMISSION.md) | English |
| Impact & Distortion | [systems/IMPACT_DISTORTION.md](systems/IMPACT_DISTORTION.md) | English |
| Sky & Atmosphere | [systems/SKY_ATMOSPHERE.md](systems/SKY_ATMOSPHERE.md) | English and PT parts |
| Celestial Rendering | [systems/CELESTIAL.md](systems/CELESTIAL.md) | English |
| Models & Blockbench | [systems/MODELS.md](systems/MODELS.md) | English |
| Cinematics & Synthetic Space | [systems/CINEMATICS.md](systems/CINEMATICS.md) | English |
| Terrain | [systems/TERRAIN.md](systems/TERRAIN.md) | English and PT parts |
| Bosses | [systems/BOSSES.md](systems/BOSSES.md) | PT, English overview |
| Star Atlas (in-world UI) | [systems/ATLAS.md](systems/ATLAS.md) | PT, English overview |

## 4. Recipes

[Effect recipes](ai/receitas/README.md): 30 complete effects taken from the example addon, each testable with
`/vfxsample recipe <name>`. The code in each page is checked against the example by the build. Recipes 1 to 28 are
**(PT)** prose around the shared code; 29 and 30 are in English.

## 5. API reference

- [API reference by module](api/README.md): the public types grouped by what they are for.
- [Full API reference](ai/API-REFERENCIA.md): every public member with its Javadoc, generated from the compiled JAR
  (`./gradlew apiDocs`; the build fails if it is out of date).
- [GLSL guide](ai/glsl.md) **(PT)**: how RimuLib assembles shaders and the `calamidade_fx.glsl` library.

## 6. Reference

| Page | Contents |
|---|---|
| [COMMANDS.md](COMMANDS.md) | In-game commands and Gradle tasks. |
| [LIMITATIONS.md](LIMITATIONS.md) | Known problems, limits and untested setups. |
| [CHANGELOG.md](CHANGELOG.md) | What changed in each version (older entries in PT). |
| [ROADMAP.md](ROADMAP.md) | What comes next. |
| [RIMULIB.md](RIMULIB.md) | The RimuLib dependency. |
| [ARQUITETURA.md](ARQUITETURA.md) **(PT)** | Engine architecture. |
| [HABILIDADES.md](HABILIDADES.md) **(PT)** | The built-in abilities inside the engine. |

## 7. Contributing

| Page | Contents |
|---|---|
| [AGENTS.md](../AGENTS.md) | Rules and workflow for contributors and AI agents. |
| [REPO_MAP.md](REPO_MAP.md) | Where the code is; build and test tasks. |
| [RELEASING.md](RELEASING.md) | Build, check and publish a release. |
| [VALIDACAO.md](VALIDACAO.md) | Validation record: what was executed, measured and still pending, per version (parts in PT). |
| [TESTE-REAL.md](TESTE-REAL.md) | Manual tests on a real GPU and in multiplayer (parts in PT). |
| [BRANCHES.md](BRANCHES.md) | Remote branch inventory. |
| [REBRANDING.md](REBRANDING.md) | Where the project identity lives, for a future rename. |

## 8. Archive

- [archive/pt/](archive/pt/JOGAR.md): Portuguese originals of pages that now have an English version, kept unchanged
  for history.
- [archive/ESTUDO-SA-SERIES.md](archive/ESTUDO-SA-SERIES.md): historical study outside the manual.
- The version-named files in `docs/` (`LUZ-0.9.md`, `BEAM-0.16.5.md`...) are short redirect pages to the system
  chapters, kept so old links keep working.

A single-file manual of all chapters can be generated with `python3 scripts/gerar_manual.py` (written to
`build/docs/MANUAL-GERAL.md`, not tracked).
