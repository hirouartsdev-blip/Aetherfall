package dev.arcanum.irons.client.manafamiliar;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

/** Reuses the vanilla Allay atlas and its alpha mask, deriving neutral body/eye masks at reload only. */
final class ManaFamiliarTexture {
    private static final ResourceLocation NATIVE = ResourceLocation.withDefaultNamespace("textures/entity/allay/allay.png");
    private static final ResourceLocation BODY = ResourceLocation.fromNamespaceAndPath("arcanum", "dynamic/mana_spirit_body");
    private static final ResourceLocation EYES = ResourceLocation.fromNamespaceAndPath("arcanum", "dynamic/mana_spirit_eyes");
    private static boolean ready;
    private static boolean failed;

    static void register(IEventBus modBus) {
        modBus.addListener((RegisterClientReloadListenersEvent event) -> event.registerReloadListener(
                (ResourceManagerReloadListener) ignored -> Minecraft.getInstance().execute(ManaFamiliarTexture::reset)));
    }

    static void reset() {
        if (ready) {
            Minecraft.getInstance().getTextureManager().release(BODY);
            Minecraft.getInstance().getTextureManager().release(EYES);
        }
        ready = false;
        failed = false;
    }

    private static void prepare() {
        if (ready || failed) return;
        var minecraft = Minecraft.getInstance();
        NativeImage body = null;
        NativeImage eyes = null;
        var resource = minecraft.getResourceManager().getResourceStack(NATIVE).stream()
                .filter(entry -> entry.sourcePackId().equals("vanilla")).findFirst();
        try (var stream = resource.orElseThrow(() -> new IllegalStateException("Missing native Allay atlas")).open()) {
            body = NativeImage.read(stream);
            eyes = new NativeImage(body.getWidth(), body.getHeight(), true);
            for (int y = 0; y < body.getHeight(); y++) {
                for (int x = 0; x < body.getWidth(); x++) {
                    int pixel = body.getPixelRGBA(x, y);
                    int red = pixel & 255;
                    int green = pixel >>> 8 & 255;
                    int blue = pixel >>> 16 & 255;
                    int light = Math.max(red, Math.max(green, blue));
                    int dark = Math.min(red, Math.min(green, blue));
                    body.setPixelRGBA(x, y, pixel & 0xFF000000 | light << 16 | light << 8 | light);
                    eyes.setPixelRGBA(x, y, light > 180 && light - dark < 40 ? pixel : 0);
                }
            }
            minecraft.getTextureManager().register(BODY, new DynamicTexture(body));
            body = null;
            minecraft.getTextureManager().register(EYES, new DynamicTexture(eyes));
            eyes = null;
            ready = true;
            LogUtils.getLogger().info("Arcanum mana familiar: vanilla Allay atlas masks loaded");
        } catch (Exception error) {
            failed = true;
            LogUtils.getLogger().warn("Mana familiar could not load the native Allay atlas", error);
        } finally {
            if (body != null) body.close();
            if (eyes != null) eyes.close();
        }
    }

    static ResourceLocation body() { prepare(); return ready ? BODY : NATIVE; }
    static ResourceLocation eyes() { prepare(); return ready ? EYES : NATIVE; }

    private ManaFamiliarTexture() {}
}
