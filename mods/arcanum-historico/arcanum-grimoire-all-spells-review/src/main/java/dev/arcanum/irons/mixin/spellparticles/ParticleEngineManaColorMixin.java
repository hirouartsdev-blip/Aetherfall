package dev.arcanum.irons.mixin.spellparticles;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.manacolor.ManaFireballTrailColorContext;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.client.color.particles.SpellManaParticleCarrier;
import dev.arcanum.irons.client.color.particles.SpellManaParticles;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ParticleEngine.class)
public abstract class ParticleEngineManaColorMixin {
    @Inject(method = "makeParticle", at = @At("RETURN"))
    private void arcanum$captureParticleColor(ParticleOptions options, double x, double y, double z,
                                             double xd, double yd, double zd, CallbackInfoReturnable<Particle> result) {
        // Keep physical item/block fragments and the already-approved Fireball particle pipeline intact.
        if (result.getReturnValue() == null || options instanceof BlockParticleOption || options instanceof ItemParticleOption
                || ManaFireballTrailColorContext.currentRgbOrAbsent() >= 0) return;
        var color = SpellManaColorContext.current().orElse(null);
        if (color != null) ((SpellManaParticleCarrier) result.getReturnValue()).arcanum$setParticleManaColor(color);
    }
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/Particle;getRenderType()Lnet/minecraft/client/particle/ParticleRenderType;"))
    private ParticleRenderType arcanum$particleGroup(Particle particle, Operation<ParticleRenderType> original) {
        var color = ((SpellManaParticleCarrier) particle).arcanum$getParticleManaColor();
        var nativeType = original.call(particle);
        return color == null ? nativeType : SpellManaParticles.renderType(nativeType, color.rgb());
    }
    @WrapOperation(method = "tickParticle", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/Particle;tick()V"))
    private void arcanum$inheritChildParticleColor(Particle particle, Operation<Void> original) {
        var color = ((SpellManaParticleCarrier) particle).arcanum$getParticleManaColor();
        if (color == null) original.call(particle);
        else try (var ignored = SpellManaColorContext.push(color)) { original.call(particle); }
    }
}
