package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
@Mixin(targets="io.ejekta.bountiful.bounty.types.builtin.BountyTypeItem",remap=false)
public class BountifulRewardMixin {
    @WrapOperation(method="giveReward",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;addItem(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean rewards$contract(Player player,ItemStack stack,Operation<Boolean> original) {
        if(!(player.level() instanceof ServerLevel level))return original.call(player,stack);
        var engine=AetherfallRewards.engine(level.getServer());if(engine==null)return original.call(player,stack);
        var result=engine.process(stack,level,player.position(),true);
        if(result.isEmpty())return true;
        stack.setCount(result.getCount());stack.applyComponents(result.getComponentsPatch());
        return original.call(player,stack);
    }
}
