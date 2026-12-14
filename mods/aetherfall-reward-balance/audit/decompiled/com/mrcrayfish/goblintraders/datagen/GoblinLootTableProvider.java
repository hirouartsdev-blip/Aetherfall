package com.mrcrayfish.goblintraders.datagen;

import com.mrcrayfish.goblintraders.core.ModEntities;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.data.PackOutput;
import net.minecraft.data.loot.EntityLootSubProvider;
import net.minecraft.data.loot.LootTableProvider;
import net.minecraft.data.loot.LootTableProvider.SubProviderEntry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.LootTable.Builder;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.EnchantedCountIncreaseFunction;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;

public class GoblinLootTableProvider extends LootTableProvider {
   public GoblinLootTableProvider(PackOutput output, CompletableFuture<Provider> registries) {
      super(output, Set.of(), List.of(new SubProviderEntry(GoblinLootTableProvider.Entity::new, LootContextParamSets.ENTITY)), registries);
   }

   private static class Entity extends EntityLootSubProvider {
      protected Entity(Provider registries) {
         super(FeatureFlags.REGISTRY.allFlags(), registries);
      }

      public void generate() {
      }

      public void generate(BiConsumer<ResourceKey<LootTable>, Builder> consumer) {
         consumer.accept(
            ((EntityType)ModEntities.GOBLIN_TRADER.get()).getDefaultLootTable(),
            LootTable.lootTable()
               .withPool(
                  new net.minecraft.world.level.storage.loot.LootPool.Builder()
                     .setRolls(ConstantValue.exactly(1.0F))
                     .add(
                        LootItem.lootTableItem(Items.APPLE)
                           .apply(SetItemCountFunction.setCount(UniformGenerator.between(0.0F, 3.0F)))
                           .apply(EnchantedCountIncreaseFunction.lootingMultiplier(this.registries, UniformGenerator.between(0.0F, 1.0F)))
                     )
               )
         );
         consumer.accept(
            ((EntityType)ModEntities.VEIN_GOBLIN_TRADER.get()).getDefaultLootTable(),
            LootTable.lootTable()
               .withPool(
                  new net.minecraft.world.level.storage.loot.LootPool.Builder()
                     .setRolls(ConstantValue.exactly(1.0F))
                     .add(
                        LootItem.lootTableItem(Items.CARROT)
                           .apply(SetItemCountFunction.setCount(UniformGenerator.between(0.0F, 3.0F)))
                           .apply(EnchantedCountIncreaseFunction.lootingMultiplier(this.registries, UniformGenerator.between(0.0F, 1.0F)))
                     )
               )
         );
      }
   }
}
