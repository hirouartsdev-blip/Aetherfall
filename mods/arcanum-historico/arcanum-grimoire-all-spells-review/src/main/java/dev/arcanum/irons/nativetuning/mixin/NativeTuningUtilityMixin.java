package dev.arcanum.irons.nativetuning.mixin;

import dev.arcanum.irons.nativetuning.NativeTuningContext;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Meaningful timing controls for binary utility spells; no arbitrary power/size field. */
@Mixin(value = AbstractSpell.class, remap = false)
public abstract class NativeTuningUtilityMixin {
    @Inject(method = "getEffectiveCastTime", at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$time(int level, LivingEntity caster, CallbackInfoReturnable<Integer> callback) {
        String id = ((AbstractSpell) (Object) this).getSpellId();
        double factor = NativeTuningContext.multiplier(id, "cast_time", caster);
        if (factor != 1.0) callback.setReturnValue(Math.max(1, (int) Math.round(callback.getReturnValue() * factor)));
    }
    @Inject(method = "getSpellCooldown", at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$cooldown(CallbackInfoReturnable<Integer> callback) {
        String id = ((AbstractSpell) (Object) this).getSpellId();
        double factor = NativeTuningContext.multiplier(id, "cooldown", null);
        if (factor != 1.0) callback.setReturnValue(Math.max(0, (int) Math.round(callback.getReturnValue() * factor)));
    }
}
