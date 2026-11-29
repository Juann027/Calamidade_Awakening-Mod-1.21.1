#!/usr/bin/env node
// Calamidade 0.16.1: same-camera before/after preview of the emissive composition, without the game. Runs the REAL
// trail core shader (trail.vsh/fsh with calamidade_emission.glsl), the REAL selective bloom composite
// (emission_bloom) and the engine's own trail textures in WebGL2 (headless Chromium), on identical synthetic ribbons
// over identical night and day backgrounds, with the emission rows packed exactly as TrailEmission packs them. Each
// row of the sheet is one style; the left column is the 0.16.0 path (no Emission), the others the 0.16.1 path.
//
// Usage (repository root): node scripts/emission_preview.cjs [--out build/emission-preview]
// Writes one PNG per comparison and the sheet emission-0161.png. Requires Node and Playwright with Chromium.
'use strict';
const fs = require('fs');
const path = require('path');

const ROOT = path.join(__dirname, '..');
const CORE = path.join(ROOT, 'src/main/resources/assets/calamidade_awakening/shaders/core');
const INCLUDE = path.join(ROOT, 'src/main/resources/assets/calamidade_awakening/shaders/include');
const OUT = path.join(ROOT, process.argv.includes('--out') ? process.argv[process.argv.indexOf('--out') + 1] : 'build/emission-preview');
const W = 480, H = 270;

const png = p => 'data:image/png;base64,' + fs.readFileSync(path.join(ROOT, p)).toString('base64');
const TEX = {
  soft: png('src/main/resources/assets/calamidade_awakening/textures/trail/soft.png'),
  fire: png('examples/vfx-sample/src/main/resources/assets/vfxsample/textures/trails/fire.png'),
  electric: png('examples/vfx-sample/src/main/resources/assets/vfxsample/textures/trails/electric.png'),
  ink: png('examples/vfx-sample/src/main/resources/assets/vfxsample/textures/trails/ink.png'),
};

// GLSL 150 core shaders to GLSL ES 3.00, resolving the imports the way NeoForge does.
const FOG = `
float linear_fog_fade(float d, float s, float e) { if (d <= s) return 1.0; if (d >= e) return 0.0; return smoothstep(e, s, d); }
vec4 linear_fog(vec4 c, float d, float s, float e, vec4 f) { if (d <= s) return c; float v = d < e ? smoothstep(s, e, d) : 1.0; return vec4(mix(c.rgb, f.rgb, v * f.a), c.a); }
float fog_distance(vec3 p, int shape) { return length(p); }
`;
function es(src) {
  return src.replace('#version 150', '#version 300 es\nprecision highp float;\nprecision highp int;\nprecision highp sampler2D;')
    .replace('#moj_import <fog.glsl>', FOG)
    .replace('#moj_import <calamidade_awakening:calamidade_emission.glsl>', fs.readFileSync(path.join(INCLUDE, 'calamidade_emission.glsl'), 'utf8'));
}
const SHADERS = {
  trailV: es(fs.readFileSync(path.join(CORE, 'trail.vsh'), 'utf8')),
  trailF: es(fs.readFileSync(path.join(CORE, 'trail.fsh'), 'utf8')),
  bloomV: es(fs.readFileSync(path.join(CORE, 'emission_bloom.vsh'), 'utf8')),
  bloomF: es(fs.readFileSync(path.join(CORE, 'emission_bloom.fsh'), 'utf8')),
  downF: es(fs.readFileSync(path.join(CORE, 'emission_bloom_down.fsh'), 'utf8')),
};

