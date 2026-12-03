package dev.calamidade_awakening.teste;

import com.mojang.blaze3d.platform.NativeImage;
import dev.calamidade_awakening.api.ModelMath;
import dev.calamidade_awakening.api.QualityMode;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Model;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.SkyModel;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.client.ClientHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
 * 0.17.0: focused Sky Objects &amp; Blockbench Integration validation in game, one client launch (xvfb-run -a ./gradlew
 * testModelsGame), with the VFX Sample's Model Laboratory: inactive cost (no model, no asset, no work), every demo (tiers
 * counted, the image changes, a capture, the release removes them), a sky socket, a missing and an invalid geometry
 * (fallback shown, game unaffected), a resource reload (assets released and loaded again), celestial compatibility and a
 * bounded comparison of the four quality profiles under {@code models stress 48} (admission within the caps, demotion,
 * quads, bones, draws, frame median and p95, render-thread allocation). Report in {@code calamidade-models.txt}.
 * Software rendering (llvmpipe): counters and image differences are checked; times are trends of this machine's CPU
 * rasterizer and say nothing about a GPU.
 */
final class ModelScript implements Runnable {
    private static final Path REPORT = Path.of("calamidade-models.txt");
    private static final ResourceLocation MISSING = ResourceLocation.fromNamespaceAndPath("calamidade_teste", "model_missing");
    private static final ResourceLocation BROKEN = ResourceLocation.fromNamespaceAndPath("calamidade_teste", "model_broken");
    private static boolean started;
    private final Minecraft mc = Minecraft.getInstance();
    private int passed, failed;

    private static final double[] FRAMES = new double[8192];
    private static final long[] ALLOC = new long[8192];
    private static volatile boolean recording;
    private static int frames;
    private static long lastNanos, lastAlloc;

