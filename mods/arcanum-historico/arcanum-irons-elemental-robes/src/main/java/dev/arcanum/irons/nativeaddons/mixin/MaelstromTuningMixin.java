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
@Mixin(targets = "com.ironsable.spells.MaelstromSpell", remap = false)
public abstract class MaelstromTuningMixin {

    @ModifyConstant(method = {"onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"},
            constant = {@Constant(doubleValue = 14.0d), @Constant(doubleValue = 4.0d)}, require = 2, expect = 2, remap = false)
    private double arcanum$pull_range(double nativeValue) {
        return NativeAddonTuning.scale(nativeValue, "ironsable:maelstrom", "pull_range");
    }

    @ModifyConstant(method = {"suckCreatures(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;DI)V"},
            constant = {@Constant(doubleValue = 0.55d), @Constant(doubleValue = 0.12d)}, require = 2, expect = 2, remap = false)
    private double arcanum$entity_pull(double nativeValue) {
        return NativeAddonTuning.scale(nativeValue, "ironsable:maelstrom", "entity_pull");
    }

    @ModifyConstant(method = {"suckStructures(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;DI)V"},
            constant = {@Constant(doubleValue = 0.3d), @Constant(doubleValue = 0.1d)}, require = 2, expect = 2, remap = false)
    private double arcanum$ship_pull(double nativeValue) {
        return NativeAddonTuning.scale(nativeValue, "ironsable:maelstrom", "ship_pull");
    }

    @WrapMethod(method = "onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V", remap = false)
    private void arcanum$guardEffect(Level world, int level, LivingEntity caster, CastSource source, MagicData magic, Operation<Void> original) {
        NativeTuningGuards.runEffect("ironsable:maelstrom", world, level, caster, source, magic,
                () -> original.call(world, level, caster, source, magic));
    }
}
