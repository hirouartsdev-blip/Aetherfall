package dev.arcanum.visualbridge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.AllayModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Original tapered membrane geometry; inherits the native Allay wing bones and flap animation. */
public final class ManaSpiritWings {
    private static final ResourceLocation MATERIAL = ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    public static void render(AllayModel model, PoseStack stack, MultiBufferSource buffers, int color, float alpha) {
        var vertices = buffers.getBuffer(RenderType.entityTranslucent(MATERIAL));
        var body = model.root().getChild("body");
        for (String name : new String[]{"left_wing", "right_wing"}) {
            stack.pushPose(); model.root().translateAndRotate(stack); body.translateAndRotate(stack);
            // Native bone pose still animates, even though its rectangular vanilla cube is hidden.
            body.getChild(name).translateAndRotate(stack);
            var pose = stack.last();
            for (int segment = 0; segment < 10; segment++) {
                float t0 = segment / 10F, t1 = (segment + 1) / 10F;
                float y0 = center(t0), y1 = center(t1), w0 = width(t0), w1 = width(t1);
                int tint = tint(color, alpha * (0.55F + 0.15F * (float) Math.sin(Math.PI * t0)));
                quad(vertices, pose, y0 - w0, span(t0), y1 - w1, span(t1), y1 + w1, span(t1), y0 + w0, span(t0), tint);
            }
            // Fine luminous veins break up the membrane without filling its transparent surroundings.
            for (int branch = -1; branch <= 1; branch++) {
                float endT = branch == 0 ? 0.94F : 0.64F;
                float endY = center(endT) + branch * width(endT) * 0.78F;
                quad(vertices, pose, 1.6F / 16, 0.15F / 16, endY - 0.07F / 16, span(endT), endY + 0.07F / 16, span(endT), 1.75F / 16, 0.15F / 16,
                        tint(color, alpha * 0.85F));
            }
            stack.popPose();
        }
    }
    private static float span(float t) { return (0.15F + 9.2F * t) / 16F; }
    private static float center(float t) { return (1.6F + 1.4F * t + 0.35F * t * t) / 16F; }
    private static float width(float t) { return (float) (2.9 * Math.pow(Math.sin(Math.PI * t), 0.8)) / 16F; }
    private static int tint(int color, float alpha) { return Math.clamp((int) (255 * alpha), 0, 255) << 24 | color; }
    private static void quad(VertexConsumer consumer, PoseStack.Pose pose, float y0, float z0, float y1, float z1,
                             float y2, float z2, float y3, float z3, int color) {
        vertex(consumer, pose, y0, z0, color, 1); vertex(consumer, pose, y1, z1, color, 1);
        vertex(consumer, pose, y2, z2, color, 1); vertex(consumer, pose, y3, z3, color, 1);
        // entityTranslucent is already double-sided: emit one membrane, not two overlapping surfaces.
    }
    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, float y, float z, int color, int normal) {
        consumer.addVertex(pose, 0, y, z).setColor(color).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, normal, 0, 0);
    }
    private ManaSpiritWings() {}
}
