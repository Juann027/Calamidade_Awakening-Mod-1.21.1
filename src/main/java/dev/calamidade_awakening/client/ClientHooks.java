package dev.calamidade_awakening.client;

import dev.calamidade_awakening.net.EndReason;
import cyou.rimuru.rimulib.mc1211.client.api.FilmApi;
import cyou.rimuru.rimulib.mc1211.client.api.NetClientApi;
import cyou.rimuru.rimulib.mc1211.client.api.MenuApi;
import cyou.rimuru.rimulib.mc1211.api.SkillApi;
import dev.calamidade_awakening.CalamidadeAwakening;
import dev.calamidade_awakening.api.VisualKind;
import dev.calamidade_awakening.item.AwakeningSkill;
import dev.calamidade_awakening.item.AwakeningSkills;
import dev.calamidade_awakening.net.CastRequest;
import dev.calamidade_awakening.net.StageEvent;
import dev.calamidade_awakening.client.geometry.MeshRenderer;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.lwjgl.glfw.GLFW;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

@EventBusSubscriber(modid = CalamidadeAwakening.ID, value = Dist.CLIENT)
public final class ClientHooks {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final StageScene SCENE = new StageScene();
    private static final FrameCoordinator COORDINATOR = new FrameCoordinator(SCENE);
    private static final StageFilms FILMS = new StageFilms();
    /** Global events (0.12.0). */
    private static final WorldEventsClient WORLD = new WorldEventsClient();
    /** Dimension skies (0.12.0). */
    private static final SkyProfilesClient PROFILES = new SkyProfilesClient();
    private static final AtmosphereFrame ATMOSPHERE = new AtmosphereFrame(SCENE, WORLD, PROFILES);
    private static final BeamFrame BEAMS = new BeamFrame(SCENE);
    private static final LightFrame LIGHTS = new LightFrame(SCENE);
    /** Terrain edit states from the server and the terrain pass (0.11.0). */
    private static final TerrainClient TERRAIN = new TerrainClient();
    private static final TerrainFrame TERRAIN_FRAME = new TerrainFrame(SCENE, TERRAIN);
    private static final TerrainMeshes TERRAIN_MESHES = new TerrainMeshes(TERRAIN);

    static {
        // 0.16.6: Point.terrainFront follows the client's view of the authoritative job clock.
        StageScene.fronts = (event, center, basis, edit, up, partial) -> {
            var level = Minecraft.getInstance().level;
            if (level == null) return null;
            return TERRAIN.frontPoint(event, dev.calamidade_awakening.api.VisualKind.byId(event.visual()), edit,
                level.getGameTime() + partial, center, basis, up);
        };
    }
    /** Sky layers of the frame (0.12.0). */
    private static final SkyFrame SKY = new SkyFrame(SCENE, WORLD, PROFILES);
    /** Custom sky backgrounds of the frame (0.14.0). */
    private static final BackdropFrame BACKDROP = new BackdropFrame(SCENE, WORLD, PROFILES);
    /** Star fields and nebulae of the frame (0.14.0, phase 3). */
    private static final SkyObjectsFrame SKY_OBJECTS = new SkyObjectsFrame(SCENE, WORLD, PROFILES);
    /** Overrides of the vanilla sun and moon (0.16.1), applied at the vanilla celestial draws. */
    private static final CelestialFrame CELESTIAL = new CelestialFrame(SCENE, WORLD, PROFILES);
    /** Surface decals (0.16.7): resolved per frame, drawn in the terrain surface pass, textures in the cookie atlas. */
    private static final DecalFrame DECALS = new DecalFrame(SCENE, LIGHTS.cookies());
    private static final RimuStageBackend BACKEND = new RimuStageBackend(COORDINATOR, FILMS, ATMOSPHERE, BEAMS, LIGHTS,
        TERRAIN_FRAME, SKY, SCENE, DECALS);
    private static final MeshRenderer GEOMETRY = new MeshRenderer();
    /** Native trails and ribbons (0.16.0): own lane, batched world geometry after the meshes. */
    private static final TrailFrame TRAILS = new TrailFrame(SCENE);
    static {
        CostProbe.install(COORDINATOR);
        PerfOverlay.qualityLine = ClientHooks::qualityLine;
        dev.calamidade_awakening.api.v1.client.ProfileSkyEffects.engine(PROFILES::replacesSky);
        dev.calamidade_awakening.api.v1.client.SurfaceDecals.engine(DECALS::clear, DECALS::clear, DECALS::resident,
            DECALS::detachedCount);
        SKY.backdrop(BACKDROP);
        ATMOSPHERE.backdrop(BACKDROP);
        SKY_OBJECTS.bind(SKY, ATMOSPHERE);
        SKY_OBJECTS.textures(BACKDROP.textures());
        SKY.objects(SKY_OBJECTS);
        ATMOSPHERE.objects(SKY_OBJECTS);
        SKY.celestial(CELESTIAL);
        BACKDROP.celestial(CELESTIAL);
        SKY_OBJECTS.celestial(CELESTIAL, BACKDROP);
        StageScene.skySockets = SKY_OBJECTS::modelSocket;
        StageScene.cinematicPoints = (order, object, socket) -> SKY_OBJECTS.cinematicPoint(order, object, socket);
        CelestialFrame.objectDirections = SKY_OBJECTS::objectDirection;
    }

    /** Game time of the client level (0, without one). */
    private static double now() {
        var level = Minecraft.getInstance().level;
        return level == null ? 0 : level.getGameTime();
    }

    /** 0.16.7: surface decals of this client (client API, commands, tests). */
    static DecalFrame decals() { return DECALS; }

    /** 0.16.7: one-line decal summary of the last frame (tests). */
    public static String decalSummary() { return DECALS.summary(); }

    /** 0.16.7 receiver masks: summary line (F7, tests). */
    public static String decalReceiverSummary() { return DECALS.receiverSummary(); }

    /**
     * 0.16.7 receiver fix: a client block change (from {@code LevelRenderer.blockChanged}); updates the surface-locked
     * decal masks that contain it. Render thread.
     */
    public static void decalBlockChanged(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState before,
                                         net.minecraft.world.level.block.state.BlockState after) {
        var level = Minecraft.getInstance().level;
        if (level != null) DECALS.blockChanged(level, pos, before, after);
    }

