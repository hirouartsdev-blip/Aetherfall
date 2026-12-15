package dev.arcanum.irons.mixin.client.armedguard;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.arcanum.irons.client.armedguard.ArmedGuardWrist;
import dev.arcanum.irons.client.armedguard.ArmedGuardFirstPerson;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Run after the actual native display transform, rather than guessing or applying that display twice. */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererGuardWristMixin {
    @Inject(method = "render", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V", shift = At.Shift.AFTER))
    private void arcanum$finalGuardBlade(ItemStack stack, ItemDisplayContext context, boolean left,
            PoseStack pose, MultiBufferSource buffers, int light, int overlay, BakedModel model, CallbackInfo callback) {
        ArmedGuardWrist.apply(stack, context, pose, model);
        ArmedGuardFirstPerson.applyWeapon(stack, context, pose, model);
    }

    @Inject(method = "renderModelLists", at = @At("HEAD"))
    private void arcanum$measureNativeBladeDraw(BakedModel model, ItemStack stack, int light, int overlay,
            PoseStack pose, VertexConsumer vertices, CallbackInfo callback) {
        ArmedGuardWrist.traceDraw(stack, pose, model);
    }
}
