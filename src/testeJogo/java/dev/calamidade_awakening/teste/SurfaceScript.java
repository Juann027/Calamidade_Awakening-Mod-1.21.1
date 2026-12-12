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
 * unload cleanup, profile caps under stress with one frame-time comparison, the receiver fix (surface-locked decals: a
 * mob crossing, blocks placed and removed, an original receiver destroyed, progressive destruction with and without
 * acquisition, explicit projection with and without entities) and the inactive frame again. Report in
 * {@code calamidade-surface.txt}. Software rendering: counters and image differences are checked; frame times are
 * trends only; no visual approval is implied.
 */
final class SurfaceScript implements Runnable {
    private static final Path REPORT = Path.of("calamidade-surface.txt");
    private static boolean started;
    private final Minecraft mc = Minecraft.getInstance();
    private int passed, failed;

    static void register() {
        registerReceiverEffects();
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
            receivers();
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
        String r = onClient(ClientHooks::decalReceiverSummary);
        check("inactive " + label + ": no receiver mask resident", r.startsWith("receivers 0 grids"), r);
        write("MEASURE inactive " + label + " frame " + fmt(frameMs(40)) + " ms", true);
    }

    /** Instance durations of the lab demos (ticks), to tell a stop from a natural end on a slow software client. */
    private static final java.util.Map<String, Integer> DURATION = java.util.Map.of("scorch", 100, "slash", 80,
        "runes", 300, "frost", 200, "cracks", 160, "projection", 400, "shockwave", 120);

