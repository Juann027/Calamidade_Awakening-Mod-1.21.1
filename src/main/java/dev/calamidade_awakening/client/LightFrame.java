package dev.calamidade_awakening.client;

import cyou.rimuru.rimulib.mc1211.client.api.FxApi;
import dev.calamidade_awakening.api.Basis;
import dev.calamidade_awakening.api.CookieAtlas;
import dev.calamidade_awakening.api.CoverageBudget;
import dev.calamidade_awakening.api.EnginePasses;
import dev.calamidade_awakening.api.FrameLimits;
import dev.calamidade_awakening.api.LightBudget;
import dev.calamidade_awakening.api.v1.Beam;
import dev.calamidade_awakening.api.EmissionMath;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/**
 * Visual lights of the current frame (0.9.0). Resolves the lights of every drawn instance (HERO first, then by
 * weight), keeps at most {@code Quality.lights} (8/24/64) and draws them in the single engine pass "lights", queued
 * before the effect passes so the atmosphere and the effects stay on top. The pass costs one slot of the HERO budget
 * when a drawn HERO effect has lights, otherwise one of the common budget. Visual only: no light level changes.
 *
 * <p>0.15.0: spots and projectors (oriented by the instance frame, a direction or a target point), light cookies from
 * one shared atlas ({@link LightCookies}), attenuation curves, blend modes, color ramps and distance gradients. Before
 * the cap, each light is culled conservatively: its bounding sphere against the camera frustum and against the
 * distance where the game fog covers everything. Only the first {@link CookieAtlas#textured} cookie lights of the frame
 * sample their image; the others use their fallback. Conventional lights (0.9 shapes with the default curve and
 * blend) keep the 0.14 shader path, with no texture reads.
 *
 * <p>Fase 3 (adaptive light budget): up to {@value #ROWS} lights per frame (24/64/128/192 by profile) and a separate
 * cookie budget ({@link FrameLimits#cookies}: 16/48/96/128). Lights that light nothing visible (contribution under
 * {@link LightBudget#INVISIBLE}) are culled with the out-of-view ones. Over a cap, lights are kept by priority
 * ({@link Light.Priority}, HERO effects count as IMPORTANT) and visible contribution, with hysteresis
 * ({@link LightBudget#select}); cookie images go to the most important kept lights. Each cookie light tells the atlas
 * the side it needs on the screen ({@link LightBudget#demand}). With {@value LightBudget#TILED_FROM} lights or more,
 * the bounding sphere of every light is projected onto a 16 × 9 screen grid and each tile gets a bit mask of the
 * lights that reach it: the shader skips, per pixel, the lights whose rectangle does not cover its tile (still one
 * pass, the 0.14 path for conventional lights). Where one tile has more than {@value LightBudget#PIXEL_PRESSURE}
 * cookies, NORMAL and DECORATIVE cookies drop the interpolation between sheet frames (one sample instead of two).
 */
final class LightFrame {
    /** 0.16.5: path math and scratch for lights along curved beams. */
    private final dev.calamidade_awakening.api.BeamPathMath pathMath = new dev.calamidade_awakening.api.BeamPathMath();
    private final double[] pathPoints = new double[(Light.MAX_PIECES + 1) * 3];
    static final String PROGRAM = "calamidade_awakening:lights";
    static final int TEXELS = 18, ROWS = FrameLimits.MAX_LIGHTS;

    /**
     * One resolved light: positions relative to the camera and its state (weight already includes a linked beam's).
     * Oriented lights (0.15.0) also carry their projection and world axes: forward {@code dir}, image right and up.
     */
    record Resolved(Light light, Vec3 a, Vec3 b, Light.State state, float weight, Light.Projection projection,
                    Vec3 dir, Vec3 right, Vec3 up, Emission.State emission, Light.Surface surface) {
        Resolved(Light light, Vec3 a, Vec3 b, Light.State state, float weight, Light.Projection projection,
                 Vec3 dir, Vec3 right, Vec3 up, Emission.State emission) {
            this(light, a, b, state, weight, projection, dir, right, up, emission, null);
        }
        Resolved(Light light, Vec3 a, Vec3 b, Light.State state, float weight, Light.Projection projection,
                 Vec3 dir, Vec3 right, Vec3 up) {
            this(light, a, b, state, weight, projection, dir, right, up, null, null);
        }
        Resolved(Light light, Vec3 a, Vec3 b, Light.State state, float weight) {
            this(light, a, b, state, weight, null, null, null, null, null, null);
        }
        /** 0.16.1: the same light with its animated emission values. */
        Resolved withEmission(Emission.State value) {
            return new Resolved(light, a, b, state, weight, projection, dir, right, up, value, surface);
        }
        /** 0.16.4: the same light with its surface response (source radius, highlight). */
        Resolved withSurface(Light.Surface value) {
            return new Resolved(light, a, b, state, weight, projection, dir, right, up, emission, value);
        }
    }

    /**
     * Fase 3: selection data of one resolved light (identity across frames, tier, score, bounding sphere). Fase 4: its
     * world cell (spatial spread) and its screen tile rectangle (null = every tile), filled before the selection.
     */
    private record Pick(Resolved r, long key, int tier, float score, double cx, double cy, double cz, double radius,
                        long cell, int[] rect) {}

