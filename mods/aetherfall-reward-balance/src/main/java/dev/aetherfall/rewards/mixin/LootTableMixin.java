package dev.aetherfall.rewards.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.*;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import java.util.function.Consumer;
import net.minecraft.world.Container;

/** Low priority wraps the complete method, including Loot Integrations' priority-200 RETURN injection. */
@Mixin(value=LootTable.class,priority=100)
public abstract class LootTableMixin {
    @WrapMethod(method="fill")
    private void rewards$fill(Container container,LootParams params,long seed,Operation<Void> original){
        var empty=FillAccounting.emptySlots(container);int old=FillAccounting.FILLING.get();FillAccounting.FILLING.set(old+1);
        try{original.call(container,params,seed);}finally{FillAccounting.FILLING.set(old);}
        LootTable table=(LootTable)(Object)this;
        if(table.getParamSet()==LootContextParamSets.EQUIPMENT||table.getParamSet()==LootContextParamSets.ENTITY&&params.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof Player)return;
        FillAccounting.capture(container);
        FillAccounting.filter(container,empty,params.getLevel(),params.getParamOrNull(LootContextParams.ORIGIN),false);
    }
    @WrapMethod(method="getRandomItems(Lnet/minecraft/world/level/storage/loot/LootContext;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;")
    private ObjectArrayList<ItemStack> rewards$final(LootContext context,Operation<ObjectArrayList<ItemStack>> original) {
        int depth=RewardEngine.DEPTH.get();RewardEngine.DEPTH.set(depth+1);
        try {
            var result=original.call(context);
            if(depth==0)rewards$filter(context,result);
            return result;
        } finally {RewardEngine.DEPTH.set(depth);}
    }
    @WrapMethod(method="getRandomItemsRaw(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)V")
    private void rewards$raw(LootContext context,Consumer<ItemStack> output,Operation<Void> original) {
        int depth=RewardEngine.DEPTH.get();
        if(depth>0){original.call(context,output);return;}
        RewardEngine.DEPTH.set(1);
        try {
            ObjectArrayList<ItemStack> result=new ObjectArrayList<>();
            original.call(context,(Consumer<ItemStack>)result::add);rewards$filter(context,result);result.forEach(output);
        } finally {RewardEngine.DEPTH.set(depth);}
    }
    private void rewards$filter(LootContext context,ObjectArrayList<ItemStack> result) {
        if(FillAccounting.FILLING.get()>0)return;
        LootTable table=(LootTable)(Object)this;
        if(table.getParamSet()==LootContextParamSets.BLOCK){var e=AetherfallRewards.engine(context.getLevel().getServer());if(e!=null)result.replaceAll(s->DeferredRewards.bind(e,s,context.getLevel(),context.getParamOrNull(LootContextParams.ORIGIN)));return;}
        if(table.getParamSet()==LootContextParamSets.EQUIPMENT)return;
        if(table.getParamSet()==LootContextParamSets.ENTITY&&context.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof Player)return;
        // Normal deaths are finalized after every LivingDropsEvent listener, including late affix converters.
        // Iron's delayed, per-participant boss rewards bypass that event and are finalized inside their preparation scope.
        if(!RewardEngine.PREPARED_BOSS_DROPS.get()&&context.hasParam(LootContextParams.DAMAGE_SOURCE)&&context.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof net.minecraft.world.entity.LivingEntity living&&!DeferredRewards.ownedCarrier(living))return;
        var engine=AetherfallRewards.engine(context.getLevel().getServer());
        if(engine!=null)engine.processList(result,context.getLevel(),context.getParamOrNull(LootContextParams.ORIGIN));
    }
}
