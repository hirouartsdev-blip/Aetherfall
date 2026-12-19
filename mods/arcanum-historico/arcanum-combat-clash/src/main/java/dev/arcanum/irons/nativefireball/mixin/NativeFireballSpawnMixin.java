package dev.arcanum.irons.nativefireball.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.nativefireball.NativeFireballBridge;
import dev.arcanum.irons.nativefireball.NativeFireballPayment;
import dev.arcanum.irons.nativefireball.NativeFireballTuningCarrier;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import io.redspace.ironsspellbooks.spells.fire.FireballSpell;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Configure the actual native local before size-dependent placement and shoot; RGB owns addFreshEntity. */
@Mixin(FireballSpell.class)
public abstract class NativeFireballSpawnMixin {
    @Inject(method = "onCast", at = @At("HEAD"), cancellable = true, remap = false)
    private void arcanum$paidBookOnly(Level world, int level, LivingEntity caster, CastSource source,
                                      MagicData magic, CallbackInfo callback) {
        if (caster instanceof ServerPlayer player && NativeFireballBridge.prepared(player) != null) {
            var payment = NativeFireballPayment.current(player);
            if (NativeFireballBridge.effectFor(caster) == null || payment == null || !payment.claimEffect(level, source))
                callback.cancel();
        }
    }

    @WrapOperation(method = "onCast", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"), remap = false)
    private boolean arcanum$spawnMustSucceed(Level world, Entity entity, Operation<Boolean> original) {
        boolean spawned = original.call(world, entity);
        if (!spawned && entity instanceof MagicFireball fireball
                && fireball.getOwner() instanceof ServerPlayer player && NativeFireballBridge.effectFor(player) != null)
            NativeFireballPayment.reject();
        return spawned;
    }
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
