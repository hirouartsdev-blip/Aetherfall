package dev.arcanum.irons.nativeportal.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.arcanum.irons.nativeportal.PortalSizeCarrier;
import io.redspace.ironsspellbooks.entity.spells.portal.PortalEntity;
import io.redspace.ironsspellbooks.entity.spells.portal.PortalRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Applies only to tagged native PortalSpell entities, never shared frame/block render calls. */
@Mixin(value = PortalRenderer.class, remap = false)
public abstract class PortalSizeRendererMixin {
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target =
                    "Lio/redspace/ironsspellbooks/entity/spells/portal/PortalRenderer;renderPortal(Lio/redspace/ironsspellbooks/entity/spells/portal/PortalRenderer$PortalType;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IFZI)V"), remap = false)
    private void arcanum$renderOpening(PortalRenderer.PortalType type, PoseStack pose, MultiBufferSource buffer,
                                        int tick, float partialTick, boolean round, int color, Operation<Void> original,
                                        @Local(argsOnly = true) Entity entity) {
        if (entity instanceof PortalEntity && entity instanceof PortalSizeCarrier carrier && carrier.arcanum$isTunedPortal()) {
            pose.pushPose();
            float size = carrier.arcanum$getPortalSize();
            pose.scale(size, size, size);
            try { original.call(type, pose, buffer, tick, partialTick, round, color); }
            finally { pose.popPose(); }
        } else original.call(type, pose, buffer, tick, partialTick, round, color);
    }
}
