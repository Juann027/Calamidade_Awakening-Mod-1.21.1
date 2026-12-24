package dev.calamidade_awakening.teste;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Unattended {@code /autobenchmark} in a real client ({@code calamidade.teste=autobench}), so the bench can run on CI
 * without the owner at the keyboard. It waits for the world and the chunks around the player, stands the player on open
 * ground facing south, runs each command of {@code calamidade.autobench.runs} (separated by {@code ;}, each the
 * arguments after {@code /autobenchmark}) one after another, waits for each report in {@code calamidade_bench/}, copies
 * every report into {@code calamidade-autobench.txt} and quits. On CI the client renders in software (Mesa llvmpipe):
 * server ticks and the client's light and packet work are CPU work and comparable between rows of one run; frame rates
 * are not those of a real graphics card.
 */
final class AutobenchScript implements Runnable {
    private static final Path REPORT = Path.of("calamidade-autobench.txt");
    private static final Path BENCH = Path.of("calamidade_bench");
    private static boolean started;

    private final Minecraft mc = Minecraft.getInstance();

    static void register() {
        // With the vfx-sample in mods/, the world prompts once for its laboratory dimension: skip the prompt.
        RoteiroAtlas.acceptLabDimension();
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            Minecraft mc = Minecraft.getInstance();
            if (started || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
            started = true;
            Thread thread = new Thread(new AutobenchScript(), "Calamidade autobench on CI");
            thread.setDaemon(true);
            thread.start();
        });
    }

    @Override
    public void run() {
        try {
            write("# Calamidade_Awakening: unattended autobenchmark, " + java.time.LocalDateTime.now(), false);
            write("# renderer " + onClient(() -> org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER)), true);
            prepare();
            String runs = System.getProperty("calamidade.autobench.runs", "ci 1 scale;cichunks 1 scale chunks");
            for (String args : runs.split(";")) {
                args = args.trim();
                if (args.startsWith("/")) watch(args.substring(1));
                else if (!args.isEmpty()) bench(args);
            }
            write("END autobench", true);
        } catch (Throwable failure) {
            line("FAIL " + failure);
            failure.printStackTrace();
        } finally {
            mc.execute(mc::stop);
        }
    }

    private void prepare() throws Exception {
        ticks(40);
        onServer(() -> {
            server().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server());
            server().getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server());
            server().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server());
            level().setDayTime(6000);
            server().getPlayerList().op(player().getGameProfile());
            player().setGameMode(GameType.CREATIVE);
            player().getAbilities().flying = true;
            player().onUpdateAbilities();
            var spawn = level().getSharedSpawnPos();
            int y = level().getHeight(Heightmap.Types.MOTION_BLOCKING, spawn.getX(), spawn.getZ());
            // Facing south (+Z), a little down, two blocks above the ground: the bench sites lie ahead.
            player().teleportTo(level(), spawn.getX() + .5, y + 2, spawn.getZ() + .5, 0, 20);
        });
        onClient(() -> { mc.options.hideGui = false; mc.options.pauseOnLostFocus = false; return null; });
        ticks(100);
        long t0 = System.currentTimeMillis();
        // The scale suite reaches about 330 blocks ahead (south): wait until the server holds that ground.
        boolean loaded = waitMs(this::groundAheadLoaded, TimeUnit.MINUTES.toMillis(25));
        line("# ground 352 blocks ahead " + (loaded ? "loaded" : "NOT loaded") + " after " + (System.currentTimeMillis() - t0) / 1000 + " s");
        boolean all = waitMs(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), TimeUnit.MINUTES.toMillis(10));
        line("# chunks around the player " + (all ? "rendered" : "not all rendered") + " after "
            + (System.currentTimeMillis() - t0) / 1000 + " s");
        ticks(200);
    }

    private void bench(String args) throws Exception {
        Set<Path> before = reports();
        line("# /autobenchmark " + args);
        int result = command(() -> server().getCommands().getDispatcher()
            .execute("autobenchmark " + args, source()));
        if (result <= 0) {
            line("FAIL /autobenchmark " + args + " did not start (" + result + "); see the log for its message");
            return;
        }
        long t0 = System.currentTimeMillis();
        Path report = null;
        long limit = t0 + TimeUnit.MINUTES.toMillis(Long.getLong("calamidade.autobench.minutes", 90));
        int shot = 0;
        while (report == null && System.currentTimeMillis() < limit) {
            Thread.sleep(2000);
            Set<Path> now = reports();
            now.removeAll(before);
            if (!now.isEmpty()) report = now.iterator().next();
            // A picture every two minutes, to see what the bench left on screen.
            if ((System.currentTimeMillis() - t0) / 120_000 > shot) {
                shot++;
                screenshot(args.split(" ")[0] + "-" + shot);
            }
        }
        if (report == null) {
            line("FAIL /autobenchmark " + args + " wrote no report in time");
            command(() -> server().getCommands().getDispatcher().execute("autobenchmark stop", source()));
            return;
        }
        Thread.sleep(1000);
        line("# report " + report.getFileName() + " after " + (System.currentTimeMillis() - t0) / 1000 + " s");
        for (String l : Files.readAllLines(report, StandardCharsets.UTF_8)) line(l);
        ticks(100);
    }

    /**
     * Runs a command (an effect of the vfx-sample, say) and takes a picture every {@code every} milliseconds for
     * {@code seconds}: {@code "/vfxsample starfall|24|400"}. The pictures go to screenshots/ for a look at the visuals.
     */
    private void watch(String spec) throws Exception {
        String[] parts = spec.split("\\|");
        String command = parts[0].trim();
        int seconds = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 20;
        int every = parts.length > 2 ? Integer.parseInt(parts[2].trim()) : 500;
        line("# /" + command + " (pictures every " + every + " ms for " + seconds + " s)");
        // Effects at The Shooting Star's scale need a larger volume limit, and look as intended with whole-chunk sends.
        // Set through the engine's own bench switches: writing the config values by reflection did not reach the
        // edits (both hero effects stayed uncarved in the pictures while the small heroes carved).
        onServer(() -> {
            dev.calamidade_awakening.terrain.TerrainWorks.benchMaxVolume(50_000_000);   // 0.22.x: room for /vfxsample railgun
            dev.calamidade_awakening.terrain.TerrainWorks.benchChunkPackets(true);
            // The settings the owner is asked to try: commits that start when ready as well.
            dev.calamidade_awakening.terrain.TerrainWorks.benchCommitWhenReady(true);
            // 0.22.x: and the adaptive budget (terrainMillisPerTick 15), which a Railgun-class edit needs to finish in
            // seconds rather than a minute.
            dev.calamidade_awakening.terrain.TerrainWorks.benchMillisPerTick(15);
        });
        // Watch from above (70 blocks over the ground, looking down 35 degrees: the view's centre meets the ground about
        // 100 blocks ahead, where the hero effects land), so trees do not hide the impact.
        onServer(() -> {
            var spawn = level().getSharedSpawnPos();
            int y = level().getHeight(Heightmap.Types.MOTION_BLOCKING, spawn.getX(), spawn.getZ());
            player().teleportTo(level(), spawn.getX() + .5, y + 70, spawn.getZ() + .5, 0, 35);
        });
        // Pin the visual profile to HIGH: software rendering runs at a few frames a second, and AUTO would drop to LOW
        // (which leaves out layers), so the pictures would not show the effect as a graphics card draws it.
        onClient(() -> {
            dev.calamidade_awakening.client.ClientHooks.coordinator().select(dev.calamidade_awakening.api.QualityMode.HIGH);
            return null;
        });
        ticks(60);
        int result = command(() -> server().getCommands().getDispatcher().execute(command, source()));
        if (result <= 0) {
            line("FAIL /" + command + " did not start (" + result + ")");
            return;
        }
        long t0 = System.currentTimeMillis();
        String name = command.replaceAll("[^A-Za-z0-9]+", "-");
        int shot = 0;
        // A watchdog: while a picture has waited more than 2 s for a frame, log where the render and server threads
        // are (top frames), once a second, so a long stall names its code.
        final long[] waiting = {0};
        Thread watchdog = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try { Thread.sleep(1000); } catch (InterruptedException stop) { return; }
                long since = waiting[0];
                if (since == 0 || System.currentTimeMillis() - since < 2000) continue;
                for (var entry : Thread.getAllStackTraces().entrySet()) {
                    String thread = entry.getKey().getName();
                    if (!thread.equals("Render thread") && !thread.equals("Server thread")) continue;
                    StringBuilder top = new StringBuilder();
                    var frames = entry.getValue();
                    for (int i = 0; i < Math.min(14, frames.length); i++) top.append(" < ").append(frames[i]);
                    line("#   stall " + (System.currentTimeMillis() - since) + " ms · " + thread + top);
                }
            }
        }, "Calamidade autobench watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
        while (System.currentTimeMillis() - t0 < seconds * 1000L) {
            long due = t0 + (long) shot * every;
            long wait = due - System.currentTimeMillis();
            if (wait > 0) Thread.sleep(wait);
            long s0 = System.currentTimeMillis();
            waiting[0] = s0;
            screenshot(String.format(java.util.Locale.ROOT, "%s-%03d-t%05d", name, shot, s0 - t0));
            waiting[0] = 0;
            long took = System.currentTimeMillis() - s0;
            // Where the time goes: a picture waits for the next frame, so a long wait is a long frame.
            line(String.format(java.util.Locale.ROOT, "#   t %5.1f s · picture waited %d ms · fps %d · server tick %.1f ms",
                (s0 - t0) / 1000.0, took, mc.getFps(), server().getAverageTickTimeNanos() / 1e6));
            shot++;
        }
        watchdog.interrupt();
        line("# " + shot + " pictures of /" + command + "; fps now " + onClient(() -> mc.getFps()));
        // What the terrain engine did with the effect's edits (refusals, blocks written, sections carved whole).
        for (String stat : onServer(() -> dev.calamidade_awakening.terrain.TerrainWorks.stats(server())))
            line("# terrain " + stat);
        ticks(60);
    }

    private boolean groundAheadLoaded() {
        try {
            return onServer(() -> {
                var p = player().blockPosition();
                for (int dz = 0; dz <= 352; dz += 16)
                    for (int dx = -160; dx <= 160; dx += 32)
                        if (!level().getChunkSource().hasChunk((p.getX() + dx) >> 4, (p.getZ() + dz) >> 4)) return false;
                return true;
            });
        } catch (Exception failure) {
            return false;
        }
    }

    /** A command source that copies the command's feedback into the report. */
    private net.minecraft.commands.CommandSourceStack source() {
        var output = new net.minecraft.commands.CommandSource() {
            @Override public void sendSystemMessage(net.minecraft.network.chat.Component message) { line("# > " + message.getString()); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        };
        return player().createCommandSourceStack().withSource(output);
    }

    private Set<Path> reports() throws IOException {
        if (!Files.isDirectory(BENCH)) return new HashSet<>();
        try (Stream<Path> files = Files.list(BENCH)) {
            Set<Path> out = new HashSet<>();
            files.filter(p -> p.getFileName().toString().startsWith("autobench-")).forEach(out::add);
            return out;
        }
    }

    private void screenshot(String name) {
        try {
            onClient(() -> { Screenshot.grab(mc.gameDirectory, "autobench-" + name + ".png", mc.getMainRenderTarget(), (Component c) -> {}); return null; });
        } catch (Exception ignored) {
            // A missed picture does not stop the bench.
        }
    }

    private MinecraftServer server() { return mc.getSingleplayerServer(); }

    private ServerLevel level() { return server().overworld(); }

    private ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    private <T> T onServer(Supplier<T> task) throws Exception { return server().submit(task).get(120, TimeUnit.SECONDS); }

    private void onServer(Runnable task) throws Exception { server().submit(task).get(120, TimeUnit.SECONDS); }

    private interface Command { int run() throws Exception; }

    private int command(Command task) throws Exception {
        return server().submit(() -> {
            try {
                return task.run();
            } catch (Exception failure) {
                line("# command error: " + failure.getMessage());
                return -1;
            }
        }).get(120, TimeUnit.SECONDS);
    }

    private <T> T onClient(Supplier<T> task) throws Exception { return mc.submit(task).get(120, TimeUnit.SECONDS); }

    private boolean onClientQuiet(Supplier<Boolean> task) {
        try {
            return onClient(task);
        } catch (Exception failure) {
            return false;
        }
    }

    private void ticks(int n) throws InterruptedException {
        int target = server().getTickCount() + n;
        while (server().getTickCount() < target) Thread.sleep(5);
    }

    private static boolean waitMs(java.util.function.BooleanSupplier condition, long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (condition.getAsBoolean()) return true;
            Thread.sleep(500);
        }
        return false;
    }

    private static void line(String text) {
        System.out.println("[AUTOBENCH] " + text);
        write(text, true);
    }

    private static synchronized void write(String text, boolean append) {
        try {
            Files.writeString(REPORT, text + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                append ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException failure) {
            System.out.println("[AUTOBENCH] report not written: " + failure);
        }
    }
}
