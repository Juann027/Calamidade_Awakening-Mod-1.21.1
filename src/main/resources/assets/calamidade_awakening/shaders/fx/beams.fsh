// Passe "beams" do motor (0.9.0): todos os feixes visíveis do quadro de uma vez, em espaço de tela. Um passe por
// quadro, cobrado do orçamento HERO quando algum efeito HERO desenhado tem feixes, senão do comum. A RimuLib antepõe
// #version 150 e common.glsl (viewDir, scenePosAt, initPixel/gPix, vnoise2, TAU...).
//
// Os feixes chegam numa textura RGBA32F (CaBeamData, 7 texels por feixe, um feixe por linha), porque 128 feixes
// em uniforms passariam do mínimo garantido pelo OpenGL. Linha i:
//   0: início (relativo à câmera, blocos), meia-largura do núcleo
//   1: fim (antes da revelação), meia-largura do halo
//   2: cor do núcleo × intensidade × peso, revelação (0..1)
//   3: cor do halo × intensidade × peso × intensidade dos efeitos de tela, número de pulsos
//   4: deslocamento dos pulsos (blocos), comprimento do pulso (blocos), ganho dos pulsos, tempo do ruído
//   5: amplitude da ondulação (blocos), comprimento de onda (blocos), deslocamento da onda (blocos), amplitude do ruído
//   6: x = 1 quando uma ponta está a menos de 2 blocos da câmera (feixe que sai dos olhos de quem olha);
//      y = 1 with an Emission (0.16.1); z = backdrop darkening × weight (0.16.1)
// 0.16.1 Emission (only when 6.y = 1), linear light:
//   7: core color × intensity, core fraction     8: inner halo × intensity, spread past the halo width
//   9: outer halo × intensity, white-hot         10: body (halo color × body), -, -, codes (falloffs)
//   11-18: longitudinal tint (rgb) × intensity (w), start to end
// 0.16.4 (only when 6.w = 1): 19 rim × intensity, rim width; 20 heat, material present, flicker; 21-26 the
//   EnergyMaterial (planar coordinates: blocks along the beam, distance across it in halo widths).
// Emissive beams add into a separate linear sum composed over the scene with the hue-preserving tone; the 0.9
// path is unchanged.
// 0.16.5 path rows (rows i >= CaBeamInfo.y): texels 0..26 as above (0/1 = first/last point, widths and colors already
// scaled for strands and branches, 5 = 0: wave and noise are in the points), plus CaBeamPath row i:
//   0: point count, full length (blocks), -, flags (1 flat start, 2 flat end, 4 pointed start, 8 pointed end,
//      16 secondary)
//   1: bounding sphere (center camera-relative, radius incl. halo, spread and flares)
//   2: start flare rgb × intensity (linear for emissive beams), radius (blocks)   3: end flare, the same
//   4: start rays + 0.99 × sharpness, end rays + sharpness, start angle, end angle (radians)
//   5..36: points: xyz, encoded width (floor(w / 4096) / 256) and arc fraction of the full path (mod 4096 / 4095)
// A path is the minimum normalized distance to its segments (joints never add up twice), behind the sphere test.
uniform sampler2D CaBeamData;
uniform sampler2D CaBeamPath;
uniform vec4 CaBeamInfo;   // x: número de feixes; y (0.16.5): first path row

#include "calamidade_fx.glsl"
#include "calamidade_emission.glsl"

vec4 beamTexel(int k, int i) {
    return texelFetch(CaBeamData, ivec2(k, i), 0);
}

vec4 pathTexel(int k, int i) {
    return texelFetch(CaBeamPath, ivec2(k, i), 0);
}

float pathWidth(float pk) { return floor(pk / 4096.0) / 256.0; }
float pathFraction(float pk) { return (pk - floor(pk / 4096.0) * 4096.0) / 4095.0; }

