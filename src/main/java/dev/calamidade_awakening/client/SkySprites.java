package dev.calamidade_awakening.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import dev.calamidade_awakening.api.CelestialSolidMath;
import dev.calamidade_awakening.api.SkyObjectsMath;
import dev.calamidade_awakening.api.SkySpriteMath;
import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.SkyAnchor;
import dev.calamidade_awakening.api.v1.SkyImage;
import dev.calamidade_awakening.api.v1.SkyImpostor;
import dev.calamidade_awakening.api.v1.SkySilhouette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Images, flipbooks and impostors of the frame (0.14.0, phase 4), drawn by the {@link SkyObjectsFrame} in its drawing
 * order, interleaved with stars and nebulae: one quad per sprite, built on the CPU every frame into one reused dynamic
 * {@link VertexBuffer} (position on the sky sphere by gnomonic projection, corner, row of the object), per-object
 * parameters (mode, opacity, reactions, tint, up to four weighted texture rectangles) in a {@link DataTexture}, and one
 * draw call per run of consecutive sprites that share a texture. The engine's core shader {@code sky_sprite} composes
 * like {@code sky_stars} and {@code sky_nebula} ({@code sky_objects.glsl}), so the coverage layer, the Atmosphere, the
 * darkening, the vanilla sun and moon removal and the lens apply unchanged.
 *
 * <p>Textures come from the shared {@link SkyTextures}; a sprite whose texture or descriptor is not ready, missing or
 * invalid is simply not drawn this frame. Nothing is built or uploaded while no sprite is visible.
 */
final class SkySprites {
    /** Vertex format: position, corner (UV0) and the object's row in the data texture (UV2). */
    static final VertexFormat FORMAT = VertexFormat.builder()
        .add("Position", VertexFormatElement.POSITION).add("UV0", VertexFormatElement.UV0).add("UV2", VertexFormatElement.UV2).build();
    /**
     * Texels per object row of the data texture: 8 for the picture (0.14.0) and 10 for the body (0.16.2: extent, disc,
     * surface, outline, the {@link dev.calamidade_awakening.api.v1.Emission} terms of an image and its radial profile),
     * then {@link CelestialSolidMath#TEXELS} for an analytical solid body (0.16.9; texel 18 x = 0 without one).
     */
    static final int TEXELS = 18 + CelestialSolidMath.TEXELS;
    /** First float of the solid body in a row. */
    private static final int SOLID_AT = 18 * 4;
    /** Most sprites drawn in one frame (ULTRA caps: 96 images and 16 impostors). */
    static final int MAX = 128;
    private static final int KEEP_FRAMES = 1200;

    /** A sprite ready to draw this frame: its quad in the buffer, its texture and whether it goes to the front layer. */
    record Prepared(int quad, int texture, boolean front) {}

    /** Values of the frame the geometry and the frames need. */
    record Context(double timeOfDay, double worldSeconds, boolean hideFlashes, float screenEffects, SkySpriteMath.Caps caps,
                   Matrix4f modelView, Matrix4f projection, int width, int height, boolean motion,
                   CelestialSolidMath.Caps solidCaps, int moonPhase) {
        Context(double timeOfDay, double worldSeconds, boolean hideFlashes, float screenEffects, SkySpriteMath.Caps caps,
                Matrix4f modelView, Matrix4f projection, int width, int height, boolean motion) {
            this(timeOfDay, worldSeconds, hideFlashes, screenEffects, caps, modelView, projection, width, height, motion,
                CelestialSolidMath.caps("HIGH"), 0);
        }
    }

    /** 0.16.9: a solid body of the frame waiting for admission (its row is patched with the admitted level). */
    private record SolidRow(CelestialSolidMath.Candidate candidate, Celestial.Solid solid) {}

    private record LodKey(long instance, Object object) {}

    private static final class LodState {
        SkySpriteMath.Lod lod = SkySpriteMath.Lod.START;
        long lastUsed;
    }

    private final SkyTextures textures;
    private final DataTexture data = new DataTexture(TEXELS, MAX);
    private final float[] rows = new float[MAX * TEXELS * 4];
    private final Map<SkyObjectsFrame.Drawn, Prepared> prepared = new IdentityHashMap<>();
    private final Map<LodKey, LodState> lods = new HashMap<>();
    private final Map<SkyImage, Boolean> detected = new IdentityHashMap<>();
    private final Map<SkyImage, Integer> detectedFor = new IdentityHashMap<>();
    private ShaderInstance shader;
    private ByteBufferBuilder bytes;
    private VertexBuffer buffer;
    private int dataId, count, images, impostors, pending, frozen;
    /** 0.16.9: solid bodies of the frame (admission) and the world directions of images with an id (light anchors). */
    private final List<SolidRow> solids = new ArrayList<>();
    private final Map<String, List<double[]>> anchors = new HashMap<>();
    private boolean anchorsBuilt;
    private int solidCount, solidDemoted, solidComplexity;
    private final int[] solidLevels = new int[4];
    private float solidCoverage, solidCost;
    private boolean front;
    private long frame;
    private List<SkyObjectsFrame.Drawn> lastList = List.of();

