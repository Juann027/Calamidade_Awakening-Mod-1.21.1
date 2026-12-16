package dev.calamidade_awakening.compute;

import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.LongAdder;

/**
 * Lock-free histogram of durations in nanoseconds, with buckets of a quarter power of two (each bucket's upper bound is
 * about 19 % above its lower bound), for p50, p95 and p99 of queue waits and run times without keeping samples.
 * Percentiles are reported as the upper bound of their bucket, so they never understate.
 */
public final class LatencyHistogram {
    private static final int SUB = 4, BUCKETS = 64 * SUB;
    private final AtomicLongArray counts = new AtomicLongArray(BUCKETS);
    private final LongAdder total = new LongAdder(), sum = new LongAdder();

    public void record(long nanos) {
        long v = Math.max(1, nanos);
        counts.incrementAndGet(bucket(v));
        total.increment();
        sum.add(v);
    }

    static int bucket(long v) {
        int exp = 63 - Long.numberOfLeadingZeros(v);
        int frac = exp < 2 ? 0 : (int) ((v >>> (exp - 2)) & 3);
        return Math.min(BUCKETS - 1, exp * SUB + frac);
    }

    static long upperBound(int bucket) {
        int exp = bucket / SUB, frac = bucket % SUB;
        if (exp < 2) return (1L << (exp + 1)) - 1;
        return ((4L + frac + 1) << (exp - 2)) - 1;
    }

    public long count() { return total.sum(); }

    public long sumNanos() { return sum.sum(); }

    /** Upper bound of the bucket holding quantile {@code q} (0..1), or 0 with no samples. */
    public long percentile(double q) {
        long n = total.sum();
        if (n == 0) return 0;
        long rank = Math.max(1, (long) Math.ceil(q * n)), seen = 0;
        for (int b = 0; b < BUCKETS; b++) {
            seen += counts.get(b);
            if (seen >= rank) return upperBound(b);
        }
        return upperBound(BUCKETS - 1);
    }
}
