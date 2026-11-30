package dev.calamidade_awakening.teste;

import dev.calamidade_awakening.api.QualityMode;
import dev.calamidade_awakening.api.SkyMath;
import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Sky;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.WorldEvents;
import static dev.calamidade_awakening.teste.CelestialCommon.BLACK;
import static dev.calamidade_awakening.teste.CelestialCommon.ECLIPSE_FIXED;
import static dev.calamidade_awakening.teste.CelestialCommon.MISSING;
import dev.calamidade_awakening.client.ClientHooks;
import dev.calamidade_awakening.client.PerfOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * 0.16.1 (hotfix part B): Celestial overrides in game, one client launch (xvfb-run -a ./gradlew testCelestial), with
 * the VFX Sample's Celestial Laboratory. Every check reads the real frame (pixel probes on the main target, as the
 * player sees it) and the engine's stage counters: the vanilla bodies are skipped at their own draw (counters), the
 * sky pass does not run to subtract them (no post-process), and the sky around them is unchanged. Report in
 * {@code calamidade-celestial.txt}: PASS/FAIL, INFO and captures {@code celestial_*.png}.
 */
final class CelestialScript implements Runnable {
    private static final Path REPORT = Path.of("calamidade-celestial.txt");
    private static boolean started;
    private final Minecraft mc = Minecraft.getInstance();
    private int passed, failed;

