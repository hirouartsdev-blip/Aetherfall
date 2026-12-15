package com.lootintegrations.loot;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lootintegrations.LootintegrationsMod;
import com.lootintegrations.config.CommonConfiguration;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.Map.Entry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.LootContext.Builder;

public class GlobalLootModifierIntegration {
   private final ResourceLocation location;
   public ResourceLocation lootTableId;
   public Map<ResourceLocation, Integer> integratedTables = new HashMap<>();
   private int fillSize = 27;
   private static final Set<ResourceLocation> inbuiltTables = Set.of(
      LootintegrationsMod.resFor("chests/easy"),
      LootintegrationsMod.resFor("chests/medium"),
      LootintegrationsMod.resFor("chests/hard"),
      LootintegrationsMod.resFor("chests/nether"),
      LootintegrationsMod.resFor("chests/water"),
      LootintegrationsMod.resFor("chests/village"),
      LootintegrationsMod.resFor("chests/empty")
   );
   private static final String LOOT_TABLE_ID = "loot_table";
   private static final String INTEGRATED_LOOT_TABLES = "integrated_loot_tables";
   private static final String MAX_RESULT_ITEMCOUNT = "max_result_itemcount";

   private GlobalLootModifierIntegration(ResourceLocation location) {
      this.location = location;
   }

   public void doApply(List<ItemStack> generatedLoot, LootContext context, LootTable lootTable) {
      new ArrayList();

      ObjectArrayList extraItems;
      try {
         LootContext generatingContext = new Builder(context).withQueriedLootTableId(this.lootTableId).create(Optional.empty());
         if (generatingContext instanceof INoMapContext noMapContext && ((CommonConfiguration)LootintegrationsMod.config.getCommonConfig()).skipMapItems) {
            noMapContext.disabledMaps();
         }

         extraItems = ((LootTable)((Registry)context.getLevel().getServer().reloadableRegistries().get().registry(Registries.LOOT_TABLE).get())
               .get(this.lootTableId))
            .getRandomItems(generatingContext);
      } catch (Exception var16) {
         if (((CommonConfiguration)LootintegrationsMod.config.getCommonConfig()).debugOutput) {
            LootintegrationsMod.LOGGER.warn("Loot generation of modifier:" + this.location + " for context failed for:" + this.lootTableId, var16);
         }

         return;
      }

      if (((CommonConfiguration)LootintegrationsMod.config.getCommonConfig()).debugOutput && !inbuiltTables.contains(this.lootTableId)) {
         LootintegrationsMod.LOGGER
            .info(
               "Adding loot to: "
                  + LootintegrationsMod.getLootTableId(lootTable, context.getLevel().getServer())
                  + " from: "
                  + this.lootTableId
                  + " caused by:"
                  + this.location
            );
      }

      if (extraItems.isEmpty()) {
         if (((CommonConfiguration)LootintegrationsMod.config.getCommonConfig()).debugOutput) {
            LootintegrationsMod.LOGGER.info("Could not generate items for loottable: " + this.lootTableId);
         }
      } else {
         int itemCount = this.integratedTables.getOrDefault(LootintegrationsMod.getLootTableId(lootTable, context.getLevel().getServer()), 1);
         List<ItemStack> var17 = this.aggregateStacks(extraItems, false);
         if (!var17.isEmpty()) {
            if (!generatedLoot.isEmpty() && generatedLoot.size() + itemCount > this.fillSize) {
               List<ItemStack> newList = this.aggregateStacks(generatedLoot, true);
               generatedLoot.clear();
               generatedLoot.addAll(newList);
               if (generatedLoot.size() > this.fillSize) {
                  int size = Math.min(generatedLoot.size(), generatedLoot.size() + itemCount - this.fillSize);

                  for (int i = 0; i < size; i++) {
                     generatedLoot.remove(LootintegrationsMod.rand.nextInt(generatedLoot.size()));
                  }
               }
            }

            if (itemCount != 0) {
               int[] weights = new int[var17.size()];
               int totalWeight = 0;
               int size = var17.size();

               for (int i = 0; i < size; i++) {
                  int weight = this.calcWeightForStack((ItemStack)var17.get(i));
                  totalWeight += weight;
                  weights[i] = totalWeight;
               }

               for (int i = 0; i < itemCount; i++) {
                  if (totalWeight <= 0) {
                     return;
                  }

                  int weight = LootintegrationsMod.rand.nextInt(totalWeight);
                  int index = -1;
                  int removedWeight = 0;
                  ItemStack stack = null;

                  for (int j = 0; j < size; j++) {
                     if (index == -1 && weight < weights[j]) {
                        index = j;
                        weights[j] = 0;
                        stack = (ItemStack)var17.get(j);
                        removedWeight = this.calcWeightForStack(stack);
                        totalWeight -= removedWeight;
                     } else if (index != -1) {
                        weights[j] -= removedWeight;
                     }
                  }

                  if (stack != null) {
                     boolean sameItem = false;
                     if (((CommonConfiguration)LootintegrationsMod.config.getCommonConfig()).skipExistingItems) {
                        for (int jx = 0; jx < generatedLoot.size(); jx++) {
                           if (ItemStack.isSameItemSameComponents(generatedLoot.get(jx), stack)) {
                              sameItem = true;
                              break;
                           }
                        }
                     }

                     if (!sameItem) {
                        generatedLoot.add(stack);
                        if (((CommonConfiguration)LootintegrationsMod.config.getCommonConfig()).debugOutput) {
                           LootintegrationsMod.LOGGER
                              .info(
                                 "Adding loot to: "
                                    + LootintegrationsMod.getLootTableId(lootTable, context.getLevel().getServer())
                                    + " item:"
                                    + stack.toString()
                              );
                        }
                     } else {
                        i--;
                     }

                     if (var17.isEmpty()) {
                        break;
                     }
                  }
               }
            }
         }
      }
   }

