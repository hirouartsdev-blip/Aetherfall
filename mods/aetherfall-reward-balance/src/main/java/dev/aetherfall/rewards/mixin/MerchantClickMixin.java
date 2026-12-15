package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.TradeDelivery;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import org.spongepowered.asm.mixin.*;
@Mixin(MerchantResultSlot.class)
public class MerchantClickMixin {
    @Shadow @Final private MerchantContainer slots;
    @Shadow @Final private Merchant merchant;
    @Shadow @Final private Player player;
    @WrapMethod(method="remove")
    private ItemStack rewards$take(int amount,Operation<ItemStack> original) {
        if(amount<=0)return original.call(amount);
        if(!TradeDelivery.prepare(slots,merchant,player))return ItemStack.EMPTY;
        return original.call(amount);
    }
}