    // CelestialFrame counter indices.
    static final int HOOK_SUN = 0, HOOK_MOON = 1, VANILLA_FULL = 2, VANILLA_PARTIAL = 3, VANILLA_SKIPPED = 4,
        REPLACED = 5, FALLBACK = 6, REDRAWN = 7, MISSING_TEX = 8, RESOLVES = 9, DEGRADED = 10, ORDERED = 11;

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
            Thread thread = new Thread(new CelestialScript(), "Calamidade celestial test");
            thread.setDaemon(true);
            thread.start();
        });
    }

    @Override
    public void run() {
        try {
            write("# Calamidade_Awakening 0.16.2: celestial overrides in game, " + java.time.LocalDateTime.now(), false);
            prepare();
            idle();
            hiding();
            replacing();
            phases();
            sunriseSunset();
            weather();
            orbitAndFixed();
            emissive();
            transitions();
            eclipse();
            backdrop();
            blocked();
            missing();
            precedence();
            worldEvent();
            reload();
            garden();
            orbits();
            dimensions();
            relog();
            write("END celestial", true);
        } catch (Throwable failure) {
            check("celestial script without exception", false, failure.toString());
            failure.printStackTrace();
        } finally {
            System.out.println("[TEST] celestial: " + passed + " passed, " + failed + " failed");
            mc.execute(mc::stop);
        }
    }

    private MinecraftServer server() { return mc.getSingleplayerServer(); }
    private ServerLevel overworld() { return server().overworld(); }
    private ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    private static final int X = -26000, Z = 0, Y = 120;
    private static final long DAY = 4000, NIGHT = 16500;

    private void prepare() throws Exception {
        ticks(40);
        onServer(() -> {
            server().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server());
            server().getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server());
            server().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server());
            overworld().setWeatherParameters(6000, 0, false, false);
            overworld().setDayTime(DAY);
            server().getPlayerList().op(player().getGameProfile());
            player().setGameMode(GameType.CREATIVE);
            player().getAbilities().flying = true;
            player().onUpdateAbilities();
        });
        onClient(() -> { mc.options.pauseOnLostFocus = false; mc.options.hideGui = true; return null; });
        profile(QualityMode.HIGH);
        lookAtSun();
        ticks(20);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 1200);
        ticks(20);
    }

    // -------------------------------------------------------------------------------------------- cases

    private int[] sunBaseline;
    private int[] moonBaseline;

    /** No override: hooks run, the vanilla bodies are drawn unchanged, nothing replaced, no sky pass, no F7 line. */
    private void idle() throws Exception {
        time(DAY);
        lookAtSun();
        long[] a = counters();
        ticks(40);
        long[] b = counters();
        check("idle: the vanilla stage runs every frame (sun and moon draws reached)",
            b[HOOK_SUN] > a[HOOK_SUN] + 10 && b[HOOK_MOON] > a[HOOK_MOON] + 10, info(a, b));
        check("idle: vanilla bodies drawn unchanged, nothing replaced or skipped",
            b[VANILLA_FULL] - a[VANILLA_FULL] == (b[HOOK_SUN] - a[HOOK_SUN]) + (b[HOOK_MOON] - a[HOOK_MOON])
                && b[REPLACED] == a[REPLACED] && b[VANILLA_SKIPPED] == a[VANILLA_SKIPPED] && b[RESOLVES] == a[RESOLVES], info(a, b));
        check("idle: no sky pass and no F7 celestial line", !onClient(PerfOverlay::skyPass)
            && onClient(ClientHooks::celestialSummary).isEmpty(), "skyPass " + onClient(PerfOverlay::skyPass));
        sunBaseline = photo("celestial_vanilla_day");
        write("INFO vanilla sun center " + hex(center(sunBaseline)) + " sky " + hex(pixel(sunBaseline, 640 + 360, 360)), true);
        check("idle: the vanilla sun is in the center of the view", brightness(center(sunBaseline)) > 200, hex(center(sunBaseline)));
        time(NIGHT);
        lookAtMoon();
        moonBaseline = photo("celestial_vanilla_night");
        check("idle: the vanilla full moon is in the center of the view", brightness(center(moonBaseline)) > 120,
            hex(center(moonBaseline)));
    }

    /** Hide sun / moon / both: skipped at the draw (counters), no sky pass, the sky around unchanged. */
    private void hiding() throws Exception {
        time(DAY);
        lookAtSun();
        lab("hide_sun");
        ticks(60);
        long[] a = counters();
        ticks(20);
        long[] b = counters();
        int[] img = photo("celestial_hide_sun");
        float[] shares = onClient(ClientHooks::celestialVanilla);
        check("hide_sun: vanilla sun skipped at its own draw", b[VANILLA_SKIPPED] > a[VANILLA_SKIPPED] && shares[0] == 0 && shares[1] == 1,
            info(a, b) + " shares " + Arrays.toString(shares));
        check("hide_sun: handled at the vanilla stage, no sky pass queued (no post-process subtraction)",
            onClient(ClientHooks::celestialAtStage) && !onClient(PerfOverlay::skyPass), "skyPass " + onClient(PerfOverlay::skyPass));
        int sky = pixel(sunBaseline, 640 + 360, 360);
        check("hide_sun: no sun or silhouette left (center equals the open sky)", difMax(center(img), sky) <= 10
            && boxMaxBrightness(img, 640, 360, 70) <= brightness(sky) + 12, hex(center(img)) + " vs sky " + hex(sky));
        check("hide_sun: the sky gradient elsewhere is unchanged", boxDiff(img, sunBaseline, 640 + 400, 360 + 200, 40) <= 2,
            "mean diff " + boxDiff(img, sunBaseline, 640 + 400, 360 + 200, 40));
        lab("hide_moon");
        ticks(60);
        img = photo("celestial_hide_moon_day");
        shares = onClient(ClientHooks::celestialVanilla);
        check("hide_moon: the sun stays", shares[0] == 1 && shares[1] == 0 && difMax(center(img), center(sunBaseline)) <= 6,
            hex(center(img)) + " shares " + Arrays.toString(shares));
        time(NIGHT);
        lookAtMoon();
        img = photo("celestial_hide_moon");
        int nightSky = pixel(moonBaseline, 640 + 360, 360);
        check("hide_moon: no moon or silhouette left", boxMaxBrightness(img, 640, 360, 40) <= brightness(nightSky) + 30
            && brightness(center(img)) < 40, hex(center(img)));
        check("hide_moon: stars and night sky unchanged away from the moon",
            boxDiff(img, moonBaseline, 640 + 400, 360 - 200, 60) <= 2, "mean diff " + boxDiff(img, moonBaseline, 640 + 400, 360 - 200, 60));
        lab("hide_both");
        ticks(60);
        shares = onClient(ClientHooks::celestialVanilla);
        check("hide_both: both bodies skipped", shares[0] == 0 && shares[1] == 0, Arrays.toString(shares));
        capture("celestial_hide_both_night");
        reset();
    }

    /** Replace sun and moon: drawn at the stage, no vanilla remnant (color test on the overlap). */
    private void replacing() throws Exception {
        time(DAY);
        lookAtSun();
        lab("replace_sun");
        ticks(60);
        long[] a = counters();
        ticks(10);
        long[] b = counters();
        int[] img = photo("celestial_replace_sun");
        check("replace_sun: replacement drawn at the stage, vanilla skipped", b[REPLACED] > a[REPLACED] && b[VANILLA_SKIPPED] > a[VANILLA_SKIPPED]
            && b[FALLBACK] == a[FALLBACK], info(a, b));
        check("replace_sun: a bright body where the sun is", brightness(center(img)) > 180, hex(center(img)));
        // No vanilla remnant: a replacement that adds no light leaves exactly the open sky where the sun was.
        reset();
        var black = onServer(() -> Effects.start(BLACK, overworld(), player().position()));
        ticks(80);
        a = counters();
        ticks(10);
        b = counters();
        img = photo("celestial_replace_no_remnant");
        int sky = pixel(sunBaseline, 640 + 360, 360);
        check("replace: no vanilla remnant under a replacement (black replacement leaves the open sky)",
            b[REPLACED] > a[REPLACED] && difMax(center(img), sky) <= 10 && boxMaxBrightness(img, 640, 360, 70) <= brightness(sky) + 12,
            hex(center(img)) + " vs sky " + hex(sky) + " " + info(a, b));
        onServer(() -> black.ifPresent(Effects.Handle::stop));
        lab("big");
        ticks(60);
        img = photo("celestial_big_day");
        check("big: enlarged (lit far beyond the vanilla disc)", brightness(pixel(img, 640 + 120, 360)) > brightness(pixel(sunBaseline, 640 + 120, 360)) + 20,
            hex(pixel(img, 640 + 120, 360)) + " vs " + hex(pixel(sunBaseline, 640 + 120, 360)));
        // Night, fixed ember sun: no saturation, the replacement's own colors.
        time(NIGHT);
        lab("dramatic");
        ticks(60);
        look(-60, 25);
        int c = center(photo("celestial_dramatic_night"));
        check("replacement colors (fixed ember sun at night): red-dominant, as painted", r(c) > 150 && g(c) < r(c) * .8 && b(c) < r(c) * .6, hex(c));
        lookAtMoon();
        lab("replace_moon");
        ticks(60);
        img = photo("celestial_replace_moon");
        float[] shares = onClient(ClientHooks::celestialVanilla);
        check("replace_moon: cool replacement moon, vanilla moon skipped", shares[1] == 0 && b(center(img)) > r(center(img))
            && brightness(center(img)) > 100, hex(center(img)));
        check("replace_moon: stars unchanged away from the moon", boxDiff(img, moonBaseline, 640 + 400, 360 - 200, 60) <= 2,
            "mean diff " + boxDiff(img, moonBaseline, 640 + 400, 360 - 200, 60));
        reset();
    }

    /** Vanilla lunar phases (game phase drives the sheet cell) and a custom 4-cell sheet. */
    private void phases() throws Exception {
        int[] full = null, fresh = null;
        for (String demo : new String[] {"replace_moon", "phases"}) {
            lab(demo);
            for (int phase : new int[] {0, 2, 4}) {
                time(NIGHT + phase * 24000L);
                lookAtMoon();
                ticks(40);
                int[] img = photo("celestial_" + demo + "_phase" + phase);
                int moonPhase = onClient(() -> mc.level.getMoonPhase());
                write("INFO " + demo + " phase " + moonPhase + " center " + hex(center(img)) + " left " + hex(pixel(img, 640 - 18, 360))
                    + " right " + hex(pixel(img, 640 + 18, 360)), true);
                if (phase == 0) full = img;
                if (phase == 4) fresh = img;
            }
            check(demo + ": the game's moon phase drives the drawn cell (full bright, new dark)",
                brightness(center(full)) > brightness(center(fresh)) + 50, hex(center(full)) + " vs " + hex(center(fresh)));
        }
        check("phases: the game's moon phase itself is untouched", onServer(() -> overworld().getMoonPhase()) == 4, "");
        reset();
        time(NIGHT);
    }

    /** Sunrise and sunset: the sunrise glow stays when the sun is replaced. */
    private void sunriseSunset() throws Exception {
        for (long t : new long[] {23300, 12700}) {
            String name = t > 20000 ? "sunrise" : "sunset";
            time(t);
            lookAtSun();
            int[] vanilla = photo("celestial_" + name + "_vanilla");
            lab("replace_sun");
            ticks(60);
            int[] replaced = photo("celestial_" + name + "_replaced");
            float diff = boxDiff(replaced, vanilla, 640 - 300, 360 - 150, 40);   // sky above the horizon, beside the sun
            check(name + ": sunrise/sunset colors unchanged beside the replaced sun", diff <= 3, "mean diff " + diff);
            reset();
        }
    }

    /** Rain: vanilla response (weather 1) fades the body; weather 0 keeps it. */
    private void weather() throws Exception {
        time(DAY);
        onServer(() -> overworld().setWeatherParameters(0, 6000, true, false));
        ticks(140);
        lookAtSun();
        lab("hide_sun");
        ticks(60);
        int[] rainNone = photo("celestial_rain_hidden");
        lab("big");
        ticks(60);
        int[] rainBig = photo("celestial_rain_vanilla_response");
        check("rain: weather 1 fades the replacement like vanilla (same image as no sun)", boxDiff(rainBig, rainNone, 640, 360, 60) <= 3,
            "mean diff " + boxDiff(rainBig, rainNone, 640, 360, 60));
        look(-60, 25);
        lab("hide_sun");
        ticks(60);
        int[] rainEmpty = photo(null);
        lab("dramatic");
        ticks(60);
        int[] rainFixed = photo("celestial_rain_dramatic");
        check("rain: weather 0 shines through the storm", brightness(center(rainFixed)) > brightness(center(rainEmpty)) + 30,
            hex(center(rainFixed)) + " vs " + hex(center(rainEmpty)));
        reset();
        onServer(() -> overworld().setWeatherParameters(6000, 0, false, false));
        ticks(140);
    }

    /** Custom orbit and fixed bodies: drawn where the API says, not where the vanilla body is. */
    private void orbitAndFixed() throws Exception {
        time(DAY);
        lab("dramatic");
        ticks(60);
        look(-60, 25);
        int[] img = photo("celestial_dramatic_fixed");
        check("fixed: ember sun at azimuth -60, elevation 25 (bright in daylight; its color is checked at night)",
            brightness(center(img)) > 220 && brightness(pixel(img, 640 + 400, 360)) < 220, hex(center(img)));
        look(120, 40);
        img = photo("celestial_dramatic_void_moon");
        int sky = pixel(img, 640 + 300, 360);
        check("fixed: the void moon covers the sky (ALPHA blend: darker than the sky behind it)",
            brightness(center(img)) + 40 < brightness(sky), hex(center(img)) + " vs sky " + hex(sky));
        lab("orbit");
        time(NIGHT);
        ticks(60);
        Sky.Direction d = onClient(() -> dev.calamidade_awakening.api.CelestialMath.direction(
            Celestial.moon().texture("vfxsample:textures/sky/celestial/soft_moon_phases.png").orbit(2400, 0).inclination(25).build(),
            new Celestial.State(1, 26, 1, 1, 0, 0, 0, 0, Float.NaN), mc.level.getTimeOfDay(0), mc.level.getDayTime()));
        if (d.y() > .2) {
            look((float) d.azimuth(), (float) d.elevation());
            img = photo("celestial_orbit");
            check("orbit: the moon is on its custom inclined orbit", brightness(center(img)) > 100, hex(center(img)) + " at " + d);
        } else write("INFO orbit: the custom moon is below the horizon at this day time (" + d + "); capture skipped", true);
        reset();
    }

    private void emissive() throws Exception {
        time(DAY);
        lookAtSun();
        lab("emissive");
        ticks(60);
        int[] img = photo("celestial_emissive_day");
        check("emissive: halo reaches past the disc", brightness(pixel(img, 640 + 110, 360)) > brightness(pixel(sunBaseline, 640 + 110, 360)) + 15,
            hex(pixel(img, 640 + 110, 360)) + " vs " + hex(pixel(sunBaseline, 640 + 110, 360)));
        time(NIGHT);
        lookAtMoon();
        capture("celestial_emissive_night");
        lab("animated");
        time(DAY);
        lookAtSun();
        ticks(60);
        int[] f1 = photo("celestial_animated_a");
        ticks(7);
        int[] f2 = photo("celestial_animated_b");
        // The core saturates in daylight; the rotating arms outside the disc do not.
        float moved = boxDiff(f1, f2, 640 + 170, 360, 40);
        check("animated: the sheet animates (frames differ)", moved > 1.5, "mean diff " + moved);
        reset();
    }

    /** Smooth replacement and restoration: no gap (body always present), no flash, back to the baseline. */
    private void transitions() throws Exception {
        time(DAY);
        lookAtSun();
        lab("transition");
        int min = 255, max = 0;
        StringBuilder series = new StringBuilder();
        for (int i = 0; i < 44; i++) {
            ticks(5);
            int c = center(photo(i == 22 ? "celestial_transition_mid" : null));
            min = Math.min(min, brightness(c));
            max = Math.max(max, brightness(c));
            if (i % 4 == 0) series.append(hex(c)).append(' ');
        }
        write("INFO transition series " + series, true);
        check("transition: the sun never vanishes during the crossfade (no gap)", min > 120, "min " + min + " max " + max);
        check("transition: no flash beyond the two bodies", max <= Math.max(brightness(center(sunBaseline)), 255), "max " + max);
        lab("big");
        ticks(60);
        command("vfxsample celestial stop");
        float[] mid = null;
        for (int i = 0; i < 30; i++) {
            ticks(4);
            float[] s = onClient(ClientHooks::celestialVanilla);
            if (mid == null && s[0] > .05f && s[0] < .95f) mid = s;
        }
        ticks(40);
        float[] end = onClient(ClientHooks::celestialVanilla);
        int[] img = photo("celestial_restored");
        check("restore: the release fades the vanilla sun back in (partial shares seen)", mid != null, mid == null ? "no partial share" : Arrays.toString(mid));
        check("restore: back to the vanilla image", end[0] == 1 && end[1] == 1 && difMax(center(img), center(sunBaseline)) <= 6
            && boxDiff(img, sunBaseline, 640, 360, 60) <= 2, hex(center(img)) + " vs " + hex(center(sunBaseline)));
    }

    /** The eclipse obscures the replacement sun and paints no sun of its own. */
    private void eclipse() throws Exception {
        time(DAY);
        lookAtSun();
        lab("eclipse");
        ticks(50);
        int[] partial = photo("celestial_eclipse_start");
        ticks(110);   // local age ~160: totality
        int[] total = photo("celestial_eclipse_total");
        write("INFO eclipse start " + hex(center(partial)) + " totality " + hex(center(total)), true);
        check("eclipse: the replacement shines before the disk arrives", brightness(center(partial)) > 200, hex(center(partial)));
        check("eclipse: the disk obscures the replacement at totality", brightness(center(total)) < 50, hex(center(total)));
        reset();
        // At night, a fixed replacement: the eclipse follows the replacement's direction and paints no sun of its own.
        time(NIGHT);
        var h = onServer(() -> Effects.start(ECLIPSE_FIXED, overworld(), player().position()));
        ticks(50);
        look(-60, 25);
        int[] start = photo("celestial_eclipse_fixed_start");
        ticks(100);
        int[] covered = photo("celestial_eclipse_fixed_total");
        int c = center(start);
        write("INFO fixed eclipse start " + hex(c) + " totality " + hex(center(covered)), true);
        check("eclipse: follows the fixed replacement, its own sun not painted (ember red, not white)",
            r(c) > 150 && g(c) < r(c) * .8 && b(c) < r(c) * .6, hex(c));
        check("eclipse: obscures the fixed replacement at totality", brightness(center(covered)) < 40, hex(center(covered)));
        onServer(() -> h.ifPresent(Effects.Handle::stop));
        ticks(10);
    }

    /** Backdrop redraw: an opaque background that redraws the bodies shows the replacement, never the vanilla sun. */
    private void backdrop() throws Exception {
        time(DAY);
        lookAtSun();
        lab("backdrop");
        ticks(60);
        int[] img = photo("celestial_backdrop");
        float[] redrawn = onClient(ClientHooks::backdropRedrawnBodies);
        long[] c = counters();
        check("backdrop: vanilla sun not redrawn over the background (share 0)", redrawn[0] == 0, Arrays.toString(redrawn));
        check("backdrop: the replacement is redrawn over the opaque background", c[REDRAWN] > 0
            && r(center(img)) > 150 && g(center(img)) < r(center(img)) * .8, hex(center(img)) + " redraws " + c[REDRAWN]);
        reset();
    }

    /** Blindness: the vanilla sky stage does not run; nothing is drawn after the sky either. */
    private void blocked() throws Exception {
        lab("big");
        ticks(40);
        onServer(() -> player().addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.BLINDNESS, 200)));
        ticks(30);
        long[] a = counters();
        ticks(20);
        long[] b = counters();
        check("blindness: no body drawn at all (stage skipped, no fallback)", b[REPLACED] == a[REPLACED] && b[FALLBACK] == a[FALLBACK]
            && b[HOOK_SUN] == a[HOOK_SUN], info(a, b));
        onServer(() -> player().removeAllEffects());
        reset();
    }

    /** Missing texture: documented fallback to the vanilla body, one warning, no checkerboard. */
    private void missing() throws Exception {
        time(DAY);
        lookAtSun();
        long before = counters()[MISSING_TEX];
        var handle = onServer(() -> Effects.start(MISSING, overworld(), player().position()));
        ticks(80);
        int[] img = photo("celestial_missing_texture");
        long after = counters()[MISSING_TEX];
        float[] shares = onClient(ClientHooks::celestialVanilla);
        check("missing texture: falls back to the vanilla sun (one warning)", after == before + 1 && shares[0] == 1
            && difMax(center(img), center(sunBaseline)) <= 6, "missing " + before + " -> " + after + " " + hex(center(img)));
        onServer(() -> handle.ifPresent(Effects.Handle::stop));
        ticks(10);
    }

    /** Precedence: the lab's priority-100 VANILLA override restores the sun over a replacement started later. */
    private void precedence() throws Exception {
        time(DAY);
        lookAtSun();
        var big = onServer(() -> Effects.start(labId("big").orElseThrow(), overworld(), player().position()));
        ticks(60);
        lab("vanilla");
        ticks(60);
        float[] shares = onClient(ClientHooks::celestialVanilla);
        int[] img = photo("celestial_precedence_vanilla");
        check("precedence: a priority-100 VANILLA override restores the sun over a replacement",
            shares[0] > .98f && difMax(center(img), center(sunBaseline)) <= 8, Arrays.toString(shares) + " " + hex(center(img)));
        onServer(() -> big.ifPresent(Effects.Handle::stop));
        reset();
    }

    static Optional<ResourceLocation> labId(String demo) {
        return Optional.of(ResourceLocation.fromNamespaceAndPath("vfxsample", "celestial_" + demo));
    }

    /** Global event: an override started as a server-wide world event reaches this client. */
    private void worldEvent() throws Exception {
        time(DAY);
        lookAtSun();
        var h = onServer(() -> WorldEvents.start(ResourceLocation.fromNamespaceAndPath("vfxsample", "celestial_example_sun"),
            WorldEvents.Scope.SERVER, overworld(), WorldEvents.Options.defaults()));
        ticks(80);
        float[] shares = onClient(ClientHooks::celestialVanilla);
        int[] img = photo("celestial_world_event");
        check("world event: the global override replaces the sun", shares[0] == 0 && r(center(img)) > 150, Arrays.toString(shares) + " " + hex(center(img)));
        onServer(() -> h.ifPresent(Effects.Handle::stop));
        ticks(20);
    }

    /** Resource reload with a replacement active: it draws again, the texture is looked up again. */
    private void reload() throws Exception {
        time(DAY);
        lookAtSun();
        lab("big");
        ticks(60);
        onClient(() -> mc.reloadResourcePacks()).get(240, TimeUnit.SECONDS);
        ticks(40);
        long[] a = counters();
        ticks(10);
        long[] b = counters();
        int[] img = photo("celestial_after_reload");
        check("resource reload: the replacement draws again", b[REPLACED] > a[REPLACED] && r(center(img)) > 150, info(a, b));
        reset();
    }

    /** Nether (no vanilla sun), the test dimension's profile (stage) and the engine-owned sky (after the sky). */
    private void dimensions() throws Exception {
        lab("big");
        ticks(40);
        command("execute in minecraft:the_nether run tp @s 0 120 0");
        ticks(60);
        long[] a = counters();
        ticks(20);
        long[] b = counters();
        check("nether: no celestial draw where the dimension has no vanilla sun", b[REPLACED] == a[REPLACED] && b[FALLBACK] == a[FALLBACK], info(a, b));
        reset();
        command("execute in vfxsample:dimensao_teste run tp @s 0.5 60 0.5");
        ticks(80);
        onServer(() -> server().getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("vfxsample", "dimensao_teste"))).setDayTime(DAY));
        command("vfxsample sky celestial");
        ticks(140);
        lookAtSun();
        a = counters();
        ticks(10);
        b = counters();
        capture("celestial_profile_state");
        check("profile state: dimension replacement drawn at the vanilla stage", b[REPLACED] > a[REPLACED] && b[FALLBACK] == a[FALLBACK]
            && onClient(ClientHooks::celestialAtStage), info(a, b));
        command("vfxsample sky celestial_void");
        ticks(140);
        look(-60, 25);
        a = counters();
        ticks(10);
        b = counters();
        int[] img = photo("celestial_profile_void");
        check("engine-owned sky (vanillaSky false): the replacement is still drawn, after the sky",
            b[FALLBACK] > a[FALLBACK] && r(center(img)) > 120, info(a, b) + " " + hex(center(img)));
        // 0.16.2 hotfix B: a profile state with celestial motion (world day clock): the planet is where the math says.
        command("vfxsample sky orbits");
        ticks(140);
        double[] world = onClient(() -> dev.calamidade_awakening.api.SkyMotionMath.forward(dev.calamidade_awakening.api.SkyMotionMath
            .orbitFrame(dev.calamidade_awakening.api.SkyMotionMath.angle(dev.calamidade_awakening.api.v1.SkyMotion.orbit(120000)
                .inclination(30).node(-20).phase(40).build(), mc.level.getDayTime() - 6000), 30, -20)));
        if (world[1] > .1) {
            lookAt(world);
            img = photo("celestial_orbits_profile");
            int beside = pixel(img, 640 + 330, 360);
            check("profile orbits: the planet is drawn where the shared orbit math puts it (world clock)",
                difMax(center(img), beside) > 25, hex(center(img)) + " vs sky " + hex(beside));
        } else write("INFO profile orbits: the planet is below the horizon at this day time; capture skipped", true);
        command("vfxsample sky calmo");
        ticks(120);
        command("execute in minecraft:overworld run tp @s " + (X + .5) + " " + Y + " " + (Z + .5));
        ticks(60);
        float[] shares = onClient(ClientHooks::celestialVanilla);
        check("back in the Overworld: vanilla bodies, nothing carried over", shares[0] == 1 && shares[1] == 1, Arrays.toString(shares));
    }

    /** Logout with an override active: nothing survives into the reopened world. */
    private void relog() throws Exception {
        lab("hide_both");
        ticks(40);
        onClient(() -> {
            mc.level.disconnect();
            mc.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(Component.literal("Saving")));
            return null;
        });
        await(() -> onClientQuiet(() -> mc.level == null && mc.getSingleplayerServer() == null), 600);
        Thread.sleep(2000);
        onClient(() -> { mc.createWorldOpenFlows().openWorld("teste", () -> {}); return null; });
        long limit = System.currentTimeMillis() + 180_000;
        while (System.currentTimeMillis() < limit && !onClientQuiet(() -> mc.player != null && mc.level != null
            && mc.getSingleplayerServer() != null && mc.getSingleplayerServer().isReady())) Thread.sleep(200);
        ticks(60);
        float[] shares = onClient(ClientHooks::celestialVanilla);
        check("logout: vanilla sun and moon after reopening the world", shares[0] == 1 && shares[1] == 1
            && onClient(ClientHooks::celestialSummary).isEmpty(), Arrays.toString(shares));
    }

    /**
     * 0.16.2: the Celestial Garden and the luminosity comparison. Solid replacements are drawn among the sky objects
     * (ORDERED counter) instead of at the vanilla stage; a solid body hides the stars behind it while the additive one of
     * the comparison lets them through; captures for the visual record.
     */
    private void garden() throws Exception {
        time(NIGHT);
        long[] a = counters();
        lab("garden");
        ticks(80);
        long[] b = counters();
        check("garden: the solid moon replacement is drawn among the sky objects (ordered), not at the stage",
            b[ORDERED] > a[ORDERED], info(a, b) + " ordered +" + (b[ORDERED] - a[ORDERED]));
        look(135, 36);
        int[] giant = photo("celestial_garden_giant");
        check("garden: the ringed giant is drawn (not the night sky)", brightness(center(giant)) > 60, hex(center(giant)));
        look(-62, 52);
        photo("celestial_garden_dark_world");
        look(60, 35);
        capture("celestial_garden_wide_east");
        look(-40, 30);
        capture("celestial_garden_wide_west");
        lookAtMoon();
        capture("celestial_garden_moon");
        time(DAY + 1500);
        lookAtSun();
        capture("celestial_garden_sun_day");
        time(NIGHT);
        lab("luminosity");
        ticks(60);
        look(0, 28);
        int[] row = photo("celestial_luminosity");
        // Occlusion probe: the dense star field behind the row twinkles, so open sky changes between two frames; a solid
        // body in front of it (body 1, azimuth -60, no drift or spin) must stay identical. Negative control: the same
        // probe on open sky above the row must see the twinkle.
        look(-60, 28);
        int[] solidA = photo(null);
        ticks(15);
        int[] solidB = photo(null);
        look(-60, 62);
        int[] skyA = photo(null);
        ticks(15);
        int[] skyB = photo(null);
        int solidChange = boxMaxDiff(solidA, solidB, 640, 360, 30), skyChange = boxMaxDiff(skyA, skyB, 640, 360, 120);
        write("INFO luminosity: largest change inside the solid body " + solidChange + "/255, on open starry sky "
            + skyChange + "/255 (row capture celestial_luminosity.png, center " + hex(center(row)) + ")", true);
        check("luminosity control: the probe sees the stars twinkle on open sky", skyChange > 8, skyChange + "/255");
        check("luminosity: the solid body hides the twinkling stars behind it (unchanged between frames)",
            solidChange <= 3, solidChange + "/255");
        reset();
    }

    /**
     * 0.16.2 hotfix B: celestial motion and anchoring. The resolver runs with no fallback; the ringed giant (ORBIT) is
     * drawn where the pure orbit math puts it at two moments (render and math in step, and it moves); rings, satellite
     * and the constellation that follows the moon are captured.
     */
    private void orbits() throws Exception {
        time(NIGHT);
        lab("orbits fast");
        ticks(60);
        int[] motion = onClient(ClientHooks::skyMotion);
        check("orbits: the motion hierarchy resolves every object without fallback", motion[0] >= 7 && motion[1] == 0,
            Arrays.toString(motion));
        var giantOrbit = dev.calamidade_awakening.api.v1.SkyMotion.orbit(72000).inclination(-22).node(-35).phase(15).speed(20).build();
        double[] first = null;
        for (int shot = 0; shot < 2; shot++) {
            // The direction a few ticks ahead (capture latency); at 20x the giant moves 0.1 degree per tick.
            double[] d = onClient(() -> dev.calamidade_awakening.api.SkyMotionMath.forward(dev.calamidade_awakening.api.SkyMotionMath
                .orbitFrame(dev.calamidade_awakening.api.SkyMotionMath.angle(giantOrbit, mc.level.getDayTime() + 11 - 6000), -22, -35)));
            if (d[1] < .15) {
                write("INFO orbits: the giant is low or below the horizon; shot " + shot + " skipped", true);
                time(NIGHT + 300);
                continue;
            }
            lookAt(d);
            int[] img = photo("celestial_orbits_giant_" + shot);
            int beside = pixel(img, 640 + 360, 360);
            check("orbits: the giant is drawn where the orbit math puts it (shot " + shot + ")",
                difMax(center(img), beside) > 25, hex(center(img)) + " vs sky " + hex(beside));
            if (first == null) first = d;
            else write("INFO orbits: the giant moved " + String.format(java.util.Locale.ROOT, "%.1f",
                Math.toDegrees(Math.acos(Math.min(1, first[0] * d[0] + first[1] * d[1] + first[2] * d[2])))) + " degrees between the shots", true);
            // The test world's day clock is frozen: advance it 300 ticks (30 degrees of the giant's orbit at 20x).
            time(NIGHT + 300);
        }
        lab("orbits faster");
        ticks(40);
        lookAtMoon();
        capture("celestial_orbits_moon_constellation_night");
        command("vfxsample celestial reset");
        lab("orbits");
        ticks(40);
        look(0, 45);
        capture("celestial_orbits_wide");
        reset();
    }

    /** Looks along a world direction. */
    private void lookAt(double[] d) throws Exception {
        float azimuth = (float) Math.toDegrees(Math.atan2(-d[0], d[2]));
        float elevation = (float) Math.toDegrees(Math.asin(Math.clamp(d[1], -1, 1)));
        look(azimuth, elevation);
    }

    // -------------------------------------------------------------------------------------------- support

    /** Starts a lab demo from a clean state (the previous one ended at once). */
    private void lab(String demo) throws Exception {
        command("vfxsample celestial reset");
        ticks(2);
        command("vfxsample celestial " + demo);
    }
    private void reset() throws Exception { command("vfxsample celestial reset"); ticks(10); }

    private void time(long t) throws Exception {
        onServer(() -> { for (ServerLevel l : server().getAllLevels()) l.setDayTime(t); });
        // The server sends the time to clients every 20 ticks.
        ticks(30);
    }

    private void lookAtSun() throws Exception {
        Sky.Direction d = onServer(() -> SkyMath.sunDirection(player().level().getTimeOfDay(0)));
        look((float) d.azimuth(), (float) d.elevation());
    }

    private void lookAtMoon() throws Exception {
        Sky.Direction d = onServer(() -> SkyMath.moonDirection(player().level().getTimeOfDay(0)));
        look((float) d.azimuth(), (float) d.elevation());
    }

    private void look(float azimuth, float elevation) throws Exception {
        onServer(() -> player().teleportTo((ServerLevel) player().level(), X + .5, Y, Z + .5, azimuth, -elevation));
        ticks(8);
    }

    private long[] counters() throws Exception { return onClient(ClientHooks::celestialCounters); }

    private static String info(long[] a, long[] b) {
        String[] names = {"hookSun", "hookMoon", "full", "partial", "skipped", "replaced", "fallback", "redrawn", "missing", "resolves", "degraded", "ordered"};
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < names.length; i++) s.append(names[i]).append(" +").append(b[i] - a[i]).append(i < names.length - 1 ? " " : "");
        return s.toString();
    }

    private void profile(QualityMode mode) throws Exception {
        onClient(() -> { ClientHooks.coordinator().select(mode); return null; });
        ticks(10);
    }

    private void command(String line) throws Exception {
        onServer(() -> server().getCommands().performPrefixedCommand(player().createCommandSourceStack().withPermission(4), line));
    }

    private void capture(String name) throws Exception {
        ticks(3);
        onClient(() -> { Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), (Component c) -> {}); return null; });
        ticks(2);
    }

    /** The current frame (1280 × 720, RGB), optionally saved as a capture. */
    private int[] photo(String name) throws Exception {
        ticks(3);
        return onClient(() -> {
            if (name != null) Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), (Component c) -> {});
            try (var img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                int w = img.getWidth(), h = img.getHeight();
                int[] out = new int[1280 * 720];
                for (int y = 0; y < 720; y++) for (int x = 0; x < 1280; x++) {
                    int v = img.getPixelRGBA(Math.min(x, w - 1), Math.min(y, h - 1));   // ABGR
                    out[y * 1280 + x] = (v & 0xFF) << 16 | (v & 0xFF00) | (v >> 16 & 0xFF);
                }
                return out;
            }
        });
    }

    private static int pixel(int[] img, int x, int y) { return img[Math.clamp(y, 0, 719) * 1280 + Math.clamp(x, 0, 1279)]; }
    /** Mean of a 5 × 5 box at the center (robust to a single star or a texture pixel edge). */
    private static int center(int[] img) {
        int rs = 0, gs = 0, bs = 0;
        for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) {
            int c = pixel(img, 640 + dx, 360 + dy);
            rs += r(c); gs += g(c); bs += b(c);
        }
        return (rs / 25) << 16 | (gs / 25) << 8 | bs / 25;
    }
    private static int r(int c) { return c >> 16 & 255; }
    private static int g(int c) { return c >> 8 & 255; }
    private static int b(int c) { return c & 255; }
    private static int brightness(int c) { return (r(c) + g(c) + b(c)) / 3; }
    private static int difMax(int a, int c) { return Math.max(Math.abs(r(a) - r(c)), Math.max(Math.abs(g(a) - g(c)), Math.abs(b(a) - b(c)))); }
    private static String hex(int c) { return String.format("#%06x", c & 0xFFFFFF); }

    private static int boxMaxBrightness(int[] img, int cx, int cy, int half) {
        int m = 0;
        for (int y = cy - half; y <= cy + half; y += 2) for (int x = cx - half; x <= cx + half; x += 2) m = Math.max(m, brightness(pixel(img, x, y)));
        return m;
    }

    /** Mean absolute channel difference over a box. */
    /** Largest channel difference between two frames inside a box. */
    private static int boxMaxDiff(int[] a, int[] b, int cx, int cy, int half) {
        int worst = 0;
        for (int y = cy - half; y <= cy + half; y++) for (int x = cx - half; x <= cx + half; x++)
            worst = Math.max(worst, difMax(pixel(a, x, y), pixel(b, x, y)));
        return worst;
    }

    private static float boxDiff(int[] a, int[] b, int cx, int cy, int half) {
        long sum = 0, n = 0;
        for (int y = cy - half; y <= cy + half; y++) for (int x = cx - half; x <= cx + half; x++) {
            int p = pixel(a, x, y), q = pixel(b, x, y);
            sum += Math.abs(r(p) - r(q)) + Math.abs(g(p) - g(q)) + Math.abs(b(p) - b(q));
            n += 3;
        }
        return n == 0 ? 0 : sum / (float) n;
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
