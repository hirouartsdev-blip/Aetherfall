package dev.arcanum.irons.mixin.spellparticles;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.manacolor.particles.SpellManaParticlePayload;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the native recipient/range checks and replace only an authored spell's visual packet. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelParticleManaMixin {
    @WrapOperation(method = "sendParticles(Lnet/minecraft/server/level/ServerPlayer;ZDDDLnet/minecraft/network/protocol/Packet;)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;send(Lnet/minecraft/network/protocol/Packet;)V"))
    private void arcanum$sendAuthoredParticles(ServerGamePacketListenerImpl connection, Packet<?> packet, Operation<Void> original) {
        var color = SpellManaColorContext.current().orElse(null);
        if (color != null && packet instanceof ClientboundLevelParticlesPacket particles) {
            original.call(connection, new ClientboundCustomPayloadPacket(new SpellManaParticlePayload(
                    ((ServerLevel) (Object) this).dimension().location(), color, particles)));
        } else original.call(connection, packet);
    }
}
