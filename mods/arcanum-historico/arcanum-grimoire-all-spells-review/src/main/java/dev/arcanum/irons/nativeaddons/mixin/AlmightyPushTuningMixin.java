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
@Mixin(targets = "net.raptorzizi.wind_spellbooks.spells.wind.AlmightyPushSpell", remap = false)
public abstract class AlmightyPushTuningMixin {

    @Inject(method = {"getRange(ILnet/minecraft/world/entity/LivingEntity;)F"}, at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private void arcanum$field_radius(int spellLevel, LivingEntity caster, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(NativeAddonTuning.scale(cir.getReturnValueF(), "wind_spellbooks:almighty_push", "field_radius", caster));
    }

    @Inject(method = {"getStrength(ILnet/minecraft/world/entity/LivingEntity;)F"}, at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private void arcanum$push_strength(int spellLevel, LivingEntity caster, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(NativeAddonTuning.scale(cir.getReturnValueF(), "wind_spellbooks:almighty_push", "push_strength", caster));
    }

    @Inject(method = {"getDuration(I)I"}, at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private void arcanum$field_duration(int spellLevel, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(NativeAddonTuning.ticks(cir.getReturnValueI(), "wind_spellbooks:almighty_push", "field_duration", null));
    }

    @WrapMethod(method = "onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V", remap = false)
    private void arcanum$guardEffect(Level world, int level, LivingEntity caster, CastSource source, MagicData magic, Operation<Void> original) {
        NativeTuningGuards.runEffect("wind_spellbooks:almighty_push", world, level, caster, source, magic,
                () -> original.call(world, level, caster, source, magic));
    }
}
