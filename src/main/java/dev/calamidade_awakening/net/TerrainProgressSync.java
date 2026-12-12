package dev.calamidade_awakening.net;

import dev.calamidade_awakening.CalamidadeAwakening;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * Job clock of a progressive terrain edit (0.16.6), channel {@code terrain_progress_v1}. Clients derive the front from
 * the commit tick of {@link TerrainSync#COMMITTED} and the edit's {@code TerrainProgression}, assuming the job clock
 * advances one tick per game tick. This packet corrects that assumption, <b>only when the state changes</b> (never per
 * tick): the job was paused or resumed, it fell behind its schedule by a noticeable amount or caught up again
 * (backpressure; at most one correction per second), it finished, or it was halted or cancelled. It carries the job
 * clock at a game tick; while {@link #RUNNING}, the client advances it from there. Also sent to late arrivals.
 *
 * <p>Run the same engine version on the server and every client: a 0.16.5 client does not register this channel and
 * simply draws the front on the uncorrected schedule.
 */
public record TerrainProgressSync(long order, int index, int state, long tick, int clock) implements CustomPacketPayload {
    @Override public Type<TerrainProgressSync> type() { return PACKET.type(); }

    /** The job clock advances from {@code clock} at {@code tick}. */
    public static final int RUNNING = 1;
    /** Paused at {@code clock}. */
    public static final int PAUSED = 2;
    /** The front finished: progress 1. */
    public static final int DONE = 3;
    /** Halted or cancelled at {@code clock}: the front stays there. */
    public static final int HALTED = 4;

    public static final Net.Channel<TerrainProgressSync> PACKET = Net.packet(
        ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "terrain_progress_v1"), TerrainProgressSync::write, TerrainProgressSync::read);

    void write(FriendlyByteBuf buf) {
        buf.writeLong(order);
        buf.writeVarInt(index);
        buf.writeByte(state);
        buf.writeLong(tick);
        buf.writeVarInt(Math.max(0, clock));
    }

    static TerrainProgressSync read(FriendlyByteBuf buf) {
        long order = buf.readLong();
        int index = buf.readVarInt();
        int state = buf.readByte();
        long tick = buf.readLong();
        int clock = buf.readVarInt();
        if (index < 0 || index >= dev.calamidade_awakening.api.v1.TerrainEdit.MAX_PER_EFFECT || state < RUNNING || state > HALTED)
            throw new IllegalArgumentException("Invalid terrain progress");
        return new TerrainProgressSync(order, index, state, tick, Math.max(0, clock));
    }
}
