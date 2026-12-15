package net.sweenus.simplyswords.loot;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.LootTable;

public final class PityLootContext {
   private static final ThreadLocal<Deque<PityLootContext.CapturedTable>> CAPTURED_TABLES = ThreadLocal.withInitial(ArrayDeque::new);

   private PityLootContext() {
   }

   public static void capture(ResourceKey<LootTable> table) {
      CAPTURED_TABLES.get().push(new PityLootContext.CapturedTable(table));
   }

   public static ResourceKey<LootTable> take() {
      Deque<PityLootContext.CapturedTable> captures = CAPTURED_TABLES.get();
      if (captures.isEmpty()) {
         CAPTURED_TABLES.remove();
         return null;
      } else {
         ResourceKey<LootTable> table = captures.pop().table();
         if (captures.isEmpty()) {
            CAPTURED_TABLES.remove();
         }

         return table;
      }
   }

   private static record CapturedTable(ResourceKey<LootTable> table) {
   }
}
