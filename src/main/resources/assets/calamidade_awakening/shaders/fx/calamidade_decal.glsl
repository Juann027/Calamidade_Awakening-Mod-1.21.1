// Calamidade 0.16.7: surface decals (Decal API), drawn inside the engine's terrain surface pass. Internal library:
// terrain.fsh includes calamidade_fx.glsl and calamidade_emission.glsl (noise, material) before this file and defines
// CaDecalData, CaDecalAtlas, CaDecalInfo, CaDecalSide and CaDecalMask. Pure mirrors: the projection weight
// (dev.calamidade_awakening.api.DecalMath.coverage) and the receiver lookup (DecalReceivers.Grid.visible); change one,
// change the other and run testDecals.
//
// One decal per row of CaDecalData (RGBA32F, 18 texels):
//   0: center (camera-relative, blocks), opacity (life envelope × alpha × weight × distance fade)
//   1: width axis (unit, image right), half-width (blocks)
//   2: length axis (unit, image up), half-length (blocks)
//   3: normal (unit), projection half-depth (blocks)
//   4: code (pattern 0-3, blend 4-5, round 6, texture 7, pixelated 8, reveal 9-10, material 11), normal filter,
//      edge softness, revealed fraction
//   5: surface color (display rgb, tint applied), reveal front glow
//   6: glow (display rgb × intensity × heat × envelope), seed 0..1
//   7: u scale, v scale, u offset, v offset
//   8: atlas rectangle of the current frame (x, y, w, h in atlas uv), all 0 without a ready texture
//   9: pattern scale, detail 0..1, time (s), 0
//  10..15: EnergyMaterial (EnergyMaterialMath.pack) when the material bit is set
//  16: receiver grid minimum corner (camera-relative, whole cells), mask texel offset in CaDecalMask
//  17: grid size in cells (x, y, z), mask mode (0 none: every surface receives; 1 surface-locked; 2 solid cells only)

vec4 decalTexel(int k, int i) {
    return texelFetch(CaDecalData, ivec2(k, i), 0);
}

// Projection weight in decal-local coordinates (x width, y length, z normal, blocks); facing = cos(surface normal,
// decal normal). Mirror of DecalMath.coverage.
float caDecalCoverage(vec3 l, float hw, float hl, float depth, float softness, bool round, float facing, float minFacing) {
    float az = abs(l.z);
    if (az > depth) return 0.0;
    vec2 uv = vec2(l.x / hw, l.y / hl);
    float r = round ? length(uv) : max(abs(uv.x), abs(uv.y));
    if (r > 1.0) return 0.0;
    float edge = 1.0 - smoothstep(1.0 - max(softness, 1e-3), 1.0, r);
    float deep = 1.0 - smoothstep(depth * 0.6, depth, az);
    float normal = smoothstep(minFacing, min(1.0001, minFacing + 0.15), facing);
    return edge * deep * normal;
}

// Bit idx of the mask that starts at texel offset of CaDecalMask (16 bits per channel). Mirror of DecalReceivers.bit.
bool caDecalBit(int offset, int idx) {
    int texel = offset + idx / 64;
    vec4 v = texelFetch(CaDecalMask, ivec2(texel % 1024, texel / 1024), 0);
    int sub = idx - (idx / 64) * 64;
    int ch = sub / 16;
    float f = ch == 0 ? v.x : ch == 1 ? v.y : ch == 2 ? v.z : v.w;
    return ((int(f + 0.5) >> (sub - ch * 16)) & 1) == 1;
}

// True when the grid cell c (grid-local) is inside the grid of size dims.
bool caDecalInGrid(ivec3 c, ivec3 dims) {
    return c.x >= 0 && c.y >= 0 && c.z >= 0 && c.x < dims.x && c.y < dims.y && c.z < dims.z;
}

// Receiver test of one surface point q (grid-local, blocks) with the step a its surface faces: the cell behind the
// surface receives and, when locked, the faced cell was open. Mirror of DecalReceivers.Grid.visible.
bool caDecalCellShows(vec3 q, ivec3 a, ivec3 dims, int offset, int mode) {
    ivec3 c = ivec3(floor(q));
    if (!caDecalInGrid(c, dims)) return false;
    int cells = dims.x * dims.y * dims.z;
    if (!caDecalBit(offset, c.x + dims.x * (c.z + dims.z * c.y))) return false;
    if (mode != 1) return true;
    ivec3 o = c + a;
    if (!caDecalInGrid(o, dims)) return false;
    return caDecalBit(offset + (cells + 63) / 64, o.x + dims.x * (o.z + dims.z * o.y));
}

