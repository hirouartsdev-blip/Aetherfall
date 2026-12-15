package com.mrcrayfish.goblintraders.datagen;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.storage.loot.LootTable.Builder;

public class LootBuilder {
   public interface Entity {
      void add(EntityType<?> var1, Builder var2);
   }
}
