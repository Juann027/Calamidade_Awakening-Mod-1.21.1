package dev.calamidade_awakening.client;

import cyou.rimuru.rimulib.mc1211.client.api.FxApi;
import dev.calamidade_awakening.api.EmissionMath;
import dev.calamidade_awakening.api.EnginePasses;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Beam;
import dev.calamidade_awakening.config.ClientConfig;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/**
 * Beams of the current frame (0.9.0). Resolves the beams of every drawn instance (HERO first, then by weight), keeps
 * at most {@code Quality.beams} (16/48/128) and draws them all in the single engine pass "beams". The pass costs one
 * slot of the HERO budget when a drawn HERO effect has beams, otherwise one of the common budget.
 */
final class BeamFrame {
    static final String PROGRAM = "calamidade_awakening:beams";
    static final int TEXELS = 27, ROWS = 128;
    /** 0.16.1: entries of the longitudinal emission table (texels 11..18). */
    static final int ALONG = 8;
    /** An end closer than this to the camera (blocks) marks a beam attached to the viewer (its own laser). */
    static final double ATTACHED = 2.0;

    /** One resolved beam: ends relative to the camera (end before the reveal), its state and the instance clock. */
    record Resolved(StageScene.Sample sample, int index, Vec3 from, Vec3 to, Beam.State state) {
        /** The beam definition. */
        Beam beam() { return sample.kind().beams().get(index); }
        /** End actually drawn (start + reveal × length), camera-relative. */
        Vec3 revealedEnd() { return from.add(to.subtract(from).scale(state.reveal())); }
    }

    private final StageScene scene;
    private final DataTexture texture = new DataTexture(TEXELS, ROWS);
    private final float[] data = new float[TEXELS * 4 * ROWS];
    private List<Resolved> beams = List.of();
    private boolean heroNeeds, normalNeeds;
    /** 0.16.4: quality profile of the frame (material octaves and layers). */
    private String profile = "BALANCED";

    BeamFrame(StageScene scene) { this.scene = scene; }

