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
@Mixin(targets = "com.ironsable.spells.GyroscopicSpinSpell", remap = false)
public abstract class GyroscopicSpinTuningMixin {

    @ModifyConstant(method = {"onServerCastTick(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"},
            constant = {@Constant(doubleValue = 20.0d), @Constant(doubleValue = 8.0d)}, require = 2, expect = 2, remap = false)
    private double arcanum$target_range(double nativeValue) {
        return NativeAddonTuning.scale(nativeValue, "ironsable:gyroscopic_spin", "target_range");
    }

    @ModifyConstant(method = {"spin(Lnet/minecraft/server/level/ServerLevel;Lcom/ironsable/core/PhysicsMagic$RayHit;Lnet/minecraft/world/phys/Vec3;I)V"},
            constant = {@Constant(doubleValue = 0.0004d), @Constant(doubleValue = 8e-05d)}, require = 2, expect = 2, remap = false)
    private double arcanum$spin_acceleration(double nativeValue) {
        return NativeAddonTuning.scale(nativeValue, "ironsable:gyroscopic_spin", "spin_acceleration");
    }

    @ModifyConstant(method = {"spin(Lnet/minecraft/server/level/ServerLevel;Lcom/ironsable/core/PhysicsMagic$RayHit;Lnet/minecraft/world/phys/Vec3;I)V"},
            constant = {@Constant(doubleValue = 0.25d), @Constant(doubleValue = 0.03d)}, require = 2, expect = 2, remap = false)
    private double arcanum$max_spin_speed(double nativeValue) {
        return NativeAddonTuning.scale(nativeValue, "ironsable:gyroscopic_spin", "max_spin_speed");
    }

    @WrapMethod(method = "onServerCastTick(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V", remap = false)
    private void arcanum$guardTick(Level world, int level, LivingEntity caster, MagicData magic, Operation<Void> original) {
        NativeTuningGuards.runTick("ironsable:gyroscopic_spin", world, level, caster, magic,
                () -> original.call(world, level, caster, magic));
    }
}
