package io.redspace.ironsspellbooks.loot;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;

@EventBusSubscriber
public class LootDebugEvents {
   private static final boolean debugLootTables = false;

   @SubscribeEvent
   public static void alertLootTable(RightClickBlock event) {
   }
}
