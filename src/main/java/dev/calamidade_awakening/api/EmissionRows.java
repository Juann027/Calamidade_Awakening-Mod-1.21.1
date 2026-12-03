package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.EnergyMaterial;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Primitive;
import dev.calamidade_awakening.api.v1.Trail;

/**
 * Emission rows of the trail lane (pure; 0.16.1, extended in 0.16.4). One row of {@link #TEXELS} RGBA32F texels per
 * emissive host drawn this frame — a {@link Trail} or a {@link Primitive} — read by {@code trail.fsh} through the
 * row index each vertex carries. The client uploads {@link #data()} into a data texture; the WebGL preview and the pure
 * tests use the same packing.
 *
 * <p>Texels: 0 core × intensity, core width; 1 inner halo × intensity, spread; 2 outer halo × intensity, white-hot;
 * 3 body, offset, codes, bloom; 4 v0, v1, bloom radius, opacity; 5 left edge color, backdrop; 6 right edge color; 7-8
 * the across curve at 8 points; 9-24 the along table (tint × intensity); 25-40 the body table. Since 0.16.4, read only
 * when the row's flags ask for them ({@link #FLAG_EXTENDED}, {@link #FLAG_MATERIAL}): 41 rim × intensity, rim width;
 * 42 heat, texture detail, shape mode (0 strip, 1 radial, 2 flat), arc; 43 ring inner radius, ring band half-width
 * (fractions of the outer radius), rotation (turns), texture U offset; 44-49 the material
 * ({@link EnergyMaterialMath#pack}). A row without those flags is exactly the 0.16.1 row.
 */
public final class EmissionRows {
    /** Texels per row. */
    public static final int TEXELS = 50;
    /** First extended texel and first material texel. */
    public static final int EXTENDED = 41, MATERIAL = 44;
    /** Row flag: texels 41-43 hold rim, heat, detail and the primitive shape. */
    public static final int FLAG_EXTENDED = 16;
    /** Row flag: texels 44-49 hold a material. */
    public static final int FLAG_MATERIAL = 32;
    /**
     * Row flag (0.16.8): a particle look. The shader reads the life fraction from the vertex (UV2) even for radial
     * shapes, so the emission {@code along} gradient runs over each particle's life, and tints and fades the result
     * with the vertex color. Rows without it are read exactly as before.
     */
    public static final int FLAG_PARTICLE = 64;
    /** Shape modes of texel 42.z. */
    public static final int STRIP = 0, RADIAL = 1, FLAT = 2;

    private final int rows;
    private final float[] data;
    private final float[] c = new float[3], tint = new float[3];
    private int count, bloomRows;
    private final java.util.Map<Object, float[]> tables = new java.util.IdentityHashMap<>();

    /** Rows of capacity {@code rows}. */
    public EmissionRows(int rows) {
        this.rows = rows;
        data = new float[TEXELS * 4 * rows];
    }

    /** Capacity in rows. */
    public int capacity() { return rows; }
    /** Row data (RGBA, {@link #TEXELS} texels per row, {@link #count()} rows written). */
    public float[] data() { return data; }
    /** Starts a frame. */
    public void begin() { count = 0; bloomRows = 0; }
    /** Rows written this frame. */
    public int count() { return count; }
    /** Rows of this frame that contribute to the selective bloom. */
    public int bloomRows() { return bloomRows; }
    /** Next row index + 1, or 0 when the table is full (the host falls back to its plain path). */
    public int reserve() { return count < rows ? count + 1 : 0; }
    /** Forgets the cached per-host tables (resource reload, logout). */
    public void clearCache() { tables.clear(); }

    /**
     * Shape and time context of a row (0.16.4). {@code mode} 0 strip, 1 radial, 2 flat; {@code inner} and {@code band}
     * the ring's inner radius and band half-width as fractions of the outer radius (a disc: 0 and 1); {@code rotation}
     * in turns; {@code arc} 0..1; {@code uOffset} the texture U offset of radial shapes; {@code seconds} the instance's
     * real age; {@code seed} 0..1; {@code profile} the quality profile name; {@code timeline} the host instance's sampler
     * (material tracks; null samples the constants).
     */
    public record Context(int mode, float inner, float band, float rotation, float arc, float uOffset, double seconds,
                          float seed, String profile, dev.calamidade_awakening.api.v1.Timeline.Sampler timeline) {
        /** A trail's context (strip). */
        public static Context trail(double seconds, float seed, String profile,
                                    dev.calamidade_awakening.api.v1.Timeline.Sampler timeline) {
            return new Context(STRIP, 0, 1, 0, 1, 0, seconds, seed, profile, timeline);
        }
    }

