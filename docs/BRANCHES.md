# Development branches and remote inventory

The 0.19.4 stability checkpoint is on `dev/stability-0.19.4`. Native camera and impact experiments
continue from that checkpoint on `dev/render-0.20.x`.

Keep both development branches. They share the 0.18.0 preparation commit c6f1fbe. The independent
candidate `dev/rc-0.18.0` received the queued camera correction and test fixes without the native migration.
The experimental `dev/native-0.19.x` contains the network migration and adapters. Use version-matched
engine and sample artifacts from the same branch. See [validation](VALIDACAO.md) for their test records.

## Historical inventory at 0.17.2

Recorded on 2026-12-04 against `origin` after `git fetch`. **Nothing was deleted**: this page only says which branches a
maintainer could delete safely and which need a decision first. Deleting a remote branch, merging into `main` or
rewriting history needs the maintainer's authorisation (AGENTS.md rule 5).

"Contained" means `git merge-base --is-ancestor <branch> <line>` is true: every commit of the branch is already in that
line, so deleting the branch loses nothing that the line does not have.

## Current line (0.17.2)

`ccr-b3ac82bf-h3fhfk` (this work) is a fast-forward of `claude/admiring-edison-leughk` (0.17.1), which contains
`origin/main` (`68fa976`, published v0.14.0 plus later docs).

## Contained in the current line (safe to delete once 0.17.2 is merged or kept elsewhere)

| Branch | Head | Last commit | What it held |
|---|---|---|---|
| `claude/admiring-edison-leughk` | `c8499c4` | 2026-12-03 | 0.17.1 Synthetic Space & Cinematics (base of 0.17.2) |
| `claude/trusting-clarke-alg0xo` | `92010fb` | 2026-12-03 | 0.17.0 Sky Objects & Blockbench (same commit as the next one) |
| `claude/optimistic-bardeen-akngfv` | `92010fb` | 2026-12-03 | same commit as `trusting-clarke` |
| `claude/confident-davinci-6luzvp` | `0b1cfcf` | 2026-12-03 | 0.16.6–0.16.9 line (last: Terrain Lab natural destruction) |
| `claude/elegant-davinci-pe8a54` | `0bf6e97` | 2026-11-30 | 0.16.0–0.16.2 (last: 0.16.2 hotfix B) |
| `claude/tender-bardeen-x1jevq` | `ea1344f` | 2026-11-30 | 0.16.3 Impact & Distortion |
| `claude/great-pascal-pq0xtj` | `da968eb` | 2026-11-29 | 0.15.0 Light Engine |

Until 0.17.2 reaches `main`, keep at least the current line's branch; the others above are redundant with it.

## Contained in `main` (safe to delete)

`claude/bosses-0.13` (`2fa8e21`), `claude/ceu-personalizado` (`ab2a97d`), `claude/integracao-0.13-0.14-u8nraa`
(`fd0a2dd`), `claude/inspiring-bohr-v6lcj3` (`b63b0c7`), `claude/pensive-clarke-bfqzz1` (`dabde40`),
`claude/dazzling-euler-99wrfq` (`8cfd93a`), `claude/festive-mayer-yzkduv` (`01420a0`), `claude/funny-curie-ke05ac`
(`8de3a72`), `claude/exciting-ride-xdtfdm` (`604aaad`), `claude/wonderful-fermi-zy9ufi` (`c6b8bf1`),
`ccr-7663e349-yaqvwj` (`31805b3`), `ccr-809e21b1-2cojx4` (`b582c62`), `ccr-828c62aa-5v3xi6` (`66c50de`).

## Not contained: maintainer decision needed

| Branch | Commits not in the current line | Content | Suggestion |
|---|---|---|---|
| `claude/inspiring-hopper-dn88bs` (PR #6, open) | 1 | v0.14.0 API baseline, consumer on 0.14.0, docs marking v0.14.0 as published | Integrated in 0.17.2 (identical `api-v1-0.14.0.txt`, consumer, dependency guide, Integration note, roadmap). Close the PR in favour of the 0.17.2 line, or merge it into `main` first; then delete. |
| `claude/bold-knuth-9n4rgm` | 5 (shares history) | BossesTesting 0.1.0 test mod, a committed JAR in `dist/`, CI that attached its JAR to v0.14.0 and later removed that step | Decide whether BossesTesting belongs in this repository. If yes, port it without the committed JAR; then delete. |
| `claude/determined-archimedes-wd4muv` | 22 (no common history) | engine 0.8.0 development, imported separately | Historical; its content is in `main` through later imports. Archive or delete. |
| `claude/clever-dirac-9lsxxu` | 14 (no common history) | engine 0.7.0 and its release workflow | Historical (v0.7.0 is published). Archive or delete. |
| `claude/calamidade-awakening-compile-4pfjfy` | 5 (no common history) | import and first compilation of 0.6.2 | Historical. Archive or delete. |

"Archive" can be a tag such as `archive/<branch>` created by the maintainer before deleting, so the commits stay
reachable.

## Cloud audit, 2026-12-12

Refreshed 27 remote heads and tags. Only `origin/ccr-b3ac82bf-h3fhfk` contains
`d31513047bf4df96da7a96e2574dbc44a15cbfd0` (0.17.2 / 1.17.2). This descends from
`c8499c4` and `68fa976` (main). The two unmerged heads are the separate BossesTesting addon
and post-release 0.14 notes, neither a later engine. Started `dev/rc-0.18.0` at d315130.
No tag, release or main update. Latest published version remains v0.14.0.

Overlap audit for this line (AGENTS rule 13):

- Extend StageNetwork, StageScene, TrailFrame and DecalFrame with explicit reasons. Keep cue scheduling,
  sustain/release, owner watchdog, residual policies and live reconciliation. Replace both clock guesses.
- Reuse StageFilms and the compositor. Trace implicit release impulses and explicit post requests separately.
- Extend the existing receiver grids and shared mask pool. Chunk notifications invalidate only intersecting data.
- Reuse labs, checkBudget, in-game suites and published API baselines. WorldForge pins [0.17.1] independently.
- New infrastructure only for native payload registration. Extract skill, input, camera and post boundaries
  around the working providers. RimuLib remains required. See [validation](VALIDACAO.md) for execution status.

## Compute engine experiment, 2026-12-15

`dev/compute-0.21.x` starts at `dev/camera-0.21.x` 5757da4 for the Calamidade Compute Engine studies. Phase A adds
measurement tasks, load scripts and the [engineering knowledge base](../engineering-knowledge/INDEX.md); it changes no
engine behaviour. Draft pull requests target `dev/camera-0.21.x`. No tag, release or main update.
