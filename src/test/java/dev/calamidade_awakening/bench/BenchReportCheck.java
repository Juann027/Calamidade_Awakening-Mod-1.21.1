package dev.calamidade_awakening.bench;

import dev.calamidade_awakening.api.TerrainPlan;
import dev.calamidade_awakening.api.TerrainPlanner;
import dev.calamidade_awakening.api.v1.TerrainEdit;
import dev.calamidade_awakening.api.v1.TerrainShape;
import dev.calamidade_awakening.compute.ComputeMode;

import java.util.ArrayList;
import java.util.List;

/**
 * 0.21.x pure checks of the {@code /autobenchmark} text and numbers: nearest-rank percentiles, the frame summary,
 * medians, the compact block (BEGIN/END, one row per step, round 0 left out of the summary), the frame log and the plan
 * digest (same for a sequential and a split plan, different for another plan) and the step order (warm-up, ABBA). Run by {@code ./gradlew testCompute}.
 */
public final class BenchReportCheck {
    private BenchReportCheck() {}

    public static void main(String[] args) { run(); }

    public static void run() {
        percentiles();
        frames();
        frameLog();
        compact();
        outsidePause();
        clientWork();
        digest();
        plan();
        loadPlan();
        volume();
        scalePlan();
        System.out.println("BenchReportCheck PASS");
    }

    private static long[] ms(double... values) {
        long[] out = new long[values.length];
        for (int i = 0; i < values.length; i++) out[i] = Math.round(values[i] * 1e6);
        return out;
    }

    private static void percentiles() {
        double[] hundred = new double[100];
        for (int i = 0; i < 100; i++) hundred[i] = 100 - i;          // unsorted on purpose
        var t = BenchStats.Ticks.of(ms(hundred));
        require(t.count() == 100 && close(t.p50(), 50) && close(t.p95(), 95) && close(t.p99(), 99) && close(t.max(), 100),
            "nearest-rank percentiles of 1..100 ms: " + t);
        require(close(t.mean(), 50.5), "mean of 1..100 ms");
        var empty = BenchStats.Ticks.of(new long[0]);
        require(empty.count() == 0 && empty.max() == 0 && empty.p99() == 0, "no ticks: zeros, no exception");
        require(close(BenchStats.Ticks.of(ms(7)).p99(), 7), "one tick is every percentile");
        require(close(BenchStats.median(3, 1, 2), 2) && close(BenchStats.median(4, 1, 3, 2), 2.5) && BenchStats.median() == 0,
            "median of odd, even and no values");
        require(BenchReport.mode("VANILLA").equals("V") && BenchReport.mode("CPU_MULTI").equals("C")
            && BenchReport.mode("AUTO").equals("A") && BenchReport.mode("x").equals("-"), "mode letters");
    }

    private static void frames() {
        double[] f = new double[100];
        java.util.Arrays.fill(f, 10);
        f[99] = 50;                                                    // one hitch
        var fr = BenchStats.Frames.of(ms(f));
        require(Math.abs(fr.fps() - 100 / 1.04) < 1e-6, "mean fps is frames over time: " + fr.fps());
        require(close(fr.p99(), 10) && Math.abs(fr.low1() - 20) < 1e-9 && close(fr.max(), 50),
            "1% low is the fps of the slowest 1% of frames (one 50 ms frame here): " + fr);
        double[] many = new double[1000];
        for (int i = 0; i < 1000; i++) many[i] = i < 990 ? 10 : 40;   // ten slow frames are the slowest 1 %
        require(Math.abs(BenchStats.Frames.of(ms(many)).low1() - 25) < 1e-9, "1% low over ten frames");
        require(BenchStats.Frames.of(new long[0]).row().equals("- - - -"), "no client: dashes");
    }

    private static void frameLog() {
        FrameLog.frame(1_000);                                         // not recording: ignored
        FrameLog.start();
        FrameLog.frame(10_000_000);                                    // first frame only sets the clock
        FrameLog.frame(26_000_000);
        FrameLog.frame(42_000_000);
        long[] got = FrameLog.stop();
        require(got.length == 2 && got[0] == 16_000_000 && got[1] == 16_000_000, "frame log keeps intervals while recording");
        FrameLog.frame(60_000_000);
        require(FrameLog.stop().length == 2, "stopped log ignores frames");
        FrameLog.requestInfo();
        require(FrameLog.infoRequested() && !FrameLog.infoRequested(), "info request is taken once");
        FrameLog.info("renderer test");
        require(FrameLog.info().equals("renderer test"), "info is kept");
        FrameLog.info("");
    }

