package dev.calamidade_awakening.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.calamidade_awakening.api.CelestialMath;
import dev.calamidade_awakening.api.SkyMath;
import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Sky;
import dev.calamidade_awakening.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Celestial overrides of the current frame (0.16.1, {@link Celestial}). Resolves, once per frame and only when some
 * source has an override, the layered shares of the sun and the moon ({@link CelestialMath#resolve}), then acts at the
 * two vanilla celestial draws of {@code LevelRenderer.renderSky} through {@code LevelRendererCelestialMixin}: the
 * vanilla quad is drawn with its alpha scaled by the vanilla share (or not at all), and each replacement is drawn
 * right after it with the same camera matrices and the engine's {@code celestial} core shader. Nothing is subtracted
 * later and nothing covers the sky.
 *
 * <p>Who draws, per frame:
 * <ul>
 * <li><b>Stage</b> (normal case): the mixin ran this frame; the sky pass subtracts nothing.</li>
 * <li><b>Engine sky</b>: the dimension's {@code ProfileSkyEffects} replaced the vanilla sky (profile
 * {@code vanillaSky(false)}): replacements are drawn at {@code AFTER_SKY}, before the backgrounds.</li>
 * <li><b>Degraded</b>: the vanilla path would have drawn the bodies but the mixin did not run (another mod overwrote
 * {@code renderSky}): replacements at {@code AFTER_SKY} and hiding through the old sky-pass subtraction.</li>
 * <li><b>Foreign</b>: another renderer owns the sky (dimension effects overriding {@code renderSky}, a non-NORMAL sky)
 * or the sky is blocked (blindness, darkness, lava, powder snow, fog): nothing is drawn.</li>
 * </ul>
 */
final class CelestialFrame {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    /** One override resolved at one moment: its state, its emission state (or null) and seconds for spin and sheets. */
    record Source(Celestial celestial, Celestial.State state, Emission.State emission, double seconds,
                  Celestial.Solid.State solid) {
        Source(Celestial celestial, Celestial.State state, Emission.State emission, double seconds) {
            this(celestial, state, emission, seconds, null);
        }
    }

    /**
     * A drawn replacement placed among the sky objects (0.16.2): body (0 sun, 1 moon) and its slot in this frame's
     * drawn list. {@link SkyObjectsFrame} orders it with the stars, nebulae and images and calls {@link #drawSlot}.
     */
    record Slot(int body, int slot) {}

    /** Which replacements a draw call covers (0.16.2). */
    private static final int ONLY_STAGE = -1;

    static final int SUN = 0, MOON = 1;
    /** Counter indices of {@link #counters()}. */
    static final int HOOK_SUN = 0, HOOK_MOON = 1, VANILLA_FULL = 2, VANILLA_PARTIAL = 3, VANILLA_SKIPPED = 4,
        REPLACED = 5, FALLBACK = 6, REDRAWN = 7, MISSING = 8, RESOLVES = 9, DEGRADED = 10, ORDERED = 11;

    private final StageScene scene;
    private final WorldEventsClient world;
    private final SkyProfilesClient profiles;
    private final ArrayList<CelestialMath.Candidate<Source>> all = new ArrayList<>(), sun = new ArrayList<>(),
        moon = new ArrayList<>();
    @SuppressWarnings("unchecked")
    private final CelestialMath.Result<Source>[] results = new CelestialMath.Result[2];
    private static final CelestialMath.Result<Source> UNTOUCHED = new CelestialMath.Result<>(List.of(), 1, 0);
    private final long[] counters = new long[12];
    private final Map<String, Boolean> available = new HashMap<>();
    /** Directions (world axes) of the drawn replacements: [body][slot] = x, y, z. */
    private final double[][] directions = new double[2][3 * Celestial.MAX_DRAWN];
    private final float[] cell = new float[9];
    private final float[] linear = new float[3], across = new float[8];
    private final Matrix4f view = new Matrix4f(), projection = new Matrix4f(), model = new Matrix4f();
    private ShaderInstance shader;
    private VertexBuffer quad;
    /** 0.16.9: one data row per solid replacement draw (uploaded just before it) and the frame's counter. */
    private final DataTexture solidData = new DataTexture(dev.calamidade_awakening.api.CelestialSolidMath.TEXELS, 1);
    private final float[] solidRow = new float[dev.calamidade_awakening.api.CelestialSolidMath.FLOATS];
    private int solidId, solidsDrawn, solidsCounting;
    private long solidFrame = -1;
    /** World right and up vectors of the last {@link #frame} (unscaled), for the solid billboard frame. */
    private final double[] lastRight = new double[3], lastUp = new double[3];
    private boolean computed, any;
    private long frame, stageFrame = -1;
    private double timeOfDay = Double.NaN;
    /** From the sky layers of the previous frame (SkyFrame): how much they hide the vanilla body, and the replacement. */
    private final float[] layerHide = new float[2], layerCover = new float[2];
    /** Static view of the last resolution for the sky layers anchored on the sun and moon (same thread). */
    private static CelestialFrame current;

    CelestialFrame(StageScene scene, WorldEventsClient world, SkyProfilesClient profiles) {
        this.scene = scene;
        this.world = world;
        this.profiles = profiles;
        results[SUN] = results[MOON] = UNTOUCHED;
        current = this;
    }

    void shader(ShaderInstance value) { shader = value; }

    /** Start of a frame: the overrides are resolved again on first use. */
    void invalidate() {
        computed = false;
        frame++;
    }

    /** Sky layers of the last frame that hide the vanilla body (index 0 sun, 1 moon) and those that cover a replacement. */
    void layers(float hideSun, float hideMoon, float coverSun, float coverMoon) {
        layerHide[SUN] = hideSun; layerHide[MOON] = hideMoon;
        layerCover[SUN] = coverSun; layerCover[MOON] = coverMoon;
    }

    /** Resolves the frame's overrides on first use (no work and no allocation without any source override). */
    void resolve() {
        if (computed) return;
        computed = true;
        Minecraft mc = Minecraft.getInstance();
        all.clear();
        results[SUN] = results[MOON] = UNTOUCHED;
        any = false;
        if (mc.level == null) return;
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        scene.celestials(camera, partial, all);
        world.celestials(mc.level, partial, all);
        profiles.celestials(mc.level, partial, all);
        if (all.isEmpty()) return;
        any = true;
        counters[RESOLVES]++;
        sun.clear();
        moon.clear();
        for (var c : all) {
            var cand = c;
            // A missing texture falls back to the vanilla body (documented), never to the missing-texture checkerboard.
            if (c.mode() == Celestial.Mode.REPLACE && !available(c.value().celestial().texture()))
                cand = new CelestialMath.Candidate<>(c.value(), Celestial.Mode.VANILLA, c.weight(), c.priority(), c.rank(), c.order());
            (c.value().celestial().body() == Celestial.Body.SUN ? sun : moon).add(cand);
        }
        timeOfDay = mc.level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL
            ? mc.level.getTimeOfDay(partial) : Double.NaN;
        double dayTime = mc.level.getDayTime() + partial;
        for (int b = 0; b < 2; b++) {
            var list = b == SUN ? sun : moon;
            results[b] = list.isEmpty() ? UNTOUCHED : CelestialMath.resolve(list);
            var drawn = results[b].drawn();
            for (int i = 0; i < drawn.size(); i++) {
                Source s = drawn.get(i).value();
                Sky.Direction d = CelestialMath.direction(s.celestial(), s.state(), timeOfDay, dayTime);
                directions[b][i * 3] = d.x(); directions[b][i * 3 + 1] = d.y(); directions[b][i * 3 + 2] = d.z();
            }
        }
    }

    private boolean available(String texture) {
        return available.computeIfAbsent(texture, t -> {
            ResourceLocation rl = ResourceLocation.tryParse(t);
            boolean ok = rl != null && Minecraft.getInstance().getResourceManager().getResource(rl).isPresent();
            if (!ok) {
                counters[MISSING]++;
                LOGGER.warn("Celestial texture {} is missing: the vanilla body is drawn instead", t);
            }
            return ok;
        });
    }

    /** True when some source has an override this frame. */
    boolean active() { resolve(); return any; }

    /** Share of the vanilla body drawn this frame (overrides and hiding sky layers), 0..1. */
    float vanillaShare(int body) {
        resolve();
        return results[body].vanilla() * (1 - Math.clamp(layerHide[body], 0f, 1f));
    }

    /** Share of the vanilla body left by the overrides alone (the sky layers' own hiding not included). */
    float overrideVanilla(int body) { resolve(); return results[body].vanilla(); }

    /** True when the mixin handled this frame's vanilla bodies (the sky pass must not subtract them). */
    boolean handledAtStage() { return stageFrame == frame; }

    // ------------------------------------------------------------------------------- stage (mixin)

    /** {@code renderSky} HEAD: this frame's camera matrices. */
    void begin(Matrix4f modelView, Matrix4f proj) {
        view.set(modelView);
        projection.set(proj);
    }

    /** Alpha factor for the vanilla body about to be drawn (0 skips it). */
    float vanillaAlpha(int body) {
        counters[body == SUN ? HOOK_SUN : HOOK_MOON]++;
        // The vanilla path really reached the celestial draws this frame: the sky pass must not subtract them.
        stageFrame = frame;
        float v = vanillaShare(body);
        counters[v >= 1 - CelestialMath.EPSILON ? VANILLA_FULL : v <= CelestialMath.EPSILON ? VANILLA_SKIPPED : VANILLA_PARTIAL]++;
        return v;
    }

    /** After the vanilla body: its replacements, in the vanilla stage, then the vanilla render state again. */
    void stageReplacements(int body) {
        if (!active() || results[body].drawn().isEmpty()) return;
        float[] color = RenderSystem.getShaderColor();
        float r = color[0], g = color[1], b = color[2], a = color[3];
        int texture = RenderSystem.getShaderTexture(0);
        drawBody(body, view, projection, 1, null, ONLY_STAGE, false);
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShaderColor(r, g, b, a);
        // The vanilla state of renderSky between the sun, the moon and the stars.
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
    }

    // ------------------------------------------------------------------------------- AFTER_SKY

    /**
     * {@code AFTER_SKY}, before the backgrounds: draws the replacements when the mixin did not run this frame but the
     * engine owns the sky (profile without the vanilla sky) or the vanilla path drew the bodies without the mixin
     * (degraded). Nothing when another renderer owns the sky or the sky is blocked.
     */
    void afterSky(Matrix4f modelView, Matrix4f proj) {
        if (handledAtStage() || !active()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.effects().skyType() != DimensionSpecialEffects.SkyType.NORMAL) return;
        var view = mc.gameRenderer.getMainCamera();
        if (BackdropFrame.skyBlocked(mc, view)) return;
        boolean engine = mc.level.effects() instanceof dev.calamidade_awakening.api.v1.client.ProfileSkyEffects own
            && own.replacing(mc.level);
        boolean degraded = !engine && SkyFrame.vanillaDrawn(mc, view.getPosition());
        if (!engine && !degraded) return;
        if (degraded) counters[DEGRADED]++;
        this.view.set(modelView);
        projection.set(proj);
        for (int body = 0; body < 2; body++) {
            if (results[body].drawn().isEmpty()) continue;
            counters[FALLBACK]++;
            drawBody(body, this.view, projection, 1, null, ONLY_STAGE, false);
        }
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
    }

    /** True when this frame's sky pass must hide the vanilla bodies by subtraction (degraded path only). */
    boolean needsSubtraction() {
        return !handledAtStage();
    }

    /** Draws the body's replacements again over backgrounds that redraw the vanilla bodies, scaled by their coverage. */
    void redraw(int body, Matrix4f modelView, Matrix4f proj, java.util.function.ToDoubleFunction<double[]> coverage) {
        if (!active() || results[body].drawn().isEmpty()) return;
        counters[REDRAWN]++;
        drawBody(body, modelView, proj, 1, coverage, ONLY_STAGE, false);
    }

    // ------------------------------------------------------------------------------- among the sky objects (0.16.2)

    /**
     * True when this replacement is drawn among the sky objects ({@link SkyObjectsFrame}, {@code AFTER_SKY}) instead of
     * at the vanilla stage: it has a draw order (a surface, or an explicit order) and custom skies are on (the sky
     * objects are not drawn without them; the stage then draws it, under the vanilla stars, as in 0.16.1).
     */
    static boolean ordered(Celestial c) {
        return !c.atStage() && ClientConfig.customSkies();
    }

    /** Adds this frame's ordered replacements to {@code out} as sky-object slots with their draw order. */
    void slots(java.util.function.BiConsumer<Slot, Integer> out) {
        if (!active()) return;
        for (int b = 0; b < 2; b++) {
            var drawn = results[b].drawn();
            for (int i = 0; i < drawn.size(); i++) {
                Celestial c = drawn.get(i).value().celestial();
                if (ordered(c)) out.accept(new Slot(b, i), c.order());
            }
        }
    }

    /**
     * Draws one ordered replacement among the sky objects: on the screen (the render state of {@link SkyObjectsFrame})
     * or into its coverage layer ({@code toLayer}); {@code visibility} hides it under backgrounds that cover the bodies.
     */
    void drawSlot(Slot slot, Matrix4f modelView, Matrix4f proj, boolean toLayer,
                  java.util.function.ToDoubleFunction<double[]> visibility) {
        if (!active() || slot.slot() >= results[slot.body()].drawn().size()) return;
        if (!toLayer) counters[ORDERED]++;
        drawBody(slot.body(), modelView, proj, 1, visibility, slot.slot(), toLayer);
        RenderSystem.depthMask(false);
    }

    // ------------------------------------------------------------------------------- drawing

    private void drawBody(int body, Matrix4f modelView, Matrix4f proj, float scale,
                          java.util.function.ToDoubleFunction<double[]> coverage, int only, boolean toLayer) {
        if (shader == null) return;
        Minecraft mc = Minecraft.getInstance();
        prepare();
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        float rain = mc.level == null ? 0 : mc.level.getRainLevel(partial);
        float cover = 1 - Math.clamp(layerCover[body], 0f, 1f);
        boolean motion = ClientConfig.motionEffects();
        int moonPhase = mc.level == null ? 0 : mc.level.getMoonPhase();
        var drawn = results[body].drawn();
        RenderSystem.enableBlend();
        if (toLayer) RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        else RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        RenderSystem.depthMask(false);
        for (int i = 0; i < drawn.size(); i++) {
            Source s = drawn.get(i).value();
            Celestial c = s.celestial();
            if (only == ONLY_STAGE ? ordered(c) : i != only) continue;
            Celestial.State st = s.state();
            double dx = directions[body][i * 3], dy = directions[body][i * 3 + 1], dz = directions[body][i * 3 + 2];
            float alpha = drawn.get(i).share() * st.opacity() * (1 - rain * c.weather()) * cover * scale;
            if (coverage != null) alpha *= (float) coverage.applyAsDouble(new double[] {dx, dy, dz});
            if (alpha <= CelestialMath.EPSILON || st.size() <= 0) continue;
            var texture = mc.getTextureManager().getTexture(ResourceLocation.parse(c.texture()));
            // Nearest by default (vanilla pixel art); SMOOTH for painted textures.
            texture.setFilter(c.smooth(), false);
            RenderSystem.setShaderTexture(0, texture.getId());
            Emission.State e = s.emission();
            Emission emission = c.emission();
            float spread = e == null ? 0 : e.haloSpread();
            float extent = e == null ? 1 : CelestialMath.extent(c.disc(), spread);
            // 0.16.9: a solid body's quad holds its rings, halo and flares, and pulses with it.
            float pulse = c.solid() == null ? 1 : dev.calamidade_awakening.api.CelestialSolidMath.pulse(c.solid(), motion ? s.seconds() : 0);
            if (c.solid() != null) extent = Math.max(extent, c.disc() * c.solid().extent());
            float half = CelestialMath.halfSize(st.size()) * extent * pulse;
            double roll = Math.toRadians(st.rotation() + (motion ? c.spin() * s.seconds() : 0));
            frame(c, st, body, dx, dy, dz, half, half / c.aspect(), roll, modelView);
            CelestialMath.cell(c, moonPhase, st.frame(), motion ? s.seconds() : 0, cell);
            // 0.16.9: an analytical solid body (light, orientation, level of detail) in this draw's data row.
            boolean solid = c.solid() != null;
            if (solid) solidRow(c, s, dx, dy, dz, CelestialMath.halfSize(st.size()) * c.disc() * pulse, proj, motion, moonPhase, toLayer);
            if (solidId == 0) solidId = solidData.upload(solidRow, 0);
            shader.setSampler("CaSolidData", solidId);
            shader.safeGetUniform("CaCelS").set(solid ? 1f : 0f, 0f, 0f, 0f);
            // 0.16.2: w is the surface opacity (0 additive .. 1 solid), independent of the light.
            shader.safeGetUniform("CaCelA").set(extent, c.disc(), e == null ? 0 : 1, Math.clamp(st.surfaceOr(c.surface()), 0f, 1f));
            float tr = ((c.color() >> 16) & 0xFF) / 255f, tg = ((c.color() >> 8) & 0xFF) / 255f, tb = (c.color() & 0xFF) / 255f;
            if (e != null || solid) {
                Emission.linear(c.color(), linear);
                tr = linear[0]; tg = linear[1]; tb = linear[2];
            }
            shader.safeGetUniform("CaCelTint").set(tr * st.intensity(), tg * st.intensity(), tb * st.intensity(), alpha);
            shader.safeGetUniform("CaCelRect").set(cell[0], cell[1], cell[2], cell[3]);
            shader.safeGetUniform("CaCelRect2").set(cell[4], cell[5], cell[6], cell[7]);
            if (e != null) {
                shader.safeGetUniform("CaCelB").set(cell[8], emission.mask().ordinal(), e.whiteHot(), e.backdrop());
                Emission.linear(emission.coreColor(), linear);
                shader.safeGetUniform("CaCelCore").set(linear[0] * e.coreIntensity(), linear[1] * e.coreIntensity(),
                    linear[2] * e.coreIntensity(), e.coreWidth());
                Emission.linear(emission.haloInner(), linear);
                shader.safeGetUniform("CaCelInner").set(linear[0] * e.haloIntensity(), linear[1] * e.haloIntensity(),
                    linear[2] * e.haloIntensity(), spread);
                Emission.linear(emission.haloOuter(), linear);
                shader.safeGetUniform("CaCelOuter").set(linear[0] * e.haloIntensity(), linear[1] * e.haloIntensity(),
                    linear[2] * e.haloIntensity(), e.body());
                shader.safeGetUniform("CaCelC").set((float) emission.coreFalloff().ordinal(), (float) emission.haloFalloff().ordinal(), e.gain(),
                    c.silhouette() == dev.calamidade_awakening.api.v1.SkySilhouette.DISC ? 1 : 0);
                int[] stops = emission.gradient();
                Emission.linear(stops[0], linear);
                shader.safeGetUniform("CaCelGradA").set(linear[0], linear[1], linear[2], 0);
                Emission.linear(stops[stops.length - 1], linear);
                shader.safeGetUniform("CaCelGradB").set(linear[0], linear[1], linear[2], 0);
                SkySprites.radial(emission, across, 0);
                shader.safeGetUniform("CaCelAcrA").set(across[0], across[1], across[2], across[3]);
                shader.safeGetUniform("CaCelAcrB").set(across[4], across[5], across[6], across[7]);
            } else {
                shader.safeGetUniform("CaCelB").set(cell[8], 0, 0, 0);
                shader.safeGetUniform("CaCelC").set(2f, 3f, 1f, c.silhouette() == dev.calamidade_awakening.api.v1.SkySilhouette.DISC ? 1f : 0f);
            }
            quad.bind();
            quad.drawWithShader(model, proj, shader);
            counters[REPLACED]++;
        }
        VertexBuffer.unbind();
    }

    /**
     * Body frame into {@link #model}: camera rotation × (right · halfX, up · halfY, forward, center at 100 blocks). On
     * the vanilla orbit the axes are the game's own ({@code Ry(-90)·Rx(timeOfDay·360)}), so a vanilla-layout texture
     * lands exactly where and how the vanilla quad was; elsewhere the body faces the camera with the top of the image
     * toward the zenith. Both wind like the vanilla quad ({@code right × up = −forward}), so face culling keeps them.
     */
    private void frame(Celestial c, Celestial.State st, int body, double fx, double fy, double fz, float hx, float hy,
                       double roll, Matrix4f modelView) {
        double rx, ry, rz, ux, uy, uz;
        if (c.orbit() == Celestial.Orbit.VANILLA && !Double.isNaN(timeOfDay)) {
            double[] axes = SkyMath.vanillaAxes(timeOfDay + st.orbit() / 360.0);
            double sign = body == SUN ? 1 : -1;
            rx = axes[0] * sign; ry = axes[1] * sign; rz = axes[2] * sign;
            ux = axes[6]; uy = axes[7]; uz = axes[8];
        } else {
            // up reference: the zenith, or north when looking straight up or down.
            double qx = 0, qy = 1, qz = 0;
            if (Math.abs(fy) > .999) { qy = 0; qz = -1; }
            rx = qy * fz - qz * fy; ry = qz * fx - qx * fz; rz = qx * fy - qy * fx;
            double l = Math.sqrt(rx * rx + ry * ry + rz * rz);
            rx /= l; ry /= l; rz /= l;
            // u = r × f: the quad then winds like the vanilla one (front face toward the camera, so face culling keeps
            // it) and the top of the image (v = 0, local y = -1) points to the zenith.
            ux = ry * fz - rz * fy; uy = rz * fx - rx * fz; uz = rx * fy - ry * fx;
        }
        if (roll != 0) {
            double cs = Math.cos(roll), sn = Math.sin(roll);
            double nrx = rx * cs + ux * sn, nry = ry * cs + uy * sn, nrz = rz * cs + uz * sn;
            double nux = ux * cs - rx * sn, nuy = uy * cs - ry * sn, nuz = uz * cs - rz * sn;
            rx = nrx; ry = nry; rz = nrz; ux = nux; uy = nuy; uz = nuz;
        }
        lastRight[0] = rx; lastRight[1] = ry; lastRight[2] = rz;
        lastUp[0] = ux; lastUp[1] = uy; lastUp[2] = uz;
        model.set((float) (rx * hx), (float) (ry * hx), (float) (rz * hx), 0,
            (float) (ux * hy), (float) (uy * hy), (float) (uz * hy), 0,
            (float) fx, (float) fy, (float) fz, 0,
            (float) (fx * 100), (float) (fy * 100), (float) (fz * 100), 1);
        modelView.mul(model, model);
    }

    /**
     * 0.16.9: packs and uploads the solid body of a replacement. The billboard frame is (−right, −up, −forward) of the
     * quad (its local y grows toward the image's bottom; the shader reads −p). Lights: self, fixed, the lunar calendar,
     * the sun or moon as drawn this frame, or (0.17.1) another sky object with the anchor's id (fixed direction without one).
     */
    /** 0.17.1: world direction of the sky object with an id this frame, or null (set by the client hooks). */
    static java.util.function.Function<String, double[]> objectDirections;

    private void solidRow(Celestial c, Source s, double dx, double dy, double dz, float radiusBlocks, Matrix4f proj,
                          boolean motion, int moonPhase, boolean toLayer) {
        Celestial.Solid solid = c.solid();
        Celestial.Solid.State st = s.solid() != null ? s.solid() : solid.sample(null);
        double seconds = motion ? s.seconds() : 0;
        double[] bodyDir = {dx, dy, dz};
        double[] right = {-lastRight[0], -lastRight[1], -lastRight[2]}, up = {-lastUp[0], -lastUp[1], -lastUp[2]};
        float[] lightB;
        switch (solid.light()) {
            case SELF -> lightB = new float[] {0, 0, 1};
            case MOON_PHASE -> lightB = dev.calamidade_awakening.api.CelestialSolidMath.moonPhase(moonPhase);
            default -> {
                double[] source = null;
                var a = solid.anchor();
                if (a != null && a.kind() != dev.calamidade_awakening.api.v1.SkyAnchor.Kind.OBJECT && !Double.isNaN(timeOfDay)) {
                    int other = a.kind() == dev.calamidade_awakening.api.v1.SkyAnchor.Kind.MOON ? MOON : SUN;
                    Sky.Direction dir = anchor(other == MOON, timeOfDay);
                    source = new double[] {dir.x(), dir.y(), dir.z()};
                } else if (a != null && a.kind() == dev.calamidade_awakening.api.v1.SkyAnchor.Kind.OBJECT && objectDirections != null) {
                    // 0.17.1: another sky object (image, model or cinematic object) with that id lights the body.
                    source = objectDirections.apply(a.id());
                }
                lightB = dev.calamidade_awakening.api.CelestialSolidMath.billboard(
                    dev.calamidade_awakening.api.CelestialSolidMath.light(solid, st, bodyDir, source), right, up, bodyDir);
            }
        }
        // Level of detail from the apparent diameter (pixels): radius at 100 blocks through the projection.
        double pixels = 2 * radiusBlocks / 100.0 * proj.m11() * Minecraft.getInstance().getWindow().getHeight() / 2;
        var caps = dev.calamidade_awakening.api.CelestialSolidMath.caps(ClientHooks.coordinator().limits());
        int level = Math.min(caps.maxLevel(), dev.calamidade_awakening.api.CelestialSolidMath.sizeLevel(pixels));
        float[] m = dev.calamidade_awakening.api.CelestialSolidMath.orientation(solid, seconds, null, right, up, bodyDir);
        dev.calamidade_awakening.api.CelestialSolidMath.pack(solidRow, 0, solid, st, lightB, m, level,
            dev.calamidade_awakening.api.CelestialSolidMath.octaves(level, caps), seconds,
            dev.calamidade_awakening.api.CelestialSolidMath.pulse(solid, seconds), !Celestial.Solid.PLAIN_TEXTURE.equals(c.texture()));
        solidId = solidData.upload(solidRow, 1);
        if (!toLayer) {
            if (solidFrame != frame) { solidFrame = frame; solidsCounting = 0; }
            solidsDrawn = ++solidsCounting;
        }
    }

    /** 0.16.9: solid sun/moon replacements drawn in the last frame that drew one (F7, tests). */
    int solidsDrawn() { return solidFrame >= frame - 1 ? solidsDrawn : 0; }

    private void prepare() {
        if (quad != null) return;
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.addVertex(-1, -1, 0).setUv(0, 0);
        b.addVertex(1, -1, 0).setUv(1, 0);
        b.addVertex(1, 1, 0).setUv(1, 1);
        b.addVertex(-1, 1, 0).setUv(0, 1);
        quad = new VertexBuffer(VertexBuffer.Usage.STATIC);
        quad.bind();
        quad.upload(b.buildOrThrow());
        VertexBuffer.unbind();
    }

    // ------------------------------------------------------------------------------- composition queries

    /**
     * Where sky layers anchored on a body go (0.16.1): the dominant replacement's direction when a replacement holds
     * at least half of the body, otherwise the vanilla direction.
     */
    static Sky.Direction anchor(boolean moonBody, double timeOfDay) {
        CelestialFrame f = current;
        if (f != null && f.computed && f.any) {
            int body = moonBody ? MOON : SUN;
            var drawn = f.results[body].drawn();
            if (!drawn.isEmpty() && drawn.getFirst().share() >= .5f)
                return new Sky.Direction(f.directions[body][0], f.directions[body][1], f.directions[body][2]);
        }
        return moonBody ? SkyMath.moonDirection(timeOfDay) : SkyMath.sunDirection(timeOfDay);
    }

    /**
     * The sun or the moon as drawn this frame, as a moving frame for {@link dev.calamidade_awakening.api.v1.SkyMotion}
     * parents (0.16.2 hotfix B): the dominant replacement's own orbit (custom orbit, vanilla orbit with its offset, or an
     * upright frame on a fixed spot) when one holds at least half of the body, otherwise the vanilla body; visibility is
     * the share of the body that is not hidden. Uses the same orbit formula as the replacement itself.
     */
    static dev.calamidade_awakening.api.SkyMotionMath.Body body(boolean moonBody, double timeOfDay, double dayTime) {
        CelestialFrame f = current;
        int body = moonBody ? MOON : SUN;
        double flip = moonBody ? Math.PI : 0;
        float visibility = 1;
        if (f != null && f.active()) {
            var r = f.results[body];
            visibility = 1 - Math.clamp(r.hidden(), 0f, 1f);
            var drawn = r.drawn();
            if (!drawn.isEmpty() && drawn.getFirst().share() >= .5f) {
                Source s = drawn.getFirst().value();
                Celestial c = s.celestial();
                double[] frame = switch (c.orbit()) {
                    case CUSTOM -> dev.calamidade_awakening.api.SkyMotionMath.orbitFrame(
                        2 * Math.PI * ((dayTime - 6000) / c.period() + (c.offset() + s.state().orbit()) / 360.0) + flip, c.inclination(), 0);
                    case VANILLA -> Double.isNaN(timeOfDay) ? null : dev.calamidade_awakening.api.SkyMotionMath.orbitFrame(
                        2 * Math.PI * (timeOfDay + s.state().orbit() / 360.0) + flip, 0, 0);
                    case FIXED -> null;
                };
                if (frame == null) frame = dev.calamidade_awakening.api.SkyMotionMath.upright(
                    new double[] {f.directions[body][0], f.directions[body][1], f.directions[body][2]});
                return new dev.calamidade_awakening.api.SkyMotionMath.Body(frame, visibility);
            }
        }
        if (Double.isNaN(timeOfDay)) {
            Sky.Direction d = moonBody ? SkyMath.NO_MOON : SkyMath.NO_SUN;
            return new dev.calamidade_awakening.api.SkyMotionMath.Body(
                dev.calamidade_awakening.api.SkyMotionMath.upright(new double[] {d.x(), d.y(), d.z()}), visibility);
        }
        return new dev.calamidade_awakening.api.SkyMotionMath.Body(
            dev.calamidade_awakening.api.SkyMotionMath.orbitFrame(2 * Math.PI * timeOfDay + flip, 0, 0), visibility);
    }

    /** Angular radius (radians) of the dominant replacement's disc on a body, or 0 without one (eclipses use it). */
    float replacementRadius(int body) {
        if (!computed || !any) return 0;
        var drawn = results[body].drawn();
        if (drawn.isEmpty() || drawn.getFirst().share() < .5f) return 0;
        var s = drawn.getFirst().value();
        return (float) CelestialMath.discRadius(s.state().size(), s.celestial().disc());
    }

    /** Releases the texture availability cache (resource reload, leaving the world). */
    void clear() {
        available.clear();
        computed = false;
        all.clear();
        results[SUN] = results[MOON] = UNTOUCHED;
    }

    /** Counters since start (tests and F7); see the index constants. */
    long[] counters() { return counters.clone(); }

    /** One F7 line: per body, the mode and the shares; and who drew this frame. */
    String summary() {
        if (!computed || !any) return "";
        StringBuilder out = new StringBuilder();
        for (int b = 0; b < 2; b++) {
            var r = results[b];
            out.append(b == SUN ? "sun " : " · moon ");
            if (r.untouched()) out.append("vanilla");
            else {
                out.append(String.format(java.util.Locale.ROOT, "vanilla %.2f", r.vanilla()));
                if (r.hidden() > 0) out.append(String.format(java.util.Locale.ROOT, " hidden %.2f", r.hidden()));
                for (var s : r.drawn()) out.append(String.format(java.util.Locale.ROOT, " replaced %.2f", s.share()));
            }
        }
        out.append(handledAtStage() ? " (stage)" : " (after sky)");
        return out.toString();
    }
}
