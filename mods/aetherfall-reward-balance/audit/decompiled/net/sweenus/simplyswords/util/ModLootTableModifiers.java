package net.sweenus.simplyswords.util;

import com.google.common.base.Supplier;
import com.google.common.base.Suppliers;
import dev.architectury.event.events.common.LootEvent;
import dev.architectury.event.events.common.LootEvent.ModifyLootTable;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootPool.Builder;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.EnchantRandomlyFunction;
import net.minecraft.world.level.storage.loot.functions.SetComponentsFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.sweenus.simplyswords.config.LootConfig;
import net.sweenus.simplyswords.item.UniqueWeaponItem;
import net.sweenus.simplyswords.item.component.AwakeningComponent;
import net.sweenus.simplyswords.registry.ComponentTypeRegistry;
import net.sweenus.simplyswords.registry.ItemsRegistry;

public class ModLootTableModifiers {
   private static final Supplier<List<Item>> swords = Suppliers.memoize(
      () -> BuiltInRegistries.ITEM.stream().filter(it -> it instanceof UniqueWeaponItem).toList()
   );
   private static final Set<RegistrySupplier<? extends Item>> lootableSuppliers = Set.of(
      ItemsRegistry.WATCHER_CLAYMORE,
      ItemsRegistry.BRIMSTONE_CLAYMORE,
      ItemsRegistry.STORMS_EDGE,
      ItemsRegistry.STORMSCALE,
      ItemsRegistry.STORMBRINGER,
      ItemsRegistry.BRAMBLETHORN,
      ItemsRegistry.WATCHING_WARGLAIVE,
      ItemsRegistry.TOXIC_LONGSWORD,
      ItemsRegistry.EMBERBLADE,
      ItemsRegistry.FROSTFALL,
      ItemsRegistry.SOULPYRE,
      ItemsRegistry.MOLTEN_EDGE,
      ItemsRegistry.LIVYATAN,
      ItemsRegistry.ICEWHISPER,
      ItemsRegistry.ARCANETHYST,
      ItemsRegistry.THUNDERBRAND,
      ItemsRegistry.HEARTHFLAME,
      ItemsRegistry.TWISTED_BLADE,
      ItemsRegistry.SOULRENDER,
      ItemsRegistry.SOULKEEPER,
      ItemsRegistry.SOULSTEALER,
      ItemsRegistry.MJOLNIR,
      ItemsRegistry.SLUMBERING_LICHBLADE,
      ItemsRegistry.SHADOWSTING,
      ItemsRegistry.DORMANT_RELIC,
      ItemsRegistry.WHISPERWIND,
      ItemsRegistry.EMBERLASH,
      ItemsRegistry.WAXWEAVER,
      ItemsRegistry.HIVEHEART,
      ItemsRegistry.STARS_EDGE,
      ItemsRegistry.WICKPIERCER,
      ItemsRegistry.TEMPEST,
      ItemsRegistry.FLAMEWIND,
      ItemsRegistry.RIBBONCLEAVER,
      ItemsRegistry.RIFTMANE,
      ItemsRegistry.DAWNQUIVER,
      ItemsRegistry.CAELESTIS,
      ItemsRegistry.WRAITHFANG
   );
   private static Set<Item> lootableItems = Set.of();

   public static void init() {
      LootEvent.MODIFY_LOOT_TABLE
         .register(
            (ModifyLootTable)(key, context, builtin) -> {
               ResourceLocation id = key.location();
               if ((Boolean)LootConfig.INSTANCE.enableLootDrops.get()
                  && id.getPath().contains("chests")
                  && !id.getPath().contains("spectrum")
                  && ((Boolean)LootConfig.INSTANCE.enableLootInVillages.get() || !id.getPath().contains("village"))) {
                  Builder pool = LootPool.lootPool()
                     .setRolls(ConstantValue.exactly(1.0F))
                     .when(LootItemRandomChanceCondition.randomChance((Float)LootConfig.INSTANCE.standardLootTableWeight.get() / 100.0F))
                     .apply(EnchantRandomlyFunction.randomEnchantment())
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_LONGSWORD.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_TWINBLADE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_RAPIER.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_CUTLASS.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_KATANA.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_GLAIVE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_WARGLAIVE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_SPEAR.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_SAI.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_CLAYMORE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_CHAKRAM.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_GREATAXE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_GREATHAMMER.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_SCYTHE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.IRON_HALBERD.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_LONGSWORD.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_TWINBLADE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_RAPIER.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_CUTLASS.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_KATANA.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_GLAIVE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_WARGLAIVE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_SPEAR.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_SAI.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_CLAYMORE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_GREATHAMMER.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_CHAKRAM.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_GREATAXE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_SCYTHE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.GOLD_HALBERD.get()));
                  context.addPool(pool);
               }
            }
         );
      LootEvent.MODIFY_LOOT_TABLE
         .register(
            (ModifyLootTable)(key, context, builtin) -> {
               ResourceLocation id = key.location();
               if ((Boolean)LootConfig.INSTANCE.enableLootDrops.get()
                  && id.getPath().contains("chests")
                  && !id.getPath().contains("spectrum")
                  && ((Boolean)LootConfig.INSTANCE.enableLootInVillages.get() || !id.getPath().contains("village"))) {
                  Builder pool = LootPool.lootPool()
                     .setRolls(ConstantValue.exactly(1.0F))
                     .when(LootItemRandomChanceCondition.randomChance((Float)LootConfig.INSTANCE.rareLootTableWeight.get() / 100.0F))
                     .apply(EnchantRandomlyFunction.randomEnchantment())
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_LONGSWORD.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_TWINBLADE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_RAPIER.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_CUTLASS.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_KATANA.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_SPEAR.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_GLAIVE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_WARGLAIVE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_SAI.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_CLAYMORE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_GREATHAMMER.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_CHAKRAM.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_GREATAXE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_SCYTHE.get()))
                     .add(LootItem.lootTableItem((ItemLike)ItemsRegistry.DIAMOND_HALBERD.get()));
                  context.addPool(pool);
               }
            }
         );
      LootEvent.MODIFY_LOOT_TABLE
         .register(
            (ModifyLootTable)(key, context, builtin) -> {
               ResourceLocation id = key.location();
               if ((Boolean)LootConfig.INSTANCE.enableLootDrops.get()) {
                  Float lootChance = (Float)LootConfig.INSTANCE.uniqueLootTableOptions.get(id);
                  if (lootChance != null && lootChance > 0.0F && !id.getPath().contains("chests")) {
                     Builder pool = LootPool.lootPool()
                        .setRolls(ConstantValue.exactly(1.0F))
                        .when(LootItemRandomChanceCondition.randomChance(lootChance / 100.0F))
                        .apply(SetComponentsFunction.setComponent((DataComponentType)ComponentTypeRegistry.AWAKENING.get(), AwakeningComponent.DORMANT));
                     ((List)swords.get())
                        .stream()
                        .filter(item -> !LootConfig.INSTANCE.disabledUniqueWeaponLoot.contains(item) && isLootableUnique(item))
                        .forEach(item -> pool.add(LootItem.lootTableItem(item)));
                     context.addPool(pool);
                  }
               }
            }
         );
   }

   public static boolean isLootableUnique(Item item) {
      if (lootableItems.isEmpty()) {
         lootableItems = lootableSuppliers.stream().map(java.util.function.Supplier::get).collect(Collectors.toSet());
      }

      return lootableItems.contains(item.asItem());
   }
}