    /** Scratch color (render thread only; 0.17.1: not allocated per sprite). */
    private final float[] linear = new float[3];

    SkySprites(SkyTextures textures) { this.textures = textures; }

    void shader(ShaderInstance value) { shader = value; }
    ShaderInstance shader() { return shader; }

    /**
     * Builds this frame's quads for the sprites in {@code list} (in its order) and uploads them with their data rows.
     * Returns true when at least one sprite will be drawn.
     */
    boolean prepare(List<SkyObjectsFrame.Drawn> list, Context ctx) {
        frame++;
        prepared.clear();
        count = images = impostors = pending = frozen = 0;
        solidCount = solidDemoted = solidComplexity = 0;
        solidCoverage = solidCost = 0;
        front = false;
        boolean any = false;
        for (SkyObjectsFrame.Drawn d : list) {
            Object o = d.source().object();
            if (o instanceof SkyImage || o instanceof SkyImpostor) { any = true; break; }
        }
        lastList = list;
        if (!any || shader == null) return false;
        solids.clear();
        anchors.clear();
        anchorsBuilt = false;
        if (bytes == null) bytes = new ByteBufferBuilder(MAX * 4 * FORMAT.getVertexSize());
        BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, FORMAT);
        Matrix4f viewProj = new Matrix4f(ctx.projection()).mul(ctx.modelView());
        for (SkyObjectsFrame.Drawn d : list) {
            if (count >= MAX) break;
            Object o = d.source().object();
            Prepared p = null;
            if (o instanceof SkyImage image) p = image(d, image, ctx, viewProj, builder);
            else if (o instanceof SkyImpostor impostor) p = impostor(d, impostor, ctx, viewProj, builder);
            if (p == null) continue;
            prepared.put(d, p);
            if (p.front()) front = true;
            if (o instanceof SkyImage) images++; else impostors++;
        }
        admitSolids(ctx);
        MeshData mesh = builder.build();
        if (mesh == null || count == 0) {
            if (mesh != null) mesh.close();
            prepared.clear();
            return false;
        }
        if (buffer == null) buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        buffer.bind();
        buffer.upload(mesh);
        VertexBuffer.unbind();
        dataId = data.upload(rows, count);
        return true;
    }

    private Prepared image(SkyObjectsFrame.Drawn d, SkyImage img, Context ctx, Matrix4f viewProj, BufferBuilder builder) {
        SkyImage.State st = (SkyImage.State) d.source().state();
        if (st == null) return null;
        SkyTextures.Sprite tex = textures.sprite(img.texture(), img.filter() == SkyImage.Filter.SMOOTH, img.columns(), img.rows());
        if (!tex.ready()) {
            if (tex.status == SkyTextures.Status.PENDING) pending++;
            return null;
        }
        if (tex.sourceWidth % img.columns() != 0 || tex.sourceHeight % img.rows() != 0) {
            textures.invalidSprite(tex, "the " + tex.sourceWidth + " × " + tex.sourceHeight + " PNG cannot be cut into "
                + img.columns() + " × " + img.rows() + " equal frames");
            return null;
        }
        float frameW = tex.sourceWidth / (float) img.columns(), frameH = tex.sourceHeight / (float) img.rows();
        Celestial.Solid solid = img.solid();
        double clockSolid = ctx.motion() ? d.source().seconds() : 0;
        float pulse = solid == null ? 1 : CelestialSolidMath.pulse(solid, clockSolid);
        // 0.16.9: a solid body's quad is square (the picture is its map), pulsing with the body.
        double width = st.width() * pulse;
        double height = solid != null ? width
            : Float.isNaN(img.height()) ? st.width() * frameH / frameW : img.height() * st.width() / img.width();
        // Frame of the flipbook.
        double seconds = img.clock() == SkyImage.Clock.WORLD ? ctx.worldSeconds() : d.source().seconds();
        boolean flagged = img.animatedFrames() && flashing(img, tex);
        boolean freeze = SkySpriteMath.frozen(img.flashing(), flagged, ctx.hideFlashes(), ctx.screenEffects());
        if (freeze && img.animatedFrames()) frozen++;
        SkySpriteMath.Pick pick = SkySpriteMath.frame(img.play(), img.frames(), img.fps(), img.startFrame(), seconds, st.frame(),
            img.blendFrames() && ctx.caps().blendFrames(), freeze, img.safeFrame());
        float[][] rects = {SkySpriteMath.cell(pick.a(), img.columns(), img.rows(), 0, 0, 1, 1),
            SkySpriteMath.cell(pick.b(), img.columns(), img.rows(), 0, 0, 1, 1)};
        float[] weights = {1 - pick.mix(), pick.mix()};
        // Geometry, in the object's frame (celestial: turns with the time of day), then to the world.
        double[] m = d.frame() != null ? d.frame() : SkyObjectsMath.frame(ctx.timeOfDay(), img.celestial(), 0);
        // 0.16.2: spin and drift on the image's clock (instance age, or world time in profiles); off without motion.
        double clock = ctx.motion() ? d.source().seconds() : 0;
        double azimuth = st.azimuth() + (img.drift() == 0 ? 0 : (img.drift() * clock) % 360.0);
        double roll = st.roll() + (img.spin() == 0 ? 0 : (img.spin() * clock) % 360.0);
        double[] c = SkyObjectsMath.direction(azimuth, st.elevation());
        double[] motion = motion(c, d.source().ahead());
        double[][] plane = SkySpriteMath.plane(c, img.up(), motion, roll);
        float extent = img.extent();
        double[] corners = SkySpriteMath.corners(c, plane[0], plane[1], width, height, img.pivotX(), img.pivotY(), extent);
        float[] world = toWorld(m, corners);
        if (culled(world, viewProj)) return null;
        float opacity = d.opacity() * tex.fade() * ((img.tint() >>> 24) / 255f);
        row(count, img.blend().ordinal(), opacity, d.source().brightness(), img.atmosphere(), img.darkening().ordinal(),
            img.darkeningStrength(), img.daylight(), img.horizon(), img.tint(), tex.levels, weights, rects);
        body(count, img, d.source().emission(), extent, (float) (width / Math.max(height, 1e-6)));
        if (solid != null) solid(count, d, img, solid, ctx, m, c, plane, world, viewProj, extent, pulse, clockSolid,
            !Celestial.Solid.PLAIN_TEXTURE.equals(img.texture()));
        emit(builder, world, count);
        return new Prepared(count++, tex.id, img.layer() == SkyImage.Layer.FRONT);
    }

    /** True when the addon marked the sheet or the safety net finds it flashing (cached per image and texture). */
    private boolean flashing(SkyImage img, SkyTextures.Sprite tex) {
        Integer forTex = detectedFor.get(img);
        if (forTex != null && forTex == tex.id) return detected.get(img);
        float[] luma = tex.frameLuminance(img.columns(), img.rows(), img.frames());
        boolean flagged = luma != null && SkySpriteMath.flashRate(luma, img.fps(), img.play()) > SkySpriteMath.FLASH_RATE;
        if (flagged && !img.flashing())
            textures.note("flash:" + img.texture(), "Sky sheet " + img.texture() + " alternates brightness more than "
                + SkySpriteMath.FLASH_RATE + " times per second: treated as flashing(true) while flashes are hidden (mark it in the addon)");
        detected.put(img, flagged);
        detectedFor.put(img, tex.id);
        return flagged;
    }

    private Prepared impostor(SkyObjectsFrame.Drawn d, SkyImpostor imp, Context ctx, Matrix4f viewProj, BufferBuilder builder) {
        SkyImpostor.State st = (SkyImpostor.State) d.source().state();
        if (st == null) return null;
        SkyTextures.Descriptor desc = textures.descriptor(imp.descriptor(), imp.descriptorNamespace(), imp.descriptorPath());
        if (!desc.ready()) {
            if (desc.status == SkyTextures.Status.PENDING) pending++;
            return null;
        }
        SkySpriteMath.Descriptor dd = desc.value;
        SkyImage.Play play = imp.play() != null ? imp.play() : dd.play();
        float fps = Float.isNaN(imp.fps()) ? dd.fps() : imp.fps();
        double seconds = imp.clock() == SkyImage.Clock.WORLD ? ctx.worldSeconds() : d.source().seconds();
        boolean freeze = SkySpriteMath.frozen(imp.flashing(), false, ctx.hideFlashes(), ctx.screenEffects());
        if (freeze && dd.frames() > 1) frozen++;
        SkySpriteMath.Pick pick = SkySpriteMath.frame(play, dd.frames(), fps, 0, seconds, st.frame(),
            imp.blendFrames() && ctx.caps().blendFrames(), freeze, 0);
        // Orientation and the view the camera sees.
        double[] m = d.frame() != null ? d.frame() : SkyObjectsMath.frame(ctx.timeOfDay(), imp.celestial(), 0);
        double[] c = SkyObjectsMath.direction(st.azimuth(), st.elevation());
        double[] motion = motion(c, d.source().ahead());
        double[] r = SkySpriteMath.orientation(st.yaw(), st.pitch(), imp.roll(), imp.heading(), c, motion);
        double[] angles = SkySpriteMath.viewAngles(r, c);
        SkyImpostor.ViewBlend mode = imp.viewBlend() == SkyImpostor.ViewBlend.AUTO ? ctx.caps().viewBlend() : imp.viewBlend();
        if (pick.mix() > 0 && mode == SkyImpostor.ViewBlend.QUAD) mode = SkyImpostor.ViewBlend.PAIR;
        List<SkySpriteMath.View> views = SkySpriteMath.views(angles[0], angles[1], dd.yaws(), dd.pitches(), dd.mirror(), mode);
        // Plane of the picture: the object's top projected on the sky (its front when the top points at the camera).
        double[] up = reject(new double[] {r[3], r[4], r[5]}, c);
        if (length(up) < 1e-3) up = reject(new double[] {r[6], r[7], r[8]}, c);
        up = SkyObjectsMath.unit(up);
        double[] right = cross(c, up);
        double height = st.width() / dd.aspect();
        double[] corners = SkySpriteMath.corners(c, right, up, st.width(), height, dd.pivotX(), dd.pivotY());
        float[] world = toWorld(m, corners);
        if (culled(world, viewProj)) return null;
        // Level of detail by the on-screen width, with hysteresis; a level is used only once its page is ready.
        int pageA = dd.locate(pick.a(), views.get(0).cell())[0];
        LodKey key = new LodKey(d.source().key(), imp);
        LodState state = lods.computeIfAbsent(key, k -> new LodState());
        state.lastUsed = frame;
        int levels = dd.levels().size();
        int[] below = new int[levels];
        for (int i = 1; i < levels; i++) below[i] = dd.levels().get(i).below();
        double pixels = screenWidth(world, viewProj, ctx.width(), ctx.height());
        boolean[] ready = new boolean[levels];
        int current = state.lod.level();
        int want = current;
        if (current + 1 < levels && pixels < SkySpriteMath.LOD_DOWN * below[current + 1]) want = current + 1;
        else if (current > 0 && pixels > SkySpriteMath.LOD_UP * below[current]) want = current - 1;
        if (want != current) ready[want] = page(dd, want, pageA).ready();
        state.lod = state.lod.step(pixels, below, ready);
        int level = state.lod.level();
        SkySpriteMath.Level lv = dd.levels().get(level);
        SkyTextures.Sprite tex = page(dd, level, pageA);
        if (!tex.ready()) {
            if (tex.status == SkyTextures.Status.PENDING) pending++;
            else textures.invalid(desc, "page " + lv.textures().get(pageA) + " could not be loaded: " + tex.error);
            return null;
        }
        String mismatch = SkySpriteMath.checkPage(dd, lv, lv.textures().get(pageA), tex.sourceWidth, tex.sourceHeight);
        if (mismatch != null) {
            textures.invalid(desc, mismatch);
            return null;
        }
        // Rectangles: the views of frame a and, when blending into frame b on the same page, those of frame b.
        int cellW = lv.frameW() + 2 * lv.gutter(), cellH = lv.frameH() + 2 * lv.gutter();
        float[][] rects = new float[4][];
        float[] weights = new float[4];
        int n = 0;
        boolean withB = pick.mix() > 0 && dd.locate(pick.b(), views.get(0).cell())[0] == pageA;
        float wa = withB ? 1 - pick.mix() : 1;
        for (int f = 0; f < (withB ? 2 : 1); f++) {
            int frameIndex = f == 0 ? pick.a() : pick.b();
            float fw = f == 0 ? wa : pick.mix();
            for (SkySpriteMath.View v : views) {
                if (n >= 4) break;
                int cell = dd.locate(frameIndex, v.cell())[1];
                float[] rect = SkySpriteMath.cell(cell, dd.columns(), dd.rows(), lv.gutter(), lv.gutter(), cellW, cellH);
                if (v.mirrored()) { float t = rect[0]; rect[0] = rect[2]; rect[2] = t; }
                rects[n] = rect;
                weights[n] = v.weight() * fw;
                n++;
            }
        }
        float total = 0;
        for (float w : weights) total += w;
        if (total > 0) for (int i = 0; i < 4; i++) weights[i] /= total;
        float opacity = d.opacity() * tex.fade() * ((imp.tint() >>> 24) / 255f);
        row(count, imp.blend().ordinal(), opacity, d.source().brightness(), imp.atmosphere(), imp.darkening().ordinal(),
            imp.darkeningStrength(), imp.daylight(), imp.horizon(), imp.tint(), tex.levels, weights, rects);
        plain(count);
        emit(builder, world, count);
        return new Prepared(count++, tex.id, imp.layer() == SkyImage.Layer.FRONT);
    }

    private SkyTextures.Sprite page(SkySpriteMath.Descriptor dd, int level, int page) {
        return textures.sprite(dd.levels().get(level).textures().get(page), true, dd.columns(), dd.rows());
    }

    private static double[] motion(double[] c, Object ahead) {
        double[] later = switch (ahead) {
            case SkyImage.State s -> SkyObjectsMath.direction(s.azimuth(), s.elevation());
            case SkyImpostor.State s -> SkyObjectsMath.direction(s.azimuth(), s.elevation());
            case null, default -> null;
        };
        return later == null ? null : SkySpriteMath.motion(c, later);
    }

    private void row(int index, int blend, float opacity, float brightness, float atmosphere, int darkening, float strength,
                     float daylight, float horizon, int tint, int levels, float[] weights, float[][] rects) {
        int k = index * TEXELS * 4;
        float[] r = rows;
        r[k] = blend; r[k + 1] = Math.clamp(opacity, 0f, 1f); r[k + 2] = brightness; r[k + 3] = atmosphere;
        CelestialSolidMath.clear(r, k + SOLID_AT);
        r[k + 4] = darkening; r[k + 5] = strength; r[k + 6] = daylight;
        r[k + 7] = horizon > 0 ? (float) Math.sin(Math.toRadians(horizon)) : 0;
        r[k + 8] = BeamFrame.red(tint); r[k + 9] = BeamFrame.green(tint); r[k + 10] = BeamFrame.blue(tint); r[k + 11] = levels;
        for (int i = 0; i < 4; i++) r[k + 12 + i] = i < weights.length ? weights[i] : 0;
        for (int i = 0; i < 4; i++) {
            float[] rect = i < rects.length && rects[i] != null ? rects[i] : rects[0];
            System.arraycopy(rect, 0, r, k + 16 + i * 4, 4);
        }
    }

    /**
     * Second half of an image's row (0.16.2): extent, disc, emission flag and surface; the picture's scale to a round
     * metric and the outline; the emission terms in linear light (core, inner and outer halo, falloffs, gain, white-hot,
     * the radial gradient and the backdrop). Impostors keep the defaults (surface 1, no emission).
     */
    /** Second half of a row without a body: extent 1, full surface, no emission, picture outline. */
    private void plain(int index) {
        int k = index * TEXELS * 4 + 32;
        java.util.Arrays.fill(rows, k, k + 40, 0);
        java.util.Arrays.fill(rows, k + 32, k + 40, 1);
        rows[k] = 1; rows[k + 1] = 1; rows[k + 3] = 1; rows[k + 4] = 1; rows[k + 5] = 1;
    }

    private void body(int index, SkyImage img, Emission.State e, float extent, float aspect) {
        int k = index * TEXELS * 4 + 32;
        float[] r = rows;
        java.util.Arrays.fill(r, k, k + 32, 0);
        java.util.Arrays.fill(r, k + 32, k + 40, 1);
        Emission em = img.emission();
        boolean on = em != null && e != null;
        r[k] = extent; r[k + 1] = img.disc(); r[k + 2] = on ? 1 : 0; r[k + 3] = img.surface();
        // Local units: half the smaller side of the picture is 1.
        r[k + 4] = Math.max(aspect, 1); r[k + 5] = Math.max(1 / aspect, 1);
        r[k + 6] = img.silhouette() == SkySilhouette.DISC ? 1 : 0; r[k + 7] = on ? em.mask().ordinal() : 0;
        if (!on) return;
        float[] lin = linear;
        Emission.linear(em.coreColor(), lin);
        r[k + 8] = lin[0] * e.coreIntensity(); r[k + 9] = lin[1] * e.coreIntensity(); r[k + 10] = lin[2] * e.coreIntensity();
        r[k + 11] = e.coreWidth();
        Emission.linear(em.haloInner(), lin);
        r[k + 12] = lin[0] * e.haloIntensity(); r[k + 13] = lin[1] * e.haloIntensity(); r[k + 14] = lin[2] * e.haloIntensity();
        r[k + 15] = e.haloSpread();
        Emission.linear(em.haloOuter(), lin);
        r[k + 16] = lin[0] * e.haloIntensity(); r[k + 17] = lin[1] * e.haloIntensity(); r[k + 18] = lin[2] * e.haloIntensity();
        r[k + 19] = e.body();
        r[k + 20] = em.coreFalloff().ordinal(); r[k + 21] = em.haloFalloff().ordinal(); r[k + 22] = e.gain(); r[k + 23] = e.whiteHot();
        int[] stops = em.gradient();
        Emission.linear(stops[0], lin);
        r[k + 24] = lin[0]; r[k + 25] = lin[1]; r[k + 26] = lin[2]; r[k + 27] = e.backdrop();
        Emission.linear(stops[stops.length - 1], lin);
        r[k + 28] = lin[0]; r[k + 29] = lin[1]; r[k + 30] = lin[2];
        radial(em, r, k + 32);
    }

    /**
     * The emission's {@link Emission#across() across} curve as a radial profile of a round body (0.16.2): 8 samples from
     * the disc center (curve at 0.5) to its edge (curve at 1), so the documented "luminous rims" curve
     * {@code across(Curve.points(1, .25f, 0, 0, 0, .25f, 1))} lights the limb and leaves the middle of the body dark.
     */
    static void radial(Emission em, float[] out, int at) {
        var curve = em.across();
        for (int i = 0; i < 8; i++) out[at + i] = curve == null ? 1 : Math.max(0, curve.at(.5f + .5f * i / 7f));
    }

    // ------------------------------------------------------------------------------------------------ 0.16.9 solids

    /**
     * Writes the analytical body of an image into its row (level filled in by {@link #admitSolids}): the light from its
     * source in the quad's frame, the body's orientation and the clock, and registers it for the frame's admission.
     */
    private void solid(int index, SkyObjectsFrame.Drawn d, SkyImage img, Celestial.Solid solid, Context ctx, double[] m,
                       double[] c, double[][] plane, float[] world, Matrix4f viewProj, float extent, float pulse,
                       double seconds, boolean textured) {
        Celestial.Solid.State st = d.source().solid() != null ? d.source().solid() : solid.sample(null);
        double[] body = SkyObjectsMath.apply(m, c[0], c[1], c[2]);
        double[] right = SkyObjectsMath.apply(m, plane[0][0], plane[0][1], plane[0][2]);
        double[] up = SkyObjectsMath.apply(m, plane[1][0], plane[1][1], plane[1][2]);
        float[] lightB;
        CinematicFrame.Placed placed = d.source().placed();
        if (solid.light() == Celestial.Solid.Light.MOON_PHASE) lightB = CelestialSolidMath.moonPhase(ctx.moonPhase());
        else if (solid.light() == Celestial.Solid.Light.SELF) lightB = new float[] {0, 0, 1};
        else if (placed != null && placed.light() != null) {
            // 0.17.1: a cinematic scene's positional light (from this body toward the scene's light object).
            lightB = CelestialSolidMath.billboard(placed.light(), right, up, body);
        } else {
            double[] source = solid.light() == Celestial.Solid.Light.ANCHOR ? anchor(solid.anchor(), d.source().key(), ctx) : null;
            lightB = CelestialSolidMath.billboard(CelestialSolidMath.light(solid, st, body, source), right, up, body);
        }
        // 0.17.1: cinematic objects turn with their own orientation; a pole fixes the axis in the world.
        float[] orientation = CelestialSolidMath.orientation(solid, seconds, placed != null ? placed.rotation() : null, right, up, body);
        CelestialSolidMath.pack(rows, index * TEXELS * 4 + SOLID_AT, solid, st, lightB, orientation, 0, 0, seconds, pulse, textured);
        // Apparent diameter of the body (the quad holds extent radii) and its share of the screen.
        double pixels = screenWidth(world, viewProj, ctx.width(), ctx.height()) * img.disc() / Math.max(extent, 1e-3);
        double coverage = Math.PI * pixels * pixels / 4 / Math.max(1.0, (double) ctx.width() * ctx.height());
        solids.add(new SolidRow(new CelestialSolidMath.Candidate(index, solid.priority(), pixels, coverage), solid));
    }

    /** World direction of a light anchor this frame: the sun or moon as drawn, or an image with that id; null if none. */
    private double[] anchor(SkyAnchor a, long key, Context ctx) {
        if (a == null) return null;
        if (a.kind() != SkyAnchor.Kind.OBJECT) {
            if (Double.isNaN(ctx.timeOfDay())) return null;
            var dir = CelestialFrame.anchor(a.kind() == SkyAnchor.Kind.MOON, ctx.timeOfDay());
            return new double[] {dir.x(), dir.y(), dir.z()};
        }
        if (!anchorsBuilt) buildAnchors(ctx);
        List<double[]> list = anchors.get(a.id());
        if (list == null) return null;
        for (double[] e : list) if ((long) e[3] == key) return e;
        return list.getFirst();
    }

    /** The center of every image with an id, in world directions (once per frame, only when a light needs one). */
    private void buildAnchors(Context ctx) {
        anchorsBuilt = true;
        for (SkyObjectsFrame.Drawn d : lastList) {
            if (!(d.source().object() instanceof SkyImage img) || img.id() == null) continue;
            if (!(d.source().state() instanceof SkyImage.State st)) continue;
            double[] m = d.frame() != null ? d.frame() : SkyObjectsMath.frame(ctx.timeOfDay(), img.celestial(), 0);
            double clock = ctx.motion() ? d.source().seconds() : 0;
            double azimuth = st.azimuth() + (img.drift() == 0 ? 0 : (img.drift() * clock) % 360.0);
            double[] c = SkyObjectsMath.direction(azimuth, st.elevation());
            double[] w = SkyObjectsMath.apply(m, c[0], c[1], c[2]);
            anchors.computeIfAbsent(img.id(), k -> new ArrayList<>(1)).add(new double[] {w[0], w[1], w[2], d.source().key()});
        }
    }

    /** Admission of the frame's solid bodies (priority, size, profile caps, detailed coverage) and the F7 counters. */
    private void admitSolids(Context ctx) {
        solidCount = solidDemoted = solidComplexity = 0;
        solidCoverage = solidCost = 0;
        java.util.Arrays.fill(solidLevels, 0);
        if (solids.isEmpty()) return;
        List<CelestialSolidMath.Candidate> list = new ArrayList<>(solids.size());
        for (SolidRow s : solids) list.add(s.candidate());
        solidDemoted = CelestialSolidMath.admit(list, ctx.solidCaps());
        for (SolidRow s : solids) {
            var c = s.candidate();
            int at = c.index * TEXELS * 4 + SOLID_AT;
            rows[at + 2] = c.level;
            rows[at + 3] = CelestialSolidMath.octaves(c.level, ctx.solidCaps());
            solidLevels[c.level]++;
            solidCoverage += (float) c.coverage;
            solidCost += (float) c.coverage * CelestialSolidMath.weight(c.level);
            solidComplexity += CelestialSolidMath.complexity(s.solid(), c.level);
        }
        solidCount = solids.size();
    }

    /** Solid bodies drawn in the last prepared frame (F7, tests). */
    int solids() { return solidCount; }
    /** Solid bodies per level of detail 0..3 in the last prepared frame. */
    int[] solidLevels() { return solidLevels.clone(); }
    /** Solid bodies demoted by the budget in the last prepared frame. */
    int solidDemoted() { return solidDemoted; }
    /** Screen fraction covered by solid bodies (sum, may exceed 1 when they overlap). */
    float solidCoverage() { return solidCoverage; }
    /** Estimated shading cost of the solid bodies, full-screen equivalents. */
    float solidCost() { return solidCost; }
    /** Sum of the features evaluated by the solid bodies (material complexity). */
    int solidComplexity() { return solidComplexity; }

    /** Corner coordinates of every quad (u0 v0 u1 v1 ...): shared, not allocated per sprite (0.17.1). */
    private static final float[] QUAD_UV = {0, 0, 1, 0, 1, 1, 0, 1};

    private static void emit(BufferBuilder b, float[] world, int index) {
        for (int k = 0; k < 4; k++)
            b.addVertex(world[k * 3], world[k * 3 + 1], world[k * 3 + 2]).setUv(QUAD_UV[k * 2], QUAD_UV[k * 2 + 1]).setUv2(index, 0);
    }

    /** Corners from the object's frame to the world, times the sky radius. */
    private static float[] toWorld(double[] m, double[] corners) {
        float[] out = new float[12];
        // 0.17.1: the frame applied in place (no vector per corner).
        for (int k = 0; k < 4; k++) {
            double x = corners[k * 3], y = corners[k * 3 + 1], z = corners[k * 3 + 2];
            out[k * 3] = (float) (m[0] * x + m[3] * y + m[6] * z) * SkyObjectsFrame.RADIUS;
            out[k * 3 + 1] = (float) (m[1] * x + m[4] * y + m[7] * z) * SkyObjectsFrame.RADIUS;
            out[k * 3 + 2] = (float) (m[2] * x + m[5] * y + m[8] * z) * SkyObjectsFrame.RADIUS;
        }
        return out;
    }

    /** Scratch of {@link #clip} (render thread only; the result is read before the next call). */
    private static final float[] CLIP = new float[16];
    private static final Vector4f CLIP_V = new Vector4f();

    private static float[] clip(float[] world, Matrix4f viewProj) {
        float[] out = CLIP;
        Vector4f v = CLIP_V;
        for (int k = 0; k < 4; k++) {
            v.set(world[k * 3], world[k * 3 + 1], world[k * 3 + 2], 1);
            viewProj.transform(v);
            out[k * 4] = v.x; out[k * 4 + 1] = v.y; out[k * 4 + 2] = v.z; out[k * 4 + 3] = v.w;
        }
        return out;
    }

    private static boolean culled(float[] world, Matrix4f viewProj) {
        return SkySpriteMath.culled(clip(world, viewProj));
    }

    /** On-screen width of the picture (top edge), pixels; very large when an end is behind the camera. */
    private static double screenWidth(float[] world, Matrix4f viewProj, int width, int height) {
        float[] c = clip(world, viewProj);
        if (c[3] <= 1e-4f || c[7] <= 1e-4f) return 1e6;
        double x0 = c[0] / c[3] * width / 2, y0 = c[1] / c[3] * height / 2, x1 = c[4] / c[7] * width / 2, y1 = c[5] / c[7] * height / 2;
        return Math.hypot(x1 - x0, y1 - y0);
    }

    /** The prepared sprite of a drawn object this frame, or null when it is not drawn. */
    Prepared prepared(SkyObjectsFrame.Drawn d) { return prepared.get(d); }

    /** True when a prepared sprite asked for the front layer. */
    boolean anyFront() { return front; }

    /**
     * Draws prepared sprites in order (those of {@code list} that were prepared, minus FRONT ones when {@code skipFront},
     * or only FRONT ones when {@code onlyFront}), one call per run of consecutive quads with the same texture.
     * Returns the draw calls made.
     */
    int draw(List<SkyObjectsFrame.Drawn> list, boolean skipFront, boolean onlyFront, Matrix4f modelView, Matrix4f projection,
             java.util.function.Consumer<ShaderInstance> frameUniforms, boolean toLayer) {
        List<Prepared> todo = new ArrayList<>(list.size());
        for (SkyObjectsFrame.Drawn d : list) {
            Prepared p = prepared.get(d);
            if (p == null || (skipFront && p.front()) || (onlyFront && !p.front())) continue;
            todo.add(p);
        }
        if (todo.isEmpty() || buffer == null) return 0;
        int calls = 0;
        VertexFormat.IndexType type = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS).type();
        buffer.bind();
        int start = 0;
        for (int i = 1; i <= todo.size(); i++) {
            boolean split = i == todo.size() || todo.get(i).texture() != todo.get(start).texture()
                || todo.get(i).quad() != todo.get(i - 1).quad() + 1;
            if (!split) continue;
            Prepared first = todo.get(start);
            int quads = i - start;
            // setDefaultUniforms sets Sampler0..11 from RenderSystem.getShaderTexture (javap): the samplers go after it.
            shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, Minecraft.getInstance().getWindow());
            shader.setSampler("Sampler0", first.texture());
            shader.setSampler("CaSpriteData", dataId);
            frameUniforms.accept(shader);
            shader.apply();
            RenderSystem.enableBlend();
            if (toLayer) RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            else RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
            GL11.glDrawElements(GL11.GL_TRIANGLES, quads * 6, type.asGLType, (long) first.quad() * 6 * type.bytes);
            shader.clear();
            calls++;
            start = i;
        }
        return calls;
    }

    /** Frees LOD states of objects not drawn for a while (called once per frame, cheap). */
    void sweep() {
        if (frame % 300 != 0) return;
        lods.values().removeIf(s -> frame - s.lastUsed >= KEEP_FRAMES);
        if (detected.size() > 256) { detected.clear(); detectedFor.clear(); }
    }

    /** Releases the buffers (resource reload, leaving the world); the textures are released by {@link SkyTextures}. */
    void clear() {
        data.release();
        dataId = 0;
        if (buffer != null) buffer.close();
        buffer = null;
        if (bytes != null) bytes.close();
        bytes = null;
        prepared.clear();
        lods.clear();
        detected.clear();
        detectedFor.clear();
        count = images = impostors = pending = frozen = 0;
        front = false;
    }

    /** Images drawn in the last prepared frame. */
    int images() { return images; }
    /** Impostors drawn in the last prepared frame. */
    int impostors() { return impostors; }
    /** Sprites whose texture or descriptor was still loading. */
    int pending() { return pending; }
    /** Flipbooks frozen for flashes in the last prepared frame. */
    int frozen() { return frozen; }
    /** Level of detail of the impostors drawn, by object (tests): the highest level in use, or −1. */
    int lodLevel() {
        int max = -1;
        for (LodState s : lods.values()) if (s.lastUsed == frame) max = Math.max(max, s.lod.level());
        return max;
    }

    private static double[] reject(double[] v, double[] axis) {
        double d = v[0] * axis[0] + v[1] * axis[1] + v[2] * axis[2];
        return new double[] {v[0] - axis[0] * d, v[1] - axis[1] * d, v[2] - axis[2] * d};
    }

    private static double length(double[] v) { return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]); }

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
}
