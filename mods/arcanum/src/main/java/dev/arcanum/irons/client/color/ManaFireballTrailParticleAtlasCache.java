package dev.arcanum.irons.client.color;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.manacolor.ManaFirePalette;
import dev.arcanum.irons.manacolor.ManaFireballParticleNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.GsonHelper;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** One compact texture shared by all RGBs; native blend modes, never a material per player. */
public final class ManaFireballTrailParticleAtlasCache {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("arcanum", "dynamic/fireball_particles");
    private static Atlas current;
    private static boolean failed;

    public static void register(IEventBus modBus) {
        ManaFireballParticleNetwork.CLIENT_IMPACT = ManaFireballImpactClient::receive;
        modBus.addListener((RegisterClientReloadListenersEvent event) -> event.registerReloadListener(
                (ResourceManagerReloadListener) ignored -> Minecraft.getInstance().execute(ManaFireballTrailParticleAtlasCache::clear)));
    }

    /** Called at scoped particle birth; no resource decoding or recoloring during rendering. */
    public static ColorSlot acquire(int rgb, TextureAtlasSprite firstSprite) {
        if (rgb < 0 || rgb > 0xFFFFFF || failed) return null;
        try {
            if (current == null) current = create();
            if (!current.indices.containsKey(firstSprite.contents().name())) return null;
            return current.acquire(rgb);
        } catch (IOException | RuntimeException error) {
            failed = true;
            LogUtils.getLogger().warn("Could not build compact mana fireball atlas; keeping native particles", error);
            return null;
        }
    }

    public static void clear() {
        if (current != null) {
            current.valid = false; // old particles must not sample newly assigned rows after reload
            Minecraft.getInstance().getTextureManager().release(TEXTURE);
            current.originals = new int[0][];
            current.colors.clear();
            current.indices.clear();
            current = null;
        }
        failed = false;
    }

