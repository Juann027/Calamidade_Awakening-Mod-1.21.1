// Calamidade 0.16.9: analytical celestial bodies (Celestial.Solid). Shared by the core shaders sky_sprite (sky images)
// and celestial (sun and moon replacements); needs calamidade_emission.glsl imported first (noise, sRGB). Pure Java
// mirror of the silhouette and terminator: dev.calamidade_awakening.api.CelestialSolidMath.
//
// Billboard frame: x to the quad's right, y to its top, z toward the viewer; q = position on the quad in body radii.
// The view ray is orthographic (the body is at infinity): origin (q, 3), direction (0, 0, -1).
//
// Data row (CelestialSolidMath.pack), 20 RGBA32F texels from `base`:
//  0 shape+1 (0 = no solid), pixels, level 0..3, octaves      1 light (billboard xyz), 1 = self-luminous
//  2 terminator softness, ambient, limb, toon steps           3 body x axis (billboard), polar radius
//  4 body y axis, clock (s)                                   5 body z axis, surface (0 TEXTURE 1 TERRAIN 2 ROCK 3 BANDS 4 STAR)
//  6..9 colors 0..3 (linear), w: scale, seed, bands, activity 10 cloud color, coverage
// 11 glow color × intensity, pattern (0 none 1 cities 2 lava 3 fissures 4 energy)
// 12 atmosphere day × intensity, rim                          13 atmosphere twilight × intensity, halo spread
// 14 ring inner, outer, opacity, cloud angle (rad)            15 ring color A, flares
// 16 ring color B, 1 = textured surface map                   17 ambient color, storms
// 18 light color × intensity, terminator tint                 19 terminator tint color, sea level

vec4 casRow(sampler2D data, int row, int base, int k) {
    return texelFetch(data, ivec2(base + k, row), 0);
}

// Intersection in body space (shape: 0 sphere, 1 cube, 2 ellipsoid; o, d: ray origin and direction already rotated
// into the body). edge > 0 inside (an
// edge function for one-pixel antialiasing); t: distance along the ray; p: local hit; n: local normal.
bool casHit(int shape, vec3 o, vec3 d, float polar, out float edge, out float t, out vec3 p, out vec3 n) {
    if (shape == 1) {
        float h = 0.7;
        vec3 dd = mix(d, vec3(1e-6), vec3(lessThan(abs(d), vec3(1e-6))));
        vec3 t0 = (vec3(-h) - o) / dd, t1 = (vec3(h) - o) / dd;
        vec3 lo = min(t0, t1), hi = max(t0, t1);
        float tn = max(max(lo.x, lo.y), lo.z), tf = min(min(hi.x, hi.y), hi.z);
        edge = tf - tn;
        t = tn;
        p = o + d * tn;
        n = lo.x >= lo.y && lo.x >= lo.z ? vec3(sign(p.x), 0.0, 0.0)
            : (lo.y >= lo.z ? vec3(0.0, sign(p.y), 0.0) : vec3(0.0, 0.0, sign(p.z)));
        return edge > 0.0;
    }
    vec3 s = vec3(1.0, 1.0 / polar, 1.0);
    vec3 os = o * s, ds = d * s;
    float a = dot(ds, ds), b = dot(os, ds), c = dot(os, os) - 1.0;
    float disc = b * b - a * c;
    edge = disc / a;
    t = (-b - sqrt(max(disc, 0.0))) / a;
    p = o + d * t;
    n = normalize(p * s * s);
    return disc > 0.0;
}

float casNoise(vec3 p, int octaves) {
    return octaves <= 0 ? 0.5 : caeFbm(p, 0, octaves);
}

