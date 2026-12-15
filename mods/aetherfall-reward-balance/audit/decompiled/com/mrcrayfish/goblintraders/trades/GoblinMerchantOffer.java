package com.mrcrayfish.goblintraders.trades;

import java.util.Optional;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

public class GoblinMerchantOffer extends MerchantOffer {
   public GoblinMerchantOffer(MerchantOffer offer) {
      super(
         offer.getItemCostA(),
         offer.getItemCostB(),
         offer.getResult(),
         offer.getUses(),
         offer.getMaxUses(),
         offer.getDemand(),
         offer.getPriceMultiplier(),
         offer.getXp()
      );
   }

   public GoblinMerchantOffer(
      ItemCost paymentStack, Optional<ItemCost> secondaryPaymentStack, ItemStack offerStack, int maxUses, int experience, float priceMultiplier
   ) {
      super(paymentStack, secondaryPaymentStack, offerStack, maxUses, experience, priceMultiplier);
   }

   public boolean satisfiedBy(ItemStack primary, ItemStack secondary) {
      return this.isMatching(primary, Optional.of(this.getItemCostA()))
         && primary.getCount() >= this.getCostA().getCount()
         && this.isMatching(secondary, this.getItemCostB())
         && secondary.getCount() >= this.getCostB().getCount();
   }

   private boolean isMatching(ItemStack given, Optional<ItemCost> costOptional) {
      if (costOptional.isEmpty() && given.isEmpty()) {
         return true;
      } else if (costOptional.isEmpty()) {
         return true;
      } else {
         ItemStack givenCopy = given.copy();
         if (givenCopy.getMaxDamage() > 0) {
            givenCopy.setDamageValue(givenCopy.getDamageValue());
         }

         ItemCost cost = costOptional.get();
         return !givenCopy.is(cost.item()) ? false : cost.components().test(givenCopy);
      }
   }
}
