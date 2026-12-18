package example.vfxsample.space;

import dev.calamidade_awakening.api.v1.*;
import dev.calamidade_awakening.api.v1.ActorFraming.Actor;
import dev.calamidade_awakening.api.v1.CinematicCamera.Shot;
import example.vfxsample.celestial.CelestialLab;
import example.vfxsample.cosmos.CosmosLab;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * 0.22.0 actor shots: special moments filmed in third person on the player who casts them and the mob they look at.
 * <ul>
 * <li>{@code faceoff}: an 8-second stand-off, two-shot, both shoulders, a close-up and a hero angle.</li>
 * <li>{@code domain}: a 12-second domain opening of our own design, the Verdigris Orrery: a ring of bronze closes
 * over the target while the camera cuts between both actors.</li>
 * <li>{@code arrival}: a 10-second boss entrance for every player in range, who take no damage while it plays.</li>
 * </ul>
 */
public final class ActorLab {
    public static final ResourceLocation FACEOFF = SpaceLab.id("camera_faceoff");
    public static final ResourceLocation DOMAIN = SpaceLab.id("camera_domain");
    public static final ResourceLocation ARRIVAL = SpaceLab.id("camera_arrival");
    /** Farthest mob a command picks, blocks. */
    static final double REACH = 32;
    private static final String ATLAS = "vfxsample:textures/sky/models/imperial.png";
    private static final int INK = 0xff07120f, VERDIGRIS = 0xff3fd1a8, BRONZE = 0xffd08a3c, BONE = 0xfff2ecd8;
    private static final int EMBER = 0xffff6a2a;

    private ActorLab() {}

    static void register() {
        faceoff();
        domain();
        arrival();
    }

    // ------------------------------------------------------------------------------------------------ face-off

    private static void faceoff() {
        var clock = Timeline.builder(160).phase("aura", 96, 160, 6, 18).build();
        var camera = CinematicCamera.builder().collision()
            .shot(Shot.actors(ActorFraming.twoShot().push(.8).arc(14)).fov(40).ticks(0, 36).build())
            .shot(Shot.actors(ActorFraming.overShoulder(Actor.CASTER)).fov(45).ticks(36, 68).build())
            .shot(Shot.actors(ActorFraming.overShoulder(Actor.ANCHOR).side(-1)).fov(45).ticks(68, 96).build())
            .shot(Shot.actors(ActorFraming.closeUp(Actor.CASTER).push(.85)).fov(38).ticks(96, 122).build())
            .shot(Shot.actors(ActorFraming.hero(Actor.CASTER).arc(-25).push(.75)).fov(52).ticks(122, 160).blend(8).build())
            .build();
        register(FACEOFF, 160, clock, pivotScene(camera), false);
        Effects.particles(FACEOFF, ParticleEmitter.at(Point.caster(0, .1, 0)).ring(.9f, .3f).rate(90).speed(.6f, 1.8f)
            .gravity(-3).lifetime(14, 26).size(.05f, .14f).colors(0xffffffff, VERDIGRIS, INK)
            .blend(Trail.Blend.ADDITIVE).emitPhase("aura").maxParticles(192).build());
        Effects.lights(FACEOFF, Light.point(Point.casterEye(0, 0, 0)).color(VERDIGRIS).radius(7).intensity(1.4f)
            .weightPhase("aura").build());
        Effects.impactFrames(FACEOFF,
            ImpactFrame.builder().palette(INK, VERDIGRIS, BONE).threshold(.3f, .05f).contour(.8f).streaks(.6f).timing(96, 5).build());
        cue(FACEOFF, 2, SoundEvents.WARDEN_HEARTBEAT, .9f, .7f);
        cue(FACEOFF, 36, SoundEvents.WARDEN_HEARTBEAT, 1, .8f);
        cue(FACEOFF, 96, SoundEvents.BEACON_POWER_SELECT, 1, .6f);
    }

    // ------------------------------------------------------------------------------------------------ domain

    private static final int SEAL = 70, SURE = 190;

