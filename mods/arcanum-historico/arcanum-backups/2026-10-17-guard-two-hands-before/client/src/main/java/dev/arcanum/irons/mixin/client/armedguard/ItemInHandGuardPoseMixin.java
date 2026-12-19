package dev.arcanum.irons.mixin.client.armedguard;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.arcanum.irons.client.armedguard.ArmedGuardPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Vanilla/Better Combat fallback when Punchy yields its first-person draw. */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandGuardPoseMixin {
    @WrapOperation(method = "renderHandsWithItems", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void arcanum$guardExistingHand(ItemInHandRenderer renderer, AbstractClientPlayer player,
            float partialTick, float pitch, InteractionHand hand, float swing, ItemStack stack, float equip,
            PoseStack pose, MultiBufferSource buffers, int light, Operation<Void> original) {
        pose.pushPose();
        ArmedGuardPose.beginFirstPerson();
        try {
            if (hand == InteractionHand.MAIN_HAND) ArmedGuardPose.applyFirstPerson(player, player.getMainArm(), partialTick, pose);
            original.call(renderer, player, partialTick, pitch, hand, swing, stack, equip, pose, buffers, light);
        } finally { ArmedGuardPose.endFirstPerson(); pose.popPose(); }
    }
}
