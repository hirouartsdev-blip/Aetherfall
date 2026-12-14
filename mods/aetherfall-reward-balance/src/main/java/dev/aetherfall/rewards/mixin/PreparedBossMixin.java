package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.RewardEngine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
@Mixin(targets="io.redspace.ironsspellbooks.loot.BossLootHandler",remap=false)
public class PreparedBossMixin {
    @WrapMethod(method="prepareDrops")
    private void rewards$prepared(Mob mob,ServerLevel level,DamageSource source,boolean recent,boolean ominous,ServerPlayer player,Operation<Void> original){
        boolean old=RewardEngine.PREPARED_BOSS_DROPS.get();RewardEngine.PREPARED_BOSS_DROPS.set(true);
        try{original.call(mob,level,source,recent,ominous,player);}finally{RewardEngine.PREPARED_BOSS_DROPS.set(old);}
    }
}
