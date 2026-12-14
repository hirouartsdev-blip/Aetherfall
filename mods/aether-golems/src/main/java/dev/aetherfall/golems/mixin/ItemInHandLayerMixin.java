package dev.aetherfall.golems.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.aetherfall.golems.client.StaffPose;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Item na mão em terceira pessoa: enquanto conjura com o cajado e o braço está à frente, o cajado aponta para a
 * frente (seguindo o braço), e a posição de verdade da ponta fica guardada para o círculo mágico nascer ali.
 */
@Mixin(ItemInHandLayer.class)
public abstract class ItemInHandLayerMixin {

    /** Primeira pessoa: o Player Animator desenha o corpo; o item dele some (o cajado de verdade é o que nós desenhamos). */
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void aethergolems$hideFirstPerson(LivingEntity e, ItemStack stack, ItemDisplayContext ctx, HumanoidArm arm, PoseStack ps,
                                              MultiBufferSource buf, int light, CallbackInfo ci) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (e == mc.player && mc.options.getCameraType().isFirstPerson() && dev.aetherfall.golems.client.LevitateClient.ownHands(mc.player))
            ci.cancel();
    }

    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
            shift = At.Shift.AFTER))
    private void aethergolems$afterHand(LivingEntity e, ItemStack stack, ItemDisplayContext ctx, HumanoidArm arm, PoseStack ps,
                                        MultiBufferSource buf, int light, CallbackInfo ci) {
        StaffPose.captureHand(e, stack, arm, ps);
    }

    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void aethergolems$beforeItem(LivingEntity e, ItemStack stack, ItemDisplayContext ctx, HumanoidArm arm, PoseStack ps,
                                         MultiBufferSource buf, int light, CallbackInfo ci) {
        StaffPose.tiltItem(e, stack, ctx, arm, ps);
    }
}
