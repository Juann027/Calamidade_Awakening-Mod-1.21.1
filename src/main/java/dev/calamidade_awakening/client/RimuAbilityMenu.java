package dev.calamidade_awakening.client;

import cyou.rimuru.rimulib.mc1211.client.api.MenuApi;
import cyou.rimuru.rimulib.mc1211.api.SkillApi;
import dev.calamidade_awakening.item.AwakeningSkill;
import dev.calamidade_awakening.item.AwakeningSkills;
import dev.calamidade_awakening.CalamidadeAwakening;
import dev.calamidade_awakening.api.VisualKind;
import java.util.function.BiConsumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Adapts the existing Focus, tuning sliders and addon panel to the engine input loop. */
final class RimuAbilityMenu implements AbilityMenu {
    @Override public void install() {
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
        MenuApi.source(CalamidadeAwakening.ID).order(5);
    }

    @Override public boolean capturesInput() { return MenuApi.capturesInput(); }

    @Override public boolean focus(ItemStack stack) { return stack.is(AwakeningSkills.FOCUS.get()); }

    @Override public VisualKind selected() {
        var selected = cyou.rimuru.rimulib.mc1211.client.magic.ClientSkills.selected(AwakeningSkills.SET);
        return selected instanceof AwakeningSkill skill ? skill.visual : null;
    }

    @Override public void bindings(Player player, BiConsumer<KeyMapping, VisualKind> consumer) {
        if (!SkillApi.holds(player, AwakeningSkills.SET)) return;
        for (AwakeningSkill skill : AwakeningSkills.values()) {
            KeyMapping key = MenuApi.key(skill);
            if (key != null) consumer.accept(key, skill.visual);
        }
    }

    @Override public float power(VisualKind kind) {
        if (kind.addon() != null && kind.addon().power() != null) {
            for (var skill : AwakeningSkills.values()) if (skill.visual == kind)
                return cyou.rimuru.rimulib.mc1211.client.magic.SkillTuning.power(skill);
        }
        return 1;
    }
}
