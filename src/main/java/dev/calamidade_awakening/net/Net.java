package dev.calamidade_awakening.net;

import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import net.neoforged.neoforge.network.registration.HandlerThread;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Required NeoForge play channels. Only client setup supplies the client callbacks. */
public final class Net {
    private Net() {}

    static final String PROTOCOL = "0.19.2";

    public static final class Channel<T extends CustomPacketPayload> {
        private final CustomPacketPayload.Type<T> type;
        private final StreamCodec<FriendlyByteBuf, T> codec;
        private volatile IPayloadHandler<T> receiver;

        private Channel(ResourceLocation id, BiConsumer<T, FriendlyByteBuf> write, Function<FriendlyByteBuf, T> read) {
            type = new CustomPacketPayload.Type<>(id);
            codec = StreamCodec.ofMember(write::accept, read::apply);
        }

        public CustomPacketPayload.Type<T> type() { return type; }
        StreamCodec<FriendlyByteBuf, T> codec() { return codec; }

        private void register(PayloadRegistrar registrar) {
            registrar.playToClient(type, codec, (message, context) -> {
                var handler = receiver;
                if (handler == null) throw new IllegalStateException("Missing client receiver " + type.id());
                handler.handle(message, context);
            });
        }
    }

    static <T extends CustomPacketPayload> Channel<T> packet(ResourceLocation id,
            BiConsumer<T, FriendlyByteBuf> write, Function<FriendlyByteBuf, T> read) {
        return new Channel<>(id, write, read);
    }

    public static <T extends CustomPacketPayload> void receive(Channel<T> channel, IPayloadHandler<T> receiver) {
        synchronized (channel) {
            if (channel.receiver != null) throw new IllegalStateException("Duplicate handler " + channel.type.id());
            channel.receiver = java.util.Objects.requireNonNull(receiver);
        }
    }

    static boolean finite(net.minecraft.world.phys.Vec3 point) {
        return Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(PROTOCOL).executesOn(HandlerThread.MAIN);
        registrar.playToServer(CastRequest.PACKET.type(), CastRequest.PACKET.codec(), (request, context) -> {
            if (context.player() instanceof ServerPlayer player && player.isAlive() && !player.isSpectator()
                    && Float.isFinite(request.power()) && request.visual() != -1)
                dev.calamidade_awakening.item.AbilityBackend.INSTANCE.cast(player, request.visual(), request.power());
        });
        StageEvent.PACKET.register(registrar);
        EndEffect.PACKET.register(registrar);
        ReleaseEffect.PACKET.register(registrar);
        TerrainSync.PACKET.register(registrar);
        TerrainProgressSync.PACKET.register(registrar);
        WorldEventSync.PACKET.register(registrar);
        WorldEventEnd.PACKET.register(registrar);
        SkyProfileSync.PACKET.register(registrar);
        BossSync.PACKET.register(registrar);
        LiveList.PACKET.register(registrar);
    }

    public static boolean canSend(ServerPlayer player, Channel<?> channel) {
        return player.connection != null && player.connection.hasChannel(channel.type);
    }

    public static void send(ServerPlayer player, CustomPacketPayload packet) {
        PacketDistributor.sendToPlayer(player, packet);
    }
}
