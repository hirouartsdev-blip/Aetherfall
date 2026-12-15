package dev.arcanum.irons.nativescalars.mixin;
import dev.arcanum.irons.nativescalars.NativeScalarMath;
import dev.arcanum.irons.nativetuning.NativeTuningContext;
import dev.arcanum.irons.nativetuning.NativeTuningGuards;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.world.level.Level;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
/** Audited against native 3.16.3 server bytecode; untouched outside its frozen book context. */
@Mixin(targets = "io.redspace.ironsspellbooks.spells.ender.SummonSwordsSpell", remap = false)
public abstract class SummonSwordsSpellScalarMixin {
    @WrapMethod(method = "onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V", remap = false)
    private void arcanum$guardEffect(Level world, int level, LivingEntity caster, CastSource source, MagicData magic, Operation<Void> original) {
        NativeTuningGuards.runEffect("irons_spellbooks:summon_swords", world, level, caster, source, magic, () -> { original.call(world, level, caster, source, magic); });
    }

    @Inject(method = "getHealthBonus(ILnet/minecraft/world/entity/LivingEntity;)D", at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$health_bonus(int level, LivingEntity caster, CallbackInfoReturnable<Double> result) {
        double original = result.getReturnValue();
        result.setReturnValue(NativeScalarMath.decimal(original, NativeTuningContext.multiplier("irons_spellbooks:summon_swords", "health_bonus", caster)));
    }

    @Inject(method = "getDamageBonus(ILnet/minecraft/world/entity/LivingEntity;)D", at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$damage_bonus(int level, LivingEntity caster, CallbackInfoReturnable<Double> result) {
        double original = result.getReturnValue();
        result.setReturnValue(NativeScalarMath.decimal(original, NativeTuningContext.multiplier("irons_spellbooks:summon_swords", "damage_bonus", caster)));
    }

}
