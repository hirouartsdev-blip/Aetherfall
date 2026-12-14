package dev.arcanum.irons.nativetuning.mixin;

import dev.arcanum.irons.nativetuning.NativeRecastTuningCarrier;
import dev.arcanum.irons.nativetuning.NativeRecastTuningData;
import dev.arcanum.irons.tuning.TuningCastSnapshot;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ICastDataSerializable;
import io.redspace.ironsspellbooks.capabilities.magic.RecastInstance;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Iron's retains its own counters/cast data; this capsule survives native player NBT save/load. */
@Mixin(value = RecastInstance.class, remap = false)
public abstract class NativeRecastPersistenceMixin implements NativeRecastTuningCarrier {
    @Unique private CompoundTag arcanum$savedRecastTuning;
    @Unique private TuningCastSnapshot arcanum$recastSnapshot;

    @Override public TuningCastSnapshot arcanum$getRecastTuningSnapshot() { return arcanum$recastSnapshot; }

    @Override public boolean arcanum$tryCaptureRecastTuningSnapshot(TuningCastSnapshot snapshot) {
        if (snapshot == null || arcanum$savedRecastTuning != null) return false;
        arcanum$recastSnapshot = snapshot;
        arcanum$savedRecastTuning = NativeRecastTuningData.encode(snapshot);
        return true;
    }

    @Inject(method = "<init>(Ljava/lang/String;IIILio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/spells/ICastDataSerializable;)V",
            at = @At("RETURN"))
    private void arcanum$captureCreated(String id, int level, int recasts, int duration, CastSource source,
                                        ICastDataSerializable data, CallbackInfo callback) {
        NativeRecastTuningData.captureAtCreation((RecastInstance) (Object) this);
    }

    @Inject(method = "serializeNBT(Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/nbt/CompoundTag;",
            at = @At("RETURN"))
    private void arcanum$save(HolderLookup.Provider lookup, CallbackInfoReturnable<CompoundTag> result) {
        if (arcanum$savedRecastTuning != null) result.getReturnValue().put(NativeRecastTuningData.NBT_KEY,
                arcanum$savedRecastTuning.copy());
    }

    @Inject(method = "deserializeNBT(Lnet/minecraft/core/HolderLookup$Provider;Lnet/minecraft/nbt/CompoundTag;)V",
            at = @At("RETURN"))
    private void arcanum$load(HolderLookup.Provider lookup, CompoundTag tag, CallbackInfo callback) {
        arcanum$savedRecastTuning = tag.contains(NativeRecastTuningData.NBT_KEY, Tag.TAG_COMPOUND)
                ? tag.getCompound(NativeRecastTuningData.NBT_KEY).copy() : null;
        arcanum$recastSnapshot = NativeRecastTuningData.decode(arcanum$savedRecastTuning);
    }

    /** The existing client protocol stays native; it cannot introduce an authoritative snapshot. */
    @Inject(method = "readFromBuffer", at = @At("HEAD"))
    private void arcanum$nativeClientRead(FriendlyByteBuf buffer, CallbackInfo callback) {
        arcanum$savedRecastTuning = null;
        arcanum$recastSnapshot = null;
    }
}
