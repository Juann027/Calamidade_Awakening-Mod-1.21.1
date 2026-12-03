#!/usr/bin/env node
// Calamidade 0.16.9: WebGL2 checks and previews of Advanced Celestial Rendering, without the game.
//
//  1. Compiles and links the two hosts of the solid bodies (sky_sprite.vsh/fsh and celestial.vsh/fsh) as GLSL ES 3.00,
//     with the real includes inlined.
//  2. Compares the GLSL silhouette (casHit) with the pure Java mirror (CelestialSolidMath.hit) on probes.
//  3. Shades the scenes of SolidPreviewData (rows packed by the real CelestialSolidMath.pack) with the real casShade
//     over a night background and writes a contact sheet (one tile per scene) plus report.json.
//
// Usage (repository root): node scripts/solid_preview.cjs <json> [--out build/solid-preview]
// The JSON comes from: ./gradlew -q solidPreviewData > build/solid-preview.json (optional args: seconds level).
// Exit code 1 when a shader fails to compile or link, or a probe differs. Requires Node and Playwright with Chromium.
'use strict';
const fs = require('fs');
const path = require('path');

const ROOT = path.join(__dirname, '..');
const SH = path.join(ROOT, 'src/main/resources/assets/calamidade_awakening/shaders');
const args = process.argv.slice(2);
const OUT = args.includes('--out') ? path.resolve(args[args.indexOf('--out') + 1]) : path.join(ROOT, 'build/solid-preview');
const read = p => fs.readFileSync(path.join(SH, p), 'utf8');
const ESH = '#version 300 es\nprecision highp float;\nprecision highp int;\nprecision highp sampler2D;';
const FOG = `
float linear_fog_fade(float d, float s, float e) { if (d <= s) return 1.0; if (d >= e) return 0.0; return smoothstep(e, s, d); }
vec4 linear_fog(vec4 c, float d, float s, float e, vec4 f) { if (d <= s) return c; float v = d < e ? smoothstep(s, e, d) : 1.0; return vec4(mix(c.rgb, f.rgb, v * f.a), c.a); }
float fog_distance(vec3 p, int shape) { return length(p); }
`;
const EMI = read('include/calamidade_emission.glsl'), SOL = read('include/calamidade_solid.glsl');
const core = src => src.replace('#version 150', ESH).replace('#moj_import <fog.glsl>', FOG)
  .replace(/#moj_import <calamidade_awakening:(.+?)>/g, (_, f) => read('include/' + f));
const QUAD_V = `${ESH}\nin vec3 Position; out vec2 uv; void main() { gl_Position = vec4(Position.xy, 0.0, 1.0); uv = Position.xy * 0.5 + 0.5; }`;
const TILE_F = `${ESH}\n${EMI}\n${SOL}
uniform sampler2D Data; uniform sampler2D Surf; uniform int Row; uniform float Range; uniform float Foot;
in vec2 uv; out vec4 o;
void main() {
  vec2 q = (uv * 2.0 - 1.0) * Range;
  vec4 body; vec3 glow;
  casShade(Data, Row, 0, Surf, vec4(0.0, 0.0, 1.0, 1.0), 0.0, q, Foot, body, glow);
  vec3 bg = caeToLinear(mix(vec3(0.02, 0.025, 0.06), vec3(0.07, 0.06, 0.13), uv.y));
  o = vec4(caeToDisplay(caeTone(bg * (1.0 - body.a) + body.rgb + glow, 0.0)), 1.0);
}`;
const PROBE_F = `${ESH}\n${EMI}\n${SOL}
uniform sampler2D P0; uniform sampler2D P1; uniform sampler2D P2; uniform sampler2D P3; out vec4 o;
void main() { int i = int(gl_FragCoord.x);
  vec4 a = texelFetch(P0, ivec2(i, 0), 0), b = texelFetch(P1, ivec2(i, 0), 0), c = texelFetch(P2, ivec2(i, 0), 0), e = texelFetch(P3, ivec2(i, 0), 0);
  mat3 m = mat3(b.xyz, c.xyz, e.xyz); // columns = rows of the Java matrix, so m * v = Mᵀ v; use transpose
  mat3 M = transpose(m);
  vec3 ro = M * vec3(a.zw, 3.0), rd = M * vec3(0.0, 0.0, -1.0);
  float edge, t; vec3 p, n;
  casHit(int(a.x + 0.5), ro, rd, a.y, edge, t, p, n);
  vec3 nb = transpose(M) * n;
  o = vec4(edge, edge > 0.0 ? nb.z : 0.0, 0.0, 1.0); }`;

(async () => {
  const data = JSON.parse(fs.readFileSync(args[0], 'utf8'));
  fs.mkdirSync(OUT, { recursive: true });
  const programs = {
    sky_sprite: [core(read('core/sky_sprite.vsh')), core(read('core/sky_sprite.fsh'))],
    celestial: [core(read('core/celestial.vsh')), core(read('core/celestial.fsh'))],
    tile: [QUAD_V, TILE_F],
    probe: [QUAD_V, PROBE_F],
  };
  const { chromium } = require('playwright');
  const browser = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader'] });
  const page = await browser.newPage();
  const TILE = 180, COLS = 6;
  const result = await page.evaluate(({ programs, data, TILE, COLS }) => {
    const n = data.scenes.length, rows = Math.ceil(n / COLS);
    const canvas = document.createElement('canvas');
    canvas.width = TILE * COLS; canvas.height = TILE * rows;
    const gl = canvas.getContext('webgl2', { preserveDrawingBuffer: true });
    gl.getExtension('EXT_color_buffer_float');
    const report = { compile: {}, probes: null, tiles: [] };
    const built = {};
    for (const [name, [vs, fs]] of Object.entries(programs)) {
      const sh = (type, src) => { const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s);
        return [s, gl.getShaderParameter(s, gl.COMPILE_STATUS) ? null : gl.getShaderInfoLog(s)]; };
      const [v, ve] = sh(gl.VERTEX_SHADER, vs), [f, fe] = sh(gl.FRAGMENT_SHADER, fs);
      if (ve || fe) { report.compile[name] = (ve || '') + (fe || ''); continue; }
      const p = gl.createProgram(); gl.attachShader(p, v); gl.attachShader(p, f);
      gl.bindAttribLocation(p, 0, 'Position');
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
    const quad = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, quad);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 0, 1, -1, 0, 1, 1, 0, -1, -1, 0, 1, 1, 0, -1, 1, 0]), gl.STATIC_DRAW);
    const bindQuad = () => { gl.bindBuffer(gl.ARRAY_BUFFER, quad); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 0, 0); };
    if (built.probe) {
      const pr = data.probes, k = pr.length, t = [[], [], [], []];
      for (const p of pr) {
        t[0].push(p.shape === 1 ? 1 : p.shape === 2 ? 2 : 0, p.polar, p.q[0], p.q[1]);
        for (let r = 0; r < 3; r++) t[r + 1].push(p.m[r * 3], p.m[r * 3 + 1], p.m[r * 3 + 2], 0);
      }
      const target = floatTex(k, 1, new Array(k * 4).fill(0));
      const fb = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, fb);
      gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, target, 0);
      gl.viewport(0, 0, k, 1); gl.useProgram(built.probe);
      for (let i = 0; i < 4; i++) { gl.activeTexture(gl.TEXTURE0 + i); gl.bindTexture(gl.TEXTURE_2D, floatTex(k, 1, t[i])); gl.uniform1i(gl.getUniformLocation(built.probe, 'P' + i), i); }
      bindQuad(); gl.drawArrays(gl.TRIANGLES, 0, 6);
      const px = new Float32Array(k * 4); gl.readPixels(0, 0, k, 1, gl.RGBA, gl.FLOAT, px);
      let worst = 0, sign = 0;
      for (let i = 0; i < k; i++) {
        const je = pr[i].edge, ge = px[i * 4];
        if (Math.abs(je) > 1e-3 && Math.sign(je) !== Math.sign(ge)) sign++;
        if (je > 1e-3) worst = Math.max(worst, Math.abs(ge - je), Math.abs(px[i * 4 + 1] - pr[i].nz));
        else worst = Math.max(worst, je > -1e-3 ? 0 : 0);
      }
      report.probes = { count: k, worst, signMismatch: sign };
      gl.bindFramebuffer(gl.FRAMEBUFFER, null);
    }
    if (built.tile) {
      const p = built.tile, all = [];
      data.scenes.forEach(s => all.push(...s.row));
      const dataTex = floatTex(20, n, all);
      const white = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, white);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, 1, 1, 0, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array([255, 255, 255, 255]));
      gl.useProgram(p); bindQuad();
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, dataTex); gl.uniform1i(gl.getUniformLocation(p, 'Data'), 0);
      gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D, white); gl.uniform1i(gl.getUniformLocation(p, 'Surf'), 1);
      data.scenes.forEach((s, i) => {
        const x = (i % COLS) * TILE, y = (rows - 1 - Math.floor(i / COLS)) * TILE;
        gl.viewport(x, y, TILE, TILE);
        gl.uniform1i(gl.getUniformLocation(p, 'Row'), i);
        gl.uniform1f(gl.getUniformLocation(p, 'Range'), s.range);
        gl.uniform1f(gl.getUniformLocation(p, 'Foot'), 2 * s.range / TILE);
        gl.drawArrays(gl.TRIANGLES, 0, 6);
        const px = new Uint8Array(TILE * TILE * 4); gl.readPixels(x, y, TILE, TILE, gl.RGBA, gl.UNSIGNED_BYTE, px);
        let lit = 0; for (let j = 0; j < TILE * TILE; j++) if (px[j * 4] + px[j * 4 + 1] + px[j * 4 + 2] > 90) lit++;
        report.tiles.push({ name: s.name, lit, error: gl.getError() });
      });
      report.png = canvas.toDataURL('image/png');
    }
    return report;
  }, { programs, data, TILE, COLS });
  await browser.close();
  let failed = false;
  for (const [name, status] of Object.entries(result.compile)) {
    console.log(`compile ${name}: ${status === 'ok' ? 'ok' : 'FAILED\n' + status}`);
    if (status !== 'ok') failed = true;
  }
  if (result.probes) {
    console.log(`probes: ${result.probes.count}, worst |GLSL - Java| ${result.probes.worst.toExponential(2)}, sign mismatches ${result.probes.signMismatch}`);
    if (result.probes.worst > 2e-3 || result.probes.signMismatch > 0) failed = true;
  }
  for (const t of result.tiles) {
    console.log(`scene ${t.name}: lit pixels ${t.lit}, gl error ${t.error}`);
    if (t.error !== 0) failed = true;
  }
  if (result.png) fs.writeFileSync(path.join(OUT, 'sheet.png'), Buffer.from(result.png.split(',')[1], 'base64'));
  fs.writeFileSync(path.join(OUT, 'report.json'), JSON.stringify({ compile: result.compile, probes: result.probes, tiles: result.tiles }, null, 1));
  console.log(failed ? 'solid_preview: FAILED' : 'solid_preview: ok');
  process.exit(failed ? 1 : 0);
})();
