# Material & Emission — 0.16.4 Experimental

Engine **0.16.4 Experimental**, VFX Sample **1.16.1**, Minecraft 1.21.1, NeoForge 21.1.267, Java 21, RimuLib 1.3.0.
Branch `claude/tender-bardeen-x1jevq`, on top of `ea1344f` (0.16.3 Impact & Distortion, manually approved by the
maintainer on an RTX 4060). Additive public API (`checkApiCompat` against 0.16.3: 202 classes and 2 561 members kept),
**no network change**, no new render target, post pass or core shader.

Goal: move the engine toward Shooting Star-class expressive capability (Hyperion, Quasar, SA Series, Solar Flare) in
emissive quality, procedural energy materials, surface illumination and reusable world-space geometry, without
imposing a style. Everything below is opt-in; content that does not use it draws exactly as in 0.16.3.

## 1. Audit: what existed, what limited it

| System | Finding | Engine limit or recipe? | 0.16.4 action |
|---|---|---|---|
| `Emission` (0.16.1) | Core, halo, body, gradients, tone, white-hot, backdrop, bloom (trails). No rim; white only through global overexposure (`whiteHot` also whitens the halo); texture masks applied before the tone, so a bright textured emission saturates its detail away. | Engine | Rim, heat, texture detail (§3). |
| `EmissionGlow` | Selective bloom of trails; composite added with `ONE, ONE` onto the 8-bit frame: overlapping glows over bright cores clip and wash toward white. | Engine | Screen composition (§3.4); primitives join the bloom. |
| Trails (`TrailFrame`, `TrailMesher`, `trail.fsh`) | Batched dynamic buffer, per-host emission rows, draw runs, budgets, bloom — the right infrastructure, but only for ribbons. | — | Reused for primitives and materials (§5). |
| `MeshRenderer` / `AddonLayers.World` | Position-color triangles, additive, one fixed shader: no texture, emission, material, bloom or depth options. | Engine | Left as is (custom geometry hook); primitives cover the reusable cases. |
| `Beam` / `beams.fsh` | Analytic core and halo, emission profile; no rim, no animated pattern. | Engine | Rim, heat, materials in the existing pass (§4). |
| `Light` / `lights.fsh` | Strong budget machinery; every light is a point for its surface response (fixed 0.3 normal wrap, attenuation from the center): a 3-block orb lights a wall beside it like a spark; no highlights. | Engine | Source radius and highlights (§6). |
| Timeline | Keyframe tracks only: periodic pulses need dozens of keys and cannot be shared exactly between lights and emission. | Engine | Oscillator tracks (§7). |
| Celestial / sky objects | Own emission controls (0.16.2). | — | Unchanged (out of scope: Sky Objects & Cinematics). |
| VFX Sample labs | Several earlier looks were limited by the samples (e.g. hand-made white cores) rather than the engine. | Recipe | The new lab uses only public API (§8). |

Depth-based local light occlusion was evaluated and **deferred**: light passing through thin walls is the known visual
limitation, but fixing it needs per-light depth marching against the scene depth (cost per pixel and light) that no
current demo requires.

## 2. Separation kept

1. **Visible radiance**: `Emission` (+ `EnergyMaterial`).
2. **Surface opacity**: the host's blend, the emission `backdrop`, covering bodies.
3. **Surface illumination**: `Light` only (no automatic light from emissive geometry).
4. **Optical glow**: the analytic halo and the opt-in selective bloom.

A bright object does not become white unless `whiteHot`/`heat` asks for it, does not become transparent, and does not
light the world unless a `Light` is attached.

## 3. Emission refinements (`Emission.Builder`)

```java
Builder rim(int argb, float intensity, float width);   // edge light, 0..16, width 0.01..1 of the half-width
Builder heat(float amount);                            // 0..1: white-hot core center, colored core edge
Builder textureDetail(float amount);                   // 0..1: texture mask moved after the tone
Builder material(EnergyMaterial value);                // procedural energy material (§4)
// Params: RIM_INTENSITY, HEAT (new). State gains rim(), heat(); the 0.16.1 constructor is kept.
// Emission.extended(): true when any 0.16.4 control is used (hosts then read the extended data).
```

1. **Rim** — `caeRim(d, width)`: full at the body edge (`d = 1`), smooth inward over `width`, fast outside. Independent of
   core and halo: luminous outlines, dark energy with glowing borders, the limb of a star. Rings get two rims.
