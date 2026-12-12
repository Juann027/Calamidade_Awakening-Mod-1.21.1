package dev.calamidade_awakening.teste;

import com.mojang.blaze3d.platform.NativeImage;
import dev.calamidade_awakening.api.QualityMode;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.ParticleEmitter;
import dev.calamidade_awakening.api.v1.Point;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Matcher;

/**
 * 0.16.8: focused Particle Engine validation in game, one client launch (xvfb-run -a ./gradlew testParticlesGame), with
 * the VFX Sample's Particle Laboratory: inactive cost, every demo (particles alive and drawn, image changed, stop drains),
 * DRAIN versus CLEAR on stop and on a natural end, explicit clear, profile caps under stress, and the vanilla-versus-
 * native comparison at 250, 1 000, 5 000 and 10 000 live particles (frame median and p95, render-thread allocation per
 * frame, GC, the native lane's own CPU and allocation, draw runs). Report in {@code calamidade-particles.txt}. Software
 * rendering (llvmpipe): counters and image differences are checked; times are trends of this machine, they say nothing
 * about a GPU, and no visual approval is implied.
 */
final class ParticleScript implements Runnable {
    private static final Path REPORT = Path.of("calamidade-particles.txt");
    private static boolean started;
    private final Minecraft mc = Minecraft.getInstance();
    private int passed, failed;

    static final ResourceLocation DRAIN = ResourceLocation.fromNamespaceAndPath("calamidade_teste", "particle_drain"),
        CLEAR = ResourceLocation.fromNamespaceAndPath("calamidade_teste", "particle_clear"),
        SHORT = ResourceLocation.fromNamespaceAndPath("calamidade_teste", "particle_short");

    /** Frame times (ms) and render-thread allocation per frame (bytes), recorded while {@link #recording}. */
    private static final double[] FRAMES = new double[8192];
    private static final long[] ALLOC = new long[8192];
    private static volatile boolean recording;
    private static int frames;
    private static long lastNanos, lastAlloc;

