package dev.calamidade_awakening.compute;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * 0.21.x: pure tests of the Calamidade Compute Engine's lanes. VANILLA keeps the pool of before; CPU_MULTI keeps its
 * queue bounded, cancels and takes back queued work exactly once, splits work without losing, repeating or deadlocking
 * (saturated pools, failures, several callers), switches and stops safely. Each blocking step has a watchdog.
 */
public final class ComputeExecutorCheck {
    private static final ComputeLane.Spec SPEC = new ComputeLane.Spec("check", "Calamidade check worker", 2);

    public static void main(String[] args) { run(); }

    public static void run() {
        Thread watchdog = watchdog(60);
        try {
            settings();
            vanilla();
            bounded();
            cancel();
            runHere();
            ranges();
            saturated();
            failures();
            concurrentCallers();
            retire();
            engine();
            histogram();
        } finally {
            watchdog.interrupt();
            ComputeEngine.stopAll();
        }
        System.out.println("ComputeExecutorCheck PASS");
        // 0.21.x: the /autobenchmark text and numbers ride along with the compute tests.
        dev.calamidade_awakening.bench.BenchReportCheck.run();
        dev.calamidade_awakening.bench.ClientProbeTargetsCheck.run();
    }

    private static void settings() {
        var v = ComputeLane.settings(SPEC, ComputeMode.VANILLA, 6, 12);
        require(v.workers() == 2 && v.queueCapacity() < 0 && !v.lowPriority(), "VANILLA keeps its size and unbounded queue");
        require(ComputeLane.settings(SPEC, ComputeMode.AUTO, 6, 12).equals(v), "AUTO runs as VANILLA");
        require(ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 0, 12).workers() == 4, "budget on 12 processors (i5-11400F): 4");
        require(ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 0, 32).workers() == 4, "budget never above 4");
        require(ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 0, 4).workers() == 2, "budget never below the VANILLA size");
        require(ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 16, 12).workers() == 8, "request capped at 8");
        require(ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 16, 4).workers() == 3, "request capped at cpus - 1");
        require(ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 5, 2).workers() == 1, "at least one worker");
        var m = ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 0, 12);
        require(m.queueCapacity() == ComputeLane.CPU_MULTI_QUEUE && m.lowPriority(), "CPU_MULTI: bounded queue, low priority");
    }

    private static void vanilla() {
        var settings = ComputeLane.settings(SPEC, ComputeMode.VANILLA, 0, 12);
        ComputeLane a = new ComputeLane(SPEC, settings), b = new ComputeLane(SPEC, settings);
        List<ComputeLane.Ticket<Thread>> tickets = new ArrayList<>();
        for (int i = 0; i < 500; i++) tickets.add(a.submit(Thread::currentThread));
        for (var t : tickets) {
            require(t != null, "VANILLA never refuses");
            Thread thread = t.future().join();
            require(thread.getName().equals("Calamidade check worker") && thread.isDaemon(), "VANILLA threads as before: " + thread);
        }
        require(b.submit(Thread::currentThread).future().join().getName().equals("Calamidade check worker"), "shared pool");
        // Priority: inherited from the thread that creates the pool's threads (the server thread in game, priority 8
        // on machines with more than 4 processors), as Executors.newFixedThreadPool with a plain factory did.
        ComputeLane.Spec raised = new ComputeLane.Spec("check priority", "Calamidade check priority", 1);
        Thread[] seen = new Thread[1];
        Thread creator = new Thread(() -> seen[0] = new ComputeLane(raised, ComputeLane.settings(raised, ComputeMode.VANILLA, 0, 12))
            .submit(Thread::currentThread).future().join(), "check server thread");
        creator.setPriority(8);
        creator.start();
        try { creator.join(20_000); } catch (InterruptedException e) { throw new AssertionError(e); }
        require(seen[0] != null && seen[0].getPriority() == 8, "VANILLA workers inherit the creating thread's priority: " + seen[0]);
        // A cancelled ticket is skipped when a worker reaches it (as a cancelled supplyAsync).
        CountDownLatch gate = new CountDownLatch(1);
        AtomicInteger ran = new AtomicInteger();
        List<ComputeLane.Ticket<Integer>> block = new ArrayList<>();
        for (int i = 0; i < 2; i++) block.add(a.submit(() -> { await(gate); return 0; }));
        var victim = a.submit(() -> ran.incrementAndGet());
        require(victim.cancel() && victim.future().isCancelled(), "VANILLA cancel marks the ticket");
        require(!victim.runHere(() -> 1), "VANILLA never runs a ticket on the caller");
        gate.countDown();
        for (var t : block) t.future().join();
        a.submit(() -> 0).future().join();
        a.submit(() -> 0).future().join();
        require(ran.get() == 0, "cancelled VANILLA work never runs");
        a.forRanges(10, (from, to) -> require(from == 0 && to == 10 && Thread.currentThread().getName().startsWith("main"),
            "VANILLA runs split work as one range on the caller"));
        a.retire();
        require(a.submit(() -> 1).future().join() == 1, "the VANILLA pool is never shut down");
    }

    private static void bounded() {
        ComputeLane lane = new ComputeLane(SPEC, ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 2, 12));
        CountDownLatch gate = new CountDownLatch(1), started = new CountDownLatch(2);
        List<ComputeLane.Ticket<Integer>> accepted = new ArrayList<>();
        for (int i = 0; i < 2; i++) accepted.add(lane.submit(() -> { started.countDown(); await(gate); return 1; }));
        await(started);
        for (int i = 0; i < ComputeLane.CPU_MULTI_QUEUE; i++) {
            var t = lane.submit(() -> 1);
            require(t != null, "queue accepts up to its capacity: " + i);
            accepted.add(t);
        }
        require(lane.pending() == ComputeLane.CPU_MULTI_QUEUE, "queue full");
        require(lane.submit(() -> 1) == null && lane.rejected.sum() == 1, "a full queue refuses without blocking");
        gate.countDown();
        int sum = 0;
        for (var t : accepted) sum += t.future().join();
        require(sum == accepted.size() && lane.completed.sum() == accepted.size(), "everything accepted completes");
        Thread worker = lane.submit(Thread::currentThread).future().join();
        require(worker.getPriority() == Thread.NORM_PRIORITY - 1 && worker.isDaemon(), "CPU_MULTI workers: low priority daemons");
        lane.retire();
    }

    private static void cancel() {
        ComputeLane lane = new ComputeLane(SPEC, ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 1, 12));
        CountDownLatch gate = new CountDownLatch(1), started = new CountDownLatch(1);
        var blocker = lane.submit(() -> { started.countDown(); await(gate); return 0; });
        await(started);
        AtomicInteger ran = new AtomicInteger();
        var victim = lane.submit(ran::incrementAndGet);
        require(lane.pending() == 1, "one queued");
        require(victim.cancel() && victim.future().isCancelled(), "a queued ticket cancels");
        require(lane.pending() == 0, "cancel takes it out of the queue");
        require(!victim.cancel() && !victim.runHere(() -> 9), "a cancelled ticket cannot be cancelled or run again");
        require(!blocker.cancel(), "a running ticket is not stopped by cancel");
        var takeBack = lane.submit(() -> -1);
        require(takeBack.runHere(() -> 7) && takeBack.future().join() == 7 && lane.pending() == 0 && lane.stolen.sum() == 1,
            "a queued ticket is taken back by the caller and leaves the queue");
        require(!takeBack.runHere(() -> 8) && !takeBack.cancel(), "a ticket taken back runs once");
        gate.countDown();
        require(blocker.future().isCancelled(), "its future reads cancelled, as before");
        lane.submit(() -> 0).future().join();
        require(ran.get() == 0 && lane.cancelled.sum() == 1, "cancelled work never ran");
        lane.retire();
    }

    /** A queued ticket runs exactly once: on a worker or on the caller, never both, under races. */
    private static void runHere() {
        ComputeLane lane = new ComputeLane(SPEC, ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 2, 12));
        int n = 4000;
        AtomicIntegerArray runs = new AtomicIntegerArray(n);
        AtomicInteger here = new AtomicInteger(), refused = new AtomicInteger();
        Random random = new Random(5);
        for (int i = 0; i < n; i++) {
            int id = i;
            var t = lane.submit(() -> { runs.incrementAndGet(id); return id; });
            if (t == null) {
                refused.incrementAndGet();
                runs.incrementAndGet(id);
                continue;
            }
            if (random.nextInt(3) == 0) {
                boolean took = t.runHere(() -> { runs.incrementAndGet(id); here.incrementAndGet(); return id; });
                require(t.future().join() == id, "result of ticket " + id);
                require(!took || t.lane().stolen.sum() > 0, "counted");
            }
        }
        lane.retire();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!lane.terminated() && System.nanoTime() < deadline) Thread.onSpinWait();
        require(lane.terminated(), "retired lane finishes its accepted work");
        for (int i = 0; i < n; i++) require(runs.get(i) == 1, "ticket " + i + " ran " + runs.get(i) + " times");
        System.out.println("  exactly once on " + n + " tickets (" + here.get() + " taken back by the caller, " + refused.get() + " refused)");
    }

    /** Every index of [0, n) runs exactly once, and the writes of helpers are visible to the caller. */
    private static void ranges() {
        ComputeLane lane = new ComputeLane(SPEC, ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 4, 12));
        Random random = new Random(9);
        for (int round = 0; round < 400; round++) {
            int n = random.nextInt(round < 20 ? 3 : 2000);
            int[] hits = new int[n];   // plain writes: visibility comes from forRanges
            lane.forRanges(n, (from, to) -> { for (int i = from; i < to; i++) hits[i]++; });
            for (int i = 0; i < n; i++) require(hits[i] == 1, "round " + round + " index " + i + " ran " + hits[i] + " times");
        }
        // On a busy runner the caller can finish every short round before a helper wakes (seen once on CI, docs-only
        // commit 3939f12). Correctness is checked above; to show that helpers do take ranges, give them longer rounds,
        // bounded in time, until one does.
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (lane.rangesByHelpers.sum() == 0 && System.nanoTime() < until) {
            int n = 20_000;
            long[] sink = new long[n];
            lane.forRanges(n, (from, to) -> {
                for (int i = from; i < to; i++) {
                    long x = i;
                    for (int k = 0; k < 200; k++) x = x * 6364136223846793005L + 1442695040888963407L;
                    sink[i] += x;
                }
            });
        }
        require(lane.rangesByHelpers.sum() > 0, "helpers took part");
        int[] priorities = new int[64];
        AtomicInteger k = new AtomicInteger();
        for (int round = 0; round < 20; round++)
            lane.forRanges(4000, (from, to) -> {
                if (!Thread.currentThread().getName().startsWith("main")) {
                    int i = k.getAndIncrement();
                    if (i < priorities.length) priorities[i] = Thread.currentThread().getPriority();
                }
                for (long spin = System.nanoTime(); System.nanoTime() - spin < 2_000; ) Thread.onSpinWait();
            });
        for (int i = 0; i < Math.min(k.get(), priorities.length); i++)
            require(priorities[i] == Thread.NORM_PRIORITY, "helpers serve the caller at normal priority: " + priorities[i]);
        Thread after = lane.submit(Thread::currentThread).future().join();
        require(after.getPriority() == Thread.NORM_PRIORITY - 1, "a helper goes back to low priority afterwards");
        lane.retire();
    }

    /** A pool whose workers are all busy, or whose queue is full, leaves the caller doing the work alone. */
    private static void saturated() {
        ComputeLane lane = new ComputeLane(SPEC, ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 2, 12));
        CountDownLatch gate = new CountDownLatch(1), started = new CountDownLatch(2);
        for (int i = 0; i < 2; i++) lane.submit(() -> { started.countDown(); await(gate); return 0; });
        await(started);
        for (int i = 0; i < ComputeLane.CPU_MULTI_QUEUE; i++) lane.submit(() -> 0);
        AtomicInteger sum = new AtomicInteger();
        long t0 = System.nanoTime();
        lane.forRanges(1000, (from, to) -> sum.addAndGet(to - from));
        require(sum.get() == 1000 && System.nanoTime() - t0 < TimeUnit.SECONDS.toNanos(5), "saturated pool: caller finishes alone");
        require(lane.helpersRejected.sum() > 0, "helpers refused by the full queue are not waited for");
        // Queue not full but workers busy: helpers wait in the queue; the caller still finishes alone.
        ComputeLane busy = new ComputeLane(SPEC, ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 2, 12));
        CountDownLatch gate2 = new CountDownLatch(1), started2 = new CountDownLatch(2);
        for (int i = 0; i < 2; i++) busy.submit(() -> { started2.countDown(); await(gate2); return 0; });
        await(started2);
        AtomicInteger sum2 = new AtomicInteger();
        busy.forRanges(1000, (from, to) -> sum2.addAndGet(to - from));
        require(sum2.get() == 1000, "busy workers: caller finishes alone");
        gate.countDown();
        gate2.countDown();
        lane.retire();
        busy.retire();
    }

    private static void failures() {
        ComputeLane lane = new ComputeLane(SPEC, ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 3, 12));
        for (int round = 0; round < 50; round++) {
            int bad = round * 7 % 100;
            AtomicInteger ran = new AtomicInteger();
            try {
                lane.forRanges(100, (from, to) -> {
                    ran.addAndGet(to - from);
                    if (from <= bad && bad < to) throw new IllegalArgumentException("bad " + bad);
                });
                throw new AssertionError("ComputeExecutorCheck: failure not rethrown");
            } catch (IllegalArgumentException expected) {
                require(expected.getMessage().equals("bad " + bad), "the failure itself is rethrown");
            }
            // The lane is still usable after a failure.
            AtomicInteger after = new AtomicInteger();
            lane.forRanges(100, (from, to) -> after.addAndGet(to - from));
            require(after.get() == 100, "usable after a failure");
        }
        var failed = lane.submit(() -> { throw new IllegalStateException("plan failed"); });
        boolean seen = false;
        try { failed.future().join(); } catch (RuntimeException e) { seen = e.getCause() instanceof IllegalStateException; }
        require(seen && lane.failed.sum() == 1, "a failing ticket completes exceptionally and is counted (" + seen + ", " + lane.failed.sum() + ")");
        lane.retire();
    }

    /** Several threads split work on one lane at once, while tickets run on it (no deadlock, nothing lost). */
    private static void concurrentCallers() {
        ComputeLane lane = new ComputeLane(SPEC, ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 2, 12));
        List<Thread> callers = new ArrayList<>();
        AtomicInteger errors = new AtomicInteger();
        for (int c = 0; c < 4; c++) {
            int seed = c;
            Thread t = new Thread(() -> {
                Random random = new Random(seed);
                for (int round = 0; round < 300; round++) {
                    int n = 1 + random.nextInt(500);
                    AtomicIntegerArray hits = new AtomicIntegerArray(n);
                    lane.forRanges(n, (from, to) -> { for (int i = from; i < to; i++) hits.incrementAndGet(i); });
                    for (int i = 0; i < n; i++) if (hits.get(i) != 1) errors.incrementAndGet();
                    if (round % 10 == 0) {
                        var ticket = lane.submit(() -> 1);
                        if (ticket != null) ticket.future().join();
                    }
                }
            });
            t.start();
            callers.add(t);
        }
        for (Thread t : callers) {
            try { t.join(TimeUnit.SECONDS.toMillis(30)); } catch (InterruptedException e) { throw new AssertionError(e); }
            require(!t.isAlive(), "caller finished (no deadlock)");
        }
        require(errors.get() == 0, "no index lost or repeated with concurrent callers");
        lane.retire();
    }

    private static void retire() {
        ComputeLane lane = new ComputeLane(SPEC, ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 1, 12));
        CountDownLatch gate = new CountDownLatch(1), started = new CountDownLatch(1);
        var running = lane.submit(() -> { started.countDown(); await(gate); return 1; });
        await(started);
        var queued = lane.submit(() -> 2);
        lane.retire();
        require(lane.submit(() -> 3) == null, "a retired lane refuses new work");
        AtomicInteger sum = new AtomicInteger();
        lane.forRanges(100, (from, to) -> sum.addAndGet(to - from));
        require(sum.get() == 100 && lane.parallelInline.sum() == 1, "a retired lane splits nothing: the caller runs it");
        gate.countDown();
        require(running.future().join() == 1 && queued.future().join() == 2, "work accepted before retiring completes");
        // Stop: queued work is cancelled, running work completes.
        ComputeLane stopping = new ComputeLane(SPEC, ComputeLane.settings(SPEC, ComputeMode.CPU_MULTI, 1, 12));
        CountDownLatch gate2 = new CountDownLatch(1), started2 = new CountDownLatch(1);
        var busy = stopping.submit(() -> { started2.countDown(); await(gate2); return 1; });
        await(started2);
        AtomicInteger ran = new AtomicInteger();
        var dropped = stopping.submit(ran::incrementAndGet);
        stopping.cancelQueued();
        stopping.retire();
        gate2.countDown();
        require(busy.future().join() == 1 && dropped.future().isCancelled(), "stop cancels queued work only");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!stopping.terminated() && System.nanoTime() < deadline) Thread.onSpinWait();
        require(stopping.terminated() && ran.get() == 0, "stopped lane terminates without running dropped work");
    }

    private static void engine() {
        ComputeEngine.stopAll();
        ComputeLane.Spec spec = new ComputeLane.Spec("engine check", "Calamidade engine check", 1);
        ComputeLane a = ComputeEngine.lane(spec, ComputeMode.VANILLA, 0);
        require(ComputeEngine.lane(spec, ComputeMode.VANILLA, 3) == a, "VANILLA ignores the worker request: same lane");
        require(ComputeEngine.lane(spec, ComputeMode.AUTO, 0) == a, "AUTO is VANILLA: same lane");
        ComputeLane b = ComputeEngine.lane(spec, ComputeMode.CPU_MULTI, 1);
        require(b != a && b.mode() == ComputeMode.CPU_MULTI && b.settings().workers() == 1, "switch to CPU_MULTI");
        CountDownLatch gate = new CountDownLatch(1), started = new CountDownLatch(1);
        List<ComputeLane.Ticket<Integer>> inFlight = new ArrayList<>();
        inFlight.add(b.submit(() -> { started.countDown(); await(gate); return 5; }));
        await(started);
        inFlight.add(b.submit(() -> 5));
        inFlight.add(b.submit(() -> 5));
        // A worker change makes a new lane; with one processor every request is one worker, so switch the mode instead.
        boolean oneCpu = Runtime.getRuntime().availableProcessors() <= 2;
        ComputeLane c = oneCpu ? ComputeEngine.lane(spec, ComputeMode.VANILLA, 0) : ComputeEngine.lane(spec, ComputeMode.CPU_MULTI, 2);
        require(c != b, "worker or mode change: new lane");
        require(b.submit(() -> 1) == null, "the old lane takes no new work");
        require(c.submit(() -> 7).future().join() == 7, "the new lane works while the old one finishes");
        require(inFlight.get(2).runHere(() -> 5), "a ticket of the old lane can still be taken back by its owner");
        gate.countDown();
        for (var t : inFlight) require(t.future().join() == 5, "work of the old lane completes after the switch");
        require(ComputeEngine.lane(spec, ComputeMode.VANILLA, 0).mode() == ComputeMode.VANILLA, "back to VANILLA");
        require(String.join("\n", ComputeEngine.describe()).contains("mode switches"), "switches reported");
        ComputeEngine.stopAll();
        require(ComputeEngine.describe().isEmpty() || !String.join("", ComputeEngine.describe()).contains("engine check"),
            "stopAll clears the lanes");
    }

    private static void histogram() {
        LatencyHistogram h = new LatencyHistogram();
        for (int i = 1; i <= 1000; i++) h.record(i * 1000L);   // 1 µs .. 1 ms
        long p50 = h.percentile(.5), p99 = h.percentile(.99);
        require(p50 >= 500_000 && p50 <= 500_000 * 1.2, "p50 within one bucket: " + p50);
        require(p99 >= 990_000 && p99 <= 990_000 * 1.2, "p99 within one bucket: " + p99);
        require(h.count() == 1000, "count");
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(20, TimeUnit.SECONDS)) throw new AssertionError("ComputeExecutorCheck: latch timed out");
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }

    private static Thread watchdog(int seconds) {
        Thread main = Thread.currentThread();
        Thread t = new Thread(() -> {
            try {
                Thread.sleep(TimeUnit.SECONDS.toMillis(seconds));
                System.err.println("ComputeExecutorCheck: watchdog fired, probable deadlock; thread dump:");
                Thread.getAllStackTraces().forEach((th, st) -> {
                    System.err.println(th);
                    for (StackTraceElement e : st) System.err.println("    at " + e);
                });
                Runtime.getRuntime().halt(3);
            } catch (InterruptedException done) {
                // finished in time
            }
        }, "ComputeExecutorCheck watchdog");
        t.setDaemon(true);
        t.start();
        return t;
    }

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError("ComputeExecutorCheck: " + what);
    }
}
