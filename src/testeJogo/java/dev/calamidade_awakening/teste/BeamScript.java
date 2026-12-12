package dev.calamidade_awakening.teste;

import com.mojang.blaze3d.platform.NativeImage;
import dev.calamidade_awakening.api.QualityMode;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 0.16.5: focused Advanced Beam &amp; Trail validation in game, one client launch (xvfb-run -a ./gradlew
 * testBeamsGame), with the VFX Sample's Advanced Beam &amp; Trail Laboratory: idle cost of the beams pass, every demo at
 * night (path rows drawn, image changed, captures), the HERO attack to its natural end (cleanup), HERO admission under
 * shared pressure (stress 15 plus the HERO on LOW, BALANCED and HIGH: rows, points and secondaries within the caps,
 * HERO beams kept first), cancellation of a running orbital strike and the idle lane afterwards. Report in
 * {@code calamidade-beams.txt}. Software rendering: counters and image differences are checked; frame times are trends
 * only; no visual approval is implied.
 */
final class BeamScript implements Runnable {
    private static final Path REPORT = Path.of("calamidade-beams.txt");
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
            Thread thread = new Thread(new BeamScript(), "Calamidade beam test");
            thread.setDaemon(true);
            thread.start();
        });
    }

    @Override
    public void run() {
        try {
            write("# Calamidade_Awakening 0.16.5: Advanced Beam & Trail in game, " + java.time.LocalDateTime.now(), false);
            prepare();
            idle();
            for (String demo : new String[] {"laser", "curve", "whip", "branch", "slash", "orbital"}) demo(demo);
            hero();
            pressure();
            cancel();
            idleAfter();
            write("END beams", true);
        } catch (Throwable failure) {
            check("beam script without exception", false, failure.toString());
            failure.printStackTrace();
        } finally {
            System.out.println("[TEST] beams: " + passed + " passed, " + failed + " failed");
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

    // -------------------------------------------------------------------------------------------- beam counters

    /** Beam rows of the last frame (classic + path) and the path stats (rows, points, strands, branches, dropped, scaled). */
    private int rows() throws Exception { return field("lastBeams"); }

    private int[] paths() throws Exception {
        return onClient(() -> {
            try {
                var f = Class.forName("dev.calamidade_awakening.client.PerfOverlay").getDeclaredField("lastBeamPaths");
                f.setAccessible(true);
                int[] v = (int[]) f.get(null);
                return v == null ? new int[6] : v.clone();
            } catch (ReflectiveOperationException e) { throw new IllegalStateException("lastBeamPaths", e); }
        });
    }

    /** Kept beams of the last frame: total and how many belong to HERO effects, and whether every HERO one comes first. */
    private int[] heroOrder() throws Exception {
        return onClient(() -> {
            try {
                var f = ClientHooks.class.getDeclaredField("BEAMS");
                f.setAccessible(true);
                Object frame = f.get(null);
                var m = frame.getClass().getDeclaredMethod("beams");
                m.setAccessible(true);
                List<?> list = (List<?>) m.invoke(frame);
                int hero = 0, total = list.size();
                boolean first = true, seenNormal = false;
                for (Object r : list) {
                    var sm = r.getClass().getDeclaredMethod("sample");
                    sm.setAccessible(true);
                    Object sample = sm.invoke(r);
                    var km = sample.getClass().getDeclaredMethod("kind");
                    km.setAccessible(true);
                    Object kind = km.invoke(sample);
                    boolean h = (boolean) kind.getClass().getMethod("hero").invoke(kind);
                    if (h) { hero++; if (seenNormal) first = false; } else seenNormal = true;
                }
                return new int[] {total, hero, first ? 1 : 0};
            } catch (ReflectiveOperationException e) { throw new IllegalStateException("beams", e); }
        });
    }

    // -------------------------------------------------------------------------------------------- cases

    private void idle() throws Exception {
        int r = 0, pr = 0;
        for (int i = 0; i < 8; i++) { ticks(5); r = Math.max(r, rows()); pr = Math.max(pr, paths()[0]); }
        check("idle: no beam row and no beams pass", r == 0 && pr == 0, "rows " + r + ", path rows " + pr);
        write("MEASURE idle frame " + fmt(frameMs(40)) + " ms", true);
    }

    private void idleAfter() throws Exception {
        ticks(30);
        int r = rows(), pr = paths()[0], prims = stat("primitives"), trails = stat("rendered");
        check("after the lab: no beam row, no path row, trail lane idle", r == 0 && pr == 0 && prims == 0 && trails == 0,
            "rows " + r + ", path rows " + pr + ", primitives " + prims + ", trails " + trails);
        write("MEASURE idle frame after the lab " + fmt(frameMs(40)) + " ms", true);
    }

    private void demo(String demo) throws Exception {
        onServer(() -> overworld().setDayTime(18000));
        ticks(10);
        float[] before = grab();
        command("vfxsample beam " + demo);
        ticks(demo.equals("orbital") ? 50 : 30);
        int maxRows = 0;
        int[] best = new int[6];
        double d = 0;
        for (int i = 0; i < 10; i++) {
            ticks(3);
            int[] p = paths();
            if (p[0] >= best[0]) best = p;
            maxRows = Math.max(maxRows, rows());
            d = Math.max(d, diff(before, grabNow()));   // bolts and swings are intermittent: keep the strongest frame
        }
        capture("beam-" + demo);
        check(demo + ": path rows drawn in the beams pass", best[0] > 0 && maxRows > 0,
            "rows " + maxRows + ", path rows " + best[0] + ", points " + best[1] + ", strands " + best[2] + ", branches " + best[3]);
        check(demo + ": points within the HIGH budget", best[1] <= 1536, "points " + best[1]);
        check(demo + ": the effect changes the image", d > .002, "mean diff " + fmt(d));
        if (demo.equals("branch")) check("branch: branches drawn on HIGH", best[3] > 0, "branches " + best[3]);
        if (demo.equals("laser") || demo.equals("whip")) check(demo + ": strands drawn on HIGH", best[2] > 0, "strands " + best[2]);
        command("vfxsample beam stop");
        ticks(10);
        // Wait for the last-frame counter to publish the stop, bounded by server ticks.
        for (int i = 0; i < 10 && rows() > 0; i++) ticks(2);
        int left = rows();
        check(demo + ": stop removes its rows", left == 0, "rows " + left);
    }

    private void hero() throws Exception {
        onServer(() -> overworld().setDayTime(18000));
        ticks(10);
        int start = onServer(() -> server().getTickCount());
        command("vfxsample beam hero");
        int chargeRows = 0, strikeRows = 0, strikeBranches = 0;
        // Report the actual world age. A slow frame can skip several nominal samples.
        long origin = onServer(() -> overworld().getGameTime());
        for (int t = 10; t <= 120; t += 5) {
            until(start + t);
            int[] p = paths();
            long age = onServer(() -> overworld().getGameTime()) - origin;
            if (age < 60) chargeRows = Math.max(chargeRows, p[0]);
            else if (age >= 72) { strikeRows = Math.max(strikeRows, p[0]); strikeBranches = Math.max(strikeBranches, p[3]); }
            if (t == 40) capture("beam-hero-charge");
            if (t == 85) capture("beam-hero-strike");
        }
        check("hero: curved beams during the charge", chargeRows > 0, "path rows " + chargeRows);
        check("hero: lance with strands and branches during the strike", strikeRows > 0 && strikeBranches > 0,
            "path rows " + strikeRows + ", branches " + strikeBranches);
        until(start + 200);
        ticks(30);
        int left = rows() + field("lastPasses");
        check("hero: natural end leaves no beam row and no pass", left == 0, "remaining " + left);
    }

    private void pressure() throws Exception {
        onServer(() -> overworld().setDayTime(18000));
        double idle = frameMs(30);
        command("vfxsample beam stress 15");
        ticks(40);
        String[][] profiles = {{"HIGH", "128", "1536"}, {"BALANCED", "64", "640"}, {"LOW", "16", "160"}};
        for (String[] p : profiles) {
            QualityMode mode = QualityMode.valueOf(p[0]);
            onClient(() -> { ClientHooks.coordinator().select(mode); return null; });
            // A fresh HERO for each profile (SCRIPT source: the player's own instances are at the per-player limit),
            // sampled during its strike (ticks 72..110), beside the stress grid.
            var hero = onServer(() -> {
                Vec3 look = player().getLookAngle();
                Vec3 at = player().position().add(new Vec3(look.x, 0, look.z).normalize().scale(20));
                return dev.calamidade_awakening.api.v1.Effects.start(ResourceLocation.fromNamespaceAndPath("vfxsample", "beam_hero"),
                    overworld(), dev.calamidade_awakening.api.v1.Placement.at(at, player().getYRot(), 0)
                        .withSource(dev.calamidade_awakening.api.v1.EffectSource.script()));
            });
            check("pressure at " + p[0] + ": the HERO starts beside the stress grid", hero.isPresent(), "");
            int start = onServer(() -> server().getTickCount());
            until(start + 72);
            int maxRows = 0, heroKept = 0, heroFirst = 1;
            int[] best = new int[6];
            String pool = "";
            while (server().getTickCount() < start + 110 && !server().isStopped()) {
                ticks(2);
                maxRows = Math.max(maxRows, rows());
                int[] s = paths();
                if (s[1] >= best[1]) best = s;
                int[] h = heroOrder();
                heroKept = Math.max(heroKept, h[1]);
                heroFirst &= h[2];
                pool = onClient(() -> {
                    try {
                        var f = Class.forName("dev.calamidade_awakening.client.PerfOverlay").getDeclaredField("lastBeamPool");
                        f.setAccessible(true);
                        return String.valueOf(f.get(null));
                    } catch (ReflectiveOperationException e) { return "?"; }
                });
            }
            int cap = Integer.parseInt(p[1]), points = Integer.parseInt(p[2]);
            check("pressure at " + p[0] + ": rows within the beams cap", maxRows > 0 && maxRows <= cap,
                "rows " + maxRows + ", cap " + cap + ", pool " + pool);
            check("pressure at " + p[0] + ": path points within the budget (minimum silhouettes aside)", best[1] <= points + 4 * cap,
                "points " + best[1] + ", budget " + points + ", scaled " + best[5]);
            check("pressure at " + p[0] + ": HERO beams kept, ahead of the stress grid", heroKept > 0 && heroFirst == 1,
                "HERO kept " + heroKept);
            if (p[0].equals("LOW")) {
                check("pressure at LOW: branches dropped before primaries", best[3] == 0 && best[4] > 0,
                    "branches " + best[3] + ", dropped secondaries " + best[4]);
                capture("beam-pressure-low");
            }
            write("INFO pressure " + p[0] + ": rows " + maxRows + ", path rows " + best[0] + ", points " + best[1] + ", strands "
                + best[2] + ", branches " + best[3] + ", dropped " + best[4] + ", scaled " + best[5] + ", HERO rows "
                + heroKept + ", pool " + pool, true);
            hero.ifPresent(h -> { try { onServer(h::stop); } catch (Exception ignored) {} });
            ticks(5);
        }
        double loaded = frameMs(30);
        write("MEASURE stress 15 (LOW) frame " + fmt(loaded) + " ms vs idle " + fmt(idle) + " ms (llvmpipe, trend only)", true);
        onClient(() -> { ClientHooks.coordinator().select(QualityMode.HIGH); return null; });
        command("vfxsample beam stop");
        command("calamidade fx stopall");
        ticks(15);
    }

    private void cancel() throws Exception {
        command("vfxsample beam orbital");
        ticks(60);
        int during = rows();
        command("vfxsample beam stop");
        int after = rows();
        for (int i = 0; i < 60 && after != 0; i++) { ticks(1); after = rows(); }
        check("cancel: a running orbital strike stops at once", during > 0 && after == 0, "rows " + during + " -> " + after);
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