    /** Resolves the visible beams of the plan, in priority order, capped by the quality. */
    void collect(StageScene.Plan plan, Vec3 camera, float partial) {
        heroNeeds = normalNeeds = false;
        profile = plan.limits().name();
        scene.newFrame();
        List<List<Resolved>> perEffect = new ArrayList<>();
        for (StageScene.Sample sample : plan.effects()) {
            var list = sample.kind().beams();
            if (list.isEmpty()) continue;
            Vec3 center = camera.add(sample.relative());
            var sampler = sample.time().timeline();
            List<Resolved> resolved = new ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                Beam beam = list.get(i);
                Beam.State state = beam.sample(sampler, sample.opacity());
                if (!state.visible()) continue;
                Vec3 from = scene.point(sample.event(), center, sample.basis(), beam.from(), partial);
                Vec3 to = scene.point(sample.event(), center, sample.basis(), beam.to(), partial);
                if (from == null || to == null) continue;
                // 0.10.0: track offsets are in the instance frame (world axes without orientation).
                from = from.add(sample.turn(state.fromX(), state.fromY(), state.fromZ())).subtract(camera);
                to = to.add(sample.turn(state.toX(), state.toY(), state.toZ())).subtract(camera);
                if (from.distanceToSqr(to) < 1e-6) continue;
                resolved.add(new Resolved(sample, i, from, to, state));
            }
            if (resolved.isEmpty()) continue;
            perEffect.add(resolved);
            if (sample.kind().hero()) heroNeeds = true; else normalNeeds = true;
        }
        beams = EnginePasses.cap(perEffect, plan.limits().beams());
    }

    /** Beams kept this frame (camera-relative), for lights linked to beams and for F7. */
    List<Resolved> beams() { return beams; }

    boolean heroNeeds() { return heroNeeds; }
    boolean normalNeeds() { return normalNeeds; }

    /** Uploads the beams and queues the pass. Call only when the pass was paid for. */
    void queue(FxApi.Frame frame) {
        int count = Math.min(beams.size(), ROWS);
        float access = ClientConfig.screenEffects();
        int k = 0;
        for (int i = 0; i < count; i++) {
            Resolved r = beams.get(i);
            Beam.State s = r.state();
            float gain = s.intensity() * s.weight();
            float realAge = (float) r.sample().age();
            // 0: start, core half width
            k = put(k, (float) r.from().x, (float) r.from().y, (float) r.from().z, s.coreWidth() * .5f);
            // 1: end before the reveal, halo half width
            k = put(k, (float) r.to().x, (float) r.to().y, (float) r.to().z, s.haloWidth() * .5f);
            // 2: core color × gain, reveal
            k = put(k, red(s.coreColor()) * gain, green(s.coreColor()) * gain, blue(s.coreColor()) * gain, s.reveal());
            // 3: halo color × gain × screen-effects intensity, pulse count
            float halo = gain * access;
            k = put(k, red(s.haloColor()) * halo, green(s.haloColor()) * halo, blue(s.haloColor()) * halo, s.pulses());
            // 4: pulse travel (blocks), pulse length, pulse gain (screen-effects intensity), noise time
            k = put(k, realAge * s.pulseSpeed(), s.pulseSize(), access,
                realAge / 20f + r.sample().seed() * 37f + r.index() * 5.3f);
            // 5: wave amplitude, wavelength, wave travel (blocks), noise amplitude
            k = put(k, s.waveAmplitude(), s.waveLength(), realAge * s.waveSpeed(), s.noise());
            // 6: attached to the viewer (an end within 2 blocks of the camera): the shader caps the angular width
            boolean attached = r.from().length() < ATTACHED || r.revealedEnd().length() < ATTACHED;
            Emission em = r.beam().emission();
            Emission.State es = em == null ? null : em.sample(r.sample().time().timeline());
            // 6: attached, emissive (0.16.1), backdrop darkening (0.16.1), extended emission texels 19..26 (0.16.4)
            boolean ext = em != null && em.extended();
            k = put(k, attached ? 1 : 0, em != null ? 1 : 0, es == null ? 0 : es.backdrop() * s.weight(), ext ? 1 : 0);
            k = em == null ? k + (TEXELS - 7) * 4 : emission(k, r, em, es, gain, access);
        }
        int id = texture.upload(data, count);
        frame.pass(PROGRAM, u -> {
            u.glTexture("CaBeamData", id);
            u.f4("CaBeamInfo", count, 0, 0, 0);
        });
    }

    /**
     * 0.16.1 (extended in 0.16.4): emission texels 7..26 of a beam: 7 core × intensity, core fraction; 8 inner halo, spread; 9 outer
     * halo, white-hot; 10 body, -, codes, -; 11..18 longitudinal tint × intensity (start to end).
     */
    private int emission(int k, Resolved r, Emission em, Emission.State es, float gain, float access) {
        Beam.State s = r.state();
        float g = gain * es.gain();
        float halo = g * access;
        float coreFraction = s.haloWidth() > 1e-4f ? Math.clamp(s.coreWidth() / s.haloWidth(), 0f, 1f) : 1f;
        Emission.linear(em.coreColor(), c);
        k = put(k, c[0] * es.coreIntensity() * g, c[1] * es.coreIntensity() * g, c[2] * es.coreIntensity() * g, coreFraction);
        Emission.linear(em.haloInner(), c);
        k = put(k, c[0] * es.haloIntensity() * halo, c[1] * es.haloIntensity() * halo, c[2] * es.haloIntensity() * halo, es.haloSpread());
        Emission.linear(em.haloOuter(), c);
        k = put(k, c[0] * es.haloIntensity() * halo, c[1] * es.haloIntensity() * halo, c[2] * es.haloIntensity() * halo, es.whiteHot());
        Emission.linear(s.haloColor(), c);
        float body = es.body() * halo;
        k = put(k, c[0] * body, c[1] * body, c[2] * body, EmissionMath.codes(em, 0));
        var along = em.along();
        for (int i = 0; i < ALONG; i++) {
            float t = i / (ALONG - 1f);
            em.gradientLinear(t, c);
            k = put(k, c[0], c[1], c[2], along == null ? 1 : Math.max(0, along.at(t)));
        }
        if (!em.extended()) return k + 8 * 4;
        // 0.16.4: 19 rim × intensity, rim width; 20 heat, material flag, flicker (multiplies the whole emission); 21..26 the material (EnergyMaterialMath.pack).
        var material = em.material();
        var timeline = r.sample().time().timeline();
        double seconds = r.sample().age() / 20.0;
        float seed = r.sample().seed() + r.index() * .137f;
        float flicker = 1;
        dev.calamidade_awakening.api.v1.EnergyMaterial.State ms = null;
        if (material != null) {
            ms = material.sample(timeline);
            flicker = material.flickerAt(ms.flicker(), seconds, seed);
        }
        Emission.linear(em.rimColor(), c);
        float rim = es.rim() * g;
        k = put(k, c[0] * rim, c[1] * rim, c[2] * rim, em.rimWidth());
        k = put(k, es.heat(), material != null ? 1 : 0, flicker, 0);
        if (material == null) return k + dev.calamidade_awakening.api.EnergyMaterialMath.TEXELS * 4;
        return dev.calamidade_awakening.api.EnergyMaterialMath.pack(material, ms, seconds, seed, g,
            dev.calamidade_awakening.api.EnergyMaterialMath.layers(profile),
            dev.calamidade_awakening.api.EnergyMaterialMath.octaves(profile), data, k);
    }

    private final float[] c = new float[3];

    private int put(int k, float x, float y, float z, float w) {
        data[k] = x; data[k + 1] = y; data[k + 2] = z; data[k + 3] = w;
        return k + 4;
    }

    static float red(int argb) { return ((argb >> 16) & 255) / 255f; }
    static float green(int argb) { return ((argb >> 8) & 255) / 255f; }
    static float blue(int argb) { return (argb & 255) / 255f; }

    /** Pays for this frame's pass from the right pool. */
    EnginePasses.Pool pay(dev.calamidade_awakening.api.PassBudget budget) {
        return beams.isEmpty() ? EnginePasses.Pool.NONE : EnginePasses.pay(budget, heroNeeds, normalNeeds);
    }
}