    @SubscribeEvent
    public static void chunkLoaded(net.neoforged.neoforge.event.level.ChunkEvent.Load event) {
        chunkChanged(event);
    }

    @SubscribeEvent
    public static void chunkUnloaded(net.neoforged.neoforge.event.level.ChunkEvent.Unload event) {
        chunkChanged(event);
    }

    private static void chunkChanged(net.neoforged.neoforge.event.level.ChunkEvent event) {
        if (!(event.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel level)) return;
        var pos = event.getChunk().getPos();
        Minecraft.getInstance().execute(() -> {
            if (Minecraft.getInstance().level == level) DECALS.chunkChanged(pos.x, pos.z);
        });
    }

    /** Last post-stage displacement strength and active scene size for the in-game test mod. */
    public static float shake() { return BACKEND.shake(); }
    public static int activeInstances() { return SCENE.size(); }

    static String diagnostics() {
        return "film " + FILMS.owner() + " | shake " + BACKEND.shakeSource()
            + " | ends " + ended + " " + (lastEnd == null ? "-" : lastEnd + "#" + lastOrder);
    }

    private static EndReason lastEnd;
    private static long lastOrder, ended;

    private static void terminate(long order, EndReason reason) {
        if (!SCENE.remove(order)) return;
        lastEnd = reason;
        lastOrder = order;
        ended++;
        TRAILS.stopped(order, reason);
        if (reason.cancelDecals()) DECALS.cancel(order, now());
        TERRAIN.forget(order);
        FILMS.end(order);
        COORDINATOR.invalidate();
    }

    private static void changeLevel(net.minecraft.client.multiplayer.ClientLevel level) {
        if (!SCENE.updateLevel(level)) return;
        lastEnd = level == null ? EndReason.DISCONNECT : EndReason.LEVEL_CHANGE;
        lastOrder = 0;
        FILMS.cancel();
        TERRAIN.clear();
        TERRAIN_MESHES.clear();
        TRAILS.clear();
        DECALS.clear();
        dev.calamidade_awakening.client.boss.AnchorCache.clear();
        COORDINATOR.invalidate();
        BACKEND.releaseScreen();
    }

    /** 0.16.7: {resident, detached, drawn} decals (tests). */
    public static int[] decalCounts() { return new int[] {DECALS.resident(), DECALS.detachedCount(), DECALS.count()}; }

    /** The frame's celestial overrides (0.16.1; the vanilla celestial stage reaches them through CelestialStage). */
    static CelestialFrame celestial() { return CELESTIAL; }

    /** Celestial counters since start (0.16.1, tests): see {@code CelestialFrame} indices. */
    public static long[] celestialCounters() { return CELESTIAL.counters(); }
    /** Sky objects resolved by the motion hierarchy in the last frame and how many fell back (0.16.2 hotfix B, tests). */
    public static int[] skyMotion() { return SKY_OBJECTS.motionCounts(); }

    /** Celestial vanilla shares of this frame (0.16.1, tests): {sun, moon}. */
    public static float[] celestialVanilla() { return new float[] {CELESTIAL.vanillaShare(0), CELESTIAL.vanillaShare(1)}; }

    /** True when the last frame's vanilla bodies were handled at the vanilla stage (0.16.1, tests). */
    public static boolean celestialAtStage() { return CELESTIAL.handledAtStage(); }

    /** F7 line of the celestial overrides (0.16.1), empty without any. */
    public static String celestialSummary() { return CELESTIAL.summary(); }
    private static final Map<VisualKind, KeyMapping> DEMOS = new LinkedHashMap<>();
    private static final KeyMapping QUALITY = new KeyMapping("key.calamidade_awakening.quality",
        GLFW.GLFW_KEY_F8, "key.categories.calamidade_awakening");
    private static final KeyMapping CANCEL = new KeyMapping("key.calamidade_awakening.cancel",
        GLFW.GLFW_KEY_O, "key.categories.calamidade_awakening");

    private static int defaultKey(VisualKind kind) {
        if (kind == VisualKind.LATTICE) return GLFW.GLFW_KEY_U;
        if (kind == VisualKind.VEIL) return GLFW.GLFW_KEY_I;
        if (kind == VisualKind.PRISM) return GLFW.GLFW_KEY_K;
        if (kind == VisualKind.AURORA) return GLFW.GLFW_KEY_V;
        if (kind == VisualKind.NEXUS) return GLFW.GLFW_KEY_Y;
        return GLFW.GLFW_KEY_UNKNOWN;
    }