    static void register() {
        // Two broken models: the files are missing or invalid; their fallback image must show instead.
        Timeline hold = Timeline.builder(240).sustain(40, 160).build();
        SkyImage far = SkyImage.of("vfxsample:textures/sky/models/satellite_far.png").build();
        for (Object[] e : new Object[][] {{MISSING, "calamidade_teste:geo/missing.geo.json"}, {BROKEN, "calamidade_teste:geo/broken.geo.json"}}) {
            ResourceLocation id = (ResourceLocation) e[0];
            Effects.register(id, new Effects.Definition(hold.duration(), 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null)
                .withRange(1024));
            Effects.timeline(id, hold);
            Effects.models(id, SkyModel.of(Model.of((String) e[1]).texture("vfxsample:textures/sky/models/satellite.png").build())
                .direction(0, 35).size(20).fallback(far).build());
        }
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
            Thread thread = new Thread(new ModelScript(), "Calamidade models test");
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
            write("# Calamidade_Awakening 0.17.0: Sky Objects & Blockbench Integration in game, " + java.time.LocalDateTime.now(), false);
            prepare();
            Window base = idle("before the lab");
            commands();
            // Morning: the sun is up in the east, so SUN-lit models show their lit and dark sides.
            demo("satellite", 1, 0, 0);
            demo("station", 2, 0, 0);
            socket();
            demo("planet", 1, 0, 0);
            demo("animated", 3, 0, 0);
            demo("creature", 1, 0, 0);
            demo("portal", 1, 0, 0);
            demo("lighting", 4, 0, 0);
            demo("lod", 3, 1, 1);
            demo("hero", 3, 0, 0);
            broken();
            reload();
            celestial();
            stress(base);
            idle("after the lab");
            write("END models", true);
        } catch (Throwable failure) {
            check("models script without exception", false, failure.toString());
            failure.printStackTrace();
        } finally {
            System.out.println("[TEST] models: " + passed + " passed, " + failed + " failed");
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
            overworld().setDayTime(2500);
            overworld().setWeatherParameters(6000, 0, false, false);
            server().getPlayerList().op(player().getGameProfile());
            player().setGameMode(GameType.CREATIVE);
        });
        look(0, -30);
        onClient(() -> { mc.options.pauseOnLostFocus = false; mc.options.hideGui = true; return null; });
        profile(QualityMode.HIGH);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 1200);
        ticks(200);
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
        int[] c = maxCounters(4);
        long[] mem = onClient(ClientHooks::skyModelMemory);
        check("inactive " + label + ": no model planned or drawn", c[0] + c[1] + c[2] + c[3] + c[9] == 0, counters(c));
        if (label.startsWith("before"))
            check("inactive " + label + ": no model asset loaded, no mesh memory", c[10] == 0 && mem[0] == 0 && mem[1] == 0,
                counters(c) + ", mesh bytes " + mem[0] + ", uploads " + mem[1]);
        Window w = window(60);
        write("MEASURE inactive " + label + ": frame median " + fmt(w.median) + " ms p95 " + fmt(w.p95) + " ms, alloc/frame "
            + w.allocPerFrame + " B", true);
        return w;
    }

    /** One demo: starts it, waits for its assets, checks the tiers and the image change, captures, releases. */
    private void demo(String demo, int geometry, int fallback, int reduced) throws Exception {
        look(0, -32);
        ticks(10);
        float[] before = grab();
        command("vfxsample models " + demo);
        boolean ready = await(() -> onClientQuiet(() -> {
            int[] c = ClientHooks.skyModels();
            return c[0] + c[1] >= geometry && c[5] == 0;
        }), 400);
        ticks(40);
        int[] c = maxCounters(5);
        float[] after = grabNow();
        capture("models-" + demo);
        check(demo + ": " + geometry + " model(s) drawn as geometry once loaded", ready && c[0] + c[1] >= geometry, counters(c));
        if (fallback > 0) check(demo + ": small models show their fallback", c[2] >= fallback, counters(c));
        if (reduced > 0) check(demo + ": medium models animate at the reduced rate", c[1] >= reduced, counters(c));
        check(demo + ": no invalid asset", c[11] == 0, counters(c) + " " + onClient(ClientHooks::skyModelProblem));
        double d = diff(before, after);
        // Sparse silhouettes (the satellite's panels, the creature far across the sky) cover few pixels: .0005 of mean
        // difference is still about ten times the frame-to-frame noise of the idle sky.
        check(demo + ": the models change the image", d > .0005, "mean diff " + String.format(Locale.ROOT, "%.5f", d));
        Window w = window(40);
        long[] mem = onClient(ClientHooks::skyModelMemory);
        write("MEASURE " + demo + ": " + counters(c) + ", mesh " + (mem[0] >> 10) + " KiB, frame median " + fmt(w.median) + " ms p95 "
            + fmt(w.p95) + " ms, alloc/frame " + w.allocPerFrame + " B", true);
        command("vfxsample models stop");
        boolean gone = await(() -> onClientQuiet(() -> {
            int[] k = ClientHooks.skyModels();
            return k[0] + k[1] + k[2] + k[3] + k[4] == 0;
        }), 200);
        check(demo + ": released models are gone after the exit", gone, counters(onClient(ClientHooks::skyModels)));
    }

    /** The station's dock socket is a camera-relative direction near the station (a sky socket, not a world position). */
    private void socket() throws Exception {
        look(0, -32);
        command("vfxsample models station");
        await(() -> onClientQuiet(() -> ClientHooks.skyModels()[0] + ClientHooks.skyModels()[1] >= 2), 400);
        ticks(20);
        double[] dock = onClient(() -> ClientHooks.skyModelSocket("lab_station", "dock"));
        double[] none = onClient(() -> ClientHooks.skyModelSocket("lab_station", "no_such_bone"));
        boolean unit = dock != null && Math.abs(Math.sqrt(dock[0] * dock[0] + dock[1] * dock[1] + dock[2] * dock[2]) - 1) < 1e-4;
        // The station is at azimuth -30, elevation 38, 32 degrees wide: the dock is within its disc.
        double[] center = dev.calamidade_awakening.api.SkyObjectsMath.direction(-30, 38);
        double angle = dock == null ? 999 : Math.toDegrees(Math.acos(Math.clamp(dock[0] * center[0] + dock[1] * center[1] + dock[2] * center[2], -1, 1)));
        check("sky socket 'dock' resolves to a unit direction within the station's disc", unit && angle < 16,
            "angle " + fmt(angle) + " deg");
        check("an unknown socket is null (reported once)", none == null, "");
        command("vfxsample models stop");
        await(() -> onClientQuiet(() -> ClientHooks.skyModels()[0] == 0), 200);
    }

    /** A missing and an invalid geometry: FAILED, a problem reported, the fallback shown, the game unaffected. */
    private void broken() throws Exception {
        look(0, -32);
        for (ResourceLocation id : new ResourceLocation[] {MISSING, BROKEN}) {
            var handle = onServer(() -> Effects.start(id, overworld(), player().position()));
            String geometry = id.equals(MISSING) ? "calamidade_teste:geo/missing.geo.json" : "calamidade_teste:geo/broken.geo.json";
            boolean failedAsset = await(() -> onClientQuiet(() -> "FAILED".equals(ClientHooks.skyModelStatus(geometry))), 200);
            ticks(20);
            int[] c = maxCounters(3);
            String problem = onClient(ClientHooks::skyModelProblem);
            check(id.getPath() + ": the asset fails without breaking the frame", failedAsset && c[11] >= 1, counters(c) + " — " + problem);
            check(id.getPath() + ": its fallback image shows instead", c[2] >= 1 && c[0] == 0, counters(c));
            write("INFO " + id.getPath() + " problem: " + problem, true);
            onServer(() -> handle.ifPresent(h -> h.stop()));
            ticks(10);
        }
    }

    /** Resource reload while a model shows: assets released, then loaded and uploaded again. */
    private void reload() throws Exception {
        look(0, -32);
        command("vfxsample models satellite");
        await(() -> onClientQuiet(() -> ClientHooks.skyModels()[0] + ClientHooks.skyModels()[1] >= 1), 400);
        long before = onClient(ClientHooks::skyModelMemory)[1];
        var done = onClient(() -> mc.reloadResourcePacks());
        done.get(300, TimeUnit.SECONDS);
        boolean back = await(() -> onClientQuiet(() -> ClientHooks.skyModels()[0] + ClientHooks.skyModels()[1] >= 1
            && "READY".equals(ClientHooks.skyModelStatus("vfxsample:geo/sky/satellite.geo.json"))), 400);
        long after = onClient(ClientHooks::skyModelMemory)[1];
        check("resource reload: the model loads and uploads again", back && after > before, "uploads " + before + " -> " + after);
        command("vfxsample models stop");
        await(() -> onClientQuiet(() -> ClientHooks.skyModels()[0] == 0), 200);
    }

    /** Celestial compatibility: the analytic planet of the Celestial Laboratory still renders, with no model work. */
    private void celestial() throws Exception {
        onServer(() -> overworld().setDayTime(18000));
        look(30, -32);
        command("vfxsample celestial analytic planet");
        ticks(60);
        int[] solids = onClient(ClientHooks::solidBodies);
        int[] c = onClient(ClientHooks::skyModels);
        check("celestial compatibility: the analytic planet still renders", solids[0] >= 1, Arrays.toString(solids));
        check("celestial compatibility: no model is planned for it", c[0] + c[1] + c[2] == 0, counters(c));
        command("vfxsample celestial stop");
        await(() -> onClientQuiet(() -> ClientHooks.solidBodies()[0] == 0), 200);
        onServer(() -> overworld().setDayTime(2500));
    }

    /** stress 48 under each profile: admission within the caps, demotions, cost. */
    private void stress(Window base) throws Exception {
        look(0, -40);
        command("vfxsample models stress 48");
        await(() -> onClientQuiet(() -> ClientHooks.skyModels()[5] == 0 && ClientHooks.skyModels()[10] >= 4), 400);
        ticks(40);
        for (QualityMode mode : new QualityMode[] {QualityMode.ULTRA, QualityMode.HIGH, QualityMode.BALANCED, QualityMode.LOW}) {
            profile(mode);
            ticks(30);
            var caps = ModelMath.caps(mode.name());
            int[] c = maxCounters(5);
            int geometry = c[0] + c[1];
            check("stress 48 at " + mode + ": geometry within the instance cap (" + caps.instances() + ")", geometry > 0 && geometry <= caps.instances(), counters(c));
            check("stress 48 at " + mode + ": quads within the cap (" + caps.quads() + ")", c[7] <= caps.quads(), counters(c));
            check("stress 48 at " + mode + ": bones posed within the cap (" + caps.bones() + ")", c[8] <= caps.bones(), counters(c));
            check("stress 48 at " + mode + ": draws within the cap (" + caps.draws() + ")", c[9] <= caps.draws(), counters(c));
            // About half of the 48 are behind the camera (culled); only the models in view compete for the caps.
            int inView = c[0] + c[1] + c[2] + c[3];
            if (inView > caps.instances())
                check("stress 48 at " + mode + ": models in view past the cap are demoted to fallbacks, not dropped",
                    c[2] > 0 && c[6] > 0, counters(c));
            else
                check("stress 48 at " + mode + ": every model in view fits the cap and is drawn as geometry",
                    geometry == inView && c[6] == 0, counters(c));
            Window w = window(60);
            write("MEASURE stress 48 at " + mode + ": " + counters(c) + ", frame median " + fmt(w.median) + " ms p95 " + fmt(w.p95)
                + " ms (idle " + fmt(base.median) + "), alloc/frame " + w.allocPerFrame + " B", true);
            capture("models-stress-" + mode.name().toLowerCase(Locale.ROOT));
        }
        command("vfxsample models stop");
        profile(QualityMode.HIGH);
        await(() -> onClientQuiet(() -> ClientHooks.skyModels()[0] + ClientHooks.skyModels()[1] + ClientHooks.skyModels()[2] == 0), 200);
    }

    /** Every Model Laboratory path parses completely. */
    private void commands() throws Exception {
        String[] paths = {"models satellite", "models station", "models planet", "models animated", "models creature", "models portal",
            "models lighting", "models lod", "models hero", "models stress 48", "models list", "models stop", "models reset",
            "celestial models", "celestial models satellite", "celestial models hero", "celestial list models"};
        List<String> bad = new java.util.ArrayList<>();
        onServer(() -> {
            var dispatcher = server().getCommands().getDispatcher();
            var src = player().createCommandSourceStack().withPermission(4);
            for (String p : paths) {
                var parse = dispatcher.parse("vfxsample " + p, src);
                if (!parse.getExceptions().isEmpty() || parse.getReader().canRead() || parse.getContext().getCommand() == null) bad.add(p);
            }
        });
        check("model laboratory: " + paths.length + " paths parse", bad.isEmpty(), "unparsed " + bad);
    }

    private static String counters(int[] c) {
        return String.format(Locale.ROOT, "full %d, reduced %d, fallback %d, hidden %d, culled %d, pending %d, demoted %d, quads %d, "
            + "bones %d, draws %d, resident %d, invalid %d", c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], c[8], c[9], c[10], c[11]);
    }

    private int[] maxCounters(int samples) throws Exception {
        int[] c = new int[13];
        for (int i = 0; i < samples; i++) {
            ticks(2);
            int[] b = onClient(ClientHooks::skyModels);
            for (int k = 0; k < c.length; k++) c[k] = Math.max(c[k], b[k]);
        }
        return c;
    }

    // -------------------------------------------------------------------------------------------- measurement

    private record Window(double median, double p95, long allocPerFrame, int frames) {}

    private Window window(int ticks) throws Exception {
        frames = 0;
        recording = true;
        ticks(ticks);
        recording = false;
        int n = frames;
        if (n == 0) return new Window(0, 0, 0, 0);
        double[] t = Arrays.copyOf(FRAMES, n);
        Arrays.sort(t);
        long alloc = 0;
        for (int i = 0; i < n; i++) alloc += ALLOC[i];
        return new Window(t[n / 2], t[Math.min(n - 1, (int) Math.ceil(n * .95) - 1)], alloc / n, n);
    }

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
