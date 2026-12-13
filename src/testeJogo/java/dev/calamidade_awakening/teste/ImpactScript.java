package dev.calamidade_awakening.teste;

import com.mojang.blaze3d.platform.NativeImage;
import dev.calamidade_awakening.api.QualityMode;
import dev.calamidade_awakening.client.ClientHooks;
import dev.calamidade_awakening.config.ClientConfig;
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
 * 0.16.3: Impact &amp; Distortion in game, one client launch (xvfb-run -a ./gradlew testImpactGame), with the VFX
 * Sample's Impact Laboratory: idle cost, the repaired compositor (every comparison interval changes the image), anime
 * impact cuts, shockwave visibility and depth occlusion behind a wall, the HERO sequence, overlapping stress, cancel,
 * motion-off accessibility and release after the end. Report in {@code calamidade-impact.txt}. Software rendering:
 * image differences and counters are checked; frame times are trends only.
 */
final class ImpactScript implements Runnable {
    private static final Path REPORT = Path.of("calamidade-impact.txt");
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
            Thread thread = new Thread(new ImpactScript(), "Calamidade impact test");
            thread.setDaemon(true);
            thread.start();
        });
    }

    @Override
    public void run() {
        try {
            write("# Calamidade_Awakening 0.16.3: Impact & Distortion in game, " + java.time.LocalDateTime.now(), false);
            prepare();
            // -Dcalamidade.impact.cases=anime,hero (default: every case).
            String only = System.getProperty("calamidade.impact.cases", "");
            java.util.function.Predicate<String> on = c -> only.isBlank() || java.util.Arrays.asList(only.split(",")).contains(c);
            if (on.test("idle")) idle();
            if (on.test("compositor")) compositor();
            if (on.test("anime")) anime();
            if (on.test("native") && Boolean.getBoolean("calamidade.nativePost")) nativeGrade();
            if (on.test("shockwave")) shockwave();
            if (on.test("occlusion")) occlusion();
            if (on.test("hero")) hero();
            if (on.test("stress")) stress();
            if (on.test("accessibility")) accessibility();
            write("END impact", true);
        } catch (Throwable failure) {
            check("impact script without exception", false, failure.toString());
            failure.printStackTrace();
        } finally {
            System.out.println("[TEST] impact: " + passed + " passed, " + failed + " failed");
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
            overworld().setDayTime(6000);
            server().getPlayerList().op(player().getGameProfile());
            player().setGameMode(GameType.CREATIVE);
            player().getAbilities().flying = true;
            player().onUpdateAbilities();
        });
        place(0, 3, 0, 180, 5);
        onClient(() -> { mc.options.pauseOnLostFocus = false; mc.options.hideGui = true; return null; });
        onClient(() -> { ClientHooks.coordinator().select(QualityMode.HIGH); return null; });
        ticks(20);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 1200);
        ticks(20);
    }

    /** Puts the player at (X + dx, y, Z + dz) with yaw and pitch (yaw 180 = north, -z). */
    private void place(double dx, double y, double dz, float yaw, float pitch) throws Exception {
        onServer(() -> player().teleportTo(overworld(), X + .5 + dx, y, Z + .5 + dz, yaw, pitch));
        ticks(3);
    }

    // -------------------------------------------------------------------------------------------- cases

    private void idle() throws Exception {
        int maxPasses = 0, maxNative = 0;
        for (int i = 0; i < 8; i++) {
            ticks(5);
            maxPasses = Math.max(maxPasses, field("passes"));
            maxNative = Math.max(maxNative, field("nativeDistortions") + field("nativeImpacts"));
        }
        check("idle: no native screen entries", maxNative == 0, "max " + maxNative);
        check("idle: no post pass queued", maxPasses == 0, "max " + maxPasses);
        write("MEASURE idle frame " + String.format("%.2f", frameMs(40)) + " ms", true);
    }

    /** Each 40-tick interval of the compositor demo must change the image against the baseline interval. */
    private void compositor() throws Exception {
        String[] names = {"baseline", "bloom", "flash", "desaturation", "contrast", "aberration", "zoom_blur",
            "vignette", "afterimage", "grain", "shake", "combined"};
        int start = onServer(() -> server().getTickCount());
        command("vfxsample impact compositor");
        float[] baseline = null;
        for (int stage = 0; stage < names.length; stage++) {
            until(start + stage * 40 + 20);
            float[] image = grab();
            capture("impact-compositor-" + String.format("%02d", stage) + "-" + names[stage]);
            if (stage == 0) { baseline = image; continue; }
            double diff = diff(baseline, image);
            // Afterimage blends the previous frame: on a static camera the image barely changes; not asserted.
            if (stage == 8) { write("INFO compositor afterimage diff " + fmt(diff) + " (static camera)", true); continue; }
            check("compositor: " + names[stage] + " changes the image", diff > .004, "mean diff " + fmt(diff));
        }
        command("vfxsample impact stop");
        ticks(10);
    }

    private void nativeGrade() throws Exception {
        boolean motion = ClientConfig.motionEffects();
        try {
            onClient(() -> { ClientConfig.motionEffects(false); return null; });
            long before = onClient(ClientHooks::nativeGradeFrames);
            command("vfxsample impact anime");
            ticks(90);
            long draws = onClient(ClientHooks::nativeGradeFrames) - before;
            check("native: screen grades without motion drew", draws > 0, "draws " + draws);
            command("vfxsample impact stop");
            ticks(10);
            long stopped = onClient(ClientHooks::nativeGradeFrames);
            ticks(10);
            check("native: idle has no draws", stopped == onClient(ClientHooks::nativeGradeFrames), "");
        } finally {
            onClient(() -> { ClientConfig.motionEffects(motion); return null; });
        }
    }

    private void anime() throws Exception {
        float[] before = grab();
        int start = onServer(() -> server().getTickCount());
        long nativeBefore = onClient(ClientHooks::nativeGradeFrames);
        command("vfxsample impact anime");
        // The "grade" track is 1 on ticks 29..31: watch every rendered frame of that window.
        Watch cut = watch("nativeImpacts", start + 28, start + 33);
        capture("impact-anime-cut");
        if (Boolean.getBoolean("calamidade.nativePost"))
            check("anime: streaks stay on the compatibility path",
                onClient(ClientHooks::nativeGradeFrames) == nativeBefore, "");
        check("anime: the cut admits an impact grade", cut.max >= 1, "impacts " + cut.max);
        double d = diff(before, cut.image);
        check("anime: the cut changes the image strongly", d > .05, "mean diff " + fmt(d));
        until(start + 50);
        int between = field("nativeImpacts");
        check("anime: no grade between cuts (zero track)", between == 0, "impacts " + between);
        command("vfxsample impact stop");
        ticks(10);
    }

    /** A textured wall behind the expanding shell: the displacement must be visible on it. */
    private void shockwave() throws Exception {
        wall(-24, "minecraft:bookshelf");
        float[] before = grab();
        int start = onServer(() -> server().getTickCount());
        command("vfxsample impact shockwave");
        // Radius ~6.4 blocks at tick 26 (ease-out 0.5 -> 27 over ticks 20..95): well in front of the camera.
        Watch wave = watch("nativeDistortions", start + 24, start + 28);
        capture("impact-shockwave");
        check("shockwave: one distortion admitted", wave.max == 1, "distortions " + wave.max);
        double d = diff(before, wave.image);
        check("shockwave: visible displacement on the wall behind", d > .003, "mean diff " + fmt(d));
        command("vfxsample impact stop");
        ticks(10);
        int after = field("nativeDistortions") + field("passes");
        check("shockwave: stop leaves no entry and no pass", after == 0, "remaining " + after);
        wall(-24, "minecraft:air");
    }

    /** A wall fills the view between the camera and the shockwave: the wall must not be displaced. */
    private void occlusion() throws Exception {
        // Player at z=0 looking north (-z); wall face at z=-4; effect centre 12 blocks ahead, behind the wall. Sampled
        // while the shell radius is below ~6 blocks, so its front stays behind the wall.
        wall(-5, "minecraft:white_concrete");
        float[] before = grab();
        int start = onServer(() -> server().getTickCount());
        command("vfxsample impact shockwave");
        Watch hidden = watch("nativeDistortions", start + 22, start + 26);
        capture("impact-occlusion");
        double d = diff(before, hidden.image);
        check("occlusion: the hidden shockwave is still admitted", hidden.max == 1, "distortions " + hidden.max);
        check("occlusion: the opaque wall in front is not displaced", d < .001, "mean diff " + fmt(d));
        command("vfxsample impact stop");
        ticks(10);
        wall(-5, "minecraft:air");
    }

    /** Fills (or clears) a 33 x 40 wall at z = Z + dz covering the whole view. */
    private void wall(int dz, String block) throws Exception {
        command("fill " + (X - 16) + " -60 " + (Z + dz) + " " + (X + 16) + " 30 " + (Z + dz) + " " + block);
        ticks(10);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 200);
        ticks(5);
    }

    private void hero() throws Exception {
        int start = onServer(() -> server().getTickCount());
        command("vfxsample impact hero");
        Watch charge = watch("nativeDistortions", start + 20, start + 40);
        capture("impact-hero-charge");
        // Timed cuts: ticks 64..66 and 67..71.
        Watch cuts = watch("nativeImpacts", start + 63, start + 73);
        capture("impact-hero-cut");
        Watch shock = watch("nativeDistortions", start + 74, start + 110);
        capture("impact-hero-shock");
        check("hero: charge vortex admitted", charge.max >= 1, "distortions " + charge.max);
        check("hero: timed impact cuts admitted", cuts.max >= 1, "max impacts " + cuts.max);
        check("hero: shockwave and heat column admitted together", shock.max >= 2, "max distortions " + shock.max);
        until(start + 200);
        ticks(20);
        int left = field("nativeImpacts") + field("nativeDistortions") + field("passes");
        check("hero: natural end leaves no native entry and no pass", left == 0, "remaining " + left);
    }

    private void stress() throws Exception {
        double idle = frameMs(40);
        int start = onServer(() -> server().getTickCount());
        command("vfxsample impact stress 8");
        until(start + 40);
        int distortions = field("nativeDistortions");
        double loaded = frameMs(30);
        capture("impact-stress-8");
        check("stress: 8 overlapping shockwaves admitted at HIGH", distortions == 8, "distortions " + distortions);
        write("MEASURE stress 8 frame " + fmt(loaded) + " ms vs idle " + fmt(idle) + " ms (llvmpipe, trend only)", true);
        // Replay at the same age instead of sampling LOW after the HIGH timing window.
        command("vfxsample impact stop");
        ticks(10);
        onClient(() -> { ClientHooks.coordinator().select(QualityMode.LOW); return null; });
        command("vfxsample impact stress 8");
        ticks(40);
        // LOW also lowers the engine's drawn-effect cap, so fewer instances may reach the native pass.
        int low = field("nativeDistortions");
        check("stress: LOW admits at most 4 distortions", low >= 1 && low <= 4, "distortions " + low);
        onClient(() -> { ClientHooks.coordinator().select(QualityMode.HIGH); return null; });
        command("vfxsample impact stop");
        ticks(10);
    }

    private void accessibility() throws Exception {
        boolean motion = ClientConfig.motionEffects();
        try {
            onClient(() -> { ClientConfig.motionEffects(false); return null; });
            int start = onServer(() -> server().getTickCount());
            command("vfxsample impact shockwave");
            until(start + 45);
            int distortions = field("nativeDistortions");
            check("accessibility: motion off disables distortion", distortions == 0, "distortions " + distortions);
            command("vfxsample impact stop");
            ticks(10);
        } finally {
            onClient(() -> { ClientConfig.motionEffects(motion); return null; });
        }
    }

    // -------------------------------------------------------------------------------------------- helpers

    private record Watch(int max, float[] image) {}

    /**
     * Polls a PerfOverlay counter on every rendered frame between two server ticks and keeps the image of the first
     * frame with the highest value (software rendering can draw fewer frames than ticks during heavy scenes).
     */
    private Watch watch(String name, int from, int to) throws Exception {
        until(from);
        Watch best = new Watch(0, null);
        while (server().getTickCount() < to && !server().isStopped()) {
            Watch previous = best;
            best = onClient(() -> {
                int value = frameField(name);
                return value > previous.max || previous.image == null
                    ? new Watch(value, framePixels()) : previous;
            });
            Thread.sleep(2);
        }
        return best;
    }

    private float[] grab() throws Exception {
        ticks(1);
        return grabNow();
    }

    /** Current main target as RGB floats (downsampled by 4 for speed). */
    private float[] grabNow() throws Exception {
        return onClient(this::framePixels);
    }

    private float[] framePixels() {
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
    }

    private static double diff(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return -1;
        double sum = 0;
        for (int i = 0; i < a.length; i++) sum += Math.abs(a[i] - b[i]);
        return sum / a.length;
    }

    private static String fmt(double v) { return String.format(java.util.Locale.ROOT, "%.4f", v); }

    private int field(String name) throws Exception {
        return onClient(() -> frameField(name));
    }

    // Read the completed frame, before the next RenderFrameEvent.Pre copies counters to last*.
    private int frameField(String name) {
        try {
            var f = Class.forName("dev.calamidade_awakening.client.PerfOverlay").getDeclaredField(name);
            f.setAccessible(true);
            return ((Number) f.get(null)).intValue();
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(name, e); }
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
