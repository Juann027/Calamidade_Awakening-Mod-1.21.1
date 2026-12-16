# Publish an addon ability

An effect you register is only reachable from your own code. **Publishing** it turns it into an ability card that
players find in the Star Atlas and in the Focus menu, with art, a description, a cooldown and, optionally, a power
control, a camera and a custom shader. This page continues [Your first effect](first-effect.md).

The example addon [`examples/vfx-sample`](../../examples/vfx-sample/) publishes the **Tidal Signal**: Atlas card, Focus
power control, camera, mesh, surface shader, particles, sound and HUD. The engine and the addon have their own JARs
and namespaces.

## Five-minute test

1. Build the engine and the example (`./gradlew dist`, then `./gradlew -p examples/vfx-sample build`) and install the
   Calamidade JAR from `dist/`, RimuLib 1.3.0 and the example JAR from `examples/vfx-sample/build/libs/`. In
   multiplayer, install the same versions on the server and on every client.
2. Press **N** facing open space. The first page holds the five built-in abilities; **Use item** (right click by
   default) moves to the addon pages. Aim at the Tidal Signal and press **Attack** (left click by default). **O** cancels
   the camera.
3. For the shared menu, get the Focus with `/give @s calamidade_awakening:focus`, hold it and press **H**. Select the
   Tidal Signal: its row has a description, art and a power control, and the addon's panel explains the parameter.
   Close the menu, aim and right click with the Focus to cast the selected ability.
4. `/vfxsample at`, `follow` and `stop` still work with command permission; they drive instances directly. To test
   cooldown, item selection and the cast callback, use the card.

## Common registration

Your mod constructor calls `Effects.register` for each effect. `Addons.publish` makes a definition selectable. The
second call is optional: ambient effects, internal phases of a sequence and effects driven by boss logic can stay
private to your own casting flow.

```java
Addons.resources("myaddon", MyAddon.class);
var id = ResourceLocation.fromNamespaceAndPath("myaddon", "wave");
Effects.register(id, new Effects.Definition(120, 4, 0xff65e8c9,
    Effects.Shape.RINGS, Effects.Material.CRYSTAL, null, null));
var card = new Addons.Card("ability.myaddon.wave", "Wave", "TIDE", 140, null, List.of());
Addons.publish(id, card);
```

`Addons.Card` takes the title translation key, a fallback title, a tier label, the cooldown in ticks, an optional shader
and a list of camera shots. `Addons.resources` ties the namespace to your mod class so the shader loader finds the right
JAR; it is required for a shader packaged in a separate Java module.

Register on both sides during mod construction. Registration closes when items are registered, before RimuLib creates
its key bindings. The Atlas groups cards by namespace, sorts them and pages them five at a time; equal IDs in
different namespaces are independent cards.

## Files the addon provides

| Resource in the addon JAR | Use |
|---|---|
| `assets/calamidade_awakening/textures/gui/sprites/skill/focus/addon/myaddon/wave.png` | Art shared by the Focus and the Atlas. RGBA PNG, 2:1 (the example is 64 × 32 pixels). The path includes your namespace to avoid collisions. |
| `assets/myaddon/lang/en_us.json` (and other languages) | `ability.myaddon.wave` for the title, `skill.calamidade_awakening.focus.addon/myaddon/wave.desc` for the description and `key.calamidade_awakening.focus.addon/myaddon/wave` for the control. |
| `assets/myaddon/shaders/fx/wave.fsh` | Optional pass. Put `myaddon:wave` in the card's shader field. |
| `assets/myaddon/sounds.json` and `sounds/*.ogg` | Optional sounds for the effect definition. |

## Server decision

`Addons.publish(id, card)` uses the target the server computed and starts the effect with the caster recorded. To
require an item, an unlock or any condition of your mod, use the overload with a callback. The engine checks the
publication, the player's state, cooldown, capacity and target; your callback validates your own requirements before
changing the world and returns `true` when it accepts the cast. Cooldowns are counted on the server per player **and
per ability**, using the card's cooldown.

