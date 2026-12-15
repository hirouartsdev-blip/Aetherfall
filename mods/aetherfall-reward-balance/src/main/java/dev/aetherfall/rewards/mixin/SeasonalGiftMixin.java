package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import dev.aetherfall.rewards.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
/** Only newly rolled gift rewards, never Krampus's stolen inventory. */
@Mixin(targets={"net.mcreator.borninchaosv.procedures.CreepyGiftPriShchielchkiePKMProcedure","net.mcreator.borninchaosv.procedures.KrampussBagPriShchielchkiePKMProcedure"},remap=false)
public class SeasonalGiftMixin {
    @WrapMethod(method="execute")
    private static void rewards$scope(LevelAccessor world,double x,double y,double z,Entity actor,ItemStack bag,Operation<Void> original){
        var previous=DeferredRewards.FORCED.get();var id=DeferredRewards.binding(bag);if(id!=null)DeferredRewards.FORCED.set(id);
        try{original.call(world,x,y,z,actor,bag);}finally{DeferredRewards.FORCED.set(previous);}
    }
    @WrapOperation(method="execute",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private static boolean rewards$newGift(ServerLevel level,Entity entity,Operation<Boolean> original){
        var engine=AetherfallRewards.engine(level.getServer());
        if(engine!=null&&entity instanceof ItemEntity item){var result=engine.process(item.getItem(),level,item.position(),true);if(result.isEmpty())return false;item.setItem(result);}
        return original.call(level,entity);
    }
}
