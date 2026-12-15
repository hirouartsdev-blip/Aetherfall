package dev.arcanum.visualbridge.mixin;

import com.hollingsworth.arsnouveau.api.particle.ParticleEmitter;
import com.hollingsworth.arsnouveau.common.network.Networking;
import dev.arcanum.visualbridge.server.ResolveVisualRouting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Changes only the packet envelope for the exact scoped emitter; all other emissions pass through. */
@Mixin(value = ParticleEmitter.class, remap = false)
public abstract class EmitterNetworkMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lcom/hollingsworth/arsnouveau/common/network/Networking;sendToNearbyClient(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V"),
            remap = false)
    private void arcanum$wrapOriginalResolve(Level level, BlockPos position, CustomPacketPayload original) {
        Networking.sendToNearbyClient(level, position,
                ResolveVisualRouting.wrapIfFire((ParticleEmitter) (Object) this, level, position, original));
    }
}
