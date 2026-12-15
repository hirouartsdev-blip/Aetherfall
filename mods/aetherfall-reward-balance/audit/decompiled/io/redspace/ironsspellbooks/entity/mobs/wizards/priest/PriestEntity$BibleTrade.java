package io.redspace.ironsspellbooks.entity.mobs.wizards.priest;

import io.redspace.ironsspellbooks.player.AdditionalWanderingTrades;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.ItemLike;

class PriestEntity$BibleTrade extends AdditionalWanderingTrades.SimpleTrade {
   private PriestEntity$BibleTrade() {
      super((trader, random) -> {
         if (!trader.level.isClientSide) {
            ItemStack cost = new ItemStack((ItemLike)ItemRegistry.TRANSLATED_ARCHEVOKER_LOGBOOK.get());
            ItemStack forSale = new ItemStack((ItemLike)ItemRegistry.VILLAGER_SPELL_BOOK.get());
            return new MerchantOffer(new ItemCost(cost.getItem(), cost.getCount()), forSale, 1, 5, 0.5F);
         } else {
            return null;
         }
      });
   }
}
