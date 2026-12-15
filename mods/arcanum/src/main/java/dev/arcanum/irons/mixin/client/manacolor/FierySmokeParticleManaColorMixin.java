package dev.arcanum.irons.mixin.client.manacolor;

import dev.arcanum.irons.client.color.ManaFireballTrailParticleAtlasCache;
import dev.arcanum.irons.manacolor.ManaFireballTrailColorContext;
import dev.arcanum.irons.manacolor.ManaFireballTrailParticleCarrier;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Reuses native animation/mirroring; scoped fire sprites share compact RGB rows. */
@Mixin(value = {io.redspace.ironsspellbooks.particle.FierySmokeParticle.class,
        io.redspace.ironsspellbooks.particle.DragonFireParticle.class,
        io.redspace.ironsspellbooks.particle.EmberParticle.class}, remap = false)
public abstract class FierySmokeParticleManaColorMixin extends TextureSheetParticle implements ManaFireballTrailParticleCarrier {
    @Unique private int arcanum$trailRgb = -1;
    @Unique private ManaFireballTrailParticleAtlasCache.ColorSlot arcanum$slot;

    protected FierySmokeParticleManaColorMixin(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
    }

    @Override public int arcanum$getTrailRgb() { return arcanum$trailRgb; }

    @Inject(method = "<init>(Lnet/minecraft/client/multiplayer/ClientLevel;DDDLnet/minecraft/client/particle/SpriteSet;DDD)V",
            at = @At("TAIL"), remap = false)
    private void arcanum$captureTrailColor(ClientLevel level, double x, double y, double z,
                                           SpriteSet sprites, double xd, double yd, double zd, CallbackInfo ci) {
        arcanum$trailRgb = ManaFireballTrailColorContext.currentRgbOrAbsent();
        if (arcanum$trailRgb >= 0) arcanum$slot = ManaFireballTrailParticleAtlasCache.acquire(arcanum$trailRgb, sprite);
    }

    @Inject(method = "getRenderType()Lnet/minecraft/client/particle/ParticleRenderType;",
            at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$selectPrivateColorAtlas(CallbackInfoReturnable<ParticleRenderType> cir) {
        if (arcanum$slot != null) cir.setReturnValue(arcanum$slot.renderType(
                cir.getReturnValue() == ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT));
    }

    @Inject(method = {"getU0()F", "getU1()F"}, at = @At("RETURN"), cancellable = true, remap = false)
    private void arcanum$compactU(CallbackInfoReturnable<Float> result) {
        if (arcanum$slot != null) result.setReturnValue(arcanum$slot.u(sprite, result.getReturnValueF()));
    }

    @Override protected float getV0() { return arcanum$slot == null ? super.getV0() : arcanum$slot.v(sprite, super.getV0()); }
    @Override protected float getV1() { return arcanum$slot == null ? super.getV1() : arcanum$slot.v(sprite, super.getV1()); }
}
