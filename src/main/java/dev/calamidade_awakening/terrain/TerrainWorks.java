package dev.calamidade_awakening.terrain;

import dev.calamidade_awakening.net.Net;
import com.mojang.logging.LogUtils;
import dev.calamidade_awakening.CalamidadeAwakening;
import dev.calamidade_awakening.api.TerrainPlan;
import dev.calamidade_awakening.api.TerrainPlanner;
import dev.calamidade_awakening.api.VisualKind;
import dev.calamidade_awakening.api.v1.EffectSource;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.TerrainEdit;
import dev.calamidade_awakening.api.v1.TerrainEditEvent;
import dev.calamidade_awakening.config.ServerConfig;
import dev.calamidade_awakening.net.StageEvent;
import dev.calamidade_awakening.net.StageNetwork;
import dev.calamidade_awakening.net.TerrainProgressSync;
import dev.calamidade_awakening.net.TerrainSync;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import dev.calamidade_awakening.compute.ComputeEngine;
import dev.calamidade_awakening.compute.ComputeLane;
import dev.calamidade_awakening.compute.ComputeMode;

/**
 * Server side of the Terrain API (0.11.0). For every instance of an effect with {@link Effects#terrain terrain edits}:
 * at the start, the safety rules (server config, dimensions, {@code mobGriefing}) and the plan on a worker thread (pure,
 * no world reads); when the plan is ready, the volume check and one {@link TerrainEditEvent}; at the commit marker (an
 * engine cue), a {@link TerrainJob.Commit} that writes {@code terrainBlocksPerTick} blocks per tick, shared by every
 * running job, starting in the marker's tick. Committed edits keep a {@link TerrainSnapshot} for
 * {@code terrainUndoMinutes}. Clients learn the state through {@link TerrainSync} (once per change and on arrival).
 */
@EventBusSubscriber(modid = CalamidadeAwakening.ID)
public final class TerrainWorks {
    private static final Logger LOGGER = LogUtils.getLogger();
    /**
     * 0.21.x: the planner pool is a lane of the Calamidade Compute Engine. In VANILLA (the default) it is the same pool
     * as before: {@code max(1, min(2, cpus - 2))} daemon threads named "Calamidade terrain planner", unbounded queue.
     */
    static final ComputeLane.Spec PLANNER = new ComputeLane.Spec("terrain planner", "Calamidade terrain planner",
        Math.max(1, Math.min(2, Runtime.getRuntime().availableProcessors() - 2)));
    private static final Map<Long, Instance> INSTANCES = new HashMap<>();
    private static final List<TerrainJob> JOBS = new ArrayList<>();
    /** 0.21.x: runs a full CPU_MULTI queue refused, offered again in arrival order as the queue frees up. */
    private static final List<Run> DEFERRED = new ArrayList<>();
    /** (0.16.6) Runs waiting for an overlapping commit to finish, in arrival order. */
    private static final List<Run> QUEUED = new ArrayList<>();
    /** (0.16.6) Ticks after which a protection check made before the marker is run again at the commit. */
    static final int STALE_GUARD_TICKS = 100;
    /** (0.16.6) Lag change (ticks) that makes the server correct the clients' job clock, and the least gap between corrections. */
    static final int LAG_STEP = 10, LAG_GAP = 20;
    private static int overlapWaits, revalidations, cancels;
    private static long nextJobId = 1;
    /** (0.16.6) Diagnostics of the last finished commit (see {@link #stats}). */
    private static List<String> lastStats = List.of();
    private static final Deque<TerrainSnapshot> HISTORY = new ArrayDeque<>();
    private static final Set<String> UNKNOWN = new HashSet<>();
    private static final int[] REFUSED = new int[Reason.values().length];
    private static int nextSnapshot = 1;
    private static int commits, undos;
    private static long blocksWritten;
    /** Last committed edit, for /calamidade terrain list and the in-game test: blocks, ticks, server-thread ms. */
    private static String lastReport = "";
    /** 0.21.x: mode forced by the in-game benchmark ({@code /autobenchmark}); null = the config's mode. */
    private static volatile ComputeMode benchMode;
    /** 0.21.x: receives one {@link BenchRun} per finished or refused edit while the in-game benchmark runs; else null. */
    private static volatile java.util.function.Consumer<BenchRun> benchProbe;
    /** 0.21.x: volume limit while the in-game benchmark runs (0 = the config's); never below the config. */
    private static volatile int benchMaxVolume;
    /** (0.22.x) The benchmark's choice of how edits reach clients; null follows the config. */
    private static volatile Boolean benchChunkPackets;
    /** (0.22.x) The benchmark's choice of commits that start when ready (null: the config's). */
    private static volatile Boolean benchCommitWhenReady;
    /** (0.22.x) The benchmark's choice of loading the chunks an edit reaches (null: the config's). */
    private static volatile Boolean benchLoadChunks;
    /** (0.22.x) The benchmark's chunk ticket cap when above the config's (0: the config's). */
    private static volatile int benchChunkTickets;
    /** (0.22.x) Commits that reached their marker before their plan or check was done and started later. */
    static long lateCommits;
    /** (0.22.x) The benchmark's adaptive budget in milliseconds per tick (null: the config's). */
    private static volatile Integer benchMillisPerTick;
    /** (0.22.x) Adaptive budget: nanoseconds per budget unit and terrain nanoseconds per tick, both averaged. */
    private static double nanosPerUnit, terrainNanos;
    /** (0.22.x) Budget of the last tick and the largest one so far (diagnostics). */
    static int lastBudget, maxBudget;

    /**
     * 0.21.x: what the in-game benchmark learns about one edit. {@code snapshot} is the undo id (-1 when no snapshot
     * was kept); {@code request} and {@code plan} let it compare the plan with a sequential one after its measurement.
     */
    public record BenchRun(String effect, int index, boolean anchored, String mode, String refusal, int planned, int written,
                           long markerTick, double markerWaitMs, double guardMs, double guardRulesMs,
                           double guardListenersMs, double guardMatchMs, double commitMs, int commitTicks, int snapshot,
                           TerrainPlanner.Request request, TerrainPlan plan) {}

    /** Why an edit did not run. */
    public enum Reason {
        /** {@code terrainEnabled = false}. */
        DISABLED,
        /** Dimension not in {@code terrainDimensions}. */
        DIMENSION,
        /** Mob source with the {@code mobGriefing} game rule off. */
        MOB_GRIEFING,
        /** Cancelled by a {@link TerrainEditEvent} listener. */
        EVENT,
        /** Planned volume above {@code terrainMaxVolume}. */
        VOLUME,
        /** Structure template missing or larger than {@code terrainMaxStructure}. */
        STRUCTURE,
        /** Plan failed (shape too large to scan). */
        ERROR,
        /** (0.11.1) Cancelled by an {@code ExplosionEvent.Start} listener (protection mods). */
        EXPLOSION,
        /** (0.11.1) Player source that may not build (adventure, spectator). */
        PERMISSION,
        /** (0.11.1) Every position left out by the protection checks (border, spawn, explosion listeners). */
        PROTECTED,
        /** (0.16.6) Cancelled through {@code TerrainJobs.cancel} before its commit started. */
        CANCELLED
    }

    enum State { WAITING, PLANNING, GUARDING, READY, QUEUED, COMMITTING, DONE, REFUSED }

    private TerrainWorks() {}

    static final class Instance {
        final ServerLevel level;
        final VisualKind kind;
        final StageEvent event;
        final Entity anchor;
        final EffectSource source;
        final Run[] runs;

        Instance(ServerLevel level, VisualKind kind, StageEvent event, Entity anchor, EffectSource source) {
            this.level = level; this.kind = kind; this.event = event; this.anchor = anchor; this.source = source;
            this.runs = new Run[kind.terrain().size()];
        }
    }

