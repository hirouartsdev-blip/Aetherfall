package dev.arcanum.irons.client.manafamiliar;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.model.AllayModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.nio.file.Files;
import java.nio.file.Path;
import org.lwjgl.opengl.GL11;

/** Production geometry and idle-pose preview; no saved world or player data is opened. */
@EventBusSubscriber(modid = "arcanum", value = Dist.CLIENT)
public final class ManaFamiliarIdleClientProbe {
    private static AllayModel model;
    private static PlayerModel<LivingEntity> playerModel;
    private static int frames;
    private static boolean done;
    private static final String[] LABELS = {"Asas · frente", "Asas · costas", "Aceno · 15 segundos", "Carinho · 40 segundos", "Brilho · revelar mana", "Jogador · carinho"};
    private static final int[] COLORS = {0x439CC2, 0x439CC2, 0x3C9A7C, 0xAC363E, 0xAC363E, 0x16161C};
    private static final int[] IDLE = {0, 0, 345, 870, 0, 870};

    @SubscribeEvent
    public static void rendered(net.neoforged.neoforge.client.event.ScreenEvent.Render.Post event) {
        if (!Boolean.getBoolean("arcanum.familiarIdleClientProbe") || done
                || !(event.getScreen() instanceof TitleScreen)) return;
        var minecraft = Minecraft.getInstance();
        try {
            var graphics = event.getGuiGraphics();
            int width = minecraft.getWindow().getGuiScaledWidth(), height = minecraft.getWindow().getGuiScaledHeight();
            if (model == null) model = new AllayModel(AllayModel.createBodyLayer().bakeRoot());
            if (playerModel == null) playerModel = new PlayerModel<>(LayerDefinition.create(
                    PlayerModel.createMesh(new CubeDeformation(0), false), 64, 64).bakeRoot(), false);
            // EntityModel starts young=true; vanilla's live renderer normally sets this from the entity.
            playerModel.young = false;
            playerModel.riding = false;
            playerModel.crouching = false;
            playerModel.attackTime = 0;
            playerModel.swimAmount = 0;
            graphics.flush();
            RenderSystem.depthMask(true);
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            graphics.fill(0, 0, width, height, 0xFF10131A);
            graphics.drawCenteredString(minecraft.font, "ARCANO · ALLAY DE MANA", width / 2, 10, 0xFFF2EADA);
            graphics.drawCenteredString(minecraft.font, "Asas em pixels · aceno · carinho · sorriso · brilho", width / 2, 23, 0xFFADB8CA);
            int cellWidth = (width - 20) / 3, cellHeight = (height - 54) / 2;
            for (int index = 0; index < LABELS.length; index++) {
                int x = 10 + index % 3 * cellWidth, y = 40 + index / 3 * cellHeight;
                graphics.fill(x + 3, y + 2, x + cellWidth - 3, y + cellHeight - 4, 0xFF20252F);
                float scale = Math.min(cellWidth * 0.64F, (cellHeight - 31) * 1.25F);
                graphics.flush();
                graphics.enableScissor(x + 4, y + 4, x + cellWidth - 4, y + cellHeight - 27);
                if (index == 5) {
                    float playerScale = Math.min(cellWidth * 0.46F, (cellHeight - 36) / 2F);
                    float centerY = y + (cellHeight - 23) / 2F;
                    drawPlayerPet(graphics, x + cellWidth * 0.27F, centerY, playerScale, -18);
                    drawPlayerPet(graphics, x + cellWidth * 0.73F, centerY, playerScale, 105);
                } else {
                    draw(graphics, x + cellWidth / 2F, y + (cellHeight - 23) / 2F,
                            scale, index, COLORS[index], IDLE[index]);
                }
                graphics.disableScissor();
                graphics.pose().pushPose();
                graphics.pose().translate(0, 0, 300);
                graphics.drawCenteredString(minecraft.font, LABELS[index], x + cellWidth / 2,
                        y + cellHeight - 18, 0xFFF0E9DA);
                graphics.pose().popPose();
            }
            if (++frames < 25) return;
            graphics.flush();
            Path output = Path.of(System.getProperty("arcanum.familiarIdleOutputDir"));
            Files.createDirectories(output);
            try (var screenshot = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
                screenshot.writeToFile(output.resolve("minecraft-allay-wings-idle-preview.png"));
            }
            System.out.println("ARCANUM_FAMILIAR_IDLE_CLIENT PASS poses=6 voxelWings=true smile=true revealGlow=true playerPetModels=2 adultPlayer=true scissored=true depthCleared=true worldOpened=false");
            done = true;
            minecraft.execute(minecraft::stop);
        } catch (Throwable failure) {
            System.err.println("ARCANUM_FAMILIAR_IDLE_CLIENT FAIL");
            failure.printStackTrace();
            done = true;
            minecraft.execute(minecraft::stop);
        }
    }

