package dev.calamidade_awakening.terrain;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import java.util.HashMap;
import java.util.Map;

/**
 * Whole-chunk delivery of terrain edits (0.22.x, experimental, {@code terrainChunkPackets}). Section block packets make
 * every client set each block and relight it locally, which desktop run 3 measured at 14 to 25 ms of a frame for one
 * r48 crater. Here a changed chunk is queued once; when the server's light engine has no pending work for it, the
 * chunk goes to the players that track it as one chunk packet carrying its light and block entities, so the client
 * replaces the chunk and does not relight it. A chunk changed again while queued is sent once, with its latest state.
 * Neighbouring chunks whose light changed still get the game's own light update packets. Server thread only.
 */
final class ChunkResend {
    private static final Map<ResourceKey<Level>, LongOpenHashSet> PENDING = new HashMap<>();
    private static long sent, queued;

    private ChunkResend() {}

    /** Queues {@code chunk} to be sent whole once the light engine is done with it; no-op when already queued. */
    static void queue(ServerLevel level, LevelChunk chunk) {
        ChunkPos pos = chunk.getPos();
        LongOpenHashSet pending = PENDING.computeIfAbsent(level.dimension(), key -> new LongOpenHashSet());
        if (!pending.add(pos.toLong())) return;
        queued++;
        level.getChunkSource().getLightEngine().waitForPendingTasks(pos.x, pos.z)
            .thenRunAsync(() -> send(level, pos), level.getServer());
    }

    private static void send(ServerLevel level, ChunkPos pos) {
        LongOpenHashSet pending = PENDING.get(level.dimension());
        if (pending == null || !pending.remove(pos.toLong())) return;
        LevelChunk chunk = TerrainWriter.fullChunk(level, pos.x, pos.z);
        if (chunk == null) return;
        var players = level.getChunkSource().chunkMap.getPlayers(pos, false);
        if (players.isEmpty()) return;
        var packet = new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null);
        for (ServerPlayer player : players) player.connection.send(packet);
        sent++;
    }

    /** Chunks queued and chunk packets sent since the server started (diagnostics). */
    static long[] counters() { return new long[]{queued, sent}; }

    /** Drops what is queued (server stop). */
    static void clear() {
        PENDING.clear();
        sent = 0;
        queued = 0;
    }
}
