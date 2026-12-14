package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.AetherfallRewards;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.CommonHooks;
import org.spongepowered.asm.mixin.Mixin;
import java.util.Collection;
@Mixin(value=CommonHooks.class,priority=50)
public class FinalDropsMixin {
    @WrapMethod(method="onLivingDrops")
    private static boolean rewards$last(LivingEntity entity,DamageSource source,Collection<ItemEntity> drops,boolean hit,Operation<Boolean> original){
        var previous=dev.aetherfall.rewards.DropAccounting.PENDING.get();var pending=new java.util.ArrayList<Runnable>();dev.aetherfall.rewards.DropAccounting.PENDING.set(pending);
        try{
            boolean canceled=original.call(entity,source,drops,hit);
            if(!canceled&&!(entity instanceof Player)&&!dev.aetherfall.rewards.DeferredRewards.ownedCarrier(entity)&&entity.level() instanceof ServerLevel level){
                var engine=AetherfallRewards.engine(level.getServer());if(engine!=null)drops.removeIf(e->{var result=engine.process(e.getItem(),level,entity.position(),true);e.setItem(result);return result.isEmpty();});
            }
            if(!canceled)pending.forEach(Runnable::run);
            return canceled;
        }finally{dev.aetherfall.rewards.DropAccounting.PENDING.set(previous);}
    }
}
