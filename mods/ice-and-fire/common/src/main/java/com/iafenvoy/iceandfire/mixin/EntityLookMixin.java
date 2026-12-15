package com.iafenvoy.iceandfire.mixin;

import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import com.iafenvoy.iceandfire.entity.util.dragon.HiroDragonFlight;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hiro immersive flight: while the local player steers a flying dragon, mouse movement pitches/yaws the dragon
 * (aeroplane controls) instead of turning the player's head. The view then follows the dragon (HiroFlightCamera).
 */
@Environment(EnvType.CLIENT)
@Mixin(Entity.class)
public abstract class EntityLookMixin {
    @Inject(method = "changeLookDirection", at = @At("HEAD"), cancellable = true)
    private void iaf$steerDragon(double cursorDeltaX, double cursorDeltaY, CallbackInfo ci) {
        if (!((Object) this instanceof ClientPlayerEntity player)) return;
        if (!HiroDragonFlight.isEnabled()) return;
        if (player.getVehicle() instanceof DragonBaseEntity dragon && dragon.getControllingPassenger() == player && dragon.isFlying()) {
            dragon.hiroFlight.mouseDX += cursorDeltaX;
            dragon.hiroFlight.mouseDY += cursorDeltaY;
            ci.cancel();
        }
    }
}