// Styles: [title, trail settings, emission or null]. Colors ARGB as numbers.
const LEGACY_HOT = { gradient: [0xffffffff, 0xff55ccff, 0xff2050ff], intensity: 2.5, softness: .35, blend: 'ADDITIVE', tex: 'soft' };
const STYLES = [
  { name: 'neon', title: 'Saturated neon (magenta)', trail: { gradient: [0xffff40d0, 0xffc030ff], intensity: 2.5, softness: .35, blend: 'ADDITIVE', tex: 'soft' },
    emission: { intensity: 1, core: [0xffff50d8, 3], coreWidth: .35, coreF: 2, halo: [0xffd040ff, 0xff5010c0, 1.2, .9], haloF: 3, body: .6, whiteHot: 0, along: [1, .6, 0], backdrop: .35, bloom: [.7, .5] } },
  { name: 'plasma', title: 'White-hot plasma', trail: LEGACY_HOT,
    emission: { intensity: 1, core: [0xffffffff, 6], coreWidth: .28, coreF: 3, halo: [0xff70d0ff, 0xff2040ff, 1.5, 1.0], haloF: 3, body: .5, whiteHot: .8, along: [1, .35, 0], backdrop: .2, bloom: [.8, .6] } },
  { name: 'fire', title: 'Fire energy (textured, luminance mask)', trail: { gradient: [0xffffe080, 0xffff7020, 0xa0a01000], intensity: 2, softness: .4, blend: 'ADDITIVE', tex: 'fire' },
    emission: { intensity: 1, core: [0xffffd070, 3], coreWidth: .4, coreF: 2, halo: [0xffff8020, 0xffa01000, 1.3, .7], haloF: 3, body: 1.2, whiteHot: .45, mask: 2, gradient: [0xffffffff, 0xffffb060, 0xffff5010], along: [1, .7, .2], backdrop: .25, bloom: [.5, .4] } },
  { name: 'dark', title: 'Dark energy / ink (covering body, violet rim)', trail: { gradient: [0xff100818, 0xd0201030], intensity: 1, softness: .5, blend: 'ALPHA', tex: 'ink' },
    emission: { core: [0xff000000, 0], coreWidth: .1, coreF: 2, halo: [0xffb050ff, 0xff4010a0, 1.6, .6], haloF: 3, body: 0, whiteHot: 0, mask: 0, across: [1, .25, 0, 0, 0, .25, 1], bloom: [.6, .3] } },
  { name: 'sharp', title: 'Sharp blade vs soft glow (same colors)', trail: { gradient: [0xff40ff90, 0xff10a060], intensity: 2, softness: .1, blend: 'ADDITIVE', tex: 'soft' },
    emission: { intensity: 1, core: [0xffb0ffd0, 3], coreWidth: .5, coreF: 0, halo: [0xff40ff90, 0xff008040, .9, .25], haloF: 0, body: 1, whiteHot: .2, backdrop: .3 },
    soft: { intensity: 1, core: [0xffb0ffd0, 3], coreWidth: .25, coreF: 3, halo: [0xff40ff90, 0xff008040, 1.2, 1.2], haloF: 4, body: .6, whiteHot: .2, backdrop: .15 } },
  { name: 'asymmetric', title: 'Asymmetric sweep (glows toward the tip)', trail: { gradient: [0xffffc040, 0xffff6000], intensity: 2, softness: .2, blend: 'ADDITIVE', tex: 'soft' },
    emission: { intensity: 1, core: [0xffffe0a0, 4], coreWidth: .3, coreF: 3, offset: .7, across: [.15, .35, 1], halo: [0xffffa030, 0xffc03000, 1.3, .6], haloF: 3, body: .7, whiteHot: .5, backdrop: .2, bloom: [.6, .4] } },
  { name: 'gradients', title: 'Longitudinal + transverse gradients (linear light)', trail: { gradient: [0xffff2020, 0xff20ff20, 0xff2020ff], intensity: 1.6, softness: .35, blend: 'ADDITIVE', tex: 'soft' },
    emission: { intensity: 1.2, core: [0xffffffff, 1.6], coreWidth: .3, coreF: 2, halo: [0xffffff80, 0xff8000ff, 1, .6], haloF: 3, body: 1.1, whiteHot: 0, gradient: [0xffffe0e0, 0xffe0ffe0, 0xffe0e0ff] } },
  { name: 'subtle', title: 'Subtle (no glow), body only in linear light', trail: { gradient: [0xffa0c8ff, 0xff4060a0], intensity: 1, softness: .35, blend: 'ADDITIVE', tex: 'soft' },
    emission: { core: [0xffffffff, 0], coreWidth: .3, coreF: 2, halo: [0xffffffff, 0xffffffff, 0, 0], haloF: 3, body: 1, whiteHot: 0 } },
];

