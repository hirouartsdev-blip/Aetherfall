package dev.arcanum.irons.nativeportal.mixin;

import dev.arcanum.irons.nativeportal.PortalSizeCarrier;
import dev.arcanum.irons.nativeportal.PortalSizeData;
import dev.arcanum.irons.nativeportal.PortalTuning;
import io.redspace.ironsspellbooks.entity.spells.portal.PortalData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Persists the first opening's size in Iron's own recast/portal manager save data. */
@Mixin(value = PortalData.class, remap = false)
public abstract class PortalPairDataMixin implements PortalSizeCarrier {
    @Unique private boolean arcanum$tunedPortal;
    @Unique private float arcanum$portalSize = 1.0F;
    @Override public boolean arcanum$isTunedPortal() { return arcanum$tunedPortal; }
    @Override public float arcanum$getPortalSize() { return arcanum$tunedPortal ? arcanum$portalSize : 1.0F; }
    @Override public void arcanum$configurePortalSize(float size) {
        float validated = (float) PortalTuning.fromFloat(size).size();
        if (arcanum$tunedPortal && arcanum$portalSize != validated)
            throw new IllegalStateException("A portal pair's opening size is frozen at its first placement");
        arcanum$portalSize = validated;
        arcanum$tunedPortal = true;
    }
    @Inject(method = "serializeNBT(Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/nbt/CompoundTag;",
            at = @At("RETURN"), remap = false)
    private void arcanum$savePair(HolderLookup.Provider provider, CallbackInfoReturnable<CompoundTag> result) {
        PortalSizeData.write(result.getReturnValue(), this);
    }
    @Inject(method = "deserializeNBT(Lnet/minecraft/core/HolderLookup$Provider;Lnet/minecraft/nbt/CompoundTag;)V",
            at = @At("TAIL"), remap = false)
    private void arcanum$loadPair(HolderLookup.Provider provider, CompoundTag tag, CallbackInfo callback) {
        PortalSizeData.read(tag, this);
    }
}
