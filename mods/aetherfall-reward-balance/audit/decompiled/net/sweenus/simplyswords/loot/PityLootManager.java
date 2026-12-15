package net.sweenus.simplyswords.loot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map.Entry;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootTable;
import net.sweenus.simplyswords.api.AwakeningApi;
import net.sweenus.simplyswords.api.UniqueLootRegistry;
import net.sweenus.simplyswords.config.LootConfig;
import net.sweenus.simplyswords.item.UniqueWeaponItem;
import net.sweenus.simplyswords.registry.ItemsRegistry;
import net.sweenus.simplyswords.util.ModLootTableModifiers;

public final class PityLootManager {
   private PityLootManager() {
   }

   public static void applyGeneratedContainerLoot(Container inventory, ResourceKey<LootTable> table, Player player, BlockPos pos, Level world) {
      if (player instanceof ServerPlayer serverPlayer && world != null) {
         ResourceLocation id = table.location();
         if (!isEligibleChestTable(id)) {
            return;
         }

         PlayerPityState state = ((PityStateHolder)serverPlayer).simplyswords$getPityState();
         ChunkPos chunk = new ChunkPos(pos);
         long region = ChunkPos.asLong(Math.floorDiv(chunk.x, 2), Math.floorDiv(chunk.z, 2));
         String dimension = world.dimension().location().toString();
         rollContainerLoot(
            id,
            state,
            serverPlayer.getRandom(),
            true,
            () -> state.ignoresRegionRestriction() || state.creditUnique(dimension, region),
            () -> state.ignoresRegionRestriction() || state.creditTablet(dimension, region),
            stack -> insert(inventory, stack)
         );
         return;
      }
   }

   public static List<ItemStack> simulateGeneratedContainerLoot(
      ResourceKey<LootTable> table, PlayerPityState state, RandomSource random, PityLootManager.SimulationMode mode
   ) {
      ResourceLocation id = table.location();
      if (!isEligibleChestTable(id)) {
         return List.of();
      } else {
         List<ItemStack> generated = new ArrayList<>();
         boolean applyPity = mode == PityLootManager.SimulationMode.PITY_PROGRESSION;
         PlayerPityState simulationState = state == null ? new PlayerPityState() : state;
         rollContainerLoot(id, simulationState, random, applyPity, () -> true, () -> true, stack -> {
            generated.add(stack);
            return true;
         });
         return generated;
      }
   }

   public static boolean isEligibleChestTable(ResourceLocation id) {
      return (Boolean)LootConfig.INSTANCE.enableLootDrops.get()
         && id.getPath().contains("chests")
         && !id.getPath().contains("spectrum")
         && ((Boolean)LootConfig.INSTANCE.enableLootInVillages.get() || !id.getPath().contains("village"));
   }

   public static float getConfiguredUniqueChance(ResourceLocation id) {
      Float override = (Float)LootConfig.INSTANCE.uniqueLootTableOptions.get(id);
      return override == null ? (Float)LootConfig.INSTANCE.uniqueLootTableWeight.get() : override;
   }

   public static boolean isRegisteredUniqueLootItem(Item item) {
      return UniqueLootRegistry.entries().containsKey(item) || item instanceof UniqueWeaponItem && ModLootTableModifiers.isLootableUnique(item);
   }

   private static void rollContainerLoot(
      ResourceLocation id,
      PlayerPityState state,
      RandomSource random,
      boolean applyPity,
      BooleanSupplier creditUnique,
      BooleanSupplier creditTablet,
      Predicate<ItemStack> output
   ) {
      float uniqueBase = getConfiguredUniqueChance(id);
      if (uniqueBase > 0.0F) {
         boolean credited = applyPity && creditUnique.getAsBoolean();
         float chance = uniqueBase;
         if (credited && state.uniqueMisses() >= (Integer)LootConfig.INSTANCE.uniqueSoftPityStart.get()) {
            chance = uniqueBase
               + (float)(state.uniqueMisses() - (Integer)LootConfig.INSTANCE.uniqueSoftPityStart.get() + 1)
                  * (Float)LootConfig.INSTANCE.uniqueSoftPityIncrement.get();
         }

         boolean success = credited && state.uniqueMisses() >= (Integer)LootConfig.INSTANCE.uniqueHardPity.get() - 1;
         success |= random.nextFloat() * 100.0F < Math.min(100.0F, chance);
         if (success) {
            Item unique = chooseUnique(random);
            if (unique != null && output.test(AwakeningApi.initializeNaturalDrop(new ItemStack(unique))) && applyPity) {
               state.resetUnique();
            }
         } else if (credited) {
            state.missUnique();
         }
      }

      float tabletBase = (Float)LootConfig.INSTANCE.runicLootTableWeight.get();
      if (tabletBase > 0.0F) {
         boolean tabletCredited = applyPity && creditTablet.getAsBoolean();
         boolean tabletSuccess = tabletCredited && state.tabletMisses() >= (Integer)LootConfig.INSTANCE.tabletHardPity.get() - 1;
         tabletSuccess |= random.nextFloat() * 100.0F < tabletBase;
         if (tabletSuccess && output.test(new ItemStack((ItemLike)ItemsRegistry.RUNIC_TABLET.get()))) {
            if (applyPity) {
               state.resetTablet();
            }
         } else if (!tabletSuccess && tabletCredited) {
            state.missTablet();
         }
      }
   }

   private static Item chooseUnique(RandomSource random) {
      List<Item> weighted = new ArrayList<>();

      for (Item item : BuiltInRegistries.ITEM) {
         if (item instanceof UniqueWeaponItem && ModLootTableModifiers.isLootableUnique(item) && !LootConfig.INSTANCE.disabledUniqueWeaponLoot.contains(item)) {
            weighted.add(item);
         }
      }

      for (Entry<Item, Integer> entry : UniqueLootRegistry.entries().entrySet()) {
         if (!LootConfig.INSTANCE.disabledUniqueWeaponLoot.contains(entry.getKey())) {
            for (int i = 0; i < entry.getValue(); i++) {
               weighted.add(entry.getKey());
            }
         }
      }

      return weighted.isEmpty() ? null : weighted.get(random.nextInt(weighted.size()));
   }

   private static boolean insert(Container inventory, ItemStack stack) {
      for (int i = 0; i < inventory.getContainerSize(); i++) {
         ItemStack current = inventory.getItem(i);
         if (current.isEmpty()) {
            inventory.setItem(i, stack);
            inventory.setChanged();
            return true;
         }

         if (ItemStack.isSameItemSameComponents(current, stack) && current.getCount() < current.getMaxStackSize()) {
            int moved = Math.min(stack.getCount(), current.getMaxStackSize() - current.getCount());
            current.grow(moved);
            stack.shrink(moved);
            if (stack.isEmpty()) {
               inventory.setChanged();
               return true;
            }
         }
      }

      return false;
   }

   public static enum SimulationMode {
      BASE_ONLY,
      PITY_PROGRESSION;
   }
}
