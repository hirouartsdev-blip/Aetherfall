package dev.arcanum.irons.mixin.client.manacolor;

import dev.arcanum.irons.client.color.CometManaTextureAdapter;
import io.redspace.ironsspellbooks.entity.spells.comet.CometRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps Comet's own animation and model, swapping only its original texture inputs. */
@Mixin(value = CometRenderer.class, remap = false)
public abstract class CometRendererManaColorMixin {
    @Inject(method = "getTextureLocation(Lnet/minecraft/world/entity/projectile/Projectile;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$manaCometCore(Projectile projectile, CallbackInfoReturnable<ResourceLocation> result) {
        result.setReturnValue(CometManaTextureAdapter.textureFor(projectile, result.getReturnValue()));
    }

    @Inject(method = "getFireTextureLocation(Lnet/minecraft/world/entity/projectile/Projectile;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$manaCometFlameFrame(Projectile projectile, CallbackInfoReturnable<ResourceLocation> result) {
        result.setReturnValue(CometManaTextureAdapter.textureFor(projectile, result.getReturnValue()));
    }
}
