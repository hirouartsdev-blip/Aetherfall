package dev.arcanum.irons.mixin.manacolor;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import dev.arcanum.irons.manacolor.ManaFireballTrailColorContext;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Tints only the FIERY_SMOKE created by this MagicFireball call; all particle behavior stays Iron-native. */
@Mixin(value = MagicFireball.class, remap = false)
public abstract class MagicFireballManaTrailColorMixin {
    @Redirect(method = "trailParticles()V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)V"),
            remap = false)
    private void arcanum$spawnManaColoredTrail(Level level,
                                               net.minecraft.core.particles.ParticleOptions options,
                                               boolean force, double x, double y, double z,
                                               double xd, double yd, double zd) {
        ManaCastColor snapshot = this instanceof ManaCastColorCarrier carrier
                ? carrier.arcanum$getManaCastColor().orElse(null) : null;
        Entity owner = ((MagicFireball) (Object) this).getOwner();
        if (!level.isClientSide || snapshot == null || owner != null && !owner.getUUID().equals(snapshot.casterId())) {
            level.addParticle(options, force, x, y, z, xd, yd, zd);
            return;
        }
        try (var ignored = ManaFireballTrailColorContext.push(snapshot.rgb())) {
            level.addParticle(options, force, x, y, z, xd, yd, zd);
        }
    }
}
