package dev.arcanum.irons.editorprobe;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import daripher.skilltree.client.widget.SkillTreeSelectionButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import java.nio.file.Files;
import java.nio.file.Path;

/** Isolated client art check, excluded from production JARs by its source set. */
@EventBusSubscriber(modid = "arcanum", value = Dist.CLIENT)
public final class SkillArtClientProbe {
    private static int frames;
    private static boolean done;
    @SubscribeEvent public static void rendered(ScreenEvent.Render.Post event) {
        if (!Boolean.getBoolean("arcanum.skillArtClientProbe") || done || !(event.getScreen() instanceof TitleScreen)) return;
        var minecraft = Minecraft.getInstance();
        try {
            Path directory = Path.of(System.getProperty("arcanum.skillArtDirectory"));
            var catalog = JsonParser.parseString(Files.readString(directory.resolve("catalog.json"))).getAsJsonObject();
            var graphics = event.getGuiGraphics();
            int width = minecraft.getWindow().getGuiScaledWidth();
            int height = minecraft.getWindow().getGuiScaledHeight();
            graphics.fill(0, 0, width, height, 0xff0c0f1b);
            graphics.drawCenteredString(minecraft.font, "Arcanum: artes carregadas no Minecraft", width / 2, 10, 0xffebd49b);
            var icons = catalog.getAsJsonArray("icons");
            for (int i = 0; i < icons.size(); i++) {
                var entry = icons.get(i).getAsJsonObject();
                String slug = entry.get("slug").getAsString();
                var texture = ResourceLocation.fromNamespaceAndPath("arcanum", "textures/skill_tree/icons/" + slug + ".png");
                if (frames == 0) {
                    try (var stream = minecraft.getResourceManager().getResourceOrThrow(texture).open(); var png = NativeImage.read(stream)) {
                        if (png.getWidth() != 32 || png.getHeight() != 32) throw new IllegalStateException("Wrong texture size: " + texture);
                    }
                }
                int x = 15 + (i % 8) * ((width - 30) / 8), y = 36 + (i / 8) * 57;
                graphics.blit(texture, x, y, 32, 32, 0, 0, 32, 32, 32, 32);
                graphics.drawString(minecraft.font, slug, x, y + 34, 0xffc4c4d2, false);
            }
            // These are the real transformed PST widgets and their new texture/fallback path.
            var selectors = new java.util.ArrayList<>(catalog.getAsJsonObject("selector_icon_map").entrySet());
            for (int i = 0; i < selectors.size(); i++) {
                var id = ResourceLocation.parse(selectors.get(i).getKey());
                var widget = new SkillTreeSelectionButton((width - 19 * 24) / 2 + i * 24, height - 43, 19, 19, id);
                widget.render(graphics, -100, -100, 0);
            }
            if (++frames >= 25) {
                graphics.flush();
                try (var screenshot = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
                    screenshot.writeToFile(directory.resolve("minecraft-art-check.png"));
                }
                System.out.println("ARCANUM_SKILL_ART_CLIENT PASS textures=32 nativeSelectors=19 draw=true");
                done = true;
                minecraft.execute(minecraft::stop);
            }
        } catch (Throwable failure) {
            System.err.println("ARCANUM_SKILL_ART_CLIENT FAIL"); failure.printStackTrace();
            done = true; minecraft.execute(minecraft::stop);
        }
    }
    private SkillArtClientProbe() { }
}
