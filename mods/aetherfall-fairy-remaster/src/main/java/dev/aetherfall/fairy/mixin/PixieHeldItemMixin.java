package dev.aetherfall.fairy.mixin;

import com.iafenvoy.iceandfire.entity.PixieEntity;
import com.iafenvoy.iceandfire.render.entity.PixieEntityRenderer;
import com.iafenvoy.iceandfire.render.entity.feature.PixieItemFeatureRenderer;
import com.iafenvoy.iceandfire.render.model.PixieModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Moves only the display of the native held stack onto the animated right hand. */
@Mixin(value = PixieItemFeatureRenderer.class, remap = false)
public abstract class PixieHeldItemMixin {
    @Shadow @Final private PixieEntityRenderer renderer;

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILcom/iafenvoy/iceandfire/entity/PixieEntity;FFFFFF)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void aetherfall$renderAtHand(PoseStack pose, MultiBufferSource buffers, int light,
            PixieEntity entity, float limbSwing, float limbSwingAmount, float partialTicks,
            float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        ItemStack stack = entity.getMainHandItem();
        if (!stack.isEmpty()) {
            PixieModel model = renderer.getModel();
            pose.pushPose();
            model.Body.translateAndRotate(pose);
            model.Right_Arm.translateAndRotate(pose);
            pose.translate(0, 10F / 16F, -0.05F);
            pose.mulPose(Axis.XP.rotationDegrees(200));
            pose.mulPose(Axis.YP.rotationDegrees(180));
            Minecraft client = Minecraft.getInstance();
            client.getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light,
                    OverlayTexture.NO_OVERLAY, pose, buffers, client.level, 0);
            pose.popPose();
        }
        ci.cancel();
    }
}