    private static void compact() {
        var row = new BenchReport.RunRow("crater_r48", false, "V", null, 300_000, 290_000, 25, 40, 1.5, 1, .3, .2, 60, 4, "ok");
        var bad = new BenchReport.RunRow("crater_r48", true, "C", null, 300_000, 290_000, 8, 20, 1.5, 1, .3, .2, 60, 4, "DIFF");
        List<BenchReport.StepResult> steps = new ArrayList<>();
        steps.add(new BenchReport.StepResult("T6", "T6", "V", 0, ms(900, 900), new long[0], 30, List.of(row), ""));
        steps.add(new BenchReport.StepResult("T6", "T6", "V", 1, ms(10, 80), ms(16, 16), 5, List.of(row), ""));
        steps.add(new BenchReport.StepResult("T6", "T6", "C", 1, ms(10, 40), ms(16, 16), 5, List.of(bad), "timeout"));
        steps.add(new BenchReport.StepResult("idle", "idle", "V", 1, ms(5, 5), new long[0], 0, List.of(), ""));
        List<String> block = BenchReport.compact("casa", List.of("#build test"), steps, List.of("#checks x"));
        require(block.get(0).equals("=== CCE-BENCH v" + BenchReport.FORMAT + " casa BEGIN ===")
            && block.get(block.size() - 1).equals("=== CCE-BENCH casa END ==="), "BEGIN and END lines");
        require(block.get(1).equals("#build test") && block.contains("#checks x"), "header and checks inside the block");
        long rows = block.stream().filter(l -> l.startsWith("T6 ") || l.startsWith("idle ")).count();
        require(rows == 4, "one row per step: " + rows);
        String t6 = block.stream().filter(l -> l.startsWith("=T6 ")).findFirst().orElse("");
        require(t6.contains("max V 80.0 C 40.0 (-50%)"), "summary uses round 1, not the 900 ms warm-up: " + t6);
        require(block.stream().anyMatch(l -> l.startsWith("T6 C 1 ") && l.contains("DIFF 1/1") && l.endsWith("| timeout")),
            "a differing plan and a note show on the row");
        require(block.stream().anyMatch(l -> l.startsWith("idle V 1 ") && l.contains("- | -")), "idle row has no edits");
        require(block.stream().noneMatch(l -> l.startsWith("=idle")), "steps measured in one mode stay out of the summary");
        List<String> detail = BenchReport.detail(steps);
        require(detail.stream().anyMatch(l -> l.startsWith("T6 V 1 ticks: 10.00 80.00")), "raw ticks in the file");
    }

