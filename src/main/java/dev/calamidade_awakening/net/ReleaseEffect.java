package dev.calamidade_awakening.net;

import dev.calamidade_awakening.CalamidadeAwakening;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Release of a sustained instance (0.7.0). {@code age} is the real age, in ticks, at which the timeline jumps to its
 * release start. Sent to every recipient when released and right after the start event to late arrivals.
 */
public record ReleaseEffect(long order, long age) implements CustomPacketPayload {
    public ReleaseEffect {
        if (age < 0) throw new IllegalArgumentException("Negative release age");
    }

    @Override public Type<ReleaseEffect> type() { return PACKET.type(); }

    public static final Net.Channel<ReleaseEffect> PACKET = Net.packet(
        ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "release"),
        (packet, buf) -> { buf.writeLong(packet.order); buf.writeVarLong(packet.age); },
        buf -> new ReleaseEffect(buf.readLong(), buf.readVarLong()));
}
