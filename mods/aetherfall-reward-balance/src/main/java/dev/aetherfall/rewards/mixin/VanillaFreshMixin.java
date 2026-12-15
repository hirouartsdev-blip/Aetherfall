package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.FillAccounting;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.RandomizableContainer;
import org.spongepowered.asm.mixin.Mixin;
@Mixin(value=RandomizableContainer.class,priority=50)
public interface VanillaFreshMixin {
    @WrapMethod(method="unpackLootTable")
    private void rewards$fresh(Player player,Operation<Void> original){
        var container=(RandomizableContainer)(Object)this;
        // A native chest's getItem calls unpackLootTable. The pre-fill snapshot must only read
        // its existing slots; the outer call still runs the complete vanilla/Lootr method once.
        if(FillAccounting.inspecting(container))return;
        boolean fresh=container.getLootTable()!=null;var empty=fresh?FillAccounting.emptySlots(container):null;
        original.call(player);
        // Lootr can cancel native unpacking to convert this block later, retaining its table.
        // Only a consumed table represents newly filled native slots. Reading pending slots
        // here would call unpackLootTable again and repeat that cancelled fill indefinitely.
        if(fresh&&container.getLootTable()==null&&container.getLevel() instanceof ServerLevel level)FillAccounting.filter(container,empty,level,container.getBlockPos().getCenter(),false);
    }
}
