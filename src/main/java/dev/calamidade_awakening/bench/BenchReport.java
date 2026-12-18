package dev.calamidade_awakening.bench;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Text of the in-game benchmark (0.21.x): the compact block the player pastes back (one line per step, then a
 * VANILLA-against-CPU_MULTI summary and the checks) and the detailed file. Pure Java, so the format is tested without
 * the game.
 */
public final class BenchReport {
    /** Format version of the compact block; raise it when a column changes meaning. */
    public static final int FORMAT = 1;

    /** One terrain edit inside a step. */
    public record RunRow(String effect, boolean anchored, String mode, String refusal, int planned, int written,
                         double markerWaitMs, double markerTickMs, double guardMs, double guardRulesMs,
                         double guardListenersMs, double guardMatchMs, double commitMs, int commitTicks, String digest) {
        public boolean refused() { return refusal != null && !refusal.isEmpty(); }
    }

    /**
     * One measured step: {@code mode} is V (VANILLA), C (CPU_MULTI) or - (no compute work); {@code ticks} and
     * {@code frames} are nanoseconds.
     */
    public record StepResult(String id, String title, String mode, int round, long[] ticks, long[] frames, long gcMillis,
                             List<RunRow> runs, String note, FrameLog.Work client) {
        public StepResult(String id, String title, String mode, int round, long[] ticks, long[] frames, long gcMillis,
                          List<RunRow> runs, String note) {
            this(id, title, mode, round, ticks, frames, gcMillis, runs, note, FrameLog.Work.none());
        }

        public StepResult {
            if (client == null) client = FrameLog.Work.none();
        }
    }

    /**
     * A tick and a frame at least this long and about as long as each other in one step, with little engine work and
     * little GC, mean the whole game was paused from outside (the operating system, power saving, another program):
     * such a step is flagged and left out of the summary. Seen on the desktop: ticks and frames of 1 to 19 s, each
     * within 2 % of the other, with GC 0 and engine work under 61 ms.
     */
    public static final double OUTSIDE_PAUSE_MS = 1000;

    private BenchReport() {}

    public static String mode(String computeMode) {
        return switch (computeMode) {
            case "VANILLA" -> "V";
            case "CPU_MULTI" -> "C";
            case "AUTO" -> "A";
            default -> "-";
        };
    }

    /** The block to paste: header, one row per step, the summary and the checks, between BEGIN and END lines. */
    public static List<String> compact(String name, List<String> header, List<StepResult> steps, List<String> checks) {
        List<String> out = new ArrayList<>();
        out.add("=== CCE-BENCH v" + FORMAT + " " + name + " BEGIN ===");
        out.addAll(header);
        out.add("#cols step mode round | ticks avg p50 p95 p99 max (ms) | fps avg 1%low(slowest 1% of frames) frame.p99 frame.max | gc.ms"
            + " | runs ok refused | wait.max mtick.max guard.max commit.sum.ms commit.ticks.max | plans");
        for (StepResult s : steps) out.add(row(s));
        out.addAll(summary(steps));
        out.addAll(paused(steps));
        out.addAll(clientWork(steps));
        out.addAll(checks);
        out.add("=== CCE-BENCH " + name + " END ===");
        return out;
    }

    static String row(StepResult s) {
        int ok = 0, refused = 0, commitTicks = 0;
        double wait = 0, mtick = 0, guard = 0, commit = 0;
        int digestOk = 0, digestBad = 0;
        for (RunRow r : s.runs()) {
            if (r.refused()) refused++;
            else ok++;
            wait = Math.max(wait, r.markerWaitMs());
            mtick = Math.max(mtick, r.markerTickMs());
            guard = Math.max(guard, r.guardMs());
            commit += r.commitMs();
            commitTicks = Math.max(commitTicks, r.commitTicks());
            if ("ok".equals(r.digest())) digestOk++;
            else if ("DIFF".equals(r.digest())) digestBad++;
        }
        String runs = s.runs().isEmpty() ? "- | -" : String.format(Locale.ROOT, "%d %d | %.1f %.1f %.2f %.1f %d", ok,
            refused, wait, mtick, guard, commit, commitTicks);
        String plans = digestOk + digestBad == 0 ? "-" : digestBad == 0 ? "same " + digestOk : "DIFF " + digestBad + "/" + (digestOk + digestBad);
        String note = s.note() == null || s.note().isEmpty() ? "" : " | " + s.note();
        return String.format(Locale.ROOT, "%s %s %d | %s | %s | %d | %s | %s%s", s.id(), s.mode(), s.round(),
            BenchStats.Ticks.of(s.ticks()).row(), BenchStats.Frames.of(s.frames()).row(), s.gcMillis(), runs, plans, note);
    }

