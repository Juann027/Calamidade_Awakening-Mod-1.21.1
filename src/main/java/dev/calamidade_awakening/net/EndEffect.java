package dev.calamidade_awakening.net;

import dev.calamidade_awakening.CalamidadeAwakening;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record EndEffect(long order, EndReason reason) implements CustomPacketPayload {
    @Override public Type<EndEffect> type() { return PACKET.type(); }

    public static final Net.Channel<EndEffect> PACKET = Net.packet(
        ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "end_effect_v2"),
        (packet, buf) -> buf.writeLong(packet.order).writeByte(packet.reason.code()),
        buf -> new EndEffect(buf.readLong(), EndReason.decode(buf.readUnsignedByte())));
}
