package dev.shadowsoffire.apotheosis;

import dev.shadowsoffire.apotheosis.loot.functions.ReforgeItemFunction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;

public final class Apoth$LootFunctions {
   public static final LootItemFunctionType<ReforgeItemFunction> REFORGE_ITEM = (LootItemFunctionType<ReforgeItemFunction>)Apoth.R
      .custom("reforge_item", Registries.LOOT_FUNCTION_TYPE, ReforgeItemFunction.TYPE);

   private static void bootstrap() {
   }
}
