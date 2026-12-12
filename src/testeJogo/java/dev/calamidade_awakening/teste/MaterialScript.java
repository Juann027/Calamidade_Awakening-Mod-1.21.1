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
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 0.16.4: focused Material &amp; Emission validation in game, one client launch (xvfb-run -a ./gradlew
 * testMaterialsGame), with the VFX Sample's Material Laboratory: idle cost of the primitive lane, every demo at night
 * and day (primitives drawn, image changed, bloom composite), the HERO strike to its natural end (cleanup), the
 * per-profile primitive caps under stress and release after stop. Report in {@code calamidade-material.txt}. Software
 * rendering: counters and image differences are checked; frame times are trends only; no visual approval is implied.
 */
final class MaterialScript implements Runnable {
    private static final Path REPORT = Path.of("calamidade-material.txt");
    private static boolean started;
    private final Minecraft mc = Minecraft.getInstance();
    private int passed, failed;

    static void register() {
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ScreenEvent.Init.Post event) -> {
            String skip = Component.translatable("selectWorld.backupJoinSkipButton").getString();
            for (var item : event.getListenersList())
                if (item instanceof net.minecraft.client.gui.components.Button button && button.getMessage().getString().equals(skip)) {
                    Minecraft.getInstance().execute(button::onPress);
                    return;
                }
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            Minecraft mc = Minecraft.getInstance();
            if (started || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
            started = true;
            Thread thread = new Thread(new MaterialScript(), "Calamidade material test");
            thread.setDaemon(true);
            thread.start();
        });
    }

    @Override
    public void run() {
        try {
            write("# Calamidade_Awakening 0.16.4: Material & Emission in game, " + java.time.LocalDateTime.now(), false);
            prepare();
            idle();
            for (String demo : new String[] {"materials", "plasma", "electric", "corona", "geometry", "lighting"}) {
                demo(demo, 18000, "night");
                demo(demo, 6000, "day");
            }
            hero();
            stress();
            idleAfter();
            write("END material", true);
        } catch (Throwable failure) {
            check("material script without exception", false, failure.toString());
            failure.printStackTrace();
        } finally {
            System.out.println("[TEST] material: " + passed + " passed, " + failed + " failed");
            mc.execute(mc::stop);
        }
    }

    private MinecraftServer server() { return mc.getSingleplayerServer(); }
    private ServerLevel overworld() { return server().overworld(); }
    private ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    private static final int X = -21000, Z = 0;

    private void prepare() throws Exception {
        ticks(40);
        onServer(() -> {
            server().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server());
            server().getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server());
            server().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server());
            overworld().setDayTime(18000);
            server().getPlayerList().op(player().getGameProfile());
            player().setGameMode(GameType.CREATIVE);
            player().getAbilities().flying = true;
            player().onUpdateAbilities();
        });
        place(0, 3, 0, 180, 0);
        onClient(() -> { mc.options.pauseOnLostFocus = false; mc.options.hideGui = true; return null; });
        onClient(() -> { ClientHooks.coordinator().select(QualityMode.HIGH); return null; });
        ticks(20);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 1200);
        ticks(20);
    }

    private void place(double dx, double y, double dz, float yaw, float pitch) throws Exception {
        onServer(() -> player().teleportTo(overworld(), X + .5 + dx, y, Z + .5 + dz, yaw, pitch));
        ticks(3);
    }

    // -------------------------------------------------------------------------------------------- cases

    private void idle() throws Exception {
        int prims = 0, composites = 0;
        double prepare = 0;
        for (int i = 0; i < 8; i++) {
            ticks(5);
            prims = Math.max(prims, stat("primitives"));
            composites = Math.max(composites, stat("composites"));
            prepare = Math.max(prepare, statD("prepareMs"));
        }
        check("idle: no primitive resolved", prims == 0, "max " + prims);
        check("idle: no bloom composite", composites == 0, "max " + composites);
        check("idle: trail lane does no preparation work", prepare == 0, "max " + fmt(prepare) + " ms");
        write("MEASURE idle frame " + fmt(frameMs(40)) + " ms", true);
    }

    private void idleAfter() throws Exception {
        ticks(20);
        int prims = stat("primitives"), drawn = stat("primitivesDrawn"), quads = stat("primitiveQuads");
        double prepare = statD("prepareMs");
        check("after the lab: no primitive left, lane idle", prims == 0 && drawn == 0 && quads == 0 && prepare == 0,
            "resolved " + prims + ", drawn " + drawn + ", quads " + quads + ", prepare " + fmt(prepare) + " ms");
    }

    private void demo(String demo, int time, String label) throws Exception {
        onServer(() -> overworld().setDayTime(time));
        ticks(10);
        float[] before = grab();
        command("vfxsample material " + demo);
        ticks(40);
        int drawn = 0, quads = 0, composites = 0, blooming = 0;
        float[] image = null;
        for (int i = 0; i < 6; i++) {
            ticks(2);
            drawn = Math.max(drawn, stat("primitivesDrawn"));
            quads = Math.max(quads, stat("primitiveQuads"));
            composites = Math.max(composites, stat("composites"));
            blooming = Math.max(blooming, stat("blooming"));
            if (image == null) image = grabNow();
        }
        capture("material-" + demo + "-" + label);
        check(demo + " (" + label + "): primitives drawn", drawn > 0, "drawn " + drawn + ", quads " + quads);
        double d = diff(before, image);
        check(demo + " (" + label + "): the effect changes the image", d > .004, "mean diff " + fmt(d));
        if (blooming > 0) check(demo + " (" + label + "): blooming hosts composed once", composites == 1,
            "blooming " + blooming + ", composites " + composites);
        int rejected = stat("primitivesRejected");
        check(demo + " (" + label + "): nothing over the HIGH cap", rejected == 0, "rejected " + rejected);
        command("vfxsample material stop");
        ticks(15);
        int left = stat("primitives");
        check(demo + " (" + label + "): stop releases its primitives", left == 0, "resolved " + left);
    }

    private void hero() throws Exception {
        onServer(() -> overworld().setDayTime(18000));
        ticks(10);
        int start = onServer(() -> server().getTickCount());
        command("vfxsample material hero");
        int drawn = 0;
        for (int t = 20; t <= 120; t += 10) {
            until(start + t);
            drawn = Math.max(drawn, stat("primitivesDrawn"));
            if (t == 80) capture("material-hero-strike");
        }
        check("hero: primitives drawn during the strike", drawn > 0, "max drawn " + drawn);
        until(start + 200);
        ticks(30);
        int left = stat("primitives") + field("lastPasses");
        check("hero: natural end leaves no primitive and no pass", left == 0, "remaining " + left);
    }

    private void stress() throws Exception {
        onServer(() -> overworld().setDayTime(18000));
        double idle = frameMs(30);

        String[][] profiles = {{"HIGH", "256"}, {"BALANCED", "128"}, {"LOW", "48"}};
        for (String[] p : profiles) {
            QualityMode mode = QualityMode.valueOf(p[0]);
            onClient(() -> { ClientHooks.coordinator().select(mode); return null; });
            // Give each profile the same live window, even on slow software renderers.
            command("vfxsample material stress 16");
            ticks(40);
            int drawn = 0, resolved = 0, quads = 0;
            for (int i = 0; i < 5; i++) {
                ticks(2);
                drawn = Math.max(drawn, stat("primitivesDrawn"));
                resolved = Math.max(resolved, stat("primitives"));
                quads = Math.max(quads, stat("primitiveQuads"));
            }
            int cap = Integer.parseInt(p[1]);
            check("stress 16 at " + p[0] + ": primitives drawn within the cap", drawn > 0 && drawn <= cap,
                "drawn " + drawn + " of " + resolved + " resolved, cap " + cap + ", quads " + quads);
            int segments = p[0].equals("LOW") ? 2500 : p[0].equals("BALANCED") ? 6000 : Integer.MAX_VALUE;
            check("stress 16 at " + p[0] + ": quads within the lane's segment budget", quads <= segments, "quads " + quads);
            if (p[0].equals("LOW")) capture("material-stress-16-low");
            else {
                command("vfxsample material stop");
                ticks(15);
            }
        }
        double loaded = frameMs(30);
        write("MEASURE stress 16 (LOW) frame " + fmt(loaded) + " ms vs idle " + fmt(idle) + " ms (llvmpipe, trend only)", true);
        onClient(() -> { ClientHooks.coordinator().select(QualityMode.HIGH); return null; });
        command("vfxsample material stop");
        ticks(15);
    }

    private Object trailStats() throws Exception {
        return onClient(() -> {
            try {
                var f = Class.forName("dev.calamidade_awakening.client.PerfOverlay").getDeclaredField("trailStats");
                f.setAccessible(true);
                return f.get(null);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException("trailStats", e); }
        });
    }

    private double statD(String name) throws Exception {
        Object stats = trailStats();
        if (stats == null) return 0;
        return onClient(() -> {
            try {
                var f = stats.getClass().getDeclaredField(name);
                f.setAccessible(true);
                return ((Number) f.get(stats)).doubleValue();
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(name, e); }
        });
    }

    private int stat(String name) throws Exception { return (int) statD(name); }

    // -------------------------------------------------------------------------------------------- helpers

    private record Watch(int max, float[] image) {}

    /**
     * Polls a PerfOverlay counter on every rendered frame between two server ticks and keeps the image of the first
     * frame with the highest value (software rendering can draw fewer frames than ticks during heavy scenes).
     */
    private Watch watch(String name, int from, int to) throws Exception {
        until(from);
        int best = 0;
        float[] image = null;
        while (server().getTickCount() < to && !server().isStopped()) {
            int value = field(name);
            if (value > best || image == null) { best = Math.max(best, value); image = grabNow(); }
            Thread.sleep(2);
        }
        return new Watch(best, image);
    }

    private float[] grab() throws Exception {
        ticks(1);
        return grabNow();
    }

    /** Current main target as RGB floats (downsampled by 4 for speed). */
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

    private static String fmt(double v) { return String.format(java.util.Locale.ROOT, "%.4f", v); }

    private int field(String name) throws Exception {
        return onClient(() -> {
            try {
                var f = Class.forName("dev.calamidade_awakening.client.PerfOverlay").getDeclaredField(name);
                f.setAccessible(true);
                return ((Number) f.get(null)).intValue();
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(name, e); }
        });
    }

    private double frameMs(int ticks) throws Exception {
        double sum = 0;
        int n = 0;
        for (int i = 0; i < ticks; i += 5) {
            ticks(5);
            int fps = onClient(mc::getFps);
            if (fps > 0) { sum += 1000.0 / fps; n++; }
        }
        return n == 0 ? 0 : sum / n;
    }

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