    /**
     * Medians over rounds, VANILLA against CPU_MULTI, for every step measured in both modes. Round 0 is the warm-up
     * and is left out.
     */
    public static List<String> summary(List<StepResult> steps) {
        Map<String, List<StepResult>> byId = new LinkedHashMap<>();
        for (StepResult s : steps) if (s.round() > 0 && outsidePause(s) == null) byId.computeIfAbsent(s.id(), k -> new ArrayList<>()).add(s);
        List<String> out = new ArrayList<>();
        out.add("#summary median of rounds: worst tick, tick p99, marker tick, fps 1%low (V = VANILLA, C = CPU_MULTI)"
            + (steps.stream().anyMatch(s -> s.round() > 0 && outsidePause(s) != null) ? "; #paused steps left out" : ""));
        for (var entry : byId.entrySet()) {
            List<StepResult> v = entry.getValue().stream().filter(s -> s.mode().equals("V")).toList();
            List<StepResult> c = entry.getValue().stream().filter(s -> s.mode().equals("C")).toList();
            if (v.isEmpty() || c.isEmpty()) continue;
            out.add(String.format(Locale.ROOT, "=%s | max %s | p99 %s | mtick %s | low1 %s", entry.getKey(),
                pair(v, c, s -> BenchStats.Ticks.of(s.ticks()).max()), pair(v, c, s -> BenchStats.Ticks.of(s.ticks()).p99()),
                pair(v, c, BenchReport::markerTick), pair(v, c, s -> BenchStats.Frames.of(s.frames()).low1())));
        }
        return out;
    }

    /**
     * Why {@code s} looks paused from outside, or null: its worst tick and its worst frame both reach
     * {@link #OUTSIDE_PAUSE_MS} and are within 20 % of each other (the screen stopped with the server, for about the
     * same time), GC took less than half of it, no edit spent more than a fifth of it on the server thread (marker
     * tick, guard, or its whole commit), and the probed client work stayed under a fifth of it in every frame. Separate
     * stalls of server and client in one step, or any heavy engine work, are not flagged. Without client frames (a
     * dedicated server) nothing is flagged.
     */
    public static String outsidePause(StepResult s) {
        if (s.frames().length == 0) return null;
        double tick = BenchStats.Ticks.of(s.ticks()).max(), frame = BenchStats.Frames.of(s.frames()).max();
        if (tick < OUTSIDE_PAUSE_MS || frame < OUTSIDE_PAUSE_MS || Math.min(tick, frame) < 0.8 * Math.max(tick, frame)
            || s.gcMillis() >= OUTSIDE_PAUSE_MS / 2) return null;
        double engine = 0;
        for (RunRow r : s.runs()) engine = Math.max(engine, Math.max(Math.max(r.markerTickMs(), r.guardMs()), r.commitMs()));
        for (long w : s.client().worstNanos()) engine = Math.max(engine, w / 1e6);
        if (engine >= OUTSIDE_PAUSE_MS / 5) return null;
        return String.format(Locale.ROOT, "tick %.1f s and frame %.1f s, gc %d ms, engine work under %.0f ms", tick / 1000,
            frame / 1000, s.gcMillis(), Math.ceil(engine));
    }

    /** One {@code #paused} line per step that {@link #outsidePause} flags; those steps are left out of the summary. */
    public static List<String> paused(List<StepResult> steps) {
        List<String> out = new ArrayList<>();
        for (StepResult s : steps) {
            String why = outsidePause(s);
            if (why != null) out.add("#paused " + s.id() + " " + s.mode() + " " + s.round() + ": whole game paused from outside ("
                + why + "), left out of the summary");
        }
        return out;
    }

