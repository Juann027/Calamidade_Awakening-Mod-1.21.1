package dev.calamidade_awakening.teste;

import com.mojang.blaze3d.platform.NativeImage;
import dev.calamidade_awakening.api.CinematicMath;
import dev.calamidade_awakening.api.QualityMode;
import dev.calamidade_awakening.client.ClientHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import dev.calamidade_awakening.net.StageNetwork;
import dev.calamidade_awakening.api.VisualKind;
import dev.calamidade_awakening.client.ClientNet;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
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
 * 0.17.1: focused Synthetic Space &amp; Cinematics validation in game, one client launch (xvfb-run -a ./gradlew
 * testSpaceGame), with the VFX Sample's Synthetic Space Laboratory: inactive cost (no scene, no work), every demo (scenes
 * and objects counted per stage, the image changes, a capture, the release removes them), the scene camera (it moves the
 * view, and natural end, stop and a dimension change give the camera back), world points of scene objects, sky
 * continuity, and the four quality profiles under {@code space stress 64 mixed} (scenes and objects within the caps,
 * model caps kept, frame median and p95, render-thread allocation). Report in {@code calamidade-space.txt}. Software
 * rendering (llvmpipe): counters and image differences are checked; times are trends of this machine's CPU rasterizer
 * and say nothing about a GPU.
 */
