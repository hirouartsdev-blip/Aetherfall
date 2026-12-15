package dev.arcanum.irons.mixin.client.armedguard;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.arcanum.irons.client.armedguard.ArmedGuardWrist;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** Capture the chest before PlayerAnimator applies arm bend and held-item offsets. */
@Mixin(ItemInHandLayer.class)
public abstract class ItemLayerGuardWristMixin {
    @WrapMethod(method = "renderArmWithItem")
    private void arcanum$nativeGuardWrist(LivingEntity entity, ItemStack stack, ItemDisplayContext context,
            HumanoidArm arm, PoseStack pose, MultiBufferSource buffers, int light, Operation<Void> original) {
        try (var scope = ArmedGuardWrist.begin(entity, stack, arm, pose)) {
            original.call(entity, stack, context, arm, pose, buffers, light);
        }
    }
}
