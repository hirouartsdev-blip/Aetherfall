package dev.arcanum.visualbridge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.redspace.ironsspellbooks.entity.spells.spectral_hammer.SpectralHammerModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Ars CRUSH presentation adapted from Iron's Spectral Hammer intent.
 * Its native spell targets mineable blocks, so creature damage remains Ars'
 * existing action; no native hammer entity or mining spell is instantiated.
 */
final class CrushVisualRenderer {
    private static final RenderType MARK = RenderType.entityTranslucent(
            ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png"));
    private static final RenderType HEAD = material("iron_block");
    private static final RenderType HANDLE = material("dark_oak_log");
    private static final RenderType COLLAR = material("gold_block");
    private static final ResourceLocation IRON_RUNE = SpectralHammerModel.textureResource;
    private static final RenderType RUNE = RenderType.entityCutoutNoCull(IRON_RUNE);

    private static RenderType material(String block) {
        return RenderType.entitySolid(ResourceLocation.withDefaultNamespace("textures/block/" + block + ".png"));
    }

    static void mass(Minecraft mc, PoseStack poses, MultiBufferSource buffers, Vec3 camera,
                     Vec3 target, double bottom, double progress) {
        if (!Double.isFinite(bottom) || !Double.isFinite(progress)) return;
        double p = Mth.clamp(progress, 0, 1);
        poses.pushPose();
        poses.translate(target.x - camera.x, bottom - camera.y, target.z - camera.z);
        poses.mulPose(Axis.YP.rotationDegrees(35));
        // Pivot at the head. The existing FALL trajectory owns vertical travel;
        // this small settling swing ends with the head's bottom exactly at contact.
        poses.translate(0, .34, 0);
        poses.mulPose(Axis.ZP.rotationDegrees((float) (-20 * (1 - p) * (1 - p))));
        poses.translate(0, -.34, 0);
        int light = LightTexture.pack(12, 12);
        cuboid(buffers.getBuffer(HEAD), poses, -.84F, 0, -.43F, .84F, .68F, .43F, light);
        cuboid(buffers.getBuffer(HANDLE), poses, -.12F, .54F, -.12F, .12F, 2.05F, .12F, light);
        VertexConsumer gold = buffers.getBuffer(COLLAR);
        cuboid(gold, poses, -.18F, .64F, -.18F, .18F, .83F, .18F, light);
        cuboid(gold, poses, -.17F, 1.91F, -.17F, .17F, 2.12F, .17F, light);
        // Reuse the original Iron's atlas for small head inlays, not its whole
        // energySwirl layer. Missing versions keep a solid, recognizable hammer.
        if (mc.getResourceManager().getResource(IRON_RUNE).isPresent()) {
            VertexConsumer rune = buffers.getBuffer(RUNE);
            face(rune, poses, new Vec3(-.17, .18, .432), new Vec3(.17, .18, .432),
                    new Vec3(.17, .52, .432), new Vec3(-.17, .52, .432), new Vec3(0, 0, 1),
                    0, 0, 1, 1, LightTexture.FULL_BRIGHT, 255);
            face(rune, poses, new Vec3(.17, .18, -.432), new Vec3(-.17, .18, -.432),
                    new Vec3(-.17, .52, -.432), new Vec3(.17, .52, -.432), new Vec3(0, 0, -1),
                    0, 0, 1, 1, LightTexture.FULL_BRIGHT, 255);
        }
        poses.popPose();
    }

    private static void cuboid(VertexConsumer v, PoseStack poses, float x0, float y0, float z0,
                               float x1, float y1, float z1, int light) {
        face(v, poses, new Vec3(x0, y0, z1), new Vec3(x1, y0, z1), new Vec3(x1, y1, z1),
                new Vec3(x0, y1, z1), new Vec3(0, 0, 1), 0, 1, 1, 0, light, 235);
        face(v, poses, new Vec3(x1, y0, z0), new Vec3(x0, y0, z0), new Vec3(x0, y1, z0),
                new Vec3(x1, y1, z0), new Vec3(0, 0, -1), 0, 1, 1, 0, light, 220);
        face(v, poses, new Vec3(x1, y0, z1), new Vec3(x1, y0, z0), new Vec3(x1, y1, z0),
                new Vec3(x1, y1, z1), new Vec3(1, 0, 0), 0, 1, 1, 0, light, 205);
        face(v, poses, new Vec3(x0, y0, z0), new Vec3(x0, y0, z1), new Vec3(x0, y1, z1),
                new Vec3(x0, y1, z0), new Vec3(-1, 0, 0), 0, 1, 1, 0, light, 205);
        face(v, poses, new Vec3(x0, y1, z1), new Vec3(x1, y1, z1), new Vec3(x1, y1, z0),
                new Vec3(x0, y1, z0), new Vec3(0, 1, 0), 0, 1, 1, 0, light, 255);
        face(v, poses, new Vec3(x0, y0, z0), new Vec3(x1, y0, z0), new Vec3(x1, y0, z1),
                new Vec3(x0, y0, z1), new Vec3(0, -1, 0), 0, 1, 1, 0, light, 180);
    }

    private static void face(VertexConsumer v, PoseStack poses, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             Vec3 normal, float u0, float v0, float u1, float v1, int light, int shade) {
        surfaceVertex(v, poses, a, u0, v0, normal, light, shade);
        surfaceVertex(v, poses, b, u1, v0, normal, light, shade);
        surfaceVertex(v, poses, c, u1, v1, normal, light, shade);
        surfaceVertex(v, poses, d, u0, v1, normal, light, shade);
    }

    private static void surfaceVertex(VertexConsumer v, PoseStack poses, Vec3 point, float u, float t,
                                      Vec3 normal, int light, int shade) {
        v.addVertex(poses.last().pose(), (float) point.x, (float) point.y, (float) point.z)
                .setColor(shade, shade, shade, 255).setUv(u, t)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(poses.last(), (float) normal.x, (float) normal.y, (float) normal.z);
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
        buffers.endBatch(HEAD);
        buffers.endBatch(HANDLE);
        buffers.endBatch(COLLAR);
        buffers.endBatch(RUNE);
    }

    private CrushVisualRenderer() {}
}
