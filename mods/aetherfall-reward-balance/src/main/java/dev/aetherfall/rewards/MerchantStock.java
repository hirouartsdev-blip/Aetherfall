package dev.aetherfall.rewards;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.trading.*;
import dev.aetherfall.rewards.mixin.MerchantOfferAccessor;
public final class MerchantStock {
    public static final String ADMITTED="aetherfall_rewards:stock_v1",DENIED="aetherfall_rewards:stock_denied_v1",LIMITED="aetherfall_rewards:limited_stock_v1";
    public static boolean prepare(MerchantOffer offer,Entity merchant){
        if(!(merchant.level() instanceof ServerLevel level))return true;
        var engine=AetherfallRewards.engine(level.getServer());if(engine==null)return true;
        var template=offer.getResult();var data=template.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY);
        if(data.contains(DENIED)){offer.setToOutOfStock();return false;}
        if(data.contains(ADMITTED))return true;
        var before=engine.maximumTier(template,level);if(before==RewardPolicy.Tier.COMMON){if(DeferredRewards.carrier(template)){var bound=DeferredRewards.bind(engine,template,level,merchant.position());template.applyComponents(bound.getComponentsPatch());}return true;}
        var result=engine.prepareStock(template,level,merchant.position());
        var oldBundle=template.get(DataComponents.BUNDLE_CONTENTS);var newBundle=result.get(DataComponents.BUNDLE_CONTENTS);
        if(result.isEmpty()||(oldBundle!=null&&!oldBundle.isEmpty()&&newBundle!=null&&newBundle.isEmpty())){
            CustomData.update(DataComponents.CUSTOM_DATA,template,t->t.putBoolean(DENIED,true));offer.setToOutOfStock();return false;
        }
        template.setCount(result.getCount());template.applyComponents(result.getComponentsPatch());
        CustomData.update(DataComponents.CUSTOM_DATA,template,t->t.putBoolean(ADMITTED,true));
        if(engine.maximumTier(template,level)!=RewardPolicy.Tier.COMMON){
            CustomData.update(DataComponents.CUSTOM_DATA,template,t->t.putBoolean(LIMITED,true));((MerchantOfferAccessor)offer).rewards$setMaxUses(1);
            var p=merchant.position();var region=engine.ledger().resolve(level.dimension().location().toString(),p.x,p.y,p.z);region.ifPresent(r->CustomData.update(DataComponents.CUSTOM_DATA,template,t->t.putString(DeferredRewards.ORIGIN,r.id().toString())));
        }return true;
    }
    public static void prepareNew(MerchantOffers offers,int start,Entity merchant){for(int i=offers.size()-1;i>=start;i--)if(!prepare(offers.get(i),merchant))offers.remove(i);}
}
