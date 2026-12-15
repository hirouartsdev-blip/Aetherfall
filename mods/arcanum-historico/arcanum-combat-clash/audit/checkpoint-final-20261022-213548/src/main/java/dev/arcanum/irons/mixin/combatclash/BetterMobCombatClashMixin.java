package dev.arcanum.irons.mixin.combatclash;

import dev.arcanum.irons.combatclash.CombatClashModule;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** BMC 1.1.17 interception occurs before invokeVanillaAttack installs temporary attributes. */
@Pseudo
@Mixin(targets = "bmc_re.better_mob_combat.logic.MobCombatLogic", remap = false)
public abstract class BetterMobCombatClashMixin {
    @Inject(method = {"beginAttack", "beginDelayedFallbackMeleeAttack"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void arcanum$consumeLockedAttack(Mob mob, Entity target, CallbackInfoReturnable<Boolean> ci) {
        if (CombatClashModule.suppressAttack(mob)) ci.setReturnValue(true);
    }
    @Inject(method = "performAttack", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void arcanum$clashBeforeDamage(Mob mob, @Coerce Object attack, Entity target, CallbackInfo ci) {
        if (CombatClashModule.beforeMobAttack(mob, target)) ci.cancel();
    }
}
