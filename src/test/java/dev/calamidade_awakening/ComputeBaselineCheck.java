package dev.calamidade_awakening;

import dev.calamidade_awakening.api.ParticleMath;
import dev.calamidade_awakening.api.TerrainNoise;
import dev.calamidade_awakening.api.TerrainPlan;
import dev.calamidade_awakening.api.TerrainPlanner;
import dev.calamidade_awakening.api.v1.TerrainEdit;
import dev.calamidade_awakening.api.v1.TerrainPalette;
import dev.calamidade_awakening.api.v1.TerrainShape;
import dev.calamidade_awakening.terrain.GuardRules;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Calamidade Compute Engine, phase A (0.21.x experiment): CPU baselines of the engine's pure workloads, measured
 * outside Minecraft so they run on any machine with Java 21 and no GPU. It is a measurement, not a test: it never fails
 * on a number and is not part of {@code checkBudget}. Run with {@code ./gradlew computeBaseline}; results go to
 * {@code build/compute-baseline/<date>/} (summary.txt and samples.csv) and to standard output.
 *
 * <p>Measured: (1) terrain planner cost per plan, fast and reference paths, with allocation; (2) throughput of
 * independent plans on 1..N worker threads (the shape of the work that {@code TerrainWorks} already sends to its
 * planner pool); (3) the round-trip cost of handing one task to an executor and joining it, the floor below which
 * parallelism cannot pay; (4) analytic particle motion and value-noise throughput, sequential versus split across
 * threads, to find the batch size where splitting starts to win; (5, phase B) the per-position work of the terrain
 * protection check before and after resolving spawn protection once and matching kept positions without a hash set,
 * with stand-ins for the vanilla calls (see {@link #guardStandIns}). Every case warms the JIT first and reports the
 * median, p95 and p99 of repeated samples. Numbers from shared cloud vCPUs are noisy: compare runs on the same machine.
 *
 * <p>System properties: {@code compute.reps} (samples per case, default 31), {@code compute.quick} (true: fewer and
 * smaller cases, for a smoke run), {@code compute.out} (output folder).
 */
public final class ComputeBaselineCheck {
    private static final int MIN_Y = -64, MAX_Y = 320;
    private static final int REPS = Integer.getInteger("compute.reps", 31);
    private static final boolean QUICK = Boolean.getBoolean("compute.quick");
    private static final List<String> SUMMARY = new ArrayList<>();
    private static final StringBuilder CSV = new StringBuilder("case,variant,threads,size,sample,ns\n");
    private static volatile double sink;

    private ComputeBaselineCheck() {}

    public static void main(String[] args) throws Exception {
        int cores = Runtime.getRuntime().availableProcessors();
        line("Calamidade Compute Engine baseline (phase A) | engine " + System.getProperty("engine.version", "?"));
        line("JVM " + System.getProperty("java.vm.name") + " " + Runtime.version() + " | " + System.getProperty("os.name")
            + " " + System.getProperty("os.arch") + " | logical CPUs " + cores + " | max heap "
            + Runtime.getRuntime().maxMemory() / (1 << 20) + " MiB | GC " + gcNames());
        line("reps " + REPS + (QUICK ? " (quick)" : "") + " | times in ms unless noted | p50/p95/p99 of the samples");
        line("");

        terrainPlans();
        terrainThroughput(cores);
        dispatchOverhead(cores);
        particleSplit(cores);
        noiseSplit(cores);
        guardStandIns();
        enginePlanSplit(cores);
        engineHandOff();
        engineMarker(cores);

        Path out = Path.of(System.getProperty("compute.out", "build/compute-baseline"))
            .resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
        Files.createDirectories(out);
        Files.write(out.resolve("summary.txt"), SUMMARY);
        Files.writeString(out.resolve("samples.csv"), CSV);
        System.out.println("Wrote " + out.toAbsolutePath());
    }

    // ------------------------------------------------------------------ 1. planner cost per plan

    private record Case(String name, TerrainEdit edit) {}

    private static List<Case> planCases() {
        List<Case> cases = new ArrayList<>();
        cases.add(new Case("crater r6", carve(TerrainShape.crater(6, 4), 0)));
        cases.add(new Case("sphere r12 shell2", carve(TerrainShape.sphere(12), 2)));
        if (!QUICK) {
            cases.add(new Case("rough sphere r16 shell2", carve(TerrainShape.sphere(16).rough(2, 3), 2)));
            cases.add(new Case("sphere r24 shell2", carve(TerrainShape.sphere(24), 2)));
            cases.add(new Case("sphere r32 shell2", carve(TerrainShape.sphere(32), 2)));
        }
        return cases;
    }

    private static TerrainEdit carve(TerrainShape shape, int shell) {
        var b = TerrainEdit.carve(shape).commitAt("impact");
        if (shell > 0) b.burn(TerrainPalette.burnt(), shell);
        return b.build();
    }

    private static TerrainPlanner.Request request(TerrainEdit edit, long seed) {
        return new TerrainPlanner.Request(edit, 0.5, 64, 0.5, 30f, 0f, seed, MIN_Y, MAX_Y, null);
    }

    private static void terrainPlans() {
        line("1. Terrain planner, one plan on one thread (TerrainPlanner.plan = fast path, planReference = classic)");
        line(String.format(Locale.ROOT, "%-26s %-9s %9s %9s %9s %9s %10s", "case", "path", "entries", "p50", "p95", "p99", "MiB alloc"));
        for (Case c : planCases()) {
            for (boolean fast : new boolean[] {true, false}) {
                Supplier<TerrainPlan> run = fast ? () -> TerrainPlanner.plan(request(c.edit, 42))
                    : () -> TerrainPlanner.planReference(request(c.edit, 42));
                int entries = run.get().total();
                long[] ns = sample("plan", c.name + "/" + (fast ? "fast" : "reference"), 1, entries, () -> sink += run.get().total());
                double alloc = allocatedMiB(() -> sink += run.get().total());
                line(String.format(Locale.ROOT, "%-26s %-9s %9d %9.3f %9.3f %9.3f %10.2f", c.name, fast ? "fast" : "reference",
                    entries, ms(pct(ns, 50)), ms(pct(ns, 95)), ms(pct(ns, 99)), alloc));
            }
        }
        line("");
    }

    // ------------------------------------------------------------------ 2. independent plans across threads

    private static void terrainThroughput(int cores) throws Exception {
        TerrainEdit edit = carve(TerrainShape.sphere(QUICK ? 12 : 24), 2);
        int jobs = QUICK ? 8 : 16;
        line("2. " + jobs + " independent plans (" + (QUICK ? "sphere r12" : "sphere r24") + " shell 2, distinct seeds), wall time"
            + " by worker count. TerrainWorks today uses min(2, cores-2) workers, at least 1 (= "
            + Math.max(1, Math.min(2, cores - 2)) + " here)");
        line(String.format(Locale.ROOT, "%-8s %9s %9s %9s %9s", "workers", "p50", "p95", "speedup", "efficiency"));
        double base = 0;
        for (int w : threadCounts(cores)) {
            ExecutorService pool = Executors.newFixedThreadPool(w, r -> {
                Thread t = new Thread(r, "compute-baseline");
                t.setDaemon(true);
                return t;
            });
            try {
                long[] ns = sample("throughput", "plans", w, jobs, () -> {
                    List<CompletableFuture<TerrainPlan>> all = new ArrayList<>(jobs);
                    for (int j = 0; j < jobs; j++) {
                        long seed = 1000 + j;
                        all.add(CompletableFuture.supplyAsync(() -> TerrainPlanner.plan(request(edit, seed)), pool));
                    }
                    for (var f : all) sink += f.join().total();
                });
                double p50 = ms(pct(ns, 50));
                if (w == 1) base = p50;
                line(String.format(Locale.ROOT, "%-8d %9.2f %9.2f %8.2fx %8.0f%%", w, p50, ms(pct(ns, 95)), base / p50,
                    100 * base / p50 / w));
            } finally {
                pool.shutdownNow();
                pool.awaitTermination(5, TimeUnit.SECONDS);
            }
        }
        line("");
    }

    // ------------------------------------------------------------------ 3. dispatch overhead

    private static void dispatchOverhead(int cores) throws Exception {
        line("3. Hand-off cost: submit one trivial task and join it from the calling thread (microseconds)");
        line(String.format(Locale.ROOT, "%-34s %9s %9s %9s", "executor", "p50 us", "p95 us", "p99 us"));
        ExecutorService fixed = Executors.newFixedThreadPool(Math.max(1, Math.min(2, cores - 2)));
        try {
            dispatch("fixed pool (TerrainWorks shape)", fixed);
            dispatch("ForkJoinPool.commonPool", ForkJoinPool.commonPool());
            ForkJoinPool fj = new ForkJoinPool(Math.max(1, cores - 1));
            try { dispatch("ForkJoinPool(cores-1) (vanilla Worker-Main shape)", fj); } finally { fj.shutdownNow(); }
        } finally {
            fixed.shutdownNow();
        }
        line("A task shorter than a few of these round trips loses time when it is handed to another thread.");
        line("");
    }

    private static void dispatch(String name, ExecutorService pool) {
        int batch = 2000;
        long[] ns = sample("dispatch", name, 1, batch, () -> {
            for (int i = 0; i < batch; i++) {
                int v = i;
                sink += CompletableFuture.supplyAsync(() -> v, pool).join();
            }
        });
        line(String.format(Locale.ROOT, "%-34s %9.2f %9.2f %9.2f", name, pct(ns, 50) / 1e3 / batch, pct(ns, 95) / 1e3 / batch,
            pct(ns, 99) / 1e3 / batch));
    }

    // ------------------------------------------------------------------ 4. split a batch across threads

    private static void particleSplit(int cores) throws Exception {
        line("4a. Analytic particle motion (ParticleMath.ballistic): one batch, sequential vs split in equal parts");
        splitTable(cores, QUICK ? new int[] {1_000, 10_000} : new int[] {256, 2_048, 16_384, 131_072}, (from, to) -> {
            double[] m = new double[6];
            double acc = 0;
            for (int i = from; i < to; i++) {
                ParticleMath.ballistic(i * 1e-4, 1.5, 1, 2, 3, 0, -9.8, 0, m);
                acc += m[1];
            }
            return acc;
        });
    }

    private static void noiseSplit(int cores) throws Exception {
        line("4b. Terrain value noise (TerrainNoise.fbm): one batch of samples, sequential vs split in equal parts");
        splitTable(cores, QUICK ? new int[] {1_000, 10_000} : new int[] {512, 4_096, 32_768, 262_144}, (from, to) -> {
            double acc = 0;
            for (int i = from; i < to; i++) acc += TerrainNoise.fbm(i * 0.37, (i & 63) * 0.21, (i >> 6) * 0.13, 1234);
            return acc;
        });
    }

    // ------------------------------------------------------------------ 5. protection check stand-ins (phase B)

    /** A planned position with vanilla's BlockPos packing (26 bits x, 26 bits z, 12 bits y). */
    private record Pos(int x, int y, int z) {
        long asLong() { return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | (y & 0xFFFL); }
    }

    /**
     * The per-position work of {@code TerrainGuard.check} on the positions of a real r24 plan, outside the game. The
     * vanilla calls are stand-ins written from the documented shape of {@code DedicatedServer.isUnderSpawnProtection}
     * (dimension, operator list not empty, operator lookup keyed by the player's UUID as a string, radius, a new spawn
     * position, Chebyshev distance): they show the order of magnitude of the repeated work, not the game's exact cost.
     * The in-game report now splits the guard time by phase, which is the real measurement.
     */
    private static void guardStandIns() {
        TerrainPlan plan = TerrainPlanner.plan(request(carve(TerrainShape.sphere(QUICK ? 12 : 24), 2), 42));
        List<Pos> positions = new ArrayList<>(plan.total());
        for (TerrainPlan.Section s : plan.sections())
            for (int i = 0; i < s.size(); i++) positions.add(new Pos(s.blockX(i), s.blockY(i), s.blockZ(i)));
        int n = positions.size();
        Map<String, Object> ops = new HashMap<>();
        ops.put(UUID.randomUUID().toString(), Boolean.TRUE);
        UUID player = UUID.randomUUID();
        int spawnX = 0, spawnY = 64, spawnZ = 0, radius = 16;   // the plan is centred near the spawn: both answers occur
        int[] borderBox = {-29_999_984, 29_999_984};

        line("5. Terrain protection check, per-position work on " + n + " planned positions (stand-ins for vanilla calls; phase B)");
        line(String.format(Locale.ROOT, "%-58s %9s %9s %9s", "variant", "p50", "p95", "p99"));
        long[] before = sample("guard", "rules/per-position spawn lookup", 1, n, () -> {
            int refused = 0;
            for (Pos p : positions) {
                if (p.x < borderBox[0] || p.x >= borderBox[1] || p.z < borderBox[0] || p.z >= borderBox[1]) { refused++; continue; }
                boolean underSpawn;
                if (ops.isEmpty() || ops.containsKey(player.toString()) || radius <= 0) underSpawn = false;
                else {
                    int[] spawn = new int[] {spawnX, spawnY, spawnZ};   // vanilla builds a new spawn position per call
                    underSpawn = Math.max(Math.abs(p.x - spawn[0]), Math.abs(p.z - spawn[2])) <= radius;
                }
                if (underSpawn) refused++;
            }
            sink += refused;
        });
        GuardRules.Spawn rule = GuardRules.Spawn.of(spawnX, spawnZ, radius);
        long[] after = sample("guard", "rules/spawn resolved once", 1, n, () -> {
            int refused = 0;
            for (Pos p : positions) {
                if (p.x < borderBox[0] || p.x >= borderBox[1] || p.z < borderBox[0] || p.z >= borderBox[1]) { refused++; continue; }
                if (rule.covers(p.x, p.z)) refused++;
            }
            sink += refused;
        });
        guardRow("rules: spawn lookup per position (before)", before);
        guardRow("rules: spawn resolved once (after)", after);

        List<Pos> keptAll = new ArrayList<>(positions);            // vanilla's Explosion copies the offered list
        List<Pos> keptMost = new ArrayList<>(positions);
        keptMost.remove(n / 2);                                     // one listener removed one position
        BitSet bits = new BitSet(n);                                // TerrainGuard sets one bit per allowed entry
        long[] hashAll = sample("guard", "match/hash set, nothing removed", 1, n, () -> sink += hashMatch(positions, keptAll, bits));
        long[] fastAll = sample("guard", "match/GuardRules, nothing removed", 1, n,
            () -> sink += GuardRules.keptByListeners(positions, keptAll, Pos::asLong, bits::set) + bits.length());
        long[] hashMost = sample("guard", "match/hash set, one removed", 1, n, () -> sink += hashMatch(positions, keptMost, bits));
        long[] fastMost = sample("guard", "match/GuardRules, one removed", 1, n,
            () -> sink += GuardRules.keptByListeners(positions, keptMost, Pos::asLong, bits::set) + bits.length());
        guardRow("matching, listeners removed nothing: hash set (before)", hashAll);
        guardRow("matching, listeners removed nothing: GuardRules (after)", fastAll);
        guardRow("matching, listeners removed one: hash set (before)", hashMost);
        guardRow("matching, listeners removed one: GuardRules (after)", fastMost);
        line("Not measured here: block reads, the offered list, the explosion events and their listeners (game only).");
        line("");
    }

    /** The matching as TerrainGuard did it before phase B: a set of the kept keys, then a lookup per offered entry. */
    private static int hashMatch(List<Pos> offered, List<Pos> kept, BitSet allowed) {
        LongOpenHashSet keys = new LongOpenHashSet(kept.size());
        for (Pos k : kept) keys.add(k.asLong());
        int removed = 0;
        for (int i = 0; i < offered.size(); i++) {
            if (keys.contains(offered.get(i).asLong())) allowed.set(i);
            else removed++;
        }
        return removed + allowed.length();
    }

    private static void guardRow(String name, long[] ns) {
        line(String.format(Locale.ROOT, "%-58s %9.3f %9.3f %9.3f", name, ms(pct(ns, 50)), ms(pct(ns, 95)), ms(pct(ns, 99))));
    }

    private interface Range { double run(int from, int to); }

    private static void splitTable(int cores, int[] sizes, Range work) throws Exception {
        int[] counts = threadCounts(cores);
        StringBuilder head = new StringBuilder(String.format(Locale.ROOT, "%-9s %11s", "items", "seq p50"));
        for (int w : counts) if (w > 1) head.append(String.format(Locale.ROOT, " %11s", w + "T p50"));
        line(head + "   (ms; speedup in brackets)");
        ForkJoinPool pool = new ForkJoinPool(counts[counts.length - 1]);
        try {
            for (int n : sizes) {
                long[] seq = sample("split", "seq", 1, n, () -> sink += work.run(0, n));
                double s50 = ms(pct(seq, 50));
                StringBuilder row = new StringBuilder(String.format(Locale.ROOT, "%-9d %11.4f", n, s50));
                for (int w : counts) {
                    if (w == 1) continue;
                    long[] par = sample("split", "par", w, n, () -> {
                        List<CompletableFuture<Double>> parts = new ArrayList<>(w);
                        for (int p = 0; p < w; p++) {
                            int from = (int) ((long) n * p / w), to = (int) ((long) n * (p + 1) / w);
                            parts.add(CompletableFuture.supplyAsync(() -> work.run(from, to), pool));
                        }
                        for (var f : parts) sink += f.join();
                    });
                    double p50 = ms(pct(par, 50));
                    row.append(String.format(Locale.ROOT, " %6.4f(%.1fx)", p50, s50 / p50));
                }
                line(row.toString());
            }
        } finally {
            pool.shutdownNow();
        }
        line("");
    }

    // ------------------------------------------------------------------ 6-8. Calamidade Compute Engine lanes (phase B)

    private static dev.calamidade_awakening.compute.ComputeLane engineLane(dev.calamidade_awakening.compute.ComputeMode mode, int workers) {
        return dev.calamidade_awakening.compute.ComputeEngine.lane(
            new dev.calamidade_awakening.compute.ComputeLane.Spec("baseline", "compute-baseline lane", Math.max(1, Math.min(2, Runtime.getRuntime().availableProcessors() - 2))),
            mode, workers);
    }

    private static TerrainPlanner.Parallel split(dev.calamidade_awakening.compute.ComputeLane lane) {
        return (n, body) -> lane.forRanges(n, body::run);
    }

    /** One plan, split by sections across a CPU_MULTI lane (the caller takes part), against the same plan on one thread. */
    private static void enginePlanSplit(int cores) {
        line("6. One plan split across a CPU_MULTI lane (caller + helpers, ranges of sections) vs one thread. Workers capped at cores-1");
        line(String.format(Locale.ROOT, "%-24s %8s %9s %9s %9s %9s %9s", "case", "workers", "p50", "p95", "p99", "speedup", "efficiency"));
        List<Case> cases = new ArrayList<>();
        cases.add(new Case("sphere r24 shell2", carve(TerrainShape.sphere(24), 2)));
        if (!QUICK) {
            cases.add(new Case("sphere r32 shell2", carve(TerrainShape.sphere(32), 2)));
            cases.add(new Case("crater r48 d20 rough", carve(TerrainShape.crater(48, 20).rough(2, 6), 2)));
        }
        for (Case c : cases) {
            var req = request(c.edit, 42);
            long[] seq = sample("engine-split", c.name + "/sequential", 1, 0, () -> sink += TerrainPlanner.plan(req).total());
            double base = ms(pct(seq, 50));
            line(String.format(Locale.ROOT, "%-24s %8s %9.3f %9.3f %9.3f %9s %9s", c.name, "1 (seq)", base, ms(pct(seq, 95)), ms(pct(seq, 99)), "1.00x", "100%"));
            for (int w : new int[] {1, 2, 3, 4}) {
                if (w > Math.max(1, cores - 1)) break;
                var lane = engineLane(dev.calamidade_awakening.compute.ComputeMode.CPU_MULTI, w);
                if (lane.settings().workers() != w) continue;
                var parallel = split(lane);
                long[] ns = sample("engine-split", c.name + "/lane", w + 1, 0, () -> sink += TerrainPlanner.plan(req, parallel).total());
                double p50 = ms(pct(ns, 50));
                line(String.format(Locale.ROOT, "%-24s %8s %9.3f %9.3f %9.3f %8.2fx %8.0f%%", c.name, w + " + caller", p50,
                    ms(pct(ns, 95)), ms(pct(ns, 99)), base / p50, 100 * base / p50 / (w + 1)));
            }
        }
        dev.calamidade_awakening.compute.ComputeEngine.stopAll();
        line("Only the classification, the cell scan and the emission are split; the count, overrides, sort and schedule stay sequential.");
        line("");
    }

    /** Cost of the engine's own bookkeeping per task: submit + join of a trivial task through a lane, VANILLA vs CPU_MULTI. */
    private static void engineHandOff() {
        line("7. Hand-off through an engine lane: submit one trivial task and join it (microseconds, includes the ticket and counters)");
        line(String.format(Locale.ROOT, "%-34s %9s %9s %9s", "lane", "p50 us", "p95 us", "p99 us"));
        for (var mode : new dev.calamidade_awakening.compute.ComputeMode[] {dev.calamidade_awakening.compute.ComputeMode.VANILLA,
            dev.calamidade_awakening.compute.ComputeMode.CPU_MULTI}) {
            var lane = engineLane(mode, 2);
            int batch = 2000;
            long[] ns = sample("engine-dispatch", mode.name(), lane.settings().workers(), batch, () -> {
                for (int i = 0; i < batch; i++) {
                    int v = i;
                    var t = lane.submit(() -> v);
                    sink += t == null ? v : t.future().join();
                }
            });
            line(String.format(Locale.ROOT, "%-34s %9.2f %9.2f %9.2f", mode + " (" + lane.settings().workers() + " workers)",
                pct(ns, 50) / 1e3 / batch, pct(ns, 95) / 1e3 / batch, pct(ns, 99) / 1e3 / batch));
        }
        dev.calamidade_awakening.compute.ComputeEngine.stopAll();
        line("Compare with section 3 (fixed pool + supplyAsync): the difference is the engine's overhead per task.");
        line("");
    }

    /**
     * The marker case: 6 plans are queued at once and the last one is needed right away (its marker fires).
     * VANILLA waits for it behind the others; CPU_MULTI takes it out of the queue and plans it split across the lane.
     */
    private static void engineMarker(int cores) {
        int queued = 6;
        TerrainEdit edit = carve(TerrainShape.sphere(QUICK ? 12 : 24), 2);
        line("8. Wait at the marker: " + queued + " plans (" + (QUICK ? "sphere r12" : "sphere r24") + " shell 2) queued at once, the last one needed now (ms the caller waits)");
        line(String.format(Locale.ROOT, "%-34s %9s %9s %9s", "lane", "p50", "p95", "p99"));
        for (var mode : new dev.calamidade_awakening.compute.ComputeMode[] {dev.calamidade_awakening.compute.ComputeMode.VANILLA,
            dev.calamidade_awakening.compute.ComputeMode.CPU_MULTI}) {
            var lane = engineLane(mode, 0);
            var parallel = mode == dev.calamidade_awakening.compute.ComputeMode.CPU_MULTI ? split(lane) : TerrainPlanner.Parallel.SEQUENTIAL;
            long[] waits = new long[REPS];
            Runnable round = () -> {
                List<dev.calamidade_awakening.compute.ComputeLane.Ticket<TerrainPlan>> tickets = new ArrayList<>();
                for (int j = 0; j < queued; j++) {
                    var req = request(edit, 500 + j);
                    tickets.add(lane.submit(() -> TerrainPlanner.plan(req)));
                }
                var last = tickets.get(queued - 1);
                var req = request(edit, 500 + queued - 1);
                long t0 = System.nanoTime();
                last.runHere(() -> TerrainPlanner.plan(req, parallel));
                sink += last.future().join().total();
                long waited = System.nanoTime() - t0;
                for (var t : tickets) sink += t.future().join().total();
                waits[0] = waited;
            };
            for (int i = 0; i < 10; i++) round.run();
            long[] ns = new long[REPS];
            for (int i = 0; i < REPS; i++) {
                round.run();
                ns[i] = waits[0];
                CSV.append("engine-marker,").append(mode).append(',').append(lane.settings().workers()).append(',').append(queued)
                    .append(',').append(i).append(',').append(ns[i]).append('\n');
            }
            Arrays.sort(ns);
            line(String.format(Locale.ROOT, "%-34s %9.3f %9.3f %9.3f", mode + " (" + lane.settings().workers() + " workers)",
                ms(pct(ns, 50)), ms(pct(ns, 95)), ms(pct(ns, 99))));
        }
        dev.calamidade_awakening.compute.ComputeEngine.stopAll();
        line("This is the server-thread wait at the commit marker; whether it shows up as MSPT in game needs the in-game matrix.");
        line("");
    }

    // ------------------------------------------------------------------ helpers

    private static int[] threadCounts(int cores) {
        int[] all = {1, 2, 3, 4, 6, 8, 12, 16};
        return Arrays.stream(all).filter(n -> n <= Math.max(1, cores)).toArray();
    }

    /** Warm-up (at least 10 runs or ~1 s), then {@link #REPS} timed samples; each sample is also written to the CSV. */
    private static long[] sample(String kase, String variant, int threads, int size, Runnable body) {
        long warmEnd = System.nanoTime() + 1_000_000_000L;
        for (int i = 0; i < 10 || System.nanoTime() < warmEnd && i < 2_000; i++) body.run();
        long[] ns = new long[REPS];
        for (int i = 0; i < REPS; i++) {
            long t0 = System.nanoTime();
            body.run();
            ns[i] = System.nanoTime() - t0;
            CSV.append(kase).append(',').append(variant.replace(',', ';')).append(',').append(threads).append(',')
                .append(size).append(',').append(i).append(',').append(ns[i]).append('\n');
        }
        Arrays.sort(ns);
        return ns;
    }

    private static long pct(long[] sorted, int p) {
        int i = (int) Math.ceil(p / 100.0 * sorted.length) - 1;
        return sorted[Math.max(0, Math.min(sorted.length - 1, i))];
    }

    private static double ms(long ns) { return ns / 1e6; }

    /** Bytes allocated by the current thread during one run, when the JVM exposes it (HotSpot does). */
    private static double allocatedMiB(Runnable body) {
        var bean = ManagementFactory.getThreadMXBean();
        if (!(bean instanceof com.sun.management.ThreadMXBean sun) || !sun.isThreadAllocatedMemorySupported()) return Double.NaN;
        long id = Thread.currentThread().threadId();
        long before = sun.getThreadAllocatedBytes(id);
        body.run();
        return (sun.getThreadAllocatedBytes(id) - before) / (double) (1 << 20);
    }

    private static String gcNames() {
        return String.join("+", ManagementFactory.getGarbageCollectorMXBeans().stream().map(b -> b.getName()).toList());
    }

    private static void line(String text) {
        SUMMARY.add(text);
        System.out.println(text);
    }

    static {
        // Fail fast, outside the timed sections, if the cases themselves are invalid.
        try { planCases(); } catch (RuntimeException e) { throw new ExceptionInInitializerError(e); }
    }
}
