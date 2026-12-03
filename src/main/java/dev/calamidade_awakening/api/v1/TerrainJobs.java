package dev.calamidade_awakening.api.v1;

import dev.calamidade_awakening.net.StageNetwork;
import dev.calamidade_awakening.terrain.TerrainWorks;
import java.util.Optional;

/**
 * Control and progress of the terrain edits of a running instance (0.16.6), server side. An edit is addressed by the
 * {@link Effects.Handle} of its instance and its index in the definition's {@code terrain(...)} list (0-based). All
 * methods run on the server thread and are cheap (no world access); they return quietly when the instance or edit is
 * unknown, so an addon can call them from a boss phase, a command or a timeline cue without checks. The final state of
 * the last 64 finished or refused edits stays readable after their instance ended.
 *
 * <p>The progress is the <b>authoritative</b> one: visuals that must follow the real front (a beam end, a light, a
 * camera) read {@link Progress#fraction()} on the server and send what they need, or rely on the client's own front,
 * which is corrected by the same job clock. Gameplay never depends on client quality settings.
 *
 * <p>{@link #pause}, {@link #resume} and {@link #cancel} work on any edit; pause and resume only on a progressive one
 * ({@link TerrainEdit.Builder#progressive}) while it writes. Cancelling before the commit drops the plan (nothing
 * changes); cancelling during it halts the front where it is: what was written stays written and is recorded for
 * undo exactly like a finished commit, nothing that was not written is recorded.
 */
public final class TerrainJobs {
    private TerrainJobs() {}

    /** Life of one edit. */
    public enum State {
        /** Unknown edit or instance (never existed, or ended and no longer among the last 64 finished edits). */
        UNKNOWN,
        /** Waiting for its plan marker. */
        WAITING,
        /** Planning on a worker thread. */
        PLANNING,
        /** Planned and checked, waiting for its commit marker. */
        READY,
        /** Waiting for an overlapping edit that is still writing (0.16.6 overlap protection). */
        QUEUED,
        /** Writing blocks (a progressive front advancing, or a commit spread over ticks). */
        WRITING,
        /** A progressive front paused by {@link #pause}. */
        PAUSED,
        /** Blocks written, finishing the border shell. */
        FINISHING,
        /** Finished: every planned block that was allowed was written. */
        DONE,
        /** Halted or cancelled during the commit: the front stopped where it was. */
        HALTED,
        /** Refused (config, protection, volume, world border) or cancelled before the commit: nothing changed. */
        REFUSED
    }

    /**
     * Progress of one edit.
     *
     * @param state    life state
     * @param planned  plan entries (blocks the plan would change), 0 before the plan
     * @param visited  plan entries the commit went through so far (written, skipped as protected or already equal)
     * @param written  blocks actually changed so far
     * @param released waves of the progression released so far (a non-progressive edit has 1 wave)
     * @param waves    waves of the progression (whole-block steps of the front, at most
     *                 {@link TerrainProgression#MAX_WAVES})
     * @param clock    job clock, ticks since the commit started; stops while paused and while the front waits for the
     *                 per-tick budget (backpressure)
     * @param lag      ticks the job clock is behind the game clock (0 when the front keeps up)
     */
    public record Progress(State state, long planned, long visited, long written, int released, int waves, int clock, int lag) {
        /** Fraction of the plan visited, 0..1 (1 when done; 0 before the commit). */
        public float fraction() {
            if (state == State.DONE) return 1;
            return planned <= 0 ? 0 : (float) Math.min(1.0, (double) visited / planned);
        }

        /** True while blocks are being written (writing, paused or finishing). */
        public boolean active() {
            return state == State.WRITING || state == State.PAUSED || state == State.FINISHING;
        }
    }

    private static final State[] STATES = State.values();

    /**
     * Progress of edit {@code index} of an instance; empty when unknown.
     *
     * @param handle instance returned by {@link Effects#start}
     * @param index  edit index in the definition's terrain list (0-based)
     * @return the progress, or empty
     */
    public static Optional<Progress> progress(Effects.Handle handle, int index) {
        long order = StageNetwork.orderOf(handle);
        if (order < 0) return Optional.empty();
        long[] p = TerrainWorks.progress(order, index);
        if (p == null) return Optional.empty();
        return Optional.of(new Progress(STATES[(int) p[0]], p[1], p[2], p[3], (int) p[4], (int) p[5], (int) p[6], (int) p[7]));
    }

    /**
     * Pauses a progressive front that is writing; its job clock stops and clients hold the front.
     *
     * @param handle instance
     * @param index  edit index (0-based)
     * @return true when it was writing and is now paused
     */
    public static boolean pause(Effects.Handle handle, int index) {
        long order = StageNetwork.orderOf(handle);
        return order >= 0 && TerrainWorks.pause(order, index);
    }

    /**
     * Resumes a paused front from where it stopped.
     *
     * @param handle instance
     * @param index  edit index (0-based)
     * @return true when it was paused
     */
    public static boolean resume(Effects.Handle handle, int index) {
        long order = StageNetwork.orderOf(handle);
        return order >= 0 && TerrainWorks.resume(order, index);
    }

    /**
     * Cancels an edit: before its commit nothing changes (refused); during it the front halts where it is, what was
     * written stays and is recorded for undo.
     *
     * @param handle instance
     * @param index  edit index (0-based)
     * @return true when something was cancelled
     */
    public static boolean cancel(Effects.Handle handle, int index) {
        long order = StageNetwork.orderOf(handle);
        return order >= 0 && TerrainWorks.cancel(order, index);
    }
}
