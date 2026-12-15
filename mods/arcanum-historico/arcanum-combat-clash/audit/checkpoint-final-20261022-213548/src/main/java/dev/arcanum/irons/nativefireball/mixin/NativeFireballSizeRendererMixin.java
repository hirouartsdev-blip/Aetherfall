package dev.arcanum.irons.nativefireball.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.arcanum.irons.nativefireball.NativeFireballTuningCarrier;
import io.redspace.ironsspellbooks.entity.spells.fireball.FireballRenderer;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Scale the existing native model once, after its normal world-space centre translation. */
@Mixin(value = FireballRenderer.class, remap = false)
public abstract class NativeFireballSizeRendererMixin {
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/projectile/Projectile;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V", ordinal = 0),
            remap = false, require = 1)
    private void arcanum$scaleTunedBody(PoseStack pose, float x, float y, float z, Operation<Void> original,
                                      @Local(argsOnly = true, ordinal = 0) Projectile projectile) {
        float size = 1.0F;
        if (projectile instanceof MagicFireball && projectile instanceof NativeFireballTuningCarrier carrier
                && carrier.arcanum$isTunedFireball()) size = carrier.arcanum$getSizeMultiplier();
        original.call(pose, x * size, y * size, z * size);
    }
}
