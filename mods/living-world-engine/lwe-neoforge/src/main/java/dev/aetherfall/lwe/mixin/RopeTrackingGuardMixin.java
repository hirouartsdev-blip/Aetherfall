package dev.aetherfall.lwe.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.simulated_team.simulated.content.blocks.rope.RopeStrandHolderBehavior;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeStrand;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeTrackingSystem;
import dev.simulated_team.simulated.network.packets.rope.ClientboundRopeDataPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Proteção para um erro do Simulated: quando o suporte da corda (conector, guincho) é quebrado e posto de volta
 * enquanto a corda existe, o bloco novo não sabe que é dono da corda, e o envio da corda para os jogadores dá
 * NullPointerException e derruba o servidor (e o mundo salvo continua derrubando ao carregar). A corda diz quem é o
 * suporte da ponta dela; aqui o suporte adota de novo a corda antes de montar o pacote.
 */
@Mixin(value = ServerRopeTrackingSystem.class, remap = false)
abstract class RopeTrackingGuardMixin {
    @WrapOperation(method = "sendTrackingData", at = @At(value = "INVOKE",
            target = "Ldev/simulated_team/simulated/content/blocks/rope/RopeStrandHolderBehavior;makeUpdatePacket()Ldev/simulated_team/simulated/network/packets/rope/ClientboundRopeDataPacket;"))
    private ClientboundRopeDataPacket lwe$adoptStrand(RopeStrandHolderBehavior holder, Operation<ClientboundRopeDataPacket> original,
                                                      @Local ServerRopeStrand strand) {
        if (holder.getOwnedStrand() == null && strand != null) holder.takeOwnedStrand(strand);
        return original.call(holder);
    }
}