   private int calcWeightForStack(ItemStack stack) {
      return stack.getItemHolder().getKey().location().getNamespace().equals("minecraft")
         ? 1
         : ((CommonConfiguration)LootintegrationsMod.config.getCommonConfig()).moddedItemWeight + 1;
   }

   private List<ItemStack> aggregateStacks(List<ItemStack> stacksIn, boolean originalLoot) {
      Map<Item, ItemStack> aggregated = new HashMap<>();

      for (ItemStack stack : stacksIn) {
         ItemStack contained = aggregated.get(stack.getItem());
         if (!stack.isEmpty() && (originalLoot || !stack.is(LootModifierManager.IGNORED_FOR_LOOT))) {
            if (contained == null) {
               aggregated.put(stack.getItem(), stack);
            } else if (ItemStack.isSameItemSameComponents(stack, contained)) {
               contained.setCount(Math.min(contained.getCount() + stack.getCount(), Math.max(1, contained.getMaxStackSize() / 2)));
            }
         }
      }

      return new ArrayList<>(aggregated.values());
   }

   public static GlobalLootModifierIntegration read(ResourceLocation location, JsonElement data) {
      GlobalLootModifierIntegration modifier = new GlobalLootModifierIntegration(location);
      JsonObject jsonData = (JsonObject)data;
      modifier.lootTableId = ResourceLocation.tryParse(jsonData.get("loot_table").getAsString());
      if (((CommonConfiguration)LootintegrationsMod.config.getCommonConfig()).debugOutput && !location.getPath().contains("lootintegrations_")) {
         LootintegrationsMod.LOGGER.info("Parsing loot modifiers for:" + location + " with loottable: " + modifier.lootTableId);
      }

      if (jsonData.has("max_result_itemcount")) {
         modifier.fillSize = jsonData.get("max_result_itemcount").getAsInt();
      }

      Map<ResourceLocation, Integer> integratedTables = new HashMap<>();

      for (Entry<String, JsonElement> element : jsonData.get("integrated_loot_tables").getAsJsonObject().entrySet()) {
         ResourceLocation integratedTable = ResourceLocation.tryParse(element.getKey());
         integratedTables.put(integratedTable, element.getValue().getAsInt());
      }

      modifier.integratedTables = integratedTables;
      return modifier;
   }
}