// 0.16.5 endpoint flare at p (camera-relative): a soft core and a short halo, optional star rays (raysPacked = count +
// 0.99 × sharpness) turned by angle; at least one pixel, occluded by the depth like the beam.
float beamFlare(vec3 rd, vec3 p, float size, float raysPacked, float angle, float sceneDist) {
    float t;
    float d = rayPointDist(vec3(0.0), rd, p, t);
    float pix = max(gPix * t, 1e-5);
    float s = max(size, pix);
    float r = d / s;
    if (r > 2.6) return 0.0;
    float g = exp(-3.0 * r * r) + 0.22 * s * s / (d * d + s * s) * (1.0 - smoothstep(1.4, 2.6, r));
    float rays = floor(raysPacked);
    if (rays > 0.5) {
        vec3 f = normalize(p);
        vec3 up0 = abs(f.y) > 0.95 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0);
        vec3 rx = normalize(cross(up0, f));
        vec3 ry = cross(f, rx);
        vec3 off = rd * t - p;
        float a = atan(dot(off, ry), dot(off, rx)) + angle;
        float sharp = clamp(fract(raysPacked) / 0.99, 0.0, 1.0);
        float ray = pow(abs(cos(a * rays * 0.5)), mix(4.0, 48.0, sharp));
        g += 0.7 * ray * (1.0 - smoothstep(0.15, 2.6, r));
    }
    return g * (size / s) * caDepthFade(t, sceneDist, max(size, 0.3));
}

