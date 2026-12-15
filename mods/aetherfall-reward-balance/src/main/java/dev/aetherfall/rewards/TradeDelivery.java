package dev.aetherfall.rewards;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.item.trading.Merchant;

public final class TradeDelivery {
    public static final String DELIVERY="aetherfall_rewards:trade_delivery_v1";
    private TradeDelivery(){}
    public static boolean prepare(MerchantContainer slots,Merchant merchant,Player player) {
        if(!(player.level() instanceof ServerLevel level))return true;
        var stack=slots.getItem(2);if(stack.isEmpty())return false;
        if(stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).contains(DELIVERY))return true;
        var engine=AetherfallRewards.engine(level.getServer());if(engine==null)return true;
        if(engine.maximumTier(stack,level)==RewardPolicy.Tier.COMMON&&!DeferredRewards.carrier(stack))return true;
        var origin=merchant instanceof Entity e?e.position():player.position();
        var previous=DeferredRewards.FORCED.get();var bound=DeferredRewards.binding(stack);if(bound!=null)DeferredRewards.FORCED.set(bound);
        net.minecraft.world.item.ItemStack result;
        try{synchronized(engine.ledger()){
            if(!engine.canDeliverAll(stack,level,origin)){player.displayClientMessage(net.minecraft.network.chat.Component.literal("O limite de recompensas desta expedição não permite esta troca."),true);return false;}
            result=engine.process(stack,level,origin,false);
        }}finally{DeferredRewards.FORCED.set(previous);}
        if(result.isEmpty()){slots.setItem(2,result);return false;}
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,result,t->t.putBoolean(DELIVERY,true));
        slots.setItem(2,result);return true;
    }
}
