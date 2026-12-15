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
@Mixin(targets = "io.redspace.ironsspellbooks.spells.holy.CleanseSpell", remap = false)
public abstract class CleanseSpellScalarMixin {
    @WrapMethod(method = "onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V", remap = false)
    private void arcanum$guardEffect(Level world, int level, LivingEntity caster, CastSource source, MagicData magic, Operation<Void> original) {
        NativeTuningGuards.runEffect("irons_spellbooks:cleanse", world, level, caster, source, magic, () -> { original.call(world, level, caster, source, magic); });
    }

    @WrapOperation(method = "onCast", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/AABB;ofSize(Lnet/minecraft/world/phys/Vec3;DDD)Lnet/minecraft/world/phys/AABB;"), remap = false)
    private AABB arcanum$cleanse_radius(Vec3 center, double x, double y, double z, Operation<AABB> original, @Local(argsOnly = true) LivingEntity caster) {
        double scale = NativeTuningContext.multiplier("irons_spellbooks:cleanse", "cleanse_radius", caster);
        return original.call(center, NativeScalarMath.decimal(x, scale), NativeScalarMath.decimal(y, scale), NativeScalarMath.decimal(z, scale));
    }

    @ModifyArg(method = "checkPreCastConditions", at = @At(value = "INVOKE", target = "Lio/redspace/ironsspellbooks/entity/spells/target_area/TargetedAreaEntity;createTargetAreaEntity(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/phys/Vec3;FILnet/minecraft/world/entity/Entity;)Lio/redspace/ironsspellbooks/entity/spells/target_area/TargetedAreaEntity;"), index = 2, remap = false)
    private float arcanum$previewRadius(float original, @Local(argsOnly = true) LivingEntity caster) {
        return NativeScalarMath.floating(original, NativeTuningContext.multiplier("irons_spellbooks:cleanse", "cleanse_radius", caster));
    }

}