final class SpaceScript implements Runnable {
    private static final Path REPORT = Path.of("calamidade-space.txt");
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
            Thread thread = new Thread(new SpaceScript(), "Calamidade space test");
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
            write("# Calamidade_Awakening Synthetic Space & Cinematics in game, " + java.time.LocalDateTime.now(), false);
            prepare();
            if (Boolean.getBoolean("calamidade.baconOnly")) {
                throne();
                write("END space", true);
                return;
            }
            Window base = idle("before the lab");
            commands();
            noImplicitMotion();
            // {scenes, objects, sky stage, near-world, window, culled, capped, open windows, fallbacks}
            demo("orbit", 2, 0, false, false, 100);
            continuity();
            demo("station", 2, 0, true, true, 120);
            demo("creature", 1, 0, false, false, 260);
            nearWorld();
            demo("portal", 2, 1, true, false, 120);
            points();
            demo("battle", 3, 0, false, true, 140);
            demo("hero", 2, 0, true, true, 120);
            cameraLab();
            throne();
            freeLook();
            dimension();
            int repeats = Math.clamp(Integer.getInteger("calamidade.spaceReplays", 1), 1, 5);
            for (int run = 1; run <= repeats; run++) {
                write("STRESS round " + run + "/" + repeats, true);
                stress(base);
                if (run < repeats) {
                    ticks(100);
                    idle("between rounds " + run);
                }
            }
            idle("after the lab");
            upstream();
            write("END space", true);
        } catch (Throwable failure) {
            check("space script without exception", false, failure.toString());
            failure.printStackTrace();
        } finally {
            System.out.println("[TEST] space: " + passed + " passed, " + failed + " failed");
            mc.execute(mc::stop);
        }
    }

    private MinecraftServer server() { return mc.getSingleplayerServer(); }
    private ServerLevel overworld() { return server().overworld(); }
    private ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    private static final int X = -26000, Z = 0;
    private void throne() throws Exception {
        onClient(() -> { mc.options.hideGui = false; return null; });
        System.out.println("[TEST] preparing throne");
        ticks(50);
        command("vfxsample camera bacon");
        int start = server().getTickCount();
        check("throne starts", await(() -> onClientQuiet(ClientHooks::cinematicCamera), 100), "");
        for (int time : new int[]{35, 49, 72, 90, 97, 114, 149, 155, 174, 206, 225, 256, 285}) {
            ticks(Math.max(0, start + time - server().getTickCount()));
            capture("throne-" + time);
            if (time == 256) {
                int[] c = onClient(ClientHooks::cinematicCounters);
                check("throne has crown, king and eclipse", c[4] >= 3 && c[7] == 1, counters(c));
                check("throne models loaded", onClient(ClientHooks::skyModels)[0] >= 1, "");
            }
        }
        check("throne restores camera and window", await(() -> onClientQuiet(() ->
            !ClientHooks.cinematicCamera() && ClientHooks.cinematicCounters()[0] == 0), 240), "");
        onClient(() -> { mc.options.hideGui = true; return null; });
    }


    private void prepare() throws Exception {
        ticks(40);
        onServer(() -> {
            server().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server());
            server().getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server());
            server().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server());
            overworld().setDayTime(13500);
            overworld().setWeatherParameters(6000, 0, false, false);
            server().getPlayerList().op(player().getGameProfile());
            player().setGameMode(GameType.CREATIVE);
        });
        look(180, -20);
        onClient(() -> { mc.options.pauseOnLostFocus = false; mc.options.hideGui = true; return null; });
        profile(QualityMode.HIGH);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 1200);
        ticks(200);
    }

    private void profile(QualityMode mode) throws Exception {
        onClient(() -> { ClientHooks.coordinator().select(mode); return null; });
        ticks(10);
    }

    /** Stands on the ground at (X, Z) facing {@code yaw} (180 north), pitch negative = up. */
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
        check("inactive " + label + ": no scene, no cinematic object", c[0] + c[1] + c[2] + c[3] + c[4] == 0, counters(c));
        check("inactive " + label + ": no scene camera", !onClient(ClientHooks::cinematicCamera), "");
        Window w = window(60);
        write("MEASURE inactive " + label + ": frame median " + fmt(w.median) + " ms p95 " + fmt(w.p95) + " ms p99 " + fmt(w.p99) + " ms, alloc/frame "
            + w.allocPerFrame + " B, frames " + w.frames, true);
        return w;
    }

    /**
     * One demo: starts it, waits {@code settle} ticks, checks the scenes, the objects drawn (all stages, at least
     * {@code drawn}; at least {@code near} in the near-world stage), the window, the camera and the image change,
     * captures, measures, stops; the scene and its camera are gone after the exit.
     */
    private void demo(String demo, int drawn, int near, boolean window, boolean camera, int settle) throws Exception {
        look(180, -20);
        ticks(10);
        if (camera) await(() -> onClientQuiet(() -> !cyou.rimuru.rimulib.mc1211.client.api.FilmApi.active()), 200);
        float[] before = grab();
        long nativeBefore = onClient(ClientHooks::nativeCameraFrames);
        Vec3 eye = onClient(() -> mc.gameRenderer.getMainCamera().getPosition());
        command("vfxsample space " + demo);
        await(() -> onClientQuiet(() -> ClientHooks.cinematicCounters()[0] >= 1 && ClientHooks.skyModels()[5] == 0), 300);
        ticks(settle);
        int[] c = maxCounters(6);
        float[] after = grabNow();
        capture("space-" + demo);
        Vec3 moved = onClient(() -> mc.gameRenderer.getMainCamera().getPosition());
        boolean film = onClient(ClientHooks::cinematicCamera);
        check(demo + ": a scene is active", c[0] >= 1, counters(c));
        check(demo + ": objects drawn (" + drawn + "+, near-world " + near + "+, window " + (window ? "open" : "none") + ")",
            c[2] + c[3] + c[4] >= drawn && c[3] >= near && (window ? c[7] >= 1 : c[7] == 0), counters(c));
        check(demo + ": no hierarchy fallback", c[8] == 0, counters(c));
        if (camera) {
            if (Boolean.getBoolean("calamidade.nativeCamera")) {
                check(demo + ": native scene camera owns the view", film && onClient(() ->
                    ClientHooks.nativeCameraFrames() > nativeBefore && mc.gameRenderer.getMainCamera().isDetached()
                    && !cyou.rimuru.rimulib.mc1211.client.api.FilmApi.active()), "");
            } else check(demo + ": the scene camera plays through RimuLib", film, "");
        } else check(demo + ": no scene camera", !film, "");
        double d = diff(before, after);
        check(demo + ": the scene changes the image", d > .0005, "mean diff " + String.format(Locale.ROOT, "%.5f", d));
        int[] m = onClient(ClientHooks::skyModels);
        Window w = window(40);
        write("MEASURE " + demo + ": " + counters(c) + ", models full " + m[0] + " reduced " + m[1] + " fallback " + m[2] + " quads " + m[7]
            + " draws " + m[9] + ", camera moved " + fmt(eye.distanceTo(moved)) + " blocks, frame median " + fmt(w.median) + " ms p95 "
            + fmt(w.p95) + " ms p99 " + fmt(w.p99) + " ms, alloc/frame " + w.allocPerFrame + " B, frames " + w.frames, true);
        command("vfxsample space stop");
        boolean gone = await(() -> onClientQuiet(() -> ClientHooks.cinematicCounters()[0] == 0), 300);
        check(demo + ": the released scene is gone after its exit", gone, counters(onClient(ClientHooks::cinematicCounters)));
        if (camera) {
            boolean back = await(() -> onClientQuiet(() -> !ClientHooks.cinematicCamera()
                && mc.gameRenderer.getMainCamera().getPosition().distanceTo(mc.player.getEyePosition()) < .6), 200);
            check(demo + ": stop gives the camera back to the player", back,
                "camera " + onClient(() -> mc.gameRenderer.getMainCamera().getPosition()) + " eye " + onClient(() -> mc.player.getEyePosition()));
        }
    }

    /**
     * approach: the scene's planet takes over the sky's planet (same id): the sky image is not drawn while the scene
     * shows it; the camera flies and, at the natural end, gives the view back.
     */
    private void continuity() throws Exception {
        look(180, -20);
        await(() -> onClientQuiet(() -> !cyou.rimuru.rimulib.mc1211.client.api.FilmApi.active()), 200);
        command("vfxsample space approach");
        await(() -> onClientQuiet(() -> ClientHooks.cinematicCounters()[2] >= 1), 300);
        ticks(30);
        float[] early = grabNow();
        int[] c = maxCounters(3);
        boolean film = onClient(ClientHooks::cinematicCamera);
        check("approach: the planet is drawn by the scene (the sky's copy is replaced)", c[2] >= 1, counters(c));
        check("approach: the camera flies", film, "");
        capture("space-approach-start");
        ticks(200);
        float[] late = grabNow();
        capture("space-approach-close");
        double grew = diff(early, late);
        check("approach: the planet grows as the camera approaches (the image changes)", grew > .002, "mean diff " + fmt(grew));
        boolean ended = await(() -> onClientQuiet(() -> !ClientHooks.cinematicCamera() && ClientHooks.cinematicCounters()[0] == 0), 400);
        check("approach: natural end gives the camera back and ends the scene", ended
            && onClient(() -> mc.gameRenderer.getMainCamera().getPosition().distanceTo(mc.player.getEyePosition())) < .6, "");
        command("vfxsample space stop");
        ticks(10);
    }

    /** creature: late in its path the leviathan is near and drawn with the world's depth. */
    private void nearWorld() throws Exception {
        look(180, -10);
        command("vfxsample space creature");
        await(() -> onClientQuiet(() -> ClientHooks.cinematicCounters()[0] >= 1), 300);
        int max = 0;
        for (int i = 0; i < 46 && max == 0; i++) {
            ticks(10);
            max = Math.max(max, onClient(ClientHooks::cinematicCounters)[3]);
        }
        capture("space-creature-near");
        check("creature: once close it switches to the near-world stage", max >= 1, "near-world objects " + max);
        command("vfxsample space stop");
        await(() -> onClientQuiet(() -> ClientHooks.cinematicCounters()[0] == 0), 300);
    }

    /** portal: the gate's world point (Point.cinematic) is in front of the player at the scene's offset. */
    private void points() throws Exception {
        look(180, -10);
        command("vfxsample space portal");
        await(() -> onClientQuiet(() -> ClientHooks.cinematicCounters()[0] >= 2), 300);
        ticks(40);
        long[] order = {Long.MIN_VALUE};
        Vec3 gate = onClient(() -> ClientHooks.cinematicPoint(Long.MIN_VALUE, "gate", null));
        Vec3 feet = onClient(() -> mc.player.position());
        boolean ok = gate != null && Math.abs(gate.x - feet.x) < 1.5 && Math.abs(gate.z - (feet.z - 14)) < 1.5
            && gate.y > feet.y + 3 && gate.y < feet.y + 6.5;
        check("Point.cinematic: the gate is 14 blocks north and 4 up of where the portal was opened", ok, "gate " + gate + " feet " + feet);
        check("Point.cinematic: an unknown object is null", onClient(() -> ClientHooks.cinematicPoint(order[0], "nothing", null)) == null, "");
        command("vfxsample space stop");
        await(() -> onClientQuiet(() -> ClientHooks.cinematicCounters()[0] == 0), 300);
    }

    private void cameraLab() throws Exception {
        for (String name : List.of("dolly", "orbit", "handheld", "spring", "dollyzoom", "impact",
                "keyframes", "bossintro", "ultimate", "tracking", "whip")) {
            await(() -> onClientQuiet(() -> !cyou.rimuru.rimulib.mc1211.client.api.FilmApi.active()), 200);
            command("vfxsample camera " + name);
            boolean active = await(() -> onClientQuiet(ClientHooks::cinematicCamera), 160);
            ticks(switch (name) {
                case "impact", "ultimate" -> 124;
                case "whip", "bossintro", "keyframes" -> 99;
                default -> 48;
            });
            Vec3 at = onClient(() -> mc.gameRenderer.getMainCamera().getPosition());
            Vec3 eye = onClient(() -> mc.player.getEyePosition());
            check("camera " + name + " moves the view", active && at.distanceTo(eye) > .2, at.toString());
            capture("camera-" + name);
            command("vfxsample camera stop");
            check("camera " + name + " releases playback", await(() -> onClientQuiet(() ->
                !ClientHooks.cinematicCamera() && ClientHooks.cinematicCounters()[0] == 0), 240), "");
        }
    }

    /** An empty view must retain the immersive background. */
    private void freeLook() throws Exception {
        look(180, -10);
        command("vfxsample space domain");
        ticks(70);
        capture("domain-front");
        look(0, -10);
        ticks(20);
        capture("domain-back");
        int[] c = onClient(ClientHooks::cinematicCounters);
        check("domain: empty view retains the window", c[4] == 0 && c[7] == 1
            && onClient(ClientHooks::cinematicCloudsHidden), counters(c));
        float[] back = grabNow();
        command("vfxsample space stop");
        await(() -> onClientQuiet(() -> ClientHooks.cinematicCounters()[0] == 0), 200);
        check("domain: background differs from restored world", diff(back, grabNow()) > .01
            && !onClient(ClientHooks::cinematicCloudsHidden), "");
    }

    /** A dimension change ends the scene and its camera. */
    private void dimension() throws Exception {
        look(180, -20);
        // A film cannot start while the previous one still blends out (RimuLib rule for every engine film).
        await(() -> onClientQuiet(() -> !cyou.rimuru.rimulib.mc1211.client.api.FilmApi.active()), 200);
        command("vfxsample space hero");
        boolean playing = await(() -> onClientQuiet(ClientHooks::cinematicCamera), 300);
        ticks(40);
        onServer(() -> {
            ServerLevel nether = server().getLevel(net.minecraft.world.level.Level.NETHER);
            if (nether != null) player().teleportTo(nether, 0.5, 100, 0.5, 0, 0);
        });
        boolean back = await(() -> onClientQuiet(() -> !ClientHooks.cinematicCamera() && ClientHooks.cinematicCounters()[0] == 0), 400);
        check("dimension change: the scene camera and the scene end", playing && back, "playing " + playing);
        command("vfxsample space stop");
        ticks(20);
        look(180, -20);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 600);
        ticks(40);
    }

    /** stress 64 mixed under each profile: scenes and objects within the caps, models within theirs. */
    private void stress(Window base) throws Exception {
        look(180, -25);
        command("vfxsample space stress 64 mixed");
        await(() -> onClientQuiet(() -> ClientHooks.cinematicCounters()[0] >= 1 && ClientHooks.skyModels()[5] == 0), 400);
        ticks(40);
        for (QualityMode mode : new QualityMode[] {QualityMode.ULTRA, QualityMode.HIGH, QualityMode.BALANCED, QualityMode.LOW}) {
            profile(mode);
            ticks(30);
            var caps = CinematicMath.caps(mode.name());
            var modelCaps = dev.calamidade_awakening.api.ModelMath.caps(mode.name());
            int[] c = maxCounters(5);
            int[] m = onClient(ClientHooks::skyModels);
            check("stress 64 at " + mode + ": scenes within the cap (" + caps.scenes() + ")", c[0] >= 1 && c[0] <= caps.scenes(), counters(c));
            check("stress 64 at " + mode + ": drawn objects within scenes x objects cap", c[2] + c[3] + c[4] <= caps.scenes() * caps.objects(),
                counters(c));
            check("stress 64 at " + mode + ": model geometry within the model cap (" + modelCaps.instances() + ")",
                m[0] + m[1] <= modelCaps.instances(), "full " + m[0] + " reduced " + m[1]);
            Window w = window(60);
            write("MEASURE stress 64 mixed at " + mode + ": " + counters(c) + ", models full " + m[0] + " reduced " + m[1] + " fallback " + m[2]
                + " quads " + m[7] + " draws " + m[9] + ", frame median " + fmt(w.median) + " ms p95 " + fmt(w.p95) + " ms p99 " + fmt(w.p99) + " ms (idle "
                + fmt(base.median) + "), alloc/frame " + w.allocPerFrame + " B, frames " + w.frames, true);
            capture("space-stress-" + mode.name().toLowerCase(Locale.ROOT));
        }
        command("vfxsample space stop");
        profile(QualityMode.HIGH);
        await(() -> onClientQuiet(() -> ClientHooks.cinematicCounters()[0] == 0), 300);
    }

    /** Exercise the real request and return channels after the visual measurements, with no visual lab running. */
    private void upstream() throws Exception {
        check("network starts idle", onServer(StageNetwork::liveCount) == 0, "");
        onServer(() -> { player().setGameMode(GameType.SPECTATOR); });
        try {
            onClient(() -> { ClientNet.send(ClientHooks.castRequest(VisualKind.LATTICE)); return null; });
            ticks(10);
            check("spectator request rejected", onServer(StageNetwork::liveCount) == 0, "");
        } finally {
            onServer(() -> { player().setGameMode(GameType.CREATIVE); });
        }
        onClient(() -> {
            var request = ClientHooks.castRequest(VisualKind.LATTICE);
            ClientNet.send(request);
            ClientNet.send(request);
            return null;
        });
        boolean visible = await(() -> onClientQuiet(() -> ClientHooks.activeInstances() == 1), 60);
        ticks(5);
        var live = onServer(StageNetwork::describe);
        check("two casts during one cooldown yield one server instance and one client instance",
            visible && live.size() == 1 && live.getFirst().effect().equals(VisualKind.LATTICE.networkKey())
                && onClient(ClientHooks::activeInstances) == 1, live.toString());
        if (live.size() == 1) {
            long id = live.getFirst().order();
            check("stop consumes the order once", onServer(() -> StageNetwork.act(id, true)
                && !StageNetwork.act(id, true)), "");
        }
        check("client receives authoritative stop", await(() -> onClientQuiet(
            () -> ClientHooks.activeInstances() == 0), 40), "");
    }

    private void noImplicitMotion() throws Exception {
        command("vfxsample recipe cube");
        check("cube is resident", await(() -> onClientQuiet(() -> ClientHooks.activeInstances() > 0), 60), "");
        // Sample across the old automatic release window (ticks 116..150).
        ticks(105);
        float peak = 0;
        int samples = 0;
        for (int n = 0; n < 24; n++) {
            if (onClient(ClientHooks::activeInstances) > 0) samples++;
            peak = Math.max(peak, onClient(ClientHooks::shake));
            ticks(1);
        }
        check("cube has no implicit motion", samples > 0 && peak == 0 && !onClient(ClientHooks::cinematicCamera),
            "samples " + samples + " peak " + peak);
        command("vfxsample recipe stop");
        check("cube stopped", await(() -> onClientQuiet(() -> ClientHooks.activeInstances() == 0), 120), "");
    }

    private void commands() throws Exception {
        String[] paths = {"space orbit", "space approach", "space station", "space creature", "space portal", "space battle", "space hero",
            "space domain", "space stress 16", "space stress 64 models", "space stress 32 bodies", "space stress 48 mixed", "space list", "space stop",
            "space reset", "celestial space", "celestial space orbit", "celestial space hero", "celestial list space"};
        List<String> bad = new java.util.ArrayList<>();
        onServer(() -> {
            var dispatcher = server().getCommands().getDispatcher();
            var src = player().createCommandSourceStack().withPermission(4);
            for (String p : paths) {
                var parse = dispatcher.parse("vfxsample " + p, src);
                if (!parse.getExceptions().isEmpty() || parse.getReader().canRead() || parse.getContext().getCommand() == null) bad.add(p);
            }
        });
        check("space laboratory: " + paths.length + " paths parse", bad.isEmpty(), "unparsed " + bad);
    }

    private static String counters(int[] c) {
        return String.format(Locale.ROOT, "scenes %d, objects %d, sky %d, near %d, window %d, culled %d, capped %d, open %d, fallbacks %d",
            c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], c[8]);
    }

    private int[] maxCounters(int samples) throws Exception {
        int[] c = new int[9];
        for (int i = 0; i < samples; i++) {
            ticks(2);
            int[] b = onClient(ClientHooks::cinematicCounters);
            for (int k = 0; k < c.length; k++) c[k] = Math.max(c[k], b[k]);
        }
        return c;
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

    private static String fmt(double v) { return String.format(Locale.ROOT, "%.4f", v); }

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