// Equirectangular (sphere) or per-face (cube) lookup of the host texture inside its cell `rect`.
vec3 casMap(sampler2D surf, vec4 rect, float lodMax, int shape, vec3 p, vec3 u, vec3 nLocal, float footprint) {
    vec2 st;
    if (shape == 1) {
        vec3 a = abs(nLocal);
        vec2 f = a.x > 0.5 ? vec2(p.z * sign(p.x), -p.y) : (a.y > 0.5 ? vec2(p.x, p.z * sign(p.y)) : vec2(-p.x * sign(p.z), -p.y));
        st = clamp(f / 1.4 + 0.5, 0.0, 1.0);
    } else {
        st = vec2(atan(u.z, u.x) * 0.15915494 + 0.5, acos(clamp(u.y, -1.0, 1.0)) * 0.31830989);
    }
    vec2 size = vec2(textureSize(surf, 0)) * abs(rect.zw - rect.xy);
    float lod = clamp(log2(max(size.x * footprint * 0.16, 1e-4)), 0.0, lodMax);
    return caeToLinear(textureLod(surf, mix(rect.xy, rect.zw, st), lod).rgb);
}

// Procedural surface (linear) and the land mask (cities).
vec3 casSurface(int kind, vec3 u, vec3 c0, vec3 c1, vec3 c2, vec3 c3, float scale, float seed, float bands, float activity,
                float storms, float sea, float time, int octaves, int level, out float land) {
    land = 1.0;
    vec3 off = vec3(seed * 1.37, seed * 0.71, seed * 2.13);
    if (kind == 1) {
        if (level == 0) { land = 0.5; return mix(c0, c1, 0.45); }
        float h = casNoise(u * scale + off, octaves);
        h = clamp((h - 0.5) * 1.6 + 0.5, 0.0, 1.0);
        land = smoothstep(sea - 0.01, sea + 0.01, h);
        vec3 ocean = mix(c0 * 0.6, c0, smoothstep(0.0, max(sea, 1e-3), h));
        vec3 ground = mix(c1, c2, smoothstep(sea, 1.0, h));
        vec3 col = mix(ocean, ground, land);
        float ice = smoothstep(0.80, 0.90, abs(u.y) + (h - 0.5) * 0.25);
        return mix(col, c3, ice);
    }
    if (kind == 2) {
        if (level == 0) return c0;
        float h = casNoise(u * scale + off, octaves);
        float m = casNoise(u * scale * 0.35 + off.zxy, min(octaves, 2));
        vec3 col = mix(c0, c1, smoothstep(0.3, 0.8, h));
        col = mix(col, c2, smoothstep(0.55, 0.65, m) * 0.85);
        float ridge = 1.0 - abs(2.0 * casNoise(u * scale * 2.3 + off.yzx, 1) - 1.0);
        return mix(col, c3, smoothstep(0.72, 0.96, ridge) * 0.3);
    }
    if (kind == 3) {
        if (level == 0) return mix(c0, c1, 0.5);
        float tb = level >= 1 ? (casNoise(u * scale * 2.0 + off + vec3(time * 0.02 * (0.3 + activity), 0.0, 0.0), octaves) - 0.5) : 0.0;
        float v = (u.y + tb * 0.18 * (0.4 + activity)) * bands;
        vec3 col = mix(c0, c1, 0.5 + 0.5 * sin(v * 3.14159));
        col = mix(col, c2, (0.5 + 0.5 * sin(v * 9.4 + tb * 6.0)) * 0.3);
        if (storms > 0.0 && level >= 1) {
            for (int i = 0; i < 2; i++) {
                float fi = float(i);
                float lat = (fract(sin(seed * 12.9 + fi * 78.2) * 437.5) - 0.5) * 1.1;
                float lon = fract(sin(seed * 4.1 + fi * 31.7) * 912.3) * 6.2831853;
                vec3 c = vec3(cos(lon) * sqrt(1.0 - lat * lat), lat, sin(lon) * sqrt(1.0 - lat * lat));
                vec3 dv = u - c;
                float e = length(vec3(dv.x, dv.y * 2.4, dv.z));
                float r = (i == 0 ? 0.22 : 0.12) * (0.5 + storms);
                col = mix(col, c3, (1.0 - smoothstep(r * 0.55, r, e)) * min(1.0, storms * 1.5));
            }
        }
        return col;
    }
    if (kind == 4) {
        if (level == 0) return c0;
        vec3 drift = vec3(time * 0.11, -time * 0.07, time * 0.13) * (0.2 + activity);
        float g = casNoise(u * scale * 3.0 + off + drift, octaves);
        vec3 col = mix(c1, c0, smoothstep(0.25, 0.75, g));
        float spot = smoothstep(0.80, 0.86, casNoise(u * scale * 1.1 + off.zyx, 1));
        return mix(col, c2, spot * activity);
    }
    return c0;
}

