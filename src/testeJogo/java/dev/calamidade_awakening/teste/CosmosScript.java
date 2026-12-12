package dev.calamidade_awakening.teste;

import com.mojang.blaze3d.platform.NativeImage;
import dev.calamidade_awakening.api.QualityMode;
import dev.calamidade_awakening.client.ClientHooks;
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
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 0.16.9: focused Advanced Celestial Rendering validation in game, one client launch (xvfb-run -a ./gradlew
 * testCosmosGame), with the VFX Sample's Cosmos Laboratory: inactive cost (no body, no work), every demo (bodies counted,
 * the image changes, a capture, the release removes them), the sun/moon hosts, and a bounded comparison of the four
 * quality profiles under {@code stress 96} (bodies admitted, levels within the profile's cap, demotions, frame median and
 * p95, render-thread allocation). Report in {@code calamidade-cosmos.txt}. Software rendering (llvmpipe): counters and
 * image differences are checked; times are trends of this machine's CPU rasterizer and say nothing about a GPU.
 */
final class CosmosScript implements Runnable {
    private static final Path REPORT = Path.of("calamidade-cosmos.txt");
    private static boolean started;
    private final Minecraft mc = Minecraft.getInstance();
    private int passed, failed;

    private static final double[] FRAMES = new double[8192];
    private static final long[] ALLOC = new long[8192];
    private static volatile boolean recording;
    private static int frames;
    private static long lastNanos, lastAlloc;

