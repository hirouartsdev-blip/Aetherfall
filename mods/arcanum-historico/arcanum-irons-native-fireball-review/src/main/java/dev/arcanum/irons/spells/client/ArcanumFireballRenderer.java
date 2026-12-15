package dev.arcanum.irons.spells.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.arcanum.irons.spells.ArcanumFireballEntity;
import io.redspace.ironsspellbooks.entity.spells.fireball.FireballRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.Projectile;

/** Uses Iron's baked model and animated textures; size and orientation belong to our projectile. */
public final class ArcanumFireballRenderer extends FireballRenderer {
    public ArcanumFireballRenderer(EntityRendererProvider.Context context) {
        super(context, 1.25F);
    }

    @Override public void render(Projectile projectile, float yaw, float partialTick, PoseStack pose,
                                 MultiBufferSource buffers, int light) {
        float size = projectile instanceof ArcanumFireballEntity fireball ? fireball.sizeMultiplier() : 1;
        pose.pushPose();
        // Translate in world units before scaling: increasing both hitbox and art must not double
        // the translation that places the model at the projectile's centre.
        pose.translate(0, projectile.getBbHeight() * 0.5, 0);
        float modelScale = scale * size;
        pose.scale(modelScale, modelScale, modelScale);
        pose.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTick, projectile.yRotO, projectile.getYRot()) + 180));
        pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(partialTick, projectile.xRotO, projectile.getXRot())));
        body.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(projectile))),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.scale(1.15F, 1.15F, 1.15F);
        outline.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(getFireTextureLocation(projectile))),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
