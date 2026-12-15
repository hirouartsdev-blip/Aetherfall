package dev.arcanum.visualbridge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.arcanum.visualbridge.common.entity.BastionPlateEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Renders the server-authored Bastion collision box without changing its dimensions. */
public final class BastionPlateRenderer extends EntityRenderer<BastionPlateEntity> {
    private static final ResourceLocation SIDE_TEXTURE = ResourceLocation.withDefaultNamespace(
            "textures/block/polished_basalt_side.png");
    private static final ResourceLocation TOP_TEXTURE = ResourceLocation.withDefaultNamespace(
            "textures/block/polished_basalt_top.png");
    private static final ResourceLocation WARNING_TEXTURE = ResourceLocation.withDefaultNamespace(
            "textures/block/white_concrete.png");
    private static final ResourceLocation[] DAMAGE_TEXTURES = new ResourceLocation[10];
    private static final int[][] STRATA_TINT = {
            {246, 243, 235}, {237, 239, 241}, {243, 240, 232}, {239, 241, 240}
    };
    private static final float MAX_DIMENSION = 8.0F;
    private static final float DECAL_OFFSET = 0.002F;

    static {
        for (int stage = 0; stage < DAMAGE_TEXTURES.length; stage++) {
            DAMAGE_TEXTURES[stage] = ResourceLocation.withDefaultNamespace(
                    "textures/block/destroy_stage_" + stage + ".png");
        }
    }

    public BastionPlateRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(BastionPlateEntity entity) {
        return SIDE_TEXTURE;
    }

    @Override
    public void render(BastionPlateEntity entity, float yaw, float partialTick,
                       PoseStack poses, MultiBufferSource buffers, int packedLight) {
        if (!valid(entity)) return;

        int phase = entity.phase();
        if (phase == BastionPlateEntity.WARNING) {
            renderWarning(entity, poses, buffers);
        } else if ((phase == BastionPlateEntity.GROWING || phase == BastionPlateEntity.HOLD)
                && entity.solid()) {
            renderPlate(entity, poses, buffers, packedLight);
        }
        // CRUMBLE deliberately draws no body: the server has already disabled collision.
        super.render(entity, yaw, partialTick, poses, buffers, packedLight);
    }

    private static boolean valid(BastionPlateEntity entity) {
        float width = entity.collisionWidth();
        float height = entity.collisionHeight();
        float targetHeight = entity.targetHeight();
        float health = entity.healthFraction();
        return !entity.isRemoved()
                && Double.isFinite(entity.getX()) && Double.isFinite(entity.getY()) && Double.isFinite(entity.getZ())
                && Float.isFinite(width) && width > 0 && width <= MAX_DIMENSION
                && Float.isFinite(height) && height >= 0 && height <= MAX_DIMENSION
                && Float.isFinite(targetHeight) && targetHeight > 0 && targetHeight <= MAX_DIMENSION
                && height <= targetHeight + 1.0e-4F
                && Float.isFinite(health) && health >= 0 && health <= 1
                && (entity.phase() == BastionPlateEntity.WARNING
                    || entity.phase() == BastionPlateEntity.GROWING
                    || entity.phase() == BastionPlateEntity.HOLD
                    || entity.phase() == BastionPlateEntity.CRUMBLE);
    }

