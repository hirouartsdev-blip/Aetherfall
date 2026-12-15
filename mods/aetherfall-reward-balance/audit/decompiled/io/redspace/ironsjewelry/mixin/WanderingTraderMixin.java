package io.redspace.ironsjewelry.mixin;

import io.redspace.ironsjewelry.IronsJewelry;
import io.redspace.ironsjewelry.utils.Trades;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({WanderingTrader.class})
public class WanderingTraderMixin {
   @Inject(
      method = {"updateTrades"},
      at = {@At("RETURN")}
   )
   private void irons_jewelry$injectGemTrades(CallbackInfo ci) {
      WanderingTrader wanderingTrader = (WanderingTrader)this;
      Trades.SellItemTag trade = new Trades.SellItemTag(TagKey.create(Registries.ITEM, IronsJewelry.id("jeweler_sellable_gems")), 8, 15, 0.5F, 6);
      MerchantOffer offer = trade.getOffer(wanderingTrader, wanderingTrader.getRandom());
      MerchantOffers offers = wanderingTrader.getOffers();
      if (offer != null) {
         offers.add(wanderingTrader.getRandom().nextInt(offers.size() - 1), offer);
      }
   }
}