    // No bus attribute: FML routes each listener by event type (IModBusEvent -> mod bus).
    @EventBusSubscriber(modid = CalamidadeAwakening.ID, value = Dist.CLIENT)
    public static final class Setup {
        @SubscribeEvent
        public static void client(FMLClientSetupEvent event) {
            // Accessibility settings editable from the mod list (0.6.2).
            net.neoforged.fml.ModList.get().getModContainerById(dev.calamidade_awakening.CalamidadeAwakening.ID)
                .ifPresent(container -> container.registerExtensionPoint(
                    net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
                    net.neoforged.neoforge.client.gui.ConfigurationScreen::new));
            NetClientApi.receive(dev.calamidade_awakening.net.EndEffect.PACKET, (packet, context) ->
                Minecraft.getInstance().execute(() -> terminate(packet.order(), packet.reason())));
            NetClientApi.receive(dev.calamidade_awakening.net.LiveList.PACKET, (packet, context) ->
                Minecraft.getInstance().execute(() -> {
                    var gone = SCENE.reconcile(packet.orders());
                    for (long order : gone) terminate(order, EndReason.RECONCILED);
                    if (!gone.isEmpty()) {
                        LOGGER.warn("Dropped {} effect instance(s) the server no longer has: {}", gone.size(), gone);
                        COORDINATOR.invalidate();
                    }
                }));
            NetClientApi.receive(dev.calamidade_awakening.net.TerrainSync.PACKET, (packet, context) ->
                Minecraft.getInstance().execute(() -> TERRAIN.receive(packet)));
            NetClientApi.receive(dev.calamidade_awakening.net.TerrainProgressSync.PACKET, (packet, context) ->
                Minecraft.getInstance().execute(() -> TERRAIN.receive(packet)));
            NetClientApi.receive(dev.calamidade_awakening.net.ReleaseEffect.PACKET, (packet, context) ->
                Minecraft.getInstance().execute(() -> {
                    SCENE.release(packet.order(), packet.age());
                    COORDINATOR.invalidate();
                }));
            NetClientApi.receive(dev.calamidade_awakening.net.WorldEventSync.PACKET, (packet, context) ->
                Minecraft.getInstance().execute(() -> WORLD.receive(packet)));
            NetClientApi.receive(dev.calamidade_awakening.net.SkyProfileSync.PACKET, (packet, context) ->
                Minecraft.getInstance().execute(() -> PROFILES.receive(packet)));
            NetClientApi.receive(dev.calamidade_awakening.net.WorldEventEnd.PACKET, (packet, context) ->
                Minecraft.getInstance().execute(() -> WORLD.end(packet.key())));
            NetClientApi.receive(StageEvent.PACKET, (packet, context) ->
                Minecraft.getInstance().execute(() -> receive(packet)));
            event.enqueueWork(() -> {
                BACKEND.install();
                cyou.rimuru.rimulib.mc1211.client.api.UiApi.onMenuDraw((graphics,partial) -> {
                    var set = cyou.rimuru.rimulib.mc1211.client.magic.WhiteSpace.openSet();
                    if (set != AwakeningSkills.SET) return;
                    var chosen = cyou.rimuru.rimulib.mc1211.client.magic.ClientSkills.selected(set);
                    if (!(chosen instanceof AwakeningSkill skill)) return;
                    var panel = dev.calamidade_awakening.api.v1.client.AddonLayers.panel(skill.visual.networkKey());
                    if (panel == null) return;
                    graphics.pose().pushPose();
                    try { panel.accept(new dev.calamidade_awakening.api.v1.client.AddonLayers.Panel(graphics,partial)); }
                    finally { graphics.pose().popPose(); }
                });
                FilmApi.enableKey();
                MenuApi.source(CalamidadeAwakening.ID).order(5);
            });
        }

        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent event) {
            for (VisualKind kind : VisualKind.values()) {
                KeyMapping key = new KeyMapping("key.calamidade_awakening." + kind.key, defaultKey(kind), "key.categories.calamidade_awakening");
                DEMOS.put(kind, key);
                event.register(key);
            }
            event.register(dev.calamidade_awakening.client.holo.AtlasWorld.OPEN);
            event.register(dev.calamidade_awakening.client.holo.AtlasInput.RECALL);
            event.register(dev.calamidade_awakening.client.holo.AtlasInput.CURSOR);
            event.register(PerfOverlay.TOGGLE);
            event.register(QUALITY);
            event.register(CANCEL);
        }

