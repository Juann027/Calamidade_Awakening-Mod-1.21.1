package dev.calamidade_awakening.bench;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import dev.calamidade_awakening.CalamidadeAwakening;
import dev.calamidade_awakening.api.TerrainPlanner;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.bench.BenchPlan.Kind;
import dev.calamidade_awakening.bench.BenchPlan.Step;
import dev.calamidade_awakening.compute.ComputeEngine;
import dev.calamidade_awakening.compute.ComputeMode;
import dev.calamidade_awakening.config.ServerConfig;
import dev.calamidade_awakening.terrain.TerrainWorks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * {@code /autobenchmark <name> [rounds]} (0.21.x): runs the in-game terrain matrix by itself, in VANILLA and in
 * CPU_MULTI, and writes one report. Every step opens real craters about a hundred blocks ahead of the player, measures
 * the server ticks (and the client frames in singleplayer) while they plan and commit, checks that each plan equals a
 * sequential plan of the same request, then undoes the craters before the next step. At the end the chat shows a
 * summary and a "copy" button for the compact block, and the full report goes to
 * {@code <game dir>/calamidade_bench/autobench-<name>-<time>.txt}. {@code /autobenchmark stop} ends it early and
 * undoes what it opened. Permission level 2. While it runs, every terrain plan on the server uses the step's mode (a
 * test override inside TerrainWorks); the config mode comes back at the end, on stop and when the server stops, and the
 * config file is never written.
 */