    private static void outsidePause() {
        // The desktop case (run casa2, T1 C 1): an 18.8 s tick and a 19.1 s frame, GC 0, marker tick 22.8 ms.
        var small = new BenchReport.RunRow("sphere_r24", false, "C", null, 30_000, 30_000, 0, 22.8, 1.5, 1, .3, .2, 42, 9, "ok");
        var ours = new BenchReport.RunRow("sphere_r24", false, "C", null, 30_000, 30_000, 0, 1500, 1.5, 1, .3, .2, 42, 9, "ok");
        var slowCommit = new BenchReport.RunRow("sphere_r24", false, "C", null, 30_000, 30_000, 0, 20, 1.5, 1, .3, .2, 1500, 10, "ok"); // 150 ms a tick on average, 1.5 s in all
        var paused = new BenchReport.StepResult("T1", "T1", "C", 1, ms(10, 18_836.5, 12), ms(16, 19_056.6), 0, List.of(small), "");
        require(BenchReport.outsidePause(paused) != null, "server and screen stopped, little engine work: paused from outside");
        require(BenchReport.outsidePause(new BenchReport.StepResult("T1", "T1", "C", 1, ms(10, 1500), ms(16, 40), 0,
            List.of(small), "")) == null, "a long tick with smooth frames is not flagged");
        require(BenchReport.outsidePause(new BenchReport.StepResult("T1", "T1", "C", 1, ms(10, 1600), ms(16, 1700), 0,
            List.of(ours), "")) == null, "a long marker tick is the engine's own, not flagged");
        require(BenchReport.outsidePause(new BenchReport.StepResult("T1", "T1", "C", 1, ms(10, 1600), ms(16, 1700), 0,
            List.of(slowCommit), "")) == null, "a heavy commit per tick is the engine's own, not flagged");
        require(BenchReport.outsidePause(new BenchReport.StepResult("T1", "T1", "C", 1, ms(10, 1100), ms(16, 4000), 0,
            List.of(small), "")) == null, "a server stall and a longer client stall in one step are not one pause");
        long[] heavy = new long[FrameLog.PROBES.length];
        heavy[FrameLog.COMPILE] = 1_500_000_000L;
        require(BenchReport.outsidePause(new BenchReport.StepResult("T1", "T1", "C", 1, ms(10, 1600), ms(16, 1700), 0,
            List.of(small), "", new FrameLog.Work(heavy.clone(), heavy, new long[FrameLog.PROBES.length]))) == null,
            "a frame spent compiling sections is the engine's own, not flagged");
        require(BenchReport.outsidePause(new BenchReport.StepResult("T1", "T1", "C", 1, ms(10, 1600), ms(16, 1700), 900,
            List.of(small), "")) == null, "a long GC is not flagged");
        require(BenchReport.outsidePause(new BenchReport.StepResult("T1", "T1", "C", 1, ms(10, 5000), new long[0], 0,
            List.of(small), "")) == null, "without client frames nothing is flagged");
        List<BenchReport.StepResult> steps = new ArrayList<>();
        steps.add(new BenchReport.StepResult("T1", "T1", "V", 1, ms(10, 30), ms(16, 40), 0, List.of(small), ""));
        steps.add(paused);
        steps.add(new BenchReport.StepResult("T1", "T1", "C", 2, ms(10, 36), ms(16, 40), 0, List.of(small), ""));
        List<String> block = BenchReport.compact("casa", List.of("#build test"), steps, List.of("#checks x"));
        String t1 = block.stream().filter(l -> l.startsWith("=T1 ")).findFirst().orElse("");
        require(t1.contains("max V 30.0 C 36.0"), "the paused step is left out of the summary: " + t1);
        require(block.stream().anyMatch(l -> l.startsWith("#paused T1 C 1: whole game paused from outside (tick 18.8 s")),
            "a #paused line names the step: " + block);
        require(block.stream().anyMatch(l -> l.startsWith("#summary") && l.endsWith("#paused steps left out")),
            "the summary says paused steps are left out");
    }

    private static void clientWork() {
        // The probes count only on the thread that reports frames, and only during a recording.
        FrameLog.stop();
        FrameLog.frame(1);
        FrameLog.begin(FrameLog.LIGHT);
        FrameLog.end(FrameLog.LIGHT);
        FrameLog.start();
        FrameLog.end(FrameLog.LIGHT);
        FrameLog.begin(FrameLog.COMPILE);
        busy();
        FrameLog.end(FrameLog.COMPILE);
        FrameLog.begin(FrameLog.COMPILE);
        FrameLog.end(FrameLog.COMPILE);
        Thread other = new Thread(() -> { FrameLog.begin(FrameLog.UPLOAD); FrameLog.end(FrameLog.UPLOAD); });
        other.start();
        try { other.join(); } catch (InterruptedException e) { throw new AssertionError(e); }
        FrameLog.frame(2);
        FrameLog.begin(FrameLog.PACKETS);
        FrameLog.stop();
        FrameLog.end(FrameLog.PACKETS);
        FrameLog.frame(3);
        FrameLog.Work w = FrameLog.work();
        // A call that begins in one recording and ends in the next, and work left over from a recording that stopped
        // before its frame, never reach the next recording.
        FrameLog.start();
        FrameLog.begin(FrameLog.UPLOAD);
        FrameLog.begin(FrameLog.LIGHT_POLL);
        FrameLog.end(FrameLog.LIGHT_POLL);
        FrameLog.stop();
        FrameLog.start();
        FrameLog.end(FrameLog.UPLOAD);
        FrameLog.frame(4);
        FrameLog.Work next = FrameLog.work();
        FrameLog.stop();
        require(!next.any(), "nothing crosses from one recording to the next");
        require(w.calls()[FrameLog.COMPILE] == 2 && w.sumNanos()[FrameLog.COMPILE] > 0
            && w.worstNanos()[FrameLog.COMPILE] == w.sumNanos()[FrameLog.COMPILE], "two compiles in one frame interval: " + w.calls()[1]);
        require(w.calls()[FrameLog.LIGHT] == 0, "a call that began before the recording is ignored");
        require(w.calls()[FrameLog.UPLOAD] == 0, "calls off the render thread are ignored");
        require(w.calls()[FrameLog.PACKETS] == 0, "work after the recording stopped is ignored");
        var step = new BenchReport.StepResult("T1", "T1", "V", 1, ms(10, 12), ms(16, 16), 0, List.of(), "", w);
        List<String> lines = BenchReport.clientWork(List.of(step, new BenchReport.StepResult("idle", "idle", "V", 1,
            ms(5), ms(16), 0, List.of(), "")));
        require(lines.size() == 3 && lines.get(0).startsWith("#cwcols ") && lines.get(1).startsWith("#cw T1 V 1 | 0.0 0.0 0 | 0.0 0.0 0 | ")
            && lines.get(1).contains(" 2 | 0.0 0.0 0 | 0.0 0.0 0"), "one #cw line per step with work: " + lines);
        require(lines.get(2).equals("#cw probes fired: light no · lightpoll no · compile yes · upload no · packets no"), lines.get(2));
        require(BenchReport.clientWork(List.of(new BenchReport.StepResult("idle", "idle", "V", 1, ms(5), ms(16), 0,
            List.of(), ""))).isEmpty(), "no #cw lines without client work (dedicated server)");
    }

