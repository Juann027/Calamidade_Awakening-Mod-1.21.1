package dev.calamidade_awakening.net;

import dev.calamidade_awakening.CalamidadeAwakening;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** End of a global event (0.12.0, channel {@code world_end_v1}): stop, natural end or a player that stops seeing it. */
public record WorldEventEnd(long key) implements CustomPacketPayload {
    @Override public Type<WorldEventEnd> type() { return PACKET.type(); }

    public static final Net.Channel<WorldEventEnd> PACKET = Net.packet(
        ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "world_end_v1"),
        (packet, buf) -> buf.writeLong(packet.key), buf -> new WorldEventEnd(buf.readLong()));
}
