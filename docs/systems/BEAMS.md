# Beams

> **Canonical system chapter** (since 0.17.2). It consolidates the former chapters `FEIXES-0.9.md`, `BEAM-0.16.5.md`, kept verbatim below as numbered parts (older parts are in Portuguese and are not translated, per the language policy). The old file names remain as short redirect pages.

## At a glance

- **Use it for:** lasers, pillars, webs, lightning, whips and any luminous segment or curve between points.
- **Public API:** `Beam` (`Effects.beams`, up to 16 per effect), `BeamPath` (`straight`, `through`, `spline`, `arc`; helix, oscillation, jitter, taper, strands, branches), flares, caps, retraction (`Param.RETRACT`), `Beam.Builder.emission`.
- **Engine code:** `client/BeamFrame`, `shaders/fx/beams.fsh` (one engine pass for every beam of the frame); pure core `api/BeamPathMath` (packing mirrored in `beams.fsh`), `api/EnginePasses`.
- **Tests:** `checkBudget` (`BeamCheck`), `./gradlew testBeams`, `xvfb-run -a ./gradlew testBeamsGame`, `node scripts/previa_passes.cjs feixes emissao_feixes`.
- **Lab and recipes:** `/vfxsample beam <demo>` (Advanced Beam & Trail Laboratory); recipes 8 to 10.
- **Related:** [Trails & Ribbons](TRAILS.md) (ribbon cross-sections and strands are trail features), [Lighting](LIGHTING.md) (`Light.along`), [Materials & Emission](MATERIALS_EMISSION.md).

## Agent notes

Task guidance moved here from `AGENTS.md` and the `calamidade-efeitos` skill in 0.17.2 (load it only when working on this system).

### From AGENTS.md — Advanced Beam & Trail (0.16.5 experimental)

