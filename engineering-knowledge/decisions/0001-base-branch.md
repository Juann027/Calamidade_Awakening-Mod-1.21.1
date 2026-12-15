# 0001: Base the compute work on dev/camera-0.21.x

Date: 2026-12-15. Status: accepted for phase A.

## Context

The user asked to confirm the newest experimental line without assuming the highest version holds every change.

## Evidence [code, git history]

- Ancestry: `dev/native-0.19.x` ⊂ `dev/stability-0.19.4` ⊂ `dev/render-0.20.x` ⊂ `dev/camera-0.21.x`
  (5757da4, 2026-12-14). `build.gradle` says 0.21.1; AGENTS.md and the roadmap name 0.21.1 as the current line.
- `dev/rc-0.18.0` is a sibling with 15 commits not in camera. Each was checked: the queued camera fix (a837414)
  exists in camera as 0e57e60, and the others arrived as cherry-picks with different hashes. None is missing.
- `/vfxbench`, the client frame benchmark this work extends, exists only from `dev/render-0.20.x` onward.
- `main` is v0.14.0 plus documentation; the last published release is v0.14.0.

## Decision

Branch `dev/compute-0.21.x` from `dev/camera-0.21.x` at 5757da4. Draft pull requests target `dev/camera-0.21.x`.
Never `main`. Rebase or merge camera into compute only when camera moves and the maintainer wants it.

## Reversal

Delete `dev/compute-0.21.x`; nothing else changed.
