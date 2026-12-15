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
@Mixin(targets = "io.redspace.ironsspellbooks.spells.nature.PoisonArrowSpell", remap = false)
public abstract class PoisonArrowSpellScalarMixin {
    @WrapMethod(method = "onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V", remap = false)
    private void arcanum$guardEffect(Level world, int level, LivingEntity caster, CastSource source, MagicData magic, Operation<Void> original) {
        NativeTuningGuards.runEffect("irons_spellbooks:poison_arrow", world, level, caster, source, magic, () -> { original.call(world, level, caster, source, magic); });
    }

    @Inject(method = "getArrowDamage(ILnet/minecraft/world/entity/LivingEntity;)F", at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$arrow_damage(int level, LivingEntity caster, CallbackInfoReturnable<Float> result) {
        float original = result.getReturnValue();
        result.setReturnValue(NativeScalarMath.floating(original, NativeTuningContext.multiplier("irons_spellbooks:poison_arrow", "arrow_damage", caster)));
    }

    @Inject(method = "getAOEDamage(ILnet/minecraft/world/entity/LivingEntity;)F", at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$poison_damage(int level, LivingEntity caster, CallbackInfoReturnable<Float> result) {
        float original = result.getReturnValue();
        result.setReturnValue(NativeScalarMath.floating(original, NativeTuningContext.multiplier("irons_spellbooks:poison_arrow", "poison_damage", caster)));
    }

}
