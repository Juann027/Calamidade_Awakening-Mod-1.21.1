# Install and play

Calamidade Awakening is a modular visual-effects and cinematic engine for Minecraft Java 1.21.1, NeoForge 21.1.x and
Java 21. Its five built-in abilities are cosmetic: consequences in the world (damage, knockback, craters) come from
addons that use the server cues and the [Terrain API](../systems/TERRAIN.md).

## What to install

Put two JARs in the `mods` folder, on the server and on every client:

1. **Calamidade Awakening**: `calamidade_awakening-<version>.jar` from the
   [GitHub releases](https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/releases). The latest published
   release is **v0.14.0**. Newer versions (0.15 and later) are development builds: build them from source with
   `./gradlew dist` (the JAR lands in `dist/`).
2. **RimuLib 1.3.0** for NeoForge: `rimulib-1.3.0-neoforge.jar` from
   [CurseForge](https://www.curseforge.com/minecraft/mc-mods/rimulib/files/9676532). It is not in this repository or in
   the GitHub releases, which only carry the Calamidade JARs and the example mod.

Server and clients must run the **same Calamidade version**: different versions fail the network negotiation and do
not exchange effects or terrain changes ([network channels](../systems/INTEGRATION.md#network-channels)). To update,
replace the previous JAR; the namespace, the item and the key bindings stay compatible.

To get the Focus item, use `/give @s calamidade_awakening:focus`. The interface is in English by default and has a
Brazilian Portuguese translation through Minecraft's language option.

## Default keys

All keys can be rebound in **Controls**.

| Default key | Action |
|---|---|
| N | Open or close the Star Atlas |
| B | Bring the open Atlas in front of your aim |
| Left Alt (hold) | Point at the Atlas with the cursor |
| K | Prismatic Pulse |
| U | Crystal Bloom |
| I | Horizon Stained Glass |
| V | Aurora Convergence |
| Y | Horizon Core |
| O | Cancel the cinematic camera |
| F7 | Diagnostics panel |
| F8 | Visual quality: AUTO, LOW, BALANCED, HIGH, ULTRA |

If Aurora Convergence is still on L after an update, rebind it to V in Controls (L opens Minecraft's Advancements).

## Star Atlas

Open the **Star Atlas** from the pause menu or press **N** in game: an astrolabe of plates appears in the world in
front of you, and you keep walking and looking around. Aim at a card and press **Attack** to cast the ability through
the server; **Use item** or the mouse wheel moves to the next page when addons are installed. Clicking a plate never
attacks or breaks what is behind it. The Quality, Accessibility, Terrain and Diagnostics tabs are on the upper arc. The
Atlas closes after a choice, on a dimension change, on death or beyond 24 blocks. Full chapter:
[Star Atlas](../systems/ATLAS.md).

**Visual quality.** The default is **AUTO**, which picks LOW, BALANCED, HIGH or ULTRA from the frame time and never
switches during a protagonist effect. F8 forces a profile; F7 shows the profile and the reason for the last switch.

**Sky and global events.** Addons can paint the sky (black holes, portals, eclipses, giant moons, auroras, distant
lightning) and start events that the whole server sees. `/calamidade world list` lists the active events. A modded
dimension can have its own sky; Minecraft then asks once about "experimental settings" when the world opens, because
the dimension comes from a data pack. See [Sky and atmosphere](../systems/SKY_ATMOSPHERE.md).

## Built-in abilities

**Horizon Core** lasts ten seconds. Four curved blades gather above the target, narrow into a rift and release a
violet and white wave across nearby visible surfaces. The camera holds the framing during the impact; press **O** to
return to your own view.

**Prismatic Pulse** releases its first pulse about four ticks after the cast. With 38 ticks of presentation and a
48-tick cooldown, it is the quick alternative to Horizon Core.

Cooldowns are per ability: casting Horizon Core does not block Prismatic Pulse.

## Accessibility

In **Mods → Calamidade_Awakening → Config** (or in `config/calamidade_awakening-client.toml`):

- **Screen effect intensity** (0 to 1): reduces bloom, flashes, contrast, desaturation and other screen effects from
  this mod and from all addons. 0 turns them off.
- **Screen shake**: turns screen shake on or off.
- **Motion effects**: turns off zoom blur and afterimage trails, for players who get motion sickness.

Minecraft's "Hide Lightning Flashes" option also turns off the flashes of impact frames.

## Focus

While holding the Awakening Focus, the **H** key opens RimuLib's ability menu. Pick an ability, close the menu and use
the Focus with right click. Addon abilities show in the same menu, with art, a description and, when the addon
defines one, a power control.

## Testing tools

- **F7** shows the GPU in use, FPS, frame time (median and 95th percentile), active events and the frame cost.
- `/calamidade_client record 30` records 30 seconds into `calamidade_bench/` in the game folder.
- With command permission, `/calamidade bench 6` spawns six Horizon Cores in front of you and `/calamidade bench stop`
  ends them.
- `/calamidade terrain undo` reverts the latest terrain change made through the Terrain API.

The full procedure for real GPUs and multiplayer is in [TESTE-REAL.md](../TESTE-REAL.md) (Portuguese).

## Building from source

The build downloads RimuLib from CurseForge into `libs/` and checks its SHA-256 (task `rimulib`, see
[libs/README.md](../../libs/README.md)); the JAR is never committed. With JDK 21:

- `./gradlew build` compiles and runs the tests;
- `./gradlew dist` copies the JAR to `dist/`;
- `./gradlew runClient` opens the development client and `./gradlew runServer` the dedicated server.

On Windows, use `gradlew.bat`.
