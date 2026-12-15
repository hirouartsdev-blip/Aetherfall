package dev.aetherfall.rewards.mixin;
import dev.aetherfall.rewards.MerchantStock;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(MerchantOffer.class)
public abstract class MerchantRestockMixin {
    @Shadow public abstract ItemStack getResult();
    @Inject(method="resetUses",at=@At("HEAD"),cancellable=true)
    private void rewards$stock(CallbackInfo ci){var data=getResult().getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY);if(data.contains(MerchantStock.LIMITED)||data.contains(MerchantStock.DENIED))ci.cancel();}
}
