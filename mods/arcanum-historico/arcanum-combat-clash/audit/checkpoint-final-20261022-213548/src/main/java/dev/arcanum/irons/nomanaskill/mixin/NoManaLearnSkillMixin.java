package dev.arcanum.irons.nomanaskill.mixin;

import daripher.skilltree.capability.skill.IPlayerSkills;
import daripher.skilltree.network.message.LearnSkillMessage;
import daripher.skilltree.skill.PassiveSkill;
import dev.arcanum.irons.nomanaskill.NoManaSkillRules;
import dev.arcanum.irons.manabirth.ManaBirthController;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LearnSkillMessage.class, remap = false)
public abstract class NoManaLearnSkillMixin {
    @Inject(method = "canLearn", at = @At("HEAD"), cancellable = true)
    private static void arcanum$birthRequirement(ServerPlayer player, IPlayerSkills capability, PassiveSkill skill,
                                                CallbackInfoReturnable<Boolean> callback) {
        if (!ManaBirthController.hasMana(player) && NoManaSkillRules.requiresMana(skill)) {
            player.displayClientMessage(Component.translatable("arcanum.no_mana.skill_blocked"), true);
            callback.setReturnValue(false);
        }
    }
}
