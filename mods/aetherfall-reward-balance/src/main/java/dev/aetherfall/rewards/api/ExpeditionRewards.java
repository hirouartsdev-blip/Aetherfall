package dev.aetherfall.rewards.api;

import dev.aetherfall.rewards.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import java.io.IOException;
import java.util.UUID;

/** V1 integration contract. One UUID per persistent dungeon instance, shared by every participant. */
public final class ExpeditionRewards {
    private ExpeditionRewards(){}
    public static void register(ServerLevel level,UUID dungeonId,int difficulty,int minX,int minY,int minZ,int maxX,int maxY,int maxZ) throws IOException {
        var engine=AetherfallRewards.engine(level.getServer());if(engine==null)throw new IllegalStateException("Rewards server not ready");
        engine.ledger().register(new BudgetJournal.Region(dungeonId,level.dimension().location().toString(),minX,minY,minZ,maxX,maxY,maxZ,difficulty));
    }
    /** Apply only at NEW reward creation. Never call this for pickups, transfers, existing inventories or recipes. */
    public static ItemStack generate(ServerLevel level,Vec3 sourcePosition,ItemStack newlyCreatedReward) {
        if(!level.getServer().isSameThread())throw new IllegalStateException("Generate rewards on the server thread");
        var engine=AetherfallRewards.engine(level.getServer());if(engine==null)throw new IllegalStateException("Rewards server not ready");
        return engine.process(newlyCreatedReward,level,sourcePosition,true);
    }
    public static int used(ServerLevel level,UUID dungeonId){return AetherfallRewards.engine(level.getServer()).ledger().used(dungeonId);}
}