// Whether the surface point p (camera-relative) with normal n receives decal i: always without a mask; otherwise the
// cell behind the surface (pushed in along the dominant axis of n, then along n itself for block edges, by an amount
// that grows with distance to absorb depth precision) must pass caDecalCellShows.
bool caDecalReceiver(vec3 p, vec3 n, int i) {
    vec4 t17 = decalTexel(17, i);
    int mode = int(t17.w + 0.5);
    if (mode == 0) return true;
    vec4 t16 = decalTexel(16, i);
    ivec3 dims = ivec3(t17.xyz + 0.5);
    int offset = int(t16.w + 0.5);
    vec3 an = abs(n);
    ivec3 a = an.x > an.y && an.x > an.z ? ivec3(n.x > 0.0 ? 1 : -1, 0, 0)
        : an.y > an.z ? ivec3(0, n.y > 0.0 ? 1 : -1, 0) : ivec3(0, 0, n.z > 0.0 ? 1 : -1);
    float eps = 0.02 + length(p) * 0.0015;
    vec3 q = p - t16.xyz;
    if (caDecalCellShows(q - vec3(a) * eps, a, dims, offset, mode)) return true;
    return caDecalCellShows(q - n * eps, a, dims, offset, mode);
}

// Procedural pattern at the normalized coordinate uv (-1..1 on both axes) and radius r: x = surface mask (opacity of
// the color), y = glow weight. scale repeats it, detail sharpens it, octaves follow the quality profile.
vec2 caDecalPattern(int pattern, vec2 uv, float r, float scale, float detail, float time, float seed, int octaves,
                    bool flashes) {
    vec2 sp = uv * scale;
    float sd = seed * 97.0;
    if (pattern == 1) {
        // SCORCH: ragged burn, darker toward the center, ember speckles inside.
        float n = caeFbm(vec3(sp * 1.8 + sd, 0.0), 0, octaves);
        float ragged = r + (n - 0.5) * 0.6;
        float mask = 1.0 - smoothstep(0.45, 1.0, ragged);
        mask *= 0.65 + 0.35 * caeFbm(vec3(sp * 4.0 - sd, 1.7), 0, octaves);
        float ember = smoothstep(0.55, 0.85, caeFbm(vec3(sp * 5.0 + sd * 2.0, time * 0.25), 0, octaves));
        float core = 1.0 - smoothstep(0.0, 0.7, ragged);
        return vec2(mask, mask * (ember * 0.85 + core * 0.35));
    }
    if (pattern == 2) {
        // CRACKS: fissures radiating from the center plus a cellular network; glow inside the cracks.
        float a = atan(uv.y, uv.x) / 6.2831853 + 0.5;
        float k = floor(6.0 + 8.0 * detail);
        float wob = (caeNoise3(vec3(r * 5.0 * scale, a * k * 0.7, sd), 0) - 0.5) * 0.9;
        float lane = abs(fract(a * k + wob * 0.35) - 0.5) / k * 6.2831853 * max(r, 0.05);
        float width = mix(0.10, 0.025, r) * (0.6 + 0.8 * (1.0 - detail));
        float radial = (1.0 - smoothstep(width * 0.4, width, lane)) * smoothstep(0.02, 0.12, r);
        float cells = caePattern(4, sp * 2.6 + sd, sd, detail, 0, octaves) * (1.0 - smoothstep(0.35, 0.95, r)) * 0.8;
        float crack = max(radial, cells) * (1.0 - smoothstep(0.82, 1.0, r));
        return vec2(crack, crack);
    }
    if (pattern == 3) {
        // RUNES: two rings, a band of glyph cells and an inner star.
        float a = atan(uv.y, uv.x) / 6.2831853 + 0.5;
        float lw = 0.012 + 0.02 * (1.0 - detail);
        float rings = max(1.0 - smoothstep(lw, lw * 2.0, abs(r - 0.93)), 1.0 - smoothstep(lw, lw * 2.0, abs(r - 0.62)));
        rings = max(rings, 1.0 - smoothstep(lw * 0.7, lw * 1.5, abs(r - 0.30)));
        float glyphs = 0.0;
        if (r > 0.66 && r < 0.89) {
            int cells = int(floor(8.0 + 16.0 * scale));
            glyphs = caePattern(8, vec2(a * float(cells), (r - 0.66) / 0.23), sd, detail, cells, 1);
        }
        float star = 0.0;
        if (r < 0.62) {
            float sides = 5.0;
            float sector = abs(fract(a * sides) - 0.5) * 2.0;
            float d = abs(r * cos((sector - 0.5) * 3.14159 / sides * 2.0) - 0.45) ;
            star = (1.0 - smoothstep(lw, lw * 2.2, d)) * smoothstep(0.1, 0.2, r);
        }
        float m = max(rings, max(glyphs, star));
        return vec2(m, m);
    }
    if (pattern == 4) {
        // FROST: pale sheet plus crystalline veins, densest at the center.
        float sheet = caeFbm(vec3(sp * 2.0 + sd, 0.0), 0, octaves);
        float veins = caePattern(2, sp * 1.6 + sd, sd * 0.1, detail, 0, octaves);
        float density = 1.0 - smoothstep(0.25, 1.0, r + (sheet - 0.5) * 0.5);
        float m = clamp(sheet * 0.6 * density + veins * density, 0.0, 1.0);
        return vec2(m, veins * density);
    }
    if (pattern == 5) {
        // SLASH: a tapered gash along the length with a hot core line.
        float along = clamp(abs(uv.y), 0.0, 1.0);
        float taper = 1.0 - along * along;
        float n = caeNoise3(vec3(uv.y * 6.0 * scale + sd, sd, 0.0), 0);
        float w = max(taper * (0.55 + 0.45 * n), 1e-3);
        float body = 1.0 - smoothstep(w * 0.55, w, abs(uv.x));
        float coreW = max(w * (0.12 + 0.15 * (1.0 - detail)), 1e-3);
        float core = exp(-(uv.x * uv.x) / (coreW * coreW)) * taper;
        return vec2(body, max(core, body * 0.25));
    }
    if (pattern == 6) {
        // RING: a band at the edge of the footprint with a broken, noisy rim.
        float n = caeFbm(vec3(sp * 3.0 + sd, time * 0.5), 0, octaves);
        float width = 0.05 + 0.12 * (1.0 - detail);
        float band = exp(-pow((r - 0.86 + (n - 0.5) * 0.08) / width, 2.0));
        float inner = (1.0 - smoothstep(0.0, 0.86, r)) * 0.18;
        return vec2(max(band, inner), band);
    }
    if (pattern == 7) {
        // CONTAMINATION: creeping blotches with pulsing cell edges.
        vec2 drift = vec2(time * 0.07, -time * 0.05);
        float blot = caeFbm(vec3(sp * 1.6 + sd + drift, time * 0.15), 0, octaves);
        float mask = smoothstep(0.42, 0.62, blot - r * 0.25) * (1.0 - smoothstep(0.75, 1.0, r));
        float cells = caePattern(4, sp * 3.0 + drift * 2.0 + sd, time * 0.6, detail, 0, octaves);
        float pulse = flashes ? 0.65 + 0.35 * sin(time * 3.0 + blot * 9.0) : 0.8;
        return vec2(mask, mask * (0.3 + cells * pulse));
    }
    // SOLID and TEXTURE: the footprint itself.
    return vec2(1.0, 1.0);
}

