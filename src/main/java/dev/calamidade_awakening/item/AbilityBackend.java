package dev.calamidade_awakening.item;

import dev.calamidade_awakening.api.VisualKind;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;

/** Server-side ability integration. Clock and ownership stay in StageNetwork. */
public interface AbilityBackend {
    AbilityBackend INSTANCE = new AwakeningSkills();

    void register(IEventBus bus);
    void cast(ServerPlayer player, int visual, float power);
    Vec3 target(ServerPlayer player);

    /** Shared between menu presentation and server acceptance. */
    static int cooldown(VisualKind kind) {
        return kind.addon() == null ? kind.duration + 10 : kind.addon().card().cooldown();
    }
}
