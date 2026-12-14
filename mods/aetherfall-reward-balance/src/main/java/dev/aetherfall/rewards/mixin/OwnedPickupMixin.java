package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.RewardEngine;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
@Mixin(Mob.class)
public class OwnedPickupMixin {
    /** Ground pickups are transfers of existing property, including items earned before installing this mod. */
    @WrapOperation(method="pickUpItem",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/Mob;equipItemIfPossible(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack rewards$owned(Mob mob,ItemStack stack,Operation<ItemStack> original) {
        if(!stack.isEmpty()&&mob.level() instanceof net.minecraft.server.level.ServerLevel level){var engine=dev.aetherfall.rewards.AetherfallRewards.engine(level.getServer());if(engine!=null&&engine.maximumTier(stack,level)!=dev.aetherfall.rewards.RewardPolicy.Tier.COMMON)CustomData.update(DataComponents.CUSTOM_DATA,stack,t->t.putString(RewardEngine.RECEIPT,"existing-ground-pickup"));}
        return original.call(mob,stack);
    }
}
