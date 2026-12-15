package dev.arcanum.irons.mixin.armedguard;

import dev.arcanum.irons.armedguard.ArmedGuardModule;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An equipped transfer spell must not steal the use button from an unlocked, plain weapon guard. */
@Pseudo
@Mixin(targets = "dev.minezinho.ward.spell.ManaTransferHold", remap = false)
public abstract class WardGuardUsePriorityMixin {
    @Inject(method = "holdingHand", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void arcanum$preferWeaponGuard(Player player, CallbackInfoReturnable<InteractionHand> result) {
        if (ArmedGuardModule.canOwnUse(player)) result.setReturnValue(null);
    }

    @Inject(method = "candidate", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void arcanum$preserveWeaponUse(Player player, InteractionHand hand,
                                                 CallbackInfoReturnable<Object> result) {
        if (ArmedGuardModule.canOwnUse(player)) result.setReturnValue(null);
    }
}
