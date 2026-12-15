package dev.aetherfall.mana.mixin;

import dev.aetherfall.mana.ManaEconomy;
import dev.aetherfall.mana.ManaPaymentContext;
import io.redspace.ironsspellbooks.api.events.ChangeManaEvent;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Discounts apply to spells; depositing into a bank must conserve the full native debit. */
@Pseudo
@Mixin(targets = "dev.muon.irons_apothic.affix.AffixEventHandler", remap = false)
public abstract class IronsApothicManaMixin {
    @Inject(method = "onChangeMana", at = @At("HEAD"), cancellable = true, remap = false)
    private void aetherfallMana$noDiscountOnDonation(ChangeManaEvent event, CallbackInfo ci) {
        if (event.getEntity() instanceof ServerPlayer player
                && (ManaEconomy.externalActive(player) || ManaPaymentContext.frozen(player))) {
            ci.cancel();
        }
    }
}
