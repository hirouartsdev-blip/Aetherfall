package dev.arcanum.visualbridge.mixin;

import com.hollingsworth.arsnouveau.api.particle.ParticleEmitter;
import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import dev.arcanum.visualbridge.server.ResolveVisualRouting;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Tags the emitter invocation while leaving the original method's sound branch intact. */
@Mixin(value = EntityProjectileSpell.class, remap = false)
public abstract class ProjectileResolveParticlesMixin {
    @Redirect(method = "sendResolveParticles", at = @At(value = "INVOKE",
            target = "Lcom/hollingsworth/arsnouveau/api/particle/ParticleEmitter;tick(Lnet/minecraft/world/level/Level;)V"),
            remap = false)
    private void arcanum$routeResolve(ParticleEmitter emitter, Level level) {
        ResolveVisualRouting.withFire((EntityProjectileSpell) (Object) this, emitter, () -> emitter.tick(level));
    }
}