function toLinear(c) { c = Math.min(Math.max(c, 0), 255) / 255; return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4); }
function lin(argb) { return [toLinear((argb >>> 16) & 255), toLinear((argb >>> 8) & 255), toLinear(argb & 255)]; }
function linRamp(stops, t) {
  if (stops.length === 1) return lin(stops[0]);
  const x = Math.min(Math.max(t, 0), 1) * (stops.length - 1), i = Math.min(Math.floor(x), stops.length - 2), k = x - i;
  const a = lin(stops[i]), b = lin(stops[i + 1]);
  return [0, 1, 2].map(c => a[c] + (b[c] - a[c]) * k);
}
function rampColor(stops, t) {  // Trail.rampColor (display space, per channel, 8-bit)
  if (stops.length === 1) return stops[0];
  const x = Math.min(Math.max(t, 0), 1) * (stops.length - 1), i = Math.min(Math.floor(x), stops.length - 2), k = x - i;
  let out = 0;
  for (let s = 0; s <= 24; s += 8) { const ca = (stops[i] >>> s) & 255, cb = (stops[i + 1] >>> s) & 255; out |= (Math.round(ca + (cb - ca) * k) & 255) << s; }
  return out >>> 0;
}
function curve(values, t) { // Trail.Curve.points (linear)
  if (!values) return 1;
  if (values.length === 1) return values[0];
  const x = Math.min(Math.max(t, 0), 1) * (values.length - 1), i = Math.min(Math.floor(x), values.length - 2);
  return values[i] + (values[i + 1] - values[i]) * (x - i);
}

// Packs one emission row exactly like TrailEmission.write (41 texels).
function packRow(trail, e, bloomAllowed) {
  const out = [];
  const put = (x, y, z, w) => out.push(x, y, z, w);
  const gain = trail.intensity, bodyGain = Math.pow(trail.intensity, 2.2);
  const covering = trail.blend !== 'ADDITIVE';
  const flags = (e.along ? 1 : 0) | (covering ? 2 : 0) | (trail.blend === 'PREMULTIPLIED' ? 4 : 0);
  const codes = (e.coreF || 0) + 8 * (e.haloF || 0) + 64 * (e.mask === undefined ? 1 : e.mask) + 256 * flags;
  const c = lin(e.core[0]), hi = lin(e.halo[0]), ho = lin(e.halo[1]);
  put(c[0] * e.core[1] * gain, c[1] * e.core[1] * gain, c[2] * e.core[1] * gain, e.coreWidth);
  put(hi[0] * e.halo[2] * gain, hi[1] * e.halo[2] * gain, hi[2] * e.halo[2] * gain, e.halo[3]);
  put(ho[0] * e.halo[2] * gain, ho[1] * e.halo[2] * gain, ho[2] * e.halo[2] * gain, e.whiteHot);
  put(e.body * bodyGain, e.offset || 0, codes, bloomAllowed && e.bloom ? e.bloom[0] : 0);
  put(0, 1, e.bloom ? e.bloom[1] : .5, 1);
  put(1, 1, 1, covering ? 0 : (e.backdrop || 0)); put(1, 1, 1, 0);
  for (let i = 0; i < 8; i++) out.push(Math.max(0, curve(e.across, i / 7)));
  for (let i = 0; i < 16; i++) { const t = i / 15, g = linRamp(e.gradient || [0xffffffff], t); put(g[0], g[1], g[2], e.along ? Math.max(0, curve(e.along, t)) : 1); }
  for (let i = 0; i < 16; i++) { const t = i / 15, g = linRamp(trail.gradient, t); put(g[0], g[1], g[2], 0); }
  return out;
}

// Ribbon along a gentle S curve across the cell (NDC of the cell viewport), head on the right.
function ribbon(trail, e, row, widthNdc) {
  const n = 64, spread = e ? e.halo[3] : 0, halo = 1 + spread;
  const verts = [], idx = [];
  const P = s => [0.85 - 1.7 * s, 0.12 * Math.sin(s * Math.PI * 1.6) - 0.05 + 0.25 * s * s];
  for (let i = 0; i <= n; i++) {
    const s = i / n, p = P(s), q = P(Math.min(1, s + 1e-3)), r = P(Math.max(0, s - 1e-3));
    let tx = q[0] - r[0], ty = q[1] - r[1]; const tl = Math.hypot(tx, ty); tx /= tl; ty /= tl;
    const nx = -ty * (H / W), ny = tx, half = widthNdc * .5 * halo * (1 - .35 * s);
    const color = rampColor(trail.gradient, s);
    const alpha = ((color >>> 24) / 255) * (1 - s);
    for (const side of [-1, 1]) {
      verts.push(p[0] + nx * half * side, p[1] + ny * half * side, -1,  // position
        s, side < 0 ? 0 : 1,                                            // uv
        ((color >>> 16) & 255) / 255, ((color >>> 8) & 255) / 255, (color & 255) / 255, Math.round(alpha * 255) / 255,
        side, trail.softness, Math.min(trail.intensity / 8, 1),         // normal: across, softness, glow
        row, Math.round(s * 32767));                                     // uv2
    }
  }
  for (let i = 0; i < n; i++) { const a = i * 2; idx.push(a, a + 1, a + 3, a, a + 3, a + 2); }
  return { verts, idx };
}

