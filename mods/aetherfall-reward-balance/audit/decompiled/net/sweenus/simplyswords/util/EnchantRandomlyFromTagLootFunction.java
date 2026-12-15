package net.sweenus.simplyswords.util;

import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.Optional;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctions;
import org.slf4j.Logger;

public class EnchantRandomlyFromTagLootFunction implements LootItemFunction {
   private static final Logger LOGGER = LogUtils.getLogger();
   private final TagKey<Enchantment> tagKey;
   private HolderSet<Enchantment> enchants;

   EnchantRandomlyFromTagLootFunction(TagKey<Enchantment> tagKey) {
      this.tagKey = tagKey;
   }

   public LootItemFunctionType<? extends LootItemFunction> getType() {
      return LootItemFunctions.ENCHANT_RANDOMLY;
   }

   public ItemStack apply(ItemStack itemStack, LootContext lootContext) {
      if (this.enchants == null) {
         this.enchants = lootContext.getResolver().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(this.tagKey);
      }

      List<Holder<Enchantment>> list = this.enchants.stream().toList();
      RandomSource random = lootContext.getRandom();
      Optional<Holder<Enchantment>> optional = Util.getRandomSafe(list, random);
      if (optional.isEmpty()) {
         LOGGER.warn("Couldn't find a compatible enchantment for {}", itemStack);
         return itemStack;
      } else {
         return addEnchantmentToStack(itemStack, optional.get(), random);
      }
   }

   public static EnchantRandomlyFromTagLootFunction.Builder create(TagKey<Enchantment> tagKey) {
      return new EnchantRandomlyFromTagLootFunction.Builder(tagKey);
   }

   private static ItemStack addEnchantmentToStack(ItemStack stack, Holder<Enchantment> enchantment, RandomSource random) {
      int i = Mth.nextInt(random, ((Enchantment)enchantment.value()).getMinLevel(), ((Enchantment)enchantment.value()).getMaxLevel());
      if (stack.is(Items.BOOK)) {
         stack = new ItemStack(Items.ENCHANTED_BOOK);
      }

      stack.enchant(enchantment, i);
      return stack;
   }

   public static class Builder implements net.minecraft.world.level.storage.loot.functions.LootItemFunction.Builder {
      private final TagKey<Enchantment> tagKey;

      public Builder(TagKey<Enchantment> tagKey) {
         this.tagKey = tagKey;
      }

      public LootItemFunction build() {
         return new EnchantRandomlyFromTagLootFunction(this.tagKey);
      }
   }
}
