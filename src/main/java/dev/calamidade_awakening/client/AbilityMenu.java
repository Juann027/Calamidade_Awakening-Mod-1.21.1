package dev.calamidade_awakening.client;

import dev.calamidade_awakening.api.VisualKind;
import java.util.function.BiConsumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Menu integration never consumes a key or sends a packet. ClientHooks arbitrates once. */
public interface AbilityMenu {
    AbilityMenu INSTANCE = new RimuAbilityMenu();

    void install();
    boolean capturesInput();
    boolean focus(ItemStack stack);
    VisualKind selected();
    float power(VisualKind kind);
    void bindings(Player player, BiConsumer<KeyMapping, VisualKind> consumer);
}
