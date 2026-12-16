package dev.calamidade_awakening.compute;

/**
 * How Calamidade runs its background computation (0.21.x, Calamidade Compute Engine, phase B).
 *
 * <ul>
 *   <li>{@link #VANILLA}: exactly what the mod did before the engine: the same fixed pools, unbounded queues, plans of
 *   anchored edits on the server thread, a blocking wait at the commit marker. The default.</li>
 *   <li>{@link #CPU_MULTI}: a budgeted pool of lower-priority workers with a bounded queue (backpressure), plans that
 *   are still queued at the marker run on the server thread instead of waiting behind others, and large plans on the
 *   server thread split across the workers with the server thread taking part.</li>
 *   <li>{@link #AUTO}: reserved. It has no rule yet and behaves as {@link #VANILLA} until in-game measurements give one
 *   (see {@code engineering-knowledge/decisions/0005-compute-executor.md}).</li>
 * </ul>
 */
public enum ComputeMode {
    VANILLA, CPU_MULTI, AUTO;

    /** The mode that actually runs: {@link #AUTO} has no rule yet and runs as {@link #VANILLA}. */
    public ComputeMode effective() {
        return this == AUTO ? VANILLA : this;
    }
}
