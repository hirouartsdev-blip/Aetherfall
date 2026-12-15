package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
@Mixin(targets="net.sweenus.simplyswords.loot.PityLootManager",remap=false)
public class SimplySwordsPityMixin {
    @WrapMethod(method="applyGeneratedContainerLoot")
    private static void rewards$scope(Container inventory,ResourceKey<LootTable> table,Player player,BlockPos position,Level world,Operation<Void> original){
        var old=PityAccounting.CURRENT.get();if(world instanceof ServerLevel level)PityAccounting.CURRENT.set(new PityAccounting.Scope(level,position,FillAccounting.takeShadow(inventory)));
        try{original.call(inventory,table,player,position,world);}finally{PityAccounting.CURRENT.set(old);}
    }
    @WrapMethod(method="insert")
    private static boolean rewards$insert(Container inventory,ItemStack source,Operation<Boolean> original){
        var scope=PityAccounting.CURRENT.get();if(scope==null||Boolean.getBoolean("aetherfall.rewards.testMode")&&RewardEngine.TEST_BYPASS.get())return original.call(inventory,source);
        var engine=AetherfallRewards.engine(scope.level().getServer());if(engine==null)return original.call(inventory,source);
        if(!FillAccounting.insert(scope.originalInventory(),source.copy()))return false;
        var result=engine.process(source,scope.level(),scope.position().getCenter(),true);
        // A veto consumes this successful native attempt, preventing sticky hard-pity retries in every next chest.
        if(result.isEmpty())return true;
        return original.call(inventory,result);
    }
}
