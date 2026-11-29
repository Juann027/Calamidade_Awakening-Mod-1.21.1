package dev.calamidade_awakening.client;

import dev.calamidade_awakening.api.EmissionMath;
import dev.calamidade_awakening.api.TrailBudget;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Trail;

/**
 * Emission rows of the trails drawn this frame (0.16.1). One row per emissive trail in a small RGBA32F texture
 * ({@link EmissionMath#TRAIL_TEXELS} texels), read by {@code trail.fsh} through the row index each vertex carries in
 * UV2 (0 = the 0.16.0 path): animated parameters, linear colors already multiplied by their intensities, V range of
 * the texture, and two 16-entry tables (longitudinal tint × intensity, body gradient). Nothing is allocated or
 * uploaded while no trail has an emission; a trail never needs its own draw call or shader for its style.
 *
 * <p>Row texels: 0 core × intensity, core width; 1 inner halo × intensity, spread; 2 outer halo × intensity,
 * white-hot; 3 body, offset, codes, bloom; 4 v0, v1, bloom radius, opacity (state alpha × weight); 5 left edge color,
 * backdrop;
 * 6 right edge color; 7-8 the across curve at 8 points; 9-24 the along table; 25-40 the body table.
 */
final class TrailEmission {
    static final int ROWS = TrailBudget.MAX_TRAILS;
    private final float[] data = new float[EmissionMath.TRAIL_TEXELS * 4 * ROWS];
    private final float[] c = new float[3], tint = new float[3];
    private DataTexture texture;
    private int count, bloomRows;

    /** Starts a frame. */
    void begin() { count = 0; bloomRows = 0; }

    /** Rows written this frame. */
    int count() { return count; }

    /** Rows of this frame that contribute to the selective bloom. */
    int bloomRows() { return bloomRows; }

    /** Next row index + 1 for a trail of this frame, or 0 when the table is full (the trail falls back to 0.16.0). */
    int reserve() { return count < ROWS ? count + 1 : 0; }

    /**
     * Writes the row reserved by {@link #reserve()} (must be {@code count + 1}). {@code spread} is the outer halo
     * spread actually drawn (quality capped), {@code bloom} the bloom strength allowed this frame (0 without bloom).
     */
    void write(Trail tr, Trail.State st, Emission em, Emission.State es, float spread, float bloom, float v0, float v1) {
        int k = count * EmissionMath.TRAIL_TEXELS * 4;
        // Core and halo follow the trail brightness linearly; the body keeps its 0.16.0 display meaning (i^2.2).
        float gain = es.gain() * st.intensity();
        float bodyGain = es.gain() * EmissionMath.linearIntensity(st.intensity());
        boolean covering = tr.blend() != Trail.Blend.ADDITIVE;
        int flags = (em.along() != null ? 1 : 0) | (covering ? 2 : 0) | (tr.blend() == Trail.Blend.PREMULTIPLIED ? 4 : 0);
        Emission.linear(em.coreColor(), c);
        k = put(k, c[0] * es.coreIntensity() * gain, c[1] * es.coreIntensity() * gain, c[2] * es.coreIntensity() * gain, es.coreWidth());
        Emission.linear(em.haloInner(), c);
        k = put(k, c[0] * es.haloIntensity() * gain, c[1] * es.haloIntensity() * gain, c[2] * es.haloIntensity() * gain, spread);
        Emission.linear(em.haloOuter(), c);
        k = put(k, c[0] * es.haloIntensity() * gain, c[1] * es.haloIntensity() * gain, c[2] * es.haloIntensity() * gain, es.whiteHot());
        k = put(k, es.body() * bodyGain, es.offset(), EmissionMath.codes(em, flags), bloom);
        k = put(k, v0, v1, em.bloomRadius(), Math.clamp(st.alpha() * st.weight(), 0f, 1f));
        Emission.linear(tr.edgeColorA(), c);
        k = put(k, c[0], c[1], c[2], covering ? 0 : es.backdrop());
        Emission.linear(tr.edgeColorB(), c);
        k = put(k, c[0], c[1], c[2], 0);
        Trail.Curve across = em.across();
        for (int i = 0; i < 8; i++) data[k++] = Math.max(0, across.at(i / 7f));
        Trail.Curve along = em.along();
        for (int i = 0; i < EmissionMath.LUT; i++) {
            float t = i / (EmissionMath.LUT - 1f);
            em.gradientLinear(t, c);
            k = put(k, c[0], c[1], c[2], along == null ? 1 : Math.max(0, along.at(t)));
        }
        Emission.linear(st.tint(), tint);
        int[] gradient = tr.gradient(); // 1..8 stops, only for emissive trails
        for (int i = 0; i < EmissionMath.LUT; i++) {
            float t = i / (EmissionMath.LUT - 1f);
            Emission.linearRamp(gradient, t, c);
            k = put(k, c[0] * tint[0], c[1] * tint[1], c[2] * tint[2], 0);
        }
        count++;
        if (bloom > 0) bloomRows++;
    }

    /** Uploads this frame's rows; returns the texture id (0 when nothing was written). */
    int upload() {
        if (count == 0) return 0;
        if (texture == null) texture = new DataTexture(EmissionMath.TRAIL_TEXELS, ROWS);
        return texture.upload(data, count);
    }

    /** Releases the texture (resource reload, logout). */
    void release() {
        if (texture != null) texture.release();
        texture = null;
    }

    private int put(int k, float x, float y, float z, float w) {
        data[k] = x; data[k + 1] = y; data[k + 2] = z; data[k + 3] = w;
        return k + 4;
    }
}