    private final StageScene scene;
    private final DataTexture texture = new DataTexture(TEXELS, ROWS);
    private final float[] data = new float[TEXELS * 4 * ROWS];
    private final float[] lin = new float[3];
    private final float[] rect = new float[4];
    private final LightCookies cookies = new LightCookies();
    // Fase 3: screen tiles (bit masks of the lights that reach each tile), 2 texels per tile.
    private final DataTexture tileTexture = new DataTexture(2, LightBudget.TILES);
    private final float[] masks = new float[LightBudget.TILES * LightBudget.MASK_WORDS];
    private final int[] tileLights = new int[LightBudget.TILES], tileCookies = new int[LightBudget.TILES];
    private final int[] tileRect = new int[4];
    private static final float[] VIEW_PROJ = new float[16];
    private static boolean viewProjValid, tilesAllowed = true;
    // Stabilization: the matrices arrived for the frame being collected (set by viewProjection, consumed by collect).
    private static boolean viewProjFresh;
    private boolean cullWithViewProj;
    /** Blocks added to every bounding sphere in the plane test (float precision, partial-tick and bobbing margin). */
    static final double CULL_SLACK = .5;

    /** Fase 3: debug A/B of the screen tiles ({@code /calamidade_client lighttiles on|off}); on by default. */
    static void tilesAllowed(boolean on) { tilesAllowed = on; }
    private List<Resolved> lights = List.of();
    private List<Pick> picks = List.of();
    private java.util.Set<Long> keptBefore = new java.util.HashSet<>(), texturedBefore = new java.util.HashSet<>();
    private boolean heroNeeds, normalNeeds;
    private int requested, culled, textured, fallbacks, cookieCap, large;
    // Fase 3 details for F7: lights culled for no visible contribution, cookie lights requested (kept), cookies over the
    // budget, cookies not ready, frame blends dropped, tiles on/off, average and max lights per tile, max cookies per tile.
    private int lightsCap;
    private static float projY = 1.4281f;
    private int criticalCookies, criticalSampled;
    private int dark, cookieRequests, overBudget, notReady, blendsDropped, tiled, tileAvg10, tileMax, tileCookieMax;
    // Fase 4 (coverage first): flags of the frame, lights from light-only instances, lights not resolved (CPU ceiling),
    // lights kept by the cap and added by the density admission, cookies added the same way, world cells.
    private boolean coverage, relief;
    private int fromLightOnly, unresolved, keptByCap, addedByDensity, cookiesByDensity, cellsAll, cellsKept, density, churn;
    private java.util.Set<Long> admittedBefore = new java.util.HashSet<>(), cookieAdmittedBefore = new java.util.HashSet<>();
    private final int[] densityTiles = new int[LightBudget.TILES];
    // Fase 4: frames in a row each candidate fitted the density (temporal hysteresis of the admission).
    private java.util.Map<Long, Integer> streaks = new java.util.HashMap<>(), cookieStreaks = new java.util.HashMap<>();
    // Game terrain fog of the frame (RenderFog, recorded after every listener): the light fades with it.
    private float fogStart = 1e6f, fogEnd = 2e6f;
    private boolean fogCylinder;

    LightFrame(StageScene scene) { this.scene = scene; }

    /** The cookie atlas (cleared on reload and when leaving the world). */
    LightCookies cookies() { return cookies; }

    /**
     * 0.16.7: true when a camera-relative sphere touches this frame's camera frustum (the exact plane test the lights
     * use); true when the matrices of this frame did not arrive. Shared by the surface decals.
     */
    static boolean sphereInView(double x, double y, double z, double radius) {
        if (x * x + y * y + z * z <= radius * radius || !viewProjValid) return true;
        return LightBudget.sphereVisible(VIEW_PROJ, x, y, z, radius + CULL_SLACK);
    }

    /** 0.16.7: game fog end distance of this frame (blocks), for the decal distance culling. */
    static float sharedFogEnd() { return fogEndShared; }
    private static float fogEndShared = 1e9f;

    /** Terrain fog the game uses this frame (blocks), recorded from ViewportEvent.RenderFog. */
    void fog(float start, float end, boolean cylinder) {
        fogStart = start; fogEnd = end; fogCylinder = cylinder;
        fogEndShared = end;
    }

    /**
     * Fase 3: view-projection of the camera-relative world for this frame (RenderLevelStageEvent), used to project the
     * lights onto the screen tiles; without it (first frame, another renderer) the pass keeps the plain loop.
     */
    static void viewProjection(org.joml.Matrix4f modelView, org.joml.Matrix4f projection) {
        new org.joml.Matrix4f(projection).mul(modelView).get(VIEW_PROJ);
        projY = Math.abs(projection.m11()) > 1e-3f ? Math.abs(projection.m11()) : projY;
        viewProjValid = true;
        viewProjFresh = true;
    }

    /** Resolves the visible lights of the plan, in priority order, capped by the quality. */
    void collect(StageScene.Plan plan, Vec3 camera, float partial) { collect(plan, camera, partial, null); }

    /**
     * Same, plus the engine lights of the terrain visuals (0.11.0): the cooling disc of every hot zone and the fire of
     * every stand-in, counted with the lights of their instance (caps and pass payment).
     */
    void collect(StageScene.Plan plan, Vec3 camera, float partial, TerrainFrame terrain) {
        collect(plan, camera, partial, terrain, false, false);
    }

