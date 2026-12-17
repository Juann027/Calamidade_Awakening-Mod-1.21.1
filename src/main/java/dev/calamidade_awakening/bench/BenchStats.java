package dev.calamidade_awakening.bench;

import java.util.Arrays;
import java.util.Locale;

/** Percentiles and summaries of the in-game benchmark (0.21.x). Pure Java. */
public final class BenchStats {
    private BenchStats() {}

    /** Nearest-rank percentile of nanosecond samples, in milliseconds; 0 for no samples. */
    public static double percentileMs(long[] sorted, double q) {
        if (sorted.length == 0) return 0;
        int rank = (int) Math.ceil(q * sorted.length);
        return sorted[Math.max(0, Math.min(sorted.length - 1, rank - 1))] / 1e6;
    }

    public static double meanMs(long[] samples) {
        if (samples.length == 0) return 0;
        double sum = 0;
        for (long s : samples) sum += s;
        return sum / samples.length / 1e6;
    }

    /** Server ticks: count, mean, p50, p95, p99 and worst, in ms. */
    public record Ticks(int count, double mean, double p50, double p95, double p99, double max) {
        public static Ticks of(long[] nanos) {
            long[] s = nanos.clone();
            Arrays.sort(s);
            return new Ticks(s.length, meanMs(s), percentileMs(s, .5), percentileMs(s, .95), percentileMs(s, .99),
                s.length == 0 ? 0 : s[s.length - 1] / 1e6);
        }

        public String row() {
            return String.format(Locale.ROOT, "%d %.2f %.2f %.2f %.2f %.2f", count, mean, p50, p95, p99, max);
        }
    }

    /**
     * Client frames: mean FPS (frames over time), the "1 % low" FPS (frames over time of the slowest 1 % of frames, at
     * least one frame), the 99th percentile and the worst frame time in ms. Empty when nothing was recorded.
     */
    public record Frames(int count, double fps, double low1, double p99, double max) {
        public static Frames of(long[] nanos) {
            if (nanos.length == 0) return new Frames(0, 0, 0, 0, 0);
            long[] s = nanos.clone();
            Arrays.sort(s);
            double total = 0;
            for (long v : s) total += v;
            int worst = Math.max(1, (int) Math.ceil(s.length * .01));
            double slow = 0;
            for (int i = s.length - worst; i < s.length; i++) slow += s[i];
            return new Frames(s.length, total <= 0 ? 0 : s.length / (total / 1e9), slow <= 0 ? 0 : worst / (slow / 1e9),
                percentileMs(s, .99), s[s.length - 1] / 1e6);
        }

        public String row() {
            return count == 0 ? "- - - -"
                : String.format(Locale.ROOT, "%.0f %.0f %.1f %.1f", fps, low1, p99, max);
        }
    }

    /** Median of a few values (rounds of the same step), for the summary. */
    public static double median(double... values) {
        if (values.length == 0) return 0;
        double[] v = values.clone();
        Arrays.sort(v);
        return v.length % 2 == 1 ? v[v.length / 2] : (v[v.length / 2 - 1] + v[v.length / 2]) / 2;
    }
}