    private static void domain() {
        var clock = Timeline.builder(240)
            .track("close", keyframe(0, .05f), keyframe(30, .05f), keyframe(SEAL, 1, Timeline.Easing.EASE_OUT), keyframe(240, 1))
            .track("turn", keyframe(0, 0), keyframe(240, 160))
            .track("sink", keyframe(0, 14), keyframe(SEAL, 0, Timeline.Easing.EASE_OUT), keyframe(240, 0))
            .phase("domain", 24, 240, 20, 16).phase("sure", SURE, 240, 2, 20).build();
        var ring = Model.of("vfxsample:geo/sky/diadem.geo.json").texture(ATLAS).build();
        var scene = CinematicScene.builder().origin(0, 0, 0).worldRange(96)
            .object(CinematicObject.empty("pivot").build())
            .object(CinematicObject.model("crown", SkyModel.of(ring).unlit().build()).position(0, 9, 0)
                .orientation(0, 90, 0).size(26).track(CinematicObject.Param.ROLL, "turn")
                .track(CinematicObject.Param.SIZE, "close").track(CinematicObject.Param.Y, "sink").weightPhase("domain").build())
            .object(CinematicObject.image("eclipse", SkyImage.body(CosmosLab.star().colors(INK, 0xff0c3a30, VERDIGRIS).build())
                .emission(CosmosLab.corona(VERDIGRIS, BRONZE)).build()).position(0, 30, 0).size(14).weightPhase("domain").build())
            .camera(CinematicCamera.builder().collision()
                .shot(Shot.actors(ActorFraming.closeUp(Actor.CASTER).push(.9)).fov(36).ticks(0, 30).build())
                .shot(Shot.actors(ActorFraming.hero(Actor.CASTER).arc(40).lift(1)).fov(55).ticks(30, SEAL).build())
                .shot(Shot.actors(ActorFraming.reveal(Actor.ANCHOR).lift(3).push(.8)).fov(60).ticks(SEAL, 110).blend(6).build())
                .shot(Shot.actors(ActorFraming.twoShot().distance(1.3).arc(-30)).fov(50).ticks(110, 150).build())
                .shot(Shot.actors(ActorFraming.overShoulder(Actor.CASTER).push(.85)).fov(44).ticks(150, SURE).build())
                .shot(Shot.actors(ActorFraming.closeUp(Actor.ANCHOR).push(.8)).fov(34).ticks(SURE, 240).build())
                .build())
            .build();
        register(DOMAIN, 240, clock, scene, true);
        Effects.particles(DOMAIN, ParticleEmitter.at(Point.anchor(0, .2, 0)).ring(9, 1).rate(220).speed(.2f, 1.2f)
            .gravity(-1.5f).lifetime(30, 60).size(.06f, .2f).colors(BONE, VERDIGRIS, BRONZE)
            .blend(Trail.Blend.ADDITIVE).emitPhase("domain").maxParticles(512).build());
        Effects.lights(DOMAIN, Light.point(Point.cinematic("eclipse")).color(VERDIGRIS).radius(24).intensity(2)
            .weightPhase("domain").build());
        Effects.lights(DOMAIN, Light.point(Point.anchorEye(0, 0, 0)).color(BRONZE).radius(6).intensity(2.5f)
            .weightPhase("sure").build());
        Effects.impactFrames(DOMAIN,
            ImpactFrame.builder().palette(INK, VERDIGRIS, BONE).threshold(.28f, .05f).contour(.9f).posterize(3).timing(SEAL, 6).build(),
            ImpactFrame.builder().palette(INK, BRONZE).paletteMix(.5f).halftone(.5f).timing(SEAL + 6, 10).build(),
            ImpactFrame.builder().palette(INK, BONE).threshold(.35f, .03f).posterize(2).contour(1).streaks(.9f).timing(SURE, 5).build(),
            ImpactFrame.builder().palette(INK, VERDIGRIS, BRONZE, BONE).contour(.7f).halftone(.35f).intensity(.8f)
                .timing(SURE + 5, 12).build());
        cue(DOMAIN, 4, SoundEvents.AMETHYST_BLOCK_RESONATE, 1, .5f);
        cue(DOMAIN, SEAL, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, 1, .6f);
        cue(DOMAIN, 112, SoundEvents.BEACON_AMBIENT, 1, .7f);
        cue(DOMAIN, SURE, SoundEvents.WARDEN_SONIC_BOOM, .8f, 1.3f);
    }

    // ------------------------------------------------------------------------------------------------ arrival

    private static final int ROAR = 90;

