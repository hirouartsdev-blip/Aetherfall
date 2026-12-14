package com.mrcrayfish.goblintraders;

import com.mrcrayfish.framework.api.event.TickEvents;
import com.mrcrayfish.framework.event.ITickEvent.StartServer;
import com.mrcrayfish.goblintraders.core.ModEntities;
import com.mrcrayfish.goblintraders.entity.AbstractGoblinEntity;
import com.mrcrayfish.goblintraders.entity.TraderCreatureEntity;
import com.mrcrayfish.goblintraders.spawner.GoblinTraderSpawner;
import com.mrcrayfish.goblintraders.trades.TradeManager;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

public class Bootstrap {
   public static void init() {
      GoblinTraderSpawner.register(
         (EntityType<? extends AbstractGoblinEntity>)ModEntities.GOBLIN_TRADER.get(), Level.OVERWORLD, () -> Config.ENTITIES.goblinTrader
      );
      GoblinTraderSpawner.register(
         (EntityType<? extends AbstractGoblinEntity>)ModEntities.VEIN_GOBLIN_TRADER.get(), Level.NETHER, () -> Config.ENTITIES.veinGoblinTrader
      );
      TickEvents.START_SERVER
         .register(
            (StartServer)server -> {
               GoblinTraderSpawner.get(server, (EntityType<? extends AbstractGoblinEntity>)ModEntities.GOBLIN_TRADER.get())
                  .ifPresent(GoblinTraderSpawner::serverTick);
               GoblinTraderSpawner.get(server, (EntityType<? extends AbstractGoblinEntity>)ModEntities.VEIN_GOBLIN_TRADER.get())
                  .ifPresent(GoblinTraderSpawner::serverTick);
            }
         );
      TradeManager manager = TradeManager.instance();
      manager.registerTrader((EntityType<? extends TraderCreatureEntity>)ModEntities.GOBLIN_TRADER.get());
      manager.registerTrader((EntityType<? extends TraderCreatureEntity>)ModEntities.VEIN_GOBLIN_TRADER.get());
   }
}