    private static void busy() {
        long until = System.nanoTime() + 200_000;
        while (System.nanoTime() < until) Thread.onSpinWait();
    }

    private static void digest() {
        TerrainEdit edit = TerrainEdit.carve(TerrainShape.crater(20, 8).profile(2).rough(2, 5)).commitAt("impact").build();
        var req = new TerrainPlanner.Request(edit, 10.5, 64, -7.25, 30, 0, 12345L, -64, 320, null);
        TerrainPlan sequential = TerrainPlanner.plan(req);
        TerrainPlan reversed = TerrainPlanner.plan(req, (count, body) -> { for (int i = count - 1; i >= 0; i--) body.run(i, i + 1); });
        require(PlanDigest.of(sequential) == PlanDigest.of(reversed), "split plan has the sequential digest");
        require(PlanDigest.of(sequential) == PlanDigest.of(TerrainPlanner.plan(req)), "digest is stable");
        var moved = new TerrainPlanner.Request(edit, 11.5, 64, -7.25, 30, 0, 12345L, -64, 320, null);
        var reseeded = new TerrainPlanner.Request(edit, 10.5, 64, -7.25, 30, 0, 999L, -64, 320, null);
        require(PlanDigest.of(sequential) != PlanDigest.of(TerrainPlanner.plan(moved)), "moved plan has another digest");
        require(PlanDigest.of(sequential) != PlanDigest.of(TerrainPlanner.plan(reseeded)), "reseeded rough plan has another digest");
    }

    private static void plan() {
        for (int rounds = 1; rounds <= 5; rounds++) {
            List<BenchPlan.Step> steps = BenchPlan.plan(rounds);
            require(steps.size() == 2 + rounds * 12 + 2, "step count for " + rounds + " rounds: " + steps.size());
            require(steps.get(0).round() == 0 && steps.get(1).round() == 0
                && steps.get(0).mode() != steps.get(1).mode(), "warm-up in both modes first");
            for (int r = 1; r <= rounds; r++) {
                int round = r;
                List<BenchPlan.Step> in = steps.stream().filter(s -> s.round() == round && s.kind() != BenchPlan.Kind.SWITCH
                    && s.kind() != BenchPlan.Kind.EFFECTS).toList();
                require(in.size() == 12, "twelve steps in round " + r);
                ComputeMode first = r % 2 == 1 ? ComputeMode.VANILLA : ComputeMode.CPU_MULTI;
                require(in.get(0).mode() == first && in.get(6).mode() != first, "ABBA order in round " + r);
                for (int i = 0; i < 6; i++)
                    require(in.get(i).id().equals(in.get(i + 6).id()), "same steps in both modes, round " + r);
            }
            require(steps.get(steps.size() - 2).kind() == BenchPlan.Kind.SWITCH
                && steps.get(steps.size() - 1).kind() == BenchPlan.Kind.EFFECTS && steps.get(steps.size() - 1).mode() == null,
                "switch, then effects with the mode left alone, last");
        }
    }

