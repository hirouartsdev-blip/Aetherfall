package dev.arcanum.irons.mixin.client.armedguard;

import dev.arcanum.irons.client.armedguard.ArmedGuardMovement;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Native underwater sprint accepts any positive forward input, so scaling alone cannot veto it. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerGuardMovementMixin {
    @Inject(method = "canStartSprinting", at = @At("HEAD"), cancellable = true)
    private void arcanum$guardWalksLikeShield(CallbackInfoReturnable<Boolean> result) {
        if (ArmedGuardMovement.isSlowed((LocalPlayer) (Object) this)) result.setReturnValue(false);
    }
}
