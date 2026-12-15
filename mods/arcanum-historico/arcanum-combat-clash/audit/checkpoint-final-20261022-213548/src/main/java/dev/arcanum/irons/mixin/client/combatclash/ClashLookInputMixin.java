package dev.arcanum.irons.mixin.client.combatclash;

import dev.arcanum.irons.client.combatclash.CombatClashClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The server owns the facing of the two braced actors; mouse look resumes on release. */
@Mixin(Entity.class)
public abstract class ClashLookInputMixin {
    @Inject(method="turn",at=@At("HEAD"),cancellable=true)
    private void arcanum$faceClash(double yaw, double pitch, CallbackInfo ci) {
        var player = Minecraft.getInstance().player;
        if ((Object)this == player && CombatClashClient.isLocked(player)) ci.cancel();
    }
}
