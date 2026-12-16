# Phase B: terrain protection check (TerrainGuard)

Status: change made on `dev/compute-b-guard`; measured with stand-ins outside the game only. The in-game effect is
not measured yet. Origin tags as in the [index](../INDEX.md).

## The problem

`TerrainGuard.check` runs once on the server thread when a plan is ready, and again at the marker when the plan was
checked more than 100 ticks earlier [code, `TerrainWorks.STALE_GUARD_TICKS`]. For an r24 sphere with a shell of 2
(73,508 positions) it took 19 to 22 ms in one tick [doc, `docs/systems/TERRAIN.md`].

## What the per-position loop repeated [code]

1. **Spawn protection asked once per position.** For a player source that is vanilla's
   `MinecraftServer.isUnderSpawnProtection`, whose dedicated-server version looks up the operator list for the player
   on every call; for other sources it is Calamidade's own copy of the same square, which re-read the server options
   and the spawn position on every call. None of these inputs can change while the loop runs.
2. **Matching the positions the explosion listeners kept** built a hash set of all kept positions and looked every
   offered position up in it, even when no listener removed anything (the usual case without protection mods).

Neither depends on the position. Both scale with the 73,508 positions.

## The change

- `TerrainGuard.spawnRule` asks the source once, at the world spawn itself, and applies vanilla's square per position
  with `GuardRules.Spawn`. It then compares that answer with the per-position answer at six positions of the plan
  (four corners, centre, the point nearest the spawn). If any differs, another mod has changed the rule, and the check
  asks for every position as before.
- **Revised after the review of PR #9** (user, 2026-12-16): six probes at one height cannot prove that a rule changed by
  another mod is still the square. The square is now used only when the rule is **proven** to be vanilla's code:
  `isUnderSpawnProtection` is declared by a vanilla server class (no subclass override), no mixin applied to the server
  classes names it, overwrites it or selects methods by wildcard or regex (read through Mixin's `ClassInfo`; anything
  unreadable counts as not proven), and `terrainSpawnShortcut` is on. Probes then run at three heights over the
  corners, the centre, the spawn side and both sides of every square edge, as a second line only. Non-player sources
  use Calamidade's own copy of the rule, so they are proven by construction. `/calamidade terrain stats` prints whether
  the shortcut is on and why not.
- **Second revision after the independent review** (2026-12-16): a mixin can name the method without writing its
  plain name: through the refmap (obfuscated or intermediary names), a `name=`/`desc=` regex selector, an `@Desc`
  or other dynamic selector, or a class-level annotation. The proof now also refuses when a mixin on the server
  classes has a method or target selector that is not a real member name of those classes (it may be a remapped
  name), any `@`-dynamic selector, a regex selector part, an `@Overwrite` whose name the class lacks, or class-level
  annotations that mention the method. Reading the refmap itself was skipped: Mixin's config type is not public,
  and refusing unresolved names is stricter anyway. The integrated server is matched by its simple name, because the
  string with the client package made `ArchitectureCheck` fail in CI.
- `GuardRules.keptByListeners` skips the hash set when the listeners returned the same positions in the same order,
  and otherwise matches exactly as before.
- `TerrainGuard.Result` carries the time of each phase. `/calamidade terrain stats` and the commit log now print
  `guard X ms (rules · listeners · matching)`, which is the in-game measurement that was missing.

Behaviour is the same: `GuardRulesCheck` (run by `checkBudget`) compares both pieces against the old logic on random
inputs, including reordered, shortened, replaced and grown lists. Removing the order check makes it fail.

### Adversarial spawn rules [code, test]

`GuardRulesCheck` runs eleven rules over a 61 x 101 x 61 box. Without the proof the check never takes the shortcut,
so every answer equals the rule. With the proof, the probes catch a square that depends on the height (below y 64,
above y 0), a square shifted by one block, a square one block wider, everything protected and nothing protected.
They **miss** a circle of the same radius, a square with one free block, a checkerboard inside the square and a free
layer between the probe heights; for those the shortcut would give wrong answers. This is the evidence that probes
are not a proof, and why the shortcut now requires one. A coremod that rewrites the method without Mixin remains
invisible to the proof; the option `terrainSpawnShortcut = false` covers that case.

## Numbers (cloud box, 4 shared vCPUs, OpenJDK 21) [bench, stand-ins]

The vanilla calls are stand-ins written from the documented shape of `DedicatedServer.isUnderSpawnProtection`
(operator lookup keyed by the UUID as a string, a new spawn position per call). They show the size of the repeated
work, not the game's exact cost.

Warmed up (`./gradlew computeBaseline`, section 5, three runs, p50 ms):

| piece | before | after |
|---|---:|---:|
| rules loop, spawn per position | 2.77 to 3.93 | 0.13 to 0.22 |
| matching, listeners removed nothing | 2.19 to 3.60 | 0.13 |
| matching, listeners removed one | 2.40 to 2.77 | 2.42 to 3.37 (same path) |

First call in a fresh JVM, classes already linked (`./gradlew computeGuardCold`, 9 JVMs per variant, ms):

| piece | before p50 / max | after p50 / max |
|---|---:|---:|
| rules loop | 15.1 / 20.7 | 5.2 / 7.5 |
| matching | 9.2 / 15.6 | 7.3 / 8.7 |

The guard runs once per edit, so in the game its loop is mostly interpreted or lightly compiled. The first-call
numbers are closer to that than the warmed ones [hypothesis]. On that reading the two pieces were about 24 ms of
stand-in work on this box before and about 12 ms after.

## What is still unknown

- The share of the real 19 to 22 ms that these two pieces were. The rest is border checks, block reads, building the
  offered list and the explosion events with their listeners. The new phase timing answers this in one in-game run
  (T1 of the [in-game matrix](in-game-matrix.md)).
- Whether a protection mod with heavy listeners dominates. That part cannot be moved off the server thread, and the
  explosion event cannot be split across ticks without changing what those mods see
  ([decision 0004](../decisions/0004-guard-resolve-once-not-slice.md)).
