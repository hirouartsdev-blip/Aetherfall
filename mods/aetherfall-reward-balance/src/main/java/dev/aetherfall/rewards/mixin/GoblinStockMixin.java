package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import java.util.List;
@Mixin(targets="com.mrcrayfish.goblintraders.entity.AbstractGoblinEntity",remap=false)
public class GoblinStockMixin {
    @WrapMethod(method="addTrades")
    private void rewards$goblin(MerchantOffers offers,List<?> trades,int max,boolean shuffle,Operation<Void> original){
        int start=offers.size();boolean old=RewardEngine.STOCK_GENERATION.get();var oldPosition=RewardEngine.STOCK_POSITION.get();RewardEngine.STOCK_GENERATION.set(true);RewardEngine.STOCK_POSITION.set(((Entity)(Object)this).position());
        try{original.call(offers,trades,max,shuffle);}finally{RewardEngine.STOCK_GENERATION.set(old);RewardEngine.STOCK_POSITION.set(oldPosition);}MerchantStock.prepareNew(offers,start,(Entity)(Object)this);
    }
}