2. **Heat** — the core color moves toward white *at its own peak energy* by `heat × coreWeight²`: a smooth
   colored-to-white transition that does not depend on overexposure and leaves the halo saturated. On a FLAT profile the
   whole surface is core, so heat whitens it evenly (use the material's `hot` color for veins instead).
3. **Texture detail** — part of the texture mask (ALPHA, LUMINANCE, CHANNELS) is applied after the hue-preserving tone,
   so detail survives any luminosity (the 0.16.1 fix for cookies, extended to trails and primitives).
4. **Bloom composition** — the shared glow is now composed with the screen function `1 − (1 − scene)(1 − glow)`
   (`ONE_MINUS_DST_COLOR, ONE`) instead of an add: it brightens dark and mid tones exactly as before but can never push
   a bright emissive pixel past white, so overlapping glows keep their hue. This is the only change visible on
   unchanged content (bloom over already bright pixels is slightly weaker); it is not an HDR pipeline.

## 4. Procedural energy materials (`EnergyMaterial`)

```java
EnergyMaterial.builder()
    .layer(EnergyMaterial.layer(Pattern p).scale(u, v).speed(u, v).evolve(rate).sharpness(s)
        .amount(a).target(Target t).op(Op o).space(Space s).build())    // 1..2 layers
    .warp(0..2).distort(0..1).flicker(amount, rate).hot(argb, 0..16)
    .track(EnergyMaterial.Param p, "track")                              // AMOUNT, AMOUNT_2, SPEED, SCALE, WARP, DISTORT, FLICKER, HOT
    .build();
// Starting points (builders): plasma(), electric(), corona(), runic().
// Attached through Emission.Builder.material(...): trails, primitives and beams.
```

* **Patterns**: NOISE, PLASMA (ridged veins), FILAMENTS (thin wandering lines), STREAKS (anisotropic), CELLS (animated
  Voronoi edges), RAYS (noise along U only: corona rays in polar space), RINGS (bands along V), PULSE (bands along U),
  RUNES (procedural glyph grid), TEXTURE (the host's own texture flowed as a layer; addon textures and procedural
  patterns coexist).
* **Composition**: each layer modulates one target (ALL, CORE, HALO, BODY, RIM, GLOW) by MULTIPLY
  (`mix(1, p, amount)`) or ADD (`1 + p × amount`). `warp` bends the coordinates; `distort` wobbles the emissive
  profile itself (plasma/fire edges); `hot` adds a hot color where the patterns peak; `flicker` is evaluated once per host
  on the CPU and multiplies the whole emission.
* **Coordinates**: planar `u` along the host (trail texture U; beam: blocks; streak/column/plane: 0..1 × texture U
  scale) and `v` across (−1..1; beams: halo widths). Polar on radial primitives: angle in turns (the U scale is rounded
  to a whole number so patterns wrap seamlessly) and radius (rings: position across the band).
* **Clock**: the instance's real age (continuous across sustain loops) × `SPEED`.
* **Implementation**: integer-hash value noise (`lowbias32`), 1–4 octaves, no textures, no raymarching. Pure mirror
  `EnergyMaterialMath` (same hash bits; 54 GLSL probes agree to 2.6 × 10⁻⁶). Six texels per host in the existing data
  rows (`EnergyMaterialMath.pack`).
* **Quality**: LOW draws the first layer with 2 octaves; BALANCED/HIGH every layer with 3; ULTRA 4. Colors, silhouette
  and timing are kept.

## 5. World-space primitives (`Primitive`, `Effects.primitives`)

```java
Primitive.billboard(Point at, float size)                 // camera facing, RADIAL
Primitive.streak(Point from, Point to, float width)       // axis billboard, ACROSS, fades
Primitive.plane(Point at, float w, float h)               // FIXED (flat, facing up), FLAT
Primitive.disc(Point at, float radius)                    // camera facing, RADIAL, arc()
Primitive.ring(Point at, float radius, float thickness)   // FIXED annulus, RADIAL, arc()
Primitive.column(Point from, Point to, float radius)      // axis billboard, ACROSS, taper()
Primitive.flare(Point, size, argb, intensity) / flareLayers(...)   // layered flare helper (4 primitives)
// Builder: size, stretch, width, taper, fade, segments, facing(CAMERA|AXIS|FIXED), profile(RADIAL|ACROSS|FLAT),
// orientation(yaw, pitch), roll, spin, arc, color, gradient, colorRamp, intensity, alpha, softness, texture, uvScale,
// uvScroll, frames, pixelated, blend, overlay(), priority, emission, weightPhase, track(Param, ...)
// Params: SIZE, WIDTH, ALPHA, INTENSITY, ROTATION, REVEAL, X, Y, Z, YAW, PITCH, U_OFFSET, COLOR, WEIGHT
Effects.primitives(ResourceLocation id, Primitive... primitives);   // 1..16 per effect, after register/timeline
```

* **One lane, shared batches.** Primitives are meshed by the pure `PrimitiveMesher` into the trail lane's dynamic vertex
  buffer (same vertex format) and drawn by `trail.fsh` in the same draw runs as trails with the same texture, blend and
  depth state. Their style lives in the same per-host data rows (`EmissionRows`, 50 texels; 0.16.1 rows unchanged
  and read exactly as before when no 0.16.4 flag is set). They join the selective bloom with `Emission.bloom`.
* **Exact radial profiles.** Radial primitives carry their position in body radii in the texture coordinates, so the
  shader measures distance per pixel (no tessellation for discs; rings are an annulus of quads, so no pixel inside the
  ring is shaded). Arcs (`arc`, REVEAL) cut the fan and fade at their ends.
* **Anchoring.** Points use the existing conventions (center, anchor, caster, eyes, sockets, aim), resolved every frame
  with partial ticks: moving entities and rig sockets are followed. FIXED orientation follows the instance frame.
* **Depth.** Depth tested without writing depth (like trails); `overlay()` is the explicit artistic exception.
* **Budget.** Own cap per frame (LOW 48, BALANCED 128, HIGH 256, ULTRA 384; test profile 512), HERO and higher
  `Light.Priority` first, then the nearest; culled by full bounds (halo included) against the frustum and the effect range;
  quads count against the trail lane's segment budget and draw-call cap. The trail budgets themselves are unchanged.
  Integration fix: trails and primitives are admitted against that shared segment budget together, by priority (HERO
  first) then distance, before the state ordering of the draw runs (`PrimitiveMesher.quads` gives the exact count), so
  NORMAL primitives cannot starve a HERO trail.
* **Not included** (out of scope): a general 3D model engine, an advanced beam path system, particles. Simple ribbons
  are `Trail.path`/`Trail.through`, which also take materials.

## 6. Light refinements (`Light.Builder`)

```java
Builder sourceRadius(float blocks);              // 0..64: size of the emitting body (Param SOURCE_RADIUS)
Builder highlight(float strength, float sharp);  // 0..4, 1..256: Blinn-Phong highlight (Param HIGHLIGHT)
Light.Surface surface(Timeline.Sampler);         // resolved values; surfaceResponse() tells whether it is used
```

* **Source radius** — attenuation measured from the body's surface (`max(d − r, 0)`) and a normal wrap widening from
  0.3 to 1 as the body fills the surface's view: a large plasma orb lights the wall beside it and faces turned partly
  away, without a hot spot; far away it is the old point light. Points, segments, spots.
* **Highlight** — the light's color × coverage × attenuation × `strength × max(n·h, 0)^sharpness`, added after the lit
  color (independent of the surface albedo): dark wet stone catches a reflection of an energy source. Normals come
  from depth (block faces, not texture detail). Not for SUBTRACT and OVERRIDE.
* Existing modes, tiled budgets, priorities and coverage-first admission are unchanged; a light without these settings
  takes its exact 0.16.3 path (data texel 17 and code bit 19 only when used).

## 7. Synchronization: oscillator tracks

```java
Timeline.builder(200)
    .track("charge", keyframe(0, 0), keyframe(60, 1, Easing.EASE_IN))
    .oscillator("throb", Timeline.Wave.SINE, 1, .25f, 9, 0, "charge")   // (1 ± 0.25 every 9 ticks) × charge
// Waves: SINE, TRIANGLE, SAW, SQUARE, PULSE, NOISE, FLICKER — deterministic functions of the local age.
```

An oscillator is a track like any other (`hasTrack`, `value`, validation), computed identically on every side, so one
name can drive `Emission.Param.GAIN`, an `EnergyMaterial` amount, `Light.Param.INTENSITY`/`WEIGHT`/`HIGHLIGHT`, a beam,
a `Distortion` and an `ImpactFrame` track in exact step — the plasma beam, its material, the terrain light and the
impact flash share one animation parameter. Emission and surface lighting stay independently configurable.

## 8. Laboratory (VFX Sample 1.16.1)

`/vfxsample material <demo>` (effects 14 blocks ahead, the hero 24):

| Command | Shows |
|---|---|
| `materials` | six standing panels: plasma, electric, cells, streaks, rings + pulses, runes |
| `plasma` | one plasma material on a column, an orb, a beam and a helix trail; an oscillator throbs emission and light |
| `electric` | electric arcs (streaks), crackling halo ring, filament beam, ground ring; FLICKER oscillator on emission and light |
| `corona` | stellar body from layered geometry: white-hot core with rim, rays + rings corona, tilted rings, flare, source-radius light |
| `geometry` | every primitive kind, animated (arc charging, spin, bob, taper, anamorphic flare); the ember on top is an overlay |
| `lighting` | the same pulsing orb twice: point light vs source radius + highlight; one PULSE oscillator drives emission, light and ring opacity |
| `hero` | HERO stellar strike (10 s): charge, impact cut, falling plasma column with a filament beam, blazing ground, shockwave, camera |
| `stress <n>` | `n` (1..16) complete stellar bodies (8 primitives, materials, bloom, a light each) in a grid |
| `stop` | cancels the lab's instances |

The lab uses only public API: no sample-specific shader. Recommended checks: day and night, LOW/BALANCED/AUTO, F7 page 4
(`primitives … resolved · drawn · culled · over the cap · quads`), walking around the ground rings (depth), and the
`geometry` overlay behind a wall.

## 9. Validation (this delivery)

Gradle and Maven repositories were unreachable from the build environment, so the official pipeline could not run.
The delivery was built with an alternative, verified method:

* **Compilation**: changed sources compiled with `javac` against the Gradle-built 0.16.3 JAR (unchanged classes) and
  compile-only stubs generated from the references the Gradle-built JARs already make. Validation of the method:
  80 unchanged engine classes and 4 sample classes recompiled this way are **bytecode-identical** to the Gradle output.
* **Reference closure**: every external (Minecraft, NeoForge, RimuLib, LWJGL, JOML) member referenced by the new
  classes already exists among the references of the Gradle-built JARs (engine: 173 references, 0 new; sample: 70, 0 new).
* **Internal links**: all 26 372 internal references of the 0.16.4 JAR and 31 728 of sample + engine resolve.
* **API**: `ApiCompat` against 0.16.3 and 0.13.0 bases passes; `ApiReferencia` regenerated (every public member documented).
* **Pure tests**: `MaterialCheck` 8 827 checks (new), `EmissionCheck` 11 660, `ImpactDistortionCheck` pass. Suites that
  need real Minecraft classes (part of `checkBudget`, `TrailCheck` registration, `LightCheck`) were not run.
* **Shaders**: `scripts/material_preview.cjs` (WebGL2/SwiftShader) compiles and links `trail`, `emission_bloom`,
  `emission_bloom_down`, and compiles `beams` and `lights` against a stand-in for RimuLib's `common.glsl`; GLSL vs Java
  material probes agree (2.6 × 10⁻⁶); scenes are drawn with the real trail shader from real Java geometry and rows
  ([materials and primitives](material-previews/webgl-materials-primitives.jpg),
  [lab primitives](material-previews/webgl-lab-primitives.jpg), [HIGH vs LOW](material-previews/webgl-quality-high-low.jpg)).
* **Registration**: the whole Material Lab common registration (46 primitives, beams, lights, trails, atmosphere,
  distortions, impact frames) runs against the real 0.16.4 validation.
* **Performance (trend only)**: CPU preparation of the 128-primitive stress (sample, mesh, rows): 0.23 ms per frame.
  SwiftShader 1280 × 720, same 64 plain emissive quads: 0.16.3 shader 9.4–10.2 ms, 0.16.4 shader 10.9 ms per draw;
  the 128-primitive stress 180 ms per draw (fill-bound software rasterizer). No GPU numbers.

**Integration (2026-12-02, Gradle).** Patches applied on `ea1344f` as delivered (tree `5cf4325`), then rebuilt with
the official pipeline: `./gradlew build` (`checkBudget`, `checkFrustum`, `checkShaders` — 32 shaders with
glslangValidator, the fx shaders prepended with the real `common.glsl` of RimuLib 1.3.0 —, `checkApiDocs`,
`checkApiCompat`, `checkRecipes`, `checkModVersion`), `testMaterials` 8 859 checks (8 827 + the `quads()` checks),
`dist` and the sample build. The Gradle JARs replace the offline ones: same file set and identical resources; classes
differ only as compiler output. In game (`xvfb-run -a ./gradlew testMaterialsGame`, llvmpipe): 68/68 — idle lane (no
primitive, no composite, 0 ms preparation), every lab demo at night and day (primitives drawn, image changed, one bloom
composite with blooming hosts, release on stop), HERO strike to its natural end (no primitive, no pass left), `stress
16` caps (HIGH and BALANCED 128 drawn, LOW 48 of 128, quads within the segment budget). No shader load error in the
client log. Software rendering: no GPU performance or visual approval is claimed.

**Not done in the delivery session** (the in-game part was done at integration, above): Minecraft was not launched (no client, no in-game capture), no physical GPU measurement, no shaderpack or
dedicated-server test. Visual approval and GPU performance are pending the maintainer's manual test.

## 10. Limitations

* Not an HDR pipeline: the frame stays 8-bit; the screen bloom composition only avoids clipping.
* Primitives do not write depth and are not sorted against other translucent geometry beyond the trail lane's order
  (covering blends first, then additive; far to near within a run).
* Materials on lights and sky objects are not provided (lights: cookies and oscillator tracks; sky: 0.16.2 controls).
* Beam materials use planar coordinates only.
* Source radius and highlights rely on depth normals; no shadows or occlusion.