    /** One edit of one instance. */
    static final class Run {
        final Instance instance;
        final int index;
        final TerrainEdit edit;
        State state = State.WAITING;
        Reason reason;
        CompletableFuture<TerrainPlan> future;
        /** 0.21.x: the engine's ticket of {@link #future} (null for plans made on the server thread) and its request. */
        ComputeLane.Ticket<TerrainPlan> ticket;
        TerrainPlanner.Request request;
        TerrainPlan plan;
        Vec3 origin;
        float yaw, pitch;
        long commitTick;
        Structure structure;
        TerrainSync structureSync;
        /** Plan entries the protection checks allow (null = all), and how many each layer left out (0.11.1). */
        java.util.BitSet allowed;
        int guardedRules, guardedListeners;
        /** Server-thread time of the protection checks (when the plan was ready), for the report. */
        long guardNanos;
        /** 0.21.x: the same time by phase: rules and block reads, explosion listeners, matching of the kept positions. */
        long guardRulesNanos, guardListenersNanos, guardMatchNanos;
        /** (0.16.6) Server tick of the last protection check, the running commit, the last progress packet and lag sent. */
        long guardTick;
        /** 0.22.x: the protection check under way over several ticks (state GUARDING), or null. */
        TerrainGuard.Pass guardPass;
        /** 0.22.x: the marker came while the plan or check was still under way; the commit starts once both are done. */
        boolean markerPassed;
        /** 0.22.x: server tick at which the commit started. */
        long startTick = -1;
        /** 0.22.x: ticks the check took when sliced (0 = done in one go), and the longest of its slices. */
        int guardSlices;
        long guardSliceMaxNanos;
        /** 0.21.x: server tick of the commit marker, time the server thread waited there for the plan, lane mode then. */
        long markerTick = -1;
        long markerWaitNanos;
        ComputeMode markerMode;
        TerrainJob.Commit job;
        TerrainProgressSync progress;
        long progressTick = Long.MIN_VALUE;
        int sentLag;

        Run(Instance instance, int index, TerrainEdit edit) { this.instance = instance; this.index = index; this.edit = edit; }

        String label() { return instance.kind.networkKey() + "#" + index; }
    }

    /** A loaded structure template turned for the instance: rotated palette, template blocks and block entity data. */
    record Structure(int sizeX, int sizeY, int sizeZ, int rotation, BlockState[] palette, TerrainPlanner.Blocks blocks,
                     Map<Integer, CompoundTag> data) {}

    // ------------------------------------------------------------------------------------------------ lifecycle

    /** An instance started (server thread, before its first dispatch). */
    public static void started(ServerLevel level, VisualKind kind, StageEvent event, Entity anchor, EffectSource source) {
        if (kind.terrain().isEmpty()) return;
        Instance instance = new Instance(level, kind, event, anchor, source);
        INSTANCES.put(event.order(), instance);
        var rules = ServerConfig.terrain();
        for (int i = 0; i < instance.runs.length; i++) {
            Run run = new Run(instance, i, kind.terrain().get(i));
            instance.runs[i] = run;
            Reason gate = gate(rules, level, source, anchor);
            if (gate != null) {
                refuse(run, gate, false);
                continue;
            }
            run.origin = event.center();
            run.yaw = event.yaw();
            run.pitch = event.pitch();
            if (run.edit.structure() != null) {
                run.structure = loadStructure(level, run.edit, run.yaw, rules.maxStructure());
                if (run.structure == null) {
                    refuse(run, Reason.STRUCTURE, false);
                    continue;
                }
                if (run.edit.standIn() != null && run.edit.standIn().kind() == TerrainEdit.StandIn.Kind.STRUCTURE)
                    run.structureSync = structureSync(run);
            }
            // Instances anchored to an entity only know their origin at the marker: they plan there.
            if (anchor == null) submit(run);
        }
    }

    /** The instance ended: plans not committed yet are dropped; running commits finish. */
    public static void ended(long order) {
        Instance instance = INSTANCES.remove(order);
        if (instance == null) return;
        for (Run run : instance.runs) {
            if (run == null) continue;
            if (run.state.ordinal() < State.QUEUED.ordinal()) dropPlan(run);
            // 0.16.6: a progressive front follows its interruption policy (FINISH or HALT).
            if (run.job != null) run.job.instanceEnded();
        }
    }

    /** Terrain state for a player that just received the instance (late arrivals included). */
    public static void sendState(ServerPlayer player, long order) {
        Instance instance = INSTANCES.get(order);
        if (instance == null || !Net.canSend(player, TerrainSync.PACKET)) return;
        for (Run run : instance.runs) {
            if (run == null) continue;
            if (run.state == State.REFUSED) Net.send(player, TerrainSync.refused(order, run.index));
            else {
                if (run.structureSync != null) Net.send(player, run.structureSync);
                if (run.state == State.COMMITTING || run.state == State.DONE) {
                    Net.send(player, TerrainSync.committed(order, run.index, run.commitTick, run.origin, run.yaw, run.pitch));
                    if (run.progress != null && Net.canSend(player, TerrainProgressSync.PACKET)) Net.send(player, run.progress);
                }
            }
        }
    }

    private static void broadcast(Run run, TerrainSync packet) {
        for (ServerPlayer player : StageNetwork.recipients(run.instance.event.order()))
            if (Net.canSend(player, TerrainSync.PACKET)) Net.send(player, packet);
    }

