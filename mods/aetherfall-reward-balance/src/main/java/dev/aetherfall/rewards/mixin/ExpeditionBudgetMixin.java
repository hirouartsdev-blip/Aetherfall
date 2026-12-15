package dev.aetherfall.rewards.mixin;
import dev.aetherfall.rewards.AetherfallRewards;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;
/** The separate reward mod becomes the sole accountant; the portal mod retains all its portal/dungeon behavior. */
@Mixin(targets="dev.aetherfall.expeditions.RareLoot",remap=false)
public final class ExpeditionBudgetMixin {
    @com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod(method="container")
    private static void rewards$newTemplate(ServerLevel level,BlockPos origin,net.minecraft.world.Container container,com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original){
        var engine=AetherfallRewards.engine(level.getServer());if(engine!=null)dev.aetherfall.rewards.ExternalExpeditions.template(engine,level,origin,container);
        original.call(level,origin,container);
    }
    @Inject(method="filter",at=@At("HEAD"),cancellable=true)
    private static void rewards$singleBudget(ServerLevel level,BlockPos origin,List<ItemStack> items,CallbackInfo ci){
        if(AetherfallRewards.engine(level.getServer())!=null)ci.cancel();
    }
}
