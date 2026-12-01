package dev.calamidade_awakening.api;

import dev.calamidade_awakening.api.v1.EnergyMaterial;

/**
 * Pure mirror of the procedural energy materials of {@code calamidade_emission.glsl} (0.16.4): the same integer hash
 * bits, value noise, fractal sum, patterns, layer coordinates and layer application, in float arithmetic, plus the
 * packing of a material into the six texels the trail and beam shaders read. The Java and the GLSL must stay identical
 * (checked by {@code MaterialCheck} and by the WebGL comparison in {@code scripts/material_preview.cjs}); change one,
 * change the other.
 */
public final class EnergyMaterialMath {
    private EnergyMaterialMath() {}

    /** Texels of a packed material: layer A (2), layer B (2), clock (time, warp, distort, seed), hot (rgb, scale). */
    public static final int TEXELS = 6;

    /** lowbias32. */
    public static int hashU(int x) {
        x ^= x >>> 16;
        x *= 0x7feb352d;
        x ^= x >>> 15;
        x *= 0x846ca68b;
        x ^= x >>> 16;
        return x;
    }

    /** Hash of a lattice point to 0..1 (exactly the GLSL {@code caeHash3}). */
    public static float hash3(int x, int y, int z) {
        int h = hashU(x ^ hashU(y ^ hashU(z + 0x9e3779b9)));
        return (float) (h & 0xffffffffL) * (1f / 4294967296f);
    }

    /** Wraps a lattice coordinate into 0..period-1 (period 0: unchanged). */
    public static int wrap(int x, int period) {
        return period > 0 ? x - period * (int) Math.floor((float) x / (float) period) : x;
    }

    private static float mix(float a, float b, float t) { return a * (1 - t) + b * t; }

    /** Value noise over (x, y, z), 0..1, seamless along x with {@code period} when positive. */
    public static float noise3(float px, float py, float pz, int period) {
        float ix = (float) Math.floor(px), iy = (float) Math.floor(py), iz = (float) Math.floor(pz);
        float fx = px - ix, fy = py - iy, fz = pz - iz;
        float ux = fx * fx * (3 - 2 * fx), uy = fy * fy * (3 - 2 * fy), uz = fz * fz * (3 - 2 * fz);
        int x0 = wrap((int) ix, period), x1 = wrap((int) ix + 1, period), y0 = (int) iy, z0 = (int) iz;
        float a = hash3(x0, y0, z0), b = hash3(x1, y0, z0), c = hash3(x0, y0 + 1, z0), d = hash3(x1, y0 + 1, z0);
        float e = hash3(x0, y0, z0 + 1), g = hash3(x1, y0, z0 + 1), h = hash3(x0, y0 + 1, z0 + 1), k = hash3(x1, y0 + 1, z0 + 1);
        float lo = mix(mix(a, b, ux), mix(c, d, ux), uy);
        float hi = mix(mix(e, g, ux), mix(h, k, ux), uy);
        return mix(lo, hi, uz);
    }

    /** Fractal sum of 1..4 octaves, 0..1. */
    public static float fbm(float px, float py, float pz, int period, int octaves) {
        float sum = 0, amp = .5f, norm = 0;
        for (int o = 0; o < 4 && o < octaves; o++) {
            sum += amp * noise3(px, py, pz, period);
            norm += amp;
            px = px * 2 + 19; py = py * 2 + 7; pz = pz * 1.7f + 3;
            period *= 2;
            amp *= .5f;
        }
        return sum / norm;
    }

