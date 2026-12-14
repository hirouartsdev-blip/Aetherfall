package dev.arcanum.visualbridge.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

/** Derives two client textures from the loaded native atlas; no vanilla pixels are shipped. */
final class ManaSpiritTexture {
    private static final ResourceLocation NATIVE = ResourceLocation.withDefaultNamespace("textures/entity/allay/allay.png");
    private static final ResourceLocation BODY = ResourceLocation.fromNamespaceAndPath("arcanum_visual_bridge", "dynamic/mana_spirit_body");
    private static final ResourceLocation EYES = ResourceLocation.fromNamespaceAndPath("arcanum_visual_bridge", "dynamic/mana_spirit_eyes");
    private static boolean ready, failed;
    static void register(IEventBus bus) {
        bus.addListener((RegisterClientReloadListenersEvent event) -> event.registerReloadListener(
                (ResourceManagerReloadListener) manager -> Minecraft.getInstance().execute(ManaSpiritTexture::reset)));
    }
    private static void reset() {
        if (ready) {
            Minecraft.getInstance().getTextureManager().release(BODY);
            Minecraft.getInstance().getTextureManager().release(EYES);
        }
        ready = false; failed = false;
    }
    private static void prepare() {
        if (ready || failed) return;
        var mc = Minecraft.getInstance();
        NativeImage body = null, eyes = null;
        // The private vanilla geometry needs its matching atlas; CEM packs can rearrange the UVs.
        var resource = mc.getResourceManager().getResourceStack(NATIVE).stream()
                .filter(entry -> entry.sourcePackId().equals("vanilla")).findFirst();
        try (var stream = resource.orElseThrow(() -> new IllegalStateException("Missing native Allay atlas")).open()) {
            body = NativeImage.read(stream);
            eyes = new NativeImage(body.getWidth(), body.getHeight(), true);
            for (int y = 0; y < body.getHeight(); y++) for (int x = 0; x < body.getWidth(); x++) {
                int pixel = body.getPixelRGBA(x, y);
                int red = pixel & 255, green = pixel >>> 8 & 255, blue = pixel >>> 16 & 255;
                int light = Math.max(red, Math.max(green, blue)), dark = Math.min(red, Math.min(green, blue));
                body.setPixelRGBA(x, y, pixel & 0xFF000000 | light << 16 | light << 8 | light);
                // Native neutral highlights retain white eyes; the blue material receives the birth color.
                eyes.setPixelRGBA(x, y, light > 180 && light - dark < 40 ? pixel : 0);
            }
            mc.getTextureManager().register(BODY, new DynamicTexture(body)); body = null;
            mc.getTextureManager().register(EYES, new DynamicTexture(eyes)); eyes = null;
            ready = true;
            LogUtils.getLogger().info("Arcanum spirit: private vanilla geometry/atlas, one wing pair, neutral eye mask");
        } catch (Exception error) {
            failed = true;
            LogUtils.getLogger().warn("Mana spirit runtime tint could not load; native Allay texture retained", error);
        } finally {
            if (body != null) body.close();
            if (eyes != null) eyes.close();
        }
    }
    static ResourceLocation body() { prepare(); return ready ? BODY : NATIVE; }
    static ResourceLocation eyes() { prepare(); return ready ? EYES : NATIVE; }
    private ManaSpiritTexture() {}
}