async function main() {
  const { chromium } = require('playwright');
  fs.mkdirSync(OUT, { recursive: true });
  const browser = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader'] });
  const page = await browser.newPage();
  page.on('console', m => { if (m.type() === 'error') console.error('page:', m.text()); });
  const jobs = [];
  for (const st of STYLES) {
    const columns = [
      { label: '0.16.0 (no emission)', emission: null, bloom: false },
      { label: '0.16.1 emission', emission: st.emission, bloom: false },
      st.soft ? { label: '0.16.1 soft variant', emission: st.soft, bloom: false }
              : { label: '0.16.1 emission + bloom', emission: st.emission, bloom: !!st.emission.bloom },
    ];
    for (const night of [true, false]) for (const col of columns) {
      // An emission column may set its own trail brightness (artistic setting); geometry, camera, timing are equal.
      const trail = col.emission && col.emission.intensity !== undefined ? { ...st.trail, intensity: col.emission.intensity } : st.trail;
      const meshes = [ribbon(trail, col.emission, col.emission ? 1 : 0, 0.16)];
      jobs.push({ style: st.name, night, label: col.label, trail, meshes,
        rows: col.emission ? [packRow(trail, col.emission, col.bloom)] : [], bloom: col.bloom });
    }
  }
  const results = await page.evaluate(async ({ jobs, SHADERS, TEX, W, H }) => {
    const canvas = document.createElement('canvas');
    canvas.width = W; canvas.height = H;
    const gl = canvas.getContext('webgl2', { preserveDrawingBuffer: true, premultipliedAlpha: false, alpha: false });
    if (!gl) throw new Error('no webgl2');
    gl.getExtension('EXT_color_buffer_float'); gl.getExtension('EXT_color_buffer_half_float'); gl.getExtension('OES_texture_float_linear');
    function program(v, f) {
      const p = gl.createProgram();
      for (const [type, src] of [[gl.VERTEX_SHADER, v], [gl.FRAGMENT_SHADER, f]]) {
        const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s);
        if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s));
        gl.attachShader(p, s);
      }
      ['Position', 'UV0', 'Color', 'Normal', 'UV2'].forEach((n, i) => gl.bindAttribLocation(p, i, n));
      gl.linkProgram(p);
      if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p));
      return p;
    }
    const trail = program(SHADERS.trailV, SHADERS.trailF);
    const bloom = program(SHADERS.bloomV, SHADERS.bloomF);
    const down = program(SHADERS.bloomV, SHADERS.downF);
    const bg = program(`#version 300 es
in vec3 Position; out vec2 uv; void main(){ gl_Position = vec4(Position.xy,0,1); uv = Position.xy*0.5+0.5; }`,
      `#version 300 es
precision highp float; in vec2 uv; out vec4 o; uniform float night;
void main(){
  vec3 skyN = mix(vec3(0.02,0.025,0.06), vec3(0.06,0.07,0.14), uv.y);
  vec3 skyD = mix(vec3(0.62,0.76,0.95), vec3(0.36,0.55,0.9), uv.y);
  vec3 groundN = vec3(0.05,0.05,0.055) * (0.8 + 0.2*step(0.5,fract(uv.x*12.0)));
  vec3 groundD = vec3(0.42,0.5,0.32) * (0.85 + 0.15*step(0.5,fract(uv.x*12.0)));
  vec3 c = uv.y > 0.32 ? mix(skyD, skyN, night) : mix(groundD, groundN, night);
  o = vec4(c, 1.0);
}`);
    async function texture(url) {
      const img = new Image(); img.src = url; await img.decode();
      const t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, img);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.REPEAT); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
      return t;
    }
    const textures = {};
    for (const k of Object.keys(TEX)) textures[k] = await texture(TEX[k]);
    const quad = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, quad);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 0, 1, -1, 0, 1, 1, 0, -1, -1, 0, 1, 1, 0, -1, 1, 0]), gl.STATIC_DRAW);
    const vao = gl.createVertexArray();
    function fullscreen(p) {
      gl.useProgram(p); gl.bindVertexArray(vao); gl.bindBuffer(gl.ARRAY_BUFFER, quad);
      for (let i = 1; i < 5; i++) gl.disableVertexAttribArray(i);
      gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 12, 0);
      gl.drawArrays(gl.TRIANGLES, 0, 6);
    }
    const data = gl.createTexture();
    const glowTex = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, glowTex);
    gl.texStorage2D(gl.TEXTURE_2D, 8, gl.RGBA16F, W, H);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    const glowFbo = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, glowFbo);
    gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, glowTex, 0);
    const glowOk = gl.checkFramebufferStatus(gl.FRAMEBUFFER) === gl.FRAMEBUFFER_COMPLETE;
    gl.bindFramebuffer(gl.FRAMEBUFFER, null);
    const vbo = gl.createBuffer(), ibo = gl.createBuffer();
    function drawTrail(job, glowPass) {
      gl.useProgram(trail); gl.bindVertexArray(vao);
      gl.bindBuffer(gl.ARRAY_BUFFER, vbo); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, ibo);
      const m = job.meshes[0];
      gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(m.verts), gl.STREAM_DRAW);
      gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new Uint16Array(m.idx), gl.STREAM_DRAW);
      const stride = 14 * 4;
      gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, gl.FLOAT, false, stride, 0);
      gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 2, gl.FLOAT, false, stride, 12);
      gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 4, gl.FLOAT, false, stride, 20);
      gl.enableVertexAttribArray(3); gl.vertexAttribPointer(3, 3, gl.FLOAT, false, stride, 36);
      // UV2 as integers: a second buffer of shorts.
      const ints = new Int16Array(m.verts.length / 14 * 2);
      for (let i = 0; i < ints.length / 2; i++) { ints[i * 2] = m.verts[i * 14 + 12]; ints[i * 2 + 1] = m.verts[i * 14 + 13]; }
      const ib = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, ib); gl.bufferData(gl.ARRAY_BUFFER, ints, gl.STREAM_DRAW);
      gl.enableVertexAttribArray(4); gl.vertexAttribIPointer(4, 2, gl.SHORT, 4, 0);
      const I = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1];
      gl.uniformMatrix4fv(gl.getUniformLocation(trail, 'ModelViewMat'), false, I);
      gl.uniformMatrix4fv(gl.getUniformLocation(trail, 'ProjMat'), false, I);
      gl.uniform1f(gl.getUniformLocation(trail, 'FogStart'), 1000); gl.uniform1f(gl.getUniformLocation(trail, 'FogEnd'), 2000);
      gl.uniform4f(gl.getUniformLocation(trail, 'FogColor'), 0, 0, 0, 0);
      gl.uniform1i(gl.getUniformLocation(trail, 'FogShape'), 0);
      const glBlend = job.rows.length ? 'PREMULTIPLIED' : job.trail.blend;
      gl.uniform1f(gl.getUniformLocation(trail, 'CaBlend'), glBlend === 'ALPHA' ? 0 : glBlend === 'ADDITIVE' ? 1 : 2);
      gl.uniform1f(gl.getUniformLocation(trail, 'CaGlow'), glowPass ? 1 : 0);
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, textures[job.trail.tex]);
      gl.uniform1i(gl.getUniformLocation(trail, 'Sampler0'), 0);
      gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D, data);
      if (job.rows.length) gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA32F, 41, 1, 0, gl.RGBA, gl.FLOAT, new Float32Array(job.rows[0]));
      else gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA32F, 1, 1, 0, gl.RGBA, gl.FLOAT, new Float32Array(4));
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
      gl.uniform1i(gl.getUniformLocation(trail, 'CaEmissionData'), 1);
      gl.enable(gl.BLEND);
      if (glowPass) gl.blendFuncSeparate(gl.ONE, gl.ONE, gl.ONE, gl.ONE);
      else if (glBlend === 'ALPHA') gl.blendFuncSeparate(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA, gl.ZERO, gl.ONE);
      else if (glBlend === 'ADDITIVE') gl.blendFuncSeparate(gl.SRC_ALPHA, gl.ONE, gl.ZERO, gl.ONE);
      else gl.blendFuncSeparate(gl.ONE, gl.ONE_MINUS_SRC_ALPHA, gl.ZERO, gl.ONE);
      gl.drawElements(gl.TRIANGLES, m.idx.length, gl.UNSIGNED_SHORT, 0);
      gl.disableVertexAttribArray(4);
      gl.deleteBuffer(ib);
      gl.activeTexture(gl.TEXTURE0);
    }
    const out = [];
    for (const job of jobs) {
      gl.viewport(0, 0, W, H);
      gl.disable(gl.BLEND);
      gl.useProgram(bg); gl.uniform1f(gl.getUniformLocation(bg, 'night'), job.night ? 1 : 0);
      fullscreen(bg);
      drawTrail(job, false);
      if (job.bloom && glowOk) {
        gl.bindFramebuffer(gl.FRAMEBUFFER, glowFbo);
        gl.clearColor(0, 0, 0, 0); gl.clear(gl.COLOR_BUFFER_BIT);
        drawTrail(job, true);
        gl.bindFramebuffer(gl.FRAMEBUFFER, null);
        // Downsample chain exactly like EmissionGlow.finish: level L from L-1, sampler restricted to L-1.
        gl.disable(gl.BLEND);
        gl.bindFramebuffer(gl.FRAMEBUFFER, glowFbo);
        const top = 6;
        for (let l = 1; l <= top; l++) {
          const sw = Math.max(1, W >> (l - 1)), sh = Math.max(1, H >> (l - 1));
          gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, glowTex, l);
          gl.viewport(0, 0, Math.max(1, W >> l), Math.max(1, H >> l));
          gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, glowTex);
          gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_BASE_LEVEL, l - 1); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAX_LEVEL, l - 1);
          gl.useProgram(down);
          gl.uniform1i(gl.getUniformLocation(down, 'Sampler0'), 0);
          gl.uniform4f(gl.getUniformLocation(down, 'CaDown'), 1 / sw, 1 / sh, 0, 0);
          fullscreen(down);
        }
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_BASE_LEVEL, 0); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAX_LEVEL, top);
        gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, glowTex, 0);
        gl.bindFramebuffer(gl.FRAMEBUFFER, null);
        gl.viewport(0, 0, W, H);
        gl.useProgram(bloom);
        gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, glowTex);
        gl.uniform1i(gl.getUniformLocation(bloom, 'Sampler0'), 0);
        gl.uniform4f(gl.getUniformLocation(bloom, 'CaBloom'), 1, top, 0, 0);
        gl.enable(gl.BLEND); gl.blendFuncSeparate(gl.ONE, gl.ONE, gl.ZERO, gl.ONE);
        fullscreen(bloom);
      }
      out.push({ url: canvas.toDataURL('image/png'), glowOk });
    }
    return out;
  }, { jobs: jobs.map(j => ({ ...j })), SHADERS, TEX, W, H });
  await browser.close();
  if (!results[0].glowOk) console.warn('emission_preview: RGBA16F render target not available, bloom columns show no bloom');
  const files = [];
  results.forEach((r, i) => {
    const j = jobs[i];
    const f = path.join(OUT, `${j.style}_${j.night ? 'night' : 'day'}_${j.label.replace(/[^a-z0-9.]+/gi, '_').toLowerCase()}.png`);
    fs.writeFileSync(f, Buffer.from(r.url.split(',')[1], 'base64'));
    files.push({ f, j });
  });
  // Contact sheet: one row per style (night then day), three columns, with labels (ImageMagick when present).
  const { execFileSync } = require('child_process');
  try {
    const rowsArgs = [];
    for (const st of STYLES) for (const night of [true, false]) {
      const rowFiles = files.filter(x => x.j.style === st.name && x.j.night === night);
      const rowOut = path.join(OUT, `row_${st.name}_${night ? 'night' : 'day'}.png`);
      const args = [];
      for (const x of rowFiles) args.push('(', x.f, '-gravity', 'NorthWest', '-fill', 'white', '-undercolor', '#00000099', '-pointsize', '13',
        '-annotate', '+6+5', `${st.title} — ${night ? 'night' : 'day'}\n${x.j.label}`, ')');
      execFileSync('convert', [...args, '+append', rowOut]);
      rowsArgs.push(rowOut);
    }
    execFileSync('convert', [...rowsArgs, '-append', path.join(OUT, 'emission-0161.png')]);
    rowsArgs.forEach(f => fs.unlinkSync(f));
    console.log('emission_preview: sheet ' + path.relative(ROOT, path.join(OUT, 'emission-0161.png')));
  } catch (e) {
    console.warn('emission_preview: ImageMagick convert not available, sheet not built (' + e.message + ')');
  }
  console.log(`emission_preview: ${files.length} images in ${path.relative(ROOT, OUT)}`);
}

main().catch(e => { console.error(e); process.exit(1); });
