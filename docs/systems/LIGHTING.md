# Lighting

> **Canonical system chapter** (since 0.17.2). It consolidates the former chapters `LUZ-0.9.md`, `LUZ-0.15.md`, kept verbatim below as numbered parts (older parts are in Portuguese and are not translated, per the language policy). The old file names remain as short redirect pages.

## At a glance

- **Use it for:** visual light on blocks, entities and terrain around an effect — points, segments, discs, rings, spotlights, projectors and image cookies. Visual only: it never changes the game's light level.
- **Public API:** `Light` (`Effects.lights`, up to 32 per effect), `Light.Cookie`, `Light.Priority`, `Light.along(beam)` (lights along beam paths), `Light.Builder.emission/sourceRadius/highlight`.
- **Engine code:** `client/LightFrame`, `client/LightCookies`, `shaders/fx/lights.fsh`; pure core `api/LightBudget`, `api/CoverageBudget`, `api/CookieAtlas`, `api/QualityProfile`.
- **Budget:** one engine `lights` pass per frame (`Pool.ENGINE`, outside the addon pass budget); coverage first (lights delivered even past the drawn-effects cap); caps in [LIMITATIONS.md](../LIMITATIONS.md#engine-limits-and-budgets).
- **Tests:** `checkBudget` (`LightCheck`, `CoverageCheck`, `ScenarioCheck`), `xvfb-run -a ./gradlew testLight` (modes `fase3`, `fase4`), `node scripts/previa_passes.cjs`.
- **Lab and recipes:** `/vfxsample light <demo>`, `/vfxsample coverage <scene>`; recipes 11, 12 and 28.
- **Related:** [Beams](BEAMS.md), [Materials & Emission](MATERIALS_EMISSION.md), [Decals](DECALS.md) (a decal never lights: pair it with a `Light`), [decision guide](../ai/DECISION-GUIDE.md).

## Agent notes

Task guidance moved here from `AGENTS.md` and the `calamidade-efeitos` skill in 0.17.2 (load it only when working on this system).

### From the effect skill — Light on the world (optional, 0.9.0)

- `Light.point(Point.center(0, .6, 0)).color(argb).intensity(x).radius(blocks).falloff(1..2).flicker(amount, speed)`; `Light.segment(a, b)`; `Light.along(beam)` (follows a beam of the same effect: ends, reveal, weight and halo color); `Light.disc(center, radius)` and `Light.ring(center, radius, width).height(blocks)` for the ground (shockwaves). `.track(Light.Param.RADIUS, "wave")`, `.weightPhase("phase")`. `Effects.lights(id, lights...)` after `Effects.beams` (up to 32 since 0.15 phase 3; 8 before).
- **Visual** light: it brightens what the camera sees, with normals from depth (only faces turned toward the source), no sky, fading with the game's fog. It does not change the light level, mob spawning or plants; it casts no shadows.
- Night calibration: intensity 2 to 3, range 8 to 12, falloff 1.2 to 2. Flicker disappears with screen effect intensity 0 and drops to 1/4 with "hide flashes".
- Chapter: `docs/systems/LIGHTING.md`. Recipes: 8 (pillar), 11 (campfire), 12 (light wave).
- **Light Engine (0.15.0, experimental):** `Light.spot(p).direction(yaw, pitch)|toward(point).angle(degrees)` (spotlight; pitch 90 = down, the default), `Light.projector(p, width, height)` (parallel rays, `radius` = depth), `.cookie(Light.Cookie.of("ns:textures/lights/x.png"))` on a spotlight, projector or disc. Cookie: straight alpha, premultiplied; `MASK` (default) = luminance of `rgb·a` × light color; `.colored()` = `rgb·a` per channel (white light for exact colors); outside the image `CLAMP` = no light, `.repeat()` tiles; `.scale/.rotation/.offset`; `.sheet(c, r).fps(f).blendFrames(true)` or the `FRAME` track. Top of the image = front of the instance when the light points down. New tracks: `YAW`, `PITCH`, `ROLL`, `ANGLE`, `SOFTNESS`, `SIZE_X/Y`, `COOKIE_SCALE/ROTATION/U/V`, `FRAME`, `COLOR` (with `.colorRamp(...)`). `.distanceGradient(...)`, `.attenuation(SMOOTH|INVERSE_SQUARE|CONSTANT)`, `.blend(SOFT|SUBTRACT)`. Same single pass; a ~21 MB atlas only while a cookie is in use. Use Light for light **on surfaces**; something **in the air** is a particle, mesh or shader. **Phase 2:** `.blend(EMISSIVE)` (light that does not depend on the surface color: neon, energy, visible in daylight; `blendStrength` 0 = ADD → 1) and `.blend(OVERRIDE)` (replaces the color inside the mask; `blendStrength` 0..1; use `Attenuation.CONSTANT` for full control), `.surfaceDetail(0..1)`, `.contrast(0.1..8)` (sharp mask: 3–6), all with tracks (`BLEND_STRENGTH`, `DETAIL`, `CONTRAST`); cookie `.sharpness(0..1)`/`.filter(SMOOTH|SHARP|PIXELATED)`/`.lodBias(-1..4)` and `.resolution(HIGH|ULTRA)` (1024/2048 in an on-demand atlas; LOW 512, BALANCED 1024, HIGH 2048; fallback to 512). A readable reticle = OVERRIDE (shape) + EMISSIVE (glow) in the same effect. **Phase 3 (adaptive budget) and phase 5 (final budgets):** up to 32/80/176/192 lights and 24/60/132/192 cookies per frame (LOW/BALANCED/HIGH/ULTRA, configured separately; cookies never above the lights; safety maximum 192); `.priority(Light.Priority.DECORATIVE|NORMAL|IMPORTANT|CRITICAL)` (opt-in; NORMAL of a HERO effect counts as IMPORTANT): over the cap the most important stay, then those with the largest on-screen contribution, with hysteresis; cookies go to CRITICAL first. Use CRITICAL only for combat information (reticle, danger area) and **never as the only warning**: pair it with sound, particles or a mesh. One PNG per cookie, always: the engine reduces the effective resolution by itself (512 → 256 → 128) under atlas pressure, without fallback and without blinking. A projector disappears below the ground? With POWER the attenuation is `z / depth`: give it a depth larger than the height to the lowest point, or use `CONSTANT`. Test with `/vfxsample light load <n> <same|varied|mixed> [spread|overlapping]` and F7 (lines `limits`, `resolution`, `per pixel`). Chapter: `docs/systems/LIGHTING.md`. Recipe: 28 (`/vfxsample light list`; technical examples, not styles).

## Parts

1. [Light: luz visual sobre o mundo (0.9)](#part-1--light-luz-visual-sobre-o-mundo-09) — from `LUZ-0.9.md`
2. [Light Engine (0.15, experimental): Light Cookies, holofotes, projetores e ciclo de vida](#part-2--light-engine-015-experimental-light-cookies-holofotes-projetores-e-ciclo-de-vida) — from `LUZ-0.15.md`

---

## Part 1 — Light: luz visual sobre o mundo (0.9)

> **0.15 (experimental):** holofotes, projetores, Light Cookies (imagens próprias como padrão de luz), curvas, composição e gradientes estão em [LUZ-0.15.md](#part-2--light-engine-015-experimental-light-cookies-holofotes-projetores-e-ciclo-de-vida). Tudo o que está aqui continua igual.

Um fogo, um pilar de energia ou uma onda de choque que não ilumina nada em volta parece colado na tela. Até a 0.8, o motor não tinha como clarear o terreno em volta de um efeito; um addon precisaria de um shader próprio que reconstruísse a cena. A 0.9 traz a **Light**: luzes que clareiam os blocos, as entidades e o terreno que a câmera vê, desenhadas pelo motor num passe único por quadro.

> **É luz visual.** A Light muda só a imagem. Ela **não** altera o nível de luz do jogo: mobs continuam nascendo no escuro em volta de uma fogueira da Light, plantas não crescem por causa dela, e o servidor não sabe que ela existe. Ela também não faz sombra e não ilumina o que está fora da tela.

A Light é Java puro, como a Timeline, a Atmosphere e o Beam. Efeitos sem luzes se comportam exatamente como na 0.8: sem passe novo.

### Conceitos

| Forma | Fábrica | Ilumina |
|---|---|---|
| Ponto | `Light.point(ponto)` | Em todas as direções até `radius` blocos. |
| Segmento | `Light.segment(de, até)` | A partir do ponto mais próximo do segmento, até `radius` blocos dele. |
| Feixe | `Light.along(feixe)` | Como o segmento, usando as pontas, a revelação, o peso e a cor do halo de um `Beam` do mesmo efeito: a luz cresce e some junto com o feixe. |
| Disco no chão | `Light.disc(centro, raio)` | Um disco de `raio` blocos em volta do centro, com borda suave de `width` blocos (padrão 25% do raio). |
| Anel no chão | `Light.ring(centro, raio, largura)` | Uma faixa de `largura` blocos no `raio`: ondas de choque, com o raio vindo de uma trilha. |

| Parâmetro | Unidade e faixa | Efeito |
|---|---|---|
| `color` | ARGB (alfa ignorado) | Cor da luz. Padrão branco; em `along`, a cor do halo do feixe. |
| `intensity` | 0..8 | Brilho. De noite, 2 a 3 ficam legíveis. |
| `radius` | blocos, 0..128 | Alcance (ponto, segmento, feixe) ou raio (disco, anel). |
| `falloff` | 0,25..4 | Expoente de `(1 − distância / alcance)`: 1 linear, 2 suave (padrão), 4 concentrado. |
| `width`, `height` | blocos | Largura do anel ou borda do disco; alcance vertical do disco e do anel acima e abaixo do centro (padrão 3). |
| `flicker(quantidade, velocidade)` | 0..1; mudanças por segundo, 0..20 | Cintilação por ruído suave (fogo, energia instável); a intensidade fica entre `1 − quantidade` e 1. |

- **Posições** são `Point` (os mesmos das pontas de feixe: centro, mundo, âncora, conjurador, olhos, mira); veja [Feixes](BEAMS.md#pontas-point). `Param.X/Y/Z` somam um deslocamento vindo de trilha.
- **Trilhas.** Todo parâmetro numérico pode vir de uma trilha: `.track(Light.Param.RADIUS, "onda")`, limitado à faixa. Cores são constantes.
- **Peso.** Envelope da instância × fase opcional (`.weightPhase`) × trilha `WEIGHT` opcional; em `along`, também × o peso do feixe.
- **Faces.** Ponto, segmento e feixe iluminam as faces voltadas para a fonte (cosseno com um envolvimento leve, para o chão em ângulo rasante não ficar preto); faces de costas ficam escuras. Disco e anel iluminam por inteiro as faces voltadas para cima, 40% das paredes e nada dos tetos.

### Exemplo completo

A fogueira da receita 11 é só uma luz, sem geometria, partícula ou shader, acesa até o release:

```java
static final Timeline TIMELINE = Timeline.builder(200)
    .track("chama", keyframe(0, 0f), keyframe(30, 1f, Easing.EASE_OUT), keyframe(40, 1f), keyframe(160, 1f),
        keyframe(200, 0f, Easing.SMOOTH))
    .marker("estalo", 70)
    .sustain(40, 160)
    .build();

static final Light CHAMA = Light.point(Point.center(0, .6, 0))
    .color(0xffff9a40).intensity(3f).radius(10).falloff(1.2f)
    .flicker(.35f, 6)                       // até 35% mais escura, 6 vezes por segundo
    .track(Light.Param.WEIGHT, "chama")
    .build();

// Construtor comum. Ordem: register, timeline, (beams), lights, cues.
Effects.register(ID, new Effects.Definition(200, 4, 0xffff9a40, Effects.Shape.NONE, Effects.Material.NONE, null, null));
Effects.timeline(ID, TIMELINE);
Effects.lights(ID, CHAMA);
```

Uma luz que segue um feixe e uma onda de choque:

```java
Effects.beams(ID, FEIXE);                                                    // primeiro o feixe
Effects.lights(ID,
    Light.along(FEIXE).radius(12).intensity(2f).falloff(1.4f).build(),       // cresce com a revelação do feixe
    Light.ring(Point.center(0, .2, 0), 0, 3).track(Light.Param.RADIUS, "raio").build()); // raio = frente da onda
```

Receitas: [pilar](../ai/receitas/08-pilar-de-luz.md), [laser](../ai/receitas/09-laser.md) (luz no ponto de impacto), [fogueira](../ai/receitas/11-fogueira.md), [onda de luz](../ai/receitas/12-onda-de-luz.md), [protagonista](../ai/receitas/13-protagonista.md). O Sinal de Maré 1.6.0 ganha uma luz breve verde-água no impacto.

### API

#### Montagem

| Chamada | Regras |
|---|---|
| `Light.point(ponto)` | Padrão: branca, intensidade 1, alcance 8, queda 2. |
| `Light.segment(de, até)` | Dois `Point` diferentes; alcance padrão 4. |
| `Light.along(feixe)` | O feixe precisa estar em `Effects.beams` do mesmo efeito, registrado antes. |
| `Light.disc(centro, raio)`, `Light.ring(centro, raio, largura)` | Raio 0..128; largura 0..64. |
| `color`, `intensity`, `radius`, `falloff`, `width`, `height`, `flicker` | Faixas da tabela acima; erro imediato fora delas. |
| `track(Param, "trilha")`, `weightPhase("fase")` | `Param`: `INTENSITY`, `RADIUS`, `FALLOFF`, `WIDTH`, `HEIGHT`, `FLICKER`, `FLICKER_SPEED`, `X`, `Y`, `Z`, `WEIGHT`. |
| `build()` | Light imutável. |

#### Registro (`Effects`)

| Chamada | Regras |
|---|---|
| `Effects.lights(id, luzes...)` | 1 a 8 luzes (32 desde a 0.15 fase 3), uma vez por efeito, só no seu namespace. Depois de `register`; depois de `timeline` se alguma luz lê trilhas ou fase; depois de `beams` se alguma segue um feixe (senão `IllegalArgumentException`, também no servidor dedicado). |

#### Consultas

| Membro | Resultado |
|---|---|
| `sample(amostrador, envelope, segundos, seed, escalaDaCintilação)` | `Light.State` com parâmetros resolvidos, cintilação aplicada e peso. |
| `Light.flickerFactor(quantidade, velocidade, segundos, seed)` | Multiplicador da cintilação, puro e determinístico. |
| `shape()`, `from()`, `to()`, `beam()`, `color()`… `animated()`, `validate(timeline)` | Inspeção. |

### Como o motor desenha

**Um passe, antes dos efeitos.** A cada quadro, o motor resolve as luzes dos efeitos desenhados (HERO primeiro, depois por peso), até o teto de **8 / 24 / 64** luzes (LOW / BALANCED / HIGH), e enfileira o passe `calamidade_awakening:lights` **antes** do passe do motor, dos passes de addon, dos feixes e da atmosfera. Assim os efeitos ficam por cima da luz e a atmosfera (exposição, tinta, névoa na tela) a cobre na distância. Os dados vão numa textura RGBA32F (4 texels por luz).

**Por pixel:**

1. **Céu:** nunca é iluminado (`skyAt`).
2. **Posição:** `scenePosAt` reconstrói o ponto do mundo que o pixel mostra.
3. **Normal pela profundidade:** a posição dos quatro vizinhos dá a inclinação da superfície; em cada eixo vale a diferença menor, a do lado da mesma superfície, então bordas de blocos e o céu ao lado não estragam a normal (`caNormalFromNeighbors`).
4. **Luz:** atenuação por distância e cosseno com a normal (`caPointLight`, `caSegmentLight`, `caGroundLight`), somadas.
5. **Cor:** a luz é somada sobre um albedo estimado da cena (`caLitColor`: cor^0,4 × 0,8). De noite a cor da cena é quase preta, mas a superfície não; a estimativa realça superfícies escuras sem apagar a textura.
6. **Névoa do jogo:** a luz some junto com a névoa que o jogo usou no quadro (início, fim e forma registrados no evento `RenderFog`, depois de todos os ouvintes). Debaixo d'água, a luz some na distância da água; com a atmosfera, na névoa dela.

**Orçamento.** Igual ao dos feixes: um passe por quadro, pago pelo orçamento HERO quando algum efeito HERO desenhado tem luzes, senão pelo comum; os dois passes do motor (feixes primeiro, depois luzes) são pagos antes dos passes de addon. Em LOW, um efeito com feixe e luz e uma única vaga fica com o feixe. Detalhes em [Prioridade protagonista](TIMELINE.md#part-2--prioridade-protagonista-hero-e-orçamento-por-quadro-09).

### Acessibilidade

- A luz em si não muda com a intensidade dos efeitos de tela: ela é o aspecto do mundo, como o céu e a névoa da atmosfera.
- A **cintilação** é multiplicada pela intensidade dos efeitos de tela (0 deixa a luz firme) e cai para 1/4 com **"ocultar clarões"**.
- Luzes de impacto (o Sinal de Maré, a onda de luz) sobem em alguns ticks por trilha ou fase, não num degrau.

### Calibre

| Situação | Intensidade | Alcance | Queda |
|---|---|---|---|
| Fogueira, tocha mágica, de noite | 2 a 3 | 8 a 12 | 1,2 a 2 |
| Impacto curto | 2,5 a 3 | 6 a 9 | 1,5 |
| Pilar ou feixe grande (`along`) | 2 | 10 a 16 | 1,3 a 1,5 |
| Onda de choque (`ring`) | 2 a 3 caindo a 0 | frente da onda | largura 2 a 4 |

De dia, a mesma luz quase não aparece, como uma tocha ao sol. Para uma luz que precisa aparecer de dia, aumente a intensidade só numa fase curta.

### Diagnóstico

O F7 ganha a linha **"Luzes: N desenhadas (máx. M) · passe HERO/comum/não"**. O CSV ganha `lights` e `lightPass`. O passe de luzes entra na contagem "passes de pós-processamento".

### Custo

- **Sem luzes:** nada.
- **Com luzes:** um passe de tela cheia com 5 leituras de profundidade por pixel e um laço de até 8/24/64 luzes de poucas operações cada; pixels de céu e já cobertos pela névoa saem cedo.
- **Rede:** nada.

### Limites e cuidados

- **Só o que está na tela:** a luz clareia o que a câmera vê (blocos atrás de outros blocos ou atrás da câmera não existem para o passe) e **não faz sombra**: uma luz do outro lado de um muro também clareia o chão que aparece além dele, se estiver no alcance.
- **Frustum:** como nos feixes, o raio da definição precisa cobrir o alcance da luz (2,5 × raio em volta do centro), senão a luz some quando o centro sai da tela.
- Geometria translúcida (água, vidro) pode receber a luz do que está atrás dela, conforme a profundidade que a RimuLib entrega.
- Shader packs que substituem o pipeline do jogo podem não passar pelo pós-processamento da RimuLib.
- Coberto por testes de lógica (`LightCheck`), pela biblioteca no WebGL2, pela prévia sintética e por um roteiro automatizado em jogo com renderização por software ([VALIDACAO.md](../VALIDACAO.md)). GPU física: [TESTE-REAL.md](../TESTE-REAL.md), parte 4.

**Desde a 0.10.0:** luzes em pontos do centro e os deslocamentos `X`, `Y` e `Z` giram com a orientação da instância; discos e anéis continuam horizontais (só o centro gira). Veja [INTEGRACAO-0.10.md](INTEGRATION.md#part-5--integração-com-outros-mods-orientação-fontes-limites-e-gatilhos-0100).


---

## Part 2 — Light Engine (0.15, experimental): Light Cookies, holofotes, projetores e ciclo de vida

> **Versão experimental.** A 0.15.0 está no branch de desenvolvimento e não é um release. A API (`api.v1`) só cresceu:
> todo addon compilado para a 0.14 continua carregando. O protocolo de rede ganhou o canal `live_v1`: servidor e
> clientes precisam da mesma versão.

A 0.9 trouxe a [Light](#part-1--light-luz-visual-sobre-o-mundo-09): pontos, segmentos, discos e anéis que clareiam o que a câmera vê. A 0.15 deixa
o addon decidir **a forma** da luz: uma imagem própria (um *light cookie*) projetada sobre o terreno, as paredes e as
entidades, um holofote orientável, um projetor de raios paralelos, curvas de atenuação, modos de composição e cores
que mudam no tempo ou com a distância. Tudo continua no **mesmo passe único** de luzes por quadro.

O [VFXSample](../ai/receitas/28-laboratorio-luz.md) traz dez demonstrações técnicas (`/vfxsample luz lista`). Elas são
**exemplos de uso da API, não um catálogo de estilos**: cada uma usa imagens próprias para provar que o visual vem do
addon. Copie a técnica, não a aparência.

### Em uma tela

```java
// Runas girando no chão: projetor planar 6 blocos acima do centro, apontado para baixo (padrão).
static final Light RUNAS = Light.projector(Point.center(0, 6, 0), 10, 10)   // 10 x 10 blocos
    .cookie("meumod:textures/lights/runas.png")                             // assets/meumod/textures/lights/runas.png
    .color(0xff8ab4ff).intensity(3).radius(9).falloff(.6f)                  // radius = profundidade do projetor
    .track(Light.Param.ROLL, "giro")                                        // gira a imagem
    .build();

// Holofote que varre de um lado a outro.
static final Light BUSCA = Light.spot(Point.center(0, 6, -3)).direction(0, 38).angle(26).softness(.3f)
    .color(0xfffff0c0).intensity(4.5f).radius(22)
    .track(Light.Param.YAW, "varrer").build();

Effects.lights(ID, RUNAS, BUSCA);   // construtor do mod, depois de register e timeline (até 8 luzes por efeito)
```

### Formas

| Forma | Fábrica | O que faz | Cookie |
|---|---|---|---|
| Ponto, segmento, feixe, disco, anel | `point`, `segment`, `along`, `disc`, `ring` (0.9) | como antes | só o **disco** (imagem no quadrado `2 × raio`) |
| **Holofote** | `Light.spot(ponto)` | cone de `angle` graus (1..170, padrão 40), comprimento `radius`, borda `softness` | sim: o cone vira uma pirâmide de base quadrada com a imagem inteira (projetor de slides) |
| **Projetor** | `Light.projector(ponto, largura, altura)` | caixa de raios **paralelos**: `largura × altura` blocos, profundidade `radius` | sim: a imagem tem o mesmo tamanho em qualquer distância |

**Orientação** (holofote e projetor): `direction(yaw, pitch)` no referencial da instância — yaw 0 é a frente da
instância, 90 a esquerda; pitch 90 (padrão) aponta para baixo, -90 para cima — ou `toward(ponto)`, que mira um `Point`
a cada quadro (o olho de uma entidade, um socket, `anchorAim`, uma posição do mundo). As trilhas `YAW` e `PITCH` somam
graus em cima das duas. `roll(graus)` e a trilha `ROLL` giram a imagem em volta do eixo da luz. Um disco com cookie fica
sempre horizontal; o topo da imagem segue a frente da instância.

**Associação.** As posições são `Point` (centro, mundo, âncora, olhos, mira, conjurador, socket). Uma luz presa a uma
entidade: `Effects.follow(id, entidade, offset)` ou `Placement.on(entidade)` com `Point.anchor(...)`; a um osso de
chefe: `Point.socket("boca", ...)` e `toward(Point.socketAim("boca", 20))`. Sem a entidade carregada no cliente, a luz
não é desenhada (como os feixes).

### Light Cookies

Um cookie é um PNG de **qualquer** pacote de recursos, normalmente `assets/<seu_ns>/textures/lights/*.png`:

```java
Light.Cookie.of("meumod:textures/lights/energia.png")        // MASK, CLAMP, 1 quadro, filtro suave
    .colored()                  // COLOR: as cores da imagem tingem a luz
    .repeat().scale(3)          // ladrilho: 3 cópias na largura da projeção
    .rotation(15).offset(.5f, 0)// giro e deslocamento no espaço da imagem (em imagens)
    .sheet(4, 4).fps(9).blendFrames(true)   // folha animada, quadros misturados
    .pixelated()                // texel mais próximo (pixel art), sem mipmaps
    .fallback(Light.Cookie.Fallback.NONE);  // sem a imagem, não desenha nada
```

#### Semântica dos canais

O motor lê o PNG com **alfa direto** e pré-multiplica ao carregar (`rgb × a`).

| Modo | Fator sobre a luz | Use para |
|---|---|---|
| `MASK` (padrão) | **luminância** de `rgb × a` (escalar) × cor da luz | máscaras monocromáticas: branco = luz total, preto ou transparente = nada. Um PNG branco sobre transparente e um PNG em tons de cinza sem alfa funcionam igual. |
| `COLOR` | `rgb × a` por canal × cor da luz | vitrais, hologramas multicoloridos. Deixe a cor da luz **branca** para as cores exatas da imagem. |

O cookie **modula** a luz: nunca deixa a luz mais forte que `cor × intensidade` e nunca aparece como um plano
flutuante. Superfícies fora do alcance não recebem nada; superfícies iluminadas mantêm a própria textura por baixo.

#### Coordenadas e bordas

- Olhando **ao longo** da luz, x da imagem vai para a direita e y para cima. Para uma luz que aponta para baixo, o
  **topo da imagem aponta para a frente da instância** (com `Placement.at(pos, yawDoJogador, 0)`, para longe do
  jogador: runas ficam legíveis).
- A imagem cobre a abertura inteira do holofote, o retângulo `largura × altura` do projetor ou o quadrado `2 × raio`
  do disco. A proporção é a da projeção, não a do PNG: para uma imagem 2:1, use um projetor 2:1.
- `scale` (trilha `COOKIE_SCALE`) repete a imagem, `rotation` (`COOKIE_ROTATION`) gira, `offset` (`COOKIE_U`,
  `COOKIE_V`) desloca, nessa ordem e em unidades de imagem.
- **Fora da imagem:** `CLAMP` (padrão) não dá luz (transparente); `REPEAT` ladrilha. A borda da **projeção** sempre
  esmaece com `softness` (0 duro, 1 a abertura toda), independente do modo.

#### Folhas animadas

`sheet(colunas, linhas)` divide a imagem em quadros da esquerda para a direita e de cima para baixo, **sem margem**.
`frames(n)` usa só os primeiros n. No relógio da instância: `fps` (padrão 12) e `play(LOOP | ONCE | PING_PONG)`. Pela
Timeline: a trilha `Light.Param.FRAME` escolhe o quadro (0..n-1) e vence o relógio; a parte fracionária mistura dois
quadros com `blendFrames(true)`. A folha inteira precisa caber em 512 × 512 depois de reduzida (veja limites).

#### Animação pela Timeline

| Trilha (`Light.Param`) | Efeito |
|---|---|
| `INTENSITY`, `RADIUS`, `FALLOFF`, `WEIGHT`, `X/Y/Z` | como na 0.9 |
| `YAW`, `PITCH`, `ROLL` | graus somados à orientação |
| `ANGLE`, `SOFTNESS`, `SIZE_X`, `SIZE_Y` | abertura do holofote, borda, tamanho do projetor |
| `COOKIE_SCALE`, `COOKIE_ROTATION`, `COOKIE_U`, `COOKIE_V` | transformação da imagem (rolagem contínua: trilha linear) |
| `FRAME` | quadro da folha |
| `COLOR` | posição na `colorRamp` |

Para laços (sustain) sem salto, a trilha precisa ter o mesmo valor nas duas bordas do laço — ou, para giros e
rolagens, um número inteiro de voltas (0 → 360 graus; 0 → 2 imagens).

### Cor, atenuação e composição

- `colorRamp(c0, c1[, c2, c3])` + trilha `COLOR` (0..1): **cor animada** no tempo; substitui `color`.
- `distanceGradient(c0, c1[, c2, c3])`: **gradiente multicolorido no espaço**, da fonte (0) ao alcance (1); multiplica
  a cor da luz (deixe-a branca). Distância do ponto ou segmento, ao longo do eixo do projetor, do centro do disco.
- `attenuation(...)`: `POWER` (padrão, `(1 − d/r)^falloff`, a curva da 0.9), `SMOOTH` (`(1 − (d/r)²)²`, ampla),
  `INVERSE_SQUARE` (núcleo quente, `k = 2 × falloff`, janela até 0 no alcance), `CONSTANT` (plana até 80%, depois some).
- `blend(...)`: `ADD` (padrão), `SOFT` (a soma de todas as luzes SOFT do pixel passa por `1 − e^(−x)`: multidões de
  luzes que não estouram), `SUBTRACT` (escurece até 95%: sombras projetadas, gobos, faixas de eclipse), e desde a
  fase 2 `EMISSIVE` e `OVERRIDE` (abaixo). Todos os modos são independentes da ordem.

#### EMISSIVE e OVERRIDE (fase 2)

`ADD`, `SOFT` e `SUBTRACT` iluminam **a cor da cena**: num chão escuro, até uma luz forte fica apagada, e de dia quase
não aparece. Os dois modos novos tiram essa dependência. `MASK`/`COLOR` continuam dizendo **como ler a imagem**; o modo
de composição diz **o que fazer com a luz**.

| Modo | O que faz | Parâmetros (todos com trilha) |
|---|---|---|
| `EMISSIVE` | soma `cor × intensidade × cobertura × atenuação` **sem** multiplicar pela cor da superfície: cores intensas sobre chão escuro, neon, energia. O que passa do branco num canal transborda para os outros (núcleo branco). | `blendStrength` / `BLEND_STRENGTH` 0..1 (0 = exatamente ADD, 1 = totalmente emissiva, padrão): a transição convencional ↔ emissiva; `surfaceDetail` / `DETAIL` 0..1 (quanto da textura da superfície aparece na luz) |
| `OVERRIDE` | **substitui** a cor visível dentro da máscara: `mix(cena, alvo, w)`, `alvo = cor × intensidade` (× cor da imagem em `COLOR`), `w = força × cobertura × atenuação × borda × peso da instância`, limitado a 0..1 | `blendStrength` = força da sobrescrita (0 nada, 0,5 domina e deixa a superfície aparecer, 1 substitui por completo onde a máscara é cheia); `surfaceDetail` |

Regras que valem sempre: a máscara, o alfa, a atenuação, a orientação, a borda e o fade da instância continuam
funcionando; **pixel transparente nunca muda a superfície** (força 0 é idêntica a sem luz, conferido pixel a pixel).
Várias `OVERRIDE` no mesmo pixel: cobertura total `1 − Π(1 − wᵢ)` em direção à média dos alvos ponderada por `wᵢ`,
sem depender da ordem. Ordem fixa do pixel: cena iluminada por ADD, SOFT e a parte não emissiva de EMISSIVE →
escurecida por SUBTRACT → substituída por OVERRIDE → parte emissiva somada por cima.

`contrast` / `CONTRAST` (0,1..8, padrão 1) muda a **resposta da máscara** em volta de meia cobertura com uma curva que
preserva 0 e 1: 3 a 6 deixa as linhas de um cookie nítidas e quase binárias; abaixo de 1 lava a máscara.

Com `OVERRIDE`, a atenuação conta na força: para "a cor projetada domina por completo", use
`attenuation(Attenuation.CONSTANT)` (plana até 80% do alcance).

#### Receitas sem GLSL

```java
// Realista ou suave: ADD, queda suave, borda larga.
Light.spot(Point.center(0, 6, 0)).angle(50).softness(.6f).attenuation(Light.Attenuation.SMOOTH)
    .color(0xffffe0b0).intensity(2.5f).radius(14).build();

// Neon: EMISSIVE, contraste alto, nítido, cor saturada; pulsa pela trilha.
Light.projector(Point.center(0, 6, 0), 9, 9).cookie(Light.Cookie.of("meumod:textures/lights/neon.png").sharpness(.8f))
    .blend(Light.Blend.EMISSIVE).contrast(2.5f).color(0xffff30d0).intensity(4.5f)
    .attenuation(Light.Attenuation.CONSTANT).track(Light.Param.INTENSITY, "pulso").build();

// Projeção emissiva que acende aos poucos (convencional -> emissiva).
... .blend(Light.Blend.EMISSIVE).track(Light.Param.BLEND_STRENGTH, "acender") ...

// Sobrescrita: retícula de ataque legível de dia e de noite.
Light.projector(Point.center(0, 7, 0), 7, 7).cookie(Light.Cookie.of("meumod:textures/lights/alvo.png").sharpness(1))
    .blend(Light.Blend.OVERRIDE).blendStrength(1).contrast(4).color(0xffff1020).intensity(1.1f)
    .attenuation(Light.Attenuation.CONSTANT).softness(.01f).build();

// Vitral que domina a grama mas deixa 40% da textura.
... .cookie(Light.Cookie.of("meumod:textures/lights/vitral.png").colored())
    .blend(Light.Blend.OVERRIDE).blendStrength(.9f).surfaceDetail(.4f) ...

// Alta resolução e nitidez: mandala de 2048 numa projeção grande.
... .cookie(Light.Cookie.of("meumod:textures/lights/mandala.png").resolution(Light.Cookie.Resolution.ULTRA).sharpness(.5f)) ...
```

Combine modos em luzes diferentes do mesmo efeito (até 8): `OVERRIDE` para a forma legível + `EMISSIVE` para o brilho
por cima é o padrão das retículas. Bloom: o motor **não** cria um buffer HDR para a luz (o quadro é de 8 bits; o
núcleo branco do EMISSIVE é o "estouro" possível sem framebuffer novo). Para halo na tela, use `post.bloom(...)` da
camada `AddonLayers.post` do seu efeito, que já respeita a intensidade dos efeitos de tela e "ocultar clarões".
Acessibilidade: a cintilação (`flicker`) já cai com a intensidade dos efeitos de tela e com "ocultar clarões"; não
anime `INTENSITY` ou `BLEND_STRENGTH` piscando acima de 3 vezes por segundo.

#### Nitidez e filtragem (fase 2)

| Opção | Efeito |
|---|---|
| `filter(SMOOTH)` (padrão) | trilinear com mipmaps: suave, sem cintilar |
| `filter(SHARP)` ou `sharpness(0..1)` | de perto, cada texel tem núcleo duro e só a borda é misturada, numa faixa de ~1 pixel da tela (`sharpness` 1) a ~4 (0); de longe, mipmaps com até meio nível a mais de detalhe. Linhas finas nítidas sem degraus nem cintilação ao mover a câmera |
| `filter(PIXELATED)` ou `pixelated()` | texel mais próximo, sem mipmaps (pixel art; cintila longe e pequeno) |
| `lodBias(-1..4)` | viés de mipmap: positivo desfoca (gobo fora de foco), negativo guarda detalhe longe (mais cintilação); limitado para quadros de folha nunca se misturarem |
| `softness` da luz | a borda **da projeção**, independente da nitidez da imagem |
| `contrast` | a resposta da máscara (acima) |

Sem vazamento: a leitura fica meio texel **do nível lido** para dentro do retângulo do quadro (nada da célula vizinha
nem do quadro vizinho), e o nível máximo de mipmap mantém cada quadro com pelo menos 4 texels. Desde a fase 2, lados
que não são potência de 2 são **reamostrados uma vez na carga** para a potência de 2 de cima (por exemplo 222 × 192 →
256 × 256): antes, a borda transparente da célula escurecia o ladrilho (`REPEAT`) nos mipmaps de longe.

#### Alta resolução (fase 2)

`Cookie.resolution(STANDARD | HIGH | ULTRA)` = lado máximo guardado de 512 (padrão), 1024 ou 2048. A versão de 512
sempre existe no atlas padrão; as maiores vão para um **segundo atlas** (2048 × 2048, mipmaps completos, ~21,3 MB) que
só é criado quando uma luz pede alta resolução **e** o perfil permite:

| Perfil | Lado máximo | VRAM de cookies (máx.) |
|---|---|---|
| LOW | 512 (sem atlas grande) | ~21,3 MB |
| BALANCED | 1024 (até 4 imagens) | ~42,7 MB |
| HIGH, ULTRA | 2048 (1 imagem de 2048 ou 4 de 1024) | ~42,7 MB |

Enquanto a versão grande carrega, acima do orçamento, com o atlas grande cheio ou ao baixar o perfil, a luz usa a de
512 (nunca some). O envio é em fatias de até 4 MB por quadro (uma imagem de 2048 leva ~6 quadros e só é usada
completa). Cada PNG guarda **uma** versão grande, a do maior pedido; só as luzes que pediram alta resolução a usam. O
atlas grande sai sozinho ao baixar para LOW, sem uso por ~1200 quadros, na recarga e ao sair do mundo.

### Desempenho e orçamento

- **Um passe** para todas as luzes, como na 0.9, cobrado do orçamento HERO quando algum efeito HERO desenhado tem
  luzes, senão do comum. Nenhuma luz ou textura cria passe próprio.
- **Caminho rápido.** Pontos, segmentos, discos e anéis com a curva e a composição padrão usam exatamente o shader da
  0.14 (prévia idêntica pixel a pixel) e não leem textura nenhuma.
- **Atlas único.** Todo cookie vai para uma textura de 2048 × 2048 RGBA8 com 9 níveis de mipmap (~21,4 MB de VRAM),
  células de 512 (16) ou 256 (64); cada PNG é lido, reduzido e pré-multiplicado **uma vez** numa thread de trabalho, e
  o envio à GPU é de no máximo **uma imagem por quadro**. O atlas só existe depois do primeiro cookie usado: sem
  cookies, nenhum byte e nenhum custo. Ele é solto depois de ~1200 quadros sem cookies, na recarga de recursos e ao
  sair do mundo. Imagens sem uso por 60 quadros podem ser despejadas quando o atlas enche.
- **Teto de cookies por quadro (fase 3):** próprio e configurável, independente do teto de luzes e nunca acima dele:
  LOW 16, BALANCED 48, HIGH 96, ULTRA 128 (antes: um quarto das luzes, 2/8/16/16). As luzes com cookie fora do teto
  usam o **fallback**; quem fica com a imagem é decidido por prioridade e contribuição (veja "Fase 3").
- **Fallback previsível:** `AVERAGE` (padrão) desenha a luz sem a imagem, com a intensidade multiplicada pela cobertura
  média da imagem (0,5 se ela nunca carregou), mantendo tamanho e energia; `NONE` não desenha. Durante a **primeira**
  carga a luz não aparece (alguns quadros), para não piscar do fallback para a imagem.
- **Culling conservador:** cada luz tem uma esfera envolvente (alcance; projetor: a caixa inteira) testada contra o
  frustum da câmera e contra a distância em que a névoa do jogo já cobre tudo, **antes** do teto de luzes. Uma luz
  descartada não ilumina nenhuma superfície visível.
- **Limites (fase 3):** 32 luzes por efeito (antes 8); até 192 por quadro (teto do perfil: 24/64/128/192); PNG até
  4096 de lado (reduzido à metade até caber em 512; maior é recusado); folha até 64 × 64 com 256 quadros.
- **PNG ausente ou inválido:** registrado **uma vez** no log, contado no F7, a luz usa o fallback; nada trava.
- **F7:** a linha das luzes ganhou um detalhe: pedidas, descartadas, acima do teto, cookies amostrados/teto, fallbacks,
  quantos em alta resolução, imagens prontas/esperando/com falha, versões grandes prontas e carregando, uploads e MB
  dos dois atlas.
- **Fase 2:** EMISSIVE, OVERRIDE e o detalhe só calculam no caminho estendido (o sombreamento da superfície é feito na
  primeira luz estendida do pixel); sem luzes novas, nenhum texel, textura, passe ou conta a mais. Uma luz com modo
  novo lê 13 texels em vez de 4.

### Fase 3: orçamento adaptativo de luzes

A filosofia: **preservar o desenho da projeção antes de sacrificar seus detalhes**. Mais luzes e mais cookies por
quadro, e, quando falta recurso, a perda de qualidade segue o gargalo real.

#### Orçamentos

| Perfil | Luzes (antes) | Cookies (antes) | Lado máx. de alta resolução |
|---|---:|---:|---|
| LOW | 24 (8) | 16 (2) | 512 |
| BALANCED | 64 (32) | 48 (8) | 1024 |
| HIGH | 128 (64) | 96 (16) | 2048 |
| ULTRA | 192 (64) | 128 (16) | 2048 |

Valores **propostos**, verificados em llvmpipe quanto a correção e tendência, não medidos em GPU real: a medida
definitiva é a [Parte 11 do TESTE-REAL](../TESTE-REAL.md#parte-11--benchmark-da-light-engine-0150-rtx-4060). Os dois
tetos são editáveis por perfil (config `quality.<perfil>.lights` e `quality.<perfil>.cookies`, Atlas → Qualidade →
ajuste fino); o aplicado é `min(cookies, luzes)`. Configurações antigas: um `lights` ainda igual ao padrão antigo do
perfil (8/32/64/64) é levado ao padrão novo uma vez (`lightCapsVersion` = 2); qualquer valor que o jogador escolheu fica.
Os demais orçamentos (efeitos desenhados, passes, feixes, vértices) não mudaram.

O limite **por efeito** subiu de 8 para 32: com 8, uma arena de runas ou um anel de projeções precisava de várias
instâncias só para existir, sem nenhum ganho de desempenho (o custo é por luz desenhada, e o teto do perfil continua
valendo para a cena inteira).

#### Os quatro gargalos, tratados separadamente

| Gargalo | Onde aparece | O que o motor faz |
|---|---|---|
| **Processamento por pixel** | cada pixel percorria todas as luzes (até 192 × 3 leituras) | **tiles de tela**: com 17 luzes ou mais, a esfera envolvente de cada luz é projetada numa grade 16 × 9; cada tile recebe uma máscara de bits das luzes que o alcançam e o pixel pula as outras sem ler a linha delas. O pixel acha o seu tile projetando a posição reconstruída **com a mesma matriz** que a CPU usou (concordam por construção). Com muitas luzes sobre o mesmo tile, os tiles não ajudam: aí valem o teto, a prioridade e a simplificação abaixo |
| **Amostras de textura** | cookies sobrepostos no mesmo tile | acima de 12 cookies num tile, cookies NORMAL e DECORATIVE leem só o quadro mais próximo da folha (sem misturar dois quadros: metade das amostras). SMOOTH, SHARP e PIXELATED custam a mesma única leitura, então a filtragem não é rebaixada |
| **Capacidade do atlas** | muitos PNGs diferentes (16 células de 512) | **resolução efetiva adaptativa** (abaixo): a imagem desce para 256 ou 128 em vez de cair no fallback |
| **VRAM e uploads** | atlas grande, imagens novas | o atlas padrão é fixo (~21,3 MB, nunca cresce); o grande (~21,3 MB) só existe quando uma luz que pediu alta resolução **cobre mais de 512 pixels na tela**; envios limitados a 4 MB por quadro (pelo menos uma imagem), uma imagem por PNG compartilhada por todas as luzes |

Reduzir uma imagem de 2048 para 512 economiza memória, espaço no atlas e banda de envio; **não** reduz o custo de
processar a luz no shader (continua uma luz, uma leitura). Por isso os dois problemas têm respostas diferentes.

#### Ordem da degradação

1. Descartar luzes fora da visão (frustum, névoa) e **sem contribuição visível** (intensidade × peso × cor abaixo de
   meio degrau de 8 bits). Contadas à parte no F7 ("dark").
2. Sob pressão do atlas, **reduzir a resolução efetiva** dos cookies (512 → 256 → 128), os de menor demanda primeiro.
3. Sob pressão por pixel, **ler um só quadro** das folhas animadas de luzes NORMAL e DECORATIVE.
4. Acima dos tetos, **manter as luzes mais importantes**: prioridade primeiro, depois contribuição na tela.
5. **Fallback sem textura** só como último recurso, com a política escolhida pelo addon (`AVERAGE` ou `NONE`).

#### Prioridade (opt-in)

```java
static final Light RETICULA = Light.projector(Point.center(0, 7, 0), 6, 6).cookie(ATAQUE)
    .blend(Light.Blend.OVERRIDE).priority(Light.Priority.CRITICAL).build();
static final Light BRILHO_DO_CHAO = Light.disc(Point.center(), 9).priority(Light.Priority.DECORATIVE).build();
```

`DECORATIVE` (ambiente), `NORMAL` (padrão), `IMPORTANT` (efeito relevante), `CRITICAL` (informação de combate:
retículas, áreas de perigo). Reaproveita a prioridade que já existia: uma luz `NORMAL` de um efeito `HERO` conta como
`IMPORTANT`. A escolha considera prioridade, depois a contribuição (brilho × cobertura angular da esfera, que já
embute distância e tamanho na tela), só entre luzes visíveis; uma luz mantida no quadro anterior ganha 1,5 × no score
(histerese), então duas luzes parecidas não ficam trocando a cada quadro. Abaixo do teto nada muda: todas entram, e o
resultado não depende da ordem.

Uma retícula `CRITICAL` não vira mancha porque decorativas gastaram o orçamento: os cookies vão primeiro para ela. No
teste em jogo (LOW, 16 cookies, 2 luzes CRITICAL contra 28 DECORATIVE mais brilhantes), a retícula ficou texturizada em
60 de 60 ticks.

**Acessibilidade.** A luz é visual e o jogador pode reduzi-la ou desligá-la (intensidade dos efeitos de tela, perfil,
shader packs). **Nunca use a iluminação como a única indicação de perigo**: acompanhe uma retícula `CRITICAL` de som,
partículas, malha ou de um aviso de gameplay (animação de preparo, tempo) que continue legível com os efeitos desligados.

#### Resolução efetiva adaptativa

O addon entrega **um** PNG; nunca uma versão por perfil. Níveis efetivos: 128, 256, 512 (atlas padrão, células em
quadtree 512 → 256 → 128, cada uma alinhada ao próprio tamanho, então os mipmaps nunca misturam células) e 1024, 2048
(atlas grande). Imagens pequenas nunca são ampliadas.

- **Demanda** de cada luz: o lado que ela precisa na tela (altura projetada da esfera envolvente; folhas: × colunas ou
  linhas), × 2 para IMPORTANT/CRITICAL, ÷ 2 para DECORATIVE. A demanda de uma imagem é a maior entre as luzes que a usam.
- **Sem pressão**, a versão padrão fica em 512 (comportamento e aparência da fase 2).
- **Sob pressão** (atlas acima de 85% ou uma imagem sem lugar nos últimos 120 quadros), cada imagem desce até a sua
  demanda, nunca abaixo de 256 para CRITICAL. A versão menor é decodificada numa thread de trabalho enquanto a atual
  continua desenhando, e a troca acontece num quadro só (libera, aloca, envia): **nunca há um quadro sem desenho**.
- Uma imagem nova que não acha lugar **entra reduzida** (a própria cadeia de mipmaps deslocada, sem decodificar de
  novo) em vez de cair no fallback.
- **Histerese:** descer depois de 30 quadros seguidos pedindo menos, subir depois de 240, nunca duas trocas em 600
  quadros; subir só se o atlas continuar abaixo de 70% com a versão maior (sem ciclo sobe-desce).
- Máscaras, transparência e cores são preservadas (a versão reduzida é exatamente um nível de mipmap da original);
  quadros de folhas continuam separados (o nível máximo lido acompanha o tamanho do quadro).

No teste em jogo (`/vfxsample luz adaptativa`: 32 PNGs de 512, 16 perto e 16 longe, que não cabem nas 16 células
grandes), o atlas assentou em 17 imagens de 128, 6 de 256 e 9 de 512, nenhuma no fallback, memória fixa em 21,3 MB, e
nenhuma troca nem upload nos 400 ticks seguintes.

#### F7

Além da linha da fase 2, três linhas:

- `limits` — tetos efetivos de luzes e cookies; luzes descartadas sem contribuição; cookies mantidos, acima do
  orçamento, carregando, lendo um só quadro (pressão por pixel); quantas luzes `CRITICAL` estão texturizadas.
- `resolution` — distribuição 128/256/512/1024/2048, imagens reduzidas e se há pressão do atlas, trocas de
  resolução (realocações), imagens que entraram reduzidas, uploads adiados, ocupação dos atlas, MB enviados.
- `per pixel` — tiles ligados, luzes por tile (média e máximo), cookies no tile mais carregado.

Assim cada perda de qualidade tem motivo: **fora da visão** (descartada), **sem contribuição** (dark), **acima do teto de
luzes** (over cap), **acima do teto de cookies** (over budget → fallback), **carregando**, **resolução reduzida**
(pressão do atlas) ou **um só quadro** (pressão por pixel).

#### Laboratório

`/vfxsample luz carga <16|32|64|96|128|192> <mesmo|varios|mista> [espalhado|sobreposto]` monta exatamente esse número
de luzes (instâncias de 16; `mista` = metade convencionais, então 192 = 96 cookies + 96 convencionais; `varios` usa
16 ou 32 PNGs diferentes). `/vfxsample luz adaptativa`, `prioridade`, `runas_atenuacao`, `runas_modos` e
`runas_relevo`: receita 28. A/B do custo por pixel: `/calamidade_client lighttiles off|on`.

#### Por que as runas ficavam fracas abaixo do nível original

Não era a atenuação: é a combinação de projetor + POWER + profundidade. O projetor atenua por `z / profundidade` ao
longo do eixo; com a fonte 6 blocos acima e profundidade 9, o chão recebia `(1 − 6/9)^0,6` ≈ 52%, um bloco abaixo 41%,
três abaixo **zero** (z chega à profundidade). A semântica não mudou; a demo `runas` passou a usar profundidade 14 (71%
no chão, 54% três blocos abaixo), e `runas_atenuacao` mostra lado a lado a profundidade antiga, a nova e `CONSTANT`.
Para uma projeção que deve valer igual em qualquer altura (retícula), use `Attenuation.CONSTANT` ou uma profundidade
bem maior que a distância até o chão mais baixo. ADD depende da cor da superfície (terra escura absorve); EMISSIVE não.

#### Limitações e decisões

- Os tiles são de CPU (16 × 9, máscara de 192 bits por tile) e não um *tiled/clustered lighting* com compute: o motor
  tem um passe de pós-processamento sem compute shaders. Custo: projetar 8 cantos por luz na CPU e enviar 4,6 KB por
  quadro. Em llvmpipe, 64 luzes caíram de ~205–250 ms para ~65–80 ms por quadro (tendência de software, não medida).
- Os tiles não ajudam quando todas as luzes cobrem os mesmos pixels (sobrepostas): aí o custo é real e os tetos e a
  prioridade decidem.
- Uma imagem guarda uma versão no atlas padrão e no máximo uma grande; duas resoluções grandes do mesmo PNG ao mesmo
  tempo continuam fora (fase 2).
- A demanda usa a esfera envolvente, não a área exata projetada; é conservadora (pede mais resolução que o necessário).
- Abaixo de 17 luzes o passe é o laço da fase 2, idêntico pixel a pixel (prévia, 30 cenas).

### Fase 4: coverage first (integridade visual dos perfis)

A filosofia: **a qualidade gráfica decide a fidelidade dos efeitos, não a existência deles.** LOW é a mesma cena com
menos detalhe; BALANCED fica perto do HIGH; HIGH e ULTRA aumentam a fidelidade, sem serem os únicos perfis que mostram a
composição real de uma arena, de um chefe ou de um evento.

#### Por que partes da cena desapareciam

O teste na RTX 4060 (192 luzes em 12 instâncias de 16: LOW mostrava uma ilha de luz, BALANCED uma fração da cena) não
era o teto de luzes nem o de cookies. A perda acontecia **antes** do passe de luzes, em três estágios:

| # | Estágio | O que cortava | Visível no F7 da fase 3? |
|---|---|---|---|
| 1 | `StageScene.frame` → `FrameBudget.select` (teto de **efeitos desenhados**, 3/8/16/32) | instâncias inteiras, com todas as suas luzes | não: o F7 só contava luzes das instâncias já selecionadas ("pedidas") |
| 2 | `LightFrame.collect` lia só `plan.effects()` | as luzes das instâncias cortadas no estágio 1 nunca viravam candidatas | não |
| 3 | `EnginePasses.pay`: o passe de luzes disputava a **vaga comum** de passes (LOW: 1) com feixes e terreno | todas as luzes, quando um feixe pagava primeiro | só como "pass no" |
| 4 | teto de luzes e de cookies (fase 3) | as luzes menos importantes; acima do orçamento, o cookie virava fallback (a runa virava um disco) | sim |
| 5 | seleção por prioridade e contribuição | concentrava o orçamento na região mais próxima da câmera | não |

No arquivo de config do teste real, além disso, o BALANCED tinha `drawn = 6` e `lights = 24`: **padrões dos perfis
provisórios da 0.11.2** (commit `42ca39d`), que a migração da fase 3 não reconhecia (ela só conhecia 8/32/64/64). O LOW
com `drawn = 1` e o ULTRA com `drawn = 64` não são padrões de nenhuma versão: são ajustes do jogador e ficam. Com
`drawn = 1`, o estágio 1 deixava uma instância: as 16 luzes "pedidas" do F7 eram as dela.

#### Como a arquitetura foi corrigida

1. **Faixa de luz desacoplada** (`StageScene.Plan.lit`). Toda instância elegível (dentro do alcance, envelope visível,
   âncora carregada) entrega suas luzes ao passe de luzes, mesmo fora do teto de efeitos desenhados e mesmo com a caixa
   de frustum da instância fora da tela (cada luz tem culling próprio). Uma instância **só de luz** não desenha mais
   nada: nenhum passe de addon, shader de cartão, feixe, malha, volume ou partícula — esses continuam no teto de
   efeitos. Ordem da faixa: as desenhadas (HERO primeiro), depois as outras, HERO primeiro e por peso. Teto de CPU:
   `CoverageBudget.MAX_RESOLVED` (768) luzes resolvidas por quadro; acima disso, as instâncias menos importantes não são
   resolvidas (contadas no F7).
2. **Passe de luzes do motor** (`EnginePasses.Pool.ENGINE`). Como os passes de céu e atmosfera, o passe de luzes sai
   do orçamento de passes de addon; ele já tem orçamento próprio (teto de luzes, teto de cookies, tiles). Um feixe no
   LOW deixa de apagar todas as luzes, e as luzes deixam de tirar a vaga do shader de um efeito.
3. **Distribuição espacial** (`CoverageBudget.select`). Acima do teto, dentro de cada prioridade, cada luz já mantida
   na mesma célula de 8 blocos do mundo divide por 2 o score da próxima candidata dessa célula. A seleção começa pela
   luz mais importante e não empilha o orçamento num canto. As células são fixas no mundo (a câmera andando não as
   reembaralha) e a histerese de 1,5 × continua; `CRITICAL` nunca é trocada por cobertura.
4. **Admissão por densidade** (`CoverageBudget.admit`). O custo real do passe com tiles é **luzes por tile**, não o
   total. Depois do teto, as luzes que sobraram entram, por prioridade, enquanto todos os tiles que alcançam têm menos
   que o limite por tile, até 192 no total. O limite é o maior entre a densidade do perfil (luzes: teto/3, entre 4 e
   64 → 8/21/42/64; cookies: teto/4, entre 2 e 32 → 4/12/24/32) e **o tile mais carregado que o próprio teto já
   aceitou naquele quadro**: a admissão completa as regiões mais vazias da tela e nunca aumenta o pior custo por pixel
   do quadro. Luzes espalhadas voltam; luzes empilhadas não. Histerese temporal: uma luz nova só entra depois de caber
   por 8 quadros seguidos, e uma luz já admitida tolera 25% acima do limite (sem piscar na borda de um tile quando a
   câmera gira). Só vale com os tiles ligados e com 17 luzes ou mais (abaixo disso o pixel percorreria
   todas). O custo total (soma de luzes por tile) cresce, limitado a tiles × limite.
5. **Cookies preservam a forma.** A mesma seleção espalhada e a mesma admissão por densidade decidem quem amostra a
   imagem; uma luz com `Fallback.NONE` (some sem a imagem) vai antes, dentro da sua prioridade.
6. **Migração 3 da config** (`lightCapsVersion` = 3): qualquer limite ainda igual a um padrão anterior do seu perfil
   (`QualityProfile.LEGACY`, de 0.11.2 provisória à fase 3) vai ao padrão atual uma vez; valores escolhidos ficam.
   **Restaurar padrões** de um perfil sem tocar no resto: Atlas → Qualidade → ajuste fino → "Restaurar padrões", ou
   `/calamidade_client quality defaults <low|balanced|high|ultra|all>`.
7. **AUTO com alívio** (`AutoQuality`, `Change.RELIEF`/`RESTORE`): quando o quadro está lento e os extras da cobertura
   estão em uso, o AUTO primeiro desliga a admissão por densidade e lê um quadro só das folhas de cookies NORMAL e
   DECORATIVE, **no mesmo perfil**; só baixa o perfil se continuar lento. O alívio sai pela regra de subida, nunca antes
   de 60 s (dobra a cada volta, até 10 min). Sem extras em uso, o AUTO age como na 0.11.2.

Desligar tudo isso (comportamento da fase 3): config `quality.coverage = false` ou `/calamidade_client coverage off`.

#### O que é automático e o que o addon controla

| Simplificação | Automática? | Controle do addon |
|---|---|---|
| Luz de instância fora do teto de efeitos continua | sim | — |
| Distribuição espacial acima do teto | sim | `Light.Priority` (acima de tudo) |
| Admissão por densidade | sim | — |
| Resolução efetiva do cookie (512 → 128) | sim, sob pressão do atlas | `Cookie.resolution` (pedido), `Priority` (CRITICAL nunca abaixo de 256) |
| Um quadro só da folha (sem mistura) | sob pressão por pixel ou alívio do AUTO, só NORMAL e DECORATIVE | `Priority.IMPORTANT`/`CRITICAL` preservam a animação |
| Fallback sem imagem | último recurso | `Cookie.Fallback.AVERAGE` (permite) ou `NONE` (nunca desenhar sem a forma, e ganha prioridade de cookie) |
| Descartar luz sem contribuição | sim (< 1/512) | — |
| Descartar luz | só acima do teto e sem espaço por tile | `Priority` |

Não foi criada API nova: `Light.Priority` já diz a relevância para o gameplay, `Cookie.Fallback` diz se o fallback é
aceitável, `Cookie.resolution` diz a resolução pedida. Addons antigos ganham a cobertura sem mudar nada. O motor
**nunca** muda modo de composição (`OVERRIDE` continua `OVERRIDE`, `EMISSIVE` continua `EMISSIVE`), raio, forma, área,
intensidade ou cor de uma luz para economizar; a imagem reduzida é um nível de mipmap da original (mesma máscara, cores,
transparência e proporção).

#### Resolução reduzida do passe (avaliada, não implementada)

A RimuLib 1.3.0 encadeia os passes de pós (`FxApi.Frame.pass(programa, uniforms)`, `PostPass(program, setup)`) em
tela cheia, com alvos próprios em ping-pong; não há resolução, alvo ou viewport por passe (conferido com `javap`).
Iluminar em meia resolução exigiria um framebuffer e um programa GL do motor fora da RimuLib, uma cópia da profundidade,
reconstrução guiada por profundidade (bilateral) e uma composição — um segundo pipeline de pós. Antes disso, o ganho
maior e comprovado é não processar luzes que não alcançam o pixel (tiles, densidade). Fica documentado como próximo
passo se a RTX 4060 mostrar o passe de luzes por pixel como gargalo depois da fase 4.

#### Limites que continuam existindo

- 192 luzes por quadro (linhas da textura de dados), 32 por efeito, densidade por tile do perfil, 768 resolvidas.
- Cookies: teto do perfil + densidade; atlas padrão fixo (~21,3 MB).
- Efeitos desenhados, passes de addon, feixes, vértices, raymarch: **sem mudança**. A cobertura não aumenta nenhum
  orçamento de shaders, malhas ou partículas; só a luz das instâncias cortadas continua.
- Instâncias fora do alcance de distribuição ou com âncora não carregada continuam sem luz (contadas como excluídas).

#### F7

F7 agora tem páginas: **F7** abre a página 1 (geral), aperte de novo para a 2 (cobertura e luzes), de novo para a 3
(céu e terreno), de novo para fechar. Linhas longas quebram na largura da tela (qualquer escala de interface) e nada é
desenhado abaixo dela. A página 2 começa com:

- `Coverage first on · instâncias: R residentes · E elegíveis · D desenhadas (teto T) · L só luz · X excluídas`
- `luzes declaradas N: nas desenhadas · nas só luz · nas excluídas (alcance, fade, âncora) · em instâncias fora da tela`
- `passe: C candidatas (de instâncias só luz, acima do teto de CPU) · fora da visão · sem contribuição · pelo teto +
  pela densidade (por tile) · acima do teto · desenhadas`
- `cookies: pelo orçamento + pela densidade · em fallback · distribuição: K de N células do mundo mantidas · alívio do AUTO`
- `limites PERFIL: desenhados · luzes · cookies · feixes · passes (padrões ...) · CUSTOM` — `CUSTOM` aparece quando algum
  limite difere do padrão do perfil, com o comando para restaurar.

Depois vêm as linhas da fase 3 (limites, resolução, por pixel). Leitura: "192 declaradas, 16 candidatas" com
"11 excluídas" é alcance/âncora; com "0 só luz" e coverage off, é o teto de efeitos; "acima do teto" com "0 pela
densidade" é luz empilhada no mesmo tile.

#### Laboratório

`/vfxsample cobertura arena|combate|mista|cinema|estresse <32..192> <grade|anel|aglomerado>|parar` (vfx-sample 1.14.0,
receita 28). Todas as cenas ficam 18 blocos à frente do jogador; a mesma posição e o mesmo olhar repetem a imagem, e F8
alterna os perfis (comparação de LOD). `cinema` tem volume do motor e feixes: no LOW, 3 instâncias desenham tudo e as
outras 5 só a luz. Teste em jogo: `xvfb-run -a ./gradlew testeLuz -Pluz.modo=fase4` (a fase 3 continua em
`-Pluz.modo=fase3`, agora com coverage desligado para provar o caminho antigo). Resultados: `docs/VALIDACAO.md`.

![Arena de 192 luzes nos quatro perfis, fase 3 × fase 4](../luz-previas/fase4-arena-perfis.jpg)

![Caso real (LOW com 1 efeito desenhado), combate, cinema, mista e estresse](../luz-previas/fase4-cenas.jpg)

### Phase 5: final quality budgets (English)

Phase 5 finalizes the light budgets without a new architectural expansion. Everything from phase 4 stays: the
independent light lane, the engine lights pass, the spatial spread, the density admission, the temporal hysteresis,
light priorities, adaptive cookie resolution, tiled lighting and AUTO relief.

#### Budgets

| Profile | Lights | Light cookies | Phase 4 (before) |
|---|---:|---:|---|
| LOW | 32 | 24 | 24 / 16 |
| BALANCED | 80 | 60 | 64 / 48 |
| HIGH | 176 | 132 | 128 / 96 |
| ULTRA | 192 | 192 | 192 / 128 |

- The absolute safety maximum stays 192 lights and 192 cookies (`FrameLimits.MAX_LIGHTS`, `MAX_COOKIES`); the applied
  cookie budget never exceeds the applied light budget. Light and cookie caps are configured independently per profile
  (`quality.<profile>.lights` and `.cookies` in the client config, the Atlas fine-tuning, F7 page 2).
- These are the **requested defaults** after manual testing on an RTX 4060 that was satisfactory. They are not measured
  performance targets for all hardware: formal GPU benchmarks have not been completed or submitted.
- Shader, beam, particle, mesh and raymarching budgets are unchanged.
- **ULTRA:** 192 cookies, as many as lights, so no light loses its image only because the cookie budget is smaller than
  the light budget; cookie resolution up to 2048 (the large atlas of phase 2), colors, shapes and frame interpolation
  are kept. Culling, accessibility, atlas capacity (adaptive resolution 512 → 256 → 128 under pressure) and the safety
  maxima still apply; ULTRA is not an unlimited debugging profile.

#### Config migration (version 4)

`quality.lightCapsVersion` goes to 4. Once per file, every cap still equal to an earlier default of its profile moves to
the current default: the phase 4 defaults (lights 24/64/128 for LOW/BALANCED/HIGH, cookies 16/48/96/128) are now in
`QualityProfile.LEGACY` together with every older default (0.11.2 provisional profiles, phase 3). Any other value was
chosen by the player and stays (for example LOW 20 lights, HIGH 100 cookies, ULTRA 64 cookies). A value a player set
deliberately to a former default cannot be told apart and moves too. "Restore defaults" (Atlas,
`/calamidade_client quality defaults <profile|all>`) applies the phase 5 values.

#### Why combat and mixed kept fewer lights than the arena on LOW

`ScenarioCheck` (pure, part of `checkBudget`) rebuilds the three vfx-sample scenes in front of a camera with the same
geometry (`LaboratorioCobertura`) and runs the client selection (spread under the cap, density admission per tile, then
the cookie budget with its own admission) until it settles:

| Scene | Profile | Lights kept (phase 4 → 5) | Cookies sampled (phase 4 → 5) |
|---|---|---|---|
| arena (192 lights, 84 cookies) | LOW | 28 → 34 | 20 → 28 |
| | BALANCED | 74 → 91 | 58 → 68 |
| | HIGH | 141 → 182 | 84 → 84 |
| | ULTRA | 192 → 192 | 84 → 84 |
| combat (68 lights, 36 cookies) | LOW | 28 → 36 | 16 → 24 |
| | BALANCED | 64 → 68 | 36 → 36 |
| | HIGH, ULTRA | 68 → 68 | 36 → 36 |
| mixed (64 lights, 48 cookies) | LOW | 29 → 34 | 18 → 22 |
| | BALANCED, HIGH, ULTRA | 64 → 64 | 48 → 48 |

The arena keeps a smaller **fraction** of its lights than combat on LOW, yet it looked more complete. The causes:

1. **Light priorities (composition of the scene).** Each arena piece has one large NORMAL rune; the rest is DECORATIVE.
   The cap always keeps the 12 NORMAL runes (one per instance), so every piece keeps its dominant shape. Combat has two
   CRITICAL reticles (4 lights and 4 cookies taken first, as intended) and 64 DECORATIVE lights of equal weight, so the
   remaining 20 (phase 4) decorative lights are spread thinly over the four rings and each ring looks incomplete.
2. **Spatial concentration on screen (tile density).** Combat and mixed sit within about 14 blocks of the scene center,
   so their lights overlap the central tiles. The density admission never raises the busiest tile the cap produced
   (worst tile about 20 lights on LOW), so it could add only 2 to 4 lights. The arena's ring spreads across the screen,
   but its cap-selected lights are just as concentrated in the middle tiles, so it gains little from admission too.
3. **Cookie budget.** Mixed asks for 48 cookies in 64 lights and combat for 36; the LOW cookie cap of 16 (+ a per-tile
   cookie density of 4) left most projections on their fallback. This is what "mixed removes projections" was.

It was not caused by a fault in the CRITICAL handling (every CRITICAL light and cookie is kept in every profile, checked
by `ScenarioCheck`), nor by atlas capacity. No priority was weakened, and no projection shape, color, area or
composition was changed to hide the limits. The fix is the requested budget increase.

#### "Reduced Visual Quality" notice

When the player selects LOW (F8 or the Atlas), or AUTO moves into LOW, the chat shows:

> **Reduced Visual Quality**
> The LOW graphics profile prioritizes performance. Some visual effects, lighting and cinematic sequences may be
> simplified or omitted. For a more complete visual experience, BALANCED or higher is recommended if your hardware
> allows it.

It is a chat message (no screen, no pause, no confirmation; LOW stays usable). `LowQualityNotice` (pure, tested by
`NoticeCheck`) guards against spam: only a transition into LOW notifies (nothing repeats while LOW stays active); manual
selections notify at most once a minute (cycling F8 passes LOW every lap); an AUTO transition notifies only after 30 s
above LOW and 10 minutes since the previous notice, so AUTO oscillating around LOW during a fight stays quiet. Turn it
off with the client config entry `quality.lowQualityWarning` (translation keys `notice.calamidade_awakening.low_quality.*`).

#### Commands

The light and coverage labs have English names since vfx-sample 1.14.1 (`/vfxsample light …`, `/vfxsample coverage
arena|combat|mixed|cinematic|stress <n> <grid|ring|clustered>|stop`); the Portuguese names used in the sections above
(`luz`, `cobertura`, `carga`, `mesmo`, `espalhado`…) remain deprecated aliases. Reference: [COMMANDS.md](../COMMANDS.md).

### Stabilization: light culling against the camera planes

**Symptom.** The default `testLight` check "culling: a light outside the frustum is discarded before the cap" failed
since phase 3 (`[1, 0, 0, 1, …]`: one runes projector requested, none culled, one textured). The scene: `/calamidade
bench 1 vfxsample:luz_runas` while the player looks north (yaw 180, pitch 25) starts the runes 14 blocks ahead at eye
height, the projector source 6 blocks above it; the player then turns south (yaw 0, pitch 25), so the runes are 14
blocks behind the camera.

**Root cause (an engine defect, not an invalid test).** `LightFrame` culled each light by the axis-aligned cube around
its bounding sphere with the vanilla `Frustum.isVisible(AABB)`. That test checks each frustum plane separately against
the most favorable corner of the box, so a large box near the apex of the frustum passes every plane without touching
the view volume. Camera-relative numbers, depth 14 (phase 3): sphere center (0, −1, −14), radius √(7² + 5.5² + 5.5²) =
10.46; the cube corner (±10.46, −11.46, −3.54) lies 1.64 blocks in front of the near plane (forward
(0, −0.423, 0.906)), and other corners satisfy the side planes, so the cube was kept. The sphere itself lies 12.26 −
10.46 = 1.80 blocks behind the camera plane, and a dense grid over the projector's lit box (11 × 11 × 14) has no point in
view: the light reaches no visible surface. With depth 9 (phases 1 and 2) the nearest cube corner was still 1.36 blocks
behind the camera, which is why the check passed then: raising the runes depth to 14 exposed the loose test, it did not
make the scenario wrong. The scenario and its assertion are unchanged.

**Fix.** `LightBudget.sphereVisible` tests the bounding sphere against the left, right, bottom, top and near planes
extracted (Gribb–Hartmann) from this frame's camera-relative view-projection, the same matrix the screen tiles use, plus
a 0.5-block margin (`LightFrame.CULL_SLACK`). A sphere is rejected only when it is wholly outside one plane, so the test
is still conservative; the fog distance test is unchanged. The vanilla cube test remains the fallback when this frame's
matrices did not arrive (another renderer, first frame). Bounding volumes, budgets, coverage, density admission and the
tiled pass did not change: tiles still mark every tile for a sphere they cannot project.

**Checks** (`checkFrustum`): the scene above is culled with depth 9 and 14 and its lit box has no visible point; the
vanilla cube test keeps it at depth 14 (the old false positive) and culls it at depth 9; the same projector in front of
the camera is kept; a projector whose source is above the screen but whose footprint is visible is kept; a 40 × 40
projector around the camera is kept; a sphere crossing the screen edge is kept and one wholly beside it is culled;
4000 random cameras and spheres never cull a sphere with a visible sample point; a 360° yaw sweep never culls the
visible runes projector and enters and leaves the view exactly once (no popping). In game: `testLight` 17/17
(`[1, 1, 0, 0, …]`), `fase3` 19/19, `fase4` 23/23.

### Light API ou GLSL próprio?

| Quero... | Use |
|---|---|
| clarear o mundo em volta de um efeito, com uma forma (círculo de runas, grade, vitral, cáusticas, persiana) | **Light** (+ cookie) — sem shader, no passe único, com orçamento e acessibilidade do motor |
| a luz acompanhar um feixe | `Light.along(feixe)` |
| desenhar algo **no ar** (aura, raio, bolha, holograma flutuante) | partículas, `AddonLayers.world` (malha) ou um passe `post` com GLSL |
| distorcer, recolorir a tela, refração, raymarch | GLSL próprio (`AddonLayers.post`, `calamidade_fx.glsl`) |
| sombras reais, iluminação global, PBR | fora do escopo do motor (a Light não faz sombra; use `SUBTRACT` com cookie para sombras desenhadas) |

**Combinando:** a luz é desenhada antes dos passes de efeito e da atmosfera. Um holograma = malha ou shader para o
objeto + projetor com cookie para a luz que ele joga no chão + partículas para a poeira. Um modelo de chefe = a pose do
osso via `AnchorCapture` + `Light.spot(Point.socket(...)).toward(Point.socketAim(...))`. Partículas não recebem a
Light (só o que está no buffer de profundidade).

### Ciclo de vida: fonte, âncora e dono (0.15)

Toda instância tem três papéis distintos:

| Papel | O que é | Exemplo |
|---|---|---|
| **Fonte** (`EffectSource`) | quem iniciou; conta nos limites por fonte | o chefe (`EffectSource.boss`) |
| **Âncora** | o que a instância segue; posição fixa se não houver | `Placement.at(pos)` = fixa |
| **Dono** (0.15) | de quem a vida da instância depende | o **controlador** do chefe, quando a fonte é `EffectSource.boss` |

Regras desde a 0.15:

1. Quando um controlador de chefe acaba (morte, remoção, descarregamento, `detach`, falhas), **toda instância
   sustentada que ele possuía é solta** (com a saída cinematográfica), mesmo que o handle tenha se perdido —
   inclusive as iniciadas por callbacks (`ctx.start(...)`) que o addon esqueceu de soltar. Instâncias **efêmeras**
   (sem sustain) terminam sozinhas, como sempre: um golpe que sobrevive à morte do chefe continua.
2. Um **vigia** no servidor solta (uma vez, com saída) instâncias sustentadas cuja fonte é um chefe sem controlador
   vivo (log `outlived its boss controller`).
3. Para uma instância **sobreviver de propósito** ao chefe, inicie-a com outra fonte:
   `Placement.at(pos).withSource(EffectSource.script())` ou `WorldEvents.start(...)` no escopo SERVER/DIMENSION.
4. O cliente recebe a cada 5 s (canal `live_v1`) a lista das instâncias que deve mostrar e descarta as outras: um fim
   perdido não deixa mais um céu ou uma luz presos na tela.
5. Várias instâncias do mesmo efeito continuam permitidas (sobreposições, transições): o ID **não** é exclusivo.

#### Diagnóstico de efeitos órfãos

| Comando (operador) | Mostra / faz |
|---|---|
| `/calamidade fx list` | toda instância e todo evento global: número, efeito, escopo (`INSTANCE`, `AREA`), dimensão, **fonte**, **dono** (e se o controlador já acabou), **âncora**, estado (`entrada`, `laço`, `saindo`, `efêmero`), posição e quem a segura (fase do chefe) |
| `/calamidade fx orphans` | só as sustentadas cujo dono acabou |
| `/calamidade fx release <n>` | soltura cinematográfica: a instância toca a saída e acaba |
| `/calamidade fx stop <n>` | encerramento imediato, sem saída |
| `/calamidade fx stopall` | encerra todas as instâncias (não os eventos globais) |
| `/calamidade world list` | eventos globais **e** os eventos de área (`Scope.AREA`), que antes não apareciam |
| F7 | `Sustentados: N em laço · N saindo · N descartados (listas do servidor)` |

Roteiro: `F7` mostra instâncias de mob? → `/calamidade fx list` → veja **dono** e **estado** → `fx release` para a
saída, `fx stop` para cortar. Um dono `(encerrado)` com estado `laço` só existe por alguns segundos (o vigia solta).

#### O caso do eclipse da 0.14

O relato: um eclipse continuou depois de fechar e reabrir o mundo, os comandos globais diziam que não havia eclipse, um
segundo eclipse começou por cima, e nem `/kill @e` apagou o céu. A reprodução automatizada (`testeOrfaos`, Sentinela na
fúria, sair e reabrir, kill, sobreposição, `/kill @e` com respawn) **passou na 0.14.0**: o caminho direto do Sentinela
não deixa órfão. O que a investigação encontrou, e a 0.15 corrige:

- O eclipse do Sentinela é um evento **`Scope.AREA`**, isto é, uma instância comum com fonte de mob; `/calamidade world
  list` só listava eventos SERVER/DIMENSION, por isso dizia "nenhum evento" com o eclipse na tela, e um eclipse global
  podia começar por cima. Com alcance 1024, o eclipse de um chefe **fora de vista** (o controlador volta com o mundo)
  cobre o céu de longe.
- Uma instância sustentada iniciada com a fonte do chefe por qualquer caminho que **não** fosse o handle da fase
  (callbacks, addons como o BossesTesting) nunca era solta: com posição fixa, ela só acabava quando o chunk
  descarregava. O teste novo prova o conserto (soltura pelo dono e pelo vigia).
- O cliente não tinha como se recuperar de um fim perdido; agora a lista `live_v1` corrige em até 5 s.

### Referência rápida

`Light.spot`, `Light.projector`, `Builder.direction/toward/roll/angle/softness/size/cookie/attenuation/blend/
colorRamp/distanceGradient`, `Light.Cookie.of(...).mode/colored/wrap/repeat/sheet/frames/fps/play/blendFrames/scale/
rotation/offset/pixelated/fallback`, `Light.Projection`, `Light.rampColor`. Assinaturas exatas:
[API-REFERENCIA.md](../ai/API-REFERENCIA.md). Receita: [28 — laboratório de luz](../ai/receitas/28-laboratorio-luz.md).
Medições: [VALIDACAO.md](../VALIDACAO.md#015-light-engine).
