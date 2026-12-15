package dev.arcanum.irons.mixin.client.manacolor;

import dev.arcanum.irons.client.color.ManaFireballTrailParticleAtlasCache;
import dev.arcanum.irons.manacolor.ManaFireballTrailColorContext;
import dev.arcanum.irons.manacolor.ManaFireballTrailParticleCarrier;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds scoped owner color to Iron's sprite animation without changing the particle atlas or its frames. */
@Mixin(value = io.redspace.ironsspellbooks.particle.FierySmokeParticle.class, remap = false)
public abstract class FierySmokeParticleManaColorMixin implements ManaFireballTrailParticleCarrier {
    @Unique private int arcanum$trailRgb = -1;

    @Override public int arcanum$getTrailRgb() { return arcanum$trailRgb; }

    @Inject(method = "<init>(Lnet/minecraft/client/multiplayer/ClientLevel;DDDLnet/minecraft/client/particle/SpriteSet;DDD)V",
            at = @At("TAIL"), remap = false)
    private void arcanum$captureTrailColor(ClientLevel level, double x, double y, double z,
                                           SpriteSet sprites, double xd, double yd, double zd, CallbackInfo ci) {
        arcanum$trailRgb = ManaFireballTrailColorContext.currentRgbOrAbsent();
    }

    @Inject(method = "getRenderType()Lnet/minecraft/client/particle/ParticleRenderType;",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void arcanum$selectPrivateColorAtlas(CallbackInfoReturnable<ParticleRenderType> cir) {
        if (arcanum$trailRgb < 0) return;
        ParticleRenderType renderType = ManaFireballTrailParticleAtlasCache.renderType(arcanum$trailRgb);
        if (renderType != null) cir.setReturnValue(renderType);
    }
}
