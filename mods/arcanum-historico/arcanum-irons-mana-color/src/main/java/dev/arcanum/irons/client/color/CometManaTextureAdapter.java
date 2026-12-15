package dev.arcanum.irons.client.color;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import io.redspace.ironsspellbooks.entity.spells.comet.Comet;
import io.redspace.ironsspellbooks.registries.EntityRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import java.util.UUID;

/** Recolors only synchronized Iron Comet textures, leaving every uncolored effect on its native asset. */
public final class CometManaTextureAdapter {
    private static final ManaChromaticTextureCache CACHE = new ManaChromaticTextureCache();

    public static ResourceLocation textureFor(Entity entity, ResourceLocation originalTexture) {
        if (!(entity instanceof Comet comet)
                || entity.getType() != EntityRegistry.COMET.get()
                || !(entity instanceof ManaCastColorCarrier carrier)) return originalTexture;

        ManaCastColor castColor = carrier.arcanum$getManaCastColor().orElse(null);
        UUID ownerId = castColor == null ? null : castColor.casterId();
        Entity owner = comet.getOwner();
        if (ownerId == null || (owner != null && !ownerId.equals(owner.getUUID()))) return originalTexture;

        Minecraft minecraft = Minecraft.getInstance();
        return CACHE.textureFor(minecraft.getTextureManager(), minecraft.getResourceManager(),
                entity.getUUID(), ownerId, castColor, originalTexture);
    }

    public static void releaseEntity(UUID entityId) {
        Minecraft minecraft = Minecraft.getInstance();
        CACHE.releaseEntity(minecraft.getTextureManager(), entityId);
    }

    public static void clear() {
        Minecraft minecraft = Minecraft.getInstance();
        CACHE.clear(minecraft.getTextureManager());
    }

    static int cachedTextureCount() {
        return CACHE.size();
    }

    private CometManaTextureAdapter() {}
}
