package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(AbstractVillager.class)
public class MerchantStockMixin {
    @WrapMethod(method="addOffersFromItemListings")
    private void rewards$stock(MerchantOffers offers,VillagerTrades.ItemListing[] listings,int max,Operation<Void> original) {
        var merchant=(AbstractVillager)(Object)this;
        int start=offers.size();boolean previous=RewardEngine.STOCK_GENERATION.get();var oldPosition=RewardEngine.STOCK_POSITION.get();RewardEngine.STOCK_GENERATION.set(true);RewardEngine.STOCK_POSITION.set(merchant.position());
        try{original.call(offers,listings,max);}finally{RewardEngine.STOCK_GENERATION.set(previous);RewardEngine.STOCK_POSITION.set(oldPosition);}
        if(!(merchant.level() instanceof ServerLevel level))return;
        MerchantStock.prepareNew(offers,start,merchant);
    }
}
