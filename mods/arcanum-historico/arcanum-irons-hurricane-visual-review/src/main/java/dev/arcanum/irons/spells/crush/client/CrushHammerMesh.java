package dev.arcanum.irons.spells.crush.client;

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

/** Solid Arcanum hammer; Minecraft materials and Iron's rune atlas remain external resources. */
final class CrushHammerMesh {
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

    /** The dispatcher already translated to the frozen mark. Bottom is in unscaled world units. */
    static void mass(PoseStack poses, MultiBufferSource buffers, double bottom, float size, double progress) {
        if (!Double.isFinite(bottom) || !Float.isFinite(size) || size <= 0 || !Double.isFinite(progress)) return;
        double p = Mth.clamp(progress, 0, 1);
        poses.pushPose();
        poses.translate(0, bottom, 0);
        // Scale only the body, after the fall/contact translation. Size never multiplies target height.
        poses.scale(size, size, size);
        poses.mulPose(Axis.YP.rotationDegrees(35));
        poses.translate(0, .34, 0);
        poses.mulPose(Axis.ZP.rotationDegrees((float) (-20 * (1 - p) * (1 - p))));
        poses.translate(0, -.34, 0);
        int light = LightTexture.pack(12, 12);
        cuboid(buffers.getBuffer(HEAD), poses, -.84F, 0, -.43F, .84F, .68F, .43F, light);
        cuboid(buffers.getBuffer(HANDLE), poses, -.12F, .54F, -.12F, .12F, 2.05F, .12F, light);
        VertexConsumer gold = buffers.getBuffer(COLLAR);
        cuboid(gold, poses, -.18F, .64F, -.18F, .18F, .83F, .18F, light);
        cuboid(gold, poses, -.17F, 1.91F, -.17F, .17F, 2.12F, .17F, light);
        if (Minecraft.getInstance().getResourceManager().getResource(IRON_RUNE).isPresent()) {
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

    /** The outer edge is exactly the server escape radius; no cosmetic radius or global scale applies. */
    static void mark(PoseStack poses, MultiBufferSource buffers, float radius, double progress, boolean impact) {
        if (!Float.isFinite(radius) || radius <= 0 || !Double.isFinite(progress)) return;
        double p = Mth.clamp(progress, 0, 1);
        int alpha = impact ? (int) (230 * (1 - p)) : 215;
        poses.pushPose();
        poses.translate(0, .07, 0);
        VertexConsumer vertices = buffers.getBuffer(MARK);
        ring(vertices, poses, radius, impact ? .10 : .055, alpha, 0, 64);
        if (!impact) ring(vertices, poses, radius * .80, .035, 170,
                -Math.PI / 2, Math.max(1, (int) (p * 64)));
        poses.popPose();
    }

    private static void cuboid(VertexConsumer vertices, PoseStack poses, float x0, float y0, float z0,
                               float x1, float y1, float z1, int light) {
        face(vertices, poses, new Vec3(x0, y0, z1), new Vec3(x1, y0, z1), new Vec3(x1, y1, z1),
                new Vec3(x0, y1, z1), new Vec3(0, 0, 1), 0, 1, 1, 0, light, 235);
        face(vertices, poses, new Vec3(x1, y0, z0), new Vec3(x0, y0, z0), new Vec3(x0, y1, z0),
                new Vec3(x1, y1, z0), new Vec3(0, 0, -1), 0, 1, 1, 0, light, 220);
        face(vertices, poses, new Vec3(x1, y0, z1), new Vec3(x1, y0, z0), new Vec3(x1, y1, z0),
                new Vec3(x1, y1, z1), new Vec3(1, 0, 0), 0, 1, 1, 0, light, 205);
        face(vertices, poses, new Vec3(x0, y0, z0), new Vec3(x0, y0, z1), new Vec3(x0, y1, z1),
                new Vec3(x0, y1, z0), new Vec3(-1, 0, 0), 0, 1, 1, 0, light, 205);
        face(vertices, poses, new Vec3(x0, y1, z1), new Vec3(x1, y1, z1), new Vec3(x1, y1, z0),
                new Vec3(x0, y1, z0), new Vec3(0, 1, 0), 0, 1, 1, 0, light, 255);
        face(vertices, poses, new Vec3(x0, y0, z0), new Vec3(x1, y0, z0), new Vec3(x1, y0, z1),
                new Vec3(x0, y0, z1), new Vec3(0, -1, 0), 0, 1, 1, 0, light, 180);
    }

    private static void face(VertexConsumer vertices, PoseStack poses, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             Vec3 normal, float u0, float v0, float u1, float v1, int light, int shade) {
        surfaceVertex(vertices, poses, a, u0, v0, normal, light, shade);
        surfaceVertex(vertices, poses, b, u1, v0, normal, light, shade);
        surfaceVertex(vertices, poses, c, u1, v1, normal, light, shade);
        surfaceVertex(vertices, poses, d, u0, v1, normal, light, shade);
    }

    private static void surfaceVertex(VertexConsumer vertices, PoseStack poses, Vec3 point, float u, float v,
                                      Vec3 normal, int light, int shade) {
        vertices.addVertex(poses.last().pose(), (float) point.x, (float) point.y, (float) point.z)
                .setColor(shade, shade, shade, 255).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(poses.last(), (float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static void ring(VertexConsumer vertices, PoseStack poses, double outerRadius, double width,
                             int alpha, double offset, int segments) {
        double innerRadius = Math.max(0, outerRadius - width);
        for (int n = 0; n < segments; n++) {
            double a = offset + n * Math.PI / 32;
            double b = a + Math.PI / 32;
            markVertex(vertices, poses, Math.cos(a) * outerRadius, Math.sin(a) * outerRadius, alpha, 0, 0);
            markVertex(vertices, poses, Math.cos(a) * innerRadius, Math.sin(a) * innerRadius, alpha, 0, 1);
            markVertex(vertices, poses, Math.cos(b) * innerRadius, Math.sin(b) * innerRadius, alpha, 1, 1);
            markVertex(vertices, poses, Math.cos(b) * outerRadius, Math.sin(b) * outerRadius, alpha, 1, 0);
        }
    }

    private static void markVertex(VertexConsumer vertices, PoseStack poses, double x, double z,
                                   int alpha, float u, float v) {
        vertices.addVertex(poses.last().pose(), (float) x, 0, (float) z)
                .setColor(238, 168, 74, alpha).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(poses.last(), 0, 1, 0);
    }

    private CrushHammerMesh() { }
}
