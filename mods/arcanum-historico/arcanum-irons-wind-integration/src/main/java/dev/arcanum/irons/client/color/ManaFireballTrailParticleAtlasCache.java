package dev.arcanum.irons.client.color;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Bounded recolored copies of only the ten FIERY_SMOKE atlas frames; original frame UVs remain valid. */
public final class ManaFireballTrailParticleAtlasCache {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int FRAME_COUNT = 10;
    private static final int MAX_COLORS = 12;
    private static final Map<Integer, Entry> CACHE = new HashMap<>();
    private static boolean failed;
    private record Entry(ResourceLocation texture, ParticleRenderType renderType) {}

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterClientReloadListenersEvent event) -> event.registerReloadListener(
                (ResourceManagerReloadListener) ignored -> Minecraft.getInstance().execute(ManaFireballTrailParticleAtlasCache::clear)));
    }

    /** Returns null when the Iron frame source is unavailable or the bounded cache is full. */
    public static ParticleRenderType renderType(int rgb) {
        if (rgb < 0 || rgb > 0xFFFFFF || failed) return null;
        Entry entry = CACHE.get(rgb);
        if (entry != null) return entry.renderType();
        if (CACHE.size() >= MAX_COLORS) return null;
        try {
            return create(rgb).renderType();
        } catch (IOException | RuntimeException error) {
            failed = true;
            LOGGER.warn("Could not build personal-color copies of the native Iron fiery-smoke frames", error);
            return null;
        }
    }

    public static void clear() {
        Minecraft minecraft = Minecraft.getInstance();
        for (Entry entry : CACHE.values()) minecraft.getTextureManager().release(entry.texture());
        CACHE.clear();
        failed = false;
    }

    private static Entry create(int rgb) throws IOException {
        Minecraft minecraft = Minecraft.getInstance();
        TextureManager textureManager = minecraft.getTextureManager();
        TextureAtlas atlas = (TextureAtlas) textureManager.getTexture(TextureAtlas.LOCATION_PARTICLES);
        ResourceLocation firstFrameId = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "fiery_smoke_0");
        TextureAtlasSprite firstFrame = atlas.getSprite(firstFrameId);
        if (!firstFrameId.equals(firstFrame.contents().name())) throw new IllegalStateException("Missing Iron particle frame " + firstFrameId);
        int atlasWidth = Math.round(firstFrame.contents().width() / (firstFrame.getU1() - firstFrame.getU0()));
        int atlasHeight = Math.round(firstFrame.contents().height() / (firstFrame.getV1() - firstFrame.getV0()));
        if (atlasWidth <= 0 || atlasHeight <= 0) throw new IllegalStateException("Particle atlas is not stitched yet");

        NativeImage pixels = new NativeImage(atlasWidth, atlasHeight, true);
        pixels.fillRect(0, 0, atlasWidth, atlasHeight, 0);
        boolean transferred = false;
        try {
            for (int frame = 0; frame < FRAME_COUNT; frame++) {
                ResourceLocation spriteId = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "fiery_smoke_" + frame);
                TextureAtlasSprite sprite = atlas.getSprite(spriteId);
                if (!spriteId.equals(sprite.contents().name())) throw new IllegalStateException("Missing Iron particle frame " + spriteId);
                ResourceLocation sourceId = ResourceLocation.fromNamespaceAndPath("irons_spellbooks",
                        "textures/particle/fiery_smoke_" + frame + ".png");
                var resource = minecraft.getResourceManager().getResource(sourceId)
                        .orElseThrow(() -> new IllegalStateException("Missing Iron particle resource " + sourceId));
                try (var stream = resource.open(); NativeImage source = NativeImage.read(stream)) {
                    int width = sprite.contents().width(), height = sprite.contents().height();
                    if (source.getWidth() != width || source.getHeight() != height) {
                        throw new IllegalStateException("Iron particle sprite dimensions changed for " + sourceId);
                    }
                    if (sprite.getX() < 0 || sprite.getY() < 0 || sprite.getX() + width > atlasWidth
                            || sprite.getY() + height > atlasHeight) {
                        throw new IllegalStateException("Iron particle frame falls outside the stitched atlas: " + spriteId);
                    }
                    for (int y = 0; y < height; y++) {
                        for (int x = 0; x < width; x++) {
                            pixels.setPixelRGBA(sprite.getX() + x, sprite.getY() + y,
                                    remapPreservingLighting(source.getPixelRGBA(x, y), rgb));
                        }
                    }
                }
            }

            String suffix = String.format(Locale.ROOT, "%06x", rgb);
            ResourceLocation location = ResourceLocation.fromNamespaceAndPath("arcanum", "dynamic/fireball_trail_" + suffix);
            DynamicTexture dynamic = new DynamicTexture(pixels);
            pixels = null;
            textureManager.register(location, dynamic);
            transferred = true;
            ParticleRenderType renderType = new ManaColorParticleRenderType(location);
            Entry entry = new Entry(location, renderType);
            CACHE.put(rgb, entry);
            return entry;
        } finally {
            if (!transferred && pixels != null) pixels.close();
        }
    }

    /** Replaces orange chroma with mana hue while keeping grayscale highlights, source luminance, and alpha. */
    static int remapPreservingLighting(int pixel, int rgb) {
        int red = pixel & 255;
        int green = pixel >>> 8 & 255;
        int blue = pixel >>> 16 & 255;
        int alpha = pixel >>> 24 & 255;
        int maximum = Math.max(red, Math.max(green, blue));
        int minimum = Math.min(red, Math.min(green, blue));
        if (alpha == 0 || maximum == 0 || maximum - minimum <= 12) return pixel;

        float luminance = (0.2126F * red + 0.7152F * green + 0.0722F * blue) / 255F;
        int tintRed = rgb >> 16 & 255, tintGreen = rgb >> 8 & 255, tintBlue = rgb & 255;
        int outRed = Math.clamp(Math.round(tintRed * luminance), 0, 255);
        int outGreen = Math.clamp(Math.round(tintGreen * luminance), 0, 255);
        int outBlue = Math.clamp(Math.round(tintBlue * luminance), 0, 255);
        return alpha << 24 | outBlue << 16 | outGreen << 8 | outRed;
    }

    private static final class ManaColorParticleRenderType implements ParticleRenderType {
        private final ResourceLocation texture;
        private ManaColorParticleRenderType(ResourceLocation texture) { this.texture = texture; }

        @Override
        public com.mojang.blaze3d.vertex.BufferBuilder begin(Tesselator tesselator, TextureManager textureManager) {
            RenderSystem.depthMask(true);
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        }

        @Override public String toString() { return "MANA_FIREBALL_TRAIL[" + texture + "]"; }
    }

    private ManaFireballTrailParticleAtlasCache() {}
}
