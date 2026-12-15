package dev.arcanum.visualbridge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Cosmetic mass and target rings. Uses baked vanilla materials, never places a block. */
final class CrushVisualRenderer {
    private static final RenderType MARK = RenderType.entityTranslucent(
            ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png"));

    static void mass(Minecraft mc, PoseStack poses, MultiBufferSource buffers, Vec3 camera,
                     Vec3 target, double bottom, double progress) {
        poses.pushPose();
        poses.translate(target.x - camera.x, bottom - camera.y, target.z - camera.z);
        poses.mulPose(Axis.YP.rotationDegrees(32 + (float) progress * 22));
        poses.scale(1.9F, 1.9F, 1.9F);
        poses.translate(-.5, 0, -.5);
        // SpectralHammer's native emissive layer was unreadable in the isolated
        // capture. A solid anvil provides weight and a clear head/contact plane.
        mc.getBlockRenderer().renderSingleBlock(Blocks.ANVIL.defaultBlockState(), poses, buffers,
                LightTexture.pack(12, 12), OverlayTexture.NO_OVERLAY);
        poses.popPose();
    }

    static void mark(Minecraft mc, PoseStack poses, MultiBufferSource buffers, Vec3 camera,
                     Vec3 target, float radius, double progress, boolean impact) {
        if (target.distanceToSqr(camera) > 48 * 48) return;
        double ring = Mth.clamp(radius * .65, .55, 1.8);
        double p = Mth.clamp(progress, 0, 1);
        double outer = impact ? ring * (.55 + p * 1.25) : ring;
        int alpha = impact ? (int) (230 * (1 - p)) : 215;
        poses.pushPose();
        poses.translate(target.x - camera.x, target.y + .07 - camera.y, target.z - camera.z);
        VertexConsumer v = buffers.getBuffer(MARK);
        ring(v, poses, outer, impact ? .10 : .055, alpha, 0, 64);
        if (!impact) {
            // The growing inner arc displays charge while the outer circle
            // remains stable. It remains visible with Minimal particles.
            ring(v, poses, ring * .80, .035, 170, -Math.PI / 2, Math.max(1, (int) (p * 64)));
        }
        poses.popPose();
    }

    private static void ring(VertexConsumer v, PoseStack p, double radius, double width,
                             int alpha, double offset, int segments) {
        for (int n = 0; n < segments; n++) {
            double a = offset + n * Math.PI / 32;
            double b = a + Math.PI / 32;
            vertex(v, p, Math.cos(a) * (radius + width), Math.sin(a) * (radius + width), alpha, 0, 0);
            vertex(v, p, Math.cos(a) * (radius - width), Math.sin(a) * (radius - width), alpha, 0, 1);
            vertex(v, p, Math.cos(b) * (radius - width), Math.sin(b) * (radius - width), alpha, 1, 1);
            vertex(v, p, Math.cos(b) * (radius + width), Math.sin(b) * (radius + width), alpha, 1, 0);
        }
    }

    private static void vertex(VertexConsumer v, PoseStack p, double x, double z, int alpha, float u, float t) {
        v.addVertex(p.last().pose(), (float) x, 0, (float) z).setColor(238, 168, 74, alpha)
                .setUv(u, t).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(p.last(), 0, 1, 0);
    }

    static void finish(MultiBufferSource.BufferSource buffers) {
        buffers.endBatch(MARK);
        // The anvil's item material is cutout. Do not flush other world
        // buffers here: their stage and transparency ordering are owned by Minecraft.
        buffers.endBatch(Sheets.cutoutBlockSheet());
    }

    private CrushVisualRenderer() {}
}
