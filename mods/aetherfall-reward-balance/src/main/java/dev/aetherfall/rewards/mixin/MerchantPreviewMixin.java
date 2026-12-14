package dev.aetherfall.rewards.mixin;
import dev.aetherfall.rewards.MerchantStock;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(MerchantContainer.class)
public abstract class MerchantPreviewMixin {
    @Shadow @Final private Merchant merchant;
    @Shadow public abstract MerchantOffer getActiveOffer();
    @Shadow public abstract void setItem(int slot,ItemStack stack);
    @Inject(method="updateSellItem",at=@At("RETURN"))
    private void rewards$preview(CallbackInfo ci){
        var offer=getActiveOffer();if(offer==null||!(merchant instanceof Entity entity)||entity.level().isClientSide())return;
        if(!MerchantStock.prepare(offer,entity))setItem(2,ItemStack.EMPTY);
        else if(!offer.isOutOfStock())setItem(2,offer.assemble());
    }
}
