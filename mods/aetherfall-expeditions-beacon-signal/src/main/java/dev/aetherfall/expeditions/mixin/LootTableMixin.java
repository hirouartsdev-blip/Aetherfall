package dev.aetherfall.expeditions.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.expeditions.RareLoot;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.*;
import org.spongepowered.asm.mixin.Mixin;
@Mixin(LootTable.class)
public class LootTableMixin {
    @WrapMethod(method="getRandomItems(Lnet/minecraft/world/level/storage/loot/LootContext;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;")
    private ObjectArrayList<ItemStack> expedition$loot(LootContext context,Operation<ObjectArrayList<ItemStack>> original){
        int depth=RareLoot.DEPTH.get();RareLoot.DEPTH.set(depth+1);
        try{var list=original.call(context);if(depth==0)RareLoot.generated(context,list);return list;}
        finally{if(depth==0)RareLoot.DEPTH.remove();else RareLoot.DEPTH.set(depth);}
    }
}
