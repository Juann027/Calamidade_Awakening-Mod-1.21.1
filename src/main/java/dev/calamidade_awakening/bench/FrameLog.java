package dev.calamidade_awakening.bench;

import java.util.Arrays;

/**
 * Frame times for the in-game benchmark (0.21.x), shared by the two sides of one JVM without either loading the
 * other's classes. The client's render thread reports every frame; the integrated server starts and stops a
 * recording around each benchmark step. On a dedicated server nothing reports, so a recording is empty and the report
 * says "no client in this JVM". Pure Java; every method is cheap and safe from any thread.
 *
 * <p>Client work probes (0.21.x): mixins call {@link #begin} and {@link #end} around render-thread work that a large
 * terrain edit causes on the client (light updates, section compiles, uploads, block and light packets). Only calls on
 * the render thread count (the one that reports frames), so the integrated server's own light engine is never mixed
 * in. Per-call times add up per frame interval; {@link #frame} folds them into the step's totals, so a recording keeps
 * the sum, the worst frame and the number of calls for each probe.
 */
public final class FrameLog {
    private static final long[] FRAMES = new long[1 << 17];
    private static int count;
    private static boolean recording;
    private static long last;
    private static volatile boolean wantInfo;
    private static volatile String info = "";

    /**
     * Probe indices: client light updates, light data queued by packets and applied per frame, section compiles,
     * uploads of compiled sections, block and light packets.
     */
    public static final int LIGHT = 0, LIGHT_POLL = 1, COMPILE = 2, UPLOAD = 3, PACKETS = 4;
    public static final String[] PROBES = {"light", "lightpoll", "compile", "upload", "packets"};
    private static volatile Thread renderThread;
    private static volatile boolean probing;
    private static volatile int epoch;
    // Render thread only: the open call and the work of the current frame interval.
    private static final long[] began = new long[PROBES.length];
    private static final int[] beganEpoch = new int[PROBES.length];
    private static final long[] frameWork = new long[PROBES.length];
    private static final long[] frameCalls = new long[PROBES.length];
    private static final int[] frameEpoch = new int[PROBES.length];
    // Guarded by FrameLog.class: totals of the recording.
    private static final long[] workSum = new long[PROBES.length];
    private static final long[] workWorst = new long[PROBES.length];
    private static final long[] workCalls = new long[PROBES.length];

    /** Client work of one recording, per probe: total and worst frame interval in nanoseconds, and calls. */
    public record Work(long[] sumNanos, long[] worstNanos, long[] calls) {
        /** No client work (a dedicated server, or a step recorded before the probes existed). */
        public static Work none() {
            return new Work(new long[PROBES.length], new long[PROBES.length], new long[PROBES.length]);
        }

        public boolean any() {
            for (long c : calls) if (c > 0) return true;
            return false;
        }
    }

    private FrameLog() {}

    /** Render thread, once per frame: the time since the previous frame is kept while a recording runs. */
    public static synchronized void frame(long nanos) {
        renderThread = Thread.currentThread();
        if (recording && last != 0 && count < FRAMES.length) FRAMES[count++] = nanos - last;
        last = nanos;
        for (int p = 0; p < PROBES.length; p++) {
            if (recording && frameEpoch[p] == epoch) {
                workSum[p] += frameWork[p];
                workWorst[p] = Math.max(workWorst[p], frameWork[p]);
                workCalls[p] += frameCalls[p];
            }
            frameWork[p] = 0;
            frameCalls[p] = 0;
        }
    }

    /** Mixins, at the start of a probed method: counted only on the render thread while a step records. */
    public static void begin(int probe) {
        if (!probing || Thread.currentThread() != renderThread) return;
        began[probe] = System.nanoTime();
        beganEpoch[probe] = epoch;
    }

    /**
     * Mixins, at the end of a probed method; a call that did not begin during this recording (it began before
     * {@link #start}, or its start was not probed) is ignored.
     */
    public static void end(int probe) {
        if (!probing || Thread.currentThread() != renderThread || began[probe] == 0 || beganEpoch[probe] != epoch) return;
        if (frameEpoch[probe] != epoch) {
            frameWork[probe] = 0;
            frameCalls[probe] = 0;
            frameEpoch[probe] = epoch;
        }
        frameWork[probe] += System.nanoTime() - began[probe];
        frameCalls[probe]++;
        began[probe] = 0;
    }

    /**
     * Client work of the last recording, folded at each frame: work after the last frame before {@link #stop} is not
     * counted, and work of an earlier recording never reaches a later one.
     */
    public static synchronized Work work() {
        return new Work(workSum.clone(), workWorst.clone(), workCalls.clone());
    }

    /** Starts a recording; the first frame after this only sets the clock, so a pause before it is not counted. */
    public static synchronized void start() {
        count = 0;
        last = 0;
        java.util.Arrays.fill(workSum, 0);
        java.util.Arrays.fill(workWorst, 0);
        java.util.Arrays.fill(workCalls, 0);
        recording = true;
        epoch++;
        probing = true;
    }

    /** Ends the recording and returns its frame times in nanoseconds (empty without a client). */
    public static synchronized long[] stop() {
        recording = false;
        probing = false;
        return Arrays.copyOf(FRAMES, count);
    }

    /** Asks the client to describe itself (renderer, window, limits) on its next frame. */
    public static void requestInfo() { wantInfo = true; }

    /** True once after {@link #requestInfo}: the client then calls {@link #info(String)}. */
    public static boolean infoRequested() {
        if (!wantInfo) return false;
        wantInfo = false;
        return true;
    }

    public static void info(String text) { info = text == null ? "" : text; }

    /** What the client said about itself, or empty when no client answered. */
    public static String info() { return info; }
}
