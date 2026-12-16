# Calamidade Awakening

A modular visual effects and cinematic engine for Minecraft 1.21.1 (NeoForge 21.1.x, Java 21). Other mods use its
public API to build effects, sky scenes, terrain destruction, bosses and cinematic cameras without writing their own
rendering code.

| | |
|---|---|
| Latest release | **v0.14.0** ([release page](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/releases/tag/v0.14.0)) |
| This branch | engine **0.21.1**, experimental, no release yet (build it with `./gradlew dist`) |
| Requires | Minecraft 1.21.1, NeoForge 21.1.x, Java 21, [RimuLib 1.3.0](https://www.curseforge.com/minecraft/mc-mods/rimulib/files/9676532) |
| Public API | `dev.calamidade_awakening.api.v1` ([by module](docs/api/README.md)) |
| License | [MIT](LICENSE) |

Most systems listed below were added after v0.14.0 and exist only on the experimental 0.21.x line. Physical-GPU
benchmarks and manual approval are still pending for most of them; see [Limitations](docs/LIMITATIONS.md).

## What it does

The engine ships five cosmetic abilities and a Star Atlas menu; everything else is an API for addons.

| System | What addons get | Guide |
|---|---|---|
| Effects and timelines | Effects with phases, keyframed tracks, server cues for damage on the visual's tick, and a frame budget with protagonist priority. | [Timeline](docs/systems/TIMELINE.md) |
| Light and beams | Visual light on blocks and entities, and beams of light between points. | [Lighting](docs/systems/LIGHTING.md), [Beams](docs/systems/BEAMS.md) |
| Trails, particles and decals | Native ribbons, particle emitters and temporary marks on surfaces. | [Trails](docs/systems/TRAILS.md), [Particles](docs/systems/PARTICLES.md), [Decals](docs/systems/DECALS.md) |
| Materials and impact | Emissive energy materials, impact frames and depth-aware distortion. | [Materials](docs/systems/MATERIALS_EMISSION.md), [Impact](docs/systems/IMPACT_DISTORTION.md) |
| Sky and atmosphere | Fog and sky tint per effect, sky objects (black holes, portals, eclipses), backdrops, stars, nebulae, custom sun and moon, per-dimension skies and global events. | [Sky & Atmosphere](docs/systems/SKY_ATMOSPHERE.md), [Celestial](docs/systems/CELESTIAL.md) |
| Models and cinematics | Blockbench models in the sky and in synthetic cinematic scenes with their own camera. | [Models](docs/systems/MODELS.md), [Cinematics](docs/systems/CINEMATICS.md) |
| Terrain | Craters, trenches and falling structures written as real blocks, respecting claims, spawn protection and the world border, with undo. | [Terrain](docs/systems/TERRAIN.md) |
| Bosses | Boss controllers with phases, boss bars and effects bound to the creature's bones. | [Bosses](docs/systems/BOSSES.md) |
| Addon abilities | Cards in the Star Atlas and the Focus menu, with camera, HUD and custom shaders. | [Publish an addon](docs/getting-started/publish-an-addon.md) |

## Get started

- **Play**: [Install and play](docs/getting-started/installation.md): the JARs to install, keys, the Star Atlas and
  accessibility options.
- **Make an effect**: [Your first effect](docs/getting-started/first-effect.md): run the example addon and register,
  start and stop an effect.
- **Use Calamidade from your mod**: [Depend on Calamidade](docs/getting-started/depend-on-calamidade.md): a Gradle
  template that downloads the release JAR, checks its SHA-256 and needs no Maven server.
- **Publish an ability**: [Publish an addon ability](docs/getting-started/publish-an-addon.md).

A minimal effect, registered in your mod constructor and started from the server:

```java
var id = ResourceLocation.fromNamespaceAndPath("mymod", "signal");
Effects.register(id, new Effects.Definition(120, 2.0, 0xff65e8c9,
    Effects.Shape.RINGS, Effects.Material.CRYSTAL, null, null));
// later, on the server thread:
Effects.start(id, serverLevel, position);
```

## Documentation

The [documentation index](docs/README.md) lists every guide in reading order: getting started, system guides,
recipes, the API reference by module, reference pages and contributing. The full generated API reference is
[docs/ai/API-REFERENCIA.md](docs/ai/API-REFERENCIA.md). What changed in each version is in the
[changelog](docs/CHANGELOG.md).

Some older chapters are still in Portuguese and are being moved to English; the index marks them.

## Compatibility and performance

- Server and clients must run the **same Calamidade version**; different versions refuse each other's effects
  ([network channels](docs/systems/INTEGRATION.md#network-channels)).
- Visual quality is adaptive: AUTO picks LOW, BALANCED, HIGH or ULTRA from the frame time, and F8 forces a profile.
- Players can lower screen effects and turn off screen shake, motion effects and custom skies in the mod's config.
- GeckoLib is not a dependency. Known problems and untested setups (shader packs, alternative renderers) are listed in
  [Limitations](docs/LIMITATIONS.md).

## Building and contributing

With JDK 21: `./gradlew build` compiles and runs the checks (API reference, recipes, API compatibility, documentation
links, shaders), `./gradlew dist` puts the JAR in `dist/`, and `./gradlew runClient` opens a development client. The
build downloads RimuLib into `libs/` and checks its SHA-256; JARs are never committed.

- [Repository map](docs/REPO_MAP.md): where the code is and every build and test task.
- [Commands](docs/COMMANDS.md) and [Releasing](docs/RELEASING.md).
- AI agents start at [AGENTS.md](AGENTS.md); `python3 scripts/novo_efeito.py <namespace> <name>` scaffolds an effect
  that compiles without edits.
