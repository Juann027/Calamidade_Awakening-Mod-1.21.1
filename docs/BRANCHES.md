# Remote branch inventory (0.17.2)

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
