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
@Mixin(targets = "com.ironsable.spells.DownburstSpell", remap = false)
public abstract class DownburstTuningMixin {

    @ModifyConstant(method = {"aimPoint(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;I)Lnet/minecraft/world/phys/Vec3;"},
            constant = {@Constant(doubleValue = 35.0d), @Constant(doubleValue = 25.0d)}, require = 2, expect = 2, remap = false)
    private double arcanum$target_range(double nativeValue) {
        return NativeAddonTuning.scale(nativeValue, "ironsable:downburst", "target_range");
    }

    @Inject(method = {"radiusFor(I)D"}, at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private void arcanum$field_radius(int spellLevel, CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(NativeAddonTuning.scale(cir.getReturnValueD(), "ironsable:downburst", "field_radius"));
    }

    @Inject(method = {"columnHeightFor(I)D"}, at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private void arcanum$column_height(int spellLevel, CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(NativeAddonTuning.scale(cir.getReturnValueD(), "ironsable:downburst", "column_height"));
    }

    @ModifyConstant(method = {"onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"},
            constant = {@Constant(doubleValue = 1.8d), @Constant(doubleValue = 0.4d)}, require = 2, expect = 2, remap = false)
    private double arcanum$slam_strength(double nativeValue) {
        return NativeAddonTuning.scale(nativeValue, "ironsable:downburst", "slam_strength");
    }

    @WrapMethod(method = "onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V", remap = false)
    private void arcanum$guardEffect(Level world, int level, LivingEntity caster, CastSource source, MagicData magic, Operation<Void> original) {
        NativeTuningGuards.runEffect("ironsable:downburst", world, level, caster, source, magic,
                () -> original.call(world, level, caster, source, magic));
    }

    @WrapMethod(method = "onServerCastTick(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V", remap = false)
    private void arcanum$guardTick(Level world, int level, LivingEntity caster, MagicData magic, Operation<Void> original) {
        NativeTuningGuards.runTick("ironsable:downburst", world, level, caster, magic,
                () -> original.call(world, level, caster, magic));
    }
}
