package dev.calamidade_awakening.client;

import dev.calamidade_awakening.api.DecalReceivers;
import dev.calamidade_awakening.net.EndReason;

/** Deterministic negative controls for the three 0.17.3 failure paths. */
public final class StabilityCheck {
    private static int checks;
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Stability check " + checks);
        checks++;
    }

    public static void run() {
        PlaybackState playback = new PlaybackState();
        // Several ticks can precede the first rendered frame on a busy client.
        check(!playback.finished(false) && !playback.finished(false));
        check(!playback.finished(true) && !playback.finished(true));
        check(playback.finished(false) && !playback.finished(false));
        check(!playback.finished(true));
        playback.reset();
        check(!playback.finished(false));
        CameraMotion motion = new CameraMotion();
        float peak = (float) dev.calamidade_awakening.client.geometry.Timeline.envelope(.61, .58, .60, .625, .75);
        check(peak == 1 && peak * .22f > .001f); // old unconditional impulse exceeds compositor threshold
        for (int i = 0; i < 10000; i++) {
            motion.reset();
            motion.builtIn(false, peak, 1, true, "silent", i);
            motion.builtIn(true, peak, 0, true, "zero", i);
            motion.builtIn(true, peak, 1, false, "accessibility", i);
            check(motion.amount() == 0);
            motion.builtIn(true, peak, 1, true, "prism", i);
            check(motion.amount() == .22f);
            motion.request(.4f, "addon", i);
            motion.request(.4f, "addon", i);
            check(motion.amount() == .4f);
        }
        for (int i = 0; i < 4; i++) check(EndReason.decode(i).code() == i);
        check(!EndReason.COMPLETE.cancelDecals() && !EndReason.COMPLETE.cutTrails());
        check(EndReason.STOP.cancelDecals() && EndReason.STOP.cutTrails());
        check(EndReason.ANCHOR_LOST.cancelDecals() && !EndReason.ANCHOR_LOST.cutTrails());
        try { EndReason.decode(255); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { check(true); }

        var locked = DecalReceivers.Mode.LOCKED;
        check(!DecalReceivers.drawable(locked, -1));
        check(!DecalReceivers.drawable(DecalReceivers.Mode.SOLID, -1));
        check(DecalReceivers.drawable(locked, 0));
        check(DecalReceivers.drawable(DecalReceivers.Mode.NONE, -1));
        int[] bounds = {-3, -1, -2, 3, 1, 2};
        var grid = new DecalReceivers.Grid(locked, bounds);
        grid.capture((x, y, z) -> y == 0 ? 3 : 0, null);
        grid.change(-2, 0, 0, false, 0, false);
        for (int i = 0; i < 1000; i++) {
            check(!grid.invalidateChunk(5, 4) && grid.captured());
            check(grid.invalidateChunk(0, 0) && !grid.captured());
            var next = new DecalReceivers.Grid(locked, bounds);
            boolean loaded = i % 2 != 0;
            next.capture((x, y, z) -> y == 0 && (loaded || x < 0) ? 3 : 0, grid);
            check(!next.receives(-2, 0, 0) && next.receives(1, 0, 0) == loaded);
            grid = next;
        }
        System.out.println("Stability: " + checks + " checks passed");
    }
}
