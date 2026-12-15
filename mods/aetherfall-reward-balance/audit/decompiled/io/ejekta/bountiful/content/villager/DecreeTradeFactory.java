package io.ejekta.bountiful.content.villager

import io.ejekta.bountiful.components.DecreeData
import io.ejekta.bountiful.content.BountifulContent
import io.ejekta.bountiful.content.item.DecreeItem
import io.ejekta.bountiful.decree.DecreeSpawnCondition
import io.ejekta.bountiful.decree.DecreeSpawnRank
import kotlin.random.Random
import kotlin.random.RandomKt
import net.minecraft.util.RandomSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.npc.VillagerTrades.ItemListing
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.trading.ItemCost
import net.minecraft.world.item.trading.MerchantOffer
import net.minecraft.world.level.ItemLike

class DecreeTradeFactory : ItemListing {
   public open fun getOffer(entity: Entity, random: RandomSource): MerchantOffer? {
      var tradeValues: Int;
      var di: ItemStack;
      var var7: Int;
      label12: {
         tradeValues = RandomKt.nextInt(Random.Default as Random, new IntRange(2, 5));
         di = DecreeItem.Companion.create(DecreeSpawnCondition.WANDERING_TRADER, tradeValues, DecreeSpawnRank.RANDOM);
         var var10000: DecreeData = di.get(BountifulContent.INSTANCE.getDECREE_DATA()) as DecreeData;
         if (var10000 != null) {
            var var6: java.util.Set = var10000.ids();
            if (var6 != null) {
               var7 = var6.size();
               break label12;
            }
         }

         var7 = 0;
      }

      return new MerchantOffer(new ItemCost(Items.EMERALD as ItemLike, (int)Math.pow(2.0, (double)(var7 - 1)) + 1), di, tradeValues / 2, 1, 0.1F);
   }
}
