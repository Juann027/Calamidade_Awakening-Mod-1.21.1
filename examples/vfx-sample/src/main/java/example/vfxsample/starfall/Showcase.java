package example.vfxsample.starfall;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * {@code /vfxsample showcase} (vfx-sample 0.22.x): plays the hero samples one after another for the player who asked,
 * each where that player stands and looks when its turn comes: Convergence, Quake, Domain, Starfall, Orbital Lance
 * and Cataclysm.
 * Starfall and the Lance need a larger {@code terrainMaxVolume} (1,000,000 and 1,200,000); with a smaller limit their
 * craters are refused and the rest of the effect still plays. {@code /vfxsample showcase stop} ends the sequence.
 */
public final class Showcase {
    private Showcase() {}

    /** Command of each step and the ticks to wait after it. */
    private record Step(String command, int ticks) {}

    private static final Step[] STEPS = {
        new Step("vfxsample convergence", 340),
        new Step("vfxsample quake", 280),
        new Step("vfxsample domain", 360),
        new Step("vfxsample starfall", 440),
        new Step("vfxsample lance", 480),
        new Step("vfxsample singularity", 600),
        new Step("vfxsample clash", 720),
        new Step("vfxsample cataclysm", 1)
    };

    private static final class Queue {
        final Deque<Step> steps = new ArrayDeque<>(java.util.List.of(STEPS));
        int wait;
    }

    private static final Map<UUID, Queue> QUEUES = new HashMap<>();

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("showcase").executes(ctx -> start(ctx.getSource()))
            .then(Commands.literal("stop").executes(ctx -> stop(ctx.getSource())));
    }

    private static int start(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        QUEUES.put(player.getUUID(), new Queue());
        source.sendSuccess(() -> Component.translatable("vfxsample.showcase.started"), false);
        return 1;
    }

    private static int stop(CommandSourceStack source) throws CommandSyntaxException {
        return QUEUES.remove(source.getPlayerOrException().getUUID()) != null ? 1 : 0;
    }

    /** Server tick: runs each player's next step when its wait is over (as that player, from where they are now). */
    public static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        for (var it = QUEUES.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            Queue queue = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || queue.steps.isEmpty()) {
                it.remove();
                continue;
            }
            if (queue.wait-- > 0) continue;
            Step step = queue.steps.poll();
            server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), step.command());
            queue.wait = step.ticks();
        }
    }

    /** Server shutdown. */
    public static void clear() { QUEUES.clear(); }
}
