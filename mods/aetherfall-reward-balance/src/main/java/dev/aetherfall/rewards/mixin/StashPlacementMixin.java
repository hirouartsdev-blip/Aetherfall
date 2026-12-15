package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.DeferredRewards;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
@Mixin(BlockItem.class)
public class StashPlacementMixin {
    @WrapMethod(method="place")
    private InteractionResult rewards$place(BlockPlaceContext context,Operation<InteractionResult> original){
        boolean carrier=DeferredRewards.carrier(context.getItemInHand());var id=carrier?DeferredRewards.binding(context.getItemInHand()):null;
        var result=original.call(context);
        if(carrier&&result.consumesAction()&&context.getLevel() instanceof ServerLevel level)DeferredRewards.placed(level,context.getClickedPos(),id);return result;
    }
}