    /**
     * Fase 4: {@code coverage} walks the light lane of the plan ({@link StageScene.Plan#lit}: drawn instances, then the
     * light-only ones), spreads the selection over world cells and admits lights over the cap by screen-tile density
     * ({@link CoverageBudget}); the pass is then paid by the engine. {@code relief} (AUTO under pressure) keeps the lane
     * and the spread but turns the density admission off and reads one sheet frame for NORMAL and DECORATIVE cookies.
     */
    void collect(StageScene.Plan plan, Vec3 camera, float partial, TerrainFrame terrain, boolean coverage, boolean relief) {
        heroNeeds = normalNeeds = false;
        requested = culled = dark = 0;
        cullWithViewProj = viewProjFresh;
        viewProjFresh = false;
        this.coverage = coverage;
        this.relief = relief;
        fromLightOnly = unresolved = keptByCap = addedByDensity = cellsAll = cellsKept = 0;
        java.util.Set<Long> drawnOrders = new java.util.HashSet<>();
        for (StageScene.Sample s0 : plan.effects()) drawnOrders.add(s0.event().order());
        cookies.pump(CookieAtlas.largeSide(plan.limits().tier()));
        var mc = Minecraft.getInstance();
        boolean calm = mc.options.hideLightningFlash().get();
        float flickerScale = ClientConfig.screenEffects() * (calm ? .25f : 1f);
        var frustum = mc.levelRenderer.getFrustum();
        List<Pick> all = new ArrayList<>();
        for (StageScene.Sample sample : coverage ? plan.lit() : plan.effects()) {
            var list = sample.kind().lights();
            var extra = terrain == null ? null : terrain.lights(sample.event().order());
            if (list.isEmpty() && extra == null) continue;
            boolean lightOnly = !drawnOrders.contains(sample.event().order());
            // Fase 4: CPU ceiling of the resolution; the lane is in priority order, so the least important go.
            if (all.size() >= CoverageBudget.MAX_RESOLVED) {
                unresolved += list.size();
                continue;
            }
            Vec3 center = camera.add(sample.relative());
            var sampler = sample.time().timeline();
            double seconds = sample.age() / 20.0;
            boolean hero = sample.kind().hero();
            long base = sample.event().order() << 20;
            int before = all.size();
            for (int index = 0; index < list.size(); index++) {
                Light light = list.get(index);
                Light.State state = light.sample(sampler, sample.opacity(), seconds, sample.seed(), flickerScale);
                if (!state.visible()) continue;
                // 0.10.0: track offsets are in the instance frame (world axes without orientation).
                Vec3 offset = sample.turn(state.x(), state.y(), state.z());
                Vec3 a = scene.point(sample.event(), center, sample.basis(), light.from(), partial);
                if (a == null) continue;
                Vec3 b = a;
                float weight = state.weight();
                if (light.shape() == Light.Shape.SEGMENT) {
                    b = scene.point(sample.event(), center, sample.basis(), light.to(), partial);
                    if (b == null) continue;
                    Beam beam = light.beam();
                    if (beam != null) {
                        // Follows the beam: its track offsets, reveal and weight.
                        Beam.State bs = beam.sample(sampler, sample.opacity());
                        if (!bs.visible()) continue;
                        a = a.add(sample.turn(bs.fromX(), bs.fromY(), bs.fromZ()));
                        b = b.add(sample.turn(bs.toX(), bs.toY(), bs.toZ()));
                        weight *= bs.weight();
                        if (beam.advanced()) {
                            // 0.16.5: the drawn span of the path (retraction to reveal), split into the light's pieces;
                            // piece 0 continues below, the others are extra segment lights with the same settings.
                            int n = BeamFrame.lightPoints(scene, pathMath, sample, center, beam, bs, a, b,
                                Math.max(1, light.pieces()), partial, pathPoints);
                            if (n < 2) continue;
                            for (int j = 1; j < n - 1; j++) {
                                Vec3 pa = new Vec3(pathPoints[j * 3], pathPoints[j * 3 + 1], pathPoints[j * 3 + 2]).add(offset);
                                Vec3 pb = new Vec3(pathPoints[j * 3 + 3], pathPoints[j * 3 + 4], pathPoints[j * 3 + 5]).add(offset);
                                if (weight <= Light.ACTIVE_WEIGHT || light.oriented()) break;
                                requested++;
                                if (lightOnly) fromLightOnly++;
                                Resolved piece = light.projected()
                                    ? new Resolved(light, pa.subtract(camera), pb.subtract(camera), state, weight,
                                        light.projection(sampler, seconds), null, null, null)
                                    : new Resolved(light, pa.subtract(camera), pb.subtract(camera), state, weight);
                                if (light.emission() != null) piece = piece.withEmission(light.emission().sample(sampler));
                                if (light.surfaceResponse()) {
                                    Light.Surface surface = light.surface(sampler);
                                    if (surface.active()) piece = piece.withSurface(surface);
                                }
                                Pick pick = pick(piece, base | (0x40000 + index * 16 + j), LightBudget.tier(light.priority(), hero), camera, frustum);
                                if (pick != null) all.add(pick);
                            }
                            a = new Vec3(pathPoints[0], pathPoints[1], pathPoints[2]);
                            b = new Vec3(pathPoints[3], pathPoints[4], pathPoints[5]);
                        } else b = a.add(b.subtract(a).scale(bs.reveal()));
                    }
                }
                a = a.add(offset);
                b = b.add(offset);
                if (weight <= Light.ACTIVE_WEIGHT) continue;
                requested++;
                if (lightOnly) fromLightOnly++;
                Resolved r;
                if (light.oriented()) {
                    Light.Projection projection = light.projection(sampler, seconds);
                    Basis frame;
                    if (light.shape() == Light.Shape.DISC) {
                        // A disc stays horizontal; the top of its cookie follows the instance's forward.
                        frame = Basis.of(sample.basis().yaw, 90);
                        r = axes(light, a, b, state, weight, projection, frame, null, camera);
                    } else if (light.target() != null) {
                        Vec3 t = scene.point(sample.event(), center, sample.basis(), light.target(), partial);
                        if (t == null) continue;
                        Vec3 d = t.add(offset).subtract(a);
                        if (d.lengthSqr() < 1e-8) continue;
                        frame = Basis.of(Basis.yawTowards(d.x, d.z) + projection.yaw(),
                            Basis.pitchTowards(d.x, d.y, d.z) + projection.pitch());
                        r = axes(light, a, b, state, weight, projection, frame, null, camera);
                    } else {
                        frame = Basis.of(projection.yaw(), projection.pitch());
                        r = axes(light, a, b, state, weight, projection, frame, sample, camera);
                    }
                } else if (light.projected()) {
                    // 0.15 fase 2: EMISSIVE or OVERRIDE on a point, segment, disc or ring: strength, detail.
                    r = new Resolved(light, a.subtract(camera), b.subtract(camera), state, weight,
                        light.projection(sampler, seconds), null, null, null);
                } else {
                    r = new Resolved(light, a.subtract(camera), b.subtract(camera), state, weight);
                }
                if (light.emission() != null) r = r.withEmission(light.emission().sample(sampler));
                if (light.surfaceResponse()) {
                    Light.Surface surface = light.surface(sampler);
                    if (surface.active()) r = r.withSurface(surface);
                }
                Pick pick = pick(r, base | index, LightBudget.tier(light.priority(), hero), camera, frustum);
                if (pick != null) all.add(pick);
            }
            if (extra != null) {
                requested += extra.size();
                for (int j = 0; j < extra.size(); j++) {
                    Pick pick = pick(extra.get(j), base | (0x80000 + j), hero ? 2 : 1, camera, frustum);
                    if (pick != null) all.add(pick);
                }
            }
            if (all.size() == before) continue;
            if (hero) heroNeeds = true; else normalNeeds = true;
        }
        int n = all.size(), max = plan.limits().lights();
        int[] tiers = new int[n];
        float[] scores = new float[n];
        boolean[] was = new boolean[n], wasAdmitted = new boolean[n];
        long[] cells = new long[n];
        for (int i = 0; i < n; i++) {
            Pick p = all.get(i);
            tiers[i] = p.tier(); scores[i] = p.score(); was[i] = keptBefore.contains(p.key());
            wasAdmitted[i] = admittedBefore.contains(p.key());
            cells[i] = p.cell();
        }
        // Fase 4: the cap keeps the most important lights spread over world cells (fase 3 without coverage).
        boolean[] keep = coverage ? CoverageBudget.select(n, tiers, scores, was, cells, max)
            : LightBudget.select(n, tiers, scores, was, max);
        keptByCap = Math.min(n, max);
        // Fase 4: density admission over the cap, only where the tiled pass bounds the per-pixel cost.
        java.util.Set<Long> admittedKeys = new java.util.HashSet<>();
        density = CoverageBudget.tileLights(max);
        if (coverage && !relief && n > max && max > 0 && viewProjValid && tilesAllowed) {
            int[][] rects = new int[n][];
            for (int i = 0; i < n; i++) rects[i] = all.get(i).rect();
            boolean[] before = keep.clone();
            int[] streak = new int[n];
            for (int i = 0; i < n; i++) streak[i] = streaks.getOrDefault(all.get(i).key(), 0);
            addedByDensity = CoverageBudget.admit(n, keep, tiers, scores, wasAdmitted, rects, density, ROWS, densityTiles,
                streak, CoverageBudget.SETTLE);
            java.util.Map<Long, Integer> next = new java.util.HashMap<>();
            for (int i = 0; i < n; i++) if (streak[i] > 0 && !keep[i]) next.put(all.get(i).key(), streak[i]);
            streaks = next;
            if (keptByCap + addedByDensity < LightBudget.TILED_FROM) {
                // Below the tiled pass every pixel would loop over every light: no admission.
                keep = before;
                addedByDensity = 0;
            } else for (int i = 0; i < n; i++) if (keep[i] && !before[i]) admittedKeys.add(all.get(i).key());
        }
        admittedBefore = admittedKeys;
        // Spatial spread of the frame (F7, tests), also without coverage (fase 3 comparison).
        cellsAll = CoverageBudget.cells(cells, null);
        cellsKept = CoverageBudget.cells(cells, keep);
        List<Pick> kept = new ArrayList<>(Math.min(n, ROWS));
        List<Resolved> out = new ArrayList<>(Math.min(n, ROWS));
        java.util.Set<Long> keys = new java.util.HashSet<>();
        for (int i = 0; i < n; i++) if (keep[i] && kept.size() < ROWS) {
            kept.add(all.get(i));
            out.add(all.get(i).r());
            keys.add(all.get(i).key());
        }
        // Fase 4 (stability): lights that entered the kept set this frame.
        churn = 0;
        for (Long key : keys) if (!keptBefore.contains(key)) churn++;
        keptBefore = keys;
        picks = kept;
        lights = out;
        cookieCap = plan.limits().cookies();
        lightsCap = max;
    }