// Reveal: 0..1 visibility at the decal coordinate and an extra glow at the front. mode 0 radial, 1 linear (along the
// length, from its start), 2 angular (from the image top, clockwise).
vec2 caDecalReveal(int mode, vec2 uv, float r, float reveal, float seed) {
    if (reveal >= 0.999) return vec2(1.0, 0.0);
    float s = mode == 0 ? r : mode == 1 ? (uv.y + 1.0) * 0.5 : fract(0.25 - atan(uv.y, uv.x) / 6.2831853);
    s += (caeNoise3(vec3(uv * 4.0, seed * 31.0), 0) - 0.5) * 0.06;
    float vis = 1.0 - smoothstep(reveal - 0.03, reveal + 0.03, s);
    float front = exp(-pow((s - reveal) / 0.05, 2.0)) * step(0.001, reveal);
    return vec2(vis, front);
}

// Samples the decal texture (premultiplied rgba) at the normalized coordinate uv (-1..1), image right along +x and
// image up along +y, inside the atlas rectangle rect, repeated by scale and moved by offset.
vec4 caDecalTexture(vec2 uv, vec4 rect, vec4 xf, bool pixelated, float side) {
    vec2 f = fract((uv * 0.5 + 0.5) * xf.xy + xf.zw);
    f.y = 1.0 - f.y;
    vec2 a = rect.xy + f * rect.zw;
    if (pixelated) return textureLod(CaDecalAtlas, (floor(a * side) + 0.5) / side, 0.0);
    // Explicit gradients from the unwrapped coordinate (no seams at the fract wrap), clamped to the rectangle.
    vec2 g = (uv * 0.5 + 0.5) * xf.xy;
    vec2 gx = dFdx(g) * rect.zw, gy = dFdy(g) * rect.zw;
    vec2 halfTexel = vec2(0.5 / side);
    a = clamp(a, rect.xy + halfTexel, rect.xy + rect.zw - halfTexel);
    return textureGrad(CaDecalAtlas, a, gx, gy);
}

