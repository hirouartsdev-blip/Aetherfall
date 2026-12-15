package dev.arcanum.irons.nomanaskill.mixin;

import daripher.skilltree.client.widget.skill.SkillButton;
import daripher.skilltree.skill.PassiveSkill;
import daripher.skilltree.skill.PassiveSkillTree;
import dev.arcanum.irons.nomanaskill.NoManaSkillClientState;
import dev.arcanum.irons.nomanaskill.NoManaSkillRules;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

@Mixin(value = SkillButton.class, remap = false)
public abstract class NoManaSkillTooltipMixin {
    @Shadow @Final public PassiveSkill skill;

    @Inject(method = "getSkillTooltip", at = @At("RETURN"), cancellable = true)
    private void arcanum$explainManaRequirement(PassiveSkillTree tree,
                                               CallbackInfoReturnable<List<MutableComponent>> callback) {
        if (NoManaSkillClientState.hasMana() || !NoManaSkillRules.requiresMana(skill)) return;
        var result = new ArrayList<>(callback.getReturnValue());
        result.add(Component.empty());
        result.add(Component.translatable("arcanum.no_mana.skill_blocked").withStyle(ChatFormatting.RED));
        callback.setReturnValue(result);
    }
}
