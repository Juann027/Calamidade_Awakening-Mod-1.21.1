# Building, checking and releasing

Since 0.17.2, JARs are **build artifacts**, never tracked files. This page is the reproducible path from a commit to
a published release. Publication always needs the maintainer's explicit authorisation.

## Local build

```bash
./gradlew build dist                       # engine + every build check; copies the JAR to dist/ (ignored by git)
./gradlew -p examples/vfx-sample build     # the VFX Sample, compiled against dist/calamidade_awakening-<version>.jar
sha256sum dist/calamidade_awakening-*.jar examples/vfx-sample/build/libs/vfx-sample-*.jar
```

The engine build is reproducible: the SHA-256 of a local `dist/` JAR equals the one built by the workflows for the same
commit (verified when v0.9.0 was rebuilt from its tag, see [VALIDACAO.md](VALIDACAO.md)).

## Checks in `./gradlew build`

| Check | Protects |
|---|---|
| `checkModVersion` | `build.gradle`, `neoforge.mods.toml`, the sample's engine JAR path and version range agree (AGENTS.md rule 9) |
| `checkApiCompat` | binary compatibility of `api.v1` against every published baseline in `scripts/api-base/` (0.12.0, 0.13.0, 0.14.0) |
| `checkApiDocs` | `docs/ai/API-REFERENCIA.md` matches the compiled API |
| `checkRecipes` | code blocks of the recipes, the dependency template and the trails chapter equal the real files |
| `checkDocLinks` | every relative Markdown link and anchor resolves |
| `checkShaderCopies` | `shaders/fx/calamidade_emission.glsl` equals its canonical `shaders/include/` source |
| `checkShaders` | every fx and core shader compiles with glslangValidator (required on CI) |
| `checkBudget`, `checkFrustum` | the pure-Java test suites |

## Continuous integration (`.github/workflows/build.yml`)

On every push and pull request: fails if any JAR other than the Gradle wrapper is tracked, runs `./gradlew build dist`
and the sample build, and uploads `calamidade-<version>-<commit>` (engine JAR, sample JAR and `SHA256SUMS.txt`) as a
workflow artifact kept for 30 days. It never tags or publishes.

## Publishing (`.github/workflows/release.yml`)

Only with the maintainer's authorisation:

1. On the commit to publish: version bumped everywhere (rule 9), notes in `.github/release-notes/v<version>.md`, and for
   a full release `CalamidadeAwakening.BUILD = "release"` (experimental builds keep the warning and are published as
   pre-releases).
2. The maintainer creates and pushes the tag: `git tag v<version>[-preN] <commit> && git push origin v<version>[-preN]`.
3. The maintainer runs **Actions > Release > Run workflow** with the tag, a title and the pre-release flag. The job runs
   in the `release` environment (add required reviewers there to demand an approval), checks out the tag, verifies tag,
   versions and notes, builds, attaches only `calamidade_awakening-*.jar`, `vfx-sample-*.jar` and `SHA256SUMS.txt`, and
   publishes with `--verify-tag` (it never creates a tag).
4. After a full release: add the API baseline
   (`java scripts/ApiCompat.java --jar <release JAR> --base scripts/api-base/api-v1-<version>.txt --write`), update
   version and SHA-256 in `examples/consumidor/build.gradle` and run `./gradlew syncRecipes` (rule 9).

`limpar-release.yml` removes third-party JARs from an already published release (used once for v0.7.0).

Draft notes for the experimental line since v0.14.0: [.github/release-notes/v0.17.2.md](../.github/release-notes/v0.17.2.md).

## Unified candidate

Keep dev/rc-0.18.0 independent of the native infrastructure line. Upgrade both peers and replace
the sample with 1.18.0. Check exact addon pins and rebuild exports as required. From a clean checkout
run the local build above, then the following in order with Java 21 and a working display.

```bash
./gradlew testImpactShaders testGame
./gradlew testSpaceGame testCosmosGame testOrphans testBoss testSurfaceGame testParticlesGame testModelsGame testSky testClient --continue
./gradlew checkWorldForge -PworldforgeDir=../WORLDFORGE-STUDIO
```

Compare hashes on a second clean build. Record server costs, two-client sync, accessibility,
compatibility matrix and physical GPU results in [VALIDACAO](VALIDACAO.md). Keep publication on
hold until the maintainer accepts the visuals and remaining issues. Retain v0.14.0 as last published.