    static void register() {
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ScreenEvent.Init.Post event) -> {
            String skip = Component.translatable("selectWorld.backupJoinSkipButton").getString();
            for (var item : event.getListenersList())
                if (item instanceof net.minecraft.client.gui.components.Button button && button.getMessage().getString().equals(skip)) {
                    Minecraft.getInstance().execute(button::onPress);
                    return;
                }
        });
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> frame());
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            Minecraft mc = Minecraft.getInstance();
            if (started || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
            started = true;
            Thread thread = new Thread(new CosmosScript(), "Calamidade cosmos test");
            thread.setDaemon(true);
            thread.start();
        });
    }

    private static void frame() {
        long now = System.nanoTime(), alloc = ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean t
            ? t.getCurrentThreadAllocatedBytes() : 0;
        if (recording && lastNanos != 0 && frames < FRAMES.length) {
            FRAMES[frames] = (now - lastNanos) / 1e6;
            ALLOC[frames] = alloc - lastAlloc;
            frames++;
        }
        lastNanos = now;
        lastAlloc = alloc;
    }

    @Override
    public void run() {
        try {
            write("# Calamidade_Awakening 0.16.9: Advanced Celestial Rendering in game, " + java.time.LocalDateTime.now(), false);
            prepare();
            Window base = idle("before the lab");
            commands();
            // Night demos facing south, looking up.
            demo("analytic phases", 18000, 0, -30, 3, true);   // lamp + nearest moons in view (the arc spans ±148°)
            demo("analytic pixel", 18000, 0, -35, 6, false);
            demo("analytic planet", 18000, 30, -32, 1, false);
            demo("analytic gasgiant", 18000, -40, -30, 3, false);
            demo("analytic rings", 18000, 0, -32, 3, false);
            demo("analytic system", 18000, -10, -38, 4, false);
            demo("analytic hero", 18000, 20, -28, 2, false);
            // The replaced sun (east at mid-morning) and the eclipse over a sun fixed high in the south.
            demo("analytic star", 3500, -90, -60, 0, true);
            demo("eclipse solid", 18000, 0, -45, 1, true);
            alias();
            stress(base);
            idle("after the lab");
            write("END cosmos", true);
        } catch (Throwable failure) {
            check("cosmos script without exception", false, failure.toString());
            failure.printStackTrace();
        } finally {
            System.out.println("[TEST] cosmos: " + passed + " passed, " + failed + " failed");
            mc.execute(mc::stop);
        }
    }

    private MinecraftServer server() { return mc.getSingleplayerServer(); }
    private ServerLevel overworld() { return server().overworld(); }
    private ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    private static final int X = -26000, Z = 0;

    private void prepare() throws Exception {
        ticks(40);
        onServer(() -> {
            server().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server());
            server().getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server());
            server().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server());
            overworld().setDayTime(18000);
            overworld().setWeatherParameters(6000, 0, false, false);
            server().getPlayerList().op(player().getGameProfile());
            player().setGameMode(GameType.CREATIVE);
        });
        look(0, -30);
        onClient(() -> { mc.options.pauseOnLostFocus = false; mc.options.hideGui = true; return null; });
        profile(QualityMode.HIGH);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 1200);
        ticks(200);   // warm-up: chunk meshing and shader compilation settle before the first baseline
    }

    private void profile(QualityMode mode) throws Exception {
        onClient(() -> { ClientHooks.coordinator().select(mode); return null; });
        ticks(10);
    }

    /** Stands on the ground at (X, Z) facing {@code yaw} (0 south, -90 east), pitch negative = up. */
    private void look(float yaw, float pitch) throws Exception {
        onServer(() -> {
            int y = overworld().getChunkAt(new net.minecraft.core.BlockPos(X, 0, Z))
                .getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, X, Z) + 1;
            player().getAbilities().flying = false;
            player().onUpdateAbilities();
            player().teleportTo(overworld(), X + .5, y, Z + .5, yaw, pitch);
        });
        ticks(5);
    }

    // -------------------------------------------------------------------------------------------- cases

    private Window idle(String label) throws Exception {
        int[] c = new int[8];
        for (int i = 0; i < 4; i++) {
            ticks(3);
            int[] b = bodies();
            for (int k = 0; k < c.length; k++) c[k] = Math.max(c[k], b[k]);
        }
        check("inactive " + label + ": no analytic body is shaded", c[0] == 0 && c[7] == 0, Arrays.toString(c));
        Window w = window(60);
        write("MEASURE inactive " + label + ": frame median " + fmt(w.median) + " ms p95 " + fmt(w.p95) + " ms p99 " + fmt(w.p99) + " ms, alloc/frame "
            + w.allocPerFrame + " B", true);
        return w;
    }

    /**
     * One demo: sets the time, aims the camera, starts it, checks the counters (sky-image bodies and sun/moon solids), the
     * image change and a capture, then releases it and checks that the bodies are gone after the exit.
     */
    private void demo(String demo, long time, float yaw, float pitch, int images, boolean celestial) throws Exception {
        onServer(() -> overworld().setDayTime(time));
        look(yaw, pitch);
        ticks(10);
        float[] before = grab();
        command("vfxsample celestial " + demo);
        ticks(60);
        int[] c = new int[8];
        for (int i = 0; i < 5; i++) {
            ticks(2);
            int[] b = bodies();
            for (int k = 0; k < c.length; k++) c[k] = Math.max(c[k], b[k]);
        }
        float[] after = grabNow();
        capture("celestial-" + demo.replace(" ", "-"));
        if (images > 0)
            check(demo + ": sky-image bodies shaded (" + images + " expected)", c[0] >= images, counters(c));
        if (celestial)
            check(demo + ": sun/moon replacement shaded as a solid", c[7] >= 1, counters(c));
        check(demo + ": levels within HIGH (no body above level 3) and none demoted", c[5] == 0, counters(c));
        if (images > 0 && !demo.equals("analytic phases"))
            check(demo + ": large bodies get detail (level 2 or 3)", c[3] + c[4] >= 1, counters(c));
        double d = diff(before, after);
        check(demo + ": the bodies change the image", d > .002, "mean diff " + String.format(Locale.ROOT, "%.5f", d));
        Window w = window(40);
        write("MEASURE " + demo + ": " + counters(c) + ", frame median " + fmt(w.median) + " ms p95 " + fmt(w.p95) + " ms p99 " + fmt(w.p99)
            + " ms, alloc/frame " + w.allocPerFrame + " B", true);
        command("vfxsample celestial stop");
        boolean gone = await(() -> onClientQuiet(() -> ClientHooks.solidBodies()[0] == 0 && ClientHooks.solidBodies()[7] == 0), 200);
        check(demo + ": released bodies are gone after the exit", gone, counters(bodies()));
    }

    /**
     * 1.16.7: the consolidated tree. Every canonical path, every legacy flat path of 1.15.x and every 1.16.6
     * {@code /vfxsample cosmos} path parses completely (the dispatcher consumes the whole line without an error).
     */
    private void commands() throws Exception {
        String[] paths = {
            "celestial overrides vanilla", "celestial overrides hide_sun", "celestial overrides hide_moon", "celestial overrides hide_both",
            "celestial overrides replace_sun", "celestial overrides replace_moon", "celestial overrides big", "celestial overrides dramatic",
            "celestial overrides backdrop", "celestial overrides transition", "celestial textured phases", "celestial textured animated",
            "celestial textured emissive", "celestial textured garden", "celestial textured luminosity", "celestial motion orbit",
            "celestial motion orbits", "celestial motion orbits_fast", "celestial motion orbits_faster", "celestial analytic phases",
            "celestial analytic pixel", "celestial analytic planet", "celestial analytic gasgiant", "celestial analytic star",
            "celestial analytic rings", "celestial analytic system", "celestial analytic hero", "celestial eclipse eclipse",
            "celestial eclipse solid", "celestial examples sun", "celestial examples boss", "celestial models", "celestial stress 96",
            "celestial list", "celestial list analytic", "celestial stop", "celestial reset",
            // legacy 1.15.x flat paths
            "celestial vanilla", "celestial hide_sun", "celestial hide_moon", "celestial hide_both", "celestial replace_sun",
            "celestial replace_moon", "celestial big", "celestial phases", "celestial animated", "celestial orbit", "celestial emissive",
            "celestial transition", "celestial eclipse", "celestial backdrop", "celestial dramatic", "celestial garden",
            "celestial orbits", "celestial orbits normal", "celestial orbits fast", "celestial orbits faster", "celestial luminosity",
            "celestial example sun", "celestial example boss",
            // 1.16.6 cosmos paths
            "cosmos phases", "cosmos pixel", "cosmos planet", "cosmos gasgiant", "cosmos star", "cosmos rings", "cosmos eclipse",
            "cosmos system", "cosmos hero", "cosmos stress 8", "cosmos list", "cosmos stop"};
        List<String> bad = new java.util.ArrayList<>();
        onServer(() -> {
            var dispatcher = server().getCommands().getDispatcher();
            var src = player().createCommandSourceStack().withPermission(4);
            for (String p : paths) {
                var parse = dispatcher.parse("vfxsample " + p, src);
                if (!parse.getExceptions().isEmpty() || parse.getReader().canRead() || parse.getContext().getCommand() == null) bad.add(p);
            }
        });
        check("consolidated tree: " + paths.length + " canonical, legacy and cosmos paths parse", bad.isEmpty(), "unparsed " + bad);
    }

    /** The 1.16.6 alias starts the same analytic entry as the canonical path. */
    private void alias() throws Exception {
        onServer(() -> overworld().setDayTime(18000));
        look(30, -32);
        command("vfxsample cosmos planet");
        ticks(60);
        int[] c = bodies();
        check("alias /vfxsample cosmos planet starts the analytic planet", c[0] >= 1, counters(c));
        command("vfxsample cosmos stop");
        boolean gone = await(() -> onClientQuiet(() -> ClientHooks.solidBodies()[0] == 0), 200);
        check("alias /vfxsample cosmos stop releases it", gone, counters(bodies()));
    }

    /** stress 96 under each profile: admission, level caps, demotion, frame cost. */
    private void stress(Window base) throws Exception {
        onServer(() -> overworld().setDayTime(18000));
        look(0, -40);
        command("vfxsample celestial stress 96");
        ticks(60);
        // image caps of the sky-sprite batch and solid caps of 0.16.9 (bodies with detail, max level)
        Object[][] profiles = {{QualityMode.ULTRA, 96, 32, 3}, {QualityMode.HIGH, 48, 24, 3}, {QualityMode.BALANCED, 24, 12, 2},
            {QualityMode.LOW, 8, 6, 1}};
        for (Object[] p : profiles) {
            QualityMode mode = (QualityMode) p[0];
            int images = (Integer) p[1], detailed = (Integer) p[2], maxLevel = (Integer) p[3];
            profile(mode);
            ticks(30);
            int[] c = new int[8];
            for (int i = 0; i < 5; i++) {
                ticks(2);
                int[] b = bodies();
                for (int k = 0; k < c.length; k++) c[k] = Math.max(c[k], b[k]);
            }
            check("stress 96 at " + mode + ": bodies within the image cap (" + images + ")", c[0] > 0 && c[0] <= images, counters(c));
            int above0 = c[2] + c[3] + c[4];
            check("stress 96 at " + mode + ": bodies with detail within the cap (" + detailed + ")", above0 <= detailed, counters(c));
            boolean levels = (maxLevel >= 3 || c[4] == 0) && (maxLevel >= 2 || c[3] == 0);
            check("stress 96 at " + mode + ": no level above " + maxLevel, levels, counters(c));
            if (c[0] > detailed)
                check("stress 96 at " + mode + ": bodies past the cap are demoted, not dropped", c[5] > 0 && c[1] >= c[0] - detailed, counters(c));
            Window w = window(60);
            write("MEASURE stress 96 at " + mode + ": " + counters(c) + ", frame median " + fmt(w.median) + " ms p95 "
                + fmt(w.p95) + " ms p99 " + fmt(w.p99) + " ms (idle " + fmt(base.median) + "), alloc/frame " + w.allocPerFrame + " B", true);
            capture("celestial-stress-" + mode.name().toLowerCase(Locale.ROOT));
        }
        command("vfxsample celestial stop");
        profile(QualityMode.HIGH);
        await(() -> onClientQuiet(() -> ClientHooks.solidBodies()[0] == 0), 200);
    }

    private static String counters(int[] c) {
        return String.format(Locale.ROOT, "bodies %d (L0 %d, L1 %d, L2 %d, L3 %d), demoted %d, complexity %d, sun/moon %d",
            c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7]);
    }

    // -------------------------------------------------------------------------------------------- measurement

    private record Window(double median, double p95, double p99, long allocPerFrame, int frames) {}

    private Window window(int ticks) throws Exception {
        frames = 0;
        recording = true;
        ticks(ticks);
        recording = false;
        int n = frames;
        if (n == 0) return new Window(0, 0, 0, 0, 0);
        double[] t = Arrays.copyOf(FRAMES, n);
        Arrays.sort(t);
        long alloc = 0;
        for (int i = 0; i < n; i++) alloc += ALLOC[i];
        return new Window(t[n / 2], t[Math.min(n - 1, (int) Math.ceil(n * .95) - 1)],
            dev.calamidade_awakening.api.FrameStats.percentile(t, .99), alloc / n, n);
    }

    private int[] bodies() throws Exception { return onClient(ClientHooks::solidBodies); }

    // -------------------------------------------------------------------------------------------- helpers

    private float[] grab() throws Exception {
        ticks(1);
        return grabNow();
    }

    private float[] grabNow() throws Exception {
        return onClient(() -> {
            try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                int w = image.getWidth() / 4, h = image.getHeight() / 4;
                float[] out = new float[w * h * 3];
                int k = 0;
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++) {
                        int abgr = image.getPixelRGBA(x * 4, y * 4);
                        out[k++] = (abgr & 255) / 255f;
                        out[k++] = ((abgr >> 8) & 255) / 255f;
                        out[k++] = ((abgr >> 16) & 255) / 255f;
                    }
                return out;
            }
        });
    }

    private static double diff(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return -1;
        double sum = 0;
        for (int i = 0; i < a.length; i++) sum += Math.abs(a[i] - b[i]);
        return sum / a.length;
    }

    private static String fmt(double v) { return String.format(Locale.ROOT, "%.2f", v); }

    private void command(String line) throws Exception {
        onServer(() -> server().getCommands().performPrefixedCommand(player().createCommandSourceStack().withPermission(4), line));
    }

    private void capture(String name) throws Exception {
        onClient(() -> { Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), (Component c) -> {}); return null; });
        ticks(2);
    }

    private <T> T onServer(Supplier<T> task) throws Exception { return server().submit(task).get(60, TimeUnit.SECONDS); }
    private void onServer(Runnable task) throws Exception { server().submit(task).get(60, TimeUnit.SECONDS); }
    private <T> T onClient(Supplier<T> task) throws Exception { return mc.submit(task).get(120, TimeUnit.SECONDS); }
    private boolean onClientQuiet(Supplier<Boolean> task) {
        try { return onClient(task); } catch (Exception failure) { return false; }
    }

    private void ticks(int n) throws InterruptedException {
        MinecraftServer s = server();
        if (s == null) { Thread.sleep(n * 50L); return; }
        int target = s.getTickCount() + n;
        while (s.getTickCount() < target && !s.isStopped()) Thread.sleep(5);
    }

    private boolean await(java.util.function.BooleanSupplier condition, int maxTicks) throws Exception {
        for (int i = 0; i < maxTicks; i++) {
            if (condition.getAsBoolean()) return true;
            ticks(1);
        }
        return false;
    }

    private void check(String name, boolean ok, String detail) {
        if (ok) passed++; else failed++;
        String line = (ok ? "PASS " : "FAIL ") + name + (detail == null || detail.isEmpty() ? "" : " — " + detail);
        System.out.println("[TEST] " + line);
        write(line, true);
    }

    private static void write(String line, boolean append) {
        try {
            Files.writeString(REPORT, line + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                append ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }
}
