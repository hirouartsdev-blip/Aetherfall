package dev.arcanum.irons.nomanaskill.mixin;

import daripher.skilltree.skill.PassiveSkill;
import dev.arcanum.irons.nomanaskill.NoManaSkillRules;
import dev.arcanum.irons.manabirth.ManaBirthController;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PassiveSkill.class, remap = false)
public abstract class NoManaPassiveSkillMixin {
    @Inject(method = "learn", at = @At("HEAD"), cancellable = true)
    private void arcanum$preventRestoringMagicBonuses(ServerPlayer player, boolean firstTime, CallbackInfo callback) {
        if (!ManaBirthController.hasMana(player) && NoManaSkillRules.requiresMana((PassiveSkill) (Object) this))
            callback.cancel();
    }
}
