#!/usr/bin/env node
// Calamidade 0.16.4: WebGL2 checks and previews of the Material & Emission work, without the game.
//
//  1. Compiles and links the engine shaders touched by 0.16.4 (trail.vsh/fsh, emission_bloom, emission_bloom_down) as
//     GLSL ES 3.00, and compiles the beams and lights passes against a stand-in for RimuLib's common.glsl (signatures
//     only; the real file ships in the RimuLib JAR, which this script does not need).
//  2. Compares the GLSL material functions (caePattern) with the pure Java mirror (EnergyMaterialMath) on probes the
//     Java side computed.
//  3. Draws the scenes of MaterialPreviewData (real PrimitiveMesher geometry, real EmissionRows packing) with the REAL
//     trail core shader, over a night background, and writes one PNG per scene plus a contact sheet.
//
// Usage (repository root): node scripts/material_preview.cjs <scene-json> [--out build/material-preview]
// The JSON comes from: java -cp <test classes and engine classes> dev.calamidade_awakening.MaterialPreviewData [seconds] [profile]
// Exit code 1 when a shader fails to compile or a probe differs. Requires Node and Playwright with Chromium.
'use strict';
const fs = require('fs');
const path = require('path');

const ROOT = path.join(__dirname, '..');
const SH = path.join(ROOT, 'src/main/resources/assets/calamidade_awakening/shaders');
const args = process.argv.slice(2);
const input = args[0];
const OUT = args.includes('--out') ? path.resolve(args[args.indexOf('--out') + 1]) : path.join(ROOT, 'build/material-preview');
const W = 480, H = 300;
const read = p => fs.readFileSync(path.join(SH, p), 'utf8');

