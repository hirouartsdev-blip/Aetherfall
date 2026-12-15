package dev.aetherfall.mana.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.aetherfall.mana.ManaEconomy;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Only the focus-hourglass full refill is removed; debts and cooldowns still execute. */
@Pseudo
@Mixin(targets = "com.chronomancy.item.ChronoCurioEvents", remap = false)
public abstract class ChronomancyHourglassMixin {
    @WrapOperation(method = "onPlayerTick", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/magic/MagicData;setMana(F)V"), remap = false, require = 1)
    private static void aetherfall$removeFiveSecondRefill(MagicData magic, float requested, Operation<Void> original) {
        // Explicit recovery source. Do not filter general ChangeManaEvent, commands or refunds.
        if (ManaEconomy.BASELINE) original.call(magic, requested);
    }
}
