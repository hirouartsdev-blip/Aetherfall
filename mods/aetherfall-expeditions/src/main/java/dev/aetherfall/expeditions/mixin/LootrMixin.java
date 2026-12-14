package dev.aetherfall.expeditions.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.expeditions.RareLoot;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import noobanidus.mods.lootr.common.api.data.*;
import org.spongepowered.asm.mixin.Mixin;
@Mixin(value=DefaultLootFiller.class,remap=false)
public class LootrMixin {
    @WrapMethod(method="unpackLootTable")
    private void expedition$personal(ILootrInfoProvider info,Player player,Container container,Operation<Void> original){
        boolean previous=RareLoot.LOOTR.get();RareLoot.LOOTR.set(true);
        try{original.call(info,player,container);}finally{RareLoot.LOOTR.set(previous);}
        if(!previous && info.getInfoLevel() instanceof ServerLevel level)RareLoot.container(level,info.getInfoPos(),container);
    }
}
