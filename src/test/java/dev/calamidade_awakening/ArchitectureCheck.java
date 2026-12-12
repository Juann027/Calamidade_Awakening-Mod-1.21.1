package dev.calamidade_awakening;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Keep new engine code free of driver types. Examine fully qualified uses as well as imports. */
public final class ArchitectureCheck {
    private static final Path ROOT = Path.of("src/main/java/dev/calamidade_awakening");
    private static final Map<String, Set<String>> DRIVERS = Map.of(
        "CalamidadeAwakening", Set.of("RimuMod", "api.RimulibApi"),
        "item/ResourcePublisher", Set.of("api.RimulibApi"),
        "item/AwakeningFocus", Set.of("skill.SkillHolder", "skill.SkillSet"),
        "item/AwakeningSkills", Set.of("api.SkillApi", "skill.SkillSet", "api.AimApi", "skill.Tuning"),
        "item/AwakeningSkill", Set.of("skill.Skill", "skill.Power"),
        "client/RimuAbilityMenu", Set.of("client.api.MenuApi", "api.SkillApi", "client.api.UiApi",
            "client.magic.WhiteSpace", "client.magic.ClientSkills", "client.magic.SkillTuning"),
        "client/StageFilms", Set.of("client.api.FilmApi", "client.cinematic.Subject", "client.cinematic.Shot",
            "client.cinematic.CameraPose"),
        "client/RimuStageBackend", Set.of("client.api.FxApi", "client.render.Uniforms"),
        "api/v1/client/AddonLayers", Set.of("client.api.FxApi", "client.cinematic.Shot", "client.cinematic.Subject",
            "client.render.Uniforms"));
    private static final Pattern DRIVER = Pattern.compile("cyou[.]rimuru[.]rimulib[.]mc1211[.]((?:[a-z0-9_]+[.])*[A-Z][a-zA-Z0-9_]*)");
    private static final Pattern CLIENT = Pattern.compile("(?:minecraft|neoforge|calamidade_awakening|mc1211)[.]client[.]");

    static void run() {
        int references = 0;
        try (var files = Files.walk(ROOT)) {
            for (var file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String key = ROOT.relativize(file).toString().replace('\\', '/').replace(".java", "");
                String code = Files.readString(file);
                if (!(key.startsWith("client/") || key.startsWith("api/v1/client/") || key.startsWith("mixin/")))
                    require(!CLIENT.matcher(code).find(), key + " loads client code");
                var uses = DRIVER.matcher(code);
                while (uses.find()) {
                    references++;
                    require(DRIVERS.getOrDefault(key, Set.of()).contains(uses.group(1)), key + " imports " + uses.group());
                }
                require(!uses.replaceAll("").contains("cyou.rimuru"), "Unexpected driver namespace or wildcard in " + key);
                if (!key.equals("net/Net") && !key.equals("client/ClientNet"))
                    require(!code.contains("PacketDistributor") && !code.contains("RegisterPayloadHandlersEvent"),
                        "Bypassed transport in " + key);
            }
            String net = Files.readString(ROOT.resolve("net/Net.java"));
            require(net.contains("PROTOCOL = \"" + System.getProperty("engine.version") + "\""), "Protocol mismatch");
            require(net.contains("executesOn(HandlerThread.MAIN)") && !net.contains(".optional()"), "Unsafe registrar");
            require(net.split("PACKET.register\\(registrar\\)", -1).length == 11, "Unexpected downstream registration count");
            require(net.split("playToServer\\(", -1).length == 2, "Unexpected upstream registration count");
        } catch (IOException ex) {
            throw new AssertionError(ex);
        }
        System.out.println("ArchitectureCheck PASS: " + references + " explicit driver references");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
