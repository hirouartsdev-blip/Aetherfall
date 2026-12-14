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
@Mixin(targets = "net.raptorzizi.wind_spellbooks.spells.wind.IronSlashSpell", remap = false)
public abstract class IronSlashTuningMixin {

    @Inject(method = {"getDistance(ILnet/minecraft/world/entity/LivingEntity;)F"}, at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private void arcanum$dash_distance(int spellLevel, LivingEntity caster, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(NativeAddonTuning.scale(cir.getReturnValueF(), "wind_spellbooks:iron_slash", "dash_distance", caster));
    }

    @Inject(method = {"getDamage(ILnet/minecraft/world/entity/LivingEntity;)F"}, at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private void arcanum$damage(int spellLevel, LivingEntity caster, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(NativeAddonTuning.scale(cir.getReturnValueF(), "wind_spellbooks:iron_slash", "damage", caster));
    }

    @WrapMethod(method = "onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V", remap = false)
    private void arcanum$guardEffect(Level world, int level, LivingEntity caster, CastSource source, MagicData magic, Operation<Void> original) {
        NativeTuningGuards.runEffect("wind_spellbooks:iron_slash", world, level, caster, source, magic,
                () -> original.call(world, level, caster, source, magic));
    }

    @WrapMethod(method = "onServerCastTick(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V", remap = false)
    private void arcanum$guardTick(Level world, int level, LivingEntity caster, MagicData magic, Operation<Void> original) {
        NativeTuningGuards.runTick("wind_spellbooks:iron_slash", world, level, caster, magic,
                () -> original.call(world, level, caster, magic));
    }
}
