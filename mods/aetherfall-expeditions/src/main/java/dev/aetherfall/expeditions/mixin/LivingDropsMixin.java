package dev.aetherfall.expeditions.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.expeditions.RareLoot;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.CommonHooks;
import org.spongepowered.asm.mixin.Mixin;
@Mixin(value=CommonHooks.class,remap=false)
public class LivingDropsMixin {
    @WrapMethod(method="onLivingDrops")
    private static boolean expedition$afterAllMods(LivingEntity entity,DamageSource source,Collection<ItemEntity> drops,boolean recentlyHit,Operation<Boolean> original){
        if(entity instanceof Player||!entity.level().dimension().equals(dev.aetherfall.expeditions.ExpeditionService.VOID))return original.call(entity,source,drops,recentlyHit);
        boolean canceled=original.call(entity,source,drops,recentlyHit);
        if(!canceled&&entity.level() instanceof ServerLevel level){
            var stacks=new ArrayList<ItemStack>();for(var drop:drops)stacks.add(drop.getItem());RareLoot.filter(level,entity.blockPosition(),stacks);drops.removeIf(d->d.getItem().isEmpty());
        }
        return canceled;
    }
}