    /**
     * Fase 3: culling and selection data of one light. Null (and counted) when out of view or under the fog, or when it
     * lights nothing visible.
     */
    private Pick pick(Resolved r, long key, int tier, Vec3 camera, net.minecraft.client.renderer.culling.Frustum frustum) {
        double[] sphere = bounds(r);
        if (!visible(sphere, camera, frustum)) {
            culled++;
            return null;
        }
        Light.State s = r.state();
        int c = s.color();
        float channel = Math.max(BeamFrame.red(c), Math.max(BeamFrame.green(c), BeamFrame.blue(c)));
        Light light = r.light();
        float gain;
        if (light.blend() == Light.Blend.OVERRIDE) gain = (r.projection() == null ? 1 : r.projection().strength()) * r.weight();
        else gain = s.intensity() * r.weight() * channel;
        if (light.gradientStops() > 0) gain = Math.max(gain, s.intensity() * r.weight());
        if (gain < LightBudget.INVISIBLE) {
            dark++;
            return null;
        }
        double distance = Math.sqrt(sphere[0] * sphere[0] + sphere[1] * sphere[1] + sphere[2] * sphere[2]);
        // Fase 4: world cell of the light (fixed in the world: the camera moving does not reshuffle it) and its tiles.
        long cell = CoverageBudget.cell(sphere[0] + camera.x, sphere[1] + camera.y, sphere[2] + camera.z);
        int[] rect = null;
        if (viewProjValid && LightBudget.tiles(VIEW_PROJ, sphere[0], sphere[1], sphere[2], sphere[3], tileRect)) rect = tileRect.clone();
        return new Pick(r, key, tier, LightBudget.score(gain, sphere[3], distance), sphere[0], sphere[1], sphere[2], sphere[3],
            cell, rect);
    }

