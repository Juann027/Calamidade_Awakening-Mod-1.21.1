package dev.calamidade_awakening.client;

import dev.calamidade_awakening.net.CastRequest;
import dev.calamidade_awakening.net.Net;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;

/** The only upstream channel. No client linkage in the common registrar. */
public final class ClientNet {
    private ClientNet() {}

    public static boolean canSend(Net.Channel<CastRequest> channel) {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(channel.type());
    }

    public static void send(CastRequest request) { PacketDistributor.sendToServer(request); }
}
