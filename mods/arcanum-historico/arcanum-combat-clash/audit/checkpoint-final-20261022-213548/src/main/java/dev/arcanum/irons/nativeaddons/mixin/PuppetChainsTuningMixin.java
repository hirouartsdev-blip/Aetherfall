package dev.arcanum.irons.nativeaddons.mixin;

import dev.arcanum.irons.nativeaddons.NativeAddonTuning;
import dev.arcanum.irons.nativetuning.NativeTuningGuards;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional addon; only primitive values and base-game caster types cross this adapter. */
@Pseudo
@Mixin(targets = "com.ironsable.core.ChainRules", remap = false)
public abstract class PuppetChainsTuningMixin {

    @Inject(method = {"holdTicks(I)I"}, at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private static void arcanum$hold_duration(int spellLevel, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(NativeAddonTuning.ticks(cir.getReturnValueI(), "ironsable:puppet_chains", "hold_duration", null));
    }
}
