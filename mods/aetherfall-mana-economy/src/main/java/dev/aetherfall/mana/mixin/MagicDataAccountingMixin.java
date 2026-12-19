package dev.aetherfall.mana.mixin;
import dev.aetherfall.mana.ManaEconomy;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=MagicData.class,remap=false)
public abstract class MagicDataAccountingMixin {
    @Shadow private ServerPlayer serverPlayer;
    @Inject(method="getMana",at=@At("HEAD"),remap=false,cancellable=true)
    private void aetherfallMana$beforeRead(CallbackInfoReturnable<Float> ci){if(serverPlayer!=null){if(ManaEconomy.loginPending(serverPlayer)){ci.setReturnValue(0f);return;}ManaEconomy.settle(serverPlayer);}}
    @Inject(method="addMana",at=@At("HEAD"),remap=false)
    private void aetherfallMana$beforeAdd(float amount,CallbackInfo ci){if(serverPlayer!=null)ManaEconomy.settle(serverPlayer);}
    @Inject(method="setMana",at=@At("RETURN"),remap=false)
    private void aetherfallMana$afterSet(float amount,CallbackInfo ci){if(serverPlayer!=null)ManaEconomy.observe(serverPlayer,(MagicData)(Object)this);}
}
