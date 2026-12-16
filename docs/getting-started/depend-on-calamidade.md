# Depend on Calamidade from your mod

This page shows how another NeoForge 1.21.1 mod compiles against Calamidade and loads it in `runClient`, **without a
Maven server**. It uses the same scheme Calamidade uses for RimuLib: a Gradle task downloads the JAR from the **GitHub
release**, checks its **SHA-256** and puts it in `libs/`; your project compiles with `compileOnly` and runs with
`runtimeOnly`. Nothing is committed and nothing is bundled into your JAR.

The template below is the real project [`examples/consumidor`](../../examples/consumidor). The build's `checkRecipes`
task fails if the code blocks on this page differ from those files, and the project builds on its own
(`./gradlew -p examples/consumidor build`).

> **Which version?** The consumer pins the latest **published** release, v0.14.0. API added after 0.14 exists only
> on the unreleased development lines (0.15 and later, see the [changelog](../CHANGELOG.md)). To try it before a
> release, build the engine with `./gradlew dist` and point `-Pcalamidade.url=file:///...` and the SHA-256 at that JAR
> (see [Why each part](#why-each-part)).

## Quick version

1. Copy the `build.gradle` below (or only the part between the `----` lines) into your project.
2. Add `libs/` to `.gitignore`.
3. Declare the dependency in `neoforge.mods.toml` (block below).
4. Run `./gradlew baixarDependencias` (optional: `build` already calls it) and `./gradlew build`.
5. Players install three JARs in the `mods` folder: your mod, `calamidade_awakening-0.14.0.jar` (from the v0.14.0
   release) and RimuLib 1.3.0 (from CurseForge). Server and clients must run the same Calamidade version.

## build.gradle

The relevant part goes from `---- Calamidade_Awakening as a dependency` to the `dependencies` block. The SHA-256 values
come from the release notes and from the `SHA256SUMS.txt` file attached to the release.

<!-- arquivo: examples/consumidor/build.gradle -->
```groovy
plugins {
    id 'java-library'
    id 'net.neoforged.moddev' version '2.0.148'
}

version = '1.0.0'
java.toolchain.languageVersion = JavaLanguageVersion.of(21)

neoForge {
    version = '21.1.265'
    runs {
        client { client() }
        server { server(); programArgument '--nogui' }
    }
    mods { consumidor { sourceSet sourceSets.main } }
}

// ---- Calamidade_Awakening as a dependency, without Maven ------------------------------------------------------
// The Calamidade JAR comes from the GitHub release and RimuLib (its dependency) from CurseForge; both are checked by
// SHA-256 and kept in libs/ (outside git). Neither goes into your JAR: players install both in the mods folder, next
// to your mod. For another version, replace calamidadeVersao and calamidadeSha256 with the release's values (the
// SHA-256 is in the release notes and in SHA256SUMS.txt). -Pcalamidade.url=... changes the address (a mirror or a
// local file, for example file:///path/calamidade_awakening-0.14.0.jar); the SHA-256 still applies.
def calamidadeVersao = '0.14.0'
def calamidadeSha256 = '02851af9f70ae404783bc8eaec985b065221828f0ecad8f35bd22d287bcb0cb7'
def dependenciasBaixadas = [
    [arquivo: file("libs/calamidade_awakening-${calamidadeVersao}.jar"),
     url: providers.gradleProperty('calamidade.url').getOrElse(
         "https://github.com/Juann027/Calamidade_Awakening-Mod-1.21.1/releases/download/v${calamidadeVersao}/calamidade_awakening-${calamidadeVersao}.jar"),
     sha256: calamidadeSha256],
    [arquivo: file('libs/rimulib-1.3.0-neoforge.jar'),
     url: 'https://mediafilez.forgecdn.net/files/9676/532/rimulib-1.3.0-neoforge.jar',
     sha256: '15ccd4958a0412cbcf618a10962b0b6a7e1683fd66b94d07e10bc7cabeedb774']
]
def sha256De = { File arquivo ->
    def digest = java.security.MessageDigest.getInstance('SHA-256')
    arquivo.withInputStream { input ->
        byte[] buffer = new byte[65536]
        for (int lidos = input.read(buffer); lidos > 0; lidos = input.read(buffer)) digest.update(buffer, 0, lidos)
    }
    digest.digest().encodeHex().toString()
}
def baixarDependencias = tasks.register('baixarDependencias') {
    group = 'build setup'
    description = 'Downloads Calamidade_Awakening (GitHub release) and RimuLib (CurseForge) into libs/ and checks their SHA-256.'
    dependenciasBaixadas.each { outputs.file(it.arquivo) }
    doLast {
        dependenciasBaixadas.each { dep ->
            File destino = dep.arquivo
            if (!destino.exists()) {
                logger.lifecycle("Downloading ${dep.url}")
                destino.parentFile.mkdirs()
                def parcial = new File(destino.parentFile, destino.name + '.part')
                new URI(dep.url).toURL().withInputStream { input -> parcial.withOutputStream { it << input } }
                def baixado = sha256De(parcial)
                if (baixado != dep.sha256) {
                    parcial.delete()
                    throw new GradleException("SHA-256 of ${destino.name} does not match: ${baixado} (expected ${dep.sha256})")
                }
                if (!parcial.renameTo(destino)) throw new GradleException("Could not write ${destino}")
            }
            def atual = sha256De(destino)
            if (atual != dep.sha256)
                throw new GradleException("SHA-256 of ${destino} does not match: ${atual} (expected ${dep.sha256}). Delete the file and run again.")
        }
    }
}
def jarsBaixados = files(dependenciasBaixadas.collect { it.arquivo }).builtBy(baixarDependencias)
dependencies {
    compileOnly jarsBaixados   // compiles against the Calamidade API (and the RimuLib types it exposes) without bundling
    runtimeOnly jarsBaixados   // and loads both mods in runClient and runServer
}
```

### Why each part

- **`compileOnly`**: your code compiles against the API (`dev.calamidade_awakening.api.v1`) without copying Calamidade
  into your JAR.
- **`runtimeOnly`**: in `runClient` / `runServer` NeoForge finds both JARs on the classpath and loads them as mods
  (Calamidade and RimuLib, which it depends on).
- **RimuLib too**: Calamidade needs it at runtime, and some API signatures (`AddonLayers.Post`, `AddonLayers.film`)
  use RimuLib types; with RimuLib on `compileOnly` the compiler resolves them.
- **`.part` file and SHA-256**: an interrupted or tampered download never stays in `libs/`; an existing file with a
  different hash stops the build with a clear message.
- **`-Pcalamidade.url=...`**: changes the address (a mirror, or `file:///path/calamidade_awakening-<version>.jar` to
  test a local build before a release). The SHA-256 still applies, so set it to the hash of that file.

The task and variable names in this template (`baixarDependencias`, `calamidadeVersao`...) are kept from the original
template so existing consumer projects keep working.

## neoforge.mods.toml

<!-- arquivo: examples/consumidor/src/main/resources/META-INF/neoforge.mods.toml -->
```toml
modLoader="javafml"
loaderVersion="[4,)"
license="MIT"

[[mods]]
modId="consumidor"
version="1.0.0"
displayName="Calamidade Consumer"
description="Minimal example of a mod that depends on Calamidade_Awakening without Maven."

# Required: the game refuses to load without Calamidade. For an optional integration use type="optional" and isolate
# the code that calls Calamidade (see docs/getting-started/depend-on-calamidade.md).
[[dependencies.consumidor]]
modId="calamidade_awakening"
type="required"
versionRange="[0.14.0,0.15.0)"
ordering="AFTER"
side="BOTH"

[[dependencies.consumidor]]
modId="neoforge"
type="required"
versionRange="[21.1.265,21.2)"
ordering="NONE"
side="BOTH"
```

The range `[0.14.0,0.15.0)` accepts 0.14 fixes and refuses 0.15, which may change the network protocol. The public API
(`api.v1`) only grows: code written for an earlier version compiles on later ones. What changes between minor versions
is the network protocol, which is why server and clients need the same engine version.

## Minimal code

<!-- arquivo: examples/consumidor/src/main/java/example/consumidor/Consumidor.java -->
```java
package example.consumidor;

import dev.calamidade_awakening.api.v1.Beam;
import dev.calamidade_awakening.api.v1.EffectTriggers;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/**
 * Minimal mod that uses Calamidade_Awakening as a library (docs/getting-started/depend-on-calamidade.md): registers
 * an effect in the constructor and fires it, attached to the player and turned toward the target, on every hit the
 * player lands.
 */
@Mod("consumidor")
public final class Consumidor {
    static final ResourceLocation GOLPE = ResourceLocation.fromNamespaceAndPath("consumidor", "golpe");

    /** Short beam from the player's chest forward, toward the target; 10-tick cooldown. */
    static final EffectTriggers.EntityTrigger GATILHO = EffectTriggers.entity(GOLPE).offset(0, 1.2, .4).cooldown(10);

    public Consumidor() {
        Effects.register(GOLPE, new Effects.Definition(20, 3, 0xffff5020, Effects.Shape.NONE, Effects.Material.NONE,
            null, null));
        Beam feixe = Beam.builder(Point.center(), Point.facing(0, 0, 3)).width(.1f, .7f).color(0xffffffff, 0xffff5020).build();
        Effects.beams(GOLPE, feixe);
        Effects.lights(GOLPE, Light.along(feixe).radius(3).intensity(1.5f).build());
        NeoForge.EVENT_BUS.addListener(Consumidor::golpe);
    }

    private static void golpe(LivingDamageEvent.Post event) {
        if (event.getSource().getEntity() instanceof Player jogador && event.getEntity() instanceof LivingEntity alvo && alvo != jogador)
            GATILHO.fire(jogador, alvo);
    }
}
```

Register effects in the mod constructor (common side, so a dedicated server also knows the effect); client layers
(`AddonLayers`) go in `FMLClientSetupEvent`. Next step: [Your first effect](first-effect.md).

## NeoForge versions

- Calamidade declares `minecraft [1.21.1]`, `neoforge [21.1,21.2)` and `rimulib [1.3.0,2.0)`. The engine builds with
  NeoForge **21.1.267** by default (`-Pneoforge.version=...` overrides it).
- RimuLib 1.3.0 declares `neoforge [21.1,)`.
- Your project may use any NeoForge 21.1.x from 21.1.265 on. The validation record lists which versions were
  checked: [VALIDACAO.md](../VALIDACAO.md).

## Optional integration (your mod works without Calamidade)

With `type="optional"` in `neoforge.mods.toml`, the game loads your mod even without Calamidade. Then no class that is
always loaded may mention Calamidade types: the JVM resolves types when it loads a class, and it would fail with
`NoClassDefFoundError`.

```java
// Always loaded: only asks whether the mod is present.
public final class Effects {
    private static final boolean HAS_CALAMIDADE = net.neoforged.fml.ModList.get().isLoaded("calamidade_awakening");
    public static void register() { if (HAS_CALAMIDADE) CalamidadeEffects.register(); }
    public static void hit(LivingEntity attacker, LivingEntity target, int strength) {
        if (HAS_CALAMIDADE) CalamidadeEffects.hit(attacker, target, strength);
    }
}
// Loaded only when Calamidade is present: Effects, Placement, EffectTriggers... can be used here.
final class CalamidadeEffects { ... }
```

Call `Effects.register()` in your mod constructor. Nothing changes in `build.gradle`.

## Distribution and licences

- **Do not bundle** (no `jarJar`, no copied classes): RimuLib does not allow redistribution, and Calamidade must be in
  the `mods` folder exactly once so server and clients agree on the version.
- On your mod's page, list both dependencies with links: the Calamidade release on GitHub and RimuLib 1.3.0 on
  CurseForge.

## Common problems

| Symptom | Cause and fix |
|---|---|
| `SHA-256 of ... does not match` | Version and hash do not match, or the download is wrong. Check both on the release page; delete the file from `libs/` and run again. |
| `Mod calamidade_awakening requires rimulib` in `runClient` | RimuLib is not on `runtimeOnly`. |
| Effects do not show on a server | Server and clients need the same Calamidade version. Different versions fail the network negotiation ([network channels](../systems/INTEGRATION.md#network-channels)). |
| `Unknown effect` | The effect was not registered in the mod constructor, or was registered on the client only. |
| `NoClassDefFoundError: dev/calamidade_awakening/...` with an optional dependency | An always-loaded class mentions Calamidade types; isolate them as shown above. |

## Checklist

- [ ] `libs/` in `.gitignore`; no third-party JAR in git.
- [ ] Calamidade version and SHA-256 copied from the same release.
- [ ] `compileOnly` and `runtimeOnly` with both JARs (Calamidade and RimuLib).
- [ ] `neoforge.mods.toml` declares `calamidade_awakening` in `[0.14.0,0.15.0)` (`required` or `optional`).
- [ ] Effects registered in the constructor (common side); `./gradlew build` and a `runClient` where the effect fires.
