package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.FillAccounting;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import noobanidus.mods.lootr.common.api.data.ILootrInfoProvider;
import org.spongepowered.asm.mixin.Mixin;
@Mixin(targets={"noobanidus.mods.lootr.common.api.data.DefaultLootFiller","noobanidus.mods.lootr.common.api.data.DefaultBrushableLootFiller"},remap=false,priority=50)
public class LootrFreshMixin {
    @WrapMethod(method="unpackLootTable")
    private void rewards$fresh(ILootrInfoProvider provider,Player player,Container inventory,Operation<Void> original){
        var empty=FillAccounting.emptySlots(inventory);original.call(provider,player,inventory);
        if(provider.getInfoLevel() instanceof ServerLevel level)FillAccounting.filter(inventory,empty,level,provider.getInfoVec(),provider.isInfoReferenceInventory());
    }
}
