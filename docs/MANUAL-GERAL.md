# Manual geral do Calamidade_Awakening 0.16.8

Minecraft Java 1.21.1 · NeoForge 21.1.267 · Java 21 · RimuLib 1.3.0

> Arquivo gerado por `scripts/gerar_manual.py` a partir dos capítulos em `docs/`. Edite os capítulos, não este arquivo.

## Por onde começar

**Para jogar**, instale a RimuLib e o JAR do Calamidade na pasta mods do cliente e do servidor. Pressione N para abrir o Atlas Estelar, um painel holográfico parado no mundo à sua frente (capítulo 2): mire num cartão e ataque para conjurar; as outras abas trazem qualidade, acessibilidade, terreno e diagnóstico. Para o segundo menu, obtenha o Focus com `/give @s calamidade_awakening:focus`, segure-o e pressione H. Veja o capítulo 1.

**Para criar seu primeiro efeito**, comece pelo capítulo 3. Use uma posição fixa para um portal ou uma âncora de entidade para acompanhar um personagem. Para que o efeito cause dano ou outra consequência no mundo, registre um cue (capítulo 4). Para publicar um cartão, adicionar uma câmera ou fornecer um shader pelo JAR do seu mod, siga o capítulo 5. O Sinal de Maré é o exemplo executável de todo esse fluxo.

**Para efeitos no nível de chefe** (uniforms próprios, vários passes por fase, zoom blur, câmera com cortes e travellings), use os ganchos do capítulo 6. Para escrever o roteiro do efeito uma vez só (fases, trilhas e marcadores que servidor, shader e câmera compartilham) e para efeitos ambientes em loop, use a Timeline do capítulo 7. Para mudar o clima da cena (céu, névoa, exposição, tinta e estrelas) sem escrever shader, use a Atmosphere do capítulo 8. Para feixes (lasers, pilares, teias) e para luz que clareia o terreno em volta do efeito, também sem shader, use o Beam e a Light dos capítulos 9 e 10. Para que o efeito principal de uma cena apareça inteiro com dezenas de outros na tela, marque-o como protagonista (HERO, capítulo 11, que também explica para leigos a diferença entre quantos efeitos são desenhados e quanto cada um custa). Para virar efeitos, dispará-los de itens, blocos e mobs e usar o Calamidade a partir de outro mod, veja o capítulo 12. Para crateras, trincheiras, um meteoro que vira bloco real ou uma construção que cai e fica no mundo, use a Terrain API do capítulo 13.

**Para IAs e agentes**, comece por `AGENTS.md` na raiz do repositório e pelo material de `docs/ai/`: referência da API gerada do JAR, guia de GLSL com a biblioteca `calamidade_fx.glsl`, vinte e seis receitas completas (`/vfxsample receita <nome>`, item, blocos e mob do exemplo) e o modelo para usar o Calamidade como dependência (`docs/ai/usar-como-dependencia.md`). `python3 scripts/novo_efeito.py <namespace> <nome>` gera o esqueleto de um efeito novo.

**Para modificar o motor**, consulte os capítulos 14 e 15. O build baixa a RimuLib do CurseForge para `libs/` e confere o SHA-256; ela não é versionada. Na raiz, use `./gradlew build` para compilar e testar, `./gradlew dist` para copiar o JAR para `dist/` e `./gradlew runClient` para abrir o cliente de desenvolvimento. No Windows, use `gradlew.bat`.

**Para medir e validar**, use o capítulo 16 (painel F7, gravação de quadros e `/calamidade bench`) e registre os resultados no capítulo 17.

**Escopo.** As cinco habilidades internas são cosméticas. O motor oferece iluminação visual por materiais e shaders, desde a 0.8 tingimento do céu e névoa por efeito (Atmosphere) e, desde a 0.9, feixes e luz visual sobre o que a câmera vê (Beam e Light) , desde a 0.10, efeitos orientados e gatilhos de item, bloco e mob e, desde a 0.11, edições de terreno (Terrain API) com regras de segurança do servidor e desfazer; a luz da 0.9 não muda o nível de luz da simulação (spawn de mobs, plantas), e substituir o skybox por texturas próprias exige implementação adicional. Consequências de gameplay pertencem aos addons, pelos cues de servidor e pela Terrain API.


1. [Jogar e instalar](#cap1)
2. [Atlas Estelar: o painel holográfico no mundo](#cap2)
3. [API de efeitos e impact frames](#cap3)
4. [Gameplay sincronizado no servidor](#cap4)
5. [Criar addons e publicar cartões](#cap5)
6. [Ganchos avançados: pós-processamento, câmera e início](#cap6)
7. [Timeline: fases, trilhas, marcadores e sustain](#cap7)
8. [Atmosphere: céu, névoa, exposição e tinta](#cap8)
9. [Beam: feixes de luz](#cap9)
10. [Light: luz visual sobre o mundo](#cap10)
11. [Light Engine: cookies, holofotes, projetores e ciclo de vida (experimental)](#cap11)
12. [Trails & Ribbons (0.16.0, experimental)](#cap12)
13. [Emission: shared emissive composition (0.16.1, experimental)](#cap13)
14. [Celestial: independent sun and moon overrides (0.16.1, experimental)](#cap14)
15. [Impact & Distortion (0.16.3, experimental)](#cap15)
16. [Material & Emission (0.16.4, experimental)](#cap16)
17. [Advanced Beam & Trail (0.16.5, experimental)](#cap17)
18. [Prioridade protagonista e orçamento por quadro](#cap18)
19. [Integração com outros mods: orientação, fontes, limites e gatilhos](#cap19)
20. [Terrain API: destruição, crateras e objetos que viram blocos reais](#cap20)
21. [Advanced Terrain (0.16.6, experimental)](#cap21)
22. [Decal & Surface FX (0.16.7, experimental)](#cap22)
23. [Particle Engine (0.16.8, experimental)](#cap23)
24. [Céu fantástico, eventos globais e céu por dimensão](#cap24)
25. [Chefes: Boss API, BossBar e Rig Anchors](#cap25)
26. [Arquitetura do motor](#cap26)
27. [Criar habilidades dentro do motor](#cap27)
28. [Testes em GPU real e multiplayer](#cap28)
29. [Validação, medições e limites](#cap29)
30. [Histórico e evolução prevista](#cap30)

Leitura complementar, fora do manual: [estudo técnico da integração da SA Series](ESTUDO-SA-SERIES.md).

<a id="cap1"></a>

## 1. Jogar e instalar

Motor modular de efeitos visuais para Minecraft Java 1.21.1, NeoForge 21.1.x e Java 21. A versão 0.12.0 usa RimuLib 1.3.0. As cinco habilidades internas são cosméticas; consequências no mundo (dano, empurrão) vêm de addons que usam os cues de servidor e, desde a 0.11.0, crateras e estruturas que caem pela Terrain API (que respeita as regras de terreno da config do servidor, desde a 0.11.1 também claims de mods de proteção, a borda do mundo, a proteção de spawn e o modo aventura, e se desfaz com `/calamidade terrain undo`).

### Instalação

Coloque o JAR `dist/calamidade_awakening-0.12.0.jar` e a RimuLib 1.3.0 para NeoForge na pasta mods. Baixe a RimuLib do [CurseForge](https://www.curseforge.com/minecraft/mc-mods/rimulib/files/9676532) (`rimulib-1.3.0-neoforge.jar`); ela não fica no repositório nem nos releases do GitHub, que trazem só os JARs do Calamidade e do exemplo. Use as mesmas versões no servidor e em todos os clientes (a 0.10.0 mudou o pacote de início de efeito para `event_v2` a 0.11.0 criou o `terrain_v1` e a 0.12.0 o `world_event_v1`, o `world_end_v1` e o `sky_profile_v1`; versões diferentes simplesmente não trocam efeitos ou o terreno). Substitua o JAR da versão anterior; o namespace, o item e as teclas da 0.1.2 em diante continuam compatíveis. Para obter o Focus, use `/give @s calamidade_awakening:focus`. Teclas personalizadas são reatribuídas em Controles.

A interface usa inglês como padrão e tem tradução para português do Brasil pela opção de idioma do Minecraft.

| Tecla padrão | Ação |
|---|---|
| N | Abrir ou fechar o Atlas Estelar |
| B | Trazer o Atlas aberto para a frente da mira |
| Alt esquerdo (segurar) | Apontar no Atlas com o cursor |
| K | Pulso Prismático |
| U | Florescência Cristalina |
| I | Vitrais do Horizonte |
| V | Convergência da Aurora |
| Y | Núcleo do Horizonte |
| O | Interromper a câmera cinematográfica |
| F7 | Painel de diagnóstico |
| F8 | Qualidade: AUTO, LOW, BALANCED, HIGH, ULTRA |

Se a Convergência da Aurora ainda estiver em L depois de atualizar, reatribua para V em Controles. L abre a tela de Progressos do Minecraft.

### Atlas Estelar

Abra o **Atlas Estelar** pelo menu de pausa ou pressione **N** durante o jogo: um astrolábio de placas aparece parado no mundo, à sua frente, e você continua andando e olhando em volta. Mire em um cartão e pressione **Atacar** para conjurar a habilidade pelo servidor; **Usar item** ou a roda passam à próxima página quando há addons. Clicar numa placa nunca ataca nem quebra o que está atrás dela. As abas Qualidade, Acessibilidade, Terreno e Diagnóstico ficam no arco de cima. O Atlas fecha depois da escolha, na troca de dimensão, na morte ou a mais de 24 blocos. Capítulo completo: [ATLAS-0.11.2.md](ATLAS-0.11.2.md).

**Céu e eventos globais (0.12.0):** addons podem pintar o céu (buracos negros, portais, eclipses, luas gigantes, auroras, raios ao longe) e iniciar eventos que todo o servidor vê, em qualquer dimensão — como o eclipse do exemplo (`/vfxsample evento eclipse start`). `/calamidade world list` mostra os eventos; F7 mostra "Céu" e "Eventos globais". Uma dimensão de mod pode ter céu próprio: o jogo pergunta uma vez sobre "ajustes experimentais" ao abrir o mundo (é a dimensão por datapack). Veja CEU-0.12.md.

**Qualidade (0.11.2):** o padrão é **AUTO**, que escolhe entre LOW, BALANCED, HIGH e ULTRA pelo tempo de quadro e nunca troca durante um efeito protagonista. F8 força um perfil; F7 mostra o perfil e o motivo da última troca. Veja PRIORIDADE-0.9.md.

### Habilidades internas

**Núcleo do Horizonte** dura dez segundos. Quatro lâminas curvas se reúnem acima do alvo, estreitam-se numa fenda e liberam uma onda violeta e branca pelas superfícies visíveis próximas. A onda usa distância 3D, então chega mais tarde a blocos elevados. Quatro sons posicionais marcam reunião, tensão, ruptura e eco. A câmera segura o enquadramento durante o impacto; pressione O para voltar à sua visão.

**Pulso Prismático** libera o primeiro pulso cerca de quatro ticks depois da conjuração. Com 38 ticks de apresentação e 48 de recarga, é a alternativa rápida ao Núcleo do Horizonte.

A recarga é contada por habilidade: conjurar o Núcleo do Horizonte não impede o Pulso Prismático.

### Acessibilidade

Em **Mods → Calamidade_Awakening → Configurar** (ou no arquivo `config/calamidade_awakening-client.toml`):

- **Intensidade dos efeitos de tela** (0 a 1): reduz bloom, clarões, contraste e dessaturação deste mod e de todos os addons. 0 desliga.
- **Tremor de tela**: liga ou desliga o tremor.

A opção do Minecraft "Ocultar clarões de relâmpago" também desliga os clarões dos impact frames.

### Focus

Segurando o Foco Awakening, a tecla **H** abre o menu de habilidades da RimuLib. Escolha uma habilidade, feche o menu e use o Focus com o botão direito. Habilidades de addons aparecem no mesmo menu, com arte, descrição e, quando o addon define, controle de potência.

### Ferramentas de teste

**F7** mostra a GPU em uso, FPS, tempo de quadro (mediana e percentil 95), eventos ativos e o custo do quadro. `/calamidade_client record 30` grava 30 segundos em `calamidade_bench/` na pasta do jogo. Com permissão de comandos, `/calamidade bench 6` cria seis Núcleos do Horizonte à sua frente e `/calamidade bench stop` os encerra. O roteiro completo está no capítulo de testes em GPU real e multiplayer.

### Desenvolvimento

O build baixa a RimuLib do CurseForge para `libs/` e confere o SHA-256 (task `rimulib`, veja `libs/README.md`); o JAR nunca é versionado. Com o JDK 21, `./gradlew build` compila e roda os testes de orçamento; `./gradlew dist` copia o JAR para `dist/`; `./gradlew runClient` abre o cliente de desenvolvimento e `./gradlew runServer` o servidor dedicado. No Windows, use `gradlew.bat`.

<a id="cap2"></a>

## 2. Atlas Estelar: o painel holográfico no mundo

O Atlas Estelar é o único painel holográfico do Calamidade. Desde a 0.11.2 ele é um conjunto de placas **paradas no mundo**, à frente de onde você olhava quando o abriu. Você continua andando, pulando e olhando em volta: não há tela por cima do jogo nem controle travado. Dá para dar a volta nas placas, vê-las de lado e por trás, e virar de costas.

![Atlas Estelar, aba Habilidades](gameplay/atlas-habilidades-0112.jpg)

### Abrir, fechar e trazer de volta

| Ação | Como |
|---|---|
| Abrir ou fechar | **N** (ou o botão "Atlas Estelar" no menu de pausa) |
| Trazer para a frente da mira | **B** (Recall) |
| Apontar com o cursor do mouse | segurar **Alt esquerdo** (a câmera para, WASD continua) |
| Escolher, clicar, arrastar | mirar e **Atacar** (botão esquerdo) ou **Usar** (botão direito) |
| Rolar | roda do mouse com a mira numa placa |

As teclas mudam em Controles → Calamidade_Awakening. O Atlas escolhe sozinho uma posição que não entre em paredes: aproxima as placas quando há uma parede na frente e gira o arco para o lado livre; num espaço muito apertado avisa e usa a menor distância.

Ele **fecha na hora** na morte, no renascimento, na troca de dimensão, no logout, no modo espectador e quando um menu da RimuLib abre; **some com a animação** com N, logo depois de conjurar e quando você se afasta mais de 24 blocos. Fica visível (sem responder) com inventário, chat e pausa abertos, e se esconde sem fechar durante uma câmera cinematográfica e com F1.

### Clique sem atacar o que está atrás

O clique é da placa só quando a mira acerta a face da frente dela, a até 6 blocos, e **mais perto** que o bloco ou mob que o jogo escolheria. Então:

- clicar numa placa nunca ataca, minera, coloca bloco nem usa o item da mão, mesmo com um mob ou bloco logo atrás, mesmo no criativo;
- um bloco ou mob **na frente** da placa continua sendo do mundo;
- o dono de cada botão é decidido no aperto e vale até soltar: segurar o clique numa placa e virar para um bloco não minera; uma mineração que começou no mundo para quando a mira passa por uma placa e volta quando sai;
- a roda só é da placa com a mira nela (fora das placas, troca o slot da barra); as teclas 1–9 nunca são capturadas.

### Visual: o astrolábio

![Aba Qualidade](gameplay/atlas-qualidade-0112.jpg)

Um anel de latão com marcas de grau, um anel interno verde-petróleo e um pequeno anel central ficam atrás dos cartões; os cartões ficam em órbita, as abas inclinadas ao longo do arco de cima e linhas de constelação tracejadas ligam os cartões. Estrelas marcam os cantos de cada placa e poeira estelar em várias profundidades dá paralaxe de verdade, porque as placas estão no mundo. Na abertura, as estrelas se acendem, o anel cresce do centro, as linhas se desenham e os cartões se formam a partir das estrelas; no fechamento, o caminho inverso. Todo texto é medido e cortado com reticências para nunca sair do cartão.

### Abas

| Aba | O que tem |
|---|---|
| **Habilidades** | Os cinco cartões do motor e uma página por addon (namespace), até cinco cartões cada. Atacar num cartão conjura pelo servidor (que confere a recarga); usar passa à próxima página; roda nos cartões troca a página. |
| **Qualidade** | AUTO, LOW, BALANCED, HIGH e ULTRA com o motivo da última troca do AUTO; sliders dos seis limites de cada perfil (desenhados, passes, passes HERO, HERO desenhados, feixes, luzes) com os máximos de segurança, FPS alvo do AUTO e "Restaurar padrões"; tabela dos limites de todos os perfis. |
| **Acessibilidade** | Intensidade dos efeitos de tela, tremor, efeitos de movimento, névoa da atmosfera pela névoa do jogo e a opção do jogo "ocultar clarões". |
| **Terreno** | Só leitura: se a destruição está ligada, nesta dimensão, volume, blocos por tick, dimensões, block entities, mobGriefing, desfazer, estrutura, evento de explosão e proteção de spawn. Vem da config do servidor, que o NeoForge sincroniza ao entrar; mudar exige o servidor. |
| **Diagnóstico** | As linhas do F7 ao vivo, o gráfico do tempo de quadro (últimos 240 quadros, guias de 60 e 30 FPS), bench 6/24/60 e parar (com permissão 2 no servidor) e gravação de 8 s com mediana e p95 no próprio painel (o CSV vai para `calamidade_bench/`). |

Os valores mudam na hora e ficam gravados em `calamidade_awakening-client.toml`. Os comandos de servidor continuam pedindo permissão no servidor.

### Para addons

Nada muda para quem publica cartões: `Addons.publish` e a arte em `textures/gui/sprites/skill/focus/addon/<ns>/<id>.png` (proporção 2:1) continuam valendo (capítulo de addons). O título do cartão vem do `titleKey`, a linha de baixo do `tier` e a recarga do `cooldown`.

### Engenharia

O código está em `client/holo` (`AtlasWorld`, `AtlasInput`, `Atlas`, `HoloPanel`, `HoloSurface`, `HoloZone`, `HoloGl`) e as partes puras em `api/holo` (`HoloGeometry`, `HoloPlacement`, `HoloInputArbiter`, testadas no `checkBudget`).

- **Um só espaço:** o Atlas é uma prancha de 640 × 360 unidades que vira mundo por uma matriz (`HoloGeometry.layoutToWorld`): o olho da prancha é a posição dos olhos na abertura e a frente aponta para o yaw dela. Desenho, mira, clique, arrasto e roda usam as matrizes congeladas do mesmo quadro.
- **Quadro:** em `RenderFrameEvent.Pre`, animação, hover e o conteúdo de cada placa desenhado num framebuffer próprio (reaproveitado, com mipmap; placas fora da vista não são redesenhadas). Em `RenderLevelStageEvent` AFTER_LEVEL, a passada 3D com a projeção da câmera real e teste de profundidade contra o cenário, sem gravar nem limpar o depth buffer (parede na frente esconde a placa). `HoloGl.end` devolve projeção, model-view, máscara e função de profundidade, cull, mistura, névoa e cor do shader.
- **Entrada:** `InputEvent.MouseButton.Pre` (antes do vanilla: cancelado, o ataque e o uso nem descem), `MouseScrollingEvent` e `InteractionKeyMappingTriggered` (rede de segurança e ações presas ao teclado), com o dono de cada botão em `HoloInputArbiter`.

**Origem:** a engenharia das placas foi adaptada do menu holográfico da tecla K do RespectCraft (mesmo autor, que autorizou copiar e adaptar; handoffs 4.8.1, 4.8.4-A e 4.8.4-B do repositório `Juann027/MineModding_01`). O código vive no Calamidade, no namespace dele, sem importar nada do RespectCraft; o Calamidade não depende do RespectCraft. O visual e as abas são originais.

### Testes

`xvfb-run -a ./gradlew testeAtlas` (depois de `./gradlew testeJogo`, que cria o mundo, e do build do vfx-sample): placas paradas enquanto o jogador anda, as cinco abas, clique em aba com pedra atrás no criativo (pedra intacta), clique direito com tábuas (nada colocado), roda (página muda, barra não), Recall, clique em cartão com vaca atrás (sem dano, habilidade conjurada, Atlas fecha), controle sem o Atlas (o mesmo clique quebra a pedra), fechamento por distância, dimensão e morte. Roteiro manual: TESTE-REAL.md, parte 9.

<a id="cap3"></a>

## 3. API de efeitos e impact frames

Este documento descreve a API introduzida na 0.3, que continua válida na 0.10.0. Para o exemplo incluído no pacote atual, caminhos de instalação e publicação de cartões, abra [Addons 0.4](ADDONS-0.4.md).

Para Minecraft Java 1.21.1, NeoForge 21.1.x e Java 21. A interface pública desta versão é `dev.calamidade_awakening.api.v1.Effects` e seus tipos internos. O pacote contém um JAR de motor e conteúdo. O consumidor instala seu próprio JAR junto dele e da RimuLib 1.3.0 em ambos os lados.

### Primeira integração

O projeto Gradle independente em [examples/vfx-sample](../examples/vfx-sample/) já contém o código e os recursos deste exercício. Na raiz, `./gradlew dist` baixa a RimuLib para `libs/` (conferida por SHA-256) e gera o JAR do Calamidade em `dist/`, que o exemplo usa. Execute:

```sh
./gradlew -p examples/vfx-sample build
./gradlew -p examples/vfx-sample runClient
```

No Windows use `gradlew.bat`. O primeiro build precisa baixar os artefatos de desenvolvimento do NeoForge. Para testar sem compilar, gere o consumidor com `./gradlew -p examples/vfx-sample build`; o JAR `vfx-sample-1.6.0.jar` fica em `examples/vfx-sample/build/libs/`. Também é possível instalar o JAR produzido em `examples/vfx-sample/build/libs/` em um perfil NeoForge com os dois mods. Em um mundo com comandos habilitados:

1. Use `/vfxsample at`. O sinal aparece quatro blocos à frente. Ande para ver que ele fica parado.
2. Use `/vfxsample follow`. O exemplo encerra o sinal anterior e cria um novo na sua entidade. Use F5 e caminhe para ver o movimento.
3. Use `/vfxsample stop` durante os seis segundos do efeito. A emissão e a geometria cessam; partículas já emitidas completam a própria vida.

Para usar em outro repositório, use o modelo de [docs/ai/usar-como-dependencia.md](ai/usar-como-dependencia.md) (o JAR vem do release do GitHub, conferido por SHA-256, sem Maven) e leve a dependência de calamidade_awakening do neoforge.mods.toml para o manifesto do seu mod. O exemplo atual declara o intervalo [0.10.0,0.11.0). Desde a 0.10.0, `Effects.start` e `Effects.follow` também aceitam orientação e uma `Placement` ([INTEGRACAO-0.10.md](INTEGRACAO-0.10.md)). As chamadas desta página existem desde a 0.3.0. O mod de exemplo é opcional.

![Sinal do mod consumidor antes do impacto](gameplay/vfxsample-signal.png)

A captura mostra o efeito de posição fixa antes do tick 40. Para comparar com o instante do impacto, observe a cor da grama e do céu no segundo 2.

### Onde registrar e onde executar

Registre a definição no construtor comum do mod, com o mesmo ID e os mesmos parâmetros em cliente e servidor. O ID é transmitido como namespace e caminho. A ordem de carregamento de dois consumidores não determina o ID na rede. Reserve um nome do seu próprio namespace para cada efeito.

```java
var signal = ResourceLocation.fromNamespaceAndPath("vfxsample", "signal");
Effects.register(signal, new Effects.Definition(120, 2.0, 0xff65e8c9,
    Effects.Shape.RINGS, Effects.Material.CRYSTAL,
    ResourceLocation.withDefaultNamespace("end_rod"), signal));
```

O primeiro ID opcional é um SimpleParticleType registrado. O segundo é uma entrada de sounds.json do cliente. O exemplo inclui assets/vfxsample/sounds.json e sounds/signal.ogg. Passe null em cada posição que deseja omitir. O som toca na posição de abertura para quem recebe o evento no início. Cada cliente emite uma partícula a cada quatro ticks na âncora; o Minecraft aplica as opções locais de partículas. O motor usa triângulos e composição próprios para a geometria e o material.

### Referência de execução

| Chamada | Resultado |
|---|---|
| Effects.register(id, definition) | Registra uma definição comum. ID duplicado ou namespace reservado do Calamidade gera erro. |
| Effects.start(id, serverLevel, position) | Abre uma instância fixa. Posição em blocos, em coordenadas absolutas do mundo. |
| Effects.follow(id, entity, offset) | Acompanha a posição interpolada dos pés da entidade. Offset em blocos nos eixos do mundo, independente da rotação. |
| Effects.start(id, serverPlayer, position) | Âncora fixa com identificação do conjurador. Para efeitos internos com filme configurado, o conjurador pode receber a câmera. |
| handle.stop() | Encerra a instância para os observadores. Retorna true ao encerrar e false se já terminou. |

Execute start, follow e stop na thread do servidor. Em callbacks assíncronos, despache primeiro com server.execute. Um ID desconhecido ou coordenadas não finitas geram IllegalArgumentException. As operações de início retornam Optional.empty() se a capacidade for atingida ou a âncora inicial estiver indisponível. Valide permissão, alcance, custos e recarga no mod que solicita o efeito. Para dano ou outra consequência sincronizada com o visual, registre um cue (capítulo de gameplay). Não envie posições ou IDs arbitrários de clientes diretamente para a API.

O servidor mantém até 64 instâncias. O cliente recebe inícios dentro do alcance da definição (128 blocos por padrão, configurável de 16 a 1024 com `withRange`) e usa o tempo original do evento ao entrar ou voltar à área. O cliente depende de rastrear a entidade para renderizar uma âncora móvel. Na troca de dimensão, o cliente limpa o estado local. A remoção ou transferência da entidade encerra aquela instância no servidor. A âncora fixa termina se o chunk for descarregado. O motor não mantém chunks carregados e as instâncias não são salvas entre sessões.

### Convenções visuais e limites

- Duração de 1 a 12000 ticks (10 minutos; até a 0.6.1 o limite era 1200). A 20 ticks/s, 120 ticks equivalem a seis segundos. Para efeitos ambientes, use uma duração longa e encerre com `stop()`. Acima de 1200 ticks, a entrada e a saída automáticas ficam fixas em 168 e 336 ticks em vez de proporcionais. Raio finito maior que zero e até 512 blocos.
- Alcance de distribuição de 16 a 1024 blocos: `new Definition(...).withRange(600)`. O efeito só pinta o que cada cliente renderizou; além da distância de renderização do jogador, só existem pixels de céu, então alcances grandes servem principalmente a efeitos no céu. A extensão visível depende do estilo.
- Cor em ARGB. O matiz afeta a geometria; os materiais volumétricos têm paletas próprias. A intensidade sobe e decai pela curva do motor.
- Geometrias disponíveis: NONE, RINGS, PRISM, ORBIT e NEXUS. Materiais: NONE, CRYSTAL, VEIL, LENS e NEBULA. Combine geometria e material separadamente. Os cinco efeitos jogáveis continuam acessíveis pelo Atlas; registrar um efeito externo não cria um cartão.
- LOW, BALANCED e HIGH selecionam até 3/6/12 sinais de geometria e 1/2/4 volumes por quadro. O servidor continua avançando o relógio quando o cliente omite uma camada. O filtro de distância e o orçamento por quadro não substituem o controle de quantidade de instâncias do consumidor.
- A iluminação de superfície é visual. Os efeitos não alteram níveis de luz dos blocos, IA, dano ou terreno. A interrupção impede novas emissões, mas um som de abertura já iniciado segue a duração de seu clipe.
- A versão 0.3 oferece materiais prontos e recursos de partículas e áudio do consumidor. Shaders GLSL arbitrários por namespace, modelos e ossos de Blockbench, skyboxes empilháveis, curvas de câmera externas e efeitos persistentes sem prazo ainda exigem evolução da API.

### Atualização a partir de 0.2.0

Substitua o JAR em cliente e servidor juntos. O formato de sincronização de efeitos mudou para incluir entidade e offset e passou a incluir uma mensagem de encerramento. O ID do mod, as teclas e o item Focus continuam compatíveis. Registros externos ficam fora do catálogo interno de habilidades e usam o mesmo agendador que os efeitos jogáveis.

### Como marcar o impacto de uma explosão

Escolha o tick do contato no relógio da habilidade. No projeto de exemplo, execute `/vfxsample at` e observe o segundo 2. O anel mantém sua cor durante a formação; no tick 40 começa uma breve perda de saturação com aumento de contraste. O trecho compilável está em Sample.java.

```java
var cue = new Effects.Impact(40, 3, .75f, Effects.ImpactStyle.MONOCHROME);
var definition = new Effects.Definition(120, 2, 0xff65e8c9,
    Effects.Shape.RINGS, Effects.Material.CRYSTAL, null, null, cue);
Effects.register(ResourceLocation.fromNamespaceAndPath("meumod", "explosao"), definition);
```

- **Tick e duração.** O primeiro número é o tick de início; o segundo é a duração, entre 1 e 20 ticks. Três ticks duram cerca de 150 ms a 20 ticks/s. O número de quadros mostrados depende do FPS. O pico ocorre no início e decai linearmente. A janela inteira precisa caber na duração do efeito.
- **Estilo.** MONOCHROME remove parte da saturação e aumenta o contraste do quadro. TINTED_FLASH ilumina a tela com o RGB da definição. Para um clarão discreto, experimente TINTED_FLASH com força 0.2f por dois ticks. A força aceita valores maiores que zero até 1.
- **Composição.** A distância reduz o impacto até zero a 64 blocos. A visibilidade e o orçamento do cliente também contam. Entre sinais simultâneos do mesmo estilo, prevalece o mais forte. Uma entrada tardia usa o relógio original e não repete um impacto passado.
- **Preferência do jogador.** Em Opções → Acessibilidade, habilitar a opção de ocultar clarões de relâmpago desativa os acentos de tela do Calamidade, inclusive o monocromático. Partículas, brilho das malhas e iluminação de superfícies continuam visíveis. Use também forma, movimento e som para comunicar o contato.
- **Dica de autoria.** Teste primeiro a geometria sem o acento e depois compare as duas versões no mesmo local. A definição de sete argumentos continua disponível e usa o acento suave padrão do motor. A versão com Impact substitui esse acento pela janela escolhida.

<a id="cap4"></a>

## 4. Gameplay sincronizado no servidor

O motor continua cosmético: ele não altera vida, blocos ou IA por conta própria. A partir da 0.5.0, um addon pode agendar **cues**: funções que rodam no servidor quando o relógio de uma instância chega a um tick. É o lugar certo para dano, empurrão, efeitos de poção, quebra de blocos ou custo de mana, porque o cue usa o mesmo relógio que o cliente usa para desenhar. O golpe acontece no quadro em que o jogador vê o contato.

### Registro

Registre o efeito e depois os cues, no construtor comum do mod:

```java
var golpe = ResourceLocation.fromNamespaceAndPath("meumod", "golpe");
Effects.register(golpe, new Effects.Definition(80, 4, 0xffffb050,
    Effects.Shape.RINGS, Effects.Material.LENS, null, null,
    new Effects.Impact(30, 3, .8f, Effects.ImpactStyle.TINTED_FLASH)));

// Mesmo tick do impact frame (30).
Effects.onImpact(golpe, ctx -> {
    var fonte = ctx.caster() == null ? ctx.level().damageSources().magic()
        : ctx.level().damageSources().indirectMagic(ctx.caster(), ctx.caster());
    for (var alvo : ctx.living(4)) alvo.hurt(fonte, 6);
});

// Qualquer outro tick, de 0 até a duração menos 1.
Effects.cue(golpe, 0, ctx -> ctx.level().playSound(null, BlockPos.containing(ctx.center()),
    SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 1f, 1f));
```

| Chamada | Resultado |
|---|---|
| Effects.cue(id, tick, cue) | Agenda o cue no tick indicado de toda instância desse efeito. Vários cues por efeito e por tick são permitidos e rodam na ordem de registro. |
| Effects.onImpact(id, cue) | Atalho para o tick do Impact da definição. Gera erro se a definição não tiver Impact. |
| ctx.level(), ctx.center() | Mundo e centro atual. Para instâncias presas a uma entidade, o centro já inclui o offset. |
| ctx.caster() | Jogador que conjurou, ou null quando o efeito foi iniciado sem jogador ou o jogador saiu. |
| ctx.anchor() | Entidade âncora de Effects.follow, ou null. |
| ctx.living(raio) | Entidades vivas cujo centro está dentro do raio, sem o conjurador e sem a âncora. Raio até 128. |
| ctx.tick(), ctx.seed() | Tick agendado e seed da instância (a mesma que o cliente usa no visual). |
| ctx.handle() | Handle da própria instância. `ctx.handle().stop()` encerra o efeito, por exemplo quando o alvo morre. `ctx.handle().release()` libera um efeito com sustain (0.7.0). |
| Effects.cue(id, "marcador", cue) | 0.7.0: cue no tick de um marcador da Timeline do efeito. Registre a timeline antes (capítulo da Timeline). |
| ctx.timeline(), ctx.localAge(), ctx.age() | 0.7.0: timeline do efeito (null sem timeline), idade local (igual ao tick) e idade real da instância. |

### Regras

- Registre somente efeitos do seu namespace. Os cinco efeitos internos não aceitam cues.
- O cue roda na thread do servidor, uma vez por instância e por tick agendado, mesmo se o servidor atrasar alguns ticks.
- Instâncias encerradas por `stop()`, perda da âncora ou descarregamento do chunk não executam os cues seguintes, nem os que estavam agendados para o mesmo tick depois do cue que chamou `stop()`.
- Uma exceção no cue é registrada no log e não derruba o efeito nem os outros cues.
- Valide permissões, PvP, proteção de terreno e custos dentro do cue ou no callback de conjuração. O motor não sabe quem pode ferir quem.
- Para chefes, combine `Effects.follow(id, chefe, offset)` com cues: o centro acompanha o chefe e o golpe acontece onde ele está naquele tick.

O Sinal de Maré do exemplo agenda o cue no marcador `impacto` da timeline (tick 40, o mesmo do impact frame) para causar 2 corações de dano e empurrar as criaturas a até três blocos. Com timeline, os ticks dos cues são locais: dentro de um loop de sustain, um cue roda a cada volta (veja TIMELINE-0.7.md). O código está em `examples/vfx-sample/src/main/java/example/vfxsample/Sample.java`.

<a id="cap5"></a>

## 5. Criar addons e publicar cartões

O projeto independente em [examples/vfx-sample](../examples/vfx-sample/) implementa o **Sinal de Maré**. Use-o como ponto de partida. O jogador pode descobrir o cartão no Atlas, ajustar a potência no Focus e acompanhar uma execução com câmera, malha, shader de superfície, partículas, som e HUD. O motor e o addon têm JARs e namespaces próprios.

### Teste de cinco minutos

1. Em Minecraft Java 1.21.1 com NeoForge, instale RimuLib 1.3.0 e o JAR 0.9.0 da pasta dist (gerado por `./gradlew dist`). Para experimentar o addon, acrescente o vfx-sample-1.6.0.jar gerado por `./gradlew -p examples/vfx-sample build` em examples/vfx-sample/build/libs. No multiplayer, instale as mesmas versões no servidor e nos clientes.
2. Pressione **N** olhando para um espaço livre. A página inicial contém as cinco habilidades internas. Use o botão **Usar item** (direito por padrão) para passar às páginas dos addons. Mire no Sinal de Maré e pressione **Atacar** (esquerdo por padrão). A tecla O interrompe a câmera.
3. Para o menu compartilhado, obtenha o Focus com `/give @s calamidade_awakening:focus`, segure-o e pressione **H**. Selecione o Sinal de Maré. Sua linha tem descrição, arte e controle de potência. O painel do addon explica o parâmetro. Aumentar a potência eleva o ponto da conjuração seguinte. Feche o menu, mire e use o Focus com o botão direito para conjurar a habilidade selecionada. A recarga do cartão é de 130 ticks. No tick 40, o impacto causa dano leve e empurra as criaturas a até três blocos (veja o capítulo de gameplay).
4. Os comandos `/vfxsample at`, `follow` e `stop` continuam disponíveis com permissão de comandos. Eles exercitam as instâncias diretamente. Para testar recarga, seleção do item e callback de conjuração, use o cartão.
5. Para recompilar o addon na raiz extraída, execute `./gradlew dist` (baixa a RimuLib para libs/, conferida por SHA-256) e depois `./gradlew -p examples/vfx-sample build` com Java 21. No Windows, use gradlew.bat. O exemplo compila contra o JAR em dist e declara sua dependência em META-INF/neoforge.mods.toml.

### Registro comum

O construtor do seu mod chama Effects.register para cada efeito. Addons.publish torna a definição selecionável. Essa segunda chamada é opcional: efeitos ambientais, fases internas de uma sequência e efeitos que dependem de lógica de um boss podem continuar privados ao fluxo de conjuração do seu mod.

```java
Addons.resources("meuaddon", MeuAddon.class);
var id = ResourceLocation.fromNamespaceAndPath("meuaddon", "onda");
Effects.register(id, new Effects.Definition(120, 4, 0xff65e8c9,
    Effects.Shape.RINGS, Effects.Material.CRYSTAL, null, null));
var card = new Addons.Card("ability.meuaddon.onda", "Wave", "TIDE", 140, null, List.of());
Addons.publish(id, card);
```

Addons.resources associa o namespace à classe do seu mod para que o carregador de shaders encontre o JAR correto. Isso é necessário para um shader empacotado em um módulo Java separado.

Use o mesmo registro nos dois lados, durante a construção do mod. O cadastro é fechado no registro de itens, antes da criação das teclas da RimuLib. O Atlas agrupa por namespace, ordena as entradas e cria páginas com até cinco cartões. IDs iguais em namespaces diferentes têm cartões independentes. O motor inclui as entradas no conjunto de habilidades do Focus em uma única etapa, depois que os addons terminam seus construtores.

### Arquivos que o addon fornece

| Recurso no JAR do addon | Uso |
|---|---|
| assets/calamidade_awakening/textures/gui/sprites/skill/focus/addon/meuaddon/onda.png | Arte compartilhada pelo Focus e pelo Atlas. Use PNG RGBA, proporção 2:1. O exemplo tem 64 × 32 pixels. O caminho inclui o namespace do autor para evitar colisão. |
| assets/meuaddon/lang/en_us.json e pt_br.json | Registre ability.meuaddon.onda para o título, skill.calamidade_awakening.focus.addon/meuaddon/onda.desc para a descrição e key.calamidade_awakening.focus.addon/meuaddon/onda para o controle. |
| assets/meuaddon/shaders/fx/onda.fsh | Passe opcional. Informe meuaddon:onda no campo shader do cartão. |
| assets/meuaddon/sounds.json e sounds/*.ogg | Recursos opcionais para a definição de efeito. Consulte [API de instâncias](API-0.3.md). |

### Decisão do servidor e composição

Addons.publish(id, card) usa o alvo calculado pelo servidor e inicia o efeito com identificação do conjurador. Para exigir um item, desbloqueio ou condição do seu mod, use a sobrecarga com callback. O pedido de rede identifica a habilidade e a potência desejada. O motor verifica a publicação, estado do jogador, recarga, capacidade e alvo. O callback deve validar os requisitos específicos antes de alterar o mundo. Retorne true quando aceitar a conjuração. A partir da 0.5.0, a recarga é contada no servidor por jogador **e por habilidade**: conjurar uma habilidade não bloqueia as outras. A duração vem do campo cooldown do cartão.

```java
Addons.publish(id, card, new Addons.Range(.5f, 1f, 2f), (player, target, power) -> {
    Vec3 center = target.add(0, power - 1, 0);
    return Effects.start(id, player, center).isPresent();
});
```

Range define mínimo, valor inicial e máximo finitos. O servidor limita o valor recebido; valores não finitos voltam ao inicial. A escala da potência é uma decisão do callback. No exemplo, o parâmetro altera altura em blocos. Para combinar dois efeitos, inicie a segunda definição a partir do mesmo callback. Guarde os handles se as etapas puderem ser canceladas. Se a segunda criação falhar e as duas precisarem ser indivisíveis, chame stop no primeiro handle antes de retornar false. Para um atraso, agende no relógio do servidor e limpe o trabalho na troca de mundo.

### Câmera, HUD e painel

Cada Addons.Shot contém o tick de fim, deslocamento de câmera em blocos relativo ao alvo na base usada por aroundTarget, e FOV em graus. A primeira posição é mantida até o primeiro fim; entre as seguintes o motor interpola posição e FOV. Use ticks crescentes dentro da duração. Uma lista vazia mantém a câmera do jogador. A apresentação automática depende das opções locais, da identidade do conjurador e da chegada do evento no início. O observador recebe os efeitos no mundo.

Registre os desenhos no setup **exclusivo do cliente**. A classe SampleClient do exemplo contém as três camadas funcionando juntas:

- AddonLayers.world(id, callback) recebe tempo normalizado, opacidade, seed, raio e um emissor de triângulos e fitas. Os pontos são offsets da âncora interpolada, em blocos. O motor aplica opacidade, profundidade e orçamento de vértices. Não armazene o emissor para outro quadro.
- AddonLayers.hud(id, callback) recebe GuiGraphics e o tempo. Desenhe em coordenadas da GUI. O motor escolhe uma instância por ID para o HUD dentre os efeitos visíveis priorizados naquele quadro. O HUD oculto pelo jogador é respeitado.
- AddonLayers.panel(id, callback) desenha informações suplementares no Focus quando o seu conjunto está aberto e a habilidade está selecionada. Um painel pode mostrar lore, progresso ou uma dica contextual. O controle editável implementado nesta versão é o slider de potência do Focus. Teclados ou seletores próprios de uma habilidade exigem lógica de entrada do addon.

### Shader autoral

Os fragment shaders recebem o cabeçalho comum da RimuLib. Omita #version e use sampleScene(texCoord) para a cor de entrada. O exemplo lê a profundidade do terreno, reconstrói a posição com scenePosAt e soma uma onda verde apenas na superfície visível.

| Uniform | Convenção |
|---|---|
| vec3 CaCenter | Posição da âncora relativa à câmera, no mesmo espaço de scenePosAt. |
| vec4 CaEffect | Progresso de 0 a 1, opacidade, seed normalizada, raio em blocos. |
| float CaFlashAllowed | 0 quando o jogador oculta clarões, 1 quando os permite. Um shader autoral precisa consultar esse valor para clarões de tela. Os impact frames da API já respeitam a preferência. |

Há até 1/2/4 passes de addon por quadro em LOW/BALANCED/HIGH, além do passe compartilhado do motor. Esse orçamento é dividido, na ordem de prioridade dos efeitos, entre shaders de cartão e cada passe pedido pelas camadas `AddonLayers.post`. Para uniforms próprios, vários passes por fase, zoom blur ou aberração, use os ganchos avançados da 0.6 ([AVANCADO-0.6.md](AVANCADO-0.6.md)). Entre efeitos concorrentes vale a ordem de prioridade do quadro. Comece com um passe, teste contra paredes e céu, e compare com o shader desligado. Para um simples anel, experimente a malha em lote antes de criar um passe de tela cheia. Evite texto, descrições ou callbacks com efeitos colaterais dentro de um shader ou de uma rotina de desenho.

### Diagnóstico e migração

- Dano, empurrão ou outra consequência no mundo: use Effects.cue ou Effects.onImpact (capítulo de gameplay) em vez de agendar tarefas próprias. O cue roda no relógio da instância, inclusive para instâncias iniciadas pelos comandos e por outros mods.
- Cartão ausente nos dois menus: confira a dependência no manifesto, o ID exatamente igual em register e publish e o registro no construtor comum. A API 0.3 de efeitos continua disponível. Atualize o intervalo de dependência do seu addon antes de usar a 0.4.
- Cartão aparece com textura ausente: verifique o caminho de sprite do Focus no JAR do addon, inclusive addon/namespace e caixa das letras.
- A habilidade aparece e o clique não conjura: confirme a recarga, os requisitos do callback e a mesma instalação nos dois lados. O destaque do Atlas indica o envio do pedido; a execução começa com a aceitação do servidor.
- Geometria aparece mas o shader falha: verifique namespace, shaders/fx e mensagens do compilador GLSL no log do cliente. Um shader de core do Minecraft tem outro contrato. Teste primeiro um passe que apenas devolve a cor de entrada.
- Ao publicar uma versão, teste o mod-base sozinho e com dois addons que escolham o mesmo nome de efeito em namespaces diferentes. Atualize cliente e servidor juntos: o pedido de conjuração da 0.4 inclui potência e usa o canal request_v2. A 0.5.0 mantém o mesmo protocolo de rede; a 0.6.0 também. A 0.7.0 acrescenta o canal release (efeitos com sustain), então servidor e clientes precisam estar na 0.7.0. Addons da 0.4 a 0.6 funcionam sem mudança no código após ampliar o intervalo de dependência para incluir 0.7. A 0.8.0 mantém o protocolo da 0.7.0 (a atmosfera não usa rede); addons da 0.7 só precisam ampliar o intervalo para incluir 0.8. A 0.9.0 também mantém o protocolo (feixes, luzes e prioridade não usam rede); addons da 0.8 só precisam ampliar o intervalo para incluir 0.9. A 0.10.0 troca o pacote de início por `event_v2` (orientação e fonte), então servidor e clientes precisam estar na 0.10.0; addons da 0.9 só precisam ampliar o intervalo para incluir 0.10. Para começar um addon novo, `python3 scripts/novo_efeito.py <namespace> <nome>` gera um efeito que compila sem edição, e `docs/ai/receitas/` traz dezessete efeitos completos.

<a id="cap6"></a>

## 6. Ganchos avançados: pós-processamento, câmera e início

A API de cartões cobre o caso comum: um shader com `CaCenter` e `CaEffect`, uma lista linear de tomadas e o acento de impacto. Efeitos de chefe e sequências longas precisam de mais. A 0.6 abre três ganchos de cliente que entregam ao addon as ferramentas da própria RimuLib, sem perder o que o motor já oferece: sincronização, seleção por prioridade, orçamento por qualidade, Atlas, Focus e cues.

Registre todos no setup **exclusivo do cliente** (FMLClientSetupEvent), um por ID de efeito.

### AddonLayers.post: passes próprios e pós-processamento

```java
AddonLayers.post(id, post -> {
    float pulse = (float) Math.exp(-Math.abs(post.age() - 40) / 4.0);
    post.pass("meuaddon:fase_ruptura", u -> {
        u.v3("Centro", post.center());
        u.f4("Estado", (float) post.age(), pulse, post.time().opacity(), (float) post.time().radius());
    });
    // Passe extra só quando há orçamento e a fase pede.
    if (post.age() > 60 && post.passesLeft() > 0)
        post.pass("meuaddon:fase_eco", u -> u.v3("Centro", post.center()));
    post.bloom(pulse * .4f);
    post.flash(0xFFFFE0B0, pulse * .6f);
});
```

| Membro | Conteúdo |
|---|---|
| pass(programa, uniforms) | Enfileira um shader de `assets/<namespace>/shaders/fx` com uniforms próprios. Retorna false, sem desenhar, quando o orçamento do quadro acabou. |
| passesLeft() | Passes que ainda cabem neste quadro. Use para escolher uma variante mais barata. |
| bloom, shake, desaturate, contrast | Combinam pelo máximo com os outros efeitos e com o motor; nunca sobrescrevem. Passam pela configuração de acessibilidade do jogador: a intensidade multiplica bloom, contraste e dessaturação, e o tremor pode estar desligado. |
| flash(cor, intensidade) | Clarão colorido, multiplicado pela intensidade configurada. Ignorado quando o jogador oculta clarões. |
| aberration, zoomBlur, vignette, afterimage, grain | 0.7.0. Mesmas regras de combinação e intensidade; zoom blur e afterimage obedecem a "Efeitos de movimento". |
| center() | Centro relativo à câmera, no espaço de `scenePosAt`. Já acompanha a entidade em `Effects.follow`. |
| age(), partial() | Idade em ticks com o tempo parcial, e o tempo parcial do quadro. Desde a 0.7.0, `age()` é a idade local da timeline (igual à real sem sustain) e `realAge()` a idade real. Para fases, prefira `timeline().weight("fase")` (TIMELINE-0.7.md). |
| timeline(), uploadTracks(u, prefixo) | 0.7.0: amostrador da timeline na idade local; envio das trilhas como uniforms float dentro de `pass`. |
| time() | Progresso (0 a 1), opacidade do envelope do motor, seed e raio. |
| distance(), instance() | Distância até a câmera e identificador da instância. |
| quality() | LOW, BALANCED ou HIGH. Reduza passos de raymarch nos perfis menores. |
| flashAllowed() | Falso quando o jogador oculta clarões. Evite também estrobos e mudanças fortes de exposição no shader. |
| screenEffects(), motionEffects() | 0.8.0: intensidade dos efeitos de tela (0 a 1) e a opção "Efeitos de movimento". Multiplique por `screenEffects()` qualquer mudança de tela inteira feita no seu próprio shader (impact frames, gradação de cor) e pule zoom ou borrão com `motionEffects()` falso. Exemplo: receita [impact frame](ai/receitas/04-impact-frame.md). |

Regras:

- **Orçamento por passe.** O quadro tem 1, 2 ou 4 passes de addon (LOW, BALANCED, HIGH). Shaders de cartão e cada `pass` dos posts consomem esse total na ordem de prioridade dos efeitos. Desde a 0.9.0, efeitos HERO têm um orçamento próprio (1, 2 ou 3) e os passes de feixes e de luzes do motor são pagos antes dos posts (seção "Prioridade protagonista", abaixo). Um efeito com shader de cartão e post já gasta uma vaga no cartão. Desde a 0.6.2, o callback é chamado mesmo sem vaga: `pass` retorna false, mas bloom, tremor, contraste e clarão continuam valendo. O painel F7 mostra os passes realmente enfileirados.
- **Outros efeitos de tela (0.7.0).** `aberration(f)`, `zoomBlur(f)`, `vignette(argb, f)`, `afterimage(f)` e `grain(f)` escrevem nos campos do ScreenFx da RimuLib 1.3.0. Combinam pelo máximo e passam pela intensidade configurada; a vinheta usa `addVignette`, que mantém a cor do pedido mais forte. Zoom blur e afterimage são ignorados quando o jogador desliga **Efeitos de movimento** (`motionEffects`).
- **Arrays de uniforms.** Veja a seção abaixo.

#### Arrays de uniforms (conferido no JAR da RimuLib 1.3.0)

O `Uniforms` que o `pass` entrega é a classe interna `PostFxRenderer$Binder`. Pelo `javap -c`:

- `f1`, `f2`, `f3` e `f4` passam o nome recebido, sem alteração, para `ShaderProgram.location(String)`. Esse método guarda o resultado num `HashMap` por nome (`computeIfAbsent`) e, na primeira vez, chama `GL20.glGetUniformLocation(id, nome)` com a mesma string. Não há corte em `[`, troca de caracteres nem prefixo.
- Se a localização vier `-1` (uniform inexistente ou eliminado pelo compilador do driver), a chamada `glUniform*` é pulada em silêncio.
- `vec4s(nome, float[])` procura primeiro `nome + "[0]"` e, se não achar, `nome`; depois envia o array inteiro com uma única chamada `glUniform4fv`.

**Conclusão:** nomes indexados como `u.f4("Pontos[3]", ...)` chegam ao `glGetUniformLocation` exatamente como escritos. O OpenGL aceita `nome[índice]` para elementos de arrays de tipos básicos, então a forma funciona, desde que o shader declare o array e use o elemento (elementos não usados podem ser eliminados e receber `-1`). Para enviar muitos `vec4` de uma vez, prefira `u.vec4s("Pontos", dados)`, com `dados.length` múltiplo de 4: uma chamada só, em vez de uma por elemento. Arrays de `float`, `vec2` ou `vec3` não têm envio em bloco; use nomes indexados ou empacote em `vec4`.

Isso foi conferido no bytecode; o comportamento do driver continua a ser confirmado em jogo (TESTE-REAL.md).
- **Falhas.** Uma exceção no callback desativa aquele post até reiniciar o jogo e é registrada uma vez no log. Os passes enfileirados antes da falha continuam contados.

#### Prioridade protagonista (0.9.0)

`Effects.Definition.withPriority(Effects.Priority.HERO)` marca o efeito principal de uma cena. Instâncias HERO são escolhidas antes das NORMAL, nunca são cortadas pelo limite de efeitos desenhados (no máximo 2 por quadro, as mais próximas) e gastam um orçamento de passes próprio, 1/2/3 por quadro, separado do comum (1/2/4). Num callback de `post`, `passesLeft()` já devolve o orçamento da classe do efeito. Os passes compartilhados `beams` e `lights` são pagos primeiro, pelo orçamento HERO quando um HERO desenhado tem feixes ou luzes. O F7 mostra "Protagonistas (HERO): N desenhadas · X/Y passes". Capítulo completo, com a explicação para leigos de "limite de desenhados" contra "complexidade": [PRIORIDADE-0.9.md](PRIORIDADE-0.9.md).

### AddonLayers.film: câmera própria

```java
AddonLayers.film(id, film -> List.of(
    FilmApi.cut(0, 40, (s, partial, k) ->
        FilmApi.pose(s.aroundTarget(partial, 3 - k, 2, 6), s.target(), 60f)),
    FilmApi.sweep(40, 120, 12, (s, partial, k) ->
        FilmApi.pose(s.aroundTarget(partial, -6 + 12 * k, 4, 9), s.target(), 72f))));
```

O callback roda no cliente do conjurador quando a instância começa e recebe o `Subject` já criado pelo motor (`film.subject()`), o centro, a duração e o identificador. Devolva tomadas da RimuLib (`FilmApi.cut`, `sweep`, `pose`, os helpers do Subject). O motor toca a sequência, cuida do pular, da tecla O e do encerramento junto com a instância. O gancho substitui a lista `camera` do cartão e também funciona para efeitos sem cartão iniciados com `Effects.start(id, jogador, posição)`. Devolva uma lista vazia para não ter câmera.

### AddonLayers.start: início em todos os clientes

```java
AddonLayers.start(id, start -> {
    if (start.age() > 2) return; // quem chegou atrasado não ouve o início
    start.level().playLocalSound(start.center().x, start.center().y, start.center().z,
        SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 1f, 1f, false);
});
```

Roda uma vez em cada cliente que aceita a instância, inclusive quem entra atrasado ou volta ao alcance da definição (`age()` maior que zero). Serve para estado local, partículas e sons pontuais. `caster()` é verdadeiro no cliente de quem conjurou.

### Quando ir direto à RimuLib

| Necessidade | Caminho |
|---|---|
| Quebrar ou esculpir terreno | `CarveApi` da RimuLib dentro de um cue de servidor (`Effects.cue`/`onImpact`). Defina área máxima, blocos protegidos e permissões. |
| Cutscene independente de efeito | `FilmApi` direto no addon, com pacote próprio. Para câmera ligada a uma instância, prefira `AddonLayers.film`. |
| Menu ou tela própria | `MenuApi`/`UiApi` ou um Screen do addon. O painel do Focus continua em `AddonLayers.panel`. |
| Passe de tela sem instância do Calamidade | Um `FxApi.stage` do próprio addon. Para qualquer coisa ligada a uma instância, prefira `AddonLayers.post`, que já traz tempo, centro e orçamento. |

### Exemplo completo

O Sinal de Maré (1.4.0 em diante) usa os três ganchos, guiados pela Timeline; na 1.5.0 ele também tem uma atmosfera curta no impacto (ATMOSFERA-0.8.md). Em `SampleClient.java`: um passe `signal_ripple` com uniforms próprios e a trilha `intensidade` enviada por `uploadTracks` (anéis dourados que saem do impacto, pedidos a partir de dois ticks antes da fase `impacto` e omitidos em LOW porque o cartão já usa a única vaga), bloom, tremor, zoom blur e aberração no impacto; uma câmera com cortes alinhados às fases; e um som para quem assiste de fora. O shader está em `assets/vfxsample/shaders/fx/signal_ripple.fsh`.

<a id="cap7"></a>

## 7. Timeline: fases, trilhas, marcadores e sustain

Até a 0.6, cada addon escrevia o roteiro do efeito com contas soltas sobre a idade: `exp(-|idade - 40| / 4)` no post, `cut(0, 36, ...)` na câmera, `Effects.cue(id, 40, ...)` no servidor. Os três números precisavam bater, e mudar o momento do impacto exigia caçar todos. A 0.7 junta esse roteiro num objeto só, a **Timeline**: fases com nome, trilhas de valores, marcadores e, para efeitos ambientes, um trecho em loop que só termina quando o servidor manda.

A Timeline é Java puro, sem tipos do Minecraft. O servidor, o cliente e os testes usam a mesma matemática. Efeitos registrados sem timeline continuam exatamente como na 0.6.

### Conceitos

- **Idade local.** Toda consulta recebe a idade *na timeline*, em ticks (com fração, para interpolar entre ticks). Sem sustain, ela é igual à idade real da instância. Com sustain, o motor converte a idade real com `localAge` antes de entregar ao addon; o addon não precisa saber do loop.
- **Fase.** Um intervalo com nome, `[início, fim)`, com subida e queda suaves. `weight` vale 0 fora da fase, sobe em `subida` ticks, fica em 1 e desce nos últimos `queda` ticks. Subida ou queda zero é um degrau. `progress` vai de 0 a 1 linearmente dentro da fase. Fases podem se sobrepor.
- **Trilha.** Uma lista de keyframes `(tick, valor, easing)`. `value` interpola entre eles; antes do primeiro e depois do último keyframe, mantém o valor da ponta. O easing de um keyframe define a curva do trecho que **chega** nele.
- **Marcador.** Um tick com nome. Serve para cues de servidor (`Effects.cue(id, "nome", cue)`) e para o cliente medir tempo relativo (`since("nome")`).
- **Sustain e release.** `sustain(início, fim)`: ao chegar em `fim`, a idade local volta para `início` e repete até a instância receber `release()`. `release(início)` define onde começa a saída (padrão: o fim do sustain). Depois do release, a idade local salta para esse ponto e segue até a duração do efeito, sem repetir.

Nomes seguem `[a-z0-9_]` (até 64 caracteres) e são únicos dentro de cada tipo: uma fase e um marcador podem ter o mesmo nome, como `impacto` no exemplo abaixo.

### Exemplo completo

O Sinal de Maré 1.4.0 (`examples/vfx-sample`) escreve o roteiro uma vez e o usa no servidor, no post e na câmera.

```java
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

static final Timeline SINAL = Timeline.builder(120)
    .phase("formacao", 0, 40, 8, 6)
    .phase("impacto", 38, 54, 2, 12)
    .phase("eco", 46, 120, 10, 34)
    .track("intensidade",
        keyframe(0, 0f),
        keyframe(36, .45f, Easing.EASE_IN),
        keyframe(40, 1f, Easing.OVERSHOOT),
        keyframe(60, .5f, Easing.SMOOTH),
        keyframe(120, 0f, Easing.EASE_OUT))
    .marker("impacto", 40)
    .build();

// Construtor comum do mod. Ordem obrigatória: register, timeline, cues.
Effects.register(SIGNAL, definicao);          // 120 ticks
Effects.timeline(SIGNAL, SINAL);
Effects.cue(SIGNAL, "impacto", Sample::impact); // dano no tick 40
```

No cliente (FMLClientSetupEvent):

```java
AddonLayers.post(SIGNAL, post -> {
    var t = post.timeline();                       // amostrador na idade local
    float impacto = t.weight("impacto");
    post.pass("vfxsample:signal_ripple", u -> {
        u.v3("RippleCenter", post.center());
        u.f4("RippleState", (float) t.since("impacto"), impacto, post.time().opacity(), (float) post.time().radius());
        post.uploadTracks(u, "Track_");             // uniform float Track_intensidade;
    });
    post.bloom(t.value("intensidade") * .25f);
    post.zoomBlur(impacto * .35f);                  // some com "Efeitos de movimento" desligado
    post.aberration(impacto * .5f);
});

AddonLayers.film(SIGNAL, film -> {
    var t = film.timeline();
    int impacto = t.start("impacto"), eco = t.end("impacto");
    return List.of(
        FilmApi.cut(0, impacto, (s, p, k) -> FilmApi.pose(s.aroundTarget(p, 3 - k, 1.5 + k, 5 - 2 * k), s.target(), 60f)),
        FilmApi.cut(impacto, eco, (s, p, k) -> FilmApi.pose(s.aroundTarget(p, 2, 2.5, 3.5 + k), s.target(), 52f + 14f * (float) k)),
        FilmApi.sweep(eco, t.end("eco") - 20, 10, (s, p, k) -> FilmApi.pose(s.aroundTarget(p, -4 + 8 * k, 3, 7), s.target(), 70f)));
});
```

Para mudar o impacto para o tick 50, basta mexer na timeline: o cue, o shader e o corte de câmera acompanham.

#### Efeito ambiente com sustain: o Farol

```java
static final Timeline FAROL = Timeline.builder(140)
    .phase("acender", 0, 40, 30, 0)
    .phase("apagar", 80, 140, 0, 50)
    .track("feixe", keyframe(0, 0f), keyframe(40, 1f, Easing.EASE_OUT), keyframe(80, 1f), keyframe(140, 0f, Easing.SMOOTH))
    .track("pulso", keyframe(40, 0f), keyframe(60, 1f, Easing.SMOOTH), keyframe(80, 0f, Easing.SMOOTH))
    .marker("pico", 60)      // dentro do loop: o cue toca a cada volta
    .marker("apagar", 80)    // início da saída: o cue toca uma vez, no release
    .sustain(40, 80)
    .build();

Effects.register(FAROL_ID, new Effects.Definition(140, 3, 0xffffd27a,
    Effects.Shape.NONE, Effects.Material.NONE, null, null).withRange(256));
Effects.timeline(FAROL_ID, FAROL);

var handle = Effects.start(FAROL_ID, level, posicao).orElseThrow();
// ... minutos depois:
handle.release();   // apaga em 60 ticks; handle.stop() encerraria na hora
```

No exemplo, `/vfxsample farol start` acende o farol, `/vfxsample farol release` libera e `/vfxsample farol stop` encerra na hora.

### API

#### Montagem (`Timeline.builder(duração)`)

| Chamada | Regras |
|---|---|
| `Timeline.builder(duração)` | 1 a 12000 ticks. A duração não pode passar da `Definition`. |
| `phase(nome, início, fim, subida, queda)` | `0 <= início < fim <= duração`; subida e queda `>= 0`; `subida + queda <= fim - início`. |
| `track(nome, keyframes...)` | Pelo menos um keyframe; ticks estritamente crescentes, de 0 à duração; valores finitos. |
| `keyframe(tick, valor[, easing])` | Easing padrão: `LINEAR`. Opções: `LINEAR`, `SMOOTH`, `EASE_IN`, `EASE_OUT`, `EASE_IN_OUT`, `OVERSHOOT` (passa cerca de 10% do alvo e volta). |
| `marker(nome, tick)` | `0 <= tick < duração`. |
| `sustain(início, fim)` | `0 <= início < fim < duração` (a saída precisa de pelo menos um tick). Uma vez só. |
| `release(início)` | Exige sustain; `fim do sustain <= início < duração`. |
| `build()` | Devolve a Timeline imutável. Erros de validação lançam `IllegalArgumentException`. |

#### Consultas (`Timeline`)

| Método | Resultado |
|---|---|
| `weight(fase, idade)` | Peso de 0 a 1, com entrada e saída suaves (smoothstep). |
| `progress(fase, idade)` | 0 a 1, linear, dentro da fase; 0 antes e 1 depois. |
| `start(fase)`, `end(fase)` | Limites da fase, em ticks. |
| `value(trilha, idade)` | Valor interpolado; fora dos keyframes, o valor da ponta. |
| `tick(marcador)` | Tick do marcador. |
| `localAge(idadeReal, idadeDeLiberação)` | Converte tempo real em tempo da timeline. Use `-1` quando não houve release. Sem sustain, devolve a idade real. |
| `at(idadeLocal)` | Amostrador ligado a uma idade (veja abaixo). |
| `phases()`, `tracks()`, `markers()`, `has...(nome)`, `keyframes(trilha)` | Listagem, na ordem de declaração. |
| `sustained()`, `sustainStart()`, `sustainEnd()`, `releaseStart()` | Dados do loop; `-1` sem sustain. |

Nome inexistente lança `IllegalArgumentException`. Num callback de cliente, isso desativa o callback e registra o erro uma vez no log, o que ajuda a achar erros de digitação.

#### Registro e servidor (`Effects`)

| Chamada | Resultado |
|---|---|
| `Effects.timeline(id, timeline)` | Liga a timeline ao efeito. Depois de `register` e antes de qualquer cue do efeito. Uma por efeito; só efeitos do seu namespace. |
| `Effects.cue(id, "marcador", cue)` | Cue no tick do marcador, resolvido no registro. Exige a timeline registrada antes. |
| `Effects.cue(id, tick, cue)` | Continua valendo. Com timeline, o tick é local. |
| `Handle.release()` | Libera uma instância com sustain. Devolve true só na primeira liberação de uma instância viva com sustain; nos outros casos, false e nada muda. |
| `Handle.stop()` | Continua encerrando na hora, com ou sem sustain. |
| `ctx.timeline()`, `ctx.localAge()`, `ctx.age()` | No cue: a timeline (null sem timeline), a idade local (igual ao tick do cue) e a idade real, que cresce a cada volta do loop. |

#### Cliente (`AddonLayers`)

| Onde | Acesso |
|---|---|
| `world.timeline()`, `hud.timeline()`, `post.timeline()`, `time.timeline()` | Amostrador na idade local da instância: `weight(fase)`, `progress(fase)`, `value(trilha)`, `tick(marcador)`, `since(marcador)`, `localAge()`, `timeline()`. |
| `post.age()` | Idade local com a fração do quadro (igual à real sem sustain, como na 0.6). |
| `post.realAge()` | Idade real, que não volta no loop. Use para rotação contínua ou ruído que não deve saltar. |
| `post.uploadTracks(u, prefixo)` | Dentro do consumer de `pass`: envia cada trilha como `uniform float prefixo + nome`. Uniforms não declarados no shader são ignorados. |
| `film.timeline()` | A Timeline do efeito (vazia se não houver), para alinhar cortes: `film.timeline().start("ruptura")`. |
| `time.progress()` | Idade local dividida pela duração. Opacidade automática e acento de impacto também seguem a idade local. |

Efeitos sem timeline recebem um amostrador de uma timeline vazia: `localAge()` funciona e é a idade real; consultar fases, trilhas ou marcadores lança erro.

### Regras de sustain e release

- **Loop.** Antes do release, a idade local cresce normalmente até `fim do sustain` e então repete `[início, fim)`. O efeito não expira sozinho enquanto não for liberado; ele só termina por `release()` seguido do fim da saída, por `stop()`, por perda da âncora ou por descarregamento do chunk. O limite de 64 instâncias por servidor continua valendo.
- **Release.** A idade local salta para `releaseStart` e segue até a duração da `Definition`. A instância expira na idade real `liberação + duração - releaseStart`. O farol do exemplo, liberado a qualquer momento, apaga em 60 ticks.
- **Release antes do loop.** Se o release chega durante a introdução, a instância pula direto para a saída.
- **Sincronia.** O salto acontece no primeiro tick real cujos cues ainda não rodaram. Assim, um release pedido dentro de um cue vale a partir do tick seguinte, e servidor e clientes trocam para a saída no mesmo tick. O servidor envia a idade de liberação no pacote `release` a todos que já recebem a instância e, logo depois do pacote de início, a quem entra no alcance mais tarde.
- **Cues.** Cues dentro do loop rodam a cada volta. O cue no `releaseStart` roda uma vez, no tick do salto. Cues em ticks que o salto pula (entre a posição do loop e `releaseStart`, ou entre o fim do sustain e um `release(início)` posterior) não rodam. Se o servidor atrasar, ele repassa cada tick real (até 1200 por tick de servidor), então nenhuma volta é perdida.
- **Continuidade.** O motor não suaviza saltos. Para um loop sem emenda, dê às trilhas o mesmo valor em `início` e `fim` do sustain. Para uma saída sem salto, use no `releaseStart` o mesmo valor do trecho em loop (no farol, `feixe` vale 1 em 40, 80 e no início da saída, e `pulso` vale 0 nas duas bordas). O envelope automático de opacidade usa a idade local: deixe o loop dentro do platô (entre 14% e 72% da duração, para efeitos de até 1200 ticks).
- **Câmera.** As tomadas do `film` rodam em tempo real, a partir do início. Alinhe-as às fases anteriores ao loop.
- **Versões.** O pacote `release` é novo na 0.7.0. **Servidor e todos os clientes precisam usar a mesma versão do motor.** Um cliente 0.6 num servidor 0.7 não recebe o release e encerraria efeitos em loop pela duração; um addon com timeline exige o motor 0.7 dos dois lados (declare `[0.7.0,0.8.0)` no manifesto).

### Custo

- **Consultas.** `weight`, `progress`, `start`, `end` e `tick` são uma busca em mapa e algumas multiplicações. `value` percorre os keyframes da trilha até achar o trecho; mantenha cada trilha com poucas dezenas de keyframes.
- **Por quadro.** Cada instância visível cria um amostrador pequeno para cada camada que a desenha (world, hud, post). Não há cache a invalidar nem estado mutável.
- **Uniforms.** `uploadTracks` faz uma chamada `glUniform1f` por trilha e por passe. A RimuLib guarda a localização de cada nome; um uniform que o shader não declara custa só a busca nesse cache.
- **Servidor.** Sem sustain, os cues rodam como na 0.6. Com sustain, cada tick percorre a lista de cues do efeito uma vez.
- **Rede.** Um pacote pequeno (um `long` com a ordem da instância e a idade de liberação em varlong) por release e por entrada tardia numa instância já liberada. Nada é enviado por tick.

<a id="cap8"></a>

## 8. Atmosphere: céu, névoa, exposição e tinta

Até a 0.7, um addon que quisesse escurecer a cena numa luta de chefe ou tingir o céu num ritual escrevia um shader de tela inteira próprio: gastava uma vaga do orçamento de passes, não conversava com a névoa do jogo e brigava com qualquer outro efeito que fizesse o mesmo. A 0.8 junta isso num objeto só, a **Atmosphere**: o clima da cena enquanto o efeito está ativo. O motor mistura as atmosferas ativas, desenha o resultado num passe único por quadro, fora do orçamento de addons, e usa a própria névoa do jogo para que terreno, entidades, partículas, água e nuvens fiquem coerentes.

A Atmosphere é Java puro, sem tipos do Minecraft, como a Timeline. Efeitos sem atmosfera se comportam exatamente como na 0.7: sem passe novo e sem mudança na névoa.

### Conceitos

| Parâmetro | Unidade e faixa | Efeito |
|---|---|---|
| `skyTop`, `skyHorizon` | ARGB (alfa ignorado) | Gradiente vertical do céu: horizonte até ~37° de elevação, zênite acima. |
| `skyBlend` | 0..1 | Quanto o gradiente substitui a cor do céu do jogo. Sol, lua, nuvens e efeitos desenhados sobre o céu continuam visíveis. |
| `fogColor` | ARGB (alfa ignorado) | Cor da névoa. |
| `fogStart`, `fogEnd` | blocos, 0 ≤ início < fim ≤ 2048 | Onde a névoa começa (limpa) e onde fica opaca. |
| `fogDensity` | 0..1 | 0 deixa a névoa do jogo como está; 1 faz a névoa ir exatamente de `fogStart` a `fogEnd` na cor `fogColor`; valores intermediários aproximam a névoa do jogo das suas distâncias e da sua cor nessa proporção. No céu, é a névoa junto ao horizonte. |
| `exposure` | multiplicador, 0..4 | Brilho da cena inteira (1 = sem mudança). |
| `ambientTint`, `ambientStrength` | ARGB e 0..1 | Tinta que multiplica a cena inteira, normalizada para manter o brilho. |
| `stars` | 0..1 | Campo de estrelas procedural no céu, cintilando. |

- **Trilhas.** Todo parâmetro numérico pode vir de uma trilha da Timeline do efeito: `.track(Atmosphere.Param.FOG_DENSITY, "nevoa")`. O valor da trilha é limitado à faixa do parâmetro (uma trilha com `OVERSHOOT` não passa de 1 na densidade). Cores são constantes.
- **Peso.** Cada instância tem um peso global de 0 a 1: o **envelope** da instância (a mesma entrada e saída suaves da opacidade), vezes o peso de uma **fase** opcional (`.weightPhase("impacto")`), vezes uma trilha `Param.WEIGHT` opcional, vezes um fade por distância (1 até 75% do alcance da definição, caindo a 0 no alcance). A atmosfera não depende de o efeito estar na tela: virar de costas não apaga o céu.
- **Mistura.** Com várias atmosferas ativas, o motor usa as **duas de maior peso** (empate: a mais antiga) e as interpola pelo peso:
  - peso final = `min(1, pa + pb)`, então uma troca (uma saindo enquanto a outra entra) mantém a força total;
  - quantidades (`skyBlend`, `fogDensity`, `ambientStrength`, `stars`, `exposure − 1`) = média ponderada × peso final; uma atmosfera sozinha com peso p vale suas quantidades × p;
  - cores e distâncias de névoa = média ponderada por quanto cada uma usa o recurso (peso × quantidade), então uma atmosfera sem névoa não puxa a cor da névoa da outra.

Nomes de trilha e de fase seguem as regras da Timeline (`[a-z0-9_]`, até 64).

### Exemplo completo

O Sinal de Maré 1.5.0 ganha um céu dourado curto, só na fase `impacto` da sua timeline (ticks 38 a 54, pico no 40, junto do dano):

```java
static final Atmosphere SIGNAL_ATMOSPHERE = Atmosphere.builder()
    .sky(0xff4a3008, 0xffffc060, .35f)   // zênite, horizonte, mistura
    .exposure(1.18f)
    .ambient(0xffffd8a0, .12f)
    .weightPhase("impacto")
    .build();

// Construtor comum do mod. Ordem: register, timeline, atmosphere, cues.
Effects.register(SIGNAL, definicao);
Effects.timeline(SIGNAL, SIGNAL_TIMELINE);
Effects.atmosphere(SIGNAL, SIGNAL_ATMOSPHERE);
Effects.cue(SIGNAL, "impacto", Sample::impact);
```

O Farol, efeito ambiente em loop, ganha névoa âmbar enquanto está aceso. A densidade vem de uma trilha com o mesmo valor nas bordas do loop e no início da saída, então nem a volta nem o release saltam:

```java
.track("nevoa", keyframe(0, 0f), keyframe(40, .55f, Easing.SMOOTH), keyframe(80, .55f), keyframe(140, 0f, Easing.SMOOTH))

static final Atmosphere BEACON_ATMOSPHERE = Atmosphere.builder()
    .fog(0xffe0a050, .55f, 6, 48)          // a densidade constante é trocada pela trilha
    .ambient(0xffffc080, .08f)
    .track(Atmosphere.Param.FOG_DENSITY, "nevoa")
    .build();
```

Um efeito pode ter **só** atmosfera, sem camada de cliente nem shader: veja a receita [céu tingido](ai/receitas/07-ceu-tingido.md) (`/vfxsample receita ceu`).

### API

#### Montagem (`Atmosphere.builder()`)

| Chamada | Regras |
|---|---|
| `sky(topo, horizonte, mistura)` | Cores ARGB; mistura 0..1. |
| `fog(cor, densidade, início, fim)` | Densidade 0..1; `0 <= início < fim <= 2048` blocos. |
| `exposure(x)` | 0..4. |
| `ambient(cor, força)` | Força 0..1. |
| `stars(x)` | 0..1. |
| `track(Param, "trilha")` | Um parâmetro por trilha; uma trilha pode alimentar vários parâmetros. `Param`: `SKY_BLEND`, `FOG_DENSITY`, `FOG_START`, `FOG_END`, `EXPOSURE`, `AMBIENT_STRENGTH`, `STARS`, `WEIGHT`. |
| `weightPhase("fase")` | Multiplica o peso pelo peso da fase (0 fora dela). Uma vez só. |
| `build()` | Atmosphere imutável. Tudo começa neutro: sem céu, sem névoa, exposição 1, sem tinta, sem estrelas. |

#### Registro (`Effects`)

| Chamada | Regras |
|---|---|
| `Effects.atmosphere(id, atmosfera)` | Depois de `register`. Se a atmosfera lê trilhas ou fase, depois de `timeline`, e elas precisam existir nela (senão `IllegalArgumentException` no registro, também no servidor dedicado). Uma por efeito; só efeitos do seu namespace. Não muda a ordem dos cues. |

#### Consultas e matemática pura

| Membro | Resultado |
|---|---|
| `sample(amostrador, envelope)` | `Atmosphere.State` da instância naquele instante: parâmetros resolvidos e peso. |
| `Atmosphere.mix(lista)` | Estado misturado (as duas de maior peso). `State.NEUTRAL` sem nenhuma com peso. |
| `State.fogNear(perto)`, `State.fogFar(perto, longe)` | Distâncias que o motor entrega à névoa do jogo. Nunca mais longe que as do jogo. |
| `State.fogColorOver(cor)` | Cor que o motor entrega à névoa do jogo. |
| `State.screenFog(distância)` | Fração de névoa quando o motor a desenha na tela (opção `vanillaFog` desligada). |
| `validate(timeline)`, `animated()`, `track(Param)`, `tracks()`, `weightPhase()` | Inspeção. |

A referência completa, gerada do JAR, está em [ai/API-REFERENCIA.md](ai/API-REFERENCIA.md).

### Como o motor desenha

**Um passe, no fim.** A cada quadro, o motor resolve a atmosfera de toda instância ativa que tem uma (sem frustum nem orçamento) e mistura. Se o peso final passa de 0,001, ele enfileira o passe `calamidade_awakening:atmosphere` **depois** do passe do motor e dos passes de addons, para que exposição e tinta cubram a cena inteira. O passe não consome vaga do orçamento de addons (1/2/4). Sem atmosfera ativa, não há passe.

**Céu.** Nos pixels de céu (`skyAt`), o shader estima a cor que o jogo pintou ali (a cor do céu na câmera, `ClientLevel.getSkyColor`, no alto, e a névoa do quadro junto ao horizonte, como o disco de céu com a névoa `FOG_SKY`) e soma a diferença até o gradiente da atmosfera. Por isso o sol, a lua, as nuvens e efeitos de addon desenhados sobre o céu continuam lá. Estrelas são somadas (`caStars`), e a névoa da atmosfera cobre o céu perto do horizonte (some até ~27° de elevação).

**Névoa: a escolha.** O NeoForge 21.1.267 tem os eventos `ViewportEvent.ComputeFogColor` (cor) e `ViewportEvent.RenderFog` (distâncias, que só valem se o evento for cancelado; conferido no código do `ClientHooks.onFogRender`). O motor usa os dois, com prioridade `LOWEST` (depois dos outros mods):

- `ComputeFogColor`: a cor da névoa do jogo vai em direção a `fogColor` por `fogDensity`. Isso também colore o horizonte do céu, as nuvens e a cor de fundo.
- `RenderFog`, só no modo `FOG_TERRAIN`: início e fim vão em direção a `fogStart` e `fogEnd` por `fogDensity`, nunca mais longe que os do jogo.
- Nenhum dos dois age debaixo d'água, na lava, na neve em pó ou com cegueira ou escuridão: ali a névoa do jogo prevalece.

Por que a névoa do jogo e não só a do passe: o jogo aplica a névoa em cada fragmento, na distância real de cada coisa, inclusive em geometria translúcida (água, partículas, vidro, nuvens). Um passe de tela só conhece a profundidade do que está atrás, então um vaga-lume ou um feixe a 5 blocos na frente de um morro a 60 receberia a névoa do morro. Com os eventos, a névoa fica coerente com a do jogo e as malhas emissivas do motor (que não usam a névoa do jogo) continuam legíveis.

**Plano B na tela.** Alguns shader packs ignoram a névoa do jogo. Para esses casos há a opção de cliente **"Névoa da atmosfera pela névoa do jogo"** (`vanillaFog`, padrão ligado). Desligada, o motor não mexe nas distâncias do jogo e o próprio passe aplica a névoa pela profundidade (`scenePosAt`): `fogDensity × smoothstep(fogStart, fogEnd, distância)`. Nesse modo, geometria translúcida recebe a névoa do que está atrás dela.

**Com camadas de céu (0.12.0).** Quando o passe `sky` roda no quadro (há camadas da Sky API), ele pinta o céu da atmosfera (a mesma conta, em `calamidade_sky.glsl`) antes de escurecer o mundo e de desenhar as camadas, e este passe deixa os pixels de céu como estão. Veja [CEU-0.12.md](CEU-0.12.md).

**Exposição e tinta.** Depois do céu e da névoa, o passe multiplica a cena pela exposição e mistura a tinta normalizada pela força.

### Acessibilidade

- **Intensidade dos efeitos de tela** (`screenEffects`) escala a exposição (`1 + (exposição − 1) × intensidade`) e a força da tinta. Em 0, a atmosfera não muda o brilho nem a cor da cena; céu, estrelas e névoa continuam, porque são o aspecto do mundo e não um clarão.
- **Ocultar clarões**: a exposição exibida muda no máximo 0,025 por tick (meio ponto de brilho leva cerca de um segundo). Uma exposição de impacto curta, como a do Sinal de Maré, quase não aparece; uma atmosfera longa chega ao valor normal aos poucos. O passe continua até a exposição voltar a 1, mesmo depois de a atmosfera acabar.
- **Névoa da atmosfera pela névoa do jogo**: veja acima.

### Diagnóstico

O painel F7 ganha a linha **"Atmosfera: N ativas · passe sim/não"** (N = instâncias com atmosfera de peso maior que 0,001 no quadro anterior). O CSV de `/calamidade_client record` ganha as colunas `atmospheres` e `atmospherePass`. O passe de atmosfera não entra na contagem "passes de pós-processamento", que continua medindo o motor e os addons.

### Custo

- **Sem atmosfera:** nenhum passe. Os eventos de névoa percorrem a lista de instâncias ativas (até 96) uma vez por quadro e não mudam nada.
- **Com atmosfera:** um passe de tela cheia com poucas operações por pixel; nos pixels de céu com estrelas, quatro hashes. No processador, uma amostragem por instância com atmosfera e uma mistura por quadro, sem alocação além de uma lista pequena.
- **Rede:** nada. A atmosfera é registrada nos dois lados e derivada do relógio da instância, como a Timeline.

### Limites e cuidados

- Só as duas atmosferas de maior peso contam. Uma terceira entra quando uma das duas perde peso.
- A atmosfera vale para todos os jogadores dentro do alcance da definição (`withRange`). Para um clima de área grande, use alcance grande; o fade nos últimos 25% evita um corte seco ao sair.
- A estimativa do céu do jogo é aproximada: cores de nascer e pôr do sol e o céu de outras dimensões podem deixar uma diferença leve no `skyBlend` alto.
- A névoa da atmosfera não age em fluidos, neve em pó, cegueira e escuridão.
- Coberto por testes de lógica (`AtmosphereCheck`, registro e mistura) e por um roteiro automatizado em jogo com renderização por software (VALIDACAO.md). GPU física, multiplayer e os demais casos estão no roteiro de [TESTE-REAL.md](TESTE-REAL.md), casos 21 a 36.

<a id="cap9"></a>

## 9. Beam: feixes de luz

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

O pilar da receita 8 desce do céu, ilumina o chão (capítulo [Luz](LUZ-0.9.md)) e não tem shader nem camada de cliente:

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

Outros: [laser](ai/receitas/09-laser.md) (dos olhos até a mira, preso ao jogador), [teia](ai/receitas/10-teia.md) (8 feixes com pulsos), [protagonista](ai/receitas/13-protagonista.md) (7 feixes num efeito HERO).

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

Assinaturas completas: [ai/API-REFERENCIA.md](ai/API-REFERENCIA.md).

### Como o motor desenha

**Um passe para todos.** A cada quadro, o motor percorre os efeitos desenhados (os HERO primeiro, depois por peso), resolve as pontas e amostra os feixes. Os que passam do teto do quadro (**16 / 48 / 128** em LOW / BALANCED / HIGH) ficam de fora, começando pelos efeitos menos importantes; um efeito que não cabe inteiro fica com os primeiros feixes. Os dados vão numa textura RGBA32F (7 texels por feixe), porque 128 feixes em uniforms passariam do mínimo que o OpenGL garante. O passe `calamidade_awakening:beams` desenha todos de uma vez, depois dos passes de addon e antes da atmosfera.

**Por pixel**, para cada feixe: pontos mais próximos entre o raio do pixel e o segmento (`caRaySegment`), deslocamento lateral (ondulação e ruído), núcleo com **largura mínima de um pixel** (`caBeamCore`: de longe, o feixe fica com um pixel e mais fraco, em vez de engordar ou sumir), halo cortado entre 2,5 e 5 meias-larguras (`caBeamHalo`, para vários feixes não acenderem a tela inteira), pulsos (`caPulseTrain`) e **oclusão pela profundidade** (`caDepthFade`: o terreno na frente esconde o feixe; um feixe que entra no chão some suave). As funções estão em `calamidade_fx.glsl` (versão 2) e têm testes no WebGL2.

**Perto da câmera.** O trecho a menos de ~1 bloco da câmera some aos poucos. E um feixe com uma ponta a menos de 2 blocos da câmera (um laser que sai dos olhos de quem atira) ganha largura angular limitada, ~0,25 grau de núcleo e ~0,7 grau de halo: na tela de quem atira, ele é um traço fino até o alvo, em vez de um cone que sai de baixo da mira. Quem vê de fora, longe da ponta, vê a largura real. O teste em jogo automatizado achou o cone; a prévia `laser` mostra a correção.

**Vistos de frente.** Quando um feixe aponta quase para a câmera, a ondulação e o ruído diminuem sozinhos (entre ~30 e ~12 graus). Sem isso, a posição ao longo do feixe fica mal definida pixel a pixel e a onda vira anéis em volta dele; a prévia em WebGL2 (`scripts/previa_passes.cjs`) achou esse defeito antes do teste em jogo.

**Orçamento.** O passe conta como passe do efeito, uma vez por quadro: é pago pelo **orçamento HERO** quando algum efeito HERO desenhado tem feixes, senão pelo **comum**, quando algum NORMAL tem. Um orçamento nunca paga pelo outro. Pago, o passe desenha os feixes das duas classes. Os passes de feixes e de luzes são pagos antes dos passes de cartão e de `post.pass`, porque um passe serve todos os efeitos. Detalhes em [Prioridade protagonista](PRIORIDADE-0.9.md).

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
- Feixes não fazem sombra nem iluminam nada sozinhos: para isso, `Light.along(feixe)` ([Luz](LUZ-0.9.md)).
- A oclusão usa a profundidade que a RimuLib entrega ao passe: blocos e entidades escondem o feixe; partículas e parte da geometria translúcida (água, vidro) podem não esconder.
- Coberto por testes de lógica (`BeamCheck`), pela biblioteca no WebGL2, pela prévia sintética e por um roteiro automatizado em jogo com renderização por software ([VALIDACAO.md](VALIDACAO.md)). GPU física: [TESTE-REAL.md](TESTE-REAL.md), parte 4.

**Desde a 0.10.0:** os pontos `Point.center` (e o novo `Point.facing(direita, cima, frente)`) e os deslocamentos de trilha giram com a orientação da instância; sem orientação, nada muda. Veja [INTEGRACAO-0.10.md](INTEGRACAO-0.10.md) e as receitas [14](ai/receitas/14-leque.md) a [17](ai/receitas/17-zumbi.md).

<a id="cap10"></a>

## 10. Light: luz visual sobre o mundo

> **0.15 (experimental):** holofotes, projetores, Light Cookies (imagens próprias como padrão de luz), curvas, composição e gradientes estão em [LUZ-0.15.md](LUZ-0.15.md). Tudo o que está aqui continua igual.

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

- **Posições** são `Point` (os mesmos das pontas de feixe: centro, mundo, âncora, conjurador, olhos, mira); veja [Feixes](FEIXES-0.9.md#pontas-point). `Param.X/Y/Z` somam um deslocamento vindo de trilha.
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

Receitas: [pilar](ai/receitas/08-pilar-de-luz.md), [laser](ai/receitas/09-laser.md) (luz no ponto de impacto), [fogueira](ai/receitas/11-fogueira.md), [onda de luz](ai/receitas/12-onda-de-luz.md), [protagonista](ai/receitas/13-protagonista.md). O Sinal de Maré 1.6.0 ganha uma luz breve verde-água no impacto.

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

**Orçamento.** Igual ao dos feixes: um passe por quadro, pago pelo orçamento HERO quando algum efeito HERO desenhado tem luzes, senão pelo comum; os dois passes do motor (feixes primeiro, depois luzes) são pagos antes dos passes de addon. Em LOW, um efeito com feixe e luz e uma única vaga fica com o feixe. Detalhes em [Prioridade protagonista](PRIORIDADE-0.9.md).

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
- Coberto por testes de lógica (`LightCheck`), pela biblioteca no WebGL2, pela prévia sintética e por um roteiro automatizado em jogo com renderização por software ([VALIDACAO.md](VALIDACAO.md)). GPU física: [TESTE-REAL.md](TESTE-REAL.md), parte 4.

**Desde a 0.10.0:** luzes em pontos do centro e os deslocamentos `X`, `Y` e `Z` giram com a orientação da instância; discos e anéis continuam horizontais (só o centro gira). Veja [INTEGRACAO-0.10.md](INTEGRACAO-0.10.md).

<a id="cap11"></a>

## 11. Light Engine: cookies, holofotes, projetores e ciclo de vida (experimental)

> **Versão experimental.** A 0.15.0 está no branch de desenvolvimento e não é um release. A API (`api.v1`) só cresceu:
> todo addon compilado para a 0.14 continua carregando. O protocolo de rede ganhou o canal `live_v1`: servidor e
> clientes precisam da mesma versão.

A 0.9 trouxe a [Light](LUZ-0.9.md): pontos, segmentos, discos e anéis que clareiam o que a câmera vê. A 0.15 deixa
o addon decidir **a forma** da luz: uma imagem própria (um *light cookie*) projetada sobre o terreno, as paredes e as
entidades, um holofote orientável, um projetor de raios paralelos, curvas de atenuação, modos de composição e cores
que mudam no tempo ou com a distância. Tudo continua no **mesmo passe único** de luzes por quadro.

O [VFXSample](ai/receitas/28-laboratorio-luz.md) traz dez demonstrações técnicas (`/vfxsample luz lista`). Elas são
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
definitiva é a [Parte 11 do TESTE-REAL](TESTE-REAL.md#parte-11--benchmark-da-light-engine-0150-rtx-4060). Os dois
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

![Arena de 192 luzes nos quatro perfis, fase 3 × fase 4](luz-previas/fase4-arena-perfis.jpg)

![Caso real (LOW com 1 efeito desenhado), combate, cinema, mista e estresse](luz-previas/fase4-cenas.jpg)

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
(`luz`, `cobertura`, `carga`, `mesmo`, `espalhado`…) remain deprecated aliases. Reference: [COMMANDS.md](COMMANDS.md).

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
[API-REFERENCIA.md](ai/API-REFERENCIA.md). Receita: [28 — laboratório de luz](ai/receitas/28-laboratorio-luz.md).
Medições: [VALIDACAO.md](VALIDACAO.md#015-light-engine).

<a id="cap12"></a>

## 12. Trails & Ribbons (0.16.0, experimental)

**Status: experimental, not published** (branch `claude/elegant-davinci-pe8a54`, based on the stabilized 0.15.0 Light
Engine, commit `da968eb`). VFX Sample 1.15.0. No network channel was added or changed; the public API change is
additive (`checkApiCompat` green against the 0.12.0 and 0.13.0 baselines).

0.16.0 adds a native, reusable trail system: addons declare trails next to their beams and lights, and the engine
samples, stores, budgets and draws them as batched world-space geometry. Three fundamentally different kinds are
supported:

| Kind | Factory | Made of | Typical use |
|---|---|---|---|
| Motion trail | `Trail.motion(Point)` | history of one point | projectiles, dashes, orbs, beam tips, moving rig anchors |
| Swept weapon trail | `Trail.sweep(Point base, Point tip)` / `Trail.blade(origin, base, tip)` | history of two points | swords, claws, scythes, axes, appendages, boss weapons |
| Procedural ribbon | `Trail.path(Point, Path)` / `Trail.through(Point...)` | a path evaluated every frame | energy arcs, helices, orbit bands, curved slashes, cinematics |

Contents: [Combat VFX roadmap](#combat-vfx-roadmap) · [Architectural review](#architectural-review) ·
[Architectural decisions](#architectural-decisions) · [API](#api) · [Examples](#examples) ·
[Budgets and quality](#budgets-and-quality) · [F7](#f7-page-4-trails) · [Trail Laboratory](#trail-laboratory) ·
[Validation](#validation) · [Performance observations](#performance-observations) ·
[Physical GPU procedure](#physical-gpu-procedure-rtx-4060) · [Known limitations](#known-limitations) ·
[Future Combat VFX integration](#future-combat-vfx-integration)

![Trail Laboratory, HIGH profile, llvmpipe](trail-previews/lab-0160.jpg)


> **0.16.1:** the luminous look of trails (core, colored body, inner and outer halo, head-to-tail emission decay,
> texture-driven emission, white-hot control, selective bloom) is `Trail.Builder.emission(Emission)`; see
> [EMISSION-0.16.1.md](EMISSION-0.16.1.md). Trails without an emission draw exactly as described here.

### Combat VFX roadmap

Combat VFX is the next expansion of the engine, in five phases. **Only phase 1 is implemented.**

1. **Trail & Ribbon API** — this chapter (0.16.0).
2. Decal & Surface FX API — planned, not started.
3. Impact & Distortion API — planned, not started.
4. Particle Engine — planned, not started.
5. Advanced Beam API — planned, not started.

### Architectural review

What each existing system offers and what the trail system took from it (nothing below was duplicated):

| System | Reused for trails | Notes |
|---|---|---|
| Effects + `VisualKind` registry | `Effects.trails(id, Trail...)` registers like beams and lights (after the timeline, validated against it, immutable list) | same registration order and rules |
| Timeline | phases gate emission (`emitPhase`), tracks animate `Param`s, markers clear (`clearAt`); sustain, release and the instance clock | no second timeline; `Trail.Motion`/`Trail.Path` functions receive the instance's `Timeline.Sampler` |
| Point / Placement | every trail point is a `Point` (center, facing, world, anchor, caster, aim, **socket**) resolved by `StageScene.point`; offsets turn with the instance's `Placement` | procedural offsets use the instance frame |
| RigAnchors / AnchorCapture | sockets resolve through `AnchorCache` (capture this frame → provider → carried capture → static spec) | trails sample after the entities render, so a capture is this frame's pose |
| Boss API | boss phase effects are ordinary instances: a phase's `enter`/`sustain` effect can carry trails | ownership, orphan cleanup and `live_v1` reconciliation unchanged |
| Beam / Light | priorities (`Light.Priority`), the HERO bump (NORMAL of a HERO effect counts as IMPORTANT), coverage-first lane idea | trails reuse `Light.Priority` instead of a new enum |
| AddonLayers.world / `MeshRenderer` | same render stage (`AFTER_PARTICLES`) and GL state discipline | the addon mesh path is immediate-mode per effect and capped by the effect cap; trails need their own lane and texture runs, so they get a dedicated renderer |
| AddonLayers.post / RimuLib `FxApi` | not used | a fullscreen pass per trail is the wrong tool; trails are geometry |
| StageScene / FrameCoordinator | instance list, interpolated centers, bases, local ages; the profile in use | trails do not use `Plan.effects()` (the effect cap) |
| FrameBudget / quality profiles / AUTO | LOW/BALANCED/HIGH/ULTRA/AUTO and the UNLIMITED test profile select `TrailBudget.Limits` | trail limits are separate from light and effect caps |
| Resource management | the game's `TextureManager` (one texture per PNG, reloads, resource packs) | `TrailTextures` only maps names and remembers missing PNGs |
| `SkySprites` (0.14) | the pattern: persistent `ByteBufferBuilder` + one `DYNAMIC` `VertexBuffer`, a core shader, one `glDrawElements` per run of quads sharing a texture | proven on the target drivers |
| Networking | nothing new | clients rebuild history from synchronized instances (see [Networking](#networking-and-synchronization)) |

### Architectural decisions

1. **World-space batched geometry, not screen passes.** All trails of a frame go into one persistent dynamic vertex
   buffer (format: position, UV, color, normal used as data; 28 bytes per vertex), uploaded once per frame, drawn
   with one call per run of trails sharing texture, blend and depth state. A fullscreen pass per trail would cost a
   full-screen fill per trail; ribbons only touch their own pixels and get depth testing for free.
2. **An independent trail lane.** Every resident instance with trails is *sampled* every frame (so history stays
   correct while an instance is off screen or over the effect cap), and trails compete only with trails for drawing
   (`TrailBudget`). A cheap trail never disappears because an expensive unrelated effect used the effect cap.
3. **History in world space, bounded.** `TrailHistory` is a fixed-capacity ring of primitive arrays per emitter
   (capacity ≤ 256; ~16 KiB at 256), allocated once. Samples are committed by distance, by time while moving, and
   early on direction changes (adaptive). Paths have no history; they are evaluated each frame.
4. **Pure core, thin client.** `TrailHistory`, `TrailMesher` and `TrailBudget` (package `api`) have no Minecraft
   types and are covered by `testTrails` (828 checks). `client/TrailFrame` resolves points, culls, budgets, uploads
   and draws.
5. **Stable orientation.** Camera-facing ribbons take `tangent × view`; when the motion turns parallel to the view they
   blend toward the previous direction (no collapse, no flip). `AXIS` uses `tangent × axis` with the same fallback.
   `TRANSPORT` is a rotation-minimizing frame stored with each sample, so it never twists, never flips and does not
   swim when the camera moves. Sweeps are oriented by their two points: they are the real swept surface.
6. **Culling by the whole trail.** Each trail is tested with the bounds of its entire history (or path) plus its half
   width against the frame's frustum and the instance range: an off-screen anchor can still have a visible trail.
   The test is conservative (an AABB): it may keep a trail slightly behind the camera, it never drops a visible one
   (the opposite of the 0.15 cube-around-sphere mistake is not possible here because the bounds are the geometry).
7. **No new packet.** See [Networking](#networking-and-synchronization). The `end_effect` packet is shared by stops,
   natural ends, anchor removal and range exits, so the client classifies each end instead of clearing blindly.
8. **No compute shaders, GPU simulation or new dependencies.** CPU meshing measured at ~0.19 µs per segment
   (container CPU) is well within budget at the caps below.
9. **Not a material engine.** One core shader (`calamidade_awakening:trail`): texture × vertex color, edge softness,
   intensity, the game's fog, three blend modes. Custom looks come from the addon's PNG (including premultiplied
   textures), gradients, curves and sprite sheets.

### API

All types are in `dev.calamidade_awakening.api.v1`. Exact signatures: [docs/ai/API-REFERENCIA.md](ai/API-REFERENCIA.md).

#### Registration

```java
Effects.register(ID, definition);
Effects.timeline(ID, timeline);            // when trails read phases, tracks or markers
Effects.trails(ID, trail1, trail2, ...);   // 1..8 trails per effect, once
```

Common side (mod constructor). Validation errors are `IllegalArgumentException` with the reason (unknown track,
phase or marker; width on a sweep; out-of-range values; texture not `ns:path.png`).

#### Coordinate spaces and anchors

- **History (motion, sweep, blade) is world space.** A moving entity does not drag its old trail; a teleport starts a
  new strip.
- **Points** resolve like beam ends: `Point.center`/`facing` (instance center, turned by the `Placement`),
  `Point.world`, `Point.anchor`/`anchorEye`/`anchorAim` (the followed entity), `Point.caster*`, and
  `Point.socket(name, right, up, forward)` (a rig anchor).
- **Procedural functions are in the instance frame** (x left, y up, z forward, blocks): `Trail.Motion` (head offset
  of a motion trail, base of a sweep), `Builder.tipMotion` (sweep tip), `Trail.Path` (ribbon points), `Builder.axis`.
- **Track offsets** `OFFSET_X/Y/Z` move a motion head in the instance frame.

#### Sampling

| Setting | Default | Meaning |
|---|---|---|
| `lifetime(ticks)` | 10 | a sample lives this long (1..200) |
| `maxSamples(n)` | 64 | ring capacity (4..256); the oldest go first when full |
| `sampling(minDistance, interval)` | 0.12, 1 | commit after moving `minDistance` blocks, and at least every `interval` ticks while moving (0 = distance only) |
| `adaptive(degrees)` | 6 | a turn above this commits early (corners are kept), 0 = off |
| `breakOn(distance, speed)` | 12, 16 | a jump longer than `distance` in one frame, or faster than `speed` blocks per tick, starts a new strip |
| `smoothing(n)` | 3 | at most n centripetal Catmull-Rom subdivisions on curved segments (none on straight ones) |
| `segments(n)` | 48 | paths only: evaluation density |

Motion and blade functions are sampled at exact sub-steps between frames (up to 8, every ¼ tick), so orbits and
procedural swings keep their shape at low frame rates. Entity points are sampled once per frame and smoothed.

#### Trail age, width and color

Every point has a **normalized age** 0..1 — history: `(now − sampleTime) / lifetime` (0 = live head, 1 = where the
tail ends; the tail is interpolated exactly at age 1, so it recedes smoothly); paths: position inside the visible
span (0 at `HEAD`, 1 at `HEAD − LENGTH`). Time is the game clock with the partial tick: lifetime and decay do not
depend on the frame rate.

- `width(blocks)` × `widthCurve(Curve)` (or `taper(head, tail)`) × the `WIDTH` track. Sweeps take their span from the
  two points; `widthCurve` scales it about `pivot(0..1)` (0 base, 1 tip), so the reach never changes unless asked.
- `color(argb)` or `gradient(argb...)` (1..8 stops head → tail) × `edgeColors(a, b)` (left/right, base/tip) ×
  `colorRamp(...)` read by the `COLOR` track.
- `alpha(Curve)` (default linear 1 → 0) or `fade(in, out)`, × the `ALPHA` track × `weightPhase` × `WEIGHT`.
- `intensity(0..8)` brightens (`INTENSITY` track). The framebuffer is **not HDR**: above 1, additive trails saturate
  toward white; there is no tone mapping of trails.
- `Curve`: `constant`, `linear`, `smooth`, `points(...)`, `smoothPoints(...)`, `taper(head, tail)`.

#### Texture mapping

- `texture("ns:textures/trails/x.png")` from any resource pack; one PNG serves every profile. Without a texture, the
  engine's soft ribbon (`calamidade_awakening:textures/trail/soft.png`). A missing PNG falls back to it and is logged
  once. Smooth filtering by default, `pixelated()` for nearest texels.
- U runs along the trail (head → tail), V across it (left → right).
- `mapping(STRETCH)` (default): the texture spans the trail once. `REPEAT`: repeats every `width / uScale` blocks,
  anchored to the world (the pattern stays where it was emitted). `REPEAT_FROM_HEAD`: repeats, anchored to the head.
- `uvScale(u, v)`, `uvOffset(u, v)`, `uvScroll(perSecond)`, the `U_OFFSET` track.
- Sprite sheets: `frames(count, fps)` with frames **stacked vertically** (so U can still repeat), or the `FRAME` track.
- `softness(0..1)` fades the edges across the width in the shader (no extra texture needed).

#### Composition

| Blend | GL | Use |
|---|---|---|
| `ADDITIVE` (default) | `SRC_ALPHA, ONE` | energy, fire, lightning; order independent |
| `ALPHA` | `SRC_ALPHA, ONE_MINUS_SRC_ALPHA` | ink, smoke, dark slashes |
| `PREMULTIPLIED` | `ONE, ONE_MINUS_SRC_ALPHA` | one texture that both covers (alpha 1, dark) and glows (alpha 0, bright) |

Trails respect world depth (depth test on, depth writes off, two-sided). `throughWalls()` is an explicit opt-in.
Covering blends are drawn first (far to near inside a state group), then additive ones. Fog follows the game's
terrain fog: alpha trails blend toward the fog color, additive and premultiplied ones fade out.

**Extension point.** The look is driven by data (PNG, gradients, curves, blends, sheets). A custom shader per trail is
not part of phase 1: the shared core shader is what keeps every trail in one batch. Addons that need their own
material can still draw with `AddonLayers.world` or a post pass; a material hook is a candidate for the Advanced Beam
phase, where the same need appears.

#### Timeline integration, release and cancellation

| What | How | Behavior |
|---|---|---|
| Emit during a phase | `emitPhase("swing")` | samples only while the phase has weight |
| Emit while a track says so | `track(Param.EMIT, "emit")` | above 0.5 emits |
| Stop emitting | phase or track ends | the history stays and decays by age |
| Animate | `track(Param.WIDTH | ALPHA | INTENSITY | COLOR | HEAD | LENGTH | U_OFFSET | FRAME | OFFSET_* | WEIGHT, "track")` | clamped to the parameter range |
| Clear instantly | `clearAt("marker")` | the history is cleared when the local age crosses the marker |
| Natural end, `Handle.release()` | the instance ends | emission stops; histories fade over their lifetime (orphans, bounded to 128 instances) |
| `Handle.stop()` (a cut) | `onStop(CLEAR)` default / `onStop(FADE)` | cleared at once / left to fade |
| Anchor entity removed (projectile hit, boss death) | — | emission stops, history fades, never stretched to anything |
| Replaced (a new instance of the same effect) | — | independent histories; the old one follows its own end |
| Level / dimension change, logout, `trails` option off | — | every trail cleared |

Example: a sword trail emits in `swing` (start of the swing), stops after the impact, and its remaining geometry
disappears naturally over `lifetime` ticks.

#### Rig anchors and bosses

`Point.socket(name, ...)` uses the pose captured on this client this frame (`AnchorCapture.capture` in the
renderer, as GeckoLib renderers do from a bone matrix), then a provider, a carried capture, then the static
`RigAnchors` spec. **Server-side animated bone poses do not exist**: the server only has `RigAnchors.approximate`
(static spec), and hit detection, damage and collision remain the addon's server code. Trails are purely visual: there
is no client-authoritative damage. GeckoLib stays optional; the lab tests the generic mechanism with a vanilla model
part (an armor stand arm), not GeckoLib.

#### Networking and synchronization

No vertex, sample or history is sent. Each client rebuilds history from the synchronized instance (`event_v2`) and
the movement it observes (entity interpolation, captured poses, the deterministic instance clock for procedural
motion). Consequences:

- **Late joiners / entering range / tracking changes:** history starts when the client starts observing; nothing is
  fabricated. Procedural ribbons and blades are deterministic from the clock, so they match immediately.
- **Packet delay:** trails follow whatever the client sees (the same as every visual).
- **Dimension change:** everything is cleared.
- **`end_effect` classification:** a natural end (timeline at its end), an anchor gone (checked one frame later, so
  the entity removal can arrive) or a player out of range fade; any other end is a cut (`StopMode`).
- **Boss removal / orphan cleanup / `live_v1` reconciliation:** unchanged on the server; on the client they go
  through the same classification.

Guarantee: every client shows the same procedural trails at the same instance time; history trails of entities are
consistent with what each client sees of the entity, not bit-identical between clients.

#### Threads and sides

Registration: common side, mod construction. `Trail.Motion` / `Trail.Path` functions run on the **client render
thread**, several times per frame: keep them pure, allocation free and fast. The server never evaluates trails.

#### Performance implications

Opt-in: with no trail resident, `TrailFrame.render` returns after one pass over the resident instances — no buffer,
upload, bind or draw (`testTrailsGame` "idle"). Cost scales with segments (CPU meshing ~0.19 µs/segment here, 112
bytes per segment uploaded) and with state runs (one draw call each). Use few textures per scene, one blend per look,
and `DECORATIVE` for secondary trails.

### Examples

Every example below is a real file of the VFX Sample, compiled with the sample and checked against this chapter by
`./gradlew checkRecipes`; `/vfxsample trail example <projectile|ribbon|timeline|weapon>` runs them.

#### 1. A simple projectile trail

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/ProjectileTrail.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.phys.Vec3;

/** Example 1 (0.16.0): the simplest projectile trail. One call to register, one to follow the projectile. */
public final class ProjectileTrail {
    private ProjectileTrail() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_projectile_trail");

    /** Common mod constructor. */
    public static void register() {
        Effects.register(ID, new Effects.Definition(60, 2, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        // History of the projectile's position (world space), 12 ticks long, white head fading to blue.
        Effects.trails(ID, Trail.motion(Point.anchor(0, 0, 0)).width(.3f).lifetime(12).taper(0, 1)
            .gradient(0xffffffff, 0xff60b0ff, 0x002060ff).build());
    }

    /** Server: throws a snowball and attaches the trail to it. */
    public static boolean throwFrom(ServerPlayer player) {
        Snowball ball = new Snowball(player.serverLevel(), player);
        ball.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, 1.6f, 0);
        player.serverLevel().addFreshEntity(ball);
        return Effects.follow(ID, ball, Vec3.ZERO).isPresent();
    }
}
```

#### 2. A dual-anchor weapon trail

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/WeaponTrail.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.RigAnchors;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Example 2 (0.16.0): a dual-anchor weapon trail. Two rig sockets ("blade_base", "blade_tip") are resolved every frame;
 * consecutive pairs form the surface the blade really swept. The client pose comes from {@link RigIntegration}
 * (AnchorCapture in a render layer, iron golem arms); without a capture the engine uses the static spec below (it
 * follows the body).
 */
public final class WeaponTrail {
    private WeaponTrail() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_weapon_trail");
    public static final String BASE = "blade_base", TIP = "blade_tip";

    /** Common mod constructor. */
    public static void register() {
        // Static fallback (also what server-side approximations use): right hand and a point ahead of it.
        RigAnchors.define(EntityType.IRON_GOLEM, BASE, RigAnchors.Spec.body(.8, 1.0, .2));
        RigAnchors.define(EntityType.IRON_GOLEM, TIP, RigAnchors.Spec.body(.8, 1.0, 1.4));
        Effects.register(ID, new Effects.Definition(200, 3, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.trails(ID, Trail.sweep(Point.socket(BASE, 0, 0, 0), Point.socket(TIP, 0, 0, 0))
            .lifetime(8).smoothing(4).gradient(0xffffffff, 0xffffc070, 0x00ff4000).build());
        Effects.lights(ID, Light.point(Point.socket(TIP, 0, 0, 0)).color(0xffffa040).intensity(1).radius(4).build());
    }

    /** Server: the trail follows the mob for 10 seconds. */
    public static boolean start(LivingEntity mob) { return Effects.follow(ID, mob, Vec3.ZERO).isPresent(); }
}
```

#### 3. Procedural ribbons

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/RibbonPath.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Placement;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Timeline.Easing;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Example 3 (0.16.0): procedural ribbons. A curved slash revealed along an arc by the HEAD track (no entity travels
 * along it), and a custom path function: an energy arc between two hands, bulging upward.
 */
public final class RibbonPath {
    private RibbonPath() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_ribbon_path");

    /** Common mod constructor. */
    public static void register() {
        Effects.register(ID, new Effects.Definition(30, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.timeline(ID, Timeline.builder(30).track("head", keyframe(0, 0f), keyframe(8, 1.5f, Easing.EASE_OUT)).build());
        Effects.trails(ID,
            // Instance frame: x left, y up, z forward. A 160-degree arc 3 blocks around the caster, at chest height.
            Trail.path(Point.center(0, 1.2, 0), Trail.Paths.arc(3, 80, -160)).facing(Trail.Facing.AXIS)
                .width(.8f).span(0, .5f).track(Trail.Param.HEAD, "head").gradient(0xffffffff, 0xffa0e0ff, 0x002080ff).build(),
            Trail.path(Point.center(0, 1.2, 0), (s, t, out) -> {
                out[0] = -1.5 + 3 * s;                      // from the right hand to the left hand
                out[1] = Math.sin(s * Math.PI) * .8;        // bulging upward
                out[2] = .6 + .1 * Math.sin(t.localAge() * .8 + s * 9);
            }).segments(32).width(.15f).color(0xffd0a0ff).alpha(Trail.Curve.constant(1)).build());
    }

    /** Server: in front of the player, turned with their look. */
    public static boolean start(ServerPlayer player) {
        return Effects.start(ID, player.serverLevel(), Placement.at(player.position(), player.getYRot(), 0).withCaster(player)).isPresent();
    }
}
```

#### 4. A Timeline-controlled trail

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/TimelineTrail.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Placement;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Timeline.Easing;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Example 4 (0.16.0): a trail controlled by the timeline. Emission only in the "swing" phase, then the remaining
 * history fades by itself; width, opacity and color animate with tracks; "reset" clears the history instantly. The
 * blade is procedural ({@link Trail#blade}), so the arc is exactly in sync with the phases (the damage cue would use
 * the same "impact" marker on the server).
 */
public final class TimelineTrail {
    private TimelineTrail() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_timeline_trail");

    static final Timeline TIMELINE = Timeline.builder(60)
        .phase("swing", 10, 18, 0, 1)
        .track("angle", keyframe(0, 140f), keyframe(10, 150f), keyframe(18, -40f, Easing.EASE_OUT), keyframe(60, -40f))
        .track("width", keyframe(10, .6f), keyframe(14, 1.2f, Easing.EASE_OUT), keyframe(18, 1f))
        .track("heat", keyframe(10, 0f), keyframe(18, 1f))
        .marker("impact", 16)
        .marker("reset", 50)
        .build();

    /** Common mod constructor. */
    public static void register() {
        Effects.register(ID, new Effects.Definition(60, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.timeline(ID, TIMELINE);
        Trail.Motion base = blade(.4), tip = blade(2.8);
        Effects.trails(ID, Trail.blade(Point.center(), base, tip).lifetime(20).emitPhase("swing").clearAt("reset")
            .track(Trail.Param.WIDTH, "width").track(Trail.Param.COLOR, "heat")
            .colorRamp(0xff80c0ff, 0xffffffff, 0xffff8040).fade(0, .8f).build());
    }

    /** A point at {@code distance} along a blade whose angle (degrees) comes from the "angle" track. */
    static Trail.Motion blade(double distance) {
        return (t, out) -> {
            double a = Math.toRadians(t.value("angle"));
            out[0] = distance * Math.cos(a);
            out[1] = 1.4 + distance * Math.sin(a) * .8;
            out[2] = .5 + distance * Math.sin(a) * .6;
        };
    }

    /** Server. */
    public static boolean start(ServerPlayer player) {
        return Effects.start(ID, player.serverLevel(), Placement.at(player.position(), player.getYRot(), 0).withCaster(player)).isPresent();
    }
}
```

#### 5. GeckoLib-compatible rig integration (generic capture)

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/RigIntegration.java -->
```java
package example.vfxsample.trails.examples;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.calamidade_awakening.api.v1.client.AnchorCapture;
import net.minecraft.client.model.IronGolemModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Example 5 (0.16.0), client only: feeding a trail with the real animated pose of a rig. The renderer reports where it
 * drew the hand and the blade tip this frame with {@link AnchorCapture#capture}; {@link WeaponTrail}'s sockets then
 * follow the actual animation (vanilla iron golem arms here, which swing as it walks and attacks).
 *
 * <p>GeckoLib is optional and not a dependency: in a GeoEntityRenderer, do the same in the bone callback of the
 * weapon bone (after the bone's transforms are applied to the PoseStack), calling
 * {@code AnchorCapture.capture(entity, "blade_tip", poseStack.last().pose())} for each socket, guarded by
 * {@code AnchorCapture.wanted(entity, name)}. The pose is visual only; damage uses server data
 * ({@code RigAnchors.approximate}).
 */
public final class RigIntegration {
    private RigIntegration() {}

    /** EntityRenderersEvent.AddLayers (client mod bus). */
    @SuppressWarnings("unchecked")
    public static void layers(EntityRenderersEvent.AddLayers event) {
        var renderer = event.getRenderer(EntityType.IRON_GOLEM);
        if (renderer instanceof LivingEntityRenderer<?, ?> living)
            ((LivingEntityRenderer<IronGolem, IronGolemModel<IronGolem>>) living)
                .addLayer(new Sockets((LivingEntityRenderer<IronGolem, IronGolemModel<IronGolem>>) living));
    }

    /** Draws nothing: captures the hand (blade base) and a point one block ahead of it (blade tip). */
    static final class Sockets extends RenderLayer<IronGolem, IronGolemModel<IronGolem>> {
        Sockets(LivingEntityRenderer<IronGolem, IronGolemModel<IronGolem>> parent) { super(parent); }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, IronGolem golem, float limbSwing,
                           float limbAmount, float partial, float age, float headYaw, float headPitch) {
            boolean base = AnchorCapture.wanted(golem, WeaponTrail.BASE), tip = AnchorCapture.wanted(golem, WeaponTrail.TIP);
            if (!base && !tip) return;
            pose.pushPose();
            var root = getParentModel().root();
            root.translateAndRotate(pose);
            root.getChild("right_arm").translateAndRotate(pose);
            pose.translate(0, 26 / 16f, 0);                        // model units: down the arm to the fist
            if (base) AnchorCapture.capture(golem, WeaponTrail.BASE, pose.last().pose());
            pose.translate(0, 0, -1.2f);                           // a blade 1.2 blocks ahead of the fist
            if (tip) AnchorCapture.capture(golem, WeaponTrail.TIP, pose.last().pose());
            pose.popPose();
        }
    }
}
```

#### 6. A combined boss effect with trails and lights

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/BossCleave.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Example 6 (0.16.0): a boss attack combining trails and lights. Use it as a phase's enter effect
 * ({@code Boss.builder(...).phase("rage", p -> p.enter(BossCleave.ID))}) or start it with {@code Effects.follow(boss, ...)}:
 * the trails follow the boss's weapon sockets, a CRITICAL light marks the danger area on the ground before the hit, and
 * a decorative ember trail drops first under budget pressure. Damage stays in a server cue on "impact".
 */
public final class BossCleave {
    private BossCleave() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_boss_cleave");

    /** Common mod constructor (after the boss's rig anchors are defined, see {@link WeaponTrail}). */
    public static void register() {
        Effects.register(ID, new Effects.Definition(50, 6, 0xffff3020, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withPriority(Effects.Priority.HERO));
        Effects.timeline(ID, Timeline.builder(50).phase("telegraph", 0, 22, 4, 2).phase("cleave", 22, 30, 0, 2)
            .track("danger", keyframe(0, 0f), keyframe(20, 1f), keyframe(24, 0f)).marker("impact", 27).build());
        Point base = Point.socket(WeaponTrail.BASE, 0, 0, 0), tip = Point.socket(WeaponTrail.TIP, 0, 0, 0);
        Effects.trails(ID,
            Trail.sweep(base, tip).lifetime(12).emitPhase("cleave").priority(Light.Priority.IMPORTANT)
                .gradient(0xffffffff, 0xffff6030, 0x00800000).intensity(1.8f).build(),
            Trail.motion(tip).width(.25f).lifetime(30).emitPhase("cleave").priority(Light.Priority.DECORATIVE)
                .gradient(0xffffa040, 0x00ff2000).build());
        Effects.lights(ID,
            Light.disc(Point.facing(0, 0, 3), 3).color(0xffff2010).intensity(1.5f).priority(Light.Priority.CRITICAL)
                .track(Light.Param.WEIGHT, "danger").build(),
            Light.point(tip).color(0xffff7030).intensity(2).radius(6).weightPhase("cleave").build());
    }
}
```

### Budgets and quality

Trail limits are their own (`TrailBudget.Limits`), selected by the profile in use (AUTO included) and scaled by the
client option `quality.trailDetail` (25..200 %, default 100). Absolute maxima: 256 trails, 32 768 segments, 96 draw
calls.

| Profile | Trails drawn | Segments | Draw calls | Max subdivisions | Simplify angle | CPU ceiling | Vertex buffer at cap |
|---|---|---|---|---|---|---|---|
| LOW | 64 | 2 500 | 16 | 1 | 6° | 1.0 ms | 273 KiB |
| BALANCED | 128 | 6 000 | 32 | 2 | 3° | 1.5 ms | 656 KiB |
| HIGH | 192 | 12 000 | 48 | 3 | 1.5° | 2.5 ms | 1.3 MiB |
| ULTRA | 256 | 18 000 | 64 | 4 | 0.75° | 3.0 ms | 1.9 MiB |

Per trail: ≤ 256 samples (~16 KiB), ≤ 2 048 polyline points after subdivision. Per instance: ≤ 8 trails. Orphans
(fading after the instance ended): ≤ 128 instances.

**How the defaults were derived.** Measured mesher cost ~0.19 µs per segment (`testTrails` MEASURE, container CPU)
plus ~0.1 µs per segment for the buffer writes; the CPU ceilings of 1–3 ms therefore hold ~3 000–10 000 segments
on this CPU and about twice that on a desktop CPU. A busy combat scene in the lab (sword + projectile + integration)
uses 100–300 segments; the stress scene (192 trails) uses 3 000–7 000. Trail **counts** are generous because a trail
costs its segments, not a draw call (runs are shared); the count cap protects the sampling cost of resident trails.
The light budgets were not copied.

**Coverage first — degradation order** (`TrailBudget.allocate`), applied to the lowest priority, farthest trails
first: (1) fewer subdivisions; (2) no subdivision, straight runs simplified (corners and discontinuities kept);
(3) stronger simplification — the retained history is not shortened, the reach and shape stay; (4) only then
DECORATIVE trails are dropped, then NORMAL ones. IMPORTANT and CRITICAL trails are never dropped by the segment budget.
Above the profile's trail **count** cap, the lowest-priority, farthest trails are not drawn (counted as rejected).
A level rises at once and falls only after 30 calm frames (no oscillation); a CPU governor raises a floor level
while the preparation time stays above the profile ceiling for 10 frames and lowers it after 120 calm frames.
Texture animation costs nothing extra (UVs on the CPU), so it is never degraded.

### F7 page 4: trails

F7 now has four pages; the fourth shows: resident, rendered, culled, simplified, rejected by budget, orphans fading;
ended naturally (total), rejected (total), cleared by stops, cleared at markers; samples, segments, vertices, draw
calls, textures; buffer KiB, uploads (frame and total), CPU preparation time and the limits in use. With no trail:
"Trails: none resident (no cost)".

### Trail Laboratory

`/vfxsample trail <demo>` (VFX Sample 1.15.0, `example.vfxsample.trails.TrailLab`); scenes start 8 blocks ahead of
the player, facing them.

| Command | Shows |
|---|---|
| `sword` | swept surface between two sockets captured every frame from a **real animated model part** (armor stand right arm, server-animated pose, 1.8 scale), with a light on the tip. Generic capture mechanism, **not GeckoLib** |
| `projectile` | fire (additive, scrolling) and smoke (alpha, repeat) trails and a light following a real arrow |
| `dash` | **simulated** anchor: a procedural zig-zag dash with an electric 4-frame sprite sheet |
| `spiral` | two procedural helices revealed by the `HEAD` track, rotation-minimizing frame, scrolling runes |
| `orbit` | three orbiting motion trails (exact sub-steps) and a procedural band |
| `textured` | repeat-mapped runes with UV scrolling and a gradient, plus a premultiplied slash |
| `fade` | ink style: emits 0–40 and 70–110 ticks, decays in between, cleared instantly at tick 95 (`clearAt`) |
| `discontinuity` | an anchor that teleports 7 blocks every second: no ribbon joins the positions |
| `integration` | a timeline-driven procedural blade (ink + energy), a CRITICAL light cookie and a beam at the impact |
| `stress <4..192> [spread|clustered]` | 4 trails per instance (script source, so the player's limits are untouched) |
| `example <projectile|ribbon|timeline|weapon>` | the compiled usage examples |
| `stop` | ends the scenes and removes the armor stands |

Textures are original and generated by `python3 scripts/make_trail_textures.py` (byte-identical): `ink.png`,
`fire.png`, `electric.png` (4-frame sheet), `runes.png`, `slash.png` (premultiplied), and the engine's `soft.png`.

| | |
|---|---|
| ![sword](trail-previews/sword.jpg) sword (captured rig) | ![projectile](trail-previews/projectile.jpg) projectile |
| ![spiral](trail-previews/spiral.jpg) spiral | ![orbit](trail-previews/orbit.jpg) orbit |
| ![textured](trail-previews/textured.jpg) textured | ![discontinuity](trail-previews/discontinuity.jpg) discontinuity |
| ![fade](trail-previews/fade-emitting.jpg) fade, emitting (ink) | ![fade](trail-previews/fade-decaying.jpg) fade, decaying |
| ![integration](trail-previews/integration.jpg) integration | ![dash](trail-previews/dash.jpg) dash (simulated anchor) |

Quality profiles, same scene (stress 192, spread; llvmpipe):

![profiles](trail-previews/profiles-stress.jpg)

### Validation

| Check | Command | Result (this branch) |
|---|---|---|
| Pure trail tests: geometry (straight, curved, rapid rotation, dual-anchor reconstruction, repeated points, zero-length segments, orientation, UV continuity, width and taper, finite output), sampling (frame-rate-independent lifetime, high speed, adaptive density, history limits, teleports, tick/frame-rate stability), life cycle, budget, mesher cost | `./gradlew testTrails` (also in `checkBudget`) | 828 checks pass |
| In game, one client launch with the lab | `xvfb-run -a ./gradlew testTrailsGame` | 60 checks pass |
| Build regressions: API compatibility, API docs, shaders (the trail core shader with the game's `fog.glsl`), recipes, version | `./gradlew build` | green |
| Server and Terrain API regression | `./gradlew testGame` | 82 checks pass |
| End-of-instance life cycle | `xvfb-run -a ./gradlew testOrphans` | 10 checks pass |
| Light Engine compatibility | `xvfb-run -a ./gradlew testLight` | 17 checks pass |

Software rendering (Mesa llvmpipe) proves correctness and trends only; no GPU performance is claimed.

### Performance observations

Measured on llvmpipe in a container (frame times are dominated by software rasterization; use them as trends):

- Idle: zero uploads, zero draw calls, zero resident trails.
- Single demos: 13–285 segments, 1–3 draw calls, 0.1–0.4 ms CPU preparation.
- Stress, 192 trails in 48 instances: 1 draw call (one texture), ~820 (LOW) to ~7 600 (ULTRA) segments; CPU
  preparation 0.8–2.9 ms. LOW and BALANCED draw 64 and 128 of the 192 (their count caps keep the highest-priority,
  nearest trails); HIGH and ULTRA draw all 192. On this slow CPU the governor keeps the drawn trails simplified at
  every profile rather than removing more of them.
- Mesher: ~0.19 µs per segment; history: 16 KiB per 256-sample emitter; ULTRA buffer at cap: 1.9 MiB.

### Physical GPU procedure (RTX 4060)

Use the existing recording infrastructure (F7, `/calamidade_client record <s>` CSV, `docs/TESTE-REAL.md`):

1. Build: `./gradlew dist` and `./gradlew -p examples/vfx-sample build`; install `calamidade_awakening-0.16.0.jar`,
   `vfx-sample-1.15.0.jar` and RimuLib 1.3.0. 1920 × 1080, VSync off, render distance 12, flat creative world, night.
2. Baseline: no effect, `/calamidade_client record 20` (idle cost must equal 0.15.0).
3. For each profile (F8: LOW, BALANCED, HIGH, ULTRA), from the same spot and look:
   `/vfxsample trail stress 192 spread`, wait 5 s, `/calamidade_client record 20`, F7 page 4 screenshot; repeat with
   `clustered`; then `/vfxsample trail stop`.
4. Combat scene: `/vfxsample trail sword`, `/vfxsample trail integration` (repeat every 4 s), `/vfxsample coverage arena`
   together (trails + 192 lights), record 20 s per profile.
5. Report p50/p95 frame time per profile, F7 trail CPU ms, segments, draw calls, and whether any trail flickered or
   changed shape between profiles. Expected: no visible change of reach or shape; LOW simpler, never empty.

### Known limitations

- **Not HDR.** Brightness above 1 saturates; there is no bloom of trails unless an addon adds a post pass.
- **Rig poses are client side.** Sockets use what the renderer captured; entities not rendered this frame use the
  carried pose or the static spec. Server code never sees animated bone poses.
- **History reflects what each client saw.** A client that joins late or regains an entity after tracking loss starts
  a fresh history; pose updates at 20 Hz (like the armor stand arm) are smoothed, not reconstructed.
- **Through walls is global per trail.** No partial occlusion effects (silhouettes) in phase 1.
- **One shared shader.** No per-trail custom shader in phase 1 (see Extension point).
- **Lights pass interaction.** The engine lights pass runs after world geometry and may tint the pixels behind a trail
  (trails do not write depth); trails themselves are not lit.
- **Translucency order** is per trail (far to near inside a state group), not per triangle; overlapping alpha trails of
  different textures may sort imperfectly. Additive trails are order independent.
- **The end classification** is a heuristic over the existing packet (natural end, anchor gone, out of range → fade).
  A `Handle.stop()` issued in the last 3 ticks of an effect's timeline (non-sustained, or sustained and already
  released) is treated as a natural end and fades.
- **Physical GPU benchmarks of 0.16.0 are pending**; only llvmpipe trends were measured.

### Future Combat VFX integration

Reusable pieces already shaped by phase 1 needs (none extracted speculatively):

| Need of a future phase | Phase 1 piece | Status |
|---|---|---|
| Dynamic geometry, batching, texture runs | `TrailFrame` buffer + run pattern (from `SkySprites`) | reusable as is for decals and particles; extract when phase 2 needs it |
| Texture caching and animation (sheets, scrolling) | `TrailTextures` (game `TextureManager`), CPU UV animation | same |
| Curves of a 0..1 parameter | `Trail.Curve` | public, usable by any API |
| Priorities and coverage-first budgets with hysteresis | `TrailBudget` (levels, governor), `Light.Priority` | the pattern applies to particles and decals |
| Life cycle (natural end vs cut, orphans) | `TrailFrame.stopped/classify` | the same classification will be needed by decals and particles |
| Diagnostics | F7 pages | each phase adds a page |

Not implemented: decals, surface FX, impact frames beyond the existing `Effects.Impact`, distortion, a particle
engine, advanced beams. They remain phases 2–5.

<a id="cap13"></a>

## 13. Emission: shared emissive composition (0.16.1, experimental)

Engine **0.16.1 Experimental** (hotfix part A on top of 0.16.0 Combat VFX phase 1), VFX Sample **1.15.1**, Minecraft
1.21.1, NeoForge 21.1.267, RimuLib 1.3.0. Branch `claude/elegant-davinci-pe8a54`. Additive public API, no network
change. Part B (celestial body removal and replacement) is separate and **not** part of this chapter.

### 1. The problem and where it came from

Trails, beams and lights were technically correct but often looked like flat colored geometry. The investigation found
causes in the renderer itself, not only in the demonstration materials:

| Where | What happened |
|---|---|
| `trail.fsh` (0.16.0) | `rgb = texture × vertexColor × intensity`, all in display (sRGB) space, then added. Above 1 each channel clipped on its own, so a saturated cyan `(0.33, 0.67, 1) × 3` became `(1, 1, 1)`: intensity bought white, not luminance. |
| Trail vertices | Colors are 8-bit sRGB per vertex and interpolated in display space; a red→green gradient dips to a dark olive in the middle (the pure test measures a 50% luminance dip). |
| Trail cross-section | One flat band with a soft edge (`smoothstep` on the edge distance): no core, no colored interior, no halo outside the geometry. |
| `beams.fsh` | Fixed white core, `scene + light` then the 8-bit frame clips per channel; the only way to look brighter was to wash out. |
| `lights.fsh` EMISSIVE | Light summed in display space, then the excess above white was always spilled into the other channels (`over × 0.5`): every strong projection turned white, and high intensity flattened the cookie's detail. |
| RimuLib 1.3.0 | Its post chain ping-pongs in `RGBA16F` (values above 1 survive between passes) but the final composite writes the game's 8-bit frame. Its bloom is screen-wide (`ScreenFx.bloom`, prefilter by "light added by the passes"); it cannot select individual effects, and trails are drawn as world geometry before it, so they are part of the "original" image it compares against. |

What did **not** cause it: the trail geometry, history, sampling and budgets (unchanged), and the quality profiles.

### 2. Three separate concepts

1. **Emissive appearance** — how the effect itself glows: the new `Emission` (this chapter). Drawn even when no light is
   cast on the world.
2. **Optical diffusion** — glow around bright things: the **analytic halo** of an `Emission` (always available, inside
   the effect's own draw) and, for trails, the opt-in **shared selective bloom** (§6).
3. **Illumination** of surrounding surfaces — only `Light` does it. An emissive trail never creates lights by itself;
   lights stay a separate, budgeted choice (`Effects.lights`). No automatic light linking was added.

### 3. API (actual signatures)

```java
public final class Emission {                       // dev.calamidade_awakening.api.v1
    public static final float MAX_INTENSITY = 16f, MAX_SPREAD = 4f, MAX_BLOOM = 4f;
    public static final int MAX_STOPS = 8;
    public enum Falloff { SHARP, LINEAR, SMOOTH, GAUSSIAN, EXPONENTIAL, INVERSE_SQUARE }
    public enum Mask { NONE, ALPHA, LUMINANCE, CHANNELS }
    public enum Param { CORE_INTENSITY, CORE_WIDTH, HALO_INTENSITY, HALO_SPREAD, BODY, WHITE_HOT, BLOOM, OFFSET, GAIN, BACKDROP }
    public record State(float coreIntensity, float coreWidth, float haloIntensity, float haloSpread, float body,
                        float whiteHot, float bloom, float offset, float gain, float backdrop) {}

    public static Builder builder();
    public static Emission none();                 // body only: linear light + hue-preserving tone, nothing added
    public static Builder neon(int argb);          // starting points, fully adjustable
    public static Builder plasma(int argb);

    public static final class Builder {
        Builder core(int argb, float intensity);    // 0..16, linear light
        Builder coreWidth(float fraction);          // 0..1 of the half-width
        Builder coreFalloff(Falloff value);
        Builder halo(int inner, int outer, float intensity, float spread);   // spread 0..4 half-widths past the edge
        Builder haloFalloff(Falloff value);
        Builder falloff(Falloff core, Falloff halo);
        Builder body(float intensity);              // the host's own color, 0..16
        Builder along(Trail.Curve curve);           // emission intensity head→tail / start→end (opacity independent)
        Builder across(Trail.Curve curve);          // emission across: 0 left edge (sweep base) .. 1 right edge (tip)
        Builder offset(float value);                // core moved across, -1..1
        Builder gradient(int... argb);              // longitudinal tint of core and halo, 1..8 stops, linear light
        Builder whiteHot(float amount);             // 0 hue preserving .. 1 overexposed
        Builder backdrop(float amount);             // 0..1 darkening behind the body (trails, beams)
        Builder bloom(float strength, float radius);// opt-in selective bloom (trails), 0..4, 0..1
        Builder mask(Mask value);                   // what the trail texture controls
        Builder track(Param param, String track);   // Timeline animation
        Emission build();
    }
    // getters for every setting, sample(Timeline.Sampler), validate(Timeline), maxSpread(), blooms(),
    // gradientLinear(t, out), and the color helpers toLinear(int), toDisplay(float), linear(int, float[]),
    // linearRamp(int[], float, float[])
}

Trail.Builder emission(Emission value);   Trail.emission()      // null = the 0.16.0 path
Beam.Builder  emission(Emission value);   Beam.emission()       // null = the 0.9 look
Light.Builder emission(Emission value);   Light.emission()      // null = the 0.15 look
```

Every setter validates its range (`IllegalArgumentException` with the reason), like the rest of the API. Tracks are
checked against the host effect's timeline by `Effects.trails/beams/lights` through the host's `validate`.

#### Defaults and intent

`Emission.builder().build()` and `Emission.none()` add nothing: body 1, no core, no halo, white-hot 0, no bloom, mask
`ALPHA`. A white core is never imposed: `core(0xffffffff, …)` is a choice, `neon(argb)` uses a core of the same hue.
Saturated, subtle, sharp, soft, asymmetric and non-emissive looks are all expressible; there is no fixed "neon" style.

### 4. The composition model

For a transverse coordinate `d` (0 on the core line, 1 at the visible edge of the shape, beyond for the outer halo),
in **linear light**:

```
core  = coreColor × coreIntensity × falloff(d / coreWidth)
halo  = mix(inner, outer, h) × haloIntensity × (d ≤ coreWidth ? 1 : falloff(h)),   h = (d − coreWidth) / (1 + spread − coreWidth)
body  = hostColor × body                                    (inside the shape)
light = (core + halo) × across(x) × along(t) × tint(t) + body
```

Falloffs all start at 1 and reach exactly 0 (`EmissionMath.falloff`, mirrored in GLSL); the pure tests check
monotonicity and continuity (largest step per 1/1000 of the radius) and continuity of the whole profile across the core
edge.

**Tone (display).** Colors below 0.6 pass unchanged (the creator's exact colors at ordinary intensity). Brighter light
is compressed by its **largest channel** with a Reinhard shoulder, so channel ratios — hue and saturation — are kept
at any intensity (`(0, 0.5, 1) × 100` stays a pure azure). `whiteHot` then moves `w = whiteHot × (1 − e^(−1.5 × excess))`
of the result toward neutral: 0 never washes out, 1 behaves like an overexposed camera. The shoulder keeps gradation at
high energy (2× ≈ 0.91, 10× ≈ 0.98), so a hot core still reads brighter than its body. The result is converted to
display with the exact sRGB transfer.

**Intensities.** Core, halo and body intensities are linear energy. The host's own brightness (trail `intensity`, beam
and light intensity and weight) multiplies core and halo linearly; the trail body keeps the 0.16.0 meaning of the trail
intensity (a display brightness, applied as `intensity^2.2`). Practical rule: with an emission keep the host intensity
near 1 and put the energy in the emission (a beam at intensity 4 *and* a core of 2.5 is ten times the energy and reads
as a saturated flat band).

**Backdrop.** Additive light can only brighten, so over a bright daytime sky any saturated color drifts toward white.
`backdrop(0.2..0.5)` darkens what lies behind the body first; the outer halo never darkens.

### 5. Trails

* **Path selection.** A trail without an emission is meshed and drawn exactly as in 0.16.0 (same shader branch, same
  blend). With an emission, each vertex carries its emission row and its normalized age in a new `UV2` attribute
  (`TrailBudget.VERTEX_BYTES` 28 → 32), and the fragment shader reads the trail's row from a small `RGBA32F` texture
  (`TrailEmission`, 41 texels per drawn emissive trail: parameters, linear colors × intensities, the across curve and two
  16-entry tables — longitudinal tint × intensity and the body gradient in linear light). Rows are rebuilt every frame
  (timeline tracks), the per-trail constant tables are cached. No trail gets its own draw call or shader.
* **Halo geometry.** An outer halo widens the same quad by `1 + spread` around the center line (motion and path
  ribbons) or past the tip only (sweeps: a halo past the hilt would cross the pivot and fold consecutive quads). The
  shader maps the widened quad back to body coordinates, so the body, its texture (V is recomputed from the body
  coordinate, frames included) and a sweep's real swept surface stay exactly where they were. Bounds and frustum
  culling include the halo. LOW caps the spread at one half-width instead of dropping it.
* **Blending.** Every emissive trail uses the premultiplied function (`ONE, ONE_MINUS_SRC_ALPHA`): an additive trail
  writes alpha 0 (identical to additive light) or its backdrop; `ALPHA` and `PREMULTIPLIED` trails keep their covering
  body (ink, smoke, dark energy) with core and halo added on top, so `across(Curve.points(1, .25f, 0, 0, 0, .25f, 1))`
  gives a dark trail with luminous rims.
* **Texture masks.** `ALPHA` (default): holes do not glow. `LUMINANCE`: bright texels glow. `CHANNELS`: red drives the
  core, green the halo, blue the body (alpha = coverage); scrolling (`uvScroll`) or sprite sheets animate the luminous
  regions (lab demo `mask`, texture generated by `scripts/make_emission_textures.py`).
* **Longitudinal vs transverse.** The trail gradient is the body color along the lifetime; `Emission.gradient` tints
  core and halo along it; `along` is the head-to-tail emission decay, independent of the opacity curve; `across` and
  `offset` distribute emission across the width (asymmetric weapon sweeps).

### 6. Selective bloom (trails)

RimuLib 1.3.0 offers no per-effect render targets and its bloom is global, so the engine owns a small shared glow
buffer (`EmissionGlow`):

1. Only trails whose emission has `bloom > 0` contribute. Runs that contain at least one such trail are drawn a second
   time into an `RGBA16F` buffer the size of the frame, with the frame's own depth attached read-only (the glow is
   occluded exactly like the trail). Non-blooming rows discard there. Energy is tone-bounded before it spreads (a very
   intense core blooms like a merely bright one), alpha carries luminance × radius.
2. A 13-tap downsample chain (`emission_bloom_down`, one pass per mip level, each a quarter of the previous) builds a
   stable, alias-free pyramid (a box `glGenerateMipmap` pulsed and lumped along moving lines; see §10).
3. One full-screen composite (`emission_bloom`) reconstructs each level with a cubic B-spline, weights the levels
   around the energy-weighted radius of the neighbourhood and adds the glow once (`ONE, ONE`).

One buffer, one chain and one composite per frame whatever the number of glowing trails; no allocation before the first
glowing trail; release after 600 idle frames, on resource reload and at logout. Levels per profile: LOW none (analytic
halo only), BALANCED 4 (strength × 0.85), HIGH 5, ULTRA 6; × the screen-effects accessibility intensity.

**What it is not:** this is genuinely selective, but it is not an HDR pipeline. The glow is computed in linear light and
tone mapped before it is added to the game's 8-bit frame; beams use their analytic halo (they are already screen-space,
distance-based glow), lights illuminate surfaces and never bloom.

### 7. Beams

`Beam.Builder.emission`: the beam keeps its widths (core width = core, halo width = visible edge), pulses, wave,
noise, reveal and attached-to-viewer behavior. The emission gives the core its color and falloff, a colored body (the
beam's halo color × `body`, smooth radial falloff), an inner-to-outer halo reaching `spread` past the halo width,
longitudinal tint and intensity from start to end, `whiteHot` and `backdrop`. Emissive beams are summed separately and
composed over the scene in linear light with the hue-preserving tone; pixels without emissive light are untouched.
Emission core width, offset, across, mask and bloom do not apply to beams.

### 8. Lights

`Light.Builder.emission` is opt-in per light; the 0.15 Light Engine (five phases, budgets, tiles, atlases, coverage
first, culling) is unchanged, and lights without an emission keep their exact path. The profile runs across the light:
from the center of a spot or projector image to its edge, otherwise along the distance-gradient position. The body is the
light's own color and distance gradient, linearized. **EMISSIVE** lights tone *color × attenuation* per light, then
multiply by the cookie coverage, so the hue stays saturated, white appears only where `whiteHot` asks, and the cookie's
detail survives any intensity; the emissive sum is then composed over the lit scene in linear light. **OVERRIDE** tones
its target. ADD, SOFT and SUBTRACT keep their composition and only take the colored profile.

Trade-off, measured in the preview and in game: where the 0.15 path made partial cookie strokes look bright by clipping
them, the emissive path keeps them proportional to their coverage. The image keeps its detail; thin, low-coverage cookies
read less bold at the same intensity (raise the cookie contrast or the intensity, which now stays meaningful up to 8).

### 9. Quality, budgets and cost

* Trail, light and beam budgets are **unchanged**. The vertex grows 4 bytes for every trail (the format is shared).
* Emissive trails cost one data-texture row each (41 texels), a heavier fragment shader (about a dozen `texelFetch`)
  and the halo's extra fill; blooming adds one draw per run that contains a blooming trail, one downsample chain and one
  full-screen composite per frame.
* Measured under llvmpipe (software rendering, 1280 × 720, trend only, not GPU performance), `testTrailsGame`:
  64 non-emissive trails ~30 ms per frame; 64 emissive trails with bloom ~140 ms per frame, CPU preparation ~1–11 ms
  (noisy: llvmpipe rasterizes on the same CPU). Per-pixel work dominates on a software rasterizer; physical GPU cost
  is pending the maintainer's manual testing.
* LOW keeps the composition and drops the bloom; BALANCED reduces the bloom before anything is removed.

### 10. Rendering architecture decisions

* **Shared GLSL, one source.** `shaders/include/calamidade_emission.glsl` (core shaders, `#moj_import`) and a
  byte-identical `shaders/fx/calamidade_emission.glsl` (RimuLib passes, `#include`); `EmissionCheck` fails the build if
  they differ, and `EmissionMath` mirrors the functions in Java for the pure tests.
* **Rows, not uniforms or draw calls.** Per-trail styles live in a data texture indexed per vertex, so styles never break
  batching.
* **Selective bloom in the engine, not in RimuLib.** No dependency added; no pass per effect; idle cost zero.
* **Lessons from the in-game run** (kept as regression checks): `BufferUploader.drawWithShader` resets `Sampler0..11`
  from `RenderSystem`'s shader textures, so a texture set with `ShaderInstance.setSampler` before it is replaced (the
  first run composited the block atlas over the screen); full-screen engine draws set `RenderSystem.setShaderTexture(0)`
  and every bind goes through `GlStateManager`. `testTrailsGame` probes the night sky of every blooming capture.

### 11. Laboratory and compiled examples

`/vfxsample emission <demo>` (VFX Sample 1.15.1, `example.vfxsample.emission.EmissionLab`): comparison demos draw three
identical copies of the same procedural geometry with the same timing — left the 0.16.0 path, center the emission,
right bloom or a named variant — 9 blocks ahead of the player (12 for beams, cookies, combined and the examples).

| Command | Shows |
|---|---|
| `neon`, `plasma`, `fire`, `dark` | saturated neon (no white), white-hot plasma, textured fire with a luminance mask, ink with a violet rim |
| `sharp` | 0.16.0 / sharp blade / soft glow, same colors |
| `gradients` | linear-light longitudinal gradient / plus a transverse gradient and an offset core |
| `mask` | CHANNELS texture without emission / LUMINANCE on an animated sheet / scrolling CHANNELS + bloom |
| `sweep` | procedural weapon sweep, asymmetric emission toward the tip |
| `timeline` | emission tracks heating a neon into white-hot plasma (core, white-hot, spread, bloom) |
| `beam` | 0.16.0 beam / saturated emissive beam / white-hot beam with backdrop |
| `cookie` | 0.16.0 EMISSIVE projection ×4 / emission ×4 / emission ×8 |
| `combined` | emissive sweep with bloom, emissive beam, independent environmental lights |
| `example trail\|beam\|cookie` | the three compiled examples below |
| `stress <count>` | `count` emissive trails with bloom (4 per instance) |
| `list`, `stop` | |

Day and night: `/time set day|night` (the in-game test captures both from the same place and look).

Compiled examples (built with the sample, `examples/vfx-sample/src/main/java/example/vfxsample/emission/examples/`):

```java
// NeonTrail.java — a luminous trail without a custom shader
public static final Emission NEON = Emission.builder()
    .core(0xffff50d8, 3f).coreWidth(.35f)                 // saturated magenta core: no white imposed
    .halo(0xffd040ff, 0xff5010c0, 1.2f, .9f)               // inner violet-pink to outer deep violet, 0.9 past the edge
    .body(.6f)                                             // the trail's own gradient glows at 60%
    .along(Trail.Curve.points(1, .6f, 0))                  // emission decays head to tail
    .backdrop(.35f)                                        // keeps the hue over a bright sky
    .bloom(.7f, .5f)                                       // shared selective bloom
    .build();
Effects.trails(ID, Trail.motion(Point.anchor(0, .2, 0)).width(.3f).lifetime(14).taper(0, 1)
    .gradient(0xffff40d0, 0xffc030ff, 0x00600080).emission(NEON).build());

// EmissiveBeam.java — saturated beam, white-hot only near its source
Effects.beams(ID, Beam.builder(Point.center(0, 1, 0), Point.center(0, 14, 0)).width(.25f, 1.4f)
    .color(0xffffffff, 0xff30ff80).intensity(1.4f).pulses(2, -1, 4)
    .emission(Emission.builder().core(0xff90ffb0, 2.5f).coreFalloff(Emission.Falloff.GAUSSIAN)
        .halo(0xff30ff80, 0xff006040, 1.1f, .6f).body(.5f)
        .gradient(0xffffffff, 0xff80ffb0, 0xff20c080).along(Trail.Curve.points(1.6f, 1, .7f)).whiteHot(.35f).build())
    .build());

// NeonCookie.java — strong neon projection whose cookie keeps its detail
Effects.lights(ID, Light.projector(Point.center(0, 6, 0), 5, 5).cookie("vfxsample:textures/lights/runas.png")
    .color(0xff40e0ff).intensity(6).radius(10).blend(Light.Blend.EMISSIVE)
    .emission(Emission.builder().core(0xff80f0ff, 1.5f).coreWidth(.3f)
        .halo(0xff40e0ff, 0xff1030ff, .8f, .3f).whiteHot(.2f).build())
    .build());
```

### 12. Before and after

Same camera, same geometry, same timing, real game (llvmpipe), night | day; left column 0.16.0:
[neon](emission-previews/ingame-neon.jpg), [plasma](emission-previews/ingame-plasma.jpg),
[fire](emission-previews/ingame-fire.jpg), [dark](emission-previews/ingame-dark.jpg),
[sharp](emission-previews/ingame-sharp.jpg), [gradients](emission-previews/ingame-gradients.jpg),
[mask](emission-previews/ingame-mask.jpg), [sweep](emission-previews/ingame-sweep.jpg),
[timeline](emission-previews/ingame-timeline.jpg), [beam](emission-previews/ingame-beam.jpg),
[cookie](emission-previews/ingame-cookie.jpg), [combined](emission-previews/ingame-combined.jpg),
[profiles LOW / BALANCED / ULTRA](emission-previews/ingame-profiles.jpg), [occlusion](emission-previews/ingame-occlusion.jpg),
[stress 64](emission-previews/ingame-stress-64.jpg).

WebGL (real shaders, synthetic scene, larger and sharper): [trail styles](emission-previews/webgl-trails-0161.jpg)
(`node scripts/emission_preview.cjs`), [beams and cookies](emission-previews/webgl-beams-cookies-0161.jpg)
(`node scripts/previa_passes.cjs emissao_feixes emissao_feixes_dia emissao_cookie emissao_cookie_dia`).

### 13. Known limitations

* Not an HDR pipeline: the frame stays 8-bit; additive light over a bright background still saturates (use `backdrop`).
* Selective bloom is for trails only; beams rely on their analytic halo; lights never bloom.
* The glow buffer is full resolution (8 bytes per pixel plus mips, ~9.4 MiB at 1280 × 720) while bloom is in use; it is
  released after 600 idle frames.
* Lights: the emission profile does not widen the light's mask (`spread` only stretches the halo color toward the edge);
  partial cookie strokes are proportional to coverage (§8).
* Emissive trails are about 4.5× the frame time of plain trails under llvmpipe with bloom on 64 trails; GPU cost and
  final artistic approval are pending manual testing on physical hardware.
* `Light.intensity` stays capped at 8 and `Trail.intensity` at 8; emission intensities go to 16.

<a id="cap14"></a>

## 14. Celestial: independent sun and moon overrides (0.16.1, experimental)

> 0.16.2 refines this API (smooth filtering by default, `surface`, `order`, `SkySilhouette.DISC`): see
> [SKY-0.16.2.md](SKY-0.16.2.md).

Engine **0.16.1 Experimental**, hotfix part B; VFX Sample **1.15.2**. Branch `claude/elegant-davinci-pe8a54`.

The `Celestial` API lets an addon keep, hide or replace the vanilla sun and moon **independently**, at the stage where
the game really draws them. A hidden body is never drawn; a replacement takes its place inside the vanilla sky
renderer, under the vanilla stars, clouds, weather and terrain, with the vanilla sky gradient and sunrise untouched.
Behavioral reference: Stellara (CurseForge). No code or asset of it is used and it is not a dependency.

### 1. The problem

Before 0.16.1 the engine had two indirect ways to get rid of a vanilla body:

- **Sky pass subtraction** (`SkyFrame`, `sky.fsh` `removeVanilla`): the game adds the sun with `SRC_ALPHA, ONE`; the
  post pass subtracted the same texels at the same quad. Where the sum had saturated at 1 (the sun's core) the sky
  under it was lost and had to be estimated, so silhouettes could remain, and the cost was a full-screen pass.
- **Backdrop covering** (`BackdropFrame`): an opaque background drawn at `AFTER_SKY` covers everything, then may
  redraw the vanilla bodies on top. That replaces the whole sky, not one body.

Neither controls one body at the original stage. NeoForge 21.1 offers no event to skip only the sun or the moon: the
only hook, `IDimensionSpecialEffectsExtension.renderSky` returning true, cancels the whole sky (checked with javap).

### 2. Architecture

#### 2.1 The vanilla stage (mixin)

`LevelRenderer.renderSky(Matrix4f, Matrix4f, float, Camera, boolean, Runnable)` in Minecraft 1.21.1 / NeoForge
21.1.267 issues, in the NORMAL sky, three `BufferUploader.drawWithShader(MeshData)` calls (javap: bytecode offsets
531, 760, 956): ordinal 0 the sunrise fan, **ordinal 1 the sun quad**, **ordinal 2 the moon quad**. The stars are a
`VertexBuffer` drawn after them.

`dev.calamidade_awakening.mixin.LevelRendererCelestialMixin` (client-only, the engine's only mixin, config
`calamidade_awakening.mixins.json`, declared in `neoforge.mods.toml`):

| Injection | What it does |
|---|---|
| `@Inject(HEAD)` on `renderSky` | Stores the frame's camera rotation and projection (copied, no allocation). |
| `@WrapOperation` on ordinal 1 | Sun: draws the vanilla quad with its alpha multiplied by the vanilla share (`RenderSystem` shader color, restored), or skips it and releases its `MeshData`; then draws the sun replacements. |
| `@WrapOperation` on ordinal 2 | Moon: the same. |

Nothing is cancelled and nothing else in `renderSky` changes: sky gradient, sunrise fan, stars (drawn after the
moon, as in vanilla), the dark lower hemisphere, fog setup, dimension behavior. `@WrapOperation` (MixinExtras, bundled
with NeoForge) chains with other mods that wrap the same calls, unlike `@Redirect` or `@Overwrite`. Every injector has
`require = 0` and the config is `required: false`: if another mod removes the calls, the game keeps running and the
engine detects it (section 2.3). `CelestialStage` is the only bridge from the mixin into the engine; an exception
there disables the overrides for the session and the vanilla body is drawn unchanged.

#### 2.2 Drawing a replacement

`CelestialFrame` resolves the frame's overrides once (on first use, after `RenderFrameEvent.Pre`) and draws each
replacement with the engine core shader `calamidade_awakening:celestial` (`shaders/core/celestial.{json,vsh,fsh}`):
one static unit quad, uploaded once, whose model-view matrix is `camera rotation × body frame` built on the CPU into a
reused `Matrix4f`. On the vanilla orbit the body frame is the game's own (`Ry(-90)·Rx(timeOfDay·360)`, quad at
±100 blocks), so a vanilla-layout texture lands exactly where the vanilla quad was. Textures come from the game's
`TextureManager` (the same cache as the vanilla bodies), filtered nearest like vanilla unless `.smooth(true)`.

The fragment output is premultiplied for `ONE, ONE_MINUS_SRC_ALPHA`: `rgb` is light added to the sky, `a` how much
of the sky behind it is covered. `Blend.ADDITIVE` (default) covers nothing, exactly like the vanilla bodies (texel
`rgb × alpha × tint`); `Blend.ALPHA` covers by the texture alpha (dark or opaque moons). After drawing, the vanilla
render state of `renderSky` is put back (blend `SRC_ALPHA, ONE, ONE, ZERO`, shader color, texture unit 0).

#### 2.3 Who draws, per frame

| Situation | What happens |
|---|---|
| NORMAL sky, vanilla path reaches the bodies | **Stage**: the mixin handles both bodies. The sky pass subtracts nothing (`CelestialFrame.handledAtStage()`); hiding layers and the profile's `vanillaSun(false)` are also applied at the draw. |
| Profile state with `vanillaSky(false)` in a `ProfileSkyEffects` dimension | **Engine sky**: the game draws no sky; replacements are drawn at `AFTER_SKY`, before the backgrounds. |
| The vanilla path would have drawn the bodies but the mixin did not run (another mod replaced `renderSky`'s body) | **Degraded**: replacements at `AFTER_SKY`, hiding through the old sky-pass subtraction (counter `degraded`). |
| Dimension effects that override `renderSky`, a non-NORMAL sky (Nether, End), blindness, darkness, lava, powder snow, foggy biome or boss fog | **Foreign or blocked**: nothing is drawn. Fail-safe: the owner of the sky decides. |

#### 2.4 Other renderers and shaderpacks

- **Third-party sky renderers** that override `DimensionSpecialEffects.renderSky` own the sky: the engine draws no
  replacement there and does not subtract anything.
- **Mods that `@Overwrite` or `@Redirect` `renderSky`** remove the wrapped calls; the engine falls back to the degraded
  path (replacements after the sky, subtraction for hiding), which is the 0.14 behavior plus replacements.
- **Shaderpacks (Iris/Oculus)**: the vanilla sky stage still runs, so `HIDDEN` works (the quad is not drawn). A
  replacement uses the engine's core shader inside that stage; a pack that replaces the sky program or composites the
  sky differently may tint, ignore or reposition it. Not validated with a shaderpack in this phase.

### 3. API (actual signatures)

```java
// dev.calamidade_awakening.api.v1
public final class Celestial {
    public static final int MAX_PER_EFFECT = 4, MAX_DRAWN = 2;
    public static final float VANILLA_SUN_SIZE = 33.398488f, VANILLA_MOON_SIZE = 22.619865f, MAX_SIZE = 120, MAX_INTENSITY = 16;
    public enum Body { SUN, MOON }
    public enum Mode { VANILLA, HIDDEN, REPLACE }
    public enum Orbit { VANILLA, CUSTOM, FIXED }
    public enum Phases { VANILLA, CUSTOM, STATIC }
    public enum Blend { ADDITIVE, ALPHA }
    public enum Param { WEIGHT, SIZE, OPACITY, INTENSITY, ROTATION, ORBIT, AZIMUTH, ELEVATION, FRAME }
    public record State(float weight, float size, float opacity, float intensity, float rotation, float orbit,
                        float azimuth, float elevation, float frame) {}
    public static Builder sun();
    public static Builder moon();
    public static Builder hidden(Body body);
    public static Builder vanilla(Body body);
    public State sample(Timeline.Sampler timeline, float envelope);
    public void validate(Timeline timeline);
    // accessors: body(), mode(), texture(), size(), aspect(), color(), opacity(), intensity(), rotation(), spin(),
    // weather(), disc(), frames(), fps(), blendFrames(), smooth(), orbit(), period(), offset(), inclination(),
    // fixedAzimuth(), fixedElevation(), phases(), columns(), rows(), blend(), emission(), priority(), track(Param),
    // tracks(), weightPhase(), animated()

    public static final class Builder {
        Builder hidden();                         Builder vanilla();
        Builder texture(String location);         // "ns:textures/....png", switches to REPLACE
        Builder size(float degrees);              // full width of the quad (default: the vanilla quad)
        Builder aspect(float widthOverHeight);    Builder color(int argb);
        Builder opacity(float value);             Builder intensity(float linear);
        Builder rotation(float degrees);          Builder spin(float degreesPerSecond);
        Builder weather(float response);          // 1 = vanilla (gone in full rain), 0 = shines through storms
        Builder disc(float fraction);             // visible disc radius inside the texture (0.5)
        Builder frames(int count, float fps);     Builder blendFrames(boolean value);
        Builder smooth(boolean value);
        Builder vanillaOrbit();                   Builder orbit(float periodTicks, float offsetDegrees);
        Builder inclination(float degrees);       Builder fixed(float azimuth, float elevation);
        Builder vanillaPhases();                  Builder phases(int columns, int rows);
        Builder staticPhase();                    Builder blend(Blend value);
        Builder emission(Emission value);         Builder priority(int value);   // 0..100
        Builder track(Param param, String track); Builder weightPhase(String phase);
        Celestial build();
    }
}

// Effects
public static void celestial(ResourceLocation id, Celestial... overrides);
// SkyProfile.StateBuilder / SkyProfile.State
public StateBuilder celestial(Celestial... values);
public List<Celestial> celestial();
```

Defaults: a sun replacement is `VANILLA_SUN_SIZE` on the vanilla orbit, static, additive, rain response 1; a moon
replacement is `VANILLA_MOON_SIZE` with **vanilla phases** (a 4 × 2 sheet laid out like `moon_phases.png`). With the
vanilla layouts and sizes, a replacement PNG is a drop-in resource-pack-style swap — but per effect, per dimension and
animated, never a global texture replacement.

#### Lunar phases

| Mode | Texture | Cell drawn |
|---|---|---|
| `vanillaPhases()` (moon default) | 4 × 2 sheet | the game's moon phase (0 full … 4 new … 7) |
| `phases(columns, rows)` | `columns × rows` sheet, 2..8 cells | phase `p` → cell `p × cells / 8` (row-major) |
| `staticPhase()` (sun default) | one image | always the whole texture |

A phase sheet cannot also be an animated sheet; use `staticPhase()` with `frames(n, fps)` for an animated moon.

#### Orbits

| Orbit | Where |
|---|---|
| `vanillaOrbit()` (default) | the vanilla body's position, with the game's eased time of day; `Param.ORBIT` adds degrees along it |
| `orbit(period, offset)` + `inclination(deg)` | a great circle on the client's **day clock** (`getDayTime()`): one turn per `period` ticks, offset 0 = zenith at day time 6000, plane tilted about the east-west axis (toward the south when positive); the moon sits opposite |
| `fixed(azimuth, elevation)` | a fixed spot (`Sky.Direction.of` convention); `Param.AZIMUTH`/`ELEVATION` move it |

Appearance never changes the game: time, moon phase, daylight, sky light levels, mob spawning and weather stay vanilla.

#### Emission

`.emission(Emission)` reuses the 0.16.1 Emission composition, measured radially from the disc center (`disc`):

| Emission parameter | On a celestial body |
|---|---|
| `core`, `coreWidth`, `coreFalloff` | core around the center (width = fraction of the disc radius) |
| `halo(inner, outer, intensity, spread)`, `haloFalloff` | analytic halo past the disc edge, `spread` in disc radii; the quad grows to hold it |
| `body` | the texture's own light |
| `whiteHot`, the hue-preserving tone | same as trails, beams and lights |
| `gradient` | first stop at the center, last stop at the end of the halo (radial) |
| `backdrop` | darkens the sky behind the disc |
| `mask` | `ALPHA`/`LUMINANCE` shape the core; `CHANNELS`: red core, green halo inside the texture, blue body |
| tracks (`track(Emission.Param…)`) | supported on effects; profiles are constant |
| **not used** | `along`, `across`, `offset`; **selective bloom** (`bloom`) is a trail-only buffer and is ignored here — the analytic halo is the diffusion |

Without an emission, the texture is drawn exactly like a vanilla body (no tone curve).

### 4. Dynamic control and precedence

Overrides come from **effects** (`Effects.celestial`, including effects started as `WorldEvents` global events and by
boss phases) and from **dimension profiles** (`SkyProfile.StateBuilder.celestial`). Each source's weight fades it:
effect envelope × range fade × `weightPhase` × `Param.WEIGHT`; profile transition weights (both states of a
transition). No new packet: overrides travel with the effect kind, the existing instance, world event and profile
sync, so late joining, persistent world events and per-dimension state work as for sky layers.

Precedence per body (`CelestialMath.PRECEDENCE`, deterministic):

1. higher `priority` (0..100);
2. source rank: global events, then HERO effects, then ordinary effects, then the dimension profile;
3. newer instance (world events: higher event priority, then newer).

The ordered overrides are **layered**: the first takes its weight of the body, the next its weight of what is left,
and so on; the vanilla body keeps the rest. `VANILLA` gives its share back to the vanilla body (a priority-100
`Celestial.vanilla(...)` restores the bodies over everything), `HIDDEN` to nothing, `REPLACE` to its texture. At most
`MAX_DRAWN` = 2 replacements per body are drawn (a crossfade). Consequences: a fading replacement and the vanilla body
always sum to one body — no gap, no flash, no duplicate; a full-weight winner leaves nothing for lower overrides.

Boss fight: put the override on an effect the phase starts (compiled example `BossNight`, priority 50, `weightPhase`);
when the phase effect is released or expires, the vanilla body fades back. Global event: start the effect with
`WorldEvents.start(..., Scope.SERVER, ...)` (compiled example `ReplacedSun`).

### 5. Composition

| With | Rule |
|---|---|
| Vanilla gradient, sunrise, stars, clouds, weather, fog | untouched (same stage; stars are still drawn after the moon, additively, as in vanilla) |
| `.vanillaSun(false)` / `.vanillaMoon(false)` (profiles) | unchanged contract: hides the vanilla body only — now at the draw instead of by subtraction; a replacement from any source is still drawn |
| `.vanillaSky(false)` | unchanged contract; replacements still drawn by the engine (after the sky) |
| Sky layers anchored on the sun or moon with `hidesVanilla` | hide the vanilla body (at the draw). A layer that paints its own body there (giant moon, planet…) also hides the replacement — no duplicate; an **ECLIPSE** keeps the replacement |
| Eclipse | on a replaced body (share ≥ 0.5) the eclipse paints no sun or moon of its own: its disk crosses and obscures the replacement (radius taken from the replacement's disc), corona and diamond ring included; a lunar eclipse darkens and reddens the replacement moon. Layers anchored on a replaced body follow the replacement's direction (custom orbit, fixed spot) |
| Backdrops | a background covers the replacement like it covers the vanilla body; with `vanillaSunMoon(true)` it redraws the vanilla share **and** the replacements on top (by its coverage at each body). The redraw never shows a vanilla body that was hidden or replaced, and the sky pass never subtracts a body that was not drawn |
| Star fields, nebulae, images (0.14) | drawn at `AFTER_SKY`, over the bodies as before; a replacement is part of the scene they cover |
| Atmosphere, lens distortion | apply to the replacement as to the vanilla body (it is in the scene the passes read) |
| Blindness, darkness, lava, powder snow, fog | nothing is drawn, like vanilla |
| Additional bodies | use `SkyImage` (0.14) or `Sky.body()`: a third sun is an image, not an override |

### 6. Performance

Opt-in. Without any override: one counter increment per body per frame in the stage, no list, no allocation, no
texture lookup, no draw, no post pass. With overrides: one resolution per frame (a few small records per active
override), one draw per drawn replacement (≤ 4 per frame), a static quad, textures from the vanilla cache, no upload
after the first use. The celestial lane has its own cap (`MAX_DRAWN` per body) and never competes with the effect,
pass, sky layer, light, trail or emission budgets — those budgets are unchanged. Hiding is now cheaper than before:
the sky pass is no longer queued just to subtract a body.

### 7. Safe fallbacks

- **Missing texture**: the override falls back to `VANILLA` (the vanilla body stays visible), with one warning in the
  log per texture and session (cache cleared on resource reload), never the missing-texture checkerboard.
- **Failure in the stage** (exception): logged once; the overrides are disabled for the session; vanilla bodies drawn.
- **Mixin not applied**: degraded path (section 2.3).

### 8. Laboratory (VFX Sample 1.15.2)

`/vfxsample celestial <demo>` starts one sustained effect on the player (range 1024). Starting a demo releases the
previous one (they crossfade). `stop` releases every demo (fade back to vanilla), `reset` ends them at once.

| Demo | Shows |
|---|---|
| `vanilla` | priority-100 `VANILLA` override: restores both bodies over a profile or other effects |
| `hide_sun`, `hide_moon`, `hide_both` | bodies not drawn at all |
| `replace_sun`, `replace_moon` | subtle vanilla-style pixel bodies (vanilla size, orbit and phases) |
| `big` | enlarged bodies (70° sun, 50° moon) |
| `phases` | crystal moon, custom 4-cell phase sheet |
| `animated` | 8-frame plasma star, blended frames, spin |
| `orbit` | moon on a fast inclined custom orbit |
| `emissive` | Emission core, halo and white-hot on both bodies |
| `transition` | vanilla → ember sun → vanilla on a loop (`Param.WEIGHT` track) |
| `eclipse` | an eclipse crossing a replacement sun |
| `backdrop` | opaque gradient background with `vanillaSunMoon(true)` over a replaced sun |
| `dramatic` | fixed crimson sun and a black void moon (`Blend.ALPHA`) |
| `example sun`, `example boss` | the compiled examples below |
| `/vfxsample dimension`, `/vfxsample sky celestial`, `sky celestial_void` | profile states with replacements, with and without the vanilla sky |

Textures are original (`scripts/make_celestial_textures.py`, byte-identical on every run).

### 9. Compiled examples

These files compile in `examples/vfx-sample` (recipe 30 holds the synced copies).

```java
// examples/vfx-sample/.../celestial/examples/ReplacedSun.java
public static final Celestial EMBER_SUN = Celestial.sun()
    .texture("vfxsample:textures/sky/celestial/ember_sun.png").smooth(true)
    .size(40)
    .weather(.5f)
    .emission(Emission.builder()
        .core(0xffffe0b0, 1.4f).coreWidth(.35f)
        .halo(0xffff6030, 0xff801000, 1.1f, 1.6f)
        .body(1)
        .build())
    .build();

public static void register() {
    Effects.register(ID, new Effects.Definition(240, 4, 0xffff6030, Effects.Shape.NONE, Effects.Material.NONE, null, null)
        .withRange(1024));
    Effects.timeline(ID, Timeline.builder(240).sustain(40, 160).build());
    Effects.celestial(ID, EMBER_SUN);
}
```

```java
// examples/vfx-sample/.../celestial/examples/BossNight.java — a boss phase's enter effect
Effects.celestial(ID,
    Celestial.moon().texture("vfxsample:textures/sky/celestial/void_moon.png").smooth(true).staticPhase()
        .size(30).blend(Celestial.Blend.ALPHA).weather(0).priority(50).weightPhase("rise").build());
```

```java
// examples/vfx-sample/.../celestial/examples/ProfileBodies.java — dimension-specific bodies
public static final SkyProfile.State CELESTIAL = SkyProfile.State.builder()
    .celestial(Celestial.sun().texture("vfxsample:textures/sky/celestial/soft_sun.png").build(),
        Celestial.moon().texture("vfxsample:textures/sky/celestial/crystal_moon_phases.png").smooth(true)
            .phases(4, 1).size(26).build())
    .build();
```

### 10. Diagnostics and tests

- **F7**, sky page: `Sun and moon: sun vanilla 0.00 replaced 1.00 · moon vanilla (stage)` — shares and who drew.
- `./gradlew checkBudget` includes `CelestialCheck` (validation, defaults, precedence, layered shares, smooth
  transitions, orbits, phase and animation cells, profile rules).
- `xvfb-run -a ./gradlew testCelestial` (requires `testGame` and the vfx-sample built): one client launch, pixel
  probes on the real frame plus stage counters. Report `run/test-celestial/calamidade-celestial.txt`, captures
  `celestial_*.png`. Results: [VALIDACAO.md](VALIDACAO.md).

### 11. Known limitations

- Shaderpacks (Iris/Oculus) are not validated; a pack that owns the sky program may change how a replacement looks.
- Sky renderers of other mods that override `renderSky` own the sky: no replacement there (by design).
- Stars are drawn after the moon (vanilla order), so they also show over an `ALPHA` (opaque) moon. **Fixed in 0.16.2**: a
  replacement with a surface (ALPHA included) is drawn among the sky objects and hides them; see [SKY-0.16.2.md](SKY-0.16.2.md).
- The Nether and the End have no vanilla celestial stage: overrides do nothing there; use `SkyImage` or `Sky.body()`.
- A layer anchored on a body follows the replacement only while one replacement holds at least half of the body; in
  a 50/50 crossfade between two custom orbits it jumps to the stronger one.
- Selective bloom is trail-only; celestial glow is the analytic halo.
- The degraded path (mixin removed by another mod) keeps the 0.14 subtraction artifacts for hiding.

<a id="cap15"></a>

## 15. Impact & Distortion (0.16.3, experimental)

Engine 0.16.3, VFX Sample 1.16.0, Java 21, Minecraft 1.21.1, NeoForge 21.1.267, pinned RimuLib 1.3.0. Baseline: experimental branch claude/elegant-davinci-pe8a54 at 0bf6e9757246a43e0eb7998e33f680a6317c938e (0.16.2 hotfix B).

### Compositor repair

Inspection of the pinned RimuLib bytecode (javap -p -c) establishes that ShaderProgram.qualify falls back to the RimuLib namespace and PostFxRenderer creates its final program from the stage namespace. Calamidade previously supplied no composite.fsh; the RimuLib fallback samples only DiffuseSampler. ScreenFx.idle also omits bloom. The renderer already supplies Bloom, Grade, Flash, Vignette, Shake, Aberration, Desaturate and ZoomBlur. The original Calamidade compositor restores these requests, with bloom-only stage activation and an opt-in separate history pass using RimuLib's keep/kept resources for afterimage.

Existing Effects.Impact and AddonLayers.Post requests keep their signatures and ranges. Bloom from explicit screen requests is intentional; normal trail emission remains selective, and an ordinary beam or trail does not automatically request an additional global bloom. Camera shake is implemented as screen displacement in the compositor; use FilmApi for actual camera poses.

Composition order: sky and celestial lens, existing world/emission geometry and scene passes, addon passes, atmosphere, shared native screen pass (warp then grades), optional history, RimuLib final composite. The final composite combines global bloom and legacy grade, flash, motion and vignette. The native pass has no per-effect render target. The existing custom shader hook remains usable.

### Native API

All public types below are in dev.calamidade_awakening.api.v1. See the generated [API reference](ai/API-REFERENCIA.md) for exact signatures. Register after Effects.register and, if used, Effects.timeline. No new network packet is required. The effect definitions must match on participating clients.

- Effects.impactFrames(ResourceLocation, ImpactFrame...)
- Effects.distortions(ResourceLocation, Distortion...)
- AddonLayers.Post.impact(ImpactFrame, float) and distortion(Distortion, float) accept per-frame multipliers in [0,1]. Register callback via AddonLayers.post(id, callback). Reuse immutable styles.

#### Impact

ImpactFrame.builder() configures independent palette(int... colors) (2–4 ARGB colors darkest to brightest), paletteMix(float), threshold(float luminance, float softness), posterize(int levels) (0 or 2–16), invert(float), contour(float), halftone(float), streaks(float), exposure(float stops), contrast(float), flash(int ARGB,float), intensity(float), region(ScreenRegion), phase(String), track(String), timing(int tick,int duration), build(). Timing is a linear falling pulse, and phases and tracks multiply its intensity. Use adjacent keyframes and distinct styles for abrupt cuts, color animation or a sequence. Most weights are 0–1; exposure is -4..4 stops, contrast 0..2 and threshold softness 0..0.5.

For a registered effect with an instance duration of at least 45 ticks:

```java
Effects.impactFrames(id, ImpactFrame.builder()
    .palette(0xff090c23, 0xff52cbff, 0xffffffff)
    .threshold(.46f, .025f).posterize(4).contour(.85f)
    .halftone(.5f).streaks(.7f).contrast(.9f)
    .timing(40, 5).build());
```

For local grades use region(ScreenRegion.screen(.5f,.5f,.3f,.25f)) or a world region. Screen UV origin is bottom left; radius is measured in screen heights. World size is in blocks.

#### Distortion

Distortion.builder(Distortion.Mode, ScreenRegion) accepts modes SHOCKWAVE, HEAT, RADIAL, RIPPLE, VORTEX, DIRECTIONAL, GRAVITY, CHROMATIC. Controls: strength(float -1..1), falloff(float .1..8), direction(float degrees), frequency(float 0..64), speed(float -32..32 cycles/second), phase(float turns), noise(float 0..1), chromatic(float 0..1), track(Distortion.Param,String), weightPhase(String), build(). Track parameters STRENGTH, RADIUS, FALLOFF, DIRECTION, FREQUENCY, SPEED, PHASE, NOISE, CHROMATIC are sampled every frame. Region factories are fullscreen(), screen(float x,float y,float radius,float softness), sphere(Point,float radius,float softness), shell(Point,float radius,float thickness), segment(Point from,Point to,float radius,float softness). World radius .01..512 blocks; screen radius .001..2; softness fractional .001..1. Points use the existing position, orientation and entity/weapon/beam anchor conventions.

```java
// Timeline has a named "front" phase and a "radius" track.
Effects.distortions(id, Distortion.builder(Distortion.Mode.SHOCKWAVE,
    ScreenRegion.shell(Point.center(0, 1, 0), 1, .22f))
    .strength(.85f).falloff(1.2f).chromatic(.4f)
    .track(Distortion.Param.RADIUS, "radius").weightPhase("front").build(),
    Distortion.builder(Distortion.Mode.HEAT,
        ScreenRegion.segment(Point.anchor(0, 0, 0), Point.anchorEye(0, 2, 0), 1.5f, .35f))
    .strength(.28f).frequency(5).speed(1.8f).noise(.6f).build());
```

Combine with Effects.beams, Effects.lights, Effects.trails, Effects.atmosphere and Beam/Trail/Light Emission. The compiled ImpactLab illustrates an entire HERO sequence including FilmApi, with no custom GLSL at the addon level. Existing celestial lenses and Material.LENS use their original paths.

### Budget, safety and limitations

The frame admits 4/8/12 distortions and 2/3/4 impact grades at LOW/BALANCED/HIGH (AUTO resolves to the existing quality profile). HERO first, then approximate coverage times strength; stronger grades apply last. Candidate lists are bounded; off-camera world volumes are conservatively rejected. Distortion displacement is bounded, sampling is fixed, and optional noise/detail is reduced on lower quality. The data texture and one pass are shared, and no pass is queued with zero active entries. Screen-only requests skip world depth reconstruction. Existing Light, Beam, Trail and Sky budgets are untouched.

Screen intensity scales requests. Motion-off disables warping, history, blur, chromatic motion and shake and suppresses native animated streaks. Hide Lightning Flashes disables the explicit native colored flash, attenuates impact grading, and preserves the existing legacy flash policy. Cancellation removes requests at the next accepted frame; history invalidates on inactivity, world/size changes or camera teleport. Reload and logout release the native data texture.

World regions use camera-relative ray/sphere and ray/capsule intersection, scene depth and a displaced-depth foreground guard. Depth is opaque scene depth: transparent blocks, particles and translucent overlays may blend incorrectly or lack representative depth. No material-level refraction or per-transparent-surface order is supplied. Shaderpacks may change depth, color or stage timing; their compatibility requires direct validation. Contour is screen-space luminance emphasis. Film grain and history are artistic screen effects.

### In-game laboratory

Install matching experimental engine and sample alongside RimuLib 1.3.0. Open a creative test world, preferably with a textured wall, terrain and an unobstructed view. F7 exposes admission counts; use the existing bench collector for comparable frame-time captures.

| Command | What to inspect |
|---|---|
| /vfxsample impact compositor | 12 labeled two-second intervals: baseline, bloom, flash, desaturation, contrast, aberration, zoom blur, vignette, afterimage (walk), grain, shake and combined. |
| /vfxsample impact anime | Abrupt high-contrast palettes, contours, halftone and speed lines. |
| /vfxsample impact neon | Color palette pulse, emission and world light. |
| /vfxsample impact shockwave | Expanding shell; position a wall between camera and effect to check occlusion. |
| /vfxsample impact heat | Animated moving segment; walk around and test in third person. |
| /vfxsample impact vortex | Overlaid gravity and swirl. |
| /vfxsample impact hero | Charge, luminous descending beam, surface light, trails, warp, camera and timed impact cuts. |
| /vfxsample impact stress 8 | Eight overlapping shockwaves; compare F7 and frame times against idle. |
| /vfxsample impact stop | Cancel the current laboratory instances. |

Repeat the hero and stress tests with LOW, BALANCED and AUTO; switch screen intensity to zero and disable motion/flash to verify settings. Check an opaque obstruction, moving anchors, overlap and stop. Resolve all visual acceptance issues before promoting the experimental build.

### Validation record

The original Rimu fallback and new shaders are exercised by ImpactShaderCheck in a hidden OpenGL 640×360 context using deterministic color and depth textures. ImpactDistortionCheck tests bounds, timeline weights and immutability. Run the focused tasks with Java 21 (checkBudget and testImpactShaders; the latter requires an OpenGL context and LWJGL native libraries). The original delivery was compiled with javac because Gradle was unavailable to its author; the integration below rebuilt everything with the official Gradle pipeline.

#### Measured synthetic cost

RTX 4060, 640×360 hidden desktop OpenGL context, wall time per draw including synchronization (not a Minecraft frame benchmark). The same deterministic input and harness measured the fallback copy at 0.244 ms, inactive compositor at 0.122 ms, two native impact grades at 0.313 ms and eight overlapping native distortions at 0.347 ms. The small differences between copy and inactive composite are within measurement noise; no in-game FPS improvement is inferred.

All 19 probes passed, including original fallback behavior, inactive identity, repaired requests, history, moving region, sphere and segment foreground rejection, overlapping palettes and eight overlapping distortions. The compiled ImpactLab common registration succeeded. API compatibility against the exact preceding 0.16.2 JAR passed (193 classes and 2,449 members retained); generated API reference succeeded.

#### Integration validation (Gradle, in game)

The external implementation was applied unchanged on `0bf6e97` (0.16.2 hotfix B; celestial orbits and anchoring kept) and rebuilt with the official pipeline. The engine sources are exactly the delivered ones; the corrections were in the test tooling only:

- `testImpactShaders` did not start: the test runtime classpath lacked the LWJGL native libraries. The task now adds the host's `lwjgl`, `lwjgl-glfw` and `lwjgl-opengl` natives (3.3.3). All 19 probes pass on llvmpipe (`xvfb-run -a ./gradlew testImpactShaders`).
- New in-game test `testImpactGame` (`ImpactScript`, one client launch with the VFX Sample): 27 checks pass. Idle: no native entry and no post pass. Compositor: every interval changes the image against the baseline (bloom, flash, desaturation, contrast, aberration, zoom blur, vignette, grain, shake, combined; afterimage is informational on a static camera). Anime: the 3-tick cut admits a grade and changes the image (mean difference 0.29), with nothing between cuts. Shockwave: one admitted distortion, visible displacement on a bookshelf wall behind it, nothing left after `stop`. Occlusion: a concrete wall in front of the shell is not displaced (difference 0.0000) while the hidden distortion is still admitted. HERO: charge vortex, timed impact cuts, then shockwave and heat column together; nothing left after the natural end. Stress: 8 distortions at HIGH; at most 4 at LOW (the LOW effect cap draws 3 instances). Motion off disables distortion.
- llvmpipe frame times (trend only): idle about 36–42 ms, 8 overlapping shockwaves about 95 ms. The HERO scene renders under one frame per tick in software, so the script polls each rendered frame inside a timed window instead of probing one tick.

Pending: physical GPU cost and artistic approval, shaderpacks, two clients on a dedicated server.

<a id="cap16"></a>

## 16. Material & Emission (0.16.4, experimental)

Engine **0.16.4 Experimental**, VFX Sample **1.16.1**, Minecraft 1.21.1, NeoForge 21.1.267, Java 21, RimuLib 1.3.0.
Branch `claude/tender-bardeen-x1jevq`, on top of `ea1344f` (0.16.3 Impact & Distortion, manually approved by the
maintainer on an RTX 4060). Additive public API (`checkApiCompat` against 0.16.3: 202 classes and 2 561 members kept),
**no network change**, no new render target, post pass or core shader.

Goal: move the engine toward Shooting Star-class expressive capability (Hyperion, Quasar, SA Series, Solar Flare) in
emissive quality, procedural energy materials, surface illumination and reusable world-space geometry, without
imposing a style. Everything below is opt-in; content that does not use it draws exactly as in 0.16.3.

### 1. Audit: what existed, what limited it

| System | Finding | Engine limit or recipe? | 0.16.4 action |
|---|---|---|---|
| `Emission` (0.16.1) | Core, halo, body, gradients, tone, white-hot, backdrop, bloom (trails). No rim; white only through global overexposure (`whiteHot` also whitens the halo); texture masks applied before the tone, so a bright textured emission saturates its detail away. | Engine | Rim, heat, texture detail (§3). |
| `EmissionGlow` | Selective bloom of trails; composite added with `ONE, ONE` onto the 8-bit frame: overlapping glows over bright cores clip and wash toward white. | Engine | Screen composition (§3.4); primitives join the bloom. |
| Trails (`TrailFrame`, `TrailMesher`, `trail.fsh`) | Batched dynamic buffer, per-host emission rows, draw runs, budgets, bloom — the right infrastructure, but only for ribbons. | — | Reused for primitives and materials (§5). |
| `MeshRenderer` / `AddonLayers.World` | Position-color triangles, additive, one fixed shader: no texture, emission, material, bloom or depth options. | Engine | Left as is (custom geometry hook); primitives cover the reusable cases. |
| `Beam` / `beams.fsh` | Analytic core and halo, emission profile; no rim, no animated pattern. | Engine | Rim, heat, materials in the existing pass (§4). |
| `Light` / `lights.fsh` | Strong budget machinery; every light is a point for its surface response (fixed 0.3 normal wrap, attenuation from the center): a 3-block orb lights a wall beside it like a spark; no highlights. | Engine | Source radius and highlights (§6). |
| Timeline | Keyframe tracks only: periodic pulses need dozens of keys and cannot be shared exactly between lights and emission. | Engine | Oscillator tracks (§7). |
| Celestial / sky objects | Own emission controls (0.16.2). | — | Unchanged (out of scope: Sky Objects & Cinematics). |
| VFX Sample labs | Several earlier looks were limited by the samples (e.g. hand-made white cores) rather than the engine. | Recipe | The new lab uses only public API (§8). |

Depth-based local light occlusion was evaluated and **deferred**: light passing through thin walls is the known visual
limitation, but fixing it needs per-light depth marching against the scene depth (cost per pixel and light) that no
current demo requires.

### 2. Separation kept

1. **Visible radiance**: `Emission` (+ `EnergyMaterial`).
2. **Surface opacity**: the host's blend, the emission `backdrop`, covering bodies.
3. **Surface illumination**: `Light` only (no automatic light from emissive geometry).
4. **Optical glow**: the analytic halo and the opt-in selective bloom.

A bright object does not become white unless `whiteHot`/`heat` asks for it, does not become transparent, and does not
light the world unless a `Light` is attached.

### 3. Emission refinements (`Emission.Builder`)

```java
Builder rim(int argb, float intensity, float width);   // edge light, 0..16, width 0.01..1 of the half-width
Builder heat(float amount);                            // 0..1: white-hot core center, colored core edge
Builder textureDetail(float amount);                   // 0..1: texture mask moved after the tone
Builder material(EnergyMaterial value);                // procedural energy material (§4)
// Params: RIM_INTENSITY, HEAT (new). State gains rim(), heat(); the 0.16.1 constructor is kept.
// Emission.extended(): true when any 0.16.4 control is used (hosts then read the extended data).
```

1. **Rim** — `caeRim(d, width)`: full at the body edge (`d = 1`), smooth inward over `width`, fast outside. Independent of
   core and halo: luminous outlines, dark energy with glowing borders, the limb of a star. Rings get two rims.
2. **Heat** — the core color moves toward white *at its own peak energy* by `heat × coreWeight²`: a smooth
   colored-to-white transition that does not depend on overexposure and leaves the halo saturated. On a FLAT profile the
   whole surface is core, so heat whitens it evenly (use the material's `hot` color for veins instead).
3. **Texture detail** — part of the texture mask (ALPHA, LUMINANCE, CHANNELS) is applied after the hue-preserving tone,
   so detail survives any luminosity (the 0.16.1 fix for cookies, extended to trails and primitives).
4. **Bloom composition** — the shared glow is now composed with the screen function `1 − (1 − scene)(1 − glow)`
   (`ONE_MINUS_DST_COLOR, ONE`) instead of an add: it brightens dark and mid tones exactly as before but can never push
   a bright emissive pixel past white, so overlapping glows keep their hue. This is the only change visible on
   unchanged content (bloom over already bright pixels is slightly weaker); it is not an HDR pipeline.

### 4. Procedural energy materials (`EnergyMaterial`)

```java
EnergyMaterial.builder()
    .layer(EnergyMaterial.layer(Pattern p).scale(u, v).speed(u, v).evolve(rate).sharpness(s)
        .amount(a).target(Target t).op(Op o).space(Space s).build())    // 1..2 layers
    .warp(0..2).distort(0..1).flicker(amount, rate).hot(argb, 0..16)
    .track(EnergyMaterial.Param p, "track")                              // AMOUNT, AMOUNT_2, SPEED, SCALE, WARP, DISTORT, FLICKER, HOT
    .build();
// Starting points (builders): plasma(), electric(), corona(), runic().
// Attached through Emission.Builder.material(...): trails, primitives and beams.
```

* **Patterns**: NOISE, PLASMA (ridged veins), FILAMENTS (thin wandering lines), STREAKS (anisotropic), CELLS (animated
  Voronoi edges), RAYS (noise along U only: corona rays in polar space), RINGS (bands along V), PULSE (bands along U),
  RUNES (procedural glyph grid), TEXTURE (the host's own texture flowed as a layer; addon textures and procedural
  patterns coexist).
* **Composition**: each layer modulates one target (ALL, CORE, HALO, BODY, RIM, GLOW) by MULTIPLY
  (`mix(1, p, amount)`) or ADD (`1 + p × amount`). `warp` bends the coordinates; `distort` wobbles the emissive
  profile itself (plasma/fire edges); `hot` adds a hot color where the patterns peak; `flicker` is evaluated once per host
  on the CPU and multiplies the whole emission.
* **Coordinates**: planar `u` along the host (trail texture U; beam: blocks; streak/column/plane: 0..1 × texture U
  scale) and `v` across (−1..1; beams: halo widths). Polar on radial primitives: angle in turns (the U scale is rounded
  to a whole number so patterns wrap seamlessly) and radius (rings: position across the band).
* **Clock**: the instance's real age (continuous across sustain loops) × `SPEED`.
* **Implementation**: integer-hash value noise (`lowbias32`), 1–4 octaves, no textures, no raymarching. Pure mirror
  `EnergyMaterialMath` (same hash bits; 54 GLSL probes agree to 2.6 × 10⁻⁶). Six texels per host in the existing data
  rows (`EnergyMaterialMath.pack`).
* **Quality**: LOW draws the first layer with 2 octaves; BALANCED/HIGH every layer with 3; ULTRA 4. Colors, silhouette
  and timing are kept.

### 5. World-space primitives (`Primitive`, `Effects.primitives`)

```java
Primitive.billboard(Point at, float size)                 // camera facing, RADIAL
Primitive.streak(Point from, Point to, float width)       // axis billboard, ACROSS, fades
Primitive.plane(Point at, float w, float h)               // FIXED (flat, facing up), FLAT
Primitive.disc(Point at, float radius)                    // camera facing, RADIAL, arc()
Primitive.ring(Point at, float radius, float thickness)   // FIXED annulus, RADIAL, arc()
Primitive.column(Point from, Point to, float radius)      // axis billboard, ACROSS, taper()
Primitive.flare(Point, size, argb, intensity) / flareLayers(...)   // layered flare helper (4 primitives)
// Builder: size, stretch, width, taper, fade, segments, facing(CAMERA|AXIS|FIXED), profile(RADIAL|ACROSS|FLAT),
// orientation(yaw, pitch), roll, spin, arc, color, gradient, colorRamp, intensity, alpha, softness, texture, uvScale,
// uvScroll, frames, pixelated, blend, overlay(), priority, emission, weightPhase, track(Param, ...)
// Params: SIZE, WIDTH, ALPHA, INTENSITY, ROTATION, REVEAL, X, Y, Z, YAW, PITCH, U_OFFSET, COLOR, WEIGHT
Effects.primitives(ResourceLocation id, Primitive... primitives);   // 1..16 per effect, after register/timeline
```

* **One lane, shared batches.** Primitives are meshed by the pure `PrimitiveMesher` into the trail lane's dynamic vertex
  buffer (same vertex format) and drawn by `trail.fsh` in the same draw runs as trails with the same texture, blend and
  depth state. Their style lives in the same per-host data rows (`EmissionRows`, 50 texels; 0.16.1 rows unchanged
  and read exactly as before when no 0.16.4 flag is set). They join the selective bloom with `Emission.bloom`.
* **Exact radial profiles.** Radial primitives carry their position in body radii in the texture coordinates, so the
  shader measures distance per pixel (no tessellation for discs; rings are an annulus of quads, so no pixel inside the
  ring is shaded). Arcs (`arc`, REVEAL) cut the fan and fade at their ends.
* **Anchoring.** Points use the existing conventions (center, anchor, caster, eyes, sockets, aim), resolved every frame
  with partial ticks: moving entities and rig sockets are followed. FIXED orientation follows the instance frame.
* **Depth.** Depth tested without writing depth (like trails); `overlay()` is the explicit artistic exception.
* **Budget.** Own cap per frame (LOW 48, BALANCED 128, HIGH 256, ULTRA 384; test profile 512), HERO and higher
  `Light.Priority` first, then the nearest; culled by full bounds (halo included) against the frustum and the effect range;
  quads count against the trail lane's segment budget and draw-call cap. The trail budgets themselves are unchanged.
  Integration fix: trails and primitives are admitted against that shared segment budget together, by priority (HERO
  first) then distance, before the state ordering of the draw runs (`PrimitiveMesher.quads` gives the exact count), so
  NORMAL primitives cannot starve a HERO trail.
* **Not included** (out of scope): a general 3D model engine, an advanced beam path system, particles. Simple ribbons
  are `Trail.path`/`Trail.through`, which also take materials.

### 6. Light refinements (`Light.Builder`)

```java
Builder sourceRadius(float blocks);              // 0..64: size of the emitting body (Param SOURCE_RADIUS)
Builder highlight(float strength, float sharp);  // 0..4, 1..256: Blinn-Phong highlight (Param HIGHLIGHT)
Light.Surface surface(Timeline.Sampler);         // resolved values; surfaceResponse() tells whether it is used
```

* **Source radius** — attenuation measured from the body's surface (`max(d − r, 0)`) and a normal wrap widening from
  0.3 to 1 as the body fills the surface's view: a large plasma orb lights the wall beside it and faces turned partly
  away, without a hot spot; far away it is the old point light. Points, segments, spots.
* **Highlight** — the light's color × coverage × attenuation × `strength × max(n·h, 0)^sharpness`, added after the lit
  color (independent of the surface albedo): dark wet stone catches a reflection of an energy source. Normals come
  from depth (block faces, not texture detail). Not for SUBTRACT and OVERRIDE.
* Existing modes, tiled budgets, priorities and coverage-first admission are unchanged; a light without these settings
  takes its exact 0.16.3 path (data texel 17 and code bit 19 only when used).

### 7. Synchronization: oscillator tracks

```java
Timeline.builder(200)
    .track("charge", keyframe(0, 0), keyframe(60, 1, Easing.EASE_IN))
    .oscillator("throb", Timeline.Wave.SINE, 1, .25f, 9, 0, "charge")   // (1 ± 0.25 every 9 ticks) × charge
// Waves: SINE, TRIANGLE, SAW, SQUARE, PULSE, NOISE, FLICKER — deterministic functions of the local age.
```

An oscillator is a track like any other (`hasTrack`, `value`, validation), computed identically on every side, so one
name can drive `Emission.Param.GAIN`, an `EnergyMaterial` amount, `Light.Param.INTENSITY`/`WEIGHT`/`HIGHLIGHT`, a beam,
a `Distortion` and an `ImpactFrame` track in exact step — the plasma beam, its material, the terrain light and the
impact flash share one animation parameter. Emission and surface lighting stay independently configurable.

### 8. Laboratory (VFX Sample 1.16.1)

`/vfxsample material <demo>` (effects 14 blocks ahead, the hero 24):

| Command | Shows |
|---|---|
| `materials` | six standing panels: plasma, electric, cells, streaks, rings + pulses, runes |
| `plasma` | one plasma material on a column, an orb, a beam and a helix trail; an oscillator throbs emission and light |
| `electric` | electric arcs (streaks), crackling halo ring, filament beam, ground ring; FLICKER oscillator on emission and light |
| `corona` | stellar body from layered geometry: white-hot core with rim, rays + rings corona, tilted rings, flare, source-radius light |
| `geometry` | every primitive kind, animated (arc charging, spin, bob, taper, anamorphic flare); the ember on top is an overlay |
| `lighting` | the same pulsing orb twice: point light vs source radius + highlight; one PULSE oscillator drives emission, light and ring opacity |
| `hero` | HERO stellar strike (10 s): charge, impact cut, falling plasma column with a filament beam, blazing ground, shockwave, camera |
| `stress <n>` | `n` (1..16) complete stellar bodies (8 primitives, materials, bloom, a light each) in a grid |
| `stop` | cancels the lab's instances |

The lab uses only public API: no sample-specific shader. Recommended checks: day and night, LOW/BALANCED/AUTO, F7 page 4
(`primitives … resolved · drawn · culled · over the cap · quads`), walking around the ground rings (depth), and the
`geometry` overlay behind a wall.

### 9. Validation (this delivery)

Gradle and Maven repositories were unreachable from the build environment, so the official pipeline could not run.
The delivery was built with an alternative, verified method:

* **Compilation**: changed sources compiled with `javac` against the Gradle-built 0.16.3 JAR (unchanged classes) and
  compile-only stubs generated from the references the Gradle-built JARs already make. Validation of the method:
  80 unchanged engine classes and 4 sample classes recompiled this way are **bytecode-identical** to the Gradle output.
* **Reference closure**: every external (Minecraft, NeoForge, RimuLib, LWJGL, JOML) member referenced by the new
  classes already exists among the references of the Gradle-built JARs (engine: 173 references, 0 new; sample: 70, 0 new).
* **Internal links**: all 26 372 internal references of the 0.16.4 JAR and 31 728 of sample + engine resolve.
* **API**: `ApiCompat` against 0.16.3 and 0.13.0 bases passes; `ApiReferencia` regenerated (every public member documented).
* **Pure tests**: `MaterialCheck` 8 827 checks (new), `EmissionCheck` 11 660, `ImpactDistortionCheck` pass. Suites that
  need real Minecraft classes (part of `checkBudget`, `TrailCheck` registration, `LightCheck`) were not run.
* **Shaders**: `scripts/material_preview.cjs` (WebGL2/SwiftShader) compiles and links `trail`, `emission_bloom`,
  `emission_bloom_down`, and compiles `beams` and `lights` against a stand-in for RimuLib's `common.glsl`; GLSL vs Java
  material probes agree (2.6 × 10⁻⁶); scenes are drawn with the real trail shader from real Java geometry and rows
  ([materials and primitives](material-previews/webgl-materials-primitives.jpg),
  [lab primitives](material-previews/webgl-lab-primitives.jpg), [HIGH vs LOW](material-previews/webgl-quality-high-low.jpg)).
* **Registration**: the whole Material Lab common registration (46 primitives, beams, lights, trails, atmosphere,
  distortions, impact frames) runs against the real 0.16.4 validation.
* **Performance (trend only)**: CPU preparation of the 128-primitive stress (sample, mesh, rows): 0.23 ms per frame.
  SwiftShader 1280 × 720, same 64 plain emissive quads: 0.16.3 shader 9.4–10.2 ms, 0.16.4 shader 10.9 ms per draw;
  the 128-primitive stress 180 ms per draw (fill-bound software rasterizer). No GPU numbers.

**Integration (2026-12-02, Gradle).** Patches applied on `ea1344f` as delivered (tree `5cf4325`), then rebuilt with
the official pipeline: `./gradlew build` (`checkBudget`, `checkFrustum`, `checkShaders` — 32 shaders with
glslangValidator, the fx shaders prepended with the real `common.glsl` of RimuLib 1.3.0 —, `checkApiDocs`,
`checkApiCompat`, `checkRecipes`, `checkModVersion`), `testMaterials` 8 859 checks (8 827 + the `quads()` checks),
`dist` and the sample build. The Gradle JARs replace the offline ones: same file set and identical resources; classes
differ only as compiler output. In game (`xvfb-run -a ./gradlew testMaterialsGame`, llvmpipe): 68/68 — idle lane (no
primitive, no composite, 0 ms preparation), every lab demo at night and day (primitives drawn, image changed, one bloom
composite with blooming hosts, release on stop), HERO strike to its natural end (no primitive, no pass left), `stress
16` caps (HIGH and BALANCED 128 drawn, LOW 48 of 128, quads within the segment budget). No shader load error in the
client log. Software rendering: no GPU performance or visual approval is claimed.

**Not done in the delivery session** (the in-game part was done at integration, above): Minecraft was not launched (no client, no in-game capture), no physical GPU measurement, no shaderpack or
dedicated-server test. Visual approval and GPU performance are pending the maintainer's manual test.

### 10. Limitations

* Not an HDR pipeline: the frame stays 8-bit; the screen bloom composition only avoids clipping.
* Primitives do not write depth and are not sorted against other translucent geometry beyond the trail lane's order
  (covering blends first, then additive; far to near within a run).
* Materials on lights and sky objects are not provided (lights: cookies and oscillator tracks; sky: 0.16.2 controls).
* Beam materials use planar coordinates only.
* Source radius and highlights rely on depth normals; no shadows or occlusion.

<a id="cap17"></a>

## 17. Advanced Beam & Trail (0.16.5, experimental)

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

<a id="cap18"></a>

## 18. Prioridade protagonista e orçamento por quadro

Num servidor cheio, dezenas de efeitos disputam a mesma tela. O motor sempre limitou quanto desenha por quadro, e isso protege o FPS. Mas o limite não sabia qual efeito era o principal da cena: o golpe final de um chefe podia perder o lugar para seis faíscas mais perto da câmera. A 0.9 deixa o addon dizer **"este efeito é o protagonista"**.

### Para quem não é programador: quantidade e complexidade

Dois números diferentes decidem o custo dos efeitos na tela:

- **Limite de efeitos desenhados ao mesmo tempo:** quantos efeitos o motor desenha num quadro. Os outros continuam existindo (estão sincronizados, tocam som, causam dano), só não são desenhados naquele quadro. O limite é 3, 8, 16 ou 32 (perfil LOW, BALANCED, HIGH ou ULTRA, desde a 0.11.2; era 3, 6 ou 12 até a 0.11.1).
- **Complexidade de um efeito:** quanto trabalho a placa de vídeo tem para desenhar **um** efeito. O que mais pesa são os **passes**: cada passe é uma passada de shader pela tela inteira. Malhas (vértices), feixes e luzes também contam.

Pense numa cozinha de restaurante: o limite de desenhados é quantas mesas são servidas ao mesmo tempo; a complexidade é quanto trabalho dá cada prato. O orçamento de passes é o número de fogões: por mais mesas que cheguem, só cabem 1, 3, 6 ou 12 panelas ao fogo (o orçamento comum dos addons, desde a 0.11.2).

O teste do autor na 0.8.0, numa RTX 4060 em BALANCED, mostra os dois limites funcionando:

| Carga | F7 | Resultado |
|---|---|---|
| 60 × receita de quadro de duas cores | 60 residentes · 6 desenhados · 2 passes de pós | FPS praticamente igual ao do mundo vazio: 60 efeitos chegaram, mas só 6 foram desenhados e só 2 passes rodaram. |
| 6 × céu tingido | 6 atmosferas · 1 passe de atmosfera | Mediana 8,37 ms, p95 11,29 ms: seis céus misturados num único passe custam o mesmo que seis Núcleos do Horizonte da 0.6.2 (8,40 ms e 11,56 ms). |

Ou seja: **mais efeitos não deixam o jogo mais lento depois do limite**; o que pesa é a complexidade dos que são desenhados. A prioridade HERO não muda esses números para os efeitos comuns; ela só garante que o protagonista esteja entre os desenhados e tenha os seus próprios fogões.

### O que HERO faz

```java
Effects.register(ID, new Effects.Definition(240, 80, 0xffffb030, Effects.Shape.NONE, Effects.Material.NONE,
    null, null).withRange(512).withPriority(Effects.Priority.HERO));
```

| Regra | NORMAL (padrão) | HERO |
|---|---|---|
| Seleção | Disputa as vagas por intensidade sobre distância. | Entra **antes** de todos os NORMAL, os mais próximos primeiro. |
| Limite de desenhados (3/8/16/32) | Pode ser cortado. | **Nunca é cortado**: ocupa vaga, mas o limite mínimo (3) é maior que o teto de HERO. |
| Teto | — | **No máximo 2 HERO desenhados por quadro**, os mais próximos. Um terceiro HERO, mais longe, não é desenhado naquele quadro. Assim, um servidor cheio de HERO não derruba o FPS de novo. |
| Passes (cartão, `post.pass`, feixes, luzes) | Orçamento **comum**: 1/3/6/12 por quadro, dividido entre os NORMAL. | Orçamento **HERO próprio**: 1/2/3/4 por quadro (LOW/BALANCED/HIGH/ULTRA), dividido entre os HERO desenhados. |
| Sem nenhum HERO | Exatamente como na 0.8. | — |

- Os dois orçamentos são separados: os HERO nunca gastam do comum, e os NORMAL nunca gastam do HERO.
- `post.passesLeft()` informa o orçamento da classe do efeito.
- Use HERO com moderação: um ou dois efeitos por addon, os que definem a cena.

### Ordem e pagamento dos passes num quadro

| Ordem na tela | Passe | Quem paga |
|---|---|---|
| 1 | `lights` (0.9) | HERO se algum HERO desenhado tem luzes; senão comum, se algum NORMAL tem. |
| 2 | `awakening_field` (volumes do motor) | Fora dos orçamentos de addon. |
| 3 | Shaders de cartão e `post.pass`, na ordem do plano (HERO primeiro) | O orçamento da classe do efeito. |
| 4 | `beams` (0.9) | HERO se algum HERO desenhado tem feixes; senão comum, se algum NORMAL tem. |
| 5 | `atmosphere` (0.8) | Fora dos orçamentos. |

Os passes de feixes e de luzes **são pagos primeiro** (feixes, depois luzes), antes dos cartões e de `post.pass`, porque um único passe serve todos os efeitos do quadro. Um orçamento nunca paga pelo outro; uma vez pago, o passe desenha os feixes ou as luzes das duas classes (HERO primeiro), até o teto do quadro (16/48/128 feixes, 8/24/64 luzes; desde a 0.15 fase 3 os perfis usam 24/64/128/192 luzes e um teto próprio de cookies, 16/48/96/128, com seleção por `Light.Priority` e contribuição: `docs/LUZ-0.15.md`).

Exemplos em BALANCED (2 comuns, 2 HERO):

- Um HERO com feixes, luzes e um `post.pass`: feixes e luzes gastam os 2 HERO; o `post.pass` é recusado (`pass` devolve false; os ajustes de tela do callback continuam valendo). Em HIGH (3 HERO), os três cabem.
- Um NORMAL com feixes e luzes e outro NORMAL com shader de cartão: feixes e luzes gastam os 2 comuns; o cartão fica sem vaga naquele quadro.
- Um HERO com feixes e um NORMAL com feixes: o passe é pago pelo HERO e desenha os dois; o comum fica livre para cartões e `post.pass`.

### Perfis e qualidade automática (0.11.2)

Os números acima vieram de uma medição: o motor mediu o tempo de quadro com 6 a 60 efeitos desenhados e 1 a 12 passes (`/calamidade_client debug measure all`, VALIDACAO.md). Numa RTX 4060, até 24 efeitos e 12 passes cabem num quadro de 144 Hz sem diferença; com 48, começam quadros perdidos. Os perfis ficaram assim:

| Perfil | Pensado para | Desenhados | Passes comuns | Passes HERO | HERO desenhados | Feixes | Luzes |
|---|---|---|---|---|---|---|---|
| LOW | placa integrada | 3 | 1 | 1 | 2 | 16 | 8 |
| BALANCED | equilíbrio | 8 | 3 | 2 | 2 | 64 | 32 |
| HIGH | placa dedicada | 16 | 6 | 3 | 2 | 128 | 64 |
| ULTRA | máquinas fortes | 32 | 12 | 4 | 2 | 128 | 64 |

- **AUTO** (padrão): o motor olha o p95 do tempo de quadro em janelas de 2 s. Desce um perfil depois de 2 janelas acima de 1,2 × o alvo (60 FPS por padrão, `autoTargetFps`) com efeitos na tela; sobe depois de 4 janelas abaixo de 0,7 × o alvo enquanto o limite corta efeitos. Espera 6 s depois de cada troca, não volta logo ao perfil que estava lento (60 s, dobrando a cada repetição) e **nunca troca durante um efeito HERO**. Com VSync ou limite de FPS igual ao alvo, o AUTO só desce.
- **F8** força um perfil (AUTO → LOW → BALANCED → HIGH → ULTRA → AUTO). **F7** mostra "Qualidade: AUTO → HIGH · subiu de BALANCED há 40 s (p95 …)".
- Cada perfil tem seus seis limites no config de cliente (`[quality.low]`… `[quality.ultra]`) e na aba Qualidade do Atlas, com máximos de segurança: 64 desenhados, 16 passes, 8 passes HERO, 4 HERO, 128 feixes, 64 luzes. HERO nunca passa dos desenhados.
- Para os addons, `post.quality()` continua LOW, BALANCED ou HIGH: ULTRA aparece como HIGH.

### Diagnóstico

O F7 ganha a linha **"Protagonistas (HERO): N desenhadas · X/Y passes"**: quantos HERO foram desenhados e quantos passes do orçamento HERO (de Y = 1/2/3) foram usados, incluindo feixes e luzes pagos por ele. As linhas "Feixes" e "Luzes" dizem qual orçamento pagou cada passe. O CSV de `/calamidade_client record` ganha `heroes`, `heroPasses`, `beams`, `beamPass`, `lights` e `lightPass`.

### Como testar

1. `/calamidade bench 60` (60 Núcleos do Horizonte num arco à frente) e, logo depois, `/vfxsample receita protagonista`.
2. F7 em BALANCED: "6 desenhados", "Protagonistas (HERO): 1 desenhadas · 2/2 passes", "Feixes: 7 … passe HERO", "Luzes: 3 … passe HERO".
3. F8 para LOW: "1/1 passes", os feixes ficam e as luzes somem. F8 para HIGH: "2/3 passes".
4. `/calamidade_client record 8` com e sem o protagonista, para comparar o custo (TESTE-REAL.md, parte 4).

Coberto por testes puros no `checkBudget` (`PriorityCheck`: HERO nunca cortado, teto de 2, orçamento separado e seleção NORMAL idêntica à da 0.8 quando não há HERO; `BeamCheck`: pagamento dos passes compartilhados).

<a id="cap19"></a>

## 19. Integração com outros mods: orientação, fontes, limites e gatilhos

A 0.10.0 prepara o Calamidade para ser usado por outros mods: o **RespectCraft** (Finisher Engine: finalizações entre dois participantes, com rigs GeckoLib, câmera própria e eventos por tick como `EVENT_HIT` de força 1 a 3 e `EVENT_FALL`), itens, blocos e ataques de mobs. Quatro peças novas, todas na API pública `dev.calamidade_awakening.api.v1`:

1. **Orientação por instância**: um efeito pode começar com yaw e pitch, e seus pontos, feixes e luzes viram junto.
2. **Fontes, limites e reserva**: toda instância sabe quem a começou (jogador, mob, bloco ou script); o servidor limita cada fonte e guarda vagas para jogadores.
3. **Gatilhos prontos** (`EffectTriggers`): item, block entity e entidade, sem depender de GeckoLib.
4. **Consumo como biblioteca**: um modelo de `build.gradle` que baixa o JAR do release do GitHub com SHA-256.

Addons da 0.9 continuam funcionando sem mudança no código: sem orientação, o referencial é o dos eixos do mundo, e as fontes e os limites só recusam o que antes passaria de 64 instâncias, de 16 por jogador ou da reserva. O protocolo de rede mudou (pacote `event_v2`): **servidor e clientes precisam da mesma versão do motor**.

### 1. Orientação por instância

#### O referencial

Uma instância orientada tem um referencial próprio, com os eixos locais do Minecraft (os mesmos de `^x ^y ^z` nos comandos):

| Eixo local | `Point.center(x, y, z)` | `Point.facing(direita, cima, frente)` | Com yaw 0 e pitch 0 |
|---|---|---|---|
| esquerda | `+x` | `-direita` | leste (+X) |
| cima | `+y` | `cima` | cima (+Y) |
| frente | `+z` | `frente` | sul (+Z) |

Yaw e pitch em graus, na convenção do Minecraft: **yaw 0 olha para o sul**, 90 para o oeste, -90 para o leste, 180 para o norte; **pitch positivo olha para baixo**, de -90 a 90. Sem orientação (yaw 0, pitch 0) o referencial é exatamente o dos eixos do mundo, por isso efeitos escritos para a 0.9 ficam idênticos quando ninguém passa orientação, e viram quando alguém passa.

O que gira com a instância:

| Gira | Não gira |
|---|---|
| Pontos `Point.center(...)` e `Point.facing(...)` de feixes e luzes | Pontos `Point.world(...)` (posição fixa) |
| Deslocamentos por trilha (`Beam.Param.FROM_X`…`TO_Z`, `Light.Param.X/Y/Z`) | Deslocamentos de pontos de entidade (`anchor`, `anchorEye`, `caster`…: eixos do mundo) |
| O deslocamento da âncora (`Placement.on(entidade, offset)`, `follow(..., true)`) | Discos e anéis de luz no chão (só o centro gira; continuam horizontais) |
| `ctx.facing(...)`/`ctx.forward()` nos cues; `post.facing(...)` e `world.facing(...)` nas camadas | A geometria e os volumes embutidos (`Shape`, `Material`) e shaders de addon que não usam `post.facing` |

#### Como começar orientado

```java
// Virado para onde o jogador olha (só na horizontal):
Effects.start(ID, level, posicao, jogador.getYRot(), 0);
Effects.start(ID, jogador, posicao, jogador.getYRot(), jogador.getXRot());   // com conjurador

// Placement: posição ou âncora, orientação, conjurador, fonte, recarga e bloco vinculado.
Effects.start(ID, level, Placement.at(olhos).withLookOf(jogador).shifted(.3, -.25, .4).withCaster(jogador));
Effects.start(ID, level, Placement.at(vitima.getBoundingBox().getCenter()).arrivingFrom(atacante.getEyePosition()));
Effects.start(ID, level, Placement.at(posicao).facing(alvo));                 // olhando para um ponto

// Preso a um mob, com o yaw seguindo o corpo dele a cada tick e quadro:
Effects.start(ID, level, Placement.on(mob).shifted(0, 1.2, .6).followingBody());
Effects.follow(ID, mob, new Vec3(0, 1.2, .6), true);                         // o mesmo, forma curta
```

| `Placement` | O que faz |
|---|---|
| `at(posição)`, `at(posição, yaw, pitch)` | posição fixa, com ou sem orientação |
| `on(entidade)`, `on(entidade, offset)` | presa à entidade (pés + offset no referencial da instância) |
| `withOrientation(yaw, pitch)`, `withYaw(yaw)` | orientação explícita (yaw qualquer, normalizado; pitch em [-90, 90]) |
| `withLookOf(entidade)` | o olhar da entidade (`getYRot`, `getXRot`) |
| `facing(alvo)` | olhando da posição (ou dos olhos da âncora) para `alvo` |
| `arrivingFrom(origem)` | na direção de quem chega de `origem`: a direção de um golpe, do atacante para a vítima |
| `shifted(direita, cima, frente)` | desloca no referencial; numa posição fixa usa a orientação já definida (defina antes), numa âncora soma ao offset |
| `followingBody()` | o yaw segue o corpo da âncora (`yBodyRot`, interpolado no cliente como o renderizador faz); o yaw da Placement vira um desvio; o pitch fica fixo |
| `withCaster(jogador)` | câmera do efeito para esse jogador, `ctx.caster()` e pontos `caster*` |
| `withSource(fonte)`, `withCooldown(ticks)`, `boundTo(blockEntity)` | seção 2 |

No servidor, o `Effects.Context` dos cues traz `yaw()`, `pitch()`, `facing(direita, cima, frente)` e `forward()` do momento do cue (já com o yaw do corpo, se a instância o segue). No cliente, `AddonLayers.Post` e `AddonLayers.World` trazem `yaw()`, `pitch()` e `facing(...)` do quadro.

### 2. Fontes, limites e reserva

#### Quem começou cada instância

`EffectSource` tem quatro tipos:

| Tipo | Quem | Limite padrão por fonte | Usa a reserva |
|---|---|---|---|
| `PLAYER` | um jogador (cartões, itens, comandos com jogador conjurador, efeitos presos a jogadores) | 16 | sim |
| `ENTITY` | uma entidade que não é jogador (ataques de mobs) | 4 | não |
| `BLOCK` | um bloco (dimensão e posição) | 2 | não |
| `SCRIPT` | código sem fonte individual (comandos, datapacks, lógica de mod) | sem limite por fonte | não |

Quando o código não diz, o motor escolhe: o bloco vinculado (`boundTo`), senão o conjurador, senão a âncora (`EffectSource.entity`: PLAYER para jogadores), senão SCRIPT. `Effects.start(id, level, posição)` é SCRIPT; `Effects.start(id, jogador, posição)` é PLAYER; `Effects.follow(id, entidade, offset)` é a entidade.

#### Limites do servidor

`serverconfig/calamidade_awakening-server.toml` de cada mundo (também editável na lista de mods em um jogador):

| Opção | Padrão | Faixa | Significado |
|---|---|---|---|
| `maxPerPlayer` | 16 | 1..64 | instâncias ativas por jogador |
| `maxPerEntity` | 4 | 1..64 | instâncias ativas por mob |
| `maxPerBlock` | 2 | 1..64 | instâncias ativas por bloco |
| `playerReserve` | 16 | 0..64 | das 64 vagas do servidor, quantas só jogadores usam: mobs, blocos e scripts dividem as outras 48 |

Um pedido acima de qualquer limite é **recusado sem erro**: `Effects.start` devolve `Optional.empty()` (os gatilhos devolvem vazio ou `false`). O `/calamidade bench`, que usa fonte SCRIPT, chega a 48 com a reserva padrão (`playerReserve = 0` libera as 64).

#### Recarga por fonte

A recarga é por fonte **e** por efeito, no servidor:

```java
var mob = EffectSource.entity(zumbi);
Effects.cooldownReady(mob, ID, level);        // pode começar agora?
Effects.cooldownLeft(mob, ID, level);         // ticks restantes
Effects.startCooldown(mob, ID, level, 60);    // começa (0 limpa)
Effects.start(ID, level, Placement.on(zumbi).withCooldown(60));   // confere e começa numa chamada
```

Blocos usam `EffectSource.block(level, pos)` (ou `block(blockEntity)`); jogadores, `EffectSource.player(jogador)`. A recarga dos cartões do Focus é a do jogador.

#### Diagnóstico

- **F7**: linha "Fontes: N jogadores · N mobs · N blocos · N scripts" (instâncias residentes no cliente). O CSV de `/calamidade_client record` ganha as colunas `players`, `entities`, `blocks` e `scripts`.
- **`/calamidade status`**: ativas por tipo, os limites em vigor e quantos pedidos cada limite recusou desde que o servidor abriu.

### 3. Gatilhos prontos (`EffectTriggers`)

Cada gatilho é uma configuração imutável (cada método devolve uma cópia): guarde em um campo `static final`. O efeito só precisa estar registrado quando o gatilho dispara.

#### Item

```java
public class Cajado extends Item {
    static final EffectTriggers.ItemTrigger RAIO = EffectTriggers.item(RAIO_ID).offset(.3, -.25, .4).cooldown(30).durability(1);
    static final EffectTriggers.ItemTrigger GOLPE = EffectTriggers.item(GOLPE_ID).at(EffectTriggers.ItemTrigger.Spot.TARGET);
    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return RAIO.use(level, player, hand);
    }
    @Override public boolean hurtEnemy(ItemStack stack, LivingEntity alvo, LivingEntity atacante) {
        GOLPE.attack(stack, alvo, atacante);
        return super.hurtEnemy(stack, alvo, atacante);
    }
}
```

| Ponto (`at`) | Onde e como vira |
|---|---|
| `EYES` (padrão) | nos olhos, virado pelo olhar (yaw e pitch): `Point.facing(0, 0, 24)` é sempre "24 blocos à frente" |
| `CASTER` | preso aos pés do usuário, yaw seguindo o corpo (auras, efeitos carregados) |
| `AIM` | no primeiro bloco mirado, até `reach` (32 por padrão), virado pelo yaw do olhar |
| `TARGET` | no meio do alvo do ataque, virado dos olhos do atacante para ele (sem alvo, como `AIM`) |

O usuário é a fonte (PLAYER para jogadores) e, sendo jogador, o conjurador. Depois de uma partida aceita, o item perde `durability` pontos (não em criativo) e, para jogadores, mostra a recarga na barra. `fire(usuário, mão, alvo)` dispara de qualquer lugar no servidor (por exemplo, `releaseUsing`). Receita completa: [15-cajado.md](ai/receitas/15-cajado.md).

#### Block entity

```java
public class PilarEntidade extends BlockEntity {
    static final EffectTriggers.BlockTrigger PULSO = EffectTriggers.blockEntity(PULSO_ID).redstone().period(20);
    private final EffectTriggers.BlockTrigger.Component efeito = PULSO.attach(this);
    public PilarEntidade(BlockPos pos, BlockState state) { super(TIPO.get(), pos, state); }
    static void tick(Level level, BlockPos pos, BlockState state, PilarEntidade self) { self.efeito.tick(); }
}
// No bloco: getTicker devolve createTickerHelper(type, TIPO.get(), PilarEntidade::tick) no servidor.
```

| Modo | Quando começa | Com sustain | `period` |
|---|---|---|---|
| `PERIODIC` (padrão, 40 ticks) | a cada `period` ticks | começa uma vez e fica preso | 1..72000 |
| `REDSTONE` | na borda de subida do sinal | preso enquanto ligado; `release()` ao desligar | 0: uma vez por borda; mais: repete enquanto ligado |
| `PROXIMITY` (`proximity(raio)`) | quando um jogador entra no raio | preso enquanto houver jogador | como no REDSTONE |

O centro é a base do bloco mais `offset(direita, cima, frente)` (padrão 0, 1, 0), virado pela propriedade `facing`/`horizontal_facing` (ou `yaw(...)` fixo). A instância nasce vinculada ao bloco (`Placement.boundTo`): **quebrar o bloco, trocá-lo ou descarregar o chunk encerra o efeito**, mesmo se o mod não avisar (o motor confere `BlockEntity.isRemoved()`, que o jogo marca nos três casos). Partidas recusadas são tentadas de novo no máximo a cada `max(period, 20)` ticks. Receita: [16-pilares.md](ai/receitas/16-pilares.md).

#### Entidade (ataques de mobs)

```java
static final EffectTriggers.EntityTrigger FEIXE = EffectTriggers.entity(ID).offset(0, 1.25, .35).cooldown(20);
// NeoForge.EVENT_BUS, servidor:
void dano(LivingDamageEvent.Post e) {
    if (e.getSource().getEntity() instanceof Zombie zumbi) FEIXE.fire(zumbi, e.getEntity());
}
```

`fire(mob)` vira a instância com o corpo do mob, seguido a cada tick e quadro; `fire(mob, alvo)` a vira para o alvo no instante do golpe (o centro continua preso ao mob, e o offset fica nivelado, sem inclinar com a mira). O mob é a fonte e a âncora: os cues recebem `ctx.anchor()`, os pontos `anchor*` resolvem para ele e a instância acaba quando ele some. Receita: [17-zumbi.md](ai/receitas/17-zumbi.md).

### 4. Mobs animados com GeckoLib (ou outro rig)

O Calamidade **não depende do GeckoLib**; o código abaixo fica no mod do usuário. A regra: **a animação roda nos clientes, o efeito começa no servidor**. Os handlers de keyframe do GeckoLib (som, partícula, instrução personalizada) rodam em cada cliente, então não servem para começar efeitos nem para causar dano.

**Padrão recomendado (servidor manda nos dois):** no servidor, no mesmo tick, dispare a animação e o efeito; escreva a Timeline do efeito com os tempos da animação (segundos do Blockbench × 20 = ticks): um marcador no keyframe do golpe para o cue de dano, fases para preparação e recuperação.

```java
// No mod com GeckoLib (nomes do GeckoLib 4.x para 1.21.1; confira com javap na versão que o seu mod usa).
public class Golem extends Monster implements GeoEntity {
    private static final RawAnimation ATAQUE = RawAnimation.begin().thenPlay("animation.golem.ataque");
    // Animação de 1,25 s (25 ticks) com o golpe no keyframe de 0,6 s (tick 12).
    static final Timeline ROTEIRO = Timeline.builder(30)
        .phase("preparo", 0, 12, 4, 0)
        .phase("golpe", 12, 20, 0, 8)
        .track("feixe", keyframe(10, 0f), keyframe(12, 1f, Easing.EASE_OUT), keyframe(20, 0f, Easing.SMOOTH))
        .marker("golpe", 12)
        .build();
    static final EffectTriggers.EntityTrigger GOLPE = EffectTriggers.entity(GOLPE_ID).offset(0, 1.6, .8);

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "ataque", 0, state -> PlayState.STOP)
            .triggerableAnim("golpe", ATAQUE));
    }

    /** Chamado pelo goal de ataque, no servidor, quando o ataque começa. */
    void comecarAtaque(LivingEntity alvo) {
        triggerAnim("ataque", "golpe");   // o GeckoLib sincroniza a animação com os clientes
        GOLPE.fire(this, alvo);           // o efeito começa no mesmo tick; o marcador "golpe" cai no keyframe do golpe
    }
}
// Construtor do mod: Effects.register(GOLPE_ID, ...); Effects.timeline(GOLPE_ID, Golem.ROTEIRO);
// Effects.beams(GOLPE_ID, ...track(Beam.Param.REVEAL, "feixe")...);
// Effects.cue(GOLPE_ID, "golpe", ctx -> { /* dano em ctx.living(3) na frente: ctx.forward() */ });
```

Detalhes:

- **Ossos (a ponta do cajado, a mão):** as posições dos ossos só existem no cliente. Meça no Blockbench onde o osso está no keyframe do golpe e use esse deslocamento no `offset` do gatilho ou em `Point.facing`; com `followBody`, ele gira com o mob.
- **Keyframes de instrução** servem para detalhes só de cliente (partículas, som local). Não mande pacote do cliente para o servidor começar um efeito: atrasa e confia no cliente.
- **Golpes repetidos:** o limite por mob (4) e a recarga do gatilho seguram uma animação em loop.

### 5. O Finisher Engine do RespectCraft

Um esboço do lado do RespectCraft (nomes da API do Finisher são ilustrativos):

```java
// Servidor, ouvindo os eventos por tick do Finisher Engine.
void aoEvento(FinisherEvent e) {
    ServerLevel level = (ServerLevel) e.vitima().level();
    switch (e.tipo()) {
        case EVENT_HIT -> {
            ResourceLocation id = switch (e.forca()) { case 1 -> HIT_LEVE; case 2 -> HIT_MEDIO; default -> HIT_FORTE; };
            Effects.start(id, level, Placement.at(e.vitima().getBoundingBox().getCenter())
                .arrivingFrom(e.atacante().getEyePosition())      // "frente" = direção do golpe
                .withSource(EffectSource.entity(e.atacante())));
        }
        case EVENT_FALL -> Effects.start(QUEDA, level, Placement.at(e.vitima().position())
            .withYaw(e.atacante().getYRot()).withSource(EffectSource.entity(e.atacante())));
    }
}
```

- **Força 1 a 3:** três efeitos (ou um efeito com trilhas diferentes) escolhidos pela força; o golpe final pode ser `withPriority(Effects.Priority.HERO)` na definição, para nunca ser cortado pelo limite de desenhados.
- **Direção:** `arrivingFrom(atacante)` põe a "frente" do efeito na direção do golpe; feixes e luzes escritos com `Point.facing` saem para o lado certo, seja qual for o lado da câmera.
- **Câmera:** o Calamidade só toca câmera para efeitos com tomadas de cartão ou `AddonLayers.film`, e só para o conjurador. Efeitos do finisher sem `film` não mexem na câmera do RespectCraft.
- **Fontes e limites:** golpes rápidos de um mesmo mob podem passar de 4 instâncias se cada efeito durar muito. Use efeitos curtos (10 a 20 ticks), a fonte do jogador quando é ele quem finaliza (16 por padrão) ou `EffectSource.script()` para a cena inteira (sem limite por fonte, ainda dentro das 48 vagas não reservadas). O dono do servidor também pode subir `maxPerEntity`.
- **Oclusão:** os rigs são entidades desenhadas pelo jogo e escrevem profundidade; feixes atrás deles ficam escondidos como atrás de blocos.

### 6. Consumo como dependência

Sem Maven: uma task do Gradle baixa `calamidade_awakening-0.10.0.jar` do release do GitHub e a RimuLib do CurseForge, confere os dois por SHA-256 e os põe em `libs/`; o projeto compila com `compileOnly` e roda com `runtimeOnly`. O modelo completo, igual ao projeto real `examples/consumidor` (conferido pelo build), está em [docs/ai/usar-como-dependencia.md](ai/usar-como-dependencia.md), com integração opcional e problemas comuns.

O Calamidade 0.10.0 declara `neoforge [21.1,21.2)`: os releases saem da 21.1.267 e a 0.10.0 foi conferida com a 21.1.265 (compilação, testes e o roteiro em jogo; veja [VALIDACAO.md](VALIDACAO.md)). `./gradlew build -Pneoforge.version=21.1.265` repete a conferência.

### 7. Limites e custo

| Item | Limite |
|---|---|
| Instâncias no servidor | 64; por padrão 16 só para jogadores |
| Por fonte (padrão) | 16 por jogador, 4 por mob, 2 por bloco; script sem limite por fonte |
| Recarga por fonte e efeito | 0..72000 ticks |
| Yaw e pitch | yaw qualquer valor finito (normalizado para [-180, 180)); pitch em [-90, 90] |
| `Placement.on(..., offset)` e `shifted` | até 1024 blocos por eixo |
| Gatilho de item | `reach` 0,5..256 blocos; durabilidade 0..1024 por partida |
| Gatilho de bloco | `period` até 72000 ticks; raio de aproximação 0,5..128 blocos |

Orientação não custa nada a mais por quadro: é uma rotação por ponto no cliente. Os gatilhos rodam no servidor e só leem o sinal de redstone ou a lista de jogadores do mundo por tick.

### 8. Testes

- `./gradlew build`: `OrientationCheck` (eixos, igual a `Vec3.directionFromRotation`, ortonormal, ida e volta, `Placement`, `Context`), `StageEventCheck` (o pacote `event_v2` leva orientação e fonte), `SourceCheck` (fontes, admissão, simulação aleatória, recarga), `TriggerCheck` (modos de bloco e validação dos gatilhos).
- No jogo: receitas 14 a 17, F7 ("Fontes"), `/calamidade status`. Roteiro completo em [TESTE-REAL.md](TESTE-REAL.md), parte 5.

<a id="cap20"></a>

## 20. Terrain API: destruição, crateras e objetos que viram blocos reais

Até a 0.10, o motor era cosmético: um meteoro do Calamidade caía, explodia em luz e deixava o chão intacto. Para cavar uma cratera, um addon teria de chamar `level.setBlock` milhares de vezes num cue (caro e sem desfazer) ou acender TNT (ainda mais caro: raios, drops, física, entidades e luz bloco a bloco, e nenhuma forma controlada). A 0.11 traz a **Terrain API**: o efeito declara uma escavação, uma borda queimada e o que fica no lugar, e o motor troca os blocos em massa, direto nas seções dos chunks, **dentro do impact frame**, como um `/fill` com ar, enquanto o clarão esconde o instante em que os blocos somem e as seções são reenviadas. Depois, um calor desenhado pelo cliente cobre a área por alguns segundos e esfria.

Quatro usos, todos com a mesma API:

1. **Crateras e rasgos:** a forma (esfera, tigela, cápsula, cilindro e combinações) com borda irregular, e uma casca de blocos "queimados" em volta.
2. **Dublê → real:** o objeto que cai é só desenho (uma esfera em chamas do motor); no impacto ele vira blocos reais no centro da cratera, e o desenho esmaece por cima.
3. **Construções que caem:** uma estrutura `.nbt` cai como malha de blocos e fica posicionada no mundo, girada com o yaw do efeito.
4. **Segurança e desfazer:** regras do servidor, um evento cancelável para mods de proteção e `/calamidade terrain undo`.

> **Destruição não significa automaticamente escavar + transformar + preencher.** Escavação (`carve`), casca transformada (`burn`), preenchimento (`fill`), estrutura (`structure`) e dublê (`standIn`) são peças **independentes**; só `carve(forma)` e `commitAt(marcador)` são obrigatórios. Escolha o conjunto mínimo que produz o resultado pedido, e lembre que parte da devastação pode ser só visual, sem trocar bloco nenhum. Os exemplos deste capítulo e as receitas 18 a 21 são casos de uso, não a configuração padrão: veja [Escolher a operação](#escolher-a-operação) e [Custo de uma destruição](#custo-de-uma-destruição) antes de copiar um deles.

> **Mexe no mundo de verdade.** Diferente da Light e da Atmosphere, a Terrain API muda blocos no servidor: é salvo, vale para todos os jogadores e só volta com o desfazer (por 10 minutos, padrão). Use mundos de teste ao experimentar e confira as regras do servidor (seção [Segurança](#segurança)).

O protocolo de rede ganhou um canal (`terrain_v1`): **servidor e clientes precisam da mesma versão do motor.** Addons da 0.10 continuam funcionando sem mudança no código: quem não chama `Effects.terrain` não muda nada.

### Exemplo completo

O meteoro da receita 19: uma esfera em chamas cai do céu, abre uma cratera com borda queimada e vira uma esfera de ouro bruto. É o caso **mais completo** (escavação, casca, preenchimento e dublê juntos), escolhido para mostrar todas as peças; não é a versão mínima de uma cratera. A versão mínima e as comparações estão em [Escolher a operação](#escolher-a-operação).

```java
static final Timeline TIMELINE = Timeline.builder(320)
    .phase("queda", 0, 60, 4, 2)
    .phase("revelacao", 60, 110, 2, 20)
    .marker("impacto", 60)
    .build();

static final TerrainEdit CRATERA = TerrainEdit.carve(TerrainShape.crater(8, 5).profile(2.2f)
        .union(TerrainShape.sphere(3.5f).offset(0, -3, 0)).rough(1.2f, 3))
    .commitAt("impacto")                                        // marcador da Timeline
    .burn(TerrainPalette.burnt(), 2)                            // casca queimada de 2 blocos
    .fill(TerrainEdit.Fill.solid("minecraft:raw_gold_block", 2.5f).at(0, -3.5f, 0))   // o meteoro real
    .standIn(TerrainEdit.StandIn.sphere(2.5f).from(-18, 90, -30).fall(4).reveal(40).trail(22).color(0xffff7a24).build())
    .cooling(240)                                               // calor esfria em 12 s
    .build();

public static void register() {
    // Impact no MESMO tick do marcador, com 7 ticks: o clarão esconde a troca dos blocos.
    Effects.register(ID, new Effects.Definition(320, 40, 0xffff7a24, Effects.Shape.NONE, Effects.Material.NONE,
        null, null, new Effects.Impact(60, 7, .85f, Effects.ImpactStyle.TINTED_FLASH)).withRange(256));
    Effects.timeline(ID, TIMELINE);
    Effects.terrain(ID, CRATERA);                               // depois da timeline
}

// Servidor: começa no chão, virado com o olhar do jogador (a queda vem de trás e da esquerda dele).
Effects.start(ID, player.serverLevel(), Placement.at(posicao, player.getYRot(), 0).withCaster(player));
```

Nenhum shader, nenhuma camada de cliente: o motor desenha o dublê, o rastro, o calor, as luzes e a poeira.

### Escolher a operação

> **0.16.6 (English): natural by default.** Excavation (`carve`), temporary aftermath (client heat, cracks, glow, smoke)
> and permanent transformation (`burn` with a `TerrainPalette`) are independent. Ordinary energy strikes only carve, so
> surrounding ice, snow, sand and grass stay natural; palettes (`burnt`, `molten`, `vitrified`) are opt-in for meteors,
> transmutation and attacks meant to leave the ground changed. No biome-dependent replacement. See
> [TERRAIN-0.16.6.md, section 4.1](TERRAIN-0.16.6.md#41-natural-destruction-three-independent-layers).

**Princípio:** use a operação mais adequada ao resultado pedido, não a mais completa por padrão. Um pedido de "destruição" autoriza escavar; sozinho, ele não autoriza transformar a casca, preencher nem construir. Cada peça a mais troca blocos **reais** no servidor (salvos com o mundo, vistos por todos os jogadores, desfeitos só com `/calamidade terrain undo` dentro do prazo) e soma trabalho ao commit. Isto é um guia de escolha, não uma proibição: crateras enormes, cascas transformadas, preenchimentos e estruturas continuam à disposição de quem quer esse resultado.

Regra prática para agentes: leia o pedido, liste o que precisa **ficar** no mundo depois do efeito e use só as peças que produzem isso. O que só precisa **aparecer** durante a cena é trabalho do cliente (calor, dublê, feixes, luz, atmosfera, impact frame).

#### Os cinco modos

| Modo | Peças | O servidor muda | Só no cliente |
|---|---|---|---|
| **A. Escavação** | `carve(forma)` | o que está dentro da forma vira ar; a vedação mínima em volta (abaixo) | calor sobre as faces (brasa, fissuras, fumaça, luz laranja) por `cooling` ticks, salvo `noHeat()` |
| **B. Escavação + casca transformada** | `carve` + `burn(paleta, espessura)` | o mesmo de A, mais os sólidos da casca trocados por blocos da paleta, de forma permanente | o mesmo calor |
| **C. Escavação + preenchimento** | `carve` + `fill(Fill.solid/shell)` | o mesmo de A, mais uma esfera de blocos reais escrita por cima de tudo | calor; dublê opcional (`standIn`) |
| **D. Estrutura** | `carve` (forma mínima, se não quer buraco) + `structure(id)` | a forma, mais os blocos do template, inclusive o ar dele | malha do dublê de estrutura (`StandIn.structure()`), poeira, calor |
| **E. Só visual** | nenhum `Effects.terrain` | nada | impact frame, feixes, luz, atmosfera, céu, passes e malhas do addon, câmera |

**A. Escavação (`carve` sozinho).** Para abrir crateras, buracos, trincheiras (`TerrainShape.trench`), túneis e cavidades (`sphere`, `trench` com pitch, `offset` para baixo) ou tirar um pedaço de um morro. É a escolha inicial de quase todo pedido de destruição. "Só escavar" **não** é remoção absolutamente pura: o motor mantém regras de integridade que não dependem de `burn`:

- fluidos que tocam o espaço cavado por uma face são **vedados** (pedra no lugar da água, obsidiana no da lava), para a água não escorrer para dentro;
- blocos não sólidos que tocam a cratera (plantas, neve, tochas) e folhas viram ar; troncos e sólidos encostados ficam como estão;
- bedrock, blocos com dureza < 0, block entities (salvo permissão explícita), a tag `calamidade_awakening:terrain_protected` e as posições tiradas pela proteção (borda do mundo, spawn, listeners de explosão) ficam intactos mesmo dentro da forma;
- no fim, os blocos logo **fora** da área escrita recebem uma atualização de forma, de vizinho e de fluido (sem cascata): a areia de fora que perdeu o apoio cai, como no jogo.

Não existe hoje um modo sem vedação; ela faz parte da segurança do mundo. O calor do cliente aparece também sem `burn` (o passe usa no mínimo 1 bloco de espessura para a brasa): a cratera parece recém-queimada e esfria, sem trocar bloco nenhum. Para nem isso, `noHeat()`.

**B. Escavação + casca transformada (`burn`).** Para quando a superfície deve **continuar** transformada depois que o calor esfria: terreno carbonizado (`TerrainPalette.burnt()`), rocha vitrificada, solo congelado, cristais (paleta própria com `TerrainPalette.builder()` e as faixas `FLOOR`, `WALL`, `RIM`). `burn` troca **blocos reais**: todo sólido até `espessura` blocos da forma recebe um bloco da paleta, o que é salvo, conta no volume planejado, gasta orçamento por tick e entra no snapshot de desfazer. Não é uma pintura. Se o pedido é "parece queimado logo depois do impacto", o calor do modo A já resolve, de graça para o servidor. A espessura engrossa a casca inteira: comece com 1. A paleta padrão tem blocos de magma, que emitem luz (cada um pede recálculo de luz). `burn` age em volta do espaço cavado; para "transformar a superfície sem abrir buraco", use uma escavação rasa (por exemplo `TerrainShape.crater(10, 1)`) com `burn(paleta, 1)`: não há operação de transformar sem escavar.

**C. Escavação + preenchimento (`fill`).** Para material físico que deve existir depois do impacto: o núcleo de um meteoro, um cristal nascendo na cratera, uma rocha, um depósito. `Fill.solid(bloco, raio)` é uma esfera maciça; `Fill.shell(bloco, raio)` é uma esfera oca com 1 bloco de parede (as posições a mais de `raio − 1` do centro); raio até 16, posição com `at(direita, cima, frente)`. O preenchimento é escrito **por cima de tudo**, inclusive do ar: toda posição da esfera vira o bloco (menos as protegidas), dentro ou fora da cratera, e substitui a escavação e a casca nessas posições. Uma esfera pequena é barata (raio 2: 33 blocos); uma maciça de raio 16 escreve cerca de 17 000, mais que muitas crateras. Um efeito pode impressionar muito sem preenchimento: não use `fill` como enfeite automático de destruição.

**D. Estrutura (`structure`).** Para uma construção do Minecraft que precisa surgir ou **ficar** no mundo: uma torre que cai e permanece, ruínas predefinidas, um abrigo materializado. O template (`.nbt`, até 32 por eixo) é escrito inteiro, inclusive o ar salvo nele, que limpa o interior. `carve` continua obrigatório: para pousar sem cratera, use uma forma mínima (`TerrainShape.sphere(1)`). Não use estrutura para poeira, destroços temporários, fogo ou fumaça: o dublê e a poeira do motor, feixes, luz e as camadas do addon fazem isso sem tocar no mundo.

**E. Destruição só visual.** Uma cena de devastação nem sempre precisa trocar blocos. Já existem, sem Terrain API: `Effects.Impact` (impact frame), feixes (`Effects.beams`), luz visual (`Effects.lights`), atmosfera (`Effects.atmosphere`), camadas de céu (`Effects.sky`, 0.12), passes de pós com shader próprio (`AddonLayers.post`), malhas de mundo (`AddonLayers.world`), câmera (`AddonLayers.film`), tremor e efeitos de tela pelos métodos de `AddonLayers.Post` (que respeitam a acessibilidade) e partículas e sons nos cues. **Nada disso muda o mundo:** o terreno continua intacto para todos os jogadores, para colisão, mobs e outros mods, e não sobra marca quando o efeito acaba. É espetáculo, não destruição física; deixe essa diferença clara para quem pediu. O dublê (`standIn`) também é só desenho, mas faz parte de uma edição de terreno e precisa de um `carve` com marcador.

#### Tabela de decisão

Estratégia **inicial**; acrescente peças quando o pedido pedir o resultado que elas produzem.

| Pedido | Estratégia inicial | Observação |
|---|---|---|
| Abrir uma cratera | `carve` (`crater` ou `sphere`) | o calor do cliente já dá o aspecto de recém-queimado |
| Abrir uma trincheira ou um rasgo | `carve` + `TerrainShape.trench`, virado por `Placement` (yaw) | a borda queimada da receita 18 é opcional |
| Túnel ou cavidade | `carve` com `trench` e pitch, ou `sphere` com `offset` para baixo | |
| Cratera com chão queimado que fica | `carve` + `burn(TerrainPalette.burnt(), 1)` | |
| Superfície vitrificada, congelada ou cristalizada | escavação rasa + `burn` com paleta própria | se é só durante a cena: calor (`glow`, `cooling`) |
| Cratera contendo uma rocha real | `carve` + `fill` | raio do preenchimento proporcional ao objeto |
| Meteoro que deixa núcleo sólido | `carve` + `fill` + `standIn` opcional | receita 19 |
| Estrutura que cai e permanece | `structure` (+ `StandIn.structure()`), cratera só se fizer sentido | receita 21; forma mínima `sphere(1)` |
| Explosão cinematográfica | só visual; terreno opcional | [exemplo 4](#4-explosão-só-visual) |
| Dragão destruindo o solo | escavação proporcional ao impacto, só nos golpes que importam | [exemplo 5](#5-ataque-repetido-de-dragão-ou-chefe) |
| Dragão vitrificando a superfície | `burn` com paleta própria se deve ficar; calor se é só da cena | |
| Chefe atacando repetidamente | controlar volume, frequência e concorrência | [Dragões, chefes e ataques repetidos](#dragões-chefes-e-ataques-repetidos) |
| Destruição gigantesca | comparar troca real com simulação visual; medir | [Custo de uma destruição](#custo-de-uma-destruição) |

#### Cinco exemplos comparáveis

Os três primeiros são a **mesma cratera**, mudando uma linha. Registro comum:

```java
static final Timeline TIMELINE = Timeline.builder(200).marker("impacto", 10).build();
static final TerrainShape FORMA = TerrainShape.crater(6, 3.5f).rough(1, 3);

public static void register() {
    // Impact no tick do marcador: o clarão esconde a troca dos blocos.
    Effects.register(ID, new Effects.Definition(200, 12, 0xffff5a14, Effects.Shape.NONE, Effects.Material.NONE,
        null, null, new Effects.Impact(10, 5, .7f, Effects.ImpactStyle.MONOCHROME)));
    Effects.timeline(ID, TIMELINE);
    Effects.terrain(ID, SO_CAVAR);   // ou CARBONIZADA, ou COM_CRISTAL
}
```

##### 1. Só escavar

```java
static final TerrainEdit SO_CAVAR = TerrainEdit.carve(FORMA).commitAt("impacto").build();
```

- **Servidor:** a tigela vira ar; vedação de fluidos e queima de plantas na borda; atualização da casca externa.
- **Só no cliente:** clarão, brasa e fumaça que esfriam em 200 ticks (padrão), luz laranja.
- **Opcional:** nada além de `commitAt`; o calor sai com `noHeat()`.
- **Custo:** o menor dos três (tabela abaixo).
- **Escolha quando:** o pedido é abrir, cavar, destruir ou rasgar o terreno.

##### 2. Escavar e carbonizar a superfície

```java
static final TerrainEdit CARBONIZADA = TerrainEdit.carve(FORMA).commitAt("impacto")
    .burn(TerrainPalette.burnt(), 1)
    .build();
```

- **Servidor:** o mesmo de 1, mais cada sólido da casca de 1 bloco trocado por blackstone, basalto, magma, terra grossa e afins, para sempre (até o desfazer).
- **Só no cliente:** o mesmo calor de 1.
- **Opcional:** `burn` inteiro; espessura acima de 1 só se a casca precisar ser grossa.
- **Custo:** escreve cerca do dobro de blocos de 1 neste exemplo; os blocos de magma pedem recálculo de luz.
- **Escolha quando:** o chão deve continuar queimado, vitrificado ou congelado depois da cena.

##### 3. Escavar e deixar um cristal real

```java
static final TerrainEdit COM_CRISTAL = TerrainEdit.carve(FORMA).commitAt("impacto")
    .fill(TerrainEdit.Fill.solid("minecraft:amethyst_block", 2).at(0, -2.5f, 0))
    .build();
```

- **Servidor:** o mesmo de 1, mais uma esfera de ametista de raio 2 no fundo (33 blocos), escrita mesmo onde já era ar.
- **Só no cliente:** o calor; com `standIn(...)`, um objeto caindo que vira o cristal.
- **Opcional:** `fill`; `Fill.shell` deixa a esfera oca.
- **Custo:** quase igual ao de 1 com raio 2; cresce com o cubo do raio.
- **Escolha quando:** um objeto físico precisa existir depois do impacto.

Medido com o planejador puro (`TerrainPlanner.plan`, o mesmo do servidor), origem na superfície de um mundo plano hipotético (sólido abaixo da origem, ar acima). "Escritos" são as posições cujo estado mudaria nesse mundo; num mundo real (grama, plantas, água, cavernas), o número muda.

| Exemplo | Volume planejado | Escritos (mundo plano) |
|---|---|---|
| 1. `carve` | 982 | ≈ 197 |
| 2. `carve` + `burn(…, 1)` | 1 102 | ≈ 385 |
| 2b. `carve` + `burn(…, 2)` | 1 702 | ≈ 647 |
| 3. `carve` + `fill` sólido de raio 2 | 982 | ≈ 205 |
| `fill` sólido de raio 16 (sozinho) | 17 080 | ≈ 17 080 |

Leitura: o volume planejado conta também o ar (a parte da tigela acima do chão e a vedação que cai no ar), por isso fica bem acima do que é escrito; `burn` é a peça que mais cresce com a espessura; um preenchimento pequeno quase não pesa, um grande pesa mais que a cratera. Para conferir a contagem: a esfera de raio 24 com casca de 2 do teste em jogo dá, pela mesma conta, 73 508 planejados e 36 754 escritos, exatamente o que o teste registrou.

##### 4. Explosão só visual

Uma explosão enorme na tela, com o chão intacto: coluna de luz, onda de luz no chão, clarão, céu e névoa tingidos.

```java
static final Timeline EXPLOSAO_TL = Timeline.builder(120)
    .phase("clarao", 10, 24, 1, 10)
    .phase("brasa", 10, 120, 2, 60)
    .track("onda", keyframe(10, 0f), keyframe(50, 24f, Easing.EASE_OUT))
    .marker("impacto", 10)
    .build();

static final Beam COLUNA = Beam.builder(Point.center(0, 0, 0), Point.center(0, 40, 0))
    .width(1.5f, 9f).color(0xffffffff, 0xffff7a24).noise(1.2f).weightPhase("clarao").build();
static final Light ONDA = Light.ring(Point.center(0, .2, 0), 0, 3).color(0xffff9040).height(3)
    .track(Light.Param.RADIUS, "onda").weightPhase("brasa").build();
static final Light NUCLEO = Light.point(Point.center(0, 2, 0)).color(0xffffe0a0).intensity(3f).radius(14)
    .weightPhase("clarao").build();
static final Atmosphere CEU = Atmosphere.builder().sky(0xff3a1408, 0xffff6a20, .5f)
    .fog(0xff4a2a1a, .35f, 8, 96).exposure(1.3f).weightPhase("brasa").build();

public static void register() {
    Effects.register(EXPLOSAO, new Effects.Definition(120, 30, 0xffff7a24, Effects.Shape.NONE, Effects.Material.NONE,
        null, null, new Effects.Impact(10, 6, .8f, Effects.ImpactStyle.TINTED_FLASH)).withRange(256));
    Effects.timeline(EXPLOSAO, EXPLOSAO_TL);
    Effects.atmosphere(EXPLOSAO, CEU);
    Effects.beams(EXPLOSAO, COLUNA);
    Effects.lights(EXPLOSAO, ONDA, NUCLEO);
    // Nenhum Effects.terrain: nenhum bloco muda.
}
```

- **Servidor:** nada no mundo; só a instância (e os cues, se houver dano ou som).
- **Só no cliente:** tudo o que se vê: um passe de feixes, um de luzes, o de atmosfera e o impact frame, dentro do orçamento por quadro.
- **Opcional:** cada camada; uma cratera pequena (modo A) se o impacto deve deixar marca.
- **Custo:** zero de terreno; o custo é de GPU, limitado pelos perfis de qualidade.
- **Escolha quando:** o pedido é a cena (explosão, onda de choque, golpe de chefe) e nada precisa ficar no mundo.

##### 5. Ataque repetido de dragão ou chefe

Todo sopro é visual; só alguns deixam marca. Dois efeitos com o mesmo visual: `SOPRO` (sem terreno) e `SOPRO_MARCA` (com uma cratera pequena, só escavação). A recarga por fonte decide qual toca.

```java
static final Timeline SOPRO_TL = Timeline.builder(60)
    .phase("fogo", 0, 40, 4, 16)
    .track("alcance", keyframe(0, 0f), keyframe(14, 1f, Easing.EASE_OUT))
    .marker("impacto", 14)
    .build();
static final Beam CHAMA = Beam.builder(Point.facing(0, 6, -10), Point.facing(0, 0, 0))
    .width(1f, 5f).color(0xffffe0a0, 0xffff5a14).noise(1.4f)
    .track(Beam.Param.REVEAL, "alcance").weightPhase("fogo").build();
static final Light BRASA = Light.along(CHAMA).intensity(2.5f).radius(8).flicker(.4f, 8).build();
/** Pequena e sem burn: a brasa do cliente já mostra o chão queimado. */
static final TerrainEdit MARCA = TerrainEdit.carve(TerrainShape.crater(3.5f, 2).rough(.6f, 2))
    .commitAt("impacto").cooling(160).build();

public static void register() {
    Effects.register(SOPRO, new Effects.Definition(60, 16, 0xffff5a14, Effects.Shape.NONE, Effects.Material.NONE,
        null, null));                                                  // sem impact frame: nada a esconder
    Effects.register(SOPRO_MARCA, new Effects.Definition(60, 16, 0xffff5a14, Effects.Shape.NONE, Effects.Material.NONE,
        null, null, new Effects.Impact(14, 4, .5f, Effects.ImpactStyle.TINTED_FLASH)));
    for (ResourceLocation id : List.of(SOPRO, SOPRO_MARCA)) {
        Effects.timeline(id, SOPRO_TL);
        Effects.beams(id, CHAMA);
        Effects.lights(id, BRASA);
    }
    Effects.terrain(SOPRO_MARCA, MARCA);
}

// Servidor, a cada sopro: no máximo uma cratera a cada 8 s por dragão; com a recarga correndo, só o visual.
static void soprar(Mob dragao, Vec3 alvo) {
    ServerLevel level = (ServerLevel) dragao.level();
    Placement onde = Placement.at(alvo, dragao.getYRot(), 0).withSource(EffectSource.entity(dragao));
    if (Effects.start(SOPRO_MARCA, level, onde.withCooldown(160)).isEmpty())
        Effects.start(SOPRO, level, onde);
}
```

- **Servidor:** no máximo uma cratera de 249 posições planejadas a cada 160 ticks por dragão; os outros sopros não tocam no mundo.
- **Só no cliente:** feixe, luz e calor em todo sopro; clarão só quando há troca de blocos.
- **Opcional:** a marca inteira; `burn` só se o pedido for chão transformado.
- **Custo:** limitado pela recarga e pelo tamanho; a instância fica numa posição fixa (`Placement.at`), então o plano roda numa thread de trabalho (instâncias presas a entidades planejam na thread do servidor; veja abaixo).
- **Escolha quando:** um chefe ou mob ataca muitas vezes e só alguns golpes precisam marcar o terreno.

Com fonte mob, valem também o limite de 4 instâncias por mob e a regra `mobGriefing` (`terrainMobGriefing`): com ela desligada no mundo, a edição é recusada e o sopro toca sem cratera.

#### O papel das receitas 18 a 21

Cada uma mostra um **caso de uso**; nenhuma é a configuração obrigatória da sua categoria. As receitas ficam como estão.

| Receita | Demonstra | Não significa |
|---|---|---|
| [18 — raio que abre uma trincheira](ai/receitas/18-raio-trincheira.md) | rasgo direcional (`trench` virada pelo yaw) com borda transformada | que toda trincheira precisa de `burn`: sem ela, o rasgo e a vedação continuam |
| [19 — meteoro](ai/receitas/19-meteoro.md) | dublê visual que vira blocos reais (`standIn` + `fill`) | que toda cratera precisa de preenchimento: o `fill` é a intenção desse efeito |
| [20 — cratera simples](ai/receitas/20-cratera-simples.md) | escavação com casca queimada, sem dublê nem feixe | que é a versão mínima: a mínima é o [exemplo 1](#1-só-escavar), sem `burn` |
| [21 — torre que cai e fica](ai/receitas/21-torre-caindo.md) | estrutura que vira real e permanece | que destroços temporários devem ser estruturas: esses são visuais |

### Formas (`TerrainShape`)

Todas as formas ficam no **referencial da instância** (o da `Placement` da 0.10): `x` à esquerda, `y` para cima, `z` para a frente, centradas na origem (o centro da instância). Sem orientação, a frente é o sul. Um bloco é cavado quando a distância com sinal no **centro** do bloco é ≤ 0.

| Fábrica | Forma | Limites |
|---|---|---|
| `sphere(raio)` | Bola em volta da origem. | raio (0, 64] |
| `crater(raio, fundo)` | Tigela: fundo `fundo` blocos abaixo da origem no centro, subindo até a origem na borda; profundidade a `r` do centro = `fundo × (1 − (r/raio)^perfil)`. Tudo acima do fundo até `clearance` blocos acima da origem também sai (morros e árvores dentro da borda). | raio e fundo (0, 64]; `profile(1..16)`, padrão 2 (1 cone, 2 parábola, 8+ fundo plano); `clearance(0..64)`, padrão = fundo |
| `trench(comprimento, raio)` | Cápsula de `raio` em volta de um segmento ao longo da frente local, centrada: o rasgo de um raio. Girada pelo yaw, segue o olhar; o pitch a enterra. | comprimento (0, 128], raio (0, 64] |
| `cylinder(raio, altura)` | Cilindro vertical (eixo local para cima), centrado. | raio (0, 64], altura (0, 128] |
| `a.union(b)`, `union(a, b, ...)` | Soma de formas. | até 8 primitivas no total |
| `a.minus(b)` | `a` sem `b` (um pilar poupado no meio da cratera). | `b` sem subtrações próprias |
| `offset(direita, cima, frente)` | Move a forma no referencial da instância. | ±64 por eixo |
| `rough(amplitude, célula)` | Borda irregular: a superfície entra e sai até `amplitude` blocos, com duas oitavas de ruído de valor de células de `célula` blocos, da **seed da instância**. Só na forma final (depois de `union`/`minus`). | amplitude [0, 8], célula [0,5, 64] |

O alcance total (`extent()`, raio em volta da origem que contém tudo, borda incluída) vai até 128 blocos.

**Mesma conta nos dois lados.** A distância é Java puro (`TerrainShape.distance`) e o ruído é aritmética inteira de 32 bits (`TerrainNoise`: hash de rede com viés de 32768, valor com interpolação suave, duas oitavas). O passe do cliente tem uma cópia fiel em `calamidade_terrain.glsl`; `node scripts/testar_glsl.cjs` compara 33 casos com valores calculados pelo Java (hash exato, ruído em 2 × 10⁻⁶, primitivas em 2 × 10⁻⁵). Por isso o cliente desenha o calor exatamente sobre a área cavada **sem receber a lista de blocos**.

### Paleta de queimado (`TerrainPalette`)

`TerrainEdit.Builder.burn(paleta, espessura)` cria uma **casca** de 1 a 4 blocos em volta da escavação. Faixas:

| Faixa | Onde |
|---|---|
| `FLOOR` | Blocos da casca com espaço cavado logo acima (o fundo) e as camadas mais fundas sob ele. |
| `WALL` | Os outros blocos da casca que tocam o espaço cavado (paredes e tetos) e as camadas atrás deles. |
| `RIM` | Camadas mais externas no nível da origem ou acima: o anel queimado no chão em volta da cratera. |

Cada faixa é uma lista de blocos (ID do registro) com pesos; a escolha de cada posição vem de um hash da posição e da seed (determinística, diferente por instância). `TerrainPalette.burnt()` é a paleta padrão, só vanilla: fundo de blackstone, terra grossa, basalto, magma e pedregulho de ardósia; paredes de blackstone, pedregulho, tufo, andesito, pedregulho de ardósia e um pouco de magma; borda de terra grossa, pedregulho, andesito, tufo e blackstone. Uma faixa vazia usa a lista de `WALL`.

**O que a casca troca:** só blocos **sólidos** ganham a paleta. Fluidos na casca são **vedados** com a paleta (a água e a lava da borda ficam presas atrás dela, sem escorrer para a cratera e sem atualização em cascata). Plantas, neve, tochas e outros blocos não sólidos que tocam a cratera queimam (viram ar). Folhas viram ar; troncos ficam. Ar continua ar. Sem `burn`, o motor ainda veda os fluidos que tocam a cratera (pedra para água, obsidiana para lava) e queima o que não é sólido.

**Por que fica estável:** todo bloco que toca o espaço cavado por uma face está na casca (o planejador garante, e o `TerrainCheck` confere). Então nenhum bloco de areia ou cascalho fica suspenso por causa da escavação; se a própria paleta, o preenchimento ou a estrutura escreverem um bloco de gravidade sobre o ar, o motor o assenta (pedregulho) no fim do commit, sem física.

### A edição (`TerrainEdit`)

```java
TerrainEdit.carve(forma)
    .commitAt("impacto")                  // obrigatório: marcador da Timeline
    .burn(TerrainPalette.burnt(), 2)      // casca queimada (opcional)
    .fill(TerrainEdit.Fill.solid("minecraft:raw_gold_block", 2.5f).at(0, -3, 0))   // blocos reais no centro (opcional)
    .structure("meumod:torre").structureOffset(0, -2, 0)                         // estrutura .nbt (opcional)
    .standIn(TerrainEdit.StandIn.sphere(2.5f).from(0, 80, -20).fall(5).reveal(40).build())  // dublê (opcional)
    .blocksPerTick(4096)                  // menos que o padrão do servidor (opcional)
    .replacingBlockEntities()             // trocar baús etc., se o servidor também permitir (opcional)
    .cooling(200).glow(0xffff5a14).smoke(.5f).cracks(.8f)                        // calor (padrões)
    .build();
Effects.terrain(ID, edicao1, edicao2);    // até 4 por efeito, depois de register e timeline
```

O bloco acima lista **todas** as peças para referência; um efeito real quase nunca usa todas. As opcionais são independentes entre si: `TerrainEdit.carve(forma).commitAt("impacto").build()` já é uma edição completa. Qual escolher: [Escolher a operação](#escolher-a-operação).

| Peça | Detalhe |
|---|---|
| `Fill.solid(bloco, raio)` / `Fill.shell(bloco, raio)` | Esfera sólida ou casca de 1 bloco, raio até 16, em `at(direita, cima, frente)`. Escrita depois da escavação (sobrescreve o ar). |
| `structure(id)` | `data/<ns>/structure/<caminho>.nbt`: centro horizontal na origem, camada mais baixa no nível da origem (mais `structureOffset`), girada `round(yaw / 90)` passos no sentido horário. Estados giram junto; block entities do template recebem seus dados; ar do template limpa o interior; `structure_void` é ignorado. Até `terrainMaxStructure` (32) por eixo. |
| `commitAt(marcador)` | O commit é um cue do motor nesse marcador: roda **uma vez por instância**, quando o relógio passa pelo tick (um release que pula o marcador não comita; num sustain, só a primeira volta). |
| Calor | `cooling(ticks)` (padrão 200): calor `(1 − t/cooling)^1,6` depois do commit; ou `heatTrack("trilha")` com valores 0..1. `noHeat()` desliga. |

Várias edições num mesmo efeito (até 4) comitam cada uma no seu marcador: um rasgo no tick 20 e a cratera final no 40, por exemplo.

### Commit sob o impact frame

```
início ──► regras + plano numa thread de trabalho ──► plano pronto: volume + TerrainEditEvent ──► marcador: commit em lotes
   (tick 0)           (sem ler o mundo)                     (1–2 ticks depois)                  (sob o clarão)
```

1. **Início da instância (servidor):** regras da config (ligado, dimensão, `mobGriefing` para fontes mob) e o plano numa thread de trabalho. O plano é **puro**: forma, origem, orientação, seed e estrutura viram uma lista ordenada de posições e ações, em lotes por seção de chunk (a seção da origem primeiro, depois pela distância). Nenhum acesso ao mundo fora da thread do servidor; não há cópia de seções porque o plano não precisa do mundo.
2. **Plano pronto:** volume máximo (`terrainMaxVolume`) e **um** `TerrainEditEvent` com a área exata (`BoundingBox` de todas as posições) e o volume. Instâncias presas a uma entidade só sabem a origem no marcador: planejam e disparam o evento ali.
3. **Marcador:** o commit começa no mesmo tick e percorre até `terrainBlocksPerTick` entradas do plano por tick (padrão 16 384; contam as que mudam e as que não mudam). O orçamento é do servidor inteiro e **compartilhado** pelas edições, desfazeres e cascas externas em andamento, atendidos em ordem de chegada; uma edição pode pedir menos com `blocksPerTick` (veja [Custo de uma destruição](#custo-de-uma-destruição)). Se o plano ainda não ficou pronto quando o marcador chega, o servidor espera por ele nesse tick. As decisões que dependem do mundo (sólido, fluido, protegido, block entity) acontecem aqui, na thread do servidor.
4. **Escrita direta:** `LevelChunkSection.setBlockState(x, y, z, estado, false)`, mais o essencial do `LevelChunk.setBlockState` (heightmaps, fontes de luz do céu, estado da seção no motor de luz, `checkBlock` só quando a luz muda, pontos de interesse, chunk marcado para salvar). Dentro da área escrita, **sem** drops, `onRemove`/`onPlace`, atualização de vizinhos e de forma, nem física (desde a 0.11.1, a casca externa recebe essas atualizações no fim; veja [Integridade do mundo](#integridade-do-mundo)). Uma edição de raio 12 (7 200 blocos) cabe num tick; a de raio 24 (73 000) em cinco.
5. **Fim de cada lote:** cada seção alterada vai **uma vez** aos jogadores que veem o chunk (`ClientboundSectionBlocksUpdatePacket`, só as posições alteradas), seguida, desde a 0.11.1, dos dados de cada block entity nova; o cliente recalcula a luz local e remonta só as seções tocadas.
6. **Fim do commit:** blocos de gravidade escritos sobre o ar são assentados; desde a 0.11.1, a casca externa recebe atualização de forma, de vizinho e ticks de fluido (em lotes, no mesmo orçamento); o snapshot de desfazer fica guardado e `/calamidade terrain list` mostra o relatório (blocos, ticks, tempo na thread do servidor, pacotes).

**Para esconder a troca:** ponha o `Effects.Impact` da definição no tick do marcador, com 4 a 8 ticks (o pacote leva ~1 tick e o cliente remonta as seções nos quadros seguintes). Nos primeiros 1,5 s depois do commit, o passe `terrain` ainda pinta o fundo quente da cratera nos pixels em que o raio atravessa a forma cavada e só acha céu (as seções sendo remontadas), então nem sem clarão aparece um buraco para o céu. Com "ocultar clarões" ligado, o clarão do impacto some e a troca fica visível: acessibilidade vem antes do truque.

### Visual da destruição (cliente)

Um passe do motor por quadro, `terrain`, logo depois do passe de luzes, para todas as instâncias desenhadas:

| Elemento | Como |
|---|---|
| **Brasa e fissuras** | Cada pixel vira posição no mundo (profundidade), recua 0,3 bloco para dentro da face e mede a distância à forma: faces da casca (distância até a espessura) e o que ficou dentro (o preenchimento) brilham na cor da brasa, com manchas e fissuras finas de ruído; o brilho segue o calor (amarelo-alaranjado no auge, vermelho escuro esfriando) e escurece a superfície enquanto está quente. |
| **Faixa incandescente** | Em cada primitiva `trench`, uma faixa clara no fundo, ao longo do eixo: o rastro do raio. |
| **Fumaça leve** | Corda do raio de visão numa esfera sobre a cratera, cortada pela cena, com ruído subindo devagar, proporcional ao calor e a `smoke`. |
| **Tremor de calor** | Desvio leve da imagem sobre a área quente (efeito de movimento). |
| **Luz** | Cada zona quente soma um disco da Light API (laranja que esfria, alcance ≈ o da forma); cada dublê, uma luz de fogo. Contam no teto de luzes e no passe `lights`. |
| **Dublê esférico** | Esfera em chamas (crosta escura, magma correndo, frente incandescente, borda clara), aura e rastro de fogo ao longo da queda (`caSegmentGlow`); depois do commit, fica sobre os blocos reais e esmaece em `reveal` ticks. |
| **Dublê de estrutura** | A malha da estrutura (montada uma vez por template a partir dos blocos que o servidor envia, faces entre vizinhos sólidos cortadas, sombra por direção, brilho máximo) desenhada em movimento depois dos blocos translúcidos; no pouso, ganha precedência de profundidade sobre a estrutura real idêntica e esmaece. Aura e rastro no passe `terrain`. |
| **Poeira** | No pouso de um dublê ou estrutura, uma rajada de fumaça, nuvens e partículas do bloco do chão (seguem a opção de partículas do jogo). |

**Orçamento:** o passe é pago como os de feixes e luzes, uma vez por quadro, do orçamento HERO quando um efeito HERO desenhado precisa dele, senão do comum, **antes** do passe de luzes (o dublê é o próprio objeto; a luz é um extra). Até 2/4/8 zonas quentes e 4/8/8 dublês por quadro (LOW/BALANCED/HIGH); malhas de estrutura 1/2/4. O raio da definição precisa cobrir a queda e a cratera (o teste de frustum usa 2,5 × raio).

**Acessibilidade:** brasa, fissuras, escurecimento, fumaça, aura e rastro seguem a intensidade dos efeitos de tela (0 desliga; o dublê esférico continua desenhado, porque é o objeto). "Ocultar clarões" para o pulso da brasa e a cintilação do rastro. "Efeitos de movimento" desligado tira o tremor de calor.

**F7:** "Terreno: N zonas quentes · N dublês · passe HERO/comum/não" e "Malhas de dublê: N · vértices · última montagem X ms"; o CSV ganha `terrainZones`, `standIns`, `terrainPass`, `meshes` e `meshVertices`.

### Segurança

Config do servidor, seção `terrain` de `serverconfig/calamidade_awakening-server.toml` (por mundo; editável pela lista de mods no singleplayer). Padrões conservadores:

| Opção | Padrão | Efeito |
|---|---|---|
| `terrainEnabled` | `true` | Desligada, nenhuma edição roda (os efeitos tocam sem cratera). |
| `terrainMaxVolume` | 150 000 | Posições planejadas por edição (escavação, casca ou vedação, preenchimento, estrutura), inclusive as que já são ar. Acima: recusada inteira. |
| `terrainBlocksPerTick` | 16 384 | Entradas do plano percorridas por tick no servidor inteiro, compartilhadas em ordem de chegada pelos commits, desfazeres e cascas externas em andamento ([detalhes](#orçamento-por-tick-na-prática)). |
| `terrainDimensions` | overworld, nether, end | Dimensões permitidas (`"*"` para todas). |
| `terrainBlockEntities` | `false` | Só com isto **e** `replacingBlockEntities()` na edição um bloco com block entity é trocado (os dados vão para o snapshot). |
| `terrainMobGriefing` | `true` | Edições cuja fonte é um mob seguem a regra `mobGriefing`. |
| `terrainUndoMinutes` / `terrainUndoEdits` | 10 / 16 | Quanto tempo e quantos snapshots ficam para desfazer (0 não guarda). |
| `terrainMaxStructure` | 32 | Maior estrutura por eixo. |
| `terrainExplosionEvent` (0.11.1) | `true` | Toda edição passa também pelos eventos de explosão do NeoForge (veja [Compatibilidade](#compatibilidade-0111)): mods de proteção que protegem contra explosões protegem contra crateras. |
| `terrainSpawnProtection` (0.11.1) | `true` | A área de `spawn-protection` do servidor dedicado fica intacta. |

**Nunca tocados:** bedrock, blocos indestrutíveis (dureza < 0), blocos com block entity (baús, fornalhas, blocos de outros mods; salvo as duas opções acima) e a tag de blocos `calamidade_awakening:terrain_protected` (padrão: `#minecraft:wither_immune`, portais, molduras do End, reinforced deepslate, spawners, trial spawners e vaults). Datapacks podem estender a tag. Entidades dentro da área **não** são apagadas: dano e empurrão continuam nos cues.

**`TerrainEditEvent`** (`NeoForge.EVENT_BUS`, thread do servidor, cancelável), uma vez por edição, com nível, efeito, índice, edição, origem, área, volume, fonte e entidade por trás da fonte. Mods de proteção (claims, regiões, spawn) cancelam para recusar:

```java
@SubscribeEvent
public static void protect(TerrainEditEvent event) {
    if (Claims.anyIn(event.level(), event.area())) event.setCanceled(true);
}
```

Desde a 0.11.1, depois do `TerrainEditEvent` vêm a borda do mundo, a proteção de spawn, o modo de jogo do jogador e os eventos de explosão do NeoForge ([Compatibilidade](#compatibilidade-0111)).

Recusas (config, dimensão, `mobGriefing`, evento, volume, estrutura e, desde a 0.11.1, evento de explosão, permissão e área toda protegida) não escrevem nada; o cliente recebe a recusa e não desenha o calor (o dublê, se houver, ainda cai e esmaece). `/calamidade status` mostra as edições em escrita, os snapshots e as recusas por motivo.

### Desfazer

Cada commit guarda um **snapshot compacto**: por seção, os índices alterados e os IDs de estado de antes e depois (cerca de 10 bytes por bloco; a cratera de raio 24 ocupa ~700 KB), mais os dados das block entities trocadas.

- `/calamidade terrain list` (permissão 2): snapshots do mais novo ao mais velho (número, efeito, posição, dimensão, blocos, idade, quem), edições em escrita e o relatório da última.
- `/calamidade terrain undo` ou `undo último` (ou `ultimo`): desfaz o mais novo; `undo <id>`: um específico.

O desfazer usa o mesmo escritor em lotes (sem física, reenvio por seção) e só devolve o estado antigo onde o bloco ainda é o que a edição escreveu: o que um jogador construiu depois fica. O snapshot sai da lista ao ser desfeito ou ao vencer o prazo.

### Rede

Canal novo `terrain_v1` (`TerrainSync`), nunca por tick:

| Estado | Quando | Leva |
|---|---|---|
| `COMMITTED` | No marcador e a quem chega depois | tick do commit, origem, yaw e pitch (o cliente calcula o resto da forma registrada e da seed) |
| `REFUSED` | Na recusa e a quem chega depois | nada |
| `STRUCTURE` | No início (dublê de estrutura) e a quem chega depois | estados girados (IDs) e posições relativas ao canto, uma vez por jogador e instância |

Antes do `COMMITTED` chegar, o cliente prevê o commit no marcador (instâncias fixas). Um motor 0.10 no cliente não registra o canal e só não desenha o calor; versões misturadas não são suportadas.

### Passo 0 — a decisão

A RimuLib 1.3.0 traz uma `CarveApi` (`cyou.rimuru.rimulib.mc1211.api.CarveApi`) para cortar terreno em massa. Antes de
escrever código, ela foi conferida com `javap -p` e `javap -c` (bytecode de `CarveApi`, `CarveApi$Cut` e da classe
interna `terrain.Carving`). O que ela faz de fato:

| Pergunta | O que o bytecode mostra |
|---|---|
| **Forma do corte** | Só cortes de **coluna**: `column`, `flatten`, `slit`, `wedge`, `line` e `lens` recebem uma pegada 2D e um `Floor.at(x, z) → y` (altura do chão por coluna; `UNTOUCHED = Integer.MIN_VALUE` deixa a coluna intacta). Tudo acima do chão da coluna sai; `Surface.at(x, y, z, estado)` troca só a camada de cima. Não há teto, cavidade fechada, cápsula inclinada nem casca 3D. |
| **`prepare()` e `ready()`** | `Cut.prepare()` só põe o corte na lista `PREPARING` (exige `atOnce(true)`). A cada tick, `Carving.prepare(long)` roda **na thread do servidor**, com prazo em nanossegundos: calcula os chãos do chunk, copia as seções não vazias (`copy` = `new LevelChunkSection(SectionCopy.states(getStates()), getBiomes())` + contadores por um accessor de mixin), tira uma impressão de cada seção e manda o corte rodar **sobre as cópias** num pool próprio (`BUILD`, 2 a 8 threads, `CompletableFuture.supplyAsync`). `ChunkEdits.watch/stamp` marca o chunk para detectar edição posterior à cópia. `ready()` devolve `allBuilt`. |
| **Aplicação** | Por **chunk inteiro**: `swap(level, chunk, seções[])` troca o vetor de `LevelChunkSection` do chunk pelas cópias cortadas, conferindo a impressão. |
| **Luz e reenvio** | `relight(level, chunk)`: refaz os heightmaps e as fontes de luz do céu da coluna (por um invoker de mixin em `ChunkSkyLightSources`), `ThreadedLevelLightEngine.propagateLightSources(chunkPos)`, envia um `ClientboundLevelChunkWithLightPacket` do chunk inteiro e, depois de `lightChunk(chunk, true)`, um `ClientboundLightUpdatePacket` do chunk inteiro. |
| **Orçamento** | Estático e **compartilhado por todos os cortes do servidor**: `TICK_BUDGET_NS = 30 000 000` (30 ms de thread do servidor por tick, somados entre todos os cortes ativos) e `CHUNKS_PER_TICK = 12`; `perTick(n)` conta chunks, não blocos. |
| **Blocos com BlockEntity** | `removeBlockEntities(chunk)` tira as block entities dentro do corte. `keepBlocks(Predicate)` registra um predicado **global** (lista estática `CORES`) que vale para todo corte de qualquer mod que peça `keepBlocks()`. |
| **Desfazer e evento** | Não existem. |

#### Decisão: escrita direta nas `LevelChunkSection`, com planejador próprio; a `CarveApi` não é usada

1. **Formas 3D.** A 0.11 precisa de esfera (que pode ser uma cavidade sob o chão), tigela com perfil configurável,
   cápsula inclinada pelo `Placement`, cilindro com topo e combinação de formas, mais uma **casca 3D com faixas** (fundo,
   parede, borda externa). O modelo de chão por coluna da `CarveApi` não expressa nada disso além da tigela aberta.
2. **Orçamento em blocos, configurável por servidor e por edição.** O da `CarveApi` é em tempo (30 ms compartilhados) e
   em chunks inteiros; um corte grande de outro mod consumiria o orçamento das nossas edições e vice-versa.
3. **Segurança.** As regras da 0.11 (nunca bedrock, dureza < 0, blocos com BlockEntity salvo opção explícita, tag
   `calamidade_awakening:terrain_protected`, `mobGriefing`, dimensões permitidas, evento cancelável, desfazer) exigem
   decidir bloco a bloco. A `CarveApi` remove block entities e só aceita um predicado global, que mudaria o comportamento
   dos cortes de outros mods.
4. **Desfazer.** Precisamos do estado anterior de cada posição alterada; com a troca de seções inteiras da `CarveApi` o
   snapshot teria de ser a seção inteira (até 4096 estados) mesmo quando poucos blocos mudam.

O que foi aproveitado é a **técnica** que a `CarveApi` confirma: escrever direto nas seções, sem `Level.setBlock`, e
resolver luz e reenvio por lote. A implementação é nossa:

- **Plano puro em paralelo, sem ler o mundo.** O plano (posições ordenadas, faixa da casca, bloco de destino e lotes por
  seção) depende só da forma, da orientação, da seed e da origem: é Java puro e roda numa thread de trabalho durante a
  cena, antes do marcador. Nenhuma leitura de mundo acontece fora da thread do servidor; não há cópia de seção porque o
  preparo paralelo não precisa do mundo.
- **Commit na thread do servidor, no marcador da Timeline.** As decisões que dependem do mundo (sólido, fluido,
  protegido, BlockEntity) e as escritas acontecem no tick do marcador e nos seguintes, com orçamento de blocos por tick.
  Cada escrita é `LevelChunkSection.setBlockState(x, y, z, estado, false)` (sem trava), mais o que
  `LevelChunk.setBlockState` faz de essencial (conferido com `javap -c`): `Heightmap.update` dos quatro heightmaps,
  `ChunkSkyLightSources.update`, `LevelLightEngine.updateSectionStatus` quando a seção muda de vazia para não vazia e
  `checkBlock` só quando `LightEngine.hasDifferentLightProperties` diz que a luz muda, `ServerLevel.onBlockStateChange`
  (POI) e `setUnsaved`. Ficam de fora, de propósito: `onRemove`/`onPlace`, drops, atualização de vizinhos e de forma,
  física.
- **Reenvio por seção.** No fim de cada lote, cada seção alterada vai uma vez aos jogadores que acompanham o chunk
  (`ChunkMap.getPlayers(pos, false)`), num `ClientboundSectionBlocksUpdatePacket` com as posições alteradas. O cliente
  recalcula a luz local como faz com qualquer bloco recebido; a luz dos jogadores na borda da distância de visão segue o
  caminho normal do jogo (`ChunkHolder.broadcastChanges` envia as seções de luz que o motor de luz marcou).

### Custo medido

Teste automatizado em jogo (Etapa 7 da 0.11.0; detalhes e método em [VALIDACAO.md](VALIDACAO.md#medição-etapa-7)), mundo plano, Mesa llvmpipe, mesmo volume nos três casos (esfera de raio 12, ~7 200 blocos):

| Técnica | Thread do servidor | Pior tick | Ticks > 50 ms |
|---|---|---|---|
| **Terrain API** (commit no marcador) | 10,7 a 13,6 ms, 1 tick | 12,1 a 15,2 ms | 0 |
| `/fill` de ar equivalente (19 × 20 × 19) | 16,0 a 44,7 ms | 21,1 a 51,6 ms | 0 a 1 |
| TNT empilhada (125 blocos, 5 701 destruídos) | ~1,1 s em 140 ticks | 107,8 ms | 3 |
| **Terrain API**, esfera r24 + casca (71 494 blocos) | 63,5 ms em 5 lotes | 24,6 ms | 0 |

O commit é mais barato que o `/fill` porque escreve na seção sem trava, sem `updateFromNeighbourShapes`, sem `blockUpdated` em cada posição e sem pacote por bloco (um por seção); e muito mais barato que a TNT, que gasta em explosões, entidades, drops e física durante segundos. No cliente, o custo é o da remontagem das seções tocadas, como qualquer troca de blocos; a cratera grande pesa alguns quadros enquanto 56 seções são remontadas (meça na sua GPU: TESTE-REAL.md, caso 72). Por instância, o plano roda fora da thread do servidor (a esfera r24 com casca leva ~12 ms numa thread de trabalho) e o snapshot de desfazer guarda ~10 bytes por bloco escrito.

### Custo de uma destruição

Trocar blocos reais não é só "escrever estados". Uma edição envolve: o plano da geometria (numa thread de trabalho, com 1 ou 2 threads para o servidor inteiro); as verificações de proteção (uma vez, na thread do servidor, quando o plano fica pronto); a escrita dos estados; recálculo de luz quando a luz muda (blocos que emitem luz, como o magma da paleta padrão, ou que mudam a opacidade); mapas de altura e pontos de interesse; a casca externa; um pacote por seção alterada para cada jogador que vê o chunk; a remontagem dessas seções em cada cliente; o salvamento do chunk; o snapshot de desfazer (~10 bytes por bloco escrito); e, ao mesmo tempo, o trabalho das outras edições e desfazeres em andamento.

#### As grandezas

| Grandeza | O que é | Onde ver |
|---|---|---|
| **Volume planejado** | Todas as posições do plano: escavação, casca ou vedação, preenchimento, estrutura, **inclusive as que já são ar**. É o que `terrainMaxVolume` limita e o que o `TerrainEditEvent` informa. | `/calamidade terrain list`: `N planned` |
| **Blocos efetivamente modificados** | Posições cujo estado mudou. Ar cavado, sólido vedado (fica como está) e blocos protegidos não contam. | `N written` |
| **Blocos por tick** | Entradas do plano **percorridas** por tick, mudem ou não; depois das escritas, a casca externa gasta do mesmo orçamento. | `terrainBlocksPerTick`, `blocksPerTick` |
| **Seções afetadas** | Seções de 16³ com alguma mudança: cada uma vai num pacote por lote e é remontada pelos clientes que a veem. | `N section packets`; F7 no cliente |
| **Custo total** | Tempo somado na thread do servidor, mais as verificações de proteção antes do marcador. | `N ticks, X ms … (+ Y ms of protection checks …)` |
| **Pior tick** | O maior tick do servidor durante a edição: o que o jogador sente como travada. | MSPT do servidor durante a edição (um perfilador; no repositório, o `Medidor` do `testeJogo`) |

**Escavação nem sempre é mais barata que preenchimento.** O custo depende da geometria, de quantas posições mudam de fato, dos materiais (luz, gravidade, fluidos), de quantas seções e chunks a área atravessa e do mundo em volta. Uma cratera na encosta de um morro escreve muito mais que a mesma forma num vale; um preenchimento pequeno escreve dezenas de blocos e um grande, milhares (tabela em [Cinco exemplos comparáveis](#cinco-exemplos-comparáveis)). Meça no mundo e na máquina de destino.

#### Orçamento por tick na prática

Comportamento do código da 0.12.0 (`TerrainWorks.tick`):

- `terrainBlocksPerTick` (padrão 16 384, faixa 64..1 000 000, config do servidor) é **um orçamento por tick para o servidor inteiro**, todas as dimensões, compartilhado por commits, desfazeres e cascas externas em andamento.
- **Não é dividido em partes iguais.** As tarefas são atendidas em ordem de chegada: a mais antiga recebe o orçamento inteiro (ou o seu `blocksPerTick`, se menor), a seguinte recebe o que sobrou, e assim por diante; quando o orçamento acaba, as outras esperam o próximo tick. A cota é descontada mesmo que a tarefa use menos (no último lote, por exemplo).
- `blocksPerTick(n)` numa edição **só limita aquela edição** e nunca passa do orçamento do servidor. Ele **distribui** o trabalho no tempo; não reduz o total de blocos alterados. Um valor menor baixa o pico por tick, mas alonga o commit, e a troca passa a aparecer em etapas (as seções mais perto da origem primeiro): o impact frame só esconde os primeiros ticks. Não é solução universal para travadas.
- A casca externa começa no tick seguinte à última escrita e custa 1 unidade por vizinho examinado e 4 por atualização aplicada, do mesmo orçamento.
- `terrainMaxVolume` vale **por edição**. Não há teto de volume somado entre edições simultâneas: a soma é contida pelo orçamento por tick (que alonga a fila), pelos limites de instâncias (64 no servidor; 16 por jogador, 4 por mob, 2 por bloco) e pelo máximo de 4 edições por efeito.
- **Fora do orçamento por tick:** as verificações de proteção rodam inteiras num tick, proporcionais ao volume planejado (19 a 22 ms para 73 508 posições na medição da 0.11.1, mais o custo dos listeners de explosão instalados). Se o plano ainda não estiver pronto no marcador, o servidor espera por ele nesse tick, e então verificação e primeiro lote somam no mesmo tick. **Instâncias presas a uma entidade** (`Effects.follow`, `Placement.on`) planejam no marcador, na thread do servidor (a esfera de raio 24 com casca leva ~12 ms para planejar). Para edições grandes: posição fixa (`Placement.at`) e tempo entre o início e o marcador (uma fase de carga ou de queda).

Aumentar `terrainBlocksPerTick` ou `terrainMaxVolume` **não** é a primeira medida contra lentidão: primeiro reduza o que o efeito pede.

#### Dragões, chefes e ataques repetidos

O motivo mais comum de travada com terreno não é uma cratera isolada: é a soma. Antes de escrever um ataque destrutivo repetido, estime:

- **frequência** dos ataques e **quantos** deixam marca real;
- **tamanho** das formas e o **volume somado** por minuto;
- **chunks e seções** atingidos (impactos espalhados tocam mais seções que impactos agrupados) e a **distância** entre impactos;
- **simultaneidade**: vários dragões, várias edições por efeito, desfazeres;
- custo no **cliente**: remontagem das seções, zonas quentes e dublês do passe `terrain` (2/4/8 zonas e 4/8/8 dublês por quadro), feixes e luzes.

Padrões que funcionam:

- **Dragão cuspindo fogo:** feixe e luz em todo sopro, impact frame curto, fumaça e calor do cliente; uma região pequena ou média de escavação real; casca carbonizada só se o pedido for chão transformado. Não é preciso preencher a área com magma, basalto ou pedra; se o pedido for rocha vulcânica que fica, aí uma paleta própria em `burn` faz sentido.
- **Dragão abrindo uma trincheira:** `TerrainShape.trench(comprimento, raio)` virada pelo yaw da instância (`Placement.at(pos, yaw, pitch)`), dentro dos limites (comprimento até 128, raio até 64, alcance total até 128). Sem preenchimento nem estrutura quando o objetivo é o rasgo.
- **Chefe destruindo uma montanha:** duas estratégias legítimas, nenhuma imposta. *Destruição física*: modifica de verdade os blocos; meça o volume planejado contra `terrainMaxVolume`, divida em até 4 edições por efeito com marcadores diferentes, posição fixa e tempo para planejar, e espere vários ticks de escrita e muitas seções remontadas. *Destruição cinematográfica*: céu, atmosfera, feixes, luz, impact frame e câmera vendem a devastação, e só as partes necessárias do terreno mudam (o cume que cai, o rasgo onde o golpe acerta).
- **Vários dragões ao mesmo tempo:** as edições disputam o mesmo orçamento (em ordem de chegada), alteram muitos chunks e multiplicam o trabalho dos clientes. Espace as marcas com recarga por fonte (`Placement.withCooldown`, `Effects.cooldownReady`), mantenha as crateras pequenas e agrupe os impactos.
- **Destruição visual contínua:** dezenas de rajadas na tela e só algumas trocando blocos ([exemplo 5](#5-ataque-repetido-de-dragão-ou-chefe)). Nunca troque blocos a cada quadro ou a cada pulso visual.

#### Configuração, custo legítimo ou problema do motor?

Diante de uma travada, classifique antes de concluir:

1. **Configuração do efeito:** forma grande demais, peças desnecessárias (`burn` grosso, `fill` grande, estrutura usada como enfeite), muitos impactos simultâneos, instância presa a entidade com edição grande, marcador logo depois do início. Corrige-se no efeito.
2. **Custo legítimo da operação:** o volume pedido é grande de verdade e exige trabalho mesmo com a API usada corretamente. Decide-se entre medir, espalhar no tempo (com as consequências acima) e trocar parte por visual.
3. **Problema potencial do motor:** custo inesperado para o volume escrito, comportamento incorreto ou regressão **demonstrável** (mesmo efeito, mesmo mundo, mesma máquina, números piores entre versões). Registre com o relatório de `/calamidade terrain list` e o MSPT, sem afirmar a causa antes de isolá-la.

Não classifique toda queda de desempenho como bug do motor, nem descarte um problema interno só porque a API tem otimizações. Exemplo de por que medir importa: na validação das fases 0 e 1 da 0.14, o `testeJogo` falhou no limite de 50 ms da verificação "cratera grande com a casca externa" (esfera de raio 24 com `burn` de 2, sem preenchimento), com pior tick de 88,2 ms e depois 51,0 ms, usando o mesmo JAR do release 0.12.0, que tinha passado em outra máquina. A causa **não foi isolada** e o caso continua não aprovado ([VALIDACAO.md](VALIDACAO.md)).

### Limites e cuidados

- **Chunks não carregados são pulados:** o commit nunca carrega chunks. Se ninguém estiver perto quando o marcador chega, as seções daquele chunk ficam como estão (o relatório conta "sections unloaded"). Para edições longe de jogadores, mantenha os chunks carregados (`/forceload`).
- **Sem física dentro da cratera, de propósito:** o volume escrito não recebe atualizações; só a casca externa (0.11.1), uma vez, sem cascata. Água vizinha da vedação recebe tick e fica parada atrás dela; a areia de fora cai só se o bloco embaixo dela virou ar. Blocos protegidos dentro da área podem ficar flutuando.
- **Mobs:** a navegação recalcula quando trava; não é avisada bloco a bloco.
- **Instâncias presas a entidades** planejam no marcador (na thread do servidor), não durante a cena.
- **Mods de renderização e de mundo:** Sodium, Embeddium, C2ME, Distant Horizons e ScalableLux testados na 0.11.1; Moonrise não abre com a RimuLib 1.3.0; shader packs (Iris/Oculus) podem não desenhar o passe `terrain` (como os outros passes de pós). Veja [Compatibilidade](#compatibilidade-0111) e TESTE-REAL.md, partes 6 e 7.
- **Não copie o mundo de outros mods.** A técnica (troca em massa sob o impact frame, dublê que vira bloco, calor que esfria) foi observada em mods de terceiros; a implementação, os shaders, as formas, a paleta e a torre do exemplo são deste projeto, só com blocos vanilla.

### Compatibilidade (0.11.1)

A Terrain API escreve direto nas `LevelChunkSection` (11 a 14 ms contra 16 a 45 ms do `/fill` e 1,1 s da TNT, na mesma cratera). O preço é pular o caminho que o Minecraft e outros mods usam para saber que um bloco mudou (`Level.setBlock`, `BlockEvent`, atualizações de vizinho). A 0.11.1 conferiu, no código e no bytecode (`javap -c`), cada sistema que depende desse caminho, corrigiu o que faltava e deixou um teste automatizado em jogo (`./gradlew testeJogo`, servidor dedicado sem tela, mod de teste em `src/testeJogo`) que compara a cratera com a mesma troca de blocos feita por `setBlock`. Resultado de cada rodada em [VALIDACAO.md](VALIDACAO.md).

#### Proteção territorial

**O problema.** O `TerrainEditEvent` é próprio do Calamidade: um mod de claims não o conhece e não o cancela. Mods de proteção conhecem outro caminho: os eventos de explosão do NeoForge, que toda TNT, creeper e bola de fogo do ghast dispara.

**O que a edição faz agora**, uma vez por edição, na thread do servidor, quando o plano fica pronto (logo depois do `TerrainEditEvent`; instâncias presas a uma entidade, no marcador):

1. **Modo de jogo do jogador.** Com fonte jogador (online), `Player.mayBuild()` falso (aventura, espectador) recusa a edição inteira (motivo `PERMISSION` no `/calamidade status`). Conferido também no início da instância.
2. **Borda do mundo** (`WorldBorder.isWithinBounds`), para qualquer fonte: posições fora dela saem do plano.
3. **Proteção de spawn** (`terrainSpawnProtection`). Com fonte jogador, a conta do próprio servidor (`MinecraftServer.isUnderSpawnProtection`: só no servidor dedicado, no overworld, com algum operador cadastrado, e um operador como fonte fica isento). Para as outras fontes (mob, bloco, script), a mesma área sem isenção. Conferido com `javap -c` em `DedicatedServer.isUnderSpawnProtection`: quadrado de lado `2 × spawn-protection + 1` em volta do spawn do mundo. No singleplayer e na LAN o jogo não tem proteção de spawn, e a edição também não.
4. **Eventos de explosão** (`terrainExplosionEvent`, padrão ligado). Uma `Explosion` sintética (construtor `Explosion(Level, Entity, x, y, z, raio, fogo, BlockInteraction, List<BlockPos>)`, que põe a lista em `toBlow`, conferido com `javap -c`): centro na origem da edição, raio até o canto mais distante da área planejada, `BlockInteraction.DESTROY`, sem fogo, fonte = a entidade por trás do efeito (o jogador, o mob; nula para bloco e script). Ela carrega as posições que a edição mudaria **naquele momento** (o que não é ar, mais todo preenchimento e estrutura). Primeiro `ExplosionEvent.Start`: cancelado, a edição é recusada (motivo `EXPLOSION`). Depois `ExplosionEvent.Detonate`: toda posição que os listeners tirarem de `getAffectedBlocks()` fica fora do commit. A explosão **nunca roda** (`explode` e `finalizeExplosion` não são chamados): sem dano, partículas, som, drops ou fogo.
5. **No commit**, um bit por entrada do plano diz o que pode ser escrito. Uma posição que era ar na hora da autorização (e por isso não foi oferecida aos listeners) é pulada se alguém construir ali antes do marcador: nada muda sem passar pelos listeners. Se todas as posições forem tiradas, a edição é recusada (motivo `PROTECTED`).

O relatório de `/calamidade terrain list` conta as posições guardadas: `N guarded (A border/spawn, B explosion listeners)`.

**Mods de proteção.** Mods que tratam o `ExplosionEvent` do NeoForge passam a valer para as crateras sem saber do Calamidade. **FTB Chunks** e **Open Parties and Claims** protegem claims contra explosões tirando posições da lista de blocos afetados, que no NeoForge é a do `ExplosionEvent.Detonate`; com eles, a cratera deve parar na borda do claim, desde que a proteção contra explosões esteja ligada (no FTB Chunks, a opção do time que permite explosões; no OPAC, a proteção de explosões dos claims). **GriefDefender** e outros valem do mesmo jeito **se** a versão para NeoForge 1.21.1 tratar o `ExplosionEvent` (e não só mixins dentro da explosão vanilla, que a explosão sintética nunca executa). Nenhum desses mods foi instalado aqui: o comportamento foi provado com um listener que faz o mesmo que eles, e precisa ser confirmado com as versões reais (TESTE-REAL.md, caso 75). O `TerrainEditEvent` continua, para quem quiser recusar a edição inteira com a área e a fonte exatas.

**Efeitos colaterais a conhecer.** Todo listener de explosão vê a edição como uma explosão: mods que **regeneram** explosões (devolvem os blocos depois de um tempo) vão regenerar a cratera; mods que criam **destroços** (blocos caindo para cada posição) podem criar milhares de entidades numa cratera grande. Nesses servidores, desligue `terrainExplosionEvent` (fica só o `TerrainEditEvent`, a borda e o spawn) ou configure o outro mod para ignorar explosões sem fonte ou de raio grande. O calor desenhado pelo cliente segue a forma inteira: numa área protegida, os blocos intactos podem brilhar por alguns segundos (é só visual; mudar isso exigiria mudar o protocolo).

**Teste em jogo:** um listener de teste que só conhece o `ExplosionEvent` protege `x ≥ cx`; a cratera abre do lado de fora (183 posições) e nenhuma posição muda do lado protegido, com o bloco de `x = cx − 1` cavado e o de `x = cx` intacto. Também: `Start` cancelado (recusa, nada muda), `terrainExplosionEvent = false` (listener não chamado, cratera inteira), borda do mundo no meio da cratera e proteção de spawn de 16 num servidor dedicado com um operador (nada muda do lado protegido).

#### Iluminação

**O que já era feito (conferido com `javap -c` e no teste).** Cada escrita repete o ramo de luz de `LevelChunk.setBlockState`: quando a seção passa de vazia para não vazia (ou o contrário, no fim do lote), `LevelLightEngine.updateSectionStatus`; quando `LightEngine.hasDifferentLightProperties` diz que a luz muda, `ChunkSkyLightSources.update` da coluna e `LevelLightEngine.checkBlock` da posição. O `ThreadedLevelLightEngine` do servidor enfileira cada `checkBlock` e o processa no fim de cada tick (`ChunkMap.tick` chama `tryScheduleUpdate`); a propagação atravessa seções e chunks vizinhos sozinha, como num `/fill`. Não precisa de uma fila própria por lote: a fila do jogo já é por bloco. Quem recebe a luz:

- **Jogadores perto:** recebem o pacote da seção e o cliente refaz a luz localmente (`ClientPacketListener` aplica cada bloco por `setBlock`, que chama o motor de luz do cliente), exatamente como com o `/fill`.
- **Jogadores na borda da distância de visão:** recebem a luz calculada pelo servidor pelo caminho normal (`ChunkHolder.broadcastChanges` manda as seções de luz que o motor marcou só a eles; conferido com `javap -c`).
- **Disco:** a luz é salva com o chunk, que fica marcado como modificado.

**O que foi corrigido.** Com o **ScalableLux** (motor de luz derivado do Starlight, versão para NeoForge 1.21.1), o primeiro commit quebrava com `NullPointerException`: esse mod substitui as fontes de luz do céu e deixa `LevelChunk.getSkyLightSources()` nulo, e o escritor chamava `update` em toda escrita. O vanilla só chama no ramo "a luz muda", que o mod redireciona. O escritor agora segue o mesmo ramo e confere o nulo; o `checkBlock` continua indo ao motor do mod. E um commit que falha no meio agora guarda o snapshot parcial (dá para desfazer o que foi escrito) em vez de perdê-lo junto com a exceção.

**Teste em jogo.**

| Caso | Resultado |
|---|---|
| Servidor: a mesma cratera (casca e esfera de glowstone, 417 blocos) pela Terrain API e copiada bloco a bloco com `setBlock` (o caminho do `/fill`) em outra região | luz do céu e dos blocos igual em 37 × 31 × 37 posições (0 diferenças); brilho (`getMaxLocalRawBrightness`) igual ao meio-dia e à meia-noite; glowstone dá luz 15 |
| Desfazer | luz igual à de antes do commit (0 diferenças) |
| **ScalableLux** 0.3.0-alpha.0.8 | os 27 casos do servidor passam, luz igual à do `/fill` (depois da correção acima) |
| Cliente (Xvfb, Mesa llvmpipe): luz recalculada pelo cliente na cratera da Terrain API e na do `setBlock` | 0 diferenças entre as duas e 0 diferenças em relação ao servidor |
| Cliente: capturas das duas crateras do mesmo ângulo, de dia e de noite, comparadas em blocos de 40 px (a rotação aleatória da textura da grama impede comparar pixel a pixel) | diferença média 0,23 (dia) e 0,10 (noite) de 255, máxima 2,2 e 3,2: sem manchas escuras nem claras ([imagem](gameplay/luz-0111.jpg)) |

**Mods que substituem o motor de luz.**

- **ScalableLux** (NeoForge 1.21.1): testado aqui, compatível depois da correção.
- **Moonrise** (port do sistema de chunks e do Starlight do Paper, 0.1.0-beta.15 para NeoForge 1.21.1): **não abre junto com a RimuLib 1.3.0.** O jogo para na carga com `InjectionError` no mixin `rimulib.mc1211.world.mixins.json:ServerLevelMixin` (`rimulib$discard` redireciona a mesma chamada que o `moonrise ... ServerLevelMixin.redirectClose`). É um conflito entre a RimuLib e o Moonrise, antes de o Calamidade rodar; não dá para corrigir deste lado. Avise o autor da RimuLib.
- **Starlight** (só Fabric e Forge antigos) e outros: valem as mesmas premissas do ScalableLux (o mod precisa redirecionar `checkBlock` e `updateSectionStatus`, que o escritor chama como o vanilla). Teste com o roteiro do TESTE-REAL.md, caso 76.

#### Integridade do mundo

| Sistema | Antes da 0.11.1 | Teste em jogo |
|---|---|---|
| **Mapas de altura** (`WORLD_SURFACE`, `OCEAN_FLOOR`, `MOTION_BLOCKING`, `MOTION_BLOCKING_NO_LEAVES`) | já certo: `Heightmap.update` em cada escrita, como `LevelChunk.setBlockState` | iguais aos da cópia por `setBlock` e a uma varredura das colunas, depois do commit e do desfazer |
| **Pontos de interesse** (`PoiManager`) | já certo: `ServerLevel.onBlockStateChange` em cada escrita (tira o POI do estado antigo e põe o do novo, na fila de tarefas do servidor) | composteira, mesa de ferraria e magnetita somem com a cratera e voltam no desfazer; composteiras do preenchimento entram e saem; os POI sobrevivem ao reinício |
| **Chunk modificado** | já certo: `setUnsaved(true)` no fim de cada lote | depois de salvar tudo, o jogo salva de novo o chunk da cratera (`ChunkDataEvent.Save`); a cratera (224 posições) e os POI estão lá depois de fechar e abrir o servidor dedicado |
| **Contadores da seção** (não vazios, tick aleatório, fluidos) | já certo: `LevelChunkSection.setBlockState` atualiza os três a cada troca (conferido com `javap -c`) | iguais aos de `recalcBlockCounts()` em todas as seções da cratera, depois do commit e do desfazer |
| **Casca externa** | **faltava**: os blocos logo fora da área escrita não recebiam atualização de forma nem de vizinho | corrigido (abaixo): a cerca da borda solta a conexão com a que sumiu, a água vizinha da vedação ganha tick de fluido e a de mais longe não, nenhuma água entra na cratera; no desfazer, as cercas reconectam |
| **Dados de block entity no cliente** | **faltava**: o pacote de seção não leva dados de block entity; uma placa devolvida pelo desfazer (ou uma estrutura com placa, estandarte, cabeça) aparecia vazia no cliente | corrigido: no fim do lote, cada block entity nova manda o seu `getUpdatePacket()`, como `ChunkHolder.broadcastBlockEntityIfNeeded`; a placa devolvida mostra o texto no cliente |
| **Desfazer** | mesmo escritor | mesmo tratamento: mapas de altura, POI, contadores, luz, casca externa e dados de block entity |

**Casca externa.** Depois da última escrita de um commit (e do assentamento dos blocos de gravidade) ou de um desfazer, a edição percorre, em lotes dentro do mesmo orçamento de blocos por tick, as posições escritas e junta os vizinhos de fora (não escritos e em chunk FULL). Cada um recebe, uma vez:

- `updateShape` na direção de cada vizinho escrito; se a forma muda, `Block.updateOrDestroy` com `UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE | UPDATE_SUPPRESS_DROPS` (vai ao cliente, sem nova rodada de formas, sem drops);
- um `neighborChanged` vindo de um vizinho escrito (redstone, trilhos, fluidos);
- tick de fluido, se tiver fluido. As posições escritas da borda que têm fluido (a água que o desfazer devolve) também ganham o tick.

Dentro da área escrita nada é atualizado: tudo ali foi escrito pela edição, e a casca já veda os fluidos e queima o que não é sólido. Por isso não há cascata. O que um bloco de fora faz com a atualização é o comportamento normal dele: um observador virado para a cratera pulsa, a areia sobre um bloco que virou ar cai, o portal do Nether cuja moldura foi cavada se desfaz (o bloco de portal é protegido pela tag, mas a moldura não). O relatório mostra `N border updates (S shapes, F fluid ticks)`.

**Custo** (servidor dedicado, mesma esfera de raio 24 com casca de 2 da medição da 0.11.0, 36 754 blocos escritos no mundo plano, duas rodadas): commit e casca em 9 ticks, 90,6 a 102,4 ms na thread do servidor ao todo, com 3 621 blocos na casca externa; pior tick 25,5 a 25,9 ms. Desfazer em 7 ticks, 52 a 61 ms, pior tick 18,3 a 32,1 ms. As verificações de proteção rodam uma vez, quando o plano fica pronto (antes do marcador): 19 a 22 ms para 73 508 posições planejadas, num só tick (mais o custo dos listeners de explosão instalados). Nenhum tick passou de 50 ms.

#### Geração de mundo e mods de renderização

**Só chunks FULL (conferido).** O escritor, a casca externa e as verificações de proteção pegam o chunk por `ServerChunkCache.getChunkNow`, que devolve `null` fora da thread do servidor e só devolve um `LevelChunk` (status `FULL`) já carregado (conferido com `javap -c`); desde a 0.11.1, o motor também exige `LevelChunk.getFullStatus()` pelo menos `FULL` (descarta um chunk cujo nível de ticket caiu, a caminho de descarregar). Nada é carregado nem gerado: seções de chunks que não estão em `FULL` (em geração, só com luz, descarregados) são puladas e contadas no relatório (`sections unloaded`). **Teste em jogo:** com um único chunk forçado, o chunk a 2 de distância é `FULL` e o a 3 está carregado sem ser `FULL`; uma cratera no limite escreve só no primeiro, pula 2 seções do segundo, não o promove a `FULL` e, carregado depois, ele está intacto. Uma cratera cortada assim fica com uma parede reta no limite, sem casca do lado que não foi escrito.

**C2ME** (Concurrent Chunk Management Engine, port para NeoForge 0.4.0-alpha.0.124, gera, carrega e salva chunks em paralelo): a Terrain API só escreve, na thread do servidor, em chunks que já chegaram a `FULL`, e marca o chunk como modificado; a geração paralela não vê chunks a meio caminho escritos por ela. **Teste em jogo:** os 51 casos do servidor dedicado passam com o C2ME instalado, inclusive a cratera e os pontos de interesse depois de reiniciar.

**Distant Horizons** (3.3.3 para NeoForge 1.21.1): carrega junto e os 10 casos do cliente passam. As versões distantes (LOD) são refeitas a partir dos dados salvos: o mixin do DH no servidor fica no fim de `ChunkMap.save` (conferido no bytecode do DH 3.3.3). Como a edição marca o chunk como modificado, o LOD se atualiza quando o jogo salva o chunk: em segundos num servidor ocioso (o jogo salva até 20 chunks modificados por tick com tempo sobrando), senão no salvamento automático (a cada 5 minutos). Isso vale no singleplayer e em servidores com DH. **Risco:** num servidor **sem** DH, o DH do cliente só monta o LOD com o que o cliente recebe; a cratera aparece na distância normal de renderização, mas a versão distante pode mostrar o terreno antigo até o cliente recarregar aquele chunk. O dono precisa conferir (TESTE-REAL.md, caso 79).

**Sodium e Embeddium** (Sodium 0.8.13 e Embeddium 1.0.15 para NeoForge 1.21.1): as seções chegam pelo pacote do jogo e esses mods as remontam como qualquer troca de blocos. **Teste em jogo** (Xvfb, Mesa llvmpipe): com cada um, os 10 casos do cliente passam: luz igual à do `setBlock` e à do servidor, imagens de dia e de noite sem manchas, modo aventura, placa com texto depois do desfazer ([imagem: Sodium de dia, Embeddium de noite](gameplay/sodium-embeddium-0111.jpg)). O desempenho numa GPU física fica para o TESTE-REAL (caso 72). Shader packs (Iris/Oculus) não foram testados: podem não desenhar o passe `terrain`, como os outros passes de pós.

### Receitas

Casos de uso, não configurações obrigatórias ([o papel de cada uma](#o-papel-das-receitas-18-a-21)): [18 — raio que abre uma trincheira](ai/receitas/18-raio-trincheira.md), [19 — meteoro que vira bloco real](ai/receitas/19-meteoro.md), [20 — cratera simples](ai/receitas/20-cratera-simples.md), [21 — torre que cai e fica](ai/receitas/21-torre-caindo.md). Testes: `TerrainCheck` no `checkBudget` (volumes, determinismo pela seed, vedação da casca, orientação da trincheira, ordem estável dos lotes, paleta, preenchimento, estrutura girada, registro) e os casos 63 a 74 de TESTE-REAL.md.

<a id="cap21"></a>

## 21. Advanced Terrain (0.16.6, experimental)

Engine **0.16.6 Experimental**, VFX Sample **1.16.3**, on top of `9005d25` (0.16.5). Minecraft 1.21.1, NeoForge
21.1.267, Java 21, RimuLib 1.3.0. This chapter is the implementation report: what limited the 0.11 Terrain API at
Shooting Star scale, what changed, the public API, the measured results and the limitations. The 0.11 chapter
([TERRENO-0.11.md](TERRENO-0.11.md), Portuguese) still describes the base pipeline, which is unchanged where not stated
here.

**Network:** one new channel, `terrain_progress_v1` (job clock corrections of progressive edits). Run the same engine
version on the server and every client. **Public API:** additive only (`checkApiCompat` green).

### 1. Audit: what limited terrain at scale

| Area | Finding (0.16.5) | 0.16.6 |
| --- | --- | --- |
| Planning (`TerrainPlanner`, worker thread) | Dense: every cell of the shape's bounding box is evaluated (SDF of every primitive, rough-edge noise, shell distance), even for a thin rotated trench whose box is 95% empty. Boxes above `MAX_CELLS` were refused outright, so wide shapes near the 128-block extent limit could not be planned at all. | Section-classified fast path (section 2) |
| Plan memory | Per-section packed arrays (5 bytes per entry), good. | Kept; waves are slices of the same arrays |
| Protection checks (`TerrainGuard`) | One pass over every entry on the server thread before the commit (border, spawn, events). Linear and bounded; 3–10 ms for 78 000–101 000 entries in the measurements below. | Kept (not weakened); world border rechecked per write for progressive jobs |
| Commit (`TerrainJob`/`TerrainWriter`) | Direct section writes, budgeted per tick and globally (`terrainBlocksPerTick`), all-or-nothing order (nearest section first). Cost is proportional to entries, not to the box. | Kept; progressive release of waves on top (section 3) |
| Lighting | One `checkBlock` per changed block, queued to the vanilla light engine (the engine processes it off-thread). | Kept (the AGENTS rule requires `LevelChunk.setBlockState` semantics); now **measured** (light checks per commit) |
| Packets | One section update packet per touched section on flush. | Kept; packets and entries **measured** per commit |
| Chunk loading | Unloaded sections are skipped, nothing keeps written chunks loaded while a commit spreads over ticks. | Bounded chunk tickets (section 3.4) |
| Concurrency | Two overlapping edits could write the same blocks in interleaved ticks; the later snapshot recorded the earlier edit's blocks as "before". | Overlap queue + revalidation (section 3.5) |
| Visuals | Heat and stand-ins computed analytically; the whole shape heated at once on the commit tick. | Per-pixel front, glow band, delayed cooling (section 4) |
| Planning vs mutation cost | Not separated in the report. | `/calamidade terrain stats`: plan (worker), guard, commit, worst tick, MSPT, light, packets, tickets, memory |

The engine never used repeated vanilla explosions; 0.16.6 keeps the planner + budgeted direct writer.

### 2. Section-classified planner (fast path)

`TerrainPlanner.plan` now runs `TerrainFastPlanner`:

1. The bounding box is split into 16³ sections. Each section is classified **EMPTY**, **FULL** or **PARTIAL** from
   conservative per-primitive local AABBs (crater bounds use the maximum slope of its profile for the distance
   normalization; rough edges and the shell thickness are added to every bound), and convex corner tests for FULL.
2. EMPTY sections are skipped without evaluating a single cell. FULL sections emit their entries directly (no SDF).
   Only PARTIAL sections are scanned cell by cell, with exactly the dense planner's formulas.
3. The output is the same `TerrainPlan` in the same order (same comparator), so protections, the commit, undo and the
   client are unaffected. Composition (`union`, `minus`, offsets), roughness, palettes, shells, fills and structures go
   through the same code; a shape the classifier cannot bound conservatively is simply PARTIAL (never forced through a
   fast path).
4. `MAX_CELLS` now limits **scanned** cells instead of the box, so a large sparse shape that the dense planner refused
   is planned; dense shapes of the same scanned volume are still refused.

The old planner is kept as `TerrainPlanner.planReference` and the two are checked **entry for entry** on 232 random and
build-limit cases (`testTerrain`).

Column-based planning was investigated and **not** implemented: exact equivalence with the reference holds only for
shapes without roughness or shell (the rough edge and the shell are 3D), and the section classifier already removes the
empty columns of the cases that matter (trenches, flat craters).

#### Measured (planner, same JVM, `./gradlew testTerrain`, this container)

| Shape | Entries | Fast (0.16.6) | Reference (0.16.5 dense) |
| --- | ---: | --- | --- |
| crater r6 | 1 162 | 0.4 ms, 7 220 cells (8 partial of 8 sections) | 0.3 ms, 7 220 cells |
| sphere r24, shell 2 | 73 508 | 5.6 ms, 166 375 cells (64 partial) | 7.2 ms, 166 375 cells |
| crater r48 d20, rough | 262 122 | 56.5 ms, 780 864 cells (16 full, 256 empty, 240 partial of 512) | 91.5 ms, 1 520 875 cells |
| trench 120×5, yaw 37° | 14 628 | 8.9 ms, 204 800 cells (950 of 1 000 sections empty) | 75.7 ms, 2 571 353 cells |
| crater r64 d32 | 654 522 | 103.7 ms, 1 746 784 cells (80 full, 400 empty, 520 partial) | 203.6 ms, 3 154 914 cells |

Reading: the gain is proportional to the empty and full volume of the box (8.5× for the rotated trench, ~2× for large
craters). Small, compact shapes have no empty sections: the fast path costs the same within noise (0.4 vs 0.3 ms for
r6; timings below 1 ms vary run to run). Planning runs on a worker thread in every case; these numbers do not touch the
server tick.

### 3. Progressive jobs

#### 3.1 API

```java
TerrainEdit.carve(TerrainShape.crater(34, 14).rough(2, 5)).commitAt("impact")
    .burn(TerrainPalette.molten(), 2)                  // opt-in: only because this impact is meant to melt the walls
    .progressive(TerrainProgression.radial()          // or inward(), forward(), backward(), descent(), ascent(), axis(r, u, f)
        .over(70, Timeline.Easing.EASE_OUT)            // job-clock ticks (or .track("front") from the effect timeline)
        .delay(0)
        .interrupt(TerrainProgression.Interrupt.FINISH) // or HALT when the instance ends first
        .front(4, 0xffffb060, 1.6f)                     // visual band: width, color, strength
        .build())
    .build();
```

- **Order** (`TerrainProgression.Order`): `RADIAL` (from the origin outward), `INWARD`, `FORWARD`/`BACKWARD` (along the
  instance forward axis: a travelling trench front), `DESCENT`/`ASCENT` (vertical), `AXIS` (any axis in the instance
  frame). The key of every entry is its block-center distance or axis projection; it is normalized over an **analytic**
  range computed from the shape bounds, so client and server compute the same front without the plan.
- **Progress**: eased fraction of `over(ticks)` after `delay`, or the value of an effect **timeline track** read at
  `marker tick + job clock`. A track lets the same curve drive the terrain front and beams, lights, primitives and
  distortions.
- **Interrupt**: `FINISH` (default) writes the rest at full budget when the instance ends; `HALT` stops where it is.

#### 3.2 Scheduling (worker thread)

`TerrainSchedule.schedule` runs on the planner worker right after the plan: entries are grouped into whole-block
**waves** (one per block of the key range, at most 512) and every section is split into one slice per wave it touches;
slices are ordered by wave, then nearest section first. The protection bit set stays in plan order, so `TerrainGuard`
is unchanged. Deterministic: the order depends only on the request (shape, origin, orientation, seed).

#### 3.3 Commit (server thread)

- A **job clock** advances one tick per server tick **only when the previous step wrote everything released**
  (backpressure: when the per-tick or global budget is exhausted, the front slows down instead of piling up work). The
  released waves are `floor(progress × waves)`.
- The global budget (`terrainBlocksPerTick`) is shared; a front that writes little in a tick only consumes what it
  wrote, so several fronts and classic commits share a tick fairly.
- The world border is rechecked **at the write** for progressive jobs (a job can run for minutes).
- Pause, resume and cancel (`TerrainJobs`, section 5). Cancel before the commit drops the plan (refused as
  `CANCELLED`, nothing written); cancel during the commit halts: the written part keeps its shell update and is
  recorded for undo, nothing unwritten is recorded. In-game: cancelled at 108 of 3 500 entries, the box differed in
  exactly 108 blocks, and undo restored all of them (0 differences).

#### 3.4 Chunk tickets

A progressive job, or a classic commit larger than one tick's budget, gets region tickets (radius 0) on the chunks it
will write **that are already loaded and FULL** when it starts: it never loads or generates a chunk. Bounded globally by
`terrainChunkTickets` (default 256, server config); beyond it a job simply has fewer tickets and unloaded sections are
skipped as before. Released when the job finishes, halts, is cancelled or fails; the ticket type also has a lifespan
(longest progression + delay + 2 minutes) as a leak guard; all are dropped when the server stops.

#### 3.5 Overlapping edits

An edit whose plan box overlaps a commit that is still writing (or an earlier queued edit) is **queued** instead of
writing interleaved blocks. When it may start, its protection checks are run again if they are older than 100 ticks
(**revalidation**), so its snapshot and its allowed set describe the world it actually writes. Diagnostics count
overlap waits and revalidations.

### 4. Client: synchronization and appearance

- **Network**: `terrain_v1` `COMMITTED` already carries the commit tick; the client derives the front from it and the
  registered progression, assuming one job-clock tick per game tick. `terrain_progress_v1` corrects that **only on state
  changes**: paused, resumed, fell behind or caught up by 10+ ticks (at most once per second), done, halted or cancelled.
  Never per tick. Late arrivals get the current state.
- **Terrain pass** (`terrain.fsh`, still one pass): per pixel, the same key as the server; ahead of the front the
  ground still stands and only the leading band glows (`front(width, color, strength)`); behind it the pixel cools from
  the moment the front passed it (delayed cooling) instead of the whole crater cooling from the commit tick. The
  sky-hole fill of a fresh classic crater is disabled for progressive edits (the hole opens gradually).
- **Lights**: a disc as wide as the front radius (radial orders) or a point light riding the front (axis orders), in
  the front color, inside the existing light budget.
- **`Point.terrainFront(edit, up)`**: a point that follows the authoritative front (job clock and its corrections) for
  beams, lights, primitives and anything else that takes a `Point`. Radial orders: the front radius straight ahead;
  axis orders: along the axis through the origin.
- **Materials** (`TerrainPalette.molten()`, `vitrified()`): new vanilla-block shell presets for melted and glassed
  walls. Permanent changes are real blocks (palettes, fills); temporary effects (heat, cracks, front glow, smoke,
  lights) are visual and depend only on the clock, never on client quality for gameplay.

The general Decal API and the Particle Engine are **not** started (next items on the roadmap).

#### 4.1 Natural destruction: three independent layers

Feedback on the first 0.16.6 laboratory: energy strikes on a frozen lake turned the ice into obsidian, basalt,
calcite and glass. That came from the demos calling `.burn(...)` on ordinary attacks, not from a missing engine
capability. The rule, for the samples and for addons:

| Layer | API | Writes blocks? | Use for |
| --- | --- | --- | --- |
| **Excavation** | `TerrainEdit.carve(shape)` (+ `fill`, `structure` when an object must stay) | yes, removes (air) | every destructive hit: lasers, trenches, shockwaves, drills |
| **Temporary aftermath** | heat (`cooling`, `heatTrack`), `glow`, `cracks`, `smoke`, the progressive front band, lights, stand-ins | **no**, client only, fades | "looks scorched / molten right after" |
| **Permanent transformation** | `.burn(TerrainPalette.burnt() \| molten() \| vitrified() \| builder()...)` | yes, replaces the shell | meteors, transmutation, attacks whose *intent* is to leave the ground changed |

- **Natural by default:** without `burn`, the blocks around the cut (ice, snow, sand, grass, stone) stay what they
  were; the engine only seals fluids and clears plants that touch the cut, as since 0.11.
- The palettes are unchanged and fully available; they are simply **opt-in**. There is no automatic biome-dependent
  replacement, and none is planned in this phase.
- **Decals:** the Decal & Surface FX API does not exist yet (next roadmap item, not started in this phase). Until it
  lands, temporary scorch marks, cracks, heat and discoloration are the terrain pass (heat, cracks, front band) plus
  lights and primitives (for example a `Primitive.disc`/`ring` on the ground with `Emission`). When decals arrive they
  are the intended home for temporary surface marks, still without writing blocks.
- In the VFX Sample 1.16.3 Terrain Laboratory, `crater`, `trench`, `shockwave`, `excavate`, `colossal`, `stress` and the
  hero's lance trench only carve. `meteor` (scorched rim, `burnt`) and the hero impact crater (`molten`) keep `burn` as
  explicit, documented transformations.

### 5. `TerrainJobs` (server API)

```java
Optional<TerrainJobs.Progress> p = TerrainJobs.progress(handle, 0); // state, planned, visited, written, released, waves, clock, lag
TerrainJobs.pause(handle, 0); TerrainJobs.resume(handle, 0); TerrainJobs.cancel(handle, 0);
```

States: `WAITING`, `PLANNING`, `READY`, `QUEUED`, `WRITING`, `PAUSED`, `FINISHING`, `DONE`, `HALTED`, `REFUSED`,
`UNKNOWN` (reserved: an unknown edit gives an empty `Optional`). The final state of the last 64 finished or refused edits stays readable after the instance ended.
`Progress.fraction()` is the authoritative fraction of the plan visited (use it for gameplay or server-side visuals).

### 6. Diagnostics

`/calamidade terrain stats` prints queue depth (planning, writing, fronts, waiting for an overlap), chunks kept loaded,
overlap waits, revalidations and cancels, then the last commit: planned/carved/written/visited entries; plan time on the
worker, scanned cells and the section classification, waves and slices; server-thread guard time, commit time, ticks
and worst tick, server MSPT; light checks queued, section packets and entries (and an estimate in KiB), border updates,
chunks kept loaded, an estimate of prepared + undo memory; skipped (protected, guarded, unloaded); job clock vs game
ticks. Inactive cost: nothing runs without jobs (the tick loop iterates empty lists).

### 7. Measurements in game (dedicated server, `./gradlew testeJogo`, this container)

Flat world, default config (`terrainBlocksPerTick` 16 384), no players, 4 shared vCPUs; absolute numbers depend on the
machine, compare within a run.

| Edit | Planned / written | Plan (worker) | Guard | Commit (server thread) | Worst tick | Packets |
| --- | --- | --- | --- | --- | --- | --- |
| crater r32 d12 shell 2, **progressive** radial over 100 ticks, run 1 / run 2 | 78 140 / 27 390 | 19.1 ms, 180 000 cells (144 of 216 sections empty) | 3.0 / 4.6 ms | 30.6 / 39.3 ms over 105 ticks | **6.8 / 18.2 ms** (job 1.97 / 10.51 ms) | 613 sections, ~114 KiB |
| same crater, **classic**, run 1 / run 2 | 78 140 / 27 390 | 19.5 ms, 175 200 cells | 3.8 / 3.1 ms | 20.9 / 24.7 ms over 9 ticks | **10.5 / 13.2 ms** (job 4.16 / 6.60 ms) | 49 sections, ~107 KiB |
| sphere r24 shell 2 (0.11 reference case), classic | 73 508 / 36 754 | — | 19.6 ms (one tick) | 75.1 ms over 9 ticks | 21.9 ms | — |
| hero crater r34 d14 shell 2, progressive (lab) | 101 195 / 36 103 | 51.8 ms, 462 400 cells | 10.2 ms | 43.6 ms over 56 ticks | job 2.48 ms | — |
| trench 96×3 forward (lab) | 5 155 / 3 393 | 8.6 ms (2 124 of 2 156 sections empty) | 0.6 ms | 9.2 ms over 62 ticks | job 1.11 ms | — |

Reading:

- **No worst-tick improvement is claimed.** A progressive front spreads the same writes over its duration (about
  0.3 ms of commit per tick on average instead of ~2.5 ms), but the worst tick is dominated by single spikes: in run 1
  the front's worst tick was 1.97 ms against 4.16 ms classic; in run 2 the front had one 10.5 ms tick against 6.6 ms
  classic (cause not isolated: JIT, GC or the shared machine). Two runs are not enough to rank them; average MSPT was
  3.9–4.3 ms in all four.
- The certain price is **more total server time and more packets**: 30.6–39.3 vs 20.9–24.7 ms of commit time and 613
  vs 49 section packets, because each section is entered once per wave it touches (688 slices). Use progression for
  presentation, not as a performance switch; a classic commit stays the cheapest total.
- The guard pass is still one server-thread pass over all entries (3–10 ms at ~100 000 entries); it was not moved off
  thread because protection events must run on the server thread.
- The 0.11 large-crater case (sphere r24) worst tick is 21.9 ms in this run (history: 24.6 to 88.2 ms depending on the
  machine, see VALIDACAO.md); not a claim of improvement.

### 8. Terrain Laboratory (VFX Sample 1.16.3)

`/vfxsample terrain crater|trench|shockwave|meteor|excavate|hero|colossal|stress <n>`, then
`pause|resume|cancel|progress|stop|undo|stats` (undo and stats forward to the operator commands).

| Demo | What it shows | Measured planned blocks |
| --- | --- | ---: |
| `crater` | radial r14 crater, natural walls (carve only), gold front band, ring-by-ring temporary cooling | 11 481 |
| `trench` | a beam drags a 96-block trench; beam end, light and ring ride `Point.terrainFront` | 5 155 |
| `shockwave` | wide shallow crater driven by a timeline track that also drives a light ring, ground ring and screen shockwave | 20 925 |
| `meteor` | stand-in meteor, radial crater in 20 ticks, magma core as real blocks | 21 541 |
| `excavate` | descent-order shaft 40 deep, drill beam and light ride the bottom | 4 057 |
| `hero` | charge, lance sweeping a trench toward the target, impact crater r34 expanding with shockwave, impact frame, atmosphere | 2 644 + 101 195 |
| `colossal` | explicit large workload, r64 crater over 10 s; **refused on the default config** (needs `terrainMaxVolume` ≥ 600 000) | 551 828 |
| `stress <n>` | n r10 progressive craters 26 blocks apart | 3 488 each |

Default sizes fit the default `terrainMaxVolume` (150 000). No crater size limit was added; the existing per-edit
volume config decides.

### 9. Validation

| Command | Result (this container) |
| --- | --- |
| `./gradlew build` (includes `checkApiCompat`, `checkApiDocs`, `checkShaders`, `checkModVersion`, `checkBudget` with `AdvancedTerrainCheck`) | green |
| `./gradlew testTerrain` | fast = reference on 232 cases; large sparse shape planned where the reference refuses; schedule determinism and wave order; progression math and validation; measurements above |
| `./gradlew testeJogo -PtesteMods=<folder with vfx-sample-1.16.3.jar>` | **106/106 in two runs**: the 0.11–0.16.5 terrain, event, sky and boss scenarios, plus 0.16.6: partial mid-front state, radial order, progressive = classic final carve (797 blocks), pause stops the job clock and writes, tickets held (4) and all released, resume finishes, cancel halts with changed = written and exact undo, halt on instance end, overlap queue + revalidation, protected block kept by a front, cost comparison, and every Terrain Lab demo commits and finishes (colossal refused for volume) |
| `./gradlew -p examples/vfx-sample build` | green |

Not repeated: the Beam, Sky, Material and Impact suites (unchanged code paths); the client terrain pass was compiled by
`checkShaders` but not captured on a GPU in this phase.

### 10. Limitations

- **Physical GPU and artistic approval** of the front visuals (band, delayed cooling, front lights) are pending the
  maintainer's manual test; there was no client capture in this phase.
- **Visual front vs written blocks**: the client front is the scheduled front corrected by state changes; between
  corrections (up to 10 ticks of lag, at most one correction per second) the glow can lead or trail the real blocks by a
  block or two. Block changes themselves always come from the server.
- **Radial orders and `Point.terrainFront`**: a radial front is a sphere; the point sits at the front radius straight
  ahead (instance forward). Use axis orders when a single point must be on the cut.
- **Delayed cooling assumes a linear front** for the per-pixel age (exact for `over(n)` with `LINEAR`, approximate for
  eased curves and tracks).
- **Progressive commits cost more total server time and section packets** than classic ones (section 7).
- **The guard pass** (protection events) is still one server-thread pass before the commit.
- **Chunk tickets** cover only chunks that were loaded when the job started; a front that reaches unloaded chunks skips
  them (as 0.16.5 did).
- **Overlapping edits are serialized**, not merged; a queued edit waits for the whole earlier commit.
- **Lighting** stays the vanilla per-block `checkBlock` (repository rule); light cost is measured, not reduced.
- **Column-based planning** not implemented (section 2).
- **Deferred from 0.16.5 (Beam)**: image-textured beams and selective bloom on beams remain refinements for later.

<a id="cap22"></a>

## 22. Decal & Surface FX (0.16.7, experimental)

Engine **0.16.7**, VFX Sample **1.16.4**, on top of `0b1cfcf` (0.16.6). **No network channel added or changed**: a
decal is part of an effect definition (`Effects.decals`), registered on both sides like timelines and lights, and
every client derives it from the instance it already receives. Public API: additive only (`checkApiCompat` green).

Decals are **temporary visuals projected onto the world's surfaces**: scorch marks, glowing fissures, runes and
ritual circles, frost, slash marks, contamination, shock rings, heated crater edges and addon textures. They never
change a block and never create a light.

### 1. Three independent layers

| Layer | API | What it does | Lifetime |
|---|---|---|---|
| Physical destruction | `TerrainEdit.carve` | Removes blocks (undoable) | Permanent until undo |
| Explicit transformation | `TerrainPalette` (`burn`, `molten`, `vitrified`...) | Replaces blocks, opt-in only | Permanent until undo |
| Surface FX | `Decal` (this chapter) | Draws on the surfaces, changes nothing | Temporary, bounded |

Ordinary attacks keep the natural materials: compose `carve` (optionally with `.noHeat()` or short terrain heat) with
decals for the scorch, cracks and cooling. Nothing ever replaces ice, snow, sand or grass automatically. Use a
`TerrainPalette` only when the transformation is the point of the effect (a meteor core, a molten hero crater).

### 2. Quick start

```java
Effects.register(id, definition);
Effects.timeline(id, Timeline.builder(100).marker("impact", 10).build());
Effects.decals(id,
    Decal.ground(Point.center(), 5)                       // round, 5 blocks radius, on the ground
        .pattern(Decal.Pattern.SCORCH).blend(Decal.Blend.MULTIPLY).color(0xff2a1a12).alpha(.9f)
        .glow(0xffff6a1c, 3).cooling(200, 0xff5a0a02)     // ember glow cooling to deep red over 10 s
        .startAt("impact").fade(3, 200)
        .persist(900)                                      // stays 45 s after the instance (aftermath)
        .build());
```

Up to `Decal.MAX_PER_EFFECT` (8) decals per effect. `Effects.decals` validates every decal against the effect's
timeline (markers, tracks, phases) and throws at registration on a bad name.

### 3. Placement and projection

Factories (all in the instance frame: x = left, y = up, z = forward, the caster's facing):

| Factory | Footprint | Orientation |
|---|---|---|
| `Decal.ground(point, radius)` | round | pitch 90 (normal up) |
| `Decal.wall(point, width, height)` | rectangle | pitch 0 facing back toward the caster: image upright on a wall ahead |
| `Decal.ceiling(point, radius)` | round | pitch -90 (normal down) |
| `Decal.at(point, width, length)` | rectangle | ground by default; `orientation(yaw, pitch)` |
| `Decal.span(from, to, width)` | rectangle along the segment | ground by default; the length follows `to - from` on the surface plane |

The anchors are ordinary `Point`s, so a decal follows **moving anchors** (caster, target, rig sockets,
`Point.terrainFront`, timeline offsets via `track(Param.X/Y/Z, ...)`) while its instance lives; once detached it
freezes where it was.

Projection is **deferred**: the existing terrain surface pass reconstructs each pixel's world position from depth and
its normal from neighbouring depths, and every decal tests the pixel against its oriented box:

* `size(halfWidth, halfLength)`, `depth(blocks)` (half-depth along the normal, default 2, up to 24: deep boxes cover
  crater walls and uneven terrain).
* `normalFilter(minCos)` (default .35): surfaces whose normal is further than that from the decal normal are skipped,
  so a ground decal does not smear down walls and a wall decal stays off the floor. `normalFilter(0)` accepts every
  surface facing the decal (uneven terrain, crater walls).
* `softness(0..1)` edge fade, `round(boolean)`, `orientation(yaw, pitch)`, `roll(deg)`, `spin(deg/s)`.
* The depth fades over its last 40 % and the normal filter over 0.15 of cosine, so edges never cut hard.

**No projection through geometry**: only the visible surface (the depth buffer) is decorated, so foreground blocks
occlude the decal naturally. **No z-fighting**: there is no decal geometry. **No stretching**: the normal filter
rejects surfaces at grazing angles to the projection axis.

#### Receivers: surface-locked (default) or projected

A decal is a **mark on the surfaces it was placed on**, not a projector into whatever later enters its box.

| Builder | Receives | Use |
|---|---|---|
| default (`receivers(Decal.Receivers.SURFACE_LOCKED)`) | the block surfaces that existed when the decal activated | scorch, cracks, runes, frost, scars, residue |
| `.acquireExposed()` (surface-locked only) | also original blocks whose faces a destruction front exposes while the instance lives | a scorch over a crater that is still opening |
| `receivers(Decal.Receivers.PROJECTED)` | every visible surface in the box, entities included (dynamic) | a light-like projection, a holographic sigil |
| `receivers(PROJECTED).receiveEntities(false)` | every block in the box, current ones included; never entities | a projection that should skip mobs |

Surface-locked semantics:

* Mobs, players, item frames and other entities crossing the decal **occlude it without receiving it**.
* A block placed after the decal activated is not decorated (it hides the mark under it); breaking it again reveals the
  mark.
* Breaking or replacing an original receiving block **invalidates** it for good (a replacement block is not
  decorated); a property change of the same block (grass turning snowy, a slab becoming waterlogged) is not a
  replacement. The hole's walls and floor are not decorated, unless the decal acquires.
* Uneven terrain, walls and ceilings keep working: any original receiving surface inside the box can show the decal.

How (no second world render, no continuous scan): when a decal that needs one activates, the client captures a
**receiver mask** over the world-aligned cells of its box plus one cell, once (cells probed per frame are budgeted:
262 144; a larger capture waits for the next frame, and the decal is not drawn until it has its mask). A cell
receives when it holds a block with an outline that collides (or a snow layer) and at least one face toward a
non-opaque cell; non-opaque cells are recorded as open. In the surface pass, a pixel shows the decal only when the cell
behind its surface receives and the cell it faces was open, so an entity or a later block (both in cells that were
open air) never passes, and the faces of a hole (facing cells that were solid) never pass. Block changes reach the
masks through `LevelRenderer.blockChanged` (server updates and local predictions, a read-only mixin), so a mask only
changes where blocks change. Masks are packed in one shared RGBA32F texture (64 cells per texel, two masks for a
surface-locked decal), uploaded only for rows that changed; a live decal that grows or moves past its mask regrows it
(the old mask's history wins where they overlap). Projected decals that paint entities need no mask at all.

### 4. Look: patterns, textures, color and composition

* `pattern(Pattern)`: `SOLID`, `SCORCH`, `CRACKS`, `RUNES`, `FROST`, `SLASH`, `RING`, `CONTAMINATION` (procedural,
  shared noise with the materials) or `TEXTURE`. `patternScale(scale, detail)` sets repetitions and sharpness. Octaves
  drop on lower profiles (silhouettes stay).
* `texture("ns:textures/....png")`: addon image (premultiplied in the shared cookie atlas, 512 px per frame at most;
  white images take the decal's colors). `uvScale`, `uvScroll(u, v)` (animated UVs), `frames(count, fps)` (vertical
  sprite sheet), `pixelated()`. A texture still loading draws nothing (no placeholder).
* `color(argb)`, `alpha`, `colorRamp(...)` with a `COLOR` track.
* `blend(ALPHA | MULTIPLY | ADDITIVE)`: alpha over the surface, darken (scorch, soot) or add light (energy marks).
* Glow: `glow(argb, intensity)`, `emission(Emission)` (reuses the 0.16.1 emission colors), `material(EnergyMaterial)`
  (the 0.16.4 procedural plasma / electric / corona / runic layers on the glow). The glow is emissive color in the
  image; **it is not a light**: pair an explicit `Light` on the same timeline track when the scene should be lit.
* `reveal(RADIAL | LINEAR | ANGULAR, frontGlow)` with a `REVEAL` track: progressive reveal and propagation (fissures
  opening from the center, a cut drawn along a span, a circle traced around).
* `distanceFade(near, far)`: per-decal distance falloff (defaults to the effect range and the fog end).

### 5. Lifetime

Each decal has its own clock, started by `startAt(marker)` or `startAt(tick)` (default: the instance start).

| Builder | Meaning |
|---|---|
| `lifetime(ticks)` | own lifetime from its start; 0 = sustained while the instance lives |
| `fade(in, out)` | fade-in and fade-out (default 4, 20) |
| `cooling(ticks, coolColor)` | glow heat 1 → 0 (power 1.6, like terrain heat), color moving from hot to cool |
| `persist(ticks)` | may outlive its instance by this many ticks (fade-out included): the aftermath |
| `keepOnCancel()` | a stopped instance still leaves its persisting decals |
| `weightPhase(phase)`, `track(Param, track)` | timeline weighting and animation of `SIZE`, `ALPHA`, `INTENSITY`, `ROTATION`, `REVEAL`, `X`/`Y`/`Z`, `COLOR`, `WEIGHT`, `U_OFFSET`, `V_OFFSET` |

* **Natural end** (the instance's duration runs out): persisting decals detach on each client, frozen in place (spin
  continues), and play out their persistence; the others fade out.
* **Cancellation** (`Handle.stop()`, `/calamidade stop`, leaving the effect's range, the live-list reconcile): the
  instance's decals are removed at once unless `keepOnCancel()`. The server sends the same end packet for an expiry
  and for a stop, so the client calls it a natural end when the instance is within 20 ticks of its expiry (clock
  drift); a stop in the last second of an instance therefore leaves its persisting decals.
* **Explicit removal** (client): `SurfaceDecals.clear()`, `SurfaceDecals.clear(effectId)`,
  `/calamidade_client decals clear`.
* **Bounds**: at most `Decal.MAX_DETACHED` (96) detached decals per client (the lowest tier, then the oldest, are
  evicted); lifetimes, persistence and cooling are capped at 6000 ticks.
* **Cleanup**: detached decals are dropped when their chunk unloads on the client, on dimension change, on disconnect;
  the GL data texture is released on resource reload and rebuilt on use.
* **No per-tick networking**: all of this is client-side, derived from the instance start and end the client already
  gets.

### 6. Integration

* **Terrain**: `Point.terrainFront` anchors and the progression's timeline track drive a `REVEAL` or `SIZE`, so a
  scorch spreads with a crater front or a span follows a trench. Keep the terrain heat short (or `.noHeat()`, and
  `cracks(0)`) when decals carry the scorch and cracks, so the two do not double.
* **Beam / BeamPath / Trail**: put the decal's anchor on the beam end point or a rig socket; `span` between two
  points for a slash or a beam scar.
* **Primitive, EnergyMaterial, Emission, Light, ImpactFrame, Distortion**: share timeline tracks and phases; the
  Surface FX Lab `shockwave` drives a RING decal, a light ring and a screen shockwave with one track.
* **Boss**: bosses start ordinary effects; their decals behave like any other (HERO priority included).

### 7. Performance and budgets

* **No new pass.** Decals are composed inside the existing terrain surface pass (one fullscreen pass for every
  decal, terrain zone and front). When no terrain zone is drawn but decals are, that same pass is paid from the
  ENGINE pool (like the coverage lights); with nothing to draw, no pass runs and the inactive frame is unchanged (the
  shader branch is skipped by a uniform count of 0).
* **Shared resources**: one RGBA32F data texture (18 texels per decal), the shared cookie atlas for textures, the
  shared material and noise GLSL, and one shared RGBA32F receiver-mask texture (1024 texels wide; allocated only when
  a drawn decal has a mask).
* **Receiver masks**: at most 2^20 cells per decal (see Limitations for larger boxes) and 262 144 mask texels (16 M cells, 4 MiB) in all; capture probes
  at most 262 144 cells per frame; updates are event-driven. A radius-16 ground decal probes about 96 000 cells once.
  In the pass, a masked decal adds at most four texel fetches per covered pixel.
* **Culling**: exact view-frustum test of each decal's bounding sphere, distance fade and the fog end; decals not yet
  started or already played out are skipped before upload.
* **Caps per profile** (LOW / BALANCED / HIGH / ULTRA): decals per frame 16 / 32 / 48 / 64; overlapping decals
  composed per pixel 3 / 4 / 6 / 8; noise octaves 2 / 3 / 4 / 4. Admission: tier first (CRITICAL > IMPORTANT >
  NORMAL > DECORATIVE, a **HERO** effect lifts NORMAL to IMPORTANT), then the nearest.
* No existing budget was raised. F7 page 3 shows a "Surface" line (live, aftermath, drawn, cap, overlap, culled, over
  cap, textured, loading, receivers pending, cancelled, expired, evicted, unloaded) and a "Receivers" line (grids, mask
  texels, captures with last and max time, waiting, invalidated, acquired, overflow); `/calamidade_client decals list`
  prints both.

### 8. Limitations

* **Translucent blocks and fluids**: the pass reconstructs positions from the depth it reads, so a decal behind
  water, glass or stained glass is decorated where that depth is, not on the translucent surface; decals are not
  designed for water surfaces. Not validated in this phase.
* **Receivers are whole cells**: an entity standing inside a cell that itself receives (a slab, a snow layer, a dirt
  path, a carpet: anything lower than a full block) can be tinted where its surface lies inside that cell; a surface
  within about 2 cm (plus 0.15 % of the distance) of a receiving surface counts as that surface. Vegetation (grass,
  flowers, crops) does not receive at all, so mobs walking through it stay clean.
* **Oversized boxes**: a decal whose box needs more than 2^20 cells (a spinning radius-64 ground decal with depth 24
  needs about 1.6 M) gets no mask and is drawn as an unmasked projection (the pre-fix behaviour), counted in
  "overflow"; so is a masked decal that finds the mask pool (4 MiB) full. Keep huge marks shallow, or split them.
* **Acquisition** only happens while the instance lives (an aftermath does not grow) and only adopts original blocks;
  a chunk reloaded on the client does not notify block changes, so a mask keeps its last state there.
* `PROJECTED` decals keep the earlier projector behaviour by design (entities and later blocks receive).
* **Shaderpacks** (Iris/Oculus): not validated; a pack that replaces the vanilla pipeline may skip or change the
  terrain surface pass, and the decals with it. No compatibility is claimed.
* **Normals** come from depth differences: on block edges and at long distance the filter is approximate (edges are
  softened, not exact).
* Very large decals at grazing view angles cost more fill; prefer several smaller decals or a lower profile.
* Detached decals are per client: a player who joins later does not see the aftermath of an effect that ended before.

### 9. Surface FX Laboratory (VFX Sample 1.16.4)

`/vfxsample surface scorch|slash|runes|frost|cracks|projection|shockwave|aftermath|hero|stress <n>|stop`. Original
textures (`textures/decal/sigil.png`, `claw.png`, `glyph_sheet.png`, generated by
`scripts/make_surface_textures.py`); only the public API; no sample-specific shader. `aftermath` carves a small crater
with `.noHeat()` (undo with `/calamidade terrain undo`); `hero` is a HERO effect with charge runes, a helix lance, an
impact frame, a shockwave ring (decal, light and distortion on one track), energy cracks, a scorch and three scars that
stay a minute.

The **Terrain Laboratory** `crater`, `trench` and `shockwave` now carry their scorch, cracks and cooling as decals
(the terrain heat became short and crack-free so the two do not double); `meteor` and `hero` are unchanged.

Receivers in the labs: every decal is surface-locked except the `projection` wall sigil (`PROJECTED`, a deliberate
projector that paints whoever stands in front of the wall). The decals laid over terrain that is carved while they
live (Surface Lab `aftermath`; Terrain Lab `crater`, `trench`, `shockwave` scorch and cracks) use `acquireExposed()`,
so the crater floor and walls join the mark as the carve or the progressive front opens them; blocks placed into the
crater afterwards and mobs walking through it stay clean.

### 10. Validation

Executed in this session (details in [VALIDACAO.md](VALIDACAO.md#0167-decal--surface-fx-english)):

| Command | Result |
|---|---|
| `./gradlew apiDocs`, `./gradlew build dist`, `./gradlew -p examples/vfx-sample build` | green (`checkApiCompat`, `checkApiDocs`, `checkShaders`, `checkModVersion`) |
| `./gradlew testDecals` (also in `checkBudget`) | 313 checks (receiver fix: +47 receiver checks, +5 shader wiring) |
| `./gradlew testeJogo -PtesteMods=<folder with vfx-sample-1.16.4.jar>` | 106/106 (lab definitions register; Terrain Lab demos with decals finish) |
| `xvfb-run -a ./gradlew testSurfaceGame` (llvmpipe) | 48/48: inactive frame without pass, every demo, stop, aftermath and removal, HERO end, chunk unload, caps per profile under stress 16 |
| `./gradlew testeJogo -PtesteMods=...`, after the receiver fix | 106/106 (rebuilt sample definitions register and run) |
| `testSurfaceGame`, after the receiver fix | 61/61: the above plus the five receiver scenarios below and "no receiver mask resident" when inactive |

**Receiver fix, in game** (flat stone platform, magenta `SOLID` decal of radius 3.5, depth 3, normal filter 0 so the
box reaches every face; entity shadows and smooth lighting off so only the object changes pixels; measure = magenta
share of the pixels the object or the digging changed, ignoring the shimmering one-pixel decal edge):

| Scenario | Surface-locked | Projected |
|---|---|---|
| 1. A NoAI cow standing in the decal | 0.0007 (not painted) | 1.0000 with entities; 0.0009 with `receiveEntities(false)` |
| 2. A stone block placed on the decal | 0.0000 (not painted); removed: 99.9 % of the magenta back, mean image diff 0.0001 | painted (magenta kept 100 % vs 94.9 % locked) |
| 3. A 2×2 hole dug through original receivers | 0.0000; 4 cells invalidated | — |
| 4. A 3×3 pit dug progressively, two layers | 0.4242 with `acquireExposed()` (walls and floor join; 21 cells acquired); 0.0000 without | — |

Mask captures in that run: 280 (the lab demos included), at most 9.7 ms for one capture (llvmpipe container, wall
time including world access); a radius-3.5 test decal 0.1–0.3 ms. Pure capture of a radius-16 ground decal: 15 059
probes. Inactive frame before and after the receiver cases: no grid, no mask texel.

Stress comparison on llvmpipe (trend only): inactive 24.5 ms, 128 decals at LOW 66.7 ms, at HIGH 116.7 ms per frame.
No physical-GPU performance or artistic approval is claimed. `testSurfaceGame` requires `./gradlew testeJogo` first
(it copies its world) and the vfx-sample built.

<a id="cap23"></a>

## 23. Particle Engine (0.16.8, experimental)

Engine 0.16.8 adds a native, opt-in particle system for effects: `ParticleEmitter` (`Effects.particles`, up to 8
emitters per effect). It is built for large populations of simple particles (sparks, dust, embers, smoke, energy motes)
that must stay cheap, deterministic and synchronized with the rest of an effect's timeline. It does **not** replace or
patch Minecraft's `ParticleEngine`: vanilla particles keep working exactly as before, and the two can be used side by
side.

VFX Sample 1.16.5 shows every feature in the Particle Laboratory (`/vfxsample particle <demo>`).

### 1. Functional overlap audit

This audit was done before writing code (the permanent rule in AGENTS.md, "Overlap audit"). For each need: does it
already exist, can it be composed, extended, or does it need new infrastructure?

| Need | Existing system | Decision |
|---|---|---|
| Batched camera-facing quads, textures, alpha/additive blend, bloom | Trail lane (`TrailFrame`: one vertex buffer, `trail` core shader, `TrailTextures`, `EmissionGlow`) | **Reused.** Particles are a sub-lane appended to the same batch, with their own caps. No new shader, no new pass. |
| Emissive / energy look on a quad | `Primitive` billboard/disc + `Emission` + `EnergyMaterial` rows | **Reused.** An advanced look is a radial `Primitive` template; one emission row per emitter (never per particle). New row flag `FLAG_PARTICLE` (64) so the shader reads each particle's own age and color. |
| One big glowing shape, a single flare | `Primitive` | Not a particle. Use `Primitive`. |
| Continuous ribbons, weapon trails | `Trail` | Not a particle. Use `Trail`. |
| Marks on surfaces | `Decal` | Not a particle. Particles never create decals. |
| Light on the world | `Light` | Not a particle. Particles never create lights; pair an explicit `Light` on the same track. |
| Positions: entity anchors, rig sockets, caster, terrain front | `Point` | **Reused** for emitter origins and attractors. |
| Birth along a beam | `Beam` / `BeamPath` (`BeamPathMath`) | **Reused** (`ParticleEmitter.along(beam)`), the same sampling as `Light.along`. |
| Curves over life, blend modes, priorities | `Trail.Curve`, `Trail.Blend`, `Light.Priority` | **Reused.** |
| Timeline control | `Timeline` phases, markers, tracks | **Reused** (window, markers, phase weight, `Param` tracks). |
| Mass simulation, emission scheduling, particle lifecycle, particle budgets | none | **New** (`ParticleEmitter`, `api/ParticleMath`, `api/ParticleBudget`, `client/ParticleFrame`). |

Nothing was duplicated: there is no second texture cache, shader, bloom, curve type or point resolver.

### 2. API

```java
Effects.register(ID, definition);
Effects.timeline(ID, Timeline.builder(200).marker("hit", 10).phase("on", 0, 200, 10, 40).build());
Effects.particles(ID,
    // sparks: a burst on a marker, velocity aligned, bounce (bounded collision)
    ParticleEmitter.at(Point.center(0, 1, 0)).cone(70, .1f).direction(0, .6f, 1).burstAt("hit", 160)
        .speed(6, 14).gravity(18).drag(1.2f).lifetime(10, 24).size(.03f, .05f)
        .colors(0xffffffff, 0xffffb43c, 0xffff6a1c).blend(Trail.Blend.ADDITIVE).intensity(3)
        .facing(ParticleEmitter.Facing.VELOCITY).stretch(.025f).collide(ParticleEmitter.Collision.BOUNCE, .35f, 2).build(),
    // smoke: continuous, lit, sprite sheet over life
    ParticleEmitter.at(Point.center(0, .3, 0)).disc(.8f).rate(28).emitPhase("on").acceleration(0, .9f, 0)
        .turbulence(.8f, .35f).lifetime(80, 120).size(.35f, .55f).sizeOverLife(Trail.Curve.smooth(.5f, 2.2f))
        .texture("mymod:textures/particle/smoke.png").sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 0).lit().build());
```

Register after `Effects.register` and `Effects.timeline` (and after `Effects.beams` when an emitter uses
`along(beam)`: the beam must be registered on the same effect).

**Origins.** `ParticleEmitter.at(Point)` (center, world, anchor, caster, socket, `Point.terrainFront`),
`between(Point, Point)` (a segment), `along(Beam)` (a beam path, curved or straight).

**Shapes.** point (default), `sphere(r)`, `hemisphere(r)`, `disc(r)`, `ring(r, width)`, `box(hx, hy, hz)`,
`cone(halfAngle, r)`, segment, beam; `surfaceOnly()` for shells.

**Emission.** `rate(perSecond)` (continuous, ≤ 4000/s), `burst(n)`, `burstAtTick(tick, n)`, `burstAt(marker, n)` (≤ 8
bursts, ≤ 4096 each), `window(start, end)`, `startAt(marker)`, `stopAt(marker)`, `emitPhase(phase)`,
`maxParticles(n)` (live cap per emitter, ≤ 4096, default 512), `seed(n)`.

**Motion.** `speed(min, max)`, `direction(x, y, z)`, `spread(deg)`, `radial(speed)`, `inherit(fraction)` (anchor
velocity), `gravity`, `drag`, `acceleration`; integrated path only: `turbulence(strength, frequency)`,
`attract(Point, strength)` (negative repels; particles reaching the target die), `orbit(deg/s)`,
`collide(NONE|BOUNCE|SETTLE, restitution, maxBounces)`. `space(WORLD|EMITTER)`: in EMITTER space particles move with
the emitter.

**Look.** `size(min, max)` (half-size, blocks), `sizeOverLife`, `alphaOverLife`, `colors(...)` (1..8 stops over life),
`rotation`, `spin`, `intensity`, `facing(CAMERA|VELOCITY|FLAT|ORIENTED)`, `stretch(seconds)`, `texture`,
`sheet(columns, rows, frames, LIFETIME|LOOP|RANDOM, fps)`, `pixelated()`, `lit()` (world light), `overlay()`,
`blend(ALPHA|ADDITIVE|PREMULTIPLIED)` (default ALPHA), `priority(Light.Priority)`, `look(Primitive)` (advanced:
radial billboard or disc with Emission / EnergyMaterial).

**Tracks.** `track(Param, track)`: `RATE` (0 pauses, positive resumes), `SPEED`, `SIZE`, `ALPHA`, `INTENSITY`,
`WEIGHT`.

**End.** `cancel(DRAIN|CLEAR)`, `aftermath(ticks)` (≤ 200, default 60).

Exact signatures: [docs/ai/API-REFERENCIA.md](ai/API-REFERENCIA.md).

### 3. Architecture

- **Server:** nothing new. Emitters are registered on both sides like beams and lights; the client derives every
  particle from the instance clock. **No packet, no per-particle networking**, no new channel.
- **Client:** `client/ParticleFrame`, owned by the trail lane (`TrailFrame`). Per instance, per emitter, one pooled
  structure-of-arrays (`float`/`int` arrays: birth, life, position, velocity, flags), grown in place and reused; no
  per-particle Java object, effect or `Primitive`.
- **Two paths.**
  - *Analytic* (default): an emitter without turbulence, attraction, orbit or collision. Each particle keeps only its
    spawn data; the position at any age is closed-form ballistic motion with linear drag
    (`f1 = (1 − e^(−kt))/k`, `f2 = (t − f1)/k`, `p = v0·f1 + a·f2`). Nothing is integrated per frame; the result is
    exact at any frame rate.
  - *Integrated*: sub-steps of at most 0.05 s, at most 5 per frame. Collision tests are capped per profile per frame.
- **Determinism.** Every particle has an index; all its random properties come from a SplitMix64 hash of
  (instance seed, emitter index, emitter seed, particle index, channel). Constant-rate emission spawns at exact times
  (a carry accumulator); bursts use a separate index space. Two clients see the same particles.
- **Rendering.** After trails and primitives, particles are meshed into the same vertex buffer and drawn in runs that
  merge identical state (texture, blend, depth mode, pixelation). Consecutive emitters with the same state share one
  draw. Runs are capped per profile (`ParticleBudget.Limits.draws`).

### 4. Life cycle

| Event | What happens |
|---|---|
| Emission window / marker / phase / `RATE` track | Starts, pauses (rate 0) or resumes emission. **Stopping emission never removes particles**: they live out their lifetime. |
| Instance end (natural expiry, `Handle.stop`, range exit, anchor removal) | The emitter's `Cancel` policy, the **same for every end**: `DRAIN` (default) stops emission and lets particles decay for at most `aftermath` ticks; `CLEAR` removes them at once. |
| Level change, disconnect, resource reload, trails option off | Every particle and instance is removed at once. |
| Out of range | The emitter stops spawning (dormant) and is not drawn; it resumes when the camera comes back in range. |

The end policy is **explicit and never guessed from timing**. This is deliberately different from the decal
aftermath, where an end close to the natural end is approximated as natural. A future engine version may add
reason-aware ends (natural end vs. cancellation) for every system at once; see the roadmap.

**Multiplayer and late join.** Every client simulates locally from the instance clock: no particle is sent. A player who
arrives late reconstructs the analytic population alive at that moment (the emission schedule is exact), so the scene
matches. Integrated particles (turbulence, attraction, orbit, collision) and burst particles emitted before arrival are
not reconstructed: the late joiner sees them from the next emission on. Particles are visual only: no gameplay, no
damage, no block interaction beyond bounded collision reads on the client.

### 5. Budgets and performance rules

Particles have their own caps per profile; no existing lane budget was raised.

| Profile | Drawn | Resident | Emitters drawn | Draw runs | Collision checks | Coverage (screens) | Advanced looks |
|---|---|---|---|---|---|---|---|
| LOW | 2 000 | 4 000 | 32 | 4 | 512 | 3 | 8 |
| BALANCED | 6 000 | 12 000 | 64 | 6 | 1 024 | 6 | 16 |
| HIGH | 12 000 | 24 000 | 128 | 8 | 2 048 | 10 | 32 |
| ULTRA | 20 000 | 40 000 | 192 | 12 | 4 096 | 16 | 48 |

- **Admission:** priority first (HERO effects promote NORMAL emitters to IMPORTANT), then nearest; each emitter takes
  what is left of the drawn cap, the coverage (overdraw) cap and the emitter cap. An emitter over its share is
  decimated uniformly (every k-th particle), so its shape survives.
- **Density:** IMPORTANT/CRITICAL/HERO always 1. DECORATIVE and NORMAL thin out on LOW (0.5; DECORATIVE 0.35) and
  BALANCED (0.75), and with distance (×0.6 beyond 48 blocks, ×0.3 beyond 96), deterministically per index, before
  anything important is thinned.
- **Spawning:** important emitters spawn first; the resident cap refuses the rest (counted as *refused*).
- **Culling:** emitter bounds against the frustum and the effect range; culled emitters are not meshed or drawn (their
  analytic particles need no work to stay correct). An emitter beyond the effect's range stops spawning (*dormant*).
- **Advanced looks** over the cap fall back to the cheap path (counted as *look fallbacks*).
- **Idle:** with no particle instance, the lane does no work and allocates nothing (checked in game).
- **Never per particle:** no draw call, pass, packet, light, trail, decal or distortion.

F7 (Trails page) shows the particle lines: instances, emitters, alive/drawn/culled/rejected/thinned/refused,
integrated, collisions, runs, rows, draining, the lane's CPU (simulate + mesh) and allocation per frame, and the
profile caps.

### 6. Composition with other systems

- **Beam / BeamPath:** `ParticleEmitter.along(beam)` (beam registered on the same effect) — particles born along the
  curve, following reveal and weight.
- **Trail / RigAnchors:** `ParticleEmitter.at(Point.socket(...))` or `Point.anchor(...)` with `inherit(...)` for
  sparks shed by a weapon or projectile.
- **Primitive / Emission / EnergyMaterial:** `look(Primitive)` gives each particle the primitive's emissive or energy
  shading (one row per emitter).
- **Light:** an explicit `Light` on the same track (`heat`, a phase); particles never light the world themselves.
  `lit()` makes particles *receive* world light.
- **ImpactFrame / Distortion:** markers shared with the impact (`burstAt("strike", ...)`).
- **TerrainProgression / TerrainJobs:** `Point.terrainFront(edit, up)` emits on the moving front.
- **Decal:** a scorch decal and an ember emitter on the same `heat` track (the Particle Laboratory's `embers`).
- **Timeline / Boss / cinematics:** phases, markers and tracks drive everything; boss phases start effects that carry
  emitters like any other effect.

### 7. Particle Laboratory (VFX Sample 1.16.5)

`/vfxsample particle basic|emitters|sparks|smoke|embers|energy|collision|terrain|hero`,
`/vfxsample particle compare native|vanilla 250|1000|5000|10000`, `/vfxsample particle stress <1..32>`,
`/vfxsample particle stop`. Public API only; original textures from `scripts/make_particle_lab_textures.py`.

`compare vanilla` spawns Minecraft particles (`END_ROD`, lifetime forced to 40 ticks) on the local client in
singleplayer, matched to `compare native` (same lifetime, speed range, drag, spread, live count). It is a measurement
tool, not a networked feature.

### 8. Performance comparison: method

`testParticlesGame` runs both sides in the same client, scene and camera (HIGH profile, superflat daylight, 1280×720,
the population 10 blocks ahead): `compare native <n>` and `compare vanilla <n>` hold *n* particles alive with the same
40-tick lifetime, speed range, drag and spread, soft translucent camera-facing sprites. After 60 ticks of warm-up it
records 100 ticks of per-frame data (`RenderFrameEvent.Pre` intervals) and reports the frame median and p95, the render
thread's allocation per frame (`ThreadMXBean.getCurrentThreadAllocatedBytes`), GC count and time over the window, and
for the native side the lane's own CPU (simulate + mesh) and allocation per frame, draw runs, alive and drawn counts.

### 9. Measured results (software rendering)

Session of 2026-12-03, Calamidade Cloud container: 4 shared vCPUs, **software rendering (Mesa llvmpipe under Xvfb)**,
Java 21. Final run (79 checks, 0 failed):

| Live particles | Native frame median / p95 (ms) | Vanilla frame median / p95 (ms) | Native lane CPU | Native lane alloc | Render-thread alloc per frame, native vs vanilla | Draw runs (native) |
|---|---|---|---|---|---|---|
| 0 (baseline) | 19.69 / 25.26 | — | 0 µs | 0 B | 113 KB | 0 |
| 250 | 18.52 / 24.97 | 20.54 / 26.85 | 50 µs | 944 B | 118 KB vs 137 KB | 1 |
| 1 000 | 19.52 / 25.66 | 19.97 / 27.13 | 154 µs | 944 B | 118 KB vs 177 KB | 1 |
| 5 000 | 24.89 / 31.68 | 26.05 / 32.33 | 709 µs | 1 688 B | 125 KB vs 478 KB | 1 |
| 10 000 | 30.51 / 40.63 | 30.72 / 38.33 | 1 546 µs | 2 456 B | 133 KB vs 911 KB | 1 |

Native/vanilla frame-median ratio over the four runs of this session (same build of the comparison):
250: 0.92, 1.04, 1.05, 0.90 · 1 000: 0.92, 0.88, 0.99, 0.98 · 5 000: 0.95, 0.87, 0.91, 0.96 ·
10 000: 1.00, 1.07, 0.82, 0.99.

What this shows, and what it does not:

- **Allocation is the clear, repeatable difference.** Vanilla allocates about 0.08 KB per live particle per frame on
  the render thread (one Java object per particle, plus its per-frame work); the native lane allocates 1–2.5 KB per
  frame regardless of the population (counters and run bookkeeping; no per-particle object). At 10 000 particles that
  is ~911 KB vs ~133 KB per frame for the whole render thread (the rest of the frame allocates ~113 KB at baseline).
- **Frame time is at parity on this machine**, within run-to-run noise: the native median was between 0.82× and 1.07×
  vanilla's, better or equal in 13 of 16 pairs. The software rasterizer dominates both (the population's quads are
  filled by the CPU), so this measures CPU + llvmpipe fill, **not** GPU performance. A physical GPU is needed to
  compare GPU cost; we do not claim the native engine beats vanilla on a GPU.
- **Draw calls are equal for this simple case**: vanilla draws one batch per particle render type, the native lane
  one run per state (1 here). Uploads are of the same order (4 vertices of 32 bytes per native particle per frame,
  appended to the trail lane's existing buffer).
- **The native lane's CPU is about 0.15 µs per particle per frame** (simulation of the analytic path is nearly free;
  most of it is meshing), measured inside the frame, on 4 shared vCPUs.
- **Idle cost is zero**: with no instance, the lane does no work and allocates 0 bytes (checked before and after the
  lab).

Stress under each profile (12 stress cells, about 24 000 particles requested): every cap held.

| Profile | Alive (resident cap) | Drawn (drawn cap) | Rejected | Thinned | Runs | Lane CPU | Frame median / p95 |
|---|---|---|---|---|---|---|---|
| ULTRA | 25 518 (40 000) | 20 000 (20 000) | 5 513 | 0 | 2 | 4.2 ms | 33.4 / 46.2 ms |
| HIGH | 23 987 (24 000) | 12 000 (12 000) | 11 987 | 0 | 2 | 1.5 ms | 26.1 / 35.9 ms |
| BALANCED | 11 999 (12 000) | 6 000 (6 000) | 6 000 | 103 | 2 | 1.2 ms | 26.0 / 35.2 ms |
| LOW | 4 000 (4 000) | 2 000 (2 000) | 2 000 | 360 | 2 | 0.6 ms | 23.4 / 33.2 ms |

Lifecycle checks in the same run: stop ends emission at once and drained particles disappear within the aftermath in
every demo; DRAIN keeps particles to decay on stop and on a natural end; CLEAR removes them at once; an explicit clear
removes every particle and instance. Captures: `run/test-particles/screenshots/particles-*.png`. No visual or artistic
approval is implied: that, and physical-GPU numbers, are the maintainer's manual test.

### 10. Tests

| Command | What it checks |
|---|---|
| `./gradlew testParticles` | Pure: API validation and limits, determinism, shapes, ballistic motion against integration, the exact emission schedule, budgets (priority, coverage, decimation, density), registration and wiring, analytic cost for 10 000 particles. Part of `checkBudget`/`build`. |
| `xvfb-run -a ./gradlew testParticlesGame` | In game, one client launch: inactive cost, every lab demo (alive, drawn, image changed, stop drains), DRAIN vs CLEAR on stop, natural end, explicit clear, caps per profile under stress, vanilla vs native comparison. Report in `run/test-particles/calamidade-particles.txt`. Requires `./gradlew testGame` and the vfx-sample built. |

<a id="cap24"></a>

## 24. Céu fantástico, eventos globais e céu por dimensão

Até a 0.11, o céu de um efeito era o gradiente da Atmosphere: cor, névoa, estrelas. Um buraco negro, um portal ou um eclipse exigiam um shader próprio de tela inteira, que gastava uma vaga do orçamento de addons, só valia para quem estava no alcance da instância e não sabia esconder o sol do jogo. A 0.12 traz três peças:

- **Sky API**: camadas de céu por direção (buraco negro com lente, portal para outra galáxia, eclipse, fenda, astro gigante, aurora e raios ao longe), todas procedurais, com todos os parâmetros vindos de trilhas da Timeline, pintadas num passe único do motor.
- **Eventos globais (`WorldEvents`)**: um efeito visto por todos os jogadores de uma dimensão ou do servidor inteiro, em qualquer dimensão, inclusive por quem entra depois, opcionalmente persistente.
- **Céu por dimensão (`SkyProfiles`)**: um céu persistente para cada dimensão, com estados nomeados e transições suaves, sincronizado e salvo no mundo.

Tudo continua determinístico pelo relógio: nada é enviado por tick. **Servidor e clientes precisam estar na 0.12.0** (canais novos `world_event_v1`, `world_end_v1` e `sky_profile_v1`).

### Sky API

```java
static final Sky BURACO = Sky.blackHole()
    .centerOffset(0, 450, 800)          // 800 blocos à frente e 450 acima, no referencial da instância
    .tilt(80)                           // disco quase de lado
    .track(Sky.Param.SIZE, "tamanho")   // cresce e colapsa pela timeline
    .track(Sky.Param.PROGRESS, "disco")
    .track(Sky.Param.LENS, "lente")
    .build();

Effects.register(ID, definicao);   // ordem: register, timeline, atmosphere, sky
Effects.timeline(ID, TIMELINE);
Effects.sky(ID, BURACO);           // até 6 camadas por efeito
```

#### Onde fica (âncora)

| Âncora | Montagem | Uso |
|---|---|---|
| `DIRECTION` | `direction(azimute, elevação)` | Lugar fixo no céu. Convenção do Minecraft: azimute 0 = sul, 90 = oeste, 180 = norte, -90 = leste; elevação 90 = zênite. Eixos do mundo: não gira com a instância. |
| `WORLD` | `toward(x, y, z)` | Um ponto do mundo. Longe (milhares de blocos), quase não se move quando o jogador anda. |
| `CENTER` | `centerOffset(x, y, z)` | Um ponto relativo ao centro da instância, no referencial dela (x esquerda, y cima, z frente): gira com `Placement`. |
| `SUN`, `MOON` | `onSun()`, `onMoon()` | Sobre o sol ou a lua do jogo, seguindo a hora. Nas dimensões sem sol do jogo (Nether, End), num ponto fixo (azimute 0 ou 180, elevação 50). |

As trilhas `AZIMUTH` e `ELEVATION` somam graus à direção da âncora (uma lua que nasce e cruza o céu, receita 24).

#### Tipos

| Tipo | Desenho | Tamanho | Primária / secundária | Progresso |
|---|---|---|---|---|
| `BLACK_HOLE` | sombra (1/5 do tamanho), anel de fótons fino e brilhante, disco largo inclinado atravessando a sombra, a metade de trás dobrada por cima, céu em volta engolido, lente | diâmetro do disco | miolo quente / borda do disco | quanto do disco acende |
| `PORTAL` | fissura que pisca e solta arcos (abertura < 0,06), anel com arcos de energia, outro céu por dentro: nebulosa, estrelas densas, galáxia girando | diâmetro aberto | anel / nebulosa | abertura |
| `ECLIPSE` | disco que cobre um sol (redesenhado redondo), coroa e serpentinas na totalidade, proeminências, anel de diamante; sobre a lua, a sombra vermelha da Terra | diâmetro do disco | coroa / último raio de sol (ou umbra) | cobertura |
| `RIFT` | rachadura serrilhada com brilho interno, vazio escuro por dentro, galhos, cintilação | comprimento | brilho / vazio | abertura |
| `CELESTIAL_BODY` | esfera iluminada com fases, borda de atmosfera e, com `tilt`, anéis | diâmetro | superfície / borda e faixas | fração iluminada |
| `AURORA` | cortinas ondulando ao longo do horizonte | largura em azimute | cor de baixo / de cima | atividade |
| `DISTANT_BOLTS` | raios caindo ao longe (70 a 300 blocos) em volta de cada jogador, com clarão no céu | largura do setor (180 = em volta) | núcleo / brilho | atividade (1 ≈ dois por segundo) |

Parâmetros por trilha (`Sky.Param`): `AZIMUTH`, `ELEVATION`, `SIZE` (graus), `ROTATION` (graus), `SPIN` (graus por tick, aplicado à idade real: não salta no laço), `TILT`, `INTENSITY`, `PROGRESS`, `LENS`, `DARKEN`, `WEIGHT`. Peso da camada = envelope da instância × fade nos últimos 25% do alcance × fase opcional × `WEIGHT`.

**Raios ao longe** são determinísticos pela semente e pela idade da instância (`SkyMath.bolts`): todo cliente vê o mesmo ritmo, cada um em volta de si, sem rede. São só visuais; raios reais com dano continuam sendo trabalho de cues.

#### Como o motor desenha

**Um passe, o primeiro do quadro.** O passe `sky` vem antes das luzes, dos efeitos, dos feixes e da atmosfera, fora do orçamento de addons, e só existe com camada ativa (ou enquanto o escurecimento volta a 1). Assim, feixes e efeitos ficam na frente do céu e o eclipse escurece o mundo debaixo deles. Por pixel:

1. **Lente** dos buracos negros (`calamidade_sky.glsl`, a mesma conta no passe de atmosfera): `beta = theta (1 - E²/|theta|²)`, sumindo sem quina até o alcance. Pixel de céu continua céu (onde cairia num morro, entra o céu do jogo naquela direção); o terreno distante entorta um terço; o terreno a menos de ~12 blocos não entorta.
2. **Sol e lua do jogo apagados** onde uma camada pede (`hidesVanilla`, padrão das camadas presas ao sol ou à lua, exceto fenda, aurora e raios), e **o céu da Atmosphere** ativa (gradiente, estrelas, névoa no horizonte) pintado aqui, debaixo das camadas. Com o passe `sky` no quadro, o passe de atmosfera não mexe mais nos pixels de céu (só névoa na tela, exposição e tinta).
3. **Escurecimento do mundo** (`darken`; no eclipse, vezes a fração coberta do sol à quarta potência).
4. **Camadas**, só em pixels de céu (os raios também sobre o terreno, escondidos pela profundidade).

**Limites:** 2, 4, 6 e 8 camadas por quadro (LOW, BALANCED, HIGH, ULTRA), eventos globais primeiro (a maior prioridade antes), depois o céu da dimensão, depois HERO, depois peso; 1 lente em LOW, 2 nos outros.

**Por que o céu da atmosfera mudou de passe.** O passe de atmosfera soma ao céu a diferença entre o gradiente e o céu do jogo. Depois do escurecimento do eclipse, essa diferença tirava de novo o brilho do dia; e como o framebuffer do jogo tem 8 bits por canal (corta em 1 entre os passes), a coroa virava um anel laranja e as estrelas sumiam — o teste em jogo mostrou isso, a prévia em ponto flutuante não. Pintando o céu da atmosfera antes do escurecimento e das camadas, o disco negro continua negro e a coroa continua acesa. A prévia agora também usa 8 bits entre os passes.

#### O sol e a lua do jogo (conferido com javap)

O NeoForge 21.1 só deixa trocar o céu **inteiro** de uma dimensão: `IDimensionSpecialEffectsExtension.renderSky` devolvendo `true` faz o `LevelRenderer` não desenhar nada do céu. `RenderLevelStageEvent.AFTER_SKY` vem depois e não cancela nada; registrar de novo o efeito do Overworld valeria para todo mundo e o último mod venceria. Por isso:

- **Em qualquer dimensão**, o passe `sky` apaga o sol e a lua subtraindo os mesmos texels que o jogo somou (`SRC_ALPHA, ONE`), no mesmo quadrado (meio lado 30 a 100 blocos para o sol, 20 para a lua, pose `Ry(-90)·Rx(hora·360)`), só quando o caminho vanilla desenhou o sol naquele quadro (céu NORMAL, sem névoa de mundo, sem cegueira, efeitos de dimensão sem `renderSky` próprio). Onde a soma estourou em 1 (o miolo do sol), entra a estimativa do céu do jogo — o disco do eclipse cobre essa parte.
- **Na sua dimensão**, `ProfileSkyEffects` usa `renderSky` para o motor ser dono do céu inteiro (veja "Céu por dimensão").

#### Acessibilidade

- **Intensidade dos efeitos de tela** escala o escurecimento (em 0, o mundo não escurece) e os clarões (raios, nascimento do portal, anel de diamante). As camadas em si são o aspecto do céu e ficam, como as estrelas da atmosfera.
- **Ocultar clarões:** o escurecimento muda no máximo 0,025 por tick (a regra da atmosfera); sem anel de diamante, sem clarão do portal, a fissura não pisca, os raios entram e saem sem estrobo, a 60%.
- **Efeitos de movimento** desligado: param o giro do disco, do portal e do astro; a lente cai para metade; a aurora anda a 20%.

### Eventos globais

```java
var eclipse = WorldEvents.start(ECLIPSE, WorldEvents.Scope.SERVER, server.overworld(),
    WorldEvents.Options.defaults().persistent(true).priority(80));
WorldEvents.get(server, ECLIPSE).ifPresent(WorldEvents.Handle::release);   // termina o laço e toca a saída
```

| Escopo | Quem vê |
|---|---|
| `AREA` | Uma instância comum na posição (`Effects.start`): quem está no alcance. |
| `DIMENSION` | Todo jogador na dimensão de origem. |
| `SERVER` | Todo jogador do servidor, em qualquer dimensão, no próprio céu. |

- **O efeito é um efeito comum:** Timeline (com sustain para durar até o `release()`), Sky e Atmosphere funcionam como sempre; os cues rodam no servidor, no nível e na posição de origem. Geometria embutida, camadas de cliente, feixes, luzes e terreno não são desenhados num evento global (pertencem a um lugar: use uma instância `AREA` junto).
- **Relógio e entrada tardia:** o evento corre no tempo do jogo do servidor, que toda dimensão compartilha. Quem faz login, troca de dimensão ou renasce recebe o estado (início, release) e cai na fase certa. A cada tick o servidor confere quem já recebeu cada evento (os três eventos do NeoForge também reenviam na hora).
- **Limite e prioridade:** no máximo `worldEventsMax` (config SERVER, padrão 4, até 16) e um por efeito. Cheio, um início com prioridade maior troca o de menor prioridade (o mais antigo no empate); senão é recusado (`Optional.empty()`). No cliente, camadas de eventos vêm antes das do céu da dimensão e das de efeitos comuns, a maior prioridade primeiro: um eclipse global aparece mesmo em LOW (2 camadas).
- **Persistência:** `persistent(true)` guarda o evento com o mundo (`data/calamidade_awakening_world_events.dat` do Overworld): início, release e progresso dos cues. Ao reiniciar, ele volta na mesma fase (o tempo do jogo também foi salvo) e nenhum cue roda duas vezes. Os outros acabam com o servidor.
- **Comando** (permissão 2): `/calamidade world list`, `/calamidade world stop <id>`, `/calamidade world release <id>` (`<id>` é o efeito `ns:caminho` ou a chave `#3` da lista).
- **F7:** "Eventos globais: N" (os que se aplicam à dimensão do jogador).

### Céu por dimensão

```java
static final SkyProfile CEU = SkyProfile.builder()
    .state("calmo", SkyProfile.State.builder().layers(Sky.aurora().build()).build())
    .state("caos", SkyProfile.State.builder().layers(Sky.blackHole().direction(0, 32).size(60).build())
        .atmosphere(Atmosphere.builder().sky(0xff05020c, 0xff3a1030, 1f).stars(1).build())
        .vanillaSky(false).build())
    .initial("calmo")
    .build();

SkyProfiles.define(ARENA, CEU);                         // construtor comum, dois lados
SkyProfiles.setState(server, ARENA, "caos", 100);       // servidor: 5 s de transição
```

- Cada estado: até 6 camadas constantes (sem trilhas: o perfil não tem timeline; o giro corre no tempo do mundo), atmosfera constante opcional e `vanillaSun`, `vanillaMoon`, `vanillaSky`.
- **Transição:** smoothstep em N ticks (0 a 12000); uma troca no meio de outra parte do estado que aparece mais. Camadas e atmosferas dos dois estados misturadas pelo peso.
- **Sincronia:** `sky_profile_v1`, uma vez por mudança e a quem entra na dimensão depois; **salvo** nos dados da própria dimensão e retomado ao reiniciar.
- **F7:** "Céu da dimensão: <estado>".
- **Perfis em JSON de datapack** ficam para depois (ROADMAP): exigiriam um codec para toda a Sky e a Atmosphere, recarga e o envio do perfil inteiro aos clientes.

#### Como criar uma dimensão com céu próprio

1. **Datapack do mod:** `data/<ns>/dimension_type/<nome>.json` com `"effects": "<ns>:<nome>"` e `data/<ns>/dimension/<nome>.json` com o gerador.
2. **Perfil:** `SkyProfiles.define(<ns>:<nome>, perfil)` no construtor comum.
3. **Efeitos da dimensão (cliente, barramento do mod):** `RegisterDimensionSpecialEffectsEvent` → `event.register(<ns>:<nome>, new ProfileSkyEffects(new DimensionSpecialEffects.OverworldEffects()))`. Nos estados com `vanillaSky(false)` (a partir da metade da transição), o jogo não desenha o céu dele e o motor pinta o gradiente da atmosfera do estado (ou as cores do jogo), as estrelas e as camadas. Fora disso, tudo é delegado ao efeito vanilla (névoa, nuvens, chuva, mapa de luz).
4. **Trocar estados** no servidor com `SkyProfiles.setState`.

**Aviso do jogo:** uma dimensão vinda de datapack faz o Minecraft 1.21.1 mostrar, uma vez por mundo, "Os mundos com ajustes experimentais são incompatíveis" ao abrir o mundo (também num mundo antigo que ganhou o mod). "Sei o que estou fazendo!" abre o mundo; a mensagem não volta para ele. Num servidor dedicado não há tela.

Sem o passo 3, `vanillaSun(false)` e `vanillaMoon(false)` funcionam em qualquer dimensão (o passe `sky` apaga o sol e a lua); só o céu inteiro precisa dos efeitos próprios. Exemplo completo: receita 26 e a dimensão `vfxsample:dimensao_teste`.

### Diagnóstico e custo

- **F7:** "Céu: N camadas (M ativas, máx. K) · passe sim/não", "Eventos globais: N", "Céu da dimensão: estado". CSV de `/calamidade_client record` ganha `skyLayers` e `skyPass`.
- **Custo:** um passe de tela cheia quando há camada; cada camada só trabalha perto da própria direção (recorte pelo ângulo antes de montar a base); ruído de 2 a 4 oitavas pelo perfil; a lente custa duas amostras da cena. Medição em VALIDACAO.md (1, 4 e 8 camadas).
- **Rede:** um pacote pequeno por início, release e fim de evento global e por mudança de estado de céu, e um para quem chega depois. Nada por tick.

### Limites e cuidados

- Camadas são pintadas só em pixels de céu: nuvens e terreno na frente as escondem (exceto os raios, sobre o terreno, e a lente, que entorta o terreno distante).
- Sobre o sol, a camada some à noite com ele. Para um eclipse visível de noite, use `direction(...)` e `hidesVanilla(false)`.
- O passe subtrai o sol que o jogo desenhou do jeito vanilla. Shader packs que trocam o céu (Iris/Oculus) e mods que reescrevem `renderSky` fazem o motor não apagar nada (a conferência por reflexão detecta `renderSky` próprio; shader packs não).
- No Nether, o teto esconde o céu: um eclipse global aparece acima dele e, debaixo, só o escurecimento.
- Coberto por `SkyCheck`, `WorldEventCheck`, `WorldEventSyncCheck` e `SkyProfileCheck` no `checkBudget`, 34 casos no `testar_glsl.cjs`, a prévia (`node scripts/previa_passes.cjs ceu`) e os testes em jogo `testeJogo` (eventos e perfis no servidor dedicado, com reinício) e `testeCeu` (cliente). Roteiro manual: TESTE-REAL.md, parte 10.

<a id="cap25"></a>

## 25. Chefes: Boss API, BossBar e Rig Anchors

> **0.15 (experimental):** instâncias sustentadas com fonte `EffectSource.boss` pertencem ao controlador e são soltas quando ele acaba, mesmo sem handle; diagnóstico com `/calamidade fx list`. Veja [LUZ-0.15.md, Ciclo de vida](LUZ-0.15.md#ciclo-de-vida-fonte-âncora-e-dono-015).

> **Estado:** implementada no branch `claude/bosses-0.13` (criado em `8cfd93a`, o `origin/main` do release v0.12.0
> mais dois commits só de `VALIDACAO.md`); **publicada** (release v0.13.0, tag no commit `2c90f60`). O JAR é `0.13.0` sem o aviso de build de desenvolvimento. A 0.13 **não** contém nada da 0.14 (Custom Sky Engine, branch
> `claude/ceu-personalizado`, intocado). As seções 1 a 6 são o plano aprovado (Etapa 0); a seção 7 diz o que foi feito,
> o que mudou em relação ao plano e o que foi validado; a **seção 8 é o guia para quem vai usar a biblioteca** (só APIs
> que existem no JAR). Na revisão pré-release, os nomes do plano que não existem no código foram corrigidos abaixo; em
> caso de dúvida, valem a seção 7, a seção 8 e `docs/ai/API-REFERENCIA.md` (gerada do JAR com javap).

A 0.13 transforma o Calamidade numa biblioteca para **chefes cinematográficos de addons**. O motor não cria
criaturas, barras ou eventos sozinho: tudo começa porque um addon pediu.

### 1. Arquitetura aprovada

Um **boss é um controlador** preso a uma `LivingEntity` do addon. A entidade continua dona da IA, dos atributos, do
movimento, do modelo, do spawn, do loot e dos comportamentos próprios. O Calamidade dá fases e transições, gatilhos,
Timeline, BossBar, Rig Anchors, integração com os efeitos existentes, sincronização e ferramentas.

| Camada | Onde (arquivos novos) | Papel |
|---|---|---|
| Núcleo puro | `api/BossMachine`, `api/AnchorMath`, `api/BossBarMath`; `api/SourceLimits` (regra `perBoss`) | Máquina de fases determinística, matemática dos anchors e da barra; sem Minecraft, no `checkBudget` |
| API comum | `api/v1/Boss`, `api/v1/Bosses`, `api/v1/RigAnchors`; adições em `Point`, `EffectSource`, `Effects` | Definição e controle do chefe, anchors estáticos (servidor e cliente) |
| API de cliente | `api/v1/client/AnchorCapture`, `api/v1/client/BossBars` | Captura de pose e providers; estilos de barra |
| Servidor | `boss/BossServer` (estado salvo: `BossServer.Saved`, um attachment da entidade), `boss/BossCommand` | Estado autoritativo, gatilhos, barra vanilla, persistência, comandos |
| Cliente | `client/boss/AnchorCache`, `client/boss/BossBarClient` | Anchors por quadro, desenho da barra |
| Rede | `net/BossSync`, canal **`boss_v1`** | Um pacote por mudança de estado, e a quem chega depois |

Para facilitar a integração futura com a 0.14, o código novo fica em arquivos novos; nos arquivos que a 0.14 também
altera (`Effects`, `VisualKind`, `StageScene`, `ClientHooks`, `ClientConfig`, `CalamidadeAwakening`, `build.gradle`,
`neoforge.mods.toml`) as mudanças são curtas e localizadas.

### 2. APIs do jogo conferidas com javap (Etapa 0)

NeoForge 21.1.267 (`build/moddev/artifacts/neoforge-21.1.267-merged.jar`) e RimuLib 1.3.0:

| Uso | Tipo e membros conferidos | Conclusão |
|---|---|---|
| Barra vanilla | `ServerBossEvent(Component, BossBarColor, BossBarOverlay)`, `setProgress`, `setName`, `setColor`, `setOverlay`, `setDarkenScreen`, `setPlayBossMusic`, `setCreateWorldFog`, `addPlayer`, `removePlayer`, `removeAllPlayers`, `setVisible`, `getPlayers`; `BossEvent.getId()` (UUID) | Base da BossBar: o jogo envia pacotes só quando um valor muda |
| Cores e divisões | `BossBarColor` PINK, BLUE, RED, GREEN, YELLOW, PURPLE, WHITE; `BossBarOverlay` PROGRESS, NOTCHED_6/10/12/20 | Espelhados em enums próprios da API (sem expor tipos vanilla na assinatura) |
| Barra no cliente | `CustomizeGuiOverlayEvent.BossEventProgress` (cancelável; `getBossEvent()` → `LerpingBossEvent`, `getX`, `getY`, `getIncrement`, `setIncrement`); `BossHealthOverlay.render` chama `ClientHooks.onCustomizeBossEventProgress` e, se cancelado, **pula barra e nome** mas soma o incremento | Estilo próprio = cancelar e desenhar; sem estilo (ou "forçar vanilla"), nada muda |
| Dano | `LivingIncomingDamageEvent` (cancelável; `getSource`, `getAmount`); `LivingDamageEvent.Post` (`getNewDamage`, `getSource`); `LivingDeathEvent` (cancelável, `getSource`) | Invulnerabilidade opt-in por fase; contagem de golpes e `onHurt` no `Post`; morte no `LivingDeathEvent` |
| Persistência | `AttachmentType.builder(Supplier).serialize(Codec)`, `IAttachmentHolder.setData/getExistingData/removeData`; `NeoForgeRegistries.Keys.ATTACHMENT_TYPES` | Estado do chefe salvo na própria entidade |
| Ciclo de vida | `EntityJoinLevelEvent(loadedFromDisk)`, `EntityLeaveLevelEvent`, `Entity.getRemovalReason()` (KILLED, DISCARDED, UNLOADED_TO_CHUNK, UNLOADED_WITH_PLAYER, CHANGED_DIMENSION), `PlayerEvent.PlayerLoggedOutEvent` | Retomar ao carregar, limpar ao sair, morte só com KILLED |
| Corpo e cabeça | `LivingEntity.yBodyRot/yBodyRotO/yHeadRot/yHeadRotO`, `getHealth`, `getMaxHealth`; `Entity.getEyeHeight`, `getViewXRot` | Anchors estáticos e aproximação no servidor |
| Captura | `PoseStack.Pose.pose()` (`Matrix4f`), `ModelPart.translateAndRotate(PoseStack)`, `getChild`; `RenderLivingEvent.Post` (`getEntity`, `getPoseStack`, `getPartialTick`) | Captura de pose no render do addon; helper para `ModelPart` |
| Comandos | `RegisterCommandsEvent.getDispatcher()` | `/calamidade boss` registrado à parte (o Brigadier junta literais iguais) |
| **Ordem do quadro** | RimuLib `LevelRendererMixin.rimulib$render`: `@Inject(method = "renderLevel", at = @At("RETURN"))` chama `PostFx.render(Camera, float)`; os passes do Calamidade (e a coleta de feixes e luzes, que resolve os `Point`) rodam nessa camada `FxApi` | **Os efeitos são montados depois de todas as entidades do quadro**: a pose capturada no render da entidade vale **no mesmo quadro**, sem atraso |

### 3. Contrato público planejado

#### 3.1 Boss API (servidor autoritativo)

```java
static final Boss SENTINELA = Boss.builder(id("sentinela"))
    .bar(Boss.Bar.of(Component.translatable("boss.vfxsample.sentinela")).color(Boss.BarColor.PURPLE)
        .segments(true).style(id("calamidade_awakening:segmented")).range(64))
    .phase("despertar", p -> p.enter(DESPERTAR).invulnerable().label("boss.vfxsample.despertar"))
    .phase("combate",   p -> p.sustain(AURA).every(120, ctx -> ctx.start(OLHAR)))
    .phase("furia",     p -> p.enter(FURIA).worldEvent(ECLIPSE, WorldEvents.Scope.AREA))
    .phase("derrota",   p -> p.enter(QUEDA))
    .transition("despertar", "combate", Boss.Trigger.afterTicks(80))
    .transition("combate", "furia", Boss.Trigger.healthBelow(.4f))
    .transition(Boss.ANY, "derrota", Boss.Trigger.death())
    .build();

Bosses.define(SENTINELA);                                  // construtor comum do mod
Optional<Bosses.Handle> h = Bosses.attach(mob, SENTINELA.id());   // servidor, quando o addon quiser
h.get().signal("carga_completa");  h.get().phase();  h.get().detach();
```

- **Gatilhos (`Boss.Trigger`)**: `afterTicks(n)`, `healthBelow(f)`, `healthAbove(f)`, `signal(nome)`, `hurt(n)`,
  `death()`, `when(intervalo, predicado)`. Avaliados só no servidor, uma vez por tick, na ordem declarada; **no
  máximo uma transição por tick**; permanência mínima por fase (`minDwell`, padrão 20 ticks) contra oscilação; após a
  morte, só regras de morte.
- **Fases (`Boss.Phase`)**: efeitos de entrada e de saída, um `sustain` (solto com `release()` quando a fase acaba),
  ações periódicas `every(n, ...)`, evento global opcional (iniciado na entrada, solto na saída e na morte),
  `onEnter`/`onExit`/`onHurt`, rótulo da barra (chave de tradução), cor própria e `invulnerable()` (opt-in, nunca
  padrão).
- **Sequências**: `transition(de, para, gatilho, efeito)` toca a Timeline do efeito e trava a máquina até a instância
  acabar (não há marcador especial de fim); só a morte (ou `Handle.phase(nome)`) quebra a trava.
- **Tempo e persistência**: o estado salvo na entidade é fase, **tempo decorrido na fase** (ticks em que o chefe foi de
  fato processado), golpes e alvo de sequência pendente. Tempo de mundo com o chunk descarregado ou o servidor
  desligado não conta; uma sequência pendente termina ao recarregar. Chefe salvo com id desconhecido (addon removido)
  é ignorado e limpo, com aviso no log.
- **Efeitos do chefe** começam com `EffectSource.boss(entidade)` e seguem o corpo da entidade
  (`Boss.Context.start(efeito)` usa `Placement.on(entidade).followingBody()`).

#### 3.2 `maxPerBoss` e a origem dos efeitos

- `EffectSource.boss(entity)` é uma fonte `ENTITY` com a mesma identidade (UUID) da entidade e uma **marca de
  controlador**. `equals`/`hashCode` ignoram a marca: recarga e contagem por fonte são as da entidade, então alternar
  entre "boss" e "entidade" não dá vagas novas nem pula recargas.
- Na admissão, o servidor conta **todas** as instâncias vivas com aquele UUID (marcadas ou não) e escolhe o limite:
  - início marcado **e** `Bosses` confirma um controlador válido anexado àquela entidade → `maxPerBoss` (padrão 8,
    configurável 1..32);
  - qualquer outro caso (mob comum, marca sem controlador, controlador já removido) → `maxPerEntity` (padrão 4).
- Consequência: efeitos comuns do mob continuam no teto de 4 mesmo num chefe; os do controlador podem chegar a 8 no
  total da entidade. O teto global de 64, a reserva de jogadores (só `TOTAL − playerReserve` para não jogadores), as
  recargas, a prioridade de desenho, os orçamentos por quadro e os limites de eventos globais e de terreno valem como
  antes. Acima do limite: `Optional.empty()`, contado em `/calamidade status` como `SOURCE_LIMIT`, sem erro nem
  trava.

#### 3.3 BossBar API

- Base: `ServerBossEvent` vanilla (nome, progresso, 7 cores, divisões, escurecer, música, névoa). O Calamidade decide
  quem vê (mesma dimensão, dentro de `range`, 16..256, padrão 64), revisando a lista a cada 10 ticks (entrada tardia,
  troca de dimensão, respawn) e removendo no logout, quando a entidade sai do mundo (morta, descartada, descarregada ou
  trocando de dimensão) e no `detach`. Depois da morte a barra fica em 0 até a entidade ser removida (animação de morte).
- Progresso enviado só com variação ≥ 0,5% ou a cada 5 ticks se mudou (`BossBarMath.shouldSend`).
- Extensão pelo `boss_v1` (uma vez por mudança): estilo, rótulo da fase, cor de destaque, marcas dos segmentos (os
  limiares de `healthBelow`), vulnerabilidade e o tick de início da fase.
- Cliente: estilos `calamidade_awakening:segmented` (embutido) e os registrados por `BossBars.style(id, renderer)`.
  Barra "fantasma" de dano, clarão na troca de fase (respeita `flashAllowed`) e troca de rótulo, calculados pelo
  carimbo de tempo, sem pacotes extras.
- Acessibilidade (config de cliente, seção `bossBar`): escala 0,5..2, alto contraste, rótulo da fase em texto, **forçar
  barras vanilla**. Sem estilo conhecido o vanilla aparece igual (fallback).

#### 3.4 Rig Anchors

Uma `RigAnchors.Pose` tem posição, frente e cima (ortonormais). Resolução por quadro, com cache por (entidade, nome):

1. **Captura no render** — `AnchorCapture.capture(entity, "boca", poseStack.last().pose())` no renderizador do addon
   (vanilla, `RenderLayer`, GeckoLib ou outro). Uma cópia de matriz, só para anchors que algum efeito ativo pediu
   (`AnchorCapture.wanted`).
2. **Provider** — `AnchorCapture.provider(type, provider)` para quem calcula a pose sem passar pelo render.
3. **Estático** — `RigAnchors.define(type, "boca", RigAnchors.Spec.head(0, .2, .9))`, preso ao corpo ou à cabeça.
4. Plano B: olhos da entidade.

Fora da tela, a última captura acompanha o deslocamento e o giro do corpo por até 10 ticks; depois vale o estático.

- `Point.socket(nome, direita, cima, frente)` e `Point.socketAim(nome, alcance)` (raio na frente do anchor) — feixes e
  luzes passam a sair da boca ou dos olhos sem mudar o pacote `event_v2`.
- `Effects.anchorSocket(id, nome)` (na definição, registrada nos dois lados): o centro inteiro da instância segue o
  anchor (partículas nos olhos, explosão no corpo).

**Anchors visuais × autoritativos.** A pose capturada no cliente só orienta o visual (feixes, luzes, partículas).
Ela **nunca** volta ao servidor. Para dano, colisão ou qualquer consequência, o servidor usa `RigAnchors.approximate`
(definição estática + posição, corpo e cabeça da entidade no servidor), uma aproximação documentada; o centro de
servidor de uma instância com `anchorSocket` é essa aproximação.

**GeckoLib** não é dependência. A seção 8 (item 8) mostra o esqueleto de uma captura num `GeoRenderLayer` do addon
(com os eixos do modelo informados), com nomes a conferir com javap na versão do GeckoLib do addon; **nenhum mod real
com GeckoLib foi testado**. A receita 27 usa só um modelo vanilla. Para modelos vanilla, `AnchorCapture.capturePart`
aplica uma cadeia de `ModelPart`.

### 4. Riscos técnicos

| Risco | Tratamento |
|---|---|
| Entidade fora da tela (sem render no quadro) | Extrapolação da última captura por 10 ticks, depois o estático; documentado |
| Shaderpacks (Iris/Oculus), Sodium/Embeddium alterando o render das entidades | A captura acontece no render da entidade, como os próprios modelos; não afirmamos compatibilidade sem teste (pendência) |
| Eixos de modelo diferentes (vanilla invertido, GeckoLib não) | `capture` com eixos explícitos; padrão vanilla (frente −Z, cima −Y no espaço do modelo) |
| Callback de addon com erro | Capturado e registrado com id do chefe e fase; 3 falhas seguidas **removem** o controlador (barra some, efeitos soltos, estado salvo apagado, como um `detach`) com `ERROR` no log, nunca em silêncio |
| Cancelar dano conflitar com outros mods | Só com `invulnerable()` na fase; `LivingIncomingDamageEvent` com prioridade `LOW`; dano que ignora invulnerabilidade (`/kill`) passa |
| Barra vanilla tem 7 cores | Visual rico só no cliente com o mod (obrigatório por causa da rede); o vanilla é o fallback |
| Persistência com addon atualizado (fase renomeada) | Fase desconhecida volta à primeira; alvo pendente desconhecido descartado |
| Merge futuro com a 0.14 | Código em arquivos novos; mudanças curtas nos arquivos comuns (lista na seção 1) |
| Multiplayer real | Testes automatizados com um jogador; dois jogadores reais continuam pendência manual |

### 5. Estratégia de branches

```
v0.12.0 ── origin/main (8cfd93a) ──┬── claude/ceu-personalizado (ab2a97d)   0.14, intocado
                                   └── claude/bosses-0.13                   0.13 (este trabalho)
```

- Nada de merge, rebase ou cherry-pick com a 0.14 durante a 0.13; `main`, tags e releases não são alterados.
- Integração futura (cada passo com autorização): PR da 0.13 para `main` e tag `v0.13.0`; branch
  `claude/integracao-0.13-0.14` a partir de `ceu-personalizado` com `git merge origin/main` (merge comum, sem
  reescrever histórico); resolver conflitos, regenerar `API-REFERENCIA.md` e `MANUAL-GERAL.md`, levar a base de
  compatibilidade binária da 0.14 ao JAR 0.13.0, versão `0.14.0` e faixa do vfx-sample `[0.14.0,0.15.0)`, juntar os
  canais de rede; uma rodada consolidada; só então avançar `ceu-personalizado`.

### 6. Testes de aceitação

Política proporcional ao risco (AGENTS.md):

- **Durante:** `./gradlew build` com verificações puras novas no `checkBudget`: `BossCheck` (máquina: ordem, uma
  transição por tick, permanência, sequência, morte, restauração), anchors (eixos, ortonormalização, extrapolação,
  estático no corpo e na cabeça), barra (envio, segmentos, fantasma, clarão), `SourceCheck` (`maxPerBoss`: marca sem
  controlador, contagem compartilhada, reserva) e o codec do `boss_v1`.
- **Ao fechar o servidor:** cenários de chefe no `testeJogo` numa rodada (attach, fase por tempo, por dano, sinal,
  invulnerável, limite de efeitos, persistência com reinício, limpeza na morte e no `detach`, barra com jogador
  simulado ausente).
- **Ao fechar o cliente:** `xvfb-run ./gradlew testeChefe`, numa só inicialização: anchor capturado × estático,
  feixe saindo do anchor, barra segmentada, forçar vanilla, escala, capturas.
- **Não rodar** sem mudança no que validam: `testeCeu`, referências de céu, `testeCliente` (escritor de terreno
  intocado), `testeMedicao`, `testeAtlas`.

Critérios: chefe com 3 fases, barra e anchors sem GeckoLib; nada aparece sem o addon pedir; compatibilidade binária
com a 0.12.0; `event_v2` igual; só o canal novo `boss_v1`; nenhum pacote por tick; servidor dedicado sem classes de
cliente; reinício na fase certa; entrada tardia com barra e fase certas; acessibilidade da barra; build, vfx-sample e
consumidor verdes; resultados em `VALIDACAO.md`; nada da 0.14 no branch.

### 7. O que foi implementado (Etapas 1 a 6)

#### Guia rápido para addons

```java
// 1. Construtor comum do mod: anchors estáticos, efeitos e o chefe.
RigAnchors.define(EntityType.IRON_GOLEM, "olhos", RigAnchors.Spec.head(0, .05, .35));
Effects.register(OLHAR, def);                       // feixe saindo dos olhos
Effects.beams(OLHAR, Beam.builder(Point.socket("olhos", 0, 0, .15), Point.socketAim("olhos", 32)).build());
Effects.register(AURA, defAura);
Effects.anchorSocket(AURA, "olhos");                // a instância inteira segue o anchor
Bosses.define(Boss.builder(ID).bar(Boss.Bar.of(nome).segments(true))
    .phase("despertar", p -> p.invulnerable().label("boss.meumod.despertar"))
    .phase("combate", p -> p.sustain(AURA).every(100, ctx -> ctx.start(OLHAR)))
    .phase("derrota")
    .transition("despertar", "combate", Boss.Trigger.afterTicks(60))
    .transition(Boss.ANY, "derrota", Boss.Trigger.death())
    .build());

// 2. Servidor, quando o addon decidir (comando, altar, spawn próprio):
Bosses.attach(mob, ID).ifPresent(h -> h.signal("acordar"));

// 3. Cliente (opcional): a pose real do osso, numa RenderLayer ou no renderizador do addon.
AnchorCapture.capture(mob, "olhos", poseStack.last().pose());
```

Exemplo completo: receita 27 (`docs/ai/receitas/27-chefe-sentinela.md`, `SentinelaEclipse.java`).

#### API pública nova (só adições; `checkApiDocs` com Javadoc em todos os membros)

| Tipo | Membros |
|---|---|
| `Boss` | `builder(id)`; `Builder.bar`, `phase(nome, setup)`, `phase(nome)`, `transition(de, para, gatilho)`, `transition(de, para, gatilho, sequência)`, `minDwell`; `Bar` (`of`, `color`, `overlay`, `segments`, `style`, `range`, `vanillaFlags`, `SEGMENTED`); `BarColor`, `BarOverlay`; `Trigger` (`afterTicks`, `healthBelow`, `healthAbove`, `signal`, `hurt`, `death`, `when`); `PhaseBuilder` (`enter`, `exit`, `sustain`, `every`, `worldEvent`, `invulnerable`, `label`, `color`, `onEnter`, `onExit`, `onHurt`); `Phase`, `Periodic`, `Transition`; `Action`, `HurtAction`, `Context` (`entity`, `level`, `handle`, `phase`, `phaseTicks`, `start(efeito)`, `start(efeito, placement)`) |
| `Bosses` | `define`, `definition`, `attach`, `get`, `isBoss`, `active`; `Handle` (`id`, `entity`, `phase`, `phaseTicks`, `locked`, `alive`, `signal`, `phase(nome)`, `detach`) |
| `RigAnchors` | `define`, `spec`, `approximate(entidade, nome[, partial])`; `Spec.body/head`, `Frame`, `Pose` (`at`, `left`) |
| `Point` | `socket(nome, direita, cima, frente)`, `socketAim(nome, alcance)`, `socket()`; `Source.ANCHOR_SOCKET`, `ANCHOR_SOCKET_AIM`, `Source.socket()` |
| `Effects` | `anchorSocket(id, nome)` |
| `EffectSource` | `boss(entidade)`, `boss(uuid)`, `bossController()` |
| `client.AnchorCapture` | `capture(entidade, nome, matriz[, frente, cima])`, `capturePart(entidade, nome, poseStack, partes...)`, `wanted`, `provider`, `resolve`; `VANILLA_FORWARD`, `VANILLA_UP`; `Provider` |
| `client.BossBars` | `style(id, renderer)`, `style(id)`; `View`, `Renderer` |

#### Diferenças em relação ao plano

- **Sinais esperam o `minDwell`.** No plano, um sinal valia só no tick seguinte. O `testeJogo` mostrou que um sinal enviado
  logo depois de uma troca de fase era perdido durante a permanência mínima. Agora o sinal espera até as regras serem
  avaliadas de fato (`BossMachine.Step.evaluated`) e é descartado depois disso, quando a fase muda ou durante uma
  sequência; continua sem disparar transições muito tempo depois.
- **Evento de fase em `AREA`** é uma instância comum na posição do chefe com a fonte do controlador (conta em
  `maxPerBoss`); `DIMENSION` e `SERVER` usam `WorldEvents.start` como antes.
- **Sequência recusada** (limite cheio): a fase muda no tick seguinte, sem travar.
- **Retomada** (entidade carregada de novo): reinicia o `sustain` e o evento de fase da fase atual; efeitos de entrada e
  `onEnter` não tocam de novo.
- **Removida por `DISCARDED` ou `KILLED`** encerra o controlador e apaga o estado; **descarregada ou trocando de
  dimensão** encerra só o visual e mantém o estado salvo na entidade.
- **F7:** linha "Chefes: N barras (N personalizadas) · Anchors: capturados, carregados, provider, estáticos".
- **Revisão pré-release:** o controlador só avança (tempo da fase, regras, ações periódicas, estado salvo) nos ticks em
  que o jogo processa a entidade: chunk carregado na borda da visão (entidades no mundo, mas paradas) ou `/tick freeze`
  não contam, como o descarregamento. A barra continua acompanhando vida e alcance. Rótulo de fase e id de estilo
  acima de 256 caracteres são recusados na definição (o `boss_v1` não os carregaria).

#### Configuração

| Lado | Chave | Padrão | Faixa |
|---|---|---|---|
| Servidor | `limits.maxPerBoss` | 8 | 1..32 |
| Servidor | `bosses.bossMaxActive` | 16 | 1..64 |
| Cliente | `bossBar.scale` | 1 | 0,5..2 |
| Cliente | `bossBar.highContrast` | false | |
| Cliente | `bossBar.phaseLabels` | true | |
| Cliente | `bossBar.forceVanilla` | false | |

#### Rede

Canal novo `boss_v1` (`BossSync`): id da barra vanilla, estilo, cor e divisões da fase, chave do rótulo, até 16 marcas,
fase, tick de início da fase, vulnerabilidade; ou só a remoção (17 bytes). Enviado no attach, em cada troca de fase e a
cada jogador que passa a ver a barra (revisão a cada 10 ticks: alcance, dimensão, entrada tardia); nunca por tick. O
progresso vai pela barra vanilla, só quando muda 0,5% (ou depois de 5 ticks). `event_v2` não mudou.

#### Desempenho

- Servidor: um passo da máquina por chefe por tick (O(transições)); predicados só no intervalo; gravação do estado na
  entidade (um record) por tick; revisão de quem vê a barra a cada 10 ticks.
- Cliente: anchors só para os `Point` usados por instâncias ativas, um mapa por quadro; captura = cópia de uma matriz, só
  para anchors pedidos nos últimos 120 quadros; a barra personalizada são retângulos e texto, sem textura nem passe.
- Nenhum orçamento novo de passes: feixes e luzes continuam nos tetos atuais. Custo em GPU física não foi medido.

### 8. Guia do modder (revisão pré-release)

Tudo abaixo existe no JAR 0.13.0 (conferido contra `docs/ai/API-REFERENCIA.md`). Exemplo completo e testado: receita
27 (`SentinelaEclipse.java`). Onde algo **não** foi testado, está dito.

**1. Definir um boss.** `Boss.builder(id)` com pelo menos uma fase; `Bosses.define(boss)` no construtor comum do mod
(os dois lados). A primeira fase declarada é a inicial. Nomes de fase e de sinal: `[a-z0-9_]`, até 64 caracteres;
até 32 fases e 64 transições. Erros de definição lançam `IllegalArgumentException` ao montar (`phase`, `transition`,
`build`), no carregamento do mod, nunca no meio da luta.

**2. Anexar a uma entidade existente.** No servidor, na thread do servidor, com a entidade já no mundo:
`Bosses.attach(entidade, id)` devolve um `Bosses.Handle` ou `Optional.empty()` (jogador, entidade morta ou removida,
outro chefe já anexado à mesma entidade, `bossMaxActive` cheio). O motor nunca cria a entidade nem anexa sozinho; a
entidade continua do addon (IA, atributos, modelo, spawn, loot). Ao recarregar o chunk ou reiniciar o servidor, o
controlador volta sozinho a partir do estado salvo na entidade — não chame `attach` de novo para isso (chamar devolve
o mesmo handle se ele já voltou; antes de voltar, `attach` começaria do zero). **Um `Handle` vale para um objeto de
entidade carregado:** depois de o chunk descarregar (ou de a entidade trocar de dimensão), `handle.alive()` fica
`false` e o controlador retomado tem outro handle. Não guarde handles entre descarregamentos: pegue o atual com
`Bosses.get(entidade)` (por exemplo achando a entidade pela UUID).

**3. Fases.** `.phase(nome, p -> p.enter(..).exit(..).sustain(..).every(n, ctx -> ..).worldEvent(efeito, escopo)
.invulnerable().label(chave).color(cor).onEnter(..).onExit(..).onHurt(..))` e transições
`.transition(de, para, Boss.Trigger.afterTicks/healthBelow/healthAbove/signal/hurt/death/when)`; `Boss.ANY` como
origem vale para todas as fases. Regras avaliadas na ordem declarada, no máximo uma transição por tick, depois de
`minDwell` (padrão 20) — a morte não espera. Uma sequência: `.transition(de, para, gatilho, efeito)` toca o efeito e
trava a máquina até ele acabar. O addon conversa com a máquina por `handle.signal(nome)` (o sinal espera o `minDwell`
e é descartado depois de avaliado) e força uma fase com `handle.phase(nome)`.

**4. Iniciar e encerrar efeitos.** Efeitos de `enter` tocam na entrada; `exit` na saída; `sustain` começa na entrada e
recebe `release()` na saída (use uma Timeline com `sustain`, receita 6). Dentro de callbacks, `ctx.start(efeito)` (preso
ao corpo do chefe) ou `ctx.start(efeito, placement)`; os dois já marcam a fonte `EffectSource.boss`. Fora de callbacks,
`Effects.start(..., Placement.on(mob).withSource(EffectSource.boss(mob)))`. Todo início pode ser recusado
(`Optional.empty()`): trate como "não tocou".

**5. BossBar.** `.bar(Boss.Bar.of(nome).color(..).overlay(..).segments(true).range(blocos).vanillaFlags(escurecer,
música, névoa))`. Sem `bar(...)`, não há barra. `segments(true)` marca os limiares de `healthBelow` e escolhe o estilo
`calamidade_awakening:segmented`; um estilo próprio é registrado no cliente com `BossBars.style(id, renderer)` e
escolhido com `Bar.style(id)`. O jogador pode forçar a barra vanilla, mudar escala e contraste (config de cliente
`bossBar`). Rótulo da fase: chave de tradução de até 256 caracteres.

**6. Rig Anchors.** `RigAnchors.define(tipo, nome, RigAnchors.Spec.head(direita, cima, frente))` (ou `Spec.body`)
no construtor comum: é a pose estática, usada no servidor e como plano B no cliente. Captura real (opcional, cliente):
chame `AnchorCapture.capture(entidade, nome, poseStack.last().pose())` no render, só quando
`AnchorCapture.wanted(entidade, nome)`; ou registre `AnchorCapture.provider(tipo, provider)`.

**7. Modelo vanilla.** Uma `RenderLayer` sem desenho (adicionada em `EntityRenderersEvent.AddLayers`) aplica a cadeia
de partes e captura — é o que a receita 27 faz com o golem (`root`, `head`, deslocamento até os olhos). Alternativa:
`AnchorCapture.capturePart(entidade, nome, poseStack, partes...)`. Os eixos padrão são os do modelo vanilla
(`VANILLA_FORWARD` = −Z, `VANILLA_UP` = −Y).

**8. GeckoLib (opcional, no addon).** O Calamidade não depende do GeckoLib e não deve passar a depender. Num addon que
já usa GeckoLib, a captura fica no renderizador do próprio addon: por exemplo num `GeoRenderLayer` que, para o osso
desejado, chama `AnchorCapture.capture(entidade, "boca", poseStack.last().pose(), frente, cima)` com a pose do osso já
aplicada e os eixos **do modelo do addon** (podem ser diferentes dos do vanilla; o padrão de `capture` sem eixos é o
vanilla). Os nomes dos métodos do GeckoLib (por exemplo `renderForBone`) mudam entre versões: confira com javap na
versão que o addon usa. **Não testado com um mod GeckoLib real**: valide no F7 (linha de anchors: "captured") e
vendo o feixe sair do osso; se a frente sair invertida, troque os eixos.

**9. Feixes a partir de um anchor.** `Effects.beams(id, Beam.builder(Point.socket("olhos", 0, 0, .15),
Point.socketAim("olhos", 32)).build())`: começa no anchor e vai até o primeiro bloco na frente dele (no cliente). Para a
instância inteira seguir o anchor: `Effects.anchorSocket(id, "olhos")`. **Dano e colisão nunca usam a pose do
cliente**: no cue do servidor, use `RigAnchors.approximate(entidade, nome)` (receita 27, `acertar`).

**10. WorldEvents durante fases.** `p.worldEvent(efeito, WorldEvents.Scope.AREA|DIMENSION|SERVER)`: começa na entrada
da fase e é solto na saída, na morte (pela fase de morte), no `detach`, quando o controlador é removido por falhas e
quando a entidade é descarregada (volta ao recarregar). `AREA` é uma instância comum na posição do chefe e conta em
`maxPerBoss`; `DIMENSION`/`SERVER` usam `WorldEvents.start` (não persistentes) e obedecem ao limite de eventos globais
— se já houver um evento do mesmo efeito ativo (de outro chefe, por exemplo), a fase segue sem o evento. Prefira `AREA`.

**11. `maxPerBoss`.** Só vale para inícios com `EffectSource.boss(entidade)` de uma entidade com controlador anexado:
até `maxPerBoss` (padrão 8, 1..32) instâncias vivas da entidade, contando juntas as comuns e as marcadas. Mobs sem
controlador ficam em `maxPerEntity` (4) mesmo com a marca. O total de 64 e a reserva de jogadores continuam valendo.
Some o que a fase mantém vivo ao mesmo tempo (sustain + evento `AREA` + efeitos de entrada + periódicos ainda vivos)
e mantenha abaixo de 8.

**12. Terreno.** Só pela Terrain API (`Effects.terrain`), com as regras e o desfazer do servidor; nunca
`level.setBlock` em massa num cue. Faça como a receita 27: cratera pequena, uma vez por fase (não em ataques
periódicos), de preferência desligada por padrão no addon.

**13. Limpar.** `handle.detach()` solta sustain, evento de fase e sequência, remove a barra e apaga o estado salvo.
Morte (`KILLED`) e `discard()` fazem o mesmo sozinhos quando a entidade sai do mundo. Descarregar o chunk ou trocar
de dimensão só solta o visual e mantém o estado. Um callback que lança exceção 3 vezes seguidas remove o controlador
(com `ERROR` no log). Para a luta acabar com tudo limpo, declare `transition(Boss.ANY, "morte", Trigger.death())`: a
saída da fase anterior solta o que ela mantinha no mesmo tick.

**14. Servidor × cliente.** Servidor (autoritativo): máquina de fases, gatilhos, dano e invulnerabilidade, efeitos,
barra vanilla, `boss_v1`, `RigAnchors.approximate`, estado salvo. O controlador só avança nos ticks em que o jogo
processa a entidade. Cliente (só visual): estilo da barra, fantasma de dano, clarão, rótulo, captura de anchors e
providers (`api.v1.client`, nunca carregadas no servidor dedicado). Servidor e clientes precisam do Calamidade 0.13.0
(canal `boss_v1`).

#### Limites conhecidos e o que não foi validado

| Item | Estado |
|---|---|
| Lógica de fases, limites, persistência, barra e anchors | testes automatizados (`BossCheck`, `testeJogo`, `testeChefe`) |
| Dois jogadores reais (entrada tardia, alcance, troca de dimensão, logout) | **não testado manualmente**; a lógica de alcance foi testada com um jogador |
| Mod real com GeckoLib | **não testado**; só a arquitetura (captura no renderizador do addon) |
| GPU física, shaderpacks (Iris/Oculus), Sodium/Embeddium e outros renderizadores | **não testado**; nenhuma compatibilidade afirmada |
| Mesmo efeito de evento global em dois chefes ao mesmo tempo | o segundo fica sem o evento (limite de um evento por efeito) |
| Chefe que troca de dimensão (portal, `tp` entre dimensões) | revisão estática (NeoForge 21.1.267): o estado vai com a entidade (`restoreFrom` copia o attachment); a cópia antiga sai com `CHANGED_DIMENSION`; ao entrar a nova, o controlador antigo é encerrado (sustain, evento de fase e sequência soltos, barra removida para quem via) e um novo é retomado na nova dimensão, só para jogadores dela. Sequência em andamento termina na chegada. Handle antigo deixa de valer. **Sem teste automatizado** (roteiro manual: TESTE-REAL.md, caso 109) |
| Jogador que troca de dimensão ou renasce | a barra é revista a cada 10 ticks: no outro mundo ela pode continuar visível (e receber atualização de progresso) por até 0,5 s antes de sumir; ao renascer perto, pode faltar por até 0,5 s. Limitação conhecida, não bloqueante |

<a id="cap26"></a>

## 26. Arquitetura do motor

```mermaid
flowchart TD
    A["Habilidade registrada"] --> B["Servidor: StageEvent"]
    B --> C["StageScene: timeline"]
    C --> D["FrameCoordinator: orçamento"]
    D --> E["MeshRenderer: geometria"]
    D --> F["RimuStageBackend: volumes"]
    B --> G["StageFilms: câmera"]
    B --> I["Servidor: cues de gameplay"]
    E --> H["Composição final"]
    F --> H
    G --> H
```

### Um conjunto de definições

VisualKind mantém um catálogo imutável de definições após a inicialização. Cada habilidade possui ID numérico estável, nome de recursos, título, cor, duração, raio, estilo de geometria, material de volume e opções de cinema e cena orbital. AwakeningSkills cria os itens do menu a partir do mesmo catálogo. O cliente e servidor devem usar a mesma versão.

### Servidor e rede

StageNetwork usa a API pública NetApi da RimuLib. CastRequest contém a chave com namespace da habilidade (por exemplo, `calamidade_awakening:prism`). O servidor valida esse ID, jogador, recarga (por jogador e por habilidade, em Cooldowns) e limite de sequências, calcula a origem com AimApi e emite StageEvent. A cada tick, antes de remover instâncias vencidas, o servidor executa os cues de gameplay agendados no relógio de cada instância.

| Campo | Finalidade |
|---|---|
| visual | Chave com namespace no pacote, convertida em ID local ao receber |
| order | Identidade e ordenação da sequência |
| tick | Relógio de início |
| caster | Identidade do jogador |
| dimension | Dimensão autoritativa |
| center | Centro mundial |
| seed | Aleatoriedade reproduzível |

O servidor mantém até 64 sequências ativas. Envia ao conjurador e observadores dentro do alcance da definição (128 blocos nos efeitos internos, 16 a 1024 nos de addons), inclusive quem entra durante a execução. O cliente deduplica por order, descarta eventos expirados e verifica a dimensão. Ele calcula progresso a partir do relógio de mundo, produzindo a mesma fase sem pacotes por quadro.

Desde a 0.7.0, um efeito de addon pode ter uma Timeline (TIMELINE-0.7.md). Servidor e cliente convertem a idade real em idade local com a mesma função pura (`Timeline.localAge`); cues, progresso, opacidade, acento de impacto e camadas de addon usam a idade local. Com sustain, a instância repete o trecho em loop e não expira pela duração. `Handle.release()` grava no servidor a idade de liberação, que vai aos clientes no pacote `release` (ReleaseEffect), também logo depois do StageEvent para quem entra mais tarde. A instância expira quando a saída termina. Os canais são event (event_v2 desde a 0.10.0), end_effect, release e request_v2; cliente e servidor precisam estar na mesma versão.

Desde a 0.8.0, um efeito de addon pode ter uma Atmosphere (ATMOSFERA-0.8.md), registrada nos dois lados como a Timeline e sem tráfego de rede. A cada quadro, `StageScene.atmospheres` resolve a atmosfera de toda instância ativa (sem frustum nem orçamento) na idade local, com peso pelo envelope e um fade no fim do alcance; `AtmosphereFrame` mistura as duas de maior peso, aplica a acessibilidade, alimenta os eventos de névoa do NeoForge (`ComputeFogColor` e `RenderFog`) e enfileira o passe `atmosphere` depois dos passes de efeito, fora do orçamento de addons. O shader do passe usa a biblioteca `calamidade_fx.glsl`, incluída pela RimuLib.

Desde a 0.9.0, a seleção (`FrameBudget.select`) põe as instâncias HERO na frente (no máximo 2, as mais próximas) e preenche o resto pelas NORMAL como antes; o orçamento de passes (`PassBudget`) tem dois montantes, comum e HERO. Efeitos de addon podem ter feixes (`Beam`) e luzes (`Light`), registrados nos dois lados e sem rede. A cada quadro, `BeamFrame` e `LightFrame` percorrem os efeitos desenhados em ordem de prioridade, resolvem os `Point` em `StageScene.point` (centro, mundo, âncora, conjurador, olhos ou mira, com um raio de mira por entidade e alcance), amostram as trilhas, aplicam o teto do quadro (`EnginePasses.cap`) e enviam os dados numa textura RGBA32F (`DataTexture`, ligada por `Uniforms.glTexture`). `RimuStageBackend` paga os dois passes (`EnginePasses.pay`: HERO se um HERO os usa, senão comum) antes dos passes de addon e os enfileira nesta ordem: `lights`, `awakening_field`, cartões e `post.pass`, `beams`, `atmosphere`. O passe de luzes recebe a névoa de terreno que o jogo usou no quadro (`ViewportEvent.RenderFog`, registrada depois de todos os ouvintes).

Desde a 0.10.0, uma instância tem orientação e fonte. `Placement` (ou as sobrecargas de `Effects.start`/`follow`) vira um `StageNetwork.Spawn` com posição ou âncora, yaw, pitch, a opção de seguir o corpo, a fonte (`EffectSource`), a recarga e o bloco vinculado. Antes de criar a instância, o servidor confere a recarga por fonte e efeito (`Cooldowns`, agora com chaves de qualquer fonte) e a admissão (`SourceLimits.admit`: total de 64, vagas reservadas para jogadores e limite por fonte, lidos de `ServerConfig`); recusas devolvem `Optional.empty()` e são contadas para o `/calamidade status`. O pacote de início passou a ser `event_v2`, com yaw, pitch, a opção de seguir o corpo e o tipo da fonte. O referencial é um `Basis` puro (eixos locais do Minecraft: x à esquerda, y para cima, z para a frente; identidade com yaw e pitch 0): o servidor o usa no centro das instâncias presas e no `Context` dos cues (com `yBodyRot` da âncora quando segue o corpo), e o cliente o calcula a cada quadro em `StageScene.basis` (com `Mth.rotLerp` de `yBodyRotO` e `yBodyRot`, como o renderizador), guarda-o no `Sample` e gira com ele os pontos do centro e os deslocamentos de trilha de feixes e luzes. Uma instância vinculada a uma block entity termina quando `BlockEntity.isRemoved()` (bloco quebrado ou trocado, chunk descarregado). Os gatilhos de `EffectTriggers` só montam `Placement`s; o de bloco decide com a máquina de estados pura `TriggerLogic`.

Desde a 0.11.0, um efeito pode ter edições de terreno (TERRENO-0.11.md). `Effects.terrain` registra `TerrainEdit`s nos dois lados e um cue do motor no marcador de cada uma. No servidor, `TerrainWorks.started` (chamado por `StageNetwork.start` antes do primeiro despacho) aplica as regras da config (`ServerConfig.terrain()`), carrega a estrutura e manda o `TerrainPlanner` (puro: forma, origem, orientação, seed) para uma thread de trabalho; quando o plano fica pronto, confere o volume, dispara o `TerrainEditEvent` e, desde a 0.11.1, chama o `TerrainGuard` (borda do mundo, proteção de spawn, modo de jogo do jogador e uma `Explosion` sintética nunca executada pelos `ExplosionEvent.Start` e `Detonate` do NeoForge), que devolve um bit por entrada do plano. O cue do marcador cria um `TerrainJob.Commit`, que `TerrainWorks.tick` (depois dos cues, no mesmo tick) avança com o orçamento de blocos por tick: o `TerrainWriter` escreve direto nas `LevelChunkSection` e, no fim de cada lote, reenvia cada seção alterada num `ClientboundSectionBlocksUpdatePacket` (desde a 0.11.1, seguido dos dados de cada block entity nova). Desde a 0.11.1, depois da última escrita, o `TerrainBorder` dá aos blocos logo fora da área escrita `updateShape`, `neighborChanged` e tick de fluido, uma vez, no mesmo orçamento. O commit guarda um `TerrainSnapshot` (índices e IDs de estado antes e depois) para `TerrainJob.Undo`. O estado de cada edição vai aos clientes pelo canal `terrain_v1` (`TerrainSync`: comitida, recusada, blocos do dublê de estrutura), uma vez por mudança e logo depois do StageEvent para quem chega depois. No cliente, `TerrainClient` guarda esses estados e prevê o commit no marcador; `TerrainFrame` monta o passe `terrain` (zonas quentes calculadas no shader pela mesma forma e seed, dublês esféricos) e as luzes do calor, pagos antes do passe de luzes; `TerrainMeshes` desenha a malha em cache das estruturas que caem em `RenderLevelStageEvent.AFTER_TRANSLUCENT_BLOCKS`.

### Cliente e orçamento

StageScene mantém até 96 sequências residentes. Para cada quadro, FrameBudget calcula prioridade baseada em distância e intensidade. FrameCoordinator gera uma seleção que GeometryEffects e RimuStageBackend compartilham.

Os limites de Quality controlam número de efeitos, número de volumes, passos do shader, vértices, segmentos por primitiva e partículas por efeito. O orçamento de vértices é dividido entre efeitos de geometria no quadro. Efeitos distantes usam menos segmentos e partículas. A seleção testa os limites do efeito contra os planos do frustum antes de priorizar os candidatos. RenderFrameEvent.Pre e mudanças de estado invalidam a seleção para o próximo quadro.

### Geometria

MeshRenderer conecta a geometria a AFTER_PARTICLES. O renderer emite triângulos com posições relativas à câmera, usa teste de profundidade e blend aditivo, e salva/restaura os estados gráficos que altera. Um buffer é compartilhado pelos efeitos selecionados. O material energy é registrado pelo RegisterShadersEvent.

Mesh fornece triangles, quad, ring, billboard, ribbon, beam e sphere. Anéis, feixes e esferas reduzem a subdivisão antes de emitir os vértices. Se a forma mínima não couber, ela é omitida. GeometryEffects compõe essas primitivas com envelopes, rotação e amostragem determinística.

### Volumes, lente e cena orbital

RimuStageBackend registra uma única camada via FxApi. Não cria outro RenderTarget. Quando há volumes relevantes ou uma cena orbital, envia um passe com os parâmetros de até quatro marcas e número de passos do perfil.

O shader `assets/calamidade_awakening/shaders/fx/awakening_field.fsh` usa o ambiente da RimuLib:

- imagem e profundidade da cena;
- raio por pixel e reconstrução da posição;
- projeção de centro do efeito;
- interseção raio-esfera, limites de amostragem por profundidade;
- quatro materiais (cristal, véu refrativo, lente, nebulosa);
- composição de emissividade, deslocamento, aberração cromática e núcleo escuro;
- cena orbital procedural opcional com planeta, estrelas e nuvens.

Amostras volumétricas só são executadas para raios que atravessam o volume e segmento visível. Quando não há volumes nem cena, não há passe de campo. A camada pode contribuir ao bloom compartilhado quando só há geometria, e ao flash e tremor na fase de liberação, com atenuação por distância.

### Câmera

StageFilms utiliza FilmApi.follow, cut, sweep e play. As tomadas são calculadas com base no raio e duração da definição. Somente o conjurador local recebe a cinematográfica automática. O skip da RimuLib e a tecla O cancelam a câmera. A cena espacial usa FilmApi.weight e time, portanto sua contribuição termina quando a tomada perde controle da câmera.

### Dependência e recursos

A versão de referência usa RimuLib 1.3.0, NeoForge 21.1.267 e JDK 21. A RimuLib é instalada separadamente; a API pública é descrita em [docs.rimuru.cyou](https://docs.rimuru.cyou/rimulib/).

### Atlas Estelar

Desde a 0.11.2, `client/holo/AtlasWorld` guarda a âncora (olhos e yaw na abertura) e desenha placas paradas no mundo: conteúdo em framebuffers por placa, passada 3D no AFTER_LEVEL com a câmera real, mira e clique pelas mesmas matrizes e dono da entrada decidido no aperto (`api/holo/HoloInputArbiter`). O clique num cartão envia CastRequest para o mesmo caminho de validação das teclas de habilidade; o servidor mantém o controle da recarga e da execução. Cada cliente vê seu próprio Atlas. Detalhes em ATLAS-0.11.2.md.

### Horizon Core na 0.2.0

A sequência usa 200 ticks do evento do servidor. Durante a formação, quatro fitas espirais convergem para o centro. A compressão fecha as fitas e o volume em torno de uma fenda. A ruptura começa no tick 120. O filme segura o enquadramento durante a ruptura e recua a partir do tick 150. A tecla O libera a câmera e os demais clientes continuam vendo o efeito.

O shader reconstrói a posição da superfície visível e calcula a distância tridimensional ao ponto de impacto. A borda branca e o rastro violeta chegam mais tarde a superfícies elevadas. A onda descreve uma expansão esférica sobre as superfícies visíveis. Uma simulação de propagação por blocos conectados teria outro comportamento em túneis e atrás de paredes. O sinal é composto no passe existente.

Quatro sons posicionais originais são agendados nos ticks 4, 69, 120 e 145. Um cliente que entra tarde só ouve os próximos sinais. O índice temporal do cliente reinicia na troca de mundo.

O Atlas interpola coordenadas locais na abertura e usa a mesma função de posição no desenho e no teste do clique. Uma seleção válida envia o pedido imediatamente. O cartão marca a escolha brevemente e o servidor decide a execução.

### Diagnóstico (0.5.0)

PerfOverlay (tecla F7) mostra o renderizador OpenGL, FPS, mediana e percentil 95 dos últimos 240 quadros, perfil de qualidade, sequências residentes, efeitos e volumes desenhados, vértices emitidos e passes de pós-processamento. Os renderizadores escrevem os contadores durante o quadro e o painel publica os valores no início do quadro seguinte, então ele sempre mostra o último quadro completo. `/calamidade_client record <segundos>` grava os mesmos dados por quadro em `calamidade_bench/frames-*.csv` na pasta do jogo. No servidor, `/calamidade bench <n> [efeito]` cria uma carga reproduzível e `/calamidade status` informa as instâncias ativas. O roteiro de uso está em [TESTE-REAL.md](TESTE-REAL.md).

<a id="cap27"></a>

## 27. Criar habilidades dentro do motor

Para publicar uma habilidade em um JAR separado, use o [tutorial de criação de addons 0.4](ADDONS-0.4.md).

### Nova definição

Abra `src/main/java/dev/calamidade_awakening/api/VisualKind.java`. Cada definição associa uma habilidade a materiais e geometria. Exemplo de uma habilidade original adicional:

```java
public static final VisualKind HALO = register(
    5, "halo", "Ascending Halo", 0xFFFFCB85,
    120, 8,
    Geometry.ORBIT, Volume.VEIL,
    false, false
);
```

Registre definições antes de AwakeningSkills selar o catálogo. IDs e chaves são únicos; após remover uma habilidade, evite reutilizar seu ID. O registro é gerado no cliente e servidor a partir das mesmas definições. A nova habilidade terá um atalho configurável e aparecerá no menu ao segurar Foco Awakening.

Adicione traduções em assets/calamidade_awakening/lang e card PNG 64×32 em assets/calamidade_awakening/textures/gui/sprites/skill/focus/halo.png.

### Estilos reutilizáveis

| Geometria | Resultado |
|---|---|
| NONE | Sem lote de geometria para aquela habilidade |
| PRISM | Anéis, partículas, núcleo e feixe |
| RINGS | Anéis e partículas |
| ORBIT | Anéis inclinados, trilhas, feixe, ondas |
| NEXUS | Quatro lâminas curvas, fenda e frente de ruptura no Horizon Core |

| Material | Resultado |
|---|---|
| NONE | Sem passe volumétrico para aquela habilidade |
| CRYSTAL | Volume de cristal e malha |
| VEIL | Aro deformado com deslocamento tangencial |
| LENS | Lente radial, núcleo escuro e aberração |
| NEBULA | Campo comprimido com lente, luz na superfície e rastro da onda |

### Criar geometria própria

Adicione um estilo ao enum Geometry e sua composição em GeometryEffects. Use Mesh para emitir as primitivas, o centro e progresso de StageScene.Sample, e o perfil de qualidade. Não acesse diretamente o framebuffer nessa camada.

Exemplo de três anéis horizontais:

```java
for (int i = 0; i < 3 && frame.mesh().remaining() >= 12; i++) {
    double radius = 1 + i * 1.5 + sample.progress() * 5;
    frame.mesh().ring(sample.event().center(), new Vec3(1, 0, 0),
        new Vec3(0, 0, 1), radius, .2, quality.segments,
        new Color(.4f, .8f, 1f, sample.opacity()));
}
```

### Material volumétrico próprio

Adicione um modo de shader estável ao enum Volume e implemente uma função de densidade em awakening_field.fsh. A função recebe a posição normalizada dentro do volume, progressão da habilidade e seed. O passe já cuida da interseção, orçamento de passos, oclusão por profundidade e composição. Mantenha a densidade não negativa.

Exemplo conceitual de concha luminosa:

```glsl
float shell = exp(-abs(length(q) - 0.6) * 20.0);
float density = shell * (0.55 + 0.45 * sin(phase * 12.0 + q.y * 8.0));
```

### Sequência cinematográfica

Marque film=true para criar uma tomada local. orbital=true ativa a transição procedural por envelope durante uma parte da sequência. Use StageFilms para personalizar os planos futuros, mantendo um único diretor e cancelamento.

### Testes

O task Gradle checkBudget valida a seleção, a estabilidade em empates, as quantidades máximas, a integridade do catálogo, a recarga por habilidade e o agendamento de cues. Para cada nova habilidade, confirme o descarte após duração, render em outra dimensão, qualidade baixa e efeitos simultâneos.

### Publicar um efeito em outro mod

Para consumidores da 0.3.x, comece pelo [guia da API pública](API-0.3.md) e pelo projeto Gradle em examples/vfx-sample. As instruções anteriores desta página descrevem alterações internas do motor. Um consumidor pode manter a definição, a partícula e o som em seu próprio namespace.

Ao documentar uma nova camada, inclua o registro completo, o evento que a inicia, as unidades e os limites dos parâmetros, o comportamento para observadores e um comando para reproduzir o resultado. Para eventos luminosos, descreva também o resultado com a redução de clarões ligada. Faça o exemplo compilar contra o JAR que será distribuído.

<a id="cap28"></a>

## 28. Testes em GPU real e multiplayer

Até a 0.4.0, toda a validação gráfica usou Mesa llvmpipe (renderização por software) com servidor integrado. Este roteiro cobre o que faltava: desempenho em placa de vídeo física e sincronização entre dois clientes. Ele usa as ferramentas da 0.5.0 e leva cerca de 40 minutos.

### Ferramentas

| Ferramenta | Onde | Uso |
|---|---|---|
| F7 | Cliente | Painel com GPU, FPS, mediana e p95 do tempo de quadro, perfil, eventos residentes e desenhados, volumes, vértices e passes; desde a 0.9, protagonistas (HERO) e passes que usaram, feixes e luzes desenhados e qual orçamento pagou cada passe. |
| `/calamidade_client record <s>` | Cliente | Grava cada quadro em `calamidade_bench/frames-AAAAMMDD-HHMMSS.csv` e mostra mediana e p95 no chat. Até 300 s. |
| `/calamidade bench <n> [efeito]` | Servidor (permissão 2) | Cria n instâncias (1 a 64) num arco 14 blocos à frente do jogador, sem câmera. Padrão: `calamidade_awakening:nexus`. Desde a 0.10 a fonte é SCRIPT: com a reserva padrão para jogadores, chega a 48 (`playerReserve = 0` na config do servidor libera as 64). |
| `/calamidade bench stop` | Servidor | Encerra as instâncias do benchmark. |
| `/calamidade status` | Servidor | Instâncias ativas no servidor (limite 64); desde a 0.10, por tipo de fonte, os limites da config do servidor e as recusas. |

### Parte 1 — desempenho em GPU física

**Preparação.** Mundo plano novo, criativo, sem outros mods de renderização. Janela 1920 × 1080 (repita depois em 1440p se tiver monitor). Gráficos Fancy, distância de renderização 12, limite de FPS em "Ilimitado" e VSync desligado. Pressione F7 e confira que a linha GPU mostra a sua placa (por exemplo, NVIDIA ou AMD), não "llvmpipe" nem "Microsoft Basic Render".

**Medição.** Para cada perfil (F8 alterna LOW, BALANCED, HIGH) e para cada carga 0, 1, 3, 6 e 12:

1. Fique parado, olhando para a frente, no mesmo lugar em todas as rodadas.
2. Rode `/calamidade bench <n>` (pule para a carga 0).
3. Logo em seguida, rode `/calamidade_client record 8`. O Núcleo do Horizonte dura 10 s, então 8 s cobrem formação, ruptura e eco.
4. Anote mediana e p95 do chat. O CSV fica salvo para análise.
5. `/calamidade bench stop` e espere 2 s antes da próxima rodada.

São 15 rodadas. Repita a carga 6 com `calamidade_awakening:prism` e com `vfxsample:signal` para comparar geometria pura, volume e shader de addon.

**Como ler.** O orçamento de qualidade limita os efeitos desenhados (3/6/12) e os volumes (1/2/4). Com 12 instâncias em BALANCED, a coluna "desenhados" deve parar em 6 e "volumes" em 2. Se o p95 subir muito acima da mediana (mais de 2×), há travadas e não só custo médio. Isso costuma vir de compilação de shader no primeiro uso; repita a rodada para confirmar.

**Variações.** Repita BALANCED com 6 instâncias em Fast e Fabulous, e com Sodium/Embeddium e Iris/Oculus se o seu público usa esses mods. Anote se algum efeito desaparece ou fica com cor errada.

### Parte 2 — dois clientes em servidor dedicado

**Preparação.** Servidor dedicado NeoForge 21.1.267 (ou 21.1.265) com RimuLib, Calamidade 0.10.0 e o vfx-sample 1.7.0, os mesmos JARs nos dois clientes (a 0.10.0 trocou o pacote de início por `event_v2`; use a mesma versão nos dois lados). Para testar sozinho no mesmo PC, use `./gradlew runServer` (ou o instalador de servidor do NeoForge), defina `online-mode=false` em `server.properties` **apenas para este teste local** e abra dois clientes com nomes diferentes: por exemplo, `./gradlew runClient` e uma instância do seu launcher com os mesmos mods. Dê permissão aos dois com `/op`. Chame os jogadores de A (conjura) e B (observa).

| # | Ação | Resultado esperado |
|---|---|---|
| 1 | A conjura o Núcleo do Horizonte com Y; B está a 20 blocos, olhando. | B vê o efeito inteiro, na mesma posição, e ouve os quatro sons. Só A recebe a câmera. |
| 2 | B se afasta a mais de 128 blocos durante o efeito e volta antes do fim. | Ao sair, o efeito some para B; ao voltar, reaparece na fase correta, não do começo. |
| 3 | A conjura; B entra no servidor no meio da execução e vai até o local. | B vê o efeito a partir da fase atual. Não recebe câmera. |
| 4 | A usa `/vfxsample follow` e anda; B observa em F5. | O sinal acompanha A sem atraso perceptível nos dois clientes. |
| 5 | A usa `/vfxsample follow`; durante o efeito, A atravessa um portal do Nether. | O efeito termina para B e não aparece na nova dimensão de A. |
| 6 | A conjura o Sinal de Maré pelo Atlas perto de três mobs e de B. | No impacto (2 s), os mobs e B (com `pvp=true`, o padrão) levam dano leve e são empurrados para longe do centro; A não. Os dois clientes veem o empurrão no mesmo momento do impact frame. |
| 7 | Sem o Focus na mão, A conjura o Núcleo do Horizonte com Y e, logo depois, o Pulso Prismático com K. | O Pulso sai normalmente (recarga por habilidade). Uma segunda tentativa de Núcleo durante os 10 s é recusada. |
| 8 | B conjura enquanto A está em recarga. | B conjura normalmente; a recarga é de cada jogador. |
| 9 | `/calamidade bench 64` e depois A tenta conjurar. | Desde a 0.10: o bench para em 48 (fonte SCRIPT; 16 vagas reservadas para jogadores) e A conjura normalmente. Com `playerReserve = 0` na config do servidor, `/calamidade status` mostra 64/64 e a conjuração de A é recusada sem erro; após `bench stop`, volta a funcionar. |
| 10 | A pressiona O durante o Núcleo do Horizonte. | A volta à própria visão; B continua vendo o efeito até o fim. |
| 11 | Em Mods → Calamidade_Awakening → Configurar, B põe a intensidade em 0 e desliga o tremor; A conjura o Núcleo do Horizonte e o Sinal de Maré. | B vê a geometria e as ondas, sem bloom, clarão, dessaturação nem tremor. A continua vendo tudo. |
| 12 | Em qualidade LOW, A conjura o Sinal de Maré. | O shader do cartão aparece; os anéis dourados não (sem vaga), mas o bloom do pico ainda acontece. O F7 mostra 1 passe de addon. |
| 13 | A conjura o Sinal de Maré pelo Atlas e deixa a câmera rodar; B observa. | Câmera de A alinhada às fases: aproximação até cerca de 1,9 s, corte curto e próximo no impacto (2 s) e travelling lateral no eco até cerca de 5 s. Os anéis ficam mais fortes no impacto e enfraquecem no eco; zoom blur e aberração breves no impacto; dano e empurrão no mesmo instante do impact frame, para A e B. |
| 14 | A roda `/vfxsample farol start` e espera 15 s; B está a 20 blocos. | O feixe acende em 2 s e fica aceso; o anel no chão se abre a cada 2 s, com um som de ametista a cada volta, nos dois clientes. Nada se apaga sozinho depois dos 7 s da definição. |
| 15 | Com o farol em loop, B se afasta mais de 256 blocos e volta; depois B sai do servidor e entra de novo. | Ao voltar ou entrar, B vê o farol aceso e em loop, com o anel na mesma fase que A vê (diferença de até um tick). |
| 16 | A roda `/vfxsample farol release`. | Som de beacon desligando; o feixe apaga em 3 s nos dois clientes, ao mesmo tempo. `/calamidade status` volta ao valor anterior. Um segundo `release` responde que não há farol em loop. |
| 17 | A acende outro farol e roda `release`; B entra no alcance (ou no servidor) durante os 3 s de saída. | B vê o farol já apagando, nunca aceso em loop, e ele termina junto com o de A. |
| 18 | A roda `/vfxsample farol start` e depois `/vfxsample farol stop`. | O farol some na hora, sem a fase de apagar. |
| 19 | Em Configurar, B desliga **Efeitos de movimento**; A conjura o Sinal de Maré. | B não vê o zoom blur no impacto, mas vê a aberração, o bloom e o tremor (se ligado). A vê tudo. Com a intensidade em 0, B também perde a aberração e a vinheta quente do farol. |
| 20 | Opcional, para addons: shader de teste com `uniform vec4 Pontos[4];` que pinta a tela com `Pontos[3]`, preenchido por `u.f4("Pontos[3]", ...)` e, numa segunda rodada, por `u.vec4s("Pontos", dados)`. | O elemento 3 recebe o valor nas duas formas. Registre o driver usado. |

Anote qualquer diferença entre A e B: posição, fase, som, momento do impacto e, no farol, a fase do anel e o momento em que começa a apagar. Uma diferença de até um tick (50 ms) entre clientes é esperada pela latência.

### Parte 3 — atmosfera e receitas (0.8.0)

Mesma preparação da parte 2 (pode ser um cliente só nos casos sem B). Mundo no Overworld, de dia, com terreno variado e água à vista. Deixe o F7 aberto: a linha **"Atmosfera: N ativas · passe sim/não"** é a referência. Capítulo: [ATMOSFERA-0.8.md](ATMOSFERA-0.8.md); receitas: [ai/receitas/](ai/receitas/README.md).

| # | Ação | Resultado esperado |
|---|---|---|
| 21 | A roda `/vfxsample receita ceu` e espera 10 s. | Em ~4 s o céu fica roxo no alto e laranja no horizonte; o sol, a lua e as nuvens continuam visíveis. A névoa quente engrossa até ~8 s e as estrelas aparecem até ~10 s, cintilando. A cena fica um pouco mais escura e quente. F7: "1 ativas · passe sim"; ao fim dos 30 s, volta suave a "0 ativas · passe não". |
| 22 | Durante o caso 21, A olha para o terreno a 30–100 blocos, para a água e para mobs e partículas próximos. | Terreno, água e nuvens distantes recebem a névoa laranja na distância real; mobs e partículas próximos continuam nítidos. Nenhum "contorno" de outra cor no fim da distância de renderização. |
| 23 | Durante o caso 21, A vira de costas para o ponto onde rodou o comando. | O céu continua tingido (a atmosfera não depende do efeito estar na tela). |
| 24 | Com o `ceu` ativo, A conjura o Sinal de Maré. | No impacto (2 s), o céu puxa para o dourado e a cena clareia por cerca de 1 s, depois volta ao roxo e laranja sem salto. F7: "2 ativas" durante o impacto. |
| 25 | `/calamidade bench 6 vfxsample:receita_ceu`. | F7: "6 ativas · passe sim" (só as duas mais fortes entram na mistura, o resultado é o mesmo céu). Anote mediana e p95 com `/calamidade_client record 8` e compare com a carga 0. |
| 26 | B está a 20 blocos de A no caso 21; depois B se afasta além de 384 blocos e, por fim, de 512. | Perto, B vê o mesmo céu que A. Entre 384 e 512 blocos o efeito some aos poucos; além de 512, B vê o céu normal. |
| 27 | Em Configurar, B põe a intensidade dos efeitos de tela em 0; A repete o caso 21 e o 24. | B não vê a cena escurecer nem a tinta quente, nem o clarão do Sinal; vê o céu tingido, as estrelas e a névoa. |
| 28 | B liga "ocultar clarões" (Acessibilidade) e repete o caso 24. | No impacto do Sinal, o brilho de B quase não muda; nenhuma piscada. No `ceu`, a cena escurece aos poucos (cerca de meio segundo), não de uma vez. |
| 29 | B desliga **Névoa da atmosfera pela névoa do jogo** e repete o caso 22. | A névoa continua laranja, agora desenhada na tela: o terreno fica igual, mas partículas e vaga-lumes na frente de terreno distante ficam com a névoa do fundo (esperado nesse modo). Religue depois. |
| 30 | Com o `ceu` ativo, A mergulha na água; depois roda `/effect give @s minecraft:blindness 5`. | Debaixo d'água e cego, vale a névoa do jogo (azul da água, escuridão da cegueira), sem a laranja. O céu tingido volta ao sair da água. |
| 31 | A roda `/vfxsample farol start`, espera 10 s, roda `release`. | Névoa âmbar sobe em ~2 s e fica constante durante o loop (sem pulsar na volta); no release ela some junto com o feixe, sem salto. |
| 32 | A roda cada receita: `/vfxsample receita anel`, `cubo`, `bolha`, `impacto`, `feixe`, `ambiente` (e depois `release` e `stop`). | Cada uma conforme a seção "O que conferir no jogo" do seu arquivo em `docs/ai/receitas/`. Nenhuma mensagem de shader que não compila no log (`latest.log`). |
| 33 | Em LOW (F8), A roda `cubo` e, ao mesmo tempo, conjura o Sinal de Maré. | F7: passes de pós no máximo 1 (orçamento LOW), o resto recusado sem erro; a atmosfera do Sinal não conta no orçamento. |
| 34 | Intensidade 0 com as receitas `impacto` e `feixe`. | `impacto`: nenhum quadro de duas cores e nenhuma vinheta; o tremor segue a opção de tremor. `feixe`: o feixe aparece (é visual do efeito), sem bloom. |
| 35 | **Efeitos de movimento** desligado; A conjura o Sinal de Maré e roda `impacto`. | O Sinal perde o zoom blur (como na 0.7); as receitas não mudam (nenhuma usa zoom ou rastro). |
| 36 | Opcional: `ceu` no Nether e no End. | Registre como o céu fica (a estimativa do céu do jogo foi feita para o Overworld). |

Registre para cada caso o que viu e, nos casos 22, 24 e 25, uma captura de tela.

### Parte 4 — feixes, luzes e protagonista (0.9.0)

Mesma preparação. O que só uma GPU de verdade mostra vem primeiro: a **aparência** dos feixes e da luz (cor, brilho, bordas, cintilação) e o **custo sob carga**. Deixe o F7 aberto: linhas "Protagonistas (HERO)", "Feixes" e "Luzes". Capítulos: [FEIXES-0.9.md](FEIXES-0.9.md), [LUZ-0.9.md](LUZ-0.9.md), [PRIORIDADE-0.9.md](PRIORIDADE-0.9.md).

| # | Ação | Resultado esperado |
|---|---|---|
| 37 | De noite (`/time set midnight`), A roda `/vfxsample receita pilar`. | O feixe desce do céu em menos de 1 s, núcleo branco e halo âmbar, três pulsos descendo. Ao tocar o chão, o terreno em volta acende em âmbar (até ~12 blocos do feixe) e aparece um disco de luz. F7: "Feixes: 1 … passe comum", "Luzes: 2 … passe comum". Captura. |
| 38 | O mesmo de dia. | O feixe aparece (mais claro sobre o céu); a luz no chão é discreta, como uma tocha de dia. |
| 39 | A se posiciona com um morro ou parede entre ele e o pilar. | A parte do feixe atrás do terreno some; a borda do terreno recorta o feixe sem halo "vazando" por cima. O chão escondido não é iluminado. |
| 40 | A roda `/vfxsample receita laser` e vira a câmera devagar e depressa, mirando parede, chão e céu; B observa de lado. | O laser sai abaixo da mira e acompanha a câmera sem atraso visível; o ponto de impacto brilha e cintila. B vê o mesmo laser seguindo a cabeça de A. Em primeira pessoa, o laser é um traço fino saindo de baixo da mira (não um cone); em F5, ele tem a largura real. |
| 41 | `/vfxsample receita teia`, de perto e de longe (60 blocos). | Oito fios saem do centro e chegam às pontas; pulsos ciano correm para fora; ondulação leve presa nas pontas. De longe, os fios ficam com um pixel, sem serrilhar nem piscar. Nenhum anel em volta de fios que apontam para a câmera. |
| 42 | De noite, `/vfxsample receita fogueira`, depois `release`. | Chão e blocos até ~10 blocos em laranja, cintilando; faces de costas para a luz escuras; o céu nunca iluminado. Mobs continuam nascendo em volta (luz visual). `release` apaga em 2 s. |
| 43 | `/vfxsample receita onda_luz`. | O anel de luz no chão acompanha a frente da onda dourada até ~22 blocos; paredes no caminho acendem quando a onda passa. |
| 44 | A mergulha na água e roda `fogueira` e `pilar` com o centro debaixo d'água e depois na margem. | Debaixo d'água a luz some na distância da névoa da água (não atravessa a água turva); o feixe continua visível de perto. Nada fica "aceso" além da névoa. |
| 45 | `/calamidade bench 60` e, logo depois, `/vfxsample receita protagonista`, em BALANCED. | F7: 6 desenhados, "Protagonistas (HERO): 1 desenhadas · 2/2 passes", "Feixes: 7 … passe HERO", "Luzes: 3 … passe HERO". O protagonista aparece inteiro (lança, raios, disco, anel, céu vermelho). `/calamidade_client record 8` com e sem o protagonista: anote mediana e p95. |
| 46 | Repita o 45 em LOW e em HIGH (F8). | LOW: "1/1 passes", feixes sim, luzes não. HIGH: "2/3 passes", tudo. |
| 47 | Dois jogadores rodam `protagonista` em lugares diferentes e um terceiro HERO mais longe. | Os dois mais próximos da câmera são desenhados; o terceiro não (F7: "2 desenhadas"). |
| 48 | Em Configurar, intensidade dos efeitos de tela 0; A roda `pilar`, `teia` e `fogueira`. | Feixes só com o núcleo (sem halo nem pulsos); a luz no chão continua, firme (sem cintilação). |
| 49 | "Ocultar clarões" ligado; A roda `fogueira` e conjura o Sinal de Maré. | A cintilação da fogueira cai para quase nada; a luz verde-água do Sinal sobe em alguns ticks, sem piscar. |
| 50 | Em HIGH, `/calamidade bench 12 vfxsample:receita_teia` (96 feixes) e `/calamidade bench 12 vfxsample:receita_fogueira` (12 luzes); depois `bench 64 vfxsample:receita_teia`. | F7: até 96 feixes e 12 luzes; com 64 teias, "Feixes: 96 desenhados (máx. 128)" (12 desenhados × 8). Anote mediana e p95: é o pior caso realista do passe de feixes. |
| 51 | Com Sodium/Embeddium e Iris/Oculus (se o público usa). | Anote se feixes e luzes aparecem; shader packs que trocam o pipeline podem não passar pelo pós-processamento. |

Registre para cada caso o que viu e, nos casos 37, 40, 42, 45 e 50, uma captura e (45 e 50) os tempos de quadro.

### Parte 5 — orientação, fontes, limites e gatilhos (0.10.0)

Mesma preparação (servidor dedicado, dois clientes A e B). Deixe o F7 aberto: linha nova "Fontes: N jogadores · N mobs · N blocos · N scripts". Capítulo: [INTEGRACAO-0.10.md](INTEGRACAO-0.10.md); receitas 14 a 17.

| # | Ação | Resultado esperado |
|---|---|---|
| 52 | A roda `/vfxsample receita leque` virado para o sul, o leste e o noroeste; B observa de lado. | O leque abre sempre à frente de A; o feixe central aponta para onde a mira de A aponta. B vê o leque na mesma direção. F7: "Feixes: 5", "Luzes: 1", "Fontes: 1 jogadores". |
| 53 | A pega `/give @s vfxsample:cajado` (sobrevivência) e clica com o botão direito olhando reto, para cima e para baixo. | O raio sai da mão direita para onde a mira aponta; a barra mostra a recarga (1,5 s) e um segundo clique não dispara; a durabilidade cai 1 por raio. Um mob no caminho leva dano. B vê o mesmo raio. |
| 54 | A bate num mob com o cajado. | Um risco dourado atravessa o mob na direção do golpe e um anel de luz abre no chão. |
| 55 | A coloca `vfxsample:pilar_periodico` e `vfxsample:pilar_redstone` (virado para A), com uma alavanca ao lado do segundo. | O periódico pulsa a cada 3 s. A alavanca faz o de redstone pulsar na hora e a cada 1 s; o feixe inclinado vai para a face que estava virada para A. Desligar para os pulsos. F7: "Fontes: … blocos". |
| 56 | A quebra o pilar de redstone no meio de um pulso. | O efeito some na hora (não espera o fim do pulso). |
| 57 | A se afasta até o chunk dos pilares descarregar (mais que a distância de simulação; num servidor com `spawnChunkRadius` padrão, construa longe do spawn) e roda `/calamidade status`; depois volta. | Longe: nenhuma instância de bloco. Ao voltar, o periódico volta a pulsar. |
| 58 | A, em sobrevivência, deixa um zumbi bater nele; B observa de lado. | Cada golpe solta um feixe verde curto do peito do zumbi na direção de A. F7: "Fontes: … mobs". `/vfxsample zumbi off` desliga. |
| 59 | Cinco zumbis batendo em A ao mesmo tempo. | `/calamidade status`: nunca mais de 4 instâncias por zumbi; FPS estável. |
| 60 | `/calamidade bench 64`, depois A conjura e roda `/vfxsample receita leque`. | O bench para em 48; A ainda conjura (reserva de jogadores). `/calamidade status`: "48 scripts", "1 jogadores", recusas por reserva contadas. |
| 61 | Na config do servidor (`serverconfig/calamidade_awakening-server.toml`), `maxPerBlock = 1` e `playerReserve = 0`; reinicie o mundo e repita 55 e 60. | O pilar de redstone tem no máximo 1 pulso vivo; o bench chega a 64 e a conjuração de A é recusada sem erro. |
| 62 | Um mod que usa o Calamidade como dependência (`examples/consumidor`, `docs/ai/usar-como-dependencia.md`) com NeoForge 21.1.265: `./gradlew runClient`. | O jogo abre com o consumidor, o Calamidade e a RimuLib; bater num mob solta o feixe do consumidor. |

Registre para cada caso o que viu e, nos casos 52, 53, 55 e 58, uma captura.

### Parte 6 — Terrain API (0.11.0)

Mesma preparação (servidor dedicado, dois clientes A e B, operador nos dois). Use um mundo de teste ou faça backup: os casos mexem no terreno. Deixe o F7 aberto: linhas novas "Terreno: N zonas quentes · N dublês · passe …" e "Malhas de dublê: N · vértices · última montagem". Capítulo: [TERRENO-0.11.md](TERRENO-0.11.md); receitas 18 a 21. Depois de cada caso, `/calamidade terrain undo` devolve o terreno.

| # | Ação | Resultado esperado |
|---|---|---|
| 63 | A roda `/vfxsample receita cratera_simples` num campo; B observa de 20 blocos. | No clarão monocromático do tick 10, o chão vira uma cratera de raio ~7 com borda de blackstone, terra grossa, basalto, magma, pedregulho, tufo e andesito; brasa e fissuras luminosas nas faces, luz laranja, fumaça leve; em ~10 s esfria e fica a cratera queimada. B vê a mesma cratera e o mesmo desenho de borda (mesma seed). Não sobra um quadro com o céu aparecendo no buraco. |
| 64 | `/calamidade terrain list`, depois `/calamidade terrain undo` (e `undo último`, `undo <id>`). | A lista mostra a edição (efeito, posição, blocos, há quantos segundos, quem); o undo devolve exatamente o terreno de antes, com a luz certa. Um bloco que A colocou dentro da cratera antes do undo continua lá. |
| 65 | A roda `meteoro`, `raio_trincheira` (virado para três direções) e `torre_caindo` (virado para dois lados). | Meteoro: esfera em chamas com rastro cai, cratera, esfera de ouro bruto no centro, o dublê esmaece sobre ela. Raio: o rasgo segue a direção do olhar, faixa incandescente no fundo. Torre: a malha cai, a torre fica de pé girada com o olhar (porta para o lado de A), poeira no pouso. F7 na queda: "1 dublês"; torre: "Malhas de dublê: 1". |
| 66 | Antes da cratera, A coloca um baú com itens, uma fornalha acesa, um bloco de bedrock, `reinforced_deepslate` e água ao lado do ponto de impacto; roda `cratera_simples` em cima. | Baú, fornalha (com itens e fogo), bedrock e reinforced deepslate continuam no lugar (podem ficar flutuando); a água da borda fica presa atrás da casca, nada escorre para a cratera. |
| 67 | `/gamerule mobGriefing false`; um mod de teste ou um comando de addon começa uma edição com fonte mob (por exemplo um chefe). Depois `true`. | Com a regra desligada, nenhum bloco muda (`/calamidade status`: recusa por mobGriefing); ligada, a cratera aparece. Edições de jogadores não são afetadas. |
| 68 | Na config do servidor, `terrainEnabled = false`; depois `terrainDimensions = ["minecraft:the_nether"]` no overworld; depois `terrainMaxVolume = 500`. | Cada caso: o efeito toca, nenhum bloco muda, `/calamidade status` conta a recusa (config, dimensão, volume). |
| 69 | Um mod de proteção de terreno (claims) que escute `TerrainEditEvent`, ou um claim existente sobre a área. | A edição dentro do claim é recusada inteira (nenhum bloco); fora dele, normal. |
| 70 | A roda `meteoro` e sai do alcance (mais de 256 blocos, ou troca de dimensão) antes do impacto; volta 3 s depois. B fica perto o tempo todo. | Com B perto, o chunk continua carregado e o commit acontece; A, ao voltar, vê a cratera com a esfera de ouro e o calor ainda esfriando (entrada tardia). |
| 71 | B entra no servidor (login) depois do commit de um `meteoro` de A, ainda no calor. | B recebe o chunk já com a cratera e vê o calor do ponto em que está; nenhum clarão nem dublê "atrasado". |
| 72 | Carga: 5 `cratera_simples` em sequência rápida em lugares diferentes, e uma edição grande (`raio 24`, por exemplo pelo mod de teste ou um addon) perto de A e B. | O servidor não trava (`/calamidade status` mostra "em escrita" por poucos ticks); o terreno aparece em poucos ticks, sob o clarão; nenhum chunk fica com buracos de luz preta. Anote o MSPT (`/tick query` ou F3) e o tempo de quadro de A e B. |
| 73 | Intensidade dos efeitos de tela 0; "ocultar clarões"; "efeitos de movimento" desligado. | Intensidade 0: a cratera ainda aparece com os blocos queimados e o dublê desenhado, mas sem brasa, fumaça, aura nem rastro. Ocultar clarões: sem pulso da brasa nem cintilação do rastro (o clarão do impacto também some, então a troca dos blocos fica visível). Movimento desligado: sem tremor de calor. |
| 74 | Com Sodium/Embeddium (se o público usa). | Anote se as seções reenviadas aparecem na hora (a troca por seção usa o pacote do jogo) e se o passe `terrain` aparece. |

Registre para cada caso o que viu e, nos casos 63, 65, 66 e 72, uma captura e (72) os tempos.

### Parte 7 — compatibilidade da Terrain API (0.11.1)

Antes, rode os testes automáticos (`./gradlew testeJogo` e, numa máquina com tela, `./gradlew testeCliente`); com `-PtesteMods=<pasta com JARs>` eles rodam com outros mods instalados. Os casos abaixo são o que eles não cobrem: mods reais de proteção, jogadores de verdade, GPU física. Mesma preparação da parte 6 (servidor dedicado, A e B, mundo de teste). Capítulo: [TERRENO-0.11.md](TERRENO-0.11.md#compatibilidade-0111).

| # | Ação | Resultado esperado |
|---|---|---|
| 75 | Com **FTB Chunks**, depois com **Open Parties and Claims** e, se usar, **GriefDefender**: B reivindica uma área (com a proteção contra explosões ligada no mod); A roda `cratera_simples` com o centro na borda do claim. Repita com `terrainExplosionEvent = false`. | Ligada: a cratera abre só fora do claim e para na borda dele (os blocos do claim ficam intactos; o calor pode brilhar por cima por alguns segundos). `Start` cancelado por algum mod: nada muda e `/calamidade status` conta "evento de explosão". Desligada: a cratera ignora o claim (só o `TerrainEditEvent` vale). Anote o nome e a versão de cada mod e o que aconteceu. |
| 76 | Com o mod de luz que o servidor usa (ScalableLux, Starlight ou outro), A roda `meteoro` de dia e `cratera_simples` à noite, ao lado de um buraco do mesmo tamanho feito com `/fill ~ ~ ~ ~ ~ ~ air`. | Nenhuma mancha escura ou clara dentro nem em volta das crateras; a cratera tem a mesma luz do buraco do `/fill`. Nenhum erro no log do servidor. Moonrise: o jogo não abre com a RimuLib 1.3.0 (conflito conhecido). |
| 77 | A roda `cratera_simples`; o servidor é parado com `stop` 10 s depois e aberto de novo. | A cratera está lá depois do reinício, com a borda queimada e a luz certa. |
| 78 | Numa vila: A põe uma cama e uma mesa de profissão no caminho de uma cratera, roda a cratera e espera um dia; depois `/calamidade terrain undo`. | Os aldeões perdem a cama e a profissão quando os blocos somem (procuram outros) e as recuperam depois do desfazer. Um portal do Nether com a moldura cavada se desfaz (vanilla). |
| 79 | Com **Distant Horizons** no cliente de A, num servidor **sem** DH: A roda uma cratera grande, se afasta além da distância de renderização e olha para trás; depois reconecta. Repita com DH também no servidor, se usar. | Perto, a cratera aparece sempre. Na distância do LOD, anote se a versão distante mostra a cratera (com DH no servidor, ela deve aparecer depois que o chunk é salvo, segundos depois) ou o terreno antigo, e se muda depois de reconectar. |
| 80 | Com **Sodium** ou **Embeddium** numa GPU física (e, se usar, Iris/Oculus com um shader pack): casos 63 e 72. | A cratera aparece na hora e sem manchas (testado em llvmpipe); anote o tempo de quadro da cratera grande. Com shader pack, anote se o passe `terrain` (brasa, fumaça) aparece. |
| 81 | Servidor dedicado com `spawn-protection=16` e um operador: B (não operador) e A (operador) rodam `cratera_simples` com o centro na borda da área do spawn; depois B em modo aventura roda uma cratera longe do spawn. | B: nada muda dentro da área do spawn, a cratera abre fora. A (operador): a cratera abre inteira. B em aventura: o efeito toca, nenhum bloco muda (`/calamidade status`: recusa por permissão). |

Registre para cada caso o que viu, com nome e versão de cada mod; nos casos 75, 76 e 79, uma captura.

### Parte 8 — custo por efeito e por passe (0.11.2, antes dos perfis novos)

Objetivo: medir na GPU física quanto custa **cada efeito desenhado** e **cada passe de addon**, acima dos tetos de hoje (6 desenhados e 2 passes no BALANCED), para fixar os padrões de LOW, BALANCED, HIGH e ULTRA. A medição é automática: o comando roda sempre a mesma sequência, sob o perfil interno de teste **UNLIMITED** (sem teto de desenhados nem de passes; não aparece no F8), e grava mediana e p95 do tempo de quadro de cada passo. É o mesmo código do teste automatizado (`xvfb-run -a ./gradlew testeMedicao`), então os números se comparam diretamente com os da renderização por software em VALIDACAO.md.

**Preparação (uma vez):**

1. Instale o JAR do motor desta versão, a RimuLib 1.3.0 e o **vfx-sample 1.8.0** (a carga usa as receitas anel, cubo, teia e céu; sem o exemplo, o motor usa os próprios efeitos e a parte de passes não roda).
2. Crie um mundo **superplano** em **criativo, com comandos permitidos**, e saia dele. Em `saves/<mundo>/serverconfig/calamidade_awakening-server.toml`, mude `playerReserve` para `0` (sem isso o bench para em 48 instâncias e o passo de 60 fica incompleto). Entre de novo.
3. Vídeo: **Taxa de quadros máxima: Ilimitada**, **VSync desligado**, gráficos Fancy, a resolução e a distância de renderização que você usa normalmente (anote as duas). Feche navegador, gravador de tela e outros programas pesados.
4. Fique em pé no chão, olhe para o horizonte (um pouco para baixo, para os anéis aparecerem no chão) e não mexa mais o mouse.

**Medição (cerca de 2,5 minutos):**

| # | Ação | Resultado esperado |
|---|---|---|
| 82 | `/calamidade_client debug measure all` e não mexa em nada até a mensagem final. | O F7 abre e mostra "Medição N/12: grupo · passo · aquecendo/gravando". Primeiro o grupo **efeitos**: base sem efeitos, depois 6, 12, 24, 48 e 60 instâncias (anel, cubo, teia e céu alternados, num arco à frente), todas desenhadas. Depois o grupo **passes**: base, e 12 cubos desenhados com o orçamento de passes de addon em 1, 2, 4, 8 e 12. Cada passo aquece 4 s e grava 8 s. No fim: "Medição concluída: 12 passos → cost-AAAAMMDD-HHMMSS.txt", e o bench para sozinho. |
| 83 | Repita o caso 82 uma vez (segunda rodada). | Os números das duas rodadas devem ficar perto; se um passo destoar muito, anote o que estava acontecendo (salvamento automático, outro programa). |
| 84 | Opcional: repita com Sodium ou Embeddium e, se usar, Iris/Oculus com um shader pack. | Anote quais mods e o pack. |

**O que mandar:** os arquivos `calamidade_bench/cost-*.txt` e `cost-*.csv` das duas rodadas (a primeira linha de cada `.txt` já traz a GPU, a janela, o limite de quadros, o VSync e a distância). Para voltar ao normal: `playerReserve = 16` no mesmo arquivo; o perfil de teste termina sozinho no fim da medição (ou com `/calamidade_client debug off`, ou F8).

Comandos avulsos, para olhar uma carga com calma: `/calamidade_client debug unlimited` (sem tetos), `/calamidade_client debug unlimited <desenhados> <passes>` (tetos escolhidos), `/calamidade_client debug off`; `/calamidade bench <n> mix` (anel, cubo, teia e céu alternados; as instâncias recomeçam sozinhas até `bench stop`).

### Parte 9 — Atlas no mundo e qualidade automática (0.11.2)

Antes, os testes automáticos: `./gradlew testeJogo`, depois `xvfb-run -a ./gradlew testeAtlas` e `testeMedicao` (com o vfx-sample compilado). Os casos abaixo são o que eles não cobrem: GPU física, mouse e teclado de verdade, sobrevivência, dois jogadores. Capítulos: [ATLAS-0.11.2.md](ATLAS-0.11.2.md) e [PRIORIDADE-0.9.md](PRIORIDADE-0.9.md).

| # | Ação | Resultado esperado |
|---|---|---|
| 85 | N; ande para trás, para os lados, pule, dê a volta nas placas, vire de costas. | O astrolábio fica parado no mundo: diminui ao se afastar, aparece de lado e (esmaecido) por trás, sai e volta ao campo de visão no mesmo lugar. A abertura mostra as estrelas, o anel crescendo, as linhas e os cartões se formando. |
| 86 | N encostado numa parede, num corredor 1 × 2 e numa sala 3 × 3. | As placas ficam fora da parede (mais perto ou viradas para o lado livre); no corredor aparece "espaço apertado". |
| 87 | Em sobrevivência e em criativo: uma pedra e uma vaca logo atrás de uma placa; clique esquerdo, direito (com blocos na mão) e meio, e segure o esquerdo na placa enquanto vira para um bloco. | Nada quebra, a vaca não leva dano, nenhum bloco é colocado, a mão não balança, o item e o slot não mudam. Soltar o botão longe da placa não minera. Fora das placas tudo volta ao normal. |
| 88 | Abas: Habilidades (conjurar um cartão; usar e roda trocam a página com addons), Qualidade (trocar modo, mover sliders, Restaurar padrões), Acessibilidade (cada opção), Terreno, Diagnóstico (Bench 24, Parar, Gravar 8 s). | Cada mudança vale na hora e fica no `calamidade_awakening-client.toml` depois de reiniciar o jogo. O resultado da gravação (mediana, p95) aparece no painel. Sem permissão 2, os botões de bench ficam apagados. Texto nunca sai dos cartões, em GUI 2, 3 e 4. |
| 89 | B (Recall) olhando para outro lado; segure Alt e clique com o cursor; Alt+Tab com Alt segurado. | O Atlas vem para a frente da mira. Com Alt, a câmera para, o cursor aponta e clica; soltar Alt devolve a câmera sem salto. Voltando à janela, o mouse não fica solto. |
| 90 | Com o Atlas aberto: morra, troque de dimensão, saia do servidor, afaste-se mais de 24 blocos, abra o inventário e a pausa. | Fecha nos quatro primeiros; com inventário e pausa fica visível e não responde. Nenhum erro no log. |
| 91 | AUTO: VSync desligado, FPS ilimitado, `/calamidade bench 48 mix` olhando a carga; depois `bench stop` e `bench 6 mix`. | Com carga pesada o F7 mostra "desceu de …" se o p95 passar de 20 ms (alvo 60 FPS); com folga e o limite cortando efeitos (bench 48 em BALANCED), "subiu de …" depois de uns 8 s. Nunca troca durante `/vfxsample receita protagonista`. Não fica trocando para cima e para baixo. |
| 92 | AUTO numa máquina com placa integrada (se houver). | Desce até LOW ou BALANCED e fica. Anote o FPS. |

Registre para cada caso o que viu; nos casos 85, 87 e 91, uma captura ou vídeo curto.

### Parte 10 — céu, eventos globais e céu por dimensão (0.12.0)

Motor 0.12.0 e vfx-sample 1.9.0 nos dois lados (servidor e clientes: canais novos). Teste de dia e de noite, com F7 aberto. Os casos 99 e 100 precisam de **dois jogadores**.

| # | Passos | Esperado |
|---|---|---|
| 93 | `/vfxsample receita buraco_negro` olhando para montanhas, ao anoitecer. | O buraco surge à frente, cresce até ~64 graus: sombra negra, anel de fótons fino e brilhante, disco largo inclinado atravessando a sombra, metade de trás dobrada por cima; estrelas e cristas distantes entortam em arco sem recorte; o terreno perto não entorta; colapsa com clarão. F7 "Céu: 1 camadas · passe sim". Anote o FPS antes e no auge. |
| 94 | `/vfxsample receita portal_galaxia` e `lua_gigante`. | Portal: fissura que pisca e solta arcos, anel abrindo, galáxia girando por dentro, fecha. Lua: nasce cortada pelo horizonte, cruza o céu com anéis e muda de fase. |
| 95 | Acessibilidade: repita 93 e 94 com intensidade dos efeitos de tela 0, com "ocultar clarões" e com "efeitos de movimento" desligado. | Intensidade 0: sem clarões nem escurecimento; camadas iguais. Ocultar clarões: sem clarão do colapso, fissura sem piscar. Movimento desligado: disco e galáxia parados, lente mais fraca. |
| 96 | De dia, olhando o sol: `/vfxsample evento eclipse start`; espere 20 s. | O sol quadrado do jogo vira um disco redondo; a lua só aparece onde cobre o sol; na totalidade, coroa, estrelas, mundo a ~15% do brilho, raios caindo ao longe (escondidos pelos morros na frente), trovão. F7 "Eventos globais: 1", "Céu: 2 camadas". Nenhum quadrado ou borda onde o sol estava. |
| 97 | Durante a totalidade: vá ao Nether (acima do teto e embaixo), ao End e à dimensão de teste (`/vfxsample dimensao`); morra e renasça; saia e entre de novo no servidor. | O evento aparece em todas (Nether e End: num ponto fixo ao sul; embaixo do teto do Nether, só o escurecimento). Depois do respawn e do relogin, na totalidade de novo, sem recomeçar. |
| 98 | Reinicie o servidor (dedicado) durante a totalidade; entre. `/calamidade world list`. | O eclipse continua na totalidade; a lista mostra o tempo crescendo de onde parou. `/vfxsample evento eclipse release`: o sol volta em 16 s, com o anel de diamante (sem clarão com "ocultar clarões"). |
| 99 | **Dois jogadores**: A no Overworld, B no Nether (ou na dimensão de teste); `start` do eclipse. | Os dois veem o mesmo eclipse ao mesmo tempo, cada um no próprio céu; os raios caem em volta de cada um, no mesmo ritmo. `stop`: some para os dois. |
| 100 | **Dois jogadores** na dimensão de teste: A roda `/vfxsample ceu ameaca`, depois `caos`; B entra na dimensão depois. | Os dois veem a mesma transição de 5 s; B chega no estado atual. Em "caos" o céu do jogo (sol, lua, estrelas) some e fica o do motor. Reinicie o servidor: o estado continua. Volte para o Overworld: céu normal. |
| 101 | `/calamidade world list`, `stop <id>`, `release <id>` sem permissão e com permissão 2; `worldEventsMax = 1` na config do servidor e dois eventos. | Sem permissão, o comando não existe. Com o limite em 1, o segundo evento só entra se tiver prioridade maior (troca o primeiro). |
| 102 | Opcional: com Iris/Oculus e um shader pack. | Anote o que acontece (o pack troca o céu; o sol pode não ser apagado). |

### Parte 11 — chefes com dois jogadores (0.13.0)

Servidor **dedicado** com motor 0.13.0 e vfx-sample 1.10.0, dois clientes (A e B) com os mesmos JARs, os dois operadores, F7 aberto. Cerca de 15 minutos. Anote o resultado de cada caso em VALIDACAO.md (seção 0.13.0) com o SHA-256 dos JARs.

| # | Passos | Esperado |
|---|---|---|
| 103 | A e B juntos: A roda `/vfxsample chefe`; os dois batem no golem até 40% de vida. | Os dois veem a mesma barra segmentada, o nome da fase, as marcas e o fantasma do dano; a troca despertar → combate → (rugido) → fúria aparece para os dois no mesmo momento, com o clarão; eclipse em área para os dois. |
| 104 | **Entrada tardia:** B sai do servidor antes do 103; entra durante a fúria, a menos de 64 blocos. | B vê a barra já na fase "fúria" (vermelha, rótulo certo) em até 0,5 s, sem a barra vanilla por cima. |
| 105 | **Alcance:** B se afasta 100 blocos e volta (andando, não por tp). | A barra de B some ao passar de 64 blocos e volta na fase atual; a de A não muda. |
| 106 | **Logout:** B sai durante a luta e entra de novo perto do golem. | Ao sair, nada fica preso no cliente de B; ao voltar, a barra reaparece na fase atual. A continua vendo a luta normalmente. |
| 107 | **Dimensão do jogador:** B entra num portal do Nether durante a luta e volta. | No Nether, a barra de B some em até 0,5 s (pode aparecer por esse instante); ao voltar e chegar a 64 blocos, ela reaparece na fase atual. A não é afetado. |
| 108 | **Dois chefes:** A roda `/vfxsample chefe` de novo a uns 20 blocos do primeiro. | Duas barras, cada uma com a sua fase; `/calamidade boss list` mostra dois; ferir um não mexe na barra do outro. |
| 109 | **Dimensão do chefe:** `/execute in minecraft:the_nether run tp @e[type=iron_golem,limit=1,sort=nearest] ~ 100 ~` (a partir do Overworld, perto do golem). | No Overworld a barra some para A e B e a aura e o eclipse do golem são soltos (tocam a saída e acabam); quem estiver no Nether perto do destino passa a ver a barra na **mesma fase** e o sustain de novo; `/calamidade boss list` mostra um só controlador desse golem. |
| 110 | **Fim:** mate um chefe (`/kill` no golem) e use `/calamidade boss detach` no outro. | Morte: fase "derrota", o eclipse é solto, a barra some para os dois quando o golem é removido. Detach: a barra some na hora para os dois. Nada fica no céu nem no F7 (linha de chefes vazia). |

### Registro dos resultados

Copie para VALIDACAO.md, na seção da versão testada: modelo da GPU e driver (linha GPU do F7), resolução, a tabela de mediana e p95 por perfil e carga, o resultado de cada caso da parte 2 e o SHA-256 dos JARs testados (`sha256sum dist/*.jar` no Linux, `Get-FileHash` no PowerShell). Guarde os CSVs junto com o relatório.

### Parte 11 — benchmark da Light Engine (0.15.0, RTX 4060)

O benchmark automatizado da 0.15 rodou só em llvmpipe (software). Esta parte mede na GPU real, com a metodologia
corrigida na auditoria (veja [VALIDACAO.md](VALIDACAO.md#auditoria-da-metodologia-do-benchmark)).

**Preparar (uma vez):** `./gradlew testeJogo` (cria o mundo de teste), `./gradlew dist`, `./gradlew -p examples/vfx-sample build`.

**Máquina:** plano de energia "Alto desempenho", driver NVIDIA atual, modo de gerenciamento de energia da GPU em
"Preferir desempenho máximo" para o `javaw.exe`, nada mais aberto (navegador, gravador, overlay do Discord/Steam/GeForce
desligados), notebook na tomada. Não mexa no mouse nem troque de janela durante a medida.

**Rodar** (na raiz do repositório; no PowerShell use `.\gradlew.bat` no lugar de `./gradlew`; abre o jogo, mede sozinho e fecha):

```bash
./gradlew testeLuz -Pluz.modo=bench -Pluz.reps=5 -Pluz.aquecer=8 -Pluz.trocar=3 -Pluz.amostra=15 -Pluz.largura=1920 -Pluz.altura=1080
```

Duração: ~7 cenários × (8 s de aquecimento global + 5 × (8 + 3 × 18,5 s)) ≈ 40 min. Para uma passada rápida de
conferência: `-Pluz.reps=2 -Pluz.amostra=8`.

**O que o roteiro faz:**

- `vsync` desligado e `maxFps` 260 (`options.txt` do `prepararTesteLuz`); GUI e F3 escondidos; noite; mesma posição e câmera.
- **Aquecimento global:** cada cenário roda uma vez em HIGH sem medir (JIT do Java, compilação dos shaders pelo
  driver, carga do atlas de cookies, chunks).
- **Mesma carga nos três perfis:** o cenário é montado uma vez por repetição e medido em LOW, BALANCED e HIGH sem ser
  desmontado; o que muda entre perfis é só o teto aplicado.
- **Ordem intercalada:** a ordem dos perfis gira a cada repetição (LOW-BAL-HIGH, BAL-HIGH-LOW, HIGH-LOW-BAL, ...) e a
  ordem dos cenários é sorteada por repetição (semente fixa, reproduzível).
- **Aquecimento** depois de montar (8 s) e depois de cada troca de perfil (3 s), `System.gc()` fora da janela.
- **Amostra de 15 s** gravada quadro a quadro: tempo do quadro inteiro (de um `RenderFrameEvent.Pre` ao seguinte) e a
  carga real de cada quadro (efeitos desenhados, luzes, passes, cookies amostrados, fallbacks).

**Ler o resultado** (`run/teste-luz/calamidade-luz.txt`):

- `JANELA`: uma linha por repetição, perfil e cenário: quadros, mediana, p95, p99, média e a **faixa min–max da carga**
  na janela. Faixa larga em luzes ou cookies = carga instável (efeito nascendo ou sumindo): a janela não vale.
- `RESUMO`: mediana das medianas, IQR das medianas (dispersão entre repetições), mediana dos p95 e p95/p99 de todos os
  quadros juntos. Compare perfis e versões pela **mediana das medianas**; trate como empate toda diferença menor que o IQR.
- Expectativa de sanidade: em `vazio` e `cookie_1` (carga igual nos três perfis) os perfis precisam empatar; em
  `convencionais_24` e `cookie_estresse_32` o custo cresce LOW → BALANCED → HIGH (mais luzes e mais cookies amostrados).
  Se não, a medição está contaminada (térmica, outra janela, vsync).
- Linha de base 0.14.0: o mesmo arquivo `RoteiroLuz.java` roda numa cópia do commit `68fa976`
  (`git worktree add ../base014 68fa976`, copie `libs/rimulib-1.3.0-neoforge.jar`, `run/teste-jogo/world`, o
  `vfx-sample-1.11.0.jar` em `examples/vfx-sample/build/libs/`, o `RoteiroLuz.java` e os blocos `testeLuz` do
  `build.gradle`); os cenários de cookie são pulados. Alterne as versões (0.14, 0.15, 0.14, 0.15) em vez de rodar uma
  versão inteira e depois a outra.

**Fase 2 (EMISSIVE, OVERRIDE, nitidez, alta resolução):** o benchmark já inclui `modos_add_emissive_override` (os
mesmos 3 projetores, só o modo muda), `override_5`, `alta_resolucao_3` (512 + 2048; 1024 no BALANCED) e
`sobrepostas_5_modos`. Para só a fase 2 e o caminho convencional (~15 min com 5 repetições):

```bash
./gradlew testeLuz -Pluz.modo=bench -Pluz.reps=5 -Pluz.largura=1920 -Pluz.altura=1080 -Pluz.cenarios=vazio,convencionais_8,cookie_1,modos_add_emissive_override,override_5,alta_resolucao_3,sobrepostas_5_modos
```

Verificação funcional e capturas da fase 2 na GPU real (~8 min): `./gradlew testeLuz -Pluz.modo=fase2 -Pluz.largura=1920
-Pluz.altura=1080`; as capturas `f2_*` em `run/teste-luz/screenshots/` mostram cada modo de dia e de noite. Nitidez em
movimento não sai numa captura: depois, em `runClient`, rode `/vfxsample luz filtros` e `/vfxsample luz resolucoes`,
ande e gire a câmera e confira que `SHARP` não cintila e que a mandala em ULTRA não tem moiré parado.

**Fase 3 (orçamento adaptativo, os números definitivos dos perfis):** os orçamentos 24/64/128/192 luzes e 16/48/96/128
cookies são **propostos**; esta medida decide se ficam. Prepare como acima (`./gradlew testeJogo dist` e
`./gradlew -p examples/vfx-sample build`, que agora gera o `vfx-sample-1.13.0.jar`).

1. Verificação funcional na GPU real (~6 min; deve dar só PASS):

```bash
./gradlew testeLuz -Pluz.modo=fase3 -Pluz.largura=1920 -Pluz.altura=1080
```

2. Benchmark da fase 3 nos quatro perfis (~60 min com 5 repetições; `-Pluz.reps=2 -Pluz.amostra=8` para conferir antes):

```bash
./gradlew testeLuz -Pluz.modo=bench -Pluz.reps=5 -Pluz.largura=1920 -Pluz.altura=1080 -Pluz.perfis=LOW,BALANCED,HIGH,ULTRA -Pluz.cenarios=vazio,convencionais_24,cookie_estresse_32,f3_carga_32_mesmo,f3_carga_64_varios,f3_carga_128_mesmo,f3_carga_128_mesmo_sem_tiles,f3_carga_128_varios,f3_carga_192_mista,f3_carga_192_mista_sem_tiles,f3_sobreposta_64,f3_sobreposta_64_sem_tiles,f3_adaptativa_32_png,f3_prioridade_30
```

Como ler (mediana das medianas no `RESUMO`, diferenças menores que o IQR são empate):

- **Teto de luzes por perfil:** em `f3_carga_192_mista` cada perfil desenha o seu teto (a coluna "luzes min-max" das
  `JANELA` mostra 24/64/128/192). Critério: ULTRA abaixo de ~6,9 ms de quadro (144 Hz) com folga, HIGH com folga maior.
  Se ULTRA passar, baixe `quality.ultra.lights` (Atlas → Qualidade → ajuste fino) até caber e anote o valor.
- **Teto de cookies:** compare `f3_carga_128_mesmo` (1 PNG) e `f3_carga_128_varios` (32 PNGs, atlas sob pressão): a
  diferença é o custo das imagens distintas e da redução de resolução; os cookies amostrados aparecem em "cookies min-max".
- **Tiles:** `..._sem_tiles` × o mesmo cenário com tiles é o ganho real por pixel na GPU. Espalhadas devem ganhar
  bastante; `f3_sobreposta_64` × `..._sem_tiles` deve empatar (todas as luzes no mesmo tile: o custo é real).
- **Prioridade e adaptativa:** `f3_prioridade_30` e `f3_adaptativa_32_png` não devem custar mais que `f3_carga_32_mesmo`.
- Durante a medida, F7 aberto numa segunda passada manual (`runClient`): linhas `limits`, `resolution` e `per pixel`
  precisam bater com o que as `JANELA` registram.

Em `runClient`, confira também à mão: `/vfxsample luz prioridade` com F8 em LOW (a retícula vermelha continua nítida
enquanto parte das decorativas vira mancha), `/vfxsample luz adaptativa` andando de perto para longe (sem piscar nem
trocar de resolução a cada passo; F7 `swaps` só sobe ao assentar), `/vfxsample luz runas_relevo` e `runas_atenuacao`.

**Limite:** o tempo medido é o do quadro inteiro na CPU (o jogo espera a GPU no `swap`), não o tempo do passe de luzes
na GPU; para isolar o passe, compare um cenário com e sem as luzes. Envie o arquivo `calamidade-luz.txt` inteiro.

### Parte 12 — coverage first (0.15.0 fase 4, RTX 4060)

O que mudou e precisa de olho humano e GPU real: no LOW e no BALANCED a cena tem de continuar a **mesma cena** (mais
simples), não uma fração dela. Capítulo: [LUZ-0.15.md](LUZ-0.15.md#fase-4-coverage-first-integridade-visual-dos-perfis).

**Preparar:** `./gradlew testeJogo dist` e `./gradlew -p examples/vfx-sample build` (gera o `vfx-sample-1.14.0.jar`).
Se você usava a branch antes, **não apague** o `config/calamidade_awakening-client.toml`: a migração 3 tem de levar
`balanced.drawn = 6` e `balanced.lights = 24` aos padrões (8 e 64) sozinha e manter o seu `low.drawn = 1` e
`ultra.drawn = 64`. Confira no F7 página 2 a linha `limites` (`CUSTOM` aparece enquanto houver ajuste seu); restaure
com `/calamidade_client quality defaults all` (ou por perfil) quando quiser.

1. **Funcional na GPU real** (~8 min; só PASS esperado; capturas `f3_arena_*` × `f4_arena_*`, `f4_combate_*`,
   `f4_mista_*`, `f4_cinema_*`, `f4_estresse_*`, `f4_f7_cobertura` em `run/teste-luz/screenshots/`):

```bash
./gradlew testeLuz -Pluz.modo=fase4 -Pluz.largura=1920 -Pluz.altura=1080
```

2. **Benchmark** (~50 min com 5 repetições; `-Pluz.reps=2 -Pluz.amostra=8` para conferir antes):

```bash
./gradlew testeLuz -Pluz.modo=bench -Pluz.reps=5 -Pluz.largura=1920 -Pluz.altura=1080 -Pluz.perfis=LOW,BALANCED,HIGH,ULTRA -Pluz.cenarios=vazio,f3_carga_192_mista,f4_arena,f4_arena_sem_coverage,f4_estresse_192_grade,f4_estresse_192_aglomerado,f4_cinema
```

Como ler (mediana das medianas no `RESUMO`; diferenças menores que o IQR são empate):

- `f4_arena` × `f4_arena_sem_coverage` no mesmo perfil = custo da cena inteira contra o da cena cortada. Critério
  proposto: LOW e BALANCED dentro de 60 FPS na 4060 com folga (p95 < 16,7 ms); se não, baixe a densidade reduzindo
  `quality.low.lights` (a densidade é teto/3) e anote.
- `f4_estresse_192_aglomerado` é o pior caso por tile: o custo tem de ficar perto do `f3_carga_192_mista` do mesmo
  perfil (a densidade não admite luzes em tiles cheios).
- `f4_cinema` em LOW: 3 instâncias com volume e feixes, 5 só com luz; não deve custar mais que o mesmo cenário em BALANCED.
- Tiles: repita `f3_carga_192_mista` × `f3_carga_192_mista_sem_tiles` (fase 3) para validar o ganho real por pixel com
  luzes espalhadas, sobrepostas e animadas (`vfxsample luz carga 64 mista sobreposto`, `vfxsample luz selo`), em
  1280 × 720 e 1920 × 1080 (`-Pluz.largura/-Pluz.altura`).

3. **À mão (`runClient`)**, mesma posição e mesmo olhar, F8 em LOW → BALANCED → HIGH → ULTRA:
   - `/vfxsample cobertura arena`: as 12 peças do anel em todos os perfis; no LOW parte das peças fica só com a runa e
     alguns pontos, nenhuma some inteira. Ande e gire: luzes não devem piscar nem aparecer em ondas.
   - `/vfxsample cobertura combate`: as duas retículas vermelhas nítidas no LOW.
   - `/vfxsample cobertura mista`: vitral continua colorido, neon continua emissivo, a grade continua sobrescrita.
   - `/vfxsample cobertura cinema`: no LOW, 3 pilares com anéis; os outros 5 pontos da cena mantêm a luz no chão.
   - F7 (três páginas, F7 para avançar) legível em escala de interface 2, 3 e automática, sem linha cortada.
   - AUTO: com `autoTargetFps` acima do que a máquina faz na arena, a linha de qualidade mostra primeiro `alívio`
     (mesmo perfil) e só depois a descida de perfil.

Envie `run/teste-luz/calamidade-luz.txt` e as capturas `f3_arena_*`/`f4_arena_*`.

### Part 13 — Trail & Ribbon API (0.16.0, RTX 4060) (English)

Native trails (Combat VFX phase 1). Full chapter and the reasoning behind each step:
[TRAILS-0.16.md](TRAILS-0.16.md#physical-gpu-procedure-rtx-4060). Software-rendering results already recorded in
[VALIDACAO.md](VALIDACAO.md) prove correctness only; this part measures a physical GPU.

1. Install `calamidade_awakening-0.16.0.jar`, `vfx-sample-1.15.0.jar` and RimuLib 1.3.0. 1920 × 1080, VSync off,
   render distance 12, Fancy graphics, a flat creative world at night (`/time set 18000`).
2. **Idle:** no effect active; F7 page 4 must say "none resident (no cost)"; `/calamidade_client record 20` and compare
   with the same run on 0.15.0 (expected: identical within noise).
3. **Demos (visual):** `/vfxsample trail sword`, `projectile`, `dash`, `spiral`, `orbit`, `textured`, `fade`,
   `discontinuity`, `integration`; check: the sword trail follows the arm and covers the swept area, the projectile
   trail fades after the arrow lands, the discontinuity shows no ribbon across the jump, the fade clears at once at
   tick 95. Screenshot each with F1.
4. **Profiles:** from one spot and look, for F8 = LOW, BALANCED, HIGH, ULTRA: `/vfxsample trail stress 192 spread`,
   wait 5 s, `/calamidade_client record 20`, F7 page 4 screenshot; then `clustered`; `/vfxsample trail stop`.
5. **Combat mix:** `/vfxsample coverage arena` + `/vfxsample trail sword` + `/vfxsample trail integration` every 4 s;
   record 20 s per profile.
6. Record per run: p50/p95 frame time, F7 trail CPU ms, segments, draw calls, simplified/rejected, and whether any
   trail flickered, popped or changed reach between profiles (expected: LOW simpler, never empty; no oscillation).

<a id="cap29"></a>

## 29. Validação, medições e limites

### 0.16.8 Particle Engine (English)

Session of 2026-12-03, Calamidade Cloud container (Java 21, Gradle 9.2.1, RimuLib 1.3.0, glslang, 4 shared vCPUs,
Mesa llvmpipe under Xvfb). Base `196fd0b` (0.16.7 with the decal receiver fix). Everything below was **executed in this
session**. Chapter: [PARTICLES-0.16.8.md](PARTICLES-0.16.8.md).

* **Gradle**: `./gradlew apiDocs`, then `./gradlew build dist` and `./gradlew -p examples/vfx-sample build` green
  (`checkBudget` with `ParticleCheck`, `checkShaders` (trail shader with the particle row flag), `checkApiDocs`,
  `checkApiCompat`, `checkModVersion`: engine 0.16.8, sample 1.16.5 requires [0.16.8,0.17.0)).
* **Pure** (`./gradlew testParticles`): **38 149 checks** (API validation and limits, determinism, shapes, ballistic
  motion against fine integration, exact emission schedule, budgets, registration and wiring); analytic motion of
  10 000 particles 0.29 ms (best of 30, JIT warm).
* **In game** (`xvfb-run -a ./gradlew testParticlesGame`, after `./gradlew testeJogo` to create the world): **79 checks,
  0 failed** in the final run (three earlier runs found a stale idle allocation counter, a too-coarse image metric for
  thin sparks and a hero camera angle; fixed). Measured numbers and their limits: [PARTICLES-0.16.8.md, section
  9](PARTICLES-0.16.8.md#9-measured-results-software-rendering).
* **javap** (rule 4), new uses: `net.neoforged.neoforge.client.event.RenderFrameEvent$Pre` (test only),
  `ParticleEngine.createParticle(ParticleOptions, double×6)` returning `Particle`, `Particle.setLifetime(int)`,
  `ParticleEngine.countParticles()` returning `String`, `LevelRenderer.getLightColor(BlockAndTintGetter, BlockPos)`,
  `LightTexture.block/sky(int)`, `ClientLevel.getSkyDarken(float)`.
* **Not tested here**: a physical GPU, two real players (late join is covered by the pure reconstruction checks only),
  shaderpacks and alternative renderers, visual and artistic approval.

### 0.16.7 Decal & Surface FX (English)

Session of 2026-12-03, Calamidade Cloud container (Java 21, Gradle 9.2.1 cache, RimuLib 1.3.0, glslang, 4 shared
vCPUs). Base `0b1cfcf` (0.16.6). Everything below was **executed in this session**. Chapter:
[DECALS-0.16.7.md](DECALS-0.16.7.md).

* **Gradle**: `./gradlew apiDocs`, then `./gradlew build dist` and `./gradlew -p examples/vfx-sample build` green
  (`checkBudget` with `DecalCheck`, `checkFrustum`, `checkShaders` (32 shaders, terrain pass with the decal include),
  `checkApiDocs`, `checkApiCompat`, `checkModVersion`: engine 0.16.7, sample 1.16.4 requires [0.16.7,0.17.0)).
* **Pure** (`./gradlew testDecals`): **261 checks**. API validation and limits (33), decal frame: ground, wall,
  ceiling, yaw, roll, span axes (18), projection weight: footprint, depth, normal filter, softness, round/rectangle and
  their GLSL mirror (156), life envelope, persistence, cancellation and cooling color (36), admission: caps per
  profile, tier before distance, HERO lift (10), shader includes and uniforms (8).
* **Dedicated server** (`./gradlew testeJogo -PtesteMods=<folder with vfx-sample-1.16.4.jar>`): **106/106**. Registers
  every Surface FX Lab definition (decals validated against their timelines at registration) and runs every Terrain
  Lab demo with the decal changes (crater, trench, shockwave) to completion.
* **Client in game** (`xvfb-run -a ./gradlew testSurfaceGame`, Mesa llvmpipe 1280 × 720, BALANCED/HIGH/LOW, render
  distance 8, flat world at night): **48/48 on the final run** (report `run/test-surface/calamidade-surface.txt`,
  13 captures in `run/test-surface/screenshots/`). Checked: inactive frame before and after the lab (no decal, **no
  fullscreen pass**); every demo draws decals, changes the image and resolves the addon textures (sigil, claw, glyph
  sheet) from the shared atlas; stop cancels a running instance's decals; `aftermath` keeps 4 decals drawn after its
  60-tick instance ended (the pass runs for the residue alone), `SurfaceDecals.clear()` removes them and the pass stops;
  the HERO attack draws 7 decals and keeps 5 persistent scars after its natural end; teleporting 4 000 blocks away
  drops the aftermath (chunk unloaded on the client); stress 16 (128 decals in 16 overlapping cells) draws exactly the
  cap on each profile (HIGH 48, BALANCED 32, LOW 16; the rest counted "over cap") in one shared pass.
* **Stress comparison** (llvmpipe, trend only, not a GPU claim): inactive 24.5 ms per frame, stress 16 at LOW 66.7 ms,
  at HIGH 116.7 ms (same session; the inactive figure varied 21.6 to 44.5 ms between measurements of the same scene).
* **Defects found by the in-game runs and fixed before the final run**: (1) the server sends the same end packet for a
  natural expiry and for a stop, so every natural end cancelled the decals (no aftermath): the client now treats an end
  within 20 ticks of the expiry as natural (`StageScene.nearNaturalEnd`); (2) `ClientLevel.hasChunk` always returns
  true, so unloaded aftermath was never dropped: the check now asks the client chunk cache. The test itself was also
  corrected to clear previous aftermath between cases and to skip the stop check when a slow software frame let the
  instance reach its natural end first (one INFO line on the final run: `slash`, stopped at age 55 of 80).
* **Not run in this phase**: physical GPU, shaderpacks, translucent and fluid surfaces, two-client sync, Terrain Lab
  client captures; unchanged Beam, Sky, Material and Impact suites. No artistic approval is implied.

#### 0.16.7 receiver fix: surface-locked decals (English)

Same session, after the maintainer reported that mobs and later blocks received decals. Executed:

* `./gradlew apiDocs`, `./gradlew build dist` (checkApiCompat, checkApiDocs, checkShaders with the mask lookup),
  `./gradlew -p examples/vfx-sample build`: green.
* `./gradlew testDecals`: **313 checks** (new `decal.receivers`, 47: API defaults and refusals, capture bounds and
  probe count, a mob's surfaces in open cells, a block placed and removed, a property change kept, destroyed and
  replaced receivers invalidated, clean hole walls, progressive acquisition and its limits, projected-without-entities
  mode, pack/bit mirror of the GLSL lookup, growth keeping history, MAX_CELLS bounds; plus shader wiring checks).
* `xvfb-run -a ./gradlew testSurfaceGame`: **61/61** on the final run, including the five scenarios (mob 0.0007 vs
  projected 1.0000; placed block 0.0000, removal restores 99.9 %; hole 0.0000 with 4 cells invalidated; progressive pit
  0.4242 with acquisition, 0.0000 without; projected without entities 0.0009 on the mob). Figures and method in
  [DECALS-0.16.7.md](DECALS-0.16.7.md#10-validation). Captures `surface-receivers-*.png` in
  `run/test-surface/screenshots/`.
* `./gradlew testeJogo -PtesteMods=<folder with vfx-sample-1.16.4.jar>` (rebuilt sample, acquiring Terrain Lab decals):
  **106/106**.
* Earlier runs of this phase failed for test reasons, fixed before the final run: the camera had fallen onto the
  platform (now on a barrier block), the magenta test missed face-shaded walls, the decal's one-pixel edge shimmered
  into the "changed" set, a painted projected block is indistinguishable from the painted ground (now judged by the
  magenta kept), and one full run was slowed 3–4× by two stray game clients left from earlier runs (killed; that
  run's three timing failures did not recur).
* Not run: physical GPU, multiplayer with a second client (block updates arrive the same way, untested), chunk reload
  under a live decal, shaderpacks. No artistic approval is implied.

### 0.16.6 Advanced Terrain (English)

Session of 2026-12-03, Calamidade Cloud container (Java 21, Gradle 9.2.1 cache, RimuLib 1.3.0, glslang, 4 shared
vCPUs). Base `9005d25` (0.16.5). Everything below was **executed in this session**. Details and tables:
[TERRAIN-0.16.6.md](TERRAIN-0.16.6.md#9-validation).

* **Gradle**: `./gradlew build dist` and `./gradlew -p examples/vfx-sample build` green (`checkBudget` with
  `AdvancedTerrainCheck`, `checkFrustum`, `checkShaders` with the new terrain pass, `checkApiDocs` after `apiDocs`,
  `checkApiCompat`, `checkModVersion`: engine 0.16.6, sample 1.16.3).
* **Pure** (`./gradlew testTerrain`): fast planner equal to the dense reference entry for entry on 232 cases (2 964
  sections classified, 3 862 scanned); a large sparse shape the reference refuses is planned; schedule deterministic and
  ordered by wave; progression math and validation. Planner timings: crater r6 0.4 vs 0.3 ms, sphere r24 5.6 vs
  7.2 ms, crater r48 rough 56.5 vs 91.5 ms, rotated trench 8.9 vs 75.7 ms, crater r64 103.7 vs 203.6 ms (fast vs
  reference, worker thread).
* **Dedicated server** (`./gradlew testeJogo -PtesteMods=<folder with vfx-sample-1.16.3.jar>`): **106/106, two runs**. New:
  mid-front partial state (373 of 797 carved, 6/14 waves), radial order, progressive final carve = classic (797
  blocks), pause freezes clock and writes, 4 chunks kept loaded then all released, resume finishes, cancel at 108
  written with exactly 108 changed blocks and an exact undo, halt on instance end, overlap queue with revalidation,
  bedrock kept by a front, crater r32 progressive vs classic worst tick 6.8 vs 10.5 ms in one run and 18.2 vs 13.2 ms
  in the next (no ranking claimed; commit 30.6–39.3 vs 20.9–24.7 ms total, 613 vs 49 section packets), every Terrain Lab demo commits and finishes, `colossal` (551 828 planned) refused for
  volume on the default config. Large-crater 0.11 case: worst tick 21.9 ms (limit 50).
* **Not run in this phase**: client captures of the front (physical GPU and llvmpipe), two-client sync, protection
  mods; unchanged Beam, Sky, Material and Impact suites.

### 0.16.5 Advanced Beam & Trail (English)

Session of 2026-12-02, Calamidade Cloud container (Java 21, Gradle 9.2.1 cache, RimuLib 1.3.0, glslang, Xvfb + Mesa
llvmpipe). Base `8adc6f6` (0.16.4 integration). Everything below was **executed in this session**; nothing reused.

* **Gradle**: `./gradlew build dist` and `./gradlew -p examples/vfx-sample build` green (`checkBudget`, `checkFrustum`,
  `checkShaders`, `checkApiDocs`, `checkApiCompat`, `checkRecipes`, `checkModVersion`: engine 0.16.5, sample 1.16.2).
* **Pure** (`./gradlew testBeams`, also in `checkBudget`): 91 checks — API additions and enum order, straight,
  segmented (exact corners, partial reveal, retraction), spline (passes through its points, even arc-length spacing),
  arc (incl. vertical chord), helix/oscillation/jitter/taper/wave (ends attached, amplitudes bounded, deterministic
  rerolls), dynamic control points (a translated rig translates the path; degenerate and NaN input stay finite),
  adaptive tessellation (coverage, quality and request caps, curvature), strands and branches, admission plan (HERO
  first, primaries scaled before dropped, secondaries first to go), packing round trip and its GLSL mirror, no GLSL
  reserved word in `beams.fsh`, trail strands/cross-section/caps (defaults unchanged). CPU: ~0.5 ms per frame for 32
  curved primaries + 96 strands (this JVM).
* **WebGL preview** (`node scripts/previa_passes.cjs`, real `beams.fsh` + RimuLib `common.glsl`): `feixes`,
  `emissao_feixes`, `emissao_feixes_dia` pixel-identical between the 0.16.4 and 0.16.5 shaders (max difference 0);
  new scenes `feixes_caminho[_dia]` show a curved emissive beam with rayed flares, helix strands and a branching bolt
  occluded by the wall.
* **Defect found in game and fixed**: the first client run showed every beam missing; Mesa rejected the shader
  (`syntax error, unexpected PACKED_TOK`) because a parameter was named `packed`, a reserved word glslangValidator
  accepts. Renamed; `testBeams` now scans `beams.fsh` for reserved words. Also fixed: the F7 "Beam paths" line was not
  reset per frame (stale after the last beam).
* **In game** (`xvfb-run -a ./gradlew testBeamsGame`, new, one client launch after `testGame`): **46/46 PASS**. Idle:
  no row, no pass. `laser`, `curve`, `whip`, `branch`, `slash`, `orbital`: path rows drawn, image changed, strands
  (laser 2, whip 3) and branches (branch 9) on HIGH, `stop` removes the rows. HERO: 11 path rows in the charge, 10
  with 6 branches in the strike, natural end leaves no row and no pass. Pressure (stress 15 + a HERO, sampled in its
  strike): HIGH 87 rows / 1 531 points (cap 128 / 1 536), BALANCED 48 / 635 (64 / 640), LOW 11 / 118 (16 / 160); the
  HERO lance kept in every profile, the pass paid from the HERO pool; LOW drew no branch and dropped 20 secondaries;
  no primary had to be scaled. Cancel: a running orbital stops (rows 4 → 0). After the lab: no beam row, no path row,
  trail lane idle. Frame time (llvmpipe, trend only): idle 34 ms; stress 15 + HERO at LOW 375 ms (whole scene:
  15 cells with trails and lights, plus the HERO's impact, distortion and atmosphere).
* **Not run**: other in-game suites (the phase touches only beams, lights along beams, trails and the F7 line; no
  server, network, terrain or sky change), physical GPU, shaderpacks, multiplayer. Visual approval remains the
  maintainer's.

### 0.16.4 Material & Emission — integration (English)

Session of 2026-12-02, Calamidade Cloud container (Java 21, Gradle 9.2.1 cache, RimuLib 1.3.0 in `libs/`, glslang,
Xvfb + Mesa llvmpipe). Base `ea1344f` (tip of the experimental branch, nothing newer to preserve).

* **Applied as delivered**: `git am` of patches 0001–0004 reproduces the delivery tree `5cf4325` exactly (package
  checksums verified).
* **Gradle**: `./gradlew build testMaterials dist` and `./gradlew -p examples/vfx-sample build` green: `checkBudget`,
  `checkFrustum`, `checkShaders` (32 shaders, glslangValidator, fx shaders with the real RimuLib 1.3.0 `common.glsl`
  and `#include`s), `checkApiDocs`, `checkApiCompat`, `checkRecipes`, `checkModVersion`; `testMaterials` 8 859 checks.
* **Correction (one confirmed defect)**: `TrailFrame.build` sorted trails and primitives together by render state and
  spent the shared segment budget in that order; primitives (premultiplied, sorted with the covering states) could
  consume the segments the trail plan had reserved for HERO additive trails. Now both kinds are admitted by priority
  (HERO first) then distance against the shared budget before the state ordering; `PrimitiveMesher.quads` gives the
  exact quad count (checked equal to `mesh()` for 8 primitives × 4 profiles). No change when no primitive is resident.
* **In game** (`xvfb-run -a ./gradlew testMaterialsGame`, new): 68/68 PASS. Idle: no primitive, no bloom composite,
  0 ms lane preparation. `materials`, `plasma`, `electric`, `corona`, `geometry`, `lighting` at night and day:
  primitives drawn, image changed, one bloom composite whenever hosts bloom, nothing over the HIGH cap, release on
  `stop`. HERO strike: up to 11 primitives, natural end leaves no primitive and no pass. `stress 16`: HIGH and
  BALANCED 128/128 drawn (1 648 quads), LOW 48 of 128 (294 quads). No shader load error in the client log. Frame time
  (llvmpipe, trend only): idle 18.8 ms, stress 16 at LOW 107.7 ms.
* **JARs**: Gradle-built `calamidade_awakening-0.16.4.jar` and `vfx-sample-1.16.1.jar` replace the offline ones in
  `dist/` (same file set, identical resources; classes differ as compiler output); `dist/SHA256SUMS.txt` updated.
* **Not run** (out of scope of this focused integration): the other in-game suites, benchmarks, physical GPU,
  shaderpacks, multiplayer. Visual approval remains the maintainer's.

### 0.16.4 Material & Emission (English)

Session of 2026-11-30, base `ea1344f`. **0.16.3 Impact & Distortion: manually tested and approved by the maintainer
(performance satisfactory on an RTX 4060).**

**Environment.** Java 21; Gradle distributions, Maven Central, the NeoForge maven, CurseForge (RimuLib) and Mojang were
unreachable (proxy policy), so neither Gradle nor Minecraft could run. Git reads of the public repository worked; pushing
was not available, so the delivery is an integration ZIP (patch against `ea1344f`, JARs, docs, checksums).

**Alternative compilation (executed).** `javac` on the changed and new sources against the Gradle-built
`dist/calamidade_awakening-0.16.3.jar` (unchanged classes) plus compile-only stubs generated from the member references
the Gradle-built engine and sample JARs already make (JDK-internal ASM scan), a few hand-written generic stubs
(brigadier, event bus, RimuLib film types) and OpenGL/GLFW constants. Method checks:

* 80 unchanged engine classes and 4 unchanged sample classes recompiled this way are bytecode-identical (javap -c -p,
  constant-pool indices ignored) to the Gradle output.
* Reference closure: the new engine classes make 173 external references and the new sample classes 70; all already
  exist among the Gradle-built JARs' references (0 new). Invoke kinds (interface or class) come from those JARs.
* Internal links: 26 372 internal references of the 0.16.4 JAR (519 classes) and 31 728 of sample 1.16.1 + engine
  resolve; resources of both JARs are the repository resources (the 0.16.3 JAR's resources equal its source tree).
* JARs packed reproducibly (sorted, Gradle-like order, 1980-02-01 timestamps); content identical in layout to Gradle's,
  hashes differ from a Gradle build.

**Executed checks.** `ApiCompat` (0.16.4 vs 0.16.3 base: 202 classes, 2 561 members kept; vs 0.13.0 base: pass; self
test 7 cases); `ApiReferencia` regenerated without missing Javadoc (the generator reproduces the committed 0.16.3 file
byte for byte from the 0.16.3 JAR); `MaterialCheck` 8 827 checks; `EmissionCheck` 11 660; `ImpactDistortionCheck` pass;
`node scripts/material_preview.cjs`: trail, emission_bloom and emission_bloom_down compile and link as GLSL ES 3.00,
beams and lights compile against a stand-in for RimuLib's common.glsl, 54 GLSL/Java material probes within 2.6 × 10⁻⁶,
9 synthetic scenes and 9 lab frames drawn with the real trail shader from real Java geometry and rows (previews in
`docs/material-previews/`); full common registration of the Material Lab (46 primitives, beams, lights, trails,
atmosphere, distortions, impact frames) against the real 0.16.4 validation (caught and fixed a negative helix turn).

**Performance (trend only, no GPU).** CPU preparation of the 128-primitive stress (16 stellar bodies; sampling, meshing,
row packing): 0.23 ms per frame. SwiftShader WebGL2 at 1280 × 720, identical 64 plain emissive quads (rows without
0.16.4 flags): 0.16.3 trail shader 9.4–10.2 ms per draw, 0.16.4 shader 10.9 ms (within run-to-run noise to about +10 %);
128-primitive stress 180 ms per draw (fill-bound software rasterizer; heavy wide halos). Idle: no primitive and no trail
returns before any build, upload or draw.

**Not executed.** Gradle build and checks (`build`, `checkShaders` with glslangValidator, `checkBudget` as a whole —
several of its groups need real Minecraft classes, `TrailCheck` registration, `LightCheck`), any Minecraft client or
server run, in-game tests, physical GPU measurements, shaderpacks, two clients. No visual approval is claimed.

### 0.16.2 hotfix B — celestial motion and anchoring (English)

Branch `claude/elegant-davinci-pe8a54` (from `e143887`). Environment: the Calamidade Cloud container, Java 21, Mesa
llvmpipe under Xvfb, 1280 × 720. Chapter: [SKY-0.16.2.md](SKY-0.16.2.md), section 9.

**Executed in this session (final state of the code)**

| Check | Result |
|---|---|
| `./gradlew build dist` (checkBudget with the new `SkyMotionCheck`, checkApiDocs, checkApiCompat, checkRecipes after `syncRecipes`, checkModVersion) | green |
| `./gradlew -p examples/vfx-sample build` (VFX Sample 1.15.4) | green |
| `xvfb-run -a ./gradlew testCelestial` | **60 / 60** (56 of 0.16.2 plus the orbit and profile-orbit checks) |
| `xvfb-run -a ./gradlew testStars` / `testImages` (SkyObjectsFrame and SkySprites changed on the motion path) | **20 / 20** / **25 / 25** |

**SkyMotionCheck (pure) proves:** the orbit point equals the celestial custom-orbit formula (and `CelestialMath.onOrbit`
now returns it); `orbit(24000)` is the vanilla sun path; period, speed, phase, retrograde and node; orthonormal
right-handed frames; "right" is the direction of travel; relative offsets keep their angle; satellites stay on their
ellipse, with the upper half behind for a positive inclination; a ringed planet's follower reuses the planet's frame
object (one calculation); a field follows the moon's resolved direction; visibility and rotation inheritance; same-group
lookup first; missing parents, cycles (two-node and self) and chains past `MAX_DEPTH` fall back, identically for six
shuffled visiting orders; builders keep the legacy behavior without a motion.

**testCelestial orbit scenario proves:** 8 sky objects resolved by the hierarchy with 0 fallbacks; the ringed giant is
drawn exactly where `SkyMotionMath` puts it (center pixel differs from the sky beside it) at two moments 300 ticks apart
(the giant moved 30.0 degrees at 20×: render and math in step); the profile state `orbits` of the test dimension draws
its planet where the world-clock orbit math says. Captures: `celestial_orbits_giant_0/1` (rings attached, moonlet,
orbit path), `celestial_orbits_moon_constellation_night`, `celestial_orbits_wide`, `celestial_orbits_profile`.

**Found and fixed during the phase:** the test world's day cycle is frozen, so the first run proved position but not
motion (0 degrees between shots); the scenario now advances `/time` between them. The constellation's stars were too
faint next to its lines (demo magnitudes raised).

**Not executed:** `testGame` (no server, network or common-registration change), `testSky`, `testBackdrop`, `testLight`,
`testBoss`; no physical-GPU capture.

### 0.16.2 Sky Engine visual refinement (English)

Branch `claude/elegant-davinci-pe8a54` (from `508f068`). Environment: the Calamidade Cloud container, Java 21, Mesa
llvmpipe under Xvfb, 1280 × 720 (software rendering: correctness and appearance, never GPU performance). Chapter:
[SKY-0.16.2.md](SKY-0.16.2.md).

**Executed in this session (final state of the code)**

| Check | Result |
|---|---|
| `./gradlew build dist` (checkBudget with `CelestialCheck` extended to the new API, checkShaders, checkApiDocs, checkApiCompat, checkModVersion, checkFrustum) | green |
| `./gradlew -p examples/vfx-sample build` (VFX Sample 1.15.3 against `dist/calamidade_awakening-0.16.2.jar`) | green |
| `node scripts/objetos_composicao.cjs` (checkObjectComposition; sprite and nebula shaders changed) | **43 / 43** after the harness learned the 0.16.2 sprite rows (it first failed 10 image probes with 8-texel rows: missing body texels meant surface 0, a harness gap, not an engine bug) |
| `node scripts/referencia_ceu.cjs` (checkSkyReference) | **47 / 47** scenes identical to the references |
| `xvfb-run -a ./gradlew testGame` | **82 / 82** after the harness fix below (it could not start before: see below) |
| `xvfb-run -a ./gradlew testCelestial` | **56 / 56** (52 of 0.16.1 plus the garden and luminosity scenario) |
| `xvfb-run -a ./gradlew testStars` / `testImages` (SkyObjectsFrame and the sprite path changed) | **20 / 20** / **25 / 25** |

**Failures found and fixed during the phase**

- *testGame did not start (pre-existing since 0.16.1 part B):* `CalamidadeTeste` called `CelestialScript.registerCommon()`
  on the dedicated server, and loading `CelestialScript` pulled a client class ("invalid dist DEDICATED_SERVER"). The
  common effects moved to `CelestialCommon`; reproduced at the base commit before the fix.
- *Client crash in the first testCelestial run:* `Uniform.set(2, 3, 1, x)` with int arguments chose the integer
  overload of a float uniform (NPE on `intValues`). Fixed with float literals (all new `set` calls checked).
- *A rim filled the whole disc:* Emission's halo is full under the core width, so `coreWidth(.9f)` lit the entire body
  cyan (visible in the captures). Round bodies now read `Emission.across` as a radial profile; image `brightness` scales
  only the body's own light.
- *A flawed probe:* the first star-occlusion probe compared "sparkle" inside the bodies and was fooled by crater
  detail (FAIL 33 vs 1). Replaced by a two-frame probe over twinkling stars with a negative control on open sky:
  solid body 0/255 change, open sky 11/255.

**testCelestial — garden scenario, what is proven**

- Solid replacements (the garden's square sun and moon, `surface(1)`) are drawn among the sky objects: the `ordered`
  counter increments, the stage does not draw them.
- A solid image hides the dense, twinkling star field behind it (no change between frames) while the probe sees the
  stars twinkle on open sky; the additive body of the comparison lets them through (capture).
- Captures for the artistic record: `celestial_garden_giant`, `_dark_world`, `_wide_east`, `_wide_west`, `_moon`,
  `_sun_day`, `celestial_luminosity` (run/test-celestial/screenshots).

**Not executed / reused:** `testSky`, `testBackdrop`, `testLight`, `testBoss`, `testTrailsGame` were not run (the phase
did not change the code they exercise beyond an added BackdropFrame query used only by ordered bodies); their last
results are those of 0.16.1. No physical-GPU capture or shaderpack validation (ROADMAP).

### 0.16.1 Celestial — independent sun and moon overrides, hotfix part B (English)

Branch `claude/elegant-davinci-pe8a54` (from `b499446`, part A). Environment: the Calamidade Cloud container, Java 21,
Mesa llvmpipe under Xvfb, 1280 × 720 (software rendering: correctness, never GPU performance). Chapter:
[CELESTIAL-0.16.1.md](CELESTIAL-0.16.1.md).

**Conclusions checked with javap / sources (rule 4)**

- `LevelRenderer.renderSky(Matrix4f, Matrix4f, float, Camera, boolean, Runnable)` (21.1.267) calls
  `BufferUploader.drawWithShader(MeshData)` three times in the NORMAL sky: offset 531 sunrise fan (ordinal 0), 760 sun
  (ordinal 1), 956 moon (ordinal 2); the stars are a `VertexBuffer` drawn after the moon. `MeshData` is `AutoCloseable`
  (a skipped draw must close it). `ShaderInstance` (1.21.1) does not apply a JSON `blend`: core shaders set their blend
  through `RenderSystem`. MixinExtras 0.5.5 ships with NeoForge 21.1 (`@WrapOperation`); NeoForge runs Mojang names
  in production, so the mixin needs no refmap.

**Executed in this session**

| Check | Result |
|---|---|
| `./gradlew build` (checkBudget with the new `CelestialCheck`, checkFrustum, checkShaders: 28 shaders incl. the new core `celestial` and the changed `sky.fsh`, checkApiDocs, checkApiCompat against 0.12.0 and 0.13.0, checkRecipes, checkModVersion) | green |
| `./gradlew -p examples/vfx-sample build` (VFX Sample 1.15.2 against `dist/calamidade_awakening-0.16.1.jar`) | green |
| `xvfb-run -a ./gradlew testCelestial` (new, one client launch) | **52 / 52** after two harness corrections (see below) |
| `./gradlew checkSkyReference` (+ `checkBackdropComposition`, `checkObjectComposition`) — `sky.fsh` changed (eclipse) | green: the 0.12 reference scenes unchanged (the eclipse path without a replacement is the same code) |
| `xvfb-run -a ./gradlew testBackdrop` (SkyFrame/BackdropFrame changed) | 34 / 34 |
| `xvfb-run -a ./gradlew testSky` (sky layers, eclipse, profiles) | 20 / 20 |
| `xvfb-run -a ./gradlew testLight` (deferred regression from part A, run once) | 17 / 17 |
| `xvfb-run -a ./gradlew testGame` (needed for the client test worlds) | 81 / 82: the one FAIL is the timing threshold of the large-crater cost (worst tick 67.2 ms on llvmpipe, `calamidade_teste:grande`); server and terrain code are untouched by this phase |

**testCelestial — what is proven**

- *Suppression at the original stage, not covering:* with `hide_sun` the stage counters show the vanilla sun draw
  reached and skipped every frame (`skipped` = `hookSun`), `celestialAtStage()` is true and **no sky pass is queued**
  (`PerfOverlay.skyPass() == false`): no post-process exists that could subtract or cover the body. The pixel at the sun
  equals the open sky (≤ 10/255) and no silhouette exceeds the sky brightness in a 140-px box.
- *No vanilla remnant under a replacement:* a black-tinted additive replacement (draws, adds no light) leaves exactly the
  open sky where the vanilla sun was, while the `replaced` counter increments.
- *Unchanged sky:* gradients (day), stars and night sky (away from the moon), sunrise and sunset colors beside a
  replaced sun: mean difference ≤ 2–3/255 against vanilla captures from the same camera.
- Independent sun and moon (`hide_moon` keeps the sun pixel-identical), lunar phases (full vs new cell follows the
  game's phase for the vanilla 4 × 2 sheet and a custom 4-cell sheet; the game's moon phase untouched), rain (weather 1
  = identical to no sun; weather 0 shines through), fixed and custom inclined orbits, `ALPHA` void moon darker than the
  sky, emissive halo, animated sheet.
- Transitions: a 220-tick `transition` loop never loses the body; `stop` fades back (partial vanilla shares observed)
  to the vanilla image (≤ 6/255 at the center, ≤ 2/255 mean). Limitation of the probe: at day the sun center saturates
  at 255 for both bodies, so the "no gap" pixel test is weak there; the layered-share sum (= 1 at every weight) is
  proven in `CelestialCheck`.
- Eclipse: totality darkens the replaced sun's center to black; at night with a **fixed** replacement the eclipse
  follows the replacement's direction and the center stays ember-red before totality (the eclipse painted no sun).
- Backdrop: over an opaque background with `vanillaSunMoon(true)` the vanilla share redrawn is 0 and the replacement is
  redrawn (`redrawn` counter, red-dominant center).
- Blindness: neither the stage nor the after-sky fallback draws anything. Missing texture: one warning, vanilla sun
  identical to the baseline. Precedence: a priority-100 `VANILLA` override restores the sun over a replacement.
  World event (SERVER scope) replaces the sun. Resource reload: replacements draw again. Nether: nothing drawn. Test
  dimension profile: replacement at the stage; `vanillaSky(false)`: drawn after the sky (`fallback` counter).
  Returning to the Overworld and relogging: vanilla bodies, nothing carried over.

**Harness corrections during the session (not product changes):** the client receives the time only every 20 ticks,
so aiming now uses the server's time and waits 30 ticks; demos start from a clean state; additive bodies saturate to
white against the day sky, so color checks run at night or on unsaturated regions; the sunrise box was moved above the
horizon (the first capture had terrain loading in). **One product bug was found by the in-game run and fixed:** bodies
on custom or fixed orbits were wound opposite to the vanilla quad and back-face culled; they now wind like it.

**Reused / not executed:** Emission and trail results of part A (`b499446`) are reused (Light Engine, Trail API and
Emission API untouched). Not executed: shaderpacks (Iris/Oculus), third-party sky mods, physical GPU captures, a
dedicated server with two clients (no packet changed; overrides use the existing synchronization).

### 0.16.1 Emission — emissive rendering hotfix, part A (English)

Branch `claude/elegant-davinci-pe8a54` (from `ca499e3`, 0.16.0). Environment: the Calamidade Cloud container, Java 21,
Mesa llvmpipe under Xvfb, 1280 × 720 (software rendering: correctness and trends, never GPU performance).

**Executed in this session**

| Check | Result |
|---|---|
| `./gradlew build` (checkBudget with `TrailCheck` and the new `EmissionCheck`, checkFrustum, checkShaders incl. `trail`, `emission_bloom`, `emission_bloom_down`, `beams`, `lights` with `calamidade_emission.glsl`, checkApiDocs, checkApiCompat, checkRecipes, checkModVersion) | green |
| `./gradlew testEmission` | 11 600+ checks: falloff continuity and monotonicity (1/1000 steps), tone identity below the knee, C1 knee, hue kept from 1× to 100×, per-channel clipping shown to lose the hue, white-hot monotone and bounded, NaN and negative inputs, sRGB round trip, linear-light gradients without the 50% mid dip of display-space interpolation, profile continuity across core and halo, offset, independent core and halo, API validation and tracks, hosts' `validate`, halo geometry (same segments, widened by 1 + spread, same center line, sweep base fixed), quality scaling, identical GLSL copies |
| `./gradlew dist`, `./gradlew -p examples/vfx-sample build` | green (engine 0.16.1, VFX Sample 1.15.1 against `[0.16.1,0.17.0)`) |
| `xvfb-run -a ./gradlew testGame` | green (prepares the world for the client tests) |
| `xvfb-run -a ./gradlew testTrailsGame` (all cases, final round) | **102 passed, 0 failed**: idle, demos, examples, fade, lifecycle, culling, integration, profiles, reload, dimension, relog and the new `emission` case |
| `node scripts/emission_preview.cjs` | same-camera WebGL sheet of the real trail and bloom shaders, `docs/emission-previews/webgl-trails-0161.jpg` |
| `node scripts/previa_passes.cjs emissao_feixes emissao_feixes_dia emissao_cookie emissao_cookie_dia feixes cookie_runas` | rendered; the 0.9 and 0.15 scenes (`feixes`, `cookie_runas`) still render through the modified passes |

**The `emission` in-game case** (`run/test-trails/screenshots/emission_*`): every lab demo at night and at day from the
same place and look; legacy and emissive trails drawn in the same frame; exactly one bloom composite per frame for every
blooming demo and for 64 blooming trails (glow draw calls ≤ trail draw calls); no glow pass when no trail asks for
bloom; LOW keeps the emissive composition and drops the bloom, BALANCED and ULTRA composite; drawn behind a stone wall
(depth shared with the glow); three beams, three projectors, and trail + beam + two environmental lights in one frame;
non-emissive trails stay on the 0.16.0 path (no row, no glow); nothing emissive and no composite after stop; and a pixel
probe: the night sky above every blooming capture stays dark.

**Measured (llvmpipe, trends only)**

| Scene | Frame | CPU prepare |
|---|---|---|
| 64 plain trails, HIGH | 30–38 ms | 0.6–1.9 ms |
| 64 emissive trails with bloom, HIGH | 98–164 ms | 1.2–13 ms (noisy: llvmpipe rasterizes on the same CPU) |

Per-pixel work (heavier trail fragment, halo fill, the glow draw, the downsample chain and the full-screen composite)
dominates on a software rasterizer. Caching the per-trail tables cut the emission CPU preparation from 5.7 ms to about
1 ms in the run right after the change. Physical GPU cost is **pending** (maintainer's manual test).

**Found and fixed during validation**

* The first in-game run drew the block atlas over the screen wherever bloom ran: `BufferUploader.drawWithShader` calls
  `setDefaultUniforms`, which resets `Sampler0..11` from `RenderSystem.getShaderTexture` (checked with `javap`), so a
  texture set with `ShaderInstance.setSampler` before it is replaced. Fixed with `RenderSystem.setShaderTexture(0)` around
  the full-screen draws and `GlStateManager._bindTexture` for every bind; the WebGL preview could not show it, the night
  sky probe now guards it.
* WebGL preview: the exponential tone shoulder flattened bright beams (now Reinhard); emissive lights read the light
  color as linear and toned before attenuation (now linearized body, tone of color × attenuation, cookie coverage after
  the tone); a box `glGenerateMipmap` bloom lumped along moving lines (now a 13-tap downsample chain); trail intensity
  multiplied core and halo by `i^2.2` (now linear).
* In game: a symmetric sweep halo crossed the pivot and folded quads into radial seams (now past the tip only).
* `Light.intensity` is capped at 8: the lab's first cookie demo (×12) failed mod loading; the demo uses ×4 / ×4 / ×8.
* Test timing: `sword` (Trail Lab, no emission, sampling untouched) waited 50 client ticks for a server-driven arm pose.
  On the untouched 0.16.0 commit it passed 2/2 (11 samples); on 0.16.1 it passed 1/3 (2 samples when it failed, the arm
  still at rest in the capture). It now waits on the server clock: 2/2 passes (8–10 samples), and passed in the final
  round. Recorded as a test timing fix, not a trail change.

**Reused, not executed:** `testLight` (the Light Engine benchmark) and `checkSkyReference` were not run: the lights pass
changed only behind the new emission code bit (lights without an emission run the same instructions) and sky and
atmosphere were not touched. **Pending:** physical GPU measurement, final artistic approval, Sodium/Iris and Fabulous
graphics with the glow buffer.

### 0.16.0 Combat VFX phase 1 — Trail & Ribbon API (English)

Branch `claude/elegant-davinci-pe8a54` (from `da968eb`, 0.15.0 stabilization). Environment: the Calamidade Cloud
container, Java 21, Mesa llvmpipe under Xvfb (software rendering: correctness and trends, never GPU performance).

**Executed in this session**

| Check | Result |
|---|---|
| `./gradlew build` (checkBudget with `TrailCheck`, checkFrustum, checkShaders incl. the new `trail` core shader with the game's `fog.glsl`, checkApiDocs, checkApiCompat, checkRecipes, checkModVersion) | green |
| `./gradlew testTrails` | 828 checks pass (geometry, sampling, life cycle, budget); MEASURE mesher ~0.19 µs/segment, 16 640 B per 256-sample history, ULTRA buffer 1 968 KiB at cap |
| `./gradlew -p examples/vfx-sample build` (1.15.0 against `dist/calamidade_awakening-0.16.0.jar`) | green |
| `./gradlew testGame` (server, Terrain API, two runs) | 82 checks pass |
| `xvfb-run -a ./gradlew testTrailsGame` | 60 checks pass (final code; captures in `docs/trail-previews/`); MEASURE lines below |
| `xvfb-run -a ./gradlew testOrphans` | 10 checks pass |
| `xvfb-run -a ./gradlew testLight` | 17 checks pass (functional script + captures + short measure) |

`testTrailsGame` MEASURE (stress 192 trails in 48 instances, llvmpipe; trends only):

| Profile | spread: rendered / rejected by count cap / segments / draws / CPU prep | clustered |
|---|---|---|
| LOW | 64 / 128 / 818 / 1 / 0.80 ms | 64 / 128 / 819 / 1 / 1.19 ms |
| BALANCED | 128 / 64 / 1 664 / 1 / 1.04 ms | 128 / 64 / 1 664 / 1 / 1.73 ms |
| HIGH | 192 / 0 / 3 120 / 1 / 1.57 ms | 192 / 0 / 3 168 / 1 / 2.86 ms |
| ULTRA | 192 / 0 / 7 536 / 1 / 2.38 ms | 192 / 0 / 7 584 / 1 / 2.61 ms |

All drawn trails were simplified (level ≥ 1) at every profile on this CPU: the governor reacts to the slow container
CPU, as designed; a desktop CPU is expected to stay at level 0 at HIGH/ULTRA (to be confirmed on the RTX 4060).

**Findings fixed during validation**

- `end_effect` is sent for stops, natural ends, anchor removal and range exits; clearing on every `end_effect` cut a
  projectile's trail the moment the arrow was removed. The client now classifies the end (natural end, anchor gone
  one frame later, out of range → fade; otherwise a cut).
- A sustained effect stopped while its loop was in its last ticks would have been taken for a natural end; the
  classification now requires a release for sustained effects.
- The first in-game run reported placed scenes as "culled": the test player fell to the ground after the teleport,
  so scenes placed at y = 6 were above a camera pitched 25° down. The culling was right (debug log of bounds and
  camera, `-Ptrails.debug=true`); the test framing was fixed.
- The stress command counted against the player's 16-instance source limit (only 16 instances); it now uses the script
  source (48 instances, 192 trails).

**Not executed / pending:** physical GPU benchmark (procedure: `TESTE-REAL.md` part 13), Sodium/Iris, Fabulous
graphics, two clients on a dedicated server, GeckoLib (the generic capture mechanism was validated with vanilla model
parts: armor stand and iron golem arms). Other in-game suites (`testSky`, `testBackdrop`, `testStars`, `testImages`,
`testBoss`, `testAtlas`, `testMeasure`, `checkSkyReference`) were not rerun: the phase does not change sky, atmosphere,
post shaders, Atlas or boss code; their last results stay as recorded below for 0.15.0.

### 0.15 Light Engine — stabilization (English)

Same branch, Mesa llvmpipe under xvfb (software rendering). **No physical GPU benchmark and no multiplayer test were
run**; the user's manual RTX 4060 testing was satisfactory, formal GPU benchmarks remain pending. Results below are from
this session, on the final code unless noted.

| Test | Result |
|---|---|
| `./gradlew build` (includes `check`) | green |
| `checkBudget` | green (all pure checks, including `LimitsCheck`, `CoverageCheck`, `ScenarioCheck`, `NoticeCheck`) |
| `checkFrustum` | green, with 14 new light culling checks (see `docs/LUZ-0.15.md`, "Stabilization") |
| `checkApiCompat` | green: 0.12.0 base 89 classes / 1038 members, 0.13.0 base 113 / 1242; nothing removed |
| `checkShaders` | 21 shaders compiled with glslangValidator |
| `checkApiDocs` | green after `apiDocs` (one Javadoc line: `Bosses.Handle.alive()`) |
| `checkRecipes` | green |
| `checkModVersion` | engine 0.15.0, vfx-sample 1.14.2 requires `[0.15.0,0.16.0)` |
| `./gradlew -p examples/vfx-sample build` | green (1.14.2) |
| `xvfb-run -a ./gradlew testGame` | **82/82** |
| `xvfb-run -a ./gradlew testLight` (default) | **17/17** (was 16/17): culling check `[1, 1, 0, 0, …]` (requested 1, culled 1, nothing textured) |
| `xvfb-run -a ./gradlew testLight -Pluz.modo=fase3` | **19/19** |
| `xvfb-run -a ./gradlew testLight -Pluz.modo=fase4` | **23/23** |
| `xvfb-run -a ./gradlew testOrphans` | **10/10** on the final code. Before the fixture fix: 8 pass, 1 fail ("dono: Sentinela na fúria", 3 of 3 runs with the 1.14.2 sample); the reference commit `f1d1c29` and the culling fix with the 1.14.1 sample passed 10/10. A diagnostic run showed the fixture picking the Sentinel killed by the previous case, still attached in its `derrota` (death) phase |

**Commands.** A standalone Brigadier parse over the real command tree of the built `vfx-sample-1.14.2.jar` resolved 17
paths, English and legacy: `light runes` / `luz runas`, `light load 128 same spread` / `luz carga 128 mesmo espalhado`,
`light stop`, `coverage arena` / `cobertura arena`, `coverage stress 64 grid`, `recipe stop` / `receita stop`,
`event eclipse start` / `evento eclipse start`, `boss` / `chefe`, `boss crater on` / `chefe cratera on`, `sky normal`.
The in-game tests above drive the legacy aliases (`luz`, `cobertura`, `chefe`, `evento`, `ceu`, `receita`, `dimensao`).
`./gradlew tasks --all` lists the English tasks and their Portuguese aliases.

**LOW notice.** Automated: `NoticeCheck` (manual LOW, cooldowns, no repeat while LOW, AUTO entry, oscillation, re-arm,
opt-out path). Code paths: F8 (`cycleQuality`) and the Atlas buttons both call `FrameCoordinator.select`, AUTO goes
through `FrameCoordinator.frame`; the opt-out `quality.lowQualityWarning` is read before any message; the notice is
three chat lines (no screen, no pause). **Visual check in a real client: pending.**

**Integration audit (focused).** Budgets unchanged and consistent with the shader (24 mask bits × 8 words = 192 =
`FrameLimits.MAX_LIGHTS` = light rows); atlas released on resource reload (`testLight`) and on logout
(`ClientHooks.loggedOut`); no repeated uploads (`testLight`); missing cookie falls back without a crash (`testLight`);
CRITICAL reticles kept (`fase4`). No other concrete defect found; no refactoring done.

**Known, not changed:** `docs/MANUAL-GERAL.md` is stale (regenerating it changes ~950 lines of earlier chapters); it is
left for a separate docs pass. Not run: `testClient`, `testSky`, `testStars`, `testImages`, `testBackdrop`, `testBoss`
(sky, terrain and boss code did not change), GPU benchmarks, two-player tests, shaderpacks and alternative renderers.

### 0.15 Light Engine — phase 5: final quality budgets, English, rebranding preparation (English)

Same branch and environment as phase 4 (**Mesa llvmpipe, software rendering; no physical GPU measurement in this
phase**). The user's manual tests on an RTX 4060 were satisfactory and are enough to continue development, but formal
GPU benchmarks have not been completed or submitted: the phase 5 budgets are requested defaults, not validated
performance targets. Focused validation only; sky, terrain writer, boss and shader code did not change (only text in
`scripts/novo_efeito.py`'s generated shader), so `checkSkyReference`, `testSky`, `testStars`, `testImages`,
`testBackdrop`, `testBoss`, `testOrphans` and `testClient` were not repeated (earlier results reused).

| Test | Result |
|---|---|
| `./gradlew build` | green: `checkBudget` (with the new `ScenarioCheck` and `NoticeCheck`, updated `LimitsCheck` and `CoverageCheck`), `checkFrustum`, `checkShaders` (21 shaders), `checkApiCompat` (0.12.0: 89 classes / 1038 members; 0.13.0: 113 / 1242; nothing removed), `checkApiDocs` (regenerated with English headings), `checkRecipes`, `checkModVersion` (engine 0.15.0, vfx-sample 1.14.1) |
| `./gradlew -p examples/vfx-sample build` | green (1.14.1) |
| `checkShaders` with a freshly scaffolded effect (`novo_efeito.py vfxsample solar_ray --card`, then removed) | 22 shaders compiled; the scaffolded Java compiled against the 0.15.0 JAR without edits |
| `./gradlew testGame` (`testeJogo`) | **82/82** (run here; needed network once to resolve `DevLaunch`); includes `/calamidade world list` showing the translated `loop` state |
| `xvfb-run -a ./gradlew testLight -Pluz.modo=fase4` | **23/23** with the phase 5 budgets (in-game caps LOW 32/24 read back from the config); arena in four profiles with and without coverage, LOW with 1 drawn effect, restore defaults, stability, memory, CRITICAL reticles 60/60 ticks, mixed lighting LOW and ULTRA (ULTRA: 48 of 48 cookies sampled), cinematic, clustered overload, life cycle, F7. Uses the Portuguese command aliases throughout (`luz carga`, `cobertura arena`, `evento eclipse`…), so it also proves legacy command compatibility in game |
| `xvfb-run -a ./gradlew testLight` (default mode) | **16/17**: LOW budget check passes with the new values (24 cookies sampled at most, lights over 32 dropped); **FAIL** "culling: a light outside the frustum is discarded before the cap" (`[1, 0, 0, 1, …]`: the runes projector behind the camera is not culled). The **same check fails on the phase 4 commit `9dbe7ff`** (16/17, `[1, 0, 0, 1, 0, 96, …]`), run in a separate worktree in this session: it predates phase 5 (this mode was last recorded passing at phase 1) and is left open; it was not hidden or changed |

**Budgets.** `LimitsCheck`: LOW 32/24, BALANCED 80/60, HIGH 176/132, ULTRA 192/192; safety maxima 192/192; cookies applied
never above lights. **Migration.** `CoverageCheck`: phase 4 lights (24/64/128) and cookies (16/48/96/128) are earlier
defaults; LOW 20 lights, LOW 12 cookies, HIGH 100 cookies, ULTRA 64 cookies and ULTRA 160 lights are not (they stay);
`CAPS_VERSION` 4; no current default is an earlier one. **ULTRA 192 cookies.** `ScenarioCheck`: 192 spread textured
lights keep all 192 cookies (phase 4: 142). **Coverage scenes** (`ScenarioCheck`, settled selection, phase 4 → 5,
lights / cookies): arena LOW 28→34 / 20→28, combat LOW 28→36 / 16→24, mixed LOW 29→34 / 18→22; BALANCED and above keep
all of combat and mixed; ULTRA keeps every light and cookie of the three scenes; every CRITICAL light and cookie kept in
every profile; phase 5 never keeps less than phase 4. Analysis: `docs/LUZ-0.15.md`, "Phase 5".

**LOW notice.** `NoticeCheck`: manual LOW notifies, other profiles never; no repeat while LOW stays; manual cooldown 60 s;
AUTO entering LOW notifies once, 120 s in LOW without repeats, 200 oscillations BALANCED↔LOW without any notice, a new
notice only after re-arm (30 s above LOW) and cooldown (10 min); a manual notice also holds the AUTO cooldown; forced
profiles never produce an AUTO notice. In game, the notice is a chat message (not verified visually in this phase).

**Commands.** A standalone Brigadier check (brigadier 1.3.10, the version in the game) ran the `Cmd` alias helper:
`light runes`, `luz runas`, `luz runes soltar`, `light runas release`, `light load 128 same spread`,
`luz carga 128 mesmo espalhado`, `luz carga 64 same`, `chefe` and `boss` reach the same commands with the same arguments.
A first version based on Brigadier `redirect` lost the `<n>` argument after an alias (`carga <n> mesmo`); it was replaced
by shared child nodes before any commit.

**Localization.** `en_us.json` and `pt_br.json` of the engine have the same keys (no key missing in `en_us`); the
vfx-sample `en_us.json` has every key used by the code (new keys are English only; `pt_br` falls back to English). A scan
of string literals in `src/main/java` found no remaining Portuguese user-facing text; remaining Portuguese literals are
legitimate: command aliases (`último`, `ultimo`, vfx-sample aliases), persistent identifiers (effect IDs like
`vfxsample:luz_runas`, timeline track names like `entrada`/`giro`, sky state names), optional `pt_br` values and the
historical in-game test mod `src/testeJogo` (Portuguese report text, unchanged except for the strings it matches).
**Docs.** Every relative link and anchor in the edited documents resolves. Chapters still in Portuguese are listed in
the README, "Documentation status".

**Gradle aliases.** `./gradlew tasks --all` lists `testGame`, `testLight`, `testBoss`, `testSky`, `testOrphans`,
`checkSkyReference`…; each depends on its Portuguese task; registration fails the build if an English name collides with
an existing task.

**Not done in this phase:** physical GPU benchmarks; a visual check of the LOW notice and of the Atlas in a real client;
two-player tests; translation of the remaining Portuguese chapters (Timeline, Atmosphere, Beams, Light 0.9, Terrain, Sky,
Custom Sky, Bosses, Integration, recipe pages, this file's history, TESTE-REAL).


### 0.15 Light Engine — fase 4: coverage first (integridade visual dos perfis)

Mesma branch, mesmo ambiente (**Mesa llvmpipe, software, 1280 × 720; nenhuma medida em GPU física**). Testes
direcionados; nada de céu, terreno, chefes ou shaders mudou, então `checkCeuReferencia`, `testeCeu`, `testeEstrelas`,
`testeImagens`, `testeBackdrop` e `testeChefe` não foram repetidos (resultados anteriores reaproveitados; nenhum shader
`.fsh` foi alterado nesta fase).

| Teste | Resultado |
|---|---|
| `./gradlew build` (`checkBudget` com `CoverageCheck` novo: arena de 12 grupos — fase 3 empilha 24 luzes em ≤ 2 grupos, fase 4 cobre os 12 com o mesmo teto; CRITICAL nunca trocada por cobertura; 200 quadros com scores oscilando 10% sem nenhuma troca; densidade: 192 espalhadas admitidas sem passar do limite por tile, empilhadas não, o tile mais carregado do teto nunca sobe, teto total, histerese temporal de 8 quadros; migração 3 reconhece BALANCED 6/24/32, HIGH 12, ULTRA 24, LOW 8 e preserva LOW 1 e ULTRA 64; AUTO: alívio antes da descida, alívio mantido no bloqueio e retirado depois, sem a flag igual à 0.11.2; `checkApiCompat`, `checkShaders`, `checkApiDocs`, `checkRecipes`) | verde |
| `./gradlew testeJogo` | **82/82** (servidor; nenhuma mudança de rede ou servidor) |
| `xvfb-run -a ./gradlew testeLuz -Pluz.modo=fase4` | **23/23** (abaixo) |
| `xvfb-run -a ./gradlew testeLuz -Pluz.modo=fase3` (coverage desligado: o caminho da fase 3) | **19/19**; o A/B de tiles agora repete a captura quando o controle (sem tiles × sem tiles) acusa cena em movimento: espalhado 3 tentativas (controle 6, 152, 64; on × off 0, 16, 0), sobreposto 3 (controle 1, 14, 29; on × off 0, 17, 0). Quando o controle é 0 a diferença é 0; o ruído vem da cena (chunks, entidades), não dos tiles |

**Por que a cena sumia** (reprodução do teste na RTX 4060, arena de 192 luzes = 12 instâncias × 16, 84 cookies):

| Perfil | Fase 3: instâncias que iluminam | candidatas | desenhadas | células da cena | Fase 4: instâncias que iluminam | candidatas | desenhadas | cookies | células |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| LOW | 3 de 12 | 48 | 24 | 8 | **12** (3 + 9 só luz) | **192** | 43 (+19 densidade) | 26 de 84 (+10) | 17 de 24 |
| BALANCED | 8 de 12 | 128 | 64 | 15 | **12** (8 + 4) | **192** | 80 (+16) | 56 de 84 (+8) | **24 de 24** |
| HIGH | 12 | 192 | 128 | 24 | 12 | 192 | 142 (+14) | **84 de 84** | 24 de 24 |
| ULTRA | 12 | 192 | 192 | 24 | 12 | 192 | 192 | 84 de 84 | 24 de 24 |

"Luzes eliminadas antes do passe" (declaradas − candidatas): fase 3 LOW 144, BALANCED 64; fase 4: **0 em todos os
perfis**. Com o config do teste real (LOW com 1 efeito desenhado): fase 3 **16 candidatas** (as 16 de uma instância —
exatamente o F7 relatado), fase 4 **192 candidatas, 38 desenhadas**, tile mais carregado 16 (o teto de 24 do LOW não é
ultrapassado). Capturas: `docs/luz-previas/fase4-arena-perfis.jpg` (os quatro perfis, mesma câmera, fase 3 × fase 4) e
`docs/luz-previas/fase4-cenas.jpg` (caso real, combate, cinema, mista, estresse).

Outras verificações do `fase4`:

- Restaurar padrões do LOW (`ClientConfig.restoreDefaults`): volta a 3 efeitos desenhados, `coverage` intacto.
- Estabilidade: câmera parada, **0** luzes entram ou saem em 60 ticks; câmera girando ±25° por 80 ticks: fase 3 0 de
  24, fase 4 **5 entradas em 48 luzes** (antes da histerese temporal: 136 e depois 56; a admissão agora espera 8
  quadros e tolera 25% a mais para quem já estava).
- Memória: atlas padrão fixo em 22 369 536 bytes, **nenhum upload** em 100 ticks com os 84 cookies da arena.
- Combate (LOW): as 4 luzes CRITICAL das 2 retículas texturizadas em **60/60** ticks com 64 decorativas.
- Iluminação mista (LOW e ULTRA): nenhuma falha de imagem; LOW com 2 fallbacks por orçamento (contados).
- Cinema (LOW): 3 instâncias desenhadas (volume e 6 feixes), 5 só com luz (40 luzes delas no passe).
- Estresse LOW, 192 luzes: grade 48 desenhadas (24 + 24 densidade, máx 9 por tile), anel 45 (+21, máx 9),
  aglomerado 33 (+9, máx 14: o tile cheio não recebe mais).
- Ciclo de vida: `cobertura parar` zera instâncias e luzes. F7 página 2 com as linhas novas; nenhuma linha sai da tela
  (quebra na largura, captura `f4_f7_cobertura`).

Tempo de quadro na arena (llvmpipe, 2 repetições intercaladas de 4 s; **tendência, não medida**): LOW 55–60 ms
(40–48 luzes), BALANCED 65–66 ms (71–77), HIGH 72–81 ms (137), ULTRA 80–84 ms (192); p95 65–97 ms, p99 69–102 ms.
O custo cresce com as luzes desenhadas, como esperado; o custo de **coverage on × off no mesmo perfil** fica para a
RTX 4060 (cenários `f4_arena` × `f4_arena_sem_coverage` do benchmark, TESTE-REAL parte 12).

**Pendente em GPU física:** frametime de coverage on × off por perfil, tiles com luzes espalhadas, sobrepostas e
animadas em 1280 × 720 e 1920 × 1080, AUTO com alívio sob carga real, legibilidade do F7 em outras escalas, revisão
visual de LOW e BALANCED por uma pessoa (a captura de software não substitui o olho). Não há promessa de equivalência
visual absoluta: no LOW a arena aparece inteira, com menos luzes por peça e as peças de trás mais fracas.

### 0.15 Light Engine — fase 3: orçamento adaptativo de luzes

Mesma branch, mesmo ambiente (**Mesa llvmpipe, software, 1280 × 720; nenhuma medida em GPU física**). Testes
direcionados; os históricos sem relação com o passe de luzes não foram repetidos.

| Teste | Resultado |
|---|---|
| `./gradlew build` (`checkBudget`: `LightCheck` fase 3 — atlas em quadtree 512/256/128 sem sobreposição e 16 células de 128 que voltam a ser uma de 512, best fit, seleção por prioridade, histerese sem piscar em 100 quadros alternados, demanda, resolução sem troca enquanto o desejo oscila e uma troca só para um desejo estável, tiles conservadores, máscara de 24 bits exata, redução pela cadeia de mipmaps idêntica ao nível original; `LimitsCheck` fase 3 — orçamentos por perfil, cookies ≤ luzes, construtores antigos com a política antiga, migração distinguível; `checkApiCompat`, `checkShaders` (21 shaders), `checkApiDocs`, `checkRecipes`) | verde |
| Prévia, 30 cenas de luz e feixe (formas da 0.9, cookies da fase 1, modos e filtros da fase 2) × shader da fase 2 | **idênticas pixel a pixel** (caminho abaixo de 17 luzes) |
| `./gradlew testeJogo` | 82/82 (mundo base; sem regressão) |
| `xvfb-run -a ./gradlew testeLuz -Pluz.modo=fase3` | **19/19** (abaixo) |

`testeLuz -Pluz.modo=fase3`:

- Limites efetivos: LOW 24/16, BALANCED 64/48, HIGH 128/96, ULTRA 192/128.
- Cargas exatas em ULTRA: 16, 32, 64, 96, 128 (mesmo PNG) e 192 mista (96 cookies + 96 convencionais) — todas
  pedidas, nenhuma fora da visão, todas desenhadas, cookies = min(128, pedidos). 128 cookies do mesmo PNG = 1 imagem,
  nenhum upload em 100 ticks.
- HIGH com 128 cookies: 96 amostrados, 32 contados como "acima do orçamento" (motivo separado no F7).
- Prioridade no LOW: retícula `CRITICAL` (2 luzes) texturizada em 60/60 ticks contra 28 decorativas; 16 amostrados.
- Tiles × laço completo, 64 luzes espalhadas e 64 sobrepostas: **capturas idênticas** (diferença máxima 0; controle
  sem tiles × sem tiles também 0). Luzes por tile: média 6,1 (espalhadas) e 8,0 (sobrepostas, máximo 64).
- Pressão do atlas (`adaptativa`, 32 PNGs de 512): 17 imagens em 128, 6 em 256, 9 em 512; 13 entraram reduzidas,
  14 trocas até assentar, nenhuma luz no fallback; atlas padrão fixo em 22 369 536 bytes; **nenhuma troca nem upload
  nos 400 ticks seguintes**.
- Recarga de recursos solta os atlas.

Mediana do tempo de quadro com e sem tiles (llvmpipe, 3 s cada: **tendência, não medida**):

| Cena (HIGH, 64 luzes) | Com tiles | Sem tiles |
|---|---|---|
| espalhadas | 74,8 ms | 241,0 ms |
| sobrepostas | 83,2 ms | 236,4 ms |

Em software o passe domina o quadro, então a queda é exagerada em relação a uma GPU; o sentido (o laço por pixel era o
gargalo com dezenas de luzes) é o esperado. As sobrepostas também caíram porque o resto da tela (a maior parte) deixou de
percorrer as 64 luzes. A viabilidade dos orçamentos 128/192 em GPU real é a medida pendente:
[TESTE-REAL.md, Parte 11, fase 3](TESTE-REAL.md#parte-11--benchmark-da-light-engine-0150-rtx-4060).

**Encontrado e corrigido nos testes:** (1) o pixel achava o tile pelo `texCoord` e as luzes eram cortadas numa fronteira
de linha de tiles: o pixel agora projeta a própria posição com a mesma matriz da CPU (concordância por construção); (2)
`int(m + 0,5)` acima de 2²³ arredondava o bit 0 das máscaras (luzes sumiam); agora `int(m)`; (3) o despejo do atlas
cheio removia entradas do mapa durante a iteração (`ConcurrentModificationException`), defeito antigo que só a pressão
do atlas expôs.

Capturas: [luz-previas/fase3-0150.jpg](luz-previas/fase3-0150.jpg) (128 cookies em ULTRA, prioridade no LOW, 64
espalhadas com tiles, adaptativa).

**Não validado aqui:** desempenho em GPU real (orçamentos propostos); nitidez da troca de resolução em movimento
(verificada por construção e por captura parada); a migração da config num arquivo antigo real (lógica coberta pelo
`LimitsCheck`, mas não por um cliente com um `calamidade_awakening-client.toml` de 0.14).

### 0.15 Light Engine — fase 2: composição avançada e nitidez

Mesma branch, mesmo ambiente (**Mesa llvmpipe, software; nenhuma medida em GPU física**).

| Teste | Resultado |
|---|---|
| `./gradlew build` (`LightCheck` com a fase 2: enums só crescem no fim, defaults, `pixelated()` = `PIXELATED`, faixas, trilhas `BLEND_STRENGTH`, potência de 2, orçamento de resolução, atlas grande, imagem 222×192 guardada 256×256 sem borda; `checkApiCompat`, `checkShaders`, `checkApiDocs`, `checkRecipes`) | verde |
| Prévia, formas da 0.9 (`fogueira`, `pilar`, `onda`, `onda_dia`, `laser`) × shader da 0.14 | idênticas pixel a pixel |
| Prévia, cenas de cookie da fase 1 (`cookie_*`, `holofote`, `curvas`, `gradiente`, `subtrair_dia`) × shader da fase 1 | idênticas pixel a pixel |
| Prévia, `OVERRIDE` força 0 × cena sem luz | idênticas pixel a pixel (transparência e força 0 não mexem na superfície) |
| Prévia, filtros ampliados | SMOOTH borra, SHARP com núcleo duro e ~1 px de borda, PIXELATED em degraus |
| `xvfb-run -a ./gradlew testeLuz -Pluz.modo=fase2` | 19/19: cookie padrão não cria o atlas grande (21,3 MB); HIGH: a luz ULTRA usa 2048 e a STANDARD do mesmo PNG fica em 512 (42,7 MB); nenhum upload repetido; BALANCED refaz em 1024; LOW solta o atlas grande; as dez demos novas de noite e de dia sem falha; recarga solta os dois atlas |
| `xvfb-run -a ./gradlew testeCeu` (regressão do céu depois das mudanças de ciclo de vida) | 20/20 |
| Benchmark focado (`-Pluz.modo=bench -Pluz.reps=2 -Pluz.amostra=6`, 7 cenários) | abaixo |

Capturas: [luz-previas/fase2-0150.jpg](luz-previas/fase2-0150.jpg).

Benchmark focado (mediana das medianas, ms, 2 repetições curtas: **tendência, não medida**; carga constante em todas as
janelas, conferida quadro a quadro):

| Cenário | LOW | BALANCED | HIGH | Carga |
|---|---|---|---|---|
| vazio | 22,5 | 23,6 | 21,9 | sem passe |
| 8 luzes convencionais | 55,9 | 59,1 | 59,2 | 3 / 8 / 8 luzes |
| 1 cookie ADD | 66,2 | 60,9 | 59,3 | 1 luz |
| 3 projetores ADD + EMISSIVE + OVERRIDE | 63,5 | 66,1 | 66,3 | 3 luzes (LOW: 2 cookies + 1 fallback) |
| 5 OVERRIDE | 68,0 | 68,3 | 67,6 | 5 luzes (LOW: 2 + 3 fallback) |
| 512 + 2048 (alta resolução) | 59,0 | 60,1 | 61,8 | 2 luzes, 1 em alta resolução (BALANCED 1024, LOW 512) |
| 5 modos sobrepostos | 68,4 | 69,9 | 66,7 | 5 luzes |

Leitura em software: uma luz no caminho estendido custa ~1,5–2 ms por luz em 1280×720 (o laço por pixel), com ou sem
modo novo; EMISSIVE/OVERRIDE não custam mais que ADD; alta resolução não muda o custo por pixel (só a memória). O
caminho convencional continua o da 0.14 (prévia idêntica). Medição definitiva: RTX 4060, [TESTE-REAL.md, Parte 11](TESTE-REAL.md#parte-11--benchmark-da-light-engine-0150-rtx-4060).

**Não feito nesta fase (adiado):** bloom seletivo (precisaria de um buffer HDR; o motor oferece `post.bloom` nas camadas
de addon); versões grandes de 1024 e 2048 da mesma imagem ao mesmo tempo (uma versão grande por PNG); nitidez em
movimento verificada só por construção (faixa de 1 pixel, níveis limitados) e por captura parada: conferir na GPU real.

### 0.15 Light Engine

**Experimental, branch `claude/great-pascal-pq0xtj` (26/11/2026), não publicada.** Ambiente de todas as medidas: container Linux, **Mesa llvmpipe (LLVM 20.1.2, 256 bits), renderização por software**, Xvfb 1280 × 720, mundo plano do `testeJogo`, noite, mesmo ponto e mesma câmera, vfx-sample em `mods/`. **Nenhuma medida em GPU física**: os números abaixo servem para comparar versões no mesmo ambiente e ver tendências; não provam desempenho em hardware real (em GPU, um passe de tela cheia com 64 luzes custa uma fração de milissegundo; em llvmpipe, dezenas).

#### Executado nesta sessão

| Teste | Resultado |
|---|---|
| `./gradlew build` (checkBudget com `LightCheck` novo: cookies, folhas, rampas, orientação, atlas; `checkShaders`, `checkApiCompat`, `checkApiDocs`, `checkRecipes`) | verde |
| `node scripts/previa_passes.cjs` — formas da 0.9 no shader novo × shader da 0.14 (`fogueira`, `pilar`, `onda`, `onda_dia`, `laser`) | **idênticas pixel a pixel** (diferença máxima 0) |
| Prévia das cenas novas (`cookie_runas`, `cookie_hex_muro`, `cookie_causticas`, `cookie_vitral`, `holofote`, `curvas`, `gradiente`, `subtrair_dia`) | projeção nítida sobre chão e muro, sem plano flutuante |
| `./gradlew testeJogo` (0.14.0, base para os testes de cliente) | 82 verificações, 0 falhas |
| `xvfb-run -a ./gradlew testeOrfaos` na **0.14.0** (6 casos: fúria, reabrir, kill, sobreposição, stop, `/kill @e` com respawn) | 6/6: o caminho direto do Sentinela **não** reproduz o órfão |
| `xvfb-run -a ./gradlew testeOrfaos` na **0.15.0** (os 6 + dono encerrado com handle perdido, vigia, reconciliação `live_v1`, comandos `fx`/`world list`) | 10/10 |
| `xvfb-run -a ./gradlew testeLuz` na 0.15.0 | 17/17: atlas 0 bytes antes do primeiro cookie, 21,3 MB depois, 1 upload por PNG (nenhum repetido em 100 ticks), PNG ausente → falha contada + fallback sem crash, LOW amostra no máximo 2 cookies, luz atrás da câmera descartada antes do teto, recarga solta o atlas, as 10 demos desenham sem falha |
| Rodada final na 0.15.0 (mudou servidor, rede e chefes): `./gradlew build dist`, `./gradlew -p examples/vfx-sample build`, `./gradlew testeJogo`, `xvfb-run -a ./gradlew testeChefe` | verde; `testeJogo` 82/82, `testeChefe` 15/15 |

Não executados nesta etapa (o código que exercitam não mudou): `checkCeuReferencia`, `testeCeu`, `testeBackdrop`, `testeEstrelas`, `testeImagens`, `testeAtlas`, `testeMedicao`, `testeCliente`.

Capturas das demos (llvmpipe): [luz-previas/demos-0150.jpg](luz-previas/demos-0150.jpg).

#### Regressão: 0.14.0 × 0.15.0 sem funcionalidades novas

Mesmo roteiro (`RoteiroLuz`, modo A/B rápido) numa worktree da 0.14.0 (`68fa976`) e na 0.15.0, **intercalados 3 vezes** (0.14, 0.15, 0.14, ...). Janela de 5 s depois de 2,5 s de aquecimento; carga com `/calamidade bench` (as instâncias renascem). Média por rodada em ms:

| Perfil | Cenário | 0.14.0 (3 rodadas) | 0.15.0 (3 rodadas) | Δ médio | Luzes desenhadas |
|---|---|---|---|---|---|
| BALANCED | vazio | 27,3 · 23,6 · 24,0 | 27,3 · 25,3 · 23,1 | +1,1% | 0 |
| BALANCED | 8 fogueiras | 65,0 · 61,7 · 59,2 | 71,1 · 64,6 · 59,5 | +5,0% | 8 |
| BALANCED | 24 fogueiras | 65,7 · 61,6 · 61,3 | 65,0 · 63,4 · 58,2 | −1,1% | 8 (teto) |
| BALANCED | luzes + feixes + shaders | 56,2 · 54,7 · 52,3 | 55,3 · 58,4 · 53,4 | +2,4% | 4 |
| HIGH | vazio | 23,8 · 22,2 · 22,9 | 22,2 · 24,3 · 21,5 | −1,3% | 0 |
| HIGH | 8 fogueiras | 61,7 · 62,0 · 62,0 | 56,6 · 65,2 · 57,4 | −3,5% | 8 |
| HIGH | 24 fogueiras | 67,8 · 68,2 · 68,0 | 68,1 · 78,9 · 66,5 | +4,7% | 16 |
| HIGH | luzes + feixes + shaders | 54,3 · 52,6 · 54,3 | 52,4 · 61,3 · 55,9 | +5,2% | 4 |

Os Δ têm sinais misturados e ficam dentro da dispersão entre rodadas da mesma versão (até ~±8%, por exemplo HIGH 24 fogueiras na 0.15: 66,5 a 78,9). **Conclusão: sem regressão material** no caminho sem luzes novas. Passes por quadro iguais (0 ou 1 de luzes); alocação na thread de render por quadro igual dentro do ruído (≈ 108–185 KB nas duas versões; o extra da 0.15 é a esfera de culling por luz). Uma primeira rodada isolada (não intercalada) mostrou +10% até no cenário vazio, sem passe de luzes: era variação entre execuções, e por isso a medida oficial é a intercalada. Mesmo assim, o shader passou a terminar com a conta exata da 0.14 quando não há luz estendida no quadro.

#### Luzes novas (0.15.0, rodada completa, uma execução)

| Perfil | vazio | cookie ×1 | cookies variados (2 a 4 desenhadas) | estresse 4 × 8 luzes (16 cookies) | mistura com cookies | Sentinela na fúria |
|---|---|---|---|---|---|---|
| LOW | 25,2 | 56,3 | 60,6 | 67,3 (8 desenhadas, 2 cookies, 2 fallback) | 63,0 | 79,6 |
| BALANCED | 24,2 | 58,9 | 62,0 | 127,5 (32, 8 cookies, 8 fallback) | 56,5 | 75,5 |
| HIGH | 24,5 | 49,6 | 52,9 | 106,9 (32, 16 cookies) | 51,0 | 69,6 |

p95 e o resto das colunas (luzes, passes, KB alocados, pedidas, descartadas, cookies, fallback, MB do atlas) estão nas linhas `MEDIDA` de `run/teste-luz/calamidade-luz.txt`. Leitura: **uma luz com cookie custa o mesmo que uma convencional** no ruído do llvmpipe (o custo dominante é existir o passe); o estresse com 32 luzes por pixel é o pior caso de software e mostra por que o teto por perfil existe (LOW corta em 8 luzes e 2 cookies, sem passe extra). Memória do atlas: 21,3 MB fixos enquanto houver cookie em uso; uploads: 1 por imagem (22 ao fim do roteiro inteiro, com uma recarga de recursos no meio).

#### Auditoria da metodologia do benchmark

Pergunta: por que BALANCED sai mais pesado que HIGH em vários cenários, e LOW às vezes mais pesado que os dois? Resposta:
**a metodologia da rodada completa não separava o perfil do ruído**; nenhum problema do motor foi encontrado, por isso o
motor não mudou.

**1. Limites aplicados (conferidos no código).** `FrameCoordinator.limits()` → `QualityProfile.limits(ClientConfig.caps)`;
o `prepararTesteLuz` apaga `config/`, então valem os padrões: LOW 3 efeitos desenhados / 8 luzes / 2 cookies, BALANCED
8 / 32 / 8, HIGH 16 / 64 / 16 (cookies = `CookieAtlas.textured(luzes)`). O perfil também muda o `tier` que os shaders de
addon leem (passos de raymarch do cubo e da teia), então em `mistura_*` o perfil muda mais que as luzes.

**2. Carga real por cenário.** Vários cenários têm **a mesma carga nos três perfis**, e mesmo assim variam tanto quanto os
perfis entre si — o piso de ruído:

| Cenário (0.15, rodada completa) | Carga em LOW / BAL / HIGH | ms LOW / BAL / HIGH |
|---|---|---|
| vazio | sem passe nos três | 25,2 / 24,2 / 24,5 |
| cookie_1 | 1 luz, 1 cookie nos três | 56,3 / 58,9 / 49,6 (±9% com carga igual) |
| mistura_com_cookies | 2 luzes, 2 cookies nos três | 63,0 / 56,5 / 51,0 (cai na ordem de execução) |
| convencionais_8 | 3 / 8 / 8 luzes | 55,8 / 64,0 / 64,5 (BAL = HIGH, coerente) |
| cookie_estresse_32 | 8 luzes·2 cookies / 32·8+8 fallback / 32·16 | 67,3 / 127,5 / 106,9 |
| chefe_furia | 0 / 1 / 1 luz | 79,6 / 75,5 / 69,6 (luta não determinística) |

A rodada 0.14.0 mostra o mesmo padrão sem nenhum código novo (BALANCED `convencionais_8` 58,2 contra HIGH 53,9 com as
mesmas 8 luzes; BALANCED `vazio` 21,8 contra HIGH 22,3).

**3. Fallback.** Não explica o BALANCED mais caro no estresse: no shader, uma luz em fallback percorre o caminho estendido
**sem** `textureGrad` (mais barato que a amostrada); na CPU, só a mesma consulta de mapa da amostrada. BALANCED tinha 8
amostradas + 8 fallback, HIGH 16 amostradas, com as mesmas 32 luzes: o esperado era BALANCED ≤ HIGH. A diferença é ruído
(40 quadros na janela, p95 tirado de 2 quadros).

**4. Defeitos da metodologia antiga** (`RoteiroLuz.benchmark`):

- **Ordem fixa** LOW → BALANCED → HIGH, cenários sempre na mesma ordem: o LOW recebe o JIT ainda frio, a fila de
  compilação de shaders do driver e os chunks ainda assentando. Na rodada completa da 0.15, a parte funcional antes do
  benchmark inclui `reloadResourcePacks()`, que recompila shaders e solta o atlas: o primeiro perfil medido paga isso.
- **Aquecimento curto:** 2,5 s depois de montar o cenário e 10 ticks depois de trocar de perfil; as fogueiras (200
  ticks, com envelope) e as demos (1 s de entrada) ainda estavam acendendo, e o bench recria instâncias que acabam
  **durante** a janela (a carga oscila).
- **Amostra curta e única:** 5 s, uma janela por perfil (40 a 100 quadros em llvmpipe); p95 de 2 a 5 quadros, sem
  repetição, sem medida de dispersão.
- **Carga lida uma vez:** luzes, passes, cookies e fallback eram lidos **no último quadro** depois da janela, não ao
  longo dela.
- **Cenário não reproduzível:** `chefe_furia` cria um chefe novo por perfil e mede uma luta (disparos a cada 60 ticks
  em momentos diferentes).
- **Montagem por perfil:** cada perfil montava e desmontava o cenário, então a carga não era idêntica entre perfis.
- **Ambiente:** llvmpipe roda o shader na CPU, nos mesmos núcleos do servidor integrado (bench, IA, ticks), do GC e do
  Xvfb; o custo de um passe de tela cheia escala com pixels × luzes de um jeito que não representa uma GPU. O A/B
  intercalado 0.14 × 0.15 (acima) continua válido para "sem regressão" no mesmo ambiente, porque alterna as versões;
  ele **não** serve para comparar perfis.

**5. Metodologia nova** (`-Pluz.modo=bench`, só no roteiro de teste): aquecimento global de todos os cenários; cenário
montado uma vez e medido nos três perfis sobre a mesma carga; ordem dos perfis girada a cada repetição e ordem dos
cenários sorteada (semente fixa); aquecimento de 8 s depois de montar e 3 s depois de trocar de perfil; `System.gc()`
fora da janela; amostra de 15 s gravada quadro a quadro com a carga de cada quadro (faixa min–max por janela); 5
repetições; resumo com mediana das medianas, IQR, mediana dos p95 e p95/p99 de todos os quadros; cenário de chefe fora.
Procedimento para a RTX 4060: [TESTE-REAL.md, Parte 11](TESTE-REAL.md#parte-11--benchmark-da-light-engine-0150-rtx-4060).
Rodada curta de validação em llvmpipe (`-Pluz.reps=1 -Pluz.aquecer=2 -Pluz.trocar=1 -Pluz.amostra=3`; confere o
roteiro, **não é medida**): com a mesma carga nos três perfis, a ordem fica coerente — `convencionais_24` 53,8 / 58,7 /
71,5 ms (3 / 8 / 16 luzes), `cookie_estresse_32` BALANCED 109,6 (8 amostrados + 8 fallback) ≈ HIGH 109,1 (16
amostrados), `vazio` 21,1 / 21,6 / 22,2; a carga de cada janela ficou constante (faixa min–max de um valor só). O
empate no estresse indica que, em software, o custo é o laço por luz e por pixel, não a amostragem do cookie.

#### Não medido

Tempo isolado do passe de luzes (sem consulta de tempo da GPU na RimuLib; a diferença entre cenários serve de estimativa), GPU física, dois jogadores reais, shaderpacks, Sodium/Embeddium, o addon BossesTesting (não está neste repositório: os testes usam o Sentinela do vfx-sample e o chefe do mod de teste).

### Candidata ao release 0.14.0 (23/11/2026, não publicada)

Metadados de release: `CalamidadeAwakening.BUILD = "release"` e descrição do `neoforge.mods.toml` sem o aviso de desenvolvimento (o workflow recusa "DEVELOPMENT BUILD"); notas em `.github/release-notes/v0.14.0.md`. Só o texto do log, da lista de mods e do F7 muda: refeitos `./gradlew build dist` e o build do vfx-sample; os testes em jogo da integração abaixo valem sem repetição.

**Correção documental:** a fase 4 registrou `testeImagens` 27/27; o roteiro (`RoteiroImagens.java`, igual nas duas branches) tem 25 verificações, e a integração deu 25/25. O "27/27" foi erro de transcrição (o relatório original não foi guardado); as linhas históricas abaixo e no MANUAL-GERAL foram anotadas.

**Não testado** (nenhuma compatibilidade afirmada): GPU física, dois jogadores reais num servidor dedicado, shaderpacks (Iris/Oculus), renderizadores alternativos (Sodium/Embeddium), mod real com GeckoLib.

### Integração 0.13 + 0.14, branch `claude/integracao-0.13-0.14-u8nraa` (23/11/2026)

Merge comum de `origin/main` (`0fa6bc0`, 0.13.0 publicada) sobre `claude/ceu-personalizado` (`ab2a97d`, 0.14 fases 0–4). Motor **0.14.0** no build (não publicada; JAR de desenvolvimento), vfx-sample **1.11.0** (`[0.14.0,0.15.0)`). Nenhum canal de rede novo: os da 0.13.0, com `boss_v1`. Nova base de compatibilidade `scripts/api-base/api-v1-0.13.0.txt`, gerada do JAR do release v0.13.0 (SHA-256 conferido com o `SHA256SUMS.txt` do release).

| Teste | Resultado |
|---|---|
| `./gradlew build dist` | verde: `checkApiCompat` contra 0.12.0 e 0.13.0, `checkApiDocs`, `checkBudget`, `checkFrustum`, `checkModVersion`, `checkRecipes`; `checkShaders` só avisou (sem glslang nesta máquina) |
| `./gradlew -p examples/vfx-sample build` | verde (`vfx-sample-1.11.0.jar`) |
| `./gradlew compileTesteJogoJava` | verde |

#### Validação funcional da integração (executada nesta etapa, 23/11/2026, sobre `14e418f`)

Cliente sob Xvfb (Mesa llvmpipe, por software), vfx-sample 1.11.0; um teste por vez, nenhum em paralelo.

| Teste | Resultado |
|---|---|
| `./gradlew testeJogo` (servidor dedicado, duas fases) | 82/82 |
| `xvfb-run -a ./gradlew testeChefe` | 15/15 |
| `xvfb-run -a ./gradlew testeBackdrop` | 34/34 |
| `xvfb-run -a ./gradlew testeEstrelas` | 20/20 |
| `xvfb-run -a ./gradlew testeImagens` | 25/25 |
| `xvfb-run -a ./gradlew testeCeu` | 20/20 |
| `./gradlew checkShaders` (glslangValidator 11:15.1.0, instalado nesta etapa) | 21 shaders compilados, sem erro |

Nenhuma falha; nenhuma correção foi necessária.

**Reaproveitados das branches de origem (não executados nesta etapa; o merge não mexeu em shaders, passes, escritor de terreno, perfis de qualidade nem Atlas):** `checkCeuReferencia`, `node scripts/testar_glsl.cjs`, `node scripts/previa_passes.cjs`, `testeCliente`, `testeMedicao`, `testeAtlas`.

**Pendentes:** GPU física, Iris/Oculus e Sodium/Embeddium, dois jogadores reais num servidor dedicado (herdados da 0.12, 0.13 e 0.14).

### 0.14 (Custom Sky) — fase 4: imagens, flipbooks e impostors, branch `claude/ceu-personalizado` (23/11/2026)

**O motor mudou (só aditivo):**
- API `SkyImage`, `SkyImpostor`, `Effects.images`, `Effects.impostors` e `SkyProfile.StateBuilder.images/impostors`.
- Puro: `SkySpriteMath`.
- Cliente: `SkyTextures` (substitui o `BackdropTextures`), `SkySprites` e `SkyObjectsFrame`.
- Shaders: o de núcleo `sky_sprite`; `sky_objects.glsl` recebe parâmetros; `sky.fsh` compõe a camada de frente (`CaElFront`, só com `FRONT`).
- Ferramenta: `scripts/gerar_impostor.cjs`.

A versão do build continua 0.12.0. O JAR deste branch é de desenvolvimento (SHA-256 `4039d674…`, contra `a934968a…` do release, intocado junto com a tag `v0.12.0` e a `main`). Arquitetura, ajustes em relação ao plano e guia para addons: [CEU-PERSONALIZADO.md](CEU-PERSONALIZADO.md#fase-4-imagens-flipbooks-e-impostors-implementada).

**Executado nesta sessão** (pela regra de [AGENTS.md](../AGENTS.md#quando-rodar-cada-teste-regra-permanente-desde-a-fase-3-da-014)):

| Teste | Resultado | Observação |
|---|---|---|
| `./gradlew build` | verde | `SkySpriteCheck` novo no `checkBudget`, com casos negativos; `checkShaders` com glslangValidator: 21 shaders; `checkApiDocs` |
| `./gradlew checkApiCompat` | verde | base 0.12.0 inteira presente e compatível (só adições) |
| `node scripts/referencia_ceu.cjs` | 47/47 | as 38 cenas anteriores com diferença **zero** (média 0, pior 0) depois da refatoração de `sky_objects.glsl` e do `sky.fsh`; 9 cenas novas de imagens gravadas numa rodada e reproduzidas iguais na seguinte |
| `node scripts/fundo_composicao.cjs` | 9/9 | igual à fase 2 |
| `node scripts/objetos_composicao.cjs` | 43/43 | os 24 da fase 3 e 19 novos (I1 a I8), cada um com controle negativo que falha como esperado |
| `xvfb-run ./gradlew testeImagens` (novo) | 27/27 registrado; correto: 25/25 | numa só inicialização; ver abaixo e a nota de correção |
| `xvfb-run ./gradlew testeEstrelas` | 20/20 | regressão: `SkyObjectsFrame` mudou |
| `xvfb-run ./gradlew testeBackdrop` | 34/34 | regressão: o cache de texturas do fundo mudou |
| `xvfb-run ./gradlew testeCeu` | 20/20 | regressão: `FRONT` entra no passe `sky` |
| `./gradlew dist` e `./gradlew -p examples/vfx-sample build` | verde | |
| `gerar_impostor.cjs` e `gerar_sprites_teste.py` | ok | montar, validar e exemplo; mensagens para vista faltando, yaw fora do passo, LOD errado, id inválido e PNG corrompido; recursos de teste byte a byte iguais em duas execuções |

**Falhas encontradas e corrigidas na fase** (nenhum teste foi alterado para passar):

1. Na prévia, uma folha de quadros desenhada pequena misturava o quadro vizinho mesmo com 2 px de margem: a margem só protege os primeiros níveis de mipmap.
   - Correção: mipmaps por quadro feitos na CPU e amostragem presa ao nível lido.
   - Prova: caso I6; o controle negativo com mipmaps do driver vaza 49/255.
2. A primeira rodada do `testeImagens` mostrou a imagem com a textura do cubemap. `ShaderInstance.setDefaultUniforms` grava `Sampler0..11` com `RenderSystem.getShaderTexture(i)` (javap `-c`), e o motor definia o amostrador antes dela.
   - Correção: amostradores definidos depois de `setDefaultUniforms`.
   - Prova: a rodada seguinte, completa, passou sem falhas (25 verificações; veja a nota de correção do "27/27").
3. Uma primeira tentativa de interromper essa rodada não parou o processo. A rodada antiga e a nova dividiram `run/teste-imagens`, e o relatório misturado foi descartado. A rodada válida é a completa, sozinha (o relatório desta rodada não foi guardado; o roteiro `RoteiroImagens` tem 25 verificações, idêntico na integração, que deu 25/25: o "27" é erro de transcrição, não duas verificações a mais). Isso é infraestrutura, não um defeito do motor.

**`testeImagens` (llvmpipe, 1280 × 720):**
- Sem addon: nada; nenhuma textura de sprite e nenhuma camada de frente alocada.
- Disco NORMAL com a cor exata (240,48,160) sobre o cubemap; a parte transparente do PNG não toca o fundo (pior 0).
- Silhueta COVER: 502 pixels com a cor, 9 498 com o fundo, 0 na borda.
- Flipbooks por cor sentinela: LOOP `[2, 3, 0, 1, 2, 3]`, ONCE `[3, 3, 3]`, PING_PONG `[2, 1, 0, 1, 2, 3, 2, 1]`, TRACK `[2, 2]`.
- `flashing(true)` congela no quadro seguro com "ocultar clarões" (variação 255 → 0). A folha que pisca sem marca é pega pela rede de segurança. Um flipbook normal continua animando.
- Impostor: a vista certa com a cor exata para as orientações 0, 90 e 180°. LOD: nível 0 grande, nível 1 pequeno.
- `FRONT`: a imagem fica na frente de um portal do motor com a cor exata. `BEHIND`: fica atrás dele.
- Recursos inválidos: PNG ausente, PNG corrompido, grade que não divide a imagem, descritor inválido, página ausente e descritor ausente. São 7 problemas contados uma vez cada, estáveis, e a imagem válida continua.
- Lote: **1,00 chamada de desenho por quadro** para duas imagens da mesma textura.
- Cegueira e `customSkies` desligam as imagens.
- Recarga: as texturas são liberadas e enviadas de novo.
- Memória contada (63 KiB de 256 MiB em HIGH).
- Céu do Overworld igual antes e depois (diferença 0). Capturas: [jogo](ceu-previas/imagens-fase4-jogo.jpg) e [prévia](ceu-previas/imagens-fase4-previa.jpg).

**Custo (software, llvmpipe, só tendência; GPU física pendente).** Mediana / p95 do tempo de quadro no `testeImagens`, com a câmera a 30° acima do horizonte à noite:

| Cenário | Mediana / p95 |
|---|---:|
| Sem objetos | 17,8 / 23,9 ms |
| 1 imagem | 17,1 / 22,4 ms |
| 8 imagens de 3 texturas | 19,2 / 24,6 ms |
| Flipbook | 16,7 / 21,1 ms |
| Impostor | 20,2 / 26,4 ms |
| Portal com imagem `BEHIND` | 51,1 / 58,2 ms |
| Portal com imagem `FRONT` | 54,2 / 60,3 ms |

Leitura:
- As imagens custam perto do ruído entre rodadas (1 a 4 ms).
- O portal domina por software.
- A camada de frente custa perto de 3 ms sobre o passe que já existia.

Os números do `testeEstrelas` desta rodada (por exemplo, atmosfera 44,9 ms) foram medidos com a prévia WebGL rodando ao mesmo tempo na mesma CPU e não são comparáveis com os da fase 3. Nenhum ganho ou limite é afirmado para GPU física. Os limites de envio (1 / 1 / 2 / 2 por quadro, 4 / 8 / 16 / 32 MiB) e de memória (64 / 128 / 256 / 512 MiB) continuam como pontos de partida conservadores. As texturas de teste são pequenas, então o custo de enviar texturas grandes não foi medido: fica pendente.

**Reaproveitado, não executado de novo:**
- `checkObjetosComposicao` 43/43 rodou uma vez nesta fase, no estado atual dos shaders e dos scripts da prévia; nada que ele exercita mudou depois.
- A fase 3 inteira continua registrada abaixo.

**Não rodado, com justificativa:** `testeJogo`. A fase não mexe em servidor, rede, terreno nem estado de servidor. A única execução nesta sessão foi no começo, com o código da fase 3 (`90d4097`), só para criar o mundo que os testes de cliente copiam (o container era novo). Deu 60/61; a falha foi o limite de 50 ms do desfazer da cratera grande (52,4 ms), a falha intermitente já registrada desde a 0.12.0.

**Não testado:** GPU física, Iris/Oculus e shaderpacks, Sodium/Embeddium, outros mods que desenham em `AFTER_SKY`, multiplayer com dois jogadores, texturas de 4 096 px reais (só o cálculo da redução está nos testes puros) e envio de texturas grandes. Nenhuma compatibilidade é afirmada.

### 0.14 (Custom Sky) — fase 3: estrelas, constelações e nebulosas, branch `claude/ceu-personalizado` (23/11/2026)

**O motor mudou (só aditivo):** API `StarField`, `Nebula`, `SkyBlend`, `SkyDarkening`, `Effects.stars`, `Effects.nebulae`, `SkyProfile.StateBuilder.stars/nebulae`; puro `SkyObjectsMath`; cliente `SkyObjectsFrame`; shaders de núcleo `sky_stars`, `sky_nebula` e `include/sky_objects.glsl`; passes `sky` e `atmosphere` com a camada de cobertura (`CaElTex`, só com objetos). A versão do build continua 0.12.0 até o release da 0.14; o JAR deste branch **não** é o do release (SHA-256 `42e73c98…` contra `a934968a…` do release, intocado com a tag `v0.12.0` e a `main`) e agora se identifica como build de desenvolvimento no log, na descrição da lista de mods e no F7. Arquitetura, decisão de composição e limitações: [CEU-PERSONALIZADO.md](CEU-PERSONALIZADO.md#fase-3-estrelas-constelações-e-nebulosas).

| Teste | Resultado | Observação |
|---|---|---|
| `./gradlew build` | verde | `SkyObjectsCheck` novo no `checkBudget`; `checkShaders` com glslangValidator: 19 shaders, agora incluindo os de núcleo (`#moj_import` resolvido como o NeoForge) |
| `./gradlew checkApiCompat` | verde | 89 classes e 1038 membros da base 0.12.0 presentes e compatíveis |
| `./gradlew checkCeuReferencia` | 38/38 | as 26 cenas anteriores (15 da 0.12.0, 11 com fundos) com diferença **zero**; 12 cenas novas de objetos do céu |
| `./gradlew checkFundoComposicao` | 9/9 | igual à fase 2 |
| `./gradlew checkObjetosComposicao` (novo) | 24/24 | shaders de núcleo reais em WebGL2 + passes reais; números e controles negativos em CEU-PERSONALIZADO.md |
| `xvfb-run ./gradlew testeEstrelas` (novo) | 20/20 | duas rodadas completas; a primeira deu 19/20 por uma sonda errada do teste (olhava só a face sul do cubemap), corrigida sem mudança no motor |
| `xvfb-run ./gradlew testeBackdrop` | 34/34 | regressão da fase 2 |
| `xvfb-run ./gradlew testeCeu` | 20/20 | regressão do céu procedural da 0.12.0 |
| `./gradlew testeJogo` | 61/61 | |
| `./gradlew -p examples/vfx-sample build` | verde | |

**`testeEstrelas` (llvmpipe, 1280 × 720):** sem addon nenhum objeto, nenhuma malha, nenhum desenho e nenhuma camada de cobertura alocada; estrela `NORMAL` vermelha com cor exata (255,32,16) sobre o cubemap e o fundo intacto ao lado; catálogo com constelação numa malha; campo `LUMINOUS` à noite sem nenhum pixel mais escuro que o fundo (738 pixels acesos) e sumindo de dia (0 pixels); nebulosa `NORMAL` a 0,5 com mistura por alfa coerente (pior 1,0/255 em 7 563 pixels, alfa máximo 0,38) e sem tocar a skybox fora dela; nebulosa `COVER` só na silhueta; Atmosphere sobre a nebulosa medida (55,30,86) = esperada; camada de cobertura desenhada só nos quadros com passe; estrelas `REVEAL` no eclipse global do exemplo, de dia (0 pontos antes, 732 na totalidade); nada com cegueira; `customSkies`; tetos por perfil 4 000 / 16 000 / 40 000 / 60 000 (o campo tem 60 000; ULTRA aceita 131 072); **1,00 chamada de desenho por quadro** para um campo de 40 000 estrelas; recarga de recursos libera e remonta as malhas; céu do Overworld igual antes e depois (diferença zero). Capturas: [jogo](ceu-previas/estrelas-fase3-jogo.jpg) e [prévia](ceu-previas/estrelas-fase3-previa.jpg).

**Custo (software, llvmpipe, só tendência; GPU física pendente):** mediana / p95 do tempo de quadro, segunda rodada (a primeira entre parênteses): sem objetos 7,4 / 9,6 ms (8,6); 6 000 estrelas 8,7 / 10,7 (10,3); 40 000 estrelas (HIGH) 11,8 / 14,4 (15,7); nuvem 12,3 / 15,3 (12,4); faixa (esfera inteira, ruído de 5 oitavas) 18,0 / 22,4 (17,4); atmosfera sozinha 30,0 / 36,3; 6 000 estrelas + atmosfera, com a camada de cobertura, 30,8 / 35,9. Leitura: a camada de cobertura com 6 000 estrelas custa perto de 1 ms sobre o passe de atmosfera que já existia; a faixa é o objeto mais caro por software (cobre a tela inteira com ruído por pixel), seguida da nuvem; o custo das estrelas cresce com o número desenhado, que os perfis limitam. Os números variam ~1 a 4 ms entre rodadas; nenhum ganho ou limite é afirmado para GPU física.

**Não testado:** GPU física, Iris/Oculus e shaderpacks, Sodium/Embeddium, outros mods que desenham em `AFTER_SKY`, multiplayer com dois jogadores. Nenhuma compatibilidade é afirmada.

### 0.14 (Custom Sky) — fase 2: Backdrop, branch `claude/ceu-personalizado` (22/11/2026)

**O motor mudou (só aditivo):** API `Backdrop`, `Effects.backdrop`, `SkyProfile.StateBuilder.backdrop`; cliente `BackdropFrame` e `BackdropTextures`; passes `sky` e `atmosphere` com os fundos; opção de cliente `customSkies`. A versão do build continua 0.12.0 até o release da 0.14, então `build/libs/calamidade_awakening-0.12.0.jar` deste branch **não** é mais igual ao anexo do release (SHA-256 `c1d90a41…` contra `a934968a…` do release, que não foi tocado, nem a tag `v0.12.0`, nem a `main`). Arquitetura e resultados: [CEU-PERSONALIZADO.md](CEU-PERSONALIZADO.md#fase-2-backdrop-implementado).

| Teste | Resultado | Observação |
|---|---|---|
| `./gradlew build` | verde | `BackdropCheck` novo no `checkBudget`; `checkShaders` não verificou nada nesta máquina (glslangValidator ausente; os shaders compilam no WebGL da prévia) |
| `./gradlew checkApiCompat` | verde | 89 classes e 1038 membros da base 0.12.0 presentes e compatíveis (94 classes no JAR) |
| `./gradlew checkCeuReferencia` | 26/26 | as 15 cenas da 0.12.0 com diferença **zero** (sem fundo, o caminho dos passes é o da 0.12.0); 11 cenas novas com fundos |
| `./gradlew checkFundoComposicao` (novo) | 9/9 | Atmosphere sobre fundo opaco, parcial e com buraco de alfa, com e sem passe `sky`: erro máximo 0,5 a 1,0/255 contra mix(tela, gradiente, blend); sol apagado sob fundo opaco 0,0/255 e sob fundo parcial 8/255 (o apagamento da 0.12.0 sem fundo, medido no mesmo teste, erra 16/255); eclipse 0,5/255. Controles negativos (o comportamento do protótipo da fase 1): 77,5/255 e 217/255, como deviam |
| `xvfb-run ./gradlew testeBackdrop` | 34/34 | terceira rodada; as duas primeiras falharam por erros do teste (fotos antes da entrada de 168 ticks do envelope dos efeitos longos, sondas na face de cima, a névoa da barra do dragão no End, métrica do horizonte), sem mudança no motor para isso. Lista abaixo |
| `xvfb-run ./gradlew testeCeu` | 20/20 | regressão do céu procedural em jogo (eclipse em três dimensões, respawn, relogin, dimensão de teste) |
| `./gradlew testeJogo` | 61/61 | nesta rodada, a cratera grande deu pior tick de 33,6 ms (limite 50). **Isso não resolve a falha anterior** (88,2 e 51,0 ms, abaixo): a causa continua não isolada e o caso continua pendente |
| `./gradlew -p examples/vfx-sample build` | verde | |

**`testeBackdrop` (llvmpipe, 1280 × 720):** nada desenhado nem carregado sem addon; ordem `AFTER_SKY` → RimuLib → `AFTER_LEVEL`, framebuffer principal, profundidade 1 depois do fundo; as cinco faces visíveis do cubemap na direção documentada (cor exata); fundo estático sem passe `sky` nem `atmosphere`; giro de 90°; panorama com alfa 0,5; gradiente; sol e lua cobertos pelo fundo opaco e redesenhados com `vanillaSunMoon` (alfa 1,00); Atmosphere sobre o fundo (medido (37,32,92) = esperado); lente (81% dos pixels da grade deslocados); eclipse escurece o fundo e o sol redesenhado vai de 1,00 a 0,00 na totalidade; sem fundo com cegueira, escuridão, câmera em lava e em neve em pó, e na ilha central do End com a névoa da barra do dragão; horizonte: faixa 0/255 mais clara que o fundo com a névoa casada, 90/255 sem ela; terreno idêntico com e sem fundo (estado de renderização devolvido); `customSkies` desligado e ligado; textura reaproveitada entre fundos e instâncias; recarga de recursos libera as 4 texturas e recarrega só a que está em uso; transição de perfil no End com dois fundos desenhados e a tela na mistura de A e B (t = 0,55), sem o céu do jogo; céu do Overworld igual (diferença zero) antes e depois de tudo, com a hora parada. Capturas: [jogo](ceu-previas/backdrop-fase2-jogo.jpg) e [prévia](ceu-previas/backdrop-fase2-previa.jpg).

**Custo (software, llvmpipe, só tendência; GPU física pendente):** mediana do tempo de quadro em três rodadas — sem fundo 20,4 / 17,8 / 19,2 ms; cubemap 20,7 / 19,2 / 22,1 ms; panorama (esfera 64 × 32) 22,0 / 20,9 / 20,9 ms. A diferença fica dentro do ruído entre rodadas (até ~3 ms); o rasterizador por software paga cada pixel do fundo. Nenhum passe de pós é ligado por um fundo estático; com camadas ou atmosfera, os passes que já rodam fazem duas consultas de textura a mais por pixel de céu.

**Não testado:** GPU física, Iris/Oculus e shaderpacks, Sodium/Embeddium, outros mods que desenham em `AFTER_SKY`, multiplayer com dois jogadores. Nenhuma compatibilidade é afirmada.

**Pendências mantidas:** a cratera grande do `testeJogo` (abaixo; não aprovada até isolar a causa), a pulsação no Overworld e o multiplayer manual da 0.12.0, e os números de custo das receitas 18 a 21, que divergem do volume planejado e precisam de medição em jogo (revisão documental, abaixo).

### Revisão documental da Terrain API — escolha da operação e custo (22/11/2026)

**Só documentação; nenhum código mudou.** `build/libs/calamidade_awakening-0.12.0.jar` continua com o SHA-256 do release v0.12.0 (`a934968a…`). Novas seções em [TERRENO-0.11.md](TERRENO-0.11.md): "Escolher a operação" (modos, tabela de decisão, cinco exemplos comparáveis, papel das receitas 18 a 21) e "Custo de uma destruição"; regra 11 no `AGENTS.md`; skill `calamidade-efeitos`; notas nas receitas 18 a 21 (só texto, código intacto).

- **Conferido no código:** sem `burn`, o planejador marca como `SEAL` só os blocos que tocam o espaço cavado por uma face (com `burn`, toda a casca até a espessura); o commit veda fluidos e queima não sólidos em `SEAL`, sem trocar sólidos; `fill` é escrito por cima de tudo, inclusive do ar; o calor do cliente usa espessura mínima 1 (`terrain.fsh`), então aparece sem `burn`; o orçamento `terrainBlocksPerTick` conta entradas percorridas (mudem ou não), é global e atende as tarefas **em ordem de chegada**, descontando a cota inteira de cada uma (o texto antigo dizia "dividido entre as edições" e foi corrigido no capítulo, no `AGENTS.md` e na receita 20); as verificações de proteção rodam num tick só, fora do orçamento; no marcador, um plano ainda não pronto é esperado (`join`) na thread do servidor.
- **Contagens com o planejador puro** (`TerrainPlanner.plan` nas classes do build, mundo plano hipotético: sólido abaixo da origem): os números da tabela do capítulo. A mesma conta dá 73 508 planejados e 36 754 escritos para a esfera r24 com casca de 2, iguais aos registrados em jogo na 0.11.1. Os exemplos novos do capítulo foram construídos e validados (`validate`) contra essas classes.
- **Divergência anotada, não corrigida:** as linhas "Custo" das receitas 18 a 21 ("~1 700", "~1 900", "~1 300", "~700 blocos planejados") ficam abaixo do volume planejado que o planejador dá para as mesmas formas (2 112..2 216, 3 493..3 616, 2 359..2 481 e 2 705..2 776 sem a estrutura, em 40 origens, yaws e seeds). Podem ter sido medidas como blocos escritos num mundo específico; precisam de uma medição em jogo antes de mudar o texto.
- **Cratera grande do `testeJogo` (não resolvido, continua não aprovado; registro da rodada abaixo mantido):** a edição do teste é `sphere(24)` com `burn(…, 2)` e `noHeat()`, **sem preenchimento**; o marcador é o tick 5. Hipóteses, nenhuma comprovada: (a) o pior tick é o das verificações de proteção (fora do orçamento; 19 a 22 ms na 0.11.1 para essas 73 508 posições) somado a algo da máquina; (b) com a máquina carregada, o plano não ficou pronto até o tick 5 e espera do plano, verificações e primeiro lote de 16 384 entradas caíram no mesmo tick; (c) variação de JIT, coletor de lixo ou CPU compartilhada. O relatório atual não diz qual tick foi o pior; um próximo passo seria registrar o tempo por tick e por fase no `Medidor`. O limite de 50 ms não foi mudado.
- **Verificações desta revisão:** `./gradlew build` verde (`checkBudget` com `TerrainCheck`, `checkRecipes`, `checkApiDocs`, `checkApiCompat`, `checkModVersion`; `checkShaders` sem glslangValidator nesta máquina, só aviso); `python3 scripts/gerar_manual.py`; links e âncoras dos arquivos alterados conferidos por script; `git diff` só com arquivos de documentação. Não rodados, porque nenhum código executável mudou: `testeJogo`, `testeCliente`, `testeCeu`, `testeBackdrop`, `checkCeuReferencia` e o build do vfx-sample.

### 0.14 (Custom Sky) — fases 0 e 1, branch `claude/ceu-personalizado` (22/11/2026)

**Nenhum código do motor mudou:** `build/libs/calamidade_awakening-0.12.0.jar` continua byte a byte igual ao anexo do release v0.12.0 (`a934968a…`). Esta rodada criou guardas de regressão e um experimento só no mod de teste. Arquitetura e resultados: [CEU-PERSONALIZADO.md](CEU-PERSONALIZADO.md).

| Teste | Resultado | Observação |
|---|---|---|
| `./gradlew build` | verde | `checkShaders` não verificou nada nesta máquina (glslangValidator ausente; só aviso, como previsto fora do CI) |
| `./gradlew checkApiCompat` (novo, no `check`) | verde | autoteste 7/7; 89 classes e 1038 membros da base 0.12.0 |
| `./gradlew checkCeuReferencia` (novo) | 15/15 | duas gerações seguidas com diferença zero; escurecer a fenda em 20% é acusado nas duas cenas que a mostram |
| `xvfb-run ./gradlew testeBackdrop` (novo) | 13/13 | três rodadas; a primeira deu 12/13 por uma hipótese minha de ordem dos passes, corrigida pelo `javap -c` |
| `xvfb-run ./gradlew testeCeu` | 20/20 | regressão do céu em jogo |
| `./gradlew testeJogo` | **60/61, duas rodadas** | falhou só o limite de tempo "cratera grande com a casca externa": pior tick 88,2 ms e depois 51,0 ms, contra o teto de 50 ms (o release teve 61/61 em outra máquina). O motor é o mesmo JAR; o mais provável é a máquina (4 núcleos compartilhados), mas a causa não foi isolada e o caso **não está aprovado** nesta rodada |
| `./gradlew -p examples/vfx-sample build` | verde | |

Pendências da 0.12.0 (multiplayer com dois jogadores, pulsação no Overworld) continuam abertas, como na seção abaixo.

### Versão 0.13.0 — Bosses (publicada: release v0.13.0)

**Publicada** (workflow Release `45229440917`, tag `v0.13.0` no commit `2c90f60`). Compilada e testada por software (servidor dedicado e cliente Mesa llvmpipe sob xvfb). Base: `8cfd93a`
(0.12.0); nada da 0.14. GPU física, shaderpacks e dois jogadores reais pendentes.

#### Depois do release v0.13.0 (23/11/2026)

Workflow Release `45229440917` (sucesso), tag `v0.13.0` no commit `2c90f60`. Anexos só `calamidade_awakening-0.13.0.jar`,
`vfx-sample-1.10.0.jar` e `SHA256SUMS.txt`; baixados, `sha256sum -c` OK e **iguais aos do candidato** (`a427a90d…`,
`56b2832a…`): o build do workflow reproduziu o local. Sem "DEVELOPMENT" no `neoforge.mods.toml` e sem classes da 0.14 ou
GeckoLib nos JARs publicados. `examples/consumidor` passou para a 0.13.0 (faixa `[0.13.0,0.14.0)`, SHA-256 publicado) e
`./gradlew -p examples/consumidor clean build`, sem endereço alternativo e com o JAR apagado de `libs/`, baixou
`calamidade_awakening-0.13.0.jar` do release, conferiu o SHA-256 e compilou.

#### Candidato final 0.13.0 (23/11/2026, quarta sessão)

**Commit de preparação `1789722`** sobre `59080b5` (histórico preservado): `neoforge.mods.toml` sem o comentário e o
sufixo DEVELOPMENT BUILD (descrição igual à dos releases anteriores); "em desenvolvimento" → "preparada para
publicação" em `MUDANCAS.md`, `AGENTS.md`, `docs/ROADMAP.md`, `docs/BOSSES-0.13.md` e aqui; manual regerado;
`syncRecipes` e `apiDocs` sem diferença. `build.gradle`, versões, dependências, `release.yml`, notas da v0.13.0, receitas
e vfx-sample sem mudança. **Ainda não publicada:** sem merge na `main`, sem tag, sem workflow.

Rodada consolidada de release, uma vez:

| Verificação | Resultado |
|---|---|
| Build limpo numa worktree nova de `1789722` (sem `build/`, `libs/`, `dist/`): `./gradlew clean build dist --no-build-cache` | verde: RimuLib baixada do CurseForge e conferida (`15ccd495…`), `checkApiDocs`, `checkBudget` (todos PASS, `BossCheck` incluso), `checkFrustum`, `checkModVersion` (0.13.0; vfx-sample 1.10.0 exige `[0.13.0,0.14.0)`), `checkRecipes`, `checkShaders` (13 shaders, glslangValidator 15.1) |
| `./gradlew -p examples/vfx-sample clean build --no-build-cache` | verde |
| Marcas de desenvolvimento | nenhuma ("DEVELOPMENT BUILD", "do not distribute", "em desenvolvimento") em nenhum arquivo dos dois JARs |
| Metadados do motor | `version="0.13.0"`; Minecraft `[1.21.1]`, NeoForge `[21.1,21.2)`, RimuLib `[1.3.0,2.0)`, todos `BOTH`; nenhuma outra dependência (sem GeckoLib) |
| Metadados do vfx-sample | `1.10.0`; motor `[0.13.0,0.14.0)`, RimuLib `[1.3.0,2.0)` |
| Isolamento cliente/servidor | bytecode (`javap -v`) das 227 classes fora de pacotes `client`: nenhuma referência a `net/minecraft/client` ou `com/mojang/blaze3d` (controle: `BossBarClient` tem 142) |
| GeckoLib | nenhuma classe ou texto `geckolib`/`software/bernie` no JAR |
| 0.14 | nenhum dos 107 arquivos que a 0.14 acrescenta sobre `8cfd93a` existe em `1789722` |
| Recursos | 371 entradas; `assets/` igual ao da 0.12.0 exceto `lang/en_us.json` e `lang/pt_br.json`; 12 arquivos de shader |
| Reprodutibilidade local | o mesmo commit compilado de novo no repositório principal deu os mesmos SHA-256 |

**JARs candidatos (build local; não publicados):**

```
a427a90dd471c8d83abe3be8a64e034e52c2bc8413250d816ec6e19f5decb0ff  calamidade_awakening-0.13.0.jar
56b2832ae2c8c670358f597286bb742c04657ee04e5a3e95abc1329cdaf069e0  vfx-sample-1.10.0.jar
```

O workflow de release recompila no GitHub: os hashes publicados precisam ser conferidos contra estes no momento da
publicação; se diferirem (por exemplo por causa do commit de merge na `main` ou do ambiente), investigar antes de
anunciar.

Reaproveitado sem nova execução (o código Java validado não mudou; desde então só o metadado `description`, Javadoc e
documentos): `testeJogo` 82/82 e `testeChefe` 15/15 (revisão pré-release), compatibilidade da API com a 0.12.0,
consumidor isolado. Continuam pendentes: dois jogadores reais (TESTE-REAL.md, parte 11), troca de dimensão do chefe em
jogo, GeckoLib real, GPU física, shaderpacks e outros renderizadores; a barra pode ficar visível por até 0,5 s depois de
o jogador trocar de dimensão.

#### Preparação final do release (23/11/2026, terceira sessão)

**Candidata ao release:** `claude/bosses-0.13` avançado de `233763a` para `50099ab` por avanço simples (push sem força,
aceito); é o mesmo commit de `claude/pensive-clarke-bfqzz1`, então as correções da revisão estão na branch candidata.
`main` (`8cfd93a`) e `claude/ceu-personalizado` (`ab2a97d`) intocados; nenhuma tag `v0.13*`. O JAR continua marcado
DEVELOPMENT BUILD.

**Nenhum teste automatizado foi executado nesta sessão**: nenhum código do motor mudou (só documentação), então valem
os resultados da revisão pré-release abaixo, todos sobre o código de `50099ab` (`testeJogo` 82/82, `testeChefe` 15/15,
`build`/`dist`, `checkShaders` 13, vfx-sample, consumidor isolado).

Revisão estática desta sessão (código do NeoForge 21.1.267 conferido no `neoforge-21.1.267-sources.jar`):

- **Chefe trocando de dimensão — sem defeito.** `Entity.changeDimension` cria a cópia, chama `restoreFrom` (que passa
  por `saveWithoutId`/`load` e copia os attachments, logo o estado do chefe), remove a antiga com `CHANGED_DIMENSION`
  (não destrói o estado) e só então `addDuringTeleport` da nova. No `EntityJoinLevelEvent` da nova, o `BossServer`
  encerra o controlador antigo (`end(false)`: sequência parada, sustain e evento de fase soltos, `boss_v1` de remoção e
  barra vanilla removida para quem via na dimensão antiga) e cria um novo, retomado no tick seguinte na nova dimensão,
  com a barra só para jogadores dela (`viewers` filtra por nível). Um controlador por UUID (mapa `ACTIVE`): sem
  duplicata. Instâncias presas à entidade antiga acabam sozinhas (`StageNetwork.lost()`: âncora removida ou em outro
  nível). Limitações: sequência em andamento termina na chegada; o handle antigo deixa de valer (documentado).
- **Dois jogadores, entrada tardia, alcance, logout, dimensão do jogador, dois chefes — lógica conferida.** Cada barra
  é um `ServerBossEvent` com UUID próprio; quem passa a ver recebe o estado `boss_v1` atual antes de ser adicionado;
  troca de fase manda um pacote a cada jogador que vê; logout tira o jogador da barra (o cliente limpa no logout);
  dimensão e respawn são revistos a cada 10 ticks. Limitação: por até 0,5 s depois de trocar de dimensão a barra pode
  continuar visível (e com progresso) para aquele jogador. Não há pacote por tick. **Dois clientes reais não foram
  testados** (não há ambiente com dois clientes aqui): roteiro manual curto em TESTE-REAL.md, parte 11 (casos 103 a 110).
- **Limpeza — sem defeito.** Morte: regra de morte no mesmo tick (sai da fase, solta o que ela mantinha), barra em 0;
  remoção da entidade (`KILLED`) → controlador encerrado e estado apagado. Sem regra de morte, o que a fase mantinha é
  solto quando a entidade é removida (~1 s). `discard`/`detach`/3 falhas → encerrado e estado apagado. Descarregar ou
  trocar de dimensão → visual solto, estado mantido. Servidor parando → mapas limpos; eventos globais da fase não são
  persistentes. Timeline: a sequência é parada (`stopSequence`) em morte, fase forçada e encerramento; sustain recebe
  `release()` (ou `stop()` se não puder). Rig Anchors no cliente: capturas por (id, nome) conferidas pela UUID,
  podadas a cada 128 quadros e limpas no logout; provider com erro é removido.

#### Revisão pré-release (23/11/2026, sessão separada; branch `claude/pensive-clarke-bfqzz1` sobre `233763a`)

Auditoria estática da Boss API (persistência, fases e sinais, barra e multiplayer, anchors, limites), do
empacotamento e da documentação. Achados e o que foi feito:

| Achado | Classe | Situação |
|---|---|---|
| O controlador avançava (tempo da fase, regras, ações periódicas) com a entidade carregada mas **não processada** (chunk na borda da visão) ou com `/tick freeze`: um chefe parado podia trocar de fase sozinho | correção recomendada | corrigido (`BossServer.processed`); a barra continua seguindo vida e alcance |
| Rótulo de fase ou id de estilo com mais de 256 caracteres passava na definição e fazia o `boss_v1` falhar ao codificar (pacote ao jogador) | correção recomendada | corrigido: recusado na definição (`IllegalArgumentException`) |
| `testeChefe` falhava 2/15 neste ambiente (o mesmo com o `BossServer` da `233763a`): a 200 blocos o chunk do golem foi descarregado e recarregado; o motor retomou o controlador certo, mas o roteiro usava o handle e o objeto antigos, o `detach` não fazia nada e a barra ficava (o que também derrubava a verificação do Sentinela) | defeito do teste | roteiro corrigido (acha o controlador atual pela UUID; o detalhe registra a recarga) |
| Handle guardado depois de o chunk descarregar fica inválido (`alive()` false); nada dizia isso ao modder | documentação | Javadoc de `Bosses.Handle` e guia (seção 8 do capítulo) |
| Seções de plano do `BOSSES-0.13.md` citavam nomes que não existem (`boss/BossData`, `.through(...)`, marcador `fim`, `RigAnchors.serverPose`, `AnchorPose`, `Effects.follow`), "3 falhas pausam" (removem) e "prioridade normal" (é `LOW`); prometiam um exemplo GeckoLib na receita que não existe | documentação | corrigido; seção 8 nova: guia do modder (14 itens) só com APIs do JAR, GeckoLib como esqueleto **não testado** |
| O workflow de release publicaria um JAR ainda marcado DEVELOPMENT BUILD ou com tag diferente da versão | correção recomendada | `release.yml` confere tag × `build.gradle` e recusa o aviso |
| Faltavam as notas `.github/release-notes/v0.13.0.md` (o workflow exige) | preparação | escritas, sem afirmar compatibilidade não testada |

Sem bloqueadores encontrados no código. Conferido sem mudança: limites (`maxPerBoss` só com controlador confirmado;
mesma contagem e recarga da entidade, `equals` ignora a marca; total 64 e reserva valem; mob comum continua em 4);
persistência (estado gravado a cada tick processado, retomado ao carregar; id desconhecido descartado; morte e
`discard` apagam; descarregar e trocar de dimensão só soltam o visual; eventos globais da fase não são persistentes, então
nada fica preso no mundo depois de o chefe morrer, ser removido ou descarregar); barra (só na mesma dimensão e no
alcance, revisão a cada 10 ticks, logout, remoção por `boss_v1`; progresso só com 0,5% ou 5 ticks; nenhum pacote por
tick); anchors (pose do cliente só visual, servidor usa `approximate`; plano B estático); isolamento cliente/servidor
(`boss/`, `net/`, `api/` e `api/v1` sem classes de cliente; o `testeJogo` carrega o mod num servidor dedicado).

**Executado nesta sessão** (container novo; RimuLib baixada e conferida pela task):

| Teste | Resultado | Por quê |
|---|---|---|
| `./gradlew build` e `dist` | verdes | `BossCheck` com 3 casos novos (estilo e rótulo longos recusados, rótulo de 256 aceito); `checkApiDocs` (referência regerada: só textos de Javadoc mudaram), `checkRecipes`, `checkModVersion` |
| `./gradlew checkShaders --rerun` com glslangValidator 15.1 | 13 shaders compilados | o CI de release exige; na sessão anterior só tinha avisado |
| `./gradlew -p examples/vfx-sample build` | verde | contra o JAR desta revisão |
| `./gradlew testeJogo` (uma rodada, duas fases) | **82/82** | as 79 anteriores mais 3 novas: chefe num chunk carregado sem processar entidades fica na fase `a` com 0 ticks por 60 ticks; volta a andar quando o chunk passa a processar; com `/tick freeze` o tempo da fase não anda (0 → 0 em 30 ticks). Reinício: chefe de volta na fase `b` com 17 ticks (salvo com 10; o mundo andou 283) |
| `xvfb-run -a ./gradlew testeChefe` | 13/15 → **15/15** | 1ª: duas falhas (acima); 2ª, com o `BossServer` da `233763a`: as mesmas duas (não vinham da correção); 3ª, com diagnóstico: golem `UNLOADED_TO_CHUNK` e controlador retomado na fase `c`; 4ª, com o roteiro corrigido: 15/15 (inclui o caminho "chunk descarregado → chefe retomado na fase certa com a barra") |
| Consumidor contra a 0.13.0, **isolado** | compila | cópia de `examples/consumidor` no scratchpad com versão e SHA-256 do JAR local e `-Pcalamidade.url=file://…`; `examples/consumidor` continua apontando para o release 0.12.0 |
| JAR | conferido | 371 entradas; nenhum dos 107 arquivos que a 0.14 acrescenta sobre `8cfd93a`; nada de GeckoLib; `version="0.13.0"` e o aviso DEVELOPMENT BUILD no `neoforge.mods.toml` |

**Reaproveitado da sessão anterior (sem mudança no que valida):** compatibilidade da API com a 0.12.0 (nenhuma assinatura
mudou nesta revisão, só Javadoc); `testeCeu`, `testeCliente`, `testeMedicao`, `testeAtlas`, `testar_glsl.cjs` e
`previa_passes.cjs` (nenhum shader, passe, escritor de terreno, perfil ou Atlas mudou).

**Pendente (não bloqueante, nada afirmado sem evidência):** dois jogadores reais num servidor dedicado (entrada tardia,
alcance, troca de dimensão do jogador e do chefe, logout, dois chefes visíveis ao mesmo tempo para os dois) — só a lógica
foi testada, com um jogador; troca de dimensão **do chefe** não tem teste automatizado (arquitetura: estado copiado
com a entidade, visual solto e retomado); mod real com GeckoLib; GPU física; Iris/Oculus, Sodium/Embeddium e outros
renderizadores; um chefe que volta quando `bossMaxActive` está cheio fica sem controlador até o próximo carregamento
(estado mantido, aviso no log); o mesmo efeito de evento global em dois chefes ao mesmo tempo (o segundo fica sem ele).

##### Procedimento de publicação da 0.13.0 (cada passo só com autorização explícita)

Candidata: `claude/bosses-0.13` em `50099ab`. Notas: `.github/release-notes/v0.13.0.md` (caminho que o workflow lê).

1. Opcional, recomendado: TESTE-REAL.md parte 11 (dois jogadores) e uma GPU física; registrar aqui.
2. **Feito em `1789722`** (commit de preparação; itens abaixo conferidos). **Commit de release** em `claude/bosses-0.13` (único lugar onde o aviso sai):
   - `src/main/resources/META-INF/neoforge.mods.toml`: apagar a linha de comentário "0.13 em desenvolvimento…" e o
     sufixo ` [DEVELOPMENT BUILD of 0.13 (bosses) — not a published release; do not distribute]` da `description`;
   - texto "em desenvolvimento / não publicada" → "publicada" em `MUDANCAS.md` (linha de estado e título da 0.13),
     `docs/ROADMAP.md` (0.13), `docs/BOSSES-0.13.md` (quadro de estado), `AGENTS.md` (linhas 15 e 17) e no título
     desta seção;
   - `python3 scripts/gerar_manual.py` e `./gradlew syncRecipes`; reler `.github/release-notes/v0.13.0.md`.
3. **Build limpo** numa worktree nova do commit de release (sem `build/`, `libs/`, `dist/`):
   `./gradlew clean build dist --no-build-cache` (com glslangValidator) e `./gradlew -p examples/vfx-sample build`;
   conferir que o `neoforge.mods.toml` dentro do JAR não tem "DEVELOPMENT BUILD"; `sha256sum` dos dois JARs.
4. **PR** `claude/bosses-0.13` → `main` (sem merge automático); revisar o diff (só 0.13, nada da 0.14); merge comum.
   Depois do merge: trocar "preparada para publicação" por "publicada" só depois do release existir (commit de documentação).
5. **Release**: Actions → Release → Run workflow no `main`, tag `v0.13.0`, título `Bosses` (release "Calamidade_Awakening
   0.13.0 — Bosses"). O workflow cria a tag no commit do `main`, recusa tag ≠ `0.13.0` e o aviso de desenvolvimento.
6. Conferir anexos: só `calamidade_awakening-0.13.0.jar`, `vfx-sample-1.10.0.jar` e `SHA256SUMS.txt`; SHA-256 iguais
   aos do passo 3; `sha256sum -c` dos anexos baixados.
7. **Depois do release publicado:** `examples/consumidor/build.gradle` com `calamidadeVersao = '0.13.0'` e o SHA-256
   publicado; `./gradlew -p examples/consumidor clean build` sem endereço alternativo; registrar aqui. Antes disso o
   consumidor fica no 0.12.0 (o JAR 0.13.0 ainda não existe no GitHub).

Os JARs da revisão (`f2b352e1…` do motor no último build, depois do Javadoc de `Bosses.Handle`; o consumidor isolado
compilou contra o build anterior, `39d335c7…`, com as mesmas assinaturas) são de **desenvolvimento**: não publicar; o
JAR oficial sai do commit de release (passo 3).

#### Executado (23/11/2026, sessão da implementação)

| Teste | Resultado | Cobre |
|---|---|---|
| `./gradlew build` | verde | `checkBudget` com `BossCheck` (máquina: ordem, uma transição por tick, `minDwell` sem avaliar, sequência com trava, morte quebra a trava, nada depois da morte, `force`, restauração com fase desconhecida e sequência pendente, `when` só no intervalo, histerese por permanência; anchors: corpo e cabeça na convenção do Minecraft, matriz com os eixos invertidos do modelo vanilla, matriz degenerada, Gram-Schmidt, extrapolação igual à pose estática girada, janela de 10 ticks; barra: progresso, envio de 0,5% e de 5 ticks, marcas, fantasma, clarão com acessibilidade, escala; `maxPerBoss`: 8 com controlador, 4 sem, total e reserva, jogador fora da regra, marca sem identidade nova; `Boss.builder`; `Point.socket`; ida e volta do `boss_v1`, remoção em 17 bytes), `checkApiDocs` (Javadoc em todos os membros novos), `checkRecipes`, `checkModVersion` (motor 0.13.0, vfx-sample 1.10.0 exige `[0.13.0,0.14.0)`); `checkShaders` só avisou (glslangValidator ausente; nenhum shader mudou) |
| `./gradlew dist` e `./gradlew -p examples/vfx-sample build` | verdes | o exemplo compila contra `dist/calamidade_awakening-0.13.0.jar` |
| `./gradlew testeJogo` | 79/79 | as 63 verificações anteriores (Terrain API, eventos globais, perfis, reinício) mais 16 de chefes: attach e attach repetido, fase invulnerável cancela dano, `afterTicks`, aura `sustain` com o chefe como fonte, sinal que espera o `minDwell` e sequência que trava até acabar, vida abaixo de 50%, ordem a-b-c-d sem duas transições no mesmo tick, `maxPerBoss` (8 com controlador; 4 com a marca sem controlador; comuns e marcadas na mesma contagem 4 + 4), 3 falhas de callback desligam o controlador, estado de chefe indefinido descartado, `detach` e `phase()`, `/calamidade boss list`; **reinício**: chefe descarregado na fase b com 11 ticks, mundo andou 273 ticks, voltou com 17 (tempo decorrido da fase, não do mundo); morte leva à fase de morte e o controlador some com a entidade |
| `xvfb-run -a ./gradlew testeChefe` | 15/15 | numa só inicialização, com o vfx-sample 1.10.0: a `RenderLayer` do golem captura os olhos no quadro (3 anchors resolvidos por captura); pose capturada a 0,123 bloco do anchor estático e frentes alinhadas (produto escalar 1,000: eixos do modelo vanilla corretos); fora da tela, 3 anchors carregados e, depois de 10 ticks, 3 estáticos (o feixe não some); `boss_v1` chega e o estilo segmentado substitui a barra vanilla; troca de fase chega ao cliente; "forçar barras vanilla"; escala 2 e alto contraste; linha do F7; fora do alcance (200 blocos) a barra some e volta na fase atual (entrada tardia); `detach` remove a barra; **Sentinela do Eclipse**: `/vfxsample chefe`, despertar → combate em 60 ticks, vida a 30% → rugido trava → fúria, eclipse em área (2 camadas de céu), morte → derrota, barra e controlador somem. Capturas em `run/teste-chefe/screenshots/` (anchor e feixe, barra segmentada, fase c, vanilla, escala 2 com contraste, combate e fúria do Sentinela) |
| Compatibilidade da API | sem remoções | `docs/ai/API-REFERENCIA.md` (gerada com javap do JAR) comparada com a do `8cfd93a`: 422 linhas novas; as 5 "removidas" são o cabeçalho de versão e o texto do Javadoc de `equals`/`hashCode`/`toString` de `EffectSource` e `Point`, com as mesmas assinaturas |

#### Correções achadas pelos testes

- `testeJogo` (1ª rodada): um sinal enviado logo depois de uma troca de fase era descartado durante o `minDwell` (a máquina não avaliava as regras e o tick limpava os sinais). Corrigido: `BossMachine.Step.evaluated`; o sinal espera a avaliação. O cenário de reinício também foi refeito: o chefe continuava processado (chunk forçado) até o servidor parar, então o teste não separava tempo da fase de tempo do mundo; agora o chefe é descarregado antes.
- `testeJogo` (2ª rodada): a verificação da trava olhava 3 ticks depois do sinal, antes do fim do `minDwell` (o motor estava certo: b@807, c@857 = 20 de permanência + 30 de sequência). O teste passou a esperar a trava.
- `testeChefe` (1ª rodada): o cliente parou na tela de "ajustes experimentais" (dimensão do vfx-sample); o roteiro passou a respondê-la como o `RoteiroCeu`.

#### Pendente

- GPU física (custo da barra personalizada, da captura de anchors e do Sentinela; tudo foi visto só por software).
- Iris/Oculus, Sodium/Embeddium e outros mods de renderização com a captura de anchors (nenhuma compatibilidade afirmada).
- Dois jogadores reais num servidor dedicado vendo a mesma barra (entrada tardia, alcance, troca de dimensão); os testes cobrem um jogador e a lógica de alcance.
- GeckoLib real: a receita mostra a captura num renderizador do addon, mas nenhum mod com GeckoLib foi testado nesta etapa.
- Continuam as pendências da 0.12.0 abaixo (pulsação no Overworld, variação de tempo da cratera grande, custos de receitas de Terrain).

#### Reaproveitado ou dispensado (sem mudança no que validam)

`testeCeu`, `testeCliente`, `testeMedicao`, `testeAtlas`, `node scripts/testar_glsl.cjs` e `node scripts/previa_passes.cjs`: nenhum shader, passe de céu, escritor de terreno, perfil de qualidade ou Atlas mudou. Valem os resultados da 0.12.0 abaixo.

### Versão 0.12.0 — Sky & World Events (último release publicado)

**Compilada e testada por software (Mesa llvmpipe); GPU física e dois jogadores pendentes ([TESTE-REAL.md, parte 10](TESTE-REAL.md#parte-10--céu-eventos-globais-e-céu-por-dimensão-0120)).**

#### Testes automatizados (22/11/2026)

| Teste | Resultado | Cobre |
|---|---|---|
| `./gradlew build` | verde | `checkBudget` com `SkyCheck` (direções na convenção do Minecraft e iguais a `Vec3.directionFromRotation`, ângulo, tamanho angular, trilhas, validação, registro, cobertura do eclipse, seleção por perfil, quadro do sol e da lua igual ao JOML, cantos do sol e da lua, base local, escurecimento e rampa de 34 ticks, limites 2/4/6/8, lente), `WorldEventCheck` (admissão com limite e prioridades, escopos, entrada tardia com sustain e release, fim, persistência em NBT binário, opções, raios ao longe determinísticos), `WorldEventSyncCheck`, `SkyProfileCheck` (perfis, transições, persistência, `sky_profile_v1`); `checkShaders` (13 shaders, glslangValidator 15.1), `checkApiDocs`, `checkRecipes`, `checkModVersion` |
| `node scripts/testar_glsl.cjs` | 173/173 | 34 casos novos de céu e lente, com valores do Java |
| `node scripts/previa_passes.cjs ceu` | folha em `docs/ceu-previas/` | passes reais `sky` e `atmosphere`; desde esta versão com framebuffers de 8 bits entre os passes, como o jogo |
| `./gradlew testeJogo` (servidor dedicado, duas fases) | 61/61 | 10 casos novos: início SERVER persistente, duplicado recusado, limite de 4 com prioridades (menor recusada, maior troca a menor), laço até o release com o cue a cada volta, `/calamidade world list` e `stop`, céu do End de "a" para "b"; no reinício, evento persistente retomado na fase (idade 360 → 620: continuou do salvamento), não persistente acabou, céu do End em "b", release depois de retomar encerra em 100 ticks |
| `xvfb-run ./gradlew testeCeu` (cliente, vfx-sample 1.9.0) | 20/20 | custo com 0/1/4/8 camadas (perfil de teste), eclipse global recebido e na totalidade (2 camadas, passe), F7 (linhas "Céu" e "Eventos globais"), Nether (SERVER), as três receitas novas, respawn durante o evento, relogin com o servidor integrado fechado e reaberto (evento persistente de volta na fase: idade 229 → 327), dimensão de teste com o evento e os três estados |

**O que o teste em jogo achou e foi corrigido:** (1) a coroa do eclipse saía um anel laranja e as estrelas sumiam no Overworld: o passe de atmosfera, depois do passe `sky`, subtraía de novo o brilho do céu do dia, e o framebuffer de 8 bits do jogo já tinha cortado a coroa em 1. A prévia, em ponto flutuante, não mostrava. Agora o passe `sky` pinta o céu da atmosfera antes do escurecimento e das camadas, e a prévia usa 8 bits entre os passes. (2) Na dimensão de teste, com o AUTO em LOW (2 camadas), o céu da dimensão tirava a vaga do eclipse global: eventos globais agora vêm antes do perfil. (3) Abrir um mundo com a dimensão do exemplo mostra uma vez "Os mundos com ajustes experimentais são incompatíveis" (dimensão por datapack): documentado no capítulo e na receita 26; o teste confirma a tela como o jogador faria. (4) No roteiro do servidor, uma espera de teste esperava a si mesma na thread do servidor (erro do teste, não do motor).

- **Depois do release v0.12.0** (workflow Release, tag no commit `26a9080`): anexos só `calamidade_awakening-0.12.0.jar`, `vfx-sample-1.9.0.jar` e `SHA256SUMS.txt`, com os mesmos SHA-256 do build local (`a934968a…` e `fc8809d4…`); `./gradlew -p examples/consumidor clean build`, sem endereço alternativo e com o JAR apagado de `libs/`, baixou `calamidade_awakening-0.12.0.jar` do release no GitHub, conferiu o SHA-256 e compilou.
- **Conferido de novo numa sessão separada (22/11/2026):** os três anexos baixados do release passam no `sha256sum -c SHA256SUMS.txt`; build limpo do commit da tag (`git worktree` nova, sem `build/` nem `libs/`, RimuLib baixada e conferida pela task, `--no-build-cache`): `./gradlew dist` e `./gradlew -p examples/vfx-sample build` deram os mesmos SHA-256 dos anexos (build reproduzível). Nessa mesma worktree, o consumidor compilou baixando o motor de `github.com/…/releases/download/v0.12.0/` e a RimuLib do CurseForge, sem `-Pcalamidade.url`.

SHA-256 de `dist/calamidade_awakening-0.12.0.jar`: `a934968a3d135fe0795abc806c548b556bb3dd9899b74a675e978a21e7c9e460`; de `vfx-sample-1.9.0.jar`: `fc8809d414a6eceb7543ff022e680cb189c19a98ea873475c64cef88e49771f9`

#### Testes manuais do autor (relatados em 22/11/2026)

**Origem:** relato do autor na conversa de planejamento da Custom Sky Engine, depois do release. Os dados abaixo foram copiados do relato; o CSV, a GPU, a resolução, o perfil de qualidade, a cena e a carga **não foram registrados** aqui.

- Nos testes manuais feitos pelo autor, as funcionalidades avaliadas da 0.12.0 tiveram bom comportamento geral (a lista exata dos casos de TESTE-REAL.md, parte 10, executados não foi registrada).
- Uma gravação de tempos de quadro (`/calamidade_client record`): cerca de **2 553 quadros, mediana 11,41 ms, p95 18,96 ms**.
- **Limites desses números:** são o tempo de quadro inteiro durante a gravação, não o custo da Sky API. Sem as condições exatas e sem uma medição de referência (o mesmo cenário sem o efeito), não servem para comparação com outras medições nem para afirmar custo ou ganho.

#### Pendentes (adiados por decisão do autor; não aprovados)

- **Multiplayer manual com dois jogadores** (TESTE-REAL.md, casos 99 e 100): não executado.
- **Leve pulsação visual no Overworld**, observada pelo autor depois de usar `/vfxsample ceu ameaca` e `/vfxsample ceu calmo` (os comandos mudam o estado da dimensão de teste, não do Overworld). O código do cliente filtra o perfil pela dimensão do nível (`SkyProfilesClient`), mas a causa da observação **não foi identificada** e **não é um bug confirmado**. Hipóteses ainda não testadas, sem conclusão: troca de perfil pelo AUTO mudando o número de camadas pintadas; rampa de exposição do `SkyFrame` (estado único entre dimensões); comportamento do próprio jogo. Mudanças futuras em SkyProfiles, Atmosphere ou estado de renderização entre dimensões devem trazer testes de regressão específicos (ver o plano da 0.14 no ROADMAP).
- GPU física (custo dos casos 93 a 98) e Iris/Oculus (caso 102), como antes.

#### Custo do passe de céu (software)

Cliente sob Xvfb 1280 × 720, Mesa llvmpipe (LLVM 20.1.2, 256 bits), 4 núcleos, VSync desligado, distância 8, mundo plano de manhã, olhando para o sul a 25 graus; perfil de teste UNLIMITED (8 camadas por quadro); 1 camada = buraco negro de 50 graus com lente (cobre quase a tela), 4 = portal, astro com anéis, fenda e aurora, 8 = as 4 duas vezes. Janela de 6 s depois de 3 s de aquecimento.

| Camadas | Quadros | Mediana (ms) | p95 (ms) |
|---|---|---|---|
| 0 (sem passe) | 212 | 27,00 | 41,28 |
| 1 | 89 | 65,99 | 83,39 |
| 4 | 76 | 78,62 | 93,46 |
| 8 | 64 | 93,73 | 110,67 |

Por software vale a tendência: o passe custa um tanto fixo (uma passada de tela cheia; o buraco negro com lente amostra a cena duas vezes em quase todos os pixels) e cada camada a mais custa pouco, porque só trabalha perto da própria direção (recorte pelo ângulo antes de ler o resto da linha). Numa GPU dedicada, o esperado é o custo de um passe de pós comum; a medição na RTX 4060 fica para o TESTE-REAL (caso 93).

#### Capturas

`docs/gameplay/ceu-*-0120.jpg`: eclipse no Overworld, no Nether, depois do relogin e na dimensão de teste, F7, buraco negro, portal, lua gigante, quatro camadas e os três estados da dimensão de teste.

#### Etapa 1: Sky API e o sol e a lua do jogo (conferido com javap, 22/11/2026)

- **Trocar o céu no NeoForge 21.1.267.** `IDimensionSpecialEffectsExtension` tem `renderSky(ClientLevel, int, float, Matrix4f, Camera, Matrix4f, boolean, Runnable)` (padrão `false`). `LevelRenderer.renderSky` chama `level.effects().renderSky(...)` como primeira instrução e retorna se devolver `true` (`javap -c`, offsets 0 a 30): é o único jeito de substituir o céu, e substitui **tudo** (gradiente, nascer do sol, sol, lua, estrelas). Não há evento para pular só o sol: `RenderLevelStageEvent.Stage.AFTER_SKY` é disparado depois de `renderSky` (offset 453 de `renderLevel`) e não cancela nada. `RegisterDimensionSpecialEffectsEvent.register` é um `Map.put` simples, chamado em ordem de mods por `DimensionSpecialEffectsManager.init`; registrar de novo uma chave vanilla (`minecraft:overworld`) troca os efeitos de toda dimensão que a usa e o último mod vence. O motor **não** faz isso nas dimensões vanilla.
- **Geometria do sol e da lua** (`LevelRenderer.renderSky`, `javap -c`, offsets 539 a 956): mistura `blendFuncSeparate(SRC_ALPHA, ONE, ONE, ZERO)` (soma), cor `(1, 1, 1, 1 - chuva)`, pose `Ry(-90)·Rx(getTimeOfDay·360)`; sol: quadrado de meio lado 30 em y = 100, uv (0, 0) no canto (-30, -30) e (1, 1) em (30, 30), textura `textures/environment/sun.png` (32 × 32, miolo de 8 × 8 texels: ~4,3 graus de meio lado; brilho até ~11 graus); lua: meio lado 20 em y = -100, atlas `moon_phases.png` 4 × 2 com coluna `fase % 4` e linha `fase / 4 % 2`, (u0, v1) no canto (20, 20) e (u1, v0) em (-20, -20). O sol e a lua só são desenhados com `skyType() == NORMAL`, sem névoa do mundo (`isFoggyAt` ou névoa de chefe), sem lava ou neve em pó na câmera e sem cegueira ou escuridão (offsets 38 a 134).
- **Decisão:** o passe `sky` (primeiro do quadro) apaga o sol ou a lua onde uma camada ancorada neles pede (`Sky.hidesVanilla`, padrão do ECLIPSE): como a soma é aditiva, subtrai os mesmos texels (`texelFetch`, a textura do jogo pelo `TextureManager`) no mesmo quadrado, calculado com o referencial acima; onde a soma estourou em 1 (o miolo), entra a estimativa do céu do jogo, que o disco do eclipse cobre. Só quando o caminho vanilla desenhou o sol naquele quadro (as condições acima e efeitos de dimensão que **não** sobrescrevem `renderSky`, conferido por reflexão uma vez por classe). `SkyCheck` confere o referencial contra o JOML (`Matrix3f.rotateY(-π/2).rotateX`), o centro e os cantos do sol e da lua. Para dimensões próprias, a etapa 4 usa `renderSky` (o céu inteiro passa a ser do motor).
- **RimuLib 1.3.0:** `Uniforms.texture(nome, local)` carrega pelo `FxTextures` da própria RimuLib (não pelo `TextureManager`); por isso o passe usa `glTexture(nome, id)` com o id da textura do jogo. `Uniforms.vec4s` leva as máscaras do céu (até 8 vec4) ao passe de atmosfera.

### Versão 0.11.2 — Etapa 1: custo por efeito e por passe (em andamento)

**Medido por software (Mesa llvmpipe, sem GPU). Os padrões novos de LOW, BALANCED, HIGH e ULTRA esperam a mesma medição na RTX 4060 do autor ([TESTE-REAL.md, parte 8](TESTE-REAL.md#parte-8--custo-por-efeito-e-por-passe-0112-antes-dos-perfis-novos)).**

Até a 0.11.1 nunca se mediu mais de 6 efeitos desenhados nem mais de 2 passes de addon ao mesmo tempo (o teto do BALANCED). A 0.11.2 adiciona:

- **Perfil interno de teste UNLIMITED** (`FrameLimits.unlimited`), só por comando: `/calamidade_client debug unlimited [desenhados passes]` e `debug off` (o F8 também sai dele). Sem teto de desenhados (até os 96 residentes), passes comuns e HERO até 96, feixes e luzes até as linhas das texturas de dados (128 e 64). Para os addons, `post.quality()` continua HIGH: o perfil de teste não cria valor novo na API pública. O teto de 2 HERO continua. O passe do campo do motor segue com 4 marcas no máximo (o shader só tem 4), em qualquer perfil.
- **Medidor `CostProbe`**: `/calamidade_client debug measure effects|passes|all` roda sempre a mesma sequência, pede a carga ao servidor (`/calamidade bench`), aquece 4 s e grava 8 s por passo, e salva `calamidade_bench/cost-*.txt` (tabela) e `cost-*.csv` (todos os quadros). O teste automatizado e o autor rodam o mesmo código.
- **`/calamidade bench <n> mix`**: anel, cubo, teia e céu do vfx-sample alternados (efeitos do motor sem o exemplo). Desde a 0.11.2, as instâncias do bench recomeçam no mesmo lugar quando terminam, até `bench stop`, para a carga ficar constante.
- **`xvfb-run -a ./gradlew testeMedicao`**: cliente no mundo do `testeJogo`, com o vfx-sample em `mods/`, reserva de jogadores em 0 durante a medição (para o bench chegar a 60), confere que cada passo teve a carga pedida e grava a tabela, as inclinações e duas capturas.
- `checkBudget` ganhou `LimitsCheck`: perfis iguais aos tetos da `Quality`, perfil de teste, máximos de segurança, seleção de 60 candidatos (57 com 5 HERO) e estatísticas (mediana, p95, média).

#### Medição por software (22/11/2026)

Cliente NeoForge 21.1.267 sob Xvfb 1280 × 720, Mesa llvmpipe (LLVM 20.1.2, 256 bits) em 4 núcleos, limite de quadros 260, VSync desligado, distância 8, gráficos Fancy, mundo plano de dia, câmera parada olhando o arco do bench. Motor desta etapa e vfx-sample 1.8.0. `testeMedicao`: 25 de 25 verificações.

| Grupo | Passo | Quadros | Desenhados | Passes de addon | Feixes | Mediana (ms) | p95 (ms) |
|---|---|---|---|---|---|---|---|
| efeitos | base, sem efeitos | 384 | 0 | 0 | 0 | 20,50 | 26,45 |
| efeitos | 6 (anel, cubo, teia, céu) | 107 | 6,0 | 4,7 | 7,9 | 74,71 | 88,72 |
| efeitos | 12 | 70 | 11,9 | 6,5 | 23,3 | 116,03 | 132,09 |
| efeitos | 24 | 43 | 23,6 | 12,0 | 46,9 | 192,23 | 211,37 |
| efeitos | 48 | 24 | 46,5 | 22,5 | 92,0 | 336,03 | 390,31 |
| efeitos | 60 | 23 | 56,6 | 27,9 | 104,3 | 392,09 | 477,05 |
| passes | base, sem efeitos | 423 | 0 | 0 | 0 | 18,85 | 22,84 |
| passes | 12 cubos, teto 1 | 193 | 11,8 | 1,0 | 0 | 41,90 | 49,19 |
| passes | 12 cubos, teto 2 | 177 | 11,8 | 2,0 | 0 | 45,70 | 55,15 |
| passes | 12 cubos, teto 4 | 155 | 11,8 | 3,9 | 0 | 50,80 | 63,54 |
| passes | 12 cubos, teto 8 | 120 | 11,8 | 7,9 | 0 | 66,12 | 79,62 |
| passes | 12 cubos, teto 12 | 93 | 11,7 | 11,7 | 0 | 86,74 | 103,04 |

Desenhados e passes são médias por quadro. Nos passos de efeitos, os passes vêm só do anel e do cubo (a teia usa o passe único de feixes; o céu, o passe de atmosfera, fora do orçamento); 60 pedidos deram 57,9 residentes porque o anel (60 ticks) recomeça a cada 3 s e passa alguns ticks fora da janela de desenho.

Tendência (mínimos quadrados, base incluída):

- **Por efeito desenhado (mistura):** +6,5 ms de mediana e +7,8 ms de p95. Entre 6 e 60, a curva é quase reta (sem degrau): o custo cresce com o número de efeitos e de passes que eles pedem (cerca de 0,47 passe por efeito nessa mistura), não com um limite interno.
- **Por passe de addon (12 cubos sempre desenhados):** +4,9 ms de mediana e +5,8 ms de p95 pela reta; entre 1 e 12 passes, +4,2 ms de mediana por passe a mais. O primeiro passe custa bem mais (de 18,9 ms sem efeitos para 41,9 ms com 12 cubos e 1 passe): é o preço fixo de ligar o pós-processamento da RimuLib (cópias de quadro) e de chamar as 12 camadas de cliente, pago uma vez.

**Como ler:** no llvmpipe cada passe de tela cheia é desenhado pela CPU, então os milissegundos absolutos e a razão entre passe e resto do quadro são muito maiores que numa GPU. Servem para a forma da curva (linear em efeitos e em passes, custo fixo do primeiro passe), não para escolher os tetos. Os tetos da Etapa 2 saem dos números da GPU física.

Capturas da carga (não versionadas): `run/teste-medicao/screenshots/medicao-60-efeitos.png` e `medicao-12-passes.png`.

#### Testes em jogo nesta etapa

- `./gradlew testeJogo`: na primeira execução, 50 de 51, com a verificação de tempo "custo: cratera grande com a casca externa" em 76,7 ms de pior tick (limite 50 ms; a 0.11.1 registrou 24,6 ms); na segunda, sem mudança de código, 51 de 51. A Etapa 1 não toca no servidor de terreno: o bench só registra um `ServerTickEvent.Post` que não faz nada sem bench ativo. Leitura: variação da máquina compartilhada com JVM fria; se voltar a acontecer, o limite precisa de folga.
- `xvfb-run -a ./gradlew testeMedicao`: 25 de 25.

#### Build

- `./gradlew build` e `./gradlew dist`: passaram (com `checkBudget` e o `LimitsCheck` novo). Versão 0.11.2 no `build.gradle`, no `neoforge.mods.toml` e no JAR que o exemplo usa; `docs/ai/API-REFERENCIA.md` regenerado (só o título mudou: nenhuma mudança na `api.v1`).
- `./gradlew -p examples/vfx-sample build` contra o JAR 0.11.2: passou; o `vfx-sample-1.8.0.jar` saiu idêntico ao do release (SHA-256 `10b54362…`), então o exemplo 1.8.0 publicado serve para a medição.
- Rede sem mudança.

Conferido com javap (NeoForge 21.1.267): `ClientPacketListener.sendCommand(String)`, `Minecraft.getConnection()`, `Options.framerateLimit()` e `enableVsync()`, `PlayerList.op(GameProfile)`, `ServerTickEvent$Post`.

#### Medição do autor na RTX 4060 (22/11/2026)

NVIDIA GeForce RTX 4060, janela 1920 × 1009, gráficos Fancy, distância 21, mesmo comando (`/calamidade_client debug measure all`) e motor da pré-release v0.11.2-pre1. Duas rodadas:

1. **Limite de 80 FPS e VSync:** todos os passos deram mediana de 12,5 a 12,6 ms (o limite). Não mede custo, mas mostra que até 48 desenhados e 12 passes tudo coube em 80 FPS.
2. **Limite de 260 FPS, VSync ainda ligado (monitor de 144 Hz):**

| Grupo | Passo | Desenhados | Passes | Feixes | Mediana (ms) | p95 (ms) |
|---|---|---|---|---|---|---|
| efeitos | base | 0 | 0 | 0 | 6,98 | 10,41 |
| efeitos | 6 | 5,9 | 4,6 | 7,9 | 6,94 | 9,90 |
| efeitos | 12 | 11,9 | 6,5 | 23,8 | 6,94 | 10,19 |
| efeitos | 24 | 23,8 | 11,9 | 47,6 | 6,99 | 11,34 |
| efeitos | 48 | 47,7 | 23,0 | 95,2 | 7,34 | 15,70 |
| efeitos | 60 (48 residentes: reserva não estava em 0) | 47,6 | 22,9 | 95,2 | 6,96 | 15,77 |
| passes | base | 0 | 0 | 0 | 6,94 | 9,10 |
| passes | 12 cubos, 1 passe | 11,9 | 1,0 | 0 | 6,93 | 9,61 |
| passes | 12 cubos, 12 passes | 11,9 | 11,9 | 0 | 6,95 | 10,08 |

**Leitura:** com VSync a 144 Hz a mediana fica presa em 6,9 ms (o intervalo do monitor), então ela mostra folga, não o custo. Até 24 efeitos desenhados e 12 passes de addon, nada muda nem na mediana nem no p95 (dentro de 1 ms): a GPU sobra dentro de cada quadro de 144 Hz. Com 48 desenhados (23 passes, 95 feixes) a mediana sobe pouco (7,34 ms) e o p95 vai de 10,4 a 15,7 ms: começam quadros perdidos. O custo por passe isolado (12 cubos) não aparece a 144 Hz. Software e GPU concordam na forma (custo cresce com efeitos e passes, sem degrau), e a GPU mostra que o teto de hoje (6 e 2 no BALANCED) estava muito abaixo do limite desta placa.

**Padrões novos (0.11.2), a partir disso:** LOW continua 3 / 1 / 1 (placa integrada, sem medição: fica como na 0.11.1); BALANCED 8 desenhados, 3 passes, 2 HERO, 64 feixes, 32 luzes; HIGH 16, 6, 3, 128, 64; ULTRA 32, 12, 4, 128, 64 (abaixo dos 48 onde o p95 subiu). O AUTO sobe até ULTRA quando há folga e o teto corta efeitos. Pendente: uma rodada com VSync desligado, para o custo absoluto por efeito e por passe.

#### Etapas 2 e 3: perfis configuráveis e qualidade automática (22/11/2026)

- **Perfis:** `QualityProfile` LOW, BALANCED, HIGH e ULTRA (padrões na seção acima, desde a medição da RTX 4060; ULTRA usa 1,5 vez os vértices do HIGH e aparece aos addons como HIGH). Cada perfil tem os seis tetos no config de cliente (`[quality.low]`, `[quality.balanced]`...), com máximos de segurança (desenhados 64, passes 16, passes HERO 8, HERO 4, feixes 128, luzes 64; HERO nunca acima dos desenhados).
- **AUTO (padrão novo, `quality.mode`):** janelas de 2 s; desce depois de 2 janelas seguidas com p95 acima de 1,2 × o alvo (`autoTargetFps`, padrão 60) com efeitos na tela em pelo menos metade dos quadros; sobe depois de 4 janelas com p95 abaixo de 0,7 × o alvo enquanto o teto cortou algo em pelo menos um quarto dos quadros; 6 s sem avaliar depois de qualquer troca (e ao entrar no AUTO); voltar ao perfil de onde desceu fica bloqueado por 60 s, o dobro a cada nova descida do mesmo perfil (até 10 min); janela que viu um efeito HERO é descartada e zera as sequências. F8: AUTO → LOW → BALANCED → HIGH → ULTRA → AUTO. F7: "Qualidade: AUTO → perfil · desceu/subiu de X há N s (p95 … ms > … ms)".
- **Testes puros (`AutoQualityCheck`, no `checkBudget`):** desce em 2 janelas e respeita o intervalo, até LOW e nunca abaixo; quadros lentos sem efeitos não descem; sobe em 4 janelas com corte, até ULTRA; quadros rápidos sem corte não sobem; nada muda durante um HERO e as sequências recomeçam depois; um caso que oscilaria (HIGH lento, BALANCED com folga e cortes) troca no máximo 7 vezes em 10 minutos e no máximo mais uma nos 5 minutos seguintes; picos de 2% dos quadros não descem. `LimitsCheck` ganhou os perfis novos, os máximos de segurança e o teto de HERO configurável.
- **Em jogo (`testeMedicao`, llvmpipe): 30 de 30.** AUTO desceu de HIGH para BALANCED em 8 s sob 24 instâncias da mistura (p95 67,3 ms > 20,0 ms), o F7 mostrou o motivo ([captura](gameplay/auto-f7-0112.jpg)); sem efeitos na tela o perfil ficou parado 20 s; com a receita protagonista (HERO, 12 s) e carga pesada, nenhuma troca enquanto ela existia, e a descida veio depois. A subida precisa de folga de quadro que o llvmpipe não tem: fica para o TESTE-REAL na GPU.

#### Etapa 4 (engenharia): Atlas Estelar no mundo (22/11/2026)

O `StarAtlas` saiu; o Atlas agora é um conjunto de placas paradas no mundo (`client/holo`: `AtlasWorld`, `AtlasInput`, `Atlas`, `HoloPanel`, `HoloSurface`, `HoloZone`, `HoloGl`; puro em `api/holo`: `HoloGeometry`, `HoloPlacement`, `HoloInputArbiter`). A engenharia foi adaptada do menu holográfico da tecla K do RespectCraft (mesmo autor, que autorizou a cópia; handoffs 4.8.1, 4.8.4-A e 4.8.4-B, repositório `Juann027/MineModding_01`, commit `f63a448`), reescrita no namespace do Calamidade, sem importar nada do RespectCraft. O visual ainda é o esqueleto neutro, à espera da escolha entre as direções A, B e C ([prévias](atlas-previas/README.md); [esqueleto no jogo](atlas-previas/esqueleto-no-jogo.jpg)).

- **Conferido com javap (NeoForge 21.1.267):** `RenderLevelStageEvent.getModelViewMatrix/getProjectionMatrix`, `Stage.AFTER_LEVEL`, `Camera.getPartialTickTime`, `Entity.getViewVector(float)`, `InputEvent.MouseButton.Pre` (`getButton`, `getAction`), `MouseScrollingEvent.getScrollDeltaY`, `MouseHandler.xpos/ypos/isMouseGrabbed/grabMouse/releaseMouse` e `onPress(long, int, int, int)`/`onScroll(long, double, double)` (privados, usados pelo teste), `TextureTarget(int, int, boolean, boolean)`, `RenderTarget.resize/clear/bindWrite/getColorTextureId/setFilterMode/destroyBuffers`, `RenderSystem` (projeção, ordenação, pilha de model-view, névoa, recorte, `blendFuncSeparate`), `ClientHooks.getGuiFarPlane`, `GuiGraphics.blit(ResourceLocation, int ×4, float ×2, int ×4)`, `VertexConsumer.addVertex(Matrix4f, …)`, `DynamicTexture(NativeImage)` e `NativeImage.setPixelRGBA`. `ConfigSync.syncConfigs` manda as configs SERVER ao cliente: a aba Terreno lê a config do servidor sem pacote novo.
- **Testes puros (`HoloCheck`, no `checkBudget`):** o olho do Atlas cai na âncora e a frente segue o yaw (4 yaws); direita e baixo do layout; o mesmo ponto local pelo desenho e pelo raio da mira com a câmera em 3 lugares; placa atrás da câmera recusada; posição em campo aberto, com parede (aproxima), com pilar (gira 50°) e sem espaço (avisa); dono da entrada (placa ganha só no alcance e mais perto que o alvo do vanilla; dono decidido no aperto até soltar; fontes independentes; logout limpa).
- **Em jogo (`xvfb-run -a ./gradlew testeAtlas`, llvmpipe 1280 × 720, criativo): 25 de 25.** Entrada pelo caminho real (`MouseHandler.onPress/onScroll`). Placas paradas no mundo enquanto o jogador anda; as cinco abas; clique esquerdo numa aba com pedra atrás (pedra intacta, aba muda, slot igual); clique direito com tábuas na mão (nada colocado); roda sobre um cartão troca a página (2 páginas com o vfx-sample) sem mexer na barra, e fora das placas troca o slot; Recall; clique num cartão com uma vaca atrás (vida 10,0 → 10,0, habilidade conjurada pelo servidor, Atlas fecha); controle sem o Atlas (o mesmo clique quebra a pedra); fecha a mais de 24 blocos, na troca de dimensão e na morte; reabre depois do renascimento; N fecha com a animação.
- **Achados e corrigidos no teste:** (1) as superfícies saíam vazias: faltava a translação de profundidade da GUI (`10000 − guiFarPlane`) na model-view ao desenhar nelas; (2) os efeitos de addon têm id negativo e o filtro `id < 0` descartava todas as páginas de addons; (3) com uma página só, a roda sobre um cartão trocava de aba (agora: roda na fita troca a aba, nos painéis de Habilidades troca a página, nos outros não faz nada).

#### Pendente

- Rodada da RTX 4060 com VSync desligado (custo absoluto); placa integrada para conferir o LOW.
- AUTO subindo numa GPU física (TESTE-REAL).
- Capítulo do Atlas, docs e release (Etapa 5). Direção visual escolhida pelo autor: B (Astrolábio).

### Versão 0.11.1 — compatibilidade da Terrain API (estado atual)

**Compilada e coberta pelos testes de build; executada em jogo por dois roteiros automatizados que estão no repositório: `./gradlew testeJogo` (servidor dedicado sem tela, NeoForge 21.1.267: 51 de 51 verificações, em duas execuções para o reinício) e `xvfb-run -a ./gradlew testeCliente` (cliente, Mesa llvmpipe: 10 de 10). Também com ScalableLux, C2ME, Sodium, Embeddium e Distant Horizons instalados. Mods de proteção reais, jogadores de verdade e GPU física continuam pendentes (TESTE-REAL.md, parte 7).**

#### Build

Mesmo ambiente da 0.11.0 (OpenJDK 21.0.13, Gradle 9.2.1, glslangValidator 15.1.0, RimuLib 1.3.0 conferida por SHA-256).

- `./gradlew clean build dist`: passou em cada etapa, com `checkBudget`, `checkFrustum`, `checkShaders` (12 shaders compilados com o glslangValidator), `checkApiDocs`, `checkRecipes` e `checkModVersion`. O JAR não tem nenhuma classe de `src/testeJogo`.
- `./gradlew -p examples/vfx-sample build` (1.8.0, sem mudança de código, contra o JAR 0.11.1) e `./gradlew -p examples/consumidor build -Pcalamidade.url=file:///…/dist/calamidade_awakening-0.11.1.jar`: passaram.
- **Build reproduzível:** dois `clean build dist` seguidos deram o mesmo SHA-256.
- **API pública idêntica à da 0.11.0:** `javap -s` de todas as classes de `api.v1` no JAR do release v0.11.0 (baixado do GitHub, SHA-256 `db89b4b3…`, igual ao publicado) e no JAR 0.11.1: 2 586 linhas, nenhuma diferença. Só o Javadoc do `TerrainEditEvent` ganhou um parágrafo.
- Rede sem mudança (`terrain_v1`, `event_v2`, `end_effect`, `request_v2`, `release`).
- **Depois do release v0.11.1** (workflow Release, tag no commit `d4fcef3`): os anexos publicados têm os mesmos SHA-256 do build local (`a4dfa448…` e `10b54362…`), e `./gradlew -p examples/consumidor clean build`, sem endereço alternativo, baixou `calamidade_awakening-0.11.1.jar` do release no GitHub, conferiu o SHA-256 e compilou.

SHA-256 de `dist/calamidade_awakening-0.11.1.jar`: `a4dfa44853bee79344b84bddc32a443cc0c89321b4f68bca3a0db297f03e6c21`

SHA-256 de `examples/vfx-sample/build/libs/vfx-sample-1.8.0.jar` (compilado contra a 0.11.1): `10b5436279c98d34af5f73628696a3234c3900993be1df638a3a7392846ea0ac`

#### Conferido com `javap -c` (NeoForge 21.1.267)

- `LevelChunk.setBlockState`: `Heightmap.update` dos quatro mapas; `updateSectionStatus` quando a seção muda de vazia para não vazia (ou o contrário); `ChunkSkyLightSources.update` e `LevelLightEngine.checkBlock` **só** quando `LightEngine.hasDifferentLightProperties`. O escritor da 0.11.0 chamava `update` das fontes do céu sempre; a 0.11.1 segue o ramo do vanilla.
- `LevelChunkSection.setBlockState`: atualiza `nonEmptyBlockCount`, `tickingBlockCount` e `tickingFluidCount` a cada troca.
- `ServerLevel.onBlockStateChange`: tira e põe pontos de interesse (`PoiTypes.forState`) pela fila de tarefas do servidor.
- `ChunkMap.tick` chama `ThreadedLevelLightEngine.tryScheduleUpdate` a cada tick: os `checkBlock` enfileirados são processados no fim do tick.
- `ChunkHolder.broadcastChanges` manda a luz só aos jogadores na borda da distância de visão e `broadcastBlockEntityIfNeeded` manda `getUpdatePacket()` de cada block entity mudada; o escritor da 0.11.0 não mandava esse segundo.
- `ServerChunkCache.getChunkNow`: `null` fora da thread do servidor; só `LevelChunk` com status `FULL` (ou o `currentlyLoading` do NeoForge, durante o evento de carga). `LevelChunk.getFullStatus` vem do nível do ticket.
- `DedicatedServer.isUnderSpawnProtection`: só no overworld, só com operadores cadastrados, operador isento, `max(|dx|, |dz|) <= spawn-protection`. `MinecraftServer.isUnderSpawnProtection` (singleplayer) devolve sempre falso. `ServerLevel.mayInteract` = proteção de spawn + `WorldBorder.isWithinBounds`.
- `Explosion(Level, Entity, x, y, z, raio, fogo, BlockInteraction, List<BlockPos>)` põe a lista em `toBlow`; `ExplosionEvent.Detonate.getAffectedBlocks()` é esse `toBlow`; `EventHooks.onExplosionStart` posta `ExplosionEvent.Start` (cancelável). O motor posta os dois eventos direto no `NeoForge.EVENT_BUS` e nunca chama `explode` nem `finalizeExplosion`.
- Distant Horizons 3.3.3: o mixin do servidor injeta no `RETURN` de `ChunkMap.save(ChunkAccess)` (bytecode do JAR do DH).

#### Em jogo: servidor dedicado (`./gradlew testeJogo`)

Servidor dedicado do NeoForge 21.1.267 sem tela, mundo plano próprio (bedrock, 60 de pedra, 3 de terra e grama: superfície em y = 0), `spawn-protection=16`, um operador fictício em `ops.json`, mod de teste `calamidade_teste` (em `src/testeJogo`, fora do JAR) com crateras sem borda irregular (a forma não depende da seed). Cada cenário numa região própria, com os chunks forçados. A segunda execução reabre a mesma pasta.

| Caso | Resultado |
|---|---|
| Listener que só conhece `ExplosionEvent` protege `x ≥ cx` | `Start` e `Detonate` uma vez cada; explosão sintética com 417 posições, raio 11,7, fonte nula (script); o listener tirou 234; 0 posições mudaram do lado protegido e 183 do outro; `x = cx − 1` cavado e `x = cx` intacto; nenhuma entidade de item |
| `Start` cancelado | recusa `EXPLOSION`, nenhum bloco muda |
| `terrainExplosionEvent = false` | listener não chamado; cratera inteira (183 e 234 posições) |
| Borda do mundo no meio da cratera | 0 posições fora da borda; 183 dentro |
| Proteção de spawn 16, fonte script | 0 posições na área do spawn; 183 fora |
| Luz: cratera com casca e glowstone (417 blocos) pela Terrain API x a mesma troca por `setBlock` (`UPDATE_CLIENTS \| UPDATE_KNOWN_SHAPE`) 64 blocos ao sul | luz do céu e dos blocos igual em 37 × 31 × 37 posições; brilho igual ao meio-dia e à meia-noite (fundo 15 e 11); glowstone dá 15 |
| Mapas de altura (4 tipos) | iguais aos da cópia e a uma varredura das colunas |
| Contadores das seções | iguais aos de `recalcBlockCounts()` |
| Desfazer | blocos, luz, mapas de altura e contadores iguais aos de antes |
| Pontos de interesse | composteira, mesa de ferraria e magnetita saem com a cratera e voltam no desfazer; composteiras do preenchimento entram e saem |
| Casca externa (cerca na borda, água ao lado) | água que tocava a cratera vedada; tick de fluido na água vizinha da vedação e não nas seguintes; formas das cercas consistentes depois do commit e do desfazer (2 formas mudadas, 132 vizinhos); nenhuma água na cratera |
| Custo, esfera r24 com casca de 2 (36 754 escritos) | 9 ticks, 90,6 a 102,4 ms, 3 621 vizinhos na casca externa, pior tick 25,5 a 25,9 ms; verificações de proteção 19 a 22 ms num tick; desfazer em 7 ticks, pior tick 18,3 a 32,1 ms |
| Chunks não FULL | só o chunk FULL muda; 2 seções puladas; o chunk não FULL não é carregado e, carregado depois, está intacto |
| Reinício | depois de salvar tudo, o jogo salva de novo o chunk da cratera (`ChunkDataEvent.Save`); na segunda execução, as 224 posições e os 2 POI das composteiras estão lá |

**O que o teste achou:** (1) a casca externa não recebia atualização (cerca com a conexão velha, nenhum tick de fluido): corrigido com o `TerrainBorder`. (2) Com o ScalableLux, o commit quebrava com `NullPointerException` em `ChunkSkyLightSources.update` (o mod deixa as fontes nulas): corrigido. (3) No próprio roteiro: o servidor ocioso salva até 20 chunks modificados por tick (`ChunkMap.processUnloads`), então a marca de modificado tem de ser conferida pelo salvamento (`ChunkDataEvent.Save`), não lida depois; e o `Effects.start` recusa um centro em chunk não carregado (o cenário FULL põe o centro no chunk FULL).

#### Em jogo: cliente (`xvfb-run -a ./gradlew testeCliente`)

Cliente de desenvolvimento sob Xvfb 1280 × 720, Mesa llvmpipe (LLVM 20.1.2), no mundo deixado pelo `testeJogo` (`--quickPlaySingleplayer`), câmera em modo espectador.

| Caso | Resultado |
|---|---|
| Luz recalculada pelo cliente, cratera da Terrain API x a do `setBlock` (37 × 31 × 37 posições, céu e blocos) | 0 diferenças entre as duas; 0 diferenças em relação ao servidor |
| Capturas das duas crateras do mesmo ponto, comparadas em blocos de 40 px | dia: diferença média 0,23, máxima 2,2 de 255; noite: 0,15 e 3,3 (sem manchas) |
| Jogador em modo aventura dispara a cratera | o efeito toca, recusa `PERMISSION`, nada muda; em sobrevivência, a cratera é comitada |
| Placa com texto na cratera (`terrainBlockEntities` e `replacingBlockEntities()`), depois desfazer | a placa sai (também no cliente) e volta com o texto no servidor **e no cliente** |

**O que o teste achou:** a placa devolvida pelo desfazer aparecia vazia no cliente (o servidor tinha o texto): corrigido mandando o pacote de dados de cada block entity nova. No próprio roteiro: a textura da grama gira conforme a posição, então as crateras A e B nunca são iguais pixel a pixel; a comparação é feita por blocos de 40 × 40 px (média), que acusa manchas de luz.

#### Outros mods (baixados do Modrinth, SHA-512 conferido)

| Mod | Rodada | Resultado |
|---|---|---|
| ScalableLux 0.3.0-alpha.0.8+1.21.1 | `testeJogo` | antes da correção, o primeiro commit quebrava; depois, 27 de 27 na rodada da Etapa 2 (proteção e luz) |
| Moonrise 0.1.0-beta.15+2eae1b1 | `testeJogo` | **não abre:** `InjectionError` no mixin `rimulib.mc1211.world.mixins.json:ServerLevelMixin` (`rimulib$discard`), cuja chamada o Moonrise já redireciona (`redirectClose`). Conflito RimuLib x Moonrise |
| C2ME 0.4.0-alpha.0.124+1.21.1 | `testeJogo` | 51 de 51, inclusive o reinício |
| Sodium 0.8.13+mc1.21.1 | `testeCliente` | 10 de 10 (imagem de dia 0,23/2,1; de noite 0,14/3,5) |
| Embeddium 1.0.15+mc1.21.1 | `testeCliente` | 10 de 10 (dia 0,23/2,2; noite 0,12/3,2) |
| Distant Horizons 3.3.3 | `testeCliente` | 10 de 10; o LOD distante não foi conferido (veja TERRENO-0.11.md) |

Capturas: [luz de dia e de noite, Terrain API x setBlock](gameplay/luz-0111.jpg) · [Sodium de dia e Embeddium de noite](gameplay/sodium-embeddium-0111.jpg).

#### Pendente

- TESTE-REAL.md, parte 7 (casos 75 a 81): FTB Chunks, Open Parties and Claims e GriefDefender reais; proteção de spawn e modo aventura com jogadores de verdade; aldeões; LOD do Distant Horizons num servidor sem DH; GPU física com Sodium, Embeddium e shader packs.
- Os pendentes da 0.11.0 (parte 6) continuam.

---

### Versão 0.11.0 — Terrain API

**Compilada e coberta pelos testes de build; executada em jogo por um roteiro automatizado em renderização por software (Mesa llvmpipe), num cliente, no NeoForge 21.1.267: 27 de 27 verificações, com as medições da Etapa 7. Dois jogadores num servidor dedicado, GPU física e os casos manuais de TESTE-REAL.md (63 a 74) continuam pendentes.**

#### Build

Minecraft Java 1.21.1, NeoForge 21.1.267, RimuLib 1.3.0 (task `rimulib`, SHA-256 `15ccd4958a0412cbcf618a10962b0b6a7e1683fd66b94d07e10bc7cabeedb774`), OpenJDK 21.0.13, Gradle 9.2.1, glslangValidator 15.1.0.

- `./gradlew build`: passou em cada etapa, com `checkBudget` (`FrameBudgetCheck PASS`, com o novo `TerrainCheck`), `checkFrustum`, `checkShaders` (12 shaders: entra `terrain.fsh`, que inclui `calamidade_fx.glsl` e `calamidade_terrain.glsl`), `checkApiDocs`, `checkRecipes` e `checkModVersion`.
- `./gradlew dist` e `./gradlew -p examples/vfx-sample build`: passaram, sem avisos.
- **NeoForge 21.1.265:** `./gradlew clean compileJava checkBudget checkFrustum jar -Pneoforge.version=21.1.265` e o exemplo com a mesma opção passaram; o JAR compilado contra a 21.1.265 é byte a byte igual ao da 21.1.267. O roteiro em jogo desta versão rodou só na 21.1.267.
- `node scripts/testar_glsl.cjs`: 139 de 139 casos em WebGL2 (33 novos: hash, ruído, fbm, as quatro primitivas e a borda irregular, contra valores calculados pelo Java; hash exato, ruído em 2 × 10⁻⁶, distâncias em 2 × 10⁻⁵).

SHA-256 de `dist/calamidade_awakening-0.11.0.jar`: `db89b4b34461a71cc022232814a8faa390d3c8902af1c4966b5183ff1c4d0d1d`

SHA-256 de `examples/vfx-sample/build/libs/vfx-sample-1.8.0.jar`: `10b5436279c98d34af5f73628696a3234c3900993be1df638a3a7392846ea0ac`

**Depois do release v0.11.0:** os anexos publicados pelo workflow têm os mesmos SHA-256 do build local (`db89b4b3…` e `10b54362…`), e `./gradlew -p examples/consumidor clean build`, sem endereço alternativo, baixou `calamidade_awakening-0.11.0.jar` do release no GitHub, conferiu o SHA-256 e compilou.

#### Passo 0: CarveApi

Conferida com `javap -p` e `javap -c` (`CarveApi`, `CarveApi$Cut`, `terrain.Carving`, `SectionCopy`, `SectionSink`): cortes só de coluna (um `Floor.at(x, z)` por coluna, tudo acima sai), `prepare()` só põe o corte numa fila e o preparo roda na thread do servidor copiando seções (`SectionCopy.states`) e cortando as cópias num pool de 2 a 8 threads, `ready()` = todos os chunks montados, aplicação por troca do vetor de seções do chunk, luz por `propagateLightSources` + `lightChunk(chunk, true)` e reenvio do chunk inteiro, orçamento estático de 30 ms por tick compartilhado por todos os cortes e 12 chunks por tick, block entities removidas, predicado de blocos mantidos global. **Decisão:** escrita direta nas `LevelChunkSection` com planejador próprio, sem a `CarveApi` (formas e casca 3D, orçamento em blocos, regras por bloco e desfazer); a justificativa completa está em TERRENO-0.11.md.

#### Integração conferida no JAR (javap)

Minecraft 1.21.1: `LevelChunkSection.setBlockState(int, int, int, BlockState, boolean)`, `hasOnlyAir`; `LevelChunk.setBlockState` (bytecode: heightmaps `MOTION_BLOCKING`, `MOTION_BLOCKING_NO_LEAVES`, `OCEAN_FLOOR`, `WORLD_SURFACE`, `ChunkSkyLightSources.update`, `updateSectionStatus`, `LightEngine.hasDifferentLightProperties` + `checkBlock`, `onRemove`/`onPlace`, block entities), `getBlockEntity(pos, EntityCreationType)`, `removeBlockEntity`, `setUnsaved`, `getSkyLightSources`; `Heightmap.update`; `ThreadedLevelLightEngine.checkBlock`, `updateSectionStatus`; `ServerLevel.onBlockStateChange`; `ServerChunkCache.getChunkNow`, `chunkMap`; `ChunkMap.getPlayers(ChunkPos, boolean)`; `ChunkHolder.broadcastChanges` (bytecode: a luz vai aos jogadores na borda da distância de visão, os outros relightam no cliente); `ClientboundSectionBlocksUpdatePacket(SectionPos, ShortSet, LevelChunkSection)` e `SectionPos.sectionRelativePos` (bytecode: `x << 8 | z << 4 | y`); `SectionPos.asLong`, `of`; `StructureTemplateManager.get`, `StructureTemplate.save`; `NbtUtils.readBlockState`; `BlockEntity.loadWithComponents`, `saveWithFullMetadata`; `BlockState.rotate(Rotation)`, `getDestroySpeed`, `isSolid`, `hasBlockEntity`, `getFluidState`; `Block.getId`/`stateById`; `FallingBlock.isFree`; `BlockTags.LOGS`, `LEAVES`, `WITHER_IMMUNE`; `GameRules.RULE_MOBGRIEFING`; `BoundingBox`; cliente: `VertexBuffer` (`upload`, `drawWithShader`), `ByteBufferBuilder`, `BufferBuilder`, `VertexConsumer.putBulkData`, `BlockRenderDispatcher.getBlockModel`, `BakedModel.getQuads`, `BakedQuad.isTinted`/`isShade`/`getDirection`, `RenderType.translucent`, `GameRenderer.getRendertypeTranslucentShader`, `ShaderInstance.CHUNK_OFFSET`, `RenderSystem.polygonOffset`, `LightTexture.FULL_BRIGHT`, `ParticleTypes.CAMPFIRE_COSY_SMOKE`, `POOF`, `BLOCK`, `BlockParticleOption`.

NeoForge 21.1.267: `ModConfigSpec.Builder.defineListAllowEmpty`, `ICancellableEvent` e `Event` (bus 8.0.5), `NeoForge.EVENT_BUS`, `RenderLevelStageEvent` (`getModelViewMatrix`, `getProjectionMatrix`, `Stage.AFTER_TRANSLUCENT_BLOCKS`).

#### Testes novos

- **`TerrainCheck`** (Java puro, no `checkBudget`): hash com dois valores fixos (conferidos por uma implementação independente em Python), faixa, continuidade, determinismo e espalhamento do ruído; distâncias das quatro primitivas, união, subtração, deslocamento e borda irregular (sempre dentro da amplitude); volumes contra a fórmula (esfera r12 e r24 em 1,5%, cilindro em 2%, trincheira em 2,5%, cratera parabólica e cone, clearance); determinismo do plano pela seed e independência da seed sem borda irregular; vedação (todo vizinho de face de um bloco cavado está no plano) e faixas da casca para espessuras 1, 2 e 3; trincheira ao longo de z (yaw 0), de x (yaw 90), da diagonal (yaw −45) e enterrada com pitch 30; lotes em ordem de distância, entradas crescentes, soma igual ao total, ordem estável, primeiro lote na seção da origem; pesos da paleta (100 000 sorteios em 2% e 5%), faixa vazia, determinismo; preenchimento sólido e oco; rotação de estrutura (bijeção nas 4 rotações, sentido horário igual ao `Rotation.CLOCKWISE_90`, canto e paleta por posição); calor, queda e revelação do dublê; validação e registro (ordem, duplicados, 5 edições).
- **GLSL:** os 33 casos novos acima.

#### Compatibilidade

- O código do exemplo 1.7.0 (da 0.10.0) compila sem mudança contra o JAR 0.11.0.
- O JAR do vfx-sample 1.7.0 baixado do release v0.10.0 (SHA-256 `93741188…`, igual ao publicado): as 197 referências ao motor, em 30 classes, existem no JAR 0.11.0 com a mesma assinatura (`javap -v` contra `javap -p -s`).
- A API da 0.10 continua inteira; `Effects.terrain`, `TerrainShape`, `TerrainPalette`, `TerrainEdit`, `TerrainEditEvent` são adições.
- Rede: canal novo `terrain_v1`; `event_v2`, `end_effect`, `request_v2` e `release` iguais. Servidor e clientes na mesma versão.

#### Em jogo (roteiro automatizado, Mesa llvmpipe)

Cliente de desenvolvimento do NeoForge 21.1.267 sob Xvfb 1280 × 720, Mesa llvmpipe (LLVM 20.1.2, 256 bits), 8 a 40 FPS, BALANCED, distância 8, com os JARs acima, a RimuLib e um mod temporário de teste (fora do repositório) que cria um mundo plano próprio (bedrock, 60 de pedra, 3 de terra e grama: superfície em y = 0), roda os comandos como jogador em modo espectador, chama a API e consulta o mundo pela thread do servidor, lê o F7 por reflexão e tira capturas. Quatro rodadas; as duas primeiras acharam os defeitos abaixo, a terceira e a quarta (JARs finais) passaram inteiras.

| Passo | Resultado |
|---|---|
| `cratera_simples` | Commit no tick do marcador: 2 447 planejados, 888 escritos, 1 tick, 8 pacotes de seção; centro cavado; 590 blocos da paleta na borda; F7: 0 zonas antes e 1 zona e 1 luz depois; calor some até o tick 215. |
| `/calamidade terrain undo` | 888 restaurados em 1 tick (3,3 ms); a caixa 25 × 21 × 26 em volta ficou **idêntica** à de antes (0 posições diferentes). |
| `meteoro` | Na queda, F7 "1 dublês · 0 zonas"; depois, 1 zona; 81 blocos de ouro bruto no centro (3 597 planejados, 1 393 escritos, 2,8 ms). |
| `raio_trincheira` olhando para o oeste | Rasgo de 33 blocos ao longo de x e 4 em z: segue o yaw. |
| `torre_caindo` (yaw 0 e 90) | Malha do dublê com 1 672 vértices (montada em 2,4 ms); torre colocada; barril com os 3 pães do template; barril − lanterna = (−1, −8, +1) em yaw 0 e (−1, ·, −1) em yaw 90 (rotação de 90°). |
| Proteção | Baú (block entity), bedrock e `reinforced_deepslate` dentro da cratera intactos; água posta ao lado da borda: 0 blocos de água dentro da cratera. |
| `TerrainEditEvent` cancelado | 1 evento, 1 recusa por evento, nenhum bloco mudou. |
| `mobGriefing` (fonte: um porco, mundo pacífico) | Desligado: recusa por mobGriefing, nada muda; ligado: commit. |
| Config | `terrainEnabled = false`, `terrainDimensions = [the_end]`, `terrainMaxVolume = 100`: uma recusa de cada, nenhum commit. |
| Chegada tardia | Com os chunks presos por `/forceload`, o jogador sai a 3 000 blocos (o chunk descarrega no cliente) antes do impacto e volta 2 s depois: cratera com a esfera de ouro no cliente e 1 zona quente (o calor ainda esfriando). |
| Regressão 0.10 | `leque`: 5 feixes. |

Nenhum erro de shader e nenhuma exceção do motor ou do exemplo no log; as exceções são do áudio (sem OpenAL) e da rede da Mojang, esperadas neste ambiente.

**O que o teste em jogo achou e foi corrigido:** (1) **o cliente não via a cratera** (a do servidor estava certa): o pacote de seção usa o empacotamento do jogo, `x << 8 | z << 4 | y` (conferido com `javap -c` em `SectionPos.sectionRelativePos`), e o escritor passava o do plano, `y << 8 | z << 4 | x`; o cliente aplicava os blocos transpostos. (2) Logo depois do commit, o buraco mostrava o céu por 1 a 3 quadros (seções ainda sendo remontadas): o passe `terrain` passou a pintar o fundo quente nesses pixels nos primeiros 1,5 s. (3) Brilho forte e largo demais (um disco amarelo saturado): brasa, fissuras, aura e a luz do motor mais baixas e a borda do calor mais estreita. (4) O relatório do commit lia o tempo da thread antes de somar o último lote. (5) No próprio roteiro: o zumbi do teste de `mobGriefing` sumia no modo pacífico (trocado por um porco) e o `/fill` vindo do cliente rodava fora do tick medido (veja abaixo).

Capturas: [cratera: antes, impacto, quente, esfriando, fria, desfeita](gameplay/cratera-0110.jpg) · [meteoro: queda, impacto, revelação, depois](gameplay/meteoro-0110.jpg) · [raio e trincheira](gameplay/raio-trincheira-0110.jpg) · [torre: queda, pouso, depois, girada](gameplay/torre-0110.jpg) · [proteção e água; chegada tardia](gameplay/protecao-tardia-0110.jpg).

#### Medição (Etapa 7)

Mesmo mundo plano, regiões novas para cada caso, jogador parado a ~35 blocos olhando para a área. MSPT: duração de cada tick do servidor entre `ServerTickEvent.Pre` (prioridade mais alta) e `Post` (mais baixa). **No singleplayer, um comando vindo do cliente roda na fila de tarefas do servidor, fora desse intervalo**: na terceira rodada o `/fill` parecia de graça por isso. Na quarta, o `/fill` e a ignição da TNT são executados **dentro** do tick (no `Pre`, pelo mod de teste), com a duração do próprio comando medida. Tempo de quadro: intervalo entre `RenderFrameEvent.Pre` seguidos, em llvmpipe (CPU dividida entre o servidor integrado, a remontagem das seções e a rasterização): serve para comparar os casos entre si, não como número de GPU. Repouso: mediana 22,3 ms, p95 28,4 ms.

| Caso (mesmo volume: esfera de raio 12 ≈ 7 238 blocos) | Thread do servidor | Pior tick | Ticks acima de 50 ms | Quadros nos 3 s seguintes (mediana / p95 / máx.) |
|---|---|---|---|---|
| **(a) Terrain API**, esfera r12 sem casca e sem calor, 1ª | commit 13,6 ms, 1 tick (7 224 escritos, 14 pacotes de seção) | 15,2 ms | 0 | 24,5 / 41,3 / 45,9 ms |
| (a) 2ª | commit 10,7 ms, 1 tick | 12,1 ms | 0 | 24,7 / 45,6 / 48,5 ms |
| **(b) `/fill`** de ar num cubo 19 × 20 × 19 (7 220 blocos), dentro de um tick, 1ª | comando 44,7 ms | 51,6 ms | 1 | 20,7 / 25,3 / 35,9 ms |
| (b) 2ª | comando 16,0 ms | 21,1 ms | 0 | 40,8 / 61,1 / 65,7 ms |
| **(c) TNT empilhada**: 5 × 5 × 5 = 125 TNT na pedra, acesa por redstone | 1 077 ms somados em 140 ticks (explosões, entidades, drops, luz) | 107,8 ms | 3 | 28,8 / 58,7 / 66,2 ms (7 s) |
| **Cratera grande**: esfera r24 com casca de 2, em lotes de 16 384 | 63,5 ms em 5 ticks (73 379 planejados, 71 494 escritos, 56 pacotes) | 24,6 ms | 0 | 58,9 / 92,0 / 176,6 ms (4 s) |

Leitura:

- **Servidor:** para o mesmo volume, o commit da Terrain API custou 10,7 a 13,6 ms, contra 16,0 a 44,7 ms do `/fill` (que, conferido com `javap -c` em `FillCommand.fillBlocks` e `BlockInput.place`, faz `updateFromNeighbourShapes` e `setBlock(pos, estado, 2)` em cada posição e depois `blockUpdated` em todas) e cerca de 1,1 s espalhado por 7 s de explosões da TNT, com picos de 108 ms. A TNT destruiu 5 701 blocos (menos que os outros) e deixou 53 entidades de item. A cratera de raio 24 (10 vezes o volume) ficou abaixo de 25 ms por tick porque o commit é dividido em lotes: nenhum tick passou de 50 ms.
- **Cliente:** a Terrain API e o `/fill` mudam o mesmo número de seções e custam parecido para remontar; em llvmpipe o ruído entre rodadas é do tamanho da diferença (veja a 2ª do `/fill`). A TNT custa mais por mais tempo (partículas, entidades, sete segundos de mudanças). A cratera r24 remonta 56 seções em poucos ticks: a mediana dos quadros subiu para 59 ms por 4 s em renderização por software; numa GPU física esse custo é da CPU (compilação das seções) e precisa ser medido (TESTE-REAL.md, caso 72).
- **Sob o impact frame:** o commit cabe num tick até ~16 000 blocos com o orçamento padrão; acima disso o resto entra nos ticks seguintes, ainda dentro de um clarão de 4 a 8 ticks.

#### Pendente

- TESTE-REAL.md, parte 6 (casos 63 a 74), com dois jogadores num servidor dedicado e numa GPU física, incluindo o custo de quadro da cratera grande e o comportamento com Sodium/Embeddium.
- Os pendentes da 0.10.0 continuam (abaixo).

---

### Versão 0.10.0 — integração com outros mods

**Compilada e coberta pelos testes de build; executada em jogo por um roteiro automatizado em renderização por software (Mesa llvmpipe), num cliente, no NeoForge 21.1.267 e no 21.1.265, com o mesmo roteiro e o mesmo resultado (53 de 53 verificações). Dois jogadores num servidor dedicado, GPU física e os casos manuais de TESTE-REAL.md (52 a 62) continuam pendentes.**

#### Build

Minecraft Java 1.21.1, NeoForge 21.1.267 (e 21.1.265 com `-Pneoforge.version=21.1.265`), RimuLib 1.3.0 (baixada pela task `rimulib`, SHA-256 `15ccd4958a0412cbcf618a10962b0b6a7e1683fd66b94d07e10bc7cabeedb774`), OpenJDK 21.0.13, Gradle 9.2.1, glslangValidator 15.1.0.

- `./gradlew clean build`: passou, com `checkBudget` (`FrameBudgetCheck PASS`, com os novos `OrientationCheck`, `StageEventCheck`, `SourceCheck` e `TriggerCheck`), `checkFrustum`, `checkShaders` (11 shaders compilados), `checkApiDocs`, `checkRecipes` (agora também o modelo de dependência contra `examples/consumidor`) e `checkModVersion`. Cada etapa foi compilada e testada antes do seu commit.
- `./gradlew dist` e `./gradlew -p examples/vfx-sample build`: passaram, sem avisos.
- **NeoForge 21.1.265:** `./gradlew clean compileJava checkBudget checkFrustum -Pneoforge.version=21.1.265` e o exemplo com a mesma opção passaram; o `jar` compilado contra a 21.1.265 é byte a byte igual ao da 21.1.267.
- **Build reproduzível:** o `dist/calamidade_awakening-0.9.0.jar` refeito aqui a partir da tag tem o mesmo SHA-256 do anexo do release v0.9.0 (`4813b906…`), então o SHA-256 abaixo é o que o workflow de release vai publicar.

SHA-256 de `dist/calamidade_awakening-0.10.0.jar`: `c6229eb58a486c976429fc661b5228521ff87c96f69aaad10e0281170529bcde`

SHA-256 de `examples/vfx-sample/build/libs/vfx-sample-1.7.0.jar`: `937411881042d7cadcd5fed4a75242449b2948e1bc2ea584f7903331db1ec911`

#### Consumo como dependência

- `examples/consumidor` (o modelo de `docs/ai/usar-como-dependencia.md`): com `-Pcalamidade.url=file:///…/dist/calamidade_awakening-0.10.0.jar`, a task `baixarDependencias` baixou o Calamidade e a RimuLib (do CurseForge), conferiu os dois SHA-256 e o projeto compilou; o JAR do consumidor tem só as próprias classes. Com um arquivo errado no lugar do Calamidade, a task falhou com "SHA-256 … não confere" e não deixou nada em `libs/`.
- O download do anexo do release v0.9.0 pelo endereço do GitHub (`…/releases/download/v0.9.0/calamidade_awakening-0.9.0.jar`) funcionou daqui e conferiu com o SHA-256 publicado.
- **Depois do release v0.10.0:** os anexos publicados pelo workflow têm os mesmos SHA-256 do build local (`c6229eb5…` e `93741188…`), e `./gradlew -p examples/consumidor clean build`, sem endereço alternativo, baixou `calamidade_awakening-0.10.0.jar` do release no GitHub, conferiu o SHA-256 e compilou.
- O mod de teste em jogo (abaixo) usa o mesmo esquema (`compileOnly` + `runtimeOnly` com os JARs do motor, da RimuLib e do exemplo): no `runClient` do NeoForge 21.1.267 e do 21.1.265, os três foram carregados como mods a partir do classpath.

#### Escolhas desta versão

- **Referencial.** Os eixos locais do Minecraft (`^x ^y ^z`: x à esquerda, y para cima, z para a frente), com yaw e pitch na convenção do jogo. Yaw 0 e pitch 0 dão exatamente os eixos do mundo, então efeitos da 0.9 não mudam. A frente do `Basis` é igual a `Vec3.directionFromRotation(pitch, yaw)` em 13 × 24 combinações (teste).
- **Seguir o corpo.** No servidor, `LivingEntity.yBodyRot`; no cliente, `Mth.rotLerp(parcial, yBodyRotO, yBodyRot)`, como o renderizador de entidades. O `getPreciseBodyRotation` do jogo usa `Mth.lerp` simples (conferido com `javap -c`), que salta na volta de 180 para -180; por isso não foi usado.
- **Canal novo em vez de mudar o antigo.** O pacote de início passou a ser `event_v2`; um motor 0.9 não registra o canal, então versões misturadas não trocam efeitos em vez de ler bytes errados.
- **Reserva de jogadores vale para SCRIPT também.** O `/calamidade bench` (SCRIPT) chega a 48 com a reserva padrão; jogadores continuam podendo usar as 64.
- **Fim junto com o bloco.** `BlockEntity.isRemoved()` cobre quebra, troca e descarregamento: `LevelChunk.clearAllBlockEntities` chama `onChunkUnloaded` e `setRemoved` em cada block entity (conferido com `javap -c`).
- **Mob morto.** Uma instância presa a um mob dura até o mob ser removido, cerca de 20 ticks depois da morte (a animação de morte); o teste em jogo espera esse tempo.
- **Gatilhos em campos estáticos.** O efeito de um gatilho é procurado quando ele dispara, não quando é criado: os campos `static final` são inicializados quando a classe carrega, muitas vezes antes do `Effects.register` no construtor do mod.

#### Testes novos

- **`OrientationCheck`**: identidade, direções conhecidas (yaw 90 é oeste; à esquerda de quem olha para o sul fica o leste; pitch 90 olha para baixo), frente igual a `Vec3.directionFromRotation`, 2000 bases aleatórias ortonormais e com a mesma orientação do mundo, ida e volta local → mundo → local, normalização do yaw, `yawTowards`/`pitchTowards`, `Point.facing`, `Placement` (cópias, `shifted`, `facing`, `arrivingFrom`, recusas) e `Effects.Context` (forma nova e formas da 0.6 e da 0.9).
- **`StageEventCheck`**: o pacote `event_v2` leva e devolve orientação, opção de seguir o corpo e tipo da fonte; leitura de valores inválidos (yaw não finito, pitch fora da faixa, seguir o corpo sem âncora, tipo de fonte desconhecido) cai em valores seguros.
- **`SourceCheck`**: igualdade das fontes (jogador e entidade com o mesmo UUID são fontes diferentes; posição de bloco copiada), regras e admissão (total, reserva, por fonte, sem reserva, reserva 64), uma simulação de 20000 inícios e fins aleatórios que nunca passa dos limites, recarga por mob e por bloco.
- **`TriggerCheck`**: modos PERIODIC, REDSTONE e PROXIMITY (bordas, repetição, release só uma vez, novas tentativas espaçadas quando o servidor recusa, recarga depois de recarregar o chunk) e validação das configurações dos três gatilhos.

#### Compatibilidade

- O código do exemplo 1.6.0 compila sem mudança contra a 0.10.0 (Etapa 1).
- O JAR do vfx-sample 1.6.0 anexado ao release v0.9.0 (compilado contra a 0.9.0, SHA-256 `3ab2c335…`): as 172 referências ao motor, em 38 classes, existem no JAR 0.10.0 com a mesma assinatura (`javap -v` e `javap -p -s`). Contraprova: contra o JAR 0.8.0 o mesmo verificador acusa 44 referências que faltam (Beam, Light, prioridade).
- `Effects.Context` manteve os construtores da 0.6 e da 0.9; `AddonLayers.Post` e `World` mantiveram os seus; `Handle` ganhou só um método `default`.
- O protocolo de rede mudou (`event_v2`): servidor e clientes na mesma versão.

#### Integração conferida no JAR (javap)

Minecraft 1.21.1: `LivingEntity.yBodyRot`, `yBodyRotO`, `getPreciseBodyRotation` (bytecode), `getSlotForHand`; `Mth.rotLerp`, `Mth.wrapDegrees`; `Vec3.directionFromRotation`, `atBottomCenterOf`; `Entity.getYRot`, `getXRot`, `getViewYRot`; `Item.use`, `Item.hurtEnemy`; `ItemStack.hurtAndBreak(int, LivingEntity, EquipmentSlot)` (que pula jogadores com `hasInfiniteMaterials`, conferido com `javap -c`); `ItemCooldowns.addCooldown`; `InteractionResultHolder.sidedSuccess`, `consume`, `fail`; `BlockEntity.isRemoved`, `setRemoved`; `LevelChunk.clearAllBlockEntities` (bytecode); `SignalGetter.hasNeighborSignal`; `EntityGetter.hasNearbyAlivePlayer` (filtra espectadores e mortos, conferido com `javap -c`); `BlockStateProperties.FACING` e `HORIZONTAL_FACING`; `Direction.toYRot`; `BaseEntityBlock.getRenderShape` (devolve `INVISIBLE`; o exemplo devolve `MODEL`); `BlockBehaviour.simpleCodec`; `BlockEntityType.Builder.of(...).build`; `SoundEvents.NOTE_BLOCK_CHIME` (um `Holder`).

NeoForge 21.1.267 e 21.1.265: `LivingDamageEvent.Post`, `BuildCreativeModeTabContentsEvent`, `DeferredRegister.Items`/`Blocks`, `ModConfigSpec` (`push`, `pop`, `defineInRange`), `ModConfig.Type.SERVER`, `IBlockEntityExtension.onChunkUnloaded`.

#### Em jogo (roteiro automatizado, Mesa llvmpipe)

Cliente de desenvolvimento do NeoForge sob Xvfb, janela 1280 × 720, Mesa llvmpipe (LLVM 20.1.2, 256 bits), 10 a 39 FPS, qualidade BALANCED, distância 8, com os JARs desta versão (hashes acima), a RimuLib e um mod temporário de teste (fora do repositório) que cria um mundo plano (dificuldade fácil, `spawnChunkRadius 0`), roda os comandos como jogador, usa o item e ataca pelo `MultiPlayerGameMode` (o caminho real do clique), chama a API no servidor para os limites, lê o F7 e as instâncias do servidor por reflexão, mede as direções dos feixes resolvidos no cliente e tira capturas. Sem som e sem rede da Mojang. A RimuLib mostra a tela "Your graphics card can't run…" em renderizador por software; o mod de teste aperta "Ignore". O mesmo roteiro rodou no 21.1.267 e no 21.1.265: **53 de 53 verificações nas duas versões**.

| Passo | Resultado (igual nas duas versões) |
|---|---|
| `/vfxsample receita leque` com o jogador virado para o sul, o oeste e o noroeste (yaw 0, 90, -135) | O feixe central aponta para a frente do jogador com erro de 0,00°; os feixes de fora a 41,35° (40° a partir de um ponto 0,5 bloco à frente). F7: 5 feixes, 1 luz, "Fontes: 1 jogadores". |
| Seta (efeito do mod de teste: 3 feixes escritos com `Point.facing`) presa a um zumbi parado com `followingBody()`; o zumbi é virado de 180 para 90 graus | O yaw da instância no cliente é igual ao do corpo do zumbi (diferença < 1,5°) antes e depois; a seta vira 90 graus junto. Ao matar o zumbi, a instância acaba quando ele é removido. |
| Cajado em sobrevivência, olhando reto | O raio sai da mão direita (ponto a (-0,3; -0,25; 0,4) da câmera, como o offset pede) e vai reto para a frente (0,00°); durabilidade 1; a recarga aparece no item; o zumbi 8 blocos à frente perde 3 de vida pelo cue (`ctx.forward()`). |
| Segundo clique durante a recarga; terceiro depois dela, olhando para o oeste e 20° para cima | O segundo não dispara; o terceiro segue yaw e pitch do olhar (0,00°), durabilidade 2. |
| Golpe corpo a corpo num zumbi | O risco atravessa o alvo na direção do golpe (0,00°); anel de luz no chão. |
| Pilar periódico e pilar de redstone virado para o norte | O periódico pulsa sozinho; o de redstone fica quieto sem sinal, pulsa na borda de subida (1 instância), de novo 20 ticks depois (2 vivas, o limite por bloco) e para quando o sinal some. O feixe inclinado vai para o norte (0,00°). F7: "Fontes: 2 blocos". |
| Quebrar o pilar de redstone no meio de um pulso | A instância acaba no tick seguinte (o pulso duraria 30 ticks). |
| Ir a 4000 blocos e voltar | Longe: nenhuma instância de bloco no servidor. De volta: o periódico volta a pulsar. |
| Zumbi vanilla (com IA) atacando um aldeão parado | Feixe do peito do zumbi na direção da vítima (0,0° nas rodadas finais; até 3,2° numa anterior, com o zumbi se mexendo); F7: "Fontes: 1 mobs". |
| `/calamidade bench 64` | Para em 48 (SCRIPT); `/calamidade status`: "48 scripts", "recusadas 1 (reserva 1)". |
| Com o bench ativo, `/vfxsample receita leque` | O jogador começa o efeito na reserva (49 ativas); F7: "Fontes: 1 jogadores · 48 scripts". Depois que o leque aparece, ele tem 5 feixes e 1 luz em todos os quadros seguintes (12 e 11 quadros seguidos, a 8–13 FPS sob carga): não pisca. Um mob tentando o mesmo recebe `Optional.empty()`, sem erro. |
| 6 inícios no mesmo zumbi, 3 no mesmo bloco, 2 com recarga de 100 ticks no mesmo mob | 4 aceitos, 2 aceitos, 1 aceito (recarga restante: 100). `/calamidade status`: "5 mobs · 2 blocos", recusadas por reserva 2 e por fonte 3. |
| Regressão da 0.9: receita `pilar`, `protagonista` com `bench 40`, Sinal de Maré | Pilar: 1 feixe, 2 luzes. Protagonista: 1 HERO desenhado, 2/2 passes, feixes e luzes pagos pelo HERO. Sinal de Maré desenhado. |

Nenhum erro de shader, nenhuma camada desativada por falha e nenhuma exceção do motor ou do exemplo no log; as únicas exceções são do áudio (sem dispositivo OpenAL) e da rede da Mojang (`sessionserver.mojang.com`, `api.minecraftservices.com`), esperadas neste ambiente.

**O que o teste em jogo achou:** nada no motor. Na primeira rodada, 6 verificações falharam por erros do próprio roteiro: uma chamada ao servidor aninhada em outra (esperou até o tempo limite) e um bench iniciado 2 ticks depois de matar um zumbi, cujo efeito ainda vivia na animação de morte; o motor parou o bench corretamente em 47 (47 scripts + 1 mob = 48 vagas comuns), e as expectativas seguintes ficaram deslocadas. Numa rodada posterior, o zumbi-alvo do cajado perdeu 4 de vida em vez de 3: os zumbis do roteiro queimavam ao sol e um tique de fogo caiu dentro da medição. Numa terceira, o F7 lido no passo dos limites mostrava 0 feixes enquanto a captura do quadro seguinte mostrava o leque: o F7 mostra o quadro anterior e, com quadros lentos sob 48 Núcleos, o cliente roda vários ticks por quadro, então o quadro lido era de antes de o leque crescer. Para descartar um efeito piscando, o roteiro ganhou uma verificação quadro a quadro (acima), que passou. O roteiro passou a esperar a animação de morte, a não aninhar chamadas, a pôr capacete nos zumbis e a esperar o leque aparecer; as duas rodadas finais, com os JARs acima, passaram inteiras.

Capturas (21.1.267): [orientação](gameplay/orientacao-0100.jpg) · [gatilhos: cajado, pilares e zumbi](gameplay/gatilhos-0100.jpg) · [pilar de noite, limites e regressão](gameplay/limites-noite-0100.jpg).

#### Pendente

- TESTE-REAL.md, parte 5 (casos 52 a 62), com dois jogadores num servidor dedicado e numa GPU física.
- O RespectCraft com o Finisher Engine usando efeitos do Calamidade (o modelo de dependência foi testado com `examples/consumidor`).
- Os pendentes da 0.9.0 continuam (abaixo).

---

### Versão 0.9.0 — Beam API, Light API e prioridade protagonista

**Compilada e coberta pelos testes de build; executada em jogo por um roteiro automatizado em renderização por software (Mesa llvmpipe), num cliente. GPU física, multiplayer e os casos manuais de TESTE-REAL.md (37 a 51) continuam pendentes.**

#### Build

Minecraft Java 1.21.1, NeoForge 21.1.267, RimuLib 1.3.0 (`rimulib-1.3.0-neoforge.jar`, baixada do CurseForge pela task `rimulib`, SHA-256 `15ccd4958a0412cbcf618a10962b0b6a7e1683fd66b94d07e10bc7cabeedb774`), OpenJDK 21.0.13, Gradle 9.2.1, glslangValidator 15.1.0.

- `./gradlew clean build`: passou, com `checkBudget` (`FrameBudgetCheck PASS`, incluindo `TimelineCheck`, `AtmosphereCheck` e os novos `PriorityCheck`, `BeamCheck` e `LightCheck`), `checkFrustum`, `checkShaders` (11 shaders compilados), `checkApiDocs`, `checkRecipes` e `checkModVersion`. Cada etapa da 0.9.0 foi compilada e testada antes do seu commit.
- `./gradlew dist`: passou e gerou `dist/calamidade_awakening-0.9.0.jar`.
- `./gradlew -p examples/vfx-sample build`: passou, sem avisos, e gerou `vfx-sample-1.6.0.jar`.

SHA-256 de `dist/calamidade_awakening-0.9.0.jar`: `4813b906fd74e32b25af2168aa7446dc24252ac928bd140196c0ea801e61e256`

SHA-256 de `examples/vfx-sample/build/libs/vfx-sample-1.6.0.jar`: `3ab2c335d5c9158cfd854ad923a1732af188836bb119dd59bd3fa3fece02aa61`

Um `clean build` repetido depois do teste em jogo gerou os dois JARs byte a byte iguais aos testados.

#### Escolhas desta versão

- **Dados dos passes por textura, não por uniforms.** 128 feixes × 7 vec4 passariam do mínimo de uniforms de fragmento que o OpenGL 3.2 garante (1024 componentes). Os feixes (7 texels cada) e as luzes (4 texels) vão numa textura RGBA32F por passe, lida com `texelFetch`. `Uniforms.glTexture(nome, id)` (conferido com `javap -c` em `PostFxRenderer$Binder`) liga a textura numa unidade própria, com `glBindSampler(unidade, 0)`, até 16 unidades; o upload (`DataTexture`) restaura a textura ligada, o buffer de pixel-unpack e os parâmetros de unpack que mexe, para o cache de estado do Minecraft continuar válido.
- **Ordem dos passes:** `lights`, `awakening_field`, cartões e `post.pass`, `beams`, `atmosphere`. As luzes vêm antes para os efeitos ficarem por cima delas e a atmosfera as cobrir na distância.
- **Pagamento:** feixes e luzes são pagos antes dos passes de addon, feixes primeiro; HERO paga quando um HERO desenhado os usa, senão o comum; um orçamento nunca paga pelo outro.
- **Seleção HERO:** os HERO ocupam vagas do limite de desenhados (o total continua 3/6/12) e são no máximo 2; como o menor limite é 3, um HERO nunca é cortado.
- **Névoa no passe de luzes:** `ViewportEvent.RenderFog` (`getNearPlaneDistance`, `getFarPlaneDistance`, `getFogShape`, conferidos com javap) registrado depois do ajuste da atmosfera, só no modo `FOG_TERRAIN`; o shader usa a mesma curva do `fog.glsl` do jogo (smoothstep, forma esférica ou cilíndrica).
- **Mira (`*_AIM`):** `Level.clip(new ClipContext(olho, olho + olhar × alcance, Block.OUTLINE, Fluid.NONE, entidade))` (conferido com javap), com cache por entidade e alcance no quadro.
- **Albedo estimado da luz:** `cor^0,4 × 0,8`. A prévia mostrou que `sqrt(cor) × 0,7` e um cosseno sem envolvimento deixavam uma fogueira quase invisível de noite.

#### Testes novos

- **`PriorityCheck`** (Java puro): HERO nunca cortado (em LOW, BALANCED e HIGH, contra 40 NORMAL mais fortes e mais próximos), teto de 2 HERO (os mais próximos; empate pela ordem; 60 HERO desenham 2), filtros de alcance e intensidade, seleção NORMAL idêntica à da 0.8 em 500 conjuntos aleatórios sem HERO, orçamentos separados (gastar o HERO não toca o comum), `charge` limitado, `Definition` com prioridade (construtor da 0.8, `withRange` mantém a prioridade).
- **`BeamCheck`**: `Point` (fábricas, validação, igualdade), builder (padrões, faixas, nomes, trilha e fase duplas, pontas iguais), `validate`, amostragem (peso = envelope × fase × trilha; revelação limitada a 1 com OVERSHOOT; contagem de pulsos arredondada; deslocamento de ponta limitado a 256; NaN), registro (efeito desconhecido ou interno, 0 e 17 feixes, duplicado, antes da timeline, cues depois, lista imutável) e os passes compartilhados (teto por prioridade; HERO paga primeiro; nenhum orçamento paga pelo outro).
- **`LightCheck`**: formas e padrões, faixas, `along` (pontas e cor do feixe; cor explícita vence), validação, amostragem com trilhas e fase, cintilação (sempre entre `1 − quantidade` e 1, suave, determinística, diferente por seed, escalada pela intensidade e por "ocultar clarões"), registro (8 e 9 luzes, duplicado, feixe não registrado ou igual mas diferente, luz animada antes da timeline) e tetos 8/24/64.
- **GLSL:** `node scripts/testar_glsl.cjs` executou 106 casos (51 novos) de `calamidade_fx.glsl` versão 2 em WebGL2 (ANGLE/SwiftShader): 106/106. O `checkShaders` compila os 11 shaders do motor e do exemplo em GLSL 1.50 com o `common.glsl` real.
- **Prévia dos passes:** `node scripts/previa_passes.cjs` rodou `beams.fsh` e `lights.fsh` reais (com o `common.glsl` da RimuLib) sobre uma cena sintética. Achou três defeitos antes do jogo: anéis falsos na ondulação de feixes vistos de frente (o eixo lateral e a posição ao longo do feixe ficam mal definidos; a ondulação agora diminui entre ~30 e ~12 graus), halo forte demais (agora 55% da cor no eixo) e luz noturna fraca (albedo e cosseno ajustados).
- **Receitas, fora do jogo:** o registro real das 13 receitas e da luz do Sinal de Maré rodou com o classpath do jogo; todos os feixes, luzes e atmosferas foram amostrados em cada tick; o raio do anel de `onda_luz` é igual a 0,45 × (idade − 12), a frente da onda do shader.

#### Compatibilidade

- O exemplo 1.5.0 da 0.8.0, sem mudança no código, compila contra o JAR 0.9.0.
- O mesmo exemplo compilado contra o JAR 0.8.0 (reconstruído da tag `v0.8.0`, com o mesmo SHA-256 do release, `786ac7f9…`): as 128 referências a classes, métodos e campos do motor, em 30 classes, existem no JAR 0.9.0 com a mesma assinatura (javap -v e javap -s). Contraprova: o exemplo 1.6.0 contra o JAR 0.8.0 acusa as 11 referências novas (Beam, Light, Point, `withPriority`, `Effects.beams` e `Effects.lights`).
- `Effects.Definition` ganhou o componente `priority`; o construtor canônico da 0.8 (9 parâmetros) continua existindo e dá `NORMAL`.
- Protocolo de rede igual ao da 0.7.0 e da 0.8.0 (event, end_effect, request_v2, release).
- Um addon cujo manifesto declara `[0.8.0,0.9.0)` não carrega com a 0.9.0 até ampliar o intervalo.

#### Integração conferida no JAR (javap)

RimuLib 1.3.0: `Uniforms.glTexture(String, int)` e o `Binder` de `PostFxRenderer` (unidade própria, `glBindSampler(unidade, 0)`, até 16 unidades), `FxApi$Stage.render` (camadas desenhadas e passes executados no mesmo quadro).

NeoForge 21.1.267: `ViewportEvent.RenderFog.getFogShape()`, `com.mojang.blaze3d.shaders.FogShape` (`SPHERE`, `CYLINDER`).

Minecraft 1.21.1: `ClipContext(Vec3, Vec3, ClipContext.Block, ClipContext.Fluid, Entity)`, `BlockGetter.clip`, `HitResult.getType`/`getLocation`, `HitResult.Type.MISS`, `Entity.getEyePosition(float)`, `getPosition(float)`, `getViewVector(float)`, `getId()`, `EntityGetter.getPlayerByUUID`, e os `SoundEvents` das receitas (todos `SoundEvent`; `TRIDENT_THUNDER` e `GENERIC_EXPLODE` são `Holder` e não foram usados).

LWJGL 3.3.3: `GL30.GL_RGBA32F`, `GL21.GL_PIXEL_UNPACK_BUFFER(_BINDING)`, `GL11.glTexSubImage2D(…, FloatBuffer)`, `GL12.GL_TEXTURE_MAX_LEVEL`.

#### Em jogo (roteiro automatizado, Mesa llvmpipe)

Cliente de desenvolvimento do NeoForge 21.1.267 sob Xvfb 1280 × 720, Mesa llvmpipe (LLVM 20.1.2, 256 bits), 5 a 39 FPS, qualidade BALANCED, gráficos Fancy, distância 8, com os JARs desta versão, a RimuLib e um mod temporário de teste (fora do repositório) que cria um mundo plano em criativo, roda os comandos como jogador, lê os contadores do F7 por reflexão (um tick depois da captura) e tira capturas com o F7 aberto. Sem som (sem dispositivo OpenAL) e sem rede da Mojang. A RimuLib mostra, em renderizador por software, uma tela "Your graphics card can't run…" com "Exit game" e "Ignore"; o mod de teste aperta "Ignore".

| Passo | F7 (desenhados · passes · HERO · feixes · luzes) | Visto na captura |
|---|---|---|
| Sem efeito, de dia | 0 · 0 · 0 · 0 · 0 | Cena normal. |
| `pilar` de dia | 1 · 2 · 0 · 1 comum · 2 comum | Feixe branco sobre o céu, pulsos; disco de luz amarelo no chão em volta da base. |
| `pilar` de noite | 1 · 2 · 0 · 1 comum · 2 comum | Halo âmbar, chão aceso em volta da base, a face do bloco de tijolos voltada para o feixe alaranjada. |
| `pilar` atrás de um muro de pedra | 1 · 2 · 0 · 1 comum · 2 comum | O muro esconde o feixe; só o trecho acima dele aparece, recortado pela borda. |
| `teia` | 1 · 1 · 0 · 8 comum · 0 | Oito fios ciano saindo do centro, pulsos, ondulação presa nas pontas. |
| `laser` mirando um bloco e o chão | 1 · 2 · 0 · 1 comum · 2 comum | Brilho cintilante no ponto de impacto e luz no chão em volta dele. |
| `fogueira` de noite | 1 · 1 · 0 · 0 · 1 comum | Poça de luz quente no chão (~10 blocos) e a face do pilar de pedregulho mais próximo alaranjada; nenhum feixe, vértice ou passe de addon. |
| `onda_luz` | 1 · 2 · 0 · 0 · 1 comum | Faixa de luz dourada no chão junto da onda; o clarão do centro já tinha passado (`Luzes: 1`). |
| `pilar` com intensidade dos efeitos de tela 0 | 1 · 2 · 0 · 1 comum · 2 comum | Só o núcleo branco, sem halo nem pulsos; a luz no chão continua. |
| `fogueira` e `pilar` debaixo d'água, de noite | 1 · 1 / 2 · 0 · 0 / 1 · 1 / 2 | A luz some na névoa da água; o feixe, atrás da parede do lago, não aparece. |
| `/calamidade bench 60` + `protagonista`, BALANCED, de dia | 6 · 3 · **1 HERO, 2/2** · 7 HERO · 3 HERO | 61 residentes; céu vermelho da atmosfera, lança, raios, anel e disco de luz entre os 5 Núcleos desenhados. |
| o mesmo em HIGH | 12 · 3 · **1, 2/3** · 7 HERO · 3 HERO | 12 desenhados, 4 volumes. |
| o mesmo em LOW | 3 · 2 · **1, 1/1** · 7 HERO · 0 | Feixes pagos pelo único passe HERO; luzes sem vaga, como documentado. |
| o mesmo de noite, BALANCED | 6 · 3 · 1, 2/2 · 7 HERO · 3 HERO | Lança e luzes sobre a cena escura. |
| Sinal de Maré no impacto, de noite | 1 · 3 · 0 · 0 · 1 comum | Luz verde-água no chão sob o sinal; atmosfera dourada ativa. |

Nenhum erro de compilação ou ligação dos shaders do motor e do exemplo no log, nenhuma camada desativada por falha. Na primeira rodada, os únicos avisos do compilador de shader foram 8 "used uninitialized" em variáveis internas da RimuLib (`gSeed`, `gTime`, `gPixel`); na segunda, nenhum.

**O que o teste em jogo achou e foi corrigido:** na primeira rodada, o laser visto por quem atira virava um cone largo saindo de baixo da mira (a 1–3 blocos dos olhos, o halo de 0,9 bloco ocupa dezenas de graus da tela). O passe agora limita a largura angular de feixes com uma ponta a menos de 2 blocos da câmera (~0,25 grau de núcleo, ~0,7 grau de halo); quem vê de fora continua vendo a largura real. A prévia (`node scripts/previa_passes.cjs laser`) e a segunda rodada, com os JARs finais (hashes abaixo), mostram o laser como um traço fino até o alvo; os demais resultados se repetiram.

Capturas da segunda rodada: [receitas novas](gameplay/receitas-090.jpg) · [protagonista sob carga](gameplay/protagonista-carga-090.jpg) · [fogueira de noite](gameplay/luz-noite-090.jpg) · [intensidade 0, água, protagonista de noite e Sinal de Maré](gameplay/acessibilidade-agua-090.jpg).

#### Pendente

- Testes manuais de TESTE-REAL.md, casos 37 a 51, em GPU física: aparência dos feixes e da luz de dia, de noite e debaixo d'água, e custo dos passes sob carga (casos 45 e 50).
- Teste com dois jogadores num servidor dedicado (0.8.0 e 0.9.0).

---

### Versão 0.8.0 — Atmosphere API e kit para IAs

**Compilada e coberta pelos testes de build; executada em jogo por um roteiro automatizado em renderização por software (Mesa llvmpipe), num cliente. GPU física, multiplayer e os casos manuais de TESTE-REAL.md (13 a 36) continuam pendentes.**

#### Build

Minecraft Java 1.21.1, NeoForge 21.1.267, RimuLib 1.3.0 (`rimulib-1.3.0-neoforge.jar`, baixada do CurseForge pela task `rimulib`, SHA-256 `15ccd4958a0412cbcf618a10962b0b6a7e1683fd66b94d07e10bc7cabeedb774`), OpenJDK 21.0.13, Gradle 9.2.1, glslangValidator 15.1.0.

- `./gradlew clean build`: passou, com `checkBudget` (`FrameBudgetCheck PASS`, incluindo `TimelineCheck` e o novo `AtmosphereCheck`), `checkFrustum`, `checkShaders` (9 shaders compilados), `checkApiDocs`, `checkRecipes` e `checkModVersion`. Cada etapa da 0.8.0 foi compilada e testada antes do seu commit.
- `./gradlew dist`: passou e gerou `dist/calamidade_awakening-0.8.0.jar`.
- `./gradlew -p examples/vfx-sample build`: passou, sem avisos, e gerou `vfx-sample-1.5.0.jar`.

SHA-256 de `dist/calamidade_awakening-0.8.0.jar`: `786ac7f9ebc1643be96c6028835421ef5da1c70f4f4c8fc29b1f7a21085bdc84`

SHA-256 de `examples/vfx-sample/build/libs/vfx-sample-1.5.0.jar`: `0a70b44990df526909c7e014bab28948ec2136830b8a08ff40ef6ca549cbadb2`

#### Escolhas desta versão

- **`#include` de GLSL: sim.** `ShaderProgram.readSource` (javap -c) antepõe `common.glsl` e `#line 1 1`; `includes` troca cada linha que, aparada, começa com `#include "` e termina com `"` pelo arquivo `shaders/fx/<nome>` do namespace do shader e, se faltar, do namespace `rimulib`, seguido de `#line <n+2> 1`. Não há recursão. `Assets.open` monta o caminho `/assets/<namespace>/...` e o procura no módulo do mod daquele namespace, na RimuLib e nos demais mods, sempre com o mesmo caminho: um addon **não** alcança o namespace do motor, então copia a biblioteca para o seu. A biblioteca é `calamidade_fx.glsl`; não foi preciso o plano B (`docs/ai/glsl-snippets.md`).
- **Eventos de névoa do NeoForge: sim, os dois.** `ViewportEvent.ComputeFogColor` (get/setRed, Green, Blue) e `ViewportEvent.RenderFog` (`getMode`, `getType`, distâncias; `ICancellableEvent`). No código do `ClientHooks.onFogRender`, as distâncias só valem se o evento for cancelado; `FogRenderer.setupFog` dispara o evento depois de calcular cegueira, escuridão, fluidos e névoa grossa, então o `min` do motor nunca deixa a névoa mais rala. Prioridade `LOWEST`. A opção `vanillaFog` (padrão ligado) desliga as distâncias pelo jogo e faz o passe desenhar a névoa pela profundidade.
- **Exposição com "ocultar clarões":** no máximo 0,025 por tick (`AtmosphereMath.CALM_EXPOSURE_PER_TICK`).
- **Registro automático do esqueleto gerado:** o bytecode do FML 4.0.45 (`ModLoader.lambda$constructMods$3`) chama `constructMod` (que injeta os `@EventBusSubscriber` em `AutomaticEventSubscriber.inject`) e só depois envia `FMLConstructModEvent` ao barramento do mod. Por isso `scripts/novo_efeito.py` registra o efeito num assinante estático desse evento, sem editar a classe `@Mod`. `Rimulib.register` devolve o registro existente para um namespace já conectado, então `Addons.resources` pode ser repetido.

#### Testes novos

- **`AtmosphereCheck`** (Java puro, no `checkBudget`): validação do builder (faixas, NaN, nomes, ligação dupla, fase dupla), `validate` contra a timeline, constantes e cores (alfa ignorado), trilhas (clamp na faixa, peso por fase e trilha `WEIGHT`, distâncias de névoa vindas de trilhas sempre com fim depois do início), peso zero e limiar de atividade, mistura (estado único, dois cheios, troca com força total, cores ponderadas, só as duas mais pesadas, empate pela ordem, simetria, distâncias pelo uso da névoa), `fogNear`, `fogFar`, `fogColorOver` e `screenFog`, extremos da mistura e os auxiliares do motor (fade por alcance, rampa de exposição: 1 → 2,5 leva 60 ticks, exposição pela intensidade).
- **Registro:** atmosfera para efeito desconhecido, interno ou duplicado; antes da timeline; trilha inexistente (rejeitada e não guardada); cues depois da atmosfera; amostragem da atmosfera registrada.
- **GLSL:** `node scripts/testar_glsl.cjs` executou 55 casos de `calamidade_fx.glsl` em WebGL2 (GLSL ES 3.00, ANGLE/SwiftShader no Chromium headless): 55/55. O `checkShaders` compila os 9 shaders do motor e do exemplo em GLSL 1.50 com o `common.glsl` real.
- **Receitas e exemplo, fora do jogo:** o registro real das 7 receitas, a validação das atmosferas do Sinal e do Farol contra as timelines e a mistura céu tingido + Sinal rodaram com o classpath do jogo e passaram.
- **Gerador:** `scripts/novo_efeito.py` gerou dois efeitos no vfx-sample (com e sem cartão); o exemplo compilou com eles, o `checkShaders` compilou os dois shaders novos e a recusa a sobrescrever funcionou. Os arquivos gerados foram removidos.

#### Em jogo (roteiro automatizado, Mesa llvmpipe)

Cliente de desenvolvimento do NeoForge 21.1.267 sob Xvfb 1280 × 720, Mesa llvmpipe (LLVM 20.1.2, 256 bits), 2 a 10 FPS, com os JARs desta versão, a RimuLib e um mod temporário de teste (fora do repositório) que cria um mundo, roda os comandos como jogador, lê os contadores do F7 por reflexão e tira capturas. Não há som (sem dispositivo OpenAL) nem rede da Mojang.

| Passo | F7 (atmosferas · passe · passes de pós · vértices) | Visto na captura |
|---|---|---|
| Sem efeito | 0 · não · 0 · 0 | Céu e cena normais. |
| `/vfxsample receita ceu` (11 s) | 1 · sim · 0 · 0 | Céu roxo no alto e laranja no horizonte, nuvens preservadas, cena mais escura e quente, névoa laranja nas árvores distantes. |
| + `/vfxsample at` no impacto | 2 · sim · 3 · 1746 | Céu puxado para o dourado e mais claro; anéis dourados e lâminas do Sinal. |
| Depois de `receita stop` | 0 · não · 0 · 0 | Céu normal de novo. |
| `/vfxsample farol start` (6 s) | 1 · sim · 0 · 180 | Névoa âmbar no horizonte; o feixe continua nítido. |
| `farol release` (+4 s) | 0 · não · 0 · 0 | Apagado. |
| Receitas `anel`, `cubo`, `bolha`, `impacto`, `feixe` | 0 · não · 1 · 0 | Anel dourado no chão; cubo de grade com arestas e oclusão pelo terreno; bolha iridescente; quadro em duas cores; feixe com núcleo e halo. |
| Receita `ambiente` (+ `release`) | 0 · não · 0 · 576 | Vaga-lumes; depois do release, nada residente. |
| `ceu` com intensidade dos efeitos de tela 0 | 1 · sim · 0 · 0 | Céu e névoa mantidos, sem escurecimento nem tinta. |
| `ceu` com `vanillaFog` desligado | 1 · sim · 0 · 0 | Névoa desenhada pelo passe, pela profundidade. |

Nenhum erro de compilação ou ligação de shader no log, nenhuma camada desativada por falha. O roteiro rodou duas vezes; a segunda, com os JARs finais (hashes acima), repetiu os resultados. A 2 a 9 FPS, a leitura do F7, feita um tick depois da captura, às vezes cai fora de janelas curtas (na segunda rodada, 1 atmosfera e 2 passes no impacto do Sinal, e 0 passes no quadro de duas cores), sem diferença no que as capturas mostram. Na resolução cheia, as estrelas aparecem como pontos pequenos e cintilantes.

Capturas da segunda rodada: [céu tingido](gameplay/atmosfera-ceu-080.jpg) · [céu tingido + Sinal de Maré no impacto](gameplay/atmosfera-mistura-080.jpg) · [receitas anel, cubo, bolha, impacto, feixe e ambiente](gameplay/receitas-080.jpg).

#### Em jogo, GPU física (teste do autor, registrado em 21/11/2026)

NVIDIA GeForce RTX 4060, qualidade BALANCED, com outros programas abertos no computador. Motor 0.8.0 e vfx-sample 1.5.0.

| Carga | Resultado |
|---|---|
| 60 × `vfxsample:receita_quadro` | F7: 60 residentes, 6 desenhados (o teto do BALANCED), 2 passes de pós (o orçamento de addons do BALANCED). FPS praticamente inalterado. |
| 6 × `vfxsample:receita_ceu` (`/calamidade bench 6 vfxsample:receita_ceu`) | Tempo de quadro: mediana 8,37 ms, p95 11,29 ms, em 933 quadros. |
| Referência: 6 × `nexus` na 0.6.2 | Mediana 8,40 ms, p95 11,56 ms. |

Leitura: o orçamento corta como projetado (60 residentes viram 6 desenhados e 2 passes), e seis atmosferas simultâneas (que somam um único passe de motor) custam o mesmo que seis Nexus da 0.6.2, dentro da variação de uma máquina com outros programas abertos.

- Teste visual detalhado (céu tingido, névoa, estrelas, Sinal de Maré e Farol com atmosfera, receitas): feito pelo autor, **sem problemas** encontrados. Nada foi corrigido antes da 0.9.0 por causa dele.
- Teste com dois jogadores num servidor dedicado: pendente.

**O que quebrou e foi corrigido por causa do teste em jogo:**

- O `neoforge.mods.toml` do motor ainda declarava a versão `0.7.0` (desde a 0.7.0 o arquivo não acompanhava o `build.gradle`). O exemplo 1.5.0, que exige `[0.8.0,0.9.0)`, era recusado no carregamento. Corrigido, com a task `checkModVersion` no build.
- O campo de estrelas era esparso e pequeno demais para aparecer (0,27% do hemisfério aceso no teste por GPU): o centro sorteado em células 3D muitas vezes ficava longe da superfície da esfera. `caStars` passou a usar um mapa octaédrico 2D do hemisfério de cima, com o centro sempre dentro da célula (0,68% do hemisfério, brilho médio 10 vezes maior).

#### Compatibilidade

- O exemplo 1.4.0 da 0.7.0, sem mudança no código, compila contra o JAR 0.8.0 (o `build.gradle` dele só precisa apontar para o JAR novo).
- O mesmo exemplo compilado contra o JAR 0.7.0: as 107 referências a classes, métodos e campos do motor no bytecode existem no JAR 0.8.0 com a mesma assinatura (javap -v e javap -s).
- Protocolo de rede igual ao da 0.7.0 (event, end_effect, request_v2, release); a atmosfera não usa rede.
- Um addon cujo manifesto declara `[0.7.0,0.8.0)` não carrega com a 0.8.0 até ampliar o intervalo.

#### Integração conferida no JAR (javap)

RimuLib 1.3.0: `ShaderProgram.readSource`, `includes` e `read`; `Assets.open`, `exists` e `split`; `Rimulib.register` (namespace repetido devolve o existente); `FxApi$Stage.render` envia `GTime = (tempo do mundo mod 24000 + fração) / 20`; `Uniforms.f3`.

NeoForge 21.1.267 e FML 4.0.45: `ViewportEvent.ComputeFogColor`, `ViewportEvent.RenderFog`, `FogRenderer$FogMode`, `FogType`, `EventPriority.LOWEST`, `SubscribeEvent.priority`, `FMLConstructModEvent` e a ordem de construção acima.

Minecraft 1.21.1: `ClientLevel.getSkyColor(Vec3, float)`, `GameRenderer.getRenderDistance()`, `Camera.getFluidInCamera()`, `MobEffects.BLINDNESS` e `DARKNESS` (`Holder<MobEffect>`), `LivingEntity.hasEffect(Holder)`, e os campos de `SoundEvents` usados pelas receitas (todos `SoundEvent`, não `Holder`).

#### Pendente

- Testes manuais de TESTE-REAL.md, casos 13 a 36, em GPU física e com dois clientes num servidor dedicado; resposta do autor em 21/11/2026: a 0.7.0 ainda não foi testada em jogo.
- O JAR da RimuLib saiu do índice, mas continua no histórico do git (commit `2ec9d14`). Apagá-lo do histórico exige reescrever a `main` com push forçado; não foi feito sem autorização.

---

### Dependência RimuLib: fora do repositório e dos releases (21/11/2026)

Até a 0.7.0, `libs/rimulib-1.3.0-neoforge.jar` estava versionado (commit `2ec9d14`) e o workflow o anexava ao release v0.7.0. Corrigido antes da 0.8.0:

- `libs/*.jar` no `.gitignore`, sem exceção; o JAR saiu do índice (`git rm --cached`). Ele continua no histórico antigo do git: apagá-lo de lá exige reescrever a `main` com push forçado, o que não foi feito.
- O build baixa o arquivo oficial do CurseForge (`https://mediafilez.forgecdn.net/files/9676/532/rimulib-1.3.0-neoforge.jar`) pela task `rimulib` quando ele falta e falha se o SHA-256 não for `15ccd4958a0412cbcf618a10962b0b6a7e1683fd66b94d07e10bc7cabeedb774`. URL e hash ficam em `gradle.properties`.
- O workflow de release baixa o mesmo arquivo, confere o hash com `sha256sum -c` e recusa anexar qualquer JAR que não seja `calamidade_awakening-*.jar` ou `vfx-sample-*.jar`.
- O workflow `Limpar release` removeu a RimuLib do release v0.7.0, recalculou o `SHA256SUMS.txt` e trocou as notas, que agora mandam baixá-la do CurseForge. Os JARs do Calamidade e do exemplo da v0.7.0 não mudaram.

---

### Versão 0.7.0 — Timeline API

**Compilada e coberta pelos testes de build; ainda não executada em jogo.** Segundo o autor, os testes em jogo da 0.6.2 foram feitos; os resultados não estão registrados neste arquivo.

#### Build

Minecraft Java 1.21.1, NeoForge 21.1.267, RimuLib 1.3.0 (`rimulib-1.3.0-neoforge.jar`, arquivo oficial do CurseForge, SHA-256 `15ccd4958a0412cbcf618a10962b0b6a7e1683fd66b94d07e10bc7cabeedb774`, igual ao da 0.6.2), OpenJDK 21.0.13 e Gradle 9.2.1.

- `./gradlew clean build`: passou, com `checkBudget` (`FrameBudgetCheck PASS`, agora incluindo `TimelineCheck`) e `checkFrustum`. Cada etapa da 0.7.0 foi compilada e testada antes do seu commit.
- `./gradlew dist`: passou e gerou `dist/calamidade_awakening-0.7.0.jar`. Um `clean build` repetido gerou o mesmo JAR, byte a byte.
- `./gradlew -p examples/vfx-sample build`: passou, sem avisos, e gerou `vfx-sample-1.4.0.jar`.
- Aviso restante: `StageNetwork` chama `LevelReader.hasChunkAt(BlockPos)`, marcado como obsoleto pela Mojang. No JAR do Minecraft, `hasChunkAt(int, int)` e `hasChunk(int, int)` também são obsoletos, e a alternativa sem aviso, `Level.isLoaded(BlockPos)`, recusa posições fora da altura do mundo, o que mudaria efeitos no céu. A chamada ficou como está.

SHA-256 de `dist/calamidade_awakening-0.7.0.jar`: `277a36b9515787da0ab6812f0bf2660ef80b2729d597a6a5ee53d44549aee259`

SHA-256 de `examples/vfx-sample/build/libs/vfx-sample-1.4.0.jar`: `e20856f59493178c93fcf59fb5dc6c93a8755b8e1fee0a5d05ed77683661558e`

#### Testes novos no checkBudget

- `TimelineCheck` (Java puro): pesos das fases (subida, platô, queda, degraus, monotonia), cada easing nas pontas, no meio e com clamp, pico do `OVERSHOOT`, extremos e continuidade das trilhas, marcadores, loop do sustain com ticks parciais, transição para o release (inclusive antes do loop e com `release(início)` explícito), idade de expiração, continuidade da idade local fora dos saltos e de uma trilha com bordas iguais, e todas as validações do builder.
- `CueClock`: cue dentro do loop disparado a cada volta, cue depois do release disparado uma vez, ticks pulados pelo salto do release, fim da varredura quando a saída termina e interrupção pelo visitante (como num `stop()` dentro de um cue).
- Registro: ordem `register` → `timeline` → cues, timeline mais longa que a definição, efeito interno ou desconhecido, timeline duplicada, cue em marcador inexistente, relógio vazio para efeitos sem timeline e construtor de `Context` da 0.6.

#### Compatibilidade com addons da 0.6

- O exemplo 1.3.1 da 0.6.2, sem nenhuma mudança no código, compila contra o JAR 0.7.0 (só o aviso antigo de `EventBusSubscriber.Bus`).
- O mesmo exemplo compilado contra o JAR 0.6.2: as 45 referências a classes, métodos e campos do motor no bytecode existem no JAR 0.7.0 com a mesma assinatura (conferido com `javap -v` e `javap -s`).
- Os registros que ganharam componentes (`Effects.Context`, `AddonLayers.Time` e `AddonLayers.Film`) mantêm os construtores antigos; `Post` mantém o construtor antigo; `Handle.release()` é um método default.
- Um addon cujo manifesto declara `[0.6.x,0.7.0)` não carrega com a 0.7.0 até ampliar o intervalo.

#### Integração conferida no JAR (javap)

RimuLib 1.3.0:

- `client.render.Uniforms.f1(String, float)` é o envio de float usado por `Post.uploadTracks`.
- `client.render.ScreenFx`: campos públicos `float` `aberration`, `zoomBlur`, `afterimage` e `grain`; `addVignette(int, float)` só substitui a vinheta quando a nova intensidade é maior, então já combina pelo máximo.
- **Arrays de uniforms.** A implementação de `Uniforms` é `client.render.PostFxRenderer$Binder`. `f1` a `f4` passam o nome sem alteração a `ShaderProgram.location(String)`, que guarda o resultado num `HashMap` (`computeIfAbsent`) e chama `GL20.glGetUniformLocation(id, nome)` com a mesma string; localização `-1` pula o `glUniform*`. `vec4s` procura `nome + "[0]"` e depois `nome`, e envia o array inteiro com `glUniform4fv`. **Conclusão:** `"Pontos[3]"` chega ao `glGetUniformLocation` exatamente como escrito. Detalhes em [AVANCADO-0.6.md](AVANCADO-0.6.md).

NeoForge 21.1.267 (FML loader 4.0.45):

- `AutomaticEventSubscriber.inject` lê só os atributos `value` e `modid` de `@EventBusSubscriber`; não lê `bus`. Cada método `@SubscribeEvent` vai para o barramento do mod quando o tipo do evento implementa `IModBusEvent` e para o barramento do jogo nos outros casos.
- `FMLClientSetupEvent` (via `ModLifecycleEvent`), `RegisterKeyMappingsEvent` e `RegisterShadersEvent` implementam `IModBusEvent`. Remover `bus = Bus.MOD` de `ClientHooks.Setup` e do `SampleClient` não muda nada.

#### Pendente

**Resposta do autor em 21/11/2026, ao iniciar a 0.8.0:** a 0.7.0 ainda não foi testada em jogo (Sinal de Maré com fases, Farol com sustain/release/stop e motionEffects). Nenhuma falha relatada; a 0.8.0 começou sobre a 0.7.0 sem correções.

Nada da 0.7.0 foi executado em jogo. Siga [TESTE-REAL.md](TESTE-REAL.md), casos 13 a 20, além dos anteriores. Pontos a observar:

- as fases e a câmera do Sinal de Maré, o dano no marcador `impacto` e o zoom blur e a aberração no impacto;
- o farol em loop, o som a cada volta, o release sincronizado nos dois clientes e a entrada tardia durante o loop e durante a saída;
- a opção Efeitos de movimento desligada;
- nomes de uniform indexados e `vec4s` num driver real.

Protocolo de rede: canais event, end_effect, request_v2 e o novo **release**. Servidor e clientes precisam estar na 0.7.0.

---

### Versões 0.5.0 a 0.6.2

**Compiladas; ainda não executadas em jogo.** As mudanças da 0.5.0 (cues, recarga por habilidade, diagnóstico, Atlas), da 0.6.0 (ganchos post, film e start), da 0.6.1 (orçamento por passe, contagem real no F7, cues após cancelamento) e da 0.6.2 (post sempre chamado, alcance por definição, duração até 12000 ticks, configuração de acessibilidade) foram escritas sem compilar e compiladas pela primeira vez na 0.6.2.

#### Build

Minecraft Java 1.21.1, NeoForge 21.1.267, RimuLib 1.3.0 (`rimulib-1.3.0-neoforge.jar`, SHA-256 `15ccd4958a0412cbcf618a10962b0b6a7e1683fd66b94d07e10bc7cabeedb774`), OpenJDK 21 e Gradle 9.2.1.

- `./gradlew build`: o primeiro build falhou com um único erro de compilação. `AddonLayers.Post.pass` usava `FxApi.Uniforms`, que não existe; o tipo real é `cyou.rimuru.rimulib.mc1211.client.render.Uniforms`. Depois da correção, o build passou, com `checkBudget` (`FrameBudgetCheck PASS`) e `checkFrustum`.
- `./gradlew dist`: passou e gerou `dist/calamidade_awakening-0.6.2.jar`.
- `./gradlew -p examples/vfx-sample build`: passou e gerou `vfx-sample-1.3.1.jar`.
- Avisos restantes, sem efeito no build: `EventBusSubscriber.Bus` está marcado para remoção, em `ClientHooks` e no `SampleClient`; e `StageNetwork` usa uma API obsoleta.

SHA-256 de `dist/calamidade_awakening-0.6.2.jar`: `fd44ae6de877eddc86f11a372163474f58ffb8eccc1905f352e36922082065c5`

SHA-256 de `examples/vfx-sample/build/libs/vfx-sample-1.3.1.jar`: `08f15d46e06619cedc5c47747e6c5c55da5f3e3bdec2ada1722e06451e2f5871`

#### Integração conferida no JAR (javap)

RimuLib 1.3.0, pacote `cyou.rimuru.rimulib.mc1211`:

- `client.api.FxApi.Frame`: `pass(String, Consumer<client.render.Uniforms>)`, `screen()` retorna `ScreenFx` e `partial()` retorna `float`. Não existe `FxApi.Uniforms`. `Uniforms` é uma interface com `f1`, `f2`, `f3`, `f4`, `vec4s`, `texture`, `glTexture`, `tape`, `kept` e `v3`.
- `client.render.ScreenFx`: os campos públicos `float` `bloom`, `shake`, `desaturate` e `contrast` existem, assim como o método `addFlash(int, float)`.
- `client.cinematic.Shot` é um record `(int start, int end, int blendIn, Shot.Path path)`. `Shot.Path.pose(Subject, float, float)` retorna `CameraPose`. `FilmApi.cut(int, int, Shot.Path)` e `FilmApi.sweep(int, int, int, Shot.Path)` aceitam as lambdas `(s, partial, k) -> FilmApi.pose(...)` usadas pelo motor e pelo exemplo.
- `client.cinematic.Subject`: interface com `feet`, `target`, `forward`, `eye`, `anchor`, `right`, `frame`, `aroundTarget`, `clears` e `clear`.
- Outros campos públicos do `ScreenFx`, ainda sem método em `Post`:
  - aberração: `aberration`;
  - zoom blur: `zoomBlur`;
  - vinheta: `vignette`, `vignetteR`, `vignetteG`, `vignetteB`, além do método `addVignette(int, float)`;
  - afterimage: `afterimage`;
  - grão: `grain`.
  
  O `ScreenFx` também tem `flash`, `flashR`, `flashG`, `flashB`, `bloomRadius`, `bloomWide`, `impact`, `impactMode`, `impactX`, `impactY`, `freeze`, `keepHot`, `synthetic`, `priority`, `stepFps`, `tape`, `rewind`, `rewindTear`, `tapeStyle`, `tapeHz` e `keep`, além dos métodos `addImpact(float, int, float, float)`, `reset()` e `idle()`.

NeoForge 21.1.267 (FML loader 4.0.45):

- `ModContainer.registerConfig(ModConfig.Type, IConfigSpec)` existe.
- `ModConfigSpec.Builder.translation(String)`, `defineInRange(String, double, double, double)`, que retorna `DoubleValue`, e `define(String, boolean)`, que retorna `BooleanValue`: os três existem.
- `IConfigScreenFactory.createScreen(ModContainer, Screen)` existe, e o construtor `ConfigurationScreen(ModContainer, Screen)` existe. Por isso, `ConfigurationScreen::new` serve como fábrica.

#### Pendente

Nada da 0.5.0 à 0.6.2 foi executado em jogo. Siga o roteiro de [TESTE-REAL.md](TESTE-REAL.md) e registre aqui os resultados e os CSVs de quadro. Pontos a observar:

- os cues de servidor e o dano do Sinal de Maré;
- o orçamento por passe e o painel F7;
- o post chamado sem vaga;
- o alcance por definição;
- os efeitos longos;
- a tela de configuração na lista de mods e o efeito dos dois ajustes;
- a câmera própria (film);
- a aceitação de nomes de uniform indexados (`u.f4("Pontos[3]", ...)`), que o javap não mostra.

O protocolo de rede não mudou em relação à 0.4.0 (canais event, end e request_v2).

---

### Versão 0.4.0

Minecraft Java 1.21.1, NeoForge 21.1.267, RimuLib 1.3.0 e Java 21. O motor e o addon foram compilados separadamente. O projeto de exemplo compilou contra o JAR público do motor. O build passou nas verificações de orçamento e frustum. O manifesto do motor declara Minecraft, NeoForge e RimuLib.

O cliente gráfico carregou os dois JARs e um segundo addon temporário de teste em um mundo plano com servidor integrado. A execução confirmou:

- Cinco habilidades internas, o Sinal de Maré e seis habilidades de teste formaram doze entradas no Focus e quatro páginas no Atlas. Duas habilidades com o caminho signal em namespaces diferentes mantiveram identidades próprias.
- O cartão do Sinal de Maré carregou sua imagem e recebeu um atalho reconfigurável. Mirar e conjurar pelo Atlas criou a instância no servidor, iniciou a câmera e compilou o shader vfxsample:signal do JAR externo. Pular a tomada devolveu o controle da câmera.
- Durante a recarga, um segundo pedido deixou a contagem de instâncias em um. Um pedido para conjurar um efeito privado também manteve essa contagem.
- Com o Focus em mãos, a tecla H abriu o conjunto correto. O painel exibiu a instrução do addon. O teste ajustou a potência a 2 pela mesma API cliente do slider e usou o Focus para conjurar. A altura recebida foi um bloco acima do alvo padrão. O gesto de arrastar o slider com o mouse não foi automatizado.

[Cartão no Atlas](gameplay/addon-atlas-040.png) · [Conjuração no mundo](gameplay/addon-cast-040.png) · [Focus com o painel selecionado](gameplay/addon-focus-040.png). As entradas Probe no Focus pertencem ao segundo addon temporário, que não fornece artes. O pacote distribuído inclui somente o exemplo Sinal de Maré.

SHA-256 do JAR do motor: `3695eaf585c9bbc615148e27b8c038f11f244240535cefbec512e7b43861bb48`.

O cliente usou Mesa llvmpipe. Esta rodada cobre o servidor integrado. Desempenho em GPU física e sincronização entre dois clientes independentes continuam sem medição para a 0.4.0. Consulte o [guia de autoria](ADDONS-0.4.md) para reproduzir a conjuração.

---

### Versão 0.3.0

O motor e o projeto de integração foram compilados separadamente para Minecraft 1.21.1, NeoForge 21.1.267, Java 21 e RimuLib 1.3.0. O consumidor compilou contra o JAR do motor. O cliente gráfico de teste carregou ambos como JARs e usou um componente temporário de automação em um mundo com servidor integrado. O pacote de entrega contém o exemplo opcional e seu fonte.

O teste confirmou registro por namespace, início fixo, âncora na entidade correta, posição de renderização após deslocamento de três blocos, cancelamento pelo servidor, nova conjuração e expiração natural. A tecla do Pulso Prismático percorreu o caminho público de início. Para os impact frames, uma camada de observação leu os parâmetros finais na etapa de composição da RimuLib. Confirmou dessaturação e contraste na janela programada, clarão colorido numa segunda definição e ausência dos acentos com a opção de ocultar clarões ligada. O teste de orçamento também cobre os limites temporais e a queda de intensidade do impacto.

SHA-256 do JAR distribuído

`c1d8fc8cae97c7b735bd75c3bfafa6b98bee98d32c30c08632bc7ac45ae0b24f`

A execução gráfica usou Mesa llvmpipe. Duas máquinas em multiplayer, custo em GPU física, transferência de dimensão e reentrada no alcance de uma âncora móvel não foram exercitados nesta rodada. A duração de um impacto é medida em ticks. A captura do guia mostra a fase anterior ao impacto.

---

### Versão 0.2.0

Minecraft Java 1.21.1, NeoForge 21.1.267, Java 21 e RimuLib 1.3.0. O build offline reutilizou os artefatos de desenvolvimento da 1.21.1 e passou em checkBudget e checkFrustum. O JAR de distribuição foi instalado em um projeto de teste separado com RimuLib e um componente temporário de automação.

SHA-256 do JAR da versão 0.2.0

`e84ced25c50b5dddf31afb99e36c3187d7d175fd0d9fb49b093f538941e6dc08`

O teste abriu o Atlas, mirou no cartão do Horizon Core e confirmou a execução aceita pelo servidor e o início da câmera. Em outra execução, um jogador simulado conjurou a habilidade no servidor integrado. O cliente recebeu o evento de outro conjurador e permaneceu com a câmera livre. A cena inclui uma escada de quartzo construída com blocos inteiros.

Os vídeos em gameplay/horizon-core-caster.mp4 e gameplay/horizon-core-observer.mp4 usam capturas do cliente a cada dois ticks, reproduzidas a 10 quadros por segundo. As faixas de áudio dos vídeos foram montadas com os quatro arquivos do mod nos tempos da sequência. A captura de vídeo não mede a mixagem posicional da saída de áudio do jogo. Os PNGs da pasta gameplay documentam a versão 0.1.2.

#### Custo observado

Mundo plano, janela 854 × 480, alcance de 3 chunks, perfil BALANCED, limite de 40 fps, Mesa llvmpipe. Os tempos abaixo são intervalos entre quadros do cliente, coletados fora da gravação em uma execução. O observador manteve a mesma posição e o mesmo enquadramento. No perfil BALANCED, no máximo dois volumes entram no shader por quadro.

| Horizon Cores simultâneos | Quadros | Mediana | Percentil 95 |
|---|---:|---:|---:|
| 0 | 149 | 25,16 ms | 27,81 ms |
| 1 | 325 | 28,15 ms | 35,32 ms |
| 3 | 253 | 36,24 ms | 46,85 ms |

A base já encosta no limite de 40 fps. Os valores incluem CPU e renderização por software. GPU física, dois clientes independentes, shaders externos e resoluções maiores seguem sem medição.

---

### Versão 0.1.2

#### Build e dependências

Minecraft Java 1.21.1, NeoForge 21.1.267, RimuLib 1.3.0, Java 21 e Gradle 9.2.1. Duas compilações do mod em diretórios separados produziram JARs idênticos. Uma executou `clean build` com a etapa de preparação dos artefatos do Minecraft. Ambas passaram em `checkBudget` e `checkFrustum`.

SHA-256 de `dist/calamidade_awakening-0.1.2.jar`

`9b9e9511836ba1695c59b40b2c895669a703d7010bb5898fef057f094b50824c`

O manifesto declara Minecraft, NeoForge e RimuLib como requisitos. A validação do pacote compara os recursos e as classes do JAR com a saída do build e verifica a ausência de JARs incorporados.

#### Cobertura dos testes

- O teste de geometria cobre orçamento de vértices, continuidade de anéis e esferas, prioridade dos efeitos e chaves de rede.
- O teste de visibilidade usa o frustum do Minecraft e inclui as bordas laterais e verticais, o observador dentro do volume e objetos atrás da câmera.

#### Atlas no Minecraft

O JAR foi colocado na pasta mods de um projeto de teste separado. Um componente temporário acionou os controles e observou os eventos do jogo em um mundo com servidor integrado. A lista de mods continha Minecraft, NeoForge, RimuLib, Calamidade_Awakening e esse componente de teste. O componente fica fora do pacote de entrega.

A tecla N abriu e fechou o atlas com as mãos vazias. Após um deslocamento lateral de um bloco, a coordenada mundial da âncora permaneceu igual. O botão Atlas Estelar no menu de pausa abriu a mesma interface. Um clique de ataque no cartão central fechou o atlas e o cliente recebeu do servidor o evento do Pulso Prismático.

![Atlas aberto](gameplay/atlas-open.png)

![O mesmo atlas após deslocamento lateral](gameplay/atlas-side.png)

As outras quatro habilidades foram acionadas pelas teclas padrão U, I, V e Y. Foram verificados o recebimento dos eventos, a ativação da câmera nas três habilidades cinematográficas e sua liberação ao pressionar O durante Núcleo do Horizonte. As cinco capturas estão em gameplay/.

O cliente usou Mesa llvmpipe com OpenGL 4.5. O teste cobriu um jogador em servidor integrado. Continuam pendentes multiplayer com dois clientes e medições de desempenho em GPU física.

<a id="cap30"></a>

## 30. Histórico e evolução prevista

### Current experimental priority

**0.16.8 Particle Engine / VFX Sample 1.16.5.** Native, opt-in particles (`ParticleEmitter`, `Effects.particles`):
point, sphere, hemisphere, disc, ring, box, cone, segment and beam-path emitters on any `Point` (entities, projectiles,
rig sockets, terrain fronts); continuous and burst emission driven by the timeline; deterministic per-particle
variation; an analytic ballistic path for cheap particles and a bounded integrated path (turbulence, attraction, orbit,
bounce/settle collision); curves, sprite sheets, lit particles, advanced looks through `Primitive` + `Emission` +
`EnergyMaterial`; own per-profile budgets; explicit DRAIN/CLEAR end policy. Pooled storage, batched in the existing
trail lane: no new pass, shader, packet or per-particle object. Vanilla's `ParticleEngine` is untouched. See
[PARTICLES-0.16.8.md](PARTICLES-0.16.8.md). Physical-GPU and artistic validation are pending the maintainer's manual
test.

**Completed in this line:**

- **0.16.2 hotfix B, celestial orbital motion and anchoring** — done (`SkyMotion`, `SkyAnchor`, one orbit formula).
- **0.16.3 Impact & Distortion** — done and **manually approved by the maintainer** (performance satisfactory on an
  RTX 4060). See [IMPACT-0.16.3.md](IMPACT-0.16.3.md).
- **0.16.4 Material & Emission** — implemented, awaiting manual approval. See [MATERIAL-0.16.4.md](MATERIAL-0.16.4.md).
- **0.16.5 Advanced Beam & Trail** — implemented, awaiting manual approval. Deferred refinements recorded for later:
  **image-textured beams** and **selective bloom on beams** (see [BEAM-0.16.5.md](BEAM-0.16.5.md#8-limitations)).
- **0.16.6 Advanced Terrain** — implemented, awaiting manual approval. See [TERRAIN-0.16.6.md](TERRAIN-0.16.6.md).
- **0.16.7 Decal & Surface FX** — implemented, awaiting manual approval. See [DECALS-0.16.7.md](DECALS-0.16.7.md).
- **0.16.8 Particle Engine** — implemented (this version), awaiting manual approval.

**Next, in Shooting Star-oriented order (not started):** Sky Objects & Cinematics (advanced sky, synthetic cinematics). Each reuses the shared infrastructure (trail lane batches and rows, materials,
primitives, beam paths, budgets with HERO priority) instead of parallel systems, with selective quality scaling and
backwards compatibility. The longer-term rendering recommendations of the Shooting Star investigation are kept below in
[Shooting Star capability objective](#shooting-star-capability-objective-future-rendering-work).

### Shooting Star capability objective (future rendering work)

The objective stays: let addon developers reach Shooting Star Demo-class sophistication (Quasar, Hyperion, Solar Flare,
SA Series) through coherent layering, animation, scale, lighting and composition, with native, budgeted, opt-in APIs
and without imposing an artistic style. The recommendations below come from the original Shooting Star technical
investigation and are **future work: none of them is implemented in 0.16.8**. They complement, and do not replace, the
priorities above and the deferred items further down.

#### Advanced celestial rendering

- Optional analytical solid celestial bodies, including shader-rendered spheres and other shapes.
- Directional illumination, planetary phases, terminators, limb lighting and atmospheric scattering approximations.
- Independent surface, opacity, emission and glow controls.
- Support for Minecraft pixel-art silhouettes, conventional textures, impostors and Blockbench models.
- Apparent-distance and angular-coverage LOD.

#### Synthetic cinematic environments

- Independent cinematic coordinate spaces, cameras and scale systems.
- Procedural or textured planets, stars and orbital machinery.
- Synthetic space scenes integrated with the existing Timeline, FilmApi and RimuLib infrastructure.
- Seamless or authored transitions between distant sky objects, synthetic cinematic space and near-player world
  geometry.
- Hybrid analytical, billboard, impostor and mesh rendering.

#### Shaderpack-compatible rendering

- Investigate procedural material baking into reusable texture atlases.
- Cached procedural sky faces and emissive textures.
- Controlled cache updates and bounded memory usage.
- Compatible textured geometry fallbacks when custom shader paths conflict with Iris or other renderers.
- Validate actual compatibility instead of assuming it.

#### Deferred improvements (recorded, not implemented)

Kept from earlier phases and the 0.16.8 review; none is scheduled yet and none is part of 0.16.8:

- **Image-textured beams** (a texture sampler on beams; materials cover most needs today) and **selective bloom on
  beams** ([BEAM-0.16.5.md](BEAM-0.16.5.md#8-limitations)).
- **Remaining Terrain optimization** beyond the 0.16.6 fast path (planner and writer cost of the largest edits).
- **Decal receiver precision for partial blocks** (slabs, stairs, paths, snow layers: receivers are block cells today).
- **Decal mask revalidation after chunk reload** (masks of a decal whose chunk unloads and reloads are not rebuilt).
- **SURFACE_LOCKED decals must not silently revert to PROJECTED** when the receiver-mask budget is exhausted: today a
  locked decal over budget falls back to projected behaviour. Prefer bounded degradation (fewer or coarser masks) or
  rejection of the decal, reported in F7.
- **Explicit natural-end vs cancellation semantics** for every system at once (an end reason carried with the instance
  end). Decals approximate it from timing (an end near the natural end counts as natural); particles deliberately do
  not (one explicit policy for every end). A real end reason would let both behave exactly.
- Particle follow-ups considered for later: reconstruction of integrated and pre-arrival burst particles for late
  joiners, GPU-side simulation (not required by the design), per-emitter sorting for translucent particles.

### Published versions

#### 0.1 — engine base

- Shared ability catalog, menu and transport.
- Client timeline, deduplication and selection by priority.
- Geometric primitives, volume, lens, orbital and cinematic scene.
- Five visual abilities and quality tuning.
- Distributed JAR and isolated geometry tests. See VALIDACAO.md for the version's coverage.

#### 0.2.0 — Atlas and Horizon Core

- Opening and focusing the Atlas with selection while moving.
- Horizon Core with camera, positional audio and a wave across surfaces.
- Prismatic Pulse with a fast start and a reduced cooldown.

#### 0.3.0 — external integration

- Public API with registration by namespace, position and entity anchors, cancellation and synchronization.
- Impact accent configurable in ticks, with a colored flash or desaturation and contrast.
- Separate consumer project and the API-0.3.md guide with a registration example and test commands.

#### 0.4.0 — ability addons

- Cards published by the addon in the paged Atlas and in the Focus set.
- Configurable power with limits defined and applied by the server.
- Shader in the addon's namespace, per-instance mesh, HUD, panel and camera shots.
- Complete Tidal Signal example. See ADDONS-0.4.md.

#### 0.5.0 — gameplay and diagnostics

- Server cues (`Effects.cue`, `Effects.onImpact`) for damage, knockback and other consequences on the same tick as the visual. See GAMEPLAY-0.5.md.
- Cooldown per player and per ability, instead of a single cooldown per player.
- Diagnostics panel (F7), frame time recording to CSV and the `/calamidade bench` command for reproducible load. See TESTE-REAL.md.
- Atlas: titles fitted to the card and a more discreet decorative orbit.
- The Tidal Signal now demonstrates gameplay on impact.

#### 0.6.0 — advanced hooks for addons

- `AddonLayers.post`: a RimuLib frame per instance, with its own uniforms, several passes and post-processing per phase, within the quality budget.
- `AddonLayers.film`: own camera with RimuLib shots, controlled by the engine (skip, cancel, end).
- `AddonLayers.start`: start event on every client, late joiners included.
- Tidal Signal 1.3.0 demonstrates the three hooks. See AVANCADO-0.6.md.

#### 0.6.1 — review fixes

- `AddonLayers.Post` no longer exposes the raw frame: each pass requested with `post.pass(...)` consumes the frame budget (1/2/4) and passes beyond it are refused. Card shaders and posts share the budget in the effects' priority order.
- Screen effects through methods that combine by maximum (`bloom`, `shake`, `desaturate`, `contrast`, `flash`); `flash` respects the hide-flashes option.
- The F7 panel counts the passes actually queued.
- A cue that ends its own instance prevents the following cues on the same tick.

#### 0.6.2 — review of priority, range, duration and accessibility

- The `AddonLayers.post` callback is called even without a budget slot; only the passes are refused, and the screen adjustments still apply.
- Distribution range per definition (`withRange`, 16 to 1024 blocks; default 128).
- Duration up to 12000 ticks and radius up to 512 blocks for addon effects; automatic ramps limited in ticks above 1200.
- Centralized client configuration: intensity of screen effects and shake, applied to the engine and the addons, editable in the mod list.

#### 0.7.0 — Timeline API

- `Timeline`: phases with smooth weights, tracks with keyframes and six easings, markers and sustain with release. Pure Java, validated and covered by checkBudget. See TIMELINE-0.7.md.
- `Effects.timeline`, cues on markers, `Handle.release()` and the release packet, also sent to late joiners. Server and client use the local age.
- Timeline sampler in `Time`, `World`, `Hud` and `Post`; `Post.uploadTracks`; `Film` receives the timeline to align cuts to the phases.
- `Post.aberration`, `zoomBlur`, `vignette`, `afterimage` and `grain`; client option "Motion effects".
- Conclusion about uniform arrays recorded in AVANCADO-0.6.md; end of the obsolete `EventBusSubscriber.Bus` attribute.
- vfx-sample 1.4.0: Tidal Signal scripted by the timeline and the Beacon, a looping ambient effect.

#### 0.8.0 — Atmosphere API and AI kit

- `Atmosphere`: sky (gradient and blend), distance fog, exposure, ambient tint and stars, with parameters from Timeline tracks and weight from the envelope. Blending of the two with the highest weight. See ATMOSFERA-0.8.md.
- One `atmosphere` pass per frame, outside the addon budget; fog through the game's fog (NeoForge events) with an on-screen fallback; accessibility of exposure and tint; new line in F7.
- GLSL library `calamidade_fx.glsl` by `#include`, tested on a GPU.
- AI kit: AGENTS.md, project skill, API reference generated from the JAR, GLSL guide, 7 runnable recipes and `scripts/novo_efeito.py`.
- Build checks: `checkShaders`, `checkApiDocs`, `checkRecipes`. RimuLib downloaded from CurseForge with SHA-256, outside the repository and the releases.
- vfx-sample 1.5.0: recipes, golden sky on the Tidal Signal impact and fog in the Beacon.

#### 0.9.0 — Beam API, Light API and protagonist priority

- `Effects.Priority.HERO` (`withPriority`): the main effect of the scene goes before NORMAL ones, is never cut by the drawn-effects limit (at most 2 HERO per frame, the nearest) and has its own pass budget (1/2/3). See PRIORIDADE-0.9.md.
- `Beam` and `Point`: beams between points (center, world, anchor, caster, eyes, aim) with core and halo, pulses, waves, noise and reveal, through Timeline tracks; one `beams` pass for all beams of the frame (16/48/128), with a minimum per-pixel width and occlusion. See FEIXES-0.9.md.
- `Light`: visual point light, segment light (or following a beam), disc or ring light on the ground, with flicker; one `lights` pass before the effects and the atmosphere (8/24/64), with normals from depth and the game's fog. It does not change the game's light level. See LUZ-0.9.md.
- `calamidade_fx.glsl` version 2 (11 new functions, 106 cases in WebGL2) and `scripts/previa_passes.cjs` (preview of the passes without the game).
- F7 and CSV with HERO, beams and lights.
- vfx-sample 1.6.0: pillar, laser, web, campfire, light wave and hero recipes; a brief light on the Tidal Signal impact.

#### 0.10.0 — integration with other mods

- Per-instance orientation: `Placement` (position or anchor, yaw, pitch, `facing`, `arrivingFrom`, `shifted`, `followingBody`) and `Effects.start`/`follow` with orientation; center points, `Point.facing`, track offsets and the anchor offset turn with the instance; the yaw can follow the anchor's body. Packet `event_v2`. See INTEGRACAO-0.10.md.
- Sources (`EffectSource`: player, mob, block, script), per-source limits and slots reserved for players in the server config; cooldown per source and effect; F7 and `/calamidade status` by source kind.
- `EffectTriggers`: item triggers (use, attack, cooldown, durability), block entity triggers (PERIODIC, REDSTONE, PROXIMITY, end on break or unload) and entity triggers (body or target), with common API only; guide to linking GeckoLib keyframes.
- Consumption as a library without Maven: a `build.gradle` template (GitHub release with SHA-256) and `examples/consumidor`, checked by the build; checked with NeoForge 21.1.265.
- vfx-sample 1.7.0: oriented fan, staff, redstone and periodic pillars, zombie with a beam.

#### 0.11.0 — Terrain API

- Excavation shapes (`TerrainShape`: sphere, crater with a profile, trench, cylinder, union and subtraction) with a rough edge from deterministic noise seeded by the instance, turned by the `Placement`. See TERRENO-0.11.md.
- Burnt palette by bands (`TerrainPalette`: floor, wall, rim) in a shell that seals fluids and burns plants; real fill at the center (`Fill`) and `.nbt` structures turned by 90°.
- Pure plan on a worker thread (without reading the world) and commit at the Timeline marker, writing straight into the chunk sections with a blocks-per-tick budget, without drops, neighbours or physics; resend per section at the end of each batch. Step 0 decision: RimuLib's `CarveApi` is not used (column-only cuts, shared time budget, no undo).
- Safety in the server config (on and off, volume, blocks per tick, dimensions, mobGriefing, BlockEntity only with an explicit option, tag `terrain_protected`), cancellable `TerrainEditEvent` and `/calamidade terrain undo|list` with a compact snapshot.
- Client: `terrain` pass with the heat (embers, cracks, smoke, heat shimmer, glowing strip in trenches) computed from the same analytic shape and seed, cooling lights, spherical stand-ins and cached structure meshes; new channel `terrain_v1`.
- vfx-sample 1.8.0: lightning that opens a trench, meteor that becomes real blocks, simple crater and a tower that falls and stays.

#### 0.11.1 — Terrain API compatibility

- Land protection through NeoForge's explosion events (`Start` and `Detonate` with a synthetic explosion), world border, spawn protection and the player's game mode; config `terrainExplosionEvent` and `terrainSpawnProtection`.
- Outer shell: shape and neighbour updates and fluid ticks on the blocks just outside the edit (commit and undo), without cascade; block entity data resent to the client.
- Compatible with ScalableLux (fix), C2ME, Sodium, Embeddium and Distant Horizons; Moonrise does not start with RimuLib 1.3.0.
- In-game tests in the repository: `./gradlew testGame` (`testeJogo`; dedicated server, 51 checks then, with restart) and `xvfb-run ./gradlew testClient` (`testeCliente`; 10 checks). See TERRENO-0.11.md, section "Compatibilidade (0.11.1)".

#### 0.11.2 — measured profiles, automatic quality and the Atlas in the world

- Cost measurement per effect and per pass in the game itself (`/calamidade_client debug measure`, test profile UNLIMITED, `bench <n> mix`), in software and on the author's RTX 4060; new profiles (LOW unchanged, BALANCED 8, HIGH 16, ULTRA 32 drawn) with caps in the client config.
- Automatic quality AUTO (default): frame p95, hysteresis, never during a HERO effect; F8 forces a profile, F7 shows the reason.
- Star Atlas rebuilt as panels standing in the world (engineering adapted from RespectCraft's holographic menu), astrolabe look, tabs for abilities, quality, accessibility, terrain and diagnostics. See ATLAS-0.11.2.md.
- New in-game tests: `testMeasure` (`testeMedicao`) and `testAtlas` (`testeAtlas`).

#### 0.12.0 — Sky & World Events

- **Sky API:** sky layers by direction (black hole with gravitational lensing that bends the sky and distant terrain, portal to another galaxy, eclipse, rift, giant celestial body with phases and rings, aurora and distant lightning), procedural, with parameters by track; one engine `sky` pass, first of the frame, outside the budget, 2/4/6/8 layers per profile. The game's sun and moon are hidden by subtracting the same texture. See CEU-0.12.md.
- **Global events (`WorldEvents`):** scopes AREA, DIMENSION and SERVER, late join in the right phase (login, dimension change, respawn), optional persistence, a limit with priorities, `/calamidade world`.
- **Per-dimension sky (`SkyProfiles`):** named states with smooth transitions, synchronized and saved in the world; `ProfileSkyEffects` so the engine owns the whole sky of its own dimension.
- Example 1.9.0: recipes 22 to 26 (black hole, portal, giant moon, global eclipse, test dimension).

### Pending measurements

The tools from 0.5.0 exist to close these items. The procedure is in TESTE-REAL.md.

- **0.16.6 Advanced Terrain:** physical-GPU look and cost of the progressive front (band, delayed cooling, front
  lights) and artistic approval of `/vfxsample terrain hero`; two clients watching a paused and resumed front on a
  dedicated server; `stress 16` and `colossal` (with `terrainMaxVolume` raised) MSPT on the maintainer's machine; real
  protection mods with progressive fronts.

- **0.16.5 Advanced Beam & Trail:** physical-GPU cost of path rows (the per-pixel polyline loop behind the bounding
  sphere) at the HIGH and ULTRA caps and of `/vfxsample beam stress 16`; artistic approval of the laboratory and the
  HERO Convergence Lance; beams and trails with Iris/Oculus shaderpacks; two clients watching a caster-following whip.

- **0.16.4 Material & Emission:** in-game run of `/vfxsample material` (all demos, day and night, LOW/BALANCED/AUTO),
  physical GPU cost of materials and of the `stress 16` scene, artistic approval of the hero, bloom screen composition
  over bright scenes, shaderpacks (Gradle rebuild and the software-rendered in-game run are done).

- Absolute cost per effect and per pass on the RTX 4060 with VSync off (the 0.11.2 measurement was capped at 144 Hz) and on integrated graphics (LOW profile); AUTO going up on a physical GPU.
- Synchronization between two clients on a dedicated server: observer, late join, leaving and returning to range, dimension change.
- The pipeline in Fast, Fancy, Fabulous and with rendering mods (Sodium/Embeddium, Iris/Oculus).
- Look of the beams and the light on a physical GPU (day, night, underwater) and cost of the `beams` and `lights` passes at the HIGH cap.
- Triggers and per-source limits with two players on a dedicated server (TESTE-REAL.md, part 5) and RespectCraft running the Finisher Engine with Calamidade effects.
- Terrain API with real protection mods (FTB Chunks, Open Parties and Claims, GriefDefender), with real players in spawn protection and adventure mode, Distant Horizons LOD on a server without DH and the cost of the rebuild on a physical GPU (TESTE-REAL.md, parts 6 and 7).
- **0.16.1 Emission (hotfix part A):** physical GPU cost of emissive trails and the selective bloom (llvmpipe shows ~4.5× the frame time of plain trails for 64 blooming trails), final artistic approval of the Emission Laboratory, an optional scissor of the bloom composite to the glowing region; part B (celestial body removal and replacement) is implemented, see below.
- **0.16.2 hotfix B motion:** sky layers (`Sky.*`) and celestial replacements as motion children; physical-GPU capture of the orbit demo.
- **0.16.2 Sky refinement:** artistic approval of the Celestial Garden on a physical GPU; shaderpack validation of ordered replacements and image emission.
- **0.16.1 Celestial (hotfix part B):** validation with an Iris/Oculus shaderpack and with third-party sky mods; physical GPU captures of the Celestial Laboratory; artistic approval of the demonstration textures.
- **0.16.0 Trail & Ribbon API:** physical GPU benchmark of the trail budgets (procedure in [TRAILS-0.16.md](TRAILS-0.16.md#physical-gpu-procedure-rtx-4060)); trails with Sodium/Iris and Fabulous graphics; two clients watching the same weapon trail on a dedicated server.
- **0.15.0 Light Engine:** formal benchmarks of the phase 5 budgets (LOW 32/24, BALANCED 80/60, HIGH 176/132, ULTRA 192/192) on physical GPUs, including integrated graphics. Manual testing on an RTX 4060 was satisfactory; no formal numbers were submitted.

### Next versions

#### 0.13 — Bosses

Implemented on branch `claude/bosses-0.13` (based on 0.12.0, without 0.14); **published** (release v0.13.0, commit `2c90f60`). Chapter: [BOSSES-0.13.md](BOSSES-0.13.md).

- **Boss API** (`Boss`, `Bosses`): a controller attached to an addon entity; phases, transitions by time, health, signal, damage, death and predicate, sequences through the Timeline, enter, exit and sustain effects, periodic actions, a global event per phase, optional invulnerability, persistence on the entity, `maxPerBoss` and `bossMaxActive`, `/calamidade boss`.
- **Points attached to bones** (`RigAnchors`, `Point.socket`, `Point.socketAim`, `Effects.anchorSocket`, `AnchorCapture`): pose captured in the addon's renderer (vanilla, GeckoLib or other), providers, static anchors and fallback, without Calamidade depending on GeckoLib; visual on the client, static approximation on the server.
- **BossBar:** vanilla bar plus client styles (`BossBars`), a segmented bar with the phase name, damage ghost and flash; accessibility of size, contrast, labels and "force vanilla"; channel `boss_v1`.
- Example boss: the Eclipse Sentinel (recipe 27), which triggers the 0.12 eclipse in an area in the final phase.

#### 0.14 — Custom Sky (release candidate v0.14.0, integrated on top of 0.13.0; not published)

Phases 0 to 4 implemented on branch `claude/ceu-personalizado` and integrated with the 0.13 Boss Engine in `claude/integracao-0.13-0.14-u8nraa`. **Included:** Backdrop (cubemap, panorama, gradient), procedural stars, constellations and nebulae, images, flipbooks and impostors, `customSkies`. **Deferred** (no version set, or 0.15 where noted): procedural dome, nebulae and backgrounds from animated PNGs, sky profiles in datapack JSON, layers drawn at night over the sun, own clouds, a sky recipe in the vfx-sample. **Not tested:** physical GPU, two real players, shaderpacks and alternative renderers.

An **additive-only** expansion of the Sky API: the seven procedural phenomena of 0.12 stay as they are, and nothing new appears unless an addon asks for it. Architecture and checks: [CEU-PERSONALIZADO.md](CEU-PERSONALIZADO.md).

**Delivered in 0.14.0** (candidate):

- **Backdrop:** 3 × 2 cubemap, equirectangular panorama and gradient, partial or complete replacement, the game's sun and moon redrawn on request (phase 2).
- **Procedural stars, constellations and nebulae:** seeded field, manual catalog with constellations, `SkyBlend` composition NORMAL, LUMINOUS and COVER, `SkyDarkening` (phase 3).
- **Images in the sky, flipbooks and impostors:** `SkyImage`, `SkyImpostor`, `layer(FRONT)`, `SkyTextures` cache with a per-profile budget, tool `gerar_impostor.cjs` (phase 4).
- Client config `customSkies`; integration with the 0.13 Boss Engine without a network change.

**Deferred (not in 0.14.0; no version set, under "After 0.14"):** procedural Backdrop dome; nebulae, galaxies and backgrounds from animated PNGs (beyond the `SkyImage` flipbooks); sky profiles in datapack JSON; layers drawn at night over the sun; own clouds; a sky recipe in the vfx-sample; limits set by measurement on a physical GPU.

**Approved proposal (history, before implementation):**

- **Backdrop:** sky background from a 6-face cubemap, an equirectangular panorama, a gradient or a procedural dome; partial replacement (with transparency) or complete (covering the game's sky and redrawing only what the addon asks: gradient, sun, moon, stars); in own dimensions, `ProfileSkyEffects` stays the owner of the whole sky.
- **Stars:** a procedural seeded field (density, sizes, colors, twinkle, galactic band) and a manual catalog with constellations, in few draw calls. **Done in phase 3** (with procedural nebulae and the hybrid per-object composition: `SkyBlend` NORMAL, LUMINOUS and COVER).
- **Nebulae and galaxies:** procedural and from PNG; animated backgrounds.
- **Images in the sky and impostors:** PNG with transparency, angular size, rotation, color, brightness, by Timeline track; sprite sheets, flipbooks, several angles. **Done in phase 4** (`SkyImage`, `SkyImpostor`, `layer(FRONT)`, `SkyTextures` cache with a per-profile budget, tool `gerar_impostor.cjs`; real 3D models stay in 0.15).
- Items in this list that came from "After 0.13": **sky profiles in datapack JSON** (codec, `/reload`, sending the whole profile), **layers also drawn at night over the sun** and **own clouds** — all three deferred, not delivered in 0.14.0.
- Limits and costs set by measurement (no limit of the proposal is final without a benchmark).

#### 0.15.0 experimental — Light Engine (branch `claude/great-pascal-pq0xtj`, not published)

A focus request before Sky Objects: Light Cookies (own images as light patterns), spotlight, planar projector, attenuation curves, `ADD`/`SOFT`/`SUBTRACT` composition, color ramps and distance gradients in the same single pass; a fix of the instance life cycle (owner, orphan watchdog, `live_v1` reconciliation, `fx` commands). Chapter: [LUZ-0.15.md](LUZ-0.15.md). **Deferred:** cookies on point lights (cubemap) and on segments, real occlusion/shadows, materials. The numbering of the proposal below moves to the next version when the Light Engine is published.

- Phase 2: EMISSIVE and OVERRIDE, sharpness and high-resolution cookies.
- Phase 3: adaptive light budgets, light priorities, tiled lighting, adaptive cookie resolution.
- Phase 4: coverage first (independent light lane, engine lights pass, spatial spread, density admission, temporal hysteresis, AUTO relief), the coverage lab in vfx-sample 1.14.0.
- **Phase 5:** final budgets LOW 32/24, BALANCED 80/60, HIGH 176/132, ULTRA 192/192 (lights/cookies; requested defaults after manual RTX 4060 testing, not validated performance targets); the "Reduced Visual Quality" notice for LOW; English as the canonical language (commands, Gradle tasks, interface strings, AI instructions, entry-point docs), with Portuguese aliases kept; rebranding preparation ([REBRANDING.md](REBRANDING.md)); vfx-sample 1.14.1.

#### Combat VFX (accepted roadmap)

The next major expansion of the engine, in five phases. VFX Sample demonstrates capabilities; it is not an artistic
template. Each phase reuses the previous ones' infrastructure instead of adding parallel systems.

1. **Trail & Ribbon API — 0.16.0 experimental, implemented** (branch `claude/elegant-davinci-pe8a54`, not published).
   Motion trails, swept weapon trails from rig sockets, procedural blades and ribbons; world-space bounded history;
   batched world geometry; Timeline emission, decay and clears; coverage-first trail budget; F7 page 4; Trail
   Laboratory (vfx-sample 1.15.0). Chapter: [TRAILS-0.16.md](TRAILS-0.16.md).
   **0.16.1 hotfixes** (same branch): part A, the shared **Emission** composition ([EMISSION-0.16.1.md](EMISSION-0.16.1.md));
   part B, the **Celestial** overrides of the vanilla sun and moon at their own draw ([CELESTIAL-0.16.1.md](CELESTIAL-0.16.1.md),
   Celestial Laboratory in vfx-sample 1.15.2). Not a Combat VFX phase.
2. **Decal & Surface FX API — 0.16.7 experimental, implemented** (awaiting manual approval): projected surface
   decals with procedural patterns and addon textures, reveal, cooling and bounded aftermath, composed in the terrain
   surface pass ([DECALS-0.16.7.md](DECALS-0.16.7.md)).
3. **Impact & Distortion API - 0.16.3 experimental, implemented and manually approved** (completed ahead of decals). Original compositor, additive ImpactFrame, Distortion and ScreenRegion; shared bounded post pass; lab and limitations in [IMPACT-0.16.3.md](IMPACT-0.16.3.md).
   **0.16.4 Material & Emission** (not a numbered phase): procedural energy materials, emission rim/heat/detail,
   world-space primitives in the trail lane, light source radius and highlights, oscillator tracks
   ([MATERIAL-0.16.4.md](MATERIAL-0.16.4.md)). It also delivers the "material hook" deferred from phase 1.
4. **Particle Engine — 0.16.8 experimental, implemented** (awaiting manual approval): native pooled particles with
   analytic and bounded integrated paths, emitters on points, shapes, beams and terrain fronts, timeline emission,
   advanced looks through primitives and materials, per-profile budgets, explicit end policy, batched in the trail lane
   ([PARTICLES-0.16.8.md](PARTICLES-0.16.8.md)).
5. **Advanced Beam API — 0.16.5 Advanced Beam & Trail, implemented** (experimental, awaiting manual approval):
   segmented, spline and bowed beam paths through dynamic points and rig sockets, helix, oscillation, jitter, taper,
   strands, branches, endpoint flares and caps, retraction, lights along curved paths, trail strands, cross-sections
   and caps ([BEAM-0.16.5.md](BEAM-0.16.5.md)). Textured beams use the 0.16.4 materials; a texture sampler on beams
   stays deferred (see the chapter's limitations).
   **0.16.6 Advanced Terrain** (not a numbered phase, implemented, experimental, awaiting manual approval): section-
   classified planner fast path, progressive terrain jobs synchronized with visuals, chunk tickets, overlap queue,
   diagnostics ([TERRAIN-0.16.6.md](TERRAIN-0.16.6.md)).

Shared infrastructure identified in phase 1 (dynamic geometry batches, texture runs, `Trail.Curve`, coverage-first
budgets with hysteresis, end-of-instance classification, F7 pages) is extracted only when the next phase needs it.

#### Rebranding (name not chosen)

The project will be renamed. Phase 5 mapped presentation and technical identity and documented a safe presentation-only procedure and the migration a full technical rename would need ([REBRANDING.md](REBRANDING.md)). No identifier has been changed.

#### 0.15 — Sky Objects & Cinematics (approved proposal)

- **Real 3D Blockbench models:** main format Bedrock `.geo.json` with a documented subset of animation, validated against real exports; Java alternatives (`ModelPart`), block OBJ/JSON and external renderers (no GeckoLib dependency).
- **Sky Space, World Space and Entity Space** chosen by the addon; optional LOD (billboard → impostor → model), mesh cache.
- **Sky ↔ world transitions and cinematic portals** coordinated by the existing Timeline; CPU or GPU clipping chosen by measurement; continuity guaranteed only near the reference point.
- **Optional integration with entities** (the addon handles AI, health, damage and spawning), without duplicating the 0.13 Boss API.
- Items in this list that came from "After 0.13" and from "API evolution": **lenses that bend addon beams and effects** and **static mesh cache and adaptive LOD**.

#### After 0.14

Deferred from 0.14 (planned for it, not delivered in 0.14.0; version to be set):

- Sky profiles in datapack JSON (codec, `/reload`, sending the whole profile).
- Layers also drawn at night over the sun; own clouds.
- Procedural Backdrop dome; nebulae, galaxies and backgrounds from animated PNGs.
- A custom sky recipe in the vfx-sample; memory and upload limits measured on a physical GPU.

#### After 0.13

- Sky profiles in datapack JSON → planned for 0.14, deferred (see "After 0.14").
- Sky API: layers also drawn at night over the sun and own clouds → planned for 0.14, deferred; ~~lenses that bend addon beams and effects~~ → 0.15.
- Trail API (trails and marks): ribbons with a position history for entities, projectiles and beam tips; marks that stay on the ground for a while.
- Cinematic titles and HUD synchronized to the Timeline.
- ~~Beam branching (lightning that splits) and curved beams~~ → done in 0.16.5 (`BeamPath`).
- Simple shadows for Light (depth occlusion toward the source).
- Terrain API: chained edits by track (a tear that grows over several ticks along with the lightning) and palettes by biome.

#### API evolution, no version set

- Ability parameters through data files.
- Sequence editor and cost prediction.
- Synchronized audio track and poses tied to the Timeline phases.
- Per-instance data sent by the server to the client (for example, a target list, the strength of a blow) for the client hooks.
- Orientation following the look (head yaw and pitch) besides the body.
- Optional smooth transition (crossfade) on release, for loops whose edges do not match.
- ~~Static mesh cache and adaptive LOD to frame time~~ → 0.15 (Sky Objects).
