package dev.arcanum.irons.client.color;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import io.redspace.ironsspellbooks.registries.EntityRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import java.util.UUID;

/** Recolors only native Iron MAGIC_FIREBALL entities with their synchronized per-cast snapshot. */
public final class FireballManaTextureAdapter {
    public static ResourceLocation textureFor(Entity entity, ResourceLocation vanillaTexture) {
        if (!(entity instanceof MagicFireball fireball)
                || entity.getType() != EntityRegistry.MAGIC_FIREBALL.get()
                || !(entity instanceof ManaCastColorCarrier carrier)) return vanillaTexture;

        ManaCastColor castColor = carrier.arcanum$getManaCastColor().orElse(null);
        Entity owner = fireball.getOwner();
        UUID ownerId = castColor == null ? null : castColor.casterId();
        if (ownerId == null || (owner != null && !ownerId.equals(owner.getUUID()))) return vanillaTexture;

        Minecraft minecraft = Minecraft.getInstance();
        return FireballManaTextureCache.textureFor(
                minecraft.getTextureManager(),
                minecraft.getResourceManager(),
                entity.getUUID(),
                ownerId,
                castColor,
                vanillaTexture
        );
    }

    public static void releaseEntity(UUID entityId) {
        Minecraft minecraft = Minecraft.getInstance();
        FireballManaTextureCache.releaseEntity(minecraft.getTextureManager(), entityId);
    }

    public static void clear() {
        Minecraft minecraft = Minecraft.getInstance();
        FireballManaTextureCache.clear(minecraft.getTextureManager());
    }

    private FireballManaTextureAdapter() {}
}
