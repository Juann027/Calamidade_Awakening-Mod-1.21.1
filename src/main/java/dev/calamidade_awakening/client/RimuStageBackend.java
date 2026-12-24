package dev.calamidade_awakening.client;

import cyou.rimuru.rimulib.mc1211.client.api.FxApi;
import dev.calamidade_awakening.CalamidadeAwakening;
import dev.calamidade_awakening.client.geometry.Timeline;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/**
 * One shared RimuLib layer. Pass order in a frame: the sky pass (0.12.0: sky layers, vanilla sun and moon hidden, world
 * darkening; outside the budget), the lights pass (0.9.0, so effects and atmosphere stay on top),
 * the terrain pass (0.11.0: heat over edited terrain and falling stand-ins), the engine field (one pass for all
 * selected marks), the addon passes (card shaders and post layers), the beams pass (0.9.0) and the atmosphere pass
 * (0.8.0). Addon passes and the beams, terrain and lights passes spend the per-frame budget: the HERO pool for HERO
 * effects, the common pool for the others; the engine passes are paid first (beams, terrain, lights), because one pass
 * serves every drawn effect.
 */
public final class RimuStageBackend implements PostBackend {
    /** No retained Frame/Uniforms references. The driver can defer a pass until the composition phase. */
    private record Bindings(cyou.rimuru.rimulib.mc1211.client.render.Uniforms target) implements Uniforms {
        public void f1(String name, float x) { target.f1(name, x); }
        public void f3(String name, float x, float y, float z) { target.f3(name, x, y, z); }
        public void f4(String name, float x, float y, float z, float w) { target.f4(name, x, y, z, w); }
        public void glTexture(String name, int texture) { target.glTexture(name, texture); }
    }

    private record Submission(FxApi.Frame target) implements Frame {
        public void pass(String program, java.util.function.Consumer<Uniforms> bind) {
            target.pass(program, raw -> bind.accept(new Bindings(raw)));
        }
    }

    private final FrameCoordinator coordinator;
    private final CameraBackend films;
    private final AtmosphereFrame atmosphere;
    private final BeamFrame beams;
    private final LightFrame lights;
    private final TerrainFrame terrain;
    private final SkyFrame sky;
    private final NativeScreenFrame nativeScreen;
    /** 0.16.7: surface decals, drawn in the terrain surface pass. */
    private final DecalFrame decals;
    private final CameraMotion motion = new CameraMotion();
    @Override public float shake() { return motion.amount(); }
    @Override public String shakeSource() { return motion.summary(); }

    private boolean historyActive;
    private Object historyLevel;
    private int historyWidth, historyHeight;
    private Vec3 historyCamera;
    private FxApi.Stage stage;
    private final FxApi.Layer layer = this::draw;
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private final java.util.Set<String> failedPosts = new java.util.HashSet<>();
    /** Lens uniforms without lenses (0.12.0). */
    private static final float[] NO_LENSES = new float[12];

    RimuStageBackend(FrameCoordinator coordinator, CameraBackend films, AtmosphereFrame atmosphere, BeamFrame beams,
                     LightFrame lights, TerrainFrame terrain, SkyFrame sky, StageScene scene, DecalFrame decals) {
        this.decals = decals;
        this.sky = sky;
        this.coordinator = coordinator;
        this.films = films;
        this.atmosphere = atmosphere;
        this.beams = beams;
        this.lights = lights;
        this.terrain = terrain;
        this.nativeScreen = new NativeScreenFrame(scene);
    }

    @Override public void install() {
        if (stage != null) return;
        stage = FxApi.stage(CalamidadeAwakening.ID);
        stage.add(layer);
    }

