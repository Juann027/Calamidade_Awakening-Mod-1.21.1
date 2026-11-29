package example.vfxsample.trails;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.calamidade_awakening.api.v1.Beam;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.Placement;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Timeline.Easing;
import dev.calamidade_awakening.api.v1.Trail;
import dev.calamidade_awakening.api.v1.client.AnchorCapture;
import net.minecraft.client.model.ArmorStandArmorModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ArmorStandRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Rotations;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Trail Laboratory (VFX Sample 1.15.0, engine 0.16.0 Combat VFX phase 1): every native trail feature through the
 * public API an addon uses. {@code /vfxsample trail <demo>}; scenes start 8 blocks ahead of the player, facing them,
 * so the same position and look repeat the same image (profile comparisons with F8, counters on F7 page 4).
 *
 * <ul>
 * <li>{@code sword}: dual-anchor swept surface from a <b>real captured client pose</b>: an armor stand (scale 1.8)
 * swings its right arm (server-animated arm pose, synchronized by vanilla); a render layer captures the blade base and
 * tip from the arm's model part with {@link AnchorCapture#capture} every frame. This is the same mechanism a GeckoLib
 * renderer uses (capture the bone matrix), tested without GeckoLib.</li>
 * <li>{@code projectile}: an arrow with a fire trail, a smoke trail and a light, followed with {@code Effects.follow}.</li>
 * <li>{@code dash}: <b>simulated</b> moving anchor (a procedural zig-zag dash), electric sprite sheet.</li>
 * <li>{@code spiral}, {@code orbit}: procedural ribbons (helix path revealed by the HEAD track) and orbiting motion
 * trails.</li>
 * <li>{@code textured}: repeat-mapped runes with UV scrolling and gradients, plus a premultiplied slash.</li>
 * <li>{@code fade}: emission phases, natural decay, and an instant clear at a marker (ink style).</li>
 * <li>{@code discontinuity}: an anchor that teleports 7 blocks every second: no ribbon joins the positions.</li>
 * <li>{@code integration}: a timeline-driven procedural blade (ink + energy), a light cookie and a beam at the impact.</li>
 * <li>{@code stress <count> [spread|clustered]}: 4..192 trails (4 per instance).</li>
 * <li>{@code stop}: ends the scenes and removes the armor stands.</li>
 * </ul>
 */