// Composes every decal over the scene color at the camera-relative surface point p with normal n. Returns the new
// color; the glow is accumulated into emission (the caller scales it by the screen-effects intensity).
vec3 caDecals(vec3 color, vec3 p, vec3 n, int count, int maxOverlap, int octaves, bool flashes, inout vec3 emission) {
    int used = 0;
    for (int i = 0; i < 64; i++) {
        if (i >= count || used >= maxOverlap) break;
        vec4 t0 = decalTexel(0, i);
        vec3 rel = p - t0.xyz;
        vec4 t1 = decalTexel(1, i);
        vec4 t2 = decalTexel(2, i);
        vec4 t3 = decalTexel(3, i);
        float reach = t1.w * t1.w + t2.w * t2.w + t3.w * t3.w;
        if (dot(rel, rel) > reach) continue;
        vec3 l = vec3(dot(rel, t1.xyz), dot(rel, t2.xyz), dot(rel, t3.xyz));
        vec4 t4 = decalTexel(4, i);
        int code = int(t4.x + 0.5);
        bool round = ((code >> 6) & 1) == 1;
        float cover = caDecalCoverage(l, t1.w, t2.w, t3.w, t4.z, round, dot(n, t3.xyz), t4.y);
        if (cover <= 0.0) continue;
        // 0.16.7 receiver fix: entities and later blocks occlude a surface-locked decal instead of receiving it.
        if (!caDecalReceiver(p, n, i)) continue;
        used++;
        vec2 uv = vec2(l.x / t1.w, l.y / t2.w);
        float r = round ? length(uv) : max(abs(uv.x), abs(uv.y));
        vec4 t5 = decalTexel(5, i);
        vec4 t6 = decalTexel(6, i);
        vec4 t9 = decalTexel(9, i);
        int pattern = code & 15;
        vec2 m = caDecalPattern(pattern, uv, r, t9.x, t9.y, t9.z, t6.w, octaves, flashes);
        vec3 surface = t5.rgb;
        if (((code >> 7) & 1) == 1) {
            vec4 tex = caDecalTexture(uv, decalTexel(8, i), decalTexel(7, i), ((code >> 8) & 1) == 1, CaDecalSide);
            vec3 texColor = tex.a > 1e-4 ? tex.rgb / tex.a : vec3(0.0);
            if (pattern == 8) { surface *= texColor; m = vec2(tex.a); }
            else m *= tex.a;
        } else if (pattern == 8) {
            continue;
        }
        vec2 rev = caDecalReveal((code >> 9) & 3, uv, r, t4.w, t6.w);
        float a = clamp(cover * t0.w * m.x * rev.x, 0.0, 1.0);
        int blend = (code >> 4) & 3;
        if (blend == 0) color = mix(color, surface, a);
        else if (blend == 1) color *= mix(vec3(1.0), surface, a);
        else color += surface * a;
        vec3 glow = t6.rgb * m.y;
        if (((code >> 11) & 1) == 1) {
            float hot;
            vec4 mm = caeMaterial(decalTexel(10, i), decalTexel(11, i), decalTexel(12, i), decalTexel(13, i),
                decalTexel(14, i), decalTexel(15, i).w, uv * 0.5 + 0.5, vec2(atan(uv.y, uv.x) / 6.2831853 + 0.5, r), round,
                hot);
            glow = glow * mm.z + decalTexel(15, i).rgb * hot * hot * m.y;
        }
        emission += (glow * rev.x + t6.rgb * t5.w * rev.y) * cover;
    }
    return color;
}