    private void draw(FxApi.Frame frame) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) { historyActive=false; return; }
        motion.reset();
        // The screen accumulator belongs to this stage. Never inherit displacement from a previous draw.
        frame.screen().shake = 0;
        var view = mc.gameRenderer.getMainCamera();
        Vec3 camera = view.getPosition();
        var look = view.getLookVector();
        Vec3 forward=new Vec3(look.x(),look.y(),look.z());
        StageScene.Plan plan = coordinator.plan(camera, forward, frame.partial());
        nativeScreen.begin(plan.quality(),camera,forward,frame.partial(),!mc.options.hideLightningFlash().get());
        float orbit = films.orbitalMix(frame.partial());
        // 0.12.0: the sky pass first, so lights, effects, beams and the atmosphere stay in front of the sky layers and
        // the eclipse darkens the world under them. Outside the addon budget and independent of the frustum.
        sky.collect(camera, frame.partial(), plan.limits());
        Frame submission = new Submission(frame);
        boolean skyQueued = sky.draw(submission, camera, frame.partial(), plan.limits(), atmosphere);
        atmosphere.skyPass(skyQueued, skyQueued ? sky.lenses() : NO_LENSES);
        PerfOverlay.sky(skyQueued ? Math.min(sky.layers().size(), SkyFrame.ROWS) : 0, sky.candidates(), skyQueued);
        beams.collect(plan, camera, frame.partial());
        terrain.collect(plan, camera, frame.partial());
        lights.collect(plan, camera, frame.partial(), terrain, coordinator.coverage(), coordinator.relief());
        // 0.16.7: surface decals of every resident instance and the detached aftermath (own caps, no pass of their own).
        decals.collect(camera, frame.partial(), plan.limits().name());
        int effectPasses=0;
        if (!plan.effects().isEmpty() || orbit > .001f) effectPasses=drawEffects(frame, submission, plan, orbit);
        else {
            // Fase 4: light-only instances light the world even when no instance is drawn (the engine pays the pass).
            var pool = lights.pay(new dev.calamidade_awakening.api.PassBudget(0, 0));
            if (pool.drawn()) lights.queue(submission);
            effectPasses=pool.drawn()?1:0;
            PerfOverlay.lights(pool.drawn() ? Math.min(lights.lights().size(), LightFrame.ROWS) : 0, pool);
            lights.report(pool.drawn());
            // 0.16.7: aftermath decals outlive their instances; the engine pays their shared surface pass.
            if (decals.any()) {
                terrain.queue(submission, plan.quality(), films.seconds(frame.partial()), !mc.options.hideLightningFlash().get(),
                    decals, false, camera);
                effectPasses++;
                PerfOverlay.terrain(0, 0, dev.calamidade_awakening.api.EnginePasses.Pool.ENGINE);
            }
        }
        PerfOverlay.decals(decals.summary());
        PerfOverlay.decalReceivers(decals);
        PerfOverlay.coverage(plan.coverage(), lights.coverageCounters());
        // 0.8.0: one engine pass for the mixed atmosphere, last, so exposure and tint cover the whole scene.
        // Not charged to the addon budget and independent of the frustum (the sky stays when you turn away).
        boolean queued = atmosphere.draw(submission, camera, frame.partial());
        PerfOverlay.atmosphere(atmosphere.active(), queued);
        // A single shared native pass after the atmosphere; optional and independently bounded.
        boolean nativeQueued=nativeScreen.queue(submission, !skyQueued && effectPasses == 0 && !queued);
        PerfOverlay.screenEffects(nativeScreen.distortions(),nativeScreen.impacts());
        boolean historyQueued=afterimage(frame,mc,camera);
        // 0.22.x: the colour drained during a hit-stop (HitStopFrame holds the image itself).
        float stopDrain=HitStopFrame.desaturation();
        if(stopDrain>0) frame.screen().desaturate=Math.max(frame.screen().desaturate,stopDrain);
        if(nativeQueued) effectPasses++;
        if(historyQueued) effectPasses++;
        // ScreenFx.idle omits bloom in RimuLib 1.3.0. Only wake a stage with no other work.
        if(frame.screen().bloom>.001f && frame.screen().idle() && !skyQueued && effectPasses==0 && !queued){
            frame.pass("composite_wake",u->{});
            effectPasses++;
        }
        frame.screen().shake = motion.amount();
        PerfOverlay.passes(effectPasses);
    }

    private int drawEffects(FxApi.Frame frame, Frame submission, StageScene.Plan plan, float orbit) {
        Minecraft mc = Minecraft.getInstance();
        List<StageScene.Sample> marks = plan.volumes();
        float time = films.seconds(frame.partial());
        int passes = 0;
        // 0.9.0: the shared engine passes are paid first, because one pass serves every drawn effect.
        var budget = new dev.calamidade_awakening.api.PassBudget(plan.limits().marks(), plan.limits().heroPasses());
        var beamPool = beams.pay(budget);
        // 0.11.0: the terrain pass before the lights: a falling stand-in is the object itself, its light a bonus.
        var terrainPool = terrain.pay(budget);
        var lightPool = lights.pay(budget);
        if (lightPool.drawn()) {
            lights.queue(submission);
            passes++;
        }
        // 0.16.7: the decals ride the terrain surface pass; when the terrain pool did not pay (no heat, or its pool is
        // spent) the engine pays one pass for the decals alone, bounded by the decal caps (like the coverage lights).
        boolean decalsOnly = !terrainPool.drawn() && decals.any();
        if (terrainPool.drawn() || decalsOnly) {
            terrain.queue(submission, plan.quality(), time, !mc.options.hideLightningFlash().get(), decals, terrainPool.drawn(),
                Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
            passes++;
        }
        PerfOverlay.terrain(terrainPool.drawn() ? terrain.zones() : 0, terrainPool.drawn() ? terrain.standIns() : 0,
            decalsOnly ? dev.calamidade_awakening.api.EnginePasses.Pool.ENGINE : terrainPool);
        if (!marks.isEmpty() || orbit > .001f) {
            passes++;
            frame.pass("awakening_field", uniforms -> {
                uniforms.f1("AwakeningCount", marks.size());
                uniforms.f1("AwakeningSteps", plan.quality().steps);
                uniforms.f2("AwakeningScene", orbit, time);
                for (int i = 0; i < 4; i++) {
                    StageScene.Sample mark = i < marks.size() ? marks.get(i) : null;
                    if (mark == null) {
                        uniforms.f4("AwakeningMark" + i, 0, 0, 0, 0);
                        uniforms.f4("AwakeningData" + i, 0, 0, 0, 0);
                    } else {
                        Vec3 p = mark.relative();
                        uniforms.f4("AwakeningMark" + i, (float) p.x, (float) p.y, (float) p.z, (float) mark.kind().radius);
                        uniforms.f4("AwakeningData" + i, mark.progress(), mark.opacity(), mark.seed(), mark.kind().volume.shaderMode);
                    }
                }
            });
        }
        // Addon passes: card shaders and post layers spend one per-frame budget in the plan's priority order. Since
        // 0.9.0 there are two pools: HERO effects spend their own (1/2/3), NORMAL ones the common pool (1/2/4); the
        // plan lists HERO instances first. Post layers are charged for every pass they really queue. Since 0.6.2 a
        // post layer is always called for its visible instance, even with no pass left, so its screen effects apply.
        boolean flashAllowed = !mc.options.hideLightningFlash().get();
        int heroes = 0;
        for (var sample : plan.effects()) {
            nativeScreen.collect(sample);
            boolean hero = sample.kind().hero();
            if (hero) heroes++;
            var addon = sample.kind().addon();
            if (addon != null && addon.card().shader() != null && budget.take(hero)) {
                passes++;
                frame.pass(addon.card().shader().toString(), u -> {
                    u.v3("CaCenter", sample.relative());
                    u.f4("CaEffect", sample.progress(), sample.opacity(), sample.seed(), (float)sample.kind().radius);
                    u.f1("CaFlashAllowed", flashAllowed ? 1 : 0);
                });
            }
            String id = sample.kind().networkKey();
            var post = dev.calamidade_awakening.api.v1.client.AddonLayers.post(id);
            if (post == null || failedPosts.contains(id)) continue;
            // Local age drives phases and tracks (equal to the real age without sustain, as in 0.6).
            var context = new dev.calamidade_awakening.api.v1.client.AddonLayers.Post(frame, sample.time(),
                sample.relative(), sample.distance(), sample.localAge(), sample.age(), sample.event().order(),
                plan.quality(), flashAllowed, budget.left(hero), sample.basis().yaw, sample.basis().pitch,
                (style,amount)->nativeScreen.impact(sample,style,amount),
                (distortion,amount)->nativeScreen.distortion(sample,distortion,amount));
            try {
                post.accept(context);
            } catch (RuntimeException failure) {
                // Disable a broken layer instead of logging every frame or breaking the shared stage.
                failedPosts.add(id);
                LOGGER.error("Post layer {} failed and was disabled for this session", id, failure);
            }
            motion.request(frame.screen().shake, id, sample.event().order());
            frame.screen().shake = 0;
            // Count what was really queued, including passes issued before a failure.
            budget.charge(hero, context.used());
            passes += context.used();
        }
        if (beamPool.drawn()) {
            beams.queue(submission);
            passes++;
        }
        PerfOverlay.beams(beamPool.drawn() ? beams.rows() : 0, beamPool);
        PerfOverlay.beamPaths(beamPool.drawn() ? beams.pathStats() : null);
        PerfOverlay.lights(lightPool.drawn() ? Math.min(lights.lights().size(), LightFrame.ROWS) : 0, lightPool);
        lights.report(lightPool.drawn());
        PerfOverlay.heroes(heroes, budget.used(true));
        PerfOverlay.passCut(budget.refused() > 0);
        float strongest = 0;
        float intensity = dev.calamidade_awakening.config.ClientConfig.screenEffects();
        boolean shakes = dev.calamidade_awakening.config.ClientConfig.cameraShake()
            && dev.calamidade_awakening.config.ClientConfig.motionEffects();
        float flash = 0, monochrome = 0;
        boolean allowFlash = !mc.options.hideLightningFlash().get();
        int flashColor = 0xFFFFFFFF;
        for (StageScene.Sample mark : plan.effects()) {
            // Selective trail bloom is composed before RimuLib. Do not request a second implicit bloom for
            // an ordinary addon consisting entirely of its own beams/trails/lights.
            if(mark.kind().definition()==null || mark.kind().volume != dev.calamidade_awakening.api.VisualKind.Volume.NONE)
                strongest = Math.max(strongest, mark.opacity());
            double onset = mark.kind() == dev.calamidade_awakening.api.VisualKind.PRISM ? .10
                : mark.kind() == dev.calamidade_awakening.api.VisualKind.NEXUS ? .60 : .58;
            float release = (float) (Timeline.envelope(mark.progress(), onset, onset + .02, onset + .045, onset + .17)
                * Math.max(0, 1 - mark.distance() / 64));
            motion.builtIn(mark.kind().definition() == null, release, intensity, shakes,
                mark.kind().networkKey(), mark.event().order());
            if (!allowFlash) continue;
            var definition = mark.kind().definition();
            float tint = release * .09f;
            if (definition != null && definition.impact() != null) {
                var cue = definition.impact();
                float weight = cue.weight(mark.localAge()) * (float)Math.clamp(1 - mark.distance() / 64, 0, 1);
                tint = 0;
                if (cue.style() == dev.calamidade_awakening.api.v1.Effects.ImpactStyle.MONOCHROME)
                    monochrome = Math.max(monochrome, weight);
                else tint = weight;
            }
            if (tint > flash) {
                flash = tint;
                flashColor = mark.kind().color;
            }
        }
        // Engine screen effects follow the same accessibility settings as addon post layers (0.6.2).
        frame.screen().bloom = Math.max(frame.screen().bloom, strongest * .18f * intensity);
        if (flash * intensity > .001f) frame.screen().addFlash(flashColor, flash * intensity);
        if (monochrome * intensity > .001f) {
            frame.screen().desaturate = Math.max(frame.screen().desaturate, monochrome * intensity);
            frame.screen().contrast = Math.max(frame.screen().contrast, monochrome * .65f * intensity);
        }
        return passes;
    }

    /**
     * RimuLib's afterimage uniform requires a previously held frame. Its public keep/kept path allows a single
     * bounded history texture without freezing subsequent frames. Prime first, then blend while the request lives.
     */
    private boolean afterimage(FxApi.Frame frame,Minecraft mc,Vec3 camera) {
        float amount=frame.screen().afterimage;
        frame.screen().afterimage=0;
        if(amount<=.001f || !dev.calamidade_awakening.config.ClientConfig.motionEffects()){
            historyActive=false; historyLevel=null; historyCamera=null; return false;
        }
        int width=mc.getMainRenderTarget().width, height=mc.getMainRenderTarget().height;
        boolean valid=historyActive && historyLevel==mc.level && historyWidth==width && historyHeight==height
            && historyCamera!=null && historyCamera.distanceToSqr(camera)<64;
        frame.screen().keep=1;
        if(valid) frame.pass("afterimage",u->{
            u.kept("CaPrevious");
            u.f1("CaHistoryWeight",Math.min(.75f,amount));
        });
        historyActive=true; historyLevel=mc.level; historyWidth=width; historyHeight=height; historyCamera=camera;
        return valid;
    }

    @Override public void releaseScreen() {
        beams.releaseData();
        terrain.releaseData();
        lights.releaseData();
        sky.releaseData();
        motion.reset();
        nativeScreen.release();
        historyActive=false; historyLevel=null; historyCamera=null;
        HitStopFrame.release();
        FilmPanelsFrame.clear();
    }
}
