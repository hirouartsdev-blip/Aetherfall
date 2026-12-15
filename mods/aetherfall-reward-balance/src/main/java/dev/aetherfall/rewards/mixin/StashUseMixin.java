package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.DeferredRewards;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
@Mixin(targets="dev.obscuria.aquamirae.common.item.StashItem",remap=false)
public class StashUseMixin {
    @WrapMethod(method="use")
    private InteractionResultHolder<ItemStack> rewards$portable(Level level,Player player,InteractionHand hand,Operation<InteractionResultHolder<ItemStack>> original){
        var old=DeferredRewards.FORCED.get();var id=DeferredRewards.binding(player.getItemInHand(hand));if(id!=null)DeferredRewards.FORCED.set(id);
        try{return original.call(level,player,hand);}finally{DeferredRewards.FORCED.set(old);}
    }
}
