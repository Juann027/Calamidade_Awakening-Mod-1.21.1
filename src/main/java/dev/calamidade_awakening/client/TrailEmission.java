package dev.calamidade_awakening.client;

import dev.calamidade_awakening.api.EmissionRows;
import dev.calamidade_awakening.api.PrimitiveMesher;
import dev.calamidade_awakening.api.TrailBudget;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Primitive;
import dev.calamidade_awakening.api.v1.Trail;

/**
 * Emission rows of the trails and primitives drawn this frame (0.16.1; primitives and the extended texels since
 * 0.16.4). The packing is the pure {@link EmissionRows}; this class owns the data texture {@code trail.fsh} reads
 * through the row index each vertex carries in UV2 (0 = the 0.16.0 path). Nothing is allocated or uploaded while no
 * host has an emission; a host never needs its own draw call or shader for its style.
 */
final class TrailEmission {
    static final int ROWS = TrailBudget.MAX_TRAILS + PrimitiveMesher.MAX_PER_FRAME
        + dev.calamidade_awakening.api.ParticleBudget.MAX_LOOKS;
    private final EmissionRows rows = new EmissionRows(ROWS);
    private DataTexture texture;

    /** Starts a frame. */
    void begin() { rows.begin(); }

    /** Rows written this frame. */
    int count() { return rows.count(); }

    /** Rows of this frame that contribute to the selective bloom. */
    int bloomRows() { return rows.bloomRows(); }

    /** Next row index + 1 for a host of this frame, or 0 when the table is full (the host falls back to its plain path). */
    int reserve() { return rows.reserve(); }

    /** Writes the row of a trail reserved by {@link #reserve()}. */
    void write(Trail tr, Trail.State st, Emission em, Emission.State es, float spread, float bloom, float v0, float v1,
               EmissionRows.Context ctx) {
        rows.writeTrail(tr, st, em, es, spread, bloom, v0, v1, ctx);
    }

    /** Writes the row of a primitive reserved by {@link #reserve()}. */
    void write(Primitive p, Primitive.State st, Emission em, Emission.State es, float spread, float bloom, float v0, float v1,
               EmissionRows.Context ctx) {
        rows.writePrimitive(p, st, em, es, spread, bloom, v0, v1, ctx);
    }

    /** 0.16.8: writes the row of a particle emitter's look reserved by {@link #reserve()}. */
    void writeParticle(Primitive p, Primitive.State st, Emission em, Emission.State es, float spread, float bloom, float v0,
                       float v1, EmissionRows.Context ctx) {
        rows.writeParticle(p, st, em, es, spread, bloom, v0, v1, ctx);
    }

    /** Uploads this frame's rows; returns the texture id (0 when nothing was written). */
    int upload() {
        if (rows.count() == 0) return 0;
        if (texture == null) texture = new DataTexture(EmissionRows.TEXELS, ROWS);
        return texture.upload(rows.data(), rows.count());
    }

    /** Releases the texture (resource reload, logout). */
    void release() {
        if (texture != null) texture.release();
        texture = null;
        rows.clearCache();
    }
}