    /** World axes of an oriented light; {@code sample} non-null turns a local frame by the instance frame. */
    private static Resolved axes(Light light, Vec3 a, Vec3 b, Light.State state, float weight, Light.Projection p,
                                 Basis frame, StageScene.Sample sample, Vec3 camera) {
        Vec3 f = new Vec3(frame.fx, frame.fy, frame.fz), u = new Vec3(frame.ux, frame.uy, frame.uz);
        Vec3 right = new Vec3(-frame.lx, -frame.ly, -frame.lz);
        if (sample != null) {
            f = sample.turn(f.x, f.y, f.z);
            u = sample.turn(u.x, u.y, u.z);
            right = sample.turn(right.x, right.y, right.z);
        }
        double roll = Math.toRadians(p.roll());
        if (roll != 0) {
            double c = Math.cos(roll), s = Math.sin(roll);
            Vec3 r2 = right.scale(c).add(u.scale(s));
            u = u.scale(c).subtract(right.scale(s));
            right = r2;
        }
        return new Resolved(light, a.subtract(camera), b.subtract(camera), state, weight, p, f, right, u);
    }

    /**
     * Conservative culling of one light (0.15.0): its bounding sphere must touch the camera frustum and come closer
     * than the distance where the game fog hides everything. A light whose sphere is out of view lights no visible
     * surface.
     */
    private boolean visible(double[] sphere, Vec3 camera, net.minecraft.client.renderer.culling.Frustum frustum) {
        Vec3 c = new Vec3(sphere[0], sphere[1], sphere[2]);
        double radius = sphere[3];
        double distance = c.length() - radius;
        // Cylindrical fog distance is at least the euclidean one over sqrt(2).
        if (distance > 0 && (fogCylinder ? distance / Math.sqrt(2) : distance) > fogEnd) return false;
        if (distance <= 0) return true;
        // Stabilization: an exact sphere test against this frame's camera planes. The bounding cube of the sphere
        // against the vanilla frustum kept large projectors just behind the camera (each plane is satisfied by some
        // corner of the cube); the vanilla test remains the fallback when this frame's matrices did not arrive.
        if (cullWithViewProj) return LightBudget.sphereVisible(VIEW_PROJ, c.x, c.y, c.z, radius + CULL_SLACK);
        if (frustum == null) return true;
        Vec3 w = c.add(camera);
        return frustum.isVisible(new AABB(w.x - radius, w.y - radius, w.z - radius, w.x + radius, w.y + radius, w.z + radius));
    }

    /**
     * Bounding sphere of a light relative to the camera (x, y, z, radius): everything it can light is inside, so the
     * culling, the screen tiles and the shader agree.
     */
    private static double[] bounds(Resolved r) {
        Light.State s = r.state();
        Vec3 c;
        double radius;
        switch (r.light().shape()) {
            case SEGMENT -> {
                c = r.a().add(r.b()).scale(.5);
                radius = s.radius() + r.a().distanceTo(r.b()) * .5;
            }
            case DISC, RING -> {
                c = r.a();
                radius = s.radius() + s.width() + s.height();
            }
            case PROJECTOR -> {
                Light.Projection p = r.projection();
                c = r.a().add(r.dir().scale(s.radius() * .5));
                radius = Math.sqrt(s.radius() * s.radius() * .25 + p.sizeX() * p.sizeX() * .25 + p.sizeY() * p.sizeY() * .25);
            }
            default -> {
                c = r.a();
                radius = s.radius();
            }
        }
        return new double[] {c.x, c.y, c.z, radius};
    }

    /** Lights kept this frame (F7). */
    List<Resolved> lights() { return lights; }

    /** Pays for this frame's pass from the right pool. */
    EnginePasses.Pool pay(dev.calamidade_awakening.api.PassBudget budget) {
        if (lights.isEmpty()) return EnginePasses.Pool.NONE;
        // Fase 4: under coverage first the lights pass is the engine's, outside the addon budgets (its cost is bounded by
        // its own caps); without it, the pools of 0.9.
        return coverage ? EnginePasses.Pool.ENGINE : EnginePasses.pay(budget, heroNeeds, normalNeeds);
    }

    /**
     * Fase 4 counters of the frame (F7, tests): lights from light-only instances, lights not resolved (CPU ceiling),
     * kept by the cap, added by density, cookies added by density, density per tile, world cells of the candidates and
     * of the kept lights, coverage and relief flags, lights that entered the kept set this frame.
     */
    int[] coverageCounters() {
        return new int[] {fromLightOnly, unresolved, keptByCap, addedByDensity, cookiesByDensity, density, cellsAll, cellsKept,
            coverage ? 1 : 0, relief ? 1 : 0, churn};
    }

