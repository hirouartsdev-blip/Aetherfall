package net.mcreator.runicarsenal.init;

import java.util.List;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.BasicItemListing;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;

@EventBusSubscriber
public class RunicArsenalModTrades {
   @SubscribeEvent
   public static void registerTrades(VillagerTradesEvent event) {
      if (event.getType() == VillagerProfession.TOOLSMITH) {
         ((List)event.getTrades().get(2))
            .add(
               new BasicItemListing(
                  new ItemStack((ItemLike)RunicArsenalModItems.AMBER.get(), 3), new ItemStack((ItemLike)RunicArsenalModItems.RUBY.get()), 10, 5, 0.05F
               )
            );
         ((List)event.getTrades().get(2))
            .add(new BasicItemListing(new ItemStack(Items.EMERALD, 8), new ItemStack((ItemLike)RunicArsenalModItems.RUBY.get()), 10, 5, 0.05F));
      }

      if (event.getType() == VillagerProfession.CLERIC) {
         ((List)event.getTrades().get(4))
            .add(new BasicItemListing(new ItemStack(Items.EMERALD, 25), new ItemStack((ItemLike)RunicArsenalModItems.FIRE_RUNE.get()), 1, 15, 0.05F));
         ((List)event.getTrades().get(4))
            .add(new BasicItemListing(new ItemStack(Items.EMERALD, 25), new ItemStack((ItemLike)RunicArsenalModItems.ICE_RUNE.get()), 1, 15, 0.05F));
         ((List)event.getTrades().get(4))
            .add(new BasicItemListing(new ItemStack(Items.EMERALD, 25), new ItemStack((ItemLike)RunicArsenalModItems.ENDER_RUNE.get()), 1, 15, 0.05F));
         ((List)event.getTrades().get(4))
            .add(new BasicItemListing(new ItemStack(Items.EMERALD, 25), new ItemStack((ItemLike)RunicArsenalModItems.POISON_RUNE.get()), 1, 15, 0.05F));
         ((List)event.getTrades().get(4))
            .add(new BasicItemListing(new ItemStack(Items.EMERALD, 25), new ItemStack((ItemLike)RunicArsenalModItems.LIFE_RUNE.get()), 1, 15, 0.05F));
         ((List)event.getTrades().get(4))
            .add(new BasicItemListing(new ItemStack(Items.EMERALD, 25), new ItemStack((ItemLike)RunicArsenalModItems.DEATH_RUNE.get()), 1, 15, 0.05F));
         ((List)event.getTrades().get(4))
            .add(new BasicItemListing(new ItemStack(Items.EMERALD, 25), new ItemStack((ItemLike)RunicArsenalModItems.SCULK_RUNE.get()), 1, 15, 0.05F));
         ((List)event.getTrades().get(4))
            .add(new BasicItemListing(new ItemStack(Items.EMERALD, 25), new ItemStack((ItemLike)RunicArsenalModItems.EVOCATION_RUNE.get()), 1, 15, 0.05F));
         ((List)event.getTrades().get(4))
            .add(new BasicItemListing(new ItemStack(Items.EMERALD, 25), new ItemStack((ItemLike)RunicArsenalModItems.WIND_RUNE.get()), 1, 15, 0.05F));
         ((List)event.getTrades().get(5))
            .add(
               new BasicItemListing(
                  new ItemStack(Blocks.EMERALD_BLOCK, 15),
                  new ItemStack((ItemLike)RunicArsenalModItems.AMBER.get(), 5),
                  new ItemStack((ItemLike)RunicArsenalModItems.ANCIENT_RUNE.get()),
                  1,
                  15,
                  0.05F
               )
            );
         ((List)event.getTrades().get(5))
            .add(
               new BasicItemListing(new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack((ItemLike)RunicArsenalModItems.ENKEPHALIN_MODULE.get()), 1, 15, 0.05F)
            );
      }
   }
}
