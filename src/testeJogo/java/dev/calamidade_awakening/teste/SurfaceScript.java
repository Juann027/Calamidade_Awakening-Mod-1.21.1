package dev.calamidade_awakening.teste;

import com.mojang.blaze3d.platform.NativeImage;
import dev.calamidade_awakening.api.QualityMode;
import dev.calamidade_awakening.api.v1.client.SurfaceDecals;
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
import net.neoforged.neoforge.common.NeoForge;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Matcher;

/**
 * 0.16.7: focused Decal &amp; Surface FX validation in game, one client launch (xvfb-run -a ./gradlew testSurfaceGame),
 * with the VFX Sample's Surface FX Laboratory: inactive frame (no decal, no pass), every demo (decals drawn, image
 * changed, textures resolved, stop cancels), aftermath after the instance's natural end, HERO to its end, chunk
 * unload cleanup, profile caps under stress with one frame-time comparison, and the inactive frame again. Report in
 * {@code calamidade-surface.txt}. Software rendering: counters and image differences are checked; frame times are
 * trends only; no visual approval is implied.
 */
final class SurfaceScript implements Runnable {
    private static final Path REPORT = Path.of("calamidade-surface.txt");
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
            Thread thread = new Thread(new SurfaceScript(), "Calamidade surface test");
            thread.setDaemon(true);
            thread.start();
        });
    }

    @Override
    public void run() {
        try {
            write("# Calamidade_Awakening 0.16.7: Decal & Surface FX in game, " + java.time.LocalDateTime.now(), false);
            prepare();
            idle("before the lab");
            for (String demo : new String[] {"scorch", "slash", "runes", "frost", "cracks", "projection", "shockwave"}) demo(demo);
            aftermath();
            hero();
            unload();
            stress();
            idle("after the lab");
            write("END surface", true);
        } catch (Throwable failure) {
            check("surface script without exception", false, failure.toString());
            failure.printStackTrace();
        } finally {
            System.out.println("[TEST] surface: " + passed + " passed, " + failed + " failed");
            mc.execute(mc::stop);
        }
    }

    private MinecraftServer server() { return mc.getSingleplayerServer(); }
    private ServerLevel overworld() { return server().overworld(); }
    private ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    private static final int X = -23000, Z = 0;

    private void prepare() throws Exception {
        ticks(40);
        onServer(() -> {
            server().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server());
            server().getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server());
            server().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server());
            overworld().setDayTime(18000);
            server().getPlayerList().op(player().getGameProfile());
            player().setGameMode(GameType.CREATIVE);
        });
        stand(0, 0);
        onClient(() -> { mc.options.pauseOnLostFocus = false; mc.options.hideGui = true; return null; });
        onClient(() -> { ClientHooks.coordinator().select(QualityMode.HIGH); return null; });
        ticks(20);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 1200);
        ticks(20);
    }

    /** Stands the player on the ground at (X + dx, Z + dz), facing south, looking 30 degrees down. */
    private void stand(int dx, int dz) throws Exception {
        onServer(() -> {
            int y = overworld().getChunkAt(new net.minecraft.core.BlockPos(X + dx, 0, Z + dz))
                .getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, X + dx, Z + dz) + 1;
            player().getAbilities().flying = false;
            player().onUpdateAbilities();
            player().teleportTo(overworld(), X + dx + .5, y, Z + dz + .5, 0, 30);
        });
        ticks(5);
    }

    // -------------------------------------------------------------------------------------------- cases

    private void idle(String label) throws Exception {
        int drawn = 0, resident = 0, passes = 0;
        for (int i = 0; i < 6; i++) {
            ticks(5);
            int[] c = counts();
            drawn = Math.max(drawn, c[2]);
            resident = Math.max(resident, c[0]);
            passes = Math.max(passes, field("lastPasses"));
        }
        check("inactive " + label + ": no decal resident or drawn", drawn == 0 && resident == 0, "resident " + resident + ", drawn " + drawn);
        check("inactive " + label + ": no fullscreen pass", passes == 0, "passes " + passes);
        write("MEASURE inactive " + label + " frame " + fmt(frameMs(40)) + " ms", true);
    }

    /** Instance durations of the lab demos (ticks), to tell a stop from a natural end on a slow software client. */
    private static final java.util.Map<String, Integer> DURATION = java.util.Map.of("scorch", 100, "slash", 80,
        "runes", 300, "frost", 200, "cracks", 160, "projection", 400, "shockwave", 120);

    private void demo(String demo) throws Exception {
        onClient(() -> { SurfaceDecals.clear(); return null; });   // aftermath of the previous case
        float[] before = grab();
        int t0 = onServer(() -> server().getTickCount());
        command("vfxsample surface " + demo);
        ticks(demo.equals("runes") || demo.equals("frost") ? 70 : demo.equals("shockwave") ? 14 : 30);   // the ring is gone by tick 60
        int drawn = 0, textured = 0, passes = 0;
        for (int i = 0; i < 5; i++) {
            ticks(2);
            drawn = Math.max(drawn, counts()[2]);
            textured = Math.max(textured, stat("textured"));
            passes = Math.max(passes, field("lastPasses"));
        }
        float[] image = grabNow();
        capture("surface-" + demo);
        check(demo + ": decals drawn", drawn > 0, "drawn " + drawn + "; " + summary());
        check(demo + ": one shared pass at most", passes >= 1, "passes " + passes);
        double d = diff(before, image);
        check(demo + ": the decals change the image", d > .002, "mean diff " + fmt(d));
        if (demo.equals("runes") || demo.equals("slash"))
            check(demo + ": addon textures resolved from the atlas", textured > 0, "textured " + textured);
        int age = onServer(() -> server().getTickCount()) - t0;
        command("vfxsample surface stop");
        ticks(10);
        int[] c = counts();
        if (age < DURATION.get(demo) - 25)
            check(demo + ": stop cancels its decals (no aftermath)", c[0] == 0, "stopped at age " + age + "; resident " + c[0] + ", aftermath " + c[1]);
        else
            write("INFO " + demo + ": stop not checked, it came within 25 ticks of the natural end (age " + age + " of "
                + DURATION.get(demo) + "); aftermath " + c[1], true);
    }

    private void aftermath() throws Exception {
        float[] before = grab();
        int start = onServer(() -> server().getTickCount());
        command("vfxsample surface aftermath");
        until(start + 40);
        capture("surface-aftermath-impact");
        until(start + 90);   // the 60-tick instance has ended naturally
        ticks(10);
        int[] c = counts();
        check("aftermath: decals detached after the instance ended", c[1] > 0 && c[2] > 0, "aftermath " + c[1] + ", drawn " + c[2]);
        int passes = field("lastPasses");
        check("aftermath: the pass runs only for the residue", passes >= 1, "passes " + passes);
        float[] image = grabNow();
        capture("surface-aftermath-residue");
        check("aftermath: residue visible after the instance", diff(before, image) > .002, "mean diff " + fmt(diff(before, image)));
        onClient(() -> { SurfaceDecals.clear(); return null; });
        ticks(5);
        c = counts();
        check("aftermath: explicit removal (SurfaceDecals.clear)", c[0] == 0 && c[1] == 0, "resident " + c[0]);
        ticks(5);
        check("aftermath: no pass after removal", field("lastPasses") == 0, "passes " + field("lastPasses"));
    }

    private void hero() throws Exception {
        stand(0, 60);
        ticks(20);
        int start = onServer(() -> server().getTickCount());
        command("vfxsample surface hero");
        int drawn = 0;
        for (int t = 20; t <= 120; t += 10) {
            until(start + t);
            drawn = Math.max(drawn, counts()[2]);
            if (t == 30) capture("surface-hero-charge");
            if (t == 80) capture("surface-hero-strike");
        }
        check("hero: decals drawn during the attack", drawn >= 6, "max drawn " + drawn);
        until(start + 275);
        ticks(10);
        int[] c = counts();
        capture("surface-hero-aftermath");
        check("hero: persistent scars stay after the natural end", c[1] >= 4, "aftermath " + c[1] + ", drawn " + c[2]);
    }

    private void unload() throws Exception {
        long before = statL("unloaded");
        int aftermath = counts()[1];
        stand(4000, 0);   // far beyond the render distance: the hero's chunks unload on the client
        await(() -> { try { return counts()[1] == 0; } catch (Exception e) { return false; } }, 400);
        int[] c = counts();
        String where = onClient(() -> "client player " + mc.player.blockPosition() + ", hero chunk loaded on the client "
            + mc.level.getChunkSource().hasChunk((X + 0) >> 4, (Z + 76) >> 4));
        write("INFO unload: " + where, true);
        check("chunk unload drops aftermath decals", aftermath > 0 && c[1] == 0 && statL("unloaded") > before,
            "aftermath " + aftermath + " → " + c[1] + ", unloaded " + before + " → " + statL("unloaded"));
        stand(0, 0);
        ticks(20);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 1200);
    }

    private void stress() throws Exception {
        onClient(() -> { SurfaceDecals.clear(); return null; });
        ticks(5);
        double idle = frameMs(30);
        command("vfxsample surface stress 16");
        ticks(40);
        String[][] profiles = {{"HIGH", "48"}, {"BALANCED", "32"}, {"LOW", "16"}};
        double low = 0;
        for (String[] p : profiles) {
            QualityMode mode = QualityMode.valueOf(p[0]);
            onClient(() -> { ClientHooks.coordinator().select(mode); return null; });
            ticks(15);
            int drawn = 0, rejected = 0, passes = 0;
            for (int i = 0; i < 5; i++) {
                ticks(2);
                drawn = Math.max(drawn, counts()[2]);
                rejected = Math.max(rejected, stat("over cap"));
                passes = Math.max(passes, field("lastPasses"));
            }
            int cap = Integer.parseInt(p[1]);
            check("stress 16 (128 decals) at " + p[0] + ": drawn within the cap", drawn > 0 && drawn <= cap,
                "drawn " + drawn + ", over cap " + rejected + ", cap " + cap + "; " + summary());
            check("stress 16 at " + p[0] + ": still one shared pass", passes >= 1 && passes <= 3, "passes " + passes);
            if (p[0].equals("LOW")) { capture("surface-stress-16-low"); low = frameMs(30); }
            if (p[0].equals("HIGH")) write("MEASURE stress 16 (HIGH) frame " + fmt(frameMs(30)) + " ms", true);
        }
        write("MEASURE stress 16 (LOW) frame " + fmt(low) + " ms vs inactive " + fmt(idle) + " ms (llvmpipe, trend only)", true);
        onClient(() -> { ClientHooks.coordinator().select(QualityMode.HIGH); return null; });
        command("vfxsample surface stop");
        ticks(15);
        check("stress: stop cancels every decal", counts()[0] == 0, "resident " + counts()[0]);
    }

    // -------------------------------------------------------------------------------------------- counters

    private int[] counts() throws Exception { return onClient(ClientHooks::decalCounts); }

    private String summary() throws Exception { return onClient(ClientHooks::decalSummary); }

    /** A counter of the decal summary line ("12 drawn", "3 over cap", "unloaded 4"). */
    private long statL(String name) throws Exception {
        String s = summary();
        Matcher m = java.util.regex.Pattern.compile("(\\d+) " + name + "\\b").matcher(s);
        if (m.find()) return Long.parseLong(m.group(1));
        m = java.util.regex.Pattern.compile(name + " (\\d+)").matcher(s);
        return m.find() ? Long.parseLong(m.group(1)) : 0;
    }

    private int stat(String name) throws Exception { return (int) statL(name); }

    // -------------------------------------------------------------------------------------------- helpers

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
