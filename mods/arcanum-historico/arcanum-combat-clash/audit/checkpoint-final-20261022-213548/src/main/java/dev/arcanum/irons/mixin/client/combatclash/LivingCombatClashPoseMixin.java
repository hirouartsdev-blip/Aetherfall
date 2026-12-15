package dev.arcanum.irons.mixin.client.combatclash;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.arcanum.irons.client.combatclash.CombatClashPose;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After the complete mob setupAnim, including zombie/skeleton subclasses that replace arm rotations. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingCombatClashPoseMixin {
    @Shadow protected EntityModel<?> model;

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V", shift = At.Shift.AFTER))
    private void arcanum$clashHumanoid(LivingEntity entity, float yaw, float partialTick, PoseStack stack,
            MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (!(entity instanceof Player) && model instanceof HumanoidModel<?> humanoid)
            CombatClashPose.applyHumanoid(humanoid, entity, partialTick);
    }
}
