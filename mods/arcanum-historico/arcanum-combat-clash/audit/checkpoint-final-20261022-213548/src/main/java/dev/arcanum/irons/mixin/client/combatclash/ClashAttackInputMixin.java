package dev.arcanum.irons.mixin.client.combatclash;

import dev.arcanum.irons.client.combatclash.CombatClashClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Installed Mixin applies priorities in ascending order; run before BC's cancelling HEAD at 1000.
@Mixin(value = Minecraft.class, priority = 500)
public abstract class ClashAttackInputMixin {
    @Inject(method="startAttack",at=@At("HEAD"),cancellable=true)
    private void arcanum$clashClick(CallbackInfoReturnable<Boolean> ci) {
        if (dev.arcanum.irons.client.combatclash.slam.GroundSlamClient.tryAttackIntent()) {
            ci.setReturnValue(false); return;
        }
        if(CombatClashClient.blocksAttackInput(Minecraft.getInstance().player)) ci.setReturnValue(false);
    }
    @Inject(method="continueAttack",at=@At("HEAD"),cancellable=true)
    private void arcanum$clashHeld(boolean held, CallbackInfo ci) {
        if(CombatClashClient.blocksAttackInput(Minecraft.getInstance().player)) ci.cancel();
    }
}
