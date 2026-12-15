package dev.arcanum.irons.client.color;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.FireballManaColorEligibility;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import java.util.UUID;

/** Recolors the registered native and legacy own Fireballs with their synchronized per-cast snapshot. */
public final class FireballManaTextureAdapter {
    public static ResourceLocation textureFor(Entity entity, ResourceLocation vanillaTexture) {
        ManaCastColor castColor = FireballManaColorEligibility.snapshot(entity).orElse(null);
        UUID ownerId = castColor == null ? null : castColor.casterId();
        if (ownerId == null) return vanillaTexture;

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
