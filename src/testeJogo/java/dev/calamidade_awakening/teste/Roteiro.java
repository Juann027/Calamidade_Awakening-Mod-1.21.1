package dev.calamidade_awakening.teste;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.config.ServerConfig;
import dev.calamidade_awakening.terrain.TerrainWorks;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Roteiro do teste em jogo (0.11.1), numa thread própria: o mundo só é lido e escrito dentro de {@link #no}, na thread
 * do servidor. Mundo plano de {@code prepararTesteJogo}: bedrock em y = -64, pedra até -4, terra até -1, grama em y = 0.
 * Cada cenário usa uma região própria, longe das outras (a luz não alcança 64 blocos). Relatório:
 * {@code calamidade-teste.txt} na pasta do jogo, uma linha PASS/FAIL por verificação.
 */
final class Roteiro implements Runnable {
    private static final Path RELATORIO = Path.of("calamidade-teste.txt");
    private static final Path REINICIO = Path.of("reinicio.txt");
    private static final int COMMITS = 2, REFUSED = 5;
    /** Os quatro mapas de altura de um chunk FULL (os _WG só existem durante a geração). */
    private static final Heightmap.Types[] MAPAS = {Heightmap.Types.WORLD_SURFACE, Heightmap.Types.OCEAN_FLOOR,
        Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES};

    private final MinecraftServer server;
    private final String fase;
    private int passou, falhou;

    Roteiro(MinecraftServer server, String fase) {
        this.server = server;
        this.fase = fase;
    }

    @Override
    public void run() {
        try {
            if (fase.equals("cenarios")) {
                escrever("# Calamidade_Awakening: teste em jogo da Terrain API, " + java.time.LocalDateTime.now(), false);
                cenarios();
                escrever("FIM cenarios", true);
            } else {
                reinicio();
                escrever("FIM reinicio", true);
            }
        } catch (Throwable failure) {
            check("roteiro sem exceção", false, failure.toString());
            failure.printStackTrace();
        } finally {
            System.out.println("[TESTE] " + fase + ": " + passou + " passaram, " + falhou + " falharam");
            server.halt(false);
        }
    }

    // ------------------------------------------------------------------------------------------------ fase 1

    private void cenarios() throws Exception {
        aguardar(() -> server.overworld() != null, 200);
        ticks(20);
        protecaoPorListener();
        inicioCancelado();
        eventoDesligado();
        bordaDoMundo();
        protecaoDeSpawn();
        luzMapasContadoresEDesfazer();
        pontosDeInteresse();
        cascaExterna();
        custoDaCratera();
        advancedTerrain();
        soChunksFull();
        eventosGlobais();
        chefes();
        prepararReinicio();
    }

    // ------------------------------------------------------------------------------------------------ 0.12.0

    private static final Path EVENTOS = Path.of("eventos.txt");

    /**
     * Eventos globais e céu por dimensão no servidor dedicado (0.12.0): início, duplicado, limite com prioridades, cues
     * no laço, release que entra na saída, comando, perfil do End; deixa um evento persistente e um não persistente
     * rodando e grava a idade e o estado esperados para a fase 2.
     */
    private void eventosGlobais() throws Exception {
        var opcoes = dev.calamidade_awakening.api.v1.WorldEvents.Options.defaults();
        var server = this.server;
        boolean iniciou = no(() -> dev.calamidade_awakening.api.v1.WorldEvents.start(CalamidadeTeste.GLOBAL,
            dev.calamidade_awakening.api.v1.WorldEvents.Scope.SERVER, server.overworld(), opcoes.persistent(true).priority(70)).isPresent());
        boolean duplicado = no(() -> dev.calamidade_awakening.api.v1.WorldEvents.start(CalamidadeTeste.GLOBAL,
            dev.calamidade_awakening.api.v1.WorldEvents.Scope.SERVER, server.overworld(), opcoes).isEmpty());
        check("evento global: começa (SERVER, persistente) e um segundo do mesmo efeito é recusado", iniciou && duplicado, "");
        // Limite padrão 4: GLOBAL (70) + A (10) + B (20) + C (30); D (5) é recusado; E (40) troca A (a menor prioridade).
        var curtos = CalamidadeTeste.CURTOS;
        int[] prioridades = {10, 20, 30};
        boolean tres = true;
        for (int i = 0; i < 3; i++) {
            int p = prioridades[i];
            var id = curtos[i];
            tres &= no(() -> dev.calamidade_awakening.api.v1.WorldEvents.start(id, dev.calamidade_awakening.api.v1.WorldEvents.Scope.DIMENSION,
                server.overworld(), opcoes.priority(p)).isPresent());
        }
        boolean recusado = no(() -> dev.calamidade_awakening.api.v1.WorldEvents.start(curtos[3],
            dev.calamidade_awakening.api.v1.WorldEvents.Scope.SERVER, server.overworld(), opcoes.priority(5)).isEmpty());
        boolean trocou = no(() -> dev.calamidade_awakening.api.v1.WorldEvents.start(curtos[4],
            dev.calamidade_awakening.api.v1.WorldEvents.Scope.SERVER, server.overworld(), opcoes.priority(40)).isPresent());
        boolean saiuA = no(() -> dev.calamidade_awakening.api.v1.WorldEvents.get(server, curtos[0]).isEmpty());
        int ativos = no(() -> dev.calamidade_awakening.api.v1.WorldEvents.active(server).size());
        check("limite de 4 eventos: prioridade menor recusada, maior troca a de menor prioridade", tres && recusado && trocou
            && saiuA && ativos == 4, "ativos " + ativos + ", recusado " + recusado + ", trocou " + trocou + ", saiu A " + saiuA);
        // Cue dentro do laço: roda a cada volta (laço de 150 ticks).
        CalamidadeTeste.CUES_GLOBAIS.set(0);
        ticks(360);
        int voltas = CalamidadeTeste.CUES_GLOBAIS.get();
        long idade = no(() -> dev.calamidade_awakening.world.WorldEventServer.ageOf(CalamidadeTeste.GLOBAL));
        check("laço até o release: o evento não acaba sozinho e o cue roda a cada volta", idade >= 360 && voltas >= 2,
            "idade " + idade + ", voltas " + voltas);
        // Comando /calamidade world list e release de um evento sem laço (recusado) e com laço (curto E não tem laço).
        var saida = new java.util.ArrayList<String>();
        no(() -> {
            var fonte = server.createCommandSourceStack().withSource(new net.minecraft.commands.CommandSource() {
                public void sendSystemMessage(net.minecraft.network.chat.Component c) { saida.add(c.getString()); }
                public boolean acceptsSuccess() { return true; }
                public boolean acceptsFailure() { return true; }
                public boolean shouldInformAdmins() { return false; }
            }).withPermission(4);
            server.getCommands().performPrefixedCommand(fonte, "calamidade world list");
            server.getCommands().performPrefixedCommand(fonte, "calamidade world stop " + curtos[1]);
        });
        boolean listou = saida.stream().anyMatch(l -> l.contains(CalamidadeTeste.GLOBAL.toString()) && l.contains("SERVER") && l.contains("loop"));
        boolean parou = no(() -> dev.calamidade_awakening.api.v1.WorldEvents.get(server, curtos[1]).isEmpty());
        check("/calamidade world list mostra o evento no laço e stop <id> encerra", listou && parou, String.join(" | ", saida));
        // Perfil do End: estado inicial e troca.
        String antes = no(() -> dev.calamidade_awakening.api.v1.SkyProfiles.state(server, CalamidadeTeste.END).orElse("?"));
        boolean trocouCeu = no(() -> dev.calamidade_awakening.api.v1.SkyProfiles.setState(server, CalamidadeTeste.END, "b", 40));
        String depois = no(() -> dev.calamidade_awakening.api.v1.SkyProfiles.state(server, CalamidadeTeste.END).orElse("?"));
        check("céu do End: começa em \"a\" e vai para \"b\"", antes.equals("a") && trocouCeu && depois.equals("b"), antes + " → " + depois);
        // Para a fase 2: o persistente continua; o curto C (não persistente) deve sumir no reinício.
        no(() -> server.overworld().getDataStorage().save());
        long tempo = no(() -> server.overworld().getGameTime());
        Files.write(EVENTOS, List.of(Long.toString(idade), Long.toString(tempo)), StandardCharsets.UTF_8);
        check("eventos: idade " + idade + " gravada para o reinício", true, "");
    }

    private void eventosGlobaisReinicio() throws Exception {
        ticks(20);
        List<String> linhas = Files.readAllLines(EVENTOS, StandardCharsets.UTF_8);
        long idadeAntes = Long.parseLong(linhas.get(0));
        long idade = no(() -> dev.calamidade_awakening.world.WorldEventServer.ageOf(CalamidadeTeste.GLOBAL));
        boolean curtoSumiu = no(() -> dev.calamidade_awakening.api.v1.WorldEvents.get(server, CalamidadeTeste.CURTOS[2]).isEmpty());
        check("reinício: evento persistente retomado na fase (idade continua de onde parou)", idade >= idadeAntes && idade < idadeAntes + 2000,
            "antes " + idadeAntes + ", agora " + idade);
        check("reinício: evento não persistente acabou com o servidor", curtoSumiu, "");
        String ceu = no(() -> dev.calamidade_awakening.api.v1.SkyProfiles.state(server, CalamidadeTeste.END).orElse("?"));
        check("reinício: céu do End continua em \"b\"", ceu.equals("b"), ceu);
        boolean liberou = no(() -> dev.calamidade_awakening.api.v1.WorldEvents.get(server, CalamidadeTeste.GLOBAL)
            .map(dev.calamidade_awakening.api.v1.WorldEvents.Handle::release).orElse(false));
        // aguardar já avalia a condição na thread do servidor.
        boolean acabou = aguardar(() -> dev.calamidade_awakening.api.v1.WorldEvents.get(server, CalamidadeTeste.GLOBAL).isEmpty(), 200);
        check("reinício: release depois de retomar toca a saída e encerra (100 ticks)", liberou && acabou, liberou + " / " + acabou);
    }

    /** Etapa 1: um listener que só conhece o ExplosionEvent protege x >= cx; a cratera para exatamente ali. */
    private void protecaoPorListener() throws Exception {
        int cx = 1000, cz = 0;
        carregar(cx, cz, 24);
        BoundingBox caixa = caixa(cx, cz);
        BlockState[] antes = ler(caixa);
        CalamidadeTeste.Protecao.limpar();
        CalamidadeTeste.Protecao.area = new BoundingBox(cx, -64, cz - 64, cx + 64, 320, cz + 64);
        commit(CalamidadeTeste.CRATERA, cx, cz);
        BlockState[] depois = ler(caixa);
        int[] lados = mudancasPorLado(caixa, antes, depois, cx);
        check("proteção: ExplosionEvent.Start e Detonate disparados uma vez",
            CalamidadeTeste.Protecao.inicios == 1 && CalamidadeTeste.Protecao.detonacoes == 1,
            "Start " + CalamidadeTeste.Protecao.inicios + ", Detonate " + CalamidadeTeste.Protecao.detonacoes);
        check("proteção: explosão sintética com as posições do plano",
            CalamidadeTeste.Protecao.oferecidas > 300 && CalamidadeTeste.Protecao.fonteNula && CalamidadeTeste.Protecao.raio > 6,
            CalamidadeTeste.Protecao.oferecidas + " posições, raio " + CalamidadeTeste.Protecao.raio + ", fonte nula (SCRIPT) "
                + CalamidadeTeste.Protecao.fonteNula + ", retiradas pelo listener " + CalamidadeTeste.Protecao.retiradas);
        check("proteção: nada mudou dentro da área protegida (x >= " + cx + ")", lados[1] == 0, lados[1] + " posições mudaram");
        check("proteção: a cratera abriu fora da área", lados[0] > 100, lados[0] + " posições mudaram fora");
        boolean borda = no(() -> server.overworld().getBlockState(new BlockPos(cx - 1, 0, cz)).isAir()
            && server.overworld().getBlockState(new BlockPos(cx, 0, cz)).is(Blocks.GRASS_BLOCK));
        check("proteção: a cratera para na borda (x = " + (cx - 1) + " cavado, x = " + cx + " intacto)", borda, relatorio());
        check("proteção: relatório conta as posições guardadas pelo listener", numero("(\\d+) explosion listeners") > 0, relatorio());
        int itens = no(() -> server.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(cx - 20, -20, cz - 20, cx + 20, 20, cz + 20)).size());
        check("proteção: a explosão sintética não explode (sem itens soltos)", itens == 0, itens + " itens");
        CalamidadeTeste.Protecao.limpar();
    }

    /** Etapa 1: ExplosionEvent.Start cancelado recusa a edição inteira. */
    private void inicioCancelado() throws Exception {
        int cx = 1200, cz = 0;
        carregar(cx, cz, 24);
        BoundingBox caixa = caixa(cx, cz);
        BlockState[] antes = ler(caixa);
        CalamidadeTeste.Protecao.limpar();
        CalamidadeTeste.Protecao.cancelarInicio = true;
        int recusas = contador(REFUSED + TerrainWorks.Reason.EXPLOSION.ordinal());
        iniciar(CalamidadeTeste.CRATERA, cx, cz);
        boolean recusada = aguardar(() -> contador(REFUSED + TerrainWorks.Reason.EXPLOSION.ordinal()) > recusas, 100);
        ticks(20);
        check("Start cancelado: edição recusada (motivo EXPLOSION)", recusada, "recusas " + recusas);
        check("Start cancelado: nenhum bloco mudou", diferencas(antes, ler(caixa)) == 0, "");
        CalamidadeTeste.Protecao.limpar();
    }

    /** Etapa 1: terrainExplosionEvent = false pula os eventos de explosão (o listener não vê nada). */
    private void eventoDesligado() throws Exception {
        int cx = 1300, cz = 0;
        carregar(cx, cz, 24);
        BoundingBox caixa = caixa(cx, cz);
        BlockState[] antes = ler(caixa);
        CalamidadeTeste.Protecao.limpar();
        CalamidadeTeste.Protecao.area = new BoundingBox(cx, -64, cz - 64, cx + 64, 320, cz + 64);
        configurar("TERRAIN_EXPLOSION_EVENT", false);
        try {
            commit(CalamidadeTeste.CRATERA, cx, cz);
        } finally {
            configurar("TERRAIN_EXPLOSION_EVENT", true);
        }
        int[] lados = mudancasPorLado(caixa, antes, ler(caixa), cx);
        check("evento desligado: listener não chamado", CalamidadeTeste.Protecao.detonacoes == 0 && CalamidadeTeste.Protecao.inicios == 0,
            "Detonate " + CalamidadeTeste.Protecao.detonacoes);
        check("evento desligado: cratera inteira (inclusive x >= " + cx + ")", lados[0] > 100 && lados[1] > 100,
            lados[0] + " / " + lados[1]);
        CalamidadeTeste.Protecao.limpar();
    }

    /** Etapa 1: nada muda fora da borda do mundo. */
    private void bordaDoMundo() throws Exception {
        int cx = 1400, cz = 0;
        carregar(cx, cz, 24);
        BoundingBox caixa = caixa(cx, cz);
        BlockState[] antes = ler(caixa);
        no(() -> { server.overworld().getWorldBorder().setCenter(cx - 50, cz); server.overworld().getWorldBorder().setSize(100); });
        try {
            commit(CalamidadeTeste.CRATERA, cx, cz);
        } finally {
            no(() -> { server.overworld().getWorldBorder().setCenter(0, 0); server.overworld().getWorldBorder().setSize(5.9999968E7); });
        }
        int[] lados = mudancasPorLado(caixa, antes, ler(caixa), cx);
        check("borda do mundo: nada mudou fora (x >= " + cx + ")", lados[1] == 0, lados[1] + " posições mudaram fora");
        check("borda do mundo: a cratera abriu dentro", lados[0] > 100, lados[0] + "");
    }

    /** Etapa 1: proteção de spawn do servidor dedicado (spawn-protection = 16, um operador em ops.json). */
    private void protecaoDeSpawn() throws Exception {
        BlockPos spawn = no(() -> server.overworld().getSharedSpawnPos());
        int raio = no(server::getSpawnProtectionRadius);
        int cx = spawn.getX() + raio, cz = spawn.getZ();
        carregar(cx, cz, 24);
        BoundingBox caixa = caixa(cx, cz);
        BlockState[] antes = ler(caixa);
        commit(CalamidadeTeste.CRATERA, cx, cz);
        int[] lados = mudancasPorLado(caixa, antes, ler(caixa), cx + 1);
        check("spawn: servidor dedicado com proteção " + raio + " em " + spawn.toShortString(), raio == 16 && server.isDedicatedServer(), "");
        check("spawn: nada mudou na área protegida (x <= " + cx + ")", lados[0] == 0, lados[0] + " posições mudaram");
        check("spawn: a cratera abriu fora da área (x > " + cx + ")", lados[1] > 100, lados[1] + "");
    }

    /**
     * Etapas 2 e 3: a mesma cratera (com casca e glowstone) feita pela Terrain API em A e copiada bloco a bloco com
     * {@code setBlock} (o caminho do /fill, sem atualizações de forma) em B, 64 blocos ao sul. Luz do céu e dos blocos,
     * brilho de dia e de noite, mapas de altura e contadores das seções têm de ser iguais; depois o desfazer devolve
     * blocos, luz e mapas de altura de antes.
     */
    private void luzMapasContadoresEDesfazer() throws Exception {
        int cx = 2000, cz = 0, bz = cz + 64;
        carregar(cx, cz, 32);
        carregar(cx, bz, 32);
        BoundingBox caixa = caixa(cx, cz);
        BoundingBox luz = new BoundingBox(cx - 18, -12, cz - 18, cx + 18, 18, cz + 18);
        assentarLuz();
        BlockState[] antes = ler(caixa);
        int[] luzAntes = luz(luz, 0);
        int[] alturaAntes = alturas(luz, 0);
        commit(CalamidadeTeste.LUZ, cx, cz);
        BlockState[] depois = ler(caixa);
        int copiados = no(() -> {
            ServerLevel level = server.overworld();
            int n = 0, i = 0;
            for (BlockPos pos : BlockPos.betweenClosed(caixa.minX(), caixa.minY(), caixa.minZ(), caixa.maxX(), caixa.maxY(), caixa.maxZ())) {
                if (depois[i] != antes[i]) {
                    level.setBlock(pos.offset(0, 0, 64), depois[i], Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    n++;
                }
                i++;
            }
            return n;
        });
        assentarLuz();
        int[] luzA = luz(luz, 0), luzB = luz(luz, 64);
        check("luz: cratera de " + copiados + " blocos, luz do céu e dos blocos igual à do caminho do /fill",
            diferencas(luzA, luzB) == 0, diferencas(luzA, luzB) + " valores diferentes; " + primeiraDiferenca(luz, luzA, luzB));
        int glow = 0;
        for (int i = 1; i < luzA.length; i += 2) glow = Math.max(glow, luzA[i]);
        check("luz: glowstone ilumina a cratera", glow >= 14, "luz de bloco máxima " + glow);
        for (long hora : new long[] {6000, 18000}) {
            no(() -> server.overworld().setDayTime(hora));
            ticks(3);
            int[] a = brilho(luz, 0), b = brilho(luz, 64);
            int fundo = no(() -> server.overworld().getMaxLocalRawBrightness(new BlockPos(cx + 4, -1, cz)));
            check("luz: brilho " + (hora == 6000 ? "de dia" : "de noite") + " igual ao do /fill (fundo da cratera " + fundo + ")",
                diferencas(a, b) == 0, diferencas(a, b) + " diferentes");
        }
        no(() -> server.overworld().setDayTime(6000));
        int[] altA = alturas(luz, 0), altB = alturas(luz, 64), altScan = alturasPorVarredura(luz);
        check("mapas de altura: iguais aos do /fill e à varredura das colunas",
            diferencas(altA, altB) == 0 && diferencas(altA, altScan) == 0, diferencas(altA, altB) + " / " + diferencas(altA, altScan));
        check("contadores das seções (não vazios, tick aleatório, fluidos) iguais ao recálculo", contadoresCorretos(caixa), "");

        String desfeito = no(() -> TerrainWorks.undo(server, -1));
        aguardar(() -> !TerrainWorks.busy(), 200);
        assentarLuz();
        check("desfazer: blocos de antes", desfeito != null && diferencas(antes, ler(caixa)) == 0, desfeito + "; " + relatorio());
        int[] luzDepois = luz(luz, 0);
        check("desfazer: luz de antes", diferencas(luzAntes, luzDepois) == 0,
            diferencas(luzAntes, luzDepois) + " diferentes; " + primeiraDiferenca(luz, luzAntes, luzDepois));
        check("desfazer: mapas de altura de antes", diferencas(alturaAntes, alturas(luz, 0)) == 0, "");
        check("desfazer: contadores das seções corretos", contadoresCorretos(caixa), "");
    }

    /** Etapa 3: pontos de interesse removidos e adicionados pela edição e pelo desfazer. */
    private void pontosDeInteresse() throws Exception {
        int cx = 2200, cz = 0;
        carregar(cx, cz, 24);
        BlockPos[] postos = {new BlockPos(cx + 2, 0, cz), new BlockPos(cx - 2, 0, cz), new BlockPos(cx, 0, cz + 2)};
        BlockState[] blocos = {Blocks.COMPOSTER.defaultBlockState(), Blocks.SMITHING_TABLE.defaultBlockState(), Blocks.LODESTONE.defaultBlockState()};
        no(() -> { for (int i = 0; i < postos.length; i++) server.overworld().setBlock(postos[i], blocos[i], Block.UPDATE_ALL); });
        ticks(3);
        check("POI: composteira, mesa de ferraria e magnetita registradas", poi(postos) == 3, poi(postos) + " de 3");
        commit(CalamidadeTeste.POI, cx, cz);
        ticks(3);
        List<BlockPos> composteiras = procurar(caixa(cx, cz), Blocks.COMPOSTER);
        check("POI: os três removidos com os blocos", poi(postos) == 0, poi(postos) + " restantes");
        check("POI: composteiras do preenchimento registradas", !composteiras.isEmpty() && poi(composteiras.toArray(BlockPos[]::new)) == composteiras.size(),
            poi(composteiras.toArray(BlockPos[]::new)) + " de " + composteiras.size());
        no(() -> TerrainWorks.undo(server, -1));
        aguardar(() -> !TerrainWorks.busy(), 200);
        ticks(3);
        check("POI: desfazer devolve os três", poi(postos) == 3, poi(postos) + " de 3");
        check("POI: desfazer tira os do preenchimento", poi(composteiras.toArray(BlockPos[]::new)) == 0, "");
    }

    /**
     * Etapa 3: casca externa. Cerca na borda (a cerca que fica precisa soltar a conexão com a que sumiu) e água ao lado:
     * a água que tocava a cratera vira pedra (vedação), a seguinte ganha tick de fluido, a de mais longe não (sem
     * cascata). O desfazer faz o mesmo ao contrário.
     */
    private void cascaExterna() throws Exception {
        int cx = 2400, cz = 0;
        carregar(cx, cz, 24);
        no(() -> {
            ServerLevel level = server.overworld();
            for (int x = cx - 10; x <= cx + 10; x++) level.setBlock(new BlockPos(x, 1, cz - 3), Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
            for (int x = cx + 6; x <= cx + 9; x++) level.setBlock(new BlockPos(x, 0, cz), Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
        });
        ticks(20);
        BoundingBox caixa = caixa(cx, cz);
        check("casca: cercas e água consistentes antes", inconsistentes(caixa).isEmpty(), inconsistentes(caixa).toString());
        int c0 = contador(COMMITS);
        iniciar(CalamidadeTeste.VEDADA, cx, cz);
        // Lido no tick em que o commit termina, antes que o tick de fluido (5 ticks) rode.
        boolean[] ticksFluido = new boolean[4];
        boolean feito = aguardar(() -> {
            if (contador(COMMITS) <= c0 || TerrainWorks.busy()) return false;
            for (int i = 0; i < 4; i++)
                ticksFluido[i] = server.overworld().getFluidTicks().hasScheduledTick(new BlockPos(cx + 6 + i, 0, cz), Fluids.WATER);
            return true;
        }, 200);
        check("casca: commit", feito, relatorio());
        boolean vedada = no(() -> server.overworld().getBlockState(new BlockPos(cx + 6, 0, cz)).is(Blocks.STONE));
        check("casca: água que tocava a cratera vedada com pedra", vedada, "");
        check("casca: tick de fluido agendado só na água vizinha da casca", ticksFluido[1] && !ticksFluido[2] && !ticksFluido[3],
            "x+7 " + ticksFluido[1] + ", x+8 " + ticksFluido[2] + ", x+9 " + ticksFluido[3]);
        check("casca: atualizações de vizinho contadas no relatório", numero("(\\d+) border updates") > 0, relatorio());
        List<String> ruins = inconsistentes(caixa);
        check("casca: cerca da borda soltou a conexão (formas consistentes)", ruins.isEmpty(), ruins.toString());
        ticks(30);
        int aguaDentro = contar(new BoundingBox(cx - 5, -4, cz - 5, cx + 5, 1, cz + 5), Blocks.WATER);
        check("casca: nenhuma água escorreu para a cratera", aguaDentro == 0, aguaDentro + " blocos de água");

        no(() -> TerrainWorks.undo(server, -1));
        aguardar(() -> !TerrainWorks.busy(), 200);
        ticks(10);
        ruins = inconsistentes(caixa);
        check("casca: desfazer reconecta as cercas (formas consistentes)", ruins.isEmpty(), ruins.toString());
        boolean agua = no(() -> server.overworld().getBlockState(new BlockPos(cx + 6, 0, cz)).is(Blocks.WATER));
        check("casca: desfazer devolve a água", agua, relatorio());
    }

    /**
     * Etapa 4: só chunks FULL. Com um único chunk forçado, o chunk a 2 de distância é FULL (borda) e o a 3 não é. A
     * cratera no limite entre os dois escreve só no primeiro, e o segundo continua não FULL (o commit nunca carrega).
     */
    private void soChunksFull() throws Exception {
        int fx = 160, fz = 0;   // chunk forçado; x de 2560 a 2575
        no(() -> server.overworld().setChunkForced(fx, fz, true));
        aguardar(() -> chunk(fx, fz) != null, 400);
        // The outer ring completes asynchronously. Never load the chunk just to observe it.
        aguardar(() -> chunk(fx + 2, fz) != null, 400);
        ticks(20);
        int cx = ((fx + 3) << 4) - 4, cz = 8;   // no chunk fx + 2 (FULL), a 4 blocos do fx + 3: a cratera passa para ele
        boolean full2 = no(() -> chunk(fx + 2, fz) != null), full3 = no(() -> chunk(fx + 3, fz) != null);
        check("FULL: chunk a 2 do forçado é FULL e o a 3 não", full2 && !full3, "fx+2 " + full2 + ", fx+3 " + full3);
        int c0 = contador(COMMITS);
        iniciar(CalamidadeTeste.CRATERA, cx, cz);
        aguardar(() -> contador(COMMITS) > c0 && !TerrainWorks.busy(), 200);
        boolean cavado = no(() -> server.overworld().getBlockState(new BlockPos(cx - 2, 0, cz)).isAir());
        boolean aindaNao = no(() -> chunk(fx + 3, fz) == null);
        check("FULL: escreveu no chunk FULL", cavado, relatorio());
        check("FULL: seções fora de chunk FULL puladas", numero("(\\d+) sections unloaded") > 0, relatorio());
        check("FULL: o commit não carregou o chunk", aindaNao, "");
        no(() -> server.overworld().setChunkForced(fx + 3, fz, true));
        aguardar(() -> chunk(fx + 3, fz) != null, 400);
        int mudados = no(() -> {
            int n = 0;
            for (BlockPos pos : BlockPos.betweenClosed((fx + 3) << 4, -8, cz - 8, ((fx + 3) << 4) + 8, 3, cz + 8))
                if (server.overworld().getBlockState(pos) != plano(pos.getY())) n++;
            return n;
        });
        check("FULL: o chunk que não era FULL ficou intacto", mudados == 0, mudados + " posições mudaram");
    }

    /**
     * Etapa 3: custo da casca externa na cratera grande (esfera r24 com casca de 2): tempo na thread do servidor, ticks
     * e o pior tick (de ServerTickEvent.Pre a Post) durante o commit e durante o desfazer.
     */
    private void custoDaCratera() throws Exception {
        int cx = 3400, cz = 0;
        carregar(cx, cz, 40);
        ticks(40);
        Medidor.ligar();
        commit(CalamidadeTeste.GRANDE, cx, cz);
        double pior = Medidor.desligar();
        check(String.format(java.util.Locale.ROOT, "custo: cratera grande com a casca externa (pior tick %.1f ms)", pior),
            pior < 50 && numero("(\\d+) border updates") > 1000, relatorio());
        no(() -> TerrainWorks.undo(server, -1));
        Medidor.ligar();
        aguardar(() -> !TerrainWorks.busy(), 300);
        ticks(2);
        double piorDesfazer = Medidor.desligar();
        check(String.format(java.util.Locale.ROOT, "custo: desfazer da cratera grande (pior tick %.1f ms)", piorDesfazer),
            piorDesfazer < 50, relatorio());
    }

    /**
     * Etapa 3, primeira metade do reinício: salva tudo, comita e confere que o jogo salva de novo os chunks da cratera
     * (só chunks marcados como modificados são salvos: o servidor ocioso salva até 20 por tick em
     * {@code ChunkMap.processUnloads}); grava o esperado para a fase 2, depois de o servidor fechar e abrir.
     */
    private void prepararReinicio() throws Exception {
        int cx = 3000, cz = 0;
        carregar(cx, cz, 24);
        no(() -> server.overworld().getChunkSource().save(true));
        boolean salvo = no(() -> !chunk(cx >> 4, cz >> 4).isUnsaved());
        ticks(5);
        long centro = net.minecraft.world.level.ChunkPos.asLong(cx >> 4, cz >> 4);
        CalamidadeTeste.SALVOS.clear();
        commit(CalamidadeTeste.POI, cx, cz);
        boolean salvoDeNovo = aguardar(() -> CalamidadeTeste.SALVOS.contains(centro), 400);
        check("reinício: chunk salvo antes; depois do commit, marcado como modificado e salvo de novo pelo jogo",
            salvo && salvoDeNovo, salvo + " / " + salvoDeNovo);
        List<String> linhas = no(() -> {
            List<String> out = new ArrayList<>();
            BoundingBox caixa = caixa(cx, cz);
            for (BlockPos pos : BlockPos.betweenClosed(caixa.minX(), caixa.minY(), caixa.minZ(), caixa.maxX(), caixa.maxY(), caixa.maxZ())) {
                BlockState state = server.overworld().getBlockState(pos);
                if (state != plano(pos.getY())) out.add(pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + BlockStateParser.serialize(state));
            }
            return out;
        });
        Files.write(REINICIO, linhas, StandardCharsets.UTF_8);
        check("reinício: " + linhas.size() + " posições gravadas para conferir depois", linhas.size() > 150, "");
    }

    // ------------------------------------------------------------------------------------------------ fase 2

    private void reinicio() throws Exception {
        aguardar(() -> server.overworld() != null, 200);
        int cx = 3000, cz = 0;
        carregar(cx, cz, 24);
        ticks(5);
        List<String> linhas = Files.readAllLines(REINICIO, StandardCharsets.UTF_8);
        List<String> erradas = no(() -> {
            List<String> out = new ArrayList<>();
            for (String linha : linhas) {
                String[] p = linha.split(" ", 4);
                BlockPos pos = new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
                String agora = BlockStateParser.serialize(server.overworld().getBlockState(pos));
                if (!agora.equals(p[3])) out.add(linha + " -> " + agora);
            }
            return out;
        });
        check("reinício: a cratera sobreviveu (" + linhas.size() + " posições)", !linhas.isEmpty() && erradas.isEmpty(),
            erradas.size() + " diferentes " + erradas.stream().limit(3).toList());
        List<BlockPos> composteiras = procurar(caixa(cx, cz), Blocks.COMPOSTER);
        check("reinício: pontos de interesse das composteiras salvos", !composteiras.isEmpty()
            && poi(composteiras.toArray(BlockPos[]::new)) == composteiras.size(), composteiras.size() + "");
        eventosGlobaisReinicio();
        chefesReinicio();
    }

    // ------------------------------------------------------------------------------------------------ 0.13.0

    private static final Path CHEFE = Path.of("chefe.txt");
    private static final int CHEFE_X = 6000, CHEFE_Z = 0;

    private net.minecraft.world.entity.animal.IronGolem golem(int x, int z) throws Exception {
        return no(() -> {
            var g = new net.minecraft.world.entity.animal.IronGolem(net.minecraft.world.entity.EntityType.IRON_GOLEM, server.overworld());
            g.moveTo(x + .5, 1, z + .5, 0, 0);
            g.setNoAi(true);
            g.setPersistenceRequired();
            server.overworld().addFreshEntity(g);
            return g;
        });
    }

    private int iniciarVarios(net.minecraft.world.entity.Entity e, dev.calamidade_awakening.api.v1.EffectSource fonte,
                              List<dev.calamidade_awakening.api.v1.Effects.Handle> guardar) throws Exception {
        return no(() -> {
            int n = 0;
            for (int i = 0; i < 12; i++) {
                var h = Effects.start(ChefesTeste.FX, server.overworld(),
                    dev.calamidade_awakening.api.v1.Placement.on(e).withSource(fonte));
                if (h.isPresent()) { n++; guardar.add(h.get()); }
            }
            return n;
        });
    }

    /**
     * Boss API no servidor dedicado (0.13.0): attach, fases por tempo, sinal com sequência e vida, invulnerável,
     * maxPerBoss (com e sem controlador), falhas de callback, estado desconhecido, detach; deixa um chefe na fase "b"
     * para a fase 2 (persistência).
     */
    private void chefes() throws Exception {
        var B = dev.calamidade_awakening.api.v1.Bosses.class;
        carregar(CHEFE_X, CHEFE_Z, 24);
        var g = golem(CHEFE_X, CHEFE_Z);
        ChefesTeste.ENTRADAS.clear();
        var h = no(() -> dev.calamidade_awakening.api.v1.Bosses.attach(g, ChefesTeste.CHEFE));
        check("chefe: attach devolve o controlador na primeira fase", h.isPresent() && h.get().phase().equals("a")
            && no(() -> dev.calamidade_awakening.api.v1.Bosses.isBoss(g)), h.map(Object::toString).orElse("vazio"));
        var de_novo = no(() -> dev.calamidade_awakening.api.v1.Bosses.attach(g, ChefesTeste.CHEFE));
        var outro = no(() -> dev.calamidade_awakening.api.v1.Bosses.attach(g, ChefesTeste.LIMITE));
        check("chefe: attach repetido devolve o mesmo; outro chefe na mesma entidade é recusado",
            de_novo.isPresent() && de_novo.get() == h.get() && outro.isEmpty(), "");
        float antes = no(g::getHealth);
        no(() -> { g.hurt(server.overworld().damageSources().generic(), 20); });
        check("chefe: fase invulnerável cancela o dano (opt-in)", no(g::getHealth) == antes, antes + " -> " + no(g::getHealth));
        boolean b = aguardar(() -> h.get().phase().equals("b"), 80);
        check("chefe: afterTicks(40) leva à fase b", b, h.get().phase() + " " + ChefesTeste.ENTRADAS);
        int fontes = no(() -> dev.calamidade_awakening.net.StageNetwork.liveBySource()[dev.calamidade_awakening.api.v1.EffectSource.Kind.ENTITY.ordinal()]);
        check("chefe: aura (sustain) da fase b viva com o chefe como fonte", fontes >= 1, fontes + " instâncias de entidade");
        // Sinal com sequência: trava até a sequência acabar.
        no(() -> { h.get().signal("golpe"); });
        // O sinal espera o minDwell (20 ticks) da fase b; depois a sequência trava a máquina.
        boolean travado = aguardar(() -> h.get().locked() && h.get().phase().equals("b"), 40);
        boolean c = aguardar(() -> h.get().phase().equals("c"), 80);
        check("chefe: sinal com sequência trava a máquina e muda de fase quando ela acaba", travado && c, travado + " / " + c);
        ticks(25);
        no(() -> { g.hurt(server.overworld().damageSources().generic(), g.getMaxHealth() * .6f); });
        boolean d = aguardar(() -> h.get().phase().equals("d"), 40);
        check("chefe: vida abaixo de 50% leva à fase d", d, h.get().phase() + " vida " + no(g::getHealth));
        List<Long> ticksEntrada = ChefesTeste.ENTRADAS.stream().map(e -> Long.parseLong(e.substring(e.indexOf('@') + 1))).toList();
        check("chefe: no máximo uma transição por tick, na ordem a, b, c, d",
            ChefesTeste.ENTRADAS.stream().map(e -> e.substring(0, e.indexOf('@'))).toList().equals(List.of("a", "b", "c", "d"))
                && new java.util.HashSet<>(ticksEntrada).size() == ticksEntrada.size(), ChefesTeste.ENTRADAS.toString());

        // maxPerBoss: 8 com controlador confirmado; marca sem controlador fica em 4; a marca não soma vagas.
        var guardados = new ArrayList<dev.calamidade_awakening.api.v1.Effects.Handle>();
        var l = golem(CHEFE_X + 8, CHEFE_Z);
        no(() -> dev.calamidade_awakening.api.v1.Bosses.attach(l, ChefesTeste.LIMITE).orElseThrow());
        int marcados = iniciarVarios(l, dev.calamidade_awakening.api.v1.EffectSource.boss(l), guardados);
        int comuns = iniciarVarios(l, dev.calamidade_awakening.api.v1.EffectSource.entity(l), guardados);
        check("maxPerBoss: 8 instâncias com controlador; depois nem as comuns da mesma entidade entram", marcados == 8 && comuns == 0,
            marcados + " marcadas, " + comuns + " comuns");
        var m = golem(CHEFE_X + 12, CHEFE_Z);
        int semControlador = iniciarVarios(m, dev.calamidade_awakening.api.v1.EffectSource.boss(m), guardados);
        check("maxPerBoss: a marca sem controlador anexado continua em maxPerEntity (4)", semControlador == 4, semControlador + "");
        var n = golem(CHEFE_X + 16, CHEFE_Z);
        no(() -> dev.calamidade_awakening.api.v1.Bosses.attach(n, ChefesTeste.LIMITE).orElseThrow());
        int comunsPrimeiro = iniciarVarios(n, dev.calamidade_awakening.api.v1.EffectSource.entity(n), guardados);
        int marcadasDepois = iniciarVarios(n, dev.calamidade_awakening.api.v1.EffectSource.boss(n), guardados);
        check("maxPerBoss: comuns e marcadas dividem a mesma contagem (4 + 4 = 8)", comunsPrimeiro == 4 && marcadasDepois == 4,
            comunsPrimeiro + " + " + marcadasDepois);
        no(() -> { for (var gh : guardados) gh.stop(); });

        // Falhas de callback: 3 seguidas removem o controlador, com erro no log.
        var f = golem(CHEFE_X + 20, CHEFE_Z);
        var hf = no(() -> dev.calamidade_awakening.api.v1.Bosses.attach(f, ChefesTeste.FALHO));
        boolean removido = aguardar(() -> !dev.calamidade_awakening.api.v1.Bosses.isBoss(f), 20);
        check("chefe: 3 falhas seguidas de callback removem o controlador sem derrubar o tick", hf.isPresent() && removido
            && !no(() -> f.hasData(dev.calamidade_awakening.boss.BossServer.SAVED)), "");

        // Estado salvo de um chefe que não existe mais (addon removido): descartado ao entrar no mundo.
        boolean descartado = no(() -> {
            var fantasma = new net.minecraft.world.entity.animal.IronGolem(net.minecraft.world.entity.EntityType.IRON_GOLEM, server.overworld());
            fantasma.moveTo(CHEFE_X + 24.5, 1, CHEFE_Z + .5, 0, 0);
            fantasma.setNoAi(true);
            fantasma.setData(dev.calamidade_awakening.boss.BossServer.SAVED,
                new dev.calamidade_awakening.boss.BossServer.Saved("calamidade_teste:fantasma", "x", 5, 0, ""));
            server.overworld().addFreshEntity(fantasma);
            return !fantasma.hasData(dev.calamidade_awakening.boss.BossServer.SAVED)
                && !dev.calamidade_awakening.api.v1.Bosses.isBoss(fantasma);
        });
        check("chefe: estado salvo de um chefe indefinido é descartado com aviso", descartado, "");

        // Detach solta a aura e remove o estado salvo.
        var dt = golem(CHEFE_X + 28, CHEFE_Z);
        var hd = no(() -> dev.calamidade_awakening.api.v1.Bosses.attach(dt, ChefesTeste.CHEFE).orElseThrow());
        no(() -> { hd.phase("b"); });
        ticks(2);
        boolean detach = no(() -> hd.detach() && !hd.alive() && !dt.hasData(dev.calamidade_awakening.boss.BossServer.SAVED)
            && !dev.calamidade_awakening.api.v1.Bosses.isBoss(dt));
        check("chefe: detach remove o controlador e o estado salvo; phase() força a fase", detach, "");

        // Comando de operador.
        var saida = new ArrayList<String>();
        int listados = no(() -> {
            try {
                return server.getCommands().getDispatcher().execute("calamidade boss list",
                    server.createCommandSourceStack().withSource(new net.minecraft.commands.CommandSource() {
                        public void sendSystemMessage(net.minecraft.network.chat.Component m) { saida.add(m.getString()); }
                        public boolean acceptsSuccess() { return true; }
                        public boolean acceptsFailure() { return true; }
                        public boolean shouldInformAdmins() { return false; }
                    }));
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                saida.add(e.getMessage());
                return -1;
            }
        });
        check("chefe: /calamidade boss list", listados >= 3 && saida.stream().anyMatch(t -> t.contains("phase=d")), saida.toString());

        // Revisão pré-release da 0.13: chefe num chunk carregado mas sem processar entidades (vizinho de um chunk
        // forçado: entidades no mundo, congeladas) e com /tick freeze: o tempo da fase não anda enquanto o jogo não
        // processa a entidade.
        int qx = CHEFE_X + 400, qz = CHEFE_Z;
        carregar(qx, qz, 0);
        boolean vizinho = aguardar(() -> server.overworld().hasChunk((qx + 16) >> 4, qz >> 4), 400);
        var q = golem(qx + 16, qz);
        var hq = no(() -> dev.calamidade_awakening.api.v1.Bosses.attach(q, ChefesTeste.CHEFE));
        boolean congelado = no(() -> !server.overworld().isPositionEntityTicking(q.blockPosition()));
        ticks(60);
        boolean parado = hq.isPresent() && no(() -> hq.get().phase().equals("a") && hq.get().phaseTicks() == 0);
        check("chefe: em chunk carregado sem processar entidades, o tempo da fase não anda",
            vizinho && congelado && parado, hq.map(x -> x.phase() + " " + x.phaseTicks()).orElse("sem chefe") + " congelado=" + congelado);
        no(() -> { server.overworld().setChunkForced((qx + 16) >> 4, qz >> 4, true); });
        boolean andou = hq.isPresent() && aguardar(() -> hq.get().phase().equals("b"), 120);
        check("chefe: o mesmo chefe volta a andar quando o chunk passa a processar entidades", andou,
            hq.map(x -> x.phase() + " " + x.phaseTicks()).orElse("sem chefe"));
        // Snapshot and freeze in the same main-thread task. A tick could slip between two submissions.
        long antesFreeze = no(() -> {
            server.tickRateManager().setFrozen(true);
            return hq.isPresent() ? hq.get().phaseTicks() : -1L;
        });
        ticks(30);
        long duranteFreeze = hq.isPresent() ? no(() -> hq.get().phaseTicks()) : -2;
        no(() -> { server.tickRateManager().setFrozen(false); });
        check("chefe: com /tick freeze o tempo da fase não anda", hq.isPresent() && duranteFreeze == antesFreeze,
            antesFreeze + " -> " + duranteFreeze);
        no(() -> { hq.ifPresent(x -> x.detach()); q.discard(); });

        // Para a fase 2: um chefe na fase b, descarregado com o chunk (o tempo da fase para enquanto ele não está carregado).
        int px = CHEFE_X + 200, pz = CHEFE_Z;
        carregar(px, pz, 8);
        var p = golem(px, pz);
        var hp = no(() -> dev.calamidade_awakening.api.v1.Bosses.attach(p, ChefesTeste.CHEFE).orElseThrow());
        aguardar(() -> hp.phase().equals("b"), 80);
        ticks(10);
        no(() -> {
            for (int x = (px - 8) >> 4; x <= (px + 8) >> 4; x++)
                for (int z = (pz - 8) >> 4; z <= (pz + 8) >> 4; z++) server.overworld().setChunkForced(x, z, false);
        });
        boolean descarregou = aguardar(() -> !hp.alive(), 1200);
        long decorrido = no(hp::phaseTicks);
        long mundo = no(() -> server.overworld().getGameTime());
        Files.writeString(CHEFE, p.getUUID() + " " + decorrido + " " + mundo + "\n", StandardCharsets.UTF_8);
        check("chefe: descarregado na fase b para o reinício (" + decorrido + " ticks na fase)", descarregou && hp.phase().equals("b"), "");
    }

    private void chefesReinicio() throws Exception {
        String[] salvo = Files.readString(CHEFE, StandardCharsets.UTF_8).trim().split(" ");
        java.util.UUID uuid = java.util.UUID.fromString(salvo[0]);
        long decorrido = Long.parseLong(salvo[1]), mundo = Long.parseLong(salvo[2]);
        ticks(100);  // o mundo anda mais 100 ticks com o chefe descarregado
        carregar(CHEFE_X + 200, CHEFE_Z, 8);
        boolean achou = aguardar(() -> server.overworld().getEntity(uuid) != null, 200);
        ticks(2);
        var g = no(() -> server.overworld().getEntity(uuid));
        var h = no(() -> g == null ? java.util.Optional.<dev.calamidade_awakening.api.v1.Bosses.Handle>empty()
            : dev.calamidade_awakening.api.v1.Bosses.get(g));
        long passou = no(() -> server.overworld().getGameTime()) - mundo;
        check("reinício: o chefe voltou na fase salva, com o tempo decorrido da fase (não o do mundo)",
            achou && h.isPresent() && h.get().phase().equals("b") && h.get().phaseTicks() >= decorrido
                && h.get().phaseTicks() < decorrido + 40 && passou > 100,
            h.map(x -> x.phase() + " " + x.phaseTicks()).orElse("sem chefe") + " (salvo " + decorrido + ", mundo andou " + passou + ")");
        if (h.isEmpty()) return;
        ChefesTeste.ENTRADAS.clear();
        no(() -> { ((net.minecraft.world.entity.LivingEntity) g).hurt(server.overworld().damageSources().genericKill(), Float.MAX_VALUE); });
        boolean morte = aguardar(() -> ChefesTeste.ENTRADAS.stream().anyMatch(e -> e.startsWith("morte@")), 10);
        boolean limpo = aguardar(() -> !dev.calamidade_awakening.api.v1.Bosses.isBoss(g) && g.isRemoved(), 80);
        check("reinício: a morte leva à fase de morte no mesmo tick e o controlador some com a entidade", morte && limpo,
            ChefesTeste.ENTRADAS + " / " + limpo);
    }

    // ------------------------------------------------------------------------------------------------ apoio

    /** Caixa de conferência de uma cratera de raio 6 com casca, centrada em (cx, cz), superfície em y = 0. */
    private static BoundingBox caixa(int cx, int cz) { return new BoundingBox(cx - 10, -8, cz - 10, cx + 10, 3, cz + 10); }

    /** Estado do mundo plano numa altura. */
    private static BlockState plano(int y) {
        if (y > 0) return Blocks.AIR.defaultBlockState();
        if (y == 0) return Blocks.GRASS_BLOCK.defaultBlockState();
        if (y >= -3) return Blocks.DIRT.defaultBlockState();
        if (y >= -63) return Blocks.STONE.defaultBlockState();
        return Blocks.BEDROCK.defaultBlockState();
    }

    private LevelChunk chunk(int x, int z) {
        LevelChunk chunk = server.overworld().getChunkSource().getChunkNow(x, z);
        return chunk == null || !chunk.getFullStatus().isOrAfter(net.minecraft.server.level.FullChunkStatus.FULL) ? null : chunk;
    }

    /** Força os chunks num raio de blocos em volta de (cx, cz) e espera estarem FULL. */
    private void carregar(int cx, int cz, int raio) throws Exception {
        int x0 = (cx - raio) >> 4, x1 = (cx + raio) >> 4, z0 = (cz - raio) >> 4, z1 = (cz + raio) >> 4;
        no(() -> { for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) server.overworld().setChunkForced(x, z, true); });
        boolean ok = aguardar(() -> {
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) if (chunk(x, z) == null) return false;
            return true;
        }, 600);
        if (!ok) throw new IllegalStateException("chunks em volta de " + cx + " " + cz + " não carregaram");
        ticks(5);
    }

    private boolean iniciar(ResourceLocation id, int cx, int cz) throws Exception {
        boolean ok = no(() -> Effects.start(id, server.overworld(), new Vec3(cx + .5, 1, cz + .5)).isPresent());
        if (!ok) throw new IllegalStateException("efeito " + id + " não começou");
        return ok;
    }

    /** Inicia um efeito e espera o commit (e a casca externa) terminar. */
    private void commit(ResourceLocation id, int cx, int cz) throws Exception {
        int c0 = contador(COMMITS);
        iniciar(id, cx, cz);
        if (!aguardar(() -> contador(COMMITS) > c0 && !TerrainWorks.busy(), 300))
            throw new IllegalStateException("commit de " + id + " em " + cx + " " + cz + " não terminou: " + relatorio());
        ticks(2);
    }

    private int contador(int index) { return TerrainWorks.counters()[index]; }

    private String relatorio() { return TerrainWorks.lastReport(); }

    private int numero(String regex) {
        Matcher m = Pattern.compile(regex).matcher(relatorio());
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    private BlockState[] ler(BoundingBox caixa) throws Exception {
        return no(() -> {
            List<BlockState> out = new ArrayList<>();
            for (BlockPos pos : BlockPos.betweenClosed(caixa.minX(), caixa.minY(), caixa.minZ(), caixa.maxX(), caixa.maxY(), caixa.maxZ()))
                out.add(server.overworld().getBlockState(pos));
            return out.toArray(BlockState[]::new);
        });
    }

    /** Posições que mudaram com x < limite e com x >= limite. */
    private static int[] mudancasPorLado(BoundingBox caixa, BlockState[] antes, BlockState[] depois, int limite) {
        int[] out = new int[2];
        int i = 0;
        for (BlockPos pos : BlockPos.betweenClosed(caixa.minX(), caixa.minY(), caixa.minZ(), caixa.maxX(), caixa.maxY(), caixa.maxZ())) {
            if (antes[i] != depois[i]) out[pos.getX() < limite ? 0 : 1]++;
            i++;
        }
        return out;
    }

    private static int diferencas(Object[] a, Object[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) n++;
        return n;
    }

    private static int diferencas(int[] a, int[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) n++;
        return n;
    }

    /** Luz do céu e dos blocos (2 valores por posição) na caixa deslocada dz blocos em z. */
    private int[] luz(BoundingBox caixa, int dz) throws Exception {
        return no(() -> {
            ServerLevel level = server.overworld();
            int[] out = new int[caixa.getXSpan() * caixa.getYSpan() * caixa.getZSpan() * 2];
            int i = 0;
            for (BlockPos pos : BlockPos.betweenClosed(caixa.minX(), caixa.minY(), caixa.minZ() + dz, caixa.maxX(), caixa.maxY(), caixa.maxZ() + dz)) {
                out[i++] = level.getBrightness(LightLayer.SKY, pos);
                out[i++] = level.getBrightness(LightLayer.BLOCK, pos);
            }
            return out;
        });
    }

    private String primeiraDiferenca(BoundingBox caixa, int[] a, int[] b) {
        int i = 0;
        for (BlockPos pos : BlockPos.betweenClosed(caixa.minX(), caixa.minY(), caixa.minZ(), caixa.maxX(), caixa.maxY(), caixa.maxZ())) {
            for (int layer = 0; layer < 2; layer++, i++)
                if (a[i] != b[i]) return (layer == 0 ? "céu" : "bloco") + " em " + pos.toShortString() + ": " + a[i] + " x " + b[i];
        }
        return "nenhuma";
    }

    private int[] brilho(BoundingBox caixa, int dz) throws Exception {
        return no(() -> {
            int[] out = new int[caixa.getXSpan() * caixa.getYSpan() * caixa.getZSpan()];
            int i = 0;
            for (BlockPos pos : BlockPos.betweenClosed(caixa.minX(), caixa.minY(), caixa.minZ() + dz, caixa.maxX(), caixa.maxY(), caixa.maxZ() + dz))
                out[i++] = server.overworld().getMaxLocalRawBrightness(pos);
            return out;
        });
    }

    /** Os quatro mapas de altura em cada coluna da caixa deslocada dz. */
    private int[] alturas(BoundingBox caixa, int dz) throws Exception {
        return no(() -> {
            int[] out = new int[caixa.getXSpan() * caixa.getZSpan() * MAPAS.length];
            int i = 0;
            for (int x = caixa.minX(); x <= caixa.maxX(); x++)
                for (int z = caixa.minZ() + dz; z <= caixa.maxZ() + dz; z++)
                    for (Heightmap.Types type : MAPAS) out[i++] = server.overworld().getChunk(x >> 4, z >> 4).getHeight(type, x & 15, z & 15);
            return out;
        });
    }

    /** Os mapas de altura recalculados varrendo cada coluna de cima para baixo (mesma convenção de ChunkAccess.getHeight: y do bloco mais alto que conta). */
    private int[] alturasPorVarredura(BoundingBox caixa) throws Exception {
        return no(() -> {
            ServerLevel level = server.overworld();
            int[] out = new int[caixa.getXSpan() * caixa.getZSpan() * MAPAS.length];
            int i = 0;
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int x = caixa.minX(); x <= caixa.maxX(); x++)
                for (int z = caixa.minZ(); z <= caixa.maxZ(); z++)
                    for (Heightmap.Types type : MAPAS) {
                        int y = level.getMaxBuildHeight() - 1;
                        while (y >= level.getMinBuildHeight() && !type.isOpaque().test(level.getBlockState(pos.set(x, y, z)))) y--;
                        out[i++] = y;
                    }
            return out;
        });
    }

    /** Contadores privados de cada seção da caixa iguais aos de {@code recalcBlockCounts}. */
    private boolean contadoresCorretos(BoundingBox caixa) throws Exception {
        return no(() -> {
            try {
                Field[] campos = new Field[3];
                String[] nomes = {"nonEmptyBlockCount", "tickingBlockCount", "tickingFluidCount"};
                for (int i = 0; i < 3; i++) {
                    campos[i] = LevelChunkSection.class.getDeclaredField(nomes[i]);
                    campos[i].setAccessible(true);
                }
                ServerLevel level = server.overworld();
                boolean ok = true;
                for (int sx = caixa.minX() >> 4; sx <= caixa.maxX() >> 4; sx++)
                    for (int sz = caixa.minZ() >> 4; sz <= caixa.maxZ() >> 4; sz++)
                        for (int sy = caixa.minY() >> 4; sy <= caixa.maxY() >> 4; sy++) {
                            LevelChunkSection section = level.getChunk(sx, sz).getSection(level.getSectionIndexFromSectionY(sy));
                            short[] antes = new short[3], depois = new short[3];
                            for (int i = 0; i < 3; i++) antes[i] = campos[i].getShort(section);
                            section.recalcBlockCounts();
                            for (int i = 0; i < 3; i++) depois[i] = campos[i].getShort(section);
                            if (!java.util.Arrays.equals(antes, depois)) {
                                ok = false;
                                System.out.println("[TESTE] seção " + sx + " " + sy + " " + sz + ": " + java.util.Arrays.toString(antes)
                                    + " x " + java.util.Arrays.toString(depois));
                            }
                        }
                return ok;
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException(failure);
            }
        });
    }

    /** Cercas e fluidos da caixa cuja forma não bate com os vizinhos (updateFromNeighbourShapes). */
    private List<String> inconsistentes(BoundingBox caixa) throws Exception {
        return no(() -> {
            List<String> out = new ArrayList<>();
            ServerLevel level = server.overworld();
            for (BlockPos pos : BlockPos.betweenClosed(caixa.minX(), caixa.minY(), caixa.minZ(), caixa.maxX(), caixa.maxY(), caixa.maxZ())) {
                BlockState state = level.getBlockState(pos);
                if (!(state.getBlock() instanceof FenceBlock)) continue;
                BlockState expected = Block.updateFromNeighbourShapes(state, level, pos);
                if (expected != state && out.size() < 6) out.add(pos.toShortString() + " " + state + " -> " + expected);
            }
            return out;
        });
    }

    private int poi(BlockPos... postos) throws Exception {
        return no(() -> {
            int n = 0;
            for (BlockPos pos : postos) if (server.overworld().getPoiManager().getType(pos).isPresent()) n++;
            return n;
        });
    }

    private List<BlockPos> procurar(BoundingBox caixa, Block block) throws Exception {
        return no(() -> {
            List<BlockPos> out = new ArrayList<>();
            for (BlockPos pos : BlockPos.betweenClosed(caixa.minX(), caixa.minY(), caixa.minZ(), caixa.maxX(), caixa.maxY(), caixa.maxZ()))
                if (server.overworld().getBlockState(pos).is(block)) out.add(pos.immutable());
            return out;
        });
    }

    private int contar(BoundingBox caixa, Block block) throws Exception { return procurar(caixa, block).size(); }

    /** Espera o motor de luz do servidor esvaziar a fila. */
    private void assentarLuz() throws Exception {
        ticks(10);
        aguardar(() -> !server.overworld().getChunkSource().getLightEngine().hasLightWork(), 400);
        ticks(10);
    }

    private void configurar(String campo, boolean valor) throws Exception {
        Field field = ServerConfig.class.getDeclaredField(campo);
        field.setAccessible(true);
        var value = (net.neoforged.neoforge.common.ModConfigSpec.BooleanValue) field.get(null);
        no(() -> value.set(valor));
    }

    // ------------------------------------------------------------------------------------------------ 0.16.6

    /**
     * Advanced Terrain (0.16.6) on the dedicated server: progressive radial order and final equivalence with the
     * classic commit, pause and resume, chunk tickets held and released, cancel then exact undo, halt when the instance
     * ends, overlapping edits queued, protected blocks kept by a front, and the cost of a large crater progressive vs
     * classic (worst tick, plan, commit and MSPT from /calamidade terrain stats).
     */
    private void advancedTerrain() throws Exception {
        progressiveOrder();
        pauseResumeTickets();
        cancelUndo();
        haltOnEnd();
        overlapQueue();
        frontProtection();
        frontCost();
        terrainLab();
    }

    /**
     * The vfx-sample Terrain Laboratory, when its JAR is in mods/ ({@code -PtesteMods=<folder>}): every demo starts on
     * its own spot, plans, commits and finishes; the colossal demo is refused for its volume on the default config.
     */
    private void terrainLab() throws Exception {
        boolean present = net.neoforged.fml.ModList.get().isLoaded("vfxsample");
        if (!present) {
            escrever("SKIP terrain lab: vfx-sample not in mods/ (-PtesteMods)", true);
            return;
        }
        String[] demos = {"crater", "trench", "shockwave", "meteor", "excavate", "hero", "stress"};
        int x = 7000;
        for (String demo : demos) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("vfxsample", "terrain_" + demo);
            int cx = x;
            x += 300;
            carregar(cx, 0, 80);
            var handle = startHandle(id, cx, 0);
            aguardar(() -> TerrainWorks.busy(), 200);
            aguardar(() -> {
                for (int i = 0; i < 4; i++) {
                    var p = dev.calamidade_awakening.api.v1.TerrainJobs.progress(handle, i).orElse(null);
                    if (p != null && p.state() != dev.calamidade_awakening.api.v1.TerrainJobs.State.DONE) return false;
                }
                return !TerrainWorks.busy();
            }, 700);
            List<String> lines = new ArrayList<>();
            boolean ok = true;
            for (int i = 0; i < 4; i++) {
                var p = progressOf2(handle, i);
                if (p == null) continue;
                lines.add(p.toString());
                ok &= p.state() == dev.calamidade_awakening.api.v1.TerrainJobs.State.DONE && p.written() > 0;
            }
            List<String> stats = no(() -> TerrainWorks.stats(server));
            check("terrain lab: " + demo + " commits progressively and finishes", ok && !lines.isEmpty(),
                String.join("; ", lines) + " | " + (stats.size() > 1 ? stats.get(1) + " | " + stats.get(2) + " | " + stats.get(3) : ""));
        }
        int refused = contador(REFUSED + TerrainWorks.Reason.VOLUME.ordinal());
        int cx = x;
        carregar(cx, 0, 16);
        var colossal = startHandle(ResourceLocation.fromNamespaceAndPath("vfxsample", "terrain_colossal"), cx, 0);
        aguardar(() -> dev.calamidade_awakening.api.v1.TerrainJobs.progress(colossal, 0)
            .map(p -> p.state() == dev.calamidade_awakening.api.v1.TerrainJobs.State.REFUSED).orElse(false), 300);
        var p = progressOf2(colossal, 0);
        check("terrain lab: colossal refused for its volume on the default config (planned " + (p == null ? "?" : p.planned()) + ")",
            p != null && p.state() == dev.calamidade_awakening.api.v1.TerrainJobs.State.REFUSED
                && contador(REFUSED + TerrainWorks.Reason.VOLUME.ordinal()) > refused, String.valueOf(p));
    }

    private dev.calamidade_awakening.api.v1.TerrainJobs.Progress progressOf2(Effects.Handle handle, int index) throws Exception {
        return no(() -> dev.calamidade_awakening.api.v1.TerrainJobs.progress(handle, index).orElse(null));
    }

    private static BoundingBox craterBox(int cx, int cz) { return new BoundingBox(cx - 13, -9, cz - 13, cx + 13, 6, cz + 13); }

    private Effects.Handle startHandle(ResourceLocation id, int cx, int cz) throws Exception {
        var handle = no(() -> Effects.start(id, server.overworld(), new Vec3(cx + .5, 1, cz + .5)));
        if (handle.isEmpty()) throw new IllegalStateException("effect " + id + " did not start");
        return handle.get();
    }

    private dev.calamidade_awakening.api.v1.TerrainJobs.Progress progressOf(Effects.Handle handle) throws Exception {
        return no(() -> dev.calamidade_awakening.api.v1.TerrainJobs.progress(handle, 0).orElse(null));
    }

    private int statNumber(String regex) throws Exception {
        String text = String.join("\n", no(() -> TerrainWorks.stats(server)));
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    private String statsText() throws Exception { return String.join(" | ", no(() -> TerrainWorks.stats(server))); }

    private static int changed(BlockState[] a, BlockState[] b) { return diferencas(a, b); }

    /** Positions (relative to the center) that became air. */
    private static java.util.Set<Long> carved(BoundingBox box, int cx, int cz, BlockState[] before, BlockState[] after) {
        java.util.Set<Long> out = new java.util.HashSet<>();
        int i = 0;
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (!before[i].isAir() && after[i].isAir()) out.add(BlockPos.asLong(pos.getX() - cx, pos.getY(), pos.getZ() - cz));
            i++;
        }
        return out;
    }

    private void progressiveOrder() throws Exception {
        int cx = 4000, cz = 0;
        carregar(cx, cz, 24);
        BoundingBox box = craterBox(cx, cz);
        BlockState[] before = ler(box);
        var handle = startHandle(CalamidadeTeste.PROG, cx, cz);
        boolean mid = aguardar(() -> {
            var p = dev.calamidade_awakening.api.v1.TerrainJobs.progress(handle, 0).orElse(null);
            return p != null && p.written() > 0 && p.fraction() > .2f && p.fraction() < .7f;
        }, 200);
        BlockState[] during = ler(box);
        var pMid = progressOf(handle);
        aguardar(() -> !TerrainWorks.busy(), 300);
        ticks(2);
        BlockState[] after = ler(box);
        var done = progressOf(handle);
        java.util.Set<Long> midCarved = carved(box, cx, cz, before, during), finalCarved = carved(box, cx, cz, before, after);
        double maxDone = 0, minPending = 1e9;
        for (long key : finalCarved) {
            double r = Math.sqrt(Math.pow(BlockPos.getX(key) + .5 - .5, 2) + Math.pow(BlockPos.getY(key) + .5 - 1, 2)
                + Math.pow(BlockPos.getZ(key) + .5 - .5, 2));
            if (midCarved.contains(key)) maxDone = Math.max(maxDone, r); else minPending = Math.min(minPending, r);
        }
        check("progressive: mid-front state is partial (" + midCarved.size() + " of " + finalCarved.size() + " carved, "
                + (pMid == null ? "?" : pMid.released() + "/" + pMid.waves() + " waves") + ")",
            mid && !midCarved.isEmpty() && midCarved.size() < finalCarved.size(), String.valueOf(pMid));
        check(String.format(java.util.Locale.ROOT, "progressive: radial order (carved up to r %.1f, pending from r %.1f)", maxDone, minPending),
            maxDone <= minPending + 2.0, "");
        check("progressive: finished as DONE with every planned block visited",
            done != null && done.state() == dev.calamidade_awakening.api.v1.TerrainJobs.State.DONE && done.visited() == done.planned(),
            String.valueOf(done));
        // The same shape as a classic commit, 200 blocks away: the same blocks carved.
        int bx = cx + 200;
        carregar(bx, cz, 24);
        BoundingBox classicBox = craterBox(bx, cz);
        BlockState[] classicBefore = ler(classicBox);
        commit(CalamidadeTeste.PROG_CLASSIC, bx, cz);
        java.util.Set<Long> classic = carved(classicBox, bx, cz, classicBefore, ler(classicBox));
        check("progressive: final carve equals the classic commit (" + finalCarved.size() + " blocks)",
            classic.equals(finalCarved), classic.size() + " classic vs " + finalCarved.size() + " progressive");
    }

    private void pauseResumeTickets() throws Exception {
        int cx = 4400, cz = 0;
        carregar(cx, cz, 24);
        var handle = startHandle(CalamidadeTeste.PROG_LONG, cx, cz);
        aguardar(() -> dev.calamidade_awakening.api.v1.TerrainJobs.progress(handle, 0).map(p -> p.written() > 0).orElse(false), 200);
        int tickets = statNumber("(\\d+) chunks kept loaded");
        boolean paused = no(() -> dev.calamidade_awakening.api.v1.TerrainJobs.pause(handle, 0));
        var p0 = progressOf(handle);
        ticks(30);
        var p1 = progressOf(handle);
        check("pause: the front stops (written " + p0.written() + " -> " + p1.written() + ", clock " + p0.clock() + " -> " + p1.clock() + ")",
            paused && p1.state() == dev.calamidade_awakening.api.v1.TerrainJobs.State.PAUSED && p1.written() == p0.written()
                && p1.clock() == p0.clock(), String.valueOf(p1));
        check("tickets: chunks of a running front kept loaded (" + tickets + ")", tickets > 0, statsText());
        boolean resumed = no(() -> dev.calamidade_awakening.api.v1.TerrainJobs.resume(handle, 0));
        aguardar(() -> !TerrainWorks.busy(), 400);
        ticks(2);
        var p2 = progressOf(handle);
        check("resume: the front finishes after the pause", resumed && p2 != null
            && p2.state() == dev.calamidade_awakening.api.v1.TerrainJobs.State.DONE && p2.visited() == p2.planned(), String.valueOf(p2));
        check("tickets: all released after the front", statNumber("(\\d+) chunks kept loaded") == 0, statsText());
    }

    private void cancelUndo() throws Exception {
        int cx = 4600, cz = 0;
        carregar(cx, cz, 24);
        BoundingBox box = craterBox(cx, cz);
        BlockState[] before = ler(box);
        var handle = startHandle(CalamidadeTeste.PROG_LONG, cx, cz);
        aguardar(() -> dev.calamidade_awakening.api.v1.TerrainJobs.progress(handle, 0)
            .map(p -> p.written() > 100 && p.fraction() < .6f).orElse(false), 300);
        boolean cancelled = no(() -> dev.calamidade_awakening.api.v1.TerrainJobs.cancel(handle, 0));
        aguardar(() -> !TerrainWorks.busy(), 200);
        ticks(2);
        var p = progressOf(handle);
        BlockState[] after = ler(box);
        int diff = changed(before, after);
        check("cancel: halted mid-front, blocks changed equal blocks written (" + diff + ")", cancelled && p != null
            && p.state() == dev.calamidade_awakening.api.v1.TerrainJobs.State.HALTED && diff == p.written() && p.written() < p.planned(),
            String.valueOf(p));
        String undone = no(() -> TerrainWorks.undo(server, -1));
        aguardar(() -> !TerrainWorks.busy(), 200);
        ticks(2);
        check("cancel: undo restores exactly the committed part", undone != null && changed(before, ler(box)) == 0,
            undone + "; " + changed(before, ler(box)) + " differences");
        boolean again = no(() -> dev.calamidade_awakening.api.v1.TerrainJobs.cancel(handle, 0));
        check("cancel: a finished edit cannot be cancelled again", !again, "");
    }

    private void haltOnEnd() throws Exception {
        int cx = 4800, cz = 0;
        carregar(cx, cz, 24);
        BoundingBox box = craterBox(cx, cz);
        BlockState[] before = ler(box);
        startHandle(CalamidadeTeste.PROG_HALT, cx, cz);
        ticks(10);
        aguardar(() -> !TerrainWorks.busy(), 300);
        ticks(2);
        int diff = changed(before, ler(box));
        String stats = statsText();
        check("halt: the instance ended mid-front, the front stopped where it was (" + diff + " blocks)",
            diff > 0 && stats.contains("halted"), stats);
        no(() -> TerrainWorks.undo(server, -1));
        aguardar(() -> !TerrainWorks.busy(), 200);
    }

    private void overlapQueue() throws Exception {
        int cx = 5000, cz = 0;
        carregar(cx, cz, 28);
        int waits = statNumber("(\\d+) overlap waits");
        var first = startHandle(CalamidadeTeste.PROG_LONG, cx, cz);
        var second = startHandle(CalamidadeTeste.PROG, cx + 5, cz);
        boolean queued = aguardar(() -> dev.calamidade_awakening.api.v1.TerrainJobs.progress(second, 0)
            .map(p -> p.state() == dev.calamidade_awakening.api.v1.TerrainJobs.State.QUEUED).orElse(false), 100);
        var firstMid = progressOf(first);
        aguardar(() -> !TerrainWorks.busy() && dev.calamidade_awakening.api.v1.TerrainJobs.progress(second, 0)
            .map(p -> p.state() == dev.calamidade_awakening.api.v1.TerrainJobs.State.DONE).orElse(false), 600);
        var a = progressOf(first);
        var b = progressOf(second);
        check("overlap: the second edit waits while the first writes", queued && firstMid != null
            && firstMid.state() == dev.calamidade_awakening.api.v1.TerrainJobs.State.WRITING, String.valueOf(firstMid));
        check("overlap: both finish, the second revalidated after waiting", a != null && b != null
            && a.state() == dev.calamidade_awakening.api.v1.TerrainJobs.State.DONE && b.state() == dev.calamidade_awakening.api.v1.TerrainJobs.State.DONE
            && statNumber("(\\d+) overlap waits") > waits, "first " + a + ", second " + b + "; " + statsText());
    }

    private void frontProtection() throws Exception {
        int cx = 5200, cz = 0;
        carregar(cx, cz, 24);
        BlockPos guarded = new BlockPos(cx + 3, -2, cz);
        no(() -> server.overworld().setBlockAndUpdate(guarded, Blocks.BEDROCK.defaultBlockState()));
        int c0 = contador(COMMITS);
        startHandle(CalamidadeTeste.PROG, cx, cz);
        aguardar(() -> contador(COMMITS) > c0 && !TerrainWorks.busy(), 300);
        ticks(2);
        boolean kept = no(() -> server.overworld().getBlockState(guarded).is(Blocks.BEDROCK));
        boolean around = no(() -> server.overworld().getBlockState(guarded.offset(0, 0, 1)).isAir());
        check("protection: a progressive front keeps a protected block and carves around it", kept && around, statsText());
    }

    private void frontCost() throws Exception {
        int px = 5600, bx = 5900, cz = 0;
        carregar(px, cz, 48);
        carregar(bx, cz, 48);
        ticks(40);
        Medidor.ligar();
        int c0 = contador(COMMITS);
        startHandle(CalamidadeTeste.PROG_BIG, px, cz);
        aguardar(() -> contador(COMMITS) > c0 && !TerrainWorks.busy(), 600);
        double worstProgressive = Medidor.desligar();
        List<String> progressive = no(() -> TerrainWorks.stats(server));
        ticks(40);
        Medidor.ligar();
        commit(CalamidadeTeste.CLASSIC_BIG, bx, cz);
        double worstClassic = Medidor.desligar();
        List<String> classic = no(() -> TerrainWorks.stats(server));
        escrever("  progressive crater r32 d12 (worst tick " + String.format(java.util.Locale.ROOT, "%.1f", worstProgressive) + " ms):", true);
        for (String line : progressive) escrever("    " + line, true);
        escrever("  classic crater r32 d12 (worst tick " + String.format(java.util.Locale.ROOT, "%.1f", worstClassic) + " ms):", true);
        for (String line : classic) escrever("    " + line, true);
        check(String.format(java.util.Locale.ROOT, "cost: large crater worst tick progressive %.1f ms, classic %.1f ms", worstProgressive, worstClassic),
            worstProgressive < 50 && worstClassic < 50, "");
        no(() -> TerrainWorks.undo(server, -1));
        aguardar(() -> !TerrainWorks.busy(), 400);
        no(() -> TerrainWorks.undo(server, -1));
        aguardar(() -> !TerrainWorks.busy(), 400);
    }

    // ------------------------------------------------------------------------------------------------ thread

    private <T> T no(Supplier<T> task) throws Exception {
        return server.submit(task).get(60, TimeUnit.SECONDS);
    }

    private void no(Runnable task) throws Exception {
        server.submit(task).get(60, TimeUnit.SECONDS);
    }

    private void ticks(int n) throws InterruptedException {
        int alvo = server.getTickCount() + n;
        while (server.getTickCount() < alvo) Thread.sleep(5);
    }

    /** Espera a condição (avaliada na thread do servidor, uma vez por tick) por até maxTicks. */
    private boolean aguardar(BooleanSupplier condicao, int maxTicks) throws Exception {
        for (int i = 0; i < maxTicks; i++) {
            if (no(condicao::getAsBoolean)) return true;
            ticks(1);
        }
        return false;
    }

    private void check(String nome, boolean ok, String detalhe) {
        if (ok) passou++; else falhou++;
        String linha = (ok ? "PASS " : "FAIL ") + nome + (detalhe == null || detalhe.isEmpty() ? "" : " — " + detalhe);
        System.out.println("[TESTE] " + linha);
        escrever(linha, true);
    }

    private static void escrever(String linha, boolean append) {
        try {
            Files.writeString(RELATORIO, linha + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                append ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }
}
