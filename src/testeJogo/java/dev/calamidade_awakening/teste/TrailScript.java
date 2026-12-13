package dev.calamidade_awakening.teste;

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
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * 0.16.0 (Combat VFX phase 1): native trails in game, one client launch (xvfb-run -a ./gradlew testTrailsGame), with
 * the VFX Sample's Trail Laboratory. Idle cost, every demo with a capture, emission and natural decay, cut, natural
 * end, entity removal, resource reload, dimension change, relog, culling of partially visible trails, integration
 * with beams and lights, and the quality profiles (captures and counters). Report in {@code calamidade-trails.txt}:
 * PASS/FAIL lines, INFO counters and MEASURE lines (software rendering: trends, not GPU performance).
 */
final class TrailScript implements Runnable {
    private static final Path REPORT = Path.of("calamidade-trails.txt");
    private static boolean started;
    private final Minecraft mc = Minecraft.getInstance();
    private int passed, failed;

    // Counter indices of ClientHooks.trailCounters().
    static final int RESIDENT = 0, RENDERED = 1, CULLED = 2, SIMPLIFIED = 3, REJECTED = 4, ENDED = 5, ORPHANS = 6,
        SAMPLES = 7, SEGMENTS = 8, VERTICES = 9, DRAWS = 10, TEXTURES = 11, BUFFER = 12, UPLOADS = 13, CLEARED = 14,
        CUT = 15, REJECTED_TOTAL = 16, PREPARE_US = 17,
        // 0.16.1: emissive composition and the shared selective bloom.
        EMISSIVE = 18, BLOOMING = 19, GLOW_DRAWS = 20, COMPOSITES = 21, GLOW_BYTES = 22;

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
            Thread thread = new Thread(new TrailScript(), "Calamidade trail test");
            thread.setDaemon(true);
            thread.start();
        });
    }

    @Override
    public void run() {
        try {
            write("# Calamidade_Awakening 0.16.1: native trails in game, " + java.time.LocalDateTime.now(), false);
            prepare();
            // -Dcalamidade.trails.cases=demos,culling (default: every case).
            String only = System.getProperty("calamidade.trails.cases", "");
            java.util.function.Predicate<String> on = c -> only.isBlank() || Arrays.asList(only.split(",")).contains(c);
            if (on.test("idle")) idle();
            if (on.test("demos")) demos();
            if (on.test("examples")) examples();
            if (on.test("fade")) fade();
            if (on.test("lifecycle")) lifecycle();
            if (on.test("culling")) culling();
            if (on.test("integration")) integration();
            if (on.test("profiles")) profiles();
            if (on.test("reload")) reload();
            if (on.test("dimension")) dimension();
            if (on.test("relog")) relog();
            if (on.test("emission")) emission();
            write("END trails", true);
        } catch (Throwable failure) {
            check("trail script without exception", false, failure.toString());
            failure.printStackTrace();
        } finally {
            System.out.println("[TEST] trails: " + passed + " passed, " + failed + " failed");
            mc.execute(mc::stop);
        }
    }

    private MinecraftServer server() { return mc.getSingleplayerServer(); }
    private ServerLevel overworld() { return server().overworld(); }
    private ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    private static final int X = -18000, Z = 0;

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
        place(0, 1, 0, 0, 5);
        onClient(() -> { mc.options.pauseOnLostFocus = false; mc.options.hideGui = false; return null; });
        profile(QualityMode.HIGH);
        ticks(20);
        boolean ready = await(() -> onClientQuiet(() -> RoteiroBackdrop.horizonReady(mc, X, Z)), 1200);
        check("trail stage terrain ready before the first swing", ready, "x=" + X);
        ticks(20);
    }

    /** Puts the player at (X + dx, y, Z + dz) looking with yaw and pitch (yaw 0 = south, +z). */
    private void place(double dx, double y, double dz, float yaw, float pitch) throws Exception {
        onServer(() -> player().teleportTo(overworld(), X + .5 + dx, y, Z + .5 + dz, yaw, pitch));
        ticks(3);
    }

    // -------------------------------------------------------------------------------------------- cases

    /** Opt-in: no trail, no cost (no resident trail, no upload while idle). */
    private void idle() throws Exception {
        long[] a = counters();
        ticks(40);
        long[] b = counters();
        check("idle: no resident trail and no geometry", b[RESIDENT] == 0 && b[SEGMENTS] == 0 && b[DRAWS] == 0, Arrays.toString(b));
        check("idle: no uploads while no trail exists", a[UPLOADS] == b[UPLOADS], a[UPLOADS] + " -> " + b[UPLOADS]);
    }

    private void demos() throws Exception {
        // Sword: armor stand 6 ahead; capture right after a swing (cycle 40, swing on 0..8).
        place(0, 1, -2, 0, -8);
        int swordStart = onServer(() -> server().getTickCount());
        command("vfxsample trail sword");
        // The arm pose follows the stand's server tickCount: wait on the server clock (under llvmpipe the integrated
        // server can lag the client), then let the client render the swing.
        until(swordStart + 40);
        // Sample the swing over rendered frames. A single counter lookup can miss a whole swing.
        long[] c = counters();
        for (int i = 0; i < 40 && c[SEGMENTS] <= 8; i++) {
            ticks(2);
            c = counters();
        }
        capture("trail_sword");
        check("sword: captured rig sweep drawn", c[RENDERED] >= 1 && c[SEGMENTS] > 8 && c[DRAWS] >= 1, info(c));
        info("sword", c);
        ticks(18);
        long[] rest = counters();
        check("sword: no emission while the arm returns (phase gate) — trail decays", rest[SEGMENTS] < c[SEGMENTS] || rest[RENDERED] == 0, info(rest));
        command("vfxsample trail stop");
        ticks(5);

        // Projectile: fired forward, seen from the side.
        place(0, 1, 0, 0, -6);
        command("vfxsample trail projectile");
        ticks(9);
        place(-16, 1, 14, -90, -4);
        c = observeTrails(14, frame -> frame[RENDERED] >= 2 && frame[TEXTURES] >= 2);
        capture("trail_projectile");
        check("projectile: fire and smoke trails drawn", c[RENDERED] >= 2 && c[TEXTURES] >= 2, info(c));
        info("projectile", c);
        command("vfxsample trail stop");
        command("kill @e[type=minecraft:arrow]");
        ticks(5);

        demo("dash", 22, 0, 1, -4, 0, 4);
        demo("spiral", 32, 0, 1, -4, 0, -14);
        demo("orbit", 40, 0, 1, -4, 0, -2);
        demo("textured", 70, 0, 1, -3, 0, 12);
        demo("discontinuity", 35, 0, 1, -6, 0, 2);
        // Discontinuity: no single segment may join the two halves (7 blocks apart).
        command("vfxsample trail discontinuity");
        ticks(45);
        long[] d = counters();
        check("discontinuity: trail drawn across teleports", d[RENDERED] >= 1 && d[SEGMENTS] > 10, info(d));
        command("vfxsample trail stop");
        ticks(5);
    }

    /**
     * 0.16.1 Emission Laboratory: every comparison demo at night and at day from the same place and look (left column
     * the 0.16.0 path, center the emission, right bloom or a variant), counters of the emissive path and of the shared
     * bloom, LOW simplification, depth occlusion and the idle path. Captures {@code emission_<demo>_<night|day>}.
     */
    private void emission() throws Exception {
        // Clean comparison images: no HUD or chat over the scene.
        onClient(() -> { mc.options.hideGui = true; return null; });
        profile(QualityMode.HIGH);
        command("vfxsample emission stop");
        ticks(10);
        long[] idle = counters();
        check("emission idle: no emissive trail, no glow draw, no composite",
            idle[EMISSIVE] == 0 && idle[GLOW_DRAWS] == 0 && idle[COMPOSITES] == 0, info(idle));
        String[] trailsDemos = {"neon", "plasma", "fire", "dark", "sharp", "gradients", "mask", "sweep", "timeline"};
        String[] blooming = {"neon", "plasma", "fire", "dark", "mask", "sweep"};
        for (String demo : new String[] {"neon", "plasma", "fire", "dark", "sharp", "gradients", "mask", "sweep", "timeline",
                                         "beam", "cookie", "combined"}) {
            boolean far = demo.equals("beam") || demo.equals("cookie") || demo.equals("combined");
            for (boolean night : new boolean[] {true, false}) {
                long time = night ? 18000 : 6000;
                onServer(() -> overworld().setDayTime(time));
                place(0, 1, -4, 0, far ? -14 : -4);
                command("vfxsample emission " + demo);
                ticks(demo.equals("timeline") ? 150 : 50);
                capture("emission_" + demo + "_" + (night ? "night" : "day"));
                if (night) {
                    // The night sky above the scene must stay dark: the bloom composite adds glow, never another texture.
                    double bright = brightSky("emission_" + demo + "_night");
                    check("emission " + demo + ": night sky region stays dark (no foreign texture composited)", bright < .03,
                        String.format(java.util.Locale.ROOT, "%.4f of the top rows brighter than 0.85", bright));
                }
                long[] c = counters();
                info("emission " + demo + (night ? " night" : " day"), c);
                if (night && Arrays.asList(trailsDemos).contains(demo)) {
                    int expected = demo.equals("timeline") ? 1 : 2;
                    check("emission " + demo + ": legacy and emissive trails drawn together",
                        c[RENDERED] >= expected && c[EMISSIVE] >= expected, info(c));
                    if (Arrays.asList(blooming).contains(demo) || demo.equals("timeline"))
                        check("emission " + demo + ": one shared bloom composite for the frame",
                            c[BLOOMING] >= 1 && c[COMPOSITES] == 1 && c[GLOW_DRAWS] >= 1 && c[GLOW_DRAWS] <= c[DRAWS]
                                && c[GLOW_BYTES] > 0, info(c));
                    else check("emission " + demo + ": no bloom asked, no glow pass", c[BLOOMING] == 0 && c[COMPOSITES] == 0, info(c));
                }
                if (night && demo.equals("combined")) {
                    int beams = field("beams"), lights = field("lights");
                    check("emission combined: emissive trail, emissive beam and environmental lights in one frame",
                        c[EMISSIVE] >= 1 && beams >= 1 && lights >= 2, info(c) + " beams " + beams + " lights " + lights);
                }
                if (night && demo.equals("beam")) check("emission beam: three beams drawn", field("beams") >= 3, "beams " + field("beams"));
                if (night && demo.equals("cookie")) check("emission cookie: three projectors drawn", field("lights") >= 3, "lights " + field("lights"));
                command("vfxsample emission stop");
                ticks(5);
            }
        }
        onServer(() -> overworld().setDayTime(18000));
        // Quality: LOW keeps the emissive composition but drops the bloom (no glow pass) and caps the halo spread.
        for (QualityMode m : new QualityMode[] {QualityMode.LOW, QualityMode.BALANCED, QualityMode.ULTRA}) {
            profile(m);
            place(0, 1, -4, 0, -4);
            command("vfxsample emission neon");
            ticks(50);
            capture("emission_neon_" + m.name().toLowerCase());
            long[] c = counters();
            info("emission neon " + m.name(), c);
            if (m == QualityMode.LOW)
                check("emission LOW: emissive composition kept, bloom dropped", c[EMISSIVE] >= 2 && c[BLOOMING] == 0 && c[COMPOSITES] == 0, info(c));
            else check("emission " + m.name() + ": bloom composite", c[COMPOSITES] == 1, info(c));
            command("vfxsample emission stop");
            ticks(5);
        }
        profile(QualityMode.HIGH);
        // Depth occlusion: a stone wall covers the left half of the scene; the trails and their halo stay behind it.
        command("fill " + (X - 1) + " 1 " + (Z + 1) + " " + (X + 6) + " 5 " + (Z + 1) + " minecraft:stone");
        place(0, 1, -4, 0, -4);
        command("vfxsample emission neon");
        ticks(50);
        capture("emission_neon_occluded");
        long[] occ = counters();
        check("emission occlusion: drawn with the wall in front (depth tested, glow shares the depth)", occ[RENDERED] >= 2, info(occ));
        command("vfxsample emission stop");
        command("fill " + (X - 1) + " 1 " + (Z + 1) + " " + (X + 6) + " 5 " + (Z + 1) + " minecraft:air");
        ticks(5);
        // Stress: emissive trails with bloom, frame time trend under llvmpipe (not GPU performance).
        command("fill " + (X - 1) + " 9 " + (Z - 3) + " " + (X + 1) + " 9 " + (Z - 1) + " minecraft:stone");
        place(0, 10, -2, 0, 22);
        command("vfxsample emission stress 64");
        ticks(40);
        double withBloom = frameMs(40);
        long[] st = counters();
        capture("emission_stress_64");
        write(String.format(java.util.Locale.ROOT, "MEASURE emission stress 64 HIGH: rendered %d emissive %d blooming %d draws %d glow draws %d composites %d prepare %.2f ms frame %.2f ms",
            st[RENDERED], st[EMISSIVE], st[BLOOMING], st[DRAWS], st[GLOW_DRAWS], st[COMPOSITES], st[PREPARE_US] / 1000.0, withBloom), true);
        check("emission stress: one composite whatever the number of blooming trails", st[BLOOMING] >= 16 && st[COMPOSITES] == 1, info(st));
        check("emission stress: glow draws bounded by the trail draw calls", st[GLOW_DRAWS] <= st[DRAWS], info(st));
        command("vfxsample emission stop");
        command("vfxsample trail stress 64");
        ticks(40);
        double plain = frameMs(40);
        long[] pl = counters();
        write(String.format(java.util.Locale.ROOT, "MEASURE trail stress 64 HIGH (no emission): rendered %d draws %d prepare %.2f ms frame %.2f ms",
            pl[RENDERED], pl[DRAWS], pl[PREPARE_US] / 1000.0, plain), true);
        check("non-emissive trails stay on the 0.16.0 path (no emissive row, no glow)", pl[EMISSIVE] == 0 && pl[COMPOSITES] == 0, info(pl));
        command("vfxsample trail stop");
        ticks(10);
        long[] after = counters();
        check("emission: nothing emissive and no composite after stop", after[EMISSIVE] == 0 && after[COMPOSITES] == 0, info(after));
        onClient(() -> { mc.options.hideGui = false; return null; });
    }

    /** Fraction of pixels brighter than 0.85 (luma) in the top 12% rows of a capture (the sky above the scene). */
    private double brightSky(String name) throws Exception {
        Path file = mc.gameDirectory.toPath().resolve("screenshots").resolve(name + ".png");
        // Screenshot.grab writes asynchronously. An existing, incomplete file is not a white frame.
        java.awt.image.BufferedImage image = null;
        for (int i = 0; i < 100 && image == null; i++) {
            if (Files.isRegularFile(file)) {
                try {
                    image = javax.imageio.ImageIO.read(file.toFile());
                } catch (java.io.IOException pending) {
                    if (i == 99) throw pending;
                }
            }
            if (image == null) Thread.sleep(50);
        }
        if (image == null) throw new java.io.IOException("Incomplete emission capture " + file);
        int rows = Math.max(1, image.getHeight() * 12 / 100), bright = 0, total = 0;
        for (int y = 0; y < rows; y++) for (int x = 0; x < image.getWidth(); x += 2) {
            int rgb = image.getRGB(x, y);
            double l = (.2126 * ((rgb >> 16) & 255) + .7152 * ((rgb >> 8) & 255) + .0722 * (rgb & 255)) / 255;
            if (l > .85) bright++;
            total++;
        }
        return bright / (double) total;
    }

    private void demo(String name, int wait, double dx, double y, double dz, float yaw, float pitch) throws Exception {
        place(dx, y, dz, yaw, pitch);
        command("vfxsample trail " + name);
        ticks(wait);
        capture("trail_" + name);
        long[] c = counters();
        check(name + ": drawn", c[RENDERED] >= 1 && c[SEGMENTS] > 4 && c[DRAWS] >= 1, info(c));
        info(name, c);
        command("vfxsample trail stop");
        ticks(5);
    }

    /** The compiled usage examples of docs/TRAILS-0.16.md, through the sample's commands. */
    private void examples() throws Exception {
        String[][] cases = {{"projectile", "6"}, {"ribbon", "6"}, {"timeline", "15"}, {"weapon", "40"}};
        for (String[] c : cases) {
            place(0, 1, -2, 0, c[0].equals("projectile") ? -4 : 2);
            if (!await(() -> onClientQuiet(() -> ClientHooks.trailCounters()[RESIDENT] == 0), 200))
                throw new IllegalStateException("previous trail still resident before " + c[0]);
            command("vfxsample trail example " + c[0]);
            long[] k = observeTrails(Integer.parseInt(c[1]) + 12,
                frame -> frame[RENDERED] >= 1 && frame[SEGMENTS] > 0);
            capture("trail_example_" + c[0]);
            check("example " + c[0] + ": registered and drawn", k[RENDERED] >= 1 && k[SEGMENTS] > 0, info(k));
            command("kill @e[type=minecraft:iron_golem]");
            command("kill @e[type=minecraft:snowball]");
            ticks(40);
        }
    }

    /** Emission phases, natural decay and the instant clear at the marker. */
    private void fade() throws Exception {
        onServer(() -> overworld().setDayTime(6000));
        place(0, 1, -3, 0, -6);
        command("vfxsample trail fade");
        int t0 = onServer(() -> server().getTickCount());
        until(t0 + 30);
        capture("trail_fade_emitting");
        long[] a = counters();
        until(t0 + 54); // emission stopped at 40, lifetime 25: about half of the history left
        capture("trail_fade_decaying");
        long[] b = counters();
        until(t0 + 63);
        // Fully decayed at 65 on the instance clock; the client may trail the server by a few ticks. Phase 2 starts at 70.
        boolean decayed = await(() -> onClientQuiet(() -> ClientHooks.trailCounters()[SEGMENTS] == 0), 6);
        long[] gone = counters();
        until(t0 + 100); // second phase cleared at 95, emitting again
        long[] cut = observeTrails(10, frame -> frame[CUT] > a[CUT] && frame[SEGMENTS] > 0);
        check("fade: emitting phase draws", a[SEGMENTS] > 10, info(a));
        check("fade: after emission stops the history decays (fewer segments)", b[SEGMENTS] < a[SEGMENTS], a[SEGMENTS] + " -> " + b[SEGMENTS]);
        check("fade: fully decayed one lifetime after emission stopped", decayed, info(gone));
        check("fade: clearAt marker cleared the history", cut[CUT] > a[CUT], a[CUT] + " -> " + cut[CUT]);
        check("fade: emission resumes after the clear", cut[SEGMENTS] > 0 && cut[SEGMENTS] < a[SEGMENTS] + 200, info(cut));
        capture("trail_fade_after_clear");
        command("vfxsample trail stop");
        onServer(() -> overworld().setDayTime(18000));
        ticks(5);
    }

    private void lifecycle() throws Exception {
        // Cut: /vfxsample trail stop -> Handle.stop -> end_effect: CLEAR trails vanish at once.
        place(0, 1, -4, 0, -2);
        command("vfxsample trail orbit");
        ticks(30);
        long[] before = counters();
        command("vfxsample trail stop");
        ticks(3);
        // The clear counter is updated by packet processing. Geometry counts refer to
        // the most recent render, so inspect the first full frame after that packet.
        await(() -> onClientQuiet(() -> ClientHooks.trailCounters()[CLEARED] > before[CLEARED]), 20);
        ticks(1);
        long[] after = counters();
        check("stop (cut) clears the history at once", before[RESIDENT] >= 1 && after[RESIDENT] == 0 && after[SEGMENTS] == 0,
            info(before) + " / " + info(after));
        check("stop counted as cleared", after[CLEARED] > before[CLEARED], before[CLEARED] + " -> " + after[CLEARED]);

        // Natural end: the projectile effect lasts 100 ticks; its history fades after the end.
        place(0, 1, 0, 0, -6);
        command("vfxsample trail projectile");
        ticks(40);
        command("kill @e[type=minecraft:arrow]");
        ticks(4);
        long[] removed = counters();
        check("entity removal: emission stops, history kept to fade", removed[RESIDENT] >= 1, info(removed));
        boolean decayed = await(() -> onClientQuiet(() -> ClientHooks.trailCounters()[SEGMENTS] == 0), 60);
        check("entity removal: history fades within its lifetime", decayed, info(counters()));
        long ended0 = counters()[ENDED];
        boolean end = await(() -> onClientQuiet(() -> ClientHooks.trailCounters()[RESIDENT] == 0), 120);
        check("natural end: instance ended, trails released", end && counters()[ENDED] >= ended0, info(counters()));
        command("vfxsample trail stop");

        // Owner (boss-like) removal: the sword stand is removed: anchor lost, history fades, no ribbon to anywhere.
        place(0, 1, -2, 0, -8);
        command("vfxsample trail sword");
        ticks(48);
        command("kill @e[type=minecraft:armor_stand]");
        ticks(2);
        long[] owner = counters();
        boolean ownerGone = await(() -> onClientQuiet(() -> ClientHooks.trailCounters()[SEGMENTS] == 0), 40);
        check("owner removal: trail decays, nothing stretched", ownerGone, info(owner) + " / " + info(counters()));
        command("vfxsample trail stop");
        ticks(5);
    }

    /** Culling uses the whole trail: partially visible trails draw; trails behind the camera do not. */
    private void culling() throws Exception {
        place(0, 1, -4, 0, -2);
        command("vfxsample trail orbit");
        ticks(30);
        long[] front = counters();
        // Look so the instance center leaves the screen while part of the orbit stays at the edge.
        place(0, 1, -4, 52, -2);
        ticks(3);
        capture("trail_culling_partial");
        long[] partial = counters();
        place(0, 1, -4, 180, -2);
        ticks(3);
        await(() -> onClientQuiet(() -> Math.abs(mc.player.getYRot()) >= 179), 20);
        ticks(3);
        long[] behind = counters();
        check("culling: in view, nothing culled", front[CULLED] == 0 && front[RENDERED] >= 3, info(front));
        check("culling: partially visible trails still draw", partial[RENDERED] >= 1, info(partial));
        check("culling: trails behind the camera are culled", behind[CULLED] >= 1 && behind[RENDERED] < front[RENDERED], info(behind));
        command("vfxsample trail stop");
        ticks(5);
    }

    /** Trails, beams and light cookies in the same frame. */
    private void integration() throws Exception {
        place(-1, 1, -4, 0, -10);
        command("vfxsample trail integration");
        int t0 = onServer(() -> server().getTickCount());
        until(t0 + 27);
        // Client and server can differ by several ticks. Require all three lanes in ONE rendered frame.
        long[] c;
        do {
            c = onClient(() -> {
                long[] snapshot = ClientHooks.trailCounters();
                long[] result = Arrays.copyOf(snapshot, snapshot.length + 2);
                result[snapshot.length] = frameField("beams");
                result[snapshot.length + 1] = frameField("lights");
                return result;
            });
            if (c[RENDERED] >= 2 && c[c.length - 2] >= 1 && c[c.length - 1] >= 1) break;
            ticks(1);
        } while (server().getTickCount() < t0 + 42);
        int beams = (int) c[c.length - 2], lights = (int) c[c.length - 1];
        capture("trail_integration");
        check("integration: trails with beams and lights in the same frame", c[RENDERED] >= 2 && beams >= 1 && lights >= 1,
            info(c) + " beams " + beams + " lights " + lights);
        command("vfxsample trail stop");
        ticks(5);
    }

    /** Coverage first across profiles: captures and counters of the same scenes. */
    private void profiles() throws Exception {
        QualityMode[] modes = {QualityMode.LOW, QualityMode.BALANCED, QualityMode.HIGH, QualityMode.ULTRA};
        for (String layout : new String[] {"spread", "clustered"}) {
            // A platform 9 blocks up so the stress field is seen from above (the test player does not fly).
            command("fill " + (X - 1) + " 9 " + (Z - 3) + " " + (X + 1) + " 9 " + (Z - 1) + " minecraft:stone");
            place(0, 10, -2, 0, 22);
            command("vfxsample trail stress 192 " + layout);
            ticks(40);
            for (QualityMode m : modes) {
                profile(m);
                ticks(20);
                double ms = frameMs(40);
                long[] c = counters();
                capture("trail_stress_" + layout + "_" + m.name().toLowerCase());
                write(String.format(java.util.Locale.ROOT,
                    "MEASURE trails stress 192 %s %s: rendered %d simplified %d rejected %d segments %d draws %d prepare %.2f ms frame %.2f ms",
                    layout, m.name(), c[RENDERED], c[SIMPLIFIED], c[REJECTED], c[SEGMENTS], c[DRAWS], c[PREPARE_US] / 1000.0, ms), true);
                // Coverage first: every visible trail stays up to the profile's count cap; segments respect the cap.
                long visible = c[RENDERED] + c[REJECTED];
                long cap = m == QualityMode.LOW ? 64 : m == QualityMode.BALANCED ? 128 : m == QualityMode.HIGH ? 192 : 256;
                check("profile " + m + " " + layout + ": visible trails kept up to the count cap (simplified, not removed)",
                    c[RENDERED] >= Math.min(cap, visible) - 2 && (visible > cap || c[REJECTED] == 0), info(c));
                long segCap = m == QualityMode.LOW ? 2500 : m == QualityMode.BALANCED ? 6000 : m == QualityMode.HIGH ? 12000 : 18000;
                check("profile " + m + " " + layout + ": segments within the profile cap", c[SEGMENTS] <= segCap, info(c));
                check("profile " + m + " " + layout + ": within draw-call cap", c[DRAWS] <= 64, info(c));
            }
            command("vfxsample trail stop");
            ticks(5);
        }
        command("fill " + (X - 1) + " 9 " + (Z - 3) + " " + (X + 1) + " 9 " + (Z - 1) + " minecraft:air");
        profile(QualityMode.HIGH);
        // Same scene per profile for the main demos.
        for (QualityMode m : new QualityMode[] {QualityMode.LOW, QualityMode.ULTRA}) {
            profile(m);
            place(-1, 1, -4, 0, -10);
            command("vfxsample trail integration");
            ticks(26);
            capture("trail_integration_" + m.name().toLowerCase());
            command("vfxsample trail stop");
            place(0, 1, -4, 0, -2);
            command("vfxsample trail orbit");
            ticks(40);
            capture("trail_orbit_" + m.name().toLowerCase());
            command("vfxsample trail stop");
            ticks(5);
        }
        profile(QualityMode.HIGH);
        // After a large workload everything is released.
        long[] end = counters();
        boolean clean = await(() -> onClientQuiet(() -> ClientHooks.trailCounters()[RESIDENT] == 0), 60);
        check("cleanup after large workloads", clean, info(end));
        long buffer = counters()[BUFFER];
        check("buffer bounded by the ULTRA segment cap", buffer <= 18_000L * 4 * 28, "buffer " + buffer + " bytes");
        long u0 = counters()[UPLOADS];
        ticks(40);
        check("no uploads after the workload ends", counters()[UPLOADS] == u0, u0 + " -> " + counters()[UPLOADS]);
    }

    /** Resource reload with trails active: buffers and textures rebuilt, trails keep drawing. */
    private void reload() throws Exception {
        place(0, 1, -3, 0, 12);
        command("vfxsample trail textured");
        ticks(20);
        java.util.concurrent.CompletableFuture<Void> done = onClient(() -> mc.reloadResourcePacks());
        done.get(240, TimeUnit.SECONDS);
        ticks(20);
        long[] c = counters();
        check("resource reload: trails draw again with their textures", c[RENDERED] >= 1 && c[TEXTURES] >= 1, info(c));
        command("vfxsample trail stop");
        ticks(5);
    }

    /** Dimension change: every trail of the old level is cleared, no ribbon across dimensions. */
    private void dimension() throws Exception {
        place(0, 1, -4, 0, -2);
        command("vfxsample trail orbit");
        ticks(20);
        command("execute in minecraft:the_nether run tp @s 0 120 0");
        ticks(40);
        long[] c = counters();
        check("dimension change clears the trails", c[RESIDENT] == 0 && c[SEGMENTS] == 0, info(c));
        command("execute in minecraft:overworld run tp @s " + (X + .5) + " 1 " + (Z - 3.5));
        ticks(40);
        command("vfxsample trail stop");
    }

    /** Leaving and reopening the world: nothing survives the logout. */
    private void relog() throws Exception {
        // Finish the post-Nether chunk transition before initiating integrated-server shutdown.
        ticks(100);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 600);
        place(0, 1, -4, 0, -2);
        command("vfxsample trail orbit");
        ticks(20);
        onClient(() -> {
            mc.level.disconnect();
            mc.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(Component.literal("Saving")));
            return null;
        });
        await(() -> onClientQuiet(() -> mc.level == null && mc.getSingleplayerServer() == null), 600);
        long[] out = ClientHooks.trailCounters();
        Thread.sleep(2000);
        onClient(() -> { mc.createWorldOpenFlows().openWorld("teste", () -> {}); return null; });
        long limit = System.currentTimeMillis() + 180_000;
        while (System.currentTimeMillis() < limit && !onClientQuiet(() -> mc.player != null && mc.level != null
            && mc.getSingleplayerServer() != null && mc.getSingleplayerServer().isReady())) Thread.sleep(200);
        ticks(40);
        long[] back = counters();
        check("logout: no trail resident after reopening the world", back[RESIDENT] == 0, info(out) + " / " + info(back));
    }

    // -------------------------------------------------------------------------------------------- support

    /** Watch a bounded interval of the same instance, without combining counters from different frames. */
    private long[] observeTrails(int duration, java.util.function.Predicate<long[]> ready) throws Exception {
        int end = server().getTickCount() + duration;
        long[] frame;
        do {
            frame = counters();
            if (ready.test(frame)) break;
            ticks(1);
        } while (server().getTickCount() < end);
        return frame;
    }

    private long[] counters() throws Exception { return onClient(ClientHooks::trailCounters); }

    private static String info(long[] c) {
        return "resident " + c[RESIDENT] + " rendered " + c[RENDERED] + " culled " + c[CULLED] + " simplified " + c[SIMPLIFIED]
            + " rejected " + c[REJECTED] + " segments " + c[SEGMENTS] + " draws " + c[DRAWS] + " textures " + c[TEXTURES]
            + " samples " + c[SAMPLES] + " orphans " + c[ORPHANS]
            + (c.length > GLOW_BYTES ? " emissive " + c[EMISSIVE] + " blooming " + c[BLOOMING] + " glowDraws " + c[GLOW_DRAWS]
                + " composites " + c[COMPOSITES] + " glowKiB " + (c[GLOW_BYTES] >> 10) : "");
    }

    private void info(String name, long[] c) {
        write("INFO " + name + ": " + info(c) + " prepare " + c[PREPARE_US] + " us buffer " + (c[BUFFER] >> 10) + " KiB", true);
    }

    private int field(String name) throws Exception {
        return onClient(() -> frameField(name));
    }

    // Between renders, last* belongs to the previous F7 snapshot, one frame behind the live trail counters.
    private static int frameField(String name) {
        try {
            var f = Class.forName("dev.calamidade_awakening.client.PerfOverlay").getDeclaredField(name);
            f.setAccessible(true);
            return ((Number) f.get(null)).intValue();
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(name, e); }
    }

    /** Average frame time over {@code ticks} ticks (ms), from the game's FPS counter. */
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

    private void profile(QualityMode mode) throws Exception {
        onClient(() -> { ClientHooks.coordinator().select(mode); return null; });
        ticks(10);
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

    /** Waits until the server tick counter reaches {@code tick}. */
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

    private boolean await(BooleanSupplier condition, int maxTicks) throws Exception {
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
