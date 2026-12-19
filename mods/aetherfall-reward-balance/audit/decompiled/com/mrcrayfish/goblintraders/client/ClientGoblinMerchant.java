package com.mrcrayfish.goblintraders.client;

import com.mrcrayfish.goblintraders.trades.GoblinMerchantOffer;
import net.minecraft.world.entity.npc.ClientSideMerchant;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.MerchantOffers;

public class ClientGoblinMerchant extends ClientSideMerchant {
   public ClientGoblinMerchant(Player player) {
      super(player);
   }

   public boolean canRestock() {
      return true;
   }

   public void overrideOffers(MerchantOffers offers) {
      MerchantOffers newOffers = new MerchantOffers();
      offers.forEach(offer -> newOffers.add(new GoblinMerchantOffer(offer)));
      super.overrideOffers(newOffers);
   }
}
