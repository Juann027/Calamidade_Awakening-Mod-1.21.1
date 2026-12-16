package dev.calamidade_awakening.compute;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;

/**
 * One kind of background work of the Calamidade Compute Engine (0.21.x, phase B): a pool, its queue, its tickets and
 * its measurements. Pure Java, no Minecraft types, so it is tested and measured outside the game.
 *
 * <p><b>Contract for the work.</b> A task or range body runs on a worker thread. It must not read or write the world,
 * entities, block states or any other game object, must not call other mods, and must not block waiting for another
 * task of the engine. Callers own their results only after the ticket completes or {@link #forRanges} returns.
 *
 * <p><b>{@link ComputeMode#VANILLA}</b> uses a process-wide fixed pool per lane, configured exactly as the mod's pools
 * before the engine ({@code Executors.newFixedThreadPool}: same size, same daemon threads and names, unbounded FIFO
 * queue, never shut down). Tickets are accepted and cancelled as {@code CompletableFuture.supplyAsync} did (a cancelled
 * ticket is skipped when a worker reaches it). {@link #forRanges} runs everything on the caller. Only passive counters
 * are added.
 *
 * <p><b>{@link ComputeMode#CPU_MULTI}</b> uses its own pool: a worker budget (see {@link #settings}), lower thread
 * priority, a bounded queue ({@link #submit} returns null when full: backpressure, the caller decides), idle threads
 * that exit, cancellation that removes the queued task, {@link Ticket#runHere} so the caller can take a queued task
 * instead of waiting behind others, and {@link #forRanges} that splits one large task with the caller taking part.
 *
 * <p><b>No deadlock, no starvation of the caller.</b> Workers never wait for other work of the engine. In
 * {@link #forRanges} the caller only ever waits for ranges that a running helper already took; ranges nobody took are
 * run by the caller itself, so a full or busy pool makes it sequential, never stuck. {@link Ticket#runHere} takes a task
 * only while it is still queued; a running task is waited for, and it is already making progress.
 */
public final class ComputeLane {
    /** Queue size of a {@link ComputeMode#CPU_MULTI} lane: past it, submissions are refused until workers catch up. */
    public static final int CPU_MULTI_QUEUE = 64;
    /** Most workers a lane may have, whatever the request. */
    public static final int MAX_WORKERS = 8;

    /** What a lane is: its name, its thread name and the worker count it had before the engine (its VANILLA size). */
    public record Spec(String name, String threadName, int vanillaWorkers) {}

    /** How a lane runs; two lanes with equal settings are interchangeable. Queue capacity −1: unbounded. */
    public record Settings(ComputeMode mode, int workers, int queueCapacity, boolean lowPriority) {}

    /**
     * Settings for a mode. VANILLA: the spec's own size, unbounded queue. CPU_MULTI: {@code requested} workers when
     * above 0 (capped at {@code cpus − 1} and {@link #MAX_WORKERS}), otherwise a budget of half the processors left
     * after the server and render threads, at least the VANILLA size and at most 4: Minecraft's own background pool
     * already has {@code cpus − 1} threads for chunk generation, and the garbage collector, the network and other mods
     * share the rest. AUTO runs as VANILLA.
     */
    public static Settings settings(Spec spec, ComputeMode mode, int requested, int cpus) {
        if (mode.effective() == ComputeMode.VANILLA) return new Settings(ComputeMode.VANILLA, spec.vanillaWorkers(), -1, false);
        int workers = requested > 0 ? Math.min(requested, Math.min(Math.max(1, cpus - 1), MAX_WORKERS))
            : Math.max(spec.vanillaWorkers(), Math.min(4, (cpus - 2) / 2));
        return new Settings(ComputeMode.CPU_MULTI, Math.max(1, workers), CPU_MULTI_QUEUE, true);
    }

    /** VANILLA pools: one per lane name for the whole process, as the static pools they replace. */
    private static final Map<String, ThreadPoolExecutor> VANILLA_POOLS = new ConcurrentHashMap<>();

    private final Spec spec;
    private final Settings settings;
    private final ThreadPoolExecutor executor;
    private final boolean shared;
    private final long created = System.nanoTime();
    private volatile boolean retired;