    private static void renderWarning(BastionPlateEntity entity, PoseStack poses, MultiBufferSource buffers) {
        float half = entity.collisionWidth() * 0.5F;
        float line = Math.min(0.045F, half * 0.08F);
        float y = 0.028F;
        VertexConsumer vertices = buffers.getBuffer(RenderType.entityTranslucent(WARNING_TEXTURE));
        PoseStack.Pose pose = poses.last();
        int fullBright = LightTexture.FULL_BRIGHT;

        // Four inward-facing bars make the exact square footprint visible without
        // drawing a false vertical wall during the warning phase.
        quad(vertices, pose, fullBright, 0, 1, 0, 250, 250, 244, 220,
                -half, y, -half, 0, 0,
                -half, y, -half + line, 0, 1,
                half, y, -half + line, 1, 1,
                half, y, -half, 1, 0);
        quad(vertices, pose, fullBright, 0, 1, 0, 250, 250, 244, 220,
                -half, y, half - line, 0, 0,
                -half, y, half, 0, 1,
                half, y, half, 1, 1,
                half, y, half - line, 1, 0);
        quad(vertices, pose, fullBright, 0, 1, 0, 250, 250, 244, 220,
                -half, y, -half + line, 0, 0,
                -half, y, half - line, 0, 1,
                -half + line, y, half - line, 1, 1,
                -half + line, y, -half + line, 1, 0);
        quad(vertices, pose, fullBright, 0, 1, 0, 250, 250, 244, 220,
                half - line, y, -half + line, 0, 0,
                half - line, y, half - line, 0, 1,
                half, y, half - line, 1, 1,
                half, y, -half + line, 1, 0);
    }

    private static void renderPlate(BastionPlateEntity entity, PoseStack poses,
                                    MultiBufferSource buffers, int packedLight) {
        float half = entity.collisionWidth() * 0.5F;
        float height = entity.collisionHeight();
        if (!Float.isFinite(half) || half <= 0 || !Float.isFinite(height) || height <= 0) return;

        VertexConsumer sides = buffers.getBuffer(RenderType.entitySolid(SIDE_TEXTURE));
        PoseStack.Pose pose = poses.last();

        // Split only the surface shading/UVs into bands. Every vertex remains on
        // the exact collision AABB; the layers do not add physical thickness.
        int bands = Mth.clamp(Mth.ceil(height), 1, 4);
        for (int band = 0; band < bands; band++) {
            float y0 = height * band / bands;
            float y1 = height * (band + 1) / bands;
            float vBottom = 1.0F - y0 / height;
            float vTop = 1.0F - y1 / height;
            int[] tint = STRATA_TINT[band % STRATA_TINT.length];
            renderSideBand(sides, pose, packedLight, tint, half, y0, y1, vBottom, vTop);
        }
        renderBottom(sides, pose, packedLight, half);
        // Dynamic entity RenderTypes may share a backing buffer. Finish every
        // side vertex before requesting the top material (which can flush it).
        renderTop(buffers.getBuffer(RenderType.entitySolid(TOP_TEXTURE)), pose, packedLight, half, height);

        int stage = damageStage(entity.healthFraction());
        if (stage >= 0) {
            VertexConsumer cracks = buffers.getBuffer(RenderType.entityCutoutNoCull(DAMAGE_TEXTURES[stage]));
            renderWearOverlay(cracks, pose, packedLight, half, height, stage);
        }
    }

    private static void renderSideBand(VertexConsumer v, PoseStack.Pose pose, int light, int[] tint,
                                       float h, float y0, float y1, float vBottom, float vTop) {
        // -Z face, counter-clockwise when viewed from outside.
        quad(v, pose, light, 0, 0, -1, tint[0], tint[1], tint[2], 255,
                -h, y0, -h, 0, vBottom, -h, y1, -h, 0, vTop,
                h, y1, -h, 1, vTop, h, y0, -h, 1, vBottom);
        // +Z face.
        quad(v, pose, light, 0, 0, 1, tint[0], tint[1], tint[2], 255,
                -h, y0, h, 1, vBottom, h, y0, h, 0, vBottom,
                h, y1, h, 0, vTop, -h, y1, h, 1, vTop);
        // -X face.
        quad(v, pose, light, -1, 0, 0, tint[0], tint[1], tint[2], 255,
                -h, y0, -h, 0, vBottom, -h, y0, h, 1, vBottom,
                -h, y1, h, 1, vTop, -h, y1, -h, 0, vTop);
        // +X face.
        quad(v, pose, light, 1, 0, 0, tint[0], tint[1], tint[2], 255,
                h, y0, -h, 1, vBottom, h, y1, -h, 1, vTop,
                h, y1, h, 0, vTop, h, y0, h, 0, vBottom);
    }

