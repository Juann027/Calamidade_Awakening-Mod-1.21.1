package example.vfxsample.celestial;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.calamidade_awakening.api.v1.Backdrop;
import dev.calamidade_awakening.api.v1.Celestial;
import dev.calamidade_awakening.api.v1.EffectSource;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Placement;
import dev.calamidade_awakening.api.v1.Sky;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Timeline.Easing;
import example.vfxsample.celestial.examples.BossNight;
import example.vfxsample.celestial.examples.ReplacedSun;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Celestial Laboratory (VFX Sample 1.15.2, engine 0.16.1; garden and luminosity since 1.15.3, engine 0.16.2): independent removal and replacement of the vanilla sun and
 * moon through {@link Celestial}. {@code /vfxsample celestial <demo>} starts one sustained effect on the player (range
 * 1024, so the whole area sees it); {@code stop} releases every demo (the bodies fade back to vanilla with the
 * envelope), {@code reset} ends them at once. Demos replace each other: starting one releases the previous.
 *
 * <ul>
 * <li>{@code vanilla}: a priority-100 VANILLA override for both bodies (restores them over a profile or other effects);</li>
 * <li>{@code hide_sun}, {@code hide_moon}, {@code hide_both}: the vanilla bodies are not drawn at all;</li>
 * <li>{@code replace_sun}, {@code replace_moon}: subtle vanilla-style pixel-art bodies on the vanilla orbit and phases;</li>
 * <li>{@code big}: enlarged bodies (70 and 50 degrees);</li>
 * <li>{@code phases}: a crystal moon with a custom 4-phase sheet;</li>
 * <li>{@code animated}: an animated 8-frame plasma star with blended frames and spin;</li>
 * <li>{@code orbit}: a moon on a fast inclined custom orbit (one turn every 2 minutes);</li>
 * <li>{@code emissive}: emissive core and halo through the Emission API on both bodies;</li>
 * <li>{@code transition}: a replacement fading in and out on a 200-tick loop (vanilla, ember, vanilla);</li>
 * <li>{@code eclipse}: an eclipse crossing a replacement sun (it obscures it instead of painting its own);</li>
 * <li>{@code backdrop}: an opaque gradient background that redraws the bodies, with a replaced sun;</li>
 * <li>{@code dramatic}: a fixed crimson sun and a black void moon that covers the sky behind it;</li>
 * <li>{@code example sun|boss}: the compiled examples of the chapter;</li>
 * <li>{@code garden} (1.15.3): the Celestial Garden, one cohesive Vanilla++ sky ({@link CelestialGarden});</li>
 * <li>{@code orbits [normal|fast|faster]} (1.15.4): orbit, follow and satellite motion at 1×, 20× or 200× ({@link CelestialOrbits});</li>
 * <li>{@code luminosity} (1.15.3): one moon six ways — surface, rim, core, halo, white-hot ({@link CelestialLuminosity});</li>
 * <li>{@code stop}, {@code reset}, {@code list}.</li>
 * </ul>
 */
public final class CelestialLab {
    private CelestialLab() {}

    static final String TEX = "vfxsample:textures/sky/celestial/";
    private static final Map<String, ResourceLocation> DEMOS = new LinkedHashMap<>();
    private static final Map<UUID, List<Effects.Handle>> LIVE = new HashMap<>();