    /** F7 details of the frame (also when the pass was not paid for). */
    void report(boolean drawn) {
        int kept = Math.min(lights.size(), ROWS);
        PerfOverlay.lightDetail(requested, culled, Math.max(0, requested - culled - dark - kept), drawn ? textured : 0,
            drawn ? fallbacks : 0, cookieCap, cookies.counts(), cookies.bytes(), drawn ? large : 0);
        int[] a = cookies.adaptive();
        PerfOverlay.lightBudget(new int[] {dark, drawn ? cookieRequests : 0, drawn ? overBudget : 0, drawn ? notReady : 0,
            drawn ? blendsDropped : 0, drawn ? tiled : 0, drawn ? tileAvg10 : 0, drawn ? tileMax : 0, drawn ? tileCookieMax : 0,
            a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10], a[11], a[12], lightsCap, cookieCap,
            drawn ? criticalCookies : 0, drawn ? criticalSampled : 0});
    }

    /** Uploads the lights and queues the pass. Call only when the pass was paid for, before the effect passes. */
    void queue(FxApi.Frame frame) {
        int count = Math.min(lights.size(), ROWS);
        textured = fallbacks = large = 0;
        cookieRequests = overBudget = notReady = blendsDropped = criticalCookies = criticalSampled = 0;
        // Fase 3: cookie budget by priority and contribution, with hysteresis (cookies sampled in the last frame stay).
        boolean[] sampleOk = new boolean[count];
        {
            int m = 0;
            int[] idx = new int[count];
            for (int i = 0; i < count; i++) if (lights.get(i).light().cookie() != null) idx[m++] = i;
            int[] tiers = new int[m];
            float[] scores = new float[m];
            boolean[] was = new boolean[m], wasAdmitted = new boolean[m];
            long[] cells = new long[m];
            int[][] rects = new int[m][];
            for (int j = 0; j < m; j++) {
                Pick p = picks.get(idx[j]);
                tiers[j] = p.tier(); was[j] = texturedBefore.contains(p.key());
                wasAdmitted[j] = cookieAdmittedBefore.contains(p.key());
                // Fase 4: a light whose fallback is NONE disappears without its image: it goes first within its tier.
                scores[j] = p.score() * (coverage && lights.get(idx[j]).light().cookie().fallback() == Light.Cookie.Fallback.NONE ? 2 : 1);
                cells[j] = p.cell();
                rects[j] = p.rect();
            }
            boolean[] ok = coverage ? CoverageBudget.select(m, tiers, scores, was, cells, cookieCap)
                : LightBudget.select(m, tiers, scores, was, cookieCap);
            cookiesByDensity = 0;
            java.util.Set<Long> admitted = new java.util.HashSet<>();
            if (coverage && !relief && m > cookieCap && count >= LightBudget.TILED_FROM && viewProjValid && tilesAllowed) {
                // Fase 4: cookies over the budget keep their image where the tile still has room (the shape survives).
                boolean[] before = ok.clone();
                int[] streak = new int[m];
                for (int j = 0; j < m; j++) streak[j] = cookieStreaks.getOrDefault(picks.get(idx[j]).key(), 0);
                cookiesByDensity = CoverageBudget.admit(m, ok, tiers, scores, wasAdmitted, rects,
                    CoverageBudget.tileCookies(cookieCap), m, densityTiles, streak, CoverageBudget.SETTLE);
                java.util.Map<Long, Integer> next = new java.util.HashMap<>();
                for (int j = 0; j < m; j++) if (streak[j] > 0 && !ok[j]) next.put(picks.get(idx[j]).key(), streak[j]);
                cookieStreaks = next;
                for (int j = 0; j < m; j++) if (ok[j] && !before[j]) admitted.add(picks.get(idx[j]).key());
            }
            cookieAdmittedBefore = admitted;
            java.util.Set<Long> keys = new java.util.HashSet<>();
            for (int j = 0; j < m; j++) if (ok[j]) {
                sampleOk[idx[j]] = true;
                keys.add(picks.get(idx[j]).key());
            }
            texturedBefore = keys;
            cookieRequests = m;
        }
        boolean tiles = count >= LightBudget.TILED_FROM && viewProjValid && tilesAllowed;
        tileStats(count, sampleOk, tiles);
        // Fase 4: AUTO relief reads one sheet frame for NORMAL and DECORATIVE cookies before any profile change.
        boolean dropBlend = tileCookieMax > LightBudget.PIXEL_PRESSURE || relief;
        var window = Minecraft.getInstance().getWindow();
        int screenH = Math.max(1, window.getHeight());
        double fov = Math.toDegrees(2 * Math.atan(1 / projY));
        int k = 0;
        for (int i = 0; i < count; i++) {
            Resolved r = lights.get(i);
            Pick pick = picks.get(i);
            Light light = r.light();
            Light.State s = r.state();
            boolean override = light.blend() == Light.Blend.OVERRIDE;
            // OVERRIDE: the color carries the intensity only; the instance weight goes into the strength (coverage).
            float gain = override ? s.intensity() : s.intensity() * r.weight();
            int shape = light.shape().ordinal();
            int flags = 0;
            float cr = BeamFrame.red(s.color()), cg = BeamFrame.green(s.color()), cb = BeamFrame.blue(s.color());
            Light.Cookie cookie = light.cookie();
            LightCookies.Entry entry = null;
            if (cookie != null) {
                // Fase 3: the side this light needs on the screen (sheet frames share the image side).
                double dist = Math.sqrt(pick.cx() * pick.cx() + pick.cy() * pick.cy() + pick.cz() * pick.cz());
                int demand = LightBudget.demand(LightBudget.footprint(pick.radius(), dist, screenH, fov), cookie.columns(),
                    cookie.rows(), pick.tier());
                entry = cookies.get(cookie.texture(), cookie.resolution().side, demand, pick.tier());
                boolean budget = sampleOk[i];
                if (!budget) overBudget++;
                else if (!entry.ready()) notReady++;
                if (pick.tier() == 3) criticalCookies++;
                if (entry.ready() && budget) {
                    flags |= 1;
                    textured++;
                    if (pick.tier() == 3) criticalSampled++;
                } else if (entry.status() == LightCookies.Status.PENDING && budget) {
                    // First load: nothing yet (it shows within a few frames), instead of a fallback that pops.
                    gain = 0;
                } else if (cookie.fallback() == Light.Cookie.Fallback.NONE) {
                    gain = 0;
                    fallbacks++;
                } else {
                    // AVERAGE: the light without its image, with the image's average coverage (0.5 if it never loaded).
                    if (cookie.mode() == Light.Cookie.Mode.COLOR) { cr *= entry.avgR; cg *= entry.avgG; cb *= entry.avgB; }
                    else gain *= entry.avgLuma;
                    fallbacks++;
                }
                if (cookie.mode() == Light.Cookie.Mode.COLOR) flags |= 2;
                if (cookie.wrap() == Light.Cookie.Wrap.REPEAT) flags |= 4;
                flags |= 8;    // has a cookie: square aperture for a spot, even on the fallback
                // Só a luz que pediu alta resolução usa a versão grande (uma luz STANDARD do mesmo PNG fica no 512).
                if ((flags & 1) != 0 && cookie.resolution().side > 512 && entry.isLarge()) flags |= 16;
                flags |= cookie.filter().ordinal() << 5;
            }
            int stops = light.gradientStops();
            // Bits: 0-2 shape, 3-4 curve, 5-7 blend, 8-14 cookie flags, 15-17 gradient stops (all exact in a float).
            Emission em = light.emission();
            // 0.16.1: bit 18 = emission (texels 13..16).
            int code = shape | light.attenuation().ordinal() << 3 | light.blend().ordinal() << 5 | flags << 8 | stops << 15
                | (em != null ? 1 << 18 : 0) | (r.surface() != null ? 1 << 19 : 0);
            // t0, t1, t2: same layout as 0.9 for the conventional shapes.
            k = put(k, (float) r.a().x, (float) r.a().y, (float) r.a().z, s.radius());
            Vec3 second = r.dir() != null && light.shape() != Light.Shape.DISC ? r.dir() : r.b();
            k = put(k, (float) second.x, (float) second.y, (float) second.z, s.falloff());
            float sr = cr * gain, sg = cg * gain, sb = cb * gain;
            int[] g = stops > 0 ? light.distanceGradient() : null;
            if (g != null) { sr *= BeamFrame.red(g[0]); sg *= BeamFrame.green(g[0]); sb *= BeamFrame.blue(g[0]); }
            k = put(k, sr, sg, sb, code);
            Light.Projection p = r.projection();
            float tanHalf = p == null ? 0 : (float) Math.tan(Math.toRadians(Math.clamp(p.angle(), 1, 170) * .5));
            k = put(k, s.width(), s.height(), tanHalf, p == null ? 0 : p.softness());
            if (p == null && stops == 0 && em == null && r.surface() == null) {
                // Conventional light: the shader reads only t0..t3; the rest of the row stays as it was.
                k += (TEXELS - 4) * 4;
                continue;
            }
            Vec3 right = r.right() == null ? Vec3.ZERO : r.right(), up = r.up() == null ? Vec3.ZERO : r.up();
            k = put(k, (float) right.x, (float) right.y, (float) right.z, p == null ? 0 : p.sizeX() * .5f);
            k = put(k, (float) up.x, (float) up.y, (float) up.z, p == null ? 0 : p.sizeY() * .5f);
            float scale = p == null ? 1 : p.scale(), rot = p == null ? 0 : (float) Math.toRadians(p.rotation());
            k = put(k, (float) Math.cos(rot) * scale, (float) Math.sin(rot) * scale, p == null ? 0 : p.u(), p == null ? 0 : p.v());
            float mix = 0, maxLod = 0;
            if ((flags & 1) != 0) {
                float f = Math.max(0, p.frame());
                int f0 = (int) Math.floor(f);
                mix = f - f0;
                // Fase 3: many cookies on the same tile: NORMAL and DECORATIVE cookies read one frame (half the samples).
                if (dropBlend && pick.tier() < 2 && mix > 0) {
                    mix = Math.round(mix);
                    f0 += (int) mix;
                    mix = 0;
                    blendsDropped++;
                }
                int f1 = cookie.play() == Light.Cookie.Play.LOOP ? (f0 + 1) % cookie.frames() : Math.min(f0 + 1, cookie.frames() - 1);
                LightCookies.Version v = (flags & 16) != 0 ? entry.best() : entry.std;
                CookieAtlas.frameRect(v.cell, v.width, v.height, cookie.columns(), cookie.rows(), f0, rect);
                k = put(k, rect[0], rect[1], rect[2], rect[3]);
                CookieAtlas.frameRect(v.cell, v.width, v.height, cookie.columns(), cookie.rows(), f1, rect);
                k = put(k, rect[0], rect[1], rect[2], rect[3]);
                maxLod = CookieAtlas.maxLod((float) v.width / cookie.columns(), (float) v.height / cookie.rows());
                if (v != entry.std) large++;
            } else {
                k = put(k, 0, 0, 0, 0);
                k = put(k, 0, 0, 0, 0);
            }
            for (int j = 1; j < 4; j++) {
                float w = j == 1 ? mix : j == 2 ? maxLod : cookie == null ? 0 : cookie.sharpness();
                if (g != null && j < g.length) k = put(k, cr * gain * BeamFrame.red(g[j]), cg * gain * BeamFrame.green(g[j]),
                    cb * gain * BeamFrame.blue(g[j]), w);
                else k = put(k, 0, 0, 0, w);
            }
            // t12: blend strength (OVERRIDE: times the instance weight), surface detail, mask contrast, lod bias.
            float strength = p == null ? 1 : p.strength();
            k = put(k, override ? strength * r.weight() : strength, p == null ? 0 : p.detail(), p == null ? 1 : p.contrast(),
                cookie == null ? 0 : cookie.lodBias());
            // 0.16.4 t17: source radius, highlight, highlight sharpness (only read with code bit 19).
            Light.Surface sf = r.surface();
            if (em == null) {
                k += 4 * 4;
                k = sf == null ? k + 4 : put(k, sf.sourceRadius(), sf.highlight(), sf.sharpness(), 0);
                continue;
            }
            // 0.16.1 t13..t16: core × intensity, core width; inner halo, spread; outer halo, white-hot; body, codes.
            Emission.State es = r.emission() != null ? r.emission() : em.sample(null);
            float eg = gain * es.gain();
            Emission.linear(em.coreColor(), lin);
            k = put(k, lin[0] * es.coreIntensity() * eg, lin[1] * es.coreIntensity() * eg, lin[2] * es.coreIntensity() * eg, es.coreWidth());
            Emission.linear(em.haloInner(), lin);
            k = put(k, lin[0] * es.haloIntensity() * eg, lin[1] * es.haloIntensity() * eg, lin[2] * es.haloIntensity() * eg, es.haloSpread());
            Emission.linear(em.haloOuter(), lin);
            k = put(k, lin[0] * es.haloIntensity() * eg, lin[1] * es.haloIntensity() * eg, lin[2] * es.haloIntensity() * eg, es.whiteHot());
            k = put(k, es.body() * es.gain(), 0, EmissionMath.codes(em, 0), 0);
            k = sf == null ? k + 4 : put(k, sf.sourceRadius(), sf.highlight(), sf.sharpness(), 0);
        }
        int id = texture.upload(data, count);
        int tileId = tileTexture.upload(masks, tiles ? LightBudget.TILES : 0);
        // The pixel finds its tile with the same matrix the spheres were projected with (copied: the pass runs later).
        float[] tileMatrix = VIEW_PROJ.clone();
        float tileOn = tiles ? 1 : 0;
        int atlas = cookies.texture(), largeAtlas = cookies.largeTexture();
        float start = fogStart, end = fogEnd, cylinder = fogCylinder ? 1 : 0;
        frame.pass(PROGRAM, u -> {
            u.glTexture("CaLightData", id);
            // Without the atlas the cookie sampler gets the data texture: it is never read then (no cookie flag set).
            u.glTexture("CaCookieAtlas", atlas != 0 ? atlas : id);
            u.f4("CaLightInfo", count, start, end, cylinder);
            // 0.15 fase 2: the large atlas only exists while a high-resolution cookie is resident.
            u.glTexture("CaCookieLarge", largeAtlas != 0 ? largeAtlas : atlas != 0 ? atlas : id);
            u.f4("CaCookieInfo", CookieAtlas.SIDE, atlas != 0 ? 1 : 0, largeAtlas != 0 ? 1 : 0, 0);
            // Fase 3: screen tiles (masks of the lights per tile); off below TILED_FROM lights or without the matrices.
            u.glTexture("CaLightTiles", tileId);
            u.f4("CaTileInfo", LightBudget.TILES_X, LightBudget.TILES_Y, tileOn, 0);
            float[] m = tileMatrix;
            u.f4("CaTileM0", m[0], m[1], m[2], m[3]);
            u.f4("CaTileM1", m[4], m[5], m[6], m[7]);
            u.f4("CaTileM2", m[8], m[9], m[10], m[11]);
            u.f4("CaTileM3", m[12], m[13], m[14], m[15]);
        });
    }

    /**
     * Fase 3: bit masks of the lights per screen tile and their statistics (F7: average and max lights per tile, max
     * sampled cookies per tile). A sphere the tiles find off screen is marked everywhere (the frustum kept it: never
     * lose a light to a matrix mismatch).
     */
    private void tileStats(int count, boolean[] sampled, boolean on) {
        java.util.Arrays.fill(tileLights, 0);
        java.util.Arrays.fill(tileCookies, 0);
        tiled = on ? 1 : 0;
        if (on) java.util.Arrays.fill(masks, 0);
        for (int i = 0; i < count; i++) {
            Pick p = picks.get(i);
            if (p.rect() != null) System.arraycopy(p.rect(), 0, tileRect, 0, 4);
            else if (!viewProjValid || !LightBudget.tiles(VIEW_PROJ, p.cx(), p.cy(), p.cz(), p.radius(), tileRect)) {
                tileRect[0] = 0; tileRect[1] = 0; tileRect[2] = LightBudget.TILES_X - 1; tileRect[3] = LightBudget.TILES_Y - 1;
            }
            if (on) LightBudget.mark(masks, tileRect, i);
            for (int ty = tileRect[1]; ty <= tileRect[3]; ty++) for (int tx = tileRect[0]; tx <= tileRect[2]; tx++) {
                int t = ty * LightBudget.TILES_X + tx;
                tileLights[t]++;
                if (sampled[i]) tileCookies[t]++;
            }
        }
        long sum = 0;
        tileMax = tileCookieMax = 0;
        for (int t = 0; t < LightBudget.TILES; t++) {
            sum += tileLights[t];
            tileMax = Math.max(tileMax, tileLights[t]);
            tileCookieMax = Math.max(tileCookieMax, tileCookies[t]);
        }
        tileAvg10 = (int) (sum * 10 / LightBudget.TILES);
    }

    private int put(int k, float x, float y, float z, float w) {
        data[k] = x; data[k + 1] = y; data[k + 2] = z; data[k + 3] = w;
        return k + 4;
    }

    void releaseData() {
        texture.release();
        tileTexture.release();
    }
}