    /**
     * Client render-thread work per step ({@code #cw} lines), only when some probe fired: for light updates, section
     * compiles, uploads and block or light packets, the total ms, the worst frame interval in ms and the calls. The
     * last line says which probes fired at all, so a probe whose target method was not found shows as "no".
     */
    public static List<String> clientWork(List<StepResult> steps) {
        List<String> out = new ArrayList<>();
        boolean[] seen = new boolean[FrameLog.PROBES.length];
        for (StepResult s : steps) {
            if (!s.client().any()) continue;
            if (out.isEmpty())
                out.add("#cwcols step mode round | light | lightpoll | compile | upload | packets: each sum.ms frame.max.ms calls"
                    + " (client render thread; upload may run inside compile)");
            StringBuilder b = new StringBuilder("#cw " + s.id() + " " + s.mode() + " " + s.round());
            for (int p = 0; p < FrameLog.PROBES.length; p++) {
                seen[p] |= s.client().calls()[p] > 0;
                b.append(String.format(Locale.ROOT, " | %.1f %.1f %d", s.client().sumNanos()[p] / 1e6,
                    s.client().worstNanos()[p] / 1e6, s.client().calls()[p]));
            }
            out.add(b.toString());
        }
        if (!out.isEmpty()) {
            StringBuilder b = new StringBuilder("#cw probes fired:");
            for (int p = 0; p < FrameLog.PROBES.length; p++)
                b.append(p == 0 ? " " : " · ").append(FrameLog.PROBES[p]).append(seen[p] ? " yes" : " no");
            out.add(b.toString());
        }
        return out;
    }

    private static double markerTick(StepResult s) {
        double m = 0;
        for (RunRow r : s.runs()) m = Math.max(m, r.markerTickMs());
        return m;
    }

    private static String pair(List<StepResult> v, List<StepResult> c, java.util.function.ToDoubleFunction<StepResult> f) {
        double a = BenchStats.median(v.stream().mapToDouble(f).toArray());
        double b = BenchStats.median(c.stream().mapToDouble(f).toArray());
        String change = a == 0 ? "" : String.format(Locale.ROOT, " (%+.0f%%)", (b - a) / a * 100);
        return String.format(Locale.ROOT, "V %.1f C %.1f%s", a, b, change);
    }

    /** Detailed lines for the file: every edit of every step, then the raw tick and frame times. */
    public static List<String> detail(List<StepResult> steps) {
        List<String> out = new ArrayList<>();
        out.add("");
        out.add("# Edits: step mode round effect anchored | refusal | planned written | marker wait, marker tick ms |"
            + " guard ms (rules, listeners, matching) | commit ms over ticks | plan vs sequential");
        for (StepResult s : steps)
            for (RunRow r : s.runs())
                out.add(String.format(Locale.ROOT, "%s %s %d %s %s | %s | %d %d | %.2f %.2f | %.2f (%.2f %.2f %.2f) | %.2f %d | %s",
                    s.id(), s.mode(), s.round(), r.effect(), r.anchored() ? "anchored" : "free", r.refused() ? r.refusal() : "-",
                    r.planned(), r.written(), r.markerWaitMs(), r.markerTickMs(), r.guardMs(), r.guardRulesMs(),
                    r.guardListenersMs(), r.guardMatchMs(), r.commitMs(), r.commitTicks(), r.digest()));
        out.add("");
        out.add("# Raw server tick times (ms), one step per line");
        for (StepResult s : steps) out.add(s.id() + " " + s.mode() + " " + s.round() + " ticks: " + join(s.ticks()));
        out.add("");
        out.add("# Raw client frame times (ms), one step per line (empty without a client in this JVM)");
        for (StepResult s : steps) out.add(s.id() + " " + s.mode() + " " + s.round() + " frames: " + join(s.frames()));
        return out;
    }

    private static String join(long[] nanos) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < nanos.length; i++) {
            if (i > 0) b.append(' ');
            b.append(String.format(Locale.ROOT, "%.2f", nanos[i] / 1e6));
        }
        return b.toString();
    }
}