    private static void renderTop(VertexConsumer top, PoseStack.Pose pose, int light, float h, float height) {
        quad(top, pose, light, 0, 1, 0, 255, 255, 255, 255,
                -h, height, -h, 0, 0, -h, height, h, 0, 1,
                h, height, h, 1, 1, h, height, -h, 1, 0);
    }

    private static void renderBottom(VertexConsumer side, PoseStack.Pose pose, int light, float h) {
        quad(side, pose, light, 0, -1, 0, 239, 239, 235, 255,
                -h, 0, -h, 0, 0, h, 0, -h, 1, 0,
                h, 0, h, 1, 1, -h, 0, h, 0, 1);
    }

    private static int damageStage(float healthFraction) {
        if (!Float.isFinite(healthFraction)) return -1;
        float health = Mth.clamp(healthFraction, 0, 1);
        if (health >= 1) return -1;
        float damage = 1.0F - health;
        return Mth.clamp(Mth.ceil(damage * 10.0F) - 1, 0, 9);
    }

    private static void renderWearOverlay(VertexConsumer v, PoseStack.Pose pose,
                                          int light, float h, float height, int stage) {
        float o = DECAL_OFFSET;
        int red = 205 + stage * 5;
        int green = 194 + stage * 4;
        int blue = 171 + stage * 3;
        // Each face is offset along its outward normal; winding is consistent
        // with the opaque body, while no-cull keeps the decal visible on thin edges.
        quad(v, pose, light, 0, 0, -1, red, green, blue, 255,
                -h, 0, -h - o, 0, 1, -h, height, -h - o, 0, 0,
                h, height, -h - o, 1, 0, h, 0, -h - o, 1, 1);
        quad(v, pose, light, 0, 0, 1, red, green, blue, 255,
                -h, 0, h + o, 1, 1, h, 0, h + o, 0, 1,
                h, height, h + o, 0, 0, -h, height, h + o, 1, 0);
        quad(v, pose, light, -1, 0, 0, red, green, blue, 255,
                -h - o, 0, -h, 0, 1, -h - o, 0, h, 1, 1,
                -h - o, height, h, 1, 0, -h - o, height, -h, 0, 0);
        quad(v, pose, light, 1, 0, 0, red, green, blue, 255,
                h + o, 0, -h, 1, 1, h + o, height, -h, 1, 0,
                h + o, height, h, 0, 0, h + o, 0, h, 0, 1);
        quad(v, pose, light, 0, 1, 0, red, green, blue, 255,
                -h, height + o, -h, 0, 0, -h, height + o, h, 0, 1,
                h, height + o, h, 1, 1, h, height + o, -h, 1, 0);
        quad(v, pose, light, 0, -1, 0, red, green, blue, 255,
                -h, -o, -h, 0, 0, h, -o, -h, 1, 0,
                h, -o, h, 1, 1, -h, -o, h, 0, 1);
    }

    private static void quad(VertexConsumer v, PoseStack.Pose pose, int light,
                             float nx, float ny, float nz, int red, int green, int blue, int alpha,
                             float x0, float y0, float z0, float u0, float t0,
                             float x1, float y1, float z1, float u1, float t1,
                             float x2, float y2, float z2, float u2, float t2,
                             float x3, float y3, float z3, float u3, float t3) {
        vertex(v, pose, light, nx, ny, nz, red, green, blue, alpha, x0, y0, z0, u0, t0);
        vertex(v, pose, light, nx, ny, nz, red, green, blue, alpha, x1, y1, z1, u1, t1);
        vertex(v, pose, light, nx, ny, nz, red, green, blue, alpha, x2, y2, z2, u2, t2);
        vertex(v, pose, light, nx, ny, nz, red, green, blue, alpha, x3, y3, z3, u3, t3);
    }

    private static void vertex(VertexConsumer v, PoseStack.Pose pose, int light,
                               float nx, float ny, float nz, int red, int green, int blue, int alpha,
                               float x, float y, float z, float u, float t) {
        v.addVertex(pose.pose(), x, y, z)
                .setColor(red, green, blue, alpha)
                .setUv(u, t)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, nx, ny, nz);
    }
}