float casRingDensity(float rr, float inner, float outer, float seed, int level) {
    float edge = smoothstep(inner, inner + 0.03, rr) * (1.0 - smoothstep(outer - 0.03, outer, rr));
    if (level == 0) return edge * 0.8;
    float bandsN = caeNoise3(vec3(rr * 28.0, 0.5, seed), 0);
    float gap = smoothstep(0.08, 0.0, abs(rr - mix(inner, outer, 0.62)));
    return edge * (0.35 + 0.65 * bandsN) * (1.0 - 0.85 * gap);
}

// One fragment of an analytic body. Outputs `body`: premultiplied linear light and coverage (surface, rings); `glow`:
// light added around it (atmospheric halo, flares). `footprint` = one screen pixel in q units (fwidth), passed by the
// host so the antialiasing stays in uniform control flow.
void casShade(sampler2D data, int row, int base, sampler2D surf, vec4 rect, float lodMax, vec2 q, float footprint,
              out vec4 body, out vec3 glow) {
    body = vec4(0.0);
    glow = vec3(0.0);
    vec4 t0 = casRow(data, row, base, 0);
    int shape = int(t0.x + 0.5) - 1;
    int pixels = int(t0.y + 0.5);
    int level = int(t0.z + 0.5);
    int octaves = int(t0.w + 0.5);
    vec4 t1 = casRow(data, row, base, 1), t2 = casRow(data, row, base, 2);
    vec4 m0 = casRow(data, row, base, 3), m1 = casRow(data, row, base, 4), m2 = casRow(data, row, base, 5);
    vec3 L = t1.xyz;
    bool self = t1.w > 0.5;
    float time = m1.w;
    bool pixelSphere = pixels > 0 && shape != 1;
    if (pixelSphere) {
        float g = float(pixels) * 0.5;
        q = (floor(q * g) + 0.5) / g;
    }
    vec3 ob = vec3(q, 3.0);
    vec3 o = vec3(dot(m0.xyz, ob), dot(m1.xyz, ob), dot(m2.xyz, ob));
    vec3 d = -vec3(m0.z, m1.z, m2.z);
    float edge, t;
    vec3 p, n;
    bool hit = casHit(shape, o, d, m0.w, edge, t, p, n);
    // Coverage: one screen pixel of antialiasing by the edge function (crisp steps with a pixel grid).
    float fw = max(footprint * (shape == 1 ? 1.0 : 2.0), 1e-5);
    float cover = pixelSphere ? step(0.0, edge) : clamp(0.5 + edge / fw, 0.0, 1.0);
    if (!hit && edge < -fw) cover = 0.0;
    if (shape == 1 && pixels > 0) cover = step(0.0, edge);
    float r = length(q);
    vec4 t12 = casRow(data, row, base, 12), t13 = casRow(data, row, base, 13);
    vec4 t14 = casRow(data, row, base, 14);
    vec4 t18 = casRow(data, row, base, 18);
    vec3 lightCol = t18.rgb;
    vec3 Ll = vec3(dot(m0.xyz, L), dot(m1.xyz, L), dot(m2.xyz, L));
    // Rings: ray against the equatorial plane (local y = 0).
    vec4 ring = vec4(0.0);
    float ringT = 1e9;
    if (t14.y > 0.0 && abs(d.y) > 1e-5) {
        ringT = -o.y / d.y;
        vec3 pr = o + d * ringT;
        float rr = length(pr.xz);
        float dens = casRingDensity(rr, t14.x, t14.y, casRow(data, row, base, 7).w, level) * t14.z;
        if (dens > 0.0) {
            vec4 ta = casRow(data, row, base, 15), tb = casRow(data, row, base, 16);
            vec3 rc = mix(ta.rgb, tb.rgb, level == 0 ? 0.5 : caeNoise3(vec3(rr * 11.0, 1.5, 3.0), 0));
            float rl = self ? 1.0 : 0.3 + 0.7 * abs(dot(m1.xyz, L));
            if (!self && level >= 2) {
                // The body's shadow on the rings (a sphere of the body's size along the light).
                float b2 = dot(pr, Ll), c2 = dot(pr, pr) - (shape == 1 ? 0.8 : 1.0);
                if (b2 < 0.0 && b2 * b2 - c2 > 0.0) rl *= 0.08;
            }
            ring = vec4(rc * lightCol * rl * dens, dens);
        }
    }
    if (hit || cover > 0.0) {
        vec4 t5 = casRow(data, row, base, 5);
        vec4 c0 = casRow(data, row, base, 6), c1 = casRow(data, row, base, 7), c2 = casRow(data, row, base, 8),
            c3 = casRow(data, row, base, 9);
        vec4 t10 = casRow(data, row, base, 10), t11 = casRow(data, row, base, 11), t16 = casRow(data, row, base, 16),
            t17 = casRow(data, row, base, 17), t19 = casRow(data, row, base, 19);
        vec3 nb = n.x * m0.xyz + n.y * m1.xyz + n.z * m2.xyz;
        float mu = clamp(nb.z, 0.0, 1.0);
        vec3 ps = p;
        if (shape == 1 && pixels > 0) {
            // Block faces: the surface is looked up per texel of the face.
            float g = float(pixels) / 1.4;
            vec3 a = abs(n);
            vec3 snap = (floor(p * g) + 0.5) / g;
            ps = mix(snap, p, a);
        }
        vec3 u = normalize(ps);
        int kind = int(t5.w + 0.5);
        float land;
        vec3 surface;
        if (t16.w > 0.5 && kind == 0) surface = casMap(surf, rect, lodMax, shape, ps, u, n, footprint) * c0.rgb;
        else surface = casSurface(kind, u, c0.rgb, c1.rgb, c2.rgb, c3.rgb, c0.w, c1.w, c2.w, c3.w, t17.w, t19.w, time,
            octaves, level, land);
        if (kind == 0) land = 1.0;
        // Illumination: terminator band of the given softness, Lambert inside it, toon steps, limb, ambient.
        float ndl = dot(nb, L);
        float w = 0.015 + t2.x * 0.45;
        float k = self ? 1.0 : smoothstep(-w, w, ndl);
        float shade = self ? 1.0 : k * mix(1.0, clamp(ndl, 0.0, 1.0), 0.7);
        float limb = t2.z;
        if (self) shade *= 1.0 - limb * (1.0 - sqrt(mu));
        else shade *= mix(1.0, 0.55 + 0.45 * sqrt(mu), limb);
        int toon = int(t2.w + 0.5);
        if (toon > 0 && !self) shade = floor(shade * float(toon) + 0.5) / float(toon);
        // Ring shadow on the body.
        if (!self && t14.y > 0.0 && level >= 2 && abs(Ll.y) > 1e-4) {
            float sr = -p.y / Ll.y;
            if (sr > 0.0) {
                vec3 pp = p + Ll * sr;
                float rr = length(pp.xz);
                shade *= 1.0 - 0.75 * casRingDensity(rr, t14.x, t14.y, c1.w, level) * t14.z;
            }
        }
        vec3 tint = mix(lightCol, t19.rgb * max(max(lightCol.r, lightCol.g), lightCol.b),
            self ? 0.0 : t18.w * k * (1.0 - smoothstep(0.0, 0.35, ndl)));
        vec3 col = surface * (tint * shade + t17.rgb * t2.y * (1.0 - k * 0.8));
        // Clouds (detailed levels), on their own rotation.
        if (t10.w > 0.0 && level >= 2) {
            float ca = t14.w, cs = cos(ca), sn = sin(ca);
            vec3 uc = vec3(u.x * cs - u.z * sn, u.y, u.x * sn + u.z * cs);
            float cn = casNoise(uc * c0.w * 1.6 + vec3(c1.w * 0.37 + 11.0), octaves);
            float cm = smoothstep(1.0 - t10.w, 1.0 - t10.w + 0.2, cn);
            col = mix(col, t10.rgb * (lightCol * (self ? 1.0 : shade) + t17.rgb * t2.y), cm * 0.92);
            land *= 1.0 - cm;
        }
        // Emissive regions, independent of the light (cities only on the night side).
        int pattern = int(t11.w + 0.5);
        if (pattern > 0 && level >= 1) {
            float e = 0.0;
            if (pattern == 1) e = smoothstep(0.62, 0.8, casNoise(u * c0.w * 6.0 + vec3(5.0), max(octaves, 1))) * land * (1.0 - k);
            else if (pattern == 2) e = smoothstep(0.86, 0.98, 1.0 - abs(2.0 * casNoise(u * c0.w * 1.5 + vec3(2.0, time * 0.03, 0.0), octaves) - 1.0));
            else if (pattern == 3) e = smoothstep(0.93, 0.99, 1.0 - abs(2.0 * casNoise(u * c0.w * 2.5 + vec3(9.0), octaves) - 1.0));
            else e = caePattern(1, vec2(atan(u.z, u.x) * 2.0, u.y * 3.0) * c0.w, time * 0.3, 0.6, 0, max(octaves, 1));
            col += t11.rgb * e;
        }
        // Atmospheric rim inside the silhouette, lit by the same light.
        if (t12.w > 0.0 && level >= 1) {
            float rim = exp(-mu / max(t12.w * 0.35, 0.02));
            float lit = self ? 1.0 : smoothstep(-0.25, 0.45, ndl);
            col += mix(t13.rgb, t12.rgb, self ? 1.0 : smoothstep(0.0, 0.5, ndl)) * rim * lit;
        }
        body = vec4(col * cover, cover);
    }
    // Rings behind the body are hidden by it; rings in front cover it.
    if (ring.a > 0.0) {
        bool front = !hit || ringT < t;
        if (front) body = ring + body * (1.0 - ring.a);
        else body = body + ring * (1.0 - body.a);
    }
    // Broad atmospheric halo past the silhouette (detailed levels): bright toward the light, reddened at the
    // terminator, a full ring of light when the light is behind the body.
    if (t13.w > 0.0 && level >= 2 && r > 0.0) {
        float sil = shape == 1 ? 0.85 : 1.0;
        float x = max(r / sil - 1.0, 0.0);
        // Exponential falloff windowed to zero at the halo radius, so the quad edge (Solid.extent) never shows.
        float h = exp(-3.0 * x / t13.w) * (1.0 - smoothstep(0.45, 1.0, x / t13.w)) * (1.0 - body.a);
        vec3 e2 = vec3(q / r, 0.0);
        float ed = dot(e2, L);
        float lit = self ? 1.0 : clamp(smoothstep(-0.35, 0.5, ed) + 1.5 * pow(max(-L.z, 0.0), 3.0), 0.0, 2.0);
        glow += mix(t13.rgb, t12.rgb, self ? 1.0 : smoothstep(0.0, 0.6, ed)) * h * lit * 0.6;
    }
    // Stellar flares and prominences past the limb (full level).
    float flares = casRow(data, row, base, 15).w;
    if (flares > 0.0 && level >= 3 && r > 0.98) {
        float x = r - 1.0;
        float ang = atan(q.y, q.x) * 0.15915494 + 0.5;
        float act = casRow(data, row, base, 9).w;
        // Stretched along the radius (prominences), fading to zero inside Solid.FLARE_REACH so the quad never clips them.
        float nz = caeFbm(vec3(ang * 24.0, x * 2.5 - time * (0.2 + act * 0.6), time * 0.15), 24, 2);
        float flame = smoothstep(0.55, 0.85, nz) * exp(-max(x, 0.0) * 7.0) * (1.0 - smoothstep(0.2, 0.44, x))
            * flares * (1.0 - body.a);
        vec3 gc = casRow(data, row, base, 11).rgb;
        vec3 fc = dot(gc, vec3(1.0)) > 0.0 ? gc : casRow(data, row, base, 7).rgb * 2.0;
        glow += fc * flame * 2.5;
    }
}
