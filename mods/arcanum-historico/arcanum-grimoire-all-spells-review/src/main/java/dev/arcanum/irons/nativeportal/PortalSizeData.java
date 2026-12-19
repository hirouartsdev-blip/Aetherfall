package dev.arcanum.irons.nativeportal;

import io.redspace.ironsspellbooks.entity.spells.portal.PortalEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;

public final class PortalSizeData {
    public static final String NBT_KEY = "arcanum:portal_size";
    public static final EntityDataAccessor<Boolean> TUNED =
            SynchedEntityData.defineId(PortalEntity.class, EntityDataSerializers.BOOLEAN);
    public static final EntityDataAccessor<Float> SIZE =
            SynchedEntityData.defineId(PortalEntity.class, EntityDataSerializers.FLOAT);

    /** The native entity initializer calls this before its data builder is constructed. */
    public static void bootstrap() { }
    public static void define(SynchedEntityData.Builder builder) {
        builder.define(TUNED, false);
        builder.define(SIZE, 1.0F);
    }
    public static void write(CompoundTag tag, PortalSizeCarrier carrier) {
        if (!carrier.arcanum$isTunedPortal()) return;
        CompoundTag data = new CompoundTag();
        data.putInt("schema", 1);
        data.putFloat("size", carrier.arcanum$getPortalSize());
        tag.put(NBT_KEY, data);
    }
    public static void read(CompoundTag tag, PortalSizeCarrier carrier) {
        if (!tag.contains(NBT_KEY, Tag.TAG_COMPOUND)) return;
        CompoundTag data = tag.getCompound(NBT_KEY);
        if (data.getInt("schema") != 1 || !data.contains("size", Tag.TAG_FLOAT)) return;
        try { carrier.arcanum$configurePortalSize((float) PortalTuning.fromFloat(data.getFloat("size")).size()); }
        catch (IllegalArgumentException invalidSavedValue) { /* Preserve native dimensions for malformed old data. */ }
    }
    private PortalSizeData() { }
}
