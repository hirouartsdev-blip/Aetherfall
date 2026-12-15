package io.redspace.ironsjewelry.utils;

import io.redspace.ironsjewelry.core.data.JewelryData;
import io.redspace.ironsjewelry.core.data.MaterialDefinition;
import io.redspace.ironsjewelry.core.data.PatternDefinition;
import io.redspace.ironsjewelry.core.data.StoredPatternData;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Optional;
import java.util.function.BiFunction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet.Named;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.VillagerTrades.ItemListing;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.LootParams.Builder;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;

public class Trades {
   public static int calculatePatternPrice(ItemStack stack, RandomSource randomSource) {
      Holder<PatternDefinition> heldPattern = StoredPatternData.get(stack);
      if (heldPattern != null) {
         PatternDefinition pattern = (PatternDefinition)heldPattern.value();
         return (int)((double)(randomSource.nextIntBetweenInclusive(15, 20) + pattern.partTemplate().size() * 2) * pattern.qualityMultiplier());
      } else {
         return 0;
      }
   }

   public static int calculateJewelryPrice(ItemStack stack, RandomSource randomSource) {
      JewelryData jewelryData = JewelryData.getNullable(stack);
      if (jewelryData != null && jewelryData.isValid()) {
         int cost = (int)(12.0 * ((PatternDefinition)jewelryData.pattern().value()).qualityMultiplier());

         for (Holder<MaterialDefinition> part : jewelryData.parts().values()) {
            cost += (int)(4.0 * ((MaterialDefinition)part.value()).quality());
         }

         if (((PatternDefinition)jewelryData.pattern().value()).partForQuality().isPresent()) {
            cost = (int)(
               (double)cost
                  * ((MaterialDefinition)((Holder)jewelryData.parts().get(((PatternDefinition)jewelryData.pattern().value()).partForQuality().get())).value())
                     .quality()
            );
         }

         return cost;
      } else {
         return 0;
      }
   }

   public static record BuyItem(Item toBuy, int toBuyCount, int emeraldCost, int maxUses, int villagerXp, float priceMultiplier) implements ItemListing {
      public MerchantOffer getOffer(Entity pTrader, RandomSource pRandom) {
         return new MerchantOffer(
            new ItemCost(this.toBuy, this.toBuyCount), new ItemStack(Items.EMERALD, this.emeraldCost), this.maxUses, this.villagerXp, this.priceMultiplier
         );
      }
   }

   public static record BuyItemTag(TagKey<Item> itemTag, int buyCount, int emeraldCost, int maxUses, int villagerXp, float priceMultiplier)
      implements ItemListing {
      public MerchantOffer getOffer(Entity pTrader, RandomSource pRandom) {
         if (pTrader.level() instanceof ServerLevel serverLevel) {
            Optional<Named<Item>> options = BuiltInRegistries.ITEM.getTag(this.itemTag);
            if (options.isPresent()) {
               Named<Item> set = options.get();
               Optional<Holder<Item>> item = set.getRandomElement(pRandom);
               if (item.isPresent()) {
                  return new MerchantOffer(
                     new ItemCost((ItemLike)item.get().value(), this.buyCount),
                     new ItemStack(Items.EMERALD, this.emeraldCost),
                     this.maxUses,
                     this.villagerXp,
                     this.priceMultiplier
                  );
               }
            }
         }

         return null;
      }
   }

   public static record SellItemTag(TagKey<Item> itemTag, int maxUses, int villagerXp, float priceMultiplier, int emeraldValue) implements ItemListing {
      public MerchantOffer getOffer(Entity pTrader, RandomSource pRandom) {
         if (pTrader.level() instanceof ServerLevel serverLevel) {
            Optional<Named<Item>> options = BuiltInRegistries.ITEM.getTag(this.itemTag);
            if (options.isPresent()) {
               Named<Item> set = options.get();
               Optional<Holder<Item>> item = set.getRandomElement(pRandom);
               if (item.isPresent()) {
                  ItemStack stack = new ItemStack(item.get());
                  return new MerchantOffer(new ItemCost(Items.EMERALD, this.emeraldValue), stack, this.maxUses, this.villagerXp, this.priceMultiplier);
               }
            }
         }

         return null;
      }
   }

   public static record SellLootTable(
      ResourceKey<LootTable> lootTable, int maxUses, int villagerXp, float priceMultiplier, BiFunction<ItemStack, RandomSource, Integer> itemCostFunction
   ) implements ItemListing {
      public MerchantOffer getOffer(Entity pTrader, RandomSource pRandom) {
         if (pTrader.level() instanceof ServerLevel serverLevel) {
            LootTable loottable = serverLevel.getServer().reloadableRegistries().getLootTable(this.lootTable);
            LootParams context = new Builder(serverLevel).create(LootContextParamSets.EMPTY);
            ObjectArrayList<ItemStack> items = loottable.getRandomItems(context);
            if (items.isEmpty()) {
               return null;
            } else {
               ItemStack stack = (ItemStack)items.getFirst();
               int price = this.itemCostFunction.apply(stack, pRandom);
               if (price == 0) {
                  return null;
               } else {
                  Optional<ItemCost> secondaryCost = Optional.empty();
                  ItemCost primaryCost;
                  if (price > 576) {
                     price -= 576;
                     primaryCost = new ItemCost(Items.EMERALD_BLOCK, 64);
                     if (price >= 9) {
                        secondaryCost = Optional.of(new ItemCost(Items.EMERALD_BLOCK, Math.max(1, price / 9)));
                     }
                  } else if (price > 64) {
                     int blocks = price / 9;
                     primaryCost = new ItemCost(Items.EMERALD_BLOCK, blocks);
                     price -= blocks * 9;
                     if (price > 0) {
                        secondaryCost = Optional.of(new ItemCost(Items.EMERALD, price % 9));
                     }
                  } else {
                     primaryCost = new ItemCost(Items.EMERALD, price);
                  }

                  return new MerchantOffer(primaryCost, secondaryCost, stack, this.maxUses, this.villagerXp, this.priceMultiplier);
               }
            }
         } else {
            return null;
         }
      }
   }
}