    static void register() {
        registerEffects();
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
            Thread thread = new Thread(new ParticleScript(), "Calamidade particle test");
            thread.setDaemon(true);
            thread.start();
        });
    }

    private static void frame() {
        long now = System.nanoTime(), alloc = allocated();
        if (recording && lastNanos != 0 && frames < FRAMES.length) {
            FRAMES[frames] = (now - lastNanos) / 1e6;
            ALLOC[frames] = alloc - lastAlloc;
            frames++;
        }
        lastNanos = now;
        lastAlloc = alloc;
    }

    private static long allocated() {
        return ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean t
            ? t.getCurrentThreadAllocatedBytes() : 0;
    }

    /** Three 120-tick effects with one 300 particles/s emitter each: DRAIN (aftermath 40), CLEAR, and a short DRAIN. */
    private static void registerEffects() {
        Object[][] kinds = {{DRAIN, ParticleEmitter.Cancel.DRAIN, 400}, {CLEAR, ParticleEmitter.Cancel.CLEAR, 400},
            {SHORT, ParticleEmitter.Cancel.DRAIN, 40}};
        for (Object[] k : kinds) {
            ResourceLocation id = (ResourceLocation) k[0];
            int duration = (Integer) k[2];
            Effects.register(id, new Effects.Definition(duration, 6, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE,
                null, null).withRange(160));
            Effects.timeline(id, Timeline.builder(duration).build());
            Effects.particles(id, ParticleEmitter.at(Point.center(0, 1.5, 0)).sphere(.5f).rate(300).speed(.5f, 1).lifetime(30, 30)
                .size(.08f, .1f).colors(0xffffffff, 0xff40d0ff).cancel((ParticleEmitter.Cancel) k[1]).aftermath(40).build());
        }
    }

    @Override
    public void run() {
        try {
            write("# Calamidade_Awakening 0.16.8: Particle Engine in game, " + java.time.LocalDateTime.now(), false);
            prepare();
            idle("before the lab");
            for (String demo : new String[] {"basic", "emitters", "sparks", "smoke", "embers", "energy", "collision", "hero"})
                demo(demo);
            lifecycle();
            stress();
            compare();
            idle("after the lab");
            write("END particles", true);
        } catch (Throwable failure) {
            check("particle script without exception", false, failure.toString());
            failure.printStackTrace();
        } finally {
            System.out.println("[TEST] particles: " + passed + " passed, " + failed + " failed");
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
            overworld().setDayTime(6000);
            server().getPlayerList().op(player().getGameProfile());
            player().setGameMode(GameType.CREATIVE);
        });
        stand(0, 0);
        onClient(() -> { mc.options.pauseOnLostFocus = false; mc.options.hideGui = true; return null; });
        profile(QualityMode.HIGH);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 1200);
        ticks(20);
    }

    private void profile(QualityMode mode) throws Exception {
        onClient(() -> { ClientHooks.coordinator().select(mode); return null; });
        ticks(10);
    }

    /** Stands the player on the ground at (X + dx, Z + dz), facing south, looking 15 degrees down. */
    private void stand(int dx, int dz) throws Exception {
        onServer(() -> {
            int y = overworld().getChunkAt(new net.minecraft.core.BlockPos(X + dx, 0, Z + dz))
                .getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, X + dx, Z + dz) + 1;
            player().getAbilities().flying = false;
            player().onUpdateAbilities();
            player().teleportTo(overworld(), X + dx + .5, y, Z + dz + .5, 0, 15);
        });
        ticks(5);
    }

    // -------------------------------------------------------------------------------------------- cases

    private void idle(String label) throws Exception {
        int alive = 0, instances = 0;
        long alloc = 0, sim = 0;
        for (int i = 0; i < 6; i++) {
            ticks(5);
            int[] c = counts();
            alive = Math.max(alive, c[0]);
            instances = Math.max(instances, c[1]);
            alloc = Math.max(alloc, stat("allocBytes"));
            sim = Math.max(sim, stat("simulateUs") + stat("meshUs"));
        }
        check("inactive " + label + ": no particle and no instance", alive == 0 && instances == 0, "alive " + alive + ", instances " + instances);
        check("inactive " + label + ": the lane allocates nothing", alloc == 0, "allocBytes " + alloc);
        check("inactive " + label + ": lane CPU under 50 us", sim < 50, "simulate+mesh " + sim + " us");
        Window w = window(60);
        write("MEASURE inactive " + label + " frame median " + fmt(w.median) + " ms p95 " + fmt(w.p95) + " ms, lane "
            + sim + " us, alloc/frame " + w.allocPerFrame + " B", true);
    }

    private static final java.util.Map<String, Integer> WAIT = java.util.Map.of("basic", 40, "emitters", 40, "sparks", 50,
        "smoke", 60, "embers", 40, "energy", 50, "collision", 30, "hero", 75);

    private void demo(String demo) throws Exception {
        float[] before = grab();
        command("vfxsample particle " + demo);
        ticks(WAIT.get(demo));
        // Capture at the authored sample time. Twenty-five cross-thread reads could otherwise
        // sample the first collision burst only after its 50-tick particles had begun to expire.
        float[] image = grabNow();
        capture("particles-" + demo);
        int alive = 0, drawn = 0, rows = 0, runs = 0, integrated = 0;
        for (int i = 0; i < 5; i++) {
            ticks(2);
            alive = Math.max(alive, counts()[0]);
            String frame = summary();
            drawn = Math.max(drawn, stat(frame, "drawn"));
            rows = Math.max(rows, stat(frame, "rows"));
            runs = Math.max(runs, stat(frame, "runs"));
            integrated = Math.max(integrated, stat(frame, "integrated"));
        }
        check(demo + ": particles alive and drawn", alive > 0 && drawn > 0, "alive " + alive + ", drawn " + drawn + "; " + summary());
        check(demo + ": draw runs within the profile cap (HIGH 8)", runs >= 1 && runs <= 8, "runs " + runs);
        double d = diff(before, image);
        check(demo + ": the particles change the image", d > (demo.equals("sparks") ? .0001 : .0003), "mean diff " + String.format(Locale.ROOT, "%.5f", d));
        if (demo.equals("energy"))   // the hero's looks gather 26 blocks up, above this camera
            check(demo + ": advanced looks use emission rows (one per emitter)", rows >= 1 && rows <= 8, "rows " + rows);
        if (demo.equals("smoke") || demo.equals("collision") || demo.equals("energy"))
            check(demo + ": integrated path in use", integrated > 0, "integrated " + integrated);
        if (demo.equals("basic"))
            check(demo + ": cheap path only (nothing integrated)", integrated == 0, "integrated " + integrated);
        long spawned = stat("spawnedTotal");
        command("vfxsample particle stop");
        ticks(3);
        long after = stat("spawnedTotal");
        ticks(5);
        check(demo + ": stop ends emission (DRAIN: no new spawns)", stat("spawnedTotal") - after <= 0,
            "spawned " + spawned + " → " + after + " → " + stat("spawnedTotal"));
        boolean gone = await(() -> { try { return counts()[0] == 0; } catch (Exception e) { return false; } }, 260);
        check(demo + ": drained particles are gone within the aftermath", gone, summary());
        if (!gone) onClient(() -> { ClientHooks.clearParticles(); return null; });
    }

    private final List<Effects.Handle> handles = new ArrayList<>();

    private void startTest(ResourceLocation id) throws Exception {
        onServer(() -> {
            Vec3 at = player().position().add(0, 0, 8);
            Effects.start(id, overworld(), at).ifPresent(handles::add);
        });
        await(() -> { try { return counts()[0] > 0; } catch (Exception e) { return false; } }, 100);
        ticks(30);
    }

    private void stopTest() throws Exception {
        onServer(() -> { handles.forEach(Effects.Handle::stop); handles.clear(); });
    }

    private void lifecycle() throws Exception {
        // DRAIN on stop: emission ends at once, live particles decay within the aftermath (40 ticks).
        startTest(DRAIN);
        int alive = counts()[0];
        stopTest();
        ticks(4);
        int draining = counts()[0];
        long drained = stat("drainedTotal");
        check("DRAIN stop: particles stay to decay", alive > 0 && draining > 0, "alive " + alive + " → " + draining);
        boolean gone = await(() -> { try { return counts()[0] == 0; } catch (Exception e) { return false; } }, 60);
        check("DRAIN stop: gone within the 40-tick aftermath (+ margin)", gone, summary());
        check("DRAIN stop: counted as drained", drained > 0, "drainedTotal " + drained);

        // CLEAR on stop: removed at once.
        startTest(CLEAR);
        alive = counts()[0];
        long cleared = stat("clearedTotal");
        stopTest();
        ticks(4);
        check("CLEAR stop: removed at once", alive > 0 && counts()[0] == 0, "alive " + alive + " → " + counts()[0]);
        check("CLEAR stop: counted as cleared", stat("clearedTotal") > cleared, "clearedTotal " + cleared + " → " + stat("clearedTotal"));

        // Natural end: the same DRAIN policy (no timing classification).
        handles.clear();
        onServer(() -> Effects.start(SHORT, overworld(), player().position().add(0, 0, 8)));
        int start = onServer(() -> server().getTickCount());
        until(start + 30);
        int before = counts()[0];
        until(start + 46);
        int afterEnd = counts()[0];
        check("natural end: DRAIN keeps the particles to decay", before > 0 && afterEnd > 0, before + " → " + afterEnd);
        gone = await(() -> { try { return counts()[0] == 0 && counts()[1] == 0; } catch (Exception e) { return false; } }, 70);
        check("natural end: particles and instance gone within the aftermath", gone, summary());

        // Explicit clear (the same path as a level change, logout or resource reload).
        startTest(DRAIN);
        int full = counts()[0];
        int[] cleared2 = onClient(() -> { ClientHooks.clearParticles(); return ClientHooks.particleCounts(); });
        check("explicit clear removes every particle and instance at once", full > 0 && cleared2[0] == 0 && cleared2[1] == 0,
            full + " → " + cleared2[0] + " alive, " + cleared2[1] + " instances");
        stopTest();
        await(() -> { try { return counts()[0] == 0; } catch (Exception e) { return false; } }, 80);
    }

    private void stress() throws Exception {
        command("vfxsample particle stress 12");
        ticks(60);
        String[][] profiles = {{"ULTRA", "20000", "40000", "12"}, {"HIGH", "12000", "24000", "8"},
            {"BALANCED", "6000", "12000", "6"}, {"LOW", "2000", "4000", "4"}};
        for (String[] p : profiles) {
            profile(QualityMode.valueOf(p[0]));
            ticks(30);
            int drawn = 0, alive = 0, runs = 0;
            long thinned = 0, rejected = 0;
            for (int i = 0; i < 5; i++) {
                ticks(2);
                drawn = Math.max(drawn, stat("drawn"));
                alive = Math.max(alive, counts()[0]);
                runs = Math.max(runs, stat("runs"));
                thinned = Math.max(thinned, stat("thinned"));
                rejected = Math.max(rejected, stat("rejected"));
            }
            int capDrawn = Integer.parseInt(p[1]), capResident = Integer.parseInt(p[2]), capRuns = Integer.parseInt(p[3]);
            check("stress 12 at " + p[0] + ": drawn within the cap", drawn > 0 && drawn <= capDrawn, "drawn " + drawn + " / " + capDrawn);
            check("stress 12 at " + p[0] + ": resident within the cap", alive <= capResident, "alive " + alive + " / " + capResident);
            check("stress 12 at " + p[0] + ": draw runs within the cap", runs <= capRuns, "runs " + runs + " / " + capRuns);
            Window w = window(40);
            write("MEASURE stress 12 at " + p[0] + ": alive " + alive + ", drawn " + drawn + ", rejected " + rejected + ", thinned "
                + thinned + ", runs " + runs + ", frame median " + fmt(w.median) + " ms p95 " + fmt(w.p95) + " ms, lane "
                + (stat("simulateUs") + stat("meshUs")) + " us", true);
            if (p[0].equals("LOW")) capture("particles-stress-low");
        }
        command("vfxsample particle stop");
        profile(QualityMode.HIGH);
        await(() -> { try { return counts()[0] == 0; } catch (Exception e) { return false; } }, 200);
    }

    /** Vanilla versus native at matched live populations (same lifetime, motion, soft translucent sprites). */
    private void compare() throws Exception {
        write("INFO compare: HIGH profile, same scene and camera, " + 40 + "-tick lifetime, 100-tick windows after 60 ticks of"
            + " warm-up; software renderer (llvmpipe): frame times are CPU+rasterizer trends of this machine only", true);
        Window base = window(100);
        write("MEASURE compare baseline (no particles): frame median " + fmt(base.median) + " ms p95 " + fmt(base.p95)
            + " ms, alloc/frame " + base.allocPerFrame + " B", true);
        for (int tier : new int[] {250, 1000, 5000, 10000}) {
            // native
            command("vfxsample particle compare native " + tier);
            ticks(60);
            long lane = 0, laneAlloc = 0;
            int samples = 0, alive = 0, drawn = 0, runs = 0;
            long gc0 = gcCount(), gcMs0 = gcMs();
            recordStart();
            for (int i = 0; i < 20; i++) {
                ticks(5);
                lane += stat("simulateUs") + stat("meshUs");
                laneAlloc += stat("allocBytes");
                alive = Math.max(alive, counts()[0]);
                drawn = Math.max(drawn, stat("drawn"));
                runs = Math.max(runs, stat("runs"));
                samples++;
            }
            Window n = recordStop();
            long gcN = gcCount() - gc0, gcMsN = gcMs() - gcMs0;
            check("compare native " + tier + ": population reached", alive >= tier * .85 && alive <= tier * 1.15, "alive " + alive);
            write(String.format(Locale.ROOT, "MEASURE compare native %d: alive %d, drawn %d, runs %d, frame median %.2f ms p95 %.2f ms,"
                + " lane CPU %.0f us/frame, lane alloc %d B/frame, render-thread alloc %d B/frame, GC %d (%d ms)",
                tier, alive, drawn, runs, n.median, n.p95, lane / (double) samples, laneAlloc / samples, n.allocPerFrame, gcN, gcMsN), true);
            if (tier == 10000) capture("particles-compare-native-10000");
            command("vfxsample particle stop");
            await(() -> { try { return counts()[0] == 0; } catch (Exception e) { return false; } }, 120);
            ticks(10);
            // vanilla
            command("vfxsample particle compare vanilla " + tier);
            ticks(60);
            int vAlive = 0;
            gc0 = gcCount(); gcMs0 = gcMs();
            recordStart();
            for (int i = 0; i < 20; i++) {
                ticks(5);
                vAlive = Math.max(vAlive, vanillaCount());
            }
            Window v = recordStop();
            gcN = gcCount() - gc0; gcMsN = gcMs() - gcMs0;
            check("compare vanilla " + tier + ": population reached", vAlive >= tier * .85, "alive " + vAlive);
            write(String.format(Locale.ROOT, "MEASURE compare vanilla %d: alive %d, frame median %.2f ms p95 %.2f ms,"
                + " render-thread alloc %d B/frame, GC %d (%d ms)", tier, vAlive, v.median, v.p95, v.allocPerFrame, gcN, gcMsN), true);
            write(String.format(Locale.ROOT, "MEASURE compare %d: native/vanilla frame median %.2f, p95 %.2f, alloc/frame %d vs %d B",
                tier, n.median / Math.max(1e-6, v.median), n.p95 / Math.max(1e-6, v.p95), n.allocPerFrame, v.allocPerFrame), true);
            if (tier == 10000) capture("particles-compare-vanilla-10000");
            command("vfxsample particle stop");
            await(() -> onClientQuiet(() -> Integer.parseInt(mc.particleEngine.countParticles()) == 0), 120);
            ticks(10);
        }
    }

    // -------------------------------------------------------------------------------------------- measurement

    private record Window(double median, double p95, long allocPerFrame, int frames) {}

    private void recordStart() {
        frames = 0;
        recording = true;
    }

    private Window recordStop() {
        recording = false;
        int n = frames;
        if (n == 0) return new Window(0, 0, 0, 0);
        double[] t = Arrays.copyOf(FRAMES, n);
        Arrays.sort(t);
        long alloc = 0;
        for (int i = 0; i < n; i++) alloc += ALLOC[i];
        return new Window(t[n / 2], t[Math.min(n - 1, (int) Math.ceil(n * .95) - 1)], alloc / n, n);
    }

    private Window window(int ticks) throws Exception {
        recordStart();
        ticks(ticks);
        return recordStop();
    }

    private static long gcCount() {
        long n = 0;
        for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) n += Math.max(0, b.getCollectionCount());
        return n;
    }

    private static long gcMs() {
        long n = 0;
        for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) n += Math.max(0, b.getCollectionTime());
        return n;
    }

    private int vanillaCount() throws Exception { return onClient(() -> Integer.parseInt(mc.particleEngine.countParticles())); }

    // -------------------------------------------------------------------------------------------- counters

    private int[] counts() throws Exception { return onClient(ClientHooks::particleCounts); }

    private String summary() throws Exception { return onClient(ClientHooks::particleSummary); }

    /** A counter of the particle summary line ("drawn 120", "simulateUs 35"). */
    private int stat(String name) throws Exception { return stat(summary(), name); }

    private static int stat(String frame, String name) {
        Matcher m = java.util.regex.Pattern.compile("\\b" + name + " (\\d+)").matcher(frame);
        return m.find() ? (int) Math.min(Integer.MAX_VALUE, Long.parseLong(m.group(1))) : 0;
    }

    // -------------------------------------------------------------------------------------------- helpers

    private float[] grab() throws Exception {
        ticks(1);
        return grabNow();
    }

    /** Current main target as RGB floats (downsampled by 4). */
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

    private void until(int tick) throws InterruptedException {
        MinecraftServer s = server();
        while (s.getTickCount() < tick && !s.isStopped()) Thread.sleep(5);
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
