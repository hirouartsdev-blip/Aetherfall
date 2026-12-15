package dev.aetherfall.mana.mixin;
import dev.aetherfall.mana.ManaEconomy;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.capabilities.magic.MagicManager;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(value=MagicManager.class,remap=false)
public abstract class NaturalManaRegenMixin {
    @Inject(method="regenPlayerMana",at=@At("HEAD"),cancellable=true,remap=false)
    private void aetherfallMana$replaceNatural(ServerPlayer player,MagicData magic,CallbackInfoReturnable<Boolean> ci){if(!ManaEconomy.BASELINE){ManaEconomy.settle(player);ci.setReturnValue(false);}}
}
