package dev.arcanum.irons.client.grimoire;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;

/** The original Bestiary art, with a parchment tint applied only to its paper at render time. */
final class GrimoireBookBackground implements AutoCloseable {
    private static final ResourceLocation ORIGINAL = ResourceLocation.fromNamespaceAndPath(
            "arcanum", "textures/gui/grimoire/bestiary.png");
    private ResourceLocation tinted;

    void draw(GuiGraphics graphics) {
        if (tinted == null) tinted = createPaperTint();
        // Bestiary's 512-square atlas contains the open book in its upper 322 pixels.
        graphics.blit(tinted, 0, 0, 390, 245, 0, 0, 512, 322, 512, 512);
    }

    private ResourceLocation createPaperTint() {
        Minecraft minecraft = Minecraft.getInstance();
        try (var input = minecraft.getResourceManager().open(ORIGINAL)) {
            NativeImage pixels = NativeImage.read(input);
            for (int y = 0; y < Math.min(322, pixels.getHeight()); y++) {
                for (int x = 7; x < Math.min(506, pixels.getWidth()); x++) {
                    // Keep the leather cover and red stitching exactly as supplied.
                    if (x >= 251 && x <= 261) continue;
                    int abgr = pixels.getPixelRGBA(x, y);
                    int red = abgr & 255;
                    int green = (abgr >>> 8) & 255;
                    int blue = (abgr >>> 16) & 255;
                    if ((abgr >>> 24) != 0 && red >= 140 && green >= 120
                            && red >= green && red - green < 45 && green >= blue) {
                        // Match the existing inscription parchment, preserving the paper's shading.
                        red = Math.round(red * (214.0f / 255.0f));
                        green = Math.round(green * (190.0f / 250.0f));
                        blue = Math.round(blue * (150.0f / 238.0f));
                        pixels.setPixelRGBA(x, y, (abgr & 0xFF000000) | blue << 16 | green << 8 | red);
                    }
                }
            }
            return minecraft.getTextureManager().register("arcanum_grimoire_parchment", new DynamicTexture(pixels));
        } catch (IOException unavailableTexture) {
            return ORIGINAL;
        }
    }

    @Override
    public void close() {
        if (tinted != null && !ORIGINAL.equals(tinted)) Minecraft.getInstance().getTextureManager().release(tinted);
        tinted = null;
    }
}
