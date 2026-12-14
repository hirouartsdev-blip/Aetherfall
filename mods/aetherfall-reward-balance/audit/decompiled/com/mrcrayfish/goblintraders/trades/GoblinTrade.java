package com.mrcrayfish.goblintraders.trades;

import java.util.Optional;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.VillagerTrades.ItemListing;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

public record GoblinTrade(ItemStack offerStack, ItemCost primaryCost, Optional<ItemCost> secondaryCost, int maxUses, int experience, float priceMultiplier)
   implements ItemListing {
   public MerchantOffer getOffer(Entity trader, RandomSource rand) {
      return new GoblinMerchantOffer(this.primaryCost, this.secondaryCost, this.offerStack, this.maxUses, this.experience, this.priceMultiplier);
   }
}