    /** The bench crater fits the bench volume limit (and is the reason the limit is raised above the default). */
    private static void volume() {
        for (long seed : new long[] {1L, 42L, 777L, -5L}) {
            var crater = TerrainEdit.carve(BenchPlan.crater()).commitAt("impact").build();
            int total = TerrainPlanner.plan(new TerrainPlanner.Request(crater, 0.5, 64, 0.5, 30, 0, seed, -64, 320, null)).total();
            require(total > 150_000 && total < BenchPlan.MAX_VOLUME * 9 / 10, "crater r48 within the bench volume: " + total);
            var sphere = TerrainEdit.carve(BenchPlan.sphere()).commitAt("impact").build();
            int s = TerrainPlanner.plan(new TerrainPlanner.Request(sphere, 0.5, 64, 0.5, 30, 0, seed, -64, 320, null)).total();
            require(s < 150_000, "sphere r24 within the default volume: " + s);
        }
        // Scale suite: every edit fits its volume limit (a refusal would measure nothing), and each is larger than the
        // regular suite's limit (otherwise it is not the bigger tier). Two seeds: the bowl's rough edge changes the count.
        for (long seed : new long[] {1L, 777L}) {
            for (var shape : List.of(BenchPlan.hyperion(), BenchPlan.column(), BenchPlan.block())) {
                var edit = TerrainEdit.carve(shape).commitAt("impact").build();
                int total = TerrainPlanner.plan(new TerrainPlanner.Request(edit, 0.5, 64, 0.5, 30, 0, seed, -64, 320, null)).total();
                require(total > BenchPlan.MAX_VOLUME && total < BenchPlan.SCALE_MAX_VOLUME * 95 / 100,
                    "scale edit within the scale volume and above the regular one: " + total);
            }
        }
    }

    private static void scalePlan() {
        for (int rounds = 1; rounds <= 3; rounds++) {
            List<BenchPlan.Step> steps = BenchPlan.scalePlan(rounds);
            require(steps.size() == 2 + rounds * 10, "scale steps for " + rounds + " rounds: " + steps.size());
            require(steps.get(0).round() == 0 && steps.get(1).round() == 0 && steps.get(0).mode() != steps.get(1).mode(),
                "scale warm-up in both modes");
            require(steps.stream().allMatch(s -> s.measured() && s.load() == null), "scale suite: no loads");
            for (int r = 1; r <= rounds; r++) {
                List<BenchPlan.Step> round = steps.subList(2 + (r - 1) * 10, 2 + r * 10);
                ComputeMode[] order = BenchPlan.abba(r);
                int at = r;
                require(round.subList(0, 5).stream().allMatch(s -> s.mode() == order[0] && s.round() == at)
                    && round.subList(5, 10).stream().allMatch(s -> s.mode() == order[1]), "scale round " + r + " in ABBA order");
                require(round.get(0).id().equals("idle") && round.get(1).id().equals("S1") && round.get(4).id().equals("S4"),
                    "scale round starts idle and ends with the largest edit");
            }
        }
    }

    private static void loadPlan() {
        for (int rounds = 1; rounds <= 3; rounds++) {
            List<BenchPlan.Step> plain = BenchPlan.plan(rounds, false), full = BenchPlan.plan(rounds, true);
            require(plain.equals(BenchPlan.plan(rounds)), "the terrain suite is the default plan");
            require(full.size() == plain.size() + 2 + rounds * 4 + 2 * 3, "load steps for " + rounds + " rounds: " + full.size());
            require(full.subList(0, plain.size() - 2).equals(plain.subList(0, plain.size() - 2))
                && full.subList(full.size() - 2, full.size()).equals(plain.subList(plain.size() - 2, plain.size())),
                "loads sit between the terrain rounds and the switch");
            int built = 0;
            BenchPlan.Load standing = null;
            for (BenchPlan.Step s : full) {
                if (s.kind() == BenchPlan.Kind.LOAD_SETUP) {
                    require(standing == null && !s.measured(), "one arena at a time, setup not measured");
                    standing = s.load();
                    built++;
                } else if (s.kind() == BenchPlan.Kind.LOAD_CLEAR) {
                    require(standing == s.load() && !s.measured(), "each arena is cleared, clear not measured");
                    standing = null;
                } else require(s.measured() && s.load() == standing, "a step under load names the load standing");
            }
            require(standing == null && built == 3, "every arena built once and cleared");
            List<BenchPlan.Step> z = full.stream().filter(s -> s.load() == BenchPlan.Load.ZOMBIES && s.measured()).toList();
            require(z.size() == rounds * 4 && z.get(0).id().equals("Z1000.idle") && z.get(1).id().equals("Z1000.T6")
                && z.get(0).mode() == ComputeMode.VANILLA && z.get(2).mode() == ComputeMode.CPU_MULTI,
                "zombie steps: idle then crater, in ABBA order");
            require(full.stream().filter(s -> s.load() != null && s.load() != BenchPlan.Load.ZOMBIES && s.measured())
                .allMatch(s -> s.mode() == ComputeMode.VANILLA), "villager and hopper baselines run in VANILLA");
        }
    }

    private static boolean close(double a, double b) { return Math.abs(a - b) < 1e-9; }

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError("BenchReportCheck: " + what);
    }
}