public final class TrailLab {
    private TrailLab() {}

    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("vfxsample", "trail_" + name); }

    public static final ResourceLocation SWORD = id("sword"), PROJECTILE = id("projectile"), DASH = id("dash"),
        SPIRAL = id("spiral"), ORBIT = id("orbit"), TEXTURED = id("textured"), FADE = id("fade"),
        DISCONTINUITY = id("discontinuity"), INTEGRATION = id("integration"), STRESS = id("stress");

    static final String FIRE = "vfxsample:textures/trails/fire.png", INK = "vfxsample:textures/trails/ink.png",
        ELECTRIC = "vfxsample:textures/trails/electric.png", RUNES = "vfxsample:textures/trails/runes.png",
        SLASH = "vfxsample:textures/trails/slash.png";
    /** Name of the rig sockets the armor stand layer captures. */
    public static final String BASE = "lab_blade_base", TIP = "lab_blade_tip";
    /** Name shown by the lab's armor stands (also how the client layer recognizes them). */
    static final String STAND_NAME = "Trail Lab";
    /** Sword swing cycle, ticks: swing 0..8, hold, slow return 20..34 (no emission), hold. */
    static final int CYCLE = 40;

    private static final Map<UUID, List<Effects.Handle>> LIVE = new HashMap<>();
    private static final Map<UUID, List<ArmorStand>> STANDS = new HashMap<>();

    // ------------------------------------------------------------------------------------------- registration

    /** Common constructor: every lab effect (definition, timeline, trails, lights, beams). */
    public static void register() {
        // The six compiled usage examples of docs/TRAILS-0.16.md (also /vfxsample trail example <name>).
        example.vfxsample.trails.examples.ProjectileTrail.register();
        example.vfxsample.trails.examples.WeaponTrail.register();
        example.vfxsample.trails.examples.RibbonPath.register();
        example.vfxsample.trails.examples.TimelineTrail.register();
        example.vfxsample.trails.examples.BossCleave.register();
        def(SWORD, 41, 5);
        Effects.timeline(SWORD, Timeline.builder(41).phase("swing", 0, 9, 0, 1).sustain(0, 40).build());
        Effects.trails(SWORD,
            Trail.sweep(Point.socket(BASE, 0, 0, 0), Point.socket(TIP, 0, 0, 0)).lifetime(8).emitPhase("swing")
                .sampling(.05f, 0).adaptive(3).smoothing(4).maxSamples(96).priority(Light.Priority.IMPORTANT)
                .gradient(0xffffffff, 0xffb8f0ff, 0xff3a8cff, 0x002050ff).edgeColors(0x60ffffff, 0xffffffff)
                .alpha(Trail.Curve.points(1, .85f, 0)).intensity(1.6f).softness(.2f).build(),
            Trail.sweep(Point.socket(BASE, 0, 0, 0), Point.socket(TIP, 0, 0, 0)).lifetime(14).emitPhase("swing")
                .sampling(.08f, 0).smoothing(3).pivot(1).widthCurve(Trail.Curve.linear(.35f, .1f))
                .color(0xff7fd8ff).alpha(Trail.Curve.linear(.45f, 0)).priority(Light.Priority.DECORATIVE).build());
        Effects.lights(SWORD, Light.point(Point.socket(TIP, 0, 0, 0)).color(0xff8ccfff).intensity(1.4f).radius(5)
            .weightPhase("swing").build());

        def(PROJECTILE, 100, 2);
        Effects.trails(PROJECTILE,
            Trail.motion(Point.anchor(0, 0, 0)).width(.55f).lifetime(12).taper(0, 1).texture(FIRE).uvScroll(2.5f)
                .gradient(0xfffff4c0, 0xffffa030, 0xffc02810, 0x00401008).intensity(1.4f).softness(.2f)
                .priority(Light.Priority.IMPORTANT).build(),
            Trail.motion(Point.anchor(0, 0, 0)).width(.9f).lifetime(34).texture(INK).mapping(Trail.Mapping.REPEAT)
                .uvScale(.5f, 1).blend(Trail.Blend.ALPHA).gradient(0x00303030, 0x90505050, 0x00707070)
                .widthCurve(Trail.Curve.linear(.4f, 1.6f)).priority(Light.Priority.DECORATIVE).build());
        Effects.lights(PROJECTILE, Light.point(Point.anchor(0, 0, 0)).color(0xffff9a40).intensity(2).radius(6).build());

        def(DASH, 70, 8);
        Trail.Motion zigzag = (t, out) -> {
            double a = t.localAge();
            // Four dashes of 6 ticks (5 blocks each), a 4-tick pause between them; simulated anchor, no entity.
            int leg = (int) Math.min(3, a / 10);
            double k = Math.clamp((a - leg * 10) / 6.0, 0, 1);
            k = 1 - Math.pow(1 - k, 3);
            double x0 = leg % 2 == 0 ? -3 : 3, x1 = -x0;
            out[0] = x0 + (x1 - x0) * k;
            out[1] = 1 + .25 * Math.sin(a * .7);
            out[2] = -6 + leg * 2.5 + k * 2.5;
        };
        Effects.trails(DASH,
            Trail.motion(Point.center()).motion(zigzag).width(.7f).lifetime(10).texture(ELECTRIC).frames(4, 16)
                .mapping(Trail.Mapping.REPEAT_FROM_HEAD).gradient(0xffffffff, 0xff9ad8ff, 0x003070ff).intensity(1.5f)
                .softness(.1f).build(),
            Trail.motion(Point.center()).motion(zigzag).width(1.8f).lifetime(14).color(0xff4070ff)
                .alpha(Trail.Curve.linear(.35f, 0)).taper(0, 1).priority(Light.Priority.DECORATIVE).build());

        def(SPIRAL, 90, 6);
        Effects.timeline(SPIRAL, Timeline.builder(90).track("head", keyframe(0, 0f), keyframe(70, 1.6f, Easing.SMOOTH),
            keyframe(90, 1.6f)).track("fade", keyframe(0, 1f), keyframe(70, 1f), keyframe(90, 0f, Easing.SMOOTH)).build());
        Effects.trails(SPIRAL,
            Trail.path(Point.center(), Trail.Paths.helix(1.8, 6, 3, .3)).segments(110).facing(Trail.Facing.TRANSPORT)
                .width(.55f).span(0, .6f).track(Trail.Param.HEAD, "head").track(Trail.Param.WEIGHT, "fade")
                .texture(RUNES).mapping(Trail.Mapping.REPEAT).uvScroll(1.5f).gradient(0xffffffff, 0xffff70e0, 0x004060ff)
                .alpha(Trail.Curve.taper(.05f, .5f)).build(),
            Trail.path(Point.center(), (s, t, out) -> {
                double a = (s * 3 + .3 * t.localAge() / 20.0 + .5) * Math.TAU;
                out[0] = 1.8 * Math.sin(a); out[1] = s * 6; out[2] = 1.8 * Math.cos(a);
            }).segments(110).facing(Trail.Facing.TRANSPORT).width(.35f).span(0, .6f).track(Trail.Param.HEAD, "head")
                .track(Trail.Param.WEIGHT, "fade").gradient(0xffffffff, 0xff60f0ff, 0x002040ff).build());

        def(ORBIT, 200, 6);
        Effects.trails(ORBIT,
            orbit(2.4, 0, 1.0, 0xffffe070, 0xffff8020),
            orbit(3.4, 35, -.7, 0xff80fff0, 0xff2090ff),
            orbit(4.4, -25, .5, 0xffe0a0ff, 0xff8030ff),
            Trail.path(Point.center(0, 1.5, 0), Trail.Paths.circle(5.5, .1)).segments(96).facing(Trail.Facing.AXIS)
                .width(.25f).color(0xffffffff).alpha(Trail.Curve.constant(.35f)).blend(Trail.Blend.ALPHA)
                .priority(Light.Priority.DECORATIVE).build());

        def(TEXTURED, 160, 6);
        Trail.Motion figure8 = (t, out) -> {
            double a = t.localAge() / 20.0 * Math.TAU * .35;
            double d = 1 + Math.sin(a) * Math.sin(a);
            out[0] = 4 * Math.cos(a) / d; out[1] = 1.6 + .4 * Math.sin(2 * a); out[2] = 4 * Math.sin(a) * Math.cos(a) / d;
        };
        Effects.trails(TEXTURED,
            Trail.motion(Point.center()).motion(figure8).width(.9f).lifetime(40).maxSamples(128).texture(RUNES)
                .mapping(Trail.Mapping.REPEAT).uvScroll(-1.2f).gradient(0xffffffff, 0xffffd060, 0xffff6020, 0x00800000)
                .facing(Trail.Facing.AXIS).alpha(Trail.Curve.taper(.02f, .6f)).softness(0).build(),
            Trail.motion(Point.center(0, .9, 0)).motion(figure8).width(1.4f).lifetime(18).texture(SLASH)
                .blend(Trail.Blend.PREMULTIPLIED).alpha(Trail.Curve.linear(1, 0)).softness(.15f).build());

        def(FADE, 160, 6);
        Effects.timeline(FADE, Timeline.builder(160).phase("first", 0, 40, 0, 0).phase("second", 70, 110, 0, 0)
            .marker("cut", 95).build());
        Trail.Motion pivot = (t, out) -> { out[0] = 0; out[1] = 1.5; out[2] = 0; };
        Trail.Motion spin = (t, out) -> {
            double a = t.localAge() / 20.0 * Math.TAU * .9;
            out[0] = 3 * Math.cos(a); out[1] = 1.5 + 3 * Math.sin(a) * .6; out[2] = 3 * Math.sin(a) * .8;
        };
        Effects.trails(FADE,
            Trail.blade(Point.center(), pivot, spin).lifetime(25).maxSamples(192).emitPhase("first").blend(Trail.Blend.ALPHA)
                .texture(INK).gradient(0xff101018, 0xe0282038, 0x00403060).alpha(Trail.Curve.points(1, .9f, 0)).build(),
            Trail.blade(Point.center(), pivot, spin).lifetime(25).maxSamples(192).emitPhase("second").clearAt("cut")
                .texture(INK).blend(Trail.Blend.ALPHA).gradient(0xff181010, 0xe0402020, 0x00602020).build());

        def(DISCONTINUITY, 160, 10);
        Effects.trails(DISCONTINUITY, Trail.motion(Point.center()).motion((t, out) -> {
                double a = t.localAge() / 20.0 * Math.TAU;
                int jump = (int) (t.localAge() / 20) % 2;
                out[0] = 2.2 * Math.cos(a) + (jump == 0 ? -3.5 : 3.5); out[1] = 1.4; out[2] = 2.2 * Math.sin(a);
            }).breakOn(3, 8).width(.5f).lifetime(30).maxSamples(128).gradient(0xffffffff, 0xff70ff90, 0x0000a040)
            .intensity(1.3f).build());

        def(INTEGRATION, 70, 8);
        Effects.timeline(INTEGRATION, Timeline.builder(70)
            .phase("windup", 0, 20, 4, 2).phase("swing", 20, 29, 0, 1).phase("glow", 27, 60, 0, 25)
            .track("angle", keyframe(0, 150f), keyframe(20, 175f, Easing.SMOOTH), keyframe(29, -45f, Easing.EASE_OUT),
                keyframe(70, -50f))
            .track("reveal", keyframe(26, 0f), keyframe(29, 1f, Easing.EASE_OUT), keyframe(50, 1f), keyframe(62, 0f))
            .marker("impact", 28).build());
        Trail.Motion hilt = blade(.5), point = blade(3.6);
        Effects.trails(INTEGRATION,
            Trail.blade(Point.center(), hilt, point).lifetime(18).emitPhase("swing").blend(Trail.Blend.ALPHA)
                .texture(INK).sampling(.05f, 0).smoothing(4).priority(Light.Priority.CRITICAL)
                .gradient(0xff08060c, 0xf0201030, 0x00401060).alpha(Trail.Curve.points(1, 1, .6f, 0)).build(),
            Trail.blade(Point.center(), hilt, point).lifetime(12).emitPhase("swing").pivot(1)
                .widthCurve(Trail.Curve.linear(.45f, .2f)).sampling(.05f, 0).smoothing(4)
                .gradient(0xffffffff, 0xffd090ff, 0x006020ff).intensity(1.8f).softness(.3f).build());
        Effects.beams(INTEGRATION, Beam.builder(Point.facing(-1.5, 0, 2.2), Point.facing(-1.5, 9, 2.2)).width(.12f, 1.1f)
            .color(0xffffffff, 0xffb070ff).track(Beam.Param.REVEAL, "reveal").weightPhase("glow").build());
        Effects.lights(INTEGRATION,
            Light.projector(Point.facing(-1.5, 4, 2.2), 6, 6).cookie("vfxsample:textures/lights/runas.png")
                .color(0xffc080ff).intensity(2.4f).radius(9).weightPhase("glow").priority(Light.Priority.CRITICAL).build(),
            Light.point(Point.center(0, 1.6, 0)).color(0xffa070ff).intensity(1.2f).radius(5).weightPhase("windup").build());

        def(STRESS, 400, 5);
        Effects.trails(STRESS, orbit(1.4, 0, 1.3, 0xffffffff, 0xff40a0ff), orbit(2.0, 40, -1, 0xffffe0a0, 0xffff6020),
            orbit(2.6, -35, .8, 0xffa0ffa0, 0xff20c060), orbit(3.2, 70, -.6, 0xffffa0ff, 0xffa020ff));
    }

    private static void def(ResourceLocation id, int ticks, double radius) {
        Effects.register(id, new Effects.Definition(ticks, radius, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE,
            null, null).withRange(160));
    }

    /** An orbiting motion trail: radius, tilt (degrees), turns per second, head and tail colors. */
    static Trail orbit(double radius, double tilt, double turns, int head, int tail) {
        double c = Math.cos(Math.toRadians(tilt)), sn = Math.sin(Math.toRadians(tilt));
        return Trail.motion(Point.center(0, 1.5, 0)).motion((t, out) -> {
                double a = t.localAge() / 20.0 * Math.TAU * turns;
                double x = radius * Math.cos(a), z = radius * Math.sin(a);
                out[0] = x; out[1] = z * sn; out[2] = z * c;
            }).width(.32f).lifetime(16).gradient(head, tail, tail & 0x00ffffff).intensity(1.3f).taper(0, 1).build();
    }

    /** A point at {@code distance} along the integration blade, its angle from the "angle" track (degrees). */
    static Trail.Motion blade(double distance) {
        return (t, out) -> {
            double a = Math.toRadians(t.value("angle"));
            // Plane tilted forward: left axis x and an up-forward axis (0, .87, .5); pivot 1.5 blocks up.
            out[0] = distance * Math.cos(a);
            out[1] = 1.5 + distance * Math.sin(a) * .87;
            out[2] = .6 + distance * Math.sin(a) * .5;
        };
    }

    // ------------------------------------------------------------------------------------------- commands

    /** {@code /vfxsample trail ...} */
    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        var root = Commands.literal("trail");
        root.then(Commands.literal("sword").executes(ctx -> sword(ctx.getSource())));
        root.then(Commands.literal("projectile").executes(ctx -> projectile(ctx.getSource())));
        for (var demo : List.of(DASH, SPIRAL, ORBIT, TEXTURED, FADE, DISCONTINUITY, INTEGRATION)) {
            String name = demo.getPath().substring("trail_".length());
            root.then(Commands.literal(name).executes(ctx -> scene(ctx.getSource(), demo, name)));
        }
        var count = Commands.argument("count", IntegerArgumentType.integer(4, 192))
            .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(List.of("16", "64", "128", "192"), b));
        count.executes(ctx -> stress(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "count"), false));
        count.then(Commands.literal("spread").executes(ctx -> stress(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "count"), false)));
        count.then(Commands.literal("clustered").executes(ctx -> stress(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "count"), true)));
        root.then(Commands.literal("stress").then(count));
        root.then(Commands.literal("example")
            .then(Commands.literal("projectile").executes(ctx ->
                example.vfxsample.trails.examples.ProjectileTrail.throwFrom(ctx.getSource().getPlayerOrException()) ? 1 : 0))
            .then(Commands.literal("ribbon").executes(ctx ->
                example.vfxsample.trails.examples.RibbonPath.start(ctx.getSource().getPlayerOrException()) ? 1 : 0))
            .then(Commands.literal("timeline").executes(ctx ->
                example.vfxsample.trails.examples.TimelineTrail.start(ctx.getSource().getPlayerOrException()) ? 1 : 0))
            .then(Commands.literal("weapon").executes(ctx -> weaponExample(ctx.getSource()))));
        root.then(Commands.literal("stop").executes(ctx -> {
            int k = stop(ctx.getSource().getPlayerOrException().getUUID());
            ctx.getSource().sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.trail.stopped",
                "trail lab: %s instances stopped", k), false);
            return k;
        }));
        return root;
    }

    /** Ahead of the player (8 blocks, on their feet level), facing them. */
    private static Vec3 ahead(ServerPlayer player, double distance) {
        Vec3 look = player.getLookAngle().multiply(1, 0, 1);
        if (look.lengthSqr() < 1e-4) look = new Vec3(0, 0, 1);
        return player.position().add(look.normalize().scale(distance));
    }

    private static boolean start(ServerPlayer player, ResourceLocation id, Vec3 at) {
        var h = Effects.start(id, player.serverLevel(), Placement.at(at, player.getYRot() + 180, 0).withCaster(player));
        h.ifPresent(handle -> LIVE.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(handle));
        return h.isPresent();
    }

    private static int scene(CommandSourceStack source, ResourceLocation id, String name) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        boolean ok = start(player, id, ahead(player, 8));
        source.sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.trail." + name,
            "trail " + name), false);
        return ok ? 1 : 0;
    }

    private static int sword(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = player.serverLevel();
        Vec3 at = ahead(player, 6);
        ArmorStand stand = new ArmorStand(level, at.x, at.y, at.z);
        stand.setYRot(player.getYRot() + 90);
        stand.setYBodyRot(player.getYRot() + 90);
        stand.setShowArms(true);
        stand.setNoBasePlate(true);
        stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_SWORD));
        stand.setCustomName(Component.literal(STAND_NAME));
        stand.setCustomNameVisible(false);
        stand.setInvulnerable(true);
        var scale = stand.getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(1.8);
        pose(stand, 0);
        level.addFreshEntity(stand);
        STANDS.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(stand);
        var h = Effects.follow(SWORD, stand, Vec3.ZERO);
        h.ifPresent(handle -> LIVE.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(handle));
        source.sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.trail.sword",
            "sword: swept surface between two captured rig sockets (real client arm pose of an armor stand, not GeckoLib)"), false);
        return h.isPresent() ? 1 : 0;
    }

    private static int projectile(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = player.serverLevel();
        Arrow arrow = new Arrow(level, player, new ItemStack(Items.ARROW), null);
        arrow.shootFromRotation(player, player.getXRot() - 8, player.getYRot(), 0, 2.4f, 0);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        arrow.setBaseDamage(0);
        level.addFreshEntity(arrow);
        var h = Effects.follow(PROJECTILE, arrow, Vec3.ZERO);
        h.ifPresent(handle -> LIVE.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(handle));
        source.sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.trail.projectile",
            "projectile: fire and smoke trails following a real arrow"), false);
        return h.isPresent() ? 1 : 0;
    }

    /** Example 2 + 5: an iron golem whose real arm animation (captured by RigIntegration) drives a weapon trail. */
    private static int weaponExample(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Vec3 at = ahead(player, 6);
        var golem = new net.minecraft.world.entity.animal.IronGolem(EntityType.IRON_GOLEM, player.serverLevel());
        golem.moveTo(at.x, at.y, at.z, player.getYRot() + 90, 0);
        golem.setPersistenceRequired();
        player.serverLevel().addFreshEntity(golem);
        // Walk across the view so the arms swing.
        golem.getNavigation().moveTo(at.x + 12 * Math.cos(Math.toRadians(player.getYRot())), at.y,
            at.z + 12 * Math.sin(Math.toRadians(player.getYRot())), 1.0);
        return example.vfxsample.trails.examples.WeaponTrail.start(golem) ? 1 : 0;
    }

    private static int stress(CommandSourceStack source, int count, boolean clustered) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        stop(player.getUUID());
        int instances = (count + 3) / 4;
        Vec3 center = ahead(player, 24);
        var rng = new java.util.Random(42);
        int ok = 0;
        for (int i = 0; i < instances; i++) {
            Vec3 at;
            if (clustered) at = center.add(rng.nextGaussian() * 2, 0, rng.nextGaussian() * 2);
            else at = center.add((i % 8 - 3.5) * 4.5, 0, (i / 8 - 2.5) * 4.5);
            // Script source: lab load must not count against the player's own 16 instances (server source limits).
            var h = Effects.start(STRESS, player.serverLevel(), Placement.at(at, player.getYRot() + 180, 0)
                .withSource(dev.calamidade_awakening.api.v1.EffectSource.script()));
            h.ifPresent(handle -> LIVE.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(handle));
            if (h.isPresent()) ok++;
        }
        int k = ok;
        source.sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.trail.stress",
            "stress: %s instances, %s trails (%s); F7 page 4 shows the trail budget", k, k * 4,
            clustered ? "clustered" : "spread"), false);
        return ok;
    }

    /** Ends the player's lab instances and removes their armor stands. */
    public static int stop(UUID player) {
        int k = 0;
        var list = LIVE.remove(player);
        if (list != null) for (var h : list) if (h.stop()) k++;
        var stands = STANDS.remove(player);
        if (stands != null) for (var s : stands) s.discard();
        return k;
    }

    /** Server shutdown. */
    public static void clear() {
        LIVE.clear();
        STANDS.clear();
    }

    // ------------------------------------------------------------------------------------------- sword animation

    /** Server tick: animates the right arm of every lab armor stand (vanilla synchronizes the pose). */
    public static void tick(ServerTickEvent.Post event) {
        for (var list : STANDS.values()) {
            list.removeIf(s -> s.isRemoved());
            for (ArmorStand s : list) pose(s, s.tickCount % CYCLE);
        }
    }

    /** Right arm pose at a phase of the cycle: a fast diagonal swing, a hold, a slow return. */
    static void pose(ArmorStand stand, int phase) {
        float k;
        if (phase <= 8) { k = phase / 8f; k = 1 - (1 - k) * (1 - k) * (1 - k); }
        else if (phase < 20) k = 1;
        else if (phase < 34) { k = 1 - (phase - 20) / 14f; k = k * k * (3 - 2 * k); }
        else k = 0;
        // From raised behind the shoulder to low across the body.
        float x = -170 + k * 150, y = 55 - k * 115, z = 10 - k * 30;
        stand.setRightArmPose(new Rotations(x, y, z));
    }

    // ------------------------------------------------------------------------------------------- client

    /** Client only: the armor stand layer that captures the blade sockets from the arm model part every frame. */
    public static final class Client {
        private Client() {}

        public static void layers(EntityRenderersEvent.AddLayers event) {
            ArmorStandRenderer renderer = event.getRenderer(EntityType.ARMOR_STAND);
            if (renderer != null) renderer.addLayer(new Blade(renderer));
        }

        /** Draws nothing: captures the hand (blade base) and the blade tip in the arm's frame when an effect wants them. */
        static final class Blade extends RenderLayer<ArmorStand, ArmorStandArmorModel> {
            Blade(ArmorStandRenderer parent) { super(parent); }

            @Override
            public void render(PoseStack pose, MultiBufferSource buffers, int light, ArmorStand stand, float limbSwing,
                               float limbAmount, float partial, float age, float headYaw, float headPitch) {
                if (stand.getCustomName() == null || !STAND_NAME.equals(stand.getCustomName().getString())) return;
                boolean base = AnchorCapture.wanted(stand, BASE), tip = AnchorCapture.wanted(stand, TIP);
                if (!base && !tip) return;
                pose.pushPose();
                getParentModel().rightArm.translateAndRotate(pose);
                // Model units (1/16 block), y down the arm: the hand is ~10 px down; the blade leaves it forward and up.
                pose.translate(-1 / 16f, 10 / 16f, -1 / 16f);
                if (base) AnchorCapture.capture(stand, BASE, pose.last().pose());
                pose.translate(0, -.57f * 1.15f, -.82f * 1.15f);
                if (tip) AnchorCapture.capture(stand, TIP, pose.last().pose());
                pose.popPose();
            }
        }
    }
}
