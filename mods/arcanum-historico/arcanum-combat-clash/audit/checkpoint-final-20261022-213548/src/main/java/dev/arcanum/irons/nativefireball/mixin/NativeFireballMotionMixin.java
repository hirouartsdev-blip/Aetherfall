package dev.arcanum.irons.nativefireball.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.nativefireball.NativeFireballData;
import dev.arcanum.irons.nativefireball.NativeFireballTuningCarrier;
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Native code still owns homing, hits, effects and physics; these wrappers only bound tuned travel. */
@Mixin(value = AbstractMagicProjectile.class, remap = false)
public abstract class NativeFireballMotionMixin extends Projectile {
    protected NativeFireballMotionMixin(EntityType<? extends Projectile> type, Level level) { super(type, level); }

    @Inject(method = "defineSynchedData", at = @At("TAIL"), remap = false)
    private void arcanum$defineFireballFields(SynchedEntityData.Builder builder, CallbackInfo callback) {
        if ((Object) this instanceof MagicFireball) NativeFireballData.define(builder);
    }

    @Inject(method = "getHitDetectionInflation", at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$sizeHitMargin(CallbackInfoReturnable<Float> result) {
        NativeFireballTuningCarrier carrier = arcanum$tunedCarrier();
        if ((Object) this instanceof MagicFireball && carrier != null) {
            result.setReturnValue(result.getReturnValue() * carrier.arcanum$getSizeMultiplier());
        }
    }

    @ModifyConstant(method = "tick", constant = @Constant(intValue = 300), remap = false, require = 1)
    private int arcanum$tunedLifetime(int original) {
        NativeFireballTuningCarrier carrier = arcanum$tunedCarrier();
        return carrier == null ? original : NativeFireballData.lifetimeTicks(carrier);
    }

    @WrapMethod(method = "tick", remap = false)
    private void arcanum$boundedTick(Operation<Void> original) {
        NativeFireballTuningCarrier carrier = arcanum$tunedCarrier();
        if (carrier == null) { original.call(); return; }
        if (isRemoved()) return;
        if (NativeFireballData.remainingRange(carrier) <= 1.0e-7) { discard(); return; }
        original.call();
        if (!isRemoved() && NativeFireballData.remainingRange(carrier) <= 1.0e-7) discard();
    }

    @WrapMethod(method = "handleHitDetection", remap = false)
    private void arcanum$boundedHitDetection(Operation<Void> original) {
        NativeFireballTuningCarrier carrier = arcanum$tunedCarrier();
        if (carrier == null) { original.call(); return; }
        // Both native homing handlers have already run when tick calls this method.
        if (!isRemoved() && arcanum$clipMotion(carrier)) original.call();
    }

    @WrapMethod(method = "travel", remap = false)
    private void arcanum$measureTravel(Operation<Void> original) {
        NativeFireballTuningCarrier carrier = arcanum$tunedCarrier();
        if (carrier == null) { original.call(); return; }
        if (isRemoved() || !arcanum$clipMotion(carrier)) return;
        Vec3 before = position();
        original.call();
        carrier.arcanum$addTravelledDistance(before.distanceTo(position()));
        if (!isRemoved() && NativeFireballData.remainingRange(carrier) <= 1.0e-7) discard();
    }

    @WrapOperation(method = "handleHitDetection", at = @At(value = "INVOKE",
            target = "Lio/redspace/ironsspellbooks/entity/spells/AbstractMagicProjectile;onHit(Lnet/minecraft/world/phys/HitResult;)V"),
            remap = false, require = 1)
    private void arcanum$avoidRemovedSecondImpact(AbstractMagicProjectile projectile, HitResult hit, Operation<Void> original) {
        NativeFireballTuningCarrier carrier = arcanum$tunedCarrier();
        if (carrier == null || !projectile.isRemoved()) original.call(projectile, hit);
    }

    @Unique private NativeFireballTuningCarrier arcanum$tunedCarrier() {
        return (Object) this instanceof NativeFireballTuningCarrier carrier && carrier.arcanum$isTunedFireball()
                ? carrier : null;
    }

    @Unique private boolean arcanum$clipMotion(NativeFireballTuningCarrier carrier) {
        double remaining = NativeFireballData.remainingRange(carrier);
        Vec3 motion = getDeltaMovement();
        double distance = motion.length();
        if (remaining <= 1.0e-7 || !Double.isFinite(distance)) { discard(); return false; }
        if (distance > remaining) setDeltaMovement(motion.scale(remaining / distance));
        return true;
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"), remap = false)
    private void arcanum$saveSnapshot(CompoundTag tag, CallbackInfo callback) {
        NativeFireballTuningCarrier carrier = arcanum$tunedCarrier();
        if (carrier == null) return;
        CompoundTag snapshot = new CompoundTag();
        snapshot.putInt("Schema", NativeFireballData.NBT_SCHEMA);
        snapshot.putFloat("Size", carrier.arcanum$getSizeMultiplier());
        snapshot.putFloat("Speed", carrier.arcanum$getSpeedMultiplier());
        snapshot.putFloat("Range", carrier.arcanum$getRangeMultiplier());
        snapshot.putDouble("Travelled", carrier.arcanum$getTravelledDistance());
        tag.put(NativeFireballData.NBT_KEY, snapshot);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"), remap = false)
    private void arcanum$restoreSnapshot(CompoundTag tag, CallbackInfo callback) {
        if (!((Object) this instanceof MagicFireball)
                || !((Object) this instanceof NativeFireballTuningCarrier carrier)
                || !tag.contains(NativeFireballData.NBT_KEY, Tag.TAG_COMPOUND)) return;
        CompoundTag snapshot = tag.getCompound(NativeFireballData.NBT_KEY);
        if (snapshot.getInt("Schema") != NativeFireballData.NBT_SCHEMA) return;
        double travelled = snapshot.getDouble("Travelled");
        if (!Double.isFinite(travelled) || travelled < 0) return;
        try {
            carrier.arcanum$configureTuning(snapshot.getFloat("Size"), snapshot.getFloat("Speed"), snapshot.getFloat("Range"));
            double additional = travelled - carrier.arcanum$getTravelledDistance();
            if (additional > 0) carrier.arcanum$addTravelledDistance(additional);
        } catch (IllegalArgumentException | IllegalStateException invalidSavedSnapshot) {
            // Invalid old data does not alter the native projectile's original configuration.
        }
    }
}
