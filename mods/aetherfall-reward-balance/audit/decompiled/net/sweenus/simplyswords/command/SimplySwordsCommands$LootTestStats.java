package net.sweenus.simplyswords.command;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.sweenus.simplyswords.loot.PityLootManager;

final class SimplySwordsCommands$LootTestStats {
   private final int rolls;
   private final Map<ResourceLocation, Long> weaponCounts = new HashMap<>();
   private long totalUniqueWeapons;
   private int rollsWithUnique;

   private SimplySwordsCommands$LootTestStats(int rolls) {
      this.rolls = rolls;
   }

   private void record(List<ItemStack> generated) {
      boolean foundUnique = false;

      for (ItemStack generatedStack : generated) {
         if (generatedStack != null && !generatedStack.isEmpty() && PityLootManager.isRegisteredUniqueLootItem(generatedStack.getItem())) {
            ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(generatedStack.getItem());
            long count = (long)Math.max(1, generatedStack.getCount());
            this.weaponCounts.merge(itemId, count, Long::sum);
            this.totalUniqueWeapons += count;
            foundUnique = true;
         }
      }

      if (foundUnique) {
         this.rollsWithUnique++;
      }
   }
}