    private static float smoothstep(float e0, float e1, float x) {
        float t = Math.clamp((x - e0) / (e1 - e0), 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    /** Pattern value at the scaled coordinate (ordinal of {@link EnergyMaterial.Pattern}; TEXTURE gives 1). */
    public static float pattern(int pattern, float cx, float cy, float z, float s, int period, int octaves) {
        switch (pattern) {
            case 0 -> {
                float n = fbm(cx, cy, z, period, octaves);
                return Math.clamp((n - .5f) * (1 + 3 * s) + .5f, 0f, 1f);
            }
            case 1 -> {
                float n = fbm(cx, cy, z, period, octaves);
                return (float) Math.pow(Math.clamp(1 - Math.abs(2 * n - 1), 0f, 1f), 1 + 6 * s);
            }
            case 2 -> {
                float n = fbm(cx, cy * 2, z, period, Math.min(octaves, 2));
                return (float) Math.exp(-Math.abs(2 * n - 1) * (8 + 50 * s));
            }
            case 3 -> {
                float n = fbm(cx, cy * 8, z, period, Math.min(octaves, 2));
                return (float) Math.pow(n, 1 + 4 * s);
            }
            case 4 -> {
                float ipx = (float) Math.floor(cx), ipy = (float) Math.floor(cy);
                float fpx = cx - ipx, fpy = cy - ipy;
                float f1 = 8, f2 = 8;
                for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
                    int qx = wrap((int) ipx + i, period), qy = (int) ipy + j;
                    float ox = .5f + .35f * (float) Math.sin(z * 1.7f + 6.2831853f * hash3(qx, qy, 7));
                    float oy = .5f + .35f * (float) Math.sin(z * 1.7f + 6.2831853f * hash3(qx, qy, 11));
                    float rx = i + ox - fpx, ry = j + oy - fpy;
                    float dd = rx * rx + ry * ry;
                    if (dd < f1) { f2 = f1; f1 = dd; } else if (dd < f2) f2 = dd;
                }
                float edge = (float) (Math.sqrt(f2) - Math.sqrt(f1));
                return 1 - smoothstep(0, .03f + .25f * (1 - s), edge);
            }
            case 5 -> {
                float n = fbm(cx, .37f, z, period, octaves);
                n = mix(n, noise3(cx, cy * .5f, z + 9, period), .25f);
                return (float) Math.pow(n, 1 + 5 * s) * (1 + 2 * s);
            }
            case 6 -> { return (float) Math.pow(.5f + .5f * (float) Math.cos(6.2831853f * cy), 1 + 8 * s); }
            case 7 -> { return (float) Math.pow(.5f + .5f * (float) Math.cos(6.2831853f * cx), 1 + 8 * s); }
            case 8 -> {
                float ipx = (float) Math.floor(cx), ipy = (float) Math.floor(cy);
                float fpx = cx - ipx, fpy = cy - ipy;
                int qx = wrap((int) ipx, period), qy = (int) ipy;
                float h = hash3(qx, qy, 3);
                if (h < .2f) return 0;
                float d = 1;
                for (int k = 0; k < 3; k++) {
                    int ia = (int) (hash3(qx, qy, 20 + k) * 9), ib = (int) (hash3(qx, qy, 40 + k) * 9);
                    if (ib == ia) ib = (ia + 4) % 9;
                    float ax = .2f + .3f * (ia % 3), ay = .2f + .3f * (ia / 3);
                    float bx = .2f + .3f * (ib % 3), by = .2f + .3f * (ib / 3);
                    float pqx = fpx - ax, pqy = fpy - ay, bax = bx - ax, bay = by - ay;
                    float t = Math.clamp((pqx * bax + pqy * bay) / Math.max(bax * bax + bay * bay, 1e-6f), 0f, 1f);
                    float ex = pqx - bax * t, ey = pqy - bay * t;
                    d = Math.min(d, (float) Math.sqrt(ex * ex + ey * ey));
                }
                float w = .035f + .05f * (1 - s);
                return (1 - smoothstep(w, w + .03f, d)) * (.65f + .35f * (float) Math.sin(z * 2 + h * 6.2831853f));
            }
            default -> { return 1; }
        }
    }

    /** Signed profile distortion at a planar position (the GLSL {@code caeDistortion}). */
    public static float distortion(float px, float py, float time, float amount, float seed) {
        if (amount <= 0) return 0;
        float n = noise3(px * 2 + seed * 13, py * 1.5f, time * 1.3f, 0)
            + .5f * noise3(px * 4.3f, py * 3.1f + seed * 7, time * 2.1f + 7, 0);
        return (n / 1.5f - .5f) * 2 * amount;
    }

    /**
     * Layer code: pattern + 16 × target + 128 × op + 256 × space + 1024 × (octaves - 1).
     */
    public static int code(EnergyMaterial.Layer layer, int octaves) {
        return layer.pattern().ordinal() + 16 * layer.target().ordinal() + 128 * layer.op().ordinal()
            + 256 * layer.space().ordinal() + 1024 * (Math.clamp(octaves, 1, 4) - 1);
    }

    /** Noise octaves per quality profile: LOW 2, BALANCED and HIGH 3, ULTRA (and the test profile) 4. */
    public static int octaves(String profile) {
        return switch (profile) {
            case "LOW" -> 2;
            case "BALANCED", "HIGH" -> 3;
            default -> 4;
        };
    }

    /** Layers drawn per quality profile: LOW only the first, the others every layer. */
    public static int layers(String profile) { return "LOW".equals(profile) ? 1 : EnergyMaterial.MAX_LAYERS; }

    /**
     * Writes the six texels of a material at {@code k} of {@code out} and returns the next index: layers A and B
     * (absent: code -1), the clock (seconds × speed, warp, distort, seed) and the hot color (linear × intensity × gain,
     * scale multiplier). {@code maxLayers} and {@code octaves} come from the quality profile.
     */
    public static int pack(EnergyMaterial m, EnergyMaterial.State st, double seconds, float seed, float gain, int maxLayers,
                           int octaves, float[] out, int k) {
        for (int i = 0; i < EnergyMaterial.MAX_LAYERS; i++) {
            if (i < m.layerCount() && i < maxLayers) {
                EnergyMaterial.Layer l = m.layer(i);
                float amount = i == 0 ? st.amount() : st.amount2();
                if (l.op() == EnergyMaterial.Op.MULTIPLY) amount = Math.min(amount, 1);
                k = put(out, k, code(l, octaves), l.scaleU(), l.scaleV(), amount);
                k = put(out, k, l.speedU(), l.speedV(), l.evolve(), l.sharpness());
            } else {
                k = put(out, k, -1, 0, 0, 0);
                k = put(out, k, 0, 0, 0, 0);
            }
        }
        // The clock stays small enough for float precision (patterns repeat far beyond any effect's length).
        float time = (float) ((seconds * st.speed()) % 4096.0);
        k = put(out, k, time, st.warp(), st.distort(), seed);
        float[] c = new float[3];
        dev.calamidade_awakening.api.v1.Emission.linear(m.hotColor(), c);
        float h = st.hot() * gain;
        return put(out, k, c[0] * h, c[1] * h, c[2] * h, st.scale());
    }

    private static int put(float[] out, int k, float x, float y, float z, float w) {
        out[k] = x; out[k + 1] = y; out[k + 2] = z; out[k + 3] = w;
        return k + 4;
    }
}
