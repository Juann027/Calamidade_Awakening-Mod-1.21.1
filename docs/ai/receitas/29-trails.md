# Recipe 29 — Trails and ribbons (Trail & Ribbon API, 0.16.0)

**Goal.** Native trails without writing a renderer: a projectile trail, a weapon trail from two rig sockets, a
procedural ribbon, a trail driven by the Timeline, the client capture that feeds real rig poses (the same thing a
GeckoLib renderer does) and a boss attack combining trails and lights. Chapter: [TRAILS-0.16.md](../../systems/TRAILS.md#part-1--trails--ribbons--engine-0160-combat-vfx-phase-1).

| | |
|---|---|
| Test in game | `/vfxsample trail example projectile`, `ribbon`, `timeline`, `weapon` (an iron golem whose captured arm drives the trail); the lab: `/vfxsample trail sword|projectile|dash|spiral|orbit|textured|fade|discontinuity|integration`, `stress <4..192> [spread|clustered]`, `stop`. F7 page 4 shows the trail counters. |
| Files | `examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/*.java` (below) and `trails/TrailLab.java`; textures in `examples/vfx-sample/src/main/resources/assets/vfxsample/textures/trails/` (`scripts/make_trail_textures.py`) |
| Uses | `Effects.trails`, `Trail.motion`, `Trail.sweep`, `Trail.blade`, `Trail.path`, `Trail.Paths`, `Trail.Curve`, `emitPhase`, `clearAt`, `track(Trail.Param...)`, `colorRamp`, `Point.socket`, `RigAnchors.define`, `AnchorCapture.capture` in a `RenderLayer`, `Light.Priority` |
| Cost | world geometry in the engine's trail batch: one draw call per texture/blend run, 13 to 300 segments per demo; no post pass |

Rules of thumb:

- Projectiles and moving anchors: `Trail.motion(Point.anchor(0, 0, 0))` with `Effects.follow(id, entity, Vec3.ZERO)`.
  When the projectile hits and is removed, the trail stops emitting and fades.
- Weapons: `Trail.sweep(Point.socket(base), Point.socket(tip))`; capture the sockets in the renderer every frame, or
  the trail only follows the static `RigAnchors` spec. Without a rig, use `Trail.blade` with the blade angle in a
  Timeline track: the arc is exactly in sync with the phases and the server cue on the same marker.
- `emitPhase` starts and stops emission; the history then decays by itself (`lifetime`). `clearAt` clears instantly.
- `Light.Priority.DECORATIVE` for embers, smoke and secondary layers: they are simplified and dropped first.
- One texture per look; ink/smoke = `Blend.ALPHA`, energy/fire = `ADDITIVE`, both in one PNG = `PREMULTIPLIED`.

## 1. Projectile

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/ProjectileTrail.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.phys.Vec3;

/** Example 1 (0.16.0): the simplest projectile trail. One call to register, one to follow the projectile. */
public final class ProjectileTrail {
    private ProjectileTrail() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_projectile_trail");

    /** Common mod constructor. */
    public static void register() {
        Effects.register(ID, new Effects.Definition(60, 2, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        // History of the projectile's position (world space), 12 ticks long, white head fading to blue.
        Effects.trails(ID, Trail.motion(Point.anchor(0, 0, 0)).width(.3f).lifetime(12).taper(0, 1)
            .gradient(0xffffffff, 0xff60b0ff, 0x002060ff).build());
    }

    /** Server: throws a snowball and attaches the trail to it. */
    public static boolean throwFrom(ServerPlayer player) {
        Snowball ball = new Snowball(player.serverLevel(), player);
        ball.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, 1.6f, 0);
        player.serverLevel().addFreshEntity(ball);
        return Effects.follow(ID, ball, Vec3.ZERO).isPresent();
    }
}
```

## 2. Weapon (two sockets)

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/WeaponTrail.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.RigAnchors;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Example 2 (0.16.0): a dual-anchor weapon trail. Two rig sockets ("blade_base", "blade_tip") are resolved every frame;
 * consecutive pairs form the surface the blade really swept. The client pose comes from {@link RigIntegration}
 * (AnchorCapture in a render layer, iron golem arms); without a capture the engine uses the static spec below (it
 * follows the body).
 */
public final class WeaponTrail {
    private WeaponTrail() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_weapon_trail");
    public static final String BASE = "blade_base", TIP = "blade_tip";

    /** Common mod constructor. */
    public static void register() {
        // Static fallback (also what server-side approximations use): right hand and a point ahead of it.
        RigAnchors.define(EntityType.IRON_GOLEM, BASE, RigAnchors.Spec.body(.8, 1.0, .2));
        RigAnchors.define(EntityType.IRON_GOLEM, TIP, RigAnchors.Spec.body(.8, 1.0, 1.4));
        Effects.register(ID, new Effects.Definition(200, 3, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.trails(ID, Trail.sweep(Point.socket(BASE, 0, 0, 0), Point.socket(TIP, 0, 0, 0))
            .lifetime(8).smoothing(4).gradient(0xffffffff, 0xffffc070, 0x00ff4000).build());
        Effects.lights(ID, Light.point(Point.socket(TIP, 0, 0, 0)).color(0xffffa040).intensity(1).radius(4).build());
    }

    /** Server: the trail follows the mob for 10 seconds. */
    public static boolean start(LivingEntity mob) { return Effects.follow(ID, mob, Vec3.ZERO).isPresent(); }
}
```

## 3. Procedural ribbons

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/RibbonPath.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Placement;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Timeline.Easing;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Example 3 (0.16.0): procedural ribbons. A curved slash revealed along an arc by the HEAD track (no entity travels
 * along it), and a custom path function: an energy arc between two hands, bulging upward.
 */
public final class RibbonPath {
    private RibbonPath() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_ribbon_path");

    /** Common mod constructor. */
    public static void register() {
        Effects.register(ID, new Effects.Definition(30, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.timeline(ID, Timeline.builder(30).track("head", keyframe(0, 0f), keyframe(8, 1.5f, Easing.EASE_OUT)).build());
        Effects.trails(ID,
            // Instance frame: x left, y up, z forward. A 160-degree arc 3 blocks around the caster, at chest height.
            Trail.path(Point.center(0, 1.2, 0), Trail.Paths.arc(3, 80, -160)).facing(Trail.Facing.AXIS)
                .width(.8f).span(0, .5f).track(Trail.Param.HEAD, "head").gradient(0xffffffff, 0xffa0e0ff, 0x002080ff).build(),
            Trail.path(Point.center(0, 1.2, 0), (s, t, out) -> {
                out[0] = -1.5 + 3 * s;                      // from the right hand to the left hand
                out[1] = Math.sin(s * Math.PI) * .8;        // bulging upward
                out[2] = .6 + .1 * Math.sin(t.localAge() * .8 + s * 9);
            }).segments(32).width(.15f).color(0xffd0a0ff).alpha(Trail.Curve.constant(1)).build());
    }

    /** Server: in front of the player, turned with their look. */
    public static boolean start(ServerPlayer player) {
        return Effects.start(ID, player.serverLevel(), Placement.at(player.position(), player.getYRot(), 0).withCaster(player)).isPresent();
    }
}
```

## 4. Timeline-controlled blade

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/TimelineTrail.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Placement;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Timeline.Easing;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Example 4 (0.16.0): a trail controlled by the timeline. Emission only in the "swing" phase, then the remaining
 * history fades by itself; width, opacity and color animate with tracks; "reset" clears the history instantly. The
 * blade is procedural ({@link Trail#blade}), so the arc is exactly in sync with the phases (the damage cue would use
 * the same "impact" marker on the server).
 */
public final class TimelineTrail {
    private TimelineTrail() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_timeline_trail");

    static final Timeline TIMELINE = Timeline.builder(60)
        .phase("swing", 10, 18, 0, 1)
        .track("angle", keyframe(0, 140f), keyframe(10, 150f), keyframe(18, -40f, Easing.EASE_OUT), keyframe(60, -40f))
        .track("width", keyframe(10, .6f), keyframe(14, 1.2f, Easing.EASE_OUT), keyframe(18, 1f))
        .track("heat", keyframe(10, 0f), keyframe(18, 1f))
        .marker("impact", 16)
        .marker("reset", 50)
        .build();

    /** Common mod constructor. */
    public static void register() {
        Effects.register(ID, new Effects.Definition(60, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.timeline(ID, TIMELINE);
        Trail.Motion base = blade(.4), tip = blade(2.8);
        Effects.trails(ID, Trail.blade(Point.center(), base, tip).lifetime(20).emitPhase("swing").clearAt("reset")
            .track(Trail.Param.WIDTH, "width").track(Trail.Param.COLOR, "heat")
            .colorRamp(0xff80c0ff, 0xffffffff, 0xffff8040).fade(0, .8f).build());
    }

    /** A point at {@code distance} along a blade whose angle (degrees) comes from the "angle" track. */
    static Trail.Motion blade(double distance) {
        return (t, out) -> {
            double a = Math.toRadians(t.value("angle"));
            out[0] = distance * Math.cos(a);
            out[1] = 1.4 + distance * Math.sin(a) * .8;
            out[2] = .5 + distance * Math.sin(a) * .6;
        };
    }

    /** Server. */
    public static boolean start(ServerPlayer player) {
        return Effects.start(ID, player.serverLevel(), Placement.at(player.position(), player.getYRot(), 0).withCaster(player)).isPresent();
    }
}
```

## 5. Rig capture (client)

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/RigIntegration.java -->
```java
package example.vfxsample.trails.examples;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.calamidade_awakening.api.v1.client.AnchorCapture;
import net.minecraft.client.model.IronGolemModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Example 5 (0.16.0), client only: feeding a trail with the real animated pose of a rig. The renderer reports where it
 * drew the hand and the blade tip this frame with {@link AnchorCapture#capture}; {@link WeaponTrail}'s sockets then
 * follow the actual animation (vanilla iron golem arms here, which swing as it walks and attacks).
 *
 * <p>GeckoLib is optional and not a dependency: in a GeoEntityRenderer, do the same in the bone callback of the
 * weapon bone (after the bone's transforms are applied to the PoseStack), calling
 * {@code AnchorCapture.capture(entity, "blade_tip", poseStack.last().pose())} for each socket, guarded by
 * {@code AnchorCapture.wanted(entity, name)}. The pose is visual only; damage uses server data
 * ({@code RigAnchors.approximate}).
 */
public final class RigIntegration {
    private RigIntegration() {}

    /** EntityRenderersEvent.AddLayers (client mod bus). */
    @SuppressWarnings("unchecked")
    public static void layers(EntityRenderersEvent.AddLayers event) {
        var renderer = event.getRenderer(EntityType.IRON_GOLEM);
        if (renderer instanceof LivingEntityRenderer<?, ?> living)
            ((LivingEntityRenderer<IronGolem, IronGolemModel<IronGolem>>) living)
                .addLayer(new Sockets((LivingEntityRenderer<IronGolem, IronGolemModel<IronGolem>>) living));
    }

    /** Draws nothing: captures the hand (blade base) and a point one block ahead of it (blade tip). */
    static final class Sockets extends RenderLayer<IronGolem, IronGolemModel<IronGolem>> {
        Sockets(LivingEntityRenderer<IronGolem, IronGolemModel<IronGolem>> parent) { super(parent); }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, IronGolem golem, float limbSwing,
                           float limbAmount, float partial, float age, float headYaw, float headPitch) {
            boolean base = AnchorCapture.wanted(golem, WeaponTrail.BASE), tip = AnchorCapture.wanted(golem, WeaponTrail.TIP);
            if (!base && !tip) return;
            pose.pushPose();
            var root = getParentModel().root();
            root.translateAndRotate(pose);
            root.getChild("right_arm").translateAndRotate(pose);
            pose.translate(0, 26 / 16f, 0);                        // model units: down the arm to the fist
            if (base) AnchorCapture.capture(golem, WeaponTrail.BASE, pose.last().pose());
            pose.translate(0, 0, -1.2f);                           // a blade 1.2 blocks ahead of the fist
            if (tip) AnchorCapture.capture(golem, WeaponTrail.TIP, pose.last().pose());
            pose.popPose();
        }
    }
}
```

## 6. Boss attack: trails and lights

<!-- arquivo: examples/vfx-sample/src/main/java/example/vfxsample/trails/examples/BossCleave.java -->
```java
package example.vfxsample.trails.examples;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Example 6 (0.16.0): a boss attack combining trails and lights. Use it as a phase's enter effect
 * ({@code Boss.builder(...).phase("rage", p -> p.enter(BossCleave.ID))}) or start it with {@code Effects.follow(boss, ...)}:
 * the trails follow the boss's weapon sockets, a CRITICAL light marks the danger area on the ground before the hit, and
 * a decorative ember trail drops first under budget pressure. Damage stays in a server cue on "impact".
 */
public final class BossCleave {
    private BossCleave() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vfxsample", "example_boss_cleave");

    /** Common mod constructor (after the boss's rig anchors are defined, see {@link WeaponTrail}). */
    public static void register() {
        Effects.register(ID, new Effects.Definition(50, 6, 0xffff3020, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withPriority(Effects.Priority.HERO));
        Effects.timeline(ID, Timeline.builder(50).phase("telegraph", 0, 22, 4, 2).phase("cleave", 22, 30, 0, 2)
            .track("danger", keyframe(0, 0f), keyframe(20, 1f), keyframe(24, 0f)).marker("impact", 27).build());
        Point base = Point.socket(WeaponTrail.BASE, 0, 0, 0), tip = Point.socket(WeaponTrail.TIP, 0, 0, 0);
        Effects.trails(ID,
            Trail.sweep(base, tip).lifetime(12).emitPhase("cleave").priority(Light.Priority.IMPORTANT)
                .gradient(0xffffffff, 0xffff6030, 0x00800000).intensity(1.8f).build(),
            Trail.motion(tip).width(.25f).lifetime(30).emitPhase("cleave").priority(Light.Priority.DECORATIVE)
                .gradient(0xffffa040, 0x00ff2000).build());
        Effects.lights(ID,
            Light.disc(Point.facing(0, 0, 3), 3).color(0xffff2010).intensity(1.5f).priority(Light.Priority.CRITICAL)
                .track(Light.Param.WEIGHT, "danger").build(),
            Light.point(tip).color(0xffff7030).intensity(2).radius(6).weightPhase("cleave").build());
    }
}
```
