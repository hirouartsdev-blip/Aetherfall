package dev.arcanum.irons.nomanaskill.mixin;

import daripher.skilltree.client.widget.SkillTreeWidgets;
import daripher.skilltree.config.ServerConfig;
import daripher.skilltree.skill.PassiveSkill;
import dev.arcanum.irons.nomanaskill.NoManaSkillClientState;
import dev.arcanum.irons.nomanaskill.NoManaSkillRules;
import net.minecraft.ChatFormatting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

@Mixin(value = SkillTreeWidgets.class, remap = false)
public abstract class NoManaSkillWidgetsMixin {
    @Shadow private int getCurrentLevel() { throw new AssertionError(); }

    @Inject(method = "canLearnSkill", at = @At("HEAD"), cancellable = true)
    private void arcanum$clientBirthRequirement(PassiveSkill skill, CallbackInfoReturnable<Boolean> callback) {
        if (!NoManaSkillClientState.hasMana() && NoManaSkillRules.requiresMana(skill)) callback.setReturnValue(false);
    }

    @Redirect(method = {"buySkillPoint", "canBuySkillPoint", "updateBuyPointButton"}, at = @At(value = "INVOKE",
            target = "Ldaripher/skilltree/config/ServerConfig;getSkillPointCost(I)I"))
    private int arcanum$displayActualExperienceCost(int level) {
        return NoManaSkillClientState.pointCost(ServerConfig.getSkillPointCost(level));
    }

    @Redirect(method = "buySkillPoint", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;giveExperiencePoints(I)V"))
    private void arcanum$predictRoundingCredit(LocalPlayer player, int amount) {
        player.giveExperiencePoints(amount);
        NoManaSkillClientState.predictPurchase(ServerConfig.getSkillPointCost(getCurrentLevel()));
    }

    @Inject(method = "getMergedSkillBonusesTooltips", at = @At("RETURN"), cancellable = true)
    private void arcanum$showInnatePhysicalTrait(CallbackInfoReturnable<List<Component>> callback) {
        if (NoManaSkillClientState.hasMana()) return;
        var result = new ArrayList<Component>();
        result.add(Component.translatable("arcanum.no_mana.trait").withStyle(ChatFormatting.GOLD));
        result.add(Component.translatable("arcanum.no_mana.trait.damage",
                Math.round(NoManaSkillClientState.damageBonus() * 100)).withStyle(ChatFormatting.GREEN));
        result.add(Component.translatable("arcanum.no_mana.trait.speed",
                Math.round(NoManaSkillClientState.speedBonus() * 100)).withStyle(ChatFormatting.GREEN));
        result.add(Component.translatable("arcanum.no_mana.trait.progress",
                Math.round((NoManaSkillClientState.multiplier() - 1) * 100)).withStyle(ChatFormatting.GREEN));
        result.add(Component.translatable("arcanum.no_mana.trait.restriction").withStyle(ChatFormatting.GRAY));
        result.add(Component.empty());
        result.addAll(callback.getReturnValue());
        callback.setReturnValue(result);
    }
}