```java
Addons.publish(id, card, new Addons.Range(.5f, 1f, 2f), (player, target, power) -> {
    Vec3 center = target.add(0, power - 1, 0);
    return Effects.start(id, player, center).isPresent();
});
```

`Range` sets finite minimum, initial and maximum values; the server clamps what it receives and non-finite values go
back to the initial one. What the power means is up to the callback (in the example it is height in blocks). To
combine two effects, start the second definition from the same callback and keep the handles if steps can be
cancelled. If both must succeed together and the second fails, call `stop()` on the first handle before returning
`false`.

## Camera, HUD and panel

Each `Addons.Shot` holds an end tick, a camera offset in blocks relative to the target and a field of view in degrees.
The engine holds the first shot until its end tick, then interpolates position and FOV between the next ones. Use
increasing ticks within the duration. An empty list keeps the player's own camera.

Register drawing in **client-only** setup (the example's `SampleClient` class has all three layers working together):

- `AddonLayers.world(id, callback)`: draw triangles and ribbons around the interpolated anchor, in blocks. The engine
  applies opacity, depth and the vertex budget. Do not keep the emitter for another frame.
- `AddonLayers.hud(id, callback)`: draw on the GUI with `GuiGraphics`. The player's hidden-HUD setting is respected.
- `AddonLayers.panel(id, callback)`: extra information in the Focus menu while your ability is selected (lore,
  progress, a hint). The only editable control today is the Focus power slider.

## Custom shader

Fragment shaders get RimuLib's common header: omit `#version` and use `sampleScene(texCoord)` for the input colour.
The example reads terrain depth, rebuilds the position with `scenePosAt` and adds a green wave on visible surfaces only.

| Uniform | Meaning |
|---|---|
| `vec3 CaCenter` | Anchor position relative to the camera, in the same space as `scenePosAt`. |
| `vec4 CaEffect` | Progress (0 to 1), opacity, normalized seed, radius in blocks. |
| `float CaFlashAllowed` | 0 when the player hides flashes, 1 when allowed. A custom shader must check it before any screen flash; the API's impact frames already do. |

LOW, BALANCED and HIGH allow up to 1, 2 and 4 addon passes per frame, shared in priority order between card shaders and
`AddonLayers.post` passes. For your own uniforms, several passes, zoom blur or aberration, see
[advanced hooks](../systems/INTEGRATION.md#part-4--ganchos-avançados-pós-processamento-câmera-e-início-06). Start with
one pass, test it against walls and sky, and compare with the shader off. For a simple ring, try the batched mesh
before a full-screen pass.

## Troubleshooting

- **Damage, knockback or other world consequences**: use `Effects.cue` or `Effects.onImpact`
  ([Integration, Part 3](../systems/INTEGRATION.md#part-3--gameplay-sincronizado-no-servidor-cues)) instead of your
  own scheduled tasks. Cues run on the instance's clock, including instances started by commands or other mods.
- **Card missing from both menus**: check the dependency in your manifest, the exact same ID in `register` and
  `publish`, and registration in the common constructor.
- **Card shows a missing texture**: check the Focus sprite path in the addon JAR, including `addon/<namespace>` and
  letter case.
- **Ability shows but clicking does not cast**: check the cooldown, your callback's requirements and the same
  installation on both sides. The Atlas highlight means the request was sent; the effect starts when the server
  accepts it.
- **Geometry shows but the shader fails**: check the namespace, the `shaders/fx` folder and the GLSL compiler messages
  in the client log. Minecraft core shaders follow a different contract. Test first a pass that only returns the input
  colour.
- **Before a release**: test the base mod alone and with two addons that use the same effect name in different
  namespaces, and update client and server together.

To start a new addon, `python3 scripts/novo_efeito.py <namespace> <name> --card` generates a published effect that
compiles without edits, and the [recipes](../ai/receitas/) hold complete effects.
