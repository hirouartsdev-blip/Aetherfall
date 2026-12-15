package dev.arcanum.irons.mixin.manacolor;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.nbt.Tag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/** Adds optional spawn/reload data; non-carrier Iron projectiles retain their existing behavior. */
@Mixin(value = AbstractMagicProjectile.class, remap = false)
public abstract class AbstractMagicProjectileManaColorMixin {
    @Inject(method = "writeSpawnData", at = @At("TAIL"), remap = false)
    private void arcanum$writeManaCastColor(RegistryFriendlyByteBuf buffer, CallbackInfo ci) {
        if (!(this instanceof ManaCastColorCarrier carrier)) return;
        ManaCastColor color = carrier.arcanum$getManaCastColor().orElse(null);
        buffer.writeBoolean(color != null);
        if (color != null) {
            buffer.writeUUID(color.casterId());
            buffer.writeInt(color.rgb());
        }
    }

    @Inject(method = "readSpawnData", at = @At("TAIL"), remap = false)
    private void arcanum$readManaCastColor(RegistryFriendlyByteBuf buffer, CallbackInfo ci) {
        if (!(this instanceof ManaCastColorCarrier carrier)) return;
        if (!buffer.readBoolean()) {
            carrier.arcanum$setManaCastColor(null);
            return;
        }
        UUID owner = buffer.readUUID();
        int rgb = buffer.readInt();
        try {
            carrier.arcanum$setManaCastColor(new ManaCastColor(owner, rgb));
        } catch (IllegalArgumentException ignored) {
            carrier.arcanum$setManaCastColor(null);
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"), remap = false)
    private void arcanum$saveManaCastColor(CompoundTag tag, CallbackInfo ci) {
        if (!(this instanceof ManaCastColorCarrier carrier)) return;
        carrier.arcanum$getManaCastColor().ifPresent(color -> {
            CompoundTag snapshot = new CompoundTag();
            snapshot.putUUID("owner", color.casterId());
            snapshot.putInt("rgb", color.rgb());
            tag.put("ArcanumManaCastColor", snapshot);
        });
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"), remap = false)
    private void arcanum$loadManaCastColor(CompoundTag tag, CallbackInfo ci) {
        if (!(this instanceof ManaCastColorCarrier carrier)) return;
        if (!tag.contains("ArcanumManaCastColor", Tag.TAG_COMPOUND)) {
            carrier.arcanum$setManaCastColor(null);
            return;
        }
        CompoundTag snapshot = tag.getCompound("ArcanumManaCastColor");
        if (!snapshot.hasUUID("owner") || !snapshot.contains("rgb", Tag.TAG_INT)) {
            carrier.arcanum$setManaCastColor(null);
            return;
        }
        try {
            carrier.arcanum$setManaCastColor(new ManaCastColor(snapshot.getUUID("owner"), snapshot.getInt("rgb")));
        } catch (IllegalArgumentException ignored) {
            carrier.arcanum$setManaCastColor(null);
        }
    }

}