    private static void draw(GuiGraphics graphics, float x, float y, float scale, int index, int color, int idleTicks) {
        model.root().getAllParts().forEach(part -> part.resetPose());
        var body = model.root().getChild("body");
        body.getChild("left_wing").visible = false;
        body.getChild("right_wing").visible = false;
        body.getChild("left_wing").xRot = body.getChild("right_wing").xRot = 0.43633232F;
        body.getChild("left_wing").yRot = 0.85F;
        body.getChild("right_wing").yRot = -0.85F;
        body.getChild("right_arm").zRot = 0.23F;
        body.getChild("left_arm").zRot = -0.23F;
        var idle = ManaFamiliarIdleTimeline.sample(idleTicks);
        ManaFamiliarVisuals.applyIdlePose(model, idle);
        var pose = graphics.pose();
        graphics.flush();
        pose.pushPose();
        pose.translate(x, y, 80);
        pose.scale(scale, scale, -scale);
        pose.mulPose(Axis.YP.rotationDegrees(index == 1 ? 162 : -18));
        pose.translate(0, -1.25, 0);
        Lighting.setupForEntityInInventory();
        float age = 42, alpha = 0.6F;
        pose.pushPose();
        pose.translate(0, 1.25, 0);
        pose.scale(1.028F, 1.028F, 1.028F);
        pose.translate(0, -1.25, 0);
        model.renderToBuffer(pose, graphics.bufferSource().getBuffer(RenderType.entityTranslucentEmissive(ManaFamiliarTexture.body())),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                ManaFamiliarColor.withAlpha(ManaFamiliarColor.highlight(color, age), alpha * (index == 4 ? 0.5F : 0.1F)));
        pose.popPose();
        model.renderToBuffer(pose, graphics.bufferSource().getBuffer(RenderType.entityTranslucent(ManaFamiliarTexture.body())),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ManaFamiliarColor.withAlpha(ManaFamiliarColor.body(color, age), alpha));
        model.renderToBuffer(pose, graphics.bufferSource().getBuffer(RenderType.entityTranslucent(ManaFamiliarTexture.eyes())),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ManaFamiliarColor.withAlpha(0xFFFFFF, alpha * 1.4F));
        ManaFamiliarWings.render(model, pose, graphics.bufferSource(), color, alpha, age);
        if (idle.smiling()) ManaFamiliarFace.smile(model, pose, graphics.bufferSource(), alpha);
        graphics.flush();
        pose.popPose();
        Lighting.setupFor3DItems();
    }

    private static void drawPlayerPet(GuiGraphics graphics, float x, float y, float scale, float viewYaw) {
        var arms = ManaFamiliarPlayerPose.sample(ManaFamiliarIdleTimeline.sample(870));
        for (var part : new net.minecraft.client.model.geom.ModelPart[]{playerModel.head, playerModel.hat,
                playerModel.body, playerModel.rightArm, playerModel.leftArm, playerModel.rightLeg, playerModel.leftLeg,
                playerModel.rightSleeve, playerModel.leftSleeve, playerModel.rightPants, playerModel.leftPants, playerModel.jacket}) {
            part.resetPose();
        }
        playerModel.rightArm.xRot = arms.right().x();
        playerModel.rightArm.yRot = arms.right().y();
        playerModel.rightArm.zRot = arms.right().z();
        playerModel.leftArm.xRot = arms.left().x();
        playerModel.leftArm.yRot = arms.left().y();
        playerModel.leftArm.zRot = arms.left().z();
        playerModel.leftSleeve.copyFrom(playerModel.leftArm);
        playerModel.rightSleeve.copyFrom(playerModel.rightArm);
        var stack = graphics.pose();
        graphics.flush();
        stack.pushPose();
        stack.translate(x, y - scale * 0.5F, 80);
        stack.scale(scale, scale, -scale);
        stack.mulPose(Axis.YP.rotationDegrees(viewYaw));
        Lighting.setupForEntityInInventory();
        var skin = ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png");
        playerModel.renderToBuffer(stack, graphics.bufferSource().getBuffer(RenderType.entityCutoutNoCull(skin)),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
        stack.pushPose();
        stack.translate(-0.16F, 1.501F - 1.08F, -0.50F);
        stack.mulPose(Axis.YP.rotationDegrees(-162.26F));
        stack.scale(0.66F, 0.66F, 0.66F);
        stack.translate(0, -1.501F, 0);
        model.root().getAllParts().forEach(part -> part.resetPose());
        var body = model.root().getChild("body");
        body.getChild("left_wing").visible = false;
        body.getChild("right_wing").visible = false;
        body.getChild("left_wing").xRot = body.getChild("right_wing").xRot = 0.43633232F;
        body.getChild("left_wing").yRot = 0.85F;
        body.getChild("right_wing").yRot = -0.85F;
        ManaFamiliarVisuals.applyIdlePose(model, ManaFamiliarIdleTimeline.sample(870));
        int color = 0x439CC2;
        float age = 42, alpha = 0.6F;
        model.renderToBuffer(stack, graphics.bufferSource().getBuffer(RenderType.entityTranslucent(ManaFamiliarTexture.body())),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ManaFamiliarColor.withAlpha(ManaFamiliarColor.body(color, age), alpha));
        model.renderToBuffer(stack, graphics.bufferSource().getBuffer(RenderType.entityTranslucent(ManaFamiliarTexture.eyes())),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ManaFamiliarColor.withAlpha(0xFFFFFF, alpha * 1.4F));
        ManaFamiliarWings.render(model, stack, graphics.bufferSource(), color, alpha, age);
        ManaFamiliarFace.smile(model, stack, graphics.bufferSource(), alpha);
        graphics.flush();
        stack.popPose();
        stack.popPose();
        Lighting.setupFor3DItems();
    }

    private ManaFamiliarIdleClientProbe() {}
}
