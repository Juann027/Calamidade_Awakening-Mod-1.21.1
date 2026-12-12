package dev.calamidade_awakening.net;

import cyou.rimuru.rimulib.mc1211.api.NetApi;
import cyou.rimuru.rimulib.mc1211.net.RimuPacket;
import dev.calamidade_awakening.CalamidadeAwakening;
import net.minecraft.resources.ResourceLocation;

public record EndEffect(long order, EndReason reason) {
    public static final RimuPacket<EndEffect> PACKET = NetApi.packet(
        ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "end_effect_v2"), EndEffect.class,
        (packet, buf) -> buf.writeLong(packet.order).writeByte(packet.reason.code()),
        buf -> new EndEffect(buf.readLong(), EndReason.decode(buf.readUnsignedByte())));
}