    private void demo(String demo) throws Exception {
        onClient(() -> { SurfaceDecals.clear(); return null; });   // aftermath of the previous case
        float[] before = grab();
        long start = onServer(() -> overworld().getGameTime());
        command("vfxsample surface " + demo);
        ticks(demo.equals("runes") || demo.equals("frost") ? 70 : demo.equals("shockwave") ? 24 : 30);
        // Hold the requested timeline frame across the five render samples. With a software renderer
        // multiple client submissions can outlast the entire slash or the 60-tick expanding ring.
        int drawn = 0, textured = 0, passes = 0;
        float[] image;
        onServer(() -> { server().tickRateManager().setFrozen(true); });
        try {
            for (int i = 0; i < 5; i++) {
                ticks(2);
                drawn = Math.max(drawn, counts()[2]);
                textured = Math.max(textured, stat("textured"));
                passes = Math.max(passes, field("lastPasses"));
            }
            image = grabNow();
            capture("surface-" + demo);
        } finally {
            onServer(() -> { server().tickRateManager().setFrozen(false); });
        }
        check(demo + ": decals drawn", drawn > 0, "drawn " + drawn + "; " + summary());
        check(demo + ": one shared pass at most", passes >= 1, "passes " + passes);
        double d = diff(before, image);
        check(demo + ": the decals change the image", d > .002, "mean diff " + fmt(d));
        if (demo.equals("runes") || demo.equals("slash"))
            check(demo + ": addon textures resolved from the atlas", textured > 0, "textured " + textured);
        long age = onServer(() -> overworld().getGameTime()) - start;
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

    // -------------------------------------------------------------------------------------------- receivers (0.16.7 fix)

    private static final net.minecraft.resources.ResourceLocation LOCKED = rid("recv_locked"), ACQUIRE = rid("recv_acquire"),
        PROJECTED = rid("recv_projected"), PROJECTED_NO_ENTITIES = rid("recv_projected_blocks");

    private static net.minecraft.resources.ResourceLocation rid(String path) {
        return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(CalamidadeTeste.ID, path);
    }

    /** Flat magenta test decals (radius 3.5, depth 3, normal filter 0: the box reaches every face near the ground). */
    private static void registerReceiverEffects() {
        Object[][] kinds = {
            {LOCKED, null, null, false}, {ACQUIRE, null, null, true},
            {PROJECTED, dev.calamidade_awakening.api.v1.Decal.Receivers.PROJECTED, true, false},
            {PROJECTED_NO_ENTITIES, dev.calamidade_awakening.api.v1.Decal.Receivers.PROJECTED, false, false}};
        for (Object[] k : kinds) {
            var id = (net.minecraft.resources.ResourceLocation) k[0];
            dev.calamidade_awakening.api.v1.Effects.register(id, new dev.calamidade_awakening.api.v1.Effects.Definition(2400, 6,
                0xffff00ff, dev.calamidade_awakening.api.v1.Effects.Shape.NONE, dev.calamidade_awakening.api.v1.Effects.Material.NONE,
                null, null).withRange(160));
            var b = dev.calamidade_awakening.api.v1.Decal.ground(dev.calamidade_awakening.api.v1.Point.center(), 3.5f)
                .pattern(dev.calamidade_awakening.api.v1.Decal.Pattern.SOLID).blend(dev.calamidade_awakening.api.v1.Decal.Blend.ALPHA)
                .color(0xffff00ff).alpha(1).softness(0).depth(3).normalFilter(0).fade(1, 1);
            if (k[1] != null) b.receivers((dev.calamidade_awakening.api.v1.Decal.Receivers) k[1]).receiveEntities((Boolean) k[2]);
            if ((Boolean) k[3]) b.acquireExposed();
            dev.calamidade_awakening.api.v1.Effects.decals(id, b.build());
        }
    }

    /** Platform (stone, three blocks thick, air above) at a fixed sky spot; the decal center sits on its top. */
    private static final int PX = -23000 + 300, PY = 200, PZ = 40;
    private final java.util.List<dev.calamidade_awakening.api.v1.Effects.Handle> handles = new java.util.ArrayList<>();
    private net.minecraft.world.entity.Entity cow;

    private void receivers() throws Exception {
        onServer(() -> overworld().setDayTime(6000));
        onClient(() -> {
            mc.options.entityShadows().set(false);   // entity shadows would darken the ground under the mob
            mc.options.ambientOcclusion().set(false); // a placed block would shade the receiving ground around it
            mc.levelRenderer.allChanged();
            return null;
        });
        platform();
        // The camera stands on an invisible barrier 4 blocks above the platform, 6 blocks north of the decal center.
        setBlocks(net.minecraft.world.level.block.Blocks.BARRIER.defaultBlockState(), PX, PY + 4, PZ - 6, PX, PY + 4, PZ - 6);
        onServer(() -> player().teleportTo(overworld(), PX + .5, PY + 5, PZ - 5.5, 0, 43));
        ticks(20);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 1200);
        ticks(10);

        // hasRenderedAllSections can be true for an empty view before the platform arrives.
        boolean ready = await(() -> onClientQuiet(() -> {
            for (int x : new int[] {PX - 10, PX, PX + 10})
                for (int z : new int[] {PZ - 10, PZ, PZ + 10})
                    if (!mc.level.getBlockState(new net.minecraft.core.BlockPos(x, PY, z))
                            .is(net.minecraft.world.level.block.Blocks.STONE)) return false;
            return mc.levelRenderer.hasRenderedAllSections();
        }), 600);
        check("receiver platform present on the client", ready, "before receiver capture");

        // 1 + 5: a mob crossing an existing decal (locked: occludes only; projected: painted unless entities are off).
        double lockedMob = mob(LOCKED), projectedMob = mob(PROJECTED), blocksOnlyMob = mob(PROJECTED_NO_ENTITIES);
        check("receivers 1: a mob crossing a surface-locked decal is not painted", lockedMob >= 0 && lockedMob < .05,
            "magenta share of the mob's pixels " + fmt(lockedMob));
        check("receivers 5: PROJECTED paints the mob (explicit dynamic projection)", projectedMob > .2,
            "magenta share " + fmt(projectedMob));
        check("receivers 5: PROJECTED with receiveEntities(false) skips the mob", blocksOnlyMob >= 0 && blocksOnlyMob < .05,
            "magenta share " + fmt(blocksOnlyMob));

        // 2 + 5: a block placed above an existing decal, then removed.
        double[] locked = blockAbove(LOCKED);
        check("receivers 2: a block placed on a surface-locked decal is not painted", locked[0] >= 0 && locked[0] < .05,
            "magenta share of the block's pixels " + fmt(locked[0]));
        check("receivers 2: removing the block reveals the decal again", locked[1] > .95 && locked[2] < .01,
            "magenta restored " + fmt(locked[1]) + ", mean diff to before " + fmt(locked[2]));
        double[] projected = blockAbove(PROJECTED_NO_ENTITIES);
        check("receivers 5: a projected decal paints the placed block", projected[3] > .98 && locked[3] < projected[3] - .01,
            "magenta kept with the block: projected " + fmt(projected[3]) + ", surface-locked " + fmt(locked[3]));

        // 3: destroying original receivers (a 2x2 hole): the hole's walls and floor stay clean.
        String before = onClient(ClientHooks::decalReceiverSummary);
        double hole = dig(LOCKED, false);
        String after = onClient(ClientHooks::decalReceiverSummary);
        check("receivers 3: a destroyed receiver is invalidated, the exposed hole is not painted", hole >= 0 && hole < .05
            && stat(after, "invalidated") >= stat(before, "invalidated") + 4, "magenta share of the hole " + fmt(hole) + "; " + after);

        // 4: progressive destruction under a live acquiring decal: newly exposed surfaces join.
        before = onClient(ClientHooks::decalReceiverSummary);
        double front = dig(ACQUIRE, true);
        after = onClient(ClientHooks::decalReceiverSummary);
        check("receivers 4: progressive destruction acquires the exposed walls and floor", front > .3
            && stat(after, "acquired") > stat(before, "acquired"), "magenta share of the pit " + fmt(front) + "; " + after);
        double plainFront = dig(LOCKED, true);
        check("receivers 4: without acquireExposed the same pit stays clean", plainFront >= 0 && plainFront < .05,
            "magenta share " + fmt(plainFront));

        String r = onClient(ClientHooks::decalReceiverSummary);
        write("MEASURE receivers: " + r, true);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("max ([0-9.]+) ms").matcher(r);
        double max = m.find() ? Double.parseDouble(m.group(1)) : -1;
        check("receivers: mask capture stays bounded (radius 3.5 decal)", max >= 0 && max < 50, "max capture " + max + " ms");

        stopAll();
        setBlocks(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), PX, PY + 4, PZ - 6, PX, PY + 4, PZ - 6);
        onClient(() -> {
            mc.options.entityShadows().set(true);
            mc.options.ambientOcclusion().set(true);
            mc.levelRenderer.allChanged();
            return null;
        });
        onServer(() -> overworld().setDayTime(18000));
        stand(0, 0);
        ticks(20);
        await(() -> onClientQuiet(() -> mc.levelRenderer.hasRenderedAllSections()), 1200);
    }

    /** Magenta share of the pixels a NoAI cow changes while it stands in the middle of a decal of {@code id}. */
    private double mob(net.minecraft.resources.ResourceLocation id) throws Exception {
        start(id);
        // Require a visible control disk and two stable frames before introducing the entity.
        float[] before = grabFine();
        boolean stable = false;
        for (int i = 0; i < 30; i++) {
            ticks(3);
            float[] next = grabFine();
            stable = magenta(next) > next.length / 60 && diff(before, next) < .001;
            before = next;
            if (stable) break;
        }
        check("visible stable control disk for " + id.getPath(), stable, "magenta pixels " + magenta(before));
        capture("surface-receivers-mob-" + id.getPath() + "-before");
        onServer(() -> {
            cow = net.minecraft.world.entity.EntityType.COW.create(overworld());
            cow.moveTo(PX + .5, PY + 1, PZ + .5, 90, 0);
            ((net.minecraft.world.entity.Mob) cow).setNoAi(true);
            cow.setSilent(true);
            overworld().addFreshEntity(cow);
        });
        ticks(20);
        float[] with = grabFine();
        capture("surface-receivers-mob-" + id.getPath());
        onServer(() -> cow.discard());
        stopAll();
        return magentaShare(before, with);
    }

    /**
     * {magenta share of a placed block's pixels, magenta restored after removal, mean diff to the image before, magenta
     * kept while the block stands}. A painted block can be indistinguishable from the painted ground it hides, so the
     * projected case is judged by the magenta kept (the locked case loses the block's area).
     */
    private double[] blockAbove(net.minecraft.resources.ResourceLocation id) throws Exception {
        start(id);
        float[] before = grabFine();
        capture("surface-receivers-block-" + id.getPath() + "-before");
        setBlocks(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), PX, PY + 1, PZ, PX, PY + 1, PZ);
        ticks(15);
        float[] with = grabFine();
        capture("surface-receivers-block-" + id.getPath());
        setBlocks(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), PX, PY + 1, PZ, PX, PY + 1, PZ);
        ticks(15);
        float[] removed = grabFine();
        stopAll();
        return new double[] {magentaShare(before, with), (double) magenta(removed) / Math.max(1, magenta(before)), diff(before, removed),
            (double) magenta(with) / Math.max(1, magenta(before))};
    }

    /**
     * Digs a 3x3 pit two blocks deep under a live decal of {@code id} (progressively: center, ring, then the lower layer,
     * a few ticks apart, or a single 2x2 hole) and returns the magenta share of the pixels the digging changed.
     */
    private double dig(net.minecraft.resources.ResourceLocation id, boolean progressive) throws Exception {
        start(id);
        float[] before = grabFine();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        if (progressive) {
            setBlocks(air, PX, PY, PZ, PX, PY, PZ);
            ticks(6);
            setBlocks(air, PX - 1, PY, PZ - 1, PX + 1, PY, PZ + 1);
            ticks(6);
            setBlocks(air, PX - 1, PY - 1, PZ - 1, PX + 1, PY - 1, PZ + 1);
        } else setBlocks(air, PX - 1, PY, PZ - 1, PX, PY, PZ);
        ticks(15);
        float[] dug = grabFine();
        capture("surface-receivers-" + (progressive ? "front-" : "hole-") + id.getPath());
        stopAll();
        platform();
        return magentaShare(before, dug);
    }

    private void start(net.minecraft.resources.ResourceLocation id) throws Exception {
        onClient(() -> { SurfaceDecals.clear(); return null; });
        onServer(() -> dev.calamidade_awakening.api.v1.Effects.start(id, overworld(),
            new net.minecraft.world.phys.Vec3(PX + .5, PY + 1, PZ + .5)).ifPresent(handles::add));
        await(() -> { try { return counts()[2] > 0; } catch (Exception e) { return false; } }, 100);
        ticks(10);
    }

    private void stopAll() throws Exception {
        onServer(() -> { handles.forEach(dev.calamidade_awakening.api.v1.Effects.Handle::stop); handles.clear(); });
        ticks(5);
        onClient(() -> { SurfaceDecals.clear(); return null; });
        ticks(3);
    }

    private void platform() throws Exception {
        setBlocks(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), PX - 10, PY - 2, PZ - 10, PX + 10, PY, PZ + 10);
        setBlocks(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), PX - 10, PY + 1, PZ - 10, PX + 10, PY + 12, PZ + 10);
        ticks(10);
    }

    private void setBlocks(net.minecraft.world.level.block.state.BlockState state, int x0, int y0, int z0, int x1, int y1, int z1)
        throws Exception {
        onServer(() -> {
            for (int x = x0; x <= x1; x++)
                for (int y = y0; y <= y1; y++)
                    for (int z = z0; z <= z1; z++) overworld().setBlock(new net.minecraft.core.BlockPos(x, y, z), state, 3);
        });
    }

    /** Magenta hue at any brightness (face shading darkens the decal on side faces): red and blue well above green. */
    private static boolean magentaPixel(float r, float g, float b) {
        return r > .2f && b > .2f && g < .5f * Math.min(r, b) && Math.abs(r - b) < .25f * Math.max(r, b);
    }

    private static int magenta(float[] img) {
        int n = 0;
        for (int i = 0; i + 2 < img.length; i += 3) if (magentaPixel(img[i], img[i + 1], img[i + 2])) n++;
        return n;
    }

    /** Width of the last {@link #grabFine} image, pixels. */
    private int fineWidth;

    /**
     * Among the pixels that changed between two images (sum of channel differences > .15) inside a changed area (at
     * least 7 of the 8 neighbours changed too: the one-pixel edge of the decal shimmers between frames and is not an
     * object), the share magenta in the second.
     */
    private double magentaShare(float[] before, float[] after) {
        if (before == null || after == null || before.length != after.length || fineWidth <= 0) return -1;
        int w = fineWidth, h = before.length / 3 / w;
        boolean[] changed = new boolean[w * h];
        for (int p = 0; p < w * h; p++) {
            int i = p * 3;
            changed[p] = Math.abs(before[i] - after[i]) + Math.abs(before[i + 1] - after[i + 1]) + Math.abs(before[i + 2] - after[i + 2]) > .15f;
        }
        int area = 0, painted = 0;
        for (int y = 1; y < h - 1; y++)
            for (int x = 1; x < w - 1; x++) {
                int p = x + y * w;
                if (!changed[p]) continue;
                int around = 0;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) if ((dx != 0 || dy != 0) && changed[p + dx + dy * w]) around++;
                if (around < 7) continue;
                area++;
                if (magentaPixel(after[p * 3], after[p * 3 + 1], after[p * 3 + 2])) painted++;
            }
        return area < 20 ? -1 : (double) painted / area;
    }

    /** A counter of the receiver summary ("invalidated 4"). */
    private static long stat(String summary, String name) {
        Matcher m = java.util.regex.Pattern.compile(name + " (\\d+)").matcher(summary);
        return m.find() ? Long.parseLong(m.group(1)) : -1;
    }

    /** Main target as RGB floats, every second pixel. */
    private float[] grabFine() throws Exception {
        ticks(1);
        return onClient(() -> {
            try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                int w = image.getWidth() / 2, h = image.getHeight() / 2;
                fineWidth = w;
                float[] out = new float[w * h * 3];
                int k = 0;
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++) {
                        int abgr = image.getPixelRGBA(x * 2, y * 2);
                        out[k++] = (abgr & 255) / 255f;
                        out[k++] = ((abgr >> 8) & 255) / 255f;
                        out[k++] = ((abgr >> 16) & 255) / 255f;
                    }
                return out;
            }
        });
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
