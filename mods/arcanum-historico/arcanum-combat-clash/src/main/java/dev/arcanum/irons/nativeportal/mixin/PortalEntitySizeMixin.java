package dev.arcanum.irons.nativeportal.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.nativeportal.PortalSizeCarrier;
import dev.arcanum.irons.nativeportal.PortalSizeData;
import dev.arcanum.irons.nativeportal.PortalTuning;
import io.redspace.ironsspellbooks.entity.spells.portal.PortalData;
import io.redspace.ironsspellbooks.entity.spells.portal.PortalEntity;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The same synchronized size controls visible opening, particle frame and teleport detection box. */
@Mixin(value = PortalEntity.class, remap = false)
public abstract class PortalEntitySizeMixin extends Entity implements PortalSizeCarrier {
    static { PortalSizeData.bootstrap(); }
    protected PortalEntitySizeMixin(EntityType<?> type, Level world) { super(type, world); }
    @Override public boolean arcanum$isTunedPortal() { return getEntityData().get(PortalSizeData.TUNED); }
    @Override public float arcanum$getPortalSize() {
        return arcanum$isTunedPortal() ? getEntityData().get(PortalSizeData.SIZE) : 1.0F;
    }
    @Override public void arcanum$configurePortalSize(float size) {
        float validated = (float) PortalTuning.fromFloat(size).size();
        if (arcanum$isTunedPortal() && arcanum$getPortalSize() != validated)
            throw new IllegalStateException("A portal entity's opening size cannot change after placement");
        getEntityData().set(PortalSizeData.SIZE, validated);
        getEntityData().set(PortalSizeData.TUNED, true);
        refreshDimensions();
    }
    @Override public EntityDimensions getDimensions(Pose pose) {
        EntityDimensions original = super.getDimensions(pose);
        return arcanum$isTunedPortal() ? original.scale(arcanum$getPortalSize()) : original;
    }
    @Inject(method = "defineSynchedData", at = @At("TAIL"), remap = false)
    private void arcanum$defineSize(SynchedEntityData.Builder builder, CallbackInfo callback) { PortalSizeData.define(builder); }
    @Inject(method = "<init>(Lnet/minecraft/world/level/Level;Lio/redspace/ironsspellbooks/entity/spells/portal/PortalData;)V",
            at = @At("RETURN"), remap = false)
    private void arcanum$inheritPairSize(Level world, PortalData pairData, CallbackInfo callback) {
        var pair = (PortalSizeCarrier) pairData;
        if (!pairData.isBlock && pair.arcanum$isTunedPortal()) arcanum$configurePortalSize(pair.arcanum$getPortalSize());
    }
    @Inject(method = "onSyncedDataUpdated", at = @At("RETURN"), remap = false)
    private void arcanum$syncDimensions(EntityDataAccessor<?> key, CallbackInfo callback) {
        if (key == PortalSizeData.SIZE || key == PortalSizeData.TUNED) refreshDimensions();
    }
    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"), remap = false)
    private void arcanum$saveSize(CompoundTag tag, CallbackInfo callback) { PortalSizeData.write(tag, this); }
    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"), remap = false)
    private void arcanum$loadSize(CompoundTag tag, CallbackInfo callback) { PortalSizeData.read(tag, this); }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"), remap = false)
    private void arcanum$resizeFrame(Level world, ParticleOptions particle, double x, double y, double z,
                                      double width, double height, double rotation, Operation<Void> original) {
        float size = arcanum$getPortalSize();
        original.call(world, particle, x, y, z, width * size, height * size, rotation);
    }
}
