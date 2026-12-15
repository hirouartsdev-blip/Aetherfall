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
import java.util.logging.Level;
import java.util.logging.Logger;

/** Bounded cache for existing chromatic spell textures; pixel work happens only on a cache miss. */
public final class ManaChromaticTextureCache {
    public static final int MAX_TEXTURES = 96;
    private static final Logger LOGGER = Logger.getLogger("arcanum.mana_color");

    private final LinkedHashMap<Key, ResourceLocation> textures = new LinkedHashMap<>(16, 0.75f, true);
    private long nextTextureId;

    public synchronized ResourceLocation textureFor(
            TextureManager textureManager,
            ResourceManager resourceManager,
            UUID effectId,
            UUID effectOwner,
            ManaCastColor castColor,
            ResourceLocation originalTexture
    ) {
        if (effectId == null || effectOwner == null || castColor == null
                || !castColor.casterId().equals(effectOwner)) return originalTexture;

        Key key = new Key(effectId, originalTexture, castColor.rgb());
        ResourceLocation existing = textures.get(key);
        if (existing != null) return existing;

        DynamicTexture recolored = loadAndRecolor(resourceManager, key, effectOwner, castColor);
        if (recolored == null) return originalTexture;

        evictIfFull(textureManager);
        ResourceLocation dynamicId = ResourceLocation.fromNamespaceAndPath("arcanum",
                "mana_color/chromatic/" + effectId.toString().replace("-", "") + "/"
                        + Long.toUnsignedString(nextTextureId++, 36) + "_" + Integer.toHexString(key.rgb()));
        textureManager.register(dynamicId, recolored);
        textures.put(key, dynamicId);
        return dynamicId;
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

    private DynamicTexture loadAndRecolor(
            ResourceManager resourceManager,
            Key key,
            UUID effectOwner,
            ManaCastColor castColor
    ) {
        NativeImage source = null;
        NativeImage output = null;
        try {
            Resource resource = resourceManager.getResource(key.source()).orElse(null);
            if (resource == null) return null;
            try (InputStream stream = resource.open()) {
                source = NativeImage.read(stream);
            }

            int width = source.getWidth();
            int height = source.getHeight();
            int[] inputPixels = new int[width * height];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) inputPixels[y * width + x] = source.getPixelRGBA(x, y);
            }
            int[] result = ManaColorRenderHook.recolorChromaticFrame(effectOwner, castColor, inputPixels);
            output = new NativeImage(width, height, false);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) output.setPixelRGBA(x, y, result[y * width + x]);
            }
            DynamicTexture texture = new DynamicTexture(output);
            output = null; // ownership moves to DynamicTexture/TextureManager
            return texture;
        } catch (Exception error) {
            LOGGER.log(Level.WARNING, "Could not recolor chromatic mana texture " + key.source(), error);
            return null;
        } finally {
            if (source != null) source.close();
            if (output != null) output.close();
        }
    }

    private record Key(UUID entityId, ResourceLocation source, int rgb) {}
}
