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
@Mixin(targets = "io.redspace.ironsspellbooks.spells.ender.ArcaneShackleSpell", remap = false)
public abstract class ArcaneShackleSpellScalarMixin {
    @WrapMethod(method = "onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V", remap = false)
    private void arcanum$guardEffect(Level world, int level, LivingEntity caster, CastSource source, MagicData magic, Operation<Void> original) {
        NativeTuningGuards.runEffect("irons_spellbooks:arcane_shackle", world, level, caster, source, magic, () -> { original.call(world, level, caster, source, magic); });
    }

    @Inject(method = "getChainHealth(ILnet/minecraft/world/entity/LivingEntity;)F", at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$chain_health(int level, LivingEntity caster, CallbackInfoReturnable<Float> result) {
        float original = result.getReturnValue();
        result.setReturnValue(NativeScalarMath.floating(original, NativeTuningContext.multiplier("irons_spellbooks:arcane_shackle", "chain_health", caster)));
    }

    @Inject(method = "getChainDuration(ILnet/minecraft/world/entity/LivingEntity;)I", at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$chain_duration(int level, LivingEntity caster, CallbackInfoReturnable<Integer> result) {
        int original = result.getReturnValue();
        result.setReturnValue(NativeScalarMath.integer(original, NativeTuningContext.multiplier("irons_spellbooks:arcane_shackle", "chain_duration", caster), 72000, 0));
    }

    @Inject(method = "getLashRadius(ILnet/minecraft/world/entity/LivingEntity;)F", at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$leash_radius(int level, LivingEntity caster, CallbackInfoReturnable<Float> result) {
        float original = result.getReturnValue();
        result.setReturnValue(NativeScalarMath.floating(original, NativeTuningContext.multiplier("irons_spellbooks:arcane_shackle", "leash_radius", caster)));
    }

}
