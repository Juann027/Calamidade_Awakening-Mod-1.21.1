# 0004: Remove repeated work from the protection check before slicing it across ticks

Date: 2026-12-15. Status: accepted for phase B (user left the approach to Claude's judgement).

## Options considered

1. **Slice the check over several ticks.** The rules loop and block reads could be split. The explosion event cannot:
   splitting it into several explosions changes what protection mods, loggers and statistics mods see, and one cancel
   would have to refuse the others. Slicing also delays the edit, needs re-checks when the world changes between
   slices, and adds a state machine to `TerrainWorks`.
2. **Move the check to a worker thread.** Not allowed: it calls other mods' listeners and reads the world.
3. **Remove the work that does not depend on the position.** Spawn protection resolved once, kept positions matched
   without a set when nothing was removed. No delay, no new state, same answers.

## Decision

Option 3, plus timing per phase so the next in-game run shows what remains
([phase B guard](../benchmarks/phase-b-guard.md)). Slicing stays on the list for the rules and block-read phase only,
if that phase is still large after this change.

## Revision (2026-12-16, review of PR #9)

The first version trusted six probes at one height to detect a changed rule. The user pointed out that this cannot
prove equivalence with irregular or height-dependent rules, and the adversarial test confirmed it (a circle, a single
free block, a checkerboard and a free layer pass the probes). The shortcut now requires proof that the rule is
vanilla's code, keeps the probes as a second line, and has an off switch. Without the proof the behaviour is exactly
the pre-0.21.x one.

The independent review then showed that "no mixin names the method" missed refmap names, regex and dynamic selectors
and class-level annotations. The proof now refuses on any selector it cannot resolve to a real member of the server
classes, so an unknown name counts as a possible match ([phase B guard](../benchmarks/phase-b-guard.md)).

## Reversal

Revert the commit on `dev/compute-b-guard`; `TerrainGuard` returns to per-position calls and hash matching.