    /**
     * Writes the row of a trail reserved by {@link #reserve()} (must be {@code count + 1}). {@code spread} is the outer
     * halo spread actually drawn (quality capped), {@code bloom} the bloom strength allowed this frame (0 without).
     */
    public void writeTrail(Trail tr, Trail.State st, Emission em, Emission.State es, float spread, float bloom, float v0,
                           float v1, Context ctx) {
        boolean covering = tr.blend() != Trail.Blend.ADDITIVE;
        int flags = (em.along() != null ? 1 : 0) | (covering ? 2 : 0) | (tr.blend() == Trail.Blend.PREMULTIPLIED ? 4 : 0)
            | (tr.kind() == Trail.Kind.SWEEP ? 8 : 0);
        float[] table = tables.computeIfAbsent(tr, k -> table(em, tr.gradient()));
        write(em, es, st.intensity(), Math.clamp(st.alpha() * st.weight(), 0f, 1f), covering, flags, spread, bloom, v0, v1,
            tr.edgeColorA(), tr.edgeColorB(), st.tint(), table, ctx);
    }

    /**
     * Writes the row of a primitive. {@code em} is its emission or {@link Emission#none()}; {@code es} the sampled
     * emission state.
     */
    public void writePrimitive(Primitive p, Primitive.State st, Emission em, Emission.State es, float spread, float bloom,
                               float v0, float v1, Context ctx) {
        boolean covering = p.blend() != Trail.Blend.ADDITIVE;
        int flags = (em.along() != null ? 1 : 0) | (covering ? 2 : 0) | (p.blend() == Trail.Blend.PREMULTIPLIED ? 4 : 0);
        float[] table = tables.computeIfAbsent(p, k -> table(em, p.gradient()));
        write(em, es, st.intensity(), Math.clamp(st.alpha() * st.weight(), 0f, 1f), covering, flags, spread, bloom, v0, v1,
            0xffffffff, 0xffffffff, st.tint(), table, ctx);
    }

    /**
     * Writes the row of a particle emitter's look (0.16.8): the template primitive's emission, material, texture and
     * blend, flagged {@link #FLAG_PARTICLE}. One row per emitter per frame, shared by all its particles.
     */
    public void writeParticle(Primitive p, Primitive.State st, Emission em, Emission.State es, float spread, float bloom,
                              float v0, float v1, Context ctx) {
        boolean covering = p.blend() != Trail.Blend.ADDITIVE;
        int flags = (em.along() != null ? 1 : 0) | (covering ? 2 : 0) | (p.blend() == Trail.Blend.PREMULTIPLIED ? 4 : 0)
            | FLAG_PARTICLE;
        float[] table = tables.computeIfAbsent(p, k -> table(em, p.gradient()));
        write(em, es, st.intensity(), Math.clamp(st.alpha() * st.weight(), 0f, 1f), covering, flags, spread, bloom, v0, v1,
            0xffffffff, 0xffffffff, st.tint(), table, ctx);
    }

    /** True when a row for this emission and shape needs the extended texels. */
    public static boolean extended(Emission em, Context ctx) {
        return em.extended() || ctx.mode() != STRIP || ctx.arc() < .999f;
    }

