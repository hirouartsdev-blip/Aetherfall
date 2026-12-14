package dev.aetherfall.mana.mixin;

import io.redspace.ironsspellbooks.effect.GluttonyEffect;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** This listener only awards eat-to-mana; cancelling it leaves the food and effect intact. */
@Mixin(value = GluttonyEffect.class, remap = false)
public abstract class GluttonyEffectMixin {
    @Inject(method = "finishEating", at = @At("HEAD"), cancellable = true, remap = false)
    private static void aetherfallMana$noSeparateFoodRecovery(LivingEntityUseItemEvent.Finish event,
                                                              CallbackInfo ci) {
        if (event.getEntity() instanceof ServerPlayer) ci.cancel();
    }
}
