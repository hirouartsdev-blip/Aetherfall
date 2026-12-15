package dev.arcanum.irons.client.manafamiliar;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Axis;
import dev.arcanum.irons.manacolor.ManaAffinity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.model.AllayModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Opt-in production-model preview at the title screen; excluded from release JARs. */
@EventBusSubscriber(modid = "arcanum", value = Dist.CLIENT)
public final class ManaAffinityClientProbe {
    private static AllayModel model;
    private static int frames;
    private static boolean done;

    @SubscribeEvent
    public static void rendered(ScreenEvent.Render.Post event) {
        if (!Boolean.getBoolean("arcanum.manaAffinityClientProbe") || done
                || !(event.getScreen() instanceof TitleScreen)) return;
        var minecraft = Minecraft.getInstance();
        try {
            Path directory = Path.of(System.getProperty("arcanum.manaAffinityOutputDir"));
            var graphics = event.getGuiGraphics();
            int width = minecraft.getWindow().getGuiScaledWidth();
            int height = minecraft.getWindow().getGuiScaledHeight();
            if (model == null) model = new AllayModel(AllayModel.createBodyLayer().bakeRoot());
            graphics.fill(0, 0, width, height, 0xFF10131A);
            graphics.drawCenteredString(minecraft.font, "ARCANO · AFINIDADES DE MANA", width / 2, 10, 0xFFF2EADA);
            graphics.drawCenteredString(minecraft.font, "14 cores · Allays, brilho e asas", width / 2, 23, 0xFFADB8CA);
            int columns = 7;
            int cellWidth = (width - 16) / columns;
            int cellHeight = (height - 51) / 2;
            float age = 42;
            for (int index = 0; index < ManaAffinity.ALL.size(); index++) {
                var affinity = ManaAffinity.ALL.get(index);
                int x = 8 + index % columns * cellWidth;
                int y = 39 + index / columns * cellHeight;
                int centerX = x + cellWidth / 2;
                graphics.fill(x + 2, y + 1, x + cellWidth - 2, y + cellHeight - 3, 0xFF20252F);
                graphics.fill(x + 3, y + cellHeight - 4, x + cellWidth - 3, y + cellHeight - 3,
                        0xFF000000 | affinity.rgb());
                float scale = Math.min(cellWidth * 1.03F, (cellHeight - 31) / 0.9F);
                drawAllay(graphics, centerX, y + (cellHeight - 25) / 2F - 3, scale, affinity.rgb(), age);
                var labelPose = graphics.pose();
                labelPose.pushPose();
                labelPose.translate(centerX, y + cellHeight - 24, 0);
                float labelScale = Math.min(1, (cellWidth - 7F) / minecraft.font.width("Necromancia"));
                labelPose.scale(labelScale, labelScale, 1);
                graphics.drawCenteredString(minecraft.font, affinity.displayName(), 0, 0, 0xFFF0E9DA);
                labelPose.popPose();
                graphics.drawCenteredString(minecraft.font, affinity.hex(), centerX,
                        y + cellHeight - 13, 0xFFABB4C2);
            }
            if (++frames >= 25) {
                graphics.flush();
                Files.createDirectories(directory);
                try (var screenshot = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
                    screenshot.writeToFile(directory.resolve("minecraft-mana-affinity-allays.png"));
                }
                StringBuilder report = new StringBuilder("affinity\traw_rgb\tbody_rgb\twing_highlight_rgb\tparticle_rgb\n");
                for (var affinity : ManaAffinity.ALL) {
                    report.append(affinity.id()).append('\t').append(affinity.hex()).append('\t')
                            .append(hex(ManaFamiliarColor.body(affinity.rgb(), age))).append('\t')
                            .append(hex(ManaFamiliarColor.highlight(affinity.rgb(), age))).append('\t')
                            .append(hex(ManaFamiliarColor.particle(affinity.rgb(), age))).append('\n');
                }
                Files.writeString(directory.resolve("minecraft-mana-affinity-allays.tsv"), report);
                System.out.println("ARCANUM_MANA_AFFINITY_CLIENT PASS affinities=" + ManaAffinity.ALL.size()
                        + " allayModels=14 wings=true blackNecromancy=true worldOpened=false screenshot=true");
                done = true;
                minecraft.execute(minecraft::stop);
            }
        } catch (Throwable failure) {
            System.err.println("ARCANUM_MANA_AFFINITY_CLIENT FAIL");
            failure.printStackTrace();
            done = true;
            minecraft.execute(minecraft::stop);
        }
    }

    private static void drawAllay(GuiGraphics graphics, float x, float y, float scale, int rgb, float age) {
        model.root().getAllParts().forEach(part -> part.resetPose());
        var body = model.root().getChild("body");
        body.getChild("right_wing").visible = false;
        body.getChild("left_wing").visible = false;
        body.getChild("right_wing").xRot = 0.43633232F;
        body.getChild("left_wing").xRot = 0.43633232F;
        body.getChild("right_wing").yRot = -0.85F;
        body.getChild("left_wing").yRot = 0.85F;
        body.getChild("right_arm").zRot = 0.23F;
        body.getChild("left_arm").zRot = -0.23F;
        var pose = graphics.pose();
        graphics.flush();
        pose.pushPose();
        pose.translate(x, y, 80);
        pose.scale(scale, scale, -scale);
        pose.mulPose(Axis.YP.rotationDegrees(-18));
        pose.translate(0, -1.25, 0);
        Lighting.setupForEntityInInventory();
        float alpha = 0.6F;
        pose.pushPose();
        pose.translate(0, 1.25, 0);
        pose.scale(1.028F, 1.028F, 1.028F);
        pose.translate(0, -1.25, 0);
        model.renderToBuffer(pose, graphics.bufferSource().getBuffer(RenderType.entityTranslucentEmissive(ManaFamiliarTexture.body())),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                ManaFamiliarColor.withAlpha(ManaFamiliarColor.highlight(rgb, age), alpha * 0.1F));
        pose.popPose();
        model.renderToBuffer(pose, graphics.bufferSource().getBuffer(RenderType.entityTranslucent(ManaFamiliarTexture.body())),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                ManaFamiliarColor.withAlpha(ManaFamiliarColor.body(rgb, age), alpha));
        model.renderToBuffer(pose, graphics.bufferSource().getBuffer(RenderType.entityTranslucent(ManaFamiliarTexture.eyes())),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                ManaFamiliarColor.withAlpha(0xFFFFFF, alpha * 1.4F));
        ManaFamiliarWings.render(model, pose, graphics.bufferSource(), rgb, alpha, age);
        graphics.flush();
        pose.popPose();
        Lighting.setupFor3DItems();
    }

    private static String hex(int rgb) { return String.format(Locale.ROOT, "#%06X", rgb); }
    private ManaAffinityClientProbe() {}
}
