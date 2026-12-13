package example.vfxsample;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** A local, real-time replay. Samples include ordinary game work, but exclude our own PNG and report writes. */
@EventBusSubscriber(modid = "vfxsample", value = Dist.CLIENT)
public final class VisualBenchmark {
    private record Scene(String name, String lab, String demo, int seconds) {}
    private static final List<Scene> SCENES = List.of(
        new Scene("idle", "", "", 5),
        new Scene("orbit", "trail", "orbit", 6),
        new Scene("stress", "trail", "stress 64", 6),
        new Scene("hero", "impact", "hero", 7),
        new Scene("station", "space", "station", 9),
        new Scene("ultimate", "camera", "ultimate", 10));
    private static VisualBenchmark active;
    private final ClientLevel world;
    private final Path folder;
    private final List<String> report = new ArrayList<>();
    private final StringBuilder csv = new StringBuilder("scene,frame,elapsed_ns,frame_ns\n");
    private final double[] times = new double[65536];
    private int index, count;
    private long begin, last, pausedAt;
    private boolean launched, captured;
    private double worstP95;
    private String slowest = "";

    private VisualBenchmark(Minecraft mc) throws IOException {
        world = mc.level;
        Path root = mc.gameDirectory.toPath().resolve("calamidade_bench");
        Files.createDirectories(root);
        String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        folder = Files.createTempDirectory(root, "vfx-" + date + "-");
        report.add("VFX Sample 1.21.0 | " + mc.getMainRenderTarget().viewWidth + "x" + mc.getMainRenderTarget().viewHeight
            + " | FPS cap " + mc.options.framerateLimit().get() + " | VSync " + mc.options.enableVsync().get());
        report.add("Requested native camera=" + Boolean.getBoolean("calamidade.nativeCamera")
            + " post=" + Boolean.getBoolean("calamidade.nativePost"));
        report.add("Performance samples only. Check PNGs for visual correctness.");
        begin = System.nanoTime();
    }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("vfxbench").executes(ctx -> start())
            .then(Commands.literal("stop").executes(ctx -> {
                if (active == null) return message("Nenhum benchmark em andamento.");
                active.end("CANCELLED");
                return 1;
            })));
    }

    private static int message(String text) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("[VFX] " + text), false);
        return 0;
    }

    private static int start() {
        Minecraft mc = Minecraft.getInstance();
        if (active != null) return message("Teste em andamento. Use /vfxbench stop para cancelar.");
        if (!mc.hasSingleplayerServer() || mc.player == null || mc.level == null || !mc.player.hasPermissions(2))
            return message("Use um mundo solo com comandos habilitados.");
        try {
            active = new VisualBenchmark(mc);
            message("Benchmark iniciado. Fique parado por cerca de 45 s. Para cancelar, use /vfxbench stop.");
            return 1;
        } catch (IOException failure) {
            return message("Falha ao criar pasta de resultados. " + failure.getMessage());
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (active != null) active.end("DISCONNECTED");
    }

    @SubscribeEvent
    public static void rendered(RenderFrameEvent.Post event) {
        if (active == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != active.world || mc.player == null || mc.getConnection() == null || mc.player.isDeadOrDying()) {
            active.end("INTERRUPTED");
            return;
        }
        if (mc.isPaused()) {
            if (active.pausedAt == 0) active.pausedAt = System.nanoTime();
            active.last = 0;
            return;
        }
        try {
            active.advance(mc);
        } catch (IOException | RuntimeException failure) {
            if (active != null) active.end("ERROR " + failure.getMessage());
        }
    }

    private void advance(Minecraft mc) throws IOException {
        Scene scene = SCENES.get(index);
        long now = System.nanoTime();
        if (pausedAt != 0) {
            begin += now - pausedAt;
            pausedAt = 0;
        }
        if (!launched) {
            if (now - begin < 1_500_000_000L) return;
            if (!scene.lab.isEmpty()) mc.getConnection().sendCommand("vfxsample " + scene.lab + " " + scene.demo);
            launched = true;
            begin = now;
            return;
        }
        long elapsed = now - begin;
        if (elapsed < 1_000_000_000L) return;
        if (last != 0 && count < times.length) {
            long delta = now - last;
            times[count++] = delta / 1e6;
            csv.append(scene.name).append(',').append(count).append(',').append(elapsed).append(',').append(delta).append('\n');
        }
        last = now;
        if (!captured && elapsed >= 3_500_000_000L) {
            try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(folder.resolve(scene.name + ".png"));
            }
            captured = true;
            last = 0;
        }
        if (elapsed < scene.seconds * 1_000_000_000L) return;
        stopScene(mc);
        summarize(scene);
        if (++index == SCENES.size()) {
            end("COMPLETE");
            return;
        }
        count = 0;
        captured = false;
        last = 0;
        begin = System.nanoTime();
    }

    private void summarize(Scene scene) {
        if (count == 0) {
            report.add(scene.name + " | insufficient samples");
            return;
        }
        Arrays.sort(times, 0, count);
        double mean = Arrays.stream(times, 0, count).average().orElseThrow();
        double p95 = times[(int) Math.ceil(count * .95) - 1];
        if (p95 > worstP95) {
            worstP95 = p95;
            slowest = scene.name;
        }
        String line = String.format(Locale.ROOT, "%s | %.1f FPS | p95 %.2f ms | p99 %.2f ms | %d frames",
            scene.name, 1000 / mean, p95, times[(int) Math.ceil(count * .99) - 1], count);
        report.add(line);
        message(line);
    }

    private void stopScene(Minecraft mc) {
        if (!launched) return;
        launched = false;
        Scene scene = SCENES.get(index);
        if (mc.level == world && mc.getConnection() != null && !scene.lab.isEmpty())
            mc.getConnection().sendCommand("vfxsample " + scene.lab + " stop");
    }

    private void end(String status) {
        active = null;
        stopScene(Minecraft.getInstance());
        report.add(status);
        try {
            Files.writeString(folder.resolve("frames.csv"), csv);
            Files.write(folder.resolve("summary.txt"), report);
            if (!slowest.isEmpty()) message(String.format(Locale.ROOT, "Maior p95 em %s (%.2f ms)", slowest, worstP95));
            message(status + " | calamidade_bench/" + folder.getFileName());
        } catch (IOException failure) {
            message("Erro ao salvar resultados. " + failure.getMessage());
        }
    }
}
