package dev.arcanum.visualbridge.mixin.client;

import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import dev.arcanum.visualbridge.client.BridgeConfig;
import dev.arcanum.visualbridge.client.FlightVisuals;
import dev.arcanum.visualbridge.visual.VisualProfiles;
import dev.arcanum.visualbridge.visual.VisualProfile;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import dev.arcanum.visualbridge.visual.SpellVisualKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only intercept the client particle method. Never touches tick, movement or resolution. */
@Mixin(value = EntityProjectileSpell.class, remap = false)
public abstract class ProjectileParticlesMixin {
    @Inject(method = "playParticles", at = @At("HEAD"), cancellable = true, remap = false)
    private void arcanum$flight(CallbackInfo callback) {
        var projectile = (EntityProjectileSpell) (Object) this;
        if (!projectile.level().isClientSide || !BridgeConfig.ENABLED.get()) return;
        var profile = VisualProfiles.forProjectile(projectile)
                .filter(value -> SpellVisualKey.supported(value.visualKey()));
        if (profile.isPresent()) {
            FlightVisuals.tick(projectile, profile.get());
            callback.cancel();
        }
    }
}