    private static Atlas create() throws IOException {
        Minecraft minecraft = Minecraft.getInstance();
        var resources = minecraft.getResourceManager();
        TextureAtlas nativeAtlas = (TextureAtlas) minecraft.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES);
        var names = new LinkedHashSet<ResourceLocation>();
        for (String particle : List.of("fiery_smoke", "dragon_fire", "embers")) {
            var definition = resources.getResourceOrThrow(ResourceLocation.fromNamespaceAndPath(
                    "irons_spellbooks", "particles/" + particle + ".json"));
            try (var reader = definition.openAsReader()) {
                var textures = GsonHelper.getAsJsonArray(GsonHelper.parse(reader), "textures");
                if (textures.size() > 256) throw new IOException("Too many native particle frames");
                textures.forEach(value -> names.add(ResourceLocation.parse(value.getAsString())));
            }
        }
        var frames = new ArrayList<TextureAtlasSprite>();
        for (ResourceLocation name : names) {
            TextureAtlasSprite sprite = nativeAtlas.getSprite(name);
            if (!name.equals(sprite.contents().name())) throw new IOException("Missing particle frame " + name);
            frames.add(sprite);
        }
        ManaParticleAtlasLayout layout = new ManaParticleAtlasLayout(
                frames.stream().mapToInt(sprite -> sprite.contents().width()).toArray(),
                frames.stream().mapToInt(sprite -> sprite.contents().height()).toArray());
        // Check byte/edge budgets before allocating source arrays and the shared NativeImage.
        var indices = new LinkedHashMap<ResourceLocation, Integer>();
        int[][] originals = new int[frames.size()][];
        for (int i = 0; i < frames.size(); i++) {
            var name = frames.get(i).contents().name();
            indices.put(name, i);
            var file = ResourceLocation.fromNamespaceAndPath(name.getNamespace(), "textures/particle/" + name.getPath() + ".png");
            try (var stream = resources.getResourceOrThrow(file).open(); NativeImage source = NativeImage.read(stream)) {
                int width = layout.frameWidth(i), height = layout.frameHeight(i);
                if (source.getWidth() != width || source.getHeight() != height)
                    throw new IOException("Animated/changed particle image layout is unsupported: " + file);
                originals[i] = new int[width * height];
                for (int y = 0; y < height; y++) for (int x = 0; x < width; x++)
                    originals[i][y * width + x] = source.getPixelRGBA(x, y);
            }
        }
        NativeImage pixels = new NativeImage(layout.width(), layout.height(), true);
        DynamicTexture dynamic = null;
        try {
            pixels.fillRect(0, 0, layout.width(), layout.height(), 0);
            dynamic = new DynamicTexture(pixels);
            minecraft.getTextureManager().register(TEXTURE, dynamic);
            return new Atlas(layout, indices, originals, dynamic);
        } catch (RuntimeException error) {
            if (dynamic != null) dynamic.close(); else pixels.close();
            throw error;
        }
    }

    private static final class Atlas {
        final ManaParticleAtlasLayout layout;
        final Map<ResourceLocation, Integer> indices;
        int[][] originals;
        final DynamicTexture texture;
        final Map<Integer, ColorSlot> colors = new LinkedHashMap<>();
        final ParticleRenderType translucent = new SharedRenderType(this, true);
        final ParticleRenderType opaque = new SharedRenderType(this, false);
        boolean valid = true;

        Atlas(ManaParticleAtlasLayout layout, Map<ResourceLocation, Integer> indices, int[][] originals, DynamicTexture texture) {
            this.layout = layout; this.indices = indices; this.originals = originals; this.texture = texture;
        }

        ColorSlot acquire(int rgb) {
            ColorSlot existing = colors.get(rgb);
            if (existing != null) return existing;
            int row = layout.slot(rgb);
            if (row < 0) return null;
            NativeImage pixels = texture.getPixels();
            if (pixels == null) return null;
            for (int frame = 0; frame < originals.length; frame++) {
                int[] recolored = ManaFirePalette.recolorNativePixels(originals[frame], rgb);
                int width = layout.frameWidth(frame), height = layout.frameHeight(frame);
                // Edge extrusion keeps filtering inside the same frame and color.
                for (int y = -1; y <= height; y++) for (int x = -1; x <= width; x++)
                    pixels.setPixelRGBA(layout.x(frame) + x, layout.y(row) + y,
                            recolored[Math.clamp(y, 0, height - 1) * width + Math.clamp(x, 0, width - 1)]);
            }
            texture.upload(); // once per new RGB, reused by every particle of that color
            ColorSlot slot = new ColorSlot(this, row);
            colors.put(rgb, slot);
            return slot;
        }
    }

    public static final class ColorSlot {
        private final Atlas atlas;
        private final int row;
        private ColorSlot(Atlas atlas, int row) { this.atlas = atlas; this.row = row; }
        public ParticleRenderType renderType(boolean translucent) { return translucent ? atlas.translucent : atlas.opaque; }
        public float u(TextureAtlasSprite sprite, float nativeU) {
            Integer frame = atlas.indices.get(sprite.contents().name());
            return frame == null ? nativeU : atlas.layout.remapU(frame, nativeU, sprite.getU0(), sprite.getU1());
        }
        public float v(TextureAtlasSprite sprite, float nativeV) {
            Integer frame = atlas.indices.get(sprite.contents().name());
            return frame == null ? nativeV : atlas.layout.remapV(frame, row, nativeV, sprite.getV0(), sprite.getV1());
        }
    }

    private record SharedRenderType(Atlas atlas, boolean translucent) implements ParticleRenderType {
        @Override public com.mojang.blaze3d.vertex.BufferBuilder begin(Tesselator tesselator, TextureManager manager) {
            if (!atlas.valid) return null;
            RenderSystem.depthMask(true);
            RenderSystem.setShaderTexture(0, TEXTURE);
            if (translucent) { RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); }
            else RenderSystem.disableBlend();
            return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        }
        @Override public boolean isTranslucent() { return translucent; }
    }

    static int remapPreservingLighting(int pixel, int rgb) {
        return ManaFirePalette.recolorNativePixels(new int[]{pixel}, rgb)[0];
    }
    private ManaFireballTrailParticleAtlasCache() {}
}
