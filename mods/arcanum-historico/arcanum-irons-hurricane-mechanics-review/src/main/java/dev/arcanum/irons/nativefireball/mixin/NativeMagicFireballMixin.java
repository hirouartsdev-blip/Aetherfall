package dev.arcanum.irons.nativefireball.mixin;

import dev.arcanum.irons.nativefireball.NativeFireballData;
import dev.arcanum.irons.nativefireball.NativeFireballTuningCarrier;
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MagicFireball.class, remap = false)
public abstract class NativeMagicFireballMixin extends AbstractMagicProjectile implements NativeFireballTuningCarrier {
    @Unique private double arcanum$travelledDistance;

    static {
        // Mixin merges this initializer into MagicFireball, before any Entity constructor.
        NativeFireballData.bootstrap();
    }

    protected NativeMagicFireballMixin(EntityType<? extends Projectile> type, Level level) {
        super(type, level);
    }

    @Override public boolean arcanum$isTunedFireball() {
        return getEntityData().get(NativeFireballData.TUNED);
    }
    @Override public float arcanum$getSizeMultiplier() {
        return arcanum$isTunedFireball() ? getEntityData().get(NativeFireballData.SIZE) : 1.0F;
    }
    @Override public float arcanum$getSpeedMultiplier() {
        return arcanum$isTunedFireball() ? getEntityData().get(NativeFireballData.SPEED) : 1.0F;
    }
    @Override public float arcanum$getRangeMultiplier() {
        return arcanum$isTunedFireball() ? getEntityData().get(NativeFireballData.RANGE) : 1.0F;
    }
    @Override public void arcanum$configureTuning(float size, float speed, float range) {
        var tuning = NativeFireballData.validate(size, speed, range);
        if (arcanum$isTunedFireball()) {
            if (Float.compare(arcanum$getSizeMultiplier(), (float) tuning.size()) == 0
                    && Float.compare(arcanum$getSpeedMultiplier(), (float) tuning.speed()) == 0
                    && Float.compare(arcanum$getRangeMultiplier(), (float) tuning.range()) == 0) return;
            throw new IllegalStateException("A native Fireball snapshot cannot change after configuration");
        }
        getEntityData().set(NativeFireballData.SIZE, (float) tuning.size());
        getEntityData().set(NativeFireballData.SPEED, (float) tuning.speed());
        getEntityData().set(NativeFireballData.RANGE, (float) tuning.range());
        arcanum$travelledDistance = 0;
        getEntityData().set(NativeFireballData.TUNED, true);
        refreshDimensions();
    }
    @Override public double arcanum$getTravelledDistance() { return arcanum$travelledDistance; }
    @Override public void arcanum$addTravelledDistance(double distance) {
        if (arcanum$isTunedFireball() && Double.isFinite(distance) && distance >= 0) {
            arcanum$travelledDistance = Math.min(NativeFireballData.maximumRange(this), arcanum$travelledDistance + distance);
        }
    }

    @Inject(method = "getSpeed", at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$tunedSpeed(CallbackInfoReturnable<Float> result) {
        if (arcanum$isTunedFireball()) result.setReturnValue(result.getReturnValue() * arcanum$getSpeedMultiplier());
    }

    // These methods belong to Entity, not MagicFireball. Add ordinary overrides instead of
    // injecting into nonexistent declared native methods.
    @Override public EntityDimensions getDimensions(Pose pose) {
        EntityDimensions original = super.getDimensions(pose);
        return arcanum$isTunedFireball() ? original.scale(arcanum$getSizeMultiplier()) : original;
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == NativeFireballData.TUNED || key == NativeFireballData.SIZE) refreshDimensions();
    }
}