        /** 0.14.0: background textures and their CPU copies are released on resource reload and built again on use. */
        @SubscribeEvent
        public static void reloadListeners(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager -> {
                LOGGER.debug("Resource reload: releasing sky background textures and sky object meshes");
                BACKDROP.clear();
                SKY_OBJECTS.clear();
                // 0.16.1: celestial textures are looked up again (a resource pack may add or remove them).
                Minecraft.getInstance().execute(CELESTIAL::clear);
                // 0.15.0: cookie images may have changed with the resource packs; they load again on use.
                Minecraft.getInstance().execute(() -> LIGHTS.cookies().clear());
                // 0.16.0: trail buffers and the trail texture cache are rebuilt on use; histories stay.
                Minecraft.getInstance().execute(TRAILS::release);
                // 0.16.7: the decal data texture is rebuilt on use; decal images reload with the cookie atlas.
                Minecraft.getInstance().execute(DECALS::release);
                Minecraft.getInstance().execute(BACKEND::releaseScreen);
            });
        }

        @SubscribeEvent
        public static void shaders(RegisterShadersEvent event) throws IOException {
            GEOMETRY.shader(null);
            // 0.16.0: native trails.
            TRAILS.shader(null);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "trail"), TrailFrame.FORMAT), TRAILS::shader);
            // 0.16.1: composite of the shared selective bloom of emissive trails.
            TRAILS.glowShader(null);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "emission_bloom"), DefaultVertexFormat.POSITION),
                TRAILS::glowShader);
            TRAILS.glowDownShader(null);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "emission_bloom_down"), DefaultVertexFormat.POSITION),
                TRAILS::glowDownShader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "energy"),
                DefaultVertexFormat.POSITION_COLOR), GEOMETRY::shader);
            // 0.14.0 (phase 3): stars, constellation lines and nebulae drawn in AFTER_SKY.
            SKY_OBJECTS.starShader(null);
            SKY_OBJECTS.nebulaShader(null);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "sky_stars"), SkyObjectsFrame.STAR_FORMAT),
                SKY_OBJECTS::starShader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "sky_nebula"), DefaultVertexFormat.POSITION_TEX),
                SKY_OBJECTS::nebulaShader);
            // 0.14.0 (phase 4): images, flipbooks and impostors drawn in AFTER_SKY.
            // 0.16.1: celestial overrides drawn at the vanilla sun and moon stage.
            CELESTIAL.shader(null);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "celestial"), DefaultVertexFormat.POSITION_TEX),
                CELESTIAL::shader);
            SKY_OBJECTS.spriteShader(null);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "sky_sprite"), SkySprites.FORMAT),
                SKY_OBJECTS::spriteShader);
            // 0.17.0: Blockbench sky models (static meshes, bone matrices in a data texture).
            SKY_OBJECTS.modelShader(null);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "sky_model"), SkyModels.FORMAT),
                SKY_OBJECTS::modelShader);
            // 0.17.1: background and depth reset of cinematic windows (one screen quad per open window).
            SKY_OBJECTS.windowShader(null);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CalamidadeAwakening.ID, "cinematic_window"), DefaultVertexFormat.POSITION),
                SKY_OBJECTS::windowShader);
        }
    }

    private static void receive(StageEvent packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        changeLevel(mc.level);
        if (!SCENE.accept(packet, mc.level)) return;
        COORDINATOR.invalidate();
        VisualKind kind = VisualKind.byId(packet.visual());
        boolean caster = packet.caster().equals(mc.player.getUUID());
        long age = mc.level.getGameTime() - packet.tick();
        var started = dev.calamidade_awakening.api.v1.client.AddonLayers.start(kind.networkKey());
        if (started != null) {
            try {
                started.accept(new dev.calamidade_awakening.api.v1.client.AddonLayers.Start(mc.level, packet.center(),
                    age, (packet.seed() & 0xFFFFL) / 65535f, caster, packet.order()));
            } catch (RuntimeException failure) {
                LOGGER.error("Start listener for {} failed", kind.networkKey(), failure);
            }
        }
        boolean customFilm = dev.calamidade_awakening.api.v1.client.AddonLayers.film(kind.networkKey()) != null;
        // 0.17.1: a cinematic scene camera plays for the caster or, with Audience.EVERYONE, for every recipient.
        var cinematicCamera = kind.cinematic() == null ? null : kind.cinematic().camera();
        boolean audience = caster || cinematicCamera != null
            && cinematicCamera.audience() == dev.calamidade_awakening.api.v1.CinematicCamera.Audience.EVERYONE;
        // Late recipients receive effects at their actual age, but never a delayed film.
        if ((kind.film || customFilm || cinematicCamera != null || kind.addon() != null && !kind.addon().card().camera().isEmpty())
            && audience && Math.abs(age) <= 8) FILMS.start(packet.center(), kind, packet.order());
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        changeLevel(mc.level);
        SCENE.tick(mc.level);
        WORLD.tick(mc.level);
        PerfOverlay.world(WORLD.visible(mc.level));
        PerfOverlay.skyState(PROFILES.state(mc.level));
        // Terrain states of instances that expired on this client (the end may still be in flight).
        TERRAIN.orders().removeIf(order -> !SCENE.has(order));
        if (mc.level != null) TERRAIN.dust(mc.level, SCENE.events());
        COORDINATOR.invalidate();
        while (CANCEL.consumeClick()) FILMS.cancel();
        // 0.17.1: death ends any film (the camera returns to the player at once).
        if (mc.player == null || mc.player.isDeadOrDying()) FILMS.cancel();
        FILMS.tick();
        PerfOverlay.tick();
        CostProbe.tick();
        while (QUALITY.consumeClick()) {
            var mode = COORDINATOR.cycleQuality();
            if (mc.player != null) mc.player.displayClientMessage(mode == dev.calamidade_awakening.api.QualityMode.AUTO
                ? Component.translatableWithFallback("perf.calamidade_awakening.mode.auto", dev.calamidade_awakening.CalamidadeAwakening.NAME + ": AUTO (now %s)",
                    COORDINATOR.profile().name())
                : Component.literal(dev.calamidade_awakening.CalamidadeAwakening.NAME + ": " + mode.name()), true);
        }
        DEMOS.forEach((kind, key) -> poll(mc, key, kind));
        if (mc.player != null && SkillApi.holds(mc.player, AwakeningSkills.SET)) {
            for (AwakeningSkill skill : AwakeningSkills.values()) {
                KeyMapping key = MenuApi.key(skill);
                if (key != null && !DEMOS.containsValue(key)) poll(mc, key, skill.visual);
            }
        }
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Pre event) {
        PerfOverlay.frameStart(SCENE.size(), SCENE.sizeBySource(), COORDINATOR.limits());
        int[] sustained = SCENE.sustained();
        PerfOverlay.lifecycle(sustained[0], sustained[1], SCENE.reconciled());
        if (PerfOverlay.lastFrameMs() > 0)
            COORDINATOR.frame(System.currentTimeMillis(), PerfOverlay.lastFrameMs(), PerfOverlay.lastPassCut());
        COORDINATOR.invalidate();
        ATMOSPHERE.invalidate();
        BACKDROP.invalidate();
        CELESTIAL.invalidate();
        SKY_OBJECTS.invalidate();
        SKY_OBJECTS.sweep();
    }

    // 0.8.0: atmosphere fog through the game's own fog. Lowest priority, so it applies after other mods' changes.
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void fogColor(net.neoforged.neoforge.client.event.ViewportEvent.ComputeFogColor event) {
        // 0.14.0: the background's horizon first, so the atmosphere fog still applies over it.
        BACKDROP.fogColor(event);
        ATMOSPHERE.fogColor(event);
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void fogDistances(net.neoforged.neoforge.client.event.ViewportEvent.RenderFog event) {
        ATMOSPHERE.fogDistances(event);
        // 0.9.0: the lights pass fades with the terrain fog the game really uses this frame (after every listener).
        if (event.getMode() == net.minecraft.client.renderer.FogRenderer.FogMode.FOG_TERRAIN)
            LIGHTS.fog(event.getNearPlaneDistance(), event.getFarPlaneDistance(),
                event.getFogShape() == com.mojang.blaze3d.shaders.FogShape.CYLINDER);
    }

    /**
     * /calamidade_client record <seconds>: grava tempos de quadro em calamidade_bench/*.csv. 0.11.2: debug unlimited
     * [effects passes] e debug off (perfil interno de teste UNLIMITED) e debug measure effects|passes|all (CostProbe).
     */
    @SubscribeEvent
    public static void clientCommands(net.neoforged.neoforge.client.event.RegisterClientCommandsEvent event) {
        event.getDispatcher().register(net.minecraft.commands.Commands.literal("calamidade_client")
            .then(net.minecraft.commands.Commands.literal("debug")
                .then(net.minecraft.commands.Commands.literal("unlimited")
                    .executes(ctx -> unlimited(dev.calamidade_awakening.api.FrameLimits.unlimited()))
                    .then(net.minecraft.commands.Commands.argument("effects",
                            com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, dev.calamidade_awakening.api.FrameLimits.MAX_EFFECTS))
                        .then(net.minecraft.commands.Commands.argument("passes",
                                com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, dev.calamidade_awakening.api.FrameLimits.MAX_PASSES))
                            .executes(ctx -> unlimited(dev.calamidade_awakening.api.FrameLimits.unlimited(
                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "effects"),
                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "passes")))))))
                .then(net.minecraft.commands.Commands.literal("off").executes(ctx -> unlimited(null)))
                .then(net.minecraft.commands.Commands.literal("measure")
                    .then(net.minecraft.commands.Commands.literal("effects").executes(ctx -> measure("effects")))
                    .then(net.minecraft.commands.Commands.literal("passes").executes(ctx -> measure("passes")))
                    .then(net.minecraft.commands.Commands.literal("all").executes(ctx -> measure("all")))))
                // 0.15.0 fase 3: A/B of the screen tiles of the lights pass (benchmark and equivalence checks only).
                .then(net.minecraft.commands.Commands.literal("lighttiles")
                    .then(net.minecraft.commands.Commands.literal("on").executes(ctx -> lightTiles(true)))
                    .then(net.minecraft.commands.Commands.literal("off").executes(ctx -> lightTiles(false))))
            // 0.15.0 fase 4: restore the caps of one profile (or all) without touching the other settings; coverage A/B.
            .then(net.minecraft.commands.Commands.literal("quality")
                .then(net.minecraft.commands.Commands.literal("defaults")
                    .then(net.minecraft.commands.Commands.argument("profile", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                            java.util.List.of("low", "balanced", "high", "ultra", "all"), b))
                        .executes(ctx -> qualityDefaults(com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "profile")
                            .toLowerCase(java.util.Locale.ROOT))))))
            // 0.16.7: surface decals of this client: list the counters, clear the aftermath (client side only).
            .then(net.minecraft.commands.Commands.literal("decals")
                .then(net.minecraft.commands.Commands.literal("list").executes(ctx -> decalsCommand(false)))
                .then(net.minecraft.commands.Commands.literal("clear").executes(ctx -> decalsCommand(true))))
            // 0.16.8: native particles of this client: list the last frame's counters, or drop every particle.
            .then(net.minecraft.commands.Commands.literal("particles")
                .then(net.minecraft.commands.Commands.literal("list").executes(ctx -> particlesCommand(false)))
                .then(net.minecraft.commands.Commands.literal("clear").executes(ctx -> particlesCommand(true))))
            .then(net.minecraft.commands.Commands.literal("coverage")
                .then(net.minecraft.commands.Commands.literal("on").executes(ctx -> coverage(true)))
                .then(net.minecraft.commands.Commands.literal("off").executes(ctx -> coverage(false))))
            .then(net.minecraft.commands.Commands.literal("record")
                .then(net.minecraft.commands.Commands.argument("seconds",
                        com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 300))
                    .executes(ctx -> {
                        int seconds = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "seconds");
                        boolean started = PerfOverlay.record(seconds);
                        var player = Minecraft.getInstance().player;
                        if (player != null) player.displayClientMessage(started
                            ? Component.translatableWithFallback("perf.calamidade_awakening.started",
                                "Recording %s s of frame times…", seconds)
                            : Component.translatableWithFallback("perf.calamidade_awakening.busy",
                                "A recording is already running"), false);
                        return started ? 1 : 0;
                    }))));
    }

    /** 0.16.8: /calamidade_client particles list|clear. */
    private static int particlesCommand(boolean clear) {
        int alive = TRAILS.particles.alive();
        if (clear) TRAILS.particles.clear();
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(clear
            ? Component.translatableWithFallback("perf.calamidade_awakening.particles.cleared", "Cleared %s particles", alive)
            : Component.literal(TRAILS.particles.summary()), false);
        return Math.max(1, alive);
    }

    /** 0.16.7: /calamidade_client decals list|clear. */
    private static int decalsCommand(boolean clear) {
        int resident = DECALS.resident();
        if (clear) DECALS.clear();
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(clear
            ? Component.translatableWithFallback("perf.calamidade_awakening.decals.cleared", "Cleared %s surface decals", resident)
            : Component.literal(DECALS.summary() + "\n" + DECALS.receiverSummary()), false);
        return Math.max(1, resident);
    }

    /** 0.15.0 fase 3: /calamidade_client lighttiles on|off (A/B of the per-tile light masks; on by default, not saved). */
    private static int lightTiles(boolean on) {
        LightFrame.tilesAllowed(on);
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("Light tiles " + (on ? "on" : "off")
            + " (F7: lights · per pixel)"), false);
        return 1;
    }

    /** 0.16.0: resident trail instances (tests). */
    public static int residentTrails() { return TRAILS.resident(); }

    /**
     * 0.16.0: trail counters of the last frame (tests): resident, rendered, culled, simplified, rejected (frame), ended
     * (total), orphans, samples, segments, vertices, draws, textures, buffer bytes, uploads (total), cleared by stops
     * (total), cleared at markers (frame), rejected (total), prepare time in microseconds; since 0.16.1 (indices 18..22)
     * emissive trails, blooming trails, glow draw calls, bloom composites and glow buffer bytes.
     */
    public static long[] trailCounters() {
        var t = TRAILS.stats;
        return new long[] {t.resident, t.rendered, t.culled, t.simplified, t.rejected, t.endedTotal, t.orphans, t.samples,
            t.segments, t.vertices, t.draws, t.textures, t.bufferBytes, t.uploadsTotal, t.cleared, t.cut, t.rejectedTotal,
            Math.round(t.prepareMs * 1000),
            // 0.16.1 (appended): emissive trails, blooming trails, glow draw calls, composites, glow buffer bytes.
            t.emissive, t.blooming, t.glowDraws, t.composites, t.glowBytes
        };
    }

    /** 0.16.8: one-line particle counters of the last frame (tests, F7, the VFX Sample's laboratory). */
    public static String particleSummary() { return TRAILS.particles.summary(); }

    /** 0.16.8: live particles and resident particle instances (tests). */
    public static int[] particleCounts() { return new int[] {TRAILS.particles.alive(), TRAILS.particles.instances()}; }

    /** 0.16.8: drops every particle at once (tests, {@code /calamidade_client particles clear}). */
    public static void clearParticles() { TRAILS.particles.clear(); }

    /** 0.16.0: one-line trail counters of the last frame (tests, F7). */
    public static String trailSummary() { return PerfOverlay.trailSummary(); }

    /** True while a HERO effect is resident on this client. */
    public static boolean heroActive() { return SCENE.heroActive(); }

    /** 0.12.0: global events are cleared when the client leaves the server. */
    @SubscribeEvent
    public static void loggedOut(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        FILMS.cancel();
        WORLD.clear();
        PROFILES.clear();
        BACKDROP.clear();
        SKY_OBJECTS.clear();
        CELESTIAL.clear();
        // 0.15.0: resident instances and light cookies go with the world (the next level clears the scene anyway).
        changeLevel(null);
        LIGHTS.cookies().clear();
        // 0.16.0: trails and their buffers go with the world.
        TRAILS.clear();
        TRAILS.release();
        // 0.16.7: decals and their data texture go with the world.
        DECALS.clear();
        DECALS.release();
        BACKEND.releaseScreen();
    }

    /**
     * 0.14.0: custom sky backgrounds right after the vanilla sky. High priority, so other mods that draw in
     * {@code AFTER_SKY} (their own sky objects) land on top of the background, not under it.
     */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGH)
    public static void backdrop(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY || Minecraft.getInstance().level == null) return;
        // 0.15.0 fase 3: camera matrices of this frame for the screen tiles of the lights pass.
        LightFrame.viewProjection(event.getModelViewMatrix(), event.getProjectionMatrix());
        // 0.16.1: replacements the vanilla stage did not draw (engine-owned sky, degraded path), under the backgrounds.
        CELESTIAL.afterSky(event.getModelViewMatrix(), event.getProjectionMatrix());
        PerfOverlay.celestial(CELESTIAL.summary());
        BACKDROP.draw(event, SKY.hiddenSun(), SKY.hiddenMoon());
        PerfOverlay.backdrop(BACKDROP.drawn(), BACKDROP.candidates(), BACKDROP.opaque(), BACKDROP.blocked());
        // 0.14.0 (phase 3): stars, constellations and nebulae over the backgrounds, under terrain, clouds and the layers.
        SKY_OBJECTS.draw(event);
        PerfOverlay.skyObjects(SKY_OBJECTS.fields(), SKY_OBJECTS.stars(), SKY_OBJECTS.nebulae(), SKY_OBJECTS.candidates(),
            SKY_OBJECTS.coverageDrawn(), SKY_OBJECTS.blocked());
        SkyTextures cache = BACKDROP.textures();
        int[] sprites = SKY_OBJECTS.spritesDrawn();
        PerfOverlay.skySprites(sprites[0], sprites[1], SKY_OBJECTS.frontDrawn(), cache.spriteTextures(), cache.resident(),
            dev.calamidade_awakening.api.SkySpriteMath.caps(COORDINATOR.limits()).vramBytes(), (int) cache.uploads()[0],
            cache.pending(), cache.failures(), cache.refusals(), SKY_OBJECTS.spritesFrozen(), cache.lastProblem());
        PerfOverlay.solids(SKY_OBJECTS.solidCounts(), CELESTIAL.solidsDrawn(), SKY_OBJECTS.solidLoad());
        PerfOverlay.models(SKY_OBJECTS.modelCounters(), SKY_OBJECTS.modelMemory()[0], SKY_OBJECTS.modelProblem());
        PerfOverlay.cinematic(SKY_OBJECTS.cinematic().counters(), FILMS.cinematic());
    }

    /**
     * 0.17.1: cinematic objects near the player, with the world's depth, after the block entities (terrain, entities and
     * block entities are in the depth buffer; translucent blocks, particles and trails come after and compose on top).
     */
    @SubscribeEvent
    public static void cinematicWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || Minecraft.getInstance().level == null) return;
        SKY_OBJECTS.drawWorld(event);
    }

    /**
     * 0.17.1: cinematic windows after the translucent blocks and tripwires, before particles, trails, beams and the
     * screen passes, which compose on top of the window as on any sky pixel.
     */
    @SubscribeEvent
    public static void cinematicWindows(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS || Minecraft.getInstance().level == null) return;
        SKY_OBJECTS.drawWindows(event);
    }

    /** 0.17.1: the world camera pose of an instance's cinematic scene camera (called by its film), or null. */
    static cyou.rimuru.rimulib.mc1211.client.cinematic.CameraPose cinematicPose(long order,
            cyou.rimuru.rimulib.mc1211.client.cinematic.Subject subject, float partial) {
        return SKY_OBJECTS.cinematic().film(order, subject, partial);
    }

    /**
     * 0.17.1 (tests): cinematic scenes of the last frame: {scenes, objects, sky stage, near-world, window, culled, over
     * the cap, windows open, hierarchy fallbacks}.
     */
    public static int[] cinematicCounters() { return SKY_OBJECTS.cinematic().counters(); }
    /** 0.17.1 (tests): world point of an object (or socket) of an instance's cinematic scene, or null. */
    public static Vec3 cinematicPoint(long order, String object, String socket) { return SKY_OBJECTS.cinematicPoint(order, object, socket); }
    /** 0.17.1 (tests): true while a cinematic scene camera is playing. */
    public static boolean cinematicCamera() { return FILMS.cinematic(); }

    /**
     * 0.17.0 (tests): sky models of the last frame: {full, reduced, fallback, hidden, culled, pending, demoted, quads,
     * bones posed, draws, meshes resident, failed, uploads this frame}.
     */
    public static int[] skyModels() { return SKY_OBJECTS.modelCounters(); }
    /** 0.17.0 (tests): GPU bytes of the resident model meshes and meshes uploaded since start. */
    public static long[] skyModelMemory() { return SKY_OBJECTS.modelMemory(); }
    /** 0.17.0 (tests): status name of a model asset by geometry resource (PENDING, READY, FAILED), or null when unknown. */
    public static String skyModelStatus(String geometry) {
        var s = SKY_OBJECTS.modelStatus(geometry);
        return s == null ? null : s.name();
    }
    /** 0.17.0 (tests): last model problem, empty when none. */
    public static String skyModelProblem() { return SKY_OBJECTS.modelProblem(); }
    /** 0.17.0 (tests): camera-relative unit direction of a socket of the sky model with that id, or null. */
    public static double[] skyModelSocket(String id, String bone) { return SKY_OBJECTS.modelSocket(id, bone); }

    /**
     * 0.16.9 (tests): analytical celestial bodies of the last frame: {images, level 0, 1, 2, 3, demoted, complexity,
     * sun/moon solids drawn}.
     */
    public static int[] solidBodies() {
        int[] c = SKY_OBJECTS.solidCounts();
        return new int[] {c[0], c[1], c[2], c[3], c[4], c[5], c[6], CELESTIAL.solidsDrawn()};
    }

    /**
     * Sprites of the frame (0.14.0, phase 4: tests): images and impostors drawn, sprite textures resident, textures or
     * descriptors pending, failures, refusals, uploads this frame, uploads since start, flipbooks frozen, highest impostor
     * level of detail in use (−1 none), sprites waiting for a texture.
     */
    public static int[] skySprites() {
        SkyTextures cache = BACKDROP.textures();
        int[] drawn = SKY_OBJECTS.spritesDrawn();
        long[] uploads = cache.uploads();
        return new int[] {drawn[0], drawn[1], cache.spriteTextures(), cache.pending(), cache.failures(), cache.refusals(),
            (int) uploads[0], (int) uploads[1], SKY_OBJECTS.spritesFrozen(), SKY_OBJECTS.spriteLod(), SKY_OBJECTS.spritesPending()};
    }
    /** Estimated texture memory of the sky cache, bytes, and the profile's budget (0.14.0, phase 4: tests). */
    public static long[] skyTextureMemory() {
        return new long[] {BACKDROP.textures().resident(), dev.calamidade_awakening.api.SkySpriteMath.caps(COORDINATOR.limits()).vramBytes()};
    }
    /** Last problem of the sky texture cache, empty when none (0.14.0, phase 4: tests). */
    public static String skyTextureProblem() { return BACKDROP.textures().lastProblem(); }
    /** Front layer (0.14.0, phase 4: tests): drawn this frame, allocated at all, texture. */
    public static boolean skyFrontDrawn() { return SKY_OBJECTS.frontDrawn(); }
    public static boolean skyFrontAllocated() { return SKY_OBJECTS.frontAllocated(); }
    public static int skyFrontTexture() { return SKY_OBJECTS.frontTexture(); }

    /** Sky objects of the frame (0.14.0, phase 3: tests): star fields, stars and nebulae drawn, candidates. */
    public static int[] skyObjects() {
        return new int[] {SKY_OBJECTS.fields(), SKY_OBJECTS.stars(), SKY_OBJECTS.nebulae(), SKY_OBJECTS.candidates()};
    }
    /** Coverage layer of the sky objects (0.14.0, phase 3: tests): drawn this frame, allocated at all, texture, size. */
    public static boolean skyCoverageDrawn() { return SKY_OBJECTS.coverageDrawn(); }
    public static boolean skyCoverageAllocated() { return SKY_OBJECTS.coverageAllocated(); }
    public static int skyCoverageTexture() { return SKY_OBJECTS.coverageTexture(); }
    public static int[] skyCoverageSize() { return SKY_OBJECTS.coverageSize(); }
    /** Draw calls of the sky objects since start and meshes built/kept (0.14.0, phase 3: tests). */
    public static int skyObjectDraws() { return SKY_OBJECTS.draws(); }
    public static long[] skyObjectMeshes() { return SKY_OBJECTS.meshes(); }
    /** True while sky objects are active but the game's sky is blocked (0.14.0, phase 3: tests). */
    public static boolean skyObjectsBlocked() { return SKY_OBJECTS.blocked(); }

    /** Backgrounds of the frame (0.14.0: tests). */
    public static int backdrops() { return BACKDROP.drawn(); }
    /** True while backgrounds are active but the game's sky is blocked (0.14.0: tests). */
    public static boolean backdropBlocked() { return BACKDROP.blocked(); }
    /** Background textures loaded since start and kept now (0.14.0: tests of reuse and release). */
    public static int[] backdropTextures() { return new int[] {BACKDROP.textures().loads(), BACKDROP.textures().size()}; }
    /** Opacity of the vanilla sun and moon drawn again over the backgrounds in the last frame (0.14.0: tests). */
    public static float[] backdropRedrawnBodies() { return BACKDROP.redrawnBodies(); }
    /** Geometry draws since start (0.14.0: tests). */
    public static int backdropDraws() { return BACKDROP.draws(); }
    /** Coverage of the frame's backgrounds in a direction (0.14.0: tests). */
    public static float backdropCoverage(double x, double y, double z) { return BACKDROP.coverage(x, y, z); }

    /** State of the current dimension's sky profile, or null (0.12.0: tests and F7). */
    public static String skyState() { return PROFILES.state(Minecraft.getInstance().level); }

    /** Global events that apply to this client now (0.12.0: tests and F7). */
    public static int worldEvents() { return WORLD.visible(Minecraft.getInstance().level); }

    /** Selection and quality mode of this client (0.11.2: tests and the Atlas). */
    public static FrameCoordinator coordinator() { return COORDINATOR; }

    /**
     * F7 line of the quality mode (0.11.2): the mode, the profile in use and, under AUTO, the last change with its p95
     * and threshold and how long ago.
     */
    public static Component qualityLine() {
        String p = "perf.calamidade_awakening.quality.";
        if (COORDINATOR.testing())
            return Component.translatableWithFallback(p + "test", "Quality: %s (test profile)", COORDINATOR.limits().label());
        var mode = COORDINATOR.mode();
        if (mode != dev.calamidade_awakening.api.QualityMode.AUTO)
            return Component.translatableWithFallback(p + "forced", "Quality: %s (forced with F8)", mode.name());
        var auto = COORDINATOR.auto();
        var r = auto.reason();
        long ago = Math.max(0, (System.currentTimeMillis() - r.atMs()) / 1000);
        String target = String.format(java.util.Locale.ROOT, "%.1f", auto.target());
        return switch (r.change()) {
            case START -> Component.translatableWithFallback(p + "start", "Quality: AUTO → %s · started %s s ago · target %s ms",
                auto.current().name(), ago, target);
            case DOWN -> Component.translatableWithFallback(p + "down",
                "Quality: AUTO → %s · down from %s %s s ago (p95 %s ms > %s ms)", auto.current().name(), r.from().name(),
                ago, String.format(java.util.Locale.ROOT, "%.1f", r.p95()), String.format(java.util.Locale.ROOT, "%.1f", r.thresholdMs()));
            case UP -> Component.translatableWithFallback(p + "up",
                "Quality: AUTO → %s · up from %s %s s ago (p95 %s ms < %s ms, effects cut)", auto.current().name(),
                r.from().name(), ago, String.format(java.util.Locale.ROOT, "%.1f", r.p95()),
                String.format(java.util.Locale.ROOT, "%.1f", r.thresholdMs()));
            // Fase 4: fidelity before content.
            case RELIEF -> Component.translatableWithFallback(p + "relief",
                "Quality: AUTO → %s · relief %s s ago: density and sheet frames off (p95 %s ms > %s ms)", auto.current().name(),
                ago, String.format(java.util.Locale.ROOT, "%.1f", r.p95()), String.format(java.util.Locale.ROOT, "%.1f", r.thresholdMs()));
            case RESTORE -> Component.translatableWithFallback(p + "restore",
                "Quality: AUTO → %s · relief lifted %s s ago (p95 %s ms < %s ms)", auto.current().name(), ago,
                String.format(java.util.Locale.ROOT, "%.1f", r.p95()), String.format(java.util.Locale.ROOT, "%.1f", r.thresholdMs()));
        };
    }

    /** Fase 4: /calamidade_client quality defaults <profile|all>: the caps of the profile back to the current defaults. */
    private static int qualityDefaults(String which) {
        int n = 0;
        for (var profile : dev.calamidade_awakening.api.QualityProfile.values())
            if (which.equals("all") || profile.name().equalsIgnoreCase(which)) {
                dev.calamidade_awakening.config.ClientConfig.restoreDefaults(profile);
                n++;
            }
        COORDINATOR.invalidate();
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(n == 0 ? Component.literal("Unknown profile: " + which)
            : Component.translatableWithFallback("perf.calamidade_awakening.defaults",
                dev.calamidade_awakening.CalamidadeAwakening.NAME + ": caps of %s back to the current defaults (other settings kept)", which.toUpperCase(java.util.Locale.ROOT)), false);
        return n;
    }

    /** Fase 4: /calamidade_client coverage on|off (saved in the client config). */
    private static int coverage(boolean on) {
        dev.calamidade_awakening.config.ClientConfig.coverage(on);
        COORDINATOR.invalidate();
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.translatableWithFallback("perf.calamidade_awakening.coverage.set",
            "Coverage first: %s (F7: coverage page)", on ? "on" : "off"), false);
        return 1;
    }

    private static int unlimited(dev.calamidade_awakening.api.FrameLimits limits) {
        COORDINATOR.test(limits);
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.translatableWithFallback(
            "perf.calamidade_awakening.profile", dev.calamidade_awakening.CalamidadeAwakening.NAME + ": %s", COORDINATOR.limits().label()), false);
        return 1;
    }

    private static int measure(String which) {
        boolean started = CostProbe.start(which);
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(started
            ? Component.translatableWithFallback("perf.calamidade_awakening.measuring",
                "Measuring %s: %s steps of %s s; keep still and look ahead (F7 shows progress)", which,
                CostProbe.plan(which).size(), (CostProbe.WARMUP_MS + CostProbe.RECORD_MS) / 1000)
            : Component.translatableWithFallback("perf.calamidade_awakening.busy", "A recording is already running"), false);
        if (started) PerfOverlay.show();
        return started ? 1 : 0;
    }

    /** 0.11.0: structure stand-ins, after the translucent blocks (they fade over the real blocks after the commit). */
    @SubscribeEvent
    public static void terrainMeshes(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || Minecraft.getInstance().level == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var look = event.getCamera().getLookVector();
        var plan = COORDINATOR.plan(event.getCamera().getPosition(), new Vec3(look.x(), look.y(), look.z()), partial);
        TERRAIN_MESHES.render(event, plan, partial);
    }

    @SubscribeEvent
    public static void geometry(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || Minecraft.getInstance().level == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var look = event.getCamera().getLookVector();
        var plan = COORDINATOR.plan(event.getCamera().getPosition(), new Vec3(look.x(), look.y(), look.z()), partial);
        GEOMETRY.render(event, plan, partial);
        // 0.16.0: trails have their own lane (every resident instance with trails, not only the drawn ones).
        TRAILS.render(event, partial, plan.limits());
        PerfOverlay.trails(TRAILS.stats);
        PerfOverlay.particles(TRAILS.particles.stats);
        PerfOverlay.plan(plan);
        PerfOverlay.vertices(GEOMETRY.lastVertices());
    }

    @SubscribeEvent public static void hud(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.options.hideGui) return;
        PerfOverlay.draw(event.getGuiGraphics());
        var camera = mc.gameRenderer.getMainCamera();
        var plan = COORDINATOR.plan(camera.getPosition(), new Vec3(camera.getLookVector()),
            event.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (plan.effects().isEmpty()) return;
        var drawn = new java.util.HashSet<String>();
        for (var sample : plan.effects()) {
            String id = sample.kind().networkKey();
            var layer = dev.calamidade_awakening.api.v1.client.AddonLayers.hud(id);
            if (layer != null && drawn.add(id)) {
                var time = sample.time();
                var graphics = event.getGuiGraphics();
                graphics.pose().pushPose();
                try { layer.accept(new dev.calamidade_awakening.api.v1.client.AddonLayers.Hud(graphics,time)); }
                finally { graphics.pose().popPose(); }
            }
        }
    }

    @SubscribeEvent public static void useFocus(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (!event.isUseItem() || event.isCanceled() || dev.calamidade_awakening.client.holo.AtlasWorld.isOpen() || mc.player == null || mc.screen != null
            || FilmApi.active() || MenuApi.capturesInput() || !mc.player.getItemInHand(event.getHand()).is(AwakeningSkills.FOCUS.get())) return;
        var selected = cyou.rimuru.rimulib.mc1211.client.magic.ClientSkills.selected(AwakeningSkills.SET);
        if (selected instanceof AwakeningSkill skill && NetClientApi.canSend(CastRequest.PACKET)) {
            event.setCanceled(true);
            event.setSwingHand(false);
            NetClientApi.send(request(skill.visual));
        }
    }

    /** Cast request for a card (0.11.2: the Atlas in client.holo). */
    public static CastRequest castRequest(VisualKind kind) { return request(kind); }

    static CastRequest request(VisualKind kind) {
        if (kind.addon() != null && kind.addon().power() != null) {
            for (var skill : AwakeningSkills.values()) if (skill.visual == kind)
                return new CastRequest(kind.id,cyou.rimuru.rimulib.mc1211.client.magic.SkillTuning.power(skill));
        }
        return new CastRequest(kind.id,1);
    }

    private static void poll(Minecraft mc, KeyMapping key, VisualKind kind) {
        while (key.consumeClick()) {
            if (mc.player != null && mc.level != null && mc.screen == null
                && !dev.calamidade_awakening.client.holo.AtlasWorld.isOpen() && !FilmApi.active() && !MenuApi.capturesInput() && NetClientApi.canSend(CastRequest.PACKET)) {
                NetClientApi.send(request(kind));
            }
        }
    }
}
