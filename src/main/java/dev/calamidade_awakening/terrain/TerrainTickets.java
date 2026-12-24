package dev.calamidade_awakening.terrain;

import dev.calamidade_awakening.api.TerrainPlan;
import dev.calamidade_awakening.api.v1.TerrainProgression;
import dev.calamidade_awakening.config.ServerConfig;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/**
 * Chunk tickets of the terrain edits that take more than one tick (0.16.6): a progressive front or a large commit keeps
 * the chunks it will write <b>loaded</b> until it ends, so a player walking away does not leave half a crater behind.
 * Bounded and conservative:
 * <ul>
 *   <li>only chunks that are already loaded and FULL when the commit starts get a ticket: never loads or generates a
 *   chunk (a region ticket of radius 0, level 33, on a chunk that is already FULL changes nothing but its lifetime);</li>
 *   <li>at most {@code terrainChunkTickets} chunks for the whole server (config); beyond it a job simply has fewer
 *   tickets (its unloaded sections are skipped, as before 0.16.6);</li>
 *   <li>every ticket is released when the job finishes, is halted, cancelled or fails, and the ticket type has a
 *   lifespan of {@value #LIFESPAN} ticks as a guard against leaks; the server drops all tickets when it stops.</li>
 * </ul>
 */
final class TerrainTickets {
    /** Ticket lifespan, ticks: the longest progression and delay plus two minutes. */
    static final int LIFESPAN = TerrainProgression.MAX_DURATION + TerrainProgression.MAX_DELAY + 2400;
    static final TicketType<Long> TYPE = TicketType.create("calamidade_terrain", Long::compare, LIFESPAN);
    private static int held;

    private final ServerLevel level;
    private final long id;
    private final LongArrayList chunks = new LongArrayList();
    /** (0.22.x) Chunks that were not loaded when the job started and that its tickets are loading. */
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet loading = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    private TerrainTickets(ServerLevel level, long id) {
        this.level = level;
        this.id = id;
    }

    /** Tickets for the loaded chunks of a plan, within the global cap (none when the cap is 0 or exhausted). */
    static TerrainTickets hold(ServerLevel level, long id, TerrainPlan plan) { return hold(level, id, plan, false); }

    /**
     * Tickets for the chunks of a plan within the global cap. With {@code load} (0.22.x, {@code terrainLoadChunks}) a
     * chunk that is not loaded gets a ticket too, which loads it (generating it if it never was); loaded chunks come
     * first, so the cap is spent on them before far land. {@link #loading} tells the commit which sections to retry.
     */
    static TerrainTickets hold(ServerLevel level, long id, TerrainPlan plan, boolean load) {
        TerrainTickets tickets = new TerrainTickets(level, id);
        int cap = TerrainWorks.chunkTickets();
        if (cap <= 0) return tickets;
        LongLinkedOpenHashSet wanted = new LongLinkedOpenHashSet();
        for (TerrainPlan.Section s : plan.sections()) wanted.add(ChunkPos.asLong(s.x(), s.z()));
        // With load, the chunks that are not loaded come first: without a ticket they would be skipped, while the
        // loaded ones near the player usually stay loaded anyway.
        LongArrayList loaded = new LongArrayList(), missing = new LongArrayList();
        for (long key : wanted) (TerrainWriter.fullChunk(level, ChunkPos.getX(key), ChunkPos.getZ(key)) == null ? missing : loaded).add(key);
        if (load) {
            for (int i = 0; i < missing.size() && held < cap; i++) {
                long key = missing.getLong(i);
                level.getChunkSource().addRegionTicket(TYPE, new ChunkPos(ChunkPos.getX(key), ChunkPos.getZ(key)), 0, id);
                tickets.chunks.add(key);
                tickets.loading.add(key);
                held++;
            }
        }
        for (int i = 0; i < loaded.size() && held < cap; i++) {
            long key = loaded.getLong(i);
            level.getChunkSource().addRegionTicket(TYPE, new ChunkPos(ChunkPos.getX(key), ChunkPos.getZ(key)), 0, id);
            tickets.chunks.add(key);
            held++;
        }
        return tickets;
    }

    /** Chunks this job keeps loaded. */
    int size() { return chunks.size(); }

    /** (0.22.x) True when this job's ticket is loading the chunk (it was not loaded when the job started). */
    boolean loading(long chunk) { return loading.contains(chunk); }

    /** (0.22.x) Chunks the tickets were asked to load. */
    int loadingCount() { return loading.size(); }

    /** Releases every ticket (idempotent). */
    void release() {
        for (int i = 0; i < chunks.size(); i++) {
            long key = chunks.getLong(i);
            level.getChunkSource().removeRegionTicket(TYPE, new ChunkPos(ChunkPos.getX(key), ChunkPos.getZ(key)), 0, id);
        }
        held -= chunks.size();
        chunks.clear();
    }

    /** Tickets held by all jobs (diagnostics). */
    static int held() { return held; }

    /** The server stopped: its chunk map dropped every ticket. */
    static void reset() { held = 0; }
}
