package dev.arcanum.irons.client.manafamiliar;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.AllayModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** A tiny three-pixel smile, rendered on the head only during the owner's affectionate idle. */
final class ManaFamiliarFace {
    private static final ResourceLocation MATERIAL = ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");

    static void smile(AllayModel model, PoseStack stack, MultiBufferSource buffers, float alpha) {
        if (alpha < 0.01F) return;
        stack.pushPose();
        model.root().translateAndRotate(stack);
        model.root().getChild("head").translateAndRotate(stack);
        var vertices = buffers.getBuffer(RenderType.entityTranslucentEmissive(MATERIAL));
        int tint = ManaFamiliarColor.withAlpha(0xF2FFFF, alpha);
        pixel(vertices, stack.last(), -0.68F, -1.12F, tint);
        pixel(vertices, stack.last(), -0.17F, -0.82F, tint);
        pixel(vertices, stack.last(), 0.34F, -1.12F, tint);
        stack.popPose();
    }

    private static void pixel(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, int tint) {
        float x0 = x / 16, y0 = y / 16, x1 = (x + 0.34F) / 16, y1 = (y + 0.34F) / 16;
        float z = -2.516F / 16;
        vertex(vertices, pose, x0, y0, z, tint);
        vertex(vertices, pose, x0, y1, z, tint);
        vertex(vertices, pose, x1, y1, z, tint);
        vertex(vertices, pose, x1, y0, z, tint);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z, int tint) {
        vertices.addVertex(pose, x, y, z).setColor(tint).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 0, -1);
    }

    private ManaFamiliarFace() {}
}
