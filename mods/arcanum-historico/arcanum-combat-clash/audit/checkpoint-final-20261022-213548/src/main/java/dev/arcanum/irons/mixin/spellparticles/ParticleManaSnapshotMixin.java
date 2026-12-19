package dev.arcanum.irons.mixin.spellparticles;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.client.color.particles.SpellManaParticleCarrier;
import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Particle.class)
public abstract class ParticleManaSnapshotMixin implements SpellManaParticleCarrier {
    @Unique private ManaCastColor arcanum$particleManaColor;
    @Override public ManaCastColor arcanum$getParticleManaColor() { return arcanum$particleManaColor; }
    @Override public void arcanum$setParticleManaColor(ManaCastColor color) { arcanum$particleManaColor = color; }
}
