package dev.arcanum.irons.nativefireball.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.nativefireball.NativeFireballBridge;
import dev.arcanum.irons.nativefireball.NativeFireballTuningCarrier;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import io.redspace.ironsspellbooks.spells.fire.FireballSpell;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Configure the actual native local before size-dependent placement and shoot; RGB owns addFreshEntity. */
@Mixin(FireballSpell.class)
public abstract class NativeFireballSpawnMixin {
    @ModifyVariable(method = "onCast", at = @At("STORE"), ordinal = 0, remap = false)
    private MagicFireball arcanum$captureBook(MagicFireball projectile, Level world, int level, LivingEntity caster,
                                              CastSource source, MagicData magic) {
        var snapshot = source == CastSource.SPELLBOOK ? NativeFireballBridge.effectFor(caster) : null;
        if (!world.isClientSide && snapshot != null) {
            var values = snapshot.fireball();
            ((NativeFireballTuningCarrier) projectile).arcanum$configureTuning(
                    (float) values.size(), (float) values.speed(), (float) values.range());
        }
        return projectile;
    }

    @WrapOperation(method = "onCast", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/entity/spells/fireball/MagicFireball;setPos(Lnet/minecraft/world/phys/Vec3;)V"), remap = false)
    private void arcanum$shoulderOrigin(MagicFireball projectile, Vec3 nativePosition, Operation<Void> original) {
        boolean tuned = ((NativeFireballTuningCarrier) projectile).arcanum$isTunedFireball();
        original.call(projectile, tuned ? nativePosition.subtract(0, .35, 0) : nativePosition);
    }

    @WrapOperation(method = "onCast", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/entity/spells/fireball/MagicFireball;setExplosionRadius(F)V"), remap = false)
    private void arcanum$impactSize(MagicFireball projectile, float nativeRadius, Operation<Void> original) {
        var carrier = (NativeFireballTuningCarrier) projectile;
        original.call(projectile, carrier.arcanum$isTunedFireball()
                ? nativeRadius * carrier.arcanum$getSizeMultiplier() : nativeRadius);
    }
}
