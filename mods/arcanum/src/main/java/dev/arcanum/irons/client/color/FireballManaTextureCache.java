package dev.arcanum.irons.client.color;

import dev.arcanum.irons.manacolor.ManaCastColor;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.UUID;

/** Fireball-specific façade; callers always pass the renderer's original texture frame. */
public final class FireballManaTextureCache {
    private static final ManaColorTextureCache CACHE = new ManaColorTextureCache();

    public static ResourceLocation textureFor(
            TextureManager textureManager,
            ResourceManager resourceManager,
            UUID fireballId,
            UUID projectileOwner,
            ManaCastColor castColor,
            ResourceLocation vanillaTexture
    ) {
        return CACHE.fireballTexture(textureManager, resourceManager, fireballId,
                projectileOwner, castColor, vanillaTexture);
    }

    public static void releaseEntity(TextureManager textureManager, UUID entityId) {
        CACHE.releaseEntity(textureManager, entityId);
    }

    public static void clear(TextureManager textureManager) {
        CACHE.clear(textureManager);
    }

    public static int cachedTextureCount() {
        return CACHE.size();
    }

    private FireballManaTextureCache() {}
}
