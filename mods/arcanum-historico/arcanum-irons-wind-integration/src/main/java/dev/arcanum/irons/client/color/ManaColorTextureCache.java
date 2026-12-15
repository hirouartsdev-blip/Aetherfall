package dev.arcanum.irons.client.color;

import com.mojang.blaze3d.platform.NativeImage;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaColorRenderHook;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Bounded client texture cache shared by existing mana-colored spell renderers. */
public final class ManaColorTextureCache {
    public static final int MAX_TEXTURES = 96;
    private static final java.util.logging.Logger LOGGER = java.util.logging.Logger.getLogger("arcanum.mana_color");

    private final LinkedHashMap<Key, ResourceLocation> textures = new LinkedHashMap<>(16, 0.75f, true);

    public synchronized ResourceLocation fireballTexture(
            TextureManager textureManager,
            ResourceManager resourceManager,
            UUID fireballId,
            UUID projectileOwner,
            ManaCastColor castColor,
            ResourceLocation vanillaTexture
    ) {
        if (fireballId == null || projectileOwner == null || castColor == null
                || !castColor.casterId().equals(projectileOwner)) return vanillaTexture;

        Key key = new Key(fireballId, vanillaTexture, castColor.rgb());
        ResourceLocation existing = textures.get(key);
        if (existing != null) return existing;

        DynamicTexture dynamicTexture = recolor(textureManager, resourceManager, key, projectileOwner, castColor);
        if (dynamicTexture == null) return vanillaTexture;

        evictIfFull(textureManager);
        ResourceLocation id = textureId(key);
        textureManager.register(id, dynamicTexture);
        textures.put(key, id);
        return id;
    }

    public synchronized void releaseEntity(TextureManager textureManager, UUID entityId) {
        if (entityId == null) return;
        textures.entrySet().removeIf(entry -> {
            if (!entry.getKey().entityId().equals(entityId)) return false;
            textureManager.release(entry.getValue());
            return true;
        });
    }

    public synchronized void clear(TextureManager textureManager) {
        textures.values().forEach(textureManager::release);
        textures.clear();
    }

    public synchronized int size() {
        return textures.size();
    }

    private void evictIfFull(TextureManager textureManager) {
        if (textures.size() < MAX_TEXTURES) return;
        Map.Entry<Key, ResourceLocation> eldest = textures.entrySet().iterator().next();
        textureManager.release(eldest.getValue());
        textures.remove(eldest.getKey());
    }

    private DynamicTexture recolor(
            TextureManager textureManager,
            ResourceManager resourceManager,
            Key key,
            UUID projectileOwner,
            ManaCastColor castColor
    ) {
        NativeImage source = null;
        NativeImage recolored = null;
        try {
            Resource resource = resourceManager.getResource(key.source()).orElse(null);
            if (resource == null) return null;
            try (InputStream stream = resource.open()) {
                source = NativeImage.read(stream);
            }
            int width = source.getWidth();
            int height = source.getHeight();
            int[] pixels = new int[width * height];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) pixels[y * width + x] = source.getPixelRGBA(x, y);
            }
            int[] output = ManaColorRenderHook.recolorFrame(projectileOwner, castColor, pixels);
            recolored = new NativeImage(width, height, false);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) recolored.setPixelRGBA(x, y, output[y * width + x]);
            }
            DynamicTexture texture = new DynamicTexture(recolored);
            recolored = null; // ownership moves to DynamicTexture/TextureManager
            return texture;
        } catch (Exception error) {
            LOGGER.log(java.util.logging.Level.WARNING,
                    "Could not recolor Iron's Fireball texture " + key.source() + " for mana color", error);
            return null;
        } finally {
            if (source != null) source.close();
            if (recolored != null) recolored.close();
        }
    }

    private static ResourceLocation textureId(Key key) {
        String path = "mana_color/fireball/" + key.entityId().toString().replace("-", "") + "/"
                + Integer.toUnsignedString(key.source().hashCode(), 36) + "_" + Integer.toHexString(key.rgb());
        return ResourceLocation.fromNamespaceAndPath("arcanum", path);
    }

    private record Key(UUID entityId, ResourceLocation source, int rgb) {}
}
