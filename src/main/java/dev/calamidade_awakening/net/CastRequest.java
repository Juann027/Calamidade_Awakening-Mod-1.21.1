package dev.calamidade_awakening.net;

import dev.calamidade_awakening.CalamidadeAwakening;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import dev.calamidade_awakening.api.VisualKind;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record CastRequest(int visual, float power) implements CustomPacketPayload {
    @Override public Type<CastRequest> type() { return PACKET.type(); }

    public static final Net.Channel<CastRequest> PACKET = Net.packet(
        ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "request_v2"), CastRequest::write, CastRequest::read);

    private void write(FriendlyByteBuf buf) { buf.writeUtf(VisualKind.byId(visual).networkKey()); buf.writeFloat(power); }
    private static CastRequest read(FriendlyByteBuf buf) {
        String id = buf.readUtf(32767);
        float power = buf.readFloat();
        if (ResourceLocation.tryParse(id) == null || !Float.isFinite(power))
            throw new IllegalArgumentException("Malformed ability request");
        return new CastRequest(VisualKind.localId(id), power);
    }
}
