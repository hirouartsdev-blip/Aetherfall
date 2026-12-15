package dev.aetherfall.mana.mixin;

import dev.aetherfall.mana.ManaEconomy;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** Preserve Ward's native conservative transfer while recording its direct field writes. */
@Pseudo
@Mixin(targets = "dev.minezinho.ward.spell.WardMana", remap = false)
public abstract class WardManaMixin {
    @WrapMethod(method = "deposit(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/BlockPos;F)F")
    private static float aetherfallMana$deposit(ServerPlayer donor, BlockPos position,
                                               float offered, Operation<Float> original) {
        if (ManaEconomy.loginPending(donor)) return 0;
        ManaEconomy.beginExternal(donor);
        try {
            return original.call(donor, position, offered);
        } finally {
            // Include failed approvals and refunds, keeping native float validation stable.
            ManaEconomy.endExternal(donor);
        }
    }

    @WrapMethod(method = "transfer(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/level/ServerPlayer;F)F")
    private static float aetherfallMana$transfer(ServerPlayer donor, ServerPlayer recipient,
                                                float offered, Operation<Float> original) {
        if (ManaEconomy.loginPending(donor) || ManaEconomy.loginPending(recipient)) return 0;
        ManaEconomy.beginExternal(donor);
        boolean other = recipient != donor;
        boolean recipientStarted = false;
        try {
            if (other) {
                ManaEconomy.beginExternal(recipient);
                recipientStarted = true;
            }
            return original.call(donor, recipient, offered);
        } finally {
            // Commit the debit before the credit: an interrupted cross-file save must not mint mana.
            // If the debit cannot be committed, fail closed before persisting the credit.
            try { ManaEconomy.endExternal(donor); }
            catch (RuntimeException failedDebit) {
                if (recipientStarted) ManaEconomy.abortExternal(recipient, failedDebit);
                throw failedDebit;
            }
            if (recipientStarted) ManaEconomy.endExternal(recipient);
        }
    }
}
