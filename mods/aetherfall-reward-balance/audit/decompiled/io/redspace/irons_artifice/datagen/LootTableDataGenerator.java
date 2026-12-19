package io.redspace.irons_artifice.datagen;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.WritableRegistry;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.data.PackOutput;
import net.minecraft.data.loot.LootTableProvider;
import net.minecraft.data.loot.LootTableProvider.SubProviderEntry;
import net.minecraft.util.ProblemReporter.Collector;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.ValidationContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;

public class LootTableDataGenerator extends LootTableProvider {
   public LootTableDataGenerator(PackOutput output, CompletableFuture<Provider> registries) {
      super(
         output,
         Set.of(),
         List.of(
            new SubProviderEntry(LoadoutLootProvider::new, LootContextParamSets.EMPTY),
            new SubProviderEntry(EntityLootProvider::new, LootContextParamSets.ENTITY)
         ),
         registries
      );
   }

   protected void validate(WritableRegistry<LootTable> registry, ValidationContext context, Collector collector) {
   }
}
