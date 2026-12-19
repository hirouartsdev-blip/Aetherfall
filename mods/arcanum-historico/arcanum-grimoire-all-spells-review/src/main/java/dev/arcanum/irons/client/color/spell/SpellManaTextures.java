package dev.arcanum.irons.client.color.spell;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStream;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;

/** Shared by source/RGB, bounded without releasing textures that queued geometry still references. */
public final class SpellManaTextures {
    public static final int MAX_TEXTURES = 192;
    public static final long MAX_PIXELS = 4_194_304;
    private static final LinkedHashMap<Key, ResourceLocation> CACHE = new LinkedHashMap<>();
    private static final Set<ResourceLocation> UNSUPPORTED = new HashSet<>();
    private static long pixels;

    public static ResourceLocation recolor(ResourceLocation source, int rgb) {
        if (!source.getPath().endsWith(".png") || UNSUPPORTED.contains(source)) return source;
        Key key = new Key(source, rgb);
        ResourceLocation cached = CACHE.get(key);
        if (cached != null) return cached;
        if (CACHE.size() >= MAX_TEXTURES) return source;
        Minecraft minecraft = Minecraft.getInstance();
        var resource = minecraft.getResourceManager().getResource(source);
        if (resource.isEmpty()) { markUnsupported(source); return source; }
        // Animated atlases/runtime textures keep their native texture and receive scoped vertex tint.
        ResourceLocation metadata = source.withPath(source.getPath() + ".mcmeta");
        if (minecraft.getResourceManager().getResource(metadata).isPresent()) { markUnsupported(source); return source; }
        NativeImage output = null;
        try (InputStream stream = resource.get().open(); NativeImage original = NativeImage.read(stream)) {
            int width = original.getWidth(), height = original.getHeight();
            long size = (long) width * height;
            if (size > MAX_PIXELS || pixels + size > MAX_PIXELS) return source;
            output = new NativeImage(width, height, false);
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++)
                output.setPixelRGBA(x, y, SpellManaPalette.recolorAbgr(original.getPixelRGBA(x, y), rgb));
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arcanum", "mana_spell/" + source.getNamespace()
                    + "/" + source.getPath() + "/" + Integer.toHexString(rgb));
            DynamicTexture texture = new DynamicTexture(output);
            output = null;
            minecraft.getTextureManager().register(id, texture);
            CACHE.put(key, id);
            pixels += size;
            return id;
        } catch (Exception error) {
            markUnsupported(source);
            return source;
        } finally { if (output != null) output.close(); }
    }

    private static void markUnsupported(ResourceLocation source) {
        if (UNSUPPORTED.size() < MAX_TEXTURES) UNSUPPORTED.add(source);
    }

    public static void clear() {
        CACHE.values().forEach(Minecraft.getInstance().getTextureManager()::release);
        CACHE.clear(); UNSUPPORTED.clear(); pixels = 0;
    }

    public static int size() { return CACHE.size(); }
    private record Key(ResourceLocation source, int rgb) {}
    private SpellManaTextures() {}
}
