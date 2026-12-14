package io.redspace.ironsjewelry.loot;

import com.google.common.base.Suppliers;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.redspace.ironsjewelry.IronsJewelry;
import io.redspace.ironsjewelry.ServerConfig;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import org.jetbrains.annotations.NotNull;

public class InjectJewelryLootModifier extends LootModifier {
   public static final Supplier<MapCodec<InjectJewelryLootModifier>> CODEC = Suppliers.memoize(
      () -> RecordCodecBuilder.mapCodec(builder -> codecStart(builder).apply(builder, InjectJewelryLootModifier::new))
   );

   protected InjectJewelryLootModifier(LootItemCondition[] conditionsIn) {
      super(conditionsIn);
   }

   @NotNull
   protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
      if (!(Boolean)ServerConfig.ENABLE_DYNAMIC_JEWELRY_LOOT.get()) {
         return generatedLoot;
      } else {
         ObjectArrayList<ItemStack> objectarraylist = new ObjectArrayList();
         if (LootInjectionHandler.TRACKED_LOOT_TABLES.containsKey(context.getQueriedLootTableId())) {
            float chance = LootInjectionHandler.TRACKED_LOOT_TABLES.get(context.getQueriedLootTableId());
            if (context.getRandom().nextFloat() <= chance) {
               LootTable lootTable = context.getLevel()
                  .getServer()
                  .reloadableRegistries()
                  .getLootTable(ResourceKey.create(Registries.LOOT_TABLE, IronsJewelry.id("modifiers/inject_jewelry")));
               lootTable.getRandomItemsRaw(context, objectarraylist::add);
               generatedLoot.addAll(objectarraylist);
            }
         }

         return generatedLoot;
      }
   }

   public MapCodec<? extends IGlobalLootModifier> codec() {
      return CODEC.get();
   }
}
