package dev.arcanum.irons.mixin.spellvisual;

import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.manacolor.visual.SpellManaVisuals;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Keep native listeners, recipients and send counts; the two-argument overload is the single send boundary. */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerSpellVisualManaMixin {
    @ModifyVariable(method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Packet<?> arcanum$nativeVisualSnapshot(Packet<?> packet) {
        var color = SpellManaColorContext.current().orElse(null);
        // Addons that send a raw particle packet straight to a connection (bypassing ServerLevel.sendParticles).
        if (color != null && packet instanceof net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket particles
                && (Object) this instanceof ServerGamePacketListenerImpl gameplay)
            return new ClientboundCustomPayloadPacket(new dev.arcanum.irons.manacolor.particles.SpellManaParticlePayload(
                    gameplay.player.level().dimension().location(), color, particles));
        if (color == null || !(packet instanceof ClientboundCustomPayloadPacket nativePacket)
                || !SpellManaVisuals.supports(nativePacket.payload().type().id())
                || !((Object) this instanceof ServerGamePacketListenerImpl gameplay)) return packet;
        // Validate the original negotiated channel before replacing it with our own registered channel.
        NetworkRegistry.checkPacket(packet, gameplay);
        return SpellManaVisuals.wrap(packet, gameplay.player.level().dimension().location(), color,
                gameplay.player.registryAccess());
    }
}
