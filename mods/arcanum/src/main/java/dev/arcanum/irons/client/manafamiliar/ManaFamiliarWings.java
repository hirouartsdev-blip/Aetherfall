package dev.arcanum.irons.client.manafamiliar;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.AllayModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Thin voxel feathers, with stepped edges and real thickness, on the vanilla flapping bones. */
final class ManaFamiliarWings {
    private static final ResourceLocation MATERIAL = ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    private static final String[] FEATHERS = {
            "..#####...", ".########.", "##########", "##########", ".########.", "..##.###..", "...#..#..."
    };
    private static final float HALF_DEPTH = 0.14F / 16;

    static void render(AllayModel model, PoseStack stack, MultiBufferSource buffers, int color, float alpha, float age) {
        var vertices = buffers.getBuffer(RenderType.entityTranslucent(MATERIAL));
        int feather = ManaFamiliarColor.body(color, age);
        int edge = ManaFamiliarColor.highlight(color, age);
        var body = model.root().getChild("body");
        for (String name : new String[]{"left_wing", "right_wing"}) {
            stack.pushPose();
            model.root().translateAndRotate(stack);
            body.translateAndRotate(stack);
            body.getChild(name).translateAndRotate(stack);
            var pose = stack.last();
            for (int row = 0; row < FEATHERS.length; row++) {
                for (int column = 0; column < FEATHERS[row].length(); column++) {
                    if (!occupied(row, column)) continue;
                    float y0 = (row - 0.5F) / 16, y1 = (row + 0.5F) / 16;
                    float z0 = column / 16F, z1 = (column + 1) / 16F;
                    boolean outline = !occupied(row - 1, column) || !occupied(row + 1, column)
                            || !occupied(row, column - 1) || !occupied(row, column + 1);
                    boolean glint = (row * 3 + column * 5) % 13 == 0;
                    int tint = ManaFamiliarColor.withAlpha(outline || glint ? edge : feather,
                            alpha * (outline ? 0.82F : glint ? 0.76F : 0.60F));
                    quad(vertices, pose, HALF_DEPTH, y0, z0, HALF_DEPTH, y1, z0,
                            HALF_DEPTH, y1, z1, HALF_DEPTH, y0, z1, tint, 1, 0, 0);
                    quad(vertices, pose, -HALF_DEPTH, y0, z1, -HALF_DEPTH, y1, z1,
                            -HALF_DEPTH, y1, z0, -HALF_DEPTH, y0, z0, tint, -1, 0, 0);
                    int rim = ManaFamiliarColor.withAlpha(edge, alpha * 0.9F);
                    if (!occupied(row - 1, column)) quad(vertices, pose,
                            -HALF_DEPTH, y0, z0, HALF_DEPTH, y0, z0, HALF_DEPTH, y0, z1, -HALF_DEPTH, y0, z1, rim, 0, -1, 0);
                    if (!occupied(row + 1, column)) quad(vertices, pose,
                            -HALF_DEPTH, y1, z1, HALF_DEPTH, y1, z1, HALF_DEPTH, y1, z0, -HALF_DEPTH, y1, z0, rim, 0, 1, 0);
                    if (!occupied(row, column - 1)) quad(vertices, pose,
                            -HALF_DEPTH, y0, z0, -HALF_DEPTH, y1, z0, HALF_DEPTH, y1, z0, HALF_DEPTH, y0, z0, rim, 0, 0, -1);
                    if (!occupied(row, column + 1)) quad(vertices, pose,
                            HALF_DEPTH, y0, z1, HALF_DEPTH, y1, z1, -HALF_DEPTH, y1, z1, -HALF_DEPTH, y0, z1, rim, 0, 0, 1);
                }
            }
            stack.popPose();
        }
    }

    private static boolean occupied(int row, int column) {
        return row >= 0 && row < FEATHERS.length && column >= 0 && column < FEATHERS[row].length()
                && FEATHERS[row].charAt(column) == '#';
    }

    private static void quad(VertexConsumer consumer, PoseStack.Pose pose,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             int color, float nx, float ny, float nz) {
        vertex(consumer, pose, x0, y0, z0, color, nx, ny, nz);
        vertex(consumer, pose, x1, y1, z1, color, nx, ny, nz);
        vertex(consumer, pose, x2, y2, z2, color, nx, ny, nz);
        vertex(consumer, pose, x3, y3, z3, color, nx, ny, nz);
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, float x, float y, float z,
                               int color, float nx, float ny, float nz) {
        consumer.addVertex(pose, x, y, z).setColor(color).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, nx, ny, nz);
    }

    private ManaFamiliarWings() {}
}
