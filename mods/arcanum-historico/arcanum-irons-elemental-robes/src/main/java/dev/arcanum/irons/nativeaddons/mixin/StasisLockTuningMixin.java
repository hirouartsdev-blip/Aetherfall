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
@Mixin(targets = "com.ironsable.spells.StasisLockSpell", remap = false)
public abstract class StasisLockTuningMixin {

    @ModifyConstant(method = {"onServerCastTick(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"},
            constant = {@Constant(doubleValue = 40.0d), @Constant(doubleValue = 15.0d)}, require = 2, expect = 2, remap = false)
    private double arcanum$target_range(double nativeValue) {
        return NativeAddonTuning.scale(nativeValue, "ironsable:stasis_lock", "target_range");
    }

    @ModifyConstant(method = {"onServerCastTick(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"},
            constant = {@Constant(doubleValue = 0.5d, ordinal = 0)}, require = 1, expect = 1, remap = false)
    private double arcanum$linear_drag(double nativeValue) {
        return NativeAddonTuning.scale(nativeValue, "ironsable:stasis_lock", "linear_drag");
    }

    @ModifyConstant(method = {"onServerCastTick(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"},
            constant = {@Constant(doubleValue = 0.4d)}, require = 1, expect = 1, remap = false)
    private double arcanum$angular_drag(double nativeValue) {
        return NativeAddonTuning.scale(nativeValue, "ironsable:stasis_lock", "angular_drag");
    }

    @WrapMethod(method = "onServerCastTick(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V", remap = false)
    private void arcanum$guardTick(Level world, int level, LivingEntity caster, MagicData magic, Operation<Void> original) {
        NativeTuningGuards.runTick("ironsable:stasis_lock", world, level, caster, magic,
                () -> original.call(world, level, caster, magic));
    }
}
