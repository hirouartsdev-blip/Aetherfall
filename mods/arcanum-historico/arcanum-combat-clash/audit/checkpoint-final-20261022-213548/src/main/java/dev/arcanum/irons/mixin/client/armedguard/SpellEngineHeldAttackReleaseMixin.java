package dev.arcanum.irons.mixin.client.armedguard;

import dev.arcanum.irons.client.armedguard.ArmedGuardAttackClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The original hotbar key is up during our held mouse gesture; it must not prematurely end that same cast. */
@Pseudo
@Mixin(targets = "net.spell_engine.client.casting.ClientCastController", remap = false)
public abstract class SpellEngineHeldAttackReleaseMixin {
    @Shadow @Final private LocalPlayer player;

    @Inject(method = "keyUp(Lnet/spell_engine/internals/casting/SpellCast$Option;)Z", at = @At("HEAD"),
        cancellable = true, require = 0, remap = false)
    private void arcanum$keepOwnedMouseCast(@Coerce Object option, CallbackInfoReturnable<Boolean> result) {
        if (player == Minecraft.getInstance().player && ArmedGuardAttackClient.ownsSpecial(option)) result.setReturnValue(false);
    }
}