    private static void arrival() {
        var clock = Timeline.builder(200).phase("dread", 0, 90, 10, 6).phase("roar", ROAR, 140, 1, 24).build();
        var camera = CinematicCamera.builder().collision().audience(CinematicCamera.Audience.EVERYONE).protectAudience()
            .shot(Shot.actors(ActorFraming.reveal(Actor.ANCHOR).lift(3).push(.7)).fov(58).ticks(0, 50).build())
            .shot(Shot.actors(ActorFraming.hero(Actor.ANCHOR).arc(30)).fov(50).ticks(50, ROAR).blend(10).build())
            .shot(Shot.actors(ActorFraming.closeUp(Actor.ANCHOR).push(.85)).fov(40).ticks(ROAR, 120).build())
            .shot(Shot.actors(ActorFraming.twoShot().side(-1).distance(1.4)).fov(55).ticks(120, 170).build())
            .shot(Shot.actors(ActorFraming.overShoulder(Actor.CASTER).push(1.15)).fov(62).ticks(170, 200).blend(12).build())
            .build();
        register(ARRIVAL, 200, clock, pivotScene(camera), true);
        Effects.particles(ARRIVAL, ParticleEmitter.at(Point.anchor(0, .1, 0)).ring(3, 2).rate(160).speed(.5f, 2.5f)
            .gravity(-2).lifetime(20, 40).size(.08f, .24f).colors(EMBER, BRONZE, INK)
            .blend(Trail.Blend.ADDITIVE).emitPhase("dread").maxParticles(384).build());
        Effects.lights(ARRIVAL, Light.point(Point.anchorEye(0, 0, 0)).color(EMBER).radius(10).intensity(2.5f)
            .weightPhase("roar").build());
        Effects.impactFrames(ARRIVAL,
            ImpactFrame.builder().palette(INK, EMBER, BONE).threshold(.3f, .04f).contour(.8f).streaks(.8f).timing(ROAR, 5).build(),
            ImpactFrame.builder().palette(INK, BRONZE).paletteMix(.45f).contrast(1.4f).timing(ROAR + 5, 10).build());
        cue(ARRIVAL, 1, SoundEvents.WARDEN_EMERGE, 1, .8f);
        cue(ARRIVAL, ROAR, SoundEvents.RAVAGER_ROAR, 1, .7f);
        cue(ARRIVAL, 172, SoundEvents.WARDEN_HEARTBEAT, 1, 1);
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static CinematicScene pivotScene(CinematicCamera camera) {
        return CinematicScene.builder().origin(0, 0, 0).worldRange(64)
            .object(CinematicObject.empty("pivot").build()).camera(camera).build();
    }

    private static void register(ResourceLocation id, int duration, Timeline clock, CinematicScene scene, boolean hero) {
        var def = new Effects.Definition(duration, 4, VERDIGRIS, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(64);
        if (hero) def = def.withPriority(Effects.Priority.HERO);
        Effects.register(id, def);
        Effects.timeline(id, clock);
        Effects.cinematic(id, scene);
    }

    private static void cue(ResourceLocation id, int tick, SoundEvent sound, float gain, float pitch) {
        Effects.cue(id, tick, c -> c.level().playSound(null, BlockPos.containing(c.center()), sound, SoundSource.HOSTILE, gain, pitch));
    }

    private static void cue(ResourceLocation id, int tick, net.minecraft.core.Holder<SoundEvent> sound, float gain, float pitch) {
        cue(id, tick, sound.value(), gain, pitch);
    }

    /** Starts {@code id} on the mob the player looks at, with the player as the other actor. */
    static int start(CommandSourceStack source, String name, ResourceLocation id)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        LivingEntity target = target(player);
        if (target == null) {
            source.sendFailure(Component.translatableWithFallback("command.vfxsample.camera.no_target",
                "Look at a mob within %s blocks first", (int) REACH));
            return 0;
        }
        CelestialLab.release(player.getUUID());
        var handle = Effects.start(id, player.serverLevel(), Placement.on(target).withCaster(player)
            .withSource(EffectSource.script()));
        handle.ifPresent(h -> CelestialLab.keep(player.getUUID(), h));
        source.sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.celestial.started",
            "celestial %s", name), false);
        return handle.isPresent() ? 1 : 0;
    }

    /** The living entity closest to the player's crosshair within {@link #REACH} blocks and in sight, or null. */
    static LivingEntity target(ServerPlayer player) {
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity e : player.serverLevel().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(REACH), x -> x != player && x.isAlive() && !x.isSpectator())) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double d = to.length();
            if (d < 1e-3 || d > REACH) continue;
            double cos = to.dot(look) / d;
            if (cos < .94 || !player.hasLineOfSight(e)) continue;
            double score = d * (2 - cos);
            if (score < bestScore) { bestScore = score; best = e; }
        }
        return best;
    }
}