    final LongAdder submitted = new LongAdder(), rejected = new LongAdder(), cancelled = new LongAdder(),
        completed = new LongAdder(), failed = new LongAdder(), stolen = new LongAdder(), busyNanos = new LongAdder(),
        submitNanos = new LongAdder(), parallelCalls = new LongAdder(), parallelInline = new LongAdder(),
        rangesByCaller = new LongAdder(), rangesByHelpers = new LongAdder(), helpersRejected = new LongAdder(),
        helpersUnused = new LongAdder();
    final LatencyHistogram queueWait = new LatencyHistogram(), runTime = new LatencyHistogram(),
        markerWait = new LatencyHistogram(), callerWait = new LatencyHistogram();

    ComputeLane(Spec spec, Settings settings) {
        this.spec = spec;
        this.settings = settings;
        if (settings.mode() == ComputeMode.VANILLA) {
            this.executor = VANILLA_POOLS.computeIfAbsent(spec.name() + "/" + settings.workers(), k ->
                new ThreadPoolExecutor(settings.workers(), settings.workers(), 0L, TimeUnit.MILLISECONDS,
                    new LinkedBlockingQueue<>(), factory(spec.threadName(), INHERIT)));
            this.shared = true;
        } else {
            BlockingQueue<Runnable> queue = new ArrayBlockingQueue<>(settings.queueCapacity());
            // Threads stay once started (parked while idle): a timeout would make the server thread create them again
            // on the next plan. A retired lane's threads exit when its queue is empty.
            this.executor = new ThreadPoolExecutor(settings.workers(), settings.workers(), 0L, TimeUnit.MILLISECONDS, queue,
                factory(spec.threadName(), settings.lowPriority() ? Thread.NORM_PRIORITY - 1 : INHERIT));
            this.shared = false;
        }
    }

    /** Thread priority left as the creating thread's, as {@code Executors.newFixedThreadPool} with a plain factory did. */
    private static final int INHERIT = -1;

