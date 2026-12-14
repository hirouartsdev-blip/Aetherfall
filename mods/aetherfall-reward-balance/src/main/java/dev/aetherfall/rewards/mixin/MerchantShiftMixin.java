package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.TradeDelivery;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import org.spongepowered.asm.mixin.*;
@Mixin(MerchantMenu.class)
public class MerchantShiftMixin {
    @Shadow @Final private MerchantContainer tradeContainer;
    @Shadow @Final private Merchant trader;
    @WrapMethod(method="quickMoveStack")
    private ItemStack rewards$shift(Player player,int index,Operation<ItemStack> original) {
        if(index==2&&player.level() instanceof net.minecraft.server.level.ServerLevel level&&player.getInventory().getFreeSlot()<0){var engine=dev.aetherfall.rewards.AetherfallRewards.engine(level.getServer());var stack=tradeContainer.getItem(2);if(engine!=null&&engine.maximumTier(stack,level)!=dev.aetherfall.rewards.RewardPolicy.Tier.COMMON&&!stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).contains(TradeDelivery.DELIVERY))return ItemStack.EMPTY;}
        if(index==2&&!TradeDelivery.prepare(tradeContainer,trader,player))return ItemStack.EMPTY;
        return original.call(player,index);
    }
}
