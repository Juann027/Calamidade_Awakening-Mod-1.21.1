# Your first effect

This page takes you from nothing to an effect you can see in game, using the example addon in this repository and the
public API in `dev.calamidade_awakening.api.v1`. It assumes Java 21 and a clone of the repository. To use Calamidade
from your own repository instead, start with [Depend on Calamidade](depend-on-calamidade.md).

## 1. Run the example addon

[`examples/vfx-sample`](../../examples/vfx-sample/) is a separate Gradle project that already contains the code and
resources for this exercise. It builds against the engine JAR in `dist/`, so build the engine first:

```sh
./gradlew dist
./gradlew -p examples/vfx-sample build
./gradlew -p examples/vfx-sample runClient
```

On Windows use `gradlew.bat`. `./gradlew dist` downloads RimuLib into `libs/` (checked by SHA-256) and copies the
Calamidade JAR to `dist/`. The first build also downloads NeoForge's development artifacts. The example's JAR lands in
`examples/vfx-sample/build/libs/` if you want to install it in a NeoForge profile next to Calamidade and RimuLib.

In a world with commands enabled:

1. `/vfxsample at`: the signal appears four blocks ahead and stays there. Walk around it.
2. `/vfxsample follow`: ends the previous signal and starts a new one on you. Press F5 and walk to see it follow.
3. `/vfxsample stop` during the six seconds of the effect: emission and geometry stop; particles already emitted
   finish their own life.

![The consumer mod's signal before the impact](../gameplay/vfxsample-signal.png)

## 2. Register an effect

Register the definition in your mod's **common** constructor, with the same ID and parameters on client and server.
The ID travels over the network as namespace and path, so load order between mods never changes it. Use your own
namespace for every effect.

```java
var signal = ResourceLocation.fromNamespaceAndPath("vfxsample", "signal");
Effects.register(signal, new Effects.Definition(120, 2.0, 0xff65e8c9,
    Effects.Shape.RINGS, Effects.Material.CRYSTAL,
    ResourceLocation.withDefaultNamespace("end_rod"), signal));
```

The arguments are: duration in ticks, radius in blocks, colour (ARGB), shape, material, an optional particle (a
registered `SimpleParticleType`) and an optional sound (an entry in the client's `sounds.json`). Pass `null` for the
particle or the sound to leave it out. The example ships `assets/vfxsample/sounds.json` and `sounds/signal.ogg`.

## 3. Start, follow and stop it

| Call | Result |
|---|---|
| `Effects.register(id, definition)` | Registers a common definition. A duplicate ID or Calamidade's reserved namespace throws. |
| `Effects.start(id, serverLevel, position)` | Opens a fixed instance at a position in absolute world coordinates (blocks). |
| `Effects.follow(id, entity, offset)` | Follows the interpolated position of the entity's feet. The offset is in blocks on the world axes, independent of rotation. |
| `Effects.start(id, serverPlayer, position)` | Fixed anchor that records the caster. |
| `handle.stop()` | Ends the instance for every observer. Returns `true` when it ends it and `false` if it had already ended. |

`start` and `follow` also accept an orientation (yaw and pitch) and a `Placement`; see
[Integration, Part 5](../systems/INTEGRATION.md#part-5--integração-com-outros-mods-orientação-fontes-limites-e-gatilhos-0100).

Rules that matter from the first line of code:

- Call `start`, `follow` and `stop` on the **server thread**. From asynchronous callbacks, dispatch with
  `server.execute` first.
- An unknown ID or non-finite coordinates throw `IllegalArgumentException`. Start calls return `Optional.empty()`
  when the server is at capacity (64 live instances in total) or the starting anchor is unavailable.
- Permission, reach, costs and cooldowns are **your mod's** job. Never pass positions or IDs from clients straight to
  the API. For damage or other consequences synchronized with the visual, register a cue
  ([Integration, Part 3](../systems/INTEGRATION.md#part-3--gameplay-sincronizado-no-servidor-cues)).
- Clients receive starts within the definition's range (128 blocks by default, 16 to 1024 with `withRange`) and use
  the event's original time when they enter or come back to the area. Instances are not saved between sessions, and
  the engine does not keep chunks loaded.

## 4. Limits and visual conventions

- Duration: 1 to 12000 ticks (10 minutes). At 20 ticks per second, 120 ticks are six seconds. For ambient effects use a
  long duration and end it with `stop()`. Radius: greater than zero, up to 512 blocks.
- Shapes: `NONE`, `RINGS`, `PRISM`, `ORBIT`, `NEXUS`. Materials: `NONE`, `CRYSTAL`, `VEIL`, `LENS`, `NEBULA`. Combine
  them freely. Registering an external effect does not create an Atlas card; see
  [Publish an addon ability](publish-an-addon.md) for that.
- Surface lighting is visual only: effects do not change block light levels, AI, damage or terrain.

## 5. Mark an impact

To add a short screen accent at the moment of contact, pass an `Impact` as the last argument:

```java
var cue = new Effects.Impact(40, 3, .75f, Effects.ImpactStyle.MONOCHROME);
var definition = new Effects.Definition(120, 2, 0xff65e8c9,
    Effects.Shape.RINGS, Effects.Material.CRYSTAL, null, null, cue);
Effects.register(ResourceLocation.fromNamespaceAndPath("mymod", "explosion"), definition);
```

- **Tick and duration**: the first number is the start tick, the second the duration (1 to 20 ticks). The whole
  window must fit inside the effect's duration.
- **Style**: `MONOCHROME` removes part of the saturation and raises contrast; `TINTED_FLASH` lights the screen with the
  definition's colour. Strength is greater than zero, up to 1.
- **Player preference**: Minecraft's "Hide Lightning Flashes" option turns these accents off, so also use shape,
  motion and sound to communicate the contact.

## 6. Scaffold a new effect

`scripts/novo_efeito.py` creates an effect class that compiles without edits: definition, timeline, cue, a test command
and a client post-processing layer, plus its shader and translations.

```sh
python3 scripts/novo_efeito.py <namespace> <name> [--project DIR] [--package PACKAGE] [--card] [--force]
# example, inside this repository:
python3 scripts/novo_efeito.py vfxsample solar_ray --project examples/vfx-sample --card
```

Test it in game with `/<namespace> effect <name>` (command permission). `--card` also publishes it as an Atlas and
Focus card.

## Next steps

- [Publish an addon ability](publish-an-addon.md): cards, Focus menu, camera and custom shaders.
- [Recipes](../ai/receitas/): complete effects taken from the example addon.
- [API reference by module](../api/README.md).