    private static Reason gate(ServerConfig.Terrain rules, ServerLevel level, EffectSource source, Entity anchor) {
        if (!rules.enabled()) return Reason.DISABLED;
        if (!rules.allows(level.dimension().location().toString())) return Reason.DIMENSION;
        if (!TerrainGuard.mayEdit(TerrainGuard.player(level, source, anchor instanceof ServerPlayer p ? p : null)))
            return Reason.PERMISSION;
        if (rules.mobGriefing() && source.kind() == EffectSource.Kind.ENTITY) {
            Entity entity = anchor != null && anchor.getUUID().equals(source.uuid()) ? anchor : level.getEntity(source.uuid());
            if (!(entity instanceof Player) && !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return Reason.MOB_GRIEFING;
        }
        return null;
    }

    private static void refuse(Run run, Reason reason, boolean broadcast) {
        run.state = State.REFUSED;
        run.reason = reason;
        REFUSED[reason.ordinal()]++;
        remember(run);
        LOGGER.debug("Terrain edit {} refused: {}", run.label(), reason);
        bench(run, reason.name(), 0, 0, 0, -1);
        if (broadcast) broadcast(run, TerrainSync.refused(run.instance.event.order(), run.index));
    }

    private static TerrainPlanner.Request request(Run run) {
        ServerLevel level = run.instance.level;
        return new TerrainPlanner.Request(run.edit, run.origin.x, run.origin.y, run.origin.z, run.yaw, run.pitch,
            run.instance.event.seed(), level.getMinBuildHeight(), level.getMaxBuildHeight(),
            run.structure == null ? null : run.structure.blocks());
    }

    /** 0.21.x: the planner lane for the current config (replaced when the mode or the worker count changes). */
    private static ComputeLane lane() {
        ComputeMode forced = benchMode;
        return ComputeEngine.lane(PLANNER, forced != null ? forced : ServerConfig.computeMode(), ServerConfig.computeWorkers());
    }

    /** How a plan made on the calling thread splits its work: across the lane's workers in CPU_MULTI, never in VANILLA. */
    private static TerrainPlanner.Parallel split(ComputeLane lane) {
        return lane.mode() == ComputeMode.CPU_MULTI ? (n, body) -> lane.forRanges(n, body::run) : TerrainPlanner.Parallel.SEQUENTIAL;
    }

    private static void submit(Run run) {
        run.state = State.PLANNING;
        run.request = request(run);
        submitOrDefer(run);
    }

    /**
     * Queues the plan of a PLANNING run. A full CPU_MULTI queue refuses it (backpressure): the run stays PLANNING with
     * no future, waits in {@link #DEFERRED} and is offered again, in arrival order, when the queue has room, or is
     * planned on the server thread at its marker if it gets there first. True when queued.
     */
    private static boolean offer(Run run) {
        TerrainPlanner.Request request = run.request;
        run.ticket = lane().submit(() -> TerrainPlanner.plan(request));
        run.future = run.ticket == null ? null : run.ticket.future();
        return run.ticket != null;
    }

    private static void submitOrDefer(Run run) {
        if (!DEFERRED.isEmpty() || !offer(run)) DEFERRED.add(run);   // never overtake runs already waiting
    }

    /** Offers deferred runs again, oldest first, while the lane has room; drops those planned or ended meanwhile. */
    private static void offerDeferred() {
        for (Iterator<Run> it = DEFERRED.iterator(); it.hasNext(); ) {
            Run run = it.next();
            if (run.state != State.PLANNING || run.future != null || !INSTANCES.containsKey(run.instance.event.order())) {
                it.remove();
                continue;
            }
            if (!lane().hasRoom() || !offer(run)) return;
            it.remove();
        }
    }

    /** Drops a plan that will not be used: a queued one never runs, a running one finishes and is ignored. */
    private static void dropPlan(Run run) {
        run.guardPass = null;
        if (run.ticket != null) run.ticket.cancel();
        else if (run.future != null) run.future.cancel(false);
    }

    /**
     * The plan of a PLANNING run, needed now (at its marker). VANILLA waits for it as before. CPU_MULTI takes it from the
     * queue if no worker started it (planned here, split across the workers) and only waits for a plan already running;
     * a plan never queued (backpressure) is made here.
     */
    private static void await(Run run) {
        long t0 = System.nanoTime();
        if (run.future == null) {
            ComputeLane lane = lane();
            DEFERRED.remove(run);
            try {
                run.future = CompletableFuture.completedFuture(TerrainPlanner.plan(run.request, split(lane)));
            } catch (Throwable failure) {   // as a worker would: any failure refuses the edit, never the server tick
                run.future = CompletableFuture.failedFuture(failure);
            }
            run.markerWaitNanos = System.nanoTime() - t0;
            lane.recordMarkerWait(run.markerWaitNanos);
            return;
        }
        if (run.future.isDone()) return;
        ComputeLane lane = run.ticket.lane();
        TerrainPlanner.Request request = run.request;
        run.ticket.runHere(() -> TerrainPlanner.plan(request, split(lane)));
        try {
            run.future.join();
        } catch (RuntimeException failure) {
            // reported by planned()
        }
        run.markerWaitNanos = System.nanoTime() - t0;
        lane.recordMarkerWait(run.markerWaitNanos);
    }

    /** Plan ready: volume check and the protection event, once per edit. */
    private static void planned(Run run, boolean broadcast) { planned(run, broadcast, false); }

    /**
     * {@code sliced} (0.22.x): the plan came in ahead of its marker, so the protection check walks it over the next
     * ticks ({@link #GUARD_SLICE_NANOS} a tick, state GUARDING) instead of in this one; the marker finishes it at once if
     * it arrives first.
     */
    private static void planned(Run run, boolean broadcast, boolean sliced) {
        try {
            run.plan = run.future.join();
        } catch (RuntimeException failure) {
            LOGGER.warn("Terrain plan of {} failed: {}", run.label(), failure.toString());
            refuse(run, Reason.ERROR, broadcast);
            return;
        }
        TerrainPlan plan = run.plan;
        if (plan.total() > maxVolume()) {
            refuse(run, Reason.VOLUME, broadcast);
            return;
        }
        Instance instance = run.instance;
        var event = new TerrainEditEvent(instance.level, ResourceLocation.parse(instance.kind.networkKey()), run.index,
            run.edit, run.origin, new BoundingBox(plan.minX(), plan.minY(), plan.minZ(), plan.maxX(), plan.maxY(), plan.maxZ()),
            plan.total(), instance.source, entityOf(instance));
        if (NeoForge.EVENT_BUS.post(event).isCanceled()) {
            refuse(run, Reason.EVENT, broadcast);
            return;
        }
        if (sliced) {
            long start = System.nanoTime();
            TerrainGuard.Pass pass = TerrainGuard.Pass.begin(instance.level, plan, run.origin, instance.source,
                entityOf(instance), ServerConfig.terrain());
            run.guardNanos += System.nanoTime() - start;
            if (pass.early != null) {
                applyGuard(run, pass.early, broadcast);
                return;
            }
            run.guardPass = pass;
            run.state = State.GUARDING;
            return;
        }
        if (!guard(run, broadcast)) return;
        run.state = State.READY;
    }

    /** 0.22.x: server-thread time a tick gives the protection checks under way (state GUARDING), all runs together. */
    static final long GUARD_SLICE_NANOS = 6_000_000L;

    /** Advances the checks under way by one tick's slice; a finished check makes its run READY (or refuses it). */
    private static void advanceGuards() {
        long left = GUARD_SLICE_NANOS;
        for (Instance instance : INSTANCES.values()) {
            for (Run run : instance.runs) {
                if (run == null || run.state != State.GUARDING || run.guardPass == null || left <= 0) continue;
                long start = System.nanoTime();
                boolean walked = run.guardPass.step(left);
                long spent = System.nanoTime() - start;
                run.guardNanos += spent;
                run.guardSlices++;
                run.guardSliceMaxNanos = Math.max(run.guardSliceMaxNanos, spent);
                left -= spent;
                if (walked) finishGuard(run);
            }
        }
    }

    /** Ends the check of a GUARDING run now (events and matching), making it READY or refusing it. */
    private static void finishGuard(Run run) {
        TerrainGuard.Pass pass = run.guardPass;
        run.guardPass = null;
        if (pass == null) return;
        long start = System.nanoTime();
        TerrainGuard.Result result = pass.finish();
        long spent = System.nanoTime() - start;
        run.guardNanos += spent;
        run.guardSliceMaxNanos = Math.max(run.guardSliceMaxNanos, spent);
        if (applyGuard(run, result, true)) {
            run.state = State.READY;
            if (run.markerPassed) afterMarker(run);
        }
    }

    /**
     * 0.11.1: world border, spawn protection, build permission and NeoForge's explosion events (protection mods), on the
     * server thread; false (and the run refused) when the whole edit is refused. 0.16.6: also run again at the commit
     * when the plan was checked long before the marker, or after waiting for an overlapping commit (revalidation).
     */
    private static boolean guard(Run run, boolean broadcast) {
        Instance instance = run.instance;
        long guardStart = System.nanoTime();
        TerrainGuard.Result guard = TerrainGuard.check(instance.level, run.plan, run.origin, instance.source, entityOf(instance),
            ServerConfig.terrain());
        run.guardNanos += System.nanoTime() - guardStart;
        return applyGuard(run, guard, broadcast);
    }

    /** Records a check's outcome on the run; false (and the run refused) when the whole edit is refused. */
    private static boolean applyGuard(Run run, TerrainGuard.Result guard, boolean broadcast) {
        Instance instance = run.instance;
        run.guardRulesNanos += guard.rulesNanos();
        run.guardListenersNanos += guard.listenersNanos();
        run.guardMatchNanos += guard.matchNanos();
        run.guardTick = instance.level.getServer().getTickCount();
        if (guard.refusal() != null) {
            refuse(run, guard.refusal(), broadcast);
            return false;
        }
        run.allowed = guard.allowed();
        run.guardedRules = guard.byRules();
        run.guardedListeners = guard.byListeners();
        return true;
    }

    private static Entity entityOf(Instance instance) {
        ServerLevel level = instance.level;
        var caster = instance.event.caster();
        if (caster != null && (caster.getMostSignificantBits() | caster.getLeastSignificantBits()) != 0) {
            Player player = level.getPlayerByUUID(caster);
            if (player != null) return player;
        }
        if (instance.anchor != null) return instance.anchor;
        return instance.source.uuid() != null ? level.getEntity(instance.source.uuid()) : null;
    }

    /** Engine cue at the commit marker of edit {@code index} (registered by {@code VisualKind.setTerrain}). */
    public static void commitCue(Effects.Context ctx, int index) {
        Instance instance = INSTANCES.get(StageNetwork.orderOf(ctx.handle()));
        if (instance == null || index >= instance.runs.length) return;
        Run run = instance.runs[index];
        if (run == null || run.state == State.REFUSED || run.state.ordinal() >= State.COMMITTING.ordinal()) return;
        run.markerTick = instance.level.getServer().getTickCount();
        // Bench only: the mode of the lane that made the plan (the queued plan), else the one that will make it now.
        if (benchProbe != null) run.markerMode = run.ticket != null ? run.ticket.lane().mode() : lane().mode();
        if (instance.anchor != null) {
            run.origin = ctx.center();
            run.yaw = ctx.yaw();
            run.pitch = ctx.pitch();
            ComputeLane lane = lane();
            long t0 = System.nanoTime();
            try {
                run.request = request(run);
                run.future = CompletableFuture.completedFuture(TerrainPlanner.plan(run.request, split(lane)));
            } catch (RuntimeException failure) {
                run.future = CompletableFuture.failedFuture(failure);
            }
            run.markerWaitNanos = System.nanoTime() - t0;
            lane.recordMarkerWait(run.markerWaitNanos);
            planned(run, true);
        } else if (run.state == State.PLANNING) {
            // 0.22.x: with commits that start when ready, a plan still on a worker does not hold this tick.
            if (commitWhenReady() && run.future != null && !run.future.isDone()) {
                run.markerPassed = true;
                lateCommits++;
                return;
            }
            await(run);
            planned(run, true);
        }
        if (run.state == State.GUARDING) {
            if (commitWhenReady()) {
                run.markerPassed = true;
                lateCommits++;
                return;
            }
            finishGuard(run);
        }
        afterMarker(run);
    }

    /** The marker's work once the run is READY: wait for an overlapping commit, check again if stale, then start. */
    private static void afterMarker(Run run) {
        if (run.state != State.READY) return;
        // 0.16.6: an overlapping commit still writing: wait for it (deterministic arrival order), then revalidate.
        if (overlapping(run) || queuedBefore(run)) {
            run.state = State.QUEUED;
            QUEUED.add(run);
            overlapWaits++;
            return;
        }
        if (run.instance.level.getServer().getTickCount() - run.guardTick > STALE_GUARD_TICKS) {
            revalidations++;
            if (!guard(run, true)) return;
        }
        start(run);
    }

    /** True when a running commit in the same level writes within one block of this run's planned box. */
    private static boolean overlapping(Run run) {
        TerrainPlan a = run.plan;
        for (TerrainJob job : JOBS) {
            if (!(job instanceof TerrainJob.Commit commit) || commit.level != run.instance.level) continue;
            TerrainPlan b = commit.plan;
            if (a.minX() - 1 <= b.maxX() && a.maxX() + 1 >= b.minX() && a.minY() - 1 <= b.maxY() && a.maxY() + 1 >= b.minY()
                && a.minZ() - 1 <= b.maxZ() && a.maxZ() + 1 >= b.minZ()) return true;
        }
        return false;
    }

    /** True when an earlier queued run overlaps this one (keeps the arrival order among waiting runs). */
    private static boolean queuedBefore(Run run) {
        TerrainPlan a = run.plan;
        for (Run other : QUEUED) {
            if (other == run) return false;
            if (other.instance.level != run.instance.level) continue;
            TerrainPlan b = other.plan;
            if (a.minX() - 1 <= b.maxX() && a.maxX() + 1 >= b.minX() && a.minY() - 1 <= b.maxY() && a.maxY() + 1 >= b.minY()
                && a.minZ() - 1 <= b.maxZ() && a.maxZ() + 1 >= b.minZ()) return true;
        }
        return false;
    }

    private static void start(Run run) {
        Instance instance = run.instance;
        ServerLevel level = instance.level;
        var rules = ServerConfig.terrain();
        BlockState[][] bands = TerrainJob.bands(run.edit.palette(), TerrainWorks::block);
        BlockState fill = run.edit.fill() == null ? null : block(run.edit.fill().block());
        BlockState[] structure = run.structure == null ? new BlockState[0] : run.structure.palette();
        Map<Long, CompoundTag> data = new HashMap<>();
        if (run.structure != null && !run.structure.data().isEmpty()) {
            TerrainPlan plan = run.plan;
            var blocks = run.structure.blocks();
            for (var entry : run.structure.data().entrySet()) {
                int i = entry.getKey();
                int x = plan.structureX() + TerrainPlanner.rotateX(blocks.x()[i], blocks.z()[i], blocks.sizeX(), blocks.sizeZ(), plan.rotation());
                int z = plan.structureZ() + TerrainPlanner.rotateZ(blocks.x()[i], blocks.z()[i], blocks.sizeX(), blocks.sizeZ(), plan.rotation());
                data.put(BlockPos.asLong(x, plan.structureY() + blocks.y()[i], z), entry.getValue());
            }
        }
        long tick = level.getServer().getTickCount();
        String source = describe(instance);
        TerrainSnapshot.Builder snapshot = new TerrainSnapshot.Builder(nextSnapshot++, level.dimension(),
            instance.kind.networkKey(), BlockPos.containing(run.origin), tick, source);
        var job = new TerrainJob.Commit(level, run, run.plan, bands, fill, structure, data,
            run.edit.replacesBlockEntities() && rules.blockEntities(), snapshot);
        run.commitTick = level.getGameTime();
        run.startTick = level.getServer().getTickCount();
        run.state = State.COMMITTING;
        run.job = job;
        // 0.16.6: keep the loaded chunks of an edit that takes more than one tick loaded until it ends.
        int perTick = run.edit.blocksPerTick() > 0 ? Math.min(run.edit.blocksPerTick(), rules.blocksPerTick()) : rules.blocksPerTick();
        if (run.plan.progressive() || run.plan.total() > perTick) job.tickets = TerrainTickets.hold(level, nextJobId++, run.plan, loadChunks());
        JOBS.add(job);
        broadcast(run, TerrainSync.committed(instance.event.order(), run.index, run.commitTick, run.origin, run.yaw, run.pitch));
    }

    private static String describe(Instance instance) {
        Entity entity = entityOf(instance);
        String who = entity == null ? instance.source.kind().name().toLowerCase(java.util.Locale.ROOT)
            : entity.getName().getString();
        return who;
    }

    /** Block state of a registry ID; unknown IDs are logged once and give null. */
    static BlockState block(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        if (location != null && BuiltInRegistries.BLOCK.containsKey(location)) return BuiltInRegistries.BLOCK.get(location).defaultBlockState();
        if (UNKNOWN.add(id)) LOGGER.warn("Terrain palette block {} does not exist; skipped", id);
        return null;
    }

    /** Called by a finished commit (server thread). */
    static void committed(TerrainJob.Commit job) {
        job.run.state = State.DONE;
        if (job.progression != null)
            progress(job.run, job.halted ? TerrainProgressSync.HALTED : TerrainProgressSync.DONE, job.clock, true);
        lastStats = describe(job);
        remember(job.run);
        commits++;
        blocksWritten += job.writer.written();
        TerrainSnapshot snapshot = job.snapshot.build();
        var rules = ServerConfig.terrain();
        boolean kept = rules.undoMinutes() > 0 && rules.undoEdits() > 0 && snapshot.blocks > 0;
        if (kept) {
            HISTORY.addLast(snapshot);
            while (HISTORY.size() > rules.undoEdits()) HISTORY.removeFirst();
        }
        bench(job.run, null, job.writer.written(), job.nanos, job.ticks, kept ? snapshot.id : -1);
        lastReport = String.format(java.util.Locale.ROOT,
            "%s: %d planned, %d written, %d protected kept, %d guarded (%d border/spawn, %d explosion listeners), %d sections unloaded, %d border updates (%d shapes, %d fluid ticks), %d ticks, %.2f ms on the server thread (+ %.2f ms of protection checks: %.2f rules and block reads, %.2f explosion listeners, %.2f matching), %d section packets",
            job.label, job.plan.total(), job.writer.written(), job.protectedSkipped, job.guardedSkipped, job.run.guardedRules,
            job.run.guardedListeners, job.unloadedSkipped, job.borderUpdates, job.borderShapes, job.borderFluidTicks, job.ticks,
            job.nanos / 1e6, job.run.guardNanos / 1e6, job.run.guardRulesNanos / 1e6, job.run.guardListenersNanos / 1e6,
            job.run.guardMatchNanos / 1e6, job.writer.sectionsSent());
        LOGGER.debug("Terrain commit {}", lastReport);
    }

    /** Called by a finished undo (server thread). */
    static void undone(TerrainJob.Undo job) {
        undos++;
        blocksWritten += job.writer.written();
        lastReport = String.format(java.util.Locale.ROOT, "undo #%d: %d restored, %d kept (changed since), %d border updates (%d shapes, %d fluid ticks), %d ticks, %.2f ms",
            job.snapshot.id, job.restored, job.kept, job.borderUpdates, job.borderShapes, job.borderFluidTicks, job.ticks, job.nanos / 1e6);
    }

    /** Every server tick, after the cues (so a commit writes its first batch in the marker's tick). */
    public static void tick(MinecraftServer server) {
        for (Instance instance : INSTANCES.values())
            for (Run run : instance.runs)
                if (run != null && run.state == State.PLANNING && run.future != null && run.future.isDone()) planned(run, true, true);
        advanceGuards();
        if (!DEFERRED.isEmpty()) offerDeferred();
        // 0.16.6: runs waiting for an overlapping commit start once it is gone, after a fresh protection check.
        for (Iterator<Run> it = QUEUED.iterator(); it.hasNext(); ) {
            Run run = it.next();
            if (run.state != State.QUEUED) {
                it.remove();
                continue;
            }
            if (overlapping(run) || queuedBefore(run)) continue;
            it.remove();
            revalidations++;
            if (guard(run, true)) start(run);
        }
        if (JOBS.isEmpty()) terrainNanos *= .9;
        if (!JOBS.isEmpty()) {
            int budget = tickBudget(server, ServerConfig.terrain().blocksPerTick());
            lastBudget = budget;
            maxBudget = Math.max(maxBudget, budget);
            long tickStart = System.nanoTime();
            long spentUnits = 0;
            for (Iterator<TerrainJob> it = JOBS.iterator(); it.hasNext() && budget > 0; ) {
                TerrainJob job = it.next();
                int cap = budget;
                if (job instanceof TerrainJob.Commit commit && commit.run.edit.blocksPerTick() > 0)
                    cap = Math.min(cap, commit.run.edit.blocksPerTick());
                boolean done;
                try {
                    done = job.step(cap);
                } catch (RuntimeException failure) {
                    LOGGER.error("Terrain job {} failed and was stopped", job.label, failure);
                    try {
                        job.abort();
                    } catch (RuntimeException again) {
                        LOGGER.error("Terrain job {} could not keep its partial snapshot", job.label, again);
                    }
                    done = true;
                }
                // 0.16.6: a progressive job only uses what its front released; the rest goes to the next jobs.
                boolean front = job instanceof TerrainJob.Commit c && c.progression != null && c.border == null;
                int spent = front ? job.used : cap;
                budget -= spent;
                // A finished job may have used less than its cap; only full steps teach the cost per unit.
                if (!done) spentUnits += spent;
                if (job instanceof TerrainJob.Commit commit && commit.progression != null && !done) lag(commit, server);
                if (done) it.remove();
            }
            learn(System.nanoTime() - tickStart, spentUnits);
        }
        var rules = ServerConfig.terrain();
        long keep = rules.undoMinutes() * 60L * 20L;
        while (!HISTORY.isEmpty() && server.getTickCount() - HISTORY.peekFirst().createdTick > keep) HISTORY.removeFirst();
    }

    // ------------------------------------------------------------------------------------------------ structures

    private static Structure loadStructure(ServerLevel level, TerrainEdit edit, float yaw, int maxSize) {
        ResourceLocation id = ResourceLocation.tryParse(edit.structure());
        var template = id == null ? java.util.Optional.<net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate>empty()
            : level.getStructureManager().get(id);
        if (template.isEmpty()) {
            if (UNKNOWN.add("structure " + edit.structure())) LOGGER.warn("Terrain structure {} not found", edit.structure());
            return null;
        }
        CompoundTag tag = template.get().save(new CompoundTag());
        ListTag size = tag.getList("size", Tag.TAG_INT);
        int sx = size.getInt(0), sy = size.getInt(1), sz = size.getInt(2);
        if (sx < 1 || sy < 1 || sz < 1 || sx > maxSize || sy > maxSize || sz > maxSize) {
            LOGGER.warn("Terrain structure {} is {}x{}x{}, beyond terrainMaxStructure {}", edit.structure(), sx, sy, sz, maxSize);
            return null;
        }
        ListTag paletteTag = tag.contains("palettes", Tag.TAG_LIST) ? tag.getList("palettes", Tag.TAG_LIST).getList(0)
            : tag.getList("palette", Tag.TAG_COMPOUND);
        int rotation = TerrainPlanner.rotation(yaw);
        Rotation turn = Rotation.values()[rotation];
        var lookup = level.holderLookup(Registries.BLOCK);
        BlockState[] palette = new BlockState[paletteTag.size()];
        for (int i = 0; i < palette.length; i++) palette[i] = NbtUtils.readBlockState(lookup, paletteTag.getCompound(i)).rotate(turn);
        ListTag list = tag.getList("blocks", Tag.TAG_COMPOUND);
        int n = list.size();
        int[] xs = new int[n], ys = new int[n], zs = new int[n], values = new int[n];
        Map<Integer, CompoundTag> data = new HashMap<>();
        int count = 0;
        for (int i = 0; i < n; i++) {
            CompoundTag entry = list.getCompound(i);
            ListTag pos = entry.getList("pos", Tag.TAG_INT);
            int state = entry.getInt("state");
            if (state < 0 || state >= palette.length || palette[state].is(Blocks.STRUCTURE_VOID)) continue;
            xs[count] = pos.getInt(0); ys[count] = pos.getInt(1); zs[count] = pos.getInt(2); values[count] = state;
            if (entry.contains("nbt", Tag.TAG_COMPOUND)) data.put(count, entry.getCompound("nbt"));
            count++;
        }
        var blocks = new TerrainPlanner.Blocks(sx, sy, sz, java.util.Arrays.copyOf(xs, count), java.util.Arrays.copyOf(ys, count),
            java.util.Arrays.copyOf(zs, count), java.util.Arrays.copyOf(values, count));
        return new Structure(sx, sy, sz, rotation, palette, blocks, data);
    }

    /** Stand-in payload: rotated states and positions relative to the structure corner (air left out). */
    private static TerrainSync structureSync(Run run) {
        Structure s = run.structure;
        int[] corner = TerrainPlanner.structureCorner(run.edit, run.origin.x, run.origin.y, run.origin.z, run.yaw, s.sizeX(), s.sizeZ());
        int[] palette = new int[s.palette().length];
        for (int i = 0; i < palette.length; i++) palette[i] = Block.getId(s.palette()[i]);
        var blocks = s.blocks();
        int rx = (s.rotation() & 1) == 1 ? s.sizeZ() : s.sizeX(), rz = (s.rotation() & 1) == 1 ? s.sizeX() : s.sizeZ();
        int[] positions = new int[blocks.x().length], values = new int[blocks.x().length];
        int count = 0;
        for (int i = 0; i < blocks.x().length; i++) {
            if (s.palette()[blocks.palette()[i]].isAir()) continue;
            int x = TerrainPlanner.rotateX(blocks.x()[i], blocks.z()[i], s.sizeX(), s.sizeZ(), s.rotation());
            int z = TerrainPlanner.rotateZ(blocks.x()[i], blocks.z()[i], s.sizeX(), s.sizeZ(), s.rotation());
            positions[count] = x | (blocks.y()[i] << 6) | (z << 12);
            values[count] = blocks.palette()[i];
            count++;
        }
        return TerrainSync.structure(run.instance.event.order(), run.index, rx, s.sizeY(), rz, corner[0], corner[1], corner[2],
            palette, java.util.Arrays.copyOf(positions, count), java.util.Arrays.copyOf(values, count));
    }

    // ------------------------------------------------------------------------------------------------ commands

    /** Undo of the newest snapshot ({@code id < 0}) or of snapshot {@code id}; null when there is none. */
    public static String undo(MinecraftServer server, int id) {
        TerrainSnapshot target = null;
        if (id < 0) target = HISTORY.peekLast();
        else for (TerrainSnapshot s : HISTORY) if (s.id == id) target = s;
        if (target == null) return null;
        ServerLevel level = server.getLevel(target.dimension);
        if (level == null) return null;
        HISTORY.remove(target);
        JOBS.add(new TerrainJob.Undo(level, target));
        return "#" + target.id + " " + target.effect + " (" + target.blocks + ")";
    }

    /** Lines for /calamidade terrain list: snapshots newest first, running jobs and the last report. */
    public static List<String> list(MinecraftServer server) {
        List<String> lines = new ArrayList<>();
        long now = server.getTickCount();
        Iterator<TerrainSnapshot> it = HISTORY.descendingIterator();
        while (it.hasNext()) {
            TerrainSnapshot s = it.next();
            lines.add(String.format(java.util.Locale.ROOT, "#%d %s · %d %d %d (%s) · %d blocks · %ds ago · %s", s.id, s.effect,
                s.origin.getX(), s.origin.getY(), s.origin.getZ(), s.dimension.location(), s.blocks, (now - s.createdTick) / 20, s.source));
        }
        for (TerrainJob job : JOBS) {
            String extra = "";
            if (job instanceof TerrainJob.Commit c && c.progression != null)
                extra = String.format(java.util.Locale.ROOT, " · front %s %d/%d waves, clock %d%s", c.progression.order(),
                    c.released, c.plan.waves(), c.clock, c.paused ? " (paused)" : c.finishNow ? " (finishing)" : "");
            lines.add("running: " + job.label + " · " + job.remaining() + " left" + extra);
        }
        for (Run run : QUEUED) lines.add("queued (overlap): " + run.label());
        return lines;
    }

    // ------------------------------------------------------------------------------------------------ 0.16.6 fronts

    /** Sends a job clock state to the instance's players (and keeps it for late arrivals). */
    private static void progress(Run run, int state, int clock, boolean broadcast) {
        ServerLevel level = run.instance.level;
        run.progress = new TerrainProgressSync(run.instance.event.order(), run.index, state, level.getGameTime(), clock);
        run.progressTick = level.getServer().getTickCount();
        if (!broadcast) return;
        for (ServerPlayer player : StageNetwork.recipients(run.instance.event.order()))
            if (Net.canSend(player, TerrainProgressSync.PACKET)) Net.send(player, run.progress);
    }

    /**
     * Backpressure: when the job clock falls behind the game clock by {@link #LAG_STEP} ticks more (or less) than the
     * clients were last told, they get a correction (at most every {@link #LAG_GAP} ticks). Never per tick.
     */
    private static void lag(TerrainJob.Commit job, MinecraftServer server) {
        if (job.paused || job.finishNow) return;
        Run run = job.run;
        int lag = (int) (job.level.getGameTime() - run.commitTick) - job.clock;
        if (Math.abs(lag - run.sentLag) < LAG_STEP || server.getTickCount() - run.progressTick < LAG_GAP) return;
        run.sentLag = lag;
        progress(run, TerrainProgressSync.RUNNING, job.clock, true);
    }

    /**
     * Final progress of the last {@value #FINISHED_KEPT} finished or refused edits, so {@code TerrainJobs.progress} still
     * answers DONE, HALTED or REFUSED after the instance ended (bounded: a few hundred bytes).
     */
    private static final int FINISHED_KEPT = 64;
    private static final java.util.LinkedHashMap<Long, long[]> FINISHED = new java.util.LinkedHashMap<>(16, .75f, false) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, long[]> eldest) { return size() > FINISHED_KEPT; }
    };

    private static long finishedKey(long order, int index) { return order * TerrainEdit.MAX_PER_EFFECT + index; }

    private static void remember(Run run) {
        long[] p = progressOf(run);
        if (p != null) FINISHED.put(finishedKey(run.instance.event.order(), run.index), p);
    }

    /** Run of edit {@code index} of an instance, live or still committing after the instance ended; null when unknown. */
    private static Run find(long order, int index) {
        Instance instance = INSTANCES.get(order);
        if (instance != null) return index >= 0 && index < instance.runs.length ? instance.runs[index] : null;
        for (TerrainJob job : JOBS)
            if (job instanceof TerrainJob.Commit c && c.run.instance.event.order() == order && c.run.index == index) return c.run;
        return null;
    }

    /**
     * Progress of edit {@code index} of an instance for {@code TerrainJobs.progress}: state ordinal of
     * {@code TerrainJobs.State}, planned, visited, written, waves released, waves, job clock, lag; null when unknown.
     */
    public static long[] progress(long order, int index) {
        Run run = find(order, index);
        // A finished or refused edit reports the state recorded when it ended (its clock and lag stop there).
        if (run == null || run.state == State.DONE || run.state == State.REFUSED) {
            long[] kept = FINISHED.get(finishedKey(order, index));
            if (kept != null || run == null) return kept;
        }
        return progressOf(run);
    }

    private static long[] progressOf(Run run) {
        TerrainJob.Commit job = run.job;
        int state = switch (run.state) {
            case WAITING -> 1;
            case PLANNING, GUARDING -> 2;
            case READY -> 3;
            case QUEUED -> 4;
            case COMMITTING -> job == null ? 5 : job.paused ? 6 : job.border != null ? 7 : 5;
            case DONE -> job != null && job.halted ? 9 : 8;
            case REFUSED -> 10;
        };
        long planned = run.plan == null ? 0 : run.plan.total();
        if (job == null) return new long[] {state, planned, 0, 0, 0, run.plan == null ? 0 : Math.max(1, run.plan.waves()), 0, 0};
        int waves = Math.max(1, job.plan.waves());
        int released = job.progression == null ? (job.section >= job.plan.sections().size() ? 1 : 0)
            : job.finishNow || (run.state == State.DONE && !job.halted) ? waves : job.released;
        int lag = job.progression == null ? 0 : (int) Math.max(0, job.level.getGameTime() - run.commitTick - job.clock);
        return new long[] {state, planned, job.visited, job.writer.written(), released, waves, job.clock, lag};
    }

    /** Pauses a running progressive front (true when it was running). */
    public static boolean pause(long order, int index) {
        Run run = find(order, index);
        if (run == null || run.job == null || run.job.progression == null || run.job.paused || run.job.border != null
            || run.job.finishNow) return false;
        run.job.paused = true;
        progress(run, TerrainProgressSync.PAUSED, run.job.clock, true);
        return true;
    }

    /** Resumes a paused front (true when it was paused). */
    public static boolean resume(long order, int index) {
        Run run = find(order, index);
        if (run == null || run.job == null || !run.job.paused) return false;
        run.job.paused = false;
        run.job.caughtUp = false;   // the clock resumes where it stopped
        progress(run, TerrainProgressSync.RUNNING, run.job.clock, true);
        return true;
    }

    /**
     * Cancels an edit: before its commit the plan is dropped (refused as {@link Reason#CANCELLED}); while committing it
     * stops where it is, keeps and finalizes what was written and records it for undo. True when something changed.
     */
    public static boolean cancel(long order, int index) {
        Run run = find(order, index);
        if (run == null) return false;
        if (run.state.ordinal() < State.COMMITTING.ordinal()) {
            dropPlan(run);
            QUEUED.remove(run);
            cancels++;
            refuse(run, Reason.CANCELLED, true);
            return true;
        }
        if (run.state != State.COMMITTING || run.job == null || run.job.border != null) return false;
        run.job.paused = false;
        run.job.halt = true;
        cancels++;
        return true;
    }

    /** Diagnostics lines of a finished commit. */
    private static List<String> describe(TerrainJob.Commit job) {
        TerrainPlan plan = job.plan;
        var st = plan.stats();
        Run run = job.run;
        long entries = plan.total();
        // Rough memory of the prepared data: plan entries (5 B), snapshot (10 B per change), written-position set (~16 B).
        // 0.22.x: sections carved in full share their entries, and a section carved in one swap keeps its old states
        // (about 4 KiB) instead of per-block changes.
        long shared = 0;
        for (TerrainPlan.Section s : plan.sections()) if (s.carvedWhole()) shared += s.size();
        long perBlock = Math.max(0, job.writer.written() - job.writer.wholeWritten());
        double mib = ((entries - shared) * 5.0 + perBlock * 26.0 + job.writer.wholeSections() * 4096.0) / (1024 * 1024);
        List<String> lines = new ArrayList<>();
        lines.add(String.format(java.util.Locale.ROOT, "%s%s: %d planned (%d carve), %d written, %d visited",
            job.label, job.progression != null ? " · front " + job.progression.order() + (job.halted ? " halted" : "") : "",
            entries, plan.count(TerrainPlan.CARVE), job.writer.written(), job.visited));
        lines.add(String.format(java.util.Locale.ROOT, "plan: %.2f ms on a worker · %d cells scanned · sections %d (%d full, %d empty, %d partial)%s",
            st.nanos() / 1e6, st.scanned(), st.sections(), st.full(), st.empty(), st.partial(),
            plan.progressive() ? " · " + plan.waves() + " waves in " + plan.sections().size() + " slices" : ""));
        lines.add(String.format(java.util.Locale.ROOT, "server thread: guard %.2f ms (rules %.2f · listeners %.2f · matching %.2f%s) · commit %.2f ms over %d ticks (worst tick %.2f ms) · server MSPT %.2f",
            run.guardNanos / 1e6, run.guardRulesNanos / 1e6, run.guardListenersNanos / 1e6, run.guardMatchNanos / 1e6,
            run.guardSlices > 0 ? String.format(java.util.Locale.ROOT, " · over %d ticks, largest %.2f ms", run.guardSlices,
                run.guardSliceMaxNanos / 1e6) : "",
            job.nanos / 1e6, job.ticks, job.maxNanos / 1e6,
            job.level.getServer().getAverageTickTimeNanos() / 1e6)
            + (run.markerPassed && run.startTick >= 0 && run.markerTick >= 0
                ? " · started " + (run.startTick - run.markerTick) + " ticks after its marker (plan or check not done there)" : "")
            + (millisPerTick() > 0 ? String.format(java.util.Locale.ROOT, " · adaptive budget %d (largest %d, %.0f ns a unit)",
                lastBudget, maxBudget, nanosPerUnit) : ""));
        lines.add(String.format(java.util.Locale.ROOT, "world: %d light checks queued · %d blocks lit by %d chunk light jobs · %d sections carved whole · %d section packets (%d entries, ~%d KiB) · %d border updates · %d chunks kept loaded · ~%.1f MiB prepared+undo",
            job.writer.lightChecks(), job.writer.lightBatched(), job.writer.chunksRelit(), job.writer.wholeSections(), job.writer.sectionsSent(), job.writer.packetEntries(),
            (job.writer.sectionsSent() * 12L + job.writer.packetEntries() * 4L) / 1024, job.borderUpdates,
            job.tickets == null ? 0 : job.ticketCount, mib));
        lines.add(String.format(java.util.Locale.ROOT, "skipped: %d protected · %d guarded · %d unloaded sections%s%s",
            job.protectedSkipped, job.guardedSkipped, job.unloadedSkipped,
            job.laterWritten > 0 || (job.tickets != null && job.tickets.loadingCount() > 0)
                ? String.format(java.util.Locale.ROOT, " · %d sections written after their chunk loaded (%d chunks asked to load)",
                    job.laterWritten, job.tickets == null ? 0 : job.tickets.loadingCount()) : "",
            job.progression != null ? String.format(java.util.Locale.ROOT, " · job clock %d of %d game ticks", job.clock,
                job.level.getGameTime() - run.commitTick) : ""));
        return lines;
    }

    /** 0.21.x: server tick time over the last 100 ticks, p50/p95/p99 and worst, to compare modes in game. */
    static String mspt(MinecraftServer server) {
        long[] ticks = java.util.Arrays.stream(server.getTickTimesNanos()).filter(t -> t > 0).sorted().toArray();
        int n = ticks.length;
        if (n == 0) return "server MSPT: (no ticks yet)";
        return String.format(java.util.Locale.ROOT, "server MSPT (last %d ticks): avg %.2f · p50 %.2f · p95 %.2f · p99 %.2f · worst %.2f ms",
            n, server.getAverageTickTimeNanos() / 1e6, ticks[(n - 1) / 2] / 1e6, ticks[(int) Math.ceil(.95 * n) - 1] / 1e6,
            ticks[(int) Math.ceil(.99 * n) - 1] / 1e6, ticks[n - 1] / 1e6);
    }

    /** /calamidade terrain stats: queues, tickets, counters and the diagnostics of the last commit. */
    public static List<String> stats(MinecraftServer server) {
        List<String> lines = new ArrayList<>();
        int planning = 0;
        for (Instance instance : INSTANCES.values())
            for (Run run : instance.runs) if (run != null && (run.state == State.PLANNING || run.state == State.GUARDING)) planning++;
        int fronts = 0;
        for (TerrainJob job : JOBS) if (job instanceof TerrainJob.Commit c && c.progression != null) fronts++;
        lines.add(String.format(java.util.Locale.ROOT,
            "queues: %d planning · %d writing (%d fronts) · %d waiting for an overlap · %d chunks kept loaded · %d overlap waits · %d revalidations · %d cancels",
            planning, JOBS.size(), fronts, QUEUED.size(), TerrainTickets.held(), overlapWaits, revalidations, cancels));
        lines.add(TerrainGuard.spawnShortcutState(server));
        lines.add(mspt(server));
        lines.addAll(ComputeEngine.describe());
        lines.addAll(lastStats);
        return lines;
    }

    /** Last commit or undo report (empty before the first). */
    public static String lastReport() { return lastReport; }

    /** 0.21.x: forces the planner mode for the in-game benchmark (null gives the config's mode back). */
    public static void benchMode(ComputeMode mode) { benchMode = mode; }

    /**
     * 0.21.x: the in-game benchmark's listener (null to stop). Server thread. Stopping the probe also gives the volume
     * limit back to the config, so every path that ends a benchmark restores both.
     */
    public static void benchProbe(java.util.function.Consumer<BenchRun> probe) {
        benchProbe = probe;
        if (probe == null) {
            benchMaxVolume = 0;
            benchChunkPackets = null;
            benchMillisPerTick = null;
            benchCommitWhenReady = null;
            benchLoadChunks = null;
            benchChunkTickets = 0;
        }
    }

    /**
     * 0.21.x: raises the volume limit for the in-game benchmark, whose r48 crater plans about 263,000 blocks (above the
     * default 150,000). Never lowers it; cleared with {@code benchProbe(null)} and when the server stops. The config file
     * is not touched.
     */
    public static void benchMaxVolume(int volume) { benchMaxVolume = Math.max(0, volume); }

    /** Volume limit in force: the config's, or the benchmark's when that is higher. */
    public static int maxVolume() {
        int config = ServerConfig.terrain().maxVolume(), bench = benchMaxVolume;
        return Math.max(config, bench);
    }

    /** 0.22.x: the benchmark sends edits as whole chunks (true), section packets (false) or as the config says (null). */
    public static void benchChunkPackets(Boolean chunks) { benchChunkPackets = chunks; }

    /** (0.22.x) The benchmark's choice of commits that start when ready (null gives the choice back to the config). */
    public static void benchCommitWhenReady(Boolean late) { benchCommitWhenReady = late; }

    /** (0.22.x) Chunk ticket cap for the benchmark, used when above terrainChunkTickets (0 gives it back to the config). */
    public static void benchChunkTickets(int cap) { benchChunkTickets = Math.max(0, cap); }

    /** Chunks terrain edits may keep loaded at once: the config's, or the benchmark's when that is higher. */
    static int chunkTickets() { return Math.max(ServerConfig.terrainChunkTickets(), benchChunkTickets); }

    /** (0.22.x) The benchmark's choice of loading the unloaded chunks an edit reaches (null gives it back to the config). */
    public static void benchLoadChunks(Boolean load) { benchLoadChunks = load; }

    /** Whether a large edit loads the chunks it reaches that are not loaded, and writes them once ready. */
    public static boolean loadChunks() {
        Boolean bench = benchLoadChunks;
        if (bench != null) return bench;
        if (FORCED_LOAD_CHUNKS) return true;
        return ServerConfig.terrainLoadChunks();
    }

    /** Whether a commit whose plan or check is not done at its marker starts later instead of holding the tick. */
    public static boolean commitWhenReady() {
        Boolean bench = benchCommitWhenReady;
        if (bench != null) return bench;
        // The game tests can force it (-Dcalamidade.terrainCommitWhenReady=true) without a config file.
        if (FORCED_COMMIT_WHEN_READY) return true;
        return ServerConfig.terrainCommitWhenReady();
    }

    /** (0.22.x) The benchmark's adaptive budget (null gives the choice back to the config). */
    public static void benchMillisPerTick(Integer millis) { benchMillisPerTick = millis; }

    /** Milliseconds per tick for the adaptive budget (0: the fixed terrainBlocksPerTick). */
    public static int millisPerTick() {
        Integer bench = benchMillisPerTick;
        return bench != null ? bench : ServerConfig.terrainMillisPerTick();
    }

    /**
     * (0.22.x) Budget units for this tick. With a fixed budget it is {@code terrainBlocksPerTick}. With an adaptive one
     * it is as many units as fit in the configured milliseconds at the measured cost per unit, never below the fixed
     * budget and never above 16 times it, and it shrinks when the rest of the tick already fills most of 45 ms.
     */
    static int tickBudget(MinecraftServer server, int base) {
        int millis = millisPerTick();
        if (millis <= 0 || nanosPerUnit <= 0) return base;
        double others = Math.max(0, server.getAverageTickTimeNanos() - terrainNanos);
        double room = Math.min(millis * 1e6, Math.max(2e6, 45e6 - others));
        long units = (long) (room / nanosPerUnit);
        return (int) Math.max(base, Math.min(base * 16L, units));
    }

    /** (0.22.x) Learns the cost per unit from a tick of terrain work ({@code units} spent in {@code nanos}). */
    private static void learn(long nanos, long units) {
        terrainNanos = terrainNanos == 0 ? nanos : terrainNanos * .9 + nanos * .1;
        if (units < 256) return;
        double sample = (double) nanos / units;
        nanosPerUnit = nanosPerUnit == 0 ? sample : nanosPerUnit * .8 + sample * .2;
    }

    /** Whether edits reach clients as whole lit chunks: the benchmark's choice, else the config's. */
    private static final boolean FORCED_CHUNK_PACKETS = Boolean.getBoolean("calamidade.terrainChunkPackets");
    private static final boolean FORCED_COMMIT_WHEN_READY = Boolean.getBoolean("calamidade.terrainCommitWhenReady");
    private static final boolean FORCED_LOAD_CHUNKS = Boolean.getBoolean("calamidade.terrainLoadChunks");

    public static boolean chunkPackets() {
        Boolean bench = benchChunkPackets;
        if (bench != null) return bench;
        // The game tests can force it (-Dcalamidade.terrainChunkPackets=true) without a config file.
        if (FORCED_CHUNK_PACKETS) return true;
        return ServerConfig.terrainChunkPackets();
    }

    /** 0.21.x: the spawn shortcut line of the stats, for the benchmark header. */
    public static String spawnShortcutState(MinecraftServer server) { return TerrainGuard.spawnShortcutState(server); }

    /** 0.21.x bench header: how many planner workers the lane gets in {@code mode} with the current config. */
    public static int plannerWorkers(ComputeMode mode) {
        return ComputeLane.settings(PLANNER, mode, ServerConfig.computeWorkers(), Runtime.getRuntime().availableProcessors()).workers();
    }

    private static void bench(Run run, String refusal, int written, long commitNanos, int commitTicks, int snapshot) {
        var probe = benchProbe;
        if (probe == null) return;
        try {
            probe.accept(new BenchRun(run.instance.kind.networkKey(), run.index, run.instance.anchor != null,
                run.markerMode == null ? "-" : run.markerMode.name(), refusal, run.plan == null ? 0 : run.plan.total(), written,
                run.markerTick, run.markerWaitNanos / 1e6, run.guardNanos / 1e6, run.guardRulesNanos / 1e6,
                run.guardListenersNanos / 1e6, run.guardMatchNanos / 1e6, commitNanos / 1e6, commitTicks, snapshot,
                run.request, run.plan));
        } catch (RuntimeException failure) {
            LOGGER.warn("Benchmark probe failed: {}", failure.toString());
        }
    }

    /** Snapshots kept, running jobs, commits, undos, blocks written and refusals by {@link Reason}. */
    public static int[] counters() {
        int[] out = new int[5 + REFUSED.length];
        out[0] = HISTORY.size(); out[1] = JOBS.size(); out[2] = commits; out[3] = undos;
        out[4] = (int) Math.min(Integer.MAX_VALUE, blocksWritten);
        System.arraycopy(REFUSED, 0, out, 5, REFUSED.length);
        return out;
    }

    /** True while commits or undos are writing (for tests and diagnostics). */
    public static boolean busy() { return !JOBS.isEmpty(); }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        for (Instance instance : INSTANCES.values())
            for (Run run : instance.runs) if (run != null) dropPlan(run);
        ComputeEngine.stopAll();
        benchMode = null;
        benchProbe = null;
        benchMaxVolume = 0;
        benchChunkPackets = null;
        ChunkResend.clear();
        DEFERRED.clear();
        INSTANCES.clear();
        JOBS.clear();
        QUEUED.clear();
        FINISHED.clear();
        TerrainTickets.reset();
        overlapWaits = revalidations = cancels = 0;
        lastStats = List.of();
        HISTORY.clear();
        UNKNOWN.clear();
        java.util.Arrays.fill(REFUSED, 0);
        commits = undos = 0;
        blocksWritten = 0;
        lastReport = "";
    }
}