void main() {
    vec3 color = texture(DiffuseSampler, texCoord).rgb;
    vec3 rd = viewDir(texCoord);
    initPixel(texCoord);
    float sceneDist = length(scenePosAt(texCoord));
    int count = int(CaBeamInfo.x + 0.5);
    int firstPath = int(CaBeamInfo.y + 0.5);
    vec3 light = vec3(0.0);
    vec3 elight = vec3(0.0);
    float whiteSum = 0.0, cover = 0.0;
    for (int i = 0; i < 128; i++) {
        if (i >= count) break;
        vec4 t0 = beamTexel(0, i);
        vec4 t1 = beamTexel(1, i);
        vec4 t5 = beamTexel(5, i);
        vec3 a = t0.xyz;
        vec4 t2 = beamTexel(2, i);
        float reveal = t2.w;
        float core = t0.w, halo = t1.w;
        vec4 t6 = beamTexel(6, i);
        float lateral = t5.x + t5.w;
        vec3 b, hit;
        float fullLen, len, sFull, along, capFade = 1.0;
        bool isPath = i >= firstPath;
        if (!isPath) {
            vec3 full = t1.xyz - a;
            fullLen = length(full);
            b = a + full * reveal;
            len = fullLen * reveal;
            hit = caRaySegment(vec3(0.0), rd, a, b);
            sFull = hit.y * reveal;
            along = hit.y * len;
        } else {
            // 0.16.5 path row: sphere test, then the nearest segment by distance / width (one fetch per point).
            vec4 h0 = pathTexel(0, i), h1 = pathTexel(1, i);
            float tc = max(dot(h1.xyz, rd), 0.0);
            vec3 cp = rd * tc - h1.xyz;
            float rad = h1.w + gPix * tc * 3.0;
            if (dot(cp, cp) > rad * rad) continue;
            int n = int(h0.x + 0.5);
            int flags = int(h0.w + 0.5);
            fullLen = h0.y;
            b = t1.xyz;
            vec4 p = pathTexel(5, i);
            float sStart = pathFraction(p.w);
            float best = 1e20, bw = 1.0;
            int bj = 1;
            hit = vec3(0.0, 0.0, 1e9);
            sFull = sStart;
            for (int j = 1; j < 32; j++) {
                if (j >= n) break;
                vec4 q = pathTexel(5 + j, i);
                vec3 h = caRaySegment(vec3(0.0), rd, p.xyz, q.xyz);
                float w = mix(pathWidth(p.w), pathWidth(q.w), h.y);
                float dn = h.z / max(w, 0.05);
                if (dn < best) {
                    best = dn; hit = h; bw = w; bj = j;
                    sFull = mix(pathFraction(p.w), pathFraction(q.w), h.y);
                }
                p = q;
            }
            float sEnd = pathFraction(p.w);
            len = max((sEnd - sStart) * fullLen, 1e-4);
            along = sFull * fullLen;
            // Flares (main rows only: secondary rows carry none), before the body's early exit.
            vec4 h2 = pathTexel(2, i), h3 = pathTexel(3, i);
            if (h2.w > 0.0 || h3.w > 0.0) {
                vec4 h4 = pathTexel(4, i);
                vec3 fl = vec3(0.0);
                if (h2.w > 0.0 && dot(h2.rgb, vec3(1.0)) > 0.0) fl += h2.rgb * beamFlare(rd, a, h2.w, h4.x, h4.z, sceneDist);
                if (h3.w > 0.0 && dot(h3.rgb, vec3(1.0)) > 0.0) fl += h3.rgb * beamFlare(rd, b, h3.w, h4.y, h4.w, sceneDist);
                if (t6.y > 0.5) {
                    elight += fl;
                    whiteSum += beamTexel(9, i).w * dot(fl, vec3(0.2126, 0.7152, 0.0722));
                } else light += fl;
            }
            // Pointed ends narrow over a few halo widths; flat ends cut across the axis.
            float capL = max(max(halo, core) * 4.0, 1e-3);
            if ((flags & 4) != 0) bw *= sqrt(clamp((sFull - sStart) * fullLen / capL, 0.0, 1.0));
            if ((flags & 8) != 0) bw *= sqrt(clamp((sEnd - sFull) * fullLen / capL, 0.0, 1.0));
            float px0 = max(gPix * hit.x, 1e-5);
            if ((flags & 1) != 0 && bj == 1 && hit.y <= 1e-4) {
                vec3 p0 = pathTexel(5, i).xyz, p1 = pathTexel(6, i).xyz;
                capFade *= 1.0 - smoothstep(0.0, 1.5 * px0, dot(rd * hit.x - p0, normalize(p0 - p1 + vec3(1e-6))));
            }
            if ((flags & 2) != 0 && bj == n - 1 && hit.y >= 0.9999) {
                vec3 pa = pathTexel(5 + n - 2, i).xyz;
                capFade *= 1.0 - smoothstep(0.0, 1.5 * px0, dot(rd * hit.x - b, normalize(b - pa + vec3(1e-6))));
            }
            core *= bw;
            halo *= bw;
            if (capFade <= 0.0 || bw <= 0.0) continue;
        }
        float pix = max(gPix * hit.x, 1e-5);
        if (t6.x > 0.5) {
            // Feixe preso à câmera (um laser que sai dos olhos de quem atira): largura angular limitada, ~0,25 grau
            // de núcleo e ~0,7 grau de halo, como um laser na tela; perto dos olhos ele não vira um cone. Os outros
            // jogadores, longe da ponta, veem a largura real.
            core = min(core, hit.x * 0.004);
            halo = min(halo, hit.x * 0.012);
        }
        float reach = 5.0 * max(max(halo, core), pix) + lateral + pix;
        bool emissive = t6.y > 0.5;
        float spread = emissive ? beamTexel(8, i).w : 0.0;
        if (emissive) reach = max(reach, max(halo, pix) * (1.0 + spread) + lateral + pix);
        // Ponta acesa enquanto o feixe nasce.
        float tipT;
        float tipD = reveal < 0.999 ? rayPointDist(vec3(0.0), rd, b, tipT) : 1e9;
        if (hit.z > reach && tipD > reach) continue;
        vec4 t3 = beamTexel(3, i);
        vec4 t4 = beamTexel(4, i);
        float d = hit.z;
        if (lateral > 0.0 && len > 1e-3) {
            // Deslocamento lateral (ondulação + ruído), preso nas pontas. O eixo lateral é fixo por feixe
            // (perpendicular ao feixe e à direção do seu meio): calculado por pixel, ele giraria em volta de um feixe
            // visto de frente e a onda viraria anéis.
            vec3 dir = (b - a) / len;
            vec3 q = a + (b - a) * hit.y;
            vec3 side = cross(dir, normalize(a + b + vec3(0.0, 1e-4, 0.0)));
            float sideLen = length(side);
            if (sideLen > 1e-4) {
                side /= sideLen;
                vec3 off = rd * hit.x - q;
                float lat = dot(off, side);
                float other = length(off - side * lat);
                float along = hit.y * len;
                // De frente para a câmera, o ponto mais próximo no feixe fica mal condicionado (um passo de pixel
                // muda muito a posição ao longo dele) e a onda viraria anéis no halo: some entre ~30 e ~12 graus.
                float facing = smoothstep(0.2, 0.5, length(cross(dir, rd)));
                float taper = caBeamTaper(hit.y, len, 2.0) * facing;
                float w = t5.x * sin(TAU * (along - t5.z) / max(t5.y, 0.25));
                w += t5.w * (vnoise2(vec2(along * 0.7, t4.w * 3.0)) * 2.0 - 1.0);
                lat -= w * taper;
                d = sqrt(lat * lat + other * other);
            }
        }
        // Oclusão pelo terreno e fade perto da câmera (um feixe que sai dos olhos não enche a tela).
        float vis = caDepthFade(hit.x, sceneDist, max(2.0 * core, 0.15)) * smoothstep(0.2, 1.2, hit.x) * capFade;
        float coreV = caBeamCore(d, core, pix);
        float haloV = caBeamHalo(d, halo, pix);
        // Pulsos: espaçados igualmente no comprimento cheio, correndo pela velocidade (deslocamento em blocos).
        float pulses = t3.w;
        float pulse = 0.0;
        if (pulses > 0.5 && fullLen > 1e-3)
            pulse = caPulseTrain(along - t4.x, fullLen / pulses, t4.y) * t4.z;
        if (emissive) {
            // 0.16.1 Emission: core (own color and falloff), colored body (the halo color), inner-to-outer halo past
            // the halo width, longitudinal tint and intensity; at least one pixel wide, thinner beams dimmer.
            vec4 e7 = beamTexel(7, i), e8 = beamTexel(8, i), e9 = beamTexel(9, i), e10 = beamTexel(10, i);
            int codes = int(e10.w + 0.5);
            int coreMode = codes & 7, haloMode = (codes >> 3) & 7;
            float shape = max(halo, pix);
            float thin = halo / shape;
            float coreW = max(core, pix);
            float ca = core > 0.0 ? caeFalloff(d / coreW, coreMode) * (core / coreW) : 0.0;
            float hk = clamp((d - coreW) / max(shape * (1.0 + spread) - coreW, 1e-4), 0.0, 1.0);
            float ha = d <= coreW ? 1.0 : caeFalloff(hk, haloMode);
            // Body: a smooth radial falloff (bright axis, soft edge) gives the beam luminous depth instead of a flat band.
            float bodyV = caeFalloff(d / shape, 2);
            float sPos = clamp(sFull, 0.0, 1.0) * 7.0;
            int li = min(int(sPos), 6);
            vec4 al = mix(beamTexel(11 + li, i), beamTexel(12 + li, i), sPos - float(li));
            vec3 eL;
            if (t6.w > 0.5) {
                // 0.16.4: heat, rim and the procedural material (planar: blocks along, halo widths across).
                vec4 e19 = beamTexel(19, i), e20 = beamTexel(20, i);
                vec2 planar = vec2(along, d / shape);
                vec4 m = vec4(1.0);
                float hot = 0.0;
                vec4 e25 = vec4(0.0), e26 = vec4(0.0);
                if (e20.y > 0.5) {
                    e25 = beamTexel(25, i);
                    e26 = beamTexel(26, i);
                    float dd = d + caeDistortion(planar, e25.x, e25.z, e25.w) * shape;
                    planar.y = dd / shape;
                    ca = core > 0.0 ? caeFalloff(max(dd, 0.0) / coreW, coreMode) * (core / coreW) : 0.0;
                    hk = clamp((dd - coreW) / max(shape * (1.0 + spread) - coreW, 1e-4), 0.0, 1.0);
                    ha = dd <= coreW ? 1.0 : caeFalloff(hk, haloMode);
                    bodyV = caeFalloff(max(dd, 0.0) / shape, 2);
                    m = caeMaterial(beamTexel(21, i), beamTexel(22, i), beamTexel(23, i), beamTexel(24, i), e25, e26.w,
                        planar, planar, false, hot);
                }
                vec3 coreC = caeHeat(e7.rgb, ca, e20.x);
                vec3 rimL = e19.rgb * caeRim(planar.y, e19.w) * m.w;
                vec3 hotL = e26.rgb * hot * hot * (ca + 0.5 * ha);
                eL = (coreC * ca * m.x + (mix(e8.rgb, e9.rgb, hk) * ha * m.y + e10.rgb * bodyV * m.z + rimL) * thin + hotL)
                    * al.rgb * al.w * vis * (1.0 + 1.5 * pulse) * e20.z;
            } else {
                eL = (e7.rgb * ca + (mix(e8.rgb, e9.rgb, hk) * ha + e10.rgb * bodyV) * thin) * al.rgb * al.w
                    * vis * (1.0 + 1.5 * pulse);
            }
            if (tipD < reach) {
                float tipPix = max(gPix * tipT, 1e-5);
                float tip = caBeamHalo(tipD, max(halo, core * 3.0) * 0.8, tipPix) * caDepthFade(tipT, sceneDist, 0.3);
                eL += (e7.rgb * 0.5 + e8.rgb) * tip * (1.0 - smoothstep(0.9, 0.999, reveal));
            }
            elight += eL;
            whiteSum += e9.w * dot(eL, vec3(0.2126, 0.7152, 0.0722));
            // Backdrop: strongest on the axis, gone well inside the edge (no visible tube in daylight).
            cover = max(cover, t6.z * bodyV * bodyV * thin * vis);
            continue;
        }
        // Núcleo na cor do núcleo; halo a 55% da cor do halo no eixo, caindo com a distância.
        light += vis * (t2.rgb * coreV * (1.0 + 1.5 * pulse) + t3.rgb * haloV * (0.55 + 1.5 * pulse));
        if (tipD < reach) {
            float tipPix = max(gPix * tipT, 1e-5);
            float tip = caBeamHalo(tipD, max(halo, core * 3.0) * 0.8, tipPix) * caDepthFade(tipT, sceneDist, 0.3);
            light += (t2.rgb * 0.5 + t3.rgb) * tip * (1.0 - smoothstep(0.9, 0.999, reveal));
        }
    }
    vec3 outColor = color + light;
    float el = dot(elight, vec3(0.2126, 0.7152, 0.0722));
    if (el > 1e-6 || cover > 0.0) {
        // Linear composition over the scene. Without a backdrop it only ever brightens (pixels without emissive light
        // stay unchanged); a backdrop first darkens the scene behind the beam body so a saturated beam reads by day.
        vec3 lin = caeToLinear(min(outColor, vec3(1.0))) * (1.0 - cover) + elight;
        vec3 toned = caeToDisplay(caeTone(lin, el > 1e-6 ? whiteSum / el : 0.0));
        outColor = cover > 0.0 ? toned : max(outColor, toned);
    }
    fragColor = vec4(outColor, 1.0);
}
