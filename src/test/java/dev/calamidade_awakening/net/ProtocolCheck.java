package dev.calamidade_awakening.net;

import dev.calamidade_awakening.api.v1.WorldEvents;
import io.netty.buffer.Unpooled;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Exercise the registered codecs without a game connection, including ordered late arrival and two recipients. */
public final class ProtocolCheck {
    private final Set<ResourceLocation> types = new HashSet<>();
    private int bytes;

    public static void run() { new ProtocolCheck().exercise(); }

    private <T extends CustomPacketPayload> T round(Net.Channel<T> channel, T message) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            require(channel.type().equals(message.type()));
            channel.codec().encode(buf, message);
            bytes += buf.readableBytes();
            T result = channel.codec().decode(buf);
            require(!buf.isReadable() && result.type().equals(channel.type()));
            types.add(result.type().id());
            return result;
        } finally { buf.release(); }
    }

    private static void rejects(Net.Channel<?> channel, Consumer<FriendlyByteBuf> writer) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            writer.accept(buf);
            try { channel.codec().decode(buf); }
            catch (IllegalArgumentException | IndexOutOfBoundsException expected) { return; }
            throw new AssertionError("Accepted malformed " + channel.type().id());
        } finally { buf.release(); }
    }

    private void exercise() {
        var dimension = ResourceLocation.parse("minecraft:overworld");
        var caster = new UUID(1, 2);
        var start = new StageEvent(0, 41, 100, caster, dimension, Vec3.ZERO, 7);
        var request = new CastRequest(0, 1.25f);
        require(round(CastRequest.PACKET, request).equals(request));
        var first = new HashSet<Long>();
        var late = new HashSet<Long>();
        for (var peer : List.of(first, late)) {
            var event = round(StageEvent.PACKET, start);
            require(event.equals(start) && peer.add(event.order()) && !peer.add(event.order()));
            var release = round(ReleaseEffect.PACKET, new ReleaseEffect(41, 20));
            require(peer.contains(release.order()) && release.age() == 20);
            var edit = round(TerrainSync.PACKET, TerrainSync.committed(41, 0, 106, Vec3.ZERO, 12, 0));
            var progress = round(TerrainProgressSync.PACKET, new TerrainProgressSync(41, 0, 2, 115, 9));
            require(edit.order() == progress.order() && edit.commitTick() + progress.clock() == progress.tick());
        }
        require(first.remove(round(EndEffect.PACKET, new EndEffect(41, EndReason.OUT_OF_RANGE)).order()));
        require(first.isEmpty() && late.contains(41L));
        require(Arrays.equals(round(LiveList.PACKET, new LiveList(new long[]{41})).orders(), new long[]{41}));
        require(late.remove(round(EndEffect.PACKET, new EndEffect(41, EndReason.STOP)).order()));
        var state = new WorldEventSync(12, "test:effect", WorldEvents.Scope.SERVER, dimension, Vec3.ZERO, 13, 4, -1, 1);
        require(round(WorldEventSync.PACKET, state).equals(state));
        require(round(WorldEventEnd.PACKET, new WorldEventEnd(12)).key() == state.key());
        var sky = new SkyProfileSync(dimension, "a", "b", 120, 30);
        require(round(SkyProfileSync.PACKET, sky).equals(sky));
        var boss = new BossSync(caster, false, "test", 0, 1, "boss", new float[]{.5f}, 1, 20, true);
        require(Arrays.equals(round(BossSync.PACKET, boss).marks(), boss.marks()));
        require(round(BossSync.PACKET, BossSync.removal(caster)).removed());
        require(types.size() == 11);
        rejects(CastRequest.PACKET, b -> { b.writeUtf("test:effect"); b.writeFloat(Float.NaN); });
        rejects(CastRequest.PACKET, b -> { b.writeUtf("BAD"); b.writeFloat(1); });
        rejects(LiveList.PACKET, b -> b.writeVarInt(LiveList.MAX + 1));
        rejects(LiveList.PACKET, b -> b.writeVarInt(-1));
        rejects(LiveList.PACKET, b -> b.writeVarInt(2));
        rejects(ReleaseEffect.PACKET, b -> { b.writeLong(41); b.writeVarLong(-1); });
        rejects(TerrainProgressSync.PACKET, b -> new TerrainProgressSync(41, 0, 9, 1, 0).write(b));
        rejects(TerrainSync.PACKET, b -> TerrainSync.structure(41, 0, 2, 2, 2, 0, 0, 0,
            new int[]{1}, new int[]{2}, new int[]{0}).write(b));
        rejects(StageEvent.PACKET, b -> {
            b.writeUtf("test:effect");
            new StageEvent(0, 41, 100, caster, dimension, new Vec3(0, Double.NaN, 0), 7).writeBody(b);
        });
        System.out.println("ProtocolCheck PASS: 11 channels, 9 malformed cases, two simulated peers, " + bytes + " payload bytes");
    }

    private static void require(boolean ok) {
        if (!ok) throw new AssertionError("Unexpected play payload");
    }
}
