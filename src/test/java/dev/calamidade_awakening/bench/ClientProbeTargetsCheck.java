package dev.calamidade_awakening.bench;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.21.x: the {@code /autobenchmark} client probes inject with {@code require = 0}, so a renamed target would silently
 * measure nothing, and a changed return type would break the injection. This check reads the Minecraft class files on
 * the test classpath (without loading them) and requires each target method to exist once with the descriptor the
 * mixin names. Skipped, with a message, when Minecraft is not on the classpath (local runs with stand-ins), but never
 * on CI (the {@code CI} environment variable), where a missing Minecraft fails. Run by
 * {@code ./gradlew testCompute}.
 */
public final class ClientProbeTargetsCheck {
    private ClientProbeTargetsCheck() {}

    /** Class, method name, descriptor: kept equal to the strings in the five *BenchMixin classes. */
    static final String[][] TARGETS = {
        {"net/minecraft/client/renderer/LevelRenderer", "compileSections", "(Lnet/minecraft/client/Camera;)V"},
        {"net/minecraft/client/renderer/chunk/SectionRenderDispatcher", "uploadAllPendingUploads", "()V"},
        {"net/minecraft/world/level/lighting/LevelLightEngine", "runLightUpdates", "()I"},
        {"net/minecraft/client/multiplayer/ClientLevel", "pollLightUpdates", "()V"},
        {"net/minecraft/client/multiplayer/ClientPacketListener", "handleBlockUpdate", "(Lnet/minecraft/network/protocol/game/ClientboundBlockUpdatePacket;)V"},
        {"net/minecraft/client/multiplayer/ClientPacketListener", "handleChunkBlocksUpdate", "(Lnet/minecraft/network/protocol/game/ClientboundSectionBlocksUpdatePacket;)V"},
        {"net/minecraft/client/multiplayer/ClientPacketListener", "handleLightUpdatePacket", "(Lnet/minecraft/network/protocol/game/ClientboundLightUpdatePacket;)V"},
        {"net/minecraft/client/multiplayer/ClientPacketListener", "handleLevelChunkWithLight", "(Lnet/minecraft/network/protocol/game/ClientboundLevelChunkWithLightPacket;)V"},
    };

    public static void main(String[] args) { run(); }

    public static void run() {
        ClassLoader loader = ClientProbeTargetsCheck.class.getClassLoader();
        if (loader.getResource("net/minecraft/client/Minecraft.class") == null) {
            // On CI Minecraft must be there: a skip would let a renamed target measure nothing unnoticed.
            if (System.getenv("CI") != null) throw new AssertionError("FAIL: no Minecraft on the test classpath on CI");
            System.out.println("ClientProbeTargetsCheck SKIPPED (no Minecraft on the classpath)");
            return;
        }
        List<String> failures = new ArrayList<>();
        for (String[] t : TARGETS) {
            List<String> found;
            try (InputStream in = loader.getResourceAsStream(t[0] + ".class")) {
                if (in == null) {
                    failures.add("class " + t[0] + " not found");
                    continue;
                }
                found = descriptors(in, t[1]);
            } catch (IOException e) {
                throw new AssertionError("FAIL: cannot read " + t[0], e);
            }
            if (!found.equals(List.of(t[2]))) failures.add(t[0] + "." + t[1] + " expected " + t[2] + ", found " + found);
        }
        if (!failures.isEmpty()) throw new AssertionError("FAIL: " + String.join("; ", failures));
        System.out.println("ClientProbeTargetsCheck PASS (" + TARGETS.length + " targets)");
    }

    /** Descriptors of every method called {@code name} in a class file. */
    static List<String> descriptors(InputStream raw, String name) throws IOException {
        DataInputStream in = new DataInputStream(raw);
        if (in.readInt() != 0xCAFEBABE) throw new IOException("not a class file");
        in.readUnsignedShort();
        in.readUnsignedShort();
        int count = in.readUnsignedShort();
        String[] utf = new String[count];
        for (int i = 1; i < count; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1 -> utf[i] = in.readUTF();
                case 3, 4 -> in.readInt();
                case 5, 6 -> { in.readLong(); i++; }
                case 7, 8, 16, 19, 20 -> in.readUnsignedShort();
                case 9, 10, 11, 12, 17, 18 -> in.readInt();
                case 15 -> { in.readUnsignedByte(); in.readUnsignedShort(); }
                default -> throw new IOException("constant tag " + tag);
            }
        }
        in.readUnsignedShort();
        in.readUnsignedShort();
        in.readUnsignedShort();
        int interfaces = in.readUnsignedShort();
        for (int i = 0; i < interfaces; i++) in.readUnsignedShort();
        int fields = in.readUnsignedShort();
        for (int i = 0; i < fields; i++) { in.readUnsignedShort(); in.readUnsignedShort(); in.readUnsignedShort(); skipAttributes(in); }
        List<String> out = new ArrayList<>();
        int methods = in.readUnsignedShort();
        for (int i = 0; i < methods; i++) {
            in.readUnsignedShort();
            String n = utf[in.readUnsignedShort()];
            String d = utf[in.readUnsignedShort()];
            skipAttributes(in);
            if (name.equals(n)) out.add(d);
        }
        return out;
    }

    private static void skipAttributes(DataInputStream in) throws IOException {
        int n = in.readUnsignedShort();
        for (int i = 0; i < n; i++) {
            in.readUnsignedShort();
            in.skipNBytes(in.readInt() & 0xFFFFFFFFL);
        }
    }
}
