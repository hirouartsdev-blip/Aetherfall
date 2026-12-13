package dev.aetherfall.lwe.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.NpcBobber;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Boia e linha do pescador NPC. A boia usa a textura do anzol do próprio Minecraft (referenciada, não copiada); a linha
 * sai da ponta da vara (na frente das mãos do NPC) e faz uma barriga até a boia, como a do jogador.
 */
final class NpcBobberRenderer extends EntityRenderer<NpcBobber> {
    private static final ResourceLocation TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/fishing_hook.png");
    private static final RenderType TYPE = RenderType.entityCutout(TEXTURE);

    NpcBobberRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(NpcBobber b, float yaw, float partial, PoseStack pose, MultiBufferSource buf, int light) {
        pose.pushPose();
        pose.pushPose();
        pose.scale(0.5f, 0.5f, 0.5f);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        PoseStack.Pose last = pose.last();
        VertexConsumer vc = buf.getBuffer(TYPE);
        quad(vc, last, light, 0f, 0, 0, 0);
        quad(vc, last, light, 1f, 0, 1, 0);
        quad(vc, last, light, 1f, 1, 1, 1);
        quad(vc, last, light, 0f, 1, 0, 1);
        pose.popPose();

        CivilianBody owner = b.owner();
        if (owner != null) {
            // Ponta da vara: na frente das mãos, um pouco acima delas (a vara aponta para a água).
            float bodyYaw = Mth.lerp(partial, owner.yBodyRotO, owner.yBodyRot) * Mth.DEG_TO_RAD;
            double fwd = 0.35 + owner.getBbWidth() * 1.2, up = owner.getBbHeight() * 0.72;
            Vec3 base = owner.getPosition(partial);
            Vec3 tip = base.add(-Mth.sin(bodyYaw) * fwd, up, Mth.cos(bodyYaw) * fwd);
            Vec3 at = b.getPosition(partial).add(0, 0.25, 0);
            float dx = (float) (tip.x - at.x), dy = (float) (tip.y - at.y), dz = (float) (tip.z - at.z);
            VertexConsumer line = buf.getBuffer(RenderType.lineStrip());
            PoseStack.Pose p = pose.last();
            for (int i = 0; i <= 16; i++) {
                stringVertex(dx, dy, dz, line, p, i / 16f, (i + 1) / 16f);
            }
        }
        pose.popPose();
        super.render(b, yaw, partial, pose, buf, light);
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose pose, int light, float x, int y, int u, int v) {
        vc.addVertex(pose, x - 0.5f, y - 0.5f, 0f).setColor(255, 255, 255, 255).setUv(u, 1 - v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 1f, 0f);
    }

    /** Um ponto da linha, com a mesma barriga (parábola) da linha do jogador. */
    private static void stringVertex(float dx, float dy, float dz, VertexConsumer vc, PoseStack.Pose pose, float t, float tNext) {
        float x = dx * t, y = dy * (t * t + t) * 0.5f + 0.25f, z = dz * t;
        float nx = dx * tNext - x, ny = dy * (tNext * tNext + tNext) * 0.5f + 0.25f - y, nz = dz * tNext - z;
        float len = Mth.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-6f) len = 1;
        vc.addVertex(pose, x, y, z).setColor(0, 0, 0, 255).setNormal(pose, nx / len, ny / len, nz / len);
    }

    @Override
    public ResourceLocation getTextureLocation(NpcBobber b) {
        return TEXTURE;
    }
}
