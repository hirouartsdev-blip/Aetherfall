package dev.arcanum.irons.mixin.client.manacolor;

import dev.arcanum.irons.client.color.FireballManaTextureAdapter;
import io.redspace.ironsspellbooks.entity.spells.fireball.FireballRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Reuses Iron's model, animation, lighting, and frame selection; only the two texture inputs change. */
@Mixin(value = FireballRenderer.class, remap = false)
public abstract class FireballRendererManaColorMixin {
    @Inject(method = "getTextureLocation(Lnet/minecraft/world/entity/projectile/Projectile;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$manaCoreTexture(Projectile projectile, CallbackInfoReturnable<ResourceLocation> result) {
        result.setReturnValue(FireballManaTextureAdapter.textureFor(projectile, result.getReturnValue()));
    }

    @Inject(method = "getFireTextureLocation(Lnet/minecraft/world/entity/projectile/Projectile;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$manaFlameFrame(Projectile projectile, CallbackInfoReturnable<ResourceLocation> result) {
        result.setReturnValue(FireballManaTextureAdapter.textureFor(projectile, result.getReturnValue()));
    }
}