    private void write(Emission em, Emission.State es, float intensity, float opacity, boolean covering, int flags,
                       float spread, float bloom, float v0, float v1, int edgeA, int edgeB, int tintArgb, float[] table,
                       Context ctx) {
        int k = count * TEXELS * 4;
        EnergyMaterial material = em.material();
        EnergyMaterial.State ms = material == null ? null : material.sample(ctx.timeline());
        float flicker = ms == null ? 1 : material.flickerAt(ms.flicker(), ctx.seconds(), ctx.seed());
        // Core and halo follow the host brightness linearly; the body keeps its 0.16.0 display meaning (i^2.2).
        float gain = es.gain() * intensity * flicker;
        float bodyGain = es.gain() * EmissionMath.linearIntensity(intensity) * flicker;
        boolean ext = extended(em, ctx);
        if (ext) flags |= FLAG_EXTENDED;
        if (material != null) flags |= FLAG_MATERIAL;
        Emission.linear(em.coreColor(), c);
        k = put(k, c[0] * es.coreIntensity() * gain, c[1] * es.coreIntensity() * gain, c[2] * es.coreIntensity() * gain, es.coreWidth());
        Emission.linear(em.haloInner(), c);
        k = put(k, c[0] * es.haloIntensity() * gain, c[1] * es.haloIntensity() * gain, c[2] * es.haloIntensity() * gain, spread);
        Emission.linear(em.haloOuter(), c);
        k = put(k, c[0] * es.haloIntensity() * gain, c[1] * es.haloIntensity() * gain, c[2] * es.haloIntensity() * gain, es.whiteHot());
        k = put(k, es.body() * bodyGain, es.offset(), EmissionMath.codes(em, flags), bloom);
        k = put(k, v0, v1, em.bloomRadius(), opacity);
        Emission.linear(edgeA, c);
        k = put(k, c[0], c[1], c[2], covering ? 0 : es.backdrop());
        Emission.linear(edgeB, c);
        k = put(k, c[0], c[1], c[2], 0);
        // Texels 7..40 depend only on the host definition (plus the color ramp tint): computed once per host.
        System.arraycopy(table, 0, data, k, 8 + EmissionMath.LUT * 4);
        k += 8 + EmissionMath.LUT * 4;
        if (tintArgb == 0xffffffff) tint[0] = tint[1] = tint[2] = 1;
        else Emission.linear(tintArgb, tint);
        for (int i = 0, b = 8 + EmissionMath.LUT * 4; i < EmissionMath.LUT; i++, b += 3)
            k = put(k, table[b] * tint[0], table[b + 1] * tint[1], table[b + 2] * tint[2], 0);
        if (ext) {
            Emission.linear(em.rimColor(), c);
            float rim = es.rim() * gain;
            k = put(k, c[0] * rim, c[1] * rim, c[2] * rim, em.rimWidth());
            k = put(k, es.heat(), em.textureDetail(), ctx.mode(), ctx.arc());
            k = put(k, ctx.inner(), ctx.band(), ctx.rotation(), ctx.uOffset());
        } else k += 3 * 4;
        if (material != null) {
            String profile = ctx.profile();
            EnergyMaterialMath.pack(material, ms, ctx.seconds(), ctx.seed(), gain, EnergyMaterialMath.layers(profile),
                EnergyMaterialMath.octaves(profile), data, k);
        }
        count++;
        if (bloom > 0) bloomRows++;
    }

    /** Per-host constant tables: across (8), along (16 × rgba), body gradient (16 × rgb), all linear light. */
    private static float[] table(Emission em, int[] gradient) {
        float[] out = new float[8 + EmissionMath.LUT * 4 + EmissionMath.LUT * 3], c = new float[3];
        int k = 0;
        for (int i = 0; i < 8; i++) out[k++] = Math.max(0, em.across().at(i / 7f));
        Trail.Curve along = em.along();
        for (int i = 0; i < EmissionMath.LUT; i++) {
            float t = i / (EmissionMath.LUT - 1f);
            em.gradientLinear(t, c);
            out[k++] = c[0]; out[k++] = c[1]; out[k++] = c[2];
            out[k++] = along == null ? 1 : Math.max(0, along.at(t));
        }
        for (int i = 0; i < EmissionMath.LUT; i++) {
            Emission.linearRamp(gradient, i / (EmissionMath.LUT - 1f), c);
            out[k++] = c[0]; out[k++] = c[1]; out[k++] = c[2];
        }
        return out;
    }

    private int put(int k, float x, float y, float z, float w) {
        data[k] = x; data[k + 1] = y; data[k + 2] = z; data[k + 3] = w;
        return k + 4;
    }
}