    /** Sustained between 40 and 160: the envelope fades in over ~34 ticks and out over ~67 after a release. */
    static final Timeline HOLD = Timeline.builder(240).sustain(40, 160).build();

    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("vfxsample", "celestial_" + name); }

    private static void demo(String name, Timeline timeline, Sky sky, Backdrop backdrop, Celestial... overrides) {
        ResourceLocation id = id(name);
        Effects.register(id, new Effects.Definition(timeline.duration(), 4, 0xffffd080, Effects.Shape.NONE, Effects.Material.NONE, null, null)
            .withRange(1024));
        Effects.timeline(id, timeline);
        if (sky != null) Effects.sky(id, sky);
        if (backdrop != null) Effects.backdrop(id, backdrop);
        Effects.celestial(id, overrides);
        DEMOS.put(name, id);
    }

    private static void demo(String name, Celestial... overrides) { demo(name, HOLD, null, null, overrides); }

    public static void register() {
        demo("vanilla", Celestial.vanilla(Celestial.Body.SUN).priority(100).build(),
            Celestial.vanilla(Celestial.Body.MOON).priority(100).build());
        demo("hide_sun", Celestial.hidden(Celestial.Body.SUN).build());
        demo("hide_moon", Celestial.hidden(Celestial.Body.MOON).build());
        demo("hide_both", Celestial.hidden(Celestial.Body.SUN).build(), Celestial.hidden(Celestial.Body.MOON).build());
        // Subtle: same layout, size and orbit as vanilla, a warmer sun and a cooler moon.
        demo("replace_sun", Celestial.sun().texture(TEX + "soft_sun.png").build());
        demo("replace_moon", Celestial.moon().texture(TEX + "soft_moon_phases.png").build());
        demo("big", Celestial.sun().texture(TEX + "ember_sun.png").smooth(true).size(70).build(),
            Celestial.moon().texture(TEX + "crystal_moon_phases.png").smooth(true).phases(4, 1).size(50).build());
        demo("phases", Celestial.moon().texture(TEX + "crystal_moon_phases.png").smooth(true).phases(4, 1).size(30).build());
        demo("animated", Celestial.sun().texture(TEX + "pulse_sheet.png").smooth(true).frames(8, 6).blendFrames(true)
            .spin(4).size(44).build());
        demo("orbit", Celestial.moon().texture(TEX + "soft_moon_phases.png").orbit(2400, 0).inclination(25).size(26).build());
        demo("emissive",
            Celestial.sun().texture(TEX + "soft_sun.png").size(36)
                .emission(Emission.builder().core(0xffffffff, 2.5f).coreWidth(.45f).halo(0xffffc060, 0xffff6020, 1.2f, 2.5f)
                    .body(1.2f).whiteHot(.6f).build()).build(),
            Celestial.moon().texture(TEX + "crystal_moon_phases.png").smooth(true).phases(4, 1).size(28)
                .emission(Emission.neon(0xffa070ff).halo(0xffa070ff, 0xff4020a0, .9f, 1.8f).body(1).build()).build());
        // Vanilla -> ember sun -> vanilla on a 160-tick loop (the WEIGHT track fades it in and out).
        // Loop 60..260 inside the envelope's plateau (56..288 of 400 ticks).
        demo("transition", Timeline.builder(400)
                .track("mix", keyframe(0, 0f), keyframe(60, 0f), keyframe(100, 1f, Easing.EASE_IN_OUT), keyframe(160, 1f),
                    keyframe(220, 0f, Easing.EASE_IN_OUT), keyframe(400, 0f))
                .sustain(60, 260).build(), null, null,
            Celestial.sun().texture(TEX + "ember_sun.png").smooth(true).size(40).track(Celestial.Param.WEIGHT, "mix").build());
        // The eclipse disk (22 degrees, the replacement disc's size) crosses the ember sun and back.
        demo("eclipse", Timeline.builder(400)
                .track("cover", keyframe(0, 0f), keyframe(60, 0f), keyframe(140, 1f, Easing.EASE_IN_OUT), keyframe(180, 1f),
                    keyframe(250, 0f, Easing.EASE_IN_OUT), keyframe(400, 0f))
                .sustain(60, 260).build(),
            Sky.eclipse().size(22).rotation(200).darken(.6f).track(Sky.Param.PROGRESS, "cover").build(), null,
            Celestial.sun().texture(TEX + "ember_sun.png").smooth(true).size(40).build());
        demo("backdrop", HOLD, null,
            Backdrop.gradient(0xff1a1040, 0xff6a3a7a, 0xff100818).vanillaSunMoon(true).build(),
            Celestial.sun().texture(TEX + "ember_sun.png").smooth(true).size(40).build());
        demo("dramatic", Celestial.sun().texture(TEX + "ember_sun.png").smooth(true).fixed(-60, 25).size(50).weather(0).build(),
            Celestial.moon().texture(TEX + "void_moon.png").smooth(true).staticPhase().fixed(120, 40).size(34)
                .blend(Celestial.Blend.ALPHA).weather(0).build());
        ReplacedSun.register();
        BossNight.register();
        // 0.16.2 (VFX Sample 1.15.3): the Celestial Garden and the luminosity comparison.
        CelestialGarden.register();
        CelestialLuminosity.register();
        // 0.16.2 hotfix B (VFX Sample 1.15.4): celestial motion and anchoring at three speeds.
        CelestialOrbits.register();
    }

    /** {@code /vfxsample celestial ...} */
    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        var root = Commands.literal("celestial");
        for (String demo : DEMOS.keySet())
            root.then(Commands.literal(demo).executes(ctx -> start(ctx.getSource(), DEMOS.get(demo), demo)));
        root.then(Commands.literal("garden").executes(ctx ->
            start(ctx.getSource(), "garden", CelestialGarden.ID, CelestialGarden.STARS_ID)));
        var orbits = Commands.literal("orbits").executes(ctx -> start(ctx.getSource(), "orbits", CelestialOrbits.id("normal")));
        for (String speed : CelestialOrbits.SPEEDS.keySet())
            orbits.then(Commands.literal(speed).executes(ctx -> start(ctx.getSource(), "orbits " + speed, CelestialOrbits.id(speed))));
        root.then(orbits);
        root.then(Commands.literal("luminosity").executes(ctx -> start(ctx.getSource(), "luminosity", CelestialLuminosity.ID)));
        root.then(Commands.literal("example")
            .then(Commands.literal("sun").executes(ctx -> start(ctx.getSource(), ReplacedSun.ID, "example_sun")))
            .then(Commands.literal("boss").executes(ctx -> start(ctx.getSource(), BossNight.ID, "example_boss"))));
        root.then(Commands.literal("list").executes(ctx -> {
            ctx.getSource().sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.celestial.list",
                "celestial demos: %s; garden; luminosity; orbits [normal|fast|faster]; example sun|boss; stop; reset", String.join(", ", DEMOS.keySet())), false);
            return DEMOS.size();
        }));
        root.then(Commands.literal("stop").executes(ctx -> {
            int k = release(ctx.getSource().getPlayerOrException().getUUID());
            ctx.getSource().sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.celestial.stopped",
                "celestial lab: %s demos released (fading back to vanilla)", k), false);
            return k;
        }));
        root.then(Commands.literal("reset").executes(ctx -> {
            int k = stop(ctx.getSource().getPlayerOrException().getUUID());
            ctx.getSource().sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.celestial.reset",
                "celestial lab: %s demos ended", k), false);
            return k;
        }));
        return root;
    }

    private static int start(CommandSourceStack source, ResourceLocation id, String name) throws CommandSyntaxException {
        return start(source, name, id);
    }

    /** Starts one demo made of one or more effects (released together). */
    private static int start(CommandSourceStack source, String name, ResourceLocation... ids) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        release(player.getUUID());
        int started = 0;
        for (ResourceLocation id : ids) {
            var h = Effects.start(id, player.serverLevel(), Placement.at(player.position(), 0, 0)
                .withCaster(player).withSource(EffectSource.script()));
            if (h.isPresent()) {
                LIVE.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(h.get());
                started++;
            }
        }
        source.sendSuccess(() -> Component.translatableWithFallback("command.vfxsample.celestial.started",
            "celestial %s", name), false);
        return started;
    }

    /** Releases the player's demos: each plays its exit, so the vanilla bodies fade back in. */
    public static int release(UUID player) {
        var list = LIVE.remove(player);
        if (list == null) return 0;
        int k = 0;
        for (var h : list) if (h.release() || h.stop()) k++;
        return k;
    }

    /** Ends the player's demos at once. */
    public static int stop(UUID player) {
        var list = LIVE.remove(player);
        if (list == null) return 0;
        int k = 0;
        for (var h : list) if (h.stop()) k++;
        return k;
    }

    public static void clear() { LIVE.clear(); }
}
