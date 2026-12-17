package dev.calamidade_awakening.bench;

import java.util.Arrays;

/**
 * Frame times for the in-game benchmark (0.21.x), shared by the two sides of one JVM without either loading the
 * other's classes. The client's render thread reports every frame; the integrated server starts and stops a
 * recording around each benchmark step. On a dedicated server nothing reports, so a recording is empty and the report
 * says "no client in this JVM". Pure Java; every method is cheap and safe from any thread.
 */
public final class FrameLog {
    private static final long[] FRAMES = new long[1 << 17];
    private static int count;
    private static boolean recording;
    private static long last;
    private static volatile boolean wantInfo;
    private static volatile String info = "";

    private FrameLog() {}

    /** Render thread, once per frame: the time since the previous frame is kept while a recording runs. */
    public static synchronized void frame(long nanos) {
        if (recording && last != 0 && count < FRAMES.length) FRAMES[count++] = nanos - last;
        last = nanos;
    }

    /** Starts a recording; the first frame after this only sets the clock, so a pause before it is not counted. */
    public static synchronized void start() {
        count = 0;
        last = 0;
        recording = true;
    }

    /** Ends the recording and returns its frame times in nanoseconds (empty without a client). */
    public static synchronized long[] stop() {
        recording = false;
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