@EventBusSubscriber(modid = CalamidadeAwakening.ID)
public final class AutoBenchmark {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PREFIX = "command.calamidade_awakening.autobench.";
    private static final List<ResourceLocation> FX = List.of(
        ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "nexus"),
        ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "prism"),
        ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "lattice"),
        ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "aurora"));
    static final int IDLE_TICKS = 100, FX_TICKS = 200, TAIL_TICKS = 10, SETTLE_TICKS = 40, STEP_TIMEOUT = 1200,
        UNDO_TIMEOUT = 2400, LOAD_SETTLE_TICKS = 200;
    /** The load arena sits behind the player (blocks back) and up in the air (blocks up), away from the crater sites. */
    private static final double ARENA_BACK = 90, ARENA_UP = 48;
    /** Bench sites, in blocks from the player: forward distance and sideways offset (8 spheres, crater at the middle). */
    private static final double[][] SITES = {{72, -72}, {72, -24}, {72, 24}, {72, 72},
        {120, -72}, {120, -24}, {120, 24}, {120, 72}};
    private static final double[] CRATER_SITE = {96, 0};
    /**
     * Scale suite sites: four r56 bowls 124 blocks apart (S1 uses the first), and the column and block site far enough
     * ahead that the block (94 blocks wide each side) stays clear of the player. The far edge reaches about 290 blocks
     * ahead, inside view distance 18.
     */
    private static final double[][] SCALE_SITES = {{110, -62}, {110, 62}, {230, -62}, {230, 62}};
    private static final double[] SCALE_COLUMN_SITE = {170, 0};
    /** Blocks past a scale site checked for being loaded (bowl radius 56, block reach 94). */
    private static final double SCALE_REACH = 96;
    /** Legend of the step ids, printed in the header. */
    static final String LEGEND = "idle=no edit " + IDLE_TICKS + " ticks; T1=1 sphere r24 free; T2=4 spheres r24 at once;"
        + " T3=1 sphere r24 anchored (planned at the marker); T6=crater r48 free; T7=crater r48 anchored;"
        + " T5=mode switch V>C>V with 8 spheres; FX=16 engine effects " + FX_TICKS + " ticks;"
        + " Z1000/V500/H512=1000 zombies, 500 villagers, 512 hoppers in a closed arena (S2 to S4), measured "
        + LOAD_SETTLE_TICKS + " ticks after they are built (the hopper chains are still moving items then);"
        + " .idle=no edit, .T6=crater r48 under that load; V500 and H512 run in VANILLA";
    /** Legend of the scale suite (sizes from The Shooting Star's public pages; see target-scale.md). */
    static final String SCALE_LEGEND = "idle=no edit " + IDLE_TICKS + " ticks; S1=1 bowl r56 d28 free (Hyperion size,"
        + " about 443k blocks); S2=4 bowls r56 at once (about 1.77M); S3=column r64 h128 (about 1.7M, a slice of the"
        + " Railgun); S4=4 columns r64 h96 joined, the largest single edit (about 3.1M)";

    /** (0.22.x) Legend of the Railgun suite. */
    static final String RAILGUN_LEGEND = "idle=no edit " + IDLE_TICKS + " ticks; R1=column r200 through the whole build height,"
        + " 200 blocks ahead (the Railgun's default shot, about 48M positions; it reaches 400 blocks ahead, past view distance)";

    static String legend(boolean scale) { return scale ? SCALE_LEGEND : LEGEND; }

    static String legend(boolean scale, boolean railgun) { return railgun ? RAILGUN_LEGEND : legend(scale); }

    enum Phase { START, RUN, TAIL, CHECK, UNDO, SETTLE, ABORT, ABORT_UNDO }

    private static Session session;
    private static long tickStart;

    private AutoBenchmark() {}

    // ------------------------------------------------------------------------------------------------ command

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("autobenchmark").requires(source -> source.hasPermission(2))
            .then(Commands.literal("stop").executes(ctx -> stop(ctx.getSource())))
            .then(Commands.argument("name", StringArgumentType.word())
                .executes(ctx -> start(ctx, 2, true))
                .then(Commands.argument("rounds", IntegerArgumentType.integer(1, 5))
                    .executes(ctx -> start(ctx, IntegerArgumentType.getInteger(ctx, "rounds"), true))
                    // "terrain" leaves out the vanilla load steps (no arena, no mobs): shorter, nothing built.
                    .then(Commands.literal("terrain")
                        .executes(ctx -> start(ctx, IntegerArgumentType.getInteger(ctx, "rounds"), false))
                        .then(Commands.literal("chunks")
                            .executes(ctx -> start(ctx, IntegerArgumentType.getInteger(ctx, "rounds"), false, false, true))))
                    // "scale": edits at the size of The Shooting Star's effects (S1 to S4) instead of T1 to T7.
                    // "chunks" (0.22.x): edits reach the client as whole lit chunks (terrainChunkPackets) for the run.
                    .then(Commands.literal("scale")
                        .executes(ctx -> start(ctx, IntegerArgumentType.getInteger(ctx, "rounds"), false, true))
                        .then(Commands.literal("chunks")
                            .executes(ctx -> start(ctx, IntegerArgumentType.getInteger(ctx, "rounds"), false, true, true))
                            // "adaptive" (0.22.x): the terrain budget follows the tick's room (terrainMillisPerTick 15).
                            .then(Commands.literal("adaptive")
                                .executes(ctx -> start(ctx, IntegerArgumentType.getInteger(ctx, "rounds"), false, true, true, true))
                                // "late" (0.22.x): commits start when their plan and check are done instead of
                                // holding the marker's tick (terrainCommitWhenReady).
                                .then(Commands.literal("late")
                                    .executes(ctx -> start(ctx, IntegerArgumentType.getInteger(ctx, "rounds"), false, true, true, true, true))))))
                    // "railgun" (0.22.x): the Railgun's default shot, a radius-200 column through the whole overworld
                    // (R1), with whole chunks, the adaptive budget and late commits; "load" also loads the chunks the
                    // column reaches that are not loaded (terrainLoadChunks).
                    .then(Commands.literal("railgun")
                        .executes(ctx -> start(ctx, IntegerArgumentType.getInteger(ctx, "rounds"), false, true, true, true, true, true, false))
                        .then(Commands.literal("load")
                            .executes(ctx -> start(ctx, IntegerArgumentType.getInteger(ctx, "rounds"), false, true, true, true, true, true, true)))))));
    }

    /** (0.22.x) Milliseconds per tick of the "adaptive" variant's terrain budget. */
    static final int ADAPTIVE_MILLIS = 15;

    private static int start(CommandContext<CommandSourceStack> ctx, int rounds, boolean loads) throws CommandSyntaxException {
        return start(ctx, rounds, loads, false);
    }

    private static int start(CommandContext<CommandSourceStack> ctx, int rounds, boolean loads, boolean scale) throws CommandSyntaxException {
        return start(ctx, rounds, loads, scale, false);
    }

    private static int start(CommandContext<CommandSourceStack> ctx, int rounds, boolean loads, boolean scale, boolean chunks)
        throws CommandSyntaxException {
        return start(ctx, rounds, loads, scale, chunks, false);
    }

    private static int start(CommandContext<CommandSourceStack> ctx, int rounds, boolean loads, boolean scale, boolean chunks,
        boolean adaptive) throws CommandSyntaxException {
        return start(ctx, rounds, loads, scale, chunks, adaptive, false);
    }

    private static int start(CommandContext<CommandSourceStack> ctx, int rounds, boolean loads, boolean scale, boolean chunks,
        boolean adaptive, boolean late) throws CommandSyntaxException {
        return start(ctx, rounds, loads, scale, chunks, adaptive, late, false, false);
    }

    /** (0.22.x) Site of the Railgun suite's column, blocks ahead and to the right: it reaches 400 blocks ahead. */
    private static final double[] RAILGUN_SITE = {200, 0};

    private static int start(CommandContext<CommandSourceStack> ctx, int rounds, boolean loads, boolean scale, boolean chunks,
        boolean adaptive, boolean late, boolean railgun, boolean load) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String name = StringArgumentType.getString(ctx, "name").replaceAll("[^A-Za-z0-9_.-]", "_");
        if (session != null) return fail(source, "running", "A benchmark is already running (%s). /autobenchmark stop ends it.", session.name);
        if (TerrainWorks.busy()) return fail(source, "busy", "Terrain edits are still writing; wait for them to finish.");
        var rules = ServerConfig.terrain();
        ServerLevel level = player.serverLevel();
        if (!rules.enabled() || !rules.allows(level.dimension().location().toString()))
            return fail(source, "terrain", "Terrain edits are off here (terrainEnabled / terrainDimensions); the benchmark needs them.");
        if (rules.undoMinutes() <= 0 || rules.undoEdits() < SITES.length)
            return fail(source, "undo", "The benchmark undoes its craters: it needs terrainUndoMinutes > 0 and terrainUndoEdits >= %s.", SITES.length);
        float yaw = player.getYRot();
        Vec3 forward = new Vec3(-Math.sin(Math.toRadians(yaw)), 0, Math.cos(Math.toRadians(yaw)));
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        Vec3 feet = player.position();
        Vec3[] sites = new Vec3[SITES.length];
        for (int i = 0; i < SITES.length; i++) sites[i] = site(level, feet, forward, right, SITES[i], 8);
        Vec3 crater = site(level, feet, forward, right, CRATER_SITE, 0);
        for (Vec3 s : sites) if (s == null) return fail(source, "far", "Bench sites up to 140 blocks ahead are not loaded: raise the view distance or turn toward open ground.");
        if (crater == null) return fail(source, "far", "Bench sites up to 140 blocks ahead are not loaded: raise the view distance or turn toward open ground.");
        Vec3[] scaleSites = new Vec3[0];
        Vec3 column = null;
        if (railgun) {
            // Only the center must be loaded: the column reaches past view distance on purpose (see "load").
            column = site(level, feet, forward, right, RAILGUN_SITE, 0);
            if (column == null)
                return fail(source, "farrailgun", "The Railgun suite's column is centered 200 blocks ahead and that ground is not loaded: raise the view distance or turn toward open ground.");
        } else if (scale) {
            scaleSites = new Vec3[SCALE_SITES.length];
            for (int i = 0; i < SCALE_SITES.length; i++) {
                scaleSites[i] = site(level, feet, forward, right, SCALE_SITES[i], 0);
                double[] far = {SCALE_SITES[i][0] + SCALE_REACH, SCALE_SITES[i][1]};
                if (scaleSites[i] == null || site(level, feet, forward, right, far, 0) == null)
                    return fail(source, "farscale", "The scale suite reaches about 330 blocks ahead and that ground is not loaded: raise the view distance to 21 or turn toward open ground.");
            }
            // The column is centered: its origin sits 64 blocks down so the top meets the surface; the block's 48.
            column = site(level, feet, forward, right, SCALE_COLUMN_SITE, 0);
            double[] far = {SCALE_COLUMN_SITE[0] + SCALE_REACH, SCALE_COLUMN_SITE[1]};
            if (column == null || site(level, feet, forward, right, far, 0) == null)
                return fail(source, "farscale", "The scale suite reaches about 330 blocks ahead and that ground is not loaded: raise the view distance to 21 or turn toward open ground.");
        }
        Vec3 arena = feet.subtract(forward.scale(ARENA_BACK)).add(0, ARENA_UP, 0);
        // Set before the session so its header names the delivery; benchProbe(null) gives it back to the config.
        TerrainWorks.benchChunkPackets(chunks);
        TerrainWorks.benchMillisPerTick(adaptive ? ADAPTIVE_MILLIS : null);
        TerrainWorks.benchCommitWhenReady(late ? Boolean.TRUE : null);
        TerrainWorks.benchLoadChunks(railgun ? Boolean.valueOf(load) : null);
        // The column covers about 650 chunks: keep all of them (and the far ones being loaded) for the run.
        TerrainWorks.benchChunkTickets(railgun ? 2048 : 0);
        session = new Session(name, player, level, rounds, sites, crater, yaw, loads, arena, scale, scaleSites, column, railgun);
        FrameLog.requestInfo();
        TerrainWorks.benchProbe(session::report);
        TerrainWorks.benchMaxVolume(railgun ? BenchPlan.RAILGUN_MAX_VOLUME : scale ? BenchPlan.SCALE_MAX_VOLUME : BenchPlan.MAX_VOLUME);
        if (scale) source.sendSuccess(() -> Component.translatableWithFallback(PREFIX + "startscale",
            "Benchmark %s (scale): %s steps. Edits of 0.4 to 3.1 million blocks open 50 to 330 blocks ahead and are undone after each step; expect long stalls, that is what it measures. Stay still and keep the game unpaused; use a copy of the world.",
            name, session.steps.size()).withStyle(ChatFormatting.GOLD), true);
        else source.sendSuccess(() -> Component.translatableWithFallback(PREFIX + "start",
            "Benchmark %s: %s steps, about %s minutes. Craters open about 70 to 140 blocks ahead and are undone after each step; the load steps build a closed pen in the air about 90 blocks behind you and remove it after. Stay still and keep the game unpaused; use a copy of the world.",
            name, session.steps.size(), Math.max(1, session.steps.size() * 7 / 60)).withStyle(ChatFormatting.GOLD), true);
        return 1;
    }

    /** Surface point at a bench site, {@code depth} blocks down; null when its chunk is not loaded. */
    private static Vec3 site(ServerLevel level, Vec3 feet, Vec3 forward, Vec3 right, double[] at, int depth) {
        Vec3 p = feet.add(forward.scale(at[0])).add(right.scale(at[1]));
        BlockPos pos = BlockPos.containing(p);
        if (!level.isLoaded(pos)) return null;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
        return new Vec3(pos.getX() + .5, y - depth, pos.getZ() + .5);
    }

    private static int stop(CommandSourceStack source) {
        if (session == null) return fail(source, "none", "No benchmark is running.");
        if (session.aborting) return fail(source, "stopping", "The benchmark is already stopping: it waits for running edits, then undoes them.");
        session.abort("stopped by /autobenchmark stop");
        return 1;
    }

    private static int fail(CommandSourceStack source, String key, String fallback, Object... args) {
        source.sendFailure(Component.translatableWithFallback(PREFIX + key, fallback, args));
        return 0;
    }

    // ------------------------------------------------------------------------------------------------ ticks

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void tickStart(ServerTickEvent.Pre event) {
        if (session != null) tickStart = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tickEnd(ServerTickEvent.Post event) {
        Session s = session;
        if (s == null) return;
        long spent = System.nanoTime() - tickStart;
        try {
            s.tick(event.getServer(), spent);
        } catch (RuntimeException failure) {
            LOGGER.error("Autobenchmark failed", failure);
            if (session != s) return;                       // failed while finishing: already cleaned up
            try {
                if (s.aborting) s.finish();                 // a second failure while stopping: report what there is
                else s.abort("error: " + failure);
            } catch (RuntimeException again) {
                LOGGER.error("Autobenchmark could not stop cleanly", again);
                s.clearArena();                             // never throws
                TerrainWorks.benchMode(null);
                TerrainWorks.benchProbe(null);
                FrameLog.stop();
                session = null;
            }
        }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        if (session != null) {
            TerrainWorks.benchMode(null);
            TerrainWorks.benchProbe(null);
            FrameLog.stop();
            session.clearArena();
            session = null;
        }
    }

    // ------------------------------------------------------------------------------------------------ session

    static final class Session {
        final String name;
        final java.util.UUID playerId;
        ServerPlayer player;
        boolean aborting;
        final ServerLevel level;
        final int rounds;
        final Vec3[] sites;
        final Vec3 crater;
        final float yaw;
        final List<Step> steps;
        final List<BenchReport.StepResult> results = new ArrayList<>();
        final List<String> problems = new ArrayList<>();
        final List<String> header;
        final LocalDateTime started = LocalDateTime.now();
        int index = -1;
        Phase phase = Phase.SETTLE;
        int phaseTicks = SETTLE_TICKS;   // first step starts after a short settle
        int expected;
        final List<Effects.Handle> handles = new ArrayList<>();
        final List<TerrainWorks.BenchRun> reports = new ArrayList<>();
        final List<Long> ticks = new ArrayList<>();
        final Map<Long, Long> tickByCount = new HashMap<>();
        long[] frames = new long[0];
        FrameLog.Work clientWork = FrameLog.Work.none();
        long gcStart;
        boolean sampling;
        String note = "";
        int switchCount = -1, switchOk;

        final Vec3 arenaCenter;
        final boolean scale;
        /** (0.22.x) The Railgun suite. */
        final boolean railgun;
        final Vec3[] scaleSites;
        final Vec3 column;
        LoadArena arena;

        Session(String name, ServerPlayer player, ServerLevel level, int rounds, Vec3[] sites, Vec3 crater, float yaw,
                boolean loads, Vec3 arenaCenter, boolean scale, Vec3[] scaleSites, Vec3 column, boolean railgun) {
            this.name = name; this.player = player; this.playerId = player.getUUID(); this.level = level; this.rounds = rounds; this.sites = sites;
            this.crater = crater; this.yaw = yaw; this.arenaCenter = arenaCenter;
            this.scale = scale; this.scaleSites = scaleSites; this.column = column; this.railgun = railgun;
            this.steps = railgun ? BenchPlan.railgunPlan(rounds) : scale ? BenchPlan.scalePlan(rounds) : BenchPlan.plan(rounds, loads);
            this.header = header(level.getServer(), scale, railgun);
        }

        Step step() { return steps.get(index); }

        /** (0.22.x) A Railgun shot takes minutes on a slow machine: five times the usual limits. */
        int stepTimeout() { return railgun ? STEP_TIMEOUT * 5 : STEP_TIMEOUT; }

        int undoTimeout() { return railgun ? UNDO_TIMEOUT * 5 : UNDO_TIMEOUT; }

        void report(TerrainWorks.BenchRun run) {
            if (run.effect().startsWith(BenchEffects.NAMESPACE + ":")) reports.add(run);
        }

        void tick(MinecraftServer server, long spent) {
            ServerPlayer now = server.getPlayerList().getPlayer(playerId);
            if (now != null) player = now;                  // the same player after a respawn
            else if (!aborting) {
                abort("the player left");
                return;
            }
            if (sampling) {
                ticks.add(spent);
                tickByCount.put((long) server.getTickCount(), spent);
            }
            phaseTicks++;
            switch (phase) {
                case START -> begin();
                case RUN -> {
                    if (done()) next(Phase.TAIL);
                    else if (phaseTicks > stepTimeout() && note.isEmpty()) {
                        // Stop the effects: plans not committed are dropped, running commits finish and still report.
                        note = "timeout";
                        problems.add(label() + ": timeout after " + stepTimeout() + " ticks");
                        for (Effects.Handle h : handles) h.stop();
                    }
                    if (!note.isEmpty() && !TerrainWorks.busy()) next(Phase.TAIL);
                }
                case TAIL -> { if (phaseTicks >= TAIL_TICKS) finishMeasure(); }
                case CHECK -> check();
                case UNDO -> {
                    if (!TerrainWorks.busy()) next(Phase.SETTLE);
                    else if (phaseTicks > undoTimeout()) {
                        problems.add(label() + ": undo still writing after " + undoTimeout() + " ticks");
                        next(Phase.SETTLE);
                    }
                }
                case ABORT -> {
                    // Running commits finish after their effect stops: wait for them, then undo everything reported.
                    if (TerrainWorks.busy() && phaseTicks <= undoTimeout()) return;
                    undoReported();
                    next(Phase.ABORT_UNDO);
                }
                case ABORT_UNDO -> {
                    if (TerrainWorks.busy() && phaseTicks <= undoTimeout()) return;
                    if (TerrainWorks.busy()) problems.add("undo still writing after " + undoTimeout() + " ticks");
                    finish();
                }
                case SETTLE -> {
                    if (phaseTicks < SETTLE_TICKS) return;
                    if (index + 1 >= steps.size()) finish();
                    else {
                        index++;
                        next(Phase.START);
                    }
                }
            }
        }

        private void next(Phase p) {
            phase = p;
            phaseTicks = 0;
        }

        String label() { return step().id() + " " + modeLetter(step()) + " " + step().round(); }

        private static String modeLetter(Step step) { return step.mode() == null ? "-" : BenchReport.mode(step.mode().name()); }

        /** Starts the step's load and the measurement. */
        private void begin() {
            Step step = step();
            if (session != this) return;
            if (!step.measured()) {
                // Builds or takes down a load between measurements; nothing of it is reported as a step.
                int wait = 0;
                if (step.kind() == Kind.LOAD_SETUP) {
                    clearArena();
                    arena = LoadArena.at(level, step.load(), arenaCenter);
                    player.displayClientMessage(Component.literal("autobenchmark " + name + ": building " + step.id()
                        + " (" + (index + 1) + "/" + steps.size() + ")").withStyle(ChatFormatting.GRAY), true);
                    String why = arena.build();
                    if (why != null) {
                        problems.add(why);
                        arena = null;
                    } else {
                        wait = LOAD_SETTLE_TICKS;
                        LOGGER.info("Autobenchmark load {} built at {} in {} (taken down at the end of the run)",
                            step.id(), arena.min().toShortString(), level.dimension().location());
                    }
                } else clearArena();
                next(Phase.SETTLE);
                phaseTicks = SETTLE_TICKS - wait;
                return;
            }
            if (step.load() != null && arena == null) {           // its load could not be built: skip, said once
                next(Phase.SETTLE);
                phaseTicks = SETTLE_TICKS;
                return;
            }
            if (step.mode() != null) TerrainWorks.benchMode(step.mode());
            handles.clear();
            if (!reports.isEmpty()) {
                problems.add(label() + ": " + reports.size() + " late edits of the previous step, undone before it");
                undoReported();
            }
            ticks.clear();
            tickByCount.clear();
            note = "";
            expected = 0;
            gcStart = gcMillis();
            player.displayClientMessage(Component.literal("autobenchmark " + name + ": " + label() + " ("
                + (index + 1) + "/" + steps.size() + ")").withStyle(ChatFormatting.GRAY), true);
            FrameLog.start();
            sampling = true;
            switch (step.kind()) {
                case IDLE, LOAD_SETUP, LOAD_CLEAR -> {}
                case ONE -> free(BenchEffects.SPHERE, sites[0]);
                case FOUR -> { for (int i = 0; i < 4; i++) free(BenchEffects.SPHERE, sites[i]); }
                case ANCHORED -> anchored(BenchEffects.SPHERE, sites[0]);
                case CRATER -> free(BenchEffects.CRATER, crater);
                case ANCHORED_CRATER -> anchored(BenchEffects.CRATER, crater);
                case SCALE_ONE -> free(BenchEffects.HYPERION, scaleSites[0]);
                case SCALE_FOUR -> { for (Vec3 at : scaleSites) free(BenchEffects.HYPERION, at); }
                case SCALE_COLUMN -> free(BenchEffects.COLUMN, column.subtract(0, 64, 0));
                case SCALE_BLOCK -> free(BenchEffects.BLOCK, column.subtract(0, 48, 0));
                // The column's origin at the world's middle height: it covers the whole build height.
                case RAILGUN -> free(BenchEffects.RAILGUN, new Vec3(column.x, level.getMinBuildHeight() + level.getHeight() / 2.0, column.z));
                case SWITCH -> {
                    // Four plans queued in VANILLA, switch to CPU_MULTI, four more, back to VANILLA: none may be lost.
                    for (int i = 0; i < 4; i++) free(BenchEffects.SPHERE, sites[i]);
                    TerrainWorks.benchMode(ComputeMode.CPU_MULTI);
                    for (int i = 4; i < 8; i++) free(BenchEffects.SPHERE, sites[i]);
                    TerrainWorks.benchMode(ComputeMode.VANILLA);
                    switchCount = expected;
                }
                case EFFECTS -> {
                    Vec3 eye = player.getEyePosition();
                    double base = Math.toRadians(yaw + 90);
                    for (int i = 0; i < 16; i++) {
                        double angle = base + (i / 15.0 - .5) * Math.PI / 2;
                        Vec3 at = eye.add(Math.cos(angle) * 14, 0, Math.sin(angle) * 14);
                        Effects.start(FX.get(i % FX.size()), level, at).ifPresent(handles::add);
                    }
                }
            }
            next(Phase.RUN);
        }

        private void free(ResourceLocation effect, Vec3 at) {
            Optional<Effects.Handle> handle = Effects.start(effect, player, at, yaw, 0);
            handle.ifPresentOrElse(h -> { handles.add(h); expected++; },
                () -> problems.add(label() + ": the effect did not start (instance limit?)"));
        }

        private void anchored(ResourceLocation effect, Vec3 at) {
            Optional<Effects.Handle> handle = Effects.follow(effect, player, at.subtract(player.position()));
            handle.ifPresentOrElse(h -> { handles.add(h); expected++; },
                () -> problems.add(label() + ": the anchored effect did not start (instance limit?)"));
        }

        private boolean done() {
            Step step = step();
            if (step.kind() == Kind.IDLE) return phaseTicks >= IDLE_TICKS;
            if (step.kind() == Kind.EFFECTS) {
                if (phaseTicks < FX_TICKS) return false;
                for (Effects.Handle h : handles) h.stop();
                return true;
            }
            if (reports.size() < expected || TerrainWorks.busy()) return false;
            for (Effects.Handle h : handles) if (h.alive()) return false;
            return true;
        }

        private void finishMeasure() {
            sampling = false;
            frames = FrameLog.stop();
            clientWork = FrameLog.work();
            next(Phase.CHECK);
        }

        /** Outside the measurement: compare every plan with a sequential plan of the same request, keep the step. */
        private void check() {
            Step step = step();
            List<BenchReport.RunRow> rows = new ArrayList<>();
            int okSwitch = 0;
            for (TerrainWorks.BenchRun run : reports) {
                String digest = "-";
                if (run.plan() != null && run.request() != null) {
                    try {
                        digest = PlanDigest.of(TerrainPlanner.plan(run.request())) == PlanDigest.of(run.plan()) ? "ok" : "DIFF";
                    } catch (RuntimeException failure) {
                        digest = "error";
                    }
                }
                if ("DIFF".equals(digest)) problems.add(label() + ": plan of " + run.effect() + " differs from the sequential plan");
                if (run.refusal() != null) problems.add(label() + ": " + run.effect() + " refused (" + run.refusal() + ")");
                if (run.refusal() == null && "ok".equals(digest)) okSwitch++;
                Long markerTick = run.markerTick() < 0 ? null : tickByCount.get(run.markerTick());
                String shortName = run.effect().substring(run.effect().indexOf(':') + 1);
                rows.add(new BenchReport.RunRow(shortName, run.anchored(), BenchReport.mode(run.mode()), run.refusal(),
                    run.planned(), run.written(), run.markerWaitMs(), markerTick == null ? 0 : markerTick / 1e6,
                    run.guardMs(), run.guardRulesMs(), run.guardListenersMs(), run.guardMatchMs(), run.commitMs(),
                    run.commitTicks(), digest));
            }
            if (step.kind() == Kind.SWITCH) {
                switchOk = okSwitch;
                if (reports.size() < switchCount) problems.add("T5: " + (switchCount - reports.size()) + " of " + switchCount + " edits never finished across the mode switch");
            }
            if (reports.size() < expected && note.isEmpty()) note = (expected - reports.size()) + " edits never reported";
            long[] t = ticks.stream().mapToLong(Long::longValue).toArray();
            results.add(new BenchReport.StepResult(step.id(), step.id(), modeLetter(step), step.round(), t, frames,
                gcMillis() - gcStart, rows, note, clientWork));
            undoReported();
            next(Phase.UNDO);
        }

        /** Undoes exactly the snapshots of the reports held, then forgets them. */
        private void undoReported() {
            for (TerrainWorks.BenchRun run : reports) {
                if (run.snapshot() >= 0) {
                    if (TerrainWorks.undo(level.getServer(), run.snapshot()) == null)
                        problems.add("snapshot #" + run.snapshot() + " of " + run.effect() + " could not be undone");
                } else if (run.written() > 0)
                    problems.add(run.written() + " blocks of " + run.effect() + " written without an undo snapshot");
            }
            reports.clear();
        }

        /**
         * Stops the run: effects end now, the probe stays until running commits have reported so their snapshots are
         * undone too, then the partial report is written. The world keeps an edit only when the game closes first.
         */
        void abort(String why) {
            if (aborting) return;
            aborting = true;
            problems.add("aborted: " + why);
            sampling = false;
            FrameLog.stop();
            for (Effects.Handle h : handles) h.stop();
            next(Phase.ABORT);
        }

        /** Takes down the load arena if one stands; never throws. */
        void clearArena() {
            if (arena == null) return;
            try {
                arena.clear();
            } catch (RuntimeException failure) {
                LOGGER.warn("Autobenchmark load arena not cleared: {}", failure.toString());
                problems.add("load arena at " + arena.min().toShortString() + " not cleared: " + failure);
            }
            arena = null;
        }

        void finish() {
            clearArena();
            TerrainWorks.benchMode(null);
            TerrainWorks.benchProbe(null);
            session = null;
            List<String> checks = checks();
            String client = FrameLog.info();
            List<String> head = new ArrayList<>();
            for (String line : header)
                head.add(line.startsWith("#client ") ? "#client " + (client.isEmpty() ? "none in this JVM (frames not measured)" : client) : line);
            List<String> block = BenchReport.compact(name, head, results, checks);
            Path file = write(block);
            String text = String.join("\n", block);
            List<String> summary = BenchReport.summary(results);
            for (String line : summary) player.sendSystemMessage(Component.literal(line).withStyle(ChatFormatting.AQUA));
            for (String line : checks) player.sendSystemMessage(Component.literal(line).withStyle(problems.isEmpty() ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
            MutableComponent copy = Component.translatableWithFallback(PREFIX + "copy", "[Copy the result]")
                .withStyle(style -> style.withColor(ChatFormatting.GOLD).withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, text))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        Component.translatableWithFallback(PREFIX + "copy.hover", "Copies the whole block to paste in the chat with Claude"))));
            player.sendSystemMessage(Component.translatableWithFallback(PREFIX + "done", "Benchmark %s finished. ", name).append(copy));
            if (file != null)
                player.sendSystemMessage(Component.translatableWithFallback(PREFIX + "file", "Full report: %s",
                    file.toAbsolutePath().toString()).withStyle(ChatFormatting.GRAY));
        }

        private List<String> checks() {
            List<String> out = new ArrayList<>();
            int ok = 0, total = 0;
            for (var r : results) for (var row : r.runs()) {
                if (row.digest().equals("-")) continue;
                total++;
                if (row.digest().equals("ok")) ok++;
            }
            out.add(String.format(Locale.ROOT, "#checks plans equal to sequential %d/%d · mode switch %s · problems %d",
                ok, total, switchCount < 0 ? "not run" : switchOk + "/" + switchCount + " ok", problems.size()));
            for (int i = 0; i < Math.min(problems.size(), 12); i++) out.add("#problem " + problems.get(i));
            if (problems.size() > 12) out.add("#problem ... " + (problems.size() - 12) + " more in the file");
            return out;
        }

        private Path write(List<String> block) {
            Path dir = FMLPaths.GAMEDIR.get().resolve("calamidade_bench");
            Path file = dir.resolve("autobench-" + name + "-" + started.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".txt");
            List<String> lines = new ArrayList<>(block);
            lines.add("");
            lines.add("# Steps: " + legend(scale, railgun));
            lines.add("# All problems:");
            for (String p : problems) lines.add("#   " + p);
            lines.addAll(BenchReport.detail(results));
            lines.add("");
            lines.add("# Terrain stats at the end");
            lines.addAll(TerrainWorks.stats(level.getServer()));
            try {
                Files.createDirectories(dir);
                Files.write(file, lines, StandardCharsets.UTF_8);
                return file;
            } catch (IOException failure) {
                LOGGER.warn("Autobenchmark report not written: {}", failure.toString());
                player.sendSystemMessage(Component.literal("autobenchmark: " + failure.getMessage()).withStyle(ChatFormatting.RED));
                return null;
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ header

    static long gcMillis() {
        long sum = 0;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) sum += Math.max(0, gc.getCollectionTime());
        return sum;
    }

    private static String version(String mod) {
        return ModList.get().getModContainerById(mod).map(c -> c.getModInfo().getVersion().toString()).orElse("?");
    }

    private static List<String> header(MinecraftServer server, boolean scale, boolean railgun) {
        List<String> out = new ArrayList<>();
        Runtime rt = Runtime.getRuntime();
        out.add(String.format(Locale.ROOT, "#build %s · mod %s · mc %s · neoforge %s · date %s", CalamidadeAwakening.BUILD,
            version(CalamidadeAwakening.ID), version("minecraft"), version("neoforge"),
            LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME).substring(0, 16)));
        List<String> gcs = new ArrayList<>();
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) gcs.add(gc.getName());
        List<String> flags = new ArrayList<>();
        for (String arg : ManagementFactory.getRuntimeMXBean().getInputArguments())
            if (arg.startsWith("-Xm") || arg.startsWith("-Xs") || arg.startsWith("-XX:")) flags.add(arg);
        out.add(String.format(Locale.ROOT, "#host cpu \"%s\" · threads %d · heap.max %d MB · java %s %s · os %s %s %s · gc %s · flags %s",
            cpuName(), rt.availableProcessors(), rt.maxMemory() >> 20, System.getProperty("java.version"),
            System.getProperty("java.vendor"), System.getProperty("os.name"), System.getProperty("os.version"),
            System.getProperty("os.arch"), String.join("+", gcs), flags.isEmpty() ? "-" : String.join(" ", flags)));
        out.add(String.format(Locale.ROOT, "#server %s · players %d · view %d · simulation %d",
            server.isDedicatedServer() ? "dedicated" : "integrated", server.getPlayerList().getPlayerCount(),
            server.getPlayerList().getViewDistance(), server.getPlayerList().getSimulationDistance()));
        String client = FrameLog.info();
        out.add("#client " + (client.isEmpty() ? "none in this JVM (frames not measured)" : client));
        var t = ServerConfig.terrain();
        int millis = TerrainWorks.millisPerTick();
        out.add(String.format(Locale.ROOT, "#cfg config.mode %s · config.workers %d · planner workers V %d C %d · blocksPerTick %d%s · maxVolume %d (bench %d) · explosionEvent %s · send %s · %s",
            ServerConfig.computeMode(), ServerConfig.computeWorkers(), TerrainWorks.plannerWorkers(ComputeMode.VANILLA),
            TerrainWorks.plannerWorkers(ComputeMode.CPU_MULTI), t.blocksPerTick(),
            millis > 0 ? String.format(Locale.ROOT, " (adaptive %d ms, up to x16)", millis) : "", t.maxVolume(), Math.max(t.maxVolume(), railgun ? BenchPlan.RAILGUN_MAX_VOLUME : scale ? BenchPlan.SCALE_MAX_VOLUME : BenchPlan.MAX_VOLUME), t.explosionEvent(),
            TerrainWorks.chunkPackets() ? "CHUNKS" : "SECTIONS", TerrainWorks.spawnShortcutState(server))
            + (TerrainWorks.commitWhenReady() ? " · commits start when ready (no wait at the marker)" : "")
            + (TerrainWorks.loadChunks() ? " · loads unloaded chunks" : ""));
        out.add("#steps " + legend(scale, railgun) + " · round 0 = warm-up, left out of the summary · ABBA order");
        return out;
    }

    /** Processor name through OSHI (shipped with Minecraft) by reflection, else what the OS environment says. */
    static String cpuName() {
        try {
            Object info = Class.forName("oshi.SystemInfo").getConstructor().newInstance();
            Object hardware = info.getClass().getMethod("getHardware").invoke(info);
            Object processor = hardware.getClass().getMethod("getProcessor").invoke(hardware);
            Object id = processor.getClass().getMethod("getProcessorIdentifier").invoke(processor);
            Object name = id.getClass().getMethod("getName").invoke(id);
            if (name != null && !name.toString().isBlank()) return name.toString().trim();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // fall through
        }
        String env = System.getenv("PROCESSOR_IDENTIFIER");
        return env == null ? "unknown" : env;
    }
}