const FOG = `
float linear_fog_fade(float d, float s, float e) { if (d <= s) return 1.0; if (d >= e) return 0.0; return smoothstep(e, s, d); }
vec4 linear_fog(vec4 c, float d, float s, float e, vec4 f) { if (d <= s) return c; float v = d < e ? smoothstep(s, e, d) : 1.0; return vec4(mix(c.rgb, f.rgb, v * f.a), c.a); }
float fog_distance(vec3 p, int shape) { return length(p); }
`;
const ESH = '#version 300 es\nprecision highp float;\nprecision highp int;\nprecision highp sampler2D;';
function core(src) {
  return src.replace('#version 150', ESH).replace('#moj_import <fog.glsl>', FOG)
    .replace('#moj_import <calamidade_awakening:calamidade_emission.glsl>', read('include/calamidade_emission.glsl'));
}
// Stand-in for RimuLib's common.glsl: the symbols the engine passes use, with plausible bodies.
const COMMON = `${ESH}
uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform vec2 OutSize;
in vec2 texCoord;
out vec4 fragColor;
const float TAU = 6.28318530718;
const float PI = 3.14159265359;
float gPix = 0.001;
void initPixel(vec2 uv) { gPix = 0.001; }
vec3 viewDir(vec2 uv) { return normalize(vec3(uv * 2.0 - 1.0, -1.0)); }
vec3 scenePosAt(vec2 uv) { return viewDir(uv) * (1.0 + 30.0 * texture(DepthSampler, uv).r); }
bool skyAt(vec2 uv) { return texture(DepthSampler, uv).r >= 1.0; }
float vnoise2(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
float rayPointDist(vec3 ro, vec3 rd, vec3 p, out float t) { t = max(dot(p - ro, rd), 0.0); return length(ro + rd * t - p); }
`;
function fx(name) {
  const body = read('fx/' + name).split('\n').map(l => {
    const m = l.trim().match(/^#include "(.+)"$/);
    return m ? read('fx/' + m[1]) : l;
  }).join('\n');
  return COMMON + '\n' + body;
}
const FULL_V = `${ESH}\nin vec3 Position; out vec2 texCoord; void main() { gl_Position = vec4(Position.xy, 0.0, 1.0); texCoord = Position.xy * 0.5 + 0.5; }`;

(async () => {
  const data = JSON.parse(fs.readFileSync(input, 'utf8'));
  fs.mkdirSync(OUT, { recursive: true });
  const { chromium } = require('playwright');
  const browser = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader'] });
  const page = await browser.newPage();
  const programs = {
    trail: [core(read('core/trail.vsh')), core(read('core/trail.fsh'))],
    bloom: [core(read('core/emission_bloom.vsh')), core(read('core/emission_bloom.fsh'))],
    bloomDown: [core(read('core/emission_bloom.vsh')), core(read('core/emission_bloom_down.fsh'))],
    beams: [FULL_V, fx('beams.fsh')],
    lights: [FULL_V, fx('lights.fsh')],
  };
  const probeF = `${ESH}\n${read('include/calamidade_emission.glsl')}\nuniform sampler2D P0; uniform sampler2D P1; out vec4 o;
void main() { int i = int(gl_FragCoord.x); vec4 a = texelFetch(P0, ivec2(i, 0), 0), b = texelFetch(P1, ivec2(i, 0), 0);
  o = vec4(caePattern(int(a.x + 0.5), a.yz, a.w, b.x, int(b.y + 0.5), int(b.z + 0.5)), 0.0, 0.0, 1.0); }`;
  programs.probe = [`${ESH}\nin vec3 Position; void main() { gl_Position = vec4(Position.xy, 0.0, 1.0); }`, probeF];

  const result = await page.evaluate(({ programs, data, W, H }) => {
    const canvas = document.createElement('canvas');
    canvas.width = W; canvas.height = H;
    const gl = canvas.getContext('webgl2', { premultipliedAlpha: false, preserveDrawingBuffer: true });
    gl.getExtension('EXT_color_buffer_float');
    const report = { compile: {}, probes: null, images: [] };
    const built = {};
    for (const [name, [vs, fs]] of Object.entries(programs)) {
      const sh = (type, src) => { const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s);
        return [s, gl.getShaderParameter(s, gl.COMPILE_STATUS) ? null : gl.getShaderInfoLog(s)]; };
      const [v, ve] = sh(gl.VERTEX_SHADER, vs), [f, fe] = sh(gl.FRAGMENT_SHADER, fs);
      if (ve || fe) { report.compile[name] = (ve || '') + (fe || ''); continue; }
      const p = gl.createProgram(); gl.attachShader(p, v); gl.attachShader(p, f);
      ['Position', 'UV0', 'Color', 'Normal', 'UV2'].forEach((a, i) => gl.bindAttribLocation(p, i, a));
      gl.linkProgram(p);
      report.compile[name] = gl.getProgramParameter(p, gl.LINK_STATUS) ? 'ok' : 'link: ' + gl.getProgramInfoLog(p);
      built[name] = p;
    }
    const floatTex = (w, h, arr) => {
      const t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA32F, w, h, 0, gl.RGBA, gl.FLOAT, new Float32Array(arr));
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
      return t;
    };
    const quadBuf = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, quadBuf);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 0, 1, -1, 0, 1, 1, 0, -1, -1, 0, 1, 1, 0, -1, 1, 0]), gl.STATIC_DRAW);
    // Probes.
    if (built.probe && data.probes.length > 0) {
      const n = data.probes.length, a0 = [], a1 = [];
      for (const p of data.probes) { a0.push(p[0], p[1], p[2], p[3]); a1.push(p[4], p[5], p[6], 0); }
      const target = floatTex(n, 1, new Array(n * 4).fill(0));
      const fb = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, fb);
      gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, target, 0);
      gl.viewport(0, 0, n, 1); gl.useProgram(built.probe);
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, floatTex(n, 1, a0)); gl.uniform1i(gl.getUniformLocation(built.probe, 'P0'), 0);
      gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D, floatTex(n, 1, a1)); gl.uniform1i(gl.getUniformLocation(built.probe, 'P1'), 1);
      gl.bindBuffer(gl.ARRAY_BUFFER, quadBuf); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 0, 0);
      gl.drawArrays(gl.TRIANGLES, 0, 6);
      const px = new Float32Array(n * 4); gl.readPixels(0, 0, n, 1, gl.RGBA, gl.FLOAT, px);
      let worst = 0, worstAt = -1; const diffs = [];
      for (let i = 0; i < n; i++) { const d = Math.abs(px[i * 4] - data.probes[i][7]); diffs.push(d); if (d > worst) { worst = d; worstAt = i; } }
      report.probes = { count: n, worst, worstAt, over: diffs.filter(d => d > 2e-3).length };
      gl.bindFramebuffer(gl.FRAMEBUFFER, null);
      gl.disableVertexAttribArray(0);
    }
    // Scenes with the real trail shader.
    if (built.trail) {
      const p = built.trail;
      const white = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, white);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, 1, 1, 0, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array([255, 255, 255, 255]));
      const fov = 70 * Math.PI / 180, f = 1 / Math.tan(fov / 2), aspect = W / H, near = .05, far = 200;
      const proj = [f / aspect, 0, 0, 0, 0, f, 0, 0, 0, 0, (far + near) / (near - far), -1, 0, 0, 2 * far * near / (near - far), 0];
      const ident = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1];
      const bg = `${'#version 300 es'}\nprecision highp float; in vec2 texCoord; out vec4 o; void main() { o = vec4(mix(vec3(0.02, 0.025, 0.06), vec3(0.07, 0.06, 0.13), texCoord.y), 1.0); }`;
      const bgP = (() => { const v = gl.createShader(gl.VERTEX_SHADER); gl.shaderSource(v, programs.beams[0]); gl.compileShader(v);
        const fr = gl.createShader(gl.FRAGMENT_SHADER); gl.shaderSource(fr, bg); gl.compileShader(fr);
        const pr = gl.createProgram(); gl.attachShader(pr, v); gl.attachShader(pr, fr); gl.bindAttribLocation(pr, 0, 'Position'); gl.linkProgram(pr); return pr; })();
      for (const scene of data.scenes) {
        gl.bindFramebuffer(gl.FRAMEBUFFER, null); gl.viewport(0, 0, W, H);
        gl.disable(gl.BLEND); gl.useProgram(bgP);
        gl.bindBuffer(gl.ARRAY_BUFFER, quadBuf); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 0, 0);
        gl.drawArrays(gl.TRIANGLES, 0, 6);
        const rows = floatTex(50, Math.max(scene.rowCount, 1), scene.rowCount ? scene.rows : new Array(200).fill(0));
        // Quads to triangles.
        const v = scene.verts, quads = v.length / 14 / 4, fl = [], ints = [];
        for (let q = 0; q < quads; q++) for (const k of [0, 1, 2, 0, 2, 3]) {
          const b = (q * 4 + k) * 14;
          fl.push(...v.slice(b, b + 12));
          ints.push(v[b + 12], v[b + 13]);
        }
        const vb = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, vb); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(fl), gl.STATIC_DRAW);
        gl.useProgram(p);
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 48, 0);
        gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 2, gl.FLOAT, false, 48, 12);
        gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 4, gl.FLOAT, false, 48, 20);
        gl.enableVertexAttribArray(3); gl.vertexAttribPointer(3, 3, gl.FLOAT, false, 48, 36);
        const ib = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, ib); gl.bufferData(gl.ARRAY_BUFFER, new Int32Array(ints), gl.STATIC_DRAW);
        gl.enableVertexAttribArray(4); gl.vertexAttribIPointer(4, 2, gl.INT, 8, 0);
        gl.uniformMatrix4fv(gl.getUniformLocation(p, 'ModelViewMat'), false, ident);
        gl.uniformMatrix4fv(gl.getUniformLocation(p, 'ProjMat'), false, proj);
        gl.uniform1f(gl.getUniformLocation(p, 'FogStart'), 500); gl.uniform1f(gl.getUniformLocation(p, 'FogEnd'), 600);
        gl.uniform4f(gl.getUniformLocation(p, 'FogColor'), 0, 0, 0, 0); gl.uniform1i(gl.getUniformLocation(p, 'FogShape'), 0);
        gl.uniform1f(gl.getUniformLocation(p, 'CaBlend'), 2); gl.uniform1f(gl.getUniformLocation(p, 'CaGlow'), 0);
        gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, white); gl.uniform1i(gl.getUniformLocation(p, 'Sampler0'), 0);
        gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D, rows); gl.uniform1i(gl.getUniformLocation(p, 'CaEmissionData'), 1);
        gl.enable(gl.BLEND); gl.blendFuncSeparate(gl.ONE, gl.ONE_MINUS_SRC_ALPHA, gl.ZERO, gl.ONE);
        gl.drawArrays(gl.TRIANGLES, 0, quads * 6);
        for (let i = 0; i < 5; i++) gl.disableVertexAttribArray(i);
        const px = new Uint8Array(W * H * 4); gl.readPixels(0, 0, W, H, gl.RGBA, gl.UNSIGNED_BYTE, px);
        let lit = 0, sum = 0; for (let i = 0; i < W * H; i++) { const l = px[i * 4] + px[i * 4 + 1] + px[i * 4 + 2]; sum += l; if (l > 60) lit++; }
        report.images.push({ name: scene.name, title: scene.title, png: canvas.toDataURL('image/png'), lit, mean: sum / (W * H * 3), error: gl.getError() });
      }
    }
    return report;
  }, { programs, data, W, H });
  await browser.close();
  let failed = false;
  for (const [name, status] of Object.entries(result.compile)) {
    console.log(`compile ${name}: ${status === 'ok' ? 'ok' : 'FAILED\n' + status}`);
    if (status !== 'ok') failed = true;
  }
  if (result.probes) {
    console.log(`probes: ${result.probes.count}, worst |GLSL - Java| ${result.probes.worst.toExponential(2)} (probe ${result.probes.worstAt}), over 2e-3: ${result.probes.over}`);
    if (result.probes.over > 0) failed = true;
  }
  for (const img of result.images) {
    fs.writeFileSync(path.join(OUT, `${img.name}.png`), Buffer.from(img.png.split(',')[1], 'base64'));
    console.log(`scene ${img.name}: lit pixels ${img.lit}, mean ${img.mean.toFixed(1)}, gl error ${img.error}`);
    if (img.lit < 200 || img.error !== 0) failed = true;
  }
  fs.writeFileSync(path.join(OUT, 'report.json'), JSON.stringify({ compile: result.compile, probes: result.probes,
    images: result.images.map(i => ({ name: i.name, title: i.title, lit: i.lit, mean: i.mean })) }, null, 1));
  console.log(failed ? 'material_preview: FAILED' : 'material_preview: ok');
  process.exit(failed ? 1 : 0);
})();
