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
@Mixin(targets = "com.ironsable.spells.TempestsGraspSpell", remap = false)
public abstract class TempestsGraspTuningMixin {

    @ModifyConstant(method = {"onServerCastTick(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"},
            constant = {@Constant(doubleValue = 96.0d), @Constant(doubleValue = 42.0d)}, require = 2, expect = 2, remap = false)
    private double arcanum$grab_range(double nativeValue) {
        return NativeAddonTuning.scale(nativeValue, "ironsable:tempests_grasp", "grab_range");
    }

    @ModifyConstant(method = {"haul(Lnet/minecraft/server/level/ServerLevel;Lcom/ironsable/core/PhysicsMagic$RayHit;Lnet/minecraft/world/phys/Vec3;I)V", "haulPrey(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/Vec3;I)V", "suckBystanders(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/Vec3;DI)V"},
            constant = {@Constant(doubleValue = 0.09d), @Constant(doubleValue = 0.05d)}, require = 6, expect = 6, remap = false)
    private double arcanum$pull_strength(double nativeValue) {
        return NativeAddonTuning.scale(nativeValue, "ironsable:tempests_grasp", "pull_strength");
    }

    @WrapMethod(method = "onServerCastTick(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V", remap = false)
    private void arcanum$guardTick(Level world, int level, LivingEntity caster, MagicData magic, Operation<Void> original) {
        NativeTuningGuards.runTick("ironsable:tempests_grasp", world, level, caster, magic,
                () -> original.call(world, level, caster, magic));
    }
}