    private static ThreadFactory factory(String name, int priority) {
        return runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            if (priority != INHERIT) thread.setPriority(priority);
            return thread;
        };
    }

    public Spec spec() { return spec; }

    public Settings settings() { return settings; }

    public ComputeMode mode() { return settings.mode(); }

    /**
     * Queues {@code work}. VANILLA always accepts. CPU_MULTI returns null when the queue is full or the lane was
     * retired: the caller keeps the work and tries again later (backpressure), it never blocks here.
     */
    public <T> Ticket<T> submit(Supplier<T> work) {
        long t0 = System.nanoTime();
        Ticket<T> ticket = new Ticket<>(this, work, t0);
        try {
            if (shared) executor.execute(ticket);
            else {
                if (retired) {
                    rejected.increment();
                    return null;
                }
                try {
                    executor.execute(ticket);
                } catch (RejectedExecutionException full) {
                    rejected.increment();
                    return null;
                }
            }
            submitted.increment();
            return ticket;
        } finally {
            submitNanos.add(System.nanoTime() - t0);
        }
    }

    /** True when {@link #submit} would accept work now (VANILLA always; CPU_MULTI while its queue has room). */
    public boolean hasRoom() {
        return shared || !retired && executor.getQueue().remainingCapacity() > 0;
    }

    /** Records how long a caller waited for a ticket of this lane at a point where it needed the result. */
    public void recordMarkerWait(long nanos) { markerWait.record(nanos); }

    /** The work of one index range [from, to) of {@link #forRanges}. */
    @FunctionalInterface
    public interface RangeBody {
        void run(int from, int to);
    }

    /**
     * Runs {@code body} over [0, n) and returns when every index ran, with the ranges' writes visible to the caller;
     * rethrows the first failure (the other ranges still finish or are skipped). VANILLA: one range, on the caller.
     * CPU_MULTI: up to {@code 16 × (workers + 1)} contiguous ranges, small so the caller never waits long for a range a
     * helper took; helpers are offered to the pool (refused ones are simply not used) and run at normal priority while
     * they serve the caller; the caller takes ranges too, so it never waits for a range nobody started.
     */
    public void forRanges(int n, RangeBody body) {
        if (n <= 0) return;
        parallelCalls.increment();
        int helpers = settings.mode() == ComputeMode.CPU_MULTI && !retired ? settings.workers() : 0;
        int ranges = Math.min(n, (helpers + 1) * 16);
        if (helpers == 0 || ranges <= 1) {
            parallelInline.increment();
            body.run(0, n);
            rangesByCaller.increment();
            return;
        }
        Job job = new Job(n, ranges, body);
        Runnable[] offered = new Runnable[Math.min(helpers, ranges - 1)];
        for (int i = 0; i < offered.length; i++) {
            Runnable helper = job::help;
            try {
                executor.execute(helper);
                offered[i] = helper;
            } catch (RejectedExecutionException full) {
                helpersRejected.increment();
                break;
            }
        }
        job.work(true);
        // Every range is taken: helpers still queued would find nothing to do; free their queue slots for real work.
        for (Runnable helper : offered) if (helper != null && executor.remove(helper)) helpersUnused.increment();
        long t0 = System.nanoTime();
        job.await();
        callerWait.record(System.nanoTime() - t0);
        Throwable failure = job.failure;
        if (failure instanceof RuntimeException e) throw e;
        if (failure instanceof Error e) throw e;
        if (failure != null) throw new IllegalStateException(failure);
    }

    private final class Job {
        final int n, ranges;
        final RangeBody body;
        final AtomicInteger next = new AtomicInteger(), done = new AtomicInteger();
        volatile Throwable failure;

        Job(int n, int ranges, RangeBody body) { this.n = n; this.ranges = ranges; this.body = body; }

        void help() {
            long t0 = System.nanoTime();
            Thread self = Thread.currentThread();
            int priority = self.getPriority();
            // The caller (the server thread at a marker) waits for the ranges a helper takes: serve it at normal priority.
            if (priority < Thread.NORM_PRIORITY) self.setPriority(Thread.NORM_PRIORITY);
            try {
                work(false);
            } finally {
                if (self.getPriority() != priority) self.setPriority(priority);
                busyNanos.add(System.nanoTime() - t0);
            }
        }

        void work(boolean caller) {
            for (int r; (r = next.getAndIncrement()) < ranges; ) {
                try {
                    if (failure == null) body.run((int) ((long) r * n / ranges), (int) ((long) (r + 1) * n / ranges));
                } catch (Throwable t) {
                    synchronized (this) { if (failure == null) failure = t; }
                } finally {
                    (caller ? rangesByCaller : rangesByHelpers).increment();
                    if (done.incrementAndGet() == ranges) synchronized (this) { notifyAll(); }
                }
            }
        }

        void await() {
            if (done.get() == ranges) return;
            boolean interrupted = false;
            synchronized (this) {
                while (done.get() < ranges) {
                    try {
                        wait();   // the last range notifies under this monitor: no lost wake-up
                    } catch (InterruptedException e) {
                        interrupted = true;
                    }
                }
            }
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    /**
     * Stops taking new work (mode switch or server stop). Work already accepted still runs and completes its tickets;
     * idle threads exit. The process-wide VANILLA pools are never shut down, as before the engine.
     */
    void retire() {
        retired = true;
        if (!shared) executor.shutdown();
    }

    /** Server stopped: queued tickets of this lane are cancelled (CPU_MULTI; VANILLA tickets are cancelled by their owners). */
    void cancelQueued() {
        if (shared) return;
        List<Runnable> queued = new ArrayList<>();
        executor.getQueue().drainTo(queued);
        for (Runnable r : queued) if (r instanceof Ticket<?> t) t.cancel();
    }

    /** True once retired and every accepted task finished (CPU_MULTI); VANILLA lanes never terminate. */
    boolean terminated() { return !shared && executor.isTerminated(); }

    public int pending() { return executor.getQueue().size(); }

    public int active() { return executor.getActiveCount(); }

    /** Share of the workers' time spent running work since the lane was created (0..1). */
    public double utilization() {
        double wall = (System.nanoTime() - created) * (double) settings.workers();
        return wall <= 0 ? 0 : Math.min(1, busyNanos.sum() / wall);
    }

    /** Lines for {@code /calamidade terrain stats}. */
    public List<String> describe() {
        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT,
            "compute %s: %s, %d workers%s, queue %s · %d pending · %d running · utilization %.1f %%",
            spec.name(), settings.mode(), settings.workers(), settings.lowPriority() ? " (low priority)" : "",
            settings.queueCapacity() < 0 ? "unbounded" : String.valueOf(settings.queueCapacity()), pending(), active(),
            utilization() * 100));
        long subs = submitted.sum();
        lines.add(String.format(Locale.ROOT,
            "  tasks: %d accepted · %d refused (queue full) · %d cancelled · %d run here · %d done · %d failed · submit %.1f µs avg",
            subs, rejected.sum(), cancelled.sum(), stolen.sum(), completed.sum(), failed.sum(),
            subs + rejected.sum() == 0 ? 0 : submitNanos.sum() / 1e3 / (subs + rejected.sum())));
        lines.add("  queue wait " + ms(queueWait) + " · run " + ms(runTime) + " · wait at the marker " + ms(markerWait));
        if (parallelCalls.sum() > 0)
            lines.add(String.format(Locale.ROOT,
                "  split work: %d calls (%d on the caller only) · ranges %d by the caller, %d by helpers · helpers %d refused, %d never started · caller wait %s",
                parallelCalls.sum(), parallelInline.sum(), rangesByCaller.sum(), rangesByHelpers.sum(),
                helpersRejected.sum(), helpersUnused.sum(), ms(callerWait)));
        return lines;
    }

    private static String ms(LatencyHistogram h) {
        if (h.count() == 0) return "(none)";
        return String.format(Locale.ROOT, "p50 %.2f / p95 %.2f / p99 %.2f ms (n %d)", h.percentile(.5) / 1e6,
            h.percentile(.95) / 1e6, h.percentile(.99) / 1e6, h.count());
    }

    /**
     * Queued work with its result. Cancellation and {@link #runHere} race safely with the worker through one state
     * word: exactly one of them takes a queued ticket.
     */
    public static final class Ticket<T> implements Runnable {
        private static final int QUEUED = 0, RUNNING = 1, DONE = 2, CANCELLED = 3;
        private final ComputeLane lane;
        private final Supplier<T> work;
        private final long queuedAt;
        private final AtomicInteger state = new AtomicInteger(QUEUED);
        private final CompletableFuture<T> future = new CompletableFuture<>();

        Ticket(ComputeLane lane, Supplier<T> work, long queuedAt) {
            this.lane = lane; this.work = work; this.queuedAt = queuedAt;
        }

        public CompletableFuture<T> future() { return future; }

        public ComputeLane lane() { return lane; }

        /** True while no thread has started the work. */
        public boolean queued() { return state.get() == QUEUED; }

        @Override
        public void run() {
            if (!state.compareAndSet(QUEUED, RUNNING)) return;
            long start = System.nanoTime();
            lane.queueWait.record(start - queuedAt);
            execute(work, start, true);
        }

        /** Counters are updated before the future completes, so a caller that saw the result sees them too. */
        private void execute(Supplier<T> what, long start, boolean worker) {
            T value = null;
            Throwable failure = null;
            try {
                value = what.get();
            } catch (Throwable t) {
                failure = t;
            }
            long nanos = System.nanoTime() - start;
            lane.runTime.record(nanos);
            if (worker) lane.busyNanos.add(nanos);
            (failure == null ? lane.completed : lane.failed).increment();
            state.set(DONE);
            if (failure == null) future.complete(value);
            else future.completeExceptionally(failure);
        }

        /**
         * Cancels the ticket: its future is cancelled (as {@code CompletableFuture.cancel(false)} did before the engine)
         * and, if no thread started it, the work never runs (CPU_MULTI also takes it out of the queue). True when the
         * work will not run.
         */
        public boolean cancel() {
            future.cancel(false);
            if (!state.compareAndSet(QUEUED, CANCELLED)) return false;
            lane.cancelled.increment();
            if (!lane.shared) lane.executor.remove(this);
            return true;
        }

        /**
         * Runs the work on the calling thread if no worker started it yet (CPU_MULTI only), using {@code here} instead of
         * the queued supplier (it must compute the same result, for example the same work split with
         * {@link ComputeLane#forRanges}). True when it ran here; false when a worker has it (wait for the future) or the
         * lane is VANILLA.
         */
        public boolean runHere(Supplier<T> here) {
            if (lane.shared || !state.compareAndSet(QUEUED, RUNNING)) return false;
            lane.executor.remove(this);
            lane.stolen.increment();
            long start = System.nanoTime();
            lane.queueWait.record(start - queuedAt);
            execute(here, start, false);
            return true;
        }
    }
}
