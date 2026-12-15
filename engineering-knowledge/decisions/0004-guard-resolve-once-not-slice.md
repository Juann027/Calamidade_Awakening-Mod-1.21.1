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

## Reversal

Revert the commit on `dev/compute-b-guard`; `TerrainGuard` returns to per-position calls and hash matching.