Use [docs/systems/BEAMS.md](#part-2--advanced-beam--trail-0165-experimental) before stacking beams, writing a lightning or laser shader, or faking a
curve with many segments. Reach for the public API first: `BeamPath` (`straight`, `through`, `spline`, `arc`; helix,
oscillate, jitter, taper, strands, branches) on `Beam.Builder.path`, endpoint flares and caps (`startFlare`,
`endFlare`, `caps`), retraction (`retract`, `Param.RETRACT`) and `Light.along(beam).pieces(n)`; for ribbons,
`Trail.Builder.crossSection`, `strands` and `caps`. Advanced beams are bounded polylines in the single `beams` pass;
a beam without 0.16.5 features keeps the exact 0.16.4 path (keep it so: the classic shader branch is pixel-checked
with `node scripts/previa_passes.cjs feixes emissao_feixes`). Pure math in `api/BeamPathMath` with its GLSL packing
mirror in `beams.fsh`: change one, change the other and run `testBeams`. Reference compositions: the Advanced Beam &
Trail Laboratory (`/vfxsample beam hero`).

### From the effect skill — Advanced beams and ribbons (0.16.5)

Read docs/systems/BEAMS.md before stacking beams, faking curves with many straight beams or writing a laser/lightning
shader. Curved, segmented or spline beams: `Beam.Builder.path(BeamPath.spline(viaPoints...)|through(...)|arc(up, side)
|straight())` — via points are ordinary `Point`s (anchors, caster aim, `Point.socket`), so the path follows moving
entities, weapons and targets. Plasma whips: `arc` + `oscillate` + `taper` + `strands`; lightning: `straight().jitter(...)
.branches(...)` with `BRANCH_GROWTH` on a FLICKER oscillator; lasers: `strands` + `startFlare`/`endFlare` + an Emission with
core, halo, rim and a STREAKS material; energy bolts that travel: `REVEAL` + `RETRACT` tracks; slashes that fly:
`arc(0, side)` with `caps(POINTED, POINTED)` and `FROM_Z`/`TO_Z` tracks. Light along a curved beam:
`Light.along(beam).pieces(2..4)` (each piece is one light of the budget). Keep helix/strand twist ≤ 3 turns per beam
(32-point limit). Ribbons: `Trail.Builder.crossSection(CROSS)` for projectiles seen head-on, `strands(...)` for
filaments, `caps(head, tail)` for rounded ends. Strands and branches drop first on LOW/BALANCED; mark the attack HERO to
keep its beams first. Reference: examples/vfx-sample/.../beam/BeamLab.java (`/vfxsample beam hero`).

### From the effect skill — Beams (optional, 0.9.0)

- `Beam.builder(Point.center(0, 0, 0), Point.center(0, 60, 0)).width(core, halo).color(core, halo).pulses(n, speed, size).wave(amplitude, wavelength, speed).noise(x).reveal(0..1)`; `.track(Beam.Param.REVEAL, "track")`, `.weightPhase("phase")`; `Effects.beams(id, beams...)` after the timeline (up to 16).
- Ends (`Point`): `center(dx,dy,dz)` (instance center), `world(x,y,z)`, `anchor`/`anchorEye`/`anchorAim(range)` (the `Effects.follow` entity), `caster`/`casterEye`/`casterAim(range)` (whoever cast it). Without the entity loaded on the client, the beam is not drawn.
- No shader or client layer: the engine draws every beam in one `beams` pass, with a minimum width of one pixel and terrain occlusion. The definition radius covers the beam (frustum test).
- Chapter: `docs/systems/BEAMS.md`. Recipes: 8 (pillar), 9 (laser), 10 (web), 13 (hero).

## Parts

1. [Beam: feixes de luz (0.9)](#part-1--beam-feixes-de-luz-09) — from `FEIXES-0.9.md`
2. [Advanced Beam & Trail (0.16.5 Experimental)](#part-2--advanced-beam--trail-0165-experimental) — from `BEAM-0.16.5.md`

---

## Part 1 — Beam: feixes de luz (0.9)

Até a 0.8, cada addon que queria um feixe (um laser, um pilar do céu, uma teia de energia) escrevia o próprio shader com `caSegmentGlow`, gastava uma vaga do orçamento de passes **por efeito** e repetia as mesmas contas de largura por pixel e oclusão. A 0.9 transforma o feixe num objeto do motor, o **Beam**: o addon descreve as pontas, as larguras, as cores e o movimento, e o motor desenha os feixes de todos os efeitos do quadro **num passe só**.

O Beam é Java puro, sem tipos do Minecraft, como a Timeline e a Atmosphere. Efeitos sem feixes se comportam exatamente como na 0.8: sem passe novo.

### Conceitos

| Parâmetro | Unidade e faixa | Efeito |
|---|---|---|
| `from`, `to` | `Point` (veja abaixo) | Início e fim do feixe. |
| `coreWidth`, `haloWidth` | blocos (largura inteira), 0..16 e 0..64 | Núcleo nítido e halo suave em volta. |
| `coreColor`, `haloColor` | ARGB (alfa ignorado) | Núcleo branco e halo saturado leem como luz quente. Padrão: núcleo branco, halo ciano. |
| `intensity` | 0..8 | Brilho do feixe inteiro (1 = normal). |
| `pulses(count, speed, size)` | 0..16 pulsos; blocos por tick (−8..8); blocos | Contas de luz que correm pelo feixe, igualmente espaçadas no comprimento. Velocidade negativa corre do fim para o início. |
| `wave(amplitude, wavelength, speed)` | blocos; blocos (0,25..256); blocos por tick | Ondulação lateral que corre pelo feixe. |
| `noise(amplitude)` | blocos, 0..8 | Tremor lateral (feixe instável, eletricidade). |
| `reveal` | 0..1 | Fração desenhada a partir do início: o feixe "nasce" do início ao fim, com a ponta acesa enquanto cresce. |

- **Pontas presas.** Ondulação e ruído somem nos 2 blocos de cada ponta, então um feixe que liga a mão de alguém a um alvo não "solta" das pontas.
- **Trilhas.** Todo parâmetro numérico pode vir de uma trilha da Timeline: `.track(Beam.Param.REVEAL, "nascer")`. O valor é limitado à faixa do parâmetro (`OVERSHOOT` não passa de 1 na revelação). `PULSE_COUNT` é arredondado. `FROM_X`…`TO_Z` **somam** um deslocamento (blocos, eixos do mundo) às pontas resolvidas.
- **Peso.** Envelope da instância (a mesma entrada e saída suaves da opacidade) × peso de uma fase opcional (`.weightPhase("golpe")`) × trilha `Param.WEIGHT` opcional.
- **Movimento contínuo.** Pulsos, ondulação e ruído andam com a idade **real** da instância, então não saltam na volta de um loop (sustain). Velocidade vinda de trilha muda a posição dos pulsos de uma vez; para pulsos suaves, use velocidade constante.

### Pontas: `Point`

Cada ponta é um `Point`, resolvido no cliente a cada quadro (nada vai pela rede):

| Fábrica | Onde fica |
|---|---|
| `Point.center(dx, dy, dz)` | Deslocamento do centro da instância (que já segue a entidade de `Effects.follow`). |
| `Point.world(x, y, z)` | Posição fixa no mundo, igual para toda instância (peças de arena). |
| `Point.anchor(dx, dy, dz)`, `anchorEye(...)` | Pés ou olhos da entidade de `Effects.follow`, mais o deslocamento. |
| `Point.anchorAim(alcance)` | Primeiro bloco que a entidade de `Effects.follow` mira, até `alcance` blocos (0,5..256); a ponta do alcance se não acertar nada. |
| `Point.caster(...)`, `casterEye(...)`, `casterAim(alcance)` | O mesmo para quem conjurou (`Effects.start(id, jogador, posição)` ou cartão). |

Deslocamentos usam os eixos do mundo, em blocos (até 1024). Pontas de entidade usam a posição interpolada, então acompanham o movimento sem tremer. **Enquanto a entidade não está carregada num cliente** (longe da visão dele, ou a instância não tem âncora ou conjurador), o feixe não é desenhado nesse cliente. A mira é calculada pela rotação da cabeça que o jogo já sincroniza: um laser mirado acompanha a câmera de quem atira em todos os clientes.

### Exemplo completo

O pilar da receita 8 desce do céu, ilumina o chão (capítulo [Luz](LIGHTING.md#part-1--light-luz-visual-sobre-o-mundo-09)) e não tem shader nem camada de cliente:

```java
static final Timeline TIMELINE = Timeline.builder(140)
    .phase("chao", 16, 140, 4, 50)
    .track("nascer", keyframe(0, 0f), keyframe(18, 1f, Easing.EASE_IN))
    .track("brilho", keyframe(0, 1f), keyframe(18, 1.8f, Easing.OVERSHOOT), keyframe(40, 1.2f, Easing.SMOOTH))
    .marker("chegada", 18)
    .build();

static final Beam FEIXE = Beam.builder(Point.center(0, 120, 0), Point.center(0, 0, 0))  // do céu ao chão
    .width(.7f, 5f)
    .color(0xffffffff, 0xffffb347)
    .pulses(3, 2f, 10f)                      // três pulsos descendo, 2 blocos por tick
    .track(Beam.Param.REVEAL, "nascer")
    .track(Beam.Param.INTENSITY, "brilho")
    .build();

// Construtor comum do mod. Ordem: register, timeline, beams, lights, cues.
Effects.register(ID, new Effects.Definition(140, 48, 0xffffb347, Effects.Shape.NONE, Effects.Material.NONE,
    null, null).withRange(384));             // raio 48: o frustum (2,5 × raio) cobre os 120 blocos
Effects.timeline(ID, TIMELINE);
Effects.beams(ID, FEIXE);
```

Outros: [laser](../ai/receitas/09-laser.md) (dos olhos até a mira, preso ao jogador), [teia](../ai/receitas/10-teia.md) (8 feixes com pulsos), [protagonista](../ai/receitas/13-protagonista.md) (7 feixes num efeito HERO).

### API

#### Montagem (`Beam.builder(de, até)`)

| Chamada | Regras |
|---|---|
| `Beam.builder(de, até)` | Dois `Point` diferentes. |
| `width(núcleo, halo)` | Larguras inteiras em blocos: núcleo 0..16, halo 0..64. Padrão 0,2 e 1,2. |
| `color(núcleo, halo)`, `color(halo)` | ARGB. A segunda forma mantém o núcleo branco. |
| `intensity(x)` | 0..8. |
| `pulses(n, velocidade, tamanho)` | n 0..16; velocidade −8..8 blocos por tick; tamanho 0..32 blocos. |
| `wave(amplitude, onda, velocidade)` | 0..8 blocos; 0,25..256 blocos; −8..8 blocos por tick. |
| `noise(amplitude)` | 0..8 blocos. |
| `reveal(fração)` | 0..1 (padrão 1). |
| `track(Param, "trilha")` | Um parâmetro por trilha. `Param`: `CORE_WIDTH`, `HALO_WIDTH`, `INTENSITY`, `PULSE_COUNT`, `PULSE_SPEED`, `PULSE_SIZE`, `WAVE_AMPLITUDE`, `WAVE_LENGTH`, `WAVE_SPEED`, `NOISE`, `REVEAL`, `WEIGHT`, `FROM_X/Y/Z`, `TO_X/Y/Z`. |
| `weightPhase("fase")` | Uma vez só. |
| `build()` | Beam imutável. |

#### Registro (`Effects`)

| Chamada | Regras |
|---|---|
| `Effects.beams(id, feixes...)` | 1 a 16 feixes, uma vez por efeito, só no seu namespace. Depois de `register` e, se algum feixe lê trilhas ou fase, depois de `timeline` (senão `IllegalArgumentException`, também no servidor dedicado). Antes de `Effects.lights` quando uma luz segue um feixe. |

#### Consultas

| Membro | Resultado |
|---|---|
| `sample(amostrador, envelope)` | `Beam.State`: parâmetros resolvidos, peso e deslocamentos das pontas. `State.visible()` diz se o motor desenha. |
| `from()`, `to()`, `coreWidth()`… `weightPhase()`, `animated()`, `validate(timeline)` | Inspeção. |
| `Point.source()`, `x()`, `y()`, `z()`, `reach()` | Inspeção de uma ponta. |

Assinaturas completas: [ai/API-REFERENCIA.md](../ai/API-REFERENCIA.md).

### Como o motor desenha

**Um passe para todos.** A cada quadro, o motor percorre os efeitos desenhados (os HERO primeiro, depois por peso), resolve as pontas e amostra os feixes. Os que passam do teto do quadro (**16 / 48 / 128** em LOW / BALANCED / HIGH) ficam de fora, começando pelos efeitos menos importantes; um efeito que não cabe inteiro fica com os primeiros feixes. Os dados vão numa textura RGBA32F (7 texels por feixe), porque 128 feixes em uniforms passariam do mínimo que o OpenGL garante. O passe `calamidade_awakening:beams` desenha todos de uma vez, depois dos passes de addon e antes da atmosfera.

**Por pixel**, para cada feixe: pontos mais próximos entre o raio do pixel e o segmento (`caRaySegment`), deslocamento lateral (ondulação e ruído), núcleo com **largura mínima de um pixel** (`caBeamCore`: de longe, o feixe fica com um pixel e mais fraco, em vez de engordar ou sumir), halo cortado entre 2,5 e 5 meias-larguras (`caBeamHalo`, para vários feixes não acenderem a tela inteira), pulsos (`caPulseTrain`) e **oclusão pela profundidade** (`caDepthFade`: o terreno na frente esconde o feixe; um feixe que entra no chão some suave). As funções estão em `calamidade_fx.glsl` (versão 2) e têm testes no WebGL2.

**Perto da câmera.** O trecho a menos de ~1 bloco da câmera some aos poucos. E um feixe com uma ponta a menos de 2 blocos da câmera (um laser que sai dos olhos de quem atira) ganha largura angular limitada, ~0,25 grau de núcleo e ~0,7 grau de halo: na tela de quem atira, ele é um traço fino até o alvo, em vez de um cone que sai de baixo da mira. Quem vê de fora, longe da ponta, vê a largura real. O teste em jogo automatizado achou o cone; a prévia `laser` mostra a correção.

**Vistos de frente.** Quando um feixe aponta quase para a câmera, a ondulação e o ruído diminuem sozinhos (entre ~30 e ~12 graus). Sem isso, a posição ao longo do feixe fica mal definida pixel a pixel e a onda vira anéis em volta dele; a prévia em WebGL2 (`scripts/previa_passes.cjs`) achou esse defeito antes do teste em jogo.

**Orçamento.** O passe conta como passe do efeito, uma vez por quadro: é pago pelo **orçamento HERO** quando algum efeito HERO desenhado tem feixes, senão pelo **comum**, quando algum NORMAL tem. Um orçamento nunca paga pelo outro. Pago, o passe desenha os feixes das duas classes. Os passes de feixes e de luzes são pagos antes dos passes de cartão e de `post.pass`, porque um passe serve todos os efeitos. Detalhes em [Prioridade protagonista](TIMELINE.md#part-2--prioridade-protagonista-hero-e-orçamento-por-quadro-09).

### Acessibilidade

- **Intensidade dos efeitos de tela** (`screenEffects`) multiplica o halo e os pulsos. Em 0, só o núcleo fica: o feixe continua legível como parte do efeito, sem brilho em volta.
- Pulsos não piscam (correm) e não há clarão; "ocultar clarões" não muda o feixe. O clarão do motor no impacto (Impact) segue as regras de sempre.

### Diagnóstico

O F7 ganha a linha **"Feixes: N desenhados (máx. M) · passe HERO/comum/não"**. O CSV de `/calamidade_client record` ganha as colunas `beams` e `beamPass`. O passe de feixes entra na contagem "passes de pós-processamento".

### Custo

- **Sem feixes:** nada.
- **Com feixes:** um passe de tela cheia com um laço de até 16/48/128 feixes; cada feixe custa algumas dezenas de operações por pixel e sai cedo quando o pixel está longe dele. No processador: uma amostragem por feixe, a resolução das pontas (um raio de mira por entidade e alcance por quadro, compartilhado) e o envio de até 3 KB de dados.
- **Rede:** nada. Feixes são registrados nos dois lados e derivados do relógio da instância.

### Limites e cuidados

- **Frustum.** O teste de visibilidade usa o centro da instância e 2,5 × o raio da definição. Um feixe longo precisa de raio grande (o pilar de 120 blocos usa 48), senão o efeito inteiro some quando o centro sai da tela.
- Feixes são aditivos: sobre o céu claro de dia, cores fortes viram quase branco. De noite e contra o terreno, a cor aparece inteira.
- Feixes não fazem sombra nem iluminam nada sozinhos: para isso, `Light.along(feixe)` ([Luz](LIGHTING.md#part-1--light-luz-visual-sobre-o-mundo-09)).
- A oclusão usa a profundidade que a RimuLib entrega ao passe: blocos e entidades escondem o feixe; partículas e parte da geometria translúcida (água, vidro) podem não esconder.
- Coberto por testes de lógica (`BeamCheck`), pela biblioteca no WebGL2, pela prévia sintética e por um roteiro automatizado em jogo com renderização por software ([VALIDACAO.md](../VALIDACAO.md)). GPU física: [TESTE-REAL.md](../TESTE-REAL.md), parte 4.

**Desde a 0.10.0:** os pontos `Point.center` (e o novo `Point.facing(direita, cima, frente)`) e os deslocamentos de trilha giram com a orientação da instância; sem orientação, nada muda. Veja [INTEGRACAO-0.10.md](INTEGRATION.md#part-5--integração-com-outros-mods-orientação-fontes-limites-e-gatilhos-0100) e as receitas [14](../ai/receitas/14-leque.md) a [17](../ai/receitas/17-zumbi.md).


---

## Part 2 — Advanced Beam & Trail (0.16.5 Experimental)

Engine **0.16.5 Experimental**, VFX Sample **1.16.2**. Minecraft 1.21.1, NeoForge 21.1.267, Java 21, RimuLib 1.3.0.
No network change: server and clients on the same version as usual, no new packet.

This phase advances Calamidade toward the expressive beams of The Shooting Star Demo (Quasar, Hyperion, Solar Flare)
by extending the existing `Beam`, `Light` and `Trail` APIs additively: curved, segmented and spline beam paths that
follow moving points, helix strands, branching electricity, travelling reveal and retraction, endpoint flares and caps,
lights along curved paths, and trail strands, cross-sections and distance caps. Nothing reproduces a specific
third-party ability, and nothing imposes a style: every look in the laboratory is built from the public API.

### 1. Audit: what limited beams and trails

| Finding | Origin | 0.16.5 answer |
|---|---|---|
| A beam is one straight segment; curves needed stacked beams whose capsules overlap at the joints (double brightness, additive clipping) | engine | `BeamPath`: one row is a polyline evaluated as the **minimum** normalized distance to its segments, so joints never add up |
| Wave and noise move along one lateral axis fixed per beam (planar only) | engine | helix, oscillation and jitter in a path frame; the beam's own wave and noise are evaluated on the path |
| Reveal only grows from the start; no retraction, no travelling bolt | engine | `Beam.Builder.retract` / `Param.RETRACT`: the drawn span is `[retract, reveal]` |
| The only endpoint effect is the hot tip while revealing; ends are always capsules | engine | `startFlare` / `endFlare` (glow + star rays, spin, sharpness; the end flare is the moving head) and `caps(ROUND, FLAT, POINTED)` |
| No branching or secondary filaments | engine | `BeamPath.Builder.strands` and `branches`, inheriting colors, emission and material |
| `Light.along` lights the straight chord | engine | the drawn span of the path, split into `Light.Builder.pieces(n)` segment lights |
| Trails are one flat ribbon: a camera-facing ribbon seen along its motion, or an axis band seen edge-on, collapses to a line | engine | `Trail.Builder.crossSection(CROSS, TRIPLE)` |
| Trail ends taper only by age, so a fast and a slow trail end differently; no rounded tip | engine | `Trail.Builder.caps(head, tail)` in blocks along the trail (circular profile) |
| No filaments inside a ribbon | engine | `Trail.Builder.strands(...)` |
| Lab beams were single straight beams with noise; the 0.16.4 hero used a column primitive for the lance | sample | the Advanced Beam & Trail Laboratory composes paths, materials, primitives, trails, lights, atmosphere, distortion and impact frames |
| Beams have no selective bloom (the shared bloom buffer is fed by trail-lane geometry) | engine | **not changed**: beams keep the analytic halo; see Limitations |

Kept on purpose: the classic analytic beam (0.9 to 0.16.4) is **unchanged**. A beam without any 0.16.5 feature takes
exactly the old rows and the old shader branch; the WebGL preview of the real `beams.fsh` is pixel-identical to 0.16.4
on the `feixes`, `emissao_feixes` and `emissao_feixes_dia` scenes (max difference 0).

### 2. Architecture

```
Beam (+ BeamPath, Flare, Cap, RETRACT…)          Light.along(beam).pieces(n)
        │ registered per effect                           │
        ▼                                                 ▼
BeamFrame.collect ── resolves ends and via Points every frame (anchors, casters, sockets)
        │  EnginePasses.cap (HERO first, then weight)   LightFrame: BeamFrame.lightPoints
        ▼
BeamPathMath (pure)  control → arc-length table → adaptivePoints → plan (budget) → main / strand / branch
        │
        ▼
CaBeamData (27 texels, classic rows first)  +  CaBeamPath (5 + 32 texels, path rows)  →  one "beams" pass
```

- **One pass.** Path rows are drawn by the same single `beams` pass, paid exactly as before (HERO budget when a
  drawn HERO effect has beams, otherwise the common one). No fullscreen pass per beam or branch.
- **Bounded analytic evaluation.** A path row is a polyline of at most 32 points. The shader first tests the ray
  against the row's conservative bounding sphere (points + halo × spread + flares + pixel slack) and only then walks
  the segments (one texel fetch per point), keeping the nearest by `distance / width`. Core, halo, emission, rim,
  heat, material, pulses and the longitudinal gradient use the arc-length coordinate of the **full** path, so they do
  not swim when the beam is retracted or revealed.
- **Second data texture only when needed.** `CaBeamPath` is uploaded only when a path row exists; otherwise the classic
  texture is bound in its place and never read. `CaBeamInfo.y` is the first path row.
- **Pure math, tested.** `api/BeamPathMath` (no Minecraft) owns the base shapes (straight, polyline with exact corners,
  centripetal Catmull-Rom, quadratic bow), the arc-length parametrisation, the frame (world up made perpendicular to
  the chord; the instance forward for near-vertical beams), the modifiers, strands, branches, bounds, packing and the
  admission plan. `Point` resolution stays in `StageScene` (anchors, casters, aim rays, rig sockets).

#### Packing

Each point is `x, y, z, packed`, with `packed = round(width × 256) × 4096 + round(s × 4095)`: the width multiplier
(0..8, 1/256 steps) and the arc fraction of the full path (0..1, 1/4095 steps), exact in single precision. GLSL decodes
with `floor(p / 4096) / 256` and `(p − floor(p / 4096) × 4096) / 4095` (checked by `testBeams`).

### 3. API

#### Paths (`BeamPath`)

```java
Beam whip = Beam.builder(Point.casterEye(0, -.55, 0), Point.casterAim(12))
    .width(.12f, .9f).color(0xffffffff, 0xffff4fd0)
    .path(BeamPath.arc(1.2, -.8)                       // bow: up, side (blocks)
        .oscillate(.7f, 5, .35f)                       // amplitude, wavelength (blocks), speed (blocks/tick)
        .helix(.12f, 4, 2)                             // radius, turns over the path, turns per second
        .taper(Trail.Curve.linear(1, .25f))            // width from start (0) to end (1)
        .strands(3, .26f, 3, 1.5f).strandStyle(.35f, .55f)
        .build())
    .caps(Beam.Cap.ROUND, Beam.Cap.POINTED)
    .endFlare(Beam.Flare.of(0xffffd0f0, .45f, 1.8f).rays(4).spin(1))
    .emission(Emission.plasma(0xffff4fd0).core(0xffffffff, 3).heat(.7f).build())
    .build();
```

| Factory | Shape |
|---|---|
| `BeamPath.straight()` | the segment between the ends (with modifiers, strands or branches) |
| `BeamPath.through(Point... via)` | polyline start → via (1..8) → end, sharp corners (drawn with exactly its corners when unmodified) |
| `BeamPath.spline(Point... via)` | centripetal Catmull-Rom through start, via, end (no overshoot) |
| `BeamPath.arc(up, side)` | quadratic bow whose middle sits `up` blocks toward the world up and `side` blocks sideways |

Modifiers (attached at both ends within `min(2, 25 % of the length)` blocks): `helix(radius, turns, turnsPerSecond)`,
`oscillate(amplitude, wavelength, speed)`, `jitter(amplitude, cell, rerollsPerSecond)` (deterministic per instance and
reroll slot), `taper(Trail.Curve)`, `segments(maxPoints)`. Secondary geometry: `strands(count ≤ 6, radius, twist,
turnsPerSecond)` + `strandStyle(width, intensity)`; `branches(count ≤ 8, length, angleDegrees, rerollsPerSecond)` +
`branchStyle(width, intensity)`. Control points are `Point`s: center and facing offsets, world, anchor, caster, eyes,
aim and rig sockets, resolved every frame, so a path follows moving entities, weapons, projectiles and targets. A
missing entity hides the beam, as for the ends.

Guideline: a helix or strand needs about 10 points per turn to look round; with the 32-point limit keep the twist at
≤ 3 turns per beam (more turns read as a zigzag, which can be a style).

#### `Beam` additions

| Member | Meaning |
|---|---|
| `Builder.path(BeamPath)` | the path above |
| `Builder.startFlare(Flare)`, `endFlare(Flare)` | endpoint glows; `Flare.of(argb, size, intensity).rays(n).spin(turnsPerSecond).sharpness(0..1)`; the end flare follows the reveal (moving head) |
| `Builder.caps(start, end)` | `Cap.ROUND` (capsule, default), `FLAT` (cut across the axis, 1.5-pixel edge), `POINTED` (narrows over ~4 halo widths) |
| `Builder.retract(fraction)` | start of the drawn span |
| `Param.RETRACT`, `PATH_AMOUNT`, `FLARE_START`, `FLARE_END`, `BRANCH_GROWTH`, `STRAND_SPREAD` | new track targets, appended after `TO_Z` (binary compatible) |
| `advanced()`, `sampleShape(sampler)` / `Beam.Shape` | whether the beam takes the path branch; the 0.16.5 parameters at one moment |

`Beam.State`, its constructor and every 0.9 to 0.16.4 member are unchanged.

#### Lights along curved paths

`Light.along(beam).pieces(n)` (1..8, default 1) splits the light into `n` segment lights over the drawn span of the
path (base shape, bow and retraction; not jitter or noise, which would make the light crawl). Each piece is one light
of the frame budget, with the light's priority; 2..4 pieces cover an arc or a whip. Visual emission, the optical halo
and terrain illumination stay independent: the beam's `Emission` never creates lights, and the lights never change the
beam's look.

#### Trail additions

| Member | Meaning |
|---|---|
| `crossSection(FLAT, CROSS, TRIPLE)` | extra ribbons turned about the direction of travel (motion and path ribbons; sweeps ignore it) |
| `strands(count ≤ 4, spread, wavelength, speed)`, `strandWidth(fraction)` | thinner ribbons whose centers swing across the ribbon; on a sweep they run across the swept span |
| `caps(head, tail)` | rounded caps in blocks along the trail, independent of age and lifetime |
| `ribbons()` | 1 + extra ribbons; the trail budget multiplies the segment estimate by it |

Defaults keep the 0.16.4 geometry exactly (one ribbon, no caps; checked by `testBeams`). History, discontinuities
(teleports, anchor loss, respawn, dimension change), `breakOn`, smoothing and the rotation-minimizing `TRANSPORT`
facing are unchanged and apply to the extra ribbons too, so abrupt direction changes, teleports and cancellations
never produce long segments or invalid geometry.

### 4. Performance and quality scaling

| Resource | LOW | BALANCED | HIGH | ULTRA |
|---|---|---|---|---|
| Rows of the beams pass (classic + path + secondary) | 16 | 64 | 128 | 128 |
| Points per drawn path | 12 | 20 | 28 | 32 |
| Path points per frame (all advanced beams) | 160 | 640 | 1 536 | 2 560 |
| Strands per beam | ≤ 1 | half | all | all |
| Branches per beam | none | half | all | all |
| Trail extra ribbons | none | cross-section + ≤ 2 strands | all | all |
| Material layers / octaves | 1 / 2 | 2 / 3 | 2 / 3 | 2 / 4 |

- **Adaptive tessellation.** Points come from what the shape needs (turning angle / 9°, ~10 per helix turn, 8 per
  wavelength, one per jitter cell) capped by the request, the profile and the projected size (one point per 6 pixels
  of the drawn span, at least 6). Straight paths are 2 points; unmodified polylines exactly their corners. Only the
  visible span is evaluated.
- **Admission (`BeamPathMath.plan`).** Beams arrive in the cap's order (HERO effects first, then weight). Primaries
  take rows first; if their points exceed the budget every primary is scaled down proportionally, never below its
  silhouette (2 points straight, 4 curved). Strands and branches come after all primaries, primary by primary in the
  same order, while rows and points remain. So optional filaments and branches go first, then detail, and the
  primary silhouette last; HERO beams are kept ahead of everything else.
- **Shared budgets preserved.** The beams pass row cap, the trail lane's segment and draw budgets, the 0.16.4 shared
  trail/primitive segment admission (HERO first) and the light budgets are unchanged; trail extras and light pieces
  count inside them.
- **Inactive cost.** No beam, no pass. Classic-only frames do not upload the path texture.
- **CPU.** `testBeams` measures ~0.5 ms per frame on this JVM for 32 curved primaries with helix and jitter plus 96
  strands at the ULTRA cap (control, arc-length table, evaluation; scratch arrays are reused, with a few small
  per-frame allocations).
- **GPU.** Per pixel, a path row costs one ray-sphere test, and inside its sphere one ray-segment test and one texel
  fetch per point. Not measured on a physical GPU (see Validation).

### 5. Composition recipes

- **Layered laser:** `Emission` core (white-hot) + halo inner/outer + rim (sheath) + `heat`; a streak material for
  travelling highlights; pulses for wavefronts; two thin strands; FLAT start cap at the emitter, rayed end flare at the
  impact; `Light.along` for the corridor and a point light with `sourceRadius`/`highlight` at the impact.
- **Saturated vs. white-hot vs. dark energy:** `whiteHot(0)` keeps the hue at any intensity; `whiteHot(.6..1)` burns
  the hottest part white; for dark energy with luminous borders use a dark halo color, low `body`, a bright `rim`
  and `backdrop` (day readability). No automatic whitening is applied.
- **Restrained Minecraft-style:** `Cap.FLAT`, no flares, a straight or segmented path, `Emission.neon` with low halo
  spread, no strands; LOW keeps the silhouette.
- **Orbital strike:** a vertical straight path 100+ blocks long, reveal 0→1 in a few ticks (the end flare is the
  falling head), FLAT top cap, strands, falling pulses, `Light.along(...).pieces(2)`, ground light and ring, impact
  frame on the marker, shockwave and heat distortion; retract afterwards. Give the definition a radius that covers
  the whole beam (frustum test 2.5 × radius) and a range beyond the default.
- **Following a rig:** use `Point.socket("hand", ...)` / `Point.socketAim(...)` for the ends and via points; the path
  is rebuilt every frame from the captured pose. Gameplay (hit, damage, terrain) stays in server cues with
  `RigAnchors.approximate`; visual LOD never affects it.
- **Sync:** drive `PATH_AMOUNT`, `BRANCH_GROWTH`, emission `GAIN`, light `WEIGHT` and distortion radius from the same
  `Timeline` oscillator or track.

### 6. Laboratory (VFX Sample 1.16.2)

`/vfxsample beam <demo>`; effects appear 14 blocks ahead (24 for `orbital` and `hero`), oriented to the view.

| Command | Shows |
|---|---|
| `laser` | layered laser: core, halo, rim sheath, streak material, pulses, two filaments, rayed muzzle and impact flares, extension and retraction, lights |
| `curve` | spline through four points; bolts travel along it (reveal + retract cycles); breathing path amount; drifting end; gradient; four light pieces |
| `whip` | plasma whip from the caster's hand to their aim (follows the player): bow, travelling oscillation, helix, taper, pointed tip, three filaments, a pulsing crack |
| `branch` | jagged bolt with growing, rerolling branches and a crackling arc between two rods; one FLICKER oscillator drives beams, branches and light |
| `slash` | procedural blade sweep with filament strands (`Trail.sweep` with sockets for a rig), a tip trail with a cross-section and caps, an energy-wave arc beam with pointed ends flying forward |
| `orbital` | targeting ring and guide beam, a 140-block lance falling in 6 ticks, strands, pulses, impact frame, shockwave, ground light, retraction |
| `hero` | HERO "Convergence Lance": six curved beams carrying energy into a forming star, forks, a lance with strands and branches, impact frames, lights along paths, shockwave, heat haze, atmosphere, camera |
| `stress <n>` | n cells (1..16), each a spline beam with strands, a branching bolt, a helix beam and a strand trail |
| `stop` | stops the player's lab effects |

### 7. Validation

| Check | How | Result |
|---|---|---|
| API compatibility | `./gradlew checkApiCompat` (part of `build`) against the 0.12.0 and 0.13.0 baselines; `checkApiDocs` (Javadoc on every public member) | pass |
| Path math, anchors, tessellation, strands, branches, admission, packing mirror, GLSL reserved words, trail extras, CPU cost | `./gradlew testBeams` (also in `checkBudget`): 91 checks | pass |
| Shader compilation | `checkShaders` (glslangValidator, all fx shaders) | pass |
| Classic beams unchanged | `node scripts/previa_passes.cjs feixes emissao_feixes emissao_feixes_dia` with the 0.16.4 and 0.16.5 `beams.fsh` | pixel-identical |
| Path rows, flares, branches, depth occlusion | `node scripts/previa_passes.cjs feixes_caminho feixes_caminho_dia` (real shader, synthetic scene with depth) | visual check, see `build/previa/` |
| Laboratory registration | every `BeamLab` effect registers (tracks, phases, beam-before-light) | pass |
| In game (one client launch) | `xvfb-run -a ./gradlew testBeamsGame` (requires `testGame` and the sample built): every demo, HERO end, HERO admission under stress on HIGH/BALANCED/LOW, cancellation, idle afterwards | 46/46 pass (details in VALIDACAO.md) |

Found and fixed by the in-game run: Mesa rejects `packed` as an identifier (glslangValidator accepts it); the shader
now avoids it and `testBeams` scans for reserved words.

Not claimed: physical-GPU performance, shaderpack compatibility, visual equivalence to The Shooting Star Demo.

### 8. Limitations

- **No selective bloom on beams.** The shared bloom buffer is fed by trail-lane geometry; beams keep their analytic
  halo (`Emission.halo` spread up to 4 half-widths). A beam that needs bloom can pair with a trail-lane primitive
  (`Primitive.streak`/`column` with `bloom`) along it.
- **No texture sampler on beams.** Beam detail comes from the 0.16.4 procedural `EnergyMaterial` (planar coordinates:
  blocks along the path, halo widths across). Image-textured beams remain future work.
- **32 points per path.** Long, highly detailed paths (many helix turns, very fine jitter) reach the limit; split them
  into several beams or reduce the twist.
- **Strands and branches inherit the beam's emission and material** (scaled); they have no independent style beyond
  width and intensity fractions.
- **Branch origins are pseudo-random** per reroll slot and only inside the drawn span; they are not guaranteed to
  hit terrain or targets (visual only).
- **Light pieces follow the base shape**, not jitter, noise or helix (intentional).
- **Trail caps on sweeps** are measured along the base edge (the odometer of the first point), which moves little for
  a blade pivoting near the hilt; use them on motion and path ribbons.
- Physical GPU cost, Iris/Oculus shaderpacks and two-client synchronization are not validated in this phase.
