package dev.arcanum.irons.mixin.client.manacolor;

import dev.arcanum.irons.client.color.ManaFireballParticleOptions;
import dev.arcanum.irons.manacolor.ManaFireballTrailColorContext;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A scoped, synchronous options adapter. No context means the original particle object. */
@Mixin(value = ParticleEngine.class, remap = false)
public abstract class ManaFireballParticleOptionsMixin {
    @ModifyVariable(method = "makeParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)Lnet/minecraft/client/particle/Particle;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false)
    private ParticleOptions arcanum$colorNativeOptions(ParticleOptions options) {
        return ManaFireballParticleOptions.withColor(options, ManaFireballTrailColorContext.currentRgbOrAbsent());
    }
}
